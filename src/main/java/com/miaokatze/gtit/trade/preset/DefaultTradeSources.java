// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.trade.NekoPageConfig;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoTradeConfig;
import com.miaokatze.gtit.trade.NekoTradeEntry;
import com.miaokatze.gtit.trade.TradeConfigPaths;

/** Jar-backed defaults. Disk files contain only explicit edits, never a second installed default library. */
public final class DefaultTradeSources {

    public static final String BASE_ID = "gtit-base";
    static final String OVERRIDES = "config/gtit/trade/default_overrides/";

    private DefaultTradeSources() {}

    static TradePresetDefinition bundled(String id) throws IOException {
        if (!BASE_ID.equals(id)) {
            String json = new String(TradePresetStore.bundledBytes(id), StandardCharsets.UTF_8);
            JsonObject source = new JsonParser().parse(json)
                .getAsJsonObject();
            TradePresetStore.validateRawIds(source);
            return TradePresetStore.GSON.fromJson(source, TradePresetDefinition.class);
        }
        TradePresetDefinition definition = new TradePresetDefinition();
        definition.id = BASE_ID;
        definition.name = "基础默认贸易";
        definition.description = "随模组提供的基础贸易";
        definition.icon.item = "gtit:neko_coin";
        NekoPageConfig.NekoPageData pages = TradePresetStore.GSON
            .fromJson(resource("pages_base.json"), NekoPageConfig.NekoPageData.class);
        JsonObject offers = new JsonParser().parse(resource("base_trades.json"))
            .getAsJsonObject();
        TradePresetStore.validateRawTrades(offers.getAsJsonArray("trades"));
        NekoTradeConfig.NekoTradeData trades = TradePresetStore.GSON
            .fromJson(offers, NekoTradeConfig.NekoTradeData.class);
        int assigned = 0;
        for (NekoPageEntry page : pages.getPages()) {
            TradePresetDefinition.Tab tab = new TradePresetDefinition.Tab();
            tab.page = page;
            for (NekoTradeEntry entry : trades.getTrades()) if (entry.getTabId() == page.getId()) tab.trades.add(entry);
            assigned += tab.trades.size();
            definition.tabs.add(tab);
        }
        if (assigned != trades.getTrades()
            .size()) throw new IOException("基础默认贸易存在无对应页签的交易");
        return definition;
    }

    static String resource(String file) throws IOException {
        try (java.io.InputStream input = DefaultTradeSources.class.getClassLoader()
            .getResourceAsStream("assets/gtit/bqtrades/" + file)) {
            if (input == null) throw new IOException("缺少基础默认贸易资源: " + file);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void source(NekoPageEntry page, TradePresetDefinition definition, boolean builtin) {
        page.setSource(PageSourceIdentity.presetSource(definition.id));
        sourceMetadata(page, definition, builtin);
    }

    private static void sourceMetadata(NekoPageEntry page, TradePresetDefinition definition, boolean builtin) {
        page.setPresetBuiltin(builtin);
        page.setSourcePresetId(definition.id);
        page.setSourcePresetName(definition.name);
        String item = definition.icon == null ? null : definition.icon.item;
        boolean supplied = item != null && item.matches("[^\\s:]+:[^\\s:]+");
        // Migration runs before mod item registration; registry misses are handled by the display fallback.
        page.setSourcePresetIconItem(supplied ? item : "minecraft:book");
        page.setSourcePresetIconMeta(supplied ? definition.icon.meta : 0);
        page.setSourcePresetIconNbt(supplied && definition.icon.nbtBase64 != null ? definition.icon.nbtBase64 : "");
    }

    private static TradePresetDefinition installedBaseline(String id) throws IOException {
        return install(bundled(id));
    }

    static TradePresetDefinition install(TradePresetDefinition result) {
        String id = result.id;
        for (TradePresetDefinition.Tab tab : result.tabs) {
            tab.page.setId(TradePresetLayout.pageId(id, tab.page.getId()));
            tab.page.setDefault(false);
            source(tab.page, result, true);
            for (NekoTradeEntry entry : tab.trades) {
                entry.setId(TradePresetLayout.tradeId(id, entry.getId()));
                entry.setTabId(tab.page.getId());
                entry.setDefaultEntry(true);
                entry.setPresetBuiltin(true);
                entry.setStrictBq(!BASE_ID.equals(id));
            }
        }
        return result;
    }

    static TradePresetDefinition installed(String id, Path root) throws IOException {
        TradePresetDefinition result = installedBaseline(id);
        Path override = new PresetFileTransaction(root).checked(OVERRIDES + id + ".json");
        if (!Files.exists(override)) return result;
        applyOverride(result, TradePresetStore.GSON.fromJson(read(override), TradePresetDefinition.class));
        return result;
    }

    private static void applyOverride(TradePresetDefinition result, TradePresetDefinition edited) throws IOException {
        validateOverride(result.id, edited);
        for (TradePresetDefinition.Tab tab : edited.tabs) {
            sourceMetadata(tab.page, result, true);
            tab.page.ensureSource();
            for (NekoTradeEntry entry : tab.trades) {
                entry.setTabId(tab.page.getId());
                // Preserve the independent flag: user additions on default pages are not stock trades.
                entry.setPresetBuiltin(true);
            }
        }
        result.tabs = edited.tabs;
    }

    static void validateOverride(String id, TradePresetDefinition edited) throws IOException {
        if (edited == null || !id.equals(edited.id) || edited.tabs == null || edited.schemaVersion != 1)
            throw new IOException("默认贸易覆盖配置损坏: " + id);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (TradePresetDefinition.Tab tab : edited.tabs) {
            if (tab == null || tab.page == null
                || tab.trades == null
                || !id.equals(TradePresetLayout.builtinId(tab.page.getId()))
                || !seen.add(tab.page.getId())) throw new IOException("默认贸易覆盖页签来源不匹配: " + id);
            for (NekoTradeEntry entry : tab.trades) {
                if (entry == null) throw new IOException("默认贸易覆盖含空交易: " + id);
                entry.validateSchedule();
            }
        }
    }

    static List<String> selected(Path root) throws IOException {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.add(BASE_ID);
        Path state = new PresetFileTransaction(root).checked("config/gtit/trade/preset_state.json");
        if (Files.exists(state)) {
            JsonObject object = new JsonParser().parse(read(state))
                .getAsJsonObject();
            if (object.has("selectedIds")) for (JsonElement id : object.getAsJsonArray("selectedIds")) {
                if (TradePresetStore.BUILTIN_IDS.contains(id.getAsString())) ids.add(id.getAsString());
            }
        }
        return new ArrayList<>(ids);
    }

    public static List<NekoPageEntry> pages() throws IOException {
        return pages(TradeConfigPaths.gameRoot());
    }

    static List<NekoPageEntry> pages(Path root) throws IOException {
        List<NekoPageEntry> pages = new ArrayList<>();
        if (DefaultContentConfig.loadDefaultTradeGroups()) for (String id : selected(root)) {
            for (TradePresetDefinition.Tab tab : installed(id, root).tabs) pages.add(tab.page);
        }
        return pages;
    }

    public static List<NekoTradeEntry> trades() throws IOException {
        return trades(TradeConfigPaths.gameRoot());
    }

    static List<NekoTradeEntry> trades(Path root) throws IOException {
        List<NekoTradeEntry> trades = new ArrayList<>();
        if (DefaultContentConfig.loadDefaultTradeGroups()) for (String id : selected(root)) {
            for (TradePresetDefinition.Tab tab : installed(id, root).tabs) trades.addAll(tab.trades);
        }
        return trades;
    }

    /** Capture full edited groups so deleted trades also persist, while skipping byte-equivalent jar data. */
    public static void saveTrades(List<NekoTradeEntry> trades) throws IOException {
        saveTrades(TradeConfigPaths.gameRoot(), trades);
    }

    static void saveTrades(Path root, List<NekoTradeEntry> trades) throws IOException {
        Map<String, byte[]> changes = planTradeChanges(root, trades);
        if (!changes.isEmpty()) new PresetFileTransaction(root).commit(changes);
    }

    /** Stage overrides together with ordinary tab files in the same existing rollback journal. */
    public static Map<String, byte[]> planTradeChanges(List<NekoTradeEntry> trades) throws IOException {
        return planTradeChanges(TradeConfigPaths.gameRoot(), trades);
    }

    /** Keep the installed tab and neighbouring tabs intact, including inactive caravan slots. */
    public static List<NekoTradeEntry> planClearOffers(int tabId, Map<String, byte[]> changes) throws IOException {
        Path root = TradeConfigPaths.gameRoot();
        String id = TradePresetLayout.builtinId(tabId);
        if (!DefaultContentConfig.loadDefaultTradeGroups() || !selected(root).contains(id))
            return java.util.Collections.emptyList();
        String relative = OVERRIDES + id + ".json";
        Path override = new PresetFileTransaction(root).checked(relative);
        TradePresetDefinition edited = installedBaseline(id);
        JsonObject raw;
        if (Files.exists(override)) {
            raw = new JsonParser().parse(read(override))
                .getAsJsonObject();
            applyOverride(edited, TradePresetStore.GSON.fromJson(raw, TradePresetDefinition.class));
        } else {
            raw = TradePresetStore.GSON.toJsonTree(edited)
                .getAsJsonObject();
        }
        // Patch the original document so even extension fields on sibling tabs survive.
        for (int i = 0; i < edited.tabs.size(); i++) {
            TradePresetDefinition.Tab tab = edited.tabs.get(i);
            if (tab.page.getId() != tabId || !tab.page.canAddOffer()) continue;
            raw.getAsJsonArray("tabs")
                .get(i)
                .getAsJsonObject()
                .add("trades", new JsonArray());
            changes.put(relative, bytes(raw));
            return tab.trades;
        }
        return java.util.Collections.emptyList();
    }

    private static Map<String, byte[]> planTradeChanges(Path root, List<NekoTradeEntry> trades) throws IOException {
        if (!DefaultContentConfig.loadDefaultTradeGroups()) return new LinkedHashMap<>();
        Map<String, String> originalOwners = new LinkedHashMap<>();
        for (String id : TradePresetStore.BUILTIN_IDS) for (TradePresetDefinition.Tab tab : bundled(id).tabs) {
            for (NekoTradeEntry entry : tab.trades)
                originalOwners.put(TradePresetLayout.tradeId(id, entry.getId()), id);
        }
        for (NekoTradeEntry entry : trades) {
            String destination = TradePresetLayout.builtinId(entry.getTabId());
            String original = originalOwners.get(entry.getId());
            // A moved stock trade becomes an independent edit; restoring its old group cannot create duplicate IDs.
            if (original != null && !original.equals(destination)) {
                entry.setId(
                    java.util.UUID.randomUUID()
                        .toString());
                entry.setDefaultEntry(false);
            }
            if (destination != null || original != null || entry.isDefaultEntry() || entry.isPresetBuiltin()) {
                // Moving out detaches stock content; moving in must never promote a custom entry to stock.
                if (destination == null) entry.setDefaultEntry(false);
                entry.setPresetBuiltin(destination != null);
            }
        }
        Map<String, byte[]> changes = new LinkedHashMap<>();
        for (String id : selected(root)) {
            TradePresetDefinition edited = installed(id, root);
            for (TradePresetDefinition.Tab tab : edited.tabs) {
                tab.trades = new ArrayList<>();
                for (NekoTradeEntry entry : trades) if (entry.getTabId() == tab.page.getId()) tab.trades.add(entry);
            }
            changedOverride(id, edited, root, changes);
        }
        return changes;
    }

    public static void savePages(List<NekoPageEntry> pages) throws IOException {
        savePages(TradeConfigPaths.gameRoot(), pages);
    }

    static void savePages(Path root, List<NekoPageEntry> pages) throws IOException {
        Map<String, byte[]> changes = new LinkedHashMap<>();
        planPageChanges(root, pages, changes);
        if (!changes.isEmpty()) new PresetFileTransaction(root).commit(changes);
    }

    /** Stage page metadata on top of already staged trade edits to the same builtin override. */
    public static void planPageChanges(List<NekoPageEntry> pages, Map<String, byte[]> changes) throws IOException {
        planPageChanges(TradeConfigPaths.gameRoot(), pages, changes);
    }

    private static void planPageChanges(Path root, List<NekoPageEntry> pages, Map<String, byte[]> changes)
        throws IOException {
        if (!DefaultContentConfig.loadDefaultTradeGroups()) return;
        for (String id : selected(root)) {
            String path = OVERRIDES + id + ".json";
            TradePresetDefinition edited = !changes.containsKey(path) ? installed(id, root)
                : changes.get(path) == null ? installedBaseline(id)
                    : TradePresetStore.GSON
                        .fromJson(new String(changes.get(path), StandardCharsets.UTF_8), TradePresetDefinition.class);
            for (TradePresetDefinition.Tab tab : edited.tabs) {
                for (NekoPageEntry page : pages) if (page.getId() == tab.page.getId()) {
                    tab.page = page;
                    break;
                }
            }
            edited.tabs.removeIf(
                tab -> pages.stream()
                    .noneMatch(page -> page.getId() == tab.page.getId()));
            changedOverride(id, edited, root, changes);
        }
    }

    private static void changedOverride(String id, TradePresetDefinition edited, Path root, Map<String, byte[]> changes)
        throws IOException {
        // Generate the jar baseline without reading the override, using its local source identities.
        TradePresetDefinition baseline = installedBaseline(id);
        String path = OVERRIDES + id + ".json";
        byte[] value = TradePresetStore.GSON.toJsonTree(baseline)
            .equals(TradePresetStore.GSON.toJsonTree(edited)) ? null : bytes(edited);
        Path target = new PresetFileTransaction(root).checked(path);
        if (value == null ? Files.exists(target)
            : !Files.exists(target) || !Arrays.equals(Files.readAllBytes(target), value)) changes.put(path, value);
    }

    public static void reset() throws IOException {
        reset(TradeConfigPaths.gameRoot());
    }

    public static void resetGroup(String id) throws IOException {
        if (!TradePresetStore.BUILTIN_IDS.contains(id)) throw new IllegalArgumentException("未知默认贸易组");
        reset(TradeConfigPaths.gameRoot(), java.util.Collections.singletonList(id));
    }

    static void reset(Path root) throws IOException {
        reset(root, TradePresetStore.BUILTIN_IDS);
    }

    private static void reset(Path root, List<String> ids) throws IOException {
        Map<String, byte[]> changes = new LinkedHashMap<>();
        PresetFileTransaction files = new PresetFileTransaction(root);
        for (String id : ids)
            if (Files.exists(files.checked(OVERRIDES + id + ".json"))) changes.put(OVERRIDES + id + ".json", null);
        if (!changes.isEmpty()) files.commit(changes);
    }

    static String read(Path path) throws IOException {
        if (Files.size(path) > 16L * 1024 * 1024) throw new IOException("贸易配置超过16MiB");
        String value = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        com.miaokatze.gtit.trade.NekoTradeJson.validateDepth(value);
        return value;
    }

    static byte[] bytes(Object value) {
        return TradePresetStore.GSON.toJson(value)
            .getBytes(StandardCharsets.UTF_8);
    }
}

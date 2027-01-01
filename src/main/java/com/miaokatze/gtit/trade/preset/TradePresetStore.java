// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoTradeConfig;
import com.miaokatze.gtit.trade.NekoTradeEntry;
import com.miaokatze.gtit.trade.NekoTradeJson;

/** Server-side filesystem model. No player, network or client filesystem access lives here. */
final class TradePresetStore {

    static final List<String> BUILTIN_IDS = TradePresetLayout.BUILTINS;
    static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .serializeNulls()
        .disableHtmlEscaping()
        .create();
    private static final String STATE_PATH = "config/gtit/trade/preset_state.json";
    private final PresetFileTransaction files;
    private final Map<String, TradePresetDefinition> presets = new LinkedHashMap<>();
    // Built-in definitions only change on catalog reload. User overrides are read per snapshot.
    private final Map<String, String> builtinFingerprints = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> builtinNotices = new ArrayList<>();
    private State state;

    TradePresetStore(Path gameRoot) throws IOException {
        this(gameRoot, MarketRefresh.bundledVersion());
    }

    TradePresetStore(Path gameRoot, int refreshVersion) throws IOException {
        files = new PresetFileTransaction(gameRoot);
        files.recover();
        boolean refresh = MarketRefresh.pending(files, refreshVersion);
        Path statePath = files.checked(STATE_PATH);
        boolean fresh = !Files.exists(statePath);
        state = fresh ? new State() : GSON.fromJson(read(statePath), State.class);
        if (state == null || state.selectedIds == null
            || state.ownedTabs == null
            || state.appliedFingerprints == null
            || state.pageIds == null
            || state.revision < 0) {
            throw new IOException("预设状态文件损坏，已停止写入以保护已有配置");
        }
        migrateDefaultStorage();
        PageSourceIdentity.migrate(gameRoot);
        // The additive migration also updates ownership snapshots; use those for safe uninstall equality.
        if (Files.exists(statePath)) state = GSON.fromJson(read(statePath), State.class);
        reload(refresh ? refreshVersion : 0, fresh);
    }

    void reload() throws IOException {
        reload(0, false);
    }

    private void reload(int refreshVersion, boolean fresh) throws IOException {
        Map<String, TradePresetDefinition> previousCatalog = new LinkedHashMap<>(presets);
        List<String> previousErrors = new ArrayList<>(errors);
        try {
            files.recover();
            builtinFingerprints.clear();
            presets.clear();
            errors.clear();
            Path directory = files.checked("MiaoTrade/gtit-ae-basic.json")
                .getParent();
            Files.createDirectories(directory);
            Set<String> stock = new HashSet<>();
            for (String id : BUILTIN_IDS) {
                TradePresetDefinition preset = DefaultTradeSources.bundled(id);
                validate(preset);
                if (!id.equals(preset.id) || preset.tabs.isEmpty()) throw new IOException("内置贸易组缺少页签或 id 不符: " + id);
                for (TradePresetDefinition.Tab tab : preset.tabs) {
                    TradePresetLayout.pageId(id, tab.page.getId());
                    for (NekoTradeEntry entry : tab.trades)
                        if (!stock.add(TradePresetLayout.tradeId(id, entry.getId())))
                            throw new IOException("内置贸易历史 ID 重复: " + id + "/" + entry.getId());
                }
                presets.put(id, preset);
            }
            List<Path> paths = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "*.json")) {
                for (Path path : stream) paths.add(path);
            }
            paths.sort(
                Comparator.comparing(
                    path -> path.getFileName()
                        .toString()));
            for (Path path : paths) {
                try {
                    Path checked = files.checked("MiaoTrade/" + path.getFileName());
                    JsonObject source = new JsonParser().parse(read(checked))
                        .getAsJsonObject();
                    validateRawIds(source);
                    TradePresetDefinition preset = GSON.fromJson(source, TradePresetDefinition.class);
                    validate(preset);
                    if (!path.getFileName()
                        .toString()
                        .equals(preset.id + ".json")) {
                        throw new IllegalArgumentException("文件名必须与 id 一致");
                    }
                    if (BUILTIN_IDS.contains(preset.id))
                        throw new IllegalArgumentException("此 id 由 jar 默认贸易保留，请另存自定义 id");
                    if (presets.putIfAbsent(preset.id, preset) != null) {
                        throw new IllegalArgumentException("重复预设 id: " + preset.id);
                    }
                } catch (IOException | RuntimeException invalid) {
                    errors.add(path.getFileName() + ": " + invalid.getMessage());
                }
            }
            for (String selected : state.selectedIds) {
                if (!presets.containsKey(selected)) errors.add("已启用预设文件缺失或无效: " + selected + "（已有配置已保留）");
            }
            String fingerprint = fingerprint();
            boolean offerTech = (fresh || refreshVersion > 0) && !state.techCaravanOffered
                && BUILTIN_IDS.contains(TradePresetLayout.TECH);
            if (offerTech || refreshVersion > 0
                || !fingerprint.equals(state.catalogFingerprint)
                || !state.aeUpgradePriceMigrated) {
                State next = GSON.fromJson(GSON.toJson(state), State.class);
                next.catalogFingerprint = fingerprint;
                next.revision++;
                Map<String, byte[]> changes = new LinkedHashMap<>();
                if (offerTech) {
                    String id = TradePresetLayout.TECH;
                    if (!next.selectedIds.contains(id)) next.selectedIds.add(id);
                    next.appliedFingerprints.put(id, currentFingerprint(id));
                    next.techCaravanOffered = true;
                }
                if (refreshVersion > 0) {
                    MarketRefresh.stage(files, refreshVersion, presets, changes);
                    // The full baseline already includes the earlier, targeted AE price change.
                    next.aeUpgradePriceMigrated = true;
                    recordBuiltinFingerprints(next);
                } else {
                    if (!next.aeUpgradePriceMigrated) migrateAeUpgradePrice(next, changes);
                    if (!fresh && !state.caravanStockExtended) migrateCaravanOrders(next, changes);
                }
                next.caravanOrdersExpanded = true;
                next.caravanStockExtended = true;
                changes.put(STATE_PATH, bytes(next));
                files.commit(changes);
                state = next;
                if (refreshVersion > 0) builtinNotices.add(
                    "已刷新默认贸易和内置预设（第 " + refreshVersion + " 版），旧覆盖文件备份在 config/gtit/trade/default_migration_backup。");
            }
        } catch (IOException | RuntimeException failure) {
            builtinFingerprints.clear();
            presets.clear();
            presets.putAll(previousCatalog);
            errors.clear();
            errors.addAll(previousErrors);
            throw failure;
        }
    }

    /** Advance the exact prior catalog without resetting a full-group override, including deleted offers. */
    private void migrateCaravanOrders(State next, Map<String, byte[]> changes) throws IOException {
        for (String id : Arrays.asList(TradePresetLayout.TECH, "gtit-caravan-world")) {
            if (!BUILTIN_IDS.contains(id) || !selected(id) && !overridden(id)) continue;
            TradePresetDefinition prior = DefaultTradeSources.bundled(id);
            Set<String> additions = new HashSet<>();
            for (TradePresetDefinition.Tab tab : prior.tabs) {
                tab.trades.removeIf(entry -> {
                    // A pre-expansion save needs both waves. Never resurrect a removed first-wave offer.
                    String key = entry.getId();
                    if (!key.startsWith(id + "-v8f-") && (state.caravanOrdersExpanded || !key.startsWith(id + "-v8b-")))
                        return false;
                    additions.add(TradePresetLayout.tradeId(id, entry.getId()));
                    return true;
                });
            }
            if (additions.isEmpty()) continue;
            String previous = definitionFingerprint(prior);
            if (selected(id) && !next.appliedFingerprints.replace(id, previous, currentFingerprint(id))) continue;
            if (!overridden(id)) continue;
            String path = DefaultTradeSources.OVERRIDES + id + ".json";
            JsonObject edited = new JsonParser().parse(read(files.checked(path)))
                .getAsJsonObject();
            DefaultTradeSources.validateOverride(id, GSON.fromJson(edited, TradePresetDefinition.class));
            Map<Integer, JsonArray> targets = new LinkedHashMap<>();
            boolean expanded = false;
            for (JsonElement element : edited.getAsJsonArray("tabs")) {
                JsonObject tab = element.getAsJsonObject();
                JsonArray trades = tab.getAsJsonArray("trades");
                targets.put(
                    tab.getAsJsonObject("page")
                        .get("id")
                        .getAsInt(),
                    trades);
                for (JsonElement trade : trades) if (additions.contains(
                    trade.getAsJsonObject()
                        .get("id")
                        .getAsString()))
                    expanded = true;
            }
            // Also respect deletions on a disabled preset, which does not carry an applied fingerprint.
            if (expanded) continue;
            TradePresetDefinition fresh = DefaultTradeSources.install(DefaultTradeSources.bundled(id));
            for (TradePresetDefinition.Tab tab : fresh.tabs) {
                JsonArray target = targets.get(tab.page.getId());
                if (target == null) continue;
                int last = -1;
                for (JsonElement offer : target) {
                    JsonElement order = offer.getAsJsonObject()
                        .get("orderId");
                    if (order != null) last = Math.max(last, order.getAsInt());
                }
                for (NekoTradeEntry entry : tab.trades) {
                    if (!additions.contains(entry.getId())) continue;
                    last = Math.max(entry.getOrderId(), Math.addExact(last, 1));
                    entry.setOrderId(last);
                    target.add(GSON.toJsonTree(entry));
                }
            }
            changes.put(path, bytes(edited));
        }
    }

    // Overrides snapshot an entire group, even when only an unrelated offer was edited.
    // Advance the matching fingerprint with the price so reselecting cannot reset those edits.
    private void migrateAeUpgradePrice(State next, Map<String, byte[]> changes) throws IOException {
        next.aeUpgradePriceMigrated = true;
        String id = "gtit-ae-advanced";
        if (!selected(id) && !overridden(id)) return;
        TradePresetDefinition previous = DefaultTradeSources.bundled(id);
        NekoTradeEntry upgrade = previous.tabs.stream()
            .flatMap(tab -> tab.trades.stream())
            .filter(entry -> "gtit-ae-advanced-full-e8e4652324f6".equals(entry.getId()))
            .findFirst()
            .orElse(null);
        if (upgrade == null) return;
        int price = upgrade.getCurrency()
            .getAmount();
        upgrade.getCurrency()
            .setAmount(2);
        next.appliedFingerprints.replace(id, definitionFingerprint(previous), currentFingerprint(id));
        if (!overridden(id)) return;

        DefaultTradeSources.install(previous);
        JsonElement stock = GSON.toJsonTree(upgrade);
        JsonObject legacy = GSON.toJsonTree(upgrade)
            .getAsJsonObject();
        omitUnsetMarket(legacy);
        String path = "config/gtit/trade/default_overrides/" + id + ".json";
        JsonObject edited = new JsonParser().parse(read(files.checked(path)))
            .getAsJsonObject();
        if (!GSON.toJsonTree(id)
            .equals(edited.get("id")) || !edited.has("tabs")) return;
        for (JsonElement tab : edited.getAsJsonArray("tabs")) {
            if (tab.getAsJsonObject()
                .getAsJsonObject("page")
                .get("id")
                .getAsInt() != upgrade.getTabId()) continue;
            for (JsonElement entry : tab.getAsJsonObject()
                .getAsJsonArray("trades")) {
                if (!stock.equals(entry) && !legacy.equals(entry)) continue;
                entry.getAsJsonObject()
                    .getAsJsonObject("currency")
                    .addProperty("amount", price);
                changes.put(path, bytes(edited));
                return;
            }
        }
    }

    long revision() {
        return state.revision;
    }

    Collection<TradePresetDefinition> definitions() {
        return presets.values();
    }

    List<String> errors() {
        List<String> result = new ArrayList<>(errors);
        result.addAll(builtinNotices);
        return result;
    }

    List<String> builtinNotices() {
        return new ArrayList<>(builtinNotices);
    }

    boolean selected(String id) {
        return state.selectedIds.contains(id);
    }

    boolean overridden(String id) throws IOException {
        return BUILTIN_IDS.contains(id)
            && Files.exists(files.checked("config/gtit/trade/default_overrides/" + id + ".json"));
    }

    private String currentFingerprint(String id) {
        if (!BUILTIN_IDS.contains(id)) return definitionFingerprint(presets.get(id));
        return builtinFingerprints.computeIfAbsent(id, key -> definitionFingerprint(presets.get(key)));
    }

    boolean defaultUpdateAvailable(String id) {
        return BUILTIN_IDS.contains(id) && selected(id)
            && !currentFingerprint(id).equals(state.appliedFingerprints.get(id));
    }

    void resetDefaults() throws IOException {
        Map<String, byte[]> changes = new LinkedHashMap<>();
        for (String id : BUILTIN_IDS)
            if (overridden(id)) changes.put("config/gtit/trade/default_overrides/" + id + ".json", null);
        State next = GSON.fromJson(GSON.toJson(state), State.class);
        next.revision++;
        recordBuiltinFingerprints(next);
        changes.put(STATE_PATH, bytes(next));
        files.commit(changes);
        state = next;
    }

    private void recordBuiltinFingerprints(State next) {
        for (String id : next.selectedIds)
            if (BUILTIN_IDS.contains(id)) next.appliedFingerprints.put(id, currentFingerprint(id));
    }

    List<String> selectedIds() {
        return new ArrayList<>(state.selectedIds);
    }

    // Share the parsed override and bundled pages across the three parts of one management snapshot.
    final class Installed {

        private final Map<String, TradePresetDefinition> loaded = new LinkedHashMap<>();

        private TradePresetDefinition group(String id) throws IOException {
            TradePresetDefinition definition = loaded.get(id);
            if (definition == null) {
                definition = DefaultTradeSources.installed(id, files.root());
                loaded.put(id, definition);
            }
            return definition;
        }

        int installedTradeCount() throws IOException {
            int count = 0;
            for (OwnedTab owned : state.ownedTabs) {
                Path path = files.checked(tabPath(owned.tabId));
                if (!Files.exists(path)) continue;
                NekoTradeConfig.NekoTradeData data = GSON.fromJson(read(path), NekoTradeConfig.NekoTradeData.class);
                if (data != null && data.getTrades() != null) count += data.getTrades()
                    .size();
            }
            for (String id : state.selectedIds) if (BUILTIN_IDS.contains(id)) {
                for (TradePresetDefinition.Tab tab : group(id).tabs) count += tab.trades.size();
            }
            return count;
        }

        List<Integer> installedTabs(String id) {
            List<Integer> ids = new ArrayList<>();
            for (OwnedTab owned : state.ownedTabs) if (id.equals(owned.presetId)) ids.add(owned.tabId);
            if (BUILTIN_IDS.contains(id) && state.selectedIds.contains(id)) {
                try {
                    for (TradePresetDefinition.Tab tab : group(id).tabs) ids.add(tab.page.getId());
                } catch (IOException failure) {
                    throw new IllegalStateException(failure);
                }
            }
            return ids;
        }

        List<NekoPageEntry> pages() throws IOException {
            JsonArray pages = readPages().getAsJsonArray("pages");
            List<NekoPageEntry> result = new ArrayList<>();
            for (JsonElement page : pages) result.add(GSON.fromJson(page, NekoPageEntry.class));
            if (DefaultContentConfig.loadDefaultTradeGroups())
                for (String id : DefaultTradeSources.selected(files.root())) {
                    for (TradePresetDefinition.Tab tab : group(id).tabs) result.add(tab.page);
                }
            return result;
        }
    }

    int installedTradeCount() throws IOException {
        return new Installed().installedTradeCount();
    }

    List<Integer> installedTabs(String id) {
        return new Installed().installedTabs(id);
    }

    List<NekoPageEntry> pages() throws IOException {
        return new Installed().pages();
    }

    void select(long expectedRevision, List<String> ids, DefinitionValidator validator) throws IOException {
        List<String> requestedIds = new ArrayList<>(ids);
        if (!requestedIds.contains(DefaultTradeSources.BASE_ID)) requestedIds.add(0, DefaultTradeSources.BASE_ID);
        LinkedHashSet<String> requested = validateSelection(requestedIds, presets, validator);
        Set<String> refresh = new HashSet<>();
        for (String id : requested) {
            if (state.selectedIds.contains(id) && !currentFingerprint(id).equals(state.appliedFingerprints.get(id))) {
                refresh.add(id);
            }
        }
        if (new HashSet<>(state.selectedIds).equals(requested) && refresh.isEmpty()) return;
        checkRevision(expectedRevision);
        Map<String, byte[]> changes = new LinkedHashMap<>();
        for (String id : refresh)
            if (BUILTIN_IDS.contains(id)) changes.put("config/gtit/trade/default_overrides/" + id + ".json", null);
        commitSelection(requested, refresh, changes, state.catalogFingerprint);
    }

    void save(long expectedRevision, TradePresetDefinition definition, List<Integer> tabIds, boolean replace,
        DefinitionValidator validator) throws IOException {
        save(expectedRevision, definition, tabIds, replace, null, true, validator);
    }

    void save(long expectedRevision, TradePresetDefinition definition, List<Integer> tabIds, boolean replace,
        String sourceId, boolean replaceTabs, DefinitionValidator validator) throws IOException {
        checkRevision(expectedRevision);
        validId(definition.id);
        if (BUILTIN_IDS.contains(definition.id)) throw new IllegalArgumentException("内置模板请使用新 id 另存");
        if (Files.exists(files.checked("MiaoTrade/" + definition.id + ".json")) != replace
            || (replace && !presets.containsKey(definition.id))) {
            throw new IllegalArgumentException(replace ? "待编辑预设不存在" : "预设 id 已存在，请使用其他 id");
        }
        if (replaceTabs) {
            definition.tabs = exportTabs(tabIds);
        } else {
            validId(sourceId);
            TradePresetDefinition source = presets.get(sourceId);
            if (source == null) throw new IllegalArgumentException("源预设不存在或未正确读取: " + sourceId);
            definition.tabs = GSON.fromJson(GSON.toJson(source), TradePresetDefinition.class).tabs;
            for (TradePresetDefinition.Tab tab : definition.tabs) {
                tab.page.setDefault(false);
                tab.page.setPresetBuiltin(false);
                for (NekoTradeEntry trade : tab.trades) {
                    trade.setDefaultEntry(false);
                    trade.setPresetBuiltin(false);
                }
            }
        }
        validate(definition);
        // An export may intentionally contain dependencies unavailable on this server; selection checks them.
        TradePresetDefinition previous = presets.put(definition.id, definition);
        try {
            Map<String, byte[]> changes = new LinkedHashMap<>();
            changes.put("MiaoTrade/" + definition.id + ".json", bytes(definition));
            LinkedHashSet<String> requested = new LinkedHashSet<>(state.selectedIds);
            if (requested.contains(definition.id)) validateSelection(new ArrayList<>(requested), presets, validator);
            commitSelection(requested, new HashSet<>(Arrays.asList(definition.id)), changes, fingerprint());
        } catch (IOException | RuntimeException failure) {
            if (previous == null) presets.remove(definition.id);
            else presets.put(definition.id, previous);
            throw failure;
        }
    }

    private List<TradePresetDefinition.Tab> exportTabs(List<Integer> tabIds) throws IOException {
        if (tabIds == null || tabIds.isEmpty() || tabIds.size() > 128) {
            throw new IllegalArgumentException("请选择 1–128 个现有标签页");
        }
        List<TradePresetDefinition.Tab> result = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        Map<Integer, NekoPageEntry> available = new LinkedHashMap<>();
        for (NekoPageEntry page : pages()) available.put(page.getId(), page);
        for (Integer tabId : tabIds) {
            if (tabId == null || !seen.add(tabId) || !available.containsKey(tabId)) {
                throw new IllegalArgumentException("标签页不存在或重复: " + tabId);
            }
            TradePresetDefinition.Tab tab = new TradePresetDefinition.Tab();
            tab.page = GSON.fromJson(GSON.toJson(available.get(tabId)), NekoPageEntry.class);
            tab.page.setId(result.size() + 1);
            tab.page.setDefault(false);
            tab.page.setPresetBuiltin(false);
            if (TradePresetLayout.builtinId(tabId) != null) {
                for (NekoTradeEntry entry : DefaultTradeSources.trades(files.root()))
                    if (entry.getTabId() == tabId) tab.trades.add(entry);
            } else if (Files.exists(files.checked(tabPath(tabId)))) {
                Path source = files.checked(tabPath(tabId));
                NekoTradeConfig.TabFileData data = GSON.fromJson(read(source), NekoTradeConfig.TabFileData.class);
                if (data == null || data.getTrades() == null) throw new IOException("待导出标签页交易文件损坏");
                tab.trades = data.getTrades();
            }
            for (NekoTradeEntry trade : tab.trades) {
                trade.setDefaultEntry(false);
                trade.setPresetBuiltin(false);
            }
            result.add(tab);
        }
        return result;
    }

    private void commitSelection(LinkedHashSet<String> selected, Set<String> refresh, Map<String, byte[]> changes,
        String catalogFingerprint) throws IOException {
        State next = GSON.fromJson(GSON.toJson(state), State.class);
        next.layoutVersion = 3;
        JsonObject pages = readPages();
        JsonArray pageList = pages.getAsJsonArray("pages");
        for (NekoPageEntry page : DefaultTradeSources.pages(files.root())) removePage(pageList, page.getId());
        Set<Integer> used = new HashSet<>();
        for (JsonElement page : pageList) used.add(
            page.getAsJsonObject()
                .get("id")
                .getAsInt());
        // Include orphan user files, which must never be overwritten when edited presets detach.
        Path tradesDirectory = files.checked(tabPath(1))
            .getParent();
        if (Files.exists(tradesDirectory)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(tradesDirectory, "tab_*.json")) {
                for (Path path : stream) {
                    String name = path.getFileName()
                        .toString();
                    try {
                        used.add(Integer.parseInt(name.substring(4, name.length() - 5)));
                    } catch (NumberFormatException ignored) {
                        // Unrelated malformed filenames are never changed.
                    }
                }
            }
        }
        // Hand-written or orphan overlay files have no ownership record; never overwrite them implicitly.
        Path managedDirectory = files.checked(TradePresetLayout.tabPath(-100001))
            .getParent();
        if (Files.exists(managedDirectory)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(managedDirectory, "tab_*.json")) {
                for (Path path : stream) {
                    String name = path.getFileName()
                        .toString();
                    try {
                        used.add(Integer.parseInt(name.substring(4, name.length() - 5)));
                    } catch (NumberFormatException ignored) {
                        // Malformed unrelated filenames are left alone.
                    }
                }
            }
        }
        List<OwnedTab> retained = new ArrayList<>();
        Set<String> installed = new HashSet<>(state.selectedIds);
        for (OwnedTab owned : state.ownedTabs) {
            if (selected.contains(owned.presetId) && !refresh.contains(owned.presetId)) {
                retained.add(owned);
                continue;
            }
            // Only remove a tab when both its page metadata and its complete trade file are unchanged.
            // An edited tab is detached from ownership and remains a normal user tab forever.
            JsonElement currentPage = findPage(pageList, owned.tabId);
            Path tradeFile = files.checked(tabPath(owned.tabId));
            JsonElement currentTrades = Files.exists(tradeFile) ? new JsonParser().parse(read(tradeFile)) : null;
            if (owned.page.equals(currentPage) && sameTrades(owned.trades, currentTrades)) {
                removePage(pageList, owned.tabId);
                changes.put(tabPath(owned.tabId), null);
                if (TradePresetLayout.isManagedPage(owned.tabId)) used.remove(owned.tabId);
            } else {
                // Detach customized defaults into the positive user namespace before removing the overlay.
                int detachedId = owned.tabId;
                if (TradePresetLayout.isManagedPage(owned.tabId)) {
                    detachedId = allocateUserId(used);
                    used.add(detachedId);
                    removePage(pageList, owned.tabId);
                    changes.put(tabPath(owned.tabId), null);
                    used.remove(owned.tabId);
                    if (currentPage != null) {
                        currentPage.getAsJsonObject()
                            .addProperty("id", detachedId);
                        pageList.add(currentPage);
                    }
                }
                if (currentPage != null) {
                    currentPage.getAsJsonObject()
                        .addProperty("presetBuiltin", false);
                    currentPage.getAsJsonObject()
                        .addProperty("isDefault", false);
                    currentPage.getAsJsonObject()
                        .addProperty("source", "CUSTOM");
                }
                if (currentTrades != null && currentTrades.isJsonObject()
                    && currentTrades.getAsJsonObject()
                        .has("trades")) {
                    currentTrades.getAsJsonObject()
                        .addProperty("tabId", detachedId);
                    for (JsonElement entry : currentTrades.getAsJsonObject()
                        .getAsJsonArray("trades")) {
                        JsonObject trade = entry.getAsJsonObject();
                        trade.addProperty("presetBuiltin", false);
                        trade.addProperty("defaultEntry", false);
                        trade.addProperty("tabId", detachedId);
                        if (TradePresetLayout.isManagedPage(owned.tabId)) trade.addProperty(
                            "id",
                            UUID.randomUUID()
                                .toString());
                    }
                    changes.put(tabPath(detachedId), bytes(currentTrades));
                }
            }
        }
        next.ownedTabs = retained;
        for (String id : selected) {
            if (BUILTIN_IDS.contains(id)) continue;
            if (installed.contains(id) && !refresh.contains(id)) continue;
            TradePresetDefinition preset = presets.get(id);
            if (preset == null) throw new IllegalArgumentException("预设不存在: " + id);
            for (TradePresetDefinition.Tab sourceTab : preset.tabs) {
                String pageKey = id + ":" + sourceTab.page.getId();
                Set<Integer> reserved = new HashSet<>(next.pageIds.values());
                reserved.addAll(used);
                int tabId = BUILTIN_IDS.contains(id) ? TradePresetLayout.pageId(id, sourceTab.page.getId())
                    : next.pageIds
                        .computeIfAbsent(pageKey, ignored -> TradePresetLayout.customPageId(pageKey, reserved));
                if (used.contains(tabId)) throw new IllegalArgumentException("默认贸易组标签页被非受管内容占用: " + tabId);
                used.add(tabId);
                NekoPageEntry page = GSON.fromJson(GSON.toJson(sourceTab.page), NekoPageEntry.class);
                page.setId(tabId);
                page.setDefault(false);
                DefaultTradeSources.source(page, preset, false);
                NekoTradeConfig.TabFileData trades = new NekoTradeConfig.TabFileData();
                trades.setTabId(tabId);
                List<NekoTradeEntry> entries = new ArrayList<>();
                for (int index = 0; index < sourceTab.trades.size(); index++) {
                    NekoTradeEntry entry = GSON
                        .fromJson(GSON.toJson(sourceTab.trades.get(index)), NekoTradeEntry.class);
                    entry.setId(TradePresetLayout.tradeId(id, entry.getId()));
                    entry.setTabId(tabId);
                    entry.setDefaultEntry(false);
                    entry.setPresetBuiltin(false);
                    entry.setStrictBq(true);
                    entries.add(entry);
                }
                trades.setTrades(entries);
                OwnedTab owned = new OwnedTab();
                owned.presetId = id;
                owned.tabId = tabId;
                owned.page = GSON.toJsonTree(page);
                owned.trades = GSON.toJsonTree(trades);
                next.ownedTabs.add(owned);
                pageList.add(owned.page);
                changes.put(tabPath(tabId), bytes(trades));
            }
        }
        next.selectedIds = new ArrayList<>(selected);
        next.appliedFingerprints.keySet()
            .retainAll(selected);
        for (String id : selected) {
            if (presets.containsKey(id) && (!installed.contains(id) || refresh.contains(id))) {
                next.appliedFingerprints.put(id, currentFingerprint(id));
            }
        }
        next.catalogFingerprint = catalogFingerprint;
        next.revision++;
        JsonObject userPages = GSON.fromJson(GSON.toJson(pages), JsonObject.class);
        JsonObject managedPages = new JsonObject();
        userPages.addProperty("version", 1);
        managedPages.addProperty("version", 1);
        JsonArray userList = new JsonArray();
        JsonArray managedList = new JsonArray();
        for (JsonElement page : pageList) {
            (TradePresetLayout.isManagedPage(
                page.getAsJsonObject()
                    .get("id")
                    .getAsInt()) ? managedList : userList).add(page);
        }
        userPages.add("pages", userList);
        managedPages.add("pages", managedList);
        changes.put("config/gtit/trade/pages.json", bytes(userPages));
        changes.put(TradePresetLayout.PAGES_PATH, bytes(managedPages));
        changes.put(STATE_PATH, bytes(next));
        files.commit(changes);
        state = next;
    }

    private JsonObject readPages() throws IOException {
        Path path = files.checked("config/gtit/trade/pages.json");
        if (!Files.exists(path)) throw new IOException("标签页配置尚未初始化");
        JsonObject data = new JsonParser().parse(read(path))
            .getAsJsonObject();
        if (!data.has("pages") || !data.get("pages")
            .isJsonArray()) throw new IOException("标签页配置损坏");
        Path managedPath = files.checked(TradePresetLayout.PAGES_PATH);
        if (Files.exists(managedPath)) {
            JsonObject managed = new JsonParser().parse(read(managedPath))
                .getAsJsonObject();
            for (JsonElement page : managed.getAsJsonArray("pages")) {
                if (!TradePresetLayout.isManagedPage(
                    page.getAsJsonObject()
                        .get("id")
                        .getAsInt())) {
                    throw new IOException("默认贸易组页签 ID 越界");
                }
                data.getAsJsonArray("pages")
                    .add(page);
            }
        }
        Set<Integer> seen = new HashSet<>();
        for (JsonElement page : data.getAsJsonArray("pages")) {
            int id = page.getAsJsonObject()
                .get("id")
                .getAsInt();
            if ((id <= 0 && !TradePresetLayout.isManagedPage(id)) || !seen.add(id))
                throw new IOException("标签页配置含非法或重复 id");
        }
        return data;
    }

    private static JsonElement findPage(JsonArray pages, int id) {
        for (JsonElement page : pages) if (page.getAsJsonObject()
            .get("id")
            .getAsInt() == id) return page;
        return null;
    }

    private static void removePage(JsonArray pages, int id) {
        java.util.Iterator<JsonElement> iterator = pages.iterator();
        while (iterator.hasNext()) {
            if (iterator.next()
                .getAsJsonObject()
                .get("id")
                .getAsInt() == id) iterator.remove();
        }
    }

    static void validate(TradePresetDefinition preset) {
        if (preset == null || preset.schemaVersion != 1) throw new IllegalArgumentException("预设 schemaVersion 必须为 1");
        validId(preset.id);
        if (preset.name == null || preset.name.trim()
            .isEmpty() || preset.name.length() > 128) {
            throw new IllegalArgumentException("预设名称须为 1–128 字符");
        }
        if (preset.description == null || preset.description.length() > 2048)
            throw new IllegalArgumentException("预设说明过长");
        if (preset.icon == null || preset.icon.item == null
            || preset.icon.item.length() > 256
            || preset.icon.nbtBase64 == null
            || preset.icon.nbtBase64.length() > 32768) {
            throw new IllegalArgumentException("预设图标数据无效或过大");
        }
        if (preset.mutuallyExclusiveIds == null || preset.mutuallyExclusiveIds.size() > 128) {
            throw new IllegalArgumentException("预设互斥列表无效");
        }
        Set<String> exclusions = new HashSet<>();
        for (String id : preset.mutuallyExclusiveIds) {
            validId(id);
            if (id.equals(preset.id) || !exclusions.add(id)) throw new IllegalArgumentException("互斥 id 重复或指向自身");
        }
        if (preset.tabs == null || preset.tabs.size() > 128) throw new IllegalArgumentException("预设标签页数量超过 128");
        Set<Integer> pages = new HashSet<>();
        Set<String> entries = new HashSet<>();
        int count = 0;
        for (TradePresetDefinition.Tab tab : preset.tabs) {
            if (tab == null || tab.page == null
                || tab.page.getId() <= 0
                || !pages.add(tab.page.getId())
                || tab.page.getName() == null
                || tab.page.getName()
                    .length() > 128
                || tab.trades == null) {
                throw new IllegalArgumentException("预设标签页无效或 id 重复");
            }
            for (NekoTradeEntry entry : tab.trades) {
                if (++count > 8192) throw new IllegalArgumentException("单个预设交易条目超过 8192");
                if (entry == null || entry.getId() == null
                    || entry.getId()
                        .isEmpty()
                    || entry.getId()
                        .length() > 128
                    || !entries.add(entry.getId())) throw new IllegalArgumentException("预设交易 id 无效或重复");
                if (entry.getToItems() == null || entry.getToItems()
                    .isEmpty()) {
                    throw new IllegalArgumentException("预设交易产出不能为空: " + entry.getId());
                }
                entry.validateSchedule();
                if (entry.getRequiresMods() != null && entry.getRequiresMods().length > 128) {
                    throw new IllegalArgumentException("预设 Mod 依赖数量过多");
                }
            }
        }
    }

    static LinkedHashSet<String> validateSelection(List<String> ids, Map<String, TradePresetDefinition> definitions,
        DefinitionValidator validator) {
        if (ids == null || ids.size() > 128) throw new IllegalArgumentException("最多选择 128 个预设");
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (String id : ids) {
            validId(id);
            if (!selected.add(id)) throw new IllegalArgumentException("重复选择预设: " + id);
            TradePresetDefinition definition = definitions.get(id);
            if (definition == null) throw new IllegalArgumentException("预设不存在或文件无效: " + id);
            validator.validate(definition);
        }
        for (String id : selected) {
            for (String other : definitions.get(id).mutuallyExclusiveIds) {
                if (selected.contains(other)) throw new IllegalArgumentException("互斥预设不能同时启用: " + id + " / " + other);
            }
        }
        return selected;
    }

    static void validId(String id) {
        if (id == null || !id.matches("[a-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("预设 id 仅允许 1–64 个小写字母、数字、下划线及连字符");
        }
    }

    static void validateRawIds(JsonObject source) {
        if (!source.has("tabs") || !source.get("tabs")
            .isJsonArray()) {
            throw new IllegalArgumentException("预设 tabs 必须为数组");
        }
        for (JsonElement tab : source.getAsJsonArray("tabs")) {
            validateRawTrades(
                tab.getAsJsonObject()
                    .getAsJsonArray("trades"));
        }
    }

    static void validateRawTrades(JsonArray trades) {
        if (trades == null) throw new IllegalArgumentException("每个标签页必须声明 trades 数组");
        // The model constructor generates a UUID for new editor rows. Reject missing disk IDs before Gson can do so.
        for (JsonElement trade : trades) {
            JsonElement id = trade.getAsJsonObject()
                .get("id");
            if (id == null || !id.isJsonPrimitive()
                || id.getAsString()
                    .trim()
                    .isEmpty())
                throw new IllegalArgumentException("每个交易条目必须有明确且稳定的 id");
        }
    }

    private void checkRevision(long expected) {
        if (expected != state.revision) throw new IllegalArgumentException("预设配置已变化，请刷新后重试");
    }

    /** One-time, journaled conversion. Every changed legacy file is retained in the backup directory. */
    private void migrateDefaultStorage() throws IOException {
        if (Files.exists(files.checked("config/gtit/trade/default_storage_v3.json"))) return;
        State next = GSON.fromJson(GSON.toJson(state), State.class);
        Map<String, byte[]> changes = new LinkedHashMap<>();
        JsonObject user = readPageFile("config/gtit/trade/pages.json");
        JsonObject managed = readPageFile(TradePresetLayout.PAGES_PATH);
        JsonArray pages = user.getAsJsonArray("pages");
        for (JsonElement page : managed.getAsJsonArray("pages")) pages.add(page);
        Set<Integer> occupied = new HashSet<>();
        for (JsonElement page : pages) occupied.add(
            page.getAsJsonObject()
                .get("id")
                .getAsInt());
        Set<Integer> customOwned = new HashSet<>();
        Set<Integer> builtinOwned = new HashSet<>();
        Set<String> builtinOwnedTradeIds = new HashSet<>();
        for (OwnedTab owned : state.ownedTabs)
            (BUILTIN_IDS.contains(owned.presetId) ? builtinOwned : customOwned).add(owned.tabId);
        for (OwnedTab owned : state.ownedTabs) if (BUILTIN_IDS.contains(owned.presetId) && owned.trades != null) {
            JsonArray entries = owned.trades.getAsJsonObject()
                .getAsJsonArray("trades");
            if (entries != null) for (JsonElement entry : entries) {
                if (entry.isJsonObject() && entry.getAsJsonObject()
                    .has("id"))
                    builtinOwnedTradeIds.add(
                        entry.getAsJsonObject()
                            .get("id")
                            .getAsString());
            }
        }
        Set<Integer> nonemptyUserTabs = new HashSet<>();
        for (String directory : Arrays.asList("config/gtit/trade/trades", TradePresetLayout.TRADES_PATH)) {
            Path folder = files.root()
                .resolve(directory);
            if (!Files.exists(folder)) continue;
            List<Path> paths = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "tab_*.json")) {
                for (Path path : stream) paths.add(path);
            }
            for (Path path : paths) {
                String name = path.getFileName()
                    .toString();
                int tabId;
                try {
                    tabId = Integer.parseInt(name.substring(4, name.length() - 5));
                } catch (NumberFormatException invalid) {
                    continue;
                }
                String relative = directory + "/" + name;
                files.checked(relative);
                NekoTradeConfig.TabFileData tab = GSON.fromJson(read(path), NekoTradeConfig.TabFileData.class);
                JsonObject raw = new JsonParser().parse(read(path))
                    .getAsJsonObject();
                if (tab == null || tab.getTrades() == null) throw new IOException("迁移停止，原贸易文件损坏: " + relative);
                if (customOwned.contains(tabId)) continue;
                List<NekoTradeEntry> keep = new ArrayList<>();
                JsonArray keepRaw = new JsonArray();
                String group = TradePresetLayout.builtinId(tabId);
                for (int index = 0; index < tab.getTrades()
                    .size(); index++) {
                    NekoTradeEntry entry = tab.getTrades()
                        .get(index);
                    if (entry == null) continue;
                    String id = entry.getId();
                    // On a managed default page presetBuiltin also describes hand-added offers.
                    boolean builtin = (entry.isDefaultEntry()
                        || entry.isPresetBuiltin() && (group == null || TradePresetLayout.hasBuiltinTradeId(group, id))
                        || NekoTradeConfig.isHistoricalDefaultId(id)
                        || builtinOwnedTradeIds.contains(id)) && !(id != null && id.startsWith("MIAO900"));
                    if (!builtin) {
                        keep.add(entry);
                        keepRaw.add(
                            raw.getAsJsonArray("trades")
                                .get(index));
                    }
                }
                if (!keep.isEmpty()) nonemptyUserTabs.add(tabId);
                if (keep.size() == tab.getTrades()
                    .size() && !builtinOwned.contains(tabId) && TradePresetLayout.builtinId(tabId) == null) continue;
                if (TradePresetLayout.isManagedPage(tabId)) {
                    // Player-created trades mixed into an old default tab become an ordinary user page.
                    if (!keep.isEmpty()) {
                        int detached = allocateUserId(occupied);
                        occupied.add(detached);
                        JsonElement oldPage = findPage(pages, tabId);
                        JsonObject page = oldPage == null
                            ? GSON.toJsonTree(new NekoPageEntry(detached, "保留的自定义贸易", "minecraft:chest", 0, false))
                                .getAsJsonObject()
                            : new JsonParser().parse(oldPage.toString())
                                .getAsJsonObject();
                        page.addProperty("id", detached);
                        page.addProperty("isDefault", false);
                        page.addProperty("presetBuiltin", false);
                        page.addProperty("sourcePresetId", "");
                        pages.add(page);
                        raw.addProperty("tabId", detached);
                        raw.add("trades", keepRaw);
                        for (JsonElement entry : keepRaw) {
                            entry.getAsJsonObject()
                                .addProperty("tabId", detached);
                            entry.getAsJsonObject()
                                .addProperty("defaultEntry", false);
                            entry.getAsJsonObject()
                                .addProperty("presetBuiltin", false);
                        }
                        changes.put(tabPath(detached), bytes(raw));
                    }
                    changes.put(relative, null);
                } else {
                    raw.add("trades", keepRaw);
                    changes.put(relative, keep.isEmpty() ? null : bytes(raw));
                }
            }
        }
        List<OwnedTab> retained = new ArrayList<>();
        for (OwnedTab owned : next.ownedTabs) {
            if (BUILTIN_IDS.contains(owned.presetId)) {
                JsonElement preserved = findPage(pages, owned.tabId);
                if (owned.tabId > 0 && nonemptyUserTabs.contains(owned.tabId) && preserved != null) {
                    preserved.getAsJsonObject()
                        .addProperty("isDefault", false);
                    preserved.getAsJsonObject()
                        .addProperty("presetBuiltin", false);
                    preserved.getAsJsonObject()
                        .addProperty("sourcePresetId", "");
                } else removePage(pages, owned.tabId);
                continue;
            }
            // Custom preset provenance was incorrectly called builtin before storage v3.
            JsonElement page = findPage(pages, owned.tabId);
            if (page != null) {
                page.getAsJsonObject()
                    .addProperty("presetBuiltin", false);
                page.getAsJsonObject()
                    .addProperty("sourcePresetId", owned.presetId);
                Path definitionPath = files.checked("MiaoTrade/" + owned.presetId + ".json");
                if (Files.exists(definitionPath)) {
                    TradePresetDefinition definition = GSON.fromJson(read(definitionPath), TradePresetDefinition.class);
                    NekoPageEntry sourced = GSON.fromJson(page, NekoPageEntry.class);
                    DefaultTradeSources.source(sourced, definition, false);
                    JsonElement replacement = GSON.toJsonTree(sourced);
                    removePage(pages, owned.tabId);
                    pages.add(replacement);
                    page = replacement;
                }
            }
            Path path = files.checked(tabPath(owned.tabId));
            if (Files.exists(path)) {
                NekoTradeConfig.TabFileData data = GSON.fromJson(read(path), NekoTradeConfig.TabFileData.class);
                for (NekoTradeEntry trade : data.getTrades()) {
                    trade.setDefaultEntry(false);
                    trade.setPresetBuiltin(false);
                }
                if (owned.tabId > -500000 && TradePresetLayout.isManagedPage(owned.tabId)) {
                    int oldId = owned.tabId;
                    int newId = TradePresetLayout.customPageId(owned.presetId + ":" + oldId, occupied);
                    occupied.add(newId);
                    changes.put(tabPath(oldId), null);
                    owned.tabId = newId;
                    data.setTabId(newId);
                    for (NekoTradeEntry trade : data.getTrades()) trade.setTabId(newId);
                    if (page != null) page.getAsJsonObject()
                        .addProperty("id", newId);
                    next.pageIds.replaceAll((key, value) -> value == oldId ? newId : value);
                }
                changes.put(tabPath(owned.tabId), bytes(data));
                owned.trades = GSON.toJsonTree(data);
            }
            if (page != null) owned.page = page;
            retained.add(owned);
        }
        // Remove stock old positive default pages only when no custom trade uses their original path.
        for (NekoPageEntry stock : DefaultTradeSources.bundled(DefaultTradeSources.BASE_ID).tabs.stream()
            .map(tab -> tab.page)
            .collect(java.util.stream.Collectors.toList())) {
            JsonElement old = findPage(pages, stock.getId());
            if (old == null) continue;
            NekoPageEntry page = GSON.fromJson(old, NekoPageEntry.class);
            if (!nonemptyUserTabs.contains(stock.getId()) && stock.getName()
                .equals(page.getName())
                && stock.getIconItem()
                    .equals(page.getIconItem()))
                removePage(pages, stock.getId());
            else {
                old.getAsJsonObject()
                    .addProperty("isDefault", false);
                old.getAsJsonObject()
                    .addProperty("presetBuiltin", false);
            }
        }
        JsonArray users = new JsonArray();
        JsonArray customs = new JsonArray();
        for (JsonElement page : pages) {
            int id = page.getAsJsonObject()
                .get("id")
                .getAsInt();
            if (TradePresetLayout.builtinId(id) != null && !customOwned.contains(id)) continue;
            (TradePresetLayout.isManagedPage(id) ? customs : users).add(page);
        }
        user.add("pages", users);
        managed.add("pages", customs);
        changes.put("config/gtit/trade/pages.json", bytes(user));
        if (Files.exists(files.checked(TradePresetLayout.PAGES_PATH)) || customs.size() > 0)
            changes.put(TradePresetLayout.PAGES_PATH, bytes(managed));
        for (String id : TradePresetLayout.IDS) {
            String relative = "MiaoTrade/" + id + ".json";
            Path path = files.checked(relative);
            if (!Files.exists(path)) continue;
            try {
                JsonObject old = new JsonParser().parse(read(path))
                    .getAsJsonObject();
                if (old.has("id") && id.equals(
                    old.get("id")
                        .getAsString()))
                    changes.put(relative, null);
            } catch (IOException | RuntimeException invalid) {
                builtinNotices.add("保留无法确认来源的旧目录文件: " + relative);
            }
        }
        next.ownedTabs = retained;
        next.layoutVersion = 3;
        if (!next.selectedIds.contains(DefaultTradeSources.BASE_ID))
            next.selectedIds.add(0, DefaultTradeSources.BASE_ID);
        for (String id : next.selectedIds) if (BUILTIN_IDS.contains(id))
            next.appliedFingerprints.put(id, definitionFingerprint(DefaultTradeSources.bundled(id)));
        next.revision++;
        changes.put(STATE_PATH, bytes(next));
        // The stable marker is independent of release versions; later restarts never wipe new edits.
        changes.put("config/gtit/trade/default_storage_v3.json", "{\"version\":3}".getBytes(StandardCharsets.UTF_8));
        Map<String, byte[]> backups = new LinkedHashMap<>();
        for (String relative : changes.keySet()) {
            Path old = files.checked(relative);
            if (Files.exists(old)) {
                String backup = "config/gtit/trade/default_migration_backup/" + relative.replace('/', '_');
                if (!Files.exists(files.checked(backup))) backups.put(backup, Files.readAllBytes(old));
            }
        }
        changes.putAll(backups);
        files.commit(changes);
        state = next;
        builtinNotices.add("默认贸易已迁移为 jar 资源；旧默认配置已备份，自定义贸易保留。");
    }

    private JsonObject readPageFile(String relative) throws IOException {
        Path path = files.checked(relative);
        JsonObject data;
        if (Files.exists(path)) data = new JsonParser().parse(read(path))
            .getAsJsonObject();
        else {
            data = new JsonObject();
            data.addProperty("version", 1);
            data.add("pages", new JsonArray());
        }
        if (!data.has("pages") || !data.get("pages")
            .isJsonArray()) throw new IOException("迁移停止，标签页配置损坏: " + relative);
        return data;
    }

    static byte[] bundledBytes(String id) throws IOException {
        String resource = TradePresetLayout.resource(id);
        try (InputStream stream = TradePresetStore.class.getClassLoader()
            .getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("缺失内置预设模板: " + resource);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return bytes.toByteArray();
        }
    }

    private static String read(Path path) throws IOException {
        if (Files.size(path) > 16L * 1024 * 1024) throw new IOException("预设相关文件超过 16 MiB 限制");
        String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        NekoTradeJson.validateDepth(json);
        return json;
    }

    static byte[] bytes(Object object) {
        byte[] result = GSON.toJson(object)
            .getBytes(StandardCharsets.UTF_8);
        if (result.length > 16L * 1024 * 1024) throw new IllegalArgumentException("预设相关数据超过 16 MiB 限制");
        return result;
    }

    private String fingerprint() {
        Map<String, JsonElement> content = new java.util.TreeMap<>();
        for (Map.Entry<String, TradePresetDefinition> preset : presets.entrySet())
            content.put(preset.getKey(), fingerprintContent(preset.getValue()));
        return hash(bytes(content));
    }

    static String definitionFingerprint(TradePresetDefinition definition) {
        return hash(bytes(fingerprintContent(definition)));
    }

    private static void omitUnsetMarket(JsonObject trade) {
        if (trade.has("market") && trade.get("market")
            .isJsonNull()) trade.remove("market");
    }

    private static void normalizeMarket(JsonElement tab) {
        if (tab == null || !tab.isJsonObject()) return;
        JsonElement trades = tab.getAsJsonObject()
            .get("trades");
        if (trades != null && trades.isJsonArray()) {
            for (JsonElement entry : trades.getAsJsonArray())
                if (entry.isJsonObject()) omitUnsetMarket(entry.getAsJsonObject());
        }
    }

    private static boolean sameTrades(JsonElement snapshot, JsonElement current) {
        if (snapshot.equals(current)) return true;
        // Old ownership snapshots omit market. A disk rewrite adding market:null is not a user edit.
        JsonElement old = GSON.toJsonTree(snapshot);
        JsonElement actual = GSON.toJsonTree(current);
        normalizeMarket(old);
        normalizeMarket(actual);
        return old.equals(actual);
    }

    private static JsonElement fingerprintContent(TradePresetDefinition definition) {
        JsonElement content = GSON.toJsonTree(definition);
        // Navigation identity is not portable preset content. Excluding the additive field also keeps
        // pre-source fingerprints stable: an upgrade must not appear as a content update and erase overrides.
        if (content.isJsonObject() && content.getAsJsonObject()
            .has("tabs")) {
            for (JsonElement tab : content.getAsJsonObject()
                .getAsJsonArray("tabs")) {
                normalizeMarket(tab);
                if (tab.isJsonObject() && tab.getAsJsonObject()
                    .has("page")
                    && tab.getAsJsonObject()
                        .get("page")
                        .isJsonObject())
                    tab.getAsJsonObject()
                        .getAsJsonObject("page")
                        .remove("source");
            }
        }
        return content;
    }

    private static String hash(byte[] bytes) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(bytes);
            return java.util.Base64.getEncoder()
                .encodeToString(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String tabPath(int id) {
        return TradePresetLayout.tabPath(id);
    }

    private static int allocateUserId(Set<Integer> used) {
        int id = 1000;
        while (used.contains(id)) {
            if (id == Integer.MAX_VALUE) throw new IllegalArgumentException("标签页 id 已用尽");
            id++;
        }
        return id;
    }

    interface DefinitionValidator {

        void validate(TradePresetDefinition definition);
    }

    private static final class State {

        int layoutVersion;
        boolean aeUpgradePriceMigrated;
        boolean techCaravanOffered;
        boolean caravanOrdersExpanded;
        boolean caravanStockExtended;
        long revision;
        String catalogFingerprint;
        Map<String, String> appliedFingerprints = new LinkedHashMap<>();
        Map<String, Integer> pageIds = new LinkedHashMap<>();
        List<String> selectedIds = new ArrayList<>();
        List<OwnedTab> ownedTabs = new ArrayList<>();
    }

    private static final class OwnedTab {

        String presetId;
        int tabId;
        JsonElement page;
        JsonElement trades;
    }
}

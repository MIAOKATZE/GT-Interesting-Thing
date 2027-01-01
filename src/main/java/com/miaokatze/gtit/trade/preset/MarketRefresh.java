// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.trade.NekoTradeEntry;

/** Explicit catalog reset, independent of mod versions and ordinary changes to the catalog fingerprint. */
final class MarketRefresh {

    // Older jars rewrite preset_state and drop unknown fields. Keep this receipt outside that file.
    static final String RECEIPT = "config/gtit/trade/market_refresh.json";
    private static final Pattern MARKER = Pattern.compile("\\s*\\{\\s*\"version\"\\s*:\\s*([1-9][0-9]{0,9})\\s*}\\s*");

    private MarketRefresh() {}

    static int bundledVersion() throws IOException {
        if (MarketRefresh.class.getClassLoader()
            .getResource("assets/gtit/bqtrades/market_refresh.json") == null) return 0;
        return version(DefaultTradeSources.resource("market_refresh.json"));
    }

    static int version(String marker) throws IOException {
        Matcher match = MARKER.matcher(marker);
        if (!match.matches() || Long.parseLong(match.group(1)) > Integer.MAX_VALUE)
            throw new IOException("贸易刷新标记 market_refresh.json 损坏，version 须为正整数");
        return Integer.parseInt(match.group(1));
    }

    static boolean pending(PresetFileTransaction files, int requested) throws IOException {
        if (requested == 0 || !DefaultContentConfig.loadDefaultTradeGroups()) return false;
        Path receipt = files.checked(RECEIPT);
        return !Files.exists(receipt) || requested > version(DefaultTradeSources.read(receipt));
    }

    /** Stage the backup before its replacement. Both, the receipt and preset_state share the rollback journal. */
    static void stage(PresetFileTransaction files, int version, Map<String, TradePresetDefinition> catalog,
        Map<String, byte[]> changes) throws IOException {
        Set<String> ids = new HashSet<>();
        for (String id : TradePresetStore.BUILTIN_IDS) {
            for (TradePresetDefinition.Tab tab : catalog.get(id).tabs)
                for (NekoTradeEntry entry : tab.trades) ids.add(TradePresetLayout.tradeId(id, entry.getId()));
        }
        // Include disabled presets without selecting them. They must be current when enabled again.
        for (String id : TradePresetStore.BUILTIN_IDS) {
            String relative = DefaultTradeSources.OVERRIDES + id + ".json";
            Path path = files.checked(relative);
            if (!Files.exists(path)) continue;
            String backup = "config/gtit/trade/default_migration_backup/market_v" + version + "_" + id + ".json";
            if (Files.exists(files.checked(backup))) throw new IOException("贸易刷新备份已存在，请核对刷新记录: " + backup);
            JsonObject old = new JsonParser().parse(DefaultTradeSources.read(path))
                .getAsJsonObject();
            TradePresetStore.validateRawIds(old);
            DefaultTradeSources.validateOverride(id, TradePresetStore.GSON.fromJson(old, TradePresetDefinition.class));
            changes.put(backup, Files.readAllBytes(path));
            changes.put(relative, merge(id, old, ids));
        }
        JsonObject receipt = new JsonObject();
        receipt.addProperty("version", version);
        changes.put(RECEIPT, TradePresetStore.bytes(receipt));
    }

    private static byte[] merge(String id, JsonObject old, Set<String> ids) throws IOException {
        JsonObject fresh = TradePresetStore.GSON
            .toJsonTree(DefaultTradeSources.install(DefaultTradeSources.bundled(id)))
            .getAsJsonObject();
        Map<Integer, JsonArray> pages = new HashMap<>();
        for (JsonElement raw : fresh.getAsJsonArray("tabs")) {
            JsonObject tab = raw.getAsJsonObject();
            pages.put(pageId(tab), tab.getAsJsonArray("trades"));
        }
        boolean retained = false;
        for (JsonElement raw : old.getAsJsonArray("tabs")) {
            JsonObject tab = raw.getAsJsonObject();
            JsonArray target = pages.get(pageId(tab));
            for (JsonElement offer : tab.getAsJsonArray("trades")) {
                JsonObject trade = offer.getAsJsonObject();
                String key = trade.get("id")
                    .getAsString();
                JsonElement flag = trade.get("defaultEntry");
                if (flag != null && !flag.getAsJsonPrimitive()
                    .isBoolean()) throw new IOException("交易来源标记损坏: " + key);
                if (flag != null && flag.getAsBoolean()) {
                    if (TradePresetLayout.hasBuiltinTradeId(id, key)) continue;
                    // Older editors assigned a new UUID to cross-group moves but left the stock flag set.
                    trade.addProperty("defaultEntry", false);
                }
                if (key.trim()
                    .isEmpty() || !ids.add(key)) throw new IOException("刷新后自定义交易 id 为空或重复: " + key);
                if (target == null) {
                    // A removed page can still host user additions. Retain its identity and only those offers.
                    target = new JsonArray();
                    tab.add("trades", target);
                    fresh.getAsJsonArray("tabs")
                        .add(tab);
                }
                target.add(offer);
                retained = true;
            }
        }
        // No user offers means no disk shadow. Future ordinary jar updates remain visible.
        return retained ? TradePresetStore.bytes(fresh) : null;
    }

    private static int pageId(JsonObject tab) {
        return tab.getAsJsonObject("page")
            .get("id")
            .getAsInt();
    }
}

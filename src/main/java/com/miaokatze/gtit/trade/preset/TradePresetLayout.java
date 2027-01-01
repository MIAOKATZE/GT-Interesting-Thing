// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Disk and runtime namespaces for default trade groups, separate from positive user page ids. */
public final class TradePresetLayout {

    public static final String PAGES_PATH = "config/gtit/trade/preset_pages.json";
    public static final String TRADES_PATH = "config/gtit/trade/preset_tabs";
    static final List<String> IDS = Arrays
        .asList("gtit-ae-basic", "gtit-ae-advanced", "gtit-base-decoration", "gtit-base");
    // Append only. Positions are permanent even in jars omitting earlier groups.
    static final String TECH = "gtit-caravan-tech";
    static final List<String> EXTENSIONS = Arrays
        .asList(TECH, "gtit-industry", "gtit-logistics", "gtit-life", "gtit-magic", "gtit-space", "gtit-caravan-world");
    static final List<String> BUILTINS = available(TradePresetLayout.class.getClassLoader());

    private TradePresetLayout() {}

    static List<String> available(ClassLoader loader) {
        List<String> result = new ArrayList<>(IDS);
        for (String id : EXTENSIONS) if (loader.getResource(resource(id)) != null) result.add(id);
        return Collections.unmodifiableList(result);
    }

    static String resource(String id) {
        return "assets/gtit/trade_presets/" + id + ".json";
    }

    static boolean overridePath(String relative) {
        if (!relative.startsWith(DefaultTradeSources.OVERRIDES) || !relative.endsWith(".json")) return false;
        String id = relative.substring(DefaultTradeSources.OVERRIDES.length(), relative.length() - 5);
        return IDS.contains(id) || EXTENSIONS.contains(id);
    }

    public static boolean isManagedPage(int id) {
        return id <= -100001 || extensionOwner(id) != null;
    }

    private static String extensionOwner(int pageId) {
        if (pageId > -10001 || pageId < -99999 || pageId % 1000 == 0) return null;
        int index = -pageId / 1000 - 10;
        if (index >= EXTENSIONS.size()) return null;
        String id = EXTENSIONS.get(index);
        return BUILTINS.contains(id) ? id : null;
    }

    static int pageId(String presetId, int sourceId) {
        int extension = EXTENSIONS.indexOf(presetId);
        if (extension >= 0 && BUILTINS.contains(presetId)) {
            if (sourceId <= 0 || sourceId >= 1000) throw new IllegalArgumentException("扩展预设的源页签 ID 须为 1–999");
            return -((10 + extension) * 1000 + sourceId);
        }
        int series = IDS.indexOf(presetId) + 1;
        if (series == 0 || sourceId <= 0 || sourceId >= 100000) {
            throw new IllegalArgumentException("默认贸易组的源标签页 ID 须为 1–99999");
        }
        return -(series * 100000 + sourceId);
    }

    private static int series(String presetId) {
        int series = IDS.indexOf(presetId) + 1;
        if (series > 0) return series * 100;
        return BUILTINS.contains(presetId) ? 500 + EXTENSIONS.indexOf(presetId) : 900;
    }

    /** Keep the original history of base offers moved to an optional group. */
    static String tradeId(String presetId, String sourceId) {
        int series = series(presetId);
        if (series >= 500 && series != 900 && sourceId.matches("MIAO(?:[1-9][0-9]?|1[01][0-9]|75[0-9]{4})"))
            series = 400;
        try {
            String key = series == 900 ? presetId + "\u0000" + sourceId : sourceId;
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(key.getBytes(StandardCharsets.UTF_8));
            return "MIAO" + series + new BigInteger(1, hash).toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static boolean hasBuiltinTradeId(String presetId, String id) {
        int series = series(presetId);
        return series != 900 && id != null
            && (id.matches("MIAO" + series + "[0-9]+") || series >= 500 && id.matches("MIAO400[0-9]+"));
    }

    static int customPageId(String key, Set<Integer> occupied) {
        // Built-in ranges end at -499999. Persist the chosen slot so catalog ordering never changes identity.
        int candidate = -500000 - Math.floorMod(key.hashCode(), Integer.MAX_VALUE - 500000);
        while (occupied.contains(candidate)) candidate = candidate == Integer.MIN_VALUE ? -500000 : candidate - 1;
        return candidate;
    }

    public static String builtinId(int pageId) {
        if (pageId > -100001) return extensionOwner(pageId);
        if (pageId <= -500000) return null;
        int series = (-pageId) / 100000;
        return series >= 1 && series <= IDS.size() && (-pageId) % 100000 != 0 ? IDS.get(series - 1) : null;
    }

    public static String tabPath(int id) {
        return (isManagedPage(id) ? TRADES_PATH : "config/gtit/trade/trades") + "/tab_" + id + ".json";
    }
}

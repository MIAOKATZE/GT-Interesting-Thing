// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gift;

/** Shared gift icon names. Contains no client classes and is safe on a dedicated server. */
public final class GiftIconCatalog {

    public static final String[] DEFAULT_KEYS = { "starter", "steam", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv",
        "uhv", "uev", "uiv", "umv", "uxv" };
    static final String CAT_SNACK = "cat_snack";

    private static final String[] KEYS = { "starter", "steam", "lv", "mv", "hv", "ev", "iv", "luv", "festival", "mail",
        "team", "energy", "ae", "decor", "mining", "farming", "food", "tools", "building", "magic", "space", "ocean",
        "forest", "winter", "spring", "summer", "autumn", "birthday", "lottery", "achievement", "admin", "trade",
        "cat_snack", "zpm", "uv", "uhv", "uev", "uiv", "umv", "uxv" };

    private GiftIconCatalog() {}

    public static String[] keys() {
        return KEYS.clone();
    }

    public static boolean contains(String key) {
        return contains(key, KEYS.length);
    }

    /** Unbound snapshots predate all but the original 32 shells. New keys must not rebind old grants. */
    static boolean legacyKey(String key) {
        return contains(key, 32);
    }

    private static boolean contains(String key, int limit) {
        for (int i = 0; i < limit; i++) if (KEYS[i].equals(key)) return true;
        return false;
    }

    /** Old definitions used "gift"; unknown or absent keys retain the starter icon. */
    public static String normalize(String key) {
        return contains(key) ? key : "starter";
    }

    /** The physical shell and the default list icon share one item-atlas sprite. */
    public static String atlasResourcePath(String key) {
        if (CAT_SNACK.equals(key)) return "gtit:latte/cat_snack_gift";
        return "gtit:gifts/" + normalize(key);
    }

    public static String labelKey(String key) {
        return "gtit.gift.icon." + normalize(key);
    }

    public static String defaultLabelKey(String id, String name) {
        String key = GiftDefaults.defaultShell(id, name);
        return key == null ? null : labelKey(key);
    }

    public static int frameCount(String key) {
        return 1;
    }
}

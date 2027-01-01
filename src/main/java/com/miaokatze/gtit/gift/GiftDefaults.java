// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gift;

import java.util.ArrayList;
import java.util.List;

import com.miaokatze.gtit.config.GiftConfig;
import com.miaokatze.gtit.config.GiftConfig.ItemEntry;

/** Author-maintained defaults, isolated from custom definitions by the reserved built-in IDs. */
final class GiftDefaults {

    static final int VERSION = 4;
    static final int FORCED_VERSION = 0;
    static final String WELCOME_ID = "gtit.latte_welcome";
    static final String[] IDS = { "starter", "steam", "lv", "mv", "hv", "ev", "iv", "luv", "gtit.voltage.zpm",
        "gtit.voltage.uv", "gtit.voltage.uhv", "gtit.voltage.uev", "gtit.voltage.uiv", "gtit.voltage.umv",
        "gtit.voltage.uxv" };
    private static final String[] NAMES = { "新手礼包", "蒸汽礼盒", "低压礼盒", "中压礼盒", "高压礼盒", "超高压礼盒", "强导压礼盒", "剧差压礼盒", "零点压礼盒",
        "极限压礼盒", "极高压礼盒", "超极限压礼盒", "极强导压礼盒", "极剧差压礼盒", "极上拓压礼盒" };
    private static final String[] PREVIOUS_NAMES = { "", "蒸汽时代礼包", "LV时代礼包", "MV时代礼包", "HV时代礼包", "EV时代礼包", "IV时代礼包",
        "LuV时代礼包", "ZPM 礼盒", "UV 礼盒", "UHV 礼盒", "UEV 礼盒", "UIV 礼盒", "UMV 礼盒", "UXV 礼盒" };
    // GTNH 2.9.3 BQ chapter entrances. UEV and above use full UUIDs.
    private static final String[] QUESTS = { "", "0:44", "0:88", "0:1148", "0:160", "0:176", "0:213", "0:1493",
        "0:2610", "0:2613", "0:2616", "-7794674471479980302:-5399646287042766590",
        "-4905166588837212996:-5694412901591210156", "-8190376831060786192:-6087268361248963518",
        "-1224350904333220370:-6509950608256890330" };
    private static final String[] RINGS = { "distant_grasp", "skywalk", "ironheart", "dragon_breath", "mountainbreaker",
        "tempest", "gluttony", "windrider" };
    // GT5U 5.09.54.279 IDMetaItem01, IDMetaItem03. First available family, LV through UXV.
    private static final int[] MOTOR_META = { 32600, 32601, 32602, 32603, 32604, 32606, 32607, 32608, 32596, 32595,
        32017, 32018, 32019 };
    private static final int[] CIRCUIT_META = { 32305, 32702, 32703, 32704, 32705, 32706, 32088, 32091, 32095, 32120,
        32157, 32169, 32173 };
    private static final int[] EARLY = { 211, 221, 241, 251, 291, 301, 351, 581 };
    private static final int[] ELITE = { 10780, 10800, 10810, 10820, 10920, 10940, 11050, 11210 };
    // Ordinary single-block processing lines end at UMV. UXV has a circuit assembler and power utilities.
    private static final int[] UXV = { 12094, 11243, 11283, 12614, 12694, 11913 };

    static int milestone(java.util.UUID quest) {
        if (quest == null) return 0;
        String key = quest.getMostSignificantBits() + ":" + quest.getLeastSignificantBits();
        for (int i = 1; i < QUESTS.length; i++) if (key.equals(QUESTS[i])) return i;
        return 0;
    }

    private GiftDefaults() {}

    static boolean isBuiltIn(String id) {
        if (WELCOME_ID.equals(id)) return true;
        for (String value : IDS) if (value.equals(id)) return true;
        return false;
    }

    /** A label-only migration must never reset the administrator's reward table or update decisions. */
    static boolean renameLegacyTier(GiftDefinition gift) {
        if (!gift.builtIn) return false;
        for (int i = 1; i < PREVIOUS_NAMES.length; i++) {
            if (IDS[i].equals(gift.id) && PREVIOUS_NAMES[i].equals(gift.name)) {
                gift.name = NAMES[i];
                return true;
            }
        }
        return false;
    }

    /** Keep authored names literal. Only the original title of a reserved gift follows the client language. */
    static String defaultShell(String id, String name) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equals(id) && NAMES[i].equals(name)) return GiftIconCatalog.DEFAULT_KEYS[i];
        }
        return null;
    }

    static boolean isWelcomeLogin(GiftDefinition gift) {
        return gift.builtIn && WELCOME_ID.equals(gift.id) && gift.trigger == GiftDefinition.Trigger.FIRST_LOGIN;
    }

    /** The ordinary cat box is issued next to the shell. Only the snacks belong to the opening snapshot. */
    static GiftDefinition welcome() {
        GiftDefinition gift = new GiftDefinition();
        gift.id = WELCOME_ID;
        gift.name = "猫猫零食礼包";
        gift.builtIn = true;
        gift.trigger = GiftDefinition.Trigger.FIRST_LOGIN;
        gift.shellKey = gift.iconKey = GiftIconCatalog.CAT_SNACK;
        gift.rewards.add(new ItemEntry("gtit:latte_wafer", 2, 0));
        gift.rewards.add(new ItemEntry("gtit:latte_dried", 2, 0));
        gift.rewards.add(new ItemEntry("gtit:latte_custard", 1, 0));
        return gift;
    }

    static List<GiftDefinition> create() {
        return create(false);
    }

    static List<GiftDefinition> createMigratingLegacy() {
        return create(true);
    }

    private static List<GiftDefinition> create(boolean migrateLegacy) {
        List<GiftDefinition> result = new ArrayList<>();
        for (int i = 0; i < IDS.length; i++) {
            GiftDefinition gift = new GiftDefinition();
            gift.id = IDS[i];
            // Namespaced IDs remain the original ledger keys. The item registry uses the tier suffix.
            gift.iconKey = gift.shellKey = gift.id.substring(gift.id.lastIndexOf('.') + 1);
            gift.icon = null;
            gift.name = NAMES[i];
            gift.builtIn = true;
            gift.trigger = i == 0 ? GiftDefinition.Trigger.FIRST_LOGIN : GiftDefinition.Trigger.BQ_COMPLETE;
            gift.questId = QUESTS[i];
            if (i == 0) {
                gift.rewards.addAll(
                    migrateLegacy ? GiftConfig.getGuaranteedItems() : GiftConfig.createDefaultGuaranteedItems());
                gift.randomRewards
                    .addAll(migrateLegacy ? GiftConfig.getRandomItems() : GiftConfig.createDefaultRandomItems());
                gift.randomCount = Math.min(migrateLegacy ? GiftConfig.getRandomCount() : 2, gift.randomRewards.size());
            } else {
                if (i == 1) {
                    addSteamRewards(gift);
                    addMachines(gift, new int[] { 104, 107, 110, 113, 116, 119 }, 0);
                } else addVoltageRewards(gift, i - 2);
                for (int r = 0; r < Math.min(5 + i, RINGS.length); r++)
                    gift.ringRewards.add(new ItemEntry("gtit:ring_" + RINGS[r], 1, 0));
                gift.ringCount = 2;
            }
            result.add(gift);
        }
        result.add(welcome());
        return result;
    }

    private static void addMachines(GiftDefinition gift, int[] machines, int offset) {
        for (int meta : machines) gift.randomRewards.add(new ItemEntry("gregtech:gt.blockmachines", 1, meta + offset));
        gift.randomCount = 3;
    }

    private static void addVoltageRewards(GiftDefinition gift, int tier) {
        String part = "gregtech:gt.metaitem.01";
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 4, tier < 9 ? 11 + tier : 11230 + tier - 9));
        gift.rewards.add(new ItemEntry(part, 4, tier < 10 ? 32610 + tier : 32025 + tier - 10));
        gift.rewards.add(new ItemEntry(part, 4, tier < 10 ? 32630 + tier : 32029 + tier - 10));
        gift.rewards.add(new ItemEntry(part, 8, MOTOR_META[tier]));
        gift.rewards
            .add(new ItemEntry(tier >= 1 && tier <= 5 ? part : "gregtech:gt.metaitem.03", 4, CIRCUIT_META[tier]));
        if (tier < 5) addMachines(gift, EARLY, tier);
        else if (tier < 12) addMachines(gift, ELITE, tier - 5);
        else addMachines(gift, UXV, 0);
    }

    private static void addSteamRewards(GiftDefinition gift) {
        gift.rewards.add(new ItemEntry("gregtech:gt.blockcasings", 16, 10));
        // GT++ GregtechConduits: Potin starts at 30725; pipeHuge=+4, pipeMedium=+2.
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 32, 30729));
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 256, 30727));
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 2, 114));
    }
}

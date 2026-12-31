// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gift;

import java.util.ArrayList;
import java.util.List;

import com.miaokatze.gtit.config.GiftConfig;
import com.miaokatze.gtit.config.GiftConfig.ItemEntry;

/** Author-maintained defaults, isolated from custom definitions by the reserved built-in IDs. */
final class GiftDefaults {

    static final int VERSION = 2;
    static final int FORCED_VERSION = 0;
    static final String WELCOME_ID = "gtit.latte_welcome";
    static final String[] IDS = { "starter", "steam", "lv", "mv", "hv", "ev", "iv", "luv" };
    private static final String[] NAMES = { "新手礼包", "蒸汽礼盒", "低压礼盒", "中压礼盒", "高压礼盒", "超高压礼盒", "强导压礼盒", "剧差压礼盒" };
    private static final String[] PREVIOUS_TIERS = { "", "蒸汽", "LV", "MV", "HV", "EV", "IV", "LuV" };
    // Verified against the GTNH 2.9.0-RC-2 DefaultQuests tier-entry quests, not legacy numeric guesses.
    private static final int[] QUESTS = { 0, 44, 88, 1148, 160, 176, 213, 1493 };
    // GT5U 5.09.54.205 IDMetaItem01: LuV motors deliberately skip metadata 32605.
    private static final int[] MOTOR_META = { 32600, 32601, 32602, 32603, 32604, 32606 };

    static int milestone(java.util.UUID quest) {
        if (quest == null || quest.getMostSignificantBits() != 0) return 0;
        for (int i = 1; i < QUESTS.length; i++) if (quest.getLeastSignificantBits() == QUESTS[i]) return i;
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
        for (int i = 1; i < IDS.length; i++) {
            if (IDS[i].equals(gift.id) && (PREVIOUS_TIERS[i] + "时代礼包").equals(gift.name)) {
                gift.name = NAMES[i];
                return true;
            }
        }
        return false;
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
            gift.iconKey = IDS[i];
            gift.shellKey = IDS[i];
            gift.icon = null;
            gift.name = NAMES[i];
            gift.builtIn = true;
            gift.trigger = i == 0 ? GiftDefinition.Trigger.FIRST_LOGIN : GiftDefinition.Trigger.BQ_COMPLETE;
            gift.questId = i == 0 ? "" : "0:" + QUESTS[i];
            if (i == 0) {
                gift.rewards.addAll(
                    migrateLegacy ? GiftConfig.getGuaranteedItems() : GiftConfig.createDefaultGuaranteedItems());
                gift.randomRewards
                    .addAll(migrateLegacy ? GiftConfig.getRandomItems() : GiftConfig.createDefaultRandomItems());
                gift.randomCount = Math.min(migrateLegacy ? GiftConfig.getRandomCount() : 2, gift.randomRewards.size());
            } else if (i == 1) {
                addSteamRewards(gift);
            } else {
                int tier = i - 2;
                // ItemList.Hull_LV..LuV, Electric_Pump_*, Conveyor_Module_*, Electric_Motor_*.
                gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 4, 11 + tier));
                gift.rewards.add(new ItemEntry("gregtech:gt.metaitem.01", 4, 32610 + tier));
                gift.rewards.add(new ItemEntry("gregtech:gt.metaitem.01", 4, 32630 + tier));
                gift.rewards.add(new ItemEntry("gregtech:gt.metaitem.01", 8, MOTOR_META[tier]));
            }
            result.add(gift);
        }
        result.add(welcome());
        return result;
    }

    private static void addSteamRewards(GiftDefinition gift) {
        gift.rewards.add(new ItemEntry("gregtech:gt.blockcasings", 16, 10));
        // GT++ GregtechConduits: Potin starts at 30725; pipeHuge=+4, pipeMedium=+2.
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 32, 30729));
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 256, 30727));
        gift.rewards.add(new ItemEntry("gregtech:gt.blockmachines", 2, 114));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gift;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.config.GiftConfig;
import com.miaokatze.gtit.latte.CatBox;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.v2.NekoBqQuestIdParser;

import gregtech.common.misc.GlobalEnergyWorldSavedData;
import gregtech.common.misc.GlobalVariableStorage;

/** Real Gson/NBT/registry persistence and GT energy-map transaction regression coverage. */
public final class GiftSystemTest {

    private GiftSystemTest() {}

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(GiftSystemTest.class, args)) return;
        Path root = Files.createTempDirectory("gtit-gift-regression-");
        migrationAndUpdates(root);
        eraDefaultsAndUpgrade(root);
        eraNameMigration(root);
        defaultUpdateConsent(root);
        welcomeMigration(root);
        shellBindingMigration(root);
        voltageShellUpgrade(root);
        malformedAndFailedWrites(root);
        itemAndEnergyTransactions();
        partialWithdrawalAcrossStackLimits();
        wirelessPersistence(root);
        mixedDefaultPolicies();
        capacityBoundaries(root);
        nbtBoundaries(root);
        validation();
        catBoxIsNotFuel();
        System.out.println(
            "GiftSystemTest: migration, default policies, revisions, atomic writes, exact/over-limit/malformed NBT persistence and wireless receipts passed");
    }

    private static void catBoxIsNotFuel() {
        CatBox box = new CatBox();
        CatBox.Parcel item = new CatBox.Parcel(box);
        check(TileEntityFurnace.isItemFuel(new ItemStack(Blocks.planks)), "ordinary planks remain fuel");
        check(
            box.getMaterial()
                .isToolNotRequired(),
            "the cat box can still be harvested by hand");
        for (int axis = 0; axis < 2; axis++) {
            ItemStack parcel = new ItemStack(item, 1, axis);
            check(TileEntityFurnace.getItemBurnTime(parcel) == 0, "cat box cannot fuel furnaces or boilers");
            check(box.isToolEffective("axe", axis), "an axe still speeds up harvesting");
        }
    }

    private static void defaultUpdateConsent(Path root) throws Exception {
        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("default-consent.json");
        registry.init(file);
        GiftDefinition custom = registry.save(simple("consent-custom"), 0);
        GiftRegistry.Snapshot older = registry.snapshot();
        older.defaultVersion = 1;
        older.evaluatedDefaultVersion = 1;
        older.definitions.removeIf(gift -> "ev".equals(gift.id));
        for (GiftDefinition gift : older.definitions) {
            if (!"steam".equals(gift.id)) continue;
            gift.rewards.clear();
            gift.rewards.add(new GiftConfig.ItemEntry("minecraft:bread", 16, 0));
        }
        com.google.gson.JsonObject legacy = GiftFiles.JSON.toJsonTree(older)
            .getAsJsonObject();
        legacy.remove("defaultsInitialized");
        GiftFiles.write(file, legacy);
        registry.init(file);
        check(
            registry.snapshot().defaultsInitialized && registry.snapshot().defaultVersion == 1
                && "minecraft:bread".equals(registry.get("steam").rewards.get(0).itemId)
                && registry.get("ev") == null
                && registry.get(custom.id) != null
                && "ASK".equals(registry.snapshot().updatePrompt),
            "A missing initialization marker asks before changing old rewards or restoring deleted gifts");
        registry.resolveDefaultUpdate("SKIP", registry.snapshot().revision);
        registry.init(file);
        long skippedRevision = registry.snapshot().revision;
        check(
            registry.snapshot().updatePrompt.isEmpty() && registry.snapshot().defaultVersion == 1
                && registry.snapshot().skippedVersion == GiftDefaults.VERSION
                && "minecraft:bread".equals(registry.get("steam").rewards.get(0).itemId),
            "Not now persists for this content version and retains the old rewards");
        registry.init(file);
        check(
            registry.snapshot().revision == skippedRevision,
            "The ignored content version does not repeatedly prompt or rewrite");

        older = registry.snapshot();
        older.updateNotice = false;
        older.skippedVersion = 0;
        older.evaluatedDefaultVersion = 1;
        GiftFiles.write(file, older);
        registry.init(file);
        check(
            registry.snapshot().updateNotice && registry.snapshot().skippedVersion == 1
                && "ASK".equals(registry.snapshot().updatePrompt),
            "A legacy permanent mute ignores its old content version without suppressing a newer one");
        older = registry.snapshot();
        older.updateNotice = false;
        older.skippedVersion = 0;
        GiftFiles.write(file, older);
        registry.init(file);
        check(
            registry.snapshot().updatePrompt.isEmpty() && registry.snapshot().skippedVersion == GiftDefaults.VERSION
                && registry.get("ev") == null,
            "A legacy mute for the current content version remains ignored and never applies rewards");
        older = registry.snapshot();
        older.skippedVersion = 0;
        GiftFiles.write(file, older);
        registry.init(file);
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        check(
            registry.snapshot().defaultVersion == GiftDefaults.VERSION && registry.get(custom.id) != null
                && registry.get("ev") != null
                && "gregtech:gt.blockcasings".equals(registry.get("steam").rewards.get(0).itemId),
            "Only explicit agreement installs the defaults while preserving custom gifts");

        older = registry.snapshot();
        older.defaultsEnabled = false;
        older.defaultVersion = 1;
        older.evaluatedDefaultVersion = 1;
        older.definitions.removeIf(gift -> "steam".equals(gift.id));
        GiftFiles.write(file, older);
        registry.init(file);
        check(registry.snapshot().updatePrompt.isEmpty(), "A disabled default library never asks to update");
        long disabledRevision = registry.snapshot().revision;
        expectFailure(
            () -> registry.resolveDefaultUpdate("APPLY", disabledRevision),
            "Agreement cannot enable a disabled default library");
        registry.setDefaultsEnabled(true, registry.snapshot().revision);
        check(
            registry.get("steam") == null && registry.snapshot().defaultVersion == 1
                && "ASK".equals(registry.snapshot().updatePrompt),
            "Enabling an old library only asks; it does not accept the update or restore deleted gifts");
        older = registry.snapshot();
        older.skippedVersion = GiftDefaults.VERSION;
        GiftRegistry.evaluateDefaultUpgrade(older, GiftDefaults.create(), GiftDefaults.VERSION + 1);
        check(
            older.evaluatedDefaultVersion == GiftDefaults.VERSION + 1 && older.pendingDefaultIds.contains("steam")
                && older.skippedVersion != older.evaluatedDefaultVersion,
            "A future authored content version asks again after an earlier version was ignored");

        Path emptyFile = root.resolve("legacy-empty-defaults.json");
        older.definitions.clear();
        older.defaultVersion = 1;
        older.evaluatedDefaultVersion = 1;
        legacy = GiftFiles.JSON.toJsonTree(older)
            .getAsJsonObject();
        legacy.remove("defaultsInitialized");
        GiftFiles.write(emptyFile, legacy);
        registry.init(emptyFile);
        check(
            registry.snapshot().defaultsInitialized && registry.snapshot().definitions.isEmpty(),
            "An empty legacy library stays empty until explicit agreement restores defaults");
    }

    private static void eraDefaultsAndUpgrade(Path root) throws Exception {
        java.util.List<GiftDefinition> defaults = GiftDefaults.create();
        String[] names = { "新手礼包", "蒸汽礼盒", "低压礼盒", "中压礼盒", "高压礼盒", "超高压礼盒", "强导压礼盒", "剧差压礼盒", "零点压礼盒", "极限压礼盒", "极高压礼盒",
            "超极限压礼盒", "极强导压礼盒", "极剧差压礼盒", "极上拓压礼盒" };
        check(
            GiftDefaults.IDS.length == names.length && GiftIconCatalog.DEFAULT_KEYS.length == names.length,
            "Every era has a distinct default carrier");
        for (int i = 0; i < names.length; i++) {
            GiftDefinition gift = defaults.get(i);
            String shell = GiftIconCatalog.DEFAULT_KEYS[i];
            check(
                names[i].equals(gift.name) && gift.id.equals(i < 8 ? shell : "gtit.voltage." + shell)
                    && shell.equals(gift.shellKey)
                    && shell.equals(gift.iconKey)
                    && GiftIconCatalog.labelKey(shell)
                        .equals(GiftIconCatalog.defaultLabelKey(gift.id, gift.name))
                    && GiftIconCatalog.defaultLabelKey(gift.id, gift.name + " · 小队") == null
                    && GiftIconCatalog.defaultLabelKey("team." + gift.id, gift.name) == null
                    && ("gtit:" + shell + "_gift").equals(GiftShellCatalog.registryName(gift.shellKey)),
                "Gift name, ledger ID and carrier agree for " + GiftDefaults.IDS[i]);
        }
        GiftDefinition starter = defaults.get(0);
        check(
            GiftFiles.JSON.toJson(starter.rewards)
                .equals(GiftFiles.JSON.toJson(GiftConfig.createDefaultGuaranteedItems()))
                && GiftFiles.JSON.toJson(starter.randomRewards)
                    .equals(GiftFiles.JSON.toJson(GiftConfig.createDefaultRandomItems()))
                && starter.randomCount == 2
                && starter.trigger == GiftDefinition.Trigger.FIRST_LOGIN,
            "Era update leaves authored starter rewards and first-login trigger unchanged");
        int[] quests = { 44, 88, 1148, 160, 176, 213, 1493 };
        int[] motors = { 32600, 32601, 32602, 32603, 32604, 32606 };
        for (int i = 1; i < GiftDefaults.IDS.length; i++) {
            GiftDefinition era = defaults.get(i);
            check(
                era.trigger == GiftDefinition.Trigger.BQ_COMPLETE
                    && (i > quests.length || era.questId.equals("0:" + quests[i - 1]))
                    && GiftDefaults.milestone(com.miaokatze.gtit.trade.v2.NekoBqQuestIdParser.parse(era.questId)) == i
                    && GiftIconCatalog.contains(era.shellKey)
                    && era.updatePolicy == GiftDefinition.UpdatePolicy.RECOMMENDED
                    && era.rewards.size() == (i == 1 ? 4 : 5)
                    && era.randomRewards.size() >= 6
                    && era.randomCount == 3
                    && era.ringRewards.size() == Math.min(8, i + 5)
                    && era.ringCount == 2,
                "Era identity, completion quest, carrier and recommended policy are stable: " + era.id);
            check(
                era.rewards.stream()
                    .allMatch(reward -> reward.itemId.startsWith("gregtech:")),
                "Era materials replace every old food, torch, pearl and coin reward: " + era.id);
            era.validate();
            check(
                era.ringRewards.stream()
                    .anyMatch(r -> r.itemId.equals("gtit:ring_gluttony")) == (i >= 2)
                    && era.ringRewards.stream()
                        .anyMatch(r -> r.itemId.equals("gtit:ring_windrider")) == (i >= 3),
                "Ring gates");
            for (int seed = 0; seed < 64; seed++) {
                java.util.List<GiftConfig.ItemEntry> picked = era.draw(new java.util.Random(seed));
                check(
                    picked.size() == era.rewards.size() + 5 && picked.containsAll(era.rewards)
                        && picked.stream()
                            .filter(era.randomRewards::contains)
                            .distinct()
                            .count() == 3
                        && picked.stream()
                            .filter(era.ringRewards::contains)
                            .distinct()
                            .count() == 2,
                    "Both pools draw independently and without replacement");
            }
            if (i == 6) reward(era, 4, "gregtech:gt.metaitem.01", 4, 32705);
            if (i > 1 && i <= quests.length) {
                int tier = i - 2;
                reward(era, 0, "gregtech:gt.blockmachines", 4, 11 + tier);
                reward(era, 1, "gregtech:gt.metaitem.01", 4, 32610 + tier);
                reward(era, 2, "gregtech:gt.metaitem.01", 4, 32630 + tier);
                reward(era, 3, "gregtech:gt.metaitem.01", 8, motors[tier]);
            }
        }
        reward(defaults.get(1), 0, "gregtech:gt.blockcasings", 16, 10);
        reward(defaults.get(1), 1, "gregtech:gt.blockmachines", 32, 30729);
        reward(defaults.get(1), 2, "gregtech:gt.blockmachines", 256, 30727);
        reward(defaults.get(1), 3, "gregtech:gt.blockmachines", 2, 114);

        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("era-v1-upgrade.json");
        registry.init(file);
        GiftRegistry.Snapshot previous = registry.snapshot();
        previous.definitions.removeIf(GiftDefaults::isWelcomeLogin);
        previous.welcomeInitialized = false;
        previous.defaultVersion = 1;
        previous.evaluatedDefaultVersion = 1;
        for (GiftDefinition era : previous.definitions) {
            if ("starter".equals(era.id)) continue;
            era.rewards.clear();
            era.rewards.add(new GiftConfig.ItemEntry("minecraft:bread", 16, 0));
            era.rewards.add(new GiftConfig.ItemEntry("minecraft:torch", 64, 0));
            era.rewards.add(new GiftConfig.ItemEntry("minecraft:ender_pearl", 2, 0));
            era.rewards.add(new GiftConfig.ItemEntry("gtit:neko_coin", 1, 0));
            if ("lv".equals(era.id)) era.name = "User edited LV";
        }
        previous.definitions.removeIf(gift -> "mv".equals(gift.id));
        GiftFiles.write(file, previous);
        String oldStarter = GiftFiles.JSON.toJson(previous.definitions.get(0));
        String oldSteam = GiftFiles.JSON.toJson(previous.definitions.get(1));
        registry.init(file);
        check(
            "ASK".equals(registry.snapshot().updatePrompt) && registry.get("mv") == null
                && "User edited LV".equals(registry.get("lv").name)
                && oldStarter.equals(GiftFiles.JSON.toJson(registry.get("starter")))
                && oldSteam.equals(GiftFiles.JSON.toJson(registry.get("steam"))),
            "Version-one recommended upgrade retains old rewards, user edits and deleted eras before acceptance");
        registry.resolveDefaultUpdate("SKIP", registry.snapshot().revision);
        registry.init(file);
        check(
            registry.snapshot().updatePrompt.isEmpty() && registry.get("mv") == null
                && "User edited LV".equals(registry.get("lv").name)
                && oldStarter.equals(GiftFiles.JSON.toJson(registry.get("starter")))
                && oldSteam.equals(GiftFiles.JSON.toJson(registry.get("steam"))),
            "Skipping the material update survives restart without mutating old definitions");
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        check(
            registry.snapshot().defaultVersion == GiftDefaults.VERSION && registry.get("mv") != null
                && GiftFiles.JSON.toJson(registry.get("steam").rewards)
                    .equals(GiftFiles.JSON.toJson(defaults.get(1).rewards)),
            "Explicit acceptance installs era materials through existing whole-default replacement semantics");
    }

    private static void eraNameMigration(Path root) throws Exception {
        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("era-names.json");
        registry.init(file);
        GiftRegistry.Snapshot old = registry.snapshot();
        String[] tiers = { "蒸汽", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UMV", "UXV" };
        for (int i = 0; i < tiers.length; i++) {
            old.definitions.get(i + 1).name = tiers[i] + (i < 7 ? "时代礼包" : " 礼盒");
        }
        old.definitions.get(3).rewards.set(0, new GiftConfig.ItemEntry("minecraft:diamond", 37, 0));
        GiftFiles.write(file, old);
        registry.init(file);
        java.util.List<GiftDefinition> defaults = GiftDefaults.create();
        for (int i = 1; i <= tiers.length; i++) {
            GiftDefinition gift = old.definitions.get(i);
            gift.name = defaults.get(i).name;
            gift.revision = old.revision + 1;
        }
        old.revision++;
        String expected = GiftFiles.JSON.toJson(old);
        check(
            expected.equals(GiftFiles.JSON.toJson(registry.snapshot()))
                && expected.equals(GiftFiles.JSON.toJson(GiftFiles.read(file, GiftRegistry.Snapshot.class))),
            "Only built-in era names and revisions change, preserving edited rewards and update decisions");
        registry.init(file);
        check(registry.snapshot().revision == old.revision, "Tier names migrate once, even on current-version saves");

        old.definitions.get(2).name = "LV时代礼包 · 小队";
        old.definitions.get(3).id = "team-mv";
        old.definitions.get(3).name = "MV时代礼包";
        old.definitions.get(3).builtIn = false;
        old.definitions.get(4).name = "EV时代礼包";
        old.definitions.get(8).name = "ZPM 礼盒 · 小队";
        old.definitions.get(14).name = "UMV 礼盒";
        GiftFiles.write(file, old);
        registry.init(file);
        check(
            GiftFiles.JSON.toJson(old)
                .equals(GiftFiles.JSON.toJson(registry.snapshot())),
            "Custom names, non-built-in gifts and names borrowed from other tiers must remain untouched");
    }

    private static void reward(GiftDefinition gift, int index, String item, int amount, int meta) {
        GiftConfig.ItemEntry actual = gift.rewards.get(index);
        check(
            item.equals(actual.itemId) && actual.amount == amount && actual.meta == meta,
            "Exact material descriptor and quantity for " + gift.id + " reward " + index);
    }

    private static void migrationAndUpdates(Path root) throws Exception {
        NBTTagCompound special = new NBTTagCompound();
        special.setString("marker", "legacy-nbt");
        GiftConfig.setGuaranteedItems(Arrays.asList(new GiftConfig.ItemEntry("minecraft:bread", 7, 0, special)));
        GiftConfig.setRandomItems(java.util.Collections.emptyList());
        GiftConfig.setRandomCount(0);
        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("registry.json");
        registry.init(file);
        check(
            registry.snapshot().definitions.size() == GiftDefaults.IDS.length + 1,
            "All tier definitions and one independent welcome grant");
        for (GiftDefinition definition : registry.snapshot().definitions) {
            if (GiftDefaults.isWelcomeLogin(definition)) continue;
            check(
                GiftIconCatalog.contains(definition.shellKey) && definition.iconKey.equals(definition.shellKey),
                "Each default era binds a registered physical carrier");
        }
        GiftDefinition starter = registry.get("starter");
        check(starter.rewards.size() == 1 && starter.rewards.get(0).amount == 7, "Legacy content migrates");
        check(
            "legacy-nbt".equals(
                starter.rewards.get(0)
                    .toItemStack()
                    .getTagCompound()
                    .getString("marker")),
            "Legacy NBT migrates");
        check(
            starter.randomRewards.isEmpty() && starter.randomCount == 0,
            "Explicitly empty legacy random pool survives");
        GiftDefinition custom = simple("custom");
        custom = registry.save(custom, 0);
        check(
            custom.revision == registry.snapshot().revision,
            "New definitions receive globally monotonic server revision");
        GiftDefinition stale = custom.copy();
        custom.name = "Changed";
        custom = registry.save(custom, custom.revision);
        expectFailure(() -> registry.save(stale, stale.revision), "Stale save rejected");
        stale.name = "Must not mutate registry";
        check("Changed".equals(registry.get("custom").name), "Snapshots and caller DTOs are isolated");
        registry.setDefaultsEnabled(false, registry.snapshot().revision);
        check(
            !registry.isEnabled(registry.get("starter")) && registry.isEnabled(custom),
            "Default toggle preserves custom availability");
        registry.init(file);
        check(!registry.snapshot().defaultsEnabled && registry.get("custom") != null, "Disabled state persists");
        registry.setDefaultsEnabled(true, registry.snapshot().revision);
        GiftDefinition steam = registry.get("steam");
        registry.delete("steam", steam.revision);
        registry.init(file);
        check(registry.get("steam") == null, "Deleted default does not regenerate on same-version restart");
        GiftRegistry.Snapshot older = registry.snapshot();
        older.defaultVersion = 0;
        older.evaluatedDefaultVersion = 0;
        GiftFiles.write(file, older);
        registry.init(file);
        check("ASK".equals(registry.snapshot().updatePrompt), "Recommended update asks before replacing edits");
        registry.resolveDefaultUpdate("SKIP", registry.snapshot().revision);
        registry.init(file);
        check(
            registry.snapshot().updatePrompt.isEmpty() && registry.get("steam") == null,
            "Skip survives restart and retains deletion");
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        check(
            registry.get("steam") != null && "Changed".equals(registry.get("custom").name),
            "Applying defaults preserves custom content");
        older = registry.snapshot();
        older.defaultVersion = 0;
        older.evaluatedDefaultVersion = 0;
        older.skippedVersion = 0;
        GiftFiles.write(file, older);
        registry.init(file);
        check(registry.snapshot().updatePrompt.isEmpty(), "Content-identical version update silently acknowledges");
        older = registry.snapshot();
        older.forcedVersion = -1;
        for (GiftDefinition gift : older.definitions) if (gift.builtIn) gift.name = "Edited default";
        GiftFiles.write(file, older);
        registry.init(file);
        check("FORCE".equals(registry.snapshot().updatePrompt), "Author forced tag replaces edited defaults");
        check(
            !"Edited default".equals(registry.get("starter").name) && registry.get("custom") != null,
            "Forced updates touch only built-ins");
        registry.resolveDefaultUpdate("ACK", registry.snapshot().revision);
        registry.init(file);
        check(registry.snapshot().updatePrompt.isEmpty(), "Forced notification acknowledgement persists");
        GiftDefinition oldCustom = registry.get("custom");
        registry.delete(oldCustom.id, oldCustom.revision);
        GiftDefinition recreated = registry.save(simple(oldCustom.id), 0);
        check(recreated.revision > oldCustom.revision, "Deleting and recreating never reuses a definition revision");
        expectFailure(
            () -> registry.save(oldCustom, oldCustom.revision),
            "Pre-deletion stale editor cannot overwrite recreated gift");
        java.lang.reflect.Field gate = ReflectTestHelper.field(DefaultContentConfig.class, "gifts");
        boolean previous = gate.getBoolean(null);
        try {
            gate.setBoolean(null, false);
            check(
                !registry.isEnabled(registry.get("starter")) && registry.isEnabled(registry.get("custom")),
                "Global switch only gates defaults");
            Path disabled = root.resolve("disabled-new.json");
            registry.init(disabled);
            check(registry.snapshot().definitions.isEmpty(), "Global disable prevents initial injection");
            registry.init(disabled);
            check(registry.snapshot().definitions.isEmpty(), "Empty registry is stable");
        } finally {
            gate.setBoolean(null, previous);
        }
    }

    private static void mixedDefaultPolicies() {
        GiftRegistry.Snapshot state = new GiftRegistry.Snapshot();
        state.revision = 5;
        state.evaluatedDefaultVersion = 1;
        GiftDefinition forced = simple("steam");
        forced.builtIn = true;
        forced.revision = 3;
        forced.name = "Edited steam";
        GiftDefinition recommended = simple("lv");
        recommended.builtIn = true;
        recommended.revision = 4;
        recommended.name = "Edited LV";
        GiftDefinition custom = simple("custom-policy");
        custom.revision = 5;
        state.definitions.add(forced);
        state.definitions.add(recommended);
        state.definitions.add(custom);
        GiftDefinition incomingForced = forced.copy();
        incomingForced.name = "Authored steam";
        incomingForced.updatePolicy = GiftDefinition.UpdatePolicy.FORCED;
        GiftDefinition incomingRecommended = recommended.copy();
        incomingRecommended.name = "Authored LV";
        incomingRecommended.updatePolicy = GiftDefinition.UpdatePolicy.RECOMMENDED;
        GiftRegistry.evaluateDefaultUpgrade(state, Arrays.asList(incomingForced, incomingRecommended), 2);
        check(
            state.definitions.stream()
                .anyMatch(g -> "Authored steam".equals(g.name)),
            "Incoming forced definition overwrites only itself");
        check(
            state.definitions.stream()
                .anyMatch(g -> "Edited LV".equals(g.name)),
            "Incoming recommended definition preserves edits");
        check(
            state.forcedNotificationPending && state.pendingDefaultIds.equals(Arrays.asList("lv")),
            "Mixed updates retain forced notice and recommended request");
        check(
            state.definitions.stream()
                .anyMatch(g -> "custom-policy".equals(g.id)),
            "Mixed updates preserve custom gift");
        for (GiftDefinition gift : state.definitions)
            if (gift.id.equals("steam")) gift.name = "Edited again after release";
        GiftRegistry.evaluateDefaultUpgrade(state, Arrays.asList(incomingForced, incomingRecommended), 2);
        check(
            state.definitions.stream()
                .anyMatch(g -> "Edited again after release".equals(g.name)),
            "Same authored version does not reapply forced updates");
        state.definitions.removeIf(g -> g.id.equals("lv"));
        GiftRegistry.evaluateDefaultUpgrade(state, Arrays.asList(incomingForced, incomingRecommended), 3);
        check(
            state.definitions.stream()
                .noneMatch(g -> g.id.equals("lv")) && state.pendingDefaultIds.contains("lv"),
            "Recommended deleted definition remains deleted until acceptance");
    }

    private static void welcomeMigration(Path root) throws Exception {
        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("welcome.json");
        registry.init(file);
        String id = "gtit.latte_welcome";
        GiftDefinition welcome = registry.get(id);
        check(
            GiftDefaults.isWelcomeLogin(welcome) && registry.isEnabled(welcome)
                && "cat_snack".equals(welcome.shellKey)
                && welcome.shellKey.equals(welcome.iconKey)
                && welcome.icon == null
                && welcome.rewards.size() == 3
                && welcome.randomRewards.isEmpty()
                && welcome.randomCount == 0
                && "0".equals(welcome.wirelessEU),
            "The authored welcome is a login grant with no second box, random rolls, energy or icon override");
        reward(welcome, 0, "gtit:latte_wafer", 2, 0);
        reward(welcome, 1, "gtit:latte_dried", 2, 0);
        reward(welcome, 2, "gtit:latte_custard", 1, 0);
        welcome.trigger = GiftDefinition.Trigger.BQ_COMPLETE;
        check(!GiftDefaults.isWelcomeLogin(welcome), "Changing the trigger revokes the catch-up rule");

        GiftDefinition custom = registry.save(simple("custom-first-login"), 0);
        GiftRegistry.Snapshot old = registry.snapshot();
        old.definitions.removeIf(g -> id.equals(g.id) || "steam".equals(g.id));
        old.definitions.get(0).enabled = false;
        old.pendingDefaultIds.add("lv");
        String originals = GiftFiles.JSON.toJson(old.definitions);
        com.google.gson.JsonObject legacy = GiftFiles.JSON.toJsonTree(old)
            .getAsJsonObject();
        legacy.remove("welcomeInitialized");
        GiftFiles.write(file, legacy);
        registry.init(file);
        GiftRegistry.Snapshot updated = registry.snapshot();
        check(
            updated.welcomeInitialized && updated.revision == old.revision + 1
                && updated.definitions.size() == old.definitions.size() + 1
                && updated.pendingDefaultIds.equals(old.pendingDefaultIds)
                && "ASK".equals(updated.updatePrompt)
                && originals.equals(GiftFiles.JSON.toJson(updated.definitions.subList(0, old.definitions.size())))
                && registry.get(id).revision == updated.revision,
            "Unmarked old library appends one definition and preserves order, removals, disabled flag and decisions");
        registry.init(file);
        check(registry.snapshot().revision == updated.revision, "Reloading does not rewrite the migrated registry");
        registry.delete(id, registry.get(id).revision);
        registry.setDefaultsEnabled(false, registry.snapshot().revision);
        registry.setDefaultsEnabled(true, registry.snapshot().revision);
        registry.init(file);
        check(registry.get(id) == null, "Deleting the welcome grant survives toggling defaults and restarting");
        expectFailure(() -> registry.save(simple(id), 0), "A new custom gift cannot reuse the reserved welcome ID");
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        check(registry.welcomeEnabled(), "An explicit default reset restores a deliberately deleted welcome");

        old.welcomeInitialized = false;
        old.defaultsEnabled = false;
        GiftFiles.write(file, old);
        registry.init(file);
        check(registry.get(id) == null && !registry.snapshot().welcomeInitialized, "Disabled library defers migration");
        registry.setDefaultsEnabled(true, registry.snapshot().revision);
        check(
            registry.isEnabled(registry.get(id)) && registry.get("steam") == null,
            "Re-enabling defaults installs only the outstanding welcome definition");

        old.defaultsEnabled = true;
        GiftDefinition collision = custom.copy();
        collision.id = id;
        old.definitions.add(collision);
        GiftFiles.write(file, old);
        registry.init(file);
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        check(
            !registry.welcomeEnabled() && !GiftDefaults.isWelcomeLogin(registry.get(id))
                && GiftFiles.JSON.toJson(collision)
                    .equals(GiftFiles.JSON.toJson(registry.get(id))),
            "A pre-existing custom gift keeps its ID, contents and normal first-login rule even after a default reset");

        old.definitions.clear();
        for (int i = 0; i < GiftRegistry.MAX_DEFINITIONS; i++) {
            GiftDefinition filler = custom.copy();
            filler.id = "full-" + i;
            old.definitions.add(filler);
        }
        GiftFiles.write(file, old);
        registry.init(file);
        check(
            !registry.snapshot().welcomeInitialized && registry.get(id) == null,
            "A full library defers the addition");
        registry.delete("full-0", custom.revision);
        registry.init(file);
        check(
            registry.isEnabled(registry.get(id))
                && registry.snapshot().definitions.size() == GiftRegistry.MAX_DEFINITIONS,
            "Freeing one slot retries without discarding an existing gift");

        int customCount = GiftRegistry.MAX_DEFINITIONS - GiftDefaults.IDS.length;
        old.definitions.subList(customCount, old.definitions.size())
            .clear();
        String before = GiftFiles.JSON.toJson(old.definitions);
        for (GiftDefinition tier : GiftDefaults.create()) {
            if (GiftDefaults.isWelcomeLogin(tier)) continue;
            tier.revision = old.revision;
            tier.enabled = false;
            old.definitions.add(tier);
        }
        GiftFiles.write(file, old);
        registry.init(file);
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        registry.init(file);
        GiftRegistry.Snapshot packed = registry.snapshot();
        check(
            !packed.welcomeInitialized && registry.get(id) == null
                && registry.get("starter").enabled
                && packed.definitions.size() == GiftRegistry.MAX_DEFINITIONS
                && before.equals(GiftFiles.JSON.toJson(packed.definitions.subList(0, customCount))),
            "A full library accepts all tiers without evicting custom gifts");
        registry.delete("full-0", custom.revision);
        registry.init(file);
        check(registry.welcomeEnabled(), "A slot freed after the tier reset admits the deferred welcome");
    }

    private static void shellBindingMigration(Path root) throws Exception {
        GiftRegistry registry = new GiftRegistry();
        Path file = root.resolve("shell-migration.json");
        registry.init(file);
        GiftRegistry.Snapshot old = registry.snapshot();
        old.definitions.removeIf(g -> GiftDefaults.isWelcomeLogin(g) || g.id.startsWith("gtit.voltage."));
        old.welcomeInitialized = false;
        for (GiftDefinition definition : old.definitions) {
            definition.shellKey = null;
            definition.name = "User edited " + definition.id;
            definition.rewards.clear();
            definition.rewards.add(new GiftConfig.ItemEntry("minecraft:diamond", 37, 0));
        }
        old.definitions.removeIf(g -> "steam".equals(g.id));
        old.defaultsEnabled = false;
        old.updateNotice = false;
        GiftFiles.write(file, old);
        registry.init(file);
        check(
            registry.snapshot().definitions.size() == old.definitions.size() && registry.get("steam") == null,
            "Binding migration does not restore deleted defaults");
        check(
            !registry.snapshot().defaultsEnabled && registry.snapshot().skippedVersion == GiftDefaults.VERSION,
            "Binding migration preserves the disabled library and the ignored legacy content version");
        for (GiftDefinition definition : registry.snapshot().definitions) {
            check(
                GiftShellCatalog.effectiveKey(definition)
                    .equals(definition.iconKey),
                "Every old era binds its physical item");
            check(
                definition.name.equals("User edited " + definition.id) && definition.rewards.size() == 1
                    && definition.rewards.get(0).amount == 37,
                "Binding-only migration preserves user names and rewards");
        }
        long revision = registry.snapshot().revision;
        registry.init(file);
        check(registry.snapshot().revision == revision, "Binding migration is persisted exactly once");
        GiftDefinition first = simple("shared-shell-a");
        first.shellKey = "festival";
        GiftDefinition second = simple("shared-shell-b");
        second.shellKey = "festival";
        registry.save(first, 0);
        registry.save(second, 0);
        registry.init(file);
        check(
            registry.boundDefinitions("festival")
                .size() == 2,
            "Multiple definitions may persist the same shell without a uniqueness restriction");
        check(
            "gtit:starter_gift".equals(GiftShellCatalog.registryName("starter")),
            "Historical starter registry name is retained");
        java.util.Set<String> names = new java.util.HashSet<>();
        for (String key : GiftIconCatalog.keys()) {
            names.add(GiftShellCatalog.registryName(key));
            check(GiftIconCatalog.frameCount(key) == 1, "One static sprite per gift shell");
        }
        check(
            names.size() == 40 && "cat_snack".equals(GiftIconCatalog.keys()[32])
                && names.contains("gtit:cat_snack_gift")
                && "gtit:latte/cat_snack_gift".equals(GiftIconCatalog.atlasResourcePath("cat_snack"))
                && "gtit:gifts/starter".equals(GiftIconCatalog.atlasResourcePath("starter")),
            "The original shells keep their identity and the snack shell keeps its dedicated texture");
        String[] keys = GiftIconCatalog.keys();
        for (String key : Arrays.copyOfRange(keys, 32, keys.length)) {
            GiftDefinition legacy = simple(key);
            legacy.iconKey = "festival";
            check(
                "festival".equals(GiftShellCatalog.effectiveKey(legacy)),
                "Unbound custom ID keeps its original icon");
            legacy.iconKey = key;
            check("starter".equals(GiftShellCatalog.effectiveKey(legacy)), "Old unknown icons retain the fallback");
            legacy.shellKey = key;
            check(key.equals(GiftShellCatalog.effectiveKey(legacy)), "An explicit binding uses the new shell");
        }
        first.shellKey = "unknown";
        expectFailure(first::validate, "Unknown physical shell binding is rejected");
    }

    private static void voltageShellUpgrade(Path root) throws Exception {
        Path file = root.resolve("voltage-shells-v3.json");
        GiftRegistry.Snapshot old = new GiftRegistry.Snapshot();
        old.revision = 1;
        old.defaultsInitialized = old.welcomeInitialized = true;
        old.defaultVersion = old.evaluatedDefaultVersion = 3;
        old.definitions = GiftDefaults.create();
        GiftDefinition custom = simple("zpm");
        custom.shellKey = custom.iconKey = "festival";
        old.definitions.add(custom);
        List<String> expected = new java.util.ArrayList<>();
        for (GiftDefinition gift : old.definitions) {
            gift.revision = old.revision;
            if (!gift.id.startsWith("gtit.voltage.")) continue;
            gift.shellKey = gift.iconKey = "achievement";
            expected.add(gift.id);
        }
        GiftFiles.write(file, old);
        GiftRegistry registry = new GiftRegistry();
        registry.init(file);
        check(
            expected.size() == 7 && expected.equals(registry.snapshot().pendingDefaultIds)
                && "ASK".equals(registry.snapshot().updatePrompt),
            "Only the seven shared v3 carriers are offered for upgrade");
        GiftService.Grant issued = new GiftService.Grant();
        issued.definition = registry.get("gtit.voltage.zpm");
        check("achievement".equals(issued.definition.shellKey), "The v3 carrier survives until acceptance");
        registry.resolveDefaultUpdate("APPLY", registry.snapshot().revision);
        registry.init(file);
        for (String id : expected) {
            GiftDefinition gift = registry.get(id);
            check(id.equals("gtit.voltage." + gift.shellKey), "Upgrade retains ledger ID and binds the tier shell");
        }
        check(
            "achievement".equals(GiftShellCatalog.effectiveKey(issued.definition))
                && "festival".equals(registry.get(custom.id).shellKey)
                && registry.snapshot().updatePrompt.isEmpty(),
            "Old issued grants and same-name custom gifts retain their respective carriers");
    }

    private static void capacityBoundaries(Path root) throws Exception {
        java.lang.reflect.Field gate = ReflectTestHelper.field(DefaultContentConfig.class, "gifts");
        boolean previous = gate.getBoolean(null);
        try {
            gate.setBoolean(null, false);
            GiftRegistry registry = new GiftRegistry();
            Path file = root.resolve("capacity.json");
            registry.init(file);
            for (int i = 0; i < GiftRegistry.MAX_DEFINITIONS; i++) registry.save(simple("capacity-" + i), 0);
            byte[] full = Files.readAllBytes(file);
            long revision = registry.snapshot().revision;
            gate.setBoolean(null, true);
            expectFailure(
                () -> registry.setDefaultsEnabled(true, revision),
                "Enabling defaults cannot exceed registry bound");
            expectFailure(
                () -> registry.resolveDefaultUpdate("APPLY", revision),
                "Applying defaults cannot exceed registry bound");
            check(
                Arrays.equals(full, Files.readAllBytes(file)) && registry.snapshot().definitions.size() == 128,
                "Capacity rejection preserves live and persisted custom definitions");
            GiftRegistry.Snapshot snapshot = registry.snapshot();
            GiftDefinition forced = simple("steam");
            forced.builtIn = true;
            forced.updatePolicy = GiftDefinition.UpdatePolicy.FORCED;
            expectFailure(
                () -> GiftRegistry.evaluateDefaultUpgrade(snapshot, Arrays.asList(forced), GiftDefaults.VERSION + 1),
                "Forced insertion cannot exceed registry bound");
            check(
                snapshot.definitions.size() == 128 && snapshot.pendingDefaultIds.isEmpty(),
                "Capacity preflight precedes update mutation");
            gate.setBoolean(null, false);
            registry.init(file);
            check(registry.snapshot().definitions.size() == 128, "Rejected updates leave a reloadable registry");
        } finally {
            gate.setBoolean(null, previous);
        }
    }

    private static void malformedAndFailedWrites(Path root) throws Exception {
        Path bad = root.resolve("malformed.json");
        byte[] original = "{ broken gift config".getBytes(StandardCharsets.UTF_8);
        Files.write(bad, original);
        GiftRegistry registry = new GiftRegistry();
        try {
            registry.init(bad);
            throw new AssertionError("Malformed registry was accepted");
        } catch (java.io.IOException expected) {
            check(!registry.isReady(), "Malformed registry fails closed");
        }
        check(Arrays.equals(original, Files.readAllBytes(bad)), "Malformed original is never overwritten");
        Path file = root.resolve("failure.json");
        registry.init(file);
        GiftDefinition custom = registry.save(simple("failure-test"), 0);
        Path backup = root.resolve("failure.backup");
        Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
        Files.createDirectory(file);
        custom.name = "Should not publish";
        expectFailure(() -> registry.save(custom, custom.revision), "Write failure propagated");
        check(
            !"Should not publish".equals(registry.get(custom.id).name),
            "Failed writes do not publish in-memory state");
        Files.delete(file);
        Files.move(backup, file);
    }

    private static void wirelessPersistence(Path root) throws Exception {
        UUID target = UUID.randomUUID();
        String token = UUID.randomUUID()
            .toString();
        GiftWirelessEU grant = new GiftWirelessEU(token, target, BigInteger.TEN);
        java.io.File file = root.resolve("wireless.dat")
            .toFile();
        ISaveHandler handler = (ISaveHandler) java.lang.reflect.Proxy.newProxyInstance(
            GiftSystemTest.class.getClassLoader(),
            new Class<?>[] { ISaveHandler.class },
            (proxy, method, args) -> "idcounts".equals(args[0]) ? null : file);
        GlobalEnergyWorldSavedData previous = GlobalEnergyWorldSavedData.INSTANCE;
        java.util.HashMap<UUID, BigInteger> original = GlobalVariableStorage.GlobalEnergy;
        try {
            GiftWirelessEU.bind(handler);
            GlobalVariableStorage.GlobalEnergy = new java.util.HashMap<>();
            Map<UUID, BigInteger> energy = GlobalVariableStorage.GlobalEnergy;
            GlobalEnergyWorldSavedData.INSTANCE = null;
            new GiftWirelessEU(token, target, BigInteger.ZERO).credit();
            expectFailure(grant::credit, "Unavailable wireless service must defer payment");
            check(energy.isEmpty(), "Zero and unavailable grants have no side effects");
            GlobalEnergyWorldSavedData data = new GlobalEnergyWorldSavedData();
            GlobalEnergyWorldSavedData.INSTANCE = data;
            // Existing, readable pre-credit file with an anomalous future timestamp is not an acknowledgement.
            MapStorage storage = new MapStorage(handler);
            storage.setData(data.mapName, data);
            data.markDirty();
            storage.saveAllData();
            check(file.setLastModified(System.currentTimeMillis() + 20000), "Fixture future timestamp");
            grant.credit();
            check(data.isDirty() && BigInteger.TEN.equals(energy.get(target)), "First actual credit schedules saving");
            data.setDirty(false);
            grant.credit();
            check(!data.isDirty() && energy.size() == 2, "Receipt replay leaves clean native storage clean");
            GiftWirelessEU.afterSave();
            check(data.isDirty(), "An unchanged native file must re-arm saving");
            Files.delete(file.toPath());
            data.setDirty(false);
            GiftWirelessEU.afterSave();
            check(data.isDirty(), "Missing native file after dirty was cleared re-arms save");
            Files.write(file.toPath(), new byte[] { 1, 2, 3 });
            check(file.setLastModified(System.currentTimeMillis() + 2000), "Fixture timestamp");
            data.setDirty(false);
            GiftWirelessEU.afterSave();
            check(data.isDirty(), "Truncated native file re-arms save");
            storage.saveAllData();
            check(!data.isDirty() && file.isFile(), "Native save completed");
            GiftWirelessEU.afterSave();
            check(!data.isDirty(), "Successful save does not reschedule itself");
            energy.clear();
            GlobalEnergyWorldSavedData loaded = (GlobalEnergyWorldSavedData) new MapStorage(handler)
                .loadData(data.getClass(), data.mapName);
            check(
                loaded != null && energy.size() == 2
                    && BigInteger.TEN.equals(energy.get(target))
                    && BigInteger.ZERO.equals(energy.get(GiftWirelessEU.receiptKey(token))),
                "Balance and receipt reopen together");
            grant.credit();
            check(
                !data.isDirty() && BigInteger.TEN.equals(energy.get(target)),
                "Persisted replay has no write or credit");
        } finally {
            GiftWirelessEU.bind(null);
            GlobalEnergyWorldSavedData.INSTANCE = previous;
            GlobalVariableStorage.GlobalEnergy = original;
        }
    }

    private static void itemAndEnergyTransactions() {
        String token = UUID.randomUUID()
            .toString();
        UUID target = UUID.randomUUID();
        BigInteger amount = new BigInteger("1234567890123456789012345678901234567890");
        Map<UUID, BigInteger> map = new LinkedHashMap<>();
        map.put(target, BigInteger.TEN);
        check(new GiftWirelessEU(token, target, amount).apply(map), "First wireless transaction applies");
        check(
            map.get(target)
                .equals(amount.add(BigInteger.TEN)),
            "Wireless amount never narrows to long");
        Map<UUID, BigInteger> reloaded = new LinkedHashMap<>(map);
        check(!new GiftWirelessEU(token, target, amount).apply(reloaded), "Serialized-map replay is idempotent");
        UUID otherTeam = UUID.randomUUID();
        check(
            !new GiftWirelessEU(token, otherTeam, amount).apply(reloaded) && !reloaded.containsKey(otherTeam),
            "Team changes cannot replay a token");
        expectFailure(
            () -> new GiftWirelessEU(
                UUID.randomUUID()
                    .toString(),
                target,
                BigInteger.ONE.negate()),
            "Negative wireless payment rejected");
        expectFailure(() -> GiftWirelessEU.receiptKey("forged-token"), "Malformed receipt token rejected");
        ItemStack a = new ItemStack(Items.bread, 63);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("marker", "first");
        a.setTagCompound(tag);
        ItemStack b = a.copy();
        b.stackSize = 2;
        ItemStack[] inventory = { a, null };
        check(GiftService.insert(inventory, Arrays.asList(b)), "Exact inventory insertion plan succeeds");
        check(inventory[0].stackSize == 64 && inventory[1].stackSize == 1, "Stack splitting preserves all items");
        ItemStack distinct = b.copy();
        distinct.getTagCompound()
            .setString("marker", "second");
        check(
            !GiftService.insert(new ItemStack[] { a.copy() }, Arrays.asList(distinct)),
            "Different NBT cannot merge into a full inventory");
        check(
            NekoBqQuestIdParser.parse("0:44")
                .equals(NekoBqQuestIdParser.parse("AAAAAAAAAAAAAAAAAAAALA==")),
            "BQ IDs use trade-machine parser");
        UUID quest = UUID.fromString("d34d34d3-4d34-fb5f-b5fb-5fb4d34d34d0");
        for (String id : Arrays.asList(
            quest.toString(),
            quest.getMostSignificantBits() + ":" + quest.getLeastSignificantBits(),
            " 00000000-1-1-1-000000A== ",
            "00000000-1-1-1-000000A",
            "00000000+1+1+1+000000A==")) {
            check(quest.equals(NekoBqQuestIdParser.parse(id)), "BQ ID resolves to the same quest: " + id);
        }
        check(NekoBqQuestIdParser.parse("0:44:4") == null, "Invalid quest ID is rejected");
        ItemStack packageItem = new ItemStack(Items.bread, 1);
        ItemStack[] smallInventory = { packageItem, null, null };
        java.util.List<ItemStack> largeGift = Arrays.asList(
            new ItemStack(Items.paper, 64),
            new ItemStack(Items.paper, 64),
            new ItemStack(Items.paper, 64),
            new ItemStack(Items.paper, 64));
        GiftService.Withdrawal first = GiftService.planWithdrawal(smallInventory, 0, largeGift, 0);
        check(
            first != null && !first.complete && first.cursor == 2 && first.inventory[0] != null,
            "Oversized gifts deliver a bounded prefix and retain their package");
        check(smallInventory[1] == null && smallInventory[2] == null, "Withdrawal planning never mutates live input");
        first.inventory[1] = null;
        first.inventory[2] = null;
        GiftService.Withdrawal second = GiftService.planWithdrawal(first.inventory, 0, largeGift, first.cursor);
        check(
            second != null && second.complete && second.cursor == 4 && second.inventory[0].getItem() == Items.paper,
            "Saved cursor resumes remaining suffix and consumes the package only after completion");
    }

    private static void partialWithdrawalAcrossStackLimits() {
        GiftService.Grant grant = new GiftService.Grant();
        grant.token = "limits";
        grant.items.add(new GiftConfig.ItemEntry("minecraft:paper", 128, 0));
        grant.items.add(new GiftConfig.ItemEntry("minecraft:paper", 7, 0));
        grant.items.add(new GiftConfig.ItemEntry("minecraft:apple", 1, 0));
        int original = Items.paper.getItemStackLimit();
        try {
            for (int initial : new int[] { 16, 64 }) {
                for (boolean legacy : new boolean[] { false, true }) {
                    Items.paper.setMaxStackSize(initial);
                    NBTTagCompound receipt = new NBTTagCompound();
                    int paper = 0;
                    if (legacy) {
                        receipt.setInteger("limits:delivered", 1);
                        paper = initial;
                    }
                    List<ItemStack> rewards = GiftService.remainingRewards(grant, receipt);
                    ItemStack[] inventory = { new ItemStack(Items.bread), null };
                    GiftService.Withdrawal first = GiftService.planWithdrawal(inventory, 0, rewards, 0);
                    check(first != null && !first.complete, "One empty slot leaves the package in place");
                    paper += first.inventory[1].stackSize;
                    GiftService.recordProgress(grant, receipt, rewards, first.cursor);
                    check(receipt.getInteger("limits:deliveredItems") == paper, "Progress includes legacy stacks");
                    check(receipt.getInteger("limits:delivered") == (legacy ? 2 : 1), "Keep the legacy stack count");
                    Items.paper.setMaxStackSize(initial == 64 ? 16 : 64);
                    rewards = GiftService.remainingRewards(grant, (NBTTagCompound) receipt.copy());
                    ItemStack[] empty = new ItemStack[12];
                    empty[0] = first.inventory[0];
                    GiftService.Withdrawal last = GiftService.planWithdrawal(empty, 0, rewards, 0);
                    check(last != null && last.complete, "Resumed package can finish");
                    int apples = 0;
                    for (ItemStack stack : last.inventory) {
                        if (stack == null) continue;
                        if (stack.getItem() == Items.paper) paper += stack.stackSize;
                        if (stack.getItem() == Items.apple) apples += stack.stackSize;
                    }
                    check(paper == 135 && apples == 1, "Changed stack limits preserve each reward exactly once");
                }
            }
            NBTTagCompound invalid = new NBTTagCompound();
            invalid.setString("limits:delivered", "invalid");
            expectFailure(() -> GiftService.remainingRewards(grant, invalid), "Corrupt legacy progress rejected");
            invalid.setInteger("limits:deliveredItems", 137);
            expectFailure(() -> GiftService.remainingRewards(grant, invalid), "Excess progress rejected");
            invalid.setInteger("limits:deliveredItems", -1);
            expectFailure(() -> GiftService.remainingRewards(grant, invalid), "Negative progress rejected");
        } finally {
            Items.paper.setMaxStackSize(original);
        }
    }

    private static void validation() {
        GiftDefinition gift = simple("bounds");
        gift.wirelessEU = "-1";
        expectFailure(gift::validate, "Negative EU definition rejected");
        gift.wirelessEU = new String(new char[129]).replace('\0', '1');
        expectFailure(gift::validate, "Oversized EU rejected");
        gift.wirelessEU = "0";
        gift.randomCount = 1;
        expectFailure(gift::validate, "Invalid random count rejected");
        gift.randomCount = 0;
        gift.trigger = GiftDefinition.Trigger.BQ_COMPLETE;
        gift.questId = "missing";
        expectFailure(gift::validate, "Invalid BQ ID rejected");
        gift.enabled = false;
        gift.validate();
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream output = new java.io.DataOutputStream(bytes);
            output.writeByte(10);
            output.writeUTF("");
            output.writeByte(7);
            output.writeUTF("forged-array");
            output.writeInt(0x20000000);
            output.writeByte(0);
            String malicious = java.util.Base64.getEncoder()
                .encodeToString(bytes.toByteArray());
            expectFailure(
                () -> GiftNbt.decode(malicious),
                "Overflowing vanilla NBT array length rejected before allocation");
            NBTTagCompound valid = new NBTTagCompound();
            valid.setString("text", "Unicode 礼包");
            String encoded = com.miaokatze.gtit.util.NbtBase64Util.nbtToBase64(valid);
            check(
                "Unicode 礼包".equals(
                    GiftNbt.decode(encoded)
                        .getString("text")),
                "Bounded NBT round trip preserves content");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void nbtBoundaries(Path root) throws Exception {
        NBTTagCompound exact = new NBTTagCompound();
        exact.setByteArray("d", new byte[GiftNbt.MAX_BYTES - 12]);
        String encoded = GiftNbt.encode(exact);
        check(
            java.util.Base64.getDecoder()
                .decode(encoded).length == GiftNbt.MAX_BYTES && exact.equals(GiftNbt.decode(encoded)),
            "Exactly 24 KiB of binary NBT round-trips without truncation");
        GiftConfig.ItemEntry entry = new GiftConfig.ItemEntry("minecraft:chest", 16, 0, exact);
        check(
            exact.equals(
                entry.toItemStack()
                    .getTagCompound()),
            "Item materialization uses the same strict NBT codec");
        entry.toItemStack()
            .getTagCompound()
            .setString("changed", "copy");
        check(
            exact.equals(
                entry.toItemStack()
                    .getTagCompound()),
            "Materialized tags never alias the entry cache");
        NBTTagCompound oversized = new NBTTagCompound();
        oversized.setByteArray("d", new byte[GiftNbt.MAX_BYTES - 11]);
        expectFailure(
            () -> new GiftConfig.ItemEntry("minecraft:chest", 1, 0, oversized),
            "One byte over the NBT limit must reject item construction instead of silently stripping NBT");
        NBTTagCompound tooLongString = new NBTTagCompound();
        tooLongString.setString("long", new String(new char[65536]).replace('\0', 'x'));
        expectFailure(
            () -> new GiftConfig.ItemEntry("minecraft:chest", 1, 0, tooLongString),
            "A string rejected by writeUTF must never become an untagged item");
        GiftConfig.ItemEntry broken = GiftFiles.JSON.fromJson(
            "{\"item\":\"minecraft:chest\",\"amount\":1,\"meta\":0,\"nbtBase64\":\"broken\"}",
            GiftConfig.ItemEntry.class);
        expectFailure(broken::toItemStack, "Malformed legacy NBT fails closed when materialized directly");
        GiftRegistry registry = new GiftRegistry();
        Path path = root.resolve("nbt-boundary.json");
        registry.init(path);
        GiftDefinition gift = simple("nbt-boundary");
        gift.rewards.add(entry);
        GiftDefinition saved = registry.save(gift, 0);
        byte[] before = Files.readAllBytes(path);
        GiftDefinition invalid = saved.copy();
        invalid.rewards.set(0, broken);
        expectFailure(() -> registry.save(invalid, saved.revision), "Invalid NBT cannot replace a saved reward");
        check(
            Arrays.equals(before, Files.readAllBytes(path)) && registry.get(saved.id).revision == saved.revision,
            "Rejected NBT edits preserve the live revision and original file");
        registry.init(path);
        check(
            exact.equals(
                registry.get(saved.id).rewards.get(0)
                    .toItemStack()
                    .getTagCompound()),
            "Boundary-size backpack content survives persistence and reload");
    }

    private static GiftDefinition simple(String id) {
        GiftDefinition result = new GiftDefinition();
        result.id = id;
        result.name = id;
        result.trigger = GiftDefinition.Trigger.FIRST_LOGIN;
        result.icon = null;
        return result;
    }

    private static void expectFailure(Runnable operation, String message) {
        try {
            operation.run();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            return;
        }
        throw new AssertionError(message);
    }

}

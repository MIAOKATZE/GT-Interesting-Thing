// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.Item;

import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.config.GiftConfig;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.testutil.TestRunner;

import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** File-backed regressions run only in Gradle's isolated build/content-policy-test directory. */
public final class DefaultContentPolicyTest {

    private static final Path LOTTERY = Paths.get("config/gtit/lottery/lottery.json");

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtit.testutil.MinecraftTestBootstrap.enter(DefaultContentPolicyTest.class, args)) return;
        Item previousNeko = NekoCurrencyRegistrar.nekoCoinItem;
        Item previousShimmering = NekoCurrencyRegistrar.shimmeringNekoCoinItem;
        try {
            // Headless bootstrap initializes vanilla registries, not GTIT's postInit coin bindings.
            NekoCurrencyRegistrar.nekoCoinItem = Items.gold_nugget;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.emerald;
            runCases();
        } finally {
            NekoCurrencyRegistrar.nekoCoinItem = previousNeko;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = previousShimmering;
        }
    }

    private static void runCases() {
        Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("legacyGiftConfigRoundTrip", DefaultContentPolicyTest::legacyGiftConfigRoundTrip);
        cases.put("managementPermissionDefaultsAndBounds", () -> {
            Path config = Paths.get("config/gtit/default_content.cfg");
            write(config, "defaults {\n}\n");
            DefaultContentConfig.init(
                Paths.get("config")
                    .toFile());
            check(DefaultContentConfig.managementOpLevel() == 2, "existing configs default to OP2");
            for (int configured : new int[] { 1, 2, 3, 4, 5 }) {
                write(config, "permissions {\nI:managementOpLevel=" + configured + "\n}\n");
                DefaultContentConfig.init(
                    Paths.get("config")
                        .toFile());
                check(
                    DefaultContentConfig.managementOpLevel() == Math.max(2, Math.min(4, configured)),
                    "management level must stay within OP2-4");
            }
            flags(true, true, true);
        });
        cases.put("threeIndependentSwitches", () -> {
            for (int mask = 0; mask < 8; mask++) {
                flags((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
                check(DefaultContentConfig.loadDefaultTradeGroups() == ((mask & 1) != 0), "trade switch");
                check(DefaultContentConfig.loadDefaultLottery() == ((mask & 2) != 0), "lottery switch");
                check(DefaultContentConfig.loadDefaultGifts() == ((mask & 4) != 0), "gift switch");
            }
        });
        cases.put("freshDisabledDoesNotSeedPools", () -> {
            flags(true, false, true);
            check(LotteryConfig.getDefaultConfig().pools.isEmpty(), "disabled defaults must be empty");
        });
        cases.put("explicitEmptyNeverRegenerates", () -> {
            flags(true, true, true);
            write(LOTTERY, "{\"pools\": []}\n");
            check(LotteryConfig.load().pools.isEmpty(), "intentional empty configuration stays empty");
            check(read(LOTTERY).equals("{\"pools\": []}\n"), "empty configuration is not rewritten");
        });
        cases.put("disabledDefaultsHiddenWithoutRewriting", () -> {
            flags(true, true, true);
            LotteryConfig.save(LotteryConfig.getDefaultConfig());
            String original = read(LOTTERY);
            flags(true, false, true);
            check(LotteryConfig.load().pools.isEmpty(), "shipped pools hidden");
            check(read(LOTTERY).equals(original), "disabled content remains on disk");
        });
        cases.put("legacyDefaultsRecognizedByWholeDefinition", () -> {
            flags(true, true, true);
            LotteryConfig.LotteryConfigData data = LotteryConfig.getDefaultConfig();
            for (LotteryPool pool : data.pools) pool.bundledDefaultSignature = "";
            flags(true, false, true);
            LotteryConfig.suppressBundledDefaults(data);
            check(data.pools.isEmpty(), "legacy shipped contents hidden");
        });
        cases.put("editedDefaultAndCustomPoolSurvive", () -> {
            flags(true, true, true);
            LotteryConfig.LotteryConfigData data = LotteryConfig.getDefaultConfig();
            data.pools.get(0)
                .getEntries()
                .get(0)
                .setWeight(217);
            LotteryPool custom = new LotteryPool("custom", "custom", "", 0, PityConfig.createDefault());
            custom.getEntries()
                .add(LotteryEntry.createItemPrize("x", "minecraft:bread", 0, 1, 1, 1, LotteryRarity.COMMON));
            data.pools.add(custom);
            flags(true, false, true);
            LotteryConfig.suppressBundledDefaults(data);
            check(data.pools.size() == 2, "custom and edited definition retained");
            check(
                data.pools.get(0)
                    .getEntries()
                    .get(0)
                    .getWeight() == 217,
                "edit remains exact");
            check(
                "custom".equals(
                    data.pools.get(1)
                        .getId()),
                "custom pool remains");
        });
        cases.put("legacyIdAloneNeverMarksCustomAsDefault", () -> {
            flags(true, true, true);
            LotteryConfig.LotteryConfigData data = LotteryConfig.getDefaultConfig();
            for (LotteryPool pool : data.pools) {
                pool.bundledDefaultSignature = "";
                pool.setName("customized " + pool.getId());
            }
            flags(true, false, true);
            LotteryConfig.suppressBundledDefaults(data);
            check(data.pools.size() == 2, "same IDs with custom names are retained");
        });
        cases.put("malformedConfigPreserved", () -> {
            flags(true, true, true);
            write(LOTTERY, "{broken-user-file\n");
            check(LotteryConfig.load().pools.isEmpty(), "malformed config cannot grant fallback prizes");
            check(read(LOTTERY).equals("{broken-user-file\n"), "malformed file is preserved for repair");
        });
        cases.put("reenablingRestoresUnmodifiedSavedDefaults", () -> {
            flags(true, true, true);
            LotteryConfig.save(LotteryConfig.getDefaultConfig());
            flags(true, false, true);
            check(LotteryConfig.load().pools.isEmpty(), "disabled on load");
            flags(true, true, true);
            check(LotteryConfig.load().pools.size() == 2, "reenabled from unchanged saved definitions");
        });
        cases.put("rebuildWithHiddenPools", DefaultContentPolicyTest::rebuildWithHiddenPools);
        cases.put("stageLottery", DefaultContentPolicyTest::stageLottery);
        TestRunner.run(DefaultContentPolicyTest.class, cases);
    }

    private static void rebuildWithHiddenPools() {
        flags(true, true, true);
        LotteryConfig.LotteryConfigData before = LotteryConfig.getDefaultConfig();
        LotteryPool custom = new LotteryPool("custom", "custom", "", 0, PityConfig.createDefault());
        custom.getEntries()
            .add(LotteryEntry.createItemPrize("x", "minecraft:bread", 0, 1, 1, 1, LotteryRarity.COMMON));
        LotteryPoolSlots.resize(custom, 10);
        before.pools.add(1, custom);
        LotteryConfig.save(before);
        flags(true, false, true);
        try {
            LotteryConfig.LotteryConfigData visible = LotteryConfig.load();
            check(visible.pools.size() == 1, "only the custom pool is editable");
            LotteryPool hidden = before.pools.get(0);
            check(!LotteryConfig.clearPrizes(hidden.getId(), LotteryConfig.signature(hidden)), "hidden pool protected");
            check(
                LotteryConfig.clearPrizes("custom", LotteryConfig.signature(visible.pools.get(0))),
                "clear custom pool");
            LotteryConfig.LotteryConfigData draft = LotteryConfig.load();
            draft.pools.get(0)
                .getEntries()
                .set(0, LotteryEntry.createItemPrize("x", "minecraft:stick", 0, 1, 1, 1, LotteryRarity.COMMON));
            LotteryConfig.save(draft);
            draft = LotteryConfig.load();
            check(draft.pools.size() == 1, "refilling does not reveal or replace hidden pools");
            LotteryPoolSlots.resize(draft.pools.get(0), 4);
            LotteryConfig.save(draft);
            check(draft.pools.size() == 1, "saving preserves the editor view");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            flags(true, true, true);
        }
        LotteryConfig.LotteryConfigData after = LotteryConfig.load();
        check(after.pools.size() == 3, "both hidden pools restored when reenabled");
        for (int i : new int[] { 0, 2 }) {
            check(
                LotteryConfig.signature(before.pools.get(i))
                    .equals(LotteryConfig.signature(after.pools.get(i))),
                "hidden pool definition and position retained");
        }
        List<LotteryEntry> rebuilt = after.pools.get(1)
            .getEntries();
        check(
            rebuilt.size() == 4 && "minecraft:stick".equals(
                rebuilt.get(0)
                    .getItem()),
            "custom pool rebuilt");
    }

    private static void stageLottery() {
        flags(true, true, true);
        LotteryConfig.save(LotteryConfig.getDefaultConfig());
        List<LotteryPool> pools = LotteryConfig.load().pools;
        check(pools.size() == 2, "both default pools loaded");
        Path missing = Paths.get("no-stage-override.json");
        try {
            check(StageRewards.load(missing), "bundled reward catalog");
            for (LotteryPool base : pools) {
                base.bindStageRewards();
                String original = LotteryConfig.signature(base);
                check(base.forStage(null) == base, "no catalog preserves defaults");
                for (String id : "石器 蒸汽 LV MV HV EV IV LuV ZPM UV UHV UEV UIV UMV UXV".split(" ")) {
                    StageRewards.Tier tier = StageRewards.byId(id);
                    LotteryPool view = base.forStage(tier);
                    checkWheel(view);
                    check(id.equals(view.stageId()) && view == base.forStage(tier), "stable view " + id);
                    check(
                        view.getId()
                            .equals(base.getId()) && view.getPityConfig() == base.getPityConfig()
                            && view.getCostItems()
                                .equals(base.getCostItems())
                            && view.getCostPerDraw() == base.getCostPerDraw(),
                        "pity, payment and pool identity " + id);
                    check(
                        view.getEntries()
                            .size()
                            == base.getEntries()
                                .size(),
                        "wheel size");
                    for (int i = 0; i < base.getEntries()
                        .size(); i++) {
                        LotteryEntry before = base.getEntries()
                            .get(i);
                        LotteryEntry after = view.getEntries()
                            .get(i);
                        String key = "lottery/" + base.getId() + "/" + before.getId();
                        check(
                            before.getId()
                                .equals(after.getId()) && after.getRarity() == before.getRarity()
                                && after.getWeight() == before.getWeight(),
                            "odds " + key);
                        if (before.isNekoPrize()) {
                            check(before == after, "currency return unchanged");
                        } else {
                            check(
                                tier.items(key)
                                    .size() == 1,
                                "one item per slot " + key);
                            StageRewards.Stack prize = tier.items(key)
                                .get(0);
                            check(
                                prize.item.equals(after.getItem()) && prize.meta == after.getMeta()
                                    && prize.minAmount == after.getMinAmount()
                                    && prize.amount == after.getMaxAmount(),
                                "correct replacement " + id + "/" + key);
                        }
                    }
                }
                LotteryPool first = base.forStage(StageRewards.byId("石器"));
                stagePreview(first, base.forStage(StageRewards.byId("HV")));
                check(StageRewards.load(missing), "reload catalog");
                LotteryPool reloaded = base.forStage(StageRewards.byId("石器"));
                check(
                    first != reloaded && first.previewKey()
                        .equals(reloaded.previewKey()),
                    "refresh by catalog identity");
                check(original.equals(LotteryConfig.signature(base)), "never persist a stage view to the base pool");
                base.getEntries()
                    .get(0)
                    .setWeight(217);
                base.bindStageRewards();
                check(base.forStage(StageRewards.byId("HV")) == base, "edited defaults remain custom");
            }
            customWheels();
        } finally {
            LotteryClientData.resetSession();
            StageRewards.clear();
        }
    }

    private static void checkWheel(LotteryPool first) {
        Random random = new Random(27);
        boolean neko = "neko".equals(first.getId());
        LotteryRarity trigger = neko ? LotteryRarity.EPIC : LotteryRarity.LEGENDARY;
        LotteryPool active = first;
        check(first.top() == trigger, "highest drawable rarity");
        LotterySyncPacket edit = new LotterySyncPacket(Collections.singletonList(first), null, null, true);
        LotteryClientData.PoolSummary summary = edit.parsePools()
            .get(0);
        for (int round = 2; round <= 12; round++) {
            check(
                active.afterWin(neko ? LotteryRarity.RARE : LotteryRarity.EPIC, random) == active,
                "lower rarity stays");
            LotteryPool next = active.afterWin(trigger, random);
            check(next.getBoardNumber() == round && first.getBoardNumber() == 1, "original view stays unchanged");
            for (int i = 0; i < active.getEntries()
                .size(); i++) {
                LotteryEntry before = active.getEntries()
                    .get(i);
                LotteryEntry after = next.getEntries()
                    .get(i);
                check(
                    summary.options.get(i)
                        .size() == (before.isNekoPrize() ? 1 : 4),
                    "editor candidates");
                check((before == after) == before.isNekoPrize(), "all items rotate, all currencies stay");
                check(before.getRarity() == after.getRarity() && before.getWeight() == after.getWeight(), "same odds");
            }
            LotteryPool restored = first.restoreBoard(next.saveBoard());
            check(
                restored.previewKey()
                    .equals(next.previewKey())
                    && !active.previewKey()
                        .equals(next.previewKey()),
                "persist board and invalidate previous clicks");
            active = next;
        }
    }

    private static void customWheels() {
        LotteryConfig.LotteryConfigData data = LotteryConfig.getDefaultConfig();
        LotteryPool staged = data.pools.get(0);
        staged.preserveStageRewards();
        LotteryEntry slot = staged.getEntries()
            .get(0);
        LotteryEntry apple = LotteryEntry.createItemPrize("x", "minecraft:apple", 0, 5, 8, 10, LotteryRarity.COMMON);
        LotteryEntry stick = LotteryEntry.createItemPrize("x", "minecraft:stick", 0, 1, 2, 10, LotteryRarity.COMMON);
        slot.setChoices("HV", Arrays.asList(apple, stick));
        LotteryPool custom = new LotteryPool(
            "custom",
            "custom",
            NekoCurrencyRegistrar.NEKO_ID,
            1,
            PityConfig.createDefault());
        apple.setChoices("", Arrays.asList(apple, stick));
        custom.getEntries()
            .add(apple);
        custom.getEntries()
            .add(LotteryEntry.createItemPrize("disabled", "minecraft:coal", 0, 1, 1, 0, LotteryRarity.EPIC));
        data.pools.add(custom);
        LotteryConfig.save(data);
        data = LotteryConfig.load();
        staged = data.pools.get(0);
        staged.bindStageRewards();
        LotteryPool hv = staged.forStage(StageRewards.byId("HV"));
        check(
            hv.options(0)
                .size() == 2
                && hv.options(0)
                    .get(0)
                    .getMinAmount() == 5,
            "staged editor primary");
        check(
            hv.options(1)
                .size() == 4
                && staged.forStage(StageRewards.byId("LV"))
                    .options(0)
                    .size() == 4,
            "other slots and voltages untouched");
        custom = data.pools.get(2);
        custom.bindStageRewards();
        LotteryPool next = custom.afterWin(LotteryRarity.COMMON, new Random(1));
        check(
            next.getBoardNumber() == 2 && "minecraft:stick".equals(
                next.getEntries()
                    .get(0)
                    .getItem()),
            "custom pool rotates at highest enabled rarity");
        LotteryDrawResult first = new LotteryDrawResult(
            custom.getEntries()
                .get(0),
            false,
            false,
            0,
            6);
        LotteryDrawResult second = new LotteryDrawResult(
            next.getEntries()
                .get(0),
            false,
            false,
            0,
            2);
        first.rotated = second.rotated = true;
        LotteryResultPacket packet = new LotteryResultPacket(
            "custom",
            Arrays.asList(first, second),
            LotteryClientData.RESULT_SUCCESS);
        ByteBuf buffer = Unpooled.buffer();
        try {
            packet.toBytes(buffer);
            LotteryResultPacket copy = new LotteryResultPacket();
            copy.fromBytes(buffer);
            LotteryClientData.updateDrawResult(copy.getPoolId(), copy.getResults(), copy.getResultCode());
            check(
                LotteryClientData.refreshCount() == 2 && "minecraft:apple".equals(
                    copy.getResults()
                        .get(0).prize.getItem())
                    && "minecraft:stick".equals(
                        copy.getResults()
                            .get(1).prize.getItem()),
                "per-draw prizes across board changes");
        } finally {
            buffer.release();
        }
        clearPool(data, hv);
    }

    private static void clearPool(LotteryConfig.LotteryConfigData before, LotteryPool displayed) {
        LotterySyncPacket packet = new LotterySyncPacket(Collections.singletonList(displayed), null, null, true);
        LotteryClientData.PoolSummary editor = packet.parsePools()
            .get(0);
        LotteryPool original = before.pools.get(0);
        check(editor.editRevision.equals(LotteryConfig.signature(original)), "confirm against all tiers");
        String saved = read(LOTTERY);
        flags(true, false, true);
        try {
            check(!LotteryConfig.clearPrizes("custom", editor.editRevision), "different pool rejected");
            check(!LotteryConfig.clearPrizes(editor.id, "stale"), "stale editor rejected");
            check(saved.equals(read(LOTTERY)), "rejected clear leaves file intact");
            check(LotteryConfig.clearPrizes(editor.id, editor.editRevision), "clear selected prize pool");
            check(!LotteryConfig.clearPrizes(editor.id, editor.editRevision), "reject replay of obsolete clear");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            flags(true, true, true);
        }
        LotteryConfig.LotteryConfigData after = LotteryConfig.load();
        check(before.pools.size() == after.pools.size(), "hidden pools retained");
        for (int i = 1; i < before.pools.size(); i++) {
            check(
                LotteryConfig.signature(before.pools.get(i))
                    .equals(LotteryConfig.signature(after.pools.get(i))),
                "sibling pool unchanged");
        }
        LotteryPool draft = after.pools.get(0);
        draft.bindStageRewards();
        check(!draft.validate() && draft.getPityPrizeEntry() == null, "no paid draws or pity on an empty pool");
        check(
            draft.getEntries()
                .size()
                == original.getEntries()
                    .size()
                && draft.getCostPerDraw() == original.getCostPerDraw()
                && draft.getPityConfig()
                    .getHardPityThreshold()
                    == original.getPityConfig()
                        .getHardPityThreshold(),
            "slots, price and pity retained");
        for (LotteryEntry entry : draft.getEntries()) {
            check(
                entry.isEmptyPlaceholder() && entry.isNekoPrize()
                    && entry.randomAmount() == 1
                    && entry.stageWheel == null
                    && entry.wheel == null,
                "one disabled coin per slot, no alternate rewards");
        }
        LotteryPoolSlots.resize(draft, 4);
        draft.getEntries()
            .set(0, LotteryEntry.createItemPrize("bread", "minecraft:stick", 0, 1, 1, 1, LotteryRarity.COMMON));
        LotteryConfig.save(after);
        LotteryPool rebuilt = LotteryConfig.load().pools.get(0);
        rebuilt.bindStageRewards();
        check(
            rebuilt.validate() && rebuilt.forStage(StageRewards.byId("HV")) == rebuilt && !rebuilt.rotates(),
            "freshly edited pools never restore the bundled tier wheel");
    }

    private static void stagePreview(LotteryPool first, LotteryPool next) {
        UUID team = UUID.randomUUID();
        String id = first.getId();
        LotterySyncPacket before = new LotterySyncPacket(
            Collections.singletonList(first),
            Collections.singletonMap(id, 12),
            null);
        before.stamp(team);
        LotteryClientData.applySnapshot(before);
        LotteryRequestPacket click = new LotteryRequestPacket(id, 10, 1, 2, 3, 0);
        ByteBuf buffer = Unpooled.buffer();
        try {
            click.toBytes(buffer);
            LotteryRequestPacket decoded = new LotteryRequestPacket();
            decoded.fromBytes(buffer);
            check(decoded.matchesPreview(first) && !decoded.matchesPreview(next), "reject stale preview before debit");
            buffer.clear();
            ByteBufUtils.writeUTF8String(buffer, id);
            buffer.writeInt(10)
                .writeInt(1)
                .writeInt(2)
                .writeInt(3)
                .writeInt(0);
            ByteBufUtils.writeUTF8String(buffer, team.toString());
            decoded.fromBytes(buffer);
            check(
                !buffer.isReadable() && id.equals(decoded.getPoolId()) && !decoded.matchesPreview(first),
                "a legacy request without a preview decodes safely but never charges");
        } finally {
            buffer.release();
        }
        LotteryClientData.DrawResult winner = new LotteryClientData.DrawResult();
        winner.entryId = first.getEntries()
            .get(0)
            .getId();
        LotteryClientData.updateDrawResult(id, Collections.singletonList(winner), LotteryClientData.RESULT_SUCCESS);
        LotterySyncPacket after = new LotterySyncPacket(
            Collections.singletonList(next),
            Collections.singletonMap(id, 13),
            null);
        after.stamp(team);
        LotteryClientData.applySnapshot(after);
        LotteryClientData.applySnapshot(before);
        check(
            next.stageId()
                .equals(LotteryClientData.getPool(id).stage) && LotteryClientData.getPityCounter(id) == 13,
            "old preview cannot replace current stage or pity");
        check(
            winner.prize.getItem()
                .equals(
                    first.getEntries()
                        .get(0)
                        .getItem()),
            "keep winning item during animation");
    }

    private static void legacyGiftConfigRoundTrip() {
        Path file = Paths.get("config/gtit/gift_config.json");
        try {
            // Isolated scratch only. Never assume ownership of a pre-existing gift file.
            check(!Files.exists(file), "Legacy gift scratch must start empty");
            try {
                GiftConfig.loadConfig();
                String defaults = read(file);
                GiftConfig.setRandomCount(0);
                GiftConfig.saveConfig();
                GiftConfig.setRandomCount(1);
                GiftConfig.loadConfig();
                check(GiftConfig.getRandomCount() == 0, "Legacy edits reopen before migration");
                GiftConfig.resetToDefault();
                check(defaults.equals(read(file)), "First load and explicit reset publish identical defaults");
                write(file, "{broken");
                try {
                    GiftConfig.loadConfig();
                    throw new AssertionError("Broken legacy gift configuration must fail");
                } catch (IllegalStateException expected) {
                    check("{broken".equals(read(file)), "Malformed original must remain untouched");
                }
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void flags(boolean trades, boolean lottery, boolean gifts) {
        write(
            Paths.get("config/gtit/default_content.cfg"),
            "defaults {\nB:loadDefaultTradeGroups=" + trades
                + "\nB:loadDefaultLottery="
                + lottery
                + "\nB:loadDefaultGifts="
                + gifts
                + "\n}\n");
        DefaultContentConfig.init(
            Paths.get("config")
                .toFile());
    }

    private static void write(Path path, String value) {
        try {
            Files.createDirectories(path.getParent());
            Files.write(path, value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

    private static String read(Path path) {
        try {
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.testutil.RewardDeliveryTestPlayer;
import com.miaokatze.gtit.trade.NekoWalletManager;
import com.miaokatze.gtit.util.NbtBase64Util;
import com.miaokatze.gtit.util.PlayerLookup;

/** Exact reward entitlement tests; all persistence and inventory work is actual production code. */
public final class SignInRewardConservationTest {

    private static final DailySignInManager MANAGER = DailySignInManager.INSTANCE;

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(SignInRewardConservationTest.class, args)) return;
        SignInCarouselTest.main(new String[0]);
        calendarLabelsMatchRewardTargets();
        // These focused fixtures bind a temporary save directory instead of starting a server.
        try {
            Field ready = ReflectTestHelper.field(DailySignInManager.class, "sessionUnavailable");
            ready.setBoolean(DailySignInManager.INSTANCE, false);
        } catch (AssertionError legacyBaseline) { /* Pre-fence baseline comparison. */ }
        Field directory = ReflectTestHelper.field(DailySignInManager.class, "saveDir");
        directory.set(
            MANAGER,
            Files.createTempDirectory("gtit-signin-conservation-")
                .toFile());
        Field walletDirectory = NekoWalletManager.class.getDeclaredField("saveDir");
        Field walletReady = NekoWalletManager.class.getDeclaredField("acceptingWallets");
        walletDirectory.setAccessible(true);
        walletReady.setAccessible(true);
        Object previousDirectory = walletDirectory.get(NekoWalletManager.INSTANCE);
        boolean previousReady = walletReady.getBoolean(NekoWalletManager.INSTANCE);
        walletDirectory.set(
            NekoWalletManager.INSTANCE,
            Files.createTempDirectory("gtit-signin-wallet-")
                .toFile());
        walletReady.setBoolean(NekoWalletManager.INSTANCE, true);
        try {
            onlineTemplateMigration();
            poolWireBoundaries();
            stageGrantsFollowOriginalTemplates();
            configure(new SignInReward("neko", 7, Collections.singletonList(item(256))));
            String[] cases = args.length > 0 && "baseline".equals(args[0])
                ? new String[] { "canceledDropRetainsOnlyRemainingQuantity", "malformedRewardsDoNotConsumeClaims",
                    "corruptExistingFileIsNeverReplaced", "failedWorldSwitchNeverServesOldClaims" }
                : new String[] { "offlineRewardsSurviveLogoutAndReload", "canceledDropRetainsOnlyRemainingQuantity",
                    "hugeConfiguredRewardsUseBoundedAttempts", "malformedRewardsDoNotConsumeClaims",
                    "onlineRewardUsesSamePendingLedger", "corruptExistingFileIsNeverReplaced",
                    "requestActorMustBeCurrentSession", "failedWorldSwitchNeverServesOldClaims" };
            int failed = 0;
            for (String name : cases) {
                try {
                    SignInRewardConservationTest.class.getDeclaredMethod(name)
                        .invoke(null);
                    System.out.println("PASS " + name);
                } catch (ReflectiveOperationException failure) {
                    failed++;
                    System.err.println("FAIL " + name + ": " + failure.getCause());
                }
            }
            if (failed != 0) throw new AssertionError(failed + " sign-in regressions failed");
        } finally {
            walletReady.setBoolean(NekoWalletManager.INSTANCE, previousReady);
            walletDirectory.set(NekoWalletManager.INSTANCE, previousDirectory);
        }

    }

    private static void calendarLabelsMatchRewardTargets() {
        // Include both century leap rules, all weekday offsets and six-row months.
        for (int year = 1900; year <= 2100; year++) {
            for (int month = 1; month <= 12; month++) {
                LocalDate first = LocalDate.of(year, month, 1);
                SignInCalendarGui.MonthInfo grid = SignInCalendarGui.MonthInfo.compute(first.toString());
                int day = 0;
                for (int cell = 0; cell < 42; cell++) {
                    String date = grid.dates[cell];
                    String label = grid.labels[cell];
                    if (date.isEmpty()) {
                        check(label.isEmpty(), "Empty cells have no date label");
                        continue;
                    }
                    LocalDate expected = first.plusDays(day++);
                    check(
                        expected.toString()
                            .equals(date),
                        "Calendar dates must be ordered and contiguous");
                    check(
                        Integer.toString(day)
                            .equals(label),
                        "Label and reward target must agree");
                    check(
                        expected.getDayOfWeek()
                            .getValue() == cell % 7 + 1,
                        "Monday-first header alignment");
                    check(AnniversaryEntry.isValidMonthDay(date.substring(5)), "Valid dates can be anniversaries");
                }
                check(day == first.lengthOfMonth(), "All days must be visible");
            }
        }
        check(!AnniversaryEntry.isValidMonthDay("02-30"), "Reject invalid birthdays");
        check(!AnniversaryEntry.isValidMonthDay("04-31"), "Reject invalid anniversary dates");
    }

    private static RewardItem item(int amount) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("receipt", "tagged-signin-reward");
        return new RewardItem("minecraft:iron_ingot", amount, 0, NbtBase64Util.nbtToBase64(tag));
    }

    private static void configure(SignInReward reward) throws Exception {
        set(DailySignInConfig.class, "weekdayDefault", reward);
        set(DailySignInConfig.class, "weekendDefault", reward);
        set(DailySignInConfig.class, "rewardTiers", Collections.emptyList());
        set(DailySignInConfig.class, "cumulativeTiers", Collections.emptyList());
        set(DailySignInConfig.class, "dayOverrides", Collections.emptyMap());
        set(DailySignInConfig.class, "incrementEnabled", false);
    }

    private static void onlineTemplateMigration() {
        JsonObject original = new JsonObject();
        List<OnlineTimeRewardTier> defaults = OnlineTimeConfig.readTiers(original);
        check(
            defaults.size() == 4 && defaults.get(3)
                .getRequiredSeconds() == 21600
                && defaults.get(3)
                    .getCurrencyAmount() == 60,
            "new online template");
        JsonArray tiers = new JsonArray();
        original.add("tiers", tiers);
        check(
            OnlineTimeConfig.readTiers(original)
                .isEmpty(),
            "empty schedule stays empty");
        for (OnlineTimeRewardTier tier : defaults.subList(0, 3)) {
            JsonObject row = new JsonObject();
            row.addProperty("seconds", tier.getRequiredSeconds());
            row.addProperty("currency", tier.getCurrencyId());
            row.addProperty("amount", tier.getCurrencyAmount());
            row.addProperty("item", "");
            row.addProperty("item_amount", 0);
            row.addProperty("item_meta", 0);
            row.addProperty("item_nbt", "");
            tiers.add(row);
        }
        check(
            OnlineTimeConfig.readTiers(original)
                .size() == 4 && tiers.size() == 3,
            "upgrade without rewriting input");
        original.addProperty("version", new OnlineTimeConfig.ConfigData().version);
        check(
            OnlineTimeConfig.readTiers(original)
                .size() == 3,
            "intentional deletion survives reload");
        original.remove("version");
        JsonObject last = tiers.get(2)
            .getAsJsonObject();
        last.addProperty("amount", 49);
        check(
            OnlineTimeConfig.readTiers(original)
                .size() == 3,
            "custom payout preserved");
        last.addProperty("amount", 50);
        last.addProperty("item", "minecraft:apple");
        last.addProperty("item_amount", 1);
        check(
            OnlineTimeConfig.readTiers(original)
                .size() == 3,
            "custom item preserved");
    }

    private static void poolWireBoundaries() {
        JsonObject payout = new JsonObject();
        payout.addProperty("currency", "neko");
        payout.addProperty("amount", 48);
        JsonArray options = new JsonArray();
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        try {
            JsonObject coin = new JsonObject();
            coin.addProperty("currency", "neko");
            coin.addProperty("amount", 1);
            SignInPool cleared = new SignInPool(
                "HV",
                "online21600",
                StageRewards.Claim.local("online21600", coin, options, 0));
            SignInPool.write(buf, cleared);
            SignInPool.write(buf, null);
            SignInPool empty = SignInPool.read(buf);
            check(
                empty.claim.local && empty.revision() == cleared.revision()
                    && empty.draws() == 0
                    && SignInPool.read(buf) == null
                    && !buf.isReadable(),
                "coin-only pool distinct from absent pool");
            SignInReward reward = empty.pick(null);
            check(
                reward.getCurrencyId()
                    .equals("neko") && reward.getCurrencyAmount() == 1
                    && !reward.hasItems(),
                "cleared multi-draw tier pays one coin");
            DailySignInData data = new DailySignInData();
            data.rememberClaim("2027-01-01", empty, reward);
            check(
                data.claimedToday("2027-01-01")
                    .isEmpty(),
                "no empty item receipt on wire");
            for (int n = 1; n <= 40; n++) {
                JsonObject item = new JsonObject();
                item.addProperty("item", "minecraft:stone");
                item.addProperty("meta", n);
                item.addProperty("amount", 1);
                JsonArray items = new JsonArray();
                items.add(item);
                JsonObject option = new JsonObject();
                option.addProperty("weight", 1);
                option.add("items", items);
                options.add(option);
                SignInPool local = new SignInPool(
                    "HV",
                    "weekday",
                    StageRewards.Claim.local("weekday", payout, options, Math.min(4, n)));
                buf.clear();
                SignInPool.write(buf, local);
                SignInPool roundTrip = SignInPool.read(buf);
                check(
                    roundTrip.claim.local && roundTrip.revision() == local.revision() && !buf.isReadable(),
                    "independent pool survives sync at every size");
                if (n < 2) continue;
                for (int draws = 0; draws <= Math.min(n, 4); draws++) {
                    StageRewards.Claim claim = new StageRewards.Claim("weekday", payout, options, draws);
                    SignInPool pool = new SignInPool("HV", "weekday", claim);
                    buf.clear();
                    SignInPool.write(buf, pool);
                    if (draws < 4) check(buf.getUnsignedByte(0) == (n | draws << 6), "legacy header unchanged");
                    SignInPool copy = SignInPool.read(buf);
                    check(copy.revision() == pool.revision() && !buf.isReadable(), "size and draw count round-trip");
                    if (n == 40) check("2.5%".equals(copy.chance(0)), "single-item odds do not scale with draw count");
                    if (draws == 0) continue;
                    SignInPool uniform = new SignInPool(
                        "HV",
                        "weekday",
                        new StageRewards.Claim("weekday", payout, options, draws, true));
                    check(uniform.revision() != pool.revision(), "uniform mode invalidates a weighted draft");
                    buf.clear();
                    SignInPool.write(buf, uniform);
                    SignInPool.write(buf, pool);
                    SignInPool decoded = SignInPool.read(buf);
                    check(
                        decoded.claim.uniform && decoded.revision() == uniform.revision()
                            && decoded.chance(n - 1)
                                .equals(SignInPool.chance(1, n)),
                        "uniform draw count, mode and odds");
                    check(
                        SignInPool.read(buf)
                            .revision() == pool.revision() && !buf.isReadable(),
                        "uniform and weighted pools share a packet");
                }
            }
        } finally {
            buf.release();
        }
    }

    private static void verifyPool(SignInReward preview) {
        SignInPool pool = preview.getPool();
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        try {
            preview.writeToByteBuf(buf);
            SignInReward client = SignInReward.readFromByteBuf(buf);
            check(
                !buf.isReadable() && client.getPool()
                    .revision() == pool.revision(),
                "complete pool on wire");
        } finally {
            buf.release();
        }
        int ticket = 0;
        for (StageRewards.Bundle option : pool.claim.pool) {
            for (int j = 0; j < option.weight; j++) {
                int draw = ticket++;
                int[] calls = { 0 };
                java.util.Random rng = new java.util.Random(0L) {

                    @Override
                    public int nextInt(int bound) {
                        if (calls[0]++ == 0) {
                            check(bound == pool.total, "weight sum");
                            return draw;
                        }
                        check(bound > 0 && bound <= pool.total - option.weight, "remove previous weight");
                        return bound - 1;
                    }
                };
                SignInReward settled = StageSignIn.collect(preview, rng);
                check(
                    StageSignIn.collect(settled, rng) == settled && calls[0] == pool.draws(),
                    "no reroll on settled delivery");
                check(
                    settled.getCurrencyAmount() == preview.getCurrencyAmount() && settled.getCurrencyId()
                        .equals(preview.getCurrencyId()),
                    "fixed payout");
                check(
                    settled.getItems()
                        .size() == pool.draws(),
                    "configured draw count");
                java.util.Set<String> chosen = new java.util.HashSet<>();
                for (RewardItem item : settled.getItems())
                    check(chosen.add(item.getItemId() + "@" + item.getMeta()), "unique rolls");
                for (int k = 0; k < option.items.size(); k++) {
                    RewardItem actual = settled.getItems()
                        .get(k);
                    StageRewards.Stack expected = option.items.get(k);
                    check(
                        actual.getAmount() == expected.amount && actual.getItemId()
                            .equals(expected.item) && actual.getMeta() == expected.meta,
                        "weighted contents");
                }
            }
        }
        check(ticket == pool.total && !preview.hasItems(), "all tickets, stable preview");
    }

    private static void syncReceipts(SignInSyncPacket server) {
        io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
        try {
            server.toBytes(wire);
            SignInSyncPacket received = new SignInSyncPacket();
            received.fromBytes(wire);
            check(!wire.isReadable(), "complete claim packet");
            received.applyStatus();
        } finally {
            wire.release();
        }
    }

    private static void exactClaim(String key, SignInReward selected) {
        java.util.List<RewardItem> actual = SignInClientData.claimedItems(key);
        check(
            actual.size() == selected.getItems()
                .size(),
            "all items in the awarded bundle");
        for (int i = 0; i < actual.size(); i++) {
            check(
                actual.get(i)
                    .toJson()
                    .equals(
                        selected.getItems()
                            .get(i)
                            .toJson()),
                "awarded item, quantity and metadata");
        }
    }

    private static void sessionClaims(StageRewards.Tier stage, SignInReward day, SignInPool online) {
        String today = "2027-01-01";
        DailySignInData data = new DailySignInData();
        data.recordSignIn(today, "2026-12-31", 1);
        java.util.Random rng = new java.util.Random(344);
        SignInReward selected = StageSignIn.collect(day, rng);
        data.rememberClaim(today, day.getPool(), selected);
        SignInSyncPacket first = new SignInSyncPacket(data, today, SignInClientData.RESULT_SUCCESS, 8, 0, stage);
        data.addOnlineSeconds(today, 7200);
        data.claimOnlineTier(today, 7200);
        SignInReward second = online.pick(rng);
        data.rememberClaim(today, online, second);
        syncReceipts(first);
        exactClaim("weekday", selected);
        check(
            SignInClientData.claimedItems("online7200")
                .isEmpty(),
            "queued packet is an immutable snapshot");
        syncReceipts(new SignInSyncPacket(data, today, 0, 0, 0, stage));
        exactClaim("weekday", selected);
        exactClaim("online7200", second);
        SignInClientData.clearResult();
        exactClaim("weekday", selected);
        check(
            SignInClientData.claimedItems("online1800")
                .isEmpty(),
            "an unclaimed row has no receipt");
        DailySignInData loaded = new DailySignInData();
        loaded.readFromNBT(data.writeToNBT());
        check(
            loaded.claimedToday(today)
                .isEmpty() && loaded.hasSignedToday(today),
            "only entitlement state persists");
        syncReceipts(new SignInSyncPacket(new DailySignInData(), today, 0, 0, 0, stage));
        check(
            SignInClientData.claimedItems("weekday")
                .isEmpty(),
            "another player has no previous claims");
        syncReceipts(first);
        SignInClientData.resetSession();
        check(
            SignInClientData.claimedItems("weekday")
                .isEmpty(),
            "logout clears claims");
        syncReceipts(first);
        syncReceipts(new SignInSyncPacket(data, "2027-01-02", 0, 0, 0, stage));
        check(
            SignInClientData.claimedItems("weekday")
                .isEmpty()
                && SignInClientData.claimedItems("online7200")
                    .isEmpty(),
            "midnight clears both claim types");
        SignInClientData.resetSession();
    }

    private static void editorShowsActualRewards(StageRewards.Tier stage) {
        SignInReward weekday = new SignInReward("neko", 10, null);
        SignInReward weekend = new SignInReward("neko", 20, null);
        SignInReward override = new SignInReward("neko", 53, null);
        SignInRewardTier week = new SignInRewardTier(7, new SignInReward("neko", 50, null));
        SignInRewardTier total = new SignInRewardTier(30, new SignInReward("neko", 100, null));
        List<OnlineTimeRewardTier> online = OnlineTimeConfig.readTiers(new JsonObject());
        SignInClientData.update(new DailySignInData(), "2027-02-01", 0, 0, 0, true, stage.id);
        SignInClientData.updateConfig(
            false,
            0,
            weekday,
            weekend,
            Collections.singletonMap(2, override),
            Collections.singletonList(week),
            Collections.singletonList(total));
        SignInClientData.updateOnlineConfig(online);
        java.util.Map<String, java.util.List<SignInPool>> pools = new java.util.HashMap<>();
        for (String key : Arrays.asList(
            "weekday",
            "weekend",
            "streak7",
            "total30",
            "online1800",
            "online7200",
            "online18000",
            "online21600")) {
            pools.put(key, Collections.singletonList(new SignInPool(stage.id, key, stage.claim(key))));
        }
        check(SignInClientData.todayReward() == weekday, "base preview before admin pool sync");
        SignInClientData.updatePools(pools);
        check(SignInClientData.getEffectiveDayReward("2027-02-02") == override, "day override unaffected");
        SignInReward[] previews = { SignInClientData.getEffectiveDayReward("2027-02-01"),
            SignInClientData.getEffectiveDayReward("2027-02-06"), SignInClientData.getTriggeredTier(7)
                .getReward(),
            SignInClientData.getTriggeredCumulativeTier(30)
                .getReward() };
        check(SignInClientData.todayReward() == previews[0], "projected preview replaces base cache");
        SignInClientData.update(new DailySignInData(), "2027-02-02", 0, 0, 0, true, stage.id);
        check(SignInClientData.todayReward() == override, "next day recomputes override");
        SignInReward[] templates = { weekday, weekend, week.getReward(), total.getReward() };
        int[] expected = { 8, 16, 40, 80 };
        for (int i = 0; i < expected.length; i++) {
            check(
                previews[i].getCurrencyAmount() == expected[i] && previews[i].getPool()
                    .size() == (i < 2 ? 30 : 40),
                "admin preview matches player claim");
            check(SignInClientData.template(previews[i]) == templates[i], "base form receives unmodified template");
        }
        int[] payouts = { 4, 16, 40, 48 };
        for (int i = 0; i < payouts.length; i++) {
            OnlineTimeRewardTier display = SignInClientData.getOnlineRewardTiers()
                .get(i);
            check(
                display.getCurrencyAmount() == payouts[i] && display.getPool()
                    .size() == 30
                    && display.getPool()
                        .draws() == i + 1,
                "online preview");
            check(SignInClientData.template(display) == online.get(i), "raw online template");
        }
        SignInClientData.updateConfig(
            false,
            0,
            weekday,
            weekend,
            Collections.emptyMap(),
            Collections.emptyList(),
            Collections.emptyList());
        check(SignInClientData.todayReward() == weekday, "same day configuration reload clears cache");
    }

    private static void stageGrantsFollowOriginalTemplates() throws Exception {
        check(StageRewards.load(java.nio.file.Paths.get("nonexistent-reward-test.json")), "bundled reward catalog");
        try {
            StageRewards.Tier stage = StageRewards.byId("HV");
            check(stage != null, "HV stage present");
            SignInReward blank = new SignInReward("neko", 10, null);
            configure(blank);
            SignInRewardTier week = new SignInRewardTier(7, new SignInReward("neko", 50, null));
            SignInRewardTier fortnight = new SignInRewardTier(14, new SignInReward("neko", 150, null));
            SignInRewardTier month = new SignInRewardTier(30, new SignInReward("shimmeringNeko", 5, null));
            set(DailySignInConfig.class, "rewardTiers", Arrays.asList(week, fortnight, month));
            for (int offset = 0; offset <= 360; offset += 30) {
                check(DailySignInConfig.getTriggeredTier(offset + 7) == week, "week cycle");
                check(DailySignInConfig.getTriggeredTier(offset + 14) == fortnight, "fortnight cycle");
                check(DailySignInConfig.getTriggeredTier(offset + 30) == month, "month cycle");
                check(DailySignInConfig.getTriggeredTier(offset + 1) == null, "no extra milestone");
            }
            check(
                !StageSignIn.receiptPeriod("2027-01", 37, true)
                    .equals(StageSignIn.receiptPeriod("2027-01", 7, true)),
                "two week awards can fall in the same month");
            check(!StageSignIn.repeats(Arrays.asList(week, fortnight)), "custom schedule must stay exact");
            SignInReward day = StageSignIn.daily(stage, false, "2027-01-01");
            check(
                day.getPool()
                    .size() == 30 && !day.hasItems()
                    && !blank.hasItems()
                    && day.getCurrencyAmount() == 8,
                "stage addition is isolated");
            SignInReward custom = new SignInReward("neko", 10, Collections.singletonList(item(2)));
            set(DailySignInConfig.class, "weekendDefault", custom);
            check(StageSignIn.daily(stage, true, "2027-01-01") == custom, "custom daily reward preserved");
            OnlineTimeRewardTier online = new OnlineTimeRewardTier(7200, "neko", 20, "", 0, 0);
            check(
                StageSignIn.online(stage, online, "2027-01-01")
                    .getPool()
                    .size() == 30
                    && StageSignIn.online(stage, online, "2027-01-01")
                        .getCurrencyAmount() == 16
                    && !online.hasItemReward(),
                "online item");
            OnlineTimeRewardTier edited = new OnlineTimeRewardTier(7200, "neko", 21, "", 0, 0);
            check(StageSignIn.online(stage, edited, "2027-01-01") == edited, "edited online amount retained");
            OnlineTimeConfig.setTiers(OnlineTimeConfig.readTiers(new JsonObject()));
            SignInSyncPacket packet = new SignInSyncPacket(new DailySignInData(), "2027-01-01", 0, 0, 0, stage);
            OnlineTimeRewardTier last = packet.getCfgOnlineTiers()
                .get(3);
            check(
                last.getRequiredSeconds() == 21600 && last.getCurrencyAmount() == 48
                    && last.getPool()
                        .size() == 30
                    && last.getPool()
                        .draws() == 4,
                "six-hour stage payout");
            DailySignInData fourItems = new DailySignInData();
            SignInReward settled = last.getPool()
                .pick(new java.util.Random(27));
            check(
                settled.getItems()
                    .size() == 4,
                "all four rolls delivered");
            fourItems.rememberClaim("2027-01-01", last.getPool(), settled);
            syncReceipts(new SignInSyncPacket(fourItems, "2027-01-01", 0, 0, 0, stage));
            exactClaim("online21600", settled);
            check(
                packet.getCfgWeekday()
                    .getPool()
                    .revision()
                    == day.getPool()
                        .revision(),
                "daily preview agrees with server grant");
            check(
                packet.getCfgTiers()
                    .get(2)
                    .getReward()
                    .getPool()
                    .size() == 20,
                "streak preview");
            sessionClaims(
                stage,
                day,
                StageSignIn.online(stage, online, "2027-01-01")
                    .getPool());
            verifyPool(day);
            for (String age : StageRewards.stageIds()) {
                StageRewards.Tier current = StageRewards.byId(age);
                check(current.rewardPool.size() == 100, "one master per age");
                String date = "2027-01-01";
                StageRewards.Claim daily = current.claim("weekday", date);
                check(
                    daily.draws == 2 && daily.pool.size() == 30 && daily == current.claim("weekday", date),
                    "today stable");
                check(!daily.pool.equals(current.claim("weekday", "2027-01-02").pool), "new day");
                check(daily.pool.equals(current.claim("weekday", date).pool), "replay from date");
                for (String key : Arrays.asList("total30", "total100", "total365", "streak7", "streak14", "streak30")) {
                    var reward = current.claim(key, date);
                    check(reward.draws == 3 && reward.pool.size() == switch (key) {
                        case "total30", "streak7" -> 40;
                        case "total100", "streak14" -> 30;
                        default -> 20;
                    } && reward == current.claim(key, "2027-01-02"), "fixed milestone");
                }
                java.util.Map<List<StageRewards.Stack>, Integer> weights = new java.util.HashMap<>();
                for (StageRewards.Bundle row : current.rewardPool) weights.put(row.items, row.weight);
                for (String key : StageRewards.CLAIM_KEYS) {
                    var reward = current.claim(key, date);
                    boolean milestone = key.startsWith("streak") || key.startsWith("total");
                    check(!reward.uniform, "default rewards use item weights");
                    if (milestone) {
                        int low = Integer.MAX_VALUE;
                        int high = 0;
                        int sum = 0;
                        java.util.Set<Integer> first = new java.util.HashSet<>();
                        for (int i = 0; i < reward.pool.size(); i++) {
                            int weight = reward.pool.get(i).weight;
                            if (i < SignInCarousel.WIDTH) first.add(weight);
                            low = Math.min(low, weight);
                            high = Math.max(high, weight);
                            sum += weight;
                        }
                        check(first.size() > 1 && high <= low * 6, "varied and bounded milestone weights");
                        check(high * reward.pool.size() * 2 <= 3 * sum, "no item above 1.5 times the mean");
                    }
                    var seen = new java.util.HashSet<List<StageRewards.Stack>>();
                    for (StageRewards.Bundle row : reward.pool) {
                        check(weights.containsKey(row.items) && seen.add(row.items), "distinct master rows");
                        if (!milestone) check(row.weight == weights.get(row.items), "daily weights match master");
                    }
                    var rand = new java.util.Random(8431);
                    for (int run = 0; run < 32; run++) {
                        var results = reward.pick(rand);
                        check(
                            results.size() == reward.draws && new java.util.HashSet<>(results).size() == results.size(),
                            "draw count without replacement");
                    }
                }
            }
            verifyPool(
                packet.getCfgTiers()
                    .get(2)
                    .getReward());
            check(
                packet.getDataTag()
                    .getBoolean("gtitStreakCycle"),
                "show repeating calendar");
            DailySignInData data = new DailySignInData();
            data.recordSignIn("2027-01-24", "2027-01-23", 30);
            data.claimTierReward(7, "2027-01");
            SignInClientData.update(data, "2027-01-24", 0, 0, 0, true);
            check(
                SignInClientData.progressDays() == 30 && SignInClientData.hasClaimedTier(7),
                "first round reads original monthly receipts");
            SignInClientData.update(data, "2027-01-25", 0, 0, 0, true);
            check(
                SignInClientData.progressDays() == 0 && !SignInClientData.hasClaimedTier(7),
                "next morning starts another round");
            data.recordSignIn("2027-01-31", "2027-01-30", 37);
            data.claimTierReward(7, "2027-01#1");
            SignInClientData.update(data, "2027-02-01", 0, 0, 0, true);
            check(
                SignInClientData.progressDays() == 7 && SignInClientData.hasClaimedTier(7)
                    && SignInClientData.getNextTier(37) == fortnight
                    && SignInClientData.getTriggeredTier(37) == week,
                "second round progress survives month rollover");
            SignInClientData.updateConfig(
                true,
                1.5,
                day,
                custom,
                Collections.emptyMap(),
                Arrays.asList(week),
                Collections.emptyList());
            check(
                SignInClientData.calculateDayCurrency("2027-01-01", 4) == day.getCurrencyAmount() + 4,
                "increment starts at the pool payout");
            set(DailySignInConfig.class, "rewardTiers", Arrays.asList(week, week, fortnight, month));
            set(DailySignInConfig.class, "weekendDefault", new SignInReward("neko", 20, null));
            set(
                DailySignInConfig.class,
                "cumulativeTiers",
                Arrays.asList(
                    new SignInRewardTier(30, new SignInReward("neko", 100, null)),
                    new SignInRewardTier(100, new SignInReward("neko", 300, null)),
                    new SignInRewardTier(365, new SignInReward("neko", 1000, null))));
            SignInSyncPacket admin = new SignInSyncPacket(data, "2027-02-01", 0, 0, 0);
            admin.includeEditorPools(stage);
            java.util.Map<?, ?> editPools = (java.util.Map<?, ?>) ReflectTestHelper
                .field(SignInSyncPacket.class, "editPools")
                .get(admin);
            check(
                ((java.util.List<?>) editPools.get("streak7")).size() == StageRewards.stageIds()
                    .size(),
                "one editor pool per stage, even if a legacy threshold repeats");
            check(editPools.size() == 12, "all claim types visible to editors");
            syncReceipts(admin);
            editorShowsActualRewards(stage);
            set(DailySignInConfig.class, "rewardTiers", Arrays.asList(week, fortnight, month));
        } finally {
            SignInClientData.resetSession();
            StageRewards.clear();
        }
    }

    private static void offlineRewardsSurviveLogoutAndReload() throws Exception {
        UUID id = UUID.randomUUID();
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            actor.disconnect();
            check(
                MANAGER.signIn(id)
                    .getStatus() == DailySignInManager.SignInResult.Status.SUCCESS,
                "Offline entitlement is queued");
            check(pending(id) == 256, "Exact count queued");
            MANAGER.unloadSignInData(id);
            check(pending(id) == 256, "Count survives persisted reload");
            check(
                MANAGER.signIn(id)
                    .getStatus() == DailySignInManager.SignInResult.Status.ALREADY_SIGNED,
                "Repeated click does not regrant");
            actor.connect();
            deliver(id);
            check(pending(id) == 0 && inventoryCount(actor) == 256, "Login retry delivers exactly once");
            deliver(id);
            check(inventoryCount(actor) == 256, "Completed queue cannot replay");
        }
        MANAGER.unloadSignInData(id);
    }

    private static void canceledDropRetainsOnlyRemainingQuantity() throws Exception {
        UUID id = UUID.randomUUID();
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            fill(actor);
            ItemStack merge = new ItemStack(Items.iron_ingot, 63);
            merge.setTagCompound(NbtBase64Util.nbtFromBase64(item(1).getNbtBase64()));
            actor.player.inventory.mainInventory[0] = merge;
            MANAGER.signIn(id);
            check(
                actor.player.inventory.mainInventory[0].stackSize == 64 && pending(id) == 255,
                "Only inserted one item consumed");
            MANAGER.unloadSignInData(id);
            check(pending(id) == 255, "Rejected drop remainder survives logout/reload");
            actor.world.accept = true;
            deliver(id);
            check(pending(id) == 0 && actor.world.delivered == 255, "Retry grants only remainder");
            deliver(id);
            check(actor.world.delivered == 255, "No replay after completed retry");
        }
        MANAGER.unloadSignInData(id);
    }

    private static void hugeConfiguredRewardsUseBoundedAttempts() throws Exception {
        configure(new SignInReward("neko", 7, Collections.singletonList(item(Integer.MAX_VALUE))));
        UUID id = UUID.randomUUID();
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, true)) {
            fill(actor);
            MANAGER.signIn(id);
            check(actor.world.calls == 64 && actor.world.delivered == 4096, "One claim has 64 bounded legal drops");
            check(pending(id) == Integer.MAX_VALUE - 4096, "Huge remainder never narrows to a byte");
            MANAGER.unloadSignInData(id);
            check(pending(id) == Integer.MAX_VALUE - 4096, "Huge remainder reload is exact");
        }
        MANAGER.unloadSignInData(id);
        configure(new SignInReward("neko", 7, Collections.singletonList(item(256))));
    }

    private static void malformedRewardsDoNotConsumeClaims() throws Exception {
        for (RewardItem invalid : new RewardItem[] { new RewardItem("minecraft:missing_reward", 1, 0, ""),
            new RewardItem("minecraft:iron_ingot", 1, 0, "%%%") }) {
            configure(new SignInReward("neko", 7, Collections.singletonList(invalid)));
            UUID id = UUID.randomUUID();
            try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
                int before = NekoWalletManager.INSTANCE.getWallet(id)
                    .getCount("neko");
                check(
                    MANAGER.signIn(id)
                        .getStatus() == DailySignInManager.SignInResult.Status.ERROR,
                    "Bad configured reward rejected");
                check(
                    !MANAGER.getSignInData(id)
                        .hasSignedToday(DailySignInManager.getToday()),
                    "Claim remains unused");
                check(
                    pending(id) == 0 && NekoWalletManager.INSTANCE.getWallet(id)
                        .getCount("neko") == before,
                    "No partial currency/items issued");
            }
            MANAGER.unloadSignInData(id);
        }
        configure(new SignInReward("neko", 7, Collections.singletonList(item(256))));
    }

    private static void onlineRewardUsesSamePendingLedger() throws Exception {
        set(
            OnlineTimeConfig.class,
            "tiers",
            Collections.singletonList(
                new OnlineTimeRewardTier(60, "neko", 3, "minecraft:iron_ingot", 256, 0, item(1).getNbtBase64())));
        UUID id = UUID.randomUUID();
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            fill(actor);
            MANAGER.getSignInData(id)
                .addOnlineSeconds(DailySignInManager.getToday(), 60);
            check(
                MANAGER.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_SUCCESS && pending(id) == 256,
                "Rejected online reward retained");
            check(
                MANAGER.claimOnlineReward(id, 0) == DailySignInManager.CLAIM_ONLINE_ALREADY_CLAIMED
                    && pending(id) == 256,
                "Online claim cannot replay");
            MANAGER.unloadSignInData(id);
            check(pending(id) == 256, "Online entitlement persists");
            actor.world.accept = true;
            deliver(id);
            check(actor.world.delivered == 256 && pending(id) == 0, "Online retry consumes only pending items");
        }
        MANAGER.unloadSignInData(id);
    }

    private static void corruptExistingFileIsNeverReplaced() throws Exception {
        UUID id = UUID.randomUUID();
        Field dir = ReflectTestHelper.field(DailySignInManager.class, "saveDir");
        java.nio.file.Path path = ((java.io.File) dir.get(MANAGER)).toPath()
            .resolve(id + ".dat");
        byte[] bad = { 1, 2, 3, 4, 5 };
        Files.write(path, bad);
        boolean failed = false;
        try {
            MANAGER.getSignInData(id);
        } catch (IllegalStateException expected) {
            failed = true;
        }
        check(failed, "Unreadable existing state fails closed");
        MANAGER.saveAll();
        check(java.util.Arrays.equals(bad, Files.readAllBytes(path)), "Failed read cannot overwrite old bytes");
    }

    private static void requestActorMustBeCurrentSession() throws Exception {
        UUID id = UUID.randomUUID();
        try (RewardDeliveryTestPlayer old = new RewardDeliveryTestPlayer(id, false)) {
            check(PlayerLookup.isCurrentSession(old.player), "Live actor admitted");
            old.disconnect();
            check(!PlayerLookup.isCurrentSession(old.player), "Logged-out actor rejected");
            try (RewardDeliveryTestPlayer replacement = new RewardDeliveryTestPlayer(id, false)) {
                check(
                    PlayerLookup.isCurrentSession(replacement.player) && !PlayerLookup.isCurrentSession(old.player),
                    "Same UUID cannot revive stale actor");
            }
        }
    }

    private static void failedWorldSwitchNeverServesOldClaims() throws Exception {
        UUID id = UUID.randomUUID();
        java.nio.file.Path oldRoot = Files.createTempDirectory("gtit-signin-failed-old-");
        java.nio.file.Path next = Files.createTempDirectory("gtit-signin-unbound-new-");
        Field directory = ReflectTestHelper.field(DailySignInManager.class, "saveDir");
        directory.set(MANAGER, oldRoot.toFile());
        MANAGER.getSignInData(id)
            .recordSignIn(DailySignInManager.getToday(), DailySignInManager.getYesterday(), 1);
        java.nio.file.Path blocked = Files.createDirectory(oldRoot.resolve(id + ".dat"));
        Files.write(blocked.resolve("keep"), new byte[] { 1 });
        try (RewardDeliveryTestPlayer actor = new RewardDeliveryTestPlayer(id, false)) {
            actor.setWorldDirectory(next);
            boolean failed = false;
            try {
                MANAGER.init(actor.world);
            } catch (IllegalStateException expected) {
                failed = true;
            }
            check(failed, "Failed old-world save prevents binding to new world");
            failed = false;
            try {
                MANAGER.getSignInData(id);
            } catch (IllegalStateException expected) {
                failed = true;
            }
            check(failed, "Old-world claim cache cannot serve new-world player");
            check(
                !Files.exists(
                    next.resolve("gtit_signin")
                        .resolve(id + ".dat")),
                "New-world data never overwritten by old cache");
            check(Files.exists(blocked.resolve("keep")), "Failed old record preserved");
        }
    }

    private static int pending(UUID id) {
        net.minecraft.nbt.NBTTagList items = MANAGER.getSignInData(id)
            .writeToNBT()
            .getTagList("pendingRewardItems", 10);
        int amount = 0;
        for (int i = 0; i < items.tagCount(); i++) amount += items.getCompoundTagAt(i)
            .getInteger("gtitRewardCount");
        return amount;
    }

    private static void deliver(UUID id) throws Exception {
        DailySignInManager.class.getMethod("deliverPendingRewards", UUID.class)
            .invoke(MANAGER, id);
    }

    private static int inventoryCount(RewardDeliveryTestPlayer actor) {
        int amount = 0;
        for (ItemStack stack : actor.player.inventory.mainInventory)
            if (stack != null && stack.getItem() == Items.iron_ingot) amount += stack.stackSize;
        return amount;
    }

    private static void fill(RewardDeliveryTestPlayer actor) {
        for (int i = 0; i < actor.player.inventory.mainInventory.length; i++)
            actor.player.inventory.mainInventory[i] = new ItemStack(Blocks.cobblestone, 64);
    }

    private static void set(Class<?> type, String name, Object value) throws Exception {
        Field field = ReflectTestHelper.field(type, name);
        field.set(null, value);
    }

}

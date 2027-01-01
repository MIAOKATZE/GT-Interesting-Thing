// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.rewards;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.gui.vm.edit.EditOverlayController;
import com.miaokatze.gtit.gui.vm.edit.SignInEditor;
import com.miaokatze.gtit.lottery.LotteryConfig;
import com.miaokatze.gtit.mail.BlessingConfig;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.signin.DailySignInConfig;
import com.miaokatze.gtit.signin.OnlineTimeConfig;
import com.miaokatze.gtit.signin.RewardItem;
import com.miaokatze.gtit.signin.SignInReward;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;

/** File-writing mains require the build's explicit isolated scratch opt-in. */
public final class RewardConfigPersistenceTest {

    private static final Path DAILY = Paths.get("config/gtit/signin/daily_signin.json");
    private static final Path ONLINE = Paths.get("config/gtit/signin/online_time_config.json");
    private static final Path BLESSING = Paths.get("config/gtit/mail/blessing_config.json");

    private static void stageClaimsRoundTrip() throws Exception {
        Path file = Paths.get("config/gtit/stage-pool-check.json");
        Files.deleteIfExists(file);
        try {
            check(StageRewards.load(file), "load bundled stage rewards");
            StageRewards.Tier original = StageRewards.byId("ZPM");
            StageRewards.Claim claim = original.claim("online1800");
            check(claim.amount == 4 && claim.pool.size() == 30, "online fixed payout and choices");
            JsonObject payout = new JsonParser().parse("{\"currency\":\"neko\",\"amount\":7}")
                .getAsJsonObject();
            JsonArray options = new JsonParser()
                .parse(
                    "[{\"weight\":1,\"items\":[{\"item\":\"minecraft:torch\",\"amount\":9}]},"
                        + "{\"weight\":2,\"items\":[{\"item\":\"minecraft:bread\",\"amount\":6}]}]")
                .getAsJsonArray();
            StageRewards.Claim legacy = new StageRewards.Claim("online1800", payout, options);
            options = choices(claim, 1);
            StageRewards.saveClaim("ZPM", "online1800", payout, options, claim, 2);
            check(StageRewards.load(file), "reload edited pool");
            StageRewards.Claim edited = StageRewards.byId("ZPM")
                .claim("online1800");
            check(
                edited.amount == 7 && edited.pool.size() == 30
                    && edited.shared
                    && edited.draws == 2
                    && edited.pool.get(0).weight == claim.pool.get(0).weight + 1,
                "preserved candidate");
            check(
                StageRewards.byId("LV")
                    .claim("online1800").amount == 7
                    && StageRewards.byId("LV")
                        .claim("online1800").pool.size() == 30,
                "only payout shared");
            check(
                StageRewards.byId("ZPM")
                    .wheel("lottery/neko/bread")
                    .size() == 3,
                "wheel intact");
            for (int i = 0; i < 3; i++) {
                final int ticket = i;
                var selected = legacy.pick(new java.util.Random() {

                    @Override
                    public int nextInt(int bound) {
                        check(bound == 3, "total weight");
                        return ticket;
                    }
                });
                check(selected == legacy.pool.get(i == 0 ? 0 : 1).items, "exact ticket interval");
            }
            byte[] before = Files.readAllBytes(file);
            try {
                StageRewards.saveClaim("ZPM", "online1800", payout, new JsonArray());
                throw new AssertionError("invalid empty pool saved");
            } catch (IllegalArgumentException expected) {
                check(Arrays.equals(before, Files.readAllBytes(file)), "invalid pool preserved");
            }
            checkLegacyStageUpgrade(file, before, payout);
            edited = StageRewards.byId("ZPM")
                .claim("online1800");
            Files.write(file, new byte[] { 1 });
            try {
                StageRewards.saveClaim("ZPM", "online1800", payout, options);
                throw new AssertionError("external modification clobbered");
            } catch (java.io.IOException expected) {
                check(
                    Files.size(file) == 1 && StageRewards.byId("ZPM")
                        .claim("online1800") == edited,
                    "stale edits preserve disk and live rewards");
            }
        } finally {
            StageRewards.clear();
            Files.deleteIfExists(file);
        }
    }

    private static void localClaimsAreIsolated() throws Exception {
        Path file = Paths.get("config/gtit/local-claim-check.json");
        Files.deleteIfExists(file);
        try {
            check(StageRewards.load(file), "load default stage table");
            JsonObject payout = new JsonParser().parse("{\"currency\":\"neko\",\"amount\":1}")
                .getAsJsonObject();
            StageRewards.Tier initial = StageRewards.byId("HV");
            for (String key : new String[] { "weekday", "streak30", "total100", "online21600" }) {
                StageRewards.Claim before = StageRewards.byId("HV")
                    .claim(key);
                StageRewards.saveClaim("HV", key, payout, new JsonArray(), before, 0, true);
                check(StageRewards.load(file), "reload coin-only claim");
                StageRewards.Tier edited = StageRewards.byId("HV");
                StageRewards.Claim local = edited.claim(key);
                check(
                    local.local && !local.shared
                        && local.amount == 1
                        && local.currency.equals("neko")
                        && local.pool.isEmpty()
                        && local.draws == 0
                        && local.pick(null)
                            .isEmpty(),
                    "one coin and no draws: " + key);
                check(edited.claim(key, "2035-01-01") == local, "clear survives daily resample");
                check(
                    choices(edited.claim("weekend"), 0).equals(choices(initial.claim("weekend"), 0)),
                    "other days still sample the original catalog");
                StageRewards.Claim other = StageRewards.byId("MV")
                    .claim(key);
                check(
                    !other.local && other.currency.equals(before.currency)
                        && other.amount == before.amount
                        && other.draws == before.draws,
                    "unchanged payout in another stage");
                byte[] bytes = Files.readAllBytes(file);
                rejects(() -> StageRewards.saveClaim("HV", key, payout, new JsonArray(), before, 0, true));
                rejects(() -> StageRewards.saveClaim("HV", key, payout, new JsonArray(), local, 1, true));
                preserved(file, bytes);

                JsonArray single = new JsonArray();
                single.add(choices(before, 0).get(0));
                StageRewards.saveClaim("HV", key, payout, single, local, 1, true);
                check(StageRewards.load(file), "reload rebuilt claim");
                StageRewards.Claim refilled = StageRewards.byId("HV")
                    .claim(key);
                check(
                    refilled.local && refilled.pick(new java.util.Random(0))
                        .size() == 1,
                    "first replacement can be saved without a second filler");
            }
        } finally {
            StageRewards.clear();
            Files.deleteIfExists(file);
        }
    }

    private static JsonArray choices(StageRewards.Claim claim, int increment) {
        JsonArray options = new JsonArray();
        for (var entry : claim.pool) {
            var item = entry.items.get(0);
            JsonObject stack = new JsonObject();
            stack.addProperty("item", item.item);
            stack.addProperty("meta", item.meta);
            stack.addProperty("amount", item.amount);
            JsonArray items = new JsonArray();
            items.add(stack);
            JsonObject option = new JsonObject();
            option.add("items", items);
            option.addProperty("weight", entry.weight + increment);
            options.add(option);
        }
        return options;
    }

    private static void checkLegacyStageUpgrade(Path file, byte[] bytes, JsonObject payout) throws Exception {
        JsonObject root = new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8))
            .getAsJsonObject();
        String key = "online21600";
        root.getAsJsonObject("claimCoins")
            .remove(key);
        for (var entry : root.getAsJsonArray("tiers")) {
            JsonObject tier = entry.getAsJsonObject();
            tier.getAsJsonObject("claimPools")
                .remove(key);
            tier.getAsJsonObject("items")
                .remove(key);
        }
        // Stone and Steam shipped with identical selectors in 2.2.23.
        String[] keys = { "streak7", "streak14", "streak30", "total30", "total100", "total365" };
        String[] indices = { "[60,61,62,63,64,65,66,67,68,69,70,71,72,73,94,96,93,81,88,97]",
            "[60,61,62,63,64,65,66,67,68,69,70,71,77,82,86,92,89,95,98,84]",
            "[60,61,62,63,64,65,66,67,75,79,99,80,90,87,83,77,82,86,92,89]",
            "[80,90,87,83,77,82,86,92,89,95,98,84,94,96,93,81,88,97,85,91]",
            "[75,79,99,80,90,87,83,77,82,86,92,89,95,98,84,94,96,93,81,88]",
            "[74,78,76,75,79,99,80,90,87,83,77,82,86,92,89,95,98,84,94,96]" };
        JsonObject stone = root.getAsJsonArray("tiers")
            .get(0)
            .getAsJsonObject();
        JsonObject steam = root.getAsJsonArray("tiers")
            .get(1)
            .getAsJsonObject();
        for (JsonObject tier : Arrays.asList(stone, steam)) {
            JsonObject rules = tier.getAsJsonObject("claimPools");
            for (int i = 0; i < keys.length; i++) {
                JsonObject rule = rules.getAsJsonObject(keys[i]);
                rule.remove("uniform");
                rule.remove("weights");
                rule.add("indices", new JsonParser().parse(indices[i]));
            }
        }
        stone.getAsJsonArray("rewardPool")
            .get(0)
            .getAsJsonObject()
            .addProperty("weight", 999);
        JsonObject custom = steam.getAsJsonObject("claimPools")
            .getAsJsonObject("total365");
        custom.addProperty("draws", 2);
        Files.write(
            file,
            root.toString()
                .getBytes(StandardCharsets.UTF_8));
        check(StageRewards.load(file), "legacy selectors");
        StageRewards.Tier updated = StageRewards.byId("石器");
        check(
            updated.rewardPool.get(0).weight == 999 && !updated.claim("streak7").uniform
                && updated.claim("streak7").pool.stream()
                    .noneMatch(updated.rewardPool::contains)
                && updated.claim("streak7").pool.size() == 40
                && updated.claim("total100").pool.size() == 30,
            "stock selectors upgraded without touching weights");
        check(
            StageRewards.byId("蒸汽")
                .claim("streak7").pool.size() == 20 && StageRewards.byId("蒸汽")
                    .claim("total365").draws == 2,
            "custom selectors untouched");
        custom.addProperty("draws", 3);
        JsonArray library = steam.getAsJsonArray("rewardPool");
        JsonObject left = library.get(60)
            .getAsJsonObject();
        JsonObject right = library.get(61)
            .getAsJsonObject();
        JsonArray firstItems = left.getAsJsonArray("items");
        left.add("items", right.get("items"));
        right.add("items", firstItems);
        byte[] legacy = root.toString()
            .getBytes(StandardCharsets.UTF_8);
        Files.write(file, legacy);
        check(
            StageRewards.load(file) && Arrays.equals(legacy, Files.readAllBytes(file)),
            "legacy upgrade is read-only");
        check(
            StageRewards.byId("蒸汽")
                .claim("streak7").pool.size() == 20,
            "custom item order untouched");
        StageRewards.Claim six = StageRewards.byId("ZPM")
            .claim(key);
        check(six.amount == 48 && six.draws == 4 && six.pool.size() == 30, "legacy six-hour default");
        StageRewards.saveClaim("ZPM", key, payout, choices(six, 1), six, 4);
        check(StageRewards.load(file), "save and reload migrated six-hour pool");
        StageRewards.Tier tier = StageRewards.byId("ZPM");
        StageRewards.Claim saved = tier.claim(key);
        check(
            saved.amount == 7 && saved.draws == 4 && saved.pool.get(0).weight == six.pool.get(0).weight + 1,
            "saved six-hour override");
        check(
            tier.claim("online1800").amount == 7 && tier.claim("online1800").draws == 2,
            "legacy upgrade retained custom edits");
        root.getAsJsonObject("claimCoins")
            .remove("streak14");
        Files.write(
            file,
            root.toString()
                .getBytes(StandardCharsets.UTF_8));
        check(
            !StageRewards.load(file) && StageRewards.byId("ZPM") == tier,
            "partial catalogs cannot masquerade as legacy");
    }

    private static void checkWeightedBoundaries(StageRewards.Claim claim) {
        int total = claim.pool.stream()
            .mapToInt(b -> b.weight)
            .sum();
        int start = 0;
        for (int i = 0; i < claim.pool.size(); i++) {
            StageRewards.Bundle choice = claim.pool.get(i);
            int secondWeight = claim.pool.get(i == 0 ? 1 : 0).weight;
            for (int ticket : new int[] { start, start + choice.weight - 1 }) {
                var picked = claim.pick(new java.util.Random() {

                    private int step;

                    @Override
                    public int nextInt(int bound) {
                        int expected = switch (step) {
                            case 0 -> total;
                            case 1 -> total - choice.weight;
                            default -> total - choice.weight - secondWeight;
                        };
                        check(bound == expected, "remaining weight after each draw");
                        return step++ == 0 ? ticket : 0;
                    }
                });
                check(picked.get(0) == choice.items.get(0), "both ends of each ticket interval");
                check(
                    picked.size() == 3 && picked.stream()
                        .distinct()
                        .count() == 3,
                    "three distinct choices");
            }
            start += choice.weight;
        }
    }

    private static void milestoneWeights() throws Exception {
        Path path = Paths.get("config/gtit/milestone-weights.json");
        Files.deleteIfExists(path);
        try {
            check(StageRewards.load(path), "weighted defaults");
            for (String id : StageRewards.stageIds()) {
                StageRewards.Tier tier = StageRewards.byId(id);
                for (String key : StageRewards.CLAIM_KEYS) {
                    StageRewards.Claim claim = tier.claim(key);
                    check(!claim.uniform, "no equal-ticket defaults");
                    if (key.startsWith("streak") || key.startsWith("total")) {
                        check(
                            claim.pool.stream()
                                .noneMatch(tier.rewardPool::contains),
                            "separate milestone weights");
                        check(
                            claim.pool.stream()
                                .mapToInt(b -> b.weight)
                                .distinct()
                                .count() > 1,
                            "varied default weights");
                        checkWeightedBoundaries(claim);
                    } else check(
                        claim.pool.stream()
                            .allMatch(tier.rewardPool::contains),
                        "daily and online retain catalog weights");
                }
            }
            StageRewards.Tier hv = StageRewards.byId("HV");
            String key = "streak7";
            StageRewards.Claim claim = hv.claim(key);
            JsonObject payout = new JsonParser().parse("{\"currency\":\"neko\",\"amount\":41}")
                .getAsJsonObject();
            JsonArray edit = choices(claim, 0);
            JsonObject first = edit.get(0)
                .getAsJsonObject();
            first.addProperty("weight", 0);
            try {
                StageRewards.saveClaim("HV", key, payout, edit, claim, 3);
                throw new AssertionError("invalid weight accepted");
            } catch (IllegalArgumentException expected) {
                check(!Files.exists(path) && StageRewards.byId("HV") == hv, "invalid edit not published");
            }
            first.addProperty("weight", 10000);
            first.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .addProperty("amount", 5);
            edit.get(32)
                .getAsJsonObject()
                .addProperty("weight", 9999);
            StageRewards.saveClaim("HV", key, payout, edit, claim, 3);
            check(StageRewards.load(path), "reload milestone edit");
            StageRewards.Tier saved = StageRewards.byId("HV");
            StageRewards.Claim reloaded = saved.claim(key);
            check(
                !reloaded.uniform && reloaded.amount == 41 && reloaded.pool.get(0).items.get(0).amount == 5,
                "item edits survive");
            for (int i = 0; i < reloaded.pool.size(); i++) check(
                reloaded.pool.get(i).weight == edit.get(i)
                    .getAsJsonObject()
                    .get("weight")
                    .getAsInt(),
                "weights retain selector order");
            checkWeightedBoundaries(reloaded);
            for (int i = 0; i < hv.rewardPool.size(); i++)
                check(hv.rewardPool.get(i).weight == saved.rewardPool.get(i).weight, "shared weights untouched");
            for (int i = 0; i < hv.claim("streak14").pool.size(); i++) check(
                hv.claim("streak14").pool.get(i).weight == saved.claim("streak14").pool.get(i).weight,
                "adjacent milestone unaffected");

            JsonObject data = new JsonParser().parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8))
                .getAsJsonObject();
            JsonObject rules = data.getAsJsonArray("tiers")
                .get(4)
                .getAsJsonObject()
                .getAsJsonObject("claimPools");
            JsonObject custom = rules.getAsJsonObject(key);
            custom.addProperty("uniform", false);
            check(!reloadRules(path, data), "uniform and weights conflict even for false");
            custom.remove("uniform");
            rules.getAsJsonObject("weekday")
                .add("weights", custom.get("weights"));
            check(!reloadRules(path, data), "rotating samples cannot own weights");
            rules.getAsJsonObject("weekday")
                .remove("weights");
            custom.add("weights", new JsonArray());
            check(!reloadRules(path, data) && StageRewards.byId("HV") == saved, "length mismatch keeps prior catalog");
            custom.remove("weights");
            custom.addProperty("uniform", true);
            check(reloadRules(path, data), "custom equal-ticket rules preserved");
            StageRewards.Claim equal = StageRewards.byId("HV")
                .claim(key);
            check(
                equal.uniform && equal.pool.stream()
                    .allMatch(b -> b.weight == 1),
                "one ticket per uniform choice");
            checkWeightedBoundaries(equal);
            try {
                StageRewards.saveClaim("HV", key, payout, choices(equal, 1), equal, 3);
                throw new AssertionError("edited uniform weight");
            } catch (IllegalArgumentException expected) {
                check(
                    StageRewards.byId("HV")
                        .claim(key) == equal,
                    "invalid uniform edit not published");
            }
            custom.remove("uniform");
            check(reloadRules(path, data), "legacy weighted selectors");
            StageRewards.Tier inherited = StageRewards.byId("HV");
            check(
                inherited.claim(key).pool.stream()
                    .allMatch(inherited.rewardPool::contains),
                "default to catalog weights");
        } finally {
            StageRewards.clear();
            Files.deleteIfExists(path);
        }
    }

    private static boolean reloadRules(Path path, JsonObject data) throws Exception {
        Files.write(
            path,
            data.toString()
                .getBytes(StandardCharsets.UTF_8));
        return StageRewards.load(path);
    }

    /** The first and last eight options used to alias in an int bit mask. */
    private static void fortyIndependentTickets() {
        JsonObject payout = new JsonParser().parse("{\"currency\":\"neko\",\"amount\":48}")
            .getAsJsonObject();
        JsonArray options = new JsonArray();
        for (int i = 0; i < 40; i++) {
            options.add(
                new JsonParser().parse(
                    "{\"weight\":1,\"items\":[{\"item\":\"minecraft:stone\",\"amount\":1,\"meta\":" + i + "}]}"));
        }
        StageRewards.Claim claim = new StageRewards.Claim("online21600", payout, options, 4);
        for (int i = 0; i < 8; i++) {
            final int slot = i;
            var picked = claim.pick(new java.util.Random() {

                private int step;

                @Override
                public int nextInt(int bound) {
                    check(bound == 40 - step, "one ticket removed per draw");
                    return switch (step++) {
                        case 0 -> slot;
                        case 1 -> 31 + slot;
                        default -> bound - 1;
                    };
                }
            });
            check(
                picked.size() == 4 && picked.get(0).meta == i && picked.get(1).meta == 32 + i,
                "slots separated by 32 both pay");
            check(
                picked.get(2).meta == (i == 7 ? 38 : 39) && picked.get(3).meta == (i >= 6 ? 37 : 38),
                "final two draws use remaining tickets");
        }
    }

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("gtit.rewards.testScratch")) throw new IllegalStateException(
            "Run only in an isolated scratch working directory with -Dgtit.rewards.testScratch=true");
        if (!MinecraftTestBootstrap.enter(RewardConfigPersistenceTest.class, args)) return;
        int failed = 0;
        for (String name : new String[] { "stageClaimsRoundTrip", "localClaimsAreIsolated", "fortyIndependentTickets",
            "milestoneWeights", "missingFilesCreateDefaults", "monthlyClearOnlyWritesItsTarget",
            "retiredRootFilesAreNotImported", "oldSignInSchemaStopsWithoutRewrite",
            "dailyMalformedFileIsPreservedAndDisabled", "onlineMalformedFileIsPreservedAndDisabled",
            "blessingMalformedFileIsPreservedAndDisabled", "dailyNullRootIsNotDefaults", "onlineNullRootIsNotDefaults",
            "blessingNullRootIsNotDefaults", "explicitEmptyTiersRemainDisabled", "dailyFailedReplacementIsVisible",
            "onlineFailedReplacementIsVisible", "blessingFailedReplacementIsVisible",
            "blessingMissingConfiguredItemCannotConsumeReward", "dailyMalformedNestedItemsCannotBecomeEmptyReward",
            "rewardAmountsCannotWrapOrTruncate", "editorRejectsPresentMalformedReward" }) {
            try {
                RewardConfigPersistenceTest.class.getDeclaredMethod(name)
                    .invoke(null);
                System.out.println("PASS " + name);
            } catch (ReflectiveOperationException failure) {
                failed++;
                System.err.println("FAIL " + name + ": " + failure.getCause());
            }
        }
        if (failed > 0) throw new AssertionError(failed + " reward configuration regressions failed");
    }

    private static void missingFilesCreateDefaults() throws Exception {
        Files.deleteIfExists(DAILY);
        Files.deleteIfExists(ONLINE);
        Files.deleteIfExists(BLESSING);
        DailySignInConfig.loadConfig();
        OnlineTimeConfig.loadConfig();
        BlessingConfig.loadConfig();
        check(
            Files.exists(DAILY) && Files.exists(ONLINE) && Files.exists(BLESSING),
            "First use creates all three defaults");
        check(
            !DailySignInConfig.getRewardTiers()
                .isEmpty()
                && !OnlineTimeConfig.getTiers()
                    .isEmpty()
                && !BlessingConfig.getFestivals()
                    .isEmpty(),
            "Missing source has intended default rewards");
    }

    private static void monthlyClearOnlyWritesItsTarget() throws Exception {
        DailySignInConfig.loadConfig();
        EditOverlayController overlay = new EditOverlayController();
        SignInEditor editor = new SignInEditor(overlay, overlay::close);
        var switchDay = ReflectTestHelper.method(SignInEditor.class, "switchSignInMonthlySubMode", boolean.class);
        var clear = ReflectTestHelper.method(SignInEditor.class, "clearReward", boolean.class);
        var changes = ReflectTestHelper.method(SignInEditor.class, "monthlyChanges");
        var apply = ReflectTestHelper.method(
            Class.forName("com.miaokatze.gtit.trade.v2.SignInEditActions"),
            "applyMonthlyChanges",
            JsonObject.class);
        SignInReward hidden = new SignInReward(
            "neko",
            1,
            Collections.singletonList(new RewardItem("missing_mod:missing", 1, 0, "")));
        SignInReward full = new SignInReward(
            "neko",
            25,
            Collections.nCopies(5, new RewardItem("minecraft:apple", 1, 0, "")));
        for (boolean weekend : new boolean[] { false, true }) {
            DailySignInConfig.setMonthlyGlobal(false, 1, weekend ? full : hidden, weekend ? hidden : full);
            editor.beginGlobal();
            switchDay.invoke(editor, !weekend);
            switchDay.invoke(editor, weekend);
            check(
                ((JsonObject) changes.invoke(editor)).entrySet()
                    .isEmpty(),
                "switching days is not an edit");
            clear.invoke(editor, false);
            JsonObject patch = (JsonObject) changes.invoke(editor);
            check(
                patch.entrySet()
                    .size() == 1 && patch.has(weekend ? "weekend" : "weekday"),
                "explicit clear must remove an unresolved item without sending the other side");
            SignInReward other = weekend ? new SignInReward("neko", 99, full.getItems()) : full;
            DailySignInConfig.setMonthlyGlobal(true, 2.5, weekend ? other : null, null);
            apply.invoke(null, patch);
            DailySignInConfig.saveConfig();
            DailySignInConfig.loadConfig();
            SignInReward weekdayReward = DailySignInConfig.getWeekdayDefault();
            SignInReward weekendReward = DailySignInConfig.getWeekendDefault();
            SignInReward cleared = weekend ? weekendReward : weekdayReward;
            check(
                "neko".equals(cleared.getCurrencyId()) && cleared.getCurrencyAmount() == 1 && !cleared.hasItems(),
                "the selected day pays only one base coin");
            check(
                (weekend ? weekdayReward : weekendReward).toJson()
                    .equals(other.toJson()),
                "the fifth item and concurrent changes survive");
            check(
                DailySignInConfig.isIncrementEnabled() && DailySignInConfig.getConsecutiveIncrement() == 2.5,
                "untouched increment fields retain current server values");
        }
    }

    private static void retiredRootFilesAreNotImported() throws Exception {
        Path lottery = Paths.get("config/gtit/lottery/lottery.json");
        for (Path current : Arrays.asList(DAILY, ONLINE, BLESSING, lottery)) {
            Path root = Paths.get("config/gtit")
                .resolve(current.getFileName());
            Path backup = root.resolveSibling(root.getFileName() + ".bak");
            check(!Files.exists(backup), "Isolated root backup must start absent");
            byte[] bytes = "{not valid JSON".getBytes(StandardCharsets.UTF_8);
            Files.write(root, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
            try {
                Files.deleteIfExists(current);
                if (current.equals(lottery)) {
                    check(
                        !LotteryConfig.load()
                            .isLoadFailed(),
                        "Retired lottery must not disable active defaults");
                } else {
                    missingFilesCreateDefaults();
                }
                check(Files.isRegularFile(current) && !Files.exists(backup), "Only the active path is created");
                preserved(root, bytes);
            } finally {
                Files.deleteIfExists(root);
            }
        }
    }

    private static void oldSignInSchemaStopsWithoutRewrite() throws Exception {
        Path backup = DAILY.resolveSibling(DAILY.getFileName() + ".v1.bak");
        check(!Files.exists(backup), "Isolated schema backup must start absent");
        for (String old : new String[] { "{\"base_reward\":981}", "{\"version\":1,\"base_reward\":981}" }) {
            byte[] bytes = corrupt(DAILY, old);
            preservingRejectedLoad(DAILY, bytes, DailySignInConfig::loadConfig);
            rejects(DailySignInConfig::getWeekdayDefault);
            rejects(DailySignInConfig::saveConfig);
            preserved(DAILY, bytes);
            check(!Files.exists(backup), "No implicit conversion or backup");
        }
    }

    private static byte[] corrupt(Path path, String text) throws Exception {
        Files.createDirectories(path.getParent());
        Files.write(path, text.getBytes(StandardCharsets.UTF_8));
        return Files.readAllBytes(path);
    }

    private static void preserved(Path path, byte[] bytes) throws Exception {
        check(Arrays.equals(bytes, Files.readAllBytes(path)), "Existing invalid bytes must remain untouched");
    }

    private static void dailyMalformedFileIsPreservedAndDisabled() throws Exception {
        byte[] before = corrupt(DAILY, "{ broken: [");
        preservingRejectedLoad(DAILY, before, DailySignInConfig::loadConfig);
        rejects(() -> DailySignInConfig.getEffectiveDayReward("2026-10-29"));
        rejects(() -> DailySignInConfig.setMonthlyGlobal(false, 0, SignInReward.EMPTY, SignInReward.EMPTY));
        rejects(DailySignInConfig::saveConfig);
        preserved(DAILY, before);
        corrupt(
            DAILY,
            "{\"version\":2,\"weekday_default\":{\"currency\":\"neko\",\"amount\":73},\"tiers\":[],\"cumulative_tiers\":[]}");
        DailySignInConfig.loadConfig();
        check(
            DailySignInConfig.getWeekdayDefault()
                .getCurrencyAmount() == 73,
            "Explicit repaired reload restores authority");
    }

    private static void onlineMalformedFileIsPreservedAndDisabled() throws Exception {
        byte[] before = corrupt(ONLINE, "{ broken: [");
        preservingRejectedLoad(ONLINE, before, OnlineTimeConfig::loadConfig);
        rejects(OnlineTimeConfig::getTiers);
        rejects(() -> OnlineTimeConfig.setTiers(Collections.emptyList()));
        rejects(OnlineTimeConfig::saveConfig);
        preserved(ONLINE, before);
        corrupt(ONLINE, "{\"tiers\":[]}");
        OnlineTimeConfig.loadConfig();
    }

    private static void blessingMalformedFileIsPreservedAndDisabled() throws Exception {
        byte[] before = corrupt(BLESSING, "{ broken: [");
        preservingRejectedLoad(BLESSING, before, BlessingConfig::loadConfig);
        rejects(BlessingConfig::getFestivals);
        rejects(() -> BlessingConfig.setSender("overwrite"));
        rejects(BlessingConfig::saveConfig);
        preserved(BLESSING, before);
        corrupt(BLESSING, "{\"sender\":\"repaired\",\"festivals\":[]}");
        BlessingConfig.loadConfig();
        check("repaired".equals(BlessingConfig.getSender()), "Explicit repaired reload restores blessing authority");
    }

    private static void dailyNullRootIsNotDefaults() throws Exception {
        byte[] bytes = corrupt(DAILY, "null");
        preservingRejectedLoad(DAILY, bytes, DailySignInConfig::loadConfig);
    }

    private static void onlineNullRootIsNotDefaults() throws Exception {
        byte[] bytes = corrupt(ONLINE, "null");
        preservingRejectedLoad(ONLINE, bytes, OnlineTimeConfig::loadConfig);
    }

    private static void blessingNullRootIsNotDefaults() throws Exception {
        byte[] bytes = corrupt(BLESSING, "null");
        preservingRejectedLoad(BLESSING, bytes, BlessingConfig::loadConfig);
    }

    private static void explicitEmptyTiersRemainDisabled() throws Exception {
        corrupt(DAILY, "{\"version\":2,\"tiers\":[],\"cumulative_tiers\":[]}");
        DailySignInConfig.loadConfig();
        DailySignInConfig.saveConfig();
        DailySignInConfig.loadConfig();
        corrupt(ONLINE, "{\"tiers\":[]}");
        OnlineTimeConfig.loadConfig();
        OnlineTimeConfig.saveConfig();
        OnlineTimeConfig.loadConfig();
        check(
            DailySignInConfig.getRewardTiers()
                .isEmpty()
                && DailySignInConfig.getCumulativeTiers()
                    .isEmpty()
                && OnlineTimeConfig.getTiers()
                    .isEmpty(),
            "Explicit empty arrays must not silently reactivate defaults");
    }

    private static void replacementFailure(Path path, Action load, Action save, Action query) throws Exception {
        corrupt(
            path,
            path.equals(DAILY) ? "{\"version\":2,\"tiers\":[]}"
                : path.equals(ONLINE) ? "{\"tiers\":[]}" : "{\"festivals\":[]}");
        load.run();
        byte[] before = Files.readAllBytes(path);
        Files.delete(path);
        Files.createDirectory(path);
        Files.write(path.resolve("keep"), before);
        try {
            rejects(save);
            rejects(query);
            check(
                Arrays.equals(before, Files.readAllBytes(path.resolve("keep"))),
                "Failed replacement preserves existing target");
        } finally {
            Files.delete(path.resolve("keep"));
            Files.delete(path);
            Files.write(path, before);
            load.run();
        }
    }

    private static void dailyFailedReplacementIsVisible() throws Exception {
        replacementFailure(
            DAILY,
            DailySignInConfig::loadConfig,
            DailySignInConfig::saveConfig,
            DailySignInConfig::getWeekdayDefault);
    }

    private static void onlineFailedReplacementIsVisible() throws Exception {
        replacementFailure(
            ONLINE,
            OnlineTimeConfig::loadConfig,
            OnlineTimeConfig::saveConfig,
            OnlineTimeConfig::getTiers);
    }

    private static void blessingFailedReplacementIsVisible() throws Exception {
        replacementFailure(
            BLESSING,
            BlessingConfig::loadConfig,
            BlessingConfig::saveConfig,
            BlessingConfig::getFestivals);
    }

    private static void blessingMissingConfiguredItemCannotConsumeReward() {
        BlessingConfig.BirthdayBlessing birthday = new BlessingConfig.BirthdayBlessing();
        birthday.items.add(new BlessingConfig.BlessingItem("missing_mod:owed", 0, 3));
        rejects(birthday::buildAttachments);
    }

    private static void dailyMalformedNestedItemsCannotBecomeEmptyReward() throws Exception {
        byte[] bytes = corrupt(DAILY, "{\"version\":2,\"weekday_default\":{\"items\":\"owed-items\"},\"tiers\":[]}");
        preservingRejectedLoad(DAILY, bytes, DailySignInConfig::loadConfig);
        rejects(DailySignInConfig::getWeekdayDefault);
        com.google.gson.JsonObject reward = new com.google.gson.JsonParser().parse("{\"items\":[\"owed-item\"]}")
            .getAsJsonObject();
        rejects(() -> SignInReward.fromJson(reward));
    }

    private static void rewardAmountsCannotWrapOrTruncate() {
        for (String amount : new String[] { "2147483648", "4294967297", "1.5", "-1" }) {
            com.google.gson.JsonObject reward = new com.google.gson.JsonParser()
                .parse("{\"currency\":\"neko\",\"amount\":" + amount + "}")
                .getAsJsonObject();
            rejects(() -> SignInReward.fromJson(reward));
            com.google.gson.JsonObject item = new com.google.gson.JsonParser()
                .parse("{\"item\":\"minecraft:diamond\",\"amount\":" + amount + "}")
                .getAsJsonObject();
            rejects(() -> com.miaokatze.gtit.signin.RewardItem.fromJson(item));
        }
    }

    private static void editorRejectsPresentMalformedReward() throws Exception {
        Class<?> editor = Class.forName("com.miaokatze.gtit.trade.v2.SignInEditActions");
        java.lang.reflect.Method parse = ReflectTestHelper
            .method(editor, "parseReward", com.google.gson.JsonObject.class, String.class);
        com.google.gson.JsonObject malformed = new com.google.gson.JsonParser().parse("{\"reward\":\"owed-items\"}")
            .getAsJsonObject();
        rejects(() -> parse.invoke(null, malformed, "reward"));
        check(
            parse.invoke(null, new com.google.gson.JsonObject(), "reward") == null,
            "Absent optional editor reward remains no-change");
        com.google.gson.JsonObject empty = new com.google.gson.JsonParser().parse("{\"reward\":{\"items\":[]}}")
            .getAsJsonObject();
        check(
            !((SignInReward) parse.invoke(null, empty, "reward")).hasItems(),
            "Explicit empty editor reward remains intentional");
    }

    private static void preservingRejectedLoad(Path path, byte[] before, Action load) throws Exception {
        boolean rejected = false;
        try {
            load.run();
        } catch (Exception expected) {
            rejected = true;
        }
        preserved(path, before);
        check(rejected, "Invalid existing configuration must report its unavailable state");
    }

    private interface Action {

        void run() throws Exception;
    }

    private static void rejects(Action action) {
        try {
            action.run();
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError("Expected explicit unavailable/error result");
    }

}

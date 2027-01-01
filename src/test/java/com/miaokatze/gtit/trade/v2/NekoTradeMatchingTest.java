// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;

import com.google.gson.Gson;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.NekoTradeEntry.ItemEntry;

public final class NekoTradeMatchingTest {

    private static final java.util.UUID TEST_PLAYER = java.util.UUID.randomUUID();

    private static NekoBigItemStack iron(int count) {
        return new NekoBigItemStack(new ItemStack(Items.iron_ingot, count));
    }

    private static NekoBigItemStack gold(int count) {
        return new NekoBigItemStack(new ItemStack(Items.gold_ingot, count));
    }

    private static class Input implements NekoTradeExecutor.InputSlotAccessor {

        ItemStack[] slots;
        List<ItemStack> me = new ArrayList<>();
        int meReads;

        Input(ItemStack... slots) {
            this.slots = slots;
        }

        public ItemStack[] getCopyOfInputs() {
            ItemStack[] result = new ItemStack[slots.length];
            for (int i = 0; i < result.length; i++) result[i] = slots[i] == null ? null : slots[i].copy();
            return result;
        }

        public void setInputs(ItemStack[] inputs) {
            slots = inputs;
        }

        public List<ItemStack> getMEItems() {
            meReads++;
            return me;
        }
    }

    private static final class Output implements NekoTradeExecutor.OutputSlotAccessor {

        List<ItemStack> items = new ArrayList<>();
        int checks;
        int failAfter = Integer.MAX_VALUE;

        public boolean hasSpaceFor(ItemStack stack) {
            return ++checks <= failAfter;
        }

        public int getAvailableSlotCount() {
            return 16;
        }

        public void insertItem(ItemStack stack) {
            items.add(stack.copy());
        }

        public void rollback(int count) {
            while (count-- > 0) items.remove(items.size() - 1);
        }
    }

    // An AE monitor may notify listeners synchronously before extractItems returns its receipt.
    private static void mixedPaymentCallbacks() {
        com.miaokatze.gtit.currency.NekoCurrencyRegistrar.nekoCoinItem = Items.emerald;
        var wallet = com.miaokatze.gtit.trade.NekoWalletManager.INSTANCE.getWallet(TEST_PLAYER);
        NekoTrade trade = new NekoTrade();
        trade.getFromItems()
            .add(new NekoBigItemStack(new ItemStack(Items.emerald, 3)));
        trade.getFromItems()
            .add(iron(2));
        trade.getFromItems()
            .add(gold(3));
        trade.getToItems()
            .add(new NekoBigItemStack(new ItemStack(Items.apple)));
        NekoTradeGroup group = new NekoTradeGroup();
        group.getTrades()
            .add(trade);
        NekoTradeDatabase.INSTANCE.addTradeGroup(group);
        try {
            for (int count = 0; count <= 64; count++) {
                final int remaining = count;
                for (boolean reject : new boolean[] { false, true }) {
                    wallet.resetCount("neko");
                    wallet.addCount("neko", 3);
                    int[] paid = { 0 };
                    Input input = new Input(new ItemStack(Items.iron_ingot, 2), null) {

                        @Override
                        public ItemStack extractExactFromME(ItemStack request) {
                            paid[0] += request.stackSize;
                            slots[0] = remaining == 0 ? null : new ItemStack(Items.iron_ingot, remaining);
                            slots[1] = new ItemStack(Items.bread);
                            return request.copy();
                        }

                        @Override
                        public void refundME(ItemStack stack) {
                            paid[0] -= stack.stackSize;
                        }
                    };
                    input.me.add(new ItemStack(Items.gold_ingot, 3));
                    Output out = new Output();
                    if (reject) out.failAfter = 1;
                    var history = NekoHistoryManager.INSTANCE.getHistory(TEST_PLAYER, group.getId());
                    long before = history.getTradeCount();
                    boolean success = NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, input, out)
                        .isSuccess();
                    boolean expected = remaining >= 2 && !reject;
                    check(success == expected, "mixed settlement used stale input, remaining=" + remaining);
                    check(
                        input.slots[1] != null && input.slots[1].getItem() == Items.bread,
                        "listener deposit preserved");
                    check(
                        (input.slots[0] == null ? 0 : input.slots[0].stackSize) == remaining - (expected ? 2 : 0),
                        "local debit");
                    check(
                        paid[0] == (expected ? 3 : 0) && wallet.getCount("neko") == (expected ? 0 : 3),
                        "ME and wallet net");
                    check(
                        out.items.size() == (expected ? 1 : 0) && history.getTradeCount() - before == out.items.size(),
                        "history and output");
                }
            }
            System.out.println("Mixed payments: 130 callback and output admission cases passed");
        } finally {
            wallet.resetCount("neko");
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
        }
    }

    private static void executeAndCompensate() {
        NekoTrade trade = new NekoTrade();
        trade.getFromItems()
            .add(iron(2));
        trade.getFromItems()
            .add(gold(3));
        trade.getToItems()
            .add(new NekoBigItemStack(new ItemStack(Items.diamond)));
        NekoTradeGroup group = new NekoTradeGroup();
        group.getTrades()
            .add(trade);
        NekoTradeDatabase.INSTANCE.addTradeGroup(group);
        final int[] extracted = { 0 }, refunded = { 0 };
        Input partial = new Input() {

            public ItemStack extractExactFromME(ItemStack request) {
                ItemStack result = request.copy();
                if (request.getItem() == Items.gold_ingot) result.stackSize = 1;
                extracted[0] += result.stackSize;
                return result;
            }

            public void refundME(ItemStack stack) {
                refunded[0] += stack.stackSize;
            }
        };
        partial.me.add(new ItemStack(Items.iron_ingot, 2));
        partial.me.add(new ItemStack(Items.gold_ingot, 3));
        Output output = new Output();
        check(
            !NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, partial, output)
                .isSuccess(),
            "partial ME extraction fails transaction");
        check(
            extracted[0] == 3 && refunded[0] == 3 && output.items.isEmpty(),
            "every exact and partial ME extraction is compensated");
        Input full = new Input() {

            public ItemStack extractExactFromME(ItemStack request) {
                extracted[0] += request.stackSize;
                return request.copy();
            }

            public void refundME(ItemStack stack) {
                refunded[0] += stack.stackSize;
            }
        };
        full.me.addAll(partial.me);
        extracted[0] = 0;
        refunded[0] = 0;
        Output failedOutput = new Output();
        failedOutput.failAfter = 1;
        check(
            !NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, full, failedOutput)
                .isSuccess(),
            "output changes after preflight fail transaction");
        check(extracted[0] == 5 && refunded[0] == 5 && failedOutput.items.isEmpty(), "output failure refunds ME");
        Input success = new Input(new ItemStack(Items.iron_ingot, 2), new ItemStack(Items.gold_ingot, 3));
        Output delivered = new Output();
        check(
            NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, success, delivered)
                .isSuccess(),
            "local trade succeeds");
        check(
            success.slots[0] == null && success.slots[1] == null && delivered.items.size() == 1,
            "actual consumption and actual output agree");
        NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
    }

    private static void parserAndWallet() {
        com.google.gson.Gson gson = new com.google.gson.Gson();
        NekoBigItemStack slot = new NekoBigItemStack(2, "gtitTestMetal", new ItemStack(Items.diamond));
        slot.getAlternatives()
            .add(gold(3));
        com.google.gson.JsonArray valid = new com.google.gson.JsonArray();
        valid.add(new com.google.gson.JsonParser().parse(gson.toJson(slot.toItemEntry(true))));
        List<ItemEntry> parsed = EditActionsCommon.parseTradeItemEntries(valid);
        check(
            parsed.get(0)
                .getOreDict()
                .equals("gtitTestMetal")
                && parsed.get(0)
                    .getAlternatives()
                    .get(0)
                    .getAmount() == 3,
            "actual editor parser preserves options");
        for (String quantity : new String[] { "0", "-1", "1.5", "2147483648" }) {
            com.google.gson.JsonArray invalid = new com.google.gson.JsonParser().parse(gson.toJson(valid))
                .getAsJsonArray();
            invalid.get(0)
                .getAsJsonObject()
                .addProperty("amount", quantity);
            try {
                EditActionsCommon.parseTradeItemEntries(invalid);
                throw new AssertionError("invalid quantity accepted");
            } catch (IllegalArgumentException expected) {}
        }
        com.google.gson.JsonArray nested = new com.google.gson.JsonParser().parse(gson.toJson(valid))
            .getAsJsonArray();
        nested.get(0)
            .getAsJsonObject()
            .getAsJsonArray("alternatives")
            .get(0)
            .getAsJsonObject()
            .add("alternatives", valid);
        try {
            EditActionsCommon.parseTradeItemEntries(nested);
            throw new AssertionError("nested options accepted");
        } catch (IllegalArgumentException expected) {}
        com.miaokatze.gtit.currency.NekoCurrencyRegistrar.nekoCoinItem = Items.emerald;
        com.miaokatze.gtit.trade.NekoWallet wallet = new com.miaokatze.gtit.trade.NekoWallet();
        wallet.addCount("neko", 4);
        NekoTrade trade = new NekoTrade();
        NekoBigItemStack choice = new NekoBigItemStack(new ItemStack(Items.emerald, 3));
        choice.getAlternatives()
            .add(iron(2));
        trade.getFromItems()
            .add(choice);
        trade.getFromItems()
            .add(new NekoBigItemStack(new ItemStack(Items.emerald, 3)));
        NekoTradeMatcher.Plan plan = NekoTradeMatcher
            .plan(trade, wallet, new Input(new ItemStack(Items.iron_ingot, 2)));
        check(plan != null, "OR must select physical alternative to leave shared wallet credits for exact coin slot");
        int walletUsed = 0;
        for (int i = 0; i < plan.supplies.size(); i++)
            if (plan.supplies.get(i).currency != null) walletUsed += plan.consumed[i];
        check(walletUsed == 3 && wallet.getCount("neko") == 4, "wallet capacity is shared and planning is read only");
        OreDictionary.registerOre("gtitTestCoinOre", new ItemStack(Items.emerald));
        trade.getFromItems()
            .clear();
        trade.getFromItems()
            .add(new NekoBigItemStack(1, "gtitTestCoinOre", new ItemStack(Items.emerald)));
        check(NekoTradeMatcher.plan(trade, wallet, new Input()) == null, "ore coin icon never consumes wallet credits");
        check(
            NekoTradeMatcher.plan(trade, wallet, new Input(new ItemStack(Items.emerald))) != null,
            "ore coin requires actual physical candidate");
    }

    private static void walletSnapshots() {
        com.miaokatze.gtit.currency.NekoCurrencyRegistrar.nekoCoinItem = Items.emerald;
        com.miaokatze.gtit.trade.NekoWallet wallet = new com.miaokatze.gtit.trade.NekoWallet();
        wallet.addCount("neko", 4);
        Input input = new Input();
        input.me.add(new ItemStack(Items.emerald));
        NekoTrade trade = new NekoTrade();
        check(NekoTradeMatcher.plan(trade, wallet, input) != null, "free trade needs no payment");
        NekoBigItemStack price = new NekoBigItemStack(new ItemStack(Items.emerald, 4));
        trade.getFromItems()
            .add(price);
        NekoTradeMatcher.Plan paid = NekoTradeMatcher.plan(trade, wallet, input);
        check(
            paid != null && paid.consumed[0] == 4
                && "neko".equals(paid.supplies.get(0).currency)
                && wallet.getCount("neko") == 4,
            "wallet covers the fixed price without spending during planning");
        check(input.meReads == 0, "free and wallet-covered trades must not scan ME, got " + input.meReads);

        price.setStackSize(5);
        NekoTradeMatcher.Plan split = NekoTradeMatcher.plan(trade, wallet, input);
        check(
            split != null && split.consumed[0] == 4 && split.consumed[1] == 1 && input.meReads == 1,
            "one coin short still draws the balance from ME");
        price.setStackSize(4);
        price.getBaseStack().stackTagCompound = new NBTTagCompound();
        price.getBaseStack().stackTagCompound.setString("owner", "test");
        trade.setRecordNBT(true);
        check(
            NekoTradeMatcher.plan(trade, wallet, input) == null && input.meReads == 2,
            "an untagged wallet cannot satisfy a strict tagged currency");
        price.getBaseStack().stackTagCompound = null;
        NekoBigItemStack choice = iron(1);
        choice.getAlternatives()
            .add(price);
        trade.getFromItems()
            .set(0, choice);
        input.me.add(new ItemStack(Items.iron_ingot));
        NekoTradeMatcher.Plan preferred = NekoTradeMatcher.plan(trade, wallet, input);
        check(
            preferred != null && preferred.consumed[0] == 0 && input.meReads == 3,
            "first physical choice still takes priority over a funded wallet alternative");
    }

    private static void shortageDiagnosis() {
        com.miaokatze.gtit.currency.NekoCurrencyRegistrar.nekoCoinItem = Items.emerald;
        com.miaokatze.gtit.currency.NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.diamond;
        com.miaokatze.gtit.trade.NekoWallet wallet = com.miaokatze.gtit.trade.NekoWalletManager.INSTANCE
            .getWallet(TEST_PLAYER);
        wallet.addCount("neko", 2);
        wallet.addCount("shimmeringNeko", 1);
        NekoTrade trade = new NekoTrade();
        trade.getFromItems()
            .add(new NekoBigItemStack(new ItemStack(Items.emerald, 8)));
        trade.getFromItems()
            .add(new NekoBigItemStack(new ItemStack(Items.diamond, 3)));
        trade.getFromItems()
            .add(iron(5));
        Input input = new Input(new ItemStack(Items.emerald, 1), new ItemStack(Items.iron_ingot, 1));
        input.me.add(new ItemStack(Items.emerald, 2));
        input.me.add(new ItemStack(Items.iron_ingot, 2));
        NekoTradeGroup group = new NekoTradeGroup();
        group.getTrades()
            .add(trade);
        NekoTradeDatabase.INSTANCE.addTradeGroup(group);
        try {
            NekoTradeResult result = NekoTradeExecutor.INSTANCE
                .checkTrade(TEST_PLAYER, group.getId(), 0, input, new Output());
            check(
                result.getStatus() == NekoTradeResult.Status.INSUFFICIENT_ITEMS && result.getMessage()
                    .contains("猫猫币 × 3")
                    && result.getMessage()
                        .contains("闪烁猫猫币 × 2")
                    && result.getMessage()
                        .contains(Items.iron_ingot.getItemStackDisplayName(new ItemStack(Items.iron_ingot)) + " × 2"),
                "mixed failure identifies each currency and material using wallet, local and ME stock together");
            check(
                input.meReads == 1 && wallet.getCount("neko") == 2 && input.slots[0].stackSize == 1,
                "diagnosis snapshots ME once and never consumes resources");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
            wallet.resetCount("neko");
            wallet.resetCount("shimmeringNeko");
            com.miaokatze.gtit.currency.NekoCurrencyRegistrar.shimmeringNekoCoinItem = null;
        }
        trade.getFromItems()
            .clear();
        trade.getFromItems()
            .add(new NekoBigItemStack(1, "gtitTestMetal", new ItemStack(Items.gold_ingot)));
        trade.getFromItems()
            .add(iron(2));
        String shared = NekoTradeMatcher.check(trade, null, new Input(new ItemStack(Items.iron_ingot, 2))).failure;
        check(
            shared.contains(" × 1") && !shared.contains(" × 2"),
            "shared stock shortage comes from one joint allocation");
        trade.getFromItems()
            .clear();
        NekoBigItemStack option = iron(2);
        option.getAlternatives()
            .add(gold(3));
        trade.getFromItems()
            .add(option);
        String either = NekoTradeMatcher
            .check(trade, null, new Input(new ItemStack(Items.iron_ingot), new ItemStack(Items.gold_ingot, 2))).failure;
        check(
            either.startsWith("可选方案还缺少：") && either.contains(" × 1") && !either.contains("；"),
            "OR reports one complete supplement rather than claiming every alternative is required");
        option.getAlternatives()
            .clear();
        trade.setRecordNBT(true);
        ItemStack tagged = new ItemStack(Items.iron_ingot, 2);
        tagged.setTagCompound(new NBTTagCompound());
        tagged.getTagCompound()
            .setInteger("energy", 0);
        Input wrongNBT = new Input();
        wrongNBT.me.add(tagged);
        String nbt = NekoTradeMatcher.check(trade, null, wrongNBT).failure;
        check(
            nbt.contains(" × 2") && nbt.contains("NBT 不符"),
            "ME same-item wrong-NBT stock gets an explicit explanation");
        check(
            !NekoTradeMatcher.check(trade, null, new Input()).failure.contains("NBT 不符"),
            "absent stock is not mislabeled as an NBT mismatch");
        trade.setRecordNBT(false);
        check(NekoTradeMatcher.check(trade, null, wrongNBT).plan != null, "relaxed matching still accepts energy data");
        System.out.println("Trade shortage diagnosis: mixed currencies/materials, shared stock, OR and ME NBT passed");
    }

    private static void fixedPriceProbes() {
        NekoTrade trade = new NekoTrade();
        trade.setRecordNBT(true);
        NekoBigItemStack price = iron(1);
        trade.getFromItems()
            .add(price);
        class ExactInput extends Input {

            int probes;

            ExactInput(int local, int stock) {
                super(new ItemStack(Items.iron_ingot, local));
                me.add(new ItemStack(Items.iron_ingot, stock));
                ItemStack tagged = new ItemStack(Items.iron_ingot, 64);
                tagged.stackTagCompound = new NBTTagCompound();
                tagged.stackTagCompound.setString("owner", "another");
                me.add(tagged);
            }

            @Override
            public ItemStack probeExactMEItem(ItemStack cost) {
                probes++;
                return me.get(0)
                    .copy();
            }
        }
        for (int local = 0; local <= 5; local++) for (int stock = 0; stock <= 5; stock++) {
            for (int need = 1; need <= 12; need++) {
                ExactInput input = new ExactInput(local, stock);
                price.setStackSize(need);
                NekoTradeMatcher.Check result = NekoTradeMatcher.check(trade, null, input);
                check(input.probes == (local < need ? 1 : 0), "a covered fixed price never touches ME");
                if (local + stock < need) {
                    check(
                        result.plan == null && input.meReads == 1
                            && result.failure.contains(" × " + (need - local - stock) + "（")
                            && result.failure.contains("NBT 不符"),
                        "a partial probe never double counts against the full NBT diagnostic");
                } else {
                    check(result.plan != null && input.meReads == 0, "exact stock avoids a full scan");
                    int fromLocal = 0;
                    int fromMe = 0;
                    for (int i = 0; i < result.plan.consumed.length; i++) {
                        if (result.plan.supplies.get(i).localIndex >= 0) fromLocal += result.plan.consumed[i];
                        else fromMe += result.plan.consumed[i];
                    }
                    check(fromLocal == Math.min(need, local) && fromLocal + fromMe == need, "fixed payment order");
                }
            }
        }
        trade.setRecordNBT(false);
        ExactInput loose = new ExactInput(0, 1);
        check(
            NekoTradeMatcher.plan(trade, null, loose) != null && loose.probes == 0 && loose.meReads == 1,
            "loose payments still see all NBT variants in network order");
    }

    private static void oneTimeCooldown() throws Exception {
        NekoHistoryManager manager = NekoHistoryManager.INSTANCE;
        java.lang.reflect.Field directory = ReflectTestHelper.field(NekoHistoryManager.class, "saveDir");
        Object previousDirectory = directory.get(manager);
        java.lang.reflect.Field ready = ReflectTestHelper.field(NekoHistoryManager.class, "acceptingHistories");
        boolean previousReady = ready.getBoolean(manager);
        java.lang.reflect.Field teams = ReflectTestHelper
            .field(com.miaokatze.gtit.trade.TeamDataProvider.class, "available");
        Object previousTeams = teams.get(null);
        java.nio.file.Path fixture = java.nio.file.Files.createTempDirectory("gtit-once-history-")
            .toAbsolutePath()
            .normalize();
        java.util.UUID player = java.util.UUID.randomUUID();
        NekoTradeGroup group = new NekoTradeGroup();
        group.setCooldown(-1);
        group.setCategory(NekoTradeCategory.ofTabId(3));
        group.setMaxTrades(-1); // One-time cooldown must work independently of the optional total cap.
        NekoTrade trade = new NekoTrade();
        trade.getFromItems()
            .add(iron(1));
        trade.getToItems()
            .add(new NekoBigItemStack(new ItemStack(Items.diamond)));
        group.getTrades()
            .add(trade);
        try {
            teams.set(null, Boolean.FALSE);
            directory.set(manager, fixture.toFile());
            ready.setBoolean(manager, true);
            manager.clearAll();
            NekoTradeDatabase.INSTANCE.addTradeGroup(group);
            NekoTradeHistory history = manager.getHistory(player, group.getId());
            check(history.canTrade(-1, 99, -1), "unredeemed one-time trade permits the first purchase");
            check(!history.canTrade(-1, 99, 0), "maxTrades remains an independent cap before first purchase");
            Input input = new Input(new ItemStack(Items.iron_ingot, 2));
            Output output = new Output();
            check(
                NekoTradeExecutor.INSTANCE.checkTrade(player, group.getId(), 0, input, output)
                    .isSuccess() && history.getTradeCount() == 0,
                "checking or cancelling a one-time trade never consumes it");
            check(
                !NekoTradeExecutor.INSTANCE.executeTrade(player, group.getId(), 0, new Input(), output)
                    .isSuccess() && history.getTradeCount() == 0,
                "missing payment does not consume one-time history");
            Input failedPayment = new Input();
            failedPayment.me.add(new ItemStack(Items.iron_ingot));
            check(
                !NekoTradeExecutor.INSTANCE.executeTrade(player, group.getId(), 0, failedPayment, output)
                    .isSuccess() && history.getTradeCount() == 0,
                "payment failure after planning does not consume one-time history");
            Output full = new Output();
            full.failAfter = 1;
            check(
                !NekoTradeExecutor.INSTANCE.executeTrade(player, group.getId(), 0, input, full)
                    .isSuccess() && history.getTradeCount() == 0
                    && input.slots[0].stackSize == 2
                    && full.items.isEmpty(),
                "failed delivery rolls back payment and leaves one-time trade available");
            check(
                NekoTradeExecutor.INSTANCE.executeTrade(player, group.getId(), 0, input, output)
                    .isSuccess() && history.getTradeCount() == 1
                    && output.items.size() == 1
                    && input.slots[0].stackSize == 1,
                "first successful one-time purchase delivers and records exactly once");
            check(
                !history.isNotificationQueued() && history.getCooldownRemaining(-1) == 0,
                "one-time redemption has no countdown or cooldown-complete notification");
            check(
                NekoTradeExecutor.INSTANCE.executeTrade(player, group.getId(), 0, input, output)
                    .getStatus() == NekoTradeResult.Status.ONE_TIME_REDEEMED && output.items.size() == 1
                    && input.slots[0].stackSize == 1,
                "second one-time purchase is permanently refused before charging");
            check(!history.canTrade(-1, 99, -1), "team cooldown allowance never multiplies one-time redemption");
            manager.clearAll();
            check(
                manager.getHistory(player, group.getId())
                    .getTradeCount() == 1
                    && NekoTradeExecutor.INSTANCE.checkTrade(player, group.getId(), 0, input, output)
                        .getStatus() == NekoTradeResult.Status.ONE_TIME_REDEEMED,
                "one-time denial survives actual history file save and reload");
            NekoTradeGroup restored = new NekoTradeGroup();
            restored.loadFromNBT(group.writeToNBT());
            check(restored.getCooldown() == -1, "negative-one policy survives group NBT synchronization");
            manager.resetAllHistory(player);
            check(
                NekoTradeExecutor.INSTANCE.checkTrade(player, group.getId(), 0, input, output)
                    .isSuccess(),
                "explicit administrator history reset restores one-time availability");
            manager.clearAll();
            check(
                manager.getHistory(player, group.getId())
                    .getTradeCount() == 0,
                "explicit history reset is persisted to disk");
            check(
                manager.getHistory(player, java.util.UUID.randomUUID())
                    .canTrade(-1, 1, -1),
                "different product identities retain independent one-time histories");
            NekoTradeHistory zero = new NekoTradeHistory();
            zero.recordTrade(0);
            check(zero.canTrade(0, 1, -1), "zero cooldown remains repeatable");
            NekoTradeHistory timed = new NekoTradeHistory();
            timed.recordTrade(30);
            check(
                !timed.canTrade(30, 1, -1) && timed.getCooldownRemaining(30) > 0,
                "positive cooldown still uses real elapsed seconds");
            NBTTagCompound expired = timed.writeToNBT();
            expired.setLong("lastTradeTime", System.currentTimeMillis() - 31000L);
            timed.loadFromNBT(expired);
            check(
                timed.canTrade(30, 1, -1) && timed.getCooldownRemaining(30) == 0,
                "positive cooldown still unlocks after its elapsed seconds");
            try {
                group.setCooldown(-2);
                throw new AssertionError("invalid cooldown accepted");
            } catch (IllegalArgumentException expected) {}
            com.miaokatze.gtit.trade.NekoTradeConfig.NekoTradeData invalid = new Gson().fromJson(
                "{\"trades\":[{\"cooldown\":-2}]}",
                com.miaokatze.gtit.trade.NekoTradeConfig.NekoTradeData.class);
            try {
                com.miaokatze.gtit.trade.NekoTradeConfig.save(invalid);
                throw new AssertionError("invalid JSON cooldown saved");
            } catch (IllegalArgumentException expected) {}
            System.out.println(
                "One-time cooldown: 20 checks passed (execution, failures, persistence, reset, seconds, validation)");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
            manager.clearAll();
            directory.set(manager, previousDirectory);
            ready.setBoolean(manager, previousReady);
            teams.set(null, previousTeams);
            try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(fixture)) {
                for (java.nio.file.Path path : paths.sorted(java.util.Comparator.reverseOrder())
                    .collect(java.util.stream.Collectors.toList())) {
                    if (!path.toAbsolutePath()
                        .normalize()
                        .startsWith(fixture)) throw new IllegalStateException("history fixture cleanup escaped root");
                    java.nio.file.Files.deleteIfExists(path);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(NekoTradeMatchingTest.class, args)) return;
        java.lang.reflect.Field teamAvailability = ReflectTestHelper
            .field(com.miaokatze.gtit.trade.TeamDataProvider.class, "available");
        Object previousTeamAvailability = teamAvailability.get(null);
        teamAvailability.set(null, Boolean.FALSE);
        java.io.File ledgerDirectory = java.nio.file.Files.createTempDirectory("gtit-matching-ledgers-")
            .toFile();
        java.lang.reflect.Method bindHistory = ReflectTestHelper
            .method(NekoHistoryManager.class, "bindSaveDirectory", java.io.File.class);
        bindHistory.invoke(NekoHistoryManager.INSTANCE, new java.io.File(ledgerDirectory, "histories"));
        java.lang.reflect.Method bindWallet = ReflectTestHelper
            .method(com.miaokatze.gtit.trade.NekoWalletManager.class, "bindSaveDirectory", java.io.File.class);
        bindWallet
            .invoke(com.miaokatze.gtit.trade.NekoWalletManager.INSTANCE, new java.io.File(ledgerDirectory, "wallets"));
        try {
            OreDictionary.registerOre("gtitTestMetal", new ItemStack(Items.iron_ingot));
            OreDictionary.registerOre("gtitTestMetal", new ItemStack(Items.gold_ingot));
            NekoTrade trade = new NekoTrade();
            NekoBigItemStack broad = new NekoBigItemStack(1, "gtitTestMetal", new ItemStack(Items.diamond));
            trade.getFromItems()
                .add(broad);
            trade.getFromItems()
                .add(iron(1));
            Input input = new Input(new ItemStack(Items.iron_ingot), new ItemStack(Items.gold_ingot));
            check(NekoTradeMatcher.plan(trade, null, input) != null, "overlap must reroute broad requirement");
            check(input.slots[0].stackSize == 1 && input.slots[1].stackSize == 1, "plan must be read only");
            NekoTrade legacyLarge = new NekoTrade();
            for (int i = 0; i < 17; i++) legacyLarge.getFromItems()
                .add(iron(1));
            check(
                NekoTradeMatcher.plan(legacyLarge, null, new Input(new ItemStack(Items.iron_ingot, 17))) != null,
                "legacy fixed trades retain more than sixteen requirements");
            check(
                NekoTradeMatcher.plan(trade, null, new Input(new ItemStack(Items.iron_ingot))) == null,
                "shared stock cannot be counted twice");
            trade.getFromItems()
                .clear();
            NekoBigItemStack choice = iron(2);
            choice.getAlternatives()
                .add(gold(3));
            trade.getFromItems()
                .add(choice);
            check(
                NekoTradeMatcher.plan(
                    trade,
                    null,
                    new Input(new ItemStack(Items.iron_ingot, 1), new ItemStack(Items.gold_ingot, 2))) == null,
                "alternatives cannot mix partial quantities");
            check(
                NekoTradeMatcher.plan(trade, null, new Input(new ItemStack(Items.gold_ingot, 3))) != null,
                "complete secondary option uses its own quantity");
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("quality", "a");
            choice.getBaseStack()
                .setTagCompound(tag);
            trade.setRecordNBT(true);
            check(
                NekoTradeMatcher.plan(trade, null, new Input(new ItemStack(Items.iron_ingot, 2))) == null,
                "strict NBT needs actual candidate tag");
            trade.setRecordNBT(false);
            check(
                NekoTradeMatcher.plan(trade, null, new Input(new ItemStack(Items.iron_ingot, 2))) != null,
                "relaxed NBT accepts different tag");
            Input me = new Input();
            me.me.add(new ItemStack(Items.gold_ingot, 3));
            for (int i = 0; i < 5000; i++) me.me.add(new ItemStack(Items.diamond));
            NekoTradeMatcher.Plan mePlan = NekoTradeMatcher.plan(trade, null, me);
            check(mePlan != null && mePlan.supplies.size() == 1, "irrelevant ME stock is filtered");
            NekoTrade hugeME = new NekoTrade();
            hugeME.getFromItems()
                .add(iron(Integer.MAX_VALUE));
            Input hugeStock = new Input();
            hugeStock.me.add(new ItemStack(Items.iron_ingot, Integer.MAX_VALUE));
            check(
                !NekoTradeExecutor.meCompensationFits(NekoTradeMatcher.plan(hugeME, null, hugeStock)),
                "huge ME deduction is rejected before it can require millions of refund stacks");
            check(
                NekoTradeExecutor.meCompensationFits(
                    NekoTradeMatcher.plan(hugeME, null, new Input(new ItemStack(Items.iron_ingot, Integer.MAX_VALUE)))),
                "large purely local deduction does not require ME compensation storage");
            NekoBigItemStack restored = NekoBigItemStack.loadFromNBT(choice.writeToNBT());
            check(
                restored.getAlternatives()
                    .size() == 1
                    && restored.getAlternatives()
                        .get(0)
                        .getStackSize() == 3,
                "NBT alternatives round trip");
            check(
                ItemStack.areItemStackTagsEqual(choice.getBaseStack(), restored.getBaseStack()),
                "NBT tags round trip");
            broad.getAlternatives()
                .add(gold(3));
            ItemEntry entry = broad.toItemEntry(true);
            Gson gson = new Gson();
            ItemEntry json = gson.fromJson(gson.toJson(entry), ItemEntry.class);
            NekoBigItemStack fromJson = NekoBigItemStack.fromItemEntry(json);
            check(
                fromJson != null && fromJson.getOreDict()
                    .equals("gtitTestMetal")
                    && fromJson.getAlternatives()
                        .get(0)
                        .getStackSize() == 3,
                "JSON semantics round trip");
            ItemEntry missingIcon = new ItemEntry("missing:item", 0, 4);
            missingIcon.setOreDict("gtitTestMetal");
            check(NekoBigItemStack.fromItemEntry(missingIcon) != null, "ore semantics survive missing icon");
            NekoTrade mixedOre = new NekoTrade();
            mixedOre.getFromItems()
                .add(new NekoBigItemStack(3, "gtitTestMetal", new ItemStack(Items.diamond)));
            check(
                NekoTradeMatcher.plan(
                    mixedOre,
                    null,
                    new Input(new ItemStack(Items.iron_ingot, 1), new ItemStack(Items.gold_ingot, 2))) != null,
                "one ore option can combine concrete stacks");
            trade.setRecordNBT(true);
            Input strictME = new Input();
            strictME.me.add(new ItemStack(Items.iron_ingot, 2));
            check(NekoTradeMatcher.plan(trade, null, strictME) == null, "ME strict NBT uses actual stack tag");
            strictME.me.get(0)
                .setTagCompound((NBTTagCompound) tag.copy());
            check(NekoTradeMatcher.plan(trade, null, strictME) != null, "ME exact NBT is accepted");
            NekoTrade output = new NekoTrade();
            output.getToItems()
                .add(choice);
            Random random = new Random(123);
            boolean sawIron = false, sawGold = false;
            for (int i = 0; i < 50; i++) {
                NekoBigItemStack rolled = NekoTradeMatcher.rollOutputs(output, random)
                    .get(0);
                if (rolled.getBaseStack()
                    .getItem() == Items.iron_ingot) {
                    sawIron = true;
                    check(rolled.getStackSize() == 2, "iron amount");
                } else {
                    sawGold = true;
                    check(rolled.getStackSize() == 3, "gold amount");
                }
            }
            check(sawIron && sawGold, "both outputs rolled");
            check(
                !NekoTradeExecutor.outputsFit(java.util.Collections.singletonList(iron(Integer.MAX_VALUE)), 16),
                "huge rolled output fails before stack expansion");
            check(
                !NekoTradeExecutor
                    .outputsFit(java.util.Collections.singletonList(iron(Integer.MAX_VALUE)), Integer.MAX_VALUE),
                "default unbounded accessor still cannot allocate millions of outputs");
            check(
                NekoTradeExecutor.outputsFit(java.util.Collections.singletonList(iron(1)), 1),
                "small rolled alternative uses its actual capacity");
            output.getToItems()
                .clear();
            output.getToItems()
                .add(broad);
            List<NekoBigItemStack> candidates = NekoTradeMatcher.outputCandidates(broad);
            check(
                candidates.get(0)
                    .getBaseStack()
                    .getItem() != Items.diamond,
                "ore icon is never a candidate");
            output.getToItems()
                .clear();
            output.getToItems()
                .add(new NekoBigItemStack(5, "gtitTestNoSuchOre", new ItemStack(Items.diamond)));
            check(NekoTradeMatcher.rollOutputs(output, random) == null, "empty ore rejects before charging");
            OreDictionary.registerOre("gtitTestWildcard", new ItemStack(Items.coal, 1, OreDictionary.WILDCARD_VALUE));
            output.getToItems()
                .clear();
            output.getToItems()
                .add(new NekoBigItemStack(5, "gtitTestWildcard", new ItemStack(Items.diamond)));
            NekoBigItemStack rolled = NekoTradeMatcher.rollOutputs(output, random)
                .get(0);
            check(
                rolled.getBaseStack()
                    .getItemDamage() == 0 && rolled.getStackSize() == 5,
                "wildcard outputs concrete meta zero");
            NekoTradePhysicalOutputTest.run();
            com.miaokatze.gtit.common.machine.v2.NekoMeTradeStockTest.run();
            executeAndCompensate();
            oneTimeCooldown();
            parserAndWallet();
            walletSnapshots();
            fixedPriceProbes();
            shortageDiagnosis();
            mixedPaymentCallbacks();
            com.miaokatze.gtit.trade.NekoTradeJson.validateDepth("{\"trades\":[{\"alternatives\":[{\"amount\":1}]}]}");
            StringBuilder deep = new StringBuilder();
            for (int i = 0; i < 10000; i++) deep.append("{\"alternatives\":[");
            deep.append("{}");
            for (int i = 0; i < 10000; i++) deep.append("]}");
            boolean depthRejected = false;
            try {
                com.miaokatze.gtit.trade.NekoTradeJson.validateDepth(deep.toString());
            } catch (com.google.gson.JsonParseException expected) {
                depthRejected = true;
            }
            check(depthRejected, "deep JSON is rejected iteratively before Gson recursion");
            NBTTagCompound nested = iron(1).writeToNBT();
            net.minecraft.nbt.NBTTagList nestedOptions = new net.minecraft.nbt.NBTTagList();
            nestedOptions.appendTag(choice.writeToNBT());
            nested.setTag("Alternatives", nestedOptions);
            check(NekoBigItemStack.loadFromNBT(nested) == null, "nested NBT alternatives fail closed before recursion");
            System.out.println(
                "NekoTradeMatchingTest: PASS (overlap, OR quantities, NBT, JSON, ME, random, empty and wildcard ore)");
        } finally {
            NekoHistoryManager.INSTANCE.unloadAll();
            com.miaokatze.gtit.trade.NekoWalletManager.INSTANCE.unloadAll();
            teamAvailability.set(null, previousTeamAvailability);
            try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files
                .walk(ledgerDirectory.toPath())) {
                for (java.nio.file.Path path : paths.sorted(java.util.Comparator.reverseOrder())
                    .collect(java.util.stream.Collectors.toList())) java.nio.file.Files.delete(path);
            }
        }
    }
}

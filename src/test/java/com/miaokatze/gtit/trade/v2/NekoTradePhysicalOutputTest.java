// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnewhorizon.gtnhlib.teams.ITeamData;
import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;
import com.miaokatze.gtit.common.items.NekoCoin;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoTeamData;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.NekoWalletManager;
import com.miaokatze.gtit.trade.TeamDataProvider;

/** Physical output and ME compensation must obey the same durable 64-item slot bound. */
public final class NekoTradePhysicalOutputTest {

    private static final UUID TEST_PLAYER = UUID.randomUUID();

    private NekoTradePhysicalOutputTest() {}

    public static void run() {
        int previous = Items.iron_ingot.getItemStackLimit();
        try {
            Items.iron_ingot.setMaxStackSize(256);
            physicalCurrency();
            roundTripSplitStacks(128);
            roundTripSplitStacks(999);
            capacityBeforePayment();
            hardLimitSurvivesRestock();
            compensationBound();
            standardStackLimits();
            Items.iron_ingot.setMaxStackSize(0);
            invalidLimitBeforePayment();
        } finally {
            Items.iron_ingot.setMaxStackSize(previous);
        }
        System.out.println(
            "NekoTradePhysicalOutputTest: PASS (durable split, capacity, compensation, ordinary limits, invalid limit)");
    }

    private static NekoBigItemStack output(int count) {
        ItemStack stack = new ItemStack(Items.iron_ingot, count);
        stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setString("identity", "paid-output");
        return new NekoBigItemStack(stack);
    }

    private static void roundTripSplitStacks(int count) {
        NekoBigItemStack paid = output(count);
        int restoredCount = 0;
        List<ItemStack> split = paid.getCombinedStacks();
        for (ItemStack stack : split) {
            NBTTagCompound saved = new NBTTagCompound();
            stack.writeToNBT(saved);
            ItemStack restored = ItemStack.loadItemStackFromNBT(saved);
            if (restored != null && restored.stackSize > 0) restoredCount += restored.stackSize;
            check(ItemStack.areItemStackTagsEqual(paid.getBaseStack(), restored), "exact NBT survives physical save");
        }
        check(restoredCount == count, "all paid items survive vanilla Count-byte persistence");
        check(split.size() == (count + 63) / 64, "physical output uses durable 64-item slots");
    }

    private static void standardStackLimits() {
        for (int limit : new int[] { 1, 16, 64 }) {
            Items.iron_ingot.setMaxStackSize(limit);
            List<ItemStack> split = output(65).getCombinedStacks();
            check(split.size() == (65 + limit - 1) / limit, "ordinary item limit remains respected");
            int count = 0;
            for (ItemStack stack : split) {
                check(stack.stackSize > 0 && stack.stackSize <= limit, "ordinary physical stack is valid");
                count += stack.stackSize;
            }
            check(count == 65, "ordinary output is conserved");
        }
    }

    private static final class Input implements NekoTradeExecutor.InputSlotAccessor {

        ItemStack[] slots = { new ItemStack(Items.gold_ingot) };
        int writes;

        public ItemStack[] getCopyOfInputs() {
            return new ItemStack[] { slots[0] == null ? null : slots[0].copy() };
        }

        public void setInputs(ItemStack[] inputs) {
            slots = inputs;
            writes++;
        }
    }

    private static final class Output implements NekoTradeExecutor.OutputSlotAccessor {

        final int capacity;
        boolean rejectAfterFirst;
        int rolledBack;
        final List<ItemStack> items = new ArrayList<>();

        Output(int capacity) {
            this.capacity = capacity;
        }

        public int getAvailableSlotCount() {
            return capacity - items.size();
        }

        public boolean hasSpaceFor(ItemStack stack) {
            return getAvailableSlotCount() > 0 && (!rejectAfterFirst || items.isEmpty());
        }

        public void insertItem(ItemStack stack) {
            items.add(stack.copy());
        }

        public void rollback(int count) {
            rolledBack += count;
            while (count-- > 0) items.remove(items.size() - 1);
        }
    }

    private static NekoTradeGroup group(int count) {
        return group(output(count));
    }

    private static NekoTradeGroup group(NekoBigItemStack reward) {
        NekoTrade trade = new NekoTrade();
        trade.getFromItems()
            .add(new NekoBigItemStack(new ItemStack(Items.gold_ingot)));
        trade.getToItems()
            .add(reward);
        NekoTradeGroup group = new NekoTradeGroup();
        group.getTrades()
            .add(trade);
        NekoTradeDatabase.INSTANCE.addTradeGroup(group);
        return group;
    }

    @SuppressWarnings("unchecked")
    private static void physicalCurrency() {
        UUID player = UUID.randomUUID();
        Item previous = NekoCurrencyRegistrar.nekoCoinItem;
        Object available = get(TeamDataProvider.class, "available");
        Team team = new Team("physical-output", UUID.randomUUID(), false);
        NekoTeamData data = new NekoTeamData();
        try {
            NekoCurrencyRegistrar.nekoCoinItem = new NekoCoin();
            set(TeamDataProvider.class, "available", false);
            NekoWallet personal = NekoWalletManager.INSTANCE.getWallet(player);
            verifyCurrencyRoute(player, personal, null);

            ((Map<String, ITeamData>) get(team, "teamData")).put(NekoTeamData.ID, data);
            ((List<Team>) get(TeamManager.class, "TEAMS")).add(team);
            ((Map<UUID, Team>) get(TeamManager.class, "TEAM_MAP")).put(team.getTeamId(), team);
            team.addMember(player);
            set(TeamDataProvider.class, "available", true);
            check(TeamDataProvider.getTeam(player) == team, "the native team owns this fixture");
            verifyCurrencyRoute(player, data.getWallet(), data);
            check(
                personal.getExactCount(NekoCurrencyRegistrar.NEKO_ID)
                    .equals(openingBalance()),
                "team output cannot credit the frozen personal wallet");
        } finally {
            NekoCurrencyRegistrar.nekoCoinItem = previous;
            set(TeamDataProvider.class, "available", available);
            ((Map<?, ?>) get(TeamManager.class, "PLAYER_TEAM_CACHE")).remove(player, team);
            ((List<?>) get(TeamManager.class, "TEAMS")).remove(team);
            ((Map<?, ?>) get(TeamManager.class, "TEAM_MAP")).remove(team.getTeamId());
        }
    }

    private static BigInteger openingBalance() {
        return BigInteger.valueOf(Integer.MAX_VALUE)
            .add(BigInteger.ONE);
    }

    private static void verifyCurrencyRoute(UUID player, NekoWallet wallet, NekoTeamData team) {
        String currency = NekoCurrencyRegistrar.NEKO_ID;
        String lane = team == null ? "personal" : "team";
        check(NekoWalletManager.INSTANCE.getWallet(player) == wallet, lane + " wallet routing");
        wallet.addCount(currency, Integer.MAX_VALUE);
        wallet.addCount(currency, 1);
        ItemStack coin = NekoCurrencyRegistrar.getItemStack(currency, 65);
        Input input = new Input();
        check(
            currency.equals(NekoCurrencyRegistrar.getNekoCurrencyId(coin))
                && NekoCurrencyRegistrar.getNekoCurrencyId(input.slots[0]) == null,
            "coin reward only");
        NekoTradeGroup group = group(new NekoBigItemStack(coin));
        UUID id = group.getId();
        try {
            NekoTradeHistory history = NekoHistoryManager.INSTANCE.getHistory(player, id);
            if (team != null) check(history == team.getTradeHistory(id), "history routed to same team");
            // A short failing prefix identifies admission, rollback or final delivery independently.
            for (int step = 0; step < 3; step++) {
                String at = lane + " currency output, step " + step;
                Output output = new Output(step == 0 ? 1 : 2);
                output.rejectAfterFirst = step == 1;
                check(
                    NekoTradeExecutor.INSTANCE.checkTrade(player, id, 0, input, output)
                        .isSuccess() == (step != 0),
                    at + " physical preflight");
                NekoTradeResult result = NekoTradeExecutor.INSTANCE.executeTrade(player, id, 0, input, output);
                check(
                    wallet.getExactCount(currency)
                        .equals(openingBalance()),
                    at + " exact balance unchanged");
                check(history.getTradeCount() == (step == 2 ? 1 : 0), at + " history only on success");
                if (step < 2) {
                    check(result.getStatus() == NekoTradeResult.Status.OUTPUT_FULL, at + " cause");
                    check(
                        ItemStack.areItemStacksEqual(input.slots[0], new ItemStack(Items.gold_ingot))
                            && input.writes == (step == 0 ? 0 : 2),
                        at + " original payment retained");
                    check(output.items.isEmpty() && output.rolledBack == step, at + " no residual coin");
                } else {
                    check(result.isSuccess() && input.slots[0] == null, at + " exactly one payment");
                    check(output.items.size() == 2 && output.rolledBack == 0, at + " two physical stacks");
                    for (int i = 0; i < 2; i++) {
                        check(
                            ItemStack.areItemStacksEqual(
                                output.items.get(i),
                                NekoCurrencyRegistrar.getItemStack(currency, i == 0 ? 64 : 1)),
                            at + " exact coin stack " + i);
                    }
                }
            }
            System.out.println(
                "Physical currency " + lane + ": full, rollback, success; 65 items, wallet delta 0, history 1");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(id);
        }
    }

    private static void capacityBeforePayment() {
        NekoTradeGroup group = group(128);
        try {
            Input input = new Input();
            Output full = new Output(1);
            check(
                !NekoTradeExecutor.outputsFit(Collections.singletonList(output(128)), 1),
                "rolled output needs two slots");
            check(
                NekoTradeExecutor.INSTANCE.checkTrade(TEST_PLAYER, group.getId(), 0, input, full)
                    .getStatus() == NekoTradeResult.Status.OUTPUT_FULL,
                "preflight reports physical capacity before payment");
            check(
                !NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, input, full)
                    .isSuccess(),
                "one physical slot cannot accept 128 items");
            check(
                input.writes == 0 && input.slots[0].stackSize == 1 && full.items.isEmpty(),
                "failed physical capacity check is read-only");
            Output enough = new Output(2);
            check(
                NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, input, enough)
                    .isSuccess(),
                "two physical slots can accept the trade");
            check(
                input.slots[0] == null && enough.items.size() == 2
                    && enough.items.get(0).stackSize == 64
                    && enough.items.get(1).stackSize == 64,
                "exact payment yields all items in legal stacks");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
        }
    }

    private static void hardLimitSurvivesRestock() {
        NekoTradeGroup group = group(1);
        long shift = NekoMarketWindow.shiftId(System.currentTimeMillis());
        try {
            group.setCooldown(3600);
            group.setMarket(new NekoMarketWindow("caravan", (int) Math.floorMod(shift, 6L), false, -1, 2));
            var executor = NekoTradeExecutor.INSTANCE;
            var id = group.getId();
            var history = NekoHistoryManager.INSTANCE.getHistory(TEST_PLAYER, id);
            Input untouched = new Input();
            Output received = new Output(4);
            check(
                !executor.executeTrade(TEST_PLAYER, id, 0, untouched, new Output(0))
                    .isSuccess() && history.getVisitCount(shift) == 0,
                "full output spends no visit credit");
            check(
                executor.executeTrade(TEST_PLAYER, id, 0, new Input(), received)
                    .isSuccess(),
                "first order");
            check(
                executor.executeTrade(TEST_PLAYER, id, 0, untouched, received)
                    .getStatus() == NekoTradeResult.Status.ON_COOLDOWN,
                "cannot double click before restock");
            set(history, "lastTradeTime", System.currentTimeMillis() - 3_601_000L);
            check(
                executor.executeTrade(TEST_PLAYER, id, 0, new Input(), received)
                    .isSuccess(),
                "second order after restock");
            set(history, "lastTradeTime", System.currentTimeMillis() - 3_601_000L);
            check(
                executor.executeTrade(TEST_PLAYER, id, 0, untouched, received)
                    .getStatus() == NekoTradeResult.Status.VISIT_SOLD_OUT,
                "sold out even after restock");
            check(
                untouched.writes == 0 && received.items.size() == 2
                    && history.getVisitCount(shift) == 2
                    && !history.isNotificationQueued(),
                "unpaid orders affect neither stock, items nor notices");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
        }
    }

    private static void compensationBound() {
        NekoTradeMatcher.Supply supply = new NekoTradeMatcher.Supply(new ItemStack(Items.iron_ingot), -1, null);
        check(
            !NekoTradeExecutor.meCompensationFits(
                new NekoTradeMatcher.Plan(Collections.singletonList(supply), new int[] { 4096 * 64 + 1 })),
            "ME refund bound counts actual physical stacks, not oversized item stacks");
        check(
            NekoTradeExecutor.meCompensationFits(
                new NekoTradeMatcher.Plan(Collections.singletonList(supply), new int[] { 4096 * 64 })),
            "exact compensation boundary remains valid");
    }

    private static void invalidLimitBeforePayment() {
        NekoTradeGroup group = group(1);
        try {
            Input input = new Input();
            Output output = new Output(2);
            check(
                !NekoTradeExecutor.INSTANCE.checkTrade(TEST_PLAYER, group.getId(), 0, input, output)
                    .isSuccess(),
                "invalid mod item stack limit rejects cleanly instead of dividing by zero");
            check(
                !NekoTradeExecutor.INSTANCE.executeTrade(TEST_PLAYER, group.getId(), 0, input, output)
                    .isSuccess(),
                "invalid output cannot charge input");
            check(input.writes == 0 && input.slots[0].stackSize == 1, "invalid limit leaves input intact");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(group.getId());
        }
    }
}

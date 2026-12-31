// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import static com.miaokatze.gtit.currency.NekoCurrencyRegistrar.NEKO_ID;
import static com.miaokatze.gtit.currency.NekoCurrencyRegistrar.SHIMMERING_NEKO_ID;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoClientBalances;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor;

/** Runs inside LotteryCostValidationTest's isolated Minecraft bootstrap. */
final class LotteryPaymentTest {

    static void run() {
        Item ordinary = NekoCurrencyRegistrar.nekoCoinItem;
        Item shiny = NekoCurrencyRegistrar.shimmeringNekoCoinItem;
        try {
            NekoCurrencyRegistrar.nekoCoinItem = Items.gold_nugget;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.diamond;
            walletFirst(1);
            walletFirst(10);
            mixedCosts();
            clientPricing();
            ItemStack maximum = new ItemStack(Items.gold_nugget, Integer.MAX_VALUE);
            check(payment(10, maximum) == null, "draw count cannot overflow price");
            check(payment(1, maximum, new ItemStack(Items.gold_nugget)) == null, "sum cannot overflow price");
            System.out.println("PASS lottery wallet and ME payment");
        } finally {
            NekoClientBalances.resetSession();
            NekoCurrencyRegistrar.nekoCoinItem = ordinary;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = shiny;
        }
    }

    private static LotteryPayment payment(int count, ItemStack... costs) {
        LotteryPool pool = new LotteryPool();
        for (ItemStack stack : costs) pool.getCostItems()
            .add(new NekoBigItemStack(stack));
        return LotteryPayment.prepare(pool, count);
    }

    private static void walletFirst(int count) {
        LotteryPayment cost = payment(count, new ItemStack(Items.gold_nugget, 2), new ItemStack(Items.gold_nugget, 3));
        LotteryClientData.PoolSummary pool = new LotteryClientData.PoolSummary();
        pool.costItems.add(new NekoBigItemStack(new ItemStack(Items.gold_nugget, 2)));
        pool.costItems.add(new NekoBigItemStack(new ItemStack(Items.gold_nugget, 3)));
        int price = 5 * count;
        for (int balance = 0; balance <= price + 1; balance++) {
            NekoClientBalances.updateBalances(Collections.singletonMap(NEKO_ID, balance));
            for (int stock = 0; stock <= price + 1; stock++) {
                for (boolean online : new boolean[] { false, true }) {
                    NekoWallet wallet = new NekoWallet();
                    wallet.addCount(NEKO_ID, balance);
                    Machine machine = new Machine(stock, 100);
                    machine.online = online;
                    boolean enough = balance + (online ? stock : 0) >= price;
                    int available = online ? stock : 0;
                    check((pool.paymentIssue(count, id -> available) == null) == enough, "draw button agrees");
                    check(cost.canAfford(wallet, machine) == enough, "preflight uses accessible same-kind coins");
                    check(wallet.getCount(NEKO_ID) == balance && machine.calls == 0, "preflight is read-only");
                    check(cost.pay(wallet, machine) == enough, "settlement agrees with preflight");
                    int fromME = enough ? Math.max(0, price - balance) : 0;
                    int left = enough ? Math.max(0, balance - price) : balance;
                    check(wallet.getCount(NEKO_ID) == left, "wallet first");
                    check(machine.coins.get(Items.gold_nugget) == stock - fromME, "ME covers only the shortfall");
                    check(machine.coins.get(Items.diamond) == 100, "other coin untouched");
                    if (enough) check(machine.calls == (fromME > 0 ? 1 : 0), "one extraction per shortfall");
                }
            }
        }
    }

    private static void clientPricing() {
        LotteryClientData.PoolSummary pool = new LotteryClientData.PoolSummary();
        NekoClientBalances.updateBalances(Collections.singletonMap(NEKO_ID, Integer.MAX_VALUE - 1));
        pool.costItems.add(new NekoBigItemStack(new ItemStack(Items.gold_nugget, Integer.MAX_VALUE)));
        check(pool.paymentIssue(1, id -> 16) == null, "adding ME cannot wrap wallet balance");
        check("cost_too_large".equals(pool.paymentIssue(10, id -> 16)), "ten draws cannot wrap price");
        pool.costItems.add(new NekoBigItemStack(new ItemStack(Items.diamond, 1)));
        check(
            "insufficient_coins".equals(pool.paymentIssue(1, id -> NEKO_ID.equals(id) ? 16 : 0)),
            "ordinary coins cannot cover a shimmering charge");
        NekoClientBalances.updateBalances(Collections.emptyMap());
        check("me_limit".equals(pool.paymentIssue(1, id -> Integer.MAX_VALUE)), "reject excess refund slots");
    }

    private static void mixedCosts() {
        LotteryPayment cost = payment(
            1,
            new ItemStack(Items.gold_nugget, 5),
            new ItemStack(Items.diamond, 4),
            new ItemStack(Items.paper));
        NekoWallet wallet = new NekoWallet();
        wallet.addCount(NEKO_ID, 2);
        wallet.addCount(SHIMMERING_NEKO_ID, 1);
        Machine machine = new Machine(8, 7);
        check(!cost.canAfford(wallet, machine), "a physical ticket must be present locally");
        machine.ticket = new ItemStack(Items.paper, 2);
        check(cost.canAfford(wallet, machine), "two coin types and a ticket");
        machine.partialAt = 2;
        check(!cost.pay(wallet, machine) && machine.calls == 2, "partial second receipt must abort");
        check(machine.ticket.stackSize == 2, "failed extraction preserves tickets");
        unchanged(wallet, machine);

        machine.removeTicket = true;
        check(!cost.pay(wallet, machine), "ME callback removed the ticket during settlement");
        check(machine.ticket == null, "stale input snapshot must not restore a removed ticket");
        unchanged(wallet, machine);

        machine.removeTicket = false;
        machine.ticket = new ItemStack(Items.paper, 2);
        check(cost.pay(wallet, machine), "retry succeeds after the input is restored");
        check(wallet.getCount(NEKO_ID) == 0 && wallet.getCount(SHIMMERING_NEKO_ID) == 0, "both wallet balances spent");
        check(machine.coins.get(Items.gold_nugget) == 5 && machine.coins.get(Items.diamond) == 4, "both ME gaps paid");
        check(machine.ticket.stackSize == 1, "consume the ticket once");
    }

    private static void unchanged(NekoWallet wallet, Machine machine) {
        check(wallet.getCount(NEKO_ID) == 2 && wallet.getCount(SHIMMERING_NEKO_ID) == 1, "restore wallet");
        check(machine.coins.get(Items.gold_nugget) == 8 && machine.coins.get(Items.diamond) == 7, "restore ME");
    }

    private static final class Machine implements NekoTradeExecutor.InputSlotAccessor {

        final Map<Item, Integer> coins = new HashMap<>();
        ItemStack ticket;
        boolean online = true;
        boolean removeTicket;
        int calls;
        int partialAt;

        Machine(int normal, int shiny) {
            coins.put(Items.gold_nugget, normal);
            coins.put(Items.diamond, shiny);
        }

        @Override
        public ItemStack[] getCopyOfInputs() {
            return new ItemStack[] { ticket == null ? null : ticket.copy() };
        }

        @Override
        public void setInputs(ItemStack[] inputs) {
            ticket = inputs[0];
        }

        @Override
        public boolean canExtractFromME(ItemStack stack) {
            check(coins.containsKey(stack.getItem()), "only coins can be requested from ME");
            return online && coins.get(stack.getItem()) >= stack.stackSize;
        }

        @Override
        public ItemStack extractExactFromME(ItemStack stack) {
            if (!canExtractFromME(stack)) return null;
            ItemStack receipt = stack.copy();
            if (++calls == partialAt) receipt.stackSize--;
            coins.merge(stack.getItem(), -receipt.stackSize, Integer::sum);
            if (removeTicket) ticket = null;
            return receipt;
        }

        @Override
        public void refundME(ItemStack stack) {
            coins.merge(stack.getItem(), stack.stackSize, Integer::sum);
        }
    }
}

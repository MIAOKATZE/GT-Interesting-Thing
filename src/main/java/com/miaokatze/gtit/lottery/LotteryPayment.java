// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor.InputSlotAccessor;

/** One draw request. Only registered currencies can use the vending machine's ME uplink. */
final class LotteryPayment {

    // Same bound as ordinary trades if the uplink cannot take a refund back.
    static final int MAX_REFUND_SLOTS = 4096;
    private final Map<String, Integer> coins = new LinkedHashMap<>();
    private final List<NekoBigItemStack> items = new ArrayList<>();

    static LotteryPayment prepare(LotteryPool pool, int count) {
        if (pool == null || count < 1 || count > 10 || !pool.hasValidCosts()) return null;
        LotteryPayment payment = new LotteryPayment();
        try {
            for (NekoBigItemStack cost : pool.getCostItems()) {
                int total = Math.multiplyExact(cost.getStackSize(), count);
                String id = NekoCurrencyRegistrar.getNekoCurrencyId(cost.getBaseStack());
                if (id != null) {
                    payment.coins.merge(id, total, Math::addExact);
                } else {
                    payment.items.add(
                        new NekoBigItemStack(
                            total,
                            cost.getOreDict(),
                            cost.getBaseStack()
                                .copy()));
                }
            }
        } catch (ArithmeticException overflow) {
            return null;
        }
        return payment;
    }

    boolean needsWallet() {
        return !coins.isEmpty();
    }

    static int refundSlots(String currency, int amount) {
        if (amount <= 0) return 0;
        ItemStack coin = NekoCurrencyRegistrar.getItemStack(currency, 1);
        int limit = coin == null ? 0 : Math.min(64, coin.getMaxStackSize());
        return limit <= 0 ? MAX_REFUND_SLOTS + 1 : 1 + (amount - 1) / limit;
    }

    private ItemStack[] remainingInputs(InputSlotAccessor input) {
        if (input == null) return null;
        ItemStack[] copy = input.getCopyOfInputs();
        return NekoTradeExecutor.INSTANCE.removeItems(copy, items)
            .isEmpty() ? copy : null;
    }

    boolean canAfford(NekoWallet wallet, InputSlotAccessor input) {
        return settle(wallet, input, false);
    }

    boolean pay(NekoWallet wallet, InputSlotAccessor input) {
        return settle(wallet, input, true);
    }

    private boolean settle(NekoWallet wallet, InputSlotAccessor input, boolean commit) {
        if (needsWallet() && wallet == null) return false;
        ItemStack[] remaining = items.isEmpty() ? null : remainingInputs(input);
        if (!items.isEmpty() && remaining == null) return false;
        if (!needsWallet()) {
            if (commit && remaining != null) input.setInputs(remaining);
            return true;
        }

        Map<String, Integer> debits = new LinkedHashMap<>();
        List<ItemStack> requests = new ArrayList<>();
        int slotsLeft = MAX_REFUND_SLOTS;
        for (Map.Entry<String, Integer> cost : coins.entrySet()) {
            String id = cost.getKey();
            int fromWallet = Math.min(wallet.getCount(id), cost.getValue());
            if (fromWallet > 0) debits.put(id, fromWallet);
            int difference = cost.getValue() - fromWallet;
            if (difference == 0) continue;
            slotsLeft -= refundSlots(id, difference);
            if (slotsLeft < 0 || input == null) return false;
            ItemStack request = NekoCurrencyRegistrar.getItemStack(id, difference);
            if (!input.canExtractFromME(request)) return false;
            requests.add(request);
        }
        if (!commit) return true;

        List<ItemStack> receipts = new ArrayList<>();
        Map<String, Integer> paid = new LinkedHashMap<>();
        boolean complete = false;
        try {
            for (ItemStack request : requests) {
                ItemStack taken = input.extractExactFromME(request);
                // A partial receipt is still real stock. An ambiguous transfer has no receipt.
                if (taken == null || taken.stackSize <= 0) return false;
                receipts.add(taken);
                if (taken.stackSize != request.stackSize || !request.isItemEqual(taken)
                    || !ItemStack.areItemStackTagsEqual(request, taken)) return false;
            }
            // AE callbacks can change local inputs before the last receipt returns.
            if (!receipts.isEmpty() && remaining != null) {
                remaining = remainingInputs(input);
                if (remaining == null) return false;
            }
            for (Map.Entry<String, Integer> debit : debits.entrySet()) {
                if (!wallet.tryDeduct(debit.getKey(), debit.getValue())) return false;
                paid.put(debit.getKey(), debit.getValue());
            }
            if (remaining != null) input.setInputs(remaining);
            complete = true;
            return true;
        } finally {
            if (!complete) {
                paid.forEach(wallet::addCount);
                for (ItemStack receipt : receipts) input.refundME(receipt);
            }
        }
    }
}

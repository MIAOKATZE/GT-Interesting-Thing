// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.mage;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketElementStore;
import com.miaokatze.gtit.common.items.pocket.PocketMageModes;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;

public final class PocketCoinChargeDriver {

    private PocketCoinChargeDriver() {}

    public static int tick(NBTTagCompound root, CoinHolder[] holders, CoinGate gate) {
        if (!PocketUpgradeSwitches.isActive(root, PocketUpgradeType.MAGE) || !PocketMageModes.coinOn(root)) {
            return 0;
        }
        if (root == null || gate == null || holders == null || holders.length == 0) {
            return 0;
        }
        final PocketElementStore elem = PocketElementStore.attach(root);
        if (!elem.tickDue(PocketConstants.ELEMENT_TICK_COIN)) {
            return 0;
        }
        return chargeAndArm(elem, holders, gate);
    }

    static int chargeAndArm(PocketElementStore elem, CoinHolder[] holders, CoinGate gate) {
        for (CoinHolder holder : holders) {
            if (holder == null) continue;
            for (int slot = 0; slot < holder.slots(); slot++) {
                ItemStack stack = holder.stackAt(slot);
                if (stack == null || stack.stackSize <= 0) continue;
                int value = gate.valueOf(stack);
                if (value <= 0) continue;

                // A full reserve rejects the whole first coin. Never charge a second, cheaper coin instead.
                Map<String, Integer> candidate = candidateFor(value);
                boolean accepts = elem.canAcceptAll(candidate);
                if (accepts && holder.consumeOne(slot) <= 0) return 0;
                if (accepts) elem.putAll(candidate);
                elem.armTick(PocketConstants.ELEMENT_TICK_COIN, PocketConstants.MAGE_SECOND_INTERVAL_TICKS);
                return accepts ? 1 : 0;
            }
        }
        return 0;
    }

    public static Map<String, Integer> candidateFor(int value) {
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (value <= 0) {
            return out;
        }
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            out.put(tag, value);
        }
        return out;
    }
}

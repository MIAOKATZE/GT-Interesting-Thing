// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.mage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketElementStore;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;

public final class PocketWandChargeDriver {

    private PocketWandChargeDriver() {}

    public static int tick(NBTTagCompound root, ItemStack[] candidates, WandVisGate gate) {
        if (!PocketUpgradeSwitches.isActive(root, PocketUpgradeType.MAGE)) {
            return 0;
        }
        if (root == null || gate == null || candidates == null || candidates.length == 0) {
            return 0;
        }
        final PocketElementStore elem = PocketElementStore.attach(root);
        return due(elem) ? chargeAndArm(elem, candidates, gate) : 0;
    }

    static boolean due(PocketElementStore elem) {
        return elem.total() > 0 && elem.tickDue(PocketConstants.ELEMENT_TICK_WAND);
    }

    static int chargeAndArm(PocketElementStore elem, ItemStack[] candidates, WandVisGate gate) {
        final int moved = chargeOnce(elem, candidates, gate);
        if (moved > 0 || elem.total() > 0) {
            elem.armTick(PocketConstants.ELEMENT_TICK_WAND, PocketConstants.MAGE_WAND_INTERVAL_TICKS);
        }
        return moved;
    }

    public static int chargeOnce(PocketElementStore elem, ItemStack[] candidates, WandVisGate gate) {
        if (elem == null || gate == null || candidates == null) {
            return 0;
        }
        int movedTotal = 0;
        for (ItemStack wand : candidates) {
            if (wand == null) {
                continue;
            }
            int batch = 0;
            for (String tag : PocketConstants.PRIMAL_TAGS) {
                final int stock = elem.get(tag);
                if (stock <= 0) {
                    continue;
                }
                final int want = Math.min(PocketConstants.MAGE_WAND_MAX_POINTS_PER_BATCH, stock);
                final int landed = gate.chargeWandVis(wand, tag, want);
                if (landed <= 0) {
                    continue;
                }
                movedTotal += elem.extract(tag, Math.min(landed, want));
                batch += landed;
            }
            if (batch > 0) {
                return movedTotal;
            }
        }
        return movedTotal;
    }

    static ItemStack[] candidatesOf(EntityPlayer player) {
        final ItemStack[] held = player.inventory.mainInventory;
        final int size = held == null ? 0 : held.length;
        final ItemStack[] out = new ItemStack[size == 0 ? 1 : size];
        if (size == 0) {
            return out;
        }
        final int current = player.inventory.currentItem;
        final int first = current >= 0 && current < size ? current : -1;
        int at = 0;
        if (first >= 0) {
            out[at++] = held[first];
        }
        for (int slot = 0; slot < size; slot++) {
            if (slot == first) {
                continue;
            }
            out[at++] = held[slot];
        }
        return out;
    }
}

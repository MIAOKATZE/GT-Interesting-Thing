// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.utils.item.InvWrapper;
import com.cleanroommc.modularui.utils.item.ItemHandlerHelper;
import com.cleanroommc.modularui.utils.item.RangedWrapper;

/** Shared player delivery for pocket transfers, returned containers and crystal output. */
public final class PocketItemExit {

    private PocketItemExit() {}

    /** The caller splits oversized stacks before returning non-consumable items. */
    public static boolean giveOrDrop(EntityPlayer player, ItemStack stack) {
        if (player == null || stack == null || stack.stackSize <= 0) return false;
        giveIntoInventory(player, stack);
        if (stack.stackSize > 0) player.entityDropItem(stack, 0);
        return true;
    }

    /** Returns the accepted count and leaves the unaccepted items in the caller's stack. */
    public static int giveIntoInventory(EntityPlayer player, ItemStack stack) {
        if (player == null || stack == null || stack.stackSize <= 0) return 0;
        int before = stack.stackSize;
        if (player.capabilities != null && player.capabilities.isCreativeMode) {
            // Vanilla reports success and destroys overflow in creative. Keep the source detached because
            // InvWrapper may put the passed stack directly into an empty slot.
            var main = new RangedWrapper(new InvWrapper(player.inventory), 0, player.inventory.mainInventory.length);
            ItemStack rest = ItemHandlerHelper.insertItemStacked(main, stack.copy(), false);
            stack.stackSize = rest == null ? 0 : rest.stackSize;
            return before - stack.stackSize;
        }
        boolean accepted = player.inventory.addItemStackToInventory(stack);
        int moved = PocketRuntimeSession.movedByVanillaContract(accepted, before, stack.stackSize);
        stack.stackSize = before - moved;
        return moved;
    }
}

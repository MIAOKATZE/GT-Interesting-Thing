// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** A per-open write token follows native stack copies. A new token revokes the previous writer. */
public final class PocketCarrierIdentity {

    static final String KEY = "gtitPocketSession";
    private final Item item;
    private final ItemStack untagged;
    private final String token;

    private PocketCarrierIdentity(ItemStack stack, String token) {
        item = stack == null ? null : stack.getItem();
        untagged = token.isEmpty() ? stack : null;
        this.token = token;
    }

    public static PocketCarrierIdentity capture(ItemStack stack, boolean server) {
        NBTTagCompound root = stack == null ? null : stack.getTagCompound();
        if (server && stack != null) {
            if (stack.stackSize != 1 || !PocketInventory.supportsFormat(root))
                throw new IllegalStateException("Invalid or unsupported pocket carrier");
            if (root == null) {
                root = new NBTTagCompound();
                stack.setTagCompound(root);
            }
            root.setString(
                KEY,
                UUID.randomUUID()
                    .toString());
        }
        return new PocketCarrierIdentity(stack, root == null ? "" : root.getString(KEY));
    }

    String token() {
        return token;
    }

    public boolean matches(ItemStack candidate) {
        if (candidate == null || candidate.stackSize != 1 || item == null || item != candidate.getItem()) return false;
        if (token.isEmpty()) return candidate == untagged;
        NBTTagCompound root = candidate.getTagCompound();
        return root != null && token.equals(root.getString(KEY));
    }

    /** A stale reference supplied by the opening panel is never evidence of current ownership. */
    Resolution resolve(EntityPlayer owner) {
        if (owner == null || owner.inventory == null) return Resolution.ABSENT;
        return locate(
            null,
            owner.inventory.getItemStack(),
            owner.inventory.mainInventory,
            PocketWornTapHandler.safeBaubles(owner));
    }

    /** Stop at the second distinct candidate. No set allocation on the driver and slot access paths. */
    public Resolution locate(ItemStack direct, ItemStack cursor, ItemStack[] inventory, IInventory baubles) {
        ItemStack found = matches(direct) ? direct : null;
        if (matches(cursor)) {
            if (found != null && found != cursor) return Resolution.AMBIGUOUS;
            found = cursor;
        }
        boolean held = false;
        if (inventory != null) {
            for (ItemStack stack : inventory) {
                if (!matches(stack)) continue;
                if (found != null && found != stack) return Resolution.AMBIGUOUS;
                found = stack;
                held = true;
            }
        }
        if (baubles != null) {
            int size = baubles.getSizeInventory();
            for (int i = 0; i < size; i++) {
                ItemStack stack = baubles.getStackInSlot(i);
                if (!matches(stack)) continue;
                if (found != null && found != stack) return Resolution.AMBIGUOUS;
                found = stack;
                held = true;
            }
        }
        return found == null ? Resolution.ABSENT : new Resolution(found, false, held);
    }

    public static final class Resolution {

        static final Resolution ABSENT = new Resolution(null, false, false);
        static final Resolution AMBIGUOUS = new Resolution(null, true, false);
        public final ItemStack carrier;
        public final boolean ambiguous;
        public final boolean held;

        private Resolution(ItemStack carrier, boolean ambiguous, boolean held) {
            this.carrier = carrier;
            this.ambiguous = ambiguous;
            this.held = held;
        }
    }
}

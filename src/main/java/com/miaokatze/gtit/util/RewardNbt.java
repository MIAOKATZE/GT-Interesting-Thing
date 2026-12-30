// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.util;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Strict optional reward fields: missing legacy fields are valid; malformed existing fields are not defaults. */
public final class RewardNbt {

    private RewardNbt() {}

    public static void optionalType(NBTTagCompound nbt, String key, int type) {
        if (nbt.hasKey(key) && !nbt.hasKey(key, type))
            throw new IllegalArgumentException("Invalid reward NBT type: " + key);
    }

    public static NBTTagList list(NBTTagCompound nbt, String key, int elementType) {
        optionalType(nbt, key, 9);
        NBTTagList decoded = nbt.getTagList(key, elementType);
        // Vanilla returns a NEW EMPTY list on an element-type mismatch, even when hasKey(key, 9) is true.
        // Compare the raw count so empty native lists (whose element type is 0) remain backward compatible.
        if (nbt.hasKey(key) && ((NBTTagList) nbt.getTag(key)).tagCount() != decoded.tagCount())
            throw new IllegalArgumentException("Invalid reward NBT list element type: " + key);
        return decoded;
    }

    /** Only legacy mail lacks a GTIT quantity. Vanilla narrows Count to a byte, even for GT's int stacks. */
    public static ItemStack readItem(NBTTagCompound item, String countKey) {
        optionalType(item, "id", 2);
        optionalType(item, "Damage", 2);
        optionalType(item, "tag", 10);
        long count;
        if (countKey != null) {
            // The native Count is redundant and may already have wrapped. Never infer a missing ledger amount.
            optionalType(item, countKey, 3);
            count = item.getInteger(countKey);
        } else {
            if (!item.hasKey("Count", 1) && !item.hasKey("Count", 2)
                && !item.hasKey("Count", 3)
                && !item.hasKey("Count", 4)) throw new IllegalArgumentException("Invalid legacy reward Count type");
            count = item.getLong("Count");
        }
        if (count <= 0 || count > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid saved reward quantity: " + count);
        ItemStack stack = ItemStack.loadItemStackFromNBT(item);
        if (stack == null) throw new IllegalArgumentException("Saved reward item is unavailable");
        stack.stackSize = (int) count;
        return stack;
    }
}

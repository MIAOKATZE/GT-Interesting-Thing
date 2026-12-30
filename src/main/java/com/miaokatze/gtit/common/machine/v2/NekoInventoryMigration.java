// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.machine.v2;

import net.minecraft.nbt.NBTTagCompound;

/** Append capacity, never let ItemStackHandler.deserializeNBT resize an old eight/sixteen-slot save back down. */
public final class NekoInventoryMigration {

    private NekoInventoryMigration() {}

    public static NBTTagCompound expand(NBTTagCompound old, int minimum) {
        NBTTagCompound copy = (NBTTagCompound) old.copy();
        copy.setInteger("Size", Math.max(minimum, copy.getInteger("Size")));
        return copy;
    }

    public static int inputIndex(int external) {
        if (external >= 0 && external < 8) return external;
        if (external >= 108 && external < 132) return external - 100;
        return -1;
    }

    public static int outputIndex(int external) {
        return external >= 8 && external < 108 ? external - 8 : -1;
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class PocketMageModes {

    private PocketMageModes() {}

    public static boolean crystalOn(NBTTagCompound root) {
        return on(root, PocketConstants.MAGE_MODE_CRYSTAL);
    }

    public static boolean crystalOn(ItemStack carrier) {
        return crystalOn(carrier == null ? null : carrier.getTagCompound());
    }

    public static boolean coinOn(NBTTagCompound root) {
        return on(root, PocketConstants.MAGE_MODE_COIN);
    }

    public static boolean transmuteOn(NBTTagCompound root) {
        return on(root, PocketConstants.MAGE_MODE_TRANSMUTE);
    }

    public static boolean on(NBTTagCompound root, int bit) {
        return PocketElementStore.attach(root)
            .modeOn(bit);
    }

    public static boolean write(NBTTagCompound root, int bit, boolean wantOn) {
        return root != null && PocketInventory.supportsFormat(root)
            && PocketElementStore.attach(root)
                .setMode(bit, wantOn);
    }

    public static boolean masterOnRecord(ItemStack carrier) {
        return PocketUpgrades.hasUpgrade(carrier, PocketUpgradeType.MAGE);
    }
}

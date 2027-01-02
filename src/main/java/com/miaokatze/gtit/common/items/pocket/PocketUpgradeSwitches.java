// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class PocketUpgradeSwitches {

    private PocketUpgradeSwitches() {}

    private static int disabledMask(NBTTagCompound root) {
        return root == null ? 0 : root.getByte(PocketConstants.UPGRADES_OFF_KEY) & 0xFF;
    }

    public static int activeMask(NBTTagCompound root) {
        int installed = PocketUpgrades.installedMask(root);
        return installed == 0 ? 0 : installed & ~disabledMask(root);
    }

    public static boolean isOff(ItemStack stack, PocketUpgradeType type) {
        return isOff(stack == null ? null : stack.getTagCompound(), type);
    }

    public static boolean isOff(NBTTagCompound root, PocketUpgradeType type) {
        return (disabledMask(root) & PocketUpgrades.bit(type)) != 0;
    }

    public static boolean isActive(ItemStack stack, PocketUpgradeType type) {
        return isActive(stack == null ? null : stack.getTagCompound(), type);
    }

    public static boolean isActive(NBTTagCompound root, PocketUpgradeType type) {
        return (activeMask(root) & PocketUpgrades.bit(type)) != 0;
    }

    public static boolean anyActive(ItemStack stack) {
        return anyActive(stack == null ? null : stack.getTagCompound());
    }

    public static boolean anyActive(NBTTagCompound root) {
        return activeMask(root) != 0;
    }

    public static boolean setOff(NBTTagCompound root, PocketUpgradeType type, boolean off) {
        if (root == null || !PocketInventory.supportsFormat(root)) return false;
        int current = disabledMask(root);
        int bit = PocketUpgrades.bit(type);
        int next = off ? current | bit : current & ~bit;
        if (next == current) return false;
        if (next == 0) root.removeTag(PocketConstants.UPGRADES_OFF_KEY);
        else root.setByte(PocketConstants.UPGRADES_OFF_KEY, (byte) next);
        return true;
    }
}

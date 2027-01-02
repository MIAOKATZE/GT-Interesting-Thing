// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class PocketUpgrades {

    private PocketUpgrades() {}

    static int bit(PocketUpgradeType type) {
        return 1 << type.ordinal();
    }

    /** Bit positions are the persisted ordinals. Preserve unrecognised high bits on every change. */
    public static int installedMask(NBTTagCompound root) {
        return root == null ? 0 : root.getByte(PocketConstants.UPGRADES_KEY) & 0xFF;
    }

    public static boolean hasUpgrade(ItemStack stack, PocketUpgradeType type) {
        return hasUpgrade(stack == null ? null : stack.getTagCompound(), type);
    }

    public static boolean hasUpgrade(NBTTagCompound root, PocketUpgradeType type) {
        return (installedMask(root) & bit(type)) != 0;
    }

    public static int stackUpgradeCount(ItemStack carrier) {
        return stackUpgradeCount(carrier == null ? null : carrier.getTagCompound());
    }

    public static int capacityUpgradeCount(ItemStack carrier) {
        return capacityUpgradeCount(carrier == null ? null : carrier.getTagCompound());
    }

    public static int stackUpgradeCount(NBTTagCompound root) {
        return count(
            root,
            PocketUpgradeType.STACK,
            PocketConstants.STACK_UPGRADE_COUNT_KEY,
            PocketConstants.STACK_UPGRADE_MAX_COUNT,
            1);
    }

    public static int capacityUpgradeCount(NBTTagCompound root) {
        // Older capacity modules already supplied the maximum capacity with a single flag.
        return count(
            root,
            PocketUpgradeType.CAPACITY,
            PocketConstants.CAPACITY_UPGRADE_COUNT_KEY,
            PocketConstants.CAPACITY_UPGRADE_MAX_COUNT,
            PocketConstants.CAPACITY_UPGRADE_MAX_COUNT);
    }

    private static int count(NBTTagCompound root, PocketUpgradeType type, String key, int maximum, int legacy) {
        if (!hasUpgrade(root, type)) return 0;
        return root.hasKey(key) ? Math.max(1, Math.min(maximum, root.getInteger(key))) : legacy;
    }

    public static void installCapacityCount(ItemStack carrier, int count) {
        installCount(
            carrier,
            count,
            capacityUpgradeCount(carrier),
            PocketUpgradeType.CAPACITY,
            PocketConstants.CAPACITY_UPGRADE_COUNT_KEY,
            PocketConstants.CAPACITY_UPGRADE_MAX_COUNT);
    }

    public static void installStackCount(ItemStack carrier, int count) {
        installCount(
            carrier,
            count,
            stackUpgradeCount(carrier),
            PocketUpgradeType.STACK,
            PocketConstants.STACK_UPGRADE_COUNT_KEY,
            PocketConstants.STACK_UPGRADE_MAX_COUNT);
    }

    private static void installCount(ItemStack carrier, int count, int prior, PocketUpgradeType type, String key,
        int maximum) {
        int next = Math.min(count, maximum);
        if (carrier == null || next <= prior || !PocketInventory.supportsFormat(carrier.getTagCompound())) return;
        install(carrier, type);
        carrier.getTagCompound()
            .setInteger(key, next);
    }

    public static void install(ItemStack stack, PocketUpgradeType type) {
        if (stack == null) return;
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        install(stack.getTagCompound(), type);
    }

    public static void install(NBTTagCompound root, PocketUpgradeType type) {
        if (root == null || !PocketInventory.supportsFormat(root)) return;
        int installed = installedMask(root);
        if ((installed & bit(type)) != 0) return;
        root.setByte(PocketConstants.UPGRADES_KEY, (byte) (installed | bit(type)));
        if (type == PocketUpgradeType.CHANNEL_PERSIST) PocketUpgradeSwitches.setOff(root, type, true);
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;

public final class PocketUpgradeGuards {

    private static final int TAG_COMPOUND = 10;
    private static final int TAG_LIST = 9;

    private PocketUpgradeGuards() {}

    public enum Reason {
        ALLOW,

        CAPACITY_OVER_OFF_LIMIT,

        STACK_OVER_OFF_LIMIT
    }

    public static final class OffVerdict {

        private final Reason reason;
        private final int overOffLimitStacks;
        private final int stacksOverBase;
        private final int essenceTagsOverBase;
        private final boolean storageScanned;

        OffVerdict(Reason reason, int overOffLimitStacks, int stacksOverBase, int essenceTagsOverBase,
            boolean storageScanned) {
            this.reason = reason;
            this.overOffLimitStacks = overOffLimitStacks;
            this.stacksOverBase = stacksOverBase;
            this.essenceTagsOverBase = essenceTagsOverBase;
            this.storageScanned = storageScanned;
        }

        public boolean allowed() {
            return reason == Reason.ALLOW;
        }

        public Reason reason() {
            return reason;
        }

        public int overOffLimitStacks() {
            return overOffLimitStacks;
        }

        public int stacksOverBase() {
            return stacksOverBase;
        }

        public int essenceTagsOverBase() {
            return essenceTagsOverBase;
        }

        public boolean storageScanned() {
            return storageScanned;
        }
    }

    public static OffVerdict canTurnOff(PocketUpgradeType type, PocketInventory inv, ItemStack carrier) {
        return canTurnOff(type, inv, carrier, null);
    }

    public static OffVerdict canTurnOff(PocketUpgradeType type, PocketInventory inv, ItemStack carrier,
        ItemStack cursor) {
        switch (type) {
            case CAPACITY:
                return capacityVerdict(inv, carrier);
            case STACK:
                return stackVerdict(inv, carrier, cursor);
            default:
                return new OffVerdict(Reason.ALLOW, 0, -1, -1, false);
        }
    }

    private static OffVerdict capacityVerdict(PocketInventory inv, ItemStack carrier) {
        final long offLimit = PocketConstants.fluidTankCapacityMl(false);
        long worst;
        if (inv != null) {
            worst = 0L;
            for (int tank = 0; tank < PocketInventory.FLUID_TANK_COUNT; tank++) {
                worst = Math.max(worst, inv.tankTruthAt(tank));
                if (worst > offLimit) break;
            }
        } else {
            worst = rootTruth(carrier == null ? null : carrier.getTagCompound());
        }
        return new OffVerdict(
            worst > offLimit ? Reason.CAPACITY_OVER_OFF_LIMIT : Reason.ALLOW,
            0,
            -1,
            essenceTagsOverBase(inv, carrier),
            false);
    }

    private static long rootTruth(NBTTagCompound root) {
        if (root == null || !root.hasKey(PocketConstants.FLUID_BAR)) {
            return 0L;
        }
        if (root.hasKey(PocketConstants.FLUID_BAR, TAG_LIST)) {
            long worst = 0L;
            final NBTTagList list = root.getTagList(PocketConstants.FLUID_BAR, TAG_COMPOUND);
            for (int i = 0; i < list.tagCount(); i++) {
                worst = Math.max(worst, truthOf(list.getCompoundTagAt(i)));
            }
            return worst;
        }
        if (root.hasKey(PocketConstants.FLUID_BAR, TAG_COMPOUND)) {
            return truthOf(root.getCompoundTag(PocketConstants.FLUID_BAR));
        }
        return 0L;
    }

    private static long truthOf(NBTTagCompound entry) {
        if (entry.getString(PocketConstants.FLUID_BAR_FLUID_NAME)
            .isEmpty()) {
            return 0L;
        }
        final long head = Math.max(0, entry.getInteger(PocketConstants.FLUID_BAR_AMOUNT));
        return entry.hasKey(PocketConstants.FLUID_BAR_AMOUNT_L)
            ? Math.max(head, entry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L))
            : head;
    }

    private static OffVerdict stackVerdict(PocketInventory inv, ItemStack carrier, ItemStack cursor) {
        int over = overOffLimitCount(cursor);
        int overBase = -1;
        if (inv != null) {
            overBase = cursor != null && cursor.stackSize > PocketConstants.STORAGE_SLOT_LIMIT_BASE ? 1 : 0;
            final ItemStackHandler storage = inv.storage();
            for (int slot = 0; slot < storage.getSlots(); slot++) {
                ItemStack stack = storage.getStackInSlot(slot);
                if (stack == null || stack.getItem() == null) continue;
                over += overOffLimitCount(stack);
                if (stack.stackSize > PocketConstants.STORAGE_SLOT_LIMIT_BASE) overBase++;
            }
        }
        // Stored essentia retains the installed capacity, even when item stacking is disabled.
        return new OffVerdict(
            over > 0 ? Reason.STACK_OVER_OFF_LIMIT : Reason.ALLOW,
            over,
            overBase,
            essenceTagsOverBase(inv, carrier),
            inv != null);
    }

    private static int overOffLimitCount(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize <= 0) {
            return 0;
        }
        return stack.stackSize > PocketInventory.effectiveStorageLimit(false, stack) ? 1 : 0;
    }

    private static int essenceTagsOverBase(PocketInventory inv, ItemStack carrier) {
        final int base = PocketConstants.ESSENCE_CAP_PER_TAG;
        int hits = 0;
        if (inv != null && inv.essence() != null) {
            for (Map.Entry<String, Integer> entry : inv.essence()
                .snapshot()
                .entrySet()) {
                if (entry.getValue() != null && entry.getValue() > base) {
                    hits++;
                }
            }
            return hits;
        }
        final NBTTagCompound root = carrier == null ? null : carrier.getTagCompound();
        if (root == null || !root.hasKey(PocketConstants.ESSENCE)) {
            return 0;
        }
        final NBTTagList list = root.getCompoundTag(PocketConstants.ESSENCE)
            .getTagList(PocketConstants.ASPECTS, TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            if (list.getCompoundTagAt(i)
                .getShort(PocketConstants.ASPECT_AMOUNT) > base) {
                hits++;
            }
        }
        return hits;
    }
}

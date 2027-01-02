// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketConstants.BIND_SLOT;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.BOUND_CELLS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.DISTILL_INPUT_SLOTS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ELEMENTS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_DIM;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_ID;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_MODE;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_SLOT;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_X;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_Y;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ENTRY_Z;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ESSENCE;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ESSENCE_CELL_ORDER;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTERS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_BAR;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_BAR_AMOUNT;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_BAR_AMOUNT_L;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_BAR_FLUID_NAME;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_BAR_TANK;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FLUID_INTERACTION_SLOTS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.ITEM_CONTENTS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.UPGRADE_SLOT_GROUP;
import static com.miaokatze.gtit.common.items.pocket.PocketInventory.readList;
import static com.miaokatze.gtit.common.items.pocket.PocketInventory.requireTagType;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;

/**
 * Unversioned carriers are decoded in place, without touching the source. The next successful
 * publication uses MUI2's sparse item groups and Forge fluid entries with an exact long amount.
 * Keep the public root keys so passive readers and the capacity guard see the same snapshot.
 */
final class PocketStorageCodec {

    static final String VERSION = "gtitPocketStorageVersion";
    static final int CURRENT = 1;

    private static final Set<String> OWNED = new HashSet<>(
        Arrays.asList(
            VERSION,
            ITEM_CONTENTS,
            FLUID_INTERACTION_SLOTS,
            DISTILL_INPUT_SLOTS,
            BIND_SLOT,
            UPGRADE_SLOT_GROUP,
            FLUID_BAR,
            ESSENCE,
            ESSENCE_CELL_ORDER,
            ELEMENTS,
            BOUND_CELLS,
            FILTERS));

    /** Only opaque extensions are retained. There is no second, stale copy of the inventory. */
    private final Map<String, NBTTagCompound> extensions = new HashMap<>();

    static boolean supports(NBTTagCompound root) {
        return root == null || !root.hasKey(VERSION) || root.hasKey(VERSION, 3) && root.getInteger(VERSION) == CURRENT;
    }

    static void checkVersion(NBTTagCompound root) {
        if (!supports(root)) throw invalid(VERSION);
    }

    private static IllegalStateException invalid(String field) {
        return new IllegalStateException("Unreadable pocket data at " + field + "; original NBT retained");
    }

    /** Copy all carrier state outside this codec, including outstanding AE receipts. */
    static NBTTagCompound prepare(NBTTagCompound root) {
        checkVersion(root);
        NBTTagCompound target = new NBTTagCompound();
        if (root != null) copyExcept(root, target, OWNED);
        return target;
    }

    private static void copyExcept(NBTTagCompound source, NBTTagCompound target, Set<String> excluded) {
        for (Object key : source.func_150296_c()) {
            String name = (String) key;
            if (!excluded.contains(name)) target.setTag(
                name,
                source.getTag(name)
                    .copy());
        }
    }

    private void remember(String path, NBTTagCompound source, String... fields) {
        // Most entries have no extensions. Allocate a sidecar only for keys we cannot interpret.
        List<String> known = Arrays.asList(fields);
        for (Object raw : source.func_150296_c()) {
            String name = (String) raw;
            if (!known.contains(name)) extensions.computeIfAbsent(path, ignored -> new NBTTagCompound())
                .setTag(
                    name,
                    source.getTag(name)
                        .copy());
        }
    }

    private void extend(String path, NBTTagCompound target) {
        NBTTagCompound extras = extensions.get(path);
        if (extras != null) copyExcept(extras, target, Collections.emptySet());
    }

    void load(PocketInventory inventory, NBTTagCompound root, PocketTank[] tanks) {
        boolean legacy = !root.hasKey(VERSION);
        inventory.beginStorageRawRewrite();
        try {
            readGroup(root, ITEM_CONTENTS, inventory.storage(), legacy);
            readGroup(root, FLUID_INTERACTION_SLOTS, inventory.fluidInteraction(), legacy);
            readGroup(root, DISTILL_INPUT_SLOTS, inventory.distillInput(), legacy);
            readGroup(root, BIND_SLOT, inventory.bindSlot(), legacy);
            readGroup(root, UPGRADE_SLOT_GROUP, inventory.upgradeGroup(), legacy);
        } finally {
            inventory.endStorageRawRewrite();
        }
        if (legacy && root.hasKey(FLUID_BAR, 10)) {
            readTank(root.getCompoundTag(FLUID_BAR), tanks, true);
        } else {
            NBTTagList fluids = readList(root, FLUID_BAR, 10);
            for (int i = 0; i < fluids.tagCount(); i++) readTank(fluids.getCompoundTagAt(i), tanks, legacy);
        }
    }

    private void readGroup(NBTTagCompound root, String key, ItemStackHandler group, boolean legacy) {
        if (!root.hasKey(key)) return;
        requireTagType(root, key, 10);
        NBTTagCompound saved = root.getCompoundTag(key);
        requireTagType(saved, "Size", 3);
        // Very old handlers used Size as a hint. Current-format writers know the fixed capacity.
        if (!legacy && saved.hasKey("Size") && saved.getInteger("Size") != group.getSlots())
            throw invalid(key + ".Size");
        if (!legacy && !saved.hasKey("Items")) throw invalid(key + ".Items");
        remember(key, saved, "Size", "Items");
        NBTTagList items = readList(saved, "Items", 10);
        for (int i = 0; i < items.tagCount(); i++) {
            NBTTagCompound entry = items.getCompoundTagAt(i);
            int slot = entry.getInteger("Slot");
            if (!entry.hasKey("Slot", 3) || slot < 0 || slot >= group.getSlots() || group.getStackInSlot(slot) != null)
                throw invalid(key + ".Slot " + slot);
            String path = key + "/" + slot;
            if (!entry.hasKey("Count", 3) && !(legacy && entry.hasKey("Count", 1))) throw invalid(path + ".Count");
            if (!entry.hasKey("id", 2) && !(legacy && entry.hasKey("id", 3))) throw invalid(path + ".id");
            requireTagType(entry, "tag", 10);
            if (entry.hasKey("Damage") && !entry.hasKey("Damage", 2) && !(legacy && entry.hasKey("Damage", 3)))
                throw invalid(path + ".Damage");
            // Vanilla retains the reference to "tag" and decodes Count as byte even for int input.
            ItemStack stack = ItemStack.loadItemStackFromNBT((NBTTagCompound) entry.copy());
            if (stack == null || Item.getIdFromItem(stack.getItem()) != entry.getInteger("id")
                || entry.getInteger("Damage") < 0
                || entry.getInteger("Damage") > Short.MAX_VALUE) throw invalid(path);
            stack.stackSize = entry.getInteger("Count");
            if (stack.stackSize <= 0) throw invalid(path + ".Count");
            remember(path, entry, "Slot", "id", "Count", "Damage", "tag");
            group.setStackInSlot(slot, stack);
        }
    }

    private void readTank(NBTTagCompound entry, PocketTank[] tanks, boolean legacy) {
        requireTagType(entry, FLUID_BAR_TANK, 3);
        requireTagType(entry, FLUID_BAR_AMOUNT_L, 4);
        requireTagType(entry, "Tag", 10);
        int index = entry.getInteger(FLUID_BAR_TANK);
        if (!PocketInventory.isValidTank(index) || tanks[index].balance() != 0) throw invalid(FLUID_BAR + "/" + index);
        if (!entry.hasKey(FLUID_BAR_AMOUNT, 3)
            || !legacy && (!entry.hasKey(FLUID_BAR_AMOUNT_L) || !entry.hasKey(FLUID_BAR_TANK)))
            throw invalid(FLUID_BAR_AMOUNT);
        FluidStack sample = FluidStack.loadFluidStackFromNBT((NBTTagCompound) entry.copy());
        if (sample == null || sample.amount <= 0) throw invalid(FLUID_BAR_FLUID_NAME);
        long amount = entry.hasKey(FLUID_BAR_AMOUNT_L) ? entry.getLong(FLUID_BAR_AMOUNT_L) : sample.amount;
        if (amount < sample.amount || !legacy && sample.amount != Math.min(amount, Integer.MAX_VALUE))
            throw invalid(FLUID_BAR_AMOUNT_L);
        remember(
            FLUID_BAR + "/" + index,
            entry,
            FLUID_BAR_TANK,
            FLUID_BAR_AMOUNT,
            FLUID_BAR_AMOUNT_L,
            FLUID_BAR_FLUID_NAME,
            "Tag");
        tanks[index].restore(sample, amount);
    }

    PocketCellBindings readBindings(NBTTagCompound root) {
        NBTTagList entries = readList(root, BOUND_CELLS, 10);
        PocketCellBindings bindings = PocketCellBindings.readFrom(root);
        if (entries.tagCount() != bindings.entries()
            .size()) throw invalid(BOUND_CELLS);
        for (int i = 0; i < entries.tagCount(); i++) {
            NBTTagCompound entry = entries.getCompoundTagAt(i);
            requireTagType(entry, ENTRY_MODE, 1);
            for (String coordinate : Arrays.asList(ENTRY_DIM, ENTRY_X, ENTRY_Y, ENTRY_Z, ENTRY_SLOT))
                requireTagType(entry, coordinate, 3);
            remember(
                BOUND_CELLS + "/" + entry.getString(ENTRY_ID),
                entry,
                ENTRY_ID,
                ENTRY_MODE,
                ENTRY_DIM,
                ENTRY_X,
                ENTRY_Y,
                ENTRY_Z,
                ENTRY_SLOT);
        }
        return bindings;
    }

    /** Finish every fallible encoding step before replacing even one tag on a caller-owned root. */
    void publish(PocketInventory inventory, PocketTank[] tanks, NBTTagCompound root) {
        checkVersion(root);
        NBTTagCompound staged = new NBTTagCompound();
        writeGroup(staged, ITEM_CONTENTS, inventory.storage());
        writeGroup(staged, FLUID_INTERACTION_SLOTS, inventory.fluidInteraction());
        writeGroup(staged, DISTILL_INPUT_SLOTS, inventory.distillInput());
        writeGroup(staged, BIND_SLOT, inventory.bindSlot());
        writeGroup(staged, UPGRADE_SLOT_GROUP, inventory.upgradeGroup());
        NBTTagList fluids = new NBTTagList();
        for (int i = 0; i < tanks.length; i++) {
            FluidStack sample = tanks[i].sample();
            if (sample == null) continue;
            NBTTagCompound entry = sample.writeToNBT(new NBTTagCompound());
            entry.setInteger(FLUID_BAR_TANK, i);
            entry.setLong(FLUID_BAR_AMOUNT_L, tanks[i].balance());
            extend(FLUID_BAR + "/" + i, entry);
            fluids.appendTag(entry);
        }
        if (fluids.tagCount() > 0) staged.setTag(FLUID_BAR, fluids);
        inventory.essence()
            .writeTo(staged);
        inventory.elements()
            .writeTo(staged);
        inventory.bindings()
            .writeTo(staged);
        inventory.filters()
            .writeTo(staged);
        if (!extensions.isEmpty()) {
            NBTTagList cells = staged.getTagList(BOUND_CELLS, 10);
            for (int i = 0; i < cells.tagCount(); i++) {
                NBTTagCompound entry = cells.getCompoundTagAt(i);
                extend(BOUND_CELLS + "/" + entry.getString(ENTRY_ID), entry);
            }
        }
        staged.setInteger(VERSION, CURRENT);
        for (String key : OWNED) {
            if (staged.hasKey(key)) root.setTag(key, staged.getTag(key));
            else root.removeTag(key);
        }
    }

    private void writeGroup(NBTTagCompound target, String key, ItemStackHandler group) {
        NBTTagCompound saved = group.serializeNBT();
        NBTTagList items = saved.getTagList("Items", 10);
        if (items.tagCount() == 0 && !extensions.containsKey(key)) return;
        extend(key, saved);
        for (int i = 0; i < items.tagCount(); i++) {
            NBTTagCompound entry = items.getCompoundTagAt(i);
            int slot = entry.getInteger("Slot");
            ItemStack stack = group.getStackInSlot(slot);
            // Guard against a byte-count serializer or a disappearing item registration.
            if (!entry.hasKey("Count", 3) || entry.getInteger("Count") != stack.stackSize
                || stack.stackSize <= 0
                || stack.getItem() == null
                || Item.getItemById(entry.getShort("id")) != stack.getItem()) throw invalid(key + "/" + slot);
            if (entry.hasKey("tag")) entry.setTag(
                "tag",
                entry.getTag("tag")
                    .copy());
            if (!extensions.isEmpty()) extend(key + "/" + slot, entry);
        }
        target.setTag(key, saved);
    }
}

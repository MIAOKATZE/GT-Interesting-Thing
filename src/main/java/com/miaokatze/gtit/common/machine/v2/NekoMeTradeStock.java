// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.machine.v2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.miaokatze.gtit.trade.v2.NekoBigItemStack;

import appeng.api.config.Actionable;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.item.AEItemStack;

/** One synchronous catalogue pass only. Payment always uses the live monitor and its original iteration order. */
final class NekoMeTradeStock {

    private final Map<Item, List<Entry>> byItem = new IdentityHashMap<>();
    private final IMEMonitor<IAEItemStack> monitor;

    private static final class Entry {

        final int order;
        final IAEItemStack stack;
        ItemStack actual;
        boolean checked;
        ItemStack available;

        Entry(int order, IAEItemStack stack) {
            this.order = order;
            this.stack = stack;
        }
    }

    NekoMeTradeStock(IMEMonitor<IAEItemStack> monitor) {
        this.monitor = monitor;
        int order = 0;
        for (IAEItemStack stack : monitor.getStorageList()) {
            byItem.computeIfAbsent(stack.getItem(), ignored -> new ArrayList<>())
                .add(new Entry(order++, stack));
        }
    }

    boolean belongsTo(IMEMonitor<IAEItemStack> inventory) {
        return monitor == inventory;
    }

    static ItemStack exact(IMEMonitor<IAEItemStack> monitor, ItemStack price, MachineSource source) {
        IAEItemStack entry = monitor.getStorageList()
            .findPrecise(AEItemStack.create(price));
        return entry == null ? null : simulate(monitor, entry, source);
    }

    List<ItemStack> preview(List<NekoBigItemStack> required, boolean strict, MachineSource source) {
        List<Entry> matches = new ArrayList<>();
        Map<Item, List<NekoBigItemStack>> options = optionsByItem(required);
        options.forEach((item, choices) -> {
            List<Entry> entries = byItem.get(item);
            if (entries == null) return;
            for (Entry entry : entries) {
                if (entry.actual == null) entry.actual = entry.stack.getItemStack();
                if (matches(choices, entry.actual, strict)) matches.add(entry);
            }
        });
        if (options.size() > 1) matches.sort(Comparator.comparingInt(entry -> entry.order));
        List<ItemStack> result = new ArrayList<>();
        for (Entry entry : matches) {
            if (!entry.checked) {
                entry.available = simulate(monitor, entry.stack, source);
                entry.checked = true;
            }
            if (entry.available != null) result.add(entry.available);
        }
        return result;
    }

    static List<ItemStack> live(IMEMonitor<IAEItemStack> monitor, List<NekoBigItemStack> required, boolean strict,
        MachineSource source) {
        Map<Item, List<NekoBigItemStack>> options = optionsByItem(required);
        List<ItemStack> result = new ArrayList<>();
        for (IAEItemStack stack : monitor.getStorageList()) {
            List<NekoBigItemStack> choices = options.get(stack.getItem());
            if (choices == null || !matches(choices, stack.getItemStack(), strict)) continue;
            ItemStack available = simulate(monitor, stack, source);
            if (available != null) result.add(available);
        }
        return result;
    }

    // Ore members can have any item, wildcard metadata and NBT. Only narrow by item, then run the real matcher.
    private static Map<Item, List<NekoBigItemStack>> optionsByItem(List<NekoBigItemStack> required) {
        Map<Item, List<NekoBigItemStack>> options = new IdentityHashMap<>();
        for (NekoBigItemStack slot : required) for (NekoBigItemStack choice : slot.getOptions()) {
            if (choice.hasOreDict()) {
                for (ItemStack ore : OreDictionary.getOres(choice.getOreDict(), false)) {
                    if (ore == null) continue;
                    List<NekoBigItemStack> choices = options
                        .computeIfAbsent(ore.getItem(), ignored -> new ArrayList<>());
                    if (!choices.contains(choice)) choices.add(choice);
                }
            } else options.computeIfAbsent(
                choice.getBaseStack()
                    .getItem(),
                ignored -> new ArrayList<>())
                .add(choice);
        }
        return options;
    }

    private static boolean matches(List<NekoBigItemStack> options, ItemStack actual, boolean strict) {
        for (NekoBigItemStack option : options) if (option.matches(actual, strict)) return true;
        return false;
    }

    private static ItemStack simulate(IMEMonitor<IAEItemStack> monitor, IAEItemStack entry, MachineSource source) {
        IAEItemStack request = entry.copy();
        request.setStackSize(Math.min(Integer.MAX_VALUE, entry.getStackSize()));
        IAEItemStack available = monitor.extractItems(request, Actionable.SIMULATE, source);
        if (available == null || available.getStackSize() <= 0) return null;
        ItemStack stack = available.getItemStack();
        stack.stackSize = (int) Math.min(Integer.MAX_VALUE, available.getStackSize());
        return stack;
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.effect.RingDefinition.Effect;
import com.miaokatze.gtit.common.effect.RingDefinition.Kind;

/** Built once from settled slots. Stack identity distinguishes independent cooldowns on identical items. */
final class PlayerEffectSnapshot {

    static final PlayerEffectSnapshot EMPTY = new PlayerEffectSnapshot();
    final List<ItemStack> sources = new ArrayList<>();
    final Map<Integer, Integer> potions = new HashMap<>();
    final List<Food> food = new ArrayList<>();
    private final Map<Kind, Double> values = new EnumMap<>(Kind.class);

    @com.github.bsideup.jabel.Desugar
    record Food(ItemStack stack, int recovery, int threshold) {}

    private PlayerEffectSnapshot() {}

    static PlayerEffectSnapshot collect(IInventory inventory) {
        PlayerEffectSnapshot result = new PlayerEffectSnapshot();
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack == null || stack.stackSize <= 0 || !(stack.getItem() instanceof PlayerEffectSource source))
                continue;
            result.sources.add(stack);
            source.effects(stack)
                .contribute(result, stack);
        }
        return result.sources.isEmpty() ? EMPTY : result;
    }

    void addFood(ItemStack stack, int recovery, int threshold) {
        food.add(new Food(stack, recovery, threshold));
    }

    void merge(Effect effect) {
        Kind kind = effect.kind();
        if (kind == Kind.POTION) {
            int id = effect.id();
            potions.put(id, (int) kind.merge(potions.getOrDefault(id, 0), effect.value()));
        } else values.put(kind, kind.merge(value(kind), effect.value()));
    }

    double value(Kind kind) {
        Double v = values.get(kind);
        return v == null ? 0 : v;
    }
}

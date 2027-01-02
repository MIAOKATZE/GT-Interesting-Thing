// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.FoodStats;

final class FoodEffects {

    private static final String LAST_EMERGENCY = "lastEmergency";
    private static final int COOLDOWN = 60 * 20;

    private FoodEffects() {}

    static void apply(PlayerEffectSnapshot.Food source, FoodStats stats, long now) {
        ItemStack stack = source.stack();
        if (stats.getFoodLevel() < source.threshold()) {
            long last = stack.hasTagCompound() ? stack.getTagCompound()
                .getLong(LAST_EMERGENCY) : 0;
            if (now - last >= COOLDOWN) {
                stats.addStats(20, 20.0f);
                if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
                stack.getTagCompound()
                    .setLong(LAST_EMERGENCY, now);
                return;
            }
        }
        if (source.recovery() == 0) return;
        if (stats.getFoodLevel() < 20) stats.addStats(source.recovery(), 0);
        // Native saturation gain is food * modifier * 2, capped at the current food level.
        else if (stats.getSaturationLevel() < 20) stats.addStats(source.recovery(), 0.5f);
    }
}

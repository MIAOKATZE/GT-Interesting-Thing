// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.item.ItemStack;

import gregtech.api.interfaces.IToolStats;
import gregtech.api.util.GTModHandler;

/** GT tools have an attack cost in tool units, independent of the displayed durability bar. */
final class LatteTools {

    // GT's concrete tool also implements optional Forestry, Railcraft and ProjectRed interfaces.
    // Read its public stats table directly: getToolStats(stack) rewrites enchantments even in a tooltip.
    private static final class Api {

        final Class<?> tool = Class.forName("gregtech.api.items.MetaGeneratedTool");
        final MethodHandle stats = MethodHandles.publicLookup()
            .findGetter(tool, "mToolStats", ConcurrentHashMap.class);
        final MethodHandle damage = LatteWeapons
            .virtualMethod(tool, "getToolCombatDamage", float.class, ItemStack.class);
        final MethodHandle wear = LatteWeapons
            .virtualMethod(tool, "doDamage", boolean.class, ItemStack.class, long.class);

        Api() throws ReflectiveOperationException {}
    }

    private static final Api API = resolve();

    private static Api resolve() {
        try {
            return new Api();
        } catch (ReflectiveOperationException | LinkageError error) {
            LatteWeapons.unavailable("GregTech tools", error);
            return null;
        }
    }

    static int cost(ItemStack stack) {
        if (API == null || stack.stackSize != 1 || !API.tool.isInstance(stack.getItem())) return 0;
        try {
            // Empty electric tools use the odd metadata of the charged tool immediately before them.
            Map<?, ?> stats = (Map<?, ?>) API.stats.invoke(stack.getItem());
            IToolStats entry = (IToolStats) stats.get((short) (stack.getItemDamage() & ~1));
            if (entry == null || entry.isRangedWeapon() || !(entry.isWeapon() || entry.isMiningTool())) return 0;
            return entry.getToolDamagePerEntityAttack();
        } catch (Throwable error) {
            LatteWeapons.unavailable("GregTech tool stats", error);
            return 0;
        }
    }

    static boolean ready(ItemStack stack) {
        var data = stack.getTagCompound()
            .getCompoundTag("GT.ToolStats");
        return (stack.getItemDamage() & 1) == 0 && data.getLong("Damage") < data.getLong("MaxDamage")
            && (!data.getBoolean("Electric") || GTModHandler.canUseElectricItem(stack, cost(stack)));
    }

    static float damage(ItemStack stack) throws Throwable {
        // getToolCombatDamage calls getToolStats, which reapplies GT's material enchantments.
        return (float) API.damage.invoke(stack.getItem(), stack.copy());
    }

    static void wear(ItemStack stack) throws Throwable {
        // Native doDamage combines the EU debit and the wear roll without charging from an entity's armor.
        API.wear.invoke(stack.getItem(), stack, (long) cost(stack));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;
import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import com.miaokatze.miaokatzecore.api.firearm.MobFirearms;

/** Borrow a stack in place. Neither the owner's inventory nor any nested inventory is a source. */
final class LatteLoadout {

    static final int INTERNAL = -1;
    private static final int MISSING = -2;

    final int weaponSlot, ammoSlot;
    final ItemStack weapon, ammo;
    final Kind type;

    LatteLoadout(LattePack pack, int slot, int supply, Kind type) {
        weaponSlot = slot;
        ammoSlot = supply;
        weapon = pack.getStackInSlot(slot);
        ammo = supply == INTERNAL ? null : pack.getStackInSlot(supply);
        this.type = type;
    }

    static int end(LattePack pack) {
        return Math.min(CARGO_END, CARGO + pack.capacity());
    }

    static boolean accessible(LattePack pack, int slot) {
        return (slot == MELEE || slot == RANGED || slot == AMMO || slot >= CARGO && slot < end(pack))
            && pack.canTake(slot);
    }

    // A weapon placed by the player is a binding choice. An incompatible or empty ammo pack is not.
    static int find(LattePack pack, int primary, Predicate<ItemStack> usable) {
        ItemStack equipped = pack.getStackInSlot(primary);
        if (equipped != null && accessible(pack, primary) && usable.test(equipped)) return primary;
        if (primary != AMMO && (equipped != null || pack.locked(primary))) return MISSING;
        for (int i = CARGO, end = end(pack); i < end; i++) {
            ItemStack stack = pack.getStackInSlot(i);
            if (stack != null && pack.canTake(i) && usable.test(stack)) return i;
        }
        return MISSING;
    }

    static int melee(LattePack pack) {
        return find(
            pack,
            MELEE,
            stack -> accepts(MELEE, stack) && !LatteShield.accepts(stack)
                && (kind(stack) != Kind.TOOL || intact(stack)));
    }

    /** Only inspect tags here. A tooltip must never invoke a firing, loading or cooling callback. */
    static boolean intact(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return false;
        var tag = stack.getTagCompound()
            .getCompoundTag("InfiTool");
        return tag.getInteger("TotalDurability") > 0 && !tag.getBoolean("Broken");
    }

    private static boolean stocked(ItemStack stack) {
        return intact(stack) && stack.getTagCompound()
            .getCompoundTag("InfiTool")
            .getInteger("Ammo") > 0;
    }

    static LatteLoadout ranged(LattePack pack) {
        if (!pack.canTake(RANGED)) return null;
        if (pack.getStackInSlot(RANGED) != null) return pair(pack, RANGED);
        for (int i = CARGO, end = end(pack); i < end; i++) {
            if (pack.getStackInSlot(i) == null || !pack.canTake(i)) continue;
            LatteLoadout pair = pair(pack, i);
            if (pair != null) return pair;
        }
        return null;
    }

    private static LatteLoadout pair(LattePack pack, int index) {
        ItemStack weapon = pack.getStackInSlot(index);
        Kind type = kind(weapon);
        if (type.slot() != RANGED || weapon.stackSize != 1 || LatteShield.accepts(weapon)) return null;
        if (type.pairs(type)) return stocked(weapon) ? new LatteLoadout(pack, index, index, type) : null;
        if (type == Kind.SHORT || type == Kind.LONG || type == Kind.CROSS) {
            if (!intact(weapon)) return null;
            if (type == Kind.CROSS && weapon.getTagCompound()
                .getCompoundTag("InfiTool")
                .getBoolean("Loaded")) return loadedBolt(weapon) ? new LatteLoadout(pack, index, INTERNAL, type) : null;
        }
        int rounds = type == Kind.CORE ? MobFirearms.loaded(weapon) : LatteGuns.magazine(type, weapon);
        if (rounds < 0) return null;
        if (rounds > 0) return new LatteLoadout(pack, index, INTERNAL, type);
        int supply = find(pack, AMMO, stack -> stack != weapon && matches(type, weapon, stack));
        return supply == MISSING ? null : new LatteLoadout(pack, index, supply, type);
    }

    private static boolean matches(Kind type, ItemStack weapon, ItemStack stack) {
        if (type == Kind.CORE) return MobFirearms.accepts(weapon, stack);
        Kind ammo = kind(stack);
        if (!type.pairs(ammo)) return false;
        return switch (ammo) {
            case SHAFT, BOLT -> stack.stackSize == 1 && stocked(stack);
            case LIGHT, MEDIUM, HEAVY -> stack.stackSize == 1 && stack.getItemDamage() >= 0
                && stack.getItemDamage() < stack.getMaxDamage();
            case SEED -> stack.getItemDamage() == 0;
            case ARROW -> true;
            default -> false;
        };
    }
}

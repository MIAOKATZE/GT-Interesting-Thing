// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;
import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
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

    static int melee(LattePack pack, Form training) {
        return find(pack, MELEE, stack -> {
            Kind type = kind(stack);
            if (type.slot() != MELEE || !type.permitted(training) || LatteShield.accepts(stack)) return false;
            // Carrying a tool in the bag is not consent to spend its charge or durability in a fight.
            if (stack != pack.getStackInSlot(MELEE)
                && (type == Kind.GT || stack.getItem() instanceof net.minecraft.item.ItemPickaxe
                    || stack.getItem() instanceof net.minecraft.item.ItemSpade))
                return false;
            return switch (type) {
                case TOOL -> intact(stack);
                case GT -> LatteTools.ready(stack);
                default -> true;
            };
        });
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
        return ranged(pack, Form.SOLDIER, MISSING, candidate -> true);
    }

    /** A bound slot never falls through. Borrowed weapons must pass the actual shot's range and readiness checks. */
    static LatteLoadout ranged(LattePack pack, Form training, int preferred, Predicate<LatteLoadout> ready) {
        return ranged(pack, training, preferred, Long.MIN_VALUE, ready);
    }

    static LatteLoadout ranged(LattePack pack, Form training, int preferred, long now, Predicate<LatteLoadout> ready) {
        if (!pack.canTake(RANGED)) return null;
        if (pack.getStackInSlot(RANGED) != null) return candidate(pack, training, RANGED, now, ready);
        if (preferred >= CARGO && accessible(pack, preferred)) {
            LatteLoadout current = candidate(pack, training, preferred, now, ready);
            if (current != null) return current;
        }
        for (int i = CARGO, end = end(pack); i < end; i++) {
            if (i == preferred || pack.getStackInSlot(i) == null || !pack.canTake(i)) continue;
            LatteLoadout pair = candidate(pack, training, i, now, ready);
            if (pair != null) return pair;
        }
        return null;
    }

    private static LatteLoadout candidate(LattePack pack, Form training, int slot, long now,
        Predicate<LatteLoadout> ready) {
        if (!permitted(training, pack.getStackInSlot(slot))) return null;
        LatteLoadout pair = pair(pack, slot, now);
        return pair != null && ready.test(pair) ? pair : null;
    }

    /** Recheck the selected slot, including a new binding or a changed ammo preference, after spawn callbacks. */
    static LatteLoadout current(LattePack pack, Form training, int slot) {
        return current(pack, training, slot, Long.MIN_VALUE);
    }

    static LatteLoadout current(LattePack pack, Form training, int slot, long now) {
        if (!pack.canTake(RANGED) || !accessible(pack, slot)
            || slot != RANGED && pack.getStackInSlot(RANGED) != null
            || !permitted(training, pack.getStackInSlot(slot))) return null;
        return pair(pack, slot, now);
    }

    private static LatteLoadout pair(LattePack pack, int index, long now) {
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
        if (type == Kind.GTMD) return LatteDominion.pair(pack, index);
        if (type == Kind.CONTAINMENT && now != Long.MIN_VALUE && LatteGuns.beam(weapon, now))
            return new LatteLoadout(pack, index, INTERNAL, type);
        int rounds = type == Kind.CORE ? MobFirearms.loaded(weapon) : LatteGuns.magazine(type, weapon);
        if (rounds < 0) return null;
        if (rounds > 0) return new LatteLoadout(pack, index, INTERNAL, type);
        int supply;
        if (LatteGuns.nativeFeed(type)) {
            ItemStack source = LatteGuns.feed(pack, type, weapon);
            if (source == null || !matches(type, weapon, source)) return null;
            supply = find(pack, AMMO, stack -> stack == source);
        } else supply = find(pack, AMMO, stack -> stack != weapon && matches(type, weapon, stack));
        return supply == MISSING ? null : new LatteLoadout(pack, index, supply, type);
    }

    private static boolean matches(Kind type, ItemStack weapon, ItemStack stack) {
        if (type == Kind.CORE) return MobFirearms.accepts(weapon, stack);
        Kind ammo = kind(stack);
        if (!type.pairs(ammo) || type.gun() && !LatteGuns.matches(type, weapon, stack)) return false;
        return switch (ammo) {
            case SHAFT, BOLT -> stack.stackSize == 1 && stocked(stack);
            case LIGHT, MEDIUM, HEAVY -> stack.stackSize == 1 && stack.getItemDamage() >= 0
                && stack.getItemDamage() < stack.getMaxDamage();
            case SEED, CELL -> stack.getItemDamage() == 0;
            case ARROW -> true;
            default -> false;
        };
    }
}

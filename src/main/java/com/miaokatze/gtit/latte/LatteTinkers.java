// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.EnumMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/**
 * Only reached for registered TConstruct stacks. Resolve public API handles once, without hard-linking optional
 * classes.
 */
final class LatteTinkers {

    private static final class Api {

        final Class<?> helper = type("library.tools.AbilityHelper");
        final Class<?> ammo = type("library.weaponry.IAmmo");
        final Class<?> bow = type("library.weaponry.ProjectileWeapon");
        final Class<?> thrown = type("library.weaponry.AmmoWeapon");
        final MethodHandle strike = staticMethod(
            helper,
            "onLeftClickEntity",
            boolean.class,
            ItemStack.class,
            EntityLivingBase.class,
            Entity.class,
            type("library.tools.ToolCore"),
            int.class);
        final MethodHandle wear = staticMethod(
            helper,
            "damageTool",
            void.class,
            ItemStack.class,
            int.class,
            EntityLivingBase.class,
            boolean.class);
        final MethodHandle count = virtualMethod(ammo, "getAmmoCount", int.class, ItemStack.class);
        final MethodHandle debit = virtualMethod(ammo, "consumeAmmo", int.class, int.class, ItemStack.class);
        final MethodHandle draw = virtualMethod(
            type("library.weaponry.IWindup"),
            "getWindupTime",
            int.class,
            ItemStack.class);
        final MethodHandle speed = virtualMethod(bow, "getProjectileSpeed", float.class, ItemStack.class);
        final MethodHandle throwSpeed = virtualMethod(thrown, "getProjectileSpeed", float.class);
        final MethodHandle spread = virtualMethod(
            type("library.weaponry.IAccuracy"),
            "maxAccuracy",
            float.class,
            ItemStack.class);
        final MethodHandle reference = MethodHandles.publicLookup()
            .findSetter(type("library.entity.ProjectileBase"), "returnStack", ItemStack.class);
        final EnumMap<Kind, MethodHandle> projectiles = new EnumMap<>(Kind.class);

        Api() throws ReflectiveOperationException {
            add(Kind.SHAFT, "Arrow");
            add(Kind.BOLT, "Bolt");
            add(Kind.KNIFE, "ThrowingKnife");
            add(Kind.STAR, "Shuriken");
            add(Kind.SPEAR, "Javelin");
        }

        private void add(Kind k, String name) throws ReflectiveOperationException {
            projectiles.put(
                k,
                constructor(
                    type("weaponry.entity." + name + "Entity"),
                    World.class,
                    double.class,
                    double.class,
                    double.class));
        }

        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("tconstruct." + name);
        }
    }

    private static final Api api = resolve();

    private static Api resolve() {
        try {
            return new Api();
        } catch (ReflectiveOperationException | LinkageError | SecurityException error) {
            unavailable("TConstruct", error);
            return null;
        }
    }

    private static NBTTagCompound tool(ItemStack stack) {
        return stack.getTagCompound()
            .getCompoundTag("InfiTool");
    }

    static boolean usable(ItemStack stack) {
        return api != null && LatteLoadout.intact(stack);
    }

    static boolean attack(LatteActor actor, EntityLivingBase target, ItemStack stack, int base) throws Throwable {
        return (boolean) api.strike.invoke(stack, actor, target, stack.getItem(), base);
    }

    static boolean block(LatteActor body, ItemStack shield) throws Throwable {
        if (!usable(shield)) return false;
        api.wear.invoke(shield, 1, body, false);
        return true;
    }

    /** A bolt already in a transferred crossbow was paid for when the player loaded it. */
    private static ItemStack loaded(ItemStack weapon) {
        NBTTagCompound data = tool(weapon);
        if (!data.getBoolean("Loaded")) return null;
        return ItemStack.loadItemStackFromNBT(data.getCompoundTag("LoadedItem"));
    }

    static int windup(Kind k, ItemStack weapon, ItemStack ammo) throws Throwable {
        if (!usable(weapon)) return -1;
        boolean chamber = k == Kind.CROSS && tool(weapon).getBoolean("Loaded");
        if (chamber) {
            if (!loadedBolt(weapon)) return -1;
            ammo = loaded(weapon);
        }
        if (!k.pairs(kind(ammo))) return -1;
        if (kind(ammo) != Kind.ARROW && (!usable(ammo) || (int) api.count.invoke(ammo.getItem(), ammo) <= 0)) return -1;
        return chamber ? 0 : Math.max(4, (int) api.draw.invoke(weapon.getItem(), weapon));
    }

    private static boolean wears(LatteActor actor, ItemStack stack) {
        return actor.getRNG()
            .nextInt(10) < 10 - tool(stack).getInteger("Unbreaking");
    }

    static float speed(ItemStack weapon, boolean thrown) throws Throwable {
        return thrown ? (float) api.throwSpeed.invoke(weapon.getItem())
            : (float) api.speed.invoke(weapon.getItem(), weapon);
    }

    static double mass(ItemStack weapon, ItemStack ammo) {
        // A preloaded crossbow has no supply slot. windup has already validated its single native bolt.
        Kind type = ammo == null ? Kind.BOLT : kind(ammo);
        float mass = 0;
        if (type == Kind.SHAFT || type == Kind.BOLT) {
            NBTTagCompound details = ammo == null ? tool(weapon).getCompoundTag("LoadedItem")
                .getCompoundTag("tag")
                .getCompoundTag("InfiTool") : tool(ammo);
            mass = details.getFloat("Mass");
        }
        return mass;
    }

    /** Match the two native createProjectile overrides without running the player-only launch path. */
    static float spread(Kind bow, float base, float accuracy, float mass) {
        if (bow != Kind.SHORT && bow != Kind.LONG || !Float.isFinite(accuracy) || !Float.isFinite(mass) || mass <= 0)
            return base;
        float divisor = bow == Kind.LONG ? Math.max(1, mass - 1) : mass;
        float corrected = base + ((100 - accuracy) / 10) / divisor;
        return Float.isFinite(corrected) ? Math.max(0, corrected) : base;
    }

    static int prepare(LatteSession s, EntityLivingBase target, Kind k, Shot shot, int delay, double rise)
        throws Throwable {
        ItemStack weapon = shot.weapon, ammo = shot.ammo;
        ItemStack chamber = k == Kind.CROSS ? loaded(weapon) : null;
        if (chamber != null) ammo = chamber;
        boolean thrown = weapon == ammo;
        float speed = speed(weapon, thrown);
        float spread = (float) api.spread.invoke(weapon.getItem(), weapon);
        Kind type = kind(ammo);
        World world = s.body.worldObj;
        EntityArrow projectile;
        boolean reserve = s.bond.charm(LatteCharm.Kind.RESERVE);
        boolean debit = !reserve && chamber == null && (type == Kind.ARROW || wears(s.body, ammo));
        if (type == Kind.SHAFT && tool(ammo).hasKey("Accuracy", 99)) {
            spread = spread(k, spread, tool(ammo).getFloat("Accuracy"), tool(ammo).getFloat("Mass"));
        }
        if (type == Kind.ARROW) projectile = new EntityArrow(world);
        else {
            // Same constructor and one-unit return stack used by TConstruct's own dispenser behavior.
            projectile = (EntityArrow) api.projectiles.get(type)
                .invoke(world, s.body.posX, s.body.posY, s.body.posZ);
            ItemStack one = ammo.copy();
            one.stackSize = 1;
            tool(one).setInteger("Ammo", 1);
            if (type == Kind.SPEAR) tool(one).removeTag("Throwing");
            api.reference.invoke(projectile, one);
        }
        projectile.canBePickedUp = !reserve && (chamber != null || debit) ? 1 : 0;
        if (!thrown && k != Kind.CROSS) projectile.setIsCritical(true);
        if (!shot.aim(s, target, projectile, speed, spread, rise)) return -1;
        if (chamber != null && !reserve) {
            tool(weapon).removeTag("LoadedItem");
            tool(weapon).removeTag("Loaded");
        } else if (debit) {
            if (type == Kind.ARROW) ammo.stackSize--;
            else if ((int) api.debit.invoke(ammo.getItem(), 1, ammo) != 0) return -1;
        }
        if (!thrown && !s.bond.charm(LatteCharm.Kind.PRESERVE) && wears(s.body, weapon))
            api.wear.invoke(weapon, 1, s.body, false);
        if (chamber == null) return delay;
        return LatteCadence.draw(s.growth.training, k, Math.max(4, (int) api.draw.invoke(weapon.getItem(), weapon)));
    }
}

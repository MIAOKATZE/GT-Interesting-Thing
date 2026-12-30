// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import com.miaokatze.miaokatzecore.api.firearm.FireMode;
import com.miaokatze.miaokatzecore.api.firearm.Magazine.Bolt;

/** Optional GTMD bridge. Bind the installed gun pack and action state machine without opening a player session. */
final class LatteDominion {

    private static final String STATE = "gttaczCombat";

    static final class Api extends LatteGunCycle.Native {

        final Object gun, ammo, packs;
        final Books books;
        final MethodHandle id, definition, parse, cartridge, inventory, choices, current, select;
        final MethodHandle resolve, initial, profile, sealed, range, remaining, bloom, spread, damage, apply, direction,
            blast;

        static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("com.miaokatze.gttacz." + name);
        }

        Api() throws ReflectiveOperationException {
            books = Books.load(this);
            Class<?> mod = type("GtTaczMod"), service = type("combat.ServerCombatService");
            Class<?> gunType = type("pack.GunDefinition"), round = type("pack.AmmoDefinition"),
                key = type("pack.PackId");
            Class<?> selection = type("item.RoundSelection"), spec = type("combat.GunSpec");
            Class<?> mode = type("combat.GunModeProfile"), cone = type("combat.ShotSpread");
            gun = mod.getField("GUN")
                .get(null);
            ammo = mod.getField("AMMO")
                .get(null);
            packs = mod.getField("PACKS")
                .get(null);
            id = staticMethod(mod, "id", String.class, ItemStack.class);
            definition = staticMethod(mod, "gun", gunType, ItemStack.class);

            parse = staticMethod(key, "parse", key, String.class);
            cartridge = virtualMethod(type("pack.GunPackRegistry"), "getAmmo", round, key);
            inventory = virtualMethod(round, "isInventoryItem", boolean.class);
            choices = staticMethod(selection, "choices", List.class, ItemStack.class);
            current = staticMethod(selection, "currentId", String.class, ItemStack.class);
            select = staticMethod(selection, "chamberType", void.class, ItemStack.class, String.class);
            // The service owns the sole validated attachment/round resolver. Bind it without invoking player input.
            Field resolver = service.getDeclaredField("resolver");
            resolver.setAccessible(true);
            resolve = virtualMethod(type("combat.ServerCombatService$GunResolver"), "resolve", spec, ItemStack.class)
                .bindTo(
                    resolver.get(
                        mod.getField("COMBAT")
                            .get(null)));
            initial = virtualMethod(spec, "defaultMode", FireMode.class);
            profile = virtualMethod(spec, "modeProfile", mode, FireMode.class);
            sealed = staticMethod(type("combat.SealedSupply"), "capacity", int.class, String.class);
            range = staticMethod(
                type("combat.BulletTrajectory"),
                "range",
                double.class,
                double.class,
                double.class,
                int.class);
            remaining = staticMethod(cone, "remaining", double.class, double.class, double.class);
            bloom = staticMethod(cone, "afterShot", float.class, double.class, mode);
            spread = staticMethod(
                cone,
                "inaccuracy",
                double.class,
                mode,
                boolean.class,
                boolean.class,
                boolean.class,
                double.class,
                double.class,
                boolean.class);
            direction = method(
                type("combat.BulletImpact"),
                "direction",
                Vec3.class,
                java.util.Random.class,
                double.class,
                boolean.class);
            blast = method(type("combat.GunEffects"), "explosionStrength", double.class, double.class);
            damage = staticMethod(type("combat.BulletImpact"), "damageAt", double.class, spec, mode, double.class);
            apply = staticMethod(
                Class.forName("com.miaokatze.monolithicdominion.combat.CombatDamage"),
                "apply",
                boolean.class,
                Entity.class,
                DamageSource.class,
                float.class);
        }

        static Api load() {
            try {
                return cpw.mods.fml.common.Loader.isModLoaded("gtmd") ? new Api() : null;
            } catch (Throwable failure) {
                unavailable("GTMD", failure);
                return null;
            }
        }
    }

    /** Optional launch snapshot. Older GTMD releases still use their native unenchanted ballistics. */
    static final class Books {

        final MethodHandle capture, damage, penetration, source, saveRound, saved, retainedChamber, boltPayment;
        final Field fire;

        static Books load(Api api) throws ReflectiveOperationException {
            Class<?> shot;
            try {
                shot = Api.type("combat.ShotEnchantments");
            } catch (ClassNotFoundException legacy) {
                return null;
            }
            return new Books(api, shot);
        }

        private Books(Api api, Class<?> shot) throws ReflectiveOperationException {
            capture = staticMethod(shot, "capture", shot, ItemStack.class);
            damage = virtualMethod(shot, "damage", double.class, double.class);
            penetration = virtualMethod(shot, "penetration", double.class, double.class);
            source = virtualMethod(
                shot,
                "source",
                DamageSource.class,
                Entity.class,
                Entity.class,
                Entity.class,
                boolean.class);
            fire = shot.getField("fireSeconds");
            saveRound = staticMethod(
                Class.forName(LatteGuns.SHARED_BOOKS),
                "saveRound",
                boolean.class,
                ItemStack.class,
                java.util.Random.class);
            saved = virtualMethod(api.machine, "savedRound", boolean.class);
            retainedChamber = virtualMethod(api.machine, "retainedChamber", boolean.class);
            boltPayment = constructor(
                api.payment,
                ItemStack.class,
                api.drive,
                boolean.class,
                java.util.function.BooleanSupplier.class);
        }
    }

    /** Pure inventory checks and the trigger clock must not try to load GTMD on an ordinary GTIT installation. */
    static final class Binding {

        static final Api INSTANCE = Api.load();
        static final AttributeModifier DIRECT = new AttributeModifier(UUID.randomUUID(), "Latte bullet", 1, 0)
            .setSaved(false);
    }

    private static String round(ItemStack stack) throws Throwable {
        Api api = Binding.INSTANCE;
        if (stack == null || stack.stackSize < 1 || stack.getItem() != api.ammo) return "";
        String id = (String) api.id.invoke(stack);
        if (id.isEmpty()) return "";
        Object ammo = api.cartridge.invoke(api.packs, api.parse.invoke(id));
        return ammo != null && (boolean) api.inventory.invoke(ammo) ? id : "";
    }

    static boolean recognized(Kind kind, ItemStack stack) {
        Api api = Binding.INSTANCE;
        if (api == null || !stack.hasTagCompound()) return false;
        try {
            if (kind == Kind.GTMD_AMMO) return !round(stack).isEmpty();
            return stack.stackSize == 1 && stack.getItem() == api.gun
                && api.definition.invoke(stack) != null
                && api.resolve.invoke(stack) != null;
        } catch (Throwable failure) {
            if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            return false;
        }
    }

    /** Keep paid rounds with their weapon. A sealed launcher with a persisted zero is spent. */
    static LatteLoadout pair(LattePack pack, int slot) {
        Api api = Binding.INSTANCE;
        ItemStack gun = pack.getStackInSlot(slot);
        NBTTagCompound root = gun.getTagCompound();
        if (api == null || root == null || root.hasKey(STATE) && !root.hasKey(STATE, 10)) return null;
        NBTTagCompound data = root.getCompoundTag(STATE);
        if (!valid(data)) return null;
        try {
            Object spec = api.resolve.invoke(gun);
            if (spec == null) return null;
            String id = (String) read(spec, "id");
            Object resource = read(spec, "resource");
            String wanted = null;
            boolean internal;
            if (read(spec, "steamDraw") != null) {
                wanted = (String) read(api.arrow.invoke(gun), "ammoId");
                internal = wanted.isEmpty();
            } else if (resource == api.loom) {
                internal = (int) api.loaded.invoke(gun) > 0;
                wanted = api.bolts;
            } else if (resource != null) {
                internal = (boolean) api.tank.invoke(resource)
                    && (int) api.stored.invoke(resource, gun) >= (int) read(resource, "cost");
                if (!internal) return null;
            } else if ((int) api.sealed.invoke(id) > 0) {
                internal = (int) api.sealedMagazine.invoke(id, data) > 0;
                if (!internal) return null;
            } else {
                boolean feed = (boolean) read(read(spec, "behavior"), "inventoryFeed");
                internal = !feed && (data.getInteger("magazine") > 0 || data.getBoolean("chamber")
                    || (int) api.carry.invoke(id, data) > 0);
                if (root.hasKey("gtmdReserve", 8)) wanted = root.getString("gtmdReserve");
            }
            if (internal) return new LatteLoadout(pack, slot, LatteLoadout.INTERNAL, Kind.GTMD);
            final String selected = wanted;
            final String current = (String) api.current.invoke(gun);
            final List<?> choices = (List<?>) api.choices.invoke(gun);
            int supply = LatteLoadout.find(pack, LattePack.AMMO, stack -> {
                if (stack.getItem() != api.ammo) return false;
                try {
                    String cartridge = round(stack);
                    return !cartridge.isEmpty() && (selected != null ? selected.equals(cartridge)
                        : current.equals(cartridge) || choices.contains(cartridge));
                } catch (Throwable invalid) {
                    if (invalid instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
                    return false;
                }
            });
            return supply < 0 ? null : new LatteLoadout(pack, slot, supply, Kind.GTMD);
        } catch (Throwable invalid) {
            if (invalid instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            return null;
        }
    }

    static boolean valid(NBTTagCompound data) {
        return (!data.hasKey("magazine") || data.hasKey("magazine", 3)) && data.getInteger("magazine") >= 0
            && (!data.hasKey("chamber") || data.hasKey("chamber", 1) && (data.getByte("chamber") & ~1) == 0)
            && !data.getBoolean("reloading")
            && (!data.hasKey("mode") || data.hasKey("mode", 8));
    }

    static Object read(Object object, String field) throws ReflectiveOperationException {
        return object.getClass()
            .getField(field)
            .get(object);
    }

    final Object spec, mode, resource;
    final String id, ammo;
    final FireMode selector;
    final Bolt bolt;
    final int capacity, reload, aim, pellets, drawTicks, boltTicks;
    final boolean inventory, backpack, scored, sealed, automaticCycle;
    final double splash, speed, gravity, friction;
    private final double range, pierce, knockback;
    private final Object effects;

    private LatteDominion(Object spec, Object behavior, FireMode selector, Object mode) throws Throwable {
        this.spec = spec;
        this.mode = mode;
        this.selector = selector;
        id = (String) read(spec, "id");
        ammo = (String) read(spec, "ammoId");
        bolt = (Bolt) read(spec, "bolt");
        capacity = (int) read(spec, "capacity");
        reload = (int) read(spec, "reloadEmptyTicks");
        aim = Math
            .max((int) read(behavior, "fireReadyTicks"), (int) Math.ceil(20 * (double) read(behavior, "aimSeconds")));
        speed = (double) read(mode, "speed");
        gravity = (double) read(spec, "gravity");
        friction = (double) read(spec, "friction");
        range = (double) Binding.INSTANCE.range.invoke(speed, friction, (int) read(spec, "lifeTicks"));
        pierce = (double) read(mode, "armorIgnore");
        knockback = (double) read(mode, "knockback");
        resource = read(spec, "resource");
        Object steam = read(spec, "steamDraw");
        drawTicks = steam == null ? 0 : (int) read(steam, "ticks");
        boltTicks = (int) read(spec, "boltTicks");
        pellets = (int) read(spec, "projectiles");
        inventory = (boolean) read(behavior, "inventoryFeed");
        backpack = (boolean) read(behavior, "backpackFeed");
        scored = (boolean) read(spec, "conventional");
        sealed = (int) Binding.INSTANCE.sealed.invoke(id) > 0;
        automaticCycle = (boolean) read(behavior, "automaticCycle");
        effects = read(behavior, "effects");
        splash = (boolean) read(effects, "explosion") ? (double) read(effects, "explosionRadius") : 0;
    }

    static FireMode selector(String saved, List<?> available, FireMode fallback) {
        if (saved.isEmpty()) return fallback;
        for (Object allowed : available) if (((FireMode) allowed).name()
            .equalsIgnoreCase(saved)) return (FireMode) allowed;
        return null;
    }

    static LatteDominion resolve(ItemStack gun, ItemStack supply, LatteDominion last) throws Throwable {
        Api api = Binding.INSTANCE;
        if (api == null) return null;
        Object spec = api.resolve.invoke(gun);
        if (spec == null) return null;
        NBTTagCompound data = gun.getTagCompound()
            .getCompoundTag(STATE);
        if (!valid(data)) return null;
        if (supply != null && read(spec, "resource") == null) {
            String id = round(supply);
            if (id.isEmpty() || data.getInteger("magazine") > 0 || data.getBoolean("chamber")) return null;
            if (!id.equals(read(spec, "ammoId"))) {
                if (!((List<?>) api.choices.invoke(gun)).contains(id)) return null;
                ItemStack preview = gun.copy();
                api.select.invoke(preview, id);
                Object next = api.resolve.invoke(preview);
                if (next == null || !id.equals(read(next, "ammoId"))
                    || read(spec, "bolt") != read(next, "bolt")
                    || !read(spec, "capacity").equals(read(next, "capacity"))) return null;
                spec = next;
            }
        }
        FireMode selected = selector(
            data.getString("mode"),
            (List<?>) read(spec, "modes"),
            (FireMode) api.initial.invoke(spec));
        if (selected == null) return null;
        if (last == null || last.spec != spec || last.selector != selected)
            last = new LatteDominion(spec, read(spec, "behavior"), selected, api.profile.invoke(spec, selected));
        if (last.bolt == Bolt.OPEN && data.getBoolean("chamber")) return null;
        if (data.getInteger("magazine") > last.capacity && (int) api.saved
            .invoke(api.restore.invoke(last.id, last.capacity, data.getInteger("magazine"), false, data)) == 0)
            return null;
        return last;
    }

    boolean automatic() {
        return selector != FireMode.SEMI;
    }

    boolean reaches(double distanceSq) {
        return distanceSq <= range * range;
    }

    int windup(boolean loading) {
        return loading && !inventory ? Math.max(reload, aim) : aim;
    }

    /** Use GTMD's per-pellet spread, damage curves and exposure. Only already engaged mobs are eligible. */
    void impact(LatteSession s, EntityLivingBase target, LatteGunCycle trigger, ItemStack weapon) throws Throwable {
        Api api = Binding.INSTANCE;
        LatteActor from = s.body;
        if (!hostile(s, target) || !target.canBeCollidedWith() || target.boundingBox == null) return;
        Vec3 start = Vec3.createVectorHelper(from.posX, from.posY + from.getEyeHeight(), from.posZ);
        Vec3 look = Vec3
            .createVectorHelper(
                target.posX - start.xCoord,
                target.posY + target.height * .55 - start.yCoord,
                target.posZ - start.zCoord)
            .normalize();
        double dx = from.posX - from.prevPosX, dz = from.posZ - from.prevPosZ;
        double angle = (double) api.spread
            .invoke(mode, scored, true, false, dx * dx + dz * dz, trigger.spread, from.onGround) * trigger.scale;
        Object shot = api.books == null ? null : api.books.capture.invoke(weapon);
        for (int i = 0; i < pellets && hostile(s, target); i++) {
            Vec3 direction = (Vec3) api.direction.invoke(look, from.getRNG(), angle, scored);
            trace(s, target, start, direction, shot);
        }
    }

    private void trace(LatteSession s, EntityLivingBase target, Vec3 start, Vec3 direction, Object shot)
        throws Throwable {
        LatteActor from = s.body;
        Api api = Binding.INSTANCE;
        Vec3 end = start.addVector(direction.xCoord * range, direction.yCoord * range, direction.zCoord * range);
        MovingObjectPosition hit = target.boundingBox.expand(.1, .1, .1)
            .calculateIntercept(start, end);
        if (hit == null) return;
        end = hit.hitVec;
        AxisAlignedBB sweep = from.boundingBox
            .addCoord(end.xCoord - start.xCoord, end.yCoord - start.yCoord, end.zCoord - start.zCoord)
            .expand(.3, .3, .3);
        for (Entity other : from.worldObj.getEntitiesWithinAABBExcludingEntity(from, sweep)) {
            if (other == target || other.isDead || !other.canBeCollidedWith() || other.boundingBox == null) continue;
            AxisAlignedBB box = other.boundingBox.expand(.1, .1, .1);
            if (box.isVecInside(start) || box.calculateIntercept(start, end) != null) return;
        }
        double distance = start.distanceTo(end);
        if (from.worldObj
            .func_147447_a(Vec3.createVectorHelper(start.xCoord, start.yCoord, start.zCoord), end, false, true, false)
            != null) return;
        double amount = (double) api.damage.invoke(spec, mode, distance) * multiplier(s.growth.training, true);
        if (shot != null) amount = (double) api.books.damage.invoke(shot, amount);
        if (amount > 0 && Double.isFinite(amount) && hostile(s, target)) hit(s, target, direction, amount, shot);
        if (splash > 0) {
            // GTMD's player explosion includes bystanders. Reuse its falloff on eligible targets only.
            AxisAlignedBB area = AxisAlignedBB.getBoundingBox(
                end.xCoord - splash,
                end.yCoord - splash,
                end.zCoord - splash,
                end.xCoord + splash,
                end.yCoord + splash,
                end.zCoord + splash);
            from.worldObj.playSoundEffect(end.xCoord, end.yCoord, end.zCoord, "random.explode", 1, .85F);
            for (EntityLivingBase mob : from.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, area)) {
                if (!hostile(s, mob)) continue;
                double d = mob.getDistance(end.xCoord, end.yCoord - mob.getEyeHeight(), end.zCoord);
                double fraction = (double) api.blast
                    .invoke(effects, d, (double) from.worldObj.getBlockDensity(end, mob.boundingBox));
                double blast = (double) read(effects, "explosionDamage") * fraction
                    * multiplier(s.growth.training, true);
                if (shot != null) blast = (double) api.books.damage.invoke(shot, blast);
                if (blast > 0 && (boolean) api.apply.invoke((Entity) mob, source(shot, mob, from, true), (float) blast)
                    && shot != null
                    && api.books.fire.getInt(shot) > 0) mob.setFire(api.books.fire.getInt(shot));
            }
        }
    }

    private static DamageSource source(Object shot, EntityLivingBase target, LatteActor from, boolean blast)
        throws Throwable {
        if (shot != null) return (DamageSource) Binding.INSTANCE.books.source.invoke(shot, target, from, from, blast);
        DamageSource hit = DamageSource.causeMobDamage(from)
            .setProjectile();
        return blast ? hit.setExplosion() : hit;
    }

    private void hit(LatteSession s, EntityLivingBase target, Vec3 direction, double amount, Object shot)
        throws Throwable {
        LatteActor from = s.body;
        Api api = Binding.INSTANCE;
        double pierce = shot == null ? this.pierce : (double) api.books.penetration.invoke(shot, this.pierce);
        // One bullet can have two damage components. Suppress vanilla launches for both, even on cancellation.
        IAttributeInstance resistance = target.getEntityAttribute(SharedMonsterAttributes.knockbackResistance);
        boolean suppress = resistance != null && resistance.getAttributeValue() < 1
            && resistance.getModifier(Binding.DIRECT.getID()) == null;
        boolean pendingVelocity = target.velocityChanged, accepted = false;
        if (suppress) resistance.applyModifier(Binding.DIRECT);
        try {
            if (pierce < 1) accepted = (boolean) api.apply
                .invoke(target, source(shot, target, from, false), (float) (amount * (1 - pierce)));
            if (pierce > 0 && hostile(s, target)) accepted |= (boolean) api.apply
                .invoke(target, source(shot, target, from, false).setDamageBypassesArmor(), (float) (amount * pierce));
        } finally {
            if (suppress) {
                resistance.removeModifier(Binding.DIRECT);
                target.velocityChanged |= pendingVelocity;
            }
        }
        if (accepted) {
            int seconds = (boolean) read(effects, "igniteEntity") ? (int) read(effects, "igniteSeconds") : 0;
            if (shot != null) seconds = Math.max(seconds, api.books.fire.getInt(shot));
            if (seconds > 0) target.setFire(seconds);
        }
        double horizontal = Math.hypot(direction.xCoord, direction.zCoord);
        double impulse = knockback * (resistance == null ? 1 : 1 - resistance.getAttributeValue());
        if (!accepted || impulse <= 0 || horizontal < .0001 || !hostile(s, target)) return;
        target.motionX = target.motionX * .5 + direction.xCoord / horizontal * impulse;
        target.motionZ = target.motionZ * .5 + direction.zCoord / horizontal * impulse;
        if (target.onGround) target.motionY = Math.min(.4, target.motionY * .5 + impulse);
        target.isAirBorne = target.velocityChanged = true;
    }
}

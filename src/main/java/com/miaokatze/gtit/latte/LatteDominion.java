// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
import com.miaokatze.miaokatzecore.api.firearm.Magazine;
import com.miaokatze.miaokatzecore.api.firearm.Magazine.Bolt;
import com.miaokatze.miaokatzecore.api.firearm.ShotClock;
import com.miaokatze.miaokatzecore.api.firearm.ShotSpread;
import com.miaokatze.miaokatzecore.api.firearm.Trigger;

/** Optional GTMD bridge for ordinary, single-projectile magazine guns. Never open a player combat session. */
final class LatteDominion {

    private static final String STATE = "gttaczCombat";

    private static final class Api {

        final Object gun, ammo, packs;
        final MethodHandle id, definition, conventional, parse, cartridge, inventory, choices, current, select;
        final MethodHandle resolve, initial, profile, sealed, range, remaining, bloom, spread, damage, apply;

        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("com.miaokatze.gttacz." + name);
        }

        Api() throws ReflectiveOperationException {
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
            conventional = staticMethod(service, "scoredActions", boolean.class, gunType);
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
                "angle",
                double.class,
                mode,
                boolean.class,
                boolean.class,
                double.class,
                double.class,
                boolean.class);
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
                return new Api();
            } catch (Throwable failure) {
                unavailable("GTMD", failure);
                return null;
            }
        }
    }

    /** Pure inventory checks and the trigger clock must not try to load GTMD on an ordinary GTIT installation. */
    private static final class Binding {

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
                && (boolean) api.conventional.invoke(api.definition.invoke(stack));
        } catch (Throwable failure) {
            if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            return false;
        }
    }

    /** A paid chamber always wins. Only an empty gun may change its cartridge, and only on the staged copy. */
    static LatteLoadout pair(LattePack pack, int slot) {
        Api api = Binding.INSTANCE;
        ItemStack gun = pack.getStackInSlot(slot);
        NBTTagCompound root = gun.getTagCompound();
        if (root.hasKey(STATE) && !root.hasKey(STATE, 10)) return null;
        NBTTagCompound data = root.getCompoundTag(STATE);
        if (!valid(data)) return null;
        if (data.getInteger("magazine") != 0 || data.getBoolean("chamber"))
            return new LatteLoadout(pack, slot, LatteLoadout.INTERNAL, Kind.GTMD);
        try {
            List<?> choices = (List<?>) api.choices.invoke(gun);
            String current = (String) api.current.invoke(gun);
            int supply = LatteLoadout.find(pack, LattePack.AMMO, stack -> {
                if (stack.getItem() != api.ammo) return false;
                try {
                    String id = round(stack);
                    return !id.isEmpty() && (id.equals(current) || choices.contains(id));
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
            && !data.getBoolean("inventoryFeed")
            && !data.getBoolean("overheated")
            && data.getInteger("magazineCarryover") == 0;
    }

    private static Object read(Object object, String field) throws ReflectiveOperationException {
        return object.getClass()
            .getField(field)
            .get(object);
    }

    private final Object spec, mode;
    private final String ammo;
    private final FireMode selector;
    private final Bolt bolt;
    private final int capacity, reload, aim, series;
    private final double interval, burstInterval, burstCooldown, range, pierce, knockback;

    private LatteDominion(Object spec, Object behavior, FireMode selector, Object mode) throws Throwable {
        this.spec = spec;
        this.mode = mode;
        this.selector = selector;
        ammo = (String) read(spec, "ammoId");
        bolt = (Bolt) read(spec, "bolt");
        capacity = (int) read(spec, "capacity");
        reload = (int) read(spec, "reloadEmptyTicks");
        aim = Math
            .max((int) read(behavior, "fireReadyTicks"), (int) Math.ceil(20 * (double) read(behavior, "aimSeconds")));
        series = (int) read(spec, "burstCount");
        interval = ShotClock.interval((double) read(mode, "rpm"));
        burstInterval = (double) read(behavior, "burstInterval");
        burstCooldown = (double) read(behavior, "burstCooldown");
        range = (double) Binding.INSTANCE.range
            .invoke(read(mode, "speed"), read(spec, "friction"), read(spec, "lifeTicks"));
        pierce = (double) read(mode, "armorIgnore");
        knockback = (double) read(mode, "knockback");
    }

    // GTMD caches immutable specs by attachments and ammo. Keep only the last view for this companion.
    static LatteDominion resolve(ItemStack gun, ItemStack supply, LatteDominion last) throws Throwable {
        Api api = Binding.INSTANCE;
        Object spec = api.resolve.invoke(gun);
        if (spec == null) return null;
        NBTTagCompound data = gun.getTagCompound()
            .getCompoundTag(STATE);
        if (supply != null) {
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
        FireMode selector = (FireMode) api.initial.invoke(spec);
        String saved = data.getString("mode");
        if (!saved.isEmpty()) {
            for (Object allowed : (List<?>) read(spec, "modes")) {
                if (((FireMode) allowed).name()
                    .equalsIgnoreCase(saved)) selector = (FireMode) allowed;
            }
        }
        if (last == null || last.spec != spec || last.selector != selector) {
            Object behavior = read(spec, "behavior"), effects = read(behavior, "effects");
            Object mode = api.profile.invoke(spec, selector);
            if (!(boolean) read(spec, "conventional") || (boolean) read(spec, "entityProjectile")
                || (int) read(spec, "projectiles") != 1
                || (boolean) read(spec, "oneByOne")
                || (int) api.sealed.invoke(read(spec, "id")) != 0
                || read(spec, "bolt") == Bolt.MANUAL
                || read(spec, "resource") != null
                || read(spec, "steamDraw") != null
                || read(mode, "charge") != null
                || (boolean) read(behavior, "inventoryFeed")
                || (boolean) read(behavior, "roundStages")
                || read(behavior, "heat") != null
                || read(behavior, "cylinderReload") != null
                || (boolean) read(effects, "igniteEntity")
                || (boolean) read(effects, "igniteBlock")
                || (boolean) read(effects, "explosion")) return null;
            last = new LatteDominion(spec, behavior, selector, mode);
        }
        return magazine(data, last.capacity, last.bolt) == null ? null : last;
    }

    static Magazine magazine(NBTTagCompound data, int capacity, Bolt bolt) {
        int loaded = data.getInteger("magazine");
        boolean chamber = data.getBoolean("chamber");
        if (!valid(data) || loaded > capacity || bolt == Bolt.MANUAL || bolt == Bolt.OPEN && chamber) return null;
        return new Magazine(capacity, loaded, chamber);
    }

    boolean automatic() {
        return selector != FireMode.SEMI;
    }

    boolean reaches(double distanceSq) {
        return distanceSq <= range * range;
    }

    int windup(boolean loading) {
        return loading ? Math.max(reload, aim) : aim;
    }

    boolean prepare(Shot shot, boolean reserve) throws Throwable {
        if (shot.ammo != null) {
            if (!ammo.equals(round(shot.ammo))) return false;
            if (!reserve) Binding.INSTANCE.select.invoke(shot.weapon, ammo);
        }
        return debit(shot, reserve, capacity, reload, bolt, selector);
    }

    static boolean debit(Shot shot, boolean reserve, int capacity, int reload, Bolt bolt, FireMode selector) {
        NBTTagCompound root = shot.weapon.getTagCompound(), data = root.getCompoundTag(STATE);
        Magazine paid = magazine(data, capacity, bolt);
        if (paid == null || (paid.total() == 0) != (shot.ammo != null)) return false;
        if (shot.ammo != null && shot.ammo.stackSize <= 0) return false;
        if (reserve) {
            shot.feedCapacity = capacity;
            shot.feedReload = reload;
            return true;
        }
        if (shot.ammo != null) shot.ammo.stackSize -= paid.load(shot.ammo.stackSize);
        if (!paid.fire(bolt)) return false;
        data.setInteger("magazine", paid.magazine());
        data.setBoolean("chamber", paid.chamber());
        data.setInteger("capacity", capacity);
        data.setString("mode", selector.name());
        root.setTag(STATE, data);
        return true;
    }

    /** Fractional rate, burst cost and bloom belong to one companion. Only successful commits advance them. */
    static final class TriggerState {

        private ItemStack weapon;
        private Object profile;
        private Trigger trigger;
        private ShotClock clock;
        private long last;
        private double bloom;
        double spread;

        void reset() {
            weapon = null;
            profile = null;
        }

        int paid(LatteDominion gun, ItemStack live, long now) throws Throwable {
            if (weapon != live || profile != gun.mode || now < last || now - last > 40) {
                weapon = live;
                profile = gun.mode;
                clock = new ShotClock(now);
                trigger = new Trigger(gun.selector, gun.series, false);
                bloom = 0;
            }
            if (!trigger.wantsShot()) {
                trigger.cancel();
                trigger.press(now, true);
            }
            boolean more = trigger.paid();
            clock.advance(
                now,
                gun.selector == FireMode.BURST ? more ? gun.burstInterval : gun.burstCooldown : gun.interval);
            spread = (double) Binding.INSTANCE.remaining.invoke(bloom, (double) (now - last));
            bloom = (float) Binding.INSTANCE.bloom.invoke(spread, gun.mode);
            last = now;
            return (int) Math.ceil(clock.nextShot() - now);
        }
    }

    /** Recheck the actual dispersed segment. A miss, intervening body or wall can never transfer the hit. */
    void impact(LatteSession s, EntityLivingBase target, double bloom) throws Throwable {
        Api api = Binding.INSTANCE;
        LatteActor from = s.body;
        if (!hostile(s, target) || !target.canBeCollidedWith() || target.boundingBox == null) return;
        Vec3 start = Vec3.createVectorHelper(from.posX, from.posY + from.getEyeHeight(), from.posZ);
        Vec3 look = Vec3.createVectorHelper(
            target.posX - start.xCoord,
            target.posY + target.height * .55 - start.yCoord,
            target.posZ - start.zCoord);
        double dx = from.posX - from.prevPosX, dz = from.posZ - from.prevPosZ;
        double angle = (double) api.spread.invoke(mode, true, false, dx * dx + dz * dz, bloom, from.onGround);
        Vec3 direction = ShotSpread.direction(look.normalize(), from.getRNG(), angle);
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
        if (from.worldObj.func_147447_a(start, end, false, true, false) != null) return;
        double amount = (double) api.damage.invoke(spec, mode, distance) * multiplier(s.growth.training, true);
        if (!(amount > 0) || !Double.isFinite(amount) || !hostile(s, target)) return;
        // One bullet can have two damage components. Suppress vanilla launches for both, even on cancellation.
        IAttributeInstance resistance = target.getEntityAttribute(SharedMonsterAttributes.knockbackResistance);
        boolean suppress = resistance != null && resistance.getAttributeValue() < 1
            && resistance.getModifier(Binding.DIRECT.getID()) == null;
        boolean pendingVelocity = target.velocityChanged, accepted = false;
        if (suppress) resistance.applyModifier(Binding.DIRECT);
        try {
            if (pierce < 1) accepted = (boolean) api.apply.invoke(
                target,
                DamageSource.causeMobDamage(from)
                    .setProjectile(),
                (float) (amount * (1 - pierce)));
            if (pierce > 0 && hostile(s, target)) accepted |= (boolean) api.apply.invoke(
                target,
                DamageSource.causeMobDamage(from)
                    .setProjectile()
                    .setDamageBypassesArmor(),
                (float) (amount * pierce));
        } finally {
            if (suppress) {
                resistance.removeModifier(Binding.DIRECT);
                target.velocityChanged |= pendingVelocity;
            }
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

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** GTSR portable weapon adapter. No simulated player, input packets, or access to the owner's inventory. */
final class LatteGuns {

    /** Core now owns the shared bullet books. An older GTSR can still register its own books on a newer Core. */
    static final class BulletBooks {

        private final MethodHandle level, seconds;
        private final Object saving, fire, piercing;

        BulletBooks(Class<?> gtsr, String core) throws ReflectiveOperationException {
            Class<?> owner;
            try {
                gtsr.getField("economy");
                owner = gtsr;
            } catch (NoSuchFieldException moved) {
                owner = Class.forName(core);
            }
            boolean shared = owner != gtsr;
            level = staticMethod(owner, "level", int.class, ItemStack.class, shared ? Enchantment.class : owner);
            saving = owner.getField("economy")
                .get(null);
            seconds = shared ? staticMethod(owner, "fireSeconds", int.class, ItemStack.class) : null;
            fire = shared ? null
                : owner.getField("incendiary")
                    .get(null);
            piercing = shared ? null
                : owner.getField("piercing")
                    .get(null);
        }

        boolean acceptsEconomy(ItemStack gun) {
            return saving instanceof Enchantment book && book.canApply(gun);
        }

        int economy(ItemStack gun) throws Throwable {
            return (int) level.invoke(gun, saving);
        }

        int fireLevel(ItemStack gun) throws Throwable {
            // EntityWeaponProjectile takes ranks of five seconds, including the piercing exclusion.
            if (seconds != null) return (int) seconds.invoke(gun) / 5;
            return (int) level.invoke(gun, piercing) > 0 ? 0 : (int) level.invoke(gun, fire);
        }
    }

    // Pre-book versions of Core still load GTIT. GTSR may own the same book on older installations.
    static final String SHARED_BOOKS = "com.miaokatze.miaokatzecore.api.firearm.FirearmEnchantments";

    private static final class Shared {

        static final BulletBooks BOOKS = books();

        private static BulletBooks books() {
            try {
                return new BulletBooks(Object.class, SHARED_BOOKS);
            } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
                return null;
            }
        }
    }

    static boolean acceptsReserve(Kind kind, ItemStack gun) {
        if (kind.gun()) return ready() && api.books.acceptsEconomy(gun);
        if (kind != Kind.GTMD && kind != Kind.CORE) return true;
        return Shared.BOOKS != null && Shared.BOOKS.acceptsEconomy(gun);
    }

    private static final class Api {

        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("com.miaokatze.gtsr.common.weapons." + name);
        }

        final Class<?> kinds = type("WeaponKind"), shots = type("EntityWeaponProjectile"),
            control = type("WeaponController"), items = type("PortableWeapons"), modes = type("WeaponMode"),
            enchant = type("WeaponEnchantments"), node = type("EntityWeaponSingularity"),
            snapshot = type("WeaponShotEnchantments");
        final MethodHandle lookup = staticMethod(items, "kind", kinds, ItemStack.class);
        final MethodHandle matches = staticMethod(items, "matches", boolean.class, ItemStack.class, kinds, int.class);
        final MethodHandle remaining = staticMethod(control, "remaining", int.class, ItemStack.class);
        final MethodHandle debit = staticMethod(control, "debit", boolean.class, ItemStack.class, int.class);
        final MethodHandle paid = staticMethod(control, "paidUnits", int.class, int.class, int.class, Random.class);
        final MethodHandle data = staticMethod(control, "data", NBTTagCompound.class, ItemStack.class);
        final MethodHandle mode = staticMethod(control, "mode", int.class, ItemStack.class, kinds);
        final MethodHandle cool = staticMethod(control, "coolingRate", float.class, kinds);
        final MethodHandle capacity = staticMethod(modes, "capacity", int.class, kinds, int.class);
        final MethodHandle interval = staticMethod(modes, "interval", int.class, kinds, int.class);
        final MethodHandle spinStart = staticMethod(modes, "lm12SpinStart", int.class, int.class);
        final MethodHandle spinLimit = staticMethod(modes, "lm12SpinLimit", int.class, int.class);
        final MethodHandle spinInterval = staticMethod(modes, "lm12Interval", int.class, int.class, int.class);
        final int spinStep = modes.getField("SPIN_STEP")
            .getInt(null);
        final java.lang.reflect.Field reloadTicks = kinds.getField("reloadTicks");
        final MethodHandle speed = staticMethod(modes, "projectileSpeed", double.class, kinds, int.class);
        final MethodHandle gravity = staticMethod(modes, "gravity", double.class, kinds, int.class);
        final int draw = modes.getField("DRAW_TICKS")
            .getInt(null);
        final int charge = modes.getField("UNSTABLE_TICKS")
            .getInt(null);
        final MethodHandle reload = reloadMethod();
        final Inventory inventory = inventory();
        final Feed feed = feed();
        final int legacyFeed = legacyFeed();
        final BulletBooks books = new BulletBooks(enchant, SHARED_BOOKS);
        final MethodHandle damage = damageMethod();
        final MethodHandle shotProfile = profileMethod();
        final MethodHandle shotKind = virtualMethod(shots, "kind", kinds);
        final MethodHandle nodeProfile = virtualMethod(node, "enchantments", snapshot);
        final Fields fields = fields();

        private Fields fields() {
            try {
                return new Fields(this);
            } catch (ReflectiveOperationException | LinkageError | SecurityException error) {
                unavailable("GTSR field", error);
                return null;
            }
        }

        private MethodHandle reloadMethod() throws ReflectiveOperationException {
            try {
                return staticMethod(
                    type("WeaponReload"),
                    "duration",
                    int.class,
                    kinds,
                    int.class,
                    int.class,
                    int.class);
            } catch (ClassNotFoundException | NoSuchMethodException legacy) {
                return null;
            }
        }

        private int legacyFeed() throws ReflectiveOperationException {
            try {
                return modes.getField("LEGACY_QLZ_CAPACITY")
                    .getInt(null);
            } catch (NoSuchFieldException legacy) {
                return 0;
            }
        }

        int loadTime(Object kind, int mode, int rounds) throws Throwable {
            return reload == null ? 40 : (int) reload.invoke(kind, mode, 0, rounds);
        }

        private Inventory inventory() throws ReflectiveOperationException {
            try {
                return new Inventory(control, kinds, type("Snapshot"));
            } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException legacy) {
                return null;
            }
        }

        private Feed feed() throws ReflectiveOperationException {
            try {
                return new Feed(control, kinds);
            } catch (NoSuchMethodException legacy) {
                return null;
            }
        }

        private MethodHandle damageMethod() throws ReflectiveOperationException {
            try {
                return staticMethod(enchant, "damage", float.class, kinds, int.class, ItemStack.class);
            } catch (NoSuchMethodException legacy) {
                return staticMethod(enchant, "damage", float.class, kinds, ItemStack.class);
            }
        }

        private MethodHandle profileMethod() throws ReflectiveOperationException {
            try {
                return virtualMethod(shots, "enchantments", snapshot);
            } catch (NoSuchMethodException legacy) {
                return null;
            }
        }

        boolean supports(Kind kind, int mode) {
            if (kind == Kind.NODE || kind == Kind.CONTAINMENT) return fields != null && shotProfile != null;
            if (mode == 0) return true;
            return damage.type()
                .parameterCount() == 3 && (kind != Kind.QLZ || mode != 1 || shotProfile != null);
        }

        float damage(Object kind, int mode, ItemStack gun) throws Throwable {
            return damage.type()
                .parameterCount() == 3 ? (float) damage.invoke(kind, mode, gun) : (float) damage.invoke(kind, gun);
        }

        final MethodHandle penetration = staticMethod(enchant, "penetration", float.class, kinds, ItemStack.class);
        final MethodHandle bullet = constructor(
            shots,
            World.class,
            EntityLivingBase.class,
            kinds,
            float.class,
            float.class,
            int.class);
        final MethodHandle setMode = virtualMethod(shots, "setMode", void.class, int.class);
        final MethodHandle critical = virtualMethod(shots, "setCritical", void.class, boolean.class);
        final MethodHandle freeze = virtualMethod(shots, "freezeEnchantments", void.class, ItemStack.class);
        final MethodHandle capture = constructor(snapshot, ItemStack.class);
        final MethodHandle reach = virtualMethod(node, "absorptionRadius", double.class);
        final MethodHandle blast = virtualMethod(node, "explosionRadius", double.class);
        final MethodHandle duration = virtualMethod(node, "duration", int.class);
        final MethodHandle dot = virtualMethod(node, "dotDamage", float.class);
        final MethodHandle burst = virtualMethod(node, "explosionDamage", float.class, boolean.class);

        Api() throws ReflectiveOperationException {}
    }

    /** Player-only field controllers cannot run on a companion. Bind their geometry, receipts and damage directly. */
    private static final class Fields {

        final Pulses pulses = new Pulses(Api.type("EntityContainmentField$Pulses"));
        final MethodHandle beam, hurt, anchored, radiation, radius, lifetime, source, hit, bounds, candidates, distance,
            intercept, behind, exposed, origin;
        final int period, ticks;
        final double range;
        final java.lang.reflect.Field looting;
        final MethodHandle send;
        final Class<?> receipt = Api.type("Effect");

        Fields(Api a) throws ReflectiveOperationException {
            Class<?> f = Api.type("EntityContainmentField"), d = Api.type("WeaponDamageSource");
            Class<?> box = AxisAlignedBB.class, v = Vec3.class;
            Class<?> hull = Class.forName("com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes");
            beam = staticMethod(a.control, "beamRemaining", int.class, ItemStack.class, long.class);
            hurt = internal(a.node, "hurt", EntityLivingBase.class, float.class, boolean.class, boolean.class);
            anchored = internal(a.node, "anchored", Entity.class);
            radiation = virtualMethod(a.snapshot, "radiationDamage", float.class, int.class);
            radius = virtualMethod(a.snapshot, "fieldRadius", int.class);
            lifetime = virtualMethod(a.snapshot, "extendedTicks", int.class, int.class);
            looting = a.snapshot.getField("looting");
            send = staticMethod(Api.type("WeaponNetwork"), "effect", void.class, World.class, receipt);
            source = constructor(d, String.class, Entity.class, EntityLivingBase.class, int.class);
            hit = virtualMethod(d, "hit", boolean.class, EntityLivingBase.class, float.class);
            bounds = staticMethod(hull, "attackBounds", box, Entity.class);
            candidates = staticMethod(hull, "candidates", box, box);
            distance = staticMethod(
                hull,
                "distanceSquared",
                double.class,
                Entity.class,
                double.class,
                double.class,
                double.class);
            intercept = staticMethod(a.shots, "proximityIntercept", v, box, v, v, double.class);
            behind = staticMethod(f, "behind", boolean.class, box, v, v);
            exposed = internal(a.shots, "exposed", World.class, v, box);
            origin = internal(a.shots, "blastOrigin", MovingObjectPosition.class, v);
            period = f.getField("PERIOD")
                .getInt(null);
            ticks = f.getField("FIELD_TICKS")
                .getInt(null);
            range = f.getField("RANGE")
                .getDouble(null);
        }

        /** The stock client accepts world-space beam endpoints even when the shooter isn't a tracked player. */
        Object effect(LatteActor body, Object kind, int mode, Vec3 muzzle, Vec3 end)
            throws ReflectiveOperationException {
            Object effect = receipt.getConstructor()
                .newInstance();
            receipt.getField("entityId")
                .setInt(effect, body.getEntityId());
            receipt.getField("kind")
                .setInt(
                    effect,
                    kind.getClass()
                        .getField("id")
                        .getInt(kind));
            receipt.getField("mode")
                .setInt(effect, mode);
            receipt.getField("x")
                .setDouble(effect, muzzle.xCoord);
            receipt.getField("y")
                .setDouble(effect, muzzle.yCoord);
            receipt.getField("z")
                .setDouble(effect, muzzle.zCoord);
            receipt.getField("ejectX")
                .setDouble(effect, end.xCoord);
            receipt.getField("ejectY")
                .setDouble(effect, end.yCoord);
            receipt.getField("ejectZ")
                .setDouble(effect, end.zCoord);
            receipt.getField("yaw")
                .setFloat(effect, body.rotationYaw);
            receipt.getField("pitch")
                .setFloat(effect, body.rotationPitch);
            return effect;
        }

        private static MethodHandle internal(Class<?> type, String method, Class<?>... args)
            throws ReflectiveOperationException {
            var target = type.getDeclaredMethod(method, args);
            target.setAccessible(true);
            return MethodHandles.lookup()
                .unreflect(target);
        }
    }

    /** Same per-world shooter/target window as native radiation. Independent fields cannot stack one pulse. */
    static final class Pulses {

        private final Map<World, Object> worlds = new WeakHashMap<>();
        private final MethodHandle create, advance, claim;

        Pulses(Class<?> ledger) throws ReflectiveOperationException {
            var ctor = ledger.getDeclaredConstructor();
            ctor.setAccessible(true);
            create = MethodHandles.lookup()
                .unreflectConstructor(ctor);
            advance = Fields.internal(ledger, "advance", long.class);
            claim = Fields.internal(ledger, "claim", UUID.class, UUID.class);
        }

        boolean claim(World world, long now, UUID shooter, UUID target) throws Throwable {
            Object ledger = worlds.get(world);
            if (ledger == null) worlds.put(world, ledger = create.invoke());
            advance.invoke(ledger, now);
            return (boolean) claim.invoke(ledger, shooter, target);
        }
    }

    /** Read the same linked-pack and round totals as the observer packet, without creating a player session. */
    private static final class Inventory {

        final MethodHandle create, populate;
        final java.lang.reflect.Field mode, type, magazine, reserve;

        Inventory(Class<?> controller, Class<?> kind, Class<?> snapshot) throws ReflectiveOperationException {
            create = constructor(snapshot);
            populate = Fields
                .internal(controller, "inventoryState", snapshot, ItemStack[].class, kind, NBTTagCompound.class);
            mode = snapshot.getField("mode");
            type = snapshot.getField("ammoType");
            magazine = snapshot.getField("magazine");
            reserve = snapshot.getField("reserve");
        }

        Object snapshot(ItemStack[] items, Object kind, int selected, int ammoType, NBTTagCompound data)
            throws Throwable {
            Object result = create.invoke();
            mode.setInt(result, selected);
            type.setInt(result, ammoType);
            populate.invoke(result, items, kind, data);
            return result;
        }
    }

    private static ItemStack[] supplies(LattePack pack) {
        int end = LatteLoadout.end(pack);
        ItemStack[] items = new ItemStack[1 + end - LattePack.CARGO];
        if (pack.canTake(LattePack.AMMO)) items[0] = pack.getStackInSlot(LattePack.AMMO);
        for (int i = LattePack.CARGO; i < end; i++)
            if (pack.canTake(i)) items[i - LattePack.CARGO + 1] = pack.getStackInSlot(i);
        return items;
    }

    /** GTSR resolves a seated belt by identity, and only after it runs out considers inventory order. */
    static final class Feed {

        final MethodHandle find, first, remaining;

        Feed(Class<?> controller, Class<?> kind) throws ReflectiveOperationException {
            find = Fields.internal(controller, "findPack", ItemStack[].class, kind, int.class, String.class);
            first = Fields.internal(controller, "firstReserve", ItemStack[].class, kind, int.class, String.class);
            remaining = Fields.internal(controller, "remaining", ItemStack.class);
        }

        ItemStack select(ItemStack[] items, Object kind, NBTTagCompound state, boolean belt) throws Throwable {
            String id = state == null ? "" : state.getString("loadedPack");
            int type = selected(state);
            if (type < 0) type = first.invoke(items, kind, 1, "") == null ? 0 : 1;
            if (belt && !id.isEmpty()) {
                ItemStack loaded = (ItemStack) find.invoke(items, kind, type, id);
                if (loaded != null && (int) remaining.invoke(loaded) > 0) return loaded;
            }
            ItemStack spare = (ItemStack) first.invoke(items, kind, type, id);
            if (spare == null) return null;
            // ReloadSource assigns an id only when loading. Previewing an unlabelled pack must not mint one.
            NBTTagCompound data = state(spare);
            String source = data == null ? "" : data.getString("id");
            return source.isEmpty() || find.invoke(items, kind, type, source) == spare ? spare : null;
        }
    }

    static boolean nativeFeed(Kind k) {
        return (k == Kind.LM12 || k == Kind.T20 || k == Kind.QLZ) && ready() && api.feed != null;
    }

    static ItemStack feed(LattePack pack, Kind k, ItemStack gun) {
        try {
            return api.feed.select(supplies(pack), api.lookup.invoke(gun), state(gun), k != Kind.QLZ);
        } catch (Throwable error) {
            unavailable("GTSR supply", error);
            return null;
        }
    }

    /** Cache only display stacks. A stable stack identity keeps a sustained reload on the original animation clock. */
    static final class Observer {

        private ItemStack gun, supply, shown, seated;
        private int revision, loaded;
        private int motor, motorMode, interval, reloadTicks, startTicks;
        private long fired;
        private long refresh = Long.MAX_VALUE;
        private float cooling;

        int spin(int mode, long now) throws Throwable {
            int start = (int) api.spinStart.invoke(mode);
            if (mode != motorMode || motor == 0) return start;
            return advance(motor, start, (int) api.spinLimit.invoke(mode), api.spinStep, interval, now - fired);
        }

        ItemStack view(LattePack pack, ItemStack weapon, ItemStack ammo, long now) throws Throwable {
            if (!ready() || api.inventory == null) return weapon;
            if (gun == weapon && supply == ammo && revision == pack.revision()) return shown;
            seated = null;
            if (gun != weapon) motor = 0;
            Inventory inventory = api.inventory;
            Object kind = api.lookup.invoke(weapon);
            int mode = (int) api.mode.invoke(weapon, kind);
            NBTTagCompound state = weapon.hasTagCompound() ? weapon.getTagCompound()
                .getCompoundTag("gtsr.weapon") : new NBTTagCompound();
            int old = state.getInteger("loadedType") == 1 ? 1 : 0;
            int type = state.hasKey("ammoType") ? selected(state)
                : ammo == null || ammo.stackSize < 1 ? old : (boolean) api.matches.invoke(ammo, kind, 1) ? 1 : 0;
            ItemStack[] items = supplies(pack);
            Object before = inventory.snapshot(items, kind, mode, old, state);
            Object selected = type == old ? before : inventory.snapshot(items, kind, mode, type, state);
            loaded = inventory.magazine.getInt(before);
            ItemStack icon = observerItem(weapon, mode, loaded, inventory.reserve.getInt(selected));
            NBTTagCompound view = icon.getTagCompound()
                .getCompoundTag("gtsr.weapon");
            view.setInteger("loadedType", old);
            view.setInteger("ammoType", type);
            view.setInteger("shotInterval", state.getInteger("shotInterval"));
            boolean released = state.hasKey("lastShot", 4) && state.getLong("lastShot") == now;
            refresh = Long.MAX_VALUE;
            Kind k = kind(weapon);
            if (k == Kind.LM12 || k == Kind.T20) {
                float heat = heat(state, kind, now);
                view.setFloat("heat", heat);
                view.setBoolean("hot", heat > .25F && state.getBoolean("hot") && !(k == Kind.LM12 && mode == 1));
                cooling = (float) api.cool.invoke(kind);
                refresh = coolAt(view, state, now);
                if (k == Kind.LM12 && released) {
                    motor = spin(mode, now);
                    motorMode = mode;
                    interval = state.getInteger("shotInterval");
                    fired = now;
                    view.setFloat("spin", motor / (float) (int) api.spinLimit.invoke(mode));
                    refresh = Math.min(refresh, now + interval + (motor + 7) / 8);
                }
            } else if (k == Kind.CONTAINMENT && api.fields != null) {
                view.setInteger("beamTicks", (int) api.fields.beam.invoke(weapon, now));
                view.setBoolean("spentCell", released && (mode == 0 || state.getLong("beamStart") == now));
                if (view.getInteger("beamTicks") > 0) refresh = now + view.getInteger("beamTicks");
                if (view.getBoolean("spentCell")) refresh = Math.min(refresh, now + 16);
            } else if (k == Kind.NODE) view.setBoolean("inFlight", released);
            if (weapon != gun || !ItemStack.areItemStacksEqual(shown, icon)) shown = icon;
            gun = weapon;
            supply = ammo;
            revision = pack.revision();
            return shown;
        }

        int windup(LattePack pack, Kind k, ItemStack weapon, ItemStack ammo, long now) throws Throwable {
            view(pack, weapon, ammo, now);
            return LatteGuns.windup(k, weapon, ammo, now, this);
        }

        /** Negative while the feed is moving. Any extra cooldown precedes motor acceleration. */
        static int motorAge(int duration, long left, int reload, int startup) {
            if (duration - left < reload) return -1;
            return (int) Math.max(0, Math.min(startup, startup - left));
        }

        /** Both phases use the original release deadline. The seated belt is still only a preview until commit. */
        void raiseMotor(LatteActor body, ItemStack weapon, int duration, long left) throws Throwable {
            int age = motorAge(duration, left, reloadTicks, startTicks);
            if (age < 0) {
                body.combat(Beat.LOAD, held(weapon), reloadTicks);
                return;
            }
            int aim = duration - reloadTicks;
            if (gun != weapon || shown == null || supply == null || reloadTicks == 0 && motor > 0) {
                body.combat(Beat.AIM, held(weapon), aim);
                return;
            }
            if (seated == null) {
                seated = shown.copy();
                NBTTagCompound view = state(seated);
                view.setInteger("magazine", (int) api.remaining.invoke(supply));
                view.setInteger("loadedType", view.getInteger("ammoType"));
            }
            NBTTagCompound view = state(seated);
            int limit = (int) api.spinLimit.invoke(view.getInteger("mode"));
            view.setFloat("spin", Math.min(1F, age * api.spinStep / (float) limit));
            body.combat(Beat.AIM, seated, aim);
            body.syncGun(seated);
        }

        ItemStack held(ItemStack weapon) {
            return gun == weapon ? shown : weapon;
        }

        private long coolAt(NBTTagCompound view, NBTTagCompound n, long now) {
            float remaining = view.getFloat("heat") - (view.getBoolean("hot") ? .25F : 0);
            if (!(remaining > 0 && cooling > 0)) return Long.MAX_VALUE;
            return Math.max(now, Math.min(now, n.getLong("lastShot")) + 19) + (long) Math.ceil(remaining / cooling);
        }

        /** Send only end-of-spin, heat threshold and cell expiry transitions. No per-tick NBT or pack scan. */
        void settle(LatteActor actor) {
            if (refresh == Long.MAX_VALUE || actor == null) return;
            long now = actor.worldObj.getTotalWorldTime();
            if (now < refresh) return;
            refresh = Long.MAX_VALUE;
            NBTTagCompound view = state(shown), n = state(gun);
            if (view == null || n == null) return;
            if (view.hasKey("beamTicks")) {
                view.setBoolean("spentCell", false);
                int left = remaining(gun, now);
                view.setInteger("beamTicks", left);
                if (left > 0) refresh = now + left;
            } else {
                motor = 0;
                view.setFloat("spin", 0);
                float heat = cooled(n.getFloat("heat"), cooling, n.getLong("lastShot"), n.getLong("heatTick"), now);
                view.setFloat("heat", heat);
                if (heat <= .25F) view.setBoolean("hot", false);
                refresh = coolAt(view, n, now);
            }
            actor.syncGun(shown);
        }

        void clear() {
            gun = supply = shown = seated = null;
            motor = loaded = reloadTicks = startTicks = 0;
            refresh = Long.MAX_VALUE;
        }
    }

    /** Integrate a held trigger between paid shots, decaying through pauses without ticking an idle weapon. */
    static int advance(int motor, int start, int limit, int step, int interval, long delta) {
        if (delta < 0 || delta > interval + limit) return start;
        int driven = (int) Math.min(delta, interval);
        return Math.max(start, Math.min(limit, motor + driven * step) - (int) (delta - driven) * 8);
    }

    static ItemStack observerItem(ItemStack weapon, int mode, int magazine, int reserve) {
        ItemStack icon = new ItemStack(weapon.getItem(), 1, weapon.getItemDamage());
        NBTTagCompound state = new NBTTagCompound();
        state.setInteger("mode", mode);
        state.setInteger("magazine", magazine);
        state.setInteger("reserve", reserve);
        icon.setTagInfo("gtsr.weapon", state);
        return icon;
    }

    private static Api api;
    private static boolean resolved;
    private static final Set<Object> volleys = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<Field>> flights = new WeakHashMap<>();

    static boolean nativeDamage(DamageSource source) {
        return source != null && "com.miaokatze.gtsr.common.weapons.WeaponDamageSource".equals(
            source.getClass()
                .getName());
    }

    /** An unstable spark explodes inside the native detonate call, before any persistent node is admitted. */
    static float instantBonus(Entity direct) {
        if (api == null || !api.node.isInstance(direct)) return 1;
        try {
            WeakReference<Field> owner = flights.get(api.nodeProfile.invoke(direct));
            Field field = owner == null ? null : owner.get();
            return field != null && field.node == null && field.flying() ? field.bonus : 1;
        } catch (Throwable error) {
            unavailable("GTSR impact", error);
            return 1;
        }
    }

    /** A canister and its fragments share a unique immutable snapshot. Keep no world or shooter references. */
    static boolean intercept(Entity projectile, String marker) {
        if (api == null) {
            if (!"com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile".equals(
                projectile.getClass()
                    .getName())
                || !ready()) return false;
        }
        boolean node = api.node.isInstance(projectile);
        if (!node && (api.shotProfile == null || !api.shots.isInstance(projectile))) return false;
        try {
            if (node) {
                WeakReference<Field> owner = flights.get(api.nodeProfile.invoke(projectile));
                if (owner == null) return false;
                Field field = owner.get();
                if (field != null) field.open(projectile);
                projectile.setDead();
                return true;
            }
            Object snapshot = api.shotProfile.invoke(projectile);
            if (snapshot == null) return false;
            if (projectile.getEntityData()
                .hasKey(marker)) {
                // Never restore a detached spark whose terrain-capable node no longer has a session to filter it.
                if ("SINGULARITY".equals(((Enum<?>) api.shotKind.invoke(projectile)).name()))
                    return !flights.containsKey(snapshot);
                volleys.add(snapshot);
            } else if (volleys.contains(snapshot)) mark(projectile);
        } catch (Throwable error) {
            if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            if (!trackingFailed) unavailable("GTSR fragments", error);
            trackingFailed = true;
        }
        return false;
    }

    private static boolean trackingFailed;

    private static boolean ready() {
        if (!resolved) {
            try {
                api = new Api();
            } catch (ReflectiveOperationException | LinkageError | SecurityException error) {
                unavailable("GTSR", error);
            }
            resolved = true;
        }
        return api != null;
    }

    /** Native AmmoItem.onUpdate requires a player. Keep the same quiet time and refill rates on the real pack. */
    static int refill(String name) {
        if (name == null) return 0;
        return switch (name) {
            case "gtsr:MimicAmmo762Pack" -> 10;
            case "gtsr:MimicAmmo20Pack" -> 3;
            case "gtsr:MimicAmmo35Pack" -> 1;
            default -> 0;
        };
    }

    static int refill(ItemStack stack) {
        if (stack == null || stack.stackSize != 1 || stack.getItem() == null) return 0;
        int rounds = refill(Item.itemRegistry.getNameForObject(stack.getItem()));
        return rounds > 0 && stack.getItemDamage() > 0 ? rounds : 0;
    }

    static final int REFILL_STEP = 40;

    private static void stamp(NBTTagCompound data, String owner, long now) {
        data.setString("regenOwner", owner);
        data.setLong("regenTick", now);
    }

    /** Share the native AmmoItem clock so moving a pack between inventories cannot award a second refill. */
    static boolean recharge(ItemStack stack, UUID owner, long now) throws Throwable {
        int rounds = refill(stack);
        if (rounds == 0 || !ready()) return false;
        return recharge(stack, (NBTTagCompound) api.data.invoke(stack), owner.toString(), now, rounds);
    }

    static boolean recharge(ItemStack stack, NBTTagCompound data, String owner, long now, int rounds) {
        long previous = data.getLong("regenTick");
        if (owner.equals(data.getString("regenOwner")) && data.hasKey("regenTick", 4)
            && previous >= 0
            && previous <= now) {
            if (now - previous < REFILL_STEP) return false;
            stack.setItemDamage(Math.max(0, stack.getItemDamage() - rounds));
        }
        // First observation, a new owner or a rolled-back world starts a fresh interval.
        stamp(data, owner, now);
        return true;
    }

    /** Negative means GTSR would refuse this magazine. Do not replace a disputed receipt with a fresh reload. */
    static int magazine(Kind k, ItemStack weapon) {
        if (k != Kind.QLZ && k != Kind.NODE || !weapon.hasTagCompound()) return 0;
        NBTTagCompound root = weapon.getTagCompound();
        if (!root.hasKey("gtsr.weapon")) return 0;
        if (!root.hasKey("gtsr.weapon", 10)) return -1;
        NBTTagCompound state = root.getCompoundTag("gtsr.weapon");
        // The old launcher could hold twelve rounds. No valid feed can contain more payment rows than rounds.
        return state.getInteger("magazine") > (k == Kind.NODE ? 1 : 12) ? -1 : magazine(state);
    }

    // WeaponController.readablePayments is private. Match its on-disk check without invoking a player reload.
    private static int magazine(NBTTagCompound state) {
        int count = state.getInteger("magazine"), paid = state.getInteger("paidMagazine");
        if (paid < 0 || paid > count
            || state.hasKey("magazine") && !state.hasKey("magazine", 3)
            || state.hasKey("paidMagazine") && !state.hasKey("paidMagazine", 3)) return -1;
        if (!state.hasKey("magazinePayments")) return paid == 0 ? count : -1;
        if (!state.hasKey("magazinePayments", 9)) return -1;
        NBTTagList receipts = (NBTTagList) state.getTag("magazinePayments");
        int type = receipts.func_150303_d();
        if (type != 0 && type != 10 || receipts.tagCount() > paid) return -1;
        for (int i = 0; i < receipts.tagCount(); i++) {
            NBTTagCompound receipt = receipts.getCompoundTagAt(i);
            int cost = receipt.getInteger("paid");
            if (cost < 1 || cost > paid
                || !receipt.hasKey("paid", 3)
                || !receipt.hasKey("id", 8)
                || receipt.hasKey("tag") && !receipt.hasKey("tag", 10)) return -1;
            paid -= cost;
        }
        return paid == 0 ? count : -1;
    }

    private static NBTTagCompound state(ItemStack weapon) {
        return weapon.hasTagCompound() ? weapon.getTagCompound()
            .getCompoundTag("gtsr.weapon") : null;
    }

    static int selected(NBTTagCompound n) {
        return n == null || !n.hasKey("ammoType") ? -1 : n.getInteger("ammoType") == 1 ? 1 : 0;
    }

    static boolean persistent(Kind k, ItemStack gun) {
        if (k != Kind.CONTAINMENT) return k == Kind.NODE;
        NBTTagCompound n = state(gun);
        return n == null || n.getInteger("mode") != 1;
    }

    static boolean beam(ItemStack gun, long now) {
        return !persistent(Kind.CONTAINMENT, gun) && remaining(gun, now) > 0;
    }

    private static int remaining(ItemStack gun, long now) {
        if (!ready() || api.fields == null) return 0;
        try {
            return (int) api.fields.beam.invoke(gun, now);
        } catch (Throwable error) {
            unavailable("GTSR beam", error);
            return 0;
        }
    }

    static boolean matches(Kind k, ItemStack weapon, ItemStack ammo) {
        if (!ready()) return false;
        try {
            Object nativeKind = api.lookup.invoke(weapon);
            return nativeKind != null && available(k, nativeKind, state(weapon), ammo) > 0;
        } catch (Throwable error) {
            unavailable("GTSR rounds", error);
            return false;
        }
    }

    private static int available(Kind k, Object nativeKind, NBTTagCompound state, ItemStack ammo) throws Throwable {
        if (ammo == null || ammo.stackSize <= 0 || !k.pairs(kind(ammo))) return 0;
        int selected = k == Kind.CONTAINMENT ? 0 : selected(state);
        if (!(boolean) api.matches.invoke(ammo, nativeKind, Math.max(0, selected))
            && (selected >= 0 || !(boolean) api.matches.invoke(ammo, nativeKind, 1))) return 0;
        return k == Kind.NODE ? ammo.stackSize : (int) api.remaining.invoke(ammo);
    }

    static double speed(ItemStack gun) throws Throwable {
        Object kind = api.lookup.invoke(gun);
        return (double) api.speed.invoke(kind, (int) api.mode.invoke(gun, kind));
    }

    static double gravity(ItemStack gun) throws Throwable {
        Object kind = api.lookup.invoke(gun);
        return (double) api.gravity.invoke(kind, (int) api.mode.invoke(gun, kind));
    }

    static double rise(LatteActor body, EntityLivingBase target, ItemStack gun) throws Throwable {
        return rise(
            Math.hypot(target.posX - body.posX, target.posZ - body.posZ),
            target.posY + target.height * .55 - body.posY - body.getEyeHeight(),
            speed(gun),
            gravity(gun));
    }

    /** GTSR launches half a block along the look ray, then applies gravity after each full flight tick. */
    static double rise(double horizontal, double vertical, double speed, double gravity) {
        if (!(speed > 0)) return Double.NaN;
        double height = vertical;
        for (int step = 0; step < 8; step++) {
            double ticks = Math.max(0, (Math.hypot(horizontal, height) - .5) / speed);
            double whole = Math.floor(ticks);
            height = vertical + gravity * whole * (ticks - (whole + 1) / 2);
        }
        return height;
    }

    /** Passive cooling can be calculated at the next attempted burst, even if the gun was put away. */
    static float cooled(float heat, float rate, long last, long updated, long now) {
        long quiet = Math.max(Math.min(updated, now), Math.min(last, now) + 19);
        return Math.max(0, Math.min(1, heat) - Math.min(1000, Math.max(0, now - quiet)) * rate);
    }

    private static float heat(NBTTagCompound n, Object nativeKind, long now) throws Throwable {
        return cooled(
            n.getFloat("heat"),
            (float) api.cool.invoke(nativeKind),
            n.getLong("lastShot"),
            n.getLong("heatTick"),
            now);
    }

    /** A transferred weapon may still be closing its latch. Like GTSR, discard foreign-world deadlines. */
    static int latch(NBTTagCompound n, long now) {
        return latch(n, now, 44);
    }

    static int latch(NBTTagCompound n, long now, int reloadTicks) {
        if (n == null || !n.hasKey("feedReady", 4)) return 0;
        long left = n.getLong("feedReady") - now;
        return left > 0 && left <= reloadTicks ? (int) left : 0;
    }

    // Native resizeLauncher may leave excess rounds if their original mimic pack cannot accept a refund.
    // Only the player can settle that refund. Latte can fire these rounds, never top them up.
    static boolean fits(Kind kind, int rounds, int capacity, int legacy) {
        return rounds >= 0 && rounds <= (kind == Kind.QLZ ? Math.max(capacity, legacy) : capacity);
    }

    static boolean linked(ItemStack gun, ItemStack ammo) {
        if (ammo == null || !ammo.hasTagCompound() || !gun.hasTagCompound()) return false;
        String id = ammo.getTagCompound()
            .getCompoundTag("gtsr.weapon")
            .getString("id");
        return !id.isEmpty() && id.equals(
            gun.getTagCompound()
                .getCompoundTag("gtsr.weapon")
                .getString("loadedPack"));
    }

    static int windup(Kind k, ItemStack gun, ItemStack ammo, long now) throws Throwable {
        return windup(k, gun, ammo, now, null);
    }

    private static int windup(Kind k, ItemStack gun, ItemStack ammo, long now, Observer observer) throws Throwable {
        if (!ready()) return -1;
        Object nativeKind = api.lookup.invoke(gun);
        if (nativeKind == null) return -1;
        int mode = (int) api.mode.invoke(gun, nativeKind);
        if (!api.supports(k, mode) || k == Kind.QLZ && mode == 1 && trackingFailed) return -1;
        NBTTagCompound n = state(gun);
        int closing = latch(n, now, api.reloadTicks.getInt(nativeKind));
        int delay = k == Kind.NODE ? mode == 1 ? api.charge : api.draw : 4;
        if (n != null) delay = Math.max(delay, cooldown(n, now));
        if (k == Kind.CONTAINMENT && beam(gun, now)) return delay;
        if (n != null) {
            if (n.getBoolean("hot") && !(k == Kind.LM12 && mode == 1) && heat(n, nativeKind, now) > .25F) return -1;
            if (k == Kind.QLZ || k == Kind.NODE) {
                int loaded = magazine(k, gun);
                if (!fits(k, loaded, (int) api.capacity.invoke(nativeKind, mode), api.legacyFeed)) return -1;
                if (loaded > 0) return Math.max(delay, closing);
            }
        }
        int units = available(k, nativeKind, n, ammo);
        if (units <= 0) return -1;
        if (k == Kind.NODE || k == Kind.CONTAINMENT) return delay;
        if (k == Kind.QLZ) {
            int reload = api.loadTime(nativeKind, mode, units);
            return reload <= 0 ? -1 : Math.max(reload, closing);
        }
        int spin = k == Kind.LM12 ? ((int) api.spinStart.invoke(mode) + api.spinStep - 1) / api.spinStep : 0;
        if (observer != null) {
            observer.reloadTicks = 0;
            observer.startTicks = spin;
        }
        // The player controller cannot drive the motor until the belt is seated and latched.
        if (linked(gun, ammo)) return Math.max(closing + spin, cooldown(n, now));
        int loadedBelt = observer == null ? 0 : observer.loaded;
        int reload = api.reload == null ? 50 : (int) api.reload.invoke(nativeKind, mode, loadedBelt, units);
        if (observer != null) observer.reloadTicks = reload;
        return reload > 0 ? Math.max(reload, closing) + spin : -1;
    }

    static int cooldown(NBTTagCompound n, long now) {
        long left = n.getLong("nextShot") - now;
        return left > 0 && left <= 80 ? (int) left : 0;
    }

    private static String packId(ItemStack stack) throws Throwable {
        NBTTagCompound state = (NBTTagCompound) api.data.invoke(stack);
        if (state.getString("id")
            .isEmpty())
            state.setString(
                "id",
                UUID.randomUUID()
                    .toString());
        return state.getString("id");
    }

    /** Keep GTSR's payment receipts so a later player-driven mode switch refunds only unspent, paid rounds. */
    private static boolean chamber(Kind k, Object nativeKind, NBTTagCompound n, ItemStack ammo, int mode, int economy,
        Random rng) throws Throwable {
        int capacity = (int) api.capacity.invoke(nativeKind, mode);
        int count = magazine(n);
        if (!fits(k, count, capacity, api.legacyFeed)) return false;
        if (count == 0) {
            count = Math.min(capacity, available(k, nativeKind, n, ammo));
            if (count < 1) return false;
            int charge = (int) api.paid.invoke(count, economy, rng);
            int type = (boolean) api.matches.invoke(ammo, nativeKind, 1) ? 1 : 0;
            n.setInteger("loadedType", type);
            if (!(boolean) api.debit.invoke(ammo, charge)) return false;
            NBTTagList paid = new NBTTagList();
            if (charge > 0) {
                NBTTagCompound payment = new NBTTagCompound();
                payment.setString("id", packId(ammo));
                payment.setInteger("paid", charge);
                if (ammo.hasTagCompound()) payment.setTag(
                    "tag",
                    ammo.getTagCompound()
                        .copy());
                paid.appendTag(payment);
            }
            n.setTag("magazinePayments", paid);
            n.setInteger("paidMagazine", charge);
            n.setInteger("magazine", count);
        }
        return spendRound(n);
    }

    /** One successful shot retires at most one paid unit, oldest receipt first, even on legacy feeds. */
    static boolean spendRound(NBTTagCompound n) {
        int count = magazine(n);
        if (count <= 0) return false;
        n.setInteger("magazine", count - 1);
        if (n.getInteger("paidMagazine") > 0) {
            n.setInteger("paidMagazine", n.getInteger("paidMagazine") - 1);
            NBTTagList paid = n.getTagList("magazinePayments", 10);
            NBTTagCompound receipt = paid.getCompoundTagAt(0);
            int left = receipt.getInteger("paid") - 1;
            if (left == 0) paid.removeTag(0);
            else receipt.setInteger("paid", left);
        }
        return true;
    }

    /** Stage the native magazine and ammunition edits on copies. A cancelled spawn must not spend either. */
    static int prepare(LatteSession s, EntityLivingBase target, Kind k, Shot pending, long time) throws Throwable {
        ItemStack gun = pending.weapon;
        LatteActor body = s.body;
        if (!ready() || s.weapons.inFlight(k)) return -1;
        Object nativeKind = api.lookup.invoke(gun);
        if (nativeKind == null) return -1;
        int mode = (int) api.mode.invoke(gun, nativeKind);
        if (!api.supports(k, mode) || k == Kind.QLZ && mode == 1 && trackingFailed) return -1;
        long now = body.worldObj.getTotalWorldTime();
        NBTTagCompound n = (NBTTagCompound) api.data.invoke(gun);
        if (cooldown(n, now) != 0 || latch(n, now, api.reloadTicks.getInt(nativeKind)) > 0) return -1;
        n.removeTag("feedReady");
        int interval = k == Kind.LM12 ? (int) api.spinInterval.invoke(s.weapons.observer.spin(mode, now), mode)
            : (int) api.interval.invoke(nativeKind, mode);
        boolean reserve = pending.reserve;
        boolean magazine = k == Kind.QLZ || k == Kind.NODE;
        int count = magazine ? magazine(n) : 0;
        int capacity = (int) api.capacity.invoke(nativeKind, mode);
        if (!fits(k, count, capacity, api.legacyFeed)) return -1;
        boolean prepaid = k == Kind.CONTAINMENT && beam(gun, now);
        ItemStack rounds = count > 0 || prepaid ? null : pending.ammo;
        if (count == 0 && !prepaid && available(k, nativeKind, n, rounds) <= 0) return -1;
        int type = count > 0 ? n.getInteger("loadedType")
            : prepaid ? 0 : (boolean) api.matches.invoke(rounds, nativeKind, 1) ? 1 : 0;
        if (type < 0 || type > 1) return -1;
        if (!n.hasKey("ammoType")) n.setInteger("ammoType", type);
        n.setInteger("loadedType", type);
        if (k == Kind.CONTAINMENT) {
            if (!prepaid && !reserve) {
                if (!(boolean) api.debit.invoke(rounds, 1)) return -1;
                if (mode == 1) n.setLong("beamStart", now);
            }
        } else if (k == Kind.NODE) {
            if (!core(n, rounds, reserve)) return -1;
        } else if (k == Kind.QLZ) {
            if (reserve) {
                // Preserve the real magazine and receipts. Waived rounds exist only in the session's feed clock.
                pending.feedCapacity = capacity;
                pending.feedReload = api.loadTime(nativeKind, mode, capacity);
            } else if (!chamber(k, nativeKind, n, rounds, mode, api.books.economy(gun), body.getRNG())) return -1;
        } else {
            boolean limited = !(k == Kind.LM12 && mode == 1);
            float value = heat(n, nativeKind, now);
            if (limited && n.getBoolean("hot") && value > .25F) return -1;
            value = Math.min(1, value + (k == Kind.LM12 ? .00625F : .04F));
            int cost = reserve ? 0 : (int) api.paid.invoke(1, api.books.economy(gun), body.getRNG());
            if (!(boolean) api.debit.invoke(rounds, cost)) return -1;
            n.setString("loadedPack", packId(rounds));
            ((NBTTagCompound) api.data.invoke(rounds)).setBoolean("chain", true);
            n.setFloat("heat", value);
            n.setLong("heatTick", now);
            n.setBoolean("hot", value >= 1 && limited);
        }
        if (rounds != null && k != Kind.NODE
            && k != Kind.CONTAINMENT
            && type == 0
            && (int) api.remaining.invoke(rounds) == 0) rounds.stackSize = 0;
        if (refill(rounds) > 0) stamp(
            (NBTTagCompound) api.data.invoke(rounds),
            s.bond.owner.toString(),
            s.owner.worldObj.getTotalWorldTime());
        float bonus = multiplier(s.growth.training, true);
        double dx = target.posX - body.posX, dz = target.posZ - body.posZ;
        double dy = target.posY + target.height * .55 - body.posY - body.getEyeHeight();
        if (k == Kind.QLZ) dy += .0175 * (dx * dx + dz * dz) / 9;
        if (k == Kind.NODE) dy = rise(body, target, gun);
        if (!Double.isFinite(dy)) return -1;
        body.rotationYawHead = body.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        body.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        if (k == Kind.CONTAINMENT) {
            pending.field = new Field(body, gun, nativeKind, mode, now, bonus);
            if (pending.field.end == null) return -1;
        } else {
            float damage = k == Kind.NODE ? 0 : api.damage(nativeKind, mode, gun) * bonus;
            float penetration = k == Kind.NODE ? 0 : (float) api.penetration.invoke(nativeKind, gun);
            int fire = k == Kind.NODE ? 0 : api.books.fireLevel(gun);
            Entity shot = (Entity) api.bullet.invoke(body.worldObj, body, nativeKind, damage, penetration, fire);
            api.freeze.invoke(shot, gun);
            api.setMode.invoke(shot, mode);
            api.critical.invoke(shot, type == 1);
            mark(shot);
            if (k == Kind.NODE) pending.field = new Field(shot, now, bonus);
            else pending.projectile = shot;
        }
        n.setLong("lastShot", now);
        n.setLong("nextShot", now + interval);
        n.setInteger("shotInterval", interval);
        return interval;
    }

    /** A migrated paid core outranks a loose core. Neither a waived shot nor a loose core creates a receipt. */
    static boolean core(NBTTagCompound n, ItemStack rounds, boolean reserve) {
        int count = magazine(n);
        if (count == 1) return reserve || spendRound(n);
        if (count != 0 || rounds == null || rounds.stackSize < 1) return false;
        if (!reserve) rounds.stackSize--;
        return true;
    }

    static void sound(LatteActor body, Kind k) {
        String sound = switch (k) {
            case LM12 -> "gtsr:weapons.gatling_fire";
            case T20 -> "gtsr:weapons.autocannon_fire";
            case QLZ -> "gtsr:weapons.qlz04_fire";
            case NODE -> "gtsr:weapons.singularity_open";
            case CONTAINMENT -> "gtsr:weapons.containment_pulse";
            default -> throw new IllegalArgumentException(k.name());
        };
        body.worldObj.playSoundAtEntity(body, sound, .5F, 1);
    }

    /**
     * A spark flies as GTSR's projectile. Keep the node it creates at impact out of the world: its unfiltered
     * onUpdate harvests terrain and moves bystanders. A containment pulse likewise requires an actual player in
     * GTSR's owner lookup. Both therefore share the session's hostile-only area scan and native damage methods.
     */
    static final class Field {

        Field older;
        private final World world;
        private final float bonus;
        private final Entity spark;
        private final Object frozen;
        private Entity node;
        private ItemStack icon;
        private Vec3 muzzle, end;
        private long start;
        private int duration;
        private double radius;
        private float damage;
        private DamageSource source;
        private java.util.List<EntityLivingBase> beam;
        private Object effect;

        Field(Entity spark, long now, float bonus) throws Throwable {
            this.spark = spark;
            world = spark.worldObj;
            this.bonus = bonus;
            start = now;
            frozen = api.shotProfile.invoke(spark);
        }

        Field(LatteActor body, ItemStack gun, Object kind, int mode, long now, float bonus) throws Throwable {
            spark = null;
            world = body.worldObj;
            this.bonus = bonus;
            start = now;
            frozen = api.capture.invoke(gun);
            Fields f = api.fields;
            source = ((DamageSource) f.source.invoke("gtsr.radiation", body, body, f.looting.getInt(frozen)))
                .setDamageBypassesArmor();
            damage = (float) f.radiation.invoke(frozen, mode) * bonus;
            if (mode == 1) beam = new java.util.ArrayList<>();
            else {
                radius = (int) f.radius.invoke(frozen);
                duration = (int) f.lifetime.invoke(frozen, f.ticks);
            }
            Vec3 eye = Vec3.createVectorHelper(body.posX, body.posY + body.getEyeHeight(), body.posZ);
            Vec3 look = body.getLookVec();
            muzzle = eye.addVector(look.xCoord * .5, look.yCoord * .5, look.zCoord * .5);
            if (clip(eye, muzzle) != null) return;
            Vec3 aim = muzzle.addVector(look.xCoord * f.range, look.yCoord * f.range, look.zCoord * f.range);
            MovingObjectPosition block = clip(muzzle, aim);
            Vec3 wall = block == null ? null : block.hitVec;
            end = wall == null ? aim : wall;
            AxisAlignedBB path = box(muzzle)
                .addCoord(end.xCoord - muzzle.xCoord, end.yCoord - muzzle.yCoord, end.zCoord - muzzle.zCoord)
                .expand(.4, .4, .4);
            for (Object o : candidates(path)) {
                if (!(o instanceof EntityLivingBase target) || target == body
                    || !target.isEntityAlive()
                    || !target.canBeCollidedWith()) continue;
                AxisAlignedBB bounds = (AxisAlignedBB) f.bounds.invoke(target);
                Vec3 hit = (Vec3) f.intercept.invoke(bounds, muzzle, end, beam != null ? .4 : .1);
                if (hit == null || wall != null && (boolean) f.behind.invoke(bounds, muzzle, wall)
                    || !(boolean) f.exposed.invoke(world, hit, bounds)) continue;
                if (beam != null) beam.add(target);
                else if (muzzle.squareDistanceTo(hit) < muzzle.squareDistanceTo(end)) end = hit;
            }
            effect = f.effect(body, kind, mode, muzzle, end);
            if (beam == null && end == wall) end = (Vec3) f.origin.invoke(block, end);
        }

        private MovingObjectPosition clip(Vec3 a, Vec3 b) {
            return world.func_147447_a(Vec3.createVectorHelper(a.xCoord, a.yCoord, a.zCoord), b, false, true, false);
        }

        private static AxisAlignedBB box(Vec3 v) {
            return AxisAlignedBB.getBoundingBox(v.xCoord, v.yCoord, v.zCoord, v.xCoord, v.yCoord, v.zCoord);
        }

        private java.util.List<?> candidates(AxisAlignedBB area) throws Throwable {
            return world
                .getEntitiesWithinAABB(EntityLivingBase.class, (AxisAlignedBB) api.fields.candidates.invoke(area));
        }

        boolean admit() {
            if (spark == null) return end != null;
            flights.put(frozen, new WeakReference<>(this));
            return world.spawnEntityInWorld(spark) && !spark.isDead;
        }

        void cancel() {
            if (spark != null) spark.setDead();
        }

        boolean active() {
            return beam == null;
        }

        boolean flying() {
            return spark != null && !spark.isDead;
        }

        Kind kind() {
            return spark == null ? Kind.CONTAINMENT : Kind.NODE;
        }

        void release(LatteSession s) throws Throwable {
            if (spark != null) {
                icon = s.weapons.observer.shown;
                return;
            }
            if (beam != null) {
                for (EntityLivingBase mob : beam) if (hostile(s, mob)) api.fields.hit.invoke(source, mob, damage);
            }
            api.fields.send.invoke(world, effect);
        }

        private void open(Entity impact) {
            if (spark.isDead || node != null) return;
            node = impact;
            end = Vec3.createVectorHelper(node.posX, node.posY, node.posZ);
            start = world.getTotalWorldTime();
        }

        boolean tick(LatteSession s, long time) {
            long age = world.getTotalWorldTime() - start;
            if (s.body == null || s.body.worldObj != world || s.growth.trial.busy() || s.bond.stay || age < 0) {
                cancel();
                return false;
            }
            try {
                if (spark != null) {
                    if (!spark.isDead && age <= 400) return true;
                    cancel();
                    if (icon != null) {
                        state(icon).setBoolean("inFlight", false);
                        s.body.syncGun(icon);
                        icon = null;
                    }
                    if (node == null) return false; // charged shot already exploded on impact, or projectile was lost
                    if (duration == 0) {
                        radius = (double) api.reach.invoke(node);
                        duration = (int) api.duration.invoke(node);
                        damage = (float) api.dot.invoke(node) * bonus;
                    }
                }
                if (age > duration) return false;
                if (age == 0 || node == null && age % api.fields.period != 0) return true;
                if (world instanceof WorldServer server && (node == null || age % 4 == 0)) server.func_147487_a(
                    node == null ? "enchantmenttable" : "portal",
                    end.xCoord,
                    end.yCoord,
                    end.zCoord,
                    10,
                    .55,
                    .55,
                    .55,
                    .2);
                pulse(s, age);
                return age < duration;
            } catch (Throwable error) {
                if (error instanceof Error fatal) throw fatal;
                throw new IllegalStateException("GTSR field", error);
            }
        }

        private void pulse(LatteSession s, long age) throws Throwable {
            double x = end.xCoord, y = end.yCoord, z = end.zCoord;
            boolean finish = node != null && age == duration;
            double blast = finish ? (double) api.blast.invoke(node) : 0;
            double r = Math.max(radius, blast);
            Fields f = api.fields;
            if (finish) world.playSoundEffect(x, y, z, "gtsr:weapons.singularity_close", .5F, 1);
            for (Object o : candidates(box(end).expand(r, r, r))) {
                if (!(o instanceof EntityLivingBase mob) || !hostile(s, mob)) continue;
                double distance = (double) f.distance.invoke(mob, x, y, z);
                if (distance > r * r || !(boolean) f.exposed.invoke(world, end, f.bounds.invoke(mob))) continue;
                if (node == null) {
                    if (f.pulses.claim(world, world.getTotalWorldTime(), s.body.getUniqueID(), mob.getUniqueID()))
                        f.hit.invoke(source, mob, damage);
                    continue;
                }
                if (distance <= radius * radius) {
                    if (!(boolean) f.anchored.invoke(mob)) {
                        double dx = x - mob.posX, dy = y - mob.posY - mob.height * .5, dz = z - mob.posZ;
                        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (length >= .1) {
                            double pull = (.075 + .085 * Math.max(0, 1 - length / radius)) / length;
                            mob.addVelocity(pull * dx, pull * dy, pull * dz);
                        }
                    }
                    if (age % 20 == 0) f.hurt.invoke(node, mob, damage, false, false);
                }
                if (finish && distance <= blast * blast) {
                    f.hurt.invoke(node, mob, (float) api.burst.invoke(node, false) * bonus, false, true);
                    f.hurt.invoke(node, mob, (float) api.burst.invoke(node, true) * bonus, true, true);
                }
            }
        }
    }
}

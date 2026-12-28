// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteWeapons.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Collections;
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
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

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

        int economy(ItemStack gun) throws Throwable {
            return (int) level.invoke(gun, saving);
        }

        int fireLevel(ItemStack gun) throws Throwable {
            // EntityWeaponProjectile takes ranks of five seconds, including the piercing exclusion.
            if (seconds != null) return (int) seconds.invoke(gun) / 5;
            return (int) level.invoke(gun, piercing) > 0 ? 0 : (int) level.invoke(gun, fire);
        }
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
        final MethodHandle reload = reloadMethod();
        final Inventory inventory = inventory();
        final int legacyFeed = legacyFeed();
        final BulletBooks books = new BulletBooks(
            enchant,
            "com.miaokatze.miaokatzecore.api.firearm.FirearmEnchantments");
        final MethodHandle damage = damageMethod();
        final MethodHandle shotProfile = profileMethod();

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
            if (mode == 0 || kind == Kind.NODE) return true;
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
        final MethodHandle profile = constructor(
            node,
            World.class,
            double.class,
            double.class,
            double.class,
            UUID.class,
            boolean.class,
            snapshot,
            boolean.class);
        final MethodHandle reach = virtualMethod(node, "absorptionRadius", double.class);
        final MethodHandle blast = virtualMethod(node, "explosionRadius", double.class);
        final MethodHandle duration = virtualMethod(node, "duration", int.class);
        final MethodHandle dot = virtualMethod(node, "dotDamage", float.class);
        final MethodHandle burst = virtualMethod(node, "explosionDamage", float.class, boolean.class);

        Api() throws ReflectiveOperationException {}
    }

    /** Read the same linked-pack and round totals as the observer packet, without creating a player session. */
    private static final class Inventory {

        final MethodHandle create, populate;
        final java.lang.reflect.Field mode, type, magazine, reserve;

        Inventory(Class<?> controller, Class<?> kind, Class<?> snapshot) throws ReflectiveOperationException {
            create = constructor(snapshot);
            var read = controller
                .getDeclaredMethod("inventoryState", snapshot, ItemStack[].class, kind, NBTTagCompound.class);
            read.setAccessible(true);
            populate = MethodHandles.lookup()
                .unreflect(read);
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

    /** Cache only display stacks. A stable stack identity keeps a sustained reload on the original animation clock. */
    static final class Observer {

        private ItemStack gun, supply, shown;
        private int revision, loaded;

        ItemStack view(LattePack pack, ItemStack weapon, ItemStack ammo) throws Throwable {
            if (!ready() || api.inventory == null) return weapon;
            if (gun == weapon && supply == ammo && revision == pack.revision()) return shown;
            Inventory inventory = api.inventory;
            Object kind = api.lookup.invoke(weapon);
            int mode = (int) api.mode.invoke(weapon, kind);
            NBTTagCompound state = weapon.hasTagCompound() ? weapon.getTagCompound()
                .getCompoundTag("gtsr.weapon") : new NBTTagCompound();
            int old = state.getInteger("loadedType") == 1 ? 1 : 0;
            int type = ammo == null ? old : (boolean) api.matches.invoke(ammo, kind, 1) ? 1 : 0;
            int end = LatteLoadout.end(pack);
            ItemStack[] items = new ItemStack[1 + end - LattePack.CARGO];
            if (pack.canTake(LattePack.AMMO)) items[0] = pack.getStackInSlot(LattePack.AMMO);
            for (int i = LattePack.CARGO; i < end; i++)
                if (pack.canTake(i)) items[i - LattePack.CARGO + 1] = pack.getStackInSlot(i);
            Object before = inventory.snapshot(items, kind, mode, old, state);
            Object selected = type == old ? before : inventory.snapshot(items, kind, mode, type, state);
            loaded = inventory.magazine.getInt(before);
            ItemStack icon = observerItem(weapon, mode, loaded, inventory.reserve.getInt(selected));
            if (weapon != gun || !ItemStack.areItemStacksEqual(shown, icon)) shown = icon;
            gun = weapon;
            supply = ammo;
            revision = pack.revision();
            return shown;
        }

        int windup(LattePack pack, Kind k, ItemStack weapon, ItemStack ammo, long now) throws Throwable {
            view(pack, weapon, ammo);
            return LatteGuns.windup(k, weapon, ammo, now, loaded);
        }

        ItemStack held(ItemStack weapon) {
            return gun == weapon ? shown : weapon;
        }

        void clear() {
            gun = supply = shown = null;
            loaded = 0;
        }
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

    /** A canister and its fragments share a unique immutable snapshot. Keep no world or shooter references. */
    static void trackFragments(Entity projectile, String marker) {
        if (api == null) {
            if (!"com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile".equals(
                projectile.getClass()
                    .getName())
                || !ready()) return;
        }
        if (api.shotProfile == null || !api.shots.isInstance(projectile)) return;
        try {
            Object snapshot = api.shotProfile.invoke(projectile);
            if (snapshot == null) return;
            if (projectile.getEntityData()
                .hasKey(marker)) volleys.add(snapshot);
            else if (volleys.contains(snapshot)) mark(projectile);
        } catch (Throwable error) {
            if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            if (!trackingFailed) unavailable("GTSR fragments", error);
            trackingFailed = true;
        }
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

    private static int available(Kind k, Object nativeKind, ItemStack ammo) throws Throwable {
        if (!k.pairs(kind(ammo))) return 0;
        if (!(boolean) api.matches.invoke(ammo, nativeKind, 0) && !(boolean) api.matches.invoke(ammo, nativeKind, 1))
            return 0;
        return k == Kind.NODE ? ammo.stackSize : (int) api.remaining.invoke(ammo);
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
        long left = n.getLong("feedReady") - now;
        return left > 0 && left <= 44 ? (int) left : 0;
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
        return windup(k, gun, ammo, now, 0);
    }

    private static int windup(Kind k, ItemStack gun, ItemStack ammo, long now, int loadedBelt) throws Throwable {
        if (!ready()) return -1;
        Object nativeKind = api.lookup.invoke(gun);
        if (nativeKind == null) return -1;
        int mode = (int) api.mode.invoke(gun, nativeKind);
        if (!api.supports(k, mode) || k == Kind.QLZ && mode == 1 && trackingFailed) return -1;
        NBTTagCompound n = gun.hasTagCompound() ? gun.getTagCompound()
            .getCompoundTag("gtsr.weapon") : null;
        if (n != null) {
            if (n.getBoolean("hot") && !(k == Kind.LM12 && mode == 1) && heat(n, nativeKind, now) > .25F) return -1;
            if (k == Kind.QLZ || k == Kind.NODE) {
                int loaded = magazine(k, gun);
                if (!fits(k, loaded, (int) api.capacity.invoke(nativeKind, mode), api.legacyFeed)) return -1;
                if (loaded > 0) return k == Kind.QLZ ? Math.max(4, latch(n, now)) : 4;
            }
        }
        int units = available(k, nativeKind, ammo);
        if (units <= 0) return -1;
        if (k == Kind.NODE) return 100;
        if (k == Kind.QLZ) {
            int reload = api.loadTime(nativeKind, mode, units);
            return reload <= 0 ? -1 : n == null ? reload : Math.max(reload, latch(n, now));
        }
        int spin = k == Kind.LM12 ? mode == 1 ? 10 : 20 : 0;
        if (linked(gun, ammo)) return spin;
        if (api.reload == null) return 50 + spin;
        int reload = (int) api.reload.invoke(nativeKind, mode, loadedBelt, units);
        return reload > 0 ? Math.max(reload, spin) : -1;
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
            count = Math.min(capacity, available(k, nativeKind, ammo));
            if (count < 1) return false;
            int charge = (int) api.paid.invoke(count, economy, rng);
            int type = (boolean) api.matches.invoke(ammo, nativeKind, 1) ? 1 : 0;
            n.setInteger("loadedType", type);
            n.setInteger("ammoType", type);
            if (k == Kind.NODE) ammo.stackSize -= charge;
            else if (!(boolean) api.debit.invoke(ammo, charge)) return false;
            NBTTagList paid = new NBTTagList();
            if (charge > 0) {
                NBTTagCompound payment = new NBTTagCompound();
                payment.setString("id", k == Kind.NODE ? "" : packId(ammo));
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
        if (k == Kind.NODE && s.weapons.field != null) return -1;
        ItemStack gun = pending.weapon;
        LatteActor body = s.body;
        Object nativeKind = api.lookup.invoke(gun);
        int mode = (int) api.mode.invoke(gun, nativeKind);
        if (!api.supports(k, mode) || k == Kind.QLZ && mode == 1 && trackingFailed) return -1;
        int interval = Math.max(4, (int) api.interval.invoke(nativeKind, mode));
        long now = body.worldObj.getTotalWorldTime();
        NBTTagCompound n = (NBTTagCompound) api.data.invoke(gun);
        if (n.getLong("nextShot") > now && n.getLong("nextShot") <= now + 20) return -1;
        if (k == Kind.QLZ) {
            if (latch(n, now) > 0) return -1;
            n.removeTag("feedReady");
        }
        int saving = k == Kind.NODE ? 0 : api.books.economy(gun);
        boolean magazine = k == Kind.QLZ || k == Kind.NODE;
        boolean reserve = s.bond.charm(LatteCharm.Kind.RESERVE);
        ItemStack rounds = magazine && n.getInteger("magazine") > 0 ? null : pending.ammo;
        boolean critical;
        if (magazine && reserve) {
            // A sample is never loaded into the physical chamber. A later mode switch can only refund paid ammo.
            int count = magazine(n);
            int capacity = (int) api.capacity.invoke(nativeKind, mode);
            if (!fits(k, count, capacity, api.legacyFeed)) return -1;
            if (count == 0 && available(k, nativeKind, rounds) == 0) return -1;
            critical = count == 0 ? (boolean) api.matches.invoke(rounds, nativeKind, 1)
                : n.getInteger("loadedType") == 1;
            if (k == Kind.NODE) interval = 100;
            else {
                pending.feedCapacity = capacity;
                pending.feedReload = api.loadTime(nativeKind, mode, capacity);
            }
        } else if (magazine) {
            if (!chamber(k, nativeKind, n, rounds, mode, saving, body.getRNG())) return -1;
            critical = n.getInteger("loadedType") == 1;
            if (k == Kind.NODE) interval = 100;
        } else {
            if (available(k, nativeKind, rounds) == 0) return -1;
            float value = Math.min(1, heat(n, nativeKind, now) + (k == Kind.LM12 ? .00625F : .04F));
            int cost = reserve ? 0 : (int) api.paid.invoke(1, saving, body.getRNG());
            if (!(boolean) api.debit.invoke(rounds, cost)) return -1;
            int type = (boolean) api.matches.invoke(rounds, nativeKind, 1) ? 1 : 0;
            critical = type == 1;
            n.setInteger("loadedType", type);
            n.setInteger("ammoType", type);
            n.setString("loadedPack", packId(rounds));
            ((NBTTagCompound) api.data.invoke(rounds)).setBoolean("chain", true);
            n.setFloat("heat", value);
            n.setLong("heatTick", now);
            n.setBoolean("hot", value >= 1 && !(k == Kind.LM12 && mode == 1));
        }
        if (rounds != null && k != Kind.NODE
            && (int) api.remaining.invoke(rounds) == 0
            && !(boolean) api.matches.invoke(rounds, nativeKind, 1)) rounds.stackSize = 0;
        // This is still the staged copy. A cancelled projectile leaves the live pack's clock unchanged.
        if (refill(rounds) > 0) stamp(
            (NBTTagCompound) api.data.invoke(rounds),
            s.bond.owner.toString(),
            s.owner.worldObj.getTotalWorldTime());
        float bonus = multiplier(s.growth.training, true);
        if (k == Kind.NODE) {
            pending.field = new Field(body, target, gun, time, critical, bonus);
        } else {
            double dx = target.posX - body.posX, dz = target.posZ - body.posZ;
            double dy = target.posY + target.height * .55 - body.posY - body.getEyeHeight();
            if (k == Kind.QLZ) dy += .0175 * (dx * dx + dz * dz) / 9;
            body.rotationYawHead = body.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            body.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
            float damage = api.damage(nativeKind, mode, gun) * bonus;
            float penetration = (float) api.penetration.invoke(nativeKind, gun);
            int fire = api.books.fireLevel(gun);
            Entity shot = (Entity) api.bullet.invoke(body.worldObj, body, nativeKind, damage, penetration, fire);
            api.freeze.invoke(shot, gun);
            api.setMode.invoke(shot, mode);
            api.critical.invoke(shot, critical);
            mark(shot);
            pending.projectile = shot;
        }
        n.setLong("lastShot", now);
        n.setLong("nextShot", now + interval);
        n.setInteger("shotInterval", interval);
        return interval;
    }

    static void sound(LatteActor body, Kind k) {
        String sound = switch (k) {
            case LM12 -> "gtsr:weapons.gatling_fire";
            case T20 -> "gtsr:weapons.autocannon_fire";
            case QLZ -> "gtsr:weapons.qlz04_fire";
            case NODE -> "gtsr:weapons.singularity_open";
            default -> throw new IllegalArgumentException(k.name());
        };
        body.worldObj.playSoundAtEntity(body, sound, .5F, 1);
    }

    /**
     * The native node pulls allies, players, loose items and can harvest builds. Sample its profile without spawning
     * it.
     */
    static final class Field {

        private final World world;
        private final double x, y, z, radius, blast;
        private final float damage, finish;
        private final long start, end;

        Field(LatteActor actor, EntityLivingBase enemy, ItemStack gun, long now, boolean critical, float bonus)
            throws Throwable {
            world = actor.worldObj;
            x = enemy.posX;
            y = enemy.posY + enemy.height * .5;
            z = enemy.posZ;
            Object profile = api.profile
                .invoke(world, x, y, z, actor.getUniqueID(), critical, api.capture.invoke(gun), false);
            radius = (double) api.reach.invoke(profile);
            blast = (double) api.blast.invoke(profile);
            damage = (float) api.dot.invoke(profile) * bonus;
            finish = ((float) api.burst.invoke(profile, false) + (float) api.burst.invoke(profile, true)) * bonus;
            start = now;
            end = now + (int) api.duration.invoke(profile);
        }

        boolean tick(LatteSession s, long now) {
            if (s.body == null || s.body.worldObj != world || s.growth.trial.busy() || s.bond.stay || now < start)
                return false;
            if (now < end && (now - start) % 4 != 0) return true;
            if (now >= end) world.playSoundEffect(x, y, z, "gtsr:weapons.singularity_close", .5F, 1);
            if (world instanceof WorldServer server) server
                .func_147487_a(now < end ? "portal" : "largeexplode", x, y, z, now < end ? 10 : 4, .55, .55, .55, .2);
            double reach = now >= end ? blast : radius;
            for (Object o : world.getEntitiesWithinAABB(
                EntityLivingBase.class,
                AxisAlignedBB.getBoundingBox(x - reach, y - reach, z - reach, x + reach, y + reach, z + reach))) {
                if (!(o instanceof EntityLivingBase mob) || !hostile(s, mob)) continue;
                double dx = x - mob.posX, dy = y - mob.posY - mob.height * .5, dz = z - mob.posZ;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist > reach) continue;
                if (world.func_147447_a(
                    Vec3.createVectorHelper(x, y, z),
                    Vec3.createVectorHelper(mob.posX, mob.posY + mob.height * .5, mob.posZ),
                    false,
                    true,
                    false) != null) continue;
                if (now >= end) mob.attackEntityFrom(
                    DamageSource.causeMobDamage(s.body)
                        .setExplosion(),
                    finish);
                else {
                    if (dist > .1) mob.addVelocity(.3 * dx / dist, .3 * dy / dist, .3 * dz / dist);
                    if (now > start && (now - start) % 20 == 0)
                        mob.attackEntityFrom(DamageSource.causeMobDamage(s.body), damage);
                }
            }
            return now < end;
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteDominion.read;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Proxy;
import java.util.function.IntUnaryOperator;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.latte.LatteDominion.Api;
import com.miaokatze.gtit.latte.LatteWeapons.Shot;
import com.miaokatze.miaokatzecore.api.firearm.FireMode;
import com.miaokatze.miaokatzecore.api.firearm.Magazine.Bolt;

/** One detached native GTMD action clock. No player, inventory, packets or global combat session. */
final class LatteGunCycle {

    /** Resolve the installed API once, only on first use of a GTMD item. */
    static class Native {

        static MethodHandle method(Class<?> c, String name, Class<?>... args) throws ReflectiveOperationException {
            var m = c.getDeclaredMethod(name, args);
            m.setAccessible(true);
            return MethodHandles.lookup()
                .unreflect(m);
        }

        private static Class<?> combat(String name) throws ReflectiveOperationException {
            return Class.forName("com.miaokatze.gttacz.combat." + name);
        }

        private static Class<?> energy(String name) throws ReflectiveOperationException {
            return Class.forName("com.miaokatze.gttacz.energy." + name);
        }

        final Class<?> machine = combat("GunStateMachine"), supply = combat("GunStateMachine$AmmoSupply"),
            ammunition = combat("AmmoState"), heat = combat("HeatState"), flux = energy("FluxProfile"),
            drive = energy("BowDrive"), quiver = energy("LoomMagazine"), payment = energy("LoomShotPayment");
        final Object loom = flux.getField("LOOM")
            .get(null);
        final String bolts = (String) quiver.getField("AMMO")
            .get(null);
        final MethodHandle create = LatteWeapons
            .constructor(machine, combat("GunSpec"), ammunition, FireMode.class, double.class),
            restore = method(
                ammunition,
                "restore",
                String.class,
                int.class,
                int.class,
                boolean.class,
                NBTTagCompound.class),
            carry = method(ammunition, "savedCarryover", String.class, NBTTagCompound.class),
            saved = method(ammunition, "carryover"), count = method(ammunition, "magazine"),
            chamber = method(ammunition, "chamber"), total = method(ammunition, "total"),
            migrate = method(combat("ShotgunChamber"), "restore", String.class, NBTTagCompound.class, ammunition),
            sealedMagazine = method(combat("SealedSupply"), "magazine", String.class, NBTTagCompound.class),
            press = method(machine, "press", long.class), heartbeat = method(machine, "heartbeat", long.class),
            release = method(machine, "release"), releaseDraw = method(machine, "releaseDraw", long.class),
            advance = method(machine, "tick", long.class, boolean.class, supply),
            reload = method(machine, "reload", long.class), loading = method(machine, "reloading"),
            empty = method(machine, "reloadWasEmpty"),
            connect = method(machine, "connectBackpack", long.class, boolean.class),
            backpack = method(machine, "backpackPhase"), service = method(machine, "serviceTank", long.class),
            serviceable = method(machine, "canServiceTank", long.class), bolt = method(machine, "bolt", long.class),
            cycling = method(machine, "bolting"), cycle = method(machine, "cycleAfterShot", long.class),
            spent = method(machine, "spentCase"), restoreCase = method(machine, "restoreSpentCase", boolean.class),
            resume = method(machine, "resumeCycle", long.class), next = method(machine, "nextShot"),
            heatState = method(machine, "heat"), cool = method(heat, "tickHeld"),
            loadHeat = method(heat, "restore", double.class, boolean.class, long.class),
            amount = method(heat, "amount"), locked = method(heat, "locked"), idle = method(heat, "idleTicks"),
            charge = method(machine, "charge"), inaccuracy = method(machine, "shotInaccuracyMultiplier"),
            cylinder = method(machine, "cylinderReloading"), cylinderTicks = method(machine, "cylinderReloadTicks"),
            missing = method(machine, "cylinderReloadMissing"), phase = method(machine, "roundPhase"),
            phaseStart = method(machine, "roundPhaseTick"), phaseLength = method(machine, "roundPhaseTicks"),
            credited = method(machine, "creditedRounds"), draw = method(machine, "paidDrawTicks"),
            cue = method(
                combat("HeldReloadCue"),
                "write",
                NBTTagCompound.class,
                int.class,
                long.class,
                int.class,
                String.class),
            arrow = method(combat("SteamArrow"), "selected", ItemStack.class),
            loaded = method(quiver, "loaded", ItemStack.class), set = method(quiver, "set", ItemStack.class, int.class),
            unit = method(flux, "unitKey"),
            fill = method(quiver, "load", ItemStack.class, int.class, IntUnaryOperator.class),
            pay = LatteWeapons.constructor(payment, ItemStack.class, drive, boolean.class),
            settle = method(payment, "settle", boolean.class), tank = method(flux, "tank"),
            stored = method(flux, "stored", ItemStack.class), spend = method(flux, "spend", ItemStack.class, int.class),
            motor = method(
                drive,
                "resolve",
                Class.forName("com.miaokatze.gttacz.pack.GunPackRegistry"),
                Class.forName("com.miaokatze.gttacz.pack.GunDefinition"),
                ItemStack.class),
            power = method(drive, "payDrawTick", ItemStack.class);

        Native() throws ReflectiveOperationException {}
    }

    private Api api;
    private LatteDominion gun;
    private Object state, rounds, heat, drive, port;
    private Shot active;
    private ItemStack snapshot, source, external;
    private long last, loadAt, boltAt, lastShot;
    private int owner, burst;
    private double bloom;
    double spread, scale;
    boolean loading;
    int duration, wait;

    void reset() {
        state = null;
        active = null;
        source = snapshot = external = null;
    }

    private boolean paidInternal;
    private java.util.Random rng;
    private final java.util.function.BooleanSupplier economy = this::saveRound;

    // The pendant already runs a virtual magazine. Only roll the real book on paid shots.
    private boolean saveRound() {
        if (active.reserve || api.books == null
            || !active.weapon.isItemEnchanted()
            || gun.drawTicks > 0 && active.ammo == null) return false;
        try {
            return (boolean) api.books.saveRound.invoke(active.weapon, rng);
        } catch (Throwable error) {
            if (error instanceof Error fatal) throw fatal;
            throw new IllegalStateException("GTMD ammunition enchantment", error);
        }
    }

    private int take(int maximum) {
        if (paidInternal) return Math.max(0, maximum);
        return take(active, maximum);
    }

    static int take(Shot active, int maximum) {
        if (maximum <= 0) return 0;
        if (active.ammo == null || active.ammo.stackSize <= 0) return 0;
        if (active.reserve) return maximum;
        int n = Math.min(maximum, active.ammo.stackSize);
        active.ammo.stackSize -= n;
        return n;
    }

    static boolean waive(Shot shot, String unit) {
        return "gttacz.flux.electric".equals(unit) ? shot.preserve : shot.reserve;
    }

    private Object supply() {
        return Proxy.newProxyInstance(
            api.supply.getClassLoader(),
            new Class<?>[] { api.supply },
            (proxy, method, args) -> switch (method.getName()) {
            case "consume" -> {
            int requested = (int) args[0];
            if (gun.resource != null) {
            // A tank is already checked for a full shot by the loadout. Waive only the right kind of payment.
            if (waive(active, (String) api.unit.invoke(gun.resource))) yield requested;
            yield (int) api.spend.invoke(gun.resource, active.weapon, requested);
            }
            yield take(requested);
            }
            case "saveRound" -> saveRound();
            case "hasNext" -> paidInternal || active.ammo != null && active.ammo.stackSize > 0;
            case "hasDrawArrow" -> active.ammo != null
                || ((String) read(api.arrow.invoke(active.weapon), "ammoId")).isEmpty();
            case "spendDrawSteam" -> active.reserve || (boolean) api.power.invoke(drive, active.weapon);
            default -> throw new UnsupportedOperationException(method.getName());
            });
    }

    private void start(Shot shot, long time) throws Throwable {
        NBTTagCompound data = shot.weapon.getTagCompound()
            .getCompoundTag("gttaczCombat");
        int loaded = gun.resource == api.loom ? 0 : (int) api.sealedMagazine.invoke(gun.id, data);
        rounds = api.restore.invoke(gun.id, gun.capacity, loaded, data.getBoolean("chamber"), data);
        if (gun.bolt == Bolt.CLOSED) api.migrate.invoke(gun.id, data, rounds);
        // Only a real, validated round can back the virtual feed. No cartridge is minted on the live gun.
        paidInternal = shot.reserve && shot.ammo == null
            && (gun.resource == api.loom ? (int) api.loaded.invoke(shot.weapon) > 0
                : (int) api.total.invoke(rounds) > 0 || (int) api.saved.invoke(rounds) > 0);
        state = api.create.invoke(gun.spec, rounds, gun.selector, (double) time);
        api.restoreCase.invoke(state, data.getBoolean("pumpSpentCase"));
        heat = api.heatState.invoke(state);
        api.loadHeat.invoke(heat, data.getDouble("heat"), data.getBoolean("overheated"), data.getLong("heatIdleTicks"));
        drive = gun.drawTicks > 0 || gun.resource == api.loom
            ? api.motor.invoke(api.packs, api.definition.invoke(shot.weapon), shot.weapon)
            : null;
        if (port == null) port = supply();
        last = time - 1;
        lastShot = time;
        loadAt = boltAt = -1;
        bloom = 0;
        burst = 0;
    }

    private boolean connected() throws Throwable {
        return !gun.backpack || (int) api.backpack.invoke(state) == 2;
    }

    private void feed(Shot shot, long now) throws Throwable {
        if ((boolean) api.loading.invoke(state) || (boolean) api.cycling.invoke(state)) return;
        boolean began = false;
        if (gun.backpack) {
            if (!connected()) began = (boolean) api.connect.invoke(state, now, shot.ammo != null);
        } else if (gun.resource == api.loom) {
            if ((int) api.loaded.invoke(shot.weapon) == 0 && (boolean) api.serviceable.invoke(state, now)) {
                if ((int) api.fill.invoke(shot.weapon, gun.capacity, (IntUnaryOperator) this::take) > 0) {
                    api.service.invoke(state, now);
                    began = true;
                }
            }
        } else if (!gun.inventory && gun.resource == null) {
            if ((int) api.total.invoke(rounds) == 0 && !gun.sealed) {
                began = (boolean) api.reload.invoke(state, now);
            } else if ((boolean) api.resume.invoke(state, now) || (boolean) api.bolt.invoke(state, now)) {
                boltAt = now;
            }
        }
        if (began) loadAt = now;
    }

    private boolean loaded() throws Throwable {
        return (boolean) api.loading.invoke(state) || !connected();
    }

    /** Advance only while this shot still owns the same item. No payment reaches the pack until Shot.commit. */
    boolean step(LatteDominion profile, Shot shot, ItemStack live, ItemStack supply, long time, boolean ready,
        LatteActor body) throws Throwable {
        api = LatteDominion.Binding.INSTANCE;
        if (active != shot) {
            boolean resume = active != null && active.finished
                && active.reserve == shot.reserve
                && active.preserve == shot.preserve
                && source == live
                && gun == profile
                && snapshot != null
                && ItemStack.areItemStacksEqual(snapshot, live)
                && (!shot.reserve || external == supply)
                && time >= last
                && time - last <= Math.max(80, wait + 8);
            if (resume && !ready) return false;
            gun = profile;
            source = live;
            owner = body.getEntityId();
            rng = body.getRNG();
            external = supply;
            active = shot;
            snapshot = null;
            if (shot.ammo != null && gun.resource == null) api.select.invoke(shot.weapon, gun.ammo);
            if (!resume || shot.reserve && gun.sealed && (int) api.total.invoke(rounds) == 0) start(shot, time);
            else if (shot.reserve && gun.resource == api.loom) api.set.invoke(shot.weapon, savedBolts);
        }
        if (time <= last) return false;
        // During recovery the trigger stays released. Only a clear lane at the actual release can pay.
        long now = body.worldObj.getTotalWorldTime();
        // The AI sleeps between decisions. Catch up only the thermal clock, never replay old trigger inputs.
        if (time > last + 1 && (double) api.amount.invoke(heat) > 0) {
            for (long tick = last + 1; tick < time; tick++) {
                api.cool.invoke(heat);
                if ((double) api.amount.invoke(heat) == 0) break;
            }
        }
        feed(shot, time);
        if (ready && !loaded() && !(boolean) api.cycling.invoke(state)) {
            if (gun.drawTicks > 0 && (int) api.draw.invoke(state) >= gun.drawTicks) api.releaseDraw.invoke(state, time);
            else api.press.invoke(state, time);
        }
        Object payment = port;
        if (gun.resource == api.loom) {
            payment = api.books == null ? api.pay.invoke(shot.weapon, drive, shot.reserve)
                : api.books.boltPayment.invoke(shot.weapon, drive, shot.reserve, economy);
        }
        last = time;
        boolean fired = (boolean) api.advance.invoke(state, time, true, payment);
        if (gun.resource == api.loom) api.settle.invoke(payment, fired);
        if (fired && !ready) {
            reset();
            throw new IllegalStateException("GTMD fired before the lane was confirmed");
        }
        if (fired) {
            if (gun.drawTicks > 0 && shot.ammo != null
                && (api.books == null || !(boolean) api.books.saved.invoke(state))
                && take(1) != 1) throw new IllegalStateException("Missing draw arrow");
            if ((boolean) api.cycle.invoke(state, time)) boltAt = time;
            if (gun.selector != FireMode.BURST || ++burst >= (int) read(gun.spec, "burstCount")) {
                api.release.invoke(state);
                burst = 0;
            }
            scale = (double) api.inaccuracy.invoke(state);
            spread = (double) api.remaining.invoke(bloom, (double) (time - lastShot));
            bloom = (float) api.bloom.invoke(spread, gun.mode);
            lastShot = time;
            wait = Math.max(1, (int) Math.ceil((double) api.next.invoke(state) - time));
            if (gun.resource == api.loom) savedBolts = (int) api.loaded.invoke(shot.weapon);
        }
        loading = loaded();
        duration = gun.backpack ? 12 : gun.reload;
        if ((boolean) api.cylinder.invoke(state)) duration = (int) api.cylinderTicks.invoke(state);
        save(shot, now, time, fired);
        if (fired) {
            if (shot.reserve) {
                restorePaid(shot.weapon.getTagCompound(), live.getTagCompound());
            } else if (gun.sealed && (int) api.total.invoke(rounds) == 0) shot.weapon.stackSize = 0;
        }
        return fired;
    }

    private int savedBolts;

    /** Revert the virtual feed, leaving heat, action state and non-ammunition payments intact. */
    static void restorePaid(NBTTagCompound result, NBTTagCompound original) {
        for (String key : CARTRIDGE) restore(result, original, key);
        NBTTagCompound data = result.getCompoundTag("gttaczCombat");
        NBTTagCompound paid = original.getCompoundTag("gttaczCombat");
        for (String key : ROUNDS) restore(data, paid, key);
    }

    private static final String[] CARTRIDGE = { "gtmdRound", "gtmdReserve", "gttaczLoomBolts" };
    private static final String[] ROUNDS = { "magazine", "chamber", "magazineCarryover", "splitChamber",
        "retainedChamber" };

    private static void restore(NBTTagCompound result, NBTTagCompound original, String key) {
        if (original.hasKey(key)) result.setTag(
            key,
            original.getTag(key)
                .copy());
        else result.removeTag(key);
    }

    void committed(ItemStack item) {
        snapshot = item.copy();
    }

    /** Only the detached stack has temporary reload state. Preserve the fire selector verbatim. */
    private void save(Shot shot, long now, long time, boolean fired) throws Throwable {
        NBTTagCompound root = shot.weapon.getTagCompound();
        NBTTagCompound old = root.getCompoundTag("gttaczCombat");
        NBTTagCompound data = new NBTTagCompound();
        data.setString(
            "mode",
            old.getString("mode")
                .isEmpty() ? gun.selector.name() : old.getString("mode"));
        data.setInteger("capacity", gun.capacity);
        data.setInteger(
            "magazine",
            gun.resource == api.loom ? (int) api.loaded.invoke(shot.weapon) : (int) api.count.invoke(rounds));
        data.setBoolean("chamber", (boolean) api.chamber.invoke(rounds));
        data.setBoolean("splitChamber", true);
        if (api.books != null && (boolean) api.books.retainedChamber.invoke(state))
            data.setBoolean("retainedChamber", true);
        int retained = (int) api.saved.invoke(rounds);
        if (retained > 0) data.setInteger("magazineCarryover", retained);
        if (gun.inventory) data.setBoolean("inventoryFeed", true);
        if (gun.backpack) {
            data.setByte("backpackFeedState", (byte) (int) api.backpack.invoke(state));
            data.setLong("backpackFeedStart", now - (time - loadAt));
        }
        if ((boolean) api.spent.invoke(state)) data.setBoolean("pumpSpentCase", true);
        if ((boolean) api.cycling.invoke(state) && boltAt >= 0) {
            data.setLong("manualCycleStart", now - (time - boltAt));
            data.setInteger("manualCycleTicks", gun.boltTicks);
            data.setInteger("manualCycleOwner", owner);
            data.setBoolean("automaticCycle", gun.automaticCycle);
        }
        if (loading) {
            long started = now - (time - loadAt);
            data.setBoolean("reloading", true);
            Object phase = api.phase.invoke(state);
            byte part = (byte) read(phase, "id");
            if (part != 0) {
                data.setByte("roundPhase", part);
                data.setLong("roundStarted", now - (time - (long) api.phaseStart.invoke(state)));
                data.setInteger("roundTicks", (int) api.phaseLength.invoke(state));
                data.setInteger("roundPaid", (int) api.credited.invoke(state));
            } else if (gun.resource == api.loom) {
                data.setByte("steamLoomService", (byte) 1);
                data.setLong("steamLoomServiceStart", started);
            } else if (!gun.backpack) {
                boolean empty = (boolean) api.empty.invoke(state);
                api.cue.invoke(data, owner, started, duration, empty ? "reload_empty" : "reload");
                if ((boolean) api.cylinder.invoke(state)) {
                    data.setInteger("cylinderReloadMissing", (int) api.missing.invoke(state));
                    data.setBoolean("cylinderReloadEmpty", empty);
                }
            }
        }
        if (gun.drawTicks > 0) {
            data.setInteger("steamDrawPaid", (int) api.draw.invoke(state));
            data.setBoolean("steamArrowReady", true);
            if (fired) {
                data.setLong("steamDrawReleased", now);
                data.setFloat("steamDrawFraction", 1);
            }
        }
        if (fired && gun.resource == api.loom) data.setLong("steamLoomShot", now);
        data.setDouble("heat", (double) api.amount.invoke(heat));
        data.setBoolean("overheated", (boolean) api.locked.invoke(heat));
        data.setLong("heatIdleTicks", (long) api.idle.invoke(heat));
        data.setDouble("charge", (double) api.charge.invoke(state));
        root.setTag("gttaczCombat", data);
    }
}

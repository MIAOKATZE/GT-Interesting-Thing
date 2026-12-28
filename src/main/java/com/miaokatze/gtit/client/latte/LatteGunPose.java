// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.render.GlScope;

/** One world actor's bridge to the installed weapon's observer renderer. Never render through a dummy player. */
final class LatteGunPose {

    interface Native {

        boolean sample(LatteGunPose pose, ItemStack item, boolean changed, boolean event) throws Throwable;

        void draw(LatteGunPose pose) throws Throwable;
    }

    enum Provider {

        STEAM,
        DOMINION;

        private Native api;
        private boolean checked;
        private boolean warned;

        Native get() throws ReflectiveOperationException {
            if (!checked) {
                checked = true;
                api = this == STEAM ? new LatteGunSteam() : new LatteGunDominion();
            }
            return api;
        }

        void report(Throwable error) {
            if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            if (warned) return;
            warned = true;
            GTInterestingThing.LOG.warn("Latte could not use {} observer weapon renderer", this, error);
        }
    }

    static Provider provider(String key) {
        if (key == null) return null;
        return switch (key) {
            case "gtsr:PortableLM12", "gtsr:PortableT20", "gtsr:PortableQLZ04", "gtsr:PortableSingularity" -> Provider.STEAM;
            case "gtmd:modern_kinetic_gun" -> Provider.DOMINION;
            default -> null;
        };
    }

    private static Provider provider(ItemStack item) {
        return item == null || item.getItem() == null ? null
            : provider(Item.itemRegistry.getNameForObject(item.getItem()));
    }

    // The two native observer layers are client implementation classes. Resolve their members once on first use.
    static MethodHandle method(Class<?> owner, String name, Class<?>... arguments) throws ReflectiveOperationException {
        Method m = owner.getDeclaredMethod(name, arguments);
        m.setAccessible(true);
        return MethodHandles.lookup()
            .unreflect(m)
            .asFixedArity();
    }

    static MethodHandle field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return MethodHandles.lookup()
            .unreflectGetter(f);
    }

    final double reach;
    private ItemStack tracked;
    private int signal;
    private boolean ready;
    private double last;
    private Provider provider;
    LatteActor actor;
    Beat beat;
    float partial, age, shotAge, elapsed;
    int duration;
    double scale, x, y, z, dx, dy, dz, kick;
    float spin;
    ItemStack display;
    Object gun, feed;
    final Object[] context = new Object[1];

    LatteGunPose(LatteRig rig) {
        int hand = rig.palm < 0 ? -1 : rig.bones[rig.palm].parent;
        int elbow = hand < 0 ? -1 : rig.bones[hand].parent;
        int shoulder = elbow < 0 ? -1 : rig.bones[elbow].parent;
        reach = shoulder < 0 ? 0 : length(rig, shoulder, elbow) + length(rig, elbow, rig.palm);
    }

    private static double length(LatteRig rig, int a, int b) {
        float[] p = rig.bones[a].rest, q = rig.bones[b].rest;
        return Math.hypot(p[0] - q[0], Math.hypot(p[1] - q[1], p[2] - q[2]));
    }

    void track(LatteActor actor, float partial) {
        this.actor = actor;
        this.partial = partial;
        ready = false;
    }

    boolean apply(LatteBattlePose pose, double age, double pitch, int duration, double strength) {
        if (actor == null || pose.left == null || pose.right == null || reach <= 0) return false;
        ItemStack item = actor.combatItem();
        provider = provider(item);
        if (provider == null) return false;
        double now = actor.ticksExisted + (double) partial;
        // Firing replaces the public magazine snapshot, but it must not restart a spinning barrel.
        boolean reset = tracked == null || tracked.getItem() != item.getItem() || now < last;
        boolean changed = reset || tracked != item;
        boolean event = reset || actor.combatSignal() != signal;
        if (reset) {
            display = null;
            gun = feed = null;
            spin = 0;
            shotAge = Float.POSITIVE_INFINITY;
        }
        elapsed = reset ? 0 : (float) (now - last);
        last = now;
        tracked = item;
        signal = actor.combatSignal();
        beat = pose.beat;
        this.age = (float) age;
        this.duration = duration;
        shotAge = event && beat == Beat.RELEASE ? this.age : shotAge + elapsed;
        kick = 0;
        try {
            Native api = provider.get();
            ready = api != null && api.sample(this, item, changed, event);
        } catch (Throwable error) {
            provider.report(error);
            ready = false;
        }
        if (!ready) return false;
        if (beat == Beat.AIM || beat == Beat.RELEASE) {
            pose.angle = 0;
            pose.elevation = (float) (pitch - 3 * kick);
        }
        // The player rig's primary palm is expressed relative to the shoulders. Rotate the offset to
        // the supporting palm in precisely the order that LatteBite applies at the primary socket.
        double elevation = Math.toRadians(pose.elevation), yaw = Math.toRadians(pose.angle);
        double s = Math.sin(elevation), c = Math.cos(elevation), sy = Math.sin(yaw), cy = Math.cos(yaw);
        double py = y * c - z * s, pz = y * s + z * c - kick * .45;
        double vy = dy * c - dz * s, vz = dy * s + dz * c;
        double amount = .55 + .45 * strength;
        pose.sight(pose.right, x, py, pz, amount);
        pose.sight(pose.left, x + cy * dx + sy * vz, py + vy, pz - sy * dx + cy * vz, amount);
        return true;
    }

    /** A known gun with missing native assets is not a flat sprite. Other Core items stay on their own path. */
    boolean render(ItemStack item) {
        Provider source = provider(item);
        if (source == null) return false;
        if (!ready || provider != source || tracked != item) return true;
        try (GlScope ignored = new GlScope()) {
            source.get()
                .draw(this);
        } catch (Throwable error) {
            source.report(error);
        }
        return true;
    }
}

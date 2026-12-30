// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;

import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.render.GlScope;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;

/** One world actor's bridge to the installed weapon's observer renderer. Never change the local player. */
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
                if (!Loader.isModLoaded(this == STEAM ? "gtsr" : "gtmd")) return null;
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

    static Provider candidate(String key) {
        if (key == null) return null;
        // Only Grip.GUN enters this adapter. Let the installed catalogue resolve its own variants.
        if (key.startsWith("gtsr:")) return Provider.STEAM;
        return "gtmd:modern_kinetic_gun".equals(key) ? Provider.DOMINION : null;
    }

    private static Provider candidate(ItemStack item) {
        return item == null || item.getItem() == null ? null
            : candidate(Item.itemRegistry.getNameForObject(item.getItem()));
    }

    static String model(ItemStack stack) {
        return stack != null && stack.hasTagCompound() ? stack.getTagCompound()
            .getString("GunId") : "";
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

    // The world renderer scales a bone unit to blocks. Observer layers already speak blocks.
    static final double PLAYER_SCALE = 15D / 16;
    final double unitsPerBlock, shoulder;
    double originY, recoil, exchange;
    private ItemStack tracked;
    private int signal;
    private double lastX, lastY, lastZ;
    private boolean ready;
    boolean aligned;
    private double last;
    private Provider provider;
    LatteActor actor;
    Beat beat;
    float partial, age, shotAge, elapsed, yaw, pitch, heading;
    private EntityOtherPlayerMP observer;
    private ItemStack observedStack;
    int duration;
    double scale, x, y, z, dx, dy, dz, serviceX, serviceY, serviceZ;
    float spin;
    ItemStack display;
    Object gun, feed;
    final Object[] context = new Object[1];

    LatteGunPose(LatteRig rig) {
        int hand = rig.palm < 0 ? -1 : rig.bones[rig.palm].parent;
        int elbow = hand < 0 ? -1 : rig.bones[hand].parent;
        int shoulder = elbow < 0 ? -1 : rig.bones[elbow].parent;
        this.shoulder = shoulder < 0 ? 0 : rig.bones[shoulder].rest[1];
        unitsPerBlock = 1D / rig.worldScale;
    }

    void track(LatteActor actor, float partial) {
        if (this.actor != actor) {
            tracked = observedStack = null;
            observer = null;
        }
        this.actor = actor;
        this.partial = partial;
        yaw = actor.prevRotationYaw
            + MathHelper.wrapAngleTo180_float(actor.rotationYaw - actor.prevRotationYaw) * partial;
        pitch = actor.prevRotationPitch + (actor.rotationPitch - actor.prevRotationPitch) * partial;
        heading = actor.prevRotationYawHead
            + MathHelper.wrapAngleTo180_float(actor.rotationYawHead - actor.prevRotationYawHead) * partial;
        ready = false;
    }

    // GTSR requires EntityPlayer for WeaponPose and looks up its observer by id. Never join the world.
    EntityPlayer observer() {
        if (observer == null || observer.worldObj != actor.worldObj) {
            observer = new EntityOtherPlayerMP(actor.worldObj, new GameProfile(actor.getUniqueID(), "Latte"));
            observer.setEntityId(Integer.MIN_VALUE | actor.getEntityId());
            observedStack = null;
        }
        if (tracked != observedStack) {
            observer.inventory.mainInventory[0] = tracked.copy();
            observedStack = tracked;
        }
        observer.ticksExisted = actor.ticksExisted;
        observer.setPosition(actor.posX, actor.posY + observer.yOffset, actor.posZ);
        observer.prevPosX = actor.prevPosX;
        observer.prevPosY = actor.prevPosY + observer.yOffset;
        observer.prevPosZ = actor.prevPosZ;
        observer.rotationYaw = observer.rotationYawHead = actor.rotationYaw;
        observer.prevRotationYaw = observer.prevRotationYawHead = actor.prevRotationYaw;
        observer.rotationPitch = actor.rotationPitch;
        observer.prevRotationPitch = actor.prevRotationPitch;
        observer.onGround = actor.onGround;
        return observer;
    }

    void apply(LatteBattlePose pose, double age, int duration) {
        if (actor == null || pose.left == null || pose.right == null) return;
        ItemStack item = actor.combatItem();
        provider = candidate(item);
        if (provider == null) return;
        double now = actor.ticksExisted + (double) partial;
        // Firing replaces the public magazine snapshot, but it must not restart a spinning barrel.
        boolean reset = tracked == null || tracked.getItem() != item.getItem()
            || now < last
            || tracked != item && !model(tracked).equals(model(item));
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
        recoil = exchange = serviceX = serviceY = serviceZ = 0;
        aligned = provider == Provider.STEAM;
        try {
            Native api = provider.get();
            ready = api != null && api.sample(this, item, changed, event);
        } catch (Throwable error) {
            provider.report(error);
            ready = false;
        }
        if (!ready) return;
        // Both player layers return resolved palm positions. The gun's orientation is applied only once.
        if (aligned) pose.angle = pose.elevation = 0;
        else {
            pose.angle = -heading;
            pose.elevation = pitch;
        }
        // Some clips switch hand targets instantly on release. Limit only the free hand's travel
        // across that cut, in arm lengths per game tick. Keep the original item and part clocks.
        double ax = serviceX - lastX, ay = serviceY - lastY, az = serviceZ - lastZ;
        double travel = Math.sqrt(ax * ax + ay * ay + az * az);
        double limit = pose.left.span() * .48 * elapsed;
        if (beat == Beat.LOAD && !event && travel > limit) {
            double portion = limit / travel;
            lastX += ax * portion;
            lastY += ay * portion;
            lastZ += az * portion;
        } else {
            lastX = serviceX;
            lastY = serviceY;
            lastZ = serviceZ;
        }
        pose.firearm(x, originY + y, z, dx, dy, dz, lastX, lastY, lastZ, exchange, recoil);
    }

    /** A known gun with missing native assets is not a flat sprite. Other Core items stay on their own path. */
    boolean render(ItemStack item) {
        Provider source = candidate(item);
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

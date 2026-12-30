// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteGunPose.field;
import static com.miaokatze.gtit.client.latte.LatteGunPose.method;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** The observer renderer and both palms sample the same physical gun and native feed clock. */
final class LatteGunSteam implements LatteGunPose.Native {

    private static Class<?> client(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gtsr.client.weapons." + name);
    }

    private static Class<?> common(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gtsr.common.weapons." + name);
    }

    private static Field writable(Class<?> owner, String name) throws ReflectiveOperationException {
        Field member = owner.getDeclaredField(name);
        member.setAccessible(true);
        return member;
    }

    private final Class<?> kind = common("WeaponKind"), pose = common("WeaponPose"),
        physical = common("WeaponPose$Physical"), renderer = client("PortableWeaponRenderer"),
        observer = client("PortableWeaponClient"), state = client("PortableWeaponClient$State"),
        snapshot = common("Snapshot");
    private final double scale = pose.getField("SCALE")
        .getDouble(null);
    private final float omega = client("outpost.GatlingFxProfile").getField("MOTOR_OMEGA_MAX")
        .getFloat(null);
    private final MethodHandle recoil = method(client("WeaponMotion"), "recoil", kind, float.class),
        reach = method(client("WeaponMotion"), "reach", float.class),
        seat = method(common("WeaponReload"), "seat", kind, int.class);
    private final MethodHandle interval = method(common("WeaponMode"), "interval", kind, int.class),
        cellAge = method(client("ContainmentModel"), "cellAge", snapshot, float.class),
        cellReach = method(client("WeaponMotion"), "cellReach", float.class);
    private final MethodHandle lookup = method(common("PortableWeapons"), "kind", ItemStack.class),
        mode = method(common("WeaponController"), "mode", ItemStack.class, kind), key = field(kind, "modelKey"),
        id = field(kind, "id"), grip = method(pose, "localGrip"),
        basis = method(pose, "physical", EntityPlayer.class, kind, float.class),
        point = method(physical, "modelPoint", double.class, double.class, double.class),
        right = field(physical, "right"), up = field(physical, "up"), forward = field(physical, "forward"),
        hand = method(client("PortableWeaponPlayerPose"), "leftHand", EntityPlayer.class, kind, float.class),
        support = method(client("WeaponMotion"), "support", kind),
        progress = method(observer, "reloadProgress", EntityPlayer.class, float.class),
        multiply = method(renderer, "multiply", Vec3.class, Vec3.class, Vec3.class, int.class, Vec3.class),
        bind = method(renderer, "bind", String.class),
        draw = method(renderer, "drawWeapon", kind, ItemStack.class, EntityPlayer.class, float.class, float.class);
    private final Field data = writable(state, "snapshot"), received = writable(state, "received"),
        previous = writable(state, "previousSpinAngle"), angle = writable(state, "spinAngle"),
        clock = writable(observer, "clock"), weapon = snapshot.getField("kind"), selected = snapshot.getField("mode"),
        magazine = snapshot.getField("magazine"), shot = snapshot.getField("shotAge"),
        duration = snapshot.getField("reloadDuration"), ticks = snapshot.getField("reloadTicks"),
        reserve = snapshot.getField("reserve"), ammo = snapshot.getField("ammoType"),
        swap = snapshot.getField("swappingFeed"), charge = snapshot.getField("chargeTicks"),
        chargingTime = snapshot.getField("chargeDuration"), lifting = snapshot.getField("drawTicks"),
        heat = snapshot.getField("heat"), hot = snapshot.getField("overheated"), spin = snapshot.getField("spin"),
        serial = snapshot.getField("shotSerial"), cadence = snapshot.getField("shotInterval"),
        flight = snapshot.getField("inFlight"), beam = snapshot.getField("beamTicks"),
        spent = snapshot.getField("spentCell");
    private final Constructor<?> view = state.getDeclaredConstructor(int.class), blank = snapshot.getConstructor();
    private final Map<Integer, Object> states;

    @SuppressWarnings("unchecked")
    LatteGunSteam() throws ReflectiveOperationException {
        view.setAccessible(true);
        states = (Map<Integer, Object>) writable(observer, "STATES").get(null);
    }

    private static final class Frame {

        final EntityPlayer player;
        final Object state, snapshot;
        Object physical;
        float sample;
        int receivedAt, shots;
        NBTTagCompound tag;

        Frame(EntityPlayer player, Object state, Object snapshot) {
            this.player = player;
            this.state = state;
            this.snapshot = snapshot;
        }
    }

    private Vec3 world(Object transform, Vec3 local) throws Throwable {
        return (Vec3) point.invoke(transform, local.xCoord, local.yCoord, local.zCoord);
    }

    @Override
    public boolean sample(LatteGunPose p, ItemStack item, boolean changed, boolean event) throws Throwable {
        if (changed || p.gun == null) {
            p.gun = lookup.invoke(item);
            p.display = item;
        }
        if (p.gun == null) return false;
        EntityPlayer player = p.observer();
        int entity = player.getEntityId();
        if (!(p.feed instanceof Frame old) || old.player != player) {
            Frame frame = new Frame(player, view.newInstance(entity), blank.newInstance());
            data.set(frame.state, frame.snapshot);
            p.feed = frame;
        }
        Frame frame = (Frame) p.feed;
        frame.physical = basis.invoke(player, p.gun, p.partial);
        Object s = frame.snapshot;
        if (changed || frame.tag == null) {
            frame.tag = item.hasTagCompound() ? item.getTagCompound()
                .getCompoundTag("gtsr.weapon") : new NBTTagCompound();
            frame.receivedAt = p.actor.ticksExisted;
            NBTTagCompound tag = frame.tag;
            int setting = (int) mode.invoke(item, p.gun);
            weapon.setInt(s, (int) id.invoke(p.gun));
            selected.setInt(s, setting);
            heat.setFloat(s, tag.getFloat("heat"));
            hot.setBoolean(s, tag.getBoolean("hot"));
            flight.setBoolean(s, tag.getBoolean("inFlight"));
            spent.setBoolean(s, tag.getBoolean("spentCell"));
            int gap = tag.getInteger("shotInterval");
            cadence.setInt(s, gap > 0 ? gap : (int) interval.invoke(p.gun, setting));
        }
        NBTTagCompound tag = frame.tag;
        if (event && p.beat == Beat.RELEASE) frame.shots++;
        serial.setInt(s, frame.shots);
        boolean loading = p.beat == Beat.LOAD && p.age < p.duration;
        int loaded = tag.getInteger("magazine"), spare = tag.getInteger("reserve");
        boolean seated = loading && p.age >= (int) seat.invoke(p.gun, p.duration);
        magazine.setInt(s, seated ? Math.max(loaded, spare) : loaded);
        reserve.setInt(s, spare);
        ammo.setInt(s, physicalAmmo(tag, seated));
        swap.setBoolean(s, loading && tag.getBoolean("swappingFeed"));
        duration.setInt(s, loading ? p.duration : 0);
        ticks.setInt(s, loading ? p.duration - (int) p.age : 0);
        int remaining = Math.max(0, tag.getInteger("beamTicks") - (p.actor.ticksExisted - frame.receivedAt));
        int drawTime = p.beat == Beat.AIM ? p.duration : 0;
        int drawTicks = Math.min(drawTime, (int) p.age);
        beam.setInt(s, remaining);
        chargingTime.setInt(s, drawTime);
        lifting.setInt(s, drawTicks);
        charge.setInt(s, remaining > 0 && (p.beat == Beat.RELEASE || p.beat == Beat.AIM) ? 1 : drawTicks);
        float age = Math.min(1000, p.shotAge);
        shot.setInt(s, (int) age);
        frame.sample = loading || drawTime > 0 ? p.age - (int) p.age : age - (int) age;
        received.setLong(frame.state, clock.getLong(null));
        // Only a renderer with a rotor consumes this channel.
        float speed = tag.hasKey("spin", 99) ? Math.max(0, Math.min(1, tag.getFloat("spin")))
            : p.beat == Beat.RELEASE ? 1 : 0;
        spin.setFloat(s, speed);
        p.spin = (p.spin + speed * omega * p.elapsed) % 360;
        previous.setFloat(frame.state, p.spin);
        angle.setFloat(frame.state, p.spin);
        p.recoil = (float) recoil.invoke(p.gun, age);

        // Only borrow the detached observer's unoccupied id during this synchronous call.
        if (states.putIfAbsent(entity, frame.state) != null) return false;
        Vec3 left;
        try {
            left = (Vec3) hand.invoke(player, p.gun, frame.sample);
            if (loading) p.exchange = (float) reach.invoke((float) progress.invoke(player, frame.sample));
        } finally {
            states.remove(entity, frame.state);
        }
        Vec3 main = world(frame.physical, (Vec3) grip.invoke());
        Vec3 fixed = (Vec3) support.invoke(p.gun);
        Vec3 rest = world(frame.physical, fixed);
        fit(
            p,
            main,
            rest,
            scale,
            player.prevPosX + (player.posX - player.prevPosX) * p.partial,
            player.prevPosY + (player.posY - player.prevPosY) * p.partial - player.yOffset,
            player.prevPosZ + (player.posZ - player.prevPosZ) * p.partial,
            p.yaw);
        // A self-feeding cell can use the free palm during RELEASE. Its path must not steer the receiver.
        if (left.squareDistanceTo(fixed) > 0) {
            if (!loading) p.exchange = (float) cellReach.invoke((float) cellAge.invoke(s, frame.sample));
            Vec3 live = world(frame.physical, left);
            double yaw = Math.toRadians(p.yaw);
            double x = live.xCoord - rest.xCoord, z = live.zCoord - rest.zCoord;
            p.serviceX = (x * Math.cos(yaw) + z * Math.sin(yaw)) * p.unitsPerBlock;
            p.serviceY = (live.yCoord - rest.yCoord) * p.unitsPerBlock;
            p.serviceZ = (z * Math.cos(yaw) - x * Math.sin(yaw)) * p.unitsPerBlock;
        }
        return true;
    }

    static int physicalAmmo(NBTTagCompound tag, boolean seated) {
        boolean carried = tag.getInteger("magazine") > 0 || tag.getBoolean("inFlight");
        return !seated && carried && tag.hasKey("loadedType", 99) ? tag.getInteger("loadedType")
            : tag.getInteger("ammoType");
    }

    /** Undo only the actor's world transform. WeaponPose has already applied sight correction and pitch. */
    static void fit(LatteGunPose p, Vec3 a, Vec3 b, double scale, double x, double y, double z, double yaw) {
        double c = Math.cos(Math.toRadians(yaw)), s = Math.sin(Math.toRadians(yaw)), unit = p.unitsPerBlock;
        p.scale = scale * unit;
        p.originY = -p.shoulder;
        p.x = ((a.xCoord - x) * c + (a.zCoord - z) * s) * unit;
        p.y = (a.yCoord - y) * unit;
        p.z = ((a.zCoord - z) * c - (a.xCoord - x) * s) * unit;
        p.dx = ((b.xCoord - a.xCoord) * c + (b.zCoord - a.zCoord) * s) * unit;
        p.dy = (b.yCoord - a.yCoord) * unit;
        p.dz = ((b.zCoord - a.zCoord) * c - (b.xCoord - a.xCoord) * s) * unit;
    }

    @Override
    public void draw(LatteGunPose p) throws Throwable {
        Frame frame = (Frame) p.feed;
        EntityPlayer player = frame.player;
        Object transform = frame.physical;
        Vec3 local = (Vec3) grip.invoke();
        GL11.glRotatef(p.yaw, 0, 1, 0);
        multiply.invoke(right.invoke(transform), up.invoke(transform), forward.invoke(transform), -1, (Vec3) null);
        GL11.glScaled(p.scale, p.scale, p.scale);
        GL11.glTranslated(-local.xCoord, -local.yCoord, -local.zCoord);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_NORMALIZE);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColor4f(1, 1, 1, 1);
        bind.invoke(key.invoke(p.gun));
        int entity = player.getEntityId();
        if (states.putIfAbsent(entity, frame.state) != null) return;
        try {
            float reload = (float) progress.invoke(player, frame.sample);
            draw.invoke(p.gun, player.getHeldItem(), player, frame.sample, reload);
        } finally {
            states.remove(entity, frame.state);
        }
    }
}

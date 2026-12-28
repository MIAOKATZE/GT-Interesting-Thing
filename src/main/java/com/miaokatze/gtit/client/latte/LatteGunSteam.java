// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteGunPose.field;
import static com.miaokatze.gtit.client.latte.LatteGunPose.method;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** GTSR's observer pass obtains a Snapshot by player id. Sample its moving parts with the actor's clock instead. */
final class LatteGunSteam implements LatteGunPose.Native {

    private static Class<?> client(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gtsr.client.weapons." + name);
    }

    private static Class<?> common(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gtsr.common.weapons." + name);
    }

    private final Class<?> kind = common("WeaponKind"), pose = common("WeaponPose"), feed = client("FeedMotion"),
        renderer = client("PortableWeaponRenderer"), motion = client("WeaponMotion");
    private final double heldScale = number("SCALE"), right = number("RIGHT"), up = number("UP"),
        forward = number("FORWARD");

    private double number(String name) throws ReflectiveOperationException {
        return pose.getField(name)
            .getDouble(null);
    }

    private final MethodHandle lookup = method(common("PortableWeapons"), "kind", ItemStack.class);
    private final MethodHandle mode = method(common("WeaponController"), "mode", ItemStack.class, kind);
    private final MethodHandle key = field(kind, "modelKey"),
        wheel = method(common("WeaponReload"), "wheel", kind, int.class);
    private final MethodHandle grip = method(pose, "localGrip"), muzzle = method(pose, "localMuzzle", kind);
    private final MethodHandle recoil = method(motion, "recoil", kind, float.class),
        support = method(motion, "support", kind), hinge = method(motion, "hinge", kind),
        single = method(motion, "singleHand", float.class);
    private final MethodHandle bind = method(renderer, "bind", String.class);
    private final MethodHandle part = method(renderer, "part", String.class, String.class);
    private final MethodHandle renderFeed = method(
        renderer,
        "feed",
        kind,
        boolean.class,
        Vec3.class,
        float.class,
        float.class,
        float.class,
        int.class);
    private final MethodHandle node = method(client("SingularityModel"), "draw", EntityPlayer.class, float.class);
    private final MethodHandle hand = method(feed, "hand"), cover = method(feed, "cover"), bolt = method(feed, "bolt"),
        outgoing = method(feed, "outgoing"), incoming = method(feed, "incoming"), tumble = method(feed, "tumble"),
        cant = method(feed, "cant"), exchange;
    private final float omega = client("outpost.GatlingFxProfile").getField("MOTOR_OMEGA_MAX")
        .getFloat(null);

    LatteGunSteam() throws ReflectiveOperationException {
        var constructor = feed.getDeclaredConstructor(kind, int.class, boolean.class, int.class, float.class);
        constructor.setAccessible(true);
        exchange = MethodHandles.lookup()
            .unreflectConstructor(constructor);
    }

    @Override
    public boolean sample(LatteGunPose p, ItemStack item, boolean changed, boolean event) throws Throwable {
        if (changed || p.gun == null) {
            p.gun = lookup.invoke(item);
            p.display = item;
        }
        if (p.gun == null) return false;
        String model = (String) key.invoke(p.gun);
        p.kick = (float) recoil.invoke(p.gun, p.shotAge);
        if ("lm12".equals(model) && p.shotAge < 5)
            p.spin = (p.spin + omega * Math.min(2, p.elapsed) * Math.min(1, (5 - p.shotAge) / 3)) % 360;
        Vec3 a = (Vec3) grip.invoke();
        Vec3 b = (Vec3) support.invoke(p.gun), moving = null;
        p.feed = null;
        if ("singularity".equals(model)) {
            b = (Vec3) single.invoke(0F);
        } else if (p.beat == Beat.LOAD && p.age < p.duration) {
            int selected = (int) mode.invoke(item, p.gun);
            p.feed = exchange.invoke(p.gun, selected, false, p.duration, p.age);
            moving = (Vec3) hand.invoke(p.feed);
        }
        // In the portable gun frame +Y is up and the muzzle points down -Z. Keep that frame rigid
        // between the carry handle and fore-end, even when the off hand leaves to change the belt.
        fit(p, a, b, heldScale, right, up, forward, p.actor.getEyeHeight());
        if (moving != null) {
            p.serviceX = (b.xCoord - moving.xCoord) * p.scale;
            p.serviceY = (moving.yCoord - b.yCoord) * p.scale;
            p.serviceZ = (b.zCoord - moving.zCoord) * p.scale;
        }
        return true;
    }

    /** WeaponPose.carriedPoint in the actor's yaw frame. Eye height and UP do not pitch with the barrel. */
    static void fit(LatteGunPose p, Vec3 a, Vec3 b, double scale, double right, double up, double forward, double eye) {
        p.scale = scale * p.unitsPerBlock;
        p.originY = (eye + up) * p.unitsPerBlock - p.shoulder;
        p.x = -right * p.unitsPerBlock - a.xCoord * p.scale;
        p.y = a.yCoord * p.scale;
        p.z = forward * p.unitsPerBlock - a.zCoord * p.scale;
        p.dx = (a.xCoord - b.xCoord) * p.scale;
        p.dy = (b.yCoord - a.yCoord) * p.scale;
        p.dz = (a.zCoord - b.zCoord) * p.scale;
    }

    @Override
    public void draw(LatteGunPose p) throws Throwable {
        Object k = p.gun;
        String model = (String) key.invoke(k);
        Vec3 a = (Vec3) grip.invoke();
        GL11.glScaled(-p.scale, p.scale, -p.scale);
        GL11.glTranslated(-a.xCoord, -a.yCoord, -a.zCoord);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_NORMALIZE);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColor4f(1, 1, 1, 1);
        bind.invoke(model);
        if ("singularity".equals(model)) {
            node.invoke((EntityPlayer) null, p.partial);
            return;
        }
        boolean rotary = "lm12".equals(model), launcher = "qlz04".equals(model);
        float fire = (float) p.kick;
        part.invoke(model, "body");
        GL11.glPushMatrix();
        try {
            if (rotary) {
                double y = ((Vec3) muzzle.invoke(k)).yCoord;
                GL11.glTranslated(0, y, 0);
                GL11.glRotatef(p.spin, 0, 0, 1);
                GL11.glTranslated(0, -y, 0);
            }
            part.invoke(model, "barrel");
        } finally {
            GL11.glPopMatrix();
        }
        slide(model, "charging_handle", p.feed == null ? fire * .075F : (float) bolt.invoke(p.feed));
        if (!rotary) slide(model, "sled", fire * (launcher ? .034F : .065F));
        if (!launcher) {
            GL11.glPushMatrix();
            try {
                float y = (float) hinge.invoke(k);
                GL11.glTranslatef(-.14F, y, 0);
                if (p.feed != null) GL11.glRotatef((float) cover.invoke(p.feed), 0, 0, 1);
                GL11.glTranslatef(.14F, -y, 0);
                part.invoke(model, "cover");
            } finally {
                GL11.glPopMatrix();
            }
        }
        int selected = (int) mode.invoke(p.display, k);
        boolean drum = (boolean) wheel.invoke(k, selected);
        int count = p.display.hasTagCompound() ? p.display.getTagCompound()
            .getCompoundTag("gtsr.weapon")
            .getInteger("magazine") : 0;
        if (p.feed == null) {
            renderFeed.invoke(k, drum, (Vec3) null, 0F, p.shotAge, fire, count);
        } else {
            Vec3 old = (Vec3) outgoing.invoke(p.feed), fresh = (Vec3) incoming.invoke(p.feed);
            if (old != null) renderFeed.invoke(k, drum, old, (float) tumble.invoke(p.feed), p.shotAge, 0F, count);
            if (fresh != null) renderFeed.invoke(k, drum, fresh, (float) cant.invoke(p.feed), 3F, 0F, count);
        }
    }

    private void slide(String model, String partName, float z) throws Throwable {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(0, 0, z);
            part.invoke(model, partName);
        } finally {
            GL11.glPopMatrix();
        }
    }
}

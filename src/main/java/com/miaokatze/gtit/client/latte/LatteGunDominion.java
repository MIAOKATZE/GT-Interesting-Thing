// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteGunPose.field;
import static com.miaokatze.gtit.client.latte.LatteGunPose.method;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraftforge.client.IItemRenderer.ItemRenderType;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** Use the GTMD observer pass at the actual right wrist. Only the private measuring rig receives player sleeves. */
final class LatteGunDominion implements LatteGunPose.Native {

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gttacz." + name);
    }

    private final Class<?> bridge = type("client.GunClientBridge"), hands = type("client.GunHands"),
        visuals = type("client.GunVisuals"), definition = type("pack.GunDefinition"), sampler = type("client.GunPose"),
        animation = type("client.model.BedrockAnimations"), observer = type("client.GunObserver"),
        reloadCue = type("combat.HeldReloadCue");
    private final MethodHandle visual = method(bridge, "visual", ItemStack.class), layer = field(bridge, "hands"),
        effects = field(hands, "effects"), hold = field(visuals, "hold"), gun = field(visuals, "definition"),
        bank = field(visuals, "animations"), clips = field(animation, "clips"), samplerOf = field(hands, "pose");
    private final MethodHandle draw = method(
        hands,
        "draw",
        ItemRenderType.class,
        ItemStack.class,
        boolean.class,
        boolean.class,
        float.class,
        Object[].class);
    private final MethodHandle shot = method(
        type("client.GunEffects"),
        "shot",
        Entity.class,
        definition,
        boolean.class);
    private final MethodHandle fire = method(
        type("combat.HeldShotCue"),
        "write",
        NBTTagCompound.class,
        int.class,
        long.class,
        boolean.class);
    private final MethodHandle load = method(
        reloadCue,
        "write",
        NBTTagCompound.class,
        int.class,
        long.class,
        int.class,
        String.class);
    private final MethodHandle arms = method(
        sampler,
        "arms",
        RenderPlayer.class,
        EntityLivingBase.class,
        ItemStack.class,
        visuals,
        float.class);
    private final MethodHandle rest = method(
        observer,
        "begin",
        RenderPlayer.class,
        type("client.model.HeldGunPose"),
        float[].class);
    private final MethodHandle end = method(observer, "end", RenderPlayer.class);
    private final MethodHandle yaw = method(observer, "yaw", float.class);
    private final Field clock = hands.getDeclaredField("partialTicks");
    private final RenderPlayer player = new RenderPlayer();
    private final ModelBiped skeleton = player.modelBipedMain;
    private final Palm right, left;

    LatteGunDominion() throws ReflectiveOperationException {
        clock.setAccessible(true);
        Field palm = observer.getDeclaredField("PALM_Y");
        palm.setAccessible(true);
        float length = palm.getFloat(null);
        right = new Palm(skeleton, skeleton.bipedRightArm, -1, length);
        left = new Palm(skeleton, skeleton.bipedLeftArm, 1, length);
        skeleton.bipedRightArm = right;
        skeleton.bipedLeftArm = left;
    }

    // GunObserver poses the original arm inside postRender and restores it on return. Capture the
    // actual player palm there, without drawing Steve or reading back the OpenGL matrix.
    private static final class Palm extends ModelRenderer {

        final float[] position = new float[3];
        private final float side, length;

        Palm(ModelBiped parent, ModelRenderer arm, float side, float length) {
            super(parent);
            setRotationPoint(arm.rotationPointX, arm.rotationPointY, arm.rotationPointZ);
            this.side = side;
            this.length = length;
        }

        @Override
        public void postRender(float unit) {
            double z = length * Math.sin(rotateAngleX);
            position[0] = rotationPointX + (float) (side * Math.cos(rotateAngleY) + z * Math.sin(rotateAngleY));
            position[1] = rotationPointY + (float) (length * Math.cos(rotateAngleX));
            position[2] = rotationPointZ + (float) (z * Math.cos(rotateAngleY) - side * Math.sin(rotateAngleY));
        }
    }

    @Override
    public boolean sample(LatteGunPose p, ItemStack item, boolean changed, boolean event) throws Throwable {
        Object renderer = MinecraftForgeClient.getItemRenderer(item, ItemRenderType.EQUIPPED);
        if (!bridge.isInstance(renderer) || !item.hasTagCompound()) return false;
        Object model = visual.invoke(renderer, item);
        Object profile = model == null ? null : hold.invoke(model);
        if (profile == null) return false;
        p.gun = layer.invoke(renderer);
        if (changed || p.display == null) {
            p.display = item.copy();
            if (!p.display.getTagCompound()
                .hasKey("gttaczCombat", 10)) p.display.setTagInfo("gttaczCombat", new NBTTagCompound());
        }
        NBTTagCompound state = p.display.getTagCompound()
            .getCompoundTag("gttaczCombat");
        long now = p.actor.worldObj.getTotalWorldTime();
        int owner = p.actor.getEntityId();
        boolean empty = state.getInteger("magazine") == 0 && !state.getBoolean("chamber");
        if (event) {
            state.setBoolean("reloading", p.beat == Beat.LOAD);
            if (p.beat == Beat.RELEASE) {
                fire.invoke(state, owner, now, empty);
                shot.invoke(effects.invoke(p.gun), p.actor, gun.invoke(model), true);
            }
        }
        if (event && p.beat == Beat.LOAD && p.duration > 0) {
            Map<?, ?> actions = (Map<?, ?>) clips.invoke(bank.invoke(model));
            String name = empty && actions.containsKey("reload_empty") ? "reload_empty" : "reload";
            load.invoke(state, owner, now, p.duration, name);
        }
        float look = (float) Math.toRadians(MathHelper.wrapAngleTo180_float(p.heading - p.yaw));
        p.heading = (float) Math.toDegrees((float) yaw.invoke(look));
        skeleton.bipedHead.rotateAngleY = look;
        skeleton.bipedHead.rotateAngleX = (float) Math.toRadians(p.pitch);
        try {
            arms.invoke(samplerOf.invoke(p.gun), player, p.actor, p.display, model, p.partial);
            skeleton.bipedRightArm.postRender(1F / 16);
            skeleton.bipedLeftArm.postRender(1F / 16);
            float x = left.position[0], y = left.position[1], z = left.position[2];
            if (p.beat == Beat.LOAD) {
                // Only the fore-end contact participates in seating. The player's moving hand is
                // applied after seating, so a dropped magazine cannot drag the weapon with it.
                rest.invoke(player, profile, (float[]) null);
                skeleton.bipedLeftArm.postRender(1F / 16);
            }
            fit(p, right.position, left.position);
            p.serviceX = (x - left.position[0]) * p.scale / 16;
            p.serviceY = (left.position[1] - y) * p.scale / 16;
            p.serviceZ = (left.position[2] - z) * p.scale / 16;
        } finally {
            end.invoke(player);
        }
        return true;
    }

    // RenderPlayer.preRenderCallback scales the standard 16-pixel model by 15/16.
    // GunHands.draw already applies the gun pack's observerScale and thirdperson_hand anchor.
    private static final double SHOULDER_Y = new ModelBiped().bipedRightArm.rotationPointY;

    static void fit(LatteGunPose p, float[] a, float[] b) {
        double unit = LatteGunPose.PLAYER_SCALE * p.unitsPerBlock / 16;
        p.originY = SHOULDER_Y * unit;
        p.x = a[0] * unit;
        p.y = -a[1] * unit;
        p.z = -a[2] * unit;
        p.dx = (b[0] - a[0]) * unit;
        p.dy = (a[1] - b[1]) * unit;
        p.dz = (a[2] - b[2]) * unit;
        p.scale = unit * 16;
    }

    @Override
    public void draw(LatteGunPose p) throws Throwable {
        GL11.glScaled(p.scale, -p.scale, -p.scale);
        p.context[0] = p.actor;
        // The magazine and its supporting hand must sample the same instant, including off-screen passes.
        float previous = clock.getFloat(p.gun);
        try {
            clock.setFloat(p.gun, p.partial);
            draw.invoke(p.gun, ItemRenderType.EQUIPPED, p.display, true, false, -1F, p.context);
        } finally {
            clock.setFloat(p.gun, previous);
        }
    }
}

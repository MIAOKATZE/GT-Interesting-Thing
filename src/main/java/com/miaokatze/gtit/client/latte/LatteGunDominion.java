// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import net.minecraft.util.Vec3;
import net.minecraftforge.client.IItemRenderer.ItemRenderType;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** GTMD supplies the two observer targets. Only Latte solves the reach of her own sleeves. */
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
    private final MethodHandle shotAge = method(
        type("combat.HeldShotCue"),
        "age",
        NBTTagCompound.class,
        int.class,
        long.class,
        float.class);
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
    private final MethodHandle service = field(type("client.GunObserver$Arm"), "service");
    private final MethodHandle target = method(
        observer,
        "target",
        type("client.model.HeldGunPose"),
        boolean.class,
        float.class,
        float.class,
        float[].class,
        boolean.class);
    private final MethodHandle id = method(type("pack.IndexedDefinition"), "getId");
    private final MethodHandle impulse = method(
        type("client.GunEffects"),
        "heldImpulse",
        Entity.class,
        type("pack.PackId"));
    private final MethodHandle weight = field(sampler, "poseWeight"), action = field(sampler, "clip"),
        blend = field(visuals, "reloadBlendSeconds");
    private final MethodHandle progress = method(
        reloadCue,
        "progress",
        NBTTagCompound.class,
        int.class,
        long.class,
        float.class);
    private final MethodHandle reach = method(type("client.model.ReloadFraming"), "reach", String.class, float.class);
    private final MethodHandle round = method(sampler, "roundState", NBTTagCompound.class),
        roundProgress = method(sampler, "roundProgress", NBTTagCompound.class, long.class, float.class),
        palm = field(observer, "PALM_Y");
    private final MethodHandle end = method(observer, "end", RenderPlayer.class);
    private final MethodHandle yaw = method(observer, "yaw", float.class);
    private final Field clock = hands.getDeclaredField("partialTicks");
    private final RenderPlayer player = new RenderPlayer();
    private final ModelBiped skeleton = player.modelBipedMain;

    LatteGunDominion() throws ReflectiveOperationException {
        clock.setAccessible(true);
    }

    @Override
    public boolean sample(LatteGunPose p, ItemStack item, boolean changed, boolean event) throws Throwable {
        Object renderer = MinecraftForgeClient.getItemRenderer(item, ItemRenderType.EQUIPPED);
        if (!bridge.isInstance(renderer) || !item.hasTagCompound()) return false;
        Object model = visual.invoke(renderer, item);
        if (model == null) return false;
        Object profile = hold.invoke(model);
        p.gun = layer.invoke(renderer);
        ItemStack previous = p.display;
        if (changed || p.display == null) {
            p.display = item.copy();
            if (!p.display.getTagCompound()
                .hasKey("gttaczCombat", 10)) p.display.setTagInfo("gttaczCombat", new NBTTagCompound());
        }
        NBTTagCompound state = p.display.getTagCompound()
            .getCompoundTag("gttaczCombat");
        long now = p.actor.worldObj.getTotalWorldTime();
        int owner = p.actor.getEntityId();
        // A fresh magazine or bolt snapshot can arrive inside the shot clip. Keep its original clock.
        if (changed && previous != null && !state.hasKey("heldShotTime", 4)) {
            NBTTagCompound old = previous.getTagCompound()
                .getCompoundTag("gttaczCombat");
            if (Float.isFinite((float) shotAge.invoke(old, owner, now, p.partial)))
                fire.invoke(state, owner, old.getLong("heldShotTime"), old.getBoolean("heldShotLast"));
        }
        if (event) {
            // Server-authored action clocks survive stack refreshes and drive both the model and the palms.
            // Only simple integrations without receipts need a local event from the combat beat.
            NBTTagCompound source = item.getTagCompound()
                .getCompoundTag("gttaczCombat");
            boolean empty = state.getInteger("magazine") == 0 && !state.getBoolean("chamber");
            if (p.beat == Beat.RELEASE) {
                if (!source.hasKey("heldShotTime", 4) || source.getInteger("heldShotOwner") != owner)
                    fire.invoke(state, owner, now, empty);
                shot.invoke(effects.invoke(p.gun), p.actor, gun.invoke(model), true);
            }
            if (!hasAction(source)) {
                boolean loading = p.beat == Beat.LOAD && p.duration > 0;
                state.setBoolean("reloading", loading);
                if (loading) {
                    Map<?, ?> actions = (Map<?, ?>) clips.invoke(bank.invoke(model));
                    String name = empty && actions.containsKey("reload_empty") ? "reload_empty" : "reload";
                    load.invoke(state, owner, now, p.duration, name);
                }
            }
        }
        float look = (float) Math.toRadians(MathHelper.wrapAngleTo180_float(p.heading - p.yaw));
        p.heading = (float) Math.toDegrees((float) yaw.invoke(look));
        float pitch = (float) Math.toRadians(p.pitch);
        Object pose = samplerOf.invoke(p.gun);
        p.recoil = (float) impulse.invoke(effects.invoke(p.gun), p.actor, id.invoke(gun.invoke(model)));
        p.exchange = 0;
        if (profile == null) {
            ordinaryHands(p, (float) palm.invoke());
            return true;
        }
        try {
            // arms resolves the native reload, including the observer-specific hand channels.
            // Capture their targets before GunObserver.solve projects them onto Steve's arms.
            arms.invoke(pose, player, p.actor, p.display, model, p.partial);
            float[] right = (float[]) service.invoke(skeleton.bipedRightArm);
            float[] left = (float[]) service.invoke(skeleton.bipedLeftArm);
            float[] primary = (float[]) target.invoke(profile, false, look, pitch, right, true);
            float[] support = (float[]) target.invoke(profile, true, look, pitch, (float[]) null, true);
            fit(p, primary, support);
            if (left != null) {
                // A loose magazine moves independently of the fore-end. Never seat the gun against it.
                float[] moving = (float[]) target.invoke(profile, true, look, pitch, left, true);
                double unit = p.scale / 16;
                p.serviceX = (moving[0] - support[0]) * unit;
                p.serviceY = (support[1] - moving[1]) * unit;
                p.serviceZ = (support[2] - moving[2]) * unit;
            }
            if (state.getBoolean("reloading")) {
                NBTTagCompound stage = (NBTTagCompound) round.invoke(state);
                float phase = stage == null ? (float) progress.invoke(state, owner, now, p.partial)
                    : (float) roundProgress.invoke(stage, now, p.partial);
                String clip = (String) action.invoke(pose);
                // GunPose already computed HeldReloadCue.poseWeight. Unblended clips expose
                // the player's native reach envelope instead of an instantaneous full lean.
                if (phase >= 0 && phase <= 1 && clip != null)
                    p.exchange = stage == null && (float) blend.invoke(model) > 0 ? (float) weight.invoke(pose)
                        : (float) reach.invoke(clip, phase);
            }
        } finally {
            end.invoke(player);
        }
        return true;
    }

    static boolean hasAction(NBTTagCompound state) {
        return state.hasKey("heldReloadTick", 4) || state.hasKey("roundStarted", 4)
            || state.hasKey("manualCycleStart", 4)
            || state.hasKey("steamLoomServiceStart", 4)
            || state.hasKey("backpackFeedStart", 4);
    }

    /** Without an observer profile the pack leaves the item on the ordinary player arm. */
    private static void ordinaryHands(LatteGunPose p, float palm) {
        if (!(p.feed instanceof ModelBiped)) p.feed = new ModelBiped();
        ModelBiped model = (ModelBiped) p.feed;
        model.heldItemRight = 1;
        model.aimedBow = true;
        model.setRotationAngles(0, 0, p.actor.ticksExisted + p.partial, p.heading, p.pitch, 1F / 16, p.actor);
        fit(p, hand(model.bipedRightArm, -1, palm), hand(model.bipedLeftArm, 1, palm));
    }

    static float[] hand(ModelRenderer arm, float x, float y) {
        Vec3 point = Vec3.createVectorHelper(x, y, 0);
        point.rotateAroundX(-arm.rotateAngleX);
        point.rotateAroundY(arm.rotateAngleY);
        point.rotateAroundZ(-arm.rotateAngleZ);
        return new float[] { (float) (point.xCoord + arm.rotationPointX), (float) (point.yCoord + arm.rotationPointY),
            (float) (point.zCoord + arm.rotationPointZ) };
    }

    /**
     * GunHands places an unprofiled EQUIPPED model at the centre of the Forge item cube.
     * The socket is already a player palm. Undo the cube transform and convert the two signed
     * axes to the observer basis. GunHands owns the scale, animation and thirdperson_hand pivot.
     */
    private static void fromItemCube() {
        GL11.glRotatef(180, 0, 0, 1);
        GL11.glRotatef(-90, 0, 1, 0);
        GL11.glTranslatef(-.5F, -.5F, -.5F);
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
            boolean profiled = !(p.feed instanceof ModelBiped);
            if (!profiled) fromItemCube();
            draw.invoke(p.gun, ItemRenderType.EQUIPPED, p.display, profiled, false, -1F, p.context);
        } finally {
            clock.setFloat(p.gun, previous);
        }
    }
}

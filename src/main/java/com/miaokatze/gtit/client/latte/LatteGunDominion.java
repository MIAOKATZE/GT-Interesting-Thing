// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteGunPose.field;
import static com.miaokatze.gtit.client.latte.LatteGunPose.method;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.client.model.ModelBiped;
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
        float pitch = (float) Math.toRadians(p.pitch);
        Object pose = samplerOf.invoke(p.gun);
        p.recoil = (float) impulse.invoke(effects.invoke(p.gun), p.actor, id.invoke(gun.invoke(model)));
        p.exchange = 0;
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
            if (p.beat == Beat.LOAD) {
                float phase = (float) progress.invoke(state, owner, now, p.partial);
                String clip = (String) action.invoke(pose);
                // GunPose already computed HeldReloadCue.poseWeight. Unblended clips expose
                // the player's native reach envelope instead of an instantaneous full lean.
                if (phase >= 0 && clip != null)
                    p.exchange = (float) blend.invoke(model) > 0 ? (float) weight.invoke(pose)
                        : (float) reach.invoke(clip, phase);
            }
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

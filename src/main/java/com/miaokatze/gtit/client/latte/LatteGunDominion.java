// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteGunPose.field;
import static com.miaokatze.gtit.client.latte.LatteGunPose.method;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.IItemRenderer.ItemRenderType;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;

/** Use the GTMD observer pass at the actual right wrist. The player's sleeve wrapper is never installed. */
final class LatteGunDominion implements LatteGunPose.Native {

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("com.miaokatze.gttacz." + name);
    }

    private final Class<?> bridge = type("client.GunClientBridge"), hands = type("client.GunHands"),
        visuals = type("client.GunVisuals"), definition = type("pack.GunDefinition"), sampler = type("client.GunPose"),
        animation = type("client.model.BedrockAnimations"), clip = type("client.model.BedrockAnimations$Clip"),
        reloadCue = type("combat.HeldReloadCue");
    private final MethodHandle visual = method(bridge, "visual", ItemStack.class), layer = field(bridge, "hands"),
        effects = field(hands, "effects"), hold = field(visuals, "hold"), gun = field(visuals, "definition"),
        bank = field(visuals, "animations"), clips = field(animation, "clips"),
        blend = field(visuals, "reloadBlendSeconds");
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
    private final MethodHandle progress = method(
        sampler,
        "reloadPoseProgress",
        visuals,
        clip,
        NBTTagCompound.class,
        EntityLivingBase.class,
        float.class);
    private final MethodHandle weight = method(
        reloadCue,
        "poseWeight",
        NBTTagCompound.class,
        long.class,
        float.class,
        float.class);
    private final MethodHandle wrist = method(sampler, "wrist", clip, String.class, float.class, float.class);
    private final MethodHandle target = method(
        type("client.GunObserver"),
        "target",
        type("client.model.HeldGunPose"),
        boolean.class,
        float.class,
        float.class,
        float[].class,
        boolean.class);

    private final Field clock = hands.getDeclaredField("partialTicks");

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
                // Request muzzle effects only. The player observer spring also rotates the whole gun.
                shot.invoke(effects.invoke(p.gun), p.actor, gun.invoke(model), false);
            }
        }
        float[] left = null;
        if (p.beat == Beat.LOAD && p.duration > 0) {
            Map<?, ?> actions = (Map<?, ?>) clips.invoke(bank.invoke(model));
            String name = empty && actions.containsKey("reload_empty") ? "reload_empty" : "reload";
            Object motion = actions.get(name);
            if (event) load.invoke(state, owner, now, p.duration, name);
            if (motion != null) {
                float at = (float) progress.invoke(model, motion, state, p.actor, p.partial);
                float mix = (float) weight.invoke(state, now, p.partial, (float) blend.invoke(model));
                left = (float[]) wrist.invoke(motion, "lefthand_pos", at, mix);
            }
        }
        // The native observer uses ModelBiped pixels (+Y down, -Z forward). Keep the two wrists and
        // assembled model on one scale when fitting the shorter sleeves; LatteBite supplies aim rotation.
        float[] a = (float[]) target.invoke(profile, false, 0F, 0F, (float[]) null, true);
        float[] b = (float[]) target.invoke(profile, true, 0F, 0F, (float[]) null, true);
        fit(p, a, b);
        if (left != null) {
            float[] moving = (float[]) target.invoke(profile, true, 0F, 0F, left, true);
            double unit = p.scale / 16;
            p.serviceX = (moving[0] - b[0]) * unit;
            p.serviceY = (b[1] - moving[1]) * unit;
            p.serviceZ = (b[2] - moving[2]) * unit;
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

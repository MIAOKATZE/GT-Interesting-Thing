// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.nio.FloatBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.IItemRenderer.ItemRenderType;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;

/** Draw an offered item in the live palm transform. No inventory, actor or gameplay state is changed here. */
final class LatteBite {

    private static final FloatBuffer HAND = BufferUtils.createFloatBuffer(16);

    private LatteBite() {}

    /** Called inside Slot.draw's model-space depth, alpha, texture and color scope. */
    static void draw(LatteRig rig, LatteMotion motion, ItemStack serving) {
        // The three hand locators point to the centre of the food on each bite.
        if (rig.palm < 0 || serving.getItem() == null || motion.elapsedTicks() < 3) return;
        int socket = rig.palm;
        if (socket < 0 || !motion.visible[socket]) return;
        int offset = socket * 12;
        float[] m = motion.transforms, p = rig.bones[socket].rest;
        HAND.clear();
        for (int j = 0; j < 4; j++) {
            HAND.put(m[offset + j])
                .put(m[offset + 4 + j])
                .put(m[offset + 8 + j])
                .put(j == 3 ? 1F : 0F);
        }
        HAND.flip();
        int previous = MinecraftForgeClient.getRenderPass();
        GL11.glPushMatrix();
        try {
            GL11.glMultMatrix(HAND);
            GL11.glTranslatef(p[0] - .5F, p[1] - .5F, p[2] + .04F);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            sprite(serving, null);
        } finally {
            ForgeHooksClient.setRenderPass(previous);
            GL11.glPopMatrix();
        }
    }

    /** The attachment shares the animated hand's position. Its direction follows the shot, not the bent elbow. */
    static void held(LatteRig rig, LatteMotion motion, ItemStack item) {
        LatteBattlePose pose = motion.battle;
        if (pose.socket < 0 || !motion.visible[pose.socket] || item.getItem() == null) return;
        int o = pose.socket * 12;
        float[] p = rig.bones[pose.socket].rest, m = motion.transforms;
        int pass = MinecraftForgeClient.getRenderPass();
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(
                m[o] * p[0] + m[o + 1] * p[1] + m[o + 2] * p[2] + m[o + 3],
                m[o + 4] * p[0] + m[o + 5] * p[1] + m[o + 6] * p[2] + m[o + 7],
                m[o + 8] * p[0] + m[o + 9] * p[1] + m[o + 10] * p[2] + m[o + 11]);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glRotatef(pose.angle, 0, 1, 0);
            GL11.glRotatef(pose.elevation, 1, 0, 0);
            if (pose.grip == Grip.GUN) {
                if (!pose.gun.render(item)) gun(item, LatteGunPose.PLAYER_SCALE / rig.worldScale);
                return;
            }
            float size = rig.height * .39F;
            GL11.glScalef(size, size, size);
            switch (pose.grip) {
                case BOW -> {
                    GL11.glRotatef(45, 1, 0, 0);
                    GL11.glRotatef(-90, 0, 1, 0);
                    GL11.glTranslatef(-.64F, -.62F, .04F);
                }
                case SHIELD -> GL11.glTranslatef(-.5F, -.5F, .15F);
                case CROSSBOW -> {
                    // TConstruct's stock runs along the diagonal through pixel (11,11).
                    // Turn it downrange, with the string spanning the palms' horizontal plane.
                    GL11.glRotatef(90, 1, 0, 0);
                    GL11.glRotatef(45, 0, 0, 1);
                    GL11.glTranslatef(-4.5F / 16, -4.5F / 16, 0);
                }
                default -> {
                    GL11.glRotatef(-45, 1, 0, 0);
                    GL11.glRotatef(90, 0, 1, 0);
                    GL11.glTranslatef(-.8F, -.2F, .04F);
                }
            }
            sprite(item, pose);
        } finally {
            ForgeHooksClient.setRenderPass(pass);
            GL11.glPopMatrix();
        }
    }

    /** Only generic Core implementations reach this path. The two observer adapters own their full transforms. */
    private static void gun(ItemStack item, double scale) {
        ItemRenderType type = ItemRenderType.EQUIPPED;
        GL11.glPushMatrix();
        try {
            IItemRenderer renderer = MinecraftForgeClient.getItemRenderer(item, type);
            if (renderer == null) return;
            GL11.glRotatef(180, 0, 1, 0);
            GL11.glScaled(scale, scale, scale);
            GL11.glColor4f(1, 1, 1, 1);
            renderer.renderItem(type, item);
        } catch (RuntimeException | LinkageError unsupported) {
            // A custom-only item has no standalone observer renderer.
        } finally {
            GL11.glPopMatrix();
        }
    }

    /** ToolCore advertises zero vanilla passes. Its FlexibleToolRenderer examines ten material/effect slots. */
    static int layers(ItemStack stack) {
        if (stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("InfiTool", 10)) return 10;
        Item item = stack.getItem();
        return item.requiresMultipleRenderPasses() ? item.getRenderPasses(stack.getItemDamage()) : 1;
    }

    /** ProjectileWeapon uses the native DrawSpeed even when this companion needs longer to pull the string. */
    static int useRemaining(ItemStack stack, LatteBattlePose pose) {
        if (pose == null || pose.grip != Grip.BOW && pose.grip != Grip.CROSSBOW
            || pose.beat != Beat.AIM && pose.beat != Beat.LOAD
            || !stack.hasTagCompound()
            || !stack.getTagCompound()
                .hasKey("InfiTool", 10))
            return -1;
        NBTTagCompound parts = stack.getTagCompound()
            .getCompoundTag("InfiTool");
        int draw = parts.getInteger("DrawSpeed");
        if (draw <= 0 || parts.getBoolean("Loaded")) return -1;
        int max = stack.getMaxItemUseDuration();
        return draw > max ? -1 : max - Math.round(draw * Math.max(0, Math.min(1, pose.bowPull)));
    }

    private static void sprite(ItemStack stack, LatteBattlePose pose) {
        Item item = stack.getItem();
        int passes, remaining;
        try {
            passes = layers(stack);
            remaining = useRemaining(stack, pose);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(
                    stack.getItemSpriteNumber() == 0 ? TextureMap.locationBlocksTexture
                        : TextureMap.locationItemsTexture);
        } catch (RuntimeException | LinkageError unsupported) {
            // Some custom-only models require private tags absent from the display stack.
            return;
        }
        for (int pass = 0; pass < Math.min(16, Math.max(1, passes)); pass++) {
            ForgeHooksClient.setRenderPass(pass);
            IIcon icon;
            int color;
            try {
                // The native bow and crossbow require the same stack reference for both parameters.
                // This selects their animated material layers without editing a watched tag or the player's use state.
                if (remaining >= 0)
                    icon = item.getIcon(stack, pass, Minecraft.getMinecraft().thePlayer, stack, remaining);
                else if (pose != null && pose.drawStage >= 0 && item == Items.bow)
                    icon = Items.bow.getItemIconForUseDuration(pose.drawStage);
                else icon = item.getIcon(stack, pass);
                if (icon == null) continue;
                if ("tinker:blanksprite".equals(icon.getIconName()) || "tinker:blankface".equals(icon.getIconName()))
                    continue;
                color = item.getColorFromItemStack(stack, pass);
            } catch (RuntimeException | LinkageError unsupported) {
                continue;
            }
            GL11.glColor4f((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
            ItemRenderer.renderItemIn2D(
                Tessellator.instance,
                icon.getMaxU(),
                icon.getMinV(),
                icon.getMinU(),
                icon.getMaxV(),
                Math.max(1, icon.getIconWidth()),
                Math.max(1, icon.getIconHeight()),
                .08F);
        }
    }
}

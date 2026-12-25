// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.nio.FloatBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Draw an offered item in the live palm transform. No inventory, actor or gameplay state is changed here. */
final class LatteBite {

    private static final FloatBuffer HAND = BufferUtils.createFloatBuffer(16);

    private LatteBite() {}

    /** Called inside Slot.draw's model-space depth, alpha, texture and color scope. */
    static void draw(LatteRig rig, LatteMotion motion, ItemStack serving) {
        // Ward is rescue-only. Its parent is the hand locator shared by all companion forms.
        if (rig.palm < 0 || serving.getItem() == null || motion.elapsedTicks() < 3) return;
        int socket = rig.bones[rig.palm].parent;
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
            sprite(serving);
        } finally {
            ForgeHooksClient.setRenderPass(previous);
            GL11.glPopMatrix();
        }
    }

    private static void sprite(ItemStack stack) {
        Item item = stack.getItem();
        int passes;
        try {
            passes = item.requiresMultipleRenderPasses() ? item.getRenderPasses(stack.getItemDamage()) : 1;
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
                icon = item.getIcon(stack, pass);
                if (icon == null) continue;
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

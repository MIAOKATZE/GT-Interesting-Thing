// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.cleanroommc.modularui.drawable.UITexture;
import com.miaokatze.gtit.main.GTInterestingThing;

import codegt.mui2.v7.modules.V8HardwareShaders;

/** Prime Core's two shared surface programs and the fixed toolbar during client loading. */
public final class VendingClientResources {

    private VendingClientResources() {}

    public static void prepare() {
        long start = System.nanoTime();
        try {
            if (!GLContext.getCapabilities().OpenGL20 || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return;
            GL11.glPushAttrib(
                GL11.GL_ENABLE_BIT | GL11.GL_SCISSOR_BIT
                    | GL11.GL_COLOR_BUFFER_BIT
                    | GL11.GL_DEPTH_BUFFER_BIT
                    | GL11.GL_STENCIL_BUFFER_BIT
                    | GL11.GL_CURRENT_BIT
                    | GL11.GL_TEXTURE_BIT);
            try {
                // Core links these on their first use. Do not write even a pixel of the loading screen.
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
                GL11.glScissor(0, 0, 0, 0);
                GL11.glColorMask(false, false, false, false);
                GL11.glDepthMask(false);
                GL11.glStencilMask(0);
                if (V8HardwareShaders.isAvailable()) {
                    V8HardwareShaders.drawSurfaceGrain(0, 0, 8, 8, NekoVendingTheme.INK, .075f);
                    V8HardwareShaders.drawLampBloom(0, 0, 8, 8, NekoVendingTheme.INK, .22f, 2f);
                }
                long linked = System.nanoTime();
                var textures = Minecraft.getMinecraft()
                    .getTextureManager();
                for (UITexture icon : new UITexture[] { NekoGuiTextures.MAIN_TAB_TRADE, NekoGuiTextures.MAIN_TAB_SIGNIN,
                    NekoGuiTextures.MAIN_TAB_LOTTERY, NekoGuiTextures.MAIN_TAB_MAIL, NekoGuiTextures.MODE_TILE,
                    NekoGuiTextures.SORT_SMART, NekoGuiTextures.AUDIO_ON, NekoGuiTextures.SHOW_COINS }) {
                    textures.bindTexture(icon.location);
                }
                GTInterestingThing.LOG.info(
                    "[GTIT] Vending surfaces {} ms, toolbar {} ms",
                    (linked - start) / 1_000_000L,
                    (System.nanoTime() - linked) / 1_000_000L);
            } finally {
                GL11.glPopAttrib();
            }
        } catch (RuntimeException | LinkageError unavailable) {
            GTInterestingThing.LOG.warn("[GTIT] Deferred vending resources to the first window", unavailable);
        }
    }
}

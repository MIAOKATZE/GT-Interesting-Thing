// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;
import java.io.InputStream;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaoui.core.UiClock;

/** A single live prop shares the actor's projection rules but has its own depth and motion clock. */
final class LatteToyCanvas {

    private static final LatteModels.Slot MODEL = new LatteModels.Slot();
    private static final LatteLayer LAYER = new LatteLayer(192);
    // Projected contact plane (bottom-up) and footprint width at the authored camera angle.
    private static final float[] FLOOR = { .22F, .13F, .11F, .10F, .15F };
    private static final float[] WIDTH = { .29F, .26F, .20F, .17F, .28F };
    private static ShaderProgram surface, ink;
    private static int sun, foot, trim;
    private static boolean unavailable, highlighted;
    private static Boolean sheet;
    private static int lastModel, lastMode;
    private static double lastPhase;
    private static long sampled;

    private LatteToyCanvas() {}

    static void clear() {
        MODEL.close();
        LAYER.close();
        if (surface != null && surface.getProgram() != 0) surface.close();
        if (ink != null && ink.getProgram() != 0) ink.close();
        surface = ink = null;
        sheet = null;
        unavailable = false;
        lastModel = -1;
    }

    private static boolean present(ResourceLocation path) {
        try (InputStream stream = Minecraft.getMinecraft()
            .getResourceManager()
            .getResource(path)
            .getInputStream()) {
            return stream.read() == 0x89;
        } catch (IOException missing) {
            return false;
        }
    }

    private static boolean ready() {
        if (unavailable || !LAYER.available() || !UiClock.shadersEnabled() || !GLContext.getCapabilities().OpenGL20)
            return false;
        if (ink != null) return true;
        if (!present(LatteRig.TOY_PALETTE)) {
            unavailable = true;
            return false;
        }
        surface = new ShaderProgram("gtit", "shaders/toy.vert", "shaders/toy.frag");
        ink = new ShaderProgram("gtit", "shaders/sticker.vert", "shaders/toy_ink.frag");
        if (surface.getProgram() == 0 || ink.getProgram() == 0) {
            unavailable = true;
            return false;
        }
        surface.use();
        GL20.glUniform1i(surface.getUniformLocation("palette"), 0);
        sun = surface.getUniformLocation("sun");
        ink.use();
        GL20.glUniform1i(ink.getUniformLocation("silhouette"), 0);
        foot = ink.getUniformLocation("foot");
        trim = ink.getUniformLocation("trim");
        ShaderProgram.unbind();
        return true;
    }

    private static boolean raster(LatteToy toy, boolean glow, long now) {
        int id = toy.model();
        if (lastModel == id && lastMode == toy.mode
            && highlighted == glow
            && LAYER.ready()
            && now >= sampled
            && (toy.phase == lastPhase
                || now - sampled < 8_000_000L && toy.phase > lastPhase && toy.phase - lastPhase < .02))
            return true;
        if (MODEL.animate(id, toy.mode, toy.phase, 0, 0, 0) == null) return false;
        lastModel = -1;
        surface.use();
        GL20.glUniform1f(sun, glow ? (float) Math.sin(2 * Math.PI * toy.phase) : 0);
        ShaderProgram.unbind();
        if (!LAYER.render(MODEL, LatteToy.LENS, surface.getProgram())) return false;
        sampled = now;
        lastModel = id;
        lastMode = toy.mode;
        lastPhase = toy.phase;
        highlighted = glow;
        return true;
    }

    static boolean render(LatteToy toy, boolean flip, boolean glow, long now) {
        try {
            if (!ready() || !raster(toy, glow, now)) return false;
            int index = toy.model() - LatteRig.TOY_BASE;
            float lift = (float) Math.min(1, toy.height / 7);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            LAYER.bind();
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            ink.use();
            GL20.glUniform3f(trim, 1, 0, 0);
            GL20.glUniform3f(foot, FLOOR[index] - .075F * lift, WIDTH[index], .27F * (1 - lift));
            draw(toy, flip, 0, 1, 1, 0);
            return true;
        } catch (RuntimeException failure) {
            unavailable = true;
            GTInterestingThing.LOG.warn("Using the cursor toy sheet", failure);
            return false;
        } finally {
            if (ink != null || surface != null) ShaderProgram.unbind();
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    static void chest(LatteLayer layer, float opacity, boolean lip, float glint) {
        boolean styled = ready();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        layer.bind();
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (styled) {
            ink.use();
            GL20.glUniform3f(foot, .275F, .345F, lip ? 0 : .28F);
            GL20.glUniform3f(trim, opacity, lip ? 1 : 0, glint);
        } else GL11.glColor4f(opacity, opacity, opacity, opacity);
        try {
            if (!lip || styled) LatteCursorCanvas.quad(0, 0, 128, 128, 0, 1, 1, 0);
        } finally {
            if (styled) ShaderProgram.unbind();
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    static boolean fallback(LatteToy toy, boolean flip) {
        if (sheet == null) sheet = present(LatteCursor.TOY_SHEET);
        if (!sheet) return false;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(LatteCursor.TOY_SHEET);
        double u = (toy.cell * 64 + .5) / 1024, v = (toy.strip * 64 + .5) / 1024, span = 63D / 1024;
        draw(toy, flip, u, v, u + span, v + span);
        return true;
    }

    private static void draw(LatteToy toy, boolean flip, double u, double v, double endU, double endV) {
        // Only the actor is mirrored. The tether stays on the physical side of the pointer.
        double x = (flip ? 128 - toy.x : toy.x) - toy.size * .5, y = toy.y - toy.size * .5;
        boolean reverse = toy.mirrored() != flip;
        LatteCursorCanvas.quad(x, y, toy.size, toy.size, reverse ? endU : u, v, reverse ? u : endU, endV);
    }
}

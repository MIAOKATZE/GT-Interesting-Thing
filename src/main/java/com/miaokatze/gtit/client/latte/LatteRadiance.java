// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaoui.core.UiClock;

/** A translucent emission pass before the HUD. Never copy or sample the world framebuffer. */
final class LatteRadiance {

    private static ShaderProgram program;
    private static int aspect, age, landing;
    private static boolean failed;

    private LatteRadiance() {}

    static void reload() {
        if (program != null && program.getProgram() != 0) program.close();
        program = null;
        failed = false;
    }

    private static boolean ready() {
        if (program != null) return program.getProgram() != 0;
        program = new ShaderProgram("gtit", "shaders/arrival.vert", "shaders/arrival.frag");
        if (program.getProgram() == 0) return false;
        aspect = program.getUniformLocation("aspect");
        age = program.getUniformLocation("age");
        landing = program.getUniformLocation("landing");
        return true;
    }

    /** Some drivers defer shader specialization until the first primitive. Never paint a warm-up frame. */
    static void prepare() {
        if (program == null) render(29, true);
    }

    static boolean draw(float t) {
        return t < 29 && render(t, false);
    }

    private static boolean render(float t, boolean warmup) {
        if (failed || !UiClock.shadersEnabled()
            || !GLContext.getCapabilities().OpenGL20
            || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0
            || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) > 0) return false;
        var mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.displayHeight <= 0 || mc.displayWidth <= 0) return false;
        GL11.glPushAttrib(LatteTotem.STATE);
        try {
            if (!ready()) return false;
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE);
            GL11.glColorMask(!warmup, !warmup, !warmup, false);
            program.use();
            GL20.glUniform1f(aspect, (float) mc.displayWidth / mc.displayHeight);
            GL20.glUniform1f(age, t);
            GL20.glUniform1f(landing, LattePose.RESCUE_LAND);
            float edge = warmup ? -0.995F : 1;
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex2f(-1, -1);
            GL11.glVertex2f(edge, -1);
            GL11.glVertex2f(edge, edge);
            GL11.glVertex2f(-1, edge);
            GL11.glEnd();
            return true;
        } catch (RuntimeException problem) {
            failed = true;
            GTInterestingThing.LOG.warn("Using the Cat Totem's geometric effects", problem);
            return false;
        } finally {
            ShaderProgram.unbind();
            GL11.glPopAttrib();
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;
import com.miaokatze.miaoui.core.UiClock;

/** Character material and soft contact pass. Only the silhouette is outlined. */
final class LatteCelPass {

    private static final int SEGMENTS = 10;
    private static final float[] X = new float[SEGMENTS + 1], Y = new float[SEGMENTS + 1];
    private static ShaderProgram surface;
    private static boolean failed;

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = i * 2 * Math.PI / SEGMENTS;
            X[i] = (float) Math.cos(angle);
            Y[i] = (float) Math.sin(angle);
        }
    }

    private LatteCelPass() {}

    static void clear() {
        if (surface != null && surface.getProgram() != 0) surface.close();
        surface = null;
        failed = false;
    }

    static int program() {
        if (failed || !UiClock.shadersEnabled() || !GLContext.getCapabilities().OpenGL20) return 0;
        if (surface != null) return surface.getProgram();
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            surface = new ShaderProgram("gtit", "shaders/latte_actor.vert", "shaders/latte_actor.frag");
            if (surface.getProgram() != 0) {
                state.useProgram(surface.getProgram());
                GL20.glUniform1i(surface.getUniformLocation("palette"), 0);
                return surface.getProgram();
            }
        } catch (RuntimeException exception) {
            GTInterestingThing.LOG.warn("Latte actor shader unavailable", exception);
        }
        failed = true;
        return 0;
    }

    static void shadow(LatteFraming frame, int program) {
        if (frame.count == 0) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            Tessellator tess = Tessellator.instance;
            if (program != 0) {
                GL20.glUseProgram(program);
                tess.startDrawingQuads();
            } else tess.startDrawing(GL11.GL_TRIANGLES);
            float[] s = frame.shadows;
            for (int i = 0; i < frame.count; i += LatteFraming.STRIDE) {
                // A pair of basis vectors of the projected footprint. The
                // shear is signed and follows a turning forearm or calf.
                float x = s[i], y = s[i + 1], rx = s[i + 2], shear = s[i + 3], ry = s[i + 4];
                if (program != 0) {
                    tess.setColorOpaque(Math.round(255 * s[i + 5]), Math.round(255 * s[i + 6]), 255);
                    tess.addVertexWithUV(x - rx, y - shear - ry, 0, -1, -1);
                    tess.addVertexWithUV(x - rx, y - shear + ry, 0, -1, 1);
                    tess.addVertexWithUV(x + rx, y + shear + ry, 0, 1, 1);
                    tess.addVertexWithUV(x + rx, y + shear - ry, 0, 1, -1);
                } else {
                    int alpha = Math.round(255 * (s[i + 5] + s[i + 6]));
                    for (int j = 0; j < SEGMENTS; j++) {
                        tess.setColorRGBA(48, 24, 31, alpha);
                        tess.addVertex(clip(x), clip(y), 0);
                        tess.setColorRGBA(48, 24, 31, 0);
                        tess.addVertex(clip(x + X[j] * rx), clip(y + X[j] * shear + Y[j] * ry), 0);
                        tess.addVertex(clip(x + X[j + 1] * rx), clip(y + X[j + 1] * shear + Y[j + 1] * ry), 0);
                    }
                }
            }
            tess.draw();
        } finally {
            if (program != 0) ShaderProgram.unbind();
            GL11.glPopAttrib();
        }
    }

    private static float clip(float coordinate) {
        return Math.max(0, Math.min(128, coordinate));
    }
}

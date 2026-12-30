// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

import net.minecraft.client.renderer.OpenGlHelper;

import org.lwjgl.opengl.GL11;

import com.miaokatze.miaokatzecore.client.miaovision.SceneViewport;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;

/** The box and prize are independently posed. The same box target supplies both sides of the opening. */
final class LatteChestCanvas {

    private static final LatteModels.Slot BOX = new LatteModels.Slot();
    private static final LatteLayer LAYER = new LatteLayer(192);
    private static final LatteProjection.Lens LENS = new LatteProjection.Lens(-22, 20, 79.2F, 90.12F);
    private static long sampled;
    private static int lastMode;
    private static boolean painted;

    private LatteChestCanvas() {}

    static void clear() {
        BOX.close();
        LAYER.close();
        sampled = 0;
        painted = false;
    }

    static boolean painted() {
        return painted;
    }

    static void draw(LatteChest box, boolean glow, long now) {
        painted = false;
        if (box.opacity <= 0 || box.side < 1) return;
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            state.useProgram(0);
            state.cleanTextureUnits();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glTranslated(box.anchorX, box.anchorY, 0);
            GL11.glScaled(box.side / 128, box.side / 128, 1);
            GL11.glTranslated(-64, -64, 0);
            float weight = (float) box.opacity;
            if (box.emerging) weight *= (float) (1 - LatteScroll.smooth((box.age - .304) / .196));
            boolean layered = false;
            if (box.kind == 0 || box.emerging) {
                int mode = box.emerging ? 3 : box.age < .5 ? 0 : box.hover ? 2 : 1;
                double phase = mode == 0 || mode == 3 ? box.age * 2 : (box.age - .5) * (mode == 2 ? 1 : .5);
                layered = pose(mode, phase - floor(phase), now);
                if (layered) {
                    float glint = glow && mode == 2 ? (float) ((box.age * .64) % 1 * 3) : 0;
                    LatteToyCanvas.chest(LAYER, weight, false, glint);
                    painted = true;
                }
            }
            if (box.kind == 0 || box.reveal <= 0) return;
            LatteToy toy = box.prize;
            toy.x = 64 + (box.x - box.anchorX) * 128 / box.side;
            toy.y = 64 + (box.y - box.anchorY) * 128 / box.side;
            toy.height = max(0, 64 - toy.y);
            toy.size = (box.kind == 4 ? 79 : 71) * box.reveal * sqrt(box.opacity);
            painted |= LatteToyCanvas.render(toy, false, glow, now) || LatteToyCanvas.fallback(toy, false);
            if (layered) LatteToyCanvas.chest(LAYER, weight, true, 0);
        }
    }

    private static boolean pose(int mode, double phase, long now) {
        boolean cached = OpenGlHelper.isFramebufferEnabled() && LAYER.available();
        if (cached && mode == lastMode
            && LAYER.ready()
            && sampled != 0
            && now >= sampled
            && now - sampled < (mode == 1 ? 65_000_000L : 8_000_000L)) return true;
        if (BOX.animate(LatteRig.CHEST, mode, phase, 0, 0, 0) == null) return false;
        if (cached && LAYER.render(BOX, LENS, 0)) {
            sampled = now;
            lastMode = mode;
            return true;
        }
        SceneViewport view = LatteCursorCanvas.directViewport();
        painted = view != null && LatteModels.project(BOX, LENS, view, 0);
        return false;
    }
}

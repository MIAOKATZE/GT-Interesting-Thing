// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.miaovision.SceneViewport;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteTarget;

/** One independent depth buffer per animated layer. Never clear the GUI or invalidate a cached sibling. */
final class LatteLayer implements AutoCloseable {

    private final SceneViewport square;
    private MiaoVisonLiteTarget target;
    private boolean unavailable;

    LatteLayer(int size) {
        square = new SceneViewport(0, 0, size, size);
    }

    boolean available() {
        return !unavailable;
    }

    boolean ready() {
        return target != null && target.sizeMatches(square.width, square.height);
    }

    void bind() {
        target.bindColorTexture();
    }

    boolean render(LatteModels.Slot slot, LatteProjection.Lens lens, int material) {
        if (unavailable) return false;
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            state.useProgram(0);
            state.cleanTextureUnits();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            if (!ready()) {
                if (target != null) target.close();
                target = new MiaoVisonLiteTarget(square.width, square.height);
                target.bindColorTexture();
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
            target.bind(true);
            if (!target.complete()) throw new IllegalStateException("Incomplete Latte framebuffer");
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            return LatteModels.project(slot, lens, square, material);
        } catch (RuntimeException failure) {
            unavailable = true;
            GTInterestingThing.LOG.warn("Latte {}px layer unavailable, using fallback", square.width, failure);
            return false;
        }
    }

    @Override
    public void close() {
        if (target != null) target.close();
        target = null;
        unavailable = false;
    }
}

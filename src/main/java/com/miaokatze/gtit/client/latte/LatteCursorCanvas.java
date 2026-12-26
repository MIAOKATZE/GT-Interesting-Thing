// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.util.glu.GLU;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.miaovision.SceneViewport;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;
import com.miaokatze.miaoui.core.UiClock;

/** A bounded MiaoVision pass shared by the handbook, the live pointer and the local portrait. */
final class LatteCursorCanvas {

    private static final ResourceLocation CAMERAS = new ResourceLocation("gtit", "latte/paw.cam");
    private static final ResourceLocation PADS = new ResourceLocation("gtit", "latte/paw.pads");
    private static final ResourceLocation BADGES = new ResourceLocation("gtit", "textures/latte/accessories.png");
    private static final int SIZE = 256;
    private static final LatteLayer ACTOR = new LatteLayer(SIZE);
    private static final LatteModels.Slot CURSOR = new LatteModels.Slot();
    private static final LatteModels.Slot PORTRAIT = new LatteModels.Slot();
    private static final LatteKeyLegend.Bounds PRINT = new LatteKeyLegend.Bounds();
    private static final float[] PIN = new float[2];
    private static LatteProjection[] projections;
    private static ShaderProgram shader;
    private static int printRegion;
    private static boolean filtering;
    private static boolean unavailable, noShaders, outlined;
    private static int renderedToy, visibleToy;
    private static long lastRender = -1;
    private static int lastModel, lastRow;
    private static float lastPhase;
    private static LatteMotion lastPose;

    private LatteCursorCanvas() {}

    static void clear() {
        CURSOR.close();
        PORTRAIT.close();
        ACTOR.close();
        LatteToyCanvas.clear();
        if (shader != null && shader.getProgram() != 0) shader.close();
        projections = null;
        shader = null;
        unavailable = noShaders = outlined = filtering = false;
        renderedToy = visibleToy = 0;
        lastRender = -1;
        lastPose = null;
    }

    // The last pointer pass, independent of the mounted portrait drawn in the same frame.
    static boolean shaderUsed() {
        return outlined;
    }

    static int toyDrawn() {
        return renderedToy;
    }

    static int toyVisible() {
        return visibleToy;
    }

    private static boolean ready() {
        if (unavailable || projections != null) return !unavailable;
        try (InputStream input = Minecraft.getMinecraft()
            .getResourceManager()
            .getResource(CAMERAS)
            .getInputStream()) {
            projections = LatteProjection.read(input);
            try (InputStream pads = Minecraft.getMinecraft()
                .getResourceManager()
                .getResource(PADS)
                .getInputStream()) {
                LatteProjection.readPads(pads, projections);
            } catch (IOException missing) {
                // Older CAM1 and CAM2 packs have only decoration sockets.
                GTInterestingThing.LOG.debug("No paw contact sockets, using default placement", missing);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            unavailable = true;
            GTInterestingThing.LOG.warn("Latte cursor media unavailable", e);
            return false;
        }
    }

    /** Coordinates are relative to the current GUI transform. Character masks stay inside the selected square. */
    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, boolean portrait, long now) {
        return draw(look, row, phase, flip, yaw, pitch, centerX, centerY, side, portrait, now, Float.NaN);
    }

    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, boolean portrait, long now, float heading) {
        return draw(
            look,
            row,
            phase,
            flip,
            yaw,
            pitch,
            centerX,
            centerY,
            side,
            portrait,
            now,
            heading,
            LatteCursor.gesture());
    }

    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, boolean portrait, long now, float heading, LatteGesture gesture) {
        if (!portrait) {
            outlined = false;
            renderedToy = visibleToy = 0;
        }
        if (look < 0 || look >= LatteProjection.LOOKS || !ready() || side < 1) return false;
        int model = portrait ? look : look + LatteRig.CURSOR_BASE;
        LatteProjection projection = projections[look];
        LatteProjection.Lens lens = portrait ? LatteProjection.PORTRAIT : projection.views[row];
        LatteModels.Slot slot = portrait ? PORTRAIT : CURSOR;
        LatteCursorSettings options = LatteCursorSettings.current();
        boolean keyboard = LatteGesture.keyboard(row);
        int code = keyboard && row == gesture.row() ? gesture.legend() : 0;
        // Return, Space, Shift and Backspace retain their structural marks.
        if (!options.legends && code != Keyboard.KEY_BACK) code = 0;
        boolean printed = !portrait && code != 0;
        boolean contact = LatteGesture.paw(row) || keyboard || row == LatteGesture.ROLL;
        boolean offscreen = ACTOR.available() && OpenGlHelper.isFramebufferEnabled();
        long period = contact ? 8_000_000L : row == 0 || row == 15 ? 33_000_000L : 16_000_000L;
        // A move across the screen only changes the final placement. Reuse the last film cell between pose changes.
        // Consecutive keys can share every pose parameter while their printed face changes.
        boolean cached = !keyboard && offscreen
            && ACTOR.ready()
            && model == lastModel
            && lastRow == row
            && now >= lastRender
            && now - lastRender < period
            && lastPose != null
            && (lastPhase >= LatteGesture.CONTACT) == (phase >= LatteGesture.CONTACT);
        float turn = Float.isFinite(heading) ? heading - lens.yaw : 0;
        LatteMotion pose = cached ? lastPose : slot.animate(model, row, phase, yaw, pitch, turn);
        if (pose == null) return false;
        float t = (float) phase;
        if (!cached) {
            lastRender = -1;
            lastPose = null;
            if (offscreen) {
                slot.legend(code, printed ? PRINT.reset() : null);
                try {
                    offscreen = ACTOR.render(slot, lens, portrait ? LatteGesture.cutoff(row, t, SIZE) : 0, 0);
                } finally {
                    slot.legend(0);
                }
            }
            if (offscreen) {
                lastRender = now;
                lastModel = model;
                lastRow = row;
                lastPhase = t;
                lastPose = pose;
            }
        }
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            state.useProgram(0);
            state.cleanTextureUnits();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glTranslated(centerX, centerY, 0);
            GL11.glScaled(side / 128, side / 128, 1);
            GL11.glTranslated(-64, -64, 0);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(1, 1, 1, 1);
            SceneViewport direct = offscreen ? null : directViewport();
            if (!offscreen && direct == null) return false;
            if (flip && offscreen && !keyboard) {
                GL11.glTranslatef(128, 0, 0);
                GL11.glScalef(-1, 1, 1);
            }
            boolean back = row == 5 || row == 6;
            if (!portrait && !back) decorate(options, projection, pose, look, row, 3);
            // The cursor's paws and cap share a depth buffer. Only the world portrait
            // needs a separate key and a mask in front of its lower body.
            boolean impact = gesture.showImpact(now);
            LatteToy toy = portrait ? null : LatteCursor.toy();
            if (toy != null) {
                toy.align(row, phase, now);
                if (!options.reducedMotion && toy.forecast()) {
                    int strike = toy.origin();
                    LatteMotion landing = slot.landing(strike);
                    if (landing != null) toy.contact(strike, LatteGesture.CONTACT, projection, landing);
                }
                toy.contact(row, phase, projection, pose);
            }
            float accent = LatteGesture.paw(row) && impact ? gesture.accent(now) : t;
            LatteKeycap.draw(row, accent, options.glow, options.reducedMotion, false, portrait, impact, toy, code);
            if (offscreen) present(!portrait, printed && PRINT.left < PRINT.right);
            else {
                slot.legend(code);
                try {
                    if (!LatteModels
                        .project(slot, lens, direct, portrait ? LatteGesture.cutoff(row, t, direct.height) : 0))
                        return false;
                } finally {
                    slot.legend(0);
                }
            }
            if (!portrait) {
                if (back) decorate(options, projection, pose, look, row, 3);
                for (int i = back ? 1 : 2; i >= 0; i--) decorate(options, projection, pose, look, row, i);
            }
            LatteKeycap.draw(row, accent, options.glow, options.reducedMotion, true, portrait, impact, toy, code);
            if (toy != null && toy.step(options.reducedMotion ? 0 : options.toy, LatteCursor.held(), now)) {
                if (offscreen && LatteToyCanvas.render(toy, flip, options.glow, now)) {
                    renderedToy = visibleToy = options.toy;
                } else if (LatteToyCanvas.fallback(toy, flip && offscreen)) {
                    visibleToy = options.toy;
                }
            }
            return true;
        }
    }

    private static boolean shader(boolean printed) {
        if (noShaders || !UiClock.shadersEnabled() || !GLContext.getCapabilities().OpenGL20) return false;
        try {
            if (shader == null) {
                shader = new ShaderProgram("gtit", "shaders/sticker.vert", "shaders/sticker.frag");
                if (shader.getProgram() == 0) {
                    noShaders = true;
                    return false;
                }
                shader.use();
                GL20.glUniform1i(shader.getUniformLocation("silhouette"), 0);
                printRegion = shader.getUniformLocation("printRegion");
            } else shader.use();
            if (printed) GL20.glUniform4f(printRegion, PRINT.left, PRINT.bottom, PRINT.right, PRINT.top);
            else if (filtering) GL20.glUniform4f(printRegion, 0, 0, 0, 0);
            filtering = printed;
            return true;
        } catch (RuntimeException badShader) {
            noShaders = true;
            ShaderProgram.unbind();
            GTInterestingThing.LOG.warn("Latte outline shader unavailable", badShader);
            return false;
        }
    }

    private static void present(boolean outline, boolean printed) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        ACTOR.bind();
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        boolean ink = outline && shader(printed);
        if (outline) outlined = ink;
        try {
            if (outline && !ink) {
                // Fixed-function alpha mask for older renderers and shader-disabled packs.
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, org.lwjgl.opengl.GL13.GL_COMBINE);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, org.lwjgl.opengl.GL13.GL_COMBINE_RGB, GL11.GL_REPLACE);
                GL11.glTexEnvi(
                    GL11.GL_TEXTURE_ENV,
                    org.lwjgl.opengl.GL13.GL_SOURCE0_RGB,
                    org.lwjgl.opengl.GL13.GL_PRIMARY_COLOR);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glColor4f(1, .976F, .919F, 1);
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    quad(2 * Math.sin(angle), 2 * Math.cos(angle), 128, 128, 0, 1, 1, 0);
                }
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
                GL11.glColor4f(1, 1, 1, 1);
                GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
            quad(0, 0, 128, 128, 0, 1, 1, 0);
        } finally {
            if (ink) ShaderProgram.unbind();
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    private static void decorate(LatteCursorSettings settings, LatteProjection projection, LatteMotion pose, int shape,
        int row, int socket) {
        int value = settings.accessory(socket);
        if (value == 0 || !projection.pin(socket, row, pose, PIN)) return;
        boolean cat = shape >= 3, profile = row == 4 || row == 5;
        int size = switch (socket) {
            case 0 -> cat ? 23 : 20;
            case 1 -> value == 3 ? 22 : 18;
            case 2 -> value == 1 ? 16 : value == 2 ? 19 : 23;
            default -> value == 2 ? 42 : 62;
        };
        float x = PIN[0], y = PIN[1];
        if (socket == 1) {
            x += cat ? row == 4 ? -25 : row == 5 ? -13 : row == 6 ? -3 : row == 15 ? 8 : 2
                : row == 4 ? -13 : row == 5 ? -4 : 2;
            if (profile) y += cat ? 7 : 2;
        } else if (socket == 2) {
            if (cat && row == 15) {
                x += 3;
                y -= 7;
            } else y += cat ? 2 : 4;
            if (profile) x -= 5;
        }
        int wide = socket == 3 && cat && value != 2 ? 88 : size;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(BADGES);
        double u = 32 * (value - 1), v = 32 * socket;
        quad(
            Math.min(128 - wide, Math.max(0, x - wide * .5)),
            Math.min(128 - size, Math.max(0, y - size * .5)),
            wide,
            size,
            (u + .5) / 96,
            (v + .5) / 128,
            (u + 31.5) / 96,
            (v + 31.5) / 128);
    }

    static void quad(double x, double y, double w, double h, double u, double v, double endU, double endV) {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2d(u, v);
        GL11.glVertex2d(x, y);
        GL11.glTexCoord2d(u, endV);
        GL11.glVertex2d(x, y + h);
        GL11.glTexCoord2d(endU, endV);
        GL11.glVertex2d(x + w, y + h);
        GL11.glTexCoord2d(endU, v);
        GL11.glVertex2d(x + w, y);
        GL11.glEnd();
    }

    /** Only used when framebuffers are disabled. The handbook may have a nested MUI scale and scissor. */
    private static SceneViewport directViewport() {
        FloatBuffer view = BufferUtils.createFloatBuffer(16), projection = BufferUtils.createFloatBuffer(16);
        FloatBuffer lo = BufferUtils.createFloatBuffer(3), hi = BufferUtils.createFloatBuffer(3);
        IntBuffer viewport = BufferUtils.createIntBuffer(16);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, view);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        if (!GLU.gluProject(0, 128, 0, view, projection, viewport, lo)
            || !GLU.gluProject(128, 0, 0, view, projection, viewport, hi)) return null;
        int x = Math.round(lo.get(0)), y = Math.round(lo.get(1));
        int w = Math.round(hi.get(0)) - x, h = Math.round(hi.get(1)) - y;
        return x < 0 || y < 0 || w < 1 || h < 1 ? null : new SceneViewport(x, y, w, h);
    }
}

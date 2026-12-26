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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.util.glu.GLU;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.client.miaovision.SceneViewport;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;
import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteTarget;
import com.miaokatze.miaoui.core.UiClock;

/** A bounded MiaoVision pass shared by the handbook, the live pointer and the local portrait. */
final class LatteCursorCanvas {

    private static final ResourceLocation CAMERAS = new ResourceLocation("gtit", "latte/paw.cam");
    private static final ResourceLocation PADS = new ResourceLocation("gtit", "latte/paw.pads");
    private static final ResourceLocation TOYS = new ResourceLocation("gtit", "textures/latte/toys.png");
    private static final ResourceLocation BADGES = new ResourceLocation("gtit", "textures/latte/accessories.png");
    private static final int SIZE = 256;
    private static final SceneViewport SQUARE = new SceneViewport(0, 0, SIZE, SIZE);
    private static final LatteModels.Slot CURSOR = new LatteModels.Slot();
    private static final LatteModels.Slot PORTRAIT = new LatteModels.Slot();
    private static final float[] PIN = new float[2];
    private static LatteProjection[] projections;
    private static MiaoVisonLiteTarget target;
    private static ShaderProgram shader;
    private static boolean unavailable, noTarget, noShaders, toys;
    private static long lastRender = -1;
    private static int lastModel, lastRow;
    private static float lastPhase;
    private static LatteMotion lastPose;

    private LatteCursorCanvas() {}

    static void clear() {
        CURSOR.close();
        PORTRAIT.close();
        if (target != null) target.close();
        if (shader != null && shader.getProgram() != 0) shader.close();
        projections = null;
        target = null;
        shader = null;
        unavailable = noTarget = noShaders = toys = false;
        lastRender = -1;
        lastPose = null;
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
            // Packs predating the interactive props still have usable actors and
            // keys. Do not bind a missing-texture tile over them on every click.
            try (InputStream sheet = Minecraft.getMinecraft()
                .getResourceManager()
                .getResource(TOYS)
                .getInputStream()) {
                toys = sheet.read() == 0x89;
            } catch (IOException missing) {
                GTInterestingThing.LOG.debug("No cursor toy atlas", missing);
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
        if (look < 0 || look >= LatteProjection.LOOKS || !ready() || side < 1) return false;
        int model = portrait ? look : look + LatteRig.CURSOR_BASE;
        LatteProjection projection = projections[look];
        LatteProjection.Lens lens = portrait ? LatteProjection.PORTRAIT : projection.views[row];
        LatteModels.Slot slot = portrait ? PORTRAIT : CURSOR;
        LatteCursorSettings options = LatteCursorSettings.current();
        boolean contact = LatteGesture.paw(row) || LatteGesture.keyboard(row) || row == LatteGesture.ROLL;
        boolean offscreen = !noTarget && OpenGlHelper.isFramebufferEnabled();
        long period = contact ? 8_000_000L : row == 0 || row == 15 ? 33_000_000L : 16_000_000L;
        // A move across the screen only changes the final placement. Reuse the last film cell between pose changes.
        boolean cached = offscreen && target != null
            && target.sizeMatches(SIZE, SIZE)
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
            if (offscreen) offscreen = raster(slot, lens, portrait ? LatteGesture.cutoff(row, t, SIZE) : 0);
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
            if (flip && offscreen) {
                GL11.glTranslatef(128, 0, 0);
                GL11.glScalef(-1, 1, 1);
            }
            boolean back = row == 5 || row == 6;
            if (!portrait && !back) decorate(options, projection, pose, look, row, 3);
            // The cursor's paws and cap share a depth buffer. Only the world portrait
            // needs a separate key and a mask in front of its lower body.
            LatteGesture gesture = LatteCursor.gesture();
            boolean impact = gesture.showImpact(now);
            LatteToy toy = portrait ? null : LatteCursor.toy();
            if (toy != null) toy.contact(row, phase, projection, pose);
            float accent = LatteGesture.paw(row) && impact ? gesture.accent(now) : t;
            LatteKeycap.draw(row, accent, options.glow, options.reducedMotion, false, portrait, impact, toy);
            if (offscreen) present(!portrait);
            else if (!LatteModels
                .project(slot, lens, direct, portrait ? LatteGesture.cutoff(row, t, direct.height) : 0)) return false;
            if (!portrait) {
                if (back) decorate(options, projection, pose, look, row, 3);
                for (int i = back ? 1 : 2; i >= 0; i--) decorate(options, projection, pose, look, row, i);
            }
            LatteKeycap.draw(row, accent, options.glow, options.reducedMotion, true, portrait, impact, toy);
            if (toy != null && toy.step(!toys || options.reducedMotion ? 0 : options.toy, LatteCursor.held(), now)) {
                play(toy, flip && offscreen);
            }
            return true;
        }
    }

    private static boolean raster(LatteModels.Slot slot, LatteProjection.Lens lens, int crop) {
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            state.useProgram(0);
            state.cleanTextureUnits();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            if (target == null || !target.sizeMatches(SIZE, SIZE)) {
                if (target != null) target.close();
                target = new MiaoVisonLiteTarget(SIZE, SIZE);
                target.bindColorTexture();
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
            target.bind(true);
            if (!target.complete()) throw new IllegalStateException("Incomplete cursor framebuffer");
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            return LatteModels.project(slot, lens, SQUARE, crop);
        } catch (RuntimeException failure) {
            noTarget = true;
            GTInterestingThing.LOG.warn("Drawing Latte directly in the GUI", failure);
            return false;
        }
    }

    private static boolean shader() {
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
            } else shader.use();
            return true;
        } catch (RuntimeException badShader) {
            noShaders = true;
            ShaderProgram.unbind();
            GTInterestingThing.LOG.warn("Latte outline shader unavailable", badShader);
            return false;
        }
    }

    private static void present(boolean outline) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        target.bindColorTexture();
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        boolean ink = outline && shader();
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

    private static void play(LatteToy toy, boolean flip) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(TOYS);
        // Undo the actor mirror for the tether: it lives on the pointer's side of the square.
        double x = (flip ? 128 - toy.x : toy.x) - toy.size * .5, y = toy.y - toy.size * .5;
        double u = (toy.cell * 64 + .5) / 1024, v = (toy.strip * 64 + .5) / 1024, span = 63D / 1024;
        boolean reverse = toy.mirrored() != flip;
        quad(x, y, toy.size, toy.size, reverse ? u + span : u, v, reverse ? u : u + span, v + span);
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

    private static void quad(double x, double y, double w, double h, double u, double v, double endU, double endV) {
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

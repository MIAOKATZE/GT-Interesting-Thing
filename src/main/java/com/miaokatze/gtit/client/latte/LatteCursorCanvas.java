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

/** A bounded MiaoVision pass for the handbook preview and the live pointer. */
final class LatteCursorCanvas {

    private static final ResourceLocation CAMERAS = new ResourceLocation("gtit", "latte/paw.cam");
    private static final ResourceLocation PADS = new ResourceLocation("gtit", "latte/paw.pads");
    private static final int SIZE = 256;
    private static final LatteLayer ACTOR = new LatteLayer(SIZE);
    private static final LatteModels.Slot CURSOR = new LatteModels.Slot();
    private static final LatteKeyLegend.Bounds PRINT = new LatteKeyLegend.Bounds();
    private static final LatteActorPose.Frame FRAME = new LatteActorPose.Frame();
    private static final LatteModels.Slot FORECAST = new LatteModels.Slot();
    private static final float[] CONTACT = new float[2];
    private static int lastContact = -1;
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
    private static LatteGesture lastGesture;
    private static boolean lastQuiet, lastRibbon, lastMirror;
    private static int lastMaterial;

    private LatteCursorCanvas() {}

    static void clear() {
        CURSOR.close();
        FORECAST.close();
        LatteCelPass.clear();
        lastGesture = null;
        lastContact = -1;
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

    /** Predicted centre of the downstroke in the unmirrored 128px square. */
    static boolean anchor(int look, int row, float[] xy) {
        if (look < 0 || look >= LatteProjection.LOOKS
            || !LatteGesture.paw(row)
            || xy == null
            || xy.length < 2
            || !ready()) return false;
        int key = look * LatteRig.CURSOR_CLIPS + row;
        if (key != lastContact) {
            LatteMotion pose = FORECAST.forecast(look + LatteRig.CURSOR_BASE, row);
            LatteProjection projection = projections[look];
            if (pose == null || !projection.pad(LatteGesture.right(row) ? 1 : 0, row, pose, xy)) return false;
            if (row == LatteGesture.BOTH || row == LatteGesture.FLANKS) {
                if (!projection.pad(1, row, pose, CONTACT)) return false;
                xy[0] = (xy[0] + CONTACT[0]) * .5F;
                xy[1] = (xy[1] + CONTACT[1]) * .5F;
            }
            CONTACT[0] = xy[0];
            CONTACT[1] = xy[1];
            lastContact = key;
        }
        xy[0] = CONTACT[0];
        xy[1] = CONTACT[1];
        return true;
    }

    /** Coordinates are relative to the current GUI transform. Character masks stay inside the selected square. */
    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, long now) {
        return draw(look, row, phase, flip, yaw, pitch, centerX, centerY, side, now, Float.NaN);
    }

    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, long now, float heading) {
        return draw(look, row, phase, flip, yaw, pitch, centerX, centerY, side, now, heading, LatteCursor.gesture());
    }

    static boolean draw(int look, int row, double phase, boolean flip, float yaw, float pitch, double centerX,
        double centerY, double side, long now, float heading, LatteGesture gesture) {
        outlined = false;
        renderedToy = visibleToy = 0;
        if (look < 0 || look >= LatteProjection.LOOKS || !ready() || side < 1) return false;
        int model = look + LatteRig.CURSOR_BASE;
        LatteProjection projection = projections[look];
        if (row < 0 || row >= projection.views.length) return false;
        LatteCursorSettings options = LatteCursor.options();
        boolean keyboard = LatteGesture.keyboard(row);
        int code = keyboard && row == gesture.row() ? gesture.legend() : 0;
        // Return, Space, Shift and Backspace retain their structural marks.
        if (!options.legends && code != Keyboard.KEY_BACK) code = 0;
        boolean printed = code != 0;
        boolean contact = LatteGesture.paw(row) || keyboard || row == LatteGesture.ROLL;
        boolean offscreen = ACTOR.available() && OpenGlHelper.isFramebufferEnabled();
        boolean mirror = flip && offscreen && !keyboard;
        boolean ribbon = options.ribbon && look == 3;
        int material = offscreen ? LatteCelPass.program() : 0;
        LatteCursorPath path = LatteCursor.path();
        LatteAttention mood = LatteCursor.attention();
        long period = contact ? 8_000_000L : LatteActorPose.period(row, path, mood);
        // Moving the film cell need not redraw the mesh. A session switch, a new
        // print, or a crossing of the actual downstroke always invalidates it.
        boolean cached = !keyboard && offscreen
            && ACTOR.ready()
            && lastPose != null
            && lastGesture == gesture
            && lastModel == model
            && lastRow == row
            && lastQuiet == options.reducedMotion
            && lastRibbon == ribbon
            && lastMirror == mirror
            && lastMaterial == material
            && now >= lastRender
            && now - lastRender < period
            && (lastPhase >= LatteGesture.CONTACT) == (phase >= LatteGesture.CONTACT)
            && Math.abs(lastPhase - phase) <= .075;
        LatteMotion pose = lastPose;
        if (!cached) {
            FRAME.gesture = gesture;
            FRAME.path = path;
            FRAME.scroll = LatteCursor.scroll();
            FRAME.mood = mood;
            FRAME.quiet = options.reducedMotion;
            FRAME.mirror = mirror;
            FRAME.ribbon = ribbon;
            FRAME.phase = phase;
            FRAME.yaw = yaw;
            FRAME.pitch = pitch;
            FRAME.heading = heading;
            FRAME.row = row;
            FRAME.now = now;
            pose = CURSOR.perform(model, projection, FRAME);
        }
        if (pose == null) return false;
        if (pose.actor == null) material = 0;
        LatteProjection.Lens lens = pose.lens == null ? projection.views[row] : pose.lens;
        float t = (float) phase;
        if (!cached) {
            lastRender = -1;
            lastPose = null;
            if (offscreen) {
                CURSOR.legend(code, printed ? PRINT.reset() : null);
                try {
                    offscreen = ACTOR.render(CURSOR, lens, material);
                } finally {
                    CURSOR.legend(0);
                }
            }
            if (offscreen) {
                lastRender = now;
                lastGesture = gesture;
                lastQuiet = options.reducedMotion;
                lastRibbon = ribbon;
                lastMirror = mirror;
                lastMaterial = material;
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
            if (pose.actor != null) LatteCelPass.shadow(pose.actor.framing, offscreen ? material : 0);
            boolean impact = gesture.showImpact(now);
            LatteToy toy = LatteCursor.toy();
            toy.align(row, phase, now);
            if (!options.reducedMotion && toy.forecast()) {
                int strike = toy.origin();
                LatteMotion landing = CURSOR.landing(strike);
                if (landing != null) toy.contact(strike, LatteGesture.CONTACT, projection, landing);
            }
            toy.contact(row, phase, projection, pose);
            float accent = LatteGesture.paw(row) && impact ? gesture.accent(now) : t;
            LatteCursorEffects.draw(row, accent, options.glow, options.reducedMotion, false, impact, toy);
            if (offscreen) present(printed && PRINT.left < PRINT.right);
            else {
                CURSOR.legend(code);
                try {
                    if (!LatteModels.project(CURSOR, lens, direct, 0)) return false;
                } finally {
                    CURSOR.legend(0);
                }
            }
            LatteCursorEffects.draw(row, accent, options.glow, options.reducedMotion, true, impact, toy);
            if (toy.step(options.reducedMotion ? 0 : options.toy, LatteCursor.held(), now)) {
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

    private static void present(boolean printed) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        ACTOR.bind();
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        boolean ink = shader(printed);
        outlined = ink;
        try {
            if (!ink) {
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
    static SceneViewport directViewport() {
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

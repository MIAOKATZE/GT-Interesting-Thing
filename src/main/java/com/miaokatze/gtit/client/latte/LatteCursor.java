// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.gtit.latte.LattePose;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A local puppet only. No input is consumed and no gesture is sent to the server. */
@SideOnly(Side.CLIENT)
public final class LatteCursor {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final LatteCursorPath PATH = new LatteCursorPath();
    private static final LatteGesture LIVE = new LatteGesture();
    private static final LatteGesture DEMO = new LatteGesture();
    private static long last, previewStart;
    private static boolean sampled, mirrored, drawn;
    private static int strokes, action, shape;
    private static boolean previewed, dragging, wasScreen;
    private static double hudX, hudY;

    private LatteCursor() {}

    static void clear() {
        hide();
        beginFrame();
        DEMO.reset();
        previewStart = 0;
        previewed = false;
        strokes = shape = action = 0;
        LatteCursorCanvas.clear();
    }

    private static void hide() {
        if (last != 0 || dragging || LIVE.row() != 0) {
            PATH.reset();
            LIVE.reset();
            last = 0;
            sampled = false;
            dragging = false;
        }
    }

    static void beginFrame() {
        sampled = mirrored = drawn = false;
        if (LIVE.holding()) {
            if (!LatteCursorSettings.current().keyboard || !available()) hide();
            else LatteCursorKeys.releaseMissing(LIVE, System.nanoTime());
        }
    }

    static boolean mirrored() {
        return mirrored;
    }

    static boolean drawn() {
        return drawn;
    }

    static int liveRow() {
        return LIVE.row();
    }

    static float livePhase() {
        return LIVE.phase;
    }

    static int strokes() {
        return strokes;
    }

    static int action() {
        return action;
    }

    static int shape() {
        return shape;
    }

    static boolean previewed() {
        return previewed;
    }

    private static boolean available() {
        return !LatteTotem.active() && LatteCursorInput.visible(MC) && !LatteCursorInput.typing(MC);
    }

    static boolean press(int code, boolean down) {
        int row = LatteCursorKeys.gesture(code);
        if (!down) {
            if (row != 0) LIVE.release(row, System.nanoTime());
            return false;
        }
        if (!available() || !LatteCursorKeys.accepts(code, false)) return false;
        long now = System.nanoTime();
        if (row == 0) LIVE.key(now, false);
        else if (!LIVE.hold(row, now)) return false;
        strokes++;
        return true;
    }

    static void tap(int button) {
        if (button < 0 || button > 2 || !LatteCursorSettings.current().mouse || !available()) return;
        int row = switch (button) {
            case 0 -> LatteGesture.LEFT;
            case 1 -> LatteGesture.RIGHT;
            default -> LatteGesture.BOTH;
        };
        if (button == 0 && MC.currentScreen != null) dragging = true;
        LIVE.begin(row, System.nanoTime(), false);
        strokes++;
    }

    static void release(int button) {
        if (button == 0) dragging = false;
    }

    static void wheel(int sign) {
        LatteCursorSettings s = LatteCursorSettings.current();
        if (sign == 0 || !s.mouse || s.reducedMotion || !available() || LIVE.row() == LatteGesture.ROLL) return;
        LIVE.begin(LatteGesture.ROLL, System.nanoTime(), false);
        strokes++;
    }

    public static void tryPreview(boolean key) {
        preview(key ? 0 : LatteGesture.LEFT);
    }

    public static void tryKey(int code) {
        preview(LatteCursorKeys.gesture(code));
    }

    private static void preview(int row) {
        if (!LatteHandbook.showingCursor()) return;
        long now = System.nanoTime();
        if (row == 0) DEMO.key(now, true);
        else DEMO.begin(row, now, true);
        strokes++;
    }

    public static void renderPreview(float x, float y, float w, float h) {
        long now = System.nanoTime();
        int look = look();
        if (look + 1 != shape || previewStart == 0) {
            DEMO.reset();
            previewStart = now;
        }
        cue(DEMO.sample(now));
        shape = look + 1;
        action = DEMO.row();
        double t = action == 0 ? (now - previewStart) % 3_300_000_000L / 3_300_000_000D : DEMO.phase;
        previewed = LatteCursorCanvas
            .draw(look, action, t, false, 0, 0, x + w * .5, y + h * .5, Math.min(w, h) - 2, false, now);
    }

    private static int look() {
        var view = LatteClient.view();
        return LatteCursorSettings.current()
            .shape(view == null ? 0 : view.appearance.ordinal());
    }

    private static void cue(int cue) {
        if (cue != 0) LatteSound.touch(
            LatteGesture.keyboard(cue),
            cue == LatteGesture.RIGHT || cue == LatteGesture.OTHER || cue == LatteGesture.SHIFT_RIGHT);
    }

    private static void sample(long now) {
        // A dense inventory can take longer than the entire impact to draw between the two passes.
        if (sampled) return;
        sampled = true;
        cue(LIVE.sample(now));
    }

    static boolean showImpact(long now) {
        return LIVE.showImpact(now);
    }

    static boolean mirror(LatteCompanion.Frame frame, LattePose pose, int appearance) {
        if (LIVE.row() == 0 || LIVE.row() == LatteGesture.ROLL || !LatteCursorSettings.current().mirror) return false;
        if (pose.eating() || pose == LattePose.SERVE
            || pose == LattePose.SERVE_SEATED
            || pose == LattePose.RESCUE
            || !available()) return false;
        long now = System.nanoTime();
        sample(now);
        int row = LIVE.row();
        if (row == 0 || row == LatteGesture.ROLL) return false;
        int side = Math.min(frame.width(), frame.height());
        mirrored = LatteCursorCanvas.draw(
            appearance,
            row,
            LIVE.phase,
            false,
            0,
            0,
            frame.x() + frame.width() * .5,
            frame.y() + frame.height() * .5,
            side,
            true,
            now);
        return mirrored;
    }

    static void screen(GuiScreen screen, int mx, int my) {
        if (MC.currentScreen != screen) return;
        if (!LatteHandbook.showingCursor()) {
            DEMO.reset();
            previewed = false;
            previewStart = 0;
        }
        draw(screen.width, screen.height, mx, my, true);
    }

    static void hud(int width, int height) {
        draw(width, height, 0, 0, false);
    }

    private static void draw(int width, int height, double mx, double my, boolean screen) {
        if (width <= 0 || height <= 0 || !available()) {
            hide();
            return;
        }
        LatteCursorSettings s = LatteCursorSettings.current();
        long now = System.nanoTime();
        if (screen != wasScreen || last == 0 || now - last > 600_000_000L) {
            PATH.reset();
            hudX = width * .8;
            hudY = height * .68;
            wasScreen = screen;
            last = now;
        }
        double dt = (now - last) / 1_000_000_000D;
        last = now;
        double size = Math.min(Math.min(width, height), Math.min(64, Math.max(30, height * .115)) * s.size * .01);
        if (!screen) {
            // A grabbed mouse has no absolute screen position. Use its already-consumed camera motion.
            hudX = clamp(hudX + MC.mouseHelper.deltaX * .16, width * .64, width * .91);
            hudY = clamp(hudY - MC.mouseHelper.deltaY * .16, height * .23, height * .78);
            mx = hudX;
            my = hudY;
            dragging = false;
        }
        if (dragging && (!s.mouse || !Mouse.isButtonDown(0))) dragging = false;
        PATH.move(dt, mx, my, size, width, height, dragging, s.reducedMotion, s.intensity);
        sample(now);
        int row = LIVE.row() == 0 ? PATH.row : LIVE.row();
        double phase = LIVE.row() == 0 ? PATH.phase : LIVE.phase;
        boolean follow = LIVE.row() == 0;
        float heading = follow && row >= 2 && row <= 7 && !s.reducedMotion ? PATH.heading : Float.NaN;
        if (dragging && !s.reducedMotion && Math.hypot(PATH.x - mx, PATH.y - my) > size * .34) thread(mx, my, size);
        drawn = LatteCursorCanvas.draw(
            look(),
            row,
            phase,
            follow && Float.isNaN(heading) && PATH.flip,
            follow ? PATH.lookX : 0,
            follow ? PATH.lookY : 0,
            PATH.x,
            PATH.y,
            size,
            false,
            now,
            heading);
    }

    private static double clamp(double x, double lo, double hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    /** Leave the native item, drag marker and cursor hotspot visible. */
    private static void thread(double x, double y, double size) {
        double dx = PATH.x - x, dy = PATH.y - y, len = Math.hypot(dx, dy);
        double r = size * .066;
        double end = 1 - Math.min(.7, (13 + r) / len);
        if (end <= .26 || len < 18) return;
        GL11.glPushAttrib(LatteTotem.STATE);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Tessellator out = Tessellator.instance;
            double ex = PATH.x - end * dx, ey = PATH.y - end * dy;
            out.startDrawingQuads();
            out.setColorRGBA_I(0xA94B39, 203);
            for (int j = 0; j < 10; j++) {
                double a = end * j * .1, b = end * (j + 1) * .1;
                double ax = PATH.x - a * dx, ay = PATH.y - a * dy + size * .17 * Math.sin(Math.PI * j / 10);
                double bx = PATH.x - b * dx, by = PATH.y - b * dy + size * .17 * Math.sin(Math.PI * (j + 1) / 10);
                double nx = .48 * dy / len, ny = -.48 * dx / len;
                out.addVertex(ax - nx, ay - ny, 0);
                out.addVertex(ax + nx, ay + ny, 0);
                out.addVertex(bx + nx, by + ny, 0);
                out.addVertex(bx - nx, by - ny, 0);
            }
            out.draw();
            out.startDrawing(GL11.GL_TRIANGLE_FAN);
            out.setColorRGBA_I(0xFFBF89, 255);
            out.addVertex(ex - r * .29, ey - r * .25, 0);
            out.setColorRGBA_I(0xDF6B53, 255);
            for (int i = 0; i <= 14; i++) {
                double a = i * Math.PI / 7;
                out.addVertex(ex + r * Math.cos(a), ey + r * Math.sin(a), 0);
            }
            out.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }
}

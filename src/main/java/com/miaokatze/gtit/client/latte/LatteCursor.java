// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.gtit.latte.LattePose;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A local puppet only. No input is consumed and no gesture is sent to the server. */
@SideOnly(Side.CLIENT)
public final class LatteCursor {

    public static final ResourceLocation TOY_SHEET = new ResourceLocation("gtit", "textures/latte/toys.png");

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final LatteCursorPath PATH = new LatteCursorPath();
    private static final LatteGesture LIVE = new LatteGesture();
    private static final LatteGesture DEMO = new LatteGesture();
    private static final LatteToy PLAY = new LatteToy();
    private static final LatteToy PREVIEW = new LatteToy();
    private static long last, previewStart, previewTap;
    private static boolean sampled, mirrored, drawn;
    private static int strokes, action, shape;
    private static boolean previewed, dragging, wasScreen;
    private static double hudX, hudY;
    private static double grabX, grabY;
    private static boolean pulled;

    private LatteCursor() {}

    static void clear() {
        hide();
        beginFrame();
        DEMO.reset();
        PREVIEW.clear();
        previewStart = previewTap = 0;
        previewed = false;
        strokes = shape = action = 0;
        LatteCursorCanvas.clear();
    }

    private static void hide() {
        if (last != 0 || dragging || LIVE.row() != 0) {
            PATH.reset();
            LIVE.reset();
            last = 0;
            sampled = dragging = pulled = false;
            PLAY.clear();
        }
    }

    static void beginFrame() {
        sampled = mirrored = drawn = false;
        if (LIVE.holding()) {
            LatteCursorSettings options = LatteCursorSettings.current();
            boolean enabled = LIVE.owner() > 0 ? options.keyboard : options.mouse;
            if (!enabled || !available()) hide();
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
            LIVE.release(code, System.nanoTime());
            return false;
        }
        if (!available() || !LatteCursorKeys.accepts(code, false)) return false;
        long now = System.nanoTime();
        if (!LIVE.down(code, row, now)) return false;
        dragging = pulled = false;
        PLAY.start(LatteCursorSettings.current().toy, LIVE.row(), 0, now);
        strokes++;
        return true;
    }

    static void tap(int button) {
        if (!LatteCursorSettings.current().mouse || !available()) return;
        int row = LatteGesture.button(button, PATH.resting());
        long now = System.nanoTime();
        if (row == 0 || !LIVE.down(-1 - button, row, now)) return;
        PLAY.start(LatteCursorSettings.current().toy, row, 0, now);
        dragging = button == 0 && MC.currentScreen != null;
        pulled = false;
        if (dragging) {
            grabX = Mouse.getEventX();
            grabY = Mouse.getEventY();
        }
        strokes++;
    }

    static void release(int button) {
        LIVE.release(-1 - button, System.nanoTime());
        if (button == 0) dragging = pulled = false;
    }

    static void wheel(int sign) {
        LatteCursorSettings s = LatteCursorSettings.current();
        if (sign == 0 || !s.mouse || s.reducedMotion || !available() || pulled) return;
        long now = System.nanoTime();
        dragging = false;
        if (s.toy != 0) {
            // A wheel detent has no matching up edge. Author a short side stroke.
            int row = sign > 0 ? LatteGesture.FLANK_RIGHT : LatteGesture.FLANK_LEFT;
            if (!LIVE.flick(row, now)) return;
            PLAY.start(s.toy, row, sign, now);
        } else {
            if (!LIVE.wheel(sign, now)) return;
            PLAY.clear();
        }
        strokes++;
    }

    public static void tryPreview(boolean key) {
        long now = System.nanoTime();
        boolean pet = !key && previewTap != 0
            && now - previewTap < 350_000_000L
            && !LatteCursorSettings.current().reducedMotion;
        previewTap = key || pet ? 0 : now;
        preview(key ? 0 : pet ? LatteGesture.PET : LatteGesture.LEFT);
    }

    public static void tryToy() {
        LatteCursorSettings settings = LatteCursorSettings.current();
        previewTap = 0;
        preview(settings.toy == 0 || settings.reducedMotion ? LatteGesture.LEFT : LatteGesture.STALK);
    }

    public static void tryKey(int code) {
        if (LatteCursorSettings.supported(code)) preview(0, code);
    }

    private static void preview(int row) {
        preview(row, 0);
    }

    private static void preview(int row, int code) {
        if (!LatteHandbook.showingCursor()) return;
        long now = System.nanoTime();
        if (code != 0) DEMO.previewKey(code, now);
        else if (row == 0) DEMO.key(now, true);
        else DEMO.begin(row, now, true);
        int origin = row == LatteGesture.STALK ? LatteGesture.PAT : DEMO.row();
        PREVIEW.start(LatteCursorSettings.current().toy, origin, 0, now);
        strokes++;
    }

    public static void renderPreview(float x, float y, float w, float h) {
        long now = System.nanoTime();
        int look = look();
        if (look + 1 != shape || previewStart == 0) {
            DEMO.reset();
            PREVIEW.clear();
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
            LatteGesture.right(cue) || cue == LatteGesture.OTHER
                || cue == LatteGesture.SHIFT_RIGHT
                || cue == LatteGesture.PAT);
    }

    private static void sample(long now) {
        // A dense inventory can take longer than the entire impact to draw between the two passes.
        if (sampled) return;
        sampled = true;
        cue(LIVE.sample(now));
    }

    static LatteGesture gesture() {
        return LatteHandbook.showingCursor() ? DEMO : LIVE;
    }

    static LatteToy toy() {
        return LatteHandbook.showingCursor() ? PREVIEW : PLAY;
    }

    static boolean held() {
        return LatteHandbook.showingCursor() ? DEMO.winding() : LIVE.holding() || dragging && pulled;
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
            PREVIEW.clear();
            previewed = false;
            previewStart = previewTap = 0;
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
            dragging = pulled = false;
        }
        if (dragging && (!s.mouse || s.reducedMotion || !Mouse.isButtonDown(0))) dragging = pulled = false;
        if (dragging && !pulled && Math.hypot(Mouse.getX() - grabX, Mouse.getY() - grabY) > 5) {
            pulled = true;
            if (LIVE.owner() == -1) LIVE.reset();
        }
        boolean tow = dragging && pulled;
        PATH.move(dt, mx, my, size, width, height, tow, s.reducedMotion, s.intensity);
        sample(now);
        int row = LIVE.row() == 0 ? PATH.displayRow() : LIVE.row();
        double phase = LIVE.row() == 0 ? PATH.displayPhase() : LIVE.progress();
        boolean follow = LIVE.row() == 0;
        boolean turn = follow && (row >= 2 && row <= 7 || row == LatteGesture.WALK) && !s.reducedMotion;
        float heading = turn ? PATH.heading : Float.NaN;
        if (tow && s.toy != 0) {
            double k = LatteProjection.SIZE / size;
            PLAY.pull((mx - PATH.x) * k, (my - PATH.y) * k, PATH.vx * k, PATH.vy * k, now);
        } else if (tow && Math.hypot(PATH.x - mx, PATH.y - my) > size * .34) thread(mx, my, size);
        drawn = LatteCursorCanvas.draw(
            look(),
            row,
            phase,
            tow ? PATH.dragFlip : follow && !turn && PATH.flip,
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

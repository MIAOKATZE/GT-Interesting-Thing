// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;

import com.miaokatze.gtit.latte.LatteHandbook;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A local puppet only. No input is consumed and no gesture is sent to the server. */
@SideOnly(Side.CLIENT)
public final class LatteCursor {

    public static final ResourceLocation TOY_SHEET = new ResourceLocation("gtit", "textures/latte/toys.png");

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final LatteCursorSession LIVE = new LatteCursorSession();
    private static final LatteCursorSession DEMO = new LatteCursorSession();
    private static LatteCursorSession painting;
    private static GuiScreen previous;
    private static long last, previewStart, previewTap, previewTime;
    private static int strokes, action, shape;
    private static boolean drawn, previewed, dragging, pulled;
    private static double hudX, hudY, grabX, grabY;
    private static int residual;

    private LatteCursor() {}

    static void clear() {
        hide();
        closePreview();
        drawn = false;
        strokes = 0;
        LatteCursorCanvas.clear();
        LatteChestCanvas.clear();
    }

    private static void closePreview() {
        DEMO.reset();
        previewStart = previewTap = previewTime = 0;
        previewed = false;
        shape = action = 0;
    }

    private static void hide() {
        if (last != 0 || dragging || LIVE.gesture.row() != 0 || LIVE.scroll.active) LIVE.reset();
        previous = null;
        last = residual = 0;
        dragging = pulled = false;
    }

    static void beginFrame() {
        drawn = false;
        if (last != 0 && (previous != MC.currentScreen || !LatteCursorInput.visible(MC))) hide();
        if (LIVE.gesture.holding()) {
            LatteCursorSettings s = LatteCursorSettings.current();
            if (!(LIVE.gesture.owner() > 0 ? s.keyboard : s.mouse) || !available()) hide();
            else LatteCursorKeys.releaseMissing(LIVE.gesture, System.nanoTime());
        }
        if (previewStart != 0 && !LatteHandbook.showingCursor()) closePreview();
    }

    static boolean drawn() {
        return drawn;
    }

    static int liveRow() {
        return LIVE.gesture.row();
    }

    static float livePhase() {
        return LIVE.gesture.phase;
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

    static void activity(boolean keyboard) {
        if (LIVE.side > 0 && previous == MC.currentScreen) LIVE.activity(keyboard, System.nanoTime());
    }

    static boolean press(int code, boolean down) {
        long now = System.nanoTime();
        if (!down) return LIVE.key(code, false, now);
        if (!available() || !LatteCursorKeys.accepts(code, false)) return false;
        LIVE.options = LatteCursorSettings.current();
        if (!LIVE.key(code, true, now)) return false;
        dragging = pulled = false;
        strokes++;
        return true;
    }

    private static double eventX() {
        return MC.currentScreen == null ? hudX : (Mouse.getEventX() + .5) * MC.currentScreen.width / MC.displayWidth;
    }

    private static double eventY() {
        return MC.currentScreen == null ? hudY
            : (MC.displayHeight - Mouse.getEventY() - .5) * MC.currentScreen.height / MC.displayHeight;
    }

    static void tap(int button) {
        if (!LatteCursorSettings.current().mouse || !available() || button < 0 || button > 4) return;
        LIVE.options = LatteCursorSettings.current();
        LIVE.hud = MC.currentScreen == null;
        LIVE.button(button, true, eventX(), eventY(), System.nanoTime());
        dragging = button == 0 && !LIVE.hud && !LatteCursorInput.carried(MC);
        pulled = false;
        if (dragging) {
            grabX = Mouse.getEventX();
            grabY = Mouse.getEventY();
        }
        strokes++;
    }

    static void release(int button) {
        LIVE.button(button, false, 0, 0, System.nanoTime());
        if (button == 0) dragging = pulled = false;
    }

    /** Suppress the second local gesture only. The underlying screen keeps the original event. */
    static boolean prop(int button, boolean down, int wheel) {
        if (LatteCursorInput.carried(MC)) {
            LIVE.carry(System.nanoTime());
            dragging = pulled = false;
            return true;
        }
        LatteChest box = LIVE.chest;
        if (previous != MC.currentScreen || !box.visible || !available()) return false;
        long now = System.nanoTime();
        double x = eventX(), y = eventY();
        if (box.held) {
            if (!LatteCursorInput.clear(x, y, 1)) box.park(now);
            else if (button == 0 && !down) box.up(now);
            else if (button == 1 && down) box.down(true, 0, 0, now);
            return true;
        }
        if (!box.hit(x, y) || !LatteCursorInput.clear(x, y, 1)) return false;
        if (wheel != 0) return box.wheel(wheel, x, y, now);
        if (button != 0 && button != 1 || !down) return false;
        LIVE.gesture.reset();
        LIVE.toy.clear();
        LIVE.scroll.reset();
        dragging = pulled = false;
        box.down(button == 1, x, y, now);
        return true;
    }

    static void wheel(int delta) {
        LatteCursorSettings s = LatteCursorSettings.current();
        if (delta == 0 || !s.mouse || s.reducedMotion || !available() || pulled || !s.scroll && s.toy == 0) return;
        dragging = false;
        // LWJGL 2 reports 120 units per detent. Keep partial steps from precision wheels.
        residual += Math.max(-1440, Math.min(1440, delta));
        int ticks = residual / 120;
        residual %= 120;
        if (ticks == 0) return;
        LIVE.options = s;
        LIVE.wheel(ticks, System.nanoTime());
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
        DEMO.reset();
        if (code != 0) DEMO.gesture.previewKey(code, now);
        else if (row == 0) DEMO.gesture.key(now, true);
        else DEMO.gesture.begin(row, now, true);
        int origin = row == LatteGesture.STALK ? LatteGesture.PAT : DEMO.gesture.row();
        DEMO.toy.start(LatteCursorSettings.current().toy, origin, 0, now);
        strokes++;
    }

    public static void tryScroll() {
        if (!LatteHandbook.showingCursor() || LatteCursorSettings.current().reducedMotion) return;
        if (!DEMO.scroll.active) DEMO.reset();
        DEMO.scroll.push(DEMO.scroll.drive > 0 ? -2 : 2, 0, System.nanoTime());
        strokes++;
    }

    public static void tryNuzzle() {
        if (!LatteHandbook.showingCursor() || LatteCursorSettings.current().reducedMotion) return;
        DEMO.reset();
        DEMO.attention.delight(System.nanoTime() * 1e-9);
        strokes++;
    }

    public static void tryChest() {
        if (!LatteHandbook.showingCursor()) return;
        DEMO.reset();
        DEMO.chest.preview(System.nanoTime());
        strokes++;
    }

    public static void renderPreview(float x, float y, float w, float h) {
        long now = System.nanoTime();
        int look = look();
        if (look + 1 != shape || previewStart == 0) {
            DEMO.reset();
            previewTime = previewStart = now;
        }
        double dt = Math.max(0, Math.min(.1, (now - previewTime) * 1e-9));
        previewTime = now;
        DEMO.options = LatteCursorSettings.current();
        DEMO.look = look;
        DEMO.now = now;
        DEMO.cue = DEMO.gesture.sample(now);
        DEMO.motion = 0;
        if (DEMO.chest.visible) {
            DEMO.chest.previewStep(x, y, w, h, now, DEMO.options.reducedMotion);
            DEMO.motion = DEMO.chest.opened ? LatteCursorSession.OPEN : 0;
            DEMO.chest.opened = false;
        }
        shape = look + 1;
        action = DEMO.row = DEMO.scroll.sample(now) ? LatteGesture.ROLL : DEMO.gesture.row();
        DEMO.phase = DEMO.scroll.active ? DEMO.scroll.phase()
            : action == 0 ? (now - previewStart) % 3_300_000_000L / 3_300_000_000D : DEMO.gesture.phase;
        DEMO.heading = DEMO.scroll.active ? (float) DEMO.scroll.yaw : Float.NaN;
        DEMO.side = Math.min(w, h) - 2;
        DEMO.centerX = x + w * .5 - (DEMO.chest.visible ? w * .15 * DEMO.chest.opacity : 0);
        DEMO.centerY = y + h * .5;
        DEMO.attention.pose(
            now * 1e-9,
            dt,
            look,
            action,
            DEMO.phase,
            DEMO.gesture.age(now),
            (now - previewStart) * 1e-9,
            DEMO.options.reducedMotion,
            DEMO.scroll);
        previewed = DEMO.draw();
        LatteSound.respond(DEMO);
    }

    private static int look() {
        var view = LatteClient.view();
        return LatteCursorSettings.current()
            .shape(view == null ? 0 : view.appearance.ordinal());
    }

    private static LatteCursorSession session() {
        if (painting != null) return painting;
        return LatteHandbook.showingCursor() ? DEMO : LIVE;
    }

    static LatteCursorSettings options() {
        return painting == null ? LatteCursorSettings.current() : painting.options;
    }

    static LatteCursorPath path() {
        return session().path;
    }

    static LatteScroll scroll() {
        return session().scroll;
    }

    static LatteAttention attention() {
        return session().attention;
    }

    static LatteChest chest() {
        return session().chest;
    }

    static LatteGesture gesture() {
        return session().gesture;
    }

    static LatteToy toy() {
        return session().toy;
    }

    static boolean held() {
        LatteCursorSession s = session();
        return s.gesture.winding() || s.gesture.holding() || s == LIVE && dragging && pulled;
    }

    static boolean present(LatteCursorSession s) {
        LatteCursorSession before = painting;
        painting = s;
        try {
            s.align();
            boolean ok = LatteCursorCanvas.draw(
                s.look,
                s.row,
                s.phase,
                false,
                s.yaw,
                s.pitch,
                s.centerX,
                s.centerY,
                s.side,
                s.now,
                s.heading,
                s.gesture);
            if (ok) {
                LatteCursorEffects.accents(s);
                if (s.chest.visible) LatteChestCanvas.draw(s.chest, s.options.glow, s.now);
            }
            return ok;
        } finally {
            painting = before;
        }
    }

    static void screen(GuiScreen screen, int mx, int my) {
        // Draw below the tooltip and carried stack if the host provides a foreground hook.
        // GuiScreen.Post is the fallback. Never sample a gesture or draw a second time this frame.
        if (drawn || screen == null || MC.currentScreen != screen) return;
        // Retain subpixel travel when several physical pixels map to one GUI pixel.
        double x = (Mouse.getX() + .5) * screen.width / MC.displayWidth;
        double y = (MC.displayHeight - Mouse.getY() - .5) * screen.height / MC.displayHeight;
        draw(screen.width, screen.height, Math.abs(x - mx) < 2 ? x : mx, Math.abs(y - my) < 2 ? y : my, true);
    }

    static void hud(int width, int height) {
        draw(width, height, 0, 0, false);
    }

    private static void draw(int width, int height, double mx, double my, boolean screen) {
        if (width <= 0 || height <= 0 || LatteTotem.active() || !LatteCursorInput.visible(MC)) {
            hide();
            return;
        }
        // Keep the pointer companion in search fields, even on screens which enable key repeat throughout.
        // The input observer still rejects typed characters. No keycaps, props or calls while editing.
        boolean editing = screen && LatteCursorInput.typing(MC);
        LatteCursorSettings s = LatteCursorSettings.current();
        long now = System.nanoTime();
        if (previous != MC.currentScreen || last == 0 || now - last > 600_000_000L) {
            if (last != 0) hide();
            hudX = width * .8;
            hudY = height * .68;
            previous = MC.currentScreen;
        }
        last = now;
        if (!screen) {
            // A grabbed pointer has no absolute screen location. Use the game's already-consumed camera motion.
            hudX = Math.max(width * .64, Math.min(width * .91, hudX + MC.mouseHelper.deltaX * .16));
            hudY = Math.max(height * .23, Math.min(height * .78, hudY - MC.mouseHelper.deltaY * .16));
            mx = hudX;
            my = hudY;
            dragging = pulled = false;
        }
        boolean carried = screen && LatteCursorInput.carried(MC);
        if (dragging && (!s.mouse || s.reducedMotion || !Mouse.isButtonDown(0) || carried || editing))
            dragging = pulled = false;
        if (dragging && !pulled && Math.hypot(Mouse.getX() - grabX, Mouse.getY() - grabY) > 5) pulled = true;
        if (LIVE.chest.held && !Mouse.isButtonDown(0)) LIVE.chest.up(now);
        if (carried) LIVE.carry(now);
        LIVE.editing(editing);
        LIVE.hud = !screen;
        LIVE.space = LatteCursorInput.ROOM;
        LIVE.step(width, height, mx, my, now, s, look(), dragging && pulled);
        drawn = LIVE.draw();
        if (drawn && !editing) LatteSound.respond(LIVE);
    }
}

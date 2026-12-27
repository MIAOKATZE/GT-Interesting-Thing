// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtit.latte.LatteChannel;
import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.miaoui.core.UiClock;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Observe the production controls and the resulting render. Never request input focus or modify LWJGL. */
@SideOnly(Side.CLIENT)
public final class LatteCursorProbe {

    private static final Map<String, Integer> SOUNDS = new HashMap<>();
    private static long strike;
    private static int lastToy;
    private static Boolean savedShaders;
    private static LatteCursorRoute route;
    private static ByteBuffer beforeFrame, afterFrame;

    private LatteCursorProbe() {}

    public static int strokes() {
        return LatteCursor.strokes();
    }

    static void begin() {
        SOUNDS.clear();
        LatteCursorMargins.reset();
        strike = 0;
        route = null;
        beforeFrame = afterFrame = null;
        lastToy = 0;
        restoreShaders();
    }

    static void restoreShaders() {
        if (savedShaders == null) return;
        UiClock.setShadersEnabled(savedShaders);
        savedShaders = null;
    }

    static void observe(String sound) {
        SOUNDS.merge(sound, 1, Integer::sum);
    }

    /** Returns null until a new live frame is ready. No OS input, foreground requests or focus overrides. */
    public static String cursorIsolation(boolean hud) {
        Minecraft mc = Minecraft.getMinecraft();
        var v = LatteClient.view();
        var options = LatteCursorSettings.current();
        if (v == null || hud != (mc.currentScreen == null)
            || !options.visible(!hud, !hud, v.mounted)
            || !hud && !ModularScreen.isActive("gtit", LatteHandbook.ID)
            || LatteHandbook.showingCursor()
            || LatteCursor.previewed()
            || LatteTotem.active()
            || hud && !v.mounted) throw new AssertionError("Wrong scene for cursor probe, hud=" + hud);
        boolean active = Display.isActive();
        boolean focused = active && (!hud || mc.inGameHasFocus);
        boolean visible = LatteCursorInput.visible(mc);
        boolean editing = LatteCursorInput.typing(mc);
        boolean drawn = LatteCursor.drawn();
        String state = "hud=" + hud
            + " active="
            + active
            + " focus="
            + mc.inGameHasFocus
            + " editing="
            + editing
            + " visible="
            + visible
            + " drawn="
            + drawn;
        if (editing || focused != visible || drawn != visible)
            throw new AssertionError("Unexpected production cursor " + state);
        if (!focused) {
            strike = 0;
            return "direct " + state + " " + direct(mc, hud, options, v.appearance.ordinal());
        }
        // Invoke the production handler only when the isolated window already accepts input.
        if (strike == 0) {
            int before = strokes();
            for (int code = Keyboard.KEY_1; code <= Keyboard.KEY_SPACE; code++) {
                if (LatteCursorKeys.accepts(code, false) && LatteCursor.press(code, true)) {
                    LatteCursor.press(code, false);
                    break;
                }
            }
            if (strokes() == before) LatteCursor.tap(1);
            if (strokes() != before + 1) throw new AssertionError("No accepted gesture on " + state);
            strike = System.nanoTime();
            return null;
        }
        int row = LatteCursor.liveRow();
        float phase = LatteCursor.livePhase();
        if (!LatteGesture.right(row) && !LatteGesture.keyboard(row))
            throw new AssertionError("Missing live stroke " + state + " row=" + row);
        if (phase < LatteGesture.CONTACT && System.nanoTime() - strike < 250_000_000L) return null;
        if (phase < LatteGesture.CONTACT || phase >= 1)
            throw new AssertionError("Missing live cursor contact " + state + " phase=" + phase);
        strike = 0;
        return "live " + state + " row=" + row + " phase=" + phase;
    }

    /** Background clocks never drive real input. Submit just one local actor through the ordinary renderer. */
    private static String direct(Minecraft mc, boolean hud, LatteCursorSettings s, int appearance) {
        var resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int w = resolution.getScaledWidth(), h = resolution.getScaledHeight();
        var actor = new LatteCursorSession();
        actor.hud = hud;
        int look = s.shape(appearance);
        long now = System.nanoTime(), down = now - 75_000_000L;
        actor.step(w, h, w * .8, h * .5, down, s, look, false);
        actor.key(Keyboard.KEY_F10, true, down);
        actor.step(w, h, w * .8, h * .5, now, s, look, false);
        if (actor.cue != actor.row || actor.phase != LatteGesture.CONTACT || actor.gesture.sample(now) != 0)
            throw new AssertionError("Expected one cursor contact");
        return capture(mc, actor, hud);
    }

    public static String[] motionFrames() {
        return LatteCursorRoute.FRAMES.clone();
    }

    /** Replay over the quiet kitten scene, before the real HUD cursor has been enabled. */
    public static String motion(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        var view = LatteClient.view();
        var options = LatteCursorSettings.current();
        if (mc.currentScreen != null || view == null
            || !view.mounted
            || options.visible(false, false, true)
            || LatteCursor.drawn()
            || LatteCursor.previewed()
            || LatteTotem.active()) throw new AssertionError("Motion needs an empty cursor layer: " + name);
        int before = strokes();
        String[] frames = LatteCursorRoute.FRAMES;
        if (frames[0].equals(name)) {
            var resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
            route = new LatteCursorRoute(
                resolution.getScaledWidth(),
                resolution.getScaledHeight(),
                System.nanoTime() - 60_000_000_000L);
        }
        try {
            LatteCursorSession actor = route.next(name);
            String pixels = capture(mc, actor, true);
            if (strokes() != before || LatteCursor.drawn() || options != LatteCursorSettings.current())
                throw new AssertionError("Replay changed the live controls");
            return route.blending() ? null : pixels + " " + route.detail();
        } finally {
            if (frames[frames.length - 1].equals(name)) {
                route = null;
                beforeFrame = afterFrame = null;
            }
        }
    }

    private static String capture(Minecraft mc, LatteCursorSession actor, boolean hud) {
        return capture(mc, actor, hud, null);
    }

    static String inventory(Minecraft mc, LatteCursorSession actor, LatteCursorMargins margin) {
        return capture(mc, actor, false, margin);
    }

    private static String capture(Minecraft mc, LatteCursorSession actor, boolean hud, LatteCursorMargins margin) {
        int w = actor.width, h = actor.height;
        var resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        if (w != resolution.getScaledWidth() || h != resolution.getScaledHeight())
            throw new AssertionError("Resized during cursor replay");
        int bytes = mc.displayWidth * mc.displayHeight * 4;
        if (beforeFrame == null || beforeFrame.capacity() != bytes) {
            beforeFrame = BufferUtils.createByteBuffer(bytes);
            afterFrame = BufferUtils.createByteBuffer(bytes);
        }
        var target = mc.getFramebuffer();
        int old = OpenGlHelper.isFramebufferEnabled() ? GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING) : 0;
        if (old != 0 && old != target.framebufferObject) throw new AssertionError("Foreign framebuffer " + old);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, w, h, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslatef(0, 0, -2000);
        try {
            target.bindFramebuffer(true);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            pixels(mc, beforeFrame);
            if (!actor.draw()) throw new AssertionError("Could not draw the cursor");
            pixels(mc, afterFrame);
            var frame = hud ? LatteCompanion.hud(w, h) : null;
            if (hud && frame == null) throw new AssertionError("No room for the mounted portrait");
            double sx = (double) mc.displayWidth / w, sy = (double) mc.displayHeight / h;
            Rectangle portrait = frame == null ? null
                : new Rectangle(
                    (int) Math.round(frame.x() * sx),
                    (int) Math.round((h - frame.y() - frame.height()) * sy),
                    (int) Math.round(frame.width() * sx),
                    (int) Math.round(frame.height() * sy));
            Rectangle cursor = square(sx, sy, actor.centerX, h - actor.centerY, actor.side);
            if (portrait != null && portrait.intersects(cursor) || cursor.x < -1
                || cursor.y < -1
                || cursor.getMaxX() > mc.displayWidth + 1
                || cursor.getMaxY() > mc.displayHeight + 1)
                throw new AssertionError("Unexpected cursor bounds " + cursor);
            LatteChest chest = actor.chest;
            if (chest.visible && !LatteChestCanvas.painted())
                throw new AssertionError("No box or prize was submitted for the cursor");
            Rectangle box = chest.visible ? square(sx, sy, chest.anchorX, h - chest.anchorY, chest.side)
                : new Rectangle();
            Rectangle prize = chest.visible && chest.kind > 0 ? square(sx, sy, chest.x, h - chest.y, chest.side)
                : new Rectangle();
            Rectangle point = actor.laser ? square(sx, sy, actor.pointerX, h - actor.pointerY, actor.side * 20 / 128)
                : new Rectangle();
            if (actor.laser) point.grow(2, 2);
            int changed = 0, outside = 0, mounted = 0, props = 0;
            // Same frame on both sides of a single cursor pass. Include the entire opposite side of the hotbar.
            for (int i = 0; i < bytes; i += 4) {
                if (beforeFrame.getInt(i) == afterFrame.getInt(i)) continue;
                int x = i / 4 % mc.displayWidth, y = i / 4 / mc.displayWidth;
                boolean prop = box.contains(x, y) || prize.contains(x, y) || point.contains(x, y);
                if (margin != null) margin.pixel((x + .5) / sx, h - (y + .5) / sy, prop && !cursor.contains(x, y));
                if (prop) props++;
                if (cursor.contains(x, y)) changed++;
                else if (!prop) outside++;
                if (portrait != null && portrait.contains(x, y)) mounted++;
            }
            String result = "row=" + actor.row
                + " phase="
                + (float) actor.phase
                + " cursorPixels="
                + changed
                + " outsidePixels="
                + outside
                + (hud ? " portraitChanged=" + mounted : "")
                + (chest.visible || actor.laser ? " propPixels=" + props : "");
            if (changed < Math.max(1, cursor.width * cursor.height / 100) || outside != 0
                || mounted != 0
                || (chest.visible || actor.laser) && props == 0)
                throw new AssertionError("Expected a single isolated cursor: " + result);
            return result;
        } finally {
            if (route == null) beforeFrame = afterFrame = null;
            if (old == 0) target.unbindFramebuffer();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
        }
    }

    private static Rectangle square(double sx, double sy, double x, double y, double side) {
        int left = (int) Math.floor((x - side / 2) * sx), bottom = (int) Math.floor((y - side / 2) * sy);
        return new Rectangle(
            left,
            bottom,
            (int) Math.ceil((x + side / 2) * sx) - left,
            (int) Math.ceil((y + side / 2) * sy) - bottom);
    }

    private static void pixels(Minecraft mc, ByteBuffer rgba) {
        GL11.glReadPixels(0, 0, mc.displayWidth, mc.displayHeight, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
    }

    /** Forge suppresses PlaySoundEvent17 completely at zero master gain. Never change this host preference. */
    public static String checkSounds() {
        Minecraft mc = Minecraft.getMinecraft();
        boolean audible = mc.gameSettings.getSoundLevel(SoundCategory.MASTER) > 0;
        LatteCursorSettings settings = LatteCursorSettings.current();
        for (int age = -1; age <= 44; age++) {
            String expected = switch (age) {
                case 0 -> "seal";
                case 2 -> "landing";
                case 12 -> "oath";
                default -> null;
            };
            if (!java.util.Objects.equals(expected, LatteSound.effect(age)))
                throw new AssertionError("Sound schedule at " + age + ", expected " + expected);
        }
        for (String name : new String[] { "seal", "landing", "oath", "key", "paw" }) {
            String event = "latte." + name;
            if (mc.getSoundHandler()
                .getSound(new ResourceLocation("gtit", event)) == null)
                throw new AssertionError("Missing sound " + name);
            int count = SOUNDS.getOrDefault(event, 0);
            boolean touch = "key".equals(name) || "paw".equals(name);
            boolean expected = audible && (touch ? settings.cursorSounds : settings.rescueSounds);
            if (!expected && count != 0 || expected && (touch ? count < 1 : count != 1))
                throw new AssertionError("Unexpected " + event + " count " + count + " audible=" + audible);
        }
        for (String name : new String[] { "spring", "settle", "stars", "latch", "catch" }) {
            if (mc.getSoundHandler()
                .getSound(new ResourceLocation("gtit", "latte." + name)) == null)
                throw new AssertionError("Missing interaction sound " + name);
        }
        return "Ten registered sounds, cues 0/2/12, master audible=" + audible + ", Forge events=" + SOUNDS;
    }

    public static boolean shaderExpected() {
        LatteCursorSettings settings = LatteCursorSettings.current();
        boolean gl20 = GLContext.getCapabilities().OpenGL20;
        int samples = GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS);
        System.out.println(
            "[GTIT-LATTE-GL] shaderSetting=" + UiClock.shadersEnabled()
                + " GL20="
                + gl20
                + " multisample="
                + samples
                + " glow="
                + settings.glow
                + " reduced="
                + settings.reducedMotion);
        return gl20 && UiClock.shadersEnabled() && samples == 0 && settings.glow && !settings.reducedMotion;
    }

    public static boolean reduced() {
        return LatteCursorSettings.current().reducedMotion;
    }

    public static void tapped(String id, int before) {
        if (!LatteCursorSettings.saved()) throw new AssertionError("Failed to save after " + id);
        boolean toy = id.startsWith("cursor-toy-");
        if ("cursor-try".equals(id) || id.startsWith("cursor-try-") || "cursor-preview".equals(id) || toy) {
            int after = LatteCursor.strokes();
            if (after != before + 1) throw new AssertionError(id + " strokes " + before + " -> " + after);
        }
        if (toy) {
            int choice = Integer.parseInt(id.substring("cursor-toy-".length()));
            if (LatteCursorSettings.current().toy != choice) throw new AssertionError("Missed " + id);
            if (savedShaders != null) throw new AssertionError("Missing fallback capture");
            if (choice > 0 && lastToy == choice) {
                savedShaders = UiClock.shadersEnabled();
                UiClock.setShadersEnabled(false);
            }
            lastToy = choice;
        }
        if ("cursor-ribbon".equals(id) && LatteCursorSettings.current().shape != 4)
            throw new AssertionError("Ribbon toggle on the wrong model");
        if ("cursor-clear-keys".equals(id) || "cursor-all-keys".equals(id)) {
            boolean selected = "cursor-all-keys".equals(id);
            for (int code = 1; code < Keyboard.KEYBOARD_SIZE; code++) {
                if (LatteCursorSettings.supported(code) && LatteCursorKeys.accepts(code, false) != selected)
                    throw new AssertionError("Key " + code + " missed " + id);
            }
        }
        if ("cursor-reset-keys".equals(id) && LatteCursorKeys.accepts(Keyboard.KEY_W, false))
            throw new AssertionError("W remained opted in after reset");
    }

    /** The short previews run on the real render clock. Check the pose as well as the input deadline. */
    public static boolean actionReady(String frame) {
        if (!LatteCursor.previewed() || !LatteHandbook.showingCursor()) return false;
        return switch (frame) {
            case "try-scroll" -> LatteCursor.action() == LatteGesture.ROLL && LatteCursor.scroll().show > .8;
            case "try-nuzzle" -> LatteCursor.attention().cheer > 0 && LatteCursor.attention().nuzzle > .4;
            case "try-chest" -> LatteCursor.chest().visible && LatteCursor.chest().kind > 0
                && LatteCursor.chest().emerging
                && LatteCursor.chest().reveal > .6
                && LatteChestCanvas.painted();
            default -> throw new AssertionError("Unknown cursor action " + frame);
        };
    }

    private static void checkToy(int expected, LatteCursorSettings settings) {
        boolean shaders = GLContext.getCapabilities().OpenGL20 && UiClock.shadersEnabled()
            && OpenGlHelper.isFramebufferEnabled();
        int visible = LatteCursorCanvas.toyVisible();
        int shaded = LatteCursorCanvas.toyDrawn();
        boolean outline = LatteCursorCanvas.shaderUsed();
        String result = "selected=" + settings.toy
            + " visible="
            + visible
            + " shaderToy="
            + shaded
            + " outline="
            + outline
            + " shaders="
            + shaders;
        if (settings.toy != expected || visible != expected || shaded != (shaders ? expected : 0) || outline != shaders)
            throw new AssertionError("Expected toy " + expected + ", " + result);
        System.out.println("[GTIT-LATTE-TOY] " + result);
    }

    /** Returns the matching page anchor for MUI's normal hit test. */
    public static String check(String frame, int page) {
        if (!LatteHandbook.showingCursor() || LatteHandbook.showingCompanion() || !LatteCursor.previewed())
            throw new AssertionError("Missing isolated preview on " + frame);
        boolean strike = frame.endsWith("-hit");
        String model = strike ? frame.substring(0, frame.length() - "-hit".length()) : frame;
        int shape = switch (model) {
            case "kitten" -> 1;
            case "regular" -> 2;
            case "looks", "soldier" -> 3;
            case "block", "block-plain" -> 4;
            default -> 0;
        };
        int key = model.startsWith("key-") ? Integer.parseInt(model.substring(4)) : 0;
        boolean keys = key != 0 || "keys".equals(frame) || "bound".equals(frame);
        boolean trial = frame.startsWith("try-");
        boolean actions = trial || "actions".equals(frame);
        int expectedPage = actions ? 3 : keys ? 2 : shape == 0 ? 0 : 1;
        LatteCursorSettings settings = LatteCursorSettings.current();
        if (frame.startsWith("toy-")) {
            try {
                boolean replay = "toy-5-repeat".equals(frame);
                if (replay != (savedShaders != null) || replay && UiClock.shadersEnabled())
                    throw new AssertionError("Wrong shader state on " + frame);
                checkToy(replay ? 5 : Integer.parseInt(frame.substring("toy-".length())), settings);
            } finally {
                restoreShaders();
            }
        }
        int drawn = shape == 0 ? LatteChannel.current().appearance.ordinal() + 1 : shape;
        int action = LatteCursor.action();
        String sample = frame + " page="
            + page
            + " shape="
            + settings.shape
            + "/"
            + LatteCursor.shape()
            + " ribbon="
            + settings.ribbon
            + " action="
            + action
            + " strokes="
            + LatteCursor.strokes()
            + " enabled="
            + settings.enabled;
        if (page != expectedPage || settings.shape != shape
            || LatteCursor.shape() != drawn
            || settings.ribbon != "block".equals(model)
            || settings.enabled == "off".equals(frame)
            || LatteCursorKeys.accepts(Keyboard.KEY_W, false) != "bound".equals(frame)
            || LatteCursorKeys.accepts(Keyboard.KEY_W, true)) throw new AssertionError(sample);
        if (trial) {
            if (!actionReady(frame)) throw new AssertionError("No preview motion on " + sample);
            sample += " cheer=" + LatteCursor.attention().cheer + " prize=" + LatteCursor.chest().kind;
        } else if (key != 0) {
            int row = LatteCursorKeys.gesture(key);
            if (LatteCursor.gesture()
                .legend() != key || !LatteCursorKeys.accepts(key, false)
                || LatteCursorKeys.accepts(key, true)
                || (row == 0 ? action != LatteGesture.KEY && action != LatteGesture.OTHER : action != row)
                || settings.legends != (key != Keyboard.KEY_F)) throw new AssertionError("Key mismatch on " + sample);
        } else if ((strike || "keytap".equals(frame)) && action != 11 && action != 12)
            throw new AssertionError("Missing paw stroke on " + sample);
        if (shape != 0 && !strike && action >= 9 && action <= 13)
            throw new AssertionError("Expected resting paws on " + sample);
        if ("mouse".equals(frame) && action != 9 && action != 10)
            throw new AssertionError("Missing click on " + sample);
        if (!settings.enabled || "bound".equals(frame)) {
            int before = LatteCursor.strokes();
            boolean accepted = LatteCursor.press(Keyboard.KEY_W, true);
            LatteCursor.press(Keyboard.KEY_W, false);
            LatteCursor.tap(0);
            if (accepted || LatteCursor.strokes() != before)
                throw new AssertionError("A normal input leaked into the settings preview on " + sample);
        }
        System.out.println("[GTIT-LATTE-CURSOR] " + sample);
        return switch (page) {
            case 1 -> "book-cursor-looks";
            case 2 -> "book-cursor-keys";
            case 3 -> "book-cursor-actions";
            default -> "book-cursor-display";
        };
    }
}

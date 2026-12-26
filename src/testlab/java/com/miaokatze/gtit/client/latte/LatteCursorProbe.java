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

    private LatteCursorProbe() {}

    public static int strokes() {
        return LatteCursor.strokes();
    }

    static void begin() {
        SOUNDS.clear();
        strike = 0;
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

    /** Background clocks never drive real input. Draw a separate sample to the test framebuffer only. */
    private static String direct(Minecraft mc, boolean hud, LatteCursorSettings s, int appearance) {
        var resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int w = resolution.getScaledWidth(), h = resolution.getScaledHeight();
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
            long now = System.nanoTime();
            var gesture = new LatteGesture();
            gesture.down(Keyboard.KEY_F10, 0, now - 75_000_000L);
            int row = gesture.sample(now);
            if (row != gesture.row() || gesture.phase != LatteGesture.CONTACT || gesture.sample(now) != 0)
                throw new AssertionError("Expected one cursor contact");
            var path = new LatteCursorPath();
            double side = Math.min(Math.min(w, h), Math.min(64, Math.max(30, h * .115)) * s.size * .01);
            path.move(0, w * .8, h * .50, side, w, h, false, s.reducedMotion, s.intensity);
            var frame = hud ? LatteCompanion.hud(w, h) : null;
            if (hud && frame == null) throw new AssertionError("No room for the mounted portrait");
            double sx = (double) mc.displayWidth / w, sy = (double) mc.displayHeight / h;
            Rectangle portrait = frame == null ? null
                : new Rectangle(
                    (int) Math.round(frame.x() * sx),
                    (int) Math.round((h - frame.y() - frame.height()) * sy),
                    (int) Math.round(frame.width() * sx),
                    (int) Math.round(frame.height() * sy));
            int left = (int) Math.floor((path.x - side / 2) * sx);
            int bottom = (int) Math.floor((h - path.y - side / 2) * sy);
            Rectangle cursor = new Rectangle(
                left,
                bottom,
                (int) Math.ceil((path.x + side / 2) * sx) - left,
                (int) Math.ceil((h - path.y + side / 2) * sy) - bottom);
            if (portrait != null && portrait.intersects(cursor))
                throw new AssertionError("Cursor sample overlaps the mounted portrait");
            ByteBuffer before = pixels(mc);
            if (!LatteCursorCanvas.draw(
                s.shape(appearance),
                row,
                gesture.phase,
                false,
                0,
                0,
                path.x,
                path.y,
                side,
                now,
                Float.NaN,
                gesture)) throw new AssertionError("Could not draw the cursor");
            ByteBuffer after = pixels(mc);
            int changed = 0, outside = 0, mounted = 0;
            // Same frame on both sides of a single cursor pass. Include the entire opposite side of the hotbar.
            for (int i = 0; i < before.capacity(); i += 4) {
                if (before.getInt(i) == after.getInt(i)) continue;
                int x = i / 4 % mc.displayWidth, y = i / 4 / mc.displayWidth;
                if (cursor.contains(x, y)) changed++;
                else outside++;
                if (portrait != null && portrait.contains(x, y)) mounted++;
            }
            String result = "row=" + row
                + " phase="
                + gesture.phase
                + " cursorPixels="
                + changed
                + " outsidePixels="
                + outside
                + (hud ? " portraitChanged=" + mounted : "");
            if (changed < Math.max(1, cursor.width * cursor.height / 100) || outside != 0 || mounted != 0)
                throw new AssertionError("Expected a single isolated cursor: " + result);
            return result;
        } finally {
            if (old == 0) target.unbindFramebuffer();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
        }
    }

    private static ByteBuffer pixels(Minecraft mc) {
        ByteBuffer rgba = BufferUtils.createByteBuffer(mc.displayWidth * mc.displayHeight * 4);
        GL11.glReadPixels(0, 0, mc.displayWidth, mc.displayHeight, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
        return rgba;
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
        return "Five registered sounds, cues 0/2/12, master audible=" + audible + ", Forge events=" + SOUNDS;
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
        if ("cursor-try".equals(id) || "cursor-preview".equals(id) || toy) {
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
        if (id.startsWith("cursor-accessory-")) {
            String[] parts = id.split("-");
            int group = Integer.parseInt(parts[2]);
            int choice = Integer.parseInt(parts[3]);
            if (LatteCursorSettings.current()
                .accessory(group) != choice) throw new AssertionError("Missed " + id);
        }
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
            case "block" -> 4;
            default -> 0;
        };
        int key = model.startsWith("key-") ? Integer.parseInt(model.substring(4)) : 0;
        boolean keys = key != 0 || "keys".equals(frame) || "bound".equals(frame);
        int expectedPage = keys ? 2 : shape == 0 ? 0 : 1;
        int expectedAccessories = switch (shape) {
            case 3 -> 1; // bow
            case 4 -> 1 | 2 << 2 | 2 << 4 | 1 << 6; // bow, daisy, bow tie, wings
            default -> 0;
        };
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
            + " accessories="
            + settings.accessories
            + " action="
            + action
            + " strokes="
            + LatteCursor.strokes()
            + " enabled="
            + settings.enabled;
        if (page != expectedPage || settings.shape != shape
            || LatteCursor.shape() != drawn
            || settings.accessories != expectedAccessories
            || settings.enabled == "off".equals(frame)
            || LatteCursorKeys.accepts(Keyboard.KEY_W, false) != "bound".equals(frame)
            || LatteCursorKeys.accepts(Keyboard.KEY_W, true)) throw new AssertionError(sample);
        if (key != 0) {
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
        return keys ? "book-cursor-keys" : shape == 0 ? "book-cursor-display" : "book-cursor-looks";
    }
}

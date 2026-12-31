// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Properties;

import org.lwjgl.input.Keyboard;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.io.AtomicFilePublisher;

import cpw.mods.fml.common.Loader;

/** Local preferences. Only a click in the handbook can change or publish a snapshot. */
public final class LatteCursorSettings {

    public static final int LOOKS = 4;
    public final boolean enabled, mui, gui, hud, mountedOnly, keyboard, mouse, reducedMotion;
    public final boolean glow, rescueSounds, cursorSounds, legends;
    public final boolean leap, dizzy, laser, nuzzle, scroll, chest, ribbon, motionSounds;
    public final int shape, size, intensity, toy, volume, position, distance;
    final LatteCursorArea.Offset offset;
    // The portrait and Cursor Cat share the local file, never each other's visibility or scale.
    public final boolean portraitHud, portraitGui, portraitMotion, invitations;
    public final int portraitSize, portraitPosition, portraitHideSeconds;

    private final Properties options = new Properties();
    private final BitSet ignore = new BitSet(Keyboard.KEYBOARD_SIZE);

    LatteCursorSettings(Properties source) {
        enabled = flag(source, "enabled", true);
        mui = flag(source, "mui", true);
        gui = flag(source, "gui", true);
        hud = flag(source, "hud", false);
        mountedOnly = flag(source, "mountedOnly", false);
        keyboard = flag(source, "keyboard", true);
        legends = flag(source, "legends", true);
        mouse = flag(source, "mouse", true);
        reducedMotion = flag(source, "reducedMotion", false);
        glow = flag(source, "glow", true);
        rescueSounds = flag(source, "rescueSounds", true);
        cursorSounds = flag(source, "cursorSounds", true);
        shape = number(source, "shape", 0, LOOKS, 1, 0);
        size = scale(source, "size");
        toy = number(source, "toy", 0, 5, 1, 0);
        intensity = number(source, "intensity", 1, 3, 1, 2);
        offset = readOffset(source);
        // Keep the old edge-aware presets until the player places the square.
        position = offset == null ? number(source, "position", 0, 2, 1, 0) : 0;
        distance = offset == null ? number(source, "distance", 0, 2, 1, 1) : 1;
        ribbon = flag(source, "ribbon", false);
        leap = flag(source, "leap", true);
        dizzy = flag(source, "dizzy", true);
        laser = flag(source, "laser", true);
        nuzzle = flag(source, "nuzzle", true);
        scroll = flag(source, "scroll", true);
        chest = flag(source, "chest", true);
        motionSounds = flag(source, "motionSounds", true);
        volume = number(source, "volume", 0, 100, 5, 55);
        portraitHud = flag(source, "portraitHud", true);
        portraitGui = flag(source, "portraitGui", true);
        portraitMotion = flag(source, "portraitMotion", true);
        invitations = flag(source, "invitations", true);
        portraitSize = scale(source, "portraitSize");
        portraitPosition = number(source, "portraitPosition", -1, 1000, 1, -1);
        portraitHideSeconds = switch (source.getProperty("portraitHideSeconds", "")) {
            case "15" -> 15;
            case "60" -> 60;
            default -> 30;
        };
        options.setProperty("portraitHideSeconds", Integer.toString(portraitHideSeconds));

        for (int code = 1; code < Keyboard.KEYBOARD_SIZE; code++) {
            if (!supported(code)) continue;
            String name = "key." + code;
            if ("false".equalsIgnoreCase(source.getProperty(name))) {
                ignore.set(code);
                options.setProperty(name, "false");
            }
        }
    }

    public static LatteCursorSettings current() {
        return Local.current;
    }

    public static boolean saved() {
        return !Local.failed;
    }

    public boolean visible(boolean isMui, boolean hasScreen, boolean mounted) {
        return enabled && (!mountedOnly || mounted) && (isMui ? mui : hasScreen ? gui : hud);
    }

    public int shape(int appearance) {
        return shape == 0 ? Math.max(0, Math.min(2, appearance)) : shape - 1;
    }

    static boolean supported(int key) {
        return !LatteKeyLayout.label(key)
            .isEmpty();
    }

    public boolean accepts(int keyCode, boolean typing) {
        return enabled && keyboard && !typing && responds(keyCode);
    }

    /** The keycap shows the chosen response even when the master switch is off. */
    public boolean responds(int keyCode) {
        return supported(keyCode) && !ignore.get(keyCode);
    }

    public LatteCursorSettings toggleKey(int keyCode) {
        if (!supported(keyCode)) return this;
        Properties next = copy();
        String name = "key." + keyCode;
        if (ignore.get(keyCode)) next.remove(name);
        else next.setProperty(name, "false");
        return new LatteCursorSettings(next);
    }

    public LatteCursorSettings allKeys(boolean enabled) {
        if (enabled) return resetKeys();
        Properties next = copy();
        for (int code = 1; code < Keyboard.KEYBOARD_SIZE; code++) {
            if (supported(code)) next.setProperty("key." + code, "false");
        }
        return new LatteCursorSettings(next);
    }

    public LatteCursorSettings resetKeys() {
        Properties next = copy();
        next.keySet()
            .removeIf(
                k -> k.toString()
                    .startsWith("key."));
        return new LatteCursorSettings(next);
    }

    public boolean on(String key) {
        return Boolean.parseBoolean(options.getProperty(key));
    }

    public LatteCursorSettings with(String name, Object value) {
        if (!options.containsKey(name) || name.startsWith("key.")) throw new IllegalArgumentException(name);
        Properties next = copy();
        next.setProperty(name, String.valueOf(value));
        return new LatteCursorSettings(next);
    }

    public LatteCursorSettings withCursorArea(LatteCursorArea area) {
        Properties next = copy();
        next.setProperty("size", Integer.toString(area.size()));
        next.setProperty(
            "offsetX",
            Integer.toString(
                area.offset()
                    .x()));
        next.setProperty(
            "offsetY",
            Integer.toString(
                area.offset()
                    .y()));
        return new LatteCursorSettings(next);
    }

    public LatteCursorSettings resetCursorArea() {
        Properties next = copy();
        next.remove("offsetX");
        next.remove("offsetY");
        next.remove("position");
        next.remove("distance");
        next.remove("size");
        return new LatteCursorSettings(next);
    }

    private LatteCursorArea.Offset readOffset(Properties source) {
        if (!source.containsKey("offsetX") || !source.containsKey("offsetY")) return null;
        try {
            int x = Integer.parseInt(source.getProperty("offsetX"));
            int y = Integer.parseInt(source.getProperty("offsetY"));
            if (Math.abs((long) x) > 100000 || Math.abs((long) y) > 100000) return null;
            options.setProperty("offsetX", Integer.toString(x));
            options.setProperty("offsetY", Integer.toString(y));
            return new LatteCursorArea.Offset(x, y);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private int scale(Properties source, String key) {
        return number(source, key, LatteArea.MIN_SIZE, LatteArea.MAX_SIZE, 1, 100);
    }

    private boolean flag(Properties source, String key, boolean fallback) {
        String input = source.getProperty(key);
        boolean value = "true".equalsIgnoreCase(input) || fallback && !"false".equalsIgnoreCase(input);
        options.setProperty(key, Boolean.toString(value));
        return value;
    }

    private int number(Properties source, String key, int min, int max, int step, int fallback) {
        int value = fallback;
        try {
            int candidate = Integer.parseInt(source.getProperty(key, Integer.toString(fallback)));
            if (candidate >= min && candidate <= max && (candidate - min) % step == 0) value = candidate;
        } catch (NumberFormatException ignored) {
            // An unrecognised option must not discard independent settings.
        }
        options.setProperty(key, Integer.toString(value));
        return value;
    }

    private Properties copy() {
        return (Properties) options.clone();
    }

    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        options.store(bytes, "GTIT - local portrait and cursor cat preferences");
        return bytes.toByteArray();
    }

    public void apply() {
        Local.current = this;
        try {
            Files.createDirectories(Local.file.getParent());
            AtomicFilePublisher.publish(Local.file, encode());
            Local.failed = false;
        } catch (IOException | SecurityException failure) {
            if (!Local.failed) GTInterestingThing.LOG.warn("Could not save local cursor cat preferences", failure);
            Local.failed = true;
        }
    }

    /** No filesystem or FML access until the client actually asks for its preferences. */
    private static final class Local {

        private static final Path file = Loader.instance()
            .getConfigDir()
            .toPath()
            .resolve("gtit/latte-cursor.properties");
        private static boolean failed;
        private static LatteCursorSettings current = read();

        private static LatteCursorSettings read() {
            Properties options = new Properties();
            try {
                if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 16384)
                        throw new IOException("Invalid cursor cat properties file");
                    try (InputStream input = Files.newInputStream(file)) {
                        options.load(input);
                    }
                }
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                options.clear();
                failed = true;
                GTInterestingThing.LOG.warn("Could not read local cursor cat preferences", failure);
            }
            return new LatteCursorSettings(options);
        }
    }
}

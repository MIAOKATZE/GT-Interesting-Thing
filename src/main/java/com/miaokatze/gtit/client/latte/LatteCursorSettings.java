// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Properties;

import org.lwjgl.input.Keyboard;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.io.AtomicFilePublisher;

import cpw.mods.fml.common.Loader;

/** Local preferences. Only a click in the handbook can change or publish a snapshot. */
public final class LatteCursorSettings {

    public final boolean enabled, mui, gui, hud, mountedOnly, mirror, keyboard, mouse, reducedMotion;
    public final boolean glow, rescueSounds, cursorSounds;
    public final int shape, size, intensity, toy, accessories;

    private final Properties options = new Properties();
    private final long allow, ignore;

    LatteCursorSettings(Properties source) {
        enabled = flag(source, "enabled", true);
        mui = flag(source, "mui", true);
        gui = flag(source, "gui", false);
        hud = flag(source, "hud", false);
        mountedOnly = flag(source, "mountedOnly", false);
        mirror = flag(source, "mirror", true);
        keyboard = flag(source, "keyboard", true);
        mouse = flag(source, "mouse", true);
        reducedMotion = flag(source, "reducedMotion", false);
        glow = flag(source, "glow", true);
        rescueSounds = flag(source, "rescueSounds", true);
        cursorSounds = flag(source, "cursorSounds", true);
        shape = number(source, "shape", 0, 5, 1, 0);
        size = number(source, "size", 75, 150, 25, 100);
        toy = number(source, "toy", 0, 5, 1, 0);
        intensity = number(source, "intensity", 1, 3, 1, 2);
        accessories = number(source, "accessories", 0, 255, 1, 0);

        long yes = 0, no = 0;
        for (int code = Keyboard.KEY_1; code <= Keyboard.KEY_SPACE; code++) {
            if (!supported(code)) continue;
            String name = "key." + code;
            String choice = source.getProperty(name);
            if ("true".equalsIgnoreCase(choice)) yes |= 1L << code;
            else if ("false".equalsIgnoreCase(choice)) no |= 1L << code;
            else continue;
            options.setProperty(name, choice);
        }
        allow = yes;
        ignore = no;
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

    public int accessory(int group) {
        if (group < 0 || group > 3) throw new IllegalArgumentException("Accessory group " + group);
        return accessories >> (2 * group) & 3;
    }

    public LatteCursorSettings withAccessory(int group, int choice) {
        if (choice < 0 || choice > 3) throw new IllegalArgumentException("Accessory choice " + choice);
        if (accessory(group) == choice) return this;
        int shift = 2 * group;
        return with("accessories", (accessories & ~(3 << shift)) | choice << shift);
    }

    // All four rows and the bottom keys fit the same LWJGL 2 key-position mask.
    static boolean supported(int key) {
        return key >= Keyboard.KEY_1 && key <= Keyboard.KEY_0 || key >= Keyboard.KEY_Q && key <= Keyboard.KEY_P
            || key >= Keyboard.KEY_A && key <= Keyboard.KEY_SEMICOLON
            || key >= Keyboard.KEY_Z && key <= Keyboard.KEY_SLASH
            || key == Keyboard.KEY_RETURN
            || key == Keyboard.KEY_LSHIFT
            || key == Keyboard.KEY_RSHIFT
            || key == Keyboard.KEY_SPACE;
    }

    public boolean accepts(int keyCode, boolean typing, boolean actionBound) {
        return enabled && keyboard && !typing && responds(keyCode, actionBound);
    }

    /** The keycap shows the chosen response even when the master switch is off. */
    public boolean responds(int keyCode, boolean actionBound) {
        if (!supported(keyCode)) return false;
        long bit = 1L << keyCode;
        if ((allow & bit) != 0) return true;
        return (ignore & bit) == 0 && automatic(keyCode, actionBound);
    }

    private static boolean automatic(int keyCode, boolean actionBound) {
        if (actionBound) return false;
        return switch (keyCode) {
            case Keyboard.KEY_W, Keyboard.KEY_A, Keyboard.KEY_S, Keyboard.KEY_D, Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT, Keyboard.KEY_SPACE -> false;
            default -> true;
        };
    }

    public LatteCursorSettings toggleKey(int keyCode, boolean actionBound) {
        if (!supported(keyCode)) return this;
        Properties next = copy();
        String name = "key." + keyCode;
        boolean desired = !responds(keyCode, actionBound);
        if (desired == automatic(keyCode, actionBound)) next.remove(name);
        else next.setProperty(name, Boolean.toString(desired));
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
        options.store(bytes, "GTIT - local cursor cat preferences");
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

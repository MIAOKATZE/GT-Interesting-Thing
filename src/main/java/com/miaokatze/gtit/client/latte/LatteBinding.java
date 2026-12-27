// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.function.IntPredicate;

import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.blamejared.controlling.keybinding.ComboKeyBinding;
import com.blamejared.controlling.keybinding.KeyModifier;

import cpw.mods.fml.common.Loader;

/** GUI events bypass vanilla's key dispatcher. Read the Controls binding, including mouse and modifier keys. */
final class LatteBinding {

    static final int CTRL = 1, SHIFT = 2, ALT = 4;

    private LatteBinding() {}

    private static boolean down(int key) {
        if (key > 0) return key < Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(key);
        int button = key + 100;
        return button >= 0 && button < Mouse.getButtonCount() && Mouse.isButtonDown(button);
    }

    static boolean held(KeyBinding binding) {
        return held(binding, LatteBinding::down);
    }

    static boolean held(KeyBinding binding, IntPredicate down) {
        int key = binding.getKeyCode();
        return key != 0 && down.test(key) && matches(binding, key, down);
    }

    static boolean matches(KeyBinding binding, int code) {
        return matches(binding, code, LatteBinding::down);
    }

    static boolean matches(KeyBinding binding, int code, IntPredicate down) {
        if (code == 0 || code != binding.getKeyCode()) return false;
        int modifier = Loader.isModLoaded("controlling") ? Chords.modifier(binding) : 0;
        return chord(code, modifier, down);
    }

    static String label(KeyBinding binding) {
        if (binding.getKeyCode() == 0) return LatteClient.tr("book.unbound");
        if (Loader.isModLoaded("controlling")) return Chords.label(binding);
        return GameSettings.getKeyDisplayString(binding.getKeyCode());
    }

    /** When Shift itself is the sneak key, it must not count as an additional modifier. */
    static boolean chord(int code, int wanted, IntPredicate down) {
        if (code == 0) return false;
        int active = 0;
        if (extra(code, Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, down)) active |= CTRL;
        if (extra(code, Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT, down)) active |= SHIFT;
        if (extra(code, Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, down)) active |= ALT;
        return active == wanted;
    }

    private static boolean extra(int code, int left, int right, IntPredicate down) {
        return code != left && code != right && (down.test(left) || down.test(right));
    }

    /** Keep the optional mixin interface out of the ordinary binding's class descriptors. */
    private static final class Chords {

        static int modifier(KeyBinding binding) {
            if (!(binding instanceof ComboKeyBinding chord)) return 0;
            KeyModifier mod = chord.controlling$getKeyModifier();
            if (mod == KeyModifier.CONTROL) return CTRL;
            if (mod == KeyModifier.SHIFT) return SHIFT;
            if (mod == KeyModifier.ALT) return ALT;
            return 0;
        }

        static String label(KeyBinding binding) {
            return binding instanceof ComboKeyBinding chord ? chord.controlling$getDisplayName()
                : GameSettings.getKeyDisplayString(binding.getKeyCode());
        }
    }
}

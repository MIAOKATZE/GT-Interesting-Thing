// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.BitSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Match physical key positions to gestures without consuming a game binding. */
@SideOnly(Side.CLIENT)
public final class LatteCursorKeys {

    private LatteCursorKeys() {}

    public static String label(int code) {
        return LatteKeyLayout.label(code);
    }

    static int gesture(int code) {
        return switch (code) {
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> LatteGesture.ENTER;
            case Keyboard.KEY_SPACE -> LatteGesture.SPACE;
            case Keyboard.KEY_LSHIFT -> LatteGesture.SHIFT_LEFT;
            case Keyboard.KEY_RSHIFT, Keyboard.KEY_BACK -> LatteGesture.SHIFT_RIGHT;
            default -> 0;
        };
    }

    /** A closed or replaced screen can miss the release. Never start a gesture by polling. */
    static void releaseMissing(LatteGesture gesture, long now) {
        int token = gesture.owner();
        if (token == 0) return;
        if (token > 0 ? !Keyboard.isKeyDown(token) : !Mouse.isButtonDown(-1 - token)) gesture.release(token, now);
    }

    public static boolean accepts(int keyCode, boolean typing) {
        if (typing) return false;
        LatteCursorSettings settings = LatteCursorSettings.current();
        if (!settings.accepts(keyCode, false, false)) return false;
        if (settings.accepts(keyCode, false, true)) return true;
        for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings) {
            if (binding != null && binding.getKeyCode() == keyCode) return false;
        }
        return true;
    }

    /** Recompute the legend on opening the key editor, not for every key on every frame. */
    public static BitSet bindings() {
        BitSet mask = new BitSet(Keyboard.KEYBOARD_SIZE);
        for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings) {
            if (binding == null) continue;
            int code = binding.getKeyCode();
            if (LatteCursorSettings.supported(code)) mask.set(code);
        }
        return mask;
    }
}

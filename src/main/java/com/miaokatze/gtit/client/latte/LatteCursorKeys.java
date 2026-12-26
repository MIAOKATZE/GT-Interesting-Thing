// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Match physical key positions to gestures without consuming a game binding. */
@SideOnly(Side.CLIENT)
public final class LatteCursorKeys {

    private static final int[] SPECIAL = { Keyboard.KEY_RETURN, Keyboard.KEY_SPACE, Keyboard.KEY_LSHIFT,
        Keyboard.KEY_RSHIFT };

    private LatteCursorKeys() {}

    static int gesture(int code) {
        for (int i = 0; i < SPECIAL.length; i++) {
            if (code == SPECIAL[i]) return LatteGesture.ENTER + i;
        }
        return 0;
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
    public static long bindings() {
        long mask = 0;
        for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings) {
            if (binding == null) continue;
            int code = binding.getKeyCode();
            if (LatteCursorSettings.supported(code)) mask |= 1L << code;
        }
        return mask;
    }
}

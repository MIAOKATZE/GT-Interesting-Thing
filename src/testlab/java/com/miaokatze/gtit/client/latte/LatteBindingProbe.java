// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import com.blamejared.controlling.keybinding.ComboKeyBinding;
import com.blamejared.controlling.keybinding.KeyModifier;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Synchronous in-memory Controls changes only. Never dispatch to another binding or write options. */
@SideOnly(Side.CLIENT)
final class LatteBindingProbe {

    private LatteBindingProbe() {}

    static void verify() {
        var settings = Minecraft.getMinecraft().gameSettings;
        for (KeyBinding key : settings.keyBindings) {
            if (key == null || !"gtit.latte.key".equals(key.getKeyDescription())) continue;
            int original = key.getKeyCode();
            String label = LatteClient.binding();
            boolean chords = Loader.isModLoaded("controlling") && Modified.available(key);
            try {
                key.setKeyCode(0);
                if (LatteClient.matchesShortcut(0) || !LatteClient.tr("book.unbound")
                    .equals(LatteClient.binding())) throw new AssertionError("An unassigned shortcut was active");
                if (chords) Modified.verify(key, settings.keyBindSneak);
                else plain(key);
            } finally {
                key.setKeyCode(original);
            }
            if (!label.equals(LatteClient.binding())) throw new AssertionError("Shortcut did not restore");
            System.out.println("[GTIT-LATTE-BINDING] letter=true side=true restored=true controlling=" + chords);
            return;
        }
        throw new AssertionError("No registered handbook binding");
    }

    private static void plain(KeyBinding key) {
        for (int code : new int[] { Keyboard.KEY_K, -97 }) {
            key.setKeyCode(code);
            if (!LatteBinding.matches(key, code, k -> false) || LatteBinding.matches(key, Keyboard.KEY_L, k -> false)
                || LatteBinding.matches(key, code, k -> k == Keyboard.KEY_LCONTROL)
                || !LatteBinding.held(key, k -> k == code)
                || LatteBinding.held(key, k -> k == Keyboard.KEY_LSHIFT)
                || !LatteBinding.label(key)
                    .equals(LatteClient.binding()))
                throw new AssertionError("Incorrect plain Controls mapping " + code);
        }
    }

    private static final class Modified {

        static boolean available(KeyBinding binding) {
            return binding instanceof ComboKeyBinding;
        }

        static void verify(KeyBinding book, KeyBinding sneak) {
            ComboKeyBinding combo = (ComboKeyBinding) book;
            ComboKeyBinding pet = (ComboKeyBinding) sneak;
            KeyModifier original = combo.controlling$getKeyModifier();
            KeyModifier previous = pet.controlling$getKeyModifier();
            int key = sneak.getKeyCode();
            try {
                combo.controlling$setKeyModifier(KeyModifier.NONE);
                plain(book);
                combo.controlling$setKeyModifierAndCode(KeyModifier.CONTROL, Keyboard.KEY_K);
                pet.controlling$setKeyModifierAndCode(KeyModifier.ALT, -97);
                if (!LatteBinding.matches(book, Keyboard.KEY_K, k -> k == Keyboard.KEY_RCONTROL)
                    || LatteBinding.matches(book, Keyboard.KEY_K, k -> false)
                    || LatteBinding
                        .matches(book, Keyboard.KEY_K, k -> k == Keyboard.KEY_RCONTROL || k == Keyboard.KEY_LSHIFT)
                    || !LatteClient.binding()
                        .equals(combo.controlling$getDisplayName())
                    || !LatteBinding.held(sneak, k -> k == Keyboard.KEY_LMENU || k == -97)
                    || LatteBinding.held(sneak, k -> k == -97)
                    || LatteBinding.held(sneak, k -> k == Keyboard.KEY_LSHIFT))
                    throw new AssertionError("Shortcut or sneak modifier did not match its Controls chord");
            } finally {
                combo.controlling$setKeyModifier(original);
                pet.controlling$setKeyModifierAndCode(previous, key);
            }
        }
    }
}

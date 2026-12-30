// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

class LatteBindingTest {

    @Test
    void answerNeverDefaultsToAnUnmodifiedSemicolonOrAltGr() {
        assertEquals(Keyboard.KEY_NONE, LatteBinding.responseCode(false));
        int key = LatteBinding.responseCode(true);
        assertEquals(Keyboard.KEY_SEMICOLON, key);
        assertFalse(LatteBinding.chord(key, LatteBinding.ALT, k -> false));
        for (int alt : new int[] { Keyboard.KEY_LMENU, Keyboard.KEY_RMENU }) {
            assertTrue(LatteBinding.chord(key, LatteBinding.ALT, k -> k == alt));
            for (int extra : new int[] { Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, Keyboard.KEY_LSHIFT,
                Keyboard.KEY_RSHIFT }) {
                assertFalse(LatteBinding.chord(key, LatteBinding.ALT, k -> k == alt || k == extra));
            }
        }
    }

    @Test
    void matchOneConfiguredModifierExactlyOnLettersAndMouseButtons() {
        for (int key : new int[] { Keyboard.KEY_L, Keyboard.KEY_K, -97 }) {
            assertTrue(LatteBinding.chord(key, 0, k -> false));
            assertFalse(LatteBinding.chord(key, 0, k -> k == Keyboard.KEY_LMENU));
            assertTrue(LatteBinding.chord(key, LatteBinding.CTRL, k -> k == Keyboard.KEY_RCONTROL));
            assertTrue(LatteBinding.chord(key, LatteBinding.ALT, k -> k == Keyboard.KEY_LMENU));
            assertFalse(LatteBinding.chord(key, LatteBinding.SHIFT, k -> false));
            assertFalse(
                LatteBinding
                    .chord(key, LatteBinding.CTRL, k -> k == Keyboard.KEY_LCONTROL || k == Keyboard.KEY_RSHIFT));
        }
        assertFalse(LatteBinding.chord(Keyboard.KEY_NONE, 0, k -> false));
    }

    @Test
    void aModifierMayItselfBeThePrimarySneakKey() {
        assertTrue(LatteBinding.chord(Keyboard.KEY_LSHIFT, 0, k -> k == Keyboard.KEY_LSHIFT));
        assertTrue(LatteBinding.chord(Keyboard.KEY_RCONTROL, 0, k -> k == Keyboard.KEY_RCONTROL));
        assertFalse(
            LatteBinding.chord(Keyboard.KEY_LSHIFT, 0, k -> k == Keyboard.KEY_LSHIFT || k == Keyboard.KEY_LMENU));
    }
}

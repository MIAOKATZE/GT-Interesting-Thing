// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.input.Keyboard.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Properties;

import org.junit.jupiter.api.Test;

/** No Minecraft instance, native keyboard or real config file is involved. */
class LatteCursorSettingsPropertyTest {

    private static LatteCursorSettings defaults() {
        return new LatteCursorSettings(new Properties());
    }

    private static LatteCursorSettings roundTrip(LatteCursorSettings source) throws IOException {
        Properties persisted = new Properties();
        persisted.load(new ByteArrayInputStream(source.encode()));
        return new LatteCursorSettings(persisted);
    }

    @Test
    void toySelectionIsLocalBoundedAndDoesNotEnableAnyMovementKeys() throws IOException {
        assertEquals(0, defaults().toy);
        for (int i = -1; i <= 6; i++) {
            LatteCursorSettings s = roundTrip(defaults().with("toy", i));
            assertEquals(i >= 0 && i <= 5 ? i : 0, s.toy);
            assertFalse(s.responds(KEY_SPACE, false));
            assertFalse(s.responds(KEY_W, false));
            assertFalse(s.responds(KEY_RSHIFT, false));
            assertFalse(s.responds(KEY_E, true));
            assertTrue(
                s.toggleKey(KEY_SPACE, true)
                    .responds(KEY_SPACE, true));
        }
    }

    @Test
    void onlyMuiStartsVisibleAndTheTwoOptionalViewsAreIndependent() {
        LatteCursorSettings s = defaults();
        assertTrue(s.visible(true, true, false));
        assertFalse(s.visible(false, true, true));
        assertFalse(s.visible(false, false, true));
        assertTrue(s.enabled && s.keyboard && s.mouse && s.mirror && s.glow && s.rescueSounds && s.cursorSounds);
        assertFalse(s.reducedMotion || s.mountedOnly);
        for (int mask = 0; mask < 32; mask++) {
            LatteCursorSettings views = s.with("enabled", (mask & 1) != 0)
                .with("mountedOnly", (mask & 2) != 0)
                .with("mui", (mask & 4) != 0)
                .with("gui", (mask & 8) != 0)
                .with("hud", (mask & 16) != 0);
            for (boolean mounted : new boolean[] { false, true }) {
                boolean allowed = views.enabled && (!views.mountedOnly || mounted);
                assertEquals(allowed && views.mui, views.visible(true, true, mounted));
                assertEquals(allowed && views.gui, views.visible(false, true, mounted));
                assertEquals(allowed && views.hud, views.visible(false, false, mounted));
            }
        }
    }

    @Test
    void followLatteTracksHerAppearanceWhileEachOfFiveFixedLooksStaysSelected() throws IOException {
        assertEquals(0, defaults().shape);
        for (int shape = 0; shape <= 5; shape++) {
            LatteCursorSettings s = roundTrip(
                defaults().with("shape", shape)
                    .withAccessory(2, 1));
            assertEquals(shape, s.shape);
            assertEquals(1, s.accessory(2));
            for (int appearance = 0; appearance < 3; appearance++) {
                assertEquals(shape == 0 ? appearance : shape - 1, s.shape(appearance));
            }
        }
    }

    @Test
    void directSelectionTouchesOnlyTheChosenSlotAndCanBeClearedInOneTap() {
        for (int bits = 0; bits < 256; bits++) {
            LatteCursorSettings initial = defaults().with("accessories", bits);
            for (int group = 0; group < 4; group++) {
                for (int choice = 0; choice < 4; choice++) {
                    LatteCursorSettings next = initial.withAccessory(group, choice);
                    for (int other = 0; other < 4; other++) {
                        int old = bits >> (2 * other) & 3;
                        assertEquals(old, initial.accessory(other));
                        assertEquals(other == group ? choice : old, next.accessory(other));
                    }
                    assertSame(next, next.withAccessory(group, choice));
                    assertEquals(bits, next.withAccessory(group, initial.accessory(group)).accessories);
                }
            }
        }
        for (int invalid : new int[] { -1, 4, Integer.MAX_VALUE }) {
            assertThrows(IllegalArgumentException.class, () -> defaults().withAccessory(invalid, 0));
            assertThrows(IllegalArgumentException.class, () -> defaults().withAccessory(0, invalid));
        }
    }

    @Test
    void eachEditableKeyTogglesWithoutRecordingInputOrChangingTheGameBinding() throws IOException {
        LatteCursorSettings s = defaults();
        int choices = 0;
        for (int code = -100; code < 256; code++) {
            assertFalse(s.accepts(code, false, true));
            assertFalse(s.accepts(code, true, false));
            if (!LatteCursorSettings.supported(code)) {
                assertFalse(s.accepts(code, false, false));
                assertSame(s, s.toggleKey(code, false));
                continue;
            }
            choices++;
            for (boolean bound : new boolean[] { false, true }) {
                LatteCursorSettings next = roundTrip(s.toggleKey(code, bound));
                assertEquals(!s.accepts(code, false, bound), next.accepts(code, false, bound));
                assertFalse(next.accepts(code, true, bound));
                assertFalse(
                    next.with("keyboard", false)
                        .accepts(code, false, bound));
                assertFalse(
                    next.with("enabled", false)
                        .accepts(code, false, bound));
                assertEquals(
                    s.accepts(code, false, bound),
                    next.resetKeys()
                        .accepts(code, false, bound));
            }
        }
        assertEquals(44, choices);
        for (int code : new int[] { KEY_W, KEY_A, KEY_S, KEY_D, KEY_LSHIFT, KEY_RSHIFT, KEY_SPACE }) {
            assertFalse(s.accepts(code, false, false));
            assertTrue(
                s.toggleKey(code, false)
                    .accepts(code, false, true));
        }
        assertTrue(s.accepts(KEY_N, false, false));
    }

    @Test
    void enterFollowsBindingsAndEachShiftHasItsOwnOptInAndPose() throws IOException {
        LatteCursorSettings s = defaults();
        assertTrue(s.accepts(KEY_RETURN, false, false));
        assertFalse(s.accepts(KEY_RETURN, false, true));
        assertFalse(s.accepts(KEY_RETURN, true, false));
        assertFalse(s.accepts(KEY_NUMPADENTER, false, false));
        assertEquals(LatteGesture.ENTER, LatteCursorKeys.gesture(KEY_RETURN));
        assertEquals(LatteGesture.SPACE, LatteCursorKeys.gesture(KEY_SPACE));
        assertEquals(LatteGesture.SHIFT_LEFT, LatteCursorKeys.gesture(KEY_LSHIFT));
        assertEquals(LatteGesture.SHIFT_RIGHT, LatteCursorKeys.gesture(KEY_RSHIFT));
        for (int code = KEY_1; code <= KEY_SPACE; code++) {
            if (code != KEY_RETURN && code != KEY_SPACE && code != KEY_LSHIFT && code != KEY_RSHIFT)
                assertEquals(0, LatteCursorKeys.gesture(code));
        }
        int[] keys = { KEY_LSHIFT, KEY_RSHIFT, KEY_SPACE, KEY_RETURN };
        for (int mask = 0; mask < 16; mask++) {
            LatteCursorSettings chosen = s;
            for (int i = 0; i < keys.length; i++) {
                if ((mask & 1 << i) != 0) chosen = chosen.toggleKey(keys[i], false);
            }
            LatteCursorSettings saved = roundTrip(chosen);
            for (int i = 0; i < keys.length; i++) {
                int code = keys[i];
                assertEquals((code == KEY_RETURN) ^ ((mask & 1 << i) != 0), saved.accepts(code, false, false));
                assertFalse(saved.accepts(code, true, false));
            }
        }
    }

    @Test
    void oneClickStillWorksAfterRebindingAKeyWithAnExplicitOverride() {
        LatteCursorSettings s = defaults().toggleKey(KEY_N, false)
            .toggleKey(KEY_P, true);
        assertFalse(s.accepts(KEY_N, false, true));
        assertTrue(
            s.toggleKey(KEY_N, true)
                .accepts(KEY_N, false, true));
        assertTrue(s.accepts(KEY_P, false, false));
        assertFalse(
            s.toggleKey(KEY_P, false)
                .accepts(KEY_P, false, false));
    }

    @Test
    void onlyValidatedPreferencesAndExplicitChoicesReachDisk() throws IOException {
        Properties raw = new Properties();
        raw.setProperty("size", "83");
        raw.setProperty("shape", "6");
        raw.setProperty("intensity", "high");
        raw.setProperty("accessories", "256");
        raw.setProperty("enabled", "broken");
        raw.setProperty("hud", "true");
        raw.setProperty("key." + KEY_ESCAPE, "true");
        raw.setProperty("unknown", "not a preference");
        LatteCursorSettings s = new LatteCursorSettings(raw);
        assertEquals(100, s.size);
        assertEquals(0, s.shape);
        assertEquals(2, s.intensity);
        assertEquals(0, s.accessories);
        assertTrue(s.enabled && s.hud);
        assertFalse(s.accepts(KEY_ESCAPE, false, false));
        LatteCursorSettings edited = s.with("size", 125)
            .with("rescueSounds", false)
            .with("glow", false)
            .with("reducedMotion", true)
            .toggleKey(KEY_W, true);
        Properties saved = new Properties();
        saved.load(new ByteArrayInputStream(edited.encode()));
        assertFalse(saved.containsKey("unknown"));
        assertFalse(saved.containsKey("key." + KEY_ESCAPE));
        assertEquals("true", saved.getProperty("key." + KEY_W));
        LatteCursorSettings restored = roundTrip(edited.resetKeys());
        assertEquals(125, restored.size);
        assertTrue(restored.reducedMotion && restored.hud && restored.cursorSounds);
        assertFalse(restored.rescueSounds || restored.glow || restored.accepts(KEY_W, false, true));
    }
}

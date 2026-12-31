// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.input.Keyboard.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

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
    void bothScalesAcceptEveryPercentAndDamagedOffsetsNeverMoveOneAxisOnly() throws IOException {
        for (int size = 25; size <= 200; size++) {
            var settings = roundTrip(
                defaults().with("size", size)
                    .with("portraitSize", 225 - size));
            assertEquals(size, settings.size);
            assertEquals(225 - size, settings.portraitSize);
        }
        for (String bad : new String[] { null, "", "broken", "-2147483648", "2147483647" }) {
            Properties input = new Properties();
            input.setProperty("offsetX", "-1500");
            if (bad != null) input.setProperty("offsetY", bad);
            input.setProperty("position", "2");
            input.setProperty("size", "201");
            var settings = roundTrip(new LatteCursorSettings(input));
            assertNull(settings.offset);
            assertEquals(2, settings.position);
            assertEquals(100, settings.size);
        }
    }

    @Test
    void spacingAndSideAreIndependentAndStayInRange() throws IOException {
        for (int pos = -1; pos <= 3; pos++) {
            for (int gap = -1; gap <= 3; gap++) {
                LatteCursorSettings copy = roundTrip(
                    defaults().with("position", pos)
                        .with("distance", gap));
                assertEquals(pos >= 0 && pos <= 2 ? pos : 0, copy.position);
                assertEquals(gap >= 0 && gap <= 2 ? gap : 1, copy.distance);
            }
        }
    }

    @Test
    void toySelectionIsLocalBoundedAndKeepsKeyChoices() throws IOException {
        assertEquals(0, defaults().toy);
        for (int i = -1; i <= 6; i++) {
            LatteCursorSettings s = roundTrip(
                defaults().toggleKey(KEY_W)
                    .with("toy", i));
            assertEquals(i >= 0 && i <= 5 ? i : 0, s.toy);
            assertTrue(s.responds(KEY_SPACE));
            assertFalse(s.responds(KEY_W));
            assertTrue(s.responds(KEY_RSHIFT));
            assertTrue(s.responds(KEY_E));
        }
    }

    @Test
    void anObsoleteMirrorPreferenceCannotOverrideOrFollowVisibility() throws IOException {
        for (boolean enabled : new boolean[] { false, true }) {
            Properties previous = new Properties();
            previous.setProperty("mirror", Boolean.toString(enabled));
            previous.setProperty("mountedOnly", "true");
            previous.setProperty("toy", "3");
            LatteCursorSettings loaded = new LatteCursorSettings(previous);
            assertFalse(loaded.visible(true, true, false));
            assertTrue(loaded.visible(true, true, true));
            assertEquals(3, loaded.toy);
            assertThrows(IllegalArgumentException.class, () -> loaded.with("mirror", true));
            Properties saved = new Properties();
            saved.load(
                new ByteArrayInputStream(
                    loaded.with("mountedOnly", false)
                        .encode()));
            assertFalse(saved.containsKey("mirror"));
            assertEquals("false", saved.getProperty("mountedOnly"));
        }
    }

    @Test
    void allMenusStartVisibleAndWorldViewRemainsOptIn() {
        LatteCursorSettings s = defaults();
        assertTrue(s.visible(true, true, false));
        assertTrue(s.visible(false, true, true));
        assertFalse(s.visible(false, false, true));
        assertTrue(s.enabled && s.keyboard && s.legends && s.mouse && s.glow && s.rescueSounds && s.cursorSounds);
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
    void oldCursorChoicesAndNewPortraitChoicesRemainIndependent() throws IOException {
        Properties old = new Properties();
        old.setProperty("gui", "false");
        old.setProperty("hud", "true");
        old.setProperty("size", "50");
        old.setProperty("reducedMotion", "true");
        LatteCursorSettings loaded = new LatteCursorSettings(old);
        assertTrue(loaded.portraitHud && loaded.portraitGui && loaded.portraitMotion);
        assertTrue(loaded.invitations);
        assertEquals(100, loaded.portraitSize);
        assertEquals(-1, loaded.portraitPosition);
        assertEquals(30, loaded.portraitHideSeconds);
        for (int mask = 0; mask < 16; mask++) {
            for (int size : new int[] { 75, 100, 125 }) {
                for (int seconds : new int[] { 15, 30, 60 }) {
                    LatteCursorSettings saved = roundTrip(
                        loaded.with("portraitHud", (mask & 1) != 0)
                            .with("portraitGui", (mask & 2) != 0)
                            .with("portraitMotion", (mask & 4) != 0)
                            .with("invitations", (mask & 8) != 0)
                            .with("portraitSize", size)
                            .with("portraitHideSeconds", seconds)
                            .resetKeys());
                    assertEquals((mask & 1) != 0, saved.portraitHud);
                    assertEquals((mask & 2) != 0, saved.portraitGui);
                    assertEquals((mask & 4) != 0, saved.portraitMotion);
                    assertEquals((mask & 8) != 0, saved.invitations);
                    assertEquals(size, saved.portraitSize);
                    assertEquals(seconds, saved.portraitHideSeconds);
                    assertTrue(saved.hud && saved.reducedMotion);
                    assertFalse(saved.visible(false, true, true));
                    assertEquals(50, saved.size);
                }
            }
        }
    }

    @Test
    void portraitLocationAndFineScaleSurviveReloadWithoutMovingTheCursorCat() throws IOException {
        for (int position : new int[] { -2, -1, 0, 419, 1000, 1001 }) {
            LatteCursorSettings copy = roundTrip(
                defaults().with("position", 2)
                    .with("portraitPosition", position)
                    .with("portraitSize", 99));
            assertEquals(position >= 0 && position <= 1000 ? position : -1, copy.portraitPosition);
            assertEquals(99, copy.portraitSize);
            assertEquals(2, copy.position);
        }
    }

    @Test
    void invalidPortraitChoicesCannotHideHerIndefinitelyOrEscapeTheSizeRange() throws IOException {
        for (String value : new String[] { "-1", "0", "24", "201", "2147483648", "broken" }) {
            LatteCursorSettings restored = roundTrip(
                defaults().with("portraitSize", value)
                    .with("portraitHideSeconds", value)
                    .with("portraitGui", false));
            assertEquals(100, restored.portraitSize);
            assertEquals(30, restored.portraitHideSeconds);
            assertFalse(restored.portraitGui);
            assertTrue(restored.gui);
        }
    }

    @Test
    void followLatteTracksHerAppearanceWhileEachOfFourFixedLooksStaysSelected() throws IOException {
        assertEquals(0, defaults().shape);
        assertEquals(4, LatteCursorSettings.LOOKS);
        for (int shape = 0; shape <= LatteCursorSettings.LOOKS; shape++) {
            LatteCursorSettings s = roundTrip(
                defaults().with("shape", shape)
                    .with("ribbon", true));
            assertEquals(shape, s.shape);
            assertTrue(s.ribbon);
            for (int appearance = 0; appearance < 3; appearance++) {
                assertEquals(shape == 0 ? appearance : shape - 1, s.shape(appearance));
            }
        }
    }

    @Test
    void independentOptionsAndOneBlockCatRibbonRoundTripWithoutLegacyDecorations() throws IOException {
        String[] keys = { "ribbon", "scroll", "chest", "nuzzle", "laser", "leap", "dizzy", "motionSounds" };
        for (int mask = 0; mask < 256; mask++) {
            Properties source = new Properties();
            source.setProperty("accessories", Integer.toString(mask));
            LatteCursorSettings s = new LatteCursorSettings(source);
            assertFalse(s.ribbon);
            for (int j = 0; j < keys.length; j++) s = s.with(keys[j], (mask & 1 << j) != 0);
            LatteCursorSettings saved = roundTrip(s);
            for (int j = 0; j < keys.length; j++) assertEquals((mask & 1 << j) != 0, saved.on(keys[j]));
            assertThrows(IllegalArgumentException.class, () -> saved.with("accessories", 1));
        }
        for (int v = 0; v <= 100; v += 5) assertEquals(v, roundTrip(defaults().with("volume", v)).volume);
        for (int v : new int[] { -1, 4, 108 }) assertEquals(55, defaults().with("volume", v).volume);
        for (int v = 50; v <= 150; v += 25) assertEquals(v, roundTrip(defaults().with("size", v)).size);
    }

    @Test
    void everyEditableKeyStartsSelectedAndHonoursInputGuards() throws IOException {
        LatteCursorSettings s = defaults();
        LatteCursorSettings muted = s.with("keyboard", false);
        LatteCursorSettings hidden = s.with("enabled", false);
        int choices = 0;
        for (int code = -100; code <= KEYBOARD_SIZE; code++) {
            assertFalse(s.accepts(code, true));
            assertFalse(muted.accepts(code, false));
            assertFalse(hidden.accepts(code, false));
            if (!LatteCursorSettings.supported(code)) {
                assertFalse(s.accepts(code, false));
                assertSame(s, s.toggleKey(code));
                continue;
            }
            choices++;
            assertTrue(s.accepts(code, false));
            assertTrue(muted.responds(code));
            LatteCursorSettings disabled = roundTrip(s.toggleKey(code));
            assertFalse(disabled.accepts(code, false));
            assertTrue(roundTrip(disabled.toggleKey(code)).accepts(code, false));
            assertTrue(roundTrip(disabled.resetKeys()).accepts(code, false));
        }
        assertEquals(130, choices);
    }

    @Test
    void everyNamedPositionHasOneEditorButtonAndASeparatePhysicalLegend() {
        BitSet buttons = new BitSet(KEYBOARD_SIZE);
        Set<String> labels = new HashSet<>();
        for (LatteKeyLayout layout : LatteKeyLayout.values()) {
            for (int row = 0; row < layout.rowCount(); row++) {
                for (int code : layout.codes(row)) {
                    if (code == KEY_NONE) continue;
                    assertFalse(buttons.get(code), "Duplicate button " + code);
                    buttons.set(code);
                    String label = LatteCursorKeys.label(code);
                    assertFalse(label.isEmpty());
                    assertTrue(labels.add(label), "Duplicate legend " + label);
                }
            }
        }
        for (int code = 0; code < KEYBOARD_SIZE; code++) {
            assertEquals(buttons.get(code), LatteCursorSettings.supported(code));
        }
        assertEquals(130, buttons.cardinality());
        assertEquals("", LatteCursorKeys.label(KEY_NONE));
        assertEquals("", LatteCursorKeys.label(-1));
        assertEquals("", LatteCursorKeys.label(Integer.MAX_VALUE));
        assertEquals("⌫", LatteCursorKeys.label(KEY_BACK));
        assertEquals("F19", LatteCursorKeys.label(KEY_F19));
        assertEquals("N7", LatteCursorKeys.label(KEY_NUMPAD7));
        assertEquals("←", LatteCursorKeys.label(KEY_LEFT));
        assertEquals("\\", LatteCursorKeys.label(KEY_BACKSLASH));
    }

    @Test
    void bulkChoicesRespectTypingAndHighCodesCannotChangeOtherPositions() throws IOException {
        for (boolean on : new boolean[] { false, true }) {
            LatteCursorSettings selected = roundTrip(
                defaults().with("legends", false)
                    .allKeys(on));
            assertFalse(selected.legends);
            for (int code = 0; code < KEYBOARD_SIZE; code++) {
                boolean expected = on && LatteCursorSettings.supported(code);
                assertEquals(expected, selected.accepts(code, false));
                assertFalse(selected.accepts(code, true));
            }
            for (int changed : new int[] { KEY_F6, KEY_F7, KEY_NUMPAD2, KEY_CIRCUMFLEX, KEY_LEFT, KEY_DOWN,
                KEY_SLEEP }) {
                LatteCursorSettings edited = roundTrip(selected.toggleKey(changed));
                for (int code = 1; code < KEYBOARD_SIZE; code++) {
                    assertEquals((code == changed) ^ selected.accepts(code, false), edited.accepts(code, false));
                }
            }
            LatteCursorSettings reset = roundTrip(selected.resetKeys());
            assertFalse(reset.legends);
            for (int code = 0; code < KEYBOARD_SIZE; code++) {
                assertEquals(LatteCursorSettings.supported(code), reset.responds(code));
            }
        }
    }

    @Test
    void enterAndEachShiftHaveIndependentChoicesAndPoses() throws IOException {
        LatteCursorSettings s = defaults();
        assertTrue(s.accepts(KEY_RETURN, false));
        assertFalse(s.accepts(KEY_RETURN, true));
        assertTrue(s.accepts(KEY_NUMPADENTER, false));
        assertTrue(s.accepts(KEY_BACK, false));
        assertEquals(LatteGesture.ENTER, LatteCursorKeys.gesture(KEY_RETURN));
        assertEquals(LatteGesture.ENTER, LatteCursorKeys.gesture(KEY_NUMPADENTER));
        assertEquals(LatteGesture.SPACE, LatteCursorKeys.gesture(KEY_SPACE));
        assertEquals(LatteGesture.SHIFT_LEFT, LatteCursorKeys.gesture(KEY_LSHIFT));
        assertEquals(LatteGesture.SHIFT_RIGHT, LatteCursorKeys.gesture(KEY_RSHIFT));
        assertEquals(LatteGesture.SHIFT_RIGHT, LatteCursorKeys.gesture(KEY_BACK));
        for (int code = 1; code < KEYBOARD_SIZE; code++) {
            if (code != KEY_RETURN && code != KEY_SPACE
                && code != KEY_LSHIFT
                && code != KEY_RSHIFT
                && code != KEY_NUMPADENTER
                && code != KEY_BACK) assertEquals(0, LatteCursorKeys.gesture(code));
        }
        int[] keys = { KEY_LSHIFT, KEY_RSHIFT, KEY_SPACE, KEY_RETURN, KEY_NUMPADENTER, KEY_BACK };
        for (int mask = 0; mask < 1 << keys.length; mask++) {
            LatteCursorSettings chosen = s;
            for (int i = 0; i < keys.length; i++) {
                if ((mask & 1 << i) != 0) chosen = chosen.toggleKey(keys[i]);
            }
            LatteCursorSettings saved = roundTrip(chosen);
            for (int i = 0; i < keys.length; i++) {
                int code = keys[i];
                assertEquals((mask & 1 << i) == 0, saved.accepts(code, false));
                assertFalse(saved.accepts(code, true));
            }
        }
    }

    @Test
    void oldOverridesSurviveAndMissingKeysUseTheNewDefault() throws IOException {
        Properties old = new Properties();
        old.setProperty("key." + KEY_E, "false");
        old.setProperty("key." + KEY_W, "true");
        old.setProperty("keyboard", "false");
        LatteCursorSettings loaded = roundTrip(new LatteCursorSettings(old));
        assertFalse(loaded.responds(KEY_E));
        assertTrue(loaded.responds(KEY_W));
        assertTrue(loaded.responds(KEY_SPACE));
        assertFalse(loaded.accepts(KEY_W, false));
        LatteCursorSettings reset = roundTrip(loaded.resetKeys());
        assertTrue(reset.responds(KEY_E));
        assertFalse(reset.keyboard);
    }

    @Test
    void onlyValidatedPreferencesAndExplicitChoicesReachDisk() throws IOException {
        Properties raw = new Properties();
        raw.setProperty("size", "201");
        raw.setProperty("shape", "5");
        raw.setProperty("intensity", "high");
        raw.setProperty("accessories", "256");
        raw.setProperty("enabled", "broken");
        raw.setProperty("hud", "true");
        raw.setProperty("key." + KEY_NONE, "true");
        raw.setProperty("unknown", "not a preference");
        LatteCursorSettings s = new LatteCursorSettings(raw);
        assertEquals(100, s.size);
        assertEquals(0, s.shape);
        assertEquals(2, s.intensity);
        assertFalse(s.ribbon);
        assertTrue(s.enabled && s.hud);
        assertFalse(s.accepts(KEY_NONE, false));
        LatteCursorSettings edited = s.with("size", 125)
            .with("rescueSounds", false)
            .with("glow", false)
            .with("reducedMotion", true)
            .toggleKey(KEY_W);
        Properties saved = new Properties();
        saved.load(new ByteArrayInputStream(edited.encode()));
        assertFalse(saved.containsKey("unknown"));
        assertFalse(saved.containsKey("key." + KEY_NONE));
        assertEquals("false", saved.getProperty("key." + KEY_W));
        LatteCursorSettings restored = roundTrip(edited.resetKeys());
        assertEquals(125, restored.size);
        assertTrue(restored.reducedMotion && restored.hud && restored.cursorSounds);
        assertFalse(restored.rescueSounds || restored.glow);
        assertTrue(restored.accepts(KEY_W, false));
    }
}

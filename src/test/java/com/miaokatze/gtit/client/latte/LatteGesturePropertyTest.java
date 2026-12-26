// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

class LatteGesturePropertyTest {

    private static final long MS = 1_000_000L;

    @Test
    void everyNamedKeyKeepsItsPrintUntilTheCapRetracts() {
        LatteGesture g = new LatteGesture();
        for (int code = 1; code < Keyboard.KEYBOARD_SIZE; code++) {
            if (!LatteCursorSettings.supported(code)) continue;
            int row = LatteCursorKeys.gesture(code);
            assertTrue(g.down(code, row, 0));
            assertTrue(LatteGesture.keyboard(g.row()));
            if (row != 0) assertEquals(row, g.row());
            g.release(code, MS);
            assertEquals(0, g.owner());
            assertEquals(g.row(), g.sample(65 * MS));
            assertEquals(code, g.legend());
            assertEquals(0, g.sample(65 * MS));
            g.sample(170 * MS);
            g.sample(370 * MS);
            assertEquals(0, g.legend());
            g.previewKey(code, 0);
            assertEquals(code, g.legend());
            assertTrue(g.down(-1, LatteGesture.LEFT, 70 * MS));
            assertEquals(0, g.legend());
            g.reset();
        }
    }

    @Test
    void switchingPrintsOnTheSameWideKeyCannotReplayAnEarlierPress() {
        int shift = Keyboard.KEY_RSHIFT, erase = Keyboard.KEY_BACK;
        LatteGesture g = new LatteGesture();
        assertTrue(g.down(shift, LatteCursorKeys.gesture(shift), 0));
        assertTrue(g.down(erase, LatteCursorKeys.gesture(erase), 24 * MS));
        assertFalse(g.down(erase, LatteCursorKeys.gesture(erase), 40 * MS));
        g.release(shift, 45 * MS);
        assertEquals(erase, g.owner());
        assertEquals(LatteGesture.SHIFT_RIGHT, g.sample(61 * MS));
        assertEquals(erase, g.legend());
        g.release(erase, 85 * MS);
        assertEquals(0, g.sample(95 * MS));
        assertEquals(erase, g.legend());
        assertTrue(g.down(Keyboard.KEY_F6, 0, 120 * MS));
        assertEquals(Keyboard.KEY_F6, g.legend());
        g.reset();
        assertEquals(0, g.legend());
    }

    @Test
    void everyVisibleStrikeGetsOneAudibleContactEvenAtLowFrameRates() {
        for (int row = LatteGesture.LEFT; row <= LatteGesture.BOTH; row++) {
            for (boolean demo : new boolean[] { false, true }) {
                for (int step : new int[] { 1, 7, 17, 34, 50, 63, 90, 150, 198 }) {
                    LatteGesture stroke = new LatteGesture();
                    stroke.begin(row, 0, demo);
                    int count = 0;
                    for (int t = 0; t < 900; t += step) {
                        int cue = stroke.sample(t * MS);
                        if (cue != 0) {
                            assertEquals(row, cue);
                            assertTrue(t >= 60);
                            assertEquals(LatteGesture.CONTACT, stroke.phase);
                            count++;
                        }
                        assertTrue(stroke.phase >= 0 && stroke.phase < 1);
                    }
                    assertEquals(1, count);
                    assertEquals(0, stroke.row());
                }
            }
        }
    }

    @Test
    void onlyKeyRowsUseTheKeyboardProjection() {
        for (int row = -1; row <= 20; row++) {
            assertEquals(row == 11 || row == 12 || row >= 16 && row <= 19, LatteGesture.keyboard(row));
        }
    }

    @Test
    void aHeldKeyHasOneImpactAndOneVisibleSpringEvenWhenBothEdgesArriveBetweenFrames() {
        for (int row = LatteGesture.ENTER; row <= LatteGesture.SHIFT_RIGHT; row++) {
            for (int duration : new int[] { 0, 10, 60, 160, 1_000, 20_000 }) {
                for (int frame : new int[] { 7, 17, 50, 100, 250, 500 }) {
                    LatteGesture gesture = new LatteGesture();
                    assertTrue(gesture.hold(row, 0));
                    int sounds = 0;
                    boolean spring = false;
                    for (int time = 0; time < duration + 2_000; time += frame) {
                        if (time >= duration && gesture.held(row)) gesture.release(row, duration * MS);
                        int cue = gesture.sample(time * MS);
                        if (cue != 0) {
                            sounds++;
                            assertEquals(row, cue);
                            assertEquals(LatteGesture.CONTACT, gesture.phase);
                        }
                        if (time < duration) {
                            assertFalse(gesture.hold(row, time * MS));
                            assertEquals(row, gesture.row());
                            if (time >= 60) assertEquals(LatteGesture.CONTACT, gesture.phase);
                        } else if (gesture.phase == 3F / 7) spring = true;
                    }
                    assertTrue(spring);
                    assertEquals(1, sounds);
                    assertEquals(0, gesture.row());
                    assertFalse(gesture.holding());
                }
            }
        }
    }

    @Test
    void twoShiftsTappedBetweenFramesStillLandOnceWithoutAnEcho() {
        LatteGesture g = new LatteGesture();
        g.hold(LatteGesture.SHIFT_LEFT, 0);
        g.hold(LatteGesture.SHIFT_RIGHT, 10 * MS);
        g.release(LatteGesture.SHIFT_RIGHT, 20 * MS);
        g.release(LatteGesture.SHIFT_LEFT, 30 * MS);
        assertEquals(LatteGesture.SHIFT_RIGHT, g.sample(180 * MS));
        assertEquals(LatteGesture.CONTACT, g.phase);
        assertEquals(0, g.sample(180 * MS));
        assertEquals(0, g.sample(360 * MS));
        assertEquals(3F / 7, g.phase);
        assertEquals(0, g.sample(540 * MS));
        assertEquals(0, g.row());
    }

    @Test
    void releasingTheLatestKeyNeverRestoresTheEarlierKey() {
        for (int a = LatteGesture.ENTER; a <= LatteGesture.SHIFT_RIGHT; a++) {
            for (int b = LatteGesture.ENTER; b <= LatteGesture.SHIFT_RIGHT; b++) {
                if (a == b) continue;
                for (int first : new int[] { a, b }) {
                    LatteGesture g = new LatteGesture();
                    g.hold(a, 0);
                    assertEquals(a, g.sample(65 * MS));
                    g.hold(b, 70 * MS);
                    assertEquals(b, g.sample(130 * MS));
                    g.release(first, 155 * MS);
                    assertEquals(b, g.row());
                    assertEquals(first == a, g.holding());
                    assertEquals(0, g.sample(2_000 * MS));
                    assertEquals(first == a ? LatteGesture.CONTACT : 0, g.phase);
                    assertEquals(first == a ? b : 0, g.row());
                    assertTrue(g.hold(first, 2_001 * MS));
                    g.reset();
                    assertFalse(g.held(a) || g.held(b));
                    assertEquals(0, g.sample(2_100 * MS));
                    assertEquals(0, g.row());
                }
            }
        }
    }

    @Test
    void ordinaryKeysAndMouseButtonsHaveOneOwnerEvenBetweenFrames() {
        for (int a : new int[] { 17, 42, -1, -3, -4 }) {
            for (int b : new int[] { 19, 54, -2, -5 }) {
                LatteGesture g = new LatteGesture();
                int row = b < 0 ? LatteGesture.button(-1 - b, 1) : b == 54 ? LatteGesture.SHIFT_RIGHT : 0;
                assertTrue(g.down(a, a < 0 ? LatteGesture.button(-1 - a, 1) : 0, 0));
                assertTrue(g.down(b, row, 11 * MS));
                int last = g.row();
                assertFalse(g.down(b, row, 21 * MS));
                g.release(a, 25 * MS);
                assertEquals(last, g.sample(78 * MS));
                assertEquals(0, g.sample(12_000 * MS));
                assertEquals(LatteGesture.CONTACT, g.phase);
                assertFalse(g.showImpact(12_000 * MS));
                g.release(b, 12_000 * MS);
                assertFalse(g.holding());
                assertEquals(0, g.sample(12_080 * MS));
                assertEquals(0, g.sample(12_360 * MS));
                assertEquals(0, g.row());
            }
        }
    }

    @Test
    void middleAndExtraButtonsReachTheFlanksAndWheelsTurnBothWays() {
        assertEquals(22, LatteGesture.button(2, 0));
        assertEquals(20, LatteGesture.button(3, 15));
        assertEquals(21, LatteGesture.button(4, 1));
        assertEquals(0, LatteGesture.button(5, 0));
        assertEquals(24, LatteGesture.button(0, 0));
        assertEquals(27, LatteGesture.button(1, 15));
        for (int sign : new int[] { -1, 1 }) {
            LatteGesture g = new LatteGesture();
            g.wheel(sign, 0);
            g.sample(110 * MS);
            assertEquals(sign < 0, g.progress() > .5);
            assertTrue(g.down(-3, LatteGesture.FLANKS, 120 * MS));
            assertEquals(LatteGesture.FLANKS, g.sample(190 * MS));
        }
    }

    @Test
    void overlappingPhysicalKeysDoNotKeepRewindingTheLift() {
        LatteGesture g = new LatteGesture();
        int count = 0;
        for (int ms = 0; ms <= 1_000; ms += 5) {
            if (ms % 15 == 0) {
                int token = 10 + ms / 15 % 3;
                assertTrue(g.down(token, token == 11 ? LatteGesture.SPACE : 0, ms * MS));
                g.release(token == 10 ? 12 : token - 1, ms * MS);
                assertEquals(token, g.owner());
            }
            int row = g.sample(ms * MS);
            if (row == 0) continue;
            count++;
            assertEquals(g.row(), row);
            assertEquals(LatteGesture.CONTACT, g.phase);
            assertEquals(0, g.sample(ms * MS));
        }
        assertTrue(count >= 10 && count <= 17, "one impact per lift: " + count);
        g.release(g.owner(), 1_001 * MS);
        for (int ms = 1_010; ms < 1_600; ms += 10) g.sample(ms * MS);
        assertEquals(0, g.row());
    }

    @Test
    void previewWaitsForTheLowTapAndCanAlwaysBeInterrupted() {
        LatteGesture g = new LatteGesture();
        g.begin(LatteGesture.STALK, 0, true);
        int sounds = 0;
        for (int i = 0; i < 1_300; i++) {
            int cue = g.sample(i * MS);
            assertEquals(i < 720, g.winding());
            if (cue != 0) {
                sounds++;
                assertEquals(LatteGesture.PAT, cue);
                assertEquals(720, i);
            }
            assertTrue(g.phase >= 0 && g.phase < 1);
        }
        assertEquals(1, sounds);
        assertEquals(0, g.row());
        g.begin(LatteGesture.PET, 0, true);
        assertEquals(0, g.sample(810 * MS));
        assertEquals(.5, g.phase, .001);
        g.begin(LatteGesture.ENTER, 811 * MS, true);
        assertEquals(LatteGesture.ENTER, g.sample(871 * MS));
    }

    @Test
    void aBurstCannotRewindTheFirstStrikeOrLeaveAnUnboundedEcho() {
        LatteGesture g = new LatteGesture();
        g.key(0, false);
        for (int i = 1; i <= 99; i++) g.key(i * MS, false);
        assertEquals(LatteGesture.KEY, g.sample(125 * MS));
        assertEquals(LatteGesture.KEY, g.row());
        assertEquals(LatteGesture.CONTACT, g.phase);
        assertEquals(0, g.sample(133 * MS));
        assertEquals(LatteGesture.OTHER, g.row());
        assertEquals(LatteGesture.OTHER, g.sample(200 * MS));
        assertEquals(0, g.sample(250 * MS));
        assertEquals(0, g.sample(410 * MS));
        assertEquals(0, g.row());
    }

    @Test
    void aTapInterruptsASilentRollAndClockDiscontinuitiesDropAllPendingActions() {
        LatteGesture g = new LatteGesture();
        g.begin(LatteGesture.ROLL, 0, false);
        assertEquals(0, g.sample(62 * MS));
        g.begin(LatteGesture.RIGHT, 63 * MS, false);
        assertEquals(LatteGesture.RIGHT, g.sample(126 * MS));
        g.key(130 * MS, false);
        assertEquals(0, g.sample(60 * MS));
        assertEquals(0, g.row());
        g.key(140 * MS, false);
        assertEquals(0, g.sample(1_000 * MS));
        assertEquals(0, g.row());
    }

    @Test
    void theKeyOnlyMasksTheBodyBehindItsUpperEdge() {
        for (int side : new int[] { 1, 24, 64, 128, 256, 511 }) {
            for (int i = 0; i <= 512; i++) {
                float phase = i / 512F;
                int y = LatteGesture.cutoff(LatteGesture.KEY, phase, side);
                assertTrue(y >= 0 && y <= side / 2);
                assertEquals(y, LatteGesture.cutoff(LatteGesture.OTHER, phase, side));
                assertEquals(0, LatteGesture.cutoff(LatteGesture.BOTH, phase, side));
            }
        }
        assertEquals(39, LatteGesture.cutoff(LatteGesture.KEY, LatteGesture.CONTACT, 128));
        assertEquals(0, LatteGesture.cutoff(LatteGesture.KEY, 1, 128));
    }
}

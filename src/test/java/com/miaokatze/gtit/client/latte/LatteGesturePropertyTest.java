// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LatteGesturePropertyTest {

    private static final long MS = 1_000_000L;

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
        assertEquals(LatteGesture.SHIFT_LEFT, g.sample(180 * MS));
        assertEquals(LatteGesture.CONTACT, g.phase);
        assertEquals(0, g.sample(180 * MS));
        assertEquals(0, g.sample(360 * MS));
        assertEquals(3F / 7, g.phase);
        assertEquals(0, g.sample(540 * MS));
        assertEquals(0, g.row());
    }

    @Test
    void overlappingHoldsCanEndInEitherOrderAndLosingFocusDropsBoth() {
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
                    assertEquals(first == a ? b : a, g.row());
                    assertEquals(0, g.sample(2_000 * MS));
                    assertEquals(LatteGesture.CONTACT, g.phase);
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

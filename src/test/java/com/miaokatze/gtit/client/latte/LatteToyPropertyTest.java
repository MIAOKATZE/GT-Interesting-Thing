// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LatteToyPropertyTest {

    @Test
    void onlyTheLatestEventPlaysAndLastsAtMostOneRelease() {
        LatteToy toy = new LatteToy();
        for (int kind = 1; kind <= 5; kind++) {
            assertFalse(toy.step(kind, false, 0));
            toy.start(kind, LatteGesture.LEFT, 0, 0);
            assertTrue(toy.step(kind, true, 0));
            assertEquals(0, toy.cell);
            assertEquals(kind - 1, toy.strip);
            assertTrue(toy.step(kind, true, 900_000_000));
            assertEquals(15, toy.cell);
            assertTrue(toy.step(kind, false, 920_000_000));
            assertEquals(kind + 4, toy.strip);
            assertEquals(0, toy.cell);
            assertTrue(toy.step(kind, false, 1_650_000_000));
            assertEquals(15, toy.cell);
            assertFalse(toy.step(kind, false, 1_660_000_000));
            toy.start(kind, LatteGesture.SPACE, 0, 0);
            assertTrue(toy.step(kind, false, 10_000_000));
            assertEquals(kind - 1, toy.strip);
            assertTrue(toy.step(kind, false, 60_000_000));
            assertEquals(kind + 4, toy.strip);
            toy.start(kind, LatteGesture.KEY, 0, 70_000_000);
            assertFalse(toy.step(kind, true, 80_000_000));
        }
    }

    @Test
    void liveMotionProgressIsContinuousInsideOneFallbackCell() {
        LatteToy toy = new LatteToy();
        for (int kind = 1; kind <= 5; kind++) {
            toy.start(kind, LatteGesture.RIGHT, 0, 0);
            assertTrue(toy.step(kind, true, 61_000_000L));
            assertEquals(LatteRig.TOY_BASE + kind - 1, toy.model());
            assertEquals(LatteToy.CHARGE, toy.mode);
            double before = toy.phase;
            assertTrue(toy.step(kind, true, 69_000_000L));
            assertEquals(0, toy.cell);
            assertTrue(toy.phase > before);
            assertTrue(toy.step(kind, false, 99_000_000L));
            assertEquals(LatteToy.RELEASE, toy.mode);
            assertEquals(0, toy.phase);
            toy.start(kind, LatteGesture.FLANK_LEFT, -1, 0);
            assertTrue(toy.step(kind, false, 305_000_000L));
            assertEquals(LatteToy.WHEEL, toy.mode);
            assertEquals(.5, toy.phase);
        }
    }

    @Test
    void aSlowClientsFirstImpactStillStartsTheWheelAtRest() {
        LatteGesture gesture = new LatteGesture();
        LatteToy toy = new LatteToy();
        for (int kind = 1; kind <= 5; kind++) {
            gesture.reset();
            toy.clear();
            assertTrue(gesture.flick(LatteGesture.FLANK_RIGHT, 0));
            toy.start(kind, gesture.row(), 1, 0);
            for (long now : new long[] { 0, 20_000_000L, 56_000_000L }) {
                assertEquals(0, gesture.sample(now));
                toy.align(gesture.row(), gesture.phase, now);
                assertTrue(toy.step(kind, false, now));
                assertEquals(0, toy.phase);
                assertEquals(0, toy.height);
                assertFalse(gesture.flick(LatteGesture.FLANK_RIGHT, now));
            }
            double previousX = toy.x;
            assertTrue(gesture.flick(LatteGesture.FLANK_LEFT, 57_000_000L));
            toy.start(kind, gesture.row(), -1, 57_000_000L);
            toy.align(gesture.row(), gesture.phase, 57_000_000L);
            assertTrue(toy.step(kind, false, 57_000_000L));
            assertEquals(previousX, toy.x);
            // Reversing does not rewind the lift. This is the first visible frame after 60 ms.
            long impact = 105_000_000L;
            assertEquals(LatteGesture.FLANK_LEFT, gesture.sample(impact));
            toy.align(gesture.row(), gesture.phase, impact);
            assertTrue(toy.step(kind, false, impact));
            assertEquals(0, toy.phase);
            assertTrue(toy.step(kind, false, impact + 49_000_000L));
            assertEquals(.1, toy.phase, .0001);
            assertFalse(toy.step(kind, false, impact + 490_000_000L));
        }
    }

    @Test
    void draggingUpBeforeTouchdownNeverCoversTheFaceOrDropsTheRelease() {
        LatteToy toy = new LatteToy();
        for (int kind = 1; kind <= 5; kind++) {
            toy.start(kind, LatteGesture.PERCH_LEFT, 0, 0);
            toy.align(LatteGesture.PERCH_LEFT, 0, 0);
            assertTrue(toy.forecast());
            assertFalse(toy.forecast());
            for (int i = 0; i <= 20; i++) {
                long now = 20_000_000L + i * 10_000_000L;
                toy.pull(6 * (i - 10), -1e6, 550, -700, now);
                toy.align(LatteGesture.DRAG, .4, now);
                assertTrue(toy.step(kind, true, now));
                assertEquals(LatteToy.CHARGE, toy.mode);
                assertTrue(toy.y >= 95);
                if (Math.abs(toy.x - 64) < 18) assertTrue(toy.y >= 103);
            }
            assertTrue(toy.step(kind, false, 230_000_000L));
            assertEquals(0, toy.phase);
            assertEquals(LatteToy.RELEASE, toy.mode);
            assertTrue(toy.step(kind, false, 450_000_000L));
            assertTrue(toy.y >= 71 && toy.x + toy.size / 2 <= 128);
            assertFalse(toy.step(kind, false, 970_000_000L));
        }
    }

    @Test
    void wheelReversesAndDraggedToysStayInTheCanvas() {
        LatteToy toy = new LatteToy();
        for (int kind = 1; kind <= 5; kind++) {
            toy.start(kind, LatteGesture.FLANK_RIGHT, 1, 0);
            assertTrue(toy.step(kind, false, 0));
            boolean mirror = toy.mirrored();
            assertEquals(kind + 9, toy.strip);
            toy.start(kind, LatteGesture.FLANK_LEFT, -1, 10);
            assertTrue(toy.step(kind, false, 10));
            assertNotEquals(mirror, toy.mirrored());
            assertFalse(toy.step(kind, false, 550_000_010));
            for (int sign : new int[] { -1, 1 }) {
                toy.start(kind, LatteGesture.NAP_LEFT, 0, 0);
                toy.pull(1e6 * sign, -1e5, 1e6 * sign, 1e6, 200_000_000);
                assertTrue(toy.step(kind, true, 200_000_000));
                assertTrue((toy.x - 64) * sign > 30);
                for (int i = 0; i < 74; i++) {
                    assertTrue(toy.step(kind, false, 300_000_000 + i * 10_000_000L));
                    assertTrue(toy.cell >= 0 && toy.cell < 16 && toy.size > 0 && toy.size <= 51);
                    assertTrue(toy.x >= 18 && toy.x <= 110 && toy.y >= 17 && toy.y <= 111);
                    assertTrue(toy.x >= toy.size / 2 && toy.x + toy.size / 2 <= 128);
                    assertTrue(toy.y >= toy.size / 2 && toy.y + toy.size / 2 <= 128);
                }
                assertFalse(toy.step(0, false, 1_040_000_000));
                assertFalse(toy.step(kind, false, 1_050_000_000));
            }
        }
    }
}

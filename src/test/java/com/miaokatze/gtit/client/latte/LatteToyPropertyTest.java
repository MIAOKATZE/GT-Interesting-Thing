// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
                }
                assertFalse(toy.step(0, false, 1_040_000_000));
                assertFalse(toy.step(kind, false, 1_050_000_000));
            }
        }
    }
}

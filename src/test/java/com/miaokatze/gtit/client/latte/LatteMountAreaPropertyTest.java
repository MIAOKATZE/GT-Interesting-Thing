// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

class LatteMountAreaPropertyTest {

    @Property
    void everyDragKeepsTheSameCameraAspectAndBottomEdge(@ForAll @IntRange(min = 44, max = 7680) int w,
        @ForAll @IntRange(min = 80, max = 4320) int h, @ForAll @IntRange(min = -1, max = 1000) int position,
        @ForAll @IntRange(min = 75, max = 125) int size, @ForAll @IntRange(min = 0, max = 4) int grip,
        @ForAll @IntRange(min = -8000, max = 8000) int dx, @ForAll @IntRange(min = -4500, max = 4500) int dy) {
        var start = new LatteMountArea(position, size);
        assertSame(start, start.drag(w, h, grip, 0, 0));
        var moved = start.drag(w, h, grip, dx, dy);
        assertTrue(moved.position() >= -1 && moved.position() <= 1000);
        assertTrue(moved.size() >= 75 && moved.size() <= 125);
        if (grip == 0) assertEquals(size, moved.size());
        var box = moved.frame(w, h);
        assertTrue(box.x() >= 0 && box.x() + box.width() <= w);
        assertTrue(box.y() >= 40);
        assertEquals(h, box.y() + box.height());
        assertEquals(box.width() * 9 / 10, box.height());
    }

    @Test
    void defaultIsBesideTheHotbarAndCustomEdgesSurviveGuiScaleChanges() {
        var initial = LatteMountArea.DEFAULT;
        var narrow = initial.frame(320, 240);
        assertEquals(320 / 2 - 96, narrow.x() + narrow.width());
        var box = initial.frame(640, 360);
        assertEquals(640 / 2 - 96, box.x() + box.width());
        assertEquals(0, box.hit(box.x() + box.width() / 2, box.y() + 1));
        assertEquals(-1, box.hit(box.x() - 1, box.y()));
        assertSame(initial, initial.drag(640, 360, 0, 0, 200));
        var left = initial.drag(640, 360, 0, -900, 0);
        var right = initial.drag(640, 360, 0, 900, 0);
        for (int w : new int[] { 320, 683, 3840 }) {
            assertEquals(
                0,
                left.frame(w, 240)
                    .x());
            var end = right.frame(w, 240);
            assertEquals(w, end.x() + end.width());
        }
        assertNull(initial.frame(43, 80));
        assertNull(initial.frame(44, 79));
    }

    @Test
    void allFourCornersResizeAroundTheOppositeSide() {
        var original = new LatteMountArea(500, 100);
        var box = original.frame(640, 360);
        for (int i = 1; i <= 4; i++) {
            int grip = box.hit(box.handleX(i) + 4, box.handleY(i) + 4);
            assertEquals(i, grip);
            boolean west = i % 2 == 1;
            int outward = west ? -100 : 100;
            var large = original.drag(640, 360, grip, outward, 0);
            assertEquals(125, large.size());
            assertEquals(
                75,
                original.drag(640, 360, grip, -outward, 0)
                    .size());
            var after = large.frame(640, 360);
            if (west) assertEquals(box.x() + box.width(), after.x() + after.width());
            else assertEquals(box.x(), after.x());
        }
    }
}

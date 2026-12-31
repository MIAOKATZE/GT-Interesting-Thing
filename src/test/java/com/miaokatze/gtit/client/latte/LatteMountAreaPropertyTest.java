// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
        @ForAll @IntRange(min = 25, max = 200) int size, @ForAll @IntRange(min = 0, max = 4) int grip,
        @ForAll @IntRange(min = -8000, max = 8000) int dx, @ForAll @IntRange(min = -4500, max = 4500) int dy) {
        var start = new LatteMountArea(position, size);
        assertSame(start, start.drag(w, h, grip, 0, 0));
        var moved = start.drag(w, h, grip, dx, dy);
        assertTrue(moved.position() >= -1 && moved.position() <= 1000);
        assertTrue(moved.size() >= 25 && moved.size() <= 200);
        if (grip == 0) assertEquals(size, moved.size());
        var box = moved.frame(w, h);
        assertTrue(box.x() >= 0 && box.x() + box.width() <= w);
        assertTrue(box.y() >= 55);
        assertEquals(h, box.y() + box.height());
        assertEquals(box.width() * 9 / 10, box.height());
        checkGrips(box);
    }

    @Property
    void tinySquaresStillHaveFourDistinctHandlesAndADraggableCenter(@ForAll @IntRange(min = 3, max = 48) int side) {
        checkGrips(new LatteArea.Rect(17, 30, side, side));
    }

    private static void checkGrips(LatteArea.Rect box) {
        int side = box.handleSize();
        assertTrue(side > 0 && side <= 9);
        assertEquals(0, box.hit(box.x() + box.width() / 2, box.y() + box.height() / 2));
        for (int grip = 1; grip <= 4; grip++) {
            int x = box.handleX(grip), y = box.handleY(grip);
            assertEquals(grip, box.hit(x, y));
            assertEquals(grip, box.hit(x + side - 1, y + side - 1));
            assertEquals(0, box.hit(x + (grip % 2 == 1 ? side : -1), y));
            assertEquals(0, box.hit(x, y + (grip <= 2 ? side : -1)));
        }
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
            int outward = west ? -200 : 200;
            var large = original.drag(640, 360, grip, outward, 0);
            assertEquals(200, large.size());
            assertEquals(
                25,
                original.drag(640, 360, grip, -outward, 0)
                    .size());
            var after = large.frame(640, 360);
            if (west) assertEquals(box.x() + box.width(), after.x() + after.width());
            else assertEquals(box.x(), after.x());
        }
    }
}

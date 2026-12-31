// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Properties;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

class LatteCursorAreaPropertyTest {

    private static final LatteCursorSettings DEFAULT = new LatteCursorSettings(new Properties());

    @Property
    void draggedSquareMatchesLiveCanvasAtThePointer(@ForAll @IntRange(min = 320, max = 3840) int w,
        @ForAll @IntRange(min = 240, max = 2160) int h, @ForAll @IntRange(min = 0, max = 3) int look,
        @ForAll @IntRange(min = 25, max = 200) int size, @ForAll @IntRange(min = 0, max = 4) int grip,
        @ForAll @IntRange(min = -4000, max = 4000) int dx, @ForAll @IntRange(min = -2500, max = 2500) int dy) {
        var start = new LatteCursorArea(new LatteCursorArea.Offset(0, 0), size, look);
        assertSame(start, start.drag(w, h, grip, 0, 0));
        var area = start.drag(w, h, grip, dx, dy);
        var box = area.frame(w, h);
        assertTrue(area.size() >= 25 && area.size() <= 200);
        if (grip == 0) assertEquals(size, area.size());
        assertEquals(box.width(), box.height());
        assertTrue(box.x() >= 0 && box.y() >= 55);
        assertTrue(box.x() + box.width() <= w && box.y() + box.height() <= h);
        assertEquals(0, box.hit(box.x() + box.width() / 2, box.y() + box.height() / 2));
        for (int corner = 1; corner <= 4; corner++) {
            assertEquals(corner, box.hit(box.handleX(corner), box.handleY(corner)));
        }
        var live = new LatteCursorSession();
        var settings = DEFAULT.withCursorArea(area);
        live.step(w, h, w / 2, h / 2, 1, settings, look, false);
        assertEquals(box.width(), live.side, .51);
        assertEquals(box.x() + box.width() / 2, live.centerX, 1);
        assertEquals(box.y() + box.height() / 2, live.centerY, 1);
        for (int x : new int[] { 0, w }) {
            for (int y : new int[] { 0, h }) {
                live.reset();
                live.step(w, h, x, y, 1, settings, look, false);
                assertTrue(live.centerX >= live.side / 2 && live.centerX <= w - live.side / 2);
                assertTrue(live.centerY >= live.side / 2 && live.centerY <= h - live.side / 2);
            }
        }
    }

    @Test
    void allCornersKeepTheOppositeCornerFixedAndReachBothLimits() {
        var start = LatteCursorArea.from(DEFAULT, 1);
        var box = start.frame(960, 540);
        for (int grip = 1; grip <= 4; grip++) {
            boolean west = grip % 2 == 1, north = grip <= 2;
            for (int limit : new int[] { 25, 200 }) {
                int change = limit == 25 ? -500 : 500;
                var resized = start.drag(960, 540, grip, west ? -change : change, north ? -change : change);
                assertEquals(limit, resized.size());
                var after = resized.frame(960, 540);
                assertEquals(box.x() + (west ? box.width() : 0), after.x() + (west ? after.width() : 0));
                assertEquals(box.y() + (north ? box.height() : 0), after.y() + (north ? after.height() : 0));
            }
        }
    }

    @Test
    void oldPresetsOpenAtTheirRealPositionAndBecomeCustomOnlyOnSave() throws IOException {
        for (int position = 0; position < 3; position++) {
            for (int distance = 0; distance < 3; distance++) {
                var old = DEFAULT.with("position", position)
                    .with("distance", distance)
                    .with("size", 125)
                    .with("portraitSize", 83);
                var live = new LatteCursorSession();
                live.step(640, 360, 320, 180, 1, old, 0, false);
                var area = LatteCursorArea.from(old, 0);
                var box = area.frame(640, 360);
                assertEquals(live.centerX, box.x() + box.width() / 2, .55);
                assertEquals(live.centerY, box.y() + box.height() / 2, .55);
                var moved = area.drag(640, 360, 0, -73, 60);
                assertNull(old.offset);
                Properties file = new Properties();
                file.load(
                    new ByteArrayInputStream(
                        old.withCursorArea(moved)
                            .encode()));
                assertFalse(file.containsKey("position") || file.containsKey("distance"));
                var saved = new LatteCursorSettings(file).with("glow", false);
                assertEquals(moved, LatteCursorArea.from(saved, 0));
                live.reset();
                live.step(640, 360, 300, 156, 1, saved, 0, false);
                assertEquals(300 + box.x() + box.width() / 2 - 320 - 73, live.centerX, .1);
                assertEquals(156 + box.y() + box.height() / 2 - 180 + 60, live.centerY, .1);
                var reset = saved.resetCursorArea();
                assertNull(reset.offset);
                assertEquals(area.reset(), LatteCursorArea.from(reset, 0));
                assertEquals(83, reset.portraitSize);
                assertFalse(reset.glow);
            }
        }
    }

    @Test
    void aDistantPerchStillAllowsHerToReachTheToyAndReturn() {
        var moved = LatteCursorArea.from(DEFAULT, 1)
            .drag(640, 360, 0, 150, 100);
        var settings = DEFAULT.withCursorArea(moved)
            .with("toy", 2);
        var live = new LatteCursorSession();
        live.step(640, 360, 320, 180, 1, settings, 1, false);
        double x = live.centerX, y = live.centerY;
        assertTrue(x > 470 && y > 250);
        for (int i = 1; i <= 180; i++) live.step(640, 360, 320, 180, i * 16_000_000L, settings, 1, true);
        assertTrue(Math.hypot(live.centerX - 320, live.centerY - 180) < live.side);
        for (int i = 181; i <= 360; i++) live.step(640, 360, 320, 180, i * 16_000_000L, settings, 1, false);
        assertEquals(x, live.centerX, .1);
        assertEquals(y, live.centerY, .1);
    }
}

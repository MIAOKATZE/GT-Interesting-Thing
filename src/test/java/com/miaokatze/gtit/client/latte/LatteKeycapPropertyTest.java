// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.geom.Path2D;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Inspect the same untextured quads submitted to the game, without a GL context. */
class LatteKeycapPropertyTest implements LatteKeycap.Vertex {

    private final LatteKeycap key = new LatteKeycap(this);
    private int row, count, stamp;
    private double sumY, startX, startY;
    private boolean front, base, onModel;

    @Override
    public void add(double x, double y, int rgb, int alpha) {
        if (!(x >= 1 && x <= 127 && y >= 1 && y <= 127 && alpha >= 0 && alpha <= 255))
            fail("Outside canvas or invalid opacity at " + x + ", " + y);
        if (front) {
            if (x >= 47 && x <= 81 && y < 68) fail("Foreground over face");
            if (LatteGesture.keyboard(row)) {
                double half = onModel ? 18 : 30;
                if (Math.abs(x - 64) < half && y < 108) fail("Foreground over shared key contact");
            } else if ((x >= 30 && x <= 46 || x >= 82 && x <= 98) && y >= 68 && y <= 86) fail("Foreground over tap");
        }
        if (count % 4 == 0) {
            startX = x;
            startY = y;
        }
        if (count % 4 == 2 && startX <= 24 && x >= 104 && startY <= 114 && y >= 114 && alpha == 255) base = true;
        if (rgb == 0x8B4631) {
            stamp++;
            sumY += y;
        }
        count++;
    }

    private void sample(int action, float phase, boolean light, boolean quiet, boolean top) {
        row = action;
        front = top;
        count = stamp = 0;
        sumY = 0;
        base = false;
        key.paint(row, phase, light, quiet, front, !onModel);
        assertEquals(0, count % 4);
    }

    @Test
    void effectsStayInFrameAndQuietRollLeavesNoTrail() {
        for (int action = -1; action <= LatteGesture.PET; action++) {
            for (int i = 0; i <= 140; i++) {
                for (int bits = 0; bits < 8; bits++) {
                    boolean quiet = (bits & 4) != 0;
                    sample(action, i / 140F, (bits & 2) != 0, quiet, (bits & 1) != 0);
                    if (action < 9 || action > 14 && !LatteGesture.keyboard(action) && !LatteGesture.paw(action)
                        || action == 14 && quiet
                        || i == 0
                        || i == 140) assertEquals(0, count);
                }
            }
        }
    }

    @Test
    void modeledKeyHasNoSecondCapOrOverlayAcrossItsPaws() {
        onModel = true;
        for (int action = LatteGesture.KEY; action <= LatteGesture.SHIFT_RIGHT; action++) {
            if (!LatteGesture.keyboard(action)) continue;
            for (int i = 0; i <= 140; i++) {
                float t = i / 140F;
                sample(action, t, true, false, false);
                assertEquals(0, count, "the model owns both the cap and the base");
                sample(action, t, true, true, true);
                assertEquals(0, count);
                sample(action, t, true, false, true);
                assertEquals(t >= LatteGesture.CONTACT && t < 4F / 7, count > 0);
                assertEquals(0, stamp);
                assertFalse(base);
            }
        }
    }

    @Test
    void heldKeysKeepTheirSurfaceButTheImpactFades() {
        LatteGesture g = new LatteGesture();
        for (row = LatteGesture.ENTER; row <= LatteGesture.SHIFT_RIGHT; row++) {
            g.reset();
            assertTrue(g.hold(row, 0));
            assertEquals(row, g.sample(70_000_000));
            assertTrue(g.showImpact(70_000_000));
            assertEquals(0, g.sample(1_000_000_000));
            assertFalse(g.showImpact(1_000_000_000));
            assertEquals(LatteGesture.CONTACT, g.phase);
            count = 0;
            front = true;
            key.paint(row, g.phase, true, false, true, false, false);
            assertEquals(0, count);
            front = false;
            key.paint(row, g.phase, true, false, false, true, false);
            assertTrue(count > 0);
        }
    }

    @Test
    void allPortraitKeysUseTheSameWarmFaceAndBrownInk() {
        Set<Integer> ordinary = palette(LatteGesture.KEY);
        assertTrue(ordinary.contains(0xFFFCEB));
        assertTrue(ordinary.contains(0x8B4631));
        for (int action = LatteGesture.OTHER; action <= LatteGesture.SHIFT_RIGHT; action++) {
            if (LatteGesture.keyboard(action)) assertEquals(ordinary, palette(action));
        }
    }

    private static Set<Integer> palette(int action) {
        Set<Integer> colors = new HashSet<>();
        new LatteKeycap((x, y, rgb, alpha) -> colors.add(rgb))
            .paint(action, LatteGesture.CONTACT, false, false, false, true, false);
        return colors;
    }

    @Test
    void enterOpensAboveTheHandsAndItsArrowFollowsTheRightStemThenPointsLeft() {
        for (int frame = 1; frame <= 3; frame++) {
            float phase = frame / 7F;
            double y = frame == 1 ? 81 : frame == 2 ? 89 : 79.2;
            assertEquals(0, enterAt(phase, 64, y - 10));
            assertEquals(0xFFFCEB, enterAt(phase, 98, y - 10));
            assertEquals(0xFFFCEB, enterAt(phase, 47, y + 8));
            assertEquals(0xFFFCEB, enterAt(phase, 91, y + 8));
            assertEquals(0x8B4631, enterAt(phase, 104, y - 10));
            assertEquals(0x8B4631, enterAt(phase, 104, y + 11));
            assertEquals(0x8B4631, enterAt(phase, 90, y + 11));
            assertEquals(0x8B4631, enterAt(phase, 76, y + 11));
            assertEquals(0x8B4631, enterAt(phase, 83, y + 7));
            assertEquals(0xFFFCEB, enterAt(phase, 76, y + 7));
        }
    }

    /** Inspect the top opaque quad at a point, ignoring the translucent compression tint. */
    private static int enterAt(float phase, double px, double py) {
        class Probe implements LatteKeycap.Vertex {

            final Path2D.Double quad = new Path2D.Double();
            int index, color;

            @Override
            public void add(double x, double y, int rgb, int alpha) {
                if (index++ % 4 == 0) {
                    quad.reset();
                    quad.moveTo(x, y);
                } else quad.lineTo(x, y);
                if (index % 4 == 0 && alpha == 255 && quad.contains(px, py)) color = rgb;
            }
        }
        Probe probe = new Probe();
        new LatteKeycap(probe).paint(LatteGesture.ENTER, phase, false, false, false, true, false);
        return probe.color;
    }

    @Test
    void everyLegendFollowsItsKeyAndReducedMotionHasShorterTravel() {
        for (int action = LatteGesture.KEY; action <= LatteGesture.SHIFT_RIGHT; action++) {
            if (!LatteGesture.keyboard(action)) continue;
            for (boolean quiet : new boolean[] { false, true }) {
                sample(action, 1F / 7, true, quiet, false);
                double resting = sumY / stamp;
                sample(action, 2F / 7, true, quiet, false);
                assertTrue(base);
                double pressed = sumY / stamp;
                if (action == LatteGesture.KEY || action == LatteGesture.OTHER) assertEquals(99, pressed, .6);
                assertEquals(quiet ? 2.5 : 8, pressed - resting, .01);
                sample(action, 3F / 7, true, quiet, false);
                assertTrue(base);
                assertEquals(quiet ? resting : resting - 1.8, sumY / stamp, .01);
            }
        }
    }
}

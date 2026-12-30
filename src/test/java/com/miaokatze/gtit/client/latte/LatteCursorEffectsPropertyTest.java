// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Inspect the cursor's submitted quads without a GL context. */
class LatteCursorEffectsPropertyTest implements LatteCursorEffects.Vertex {

    private final LatteCursorEffects effects = new LatteCursorEffects(this);
    private int row, count;
    private boolean front;
    private double firstX;

    @Override
    public void add(double x, double y, int rgb, int alpha) {
        if (!(x >= 1 && x <= 127 && y >= 1 && y <= 127 && alpha >= 0 && alpha <= 255))
            fail("Outside canvas or invalid opacity at " + x + ", " + y);
        if (front) {
            if (x >= 47 && x <= 81 && y < 68) fail("Foreground over face");
            if (LatteGesture.keyboard(row)) {
                if (count % 4 == 0) firstX = x;
                if (Math.abs(x - 64) < 18 || Math.signum(firstX - 64) != Math.signum(x - 64))
                    fail("Key surface or overlay between the paws");
            } else if ((x >= 30 && x <= 46 || x >= 82 && x <= 98) && y >= 68 && y <= 86) fail("Foreground over tap");
        }
        count++;
    }

    private int sample(int action, float phase, boolean light, boolean quiet, boolean top, boolean impact) {
        row = action;
        front = top;
        count = 0;
        if (LatteCursorEffects.active(row, phase, quiet, front, impact))
            effects.paint(row, phase, light, quiet, front, null);
        assertEquals(0, count % 4);
        return count;
    }

    @Test
    void effectsStayInFrameAndQuietRollLeavesNoTrail() {
        for (int action = -1; action <= LatteGesture.PET; action++) {
            for (int i = 0; i <= 140; i++) {
                for (int bits = 0; bits < 8; bits++) {
                    boolean quiet = (bits & 4) != 0;
                    boolean top = (bits & 1) != 0;
                    int vertices = sample(action, i / 140F, (bits & 2) != 0, quiet, top, true);
                    if (action == LatteGesture.ROLL) {
                        assertEquals(!top && !quiet && i > 0 && i < 140, vertices > 0);
                    } else if (LatteGesture.paw(action)) {
                        assertEquals(i >= 40 && i < 120, vertices > 0);
                    } else if (!LatteGesture.keyboard(action)) assertEquals(0, vertices);
                }
            }
        }
    }

    @Test
    void modeledKeyOnlyAddsSideStreaksDuringContact() {
        for (int action = LatteGesture.KEY; action <= LatteGesture.SHIFT_RIGHT; action++) {
            if (!LatteGesture.keyboard(action)) continue;
            for (int i = 0; i <= 140; i++) {
                float t = i / 140F;
                assertEquals(0, sample(action, t, true, false, false, true), "The model owns the cap and base");
                assertEquals(0, sample(action, t, true, true, true, true));
                assertEquals(0, sample(action, t, true, false, true, false));
                assertEquals(i >= 40 && i < 80, sample(action, t, true, false, true, true) > 0);
            }
        }
    }

    @Test
    void aHeldKeySettlesWhileItsImpactFades() {
        for (int action = LatteGesture.ENTER; action <= LatteGesture.SHIFT_RIGHT; action++) {
            LatteGesture g = new LatteGesture();
            assertTrue(g.hold(action, 0));
            assertEquals(action, g.sample(70_000_000));
            assertTrue(sample(action, g.phase, true, false, true, g.showImpact(70_000_000)) > 0);
            assertEquals(0, g.sample(1_000_000_000));
            assertEquals(LatteGesture.CONTACT, g.phase);
            assertEquals(0, sample(action, g.phase, true, false, true, g.showImpact(1_000_000_000)));
        }
    }
}

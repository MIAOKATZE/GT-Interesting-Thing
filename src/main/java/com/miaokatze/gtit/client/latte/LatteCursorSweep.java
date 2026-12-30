// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static java.lang.Math.*;

/** Integrate a sweep in character space. Packet counts and GUI scale cannot determine a gesture. */
final class LatteCursorSweep {

    private double last, start, fastX, fastY, focusAt;
    private double crossingX, crossingY, axisX, axisY, passAt, firstPass, contactAt;
    private boolean touched, counted;
    private int passes;
    boolean pending;

    void clear() {
        last = start = passAt = firstPass = contactAt = focusAt = -100;
        fastX = fastY = crossingX = crossingY = 0;
        passes = 0;
        touched = counted = pending = false;
    }

    /** All distances are in the same 128-unit projection as the character. */
    boolean sample(double now, double dt, double dx, double dy, double fromX, double fromY, double gap, boolean sense) {
        if (sense && hypot(fromX, fromY) <= 47) contactAt = now;
        double length = hypot(dx, dy);
        if (length < .001) return false;
        double pause = now - last;
        last = now;
        if (sense && length >= .15) {
            across(now, pause, dx / length, dy / length, length, length / dt, fromX, fromY);
        } else if (!sense) {
            passes = 0;
            crossingX = crossingY = 0;
            contactAt = focusAt = -100;
            counted = touched = pending = false;
        }

        // Both distance and sustained speed matter. A slow excursion or
        // two short strokes in opposite directions never add up to a jump.
        boolean fast = length / dt > gap * 23.44;
        if (!fast || pause > .078
            || now - start > .17
            || fastX * dx + fastY * dy < .60 * hypot(fastX, fastY) * length) {
            fastX = fastY = 0;
            start = now - min(dt, .05);
        }
        if (!fast) return false;
        fastX += dx;
        fastY += dy;
        return hypot(fastX, fastY) >= gap;
    }

    // After a vertical stroke through the torso, keep the feet in the same
    // lane for the return stroke. Restore pointer clearance as soon as it stops.
    double focus(double now, double rest) {
        return 1 - smooth(max((now - focusAt - .23) / .153, (rest - .045) / .113));
    }

    void releaseFocus() {
        focusAt = -100;
    }

    private void across(double now, double pause, double ux, double uy, double length, double speed, double fromX,
        double fromY) {
        if (now - passAt > .43 || now - firstPass > 1.03) passes = 0;
        if (pause > .105 || crossingX * ux + crossingY * uy < -.12 * hypot(crossingX, crossingY)) {
            crossingX = crossingY = 0;
            counted = false;
            // A reversal can straddle one stationary sample over the cat.
            touched = now - contactAt <= min(.05, pause);
        }
        if (counted) return;

        // Closest point on the swept segment relative to the torso at the
        // start of this step. Passing a parallel line off the body does not count.
        double along = fromX * ux + fromY * uy;
        double near = max(0, min(length, -along));
        // A reversal can start over the cat at zero speed. Remember the
        // contact, but only the fast part of the stroke earns any distance.
        boolean contact = along + length >= -10 && hypot(fromX + ux * near, fromY + uy * near) <= 47;
        if (contact) touched = true;
        if (speed < 370) return;
        if (contact && abs(uy) > .54) focusAt = now;
        crossingX += ux * length;
        crossingY += uy * length;
        double total = hypot(crossingX, crossingY);
        if (!touched || total < 70 || along + length < 15) return;
        counted = true;
        if (passes > 0 && crossingX * axisX + crossingY * axisY > -.64 * total) passes = 0;
        if (passes == 0) firstPass = now;
        axisX = crossingX / total;
        axisY = crossingY / total;
        passAt = now;
        if (++passes >= 3) pending = true;
    }
}

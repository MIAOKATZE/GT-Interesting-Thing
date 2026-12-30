// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteWeapons.Kind;

/** A companion's trigger discipline. This can only lengthen a weapon's own action time. */
final class LatteCadence {

    private long last;
    private int fired;
    private boolean longBurst;
    private Kind previous;

    // GTSR moved the rapid mode from wheel (2) to clip (0). Follow the installed mode interval.
    static boolean rapid(Kind weapon, int interval) {
        return (weapon == Kind.QLZ || weapon == Kind.CORE) && interval <= 4;
    }

    static int draw(Form training, Kind weapon, int ticks) {
        if (training == Form.SOLDIER || ticks <= 0) return ticks;
        return switch (weapon) {
            case BOW, SHORT, LONG, CROSS -> ticks + (ticks + 1) / 2;
            default -> ticks;
        };
    }

    /** Count only successful discharges. Repeatedly changing targets cannot turn a burst into sustained fire. */
    int afterShot(Form training, Kind weapon, boolean automatic, long now, int wait) {
        if (training == Form.SOLDIER || weapon == Kind.NODE
            || !(weapon.gun() || weapon == Kind.CORE || weapon == Kind.GTMD)) {
            reset();
            return wait;
        }
        if (previous != weapon || now < last || now - last > 40) reset();
        previous = weapon;
        last = now;
        int gap = automatic ? wait : Math.max(12, wait + 4);
        if (++fired < (automatic && longBurst ? 5 : 3)) return gap;
        fired = 0;
        longBurst = !longBurst;
        return gap + 16;
    }

    void reset() {
        previous = null;
        fired = 0;
        longBurst = false;
    }
}

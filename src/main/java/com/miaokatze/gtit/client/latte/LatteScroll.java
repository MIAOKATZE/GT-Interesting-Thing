// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

/** A continuous spool. Multiple native detents change torque, never the pose clock. */
final class LatteScroll {

    private static final long LIFE = 490_000_000L;
    boolean active;
    double show, angle, drive, side, leave, stroke, yaw;
    private double torque, rate, fromShow, fromLeave;
    private long birth, last, advanced;

    void reset() {
        active = false;
        angle = torque = rate = fromShow = fromLeave = show = leave = drive = stroke = side = 0;
    }

    void push(int detents, double heading, long now) {
        if (detents == 0) return;
        if (!sample(now)) {
            birth = advanced = now;
            active = true;
            yaw = IEEEremainder(heading, 360) > 0 ? 23 : -23;
        } else if (now - last > 240_000_000L) {
            fromShow = show;
            fromLeave = leave;
            birth = now;
        }
        last = now;
        int direction = Integer.signum(detents);
        if (torque * direction < 0) torque *= .1;
        double impulse = 1060 + 190 * (abs((double) detents) - 1);
        torque = max(-2100, min(2100, torque + direction * impulse));
    }

    boolean sample(long now) {
        if (!active) return false;
        if (now < advanced || now - last >= LIFE) {
            reset();
            return false;
        }
        // Integrate two coupled dampers exactly, including the zero-speed crossing on reversal.
        double dt = (now - advanced) * 1e-9;
        if (dt > 0) {
            double a = exp(-11 * dt), b = exp(-31 * dt), k = torque * 1.55;
            angle += (rate - k) * (1 - b) / 31 + k * (1 - a) / 11;
            rate = (rate - k) * b + k * a;
            torque *= a;
            advanced = now;
        }
        stroke = angle * PI / 90;
        drive = rate / 1450;
        double come = smooth((now - birth) / 108_000_000D);
        double coast = (now - last) * 1e-9;
        show = (fromShow + come * (1 - fromShow)) * (1 - smooth((coast - .257) / .143));
        leave = fromLeave * (1 - come) + smooth((coast - .24) / .25);
        return true;
    }

    double phase() {
        double cycle = angle / 360;
        return cycle - floor(cycle);
    }

    static double smooth(double value) {
        double t = max(0, min(1, value));
        return t * t * (3 - 2 * t);
    }
}

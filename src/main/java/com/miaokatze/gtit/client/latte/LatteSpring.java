// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/** Exact damped displacement for a constant drive over one sampled interval. */
final class LatteSpring {

    double position;
    private double velocity;

    boolean moving() {
        return Math.abs(position) > .004 || Math.abs(velocity) > .1;
    }

    void clear() {
        position = velocity = 0;
    }

    void step(double drive, double dt, double frequency) {
        if (drive == 0 && position == 0 && velocity == 0) return;
        double a = frequency * .54, b = frequency * .841665;
        double decay = Math.exp(-a * dt), s = Math.sin(b * dt) / b, c = Math.cos(b * dt);
        double d = position - drive;
        position = drive + decay * (d * c + (velocity + a * d) * s);
        velocity = decay * (velocity * c - (frequency * frequency * d + a * velocity) * s);
        if (drive == 0 && !moving()) clear();
    }
}

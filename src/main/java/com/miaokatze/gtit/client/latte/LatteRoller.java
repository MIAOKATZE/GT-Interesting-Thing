// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/** Rotate the ribs and drive both wrists from one continuous wheel angle. */
final class LatteRoller {

    private LatteRoller() {}

    private static void at(float[] p, int i, double x, double y, double z) {
        p[i + 3] = (float) x;
        p[i + 4] = (float) y;
        p[i + 5] = (float) z;
    }

    private static void size(float[] p, int i, double size) {
        p[i + 6] = p[i + 7] = p[i + 8] = (float) size;
    }

    static void apply(LatteJoints rig, float[] p, LatteScroll w) {
        boolean cat = rig.cat;
        int spool = rig.roller, stand = rig.cradle, head = rig.head, chest = rig.chest;
        for (int i : rig.switches) size(p, i, 0);
        double depth = cat ? 46.5 : 35;
        double factor = w.show;
        double lean = w.side * 4.7;
        double beat = Math.sin(2 * w.stroke - .7) * Math.min(1, Math.abs(w.drive));
        double rock = Math.sin(w.stroke - .32) * Math.min(1, Math.abs(w.drive));
        double y0 = 11 + (1 - factor) * 11;
        depth -= 9 * (1 - factor);
        at(p, spool, lean, y0, depth);
        at(p, stand, lean, y0, depth);
        size(p, spool, factor);
        size(p, stand, factor);
        p[spool] = (float) (w.angle % 360);
        p[head] = (float) ((cat ? 5.5 : -3.4) + beat * 2.5);
        p[head + 1] = (float) (lean * 1.8 + rock * 4.8);
        p[head + 2] = (float) (-3.5 * rock - .84 * lean);
        p[head + 3] += (float) (lean * .72 + 1.5 * rock);
        p[head + 4] += (float) (1.4 - 1.3 * beat);
        p[chest + 2] += (float) (-rock * 2.3 - lean * .5);
        for (int i = 0; i < 2; i++) {
            LatteJoints.Side joint = rig.sides[i];
            int s = joint.sign, a = joint.arm, e = joint.wrist, h = joint.paw;
            double turn = w.stroke + (i == 0 ? 0 : Math.PI);
            double arc = .50 * Math.sin(turn);
            double lifted = Math.max(0, -Math.cos(turn));
            double swing = 13.6 * Math.sin(arc);
            double x = lean + s * (6.22 + 1.2 * lifted);
            double y = 11 + 13.65 * Math.cos(arc) + lifted * (4.5 + 2.2 * Math.abs(w.drive));
            double z = depth + swing;
            p[joint.ear + 2] += (float) (s * (3 * beat - 4 * lifted));
            p[a + 3] += (float) (.65 * lean);
            p[a + 4] += (float) (lifted * 1.5 - beat);
            p[a + 5] += (float) (.32 * swing);
            // The elbow stays outside the coat and drops as the paw comes back.
            double ax = p[a + 3], ay = p[a + 4], az = p[a + 5];
            if (cat) {
                at(p, e, .73 * ax + .27 * x + s, .65 * ay + .35 * y - 3.1, .73 * az + .27 * z);
                at(p, joint.cuff, .34 * ax + .66 * x, .3 * ay + .7 * y - 1.4, .34 * az + .66 * z);
            } else {
                double dx = x - ax, dy = y - ay, dz = z - az;
                double d = Math.max(.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
                double span = Math.min(24.8, d);
                double elbow = Math.sqrt(Math.max(0, 12.5 * 12.5 - .25 * span * span));
                double bx = s * .47, by = -.9, bz = -.18;
                double dot = (bx * dx + by * dy + bz * dz) / (d * d);
                bx -= dx * dot;
                by -= dy * dot;
                bz -= dz * dot;
                double k = elbow / Math.max(.01, Math.sqrt(bx * bx + by * by + bz * bz));
                x = ax + dx * span / d;
                y = ay + dy * span / d;
                z = az + dz * span / d;
                at(p, e, .5 * (ax + x) + k * bx, .5 * (ay + y) + k * by, .5 * (az + z) + k * bz);
            }
            at(p, h, x, y, z);
            p[h] = (float) (arc * 41 + 7 * lifted);
            p[h + 2] = (float) (s * (3 + 7 * lifted));
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import com.miaokatze.gtit.client.latte.LatteJoints.Side;

/**
 * Complete the articulated screen rig after the shared parent-first LTV transform.
 * Matrices use the same row-major, three-by-four layout as LatteMotion.
 */
final class LatteSkeleton {

    private final LatteJoints rig;

    LatteSkeleton(LatteJoints rig) {
        this.rig = rig;
    }

    void solve(float[] m, boolean moving, boolean chain, boolean ground, double lift) {
        for (Side side : rig.sides) {
            join(m, side.arm, side.wrist, rig.cat ? 15 : 12);
            join(m, side.hip, side.knee, rig.cat ? 15 : 14);
            if (rig.cat) {
                join(m, side.wrist, side.cuff, 15);
                join(m, side.cuff, side.paw, 15);
                join(m, side.knee, side.heel, 15);
                join(m, side.heel, side.foot, 15);
            } else join(m, side.wrist, side.paw, 14);
        }
        if (chain) {
            // Independent interpolation of adjacent links would pull the
            // tail through the hip in a turn. Transport its tip instead.
            float length = rig.cat ? 12 : 5;
            for (int k = 1; k < rig.tail.length; k++) {
                int a = matrix(rig.tail[k - 1]), b = matrix(rig.tail[k]);
                for (int j = 0; j < 12; j += 4) m[b + j + 3] = m[a + j + 3] + length * m[a + j + 1];
            }
        }
        if (moving || ground) {
            double sole = Double.MAX_VALUE;
            for (Side side : rig.sides) {
                sole = Math.min(sole, bottom(m, side.foot));
                sole = Math.min(sole, bottom(m, side.paw));
                if (!rig.cat) {
                    sole = Math.min(sole, bottom(m, side.knee));
                    sole = Math.min(sole, bottom(m, side.wrist));
                }
            }
            // Flight replaces the authored vertical arc. A running step only
            // needs a lower bound, leaving its suspension phase intact.
            if (ground || sole < 0) {
                float dy = (float) (lift - sole);
                for (int i = 7; i < m.length; i += 12) m[i] += dy;
            }
        }
        gather(m);
    }

    private void gather(float[] m) {
        double waist = m[matrix(rig.spine) + 7];
        if (waist <= 0 || waist >= 14) return;
        double floor = 0;
        for (int j : rig.hem) floor = Math.min(floor, bottom(m, j));
        if (floor >= 0) return;
        float scale = (float) (waist / (waist - floor));
        for (int j : rig.hem) {
            int i = matrix(j);
            for (int y = i + 4; y < i + 7; y++) m[y] *= scale;
            m[i + 7] = (float) (waist + (m[i + 7] - waist) * scale);
        }
    }

    private static int matrix(int joint) {
        return joint / 9 * 12;
    }

    private double bottom(float[] m, int joint) {
        int i = matrix(joint), b = joint / 9 * 6;
        double y = m[i + 7];
        for (int a = 0; a < 3; a++) {
            double d = m[i + 4 + a];
            y += d * rig.bounds[b + a] - Math.abs(d) * rig.bounds[b + a + 3];
        }
        return y;
    }

    private static float length(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    // Preserve the authored thickness and twist while pointing the local
    // Y axis exactly at the next joint. No gap can open between two links.
    private static void join(float[] m, int start, int end, float length) {
        int i = matrix(start), j = matrix(end);
        float x = (m[j + 3] - m[i + 3]) / length;
        float y = (m[j + 7] - m[i + 7]) / length;
        float z = (m[j + 11] - m[i + 11]) / length;
        if (Math.abs(x - m[i + 1]) + Math.abs(y - m[i + 5]) + Math.abs(z - m[i + 9]) < .0004F) return;
        float d = length(x, y, z);
        if (d < .000001F) return;
        m[i + 1] = x;
        m[i + 5] = y;
        m[i + 9] = z;
        x /= d;
        y /= d;
        z /= d;
        float u = m[i], v = m[i + 4], w = m[i + 8], width = length(u, v, w);
        float depth = length(m[i + 2], m[i + 6], m[i + 10]);
        float dot = u * x + v * y + w * z;
        u -= x * dot;
        v -= y * dot;
        w -= z * dot;
        d = length(u, v, w);
        if (d < .0001F) {
            u = y * m[i + 10] - z * m[i + 6];
            v = z * m[i + 2] - x * m[i + 10];
            w = x * m[i + 6] - y * m[i + 2];
            d = length(u, v, w);
            if (d < .0001F) return;
        }
        u /= d;
        v /= d;
        w /= d;
        m[i] = width * u;
        m[i + 4] = width * v;
        m[i + 8] = width * w;
        m[i + 2] = (v * z - w * y) * depth;
        m[i + 6] = (w * x - u * z) * depth;
        m[i + 10] = (u * y - v * x) * depth;
    }
}

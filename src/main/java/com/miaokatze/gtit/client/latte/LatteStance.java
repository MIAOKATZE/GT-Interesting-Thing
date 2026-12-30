// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/** A standing attack shifts the pelvis between two fixed soles. Locomotion retains its own foot contacts. */
final class LatteStance {

    private final Leg right, left;
    private final int body, hips, legs;
    private final double span;

    LatteStance(LatteRig rig) {
        LatteRig.Bone[] bones = rig.bones;
        Leg r = null, l = null;
        for (int i = 0; i < bones.length; i++) {
            LatteRig.Bone foot = bones[i];
            if (foot.mask != 0 || foot.rest[1] < .5 || Math.abs(foot.rest[0]) < .25 || !touchesFloor(foot.mesh))
                continue;
            int knee = foot.parent;
            if (knee < 0) continue;
            int thigh = bones[knee].parent;
            if (thigh < 0 || bones[thigh].parent < 0) continue;
            if (!vertical(bones[thigh].rest, bones[knee].rest) || !vertical(bones[knee].rest, foot.rest)) continue;
            if (foot.rest[0] < 0) r = new Leg(bones, thigh, knee, i);
            else l = new Leg(bones, thigh, knee, i);
        }

        // Body has separate upper and lower branches. The centred leg fork can undo the skirt's yaw
        // only when both pivots share an axis. Leave unrecognised or older non-biped rigs untouched.
        int fork = r != null && l != null && r.parent == l.parent ? r.parent : -1;
        int waist = fork < 0 ? -1 : bones[fork].parent;
        int trunk = waist < 0 ? -1 : bones[waist].parent;
        int arm = rig.palm;
        while (arm >= 0 && bones[arm].parent != trunk) arm = bones[arm].parent;
        boolean valid = trunk >= 0 && arm >= 0
            && arm != waist
            && bones[waist].rest[0] == bones[fork].rest[0]
            && bones[waist].rest[2] == bones[fork].rest[2];
        body = valid ? trunk * 9 : -1;
        hips = waist * 9;
        legs = fork * 9;
        right = r;
        left = l;
        span = valid ? Math.min(r.upper + r.lower, l.upper + l.lower) : 0;
    }

    static boolean touchesFloor(float[] mesh) {
        for (int face = 0; face < mesh.length; face += LatteRig.FACE) {
            for (int y = face + 4; y < face + LatteRig.FACE; y += 5) {
                if (Math.abs(mesh[y]) < .05) return true;
            }
        }
        return false;
    }

    private static boolean vertical(float[] high, float[] low) {
        // The kitten's knee has a slight lateral offset. Rotating about X preserves it.
        return high[1] - low[1] > 1 && high[2] == low[2] && Math.abs(high[0] - low[0]) < .25;
    }

    /** Add exactly once to a fresh upright sample. Distances are mesh units, yaw is in degrees. */
    void plant(float[] channels, double drop, double advance, double hipYaw, double step) {
        if (body < 0 || !Double.isFinite(drop)
            || !Double.isFinite(advance)
            || !Double.isFinite(hipYaw)
            || !Double.isFinite(step)) return;
        drop = Math.min(span * .46, Math.max(0, drop));
        double reach = Math.sqrt(drop * (2 * span - drop));
        // Open the stance once on entry. The lead foot steps first, both heels stay put through a combo.
        double lead = LatteScroll.smooth(step / .57);
        double rear = LatteScroll.smooth((step - .48) / .52);
        double front = span * .27 * lead;
        double back = span * .19 * rear;
        reach = Math.max(reach, (front + back) * .5);
        drop = Math.max(drop, span - Math.sqrt(span * span - reach * reach));
        advance = Math.max(front - reach, Math.min(reach - back, advance));
        hipYaw = Math.max(-16, Math.min(16, hipYaw));
        channels[body + 4] -= (float) drop;
        channels[body + 5] += (float) advance;
        channels[hips + 1] += (float) hipYaw;
        channels[legs + 1] -= (float) hipYaw;
        right.bend(channels, drop + 1.85 * rear * (1 - rear), advance + back);
        left.bend(channels, drop + 2.4 * lead * (1 - lead), advance - front);
    }

    private static final class Leg {

        final int parent, thigh, knee, foot, instep;
        final double upper, lower;

        Leg(LatteRig.Bone[] bones, int thigh, int knee, int foot) {
            parent = bones[thigh].parent;
            this.thigh = thigh * 9;
            this.knee = knee * 9;
            this.foot = foot * 9;
            float[] ankle = bones[foot].rest;
            upper = (double) bones[thigh].rest[1] - bones[knee].rest[1];
            lower = (double) bones[knee].rest[1] - ankle[1];
            // Some boots have an independent upper attached directly to the shin at the ankle pivot.
            int extra = -1;
            for (int i = knee + 1; i < bones.length; i++) {
                if (i == foot || bones[i].parent != knee || bones[i].mask != 0) continue;
                float[] p = bones[i].rest;
                if (p[0] == ankle[0] && p[1] == ankle[1] && p[2] == ankle[2]) extra = i * 9;
            }
            instep = extra;
        }

        void bend(float[] channels, double drop, double advance) {
            double height = upper + lower - drop;
            double slack = drop * (2 * (upper + lower) - drop) - advance * advance;
            // The half-angle form is stable near a straight knee. Positive knee flexion points it forward.
            double b = 2 * Math.asin(Math.sqrt(Math.max(0, Math.min(1, slack / (4 * upper * lower)))));
            double a = Math.atan2(advance, height) - Math.atan2(lower * Math.sin(b), upper + lower * Math.cos(b));
            channels[thigh] += (float) Math.toDegrees(a);
            channels[knee] += (float) Math.toDegrees(b);
            float level = (float) -Math.toDegrees(a + b);
            channels[foot] += level;
            if (instep >= 0) channels[instep] += level;
        }
    }
}

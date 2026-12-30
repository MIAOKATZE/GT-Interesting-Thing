// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/** World rigs have different bind angles, sleeve hierarchies and reach. Keep both links rigid. */
final class LatteArm {

    final int socket, torso;
    final double shoulderHeight;
    private final int shoulder, elbow, wrist, side;
    private final float[] root, middle, palm;
    private final float[] previous = new float[9];
    private final double upper, fore;

    /** Only the carrying hand is tagged. The other has a mirrored, empty locator on the arm subtree. */
    static LatteArm find(LatteRig rig, int side) {
        if (rig.palm < 0) return null;
        float[] right = rig.bones[rig.palm].rest;
        for (int i = 0; i < rig.bones.length; i++) {
            LatteRig.Bone bone = rig.bones[i];
            if (side < 0 ? i != rig.palm
                : bone.modifier != 4 || bone.mesh.length != 0
                    || Math.abs(bone.rest[0] + right[0]) >= .25
                    || Math.abs(bone.rest[1] - right[1]) >= .1
                    || Math.abs(bone.rest[2] - right[2]) >= .1)
                continue;
            if (bone.parent < 0) continue;
            int elbow = rig.bones[bone.parent].parent;
            if (elbow < 0 || rig.bones[elbow].parent < 0) continue;
            LatteArm arm = new LatteArm(rig, i, side);
            if (arm.upper > .1 && arm.fore > .1) return arm;
        }
        return null;
    }

    private LatteArm(LatteRig rig, int socket, int side) {
        this.socket = socket;
        this.side = side;
        wrist = rig.bones[socket].parent;
        elbow = rig.bones[wrist].parent;
        shoulder = rig.bones[elbow].parent;
        int arms = rig.bones[shoulder].parent;
        torso = arms < 0 ? -1 : rig.bones[arms].parent;
        root = rig.bones[shoulder].rest;
        shoulderHeight = torso < 0 ? 0 : root[1] - rig.bones[torso].rest[1];
        middle = rig.bones[elbow].rest;
        palm = rig.bones[socket].rest;
        upper = distance(root, middle);
        fore = distance(middle, palm);
    }

    private static double distance(float[] a, float[] b) {
        return length(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
    }

    private static double length(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Keep only the three joint rotations. A change of grip must never freeze a walking character's legs. */
    void remember(float[] pose) {
        System.arraycopy(pose, shoulder * 9, previous, 0, 3);
        System.arraycopy(pose, elbow * 9, previous, 3, 3);
        System.arraycopy(pose, wrist * 9, previous, 6, 3);
    }

    void settle(float[] pose, double weight) {
        for (int i = 0; i < previous.length; i++) {
            int offset = (i < 3 ? shoulder : i < 6 ? elbow : wrist) * 9 + i % 3;
            pose[offset] += (float) (weight * LatteStride.delta(pose[offset], previous[i]));
        }
    }

    double span() {
        return upper + fore;
    }

    // Like the player sleeve, let the shoulder protract before lengthening the sleeve. The
    // hand stays its original size. The free arm must never push the receiver back through the chest.
    void grip(float[] pose, double x, double y, double z) {
        double dx = x - root[0], dz = z - root[2], distance = length(dx, y, dz);
        double reach = span() - .02;
        if (distance > reach) {
            double slide = Math.min(distance - reach, upper * .27);
            double offset = slide / distance;
            pose[shoulder * 9 + 3] += (float) (dx * offset);
            pose[shoulder * 9 + 4] += (float) (y * offset);
            pose[shoulder * 9 + 5] += (float) (dz * offset);
            double stretch = Math.min(1.31, (distance - slide) / reach);
            for (int axis = 6; axis < 9; axis++) {
                pose[shoulder * 9 + axis] *= (float) stretch;
                pose[wrist * 9 + axis] /= (float) stretch;
            }
            double ratio = (1 - offset) / stretch;
            x = root[0] + dx * ratio;
            y *= ratio;
            z = root[2] + dz * ratio;
        }
        reach(pose, x, y, z, 1);
    }

    /** Target in chest space, y measured from the shoulder. The elbow bends down and out. */
    void reach(float[] pose, double x, double y, double z, double weight) {
        reach(pose, x, y, z, weight, 0);
    }

    /** At full draw the string elbow follows the arrow back past the shoulder, instead of hanging down. */
    void reach(float[] pose, double x, double y, double z, double weight, double draw) {
        if (weight <= 0) return;
        x -= root[0];
        z -= root[2];
        double d = length(x, y, z);
        if (!(d > .001)) return;
        x /= d;
        y /= d;
        z /= d;
        d = Math.max(Math.abs(upper - fore) + .01, Math.min(upper + fore - .01, d));
        double along = (upper * upper + d * d - fore * fore) / (2 * d);
        double out = side * (.78 + .72 * draw), up = 1.18 * draw - 1;
        double dot = out * x + up * y - .16 * z;
        double px = out - x * dot, py = up - y * dot, pz = -.16 - z * dot;
        double lift = Math.sqrt(Math.max(0, upper * upper - along * along)) / Math.max(.001, length(px, py, pz));
        double ex = x * along + px * lift, ey = y * along + py * lift, ez = z * along + pz * lift;
        turn(pose, shoulder, root, middle, upper, ex, ey, ez, weight);
        // Express the forearm in its parent's rotated frame.
        double dx = x * d - ex, dy = y * d - ey, dz = z * d - ez;
        turn(
            pose,
            elbow,
            middle,
            palm,
            fore,
            xx * dx + yx * dy + zx * dz,
            xy * dx + yy * dy + zy * dz,
            xz * dx + yz * dy + zz * dz,
            weight);
        for (int i = 0; i < 3; i++) pose[wrist * 9 + i] *= (float) (1 - weight);
    }

    private double xx, xy, xz, yx, yy, yz, zx, zy, zz;

    /** Shortest rotation between two segment directions, decomposed in LatteMotion's local ZYX order. */
    private void turn(float[] pose, int joint, float[] a, float[] b, double span, double x, double y, double z,
        double weight) {
        double u = (b[0] - a[0]) / span, v = (b[1] - a[1]) / span, w = (b[2] - a[2]) / span;
        x /= span;
        y /= span;
        z /= span;
        double i = v * z - w * y, j = w * x - u * z, k = u * y - v * x;
        double t = 1 / Math.max(.00001, 1 + u * x + v * y + w * z);
        xx = 1 - (j * j + k * k) * t;
        xy = i * j * t - k;
        xz = i * k * t + j;
        yx = i * j * t + k;
        yy = 1 - (i * i + k * k) * t;
        yz = j * k * t - i;
        zx = i * k * t - j;
        zy = j * k * t + i;
        zz = 1 - (i * i + j * j) * t;
        int at = joint * 9;
        blend(pose, at, Math.atan2(zy, zz), a[3], weight);
        blend(pose, at + 1, Math.atan2(-zx, Math.sqrt(xx * xx + yx * yx)), a[4], weight);
        blend(pose, at + 2, Math.atan2(yx, xx), a[5], weight);
    }

    private static void blend(float[] pose, int channel, double radians, float rest, double weight) {
        pose[channel] += (float) (weight * LatteStride.delta(pose[channel], Math.toDegrees(radians) - rest));
    }
}

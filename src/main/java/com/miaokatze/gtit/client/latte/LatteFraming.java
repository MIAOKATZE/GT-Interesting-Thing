// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static java.lang.Math.*;

/** Camera-space bounds and the actual projected shadow of each joint. */
final class LatteFraming {

    private static final LatteProjection.Lens ORBIT = new LatteProjection.Lens(0, 17, 128 / 1.79F, 102);
    private static final LatteProjection.Lens WHEEL = new LatteProjection.Lens(0, 23, 128 / 1.79F, 102);
    private static final double BORDER = 3;
    private final LatteJoints rig;
    private final float[] pad = new float[2];
    private double left, top, right, bottom;
    private double scale, dx, dy;
    private LatteProjection.Lens current, source, target;
    private long cut;
    static final int STRIDE = 7;
    final float[] shadows;
    int count;

    LatteFraming(LatteJoints rig) {
        this.rig = rig;
        shadows = new float[rig.material.length * STRIDE];
    }

    LatteProjection.Lens camera(LatteProjection view, LatteActorPose.Frame frame, double dt) {
        boolean strike = LatteGesture.keyboard(frame.row) || LatteGesture.paw(frame.row);
        LatteProjection.Lens next = strike ? view.views[frame.row]
            : frame.row == LatteGesture.ROLL && frame.scroll.active ? WHEEL : ORBIT;
        if (dt < 0 || current == null) return current = target = next;
        if (target != next) {
            source = current;
            target = next;
            cut = frame.now - min(11_111_111L, round(dt * 1e9));
        }
        if (current == target) return target;
        if (source.scale == target.scale && source.base == target.base && source.sinPitch == target.sinPitch)
            return current = target;
        // Reuse the shot actually on screen when a chord interrupts the
        // approach. Never let a camera transition delay the contact pose.
        double t = (frame.now - cut) * 1e-9;
        if (strike && frame.phase >= LatteGesture.CONTACT) return current = target;
        if (strike) t /= LatteGesture.paw(frame.row) ? .028 : .045;
        else t /= target == ORBIT ? .100 : .034;
        if (t >= 1) return current = target;
        double w = target == ORBIT ? smooth(t) : t * (2 - t);
        double pitch = source.camera.pitchDegrees + w * (target.camera.pitchDegrees - source.camera.pitchDegrees);
        double size = source.scale + w * (target.scale - source.scale);
        double base = source.base + w * (target.base - source.base);
        return current = new LatteProjection.Lens(target.yaw, (float) pitch, (float) (128 / size), (float) base);
    }

    void fit(LatteMotion motion, LatteProjection.Lens lens, LatteActorPose.Frame frame, double heading, double dt) {
        float[] m = motion.transforms;
        boolean key = LatteGesture.keyboard(frame.row);
        boolean strike = key || LatteGesture.paw(frame.row);
        // Move the camera around the assembled skeleton. Adding the orbit
        // to root Euler angles would also roll the horizon during a dive.
        double angle = toRadians(heading - lens.yaw), c = cos(angle), s = sin(angle);
        double grow = key ? .53 + .47 * smooth((frame.phase * 28 - 1.75) / 5.42) : 1;
        left = top = Double.POSITIVE_INFINITY;
        right = bottom = Double.NEGATIVE_INFINITY;
        count = 0;
        for (int bone = 0; bone < motion.visible.length; bone++) {
            if (!motion.visible[bone]) continue;
            int i = bone * 12;
            if (key && rig.material[bone] == 10) {
                if (grow < 1) for (int j = i; j < i + 12; j++) m[j] *= (float) grow;
            } else if (angle != 0) {
                for (int j = i; j < i + 4; j++) {
                    float x = m[j], z = m[j + 8];
                    m[j] = (float) (c * x + s * z);
                    m[j + 8] = (float) (c * z - s * x);
                }
            }
            int b = bone * 6;
            if (rig.bounds[b + 3] + rig.bounds[b + 4] + rig.bounds[b + 5] != 0) measure(m, i, lens, b);
        }
        if (right <= left || bottom <= top) return;

        // Use the exact authored key/paw camera at contact. Its sockets are
        // shared with the click forecast and the spark and toy placement.
        boolean planted = strike && frame.phase >= LatteGesture.CONTACT;
        double size = lens.scale;
        if (!planted) {
            size = min(size, (128 - 2 * BORDER) / max(right - left, bottom - top));
            if (rig.cat) size = min(size, 72 / max(-left, right));
            if (dt >= 0 && scale > 0 && !strike && current == target)
                size = min(size, scale + max(0, size - scale) * -expm1(-dt * 14));
        }
        scale = size;
        double ratio = scale / lens.scale;
        double shiftX = 0, shiftY = 0;
        LatteCursorPath path = frame.path;
        if (frame.row == LatteGesture.DRAG && path.bat != 0 && !frame.quiet) {
            int wrist = rig.sides[path.bat > 0 ? 1 : 0].paw / 9 * 12;
            double down = rig.cat ? -4.45 : -4.045;
            lens.project(point(m, wrist, down), point(m, wrist + 4, down), point(m, wrist + 8, down), pad);
            double x = (frame.mirror ? -path.tetherX : path.tetherX) - (pad[0] - 64) * ratio;
            double y = path.tetherY + 64 - lens.base - (pad[1] - lens.base) * ratio;
            double weight = smooth((abs(path.bat) - .17) / .72) * (1 - path.chaseRun) / max(1, hypot(x, y) / 11);
            shiftX = x * weight;
            shiftY = y * weight;
        }
        if (dt >= 0 && !strike) {
            double fade = exp(-dt * (frame.row == LatteGesture.DRAG ? 55 : 29));
            shiftX += (dx - shiftX) * fade;
            shiftY += (dy - shiftY) * fade;
        }
        dx = planted ? 0 : max(BORDER - left * scale - 64, min(64 - BORDER - right * scale, shiftX));
        dy = planted ? 0
            : max(BORDER - top * scale - lens.base, min(128 - BORDER - bottom * scale - lens.base, shiftY));
        for (int j = 0; j < count; j += STRIDE) {
            shadows[j] = (float) (64 + dx + scale * shadows[j]);
            shadows[j + 1] = (float) (lens.base + dy + scale * shadows[j + 1]);
            for (int k = j + 2; k <= j + 4; k++) shadows[k] *= (float) scale;
        }
        if (dx == 0 && dy == 0 && ratio == 1) return;
        float tx = (float) (lens.cosYaw * dx / lens.scale);
        float ty = (float) (-dy / (lens.cosPitch * lens.scale));
        float tz = (float) (lens.sinYaw * dx / lens.scale);
        for (int i = 0; i < m.length; i += 12) {
            if (ratio != 1) for (int j = i; j < i + 12; j++) m[j] *= (float) ratio;
            m[i + 3] += tx;
            m[i + 7] += ty;
            m[i + 11] += tz;
        }
    }

    private static float point(float[] m, int i, double down) {
        return (float) (m[i + 3] + m[i + 1] * down + m[i + 2] * 3);
    }

    private void measure(float[] m, int i, LatteProjection.Lens lens, int b) {
        float[] box = rig.bounds;
        double x = lens.cosYaw * m[i + 3] + lens.sinYaw * m[i + 11];
        double z = lens.cosYaw * m[i + 11] - lens.sinYaw * m[i + 3], y = m[i + 7];
        double width = 0, height = 0, floor = 0, xx = 0, zz = 0, xz = 0;
        for (int j = 0; j < 3; j++) {
            double u = lens.cosYaw * m[i + j] + lens.sinYaw * m[i + 8 + j];
            double v = lens.cosYaw * m[i + 8 + j] - lens.sinYaw * m[i + j];
            double h = m[i + 4 + j];
            x += box[b + j] * u;
            z += box[b + j] * v;
            y += box[b + j] * h;
            u *= box[b + 3 + j];
            v *= box[b + 3 + j];
            h *= box[b + 3 + j];
            width += abs(u);
            height += abs(lens.sinPitch * v - lens.cosPitch * h);
            floor += abs(h);
            xx += u * u;
            zz += v * v;
            xz += u * v;
        }
        left = min(left, x - width);
        right = max(right, x + width);
        double center = z * lens.sinPitch - y * lens.cosPitch;
        top = min(top, center - height);
        bottom = max(bottom, center + height);
        // Project the ellipsoid inside the oriented box onto the floor.
        // Its covariance changes continuously, even as a long paw turns through 90 degrees.
        double lift = max(0, y - floor), span = sqrt(max(xx, zz));
        double body = smooth((span - 2) / 6), contact = 1 - smooth(lift / 9);
        double ambient = .145 * body * exp(-.038 * lift);
        double near = (rig.material[i / 12] == 10 ? .30 : .21) * contact * smooth((span - .6) / 2.4);
        if (max(ambient, near) < .004) return;
        double blur = 3.1 + .88 * body + .102 * lift;
        double rx = sqrt(3.24 * xx + blur * blur);
        double shear = 3.096 * lens.sinPitch * xz / rx;
        double ry = sqrt(max(0, 2.9584 * lens.sinPitch * lens.sinPitch * zz - shear * shear) + blur * blur);
        shadows[count++] = (float) (x + .095 * lift);
        shadows[count++] = (float) (lens.sinPitch * z + .82 + .72 * contact);
        shadows[count++] = (float) rx;
        shadows[count++] = (float) shear;
        shadows[count++] = (float) ry;
        shadows[count++] = (float) ambient;
        shadows[count++] = (float) near;
    }
}

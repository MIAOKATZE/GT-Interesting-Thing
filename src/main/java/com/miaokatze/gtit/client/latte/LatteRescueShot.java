// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.miaokatzecore.api.camera.CameraBasis;
import com.miaokatze.miaokatzecore.api.camera.CameraPose;
import com.miaokatze.miaokatzecore.api.camera.CameraRay;
import com.miaokatze.miaokatzecore.api.camera.OrthographicProjection;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

/** Feet of the player and her companion, in world coordinates. One shoulder is chosen for the entire arrival. */
@Desugar
record LatteRescueShot(double x, double y, double z, double sx, double sy, double sz) {

    @FunctionalInterface
    interface Visibility {

        boolean clear(CameraRay ray, double x, double y, double z);
    }

    boolean separated() {
        double d2 = (sx - x) * (sx - x) + (sz - z) * (sz - z);
        // In tight quarters or with a stale pre-teleport sample, keep the normal view.
        return d2 >= 1.5 * 1.5 && d2 <= 25 && Math.abs(sy - y) <= 1.5;
    }

    double bearing() {
        return Math.toDegrees(Math.atan2(x - sx, sz - z));
    }

    int chooseSide(double companionHeight, Visibility sight) {
        if (!separated()) return 0;
        if (open(1, companionHeight, sight)) return 1;
        return open(-1, companionHeight, sight) ? -1 : 0;
    }

    private boolean open(int side, double companionHeight, Visibility sight) {
        // Check both sight lines and the landing point before asking Core for a lease.
        // Orthographic sightlines through a world point are independent of the viewport aspect.
        for (int key = 0; key <= 2; key++) {
            var view = frame(16, 9, bearing(), side, key * .5);
            var basis = new CameraBasis(view.pose);
            if (!visible(sight, view, basis, x, y + 1.55, z)
                || !visible(sight, view, basis, sx, sy + companionHeight * .75, sz)
                || !visible(sight, view, basis, (x + sx) * .5, (y + sy) * .5 + 1.1, (z + sz) * .5)) return false;
        }
        return true;
    }

    private static boolean visible(Visibility sight, WorldCameras.View view, CameraBasis basis, double x, double y,
        double z) {
        var point = basis.project(view.projection, x, y, z);
        return sight.clear(basis.ray(view.projection, point.ndcX(), point.ndcY()), x, y, z);
    }

    WorldCameras.View frame(int width, int height, double bearing, int side, double t) {
        // Follow the descent into a low angle. The camera returns to a wider view before the release.
        double arc = Math.sin(Math.PI * t);
        double arrival = LatteTotem.ease(t * LatteCamera.END / 8);
        double rise = LatteTotem.ease((t * LatteCamera.END - 17) / 8);
        double kneeling = arrival * (1 - rise);
        double ease = t * t * (3 - 2 * t);
        double distance = Math.hypot(sx - x, sz - z);
        double span = Math.max(3.50 - .33 * arc - .32 * kneeling + Math.abs(sy - y), (distance + 1.9) * height / width);
        CameraPose pose = new CameraPose(
            (x + sx) * .5,
            (y + sy) * .5 + 1.08 + .24 * (1 - arrival) - .14 * kneeling,
            (z + sz) * .5,
            bearing + side * (115 + 14 * arc + 3 * ease),
            9 - 8 * kneeling - 3 * rise);
        OrthographicProjection projection = new OrthographicProjection(
            span * width / height / 2,
            span / 2,
            3,
            .05,
            224);
        return new WorldCameras.View(pose, projection, true);
    }
}

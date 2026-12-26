// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

/** One event, one toy. The pivot stays in the local 128-pixel square, independent of GUI scale. */
final class LatteToy {

    private static final long UNRELEASED = Long.MAX_VALUE;

    // Left and right pads at contact. Keep the ring on the floor as the wrist recoils.
    private final float[] left = new float[2], right = new float[2];
    private int kind, origin, side;
    private long start, launch;
    private boolean wheel, pinned, pulled;
    private double charge, pullX, pullY;
    int strip, cell;
    double x, y, size;

    void clear() {
        kind = origin = 0;
        pinned = pulled = false;
        size = 0;
    }

    void start(int choice, int row, int turn, long now) {
        clear();
        origin = row;
        kind = LatteGesture.paw(row) || row == LatteGesture.SPACE || row == LatteGesture.PAT ? choice : 0;
        start = now;
        wheel = turn != 0;
        boolean rightward = LatteGesture.right(row) || row == LatteGesture.SPACE || row == LatteGesture.PAT;
        side = wheel ? Integer.signum(turn) : rightward ? 1 : -1;
        launch = wheel ? now : UNRELEASED;
        charge = wheel ? .65 : row == LatteGesture.SPACE || row == LatteGesture.FLANKS ? 1.2 : .52;
    }

    void contact(int row, double phase, LatteProjection projection, LatteMotion pose) {
        if (pinned || row != origin || phase < LatteGesture.CONTACT) return;
        if (!LatteGesture.paw(row) && row != LatteGesture.PAT) return;
        pinned = projection.pad(0, row, pose, left) && projection.pad(1, row, pose, right);
    }

    float[] pad(int sign) {
        return pinned ? sign < 0 ? left : right : null;
    }

    void pull(double dx, double dy, double vx, double vy, long now) {
        if (kind == 0 || origin != LatteGesture.LEFT && origin != LatteGesture.PERCH_LEFT
            && origin != LatteGesture.NAP_LEFT) return;
        pulled = true;
        // Leave the native inventory drag marker and cursor hotspot clear.
        double distance = Math.hypot(dx, dy);
        double scale = Math.min(49, Math.max(0, distance - 18)) / Math.max(1, distance);
        pullX = dx * scale;
        pullY = dy * scale;
        if (Math.abs(vx) > 30) side = vx < 0 ? -1 : 1;
        else if (Math.abs(pullX) > 6) side = pullX < 0 ? -1 : 1;
        charge = .46 + .34 * unit((now - start) / 650_000_000D) + .50 * unit(Math.hypot(vx, vy) / 610);
    }

    boolean step(int choice, boolean pressed, long now) {
        if (kind == 0 || choice != kind || now < start) {
            kind = 0;
            size = 0;
            return false;
        }
        double age = (now - start) / 1_000_000_000D;
        if (launch == UNRELEASED && !pressed) {
            launch = Math.max(now, start + 60_000_000L);
            if (!pulled) charge = Math.min(1.35, charge + .68 * unit(age / .56));
        }
        strip = kind - 1;
        size = kind == 4 ? 51 : 42;
        float[] anchor = pad(side);
        x = pulled ? 64 + pullX : origin == LatteGesture.SPACE ? 64
            : anchor != null ? anchor[0] + side * 5 : 64 + side * (LatteGesture.flank(origin) ? 29 : 12);
        y = pulled ? 64 + pullY : anchor == null ? 107 : anchor[1] + 3;
        if (now < launch) {
            cell = (int) (15 * unit(age / .55));
            size *= .6 + .4 * unit(age / .06);
        } else {
            double t = (now - launch) / (wheel ? 550_000_000D : 740_000_000D);
            if (t >= 1) {
                kind = 0;
                size = 0;
                return false;
            }
            strip += wheel ? 10 : 5;
            cell = (int) (16 * t);
            double glide = 1 - Math.pow(1 - t, 3);
            double arc = Math.sin(Math.PI * t);
            double dx, lift;
            switch (kind) {
                case 1 -> {
                    dx = 34 * glide;
                    lift = arc * (14 + 5 * Math.sin(9 * t));
                }
                case 2 -> {
                    dx = 13 * Math.sin(12 * t) * Math.exp(-3 * t);
                    lift = 2 * Math.abs(dx) / 13;
                }
                case 3 -> {
                    dx = 14 * glide + 4 * Math.sin(7 * t);
                    lift = (wheel ? 52 : 37) * t;
                }
                case 4 -> {
                    dx = 8 * Math.sin(15 * t) * (1 - t);
                    lift = 3 * arc;
                }
                default -> {
                    dx = 31 * glide;
                    lift = 13 * Math.abs(Math.sin(8 * t)) * (1 - t);
                }
            }
            x += side * dx * charge;
            y -= lift * charge;
            size *= Math.sqrt(unit((1 - t) / .26));
        }
        // The sprites are padded. Leave the entire painted silhouette in the square.
        x = Math.min(110, Math.max(18, x));
        y = Math.min(111, Math.max(17, y));
        return true;
    }

    boolean mirrored() {
        return kind == 1 ? side > 0 : side < 0;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }
}

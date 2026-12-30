// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/** One event, one toy. The pivot stays in the local 128-pixel square, independent of GUI scale. */
final class LatteToy {

    static final int CHARGE = 0, RELEASE = 1, WHEEL = 2;
    static final LatteProjection.Lens LENS = new LatteProjection.Lens(-18, 13, 64, 64);
    private static final long UNRELEASED = Long.MAX_VALUE;

    // Left and right pads at contact. Keep the ring on the floor as the wrist recoils.
    private final float[] left = new float[2], right = new float[2];
    private int kind, origin, side;
    private long start, landing, launch;
    private boolean wheel, pinned, pulled, landed, forecasted, redirect;
    private double charge, pullX, pullY, fromX, fromY;
    int mode, strip, cell;
    double phase, x, y, size, height;

    int model() {
        return LatteRig.TOY_BASE + kind - 1;
    }

    int origin() {
        return origin;
    }

    void clear() {
        kind = origin = 0;
        pinned = pulled = landed = forecasted = redirect = false;
        size = 0;
    }

    void start(int choice, int row, int turn, long now) {
        boolean moving = turn != 0 && wheel && choice == kind && size > 0;
        clear();
        if (moving) {
            redirect = true;
            fromX = x;
            fromY = y;
        }
        origin = row;
        kind = LatteGesture.paw(row) || row == LatteGesture.SPACE || row == LatteGesture.PAT ? choice : 0;
        start = now;
        wheel = turn != 0;
        boolean rightward = LatteGesture.right(row) || row == LatteGesture.SPACE || row == LatteGesture.PAT;
        side = wheel ? Integer.signum(turn) : rightward ? 1 : -1;
        landing = now + 60_000_000L;
        launch = wheel ? landing : UNRELEASED;
        charge = wheel ? .65 : row == LatteGesture.SPACE || row == LatteGesture.FLANKS ? 1.2 : .52;
    }

    /** The gesture owns impact time, including a preview's long anticipation and a slow client's first contact. */
    void align(int row, double phase, long now) {
        if (kind == 0 || pulled || landed) return;
        if (row != origin && !(origin == LatteGesture.PAT && row == LatteGesture.STALK)) {
            clear();
            return;
        }
        landed = row == origin && phase >= LatteGesture.CONTACT;
        landing = landed ? now : UNRELEASED;
        if (wheel) launch = landing;
    }

    /** A legacy pack without sockets must not provoke a new forecast every frame. */
    boolean forecast() {
        if (kind == 0 || pulled || landed || pinned || forecasted || origin == LatteGesture.SPACE) return false;
        forecasted = true;
        return true;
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
        if (kind == 0
            || origin != LatteGesture.LEFT && origin != LatteGesture.PERCH_LEFT && origin != LatteGesture.NAP_LEFT)
            return;
        if (!pulled) {
            pulled = true;
            landing = now;
            launch = UNRELEASED;
        }
        // Drag along the paws, never diagonally across the face, even when pulling straight up.
        pullX = Math.min(39, Math.max(-39, dx * .82));
        double reach = unit((Math.abs(pullX) - 18) / 21);
        pullY = 40 - reach * (3 + 6 * unit(-dy / 70));
        if (Math.abs(pullX) > 6) side = pullX < 0 ? -1 : 1;
        else if (Math.abs(vx) > 30) side = vx < 0 ? -1 : 1;
        charge = .46 + .34 * unit((now - start) / 650_000_000D) + .50 * unit(Math.hypot(vx, vy) / 610);
    }

    boolean step(int choice, boolean pressed, long now) {
        if (kind == 0 || choice != kind || now < start) {
            kind = 0;
            size = 0;
            return false;
        }
        double age = (now - start) / 1_000_000_000D;
        if (!wheel && launch == UNRELEASED && !pressed && landing != UNRELEASED) {
            launch = Math.max(now, landing);
            if (!pulled) charge = Math.min(1.35, charge + .68 * unit(age / .56));
        }
        strip = kind - 1;
        size = kind == 4 ? 51 : 48;
        height = 0;
        float[] anchor = pad(side);
        x = pulled ? 64 + pullX
            : origin == LatteGesture.SPACE ? 64
                : anchor != null ? anchor[0] + side * 5 : 64 + side * (LatteGesture.flank(origin) ? 29 : 12);
        y = pulled ? 64 + pullY : anchor == null ? 107 : anchor[1] + 3;
        if (!wheel && now < launch) {
            mode = CHARGE;
            phase = now < landing ? 0 : unit((now - landing) / 550_000_000D);
            cell = (int) (15 * phase);
            size *= .6 + .4 * unit(age / .06);
        } else {
            double t = now <= launch ? 0 : (now - launch) / (wheel ? 490_000_000D : 740_000_000D);
            if (t >= 1) {
                kind = 0;
                size = 0;
                return false;
            }
            mode = wheel ? WHEEL : RELEASE;
            phase = t;
            // Only the legacy sheet indexes cells. The live model samples the unquantized clock.
            strip += mode * 5;
            cell = (int) (16 * t);
            travel(t);
            x += side * travelX * charge;
            // Turn excess lateral travel into a short rebound instead of sticking to the canvas edge.
            double spill = Math.abs(x - 64) - 39;
            if (spill > 0) x -= Math.copySign(spill * 1.48, x - 64);
            height = travelY * charge;
            y = Math.max(92 - Math.max(0, Math.abs(x - 64) - 18), y - height);
            size *= Math.sqrt(unit((1 - t) / .26));
        }
        if (redirect && age < .06) {
            double u = unit(age / .06);
            double blend = u * u * (3 - 2 * u);
            x = fromX + (x - fromX) * blend;
            y = fromY + (y - fromY) * blend;
        }
        if (pulled) size *= .83 + .17 * Math.min(1, now < launch ? 0 : phase * 6);
        // Bound the whole projected quad, including its rim. Never escape into a neighbouring inventory slot.
        double edge = Math.max(18, size * .5);
        x = Math.min(128 - edge, Math.max(edge, x));
        y = Math.min(128 - edge, Math.max(edge, y));
        return true;
    }

    double travelX, travelY;

    /** Freestanding prize and attached toy use the same three model clips and rebound curve. */
    void prize(int which, int facing, int clip, double t) {
        kind = which;
        side = facing;
        wheel = clip == WHEEL;
        mode = clip;
        phase = unit(t);
        cell = Math.min(15, (int) (16 * phase));
        strip = kind - 1 + mode * 5;
        if (mode == CHARGE) travelX = travelY = 0;
        else travel(phase);
    }

    private void travel(double t) {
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
                dx = 24 * glide + 4 * Math.sin(7 * t);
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
        travelX = dx;
        travelY = lift;
    }

    boolean mirrored() {
        return kind == 1 ? side > 0 : side < 0;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }
}

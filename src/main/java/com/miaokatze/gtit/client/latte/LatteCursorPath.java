// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

/** GUI-space follower. Retains only its current motion and animation state, never pointer samples. */
final class LatteCursorPath {

    private static final double TURN_RATE = 1440;
    private static final double EASE_ANGLE = 45;

    double x, y, vx, vy, phase;
    int row;
    boolean flip, dragFlip;
    float lookX, lookY, heading;

    private boolean ready, left, below;
    private double rest, cooldown, turnFloor;
    private double picturePhase, step;
    private int picture;
    private boolean walking;

    void reset() {
        x = y = vx = vy = phase = rest = cooldown = turnFloor = 0;
        lookX = lookY = heading = 0;
        row = 0;
        ready = left = below = flip = dragFlip = walking = false;
        picture = 0;
        picturePhase = step = 0;
    }

    void move(double dtSeconds, double targetX, double targetY, double side, int width, int height, boolean drag,
        boolean quiet, int intensity) {
        if (width <= 0 || height <= 0
            || !Double.isFinite(targetX)
            || !Double.isFinite(targetY)
            || !Double.isFinite(side)
            || side <= 0) {
            reset();
            return;
        }
        double dt = Double.isFinite(dtSeconds) ? clamp(dtSeconds, 0, 8) : 0;
        double px = clamp(targetX, 0, width), py = clamp(targetY, 0, height);
        double halfX = min(width * .5, side * .5), halfY = min(height * .5, side * .5);
        // Reserve the pointer hotspot even after the spring settles. On a narrow screen move above/below it.
        double edgeX = max(width * .5, width - side * 1.08);
        double gapY = width < side * 2.16 ? .58 : .19;
        double edgeY = min(height * .5, side * (.5 + gapY));
        if (px > edgeX) left = true;
        else if (!ready || px < edgeX - min(.42 * side, .16 * width)) left = false;
        if (py < edgeY) below = true;
        else if (!ready || py > edgeY + min(.34 * side, .16 * height)) below = false;
        double aimX = clamp(px + (left ? -side : side) * (drag ? .28 : .58), halfX, width - halfX);
        double aimY = clamp(py + (below ? side : -side) * (drag ? .11 : gapY), halfY, height - halfY);
        if (!ready) {
            x = aimX;
            y = aimY;
            ready = true;
            row = drag ? 1 : 0;
        }
        bound(width, height, halfX, halfY);
        if (dt == 0) return;
        double dx = aimX - x, dy = aimY - y;
        double distance = hypot(dx, dy) / side;
        if (distance > 0 || vx != 0 || vy != 0) {
            double rate = 18 + 3 * clamp(intensity - 2.0, -1, 1) + (drag ? 6 : 0);
            spring(dx, dy, dt, rate, quiet);
            bound(width, height, halfX, halfY);
            if (hypot(aimX - x, aimY - y) < side * .002 && hypot(vx, vy) < side * .02) {
                x = aimX;
                y = aimY;
                vx = vy = 0;
            }
        }
        double speed = hypot(vx, vy) / side;
        // The authored drag faces left. Keep its current hand when the pointer
        // crosses the centre by only a pixel or two.
        if (drag && abs(px - x) > side * .04) dragFlip = px > x;
        animate(dt, dx, distance, speed, drag, quiet);
        performance(dt, speed, drag, quiet);
        double ease = 1 - exp(-dt * 11);
        double gazeX = row < 2 ? clamp((px - x) / side * 27, -12, 12) : 0;
        double gazeY = row < 2 ? clamp((py - y) / side * 18, -12, 12) : 0;
        lookX += (gazeX - lookX) * ease;
        lookY += (gazeY - lookY) * ease;
    }

    int resting() {
        if (picture == 15) return 15;
        return picture == 0 || picture == LatteGesture.WASH ? 0 : 1;
    }

    int displayRow() {
        return picture;
    }

    double displayPhase() {
        return picturePhase;
    }

    // Keep the five direction sectors independent of the gait. A change of
    // speed midway through a step must not restart it on the opposite paw.
    private void performance(double dt, double speed, boolean drag, boolean quiet) {
        int previous = picture;
        picture = row;
        double oldPhase = picturePhase;
        picturePhase = phase;
        if (quiet || dt >= .35) {
            walking = false;
            return;
        }
        if (drag) {
            picture = LatteGesture.DRAG;
            if (speed > .025) step = (step + dt * Math.min(3.3, speed * 4.5)) % 1;
            else step = Math.min(Math.ceil(step * 2) * .5, step + dt * 1.8) % 1;
            picturePhase = step;
        } else if (row >= 2 && row <= 6) {
            walking = speed < (walking ? 1.67 : 1.06);
            if (walking) picture = LatteGesture.WALK;
            double pace = walking ? Math.min(2.8, speed * 3.05) : Math.min(4.35, speed * 1.42);
            step = (step + Math.max(.53, pace) * dt) % 1;
            picturePhase = step;
        } else if ((previous == 15 || previous == LatteGesture.RISE && oldPhase < .88) && row != 15 && row != 7) {
            picture = LatteGesture.RISE;
            picturePhase = Math.min(1, (previous == 15 ? 0 : oldPhase) + dt * 3.8);
        } else if (row == 0) {
            if (rest >= .53 && rest < 1.02) {
                picture = LatteGesture.SIT;
                picturePhase = (rest - .53) / .49;
            } else if (rest >= 2.45 && rest < 4.93) {
                picture = LatteGesture.WASH;
                picturePhase = (rest - 2.45) / 2.48;
            } else if (rest >= 6.19) {
                picture = LatteGesture.LIE;
                picturePhase = .4 + .6 * (rest - 6.19) / .81;
            }
        }
    }

    private void bound(int width, int height, double halfX, double halfY) {
        x = clamp(x, halfX, width - halfX);
        y = clamp(y, halfY, height - halfY);
        if (x <= halfX && vx < 0 || x >= width - halfX && vx > 0) vx = 0;
        if (y <= halfY && vy < 0 || y >= height - halfY && vy > 0) vy = 0;
    }

    /** Exact solution of the salon spring for this frame's fixed goal. Quiet mode uses the critical limit. */
    private void spring(double dx, double dy, double dt, double rate, boolean quiet) {
        double decay = quiet ? rate : .79 * rate;
        double omega = sqrt(rate * rate - decay * decay);
        double fade = exp(-decay * dt);
        double c = fade * cos(omega * dt), s = fade * (quiet ? dt : sin(omega * dt) / omega);
        double travel = 1 - (c + decay * s), carry = c - decay * s;
        x += dx * travel + vx * s;
        y += dy * travel + vy * s;
        vx = vx * carry + dx * rate * rate * s;
        vy = vy * carry + dy * rate * rate * s;
    }

    private void animate(double dt, double dx, double distance, double speed, boolean drag, boolean quiet) {
        boolean running = row >= 2 && row <= 6;
        boolean moving = speed > (running ? .40 : .72) || distance > (running ? .04 : .08);
        double direction = moving ? atan2(vx, vy) : 0;
        // A small nudge wakes her without forcing a full running cycle.
        rest = drag || distance > .006 || speed > .035 ? 0 : rest + dt;
        cooldown = max(0, cooldown - dt);
        int next;
        if (dt >= .35) {
            // A paused client resumes at the live destination, without replaying a stale impact.
            next = rest >= 7 ? 15 : moving || drag ? 1 : 0;
            flip = false;
        } else if (!quiet && (row == 7 || row == 8 && !moving) && phase < 1) {
            next = row;
        } else if (!quiet && row != 7 && cooldown == 0 && distance > 1.44) {
            next = 7;
            flip = dx < 0;
            cooldown = .55;
        } else if (moving) {
            double sector = abs(direction) * 4 / PI;
            // Hold a sector slightly past its midpoint, and keep the mirror stable near vertical motion.
            next = running && abs(sector - (row - 2)) < .64 ? row : 2 + (int) round(sector);
            if (abs(vx) > .22 * hypot(vx, vy)) flip = vx < 0;
        } else if (!quiet && (running || row == 7)) {
            next = 8;
        } else {
            next = rest >= 7 ? 15 : !drag && (row == 0 || rest >= .53) ? 0 : 1;
            flip = false;
        }
        if (!quiet && next >= 2 && next <= 7) {
            // Do not turn around to follow the tiny reverse velocity after a long spring step.
            turnFloor = max(speed * .1, turnFloor * exp(-4 * dt));
            if (!running && row != 7 && speed > 0) heading = (float) toDegrees(direction);
            else if (moving && speed > max(.4, turnFloor)) heading = turn(heading, toDegrees(direction), dt);
        } else {
            turnFloor = 0;
            if (quiet) heading = 0;
        }
        if (next != row && !(running && next >= 2 && next <= 6)) phase = 0;
        row = next;
        double duration = switch (row) {
            case 0 -> 3.3;
            case 1 -> 2.4;
            case 7 -> .49;
            case 8 -> .29;
            case 15 -> 4.45;
            default -> .51;
        };
        phase += dt / duration;
        phase = row == 7 || row == 8 ? min(1, phase) : phase % 1;
    }

    /** Follow the short arc at a bounded rate, then ease through the last 45 degrees. */
    private static float turn(float current, double goal, double dt) {
        double delta = IEEEremainder(goal - current, 360);
        double arc = abs(delta), travel = dt * TURN_RATE;
        double fast = max(0, arc - EASE_ANGLE);
        // Integrate the two parts separately even when a frame crosses the easing threshold.
        double remaining = travel < fast ? arc - travel : min(arc, EASE_ANGLE) * exp((fast - travel) / EASE_ANGLE);
        return (float) IEEEremainder(goal - copySign(remaining, delta), 360);
    }

    private static double clamp(double value, double low, double high) {
        return max(low, min(high, value));
    }
}

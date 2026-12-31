// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static java.lang.Math.*;

/**
 * Advances one GUI-space actor. Positions and their velocities are in GUI coordinates.
 * Animation distances, eye targets and speeds use the 128-unit local projection.
 */
final class LatteCursorPath {

    static final int LEAP = 1, DIZZY = 2, LASER = 4, TOY = 8, BLOCK = 16, BUSY = 32;
    private static final int DEFAULTS = LEAP | DIZZY | LASER;
    private static final double WINDUP = .620, REBOUND = .148, FLIGHT_SCALE = .70;
    private static final double GROUND = 38, DAZE = 1.47;
    private static final double TURN_RATE = 820, EASE_ANGLE = TURN_RATE / 22;

    private enum Bound {
        FLOOR,
        COIL,
        AIR,
        TOUCH
    }

    double x, y, vx, vy, phase, rest;
    int row;
    boolean flip, dragFlip;
    float lookX, lookY, heading;
    double speed, gaze, bank, sprint, braking, prowl, wiggle, rock, flight, lift, land;
    double bat, chaseRun, chasePhase, tetherX, tetherY, reactionPhase;
    boolean jumping, dizzy, stretch, tookOff, landed, dazed;

    private final LatteCursorSweep sweep = new LatteCursorSweep();
    private boolean ready, left, below, walking, hunting, playing, oriented;
    private int width, height, picture, preference;
    private LatteCursorArea.Offset offset;
    private double spacing = .58, offsetUnit;
    private double time, unit, halfX, halfY, px, py, aimX, aimY, gap;
    private double gait, paceX, paceY, unlockedAt;
    private double picturePhase, step, facing, turnFloor, drive, load, tiredAt;
    private double huntAt, swatAt, swatLength, dragStep, orbit, dizzyAt, wakeAt;
    private int paw;
    private Bound bound = Bound.FLOOR;
    private double boundAt, duration, altitude, startX, startY, launchX, launchY, leadX, leadY;

    void reset() {
        ready = left = below = flip = dragFlip = walking = hunting = playing = oriented = false;
        x = y = px = py = vx = vy = phase = rest = speed = time = 0;
        bank = gaze = facing = turnFloor = drive = load = sprint = braking = 0;
        lookX = lookY = heading = 0;
        row = picture = paw = 0;
        picturePhase = step = dragStep = chaseRun = orbit = 0;
        paceX = paceY = gait = 0;
        unlockedAt = wakeAt = dizzyAt = tiredAt = swatAt = huntAt = -100;
        swatLength = .275;
        bound = Bound.FLOOR;
        sweep.clear();
        clearPose();
    }

    private void clearPose() {
        jumping = dizzy = stretch = tookOff = landed = dazed = false;
        reactionPhase = prowl = wiggle = rock = flight = lift = land = bat = tetherX = tetherY = chasePhase = 0;
    }

    /** A real button or key interrupts rest even when the pointer did not move. */
    void wake() {
        rest = 0;
        wakeAt = -100;
    }

    void move(double dtSeconds, double targetX, double targetY, double side, int width, int height, boolean drag,
        boolean quiet, int intensity) {
        move(dtSeconds, targetX, targetY, side, width, height, drag, quiet, intensity, DEFAULTS);
    }

    void move(double dtSeconds, double targetX, double targetY, double side, int width, int height, boolean drag,
        boolean quiet, int intensity, int flags) {
        if (width <= 0 || height <= 0
            || !Double.isFinite(targetX)
            || !Double.isFinite(targetY)
            || !Double.isFinite(side)
            || side < 1) {
            reset();
            return;
        }
        double dt = Double.isFinite(dtSeconds) ? max(0, dtSeconds) : 0;
        boolean busy = (flags & BUSY) != 0;
        boolean toy = drag && (flags & TOY) != 0;
        boolean chase = drag && !quiet && !busy && (toy || (flags & LASER) != 0);
        boolean block = (flags & BLOCK) != 0;
        boolean changed = this.width != width || this.height != height || unit != side / 128;
        if (!ready || changed || dt > .32) {
            // Reproject once after a resize, menu change or long client stall.
            // Discontinuities are neither a swept input nor a pending landing.
            reset();
            this.width = width;
            this.height = height;
            unit = side / 128;
            offsetUnit = LatteCursorArea.Offset.unit(width, height);
            halfX = min(width, side) / 2;
            halfY = min(height, side) / 2;
            gap = clamp(max(width, height) * .215 / unit, 270, 485);
            hunting = chase;
            playing = chase && toy;
            huntAt = 0;
            aim(targetX, targetY, block);
            x = aimX;
            y = aimY;
            heading = (float) (facing = quiet ? 0 : left ? 24 : -24);
            row = picture = 1;
            ready = true;
            return;
        }
        tookOff = landed = dazed = false;
        if (dt == 0) return;
        clearPose();
        time += dt;
        boolean transition = hunting != chase || playing != (chase && toy);
        if (transition) {
            hunting = chase;
            playing = chase && toy;
            huntAt = time;
            swatAt = -100;
            dragStep = chaseRun = 0;
            paw = 0;
            sweep.clear();
        }

        double oldX = px, oldY = py;
        aim(targetX, targetY, block);
        double dx = (px - oldX) / unit, dy = (py - oldY) / unit, travel = hypot(dx, dy);
        boolean waking = rest > .45 && dt > 1. / 30 && speed < 3 && bound == Bound.FLOOR;
        if (travel > 0 && rest > .12 && speed < 6 && travel < 24) unlockedAt = time;
        if (busy || hunting || quiet) wakeAt = -100;
        else if (travel > 0) wakeAt = rest >= 19.2 && travel < 14 ? time : -100;
        rest = travel > 0 || busy || hunting ? 0 : rest + dt;

        boolean sense = !quiet && !busy && !hunting && (flags & DIZZY) != 0;
        boolean leap = !quiet && !busy && (flags & LEAP) != 0;
        if (!sense) {
            orbit = 0;
            if (time - dizzyAt < DAZE) dizzyAt = -100;
            sweep.pending = false;
        }
        if (!leap) bound = Bound.FLOOR;
        if (!leap && !sense || transition || time - dizzyAt < DAZE) sweep.clear();
        else {
            boolean fast = sweep.sample(
                time,
                dt,
                dx,
                dy,
                (oldX - x) / unit,
                (oldY - y) / unit - GROUND * .72,
                leap ? gap : Double.POSITIVE_INFINITY,
                sense && time - dizzyAt >= 5);
            if (sweep.pending && bound != Bound.AIR) daze();
            else if (leap && fast && bound == Bound.FLOOR && remaining() >= gap * .39 && time - tiredAt > .16)
                coil(false);
        }

        if (sense && bound == Bound.FLOOR && time - dizzyAt >= DAZE) {
            aimX = clamp(aimX + (px - aimX) * sweep.focus(time, rest), halfX, width - halfX);
        }
        double delta = waking ? min(dt, 1. / 60) : dt;
        double previous = speed;
        if (time - dizzyAt < DAZE) stop(dt, 15);
        else if (bound != Bound.FLOOR) jump(dt, intensity, block);
        else follow(delta, intensity, block, quiet);
        speed = hypot(vx, vy) / unit;
        jumping = bound != Bound.FLOOR;
        if (jumping) rest = 0;
        if (busy || quiet || jumping || time - dizzyAt < DAZE) drive = load = sprint = braking = 0;
        else effort(dt, travel, previous);
        turn(delta, travel, quiet, sense, block);
        animate(dt, travel, quiet);
    }

    void arrange(LatteCursorSettings settings) {
        preference = settings.position;
        spacing = LatteCursorArea.spacing(settings.distance);
        offset = settings.offset;
    }

    private void aim(double targetX, double targetY, boolean block) {
        px = clamp(targetX, 0, width);
        py = clamp(targetY, 0, height);
        // A custom perch follows the pointer. During play, reach still comes from the paw sockets.
        if (offset != null && !hunting) {
            aimX = clamp(px + offset.x() * offsetUnit, halfX, width - halfX);
            aimY = clamp(py + offset.y() * offsetUnit, halfY, height - halfY);
            left = aimX < px;
            below = aimY > py;
            return;
        }
        double side = 128 * unit;
        // Auto gives the next slot some room. A fixed side stays put until the pointer itself
        // would be hidden. Hysteresis keeps an edge crossing from toggling the pose every frame.
        double edge = min(width * .5, side * (preference == 0 ? .5 + spacing : .83));
        double release = edge + min((preference == 0 ? .42 : .22) * side, .16 * width);
        double gapY = width < side * 2.16 ? .58 : playing ? .34 : hunting ? .28 : .19;
        double edgeY = min(height * .5, side * (.5 + gapY));
        if (px > width - edge) left = true;
        else if (px < edge) left = false;
        else if (preference == 2) {
            if (!ready || px > release) left = true;
        } else if (!ready || px < width - release) left = false;
        if (py < edgeY) below = true;
        else if (py > edgeY + min(.34 * side, .16 * height)) below = false;
        double reach = playing ? (block ? 57 : 48) : hunting ? (block ? 42 : 31) : spacing * 128;
        aimX = clamp(px + (left ? -unit : unit) * reach, halfX, width - halfX);
        aimY = clamp(py + (below ? side : -side) * gapY, halfY, height - halfY);
    }

    private double remaining() {
        return hypot(aimX - x, aimY - y) / unit;
    }

    private void place(double a, double b) {
        x = clamp(a, halfX, width - halfX);
        y = clamp(b, halfY, height - halfY);
        if (x <= halfX && vx < 0 || x >= width - halfX && vx > 0) vx = 0;
        if (y <= halfY && vy < 0 || y >= height - halfY && vy > 0) vy = 0;
    }

    private void limit(double maxSpeed) {
        double magnitude = hypot(vx, vy) / unit;
        if (magnitude > maxSpeed) {
            vx *= maxSpeed / magnitude;
            vy *= maxSpeed / magnitude;
        }
    }

    // Exact critically damped response for each fixed target. Bound travel and
    // velocity independently, so one sparse GUI event cannot skip an entire stride.
    private void follow(double dt, int intensity, boolean block, boolean quiet) {
        if (x == aimX && y == aimY && vx == 0 && vy == 0) {
            if (gait > 0) pace(dt, 0, 0);
            return;
        }
        int energy = max(1, min(3, intensity));
        double w = playing ? 29 : hunting ? 37 : quiet ? 24 : 22 + 4 * energy;
        // The first pointer target after a glance contains the whole fixation radius.
        // Ease that short release into a walk, but yield immediately to a longer sweep.
        if (!hunting && !quiet && time - unlockedAt < .225) {
            double rise = max((time - unlockedAt) / .225, (remaining() - 22) / 32);
            w = 14 + (w - 14) * smooth(rise);
        }
        double cap = hunting ? 1690 : 1980 + 270 * energy;
        int n = max(1, (int) ceil(dt * 240 - .000001));
        double h = dt / n, decay = exp(-w * h), originX = x, originY = y;
        for (int i = 0; i < n; i++) {
            double dx = x - aimX, dy = y - aimY;
            if (hypot(dx, dy) < .24 * unit && hypot(vx, vy) < 5 * unit) {
                x = aimX;
                y = aimY;
                vx = vy = 0;
                break;
            }
            double ax = vx + dx * w, ay = vy + dy * w;
            double sx = dx * (decay - 1) + ax * h * decay;
            double sy = dy * (decay - 1) + ay * h * decay;
            double scale = min(1, cap * unit * h / max(1e-12, hypot(sx, sy)));
            vx = (vx - ax * w * h) * decay;
            vy = (vy - ay * w * h) * decay;
            limit(cap);
            place(x + sx * scale, y + sy * scale);
        }
        // Preserve the same footfall on a turn or a walk/run crossover.
        double dx = (x - originX) / unit, dy = (y - originY) / unit;
        double distance = hypot(dx, dy);
        pace(dt, dx, dy);
        walking = gait < (walking ? 158 : 104) && distance / dt < 315;
        double stride = walking ? 30.77 : 98.52;
        if (block) stride = .5 * 1.79 * (walking ? 47.46 * .82 : 171.9);
        double cycles = walking ? (block ? 3 : 2.6) : 4.1 + 1.4 * sprint;
        step = (step + min(dt * cycles, distance / stride)) % 1;
    }

    // A slow mouse can report the same pixel on several consecutive frames.
    // Filter signed motion so these gaps keep the gait and reversals cancel jitter.
    private void pace(double dt, double dx, double dy) {
        double ease = 1 - exp(-dt * 12);
        paceX += (dx / dt - paceX) * ease;
        paceY += (dy / dt - paceY) * ease;
        gait = hypot(paceX, paceY);
        if (gait < .25) paceX = paceY = gait = 0;
    }

    private void effort(double dt, double travel, double previous) {
        double demand = min(speed * 1.28, max(speed, travel / dt));
        drive += (demand - drive) * (1 - exp(-dt * (demand > drive ? 16 : 10)));
        sprint = smooth((drive - 215) / 610);
        double impulse = smooth((previous - speed) / dt / 6900) * smooth((previous - 105) / 315);
        load = max(load * exp(-dt * 13), impulse);
        if (load < .009) load = 0;
        if (speed < 30 && load > .36) tiredAt = time;
        braking += (load - braking) * (1 - exp(-dt * 21));
        if (load == 0 && braking < .004) braking = 0;
    }

    private void stop(double dt, double rate) {
        double decay = exp(-rate * dt);
        place(x + vx * (1 - decay) / rate, y + vy * (1 - decay) / rate);
        vx *= decay;
        vy *= decay;
        if (hypot(vx, vy) < unit * 2) vx = vy = 0;
    }

    private void daze() {
        dizzyAt = time;
        dazed = true;
        sweep.clear();
        bound = Bound.FLOOR;
        jumping = false;
        limit(215);
        speed = hypot(vx, vy) / unit;
        paceX = paceY = gait = 0;
        orbit = sprint = 0;
        wakeAt = -100;
    }

    private void coil(boolean again) {
        bound = Bound.COIL;
        boundAt = time;
        duration = again ? REBOUND : WINDUP;
        limit(again ? 90 : 205);
        paceX = paceY = gait = 0;
        wakeAt = -100;
        orbit = 0;
    }

    private void jump(double dt, int intensity, boolean block) {
        double age = time - boundAt;
        if (bound == Bound.COIL) {
            stop(min(dt, age), 19);
            if (remaining() < 55) {
                // The target returned before the feet left the ground.
                bound = Bound.FLOOR;
                load = .65;
                return;
            }
            if (age < duration) return;
            bound = Bound.AIR;
            boundAt += duration;
            age = time - boundAt;
            tookOff = true;
            startX = x;
            startY = y;
            launchX = aimX;
            launchY = aimY;
            leadX = leadY = 0;
            double distance = remaining();
            duration = FLIGHT_SCALE * clamp(.196 + distance * .000245, .262, .49);
            altitude = clamp(14 + distance * .018, 19, 30);
        }
        if (bound == Bound.AIR) {
            fly(min(1, age / duration), dt);
            if (age < duration) return;
            bound = Bound.TOUCH;
            boundAt = time;
            landed = true;
            limit(85);
            return;
        }
        // Compress before pushing off towards an escaped target. A second
        // launch needs a shorter windup and starts at the actual landing site.
        if (age < .078) stop(dt, 32);
        else if (remaining() > gap * .70) coil(true);
        else {
            follow(dt, intensity, block, false);
            if (age >= .199) {
                // A midair crossing must not pull the feet back after they have settled.
                sweep.releaseFocus();
                bound = Bound.FLOOR;
            }
        }
    }

    private void fly(double t, double dt) {
        // Lock the original course, with only a small amount of steering
        // available after launch. The eyes can still follow a change of target.
        double dx = aimX - launchX, dy = aimY - launchY;
        double reach = hypot(launchX - startX, launchY - startY) * .28;
        double fraction = min(1, reach / max(1e-12, hypot(dx, dy)));
        dx = dx * fraction - leadX;
        dy = dy * fraction - leadY;
        // Preserve the steering budget over a shorter flight. Only time in the air counts.
        double steeringTime = min(dt, t * duration) / FLIGHT_SCALE;
        double steer = min(1, unit * steeringTime * (760 * (1 - t) + 60) / max(1e-12, hypot(dx, dy)));
        leadX += dx * steer;
        leadY += dy * steer;
        // Velocity rises through push-off, peaks near the apex, then eases into the paws.
        // The derivative stays positive (.26 to 1.44) and the vertical arc stays ballistic.
        double glide = t + sin(PI * t) * (.34 - .40 * cos(PI * t)) / PI;
        double a = x, b = y;
        place(startX + (launchX + leadX - startX) * glide, startY + (launchY + leadY - startY) * glide);
        vx = (x - a) / dt;
        vy = (y - b) / dt;
        limit(3500);
    }

    private void airborne() {
        flip = (bound == Bound.AIR ? launchX - startX : aimX - x) < 0;
        double age = time - boundAt;
        if (bound == Bound.COIL) {
            double t = clamp(age / duration, 0, 1);
            boolean rebound = duration == REBOUND;
            prowl = rebound ? smooth(t / .40) : smooth(age / .106);
            // Sink first. Three accelerating rocks, then square the hips before takeoff.
            // A chase already has momentum, so the next hop only needs a small reload.
            double u = clamp((t - .10) / .84, 0, 1);
            double beats = rebound ? u : 3 * u * (.86 + .14 * u);
            double envelope = rebound ? .56 * smooth(u / .14) * smooth((1 - u) / .18)
                : smooth(u / .095) * smooth((1 - u) / .105);
            wiggle = sin(2 * PI * beats) * envelope;
            rock = .5 * (1 - cos(2 * PI * beats)) * envelope;
            row = 7;
            picture = LatteGesture.STALK;
            phase = picturePhase = .03 + .38 * t;
        } else if (bound == Bound.AIR) {
            flight = clamp(age / duration, .0001, 1);
            lift = 4 * altitude * flight * (1 - flight);
            row = picture = 7;
            phase = picturePhase = flight;
        } else {
            land = 1 - smooth((age - .028) / .169);
            if (hunting) prowl = .90;
            row = picture = 8;
            phase = picturePhase = min(1, age / .199);
        }
    }

    private void chase(double dt) {
        double moving = smooth((speed - 50) / 420);
        chaseRun += (smooth((speed - 81) / 238) - chaseRun) * (1 - exp(-dt * 22));
        if (chaseRun < .007) chaseRun = 0;
        chasePhase = step;
        double distance = hypot(tetherX, tetherY - GROUND);
        double close = 1 - smooth((distance - 40) / 65);
        if (time - swatAt >= max(swatLength, .374 - .17 * moving) && close > .15
            && (speed > 18 || time - huntAt < .73 || time - swatAt > 1.9)) {
            paw = paw > 0 ? -1 : 1;
            swatAt = time;
            swatLength = .275 - .093 * moving;
        }
        double t = clamp((time - swatAt) / swatLength, 0, 1);
        prowl = smooth((time - huntAt) / .117) * (.76 - .29 * moving + .12 * close);
        bat = paw * smooth(t / .44) * smooth((1 - t) / .46) * (.25 + .75 * close);
        if (close > 0 && time - huntAt > .5) prowl += .028 * sin((time - huntAt - .5) * 3.6) * close;
        if (speed > 2) dragStep = (dragStep + dt * min(3.4, speed / 60)) % 1;
        else dragStep = min(ceil(dragStep * 2) * .5, dragStep + dt * 1.6) % 1;
        row = 1;
        picture = LatteGesture.DRAG;
        phase = picturePhase = dragStep;
    }

    private void turn(double dt, double travel, boolean quiet, boolean sense, boolean block) {
        double focusX = (px - x) / unit, focusY = (py - y) / unit;
        if (hunting) {
            if (abs(focusX) > 5) dragFlip = focusX > 0;
            double edge = playing ? min(1, 17 / max(1e-12, hypot(focusX, focusY - GROUND))) : 0;
            tetherX = focusX * (1 - edge);
            tetherY = focusY - (focusY - GROUND) * edge;
        }
        double ease = 1 - exp(-dt * 11);
        boolean resting = !jumping && speed < 12 && !hunting;
        lookX += ((resting ? clamp(focusX * 27 / 128, -12, 12) : 0) - lookX) * ease;
        lookY += ((resting ? clamp(focusY * 18 / 128, -12, 12) : 0) - lookY) * ease;
        if (quiet) {
            heading = 0;
            bank = gaze = 0;
            return;
        }

        double goal = facing;
        boolean steady = gait > 14 && rest < .11 && vx * paceX + vy * paceY > 0;
        boolean steer = speed > max(12, turnFloor) && (travel > 5 || speed > 80 || !oriented || steady);
        turnFloor = max(speed * .1, turnFloor * exp(-4 * dt));
        if (time - dizzyAt < DAZE * .81) goal = -36;
        else if (bound == Bound.AIR) goal = toDegrees(atan2(launchX - startX, launchY - startY));
        else if (bound == Bound.COIL) goal = toDegrees(atan2(aimX - x, aimY - y));
        else if (hunting) goal = toDegrees(atan2(focusX, (focusY - GROUND) * 1.35));
        else if (steer) goal = toDegrees(atan2(vx, vy));
        else if (rest > .53) goal += (clamp(goal, -39, 39) - goal) * smooth((rest - .53) / 1.17);
        if (jumping || hunting || steer) {
            facing = goal;
            if (!oriented && time <= .11) heading = (float) goal;
            oriented = true;
        }
        double before = heading;
        heading = turn(heading, goal, dt, bound == Bound.AIR ? 225 : TURN_RATE);
        double angle = IEEEremainder(heading - before, 360);
        bank += (clamp(angle / dt * .012, -10, 10) - bank) * (1 - exp(-dt * 17));
        if (abs(bank) < .01) bank = 0;
        double gapAngle = IEEEremainder(goal - heading, 360);
        double glance = (block ? 11 : 15) * sin(toRadians(heading)) * (1 - smooth((abs(gapAngle) - 14) / 70));
        gaze = clamp(gapAngle * .58 - glance, -21, 21);

        if (sense && !jumping && time - dizzyAt > 7) {
            orbit = rest > .16 ? 0 : orbit * exp(-dt / 1.9);
            if (speed > 80) orbit += angle;
            if (abs(orbit) >= 372) daze();
        }
    }

    private void animate(double dt, double travel, boolean quiet) {
        if (jumping) {
            airborne();
            return;
        }
        dizzy = time - dizzyAt < DAZE;
        double waking = time - wakeAt;
        stretch = !dizzy && waking >= .26 && waking < 2.06 && speed < 3;
        if (dizzy || stretch) {
            row = picture = 1;
            phase = picturePhase = reactionPhase = dizzy ? (time - dizzyAt) / DAZE : (waking - .26) / 1.8;
        } else if (hunting) chase(dt);
        else if (waking < .26 && speed < 95) {
            row = 1;
            picture = LatteGesture.RISE;
            phase = picturePhase = waking / .26;
        } else if (speed > 29 || speed > 12 && travel > 0 || row >= 2 && row <= 6 && rest < .12 && gait > 6) {
            double sector = abs(atan2(vx, vy)) * 4 / PI;
            if (row < 2 || row > 6 || speed > 5 && abs(sector - (row - 2)) >= .64) {
                row = 2 + (int) round(sector);
            }
            if (abs(vx) > .22 * speed * unit) flip = vx < 0;
            picture = walking && !quiet ? LatteGesture.WALK : row;
            phase = picturePhase = step;
        } else {
            flip = false;
            row = rest < 1.8 ? 1 : rest < 20 ? 0 : 15;
            picture = row;
            phase = picturePhase = row == 15 ? ((rest - 20) / 4.45) % 1 : (rest / 3.3) % 1;
            if (quiet) return;
            if (rest >= 1.31 && rest < 1.8) {
                picture = LatteGesture.SIT;
                picturePhase = (rest - 1.31) / .49;
            } else if (rest >= 4 && rest < 6.48) {
                picture = LatteGesture.WASH;
                picturePhase = (rest - 4) / 2.48;
            } else if (rest >= 19.2 && rest < 20) {
                picture = LatteGesture.LIE;
                picturePhase = (rest - 19.2) / .8;
            }
        }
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

    /** Follow the short arc and integrate the eased portion even when a frame crosses the threshold. */
    private static float turn(float current, double goal, double dt, double rate) {
        double delta = IEEEremainder(goal - current, 360);
        double arc = abs(delta), travel = dt * rate;
        double fast = max(0, arc - EASE_ANGLE);
        double remaining = travel < fast ? arc - travel : min(arc, EASE_ANGLE) * exp((fast - travel) / EASE_ANGLE);
        return (float) IEEEremainder(goal - copySign(remaining, delta), 360);
    }

    private static double clamp(double value, double low, double high) {
        return max(low, min(high, value));
    }
}

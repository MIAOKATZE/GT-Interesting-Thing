// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static java.lang.Math.*;

import java.util.Random;

/** A toy stays in GUI coordinates, independent of the cat and of the current camera. No inventory is involved. */
final class LatteChest {

    @FunctionalInterface
    interface Space {

        boolean clear(double x, double y, double radius);

        default boolean idle() {
            return true;
        }
    }

    private static final long IDLE = 30_000_000_000L, GRACE = 5_000_000_000L, KEEP = 16_000_000_000L;
    private static final long NEVER = Long.MIN_VALUE;
    private final Random random = new Random();
    final LatteToy prize = new LatteToy();
    boolean visible, held, hover, chase, emerging, opened, caught;
    int kind;
    double x, y, age, afterCatch, anchorX, anchorY, side, reveal, opacity;
    private int width, height, prior, direction, catchSide;
    private long last = NEVER, idle, born, expires, dropped, lastCatch, lastDrag, pursue;
    private double mx, my, actor, gripX, gripY, originX, originY, vx, vy;
    private boolean dragging, rolling, armed, quiet, recheck;

    void reset() {
        visible = held = chase = hover = dragging = rolling = armed = emerging = opened = caught = false;
        last = dropped = lastCatch = lastDrag = NEVER;
        expires = Long.MAX_VALUE;
        kind = 0;
        recheck = false;
        age = vx = vy = opacity = reveal = 0;
        afterCatch = Double.POSITIVE_INFINITY;
        prize.clear();
    }

    void activity(boolean keyboard, long now) {
        idle = now;
        if (!visible) return;
        recheck = true;
        if (keyboard && kind == 0) reset();
        else if (!held) chase = false;
    }

    boolean hit(double px, double py) {
        if (!visible || opacity < .4) return false;
        double dx = (px - x) / side, dy = (py - y) / side;
        if (kind == 0) return abs(dx) < .311 && abs(dy) < .29 && abs(dx) + abs(dy) < .49;
        return dx * dx + dy * dy < .059;
    }

    void down(boolean right, double px, double py, long now) {
        if (!visible) return;
        if (right) {
            reset();
            return;
        }
        held = true;
        if (kind == 0) {
            int pick = 1 + random.nextInt(prior == 0 ? 5 : 4);
            if (prior != 0 && pick >= prior) pick++;
            kind = prior = pick;
            emerging = opened = true;
            born = now;
            age = 0;
            direction = 1;
        } else emerging = false;
        originX = px;
        originY = py;
        anchorX = x;
        anchorY = y;
        dragging = rolling = false;
        dropped = lastDrag = NEVER;
        vx = vy = 0;
        chase = armed = true;
        pursue = now + 1_320_000_000L;
        expires = now + KEEP;
        idle = now;
    }

    void up(long now) {
        if (!held) return;
        held = false;
        if (dragging) {
            dragging = false;
            dropped = now;
            pursue = now + 940_000_000L;
            cap(quiet || lastDrag == NEVER || now - lastDrag > 110_000_000L ? 0 : (kind == 5 ? 3.4 : 2.1) * side);
            direction = vx < 0 ? -1 : 1;
        }
        expires = now + KEEP;
        idle = now;
    }

    boolean wheel(int delta, double px, double py, long now) {
        if (kind == 0 || delta == 0 || quiet || held || emerging || !hit(px, py)) return false;
        if (!rolling || now - dropped >= 210_000_000L || direction != Integer.signum(delta)) {
            direction = Integer.signum(delta);
            rolling = chase = armed = true;
            dropped = idle = now;
            vx = vy = 0;
            anchorX = x;
            anchorY = y;
            expires = now + KEEP;
            pursue = now + 830_000_000L;
        }
        return true;
    }

    private void cap(double maximum) {
        double speed = hypot(vx, vy);
        if (speed <= maximum) return;
        vx *= maximum / speed;
        vy *= maximum / speed;
    }

    private double edge(double a, int extent) {
        double gap = min(extent * .5, side * .4);
        return max(gap, min(extent - gap, a));
    }

    private void spawn(double cx, double cy, Space room, long now) {
        if (room != null && !room.idle()) {
            idle = now;
            return;
        }
        double best = -1;
        double gap = actor * .72;
        for (int i = 0; i < 12; ++i) {
            double ax = edge(
                i < 2 ? cx + (i == 0 ? gap : -gap)
                    : i < 8 ? (i % 2 == 0 ? 0 : width) : (i % 2 == 0 ? .35 : .65) * width,
                width);
            double ay = edge(i < 2 ? cy + actor * .23 : (i % 4 < 2 ? height : 0), height);
            if (i == 6 || i == 7) ay = edge(cy, height);
            double distance = min(hypot(ax - mx, ay - my), hypot(ax - cx, ay - cy));
            if (distance < actor * .44 || room != null && !room.clear(ax, ay, side * .36)) continue;
            double score = min(distance, gap) - abs(hypot(ax - cx, ay - cy) - gap) * .18;
            if (score > best || best < 0) {
                best = max(.01, score);
                x = anchorX = ax;
                y = anchorY = ay;
            }
        }
        if (best < 0) {
            // A full panel can leave no room. Retry only after another deliberate idle period.
            idle = now;
            return;
        }
        born = now;
        expires = Long.MAX_VALUE;
        visible = true;
    }

    void step(int w, int h, double px, double py, double cx, double cy, double size, long now, boolean gentle,
        Space room) {
        if (last == NEVER || now < last || w != width || h != height || actor != size) {
            reset();
            width = w;
            height = h;
            actor = size;
            side = min(min(w, h), max(24, size * .68));
            last = idle = now;
            mx = px;
            my = py;
        }
        double dt = max(.001, min(.08, (now - last) * 1e-9));
        last = now;
        quiet = gentle;
        boolean moved = abs(px - mx) > .01 || abs(py - my) > .01;
        mx = px;
        my = py;
        if (moved) idle = now;
        if (!visible && now - idle >= IDLE) spawn(cx, cy, room, now);
        if (!visible) return;
        // Some native side panels expand on hover without a key or a button event.
        boolean entering = !held && moved && !hover && hit(px, py);
        if ((!held && now >= expires) || ((recheck || entering) && room != null && !room.clear(x, y, side * .36))) {
            reset();
            last = now;
            return;
        }
        recheck = false;
        if (kind == 0 && moved && expires == Long.MAX_VALUE) expires = now + GRACE;
        age = (now - born) * 1e-9;
        emerging &= age < .5;
        opacity = (expires == Long.MAX_VALUE ? 1 : smooth((expires - now) / 220_000_000D))
            * (kind == 0 ? smooth(age / .13) : 1);
        if (kind != 0) advance(cx, cy, dt, now, moved, room);
        hover = hit(px, py);
        afterCatch = lastCatch == NEVER ? Double.POSITIVE_INFINITY : (now - lastCatch) * 1e-9;
    }

    /** Let go at the last safe position, including a release between two client frames. */
    void park(long now) {
        held = dragging = chase = armed = rolling = emerging = false;
        dropped = lastDrag = NEVER;
        vx = vy = 0;
        anchorX = x;
        anchorY = y;
        reveal = 1;
        prize.prize(kind, direction, LatteToy.CHARGE, .28);
        idle = now;
        expires = now + KEEP;
    }

    private void advance(double cx, double cy, double dt, long now, boolean moved, Space room) {
        double safeX = x, safeY = y;
        if (held) {
            expires = now + KEEP;
            if (!dragging && hypot(mx - originX, my - originY) > max(.8, side * .025)) {
                dragging = true;
                emerging = false;
                gripX = originX - x;
                gripY = originY - y;
                double scale = max(1, hypot(gripX, gripY) / (side * .17));
                gripX /= scale;
                gripY /= scale;
            }
            if (dragging) {
                double nx = edge(mx - gripX, width), ny = edge(my - gripY, height);
                double dx = nx - x, dy = ny - y;
                vx += (dx / dt - vx) * (1 - exp(-23 * dt));
                vy += (dy / dt - vy) * (1 - exp(-23 * dt));
                cap(12.8 * side);
                if (hypot(dx, dy) > side * .006) lastDrag = now;
                if (hypot(nx - cx, ny - cy) > .75 * actor && afterCatch > .58) armed = true;
                x = anchorX = nx;
                y = anchorY = ny;
                chase = true;
            }
        } else if (now >= pursue || moved && hypot(mx - x, my - y) > actor * .81) chase = false;
        double drop = dropped == NEVER ? -1 : (now - dropped) * 1e-9;
        if (drop >= 0 && drop < .51) {
            double drag = kind == 5 ? 8 : 13, decay = exp(-drag * dt);
            anchorX = edge(anchorX + vx * (1 - decay) / drag, width);
            anchorY = edge(anchorY + vy * (1 - decay) / drag, height);
            vx *= decay;
            vy *= decay;
        }
        int mode = drop < 0 || quiet ? LatteToy.CHARGE : rolling ? LatteToy.WHEEL : LatteToy.RELEASE;
        double t = drop < 0 || quiet ? (quiet ? .28 : .34 + .15 * sin(age * 3.9)) : drop / (rolling ? .55 : .74);
        prize.prize(kind, direction, mode, t);
        double scale = side * (rolling ? .0059 : .0078);
        double leap = !quiet && emerging && age > .105 ? .19 * side * sin(PI * (age - .105) / .395) : 0;
        x = edge(anchorX + direction * prize.travelX * scale, width);
        y = edge(anchorY - prize.travelY * scale - leap, height);
        // The whole clickable toy must remain in blank UI space even during a throw or a wheel flick.
        // Native inventory slots still own their mouse buttons. A toy cannot advertise a click over one.
        if (room != null && (x != safeX || y != safeY) && !room.clear(x, y, side * .36)) {
            x = safeX;
            y = safeY;
            if (room.clear(x, y, side * .36)) park(now);
            else reset();
            return;
        }
        reveal = emerging ? smooth((age - .105) / .15) : 1;
        if (armed && chase
            && age > .29
            && hypot(cx - x, cy - y) < actor * .54
            && afterCatch >= .73
            && (lastDrag == NEVER || now - lastDrag > 55_000_000L || hypot(vx, vy) < 1.6 * side)) {
            armed = false;
            caught = true;
            lastCatch = now;
            catchSide = x < cx ? -1 : 1;
        }
    }

    /** Open the same model on the left preview card without arming a live mouse target. */
    void preview(long now) {
        visible = true;
        down(false, 0, 0, now);
        up(now);
    }

    void previewStep(double left, double top, double w, double h, long now, boolean gentle) {
        double elapsed = (now - born) * 1e-9;
        if (elapsed >= 2.28 || elapsed < 0) {
            reset();
            return;
        }
        quiet = gentle;
        age = elapsed * .76;
        opacity = smooth(elapsed / .115) * (1 - smooth((elapsed - 1.93) / .35));
        side = min(h * .74, w * .49);
        x = anchorX = left + w * .767;
        y = anchorY = top + h * .626;
        emerging = age < .5;
        reveal = smooth((age - .105) / .15);
        if (!gentle && emerging && age > .105) y -= side * .19 * sin(PI * (age - .105) / .395);
        prize.prize(kind, 1, LatteToy.CHARGE, .29 + .21 * sin(elapsed * 4));
    }

    void notice(LatteAttention face, double centerX) {
        if (!visible || quiet) return;
        if (kind == 0 && age < .72) {
            double perk = smooth((age - .15) / .11) * (1 - smooth((age - .29) / .23));
            if (x < centerX) face.ear += perk;
            else face.otherEar += perk;
        } else if (kind > 0 && afterCatch < .56) {
            double pleased = smooth(afterCatch / .12) * (1 - smooth((afterCatch - .19) / .25));
            face.ear = -.73 * pleased;
            face.otherEar = -.66 * pleased;
            face.blink = pleased;
            face.mouth = .79 * pleased;
            face.lookY = -8 * pleased;
            face.tilt = 6.5 * pleased * catchSide;
            face.tail = .85 * pleased;
            face.responding = true;
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static java.lang.Math.*;

/** A screen-space fixation, two slightly staggered ears and one facial expression, local to a single cursor. */
final class LatteAttention {

    double lookX, lookY, tilt, ear, otherEar, eyesX, eyesY, tail, nuzzle, blink, peek, mouth, cheer;
    boolean responding;
    double targetX, targetY;
    private double previousX, previousY, watchX, watchY, gazeX, gazeY, nodX, nodY;
    private double notice, flick, crossed, delighted, typed, energy;
    private int edge, lead;
    private boolean ready, near, flowing;
    private double lastMotion;

    void reset() {
        ready = near = flowing = false;
        lastMotion = Double.NEGATIVE_INFINITY;
        notice = flick = crossed = delighted = typed = Double.NEGATIVE_INFINITY;
        edge = 0;
        lead = 1;
        energy = gazeX = gazeY = nodX = nodY = watchX = watchY = 0;
        clearPose();
    }

    private void clearPose() {
        lookX = lookY = tilt = ear = otherEar = eyesX = eyesY = tail = nuzzle = blink = peek = mouth = cheer = 0;
        responding = false;
    }

    LatteAttention() {
        reset();
    }

    void delight(double now) {
        delighted = now;
    }

    // The feet stay planted while the eyes follow a small movement. The radius is relative to the
    // last fixed point, so a series of subpixel steps can still wake her and walk across the window.
    void watch(double now, double x, double y, double side, double rest, boolean free, boolean tease) {
        double radius = max(3, side * (15D / 128));
        boolean moved = x != previousX || y != previousY;
        previousX = x;
        previousY = y;
        double dx = x - targetX, dy = y - targetY;
        double range = hypot(dx, dy);
        // After leaving the fixation, follow every step of a slow sweep. Re-arming immediately
        // would quantize a steady walk into repeated glances and 15-unit sprints.
        if (now - lastMotion >= .12) flowing = false;
        if (moved) lastMotion = now;
        if (ready && free && (range > radius || !near && rest < .19 && range > max(.8, radius * .24))) flowing = true;
        if (!ready || !free || rest >= 19.2 || flowing) {
            ready = true;
            targetX = x;
            targetY = y;
            near = false;
            edge = 0;
            watchX = watchY = 0;
            return;
        }
        if (!moved) return;
        near = true;
        notice = now;
        watchX = dx / radius;
        watchY = dy / radius;
        if (now - flick > .69 && now - delighted > 1.04) {
            flick = now;
            lead = dx > 0 ? 1 : -1;
        }
        if (now - crossed > .56) edge = 0;
        int direction = (int) signum(dx);
        if (tease && abs(watchX) > .41 && direction != Integer.signum(edge)) {
            edge = direction * (abs(edge) + 1);
            crossed = now;
            if (abs(edge) == 3) {
                if (now - delighted >= 5) delight(now);
                edge = 0;
            }
        }
    }

    void type(double now) {
        if (now - typed < .09) return;
        energy = min(1.2, energy * exp(-(now - typed) * 1.62) + .41);
        typed = now;
    }

    void pose(double now, double dt, int look, int row, double phase, double age, double rest, boolean quiet,
        LatteScroll scroll) {
        clearPose();
        if (quiet || scroll.active || row != 0 && row != 1 && row != LatteGesture.SIT) {
            gazeX = gazeY = nodX = nodY = 0;
            if (quiet) return;
            if (scroll.active) {
                eyesY = -.44 * scroll.show;
                eyesX = .42 * sin(scroll.stroke + .35) * scroll.show;
                mouth = .46 * min(1, abs(scroll.drive)) * scroll.show;
                tail = .48 * sin(scroll.stroke - .77) * scroll.show;
            } else if (LatteGesture.keyboard(row) && age > .33 && age < 1.94) {
                peek(look, row, phase, age);
            }
            return;
        }
        double strength = 1 - smooth((now - notice - .35) / .49);
        double eyes = 1 - exp(-dt * 43), head = 1 - exp(-dt * (look == 2 ? 15 : 10));
        gazeX += (watchX * strength - gazeX) * eyes;
        gazeY += (watchY * strength - gazeY) * eyes;
        nodX += (watchX * strength - nodX) * head;
        nodY += (watchY * strength - nodY) * head;
        double glance = pulse(rest, 7.18, 7.54, 8.27, 8.96);
        double listen = pulse(rest, 10.49, 10.78, 11.18, 11.89);
        double sleepy = pulse(rest, 15.45, 16.08, 16.62, 17.12);
        double smile = pulse(now - typed, .25, .42, .56, .843) * smooth((energy - .66) / .37);
        double t = now - delighted;
        nuzzle = pulse(t, .025, .208, .49, .91);
        cheer = t > 0 && t < .98 ? t / .98 : 0;
        double happy = pulse(t, .14, .23, .55, .70);
        double turn = lead * (glance - .65 * listen);
        eyesX = gazeX * .92 + .44 * turn;
        eyesY = -.72 * gazeY + .27 * glance - .19 * listen;
        lookX = nodX * 10 + 5.4 * turn;
        lookY = nodY * 9.5 - 5.2 * glance + 3 * listen + 6 * sleepy - 5.6 * nuzzle + 4.8 * smile;
        tilt = -nodX * 6.9 + 4.8 * turn + lead * nuzzle * (look == 0 ? 10 : 6);
        double twitch = now - flick;
        double alert = pulse(twitch, .015, .105, .156, .293) - .37 * pulse(twitch, .18, .30, .316, .43);
        double answer = pulse(twitch, .11, .20, .23, .36);
        ear = (lead < 0 ? alert : answer) + .49 * glance - .79 * nuzzle;
        otherEar = (lead > 0 ? alert : answer) + .75 * listen - .71 * nuzzle;
        tail = 1.35 * sin(14.4 * cheer) * nuzzle + .42 * turn + .43 * nodX;
        blink = max(happy, max(.72 * sleepy, smile));
        mouth = max(.84 * happy, .67 * smile);
        responding = cheer > 0 || twitch < .43 || smile > 0 || now - notice < .8;
    }

    private void peek(int look, int row, double phase, double t) {
        double weight = 1 - smooth((phase - LatteGesture.CONTACT) / .63);
        int turn = row == LatteGesture.OTHER || row == LatteGesture.SHIFT_RIGHT ? 1 : -1;
        double up = pulse(t, .42, .69, 1.19, 1.58) * weight;
        double perk = pulse(t, .33, .49, .59, .88) * weight;
        eyesX = turn * .39 * up;
        eyesY = .73 * pulse(t, .34, .47, 1.13, 1.51) * weight;
        lookY = -up * (look == 0 ? 12 : 9);
        lookX = turn * 5.3 * up;
        tilt = -turn * 6.5 * up;
        peek = pulse(t, .361, .565, 1.09, 1.225) * weight;
        blink = pulse(t, 1.115, 1.197, 1.255, 1.42) * weight;
        ear = turn < 0 ? perk : -.19 * up;
        otherEar = turn > 0 ? perk : -.19 * up;
        mouth = (look == 2 ? .21 : .48) * up;
        tail = -.56 * pulse(t, .66, 1.06, 1.51, 1.94) * weight;
        responding = weight > 0;
    }

    private static double pulse(double t, double start, double up, double down, double end) {
        return smooth((t - start) / (up - start)) * (1 - smooth((t - down) / (end - down)));
    }
}

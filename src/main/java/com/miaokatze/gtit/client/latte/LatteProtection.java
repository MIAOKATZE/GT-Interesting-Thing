// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

/** One world actor's performance on the server's aid clock. Never replace the weapon signal or locomotion. */
final class LatteProtection {

    private static final long TICK = TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ;
    private final int tailRoot, rightLeg, leftLeg;
    private int kind;
    private double age, bearing, previousTurn, destination, change;
    private boolean alert;
    private long release = Long.MIN_VALUE;
    private double facing;

    LatteProtection(LatteRig rig, int tail) {
        int root = tail;
        while (root >= 0) {
            int parent = rig.bones[root].parent;
            if (parent < 0 || rig.bones[parent].rest[2] >= -1) break;
            root = parent;
        }
        tailRoot = root * 9;
        int right = -1, left = -1;
        for (LatteRig.Bone foot : rig.bones) {
            if (foot.parent < 0 || foot.mask != 0 || foot.rest[1] < .5 || !LatteStance.touchesFloor(foot.mesh))
                continue;
            int leg = rig.bones[foot.parent].parent;
            if (leg < 0 || rig.bones[leg].rest[1] <= foot.rest[1]) continue;
            if (foot.rest[0] < -.25) right = leg;
            if (foot.rest[0] > .25) left = leg;
        }
        rightLeg = right * 9;
        leftLeg = left * 9;
    }

    void sample(int signal, double elapsed, boolean threat, float turn) {
        boolean reset = kind != signal || elapsed < age;
        kind = elapsed >= 0 && Double.isFinite(elapsed) ? signal : 0;
        age = kind == 0 ? 0 : elapsed;
        alert = threat;
        // Positive Minecraft yaw turns toward negative model X.
        double goal = threat && Float.isFinite(turn) ? -turn : 0;
        if (reset || !arrival() || age < 17) {
            previousTurn = destination = goal;
            change = age;
        } else if (LatteStride.delta(destination, goal) != 0) {
            previousTurn = bearing;
            destination = bearing + LatteStride.delta(bearing, goal);
            change = age;
        }
        bearing = previousTurn + (destination - previousTurn) * smooth((age - change) / 2.5);
    }

    boolean arrival() {
        return kind == 1 || kind == 2;
    }

    boolean preparing() {
        return arrival() && alert && age >= 22;
    }

    long elapsed() {
        return Math.round(age * TICK);
    }

    long bodyTime(long time) {
        // Finish on the same neutral frame before the server unlocks combat, including at 30 fps.
        if (time > 22 * TICK) return Math.min(26 * TICK, time + Math.round(.75 * TICK * smooth((age - 22) / 3.25)));
        // The artist's first fully supported pose has a planted sole, a grounded knee and compressed elbows.
        return kind == 2 ? Math.max(time, LattePose.RESCUE_LAND * TICK) : time;
    }

    float orient(float yaw, long now) {
        if (arrival()) {
            double turn = smooth((age - 20.5) / 5.5);
            facing = yaw - bearing;
            release = age >= 24 && Math.abs(bearing) > .5 ? now + Math.round((LattePose.RESCUE_STAND - age) * TICK)
                : Long.MIN_VALUE;
            return (float) (yaw - bearing * turn);
        }
        // The server hands the actor to combat on tick 26. Vanilla's packet interpolation can trail
        // that handoff by several frames. Do not turn back through the owner before facing the enemy.
        if (release == Long.MIN_VALUE || now < release - TICK || now >= release + 4 * TICK) {
            release = Long.MIN_VALUE;
            return yaw;
        }
        return (float) (facing + LatteStride.delta(facing, yaw) * smooth((now - release) / (double) TICK - 3));
    }

    private static double pulse(double t, double start, double high, double hold, double end) {
        return smooth((t - start) / (high - start)) * (1 - smooth((t - hold) / (end - hold)));
    }

    /** Keep the foot contacts in the baked clip. Only the upper branch, ears and tail receive extra motion. */
    void landing(float[] pose, LatteFeeling.Face face, int chest, int tail, LatteArm right, LatteArm left,
        boolean kitten, boolean soldier) {
        double t = age;
        double fall = 1 - smooth((t - 6.8) / 3.6);
        double catchBreath = pulse(t, 6, 7.45, 7.8, 10.4);
        double lift = pulse(t, 7.5, 10.9, 11.6, 16.1);
        double look = pulse(t, 8, 12, 16.8, 21.5);
        double release = pulse(t, 12, 16.8, 17.2, 22.6);
        double gather = pulse(t, 17.5, 19.5, 20.1, 22.9);
        double spring = kitten ? 1.35 : soldier ? .42 : .78;
        double close = kind == 2 ? 1 - smooth(t / 6) : 0;
        double turn = Math.max(-1, Math.min(1, bearing / 60));
        double tip = pulse(t, soldier ? 15.9 : 17, 18.5, 20.5, 24);
        double eyes = pulse(t, 17.75, 19.5, 21.4, 25.2);
        double scan = pulse(t, 18.55, 20.7, 21.4, 25.5);
        double lead = pulse(t, 19.5, 21.5, 22.1, 24.5);
        // The planted knee brakes the descent. The softer kitten rebounds twice, the soldier holds.
        face.left += (float) (-.81 * fall + spring * .87 * lift + .29 * look);
        face.right += (float) (-1.08 * fall + spring * pulse(t, 8.4, 11.5, 12, 15.1) + .22 * look);
        face.nod += (float) (spring * (4.7 * catchBreath - 4.3 * lift + 2.6 * release) - (kitten ? 5 : 1) * look
            + 4 * close);
        face.tilt += (float) ((kitten ? -7 : soldier ? -2 : -4) * look + 3 * release);
        if (alert || Math.abs(bearing) > .5) {
            face.left += (float) (tip * (bearing >= 0 ? 1.14 : -.35));
            face.right += (float) (tip * (bearing < 0 ? 1.14 : -.35));
            face.eye += (float) (turn * 18 * eyes);
            face.turn += (float) (turn * (soldier ? 26 : 19) * scan);
            face.nod += (float) (3.6 * tip);
        } else {
            face.left += (float) (.44 * gather);
            face.right += (float) (.57 * release);
            face.nod += (float) ((soldier ? 5.8 : 2.3) * gather);
        }
        if (chest >= 0) {
            pose[chest] += (float) (spring * (3 * catchBreath - 3.3 * lift + 2.4 * release) + 2 * gather + 6 * close);
            pose[chest + 1] += (float) (turn * (soldier ? 18 : 13) * lead);
            pose[chest + 2] += (float) ((kitten ? -2.2 : -1.1) * lift - turn * 3 * gather);
        }
        if (tail >= 0) {
            // Lift at the base as the knee folds, then let the tip catch up after touchdown.
            pose[tailRoot] += (float) (5.5 * (pulse(t, 6.8, 8.6, 9.5, 12.2) + pulse(t, 16, 18.7, 19.5, 21.4)));
            pose[tail] += (float) (spring * (9 * pulse(t, 5.7, 8.2, 8.55, 12) - 5 * lift));
            pose[tail + 2] += (float) (spring * (8 * release - 7 * look) - turn * 12 * scan);
        }
        // The authored knee releases first. Briefly unweight each boot in turn as it crosses under the hip.
        if (rightLeg >= 0 && leftLeg >= 0) {
            double stride = kitten ? .58 : .83;
            pose[rightLeg + 4] += (float) (stride * pulse(t, 19.5, 20.9, 21.4, 22.6));
            pose[leftLeg + 4] += (float) (stride * pulse(t, 22.6, 23.4, 23.75, 25.15));
        }
        if (right != null && !soldier && !kitten) {
            // Reach out from the heart, then pull the palm back before drawing anything.
            double check = pulse(t, 9.4, 14.5, 16.3, 20.8);
            right.reach(pose, -1.35, -.94, right.span() * .78, check * .87);
        }
        if (left != null && close > 0) left.reach(pose, 3, -left.span() * .76, left.span() * .53, .65 * close);
    }

    /** Ease from the authored salute into the actual observer pose, showing the item at hand contact. */
    double draw() {
        return smooth((age - 22) / 2.5);
    }

    boolean reacting(LattePose base) {
        return kind == 3 || kind == 4 && base == LattePose.IDLE;
    }

    double brace() {
        return kind == 3 ? pulse(age, 0, 2.6, 4.25, 10) : 0;
    }

    void react(float[] pose, LatteFeeling.Face face, int chest, int tail, LatteArm left, Beat beat, Grip grip,
        boolean kitten, boolean soldier, double owner) {
        double t = age;
        if (kind == 4) {
            if (beat != Beat.NONE && beat != Beat.EASE) return;
            double exhale = pulse(t, 0, 6, 7.2, 17);
            double nod = pulse(t, 4, 8, 8.5, 13);
            if (beat != Beat.EASE || grip == Grip.GUN) {
                face.eye += (float) (owner * .56 * pulse(t, 0, 2, 5, 13));
                face.turn += (float) (owner * .84 * exhale);
            }
            face.nod += (float) (soldier ? 7 * nod : -3 * exhale + 6 * nod);
            face.tilt += (float) ((kitten ? 6.2 : soldier ? 0 : 3.1) * exhale);
            face.left += (float) ((kitten ? 1.12 : .35) * exhale);
            face.right += (float) ((kitten ? .93 : .56) * pulse(t, 2, 7, 9, 16));
            if (chest >= 0 && grip == Grip.EMPTY) pose[chest] += (float) (3 * nod - 1.5 * exhale);
            if (tail >= 0) pose[tail + 2] -= (float) ((kitten ? 13 : 7) * exhale);
            return;
        }
        double weight = brace();
        double direction = Math.max(-1, Math.min(1, bearing / 38));
        double watch = pulse(t, -.4, 1.1, 3, 7);
        face.eye += (float) (direction * 16 * watch);
        face.turn += (float) (direction * (soldier ? 13 : 17) * weight);
        face.nod += (float) ((kitten ? -4 : 2) * weight);
        face.left += (float) ((direction > 0 ? .89 : -.57) * watch);
        face.right += (float) ((direction < 0 ? .89 : -.57) * watch);
        if (tail >= 0) pose[tail + 2] += (float) ((kitten ? 17 : 10) * pulse(t, 1, 4, 5, 10));
        // The left hand can shield the owner only while free. Keep a live swing, block or draw intact.
        if (beat != Beat.READY && beat != Beat.NONE || grip != Grip.EMPTY && grip != Grip.BLADE) return;
        if (chest >= 0) {
            pose[chest] += (float) ((soldier ? 3.5 : 6) * weight);
            pose[chest + 1] += (float) ((direction * 8 - 6) * weight);
            pose[chest + 2] += (float) ((kitten ? 6 : 4) * weight);
        }
        if (left != null) left.reach(pose, 3 + .48 * left.span(), -2.3, -.48 * left.span(), weight);
    }
}

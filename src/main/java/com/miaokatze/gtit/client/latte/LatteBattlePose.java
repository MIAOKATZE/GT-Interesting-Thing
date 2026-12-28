// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

/** Secondary movement on the live, world-space rig. Hands follow a weapon, feet keep following the path. */
final class LatteBattlePose {

    private static final long TICK = TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ;
    final LatteArm right, left;
    private final float[] channels;
    private final int chest, tail;
    private long since, carrying, last;
    private int signal, draw;
    private boolean kitten, soldier, settling;
    private float fromAngle, fromElevation;
    private double age, holding, pitch, turn, wound;
    boolean repeat;
    Beat beat = Beat.NONE;
    Grip grip = Grip.EMPTY;
    float elevation, angle;
    int drawStage, socket = -1;

    LatteBattlePose(LatteRig rig) {
        right = LatteArm.find(rig, -1);
        left = LatteArm.find(rig, 1);
        channels = new float[rig.bones.length * 9];
        int spine = rig.palm, tip = -1;
        if (spine >= 0) {
            // Find the common torso above the arm subtree. Ignore unattached props and the unboxing carton.
            while (spine >= 0 && rig.bones[spine].modifier != 0) spine = rig.bones[spine].parent;
            if (spine >= 0) spine = rig.bones[spine].parent;
            for (int i = 0; i < rig.bones.length; i++) {
                LatteRig.Bone bone = rig.bones[i];
                if (bone.rest[1] > rig.height * .5 || bone.rest[2] > -5 || bone.mask != 0) continue;
                int link = i;
                for (int count = 0; count < 4 && link >= 0 && rig.bones[link].rest[2] < -3; count++) {
                    if (count == 3) tip = i;
                    link = rig.bones[link].parent;
                }
            }
        }
        chest = spine * 9;
        tail = tip < 0 ? -1 : rig.bones[tip].parent * 9;
    }

    /** A release restarts the recoil only. A repeated swing restarts its authored body clip too. */
    LattePose begin(LattePose pose, long now, int token, Beat next, Grip item, int style, int duration, float aim,
        float bank, float hurt) {
        if (!overlay(pose)) {
            next = Beat.NONE;
            token = 0;
            item = Grip.EMPTY;
        }
        boolean restart = signal != token || now < last;
        repeat = restart && beat == Beat.SWING && next == Beat.SWING;
        if (restart) {
            // Hold the previous grip across the cut between clips, never across an unequip or a hidden scene.
            settling = socket >= 0 && item == grip
                && now >= last
                && now - last < 5 * TICK
                && (carryingPose(beat) || carryingPose(next));
            if (settling) {
                fromAngle = angle;
                fromElevation = elevation;
                if (left != null) left.remember(channels);
                if (right != null) right.remember(channels);
            }
            if (now < last || grip != item || beat == Beat.NONE || next == Beat.NONE) carrying = now;
            since = next == Beat.AIM && beat == Beat.RELEASE && grip == Grip.BOW && item == grip && now >= last ? since
                : now;
            signal = token;
            draw = duration;
        }
        last = now;
        age = (now - since) / (double) TICK;
        holding = (now - carrying) / (double) TICK;
        beat = next;
        grip = item;
        kitten = style == Form.KITTEN.ordinal();
        soldier = style == Form.SOLDIER.ordinal();
        pitch = limit(aim, 30);
        turn = limit(bank, 24);
        wound = limit(hurt, 1);
        socket = -1;
        if (beat == Beat.SWING) return LattePose.ATTACK;
        if (beat == Beat.STARTLE) return LattePose.WORRY;
        if (beat != Beat.NONE && (pose == LattePose.ATTACK || pose == LattePose.HURT || pose == LattePose.LISTEN))
            return LattePose.IDLE;
        return pose;
    }

    private static boolean carryingPose(Beat beat) {
        return switch (beat) {
            case READY, WARN, RETREAT, STARTLE, EASE -> true;
            default -> false;
        };
    }

    private static boolean overlay(LattePose pose) {
        return switch (pose) {
            case IDLE, WALK, RUN, JUMP, ATTACK, HURT, LISTEN, WORRY -> true;
            default -> false;
        };
    }

    private static double limit(float value, double max) {
        return Float.isFinite(value) ? Math.max(-max, Math.min(max, value)) : 0;
    }

    private static double pulse(double age, double rise, double fall, double end) {
        return smooth(age / rise) * (1 - smooth((age - fall) / (end - fall)));
    }

    /** Use scratch channels so that crossfades never feed yesterday's offsets back into the current sample. */
    float[] overlay(LatteMotion motion, LattePose base) {
        LatteFeeling.Face face = motion.face;
        if (beat == Beat.NONE) {
            if (base == LattePose.RUN || base == LattePose.WALK) {
                double settle = pulse(motion.elapsedTicks(), 2.5, 4, 11);
                double flutter = (kitten ? 1.2 : soldier ? .62 : 1) * (.42 * settle + Math.abs(turn) / 64);
                face.left += (float) (flutter * (turn > 0 ? 1 : .45));
                face.right += (float) (flutter * (turn < 0 ? 1 : .45));
                face.tilt -= (float) (turn * (kitten ? .26 : .14));
                face.eye += (float) (turn * .36);
            }
            return motion.pose;
        }
        System.arraycopy(motion.pose, 0, channels, 0, channels.length);
        double perk = kitten ? 1.22 : soldier ? .63 : 1;
        double strength = smooth(holding / (soldier ? 2.5 : 4.25));
        double peek = pulse(age, 3, 5, 10);
        double tailLift = 0;
        angle = elevation = 0;
        drawStage = -1;
        if (beat != Beat.EASE && beat != Beat.STARTLE) {
            face.nod += (float) (.45 * pitch + 4 * wound);
            face.left -= (float) (.38 * wound);
            face.right -= (float) (.62 * wound);
        }
        switch (beat) {
            case READY -> {
                face.left += (float) (perk * (.34 + .7 * peek));
                face.right += (float) (perk * (.3 + .6 * pulse(age - 2, 3, 4, 10)));
                face.tilt -= (float) (.14 * turn);
                lean(kitten ? 8 : 4, soldier ? 6 : 3, -turn * .12, strength);
                if (grip == Grip.EMPTY) {
                    reach(right, -4.7, -4, 3.7, strength * .82);
                    reach(left, 3.1, -3.2, 4.8, strength * (kitten ? .62 : .9));
                } else carry(strength, 0);
                tailLift = 8 * peek;
            }
            case WARN -> {
                // A blocked lane is a lowered muzzle, not a draw. The eyes still track the obstruction.
                carry(strength, .7);
                lean(3, -4, 3, strength);
                face.nod += (float) (4 * peek);
                face.left += (float) (perk * .65 * peek);
                face.right -= (float) (perk * .34 * peek);
                tailLift = -3;
            }
            case SWING -> {
                double wind = pulse(age, 2.5, 2.8, 4.65);
                double hit = pulse(age - 2.5, 2.2, 3.1, 7.7);
                double arc = pulse(age, 1.5, 7, 11.8);
                // Clear the face at the top of the cut. The kitten plants a second paw a little later.
                reach(
                    right,
                    -4.8 - 1.5 * wind + 3.6 * hit,
                    -4.8 + 5.3 * wind + 3.7 * hit,
                    3.4 + .38 * wind + 3.7 * hit,
                    arc);
                if (kitten && grip == Grip.EMPTY) {
                    double pounce = pulse(age - 3, 2.6, 3.3, 7);
                    reach(left, 3.3 - pounce, -3.4 + 2 * pounce, 3.7 + 3 * pounce, arc);
                    lean(5 * pounce, 5 * hit, -3 * wind, arc);
                }
                face.left += (float) (.78 * perk * wind);
                face.right -= (float) (.64 * perk * hit);
                face.nod += (float) (4 * hit);
                tailLift = perk * (16 * wind - 8 * hit);
                elevation = (float) (48 - 63 * wind + 60 * hit + 40 * pulse(age - 5, 2, 3, 6));
                angle = (float) (-18 * wind + 20 * hit);
            }
            case GUARD -> {
                double catchBlow = pulse(age, 1.3, 1.8, 5);
                double raised = pulse(age + 1, 2, 7, 12);
                reach(left, 1.65, -1.25 - catchBlow, 6.4 - 1.6 * catchBlow, raised);
                reach(right, -3.85, -2.6, 3.35, raised * .84);
                lean(4 - 12 * catchBlow, -12, 5, raised);
                face.tilt += (float) (perk * 7 * peek);
                face.turn -= (float) (10 * peek);
                face.left -= (float) (1.4 * catchBlow);
                face.right -= (float) (1.1 * catchBlow);
                elevation = (float) (-11 * catchBlow);
                angle = 12;
                tailLift = 13 * catchBlow;
            }
            case RETREAT, STARTLE -> {
                boolean flee = beat == Beat.RETREAT;
                double tuck = flee ? smooth((age + 1) / 3) : pulse(age, 1.75, 6, 14);
                lean(10, 6, -6, tuck);
                if (grip == Grip.EMPTY) {
                    reach(right, -1.86, -1.2, 4, tuck);
                    reach(left, 1.64, -.94, 4.15, tuck);
                } else carry(strength, .32 + .36 * tuck);
                face.nod += (float) ((8 - 4 * peek) * tuck);
                face.tilt += (float) (perk * 5 * tuck);
                face.left -= (float) (1.15 * tuck);
                face.right -= (float) (1.55 * tuck);
                tailLift = perk * (18 * peek - 9 * tuck);
            }
            case EASE -> {
                double glance = pulse(age - 2, 5, 9, 19);
                double lower = smooth(age / 10);
                if (grip == Grip.EMPTY) {
                    reach(right, -4.6, -4.5, 3.7, 1 - lower);
                    reach(left, 4.35, -4.5, 3.7, 1 - lower);
                } else carry(strength, lower);
                face.eye += (float) (turn * .55 * pulse(age, 2.5, 9, 16));
                face.turn += (float) (turn * .82 * glance);
                face.nod += (float) (perk * (4 * peek - 6 * glance));
                face.tilt -= (float) (perk * 6 * glance);
                face.right += (float) (perk * .84 * pulse(age - 6, 3, 4, 11));
                face.left += (float) (perk * .64 * pulse(age - 9, 3, 4, 11));
                tailLift = 9 * glance;
            }
            case AIM, RELEASE, LOAD -> tailLift = aim(face, strength, perk);
            default -> {}
        }
        if (settling) {
            double weight = 1 - smooth(age / (beat == Beat.SWING || beat == Beat.GUARD ? 1.4 : soldier ? 2.25 : 3.25));
            if (weight == 0) settling = false;
            else {
                if (left != null) left.settle(channels, weight);
                if (right != null) right.settle(channels, weight);
                angle += (float) (weight * (fromAngle - angle));
                elevation += (float) (weight * (fromElevation - elevation));
            }
        }
        if (tail >= 0) channels[tail + 2] += (float) tailLift;
        LatteArm hand = grip == Grip.SHIELD || grip == Grip.BOW ? left : right;
        if (hand != null && grip != Grip.EMPTY && !(grip == Grip.THROW && beat == Beat.RELEASE && age >= 2))
            socket = hand.socket;
        return channels;
    }

    /** Shoulder-relative targets keep long weapons clear of the head, even when ducking or backing away. */
    private void carry(double strength, double lower) {
        double hold = .45 + .55 * strength;
        switch (grip) {
            case BLADE, THROW -> {
                reach(right, -4.8, -3.65 - 1.45 * lower, 3.95 - lower, hold);
                reach(left, 3.25, -3 - 1.6 * lower, 4.25, .78 * hold);
                elevation = (float) ((grip == Grip.BLADE ? 42 : 58) + 53 * lower);
                angle = (float) (-16 - 11 * lower);
            }
            case BOW -> {
                reach(left, 2.55 + 1.35 * lower, -2.8 - 1.65 * lower, 4.9 - lower, hold);
                reach(right, -1.6 - 2.25 * lower, -2.9 - 1.4 * lower, 4.15 - lower, hold);
                elevation = (float) (14 + 37 * lower);
                angle = (float) (-28 - 15 * lower);
            }
            case GUN, CROSSBOW -> {
                double drop = (soldier ? .32 : .5) + .64 * lower;
                reach(right, -1.7, -1.85 - drop, 3.55, hold);
                reach(left, .48 + drop, -2.85 - 1.9 * drop, 6.2 - drop, hold);
                elevation = (float) (34 * drop);
                angle = (float) (18 + 14 * lower);
            }
            case SHIELD -> {
                reach(left, 2.3 + 1.3 * lower, -1.75 - 2 * lower, 5.7 - lower, hold);
                reach(right, -3.8, -3.75, 3.45, .8 * hold);
                angle = (float) (12 + 22 * lower);
            }
            default -> {}
        }
    }

    private double aim(LatteFeeling.Face face, double strength, double perk) {
        boolean firing = beat == Beat.RELEASE;
        double kick = firing ? pulse(age, .65, .92, soldier ? 3.6 : 5.8) : 0;
        double lower = beat == Beat.LOAD ? smooth(age / 5) : 0;
        double load = beat == Beat.LOAD ? pulse(age / Math.max(8, draw), .38, .53, .96) : 0;
        double brace = strength * (1 - lower);
        double recoil = (soldier ? .58 : 1) * kick;
        double lift = -Math.sin(Math.toRadians(pitch));
        elevation = (float) (pitch * brace + 28 * lower - recoil * 9);
        angle = (float) (load * 13);
        lean(3 + 4 * brace - 6 * recoil, grip == Grip.BOW ? -11 : -3, -4 * load, strength);
        face.left += (float) (perk * (.5 * brace - .46 * kick));
        face.right += (float) (perk * (.27 * brace - .72 * kick));
        face.nod += (float) (7 * lower - 3 * recoil);
        face.tilt -= (float) (perk * (4 * brace - 4 * lower));
        switch (grip) {
            case BOW -> {
                double pull = firing ? 1 : smooth(age / Math.max(4, draw == 0 ? 20 : draw));
                double loose = firing ? smooth(age / 3) : 0;
                reach(left, 1.3, -2.6 + brace * (1.3 + lift * 3), 4.6 + 2.35 * brace, strength);
                reach(right, -1.6 - 1.5 * loose, -2.4 + brace - loose, 5.58 - 2.7 * pull - .55 * loose, strength);
                if (!firing && lower < .4) drawStage = pull < .35 ? 0 : pull < .77 ? 1 : 2;
            }
            case THROW -> {
                double fling = firing ? pulse(age + .5, 2, 2.7, 8) : 0;
                reach(right, -6.7 + 5 * fling, -.4 - 1.6 * fling, 2.75 + 4.8 * fling, strength);
                reach(left, 3.85, -2.7, 4.6 - 2 * fling, strength * .68);
                elevation = (float) (10 + 80 * fling);
            }
            default -> {
                double y = -3.3 + 2.22 * brace + .18 * recoil;
                reach(right, -1.66, y, 3.53 - recoil, strength);
                reach(
                    left,
                    .8 + 1.64 * load,
                    y - .67 + 2.8 * lift * brace - 1.48 * load,
                    6.22 - recoil - 2.65 * load - .8 * lower,
                    strength);
            }
        }
        return perk * (9 * recoil - 4 * lower);
    }

    private void lean(double forward, double yaw, double bank, double strength) {
        if (chest < 0) return;
        channels[chest] += (float) (strength * forward);
        channels[chest + 1] += (float) (strength * yaw);
        channels[chest + 2] += (float) (strength * bank);
    }

    private void reach(LatteArm arm, double x, double y, double z, double strength) {
        if (arm != null) arm.reach(channels, x, y, z, strength);
    }
}

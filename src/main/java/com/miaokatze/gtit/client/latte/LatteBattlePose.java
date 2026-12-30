// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
    final LatteProtection aid;
    final LatteArm right, left;
    private final float[] channels;
    private final int chest, tail;
    private final LatteStance stance;
    private double bend, twist, bank, drop, advance, hips;
    private double oldBend, oldTwist, oldBank, oldDrop, oldAdvance, oldHips;
    private boolean nextCut, backswing, nocking;
    private long since, carrying, planted, last;
    private boolean standing;
    private int signal, draw;
    private boolean kitten, soldier, settling;
    private float fromAngle, fromElevation;
    private double age, holding, pitch, turn, wound;
    boolean repeat;
    Beat beat = Beat.NONE;
    Grip grip = Grip.EMPTY;
    float elevation, angle, bowPull;
    final LatteGunPose gun;
    int drawStage, socket = -1;

    LatteBattlePose(LatteRig rig) {
        right = LatteArm.find(rig, -1);
        left = LatteArm.find(rig, 1);
        channels = new float[rig.bones.length * 9];
        stance = new LatteStance(rig);
        gun = new LatteGunPose(rig);
        int tip = -1;
        if (rig.palm >= 0) {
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
        chest = right == null ? -1 : right.torso * 9;
        tail = tip < 0 ? -1 : rig.bones[tip].parent * 9;
        aid = new LatteProtection(rig, tip);
    }

    /** A release restarts the recoil only. A repeated swing restarts its authored body clip too. */
    LattePose begin(LattePose pose, long now, int token, Beat next, Grip item, int style, int duration, float aim,
        float bank, float hurt) {
        boolean rising = pose == LattePose.RESCUE && aid.preparing() && next == Beat.READY;
        if (!overlay(pose) && !rising) {
            next = Beat.NONE;
            token = 0;
            item = Grip.EMPTY;
        }
        boolean restart = signal != token || now < last;
        repeat = restart && beat == Beat.SWING && next == Beat.SWING && item == Grip.EMPTY;
        if (restart) {
            if (item != Grip.BLADE || now < last || next == Beat.EASE) nextCut = false;
            if (item == Grip.BLADE && next == Beat.SWING) {
                backswing = nextCut;
                nextCut = !nextCut;
            }
            nocking = next == Beat.AIM && beat == Beat.RELEASE && grip == Grip.BOW && item == grip && now >= last;
            // Hold the previous grip across the cut between clips, never across an unequip or a hidden scene.
            settling = socket >= 0 && item == grip
                && item != Grip.GUN
                && now >= last
                && now - last < 5 * TICK
                && (carryingPose(beat) || carryingPose(next));
            if (settling) {
                fromAngle = angle;
                fromElevation = elevation;
                oldBend = bend;
                oldTwist = twist;
                oldBank = bank;
                oldDrop = drop;
                oldAdvance = advance;
                oldHips = hips;
                if (left != null) left.remember(channels);
                if (right != null) right.remember(channels);
            }
            if (now < last || grip != item || beat == Beat.NONE || next == Beat.NONE) carrying = now;
            if (!nocking) since = now;
            signal = token;
            draw = duration;
        }
        if (rising) since = carrying = now - (aid.elapsed() - 22 * TICK);
        boolean plant = next != Beat.NONE && item != Grip.EMPTY
            && pose != LattePose.RESCUE
            && pose != LattePose.WALK
            && pose != LattePose.RUN
            && pose != LattePose.JUMP;
        if (!standing || now < last) planted = now;
        standing = plant;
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
        if (beat == Beat.SWING && grip == Grip.EMPTY) return LattePose.ATTACK;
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
        boolean landing = base == LattePose.RESCUE && aid.arrival();
        boolean reacting = aid.reacting(base) && overlay(base);
        if (beat == Beat.NONE && !landing && !reacting) {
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
        if (landing && beat == Beat.NONE) {
            aid.landing(channels, face, chest, tail, right, left, kitten, soldier);
            return channels;
        }
        double perk = kitten ? 1.22 : soldier ? .63 : 1;
        double strength = smooth(holding / (soldier ? 2.5 : landing ? 3 : 4.25));
        double peek = pulse(age, 3, 5, 10);
        double tailLift = 0;
        angle = elevation = bowPull = 0;
        bend = twist = bank = drop = advance = hips = 0;
        drawStage = -1;
        if (beat != Beat.EASE && beat != Beat.STARTLE) {
            face.nod += (float) (.45 * pitch + 4 * wound);
            face.left -= (float) (.38 * wound);
            face.right -= (float) (.62 * wound);
        }
        if (grip == Grip.GUN) {
            // Leave the live body clip intact. Only the player observer can supply gun and hand transforms.
            elevation = (float) pitch;
            handling = impulse = 0;
            gun.apply(this, age, draw);
            face.nod += (float) (12 * handling - 3 * impulse);
            face.tilt -= (float) (5 * handling);
            face.left -= (float) (.38 * impulse);
            face.right -= (float) (.57 * impulse);
            tailLift = 6 * impulse - 4 * handling;
        } else switch (beat) {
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
                if (grip == Grip.BLADE) {
                    tailLift = cut(face, perk);
                    break;
                }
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
        if (reacting) {
            aid.react(channels, face, chest, tail, left, beat, grip, kitten, soldier, turn);
            if (base == LattePose.IDLE
                && (beat == Beat.READY || beat == Beat.NONE || beat == Beat.AIM || beat == Beat.LOAD)) {
                double shift = aid.brace();
                if (standing) {
                    drop += (kitten ? .86 : .61) * shift;
                    advance += .38 * shift;
                } else if (shift > 0) stance.plant(channels, .95 * shift, .42 * shift, -10 * shift, shift);
            }
        }
        if (settling) {
            double weight = 1 - smooth(age / (beat == Beat.SWING || beat == Beat.GUARD ? 1.4 : soldier ? 2.25 : 3.25));
            if (weight == 0) settling = false;
            else {
                if (left != null) left.settle(channels, weight);
                if (right != null) right.settle(channels, weight);
                angle += (float) (weight * (fromAngle - angle));
                elevation += (float) (weight * (fromElevation - elevation));
                bend += weight * (oldBend - bend);
                twist += weight * (oldTwist - twist);
                bank += weight * (oldBank - bank);
                drop += weight * (oldDrop - drop);
                advance += weight * (oldAdvance - advance);
                hips += weight * (oldHips - hips);
            }
        }
        if (chest >= 0) {
            channels[chest] += (float) bend;
            channels[chest + 1] += (float) twist;
            channels[chest + 2] += (float) bank;
            // Counter the shoulders. Aiming turns the body side-on without looking away from the target.
            face.turn -= (float) (twist * .94);
            face.nod -= (float) (bend * .74);
            face.tilt -= (float) (bank * .65);
            if (standing && base == LattePose.IDLE) {
                double rise = beat == Beat.EASE ? 1 - smooth((age - 4) / 7) : 1;
                double step = Math.min(rise, Math.min(1, (last - planted) / (6D * TICK)));
                double set = smooth(step * 2);
                stance.plant(channels, drop * set, advance * set, hips * set, step);
            }
        }
        if (tail >= 0) channels[tail + 2] += (float) tailLift;
        if (landing) {
            double weight = aid.draw();
            if (weight < 1) for (int i = 0; i < channels.length; i++) {
                double from = motion.pose[i];
                double delta = i % 9 < 3 ? LatteStride.delta(from, channels[i]) : channels[i] - from;
                channels[i] = (float) (from + weight * delta);
            }
            aid.landing(channels, face, chest, tail, right, left, kitten, soldier);
            if (weight < 1) return channels;
        }
        LatteArm hand = grip == Grip.SHIELD || grip == Grip.BOW ? left : right;
        if (hand != null && grip != Grip.EMPTY && !(grip == Grip.THROW && beat == Beat.RELEASE && age >= 2))
            socket = hand.socket;
        return channels;
    }

    /**
     * The guard is already wound up when a hit arrives. Drive the pelvis, chest, elbow, then edge
     * through the centre line in that order. Brake with the off hand and recover below the cut.
     */
    private double cut(LatteFeeling.Face face, double perk) {
        double t = age * (soldier ? 1.14 : kitten ? .94 : 1);
        double wind = pulse(t + .4, 1.15, .78, 2.05);
        double hip = pulse(t, 2.05, 3.35, 7.7);
        double chest = pulse(t - .18, 2.48, 3.55, 8.25);
        double arm = pulse(t - .46, 2.75, 3.95, 8.65);
        double contact = pulse(t - .32, 1.68, 2.12, 4.08);
        double edge = pulse(t - .75, 2.84, 3.8, 8.9);
        double recover = pulse(t - 3.25, 2.25, 2.65, 5.8);
        double speed = soldier ? .86 : kitten ? 1.1 : 1;
        double high = backswing ? 0 : 1;
        double coil = soldier ? 24 : 30;
        lean(
            2 - 5 * wind + speed * (4 * contact + 3 * chest),
            -coil - 12 * wind + (coil + 46) * chest,
            2 + 6 * wind - (7 + 5 * high) * arm,
            1);
        drop = .42 + speed * (.18 * wind + .56 * hip + .12 * contact);
        advance = -.24 - .38 * wind + speed * (1.08 * hip + .48 * contact);
        hips = -7 - 6 * wind + 25 * hip;
        // The hand crosses the body; the sword trails behind and only turns over beyond the target.
        reach(
            right,
            -5.72 - 1.9 * wind + 6.65 * arm - 1.25 * recover,
            -1.45 + (1.65 + 2.35 * high) * wind + (1.65 + high) * contact - (2.7 * high + .3) * arm - .44 * recover,
            3.25 - 1.35 * wind + 1.5 * arm + 3.6 * contact - .38 * recover,
            1);
        reach(left, 2.35 + 4.15 * chest, -2.45 + .9 * wind - .28 * chest, 4.6 + wind - 6.75 * chest, 1);
        elevation = (float) (29 + (24 - 34 * high) * wind
            + (46 + 39 * high) * edge
            + (34 - 20 * high) * contact
            + (11 + 2 * high) * recover);
        angle = (float) (-34 - 39 * wind + (121 + 10 * (1 - high)) * edge + 12 * contact - 9 * recover);
        face.nod += (float) (4 * contact - 2 * wind);
        face.left += (float) (perk * (.8 * wind - .9 * arm));
        face.right -= (float) (perk * (1.45 * contact + .22 * recover));
        return perk * (16 * wind - 15 * arm + 6 * recover);
    }

    /** Shoulder-relative targets keep long weapons clear of the head, even when ducking or backing away. */
    private void carry(double strength, double lower) {
        double hold = .45 + .55 * strength;
        switch (grip) {
            case BLADE -> {
                double ready = hold * (1 - lower);
                lean(2, soldier ? -24 : -30, 2, ready);
                drop = .42 * ready;
                advance = -.24 * ready;
                hips = -7 * ready;
                reach(right, -5.72 + .9 * lower, -1.45 - 3.65 * lower, 3.25 - .3 * lower, hold);
                reach(left, 2.35 + .9 * lower, -2.45 - 2.15 * lower, 4.6 - .5 * lower, hold);
                elevation = (float) (29 + 66 * lower);
                angle = (float) (-34 + 7 * lower);
            }
            case THROW -> {
                reach(right, -4.8, -3.65 - 1.45 * lower, 3.95 - lower, hold);
                reach(left, 3.25, -3 - 1.6 * lower, 4.25, .78 * hold);
                elevation = (float) (58 + 53 * lower);
                angle = (float) (-16 - 11 * lower);
            }
            case BOW -> {
                anchor(3, -21, 2, .36, .1, -7, hold * (1 - lower));
                sight(left, 1.3 + 2.4 * lower, -2.45 - 2 * lower, 5.5 - 1.5 * lower, hold);
                sight(right, -.8 - 3.05 * lower, -2.05 - 2.25 * lower, 3.5 - lower, hold);
                elevation = (float) (16 + 35 * lower);
                angle = (float) (-18 - 25 * lower);
            }
            case CROSSBOW -> {
                anchor(soldier ? 8 : 5, -22, 2, .55, .18, -8, hold * (1 - lower));
                double low = (soldier ? 1.25 : 2) + lower;
                sight(right, -1.9, -low, 3.65, hold);
                sight(left, -.25 + lower, -low - 1.6 - lower, 7.1 - 1.6 * lower, hold);
                elevation = (float) ((soldier ? 14 : 23) + 25 * lower);
                angle = (float) (21 + 16 * lower);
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
        double reload = beat == Beat.LOAD ? age / Math.max(8, draw) : 0;
        double lower = pulse(reload, .18, .73, 1);
        double load = pulse(reload, .38, .53, .96);
        double brace = strength * (1 - lower);
        double recoil = (soldier ? .58 : 1) * kick;
        double lift = -Math.sin(Math.toRadians(pitch));
        elevation = (float) (pitch * brace + 28 * lower - recoil * 9);
        angle = (float) (load * 13);
        face.left += (float) (perk * (.5 * brace - .46 * kick));
        face.right += (float) (perk * (.27 * brace - .72 * kick));
        face.nod += (float) (7 * lower - 3 * recoil);
        face.tilt -= (float) (perk * (4 * brace - 4 * lower));
        switch (grip) {
            case BOW -> {
                double duration = Math.max(4, draw == 0 ? 20 : draw);
                double open = firing ? 1 : smooth(age / Math.min(6, duration * .32));
                double pull = firing ? 1 : smooth((age / duration - .08) / .8);
                // The hand flies back past the cheek. Keep that follow-through into the next nock.
                double loose = firing ? smooth(age / 1.65) : nocking ? 1 - smooth((age - 4) / 3) : 0;
                double tension = pull + (1 - pull) * loose;
                double stretch = nocking ? 1 : open;
                double height = -1.85 + 2.95 * stretch + lift * 3;
                anchor(
                    3 - 4 * tension,
                    -28 - 22 * tension,
                    -3 * tension,
                    .42 + .18 * tension,
                    .2 - .42 * tension,
                    -9 - 6 * tension,
                    strength);
                sight(left, -.96, height + lift * 5, 5.88 + 3.56 * stretch + 1.24 * tension, strength);
                sight(
                    right,
                    -1.72 - 1.36 * loose,
                    height + .18 * tension - .52 * loose,
                    4.82 + 2.38 * stretch - 4.88 * tension - 1.16 * loose,
                    strength,
                    stretch * .36 + .64 * tension);
                face.tilt += (float) (6 * tension);
                face.right -= (float) (perk * .57 * tension);
                elevation = (float) (pitch * brace + 18 * (1 - stretch) - 3 * kick);
                if (!firing) bowPull = (float) pull;
                if (!firing && lower < .4) drawStage = pull < .35 ? 0 : pull < .77 ? 1 : 2;
            }
            case THROW -> {
                lean(3 + 4 * brace - 6 * recoil, -3, -4 * load, strength);
                double fling = firing ? pulse(age + .5, 2, 2.7, 8) : 0;
                reach(right, -6.7 + 5 * fling, -.4 - 1.6 * fling, 2.75 + 4.8 * fling, strength);
                reach(left, 3.85, -2.7, 4.6 - 2 * fling, strength * .68);
                elevation = (float) (10 + 80 * fling);
            }
            default -> {
                if (grip == Grip.CROSSBOW && !firing) bowPull = (float) smooth(age / Math.max(1, draw));
                // Mount the stock once. Only the short kick restarts during automatic fire.
                double mount = 1 - lower;
                double push = pulse(age - .32, .84, 1.21, 4) * (firing ? soldier ? .55 : 1 : 0);
                anchor(
                    (soldier ? 12 : 9) - 6 * push - 4 * lower,
                    -24 + 14 * load - 3 * recoil,
                    3 - 8 * load,
                    (soldier ? .86 : .66) - .19 * push,
                    .5 - .56 * push,
                    -9,
                    strength);
                double y = -3 + 3.45 * mount + lift * 2.6 * mount;
                sight(right, -1.62, y + .29 * recoil, 3.45 - .82 * recoil, strength);
                sight(
                    left,
                    -1.38 + 2.1 * load,
                    y - .28 + 4.35 * lift * mount + .86 * recoil - 1.82 * load,
                    7.8 - .87 * recoil - 3.6 * load - .74 * lower,
                    strength);
                face.turn -= (float) (3 * push);
                face.nod += (float) (3 * push);
                elevation = (float) (pitch * mount + 26 * lower - 9.5 * recoil);
            }
        }
        return perk * (9 * recoil - 4 * lower);
    }

    private void anchor(double forward, double yaw, double roll, double sink, double drive, double hipYaw,
        double weight) {
        lean(forward, yaw, roll, weight);
        drop = weight * sink;
        advance = weight * drive;
        hips = weight * hipYaw;
    }

    /** Undo the torso's ZYX rotation so both hands share the same sight line while the shoulders turn. */
    private void sight(LatteArm arm, double x, double y, double z, double weight) {
        sight(arm, x, y, z, weight, 0);
    }

    private void sight(LatteArm arm, double x, double y, double z, double weight, double draw) {
        if (arm == null) return;
        local(arm, x, y, z, 0);
        arm.reach(channels, grips[0], grips[1], grips[2], weight, draw);
    }

    private final double[] grips = new double[6];

    private double handling, impulse;

    // The native observer supplies every grip, the reach envelope and the shot impulse. Map
    // the same signals into the companion's shoulder girdle without rotating the muzzle twice.
    void firearm(double x, double y, double z, double dx, double dy, double dz, double serviceX, double serviceY,
        double serviceZ, double exchange, double recoil) {
        double span = right.span();
        double separation = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double extension = Math.min(1, separation / span);
        double progress = draw <= 0 ? 0 : Math.min(1, Math.max(0, age / draw));
        // Ease the whole body into the handoff, including clips with a hard on/off blend.
        handling = Math.min(1, Math.max(0, exchange)) * Math.sin(Math.PI * progress);
        impulse = Math.max(0, Math.min(1.25, recoil));
        // A part carried out to the side and down may be beyond two normal arm lengths.
        // Keep the receiver level. Lower the hips under it and turn the free shoulder toward the part.
        double sx = dx + serviceX, sy = dy + serviceY, sz = dz + serviceZ;
        double width = Math.sqrt(sx * sx + sy * sy + sz * sz) / span;
        double low = Math.min(1, Math.max(0, (width - 1.30) / 1.45)) * smooth((sx / span - .55) / .86)
            * smooth(-sy / span)
            * Math.min(1, Math.max(0, exchange));
        double brace = 1 - .38 * handling;
        anchor(
            6 + 5 * extension + 5 * handling - 5 * impulse + 13 * low,
            -(15 + 18 * extension) * brace + 4 * impulse + 8 * low,
            2 - 6 * handling - 35 * low,
            span * (.075 + .079 * handling + .58 * low),
            span * (.058 - .082 * impulse - .045 * handling),
            -9 * brace,
            1);

        // A six-axis hand target assumes Steve's shoulders. Fit the grip to the new reach, with
        // a clear space for the feed in front of the torso. Never translate the pair for a loose part.
        double side = Math.max(-.64 * span, Math.min(.28 * span, x));
        double forward = Math.max(span * .46, Math.min(span * .77, z));
        double rightX = side + (.08 * side - .08 * span) * handling;
        double rightY = y + span * (.029 * impulse - .145 * handling + .73 * low);
        double rightZ = forward + span * (.20 * handling - .115 * impulse);
        twoHands(rightX, rightY, rightZ, dx, dy, dz, serviceX, serviceY, serviceZ);
    }

    void twoHands(double x, double y, double z, double dx, double dy, double dz, double serviceX, double serviceY,
        double serviceZ) {
        local(right, x, y, z, 0);
        local(left, x + dx + serviceX, y + dy + serviceY, z + dz + serviceZ, 3);
        right.grip(channels, grips[0], grips[1], grips[2]);
        left.grip(channels, grips[3], grips[4], grips[5]);
    }

    private void local(LatteArm arm, double x, double y, double z, int i) {
        double rz = Math.toRadians(bank), ry = Math.toRadians(twist), rx = Math.toRadians(bend);
        y += arm.shoulderHeight;
        double lateral = x * Math.cos(rz) + y * Math.sin(rz);
        double vertical = y * Math.cos(rz) - x * Math.sin(rz);
        double forward = z * Math.cos(ry) + lateral * Math.sin(ry);
        grips[i] = lateral * Math.cos(ry) - z * Math.sin(ry);
        grips[i + 1] = vertical * Math.cos(rx) + forward * Math.sin(rx) - arm.shoulderHeight;
        grips[i + 2] = forward * Math.cos(rx) - vertical * Math.sin(rx);
    }

    private void lean(double forward, double yaw, double bank, double strength) {
        bend = strength * forward;
        twist = strength * yaw;
        this.bank = strength * bank;
    }

    private void reach(LatteArm arm, double x, double y, double z, double strength) {
        if (arm != null) arm.reach(channels, x, y, z, strength);
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;

import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

/** Per-appearance timeline. Bones are composed parent-first; a zero scale hides the whole subtree. */
final class LatteMotion {

    static final int PARCEL = 1 << 7;
    private final float[] from;
    final float[] pose;
    private final float[] local = new float[12];
    final float[] transforms;
    final boolean[] visible;
    LatteActorPose actor;
    LatteBattlePose battle;
    LatteProjection.Lens lens;
    private LattePose active;
    private long since;
    private long last;
    private long fade;
    private final Gaze gaze = new Gaze();
    final LatteFeeling.Face face = new LatteFeeling.Face();
    private Mounted mounted;

    // Portrait motion uses game time. Opening a page, pausing and scrubbing a clip must not
    // accumulate any wall-clock drift. Gaze leads the turn, with a slower tilt only on a direct offer.
    static final class Gaze {

        float eyeX, eyeY, headX, headY, tilt;

        void track(LattePose pose, long elapsed, float yaw, float pitch, boolean interested) {
            float reach = switch (pose) {
                case IDLE, SEATED -> 1;
                case WALK, RUN -> .62F;
                case EMERGE -> .75F;
                case WATCH_FLOAT -> .28F;
                case TALK, TALK_SEATED -> .35F;
                case LISTEN, PET, PET_SEATED, TEASE, TEASE_SEATED -> .12F;
                default -> 0;
            };
            float x = limit(yaw, 27) * reach, y = limit(pitch, 13) * reach;
            if (pose == LattePose.WATCH_FLOAT) y += 7;
            if (elapsed < 0) {
                eyeX = headX = x;
                eyeY = headY = y;
                tilt = 0;
                return;
            }
            if (elapsed == 0) return;
            if (eyeX != x || eyeY != y) {
                float weight = fraction(elapsed, 38);
                eyeX += (x - eyeX) * weight;
                eyeY += (y - eyeY) * weight;
            }
            if (headX != x || headY != y) {
                float weight = fraction(elapsed, 108);
                headX += (x - headX) * weight;
                headY += (y - headY) * weight;
            }
            float roll = interested && reach == 1 ? -2.6F : 0;
            if (tilt != roll) tilt += (roll - tilt) * fraction(elapsed, roll == 0 ? 86 : 165);
        }

        private static float limit(float value, float cap) {
            return Float.isFinite(value) ? Math.max(-cap, Math.min(cap, value)) : 0;
        }

        private static float fraction(long elapsed, int ms) {
            return (float) -Math.expm1(-elapsed / (double) (ms * TimelineTimebase.UNITS_PER_MILLISECOND));
        }
    }

    /** One glance per approach. The quiet ear answers a little later, even when she's asleep. */
    static final class Mounted {

        private final LatteSpring turn = new LatteSpring(), nod = new LatteSpring();
        private final double gain;
        private long noticed = -1;
        private boolean near, left, responding;
        private boolean enabled = true;
        private double yaw, pitch;
        double lift, earL, earR;

        Mounted(int style) {
            gain = style == 0 ? 1.16 : style == 2 ? .72 : 1;
        }

        void follow(Gaze gaze, LattePose previous, LattePose next, long now, long delta, boolean interested) {
            if (delta == 0) return;
            boolean resting = enabled && (next == LattePose.IDLE || next == LattePose.SEATED);
            boolean asleep = enabled && sleeping(next);
            if (delta < 0 || delta > TimelineTimebase.fromMilliseconds(400)) {
                // Reopening a window must not replay a missed greeting or fling the hair across her face.
                if (delta < 0) noticed = -1;
                responding = false;
                lift = earL = earR = 0;
                turn.clear();
                nod.clear();
            } else {
                boolean wake = resting && sleeping(previous);
                if (wake || interested && !near
                    && (resting || asleep)
                    && (noticed < 0 || now - noticed >= TimelineTimebase.fromMilliseconds(3200))) {
                    noticed = now;
                    left = gaze.eyeX >= -7;
                    responding = true;
                }
                double t = responding ? (now - noticed) / (double) TimelineTimebase.UNITS_PER_SECOND : 2;
                if (t < 1.15 && (resting || asleep)) {
                    double amount = gain * (asleep ? .44 : 1);
                    earL = amount * flick(t - (left ? 0 : .095));
                    earR = amount * flick(t - (left ? .095 : 0));
                    lift = asleep ? 0 : gain * 4.8 * smooth((t - .07) / .27) * (1 - smooth((t - .49) / .66));
                } else if (responding) {
                    // Yield to an authored gesture, particularly the hand-to-mouth contact.
                    if (t >= 1.15 || Math.abs(earL) + Math.abs(earR) + lift < .001) responding = false;
                    double keep = responding ? 1 - Gaze.fraction(delta, 42) : 0;
                    earL *= keep;
                    earR *= keep;
                    lift *= keep;
                }
                double dt = delta / (double) TimelineTimebase.UNITS_PER_SECOND;
                turn.step(enabled ? drive(gaze.headX - yaw, dt) : 0, dt, 26);
                nod.step(enabled ? drive(gaze.headY - lift - pitch, dt) : 0, dt, 32);
            }
            near = interested;
            yaw = gaze.headX;
            pitch = gaze.headY - lift;
        }

        private double drive(double angle, double dt) {
            return gain * Math.max(-1, Math.min(1, angle / (dt * 150)));
        }

        private static double flick(double t) {
            return smooth(t / .115) * (1 - smooth((t - .15) / .19))
                - .26 * smooth((t - .22) / .13) * (1 - smooth((t - .35) / .18));
        }
    }

    void mounted(int style) {
        if (mounted == null) {
            if (style >= 0) mounted = new Mounted(style);
        } else {
            mounted.enabled = style >= 0;
            if (!mounted.enabled && !mounted.responding && !mounted.turn.moving() && !mounted.nod.moving())
                mounted = null;
        }
    }

    LatteMotion(LatteRig rig) {
        int count = rig.bones.length;
        pose = new float[count * 9];
        from = new float[pose.length];
        transforms = new float[count * 12];
        visible = new boolean[count];
    }

    float elapsedTicks() {
        return (float) (last - since) / TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ;
    }

    private static boolean sleeping(LattePose pose) {
        return pose == LattePose.NAP || pose == LattePose.DOZE;
    }

    private static long blend(LattePose previous, LattePose next) {
        if (sleeping(next)) return TimelineTimebase.fromMilliseconds(680);
        if (next == LattePose.IDLE || next == LattePose.SEATED) {
            if (sleeping(previous)) return TimelineTimebase.fromMilliseconds(390);
            if (previous == LattePose.PET || previous == LattePose.PET_SEATED)
                return TimelineTimebase.fromMilliseconds(260);
        }
        return TimelineTimebase.fromMilliseconds(135);
    }

    void update(LatteRig rig, LattePose next, int gear, long at, float yaw, float pitch, int leadTicks,
        boolean interested) {
        boolean first = active == null || at < last;
        LattePose previous = active;
        if (first || next != active || battle != null && battle.repeat) {
            System.arraycopy(pose, 0, from, 0, pose.length);
            // A handbook opened mid-bite joins the same gesture and must not play it again.
            since = at - TimelineTimebase.fromLegacyTicks20(leadTicks);
            fade = first || at - last > TimelineTimebase.UNITS_PER_SECOND ? 0 : blend(active, next);
            active = next;
        }
        boolean arrival = next == LattePose.RESCUE && battle != null && battle.aid.arrival();
        // A tracking packet or a renderer cache miss can occur halfway through a landing.
        if (arrival) since = at - battle.aid.elapsed();
        long elapsed = Math.max(0, at - since);
        LatteRig.Motion motion = rig.clips.get(next);
        motion.sample(arrival ? battle.aid.bodyTime(elapsed) : elapsed, pose);
        if (next != LattePose.RESCUE && next != LattePose.EMERGE && elapsed < fade) {
            float mix = (float) elapsed / fade;
            blendFrom(from, mix * mix * (3 - 2 * mix));
        }
        if (next == LattePose.EMERGE) {
            // Hold her eyes above the front edge before turning them towards a diagonal caller.
            float age = elapsed / (float) TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ;
            float weight = (float) (smooth((age - 11) / 7) * (1 - smooth((age - LattePose.EMERGE_RELEASE) / 9)));
            yaw *= weight;
            pitch *= weight;
        }
        long delta = first ? -1 : at - last;
        gaze.track(next, arrival ? -1 : delta, yaw, pitch, interested);
        if (mounted != null) mounted.follow(gaze, previous, next, at, delta, interested);
        last = at;
        compose(
            rig,
            next == LattePose.EMERGE ? PARCEL : gear & ~PARCEL,
            mounted,
            1,
            battle == null ? pose : battle.overlay(this, next));
    }

    private void blendFrom(float[] source, float mix) {
        for (int i = 0; i < pose.length; i++) {
            float delta = pose[i] - source[i];
            if (i % 9 < 3 && Math.abs(delta) > 180) delta = (float) LatteStride.delta(source[i], pose[i]);
            pose[i] = source[i] + delta * mix;
        }
    }

    /** Use a separate pair of arms and palm locator. Never advance the live action or send a pet request. */
    void depart(LatteRig rig, LatteMotion live, boolean seated, float phase) {
        double t = Math.max(0, Math.min(1, phase));
        LatteRig.Motion hug = seated ? rig.hugSeated : rig.hug;
        if (hug != null) hug.sample(Math.round(t * hug.duration), pose);
        else {
            // Older packs still have the two-handed grip. Hold it before the first bite.
            rig.clips.get(seated ? LattePose.EAT_SEATED : LattePose.EAT)
                .sample(Math.round((.30 + .10 * smooth((t - .24) / .35)) * TimelineTimebase.UNITS_PER_SECOND), pose);
        }
        float mix = live.active == null ? 1 : (float) smooth(t / .22);
        if (mix < 1) blendFrom(live.pose, mix);
        float keep = 1 - mix;
        gaze.eyeX = live.gaze.eyeX * keep;
        gaze.eyeY = live.gaze.eyeY * keep;
        gaze.headX = live.gaze.headX * keep;
        gaze.headY = live.gaze.headY * keep;
        gaze.tilt = live.gaze.tilt * keep;
        compose(rig, 0, live.mounted, keep);
    }

    void cursor(LatteRig rig, LatteRig.Motion state, double progress, float yaw, float pitch) {
        cursor(rig, state, progress, yaw, pitch, 0);
    }

    void cursor(LatteRig rig, LatteRig.Motion state, double progress, float yaw, float pitch, float turn) {
        lens = null;
        state.sample(Math.round(Math.max(0, Math.min(1, progress)) * state.duration), pose);
        // Orbit the authored root and its camera offset together. The rest of the rig stays in local space.
        if (turn != 0) {
            double radians = Math.toRadians(turn);
            float sin = (float) Math.sin(radians), cos = (float) Math.cos(radians);
            float x = pose[3], z = pose[5];
            pose[1] += turn;
            pose[3] = cos * x + sin * z;
            pose[5] = cos * z - sin * x;
        }
        gaze.track(LattePose.IDLE, -1, yaw, pitch, false);
        // The cursor has its own clock. Never fade from its last contact into a world gesture.
        active = null;
        compose(rig, 0);
    }

    void articulate(LatteRig rig, LatteProjection projection, LatteActorPose.Frame frame) {
        if (actor == null) actor = new LatteActorPose(rig);
        actor.sample(rig, pose, projection, frame);
        gaze.track(LattePose.IDLE, -1, 0, 0, false);
        active = null;
        compose(rig, 0);
        lens = actor.place(this, projection, frame);
    }

    private void compose(LatteRig rig, int gear) {
        compose(rig, gear, mounted, 1);
    }

    private void compose(LatteRig rig, int gear, Mounted details, float weight) {
        compose(rig, gear, details, weight, pose);
    }

    private void compose(LatteRig rig, int gear, Mounted details, float weight, float[] pose) {
        for (int i = 0; i < rig.bones.length; i++) {
            LatteRig.Bone bone = rig.bones[i];
            int q = i * 9;
            visible[i] = (bone.parent < 0 || visible[bone.parent]) && bone.visible(gear)
                && Math.abs(pose[q + 6]) > 0.00001F
                && Math.abs(pose[q + 7]) > 0.00001F
                && Math.abs(pose[q + 8]) > 0.00001F;
            if (!visible[i]) continue;
            compose(bone, q, i * 12, details, weight, pose);
        }
    }

    private void compose(LatteRig.Bone bone, int q, int offset, Mounted details, float weight, float[] pose) {
        float[] rest = bone.rest;
        boolean head = bone.modifier == 1;
        double pitch = rest[3] + pose[q] + (head ? gaze.headY + face.nod : 0);
        double roll = rest[5] + pose[q + 2] + (head ? gaze.tilt + face.tilt : 0);
        if (bone.modifier == LatteRig.Bone.LEFT_EAR || bone.modifier == LatteRig.Bone.RIGHT_EAR) {
            boolean left = bone.modifier == LatteRig.Bone.LEFT_EAR;
            double flick = left ? face.left : face.right;
            pitch -= 8 * flick;
            roll += (left ? 11 : -11) * flick;
        }
        // Secondary movement never enters the clip buffer or the next crossfade. Older rigs omit these tags.
        if (details != null && weight > 0) {
            if (head) pitch -= details.lift * weight;
            else if (bone.modifier == LatteRig.Bone.LEFT_EAR || bone.modifier == LatteRig.Bone.RIGHT_EAR) {
                boolean left = bone.modifier == LatteRig.Bone.LEFT_EAR;
                double ear = (left ? details.earL : details.earR) * weight;
                pitch -= 8 * ear;
                roll += (left ? 11 : -11) * ear;
            } else if (bone.modifier >= LatteRig.Bone.BANGS && bone.modifier <= LatteRig.Bone.BOB) {
                double length = bone.modifier == LatteRig.Bone.BANGS ? .54
                    : bone.modifier == LatteRig.Bone.LOCK ? 1 : .76;
                pitch -= length * 4 * details.nod.position * weight;
                roll -= length * 5 * details.turn.position * weight;
            }
        }
        double rx = Math.toRadians(pitch);
        double ry = Math.toRadians(rest[4] + pose[q + 1] + (head ? gaze.headX + face.turn : 0));
        double rz = Math.toRadians(roll);
        float x = (float) Math.cos(rx), y = (float) Math.cos(ry), z = (float) Math.cos(rz);
        float a = (float) Math.sin(rx), b = (float) Math.sin(ry), c = (float) Math.sin(rz);
        local[0] = z * y;
        local[1] = z * b * a - c * x;
        local[2] = z * b * x + c * a;
        local[4] = c * y;
        local[5] = c * b * a + z * x;
        local[6] = c * b * x - z * a;
        local[8] = -b;
        local[9] = y * a;
        local[10] = y * x;
        for (int k = 0; k < 12; k += 4) {
            local[k] *= pose[q + 6];
            local[k + 1] *= pose[q + 7];
            local[k + 2] *= pose[q + 8];
            local[k + 3] = rest[k / 4] + pose[q + 3 + k / 4]
                - local[k] * rest[0]
                - local[k + 1] * rest[1]
                - local[k + 2] * rest[2];
        }
        if (bone.modifier == 2) {
            local[3] += (gaze.eyeX + face.eye) * 0.006F;
            local[7] -= gaze.eyeY * 0.006F;
        }
        if (bone.parent < 0) {
            System.arraycopy(local, 0, transforms, offset, 12);
            return;
        }
        for (int row = 0; row < 12; row += 4) {
            int j = bone.parent * 12 + row;
            for (int col = 0; col < 4; col++) {
                transforms[offset + row + col] = transforms[j] * local[col] + transforms[j + 1] * local[col + 4]
                    + transforms[j + 2] * local[col + 8]
                    + (col == 3 ? transforms[j + 3] : 0);
            }
        }
    }
}

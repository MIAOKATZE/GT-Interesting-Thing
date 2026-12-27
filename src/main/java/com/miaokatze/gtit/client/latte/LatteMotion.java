// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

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
    LatteProjection.Lens lens;
    private LattePose active;
    private long since;
    private long last;
    private final Gaze gaze = new Gaze();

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

    void update(LatteRig rig, LattePose next, int gear, long at, float yaw, float pitch, int leadTicks,
        boolean interested) {
        boolean first = active == null || at < last;
        if (first || next != active) {
            System.arraycopy(pose, 0, from, 0, pose.length);
            // A handbook opened mid-bite joins the same gesture and must not play it again.
            since = at - TimelineTimebase.fromLegacyTicks20(leadTicks);
            if (first) from[0] = Float.NaN;
            active = next;
        }
        long elapsed = Math.max(0, at - since);
        LatteRig.Motion motion = rig.clips.get(next);
        motion.sample(elapsed, pose);
        long fade = TimelineTimebase.fromMilliseconds(135);
        if (next != LattePose.RESCUE && next != LattePose.EMERGE && elapsed < fade && !Float.isNaN(from[0])) {
            float mix = (float) elapsed / fade;
            mix = mix * mix * (3 - 2 * mix);
            for (int i = 0; i < pose.length; i++) pose[i] = from[i] + (pose[i] - from[i]) * mix;
        }
        if (next == LattePose.EMERGE) {
            // Hold her eyes above the front edge before turning them towards a diagonal caller.
            float age = elapsed / (float) TimelineTimebase.UNITS_PER_LEGACY_TICK_20HZ;
            float weight = (float) (LatteScroll.smooth((age - 11) / 7)
                * (1 - LatteScroll.smooth((age - LattePose.EMERGE_RELEASE) / 9)));
            yaw *= weight;
            pitch *= weight;
        }
        gaze.track(next, first ? -1 : at - last, yaw, pitch, interested);
        last = at;
        compose(rig, next == LattePose.EMERGE ? PARCEL : gear & ~PARCEL);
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
        for (int i = 0; i < rig.bones.length; i++) {
            LatteRig.Bone bone = rig.bones[i];
            int q = i * 9;
            visible[i] = (bone.parent < 0 || visible[bone.parent]) && bone.visible(gear)
                && Math.abs(pose[q + 6]) > 0.00001F
                && Math.abs(pose[q + 7]) > 0.00001F
                && Math.abs(pose[q + 8]) > 0.00001F;
            if (!visible[i]) continue;
            compose(bone, q, i * 12);
        }
    }

    private void compose(LatteRig.Bone bone, int q, int offset) {
        float[] rest = bone.rest;
        boolean head = bone.modifier == 1;
        double rx = Math.toRadians(rest[3] + pose[q] + (head ? gaze.headY : 0));
        double ry = Math.toRadians(rest[4] + pose[q + 1] + (head ? gaze.headX : 0));
        double rz = Math.toRadians(rest[5] + pose[q + 2] + (head ? gaze.tilt : 0));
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
            local[3] += gaze.eyeX * 0.006F;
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

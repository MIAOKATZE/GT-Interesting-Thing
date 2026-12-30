// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;
import static com.miaokatze.gtit.client.latte.LatteStride.*;

/**
 * Per-view secondary performance. Shared resources hold geometry and clips only.
 * A forecast samples a separate LatteMotion and never advances these clocks.
 */
final class LatteActorPose {

    static final class Frame {

        LatteGesture gesture;
        LatteCursorPath path;
        LatteScroll scroll;
        LatteAttention mood;
        int row;
        double phase;
        float yaw, pitch, heading;
        boolean quiet, ribbon, mirror;
        long now;
    }

    private final LatteJoints joints;
    private final LatteStride stride;
    private final LatteSkeleton skeleton;
    private final LatteExpression expression;
    private final float[] local, source, alternate;
    final LatteFraming framing;

    private LatteGesture owner;
    private int previous = -1;
    private long last, transition;
    private double priorPhase, duration, heading, lastAim, turnOffset, dt;
    private boolean blended, moving, following;

    LatteActorPose(LatteRig rig) {
        joints = rig.joints;
        stride = new LatteStride(joints);
        skeleton = new LatteSkeleton(joints);
        expression = new LatteExpression(joints);
        framing = new LatteFraming(joints);
        local = new float[rig.bones.length * 9];
        source = new float[local.length];
        alternate = new float[local.length];
    }

    void sample(LatteRig rig, float[] display, LatteProjection projection, Frame frame) {
        LatteCursorPath path = frame.path;
        boolean rolling = frame.row == LatteGesture.ROLL && frame.scroll.active;
        boolean hit = striking(frame.row);
        boolean orbit = Float.isFinite(frame.heading) && !hit && !rolling;
        double target = Float.isFinite(frame.heading) && !hit ? frame.heading : projection.views[frame.row].yaw;
        int clip = frame.row >= FORWARD && frame.row <= 6 ? FORWARD : frame.row;
        if (clip == BREATHE && !frame.quiet) {
            if (path.dizzy) clip = DIZZY;
            else if (path.stretch) clip = STRETCH;
        }
        boolean reaction = clip == DIZZY || clip == STRETCH;
        double phase = reaction ? path.reactionPhase : frame.phase;
        dt = (frame.now - last) * 1e-9;
        if (previous < 0 || frame.gesture != owner || dt < 0 || dt > .32 || frame.quiet) {
            dt = -1;
            duration = 0;
        } else if (previous != clip || hit && phase < priorPhase) {
            System.arraycopy(local, 0, source, 0, local.length);
            // The path already steers continuously between walking, running
            // and a leap. Only blend the remaining difference from an authored
            // camera. Easing the live yaw again causes a late catch-up snap.
            turnOffset = delta(orbit && following ? lastAim : target, heading);
            transition = Math.max(last, frame.now - 11_111_111L);
            duration = blendTime(previous, clip, path.land);
        }
        double weight = duration == 0 ? 1 : smooth((frame.now - transition) * 1e-9 / duration);
        // A missed frame or a fast chord must still land on the actual down pose.
        if (hit && weight < 1) {
            double elapsed = (frame.now - transition) * 1e-9;
            double left = .060 * (1 - phase / LatteGesture.CONTACT);
            weight = left <= 0 ? 1 : Math.max(weight, smooth(elapsed / (elapsed + left)));
        }
        blended = weight < 1;
        moving = false;
        stride.advance(path, dt, dt < 0 || hit || reaction);
        if (rolling) {
            read(rig.cursor[LatteGesture.KEY], LatteGesture.CONTACT, local);
            LatteRoller.apply(joints, local, frame.scroll);
            if (frame.scroll.leave > 0) {
                read(rig.cursor[BREATHE], frame.scroll.leave * .15, alternate);
                mix(alternate, local, 1 - frame.scroll.leave);
            }
        } else {
            if (reaction) read(clip == DIZZY ? joints.dizzy : joints.stretch, phase, local);
            else sample(rig, clip, phase, local);
            if (!frame.quiet) moving = stride.apply(local, path, clip, phase, false);
            if (clip == LatteGesture.DRAG && path.chaseRun > 0 && !frame.quiet) {
                sample(rig, FORWARD, path.chasePhase, alternate);
                stride.apply(alternate, path, FORWARD, path.chasePhase, true);
                mix(alternate, local, 1 - path.chaseRun);
            }
        }
        if (joints.ribbon >= 0) {
            int j = joints.ribbon;
            if (!frame.ribbon) local[j + 6] = local[j + 7] = local[j + 8] = 0;
            else {
                local[j + 2] -= (float) (path.bank * .34);
                if (hit) local[j] += (float) (Math.sin(phase * Math.PI * 4) * (1 - phase) * 8);
            }
        }
        boolean look = !reaction && !hit
            && !frame.quiet
            && clip != LatteGesture.ROLL
            && clip != 15
            && clip != LatteGesture.LIE
            && clip != LatteGesture.WASH;
        double gaze = Float.isFinite(frame.heading) ? path.gaze : frame.yaw;
        expression.apply(local, frame.mood, look ? gaze : 0, look ? frame.pitch : 0, look ? path.bank : 0);
        if (blended) mix(source, local, weight);

        System.arraycopy(local, 0, display, 0, local.length);
        owner = frame.gesture;
        previous = clip;
        priorPhase = phase;
        last = frame.now;
        // Carry the blend into the camera orbit too. The key itself faces
        // the viewer from its very first visible frame.
        following = orbit;
        lastAim = target;
        heading = blended ? target + turnOffset * (1 - weight) : target;
        expression.follow(display, path, heading, dt, clip == LEAP, frame.quiet);
    }

    private static boolean striking(int clip) {
        return LatteGesture.paw(clip) || LatteGesture.keyboard(clip);
    }

    /**
     * The idle gaze still has a valid heading. Reuse its cell until
     * actual movement, a facial reaction or a change of pose.
     */
    static long period(int row, LatteCursorPath path, LatteAttention mood) {
        if (path.rest < .55 || path.speed > 3
            || path.dizzy
            || path.stretch
            || mood.responding
            || mood.blink > 0
            || Math.abs(mood.ear) > .25
            || Math.abs(mood.otherEar) > .25) return 8_000_000L;
        if (row == 15 && path.rest > 20.4) return 66_000_000L;
        if (row == 0 || row == BREATHE || row == 15) return 33_000_000L;
        return 16_000_000L;
    }

    private static double blendTime(int from, int to, double land) {
        if (striking(to)) return .055;
        if (to == LatteGesture.ROLL) return .107;
        if (from == LatteGesture.ROLL) return .15;
        if (to == LEAP) return .039;
        if (land > 0) return .044;
        if (striking(from)) return .09;
        if (to == LatteGesture.DRAG || to == BRAKE) return .074;
        return to == 15 || to == LatteGesture.RISE ? .16 : .116;
    }

    private static void read(LatteRig.Motion clip, double t, float[] target) {
        clip.sample(Math.round(Math.max(0, Math.min(1, t)) * clip.duration), target);
    }

    private void sample(LatteRig rig, int clip, double phase, float[] target) {
        read(rig.cursor[clip], clip == LEAP ? stride.phase(phase) : phase, target);
        // CAM2 offset the long animal for a fixed lens. A live orbit turns
        // around the hips, not around that authored camera adjustment.
        if (joints.cat) {
            if (clip == FORWARD || clip == LatteGesture.WALK) target[5] -= 15;
            else if (clip == LEAP) target[5] -= 6;
        }
    }

    private void mix(float[] old, float[] next, double weight) {
        for (int j = 0; j < next.length; j += 9) {
            if (joints.prop[j / 9]) continue;
            for (int k = j; k < j + 9; k++) {
                double difference = k < j + 3 ? delta(old[k], next[k]) : next[k] - old[k];
                next[k] = (float) (old[k] + difference * weight);
            }
        }
    }

    LatteProjection.Lens place(LatteMotion motion, LatteProjection projection, Frame frame) {
        boolean flying = previous == LEAP;
        boolean landing = previous == BRAKE && frame.path.land > 0;
        boolean active = moving || blended;
        LatteProjection.Lens lens = framing.camera(projection, frame, dt);
        double lift = flying ? frame.path.lift / (lens.scale * lens.cosPitch) : 0;
        skeleton.solve(motion.transforms, active, active || frame.mood.tail != 0, flying || landing, lift);
        framing.fit(motion, lens, frame, heading, dt);
        return lens;
    }
}

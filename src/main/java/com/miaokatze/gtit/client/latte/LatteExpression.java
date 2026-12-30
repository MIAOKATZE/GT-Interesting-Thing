// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

/**
 * Expression channels are applied before the transition. Spring offsets are
 * applied to a separate display pose, so they cannot feed back into a blend.
 */
final class LatteExpression {

    private final LatteJoints rig;
    private final LatteSpring fringe = new LatteSpring();
    private final LatteSpring side = new LatteSpring();
    private final LatteSpring back = new LatteSpring();
    private final LatteSpring bounce = new LatteSpring();
    private final LatteSpring wind = new LatteSpring();
    private double yaw, height, pitch;

    LatteExpression(LatteJoints rig) {
        this.rig = rig;
    }

    void apply(float[] p, LatteAttention mood, double gaze, double nod, double bank) {
        if (!rig.cat && gaze != 0) {
            float lead = (float) unit(gaze / 21);
            for (LatteJoints.Side s : rig.sides) {
                int u = s.pupil + 3;
                p[u] = p[u] * (1 - Math.abs(lead)) + .94F * lead;
            }
        }
        p[rig.head] += (float) nod;
        p[rig.head + 1] += (float) gaze;
        p[rig.head + 2] -= (float) (bank * (rig.cat ? .38 : .7));
        emote(p, mood);
    }

    private void emote(float[] p, LatteAttention r) {
        int head = rig.head, mouth = rig.mouth, smile = rig.smile;
        p[head] += (float) r.lookY;
        p[head + 1] += (float) r.lookX;
        p[head + 2] += (float) r.tilt;
        p[head + 4] += (float) (r.nuzzle * 1.45);
        for (int i = 0; i < 2; i++) {
            LatteJoints.Side s = rig.sides[i];
            int sign = s.sign;
            double ear = i == 0 ? r.ear : r.otherEar;
            p[s.ear] -= (float) (ear * 8.2);
            p[s.ear + 2] += (float) (sign * ear * 11.8);
            if (!rig.cat) {
                int u = s.pupil;
                p[u + 3] = (float) Math.max(-.94, Math.min(.94, p[u + 3] + r.eyesX));
                p[u + 4] += (float) r.eyesY;
            }
            if (r.peek > 0) {
                // The contact pose has both eyes shut. Lift the lids
                // independently, leading with one eye on the youngest.
                float lead = rig.look == 0 && i == 0 ? .49f : 0;
                float open = (float) ((r.peek - lead) / (1 - lead));
                if (open > (rig.cat ? .38f : .22f)) {
                    int e = s.eye, l = s.lid;
                    p[e + 6] = rig.look == 0 ? 1.06f : 1;
                    p[e + 7] = Math.max(p[e + 7], open * (rig.look == 0 ? 1.05f : 1));
                    p[e + 8] = 1;
                    p[l + 6] = p[l + 7] = p[l + 8] = 0;
                }
            }
            if (r.blink > .01) {
                int e = s.eye, l = s.lid;
                float close = (float) Math.min(1, r.blink * 1.25);
                p[e + 7] *= 1 - close;
                if (close > .79f) {
                    p[e + 6] = p[e + 7] = p[e + 8] = 0;
                    p[l + 6] = p[l + 8] = 1;
                    p[l + 7] = .63f + (close - .79f) * 1.9f;
                }
            }
            if (r.nuzzle <= 0) continue;
            if (rig.cat) {
                // A gentle knead, one wrist at a time, while seated.
                double pad = r.nuzzle * Math.max(0, sign * Math.sin(14.4 * r.cheer));
                p[s.paw + 4] += (float) (3.4 * pad);
                p[s.paw + 5] += (float) (3 * pad);
                p[s.wrist + 4] += (float) (1.7 * pad);
                continue;
            }
            // Kitten clasps both hands, Companion brings one to her collar,
            // Soldier taps the strap. Their planted feet never move.
            boolean both = rig.look == 0;
            if (!both && (rig.look == 1) != (sign > 0)) continue;
            double headroom = Math.max(0, p[head + 4] - p[s.paw + 4] - 21);
            double lift = r.nuzzle * Math.min(headroom, both ? 9.6 : 8.2);
            p[s.paw + 4] += (float) lift;
            double inward = Math.max(0, sign * p[s.paw + 3] - (both ? 5 : 7.8));
            p[s.paw + 3] -= (float) (sign * r.nuzzle * Math.min(8.5, inward));
            p[s.paw + 5] += (float) (r.nuzzle * 2);
            p[s.paw + 2] -= (float) (sign * r.nuzzle * 17);
            p[s.wrist + 4] += (float) (.46 * lift);
            p[s.wrist + 5] += (float) (.36 * lift);
        }
        if (r.mouth > .02) {
            float open = (float) r.mouth;
            if (!rig.cat) {
                float shut = Math.max(0, 1 - 3.4f * open);
                p[smile + 6] *= shut;
                p[smile + 7] *= shut;
            }
            p[mouth + 6] = (float) Math.sqrt(open);
            p[mouth + 7] = open;
            p[mouth + 8] = 1;
        }
        if (r.tail == 0) return;
        for (int i = 1; i < rig.tail.length; i++) {
            double t = i / (rig.tail.length - 1.0);
            int j = rig.tail[i];
            p[j] += (float) (7.2 * t * t * r.tail);
            p[j + 1] += (float) (17 * t * r.tail);
        }
    }

    private static double unit(double x) {
        return Math.min(1, Math.max(-1, x));
    }

    void follow(float[] display, LatteCursorPath path, double heading, double dt, boolean airborne, boolean gentle) {
        if (rig.cat) return;
        int h = rig.head;
        double angle = heading + display[h + 1], y = display[h + 4], tilt = display[h];
        if (dt < 0 || gentle) {
            fringe.clear();
            side.clear();
            back.clear();
            bounce.clear();
            wind.clear();
        } else if (dt > 0) {
            double turn = unit(LatteStride.delta(yaw, angle) / (dt * 575));
            double nod = unit((height - y + .65 * LatteStride.delta(pitch, tilt)) / (dt * 225));
            double run = airborne ? .57 + .35 * Math.sin(path.flight * Math.PI)
                : unit(path.speed / 690 + .16 * path.sprint);
            fringe.step(turn, dt, 41);
            side.step(turn, dt, 28);
            back.step(turn, dt, 22);
            bounce.step(unit(nod + .31 * path.land - .17 * path.braking), dt, 34);
            wind.step(run, dt, 19);
        }
        yaw = angle;
        height = y;
        pitch = tilt;
        if (!fringe.moving() && !side.moving() && !back.moving() && !bounce.moving() && !wind.moving()) return;
        double gain = rig.look == 2 ? .61 : rig.look == 0 ? .9 : 1;
        double front = unit(fringe.position), drift = unit(side.position), trail = unit(back.position);
        double lift = unit(bounce.position), breeze = unit(wind.position);
        for (int i = 0; i < rig.bangs.length; i++) {
            double lane = (i - 2) * .5;
            int b = rig.bangs[i], n = rig.nape[i];
            display[b] += (float) (gain * (-lift * 3.65 - lane * front * 1.7));
            display[b + 2] -= (float) (gain * front * (i == 2 ? 2.6 : 4.7));
            display[n] += (float) (gain * (8.7 * breeze + 5.5 * lift - lane * 5.2 * drift));
            display[n + 2] += (float) (gain * (10.2 * trail + lane * (4.73 * lift + 4.1 * breeze)));
        }
        for (LatteJoints.Side j : rig.sides) {
            int s = j.sign;
            display[j.lock] += (float) (gain * (5.7 * breeze - 4.6 * lift - 3.4 * drift * s));
            display[j.lock + 2] += (float) (gain * s * Math.max(-2.3, 4.9 * lift + 3.5 * breeze - 6.4 * drift * s));
            display[j.strand] += (float) (gain * (8.2 * breeze + 3.8 * lift - 6.3 * s * trail));
            display[j.strand + 2] += (float) (gain * s * Math.max(-3, 5.2 * lift + 5.72 * breeze + 3.8 * s * drift));
        }
        if (rig.whorl >= 0) display[rig.whorl + 2] += (float) (gain * (8 * lift - 5 * front));
    }
}

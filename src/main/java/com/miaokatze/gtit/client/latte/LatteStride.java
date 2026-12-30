// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;

import com.miaokatze.gtit.client.latte.LatteJoints.Side;

/**
 * Secondary motion in local model space. A stance foot stays at the recorded
 * contact, while an airborne paw can reach by shoulder rotation.
 */
final class LatteStride {

    static final int BREATHE = 1, FORWARD = 2, LEAP = 7, BRAKE = 8, DIZZY = 36, STRETCH = 37;
    private static final double RAD = Math.PI / 180;
    private final LatteJoints rig;
    private final int head, spine, chest;
    private final double pad;
    private final LatteSpring tip = new LatteSpring();
    private final LatteSpring pitchLag = new LatteSpring();
    private final LatteSpring ears = new LatteSpring();
    private double spring, flickLag;

    LatteStride(LatteJoints rig) {
        this.rig = rig;
        head = rig.head;
        spine = rig.spine;
        chest = rig.chest;
        pad = rig.cat ? 4.45 : 4.045;
    }

    static double delta(double from, double to) {
        return Math.IEEEremainder(to - from, 360);
    }

    void advance(LatteCursorPath f, double dt, boolean reset) {
        if (reset) {
            tip.clear();
            pitchLag.clear();
            ears.clear();
            spring = flickLag = 0;
            return;
        }
        if (dt <= 0) return;
        double turn = f.bank * .064 + f.wiggle * f.prowl + .36 * f.bat;
        double load = f.land + .65 * f.braking;
        double rise = f.lift / 30 - .8 * load;
        tip.step(turn, dt, 23);
        pitchLag.step(rise, dt, 28);
        ears.step(load, dt, 55);
        spring = pitchLag.position - rise;
        flickLag = load - ears.position;
    }

    private static void move(float[] p, int j, double x, double y, double z) {
        p[j + 3] += (float) x;
        p[j + 4] += (float) y;
        p[j + 5] += (float) z;
    }

    // The limb bones are siblings. Moving only the shoulder would
    // shorten the foreleg during a low takeoff or a fast reach.
    private static void carryArm(float[] p, Side s, double x, double y, double z) {
        move(p, s.arm, x, y, z);
        move(p, s.wrist, x, y, z);
        if (s.cuff >= 0) move(p, s.cuff, x, y, z);
        move(p, s.paw, x, y, z);
    }

    private static void turn(float[] p, int j, double pitch, double yaw, double roll) {
        p[j] += (float) pitch;
        p[j + 1] += (float) yaw;
        p[j + 2] += (float) roll;
    }

    // The pose exporter keeps limb joints as siblings of the spine. A
    // forward bend must carry the distal joints with it, including boots.
    private static void swing(float[] p, int hinge, int j, double degrees) {
        swing(p, hinge, j, degrees, false);
    }

    private static void swing(float[] p, int hinge, int j, double degrees, boolean sideways) {
        double a = degrees * RAD, s = Math.sin(a), c = Math.cos(a) - 1;
        int axis = sideways ? 3 : 4;
        double u = p[j + axis] - p[hinge + axis], v = p[j + axis + 1] - p[hinge + axis + 1];
        p[j + axis] += (float) (c * u - s * v);
        p[j + axis + 1] += (float) (s * u + c * v);
    }

    // Keep the paw inside the measured reach of the sleeve. The elbow
    // bends down and back so the paws can come forward without growing.
    private static void reach(float[] p, Side side, double blend, double down, double ahead) {
        reach(p, side, blend, down, ahead, 0);
    }

    private static void reach(float[] p, Side s, double blend, double down, double ahead, double elbow) {
        double x = s.sign * 2.5;
        double span = Math.sqrt(ahead * ahead + down * down);
        double d = Math.min(span, 22.7);
        double y = -down / span, z = ahead / span;
        double bend = Math.sqrt(12 * 12 - d * d * .25 - x * x * .25);
        // At touchdown turn the elbow out of the way of the pad.
        // Rotate the bend about the shoulder-to-paw line to preserve
        // both link lengths even when the hand is below the sleeve.
        double outward = 0;
        if (elbow > 0) {
            outward = bend * Math.sin(elbow * RAD) / Math.sqrt(d * d + x * x);
            bend *= Math.cos(elbow * RAD);
        }
        double ax = p[s.arm + 3], ay = p[s.arm + 4], az = p[s.arm + 5];
        move(
            p,
            s.paw,
            (ax + x - p[s.paw + 3]) * blend,
            (ay + d * y - p[s.paw + 4]) * blend,
            (az + d * z - p[s.paw + 5]) * blend);
        double half = d * .5 - Math.abs(x) * outward;
        move(
            p,
            s.wrist,
            (ax + x * .5 + s.sign * d * outward - p[s.wrist + 3]) * blend,
            (ay + half * y - bend * z - p[s.wrist + 4]) * blend,
            (az + half * z + bend * y - p[s.wrist + 5]) * blend);
    }

    private void crouch(float[] p, double low, double sway, double land) {
        double dx = (rig.cat ? 4.3 : 3.2) * sway;
        double hip = rig.look == 0 ? 14.5 : 16;
        double dip = rig.cat ? 6.4 * low + .8 * land : low * (p[spine + 4] - hip);
        if (rig.cat) {
            // Lift the rump, drop the chest, keep the nose on the target.
            move(p, spine, dx, -4.2 * low - .6 * land, 0);
            turn(p, spine, 3.1 * low, -1.2 * dx, -3.3 * sway);
            move(p, chest, 0, -dip, 0);
            turn(p, chest, 33 * low, 0, 0);
            move(p, head, -.21 * dx, -dip - 11.4 * low, 9.8 * low);
            turn(p, head, -10 * low, 2 * sway, 2.8 * sway);
        } else {
            move(p, spine, dx, -dip, -1.8 * low);
            turn(p, spine, 0, 7 * sway, 3 * sway);
            move(p, chest, dx, -dip, -1.8 * low);
            turn(p, chest, (53 - p[chest]) * low, -5 * sway, -4 * sway);
            move(p, head, .3 * dx, (hip + 22 - p[head + 4]) * low, (34 - p[head + 5]) * low);
            turn(p, head, (-4 - p[head]) * low, 1.7 * sway, 4 * sway);
        }
        move(p, rig.tail[0], dx, rig.cat ? -4.2 * low - .6 * land : -dip, 0);
        for (Side s : rig.sides) {
            if (rig.cat) {
                move(p, s.arm, 0, -dip, 0);
                move(p, s.wrist, 0, -dip * .67, -1.6 * low);
                move(p, s.cuff, 0, -dip * .33, -.7 * low);
                move(p, s.hip, dx, -4.2 * low - .6 * land, 0);
                move(p, s.knee, dx * .68, -2 * low - land, 3 * low);
                move(p, s.heel, dx * .32, -.6 * low - .8 * land, -2.1 * low);
            } else {
                move(
                    p,
                    s.arm,
                    dx * .61 + 2 * low * s.sign,
                    (hip + 8.4 - p[s.arm + 4]) * low,
                    (15 - p[s.arm + 5]) * low);
                reach(p, s, low, 18, 15);
                move(p, s.hip, dx, -dip, -1.8 * low);
                move(
                    p,
                    s.knee,
                    dx * .38 + s.sign * low * 2,
                    (p[s.foot + 4] + 10.6 + 5 * (1 - low) - p[s.knee + 4]) * low,
                    (p[s.foot + 5] + 8.2 - p[s.knee + 5]) * low);
                turn(p, s.knee, delta(p[s.knee], -142) * low, 0, 0);
            }
        }
    }

    // The hips trace a shallow ellipse over planted hind feet. The rearward
    // stroke is a quarter cycle behind the lateral one, so it reads in profile too.
    private void rockHips(float[] p, double sway, double rock) {
        double dx = (rig.cat ? 1.9 : 1.6) * sway;
        double dy = 3.6 * rock, dz = -3.8 * rock;
        move(p, spine, dx, dy, dz);
        turn(p, spine, rig.cat ? 1.4 * dy : 0, (rig.cat ? -4 : 4) * sway, -3 * sway);
        move(p, rig.tail[0], dx, dy, dz);
        if (!rig.cat) {
            move(p, chest, .4 * dx, dy, .8 * dz);
            turn(p, chest, dy - .5 * dz, 0, 0);
        }
        for (Side s : rig.sides) {
            double weight = sway * s.sign;
            double rise = dy - 1.25 * weight;
            double reach = dz + (rig.cat ? 2.1 : -1.6) * weight;
            move(p, s.hip, dx, rise, reach);
            move(p, s.knee, .55 * dx, .44 * rise, .6 * reach);
            if (rig.cat) move(p, s.heel, .23 * dx, .16 * rise, .20 * reach);
        }
    }

    // The source Leap has an entire preparation and recovery baked into it.
    // Retain only its airborne part. The path owns the flight clock.
    double phase(double flight) {
        return rig.cat ? .18 + .50 * flight : .21 + .57 * flight;
    }

    private void leap(float[] p, double t, double push) {
        double tuck = Math.sin(Math.PI * t);
        double kick = Math.sin(2 * Math.PI * t);
        if (rig.cat) {
            turn(p, spine, -5 * kick, 0, 0);
            turn(p, head, -5 * kick, 0, 0);
            // The shoulders travel forward before they rise. Keep the
            // first part of the launch low, even at a very high speed.
            double stretch = 1 - smooth(t / .48);
            move(p, head, 0, 5 * kick - 14 * stretch, 4 * stretch - 1.5 * tuck);
            move(p, chest, 0, 3.7 * kick - 6 * stretch, 0);
            for (Side s : rig.sides) {
                // Hind legs finish the push, fold under the belly, then
                // uncoil as the forefeet search for the ground.
                move(p, s.arm, 0, 3.7 * kick, 0);
                carryArm(p, s, 0, -6 * stretch, 0);
                double reach = -11 * tuck - 6 * kick + s.sign * 3 * tuck;
                swing(p, s.arm, s.wrist, reach);
                swing(p, s.arm, s.cuff, reach);
                swing(p, s.arm, s.paw, reach);
                double heel = 16 * kick - 5 * tuck;
                swing(p, s.hip, s.knee, heel);
                swing(p, s.hip, s.heel, heel);
                swing(p, s.hip, s.foot, heel);
                turn(p, s.paw, 5 * tuck, 0, 0);
                turn(p, s.foot, 16 * tuck, 0, 0);
            }
        } else {
            // Launch with the shoulders already in front of the hips.
            // The torso opens through the arc rather than reversing to
            // the upright preparation contained in the original clip.
            // As the paws lower, the tucked boots trail behind the
            // hips. Neither sleeve needs to stretch to land forefeet first.
            double dive = smooth((t - .50) / .38);
            double lean = 56 - 8 * tuck - 3 * kick + 20 * dive;
            double front = Math.sin(lean * RAD), up = Math.cos(lean * RAD);
            turn(p, chest, lean - p[chest], 0, 0);
            turn(p, head, 8 * tuck - 5 * kick + 6 * dive, 0, 0);
            move(p, head, 0, p[spine + 4] + 38 * up - p[head + 4], 38 * front - p[head + 5]);
            for (Side s : rig.sides) {
                move(
                    p,
                    s.arm,
                    2 * s.sign,
                    p[spine + 4] + 15 * up - 3 * dive - p[s.arm + 4],
                    18 * front + 3 * dive - p[s.arm + 5]);
                reach(p, s, 1, 14 - 5 * tuck + s.sign * 2 * tuck + 5 * dive, 19 + 4 * tuck - 6 * dive, 69 * dive);
                double angle = ((-40 + 13 * s.sign) * tuck + 17 * kick) * (1 - dive) + 55 * dive;
                double fold = (78 - 11 * s.sign) * tuck * (1 - dive) + 17 * dive;
                swing(p, s.hip, s.knee, angle);
                swing(p, s.hip, s.foot, angle);
                swing(p, s.knee, s.foot, fold);
                turn(p, s.knee, angle + fold, 0, 0);
                turn(p, s.foot, 10 * tuck, 0, 0);
            }
        }
        if (push > 0) crouch(p, push, 0, 0);
    }

    private void run(float[] p, double stride, double sprint, double bank) {
        double beat = Math.sin(2 * stride);
        if (rig.cat) {
            // Preserve the authored four support intervals. Never push
            // a planted paw forward when the cat stretches into a gallop.
            move(p, head, 0, -4.3 * sprint - beat, 2.8 * sprint);
            turn(p, head, -3 * sprint + 2 * beat, 0, -.28 * bank);
            turn(p, spine, 3 * sprint, 0, -.44 * bank);
            move(p, chest, 0, -2.2 * sprint, 0);
            turn(p, chest, 7 * sprint, 0, 0);
            for (Side s : rig.sides) {
                move(p, s.arm, 0, -2.2 * sprint, 0);
                move(p, s.wrist, 0, -1.5 * sprint, 0);
                move(p, s.cuff, 0, -.7 * sprint, 0);
            }
        } else {
            double lean = 12 * sprint;
            turn(p, chest, lean, 0, -.38 * bank);
            move(p, head, 0, -3 * sprint - .6 * beat, .58 * lean);
            turn(p, head, 2 * sprint, 0, -.14 * bank);
            for (Side s : rig.sides) {
                double drive = s.sign * Math.cos(stride);
                carryArm(p, s, 0, -sprint, .23 * lean);
                swing(p, s.arm, s.wrist, drive * 9 * sprint);
                swing(p, s.arm, s.paw, drive * 9 * sprint);
                swing(p, s.wrist, s.paw, -10 * sprint);
            }
        }
    }

    private void bat(float[] p, double bat, boolean chasing) {
        double v = Math.abs(bat);
        turn(p, chest, 2 * v + (chasing ? 8 : 0), -9 * bat, -4 * bat);
        turn(p, head, 3 * v + (chasing ? 7 : 0), 4 * bat, -3.5 * bat);
        if (chasing) move(p, head, 2.6 * bat, -2 * v - 2, 3.8 * v + 3);
        else if (rig.cat) move(p, head, 2.6 * bat, -2 * v, 3.8 * v);
        else move(p, head, 2.6 * bat, .8 * v, -2.8 * v);
        for (Side s : rig.sides) {
            double active = Math.max(0, s.sign * bat);
            if (chasing) {
                if (rig.cat) {
                    // While planted, retain the exact gait sample. Only an
                    // airborne paw can reach ahead of the current stride.
                    double free = smooth((p[s.paw + 4] - pad - 1) / 9);
                    double d = free * active;
                    carryArm(p, s, 0, -3 * d, 4 * d);
                } else {
                    move(p, s.arm, 0, -1, 2 + 2 * active);
                    reach(p, s, .24 + .76 * active, 13 + 4 * active, 20 - active * 4);
                }
                continue;
            }
            double forward = (rig.cat ? 4 : 8) * active + 1.8 * bat * s.sign;
            // The resting paw carries the weight. The other one lifts
            // into a compact arc before pressing down on the light.
            double drop = v + (rig.cat ? 0 : 1.7 * (1 - active));
            // Lead with the shoulder, then angle the sleeve inward. The
            // pad should cover the light even when she faces the viewer.
            double inward = -(rig.cat ? 1.9 : 4.5) * s.sign * active;
            carryArm(p, s, inward, -drop, forward);
            if (!rig.cat && active > 0) {
                swing(p, s.arm, s.wrist, -28 * bat, true);
                swing(p, s.arm, s.paw, -28 * bat, true);
            }
            // Swing to the dot along the existing paw's arc. The target
            // limits rotation; it cannot change the length of the limb.
            double y = p[s.paw + 4] - p[s.arm + 4], z = p[s.paw + 5] - p[s.arm + 5];
            double radius = Math.max(1, Math.sqrt(y * y + z * z));
            double clearance = .6 + (rig.cat ? 1.9 : 1.2) * active;
            double floor = Math.min(.95, Math.max(0, (p[s.arm + 4] - pad - clearance) / radius));
            double sweep = Math.atan2(y, z) + Math.asin(floor);
            double angle = sweep / RAD - 38 * active * (1 - active);
            swing(p, s.arm, s.wrist, angle);
            if (rig.cat) swing(p, s.arm, s.cuff, angle);
            swing(p, s.arm, s.paw, angle);
            turn(p, s.paw, 9 * active, 0, 0);
        }
    }

    boolean apply(float[] p, LatteCursorPath f, int clip, double phase, boolean chase) {
        if (clip == DIZZY) {
            double spin = phase * Math.PI * 8;
            double fade = smooth(phase * 13) * smooth((1 - phase) * 4);
            if (rig.cat) fade *= 1 - smooth((phase - .37) * 8);
            turn(p, head, 5 * fade * Math.sin(spin), 9 * fade * Math.cos(spin), 8 * fade * Math.sin(spin + .86));
            return false;
        }
        if (clip == STRETCH || LatteGesture.keyboard(clip) || LatteGesture.paw(clip)) return false;
        double low = f.prowl, land = f.land, run = chase ? f.chaseRun : f.sprint, stop = f.braking;
        double stride = phase * Math.PI * 2, fly = 0;
        if (clip == LEAP) {
            fly = Math.sin(phase * Math.PI);
            leap(p, phase, 1 - smooth(phase * (rig.cat ? 3.7 : 4.2)));
        } else if (clip == LatteGesture.STALK || clip == BRAKE) {
            low = Math.max(low, Math.max(land, .70 * stop));
            crouch(p, low, f.wiggle * low, land);
            if (f.wiggle != 0 || f.rock != 0) rockHips(p, f.wiggle * low, f.rock * low);
            turn(p, head, 6 * land, 0, -f.bank * .3);
        } else if (clip == FORWARD || clip == LatteGesture.WALK) {
            run(p, stride, run, f.bank);
            if (chase) {
                low = 0;
                bat(p, f.bat, true);
            }
        } else if (clip == LatteGesture.DRAG) {
            crouch(p, low * (rig.cat ? .55 : .92 + .10 * Math.abs(f.bat)), -.14 * f.bat, 0);
            bat(p, f.bat, false);
        } else
            if (clip != BREATHE || (stop <= 0 && !tip.moving() && !pitchLag.moving() && !ears.moving())) return false;
        if (stop > 0 && clip != BRAKE) {
            crouch(p, .29 * stop * (1 - low), 0, 0);
            turn(p, head, -7 * stop, 0, 0);
        }

        // The ear roots move before the tips settle. A sharp landing
        // gets one diminishing flick; repeated turns do not reset a clock.
        for (Side s : rig.sides) {
            double flick = .7 * land * Math.sin(stride * 2 + .37 * s.sign) + .65 * flickLag;
            turn(
                p,
                s.ear,
                -12 * low - 20 * fly - 15 * run + 17 * flick,
                s.sign * 6 * low,
                -s.sign * (8 * low + 5 * run - 5 * flick));
        }
        for (int k = 0; k < rig.tail.length; k++) {
            double u = k / (rig.tail.length - 1.0);
            double wave = clip == BREATHE ? 0 : Math.sin(stride - 2.5 * u);
            double yaw = -8 * f.wiggle + (4 + 5 * run) * wave + f.bank * u - 17 * tip.position;
            double pitch = rig.cat ? -47 * low - 6 * land + 21 * fly * u : 9 * low + 6 * fly;
            // Curve the long tail back towards its tip while the hips draw back.
            // This keeps the camera from pushing planted feet away from an edge.
            if (rig.cat && clip == LatteGesture.STALK) {
                pitch += -4 * low + (36 * u - 21) * f.rock + 3 * f.wiggle * (1 - .6 * u);
            } else pitch += 6 * f.wiggle * (1 - .6 * u);
            turn(p, rig.tail[k], pitch + 6 * stop * wave + 19 * spring * u * u, yaw * u, -6 * f.wiggle);
        }
        return true;
    }
}

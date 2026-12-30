// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteCursorPath.*;
import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LatteCursorPathMotionPropertyTest {

    private static final int[] RATES = { 20, 30, 60, 120, 144, 240 };
    private static final int ACTIVE = LEAP | DIZZY | LASER;

    private static void move(LatteCursorPath p, double dt, double x, double y, double scale, boolean drag, int flags) {
        p.move(
            dt,
            x * scale,
            y * scale,
            128 * scale,
            (int) (1920 * scale),
            (int) (1080 * scale),
            drag,
            false,
            2,
            flags);
    }

    private static boolean coils(double side, double angle, double span, double speed, int packets) {
        LatteCursorPath p = new LatteCursorPath();
        double distance = max(270 * side / 128, min(485 * side / 128, 960 * .215)) * span;
        for (int i = 0; i <= packets; i++) {
            double d = distance * i / packets;
            p.move(
                i == 0 ? 0 : span / (packets * speed),
                480 + d * cos(angle),
                320 + d * sin(angle),
                side,
                960,
                640,
                false,
                false,
                2,
                LEAP);
            if (p.displayRow() == LatteGesture.STALK) return true;
        }
        return false;
    }

    @Test
    void windupRequiresAnUnbrokenSweepMeetingBothThresholds() {
        // Lower clamp, work-area fraction and upper clamp. A fast short
        // stroke or a long sweep at the old speed must stay grounded.
        for (double side : new double[] { 100, 64, 32 }) {
            for (int sector = 0; sector < 8; sector++) {
                for (int packets : new int[] { 1, 3, 8, 17 }) {
                    double angle = sector * PI / 4;
                    assertFalse(coils(side, angle, 1.001, 11.73, packets));
                    assertFalse(coils(side, angle, 1.001, 23.43, packets));
                    assertFalse(coils(side, angle, .999, 30, packets));
                    assertTrue(coils(side, angle, 1.001, 23.45, packets));
                }
            }
        }
    }

    @Test
    void theDistanceBoundaryIsInclusiveButTheSpeedBoundaryIsStrict() {
        // 586 units in 1/16 second is exactly 23.44 gaps/s for a 400-unit gap.
        // Use binary-exact samples to distinguish equality from either adjacent double.
        for (double length : new double[] { nextDown(586D), 586, nextUp(586D) }) {
            var sweep = new LatteCursorSweep();
            sweep.clear();
            assertEquals(length > 586, sweep.sample(.0625, .0625, length, 0, 0, 0, 400, false));
        }
        for (double length : new double[] { nextDown(400D), 400 }) {
            var sweep = new LatteCursorSweep();
            sweep.clear();
            assertEquals(length == 400, sweep.sample(.03125, .03125, 0, length, 0, 0, 400, false));
        }
    }

    @Test
    void ordinaryFlicksStayGroundedAtEveryGuiScaleAndRefreshRate() {
        for (int hz : RATES) {
            for (double scale : new double[] { .25, .5, .75, 1 }) {
                for (double rate : new double[] { 11.73, 17.58, 23.43, 23.45 }) {
                    LatteCursorPath p = new LatteCursorPath();
                    move(p, 0, 380, 510, scale, false, ACTIVE);
                    int steps = (int) ceil(1.1 * hz / rate);
                    int launches = 0, contacts = 0;
                    for (int i = 1; i <= steps + 2 * hz; i++) {
                        double x = 380 + 412.8 * rate * min(steps, i) / hz;
                        move(p, 1D / hz, x, 510, scale, false, ACTIVE);
                        if (rate < 23.44) assertFalse(p.jumping);
                        if (p.tookOff) launches++;
                        if (p.landed) contacts++;
                    }
                    assertEquals(rate > 23.44 ? 1 : 0, launches, rate + " gaps/s at " + hz + " Hz, scale " + scale);
                    assertEquals(launches, contacts);
                }
            }
        }
    }

    @Test
    void aLongWindupLeadsToAFasterMidairCrossingEvenAtTheTravelLimits() {
        // v2.2.5 air times at the floor, a middle distance and the ceiling.
        for (int hz : RATES) {
            for (double[] trip : new double[][] { { 160, .262 }, { 690, .365 }, { 1300, .490 } }) {
                LatteCursorPath p = new LatteCursorPath();
                double dt = 1D / hz, distance = trip[0], oldDuration = trip[1];
                move(p, 0, 285, 420, .5, false, LEAP);
                double start = p.x;
                // Commit the same flick, then let the target settle before takeoff.
                move(p, dt, 1035, 420, .5, false, LEAP);
                assertEquals(LatteGesture.STALK, p.displayRow());
                double launch = 0, landing = 0, middleSpeed = 0;
                for (int i = 1; i <= 2 * hz; i++) {
                    double x = p.x, before = p.flight;
                    move(p, dt, 285 + distance, 420, .5, false, LEAP);
                    if (p.tookOff) launch = i * dt;
                    if (launch == 0) assertEquals(start, p.x, 1e-6);
                    if (before > 0 && before < .5 && p.flight >= .5) middleSpeed = (p.x - x) / (.5 * dt);
                    if (p.landed) {
                        landing = i * dt;
                        break;
                    }
                }
                assertTrue(launch >= .58 && launch <= .66 + dt, "windup " + launch);
                assertEquals(.70, (landing - launch) / oldDuration, .05 + dt / oldDuration);
                // Scaling the old flight clock alone only gives ~1.43x at the apex.
                assertTrue(middleSpeed > 1.6 * distance / oldDuration, "mid-flight speed " + middleSpeed);
                assertEquals(start + distance * .5, p.x, 1e-6);
                assertEquals(0, p.lift);
            }
        }
    }

    @Test
    void aPounceShiftsWeightThreeTimesAndSettlesBeforeTakeoff() {
        for (int hz : RATES) {
            LatteCursorPath p = new LatteCursorPath();
            move(p, 0, 420, 510, .5, false, LEAP);
            double low = 0, high = 0, sway = 0;
            int peaks = 0, side = 0, setbacks = 0;
            boolean loaded = false;
            for (int i = 0; i < hz; i++) {
                move(p, 1D / hz, 1350, 510, .5, false, LEAP);
                if (p.tookOff) break;
                assertEquals(LatteGesture.STALK, p.displayRow());
                sway = p.prowl * p.wiggle;
                low = min(low, sway);
                high = max(high, sway);
                // Count each alternating excursion once, even when many samples share its crest.
                if (abs(sway) > .55 && side * sway <= 0) {
                    peaks++;
                    side = sway > 0 ? 1 : -1;
                }
                if (!loaded && p.rock > .75) {
                    loaded = true;
                    setbacks++;
                }
                if (p.rock < .3) loaded = false;
            }
            assertTrue(p.tookOff && abs(sway) < .3 && !loaded);
            assertEquals(6, peaks, "side shifts at " + hz + " Hz");
            assertEquals(3, setbacks, "setbacks at " + hz + " Hz");
            assertTrue(low < -.8 && high > .8);
        }
    }

    @Test
    void takeoffCommitsToTheArcAndOnlyGroundedFeetCanLaunchAgain() {
        for (int hz : RATES) {
            LatteCursorPath p = new LatteCursorPath();
            move(p, 0, 420, 510, .5, false, LEAP);
            double start = p.x, lift = 0;
            int launches = 0, contacts = 0, touchdown = -1, reload = -1;
            for (int i = 0; i < hz * 3; i++) {
                move(p, 1D / hz, launches == 0 ? 1350 : 300, 510, .5, false, LEAP);
                if (p.tookOff && ++launches == 2) {
                    assertTrue(reload > touchdown);
                    assertEquals(.15, (i - reload) / (double) hz, .02 + 1D / hz);
                }
                if (p.landed && ++contacts == 1) {
                    touchdown = i;
                    assertTrue(p.x > start + (1350 - 420) * .7 * .5);
                }
                if (contacts == 1 && p.displayRow() == LatteGesture.STALK) {
                    if (reload < 0) reload = i;
                    assertTrue(abs(p.wiggle) < .7 && p.rock < .7);
                }
                assertTrue(launches == contacts || launches == contacts + 1);
                assertTrue(p.flight >= 0 && p.flight <= 1);
                assertTrue(p.lift >= 0 && p.lift <= 30);
                if (p.flight > 0) {
                    assertEquals(7, p.displayRow());
                    assertEquals(0, p.wiggle);
                    assertEquals(0, p.rock);
                }
                if (p.landed) assertEquals(1, p.land, 1e-9);
                lift = max(lift, p.lift);
            }
            assertEquals(2, launches);
            assertEquals(launches, contacts);
            assertTrue(lift > 25);
            assertFalse(p.jumping);
        }
    }

    @Test
    void turningDuringAPounceSettlesAtTheNeutralPerchWithoutCrossingIt() {
        // A diagonal return stroke crosses the torso in the air. At rest the pointer has
        // a fixed clearance, just as if the cursor had first appeared at the final point.
        LatteCursorPath neutral = new LatteCursorPath();
        neutral.move(0, 253, 116, 67.5, 432, 243, false, false, 2, ACTIVE);
        for (int hz : RATES) {
            LatteCursorPath p = new LatteCursorPath();
            double previous = Double.POSITIVE_INFINITY;
            int launches = 0, contacts = 0;
            for (int i = 0; i <= hz * 2; i++) {
                double t = i / (double) hz;
                double flick = min(1, i / (double) (hz / 20));
                double away = LatteScroll.smooth((t - .08) / .29);
                double back = LatteScroll.smooth((t - .555) / .39);
                double x = 80 + 192 * flick + 18 * away - 37 * back;
                double y = 135 + 21 * away - 40 * back;
                p.move(i == 0 ? 0 : 1D / hz, x, y, 67.5, 432, 243, false, false, 2, ACTIVE);
                if (p.tookOff) launches++;
                if (p.landed) contacts++;
                if (contacts == 0 || p.jumping || back < 1) continue;
                double distance = hypot(p.x - neutral.x, p.y - neutral.y);
                assertTrue(p.x >= neutral.x - 1e-6, "overshot at " + hz + " Hz by " + (neutral.x - p.x));
                assertTrue(distance <= previous + 1e-6, "moving away at " + hz + " Hz");
                previous = distance;
            }
            assertEquals(1, launches);
            assertEquals(1, contacts);
            assertEquals(0, previous, 1e-6);
        }
    }

    @Test
    void returningLateInTheLongerWindupOnlyCancelsWithinReach() {
        for (int hz : RATES) {
            for (int distance : new int[] { 54, 56 }) {
                LatteCursorPath p = new LatteCursorPath();
                move(p, 0, 320, 420, .5, false, LEAP);
                for (int i = 0; i <= hz / 2; i++) {
                    move(p, 1D / hz, 1250, 420, .5, false, LEAP);
                    assertEquals(LatteGesture.STALK, p.displayRow());
                }
                int launches = 0, contacts = 0;
                for (int i = 0; i < hz; i++) {
                    move(p, 1D / hz, 320 + distance, 420, .5, false, LEAP);
                    if (distance < 55) assertFalse(p.jumping || p.lift != 0 || p.wiggle != 0 || p.rock != 0);
                    if (p.tookOff) launches++;
                    if (p.landed) contacts++;
                }
                assertEquals(distance < 55 ? 0 : 1, launches);
                assertEquals(launches, contacts);
                assertFalse(p.jumping);
            }
        }
    }

    @Test
    void returningBeforeLaunchCancelsAndAChangeOfScreenDoesNotReplayTheJump() {
        for (int mode = 0; mode < 6; mode++) {
            LatteCursorPath p = new LatteCursorPath();
            move(p, 0, 320, 420, .5, false, ACTIVE);
            move(p, .012, 1250, 420, .5, false, ACTIVE);
            assertTrue(p.jumping);
            if (mode == 0) move(p, .03, 320, 420, .5, false, ACTIVE);
            if (mode == 1) move(p, .03, 1250, 420, .5, false, ACTIVE | BUSY);
            if (mode == 2) move(p, .03, 1250, 420, .5, false, 0);
            if (mode == 3) move(p, .45, 400, 420, .5, false, ACTIVE);
            if (mode == 4) move(p, .03, 400, 420, .25, false, ACTIVE);
            if (mode == 5) p.move(.03, 400, 200, 64, 960, 540, false, true, 2, ACTIVE);
            assertFalse(p.jumping || p.landed || p.tookOff || p.dazed);
            assertEquals(0, p.lift);
            assertEquals(0, p.wiggle);
            assertEquals(0, p.rock);
        }
    }

    @Test
    void timedCrossingsAndCirclingHaveOneReactionAndRecover() {
        for (int hz : RATES) {
            for (int mode = 0; mode < 5; mode++) {
                LatteCursorPath p = new LatteCursorPath();
                int cues = 0;
                double previous = -1;
                for (int i = 0; i <= 5 * hz; i++) {
                    double t = min(i / (double) hz, 1.5);
                    double amplitude = mode == 2 ? 65 : 138;
                    double x = mode == 1 ? 900 + 125 * sin(8 * t) : 900 - amplitude * cos(4 * PI * t);
                    double y = mode == 1 ? 430 + 125 * cos(8 * t) : 430;
                    int flags = mode == 3 ? 0 : mode == 4 ? DIZZY | BUSY : DIZZY;
                    move(p, i == 0 ? 0 : 1D / hz, x, y, .5, false, flags);
                    assertNotEquals(LatteGesture.ROLL, p.displayRow());
                    if (p.dazed) cues++;
                    if (p.dizzy) {
                        assertEquals(1, p.displayRow());
                        assertTrue(p.reactionPhase > previous && p.reactionPhase <= 1);
                        previous = p.reactionPhase;
                    }
                }
                assertEquals(mode < 2 ? 1 : 0, cues);
                assertFalse(p.dizzy);
            }
        }
    }

    @Test
    void motionBesideTheBodyAndTwoIsolatedPassesAreNotThreeCrossings() {
        LatteCursorSweep sample = new LatteCursorSweep();
        sample.clear();
        for (int i = 0; i < 12; i++) {
            int sign = i % 2 == 0 ? 1 : -1;
            sample.sample(.08 * i, .055, sign * 180, 0, sign * -90, 54, 400, true);
            assertFalse(sample.pending);
        }
        for (int pair = 0; pair < 4; pair++) {
            sample.sample(1.5 + pair, .05, 180, 0, -90, 0, 400, true);
            sample.sample(1.7 + pair, .05, -180, 0, 90, 0, 400, true);
            assertFalse(sample.pending);
        }
    }

    @Test
    void sweepingThroughTheBodyWorksVerticallyAndDiagonally() {
        for (int hz : RATES) {
            for (int sector = 0; sector < 12; sector++) {
                LatteCursorPath p = new LatteCursorPath();
                LatteAttention attention = new LatteAttention();
                move(p, 0, 840, 460, .5, false, ACTIVE);
                double angle = sector * PI / 6, cx = p.x, cy = p.y + 38 * .72 * .5;
                int starts = 0;
                for (int i = 0; i < 3 * hz; i++) {
                    double t = i / (double) hz, stroke = 69 * sin(4 * PI * min(t, 1.5));
                    double x = cx + stroke * cos(angle), y = cy + stroke * sin(angle);
                    attention.watch(t, x, y, 64, p.rest, !p.jumping && !p.dizzy, true);
                    p.move(1D / hz, attention.targetX, attention.targetY, 64, 960, 540, false, false, 2, ACTIVE);
                    if (p.dazed) starts++;
                }
                assertEquals(1, starts);
            }
        }
    }

    @Test
    void repeatedPhysicalPixelsPreserveTheWalkAfterLeavingAFixation() {
        for (int hz : RATES) {
            for (int scale : new int[] { 1, 2, 3, 4 }) {
                for (int speed : new int[] { 20, 25, 60, 80 }) {
                    LatteCursorPath p = new LatteCursorPath();
                    LatteAttention a = new LatteAttention();
                    for (int i = 0; i < hz * 3; i++) {
                        double t = i / (double) hz;
                        double x = (floor((250 + max(0, t - .5) * speed * .5) * scale) + .5) / scale;
                        a.watch(t, x, 220, 64, p.rest, true, true);
                        p.move(i == 0 ? 0 : 1D / hz, a.targetX, a.targetY, 64, 960, 540, false, false, 2, ACTIVE);
                        assertFalse(p.row >= 2 && p.row <= 6 && p.displayRow() != LatteGesture.WALK);
                        if (t >= 1.75) assertEquals(LatteGesture.WALK, p.displayRow());
                    }
                }
            }
        }
    }

    @Test
    void laserAndToysUseAlternatingStrokesAndKeepTheSameStepWhenSpeedChanges() {
        for (int hz : RATES) {
            for (int chase : new int[] { LASER, TOY, LASER | BLOCK, TOY | BLOCK, 0 }) {
                LatteCursorPath p = new LatteCursorPath();
                double left = 0, right = 0, low = 0, run = 0, before = 0;
                move(p, 0, 660, 440, .25, false, chase);
                for (int i = 1; i <= 2 * hz; i++) {
                    double t = i / (double) hz;
                    move(p, 1D / hz, 740 + 75 * sin(t * 9), 440 + 32 * sin(t * 13), .25, true, chase);
                    if (chase != 0) assertEquals(LatteGesture.DRAG, p.displayRow());
                    else assertNotEquals(LatteGesture.DRAG, p.displayRow());
                    assertTrue(abs(p.bat - before) * hz < 28);
                    before = p.bat;
                    left = min(left, p.bat);
                    right = max(right, p.bat);
                    low = max(low, p.prowl);
                    run = max(run, p.chaseRun);
                }
                if (chase != 0) {
                    assertTrue(low > .45 && left < -.25 && right > .25 && run > .75);
                    for (int i = 0; i < 2 * hz; i++) move(p, 1D / hz, 720, 478, .25, true, chase);
                    assertEquals(0, p.displayPhase() % .5, 1e-8);
                    assertEquals(0, p.chaseRun);
                } else assertEquals(0, low + run);
                move(p, 1D / hz, 720, 478, .25, false, chase);
                assertEquals(0, p.tetherX);
                assertEquals(0, p.tetherY);
                assertEquals(0, p.bat);
            }
        }
    }

    @Test
    void escapedPrizeGetsOnePounceThenReturnsToTheLowChase() {
        for (int hz : RATES) {
            for (int flags : new int[] { LASER | LEAP, TOY | LEAP, LASER, TOY }) {
                LatteCursorPath p = new LatteCursorPath();
                move(p, 0, 300, 460, .5, false, flags);
                int launches = 0, contacts = 0;
                for (int i = 0; i < 2 * hz; i++) {
                    move(p, 1D / hz, i < hz / 2 ? 400 : 1060, 460, .5, true, flags);
                    if (p.tookOff) launches++;
                    if (p.landed) contacts++;
                    if (p.displayRow() == 8) assertTrue(p.prowl > .6);
                }
                assertEquals((flags & LEAP) == 0 ? 0 : 1, launches);
                assertEquals(launches, contacts);
                assertEquals(LatteGesture.DRAG, p.displayRow());
            }
        }
    }

    @Test
    void gaitAndBrakingScaleWithTheGuiRatherThanThePixelCount() {
        for (int hz : RATES) {
            for (int shape : new int[] { 0, BLOCK }) {
                for (double rate : new double[] { 63, 206, 980 }) {
                    double reference = -1;
                    for (double scale : new double[] { .25, .5, 1 }) {
                        LatteCursorPath p = new LatteCursorPath();
                        move(p, 0, 300, 500, scale, false, shape);
                        for (int i = 1; i <= hz; i++) {
                            move(p, 1D / hz, 300 + rate * i / hz, 500, scale, false, shape);
                        }
                        assertEquals(rate < 100 ? LatteGesture.WALK : 4, p.displayRow());
                        if (reference >= 0) assertEquals(reference, p.displayPhase(), 1e-6);
                        reference = p.displayPhase();
                        if (rate > 900) assertTrue(p.sprint > .9);
                        if (rate < 100) assertEquals(0, p.sprint);
                        double brake = 0;
                        for (int i = 0; i < hz; i++) {
                            move(p, 1D / hz, 300 + rate, 500, scale, false, shape);
                            brake = max(brake, p.braking);
                        }
                        if (rate > 900) assertTrue(brake > .25);
                        assertEquals(0, p.speed);
                        assertEquals(0, p.braking);
                    }
                }
            }
        }
    }

    @Test
    void quietWakingStretchesButARealKeyOrButtonInterruptsIt() {
        for (int hz : RATES) {
            LatteCursorPath p = new LatteCursorPath();
            move(p, 0, 660, 440, .5, false, ACTIVE);
            for (int i = 0; i < 22 * hz; i++) move(p, 1D / hz, 660, 440, .5, false, ACTIVE);
            assertEquals(15, p.displayRow());
            move(p, 1D / hz, 662, 440, .5, false, ACTIVE);
            assertEquals(LatteGesture.RISE, p.displayRow());
            for (int i = 0; i < hz; i++) move(p, 1D / hz, 662, 440, .5, false, ACTIVE);
            assertTrue(p.stretch && p.reactionPhase > 0);
            p.wake();
            assertEquals(0, p.rest);
            move(p, 1D / hz, 662, 440, .5, false, ACTIVE | BUSY);
            assertFalse(p.stretch);
            assertEquals(0, p.rest);
        }
    }
}

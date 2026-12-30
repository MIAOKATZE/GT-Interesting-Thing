// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;

import org.junit.jupiter.api.Test;

class LatteCursorPathPropertyTest {

    private static final double FRAME = 1.0 / 60;

    private static LatteCursorPath start(double x, double y) {
        LatteCursorPath path = new LatteCursorPath();
        path.move(0, x, y, 64, 1000, 600, false, false, 2);
        return path;
    }

    private static LatteCursorPath follow(int hz, boolean quiet, int intensity) {
        LatteCursorPath path = start(150, 280);
        for (int i = 0; i < hz / 5; i++) {
            // Exercise a sustained run to a fixed goal, without the independent launch clock.
            path.move(1.0 / hz, 500, 204, 64, 1000, 600, false, quiet, intensity, 0);
        }
        return path;
    }

    @Test
    void pausesHaveTransitionsAndAStoppedDragDoesNotWalkInPlace() {
        for (int hz : new int[] { 20, 60, 144 }) {
            LatteCursorPath p = start(460, 200);
            java.util.Set<Integer> clips = new java.util.HashSet<>();
            for (int i = 0; i < 22 * hz; i++) {
                p.move(1D / hz, 460, 200, 64, 1000, 600, false, false, 2);
                assertTrue(p.displayPhase() >= 0 && p.displayPhase() <= 1);
                if (i < 19 * hz) assertNotEquals(15, p.resting());
                clips.add(p.displayRow());
            }
            assertTrue(
                clips.containsAll(
                    java.util.Arrays.asList(0, 15, LatteGesture.SIT, LatteGesture.WASH, LatteGesture.LIE)));
            assertEquals(15, p.resting());
            p.move(1D / hz, 461, 200, 64, 1000, 600, false, false, 2);
            assertEquals(LatteGesture.RISE, p.displayRow());
            for (int i = 0; i < 2 * hz; i++) p.move(1D / hz, 450, 340, 64, 1000, 600, true, false, 2);
            assertEquals(LatteGesture.DRAG, p.displayRow());
            double planted = p.displayPhase();
            p.move(1D / hz, 450, 340, 64, 1000, 600, true, false, 2);
            assertEquals(planted, p.displayPhase(), 1e-7);
            assertFalse(p.dragFlip);
            for (int i = 0; i < 2 * hz; i++) p.move(1D / hz, 990, 340, 64, 1000, 600, true, false, 2);
            assertTrue(p.dragFlip);
            p.move(.001, p.x - 1, p.y, 64, 1000, 600, true, false, 2);
            assertTrue(p.dragFlip);
            p.move(1D / hz, 140, 340, 64, 1000, 600, true, false, 2);
            assertFalse(p.dragFlip);
            p.reset();
            p.move(0, 450, 200, 64, 1000, 600, false, true, 2);
            for (int i = 0; i < 22 * hz; i++) {
                p.move(1D / hz, 450, 200, 64, 1000, 600, false, true, 2);
                assertEquals(p.row, p.displayRow());
            }
        }
    }

    @Test
    void aFixedGoalHasTheSamePositionAndVelocityAtDifferentFrameRates() {
        for (boolean quiet : new boolean[] { false, true }) {
            for (int energy = 1; energy <= 3; energy++) {
                LatteCursorPath control = follow(30, quiet, energy);
                for (int hz : new int[] { 20, 60, 120, 240 }) {
                    LatteCursorPath sample = follow(hz, quiet, energy);
                    assertEquals(control.x, sample.x, 1e-8);
                    assertEquals(control.y, sample.y, 1e-8);
                    assertEquals(control.vx, sample.vx, 1e-8);
                    assertEquals(control.vy, sample.vy, 1e-8);
                }
            }
        }
        assertTrue(follow(60, false, 3).x > follow(60, false, 1).x);
    }

    @Test
    void nearbyStepsRunAndDistantStepsLeapThenBothSlowDownSitAndSleep() {
        for (int dx : new int[] { -280, -38, 38, 280 }) {
            LatteCursorPath path = start(400, 230);
            path.move(FRAME, 400 + dx, 230, 64, 1000, 600, false, false, 2);
            assertEquals(abs(dx) > 100 ? 7 : 4, path.row);
            assertEquals(dx < 0, path.flip);
            boolean brake = false, stand = false, sit = false;
            for (int i = 0; i < 1320; i++) {
                path.move(FRAME, 400 + dx, 230, 64, 1000, 600, false, false, 2);
                if (abs(dx) > 100 ? path.landed && path.row == 8 : path.braking > 0) brake = true;
                if (brake && path.row == 1) stand = true;
                if (stand && path.row == 0) sit = true;
            }
            assertTrue(sit);
            assertEquals(15, path.row);
            assertEquals(0, path.vx, 0);
            path.move(FRAME, 402 + dx, 230, 64, 1000, 600, false, false, 2);
            assertNotEquals(15, path.row);
        }
    }

    @Test
    void quietFollowDoesNotOvershootOrUseBallisticClips() {
        LatteCursorPath path = start(125, 240);
        double goal = start(740, 240).x;
        for (int i = 0; i < 180; i++) {
            double before = path.x;
            path.move(FRAME, 740, 240, 64, 1000, 600, false, true, 3);
            assertTrue(path.x >= before && path.x <= goal + 1e-8);
            assertNotEquals(7, path.row);
            assertNotEquals(8, path.row);
            assertEquals(0, path.heading);
        }
        assertEquals(goal, path.x, 1e-8);
    }

    @Test
    void directionHasFiveSectorsAndDoesNotChatterAtTheHalfAngle() {
        for (int sector = 0; sector <= 4; sector++) {
            double angle = sector * PI / 4;
            LatteCursorPath path = start(280, 280);
            path.move(FRAME, 280 + 35 * sin(angle), 280 + 35 * cos(angle), 64, 1000, 600, false, false, 2);
            assertEquals(2 + sector, path.row);
        }
        LatteCursorPath path = start(200, 180);
        double px = 200, py = 180;
        for (int i = 0; i < 41; i++) {
            double angle = toRadians(i == 0 ? 16 : i < 21 ? 22.5 + (i % 2 == 0 ? 1 : -1) : 45);
            px += 8 * sin(angle);
            py += 8 * cos(angle);
            path.move(FRAME, px, py, 64, 1000, 600, false, false, 2);
            if (i < 21) assertEquals(2, path.row);
        }
        assertEquals(3, path.row);
    }

    @Test
    void evenAShortFirstStepUsesItsExactBearingRatherThanASectorCenter() {
        for (int hz : new int[] { 20, 60, 240 }) {
            for (double degrees : new double[] { -141.25, -78.5, 16.75, 96.5, 172.25 }) {
                LatteCursorPath path = start(400, 300);
                double angle = toRadians(degrees);
                path.move(1.0 / hz, 400 + 6 * sin(angle), 300 + 6 * cos(angle), 64, 1000, 600, false, false, 2);
                assertEquals(degrees, path.heading, .001);
            }
        }
    }

    @Test
    void aNarrowSweepAcrossTheBackTakesTheShortArcInBothDirections() {
        for (int sign : new int[] { -1, 1 }) {
            LatteCursorPath path = start(500, 540);
            double x = 500, y = 540;
            for (int i = 0; i < 100; i++) {
                double angle = toRadians(sign * (i < 35 ? 178 : -178));
                double stride = i == 0 ? 12 : 4;
                x += stride * sin(angle);
                y += stride * cos(angle);
                float previous = path.heading;
                path.move(FRAME, x, y, 64, 1000, 600, false, false, 2);
                assertEquals(6, path.row);
                assertTrue(abs(path.heading) >= 177.9);
                if (i != 0) assertTrue(abs(IEEEremainder(path.heading - previous, 360)) < 1);
            }
            assertEquals(-178 * sign, path.heading, .01);
        }
    }

    @Test
    void reversingIntoALeapHasTheSameBoundedTurnAtDifferentFrameRates() {
        double control = 0;
        for (int hz : new int[] { 20, 30, 60, 120, 240 }) {
            LatteCursorPath path = start(350, 280);
            path.move(FRAME, 340, 280, 64, 1000, 600, false, false, 2);
            assertEquals(-90, path.heading);
            for (int i = 0; i < hz / 5; i++) {
                float previous = path.heading;
                path.move(1.0 / hz, 650, 280, 64, 1000, 600, false, false, 2);
                assertEquals(7, path.row);
                double step = IEEEremainder(path.heading - previous, 360);
                assertTrue(step > 0 && step <= 820. / hz + .001);
            }
            assertTrue(path.heading > 60 && path.heading < 90);
            if (hz == 20) control = path.heading;
            else assertEquals(control, path.heading, .001);
            for (int i = 0; i < hz / 2; i++) {
                path.move(1.0 / hz, 650, 280, 64, 1000, 600, false, false, 2);
            }
            assertEquals(90, path.heading, 2);
        }
    }

    @Test
    void brakingAndTinyPointerJitterDoNotTurnTheCatAround() {
        for (int hz : new int[] { 20, 60, 240 }) {
            for (int energy = 1; energy <= 3; energy++) {
                LatteCursorPath path = start(100, 280);
                for (int i = 0; i < 2 * hz; i++) {
                    double jitter = i < hz ? 0 : (i % 2 == 0 ? 1 : -1);
                    path.move(1.0 / hz, 880 + jitter, 280, 64, 1000, 600, false, false, energy);
                    assertEquals(90, path.heading, .01);
                }
                path.reset();
                assertEquals(0, path.heading);
            }
        }
    }

    @Test
    void aStationaryPointerIsClearAndTheTetherBringsHerCloserWithoutFallingAsleep() {
        LatteCursorPath path = start(345, 250);
        for (int i = 0; i < 90; i++) path.move(FRAME, 345, 250, 64, 1000, 600, false, false, 2);
        assertTrue(path.x - 345 > 32);
        assertTrue(path.lookX < 0 && path.lookY > 0);
        for (int i = 0; i < 540; i++) path.move(FRAME, 345, 250, 64, 1000, 600, true, false, 2);
        assertTrue(path.x > 345 && path.x - 345 < 24);
        assertEquals(1, path.row);
        path.reset();
        path.move(0, 970, 10, 64, 1000, 600, false, false, 2);
        assertTrue(path.x < 970 - 32);
        assertEquals(0, path.vx, 0);
        assertEquals(0, path.phase, 0);
        assertFalse(path.flip);
    }

    @Test
    void hoveringOnTheSideSwitchBoundaryDoesNotRepeatedlyCrossThePointer() {
        double edge = 1000 - 64 * 1.08;
        LatteCursorPath path = start(edge + 1, 230);
        for (int i = 0; i < 150; i++) {
            double px = edge + (i % 2 == 0 ? -1 : 1);
            path.move(FRAME, px, 230, 64, 1000, 600, false, false, 2);
            assertTrue(path.x < px - 32);
        }
    }

    @Test
    void fringesResizesAndFrameHitchesNeverExposeAnInvalidPose() {
        Random random = new Random(271828);
        LatteCursorPath path = new LatteCursorPath();
        int w = 0, h = 0;
        double side = 0;
        for (int i = 0; i < 5000; i++) {
            if (i % 32 == 0) {
                w = 1 + random.nextInt(1300);
                h = 1 + random.nextInt(800);
                side = 16 + 115 * random.nextDouble();
            }
            double hx = min(side, w) / 2, hy = min(side, h) / 2;
            double dt = i % 11 == 0 ? .54 : random.nextDouble() * .12;
            boolean quiet = random.nextBoolean();
            path.move(
                dt,
                random.nextInt(w + 100) - 50,
                random.nextInt(h + 100) - 50,
                side,
                w,
                h,
                random.nextBoolean(),
                quiet,
                random.nextInt(3) + 1);
            assertTrue(path.x >= hx && path.x <= w - hx);
            assertTrue(path.y >= hy && path.y <= h - hy);
            assertTrue(Double.isFinite(path.vx) && Double.isFinite(path.vy));
            assertTrue(path.phase >= 0 && path.phase <= 1);
            assertTrue(path.row == 15 || path.row >= 0 && path.row <= (quiet ? 6 : 8));
            assertTrue(abs(path.lookX) <= 12 && abs(path.lookY) <= 12);
            assertTrue(abs(path.heading) <= 180);
        }
    }
}

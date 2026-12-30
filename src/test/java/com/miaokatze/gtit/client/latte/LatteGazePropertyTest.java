// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.client.latte.LatteMotion.Gaze;
import com.miaokatze.gtit.client.latte.LatteMotion.Mounted;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

class LatteGazePropertyTest {

    @Test
    void nearEarLeadsTheOtherAndASleepingCatKeepsHerHeadDown() {
        for (int style = 0; style < 3; style++) {
            for (LattePose pose : new LattePose[] { LattePose.IDLE, LattePose.SEATED, LattePose.NAP, LattePose.DOZE }) {
                for (int side : new int[] { -1, 1 }) {
                    Mounted cat = new Mounted(style);
                    Gaze gaze = new Gaze();
                    gaze.eyeX = side * 16;
                    cat.follow(gaze, null, pose, 0, -1, false);
                    long dt = TimelineTimebase.fromMilliseconds(20);
                    for (int frame = 0; frame < 300; frame++) {
                        cat.follow(gaze, pose, pose, (frame + 1) * dt, dt, true);
                        if (frame == 6) assertTrue(side * (cat.earL - cat.earR) > .2);
                        if (frame == 19) assertEquals(pose == LattePose.IDLE || pose == LattePose.SEATED, cat.lift > 3);
                        if (frame >= 58) assertEquals(0, Math.abs(cat.earL) + Math.abs(cat.earR) + cat.lift);
                    }
                }
            }
        }
    }

    @Test
    void wakingIsSilentAndOpeningAnotherWindowDoesNotRewindTheGreeting() {
        Gaze gaze = new Gaze();
        Mounted cat = new Mounted(0);
        long dt = TimelineTimebase.fromMilliseconds(100);
        cat.follow(gaze, null, LattePose.NAP, 0, -1, false);
        cat.follow(gaze, LattePose.NAP, LattePose.SEATED, dt, dt, false);
        cat.follow(gaze, LattePose.SEATED, LattePose.SEATED, 2 * dt, dt, false);
        double ear = cat.earL;
        assertTrue(ear > .9);
        cat.follow(gaze, LattePose.SEATED, LattePose.SEATED, 2 * dt, 0, true);
        assertEquals(ear, cat.earL);
        cat.follow(gaze, LattePose.SEATED, LattePose.SEATED, 7 * dt, 5 * dt, false);
        for (int frame = 8; frame < 32; frame++) {
            cat.follow(gaze, LattePose.SEATED, LattePose.SEATED, frame * dt, dt, frame % 2 == 0);
            assertEquals(0, Math.abs(cat.earL) + Math.abs(cat.earR) + cat.lift);
        }
    }

    private static Gaze follow(int frames) {
        Gaze gaze = new Gaze();
        gaze.track(LattePose.IDLE, -1, 0, 0, false);
        for (int i = 0; i < frames; i++) {
            gaze.track(LattePose.IDLE, TimelineTimebase.fromMilliseconds(120) / frames, 18, -6, true);
        }
        return gaze;
    }

    @Test
    void eyesLeadTheTurnAtEveryFrameRate() {
        Gaze ref = follow(1);
        assertTrue(ref.eyeX > ref.headX && ref.headX > 0 && ref.eyeX < 18);
        assertTrue(ref.eyeY < ref.headY && ref.headY < 0 && ref.eyeY > -6);
        assertTrue(ref.tilt < -1 && ref.tilt > -2);
        for (int n : new int[] { 2, 4, 6, 9, 12, 16, 30 }) {
            Gaze gaze = follow(n);
            assertEquals(ref.eyeX, gaze.eyeX, .00002F);
            assertEquals(ref.eyeY, gaze.eyeY, .00002F);
            assertEquals(ref.headX, gaze.headX, .00002F);
            assertEquals(ref.headY, gaze.headY, .00002F);
            assertEquals(ref.tilt, gaze.tilt, .00002F);
        }
    }

    @Test
    void pausedFramesDoNotAccumulateDriftOrRestartOffers() {
        Gaze gaze = follow(1);
        float head = gaze.headX, eye = gaze.eyeY, tilt = gaze.tilt;
        for (int i = 0; i < 180; i++) gaze.track(LattePose.SEATED, 0, -90, 0, false);
        assertEquals(head, gaze.headX);
        assertEquals(eye, gaze.eyeY);
        assertEquals(tilt, gaze.tilt);
        gaze.track(LattePose.IDLE, -1, -100, 100, false);
        assertEquals(0, gaze.tilt);
        assertEquals(-27, gaze.headX);
        assertEquals(13, gaze.eyeY);
    }

    @Test
    void waitingForABiteUsesTheBreathingClipWithAQuietDownwardGaze() {
        assertEquals(LattePose.IDLE.clip, LattePose.WATCH_FLOAT.clip);
        Gaze gaze = new Gaze();
        for (int pitch = -90; pitch <= 90; pitch++) {
            gaze.track(LattePose.WATCH_FLOAT, -1, 90, pitch, true);
            assertTrue(gaze.headY >= 3 && gaze.headY <= 11);
            assertTrue(Math.abs(gaze.eyeX) < 8);
        }
        gaze.track(LattePose.WATCH_FLOAT, TimelineTimebase.fromMilliseconds(2000), 0, 0, true);
        assertEquals(7, gaze.eyeY, .01);
        assertEquals(0, gaze.tilt, .01);
        gaze.track(LattePose.IDLE, TimelineTimebase.fromMilliseconds(1000), 0, 0, false);
        assertEquals(0, gaze.headY, .01);
    }

    @Test
    void foodAndRescueAnimationHavePriorityEvenWhenAHintIsVisible() {
        for (LattePose pose : new LattePose[] { LattePose.RESCUE, LattePose.EAT, LattePose.ATTACK }) {
            Gaze gaze = follow(1);
            gaze.track(pose, TimelineTimebase.fromMilliseconds(480), 24, -13, true);
            assertEquals(0, gaze.headX, .15);
            assertEquals(0, gaze.eyeY, .01);
            assertEquals(0, gaze.tilt, .01);
        }
        for (String prompt : new String[] { "share", "play", "touch", "chat", "pat" })
            assertTrue(LatteCompanion.interested(prompt));
        for (String prompt : new String[] { null, "far", "full", "unsafe", "busy", "space" })
            assertFalse(LatteCompanion.interested(prompt));
    }
}

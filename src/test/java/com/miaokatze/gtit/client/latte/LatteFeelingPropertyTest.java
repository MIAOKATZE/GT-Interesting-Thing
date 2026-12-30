// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LattePose;

class LatteFeelingPropertyTest {

    @Test
    void aLookPrecedesThreeSecondsOfDotsAndInterruptionsCannotReplayIt() {
        LatteFeeling f = new LatteFeeling();
        LatteFeeling.Face face = new LatteFeeling.Face();
        f.invite(Topic.CRAFT, 500);
        f.sample(face, 0, LattePose.IDLE, 50, 0, 505);
        assertTrue(face.left > face.right && face.eye > 0);
        for (int i = 0; i < 90; i++) {
            f.tick(i + 500, false);
            assertEquals(i >= 10 && i < 70, f.dots(i + 500));
        }
        assertFalse(f.asking());
        f.invite(Topic.HOME, 605);
        f.tick(631, true);
        assertFalse(f.dots(635));
        f.tick(636, false);
        assertFalse(f.asking());
    }

    @Test
    void emotionNeverMovesTheMealGripOrTheRescuePose() {
        LatteFeeling f = new LatteFeeling();
        LatteFeeling.Face face = new LatteFeeling.Face();
        for (int style = 0; style < 3; style++) {
            f.brighten(0);
            f.sample(face, style, LattePose.SEATED, 100, .5F, 46);
            assertTrue(face.nod < -5 && face.left > 0 && face.tilt > 2);
            for (LattePose pose : new LattePose[] { LattePose.EAT, LattePose.EAT_SEATED, LattePose.SERVE,
                LattePose.SERVE_SEATED, LattePose.RESCUE, LattePose.EMERGE, LattePose.ATTACK }) {
                f.sample(face, style, pose, 100, .5F, 46);
                assertEquals(
                    0,
                    Math.abs(face.turn) + Math.abs(face.tilt)
                        + Math.abs(face.nod)
                        + Math.abs(face.left)
                        + Math.abs(face.right)
                        + Math.abs(face.eye));
            }
        }
    }
}

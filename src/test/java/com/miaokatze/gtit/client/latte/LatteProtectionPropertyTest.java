// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

class LatteProtectionPropertyTest {

    @BeforeAll
    static void assets() {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
    }

    private static LatteMotion actor(LatteRig rig) {
        LatteMotion motion = new LatteMotion(rig);
        motion.battle = new LatteBattlePose(rig);
        return motion;
    }

    private static void frame(LatteMotion motion, LatteRig rig, int training, int kind, int t, boolean alert, Beat beat,
        Grip grip) {
        long now = TimelineTimebase.fromLegacyTicks20(90 + t);
        LatteBattlePose battle = motion.battle;
        battle.aid.sample(kind, t, alert, 124);
        LattePose base = kind == 1 || kind == 2 ? LattePose.RESCUE : LattePose.IDLE;
        LattePose pose = battle.begin(base, now, beat.ordinal(), beat, grip, training, 24, 0, 0, 0);
        motion.face.rest();
        motion.update(rig, pose, 0, now, 0, 0, 0, false);
    }

    @Test
    void aLateObserverJoinsTheActualKneelAndReadiesOnlyRealEquipment() throws IOException {
        for (int look = 0; look < 3; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(look);
            for (int training = 0; training < 3; training++) for (int kind : new int[] { 1, 2 }) {
                LatteMotion live = actor(rig);
                for (int t = 0; t < 26; t++) {
                    LatteMotion late = actor(rig);
                    for (LatteMotion m : new LatteMotion[] { live, late }) {
                        frame(m, rig, training, kind, t, true, t >= 22 ? Beat.READY : Beat.NONE, Grip.BLADE);
                        assertEquals(t, m.elapsedTicks(), .0001);
                        assertEquals(kind == 1 && t < 6, m.transforms[7] > .01);
                        if (t < 22) assertEquals(-1, m.battle.socket);
                        if (t == 25) assertEquals(m.battle.right.socket, m.battle.socket);
                    }
                    assertArrayEquals(live.visible, late.visible);
                    for (int b = 0; b < live.visible.length; b++)
                        if (live.visible[b]) for (int j = b * 12; j < b * 12 + 12; j++)
                            assertEquals(live.transforms[j], late.transforms[j], .0001);
                }
                frame(live, rig, training, 0, 26, true, Beat.SWING, Grip.BLADE);
                assertEquals(Beat.SWING, live.battle.beat);
                assertEquals(live.battle.right.socket, live.battle.socket);
                frame(live, rig, training, kind, 25, false, Beat.READY, Grip.BLADE);
                assertEquals(-1, live.battle.socket);
            }
        }
    }

    @Test
    void anInterceptionCannotRestartDrawOrOverrideAnActualWeaponEvent() throws IOException {
        for (int look = 0; look < 3; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(look);
            for (Beat beat : new Beat[] { Beat.AIM, Beat.GUARD, Beat.RELEASE, Beat.SWING, Beat.LOAD }) {
                LatteMotion plain = actor(rig), guarding = actor(rig);
                Grip grip = beat == Beat.GUARD ? Grip.SHIELD : beat == Beat.SWING ? Grip.BLADE : Grip.BOW;
                for (int t = -5; t < 10; t++) {
                    frame(plain, rig, look, 0, t, false, beat, grip);
                    frame(guarding, rig, look, t < 0 ? 0 : 3, t, true, beat, grip);
                    assertEquals(plain.battle.socket, guarding.battle.socket);
                    assertEquals(plain.battle.bowPull, guarding.battle.bowPull);
                    assertEquals(plain.battle.drawStage, guarding.battle.drawStage);
                    assertEquals(plain.battle.angle, guarding.battle.angle);
                    assertEquals(plain.battle.elevation, guarding.battle.elevation);
                    if (t == 3) assertNotEquals(plain.face.eye, guarding.face.eye);
                }
            }
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteWeapons.Fire;
import com.miaokatze.gtit.latte.LatteWeapons.Kind;
import com.miaokatze.gtit.latte.LatteWeapons.Windup;

class LatteVolleyPropertyTest {

    @Test
    void kittenAvoidsGunsAndTinkersRegardlessOfPinnedAppearance() {
        LatteGrowth growth = new LatteGrowth();
        for (Form form : Form.values()) {
            growth.training = form;
            growth.pinned = Form.KITTEN.ordinal();
            for (Kind k : Kind.values()) {
                boolean weapon = k.slot() == LattePack.RANGED || k.slot() == LattePack.MELEE;
                assertEquals(
                    form == Form.KITTEN ? k == Kind.HAND || k == Kind.GT || k == Kind.BOW : weapon,
                    k.permitted(growth.form()),
                    form + "/" + k);
            }
        }
    }

    @Property(tries = 100)
    void onlyBowsAndCrossbowsTakeHalfAsLongAgainOutsideSoldierTraining(@ForAll @IntRange(min = 0, max = 100) int draw) {
        for (Form form : Form.values()) for (Kind k : Kind.values()) {
            boolean bow = k == Kind.BOW || k == Kind.SHORT || k == Kind.LONG || k == Kind.CROSS;
            int expected = form != Form.SOLDIER && bow ? (3 * draw + 1) / 2 : draw;
            assertEquals(expected, LatteCadence.draw(form, k, draw));
            assertEquals(-1, LatteCadence.draw(form, k, -1));
        }
    }

    @Test
    void burstLengthVariesButDoesNotRestartWhenTheTargetChanges() {
        LatteCadence cadence = new LatteCadence();
        long time = 30;
        for (int pause : new int[] { 4, 4, 20, 4, 4, 4, 4, 20, 4, 4, 20 }) {
            assertEquals(pause, cadence.afterShot(Form.COMPANION, Kind.LM12, true, time, 4));
            time += pause;
        }
        for (int shot = 0; shot < 30; shot++, time += 4)
            assertEquals(4, cadence.afterShot(Form.SOLDIER, Kind.LM12, true, time, 4));
        for (int pause : new int[] { 16, 16, 32, 16, 16, 32 }) {
            assertEquals(pause, cadence.afterShot(Form.COMPANION, Kind.QLZ, false, time, 12));
            time += pause;
        }
        assertEquals(100, cadence.afterShot(Form.COMPANION, Kind.NODE, false, time, 100));
    }

    @Property(tries = 100)
    void triggerDisciplineNeverShortensANativeWait(@ForAll @IntRange(min = 1, max = 100) int wait) {
        for (Form form : Form.values()) for (Kind k : Kind.values()) {
            LatteCadence cadence = new LatteCadence();
            long time = 0;
            for (int i = 0; i < 16; i++) {
                int gap = cadence.afterShot(form, k, false, time, wait);
                assertTrue(gap >= wait);
                if (form == Form.SOLDIER || k == Kind.NODE || !k.gun() && k != Kind.CORE && k != Kind.GTMD)
                    assertEquals(wait, gap);
                time += gap;
            }
        }
    }

    @Test
    void ownerInTheLaneLeavesNavigationAloneForEveryChasePhase() {
        for (int phase : new int[] { 0, 4, 8 }) {
            Windup draw = new Windup();
            int attempts = 0;
            for (int t = phase; t < phase + 48; t += 4) {
                assertEquals(Fire.CLOSE, draw.aim(t, t == phase, 20, 8, () -> false));
                if (t % 12 == 0) attempts++;
            }
            assertEquals(4, attempts);
            assertEquals(Fire.DRAW, draw.aim(phase + 48, false, 20, 8, () -> true));
        }
    }

    @Test
    void crossingTheLaneAtReleaseRequiresANewDrawAndNeverPaysForABlockedArrow() {
        Windup draw = new Windup();
        for (int t = 0; t < 20; t += 4) assertEquals(Fire.DRAW, draw.aim(t, false, 20, 8, () -> true));
        assertEquals(Fire.CLOSE, draw.aim(20, false, 20, 8, () -> false));
        for (int t = 24; t < 44; t += 4) assertEquals(Fire.DRAW, draw.aim(t, false, 20, 8, () -> true));
        assertEquals(Fire.RELEASE, draw.aim(44, false, 20, 8, () -> true));
        draw.released(44, 20);
        assertEquals(Fire.DRAW, draw.aim(44, false, 20, 8, () -> true));
        assertEquals(Fire.DRAW, draw.aim(48, true, 0, 8, () -> true));
    }

    @Property(tries = 180)
    void nativeAndEncounterCooldownOverlapInsteadOfAddingOrBypassingEachOther(
        @ForAll @IntRange(min = 0, max = 100) int agility, @ForAll @IntRange(min = 0, max = 100) int delay,
        @ForAll @IntRange(min = 0, max = 100) int wait) {
        LatteGrowth g = new LatteGrowth();
        g.agility = agility;
        assertTrue(g.start(4, 9));
        int step = LatteEncounter.interval(g);
        Windup draw = new Windup();
        int due = delay;
        int shots = 0;
        for (int t = 0; t <= 600;) {
            Fire state = draw.aim(t, false, delay, step, () -> true);
            if (t < due) {
                assertEquals(Fire.DRAW, state);
                t += 4;
            } else {
                assertEquals(Fire.RELEASE, state);
                draw.released(t, wait);
                shots++;
                due = t + Math.max(step, wait);
                t += step;
            }
        }
        assertTrue(shots >= 5);
    }

    @Test
    void soldierBenefitsOnlyFromRangedFireAtEveryPowerLevel() {
        LatteGrowth g = new LatteGrowth();
        assertTrue(g.start(4, 9));
        for (int power = 0; power <= LatteGrowth.MAX; power++) {
            g.power = power;
            int base = 9 + power / 6;
            for (Form form : Form.values()) {
                g.training = form;
                int boosted = Math.round(base * 1.25F);
                assertEquals(form == Form.SOLDIER ? boosted : base, LatteEncounter.force(g, true));
                assertEquals(base, LatteEncounter.force(g, false));
            }
        }
    }

    @Test
    void aLastArrowCanEndTheMatchWithoutAnExtraShotOrAFasterScriptedTempo() {
        LatteGrowth g = new LatteGrowth();
        g.training = Form.SOLDIER;
        g.power = g.guard = g.agility = g.bond = LatteGrowth.MAX;
        assertTrue(g.start(4, 9));
        assertEquals(18, LatteEncounter.interval(g));
        int force = LatteEncounter.force(g, true);
        assertEquals(31, force);
        for (int i = 0; i < 19; i++) assertTrue(g.hit(force));
        assertEquals(11, g.health);
        assertTrue(g.hit(force));
        assertEquals(Trial.NONE, g.trial());
        assertFalse(g.hit(force));
        assertEquals(0, g.health);
    }
}

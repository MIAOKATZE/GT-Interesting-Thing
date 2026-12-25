// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteWeapons.Fire;
import com.miaokatze.gtit.latte.LatteWeapons.Windup;

class LatteVolleyPropertyTest {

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

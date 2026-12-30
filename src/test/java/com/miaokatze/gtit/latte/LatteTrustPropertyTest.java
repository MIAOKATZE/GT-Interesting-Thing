// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.util.Vec3;

import org.junit.jupiter.api.Test;

class LatteTrustPropertyTest {

    @Test
    void threeRepeatedHitsNeedTimeAndANearbyOwner() {
        LatteTrust trust = new LatteTrust();
        for (int t = 0; t < 120; t += 10) assertEquals(0, trust.injured(1, t, true));
        assertEquals(-1, trust.injured(1, 120, true));
        assertEquals(0, trust.injured(1, 180, true));
        trust.reset();
        assertEquals(0, trust.injured(1, 240, true));
        assertEquals(0, trust.injured(1, 300, true));
        assertEquals(0, trust.injured(1, 421, true));
    }

    @Property(tries = 121)
    void eitherAttackOrderCountsAndAnUnrelatedTargetCannotGiveSupport(@ForAll @IntRange(min = 0, max = 120) int wait) {
        LatteTrust trust = new LatteTrust();
        assertFalse(trust.struck(1, 0));
        assertEquals(1, trust.assist(1, wait));
        trust.reset();
        assertEquals(0, trust.assist(2, 0));
        assertFalse(trust.struck(1, wait));
        assertTrue(trust.struck(2, wait));
        assertFalse(trust.struck(2, 121));
        trust.reset();
        assertEquals(0, trust.injured(1, 0, true));
        assertEquals(1, trust.assist(1, wait));
        assertEquals(1, trust.injured(1, wait + 120, true));
        assertEquals(0, trust.injured(1, wait + 121, true));
    }

    @Test
    void separateEncountersNeverCombineIntoNeglect() {
        LatteTrust trust = new LatteTrust();
        for (int tick = 0; tick < 6000; tick += 60) assertEquals(0, trust.injured(tick + 1, tick, true));
        assertEquals(0, trust.injured(1, 6000, true));
        assertEquals(0, trust.injured(1, 6060, true));
        assertEquals(-1, trust.injured(1, 6120, true));
    }

    @Test
    void helpingAgainstOtherMonstersAvoidsBlameButDoesNotFarmAssists() {
        LatteTrust trust = new LatteTrust();
        for (int tick = 0; tick < 2000; tick += 60) {
            assertEquals(0, trust.injured(1, tick, true));
            assertEquals(0, trust.assist(2, tick));
        }
    }

    @Property(tries = 120)
    void missingAHitRestartsTheObservationWindowButKeepsAid(@ForAll @IntRange(min = 1, max = 120) int gap) {
        LatteTrust trust = new LatteTrust();
        trust.injured(1, 0, true);
        trust.injured(1, 60, true);
        assertEquals(0, trust.injured(1, 120, false));
        assertEquals(0, trust.injured(1, 120 + gap, true));
        assertEquals(0, trust.injured(1, 180 + gap, true));
        assertEquals(-1, trust.injured(1, 240 + gap, true));
        assertEquals(1, trust.assist(1, 240 + gap * 2));
        trust.reset();
        assertEquals(0, trust.injured(1, 0, false));
        assertEquals(1, trust.assist(1, gap));
        assertEquals(1, trust.injured(1, gap * 2, false));
    }

    @Test
    void aLongBattleCostsAtMostOnePointAcrossTargetsAndStillRewardsANewCounterattack() {
        LatteTrust trust = new LatteTrust();
        trust.injured(1, 0, true);
        trust.injured(1, 60, true);
        assertEquals(-1, trust.injured(1, 120, true));
        for (int tick = 180; tick <= 73_200; tick += 60) {
            int target = tick / 600 + 1;
            assertEquals(0, trust.injured(target, tick, tick % 600 != 0));
        }
        assertEquals(0, trust.injured(2, 73_260, true));
        assertEquals(1, trust.assist(2, 73_300));
        assertTrue(trust.struck(2, 73_310));
        trust.struck(3, 73_550);
        trust.injured(3, 73_790, true);
        trust.injured(3, 73_850, true);
        assertEquals(0, trust.injured(3, 73_910, true));
        trust.injured(3, 74_151, true);
        trust.injured(3, 74_211, true);
        assertEquals(-1, trust.injured(3, 74_271, true));
    }

    @Property(tries = 100)
    void peripheralAndRearHitsDoNotQualify(@ForAll @IntRange(min = 1, max = 12) int distance,
        @ForAll @IntRange(min = 46, max = 180) int degrees) {
        double x = Math.sin(Math.toRadians(degrees)), z = Math.cos(Math.toRadians(degrees));
        assertFalse(LatteTrust.inView(Vec3.createVectorHelper(x, 0, z), distance * distance, 0, 0, distance));
        assertFalse(LatteTrust.inView(Vec3.createVectorHelper(0, -x, z), distance * distance, 0, 0, distance));
        assertTrue(LatteTrust.inView(Vec3.createVectorHelper(0, 0, 1), distance * distance, 0, 0, distance));
    }

    @Test
    void invalidOrOutOfReachObservationsAreIgnored() {
        Vec3 view = Vec3.createVectorHelper(0, 0, 1);
        assertFalse(LatteTrust.inView(view, 145, 0, 0, 12.05));
        assertFalse(LatteTrust.inView(view, 0, 0, 0, .1));
        assertFalse(LatteTrust.inView(view, Double.NaN, 0, 0, 1));
        assertFalse(LatteTrust.inView(view, 4, 0, 0, Double.POSITIVE_INFINITY));
        assertFalse(LatteTrust.inView(Vec3.createVectorHelper(0, 0, 0), 4, 0, 0, 2));
    }
}

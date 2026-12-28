// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteLedger.Bond;

class LattePresencePropertyTest {

    @Property
    void farMovesRespectTheSmallerHorizontalWatchSquare(@ForAll @IntRange(min = 3, max = 32) int chunks) {
        int server = (chunks - 1) * 16;
        double range = Math.min(96, server);
        for (int sign : new int[] { -1, 1 }) {
            double edge = range * sign;
            double within = (range - .5) * sign;
            assertFalse(LatteSession.crossesWatchRange(within, -within, 0, server));
            assertTrue(LatteSession.crossesWatchRange(edge, 0, 0, server));
            assertTrue(LatteSession.crossesWatchRange(0, edge, 0, server));
            assertTrue(LatteSession.crossesWatchRange(sign * 126, 0, 0, server));
            // The player moved 97 blocks and the safe point is two blocks behind them.
            assertTrue(LatteSession.crossesWatchRange(edge - sign, 0, range + 1, server));
            assertTrue(LatteSession.crossesWatchRange(0, edge - sign, range - .5, server));
            assertFalse(LatteSession.crossesWatchRange(0, edge - sign, range - 2, server));
            assertFalse(LatteSession.crossesWatchRange(1, -1, 0, server));
        }
    }

    @Test
    void aCeilingCanStallANavigatorButCannotStrandHerOrCauseTeleportSpam() {
        var p = new LattePresence();
        for (int tick = 0; tick <= 120; tick += 12) {
            assertEquals(tick == 60 || tick == 120, p.stranded(tick, 100 + tick % 7, 2, 74, 5));
        }
        for (int tick = 132; tick <= 264; tick += 12) assertFalse(p.stranded(tick, 36, 2, 74, 5));
        for (int tick = 276; tick <= 384; tick += 12) assertFalse(p.stranded(tick, 100, tick / 12, 74, 5));
        // She is pushed away while her owner stops, then closes the gap on every navigation sample.
        for (int tick = 396; tick <= 516; tick += 12) {
            double distance = 18 - (tick - 396) / 12D;
            assertFalse(p.stranded(tick, distance * distance, 32, 74, 5));
        }
        assertFalse(p.stranded(540, 64, 32, 74, 5));
        assertFalse(p.stranded(552, 64, 32, 74, 5));
        p.clear();
        for (int tick = 564; tick < 624; tick += 12) assertFalse(p.stranded(tick, 64, 32, 74, 5));
        assertTrue(p.stranded(624, 64, 32, 74, 5));
    }

    @Test
    void theWorryReactionNeverWidensTheRescueRules() {
        for (DamageSource hazard : new DamageSource[] { DamageSource.inFire, DamageSource.onFire, DamageSource.lava,
            DamageSource.inWall, DamageSource.drown, DamageSource.cactus }) {
            assertTrue(LatteService.noticeable(hazard));
            assertFalse(LatteService.ordinary(hazard));
        }
        for (DamageSource ignored : new DamageSource[] { null, DamageSource.generic, DamageSource.outOfWorld }) {
            assertFalse(LatteService.noticeable(ignored));
            assertFalse(LatteService.ordinary(ignored));
        }
        assertTrue(LatteService.noticeable(DamageSource.fall));
        assertTrue(LatteService.ordinary(DamageSource.fall));
    }

    @Test
    void yawHasOnlyOneRepresentationOnDiskIncludingBeforeTheFirstReload() {
        Bond bond = new LatteLedger("seat").adopt(UUID.randomUUID());
        for (float yaw : new float[] { 0F, -0F, 360F, -360F, 720F, -1080F, Float.NaN, Float.POSITIVE_INFINITY }) {
            bond.seatYaw = yaw;
            NBTTagCompound saved = bond.write();
            assertEquals(0F, saved.getFloat("SeatYaw"));
            bond.read(saved);
            assertEquals(saved, bond.write());
        }
    }

    @Property(tries = 100)
    void seatHeadingsAreStable(@ForAll float angle) {
        float normalized = Bond.heading(angle);
        assertTrue(normalized > -360 && normalized < 360);
        assertEquals(normalized, Bond.heading(normalized));
    }

    @Test
    void impossibleLandingCoordinatesAreRejectedBeforeAskingForAWorld() {
        for (float h : new float[] { 1.12F, 1.75F }) {
            assertTrue(LatteLanding.inWorld(-10, 64.5, -11, h));
            for (double edge : new double[] { -30000000, 30000000, Double.NaN, Double.POSITIVE_INFINITY }) {
                assertFalse(LatteLanding.inWorld(edge, 64, 0, h));
                assertFalse(LatteLanding.inWorld(0, 64, edge, h));
            }
            assertFalse(LatteLanding.inWorld(0, .99, 0, h));
            assertFalse(LatteLanding.inWorld(0, 255, 0, h));
            assertFalse(LatteLanding.inWorld(0, Double.NaN, 0, h));
        }
    }

    @Property(tries = 120)
    void concernUsesNetLossNotRawDamage(@ForAll @IntRange(min = 1, max = 300) int quarter,
        @ForAll @IntRange(min = 0, max = 1) int delay) {
        LattePresence p = new LattePresence();
        float max = quarter * 4;
        p.sample(100, max);
        assertNull(p.resolve(100 + delay, max, max, 0));
        assertFalse(p.pending());
        assertTrue(p.calm(101));
        p.sample(110, max);
        assertEquals(LattePose.LISTEN, p.resolve(110 + delay, max - quarter / 2F, max, 0));
        p.sample(116, max);
        assertEquals(LattePose.WORRY, p.resolve(116 + delay, max - quarter, max, 0));
        assertNull(p.resolve(117, 1, max, 0));
    }

    @Test
    void oneIncidentEscalatesOnlyOnceEvenAcrossMultipleHitsAndARescue() {
        LattePresence p = new LattePresence();
        p.sample(0, 20);
        p.sample(0, 17);
        assertEquals(LattePose.WORRY, p.resolve(1, 15, 20, 0));
        for (int t = 10; t <= 1000; t += 10) {
            p.sample(t, 20);
            assertNull(p.resolve(t, 12, 20, 0));
            assertFalse(p.calm(t + 239));
        }
        assertTrue(p.calm(1240));
        p.sample(1241, 7);
        assertEquals(LattePose.WORRY, p.resolve(1241, 6, 20, 0));
        p.sample(1244, 6);
        p.rescued(1244);
        assertFalse(p.pending());
        p.sample(1284, 9);
        assertNull(p.resolve(1285, 1, 20, 0));
    }

    @Test
    void absorptionStaleAndInvalidSamplesCannotManufactureAWarning() {
        LattePresence p = new LattePresence();
        p.sample(10, 7);
        assertEquals(LattePose.LISTEN, p.resolve(11, 6, 20, 1));
        p.sample(12, 20);
        assertNull(p.resolve(14, 2, 20, 0));
        p.sample(15, 20);
        assertNull(p.resolve(14, 2, 20, 0));
        p.sample(16, 20);
        assertNull(p.resolve(16, 0, 20, 0));
        p.sample(17, Float.NaN);
        assertFalse(p.pending());
        p.sample(18, 20);
        p.clear();
        assertNull(p.resolve(18, 3, 20, 0));
    }

    @Test
    void aSmallHeadTurnBetweenSuccessiveHitsIsRequiredOnlyForNeglect() {
        LatteTrust trust = new LatteTrust();
        for (int t = 0; t <= 7200; t += 60) assertEquals(0, trust.injured(1, t, true, t % 120 == 0 ? 0 : 360, 0));
        assertEquals(1, trust.assist(1, 7210));
        trust.reset();
        assertEquals(0, trust.injured(1, 7300, true, 0, 0));
        assertEquals(0, trust.injured(1, 7360, true, 4, 0));
        assertEquals(-1, trust.injured(1, 7420, true, 4, 2));
        assertEquals(1, trust.assist(1, 7430));
    }

    @Test
    void anAimedHandGetsTimeToClickThenThePathClearsEvenWhenStillAiming() {
        LattePresence p = new LattePresence();
        assertFalse(p.pauseForHand(0, false));
        for (int i = 0; i <= 80; i++) assertEquals(i < 32, p.pauseForHand(10 + i, true));
        assertFalse(p.pauseForHand(91, false));
        assertTrue(p.pauseForHand(92, true));
        assertFalse(p.pauseForHand(128, true));
        p.clear();
        assertTrue(p.pauseForHand(129, true));
    }

    @Test
    void yieldingDependsOnTheOwnersDirectionAndSleepRequiresARealPause() {
        assertTrue(LattePresence.obstructs(0, 2, 0));
        assertFalse(LattePresence.obstructs(0, 2, 180));
        assertTrue(LattePresence.obstructs(-2, 0, 90));
        assertFalse(LattePresence.obstructs(-2, 0, 0));
        assertTrue(LattePresence.obstructs(.1, .1, 180));
        LattePresence p = new LattePresence();
        assertFalse(p.resting(0, 2, 64, 5, 900));
        assertFalse(p.resting(899, 2.3, 64, 5, 900));
        assertTrue(p.resting(900, 2.3, 64, 5, 900));
        assertFalse(p.resting(901, 2.6, 64, 5, 900));
        p.wake();
        assertFalse(p.resting(1801, 2.6, 64, 5, 900));
    }

    @Test
    void temporaryRecallKeepsTheSeatAndNeverOverridesAnExplicitStayOrTrial() {
        UUID id = new UUID(1, 2);
        Bond before = new LatteLedger("presence").adopt(id);
        before.place(-1, 1.25, 64.5, -300.5);
        before.seatYaw = 35;
        before.returnAt = 1500;
        before.rescue = 7260;
        NBTTagCompound saved = before.write();
        Bond restored = new LatteLedger("after").adopt(id);
        restored.read(saved);
        assertEquals(1500, restored.returnAt);
        assertEquals(7260, restored.rescue);
        assertEquals(-1, restored.dimension);
        assertEquals(1.25, restored.x);
        assertEquals(64.5, restored.y);
        assertEquals(-300.5, restored.z);
        assertEquals(35, restored.seatYaw);
        saved.setBoolean("Stay", true);
        restored.read(saved);
        assertEquals(0, restored.returnAt);
        saved.setBoolean("Stay", false);
        saved.setInteger("Trial", LatteGrowth.Trial.DUET.ordinal());
        restored.read(saved);
        assertEquals(0, restored.returnAt);
        saved.removeTag("Trial");
        saved.removeTag("ReturnAt");
        restored.read(saved);
        assertEquals(0, restored.returnAt);
    }
}

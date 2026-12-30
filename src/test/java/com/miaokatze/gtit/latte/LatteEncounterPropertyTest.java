// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteEncounter.Pounce;
import com.miaokatze.gtit.latte.LatteEncounter.Round;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

class LatteEncounterPropertyTest {

    @Test
    void aWarningHasExactlyOneLandingAndTheOpeningCallNeverRepeats() {
        LatteGrowth growth = new LatteGrowth();
        assertTrue(growth.start(10, 12));
        Round round = new Round();
        long start = Integer.MAX_VALUE - 20L;
        round.start(start);
        int[] starts = { 0, 53, 62, 84, 104, 157, 177, 199, 219 };
        LattePose[] phases = { LattePose.YOWL, LattePose.IDLE, LattePose.HISS, LattePose.POUNCE, LattePose.CHEW,
            LattePose.IDLE, LattePose.HISS, LattePose.POUNCE, LattePose.CHEW };
        int changes = 0;
        for (int tick = 0; tick <= 219; tick++) {
            long now = start + tick;
            if (round.advance(now, growth)) assertEquals(starts[++changes], tick);
            assertEquals(phases[changes], round.pose);
            int remaining = round.remaining(now);
            assertTrue(remaining > 0 && remaining <= 53);
            assertFalse(round.advance(now, growth));
            assertEquals(tick == 92 || tick == 207, round.contact(now));
            assertFalse(round.contact(now));
            if (tick == 98) {
                assertEquals(31, round.damage(31, now));
                assertTrue(growth.hit(round.damage(31, now)));
                assertEquals(remaining, round.remaining(now));
            }
        }
        assertEquals(8, changes);
        assertEquals(LatteGrowth.TABBY_HP - 31 + 12, growth.health);
    }

    @Property(tries = 53)
    void everyChewTickCanBeInterruptedWithoutASecondHealOrExtendingTheCounter(
        @ForAll @IntRange(min = 0, max = 52) int elapsed) {
        LatteGrowth growth = new LatteGrowth();
        assertTrue(growth.start(-9, 10));
        Round round = new Round();
        round.start(0);
        for (int t = 0; t <= 104 + elapsed; t++) {
            round.advance(t, growth);
            if (t < 104) assertFalse(round.interrupt(t));
        }
        int hit = 104 + elapsed;
        assertEquals(53 - elapsed, round.remaining(hit));
        assertEquals(10, round.damage(10, hit));
        assertTrue(growth.hit(round.damage(10, hit)));
        assertTrue(round.interrupt(hit));
        assertEquals(LattePose.STAGGER, round.pose);
        assertEquals(26, round.remaining(hit));
        assertFalse(round.interrupt(hit + 1));
        assertFalse(round.advance(hit + 25, growth));
        assertEquals(1, round.remaining(hit + 25));
        assertEquals(15, round.damage(10, hit + 25));
        assertFalse(growth.hit(round.damage(Float.NaN, hit)));
        assertFalse(growth.hit(round.damage(Float.POSITIVE_INFINITY, hit)));
        assertTrue(growth.hit(round.damage(Float.MAX_VALUE, hit + 25)));
        assertEquals(10, round.damage(10, hit + 26));
        assertTrue(round.advance(hit + 26, growth));
        assertEquals(LattePose.IDLE, round.pose);
        assertEquals(20, round.remaining(hit + 26));
        assertEquals(LatteGrowth.TABBY_HP - 10 - 120, growth.health);
    }

    @Test
    void replacingTheBodyCannotRepeatTheCallRenewTheHealingBudgetOrExtendTheMatch() {
        LatteGrowth growth = new LatteGrowth();
        assertTrue(growth.start(13, 17));
        assertTrue(growth.hit(100));
        Round round = new Round();
        round.start(0);
        for (int t = 0; t < 2400; t++) {
            if (t == 157) assertFalse(round.interrupt(t));
            round.advance(t, growth);
            if (t == 158 || t == 555 || t == 2390) round.rest(t);
            if (t >= 53) assertNotEquals(LattePose.YOWL, round.pose);
            assertFalse(round.expired(t));
        }
        assertEquals(LatteGrowth.TABBY_HP - 100 + 36, growth.health);
        assertTrue(round.expired(2400));
    }

    @Property(tries = 120)
    void sidesteppingTheFixedLineOrStoppingShortOfTheTargetAvoidsTheHit(
        @ForAll @IntRange(min = 0, max = 359) int degrees) {
        double x = Math.cos(Math.toRadians(degrees)), z = Math.sin(Math.toRadians(degrees));
        Pounce line = new Pounce(0, 0, 9 * x, 9 * z);
        assertEquals(6D, line.travel);
        assertTrue(line.reaches(6 * x, 6 * z, 8 * x, 8 * z, 2));
        assertFalse(line.reaches(6 * x, 6 * z, 8 * x, 8 * z, 2.01));
        assertFalse(line.reaches(6 * x, 6 * z, 8 * x - 2 * z, 8 * z + 2 * x, 0));
        assertFalse(line.reaches(2 * x, 2 * z, 8 * x, 8 * z, 0));
        assertFalse(line.reaches(0, 0, -x, -z, 0));
    }

    @Test
    void theFightingAreaIsWiderThanTheGate() {
        assertTrue(LatteEncounter.inBounds(0, 20 * 20, -8));
        assertTrue(LatteEncounter.inBounds(0, 38 * 38, 16));
        assertTrue(LatteEncounter.inBounds(0, 38 * 38, -16));
        assertFalse(LatteEncounter.inBounds(0, 38 * 38 + 0.01, 0));
        assertFalse(LatteEncounter.inBounds(0, 0, -16.01));
        assertFalse(LatteEncounter.inBounds(-1, 0, 0));
    }

    @Test
    void loginLogoutAndDimensionChangesClearOnlyTheMatchAndAllowAnotherInvitation() {
        UUID id = new UUID(70, 81);
        Bond saved = new LatteLedger("before").adopt(id);
        saved.growth.targetX = 145;
        saved.growth.targetZ = -229;
        saved.growth.experience = 85;
        saved.growth.bond = 76;
        saved.growth.progress = 702;
        saved.rescue = 7520;
        NBTTagCompound idle = saved.write();
        assertTrue(saved.growth.start(145, -229));
        assertTrue(saved.growth.hit(84));
        Bond loaded = new LatteLedger("after").adopt(id);
        loaded.read(saved.write());
        assertEquals(Trial.DUET, loaded.growth.trial());
        LatteSession session = new LatteSession(allocate(EntityPlayerMP.class), loaded);
        assertEquals(idle, loaded.write());
        assertTrue(loaded.growth.start(145, -229));
        assertEquals(LatteGrowth.TABBY_HP, loaded.growth.health);
        session.leaveArena();
        assertEquals(idle, loaded.write());
        assertTrue(loaded.growth.start(145, -229));
        assertTrue(loaded.growth.hit(32));
        session.close();
        assertEquals(idle, loaded.write());
    }

    @Property(tries = 120)
    void everyPositiveHitCanFinishWithNoExtraProgressionGate(@ForAll @IntRange(min = 1, max = 120) int force) {
        LatteGrowth g = new LatteGrowth();
        assertTrue(g.start(1, 2));
        int hits = (LatteGrowth.TABBY_HP + force - 1) / force;
        for (int i = 0; i < hits; i++) {
            assertEquals(Trial.DUET, g.trial());
            assertTrue(g.hit(force));
        }
        assertEquals(Trial.NONE, g.trial());
        assertEquals(Form.KITTEN, g.form());
        assertEquals(0, g.health);
        assertFalse(g.hit(force));
        assertTrue(g.start(1, 2));
        assertEquals(LatteGrowth.TABBY_HP, g.health);
    }

    @Test
    void fullStatsDoNotChangeTheRulesOfTheMatch() {
        LatteGrowth g = new LatteGrowth();
        g.training = Form.SOLDIER;
        g.bond = g.power = g.guard = g.agility = LatteGrowth.MAX;
        assertTrue(g.start(1, 2));
        assertEquals(Trial.DUET, g.trial());
        assertTrue(g.hit(120));
        assertTrue(g.withdraw());
        assertEquals(Trial.NONE, g.trial());
        assertEquals(Form.SOLDIER, g.form());
        assertTrue(g.start(1, 2));
        for (int i = 0; i < 5; i++) assertTrue(g.hit(120));
        assertEquals(Trial.NONE, g.trial());
        assertEquals(Form.SOLDIER, g.form());
        assertEquals(100, g.bond());
    }
}

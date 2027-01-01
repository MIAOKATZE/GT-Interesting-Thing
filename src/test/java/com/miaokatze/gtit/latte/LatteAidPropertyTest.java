// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.View;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteAidPropertyTest {

    @Property(tries = 700)
    void retargetNeverChangesKindOrRestartsTheClock(@ForAll long start, @ForAll @IntRange(min = 1, max = 4) int kind,
        @ForAll @IntRange(min = -1440, max = 1440) int halfDegrees) {
        int signal = LatteAid.signal(kind, start, Float.NaN);
        assertFalse(LatteAid.hasTarget(signal));
        int facing = LatteAid.turn(signal, halfDegrees * .5F);
        assertTrue(LatteAid.hasTarget(facing));
        assertEquals(Math.floorMod(halfDegrees, 720), Math.floorMod(Math.round(2 * LatteAid.degrees(facing)), 720));
        assertEquals(signal, LatteAid.turn(facing, Float.POSITIVE_INFINITY));
        assertEquals(kind, facing & 7);
        int duration = LatteAid.duration(kind);
        assertEquals(0, LatteAid.age(facing, start - 3));
        for (int t = 0; t < duration; t++) assertEquals(t, LatteAid.age(facing, start + t));
        assertEquals(-1, LatteAid.age(facing, start + duration));
    }

    @Test
    void crossingWatcherClockBoundaryCanStillFaceStraightAhead() {
        int signal = LatteAid.signal(1, (1 << 19) - 6, 0);
        assertTrue(LatteAid.hasTarget(signal));
        assertEquals(0F, LatteAid.degrees(signal));
        assertEquals(6, LatteAid.age(signal, 1 << 19));
        assertEquals(25, LatteAid.age(signal, 19));
        assertEquals(-1, LatteAid.age(signal, 20));
    }

    @Test
    void wardStateSurvivesSyncAndDoesNotClobberOtherOptions() {
        for (int mask = 0; mask < 128; mask++) {
            View before = new View();
            before.mounted = (mask & 1) != 0;
            before.stay = (mask & 2) != 0;
            before.near = (mask & 4) != 0;
            before.camera = (mask & 8) != 0;
            before.loading = (mask & 16) != 0;
            before.pending = (mask & 32) != 0;
            before.wardDisabled = (mask & 64) != 0;
            ByteBuf buffer = Unpooled.buffer();
            try {
                before.toBytes(buffer);
                View after = new View();
                after.fromBytes(buffer);
                assertFalse(buffer.isReadable());
                assertEquals(before.mounted, after.mounted);
                assertEquals(before.stay, after.stay);
                assertEquals(before.near, after.near);
                assertEquals(before.camera, after.camera);
                assertEquals(before.loading, after.loading);
                assertEquals(before.pending, after.pending);
                assertEquals(before.wardDisabled, after.wardDisabled);
                if (after.wardDisabled) {
                    assertEquals("off", after.protection(0));
                    after.stationed = after.returning = true;
                    assertEquals("off", after.protection(120));
                }
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void readyRequiresAnActiveDistantSeatAndAnExpiredCooldown() {
        View v = new View();
        v.actor = 42;
        assertEquals("follow", v.protection(0));
        v.stay = true;
        assertEquals("unavailable", v.protection(0));
        v.together = true;
        assertEquals("near", v.protection(10));
        v.together = false;
        v.stationed = true;
        assertEquals("cooldown", v.protection(1));
        assertEquals("ready", v.protection(0));
        v.actor = -1;
        assertEquals("asleep", v.protection(0));
        v.stay = false;
        v.returning = true;
        assertEquals("support", v.protection(0));
        v.trial = LatteGrowth.Trial.DUET;
        assertEquals("unavailable", v.protection(0));
    }
}

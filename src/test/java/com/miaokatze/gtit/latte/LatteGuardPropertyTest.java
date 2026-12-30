// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.google.common.collect.SetMultimap;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.util.ServerTaskScheduler;

class LatteGuardPropertyTest {

    private static final UUID OWNER = new UUID(844, 73);

    @Property(tries = 100)
    void repeatedReconnectsOnlyCancelAutomaticPosts(@ForAll boolean manual, @ForAll boolean returning,
        @ForAll int dimension, @ForAll short x, @ForAll short z) {
        Bond b = new LatteLedger("test").adopt(OWNER);
        b.online("Owner");
        b.stay = manual && !returning;
        b.returnAt = manual && returning ? 120 : 0;
        b.place(0, -23.5, 70, 33.5);
        b.growth.power = 40;
        for (int n = 0; n < 4; n++) {
            b.park(dimension, x + n, 65, z, 371);
            NBTTagCompound saved = b.write();
            Bond next = new LatteLedger("reopened").adopt(OWNER);
            next.read(saved);
            assertEquals("Owner", next.ownerName);
            assertEquals(!manual, next.autoStay);
            assertEquals(manual, next.manualPost());
            assertEquals(manual ? 0 : dimension, next.dimension);
            assertEquals(manual ? -23.5 : x + n, next.x);
            assertEquals(manual ? 33.5 : z, next.z);
            assertEquals(manual ? 0 : 11, next.seatYaw);
            next.online("Owner");
            assertFalse(next.autoStay);
            assertFalse(
                next.write()
                    .hasKey("AutoStay"));
            assertEquals(40, next.growth.power);
            assertEquals(manual && !returning, next.stay);
            assertEquals(manual && returning ? 120 : 0, next.returnAt);
            b = next;
        }
    }

    @Test
    void legacyFollowDoesNotSpawnAnOfflineGuardFromItsObsoleteCoordinates() {
        Bond b = new LatteLedger("test").adopt(OWNER);
        b.place(0, 32, 71, 80);
        NBTTagCompound old = b.write();
        b.read(old);
        assertFalse(b.manualPost());
        assertFalse(b.autoStay);
        assertEquals(old, b.write());
        old.setBoolean("AutoStay", true);
        old.setBoolean("Stay", true);
        b.read(old);
        assertTrue(b.manualPost());
        assertFalse(b.autoStay);
    }

    @Test
    void duplicatedLoadsAndLateCallbacksNeverReplaceAnOwnersNewProjection() {
        LatteLedger ledger = new LatteLedger("test");
        Bond b = ledger.adopt(OWNER);
        b.park(-2, -.25, 66, 32, 0);
        var entries = (Map<?, ?>) get(LatteGuard.class, "POSTS");
        var columns = (SetMultimap<?, ?>) get(LatteGuard.class, "COLUMNS");
        try {
            for (int n = 0; n < 20; n++) ledger.restorePosts();
            assertEquals(1, entries.size());
            assertEquals(1, columns.size());
            LatteGuard first = (LatteGuard) entries.get(OWNER);
            LatteActor body = allocate(LatteActor.class);
            body.guard = first;
            set(first, "body", body);
            assertTrue(first.owns(body));
            assertFalse(first.owns(allocate(LatteActor.class)));
            first.enteredChunk(0, 2);
            first.enteredChunk(0, 2);
            assertEquals(2, columns.size());
            first.enteredChunk(-1, 2);
            assertEquals(1, columns.size());
            LatteGuard.dismiss(OWNER);
            assertTrue(body.isDead);
            assertNull(body.guard);
            assertTrue(columns.isEmpty());
            ledger.restorePosts();
            LatteGuard second = (LatteGuard) entries.get(OWNER);
            assertNotSame(first, second);
            assertFalse(first.owns(body));
            ledger.rollback(b);
            assertTrue(entries.isEmpty());
            assertTrue(columns.isEmpty());
        } finally {
            LatteGuard.clear();
            ServerTaskScheduler.clear();
        }
    }
}

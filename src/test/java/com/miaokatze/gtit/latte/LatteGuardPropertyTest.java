// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IntHashMap;
import net.minecraft.world.WorldServer;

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
            LatteTracking tracking = new LatteTracking();
            body.worldObj = allocate(WorldServer.class);
            set(first, "queued", false);
            body.isDead = true;
            tracking.onEntityDestroy(body);
            assertEquals(true, get(first, "queued"));
            LatteGuard.dismiss(OWNER);
            assertTrue(body.isDead);
            assertNull(body.guard);
            assertTrue(columns.isEmpty());
            set(first, "queued", false);
            tracking.onEntityDestroy(body);
            assertEquals(false, get(first, "queued"));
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

    @Test
    void repeatedLoginRequiresTheSameOwnerBondAndRegisteredBody() {
        EntityPlayerMP p = allocate(EntityPlayerMP.class);
        WorldServer world = allocate(WorldServer.class);
        IntHashMap entities = new IntHashMap();
        set(world, "entityIdMap", entities);
        p.worldObj = world;
        Bond b = new LatteLedger("test").adopt(OWNER);
        LatteSession session = allocate(LatteSession.class);
        set(session, "owner", p);
        set(session, "bond", b);
        LatteActor actor = allocate(LatteActor.class);
        actor.worldObj = world;
        actor.session = session;
        session.body = actor;
        assertFalse(LatteService.attached(session, p, b));
        entities.addKey(actor.getEntityId(), actor);
        assertTrue(LatteService.attached(session, p, b));
        assertFalse(LatteService.attached(session, allocate(EntityPlayerMP.class), b));
        assertFalse(LatteService.attached(session, p, new LatteLedger("other").adopt(OWNER)));
        p.worldObj = allocate(WorldServer.class);
        assertFalse(LatteService.attached(session, p, b));
        b.stay = true;
        assertTrue(LatteService.attached(session, p, b));
        actor.isDead = true;
        assertFalse(LatteService.attached(session, p, b));
    }

    private static LatteActor projection(WorldServer world, int id, String owner, int style) {
        LatteActor actor = allocate(LatteActor.class);
        actor.worldObj = world;
        actor.setEntityId(id);
        DataWatcher watcher = new DataWatcher(actor);
        set(actor, "dataWatcher", watcher);
        watcher.addObject(20, style);
        watcher.addObject(23, owner);
        return actor;
    }

    @Property(tries = 64)
    void outOfOrderSpawnsNeverHideTheNewestCompanion(@ForAll int id) {
        WorldServer world = allocate(WorldServer.class);
        world.isRemote = true;
        LatteTracking tracking = new LatteTracking();
        LatteActor old = projection(world, id, "a", 0);
        LatteActor replacement = projection(world, id + 2, "a", 2);
        LatteActor late = projection(world, id + 1, "a", 1);
        LatteActor other = projection(world, id + 3, "b", 0);
        LatteActor tabby = projection(world, id + 4, "a", LatteActor.TABBY);
        tracking.onEntityCreate(old);
        tracking.onEntityCreate(replacement);
        tracking.onEntityDestroy(old);
        tracking.onEntityCreate(late);
        tracking.onEntityCreate(other);
        tracking.onEntityCreate(tabby);
        tracking.onEntityCreate(replacement);
        assertTrue(old.isDead);
        assertTrue(late.isDead);
        assertFalse(old.shouldRenderInPass(0));
        assertTrue(replacement.shouldRenderInPass(0));
        assertFalse(other.isDead);
        assertFalse(tabby.isDead);
        tracking.onEntityDestroy(replacement);
        assertFalse(((Map<?, ?>) get(tracking, "visible")).containsKey("a"));
    }
}

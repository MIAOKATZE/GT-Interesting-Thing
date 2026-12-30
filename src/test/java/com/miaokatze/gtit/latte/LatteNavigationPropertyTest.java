// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathNavigate;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.IChunkProvider;

import org.junit.jupiter.api.Test;

class LatteNavigationPropertyTest {

    private static LatteActor loadedSquare(int chunk, int side) {
        var body = allocate(LatteActor.class);
        body.worldObj = allocate(WorldServer.class);
        body.width = LatteActor.WIDTH;
        body.height = 1.12F;
        set(
            body.worldObj,
            "chunkProvider",
            Proxy.newProxyInstance(
                IChunkProvider.class.getClassLoader(),
                new Class<?>[] { IChunkProvider.class },
                (proxy, method, args) -> {
                    assertEquals("chunkExists", method.getName());
                    int x = (int) args[0] - chunk, z = (int) args[1] - chunk;
                    return x >= 0 && x < side && z >= 0 && z < side;
                }));
        return body;
    }

    @Property(tries = 30)
    void theFirstNeighbourProbeCannotLeaveAnIsolatedChunk(@ForAll @IntRange(min = -48, max = 48) int chunk) {
        var body = loadedSquare(chunk, 1);
        int base = chunk * 16;
        for (int offset : new int[] { 0, 1, 7, 14, 15 }) {
            double min = base + offset + .9;
            body.posX = body.posZ = min + .3;
            set(body, "boundingBox", AxisAlignedBB.getBoundingBox(min, 64, min, min + .6, 66, min + .6));
            // Even when the centre rounds into the next cell, the finder starts in floor(min).
            int goal = base + (offset < 8 ? 4 : 11);
            assertEquals(offset > 0 && offset < 15, LatteLanding.searchLoaded(body, goal, goal, 4));
            assertFalse(LatteLanding.searchLoaded(body, base + 3, goal, 4));
            assertFalse(LatteLanding.searchLoaded(body, goal, base + 12, 4));
        }
    }

    @Property(tries = 30)
    void eightBlockPursuitNeedsOnlyTheLocalSearchArea(@ForAll @IntRange(min = -48, max = 48) int chunk) {
        var body = loadedSquare(chunk, 2);
        int goal = chunk * 16 + 16, start = goal - 8;
        assertFalse(body.worldObj.checkChunksExist(start - 32, 0, goal - 32, start + 32, 255, goal + 32));
        // Both corridors are loaded. The second leaves one neighbour probe just outside the loaded square.
        for (int z : new int[] { goal, goal + 8 }) {
            body.posX = start + .5;
            body.posZ = z + .5;
            set(body, "boundingBox", AxisAlignedBB.getBoundingBox(start + .2, 64, z + .2, start + .8, 66, z + .8));
            body.onGround = true;
            assertEquals(z == goal, LatteLanding.localSearchLoaded(body, goal, 64, z, 8, 16));
            assertEquals(z == goal, LatteLanding.localSearchLoaded(body, goal, 64, z, 8, 8));
            assertFalse(LatteLanding.localSearchLoaded(body, goal, 64, z, 8, 7.99F));
            body.onGround = false;
            assertFalse(LatteLanding.localSearchLoaded(body, goal, 64, z, 8, 16));
        }
    }

    static final class CubeWorld extends WorldServer {

        int bottom, top;

        private CubeWorld() {
            super(null, null, "fixture", 0, null, null);
        }

        @Override
        public boolean checkChunksExist(int x, int y, int z, int maxX, int maxY, int maxZ) {
            return y >= bottom && maxY <= top;
        }
    }

    @Property(tries = 16)
    void pursuitInASingleLoadedCubeLayer(@ForAll @IntRange(min = 0, max = 15) int layer) {
        var world = allocate(CubeWorld.class);
        world.bottom = layer * 16;
        world.top = world.bottom + 15;
        var body = allocate(LatteActor.class);
        body.worldObj = world;
        body.width = LatteActor.WIDTH;
        body.height = 1.12F;
        body.onGround = true;
        int feet = world.bottom + 11;
        set(body, "boundingBox", AxisAlignedBB.getBoundingBox(-228.8, feet, -430.8, -228.2, feet + 1.12, -430.2));
        assertTrue(LatteLanding.localSearchLoaded(body, -221, feet, -431, 8, 16));
        assertFalse(LatteLanding.localSearchLoaded(body, -221, world.top - 1, -431, 9, 16));
        assertFalse(LatteLanding.localSearchLoaded(body, -221, world.bottom + 1, -431, 13, 16));
        var finder = new LatteLanding.LocalFinder(world, allocate(PathNavigate.class), feet - 2, feet + 2);
        var size = new PathPoint(1, 2, 1);
        assertEquals(-2, finder.getVerticalOffset(body, -223, feet - 3, -431, size));
        assertEquals(-2, finder.getVerticalOffset(body, -223, feet + 2, -431, size));
    }

    @Test
    void localSearchIncludesTheFirstDiagonalStep() {
        assertEquals(6, LatteLanding.searchRadius(4, 0, -4));
        assertEquals(8, LatteLanding.searchRadius(-8, 0, 0));
        assertEquals(9, LatteLanding.searchRadius(8, 1, 0));
    }

    @Property(tries = 100)
    void failedPathsBackOffWithoutDelayingRescueOrTeleportingAcrossANearCeiling(@ForAll int ownerHash) {
        for (int gap : new int[] { 25, 100 }) {
            var p = new LattePresence();
            int start = (int) Math.floorMod(-(long) ownerHash, 3L) * 4;
            int[] expected = { 0, 12, 36, 84, 164, 244 };
            int calls = 0;
            for (int tick = 0; tick <= 300; tick += 4) {
                boolean due = p.routeDue(tick, ownerHash, false, gap, 0, 64, 0);
                if (due) {
                    assertEquals(start + expected[calls], tick);
                    calls++;
                }
                assertEquals(gap == 100 && tick != 0 && tick % 60 == 0, p.stranded(tick, gap, 0, 64, 0));
            }
            assertEquals(expected.length, calls);
            // A new goal wakes the navigator immediately despite the 80-tick wait.
            assertTrue(p.routeDue(304, ownerHash, false, gap, 2, 64, 0));
        }
    }

    @Test
    void activeRoutesAreLeftAloneUntilTheOwnerMoves() {
        var p = new LattePresence();
        assertTrue(p.routeDue(0, 0, false, 25, 0, 64, 0));
        for (int tick = 4; tick <= 220; tick += 4) assertFalse(p.routeDue(tick, 0, true, 25, 0, 64, 0));
        assertTrue(p.routeDue(224, 0, true, 25, 2, 64, 0));
        assertFalse(p.routeDue(228, 0, true, 25, 5, 64, 0));
        assertTrue(p.routeDue(236, 0, true, 25, 5, 64, 0));
        p.arrived();
        assertTrue(p.routeDue(240, 0, false, 25, 5, 64, 0));
    }

    @Property(tries = 80)
    void aPartialPathOrTheRightColumnOnTheWrongFloorDoesNotReachTheGoal(
        @ForAll @IntRange(min = -256, max = 256) int x) {
        PathEntity path = new PathEntity(new PathPoint[] { new PathPoint(x - 1, 64, -3), new PathPoint(x, 64, -3) });
        assertTrue(LatteLanding.reaches(path, x, 64, -3));
        assertFalse(LatteLanding.reaches(path, x, 63, -3));
        assertFalse(LatteLanding.reaches(path, x, 64, -2));
        path.setCurrentPathLength(1);
        assertFalse(LatteLanding.reaches(path, x, 64, -3));
        path.setCurrentPathLength(0);
        assertFalse(LatteLanding.reaches(path, x, 64, -3));
        assertFalse(LatteLanding.reaches(null, x, 64, -3));
    }

    @Property(tries = 120)
    void aBackstepKeepsTheShieldFacingItsAttacker(@ForAll @IntRange(min = -720, max = 720) int yaw) {
        var body = allocate(LatteActor.class);
        body.rotationYaw = yaw;
        LatteLanding.strafe(body, -.6, .8, .25F);
        assertEquals(-.15, body.motionX, .0001);
        assertEquals(.2, body.motionZ, .0001);
        assertEquals(0, body.motionY, 0);
        assertEquals((float) yaw, body.rotationYaw);
    }

    @Property(tries = 48)
    @SuppressWarnings("unchecked")
    void aSleepingManualPostWakesOnlyOnItsOwnColumnAndNeverAfterLogout(@ForAll @IntRange(min = -512, max = 512) int x,
        @ForAll @IntRange(min = -512, max = 512) int z) {
        var bond = new LatteLedger("waiting").adopt(UUID.randomUUID());
        bond.place(-7, x - .25, 64.5, z + .75);
        bond.stay = true;
        bond.read(bond.write());
        assertTrue(bond.stay);
        var world = allocate(WorldServer.class);
        var provider = new WorldProviderSurface();
        set(world, "provider", provider);
        var session = new LatteSession(allocate(EntityPlayerMP.class), bond);
        Set<LatteSession> waiting = (Set<LatteSession>) get(LatteSession.class, "WAITING");
        int cx = Math.floorDiv(x - 1, 16), cz = Math.floorDiv(z, 16);
        set(session, "nextCatchUp", Long.MAX_VALUE);
        waiting.add(session);
        try {
            LatteSession.loaded(world, cx, cz);
            provider.dimensionId = -7;
            LatteSession.loaded(world, cx - 1, cz);
            LatteSession.loaded(world, cx, cz + 1);
            assertEquals(Long.MAX_VALUE, get(session, "nextCatchUp"));
            LatteSession.loaded(world, cx, cz);
            assertEquals(0L, get(session, "nextCatchUp"));
        } finally {
            session.close();
        }
        assertFalse(waiting.contains(session));
        assertTrue(bond.stay);
    }

    @Test
    void legacyTemporarySeatsRemainEphemeral() {
        var bond = new LatteLedger("seat").adopt(UUID.randomUUID());
        bond.place(0, 2.5, 64.5, -3.5);
        bond.stay = bond.temporarySeat = true;
        var saved = bond.write();
        assertFalse(saved.getBoolean("Stay"));
        assertTrue(bond.stay);
        bond.read(saved);
        assertFalse(bond.stay);
        assertFalse(bond.temporarySeat);
        bond.stay = true;
        bond.read(bond.write());
        assertTrue(bond.stay);
        assertFalse(bond.temporarySeat);
    }

    @Test
    void theMagnetRimAtNineAndAHalfBlocksStillBelongsToTheClosestPlayer() {
        var owner = allocate(EntityPlayerMP.class);
        var other = allocate(EntityPlayerMP.class);
        var health = new DataWatcher(other);
        health.addObject(6, 20F);
        set(other, "dataWatcher", health);
        var drop = allocate(EntityItem.class);
        owner.posX = -9.5;
        for (double d : new double[] { 0, 9, 9.5, 9.501, 100 }) {
            other.posX = d;
            assertEquals(d > 9.5, LattePickup.nearest(owner, drop, Arrays.asList(owner, other)));
            assertEquals(d > 9.5, LattePickup.nearest(owner, drop, Arrays.asList(other, owner)));
        }
        other.posX = 1;
        other.isDead = true;
        assertTrue(LattePickup.nearest(owner, drop, Arrays.asList(other, owner)));
    }
}

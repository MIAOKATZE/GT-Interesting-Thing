// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.IChunkProvider;

import org.junit.jupiter.api.Test;

class LatteNavigationPropertyTest {

    @Property(tries = 30)
    void theFirstNeighbourProbeCannotLeaveAnIsolatedChunk(@ForAll @IntRange(min = -48, max = 48) int chunk) {
        var body = allocate(LatteActor.class);
        body.worldObj = allocate(WorldServer.class);
        body.width = LatteActor.WIDTH;
        set(
            body.worldObj,
            "chunkProvider",
            Proxy.newProxyInstance(
                IChunkProvider.class.getClassLoader(),
                new Class<?>[] { IChunkProvider.class },
                (proxy, method, args) -> {
                    assertEquals("chunkExists", method.getName());
                    return (int) args[0] == chunk && (int) args[1] == chunk;
                }));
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

    @Property(tries = 100)
    void failedPathsBackOffWithoutDelayingRescueOrTeleportingAcrossANearCeiling(@ForAll int ownerHash) {
        for (int gap : new int[] { 25, 100 }) {
            var p = new LattePresence();
            int start = (int) Math.floorMod(-(long) ownerHash, 3L) * 4;
            int[] expected = { 0, 12, 36, 84, 164, 244 };
            int calls = 0;
            for (int tick = 0; tick <= 300; tick += 4) {
                boolean due = p.routeDue(tick, ownerHash, false, false, gap, 0, 64, 0, 0);
                if (due) {
                    assertEquals(start + expected[calls], tick);
                    calls++;
                }
                assertEquals(gap == 100 && tick != 0 && tick % 60 == 0, p.stranded(tick, gap, 0, 64, 0));
            }
            assertEquals(expected.length, calls);
            // A new goal wakes the navigator immediately despite the 80-tick wait.
            assertTrue(p.routeDue(304, ownerHash, false, false, gap, 2, 64, 0, 0));
        }
    }

    @Test
    void activeRoutesAreLeftAloneUntilTheShoulderOrOwnerMoves() {
        var p = new LattePresence();
        assertTrue(p.routeDue(0, 0, true, false, 4, 0, 64, 0, 359));
        for (int tick = 4; tick < 100; tick += 4) {
            assertFalse(p.routeDue(tick, 0, true, true, 4, 0, 64, 0, 1));
        }
        assertTrue(p.routeDue(100, 0, true, true, 4, 0, 64, 0, 90));
        assertFalse(p.routeDue(104, 0, false, true, 25, 5, 64, 0, 90));
        assertTrue(p.routeDue(112, 0, false, true, 25, 5, 64, 0, 90));
        p.arrived();
        assertTrue(p.routeDue(120, 0, false, false, 25, 5, 64, 0, 90));
    }

    @Property(tries = 80)
    void aPartialPathOrTheRightColumnOnTheWrongFloorIsNotAYield(@ForAll @IntRange(min = -256, max = 256) int x) {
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

    @Test
    void aTemporaryWaitDoesNotWriteAnUnfundedSeatIntoTheSave() {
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

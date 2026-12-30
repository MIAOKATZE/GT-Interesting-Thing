// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.machine.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.miaokatzecore.api.miaovision.SceneBody;
import com.miaokatze.miaokatzecore.api.miaovision.SceneBounds;

import appeng.api.storage.data.IAEItemStack;

/**
 * Pure-JVM jqwik property suite covering {@link NekoOutputCapacity}, {@link NekoOutputLedger},
 * {@link NekoMeTransferQueue}, {@link NekoOutputBodyGeometry}, and {@link NekoOutputTake}.
 */
public final class NekoOutputLedgerAndQueuePropertyTest {

    private static final Item ITEM_ALPHA = new Item() {};
    private static final Item ITEM_BETA = new Item() {};

    private static ItemStack stackOf(Item item, int size, int meta) {
        return new ItemStack(item, size, meta);
    }

    private static IAEItemStack aeRemainder(long remaining) {
        return (IAEItemStack) Proxy.newProxyInstance(
            IAEItemStack.class.getClassLoader(),
            new Class<?>[] { IAEItemStack.class },
            (proxy, method, args) -> {
                if ("getStackSize".equals(method.getName())) return remaining;
                throw new AssertionError("Unexpected IAEItemStack call: " + method.getName());
            });
    }

    @Property(tries = 200)
    void capacityReserveConsumeAndCloseConserveAvailable(@ForAll @IntRange(min = 0, max = 100) int emptySlots,
        @ForAll @IntRange(min = 0, max = 100) int initialPaid, @ForAll @IntRange(min = -5, max = 105) int request,
        @ForAll @IntRange(min = 0, max = 100) int rawConsume) {
        final AtomicInteger empty = new AtomicInteger(emptySlots);
        final AtomicInteger paid = new AtomicInteger(initialPaid);
        final NekoOutputCapacity capacity = new NekoOutputCapacity(empty::get, paid::get);
        final NekoOutputCapacity other = new NekoOutputCapacity(empty::get, paid::get);

        final int initialAvailable = Math.max(0, emptySlots - initialPaid);
        assertEquals(initialAvailable, capacity.available());

        final NekoOutputCapacity.Reservation reservation = capacity.reserve(request);
        if (request < 0 || request > initialAvailable) {
            assertNull(reservation);
            assertEquals(initialAvailable, capacity.available());
            return;
        }

        assertNotNull(reservation);
        assertTrue(capacity.owns(reservation));
        assertFalse(other.owns(reservation));
        assertEquals(initialAvailable - request, capacity.available());

        final int consume = Math.min(rawConsume, request);
        assertTrue(reservation.canCommit(consume));
        assertFalse(reservation.canCommit(request + 1));
        assertFalse(reservation.canCommit(-1));

        reservation.consume(consume);
        paid.addAndGet(consume);
        assertEquals(initialAvailable - request, capacity.available());

        reservation.close();
        assertFalse(reservation.canCommit(0));
        assertEquals(Math.max(0, emptySlots - (initialPaid + consume)), capacity.available());
        // Closing a second time must be idempotent.
        reservation.close();
        assertEquals(Math.max(0, emptySlots - (initialPaid + consume)), capacity.available());
    }

    @Property(tries = 200)
    void ledgerEnqueueDeliverCancelAndAvailableSlotsInvariants(@ForAll @IntRange(min = 0, max = 120) int emptySlots,
        @ForAll @IntRange(min = 0, max = 120) int paidPending, @ForAll @IntRange(min = 1, max = 24) int batchSize,
        @ForAll @IntRange(min = 0, max = 24) int rawDeliver, @ForAll @IntRange(min = 0, max = 24) int rawCancel) {
        assertEquals(Math.max(0, emptySlots - paidPending), NekoOutputLedger.availableSlots(emptySlots, paidPending));

        final NekoOutputLedger ledger = new NekoOutputLedger();
        ledger.beginBatch(batchSize);
        assertTrue(ledger.hasOpenBatch());

        final List<ItemStack> queued = new ArrayList<>();
        final List<NekoOutputLedger.Token> tokens = new ArrayList<>();
        for (int i = 0; i < batchSize; i++) {
            final ItemStack stack = stackOf(i % 2 == 0 ? ITEM_ALPHA : ITEM_BETA, 1 + (i % 16), 0);
            queued.add(stack);
            final NekoOutputLedger.Token token = ledger.enqueue(stack, false);
            tokens.add(token);
            assertEquals(batchSize > 16, token.rear);
            if (i > 0) {
                assertTrue(token.generation > tokens.get(i - 1).generation);
            }
        }
        assertFalse(ledger.hasOpenBatch());
        // Same-batch same-item stacks share one Drop identity.
        assertEquals(
            batchSize == 1 ? 1 : 2,
            ledger.drops()
                .size());

        final int deliverCount = Math.min(rawDeliver, batchSize);
        for (int i = 0; i < deliverCount; i++) {
            ledger.delivered(queued.get(i), i);
            assertNull(ledger.pending(queued.get(i)));
            assertEquals(tokens.get(i), ledger.slot(i));
            // Quantity-only mutation preserves the exact drop identity.
            final ItemStack resized = queued.get(i)
                .copy();
            resized.stackSize = Math.max(1, (resized.stackSize % 32) + 1);
            ledger.changed(i, resized);
            assertEquals(tokens.get(i), ledger.slot(i));
        }

        final int cancelLimit = Math.min(batchSize, deliverCount + rawCancel);
        for (int i = deliverCount; i < cancelLimit; i++) {
            ledger.cancel(queued.get(i));
            assertNull(ledger.pending(queued.get(i)));
        }

        // Every surviving drop must be referenced by at least one slot or pending entry.
        final Set<Long> referenced = new HashSet<>();
        for (int i = 0; i < NekoOutputLedger.CAPACITY; i++) {
            final NekoOutputLedger.Token slotToken = ledger.slot(i);
            if (slotToken != null) referenced.add(slotToken.dropId);
        }
        for (int i = cancelLimit; i < batchSize; i++) {
            final NekoOutputLedger.Token pendingToken = ledger.pending(queued.get(i));
            assertNotNull(pendingToken);
            referenced.add(pendingToken.dropId);
        }
        assertEquals(
            referenced.size(),
            ledger.drops()
                .size());
        for (NekoOutputLedger.Drop drop : ledger.drops()) {
            assertTrue(referenced.contains(drop.dropId));
        }
    }

    @Property(tries = 200)
    void ledgerRouteWaitingToRearThresholdAndPartialSplit(@ForAll @IntRange(min = 1, max = 10) int settledCount,
        @ForAll @IntRange(min = 1, max = 25) int pendingCount) {
        final NekoOutputLedger ledger = new NekoOutputLedger();
        final int totalBatch = settledCount + pendingCount;
        ledger.beginBatch(totalBatch);

        final List<ItemStack> allStacks = new ArrayList<>();
        for (int i = 0; i < totalBatch; i++) {
            final ItemStack s = stackOf(ITEM_ALPHA, 1, 0);
            allStacks.add(s);
            ledger.enqueue(s, false);
        }
        for (int i = 0; i < settledCount; i++) {
            ledger.delivered(allStacks.get(i), i);
        }

        final long settledDropId = ledger.slot(0).dropId;
        final boolean originallyRear = totalBatch > 16;
        final boolean routed = ledger.routeWaitingToRear(dropId -> false);

        if (pendingCount <= 16) {
            assertFalse(routed);
        } else if (originallyRear) {
            // Already rear from beginBatch(totalBatch > 16).
            assertFalse(routed);
        } else {
            // Unreachable when totalBatch = settledCount + pendingCount > 16, so test cross-batch overflow below.
            assertTrue(routed);
        }

        // Cross-batch overflow case: first batch settled (not rear), second batch adds >16 pending of same item.
        final NekoOutputLedger cross = new NekoOutputLedger();
        cross.beginBatch(Math.min(settledCount, 16));
        final List<ItemStack> batch1 = new ArrayList<>();
        final int b1Size = Math.min(settledCount, 16);
        for (int i = 0; i < b1Size; i++) {
            final ItemStack s = stackOf(ITEM_ALPHA, 1, 0);
            batch1.add(s);
            cross.enqueue(s, false);
        }
        // Deliver half of batch1, leave at least 1 pending if b1Size > 1, then add separate pending items.
        cross.delivered(batch1.get(0), 0);
        final long firstDropId = cross.slot(0).dropId;
        assertFalse(cross.slot(0).rear);

        final List<ItemStack> extras = new ArrayList<>();
        for (int i = 0; i < pendingCount; i++) {
            final ItemStack s = stackOf(ITEM_BETA, 1, i);
            extras.add(s);
            cross.enqueue(s, false);
        }
        final int waitingTotal = (b1Size - 1) + pendingCount;
        final boolean changed = cross.routeWaitingToRear(id -> false);
        if (waitingTotal <= 16) {
            assertFalse(changed);
            assertFalse(cross.slot(0).rear);
        } else {
            assertTrue(changed);
            assertFalse(cross.slot(0).rear, "Already settled non-waiting slot must remain non-rear");
            if (b1Size > 1) {
                final NekoOutputLedger.Token moved = cross.pending(batch1.get(1));
                assertNotNull(moved);
                assertTrue(moved.rear);
                assertNotEquals(firstDropId, moved.dropId, "Partial settled drop must split pending identity");
            }
            for (ItemStack extra : extras) {
                assertTrue(cross.pending(extra).rear);
            }
        }
        assertTrue(settledDropId > 0);
    }

    @Property(tries = 200)
    void ledgerRestoreRoundTripAndCorruptionFallback(@ForAll @IntRange(min = 1, max = 12) int slotCount,
        @ForAll @IntRange(min = 0, max = 8) int queueCount, @ForAll boolean corruptVersion) {
        final NekoOutputLedger original = new NekoOutputLedger();
        final ItemStack[] actual = new ItemStack[NekoOutputLedger.CAPACITY];
        final List<ItemStack> queue = new ArrayList<>();
        final List<NBTTagCompound> pendingTags = new ArrayList<>();

        original.beginBatch(slotCount + queueCount);
        for (int i = 0; i < slotCount; i++) {
            final ItemStack s = stackOf(i % 2 == 0 ? ITEM_ALPHA : ITEM_BETA, 1 + i, i % 3);
            original.enqueue(s, false);
            actual[i] = s;
            original.delivered(s, i);
        }
        for (int i = 0; i < queueCount; i++) {
            final ItemStack s = stackOf(ITEM_ALPHA, 2 + i, i % 2);
            original.enqueue(s, false);
            queue.add(s);
            pendingTags.add(original.pendingTag(s));
        }

        final NBTTagCompound saved = original.write();
        if (corruptVersion) {
            saved.setInteger("version", 99);
        }

        final NekoOutputLedger restored = new NekoOutputLedger();
        restored.restore(saved, actual, queue, pendingTags);

        for (int i = 0; i < slotCount; i++) {
            assertNotNull(restored.slot(i), "Every occupied slot must have a token after restore");
            if (!corruptVersion) {
                assertEquals(original.slot(i).dropId, restored.slot(i).dropId);
                assertEquals(original.slot(i).batchId, restored.slot(i).batchId);
                assertEquals(original.slot(i).generation, restored.slot(i).generation);
                assertEquals(original.slot(i).rear, restored.slot(i).rear);
            }
        }
        for (ItemStack q : queue) {
            assertNotNull(restored.pending(q), "Every queued stack must have a token after restore");
            if (!corruptVersion) {
                assertEquals(original.pending(q).dropId, restored.pending(q).dropId);
                assertEquals(original.pending(q).generation, restored.pending(q).generation);
            }
        }
    }

    @Property(tries = 200)
    void meTransferQueueStaggeredLifecycleAndPartialInjectConservation(
        @ForAll @IntRange(min = 2, max = 64) int initialCount, @ForAll @IntRange(min = 0, max = 64) int rawAccepted) {
        final int acceptedCap = Math.min(rawAccepted, initialCount);
        final ItemStack[] physical = new ItemStack[NekoOutputLedger.CAPACITY];
        physical[0] = stackOf(ITEM_ALPHA, initialCount, 0);
        final AtomicInteger injectedTotal = new AtomicInteger();
        final AtomicInteger injectCalls = new AtomicInteger();

        final NekoMeTransferQueue.UplinkOps uplink = new NekoMeTransferQueue.UplinkOps() {

            @Override
            public boolean canAccept(ItemStack stack) {
                return true;
            }

            @Override
            public IAEItemStack inject(ItemStack stack) {
                injectCalls.incrementAndGet();
                final int take = Math.min(stack.stackSize, acceptedCap);
                injectedTotal.addAndGet(take);
                final int rem = stack.stackSize - take;
                return rem <= 0 ? null : aeRemainder(rem);
            }

            @Override
            public boolean isLost() {
                return false;
            }
        };
        final NekoMeTransferQueue.OutputSlots slots = new NekoMeTransferQueue.OutputSlots() {

            @Override
            public ItemStack get(int slot) {
                return physical[slot];
            }

            @Override
            public void set(int slot, ItemStack stack) {
                physical[slot] = stack;
            }

            @Override
            public long dropId(int slot) {
                return slot + 1L;
            }

            @Override
            public long generation(int slot) {
                return slot + 100L;
            }
        };

        final NekoMeTransferQueue queue = new NekoMeTransferQueue(uplink, slots, () -> {}, () -> true);
        final long t0 = 10_000L;
        queue.enqueueIfMeMode(physical[0], 0, t0);
        // Duplicate admission for the same (slot, dropId, generation) must be idempotent.
        queue.enqueueIfMeMode(physical[0], 0, t0);
        assertEquals(1, queue.size());

        assertEquals(1, queue.phase(0, t0));
        assertEquals(1, queue.phase(0, t0 + NekoMeTransferQueue.ME_TRANSFER_DELAY_MS - 1));
        assertEquals(2, queue.phase(0, t0 + NekoMeTransferQueue.ME_TRANSFER_DELAY_MS));

        // Before delay + fade, no network injection occurs.
        queue.tick(t0 + NekoMeTransferQueue.ME_TRANSFER_DELAY_MS + NekoMeTransferQueue.ME_FADE_MS - 1);
        assertEquals(0, injectCalls.get());
        assertEquals(initialCount, physical[0].stackSize);

        // At delay + fade, exactly one network attempt occurs with exact conservation.
        queue.tick(t0 + NekoMeTransferQueue.ME_TRANSFER_DELAY_MS + NekoMeTransferQueue.ME_FADE_MS);
        assertEquals(1, injectCalls.get());
        final int remainingPhysical = physical[0] == null ? 0 : physical[0].stackSize;
        assertEquals(initialCount, injectedTotal.get() + remainingPhysical);
        if (acceptedCap == initialCount) {
            assertTrue(queue.isEmpty());
            assertNull(physical[0]);
        } else {
            assertEquals(1, queue.size());
            assertNotNull(physical[0]);
            assertEquals(initialCount - acceptedCap, physical[0].stackSize);
        }
    }

    @Property(tries = 200)
    void meTransferQueueFifoRetrieveAndUplinkLossLeavesPhysicalInventoryIntact(
        @ForAll @IntRange(min = 1, max = 12) int entryCount, @ForAll @IntRange(min = 0, max = 12) int rawRetrieve) {
        final ItemStack[] physical = new ItemStack[NekoOutputLedger.CAPACITY];
        final int[] expectedCounts = new int[entryCount];
        for (int i = 0; i < entryCount; i++) {
            expectedCounts[i] = 1 + (i % 16);
            physical[i] = stackOf(ITEM_ALPHA, expectedCounts[i], i);
        }
        final boolean[] lost = { false };
        final List<Integer> resetOrder = new ArrayList<>();

        final NekoMeTransferQueue.UplinkOps uplink = new NekoMeTransferQueue.UplinkOps() {

            @Override
            public boolean canAccept(ItemStack stack) {
                return true;
            }

            @Override
            public IAEItemStack inject(ItemStack stack) {
                return null;
            }

            @Override
            public boolean isLost() {
                return lost[0];
            }
        };
        final NekoMeTransferQueue.OutputSlots slots = new NekoMeTransferQueue.OutputSlots() {

            @Override
            public ItemStack get(int slot) {
                return physical[slot];
            }

            @Override
            public void set(int slot, ItemStack stack) {
                physical[slot] = stack;
            }

            @Override
            public long dropId(int slot) {
                return slot + 1L;
            }

            @Override
            public long generation(int slot) {
                return slot + 1L;
            }

            @Override
            public void visualReset(int slot) {
                resetOrder.add(slot);
            }
        };

        final NekoMeTransferQueue queue = new NekoMeTransferQueue(uplink, slots, () -> {}, () -> true);
        for (int i = 0; i < entryCount; i++) {
            queue.enqueueIfMeMode(physical[i], i, 1_000L);
        }
        assertEquals(entryCount, queue.size());

        final int retrieveCount = Math.min(rawRetrieve, entryCount);
        for (int i = 0; i < retrieveCount; i++) {
            assertTrue(queue.retrieveEarliest());
            assertEquals(
                i,
                resetOrder.get(i)
                    .intValue(),
                "retrieveEarliest must be strict FIFO");
        }
        assertEquals(entryCount - retrieveCount, queue.size());

        // Losing uplink clears remaining jobs on tick while preserving all physical items.
        lost[0] = true;
        queue.tick(2_000L);
        assertTrue(queue.isEmpty());
        assertFalse(queue.retrieveEarliest());
        for (int i = 0; i < entryCount; i++) {
            assertNotNull(physical[i]);
            assertEquals(expectedCounts[i], physical[i].stackSize);
        }
    }

    @Property(tries = 200)
    void bodyGeometryDimensionsAndFitInsideBounds(@ForAll boolean vanilla,
        @ForAll @IntRange(min = -5, max = 50) int renderType, @ForAll boolean block, @ForAll boolean specialVolume,
        @ForAll @DoubleRange(min = -10.0, max = 10.0) double x, @ForAll @DoubleRange(min = -10.0, max = 10.0) double y,
        @ForAll @DoubleRange(min = -10.0, max = 10.0) double z) {
        final Set<Integer> vanillaBlocks = new HashSet<>(
            Arrays.asList(0, 10, 11, 13, 16, 21, 22, 26, 27, 31, 32, 34, 35, 39));
        final boolean expectedNative = !vanilla || renderType < 0
            || renderType > 41
            || vanillaBlocks.contains(renderType);
        assertEquals(expectedNative, NekoOutputBodyGeometry.nativeBlock(vanilla, renderType));

        final SceneBody created = NekoOutputBodyGeometry.create("body-1", block, specialVolume, x, y, z);
        final double expectedHalf = block ? NekoOutputBodyGeometry.BLOCK_HALF
            : specialVolume ? NekoOutputBodyGeometry.SPECIAL_HALF : NekoOutputBodyGeometry.SPRITE_HALF;
        final double expectedDepth = block || specialVolume ? expectedHalf : NekoOutputBodyGeometry.SPRITE_DEPTH;
        assertEquals(expectedHalf, created.halfX, 1e-9);
        assertEquals(expectedHalf, created.halfY, 1e-9);
        assertEquals(expectedDepth, created.halfZ, 1e-9);

        final SceneBounds room = new SceneBounds(-2.0, -2.0, -2.0, 2.0, 2.0, 2.0);
        final SceneBody enlarged = NekoOutputBodyGeometry.enlargeBlock(created, room);
        assertEquals("body-1", enlarged.id);
        assertEquals(NekoOutputBodyGeometry.BLOCK_HALF, enlarged.halfX, 1e-9);
        assertTrue(enlarged.x - enlarged.extentX() >= room.minX - 1e-9);
        assertTrue(enlarged.x + enlarged.extentX() <= room.maxX + 1e-9);
        assertTrue(enlarged.y - enlarged.extentY() >= room.minY - 1e-9);
        assertTrue(enlarged.y + enlarged.extentY() <= room.maxY + 1e-9);
        assertTrue(enlarged.z - enlarged.extentZ() >= room.minZ - 1e-9);
        assertTrue(enlarged.z + enlarged.extentZ() <= room.maxZ + 1e-9);

        final SceneBody flattened = NekoOutputBodyGeometry.flattenInventoryBlock(enlarged, room);
        assertEquals(NekoOutputBodyGeometry.SPRITE_HALF, flattened.halfX, 1e-9);
        assertEquals(NekoOutputBodyGeometry.SPRITE_DEPTH, flattened.halfZ, 1e-9);
        assertTrue(flattened.x - flattened.extentX() >= room.minX - 1e-9);
        assertTrue(flattened.x + flattened.extentX() <= room.maxX + 1e-9);
    }

    @Property(tries = 200)
    void outputTakeModeConservationAndSinkCap(
        @ForAll @Size(min = 1, max = 5) List<@IntRange(min = 1, max = 64) Integer> alphaCounts,
        @ForAll @IntRange(min = 1, max = 64) int betaCount, @ForAll @IntRange(min = -1, max = 3) int mode,
        @ForAll @IntRange(min = -5, max = 400) int requested, @ForAll @IntRange(min = 0, max = 400) int sinkCap) {
        final NekoOutputLedger ledger = new NekoOutputLedger();
        final ItemStack[] slotArray = new ItemStack[NekoOutputLedger.CAPACITY];
        int initialAlphaTotal = 0;
        ledger.beginBatch(alphaCounts.size() + 1);
        for (int i = 0; i < alphaCounts.size(); i++) {
            final int count = alphaCounts.get(i);
            initialAlphaTotal += count;
            final ItemStack stack = stackOf(ITEM_ALPHA, count, 0);
            ledger.enqueue(stack, false);
            slotArray[i] = stack;
            ledger.delivered(stack, i);
        }
        final int betaSlot = alphaCounts.size();
        final ItemStack betaStack = stackOf(ITEM_BETA, betaCount, 0);
        ledger.enqueue(betaStack, false);
        slotArray[betaSlot] = betaStack;
        ledger.delivered(betaStack, betaSlot);

        final long dropId = ledger.slot(0).dropId;
        final NekoOutputTake.Slots slots = new NekoOutputTake.Slots() {

            @Override
            public ItemStack get(int slot) {
                return slotArray[slot];
            }

            @Override
            public void set(int slot, ItemStack item) {
                slotArray[slot] = item;
            }
        };

        // Generation mismatch must always reject with 0 taken.
        assertEquals(0, NekoOutputTake.take(ledger, slots, offered -> offered.stackSize, dropId, dropId + 1, 0, 10));

        final AtomicInteger sinkRemaining = new AtomicInteger(sinkCap);
        final int taken = NekoOutputTake.take(ledger, slots, offered -> {
            final int accept = Math.min(offered.stackSize, sinkRemaining.get());
            sinkRemaining.addAndGet(-accept);
            return accept;
        }, dropId, dropId, mode, requested);

        final int expectedTarget;
        if (mode < 0 || mode > 2) {
            expectedTarget = 0;
        } else if (mode == 0) {
            expectedTarget = initialAlphaTotal;
        } else if (mode == 1) {
            expectedTarget = (initialAlphaTotal + 1) / 2;
        } else {
            expectedTarget = Math.min(initialAlphaTotal, Math.max(0, requested));
        }

        final int expectedTaken = Math.min(expectedTarget, sinkCap);
        assertEquals(expectedTaken, taken);

        int remainingAlpha = 0;
        for (int i = 0; i < alphaCounts.size(); i++) {
            if (slotArray[i] != null) {
                assertTrue(slotArray[i].stackSize > 0, "Zero-size stack must be cleared to null");
                remainingAlpha += slotArray[i].stackSize;
            }
        }
        assertEquals(initialAlphaTotal - taken, remainingAlpha);
        // Unrelated item B in betaSlot must remain untouched.
        assertNotNull(slotArray[betaSlot]);
        assertEquals(betaCount, slotArray[betaSlot].stackSize);

        // Null/empty enqueue guard.
        assertThrows(IllegalArgumentException.class, () -> ledger.enqueue(null, false));
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.reincarnation.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

import com.miaokatze.gtit.common.items.infinitycell.NetworkStockMerge;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;

/**
 * Pure-JVM jqwik property suite covering {@link ReincarnationCycle}, {@link ReincarnationGrantGate},
 * {@link ReincarnationFingerprints}, {@link ReincarnationStore}, {@link ReincarnationSaveGuard},
 * {@link ReincarnationGrantProgress}, and {@link NetworkStockMerge}.
 *
 * <p>
 * Note: {@code InfinityStackTypes} static initialization references {@code AEItemStackType.ITEM_STACK_TYPE},
 * which pulls in {@code fastutil}'s {@code ObjectLongPair} unavailable on the pure-JVM test classpath, so it is
 * excluded from pure-JVM property execution.
 */
public final class ReincarnationCoreAndStockMergePropertyTest {

    public interface StubAeStack extends IAEStack<StubAeStack> {
    }

    private static StubAeStack stubStack(String id, long size) {
        final long[] count = { size };
        return (StubAeStack) Proxy.newProxyInstance(
            StubAeStack.class.getClassLoader(),
            new Class<?>[] { StubAeStack.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getStackSize":
                        return count[0];
                    case "setStackSize":
                        count[0] = (Long) args[0];
                        return proxy;
                    case "copy":
                        return stubStack(id, count[0]);
                    case "isSameType":
                    case "equals":
                        return args[0] != null && args[0].toString()
                            .startsWith("Stub(" + id + ":");
                    case "hashCode":
                        return id.hashCode();
                    case "toString":
                        return "Stub(" + id + ":" + count[0] + ")";
                    default:
                        throw new AssertionError("Unexpected stack call: " + method.getName());
                }
            });
    }

    @SuppressWarnings("unchecked")
    private static IItemList<StubAeStack> singleEntryList(StubAeStack[] holder) {
        return (IItemList<StubAeStack>) Proxy.newProxyInstance(
            IItemList.class.getClassLoader(),
            new Class<?>[] { IItemList.class },
            (proxy, method, args) -> {
                if ("findPrecise".equals(method.getName())) return holder[0];
                if ("add".equals(method.getName())) {
                    final StubAeStack inc = (StubAeStack) args[0];
                    if (inc == null) return null;
                    if (holder[0] == null) {
                        holder[0] = inc.copy();
                    } else {
                        holder[0].setStackSize(holder[0].getStackSize() + inc.getStackSize());
                    }
                    return null;
                }
                throw new AssertionError("Unexpected list call: " + method.getName());
            });
    }

    private static long foldMerge(long... amounts) {
        final StubAeStack[] holder = { null };
        final IItemList<StubAeStack> list = singleEntryList(holder);
        for (long amt : amounts) {
            final StubAeStack incoming = stubStack("k", amt);
            final StubAeStack contribution = NetworkStockMerge.contribution(list, incoming);
            list.add(contribution);
        }
        return holder[0] == null ? 0L : holder[0].getStackSize();
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder())
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {}
                });
        }
    }

    @Property(tries = 200)
    void reincarnationCycleStateMachineLifecycleAndFingerprintPermanence(@ForAll long msb, @ForAll long lsb,
        @ForAll long seed, @ForAll @Size(min = 1, max = 6) List<@IntRange(min = 0, max = 100) Integer> metas) {
        final String uuid = new UUID(msb, lsb).toString();
        final ReincarnationCycle cycle = new ReincarnationCycle(uuid);
        assertEquals(ReincarnationCycle.CycleState.IDLE, cycle.getCycleState());
        assertTrue(cycle.canDeposit());
        assertFalse(cycle.canConfirmReincarnation());
        assertFalse(cycle.canClaimGrant());
        assertThrows(IllegalStateException.class, () -> cycle.confirmReincarnation(seed));
        assertThrows(IllegalStateException.class, cycle::claimGrant);

        final List<ReincarnationCycle.ItemRef> items = new ArrayList<>();
        for (int i = 0; i < metas.size(); i++) {
            items.add(new ReincarnationCycle.ItemRef("minecraft:item_" + i, metas.get(i)));
        }
        cycle.deposit(items);
        assertEquals(ReincarnationCycle.CycleState.DEPOSITED, cycle.getCycleState());
        assertThrows(IllegalStateException.class, () -> cycle.deposit(items));
        assertThrows(IllegalStateException.class, cycle::claimGrant);

        final String fp = cycle.confirmReincarnation(seed);
        assertEquals(ReincarnationFingerprints.fingerprintOf(seed), fp);
        assertEquals(ReincarnationCycle.CycleState.EXECUTED, cycle.getCycleState());
        assertTrue(cycle.hasFingerprint(fp));
        // EXECUTED locks pending list against add/withdraw.
        assertThrows(IllegalStateException.class, () -> cycle.addPendingItem(items.get(0)));
        assertThrows(IllegalStateException.class, () -> cycle.withdraw(items.get(0)));

        final List<ReincarnationCycle.ItemRef> claimed = cycle.claimGrant();
        assertEquals(items, claimed);
        assertEquals(ReincarnationCycle.CycleState.IDLE, cycle.getCycleState());
        assertTrue(
            cycle.getPendingItems()
                .isEmpty());
        // Fingerprint survives claimGrant permanently.
        assertTrue(cycle.hasFingerprint(fp));
    }

    @Property(tries = 200)
    void reincarnationCycleHullProgressAndRowClampingInvariants(
        @ForAll @IntRange(min = 0, max = ReincarnationCycle.COLUMN_COUNT - 1) int col,
        @ForAll @IntRange(min = 0, max = 1000) int deltaA, @ForAll @IntRange(min = 0, max = 1000) int deltaB,
        @ForAll @IntRange(min = -20, max = 20) int requestedRows) {
        final ReincarnationCycle cycle = new ReincarnationCycle(
            UUID.randomUUID()
                .toString());
        cycle.recordHullConsumption(col, deltaA);
        cycle.recordHullConsumption(col, deltaB);
        assertEquals(deltaA + deltaB, cycle.getHullProgress()[col]);
        assertThrows(IllegalArgumentException.class, () -> cycle.recordHullConsumption(col, -1));
        assertThrows(
            IllegalArgumentException.class,
            () -> cycle.recordHullConsumption(ReincarnationCycle.COLUMN_COUNT, 1));

        assertFalse(cycle.isColumnUnlocked(col));
        cycle.unlockColumn(col);
        assertTrue(cycle.isColumnUnlocked(col));
        cycle.unlockColumn(col);
        assertTrue(cycle.isColumnUnlocked(col));

        cycle.setUnlockedRows(requestedRows);
        final int expectedRows = Math
            .max(ReincarnationCycle.MIN_UNLOCKED_ROWS, Math.min(ReincarnationCycle.MAX_UNLOCKED_ROWS, requestedRows));
        assertEquals(expectedRows, cycle.getUnlockedRows());
    }

    @Property(tries = 200)
    void reincarnationGrantGateTruthTableAndMonotonicity(@ForAll boolean canClaim, @ForAll boolean grantClaimed,
        @ForAll boolean grantStartedHere, @ForAll @LongRange(min = -5, max = 5000) long playTicks) {
        final boolean allowed = ReincarnationGrantGate.shouldGrant(canClaim, grantClaimed, grantStartedHere, playTicks);
        final boolean expected = canClaim && !grantClaimed && (grantStartedHere || playTicks == 0L);
        assertEquals(expected, allowed);

        // Monotonicity in canClaim and grantStartedHere; anti-monotonicity in grantClaimed.
        if (allowed) {
            assertTrue(ReincarnationGrantGate.shouldGrant(true, grantClaimed, grantStartedHere, playTicks));
            assertTrue(ReincarnationGrantGate.shouldGrant(canClaim, false, grantStartedHere, playTicks));
            assertTrue(ReincarnationGrantGate.shouldGrant(canClaim, grantClaimed, true, playTicks));
        }
        assertFalse(ReincarnationGrantGate.shouldGrant(false, grantClaimed, grantStartedHere, playTicks));
        assertFalse(ReincarnationGrantGate.shouldGrant(canClaim, true, grantStartedHere, playTicks));
    }

    @Property(tries = 200)
    void reincarnationFingerprintsDeterminismFormatAndCollisionResistance(@ForAll long seedA, @ForAll long seedB) {
        final String fpA = ReincarnationFingerprints.fingerprintOf(seedA);
        final String fpA2 = ReincarnationFingerprints.fingerprintOf(seedA);
        final String fpB = ReincarnationFingerprints.fingerprintOf(seedB);

        assertEquals(fpA, fpA2);
        assertEquals(64, fpA.length());
        assertTrue(fpA.matches("[0-9a-f]{64}"));
        assertEquals(seedA == seedB, fpA.equals(fpB));
    }

    @Property(tries = 200)
    void reincarnationStorePersistenceDeliveryMonotonicityAndCorruptionMercy(@ForAll long seed,
        @ForAll @IntRange(min = 1, max = 6) int itemCount, @ForAll @IntRange(min = 0, max = 10) int step1,
        @ForAll @IntRange(min = 0, max = 10) int step2) throws IOException {
        final Path tempDir = Files.createTempDirectory("gtit-reinc-store");
        try {
            final ReincarnationStore store = new ReincarnationStore(tempDir.toFile());
            final String uuid = UUID.randomUUID()
                .toString();
            final String otherUuid = UUID.randomUUID()
                .toString();

            final ReincarnationCycle cycle = new ReincarnationCycle(uuid);
            final List<ReincarnationCycle.ItemRef> items = new ArrayList<>();
            for (int i = 0; i < itemCount; i++) {
                items.add(new ReincarnationCycle.ItemRef("minecraft:ingot_" + i, i));
            }
            cycle.deposit(items);
            final String fp = cycle.confirmReincarnation(seed);
            store.save(cycle);

            final ReincarnationCycle loaded = store.load(uuid);
            assertEquals(ReincarnationCycle.CycleState.EXECUTED, loaded.getCycleState());
            assertEquals(items, loaded.getPendingItems());
            assertTrue(loaded.hasFingerprint(fp));

            // Cross-player isolation: different UUID receives clean empty IDLE cycle.
            final ReincarnationCycle foreign = store.load(otherUuid);
            assertEquals(ReincarnationCycle.CycleState.IDLE, foreign.getCycleState());
            assertTrue(
                foreign.getPendingItems()
                    .isEmpty());

            // Delivery progress is monotonic and clamped to [0, itemCount].
            store.markGrantDelivered(uuid, step1);
            final int after1 = Math.min(Math.max(0, step1), itemCount);
            assertEquals(after1, store.readGrantDelivered(uuid));
            store.markGrantDelivered(uuid, step2);
            final int after2 = Math.max(after1, Math.min(Math.max(0, step2), itemCount));
            assertEquals(after2, store.readGrantDelivered(uuid));

            // Corrupting the file triggers last-mercy fallback (clean IDLE cycle, no exception).
            Files.write(
                store.getFile()
                    .toPath(),
                new byte[] { 0x00, 0x01, 0x02, 0x03 });
            final ReincarnationCycle mercy = store.load(uuid);
            assertEquals(ReincarnationCycle.CycleState.IDLE, mercy.getCycleState());
            assertTrue(
                mercy.getPendingItems()
                    .isEmpty());
        } finally {
            deleteTree(tempDir);
        }
    }

    @Property(tries = 200)
    void networkStockMergeSaturationNonOverflowAndExactness(
        @ForAll @LongRange(min = 0, max = Long.MAX_VALUE) long existing,
        @ForAll @LongRange(min = -100, max = Long.MAX_VALUE) long incoming) {
        final StubAeStack[] holder = { existing == 0 ? null : stubStack("item", existing) };
        final IItemList<StubAeStack> list = singleEntryList(holder);
        final StubAeStack incStack = stubStack("item", incoming);
        final StubAeStack contribution = NetworkStockMerge.contribution(list, incStack);

        if (incoming <= 0 || existing <= 0) {
            assertSame(incStack, contribution);
            return;
        }
        final BigInteger exactSum = BigInteger.valueOf(existing)
            .add(BigInteger.valueOf(incoming));
        final BigInteger longMax = BigInteger.valueOf(Long.MAX_VALUE);
        if (exactSum.compareTo(longMax) <= 0) {
            assertSame(incStack, contribution);
            assertEquals(incoming, contribution.getStackSize());
        } else {
            assertEquals(Long.MAX_VALUE - existing, contribution.getStackSize());
            assertEquals(Long.MAX_VALUE, existing + contribution.getStackSize());
        }
        assertEquals(null, NetworkStockMerge.contribution(list, null));
    }

    @Property(tries = 200)
    void networkStockMergeCommutativityAndAssociativityUnderSaturation(
        @ForAll @LongRange(min = 0, max = Long.MAX_VALUE) long a,
        @ForAll @LongRange(min = 0, max = Long.MAX_VALUE) long b,
        @ForAll @LongRange(min = 0, max = Long.MAX_VALUE) long c) {
        final BigInteger exactAbc = BigInteger.valueOf(a)
            .add(BigInteger.valueOf(b))
            .add(BigInteger.valueOf(c))
            .min(BigInteger.valueOf(Long.MAX_VALUE));
        final long expected = exactAbc.longValueExact();

        assertEquals(expected, foldMerge(a, b, c));
        assertEquals(expected, foldMerge(c, b, a));
        assertEquals(expected, foldMerge(b, c, a));
        // Associativity: fold(fold(a, b), c) == fold(a, fold(b, c))
        assertEquals(foldMerge(foldMerge(a, b), c), foldMerge(a, foldMerge(b, c)));
    }

    @Property(tries = 200)
    void reincarnationSaveGuardAndGrantProgressContiguousPrefixInvariants(@ForAll long seed,
        @ForAll @IntRange(min = 0, max = 5) int initialDelivered,
        @ForAll @Size(min = 1, max = 10) List<@IntRange(min = 0, max = 8) Integer> attemptedIndices) {
        final String uuid = UUID.randomUUID()
            .toString();
        final List<ReincarnationCycle.ItemRef> item = Collections
            .singletonList(new ReincarnationCycle.ItemRef("minecraft:diamond", 0));

        // Null defense: either null never requests reload.
        assertFalse(ReincarnationSaveGuard.needsReloadBeforeSave(null, new ReincarnationCycle(uuid)));
        assertFalse(ReincarnationSaveGuard.needsReloadBeforeSave(new ReincarnationCycle(uuid), null));

        // Disk EXECUTED vs stale memory IDLE/DEPOSITED must trigger reload.
        final ReincarnationCycle diskExecuted = new ReincarnationCycle(uuid);
        diskExecuted.deposit(item);
        diskExecuted.confirmReincarnation(seed);
        final ReincarnationCycle staleIdle = new ReincarnationCycle(uuid);
        assertTrue(ReincarnationSaveGuard.needsReloadBeforeSave(staleIdle, diskExecuted));
        assertFalse(ReincarnationSaveGuard.needsReloadBeforeSave(diskExecuted, diskExecuted));

        // Memory EXECUTED vs disk already claimed (IDLE with matching fingerprint) must trigger reload;
        // disk last-mercy empty IDLE (no fingerprint) must NOT discard in-memory mailbox.
        final ReincarnationCycle diskClaimed = new ReincarnationCycle(uuid);
        diskClaimed.addFingerprint(ReincarnationFingerprints.fingerprintOf(seed));
        assertTrue(ReincarnationSaveGuard.needsReloadBeforeSave(diskExecuted, diskClaimed));
        assertFalse(ReincarnationSaveGuard.needsReloadBeforeSave(diskExecuted, staleIdle));

        // Contiguous delivery prefix: only index == current delivered advances prefix; duplicates/gaps are no-ops.
        final ReincarnationGrantProgress progress = new ReincarnationGrantProgress(initialDelivered);
        final AtomicInteger handoffs = new AtomicInteger();
        final AtomicInteger lastPersisted = new AtomicInteger(initialDelivered);
        int expected = initialDelivered;
        for (int idx : attemptedIndices) {
            final int beforeHandoffs = handoffs.get();
            progress.deliver(idx, handoffs::incrementAndGet, lastPersisted::set);
            if (idx == expected) {
                expected++;
                assertEquals(beforeHandoffs + 1, handoffs.get());
                assertEquals(expected, lastPersisted.get());
            } else {
                assertEquals(beforeHandoffs, handoffs.get());
            }
            assertEquals(expected, progress.getDelivered());
        }
        assertThrows(IllegalArgumentException.class, () -> new ReincarnationGrantProgress(-1));
    }
}

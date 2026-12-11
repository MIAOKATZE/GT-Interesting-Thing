// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.api.config.Actionable;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;

/**
 * D3 property-based suite locking BigInteger exact stock conservation, non-negativity,
 * split/merge symmetry, > Long.MAX_VALUE boundary safety, and disk snapshot persistence
 * (commit 31702fc) without booting a Minecraft world.
 */
public final class InfinityExactStockPropertyTest {

    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static final InfinityExactAmount PERSISTENCE_CAP = createPersistenceCap();

    private static InfinityExactAmount createPersistenceCap() {
        final char[] digits = new char[65535];
        Arrays.fill(digits, '9');
        return InfinityExactAmount.parse(new String(digits));
    }

    public interface StubStack extends IAEStack<StubStack> {
    }

    private static StubStack stubStack(String id, long size) {
        final long[] count = { size };
        return (StubStack) Proxy.newProxyInstance(
            StubStack.class.getClassLoader(),
            new Class<?>[] { StubStack.class },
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
                        return args[0] != null && args[0].toString()
                            .startsWith("Stub(" + id + ":");
                    case "equals":
                        return args[0] != null && args[0].toString()
                            .startsWith("Stub(" + id + ":");
                    case "hashCode":
                        return id.hashCode();
                    case "toString":
                        return "Stub(" + id + ":" + count[0] + ")";
                    default:
                        throw new AssertionError("Unexpected stack operation " + method);
                }
            });
    }

    private static final class ExactCellHarness {

        final DataStorage storage = new DataStorage(UUID.randomUUID(), (IAEStackType<?>) null);
        StubStack stored;
        int saves;

        @SuppressWarnings("unchecked")
        final IItemList<StubStack> list = (IItemList<StubStack>) Proxy.newProxyInstance(
            IItemList.class.getClassLoader(),
            new Class<?>[] { IItemList.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "findPrecise":
                        return stored;
                    case "add":
                        stored = (StubStack) args[0];
                        return null;
                    default:
                        throw new AssertionError("Unexpected list operation " + method);
                }
            });

        BigInteger exactStock() {
            if (stored == null) return BigInteger.ZERO;
            final InfinityExactAmount overflow = storage.overflowAmount(stored);
            if (overflow != null) return new BigInteger(overflow.toDecimalString());
            return BigInteger.valueOf(stored.getStackSize());
        }

        long visibleStock() {
            return stored == null ? 0L : stored.getStackSize();
        }
    }

    @Provide
    Arbitrary<BigInteger> nonNegativeExactValues() {
        final Arbitrary<BigInteger> edgeCases = Arbitraries.of(
            BigInteger.ZERO,
            BigInteger.ONE,
            LONG_MAX.subtract(BigInteger.ONE),
            LONG_MAX,
            LONG_MAX.add(BigInteger.ONE),
            BigInteger.ONE.shiftLeft(126)
                .subtract(BigInteger.ONE),
            BigInteger.ONE.shiftLeft(126),
            BigInteger.ONE.shiftLeft(189)
                .subtract(BigInteger.ONE),
            BigInteger.ONE.shiftLeft(189),
            BigInteger.ONE.shiftLeft(252));
        final Arbitrary<BigInteger> small = Arbitraries.bigIntegers()
            .between(BigInteger.ZERO, LONG_MAX);
        final Arbitrary<BigInteger> large = Arbitraries.bigIntegers()
            .between(LONG_MAX.add(BigInteger.ONE), BigInteger.ONE.shiftLeft(320));
        return Arbitraries.frequencyOf(
            net.jqwik.api.Tuple.of(2, edgeCases),
            net.jqwik.api.Tuple.of(4, small),
            net.jqwik.api.Tuple.of(4, large));
    }

    @Provide
    Arbitrary<Long> boundaryLongRequests() {
        final Arbitrary<Long> edges = Arbitraries
            .of(0L, 1L, 2L, 64L, (long) Integer.MAX_VALUE, Long.MAX_VALUE - 1L, Long.MAX_VALUE);
        final Arbitrary<Long> positive = Arbitraries.longs()
            .between(1L, Long.MAX_VALUE);
        return Arbitraries.frequencyOf(net.jqwik.api.Tuple.of(3, edges), net.jqwik.api.Tuple.of(7, positive));
    }

    @Provide
    Arbitrary<String> malformedDecimals() {
        return Arbitraries.oneOf(
            Arbitraries.of("", "-1", "+1", " 1", "1 ", "1_000", "12a34", "\uff10", "\uff19", "0x10"),
            Arbitraries.strings()
                .withCharRange('a', 'z')
                .ofMinLength(1)
                .ofMaxLength(16));
    }

    @Property(tries = 200)
    void exactAmountDecimalRoundTripAndVisibilityMatchesBigInteger(@ForAll("nonNegativeExactValues") BigInteger value) {
        final InfinityExactAmount parsed = InfinityExactAmount.parse(value.toString());
        assertEquals(value.toString(), parsed.toDecimalString());
        assertEquals(
            value.min(LONG_MAX)
                .longValueExact(),
            parsed.visible());
        assertEquals(value.compareTo(LONG_MAX) > 0, parsed.exceedsLong());
        assertTrue(parsed.isPersistable());
    }

    @Property(tries = 200)
    void exactAmountAdditionIsCommutativeAssociativeAndConservesSum(@ForAll("nonNegativeExactValues") BigInteger a,
        @ForAll("nonNegativeExactValues") BigInteger b, @ForAll("nonNegativeExactValues") BigInteger c) {
        final InfinityExactAmount ea = InfinityExactAmount.parse(a.toString());
        final InfinityExactAmount eb = InfinityExactAmount.parse(b.toString());
        final InfinityExactAmount ec = InfinityExactAmount.parse(c.toString());

        final BigInteger expectedAB = a.add(b);
        assertEquals(
            expectedAB.toString(),
            ea.add(eb)
                .toDecimalString());
        assertEquals(
            expectedAB.toString(),
            eb.add(ea)
                .toDecimalString());

        final BigInteger expectedABC = expectedAB.add(c);
        assertEquals(
            expectedABC.toString(),
            ea.add(eb)
                .add(ec)
                .toDecimalString());
        assertEquals(
            expectedABC.toString(),
            ea.add(eb.add(ec))
                .toDecimalString());
        assertEquals(
            a.toString(),
            ea.add(InfinityExactAmount.of(0))
                .toDecimalString());
    }

    @Property(tries = 200)
    void exactAmountSplitMergeSymmetryAcrossLongMaxAndLimbBoundaries(
        @ForAll("nonNegativeExactValues") BigInteger initial, @ForAll("boundaryLongRequests") long delta) {
        final InfinityExactAmount base = InfinityExactAmount.parse(initial.toString());

        // Add then subtract restores the exact original value even across Long.MAX_VALUE / limb transitions.
        final InfinityExactAmount raised = base.add(delta);
        assertEquals(
            initial.add(BigInteger.valueOf(delta))
                .toString(),
            raised.toDecimalString());
        final InfinityExactAmount restored = raised.subtract(delta);
        assertEquals(initial.toString(), restored.toDecimalString());
        assertEquals(base.visible(), restored.visible());
        assertEquals(base.exceedsLong(), restored.exceedsLong());

        // Split within visible range then merge back restores initial exactly.
        final long debit = Math.min(delta, base.visible());
        final InfinityExactAmount splitLeft = base.subtract(debit);
        final InfinityExactAmount merged = splitLeft.add(debit);
        assertEquals(initial.toString(), merged.toDecimalString());
    }

    @Property(tries = 200)
    void exactAmountRejectsNegativeAndMalformedInputs(@ForAll @LongRange(min = Long.MIN_VALUE, max = -1L) long negative,
        @ForAll @LongRange(min = 0L, max = Long.MAX_VALUE - 1L) long baseVal,
        @ForAll("malformedDecimals") String badDecimal) {
        assertThrows(IllegalArgumentException.class, () -> InfinityExactAmount.of(negative));
        final InfinityExactAmount base = InfinityExactAmount.of(baseVal);
        assertThrows(IllegalArgumentException.class, () -> base.subtract(negative));
        assertThrows(IllegalArgumentException.class, () -> base.subtract(baseVal + 1L));
        assertThrows(IllegalArgumentException.class, () -> InfinityExactAmount.parse(badDecimal));
    }

    @Property(tries = 200)
    void exactAmountPersistenceBudgetAtDecimalCeiling(@ForAll @LongRange(min = 1L, max = Long.MAX_VALUE) long headroom,
        @ForAll @LongRange(min = 1L, max = 10_000L) long overflow) {
        assertTrue(PERSISTENCE_CAP.isPersistable());
        assertEquals(0L, PERSISTENCE_CAP.remainingPersistableCapacity());

        final InfinityExactAmount below = PERSISTENCE_CAP.subtract(headroom);
        assertTrue(below.isPersistable());
        assertEquals(headroom, below.remainingPersistableCapacity());

        final InfinityExactAmount above = PERSISTENCE_CAP.add(overflow);
        assertFalse(above.isPersistable());
        assertEquals(0L, above.remainingPersistableCapacity());
    }

    @Property(tries = 200)
    void transferExactModeConservesBigIntegerStockAcrossLongMaxBoundary(
        @ForAll @Size(min = 1, max = 18) List<@LongRange(min = Long.MIN_VALUE, max = Long.MAX_VALUE) Long> ops,
        @ForAll @IntRange(min = 0, max = 3) int initialMultipleOfLongMax) {
        final ExactCellHarness cell = new ExactCellHarness();
        BigInteger expected = BigInteger.ZERO;

        // Seed above or near Long.MAX_VALUE so multi-limb overflow transitions are heavily exercised.
        for (int i = 0; i < initialMultipleOfLongMax; i++) {
            final StubStack remainder = InfinityCellTransfer.inject(
                cell.list,
                stubStack("k", Long.MAX_VALUE),
                Actionable.MODULATE,
                Long.MAX_VALUE,
                cell.storage,
                true,
                changed -> cell.saves++);
            assertNull(remainder);
            expected = expected.add(LONG_MAX);
        }

        for (final long raw : ops) {
            final int savesBefore = cell.saves;
            final BigInteger stockBefore = cell.exactStock();
            assertEquals(expected, stockBefore);

            if (raw >= 0) {
                // Simulate first: must not mutate stock or trigger save.
                final StubStack simRem = InfinityCellTransfer.inject(
                    cell.list,
                    stubStack("k", raw),
                    Actionable.SIMULATE,
                    Long.MAX_VALUE,
                    cell.storage,
                    true,
                    changed -> cell.saves++);
                assertEquals(savesBefore, cell.saves);
                assertEquals(expected, cell.exactStock());

                final StubStack modRem = InfinityCellTransfer.inject(
                    cell.list,
                    stubStack("k", raw),
                    Actionable.MODULATE,
                    Long.MAX_VALUE,
                    cell.storage,
                    true,
                    changed -> cell.saves++);
                final long simRemSize = simRem == null ? 0L : simRem.getStackSize();
                final long modRemSize = modRem == null ? 0L : modRem.getStackSize();
                assertEquals(simRemSize, modRemSize);

                if (raw == 0L) {
                    assertEquals(savesBefore, cell.saves);
                } else {
                    final long accepted = raw - modRemSize;
                    expected = expected.add(BigInteger.valueOf(accepted));
                    assertEquals(expected, cell.exactStock());
                    assertEquals(
                        expected.min(LONG_MAX)
                            .longValueExact(),
                        cell.visibleStock());
                    assertTrue(
                        cell.exactStock()
                            .signum() >= 0);
                }
            } else {
                // Use magnitude for extraction (handle Long.MIN_VALUE safely by clamping to Long.MAX_VALUE).
                final long request = raw == Long.MIN_VALUE ? Long.MAX_VALUE : -raw;
                final StubStack simOut = InfinityCellTransfer.extract(
                    cell.list,
                    stubStack("k", request),
                    Actionable.SIMULATE,
                    cell.storage,
                    changed -> cell.saves++);
                assertEquals(savesBefore, cell.saves);
                assertEquals(expected, cell.exactStock());

                final StubStack modOut = InfinityCellTransfer.extract(
                    cell.list,
                    stubStack("k", request),
                    Actionable.MODULATE,
                    cell.storage,
                    changed -> cell.saves++);
                final long expectedRemoved = Math.min(
                    request,
                    expected.min(LONG_MAX)
                        .longValueExact());
                if (expectedRemoved == 0L) {
                    assertNull(simOut);
                    assertNull(modOut);
                    assertEquals(savesBefore, cell.saves);
                } else {
                    assertNotNull(simOut);
                    assertNotNull(modOut);
                    assertEquals(expectedRemoved, simOut.getStackSize());
                    assertEquals(expectedRemoved, modOut.getStackSize());
                    expected = expected.subtract(BigInteger.valueOf(expectedRemoved));
                    assertEquals(expected, cell.exactStock());
                    assertEquals(
                        expected.min(LONG_MAX)
                            .longValueExact(),
                        cell.visibleStock());
                    assertTrue(
                        cell.exactStock()
                            .signum() >= 0);
                }
            }
        }
    }

    @Property(tries = 200)
    void transferLegacyModeCapsAtLongMaxWithoutSignedOverflow(
        @ForAll @LongRange(min = 1L, max = Long.MAX_VALUE) long first,
        @ForAll @LongRange(min = 1L, max = Long.MAX_VALUE) long second,
        @ForAll @LongRange(min = 1L, max = Long.MAX_VALUE) long capacity) {
        final ExactCellHarness cell = new ExactCellHarness();

        final StubStack rem1 = InfinityCellTransfer.inject(
            cell.list,
            stubStack("legacy", first),
            Actionable.MODULATE,
            capacity,
            cell.storage,
            false,
            changed -> cell.saves++);
        final long accepted1 = Math.min(first, capacity);
        assertEquals(first - accepted1, rem1 == null ? 0L : rem1.getStackSize());
        assertEquals(accepted1, cell.visibleStock());

        final int savesBeforeSecond = cell.saves;
        final StubStack rem2 = InfinityCellTransfer.inject(
            cell.list,
            stubStack("legacy", second),
            Actionable.MODULATE,
            capacity,
            cell.storage,
            false,
            changed -> cell.saves++);
        final long headroom = Long.MAX_VALUE - accepted1;
        final long accepted2 = Math.min(Math.min(second, capacity), headroom);
        assertEquals(second - accepted2, rem2 == null ? 0L : rem2.getStackSize());
        assertEquals(accepted1 + accepted2, cell.visibleStock());
        assertTrue(cell.visibleStock() >= 0L);
        if (accepted2 == 0L) {
            assertEquals(savesBeforeSecond, cell.saves);
        }
    }

    @Property(tries = 200)
    void diskSnapshotsRoundTripAndExactFormatFlag(@ForAll("nonNegativeExactValues") BigInteger exactValue,
        @ForAll @IntRange(min = 1, max = 5) int initialEntries, @ForAll boolean replaceUpdate) throws IOException {
        final Path tempDir = Files.createTempDirectory("gtit-inf-snap-prop");
        try {
            final InfinityDiskFiles files = new InfinityDiskFiles(tempDir);
            final InfinityDiskSnapshots snapshots = new InfinityDiskSnapshots(files);
            final UUID diskId = UUID.randomUUID();

            final Map<Object, NBTTagCompound> seededEntries = new LinkedHashMap<>();
            final Object firstKey = new Object();
            for (int i = 0; i < initialEntries; i++) {
                final NBTTagCompound entry = new NBTTagCompound();
                entry.setString("id", "entry_" + i);
                entry.setLong("Cnt", i + 1L);
                seededEntries.put(i == 0 ? firstKey : new Object(), entry);
            }
            final Map<String, Map<Object, NBTTagCompound>> initialChannels = new LinkedHashMap<>();
            initialChannels.put("item", seededEntries);
            snapshots.seed(diskId, initialChannels);

            final NBTTagCompound updatedEntry = new NBTTagCompound();
            updatedEntry.setString("id", "entry_exact");
            final boolean isOverflow = exactValue.compareTo(LONG_MAX) > 0;
            updatedEntry.setLong(
                "Cnt",
                exactValue.min(LONG_MAX)
                    .longValueExact());
            if (isOverflow) {
                updatedEntry.setString(InfinityCellConstants.EXACT_STORED_AMOUNT, exactValue.toString());
            }

            final Map<Object, NBTTagCompound> deltaEntries = new LinkedHashMap<>();
            deltaEntries.put(firstKey, updatedEntry);
            final Map<String, Map<Object, NBTTagCompound>> deltaChannels = Collections
                .singletonMap("item", deltaEntries);
            snapshots
                .save(Collections.singletonMap(diskId, new InfinityDiskSnapshots.Update(replaceUpdate, deltaChannels)));

            final InfinityDiskFiles reader = new InfinityDiskFiles(tempDir);
            final Map<UUID, NBTTagCompound> loaded = reader.load();
            assertNotNull(loaded);
            assertEquals(isOverflow, reader.allowsExactAmounts());
            assertTrue(loaded.containsKey(diskId));

            final NBTTagList loadedItems = loaded.get(diskId)
                .getTagList("item", 10);
            final int expectedCount = replaceUpdate ? 1 : initialEntries;
            assertEquals(expectedCount, loadedItems.tagCount());

            boolean foundExact = false;
            for (int i = 0; i < loadedItems.tagCount(); i++) {
                final NBTTagCompound tag = loadedItems.getCompoundTagAt(i);
                if ("entry_exact".equals(tag.getString("id"))) {
                    foundExact = true;
                    assertEquals(
                        exactValue.min(LONG_MAX)
                            .longValueExact(),
                        tag.getLong("Cnt"));
                    if (isOverflow) {
                        assertEquals(exactValue.toString(), tag.getString(InfinityCellConstants.EXACT_STORED_AMOUNT));
                    } else {
                        assertFalse(tag.hasKey(InfinityCellConstants.EXACT_STORED_AMOUNT));
                    }
                }
            }
            assertTrue(foundExact);
        } finally {
            try (Stream<Path> walk = Files.walk(tempDir)) {
                walk.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {}
                    });
            }
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.pocket;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;

/**
 * Pure-JVM jqwik property suite covering {@link PocketMagnetFilter}, {@link PocketRotationCursor},
 * {@link PocketUpgradeSwitches}, {@link PocketInventory} slot/limit arithmetic,
 * {@link TaumAspectAmounts}, and {@link TaumDistillRules}.
 */
public final class PocketSlotMathAndMagnetFilterPropertyTest {

    private static Item itemWithMaxStack(int maxStack) {
        final Item item = new Item() {};
        item.setMaxStackSize(maxStack);
        return item;
    }

    @Property(tries = 200)
    void magnetFilterThreeStateSemanticsAndScanGateEquivalence(
        @ForAll @Size(min = 0, max = 12) List<@IntRange(min = 0, max = 30) Integer> itemIds,
        @ForAll @IntRange(min = 0, max = 30) int probeId, @ForAll @IntRange(min = 0, max = 4) int probeMeta,
        @ForAll PocketMagnetFilter.Mode mode) {
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        final Set<Long> expectedSet = new HashSet<>();
        for (int id : itemIds) {
            final int meta = id % 5;
            final boolean added = filter.addEntry(id, meta);
            final long packed = ((long) id << 32) | (meta & 0xFFFFFFFFL);
            assertEquals(expectedSet.add(packed), added);
        }
        filter.setMode(mode);
        assertEquals(expectedSet.size(), filter.size());

        final long probePacked = ((long) probeId << 32) | (probeMeta & 0xFFFFFFFFL);
        final boolean inSet = expectedSet.contains(probePacked);
        final boolean expectedAllow;
        switch (mode) {
            case WHITELIST:
                expectedAllow = inSet;
                break;
            case BLACKLIST:
                expectedAllow = !inSet;
                break;
            default:
                expectedAllow = true;
                break;
        }
        assertEquals(expectedAllow, filter.allows(probeId, probeMeta));

        final int beforeGates = filter.scanGatesBuilt();
        final PocketMagnetFilter.ScanGate gate = filter.newScanGate();
        assertEquals(beforeGates + 1, filter.scanGatesBuilt());
        assertEquals(expectedAllow, gate.allows(probeId, probeMeta));
        if (mode == PocketMagnetFilter.Mode.NONE) {
            assertEquals(0, gate.size(), "NONE mode ScanGate must avoid copying entries");
        } else {
            assertEquals(expectedSet.size(), gate.size());
        }
    }

    @Property(tries = 200)
    void magnetFilterKeyRoundTripNbtStrippingAndNbtPersistence(@ForAll @IntRange(min = 0, max = 50_000) int itemId,
        @ForAll @IntRange(min = 0, max = 32_767) int meta, @ForAll PocketMagnetFilter.Mode mode,
        @ForAll PocketMagnetFilter.Target target) {
        final String key = PocketMagnetFilter.itemKey(itemId, meta);
        final long[] parsed = PocketMagnetFilter.parseEntry(key);
        assertNotNull(parsed);
        assertEquals(itemId, parsed[0]);
        assertEquals(meta, parsed[1]);

        // Trailing NBT payload is stripped per P-11 without rejecting identity.
        final long[] stripped = PocketMagnetFilter.parseEntry(key + "H4sIAAAAAAAA/2Ng");
        assertNotNull(stripped);
        assertEquals(itemId, stripped[0]);
        assertEquals(meta, stripped[1]);

        // Negative item IDs must be rejected.
        assertNull(PocketMagnetFilter.parseEntry("i:-1:0:"));

        final PocketMagnetFilter filter = new PocketMagnetFilter();
        filter.setMode(mode);
        filter.setTarget(target);
        filter.addEntry(itemId, meta);
        filter.addEntry(itemId + 1, meta);

        final NBTTagCompound root = new NBTTagCompound();
        filter.writeTo(root);
        final PocketMagnetFilter reloaded = PocketMagnetFilter.readFrom(root);
        assertEquals(mode, reloaded.mode());
        assertEquals(target, reloaded.target());
        assertEquals(filter.entryKeys(), reloaded.entryKeys());
        assertEquals(0, reloaded.readDropped());

        // Cycle periods: Mode has period 3, Target has period 2.
        final PocketMagnetFilter.Mode startMode = reloaded.mode();
        assertTrue(reloaded.cycleMode());
        assertTrue(reloaded.cycleMode());
        assertTrue(reloaded.cycleMode());
        assertEquals(startMode, reloaded.mode());

        final PocketMagnetFilter.Target startTarget = reloaded.target();
        assertTrue(reloaded.cycleTarget());
        assertTrue(reloaded.cycleTarget());
        assertEquals(startTarget, reloaded.target());

        // Returning to default shape removes the NBT tag completely.
        reloaded.setMode(PocketMagnetFilter.Mode.NONE);
        reloaded.setTarget(PocketMagnetFilter.Target.POCKET);
        reloaded.clearEntries();
        assertTrue(reloaded.isDefaultShape());
        reloaded.writeTo(root);
        assertFalse(root.hasKey(PocketConstants.MAGNET_FILTER));
    }

    @Property(tries = 200)
    void rotationCursorFairWraparoundAndDualCursorIndependence(@ForAll @IntRange(min = 1, max = 8) int channelCount,
        @ForAll @IntRange(min = 1, max = 20) int steps, @ForAll @IntRange(min = 1, max = 20) int injectSteps) {
        final List<String> candidates = new ArrayList<>();
        for (int i = 0; i < channelCount; i++) {
            candidates.add("type_" + i);
        }
        final PocketRotationCursor cursor = new PocketRotationCursor();
        final String cellA = "disk-A";
        final String cellB = "disk-B";

        // Advance inject cursor first and verify refill cursor is completely unaffected.
        for (int s = 0; s < injectSteps; s++) {
            final int expectedIdx = s % channelCount;
            assertEquals(expectedIdx, cursor.nextInjectStart(cellA, candidates));
            assertEquals(candidates.get(expectedIdx), cursor.lastInjectStartOf(cellA));
        }
        assertNull(cursor.lastServedOf(cellA));

        // Refill cursor starts at 0 and wraps fairly with period channelCount.
        for (int s = 0; s < steps; s++) {
            final String expected = candidates.get(s % channelCount);
            assertEquals(expected, cursor.next(cellA, candidates));
            assertEquals(expected, cursor.lastServedOf(cellA));
        }

        // Cell B is independent of Cell A.
        assertEquals(candidates.get(0), cursor.next(cellB, candidates));
        assertEquals(0, cursor.nextInjectStart(cellB, candidates));

        // Forgetting cellA clears only cellA.
        cursor.forget(cellA);
        assertNull(cursor.lastServedOf(cellA));
        assertNull(cursor.lastInjectStartOf(cellA));
        assertEquals(candidates.get(0), cursor.lastServedOf(cellB));
        assertEquals(candidates.get(0), cursor.lastInjectStartOf(cellB));
    }

    @Property(tries = 200)
    void upgradeSwitchesBitmaskOrthogonalityAndZeroMaskPruning(@ForAll @IntRange(min = 0, max = 31) int installedMask,
        @ForAll @IntRange(min = 0, max = 31) int offMask) {
        final NBTTagCompound emptyRoot = new NBTTagCompound();
        for (PocketUpgradeType type : PocketUpgradeType.values()) {
            assertFalse(PocketUpgradeSwitches.isOff(emptyRoot, type));
            assertFalse(PocketUpgradeSwitches.isActive(emptyRoot, type));
        }
        assertFalse(PocketUpgradeSwitches.anyActive(emptyRoot));
        // Read paths must never create keys.
        assertFalse(emptyRoot.hasKey(PocketConstants.UPGRADES_KEY));
        assertFalse(emptyRoot.hasKey(PocketConstants.UPGRADES_OFF_KEY));

        final NBTTagCompound root = new NBTTagCompound();
        final PocketUpgradeType[] all = PocketUpgradeType.values();
        for (PocketUpgradeType type : all) {
            if ((installedMask & (1 << type.ordinal())) != 0) {
                PocketUpgrades.install(root, type);
            }
        }
        for (PocketUpgradeType type : all) {
            final boolean wantOff = (offMask & (1 << type.ordinal())) != 0;
            PocketUpgradeSwitches.setOff(root, type, wantOff);
            // Repeating the same state must return false (no-op).
            assertFalse(PocketUpgradeSwitches.setOff(root, type, wantOff));
        }

        boolean anyExpected = false;
        for (PocketUpgradeType type : all) {
            final boolean installed = (installedMask & (1 << type.ordinal())) != 0;
            final boolean isOff = (offMask & (1 << type.ordinal())) != 0;
            assertEquals(installed, PocketUpgrades.hasUpgrade(root, type));
            assertEquals(isOff, PocketUpgradeSwitches.isOff(root, type));
            assertEquals(installed && !isOff, PocketUpgradeSwitches.isActive(root, type));
            anyExpected |= installed && !isOff;
        }
        assertEquals(anyExpected, PocketUpgradeSwitches.anyActive(root));

        // Clearing all off-bits must remove the UPGRADES_OFF_KEY tag completely.
        for (PocketUpgradeType type : all) {
            PocketUpgradeSwitches.setOff(root, type, false);
        }
        assertFalse(root.hasKey(PocketConstants.UPGRADES_OFF_KEY));
    }

    @Property(tries = 200)
    void pocketInventoryFluidInteractionSlotBijectionAndPairing(
        @ForAll @IntRange(min = 0, max = PocketInventory.FLUID_INTERACTION_SLOTS - 1) int slot) {
        final int tank = PocketInventory.tankOfInteractionSlot(slot);
        assertTrue(PocketInventory.isValidTank(tank));
        assertTrue(tank >= 0 && tank < PocketInventory.FLUID_TANK_COUNT);

        final int group = PocketInventory.groupOfInteractionSlot(slot);
        assertTrue(group >= 0 && group < PocketConstants.FLUID_GROUP_COUNT);

        final int partner = PocketInventory.partnerInteractionSlotOf(slot);
        assertNotEquals(slot, partner);
        assertTrue(partner >= 0 && partner < PocketInventory.FLUID_INTERACTION_SLOTS);
        assertEquals(slot, PocketInventory.partnerInteractionSlotOf(partner), "Partner must be an involution");
        assertEquals(tank, PocketInventory.tankOfInteractionSlot(partner));
        assertEquals(group, PocketInventory.groupOfInteractionSlot(partner));
        assertNotEquals(PocketInventory.isLowerInteractionRow(slot), PocketInventory.isLowerInteractionRow(partner));

        final int inputSlot = PocketInventory.inputInteractionSlotOf(slot);
        final int outputSlot = PocketInventory.outputInteractionSlotOf(slot);
        assertFalse(PocketInventory.isLowerInteractionRow(inputSlot));
        assertTrue(PocketInventory.isLowerInteractionRow(outputSlot));
        assertEquals(new HashSet<>(Arrays.asList(slot, partner)), new HashSet<>(Arrays.asList(inputSlot, outputSlot)));
    }

    @Property(tries = 200)
    void pocketInventoryEffectiveStorageLimitAndBarRoomArithmetic(@ForAll @IntRange(min = -2, max = 40) int upgrades,
        @ForAll @IntRange(min = 1, max = 64) int maxStackSize, @ForAll @IntRange(min = -10, max = 100_000) int cap,
        @ForAll @IntRange(min = -10, max = 100_000) int current, @ForAll boolean compatible) {
        assertEquals(0, PocketInventory.effectiveStorageLimit(upgrades, null));

        final ItemStack stack = new ItemStack(itemWithMaxStack(maxStackSize), 1, 0);
        final int limit = PocketInventory.effectiveStorageLimit(upgrades, stack);
        if (upgrades <= 0) {
            assertEquals(Math.min(PocketConstants.STORAGE_SLOT_LIMIT_BASE, maxStackSize), limit);
        } else if (maxStackSize == 1) {
            assertEquals(1, limit);
        } else {
            final int clampedUpgrades = Math.min(upgrades, PocketConstants.STACK_UPGRADE_MAX_COUNT);
            assertEquals(PocketConstants.STORAGE_LIMIT_PER_STACK_UPGRADE * clampedUpgrades, limit);
        }

        final int room = PocketInventory.barRoom(cap, current, compatible);
        if (!compatible || cap <= 0) {
            assertEquals(0, room);
        } else {
            assertEquals(Math.max(0, cap - Math.max(0, current)), room);
        }
    }

    @Property(tries = 200)
    void taumAspectAmountsFilteringTotalAndLookupInvariants(
        @ForAll @Size(min = 0, max = 10) List<@IntRange(min = -5, max = 64) Integer> rawAmounts) {
        final int n = rawAmounts.size();
        final String[] tags = new String[n];
        final int[] amounts = new int[n];
        final List<String> expectedTags = new ArrayList<>();
        final List<Integer> expectedAmounts = new ArrayList<>();
        final Map<String, Integer> firstByTag = new LinkedHashMap<>();
        int expectedTotal = 0;

        for (int i = 0; i < n; i++) {
            final int amt = rawAmounts.get(i);
            amounts[i] = amt;
            if (i % 5 == 0) {
                tags[i] = null;
            } else if (i % 5 == 1) {
                tags[i] = "";
            } else {
                tags[i] = "aspect_" + (i % 4);
            }
            if (tags[i] != null && !tags[i].isEmpty() && amt > 0) {
                expectedTags.add(tags[i]);
                expectedAmounts.add(amt);
                expectedTotal += amt;
                firstByTag.putIfAbsent(tags[i], amt);
            }
        }

        final TaumAspectAmounts snapshot = TaumAspectAmounts.of(tags, amounts);
        assertEquals(expectedTags.size(), snapshot.size());
        assertEquals(expectedTags.isEmpty(), snapshot.isEmpty());
        assertEquals(expectedTotal, snapshot.total());
        for (int i = 0; i < expectedTags.size(); i++) {
            assertEquals(expectedTags.get(i), snapshot.tagAt(i));
            assertEquals(
                expectedAmounts.get(i)
                    .intValue(),
                snapshot.amountAt(i));
        }
        for (Map.Entry<String, Integer> entry : firstByTag.entrySet()) {
            assertEquals(
                entry.getValue()
                    .intValue(),
                snapshot.getAmount(entry.getKey()));
        }
        assertEquals(0, snapshot.getAmount("missing_tag"));
        assertEquals(0, snapshot.getAmount(null));

        assertThrows(IllegalArgumentException.class, () -> TaumAspectAmounts.of(new String[1], new int[2]));
    }

    @Property(tries = 200)
    void taumDistillRulesAllOrNothingCreditAndContainerMath(@ForAll @IntRange(min = 0, max = 64) int stored0,
        @ForAll @IntRange(min = 0, max = 64) int stored1, @ForAll @IntRange(min = 1, max = 40) int want0,
        @ForAll @IntRange(min = 1, max = 40) int want1, @ForAll boolean includeUnknownTag,
        @ForAll @IntRange(min = -5, max = 500) int points, @ForAll @IntRange(min = -2, max = 32) int capacity) {
        final String[] order = { "aer", "ignis", "terra" };
        final int[] stored = { stored0, stored1, 0 };
        final int[] storedCopy = stored.clone();

        final TaumAspectAmounts distilled = includeUnknownTag
            ? TaumAspectAmounts.of(new String[] { "aer", "unknown" }, new int[] { want0, want1 })
            : TaumAspectAmounts.of(new String[] { "aer", "ignis" }, new int[] { want0, want1 });

        final TaumDistillRules.Credit credit = TaumDistillRules
            .credit(stored, order, distilled, TaumDistillRules.MAX_CELL);
        // Input stored array must never be mutated.
        assertArrayEquals(storedCopy, stored);

        final boolean shouldFit = !includeUnknownTag && stored0 + want0 <= TaumDistillRules.MAX_CELL
            && stored1 + want1 <= TaumDistillRules.MAX_CELL;
        assertEquals(shouldFit, credit.consume);
        assertEquals(shouldFit, credit.fullyAccepted);
        if (shouldFit) {
            assertEquals(want0 + want1, credit.acceptedTotal);
            assertEquals(0, credit.discarded);
            assertEquals(want0, credit.delta[0]);
            assertEquals(want1, credit.delta[1]);
            assertEquals(0, credit.delta[2]);
        } else {
            assertEquals(0, credit.acceptedTotal);
            assertEquals(want0 + want1, credit.discarded);
            assertEquals(0, credit.delta.length);
        }

        // Phial floor & container ceiling arithmetic invariants.
        final int floored = TaumDistillRules.floorToPhialUnits(points);
        final int phials = TaumDistillRules.phialCountFor(points);
        assertEquals(phials * TaumDistillRules.PHIAL_CAPACITY, floored);
        if (points <= 0) {
            assertEquals(0, floored);
            assertEquals(0, phials);
        } else {
            assertTrue(points - floored >= 0 && points - floored < TaumDistillRules.PHIAL_CAPACITY);
        }

        final int containers = TaumDistillRules.containerCountFor(points, capacity);
        if (points <= 0 || capacity <= 0) {
            assertEquals(0, containers);
        } else {
            assertTrue((long) containers * capacity >= points);
            assertTrue((long) (containers - 1) * capacity < points);
        }
    }
}

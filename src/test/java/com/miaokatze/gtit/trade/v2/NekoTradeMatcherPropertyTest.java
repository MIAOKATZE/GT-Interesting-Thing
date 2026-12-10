// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/**
 * D5 property-based suite locking AE preset NBT matching reflexivity, relaxed vs. strict NBT
 * policy, shared-supply flow conservation, and exact missing-resource accounting (commit 4e9cb75)
 * in pure JVM without booting a Minecraft world.
 */
public final class NekoTradeMatcherPropertyTest {

    private static final Item ITEM_A = namedItem("TestEnergyCellA");
    private static final Item ITEM_B = namedItem("TestEnergyCellB");

    private static Item namedItem(String displayName) {
        return new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return displayName;
            }
        };
    }

    private static ItemStack stackOf(Item item, int count, int meta, NBTTagCompound nbt) {
        final ItemStack stack = new ItemStack(item, count, meta);
        if (nbt != null) {
            stack.setTagCompound((NBTTagCompound) nbt.copy());
        }
        return stack;
    }

    private static NBTTagCompound chargeTag(int power) {
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setDouble("internalCurrentPower", power);
        return tag;
    }

    private static final class LocalInput implements NekoTradeExecutor.InputSlotAccessor {

        private ItemStack[] slots;

        LocalInput(ItemStack... slots) {
            this.slots = slots;
        }

        @Override
        public ItemStack[] getCopyOfInputs() {
            final ItemStack[] copy = new ItemStack[slots.length];
            for (int i = 0; i < slots.length; i++) {
                copy[i] = slots[i] == null ? null : slots[i].copy();
            }
            return copy;
        }

        @Override
        public void setInputs(ItemStack[] inputs) {
            this.slots = inputs;
        }

        @Override
        public List<ItemStack> getMEItems() {
            return Collections.emptyList();
        }
    }

    /**
     * D5 (4e9cb75): NekoBigItemStack matching is reflexive for any item/meta/NBT, ignores NBT
     * differences when recordNBT=false (AE preset policy), and enforces exact NBT equality when
     * recordNBT=true.
     */
    @Property(tries = 200)
    void nbtMatchingReflexivityAndStrictVsRelaxedPolicy(
        @ForAll @IntRange(min = 0, max = 15) int meta,
        @ForAll @IntRange(min = 0, max = 200_000) int powerA,
        @ForAll @IntRange(min = 0, max = 200_000) int powerB,
        @ForAll boolean requirementHasNbt) {
        final NBTTagCompound reqNbt = requirementHasNbt ? chargeTag(powerA) : null;
        final ItemStack reqStack = stackOf(ITEM_A, 1, meta, reqNbt);
        final NekoBigItemStack requirement = new NekoBigItemStack(reqStack);

        // Reflexivity under both strict and relaxed matching.
        assertTrue(requirement.matches(reqStack.copy(), true));
        assertTrue(requirement.matches(reqStack.copy(), false));

        // Same item + meta with arbitrary charge NBT.
        final ItemStack candidate = stackOf(ITEM_A, 1, meta, chargeTag(powerB));
        assertTrue(requirement.matches(candidate, false), "Relaxed policy must ignore charge NBT");
        final boolean sameNbt = requirementHasNbt && powerA == powerB;
        assertEquals(sameNbt, requirement.matches(candidate, true), "Strict policy must require exact NBT equality");

        // Different item must never match under either mode.
        final ItemStack otherItem = stackOf(ITEM_B, 1, meta, reqNbt);
        assertFalse(requirement.matches(otherItem, false));
        assertFalse(requirement.matches(otherItem, true));
    }

    /**
     * D5: When local supplies meet or exceed multi-slot requirements across split stacks,
     * NekoTradeMatcher produces a valid plan that conserves exact required counts without
     * exceeding any individual supply slot.
     */
    @Property(tries = 200)
    void sufficientSplitSupplyConservesExactRequiredAmounts(
        @ForAll @IntRange(min = 1, max = 128) int reqA,
        @ForAll @IntRange(min = 1, max = 128) int reqB,
        @ForAll @IntRange(min = 0, max = 64) int extraA,
        @ForAll @IntRange(min = 0, max = 64) int extraB) {
        final NekoTrade trade = new NekoTrade();
        trade.setRecordNBT(false);
        trade.getFromItems().add(new NekoBigItemStack(stackOf(ITEM_A, reqA, 0, null)));
        trade.getFromItems().add(new NekoBigItemStack(stackOf(ITEM_B, reqB, 0, null)));

        final int totalA = reqA + extraA;
        final int totalB = reqB + extraB;
        final int splitA = totalA / 2;
        final int splitB = totalB / 2;

        final List<ItemStack> supplies = new ArrayList<>();
        if (splitA > 0) supplies.add(stackOf(ITEM_A, splitA, 0, null));
        if (totalA - splitA > 0) supplies.add(stackOf(ITEM_A, totalA - splitA, 0, null));
        if (splitB > 0) supplies.add(stackOf(ITEM_B, splitB, 0, null));
        if (totalB - splitB > 0) supplies.add(stackOf(ITEM_B, totalB - splitB, 0, null));

        final NekoTradeMatcher.Check check = NekoTradeMatcher.check(
            trade,
            null,
            new LocalInput(supplies.toArray(new ItemStack[0])));
        assertNotNull(check.plan);
        assertNull(check.failure);

        int consumedA = 0;
        int consumedB = 0;
        for (int i = 0; i < check.plan.supplies.size(); i++) {
            final NekoTradeMatcher.Supply supply = check.plan.supplies.get(i);
            final int used = check.plan.consumed[i];
            assertTrue(used >= 0 && used <= supply.stack.stackSize);
            if (supply.stack.getItem() == ITEM_A) consumedA += used;
            else if (supply.stack.getItem() == ITEM_B) consumedB += used;
        }
        assertEquals(reqA, consumedA);
        assertEquals(reqB, consumedB);
    }

    /**
     * D5 (4e9cb75): When supply is short by a positive deficit, NekoTradeMatcher returns no plan
     * and reports the exact missing count and item display name.
     */
    @Property(tries = 200)
    void deficitAccountingReportsExactMissingQuantity(
        @ForAll @IntRange(min = 2, max = 200) int reqA,
        @ForAll @IntRange(min = 1, max = 199) int rawDeficit,
        @ForAll @IntRange(min = 1, max = 100) int reqB) {
        final int deficit = Math.min(rawDeficit, reqA);
        final int haveA = reqA - deficit;

        final NekoTrade trade = new NekoTrade();
        trade.setRecordNBT(false);
        trade.getFromItems().add(new NekoBigItemStack(stackOf(ITEM_A, reqA, 0, null)));
        trade.getFromItems().add(new NekoBigItemStack(stackOf(ITEM_B, reqB, 0, null)));

        final List<ItemStack> slots = new ArrayList<>();
        if (haveA > 0) slots.add(stackOf(ITEM_A, haveA, 0, null));
        slots.add(stackOf(ITEM_B, reqB, 0, null));

        final NekoTradeMatcher.Check check = NekoTradeMatcher.check(
            trade,
            null,
            new LocalInput(slots.toArray(new ItemStack[0])));
        assertNull(check.plan);
        assertNotNull(check.failure);
        assertTrue(
            check.failure.contains("TestEnergyCellA × " + deficit),
            "Expected exact deficit 'TestEnergyCellA × " + deficit + "' in: " + check.failure);
        assertFalse(
            check.failure.contains("TestEnergyCellB"),
            "Satisfied item B must not be reported as missing: " + check.failure);
    }

    /**
     * D5 (4e9cb75): Same-item supply with different NBT succeeds under relaxed AE preset mode
     * (recordNBT=false), while strict mode (recordNBT=true) rejects with exact missing count and
     * an explicit NBT mismatch explanation.
     */
    @Property(tries = 200)
    void strictNbtMismatchDiagnosesReasonWhileRelaxedSucceeds(
        @ForAll @IntRange(min = 1, max = 64) int count,
        @ForAll @IntRange(min = 1, max = 200_000) int storedPower) {
        final ItemStack requiredPlain = stackOf(ITEM_A, count, 0, null);
        final ItemStack chargedSupply = stackOf(ITEM_A, count, 0, chargeTag(storedPower));

        final NekoTrade relaxedTrade = new NekoTrade();
        relaxedTrade.setRecordNBT(false);
        relaxedTrade.getFromItems().add(new NekoBigItemStack(requiredPlain));
        final NekoTradeMatcher.Check relaxedCheck = NekoTradeMatcher.check(
            relaxedTrade,
            null,
            new LocalInput(chargedSupply.copy()));
        assertNotNull(relaxedCheck.plan);
        assertNull(relaxedCheck.failure);

        final NekoTrade strictTrade = new NekoTrade();
        strictTrade.setRecordNBT(true);
        strictTrade.getFromItems().add(new NekoBigItemStack(requiredPlain));
        final NekoTradeMatcher.Check strictCheck = NekoTradeMatcher.check(
            strictTrade,
            null,
            new LocalInput(chargedSupply.copy()));
        assertNull(strictCheck.plan);
        assertNotNull(strictCheck.failure);
        assertTrue(strictCheck.failure.contains("TestEnergyCellA × " + count));
        assertTrue(strictCheck.failure.contains("NBT 不符"));
    }

    /**
     * D5: For an OR-branching trade slot (A or B), matching succeeds whenever either alternative
     * is satisfied, and when both are short the diagnostic chooses the minimum-deficit alternative.
     */
    @Property(tries = 200)
    void branchingOptionSelectsSatisfiableBranchOrMinimalDeficit(
        @ForAll @IntRange(min = 2, max = 64) int reqA,
        @ForAll @IntRange(min = 2, max = 64) int reqB,
        @ForAll @IntRange(min = 0, max = 64) int haveA,
        @ForAll @IntRange(min = 0, max = 64) int haveB) {
        final NekoBigItemStack optionA = new NekoBigItemStack(stackOf(ITEM_A, reqA, 0, null));
        final NekoBigItemStack optionB = new NekoBigItemStack(stackOf(ITEM_B, reqB, 0, null));
        optionA.getAlternatives().add(optionB);

        final NekoTrade trade = new NekoTrade();
        trade.setRecordNBT(false);
        trade.getFromItems().add(optionA);

        final List<ItemStack> slots = new ArrayList<>();
        if (haveA > 0) slots.add(stackOf(ITEM_A, haveA, 0, null));
        if (haveB > 0) slots.add(stackOf(ITEM_B, haveB, 0, null));

        final NekoTradeMatcher.Check check = NekoTradeMatcher.check(
            trade,
            null,
            new LocalInput(slots.toArray(new ItemStack[0])));

        if (haveA >= reqA || haveB >= reqB) {
            assertNotNull(check.plan);
            assertNull(check.failure);
            int totalUsed = 0;
            for (int c : check.plan.consumed) totalUsed += c;
            assertTrue(totalUsed == reqA || totalUsed == reqB);
        } else {
            assertNull(check.plan);
            assertNotNull(check.failure);
            final int defA = reqA - haveA;
            final int defB = reqB - haveB;
            final int minDef = Math.min(defA, defB);
            assertTrue(
                check.failure.contains("× " + minDef),
                "Expected minimal deficit × " + minDef + " in: " + check.failure);
        }
    }
}

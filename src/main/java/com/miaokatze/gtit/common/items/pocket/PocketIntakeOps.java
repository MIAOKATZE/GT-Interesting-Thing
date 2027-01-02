// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;

public class PocketIntakeOps {

    protected PocketIntakeOps() {}

    public enum IncomingAction {

        DISTILL,

        INJECT,

        REJECT
    }

    public static IncomingAction classifyIncoming(ItemStack stack) {
        return classifyIncoming(stack, EssenceGate.TAUM);
    }

    public static IncomingAction classifyIncoming(ItemStack stack, EssenceGate gate) {
        if (stack == null || gate == null) {
            return IncomingAction.REJECT;
        }
        if (!gate.isContainer(stack)) {
            return IncomingAction.DISTILL;
        }
        final TaumAspectAmounts content = gate.readContainer(stack);
        return content == null || content.isEmpty() ? IncomingAction.REJECT : IncomingAction.INJECT;
    }

    public enum Intake {

        NOTHING,

        STORE_FULL,

        DRAINED,

        CONSUMED
    }

    public static final class IntakeResult {

        public final Intake kind;
        public final int points;

        public final ItemStack returnedCarrier;

        public final ItemStack remainder;

        IntakeResult(Intake kind, int points) {
            this(kind, points, null, null);
        }

        IntakeResult(Intake kind, int points, ItemStack returnedCarrier, ItemStack remainder) {
            this.kind = kind;
            this.points = points;
            this.returnedCarrier = returnedCarrier;
            this.remainder = remainder;
        }

        public boolean drained() {
            return kind == Intake.DRAINED;
        }

        public boolean consumed() {
            return kind == Intake.CONSUMED;
        }
    }

    private static final IntakeResult NOTHING = new IntakeResult(Intake.NOTHING, 0);
    private static final IntakeResult FULL = new IntakeResult(Intake.STORE_FULL, 0);

    /** A slot can keep a remainder. The cursor, in contrast, must be replaced in a single operation. */
    public static IntakeResult injectContainer(ItemStack stack, PocketEssenceStore store, EssenceGate gate) {
        if (!valid(stack, store, gate) || !gate.isContainer(stack)) return NOTHING;
        return inject(stack, store, gate, gate.capacityOf(stack), gate.readContainer(stack), true, -1);
    }

    public static boolean refundsEmptyCarrier(int capacityOfCarrier) {
        return capacityOfCarrier == TaumDistillRules.PHIAL_CAPACITY;
    }

    public static IntakeResult injectCarrierStack(ItemStack carriers, PocketEssenceStore store, EssenceGate gate) {
        if (!valid(carriers, store, gate)) return NOTHING;
        return inject(carriers, store, gate, gate.capacityOf(carriers), gate.readContainer(carriers), false, -1);
    }

    public static IntakeResult injectCrystals(ItemStack crystal, PocketEssenceStore store, EssenceGate gate) {
        if (!valid(crystal, store, gate) || gate.capacityOf(crystal) != TaumDistillRules.CRYSTAL_CAPACITY)
            return NOTHING;
        return inject(crystal, store, gate, TaumDistillRules.CRYSTAL_CAPACITY, gate.readContainer(crystal), false, -1);
    }

    private static boolean valid(ItemStack stack, PocketEssenceStore store, EssenceGate gate) {
        return stack != null && stack.stackSize > 0 && store != null && gate != null;
    }

    static IntakeResult inject(ItemStack stack, PocketEssenceStore store, EssenceGate gate, int capacity,
        TaumAspectAmounts content, boolean slot, int preferredCell) {
        Map<String, Integer> single = toMap(content);
        if (single.isEmpty()) return NOTHING;
        boolean crystal = capacity == TaumDistillRules.CRYSTAL_CAPACITY;
        if (!slot && !crystal && !refundsEmptyCarrier(capacity)) return NOTHING;

        int fit = stack.stackSize;
        for (Map.Entry<String, Integer> entry : single.entrySet()) {
            fit = Math.min(fit, store.roomFor(entry.getKey()) / entry.getValue());
        }
        if (fit <= 0 || (fit < stack.stackSize && (!slot || crystal))) return FULL;
        Map<String, Integer> credit = scaledByStackSize(single, fit);
        if (!store.canAcceptAll(credit)) return FULL;
        if (crystal) return new IntakeResult(Intake.CONSUMED, store.putAll(credit, preferredCell));

        boolean wholeSlot = slot && fit == stack.stackSize;
        ItemStack copy = stack.copy();
        ItemStack shells = wholeSlot ? stack : copy;
        shells.stackSize = fit;
        // The original slot is returned by the caller after a full drain. Preserve its identity on success.
        int points = 0;
        try {
            if (!toMap(gate.drainContainer(shells)).equals(single) || shells.stackSize != fit
                || shells.stackSize > shells.getMaxStackSize()
                || !toMap(gate.readContainer(shells)).isEmpty()) {
                return NOTHING;
            }
            points = store.putAll(credit, preferredCell);
            if (points <= 0) return FULL;
        } finally {
            if (points == 0 && wholeSlot) {
                stack.stackSize = copy.stackSize;
                stack.setItemDamage(copy.getItemDamage());
                stack.setTagCompound(copy.getTagCompound());
            }
        }
        if (wholeSlot) return new IntakeResult(Intake.DRAINED, points);
        if (slot) stack.stackSize -= fit;
        return new IntakeResult(Intake.DRAINED, points, shells, slot ? stack : null);
    }

    public static Map<String, Integer> scaledByStackSize(Map<String, Integer> single, int stackSize) {
        int copies = Math.max(1, stackSize);
        Map<String, Integer> scaled = new LinkedHashMap<>();
        single.forEach((tag, points) -> scaled.put(tag, Math.multiplyExact(points, copies)));
        return scaled;
    }

    public static Map<String, Integer> toMap(TaumAspectAmounts amounts) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (amounts == null) return map;
        for (int i = 0; i < amounts.size(); i++) {
            String tag = amounts.tagAt(i);
            int points = amounts.amountAt(i);
            if (tag == null || tag.isEmpty() || points <= 0) continue;
            map.merge(tag, points, (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
        }
        return map;
    }
}

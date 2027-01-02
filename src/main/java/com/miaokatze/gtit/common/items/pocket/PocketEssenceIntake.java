// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.function.ToIntFunction;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;

public final class PocketEssenceIntake {

    public enum Outcome {

        NOT_CRYSTAL,

        NO_OWNER,

        NO_ROOM,

        MEMORY_LOCKED,

        ACCEPTED
    }

    public static final class Result {

        public final Outcome outcome;

        public final String tag;

        public final int points;

        public final ItemStack refund;

        private Result(Outcome outcome, String tag, int points) {
            this(outcome, tag, points, null);
        }

        private Result(Outcome outcome, String tag, int points, ItemStack refund) {
            this.outcome = outcome;
            this.tag = tag;
            this.points = points;
            this.refund = refund;
        }

        public boolean accepted() {
            return outcome == Outcome.ACCEPTED;
        }

        public boolean refundsCarrier() {
            return refund != null && refund.stackSize > 0;
        }

        public String langKey() {
            switch (outcome) {
                case NO_OWNER:
                    return "gtit.pocket.essence.intake.no_owner";
                case NO_ROOM:
                    return "gtit.pocket.essence.intake.no_room";
                case ACCEPTED:
                    return refundsCarrier() ? "gtit.pocket.essence.intake.ok.phial"
                        : "gtit.pocket.essence.intake.ok.crystal";
                case MEMORY_LOCKED:

                    return "gtit.pocket.essence.intake.memory_locked";
                case NOT_CRYSTAL:
                default:
                    return "gtit.pocket.essence.intake.not_crystal";
            }
        }
    }

    private PocketEssenceIntake() {}

    public static boolean isAcceptedCarrierCapacity(int capacityOfStack) {
        return capacityOfStack == TaumDistillRules.PHIAL_CAPACITY
            || capacityOfStack == TaumDistillRules.CRYSTAL_CAPACITY;
    }

    public static String declarationTagOf(ItemStack stack, String cellTag, EssenceGate gate) {
        if (stack == null || gate == null) {
            return null;
        }
        if (cellTag != null && !cellTag.isEmpty()) {
            return cellTag;
        }
        final String containerTag = firstTagOf(gate.readContainer(stack));
        if (containerTag != null) {
            return containerTag;
        }
        final String pseudoTag = gate.pseudoAspectTag(stack);
        return pseudoTag == null || pseudoTag.isEmpty() ? null : pseudoTag;
    }

    public static boolean carriesEssence(ItemStack carrier, EssenceGate gate) {
        return carrier != null && gate != null && firstTagOf(gate.readContainer(carrier)) != null;
    }

    public static boolean isEmptyPhialCarrier(ItemStack carrier, EssenceGate gate) {
        if (carrier == null || carrier.stackSize <= 0 || gate == null) {
            return false;
        }
        if (carrier.getItemDamage() != 0) {

            return false;
        }
        if (gate.capacityOf(carrier) != TaumDistillRules.PHIAL_CAPACITY) {
            return false;
        }
        return !carriesEssence(carrier, gate);
    }

    public static Result intake(ItemStack carried, PocketEssenceStore store, EssenceGate gate) {
        return intake(carried, store, gate, null);
    }

    public interface MemoryGate {

        boolean isMemoryLockedOtherThan(String tag);
    }

    public static Result intake(ItemStack carried, PocketEssenceStore store, EssenceGate gate, MemoryGate memory) {
        return intake(carried, store, gate, memory, -1);
    }

    public static Result intake(ItemStack carried, PocketEssenceStore store, EssenceGate gate, MemoryGate memory,
        int preferredCell) {
        if (carried == null || carried.stackSize <= 0 || store == null || gate == null) {
            return new Result(Outcome.NOT_CRYSTAL, null, 0);
        }
        int capacity = gate.capacityOf(carried);
        if (!isAcceptedCarrierCapacity(capacity)) return new Result(Outcome.NOT_CRYSTAL, null, 0);
        final TaumAspectAmounts content = gate.readContainer(carried);
        final String tag = firstTagOf(content);
        if (content == null || content.isEmpty() || tag == null) {

            return new Result(Outcome.NO_OWNER, null, 0);
        }

        if (memory != null && memory.isMemoryLockedOtherThan(tag)) {
            return new Result(Outcome.MEMORY_LOCKED, tag, 0);
        }

        final PocketIntakeOps.IntakeResult injected = PocketIntakeOps
            .inject(carried, store, gate, capacity, content, false, preferredCell);
        if (injected.kind == PocketIntakeOps.Intake.STORE_FULL) {
            return new Result(Outcome.NO_ROOM, tag, 0);
        }
        if (injected.points <= 0 || !(injected.consumed() || injected.drained())) {

            return new Result(Outcome.NO_OWNER, null, 0);
        }
        return new Result(Outcome.ACCEPTED, tag, injected.points, injected.returnedCarrier);
    }

    /**
     * A disabled upgrade can leave stock above the active cap. A speculative debit cannot safely be refunded.
     * The recipient must accept only whole filled phials and return the number actually delivered.
     */
    public static int deliverPhials(PocketEssenceStore store, String tag, ItemStack filled,
        ToIntFunction<ItemStack> deliver) {
        int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        int count = filled.stackSize;
        if (count <= 0 || count > store.get(tag) / unit || count > filled.getMaxStackSize()) return 0;
        int accepted = deliver.applyAsInt(filled);
        if (accepted <= 0) return 0;
        if (accepted > count) throw new IllegalStateException("Phial delivery exceeded offered count");
        return store.extract(tag, accepted * unit);
    }

    public static int phialsToFill(int carriedPhials, int stock, boolean shift) {
        if (carriedPhials <= 0 || stock <= 0) {

            return 0;
        }
        final int whole = TaumDistillRules.floorToPhialUnits(requestedPoints(stock, shift));
        if (whole < PocketConstants.ESSENCE_OUT_UNIT_POINTS) {
            return 0;
        }
        return Math.min(carriedPhials, whole / PocketConstants.ESSENCE_OUT_UNIT_POINTS);
    }

    public static int leftoverOnFloor(int stock, boolean shift) {
        if (stock <= 0) {
            return 0;
        }
        final int wanted = requestedPoints(stock, shift);
        return wanted - TaumDistillRules.floorToPhialUnits(wanted);
    }

    private static int requestedPoints(int stock, boolean shift) {
        final int perActionCeiling = shift ? PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION
            : PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        return Math.min(stock, perActionCeiling);
    }

    public static String firstTagOf(TaumAspectAmounts content) {
        if (content == null) {
            return null;
        }
        for (int index = 0; index < content.size(); index++) {
            final String tag = content.tagAt(index);
            if (tag != null && !tag.isEmpty() && content.amountAt(index) > 0) {
                return tag;
            }
        }
        return null;
    }

    public static boolean isDeclaredEssenceTag(PocketFilterConfig filters, String tag) {
        return filters != null && tag != null && !tag.isEmpty() && filters.containsEssence(tag);
    }
}

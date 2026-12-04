// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.util.function.Consumer;

import appeng.api.config.Actionable;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;

/** Applies native-sized AE requests to the backing inventory and returns unaccepted input. */
final class InfinityCellTransfer {

    private InfinityCellTransfer() {}

    static boolean hasStock(IAEStack<?> stack) {
        return stack != null && stack.getStackSize() > 0;
    }

    static <T extends IAEStack<T>> T inject(IItemList<T> contents, T input, Actionable mode, long capacity,
        DataStorage storage, boolean exactCounts, Consumer<T> save) {
        if (input == null || input.getStackSize() <= 0) {
            return input;
        }
        final T stored = contents.findPrecise(input);
        final long current = stored == null ? 0L : Math.max(0L, stored.getStackSize());
        long accepted = Math.min(input.getStackSize(), Math.max(0L, capacity));
        InfinityExactAmount exact = null;
        if (accepted > Long.MAX_VALUE - current) {
            if (exactCounts) {
                final InfinityExactAmount previous = storage.overflowAmount(stored);
                exact = previous == null ? InfinityExactAmount.of(current) : previous;
                accepted = Math.min(accepted, exact.remainingPersistableCapacity());
            } else {
                accepted = Long.MAX_VALUE - current;
            }
        }
        if (accepted <= 0) {
            return input;
        }
        // Do not derive a remainder from ItemStack: its int count cannot represent the AE request.
        final T remainder = accepted == input.getStackSize() ? null : input.copy();
        if (remainder != null) {
            remainder.setStackSize(input.getStackSize() - accepted);
        }
        if (mode == Actionable.MODULATE) {
            if (stored == null) {
                final T added = input.copy();
                added.setStackSize(accepted);
                contents.add(added);
                save.accept(contents.findPrecise(added));
            } else {
                if (exact == null) {
                    stored.setStackSize(current + accepted);
                } else {
                    storage.setExactAmount(stored, exact.add(accepted));
                }
                save.accept(stored);
            }
        }
        return remainder;
    }

    static <T extends IAEStack<T>> T extract(IItemList<T> contents, T request, Actionable mode, DataStorage storage,
        Consumer<T> save) {
        if (request == null || request.getStackSize() <= 0) {
            return null;
        }
        final T stored = contents.findPrecise(request);
        if (!hasStock(stored)) {
            return null;
        }
        final long removed = Math.min(request.getStackSize(), stored.getStackSize());
        final T result = stored.copy();
        result.setStackSize(removed);
        if (mode == Actionable.MODULATE) {
            final InfinityExactAmount exact = storage == null ? null : storage.overflowAmount(stored);
            if (exact == null) {
                stored.setStackSize(stored.getStackSize() - removed);
            } else {
                storage.setExactAmount(stored, exact.subtract(removed));
            }
            save.accept(stored);
        }
        return result;
    }
}

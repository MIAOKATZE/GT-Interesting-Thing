// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.function.LongSupplier;

import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.utils.fluid.FluidStackTank;

/** The long balance is authoritative. Forge and MUI2 see detached, int-sized samples. */
final class PocketTank {

    private final LongSupplier capacity;
    private final Runnable changed;
    private FluidStack identity;
    private long amount;
    private FluidStackTank view;

    PocketTank(LongSupplier capacity, Runnable changed) {
        this.capacity = capacity;
        this.changed = changed;
    }

    /** A legacy save may exceed today's limit. It can be withdrawn, never silently truncated. */
    void restore(FluidStack sample, long balance) {
        identity = sample;
        amount = balance;
    }

    long balance() {
        return amount;
    }

    FluidStack sample() {
        return identity == null ? null : new FluidStack(identity, narrow(amount));
    }

    long room(FluidStack sample) {
        if (sample == null || identity != null && !identity.isFluidEqual(sample)) return 0;
        return Math.max(0L, capacity.getAsLong() - amount);
    }

    long fill(FluidStack sample, long requested, boolean commit) {
        if (requested <= 0) return 0;
        long accepted = Math.min(requested, room(sample));
        if (commit && accepted > 0) {
            if (identity == null) identity = sample.copy();
            amount += accepted;
            changed.run();
        }
        return accepted;
    }

    long take(long requested) {
        if (requested <= 0 || amount == 0) return 0;
        long taken = Math.min(requested, amount);
        amount -= taken;
        if (amount == 0) identity = null;
        changed.run();
        return taken;
    }

    private static int narrow(long value) {
        return (int) Math.min(Integer.MAX_VALUE, value);
    }

    FluidStackTank view() {
        if (view != null) return view;
        view = new FluidStackTank(
            this::sample,
            ignored -> { throw new UnsupportedOperationException("Use fill or drain to change a pocket tank"); },
            () -> narrow(capacity.getAsLong())) {

            @Override
            public int getFluidAmount() {
                return narrow(amount);
            }

            @Override
            public int getCanFillAmount() {
                return narrow(Math.max(0, capacity.getAsLong() - amount));
            }

            @Override
            public int fill(FluidStack resource, boolean commit) {
                return resource == null ? 0 : (int) PocketTank.this.fill(resource, resource.amount, commit);
            }

            @Override
            public FluidStack drain(int requested, boolean commit) {
                if (requested <= 0 || amount == 0) return null;
                FluidStack drained = new FluidStack(identity, (int) Math.min(requested, amount));
                if (commit) take(drained.amount);
                return drained;
            }
        };
        return view;
    }
}

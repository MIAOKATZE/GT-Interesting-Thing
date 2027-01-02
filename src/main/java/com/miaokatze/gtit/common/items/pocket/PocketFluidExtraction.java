// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;

public final class PocketFluidExtraction {

    public static final long GATE_TICK_THRESHOLD = 5L;

    public enum Reason {

        GATE_OPEN,

        MACHINE_TOO_NEW,

        MACHINE_LOCKED,

        MACHINE_EMPTY,

        MACHINE_EMPTY_OR_LOCKED,

        POCKET_NO_ROOM
    }

    public static final class Plan {

        public final Reason reason;

        public final int want;

        public final int tank;

        private Plan(Reason reason, int want, int tank) {
            this.reason = reason;
            this.want = want;
            this.tank = tank;
        }

        static Plan ok(int want, int tank) {
            return new Plan(Reason.GATE_OPEN, want, tank);
        }

        static Plan fail(Reason reason) {
            return new Plan(reason, 0, -1);
        }
    }

    private PocketFluidExtraction() {}

    public static Reason machineGate(long machineTimer, int gatedSimulated, int ungatedContent) {
        if (machineTimer <= GATE_TICK_THRESHOLD) {
            return Reason.MACHINE_TOO_NEW;
        }
        if (gatedSimulated > 0) {
            return Reason.GATE_OPEN;
        }
        if (ungatedContent < 0) {
            return Reason.MACHINE_EMPTY_OR_LOCKED;
        }
        return ungatedContent > 0 ? Reason.MACHINE_LOCKED : Reason.MACHINE_EMPTY;
    }

    public static Plan plan(int gatedSimulated, int[] tankAmounts, boolean[] tankCompatible, int tankCapacity) {
        if (gatedSimulated <= 0 || tankAmounts == null
            || tankCompatible == null
            || tankAmounts.length == 0
            || tankAmounts.length != tankCompatible.length
            || tankCapacity <= 0) {
            return Plan.fail(Reason.POCKET_NO_ROOM);
        }

        return plan(
            gatedSimulated,
            tankAmounts.length,
            tank -> tankAmounts[tank] > 0,
            tank -> tankRoom(tankCapacity, tankAmounts[tank], tankCompatible[tank]));
    }

    /** Prefer the matching tank with the most room. Empty tanks are a stable first-free fallback. */
    static Plan plan(int available, int tanks, IntPredicate occupied, IntToLongFunction room) {
        int merge = -1;
        int empty = -1;
        long bestRoom = 0;
        long firstRoom = 0;
        if (available <= 0) return Plan.fail(Reason.POCKET_NO_ROOM);
        for (int tank = 0; tank < tanks; tank++) {
            long free = room.applyAsLong(tank);
            if (free <= 0) continue;
            if (occupied.test(tank)) {
                if (free > bestRoom) {
                    merge = tank;
                    bestRoom = free;
                }
            } else if (empty == -1) {
                empty = tank;
                firstRoom = free;
            }
        }
        if (merge >= 0) return Plan.ok((int) Math.min(available, bestRoom), merge);
        if (empty >= 0) return Plan.ok((int) Math.min(available, firstRoom), empty);
        return Plan.fail(Reason.POCKET_NO_ROOM);
    }

    public static int tankRoom(int capacity, int amount, boolean compatible) {
        if (!compatible || capacity <= 0) {
            return 0;
        }
        return Math.max(0, capacity - Math.max(0, amount));
    }

    public static int remainingAfter(int machineContent, int received) {
        final int left = Math.max(0, machineContent) - Math.max(0, received);
        return Math.max(0, left);
    }
}

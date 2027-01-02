// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.config.Config;

/** Server-thread scheduler. The clock is relative to the carrier, cooldown belongs to both carrier and owner. */
public final class PocketChannelManager {

    public static final PocketChannelManager INSTANCE = new PocketChannelManager();

    private final Map<UUID, PocketChannelState> states = new HashMap<>();

    private PocketChannelManager() {}

    public PocketChannelState stateOf(UUID player) {
        return player == null ? new PocketChannelState()
            : states.computeIfAbsent(player, id -> new PocketChannelState());
    }

    public PocketChannelState peek(UUID player) {
        return player == null ? null : states.get(player);
    }

    public void forget(UUID player) {
        if (player != null) {
            states.remove(player);
        }
    }

    public boolean stopChannel(UUID player) {
        final PocketChannelState state = peek(player);
        if (state == null || state.idle()) {
            return false;
        }
        state.stop();
        // Stopping a paid or persistent channel must not reset the owner's burst cooldown.
        if (state.lastBurstAtMs() == 0L) states.remove(player, state);
        return true;
    }

    public void reset() {
        states.clear();
    }

    public int trackedPlayers() {
        return states.size();
    }

    public static int pairsPerBatchFromConfig() {
        return Math.max(1, Config.pocketChannelPairsPerSecond);
    }

    public boolean openChannel(UUID player, PocketChannelState.Mode mode, PocketCellBindings bindings,
        NBTTagCompound pocketTag, PocketChannelOps ops, int pairs) {
        return openChannel(player, mode, bindings, null, pocketTag, ops, pairs);
    }

    public boolean openChannel(UUID player, PocketChannelState.Mode mode, PocketCellBindings bindings,
        PocketFilterConfig filters, NBTTagCompound pocketTag, PocketChannelOps ops, int pairs) {
        if (mode == null || mode == PocketChannelState.Mode.NONE) {
            stopChannel(player);
            return mode != null;
        }
        final PocketChannelState state = stateOf(player);
        if (state.inBatch()) return false;
        if (mode == PocketChannelState.Mode.BURST) {
            return burst(state, bindings, filters, pocketTag, ops);
        }
        start(state, bindings, filters, null, PocketConstants.CHANNEL_TICK_PERIOD);
        return true;
    }

    private static void start(PocketChannelState state, PocketCellBindings bindings, PocketFilterConfig filters,
        ItemStack carrier, int period) {
        state.activate(PocketChannelState.Mode.SHORT, 0L, 0L, period);
        state.attachSession(bindings, filters, carrier, pullPhaseOf(filters));
        state.fireFirstBatchNow();
    }

    private static int periodOf(ItemStack carrier) {
        return PocketConstants
            .channelFreqSecondsTicks(PocketConstants.readChannelFreqSeconds(carrier.getTagCompound()));
    }

    public boolean ensurePersistentShortChannel(UUID player, ItemStack carrier, PocketCellBindings bindings,
        PocketFilterConfig filters) {
        if (player == null || carrier == null || bindings == null || bindings.isEmpty()) {
            return false;
        }
        if (!PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.CHANNEL_PERSIST)) {
            return false;
        }
        final PocketChannelState state = stateOf(player);
        if (!state.idle()) {
            return state.mode() == PocketChannelState.Mode.SHORT && state.sessionBindings() == bindings;
        }
        if (state.inBatch()) return false;
        start(state, bindings, filters, carrier, periodOf(carrier));
        return true;
    }

    public void retimePersistentChannel(UUID player, ItemStack carrier) {
        final PocketChannelState state = peek(player);
        if (state == null || state.idle() || state.mode() != PocketChannelState.Mode.SHORT) {
            return;
        }
        if (carrier == null || !PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.CHANNEL_PERSIST)) {
            return;
        }
        state.retime(periodOf(carrier));
    }

    private static boolean pullPhaseOf(PocketFilterConfig filters) {
        return filters != null && !filters.isEmpty();
    }

    public boolean requestBurst(UUID player, PocketCellBindings bindings, NBTTagCompound pocketTag,
        PocketChannelOps ops) {
        final PocketChannelState state = stateOf(player);
        return burst(state, bindings, state.sessionFilters(), pocketTag, ops);
    }

    // A burst is a one-shot operation. It cannot replace or cancel an active short channel.
    private static boolean burst(PocketChannelState state, PocketCellBindings bindings, PocketFilterConfig filters,
        NBTTagCompound pocketTag, PocketChannelOps ops) {
        if (!state.enterBatch()) return false;
        try {
            final long now = ops.nowMs();
            if (!state.tryLatchTick(ops.currentTick()) || burstRemaining(state, pocketTag, now) > 0L) return false;
            // Publishing an outgoing reservation can replace the carrier's root compound.
            // Stamp it before the first transfer so the staged copy carries the cooldown too.
            state.markBurst(now);
            PocketChannelState.writeDeviceLastBurstAtMs(pocketTag, now);
            state.recordReport(
                PocketChannelRunner
                    .runDualPhase(bindings, state.rotation(), filters, pullPhaseOf(filters), ops, Integer.MAX_VALUE));
            return true;
        } finally {
            state.leaveBatch();
        }
    }

    public static long burstRemaining(PocketChannelState state, NBTTagCompound pocketTag, long nowMs) {
        return PocketChannelState.burstCooldownRemaining(
            PocketChannelState.readDeviceLastBurstAtMs(pocketTag),
            state == null ? 0L : state.lastBurstAtMs(),
            nowMs,
            PocketConstants.BURST_COOLDOWN_SECONDS);
    }

    public boolean tickShortChannel(UUID player, PocketCellBindings bindings, PocketChannelOps ops, int pairs) {
        final PocketChannelState state = peek(player);
        return advance(state) && runDue(player, state, bindings, ops, pairs);
    }

    public static boolean advance(PocketChannelState state) {
        if (state == null || state.inBatch() || state.mode() != PocketChannelState.Mode.SHORT) return false;
        state.advanceClock();
        return state.due();
    }

    /** Construct the AE adapter only on due ticks. An empty upload-only beat costs no paid batch. */
    public boolean runDue(UUID player, PocketChannelState state, PocketCellBindings bindings, PocketChannelOps ops,
        int pairs) {
        if (state != peek(player) || state == null || !state.due() || !state.enterBatch()) return false;
        try {
            List<PocketChannelOps.SourceSlot> sources = ops.snapshotSources();
            if (!state.pullMode() && (sources == null || sources.isEmpty())) {
                state.skipBeat();
                return false;
            }
            state.recordReport(
                PocketChannelRunner.run(
                    bindings,
                    state.rotation(),
                    state.sessionFilters(),
                    state.pullMode(),
                    ops,
                    Math.max(1, pairs),
                    sources));
            state.finishBatch();
            if (state.idle() && state.lastBurstAtMs() == 0L) states.remove(player, state);
            return true;
        } finally {
            state.leaveBatch();
        }
    }
}

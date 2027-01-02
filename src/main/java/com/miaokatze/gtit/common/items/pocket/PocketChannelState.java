// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class PocketChannelState {

    public enum Mode {
        NONE,
        SHORT,
        BURST
    }

    private Mode mode = Mode.NONE;

    private int ticksUntilDue;

    private int periodTicks = PocketConstants.CHANNEL_TICK_PERIOD;

    private int remainingBatches;

    private boolean pullMode;

    private long lastHandledTick = Long.MIN_VALUE;

    private boolean inBatch;

    private long burstShownUntilMs;

    private long lastBurstAtMs;

    private final PocketRotationCursor rotation = new PocketRotationCursor();

    public boolean activate(Mode activating, long nowTick, long nowMs) {
        return activate(activating, nowTick, nowMs, PocketConstants.CHANNEL_TICK_PERIOD);
    }

    public boolean activate(Mode activating, long nowTick, long nowMs, int periodTicks) {
        if (activating == null || activating == Mode.NONE) {
            stop();
            return true;
        }
        this.mode = activating;
        if (activating == Mode.BURST) {
            this.markBurst(nowMs);
            this.ticksUntilDue = 0;
            this.remainingBatches = 0;
            this.periodTicks = PocketConstants.CHANNEL_TICK_PERIOD;
            return true;
        }
        this.periodTicks = Math.max(1, periodTicks);
        this.ticksUntilDue = this.periodTicks;
        this.remainingBatches = PocketConstants.SHORT_CHANNEL_BATCHES;
        return true;
    }

    public void fireFirstBatchNow() {
        if (mode == Mode.SHORT) {
            ticksUntilDue = 0;
        }
    }

    public void retime(int newPeriodTicks) {
        if (mode != Mode.SHORT || newPeriodTicks <= 0) {
            return;
        }
        this.periodTicks = newPeriodTicks;
        if (ticksUntilDue > newPeriodTicks) {
            ticksUntilDue = newPeriodTicks;
        }
    }

    public void skipBeat() {
        if (mode == Mode.SHORT && remainingBatches > 0) {
            ticksUntilDue = periodTicks;
        }
    }

    public void stop() {
        this.mode = Mode.NONE;
        this.ticksUntilDue = 0;
        this.remainingBatches = 0;
        this.pullMode = false;
        this.bindings = null;
        this.filters = null;
        this.carrier = null;
        this.lastReport = null;
    }

    public Mode mode() {
        return mode;
    }

    public boolean idle() {
        return mode == Mode.NONE;
    }

    public boolean due() {
        return mode == Mode.SHORT && remainingBatches > 0 && ticksUntilDue <= 0;
    }

    public void advanceClock() {
        if (mode == Mode.SHORT && ticksUntilDue > 0) {
            ticksUntilDue--;
        }
    }

    public void finishBatch() {
        if (mode != Mode.SHORT) {
            return;
        }
        remainingBatches--;
        if (remainingBatches <= 0) {
            stop();
            return;
        }
        ticksUntilDue = periodTicks;
    }

    public int remainingBatches() {
        return remainingBatches;
    }

    public int ticksUntilDue() {
        return ticksUntilDue;
    }

    public int periodTicks() {
        return periodTicks;
    }

    public boolean pullMode() {
        return pullMode;
    }

    private PocketCellBindings bindings;

    private PocketFilterConfig filters;

    private ItemStack carrier;

    private PocketChannelRunner.Report lastReport;

    public void attachSession(PocketCellBindings bindings, PocketFilterConfig filters, ItemStack carrier,
        boolean pullMode) {
        this.bindings = bindings;
        this.filters = filters;
        this.carrier = carrier;
        this.pullMode = pullMode;
    }

    public PocketCellBindings sessionBindings() {
        return bindings;
    }

    public PocketFilterConfig sessionFilters() {
        return filters;
    }

    public ItemStack sessionCarrier() {
        return carrier;
    }

    public PocketChannelRunner.Report lastReport() {
        return lastReport;
    }

    void recordReport(PocketChannelRunner.Report report) {
        this.lastReport = report;
    }

    public void retargetCarrier(ItemStack carrier) {
        this.carrier = carrier;
    }

    public boolean tryLatchTick(long nowTick) {
        if (lastHandledTick == nowTick) {
            return false;
        }
        lastHandledTick = nowTick;
        return true;
    }

    public boolean enterBatch() {
        if (inBatch) {
            return false;
        }
        inBatch = true;
        return true;
    }

    public void leaveBatch() {
        inBatch = false;
    }

    public boolean inBatch() {
        return inBatch;
    }

    public void markBurst(long nowMs) {
        this.lastBurstAtMs = nowMs;
        this.burstShownUntilMs = nowMs + PocketConstants.BURST_ANIMATION_MS;
    }

    public long lastBurstAtMs() {
        return lastBurstAtMs;
    }

    public boolean showBurstAnimation(long nowMs) {
        return nowMs < burstShownUntilMs;
    }

    public long burstShownUntilMs() {
        return burstShownUntilMs;
    }

    public PocketRotationCursor rotation() {
        return rotation;
    }

    public static long remainingCooldownSeconds(long lastAtMs, long nowMs, int cooldownSeconds) {
        if (cooldownSeconds <= 0 || lastAtMs <= 0) {
            return 0;
        }
        final long elapsed = (nowMs - lastAtMs) / 1000L;
        final long remaining = cooldownSeconds - elapsed;
        return remaining > 0 ? remaining : 0;
    }

    public static long burstCooldownRemaining(long deviceLastBurstAtMs, long playerLastBurstAtMs, long nowMs,
        int cooldownSeconds) {
        return Math.max(
            remainingCooldownSeconds(deviceLastBurstAtMs, nowMs, cooldownSeconds),
            remainingCooldownSeconds(playerLastBurstAtMs, nowMs, cooldownSeconds));
    }

    public static long readDeviceLastBurstAtMs(NBTTagCompound root) {
        return root == null ? 0L : root.getLong(PocketConstants.LAST_BURST_AT_MS);
    }

    public static void writeDeviceLastBurstAtMs(NBTTagCompound root, long nowMs) {
        if (root != null) {
            root.setLong(PocketConstants.LAST_BURST_AT_MS, nowMs);
        }
    }
}

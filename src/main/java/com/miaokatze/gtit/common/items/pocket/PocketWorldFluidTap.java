// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.main.GTInterestingThing;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

public final class PocketWorldFluidTap {

    private static boolean drainWarned = false;

    private PocketWorldFluidTap() {}

    public static boolean tap(EntityPlayer player, ItemStack stack, BaseMetaTileEntity tile) {
        final long timer = tile.getTimer();

        final FluidStack sim = tryDrain(tile, Integer.MAX_VALUE, false);
        final int gateSim = sim == null || sim.getFluid() == null || sim.amount <= 0 ? 0 : sim.amount;

        int ungated = -1;
        if (gateSim <= 0 && timer > PocketFluidExtraction.GATE_TICK_THRESHOLD) {
            ungated = probeUngatedContent(tile);
        }
        final PocketFluidExtraction.Reason machine = PocketFluidExtraction.machineGate(timer, gateSim, ungated);
        if (machine != PocketFluidExtraction.Reason.GATE_OPEN) {
            chatGateReason(player, machine);
            return false;
        }

        final UUID uuid = player.getGameProfile() == null ? null
            : player.getGameProfile()
                .getId();
        final PocketSession session = uuid == null ? null : PocketSessions.peek(uuid);

        final boolean viaSession = session != null && session.carrierStack() == stack;
        if (!viaSession && !PocketSessions.mayWriteIndependently(uuid, stack)) return false;
        final PocketInventory oneshot = viaSession ? null : PocketInventory.tryReadFrom(stack.getTagCompound());
        if (!viaSession && oneshot == null) return false;

        // Ask the same live inventory that will receive the drain, including legacy long balances.
        PocketFluidExtraction.Plan plan = PocketFluidExtraction.plan(
            gateSim,
            PocketConstants.FLUID_TANK_TOTAL,
            tank -> viaSession ? session.fluidInTank(tank) != null : oneshot.tankTruthAt(tank) > 0,
            tank -> viaSession ? session.fluidBarRoomL(tank, sim) : oneshot.fluidBarRoomL(tank, sim));
        if (plan.reason != PocketFluidExtraction.Reason.GATE_OPEN) {
            chat(player, "gtit.pocket.world.draw.pocket_full");
            return false;
        }

        final FluidStack drained = tryDrain(tile, plan.want, true);
        final int got = drained == null || drained.getFluid() == null || drained.amount <= 0 ? 0 : drained.amount;
        if (got <= 0) {

            chat(player, "gtit.pocket.world.draw.machine_empty_or_locked");
            return false;
        }
        int received = 0;
        if (got <= plan.want && drained.isFluidEqual(sim)) {
            received = viaSession ? session.depositFluid(plan.tank, drained) : oneshot.fillOwnTank(plan.tank, drained);
        }
        final int leftover = got - received;
        if (leftover > 0) {
            pushBack(tile, drained, leftover, received);
        }

        if (!viaSession && received > 0 && oneshot.isDirty()) {
            oneshot.persistTo(stack);
        }
        final int remaining = PocketFluidExtraction.remainingAfter(gateSim, received);
        if (received <= 0) {
            chat(player, "gtit.pocket.world.draw.machine_empty_or_locked");
            return false;
        }
        final String fluidName = drained.getLocalizedName();
        if (remaining > 0) {
            chat(
                player,
                "gtit.pocket.world.draw.moved_partial",
                fluidName,
                Integer.valueOf(received),
                Integer.valueOf(remaining));
        } else {
            chat(player, "gtit.pocket.world.draw.moved", fluidName, Integer.valueOf(received));
        }
        return true;
    }

    static int tankCapacityFor(int count) {
        return (int) Math.min(Integer.MAX_VALUE, PocketConstants.fluidTankCapacityMl(count));
    }

    static int tankCapacityFor(boolean capacityUpgraded) {
        return (int) Math.min(Integer.MAX_VALUE, PocketConstants.fluidTankCapacityMl(capacityUpgraded));
    }

    private static FluidStack tryDrain(BaseMetaTileEntity tile, int maxDrain, boolean doDrain) {
        try {
            return tile.drain(ForgeDirection.UNKNOWN, maxDrain, doDrain);
        } catch (RuntimeException t) {
            if (!drainWarned) {
                drainWarned = true;
                GTInterestingThing.LOG.warn("[Pocket] 世界抽液：目标机器的 drain 抛错（已按抽不出处理）", t);
            }
            return null;
        }
    }

    private static int probeUngatedContent(BaseMetaTileEntity tile) {
        try {
            final IMetaTileEntity mte = tile.getMetaTileEntity();
            if (mte == null) {
                return -1;
            }
            final FluidStack probe = mte.drain(ForgeDirection.UNKNOWN, Integer.MAX_VALUE, false);
            return probe == null || probe.getFluid() == null || probe.amount <= 0 ? 0 : probe.amount;
        } catch (RuntimeException t) {
            return -1;
        }
    }

    private static void pushBack(BaseMetaTileEntity tile, FluidStack drained, int leftover, int received) {
        final FluidStack back = drained.copy();
        back.amount = leftover;
        int returned = 0;
        try {
            returned = tile.fill(ForgeDirection.UNKNOWN, back, true);
        } catch (RuntimeException t) {
            GTInterestingThing.LOG.error(
                "[Pocket] 世界抽液：差额回注机器时抛错（实抽 {} 实收 {}，差额 {} 有丢失风险）",
                Integer.valueOf(received + leftover),
                Integer.valueOf(received),
                Integer.valueOf(leftover),
                t);
            return;
        }
        if (returned < leftover) {
            GTInterestingThing.LOG.error(
                "[Pocket] 世界抽液：口袋只实收 {} 但机器被抽 {}，差额 {} 注回只回了 {}（此路径设计上不可达，请上报）",
                Integer.valueOf(received),
                Integer.valueOf(received + leftover),
                Integer.valueOf(leftover),
                Integer.valueOf(returned));
        }
    }

    private static void chatGateReason(EntityPlayer player, PocketFluidExtraction.Reason reason) {
        if (reason == PocketFluidExtraction.Reason.MACHINE_TOO_NEW) {
            chat(player, "gtit.pocket.world.draw.machine_new");
        } else if (reason == PocketFluidExtraction.Reason.MACHINE_LOCKED) {
            chat(player, "gtit.pocket.world.draw.machine_locked");
        } else if (reason == PocketFluidExtraction.Reason.MACHINE_EMPTY) {
            chat(player, "gtit.pocket.world.draw.machine_empty");
        } else {
            chat(player, "gtit.pocket.world.draw.machine_empty_or_locked");
        }
    }

    private static void chat(EntityPlayer player, String key, Object... args) {
        if (player == null) {
            return;
        }
        try {
            player.addChatMessage(new ChatComponentTranslation(key, args));
        } catch (RuntimeException t) {
            if (!drainWarned) {
                drainWarned = true;
                GTInterestingThing.LOG.warn("[Pocket] 世界抽液：聊天回执发送失败", t);
            }
        }
    }
}

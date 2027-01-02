// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.common.items.infinitycell.InfinityStackTypes;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps.Outcome;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEFluidStack;

final class PocketFluidChannelOps {

    private PocketFluidChannelOps() {}

    static Outcome injectFluidSource(PocketAeChannelOps ops, PocketChannelOps.SourceSlot source, String disk,
        String typeId) {
        if (!InfinityStackTypes.FLUID_STACK_TYPE.getId()
            .equals(typeId)) return PocketChannelOps.NOTHING;
        FluidStack now = ops.session()
            .fluidInTank(source.slot);
        if (now == null || now.amount <= 0
            || now.getFluid() == null
            || !PocketFilterConfig.fluidKey(
                now.getFluid()
                    .getName())
                .equals(source.contentKey))
            return PocketChannelOps.NOTHING;
        FluidStack offered = now.copy();
        offered.amount = Math.min(now.amount, source.count);
        IAEFluidStack request = PocketAeFluidStacks.createExact(offered);
        if (request == null) return new Outcome(PocketReceipt.FILTER_REJECTED, 0);
        return ops.send(
            source,
            disk,
            InfinityStackTypes.FLUID_STACK_TYPE,
            request,
            runtime -> runtime.reserveOutgoingFluid(source.slot, offered, offered.amount, disk + "#" + typeId),
            Math::toIntExact);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    static Outcome extractFluid(PocketAeChannelOps ops, PocketFilterConfig.FluidFilter filter, String disk, int count,
        PocketRuntimeSession runtime) {
        final Fluid fluid = FluidRegistry.getFluid(filter.fluidName);
        final int tank = filter.slotIndex();
        if (fluid == null || tank < 0 || tank >= runtime.fluidTankCount()) return PocketChannelOps.NOTHING;
        final FluidStack sample = new FluidStack(fluid, 1);
        final long room = runtime.fluidBarRoomL(tank, sample);
        if (room <= 0) return new Outcome(PocketReceipt.TARGET_FULL, 0);
        final long stored = runtime.inventory()
            .tankTruthAt(tank);
        int amount = PocketAeChannelOps.demand(count, room, stored, PocketFilterConfig.resolveCap(filter, 0));
        if (amount == 0) return PocketChannelOps.NOTHING;

        IMEInventoryHandler handler = ops
            .handlerOfCached(ops.foundOfCached(disk), InfinityStackTypes.FLUID_STACK_TYPE, disk);
        if (handler == null) return new Outcome(PocketReceipt.NO_CHANNEL, 0);
        if (!handler.getAccess()
            .hasPermission(AccessRestriction.READ)) return new Outcome(PocketReceipt.NO_ACCESS, 0);
        IAEFluidStack request = PocketAeFluidStacks.createExact(sample);
        if (request == null) return new Outcome(PocketReceipt.LOST, 0);
        request.setStackSize(amount);
        long available = PocketAeChannelOps.checkedUnits(
            request,
            handler.extractItems(request.copy(), Actionable.SIMULATE, PocketAeChannelOps.actionSource()));
        if (available == 0L) return PocketChannelOps.NOTHING;
        PocketTransferReservation ticket = PocketTransferReservation
            .fluid(tank, sample, available, disk + "#" + InfinityStackTypes.FLUID_STACK_TYPE.getId());
        if (!runtime.prepareIncoming(ticket)) return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        request.setStackSize(available);
        long received = PocketAeChannelOps.checkedUnits(
            request,
            handler.extractItems(request.copy(), Actionable.MODULATE, PocketAeChannelOps.actionSource()));
        if (received == 0) {
            runtime.completeIncoming(ticket, 0);
            return PocketChannelOps.NOTHING;
        }

        long moved = runtime.depositFluidL(tank, fluid, received);
        long left = fluidFallback(received, moved);
        String typeId = InfinityStackTypes.FLUID_STACK_TYPE.getId();
        runtime.completeIncoming(ticket, left);
        ops.rememberPrototype(filter.key(), request);
        return new Outcome(left == 0L ? PocketReceipt.OK : PocketReceipt.PARTIAL, (int) received, typeId, received);
    }

    static long fluidRequestFor(long room, long quota) {
        return Math.max(0L, Math.min(room, quota));
    }

    static long fluidFallback(long takenAmount, long moved) {
        return takenAmount <= 0L ? 0L : Math.max(0L, takenAmount - Math.max(0L, moved));
    }
}

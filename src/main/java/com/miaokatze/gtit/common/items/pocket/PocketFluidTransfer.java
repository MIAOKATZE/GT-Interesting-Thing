// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.cleanroommc.modularui.utils.fluid.FluidStackTank;

public final class PocketFluidTransfer {

    private PocketFluidTransfer() {}

    public interface Cells {

        FluidStackTank tank(int tank);

        ItemStack cellStack(int cell);

        int outputCellOf(int sourceIndex);

        int restCellOf(int sourceIndex);

        boolean hasSlot(int cell);

        void abandoned(int cell, String key, Object... args);

        boolean memoryAllowsFluid(int tank, FluidStack content);

        void memoryDeclareFromIntake(int tank, FluidStack content);

        void placeProcessed(int sourceIndex, ItemStack template, int moved, ItemStack unit, int restCount);
    }

    static final String KEY_TANK_FULL = "gtit.pocket.fluid.tank_full";

    static final String KEY_TANK_MEMORY_LOCKED = "gtit.pocket.fluid.tank_memory_locked";

    static final String KEY_TANK_EMPTY = "gtit.pocket.fluid.tank_empty";

    static final String KEY_UNIT_TOO_LARGE = "gtit.pocket.fluid.unit_too_large";

    static final String KEY_OUTPUT_BLOCKED = "gtit.pocket.fluid.output_blocked";

    static final String KEY_NO_CELL_SPACE = "gtit.pocket.fluid.no_cell_space";

    static final String KEY_TRANSFER_REFUSED = "gtit.pocket.fluid.transfer_refused";

    static final String KEY_UNSUPPORTED_CONTAINER = "gtit.pocket.fluid.unsupported_container";

    static final String KEY_CONTAINER_FULL = "gtit.pocket.fluid.container_full";

    static final String KEY_NOT_ENOUGH_FLUID = "gtit.pocket.fluid.not_enough_fluid";

    /** Plan with a single detached unit. No tank or slot is touched until both destinations fit. */
    public static void drainIntoTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units,
        FluidStack content) {
        if (unit == null || units <= 0 || content == null || content.amount <= 0) return;
        if (!cells.memoryAllowsFluid(tank, content)) {
            cells.abandoned(sourceIndex, KEY_TANK_MEMORY_LOCKED);
            return;
        }
        FluidStackTank target = cells.tank(tank);
        int room = target.fill(sizedFluid(content, Integer.MAX_VALUE), false);
        if (room <= 0) {
            cells.abandoned(sourceIndex, KEY_TANK_FULL);
            return;
        }
        ItemStack product;
        int moved = content.amount;
        if (unit.getItem() instanceof IFluidContainerItem container) {
            int request = Math.min(content.amount, room);
            product = sized(unit, 1);
            FluidStack drained = container.drain(product, request, true);
            if (drained == null || drained.amount <= 0
                || drained.amount > request
                || !drained.isFluidEqual(content)
                || !matches(container.getFluid(product), content, content.amount - drained.amount)) {
                cells.abandoned(sourceIndex, room < moved ? KEY_UNIT_TOO_LARGE : KEY_TRANSFER_REFUSED);
                return;
            }
            moved = drained.amount;
        } else {
            if (room < moved) {
                cells.abandoned(sourceIndex, KEY_UNIT_TOO_LARGE);
                return;
            }
            product = FluidContainerRegistry.drainFluidContainer(sized(unit, 1));
        }
        if (transfer(cells, sourceIndex, target, unit, units, product, content, moved, room, true)) {
            cells.memoryDeclareFromIntake(tank, content);
        }
    }

    public static void fillFromTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units) {
        if (unit == null || units <= 0) return;
        FluidStackTank source = cells.tank(tank);
        FluidStack stock = source.drain(Integer.MAX_VALUE, false);
        if (stock == null || stock.amount <= 0) {
            cells.abandoned(sourceIndex, KEY_TANK_EMPTY);
            return;
        }
        ItemStack product;
        int moved;
        if (unit.getItem() instanceof IFluidContainerItem container) {
            product = sized(unit, 1);
            FluidStack existing = container.getFluid(product);
            int before = existing == null ? 0 : existing.amount;
            int space = container.getCapacity(product) - before;
            if (space <= 0) {
                cells.abandoned(sourceIndex, KEY_CONTAINER_FULL);
                return;
            }
            int request = Math.min(space, stock.amount);
            moved = container.fill(product, sizedFluid(stock, request), true);
            if (moved <= 0 || moved > request
                || !matches(existing, stock, before)
                || !matches(container.getFluid(product), stock, before + moved)) {
                cells.abandoned(sourceIndex, KEY_TRANSFER_REFUSED);
                return;
            }
        } else {
            moved = FluidContainerRegistry.getContainerCapacity(sizedFluid(stock, 1), unit);
            if (moved <= 0) {
                cells.abandoned(sourceIndex, KEY_UNSUPPORTED_CONTAINER);
                return;
            }
            if (stock.amount < moved) {
                cells.abandoned(sourceIndex, KEY_NOT_ENOUGH_FLUID);
                return;
            }
            product = FluidContainerRegistry.fillFluidContainer(sizedFluid(stock, moved), sized(unit, 1));
            if (product == null || !matches(FluidContainerRegistry.getFluidForFilledItem(product), stock, moved)) {
                cells.abandoned(sourceIndex, KEY_UNSUPPORTED_CONTAINER);
                return;
            }
        }
        transfer(cells, sourceIndex, source, unit, units, product, stock, moved, stock.amount, false);
    }

    private static boolean transfer(Cells cells, int index, FluidStackTank tank, ItemStack unit, int units,
        ItemStack product, FluidStack fluid, int perUnit, int available, boolean intoTank) {
        int output = cells.outputCellOf(index);
        int rest = cells.restCellOf(index);
        if (product == null || product.stackSize != 1 || perUnit <= 0) {
            cells.abandoned(index, KEY_TRANSFER_REFUSED);
            return false;
        }
        if (output == rest || !cells.hasSlot(output) || !cells.hasSlot(rest)) {
            cells.abandoned(index, KEY_NO_CELL_SPACE);
            return false;
        }
        int count = Math
            .min(Math.min(available / perUnit, units), productRoom(cells, output, output == index, product));
        if (count <= 0) {
            cells.abandoned(index, KEY_OUTPUT_BLOCKED);
            return false;
        }
        if (rest != index && units - count > productRoom(cells, rest, false, unit)) {
            cells.abandoned(index, KEY_NO_CELL_SPACE);
            return false;
        }
        int amount = count * perUnit;
        if (intoTank) {
            int filled = tank.fill(sizedFluid(fluid, amount), true);
            if (filled != amount) {
                if (filled > 0) tank.drain(filled, true);
                cells.abandoned(index, KEY_TRANSFER_REFUSED);
                return false;
            }
        } else {
            FluidStack drained = tank.drain(amount, true);
            if (!matches(drained, fluid, amount)) {
                if (drained != null) tank.fill(drained, true);
                cells.abandoned(index, KEY_TRANSFER_REFUSED);
                return false;
            }
        }
        cells.placeProcessed(index, product, count, unit, units - count);
        return true;
    }

    private static boolean matches(FluidStack actual, FluidStack sample, int amount) {
        if (amount == 0) return actual == null || actual.amount == 0;
        return actual != null && actual.amount == amount && actual.isFluidEqual(sample);
    }

    private static FluidStack sizedFluid(FluidStack template, int amount) {
        final FluidStack fluid = template.copy();
        fluid.amount = amount;
        return fluid;
    }

    private static int productRoom(Cells cells, int cell, boolean replaceable, ItemStack product) {
        if (replaceable) {

            return product.getMaxStackSize();
        }
        final ItemStack current = cells.cellStack(cell);
        if (current == null) {
            return product.getMaxStackSize();
        }
        if (!current.isItemEqual(product) || !ItemStack.areItemStackTagsEqual(current, product)) {
            return 0;
        }
        return Math.max(0, Math.min(current.getMaxStackSize(), product.getMaxStackSize()) - current.stackSize);
    }

    public static ItemStack sized(ItemStack template, int count) {
        final ItemStack stack = template.copy();
        stack.stackSize = count;
        return stack;
    }
}

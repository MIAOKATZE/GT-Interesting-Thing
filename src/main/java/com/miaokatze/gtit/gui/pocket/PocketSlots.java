// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.cleanroommc.modularui.utils.fluid.FluidStackTank;
import com.cleanroommc.modularui.utils.item.IItemHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketFluidTransfer;
import com.miaokatze.gtit.common.items.pocket.PocketIntakeOps;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketItemExit;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;

/**
 * Real slots registered by the panel. Only the storage grid participates in the player's
 * shift-transfer route. Process, binding and permanent module slots require explicit input.
 */
public final class PocketSlots extends PocketIntakeOps {

    public static final int FACTORY_REAL_SLOTS = PocketInventory.STORAGE_SLOTS + PocketInventory.FLUID_INTERACTION_SLOTS
        + PocketInventory.DISTILL_INPUT_SLOTS
        + PocketInventory.BIND_SLOTS
        + PocketInventory.UPGRADE_SLOTS;
    public static final int PLAYER_BACKPACK_SLOTS = PocketConstants.PLAYER_BACKPACK_SLOTS;
    public static final int TOTAL_REAL_SLOTS = FACTORY_REAL_SLOTS + PLAYER_BACKPACK_SLOTS;
    public static final String GROUP_STORAGE = "pocket_storage";
    public static final String GROUP_FLUID = "pocket_fluid";
    public static final String GROUP_DISTILL = "pocket_distill";
    public static final String GROUP_BIND = "pocket_bind";
    public static final String GROUP_UPGRADE = "pocket_upgrade";
    public static final int STORAGE_COLUMNS = PocketConstants.STORAGE_COLUMNS;
    public static final int STORAGE_ROWS = PocketConstants.STORAGE_ROWS;
    public static final int FLUID_COLUMNS = PocketConstants.FLUID_COLUMN_COUNT;
    public static final int FLUID_GROUPS = PocketConstants.FLUID_GROUP_COUNT;
    public static final int DISTILL_COLUMNS = 6;
    public static final int DISTILL_ROWS = 2;

    public static final String SYNC_STORAGE = "pocket_storage_slots";
    public static final String SYNC_FLUID = "pocket_fluid_slots";
    public static final String SYNC_DISTILL = "pocket_distill_slots";
    public static final String SYNC_BIND = "pocket_bind_slot";
    public static final String SYNC_UPGRADE = "pocket_upgrade_slots";

    static void registerGroups(PanelSyncManager syncManager) {
        registerGroup(syncManager, GROUP_STORAGE, STORAGE_COLUMNS, true);
        registerGroup(syncManager, GROUP_FLUID, FLUID_COLUMNS, false);
        registerGroup(syncManager, GROUP_DISTILL, DISTILL_COLUMNS, false);
        registerGroup(syncManager, GROUP_BIND, 1, false);
        registerGroup(syncManager, GROUP_UPGRADE, PocketInventory.UPGRADE_SLOTS, false);
    }

    private static void registerGroup(PanelSyncManager manager, String key, int columns, boolean quickMove) {
        // Index-addressed filters and machine slots cannot be rearranged by a general-purpose sorter.
        manager.registerSlotGroup(
            new SlotGroup(key, columns, SlotGroup.STORAGE_SLOT_PRIO, quickMove).setAllowSorting(false));
    }

    private final ModularSlot[] fluidSlotsByIndex = new ModularSlot[PocketInventory.FLUID_INTERACTION_SLOTS];
    private final String[] fluidNoticeKeys = new String[PocketInventory.FLUID_INTERACTION_SLOTS];
    private int createdRealSlots;
    private boolean transferring;

    public ModularSlot storage(PocketInventory inv, int index) {
        createdRealSlots++;
        return persistentSlot(inv, inv.storage(), index).slotGroup(GROUP_STORAGE)
            .ignoreMaxStackSize(true);
    }

    private static ModularSlot persistentSlot(PocketInventory inv, IItemHandler handler, int index) {
        return new ModularSlot(handler, index) {

            // SlotItemHandler normally clears/restores the real stack to simulate insertion.
            // Doing so here would fire persistence callbacks and redistribute an over-limit pile.
            @Override
            public boolean isItemValid(ItemStack stack) {
                return stack != null && stack.stackSize > 0
                    && isCanPut()
                    && !(stack.getItem() instanceof ItemNekoDimensionPocket)
                    && getFilter().test(stack)
                    && handler.isItemValid(index, stack);
            }

            @Override
            public int getItemStackLimit(ItemStack stack) {
                if (stack == null) return 0;
                return isIgnoreMaxStackSize()
                    ? PocketInventory.effectiveStorageLimit(inv.storageStackUpgradeCount(), stack)
                    : Math.min(stack.getMaxStackSize(), getSlotStackLimit());
            }

            @Override
            public void onSlotChanged() {
                // MUI2 may merge directly into an existing stack without calling setStackInSlot.
                inv.markDirty();
            }
        };
    }

    public ModularSlot fluidInteraction(PocketInventory inv, int index) {
        createdRealSlots++;
        final ModularSlot slot = persistentSlot(inv, inv.fluidInteraction(), index).slotGroup(GROUP_FLUID);
        fluidSlotsByIndex[index] = slot;
        if (PocketInventory.isLowerInteractionRow(index)) {
            slot.accessibility(false, true);
            slot.canDragInto(false);
        }
        slot.changeListener((newItem, onlyAmountChanged, client, init) -> {
            if (client || init) {
                return;
            }
            moveFluidBetweenTanks(inv, index, slot);
        });
        return slot;
    }

    public ModularSlot distillInput(PocketInventory inv, int index) {
        createdRealSlots++;
        final ModularSlot slot = persistentSlot(inv, inv.distillInput(), index).slotGroup(GROUP_DISTILL);
        slot.filter(PocketSlots::acceptsDistillSlot);
        slot.changeListener((newItem, onlyAmountChanged, client, init) -> {
            if (client || init) {
                return;
            }
            injectContainerIfAny(inv, slot);
        });
        return slot;
    }

    private static boolean acceptsDistillSlot(ItemStack stack) {
        return classifyIncoming(stack) != IncomingAction.REJECT;
    }

    private void injectContainerIfAny(PocketInventory inv, ModularSlot slot) {
        if (transferring || !slot.isInitialized()) return;
        EntityPlayer player = slot.getSyncHandler()
            .getSyncManager()
            .getPlayer();
        if (player == null) return;
        final ItemStack placed = slot.getStack();
        if (classifyIncoming(placed) != IncomingAction.INJECT) {
            return;
        }
        transferring = true;
        try {
            final IntakeResult result = injectContainer(placed, inv.essence(), EssenceGate.TAUM);
            if (result.kind == Intake.STORE_FULL) {
                putSlotReceipt(slot, "gtit.pocket.still.inject_full");
                return;
            }
            if (!result.drained() && !result.consumed()) {
                return;
            }
            inv.markDirty();
            putSlotReceipt(slot, "gtit.pocket.still.injected", result.points);
            if (result.consumed()) {
                slot.putStack(null);
            } else {
                slot.putStack(result.remainder);
                PocketItemExit.giveOrDrop(player, result.returnedCarrier != null ? result.returnedCarrier : placed);
            }
            forceSyncSlot(slot);
        } finally {
            transferring = false;
        }
    }

    private static void putSlotReceipt(ModularSlot slot, String key, Object... args) {
        if (slot == null || !slot.isInitialized()) {
            return;
        }
        NekoPocketPanel.recordSlotReceipt(
            slot.getSyncHandler()
                .getSyncManager(),
            key,
            firstIntArg(args),
            0);
    }

    private static int firstIntArg(Object... args) {
        if (args == null) {
            return 0;
        }
        for (final Object arg : args) {
            if (arg instanceof Number) {
                return ((Number) arg).intValue();
            }
        }
        return 0;
    }

    public ModularSlot bind(PocketInventory inv) {
        createdRealSlots++;
        return persistentSlot(inv, inv.bindSlot(), 0).slotGroup(GROUP_BIND);
    }

    public ModularSlot upgradeCell(PocketInventory inv, int index) {
        createdRealSlots++;
        final ModularSlot slot = persistentSlot(inv, inv.upgradeGroup(), index).slotGroup(GROUP_UPGRADE);
        slot.filter(stack -> PocketInventory.acceptsUpgradeCell(index, stack));
        slot.accessibility(true, false);
        slot.canDragInto(false);
        return slot;
    }

    public int createdRealSlots() {
        return createdRealSlots;
    }

    public void assertTotalRealSlots() {
        assertTotalRealSlots(createdRealSlots, PLAYER_BACKPACK_SLOTS);
    }

    public static void assertTotalRealSlots(int factoryCreated, int playerBackpack) {
        if (factoryCreated != FACTORY_REAL_SLOTS || playerBackpack != PLAYER_BACKPACK_SLOTS) {
            throw new IllegalStateException(
                "Pocket slot count " + factoryCreated
                    + " + "
                    + playerBackpack
                    + ", expected "
                    + FACTORY_REAL_SLOTS
                    + " + "
                    + PLAYER_BACKPACK_SLOTS);
        }
    }

    private void notifyCell(int cell, String key, Object... args) {
        if (key == null || key.equals(fluidNoticeKeys[cell])) {
            return;
        }
        final ModularSlot slot = fluidSlotsByIndex[cell];
        if (slot == null) {
            return;
        }
        fluidNoticeKeys[cell] = key;
        putSlotReceipt(slot, key, args);
    }

    private void moveFluidBetweenTanks(PocketInventory inv, int interactionIndex, ModularSlot slot) {
        if (transferring || PocketInventory.isLowerInteractionRow(interactionIndex)) return;
        ItemStack placed = slot.getStack();
        if (placed == null || placed.stackSize <= 0) {
            fluidNoticeKeys[interactionIndex] = null;
            return;
        }
        final int tank = PocketInventory.tankOfInteractionSlot(interactionIndex);
        transferring = true;
        try {
            final ItemStack unit = placed.copy();
            unit.stackSize = 1;
            final FluidStack content = readFluidFromContainer(unit);
            if (content != null && content.amount > 0) {
                PocketFluidTransfer
                    .drainIntoTank(fluidCells(inv), interactionIndex, tank, unit, placed.stackSize, content);
            } else {
                PocketFluidTransfer.fillFromTank(fluidCells(inv), interactionIndex, tank, unit, placed.stackSize);
            }
        } finally {
            transferring = false;
        }
    }

    private static FluidStack readFluidFromContainer(ItemStack unit) {
        if (unit == null || unit.getItem() == null) {
            return null;
        }
        if (unit.getItem() instanceof IFluidContainerItem container) {
            final FluidStack stored = container.getFluid(unit);
            if (stored != null && stored.amount > 0) {
                return stored.copy();
            }
        }
        return FluidContainerRegistry.getFluidForFilledItem(unit);
    }

    private PocketFluidTransfer.Cells fluidCells(PocketInventory inv) {
        return new PocketFluidTransfer.Cells() {

            @Override
            public FluidStackTank tank(int tank) {
                return inv.tankAt(tank);
            }

            @Override
            public ItemStack cellStack(int cell) {
                return inv.fluidInteraction()
                    .getStackInSlot(cell);
            }

            @Override
            public int outputCellOf(int sourceIndex) {
                return PocketInventory.outputInteractionSlotOf(sourceIndex);
            }

            @Override
            public int restCellOf(int sourceIndex) {
                return PocketInventory.inputInteractionSlotOf(sourceIndex);
            }

            @Override
            public boolean hasSlot(int cell) {
                return fluidSlotsByIndex[cell] != null;
            }

            @Override
            public void abandoned(int cell, String key, Object... args) {
                notifyCell(cell, key, args);
            }

            @Override
            public boolean memoryAllowsFluid(int tank, FluidStack content) {
                final Fluid fluid = content == null ? null : content.getFluid();
                return inv.filters()
                    .memoryAllowsFluid(PocketFilterConfig.Kind.FLUID, tank, fluid == null ? null : fluid.getName());
            }

            @Override
            public void memoryDeclareFromIntake(int tank, FluidStack content) {
                final Fluid fluid = content == null ? null : content.getFluid();
                if (fluid == null) {
                    return;
                }
                final PocketFilterConfig filters = inv.filters();
                if (filters == null || !filters.memoryPendingForPlacement(PocketFilterConfig.Kind.FLUID, tank)) {
                    return;
                }
                filters.declare(
                    PocketFilterConfig.Kind.FLUID,
                    tank,
                    PocketFilterConfig.parseKey(PocketFilterConfig.fluidKey(fluid.getName())));
            }

            @Override
            public void placeProcessed(int sourceIndex, ItemStack template, int moved, ItemStack unit, int restCount) {
                PocketSlots.this.placeProcessed(sourceIndex, template, moved, unit, restCount);
            }
        };
    }

    // The transfer engine has validated both slots and committed the tank delta.
    // Intake is always on top. Only the bottom slot receives the product.
    private void placeProcessed(int source, ItemStack product, int moved, ItemStack unit, int rest) {
        ModularSlot input = fluidSlotsByIndex[source];
        ModularSlot output = fluidSlotsByIndex[PocketInventory.outputInteractionSlotOf(source)];
        ItemStack existing = output.getStack();
        output.putStack(PocketFluidTransfer.sized(product, moved + (existing == null ? 0 : existing.stackSize)));
        input.putStack(rest > 0 ? PocketFluidTransfer.sized(unit, rest) : null);
        // The input can end up empty both before and after insertion. Correct its local prediction too.
        forceSyncSlot(input);
        forceSyncSlot(output);
        fluidNoticeKeys[source] = null;
    }

    static void forceSyncSlot(ModularSlot slot) {
        if (slot == null || !slot.isInitialized()) {
            return;
        }
        slot.getSyncHandler()
            .forceSyncItem();
    }
}

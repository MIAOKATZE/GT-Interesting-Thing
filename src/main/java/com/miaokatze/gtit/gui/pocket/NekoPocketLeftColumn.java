// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.utils.fluid.FluidStackTank;
import com.cleanroommc.modularui.value.sync.FluidSlotSyncHandler;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.WalletReadout;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoClientBalances;
import com.miaokatze.miaoui.widget.MiaoDraw;
import com.miaokatze.miaoui.widget.MiaoSlots;

import codegt.mui2.v7.modules.LongFluidReadout;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

public final class NekoPocketLeftColumn {

    public static final int X = NekoPocketPanel.MARGIN;
    public static final int Y = NekoPocketStorageColumn.Y;
    public static final int CELL = NekoPocketPanel.GRID;
    public static final int GRID_WIDTH = PocketConstants.FLUID_COLUMN_COUNT * CELL;
    public static final int WIDTH = GRID_WIDTH + PocketScrollWidget.SCROLLBAR_WIDTH;
    public static final int TANK_HEIGHT = 2 * CELL;
    public static final int GROUP_HEIGHT = CELL + TANK_HEIGHT + CELL;
    public static final int GROUP_GAP = 6;
    public static final int FLUID_AREA_HEIGHT = PocketConstants.FLUID_GROUP_COUNT * GROUP_HEIGHT
        + (PocketConstants.FLUID_GROUP_COUNT - 1) * GROUP_GAP;

    private NekoPocketLeftColumn() {}

    public static int groupTop(int group) {
        return group * (GROUP_HEIGHT + GROUP_GAP);
    }

    /** Always show whole sets of input, tank and output rows. */
    public static int viewportHeight(int rows) {
        int groups = (rows * CELL - 2 * CELL + GROUP_GAP) / (GROUP_HEIGHT + GROUP_GAP);
        return groups * (GROUP_HEIGHT + GROUP_GAP) - GROUP_GAP;
    }

    static ParentWidget<?> build(NekoPocketPanel ui, int rows) {
        final int viewport = viewportHeight(rows);
        final int height = rows * CELL;
        LongFluidReadout tank = LongFluidReadout
            .of(GtitUiSkin.SKIN, null, ui::inspectedTankAmount, ui::fluidTankCapacityNow, () -> "mB", null);
        tank.addTooltipLine(IKey.dynamic(ui::inspectedTankLabel));
        tank.addTooltipLine(IKey.dynamic(ui::capacityReadoutText));
        return new ParentWidget<>().pos(X, Y)
            .size(WIDTH, height)
            .name("pocket_fluid_column")
            .child(
                new PocketScrollWidget(FLUID_AREA_HEIGHT).size(WIDTH, viewport)
                    .child(interactionSlots(ui))
                    .child(fluidSlots(ui)))
            .child(
                tank.name("pocket_fluid_readout")
                    .pos(0, viewport + Math.min(6, (height - viewport - CELL - 16) / 2))
                    .size(WIDTH, 16))
            .child(balance(true, 0, height - CELL))
            .child(balance(false, 58, height - CELL))
            .excludeAreaInRecipeViewer();
    }

    private static SlotGroupWidget interactionSlots(NekoPocketPanel ui) {
        SlotGroupWidget group = new SlotGroupWidget().slotGroup(PocketSlots.GROUP_FLUID)
            .pos(0, 0)
            .size(GRID_WIDTH, FLUID_AREA_HEIGHT);
        for (int i = 0; i < PocketInventory.FLUID_INTERACTION_SLOTS; i++) {
            int x = i % PocketConstants.FLUID_COLUMN_COUNT * CELL;
            int y = groupTop(PocketInventory.groupOfInteractionSlot(i));
            if (PocketInventory.isLowerInteractionRow(i)) y += CELL + TANK_HEIGHT;
            group.child(interactionSlot(ui, i).pos(x, y));
        }
        group.setSlotsSynced(PocketSlots.SYNC_FLUID);
        return group;
    }

    private static IWidget balance(boolean neko, int x, int y) {
        final String currencyId = neko ? NekoCurrencyRegistrar.NEKO_ID : NekoCurrencyRegistrar.SHIMMERING_NEKO_ID;
        final String name = neko ? "pocket_balance_neko" : "pocket_balance_shimmering";
        final ItemStack iconStack = NekoCurrencyRegistrar.getItemStack(currencyId, 1);
        ItemDisplayWidget icon = new ItemDisplayWidget().item(iconStack)
            .displayAmount(false)
            .disableThemeBackground(true)
            .pos(1, 1)
            .size(16, 16)
            .name(name + "_icon");
        if (iconStack == null) {
            icon.overlay(
                (neko ? NekoGuiTextures.LOTTERY_COIN_NEKO : NekoGuiTextures.LOTTERY_COIN_SHIMMER).asIcon()
                    .size(12));
        }
        return new ParentWidget<>().pos(x, y)
            .size(56, CELL)
            .name(name)
            .background(GtitUiSkin.surface(Surface.INSET))
            .child(icon)
            .child(
                new WalletReadout(() -> NekoClientBalances.getBalance(currencyId)).pos(19, 0)
                    .size(35, CELL))
            .tooltip(
                tooltip -> tooltip.addLine(
                    IKey.lang(
                        neko ? "gtit.pocket.balance.neko" : "gtit.pocket.balance.shimmering",
                        () -> new Object[] { NekoClientBalances.getBalance(currencyId) })));
    }

    private static ItemSlot interactionSlot(NekoPocketPanel ui, int index) {
        boolean output = PocketInventory.isLowerInteractionRow(index);
        ItemSlot slot = new ItemSlot().slot(
            ui.slots()
                .fluidInteraction(ui.inventory(), index))
            .name("fluid_" + index)
            .tooltip(tooltip -> {
                tooltip.addLine(IKey.lang(output ? "gtit.pocket.legend.output" : "gtit.pocket.legend.input"));
                tooltip.addLine(IKey.dynamic(() -> ui.tankHintText(index)));
            });
        MiaoSlots.skinItemSlot(GtitUiSkin.SKIN, slot);
        slot.overlay((context, x, y, w, h, theme) -> {
            if (slot.getSlot()
                .getHasStack()) return;
            MiaoDraw.drawTintedIcon(
                context,
                output ? "arrow_up" : "arrow_down",
                x + (w - 12) / 2,
                y + (h - 12) / 2,
                12,
                output ? GtitUiSkin.INK.accent : GtitUiSkin.INK.statusInfo,
                theme);
        });
        return slot;
    }

    private static IWidget fluidSlots(NekoPocketPanel ui) {
        final ParentWidget<?> field = new ParentWidget<>().pos(0, 0)
            .size(GRID_WIDTH, FLUID_AREA_HEIGHT)
            .name("pocket_fluid_slots");
        for (int tank = 0; tank < PocketConstants.FLUID_TANK_TOTAL; tank++) {
            final int group = tank / PocketConstants.FLUID_COLUMN_COUNT;
            final int column = tank % PocketConstants.FLUID_COLUMN_COUNT;
            final FluidStackTank target = ui.inventory()
                .tankAt(tank);
            final int tankIndex = tank;
            final NekoPocketFluidSlot slot = new NekoPocketFluidSlot().bindBar(ui, tank);
            LongFluidReadout.skin(GtitUiSkin.SKIN, slot);
            ui.trackFluidSlot(tank, slot);
            field.child(
                (IWidget) slot.pos(column * CELL, groupTop(group) + CELL)
                    .size(CELL, TANK_HEIGHT)
                    .alwaysShowFull(false)
                    .name("pocket_fluid_slot_" + tank)
                    .syncHandler(
                        new FluidSlotSyncHandler(target).filter(
                            fluid -> ui.inventory()
                                .filters()
                                .memoryAllowsFluid(
                                    PocketFilterConfig.Kind.FLUID,
                                    tankIndex,
                                    fluid == null || fluid.getFluid() == null ? null
                                        : fluid.getFluid()
                                            .getName()))));
        }
        return field;
    }
}

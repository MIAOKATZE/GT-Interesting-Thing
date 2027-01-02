// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.value.sync.DoubleSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.UtilityUiStyle;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.miaoui.widget.MiaoSlots;

public final class NekoPocketEssenceColumn {

    public static final int X = NekoPocketStorageColumn.X + NekoPocketStorageColumn.WIDTH + NekoPocketPanel.COLUMN_GAP;
    public static final int ESSENCE_COLUMNS = PocketConstants.ESSENCE_GRID_COLUMNS;
    public static final int ESSENCE_ROWS = PocketConstants.ESSENCE_GRID_ROWS;
    public static final int DISTILL_COLUMNS = ESSENCE_COLUMNS;
    public static final int DISTILL_ROWS = PocketInventory.DISTILL_INPUT_SLOTS / DISTILL_COLUMNS;
    public static final int DISTILL_HEIGHT = DISTILL_ROWS * NekoPocketPanel.GRID;
    public static final int GRID_WIDTH = ESSENCE_COLUMNS * NekoPocketPanel.GRID;
    public static final int WIDTH = GRID_WIDTH + PocketScrollWidget.SCROLLBAR_WIDTH;
    public static final int ESSENCE_CONTENT_HEIGHT = ESSENCE_ROWS * NekoPocketPanel.GRID;

    private NekoPocketEssenceColumn() {}

    static IWidget build(NekoPocketPanel ui, int rows) {
        ParentWidget<?> grid = new ParentWidget<>().pos(0, 0)
            .size(GRID_WIDTH, ESSENCE_CONTENT_HEIGHT)
            .name("pocket_essence_grid");
        for (int cell = 0; cell < PocketConstants.ESSENCE_DISPLAY_GRID; cell++) {
            grid.child(essenceCell(ui, cell));
        }
        return new PocketScrollWidget(ESSENCE_CONTENT_HEIGHT).pos(X, NekoPocketStorageColumn.Y)
            .size(WIDTH, rows * NekoPocketPanel.GRID)
            .name("pocket_essence_column")
            .child(grid)
            .setEnabledIf(widget -> ui.essenceAvailable())
            .excludeAreaInRecipeViewer();
    }

    static IWidget distillery(NekoPocketPanel ui) {
        SlotGroupWidget input = new SlotGroupWidget().slotGroup(PocketSlots.GROUP_DISTILL)
            .pos(0, NekoPocketBottomBand.SLOTS_Y)
            .size(GRID_WIDTH, DISTILL_HEIGHT);
        for (int index = 0; index < PocketInventory.DISTILL_INPUT_SLOTS; index++) {
            ItemSlot slot = new ItemSlot().slot(
                ui.slots()
                    .distillInput(ui.inventory(), index))
                .pos(index % DISTILL_COLUMNS * NekoPocketPanel.GRID, index / DISTILL_COLUMNS * NekoPocketPanel.GRID)
                .name("distill_" + index);
            MiaoSlots.skinItemSlot(GtitUiSkin.SKIN, slot);
            slot.tooltip(tooltip -> {
                tooltip.addLine(IKey.lang("gtit.pocket.still.in"));
                tooltip.addLine(IKey.lang("gtit.pocket.still.dual_use_note", PocketInventory.DISTILL_INPUT_SLOTS));
            });
            input.child(slot);
        }
        input.setSlotsSynced(PocketSlots.SYNC_DISTILL);
        return new ParentWidget<>().pos(X, 0)
            .size(WIDTH, NekoPocketBottomBand.SLOTS_Y + DISTILL_HEIGHT)
            .child(NekoPocketBottomBand.heading("gtit.pocket.bar.distill", 0, 2, 46))
            .child(progressBar(ui))
            .child(input)
            .setEnabledIf(widget -> ui.essenceAvailable());
    }

    private static IWidget essenceCell(NekoPocketPanel ui, int index) {
        final int column = index % ESSENCE_COLUMNS;
        final int row = index / ESSENCE_COLUMNS;
        final NekoEssenceGhostCell cell = new NekoEssenceGhostCell().bindCell(ui, index, ui.essenceTagAtCell(index))
            .pos(column * NekoPocketPanel.GRID, row * NekoPocketPanel.GRID)
            .size(NekoPocketPanel.GRID, NekoPocketPanel.GRID)
            .name("pocket_essence_cell_" + index)
            .background(UtilityUiStyle.SLOT)
            .playClickSound(true)
            .onMousePressed(
                button -> button == 0
                    && ui.requestEssenceOut(index, ui.essenceTagAtCell(index), Interactable.hasShiftDown()));
        ui.trackEssenceCell(index, cell);
        cell.child(
            (IWidget) new TextWidget(IKey.dynamic(cell::stockText)).textAlign(Alignment.BottomRight)
                .scale(PocketGhostRequest.RESIDENT_TEXT_SCALE)
                .color(Color.WHITE.main)
                .shadow(Boolean.TRUE)
                .pos(0, 8)
                .size(17, 9));
        cell.tooltipDynamic(tooltip -> {
            final String tag = cell.aspectTag();
            if (tag != null && !tag.isEmpty()) {
                tooltip.addLine(IKey.str(EnumChatFormatting.WHITE + TaumCompat.nameOf(tag)));
                tooltip.addLine(IKey.dynamic(() -> ui.essenceAmountDetail(tag)));
                tooltip.addLine(IKey.lang("gtit.pocket.essence.phial_note", PocketConstants.ESSENCE_OUT_UNIT_POINTS));
            } else if (cell.isGhost()) {
                tooltip.addLine(IKey.str(EnumChatFormatting.WHITE + cell.label()));
            }
            if (PocketGhostRequest.capReadoutVisible(cell.isGhost(), cell.ghostAttr())) {
                tooltip.addLine(IKey.lang("gtit.pocket.cap.readout", Integer.toString(cell.limit())));
            } else if (cell.ghostAttr() == PocketConstants.GHOST_ATTR_MEMORY) {
                tooltip.addLine(IKey.lang("gtit.pocket.edit.memory"));
            }
            if (cell.isUploadBlocked()) tooltip.addLine(IKey.lang("gtit.pocket.edit.keep"));
            if (ui.essenceOverflow()) {
                tooltip.addLine(IKey.lang("gtit.pocket.aspect.overflow_note", PocketConstants.ESSENCE_DISPLAY_GRID));
            }
            if (ui.ghostNotSyncedCount() > 0) {
                tooltip.addLine(IKey.lang("gtit.pocket.ghost.not_synced", ui.ghostNotSyncedCount()));
            }
        });
        return cell;
    }

    private static IWidget progressBar(NekoPocketPanel ui) {
        return new ProgressWidget().pos(47, 5)
            .size(61, 7)
            .name("pocket_distill_progress")
            .texture(
                GtitUiSkin.SKIN.skin()
                    .surfaces()
                    .progressTrack(),
                GtitUiSkin.SKIN.skin()
                    .surfaces()
                    .progressFill(),
                61)
            .direction(ProgressWidget.Direction.RIGHT)
            .value(distillProgressValue(ui))
            .tooltipAutoUpdate(true)
            .tooltipDynamic(tooltip -> {
                tooltip.addLine(IKey.lang("gtit.pocket.still.title"));
                tooltip.addLine(
                    IKey.lang(
                        "gtit.pocket.still.dual_use_note",
                        () -> new Object[] { PocketInventory.DISTILL_INPUT_SLOTS }));
                tooltip.addLine(IKey.dynamic(ui::distillStateLineText));
            });
    }

    private static DoubleSyncValue distillProgressValue(NekoPocketPanel ui) {
        final DoubleSyncValue registered = ui.syncManager()
            .findSyncHandlerNullable(NekoPocketPanel.SYNC_PROGRESS, DoubleSyncValue.class);
        return registered != null ? registered : ui.distillProgressValue();
    }

    public static String composeDistillStateLine(PocketDistillDriver.Status status, int secondsToNext, int skipped,
        int discardedPoints) {
        switch (status) {
            case STORE_FULL: {
                final String full = StatCollector.translateToLocal("gtit.pocket.still.full");
                return skipped <= 0 ? full
                    : full + "\n"
                        + String.format(
                            StatCollector.translateToLocal("gtit.pocket.still.partial_skip"),
                            skipped,
                            discardedPoints);
            }
            case NO_ASPECT:
                return StatCollector.translateToLocal("gtit.pocket.still.no_aspect");
            case OVER_CAP:
                return skipped <= 0 ? StatCollector.translateToLocal("gtit.pocket.still.full")
                    : String
                        .format(StatCollector.translateToLocal("gtit.pocket.still.over_cap"), skipped, discardedPoints);
            case RUNNING: {
                final String progress = String
                    .format(StatCollector.translateToLocal("gtit.pocket.still.progress"), secondsToNext);
                return skipped <= 0 ? progress
                    : progress + "\n"
                        + String.format(
                            StatCollector.translateToLocal("gtit.pocket.still.over_cap"),
                            skipped,
                            discardedPoints);
            }
            case IDLE:
            default:
                return StatCollector.translateToLocal("gtit.pocket.still.idle");
        }
    }
}

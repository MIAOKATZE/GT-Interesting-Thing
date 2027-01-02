// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.miaoui.widget.MiaoSlots;

public final class NekoPocketStorageColumn {

    public static final int X = NekoPocketLeftColumn.X + NekoPocketLeftColumn.WIDTH + NekoPocketPanel.COLUMN_GAP;
    public static final int Y = 43;
    public static final int VISIBLE_ROWS = 11;
    public static final int HEIGHT = VISIBLE_ROWS * NekoPocketPanel.GRID;
    public static final int COLUMNS = PocketConstants.STORAGE_COLUMNS;
    public static final int ROWS = PocketConstants.STORAGE_ROWS;
    public static final int GRID_WIDTH = COLUMNS * NekoPocketPanel.GRID;
    public static final int WIDTH = GRID_WIDTH + PocketScrollWidget.SCROLLBAR_WIDTH;
    public static final int CONTENT_HEIGHT = ROWS * NekoPocketPanel.GRID;

    private NekoPocketStorageColumn() {}

    /** Only the scroll viewport changes with the GUI scale. Slot identities are stable on both sides. */
    static IWidget build(NekoPocketPanel ui, int rows) {
        final SlotGroupWidget grid = new SlotGroupWidget().slotGroup(PocketSlots.GROUP_STORAGE)
            .pos(0, 0)
            .size(GRID_WIDTH, CONTENT_HEIGHT);
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS; index++) {
            NekoFilterSlot slot = new NekoFilterSlot().bindGhost(ui, index);
            slot.syncHandler(
                new PocketItemSlotSyncHandler(
                    ui.slots()
                        .storage(ui.inventory(), index),
                    ui.inventory()))
                .name("storage_" + index)
                .pos(index % COLUMNS * NekoPocketPanel.GRID, index / COLUMNS * NekoPocketPanel.GRID);
            MiaoSlots.skinItemSlot(GtitUiSkin.SKIN, slot);
            ui.trackItemSlot(index, slot);
            grid.child(slot);
        }
        grid.setSlotsSynced(PocketSlots.SYNC_STORAGE);
        return new PocketScrollWidget(CONTENT_HEIGHT).pos(X, Y)
            .size(WIDTH, rows * NekoPocketPanel.GRID)
            .name("pocket_storage_column")
            .child(grid)
            .excludeAreaInRecipeViewer();
    }
}

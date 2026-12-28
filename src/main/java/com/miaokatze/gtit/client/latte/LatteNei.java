// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtit.client.latte.LatteCompanion.Frame;

import codechicken.nei.BookmarkPanel;
import codechicken.nei.ItemsGrid;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.Widget;
import codechicken.nei.api.GuiInfo;
import codechicken.nei.api.INEIGuiHandler;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerDrawHandler;

/** Optional NEI bridge. Keep Latte below the carried stack and tooltip, without rearranging any bookmarks. */
final class LatteNei implements IContainerDrawHandler {

    static void install() {
        GuiContainerManager.addDrawHandler(new LatteNei());
    }

    static boolean active(ModularScreen screen) {
        return screen == null || screen.getContext()
            .getRecipeViewerSettings()
            .isRecipeViewerEnabled(screen);
    }

    static boolean hasFooter() {
        return LayoutManager.instance() != null && !NEIClientConfig.isHidden();
    }

    static boolean editing() {
        if (LayoutManager.instance() == null || NEIClientConfig.isHidden()) return false;
        BookmarkPanel bookmarks = LayoutManager.bookmarkPanel;
        return LayoutManager.getInputFocused() != null
            || LayoutManager.searchField != null && LayoutManager.searchField.focused()
            || LayoutManager.quantity != null && LayoutManager.quantity.focused()
            || LayoutManager.itemPanel != null && LayoutManager.itemPanel.draggedStack != null
            || bookmarks != null && bookmarks.inEditingState();
    }

    static Frame belowBookmarks(Frame frame) {
        if (!hasFooter() || NEIClientConfig.isBookmarkPanelHidden()) return frame;
        BookmarkPanel bookmarks = LayoutManager.bookmarkPanel;
        ItemsGrid<?, ?> grid = bookmarks == null ? null : bookmarks.getGrid();
        if (grid == null || grid.getColumns() < 1
            || grid.getMask()
                .isEmpty())
            return frame;
        // Leave the whole last populated row free, including group controls and the scroll rail.
        int last = grid.getLastRowIndex();
        if (grid.getRowIndex(frame.y() - 38) > last) return frame;
        int bottom = frame.y() + frame.height();
        int rows = Math.max(0, grid.getRowIndex(bottom) - last - 1);
        return frame.avoid(0, 0, frame.x() + frame.width(), bottom - rows * ItemsGrid.SLOT_SIZE);
    }

    static boolean clear(GuiContainer gui, Frame f) {
        if (reserved(gui, f.x(), f.y() - 38, f.width(), f.height() + 38)) return false;
        if (!hasFooter()) return true;
        return free(f.centerX(), f.centerY()) && free(f.centerX(), f.y() + f.height() - 1)
            && free(f.centerX(), f.y() - 22);
    }

    /** Include extensions such as a scroll rail or effect sidebar even when the item panel is hidden. */
    static boolean reserved(GuiContainer gui, double x, double y, double radius) {
        int left = (int) Math.floor(x - radius), top = (int) Math.floor(y - radius);
        int width = (int) Math.floor(x + radius) - left + 1, height = (int) Math.floor(y + radius) - top + 1;
        return reserved(gui, left, top, width, height);
    }

    private static boolean reserved(GuiContainer gui, int left, int top, int width, int height) {
        for (INEIGuiHandler handler : GuiInfo.getGuiHandlersSnapshot()) {
            if (handler.hideItemPanelSlot(gui, left, top, width, height)) return true;
        }
        return false;
    }

    static boolean free(int x, int y) {
        LayoutManager manager = LayoutManager.instance();
        if (manager == null || NEIClientConfig.isHidden()) return true;
        Widget over = manager.getWidgetUnderMouse(x, y);
        return over == null || over instanceof BookmarkPanel panel && panel.getSlotMouseOver(x, y) == null;
    }

    @Override
    public void renderObjects(GuiContainer gui, int x, int y) {
        LatteCompanion.draw(gui, x, y);
        LatteCursor.screen(gui, x, y);
    }

    @Override
    public void onPreDraw(GuiContainer gui) {}

    @Override
    public void postRenderObjects(GuiContainer gui, int x, int y) {}

    @Override
    public void renderSlotUnderlay(GuiContainer gui, Slot slot) {}

    @Override
    public void renderSlotOverlay(GuiContainer gui, Slot slot) {}
}

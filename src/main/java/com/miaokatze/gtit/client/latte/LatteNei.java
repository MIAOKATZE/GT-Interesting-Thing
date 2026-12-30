// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;

import com.cleanroommc.modularui.screen.ModularScreen;

import codechicken.nei.BookmarkPanel;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.Widget;
import codechicken.nei.api.GuiInfo;
import codechicken.nei.api.INEIGuiHandler;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerDrawHandler;

/** Optional NEI bridge. Only the cursor cat draws below the carried stack and tooltip. */
final class LatteNei implements IContainerDrawHandler {

    static void install() {
        GuiContainerManager.addDrawHandler(new LatteNei());
    }

    static boolean active(ModularScreen screen) {
        return screen == null || screen.getContext()
            .getRecipeViewerSettings()
            .isRecipeViewerEnabled(screen);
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

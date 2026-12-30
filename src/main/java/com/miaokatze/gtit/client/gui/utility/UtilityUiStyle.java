// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui.utility;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.scroll.HorizontalScrollData;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widget.sizer.Unit;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.widget.MiaoSlots;

import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** Layout and skin for GTIT's standalone utility windows. */
public final class UtilityUiStyle {

    public static final IDrawable PANEL = GtitUiSkin.PANEL;
    public static final IDrawable INSET = GtitUiSkin.surface(Surface.INSET);
    public static final IDrawable INPUT = GtitUiSkin.surface(Surface.INPUT);
    public static final IDrawable SLOT = GtitUiSkin.surface(Surface.SLOT);
    public static final IDrawable BUTTON = GtitUiSkin.surface(Surface.BUTTON_NORMAL);
    public static final IDrawable BUTTON_PRESSED = GtitUiSkin.surface(Surface.BUTTON_SELECTED);
    public static final IDrawable BUTTON_HOVER = GtitUiSkin.surface(Surface.BUTTON_HOVER);
    public static final IDrawable BUTTON_SELECTED_HOVER = GtitUiSkin.surface(Surface.BUTTON_SELECTED_HOVER);
    public static final IDrawable BUTTON_DISABLED = GtitUiSkin.surface(Surface.BUTTON_DISABLED);
    public static final IDrawable SCROLLBAR = GtitUiSkin.surface(Surface.SCROLLBAR_THUMB);
    public static final int TEXT = GtitUiSkin.INK.textPrimary;
    public static final int MUTED = GtitUiSkin.INK.textMuted;
    public static final int ACCENT = GtitUiSkin.INK.accent;
    public static final int BUTTON_TEXT = TEXT;

    public static final int MANAGER_TEXT = TEXT;
    public static final int MANAGER_ACCENT = ACCENT;
    public static final int MANAGER_SUCCESS = GtitUiSkin.INK.statusOnline;
    public static final int MANAGER_WARNING = GtitUiSkin.INK.statusWarn;
    public static final int MANAGER_ERROR = GtitUiSkin.INK.statusError;
    public static final IDrawable MANAGER_PANEL = PANEL;
    public static final IDrawable MANAGER_INSET = INSET;
    public static final IDrawable MANAGER_INPUT = INPUT;
    public static final IDrawable MANAGER_SLOT = SLOT;
    public static final IDrawable MANAGER_SCROLLBAR = SCROLLBAR;

    public static ParentWidget<?> managerSection(int x, int y, int width, int height) {
        return section(x, y, width, height).background(MANAGER_INSET);
    }

    public static ModularPanel managerScrollable(String name, int width, int height, IWidget content) {
        return managerScrollable(new ModularPanel(name), width, height, content);
    }

    public static ModularPanel managerScrollable(ModularPanel panel, int width, int height, IWidget content) {
        return scrollable(panel.background(MANAGER_PANEL), width, height, content);
    }

    private UtilityUiStyle() {}

    public static ModularPanel panel(String name, int width, int height) {
        return new ModularPanel(name).size(width, height)
            .background(PANEL);
    }

    public static ParentWidget<?> section(int x, int y, int width, int height) {
        return new ParentWidget<>().pos(x, y)
            .size(width, height)
            .background(INSET);
    }

    public static ModularPanel scrollable(String name, int width, int height, IWidget content) {
        return scrollable(panel(name, width, height), width, height, content);
    }

    /** Keep a stable server/client widget tree while a small GUI viewport scrolls the full form. */
    public static ModularPanel scrollable(ModularPanel panel, int width, int height, IWidget content) {
        styleContent(content);
        panel.width(
            () -> viewportExtent(
                width,
                panel.getContext()
                    .getScreenArea().width),
            Unit.Measure.PIXEL)
            .height(
                () -> viewportExtent(
                    height,
                    panel.getContext()
                        .getScreenArea().height),
                Unit.Measure.PIXEL);
        UtilityViewport viewport = new UtilityViewport(width, height);
        viewport.getScrollArea()
            .setScrollDataX(new HorizontalScrollData(false, 4));
        viewport.getScrollArea()
            .getScrollX()
            .texture(SCROLLBAR);
        viewport.getScrollArea()
            .getScrollY()
            .texture(SCROLLBAR);
        viewport.name("utility_viewport")
            .pos(4, 4)
            .widthRelOffset(1f, -8)
            .heightRelOffset(1f, -8)
            .child(content);
        panel.child(viewport);
        panel.child(
            closeButton(panel).right(7)
                .top(7));
        return panel;
    }

    public static UtilityControls.ActionButton closeButton(ModularPanel panel) {
        return new UtilityControls.ActionButton().size(12)
            .overlay(com.cleanroommc.modularui.api.drawable.IKey.str("×"))
            .onMousePressed(mouse -> {
                if (mouse != 0 && mouse != 1) return false;
                panel.closeIfOpen();
                return true;
            });
    }

    public static void styleContent(IWidget content) {
        WidgetTree.foreachChild(content, widget -> {
            if (widget instanceof TextWidget<?>text && text.getColor() == null) {
                text.color(TEXT)
                    .shadow(false);
            }
            if (widget instanceof ListWidget<?, ?>list) {
                VerticalScrollData scroll = new VerticalScrollData(false, 4);
                scroll.texture(SCROLLBAR);
                list.getScrollArea()
                    .setScrollDataY(scroll);
            }
            if (widget instanceof com.cleanroommc.modularui.widgets.slot.ItemSlot slot)
                MiaoSlots.skinItemSlot(GtitUiSkin.SKIN, slot);
            return true;
        }, true);
    }

    public static int viewportExtent(int contentExtent, int screenExtent) {
        return Math.max(1, Math.min(contentExtent + 12, screenExtent - 12));
    }

    private static final class UtilityViewport extends ScrollWidget<UtilityViewport> {

        private final int contentWidth;
        private final int contentHeight;

        UtilityViewport(int contentWidth, int contentHeight) {
            super(new VerticalScrollData(false, 4));
            this.contentWidth = contentWidth;
            this.contentHeight = contentHeight;
        }

        @Override
        public void postResize() {
            super.postResize();
            // A 4px reserve fits the other scrollbar without causing an exact-fit phantom bar.
            boolean fits = contentWidth <= getArea().width && contentHeight <= getArea().height;
            getScrollArea().getScrollX()
                .setScrollSize(fits ? 0 : contentWidth);
            getScrollArea().getScrollY()
                .setScrollSize(fits ? 0 : contentHeight);
            getScrollArea().getScrollX()
                .clamp(getScrollArea());
            getScrollArea().getScrollY()
                .clamp(getScrollArea());
        }
    }
}

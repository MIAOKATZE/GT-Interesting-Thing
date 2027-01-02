// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import static com.miaokatze.gtit.client.gui.NekoVendingTheme.text;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.scroll.ScrollData;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.NekoPageSource;
import com.miaokatze.gtit.trade.v2.NekoFavouriteClient;
import com.miaokatze.gtit.trade.v2.NekoTradeCategory;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

/** One open directory, independent from the active offer page. No slots or sync handlers in this subtree. */
final class TradeDirectory {

    static final String ALL = "all";
    static final String NEI = "nei";
    static final String DEFAULT = "built_in";
    static final String CUSTOM = "custom";
    private static final String SAVED = "favourites";
    private static final int HEADER = 25;
    private static final int MAX_ROWS = 5;
    final DirectoryPane root = new DirectoryPane().background(NekoVendingTheme.PANEL);
    private final TradePage owner;
    private final NekoVMGuiV2 gui;
    private final Map<String, NekoPageEntry> groups = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new HashMap<>();
    private UiBehaviors.FixedScrollWidget outer;
    private MiaoScrollList branch;
    private String expanded;
    private String path = "";
    private int activeRow;
    private int restoreOuter;
    private int restoreInner;
    private boolean reveal;
    int unloaded;

    // MUI2 dirties a scroll widget when its scrollbar appears. A local resize would reset all
    // manually placed rows to (0,0), so let the directory own that resize as well.
    final class DirectoryPane extends ParentWidget<DirectoryPane> {

        @Override
        public boolean requiresResize() {
            return super.requiresResize() || outer != null && outer.requiresResize()
                || branch != null && branch.requiresResize();
        }

        @Override
        public void postResize() {
            super.postResize();
            layout(getArea().width, getArea().height);
        }
    }

    TradeDirectory(TradePage owner, NekoVMGuiV2 gui) {
        this.owner = owner;
        this.gui = gui;
        rebuild(true);
    }

    static String source(NekoPageEntry page) {
        if (page == null || page.getSource() == NekoPageSource.CUSTOM) return CUSTOM;
        if (page.getSource() == NekoPageSource.PRESET) return "preset_" + page.getSourcePresetId();
        return DEFAULT;
    }

    private String title(String key) {
        NekoPageEntry page = groups.get(key);
        return page == null ? text("directory_" + key) : page.getSourcePresetName();
    }

    private ItemStack icon(String key) {
        if (SAVED.equals(key) || ALL.equals(key)) return StatusCodec.getCategoryIcon(NekoTradeCategory.FAVOURITES);
        if (DEFAULT.equals(key)) return new ItemStack(Items.gold_ingot);
        if (CUSTOM.equals(key)) return new ItemStack(Items.book);
        return TradePage.presetIcon(groups.get(key));
    }

    String path() {
        return path;
    }

    void updateCounts() {
        counts.clear();
        NekoFavouriteClient.forEach((id, index) -> {
            counts.merge(ALL, 1, Integer::sum);
            if (NekoFavouriteClient.fromNei(id, index)) counts.merge(NEI, 1, Integer::sum);
            NekoTradeGroup group = NekoTradeDatabase.INSTANCE.getTradeGroup(id);
            if (group != null && index < group.getTrades()
                .size()) counts.merge(source(NekoPageRegistry.getPage(group.getTabId())), 1, Integer::sum);
        });
        unloaded = ALL.equals(owner.favouriteFilter) || NEI.equals(owner.favouriteFilter)
            ? NekoFavouriteClient.unloadedCount(NEI.equals(owner.favouriteFilter))
            : 0;
    }

    void rebuild(boolean revealActive) {
        groups.clear();
        groups.put(SAVED, null);
        groups.put(DEFAULT, null);
        for (NekoPageEntry page : NekoPageRegistry.getAllPages()) {
            if (page.getSource() == NekoPageSource.PRESET) groups.putIfAbsent(source(page), page);
        }
        groups.put(CUSTOM, null);
        String filter = owner.favouriteFilter;
        if (!ALL.equals(filter) && !NEI.equals(filter) && !groups.containsKey(filter)) owner.favouriteFilter = ALL;
        NekoTradeCategory category = owner.getActiveCategory();
        String active = owner.browsingFavourites() ? SAVED : source(NekoPageRegistry.getPage(category.getTabId()));
        String leaf = owner.browsingFavourites() ? title(owner.favouriteFilter) : StatusCodec.getCategoryName(category);
        path = title(active) + (owner.isCustomEmpty() ? "" : "  ›  " + leaf);
        if (TradePage.caravan(groups.get(active))) path += " · " + owner.departure()
            .substring(6);
        updateCounts();
        if (revealActive || expanded != null && !groups.containsKey(expanded)) open(active, true);
        else open(expanded, false);
    }

    private void open(String key, boolean focus) {
        restoreOuter = outer == null ? 0
            : outer.getScrollArea()
                .getScrollY()
                .getScroll();
        restoreInner = branch != null && key != null && key.equals(expanded) ? branch.getScrollArea()
            .getScrollY()
            .getScroll() : 0;
        expanded = key;
        activeRow = -1;
        reveal = focus;
        root.removeAll();
        outer = new UiBehaviors.FixedScrollWidget();
        outer.name("vending_categories");
        outer.getScrollArea()
            .getScrollY()
            .setScrollSpeed(HEADER + 3);
        branch = null;
        for (String group : groups.keySet()) {
            boolean open = group.equals(expanded);
            String name = title(group);
            ItemStack icon = icon(group);
            outer.child(
                NekoVendingTheme.button(() -> "", () -> open(open ? null : group, true), () -> open, () -> true)
                    .name((groups.get(group) == null ? "vending_scope_" : "vending_") + group)
                    .size(88, HEADER)
                    .tooltipBuilder(t -> {
                        NekoVendingTheme.tooltip(t);
                        t.addLine(name);
                        if (TradePage.caravan(groups.get(group)))
                            t.addLine(IKey.lang("gtit.vending.ui.directory_departure", owner.departure()));
                    })
                    .overlay((ctx, x, y, w, h, theme) -> {
                        if (icon != null) GuiDraw.drawItem(icon, x + 4, y + 5, 15, 15, (int) ctx.getCurrentDrawingZ());
                        line(name, x + 22, y, w - 35, h, Alignment.CenterLeft);
                        line(open ? "▼" : "▶", x + w - 14, y, 12, h, Alignment.Center);
                    }));
            if (!open) continue;
            branch = new MiaoScrollList(GtitUiSkin.SKIN);
            branch.name("vending_branch_" + group);
            branch.getScrollArea()
                .getScrollY()
                .setScrollSpeed(TradePage.TAB_STRIDE);
            if (SAVED.equals(group)) {
                addSaved(ALL);
                addSaved(NEI);
                for (String source : groups.keySet()) if (!SAVED.equals(source)) addSaved(source);
            } else {
                for (NekoPageEntry page : NekoPageRegistry.getAllPages()) {
                    if (group.equals(source(page)) && owner.availablePage(page)) addCategory(page);
                }
                if (CUSTOM.equals(group) && gui.isEditModeActive()) {
                    branch.addRow(
                        NekoVendingTheme.button(() -> "+ " + text("new_tab"), gui.pageEditor::beginNew)
                            .name("vending_new_page")
                            .size(73, TradePage.TAB_BUTTON_HEIGHT)
                            .tooltipBuilder(t -> {
                                NekoVendingTheme.tooltip(t);
                                t.addLine(IKey.lang("gtit.vending.ui.new_tab_hint"));
                            }));
                }
                if (branch.getChildren()
                    .isEmpty()) {
                    boolean custom = CUSTOM.equals(group);
                    branch.addRow(
                        NekoVendingTheme
                            .button(
                                () -> text("directory_empty"),
                                () -> owner.selectCategory(null, null),
                                owner::isCustomEmpty,
                                () -> custom)
                            .size(73, TradePage.TAB_BUTTON_HEIGHT));
                }
            }
            branch.size(
                85,
                branchHeight(
                    branch.getChildren()
                        .size()));
            outer.child(branch);
        }
        root.child(outer);
        root.scheduleResize();
    }

    private static void line(String value, int x, int y, int w, int h, Alignment align) {
        UiBehaviors.drawFittedSingleLine(value, x, y, w, h, NekoVendingTheme.INK, !GtitUiSkin.INK.light, align);
    }

    private void addSaved(String key) {
        String name = title(key);
        IDrawable coin = NEI.equals(key) ? NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.NEKO_ID) : null;
        ItemStack icon = coin == null ? icon(key) : null;
        boolean selected = owner.browsingFavourites() && key.equals(owner.favouriteFilter);
        if (selected) activeRow = branch.getChildren()
            .size();
        branch.addRow(
            NekoVendingTheme.button(() -> "", () -> owner.selectCategory(null, key), () -> selected, () -> true)
                .name("vending_saved_" + key)
                .size(73, TradePage.TAB_BUTTON_HEIGHT)
                .tooltipBuilder(t -> {
                    NekoVendingTheme.tooltip(t);
                    t.addLine(name);
                })
                .overlay((ctx, x, y, w, h, theme) -> {
                    if (coin != null) coin.draw(ctx, x + 2, y + (h - 11) / 2, 11, 11, theme);
                    else if (icon != null)
                        GuiDraw.drawItem(icon, x + 2, y + (h - 11) / 2, 11, 11, (int) ctx.getCurrentDrawingZ());
                    int count = counts.getOrDefault(key, 0);
                    int gutter = count < 10 ? 10 : count < 100 ? 15 : 20;
                    UiBehaviors.drawFittedSingleLine(
                        name,
                        x + 14,
                        y,
                        w - 14 - gutter,
                        h,
                        NekoVendingTheme.INK,
                        !GtitUiSkin.INK.light,
                        Alignment.CenterLeft,
                        name.length() > 8);
                    line(String.valueOf(count), x + w - gutter, y, gutter - 2, h, Alignment.CenterRight);
                }));
    }

    private void addCategory(NekoPageEntry page) {
        NekoTradeCategory category = NekoTradeCategory.ofTabId(page.getId());
        boolean selected = category.equals(owner.getActiveCategory());
        if (selected) activeRow = branch.getChildren()
            .size();
        String name = StatusCodec.getCategoryName(category);
        ItemStack icon = StatusCodec.getCategoryIcon(category);
        ButtonWidget<?> row = NekoVendingTheme.button(() -> "", () -> {
            if (gui.isEditModeActive() && Interactable.hasShiftDown() && page.canCreateTrade())
                gui.pageEditor.beginEdit(page.getId());
            else owner.selectCategory(page, null);
        }, () -> selected, () -> true)
            .name("vending_page_" + page.getId())
            .size(73, TradePage.TAB_BUTTON_HEIGHT);
        row.overlay((ctx, x, y, w, h, theme) -> {
            if (icon != null) GuiDraw.drawItem(icon, x + 2, y + (h - 12) / 2, 12, 12, (int) ctx.getCurrentDrawingZ());
            line(name, x + 16, y, w - 19, h, Alignment.CenterLeft);
            if (owner.highlighted(category)) GuiDraw.drawRect(x, y, 2, h, 0xffeacc7a);
        });
        row.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(name);
            if (!page.getSourcePresetId()
                .isEmpty()) {
                t.addLine(IKey.lang("gtit.vending.ui.page_source", page.getSourcePresetName()));
                t.addLine(IKey.lang("gtit.vending.ui.page_id", page.getSource(), page.getId()));
            }
            if (gui.isEditModeActive() && page.canCreateTrade()) t.addLine(IKey.lang("gtit.vending.ui.edit_tab_hint"));
        });
        branch.addRow(row);
    }

    static int branchHeight(int count) {
        return Math.min(MAX_ROWS, count) * TradePage.TAB_STRIDE + (count > MAX_ROWS ? 3 : 5);
    }

    private void layout(int width, int height) {
        int rows = branch == null ? 0
            : branch.getChildren()
                .size();
        int innerHeight = rows == 0 ? 0 : branchHeight(rows);
        int content = groups.size() * (HEADER + 3) + 5 + (rows == 0 ? 0 : innerHeight + 1);
        int right = content > height ? 9 : 3;
        int y = 4;
        UiBehaviors.place(outer, 0, 0, width, height);
        for (IWidget child : outer.getChildren()) {
            if (child != branch) {
                UiBehaviors.place(child, 3, y, width - right - 3, HEADER);
                y += HEADER + 3;
                continue;
            }
            int index = 0;
            for (IWidget row : branch.getChildren()) {
                row.getArea().height = TradePage.TAB_BUTTON_HEIGHT - (++index == rows && rows > MAX_ROWS ? 2 : 0);
            }
            UiBehaviors.place(branch, 7, y - 1, width - right - 6, innerHeight);
            if (reveal) {
                int top = y - HEADER - 7;
                restoreOuter = Math.min(top, Math.max(restoreOuter, y + innerHeight + 3 - height));
                if (activeRow >= 0) restoreInner = Math.min(
                    activeRow * TradePage.TAB_STRIDE,
                    Math.max(restoreInner, (activeRow + 1 - MAX_ROWS) * TradePage.TAB_STRIDE));
            }
            restore(branch, restoreInner);
            y += innerHeight + 1;
        }
        outer.postResize();
        restore(outer, restoreOuter);
        restoreInner = restoreOuter = -1;
        reveal = false;
    }

    private static void restore(UiBehaviors.FixedScrollWidget widget, int offset) {
        if (offset < 0) return;
        ScrollData scroll = widget.getScrollArea()
            .getScrollY();
        scroll.scrollTo(widget.getScrollArea(), offset);
        if (scroll.isAnimating()) scroll.animateTo(widget.getScrollArea(), scroll.getScroll());
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplay;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplayWidget;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.NekoPageConfig;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeCategory;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;

/** Actual widget-pool rebuild and left-click routing, without a rendered screen or network connection. */
public final class TradeWidgetEditModeTest {

    private static final class FixtureGui extends NekoVMGuiV2 {

        private NekoTradeItemDisplay edited;

        private FixtureGui() {
            super(null);
        }

        @Override
        public void onEditRequested(NekoTradeItemDisplay display) {
            edited = display;
        }
    }

    public static void run() throws Exception {
        // Allocate only the GUI shell: constructing an unrelated GT machine requires the full mod lifecycle.
        FixtureGui gui = ReflectTestHelper.allocate(FixtureGui.class);
        set(gui, "layout", new NekoVendingLayout());
        set(gui, "displayedTradesTiles", new java.util.HashMap<>());
        set(gui, "displayedTradesList", new java.util.HashMap<>());
        BooleanSyncValue editMode = new BooleanSyncValue(() -> true);
        set(gui, "editModeSync", editMode);
        TradePage page = new TradePage(gui);
        set(gui, "tradePage", page);
        Field scope = ReflectTestHelper.field(TradePage.class, "tradeScope");
        Method reload = ReflectTestHelper.method(TradePage.class, "loadTradeCategories");
        Method create = ReflectTestHelper.method(TradePage.class, "createTradeListPage", NekoTradeCategory.class);
        Method propagate = ReflectTestHelper.method(NekoVMGuiV2.class, "propagateEditModeToWidgets", boolean.class);

        NekoPageEntry defaults = new NekoPageEntry(-400001, "default", "minecraft:stone", 0, false);
        defaults.setPresetBuiltin(true);
        NekoPageEntry custom = new NekoPageEntry(7, "custom", "minecraft:stone", 0, false);
        NekoPageEntry added = new NekoPageEntry(8, "added", "minecraft:stone", 0, false);
        for (int phase = 0; phase < 5; phase++) {
            // Initial default pool, custom scope switch, page addition, page deletion, edit mode off.
            NekoPageConfig.NekoPageData pages = new NekoPageConfig.NekoPageData();
            pages.setPages(
                phase == 2 ? java.util.Arrays.asList(defaults, custom, added)
                    : java.util.Arrays.asList(defaults, custom));
            NekoPageRegistry.applySyncedPages(pages);
            scope.setInt(page, phase == 0 ? TradePage.SCOPE_DEFAULT : TradePage.SCOPE_CUSTOM);
            reload.invoke(page);
            if (phase == 4) editMode.setBoolValue(false, false, false);
            gui.displayedTradesTiles.clear();
            gui.displayedTradesList.clear();
            NekoTradeCategory category = page.getTradeCategories()
                .get(1);
            check(
                page.getTradeCategories()
                    .size() == (phase == 2 ? 3 : 2),
                "scope and page additions/deletions");
            activate(page, create, category);
            NekoTradeGroup seed = new NekoTradeGroup();
            seed.setTabId(category.getTabId());
            NekoTradeItemDisplay first = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), seed, 0);
            Map<NekoTradeCategory, List<NekoTradeItemDisplay>> trades = new java.util.HashMap<>();
            trades.put(category, Collections.singletonList(first));
            trades.put(NekoTradeCategory.FAVOURITES, Collections.singletonList(first));
            ReflectTestHelper.set(page, "displayType", 0);
            gui.onTradeDisplayUpdated(trades);
            check(
                gui.displayedTradesTiles.size() == 1 && gui.displayedTradesList.isEmpty(),
                "first open attaches only the active category and mode");
            gui.onTradeCategoriesReordered(Collections.singleton(NekoTradeCategory.FAVOURITES), trades);
            check(!gui.displayedTradesTiles.containsKey(NekoTradeCategory.FAVOURITES), "hidden updates stay lazy");
            ReflectTestHelper.set(page, "displayType", 1);
            gui.onTradeDisplayUpdated(trades);
            if (phase == 0) propagate.invoke(gui, true); // Initial S2C update reaches the original default pool.
            for (Map<NekoTradeCategory, List<NekoTradeItemDisplayWidget>> pool : java.util.Arrays
                .asList(gui.displayedTradesTiles, gui.displayedTradesList)) {
                check(pool.size() == 1 && pool.containsKey(category), "only visited pages need widgets");
                for (List<NekoTradeItemDisplayWidget> widgets : pool.values()) {
                    for (NekoTradeItemDisplayWidget widget : widgets) {
                        check(
                            widget.isEditMode() == (phase != 4),
                            "rebuilt tile/list widgets inherit current edit mode");
                    }
                }
                if (phase != 4) {
                    NekoTradeGroup group = new NekoTradeGroup();
                    group.setTabId(phase == 0 ? -400001 : 7);
                    NekoTradeItemDisplay display = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), group, 0);
                    NekoTradeItemDisplayWidget widget = pool.get(NekoTradeCategory.ofTabId(group.getTabId()))
                        .get(0);
                    widget.setDisplay(display);
                    gui.edited = null;
                    check(
                        widget.onMousePressed(0) == Interactable.Result.SUCCESS && gui.edited == display,
                        "existing trade left click routes its original identity to the edit callback");
                    widget.setSelected(true);
                    widget.setDisplay(NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), group, 0));
                    check(widget.isPressed() && widget.isSelected(), "refresh of the same identity keeps visual state");
                    NekoTradeItemDisplay otherIndex = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), group, 1);
                    widget.setDisplay(otherIndex);
                    check(!widget.isPressed() && !widget.isSelected(), "another trade index clears visual state");
                    check(widget.isEditMode(), "display reuse preserves edit mode");
                    check(
                        widget.onMousePressed(0) == Interactable.Result.SUCCESS && gui.edited == otherIndex,
                        "reused widget routes clicks to its new identity");
                    widget.setSelected(true);
                    NekoTradeGroup otherGroup = new NekoTradeGroup();
                    widget.setDisplay(NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), otherGroup, 1));
                    check(!widget.isPressed() && !widget.isSelected(), "another group clears visual state");
                    widget.onMousePressed(0);
                    widget.setSelected(true);
                    widget.setDisplay(null);
                    check(!widget.isPressed() && !widget.isSelected(), "clearing a pooled widget clears visual state");
                    gui.edited = null;
                    check(
                        widget.onMousePressed(0) == Interactable.Result.IGNORE && gui.edited == null,
                        "cleared widget ignores clicks");
                }
            }
        }
        checkLiveResize(gui, page, reload, create);
        System.out.println("TradeWidgetEditModeTest: edit clicks, identity reuse and live tile/list resize passed");
    }

    private static TradePage.TradeListPage activate(TradePage page, Method create, NekoTradeCategory category)
        throws Exception {
        TradePage.TradeListPage list = (TradePage.TradeListPage) create.invoke(page, category);
        ReflectTestHelper.set(page, "activeList", list);
        ReflectTestHelper.set(page, "selectedTabId", category.getTabId());
        return list;
    }

    private static void checkLiveResize(FixtureGui gui, TradePage page, Method reload, Method create) throws Exception {
        NekoTradeCategory category = NekoTradeCategory.ofTabId(7);
        NekoTradeDatabase db = NekoTradeDatabase.INSTANCE;
        List<NekoTradeGroup> added = new ArrayList<>();
        List<NekoTradeItemDisplay> rows = new ArrayList<>();
        gui.displayedTradesTiles.clear();
        gui.displayedTradesList.clear();
        TradePage.TradeListPage list = activate(page, create, category);
        int initialChildren = list.getChildren()
            .size();
        checkRows(gui, page, category, Collections.emptyList(), 0);
        check(
            list.getChildren()
                .size() == initialChildren,
            "empty page creates no rows");
        NekoTradeItemDisplayWidget firstTile = null;
        try {
            // The page ID stays fixed across S2C reloads. Include multiple trades in a single group.
            for (int count : new int[] { 1, 3, 4, NekoVMGuiV2.MAX_TRADES + 1 }) {
                NekoTradeGroup group = new NekoTradeGroup();
                group.setCategory(category);
                group.setTabId(category.getTabId());
                while (rows.size() < count) {
                    NekoTrade trade = new NekoTrade();
                    int index = group.getTrades()
                        .size();
                    group.getTrades()
                        .add(trade);
                    rows.add(NekoTradeItemDisplay.fromNekoTrade(trade, group, index));
                }
                added.add(group);
                db.addTradeGroup(group);
                reload.invoke(page);
                int size = Math.min(count, NekoVMGuiV2.MAX_TRADES);
                checkRows(gui, page, category, rows, size);
                check(
                    list.getChildren()
                        .size() == initialChildren + size,
                    "native list appends only new rows");
                if (firstTile == null) firstTile = gui.displayedTradesTiles.get(category)
                    .get(0);
                check(
                    gui.displayedTradesTiles.get(category)
                        .get(0) == firstTile,
                    "growth retains existing cards");
            }
        } finally {
            for (NekoTradeGroup group : added) db.removeTradeGroup(group.getId());
        }
        reload.invoke(page);
        checkRows(gui, page, category, Collections.emptyList(), NekoVMGuiV2.MAX_TRADES);
        NekoTradeCategory favourites = NekoTradeCategory.FAVOURITES;
        activate(page, create, favourites);
        checkRows(gui, page, favourites, Collections.emptyList(), 0);
        checkRows(gui, page, favourites, rows.subList(0, 2), 2);
        checkRows(gui, page, favourites, rows.subList(0, 7), 7);
        checkRows(gui, page, favourites, Collections.emptyList(), 7);
    }

    private static void checkRows(FixtureGui gui, TradePage page, NekoTradeCategory category,
        List<NekoTradeItemDisplay> rows, int size) throws Exception {
        for (int mode = 0; mode < 2; mode++) {
            ReflectTestHelper.set(page, "displayType", mode);
            gui.onTradeCategoriesReordered(Collections.singleton(category), Collections.singletonMap(category, rows));
        }
        for (Map<NekoTradeCategory, List<NekoTradeItemDisplayWidget>> pool : java.util.Arrays
            .asList(gui.displayedTradesTiles, gui.displayedTradesList)) {
            List<NekoTradeItemDisplayWidget> widgets = pool.get(category);
            check(widgets.size() == size, "both display modes use the bounded category size");
            for (int i = 0; i < size; i++) {
                check(
                    widgets.get(i)
                        .getDisplay() == (i < rows.size() ? rows.get(i) : null),
                    "no missing or stale row");
            }
        }
    }

    private static void set(FixtureGui gui, String name, Object value) throws Exception {
        Field field = ReflectTestHelper.field(NekoVMGuiV2.class, name);
        field.set(gui, value);
    }
}

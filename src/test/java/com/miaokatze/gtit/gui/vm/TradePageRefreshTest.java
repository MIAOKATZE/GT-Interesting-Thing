// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.miaokatze.gtit.client.gui.NekoTradeItemDisplay;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplayWidget;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.NekoPageConfig;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.NekoPageSource;
import com.miaokatze.gtit.trade.v2.NekoMarketWindow;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeCategory;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

/** 标签增删后的选择、滚动与同步注册表回归，无 Minecraft GUI 实机依赖。 */
public final class TradePageRefreshTest {

    private static List<NekoTradeCategory> categories(int... ids) {
        List<NekoTradeCategory> result = new ArrayList<>();
        for (int id : ids) result.add(NekoTradeCategory.ofTabId(id));
        return result;
    }

    private static NekoPageEntry page(int id, String name) {
        NekoPageEntry entry = new NekoPageEntry();
        entry.setId(id);
        entry.setName(name);
        entry.setPresetBuiltin(true);
        entry.setSource(NekoPageSource.DEFAULT);
        return entry;
    }

    /** Run inside the optional-jar fixture so the server and client both have the extension. */
    public static void checkCaravanSelection() throws Exception {
        NekoPageConfig.NekoPageData data = new NekoPageConfig.NekoPageData();
        TradePage tradePage = new TradePage(null);
        ReflectTestHelper.set(tradePage, "tradeScope", TradePage.SCOPE_PRESET);
        java.lang.reflect.Field pendingTab = ReflectTestHelper.field(TradePage.class, "pendingTabId");
        java.lang.reflect.Method reload = ReflectTestHelper.method(TradePage.class, "loadTradeCategories");
        java.lang.reflect.Method updateSelectedCategory = ReflectTestHelper
            .method(TradePage.class, "updateSelectedCategory");
        NekoPageEntry imported = page(-500001, "Imported");
        imported.setPresetBuiltin(false);
        imported.setSource(NekoPageSource.PRESET);
        imported.setSourcePresetId("player-preset");
        NekoPageEntry current = page(-10001, "Current");
        NekoPageEntry future = page(-10002, "Future");
        for (NekoPageEntry caravan : Arrays.asList(current, future)) {
            caravan.setSource(NekoPageSource.PRESET);
            caravan.setSourcePresetId("gtit-caravan-tech");
        }
        check(
            TradeDirectory.source(current)
                .equals(TradeDirectory.source(future)),
            "同预设的不同分类归为同一收藏来源");
        check(
            !TradeDirectory.source(current)
                .equals(TradeDirectory.source(imported)),
            "不同预设的收藏互相独立");
        data.setPages(Arrays.asList(future, current, imported));
        NekoPageRegistry.applySyncedPages(data);
        NekoTradeGroup active = new NekoTradeGroup();
        NekoTradeGroup inactive = new NekoTradeGroup();
        active.setTabId(current.getId());
        inactive.setTabId(future.getId());
        ReflectTestHelper.set(active, "market", new NekoMarketWindow("caravan", 0, false, 0));
        ReflectTestHelper.set(inactive, "market", new NekoMarketWindow("caravan", 1, false));
        NekoTradeDatabase.INSTANCE.addTradeGroup(active);
        NekoTradeDatabase.INSTANCE.addTradeGroup(inactive);
        try {
            pendingTab.set(tradePage, future.getId());
            reload.invoke(tradePage);
            updateSelectedCategory.invoke(tradePage);
            check(
                tradePage.getTradeCategories()
                    .equals(categories(-1, current.getId()))
                    && tradePage.getActiveCategory()
                        .getTabId() == current.getId(),
                "Only the current caravan stop is visible");
            pendingTab.set(tradePage, imported.getId());
            reload.invoke(tradePage);
            updateSelectedCategory.invoke(tradePage);
            check(
                tradePage.getTradeCategories()
                    .equals(categories(-1, imported.getId()))
                    && !tradePage.isCategoryVisible(NekoTradeCategory.ofTabId(current.getId())),
                "Switching groups isolates pages, search and favourites");
        } finally {
            NekoTradeDatabase.INSTANCE.removeTradeGroup(active.getId());
            NekoTradeDatabase.INSTANCE.removeTradeGroup(inactive.getId());
        }
    }

    private static void directoryOwnsScrollResize() {
        TradeDirectory directory = ReflectTestHelper.allocate(TradeDirectory.class);
        TradeDirectory.DirectoryPane pane = directory.new DirectoryPane();
        UiBehaviors.FixedScrollWidget outer = new UiBehaviors.FixedScrollWidget();
        MiaoScrollList branch = new MiaoScrollList(null);
        ReflectTestHelper.set(directory, "outer", outer);
        ReflectTestHelper.set(directory, "branch", branch);
        pane.resizer()
            .onResized();
        outer.resizer()
            .onResized();
        branch.resizer()
            .onResized();
        for (UiBehaviors.FixedScrollWidget list : Arrays.asList(branch, outer)) {
            check(!pane.requiresResize(), "静止时目录不重复排版");
            list.scheduleResize();
            check(pane.requiresResize(), "滚动条切换时必须由目录重新定位子项");
            list.resizer()
                .onResized();
        }
        check(!pane.requiresResize(), "目录重排后恢复静止");
    }

    public static void main(String[] args) throws Exception {
        directoryOwnsScrollResize();
        staticCategoryIcons();
        for (int count = 1; count <= 256; count++) {
            int height = TradeDirectory.branchHeight(count);
            int content = count * TradePage.TAB_STRIDE + (count > 5 ? 3 : 5);
            check(content - height == Math.max(0, count - 5) * TradePage.TAB_STRIDE, "目录按实际条目伸缩，超出五行后只滚动整行");
        }
        NekoTradeCategory selected = NekoTradeCategory.ofTabId(9);
        check(TradePage.resolveSelectedIndex(categories(-1, 1, 3, 9), selected, 4) == 3, "删除选中标签之前的页必须按 tabId 保持选择");
        check(TradePage.resolveSelectedIndex(categories(-1, 1, 2, 3, 9, 10), selected, 4) == 4, "追加空页不改变选择");
        check(TradePage.resolveSelectedIndex(categories(-1, 1, 3), selected, 4) == 2, "删除选中末页回退到合法末页");
        check(TradePage.resolveSelectedIndex(categories(-1), selected, 4) == 0, "空注册表仍能回退到收藏");
        check(
            TradePage.resolveSelectedIndex(categories(-1, -400002, -400001), NekoTradeCategory.ofTabId(-400001), 0)
                == 2,
            "持久化的默认预设稳定 ID 在重排后恢复到原分类");
        check(
            TradePage.resolveSelectedIndex(categories(-1, 27), NekoTradeCategory.ofTabId(90), 0) == 0,
            "持久化分类已删除时安全恢复到该范围的收藏");
        for (int height : new int[] { 193, 241, 313, 566 }) {
            for (int index = 0; index < 256; index++) {
                int top = index * TradePage.TAB_STRIDE;
                for (int old : new int[] { 0, 1, 250, top, 9000 }) {
                    int offset = TradePage.categoryOffset(old, height, index);
                    check(offset >= 0 && offset <= top, "分类首行不能滚出视口上缘");
                    check(top + TradePage.TAB_BUTTON_HEIGHT + 7 <= offset + height, "恢复的分类须完整可见");
                    check(TradePage.categoryOffset(offset, height, index) == offset, "重排不能重复移动视口");
                    if (old <= top && top + TradePage.TAB_BUTTON_HEIGHT + 7 <= old + height)
                        check(offset == old, "选中分类已在视口内时保留位置");
                }
            }
        }

        NekoPageConfig.NekoPageData data = new NekoPageConfig.NekoPageData();
        data.setPages(Arrays.asList(page(1, "default"), page(9, "empty")));
        long before = NekoPageRegistry.getVersion();
        NekoPageRegistry.applySyncedPages(data);
        check(NekoPageRegistry.getVersion() > before, "新增空标签必须改变注册表版本");
        check(
            NekoPageRegistry.getPageIds()
                .equals(Arrays.asList(1, 9)),
            "同步保持标签顺序");
        TradePage tradePage = new TradePage(null);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1, 1, 9)),
            "真实页面分类包含同步的空标签");
        List<NekoPageEntry> snapshot = NekoPageRegistry.getAllPages();
        before = NekoPageRegistry.getVersion();
        data.setPages(Arrays.asList(page(1, "renamed")));
        NekoPageRegistry.applySyncedPages(data);
        check(NekoPageRegistry.getVersion() > before, "删除空页和更名必须改变注册表版本");
        check(snapshot.size() == 2 && NekoPageRegistry.getPageCount() == 1, "同步后旧快照不被修改");
        check("renamed".equals(NekoPageRegistry.getPageName(1)), "更名即时应用到注册表");
        java.lang.reflect.Method reload = ReflectTestHelper.method(TradePage.class, "loadTradeCategories");
        reload.invoke(tradePage);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1, 1)),
            "真实分类重载移除已删除的空页");
        before = NekoPageRegistry.getVersion();
        NekoPageRegistry.applySyncedPages(null);
        check(NekoPageRegistry.getVersion() == before, "无效同步不能产生虚假修订");
        java.lang.reflect.Field pendingTab = ReflectTestHelper.field(TradePage.class, "pendingTabId");
        java.lang.reflect.Method updateSelectedCategory = ReflectTestHelper
            .method(TradePage.class, "updateSelectedCategory");
        pendingTab.set(tradePage, 27);
        updateSelectedCategory.invoke(tradePage);
        check(
            tradePage.getActiveCategory()
                .isFavourites(),
            "保存的标签尚未同步时暂时显示收藏");
        check(
            Integer.valueOf(27)
                .equals(pendingTab.get(tradePage)),
            "暂时缺页不能丢弃待恢复稳定 ID");
        data.setPages(Arrays.asList(page(1, "renamed"), page(27, "late")));
        NekoPageRegistry.applySyncedPages(data);
        reload.invoke(tradePage);
        updateSelectedCategory.invoke(tradePage);
        check(
            tradePage.getActiveCategory()
                .getTabId() == 27,
            "标签快照晚到后恢复原保存 ID");
        check(pendingTab.get(tradePage) == null, "成功恢复后清除待恢复 ID");
        NekoPageEntry base = page(-400001, "Foundation");
        NekoPageEntry author = page(-100003, "AE");
        author.setSource(NekoPageSource.PRESET);
        NekoPageEntry custom = page(7, "Manual");
        custom.setPresetBuiltin(false);
        custom.setSource(NekoPageSource.CUSTOM);
        custom.setSourcePresetId("detached");
        check(TradeDirectory.CUSTOM.equals(TradeDirectory.source(custom)), "已脱离预设的分类归入自定义");
        custom.setSourcePresetId("");
        NekoPageEntry imported = page(-500001, "Imported");
        imported.setPresetBuiltin(false);
        imported.setSource(NekoPageSource.PRESET);
        imported.setSourcePresetId("player-preset");
        imported.setSourcePresetName("Player preset");
        imported.setSourcePresetIconItem("minecraft:stone");
        data.setPages(Arrays.asList(base, author, custom, imported));
        NekoPageRegistry.applySyncedPages(data);
        reload.invoke(tradePage);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1, -400001)),
            "Default navigation contains only the base source, not optional presets");
        java.lang.reflect.Field scope = ReflectTestHelper.field(TradePage.class, "tradeScope");
        scope.setInt(tradePage, TradePage.SCOPE_CUSTOM);
        reload.invoke(tradePage);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1, 7)),
            "Custom navigation contains manually authored pages, not installed presets");
        check(
            tradePage.isCategoryVisible(NekoTradeCategory.ofTabId(7))
                && !tradePage.isCategoryVisible(NekoTradeCategory.ofTabId(-500001)),
            "Search and favourites use the same explicit custom scope");
        check(
            "Player preset".equals(
                NekoPageRegistry.getPage(-500001)
                    .getSourcePresetName())
                && "minecraft:stone".equals(
                    NekoPageRegistry.getPage(-500001)
                        .getSourcePresetIconItem()),
            "Public page snapshot retains actual source name and icon metadata");
        scope.setInt(tradePage, TradePage.SCOPE_PRESET);
        reload.invoke(tradePage);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1, -100003, -500001)),
            "Builtin optional and installed custom presets share PRESET without losing IDs");
        check(
            base.canCreateTrade() && custom.canCreateTrade() && !author.canCreateTrade() && !imported.canCreateTrade(),
            "Only DEFAULT and CUSTOM expose the current-real-page plus action");
        scope.setInt(tradePage, TradePage.SCOPE_CUSTOM);
        data.setPages(Arrays.asList(base, author));
        NekoPageRegistry.applySyncedPages(data);
        reload.invoke(tradePage);
        check(
            tradePage.getTradeCategories()
                .equals(categories(-1)),
            "An empty custom section never falls back to author defaults");
        NekoTradeGroup once = new NekoTradeGroup();
        once.setCooldown(-1);
        NekoTradeItemDisplay onceDisplay = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), once, 0);
        onceDisplay.setTradeable(false); // Missing currency/inputs is not proof of a completed purchase.
        check(
            onceDisplay.isOneTimeOnly() && !onceDisplay.isOneTimeRedeemed()
                && "gtit.trade.cooldown.once".equals(onceDisplay.getOneTimeStatusKey()),
            "Unavailable one-time trades remain labelled one-time until the explicit history flag arrives");
        onceDisplay.setOneTimeRedeemed(true);
        onceDisplay.setTradeable(true); // A stale ready flag must not override authoritative redemption.
        onceDisplay.setCooldownRemaining(-1);
        check(
            !onceDisplay.isTradeable() && onceDisplay.getCooldownRemaining() == 0
                && "gtit.trade.cooldown.redeemed".equals(onceDisplay.getOneTimeStatusKey()),
            "Redeemed one-time trades never render ready or negative seconds");
        NekoTradeGroup unrestricted = new NekoTradeGroup();
        unrestricted.setCooldown(0);
        NekoTradeItemDisplay ordinary = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), unrestricted, 0);
        ordinary.setOneTimeRedeemed(true);
        check(
            !ordinary.isOneTimeRedeemed() && ordinary.getOneTimeStatusKey()
                .isEmpty(),
            "No-cooldown trades do not inherit one-time labels");
        unrestricted.setCooldown(600);
        NekoTradeItemDisplay timed = NekoTradeItemDisplay.fromNekoTrade(new NekoTrade(), unrestricted, 0);
        timed.setCooldownRemaining(12);
        check(
            timed.getCooldownRemaining() == 12 && timed.getOneTimeStatusKey()
                .isEmpty(),
            "Positive cooldown seconds retain the original display path");
        timed.setBqLocked(true);
        verifyStatusPrecedence("en_US", "Sold out", "Locked", onceDisplay, timed);
        verifyStatusPrecedence("zh_CN", "已售罄", "未解锁", onceDisplay, timed);
        timed.setBqLocked(false);
        check(
            "12s".equals(NekoTradeItemDisplayWidget.nativeStatus(timed)),
            "Native row samples the current cooldown value");
        check(
            "2.1G".equals(NekoTradeItemDisplayWidget.compactQuantity(Integer.MAX_VALUE)),
            "Large display counts stay bounded without changing their real quantity");
        System.out.println("TradePageRefreshTest: explicit three-source and existing display checks passed");
    }

    private static void staticCategoryIcons() {
        NekoPageEntry entry = page(-20, "Test");
        entry.setIconItem("appliedenergistics2:tile.BlockDrive");
        check(PresetIconPreparation.eligible(entry) == 0, "ordinary categories need no preparation");
        entry.setSource(NekoPageSource.PRESET);
        int drive = PresetIconPreparation.eligible(entry);
        check(drive != 0, "static built-in AE drive");
        entry.setIconMeta(1);
        check(PresetIconPreparation.eligible(entry) == 0, "untested metadata stays lazy");
        entry.setIconMeta(0);
        entry.setIconNbt("NBT");
        check(PresetIconPreparation.eligible(entry) == 0, "never invoke NBT-dependent rendering early");
        entry.setIconNbt("");
        entry.setPresetBuiltin(false);
        check(PresetIconPreparation.eligible(entry) == 0, "imported definitions do not opt into preparation");
        entry.setPresetBuiltin(true);
        entry.setIconItem("appliedenergistics2:item.ItemMultiPart");
        check(PresetIconPreparation.eligible(entry) == 0, "AE parts may create state, keep them on demand");
        entry.setIconItem("appliedenergistics2:tile.BlockController");
        int controller = PresetIconPreparation.eligible(entry);
        entry.setIconItem("gregtech:gt.blockmachines");
        check(PresetIconPreparation.eligible(entry) == 0, "arbitrary machines are never rendered speculatively");
        entry.setIconMeta(gregtech.api.enums.MetaTileEntityIDs.OUTPUT_BUS_ME.ID);
        int bus = PresetIconPreparation.eligible(entry);
        check(Integer.bitCount(drive | controller | bus) == 3, "exactly three independent static cache entries");
    }

    private static void verifyStatusPrecedence(String locale, String soldOut, String locked,
        NekoTradeItemDisplay redeemed, NekoTradeItemDisplay coolingDown) throws Exception {
        MinecraftTestBootstrap.loadGtitLanguage(locale);
        check(
            soldOut.equals(NekoTradeItemDisplayWidget.nativeStatus(redeemed)),
            locale + " sold-out label takes precedence over a stale ready flag");
        check(
            locked.equals(NekoTradeItemDisplayWidget.nativeStatus(coolingDown)),
            locale + " BQ lock takes precedence over a live cooldown");
    }
}

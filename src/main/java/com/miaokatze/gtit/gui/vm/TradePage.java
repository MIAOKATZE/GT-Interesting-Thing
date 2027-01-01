// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import static com.miaokatze.gtit.gui.vm.NekoVMGuiV2.MAX_TRADES;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.apache.logging.log4j.LogManager;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.GlStateManager;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.layout.Grid;
import com.miaokatze.gtit.client.gui.NekoCoinDisplayV2;
import com.miaokatze.gtit.client.gui.NekoDisplayType;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoMainTabButton;
import com.miaokatze.gtit.client.gui.NekoSearchBar;
import com.miaokatze.gtit.client.gui.NekoSortMode;
import com.miaokatze.gtit.client.gui.NekoSubTabButton;
import com.miaokatze.gtit.client.gui.NekoTradeCardLayout;
import com.miaokatze.gtit.client.gui.NekoTradeGrid;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplay;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplayWidget;
import com.miaokatze.gtit.client.gui.NekoTradeRow;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.client.gui.NekoVolumeControlGui;
import com.miaokatze.gtit.client.gui.NekoWalletMode;
import com.miaokatze.gtit.client.gui.NekoWorkbenchStyle;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.machine.neko.NekoMusicEventHandler;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.gui.vm.edit.ClearPageButton;
import com.miaokatze.gtit.lottery.LotteryClientData;
import com.miaokatze.gtit.mail.MailClientData;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.NekoPageSource;
import com.miaokatze.gtit.trade.preset.TradePresetManager;
import com.miaokatze.gtit.trade.v2.NekoEditNetworkManager;
import com.miaokatze.gtit.trade.v2.NekoMarketWindow;
import com.miaokatze.gtit.trade.v2.NekoTradeCategory;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;
import com.miaokatze.gtit.trade.v2.NekoTradeRegistryV2;
import com.miaokatze.miaoui.core.UiBehaviors;

import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;
import cpw.mods.fml.common.Loader;

/**
 * 贸易主标签页（A01 蓝图 G6 抽取自 NekoVMGuiV2，方法体逐字搬移）
 * <p>
 * 持有页面状态镜像（当前标签/主标签/搜索文本/排序/显示模式）与五个 C2S 通道的自注册、
 * 标签列四件套（主标签列/分类列/sub-tab 列/QoL 列）、贸易内容列（标题/搜索/列表分页/
 * 货币余额行）、分类列表构建与五个分页控制器的接线。三 sub-tab 页壳（签到/抽奖/邮件）
 * 由 {@link #createSubTabColumn(int)} 参数化复用承担（内容页已由 SignInCalendarGui/
 * LotteryGui/MailGui 独立类承担，无独立页壳状态）。
 * <p>
 * <b>双端镜像构建</b>：控制器与页面构建在服务端同样执行（v1.7.17），类内不得有客户端
 * 专属 API 的静态引用；仅客户端分支的构建由宿主 build() 的 isClient 块守卫。
 */
public final class TradePage {

    /** 宿主引用（跨域触点：编辑器/ME 状态/货币显示/交易结果消息/预分配池） */
    private final NekoVMGuiV2 gui;

    // ==================== v1.7.0 主标签常量 ====================

    /** 主标签-贸易（默认） */
    public static final int MAIN_TAB_TRADE = 0;
    /** 主标签-签到 */
    public static final int MAIN_TAB_SIGNIN = 1;
    /** 主标签-抽奖 */
    public static final int MAIN_TAB_LOTTERY = 2;
    /** 主标签-邮件 */
    public static final int MAIN_TAB_MAIL = 3;
    /** 主标签总数 */
    public static final int MAIN_TAB_COUNT = 4;

    // ==================== 同步值字段（页面状态，G6 分域下沉） ====================

    /** 当前标签页 ID（C2S：客户端切换标签时发送到服务端） */
    public static final int SCOPE_DEFAULT = 0;
    public static final int SCOPE_CUSTOM = 1;
    public static final int SCOPE_PRESET = 2;
    private int tradeScope = SCOPE_DEFAULT;
    private final Map<String, NekoPageEntry> presetGroups = new LinkedHashMap<>();
    private final Set<Integer> activeCaravanPages = new HashSet<>();
    private String presetFilter = "";
    private long displayedShift;
    private long displayedCatalog;
    private String departure = "";
    private boolean hasCaravan;
    private NekoNavigationMemory navigationMemory;
    private boolean navigationRestored;
    private boolean navigationEditMode;
    private IntSyncValue tradeScopeSync;
    private BooleanSyncValue canManageCustomSync;

    private IntSyncValue currentTabSync;
    /** v1.7.0 主标签索引（C2S：客户端切换主标签时发送到服务端） */
    private IntSyncValue mainTabSync;
    /** 搜索文本（C2S：客户端输入时发送到服务端） */
    private StringSyncValue searchTextSync;
    /** 排序模式（C2S：0=SMART, 1=ALPHABET） */
    private IntSyncValue sortModeSync;
    /** 显示模式（C2S：0=TILE, 1=LIST） */
    private IntSyncValue displayTypeSync;

    // ==================== UI 状态镜像（客户端+服务端共享） ====================

    /** 当前标签页索引（默认 0=FAVOURITES 分类） */
    private int currentTabId = 0;
    /** 同步使用稳定的标签 ID，避免删除前页后索引指向其他分类。 */
    private int selectedTabId = -1;
    /** 标签同步晚到时保留待恢复 ID，用户显式切换分类后取消。 */
    private Integer pendingTabId;
    private long lastPageRegistryVersion;
    private Flow tradeContent;
    /** 搜索文本 */
    private String searchText = "";
    /** 排序模式：0=SMART, 1=ALPHABET */
    private int sortMode = 0;
    /** 显示模式：0=TILE, 1=LIST */
    private int displayType = 0;
    /** v1.7.0 当前主标签索引（默认 0=贸易） */
    private int mainTabId = MAIN_TAB_TRADE;
    /** 搜索栏组件（客户端） */
    private NekoSearchBar searchBar;
    /** 高亮标签页集合（搜索匹配时高亮对应标签） */
    private final Set<NekoTradeCategory> highlightedTabs = new HashSet<>();
    /** 交易分类列表（决定标签页顺序：FAVOURITES, ALL, ...其他） */
    private final List<NekoTradeCategory> tradeCategories = new ArrayList<>();
    private TradeListPage activeList;

    // ==================== 分页控制器（build 期接线） ====================

    /** 分页控制器（客户端，管理标签页切换） */
    private PagedWidget.Controller tabController;
    /** v1.7.0 主标签分页控制器（客户端，管理贸易/签到/抽奖/邮件切换） */
    private PagedWidget.Controller mainTabController;
    /** v1.7.6 G1 签到「活跃」sub-page 分页控制器 */
    private PagedWidget.Controller signInPageController;
    /** v1.7.6 G1 抽奖池 sub-page 分页控制器 */
    private PagedWidget.Controller lotteryPageController;
    /** v1.7.6 G1 邮件 sub-page 分页控制器 */
    private PagedWidget.Controller mailPageController;
    /** 池标签列预分配按钮上限（池数量超出后不渲染；显隐由 setEnabledIf + collapseDisabledChild 每帧驱动） */
    private static final int MAX_POOL_TABS = com.miaokatze.gtit.lottery.LotteryPool.MAX_POOLS;

    // ==================== v1.7.33 T2/T3（QoL 块左移 + 标签翻页） ====================

    /**
     * QoL 三列两行；新增队伍列在旧四按钮左侧，不移动旧按钮。
     * <p>
     * 几何（各列均为 panel 直接 child，绝对锚点不受 panel.padding(4) 影响，MUI2
     * {@code DimensionSizer.applyMarginAndPaddingToPos} 对 PIXEL 锚点将 padding 归零）：
     * 块宽 44（14+1+14+1+14），left(-75) → x ∈ [-75, -31)；
     * 贸易分类/sub-tab 标签列 left(-29)（TAB_LEFT 标签宽 32）→ x ∈ [-29, +3)，
     * 与块右缘间隙 = -29 - (-31) = 2px，水平完全脱开且 ≥2px。
     * 主标签列 left(-57) → x ∈ [-57, -25)：块 y ∈ [1, 30)、
     * 主列 y ∈ [40, 158)，纵向间隔 10px。
     */
    private static final int QOL_GRID_LEFT = -75;

    /** T3：标签列每页最大标签数（size ≥ 此值才创建翻页行；页内为全局索引 [tabPage*PAGE_SIZE, ...)） */
    public static final int PAGE_SIZE = 6;

    /** T3：标签列起始 y（原 top(40) 为让位 QoL 块 top(1)+高29+间隙10；T2 左移后该约束解除，上移释放 32px） */
    private static final int TAB_COLUMN_TOP = 8;

    /** T3：标签列子项间距（原 2 压缩为 1，配合按钮压扁使 11 槽+翻页行落入面板可视高度） */
    private static final int TAB_COLUMN_CHILD_PADDING = 1;

    /**
     * T3：分类标签按钮高度。
     * <p>
     * TAB_LEFT（{@code NekoGuiTextures#TAB_LEFT}）原生 32x28（PageButton.tab 按纹理定尺寸），
     * 压扁至 25（纹理纵向拉伸 10.7%，4px 边框视觉约 3.6px；图标 16x16 经 Icon.center()
     * 居中后 y ∈ [4.5, 20.5]，仍在按钮内）。依据：PANEL_HEIGHT=320（NekoVMGuiV2:111）、
     * panel 内缘 316——11 槽 × 28 = 308 仅按钮已超 316，放不下为既定事实，压扁是最小可行调整。
     */
    private static final int TAB_BUTTON_HEIGHT = 24;

    /** T3：标签按钮宽度（TAB_LEFT 原生值，不变） */
    private static final int TAB_BUTTON_WIDTH = 88;

    /** T3：翻页按钮边长（与 QoL 14x14 按钮习语一致） */
    private static final int PAGER_BUTTON_SIZE = 14;

    /** T3：当前标签翻页页码（0 起；本页标签为全局索引 [tabPage*PAGE_SIZE, min(tabPage*PAGE_SIZE+PAGE_SIZE, size))） */
    private int tabPage = 0;

    /** T3：翻页最大页码（=(size-1)/PAGE_SIZE，随标签集合数量在每次重建时收敛，参照 restoreSettings 钳制模式） */
    private int maxTabPage = 0;

    /** T3：标签列引用（仅客户端 build 后非 null；翻页后经 ParentWidget 公有 removeAll/child 原位重建子树） */
    private Flow tabColumn;

    public TradePage(NekoVMGuiV2 gui) {
        this.gui = gui;
        loadTradeCategories();
    }

    private void loadTradeCategories() {
        lastPageRegistryVersion = NekoPageRegistry.getVersion();
        tradeCategories.clear();
        tradeCategories.add(NekoTradeCategory.FAVOURITES);
        List<NekoPageEntry> pages = NekoPageRegistry.getAllPages();
        displayedCatalog = NekoTradeDatabase.INSTANCE.getVersion();
        displayedShift = gui == null ? 0 : gui.caravanShift();
        departure = NekoMarketWindow.departure(displayedShift);
        presetGroups.clear();
        activeCaravanPages.clear();
        for (NekoPageEntry page : pages) {
            if (page.getSource() == NekoPageSource.PRESET && !page.getSourcePresetId()
                .isEmpty()) presetGroups.putIfAbsent(page.getSourcePresetId(), page);
        }
        hasCaravan = presetGroups.values()
            .stream()
            .anyMatch(TradePage::caravan);
        if (hasCaravan && tradeScope == SCOPE_PRESET) {
            for (NekoTradeGroup group : NekoTradeDatabase.INSTANCE.getAllTradeGroups()
                .values()) {
                if (group.getMarket() != null && group.getMarket()
                    .inVisit(displayedShift)) activeCaravanPages.add(group.getTabId());
            }
        }
        if (tradeScope == SCOPE_PRESET) {
            NekoPageEntry restored = pendingTabId == null ? null : NekoPageRegistry.getPage(pendingTabId);
            if (restored != null && restored.getSource() == NekoPageSource.PRESET)
                presetFilter = restored.getSourcePresetId();
            if (!presetGroups.containsKey(presetFilter)) presetFilter = "";
        }
        if (pages != null && !pages.isEmpty()) {
            for (NekoPageEntry page : pages) {
                if (visiblePage(page)) tradeCategories.add(NekoTradeCategory.ofTabId(page.getId()));
            }
        } else {
            Set<NekoTradeCategory> usedCategories = new TreeSet<>();
            for (NekoTradeGroup group : NekoTradeDatabase.INSTANCE.getAllTradeGroups()
                .values()) {
                NekoTradeCategory category = group.getCategory();
                if (category != null && !category.isFavourites() && isCategoryVisible(category))
                    usedCategories.add(category);
            }
            tradeCategories.addAll(usedCategories);
        }
    }

    static boolean isPageInScope(NekoPageEntry page, int scope) {
        return page != null && page.getSource() == (scope == SCOPE_PRESET ? NekoPageSource.PRESET
            : scope == SCOPE_CUSTOM ? NekoPageSource.CUSTOM : NekoPageSource.DEFAULT);
    }

    static boolean caravan(NekoPageEntry page) {
        return page != null && page.isPresetBuiltin()
            && ("gtit-caravan-tech".equals(page.getSourcePresetId())
                || "gtit-caravan-world".equals(page.getSourcePresetId()));
    }

    private boolean visiblePage(NekoPageEntry page) {
        return isPageInScope(page, tradeScope)
            && (tradeScope != SCOPE_PRESET || presetFilter.isEmpty() || presetFilter.equals(page.getSourcePresetId()))
            && (!caravan(page) || activeCaravanPages.contains(page.getId()) || gui != null && gui.isEditModeActive());
    }

    public boolean isCategoryVisible(NekoTradeCategory category) {
        return category != null && (category.isFavourites()
            || (NekoPageRegistry.getPage(category.getTabId()) == null ? tradeScope == SCOPE_CUSTOM
                : visiblePage(NekoPageRegistry.getPage(category.getTabId()))));
    }

    private boolean isCustomEmpty() {
        return tradeScope == SCOPE_CUSTOM && tradeCategories.size() == 1;
    }

    private void selectTradeScope(int scope) {
        mainTabController.setPage(MAIN_TAB_TRADE);
        mainTabId = MAIN_TAB_TRADE;
        if (mainTabSync != null) mainTabSync.setValue(MAIN_TAB_TRADE);
        if (tradeScope == scope) {
            rememberNavigation();
            return;
        }
        gui.onTradeSelected(null);
        tradeScope = scope;
        if (tradeScopeSync != null) tradeScopeSync.setValue(scope);
        lastPageRegistryVersion = -1;
        currentTabId = 0;
        selectedTabId = navigationMemory.selection(navigationEditMode).tabIds[scope];
        pendingTabId = selectedTabId;
        tabPage = 0;
        refreshPagesIfChanged();
        tabController.setPage(currentTabId);
        rememberNavigation();
    }

    private void openGroup(NekoPageEntry group) {
        selectMainTab(MAIN_TAB_TRADE);
        gui.onTradeSelected(null);
        if (searchBar != null && !searchText.isEmpty()) {
            searchBar.setText("");
            searchTextSync.setValue("");
        }
        tradeScope = SCOPE_PRESET;
        presetFilter = group.getSourcePresetId();
        if (tradeScopeSync != null) tradeScopeSync.setValue(tradeScope);
        pendingTabId = group.getId();
        currentTabId = 1;
        tabPage = 0;
        lastPageRegistryVersion = -1;
        refreshPagesIfChanged();
        tabController.setPage(currentTabId);
        gui.tradePanel()
            .setForceRefresh();
        rememberNavigation();
    }

    private void chooseGroup(boolean caravansOnly) {
        List<NekoPageEntry> choices = new ArrayList<>();
        for (NekoPageEntry group : presetGroups.values()) if (!caravansOnly || caravan(group)) choices.add(group);
        if (choices.isEmpty()) return;
        if (choices.size() == 1) {
            openGroup(choices.get(0));
            return;
        }
        IPanelHandler.simple(gui.tradePanel(), (parent, player) -> {
            ModularPanel dialog = new Dialog<>("gtit_vending_groups", null).setDisablePanelsBelow(true)
                .setCloseOnOutOfBoundsClick(true)
                .size(248, 220)
                .background(NekoVendingTheme.PANEL);
            dialog.child(
                IKey.str(caravansOnly ? "选择商队" : "选择贸易预设")
                    .asWidget()
                    .color(NekoVendingTheme.INK)
                    .shadow(false)
                    .pos(10, 7)
                    .size(168, 16)
                    .alignment(Alignment.CenterLeft));
            dialog.child(
                NekoVendingTheme.button(() -> "关闭", dialog::closeIfOpen)
                    .pos(194, 5)
                    .size(46, 18));
            ListWidget<IWidget, ?> list = new ListWidget<>().pos(8, 28)
                .size(232, 184);
            for (NekoPageEntry page : choices) {
                ItemStack icon = presetIcon(page);
                String name = page.getSourcePresetName();
                list.child(NekoVendingTheme.button(() -> "", () -> {
                    dialog.closeIfOpen();
                    openGroup(page);
                }, () -> tradeScope == SCOPE_PRESET && presetFilter.equals(page.getSourcePresetId()), () -> true)
                    .name("vending_preset_" + page.getSourcePresetId())
                    .size(221, 24)
                    .marginBottom(2)
                    .overlay((context, x, y, width, height, theme) -> {
                        if (icon != null)
                            GuiDraw.drawItem(icon, x + 4, y + 4, 16, 16, (int) context.getCurrentDrawingZ());
                        UiBehaviors.drawFittedSingleLine(
                            name,
                            x + 25,
                            y,
                            width - 31,
                            height,
                            NekoVendingTheme.INK,
                            !GtitUiSkin.INK.light,
                            Alignment.CenterLeft);
                    }));
            }
            dialog.child(list);
            NekoWorkbenchStyle.style(dialog);
            return dialog;
        }, true)
            .openPanel();
    }

    private static ItemStack presetIcon(NekoPageEntry page) {
        TradePresetManager.Icon icon = new TradePresetManager.Icon();
        icon.item = page.getSourcePresetIconItem();
        icon.meta = page.getSourcePresetIconMeta();
        icon.nbtBase64 = page.getSourcePresetIconNbt();
        ItemStack stack = icon.toStack();
        return stack == null ? StatusCodec.getCategoryIcon(NekoTradeCategory.ofTabId(page.getId())) : stack;
    }

    /**
     * 注册页面状态通道（A01 蓝图 G6 分域下沉，注册体逐字搬移；原注册位顺序不变）
     *
     * @param syncManager 面板同步管理器
     * @param playerId    玩家 UUID（与宿主同源）
     */
    public void registerSyncValues(PanelSyncManager syncManager, UUID playerId) {
        if (syncManager.isClient()) {
            navigationMemory = new NekoNavigationMemory(
                Loader.instance()
                    .getConfigDir()
                    .toPath()
                    .resolve("gtit_navigation.properties"));
            try {
                navigationMemory.load();
            } catch (IOException e) {
                LogManager.getLogger("GTIT")
                    .error("[NekoNavigation] 无法读取导航偏好，使用默认位置", e);
            }
            tradeScope = navigationMemory.browsing.scope;
            mainTabId = navigationMemory.browsing.mainTab;
            pendingTabId = navigationMemory.browsing.tabIds[tradeScope];
            loadTradeCategories();
            updateSelectedCategory();
            tabPage = currentTabId / PAGE_SIZE;
        }
        // 导航偏好由客户端持有；服务端首包的默认值不能覆盖本地恢复结果。
        // 三个通道仍将当前浏览位置同步给服务端，保留原有业务判断所需的镜像。
        tradeScopeSync = new IntSyncValue(
            () -> tradeScope,
            value -> {
                if (!syncManager.isClient())
                    tradeScope = value == SCOPE_CUSTOM || value == SCOPE_PRESET ? value : SCOPE_DEFAULT;
            }).allowC2S();
        syncManager.syncValue("nekoV2TradeScope", tradeScopeSync);
        canManageCustomSync = new BooleanSyncValue(() -> !syncManager.isClient() && gui.canManageTradeContent());
        syncManager.syncValue("nekoV2CustomHelp", canManageCustomSync);

        currentTabSync = new IntSyncValue(
            () -> selectedTabId,
            val -> { if (!syncManager.isClient()) selectedTabId = val; });
        currentTabSync.allowC2S();
        syncManager.syncValue("nekoV2CurrentTab", currentTabSync);

        // --- v1.7.0 主标签索引（C2S）---
        mainTabSync = new IntSyncValue(() -> mainTabId, val -> { if (!syncManager.isClient()) mainTabId = val; });
        mainTabSync.allowC2S();
        syncManager.syncValue("nekoV2MainTab", mainTabSync);

        // --- 搜索文本（C2S）---
        searchTextSync = new StringSyncValue(() -> searchText, val -> { searchText = val == null ? "" : val; });
        searchTextSync.allowC2S();
        syncManager.syncValue("nekoV2SearchText", searchTextSync);

        // --- 排序模式（C2S：0=SMART, 1=ALPHABET）---
        sortModeSync = new IntSyncValue(() -> sortMode, val -> { sortMode = val; });
        sortModeSync.allowC2S();
        syncManager.syncValue("nekoV2SortMode", sortModeSync);

        // --- 显示模式（C2S：0=TILE, 1=LIST）---
        displayTypeSync = new IntSyncValue(() -> displayType, val -> {
            if (displayType == val) return;
            displayType = val;
            if (activeList != null) activeList.bindSnapshot();
        });
        displayTypeSync.allowC2S();
        syncManager.syncValue("nekoV2DisplayType", displayTypeSync);

    }

    /**
     * build 期创建五个分页控制器（宿主 build() 在原控制器创建位点调用；双端）
     */
    public void createControllers() {
        tabController = new PagedWidget.Controller();
        // v1.7.0 主标签控制器（贸易/签到/抽奖/邮件）
        mainTabController = new PagedWidget.Controller();
        // v1.7.6 G1 三页 sub-page 控制器（v1.7.17 改为双端创建；G1 阶段不绑定 PagedWidget，
        // 标签按钮靠 NekoSubTabButton 防崩守卫兜底，G2 建对应页面后绑定接管）
        signInPageController = new PagedWidget.Controller();
        lotteryPageController = new PagedWidget.Controller();
        mailPageController = new PagedWidget.Controller();
    }

    /** 主标签控制器（宿主 createMainContentPagedWidget 消费） */
    public PagedWidget.Controller getMainTabController() {
        return mainTabController;
    }

    void selectMainTab(int index) {
        mainTabController.setPage(index);
        mainTabId = index;
        if (mainTabSync != null) mainTabSync.setValue(index);
        rememberNavigation();
    }

    /** 签到 sub-page 控制器（宿主 createMainContentPagedWidget 消费） */
    public PagedWidget.Controller getSignInPageController() {
        return signInPageController;
    }

    /** 抽奖 sub-page 控制器（宿主 createMainContentPagedWidget 消费） */
    public PagedWidget.Controller getLotteryPageController() {
        return lotteryPageController;
    }

    /** 邮件 sub-page 控制器（宿主 createMainContentPagedWidget 消费） */
    public PagedWidget.Controller getMailPageController() {
        return mailPageController;
    }

    /** 交易分类按标签顺序排列。 */
    public List<NekoTradeCategory> getTradeCategories() {
        return tradeCategories;
    }

    void bindActiveTrades(Map<NekoTradeCategory, List<NekoTradeItemDisplay>> trades) {
        if (activeList != null) activeList.bind(trades.getOrDefault(activeList.category, Collections.emptyList()));
    }

    /** 搜索文本（宿主 PanelCallback 委托） */
    public String getSearchText() {
        return searchText;
    }

    /** 搜索栏焦点（宿主 PanelCallback 委托） */
    public boolean isSearchBarFocused() {
        return searchBar != null && searchBar.isFocused();
    }

    /** 显示模式（宿主 PanelCallback 委托） */
    public NekoDisplayType getDisplayType() {
        return displayType == 0 ? NekoDisplayType.TILE : NekoDisplayType.LIST;
    }

    /** 排序模式（宿主 PanelCallback 委托） */
    public NekoSortMode getSortMode() {
        return sortMode == 0 ? NekoSortMode.SMART : NekoSortMode.ALPHABET;
    }

    /** 当前激活分类（宿主 PanelCallback 委托，方法体逐字搬移） */
    public NekoTradeCategory getActiveCategory() {
        return NekoTradeCategory.ofTabId(selectedTabId);
    }

    /** 恢复客户端浏览位置；编辑导航独立保留在当前窗口中。 */
    public void restoreSettings() {
        navigationEditMode = gui.isEditModeActive();
        restoreNavigation();
        // 恢复搜索文本
        if (searchBar != null && !searchText.isEmpty()) {
            searchBar.setText(searchText);
        }

    }

    /** 编辑状态可能晚于 onOpen 同步到达，切换时各自恢复原位置。 */
    public boolean updateNavigationMode() {
        boolean editing = gui.isEditModeActive();
        if (!navigationRestored) return false;
        if (navigationEditMode != editing) {
            navigationEditMode = editing;
            restoreNavigation();
            return true;
        }
        return restoreLotterySelection();
    }

    private void restoreNavigation() {
        navigationRestored = false;
        NekoNavigationMemory.Selection selection = navigationMemory.selection(navigationEditMode);
        tradeScope = selection.scope;
        selectedTabId = selection.tabIds[tradeScope];
        pendingTabId = selectedTabId;
        currentTabId = 0;
        tabPage = 0;
        if (tradeScopeSync != null) tradeScopeSync.setValue(tradeScope);
        lastPageRegistryVersion = -1;
        refreshPagesIfChanged();
        tabController.setPage(currentTabId);
        tabPage = currentTabId / PAGE_SIZE;
        rebuildTabColumnChildren();
        mainTabId = selection.mainTab;
        restoreBusinessTabs();
        mainTabController.setPage(mainTabId);
        if (mainTabSync != null) mainTabSync.setValue(mainTabId);
        MailClientData.setListPage(0);
        restoreLotterySelection();
        navigationRestored = true;
    }

    /** A nested controller is valid only after its page has been mounted. */
    void restoreBusinessTabs() {
        NekoNavigationMemory.Selection selection = navigationMemory.selection(navigationEditMode);
        if (signInPageController.isInitialised()) signInPageController.setPage(selection.signInTab);
        if (mailPageController.isInitialised()) mailPageController.setPage(selection.mailTab);
    }

    /** 池数据可晚于开窗到达；按 ID 恢复，不按列表位置选择其他池。 */
    private boolean restoreLotterySelection() {
        NekoNavigationMemory.Selection selection = navigationMemory.selection(navigationEditMode);
        List<LotteryClientData.PoolSummary> pools = LotteryClientData.getPools();
        if (pools.isEmpty()) return false;
        if (selection.poolId.isEmpty()) selection.poolId = pools.get(0).id;
        String poolId = LotteryClientData.getPool(selection.poolId) == null ? pools.get(0).id : selection.poolId;
        if (poolId.equals(LotteryClientData.getSelectedPoolId())) return false;
        LotteryClientData.setSelectedPoolId(poolId);
        return true;
    }

    private void rememberNavigation() {
        if (!navigationRestored) return;
        rememberNavigation(navigationMemory.selection(navigationEditMode).poolId);
    }

    private void rememberNavigation(String poolId) {
        if (!navigationRestored || !gui.isClient() || navigationEditMode != gui.isEditModeActive()) return;
        NekoNavigationMemory.Selection selection = navigationMemory.selection(navigationEditMode);
        try {
            navigationMemory.remember(
                navigationEditMode,
                mainTabId,
                tradeScope,
                pendingTabId == null ? selectedTabId : pendingTabId,
                signInPageController.isInitialised() ? signInPageController.getActivePageIndex() : selection.signInTab,
                mailPageController.isInitialised() ? mailPageController.getActivePageIndex() : selection.mailTab,
                poolId);
        } catch (IOException e) {
            LogManager.getLogger("GTIT")
                .error("[NekoNavigation] 导航偏好保存失败，本次窗口仍保留所选位置", e);
        }
    }

    /** 客户端 tick 检测注册表变化，保留稳定 tabId 并原位更新非同步子树。 */
    public boolean refreshPagesIfChanged() {
        if (tradeContent == null || lastPageRegistryVersion == NekoPageRegistry.getVersion()
            && displayedCatalog == NekoTradeDatabase.INSTANCE.getVersion()
            && displayedShift == gui.caravanShift()) return false;
        boolean selectedWasVisible = tabPage == currentTabId / PAGE_SIZE;
        List<NekoTradeCategory> previous = new ArrayList<>(tradeCategories);
        loadTradeCategories();
        updateSelectedCategory();
        if (!previous.equals(tradeCategories)) {
            // removeAll 会 dispose 整棵旧树，已销毁的内容 Widget 不可重复挂载。
            activeList = null;
            tradeContent.removeAll();
            gui.resetTradeWidgets();
            tradeContent.child(createTradePagedWidget());
            tradeContent.scheduleResize();
        }
        if (currentTabSync != null) currentTabSync.setValue(selectedTabId);
        tabPage = resolveTabPage(tabPage, currentTabId, tradeCategories.size(), selectedWasVisible);
        rebuildTabColumnChildren();
        return true;
    }

    private void updateSelectedCategory() {
        NekoTradeCategory selected = pendingTabId == null ? getActiveCategory()
            : NekoTradeCategory.ofTabId(pendingTabId);
        currentTabId = resolveSelectedIndex(tradeCategories, selected, currentTabId);
        if (tradeScope == SCOPE_PRESET && caravan(presetGroups.get(presetFilter))
            && !tradeCategories.contains(selected)
            && tradeCategories.size() > 1) {
            currentTabId = 1;
            pendingTabId = null;
        }
        selectedTabId = tradeCategories.get(currentTabId)
            .getTabId();
        if (tradeCategories.contains(selected)) pendingTabId = null;
    }

    static int resolveSelectedIndex(List<NekoTradeCategory> categories, NekoTradeCategory selected, int oldIndex) {
        int selectedIndex = categories.indexOf(selected);
        return selectedIndex >= 0 ? selectedIndex : Math.max(0, Math.min(oldIndex, categories.size() - 1));
    }

    static int resolveTabPage(int oldPage, int selectedIndex, int count, boolean selectedWasVisible) {
        return selectedWasVisible ? selectedIndex / PAGE_SIZE : Math.max(0, Math.min(oldPage, (count - 1) / PAGE_SIZE));
    }

    // ==================== UI 组件创建 ====================

    /**
     * v1.7.0 创建主标签列（贸易/签到/抽奖/邮件）
     * <p>
     * 位于贸易分类标签列的更左边（left(-57)，贸易分类列在 left(-29)），
     * 使用 {@link NekoMainTabButton} + {@link #mainTabController} 切换主内容面板。
     * <p>
     * 切换主标签时同时通过 {@link #mainTabSync} 同步到服务端，
     * 便于服务端感知当前玩家查看的主标签（后续用于编辑模式权限控制）。
     *
     * @return 主标签列 Widget
     */
    public IWidget createMainTabColumn() {
        Flow rail = Flow.row()
            .childPadding(4);
        String[] names = { "trade", "signin", "lottery", "mail" };
        IDrawable[] icons = { NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.NEKO_ID), NekoGuiTextures.MAIN_TAB_SIGNIN,
            NekoGuiTextures.MAIN_TAB_LOTTERY, NekoGuiTextures.MAIN_TAB_MAIL };
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            rail.child(
                NekoVendingTheme
                    .button(
                        () -> vendingText(names[index]),
                        () -> selectMainTab(index),
                        () -> mainTabController.getActivePageIndex() == index,
                        () -> true)
                    .size(54, 24)
                    .overlay((context, x, y, width, height, theme) -> {
                        Surface face = mainTabController.getActivePageIndex() == index ? Surface.TAB_ACTIVE
                            : Surface.TAB_INACTIVE;
                        GtitUiSkin.surface(face)
                            .draw(context, x, y, width, height, theme);
                        String label = vendingText(names[index]);
                        int gap = 3;
                        int iconSize = index == MAIN_TAB_TRADE ? 20 : 16;
                        int labelWidth = Math.min(
                            width - iconSize - gap - 6,
                            TextRenderer.getFontRenderer()
                                .getStringWidth(label));
                        int inset = (width - iconSize - gap - labelWidth) / 2;
                        int iconX = x + inset, iconY = y + (height - iconSize) / 2;
                        icons[index].draw(context, iconX, iconY, iconSize, iconSize, theme);
                        if (index == MAIN_TAB_TRADE) {
                            NekoGuiTextures.TRADE_ARROWS.draw(context, iconX + 13, iconY + 13, 7, 6, theme);
                        }
                        UiBehaviors.drawFittedSingleLine(
                            label,
                            x + inset + iconSize + gap,
                            y,
                            width - inset - iconSize - gap - 3,
                            height,
                            GtitUiSkin.INK.textPrimary,
                            false,
                            Alignment.CenterLeft,
                            false);
                    }));
        }
        return gui.place(rail, () -> gui.vendingLayout().mainRail)
            .excludeAreaInRecipeViewer();
    }

    /**
     * 创建左侧标签列
     * <p>
     * 为交易分类创建 {@link NekoSubTabButton} 标签按钮，使用物品图标作为标签页标识。
     * <p>
     * v1.7.7 G2③：仅在主标签为贸易时显示（{@link #mainTabController} 当前页 == {@link #MAIN_TAB_TRADE}）。
     * <p>
     * v1.7.33 T3 标签翻页：本列每次只为本页标签 [tabPage*{@link #PAGE_SIZE},
     * min(tabPage*PAGE_SIZE+PAGE_SIZE, size)) 创建按钮（全局索引传 {@link NekoSubTabButton}，
     * tabController 使用索引，导航偏好与 currentTabSync 使用稳定 tabId）；tradeCategories.size() ≥ {@link #PAGE_SIZE}
     * 时在第 11 槽正下方固定一行 ◀/▶ 翻页行（短页以透明占位保持行位固定）。
     * build 与翻页共用 {@link #rebuildTabColumnChildren()} 同一条子树填充路径
     * （翻页重建走 MUI2 ParentWidget 公有 removeAll/child + late initialise 官方路径；
     * 既有 setForceRefresh→updateGui 仅刷新交易显示数据、不重建 widget 树，故不可复用）。
     * <p>
     * 几何（T3 配套，使每页 11 槽 + 翻页行落入面板 320 可视高度）：top 40→{@link #TAB_COLUMN_TOP}
     * （QoL 块已按 T2 左移出本列 x 带，原让位空间释放）、childPadding 2→{@link #TAB_COLUMN_CHILD_PADDING}、
     * 标签按钮 32x28→32x{@link #TAB_BUTTON_HEIGHT}；
     * 11 槽 + 翻页行底缘 = 8 + 11×25 + 10×1 + 1 + 14 = 308 ≤ 316（内缘）。
     *
     * @return 标签列 Widget
     */
    public IWidget createTabColumn() {
        ParentWidget<?> root = new ParentWidget<>().background(NekoVendingTheme.PANEL);
        root.child(
            NekoVendingTheme
                .button(
                    () -> "商队",
                    () -> chooseGroup(true),
                    () -> tradeScope == SCOPE_PRESET && caravan(presetGroups.get(presetFilter)),
                    () -> hasCaravan)
                .name("vending_scope_caravan")
                .pos(48, 3)
                .size(43, 17)
                .tooltipBuilder(t -> {
                    NekoVendingTheme.tooltip(t);
                    t.addLine(hasCaravan ? "本班商队 " + departure + " 离开（北京时间）" : "未启用商队预设");
                }));
        int[] scopes = { SCOPE_DEFAULT, SCOPE_PRESET, SCOPE_CUSTOM };
        String[] names = { "built_in", "presets", "custom" };
        for (int i = 0; i < scopes.length; i++) {
            final int scope = scopes[i];
            final String name = names[i];
            root.child(NekoVendingTheme.button(() -> vendingText(name), () -> {
                if (scope == SCOPE_PRESET && !presetGroups.isEmpty()) chooseGroup(false);
                else selectTradeScope(scope);
            },
                () -> tradeScope == scope && (scope != SCOPE_PRESET || !caravan(presetGroups.get(presetFilter))),
                () -> true)
                .name("vending_scope_" + name)
                .pos(i == 2 ? 48 : 3, i == 0 ? 3 : 22)
                .size(43, 17));
        }
        tabColumn = Flow.column()
            .pos(3, 42)
            .width(TAB_BUTTON_WIDTH)
            .coverChildrenHeight()
            .childPadding(TAB_COLUMN_CHILD_PADDING);
        root.child(tabColumn);
        rebuildTabColumnChildren();
        tabColumn.collapseDisabledChild(true);
        root.setEnabledIf(w -> mainTabController != null && mainTabController.getActivePageIndex() == MAIN_TAB_TRADE);
        return gui.place(root, () -> gui.vendingLayout().categories)
            .excludeAreaInRecipeViewer();
    }

    /**
     * v1.7.33 T3：填充/重建标签列子树（build 与翻页共用的唯一填充路径）
     * <p>
     * 顺序：本页标签按钮 → 短页透明占位 → 翻页行（size ≥ PAGE_SIZE 时）→「新建 page」按钮（编辑模式）。
     * 入口先按标签集合数量收敛页码（maxTabPage=(size-1)/PAGE_SIZE，tabPage=Math.min(tabPage, maxTabPage)，
     * 参照 {@link #restoreSettings()} 的钳制恢复模式），故标签集合数量变化后重建总是落在合法页。
     * <p>
     * 仅客户端调用：tabColumn 由 {@link #createTabColumn()} 在 isClient 块内赋值，服务端为 null 直接返回；
     * 本列按钮均为非 ISynced 客户端 Widget，运行时增删不影响双端 auto_sync ID 分配。
     */
    private void rebuildTabColumnChildren() {
        Flow column = this.tabColumn;
        if (column == null) return;

        // 标签集合数量变化时收敛页码（参照 restoreSettings 钳制模式）：maxTabPage=(size-1)/PAGE_SIZE
        int size = tradeCategories.size();
        this.maxTabPage = size > 0 ? (size - 1) / PAGE_SIZE : 0;
        if (this.tabPage > this.maxTabPage) this.tabPage = this.maxTabPage;
        if (this.tabPage < 0) this.tabPage = 0;

        // 翻页重建：清空旧子树（MUI2 ParentWidget 公有 API；dispose 后全部新建，无复用悬空引用）
        column.removeAll();

        // 仅为本页标签创建按钮：全局索引 [tabPage*PAGE_SIZE, min(tabPage*PAGE_SIZE+PAGE_SIZE, size))
        int start = tabPage * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, size);
        for (int i = start; i < end; i++) {
            if (isCustomEmpty()) break;
            final int index = i;
            NekoTradeCategory category = tradeCategories.get(i);
            ItemStack icon = StatusCodec.getCategoryIcon(category);
            String name = StatusCodec.getCategoryName(category);
            NekoPageEntry page = NekoPageRegistry.getPage(category.getTabId());

            // v1.7.6 G3④：匿名子类包一层点击拦截——编辑模式下 Shift+点击 page 标签
            // 打开 page 编辑面板（不切页、不更新导航偏好）；普通点击维持原切页逻辑。
            // 收藏（tabId=-1）/未知（tabId=0）为虚拟分类，无对应 page 条目，不拦截。
            ButtonWidget<?> tabButton = NekoVendingTheme.button(() -> name, () -> {
                if (gui.isEditModeActive() && Interactable.hasShiftDown() && page != null && page.canCreateTrade())
                    gui.pageEditor.beginEdit(category.getTabId());
                else {
                    pendingTabId = null;
                    tabController.setPage(index);
                    rememberNavigation();
                }
            }, () -> tabController.getActivePageIndex() == index, () -> true)
                .size(TAB_BUTTON_WIDTH, TAB_BUTTON_HEIGHT);
            tabButton.overlay((context, x, y, width, height, theme) -> {
                if (icon != null) GuiDraw.drawItem(icon, x + 4, y + 4, 16, 16, (int) context.getCurrentDrawingZ());
                UiBehaviors.drawFittedSingleLine(
                    name,
                    x + 24,
                    y,
                    width - 28,
                    height,
                    NekoVendingTheme.INK,
                    !GtitUiSkin.INK.light,
                    Alignment.CenterLeft);
                if (highlightedTabs.contains(category)) GuiDraw.drawRect(x, y, 2, height, 0xffeacc7a);
            });
            tabButton.tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(name);
                if (page != null && !page.getSourcePresetId()
                    .isEmpty()) {
                    t.addLine(IKey.lang("gtit.vending.ui.page_source", page.getSourcePresetName()));
                    t.addLine(IKey.lang("gtit.vending.ui.page_id", page.getSource(), page.getId()));
                }
                if (gui.isEditModeActive() && page != null && page.canCreateTrade())
                    t.addLine(IKey.lang("gtit.vending.ui.edit_tab_hint"));
            })
                .tooltipAutoUpdate(true);
            column.child(tabButton);
        }

        // v1.7.33 T3：翻页行——仅 size >= PAGE_SIZE 时创建（=PAGE_SIZE 时按钮可见但点击原地不动，
        // size < PAGE_SIZE 完全不创建），固定在第 11 槽正下方；短页（末页不足 11 槽）以透明占位
        // 撑住行位，使翻页行不随页内容浮动。
        if (size >= PAGE_SIZE) {
            int filledSpan = (end - start) * TAB_BUTTON_HEIGHT
                + Math.max(end - start - 1, 0) * TAB_COLUMN_CHILD_PADDING;
            // 扣除补位块与翻页行之间的一个 childPadding：该间距在满页由第 11 槽后的列间距承担，
            // 短页若不扣则翻页行整体比满页低 1px（如末页 1 项时 295 vs 满页 294）
            int spacer = PAGE_SIZE * TAB_BUTTON_HEIGHT + (PAGE_SIZE - 1) * TAB_COLUMN_CHILD_PADDING
                - TAB_COLUMN_CHILD_PADDING
                - filledSpan;
            if (spacer > 0) {
                column.child(
                    Flow.row()
                        .height(spacer));
            }
            Flow pagerRow = Flow.row()
                .coverChildren()
                .childPadding(2);
            pagerRow.child(createPagerButton("<", -1));
            pagerRow.child(createPagerButton(">", 1));
            column.child(pagerRow);
        }

        // v1.7.6 G3④：「新建 page」按钮——仅编辑模式显示（列尾），点击打开空白 page 编辑面板。
        // 复用 NekoSubTabButton 的 externalMode（永不选中、点击走 onSelected 不切页），
        // index 取列尾位置（externalMode 下不参与切页，仅作标识）。
        // v1.7.33 T3：归入本重建路径（翻页 removeAll 后原位重建），按钮高度与标签槽一致。
        NekoSubTabButton newPageButton = new NekoSubTabButton(
            tradeCategories.size(),
            tabController,
            IKey.str(EnumChatFormatting.GOLD + "+"));
        newPageButton.tab(NekoGuiTextures.TAB_LEFT, -1);
        newPageButton.size(TAB_BUTTON_WIDTH, TAB_BUTTON_HEIGHT);
        styleNativeSubTab(newPageButton, IKey.str("+"), () -> NekoVendingTheme.text("new_tab"));
        newPageButton.externalMode(() -> false);
        newPageButton.onSelected(gui.pageEditor::beginNew);
        newPageButton.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.lang("gtit.vending.ui.new_tab"));
            t.addLine(
                IKey.lang("gtit.vending.ui.new_tab_hint")
                    .style(IKey.GRAY));
        });
        newPageButton.setEnabledIf(w -> gui.isEditModeActive() && tradeScope == SCOPE_CUSTOM);
        column.child(newPageButton);

        // 子树变更后调度重排（MUI2 官方 late-add 路径：child(...) 内部已 late-initialise，
        // scheduleResize 确保本列 coverChildren 尺寸与子项布局下帧重算）
        column.scheduleResize();
    }

    /**
     * v1.7.33 T3：创建 ◀/▶ 翻页按钮（14x14，仓内「&lt; / &gt;」文案习语，同祝福预设编辑器目标切换行；
     * 构造习语同 QoL 音量按钮 :608-626 ButtonWidget.size(14).overlay(...).onMouseTapped(...)）。
     * <p>
     * 点击 tabPage±1 后钳制 [0, maxTabPage]：到头（含 maxTabPage=0，即 size==PAGE_SIZE 时）
     * 点击原地不动、绝不循环；翻页成功经 {@link #rebuildTabColumnChildren()} 重建标签列。
     * 未用 NekoSubTabButton：其 .tab(TAB_LEFT) 恒定 32x28（翻页行需 ≤14 高）且携带
     * 不必要的 Controller 语义，ButtonWidget 更贴合纯动作按钮。
     *
     * @param label 按钮文案（"&lt;" 上一页 / "&gt;" 下一页）
     * @param step  翻页步进（-1 / +1）
     * @return 翻页按钮 Widget
     */
    private ButtonWidget<?> createPagerButton(String label, final int step) {
        ButtonWidget<?> button = new ButtonWidget<>().size(PAGER_BUTTON_SIZE, PAGER_BUTTON_SIZE)
            .background(NekoVendingTheme.BUTTON)
            .hoverBackground(NekoVendingTheme.HOVER)
            .overlay(
                IKey.str(label)
                    .color(NekoVendingTheme.INK))
            .onMouseTapped(mouse -> {
                flipTabPage(step);
                return true;
            })
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(IKey.lang(step < 0 ? "gtit.gui.teams.previous" : "gtit.gui.teams.next"));
                t.addLine(IKey.dynamic(() -> {
                    if (step < 0 && tabPage <= 0) return EnumChatFormatting.GRAY + NekoVendingTheme.text("first_page");
                    if (step > 0 && tabPage >= maxTabPage)
                        return EnumChatFormatting.GRAY + NekoVendingTheme.text("last_page");
                    return EnumChatFormatting.GRAY + NekoVendingTheme.text("page_number", tabPage + 1, maxTabPage + 1);
                }));
            });
        button.tooltipAutoUpdate(true);
        return button;
    }

    /**
     * v1.7.33 T3：翻页 tabPage±1，钳制 [0, maxTabPage]；越界（到头）直接无操作，绝不循环；
     * 页码变化后经 {@link #rebuildTabColumnChildren()} 原位重建标签列（复用 build 同一填充路径）。
     *
     * @param step 翻页步进（-1 上一页 / +1 下一页）
     */
    private void flipTabPage(int step) {
        if (tabColumn == null) return;
        int next = tabPage + step;
        if (next < 0 || next > maxTabPage) return; // 到头不动、绝不循环（含 size==PAGE_SIZE 时 maxTabPage=0）
        tabPage = next;
        rebuildTabColumnChildren();
    }

    /**
     * v1.7.6 G1 创建指定主标签页的 sub-page 标签列（签到/抽奖/邮件）
     * <p>
     * 与贸易分类列 {@link #createTabColumn()} 同位（left(-29)；v1.7.33 T3 后分类列上移至
     * top(8)/childPadding(1)，本列维持 top(40)/childPadding(2) 原样），
     * 通过 {@code setEnabledIf} 按主标签互斥显示，不与贸易分类列/QoL 列叠放。
     * <p>
     * 按钮内容（v1.7.6）：
     * <ul>
     * <li>签到「活跃」4 按钮：每月签到/连续签到/每日在线/纪念日</li>
     * <li>邮件 5 按钮：全部/系统/玩家/管理员/写邮件</li>
     * <li>抽奖（G2①）：动态池按钮列——预分配 {@link #MAX_POOL_TABS} 个按钮，数据源
     * {@link LotteryClientData#getPools()} 每帧驱动图标/显隐（池自配图标优先，缺省按货币回退币图标），
     * 外部模式点击写 {@code selectedPoolId}（抽奖页单页动态读选中池）；编辑模式 Shift+点击开池编辑面板，
     * 列尾「+」按钮（仅编辑模式）开新建池面板；抽奖页顶部旧双池切换按钮行已随 G2① 移除</li>
     * </ul>
     * 按钮统一使用 {@link NekoSubTabButton}——G1 阶段三个 sub-page Controller 尚未绑定 PagedWidget，
     * 按钮内置防崩守卫（未绑定时点击直接忽略），G2 建对应 PagedWidget 页面后自动接管切换。
     * <p>
     * 双端安全：纯按钮无槽位，仅客户端创建（与 createTabColumn 一致）。
     *
     * @param mainTab 主标签索引（{@link #MAIN_TAB_SIGNIN}/{@link #MAIN_TAB_LOTTERY}/{@link #MAIN_TAB_MAIL}）
     * @return sub-page 标签列 Widget
     */
    private static void styleNativeSubTab(NekoSubTabButton button,
        com.cleanroommc.modularui.api.drawable.IDrawable icon, java.util.function.Supplier<String> label) {
        button.background(true, NekoVendingTheme.PRESSED)
            .background(false, NekoVendingTheme.BUTTON);
        button.hoverBackground(NekoVendingTheme.face(button::isActive, () -> true, true));
        button.size(TAB_BUTTON_WIDTH, TAB_BUTTON_HEIGHT)
            .overlay((context, x, y, width, height, theme) -> {
                icon.draw(context, x + 4, y + 4, 16, 16, theme);
                String text = NekoTradeItemDisplayWidget.fit(label.get(), width - 26, .8f);
                UiBehaviors.drawFittedSingleLine(
                    text,
                    x + 24,
                    y,
                    width - 27,
                    height,
                    NekoVendingTheme.INK,
                    false,
                    Alignment.CenterLeft,
                    false);
            });
    }

    public IWidget createSubTabColumn(final int mainTab) {
        ListWidget<IWidget, ?> subTabColumn = new ListWidget<>().padding(3)
            .background(NekoVendingTheme.PANEL);

        if (mainTab == MAIN_TAB_LOTTERY) {
            // --- 抽奖页：动态池按钮列（v1.7.6 G2①，每池一按钮）---
            // 预分配 MAX_POOL_TABS 个按钮：图标/选中态/显隐全部每帧动态求值（数据源
            // LotteryClientData.getPools()），池同步包晚于 GUI 打开到达时按钮随缓存更新自动出现，
            // 解决 G1 过渡态「列在 build 时一次性生成、同步晚到则空列」的问题。
            // 隐藏按钮由列尾 collapseDisabledChild 压缩占位；纯按钮无槽位，setEnabledIf 只挡绘制足够。
            IDrawable coin = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.NEKO_ID);
            IDrawable shimmer = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID);
            for (int i = 0; i < MAX_POOL_TABS; i++) {
                final int index = i;
                // 图标动态求值：池自配图标（iconItem）优先 → 缺省按池货币回退币图标
                DynamicDrawable icon = new DynamicDrawable(() -> {
                    LotteryClientData.PoolSummary pool = poolAt(index);
                    if (pool != null) {
                        ItemStack iconStack = pool.toIconItemStack();
                        if (iconStack != null) {
                            return new ItemDrawable(iconStack);
                        }
                        return NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(pool.currencyId) ? shimmer : coin;
                    }
                    // 隐藏态返回值（不绘制，仅占位防空指针）
                    return coin;
                });
                NekoSubTabButton poolButton = new NekoSubTabButton(index, lotteryPageController, icon);
                styleNativeSubTab(poolButton, icon, () -> {
                    LotteryClientData.PoolSummary pool = poolAt(index);
                    return pool == null ? "" : pool.name;
                });
                // 外部模式：选中态=当前选中池（LotteryClientData.selectedPoolId），
                // 点击=切换选中池（抽奖页单页动态读 getSelectedPool，无需每池一页 PagedWidget）；
                // 编辑模式下 Shift+点击=打开池编辑面板
                poolButton.externalMode(() -> {
                    LotteryClientData.PoolSummary pool = poolAt(index);
                    return pool != null && pool.id != null && pool.id.equals(LotteryClientData.getSelectedPoolId());
                });
                poolButton.onSelected(() -> {
                    LotteryClientData.PoolSummary pool = poolAt(index);
                    if (pool == null) return;
                    if (gui.isEditModeActive() && Interactable.hasShiftDown()) {
                        gui.lotteryPoolEditor.beginEdit(pool);
                    } else {
                        LotteryClientData.setSelectedPoolId(pool.id);
                        rememberNavigation(pool.id);
                    }
                });
                poolButton.tooltipBuilder(t -> {
                    NekoVendingTheme.tooltip(t);
                    LotteryClientData.PoolSummary pool = poolAt(index);
                    if (pool != null) {
                        t.addLine(IKey.str(pool.name));
                        if (gui.isEditModeActive()) {
                            t.addLine(
                                IKey.lang("gtit.vending.ui.edit_pool_hint")
                                    .style(IKey.YELLOW));
                        }
                    }
                });
                poolButton.tooltipAutoUpdate(true);
                // 池数量不足时隐藏本按钮（不占位，列尾 collapseDisabledChild 压缩）
                poolButton.setEnabledIf(w -> poolAt(index) != null);
                subTabColumn.child(poolButton);
            }
            // --- 「新建池」按钮：仅编辑模式显示（列尾），点击打开空白池编辑面板 ---
            NekoSubTabButton newPoolButton = new NekoSubTabButton(
                MAX_POOL_TABS,
                lotteryPageController,
                IKey.str(EnumChatFormatting.GOLD + "+"));
            styleNativeSubTab(newPoolButton, IKey.str("+"), () -> NekoVendingTheme.text("new_pool"));
            // 外部模式：永不选中；点击直接打开新建池编辑面板
            newPoolButton.externalMode(() -> false);
            newPoolButton.onSelected(gui.lotteryPoolEditor::beginNew);
            newPoolButton.tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(IKey.lang("gtit.vending.ui.new_pool"));
                t.addLine(
                    IKey.lang("gtit.vending.ui.new_pool_hint")
                        .style(IKey.GRAY));
            });
            newPoolButton.setEnabledIf(w -> gui.isEditModeActive());
            subTabColumn.child(newPoolButton);
            // 隐藏按钮不占位（池数量 < MAX_POOL_TABS / 非编辑模式时列自动收紧）
            subTabColumn.collapseDisabledChild(true);
        } else {
            // --- 签到/邮件页：静态按钮定义（index → 图标, 中文名）---
            // 图标选用 NekoGuiTextures 已注册材质中语义最接近者，不完全贴合的图标见 G1 报告的补做清单
            final Object[][] subTabs;
            final PagedWidget.Controller controller;
            if (mainTab == MAIN_TAB_SIGNIN) {
                // 累计页沿用新增索引 4，以便原有在线和纪念日的页签记忆仍然生效。
                controller = signInPageController;
                subTabs = new Object[][] { { 0, NekoGuiTextures.POST_CALENDAR, "monthly_signin" },
                    { 1, NekoGuiTextures.SIGNIN_STREAK, "signin_streak" },
                    { 4, NekoGuiTextures.SIGNIN_TOTAL, "signin_total" },
                    { 2, NekoGuiTextures.POST_CLOCK, "daily_playtime" },
                    { 3, NekoGuiTextures.POST_STAR, "anniversary" }, };
            } else {
                // 邮件 5 页（与 G2② 页面顺序一致）：全部/系统/玩家/管理员 + 写邮件入口
                controller = mailPageController;
                subTabs = new Object[][] { { 0, NekoGuiTextures.POST_ALL, "all_mail" },
                    { 1, NekoGuiTextures.POST_SYSTEM, "system_mail" },
                    { 2, NekoGuiTextures.POST_PLAYER, "player_mail" }, { 3, NekoGuiTextures.POST_ADMIN, "admin_mail" },
                    { 4, NekoGuiTextures.MAIL_WRITE, "compose_mail" }, };
            }
            for (Object[] tabDef : subTabs) {
                final int index = (Integer) tabDef[0];
                final IDrawable icon = (IDrawable) tabDef[1];
                final IKey name = IKey.lang("gtit.vending.ui." + tabDef[2]);
                NekoSubTabButton subTabButton = new NekoSubTabButton(index, controller, icon);
                styleNativeSubTab(subTabButton, icon, name::get);
                subTabButton.tooltipBuilder(t -> {
                    NekoVendingTheme.tooltip(t);
                    t.addLine(name);
                });
                // v1.7.6 G2②：邮件页切换 sub-tab（全部/系统/玩家/管理员）时重置列表页码——
                // 各类型过滤后总页数不同，不重置则翻页行可能短暂显示「当前页 > 总页数」。
                // 写邮件页（index 4）无列表，同回调重置无副作用；签到页（G2③）如需同逻辑自行挂接。
                subTabButton.onSelected(() -> {
                    if (mainTab == MAIN_TAB_MAIL) MailClientData.setListPage(0);
                    rememberNavigation();
                });
                subTabColumn.child(subTabButton);
            }
            // --- v1.7.6 G5：「祝福预设」入口按钮——仅邮件页 + 编辑模式显示（列尾）---
            // 外部模式：永不选中（入口按钮不切换 sub-page，点击直接弹出祝福预设编辑面板）
            if (mainTab == MAIN_TAB_MAIL) {
                NekoSubTabButton blessingButton = new NekoSubTabButton(5, controller, NekoGuiTextures.POST_BLESSING);
                styleNativeSubTab(
                    blessingButton,
                    NekoGuiTextures.POST_BLESSING,
                    () -> NekoVendingTheme.text("greeting_presets"));
                blessingButton.externalMode(() -> false);
                blessingButton.onSelected(() -> gui.blessingEditor.beginEdit("birthday"));
                blessingButton.tooltipBuilder(t -> {
                    NekoVendingTheme.tooltip(t);
                    t.addLine(IKey.lang("gtit.vending.ui.greeting_presets"));
                    t.addLine(
                        IKey.lang("gtit.vending.ui.greeting_presets_hint")
                            .style(IKey.GRAY));
                });
                blessingButton.tooltipAutoUpdate(true);
                blessingButton.setEnabledIf(w -> gui.isEditModeActive());
                subTabColumn.child(blessingButton);
                // 非编辑模式时入口按钮不占位（列自动收紧）
                subTabColumn.collapseDisabledChild(true);
            }
        }

        // v1.7.7 G2③：以 controller 当前页为权威，避免与 mainTabId 不同步
        subTabColumn.setEnabledIf(w -> mainTabController != null && mainTabController.getActivePageIndex() == mainTab);

        // 在 NEI/HEI 中排除标签列区域，避免配方查看器遮挡标签页
        return gui.place(subTabColumn, () -> gui.vendingLayout().categories)
            .excludeAreaInRecipeViewer();
    }

    /**
     * 创建 QoL 按钮列（BGM/音量、显示模式、货币显示开关、排序模式）
     * <p>
     * 位于标签列左侧，队伍按钮在音量按钮左侧；原四个按钮保留其位置。
     * <p>
     * v1.7.33 T2：左锚 left(-33)→left(-60)（{@link #QOL_GRID_LEFT}）——原 -33 与贸易分类
     * 标签列（left(-29)，x ∈ [-29, +3)）的 x 投影重叠 25px；左移后块 x ∈ [-60, -31)，
     * 与标签列水平完全脱开且间隙 2px。主标签列（left(-57)）与块 y 向错开 10px
     * （块 y ∈ [1, 30)、主列 y ∈ [40, 158)），渲染像素零碰撞，计算式见常量注释。
     * <p>
     * 按钮顺序完全模仿 V1（VM 的 MTEVendingMachineGui.createQolButtonColumn）：
     * <ul>
     * <li>左上：音量/BGM 按钮。单击切换 BGM 曲目播放/停止；Shift+点击打开音量控制面板。</li>
     * <li>右上：显示模式切换按钮（TILE ↔ LIST）。</li>
     * <li>左下：货币余额行显示/隐藏开关。</li>
     * <li>右下：排序模式切换按钮（SMART ↔ ALPHABET）。</li>
     * </ul>
     * 同时在此方法内创建 {@link #gui.volumePanel}，将本按钮作为 parent 传给
     * {@link NekoVolumeControlGui#createPanel}，修复旧版传 null 导致 NPE 的问题。
     *
     * @return QoL 按钮列 Widget
     */
    public IWidget createQolButtonColumn() {
        ButtonWidget<?> teamStatusButton = new ButtonWidget<>().size(18, 18)
            .overlay(
                IKey.lang("gtit.gui.teams.short")
                    .color(NekoVendingTheme.INK))
            .addTooltipLine(IKey.lang("gtit.gui.teams.title"))
            .onMousePressed(mouse -> {
                if (mouse != 0) return false;
                if (gui.teamStatusPanel != null) gui.teamStatusPanel.togglePanel();
                return true;
            });
        // --- 音量/BGM 按钮（左上）---
        // 单击切换 BGM 播放/停止；Shift+点击打开音量面板
        // v1.6.24: gui.volumeButton 改为赋值类字段（移除 final 局部变量），以便 build() 在 client 块外部注册 syncedPanel
        gui.volumeButton = new ButtonWidget<>().size(18, 18)
            .overlay(new DynamicDrawable(() -> {
                NekoMusicEventHandler handler = NekoMusicEventHandler.getInstance();
                boolean isEnabled = handler != null && !handler.isMutedByUser();
                return (isEnabled ? NekoGuiTextures.AUDIO_ON : NekoGuiTextures.AUDIO_OFF).asIcon()
                    .size(12);
            }))
            .onMousePressed(btn -> {
                if (btn != 0) return false;
                if (Interactable.hasShiftDown()) {
                    // Shift+点击：打开/关闭音量控制面板
                    if (gui.volumePanel != null) {
                        gui.volumePanel.togglePanel();
                    }
                } else {
                    // 单击：切换 BGM 播放
                    NekoMusicEventHandler handler = NekoMusicEventHandler.getInstance();
                    if (handler != null) {
                        if (!handler.isMutedByUser()) {
                            handler.forceStopBGM();
                        } else {
                            handler.forceStartBGM();
                        }
                    }
                }
                return true;
            })
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                NekoMusicEventHandler handler = NekoMusicEventHandler.getInstance();
                boolean isEnabled = handler != null && !handler.isMutedByUser();
                t.addLine(IKey.lang(isEnabled ? "gtit.vending.ui.music_on" : "gtit.vending.ui.music_off"));
                t.addLine(IKey.lang("gtit.vending.ui.volume_percent", NekoVolumeControlGui.getVolumeAsString()));
                t.addLine(IKey.lang("gtit.vending.ui.volume_hint"));
            });
        gui.volumeButton.tooltipAutoUpdate(true);

        // --- 显示模式切换按钮（右上）---
        ButtonWidget<?> displayModeButton = new ButtonWidget<>().size(18, 18)
            .overlay(
                new DynamicDrawable(
                    () -> gui.getDisplayType()
                        .getTexture()
                        .size(12)))
            .onMousePressed(btn -> {
                if (btn != 0) return false;
                // 切换显示模式：TILE ↔ LIST
                displayTypeSync.setValue(displayType == 0 ? 1 : 0);
                return true;
            })
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(
                    IKey.lang(
                        "gtit.vending.ui.current_value",
                        gui.getDisplayType()
                            .getLocalizedName()));
                t.addLine(IKey.lang("gtit.vending.ui.display_hint"));
            });
        displayModeButton.tooltipAutoUpdate(true);

        // --- 货币显示开关按钮（左下）---
        ButtonWidget<?> showCoinsButton = new ButtonWidget<>().size(18, 18)
            .overlay(
                new DynamicDrawable(
                    () -> (gui.showCoins ? NekoGuiTextures.SHOW_COINS : NekoGuiTextures.HIDE_COINS).asIcon()
                        .size(12)))
            .onMousePressed(btn -> {
                if (btn != 0) return false;
                // 切换货币余额行的显示/隐藏
                gui.showCoinsSync.setValue(!gui.showCoins);
                return true;
            })
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(IKey.lang(gui.showCoins ? "gtit.vending.ui.hide_wallet" : "gtit.vending.ui.show_wallet"));
            });
        showCoinsButton.tooltipAutoUpdate(true);

        // --- 排序模式切换按钮（右下）---
        ButtonWidget<?> sortModeButton = new ButtonWidget<>().size(18, 18)
            .overlay(
                new DynamicDrawable(
                    () -> gui.getSortMode()
                        .getTexture()
                        .size(12)))
            .onMousePressed(btn -> {
                if (btn != 0) return false;
                // 切换排序模式：SMART ↔ ALPHABET
                sortModeSync.setValue(sortMode == 0 ? 1 : 0);
                return true;
            })
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(
                    IKey.lang(
                        "gtit.vending.ui.current_value",
                        gui.getSortMode()
                            .getLocalizedName()));
                t.addLine(IKey.lang("gtit.vending.ui.sort_hint"));
            });
        sortModeButton.tooltipAutoUpdate(true);

        // v1.6.24: gui.volumePanel 注册已移至 build() 的 client 块外部（与 VM 原版一致），
        // 确保服务端也注册同步通道，否则客户端 togglePanel() 静默失败

        // 队伍按钮位于新增左列；原音量/显示/余额/排序四按钮坐标不变。
        // v1.7.33 T2：left(-33)→left(-60)，使 QoL 块（宽 29）与标签列 x ∈ [-29, +3) 水平脱开 2px
        // 在 NEI/HEI 中排除 QoL 按钮列区域，避免配方查看器遮挡快捷按钮
        Grid qolGrid = new Grid().left(QOL_GRID_LEFT)
            .top(1)
            .minElementMargin(1, 1)
            .coverChildren()
            .grid(
                Arrays.asList(
                    Arrays.asList(
                        teamStatusButton,
                        gui.volumeButton,
                        displayModeButton,
                        showCoinsButton,
                        sortModeButton)));
        // v1.7.7 G2③：以 controller 当前页为权威
        qolGrid
            .setEnabledIf(w -> mainTabController != null && mainTabController.getActivePageIndex() == MAIN_TAB_TRADE);
        for (ButtonWidget<?> button : new ButtonWidget<?>[] { teamStatusButton, gui.volumeButton, displayModeButton,
            showCoinsButton, sortModeButton }) {
            button.background(NekoVendingTheme.BUTTON)
                .hoverBackground(NekoVendingTheme.HOVER);
        }
        return gui
            .place(
                qolGrid,
                () -> new NekoVendingLayout.Rect(gui.vendingLayout().tools.x, gui.vendingLayout().tools.y + 3, 96, 20))
            .excludeAreaInRecipeViewer();
    }

    /**
     * 创建贸易主内容列（v1.7.0 前为 createMainColumn）
     * <p>
     * 布局从上到下：标题、搜索栏、交易列表（PagedWidget）、猫猫币显示、交易结果、玩家背包。
     * <p>
     * 输入槽和输出槽已迁移到 {@link #createIOColumn()}（与 V1 的 IO 列布局一致），
     * 主列不再承载 IO 元素，以保持 UI 与 V1 一致。
     *
     * @param syncManager 面板同步管理器
     * @return 主列 Widget
     */
    public IWidget createTradeMainColumn(PanelSyncManager syncManager) {
        ParentWidget<?> mainColumn = new ParentWidget<>().sizeRel(1f);
        if (syncManager.isClient()) {
            ButtonWidget<?> selector = NekoVendingTheme
                .button(
                    () -> "",
                    () -> chooseGroup(false),
                    () -> tradeScope == SCOPE_PRESET,
                    () -> !presetGroups.isEmpty())
                .name("vending_group_selector")
                .pos(0, 0)
                .size(136, 18);
            IDrawable labelOverlay = (context, x, y, width, height, theme) -> {
                NekoPageEntry group = tradeScope == SCOPE_PRESET ? presetGroups.get(presetFilter) : null;
                String label = group == null ? (presetGroups.isEmpty() ? "未启用预设" : "切换预设")
                    : group.getSourcePresetName();
                if (caravan(group)) label += " · " + departure.substring(6) + " 离开";
                UiBehaviors.drawFittedSingleLine(
                    label,
                    x + 3,
                    y,
                    width - 6,
                    height,
                    NekoVendingTheme.INK,
                    !GtitUiSkin.INK.light,
                    Alignment.Center);
            };
            PresetIconPreparation.attach(selector, labelOverlay, () -> tradeScope == SCOPE_PRESET);
            mainColumn.child(selector);
            searchBar = new NekoSearchBar(vendingText("search"));
            searchBar.setTextColor(NekoVendingTheme.INK)
                .hintColor(NekoVendingTheme.MUTED)
                .pos(140, 0)
                .widthRelOffset(1f, -140)
                .height(18)
                .background(NekoVendingTheme.INPUT);
            V8ControlSurfaces.skinInput(GtitUiSkin.SKIN, searchBar);
            searchBar.setSearchListener(newText -> searchTextSync.setValue(newText));
            mainColumn.child(searchBar);
            tradeContent = Flow.column()
                .pos(0, 24)
                .widthRel(1f)
                .heightRelOffset(1f, -24)
                .setEnabledIf(w -> gui.isMachineActive() || gui.isEditModeActive());
            tradeContent.child(createTradePagedWidget());
            mainColumn.child(tradeContent);
            mainColumn.child(
                new EmptyTelemetryState(GtitUiSkin.SKIN, "vending_incomplete").title(null)
                    .subtitle(null)
                    .pos(0, 24)
                    .widthRel(1f)
                    .heightRelOffset(1f, -24)
                    .setEnabledIf(w -> !gui.isMachineActive() && !gui.isEditModeActive())
                    .overlay((ctx, x, y, width, height, theme) -> drawIncompleteCaption(x, y, width, height)));
        }
        return mainColumn.excludeAreaInRecipeViewer();
    }

    private void drawIncompleteCaption(int x, int y, int width, int height) {
        String title = vendingText("incomplete");
        String hint = vendingText("incomplete_hint");
        var font = TextRenderer.getFontRenderer();
        int titleWidth = font.getStringWidth(title);
        int hintWidth = font.getStringWidth(hint);
        float canvasScale = gui.vendingLayout().scale;
        float captionScale = Math.min(1f, (width - 16) * canvasScale / Math.max(1, Math.max(titleWidth, hintWidth)));
        // Let the two structure instructions use native screen pixels inside the scaled canvas.
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x + width / 2f, y + height / 2f + 4, 0);
            GlStateManager.scale(captionScale / canvasScale, captionScale / canvasScale, 1);
            GuiDraw.drawText(title, -titleWidth / 2f, 0, 1f, GtitUiSkin.INK.textPrimary, !GtitUiSkin.INK.light);
            GuiDraw.drawText(hint, -hintWidth / 2f, 11, 1f, GtitUiSkin.INK.textMuted, !GtitUiSkin.INK.light);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    /** Only resize existing client presentation widgets; no slot/sync tree rebuild. */
    public void onNativeLayout() {
        int columns = NekoTradeCardLayout.columns(gui.vendingLayout().business.width);
        for (List<NekoTradeItemDisplayWidget> widgets : gui.displayedTradesTiles.values()) {
            for (NekoTradeItemDisplayWidget widget : widgets) widget.widthRelOffset(1f / columns, -4);
        }
    }

    private static final class WalletToolbar extends ParentWidget<WalletToolbar> {

        @Override
        public boolean canHover() {
            return false;
        }

        @Override
        public boolean canHoverThrough() {
            return true;
        }
    }

    /** One common wallet toolbar for every business page; reuses the original sync values and coin actions. */
    public ParentWidget<?> createWalletToolbar(PanelSyncManager syncManager) {
        ParentWidget<?> toolbar = new WalletToolbar();
        IWidget coins = createCoinDisplayRow(syncManager);
        coins.resizer()
            .pos(100, 0)
            .width(232)
            .height(26);
        toolbar.child(coins);
        // --- 团队钱包标识 + ME 输出模式切换按钮（同一行平行显示）---
        // [团队钱包]在左侧（仅 TEAM 模式时显示内容），[自动输入ME: 开/关]在右侧（仅 uplink 在线时显示）
        // 两者平行排列在标题下方同一行，互不影响显示
        toolbar.child(
            Flow.row()
                .pos(100, 26)
                .height(12)
                .widthRelOffset(1f, -100)
                // [团队钱包]动态文本（仅 TEAM 模式时显示，否则折叠隐藏）
                .child(IKey.dynamic(() -> {
                    NekoWalletMode mode = gui.getWalletMode();
                    if (mode == NekoWalletMode.TEAM) {
                        return NekoVendingTheme.text("team_wallet");
                    }
                    return "";
                })
                    .color(NekoVendingTheme.GOLD)
                    .asWidget()
                    .height(10)
                    .left(0)
                    .setEnabledIf(w -> gui.getWalletMode() == NekoWalletMode.TEAM))
                // [自动输入ME: 开/关]切换按钮（仅 uplink 在线时显示）
                .child(
                    new ButtonWidget<>().size(102, 14)
                        .background(
                            NekoVendingTheme.face(
                                () -> gui.meOutputModeSync != null && gui.meOutputModeSync.getValue(),
                                () -> true,
                                false))
                        .hoverBackground(
                            NekoVendingTheme.face(
                                () -> gui.meOutputModeSync != null && gui.meOutputModeSync.getValue(),
                                () -> true,
                                true))
                        .overlay(IKey.dynamic(() -> {
                            boolean mode = gui.meOutputModeSync != null && gui.meOutputModeSync.getValue();
                            return NekoVendingTheme.text(mode ? "me_output_on" : "me_output_off");
                        })
                            .color(
                                () -> gui.meOutputModeSync != null && gui.meOutputModeSync.getValue()
                                    ? NekoVendingTheme.LIGHT
                                    : NekoVendingTheme.INK))
                        .tooltipBuilder(t -> {
                            NekoVendingTheme.tooltip(t);
                            t.addLine(IKey.lang("gtit.vending.ui.me_output_hint"));
                            if (gui.hasUplinkSync != null && gui.hasUplinkSync.getValue()) {
                                t.addLine(
                                    IKey.lang("gtit.vending.ui.confirm_hint")
                                        .style(IKey.GRAY));
                            }
                        })
                        .tooltipAutoUpdate(true)
                        .onMouseTapped(mouse -> {
                            if (gui.meModeConfirmDialog != null && gui.meModeConfirmPanel != null) {
                                boolean currentMode = gui.meOutputModeSync != null && gui.meOutputModeSync.getValue();
                                String message = NekoVendingTheme
                                    .text(currentMode ? "disable_me_output" : "enable_me_output");
                                gui.meModeConfirmDialog
                                    .setButtonText(NekoVendingTheme.text("confirm"), NekoVendingTheme.text("cancel"));
                                gui.meModeConfirmDialog.setParams(message, () -> {
                                    if (gui.meOutputModeSync != null) {
                                        gui.meOutputModeSync.setValue(!currentMode);
                                    }
                                });
                                gui.meModeConfirmPanel.openPanel();
                            }
                            return true;
                        })
                        .right(0)
                        .setEnabledIf(w -> gui.hasUplinkSync != null && gui.hasUplinkSync.getValue())));

        return toolbar.excludeAreaInRecipeViewer();
    }

    /**
     * 创建交易列表分页 Widget
     * <p>
     * 使用 {@link PagedWidget} 为每个交易分类创建一个页面，
     * 每页保留独立的原生滚动位置。只有实际打开的分类和显示模式才挂载交易行。
     * <p>
     * 通过 {@link PagedWidget.Controller} 控制页面切换，
     * 与 {@link NekoSubTabButton} 标签按钮联动。
     *
     * @return 交易列表 Widget
     */
    private IWidget createTradePagedWidget() {
        PagedWidget<?> paged = new PagedWidget<>().name("nekoV2Paged")
            .sizeRel(1f)
            .controller(tabController)
            .background(NekoVendingTheme.PANEL);
        // 交易列表高度与 V1 保持一致
        paged.heightRel(1f);
        paged.initialPage(currentTabId);
        paged.onPageChange(page -> {
            if (currentTabId != page) gui.onTradeSelected(null);
            currentTabId = page;
            activeList = (TradeListPage) paged.getCurrentPage();
            selectedTabId = activeList.category.getTabId();
            activeList.bindSnapshot();
            if (currentTabSync != null) currentTabSync.setValue(selectedTabId);
        });

        // 为每个分类创建一个页面
        for (NekoTradeCategory category : tradeCategories) {
            paged.addPage(createTradeListPage(category));
        }

        return paged;
    }

    /** Client-only children. MUI2 initialises appended children and disposes them with the native page. */
    final class TradeListPage extends ListWidget<IWidget, TradeListPage> {

        private final NekoTradeCategory category;
        private final Flow grid = new NekoTradeGrid().widthRelOffset(1f, -4)
            .marginLeft(2);
        private int firstListRow;
        private String clearRequest;

        TradeListPage(NekoTradeCategory category) {
            this.category = category;
            grid.setEnabledIf(w -> getDisplayType() == NekoDisplayType.TILE);
        }

        // Confirm and send the same snapshot, even if a sync replaces this page between taps.
        String captureClearRequest() {
            int tabId = category.getTabId();
            NekoPageEntry page = NekoPageRegistry.getPage(tabId);
            String revision = NekoTradeRegistryV2.offerRevision(tabId);
            clearRequest = gui.isEditModeActive() && selectedTabId == tabId
                && page != null
                && page.canAddOffer()
                && revision != null ? NekoTradeRegistryV2.clearRequest(page, revision) : null;
            return clearRequest;
        }

        void bindSnapshot() {
            bind(
                gui.tradePanel()
                    .getPresentedTrades(category));
        }

        void bind(List<NekoTradeItemDisplay> displays) {
            NekoDisplayType mode = getDisplayType();
            boolean tile = mode == NekoDisplayType.TILE;
            List<NekoTradeItemDisplayWidget> widgets = (tile ? gui.displayedTradesTiles : gui.displayedTradesList)
                .computeIfAbsent(category, ignored -> new ArrayList<>());
            int capacity = Math.min(MAX_TRADES, displays.size());
            int oldSize = widgets.size();
            for (int i = 0; i < oldSize; i++) {
                gui.bindTradeWidget(widgets.get(i), i < capacity ? displays.get(i) : null);
            }
            if (capacity <= oldSize) return;
            for (int i = oldSize; i < capacity; i++) {
                NekoTradeItemDisplayWidget widget = new NekoTradeItemDisplayWidget(displays.get(i), mode);
                widget.setCallback(gui);
                widget.setEditMode(gui.isEditModeActive());
                gui.bindTradeWidget(widget, displays.get(i));
                widget.setEnabledIf(
                    w -> getDisplayType() == mode && widget.getDisplay() != null
                        && (gui.isEditModeActive() || gui.isMachineActive()));
                widgets.add(widget);
                if (tile) {
                    widget.margin(2);
                    widget.widthRelOffset(1f / NekoTradeCardLayout.columns(gui.vendingLayout().business.width), -4)
                        .height(NekoTradeCardLayout.TILE_HEIGHT);
                    grid.child(widget);
                } else {
                    NekoTradeRow row = new NekoTradeRow();
                    widget.widthRelOffset(1f, -4)
                        .height(NekoTradeCardLayout.LIST_HEIGHT);
                    row.height(NekoTradeCardLayout.LIST_ROW_HEIGHT);
                    row.widthRelOffset(1f, -4);
                    row.marginLeft(2);
                    row.child(widget);
                    child(firstListRow + i, row);
                }
            }
            if (isValid()) scheduleResize();
        }
    }

    private TradeListPage createTradeListPage(NekoTradeCategory category) {
        TradeListPage tradeList = new TradeListPage(category).name("items_" + category.getKey())
            .widthRel(1f)
            .top(1)
            .collapseDisabledChild(true);
        // 交易列表页面高度与外层 PagedWidget 保持一致
        tradeList.heightRelOffset(1f, -1);

        // 顶部间距
        tradeList.child(
            Flow.row()
                .height(2));

        tradeList.child(
            IKey.lang("gtit.trade.custom.empty")
                .asWidget()
                .alignment(Alignment.CenterLeft)
                .widthRelOffset(1f, -8)
                .height(18)
                .marginLeft(4)
                .setEnabledIf(w -> isCustomEmpty()));
        tradeList.child(
            IKey.lang("gtit.trade.custom.empty.owner")
                .asWidget()
                .alignment(Alignment.TopLeft)
                .widthRelOffset(1f, -8)
                .height(98)
                .marginLeft(4)
                .scale(0.9f)
                .tooltipBuilder(t -> t.addLine(IKey.lang("gtit.trade.custom.files")))
                .setEnabledIf(w -> isCustomEmpty() && canManageCustomSync != null && canManageCustomSync.getValue()));

        tradeList.child(tradeList.grid);
        tradeList.firstListRow = tradeList.getChildren()
            .size();

        // --- 「新建交易条目」按钮行：仅编辑模式显示（列表尾），点击打开空白交易编辑面板（v1.7.6 G3④）---
        // 收藏（tabId=-1）/未知（tabId=0）为虚拟分类，新建条目无处可挂，不显示按钮；
        // 非编辑模式时由 tradeList 的 collapseDisabledChild 压缩占位。
        NekoTradeRow newTradeRow = new NekoTradeRow();
        newTradeRow.height(22);
        newTradeRow.widthRelOffset(1f, -4);
        newTradeRow.marginLeft(2);
        ButtonWidget<?> newTradeButton = new ButtonWidget<>().size(22, 20)
            .background(NekoVendingTheme.BUTTON)
            .overlay(IKey.str("+"))
            .onMouseTapped(mouse -> {
                gui.tradeEditor.beginNewTrade(category.getTabId());
                return true;
            });
        newTradeButton.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.lang("gtit.vending.ui.new_offer"));
            t.addLine(
                IKey.lang("gtit.vending.ui.new_offer_hint")
                    .style(IKey.GRAY));
        });
        int tabId = category.getTabId();
        newTradeRow.childPadding(4);
        newTradeRow.child(newTradeButton);
        newTradeRow.child(
            ClearPageButton
                .create(
                    "vending_clear_trades_" + tabId,
                    () -> StatusCodec.getCategoryName(category),
                    tradeList::captureClearRequest,
                    () -> NekoEditNetworkManager.sendClearTrades(String.valueOf(tabId), tradeList.clearRequest))
                .size(78, 20)
                .setEnabledIf(w -> NekoTradeRegistryV2.offerRevision(tabId) != null));
        newTradeRow.setEnabledIf(
            w -> gui.isEditModeActive() && NekoPageRegistry.getPage(category.getTabId()) != null
                && NekoPageRegistry.getPage(category.getTabId())
                    .canAddOffer());
        tradeList.child(newTradeRow);

        // 底部间距
        tradeList.child(
            Flow.row()
                .height(2));

        return tradeList;
    }

    /**
     * 创建猫猫币余额显示行
     * <p>
     * 为每种猫猫币创建一个 {@link NekoCoinDisplayV2} 组件，
     * 含 serp 缓动动画和弹出按钮。
     *
     * @param syncManager 面板同步管理器
     * @return 猫猫币显示行 Widget
     */
    private IWidget createCoinDisplayRow(PanelSyncManager syncManager) {
        // v1.6.22：改造为单行布局，ME 导入按钮移入 NekoCoinDisplayV2 与弹出按钮同行
        Flow column = Flow.column()
            .fullWidth()
            .height(26);

        // === 余额行（含 ME 导入按钮）===
        Flow row = Flow.row()
            .height(26)
            .fullWidth();

        int offset = 0;
        for (String currencyId : NekoCurrencyRegistrar.getNekoCurrencyIds()) {
            final String cid = currencyId;
            String displayName = NekoCurrencyRegistrar.getDisplayName(currencyId);
            NekoCoinDisplayV2 coinDisplay = new NekoCoinDisplayV2(syncManager, currencyId, displayName);
            // 注入 ME 余额查询器，使弹出按钮 tooltip 显示 ME 网络余额
            coinDisplay.setMeAmountSupplier(() -> gui.meCoinAmounts.getOrDefault(cid, 0));
            // v1.6.22：注入 ME 导入配置（替代原 importRow 独立行）
            coinDisplay.setMeImportConfig(
                () -> gui.meCoinAmounts.getOrDefault(cid, 0),
                () -> gui.hasUplinkSync != null && gui.hasUplinkSync.getValue(),
                () -> {
                    BooleanSyncValue sync = gui.coinOps.getImportMeCoinSync(cid);
                    if (sync != null) {
                        sync.setValue(true);
                    }
                });
            coinDisplay.left(offset)
                .size(108, 26)
                .background(
                    NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(cid) ? NekoVendingTheme.SHIMMER_WALLET
                        : NekoVendingTheme.WALLET);
            row.child(coinDisplay);
            offset += 114; // native wallet cards keep the original actions and animated balance
        }

        // 根据货币显示开关控制余额行的显示/隐藏
        row.setEnabledIf(w -> gui.showCoins)
            .collapseDisabledChild(true);
        column.child(row);

        return column;
    }

    /**
     * 打开抽奖条目编辑面板（客户端，编辑模式下点击轮盘槽位触发）
     * <p>
     * 数值字段（货币/数量区间/权重/稀有度）从客户端缓存 {@link LotteryClientData} 的条目
     * 直接填充（与轮盘展示同源）；物品奖品经 {@link #editLotteryTargetSync} 通知服务端
     * 从权威配置加载到编辑缓冲区（PhantomItemSlot 自动同步回客户端显示，含 NBT）。
     *
     * @param pool      条目所属卡池摘要
     * @param entry     被点击的抽奖条目
     * @param slotIndex 轮盘槽位序号（仅日志/展示用，定位靠 poolId+entryId）
     */
    /**
     * 服务端：加载抽奖条目物品奖品到编辑缓冲区
     * <p>
     * 解析 "&lt;poolId&gt;:&lt;entryId&gt;" 目标标识，从 {@code LotteryManager}（服务端权威配置）
     * 查找条目；物品奖品构建 ItemStack（数量固定 1，含 NBT）放入 slot 0，
     * 货币奖品或查找失败则清空。
     *
     * @param target "&lt;poolId&gt;:&lt;entryId&gt;" 格式的目标标识
     */
    /**
     * 构建抽奖条目编辑面板
     * <p>
     * 字段布局：货币 ID（非空 = 货币奖品）→ 物品 PhantomItemSlot（货币 ID 留空时生效）
     * → 最小/最大数量 → 权重 → 稀有度（点击循环切换）。
     * 保存时经 {@link com.miaokatze.gtit.trade.v2.NekoEditNetworkManager#sendSaveLotteryEntry}
     * 发送 JSON 到服务端（{@code NekoEditActionHandler#saveLotteryEntry} 落盘 + 热重载 +
     * 推送 {@code LotterySyncPacket} 刷新轮盘）。
     *
     * @return 编辑覆盖层面板（{@link ParentWidget}）
     */
    /**
     * 稀有度循环切换（COMMON→RARE→EPIC→LEGENDARY→COMMON）
     */
    /**
     * 稀有度按钮显示文本（带稀有度颜色）
     */
    /**
     * 保存抽奖编辑（客户端 → 服务端）
     * <p>
     * 序列化 {@code {nekoCurrencyId, item, meta, nbtBase64?, minAmount, maxAmount, weight, rarity}}
     * （物品取自 PhantomItemSlot，物品 ID 无法解析时发空串交由服务端按货币/校验处理）。
     * 经 {@link com.miaokatze.gtit.trade.v2.NekoEditNetworkManager#sendSaveLotteryEntry} 发送。
     */
    // ==================== 抽奖卡池编辑（v1.7.6 G2①） ====================

    /**
     * 按索引取客户端缓存的卡池摘要（越界返回 null）
     * <p>
     * 仅供池标签列按钮每帧动态求值（图标/选中态/显隐），纯客户端轻量读。
     *
     * @param index 池在 {@link LotteryClientData#getPools()} 中的序号
     * @return 池摘要，不存在返回 null
     */
    private LotteryClientData.PoolSummary poolAt(int index) {
        List<LotteryClientData.PoolSummary> pools = LotteryClientData.getPools();
        return index >= 0 && index < pools.size() ? pools.get(index) : null;
    }

    /**
     * 更新标签高亮
     * <p>
     * 当搜索文本非空时，高亮所有包含匹配交易的分类标签。
     *
     * @param trades 按分类组织的交易显示数据
     */
    public void updateTabHighlighting(Map<NekoTradeCategory, List<NekoTradeItemDisplay>> trades) {
        highlightedTabs.clear();
        if (searchText == null || searchText.isEmpty()) {
            return;
        }
        for (Map.Entry<NekoTradeCategory, List<NekoTradeItemDisplay>> entry : trades.entrySet()) {
            if (entry.getValue() != null && !entry.getValue()
                .isEmpty()) {
                highlightedTabs.add(entry.getKey());
            }
        }
    }

    private static String vendingText(String key) {
        return net.minecraft.util.StatCollector.translateToLocal("gtit.vending.ui." + key);
    }

}

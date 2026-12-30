// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.signin;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.NumberFormat;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.util.NbtBase64Util;

/**
 * 签到「活跃」大页 GUI（v1.7.6 G2③ 重构：4 sub-pages）
 * <p>
 * 作为 {@code NekoVMGuiV2} 主内容 {@code PagedWidget} 的「签到」页嵌入（页索引 1）。
 * 页面结构（v1.7.6 重构）：
 * <ul>
 * <li>顶部公共标题行（「每日活跃」+ 编辑模式标识）</li>
 * <li>内层 {@code PagedWidget}（绑定 {@code NekoVMGuiV2#signInPageController}，4 个 sub-page）：
 * <ol>
 * <li>每月签到：月历 6 行 7 列 + 状态行 + 签到按钮（连续奖励预览拆至页 2）</li>
 * <li>连续签到：连续进度文本/进度条 + 阶梯宝箱预览（自 v1.7.5 日历页底部拆出，
 * 根除原签到按钮底 296/阶梯预览底 254 被背包行遮挡的问题）</li>
 * <li>每日在线：今日在线时长 + 档位奖励领取（{@link OnlineTimeConfig} 档位，
 * 默认 30min/2h/5h = 5/20/50 猫猫币）</li>
 * <li>纪念日：首次入服时间（只读）+ 生日配置 + 自定义纪念日列表（增删，最多
 * {@value DailySignInManager#MAX_ANNIVERSARIES} 条）</li>
 * </ol>
 * 左侧 sub-tab 标签列由 {@code NekoVMGuiV2#createSubTabColumn} 提供（与本 PagedWidget 同控制器）。</li>
 * </ul>
 * <p>
 * <b>布局约束</b>：背包行顶部在主内容区 Y≈231（G1 用户裁决），本页全部交互内容
 * 收进 Y≤{@value #CONTENT_BOTTOM}（内层 PagedWidget 高 {@value #INNER_HEIGHT}），
 * 避免被背包行遮挡拦截点击。
 * <p>
 * <b>双端安全</b>：本类整条调用链仅客户端构建（{@code NekoVMGuiV2} 仅客户端创建主内容
 * PagedWidget）；所有动态 Supplier 仅在客户端渲染时求值，服务端构建时读取到的
 * {@link SignInClientData} 为默认值，不影响服务端逻辑——签到判定/在线累计/纪念日存取
 * 完全由 {@link DailySignInManager} 在服务端权威执行（玩家 UUID 维度）。
 * <p>
 * <b>配置口径</b>：阶梯奖励/在线档位预览统一读取 {@link SignInClientData}
 * （其内部优先使用服务端同步的配置快照，未同步时回退本地配置）。
 */
public class SignInCalendarGui {

    // ==================== 编辑模式回调（v1.7.0 目标 4） ====================

    /**
     * 签到页编辑模式回调接口
     * <p>
     * 由 {@code NekoVMGuiV2} 实现并传入，用于：
     * <ul>
     * <li>查询当前是否处于编辑模式（服务端权威，经同步值到客户端）</li>
     * <li>编辑模式下点击阶梯宝箱 → 打开阶梯编辑面板（连续/累计阶梯，null=新增槽）</li>
     * <li>编辑模式下点击每月签到日期格 → 打开逐日奖励编辑面板（v1.7.8 任务6）</li>
     * <li>编辑模式下点击「全局配置」按钮 → 打开每月全局编辑面板（递增开关/工作日/周末默认）</li>
     * </ul>
     * 编辑模式下签到按钮的签到交互被拦截（禁止常规操作）。
     */
    public interface SignInEditCallback {

        /**
         * 当前是否处于编辑模式
         *
         * @return true 表示处于编辑模式
         */
        boolean isEditMode();

        /**
         * 编辑模式下点击连续阶梯槽时触发
         *
         * @param tier 被点击的连续阶梯奖励；null 表示点击的是「+」新增槽（打开新增面板）
         */
        void onEditTierRequested(SignInRewardTier tier);

        /**
         * 编辑模式下点击累计阶梯槽时触发（v1.7.8 任务5）
         *
         * @param tier 被点击的累计阶梯奖励；null 表示点击的是「+」新增槽（打开新增面板）
         */
        void onEditCumulativeTierRequested(SignInRewardTier tier);

        /**
         * 编辑模式下点击每月签到日期格时触发（v1.7.8 任务6）
         *
         * @param date 被点击的日期（yyyy-MM-dd，当月有效日期）
         */
        void onEditDayRewardRequested(String date);

        /**
         * 编辑模式下点击「全局配置」按钮时触发
         */
        void onEditGlobalRequested();

        /**
         * 编辑模式下点击每日在线档位行时触发
         *
         * @param tier 被点击的在线奖励档位
         */
        void onEditOnlineTierRequested(OnlineTimeRewardTier tier);
    }

    // ==================== 布局常量 ====================

    /** 页面宽度（主内容区 = PANEL_WIDTH - 8） */
    private static final int PAGE_WIDTH = 170;
    /** 页面高度（主内容区 = PANEL_HEIGHT - 8） */
    private static final int PAGE_HEIGHT = 312;

    /** 交互内容底部上限（背包行顶部 Y≈231，留 2px 余量；G1 用户裁决） */
    private static final int CONTENT_BOTTOM = 229;
    /** 内层 PagedWidget Y（标题行之下） */
    private static final int INNER_Y = 16;
    /** 内层 PagedWidget 高度（底部不超过 CONTENT_BOTTOM） */
    private static final int INNER_HEIGHT = CONTENT_BOTTOM - INNER_Y;

    // ---- 页 1「每月签到」布局（内层页面局部坐标，170 x INNER_HEIGHT） ----

    /** 日期格边长（与 cell_*.png 素材一致） */
    private static final int CELL_SIZE = 20;
    /** 日期格间距 */
    private static final int CELL_GAP = 2;
    /** 日历列数（一周 7 天） */
    private static final int CAL_COLS = 7;
    /** 日历行数（最多 6 行覆盖所有月份） */
    private static final int CAL_ROWS = 6;
    /** 日期格总数 */
    private static final int CAL_CELL_COUNT = CAL_COLS * CAL_ROWS;
    /** 日历网格总宽：7*20 + 6*2 = 152 */
    private static final int CAL_WIDTH = CAL_COLS * CELL_SIZE + (CAL_COLS - 1) * CELL_GAP;
    /** 日历网格左上角 X（水平居中） */
    private static final int CAL_X = (PAGE_WIDTH - CAL_WIDTH) / 2;
    /** 星期表头 Y（页内局部） */
    private static final int WEEKDAY_Y = 24;
    /** 日历网格 Y（页内局部；6 行结束于 35+132=167，底部为签到按钮留位） */
    private static final int CAL_Y = 35;

    /** 签到结果提示 Y（页内局部） */
    private static final int RESULT_Y = 166;
    /** 签到结果提示显示时长（毫秒） */
    private static final long RESULT_DISPLAY_MS = 5000L;

    /** 签到按钮宽（与 btn_claim.png 一致） */
    private static final int BTN_W = 48;
    /** 签到按钮高 */
    private static final int BTN_H = 24;
    /** 签到按钮 Y（页内局部；底部 184+24=208 不超过 INNER_HEIGHT） */
    private static final int BTN_Y = 184;

    // ---- 页 2「连续签到」布局（内层页面局部坐标） ----

    /** 进度条宽度 */
    private static final int PROGRESS_W = 150;
    /** 进度条 X（水平居中） */
    private static final int PROGRESS_X = (PAGE_WIDTH - PROGRESS_W) / 2;
    /** 进度文本 Y */
    private static final int PROGRESS_LABEL_Y = 14;
    /** 进度条 Y */
    private static final int PROGRESS_Y = 28;

    private static final int TIER_Y = 36;
    private static final int TIER_SLOT_SIZE = 18;
    private static final int TIER_LABEL_H = 8;
    private static final int TIER_SLOT_GAP = 2;
    private static final int TIER_SLOTS_PER_ROW = 8;
    private static final int TIER_ROWS = 2;
    private static final int TIER_SLOT_COUNT = TIER_SLOTS_PER_ROW * TIER_ROWS;
    private static final int TIER_GRID_H = TIER_ROWS * (TIER_SLOT_SIZE + TIER_LABEL_H) + TIER_SLOT_GAP;

    private static final int CUM_TITLE_Y = TIER_Y + TIER_GRID_H + 6;
    private static final int CUM_LABEL_Y = CUM_TITLE_Y + 13;
    private static final int CUM_TIER_Y = CUM_LABEL_Y + 12;
    private static final int NOTE_Y = CUM_TIER_Y + TIER_GRID_H + 10;

    // ---- 页 3「每日在线」布局（内层页面局部坐标） ----

    /** 在线状态行 Y */
    private static final int ONLINE_STATUS_Y = 14;
    /** 档位行起始 Y */
    private static final int ONLINE_ROW_Y = 30;
    /** 档位行行高 */
    private static final int ONLINE_ROW_H = 31;
    /** 档位最大显示行数（超出配置行数截断显示） */
    private static final int ONLINE_MAX_ROWS = 5;
    /** 档位领取按钮宽 */
    private static final int ONLINE_CLAIM_W = 48;
    /** 档位领取按钮高 */
    private static final int ONLINE_CLAIM_H = 16;

    // ---- 页 4「纪念日」布局（内层页面局部坐标） ----

    /** 纪念日条目最大显示行数（与 {@link DailySignInManager#MAX_ANNIVERSARIES} 一致） */
    private static final int ANNIV_MAX_ROWS = DailySignInManager.MAX_ANNIVERSARIES;
    /** 条目行起始 Y */
    private static final int ANNIV_ROW_Y = 60;
    /** 条目行行高 */
    private static final int ANNIV_ROW_H = 18;
    /** 添加区 Y */
    private static final int ANNIV_ADD_Y = 165;
    /** 输入框高 */
    private static final int FIELD_H = 14;

    /** 生日/名称/日期/年份输入限长（防恶意包，服务端同校验） */
    private static final int MAX_BIRTHDAY_LENGTH = 5;
    private static final int MAX_ANNIV_NAME_LENGTH = 16;
    private static final int MAX_ANNIV_YEAR_LENGTH = 4;

    // ==================== 颜色常量（ARGB） ====================

    /** 日期数字-普通（浅色格底上的深灰） */
    private static final int COLOR_DAY_NORMAL = NekoVendingTheme.INK;
    /** 日期数字-过去未签到（中灰，v1.7.6 G4 自 0xFF777777 调深：格底为浅色，过浅不可读） */
    private static final int COLOR_DAY_MISSED = 0xff674627;
    /** 日期数字-未来（浅灰，v1.7.6 G4 自 0xFF9A9A9A 调深；保持 NORMAL<MISSED<FUTURE 层次） */
    private static final int COLOR_DAY_FUTURE = 0xff866d50;
    /** 日期数字-今天（深紫，与今日格高亮边框呼应） */
    private static final int COLOR_DAY_TODAY = NekoVendingTheme.INK;
    /** 日期数字-已签到（深棕，压在小猫爪印章上仍可读） */
    private static final int COLOR_DAY_SIGNED = 0xff331d08;
    /** 进度条底色 */
    private static final int COLOR_PROGRESS_BG = 0xffc7b995;
    /** 进度条填充（金色） */
    private static final int COLOR_PROGRESS_FILL = NekoVendingTheme.GOLD;

    private static final IDrawable STAMP = NekoGuiTextures.SIGNIN_PAW_STAMP.withColorOverride(0x50ffffff);
    private static final IDrawable CELL_NORMAL = NekoVendingTheme.surface(0xffeee5ce, 0xffc5b694);
    private static final IDrawable CELL_SIGNED = NekoVendingTheme.surface(0xffffeac1, 0xffc09963);
    private static final IDrawable CELL_TODAY = NekoVendingTheme.surface(0xffffcc71, 0xff904718);
    private static final IDrawable CELL_REWARD = NekoVendingTheme.surface(0xfff8dfaa, NekoVendingTheme.GOLD);

    /** 星期表头（周一开头） */
    private static final String[] WEEKDAY_KEYS = { "signin.weekday.0", "signin.weekday.1", "signin.weekday.2",
        "signin.weekday.3", "signin.weekday.4", "signin.weekday.5", "signin.weekday.6" };

    /** 当月信息缓存（按 yyyy-MM 缓存，跨月自动重算） */
    private static MonthInfo monthInfoCache;

    private SignInCalendarGui() {}

    // ==================== 页面构建入口 ====================

    /**
     * 构建签到「活跃」大页（供 {@code NekoVMGuiV2} 主内容 PagedWidget 添加为页 1）
     *
     * @param editCallback  编辑模式回调（v1.7.0 目标 4）；null 表示不支持编辑模式
     * @param subController 活跃 sub-page 分页控制器（{@code NekoVMGuiV2#signInPageController}，
     *                      左侧 sub-tab 标签列与本 PagedWidget 共用）
     * @return 活跃页根 Widget（170x312，绝对布局）
     */
    public static IWidget createSignInPage(SignInEditCallback editCallback, PagedWidget.Controller subController) {
        ParentWidget<?> page = new ParentWidget<>().size(PAGE_WIDTH, PAGE_HEIGHT);

        page.child(createContainerTitle(editCallback)); // 公共标题（「每日活跃」+ 编辑标识）
        page.child(createSubPagedWidget(editCallback, subController)); // 内层 4 sub-page

        return page;
    }

    /**
     * 内层 sub-page PagedWidget：页 0=每月签到，页 1=连续签到，页 2=每日在线，页 3=纪念日
     */
    private static IWidget createSubPagedWidget(SignInEditCallback editCallback, PagedWidget.Controller subController) {
        PagedWidget<?> subPaged = new PagedWidget<>().name("signInSubPaged")
            .pos(0, INNER_Y)
            .size(PAGE_WIDTH, INNER_HEIGHT)
            .controller(subController);

        subPaged.addPage(createCalendarPage(editCallback)); // 页 0：每月签到
        subPaged.addPage(createConsecutivePage(editCallback)); // 页 1：连续签到
        subPaged.addPage(createOnlinePage(editCallback)); // 页 2：每日在线（v1.7.7 G5② 支持编辑回调）
        subPaged.addPage(createAnniversaryPage()); // 页 3：纪念日

        return subPaged;
    }

    // ==================== 公共标题 ====================

    /** 公共标题行：「每日活跃」（金色居中；编辑模式附加红色标识） */
    private static IWidget createContainerTitle(SignInEditCallback editCallback) {
        return new TextWidget<>(IKey.dynamic(() -> {
            String text = NekoVendingTheme.text("signin.title");
            if (editCallback != null && editCallback.isEditMode()) {
                text += EnumChatFormatting.RED + NekoVendingTheme.text("signin.edit_tag");
            }
            return text;
        })).pos(0, 2)
            .size(PAGE_WIDTH, 12)
            .textAlign(Alignment.Center)
            .shadow(false);
    }

    // ==================== 页 0：每月签到 ====================

    /**
     * 每月签到页：月历（6 行 7 列）+ 状态行 + 签到按钮 + 结果提示
     * <p>
     * v1.7.6 拆页后本页只保留日历与签到按钮（连续奖励预览移至页 1），
     * 全部内容收进页内 Y≤{@link #INNER_HEIGHT}，不再被背包行遮挡。
     */
    private static IWidget createCalendarPage(SignInEditCallback editCallback) {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);

        view.child(createMonthTitle()); // 月份标题（yyyy年M月）
        view.child(createStatusInfo()); // 累计/连续天数
        view.child(createWeekdayHeader()); // 星期表头
        view.child(createCalendarGrid(editCallback)); // 42 日期格（编辑模式可点击逐日编辑）
        view.child(createResultMessage()); // 签到结果提示（限时）
        view.child(createSignInButton(editCallback)); // 签到按钮（编辑模式拦截）
        view.child(createGlobalEditButton(editCallback)); // 全局配置按钮（仅编辑模式显示）

        return view;
    }

    /** 月份标题：「签到日历 yyyy年M月」（随服务端日期跨月自动刷新） */
    private static IWidget createMonthTitle() {
        return new TextWidget<>(IKey.dynamic(() -> {
            MonthInfo mi = getMonthInfo();
            return NekoVendingTheme.text("signin.month_title", mi.year, mi.month);
        })).pos(0, 0)
            .color(0xff814519)
            .size(PAGE_WIDTH, 10)
            .textAlign(Alignment.Center)
            .shadow(false);
    }

    /** 状态行：累计签到 X 天 · 连续签到 Y 天 */
    private static IWidget createStatusInfo() {
        return new NekoSingleLineTextWidget(
            IKey.dynamic(
                () -> NekoVendingTheme.text("signin.status_total", SignInClientData.getTotalDays()) + " · "
                    + NekoVendingTheme.text("signin.status_streak", SignInClientData.getConsecutiveDays()))).pos(0, 12)
                        .color(0xff6c411d)
                        .scale(0.9f)
                        .size(PAGE_WIDTH, 10)
                        .textAlign(Alignment.Center)
                        .shadow(false);
    }

    /** 星期表头：一~日，逐列对齐日期格（v1.7.6 G4：深灰替代 GRAY，浅灰面板上 GRAY 过淡不可读） */
    private static IWidget createWeekdayHeader() {
        ParentWidget<?> header = new ParentWidget<>().pos(0, WEEKDAY_Y)
            .size(PAGE_WIDTH, 9);
        for (int i = 0; i < CAL_COLS; i++) {
            final int col = i;
            int x = CAL_X + i * (CELL_SIZE + CELL_GAP);
            header.child(
                new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text(WEEKDAY_KEYS[col]))).pos(x, 0)
                    .size(CELL_SIZE, 9)
                    .textAlign(Alignment.Center)
                    .scale(0.75f)
                    .color(NekoVendingTheme.INK)
                    .shadow(false));
        }
        return header;
    }

    /**
     * 日历网格：42 格（6 行 × 7 列）
     * <p>
     * 每格四层（按添加顺序绘制）：格底纹理（动态）→ 猫爪印章（已签到时叠加）→ 日期数字
     * → 交互热区（tooltip 奖励预览；v1.7.8 任务6 起编辑模式下点击打开逐日奖励编辑）。
     * 日期分配依赖当月 1 号的星期偏移，
     * 不属于当月的格子渲染为空（无纹理、无数字、无热区）。
     */
    private static IWidget createCalendarGrid(SignInEditCallback editCallback) {
        ParentWidget<?> grid = new ParentWidget<>().pos(0, 0)
            .size(PAGE_WIDTH, CAL_Y + CAL_ROWS * (CELL_SIZE + CELL_GAP));
        for (int i = 0; i < CAL_CELL_COUNT; i++) {
            final int index = i;
            int col = index % CAL_COLS;
            int row = index / CAL_COLS;
            int x = CAL_X + col * (CELL_SIZE + CELL_GAP);
            int y = CAL_Y + row * (CELL_SIZE + CELL_GAP);

            // 第 1 层：格底（普通/已签/今日/今日可领阶梯 四种纹理动态切换）
            grid.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> cellTexture(index))).pos(x, y)
                    .size(CELL_SIZE, CELL_SIZE));

            // 第 2 层：猫爪印章（仅已签到格显示，淡印不遮挡日期）
            Widget<?> stamp = new IDrawable.DrawableWidget(STAMP).pos(x + 2, y + 2)
                .size(16, 16);
            stamp.setEnabledIf(w -> {
                String date = cellDate(index);
                return !date.isEmpty() && SignInClientData.hasSigned(date);
            });
            grid.child(stamp);

            // 第 3 层：日期数字（颜色随格状态变化，顶层保证可读）
            grid.child(
                new TextWidget<>(IKey.dynamic(() -> getMonthInfo().labels[index])).pos(x, y)
                    .size(CELL_SIZE, CELL_SIZE)
                    .textAlign(Alignment.Center)
                    .scale(0.9f)
                    .color(() -> cellTextColor(index))
                    .shadow(false));

            // 第 4 层：交互热区（tooltip 展示当日奖励预览；编辑模式点击打开逐日编辑面板）
            ButtonWidget<?> cellHitbox = new ButtonWidget<>().pos(x, y)
                .size(CELL_SIZE, CELL_SIZE)
                .background(IDrawable.EMPTY)
                .hoverBackground((context, dx, dy, w, h, theme) -> {
                    GuiDraw.drawRect(dx + 1, dy, w - 2, 1, NekoVendingTheme.GOLD);
                    GuiDraw.drawRect(dx + 1, dy + h - 1, w - 2, 1, NekoVendingTheme.GOLD);
                    GuiDraw.drawRect(dx, dy + 1, 1, h - 2, NekoVendingTheme.GOLD);
                    GuiDraw.drawRect(dx + w - 1, dy + 1, 1, h - 2, NekoVendingTheme.GOLD);
                })
                .tooltipBuilder(t -> buildDayCellTooltip(t, index, editCallback))
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    if (mouse == 0 && editCallback != null && editCallback.isEditMode()) {
                        String date = cellDate(index);
                        if (!date.isEmpty()) {
                            editCallback.onEditDayRewardRequested(date);
                            return true;
                        }
                    }
                    return false;
                });
            // 非当月空格无交互（折叠隐藏，避免遮挡相邻格的渲染与点击）
            cellHitbox.setEnabledIf(w -> !cellDate(index).isEmpty());
            grid.child(cellHitbox);
        }
        return grid;
    }

    /**
     * 构建日期格 Tooltip（v1.7.8 任务6：当日奖励预览 + 编辑提示）
     * <p>
     * 展示该日生效奖励（逐日覆盖优先，否则按工作日/周末默认）；
     * 默认奖励且递增开关开启时附递增说明；编辑模式附点击编辑提示。
     *
     * @param t            Tooltip 对象
     * @param index        格子索引（0..41）
     * @param editCallback 编辑模式回调
     */
    private static void buildDayCellTooltip(RichTooltip t, int index, SignInEditCallback editCallback) {
        String date = cellDate(index);
        if (date.isEmpty()) return;
        MonthInfo mi = getMonthInfo();
        int day = Integer.parseInt(date.substring(8));
        boolean weekend = DailySignInConfig.isWeekend(date);
        t.addLine(
            IKey.str(
                EnumChatFormatting.GOLD + NekoVendingTheme
                    .text(weekend ? "signin.day_header_weekend" : "signin.day_header_weekday", mi.month, day)));
        // 奖励读客户端缓存（服务端同步快照优先）
        boolean overridden = SignInClientData.hasDayOverride(date);
        SignInReward reward = SignInClientData.getEffectiveDayReward(date);
        // v1.7.29 统一文案为「奖励：」，覆盖/默认状态改用颜色区分
        if (overridden) {
            t.addLine(
                IKey.str(
                    EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.reward_label", buildRewardText(reward))));
        } else {
            t.addLine(
                IKey.str(
                    EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.reward_label", buildRewardText(reward))));
            // 递增提示：仅默认奖励参与递增（覆盖天不递增）
            if (SignInClientData.isIncrementEnabled()) {
                t.addLine(IKey.str(EnumChatFormatting.DARK_GRAY + NekoVendingTheme.text("signin.increment_hint")));
            }
        }
        // v1.7.29 物品奖励逐行列出明细
        addRewardItemLines(t, reward);
        if (editCallback != null && editCallback.isEditMode()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.edit_day_hint")));
        }
    }

    /** 签到结果提示（限时 {@link #RESULT_DISPLAY_MS} 毫秒，超时自动消失） */
    private static IWidget createResultMessage() {
        return new TextWidget<>(IKey.dynamic(() -> {
            int result = SignInClientData.getLastResult();
            if (result == SignInClientData.RESULT_NONE) return "";
            if (System.currentTimeMillis() - SignInClientData.getLastResultTimeMs() > RESULT_DISPLAY_MS) {
                return "";
            }
            switch (result) {
                case SignInClientData.RESULT_SUCCESS -> {
                    String currency = SignInClientData.getEffectiveDayReward(SignInClientData.getToday())
                        .getCurrencyId();
                    String coin = NekoVendingTheme.coinName(currency, NekoCurrencyRegistrar.getDisplayName(currency));
                    String msg = SignInClientData.getLastResultReward() > 0 && !currency.isEmpty()
                        ? NekoVendingTheme.text("signin.result_success", SignInClientData.getLastResultReward(), coin)
                        : NekoVendingTheme.text("signin.signed_btn");
                    if (SignInClientData.getLastResultTierDays() > 0) {
                        msg += NekoVendingTheme.text("signin.result_tier", SignInClientData.getLastResultTierDays());
                    }
                    return msg;
                }
                case SignInClientData.RESULT_ALREADY_SIGNED -> {
                    return NekoVendingTheme.text("signin.result_already");
                }
                default -> {
                    return NekoVendingTheme.text("signin.result_failed");
                }
            }
        })).pos(0, RESULT_Y)
            .size(PAGE_WIDTH, BTN_Y - RESULT_Y)
            .scale(0.75f)
            .textAlign(Alignment.Center)
            .shadow(false);
    }

    /**
     * 签到按钮
     * <p>
     * 未签到时可点击：通过 {@link SignInNetworkManager#sendSignInRequest()} 向服务端发请求，
     * 结果由服务端同步包回推并刷新本页（含结果提示条）。
     * 已签到后按钮文字变灰且点击无效；tooltip 展示今日可得奖励预览。
     * <p>
     * <b>编辑模式</b>（v1.7.0 目标 4）：点击被拦截（禁止常规签到交互），
     * tooltip 提示处于编辑模式。
     *
     * @param editCallback 编辑模式回调；null 表示不支持编辑模式
     */
    private static IWidget createSignInButton(SignInEditCallback editCallback) {
        return new ButtonWidget<>().pos((PAGE_WIDTH - BTN_W) / 2, BTN_Y)
            .size(BTN_W, BTN_H)
            .background(NekoVendingTheme.face(() -> false, () -> signInAvailable(editCallback), false))
            .hoverBackground(NekoVendingTheme.face(() -> false, () -> signInAvailable(editCallback), true))
            .overlay(
                IKey.dynamic(
                    () -> SignInClientData.hasSignedToday() ? NekoVendingTheme.text("signin.signed_btn")
                        : NekoVendingTheme.text("signin.sign_btn"))
                    .color(() -> signInAvailable(editCallback) ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                    .shadow(false))
            .tooltipBuilder(t -> {
                // 编辑模式：仅提示，不展示奖励预览
                if (editCallback != null && editCallback.isEditMode()) {
                    t.addLine(IKey.str(EnumChatFormatting.RED + NekoVendingTheme.text("signin.edit_disabled")));
                    t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.edit_disabled_hint")));
                    return;
                }
                if (SignInClientData.hasSignedToday()) {
                    t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.signed_tooltip")));
                } else {
                    int nextConsec = SignInClientData.getConsecutiveDays() + 1;
                    String today = SignInClientData.getToday();
                    // v1.7.8 任务6：每日货币量预览走新口径（覆盖天不递增；默认奖励按开关递增）
                    int reward = SignInClientData.calculateDayCurrency(today, nextConsec);
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text("signin.sign_tooltip")));
                    SignInReward dayReward = SignInClientData.getEffectiveDayReward(today);
                    String currency = dayReward.getCurrencyId();
                    if (reward > 0 && !currency.isEmpty()) {
                        String coin = NekoVendingTheme
                            .coinName(currency, NekoCurrencyRegistrar.getDisplayName(currency));
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.GRAY
                                    + NekoVendingTheme.text("signin.daily_reward_preview", reward, coin, nextConsec)));
                    }
                    // 当日物品奖励预览（覆盖/默认奖励中的物品列表）
                    addRewardItemLines(t, dayReward);
                    // 连续阶梯触发提示
                    SignInRewardTier tier = SignInClientData.getTriggeredTier(nextConsec);
                    if (tier != null && !SignInClientData.hasClaimedTier(tier.getRequiredDays())) {
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.GOLD
                                    + NekoVendingTheme.text("signin.trigger_streak_tier", tier.getRequiredDays())));
                    }
                    // v1.7.8 任务5：累计阶梯触发提示（累计天数签到后 +1）
                    SignInRewardTier cumTier = SignInClientData
                        .getTriggeredCumulativeTier(SignInClientData.getTotalDays() + 1);
                    if (cumTier != null && !SignInClientData.hasClaimedCumulativeTier(cumTier.getRequiredDays())) {
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.GOLD
                                    + NekoVendingTheme.text("signin.trigger_cum_tier", cumTier.getRequiredDays())));
                    }
                }
            })
            .tooltipAutoUpdate(true)
            .onMouseTapped(mouse -> {
                // 编辑模式：拦截签到交互（禁止常规操作）
                if (editCallback != null && editCallback.isEditMode()) {
                    return mouse == 0;
                }
                // 仅左键且今日未签到时发请求；服务端兜底重复校验，双击安全
                if (mouse == 0 && !SignInClientData.hasSignedToday()) {
                    SignInNetworkManager.sendSignInRequest();
                    return true;
                }
                return false;
            });
    }

    private static boolean signInAvailable(SignInEditCallback editCallback) {
        return !SignInClientData.hasSignedToday() && (editCallback == null || !editCallback.isEditMode());
    }

    /**
     * 「全局配置」按钮（仅编辑模式显示）
     * <p>
     * 点击通过 {@link SignInEditCallback#onEditGlobalRequested()} 打开每月全局编辑面板
     * （递增开关/系数 + 工作日/周末默认奖励）。非编辑模式下按钮隐藏（setEnabledIf 动态折叠）。
     *
     * @param editCallback 编辑模式回调；null 时按钮恒隐藏
     */
    private static IWidget createGlobalEditButton(SignInEditCallback editCallback) {
        ButtonWidget<?> button = new ButtonWidget<>().pos((PAGE_WIDTH - BTN_W) / 2 + BTN_W + 6, BTN_Y)
            .size(46, BTN_H)
            .background(NekoGuiTextures.TEXT_FIELD_BACKGROUND)
            .overlay(IKey.dynamic(() -> NekoVendingTheme.text("signin.global_btn")))
            .tooltipBuilder(t -> {
                t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text("signin.global_tip_title")));
                t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.global_tip_desc")));
            })
            .tooltipAutoUpdate(true)
            .onMouseTapped(mouse -> {
                if (mouse == 0 && editCallback != null && editCallback.isEditMode()) {
                    editCallback.onEditGlobalRequested();
                    return true;
                }
                return false;
            });
        // 仅编辑模式显示（非编辑模式折叠隐藏，回调为 null 时恒隐藏）
        button.setEnabledIf(w -> editCallback != null && editCallback.isEditMode());
        return button;
    }

    // ==================== 页 1：连续签到 ====================

    /**
     * 连续签到页：连续进度文本/进度条 + 连续阶梯预览 + 累计签到区块（v1.7.8 任务5）
     * <p>
     * v1.7.6 自日历页底部拆出独立成页（原区域底 254 被背包行遮挡），
     * 领取逻辑不变：达成连续/累计天数后签到自动发放，无需手动领取。
     * <p>
     * 布局（页内局部 Y）：连续标题 0 → 连续进度文本 {@value #PROGRESS_LABEL_Y} → 进度条
     * {@value #PROGRESS_Y} → 连续阶梯网格 {@value #TIER_Y} → 累计标题 {@value #CUM_TITLE_Y}
     * → 累计进度文本 {@value #CUM_LABEL_Y} → 累计阶梯网格 {@value #CUM_TIER_Y}
     * → 规则说明 {@link #NOTE_Y} 起两行。
     */
    private static IWidget createConsecutivePage(SignInEditCallback editCallback) {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);

        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.streak_title"))).pos(0, 0)
                .size(PAGE_WIDTH, 10)
                .textAlign(Alignment.Center)
                .shadow(false));
        view.child(createProgressLabel()); // 连续进度文本
        view.child(createProgressBar()); // 连续进度条
        view.child(createTierGrid(editCallback, false)); // 连续阶梯预览（编辑模式可点击）

        // ---- v1.7.8 任务5：累计签到区块（连续区块下方） ----
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.cum_title"))).pos(0, CUM_TITLE_Y)
                .size(PAGE_WIDTH, 10)
                .textAlign(Alignment.Center)
                .shadow(false));
        view.child(createCumulativeProgressLabel()); // 累计进度文本
        view.child(createTierGrid(editCallback, true)); // 累计阶梯预览（编辑模式可点击）

        // 规则说明（静态；v1.7.6 G4 自 GRAY 调深为 0xff674627，浅灰面板上 GRAY 过淡）
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.tier_rule_1"))).pos(0, NOTE_Y)
                .size(PAGE_WIDTH, 9)
                .textAlign(Alignment.Center)
                .scale(0.75f)
                .color(0xff674627)
                .shadow(false));
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.tier_rule_2"))).pos(0, NOTE_Y + 10)
                .size(PAGE_WIDTH, 9)
                .textAlign(Alignment.Center)
                .scale(0.75f)
                .color(0xff674627)
                .shadow(false));

        return view;
    }

    /**
     * 累计进度文本：当前累计天数与下一累计阶梯差距（v1.7.8 任务5）
     * <p>
     * 配色与 {@link #createProgressLabel()} 一致（主体深灰 + 差距天数 GOLD 高亮）。
     */
    private static IWidget createCumulativeProgressLabel() {
        return new NekoSingleLineTextWidget(IKey.dynamic(() -> {
            int total = SignInClientData.getTotalDays();
            // 读客户端缓存（服务端同步快照优先）
            SignInRewardTier next = SignInClientData.getNextCumulativeTier(total);
            if (SignInClientData.getCumulativeTiers()
                .isEmpty()) return NekoVendingTheme.text("signin.status_total", total);
            if (next == null) {
                return NekoVendingTheme.text("signin.cum_all_done", total);
            }
            String remain = String.valueOf(next.getRequiredDays() - total);
            return NekoVendingTheme.text("signin.cum_progress", total, next.getRequiredDays(), remain);
        })).pos(0, CUM_LABEL_Y)
            .size(PAGE_WIDTH, 10)
            .scale(.8f)
            .textAlign(Alignment.Center)
            .color(NekoVendingTheme.INK)
            .shadow(false);
    }

    /**
     * 连续进度文本：当前连续天数与下一阶梯差距
     * <p>
     * v1.7.6 G4：主体自 GRAY 调深（NekoVendingTheme.INK，浅灰面板上 GRAY 过淡不可读）；
     * 差距天数高亮自 YELLOW 改 GOLD（亮黄在浅底上过淡）。
     */
    private static IWidget createProgressLabel() {
        return new NekoSingleLineTextWidget(IKey.dynamic(() -> {
            int consecutive = SignInClientData.getConsecutiveDays();
            // 读客户端缓存（服务端同步快照优先），不直接读本地配置
            SignInRewardTier next = SignInClientData.getNextTier(consecutive);
            if (SignInClientData.getRewardTiers()
                .isEmpty()) return NekoVendingTheme.text("signin.status_streak", consecutive);
            if (next == null) {
                return NekoVendingTheme.text("signin.streak_all_done", consecutive);
            }
            String remain = String.valueOf(next.getRequiredDays() - consecutive);
            return NekoVendingTheme.text("signin.streak_progress", consecutive, next.getRequiredDays(), remain);
        })).pos(0, PROGRESS_LABEL_Y)
            .size(PAGE_WIDTH, 10)
            .scale(.8f)
            .textAlign(Alignment.Center)
            .color(NekoVendingTheme.INK)
            .shadow(false);
    }

    /**
     * 连续进度条（GuiDraw 自绘：深色底 + 金色填充）
     * <p>
     * 全部阶梯达成后恒为满格。
     */
    private static IWidget createProgressBar() {
        return new IDrawable.DrawableWidget((context, x, y, w, h, theme) -> {
            int consecutive = SignInClientData.getConsecutiveDays();
            // 读客户端缓存（服务端同步快照优先）
            SignInRewardTier next = SignInClientData.getNextTier(consecutive);
            if (SignInClientData.getRewardTiers()
                .isEmpty()) return;
            float progress = next == null ? 1f : Math.min(1f, consecutive / (float) next.getRequiredDays());
            GuiDraw.drawRect(x, y, w, h, COLOR_PROGRESS_BG);
            int fillW = Math.round((w - 2) * progress);
            if (fillW > 0) {
                GuiDraw.drawRect(x + 1, y + 1, fillW, h - 2, COLOR_PROGRESS_FILL);
            }
        }).pos(PROGRESS_X, PROGRESS_Y)
            .size(PROGRESS_W, 5);
    }

    /**
     * 阶梯奖励预览网格：8×2 共 16 个物品槽（v1.7.8 任务5 泛化：连续/累计共用）
     * <p>
     * 每个槽位实时读取 {@link SignInClientData#getRewardTiers()}（连续）或
     * {@link SignInClientData#getCumulativeTiers()}（累计）动态渲染对应阶梯的第一个物品奖励；
     * 纯货币档使用原物品图标，悬停列出全部奖励内容。
     * <p>
     * <b>编辑模式</b>：已有阶梯槽点击打开编辑面板；空槽点击打开新增面板（null 回调）。
     *
     * @param editCallback 编辑模式回调
     * @param cumulative   true=累计阶梯网格（{@link #CUM_TIER_Y}）；false=连续阶梯网格（{@link #TIER_Y}）
     */
    private static IWidget createTierGrid(SignInEditCallback editCallback, boolean cumulative) {
        // 图标、日期和热区一起居中，配置同步或切换编辑态时由 MUI 重排。
        Flow grid = Flow.row()
            .pos(0, cumulative ? CUM_TIER_Y : TIER_Y)
            .size(PAGE_WIDTH, TIER_GRID_H)
            .mainAxisAlignment(Alignment.MainAxis.CENTER)
            .childPadding(TIER_SLOT_GAP)
            .wrap()
            .crossAxisChildPadding(TIER_SLOT_GAP)
            .collapseDisabledChild();
        IDrawable coin = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.NEKO_ID);
        IDrawable shimmer = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID);
        for (int i = 0; i < TIER_SLOT_COUNT; i++) {
            grid.child(createTierSlot(i, editCallback, cumulative, coin, shimmer));
        }
        return grid;
    }

    private static IWidget createTierSlot(int slotIndex, SignInEditCallback editCallback, boolean cumulative,
        IDrawable coin, IDrawable shimmer) {
        ParentWidget<?> slot = new ParentWidget<>().size(TIER_SLOT_SIZE, TIER_SLOT_SIZE + TIER_LABEL_H);
        // 只在档位替换时解析注册名、NBT，缓存生命周期与当前槽位一致。
        class TierPreview implements IDrawable {

            private SignInRewardTier previous;
            private ItemStack stack;
            private String amountLabel;

            @Override
            public void draw(GuiContext context, int x, int y, int w, int h, WidgetTheme theme) {
                SignInRewardTier tier = tierAt(slotIndex, cumulative);
                if (tier != previous) {
                    previous = tier;
                    SignInReward reward = tier == null ? SignInReward.EMPTY : tier.getReward();
                    stack = resolveFirstItemStack(reward);
                    int amount = stack == null ? reward.getCurrencyAmount() : stack.stackSize;
                    amountLabel = amount > 1 ? NumberFormat.AMOUNT_TEXT.format(amount) : null;
                }
                if (tier == null) {
                    NekoVendingTheme.BUTTON.draw(context, x, y, w, h, theme);
                    GuiDraw.drawText("+", x + 6, y + 5, 1f, NekoVendingTheme.INK, false);
                    return;
                }
                boolean claimed = isTierClaimed(tier.getRequiredDays(), cumulative);
                (claimed ? CELL_NORMAL : CELL_SIGNED).draw(context, x, y, w, h, theme);
                SignInReward reward = tier.getReward();
                if (stack != null) {
                    GuiDraw.drawItem(stack, x + 1, y + 1, 16, 16, context.getCurrentDrawingZ());
                } else if (reward.hasCurrency()) {
                    IDrawable icon = NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(reward.getCurrencyId()) ? shimmer
                        : coin;
                    icon.draw(context, x + 1, y + 1, 16, 16, theme);
                } else {
                    GuiDraw.drawText("-", x + 6, y + 5, 1f, NekoVendingTheme.MUTED, false);
                    return;
                }
                if (amountLabel != null) {
                    int width = Math.max(
                        1,
                        TextRenderer.getFontRenderer()
                            .getStringWidth(amountLabel));
                    float scale = Math.min(.75f, (w - 2f) / width);
                    int pixels = (int) Math.ceil(width * scale);
                    GuiDraw.drawRect(x + w - pixels - 2, y + h - 8, pixels + 2, 8, 0xde3b3026);
                    GuiDraw.drawText(amountLabel, x + w - pixels - 1, y + h - 7, scale, 0xffffffff, false);
                }
            }
        }
        slot.child(
            new IDrawable.DrawableWidget(new TierPreview()).pos(0, 0)
                .size(TIER_SLOT_SIZE, TIER_SLOT_SIZE));
        BooleanSupplier claimed = () -> {
            SignInRewardTier tier = tierAt(slotIndex, cumulative);
            return tier != null && isTierClaimed(tier.getRequiredDays(), cumulative);
        };
        slot.child(new NekoSingleLineTextWidget(IKey.dynamic(() -> {
            SignInRewardTier tier = tierAt(slotIndex, cumulative);
            return tier == null ? "" : String.valueOf(tier.getRequiredDays());
        })).pos(0, TIER_SLOT_SIZE)
            .size(TIER_SLOT_SIZE, TIER_LABEL_H)
            .textAlign(Alignment.Center)
            .scale(0.9f)
            .background(
                (context, x, y, w, h, theme) -> {
                    if (claimed.getAsBoolean()) GuiDraw.drawRect(x + 1, y, w - 2, h, 0xff835228);
                })
            .color(() -> claimed.getAsBoolean() ? 0xfffff1d2 : 0xff69411f)
            .shadow(false));

        // 点击区域（编辑模式：已有阶梯→编辑面板，空槽→新增面板；非编辑模式仅 tooltip）
        ButtonWidget<?> hitbox = new ButtonWidget<>().pos(0, 0)
            .size(TIER_SLOT_SIZE, TIER_SLOT_SIZE + TIER_LABEL_H)
            .background(IDrawable.EMPTY)
            .hoverBackground((context, x, y, w, h, theme) -> GuiDraw.drawRect(x, y, w, h, 0x40ffbf54))
            .tooltipBuilder(t -> buildTierSlotTooltip(t, slotIndex, editCallback, cumulative))
            .tooltipAutoUpdate(true)
            .onMouseTapped(mouse -> {
                if (mouse == 0 && editCallback != null && editCallback.isEditMode()) {
                    SignInRewardTier tier = tierAt(slotIndex, cumulative);
                    // tier 为 null 时表示「+」新增槽（回调 null 打开新增面板）
                    if (cumulative) {
                        editCallback.onEditCumulativeTierRequested(tier);
                    } else {
                        editCallback.onEditTierRequested(tier);
                    }
                    return true;
                }
                return false;
            });
        slot.child(hitbox);
        slot.setEnabledIf(w -> {
            int count = cumulative ? SignInClientData.getCumulativeTiers()
                .size()
                : SignInClientData.getRewardTiers()
                    .size();
            return slotIndex < count || (slotIndex == count && editCallback != null && editCallback.isEditMode());
        });
        return slot;
    }

    /**
     * 构建阶梯槽位的 Tooltip（v1.7.8 任务5 泛化：连续/累计共用 + 奖励明细逐行列出）
     *
     * @param slotIndex    槽位索引
     * @param editCallback 编辑模式回调
     * @param cumulative   true=累计阶梯槽；false=连续阶梯槽
     */
    private static void buildTierSlotTooltip(RichTooltip t, int slotIndex, SignInEditCallback editCallback,
        boolean cumulative) {
        SignInRewardTier tier = tierAt(slotIndex, cumulative);
        if (tier == null) {
            if (editCallback != null && editCallback.isEditMode()) {
                t.addLine(
                    IKey.str(
                        EnumChatFormatting.YELLOW + NekoVendingTheme
                            .text(cumulative ? "signin.edit_add_cum_tier" : "signin.edit_add_streak_tier")));
            } else {
                t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.no_tier_reward")));
            }
            return;
        }
        t.addLine(
            IKey.str(
                EnumChatFormatting.GOLD + NekoVendingTheme.text(
                    cumulative ? "signin.cum_tier_header" : "signin.streak_tier_header",
                    tier.getRequiredDays())));
        // 奖励明细：货币一行 + 物品逐行（统一奖励模型）
        addRewardLines(t, tier.getReward());
        if (editCallback != null && editCallback.isEditMode()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.edit_tier_hint")));
        } else if (isTierClaimed(tier.getRequiredDays(), cumulative)) {
            t.addLine(
                IKey.str(
                    EnumChatFormatting.GOLD
                        + NekoVendingTheme.text(cumulative ? "signin.cum_claimed" : "signin.streak_claimed")));
        } else {
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.tier_auto_grant")));
        }
    }

    /** 按索引取阶梯奖励（cumulative 选择连续/累计列表；越界返回 null） */
    private static SignInRewardTier tierAt(int index, boolean cumulative) {
        List<SignInRewardTier> tiers = cumulative ? SignInClientData.getCumulativeTiers()
            : SignInClientData.getRewardTiers();
        return index >= 0 && index < tiers.size() ? tiers.get(index) : null;
    }

    /** 指定阶梯天数是否已领取（连续=当月口径；累计=永久口径） */
    private static boolean isTierClaimed(int days, boolean cumulative) {
        return cumulative ? SignInClientData.hasClaimedCumulativeTier(days) : SignInClientData.hasClaimedTier(days);
    }

    /**
     * 将奖励中的首个有效物品解析为显示用 ItemStack（v1.7.8 统一奖励模型）
     * <p>
     * 遍历 {@link SignInReward#getItems()} 取第一个非空条目解析；无有效物品或解析失败返回 null。
     *
     * @param reward 统一奖励模型
     * @return 物品栈（含 NBT），无物品/解析失败返回 null
     */
    private static ItemStack resolveFirstItemStack(SignInReward reward) {
        if (reward == null) return null;
        for (RewardItem item : reward.getItems()) {
            if (item == null || item.isEmpty()) continue;
            ItemStack stack = resolveRewardItemStack(item);
            if (stack != null) return stack;
        }
        return null;
    }

    /**
     * 将奖励物品条目解析为显示用 ItemStack（物品 ID + meta + NBT）
     *
     * @param rewardItem 奖励物品条目
     * @return 物品栈（含 NBT），解析失败返回 null
     */
    private static ItemStack resolveRewardItemStack(RewardItem rewardItem) {
        if (rewardItem == null || rewardItem.isEmpty()) return null;
        String[] parts = rewardItem.getItemId()
            .split(":");
        if (parts.length != 2) return null;
        Item item = cpw.mods.fml.common.registry.GameRegistry.findItem(parts[0], parts[1]);
        if (item == null) return null;
        ItemStack stack = new ItemStack(item, Math.max(1, rewardItem.getAmount()), rewardItem.getMeta());
        NBTTagCompound nbt = NbtBase64Util.nbtFromBase64(rewardItem.getNbtBase64());
        if (nbt != null) {
            // v1.7.7 G5①：copy() 返回 NBTBase，需强转为 NBTTagCompound 再写入物品
            stack.setTagCompound((NBTTagCompound) nbt.copy());
        }
        return stack;
    }

    // ==================== 页 2：每日在线 ====================

    /**
     * 每日在线页：今日在线时长 + 档位奖励领取
     * <p>
     * 档位列表读取 {@link SignInClientData#getOnlineRewardTiers()}（服务端配置快照优先），
     * 最多显示 {@value #ONLINE_MAX_ROWS} 行；领取动作经
     * {@link SignInNetworkManager#sendClaimOnline(int)} 发服务端权威校验
     * （达成校验 + 防重），结果由同步包回推刷新。
     * <p>
     * <b>v1.7.7 G5②</b>：编辑模式下档位行整行可点击，通过
     * {@link SignInEditCallback#onEditOnlineTierRequested} 打开在线档位编辑面板。
     *
     * @param editCallback 编辑模式回调；null 表示不支持编辑模式
     */
    private static IWidget createOnlinePage(SignInEditCallback editCallback) {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);

        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.online_title"))).pos(0, 0)
                .size(PAGE_WIDTH, 10)
                .textAlign(Alignment.Center)
                .shadow(false));

        // 今日在线时长（动态：服务端每分钟累计同步）
        view.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> NekoVendingTheme
                        .text("signin.online_today", formatDuration(SignInClientData.getOnlineSecondsToday()))))
                            .pos(0, ONLINE_STATUS_Y)
                            .size(PAGE_WIDTH, 10)
                            .textAlign(Alignment.Center)
                            .shadow(false));

        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.no_tier_reward")))
                .pos(0, INNER_HEIGHT / 2 - 5)
                .size(PAGE_WIDTH, 10)
                .textAlign(Alignment.Center)
                .color(NekoVendingTheme.MUTED)
                .shadow(false)
                .setEnabledIf(
                    w -> SignInClientData.getOnlineRewardTiers()
                        .isEmpty()));

        Flow rows = Flow.column()
            .pos(0, ONLINE_ROW_Y)
            .size(PAGE_WIDTH, ONLINE_MAX_ROWS * ONLINE_ROW_H)
            .mainAxisAlignment(Alignment.MainAxis.CENTER)
            .collapseDisabledChild();
        for (int i = 0; i < ONLINE_MAX_ROWS; i++) {
            rows.child(createOnlineTierRow(i, editCallback));
        }
        view.child(rows);

        // 规则说明（静态灰字）
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.online_rule"))).pos(0, INNER_HEIGHT - 22)
                .size(PAGE_WIDTH, 20)
                .textAlign(Alignment.Center)
                .scale(0.75f)
                .shadow(false));

        return view;
    }

    /**
     * 在线档位行：宝箱图标 + 条件/奖励文本 + 领取按钮
     * <p>
     * <b>v1.7.7 G5②</b>：编辑模式下整行变为可点击编辑入口；非编辑模式下领取按钮行为不变。
     *
     * @param index        档位索引（{@link SignInClientData#getOnlineRewardTiers()} 列表序）
     * @param editCallback 编辑模式回调；null 表示不支持编辑模式
     */
    private static IWidget createOnlineTierRow(final int index, SignInEditCallback editCallback) {
        ParentWidget<?> row = new ParentWidget<>().size(PAGE_WIDTH, ONLINE_ROW_H)
            .setEnabledIf(w -> onlineTier(index) != null);
        BooleanSupplier editing = () -> editCallback != null && editCallback.isEditMode();
        BooleanSupplier active = () -> editing.getAsBoolean() || canClaimOnline(onlineTier(index));

        // 宝箱图标（按档位序选取小/中/大宝箱）
        row.child(
            new IDrawable.DrawableWidget(onlineChestFor(index)).pos(4, 2)
                .size(24, 24));

        // 条件文本（在线 X 时间）
        row.child(new TextWidget<>(IKey.dynamic(() -> {
            OnlineTimeRewardTier tier = onlineTier(index);
            return tier == null ? ""
                : NekoVendingTheme.text("signin.online_req", formatDuration(tier.getRequiredSeconds()));
        })).pos(32, 1)
            .size(82, 9)
            .scale(0.8f)
            .color(NekoVendingTheme.INK)
            .shadow(false));

        // 奖励文本（+N 猫猫币 / +物品）
        row.child(new TextWidget<>(IKey.dynamic(() -> {
            OnlineTimeRewardTier tier = onlineTier(index);
            return tier == null ? "" : buildOnlineRewardText(tier);
        })).pos(32, 11)
            .size(82, 16)
            .scale(0.7f)
            .color(0xff824614)
            .shadow(false));

        // 领取按钮（达成且未领取时可点击；文字随状态变化）
        row.child(
            new ButtonWidget<>().pos(PAGE_WIDTH - ONLINE_CLAIM_W - 4, 6)
                .size(ONLINE_CLAIM_W, ONLINE_CLAIM_H)
                .background(NekoVendingTheme.face(() -> false, active, false))
                .hoverBackground(NekoVendingTheme.face(() -> false, active, true))
                .overlay(
                    IKey.dynamic(
                        () -> editing.getAsBoolean() ? NekoVendingTheme.text("signin.btn_edit")
                            : onlineClaimButtonText(index))
                        .color(() -> active.getAsBoolean() ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                        .shadow(false))
                .tooltipBuilder(t -> buildOnlineTierTooltip(t, index, editCallback))
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    OnlineTimeRewardTier tier = onlineTier(index);
                    // 编辑模式：点击领取按钮也打开编辑面板（与整行点击口径一致）
                    if (mouse == 0 && editCallback != null && editCallback.isEditMode()) {
                        if (tier != null) {
                            editCallback.onEditOnlineTierRequested(tier);
                            return true;
                        }
                        return false;
                    }
                    // 非编辑模式：仅左键 + 达成 + 未领取时发请求；服务端兜底重复校验，双击安全
                    if (mouse == 0 && canClaimOnline(tier)) {
                        SignInNetworkManager.sendClaimOnline(index);
                        return true;
                    }
                    return false;
                }));

        // 领取按钮外的区域也可查看完整奖励，仅在编辑态响应点击
        ButtonWidget<?> rowHitbox = new ButtonWidget<>().pos(0, 0)
            .size(PAGE_WIDTH - ONLINE_CLAIM_W - 4, ONLINE_ROW_H)
            .background(IDrawable.EMPTY)
            .hoverBackground(
                (context, x, y, w, h, theme) -> {
                    if (editing.getAsBoolean()) GuiDraw.drawRect(x, y, w, h, 0x30ffbf54);
                })
            .tooltipBuilder(t -> buildOnlineTierTooltip(t, index, editCallback))
            .tooltipAutoUpdate(true)
            .onMouseTapped(mouse -> {
                if (mouse == 0 && editCallback != null && editCallback.isEditMode()) {
                    OnlineTimeRewardTier tier = onlineTier(index);
                    if (tier != null) {
                        editCallback.onEditOnlineTierRequested(tier);
                        return true;
                    }
                }
                return false;
            });
        row.child(rowHitbox);

        return row;
    }

    private static boolean canClaimOnline(OnlineTimeRewardTier tier) {
        return tier != null && !SignInClientData.hasClaimedOnlineTier(tier.getRequiredSeconds())
            && SignInClientData.getOnlineSecondsToday() >= tier.getRequiredSeconds();
    }

    /**
     * 构建在线档位行 Tooltip（v1.7.7 G5②）
     *
     * @param t            Tooltip 对象
     * @param index        档位索引
     * @param editCallback 编辑模式回调
     */
    private static void buildOnlineTierTooltip(RichTooltip t, int index, SignInEditCallback editCallback) {
        OnlineTimeRewardTier tier = onlineTier(index);
        if (tier == null) return;
        t.addLine(
            IKey.str(
                EnumChatFormatting.GOLD
                    + NekoVendingTheme.text("signin.online_tier_header", formatDuration(tier.getRequiredSeconds()))));
        t.addLine(IKey.str(buildOnlineRewardText(tier)));
        if (tier.hasItemReward()) {
            RewardItem item = new RewardItem(
                tier.getItemRewardId(),
                tier.getItemRewardAmount(),
                tier.getItemRewardMeta(),
                tier.getItemNbt());
            addRewardItemLine(t, item);
        }
        if (editCallback != null && editCallback.isEditMode()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.edit_online_hint")));
            return;
        }
        if (SignInClientData.hasClaimedOnlineTier(tier.getRequiredSeconds())) {
            t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text("signin.online_claimed_today")));
        } else if (SignInClientData.getOnlineSecondsToday() >= tier.getRequiredSeconds()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.online_click_claim")));
        } else {
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.online_locked_hint")));
        }
    }

    /** 构建在线档位奖励文本（货币 + 可选物品标记） */
    private static String buildOnlineRewardText(OnlineTimeRewardTier tier) {
        String coin = NekoVendingTheme
            .coinName(tier.getCurrencyId(), NekoCurrencyRegistrar.getDisplayName(tier.getCurrencyId()));
        String text = tier.getCurrencyAmount() > 0 ? "+" + tier.getCurrencyAmount() + " " + coin : "";
        if (tier.hasItemReward()) {
            text += (text.isEmpty() ? "" : " ") + NekoVendingTheme.text("signin.plus_item");
        }
        return text.isEmpty() ? NekoVendingTheme.text("signin.no_reward") : text;
    }

    /** 领取按钮文字：已领取 / 领取 / 未达成 */
    private static String onlineClaimButtonText(int index) {
        OnlineTimeRewardTier tier = onlineTier(index);
        if (tier == null) return "";
        if (SignInClientData.hasClaimedOnlineTier(tier.getRequiredSeconds())) {
            return NekoVendingTheme.text("signin.btn_claimed");
        }
        if (SignInClientData.getOnlineSecondsToday() >= tier.getRequiredSeconds()) {
            return NekoVendingTheme.text("signin.btn_claim");
        }
        return NekoVendingTheme.text("signin.btn_locked");
    }

    /** 按索引取在线档位（越界返回 null，供各行 setEnabledIf 折叠） */
    private static OnlineTimeRewardTier onlineTier(int index) {
        List<OnlineTimeRewardTier> tiers = SignInClientData.getOnlineRewardTiers();
        return index >= 0 && index < tiers.size() ? tiers.get(index) : null;
    }

    /** 按档位序选取宝箱素材（第 1 档小宝箱 / 第 2 档中宝箱 / 其余大宝箱） */
    private static UITexture onlineChestFor(int index) {
        if (index <= 0) return NekoGuiTextures.SIGNIN_CHEST_7;
        if (index == 1) return NekoGuiTextures.SIGNIN_CHEST_14;
        return NekoGuiTextures.SIGNIN_CHEST_30;
    }

    // ==================== 页 3：纪念日 ====================

    /**
     * 纪念日页：首次入服时间（只读）+ 生日配置 + 自定义纪念日列表（增删）
     * <p>
     * 生日与纪念日配置均经 {@link SignInNetworkManager} 发服务端权威校验后落盘
     * （玩家 UUID 维度），同步包回推刷新本页。生日草稿在页面构建时按同步数据初始化，
     * 避免旧草稿覆盖服务端权威值。
     */
    private static IWidget createAnniversaryPage() {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);

        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.anniv_title"))).pos(0, 0)
                .size(PAGE_WIDTH, 10)
                .textAlign(Alignment.Center)
                .shadow(false));

        // 首次入服时间（只读，服务端首次登录自动记录）
        view.child(new TextWidget<>(IKey.dynamic(() -> {
            String firstJoin = SignInClientData.getFirstJoinDate();
            String dateText = (firstJoin.isEmpty() ? NekoVendingTheme.text("signin.unknown") : firstJoin);
            return NekoVendingTheme.text("signin.first_join", dateText);
        })).pos(0, 14)
            .size(PAGE_WIDTH, 10)
            .textAlign(Alignment.Center)
            .shadow(false));

        view.child(createBirthdayRow()); // 生日配置行
        view.child(createAnniversaryList()); // 自定义纪念日列表（5 行 + 删除）
        view.child(createAnniversaryAddRow()); // 添加行（名称/日期/年份 + 添加按钮）

        // 格式说明（静态灰字）
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.anniv_rule"))).pos(0, INNER_HEIGHT - 22)
                .size(PAGE_WIDTH, 20)
                .textAlign(Alignment.Center)
                .scale(0.75f)
                .shadow(false));

        return view;
    }

    /** 生日配置行：标签 + 输入框（MM-dd）+ 保存按钮 */
    private static IWidget createBirthdayRow() {
        ParentWidget<?> row = new ParentWidget<>().pos(0, 30)
            .size(PAGE_WIDTH, FIELD_H + 2);

        row.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.birthday_label"))).pos(18, 3)
                .size(42, 9)
                .scale(0.8f)
                .shadow(false));

        // 第一次同步可能晚于页面构建。仅在尚未编辑时跟随服务端，草稿只属于当前窗口。
        StringValue draft = new StringValue(null);
        TextFieldWidget birthdayField = new TextFieldWidget()
            .value(
                new StringValue.Dynamic(
                    () -> draft.getValue() == null ? SignInClientData.getBirthday() : draft.getValue(),
                    draft::setValue))
            .setMaxLength(MAX_BIRTHDAY_LENGTH);
        birthdayField.pos(62, 0)
            .size(44, FIELD_H);
        birthdayField.tooltipBuilder(t -> {
            t.addLine(IKey.str(NekoVendingTheme.text("signin.birthday_tip_1")));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.birthday_tip_2")));
        });
        birthdayField.tooltipAutoUpdate(true);
        row.child(birthdayField);
        BooleanSupplier valid = () -> AnniversaryEntry.isValidMonthDay(
            birthdayField.getText()
                .trim());

        row.child(
            new ButtonWidget<>().pos(112, 0)
                .size(40, FIELD_H)
                .background(NekoVendingTheme.face(() -> false, valid, false))
                .hoverBackground(NekoVendingTheme.face(() -> false, valid, true))
                .overlay(
                    IKey.dynamic(() -> NekoVendingTheme.text("signin.save_btn"))
                        .color(() -> valid.getAsBoolean() ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                        .shadow(false))
                .tooltipBuilder(
                    t -> t
                        .addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.save_birthday_tip"))))
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    // 客户端预校验格式（服务端仍权威校验，双重防线）
                    if (mouse == 0 && valid.getAsBoolean()) {
                        SignInNetworkManager.sendSetBirthday(
                            birthdayField.getText()
                                .trim());
                        return true;
                    }
                    return false;
                }));

        return row;
    }

    /**
     * 自定义纪念日列表：最多 {@value #ANNIV_MAX_ROWS} 行，每行「名称 · 日期」+ 删除按钮
     * <p>
     * 行数据按索引动态读取 {@link SignInClientData#getAnniversaries()}，
     * 空槽位整体隐藏（setEnabledIf 折叠）。
     */
    private static IWidget createAnniversaryList() {
        ParentWidget<?> list = new ParentWidget<>().pos(0, 48)
            .size(PAGE_WIDTH, ANNIV_ROW_Y - 48 + ANNIV_MAX_ROWS * ANNIV_ROW_H);

        list.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.custom_anniv_label", ANNIV_MAX_ROWS)))
                .pos(4, 0)
                .size(PAGE_WIDTH - 8, 9)
                .scale(0.8f)
                .shadow(false));

        for (int i = 0; i < ANNIV_MAX_ROWS; i++) {
            final int index = i;
            int y = (ANNIV_ROW_Y - 48) + index * ANNIV_ROW_H;

            // 名称过长时悬停查看全文，日期独立右对齐，不挤占删除热区。
            list.child(new NekoSingleLineTextWidget(IKey.dynamic(() -> {
                AnniversaryEntry entry = SignInClientData.anniversaryAt(index);
                return entry == null ? "" : entry.getName();
            })).pos(4, y + 3)
                .size(88, 10)
                .scale(0.8f)
                .setEnabledIf(w -> SignInClientData.anniversaryAt(index) != null));
            list.child(new TextWidget<>(IKey.dynamic(() -> {
                AnniversaryEntry entry = SignInClientData.anniversaryAt(index);
                if (entry == null) return "";
                return entry.getYear() > 0 ? entry.getYear() + "-" + entry.getMonthDay() : entry.getMonthDay();
            })).pos(94, y + 3)
                .size(53, 10)
                .textAlign(Alignment.CenterRight)
                .scale(0.8f)
                .color(NekoVendingTheme.MUTED)
                .shadow(false));

            // 删除按钮（垃圾桶图标，点击发服务端删除请求）
            list.child(
                new ButtonWidget<>().pos(PAGE_WIDTH - 18, y + 2)
                    .size(12, 12)
                    .background(NekoGuiTextures.MAIL_TRASH)
                    .disableHoverBackground()
                    .tooltipBuilder(
                        t -> t.addLine(
                            IKey.str(EnumChatFormatting.RED + NekoVendingTheme.text("signin.delete_anniv_tip"))))
                    .tooltipAutoUpdate(true)
                    .onMouseTapped(mouse -> {
                        if (mouse == 0 && SignInClientData.anniversaryAt(index) != null) {
                            SignInNetworkManager.sendRemoveAnniversary(index);
                            return true;
                        }
                        return false;
                    })
                    .setEnabledIf(w -> SignInClientData.anniversaryAt(index) != null));
        }
        return list;
    }

    private static IWidget fieldLabel(String key, int x, int width) {
        return new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text(key))).pos(x, 0)
            .size(width, 10)
            .scale(0.8f)
            .textAlign(Alignment.Center)
            .color(NekoVendingTheme.MUTED)
            .shadow(false);
    }

    /** 添加行：名称输入 + 日期输入（MM-dd）+ 年份输入（可选）+ 添加按钮 */
    private static IWidget createAnniversaryAddRow() {
        ParentWidget<?> row = new ParentWidget<>().pos(0, ANNIV_ADD_Y - 12)
            .size(PAGE_WIDTH, FIELD_H + 12);
        row.child(fieldLabel("signin.field_name", 4, 62));
        row.child(fieldLabel("signin.field_date", 70, 38));
        row.child(fieldLabel("signin.field_year", 112, 30));
        StringValue nameDraft = new StringValue("");
        StringValue dateDraft = new StringValue("");
        StringValue yearDraft = new StringValue("");

        // 名称输入
        TextFieldWidget nameField = new TextFieldWidget().value(nameDraft)
            .setMaxLength(MAX_ANNIV_NAME_LENGTH);
        nameField.pos(4, 12)
            .size(62, FIELD_H);
        nameField.tooltipBuilder(t -> {
            t.addLine(IKey.str(NekoVendingTheme.text("signin.anniv_name_tip")));
            t.addLine(
                IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.max_chars", MAX_ANNIV_NAME_LENGTH)));
        });
        nameField.tooltipAutoUpdate(true);
        row.child(nameField);

        // 日期输入（MM-dd）
        TextFieldWidget dateField = new TextFieldWidget().value(dateDraft)
            .setMaxLength(MAX_BIRTHDAY_LENGTH);
        dateField.pos(70, 12)
            .size(38, FIELD_H);
        dateField.tooltipBuilder(t -> t.addLine(IKey.str(NekoVendingTheme.text("signin.anniv_date_tip"))));
        dateField.tooltipAutoUpdate(true);
        row.child(dateField);

        // 年份输入（可选，4 位数字）
        TextFieldWidget yearField = new TextFieldWidget().value(yearDraft)
            .setMaxLength(MAX_ANNIV_YEAR_LENGTH);
        yearField.pos(112, 12)
            .size(30, FIELD_H);
        yearField.tooltipBuilder(t -> {
            t.addLine(IKey.str(NekoVendingTheme.text("signin.anniv_year_tip_1")));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.anniv_year_tip_2")));
        });
        yearField.tooltipAutoUpdate(true);
        row.child(yearField);

        // 添加按钮（客户端预校验 + 服务端权威校验）
        BooleanSupplier valid = () -> SignInClientData.anniversaryAt(ANNIV_MAX_ROWS - 1) == null && !nameField.getText()
            .trim()
            .isEmpty()
            && AnniversaryEntry.isValidMonthDay(
                dateField.getText()
                    .trim())
            && parseYear(
                yearField.getText()
                    .trim())
                >= 0;
        row.child(
            new ButtonWidget<>().pos(146, 12)
                .size(20, FIELD_H)
                .background(NekoVendingTheme.face(() -> false, valid, false))
                .hoverBackground(NekoVendingTheme.face(() -> false, valid, true))
                .overlay(
                    IKey.str("+")
                        .color(() -> valid.getAsBoolean() ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                        .shadow(false))
                .tooltipBuilder(t -> {
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text("signin.anniv_add_tip_1")));
                    t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.anniv_add_tip_2")));
                })
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    if (mouse != 0 || !valid.getAsBoolean()) return false;
                    SignInNetworkManager.sendAddAnniversary(
                        nameField.getText()
                            .trim(),
                        dateField.getText()
                            .trim(),
                        parseYear(
                            yearField.getText()
                                .trim()));
                    // 清空草稿（服务端同步回推后列表刷新；失败时服务端聊天提示，草稿已清可重输）
                    nameDraft.setStringValue("");
                    dateDraft.setStringValue("");
                    yearDraft.setStringValue("");
                    return true;
                }));

        return row;
    }

    /** 解析年份输入（空串=0 不记年份；合法 4 位数字=年份；非法=-1 拒绝提交） */
    private static int parseYear(String text) {
        if (text.isEmpty()) return 0;
        if (text.length() != 4) return -1;
        try {
            int year = Integer.parseInt(text);
            return year >= AnniversaryEntry.MIN_YEAR && year <= AnniversaryEntry.MAX_YEAR ? year : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ==================== 日期格状态判定 ====================

    /**
     * 计算指定格子对应的日期字符串（yyyy-MM-dd）
     *
     * @param index 格子序号（0..41，先行后列）
     * @return 日期字符串；格子不属于当月时返回空串
     */
    private static String cellDate(int index) {
        return getMonthInfo().dates[index];
    }

    /** 当月外留空，当日和已签到格各有独立底色。 */
    private static IDrawable cellTexture(int index) {
        String date = cellDate(index);
        if (date.isEmpty()) return IDrawable.EMPTY;
        if (SignInClientData.hasSigned(date))
            return date.equals(SignInClientData.getToday()) ? CELL_TODAY : CELL_SIGNED;
        String today = SignInClientData.getToday();
        if (date.equals(today)) {
            int nextConsec = SignInClientData.getConsecutiveDays() + 1;
            // 读客户端缓存（服务端同步快照优先）
            SignInRewardTier tier = SignInClientData.getTriggeredTier(nextConsec);
            if (tier != null && !SignInClientData.hasClaimedTier(tier.getRequiredDays())) {
                return CELL_REWARD;
            }
            return CELL_TODAY;
        }
        return CELL_NORMAL;
    }

    /**
     * 按格子状态选择日期数字颜色（已签/今天/过去未签/未来/普通）
     */
    private static int cellTextColor(int index) {
        String date = cellDate(index);
        if (date.isEmpty()) return COLOR_DAY_NORMAL;
        if (SignInClientData.hasSigned(date)) return COLOR_DAY_SIGNED;
        String today = SignInClientData.getToday();
        if (date.equals(today)) return COLOR_DAY_TODAY;
        // yyyy-MM-dd 定长格式可直接按字典序比较先后
        if (date.compareTo(today) > 0) return COLOR_DAY_FUTURE;
        return COLOR_DAY_MISSED;
    }

    // ==================== 辅助方法 ====================

    /**
     * 获取当月信息（按 yyyy-MM 缓存；月份变化时自动重算）
     */
    private static MonthInfo getMonthInfo() {
        String today = SignInClientData.getToday();
        if (monthInfoCache == null || !today.startsWith(monthInfoCache.yearMonth)) {
            monthInfoCache = MonthInfo.compute(today);
        }
        return monthInfoCache;
    }

    /**
     * 构建奖励内容的紧凑单行文本（v1.7.8 统一奖励模型：货币 + 物品条数标记）
     * <p>
     * 用于日期格 tooltip 等单行场景；阶梯 tooltip 需完整明细时请用 {@link #addRewardLines}。
     *
     * @param reward 统一奖励模型（null 按空奖励）
     * @return 紧凑文本（如 "+10 猫猫币 +物品×2"；空奖励返回 "无奖励"）
     */
    private static String buildRewardText(SignInReward reward) {
        if (reward == null) return NekoVendingTheme.text("signin.no_reward");
        String text = "";
        if (reward.hasCurrency()) {
            String coin = NekoVendingTheme
                .coinName(reward.getCurrencyId(), NekoCurrencyRegistrar.getDisplayName(reward.getCurrencyId()));
            text = "+" + reward.getCurrencyAmount() + " " + coin;
        }
        int itemCount = 0;
        for (RewardItem item : reward.getItems()) {
            if (item != null && !item.isEmpty()) itemCount++;
        }
        if (itemCount > 0) {
            text += (text.isEmpty() ? "" : " ") + NekoVendingTheme.text("signin.plus_items", itemCount);
        }
        return text.isEmpty() ? NekoVendingTheme.text("signin.no_reward") : text;
    }

    /**
     * 向 Tooltip 追加奖励明细行（货币一行 + 物品逐行带显示名）
     * <p>
     * 用于阶梯槽 tooltip 等需要完整明细的场景；空奖励追加「无奖励」一行。
     *
     * @param t      Tooltip 对象
     * @param reward 统一奖励模型（null 按空奖励）
     */
    private static void addRewardLines(RichTooltip t, SignInReward reward) {
        if (reward == null || (!reward.hasCurrency() && !reward.hasItems())) {
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.no_reward")));
            return;
        }
        if (reward.hasCurrency()) {
            String coin = NekoVendingTheme
                .coinName(reward.getCurrencyId(), NekoCurrencyRegistrar.getDisplayName(reward.getCurrencyId()));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + "+" + reward.getCurrencyAmount() + " " + coin));
        }
        addRewardItemLines(t, reward);
    }

    /**
     * 向 Tooltip 追加奖励中的物品明细行（逐行 "+数量 × 物品显示名"）
     * <p>
     * 物品无法解析时回退显示注册名 ID。
     *
     * @param t      Tooltip 对象
     * @param reward 统一奖励模型（null 或无物品时不追加任何行）
     */
    private static void addRewardItemLines(RichTooltip t, SignInReward reward) {
        if (reward == null) return;
        for (RewardItem item : reward.getItems()) {
            if (item == null || item.isEmpty()) continue;
            addRewardItemLine(t, item);
        }
    }

    private static void addRewardItemLine(RichTooltip t, RewardItem item) {
        ItemStack stack = resolveRewardItemStack(item);
        String name = stack != null ? stack.getDisplayName() : item.getItemId();
        t.addLine(IKey.str(EnumChatFormatting.GRAY + "+" + Math.max(1, item.getAmount()) + " × " + name));
    }

    /**
     * 秒数时长的人性化文本（在线页状态/档位条件用）
     * <p>
     * 整小时→「N 小时」；不足 1 小时→「M 分钟」；其余→「N 小时 M 分钟」。
     */
    private static String formatDuration(int seconds) {
        if (seconds <= 0) return NekoVendingTheme.text("signin.duration_min", 0);
        int hours = seconds / 3600;
        int minutes = seconds % 3600 / 60;
        if (hours <= 0) return NekoVendingTheme.text("signin.duration_min", minutes);
        if (minutes == 0) return NekoVendingTheme.text("signin.duration_hr", hours);
        return NekoVendingTheme.text("signin.duration_hr_min", hours, minutes);
    }

    // ==================== 当月信息 ====================

    /**
     * 当月信息（年/月/天数/1 号星期偏移）
     * <p>
     * 以「今天」（{@link SignInClientData#getToday()}，服务端口径）为基准计算，
     * 保证日历月份与服务端签到记录一致。
     */
    static final class MonthInfo {

        /** 年月标识（yyyy-MM，缓存比对用） */
        final String yearMonth;
        final int year;
        final int month;
        final String[] dates = new String[CAL_CELL_COUNT];
        final String[] labels = new String[CAL_CELL_COUNT];

        private MonthInfo(String yearMonth, int year, int month, int daysInMonth, int firstOffset) {
            this.yearMonth = yearMonth;
            this.year = year;
            this.month = month;
            for (int i = 0; i < CAL_CELL_COUNT; i++) {
                int day = i - firstOffset + 1;
                boolean valid = day > 0 && day <= daysInMonth;
                dates[i] = valid ? yearMonth + (day < 10 ? "-0" : "-") + day : "";
                labels[i] = valid ? String.valueOf(day) : "";
            }
        }

        /**
         * 由「今天」日期串计算当月信息；解析失败时回退到本地日期的当月
         */
        static MonthInfo compute(String today) {
            YearMonth value;
            try {
                value = YearMonth.from(LocalDate.parse(today));
            } catch (DateTimeParseException e) {
                value = YearMonth.now();
            }
            int offset = value.atDay(1)
                .getDayOfWeek()
                .getValue() - 1;
            return new MonthInfo(
                value.toString(),
                value.getYear(),
                value.getMonthValue(),
                value.lengthOfMonth(),
                offset);
        }
    }
}

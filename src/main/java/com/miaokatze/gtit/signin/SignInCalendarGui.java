// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.util.NbtBase64Util;

/** Client-side views of the server reward snapshot. Only explicit clicks submit claims. */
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

    public static final int PAGE_WIDTH = 320, PAGE_HEIGHT = 228;
    private static final int INNER_Y = 24, INNER_HEIGHT = PAGE_HEIGHT - INNER_Y;
    private static final int CELL_SIZE = 20, CELL_GAP = 3, CAL_COLS = 7, CAL_ROWS = 6;
    private static final int CAL_CELL_COUNT = CAL_COLS * CAL_ROWS, CAL_X = 6;
    private static final int CAL_WIDTH = CAL_COLS * CELL_SIZE + (CAL_COLS - 1) * CELL_GAP;
    private static final int WEEKDAY_Y = 6, CAL_Y = 21;
    private static final int BTN_W = 132, BTN_H = 22, BTN_Y = 173, BTN_X = 177;
    private static final long RESULT_DISPLAY_MS = 5000L;
    private static final int ONLINE_MAX_ROWS = 5, ONLINE_ROW_H = 52, ONLINE_CLAIM_W = 53, ONLINE_CLAIM_H = 20;
    private static final int ANNIV_W = 170;

    // ---- 页 4「纪念日」布局（内层页面局部坐标） ----

    /** 纪念日条目最大显示行数（与 {@link DailySignInManager#MAX_ANNIVERSARIES} 一致） */
    private static final int ANNIV_MAX_ROWS = DailySignInManager.MAX_ANNIVERSARIES;
    /** 条目行起始 Y */
    private static final int ANNIV_ROW_Y = 60;
    /** 条目行行高 */
    private static final int ANNIV_ROW_H = 18;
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

    private static final IDrawable STAMP = NekoGuiTextures.SIGNIN_PAW_STAMP.withColorOverride(0xc0ffffff);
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

    public static IWidget createSignInPage(SignInEditCallback callback, PagedWidget.Controller controller) {
        ParentWidget<?> page = new ParentWidget<>().size(PAGE_WIDTH, PAGE_HEIGHT);
        page.child(
            new IDrawable.DrawableWidget(NekoVendingTheme.WALLET).pos(3, 3)
                .size(314, 19));
        page.child(new IDrawable.DrawableWidget(new DynamicDrawable(() -> switch (controller.getActivePageIndex()) {
            case 1 -> NekoGuiTextures.SIGNIN_STREAK;
            case 4 -> NekoGuiTextures.SIGNIN_TOTAL;
            case 2 -> NekoGuiTextures.POST_CLOCK;
            case 3 -> NekoGuiTextures.POST_STAR;
            default -> NekoGuiTextures.POST_CALENDAR;
        })).pos(7, 5)
            .size(16, 16));
        page.child(line(() -> switch (controller.getActivePageIndex()) {
            case 1 -> NekoVendingTheme.text("signin.streak_title");
            case 4 -> NekoVendingTheme.text("signin.cum_title");
            case 2 -> NekoVendingTheme.text("signin.online_title");
            case 3 -> NekoVendingTheme.text("signin.anniv_title");
            default -> NekoVendingTheme.text("signin.month_title", getMonthInfo().year, getMonthInfo().month);
        }, 26, 6, 160, 12, 1f, Alignment.CenterLeft));
        page.child(
            line(
                () -> editing(callback) ? NekoVendingTheme.text("signin.edit_tag") : "",
                191,
                6,
                67,
                12,
                .85f,
                Alignment.CenterRight));
        page.child(
            new IDrawable.DrawableWidget(NekoVendingTheme.PRESSED).pos(264, 5)
                .size(50, 15));
        page.child(
            line(
                () -> SignInClientData.rewardStage()
                    .isEmpty() ? NekoVendingTheme.text("signin.title") : SignInClientData.rewardStage(),
                265,
                5,
                48,
                15,
                .95f,
                Alignment.Center));
        PagedWidget<?> tabs = new PagedWidget<>().name("signInSubPaged")
            .pos(0, INNER_Y)
            .size(PAGE_WIDTH, INNER_HEIGHT)
            .controller(controller);
        tabs.addPage(createCalendarPage(callback));
        tabs.addPage(new Milestones(callback, false).page());
        tabs.addPage(createOnlinePage(callback));
        tabs.addPage(createAnniversaryPage());
        tabs.addPage(new Milestones(callback, true).page());
        page.child(tabs);
        return page;
    }

    private static boolean editing(SignInEditCallback callback) {
        return callback != null && callback.isEditMode();
    }

    private static NekoSingleLineTextWidget line(Supplier<String> text, int x, int y, int width, int height,
        float scale, Alignment alignment) {
        return new NekoSingleLineTextWidget(IKey.dynamic(text)).pos(x, y)
            .size(width, height)
            .scale(scale)
            .textAlign(alignment)
            .color(NekoVendingTheme.INK)
            .shadow(false);
    }

    private static SignInReward today() {
        return SignInClientData.todayReward();
    }

    private static String coins(String id, int amount) {
        return amount <= 0 ? "" : "+" + amount + " " + NekoVendingTheme.coinName(id, id);
    }

    private static IWidget createCalendarPage(SignInEditCallback callback) {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);
        SignInCarousel clock = new SignInCarousel();
        view.child(createWeekdayHeader());
        view.child(createCalendarGrid(callback, clock));
        view.child(
            new IDrawable.DrawableWidget(NekoVendingTheme.WALLET).pos(5, 169)
                .size(160, 28));
        view.child(
            line(
                () -> NekoVendingTheme.text("signin.status_streak", SignInClientData.getConsecutiveDays()),
                8,
                170,
                69,
                26,
                .93f,
                Alignment.Center));
        view.child(
            line(
                () -> NekoVendingTheme.text("signin.status_total", SignInClientData.getTotalDays()),
                80,
                170,
                82,
                26,
                .93f,
                Alignment.Center));
        // Foreground drawables would paint over the MUI button backgrounds.
        view.background((ctx, x, y, w, h, theme) -> {
            clock.frame(Minecraft.getSystemTime());
            NekoVendingTheme.FRAME.draw(ctx, x + 171, y + 2, 145, 199, theme);
        });
        view.child(line(() -> NekoVendingTheme.text("signin.today_title"), 178, 6, 54, 15, .94f, Alignment.CenterLeft));
        view.child(line(() -> {
            int streak = SignInClientData.getConsecutiveDays() + (SignInClientData.hasSignedToday() ? 0 : 1);
            return coins(
                today().getCurrencyId(),
                SignInClientData.calculateDayCurrency(SignInClientData.getToday(), streak));
        }, 232, 6, 77, 15, .93f, Alignment.CenterRight).color(NekoVendingTheme.GOLD));
        view.child(line(() -> {
            SignInReward reward = today();
            SignInPool pool = reward.getPool();
            if (pool == null)
                return reward.hasItems() ? NekoVendingTheme.text("signin.fixed") : buildRewardText(reward);
            if (!receipt(pool).isEmpty()) return NekoVendingTheme.text("signin.received");
            return pickLabel(pool);
        }, 178, 22, 76, 12, .85f, Alignment.CenterLeft).color(NekoVendingTheme.MUTED));
        view.child(line(() -> {
            SignInPool pool = today().getPool();
            return pool == null || !receipt(pool).isEmpty() ? "" : NekoVendingTheme.text("signin.first_odds");
        }, 254, 22, 54, 12, .82f, Alignment.CenterRight).color(NekoVendingTheme.MUTED));

        for (int i = 0; i < SignInCarousel.WIDTH; i++) view.child(choiceRow(i, clock, SignInCalendarGui::today, false));
        // The first four rows can hold every awarded item, including a legacy bundle.
        // Keep the preview separate so a later configuration edit cannot change the receipt.
        ParentWidget<?> preview = new ParentWidget<>().pos(177, 116)
            .size(131, 39)
            .setEnabledIf(w -> !receipt(today().getPool()).isEmpty());
        preview.child(line(() -> {
            SignInPool pool = today().getPool();
            return pool == null ? "" : NekoVendingTheme.text("signin.first_odds");
        }, 1, 0, 129, 10, .82f, Alignment.CenterLeft).color(NekoVendingTheme.MUTED));
        preview.child(
            new IDrawable.DrawableWidget(poolStrip(() -> today().getPool(), clock, false)).pos(3, 11)
                .size(126, 28));
        preview.child(
            new ButtonWidget<>().size(131, 39)
                .background(IDrawable.EMPTY)
                .hoverBackground(IDrawable.EMPTY)
                .tooltipBuilder(t -> addPoolLines(t, today().getPool(), clock, false))
                .tooltipAutoUpdate(true));
        view.child(preview);
        view.child(createResultMessage());
        view.child(createSignInButton(callback, clock));
        view.child(createGlobalEditButton(callback));
        return view;
    }

    private static List<RewardItem> receipt(SignInPool pool) {
        return pool == null ? java.util.Collections.emptyList() : SignInClientData.claimedItems(pool.key);
    }

    private static String pickLabel(SignInPool pool) {
        return NekoVendingTheme.text("signin.pick", pool.draws());
    }

    /** Only resolve a new icon and name when the visible choice, snapshot or language changes. */
    private static IWidget choiceRow(int slot, SignInCarousel clock, Supplier<SignInReward> source, boolean milestone) {
        class Choice {

            SignInReward previous;
            List<RewardItem> delivered;
            String language;
            int index;
            ItemStack icon;
            RewardItem fixed;
            String name = "", quantity = "", odds = "";

            boolean present() {
                SignInReward reward = source.get();
                SignInPool pool = reward.getPool();
                if (pool == null) return slot < reward.getItems()
                    .size();
                List<RewardItem> sent = receipt(pool);
                return slot < (sent.isEmpty() ? pool.size() : sent.size());
            }

            Choice get() {
                SignInReward reward = source.get();
                SignInPool pool = reward.getPool();
                List<RewardItem> sent = receipt(pool);
                int current = slot + (pool == null || !sent.isEmpty() ? 0 : clock.first(pool.size()));
                String locale = Minecraft.getMinecraft().gameSettings.language;
                if (previous == reward && index == current && delivered == sent && locale.equals(language)) return this;
                previous = reward;
                index = current;
                delivered = sent;
                language = locale;
                icon = null;
                fixed = null;
                name = quantity = odds = "";
                if (!present()) return this;
                String fallback;
                if (pool == null || !sent.isEmpty()) {
                    fixed = (sent.isEmpty() ? reward.getItems() : sent).get(slot);
                    icon = resolveRewardItemStack(fixed);
                    fallback = fixed.getItemId();
                    quantity = "×" + fixed.getAmount();
                    if (!sent.isEmpty()) odds = NekoVendingTheme.text("signin.won");
                } else {
                    List<StageRewards.Stack> items = pool.claim.pool.get(index).items;
                    StageRewards.Stack first = items.get(0);
                    icon = resolvePoolStack(first);
                    fallback = first.item;
                    quantity = items.size() > 1 ? "+" + (items.size() - 1) : "×" + first.amount;
                    odds = pool.chance(index);
                }
                name = icon == null ? fallback : icon.getDisplayName();
                return this;
            }
        }
        Choice choice = new Choice();
        ParentWidget<?> row = new ParentWidget<>().pos(milestone ? 6 : 177, (milestone ? 38 : 36) + slot * 20)
            .size(milestone ? 141 : 131, 20);
        row.setEnabledIf(w -> choice.present());
        row.child(new IDrawable.DrawableWidget((ctx, x, y, width, height, theme) -> {
            Choice item = choice.get();
            if (!item.delivered.isEmpty()) NekoVendingTheme.PRESSED.draw(ctx, x, y, width, height, theme);
            else if (slot % 2 == 0) GuiDraw.drawRect(x, y, width, height, 0x13633d12);
            if (item.icon != null) GuiDraw.drawItem(item.icon, x + 2, y + 2, 16, 16, ctx.getCurrentDrawingZ());
        }).size(milestone ? 141 : 131, 19));
        row.child(line(() -> choice.get().name, 20, 0, milestone ? 69 : 59, 19, .84f, Alignment.CenterLeft));
        row.child(line(() -> choice.get().quantity, milestone ? 89 : 79, 0, 19, 19, .78f, Alignment.CenterRight));
        row.child(
            line(() -> choice.get().odds, milestone ? 111 : 101, 0, 27, 19, .78f, Alignment.CenterRight)
                .color(() -> choice.get().delivered.isEmpty() ? NekoVendingTheme.GOLD : NekoVendingTheme.GREEN));
        if (milestone) return row;
        row.child(
            new ButtonWidget<>().size(131, 19)
                .background(IDrawable.EMPTY)
                .hoverBackground((ctx, x, y, w, h, t) -> {
                    clock.hold();
                    GuiDraw.drawRect(x, y, w, h, 0x20ffae30);
                })
                .tooltipBuilder(t -> {
                    if (!choice.present()) return;
                    Choice item = choice.get();
                    if (item.fixed != null) {
                        addRewardItemLine(t, item.fixed);
                    } else {
                        SignInPool pool = item.previous.getPool();
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.GOLD + NekoVendingTheme.text("signin.first_odds")
                                    + "  "
                                    + pool.chance(item.index)));
                        for (StageRewards.Stack stack : pool.claim.pool.get(item.index).items)
                            addRewardItemLine(t, new RewardItem(stack.item, stack.amount, stack.meta, ""));
                    }
                })
                .tooltipAutoUpdate(true));
        return row;
    }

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
                    .scale(0.9f)
                    .color(col >= 5 ? NekoVendingTheme.GOLD : NekoVendingTheme.INK)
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
    private static IWidget createCalendarGrid(SignInEditCallback editCallback, SignInCarousel clock) {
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
            Widget<?> stamp = new IDrawable.DrawableWidget(STAMP).pos(x + 12, y + 12)
                .size(8, 8);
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
                .tooltipBuilder(t -> buildDayCellTooltip(t, index, editCallback, clock))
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
    private static void buildDayCellTooltip(RichTooltip t, int index, SignInEditCallback editCallback,
        SignInCarousel clock) {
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
        // Only today's projection was sent. A future weekday is not a promised copy of today's sample.
        boolean sameDay = date.equals(SignInClientData.getToday());
        SignInPool pool = reward.getPool();
        if (!sameDay && pool != null && pool.claim.shared) {
            t.addLine(
                IKey.str(EnumChatFormatting.GOLD + pickLabel(pool) + " · " + NekoVendingTheme.text("signin.by_day")));
        } else {
            addRewardItemLines(t, reward, clock, sameDay);
        }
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
        })).pos(BTN_X, 155)
            .size(BTN_W, 17)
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
    private static IWidget createSignInButton(SignInEditCallback editCallback, SignInCarousel clock) {
        return new ButtonWidget<>().pos(BTN_X, BTN_Y)
            .setEnabledIf(w -> !editing(editCallback))
            .size(BTN_W, BTN_H)
            .background(NekoVendingTheme.face(() -> true, () -> signInAvailable(editCallback), false))
            .hoverBackground(NekoVendingTheme.face(() -> true, () -> signInAvailable(editCallback), true))
            .overlay(
                IKey.dynamic(
                    () -> SignInClientData.hasSignedToday() ? NekoVendingTheme.text("signin.signed_btn")
                        : NekoVendingTheme.text("signin.sign_btn"))
                    .color(() -> signInAvailable(editCallback) ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                    .shadow(false))
            .tooltipBuilder(t -> {
                clock.hold();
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
                    addRewardItemLines(t, dayReward, clock, false);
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
        ButtonWidget<?> button = new ButtonWidget<>().pos(BTN_X, BTN_Y)
            .size(BTN_W, BTN_H)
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

    // The stable page indexes for playtime and anniversaries are persisted by NekoNavigationMemory.
    private static final class Milestones {

        final SignInEditCallback callback;
        final boolean cumulative;
        final IDrawable coin = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.NEKO_ID);
        final IDrawable shimmer = NekoGuiTextures.coinIcon(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID);
        final SignInCarousel clock = new SignInCarousel();
        int offset;

        Milestones(SignInEditCallback callback, boolean cumulative) {
            this.callback = callback;
            this.cumulative = cumulative;
        }

        int count() {
            int n = (cumulative ? SignInClientData.getCumulativeTiers() : SignInClientData.getRewardTiers()).size();
            return n + (editing(callback) && n < 16 ? 1 : 0);
        }

        int first() {
            return SignInCarousel.tierOffset(offset, 0, count());
        }

        void move(int delta) {
            offset = SignInCarousel.tierOffset(offset, delta, count());
        }

        boolean scroll(UpOrDown direction, int amount) {
            move(direction == UpOrDown.UP ? -1 : 1);
            return true;
        }

        IWidget page() {
            ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);
            view.background((ctx, x, y, w, h, theme) -> {
                clock.frame(Minecraft.getSystemTime());
                int progress = cumulative ? SignInClientData.getTotalDays() : SignInClientData.progressDays();
                SignInRewardTier next = cumulative ? SignInClientData.getNextCumulativeTier(progress)
                    : SignInClientData.getNextTier(progress);
                int fill = next == null ? 250
                    : Math.round(250 * Math.min(1f, progress / (float) Math.max(1, next.getRequiredDays())));
                GuiDraw.drawRect(x + 35, y + 15, 250, 3, COLOR_PROGRESS_BG);
                if (fill > 0 && tierAt(0, cumulative) != null)
                    GuiDraw.drawRect(x + 35, y + 15, fill, 3, COLOR_PROGRESS_FILL);
            });
            view.child(cumulative ? createCumulativeProgressLabel() : createProgressLabel());
            for (int delta : new int[] { -1, 1 }) {
                ButtonWidget<?> arrow = NekoVendingTheme
                    .button(
                        () -> delta < 0 ? "<" : ">",
                        () -> move(delta),
                        () -> false,
                        () -> delta < 0 ? first() > 0 : first() + 2 < count())
                    .pos(delta < 0 ? 6 : 293, 1)
                    .size(21, 16)
                    .onMouseScrolled(this::scroll);
                view.child(arrow.setEnabledIf(w -> count() > 2));
            }
            view.child(card(0));
            view.child(card(1));
            view.child(
                line(() -> NekoVendingTheme.text("signin.no_tier_reward"), 6, 85, 308, 18, 1f, Alignment.Center)
                    .setEnabledIf(w -> count() == 0));
            view.child(
                line(
                    () -> NekoVendingTheme.text(cumulative ? "signin.tier_rule_2" : "signin.tier_rule_1"),
                    6,
                    187,
                    308,
                    15,
                    .85f,
                    Alignment.Center).color(NekoVendingTheme.MUTED));
            return view;
        }

        IWidget card(int column) {
            Supplier<SignInRewardTier> tier = () -> tierAt(first() + column, cumulative);
            Supplier<SignInReward> reward = () -> tier.get() == null ? SignInReward.EMPTY
                : tier.get()
                    .getReward();
            BooleanSupplier claimed = () -> tier.get() != null && isTierClaimed(
                tier.get()
                    .getRequiredDays(),
                cumulative);
            ParentWidget<?> card = new ParentWidget<>().pos(5 + column * 157, 22)
                .size(153, 164);
            card.setEnabledIf(w -> first() + column < count());
            card.background(NekoVendingTheme.row(() -> {
                SignInRewardTier next = cumulative
                    ? SignInClientData.getNextCumulativeTier(SignInClientData.getTotalDays())
                    : SignInClientData.getNextTier(SignInClientData.progressDays());
                return next != null && next == tier.get();
            }));
            card.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> onlineChestFor(first() + column))).pos(7, 6)
                    .size(24, 24)
                    .setEnabledIf(w -> tier.get() != null));
            card.child(
                line(
                    () -> tier.get() == null ? ""
                        : NekoVendingTheme.text(
                            "signin.days",
                            tier.get()
                                .getRequiredDays()),
                    35,
                    4,
                    42,
                    14,
                    .96f,
                    Alignment.CenterLeft));
            card.child(line(() -> {
                SignInReward value = reward.get();
                return value.hasCurrency() ? "+" + value.getCurrencyAmount() : "";
            }, 77, 4, 53, 14, .96f, Alignment.CenterRight).color(NekoVendingTheme.GOLD));
            card.child(
                new IDrawable.DrawableWidget(
                    new DynamicDrawable(
                        () -> NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(
                            reward.get()
                                .getCurrencyId()) ? shimmer : coin)).pos(132, 3)
                                    .size(16, 16)
                                    .setEnabledIf(
                                        w -> reward.get()
                                            .hasCurrency()));
            card.child(line(() -> {
                if (tier.get() == null) return "";
                if (claimed.getAsBoolean()) return NekoVendingTheme.text("signin.btn_claimed");
                SignInPool pool = reward.get()
                    .getPool();
                return pool != null ? pickLabel(pool) : NekoVendingTheme.text("signin.fixed");
            }, 35, 20, 64, 13, .82f, Alignment.CenterLeft)
                .color(() -> claimed.getAsBoolean() ? NekoVendingTheme.GREEN : NekoVendingTheme.MUTED));
            card.child(
                line(
                    () -> reward.get()
                        .getPool() != null
                        && receipt(
                            reward.get()
                                .getPool()).isEmpty() ? NekoVendingTheme.text("signin.first_odds") : "",
                    99,
                    20,
                    48,
                    13,
                    .8f,
                    Alignment.CenterRight).color(NekoVendingTheme.MUTED));
            card.child(line(() -> "+", 5, 65, 143, 30, 1.3f, Alignment.Center).setEnabledIf(w -> tier.get() == null));
            for (int i = 0; i < SignInCarousel.WIDTH; i++) card.child(choiceRow(i, clock, reward, true));
            card.child(
                new ButtonWidget<>().size(153, 164)
                    .background(IDrawable.EMPTY)
                    .hoverBackground((ctx, x, y, w, h, t) -> {
                        clock.hold();
                        if (editing(callback)) GuiDraw.drawRect(x, y, w, h, 0x20ffae30);
                    })
                    .tooltipBuilder(t -> buildTierSlotTooltip(t, first() + column, callback, cumulative, clock))
                    .tooltipAutoUpdate(true)
                    .onMouseScrolled(this::scroll)
                    .onMouseTapped(button -> {
                        if (button != 0 || !editing(callback)) return false;
                        if (cumulative) callback.onEditCumulativeTierRequested(tier.get());
                        else callback.onEditTierRequested(tier.get());
                        return true;
                    }));
            return card;
        }
    }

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
        })).pos(32, 0)
            .size(256, 14)
            .scale(.92f)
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
            int consecutive = SignInClientData.progressDays();
            // 读客户端缓存（服务端同步快照优先），不直接读本地配置
            SignInRewardTier next = SignInClientData.getNextTier(consecutive);
            if (SignInClientData.getRewardTiers()
                .isEmpty()) return NekoVendingTheme.text("signin.status_streak", consecutive);
            if (next == null) {
                if (SignInClientData.repeatsStreak()) return NekoVendingTheme.text("signin.round_complete");
                return NekoVendingTheme.text("signin.streak_all_done", consecutive);
            }
            String remain = String.valueOf(next.getRequiredDays() - consecutive);
            if (SignInClientData.repeatsStreak()) {
                return NekoVendingTheme.text("signin.round_progress", consecutive, next.getRequiredDays(), remain);
            }
            return NekoVendingTheme.text("signin.streak_progress", consecutive, next.getRequiredDays(), remain);
        })).pos(32, 0)
            .size(256, 14)
            .scale(.92f)
            .textAlign(Alignment.Center)
            .color(NekoVendingTheme.INK)
            .shadow(false);
    }

    private static void buildTierSlotTooltip(RichTooltip t, int slotIndex, SignInEditCallback editCallback,
        boolean cumulative, SignInCarousel clock) {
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
        addRewardLines(t, tier.getReward(), clock);
        if (editCallback != null && editCallback.isEditMode()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("signin.edit_tier_hint")));
        } else if (isTierClaimed(tier.getRequiredDays(), cumulative)) {
            String key = cumulative ? "signin.cum_claimed"
                : SignInClientData.repeatsStreak() ? "signin.round_claimed" : "signin.streak_claimed";
            t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text(key)));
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

    /** 指定阶梯天数是否已领取（连续按本轮或自定义月度规则，累计按永久记录） */
    private static boolean isTierClaimed(int days, boolean cumulative) {
        return cumulative ? SignInClientData.hasClaimedCumulativeTier(days) : SignInClientData.hasClaimedTier(days);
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
            line(
                () -> NekoVendingTheme
                    .text("signin.online_today", formatDuration(SignInClientData.getOnlineSecondsToday())),
                10,
                0,
                161,
                19,
                1f,
                Alignment.CenterLeft));
        SignInCarousel clock = new SignInCarousel();
        view.background((ctx, x, y, w, h, theme) -> clock.frame(Minecraft.getSystemTime()));
        view.child(
            line(() -> NekoVendingTheme.text("signin.rotation"), 173, 0, 133, 19, .83f, Alignment.CenterRight)
                .color(NekoVendingTheme.MUTED)
                .setEnabledIf(w -> hasOnlinePool()));
        view.child(
            line(() -> NekoVendingTheme.text("signin.no_tier_reward"), 10, 74, 300, 25, 1f, Alignment.Center)
                .setEnabledIf(
                    w -> SignInClientData.getOnlineRewardTiers()
                        .isEmpty()));
        ListWidget<IWidget, ?> rows = new ListWidget<>().pos(6, 21)
            .size(308, 156)
            .collapseDisabledChild(true);
        for (int i = 0; i < ONLINE_MAX_ROWS; i++) rows.child(createOnlineTierRow(i, editCallback, clock));
        view.child(rows);
        view.child(
            line(() -> NekoVendingTheme.text("signin.online_rule"), 6, 178, 308, 22, .9f, Alignment.Center)
                .color(NekoVendingTheme.MUTED));
        return view;
    }

    private static boolean hasOnlinePool() {
        List<OnlineTimeRewardTier> tiers = SignInClientData.getOnlineRewardTiers();
        for (int i = 0; i < tiers.size(); i++) if (tiers.get(i)
            .getPool() != null) return true;
        return false;
    }

    private static IWidget createOnlineTierRow(int index, SignInEditCallback editCallback, SignInCarousel clock) {
        ParentWidget<?> row = new ParentWidget<>().size(302, ONLINE_ROW_H)
            .setEnabledIf(w -> onlineTier(index) != null);
        BooleanSupplier editing = () -> editing(editCallback);
        BooleanSupplier active = () -> editing.getAsBoolean() || canClaimOnline(onlineTier(index));
        Supplier<SignInPool> pool = () -> onlineTier(index) == null ? null : onlineTier(index).getPool();
        IDrawable card = NekoVendingTheme.row(() -> canClaimOnline(onlineTier(index)));
        row.background((ctx, x, y, w, h, theme) -> card.draw(ctx, x, y, w, 48, theme));
        row.child(
            new IDrawable.DrawableWidget(onlineChestFor(index)).pos(7, 10)
                .size(24, 24));
        row.child(line(() -> {
            OnlineTimeRewardTier tier = onlineTier(index);
            return tier == null ? "" : formatDuration(tier.getRequiredSeconds());
        }, 37, 7, 74, 13, 1f, Alignment.CenterLeft));
        row.child(line(() -> {
            OnlineTimeRewardTier tier = onlineTier(index);
            return tier == null ? "" : coins(tier.getCurrencyId(), tier.getCurrencyAmount());
        }, 37, 23, 74, 12, .90f, Alignment.CenterLeft).color(NekoVendingTheme.GOLD));
        row.child(new IDrawable.DrawableWidget((ctx, x, y, w, h, t) -> {
            OnlineTimeRewardTier tier = onlineTier(index);
            if (tier == null) return;
            int width = (int) Math
                .min(w, (long) SignInClientData.getOnlineSecondsToday() * w / Math.max(1, tier.getRequiredSeconds()));
            GuiDraw.drawRect(x, y, w, h, COLOR_PROGRESS_BG);
            if (width > 0) GuiDraw.drawRect(x, y, width, h, width == w ? NekoVendingTheme.GREEN : COLOR_PROGRESS_FILL);
        }).pos(9, 40)
            .size(98, 3));
        row.child(
            new IDrawable.DrawableWidget(poolStrip(pool, clock, true)).pos(114, 7)
                .size(120, 34));
        row.child(line(() -> {
            SignInPool choices = pool.get();
            if (choices == null) return "";
            return receipt(choices).isEmpty() ? pickLabel(choices) : NekoVendingTheme.text("signin.received");
        }, 239, 5, 59, 12, .83f, Alignment.Center).color(NekoVendingTheme.INK));
        row.child(
            line(
                () -> onlineTier(index) == null || pool.get() != null ? "" : buildOnlineRewardText(onlineTier(index)),
                114,
                8,
                119,
                30,
                .83f,
                Alignment.CenterLeft));

        // 领取按钮（达成且未领取时可点击；文字随状态变化）
        row.child(
            new ButtonWidget<>().pos(242, 20)
                .size(ONLINE_CLAIM_W, ONLINE_CLAIM_H)
                .background(NekoVendingTheme.face(() -> !editing.getAsBoolean(), active, false))
                .hoverBackground(NekoVendingTheme.face(() -> !editing.getAsBoolean(), active, true))
                .overlay(
                    IKey.dynamic(
                        () -> editing.getAsBoolean() ? NekoVendingTheme.text("signin.btn_edit")
                            : onlineClaimButtonText(index))
                        .color(() -> active.getAsBoolean() ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                        .shadow(false))
                .tooltipBuilder(t -> buildOnlineTierTooltip(t, index, editCallback, clock))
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
            .size(242, 48)
            .background(IDrawable.EMPTY)
            .hoverBackground(
                (context, x, y, w, h, theme) -> {
                    if (editing.getAsBoolean()) GuiDraw.drawRect(x, y, w, h, 0x30ffbf54);
                })
            .tooltipBuilder(t -> buildOnlineTierTooltip(t, index, editCallback, clock))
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
    private static void buildOnlineTierTooltip(RichTooltip t, int index, SignInEditCallback editCallback,
        SignInCarousel clock) {
        OnlineTimeRewardTier tier = onlineTier(index);
        if (tier == null) return;
        t.addLine(
            IKey.str(
                EnumChatFormatting.GOLD
                    + NekoVendingTheme.text("signin.online_tier_header", formatDuration(tier.getRequiredSeconds()))));
        t.addLine(IKey.str(buildOnlineRewardText(tier)));
        addPoolLines(t, tier.getPool(), clock, true);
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
        if (tier.getPool() != null && text.isEmpty()) text = pickLabel(tier.getPool());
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
            new IDrawable.DrawableWidget(NekoVendingTheme.FRAME).pos(5, 6)
                .size(130, 165));
        view.child(
            new IDrawable.DrawableWidget(NekoGuiTextures.POST_STAR).pos(56, 20)
                .size(28, 28));
        view.child(line(() -> {
            String joined = SignInClientData.getFirstJoinDate();
            return NekoVendingTheme
                .text("signin.first_join", joined.isEmpty() ? NekoVendingTheme.text("signin.unknown") : joined);
        }, 10, 56, 120, 20, .86f, Alignment.Center));
        view.child(createBirthdayRow());
        ParentWidget<?> dates = new ParentWidget<>().pos(141, 5)
            .size(174, 167)
            .background(NekoVendingTheme.FRAME);
        dates.child(createAnniversaryList());
        dates.child(createAnniversaryAddRow());
        view.child(dates);
        view.child(line(() -> NekoVendingTheme.text("signin.anniv_rule"), 5, 177, 310, 18, .85f, Alignment.Center));
        return view;
    }

    private static IWidget createBirthdayRow() {
        ParentWidget<?> row = new ParentWidget<>().pos(11, 84)
            .size(118, 65);

        row.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.birthday_label"))).pos(0, 3)
                .size(118, 12)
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
        birthdayField.pos(5, 26)
            .size(58, 18);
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
            new ButtonWidget<>().pos(67, 26)
                .size(46, 18)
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
        ParentWidget<?> list = new ParentWidget<>().pos(2, 8)
            .size(ANNIV_W, ANNIV_ROW_Y - 48 + ANNIV_MAX_ROWS * ANNIV_ROW_H);

        list.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("signin.custom_anniv_label", ANNIV_MAX_ROWS)))
                .pos(4, 0)
                .size(ANNIV_W - 8, 9)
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
                new ButtonWidget<>().pos(ANNIV_W - 18, y + 2)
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
        ParentWidget<?> row = new ParentWidget<>().pos(2, 127)
            .size(ANNIV_W, FIELD_H + 12);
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
        if (reward.getPool() != null && text.isEmpty()) text = pickLabel(reward.getPool());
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
    private static void addRewardLines(RichTooltip t, SignInReward reward, SignInCarousel clock) {
        if (reward == null || (!reward.hasCurrency() && !reward.hasItems())) {
            t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("signin.no_reward")));
            return;
        }
        if (reward.hasCurrency()) {
            String coin = NekoVendingTheme
                .coinName(reward.getCurrencyId(), NekoCurrencyRegistrar.getDisplayName(reward.getCurrencyId()));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + "+" + reward.getCurrencyAmount() + " " + coin));
        }
        addRewardItemLines(t, reward, clock, true);
    }

    /**
     * 向 Tooltip 追加奖励中的物品明细行（逐行 "+数量 × 物品显示名"）
     * <p>
     * 物品无法解析时回退显示注册名 ID。
     *
     * @param t      Tooltip 对象
     * @param reward 统一奖励模型（null 或无物品时不追加任何行）
     */
    private static void addRewardItemLines(RichTooltip t, SignInReward reward, SignInCarousel clock,
        boolean showReceipt) {
        if (reward == null) return;
        addPoolLines(t, reward.getPool(), clock, showReceipt);
        for (RewardItem item : reward.getItems()) {
            if (item == null || item.isEmpty()) continue;
            addRewardItemLine(t, item);
        }
    }

    /** The preview and the recorded payout are separate. Rendering never rolls an item. */
    private static IDrawable poolStrip(Supplier<SignInPool> source, SignInCarousel clock, boolean showReceipt) {
        return new IDrawable() {

            private SignInPool previous;
            private List<RewardItem> delivered;
            private int start;
            private final ItemStack[] icons = new ItemStack[SignInCarousel.WIDTH];
            private final String[] labels = new String[icons.length];
            private final int[] widths = new int[icons.length];

            @Override
            public void draw(GuiContext context, int x, int y, int w, int h, WidgetTheme theme) {
                SignInPool pool = source.get();
                if (pool == null) return;
                List<RewardItem> sent = showReceipt ? receipt(pool) : java.util.Collections.emptyList();
                int first = sent.isEmpty() ? clock.first(pool.size()) : 0;
                int count = Math.min(icons.length, sent.isEmpty() ? pool.size() : sent.size());
                if (previous != pool || start != first || delivered != sent) {
                    previous = pool;
                    delivered = sent;
                    start = first;
                    for (int i = 0; i < count; i++) {
                        if (sent.isEmpty()) {
                            icons[i] = resolvePoolStack(pool.claim.pool.get(first + i).items.get(0));
                            labels[i] = compactChance(pool.chance(first + i));
                        } else {
                            RewardItem item = sent.get(i);
                            icons[i] = resolveRewardItemStack(item);
                            labels[i] = "×" + item.getAmount();
                        }
                        widths[i] = Minecraft.getMinecraft().fontRenderer.getStringWidth(labels[i]);
                    }
                }
                int step = w / count;
                int size = Math.min(h - 10, step - 1);
                int color = sent.isEmpty() ? NekoVendingTheme.MUTED : NekoVendingTheme.GREEN;
                for (int i = 0; i < count; i++) {
                    int left = x + i * step + (step - size) / 2;
                    NekoVendingTheme.SLOT.draw(context, left, y, size, size, theme);
                    if (icons[i] != null)
                        GuiDraw.drawItem(icons[i], left + 1, y + 1, size - 2, size - 2, context.getCurrentDrawingZ());
                    float scale = Math.min(.78f, (step - 2.5f) / Math.max(1, widths[i]));
                    int offset = Math.round((size - widths[i] * scale) / 2);
                    GuiDraw.drawText(labels[i], left + offset, y + size + (h - size - 7) / 2, scale, color, false);
                }
            }
        };
    }

    // A compact label fits below a 14 px icon. The tooltip always shows full precision.
    private static String compactChance(String exact) {
        int dot = exact.indexOf('.');
        if (dot < 0 || dot + 3 == exact.length()) return exact;
        if (exact.startsWith("<") || exact.startsWith("0.0")) return "<0.1%";
        return new java.math.BigDecimal(exact.substring(0, exact.length() - 1))
            .setScale(1, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString() + "%";
    }

    private static ItemStack resolvePoolStack(StageRewards.Stack stack) {
        return resolveRewardItemStack(new RewardItem(stack.item, stack.amount, stack.meta, ""));
    }

    private static void addPoolLines(RichTooltip t, SignInPool pool, SignInCarousel clock, boolean showReceipt) {
        if (pool == null) return;
        clock.hold();
        List<RewardItem> sent = receipt(pool);
        if (showReceipt && !sent.isEmpty()) {
            t.addLine(IKey.str(EnumChatFormatting.GREEN + NekoVendingTheme.text("signin.received")));
            for (RewardItem item : sent) addRewardItemLine(t, item);
            return;
        }
        t.addLine(
            IKey.str(
                EnumChatFormatting.GOLD + pool.stage
                    + " · "
                    + pickLabel(pool)
                    + " · "
                    + NekoVendingTheme.text("signin.first_odds")));
        int first = clock.first(pool.size());
        for (int i = first; i < Math.min(pool.size(), first + SignInCarousel.WIDTH); i++) {
            java.util.StringJoiner parts = new java.util.StringJoiner(" + ");
            for (StageRewards.Stack stack : pool.claim.pool.get(i).items) {
                ItemStack icon = resolvePoolStack(stack);
                parts.add((icon == null ? stack.item : icon.getDisplayName()) + " ×" + stack.amount);
            }
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + pool.chance(i) + "  " + EnumChatFormatting.RESET + parts));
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

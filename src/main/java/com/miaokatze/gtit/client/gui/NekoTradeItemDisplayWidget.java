// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.miaokatze.gtit.client.gui.NekoTradeCardLayout.Action;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;

/** 网格和列表共用的商品卡片。选择、收藏和交易通过回调交给主面板。 */
public class NekoTradeItemDisplayWidget extends ItemDisplayWidget implements Interactable {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    // ==================== 尺寸常量 ====================

    /** TILE 模式按钮宽度（与 VM 的 MTEVendingMachineGui.TILE_ITEM_WIDTH 一致） */
    public static final int TILE_ITEM_WIDTH = 47;

    /** TILE 模式按钮高度 */
    public static final int TILE_ITEM_HEIGHT = 25;

    /** LIST 模式按钮宽度 */
    public static final int LIST_ITEM_WIDTH = 153;

    /** LIST 模式按钮高度 */
    public static final int LIST_ITEM_HEIGHT = 14;

    /**
     * 格式化冷却剩余时间
     * <p>
     * 按最大单位组合显示，规则与 V1 保持一致：
     * <ul>
     * <li>{@code <= 0}：不显示，返回空字符串</li>
     * <li>{@code >= 86400}：显示 "Xd Xh"（天和小时）</li>
     * <li>{@code >= 3600}：显示 "Xh Xm"（小时和分钟）</li>
     * <li>{@code >= 60}：显示 "Xm Xs"（分钟和秒）</li>
     * <li>其他：显示 "Xs"（仅秒）</li>
     * </ul>
     *
     * @param seconds 冷却剩余秒数
     * @return 格式化后的冷却文字
     */
    private static String formatCooldown(long seconds) {
        if (seconds <= 0) {
            return "";
        }
        if (seconds >= 86400) {
            long days = seconds / 86400;
            long hours = (seconds % 86400) / 3600;
            return days + "d " + hours + "h";
        }
        if (seconds >= 3600) {
            long hours = seconds / 3600;
            long minutes = (seconds % 3600) / 60;
            return hours + "h " + minutes + "m";
        }
        if (seconds >= 60) {
            long minutes = seconds / 60;
            long secs = seconds % 60;
            return minutes + "m " + secs + "s";
        }
        return seconds + "s";
    }

    // ==================== 回调接口 ====================

    /**
     * 交易动作回调接口
     * <p>
     * 由 GUI 类实现并注入到 Widget 中，用于接收用户交互事件。
     * 避免 Widget 直接引用 GUI 类，实现解耦。
     */
    public interface TradeActionCallback {

        /**
         * 交易请求回调
         * <p>
         * 当用户 Shift+左键点击交易时触发。
         * GUI 类应在此方法中向服务端发送交易请求。
         *
         * @param display 被点击的交易显示数据
         */
        void onTradeRequested(NekoTradeItemDisplay display);

        default void onTradeSelected(NekoTradeItemDisplay display) {}

        /**
         * 收藏切换回调
         * <p>
         * 当用户 Ctrl+左键点击交易时触发。
         * GUI 类应在此方法中切换该交易的收藏状态。
         *
         * @param display 被点击的交易显示数据
         */
        void onFavouriteToggled(NekoTradeItemDisplay display);

        /**
         * 编辑请求回调（编辑模式专用）
         * <p>
         * 当编辑模式下用户左键点击交易条目时触发。
         * GUI 类应在此方法中打开编辑面板。
         *
         * @param display 被点击的交易显示数据
         */
        default void onEditRequested(NekoTradeItemDisplay display) {
            // 默认空实现，非编辑模式 GUI 无需覆写
        }
    }

    // ==================== 字段 ====================

    /** 交易显示数据源 */
    private NekoTradeItemDisplay display;

    /** 显示模式（TILE 或 LIST） */
    private final NekoDisplayType displayType;

    /** 交易动作回调（可为 null，null 时不响应点击） */
    private TradeActionCallback callback;

    /** 按钮是否处于按下状态（鼠标按下时为 true，释放或离开时为 false） */
    private boolean pressed = false;

    /** 是否被选中（鼠标悬停时由 GUI 设置，用于绘制选中覆盖层） */
    private boolean selected = false;

    /** 主图标 ItemStack（从 display.getDisplayStack() 获取，缓存避免重复计算） */
    private ItemStack displayStack;

    /** 是否处于编辑模式（编辑模式下左键点击打开编辑面板，禁止交易/收藏） */
    private boolean editMode = false;

    public NekoTradeItemDisplayWidget(NekoTradeItemDisplay display, NekoDisplayType displayType) {
        super();
        this.displayType = displayType;

        // 设置 Widget 主题（与 VM 的 WidgetThemes.THEME_TRADE_BUTTON 对应）
        widgetTheme(NekoWidgetThemes.THEME_TRADE_BUTTON);

        if (displayType == NekoDisplayType.TILE) size(TILE_ITEM_WIDTH, TILE_ITEM_HEIGHT);
        else size(LIST_ITEM_WIDTH, LIST_ITEM_HEIGHT);
        background(NekoVendingTheme.row(() -> selected));
        hoverBackground(NekoVendingTheme.row(() -> selected, true));

        // 配置动态 Tooltip（每次显示时重新构建，确保状态最新）
        this.tooltipDynamic(tooltip -> buildTooltip((RichTooltip) tooltip));
        this.tooltipAutoUpdate(true);

        // 初始化显示数据
        setDisplay(display);
    }

    // ==================== 显示数据管理 ====================

    /**
     * 设置交易显示数据
     * <p>
     * 从 display 中提取主图标和副图标，并设置到 ItemDisplayWidget 的同步系统中。
     * display 为 null 时清空所有显示。
     *
     * @param display 交易显示数据（可为 null）
     */
    public void setDisplay(NekoTradeItemDisplay display) {
        if (display == null || this.display == null
            || !java.util.Objects.equals(this.display.getGroupId(), display.getGroupId())
            || this.display.getTradeIndex() != display.getTradeIndex()) {
            // 预分配控件被其它交易复用时，不继承上一条目的交互视觉状态。
            this.pressed = false;
            this.selected = false;
        }
        this.display = display;

        if (display == null || display.getDisplayItem() == null) {
            // 无显示数据时清空
            this.displayStack = null;
            this.item((ItemStack) null);
        } else {
            // 设置主图标
            this.displayStack = display.getDisplayStack();
            this.item(this.displayStack);
        }
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        // 无显示数据时不渲染
        if (display == null || displayStack == null) {
            return;
        }

        try {
            drawNativeTrade(context, widgetTheme);
        } catch (Throwable t) {
            // 渲染异常不影响游戏运行，仅记录日志
            LOG.error("[NekoGUI] NekoTradeItemDisplayWidget.draw() 渲染异常!", t);
        }
    }

    /** Compact A→B card. Wallet requirements are visual tokens, never injected into settlement inputs. */
    private void drawNativeTrade(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        int width = getArea().width, height = getArea().height;
        // 保留选中底色；按住时只压暗纸面，物品、数量和锁定信息保持清楚。
        if (pressed) GuiDraw.drawRect(2, 2, width - 4, height - 4, 0x186a5e48);
        if (isHovering() || pressed) {
            int edge = pressed ? NekoVendingTheme.GOLD : 0xffb5a27a;
            GuiDraw.drawRect(2, 1, width - 4, 1, edge);
            GuiDraw.drawRect(2, height - 2, width - 4, 1, edge);
        }
        boolean list = displayType == NekoDisplayType.LIST;
        NekoTradeCardLayout geometry = new NekoTradeCardLayout(
            width,
            height,
            list,
            display.getDisplayedRequirementCount());
        int center = geometry.center;
        String title = display.getDisplayItemName();
        String identity = "#" + display.getOrderId();
        GuiDraw.drawText(
            fit(list ? identity + " · " + title : title, width - (list ? 135 : 39), 1f),
            5,
            3,
            1f,
            NekoVendingTheme.INK,
            false);
        if (!list) {
            String order = fit(identity, 26, 1f);
            int orderWidth = Minecraft.getMinecraft().fontRenderer.getStringWidth(order);
            GuiDraw.drawText(order, width - 5 - orderWidth, 3, 1f, NekoVendingTheme.MUTED, false);
        }
        int rowY = geometry.rowY;
        GuiDraw.drawRect(center - 5, rowY + 10, 9, 1, NekoVendingTheme.GOLD);
        for (int d = 1; d <= 3; d++) {
            GuiDraw.drawRect(center + 4 - d, rowY + 10 - d, 1, 1, NekoVendingTheme.GOLD);
            GuiDraw.drawRect(center + 4 - d, rowY + 10 + d, 1, 1, NekoVendingTheme.GOLD);
        }
        drawRequirements(6, rowY, geometry.inputWidth, context);
        drawChoices(display.getOutputs(), geometry.outputX, rowY, geometry.outputWidth, context);

        int y = geometry.statusY;
        if (editMode) {
            drawAction(
                context,
                theme,
                geometry.statusX,
                y,
                geometry.statusWidth,
                NekoVendingTheme.text("edit_action"),
                true,
                true,
                isHovering());
            return;
        }
        Action hover = isHovering() ? geometry.actionAt(context.getMouseX(), context.getMouseY()) : Action.NONE;
        boolean ready = canTrade(display);
        if (display.isBqLocked()) GuiDraw.drawRect(2, 2, width - 4, height - 4, 0x68696969);
        int space = geometry.saveX() - geometry.statusX - 3;
        if (space >= 35) {
            String hint = NekoVendingTheme.text(selected ? "trade_focus" : "trade_select");
            if (Minecraft.getMinecraft().fontRenderer.getStringWidth(hint) <= space)
                GuiDraw.drawText(hint, geometry.statusX + 1, y + 3, 1f, NekoVendingTheme.MUTED, false);
        }
        drawAction(
            context,
            theme,
            geometry.saveX(),
            y,
            NekoTradeCardLayout.SAVE_WIDTH,
            NekoVendingTheme.text(display.isFavourite() ? "fav_remove" : "fav_add"),
            display.isFavourite(),
            true,
            hover == Action.SAVE);
        drawAction(
            context,
            theme,
            geometry.buyX(),
            y,
            NekoTradeCardLayout.BUY_WIDTH,
            ready ? NekoVendingTheme.text("trade_action") : shortStatus(display),
            ready,
            ready,
            hover == Action.BUY);
        drawTradeBorder(display, geometry.buyX(), y, NekoTradeCardLayout.BUY_WIDTH, NekoTradeCardLayout.ACTION_HEIGHT);
        GuiDraw.drawRect(0, 2, 2, height - 4, ready ? 0xffb88747 : 0xffba9470);
    }

    static int tradeBorder(NekoTradeItemDisplay offer) {
        return switch (NekoTradeFilter.state(offer)) {
            case READY -> 0xff388343;
            case COOLDOWN -> 0;
            default -> 0xffb33a31;
        };
    }

    public static void drawTradeBorder(NekoTradeItemDisplay offer, float x, float y, float w, float h) {
        if (offer == null) return;
        int color = tradeBorder(offer);
        if (color == 0) return;
        GuiDraw.drawRect(x + 2, y, w - 4, 1, color);
        GuiDraw.drawRect(x + 2, y + h - 1, w - 4, 1, color);
        GuiDraw.drawRect(x, y + 2, 1, h - 4, color);
        GuiDraw.drawRect(x + w - 1, y + 2, 1, h - 4, color);
    }

    private static String shortStatus(NekoTradeItemDisplay offer) {
        if (offer.isOffMarket()) return NekoTradeFilter.UNAVAILABLE.label();
        if (offer.isBqLocked() || offer.isOneTimeRedeemed() || offer.getCooldownRemaining() > 0)
            return nativeStatus(offer);
        return NekoVendingTheme.text("trade_blocked");
    }

    public static boolean canTrade(NekoTradeItemDisplay offer) {
        return offer != null && NekoTradeFilter.state(offer) == NekoTradeFilter.READY;
    }

    private void drawAction(ModularGuiContext context, WidgetThemeEntry<?> theme, int x, int y, int width,
        String caption, boolean active, boolean enabled, boolean hover) {
        var face = !enabled ? NekoVendingTheme.DISABLED
            : active ? (hover ? NekoVendingTheme.SELECTED_HOVER : NekoVendingTheme.PRESSED)
                : (hover ? NekoVendingTheme.HOVER : NekoVendingTheme.BUTTON);
        face.draw(context, x, y, width, NekoTradeCardLayout.ACTION_HEIGHT, theme.getTheme());
        String label = fit(caption, width - 6, 1f);
        int offset = (width - Minecraft.getMinecraft().fontRenderer.getStringWidth(label)) / 2;
        GuiDraw.drawText(
            label,
            x + offset,
            y + 3,
            1f,
            enabled ? NekoVendingTheme.INK
                : NekoTradeFilter.state(display) == NekoTradeFilter.COOLDOWN ? NekoVendingTheme.MUTED
                    : NekoVendingTheme.DANGER,
            false);
    }

    public static String fit(String text, int width, float scale) {
        net.minecraft.client.gui.FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        return NekoTextFit.fit(text, width, scale, font::getStringWidth);
    }

    public static String nativeStatus(NekoTradeItemDisplay display) {
        if (display == null) return "";
        if (display.isOneTimeRedeemed()) return NekoVendingTheme.text("trade_sold_out");
        if (display.isBqLocked()) return NekoVendingTheme.text("trade_locked");
        if (display.getCooldownRemaining() > 0) return formatCooldown(display.getCooldownRemaining());
        if (display.isTradeable()) return NekoVendingTheme.text("trade_ready");
        String failure = display.getTradeFailure();
        return failure.isEmpty() ? NekoVendingTheme.text("trade_unavailable") : failure;
    }

    /** Display abbreviation only; complete exact long quantities remain in the detail and tooltip. */
    public static String compactQuantity(long amount) {
        if (amount < 1000) return Long.toString(amount);
        String[] units = { "K", "M", "G", "T", "P", "E" };
        double value = amount;
        int unit = -1;
        do {
            value /= 1000d;
            unit++;
        } while (value >= 999.5d && unit < units.length - 1);
        return String.format(java.util.Locale.ROOT, value >= 100 ? "%.0f%s" : "%.1f%s", value, units[unit]);
    }

    private void drawRequirements(int x, int y, int available, ModularGuiContext context) {
        java.util.List<java.util.Map.Entry<String, Long>> currencies = new java.util.ArrayList<>(
            display.getCurrencyCosts()
                .entrySet());
        // Ordinary and shiny wallet payments always take priority over material icons and unknown legacy ids.
        currencies.sort(
            java.util.Comparator.comparingInt(
                entry -> NekoCurrencyRegistrar.NEKO_ID.equals(entry.getKey()) ? 0
                    : NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(entry.getKey()) ? 1 : 2));
        int total = currencies.size() + display.getInputs()
            .size();
        NekoTradeCardLayout.TokenStrip strip = new NekoTradeCardLayout.TokenStrip(available, total);
        for (int i = 0; i < strip.visible; i++) {
            int tokenX = x + i * NekoTradeCardLayout.TOKEN_PITCH;
            if (i < currencies.size()) {
                java.util.Map.Entry<String, Long> currency = currencies.get(i);
                drawToken(
                    NekoCurrencyRegistrar.getItemStack(currency.getKey(), 1),
                    currency.getValue(),
                    tokenX,
                    y,
                    context);
            } else drawChoice(
                display.getInputs()
                    .get(i - currencies.size()),
                tokenX,
                y,
                context);
        }
        drawOverflow(strip, x, y);
        if (total == 0) GuiDraw.drawText(
            fit(NekoVendingTheme.text("trade_free"), available, .7f),
            x,
            y + 5,
            .7f,
            NekoVendingTheme.MUTED,
            false);
    }

    private void drawToken(ItemStack stack, long amount, int x, int y, ModularGuiContext context) {
        GuiDraw.drawRect(x, y, 21, 21, 0x30b6a27b);
        if (stack != null) GuiDraw.drawItem(stack, x + 1, y, 20, 20, (int) context.getCurrentDrawingZ());
        else GuiDraw.drawText("?", x + 6, y + 3, 1f, NekoVendingTheme.GOLD, false);
        String label = compactQuantity(amount);
        int width = Math.max(1, Minecraft.getMinecraft().fontRenderer.getStringWidth(label));
        float scale = Math.min(.85f, 19f / width);
        int pixels = (int) Math.ceil(width * scale);
        GuiDraw.drawRect(x + 19 - pixels, y + 12, pixels + 2, 9, 0xd03b3026);
        GuiDraw.drawText(label, x + 20 - pixels, y + 13, scale, 0xffffffff, false);
    }

    private void drawChoice(NekoBigItemStack choice, int x, int y, ModularGuiContext context) {
        if (choice == null || choice.getBaseStack() == null) return;
        drawToken(choice.getBaseStack(), choice.getStackSize(), x, y, context);
        if (!choice.getAlternatives()
            .isEmpty() || choice.hasOreDict()) GuiDraw.drawText("+", x + 15, y - 2, .7f, NekoVendingTheme.GOLD, true);
    }

    private void drawOverflow(NekoTradeCardLayout.TokenStrip strip, int x, int y) {
        if (strip.hidden == 0 || strip.badgeWidth == 0) return;
        String label = "+" + strip.hidden;
        float scale = Math.min(
            .65f,
            (strip.badgeWidth - 2f) / Math.max(1, Minecraft.getMinecraft().fontRenderer.getStringWidth(label)));
        GuiDraw.drawRect(x + strip.badgeX, y + 5, strip.badgeWidth, 11, 0xffd9caa8);
        GuiDraw.drawText(label, x + strip.badgeX + 1, y + 7, Math.max(.1f, scale), NekoVendingTheme.INK, false);
    }

    private void drawChoices(java.util.List<NekoBigItemStack> choices, int x, int y, int available,
        ModularGuiContext context) {
        NekoTradeCardLayout.TokenStrip strip = new NekoTradeCardLayout.TokenStrip(available, choices.size());
        for (int i = 0; i < strip.visible; i++)
            drawChoice(choices.get(i), x + i * NekoTradeCardLayout.TOKEN_PITCH, y, context);
        drawOverflow(strip, x, y);
    }

    // ==================== Tooltip 构建 ====================

    private void buildTooltip(RichTooltip builder) {
        if (display == null) return;
        describeTrade(builder, display);
    }

    /** One complete tooltip for the card and selected-trade detail, including detached wallet costs. */
    public static void describeTrade(RichTooltip builder, NekoTradeItemDisplay trade) {
        NekoVendingTooltip.describeTrade(builder, trade);
    }

    // ==================== 鼠标交互 ====================

    /** MUI supplies widget-local input coordinates after applying the same scroll and scale as draw. */
    @Override
    public Interactable.Result onMousePressed(int mouseButton) {
        if (mouseButton != 0 || display == null || callback == null) return Interactable.Result.IGNORE;
        if (editMode) {
            pressed = true;
            callback.onTradeSelected(display);
            callback.onEditRequested(display);
            return Interactable.Result.SUCCESS;
        }
        NekoTradeCardLayout geometry = new NekoTradeCardLayout(
            getArea().width,
            getArea().height,
            displayType == NekoDisplayType.LIST,
            display.getDisplayedRequirementCount());
        Action action = NekoTradeCardLayout.resolve(
            geometry.actionAt(getContext().getMouseX(), getContext().getMouseY()),
            Interactable.hasShiftDown(),
            Interactable.hasControlDown(),
            canTrade(display));
        if (action == Action.NONE) return Interactable.Result.IGNORE;
        pressed = true;
        callback.onTradeSelected(display);
        if (action == Action.BUY) callback.onTradeRequested(display);
        else if (action == Action.SAVE) callback.onFavouriteToggled(display);
        return Interactable.Result.SUCCESS;
    }

    /**
     * 鼠标释放处理
     * <p>
     * 释放鼠标按钮时重置按下状态。
     *
     * @param mouseButton 鼠标按钮
     * @return true 表示已处理
     */
    @Override
    public boolean onMouseRelease(int mouseButton) {
        pressed = false;
        return true;
    }

    /**
     * 鼠标离开悬停处理
     * <p>
     * 鼠标离开 Widget 区域时重置按下状态。
     */
    @Override
    public void onMouseEndHover() {
        pressed = false;
        super.onMouseEndHover();
    }

    // ==================== Getter / Setter ====================

    /**
     * 获取交易显示数据
     *
     * @return 显示数据，可能为 null
     */
    public NekoTradeItemDisplay getDisplay() {
        return display;
    }

    /**
     * 获取显示模式
     *
     * @return TILE 或 LIST
     */
    public NekoDisplayType getDisplayType() {
        return displayType;
    }

    /**
     * 设置交易动作回调
     *
     * @param callback 回调实例（可为 null）
     */
    public void setCallback(TradeActionCallback callback) {
        this.callback = callback;
    }

    /**
     * 设置选中状态
     * <p>
     * 由 GUI 层在检测到鼠标悬停时调用，用于绘制选中覆盖层。
     *
     * @param selected true 表示当前被选中（悬停）
     */
    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    /**
     * 是否被选中
     *
     * @return true 表示被选中
     */
    public boolean isSelected() {
        return selected;
    }

    /**
     * 是否处于按下状态
     *
     * @return true 表示按钮被按下
     */
    public boolean isPressed() {
        return pressed;
    }

    /**
     * 设置编辑模式状态
     * <p>
     * 编辑模式下左键点击直接触发编辑请求（无需 Shift/Ctrl），
     * 交易和收藏交互被禁用。
     *
     * @param editMode true 表示处于编辑模式
     */
    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
    }

    /**
     * 是否处于编辑模式
     *
     * @return true 表示处于编辑模式
     */
    public boolean isEditMode() {
        return editMode;
    }
}

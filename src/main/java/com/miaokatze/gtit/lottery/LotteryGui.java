// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.lottery;

import java.util.List;
import java.util.Locale;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.BufferBuilder;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.cleanroommc.modularui.screen.viewport.TransformationMatrix;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoClientBalances;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * 抽奖轮盘 GUI（v1.7.1 目标 E）
 * <p>
 * 作为 {@code NekoVMGuiV2} 主内容 {@code PagedWidget} 的「抽奖」页嵌入（页索引 2），
 * 替换原 {@code createLotteryPagePlaceholder()} 占位。
 * 采用绝对布局（{@link ParentWidget} + pos/size），全部数据读取自客户端缓存
 * {@link LotteryClientData}（服务端通过 {@link LotterySyncPacket} / {@link LotteryResultPacket}
 * 推送刷新）——与签到页同属「S→C 全量同步 + 客户端静态缓存 + 动态绑定」范式：
 * <ul>
 * <li>顶部：卡池标题（v1.7.6 起池切换迁移至左侧 sub-page 标签列，页内不再设按钮行）</li>
 * <li>中部：像素圆盘（奖品按索引沿圆周排列，游标绕圈减速并停在结果格，
 * 由 {@link LotteryAnimationController} 纯客户端时间驱动）</li>
 * <li>底部：抽 1 次 / 抽 10 次按钮（余额不足显示总价+提示）、保底进度</li>
 * </ul>
 * <p>
 * <b>双端安全</b>：所有动态 Supplier 仅在客户端渲染时求值；服务端构建时读到
 * {@link LotteryClientData} 默认值（空池/0 余额），不渲染不影响服务端逻辑。
 * 抽奖判定完全由 {@link LotteryManager} 服务端权威执行，本页仅表现。
 */
public class LotteryGui {

    // ==================== 编辑模式回调（v1.7.0 目标 4） ====================

    /**
     * 抽奖页编辑模式回调接口
     * <p>
     * 由 {@code NekoVMGuiV2} 实现并传入，用于：
     * <ul>
     * <li>查询当前是否处于编辑模式（服务端权威，经同步值到客户端）</li>
     * <li>编辑模式下点击轮盘槽位 → 打开条目编辑面板</li>
     * </ul>
     * 编辑模式下抽奖按钮的抽奖交互被拦截（禁止常规操作）。
     */
    public interface LotteryEditCallback {

        /**
         * 当前是否处于编辑模式
         *
         * @return true 表示处于编辑模式
         */
        boolean isEditMode();

        /**
         * 编辑模式下点击轮盘槽位时触发
         *
         * @param pool      条目所属卡池摘要
         * @param entry     被点击的抽奖条目
         * @param slotIndex 轮盘槽位序号
         */
        void onEditEntryRequested(LotteryClientData.PoolSummary pool, LotteryEntry entry, int slotIndex);
    }

    // Native workspace pixels: no secondary page scale. The parent owns the sole canvas transform.
    private static final int SLOT_SIZE = 24;
    private static final int MAX_SLOTS = LotteryPool.MAX_ENTRIES;
    private static final long RESULT_DISPLAY_MS = 6000L;
    private static final int LIST_CELL = 18, LIST_GAP = 2, LIST_H = 98;
    private static final int DRAW_BTN_W = 94, DRAW_BTN_H = 20, DRAW_BTN_GAP = 8;
    private static final int DRAW_BTN_TEXT_BUDGET = 18;
    private static final int COLOR_LIT_FRAME = NekoVendingTheme.GOLD;
    private static final int COLOR_FINISH_FRAME = NekoVendingTheme.GOLD;
    private static final int COLOR_PITY_BG = 0xffcbb38c;
    private static final int COLOR_PITY_FILL = 0xffa6611e;

    // ==================== 结果揭示状态（v1.7.8 客户端门控） ====================

    /**
     * 已揭示结果对应的结果时间戳（{@link LotteryClientData#getLastResultTimeMs()}）。
     * <p>
     * 揭示 = 动画停格对应当前结果后消费（或跨池等无动画路径直接消费）的上升沿，
     * 由 {@link #tickAnimation()} 在消费点经 {@link #markResultRevealed(long)} 记录。
     * 新结果到达后时间戳自动失配 → 未揭示，无需显式重置。
     */
    private static volatile long revealedResultTimeMs = 0L;
    /** 揭示时刻（墙钟；{@link #RESULT_DISPLAY_MS} 展示窗口由此起算） */
    private static volatile long resultRevealedAtMs = 0L;

    private LotteryGui() {}

    private static String tr(String key, Object... arguments) {
        return IKey.lang("gtit.lottery.ui." + key, arguments)
            .get();
    }

    private static String rarityName(LotteryRarity rarity) {
        return tr(
            "rarity." + rarity.name()
                .toLowerCase(Locale.ROOT));
    }

    /**
     * 记录结果揭示（上升沿）：动画停格对应当前结果后消费、或无动画路径直接消费时，
     * 由 {@link #tickAnimation()} 调用。
     * <p>
     * 幂等：同一结果时间戳重复调用不刷新揭示时刻，防止展示窗口被续期。
     *
     * @param resultTimeMs 被揭示结果的时间戳（{@link LotteryClientData#getLastResultTimeMs()}）
     */
    private static void markResultRevealed(long resultTimeMs) {
        if (resultTimeMs <= 0 || revealedResultTimeMs == resultTimeMs) return;
        revealedResultTimeMs = resultTimeMs;
        resultRevealedAtMs = System.currentTimeMillis();
    }

    /**
     * 当前抽取结果是否已揭示（v1.7.8 客户端门控：动画播完才允许展示结果，防剧透）。
     * <p>
     * 揭示条件（满足其一）：
     * <ul>
     * <li>动画已停格（FINISHED）且绑定的时间戳 = 当前结果时间戳（正常路径）</li>
     * <li>结果已被消费（无未消费结果）且动画不在旋转中（跨池/槽位无效等
     * 无动画直接消费路径）</li>
     * </ul>
     * 仅对 {@link LotteryClientData#RESULT_SUCCESS} 有意义；失败结果码不启动动画、
     * 无剧透风险，其提示条不经过本门控（窗口自结果到达时刻起算）。
     *
     * @return true 表示当前成功结果可展示
     */
    private static boolean isResultRevealed() {
        if (LotteryClientData.getLastResultCode() != LotteryClientData.RESULT_SUCCESS) return false;
        long resultTimeMs = LotteryClientData.getLastResultTimeMs();
        if (resultTimeMs <= 0) return false;
        LotteryAnimationController anim = LotteryAnimationController.getInstance();
        // 正常路径：动画停格且停格对应的就是当前结果
        if (anim.isFinished() && anim.getAnimatingResultTimeMs() == resultTimeMs) return true;
        // 无动画路径：结果已消费且不在旋转（跨池/无效槽位直接消费）
        return !LotteryClientData.hasUnconsumedResult() && !anim.isSpinning();
    }

    // ==================== 页面构建入口 ====================

    /**
     * 构建抽奖页（供 {@code NekoVMGuiV2} 主内容 PagedWidget 添加为页 2）
     *
     * @param machine      触发 GUI 的猫猫售货机 V2 机器（出货槽定位，抽奖请求包携带其坐标）
     * @param editCallback 编辑模式回调（v1.7.0 目标 4）；null 表示不支持编辑模式
     * @return 原生工作区页面；子区域随主面板改变尺寸，无独立缩放
     */
    public static IWidget createLotteryPage(IGregTechTileEntity machine, LotteryEditCallback editCallback) {
        return createLotteryPage(machine, editCallback, 280, 252);
    }

    /** Width/height are initial native workspace bounds; relative children follow every parent resize. */
    public static IWidget createLotteryPage(IGregTechTileEntity machine, LotteryEditCallback editCallback, int width,
        int height) {
        ParentWidget<?> page = new ParentWidget<>().size(width, height)
            .sizeRel(1f)
            .background(NekoVendingTheme.PANEL);
        page.child(createTitle(editCallback));
        page.child(createDrawButtons(machine, editCallback));
        page.child(createWheelArea(editCallback));
        page.child(createResultMessage());
        page.child(createMultiResultList());
        page.child(createPityProgress());
        return page;
    }

    // ==================== 标题 ====================

    /** 标题行：「猫猫扭蛋 - 池名」（金色，居中；编辑模式附加红色标识） */
    private static IWidget createTitle(LotteryEditCallback editCallback) {
        return new NekoSingleLineTextWidget(IKey.dynamic(() -> {
            String text = tr("title");
            // v1.7.6：池切换迁至左侧标签列，标题附加当前选中池名作指示
            LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
            if (pool != null && pool.name != null && !pool.name.isEmpty()) {
                text += " · " + pool.name;
            }
            if (editCallback != null && editCallback.isEditMode()) {
                text += " " + EnumChatFormatting.RED + tr("editing");
            }
            return text;
        })).left(8)
            .right(8)
            .top(6)
            .height(11)
            .color(NekoVendingTheme.INK)
            .textAlign(Alignment.Center)
            .shadow(false);
    }

    /** 货币显示名（neko → 猫猫币，shimmeringNeko → 闪烁猫猫币） */
    private static String currencyName(String currencyId) {
        return NekoVendingTheme.coinName(currencyId, currencyId == null ? "?" : currencyId);
    }

    // ==================== 消耗展示（v1.7.6 costItems 口径） ====================

    /**
     * 客户端可校验的货币充足性（物品消耗由服务端 canAfford 二次校验，客户端不预检输入槽）
     *
     * @param pool  卡池摘要
     * @param count 连抽次数
     * @return true 表示货币需求全部满足（或无货币需求）
     */
    private static boolean currencyAffordable(LotteryClientData.PoolSummary pool, int count) {
        if (pool == null) return false;
        for (com.miaokatze.gtit.trade.v2.NekoBigItemStack cost : pool.costItems) {
            if (cost == null || cost.getBaseStack() == null) continue;
            String cid = NekoCurrencyRegistrar.getNekoCurrencyId(cost.getBaseStack());
            if (cid != null && NekoClientBalances.getBalance(cid) < cost.getStackSize() * count) {
                return false;
            }
        }
        return true;
    }

    /**
     * 消耗摘要文本（按钮面用，如「5币+2面包」；无消耗显示「免费」）
     * <p>
     * v1.7.6 G4：货币名改用单字缩写（猫猫币→币、闪烁猫猫币→闪币）防按钮文本溢出，
     * 完整货币名见按钮 tooltip 明细。
     */
    private static String costSummary(LotteryClientData.PoolSummary pool, int count) {
        if (pool == null || pool.costItems.isEmpty()) return tr("free");
        StringBuilder sb = new StringBuilder();
        for (com.miaokatze.gtit.trade.v2.NekoBigItemStack cost : pool.costItems) {
            if (cost == null || cost.getBaseStack() == null || cost.getStackSize() <= 0) continue;
            if (sb.length() > 0) sb.append("+");
            int total = cost.getStackSize() * count;
            String cid = NekoCurrencyRegistrar.getNekoCurrencyId(cost.getBaseStack());
            if (cid != null) {
                sb.append(tr("cost_short", total, shortCurrencyName(cid)));
            } else {
                sb.append(
                    tr(
                        "cost_short",
                        total,
                        cost.getBaseStack()
                            .getDisplayName()));
            }
        }
        return sb.length() == 0 ? tr("free") : sb.toString();
    }

    /**
     * 货币按钮面缩写（G4：防按钮文本溢出；tooltip 明细仍用 {@link #currencyName} 全名）
     * <ul>
     * <li>猫猫币 → 币</li>
     * <li>闪烁猫猫币 → 闪币</li>
     * <li>其他 → 全名（兜底）</li>
     * </ul>
     */
    private static String shortCurrencyName(String currencyId) {
        if (NekoCurrencyRegistrar.NEKO_ID.equals(currencyId)) return tr("coin_short");
        if (NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(currencyId)) return tr("shimmer_short");
        return currencyName(currencyId);
    }

    // ==================== 轮盘区（v1.7.8 动态布局） ====================

    /**
     * 轮盘区：槽位数 = 当前池条目数（1..{@link #MAX_SLOTS}），奖品顺时针等角排列。
     * 像素盘面、游标与原奖品格同一画布绘制；右侧两列保留十连结果。
     * <p>
     * 绘制结构（v1.7.8 起整区自绘，替代原 per-slot widget 循环——槽位数随条目数
     * 动态变化，ModularUI2 运行期改 pos 不可靠）：
     * <ul>
     * <li>整区自绘层：每格「槽底（按稀有度）→ 物品图标 → 稀有度角标」同帧绘制，
     * 其上叠点亮高亮框与中心游标，停格后仅轻微变换金色明度</li>
     * <li>整区隐形交互层：一个覆盖全区的 {@link ButtonWidget}，tooltip 与编辑点击
     * 统一经 {@link #hitSlot(IWidget)} 命中测试定位槽位（绝对鼠标坐标 − 区域绝对坐标）</li>
     * </ul>
     * 点亮格由 {@link LotteryAnimationController#getCurrentLitSlot()} 决定；
     * 自绘层每帧求值前先 {@link #tickAnimation()} 推进动画状态并消费未处理结果
     * （启动动画），保证同一结果只触发一次。
     *
     * @param editCallback 编辑模式回调；null 时交互层不提供编辑点击
     */
    private static IWidget createWheelArea(LotteryEditCallback editCallback) {
        ParentWidget<?> frame = new ParentWidget<>().left(8)
            .right(8)
            .top(LotteryWheelLayout.FRAME_TOP)
            .bottom(LotteryWheelLayout.FRAME_BOTTOM)
            .background(NekoVendingTheme.INPUT);
        // Keep equal gutters so the ten-draw result strip never shifts the dial.
        ParentWidget<?> wheel = new ParentWidget<>().left(LotteryWheelLayout.SIDE_SPACE - 8)
            .right(LotteryWheelLayout.SIDE_SPACE - 8)
            .heightRel(1f);

        // 整区自绘层：槽底 + 物品 + 角标 + 点亮框 + 指针（同帧一次绘完）
        wheel.child(new IDrawable.DrawableWidget((context, dx, dy, w, h, theme) -> {
            tickAnimation();
            int n = wheelSlotCount();
            if (n <= 0) return; // 空池不渲染
            drawPixelWheel(w, h, n);
            NekoGuiTextures.SIGNIN_PAW_STAMP.draw(context, w / 2 - 7, h / 2 - 7, 14, 14, theme);
            // 1) 逐格：槽位底 → 物品图标 → 稀有度角标
            for (int i = 0; i < n; i++) {
                int[] tl = LotteryWheelLayout.slotTopLeft(i, n, w, h);
                slotTexture(i).draw(context, tl[0], tl[1], SLOT_SIZE, SLOT_SIZE, theme);
                slotItem(i).draw(context, tl[0] + 4, tl[1] + 4, 16, 16, theme);
                cornerTexture(i).draw(context, tl[0] + SLOT_SIZE - 6, tl[1] - 1, 7, 7, theme);
            }
            // 原控制器决定格序与停格；盘面仅将该状态画成圆周游标。
            LotteryAnimationController anim = LotteryAnimationController.getInstance();
            int lit = anim.getCurrentLitSlot();
            if (lit < 0 || lit >= n) return;
            int[] litTl = LotteryWheelLayout.slotTopLeft(lit, n, w, h);
            int color = anim.isFinished() ? COLOR_FINISH_FRAME : COLOR_LIT_FRAME;
            if (anim.isFinished() && !anim.isFinishBlinkOn()) color = 0xffc6aa6b;
            drawFrame(litTl[0] - 1, litTl[1] - 1, SLOT_SIZE + 2, SLOT_SIZE + 2, color);
            int needleX = litTl[0] + SLOT_SIZE / 2, needleY = litTl[1] + SLOT_SIZE / 2;
            if (Math.min(w, h) >= 132) {
                double angle = anim.getNeedlePosition() * Math.PI * 2 / n - Math.PI / 2;
                int radius = LotteryWheelLayout.prizeRadius(w, h);
                needleX = w / 2 + (int) Math.round(Math.cos(angle) * radius);
                needleY = h / 2 + (int) Math.round(Math.sin(angle) * radius);
            }
            int tipX = needleX, tipY = needleY, pointer = color;
            Platform.setupDrawColor();
            Platform.startDrawing(Platform.DrawMode.QUADS, Platform.VertexFormat.POS_COLOR, buffer -> {
                drawPixelLine(buffer, w / 2, h / 2, tipX, tipY, pointer, 15);
                drawPixelDisc(buffer, w / 2, h / 2, 6, NekoVendingTheme.GOLD);
                drawPixelDisc(buffer, w / 2, h / 2, 3, NekoVendingTheme.LIGHT);
            });
            Platform.endDrawColor();
        }).sizeRel(1f));

        wheel.child(
            new TextWidget<>(IKey.lang("gtit.lottery.ui.select_pool")).sizeRel(1f)
                .color(NekoVendingTheme.MUTED)
                .textAlign(Alignment.Center)
                .shadow(false)
                .setEnabledIf(w -> wheelSlotCount() == 0));

        // 整区隐形交互层：tooltip（悬停槽位）+ 编辑点击（编辑模式命中槽位）
        // 无背景/覆盖物 → 完全透明；空 tooltip 不渲染（RichTooltip.isEmpty 直接跳过）
        ButtonWidget<?> hitLayer = new ButtonWidget<>().sizeRel(1f)
            .background(IDrawable.EMPTY)
            .hoverBackground(IDrawable.EMPTY);
        hitLayer.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            int index = hitSlot(hitLayer);
            if (index < 0) return; // 未命中任何槽位：空 tooltip 不显示
            slotTooltip(t, index);
            LotteryEntry entry = entryAt(index);
            if (entry != null && editCallback != null && editCallback.isEditMode()) {
                t.addLine(IKey.str(EnumChatFormatting.GOLD + tr("edit_entry", entry.getId())));
            }
        })
            .tooltipAutoUpdate(true);
        hitLayer.onMouseTapped(mouse -> {
            if (mouse != 0 || editCallback == null || !editCallback.isEditMode()) return false;
            int index = hitSlot(hitLayer);
            if (index < 0) return false; // 命中间隙：不消费，点击穿透
            LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
            LotteryEntry entry = entryAt(index);
            if (pool != null && entry != null) {
                editCallback.onEditEntryRequested(pool, entry, index);
            }
            return true;
        });
        wheel.child(hitLayer);
        return frame.child(wheel);
    }

    /** 当前选中池条目数（= 轮盘槽位数，钳制到 {@link #MAX_SLOTS}；空池返回 0） */
    private static int wheelSlotCount() {
        LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
        if (pool == null || pool.entries == null) return 0;
        return Math.min(pool.entries.size(), MAX_SLOTS);
    }

    /**
     * Both click and tooltip map slot rectangles through the widget's complete MUI transform.
     * Area.x/y are layout coordinates, NOT screen pixels after the fullscreen canvas is scaled.
     * LocatedWidget is deliberately evaluated on each event, never cached across resize.
     */
    private static int hitSlot(IWidget widget) {
        if (widget == null || !widget.isValid()) return -1;
        GuiContext context = widget.getContext();
        TransformationMatrix matrix = LocatedWidget.of(widget)
            .getTransformationMatrix();
        return LotteryWheelLayout.hitSlot(
            context.getAbsMouseX(),
            context.getAbsMouseY(),
            wheelSlotCount(),
            widget.getArea().width,
            widget.getArea().height,
            matrix::transformX,
            matrix::transformY);
    }

    /** GUI 像素圆盘，不使用模型、GL 旋转或额外画布缩放。 */
    private static void drawPixelWheel(int width, int height, int count) {
        int cx = width / 2, cy = height / 2;
        int radius = Math.min(width, height) / 2 - LotteryWheelLayout.RIM_INSET;
        Platform.setupDrawColor();
        Platform.startDrawing(Platform.DrawMode.QUADS, Platform.VertexFormat.POS_COLOR, buffer -> {
            drawPixelDisc(buffer, cx, cy + 2, radius, 0x285a4526);
            drawPixelDisc(buffer, cx, cy, radius, 0xff95602c);
            drawPixelDisc(buffer, cx, cy, radius - 2, 0xffffe8b6);
            drawPixelDisc(buffer, cx, cy, radius - 5, 0xffc49252);
            drawPixelDisc(buffer, cx, cy, radius - 6, 0xfff3dfb6);
            int r = radius - 7;
            for (int i = 0; i < count; i++) {
                double angle = i * 2 * Math.PI / count - Math.PI / 2;
                if ((i & 1) != 0) {
                    for (int k = 0; k < 8; k++) {
                        double a = angle + (k / 4.0 - 1) * Math.PI / count;
                        double b = angle + ((k + 1) / 4.0 - 1) * Math.PI / count;
                        buffer.pos(cx, cy, 0)
                            .color(229, 197, 144, 255)
                            .endVertex();
                        buffer.pos(cx + Math.cos(b) * r, cy + Math.sin(b) * r, 0)
                            .color(229, 197, 144, 255)
                            .endVertex();
                        buffer.pos(cx + Math.cos(a) * r, cy + Math.sin(a) * r, 0)
                            .color(229, 197, 144, 255)
                            .endVertex();
                        buffer.pos(cx, cy, 0)
                            .color(229, 197, 144, 255)
                            .endVertex();
                    }
                }
                for (int k = 0; k < 4; k++) {
                    double a = angle + k * Math.PI / (2 * count);
                    int x = cx + (int) Math.round(Math.cos(a) * (radius - 3));
                    int y = cy + (int) Math.round(Math.sin(a) * (radius - 3));
                    int d = k == 0 ? 1 : 0;
                    GuiDraw.drawRectRaw(buffer, x - d, y - d, x + d + 1, y + d + 1, 0xffad7131);
                }
            }
            for (int i = 0; i < count; i++) {
                double angle = (i + .5) * Math.PI * 2 / count - Math.PI / 2;
                int x = cx + (int) Math.round(Math.cos(angle) * (radius - 6));
                int y = cy + (int) Math.round(Math.sin(angle) * (radius - 6));
                drawPixelLine(buffer, cx, cy, x, y, 0x609c875f, 0);
            }
            drawPixelDisc(buffer, cx, cy, 13, 0xffa16931);
            drawPixelDisc(buffer, cx, cy, 12, 0xffffdc87);
            drawPixelDisc(buffer, cx, cy, 10, 0xfff4be65);
            drawPixelDisc(buffer, cx, cy, 8, 0xffffedbe);
        });
        Platform.endDrawColor();
    }

    private static void drawPixelDisc(BufferBuilder buffer, int cx, int cy, int radius, int color) {
        for (int y = -radius; y <= radius; y++) {
            int half = (int) Math.sqrt(radius * radius - y * y);
            GuiDraw.drawRectRaw(buffer, cx - half, cy + y, cx + half + 1, cy + y + 1, color);
        }
    }

    /** 只画到奖品前沿，游标不会盖住物品图标。 */
    private static void drawPixelLine(BufferBuilder buffer, int x0, int y0, int x1, int y1, int color, int endInset) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        int end = Math.max(0, steps - endInset);
        for (int i = 0; i <= end; i++) {
            int x = x0 + (int) Math.round((x1 - x0) * i / (double) Math.max(1, steps));
            int y = y0 + (int) Math.round((y1 - y0) * i / (double) Math.max(1, steps));
            GuiDraw.drawRectRaw(buffer, x, y, x + 1, y + 1, color);
        }
    }

    private static final IDrawable PRIZE_NORMAL = NekoVendingTheme.surface(0xfffff1d3, 0xffaa895d);
    private static final IDrawable PRIZE_EPIC = NekoVendingTheme.surface(0xffffe3ab, 0xffbc792d);
    private static final IDrawable PRIZE_LEGENDARY = NekoVendingTheme.surface(0xffffce77, 0xff994314);

    private static IDrawable slotTexture(int index) {
        LotteryEntry entry = entryAt(index);
        if (entry == null) return PRIZE_NORMAL;
        switch (entry.getRarity()) {
            case LEGENDARY:
                return PRIZE_LEGENDARY;
            case EPIC:
                return PRIZE_EPIC;
            default:
                return PRIZE_NORMAL;
        }
    }

    /** 槽位物品图标（条目展示物品堆；货币奖品显示对应猫猫币） */
    private static IDrawable slotItem(int index) {
        LotteryEntry entry = entryAt(index);
        if (entry == null) return IDrawable.EMPTY;
        ItemStack stack = entry.getDisplayStack();
        if (stack == null) return IDrawable.EMPTY;
        return new ItemDrawable(stack);
    }

    /** 稀有度角标纹理（RARE→蓝，EPIC→紫，LEGENDARY→橙，COMMON→空） */
    private static IDrawable cornerTexture(int index) {
        LotteryEntry entry = entryAt(index);
        if (entry == null) return IDrawable.EMPTY;
        switch (entry.getRarity()) {
            case RARE:
                return NekoGuiTextures.LOTTERY_CORNER_BLUE;
            case EPIC:
                return NekoGuiTextures.LOTTERY_CORNER_PURPLE;
            case LEGENDARY:
                return NekoGuiTextures.LOTTERY_CORNER_ORANGE;
            default:
                return IDrawable.EMPTY;
        }
    }

    /** 槽位 tooltip：条目物品名 + 稀有度 + 数量区间 + 权重 */
    private static void slotTooltip(com.cleanroommc.modularui.screen.RichTooltip t, int index) {
        NekoVendingTheme.tooltip(t);
        LotteryEntry entry = entryAt(index);
        if (entry == null) return;
        if (entry.isEmptyPlaceholder()) {
            t.addLine(IKey.lang("gtit.lottery.ui.empty_prize", entry.getId()));
            t.addLine(IKey.lang("gtit.lottery.ui.configure_prize"));
            return;
        }
        ItemStack stack = entry.getDisplayStack();
        String name = stack != null ? stack.getDisplayName() : entry.getId();
        LotteryRarity rarity = entry.getRarity();
        t.addLine(IKey.str(rarity.getColor() + name));
        t.addLine(IKey.str(EnumChatFormatting.GRAY + tr("rarity", rarity.getColor() + rarityName(rarity))));
        if (entry.getMinAmount() != entry.getMaxAmount()) {
            t.addLine(
                IKey.str(EnumChatFormatting.GRAY + tr("amount_range", entry.getMinAmount(), entry.getMaxAmount())));
        } else {
            t.addLine(IKey.str(EnumChatFormatting.GRAY + tr("amount", entry.getMinAmount())));
        }
        LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
        if (pool != null && pool.entries.size() > 0) {
            long totalWeight = 0;
            for (LotteryEntry e : pool.entries) {
                if (e != null && e.isDrawable()) totalWeight += e.getWeight();
            }
            if (totalWeight > 0) {
                String pct = String.format(Locale.ROOT, "%.2f", 100.0 * entry.getWeight() / totalWeight);
                t.addLine(IKey.str(EnumChatFormatting.GRAY + tr("chance", pct + "%")));
            }
        }
    }

    /** 按槽位序号取当前选中池条目（越界/无池返回 null） */
    private static LotteryEntry entryAt(int index) {
        LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
        if (pool == null || index < 0 || index >= pool.entries.size()) return null;
        return pool.entries.get(index);
    }

    /** 绘制 1px 高亮边框（点亮格用，GuiDraw 自绘四边） */
    private static void drawFrame(int x, int y, int w, int h, int color) {
        GuiDraw.drawRect(x, y, w, 1, color); // 上
        GuiDraw.drawRect(x, y + h - 1, w, 1, color); // 下
        GuiDraw.drawRect(x, y, 1, h, color); // 左
        GuiDraw.drawRect(x + w - 1, y, 1, h, color); // 右
    }

    // ==================== 动画驱动 ====================

    /**
     * 动画推进（每个动态 Supplier 求值前调用，幂等）：
     * <ol>
     * <li>若 {@link LotteryClientData#hasUnconsumedResult()} 有新结果 → 启动动画</li>
     * <li>动画到达 {@link LotteryAnimationController#isFinished()} 后再调用
     * {@link LotteryClientData#consumeDrawResult()}，确保结果/物品提示在动画完全停止后输出</li>
     * <li>推进 {@link LotteryAnimationController#onUpdate()}（SPINNING 超时 → FINISHED）</li>
     * </ol>
     * 10 连停格取结果中最高稀有度条目的槽位索引（快速闪过其余，聚焦最高奖）。
     */
    private static void tickAnimation() {
        LotteryAnimationController anim = LotteryAnimationController.getInstance();
        if (LotteryClientData.hasUnconsumedResult()) {
            String poolId = LotteryClientData.getLastResultPoolId();
            List<LotteryClientData.DrawResult> results = LotteryClientData.getLastResults();
            LotteryClientData.PoolSummary pool = LotteryClientData.getPool(poolId);
            int slotCount = pool != null ? pool.entries.size() : 0;
            boolean quick = results.size() > 1;
            int target = quick ? highestRaritySlot(results) : (results.isEmpty() ? -1 : results.get(0).slotIndex);
            long resultTimeMs = LotteryClientData.getLastResultTimeMs();

            if (anim.isFinished() && anim.getAnimatingResultTimeMs() == resultTimeMs) {
                // v1.7.7 G3：动画已完整停止，且停格对应本次结果，才消费结果
                // 保持 FINISHED 态供结果展示区读取，consume 仅防止同一结果重复触发动画
                LotteryClientData.consumeDrawResult();
                // v1.7.8 门控：停格消费即揭示（展示窗口自此上升沿起算）
                markResultRevealed(resultTimeMs);
            } else if (!anim.isSpinning()) {
                // IDLE 或旧动画已停格：启动新动画（跨池/槽位无效时直接消费，避免无限挂起）
                if (slotCount > 0 && poolId.equals(LotteryClientData.getSelectedPoolId())) {
                    anim.startAnimation(poolId, target, slotCount, quick);
                    anim.setAnimatingResultTimeMs(resultTimeMs);
                } else {
                    // 无动画路径：直接消费并立即揭示（无剧透对象）
                    LotteryClientData.consumeDrawResult();
                    markResultRevealed(resultTimeMs);
                }
            }
            // SPINNING 期间不处理：等待动画自然结束，避免提前消费导致结果先出
        }
        anim.onUpdate();
    }

    /** 10 连结果中最高稀有度条目的槽位索引（同级取先出者；无有效槽位取 0） */
    private static int highestRaritySlot(List<LotteryClientData.DrawResult> results) {
        int bestSlot = 0;
        int bestOrdinal = -1;
        for (LotteryClientData.DrawResult r : results) {
            if (r == null) continue;
            int ordinal = r.rarity()
                .ordinal();
            if (ordinal > bestOrdinal && r.slotIndex >= 0) {
                bestOrdinal = ordinal;
                bestSlot = r.slotIndex;
            }
        }
        return bestSlot;
    }

    // ==================== 结果提示与 10 连列表 ====================

    /**
     * 单抽结果 / 错误提示条（限时 {@link #RESULT_DISPLAY_MS} 毫秒）。
     * <p>
     * 单抽动画停格后显示中奖条目（稀有度色 + 物品名 ×数量，保底附加标注）；
     * 失败结果码（余额不足/池缺失/错误）立即显示红色原因；
     * 10 连期间由 {@link #createMultiResultList()} 列表展示，本条显示汇总。
     * <p>
     * v1.7.8 门控：成功结果未揭示（动画旋转中）时显示「抽取中...」，
     * 揭示后展示窗口自揭示时刻（{@link #resultRevealedAtMs}）起算；
     * 失败结果码无动画，窗口自结果到达时刻起算。
     */
    private static IWidget createResultMessage() {
        return new NekoSingleLineTextWidget(IKey.dynamic(() -> {
            int code = LotteryClientData.getLastResultCode();
            if (code == LotteryClientData.RESULT_NONE) return tr("reveal_hint");
            if (code == LotteryClientData.RESULT_SUCCESS) {
                // 成功：未揭示期间显示「抽取中...」（动画期间不设窗口限制）；
                // 揭示后窗口自揭示时刻起算
                if (isResultRevealed() && System.currentTimeMillis() - resultRevealedAtMs > RESULT_DISPLAY_MS) {
                    return "";
                }
                return successSummary();
            }
            // 失败码：无动画，窗口自结果到达时刻起算
            if (System.currentTimeMillis() - LotteryClientData.getLastResultTimeMs() > RESULT_DISPLAY_MS) return "";
            switch (code) {
                case LotteryClientData.RESULT_INSUFFICIENT:
                    return EnumChatFormatting.RED + tr("insufficient_cost");
                case LotteryClientData.RESULT_POOL_MISSING:
                    return EnumChatFormatting.RED + tr("pool_missing");
                case LotteryClientData.RESULT_ERROR:
                    return EnumChatFormatting.RED + tr("draw_error");
                default:
                    return "";
            }
        })).left(8)
            .right(8)
            .bottom(26)
            .height(12)
            .color(NekoVendingTheme.INK)
            .textAlign(Alignment.Center)
            .shadow(false);
    }

    /**
     * 成功结果汇总文本（单抽=中奖条目，10 连=最高稀有度条目）
     * <p>
     * v1.7.8 门控：结果未揭示（动画旋转中）时仅显示「抽取中...」，停格揭示后才展示条目。
     */
    private static String successSummary() {
        List<LotteryClientData.DrawResult> results = LotteryClientData.getLastResults();
        if (results.isEmpty()) return "";
        if (!isResultRevealed()) return tr("drawing");
        if (results.size() > 1) {
            // 10 连：揭示后提示最高奖（列表区已展示全部）
            LotteryClientData.DrawResult best = bestResult(results);
            return resultText(best, tr("best_prize") + " ");
        }
        // 单抽：揭示后展示
        return resultText(results.get(0), "");
    }

    /** 单条结果文本（稀有度 + 条目名 ×数量，保底标注） */
    private static String resultText(LotteryClientData.DrawResult result, String prefix) {
        if (result == null) return "";
        LotteryRarity rarity = result.rarity();
        String name = resultEntryName(result);
        String text = prefix + rarityName(rarity) + " · " + name + " ×" + result.amount;
        if (result.isPity) {
            text += " " + tr("guaranteed_prize");
        }
        return text;
    }

    /** 结果条目显示名（按条目 ID 查池配置取物品名，查不到回退条目 ID） */
    private static String resultEntryName(LotteryClientData.DrawResult result) {
        LotteryClientData.PoolSummary pool = LotteryClientData.getPool(LotteryClientData.getLastResultPoolId());
        if (pool != null) {
            for (LotteryEntry entry : pool.entries) {
                if (entry != null && result.entryId.equals(entry.getId())) {
                    ItemStack stack = entry.getDisplayStack();
                    return stack != null ? stack.getDisplayName() : entry.getId();
                }
            }
        }
        return result.entryId;
    }

    /** 结果列表中最高稀有度条目（同级取先出者） */
    private static LotteryClientData.DrawResult bestResult(List<LotteryClientData.DrawResult> results) {
        LotteryClientData.DrawResult best = null;
        for (LotteryClientData.DrawResult r : results) {
            if (r == null) continue;
            if (best == null || r.rarity()
                .ordinal()
                > best.rarity()
                    .ordinal()) {
                best = r;
            }
        }
        return best;
    }

    /**
     * 10 连结果格子列表（右侧 5 行 × 2 列，每格 18x18：槽位底 + 物品 + 角标）。
     * <p>
     * 仅当最近结果为 10 连（结果数 > 1）且未超时显示；动画停格后逐格点亮
     * 高稀有度（≥EPIC）结果格，聚焦大奖。
     * <p>
     * v1.7.8 门控：{@link #multiResultAt(int)} 在结果揭示前一律返回 null
     * （动画旋转期间列表整体为空，修 10 连剧透），展示窗口自揭示时刻起算。
     */
    private static IWidget createMultiResultList() {
        ParentWidget<?> list = new ParentWidget<>().right(16)
            .verticalCenter()
            .size(2 * (LIST_CELL + LIST_GAP) - LIST_GAP, LIST_H);
        int cols = 2;
        int startX = 0;
        for (int i = 0; i < 10; i++) {
            final int index = i;
            int col = index % cols;
            int row = index / cols;
            int x = startX + col * (LIST_CELL + LIST_GAP);
            int y = row * (LIST_CELL + LIST_GAP);

            // 槽位底（按结果稀有度；无该序号结果或非 10 连时为空）
            list.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> multiSlotTexture(index))).pos(x, y)
                    .size(LIST_CELL, LIST_CELL));

            // 物品图标（14x14 居中）
            list.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> multiSlotItem(index))).pos(x + 2, y + 2)
                    .size(14, 14)
                    .tooltipBuilder(t -> multiSlotTooltip(t, index))
                    .tooltipAutoUpdate(true));

            // 高稀有度高亮框（揭示后 ≥EPIC 格金色描边；multiResultAt 未揭示返回 null 已含门控）
            list.child(new IDrawable.DrawableWidget((context, dx, dy, w, h, theme) -> {
                LotteryClientData.DrawResult result = multiResultAt(index);
                if (result == null || !result.isHighRarity) return;
                drawFrame(dx, dy, w, h, COLOR_FINISH_FRAME);
            }).pos(x - 1, y - 1)
                .size(LIST_CELL + 2, LIST_CELL + 2));
        }
        return list;
    }

    /**
     * 取第 index 条 10 连结果（非 10 连/越界/超时返回 null）
     * <p>
     * v1.7.8 门控：结果未揭示（动画旋转中）返回 null——修 10 连列表在轮盘
     * 停格前逐格展示奖品的剧透问题；展示窗口自揭示时刻（{@link #resultRevealedAtMs}）起算。
     */
    private static LotteryClientData.DrawResult multiResultAt(int index) {
        if (LotteryClientData.getLastResultCode() != LotteryClientData.RESULT_SUCCESS) return null;
        if (!isResultRevealed()) return null; // 未揭示：列表整体不展示（防剧透）
        if (System.currentTimeMillis() - resultRevealedAtMs > RESULT_DISPLAY_MS) return null;
        List<LotteryClientData.DrawResult> results = LotteryClientData.getLastResults();
        if (results.size() <= 1) return null; // 单抽不走列表
        return index >= 0 && index < results.size() ? results.get(index) : null;
    }

    /** 10 连列表槽位底纹理（按结果稀有度） */
    private static IDrawable multiSlotTexture(int index) {
        LotteryClientData.DrawResult result = multiResultAt(index);
        if (result == null) return IDrawable.EMPTY;
        switch (result.rarity()) {
            case LEGENDARY:
                return NekoGuiTextures.LOTTERY_SLOT_EPIC;
            case EPIC:
                return NekoGuiTextures.LOTTERY_SLOT_RARE;
            default:
                return NekoGuiTextures.LOTTERY_SLOT_NORMAL;
        }
    }

    /** 10 连列表物品图标（按结果条目 ID 查池配置） */
    private static IDrawable multiSlotItem(int index) {
        LotteryClientData.DrawResult result = multiResultAt(index);
        if (result == null) return IDrawable.EMPTY;
        LotteryEntry entry = resultEntry(result);
        if (entry == null) return IDrawable.EMPTY;
        ItemStack stack = entry.getDisplayStack();
        return stack != null ? new ItemDrawable(stack) : IDrawable.EMPTY;
    }

    /** 10 连列表 tooltip（物品名 + 稀有度 + 数量 + 保底标注） */
    private static void multiSlotTooltip(com.cleanroommc.modularui.screen.RichTooltip t, int index) {
        NekoVendingTheme.tooltip(t);
        LotteryClientData.DrawResult result = multiResultAt(index);
        if (result == null) return;
        LotteryRarity rarity = result.rarity();
        t.addLine(
            IKey.str(rarity.getColor() + resultEntryName(result) + EnumChatFormatting.RESET + " ×" + result.amount));
        t.addLine(IKey.str(EnumChatFormatting.GRAY + tr("rarity", rarity.getColor() + rarityName(rarity))));
        if (result.isPity) {
            t.addLine(IKey.str(EnumChatFormatting.LIGHT_PURPLE + tr("guaranteed_prize")));
        }
    }

    /** 按结果查池配置条目（供取物品堆） */
    private static LotteryEntry resultEntry(LotteryClientData.DrawResult result) {
        LotteryClientData.PoolSummary pool = LotteryClientData.getPool(LotteryClientData.getLastResultPoolId());
        if (pool == null) return null;
        for (LotteryEntry entry : pool.entries) {
            if (entry != null && result.entryId.equals(entry.getId())) return entry;
        }
        return null;
    }

    // ==================== 保底进度 ====================

    /**
     * 保底进度：文本（距保底 x/y）+ 进度条。
     * <p>
     * 保底未启用或阈值为 0 时显示「本池无保底」；计数读取
     * {@link LotteryClientData#getPityCounter}（团队共享，随同步包刷新）。
     */
    private static IWidget createPityProgress() {
        ParentWidget<?> box = new ParentWidget<>().left(8)
            .right(8)
            .bottom(8)
            .height(17);

        // 文本行
        box.child(new TextWidget<>(IKey.dynamic(() -> {
            LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
            if (pool == null) return "";
            if (!pool.pityEnabled || pool.hardPityThreshold <= 0) {
                return tr("no_pity");
            }
            int pity = LotteryClientData.getPityCounter(pool.id);
            LotteryRarity guaranteed = LotteryRarity.fromString(pool.guaranteedRarity);
            boolean hasPityPrize = false;
            for (LotteryEntry entry : pool.entries) {
                if (entry != null && entry.isDrawable()
                    && entry.getRarity()
                        .isAtLeast(guaranteed)) {
                    hasPityPrize = true;
                    break;
                }
            }
            if (!hasPityPrize) return tr("no_pity_prize");
            String count = pity + "/" + pool.hardPityThreshold;
            return tr("pity_counter", count, rarityName(guaranteed));
        })).pos(0, 0)
            .widthRel(1f)
            .height(9)
            .textAlign(Alignment.Center)
            .color(NekoVendingTheme.INK)
            .shadow(false));

        // 进度条（宽 120 居中）
        box.child(new IDrawable.DrawableWidget((context, x, y, w, h, theme) -> {
            LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
            GuiDraw.drawRect(x, y, w, h, COLOR_PITY_BG);
            if (pool == null || !pool.pityEnabled || pool.hardPityThreshold <= 0) return;
            float progress = Math.min(1f, LotteryClientData.getPityCounter(pool.id) / (float) pool.hardPityThreshold);
            int fillW = Math.round((w - 2) * progress);
            if (fillW > 0) {
                GuiDraw.drawRect(x + 1, y + 1, fillW, h - 2, COLOR_PITY_FILL);
            }
        }).horizontalCenter()
            .top(12)
            .size(120, 5));
        return box;
    }

    // ==================== 抽奖按钮 ====================

    /**
     * 抽 1 次 / 抽 10 次按钮。
     * <p>
     * 点击通过 {@link LotteryNetworkManager#sendLotteryRequest} 向服务端发起请求
     * （携带机器坐标定位出货槽）；余额不足时文字变红、点击仅提示不发包
     * （服务端仍兜底二次校验，双击/竞态安全）；动画旋转期间点击无效防连发。
     * <p>
     * <b>编辑模式</b>（v1.7.0 目标 4）：点击被拦截（禁止常规抽奖交互），
     * tooltip 提示处于编辑模式。
     *
     * @param machine      触发 GUI 的机器
     * @param editCallback 编辑模式回调；null 表示不支持编辑模式
     */
    private static IWidget createDrawButtons(IGregTechTileEntity machine, LotteryEditCallback editCallback) {
        ParentWidget<?> row = new ParentWidget<>().horizontalCenter()
            .top(21)
            .size(2 * DRAW_BTN_W + DRAW_BTN_GAP, DRAW_BTN_H);
        int startX = 0;

        row.child(createDrawButton(machine, startX, 1, "draw_one", editCallback));
        row.child(createDrawButton(machine, startX + DRAW_BTN_W + DRAW_BTN_GAP, 10, "draw_ten", editCallback));
        return row;
    }

    /** 单个抽奖按钮（count=1 或 10；编辑模式拦截点击） */
    private static IWidget createDrawButton(IGregTechTileEntity machine, int x, int count, String label,
        LotteryEditCallback editCallback) {
        return new ButtonWidget<>().pos(x, 0)
            .size(DRAW_BTN_W, DRAW_BTN_H)
            .background(NekoVendingTheme.face(() -> false, () -> drawEnabled(count, editCallback), false))
            .hoverBackground(NekoVendingTheme.face(() -> false, () -> drawEnabled(count, editCallback), true))
            .overlay(
                IKey.dynamic(() -> drawButtonText(label, count))
                    .color(NekoVendingTheme.INK)
                    .shadow(false))
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                // 编辑模式：仅提示，不展示价格/余额
                if (editCallback != null && editCallback.isEditMode()) {
                    t.addLine(IKey.str(EnumChatFormatting.RED + tr("edit_blocks_draw")));
                    t.addLine(IKey.str(EnumChatFormatting.GRAY + tr("edit_slot_hint")));
                    return;
                }
                LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
                if (pool == null) {
                    t.addLine(IKey.str(EnumChatFormatting.RED + tr("pool_missing")));
                    return;
                }
                if (!hasDrawablePrize(pool)) {
                    t.addLine(IKey.str(EnumChatFormatting.RED + tr("configure_pool")));
                    return;
                }
                // v1.7.6 costItems 口径：逐条列出消耗（货币条目带团队余额）
                t.addLine(IKey.str(EnumChatFormatting.GOLD + tr("draw_cost", tr(label))));
                boolean anyCost = false;
                for (com.miaokatze.gtit.trade.v2.NekoBigItemStack cost : pool.costItems) {
                    if (cost == null || cost.getBaseStack() == null || cost.getStackSize() <= 0) continue;
                    anyCost = true;
                    int total = cost.getStackSize() * count;
                    String cid = NekoCurrencyRegistrar.getNekoCurrencyId(cost.getBaseStack());
                    if (cid != null) {
                        int balance = NekoClientBalances.getBalance(cid);
                        EnumChatFormatting color = balance < total ? EnumChatFormatting.RED : EnumChatFormatting.GRAY;
                        t.addLine(IKey.str(color + tr("wallet_cost", total, currencyName(cid), balance)));
                    } else {
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.GRAY + tr(
                                    "input_cost",
                                    total,
                                    cost.getBaseStack()
                                        .getDisplayName())));
                    }
                }
                if (!anyCost) {
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + tr("free")));
                }
                if (!currencyAffordable(pool, count)) {
                    t.addLine(IKey.str(EnumChatFormatting.RED + tr("insufficient_wallet")));
                } else {
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + tr("draw_hint")));
                }
                if (pool.pityEnabled && pool.hardPityThreshold > 0) {
                    int pity = LotteryClientData.getPityCounter(pool.id);
                    t.addLine(
                        IKey.str(EnumChatFormatting.LIGHT_PURPLE + tr("pity_progress", pity, pool.hardPityThreshold)));
                }
            })
            .tooltipAutoUpdate(true)
            .onMouseTapped(mouse -> {
                if (mouse != 0) return false;
                // 编辑模式：拦截抽奖交互（禁止常规操作）
                if (editCallback != null && editCallback.isEditMode()) {
                    return true;
                }
                LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
                if (pool == null) return false;
                if (!hasDrawablePrize(pool)) return true;
                // 动画旋转期间禁止连发（服务端也有幂等兜底）
                if (LotteryAnimationController.getInstance()
                    .isSpinning()) {
                    return true;
                }
                if (!currencyAffordable(pool, count)) {
                    // 货币不足：本地拦截（物品消耗由服务端 canAfford 二次校验兜底）
                    return true;
                }
                if (machine != null) {
                    int dim = requestMachineDimension(machine);
                    LotteryNetworkManager.sendLotteryRequest(
                        pool.id,
                        count,
                        machine.getXCoord(),
                        machine.getYCoord(),
                        machine.getZCoord(),
                        dim);
                }
                return true;
            });
    }

    private static boolean drawEnabled(int count, LotteryEditCallback callback) {
        LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
        return (callback == null || !callback.isEditMode()) && pool != null
            && hasDrawablePrize(pool)
            && currencyAffordable(pool, count)
            && !LotteryAnimationController.getInstance()
                .isSpinning();
    }

    private static int requestMachineDimension(IGregTechTileEntity machine) {
        return com.miaokatze.gtit.common.items.terminal.RemoteVendingDisplayTile.dimensionOf(machine);
    }

    /**
     * 抽奖按钮文本（选中池无数据时置灰；货币不足时红色警示）
     * <p>
     * v1.7.6 G4：按钮加宽至 72 且文案缩写（label 去空格、货币名单字缩写）后，
     * 仍按 {@link #DRAW_BTN_TEXT_BUDGET} 显示列预算截断兜底（超长加「…」），
     * 根除价格文本溢出与相邻按钮重叠的问题。
     */
    private static boolean hasDrawablePrize(LotteryClientData.PoolSummary pool) {
        for (LotteryEntry entry : pool.entries) {
            if (entry != null && entry.isDrawable()) return true;
        }
        return false;
    }

    private static String drawButtonText(String label, int count) {
        LotteryClientData.PoolSummary pool = LotteryClientData.getSelectedPool();
        if (pool == null) return EnumChatFormatting.DARK_GRAY + tr(label);
        if (!hasDrawablePrize(pool)) return EnumChatFormatting.DARK_GRAY + tr("no_prizes");
        String color = currencyAffordable(pool, count) ? "" : EnumChatFormatting.RED.toString();
        return color + truncateToWidth(tr("draw_price", tr(label), costSummary(pool, count)), DRAW_BTN_TEXT_BUDGET);
    }

    /**
     * 按显示列截断文本（全角字符计 2 列，半角计 1 列；超预算时截断并补「…」）
     * <p>
     * MC Unicode 字体全角字约 9px、半角约 4~5px，列是估算单位（约 4.5px/列）。
     * 输入文本不应含 § 格式码（调用方在截断后再拼接颜色码）。
     *
     * @param text      纯文本
     * @param maxColumn 最大显示列数（含省略号预算）
     * @return 截断后的文本
     */
    private static String truncateToWidth(String text, int maxColumn) {
        // 第一遍：总列数未超预算则不截断（避免临界长度被过度截断）
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            total += text.charAt(i) > 0xFF ? 2 : 1; // 全角（CJK 等）计 2 列，半角计 1 列
        }
        if (total <= maxColumn) return text;
        // 第二遍：截到 maxColumn-2 列（为「…」预留 2 列预算）
        int columns = 0;
        for (int i = 0; i < text.length(); i++) {
            int w = text.charAt(i) > 0xFF ? 2 : 1;
            if (columns + w > maxColumn - 2) {
                return text.substring(0, i) + "…";
            }
            columns += w;
        }
        return text; // 理论不可达（total > maxColumn 时必在循环内截断）
    }
}

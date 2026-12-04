// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.WalletReadout;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.miaoui.core.Motion;

/** Native wallet balance and coin transfer controls. */
public class NekoCoinDisplayV2 extends Flow {

    /** 余额变化动画时长（毫秒），复刻 VM CoinDisplay.COIN_ANIM_TIME */
    private static final int COIN_ANIM_TIME = 200;
    /** 余额同步值，通过 syncHandler {@code "nekoCoinAmount_" + currencyId} 同步 */
    private final IntSyncValue coinSyncValue;
    private final WalletReadout coinAmount;
    /** 弹出硬币按钮（需 Shift 才能点击，使用普通 ButtonWidget 替代 ToggleButton） */
    private final ButtonWidget<?> ejectButton;

    /** 上一次的余额值（用于检测变化），-1 表示未初始化 */
    private int oldCoinValue = -1;
    /** 上次余额变化的时间戳（毫秒），-1 表示尚未发生余额变化 */
    private long lastCoinChange = -1;
    /** 上次余额变化方向：true=增加，false=减少（决定动画缩放方向） */
    private boolean coinIncreased;

    /**
     * ME 网络货币余额查询器（阶段 6）
     * <p>
     * 由 GUI 层通过 {@link #setMeAmountSupplier} 注入，用于在 tooltip 中显示
     * ME 网络中的猫猫币数量。为 null 时不显示 ME 余额行。
     */
    private IntSupplier meAmountSupplier;

    /** ME 导入按钮（与弹出按钮同行，v1.6.22） */
    private final ButtonWidget<?> importButton;
    /** ME 余额数量查询器（用于导入按钮 tooltip 显示，v1.6.22） */
    private IntSupplier meImportAmountSupplier;
    /** hasUplink 查询器（控制导入按钮启用/禁用，v1.6.22） */
    private BooleanSupplier hasUplinkSupplier;
    /** ME 导入回调（点击导入按钮时触发，v1.6.22） */
    private Runnable importCallback;

    /**
     * 构造 V2 猫猫币显示组件
     *
     * @param syncManager 同步管理器（用于查找 IntSyncValue 和注册弹出按钮 syncHandler）
     * @param currencyId  猫猫币 ID（如 "neko" 或 "shimmeringNeko"）
     * @param displayName 显示名称（如"猫猫币"，用于 tooltip 展示）
     */
    public NekoCoinDisplayV2(PanelSyncManager syncManager, String currencyId, String displayName) {
        super(GuiAxis.X);
        Supplier<String> coinName = () -> NekoVendingTheme.coinName(currencyId, displayName);

        // 查找余额同步值（服务端通过 "nekoCoinAmount_" + currencyId 注册 IntSyncValue）
        this.coinSyncValue = (IntSyncValue) syncManager
            .findSyncHandler("nekoCoinAmount_" + currencyId, 0, IntSyncValue.class);

        // ==================== 硬币图标 ====================
        // 使用 NekoCurrencyRegistrar 获取硬币 ItemStack（V1 方式，替代 VM 的多面额纹理图标）
        ItemStack coinStack = NekoCurrencyRegistrar.getItemStack(currencyId, 1);
        ItemDisplayWidget iconWidget = new ItemDisplayWidget().item(coinStack)
            .size(22)
            .left(2)
            .top(2)
            .tooltipBuilder(
                t -> NekoVendingTheme.tooltip(t)
                    .addLine(coinName.get() + " · " + coinSyncValue.getValue()))
            .tooltipAutoUpdate(true)
            .background(new IDrawable[0]); // 无背景（隐藏物品槽默认背景）

        if (coinStack == null) {
            iconWidget.overlay(
                (NekoCurrencyRegistrar.NEKO_ID.equals(currencyId) ? NekoGuiTextures.LOTTERY_COIN_NEKO
                    : NekoGuiTextures.LOTTERY_COIN_SHIMMER).asIcon()
                        .size(18));
        }

        this.coinAmount = new WalletReadout(this.coinSyncValue::getIntValue).pos(26, 12)
            .size(45, 12)
            .name("vending_wallet_" + currencyId);

        // ==================== 弹出按钮 ====================
        // 使用 NekoGuiTextures.EJECT_COINS 作为图标，需 Shift 才能点击（参考 VM CoinButton）
        // 使用普通 ButtonWidget 替代 ToggleButton：仅在按住 Shift 时手动触发 BooleanSyncValue，
        // 未按 Shift 时返回 false（IGNORE），保持防误触行为。
        this.ejectButton = new ButtonWidget<>().size(14)
            .background(NekoVendingTheme.BUTTON)
            .hoverBackground(NekoVendingTheme.HOVER)
            .overlay(
                new IDrawable[] { NekoGuiTextures.EJECT_COINS.asIcon()
                    .size(12) })
            .onMousePressed(btn -> {
                // Ctrl+点击：弹出一组（64个，不足则全部）
                if (isCtrlDown()) {
                    BooleanSyncValue ejectCoinStackSync = syncManager
                        .findSyncHandler("nekoEjectCoinStack_" + currencyId, 0, BooleanSyncValue.class);
                    if (ejectCoinStackSync != null) {
                        ejectCoinStackSync.setValue(true);
                    }
                    return true;
                }
                // 未按住 Shift 时忽略点击（防止误触弹出硬币）
                if (!isShiftDown()) {
                    return false;
                }
                // Shift+点击：弹出全部余额
                BooleanSyncValue ejectCoinSync = syncManager
                    .findSyncHandler("nekoEjectCoin_" + currencyId, 0, BooleanSyncValue.class);
                if (ejectCoinSync != null) {
                    ejectCoinSync.setValue(true);
                }
                return true;
            });
        // tooltip 动态显示实时余额和货币名称（autoUpdate 保证每帧刷新）
        this.ejectButton.tooltipDynamic(builder -> {
            builder.clearText();
            NekoVendingTheme.tooltip((com.cleanroommc.modularui.screen.RichTooltip) builder);
            // 第一行：余额 + 货币名称
            builder.addLine(this.coinSyncValue.getValue() + " " + coinName.get());
            // ME 网络余额行（阶段 6）：仅当 meAmountSupplier 已注入且余额 > 0 时显示
            if (meAmountSupplier != null) {
                int meAmt = meAmountSupplier.getAsInt();
                if (meAmt > 0) {
                    builder.addLine(
                        IKey.lang("gtit.vending.ui.wallet_me_balance", meAmt)
                            .style(IKey.LIGHT_PURPLE));
                }
            }
            builder.emptyLine();
            // 提示行：灰色斜体（复刻 VM 的 eject_hint 样式）
            builder.addLine(
                IKey.lang("gtit.vending.ui.wallet_withdraw_hint")
                    .style(IKey.GRAY, IKey.ITALIC));
            builder.setAutoUpdate(true);
        });

        // ==================== ME 导入按钮（v1.6.22，与弹出按钮同行）====================
        // 使用 WALLET_PERSONAL 图标（与 EJECT_COINS 风格类似），点击触发 ME 货币导入
        this.importButton = new ButtonWidget<>().size(14)
            .background(NekoVendingTheme.BUTTON)
            .hoverBackground(NekoVendingTheme.HOVER)
            .overlay(
                new IDrawable[] { NekoGuiTextures.WALLET_PERSONAL.asIcon()
                    .size(12) })
            .onMouseTapped(mouse -> {
                if (importCallback != null) {
                    importCallback.run();
                }
                return true;
            })
            .tooltipDynamic(builder -> {
                builder.clearText();
                NekoVendingTheme.tooltip((com.cleanroommc.modularui.screen.RichTooltip) builder);
                builder.addLine(
                    IKey.lang("gtit.vending.ui.wallet_import", coinName.get())
                        .style(IKey.LIGHT_PURPLE));
                if (meImportAmountSupplier != null) {
                    int meAmt = meImportAmountSupplier.getAsInt();
                    builder.addLine(
                        IKey.lang("gtit.vending.ui.wallet_me_balance", meAmt)
                            .style(IKey.GRAY));
                }
                builder.setAutoUpdate(true);
            });
        // 无 uplink 时按钮禁用（灰色不可点击），有 uplink 时启用
        this.importButton.setEnabledIf(w -> hasUplinkSupplier != null && hasUplinkSupplier.getAsBoolean());

        // ==================== 组装 ====================
        // 布局：图标(22px) + 余额数字 + 弹出按钮(12px) + ME导入按钮(12px)
        this.child(new IDrawable.DrawableWidget((context, x, y, width, height, theme) -> {
            String label = coinName.get();
            var font = Minecraft.getMinecraft().fontRenderer;
            float scale = Math.min(1, width / (float) Math.max(1, font.getStringWidth(label)));
            int top = y + (height - Math.round(font.FONT_HEIGHT * scale)) / 2;
            GuiDraw.drawText(label, x, top, scale, NekoVendingTheme.INK, false);
        }).left(26)
            .top(1)
            .size(79, 10))
            .child(iconWidget)
            .child(this.coinAmount)
            .child(
                this.ejectButton.left(91)
                    .top(8))
            .child(
                this.importButton.left(76)
                    .top(8))
            .height(26)
            .width(108);
    }

    /**
     * 设置 ME 网络货币余额查询器（阶段 6）
     * <p>
     * 由 GUI 层在创建组件后调用，注入 ME 余额查询逻辑。
     * 注入后，弹出按钮的 tooltip 会额外显示 ME 网络中的该货币数量。
     *
     * @param supplier ME 余额查询器，返回 ME 网络中该货币的数量
     */
    public void setMeAmountSupplier(IntSupplier supplier) {
        this.meAmountSupplier = supplier;
    }

    /**
     * 设置 ME 导入相关配置（v1.6.22）
     * <p>
     * 由 GUI 层注入 ME 余额查询器、hasUplink 查询器和导入回调，
     * 配置后导入按钮会显示 ME 余额并在点击时触发导入。
     *
     * @param meImportAmountSupplier ME 余额查询器（显示在 tooltip）
     * @param hasUplinkSupplier      hasUplink 查询器（控制按钮启用/禁用）
     * @param importCallback         导入回调（点击时触发）
     */
    public void setMeImportConfig(IntSupplier meImportAmountSupplier, BooleanSupplier hasUplinkSupplier,
        Runnable importCallback) {
        this.meImportAmountSupplier = meImportAmountSupplier;
        this.hasUplinkSupplier = hasUplinkSupplier;
        this.importCallback = importCallback;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        int balance = coinSyncValue.getIntValue();
        if (balance != oldCoinValue) {
            if (oldCoinValue != -1) {
                lastCoinChange = System.currentTimeMillis();
                coinIncreased = balance > oldCoinValue;
            }
            oldCoinValue = balance;
        }
        float elapsed = Math.min(1f, (System.currentTimeMillis() - lastCoinChange) / (float) COIN_ANIM_TIME);
        int accent = coinIncreased ? GtitUiSkin.INK.statusOnline : GtitUiSkin.INK.statusError;
        coinAmount.tint(Motion.lerpColor(accent, GtitUiSkin.INK.textPrimary, elapsed));
        super.draw(context, widgetTheme);
    }

    // ==================== 辅助方法 ====================

    /**
     * 检测 Shift 键是否按下
     * <p>
     * 通过 {@link Keyboard#isKeyDown(int)} 实时检测左 Shift 或右 Shift，
     * 用于弹出按钮的防误触判断。
     *
     * @return 左 Shift 或右 Shift 任一按下返回 true
     */
    private static boolean isShiftDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    }

    /**
     * 检测 Ctrl 键是否按下
     * <p>
     * 通过 {@link Keyboard#isKeyDown(int)} 实时检测左 Ctrl 或右 Ctrl，
     * 用于 Ctrl+点击弹出一组猫猫币。
     *
     * @return 左 Ctrl 或右 Ctrl 任一按下返回 true
     */
    private static boolean isCtrlDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
    }
}

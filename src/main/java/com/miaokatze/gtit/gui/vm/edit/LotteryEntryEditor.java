// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.client.gui.NekoDraggableEditPanel;
import com.miaokatze.gtit.client.gui.NekoSingleLineTextWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;
import com.miaokatze.gtit.gui.vm.edit.EditOverlayController.EditOverlayType;
import com.miaokatze.gtit.lottery.LotteryClientData;
import com.miaokatze.gtit.lottery.LotteryEntry;
import com.miaokatze.gtit.lottery.LotteryRarity;

/**
 * 轮盘条目编辑器（v1.7.0 目标 4；A01 蓝图 G4 抽取自 NekoVMGuiV2，方法体逐字搬移）
 * <p>
 * 单槽物品奖品缓冲区 + 货币/数量区间/权重/稀有度字段，稀有度循环切换。
 * 面板经 {@link #buildEditPanel} 注册到 {@link EditOverlayController}（LOTTERY 位，顺序冻结）。
 * <p>
 * <b>双端镜像构建</b>：面板在服务端同样构建（v1.7.17），类内不得有客户端专属 API 的静态引用。
 */
public final class LotteryEntryEditor {

    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 覆盖层控制器（LOTTERY 位注册与显隐状态） */
    private final EditOverlayController overlay;
    /** 请求宿主执行完整关闭流程（closeEditOverlay） */
    private final Runnable requestClose;

    public LotteryEntryEditor(EditOverlayController overlay, Runnable requestClose) {
        this.overlay = overlay;
        this.requestClose = requestClose;
    }

    /**
     * 注册抽奖条目编辑目标同步值（由宿主 registerSyncValues 在原位调用，命名通道不受树序影响）
     *
     * @param syncManager 面板同步管理器
     */
    public void registerSyncValues(PanelSyncManager syncManager) {
        overlay.registerSlots(syncManager, EditOverlayType.LOTTERY, editLotteryItemHandler);
        // --- 抽奖编辑目标（C2S：客户端设置 "<poolId>:<entryId>"，服务端加载条目物品到编辑缓冲区）---
        editLotteryTargetSync = new StringSyncValue(() -> "", val -> {
            if (syncManager != null && !syncManager.isClient() && val != null && !val.isEmpty()) {
                loadLotteryEntryIntoEditBuffer(val);
            }
        });
        editLotteryTargetSync.allowC2S();
        syncManager.syncValue("nekoV2EditLotteryTarget", editLotteryTargetSync);
    }

    // --- 抽奖编辑（v1.7.0 目标 4：轮盘条目编辑） ---
    /** 抽奖编辑目标同步值（C2S："<poolId>:<entryId>"，服务端据此加载条目物品到编辑缓冲区） */
    private StringSyncValue editLotteryTargetSync;
    /** 抽奖编辑物品缓冲区（双端共享：slot 0=物品奖品） */
    private final ItemStackHandler editLotteryItemHandler = new ItemStackHandler(LotteryEntry.MAX_OPTIONS);
    /** 抽奖编辑：条目标识（"<poolId>:<entryId>"，保存时原样发回服务端定位） */
    private String editLotteryEntryKey = "";
    /** 抽奖编辑：货币 ID（非空 = 货币奖品，保存时忽略物品槽） */
    private String editLotteryCurrency = "";
    /** 抽奖编辑：最小数量 */
    private final int[] minimum = new int[LotteryEntry.MAX_OPTIONS];
    /** 抽奖编辑：最大数量 */
    private final int[] maximum = new int[LotteryEntry.MAX_OPTIONS];
    private int editing;
    private String editStage = "";
    /** 抽奖编辑：权重（0 = 永不中出） */
    private int editLotteryWeight = 1;
    /** 抽奖编辑：稀有度名（COMMON/RARE/EPIC/LEGENDARY） */
    private String editLotteryRarity = "COMMON";

    public void beginEntry(LotteryClientData.PoolSummary pool, LotteryEntry entry, int slotIndex) {
        if (pool == null || entry == null || entry.getId() == null) return;
        // 记录条目标识（保存时原样发回服务端定位）
        editLotteryEntryKey = pool.id + ":" + entry.getId();
        // 数值字段从客户端缓存条目填充
        // A newly dropped item must take precedence over a cleared slot's one-coin placeholder.
        editLotteryCurrency = entry.isNekoPrize() && !entry.isEmptyPlaceholder() ? entry.getNekoCurrencyId() : "";
        editStage = pool.stage;
        editing = 0;
        Arrays.fill(minimum, 1);
        Arrays.fill(maximum, 1);
        List<LotteryEntry> choices = slotIndex < pool.options.size() ? pool.options.get(slotIndex)
            : Collections.singletonList(entry);
        prefill(choices);
        for (int i = 0; i < choices.size(); i++) {
            minimum[i] = choices.get(i)
                .getMinAmount();
            maximum[i] = choices.get(i)
                .getMaxAmount();
        }
        editLotteryWeight = entry.getWeight();
        editLotteryRarity = entry.getRarity() != null ? entry.getRarity()
            .name() : "COMMON";
        // 通知服务端加载该条目的物品奖品到编辑缓冲区
        if (editLotteryTargetSync != null) {
            editLotteryTargetSync.setValue(editLotteryEntryKey + ":" + editStage);
        }
        overlay.open(EditOverlayType.LOTTERY);
    }

    private void loadLotteryEntryIntoEditBuffer(String target) {
        try {
            int sep = target.indexOf(':');
            if (sep <= 0 || sep >= target.length() - 1) return;
            String poolId = target.substring(0, sep);
            int end = target.lastIndexOf(':');
            if (end <= sep) return;
            String entryId = target.substring(sep + 1, end);
            String stage = target.substring(end + 1);
            com.miaokatze.gtit.lottery.LotteryPool pool = com.miaokatze.gtit.lottery.LotteryManager.INSTANCE
                .getPool(poolId);
            if (pool == null) return;
            if (!stage.isEmpty()) pool = pool.forStage(com.miaokatze.gtit.reward.StageRewards.byId(stage));
            LotteryEntry entry = pool.getEntryById(entryId);
            if (entry == null) return;
            prefill(
                pool.options(
                    pool.getEntries()
                        .indexOf(entry)));
            LOG.debug("[NekoEdit] 已加载抽奖条目到编辑缓冲区: {}", target);
        } catch (Exception e) {
            LOG.error("[NekoEdit] 加载抽奖条目到编辑缓冲区失败: {}", target, e);
        }
    }

    private void prefill(List<LotteryEntry> choices) {
        for (int i = 0; i < LotteryEntry.MAX_OPTIONS; i++) {
            LotteryEntry choice = i < choices.size() ? choices.get(i) : null;
            editLotteryItemHandler
                .setStackInSlot(i, choice == null || choice.isNekoPrize() ? null : choice.toItemStack(1));
        }
    }

    private NekoDraggableEditPanel editPanelWidget;
    private int dockX, dockY, dockWidth = 280, dockHeight = 220;

    /** Canvas-local dock coordinates. The slot tree stays unchanged on both logical sides. */
    public void setDockBounds(int x, int y, int width, int height) {
        if (width < 280 || height < 220) throw new IllegalArgumentException("Lottery editor dock is too small");
        dockX = x;
        dockY = y;
        dockWidth = width;
        dockHeight = height;
        if (editPanelWidget != null) {
            editPanelWidget.resizer()
                .resetPosition();
            editPanelWidget.pos(x, y)
                .size(width, height);
            if (editPanelWidget.isValid()) editPanelWidget.scheduleResize();
        }
    }

    public NekoDraggableEditPanel buildEditPanel() {
        NekoDraggableEditPanel editPanel = new NekoDraggableEditPanel(false);
        editPanelWidget = editPanel;
        editPanel.pos(dockX, dockY)
            .size(dockWidth, dockHeight);
        editPanel.background(NekoVendingTheme.PANEL);
        editPanel.setEnabledIf(w -> overlay.isCurrent(EditOverlayType.LOTTERY));

        // 标题（显示条目标识 "<poolId>:<entryId>"）
        editPanel.child(
            new NekoSingleLineTextWidget(IKey.dynamic(() -> "编辑奖格 · " + editLotteryEntryKey + " " + editStage))
                .color(NekoVendingTheme.INK)
                .shadow(false)
                .left(8)
                .right(8)
                .top(7)
                .height(12)
                .textAlign(com.cleanroommc.modularui.utils.Alignment.Center));

        int fieldY = 24;
        int fieldHeight = 14;
        int labelWidth = 65;
        int fieldWidth = 200;

        // ---- 货币 ID（非空 = 货币奖品，保存时忽略物品槽）----
        editPanel.child(
            new TextWidget<>(IKey.str("货币ID:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        TextFieldWidget currencyField = new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
            .background(NekoVendingTheme.INPUT)
            .value(new StringValue.Dynamic(() -> editLotteryCurrency, val -> editLotteryCurrency = val.trim()))
            .setMaxLength(30);
        currencyField.left(labelWidth)
            .top(fieldY)
            .size(fieldWidth, fieldHeight);
        currencyField.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.str("货币 ID（如 neko / shimmeringNeko）"));
            t.addLine(IKey.str(EnumChatFormatting.GOLD + "非空 = 货币奖品，保存时忽略下方物品"));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + "留空 = 物品奖品（需放入物品）"));
        });
        currencyField.tooltipAutoUpdate(true);
        // v1.7.19：TextFieldWidget 延迟到 PhantomItemSlot 之后添加（z-index 置顶）

        // ---- 物品奖品（PhantomItemSlot 拖入配置，支持 NBT）----
        fieldY += 17;
        editPanel.child(
            new TextWidget<>(IKey.str("物品:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        PhantomItemSlot itemSlot = new NekoGhostSlot().syncHandler(overlay.slot(EditOverlayType.LOTTERY, 0));
        itemSlot.left(labelWidth)
            .top(fieldY - 2)
            .background(NekoVendingTheme.SLOT);
        itemSlot.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.str("拖入物品作为奖品（支持 NBT）"));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + "货币 ID 非空时本项被忽略"));
        });
        itemSlot.tooltipAutoUpdate(true);
        editPanel.child(itemSlot);

        editPanel.child(
            new TextWidget<>(IKey.str("备选")).color(NekoVendingTheme.INK)
                .left(8)
                .top(147));
        for (int i = 1; i < LotteryEntry.MAX_OPTIONS; i++) {
            final int pos = i;
            int x = 48 + (pos - 1) * 18;
            PhantomItemSlot option = new NekoGhostSlot().syncHandler(overlay.slot(EditOverlayType.LOTTERY, pos));
            option.left(x)
                .top(143)
                .background(NekoVendingTheme.SLOT);
            option.tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(IKey.str("备选 " + pos + " · 拖入物品，点击下方编号修改数量"));
                t.addLine(IKey.str("数量 " + minimum[pos] + "–" + maximum[pos] + "，与初始物品共用权重和稀有度"));
            });
            option.tooltipAutoUpdate(true);
            editPanel.child(option);
            editPanel.child(amountTarget(pos, x, 18));
        }
        editPanel.child(amountTarget(0, 8, 39));
        editPanel.child(currencyField);

        // 物品槽旁状态提示（随货币 ID 是否填写动态切换）
        editPanel.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> editLotteryCurrency.isEmpty() ? "调整数量 · " + (editing == 0 ? "初始物品" : "备选 " + editing)
                        : "返币格不换盘")).left(labelWidth + 22)
                            .top(fieldY + 2)
                            .color(NekoVendingTheme.INK));

        // ---- 最小数量 ----
        fieldY += 21; // 物品槽高 18，多留间距
        editPanel.child(
            new TextWidget<>(IKey.str("最小数量:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        TextFieldWidget minField = new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
            .background(NekoVendingTheme.INPUT)
            .value(new StringValue.Dynamic(() -> String.valueOf(minimum[editing]), val -> {
                try {
                    minimum[editing] = Integer.parseInt(val);
                } catch (NumberFormatException ignored) {}
            }))
            .setNumbers(1, Integer.MAX_VALUE);
        minField.left(labelWidth)
            .top(fieldY)
            .size(fieldWidth, fieldHeight);
        editPanel.child(minField);

        // ---- 最大数量 ----
        fieldY += 17;
        editPanel.child(
            new TextWidget<>(IKey.str("最大数量:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        TextFieldWidget maxField = new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
            .background(NekoVendingTheme.INPUT)
            .value(new StringValue.Dynamic(() -> String.valueOf(maximum[editing]), val -> {
                try {
                    maximum[editing] = Integer.parseInt(val);
                } catch (NumberFormatException ignored) {}
            }))
            .setNumbers(1, Integer.MAX_VALUE);
        maxField.left(labelWidth)
            .top(fieldY)
            .size(fieldWidth, fieldHeight);
        editPanel.child(maxField);

        // ---- 权重 ----
        fieldY += 17;
        editPanel.child(
            new TextWidget<>(IKey.str("权重:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        TextFieldWidget weightField = new TextFieldWidget().setTextColor(NekoVendingTheme.INK)
            .background(NekoVendingTheme.INPUT)
            .value(new StringValue.Dynamic(() -> String.valueOf(editLotteryWeight), val -> {
                try {
                    editLotteryWeight = Integer.parseInt(val);
                } catch (NumberFormatException ignored) {}
            }))
            .setNumbers(0, Integer.MAX_VALUE);
        weightField.left(labelWidth)
            .top(fieldY)
            .size(fieldWidth, fieldHeight);
        weightField.tooltipBuilder(t -> {
            NekoVendingTheme.tooltip(t);
            t.addLine(IKey.str("抽取权重（相对值）"));
            t.addLine(IKey.str(EnumChatFormatting.GRAY + "0 = 永不中出"));
        });
        weightField.tooltipAutoUpdate(true);
        editPanel.child(weightField);

        // ---- 稀有度（点击循环切换：普通→稀有→史诗→传说）----
        fieldY += 17;
        editPanel.child(
            new TextWidget<>(IKey.str("稀有度:")).color(NekoVendingTheme.INK)
                .left(8)
                .top(fieldY + 2));

        ButtonWidget<?> rarityButton = new ButtonWidget<>().left(labelWidth)
            .top(fieldY)
            .size(fieldWidth, fieldHeight)
            .background(NekoVendingTheme.BUTTON)
            .hoverBackground(NekoVendingTheme.HOVER)
            .overlay(IKey.dynamic(this::lotteryRarityDisplay))
            .tooltipBuilder(t -> {
                NekoVendingTheme.tooltip(t);
                t.addLine(IKey.str("点击循环切换稀有度（普通→稀有→史诗→传说）"));
            })
            .onMouseTapped(mouse -> {
                if (mouse != 0) return false;
                cycleLotteryRarity();
                return true;
            });
        rarityButton.tooltipAutoUpdate(true);
        editPanel.child(rarityButton);

        // ---- 保存 / 取消按钮 ----
        editPanel.child(
            new ButtonWidget<>().background(NekoVendingTheme.BUTTON)
                .hoverBackground(NekoVendingTheme.HOVER)
                .size(64, 20)
                .left(30)
                .bottom(8)
                .overlay(
                    IKey.str("保存")
                        .color(NekoVendingTheme.INK)
                        .shadow(false))
                .onMouseTapped(mouse -> {
                    if (mouse != 0) return false;
                    saveLotteryEdit();
                    requestClose.run();
                    return true;
                }));
        editPanel.child(
            new ButtonWidget<>().background(NekoVendingTheme.BUTTON)
                .hoverBackground(NekoVendingTheme.HOVER)
                .size(64, 20)
                .right(30)
                .bottom(8)
                .overlay(
                    IKey.str("取消")
                        .color(NekoVendingTheme.INK)
                        .shadow(false))
                .onMouseTapped(mouse -> {
                    if (mouse != 0) return false;
                    requestClose.run();
                    return true;
                }));

        return editPanel;
    }

    private ButtonWidget<?> amountTarget(int pos, int x, int width) {
        return new ButtonWidget<>().left(x)
            .top(162)
            .size(width, 15)
            .background(NekoVendingTheme.face(() -> editing == pos, () -> true, false))
            .hoverBackground(NekoVendingTheme.HOVER)
            .overlay(
                IKey.str(pos == 0 ? "初始" : String.valueOf(pos))
                    .color(NekoVendingTheme.INK)
                    .shadow(false))
            .onMouseTapped(mouse -> {
                if (mouse != 0) return false;
                editing = pos;
                return true;
            });
    }

    private void cycleLotteryRarity() {
        LotteryRarity[] values = LotteryRarity.values();
        LotteryRarity current = LotteryRarity.fromString(editLotteryRarity);
        editLotteryRarity = values[(current.ordinal() + 1) % values.length].name();
    }

    private String lotteryRarityDisplay() {
        LotteryRarity rarity = LotteryRarity.fromString(editLotteryRarity);
        return rarity.getColor() + rarity.getDisplayName() + EnumChatFormatting.DARK_GRAY + "（" + rarity.name() + "）";
    }

    private void saveLotteryEdit() {
        try {
            if (editLotteryEntryKey.isEmpty()) return;
            com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            json.addProperty("nekoCurrencyId", editLotteryCurrency);
            // 物品奖品字段：取自 PhantomItemSlot（货币 ID 非空时服务端忽略并清空）
            ItemStack stack = editLotteryItemHandler.getStackInSlot(0);
            if (stack != null && stack.getItem() != null) {
                com.google.gson.JsonObject itemJson = EditJsonCodec.itemStackToEditJson(stack);
                json.addProperty(
                    "item",
                    itemJson.get("item")
                        .getAsString());
                json.addProperty(
                    "meta",
                    itemJson.get("meta")
                        .getAsInt());
                if (itemJson.has("nbtBase64")) {
                    json.addProperty(
                        "nbtBase64",
                        itemJson.get("nbtBase64")
                            .getAsString());
                }
            } else {
                json.addProperty("item", "");
                json.addProperty("meta", 0);
            }
            // 数量区间（出货数量在 [min, max] 均匀随机；服务端会再做下限钳制）
            json.addProperty("stage", editStage);
            json.addProperty("minAmount", minimum[0]);
            json.addProperty("maxAmount", maximum[0]);
            com.google.gson.JsonArray options = new com.google.gson.JsonArray();
            if (editLotteryCurrency.isEmpty()) {
                for (int i = 1; i < LotteryEntry.MAX_OPTIONS; i++) {
                    ItemStack alt = editLotteryItemHandler.getStackInSlot(i);
                    if (alt == null || alt.getItem() == null) continue;
                    com.google.gson.JsonObject prize = EditJsonCodec.itemStackToEditJson(alt);
                    prize.addProperty("minAmount", minimum[i]);
                    prize.addProperty("maxAmount", maximum[i]);
                    options.add(prize);
                }
            }
            json.add("wheel", options);
            json.addProperty("weight", editLotteryWeight);
            json.addProperty("rarity", editLotteryRarity);
            com.miaokatze.gtit.trade.v2.NekoEditNetworkManager
                .sendSaveLotteryEntry(editLotteryEntryKey, json.toString());
        } catch (Exception e) {
            LOG.error("[NekoEdit] 保存抽奖编辑失败", e);
        }
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeDefinition;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;

/**
 * 交易显示数据类
 * <p>
 * 完美复刻 VM mod 的 {@code com.cubefury.vendingmachine.blocks.gui.TradeItemDisplay}，
 * 作为 {@link NekoTradeItemDisplayWidget} 的数据源。
 * <p>
 * 与 VM 版本的关键差异：
 * <ul>
 * <li>使用 V2 的 {@link NekoBigItemStack} 替代 VM 的 {@code BigItemStack}</li>
 * <li>移除 VM 的 {@code CurrencyItem} 依赖，改用 {@code currencyId} + {@code cost} 直接表示猫猫币花费</li>
 * <li>移除 VM 的 {@code WalletMode} / {@code tradeableNowPersonal} / {@code tradeableNowTeam}，
 * 统一用单个 {@code tradeable} 字段表示可交易状态</li>
 * <li>移除 VM 的 {@code ncItems}（NEI物品）和 {@code cdTradeCount}（团队冷却计数），
 * V2 不需要这些功能</li>
 * <li>新增 {@code bqLocked} 字段表示 BQ 前置任务锁定状态</li>
 * </ul>
 * <p>
 * <b>类型说明</b>：{@code currencyId} 为 {@code String} 类型（而非 int），
 * 因为 V2 的 {@link NekoCurrencyRegistrar} 使用字符串 ID（如 "neko"、"shimmeringNeko"），
 * {@link NekoTrade#getCurrencyId()} 也返回 String，无法转为 int。
 *
 * @see NekoTradeItemDisplayWidget
 * @see NekoTrade
 * @see NekoTradeGroup
 */
public class NekoTradeItemDisplay {

    /** Describe complete choices instead of presenting the primary icon as a fixed item. */
    public static void describeChoice(com.cleanroommc.modularui.screen.RichTooltip tooltip, NekoBigItemStack entry,
        boolean output, String color) {
        if (entry == null) return;
        boolean multi = !entry.getAlternatives()
            .isEmpty();
        if (multi) tooltip.addLine(
            color + StatCollector
                .translateToLocal(output ? "gtit.trade.tooltip.choice_output" : "gtit.trade.tooltip.choice_input"));
        describeOption(tooltip, entry, output, color);
        for (NekoBigItemStack option : entry.getAlternatives()) describeOption(tooltip, option, output, color);
    }

    private static void describeOption(com.cleanroommc.modularui.screen.RichTooltip tooltip, NekoBigItemStack option,
        boolean output, String color) {
        if (option == null || option.getBaseStack() == null) return;
        String name = option.hasOreDict()
            ? StatCollector.translateToLocalFormatted(
                output ? "gtit.trade.tooltip.ore_output" : "gtit.trade.tooltip.ore_input",
                option.getOreDict())
            : option.getBaseStack()
                .getDisplayName();
        tooltip.addLine(color + "  " + option.getStackSize() + " × " + name);
    }

    // ==================== 字段 ====================

    /** 交易在交易组内的索引（0-based） */
    private final int tradeIndex;

    /** 交易组 UUID */
    private final UUID groupId;

    /** Captured with this clickable display; never recomputed when its request is sent. */
    private String definitionFingerprint = "";

    /** Snapshot of the real matching rule, used only by the receipt. */
    private boolean recordNBT;

    public boolean isRecordNBT() {
        return recordNBT;
    }

    public String getDefinitionFingerprint() {
        return definitionFingerprint;
    }

    /** 交易组 orderId（用于 SMART 排序，值越小越靠前） */
    private final int orderId;

    /** 显示物品（用于 GUI 主图标，为 null 时取 outputs 首项） */
    private NekoBigItemStack displayItem;

    /** 产物列表（玩家获得的物品） */
    private List<NekoBigItemStack> outputs;

    /** 输入物品列表（玩家需要提供的物品） */
    private List<NekoBigItemStack> inputs;

    /**
     * 猫猫币唯一标识
     * <p>
     * V2 使用 String 类型（如 "neko"、"shimmeringNeko"），
     * 非 null 且 {@code cost > 0} 时表示有猫猫币花费。
     */
    private String currencyId;

    /**
     * 猫猫币花费数量
     * <p>
     * 使用 long 类型以支持大数值，工厂方法从 {@link NekoTrade#getCurrencyCost()}（int）安全拓宽。
     */
    private long cost;

    /** Full wallet requirement snapshot; legacy single-currency accessors remain compatible. */
    private Map<String, Long> currencyCosts;

    /** BQ 前置任务是否未满足（true=锁定，不可交易） */
    private boolean bqLocked;

    /** 冷却剩余时间（秒），0 表示无冷却 */
    private long cooldownRemaining;
    private boolean oneTimeOnly;
    private boolean oneTimeRedeemed;

    /** 是否可交易（综合判断：非锁定、非冷却中） */
    private boolean tradeable;
    private String tradeFailure = "";
    private boolean offMarket;

    public boolean isOffMarket() {
        return offMarket;
    }

    void setOffMarket(boolean offMarket) {
        this.offMarket = offMarket;
    }

    public String getTradeFailure() {
        return tradeFailure;
    }

    public void setTradeFailure(String reason) {
        tradeFailure = reason == null ? "" : reason;
    }

    /** 是否已收藏 */
    private boolean favourite;

    /**
     * 冷却周期内最大交易次数（团队缩放值）
     * <p>
     * 对接 GTNHLib Teams API，团队成员数 = 冷却内最大交易次数上限。
     * 默认值 1 表示个人限制（无团队或 GTNHLib 不可用）。
     * 由 GUI 层通过同步值从服务端获取并设置，客户端不能直接调用 Teams API。
     * 用于 tooltip 显示"冷却: X/Y 次"中的 Y 值。
     * </p>
     */
    private int maxTradesInCooldown = 1;

    /**
     * 当前冷却周期内已使用的交易次数
     * <p>
     * 对应 {@link com.miaokatze.gtit.trade.v2.NekoTradeHistory#getCooldownTradeCount()}，
     * 由 GUI 层通过同步值从服务端获取并设置。
     * 用于 tooltip 显示"冷却: X/Y 次"中的 X 值（已用次数）。
     * </p>
     */
    private long usedTradesInCooldown = 0;

    // ==================== 构造器 ====================

    /**
     * 完整构造器
     *
     * @param tradeIndex        交易在交易组内的索引
     * @param groupId           交易组 UUID
     * @param orderId           交易组 orderId
     * @param displayItem       显示物品（可为 null）
     * @param outputs           产物列表
     * @param inputs            输入物品列表
     * @param currencyId        猫猫币 ID（可为 null）
     * @param cost              猫猫币花费数量
     * @param bqLocked          BQ 锁定状态
     * @param cooldownRemaining 冷却剩余秒数
     * @param tradeable         是否可交易
     * @param favourite         是否已收藏
     */
    public NekoTradeItemDisplay(int tradeIndex, UUID groupId, int orderId, NekoBigItemStack displayItem,
        List<NekoBigItemStack> outputs, List<NekoBigItemStack> inputs, String currencyId, long cost, boolean bqLocked,
        long cooldownRemaining, boolean tradeable, boolean favourite) {
        this.tradeIndex = tradeIndex;
        this.groupId = groupId;
        this.orderId = orderId;
        this.displayItem = displayItem;
        this.outputs = outputs != null ? outputs : new ArrayList<>();
        this.inputs = inputs != null ? inputs : new ArrayList<>();
        this.currencyId = currencyId;
        this.cost = cost;
        this.bqLocked = bqLocked;
        this.cooldownRemaining = Math.max(0, cooldownRemaining);
        this.tradeable = tradeable;
        this.favourite = favourite;
    }

    // ==================== 静态工厂方法 ====================

    /**
     * 从 V2 交易数据构建显示对象
     * <p>
     * 从 {@link NekoTrade} 和 {@link NekoTradeGroup} 提取所有显示所需信息：
     * <ul>
     * <li>显示物品取自 {@link NekoTrade#getDisplayItem()}</li>
     * <li>产物列表取自 {@link NekoTrade#getToItems()}</li>
     * <li>输入物品列表取自 {@link NekoTrade#getFromItems()}</li>
     * <li>猫猫币信息取自 {@link NekoTrade#getCurrencyId()} 和 {@link NekoTrade#getCurrencyCost()}</li>
     * <li>交易组 UUID 取自 {@link NekoTradeGroup#getId()}</li>
     * </ul>
     * <p>
     * 初始状态：bqLocked=false, cooldownRemaining=0, tradeable=true, favourite=false。
     * 这些状态字段应由 GUI 层在后续更新中设置。
     *
     * @param trade      V2 交易数据
     * @param group      V2 交易组
     * @param tradeIndex 交易在组内的索引
     * @return 构建好的显示对象
     */
    public static NekoTradeItemDisplay fromNekoTrade(NekoTrade trade, NekoTradeGroup group, int tradeIndex) {
        // 获取显示物品（getDisplayItem 内部已处理 null 回退到 toItems 首项的逻辑）
        NekoBigItemStack displayItem = trade.getDisplayItem();

        // 拷贝产物和输入列表，避免外部修改影响显示数据
        List<NekoBigItemStack> outputs = new ArrayList<>(trade.getToItems());
        // v1.7.6 G3② 货币解绑：inputs 仅保留普通需求条目——猫猫币条目由 currencyId/cost
        // 单独显示（下方扩展后的 getCurrencyId/getCurrencyCost 自动扫描货币条目），
        // 防止 tooltip 同一货币既显示货币行又显示物品行
        List<NekoBigItemStack> inputs = new ArrayList<>(trade.getNonCurrencyFromItems());

        // 猫猫币信息（v1.7.6 G3②：NekoTrade 已扩展为实时扫描 fromItems 货币条目）
        String currencyId = trade.getCurrencyId();
        long cost = trade.getCurrencyCost();

        // 交易组 UUID 与 orderId
        UUID groupId = group.getId();
        int orderId = group.getOrderId();

        // 初始状态：默认可交易，无锁定，无冷却，未收藏
        NekoTradeItemDisplay display = new NekoTradeItemDisplay(
            tradeIndex,
            groupId,
            orderId,
            displayItem,
            outputs,
            inputs,
            currencyId,
            cost,
            false, // bqLocked - 由 GUI 层后续更新
            0, // cooldownRemaining - 由 GUI 层后续更新
            true, // tradeable - 默认可交易
            false); // favourite - 默认未收藏
        display.currencyCosts = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> currency : trade.getCurrencyCosts()
            .entrySet())
            if (currency.getValue() > 0) display.currencyCosts.put(
                currency.getKey(),
                currency.getValue()
                    .longValue());
        display.definitionFingerprint = NekoTradeDefinition.fingerprint(group, trade);
        display.recordNBT = trade.isRecordNBT();
        display.setOneTimeOnly(group.getCooldown() == -1);
        return display;
    }

    // ==================== 搜索方法 ====================

    /**
     * 检查交易是否匹配搜索文本
     * <p>
     * 匹配范围：显示物品名、产物名、输入物品名、猫猫币名称。
     * 不区分大小写。
     *
     * @param searchText 搜索文本（已转为小写）
     * @return 匹配返回 true，否则 false
     */
    public boolean satisfiesSearch(String searchText) {
        if (searchText == null || searchText.isEmpty()) {
            return true;
        }

        for (String id : getCurrencyCosts().keySet()) {
            String original = NekoCurrencyRegistrar.getDisplayName(id);
            if (NekoVendingTheme.coinName(id, original)
                .toLowerCase(Locale.ROOT)
                .contains(searchText)
                || original.toLowerCase(Locale.ROOT)
                    .contains(searchText))
                return true;
        }
        for (NekoBigItemStack slot : outputs) if (choiceMatchesSearch(slot, searchText)) return true;
        for (NekoBigItemStack slot : inputs) if (choiceMatchesSearch(slot, searchText)) return true;

        // 检查显示物品名
        if (displayItem != null && displayItem.getBaseStack() != null) {
            String name = displayItem.getBaseStack()
                .getDisplayName();
            if (name != null && name.toLowerCase()
                .contains(searchText)) {
                return true;
            }
        }

        // 检查产物名
        for (NekoBigItemStack output : outputs) {
            if (output.getBaseStack() != null) {
                String name = output.getBaseStack()
                    .getDisplayName();
                if (name != null && name.toLowerCase()
                    .contains(searchText)) {
                    return true;
                }
            }
        }

        // 检查输入物品名
        for (NekoBigItemStack input : inputs) {
            if (input.getBaseStack() != null) {
                String name = input.getBaseStack()
                    .getDisplayName();
                if (name != null && name.toLowerCase()
                    .contains(searchText)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean choiceMatchesSearch(NekoBigItemStack slot, String searchText) {
        if (slot == null) return false;
        for (NekoBigItemStack option : slot.getOptions()) {
            if (option.getOreDict()
                .toLowerCase(java.util.Locale.ROOT)
                .contains(searchText)) return true;
            if (option.getBaseStack()
                .getDisplayName()
                .toLowerCase(java.util.Locale.ROOT)
                .contains(searchText)) return true;
        }
        return false;
    }

    // ==================== 辅助方法 ====================

    /**
     * 是否有猫猫币花费
     *
     * @return 有花费返回 true
     */
    public boolean hasCurrencyCost() {
        return !getCurrencyCosts().isEmpty();
    }

    /**
     * 是否有输入物品
     *
     * @return 有输入物品返回 true
     */
    /** Presentation count only; wallet costs remain detached from actual item inputs. */
    public int getDisplayedRequirementCount() {
        return inputs.size() + getCurrencyCosts().size();
    }

    public boolean hasInputs() {
        return !inputs.isEmpty();
    }

    /**
     * 获取显示物品的基础 ItemStack
     * <p>
     * 优先返回 displayItem 的 baseStack；未设置时返回 null。
     *
     * @return 显示物品 ItemStack，可能为 null
     */
    public ItemStack getDisplayStack() {
        if (displayItem != null) {
            return displayItem.getBaseStack();
        }
        return null;
    }

    /**
     * 获取显示物品的数量
     *
     * @return 数量，无显示物品时返回 0
     */
    public int getDisplayStackSize() {
        if (displayItem != null) {
            return displayItem.getStackSize();
        }
        return 0;
    }

    /**
     * 获取显示物品的显示名称
     *
     * @return 名称，无显示物品时返回空字符串
     */
    public String getDisplayItemName() {
        if (displayItem != null && displayItem.getBaseStack() != null) {
            String name = displayItem.getBaseStack()
                .getDisplayName();
            return name != null ? name : "";
        }
        return "";
    }

    // ==================== Getter / Setter ====================

    public int getTradeIndex() {
        return tradeIndex;
    }

    public UUID getGroupId() {
        return groupId;
    }

    public int getOrderId() {
        return orderId;
    }

    public NekoBigItemStack getDisplayItem() {
        return displayItem;
    }

    public void setDisplayItem(NekoBigItemStack displayItem) {
        this.displayItem = displayItem;
    }

    public List<NekoBigItemStack> getOutputs() {
        return outputs;
    }

    public void setOutputs(List<NekoBigItemStack> outputs) {
        this.outputs = outputs != null ? outputs : new ArrayList<>();
    }

    public List<NekoBigItemStack> getInputs() {
        return inputs;
    }

    public void setInputs(List<NekoBigItemStack> inputs) {
        this.inputs = inputs != null ? inputs : new ArrayList<>();
    }

    /** Visual wallet tokens use the same aggregated multi-currency requirements as settlement. */
    public Map<String, Long> getCurrencyCosts() {
        if (currencyCosts != null) return Collections.unmodifiableMap(currencyCosts);
        return currencyId != null && cost > 0 ? Collections.singletonMap(currencyId, cost) : Collections.emptyMap();
    }

    public String getCurrencyId() {
        return currencyId;
    }

    public void setCurrencyId(String currencyId) {
        this.currencyId = currencyId;
        currencyCosts = null;
    }

    public long getCost() {
        return cost;
    }

    public void setCost(long cost) {
        this.cost = cost;
        currencyCosts = null;
    }

    public boolean isBqLocked() {
        return bqLocked;
    }

    public void setBqLocked(boolean bqLocked) {
        this.bqLocked = bqLocked;
    }

    public boolean isOneTimeOnly() {
        return oneTimeOnly;
    }

    public void setOneTimeOnly(boolean value) {
        oneTimeOnly = value;
        if (!value) oneTimeRedeemed = false;
    }

    public boolean isOneTimeRedeemed() {
        return oneTimeOnly && oneTimeRedeemed;
    }

    /** Only the explicit server lifetime-history flag can mark a one-time trade as redeemed. */
    public void setOneTimeRedeemed(boolean value) {
        oneTimeRedeemed = oneTimeOnly && value;
    }

    public String getOneTimeStatusKey() {
        if (!oneTimeOnly) return "";
        return isOneTimeRedeemed() ? "gtit.trade.cooldown.redeemed" : "gtit.trade.cooldown.once";
    }

    public long getCooldownRemaining() {
        return oneTimeOnly ? 0 : cooldownRemaining;
    }

    public void setCooldownRemaining(long cooldownRemaining) {
        this.cooldownRemaining = Math.max(0, cooldownRemaining);
    }

    public boolean isTradeable() {
        return tradeable && !isOneTimeRedeemed();
    }

    public void setTradeable(boolean tradeable) {
        this.tradeable = tradeable;
    }

    public boolean isFavourite() {
        return favourite;
    }

    public void setFavourite(boolean favourite) {
        this.favourite = favourite;
    }

    /**
     * 获取冷却周期内最大交易次数（团队缩放值）
     * <p>
     * 用于 tooltip 显示"冷却: X/Y 次"中的 Y 值。
     *
     * @return 最大交易次数，默认 1（个人限制）
     */
    public int getMaxTradesInCooldown() {
        return maxTradesInCooldown;
    }

    /**
     * 设置冷却周期内最大交易次数（团队缩放值）
     * <p>
     * 由 GUI 层通过同步值从服务端获取后设置。
     *
     * @param maxTradesInCooldown 最大交易次数（团队成员数，至少为 1）
     */
    public void setMaxTradesInCooldown(int maxTradesInCooldown) {
        this.maxTradesInCooldown = Math.max(1, maxTradesInCooldown);
    }

    /**
     * 获取当前冷却周期内已使用的交易次数
     * <p>
     * 用于 tooltip 显示"冷却: X/Y 次"中的 X 值。
     *
     * @return 已使用次数，默认 0
     */
    public long getUsedTradesInCooldown() {
        return usedTradesInCooldown;
    }

    /**
     * 设置当前冷却周期内已使用的交易次数
     * <p>
     * 由 GUI 层通过同步值从服务端获取后设置。
     *
     * @param usedTradesInCooldown 已使用次数
     */
    public void setUsedTradesInCooldown(long usedTradesInCooldown) {
        this.usedTradesInCooldown = Math.max(0, usedTradesInCooldown);
    }
}

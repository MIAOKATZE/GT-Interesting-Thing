// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.NekoClientBalances;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.util.NbtBase64Util;

import cpw.mods.fml.common.registry.GameRegistry;

/**
 * 客户端抽奖数据缓存
 * <p>
 * 由 {@link LotterySyncPacket}（全量刷新）与
 * {@link LotteryResultPacket}（抽取结果）的客户端处理器写入，{@link LotteryGui} 读取——
 * 与 {@code SignInClientData} 同属
 * 「S→C 全量同步 + 客户端静态缓存 + 动态绑定」范式。
 * <p>
 * 服务端侧不会收到同步包，本类在服务端始终保持空数据（GUI 在服务端构建时读到默认值，
 * 不影响服务端逻辑——抽奖判定完全由 {@link LotteryManager} 在服务端权威执行）。
 * <p>
 * <b>缓存内容</b>：
 * <ul>
 * <li>卡池摘要（条目/价格/保底配置，供轮盘与按钮渲染）</li>
 * <li>团队保底计数（poolId → 连续未出高稀有次数）</li>
 * <li>最近一次抽取结果列表（驱动轮盘动画与结果展示）</li>
 * </ul>
 */
public final class LotteryClientData {

    // ==================== 抽取结果码 ====================

    /** 无结果（普通状态刷新） */
    public static final int RESULT_NONE = 0;
    /** 抽取成功 */
    public static final int RESULT_SUCCESS = 1;
    /** 余额不足 */
    public static final int RESULT_INSUFFICIENT = 2;
    /** 卡池不存在或无有效条目 */
    public static final int RESULT_POOL_MISSING = 3;
    /** 其他失败（机器无效等） */
    public static final int RESULT_ERROR = 4;

    // ==================== 同步状态字段 ====================

    /** 卡池摘要表（poolId → 摘要，LinkedHashMap 保持服务端下发顺序） */
    private static volatile Map<String, PoolSummary> pools = new LinkedHashMap<>();
    /** 团队保底计数（poolId → 连续未出高稀有次数） */
    private static volatile Map<String, Integer> pityCounters = new LinkedHashMap<>();
    /** 当前选中的卡池 ID（客户端本地状态，跨打开保持） */
    private static volatile String selectedPoolId = "";

    // ==================== 最近一次抽取结果（驱动轮盘动画） ====================

    /** 最近一次抽取的结果列表（1 连 1 条，10 连 10 条） */
    private static volatile List<DrawResult> lastResults = new ArrayList<>();
    /** 最近一次抽取所属卡池 ID（动画按该池槽位布局停格） */
    private static volatile String lastResultPoolId = "";
    /** 最近一次抽取的结果码（{@link #RESULT_NONE} 表示无新结果） */
    private static volatile int lastResultCode = RESULT_NONE;
    /** 结果产生时间（System.currentTimeMillis），动画触发与提示条限时用 */
    private static volatile long lastResultTimeMs = 0L;
    /** 已被动画消费的结果时间戳（防止同一结果重复触发动画） */
    private static volatile long consumedResultTimeMs = 0L;

    private static volatile String team = "";
    private static long pityRevision;
    private static long poolRevision;
    private static PoolSummary previousWheel;
    private static volatile int refreshes;

    private LotteryClientData() {}

    /** Connection boundary: old pools, pity and unconsumed animations must not appear on the next server. */
    public static synchronized void resetSession() {
        team = "";
        previousWheel = null;
        refreshes = 0;
        pityRevision = poolRevision = 0;
        pools = new LinkedHashMap<>();
        pityCounters = new LinkedHashMap<>();
        selectedPoolId = "";
        lastResults = new ArrayList<>();
        lastResultPoolId = "";
        lastResultCode = RESULT_NONE;
        lastResultTimeMs = 0L;
        consumedResultTimeMs = 0L;
    }

    // ==================== 卡池摘要 ====================

    /**
     * 卡池客户端摘要（同步包反序列化产物，供 GUI 渲染）
     */
    public static class PoolSummary {

        static final String[] CURRENCIES = NekoCurrencyRegistrar.getNekoCurrencyIds();

        /** 卡池 ID */
        public String id = "";
        /** 显示名称 */
        public String name = "";
        public String stage = "";
        public int boardNumber = 1;
        public LotteryRarity rotateOn;
        public final List<List<LotteryEntry>> options = new ArrayList<>();
        String preview = "";
        public String editRevision = "";
        /** 消耗货币 ID（neko / shimmeringNeko）——旧字段，图标/消耗展示的兼容回退 */
        public String currencyId = "";
        /** 单抽价格——旧字段，兼容回退 */
        public int costPerDraw;
        /** page 图标物品 ID（modid:name），空串回退货币图标 */
        public String iconItem = "";
        /** page 图标物品 meta */
        public int iconMeta;
        /** page 图标物品 NBT（Base64，可选） */
        public String iconNbt = "";
        /** 单抽需求物品列表。猫猫币优先扣钱包，差额从机器连接的 ME 网络扣除，其他物品从输入槽扣除。 */
        public List<NekoBigItemStack> costItems = new ArrayList<>();
        /** 条目列表（顺序与轮盘槽位一一对应） */
        public List<LotteryEntry> entries = new ArrayList<>();
        /** 保底是否启用 */
        public boolean pityEnabled;
        /** 软保底阈值（v1.7.6 池编辑面板填充用） */
        public int softPityThreshold = 30;
        /** 软保底每次递增的权重倍率（v1.7.6 池编辑面板填充用） */
        public double softPityIncrement = 5.0;
        /** 硬保底阈值（0 = 无硬保底） */
        public int hardPityThreshold;
        /** 硬保底保证的最低稀有度名 */
        public String guaranteedRarity = "EPIC";

        /** 单抽总价（count 连抽）——旧字段口径，仅货币展示兼容用 */
        public int totalCost(int count) {
            return costPerDraw * Math.max(1, count);
        }

        /**
         * 图标物品堆（page 标签按钮渲染用）
         *
         * @return 图标堆；未设置或物品无法解析时返回 null（调用方回退货币图标）
         */
        public ItemStack toIconItemStack() {
            if (iconItem == null || iconItem.isEmpty()) return null;
            String[] parts = iconItem.split(":", 2);
            if (parts.length < 2) return null;
            Item item = GameRegistry.findItem(parts[0], parts[1]);
            if (item == null) return null;
            ItemStack stack = new ItemStack(item, 1, iconMeta);
            if (iconNbt != null && !iconNbt.isEmpty()) {
                NBTTagCompound nbt = NbtBase64Util.nbtFromBase64(iconNbt);
                if (nbt != null) {
                    stack.setTagCompound(nbt);
                }
            }
            return stack;
        }

        /**
         * 单抽指定币种货币消耗（costItems 中识别为猫猫币的条目合计）
         *
         * @param currencyId 货币 ID
         * @param count      连抽次数
         * @return 总货币消耗；无该币种条目返回 0
         */
        public int currencyCost(String currencyId, int count) {
            return Math.toIntExact(currencyCostLong(currencyId, count));
        }

        long currencyCostLong(String currencyId, int count) {
            if (currencyId == null) return 0;
            long total = 0;
            for (NekoBigItemStack cost : costItems) {
                if (cost == null || cost.getBaseStack() == null) continue;
                String cid = NekoCurrencyRegistrar.getNekoCurrencyId(cost.getBaseStack());
                if (currencyId.equals(cid)) {
                    total += cost.getStackSize();
                }
            }
            return total * Math.max(1, count);
        }

        /** 同币种合并后再比较钱包和本机 ME。输入槽实物仍由服务端核验。 */
        String paymentIssue(int count, ToIntFunction<String> meBalance) {
            long fromME = 0;
            for (String cid : CURRENCIES) {
                long total = currencyCostLong(cid, count);
                if (total == 0) continue;
                if (total > Integer.MAX_VALUE) return "cost_too_large";
                int wallet = NekoClientBalances.getBalance(cid);
                if (wallet >= total) continue;
                if ((long) wallet + meBalance.applyAsInt(cid) < total) return "insufficient_coins";
                fromME += total - wallet;
            }
            // 一枚币最多占一格，普通价格无需构造物品栈核算退款容量。
            if (fromME > LotteryPayment.MAX_REFUND_SLOTS) {
                long slots = 0;
                for (String cid : CURRENCIES) {
                    int difference = currencyCost(cid, count) - NekoClientBalances.getBalance(cid);
                    slots += LotteryPayment.refundSlots(cid, difference);
                }
                if (slots > LotteryPayment.MAX_REFUND_SLOTS) return "me_limit";
            }
            for (NekoBigItemStack cost : costItems) {
                if (cost != null && (long) cost.getStackSize() * count > Integer.MAX_VALUE) return "cost_too_large";
            }
            return null;
        }
    }

    /**
     * 单次抽取结果（客户端展示/动画用）
     */
    public static class DrawResult {

        /** 条目 ID */
        public String entryId = "";
        /** Pin the winning slot before a later BQ sync can change its item during the wheel animation. */
        LotteryEntry prize;
        public boolean rotated;
        /** 稀有度名（{@link LotteryRarity#name()}） */
        public String rarityName = "";
        /** 实际出货数量 */
        public int amount;
        /** 是否保底出货 */
        public boolean isPity;
        /** 是否高稀有度（≥RARE） */
        public boolean isHighRarity;
        /** 轮盘停留格索引（-1 表示无对应格，容错用） */
        public int slotIndex;

        /** 稀有度枚举（容错解析，未知 → COMMON） */
        public LotteryRarity rarity() {
            return LotteryRarity.fromString(rarityName);
        }
    }

    // ==================== 写入（网络包处理器调用） ====================

    static String currentTeam() {
        return team;
    }

    // A lightweight team update can overtake the login packet. Keep its pity but still accept the pool list.
    static synchronized void applySnapshot(LotterySyncPacket packet) {
        NBTTagCompound tag = packet.getDataTag();
        if (tag == null) return;
        long revision = tag.getLong("revision");
        boolean config = tag.hasKey("pools", 9) && revision >= poolRevision;
        boolean pity = tag.hasKey("pity", 10) && revision >= pityRevision;
        if (config) poolRevision = revision;
        if (pity) {
            pityRevision = revision;
            team = tag.getString("team");
        }
        updatePools(config ? packet.parsePools() : null, pity ? packet.parsePityCounters() : null);
    }

    /**
     * 全量刷新卡池摘要/保底计数（{@link LotterySyncPacket} 到达时调用；
     * 余额维度自 O2-B01 起由 trade 域 {@code NekoClientBalances} 承载，
     * 由钱包通道统一写入）
     *
     * @param newPools 卡池摘要（可为 null 表示不变）
     * @param newPity  保底计数
     */
    public static synchronized void updatePools(List<PoolSummary> newPools, Map<String, Integer> newPity) {
        if (newPools != null) {
            Map<String, PoolSummary> map = new LinkedHashMap<>();
            for (PoolSummary pool : newPools) {
                if (pool != null && pool.id != null) {
                    map.put(pool.id, pool);
                }
            }
            PoolSummary before = pools.get(selectedPoolId);
            PoolSummary after = map.get(selectedPoolId);
            if (before != null && after != null
                && before.boardNumber < after.boardNumber
                && before.stage.equals(after.stage)) previousWheel = before;
            else if (after == null || before == null || !before.stage.equals(after.stage)) previousWheel = null;
            pools = map;
            // 当前选中池被移除时回退到第一个池
            if (!map.containsKey(selectedPoolId)) {
                selectedPoolId = map.isEmpty() ? ""
                    : map.keySet()
                        .iterator()
                        .next();
            }
        }
        if (newPity != null) {
            pityCounters = new LinkedHashMap<>(newPity);
        }
    }

    /**
     * 写入最近一次抽取结果（{@link LotteryResultPacket} 到达时调用）
     *
     * @param poolId     抽取卡池
     * @param results    结果列表
     * @param resultCode 结果码（{@link #RESULT_SUCCESS} 等）
     */
    public static synchronized void updateDrawResult(String poolId, List<DrawResult> results, int resultCode) {
        lastResultPoolId = poolId == null ? "" : poolId;
        PoolSummary pool = getPool(poolId);
        if (pool != null && results != null) {
            for (DrawResult result : results) {
                if (result == null || result.prize != null) continue;
                for (LotteryEntry entry : pool.entries) {
                    if (entry != null && result.entryId.equals(entry.getId())) {
                        result.prize = entry;
                        break;
                    }
                }
            }
        }
        lastResults = results == null ? new ArrayList<>() : new ArrayList<>(results);
        refreshes = 0;
        for (DrawResult result : lastResults) if (result != null && result.rotated) refreshes++;
        lastResultCode = resultCode;
        lastResultTimeMs = System.currentTimeMillis();
    }

    /**
     * 标记当前结果已被动画消费（轮盘启动动画后调用，防止重复触发）
     */
    public static synchronized void consumeDrawResult() {
        consumedResultTimeMs = lastResultTimeMs;
        previousWheel = null;
    }

    // ==================== 读取（GUI 调用） ====================

    /**
     * 全部卡池摘要（按下发顺序）
     */
    public static List<PoolSummary> getPools() {
        return new ArrayList<>(pools.values());
    }

    /**
     * 按 ID 取卡池摘要（不存在返回 null）
     */
    public static PoolSummary getPool(String poolId) {
        if (poolId == null) return null;
        return pools.get(poolId);
    }

    /**
     * 当前选中卡池 ID（未同步前为空串）
     */
    public static String getSelectedPoolId() {
        return selectedPoolId;
    }

    /**
     * 设置当前选中卡池（卡池切换按钮调用，仅客户端本地状态）
     */
    public static synchronized void setSelectedPoolId(String poolId) {
        if (poolId != null && pools.containsKey(poolId)) {
            selectedPoolId = poolId;
        }
    }

    static int refreshCount() {
        return refreshes;
    }

    /**
     * 当前选中卡池摘要（无则 null）
     */
    public static PoolSummary getSelectedPool() {
        return previousWheel != null && selectedPoolId.equals(previousWheel.id)
            && selectedPoolId.equals(lastResultPoolId)
            && hasUnconsumedResult()
            && refreshes > 0 ? previousWheel : pools.get(selectedPoolId);
    }

    /**
     * 指定池的团队保底计数（连续未出高稀有次数）
     */
    public static int getPityCounter(String poolId) {
        if (poolId == null) return 0;
        Integer count = pityCounters.get(poolId);
        return count == null ? 0 : count;
    }

    /**
     * 最近一次抽取结果列表
     */
    public static List<DrawResult> getLastResults() {
        return lastResults;
    }

    /**
     * 最近一次抽取的卡池 ID
     */
    public static String getLastResultPoolId() {
        return lastResultPoolId;
    }

    /**
     * 最近一次抽取结果码
     */
    public static int getLastResultCode() {
        return lastResultCode;
    }

    /**
     * 最近结果产生时间（毫秒）
     */
    public static long getLastResultTimeMs() {
        return lastResultTimeMs;
    }

    /**
     * 是否有未被动画消费的新抽取结果（轮盘据此启动动画）
     */
    public static boolean hasUnconsumedResult() {
        return lastResultCode == RESULT_SUCCESS && !lastResults.isEmpty() && lastResultTimeMs > consumedResultTimeMs;
    }
}

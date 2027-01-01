// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializer;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.util.NbtBase64Util;
import com.miaokatze.gtit.util.RewardConfigFile;

import cpw.mods.fml.common.registry.GameRegistry;

/**
 * 抽奖配置加载（JSON；v1.7.7 G4 存储结构重构）
 * <p>
 * 配置文件路径：{@code config/gtit/lottery/lottery.json}。
 * 首启写入默认配置（双卡池：猫猫币池 + 闪烁猫猫币池），支持 reload 热重载。
 * <p>
 * 配置结构（Gson 序列化，参照 {@link com.miaokatze.gtit.signin.DailySignInConfig} 模式）：
 * <ul>
 * <li>{@code pools[]}：卡池列表，每池含 id/name/iconItem/costItems（旧字段 costPerDraw/nekoCurrencyId 保留兼容）</li>
 * <li>{@code pools[].costItems[]}：需求物品（item/meta/amount/nbtBase64/oreDict，v1.7.6 货币解绑）</li>
 * <li>{@code pools[].entries[]}：奖品条目（item/meta/minAmount/maxAmount/weight/rarity/nekoCurrencyId/nbtBase64）</li>
 * <li>{@code pools[].pityConfig}：保底配置（软保底阈值/增量、硬保底阈值/保底稀有度）</li>
 * </ul>
 * rarity 字段大小写不敏感（{@code "epic"}/{@code "EPIC"} 均可），未知值回退 COMMON。
 * 旧池（仅 nekoCurrencyId/costPerDraw）加载时自动合成 costItems 并补缺省图标（对应猫猫币物品）。
 */
public class LotteryConfig {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 新配置文件路径（相对游戏根目录） */
    private static final String CONFIG_PATH = "config/gtit/lottery/lottery.json";
    /** Gson 实例（rarity 枚举大小写不敏感适配器 + NekoBigItemStack 物品适配器） */
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .disableHtmlEscaping()
        .registerTypeAdapter(
            LotteryRarity.class,
            (JsonSerializer<LotteryRarity>) (src, typeOfSrc, context) -> context.serialize(src.name()))
        .registerTypeAdapter(
            LotteryRarity.class,
            (JsonDeserializer<LotteryRarity>) (json, typeOfT, context) -> LotteryRarity.fromString(json.getAsString()))
        .registerTypeAdapter(NekoBigItemStack.class, (JsonSerializer<NekoBigItemStack>) (src, typeOfSrc, context) -> {
            // 序列化为 {item, meta, amount, nbtBase64, oreDict}（与 NekoTradeEntry.ItemEntry 同风格）
            JsonObject obj = new JsonObject();
            ItemStack base = src.getBaseStack();
            if (base != null && base.getItem() != null) {
                obj.addProperty(
                    "item",
                    Item.itemRegistry.getNameForObject(base.getItem())
                        .toString());
                obj.addProperty("meta", base.getItemDamage());
                if (base.hasTagCompound() && base.getTagCompound() != null) {
                    obj.addProperty("nbtBase64", NbtBase64Util.nbtToBase64(base.getTagCompound()));
                }
            } else {
                obj.addProperty("item", "");
                obj.addProperty("meta", 0);
            }
            obj.addProperty("amount", src.getStackSize());
            if (src.hasOreDict()) {
                obj.addProperty("oreDict", src.getOreDict());
            }
            return obj;
        })
        .registerTypeAdapter(
            NekoBigItemStack.class,
            (JsonDeserializer<NekoBigItemStack>) (json, typeOfT, context) -> parseCostItem(json))
        .create();

    /** Configuration and editor payments use one strict decoder; a broken requirement is never optional. */
    public static NekoBigItemStack parseCostItem(JsonElement json) {
        if (json == null || !json.isJsonObject()) throw new JsonParseException("Invalid lottery cost entry");
        JsonObject obj = json.getAsJsonObject();
        String itemId = obj.has("item") ? obj.get("item")
            .getAsString()
            .trim() : "";
        int meta = exactInt(obj, "meta", 0);
        int amount = exactInt(obj, "amount", 1);
        if (meta < 0 || meta > 32767 || amount <= 0)
            throw new JsonParseException("Invalid lottery cost quantity or metadata: " + itemId);
        String oreDict = obj.has("oreDict") ? obj.get("oreDict")
            .getAsString() : "";
        String[] parts = itemId.split(":", 2);
        Item item = parts.length == 2 ? GameRegistry.findItem(parts[0], parts[1]) : null;
        if (item == null) throw new JsonParseException("Unavailable lottery cost item: " + itemId);
        ItemStack stack = new ItemStack(item, 1, meta);
        if (obj.has("nbtBase64")) {
            String encoded = obj.get("nbtBase64")
                .getAsString();
            NBTTagCompound nbt = NbtBase64Util.nbtFromBase64(encoded);
            if (!encoded.isEmpty() && nbt == null) throw new JsonParseException("Invalid lottery cost NBT: " + itemId);
            if (nbt != null) stack.setTagCompound(nbt);
        }
        return new NekoBigItemStack(amount, oreDict, stack);
    }

    private static int exactInt(JsonObject obj, String key, int fallback) {
        if (!obj.has(key)) return fallback;
        try {
            return obj.get(key)
                .getAsBigDecimal()
                .intValueExact();
        } catch (RuntimeException invalid) {
            throw new JsonParseException("Lottery cost " + key + " must be an exact int", invalid);
        }
    }

    /** 配置根对象（对应 lottery.json 根） */
    public static class LotteryConfigData {

        /** 卡池列表 */
        public List<LotteryPool> pools = new ArrayList<>();
        private transient boolean loadFailed;
        // Hidden pools are absent from editor lookups, but still belong to the file.
        private final transient Map<Integer, LotteryPool> hiddenPools = new LinkedHashMap<>();

        private LotteryConfigData forSave() {
            if (hiddenPools.isEmpty()) return this;
            LotteryConfigData complete = new LotteryConfigData();
            complete.pools.addAll(pools);
            hiddenPools.forEach((index, hidden) -> {
                for (LotteryPool pool : pools) {
                    if (pool != null && hidden.getId()
                        .equals(pool.getId()))
                        throw new IllegalArgumentException("Duplicate lottery pool ID: " + hidden.getId());
                }
                complete.pools.add(Math.min(index, complete.pools.size()), hidden);
            });
            return complete;
        }

        /** A failed read is not an intentionally empty, editable configuration. */
        public boolean isLoadFailed() {
            return loadFailed;
        }
    }

    private static LotteryConfigData failedLoad() {
        LotteryConfigData data = new LotteryConfigData();
        data.loadFailed = true;
        return data;
    }

    private static LotteryConfigData parseConfig(JsonObject root) {
        if (!root.has("pools") || !root.get("pools")
            .isJsonArray()) throw new JsonParseException("Lottery configuration requires a pools array");
        for (JsonElement element : root.getAsJsonArray("pools")) {
            if (!element.isJsonObject()) continue;
            JsonObject pool = element.getAsJsonObject();
            if (exactInt(pool, "costPerDraw", 0) < 0)
                throw new JsonParseException("Invalid legacy lottery payment amount");
            if (pool.has("costItems") && !pool.get("costItems")
                .isJsonArray()) throw new JsonParseException("Lottery costs must be an array");
        }
        return GSON.fromJson(root, LotteryConfigData.class);
    }

    /**
     * 初始化配置（CommonProxy.preInit 调用）
     */
    public static void init() {
        load();
    }

    /**
     * 加载配置文件；仅首次运行写入默认配置，已有文件解析失败时保留原文件并暂停载入。
     *
     * @return 配置数据（永不为 null，失败时返回空池列表）
     */
    public static LotteryConfigData load() {
        Path path = Paths.get(CONFIG_PATH);
        if (Files.exists(path)) {
            try {
                LotteryConfigData data = parseConfig(RewardConfigFile.readObject(path));
                if (data != null && data.pools != null) {
                    // An explicitly empty configuration must never regenerate bundled pools.
                    if (data.pools.isEmpty()) return data;
                    // Legacy migration must never remove an invalid payment requirement.
                    for (LotteryPool pool : data.pools) {
                        if (pool != null) migratePool(pool);
                    }
                    // 条目校验：过滤非法条目/卡池（记录日志提示配置错误位置）
                    boolean valid = validateAll(data);
                    suppressBundledDefaults(data);
                    if (valid) {
                        LOG.info("抽奖配置已加载（{} 个卡池）", data.pools.size());
                        return data;
                    }
                    LOG.warn("抽奖配置存在非法卡池/条目，已按校验结果过滤后继续加载");
                    return data;
                }
                LOG.error("抽奖配置缺少有效 pools 数组，保留文件并暂停载入");
                return failedLoad();
            } catch (Exception e) {
                LOG.error("加载抽奖配置失败，保留文件并暂停载入；请修正后 reload", e);
                return failedLoad();
            }
        }
        // 首次运行：使用默认配置并落盘
        LotteryConfigData data = getDefaultConfig();
        save(data);
        return data;
    }

    /** Update only the prize fields in the selected definition, preserving the rest of the file. */
    public static boolean clearPrizes(String poolId, String expectedRevision) throws IOException {
        Path path = Paths.get(CONFIG_PATH);
        JsonObject root = RewardConfigFile.readObject(path);
        LotteryConfigData data = parseConfig(root);
        int target = -1;
        for (int i = 0; i < data.pools.size(); i++) {
            LotteryPool pool = data.pools.get(i);
            if (pool == null) continue;
            migratePool(pool);
            if (!poolId.equals(pool.getId())) continue;
            if (target >= 0 || !signature(pool).equals(expectedRevision)
                || (!DefaultContentConfig.loadDefaultLottery() && isBundledDefault(pool))) return false;
            target = i;
        }
        if (target < 0 || !validateAll(data)) return false;
        List<LotteryEntry> entries = data.pools.get(target)
            .getEntries();
        entries.replaceAll(
            entry -> LotteryEntry
                .createNekoPrize(entry.getId(), NekoCurrencyRegistrar.NEKO_ID, 1, 1, 0, LotteryRarity.COMMON));
        JsonObject selected = root.getAsJsonArray("pools")
            .get(target)
            .getAsJsonObject();
        selected.add("entries", GSON.toJsonTree(entries));
        // Later edits of a cleared slot must not resurrect its shipped per-tier prizes.
        selected.addProperty("useStageRewards", false);
        RewardConfigFile.write(path, GSON.toJson(root));
        return true;
    }

    /**
     * 将配置数据写回 JSON 文件
     */
    public static void save(LotteryConfigData data) {
        if (data == null) return;
        if (data.isLoadFailed())
            throw new IllegalStateException("Repair the existing lottery configuration before editing");
        try {
            // v1.7.7 G3②：保存前再次截断，防御运行期条目被动态追加到超过上限
            if (data.pools != null) {
                for (LotteryPool pool : data.pools) {
                    if (pool != null) pool.truncateEntriesIfNeeded();
                }
            }
            Path path = Paths.get(CONFIG_PATH);
            LotteryConfigData complete = data.forSave();
            RewardConfigFile.write(path, GSON.toJson(complete));
            LOG.info("抽奖配置已保存（{} 个卡池）", complete.pools.size());
        } catch (Exception e) {
            throw new IllegalStateException("保存抽奖配置失败", e);
        }
    }

    /**
     * 热重载配置（供指令调用，预留目标 4/5）
     *
     * @return 最新配置数据
     */
    public static LotteryConfigData reload() {
        return load();
    }

    /**
     * 默认配置：双卡池
     * <ul>
     * <li>猫猫币池（neko）：单抽 5 猫猫币，10 格——食物/基础材料为主，含少量稀有，
     * 硬保底 50 抽必出 EPIC 及以上</li>
     * <li>闪烁猫猫币池（shimmering）：单抽 1 闪烁猫猫币，10 格——更稀有，
     * 硬保底 30 抽必出 EPIC 及以上（v1.7.19 由 8 格扩展至 10 格，新增青金石/钻石块）</li>
     * </ul>
     * 默认条目全部使用原版物品 ID（"minecraft:" 前缀），避免 GT 物品 ID 变动导致默认配置失效；
     * GT 材料条目由目标 4 的可视化编辑添加。
     */
    public static LotteryConfigData getDefaultConfig() {
        LotteryConfigData data = new LotteryConfigData();
        if (!DefaultContentConfig.loadDefaultLottery()) return data;
        data.pools.add(createDefaultNekoPool());
        data.pools.add(createDefaultShimmeringPool());
        for (LotteryPool pool : data.pools) pool.bundledDefaultSignature = signature(pool);
        return data;
    }

    /** Hide only unchanged shipped pools. An administrator's edits, even with the same ID, survive. */
    static void suppressBundledDefaults(LotteryConfigData data) {
        if (DefaultContentConfig.loadDefaultLottery() || data == null || data.pools == null) return;
        List<LotteryPool> visible = new ArrayList<>();
        for (int i = 0; i < data.pools.size(); i++) {
            LotteryPool pool = data.pools.get(i);
            if (isBundledDefault(pool)) data.hiddenPools.put(i, pool);
            else visible.add(pool);
        }
        data.pools = visible;
    }

    static boolean isBundledDefault(LotteryPool pool) {
        if (pool == null) return false;
        String actual = signature(pool);
        if (pool.bundledDefaultSignature != null && !pool.bundledDefaultSignature.isEmpty()) {
            return actual.equals(pool.bundledDefaultSignature);
        }
        // Pre-signature configurations are recognized by their complete semantic definition.
        return ("neko".equals(pool.getId()) && actual.equals(signature(createDefaultNekoPool())))
            || ("shimmering".equals(pool.getId()) && actual.equals(signature(createDefaultShimmeringPool())));
    }

    static String signature(LotteryPool pool) {
        return wheelSignature(pool, null);
    }

    static String wheelSignature(LotteryPool pool, List<LotteryEntry> options) {
        JsonObject json = GSON.toJsonTree(pool)
            .getAsJsonObject();
        json.remove("bundledDefaultSignature");
        if (options != null) json.add("wheel", GSON.toJsonTree(options));
        try {
            byte[] bytes = java.security.MessageDigest.getInstance("SHA-256")
                .digest(
                    json.toString()
                        .getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * 校验全部卡池：移除缺少 ID/槽位的池，保留总权重为 0 的可编辑草稿
     *
     * @return true 表示全部卡池结构合法（不代表每个池都可抽取）
     */
    public static boolean validateAll(LotteryConfigData data) {
        if (data == null || data.pools == null) return false;
        boolean allValid = true;
        List<LotteryPool> valid = new ArrayList<>();
        for (LotteryPool pool : data.pools) {
            if (pool == null) {
                allValid = false;
                continue;
            }
            if (pool.getId() == null || pool.getId()
                .isEmpty()
                || pool.getEntries()
                    .isEmpty()) {
                LOG.warn("抽奖卡池 {} 缺少 ID 或槽位，已跳过", pool.getId());
                allValid = false;
                continue;
            }
            for (LotteryEntry entry : pool.getEntries()) LotteryWheel.validateDefinition(entry);
            if (!pool.validate()) LOG.warn("抽奖卡池 {} 尚未配置有效奖品，保留为可编辑草稿", pool.getId());
            valid.add(pool);
        }
        data.pools = valid;
        return allValid && !valid.isEmpty();
    }

    /**
     * 单池迁移（加载后调用）
     * <p>
     * ① 拒绝无效 costItems，不得将有价池降级为免费池；
     * ② 旧字段（nekoCurrencyId × costPerDraw）合成 costItems；
     * ③ 缺省图标回退为对应猫猫币物品；
     * ④ 截断超过 {@link LotteryPool#MAX_ENTRIES} 的条目（v1.7.7 G3②）；
     * ⑤ v1.7.20：旧版默认"闪烁猫猫币池"条目数不足 10 时，智能补齐青金石/钻石块。
     */
    private static void migratePool(LotteryPool pool) {
        // 旧字段合成（costItems 为空时生效）
        pool.synthesizeCostItemsFromLegacy();
        if (!pool.hasValidCosts()) throw new JsonParseException("Invalid lottery payment: " + pool.getId());

        // v1.7.20：对旧版默认闪烁池进行无感升级（仅当条目与旧默认完全一致时才补齐，
        // 避免覆盖玩家自定义的闪烁池内容）。
        if ("shimmering".equals(pool.getId()) && pool.getEntries() != null) {
            upgradeDefaultShimmeringPoolIfNeeded(pool.getEntries());
        }

        // v1.7.7 G3②：加载时截断超限条目，防止越界动画失效
        pool.truncateEntriesIfNeeded();
        // 缺省图标：回退对应猫猫币物品
        if (pool.getIconItem()
            .isEmpty()) {
            ItemStack currencyStack = NekoCurrencyRegistrar.getItemStack(pool.getNekoCurrencyId(), 1);
            if (currencyStack != null) {
                pool.setIconFromItemStack(currencyStack);
            }
        }
    }

    /**
     * 智能升级旧版默认闪烁猫猫币池
     * <p>
     * 若当前条目集合与 v1.7.19 之前的旧默认 8 条完全一致，
     * 则追加青金石与钻石块两个条目，使池扩展到 10 条。
     * 只要条目 ID 集合有任何差异（玩家自定义），就不做任何改动。
     *
     * @param entries 池条目列表
     */
    private static void upgradeDefaultShimmeringPoolIfNeeded(List<LotteryEntry> entries) {
        // 旧默认 8 条目的 ID（v1.7.19 之前）
        java.util.Set<String> oldDefaultIds = new java.util.HashSet<>(
            java.util.Arrays.asList(
                "gold_x",
                "quartz",
                "diamond_x",
                "emerald",
                "shimmer_back",
                "diamond_3",
                "gap_apple",
                "nether_star"));
        // 新默认 10 条目的 ID
        java.util.Set<String> newDefaultIds = new java.util.HashSet<>(
            java.util.Arrays.asList(
                "gold_x",
                "quartz",
                "diamond_x",
                "emerald",
                "lapis_lazuli",
                "shimmer_back",
                "diamond_3",
                "gap_apple",
                "diamond_block",
                "nether_star"));

        // 当前条目 ID 集合
        java.util.Set<String> currentIds = new java.util.HashSet<>();
        for (LotteryEntry entry : entries) {
            if (entry == null) continue;
            currentIds.add(entry.getId());
        }

        // 仅当当前条目与旧默认 8 条完全一致，且尚未包含新条目时，才进行升级
        if (currentIds.equals(oldDefaultIds) && !currentIds.contains("lapis_lazuli")
            && !currentIds.contains("diamond_block")) {
            entries.add(LotteryEntry.createItemPrize("lapis_lazuli", "minecraft:dye", 4, 4, 8, 22, LotteryRarity.RARE));
            entries.add(
                LotteryEntry
                    .createItemPrize("diamond_block", "minecraft:diamond_block", 0, 1, 1, 5, LotteryRarity.EPIC));
            LOG.info("闪烁猫猫币池已由旧版默认 8 条自动升级到 10 条（新增青金石/钻石块）");
        } else if (!currentIds.equals(newDefaultIds) && !currentIds.equals(oldDefaultIds)) {
            // 既不是新默认也不是旧默认：玩家自定义池，不做任何改动
            LOG.debug("闪烁猫猫币池为玩家自定义配置，跳过默认条目升级");
        }
    }

    // ==================== 默认卡池构建 ====================

    /** 猫猫币池：10 格，单抽 5 猫猫币，硬保底 50 抽 EPIC */
    private static LotteryPool createDefaultNekoPool() {
        LotteryPool pool = new LotteryPool(
            "neko",
            "猫猫币池",
            NekoCurrencyRegistrar.NEKO_ID,
            5,
            PityConfig.createDefault());
        // 图标 + 需求物品（5 猫猫币/抽）
        ItemStack coin = NekoCurrencyRegistrar.getItemStack(NekoCurrencyRegistrar.NEKO_ID, 5);
        if (coin != null) {
            pool.setIconFromItemStack(coin);
            pool.getCostItems()
                .add(new NekoBigItemStack(coin));
        }
        List<LotteryEntry> entries = pool.getEntries();
        // COMMON：食物/基础燃料/基础金属（高权重）
        entries.add(LotteryEntry.createItemPrize("bread", "minecraft:bread", 0, 2, 6, 100, LotteryRarity.COMMON));
        entries.add(LotteryEntry.createItemPrize("apple", "minecraft:apple", 0, 2, 4, 90, LotteryRarity.COMMON));
        entries.add(LotteryEntry.createItemPrize("coal", "minecraft:coal", 0, 4, 8, 80, LotteryRarity.COMMON));
        entries.add(LotteryEntry.createItemPrize("iron", "minecraft:iron_ingot", 0, 2, 4, 70, LotteryRarity.COMMON));
        entries.add(LotteryEntry.createItemPrize("clay", "minecraft:clay_ball", 0, 4, 8, 70, LotteryRarity.COMMON));
        // RARE：金锭/红石/回回本池货币（中权重）
        entries.add(LotteryEntry.createItemPrize("gold", "minecraft:gold_ingot", 0, 1, 2, 30, LotteryRarity.RARE));
        entries.add(LotteryEntry.createItemPrize("redstone", "minecraft:redstone", 0, 4, 8, 25, LotteryRarity.RARE));
        entries.add(
            LotteryEntry.createNekoPrize("neko_back", NekoCurrencyRegistrar.NEKO_ID, 2, 4, 20, LotteryRarity.RARE));
        // EPIC：钻石/跨池货币（低权重）
        entries.add(LotteryEntry.createItemPrize("diamond", "minecraft:diamond", 0, 1, 1, 8, LotteryRarity.EPIC));
        entries.add(
            LotteryEntry.createNekoPrize(
                "shimmer_bonus",
                NekoCurrencyRegistrar.SHIMMERING_NEKO_ID,
                1,
                1,
                5,
                LotteryRarity.EPIC));
        return pool;
    }

    /**
     * 闪烁猫猫币池：10 格（v1.7.19 由 8 条扩展至 10 条，新增青金石/钻石块；
     * 历史：v1.7.9 曾误加 lapis/ender_pearl 至 10，v1.7.10 移除恢复 8 条），
     * 单抽 1 闪烁猫猫币，硬保底 30 抽 EPIC
     */
    private static LotteryPool createDefaultShimmeringPool() {
        PityConfig pity = PityConfig.createDefault();
        LotteryPool pool = new LotteryPool("shimmering", "闪烁猫猫币池", NekoCurrencyRegistrar.SHIMMERING_NEKO_ID, 1, pity);
        // 图标 + 需求物品（1 闪烁猫猫币/抽）
        ItemStack coin = NekoCurrencyRegistrar.getItemStack(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID, 1);
        if (coin != null) {
            pool.setIconFromItemStack(coin);
            pool.getCostItems()
                .add(new NekoBigItemStack(coin));
        }
        List<LotteryEntry> entries = pool.getEntries();
        // COMMON：金锭/石英（相对闪烁币价值仍属普通）
        entries.add(LotteryEntry.createItemPrize("gold_x", "minecraft:gold_ingot", 0, 2, 4, 60, LotteryRarity.COMMON));
        entries.add(LotteryEntry.createItemPrize("quartz", "minecraft:quartz", 0, 4, 8, 50, LotteryRarity.COMMON));
        // RARE：钻石/绿宝石/青金石/回本货币
        entries.add(LotteryEntry.createItemPrize("diamond_x", "minecraft:diamond", 0, 1, 2, 30, LotteryRarity.RARE));
        entries.add(LotteryEntry.createItemPrize("emerald", "minecraft:emerald", 0, 1, 2, 25, LotteryRarity.RARE));
        // 青金石（dye meta 4 = lapis_lazuli）：附魔/装饰常用材料，补充 RARE 档位
        entries.add(LotteryEntry.createItemPrize("lapis_lazuli", "minecraft:dye", 4, 4, 8, 22, LotteryRarity.RARE));
        entries.add(
            LotteryEntry.createNekoPrize(
                "shimmer_back",
                NekoCurrencyRegistrar.SHIMMERING_NEKO_ID,
                1,
                2,
                20,
                LotteryRarity.RARE));
        // EPIC：钻石组/附魔金苹果/钻石块
        entries.add(LotteryEntry.createItemPrize("diamond_3", "minecraft:diamond", 0, 3, 5, 8, LotteryRarity.EPIC));
        entries
            .add(LotteryEntry.createItemPrize("gap_apple", "minecraft:golden_apple", 1, 1, 1, 6, LotteryRarity.EPIC));
        // 钻石块：高价值压缩形态，单格出 1 个，补充 EPIC 档位
        entries.add(
            LotteryEntry.createItemPrize("diamond_block", "minecraft:diamond_block", 0, 1, 1, 5, LotteryRarity.EPIC));
        // LEGENDARY：下界之星（极低权重）
        entries.add(
            LotteryEntry.createItemPrize("nether_star", "minecraft:nether_star", 0, 1, 1, 2, LotteryRarity.LEGENDARY));
        return pool;
    }
}

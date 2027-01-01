// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.common.hash.Hashing;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.trade.preset.DefaultTradeSources;
import com.miaokatze.gtit.trade.preset.PresetFileTransaction;
import com.miaokatze.gtit.trade.preset.TradePresetLayout;

/**
 * 猫猫售货机交易配置管理（v1.7.7 G4 存储结构重构）
 * <p>
 * 新存储：{@code config/gtit/trade/trades/tab_<id>.json}，每文件单 tab，
 * 根结构 {@code {version:1, tabId, trades:[...]}}；加载时扫描目录合并；
 * 保存时按 tabId 分组写回。
 */
public class NekoTradeConfig {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 交易 tab 文件存放目录（相对游戏根目录） */
    private static final String TRADES_DIR = "config/gtit/trade/trades";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .serializeNulls()
        .disableHtmlEscaping()
        .create();

    /**
     * 旧默认数据落盘抑制标志，当前启动流程始终设置为 true，
     * 旧 42 条默认（{@link #getDefaultTrades()}）不再注入（调用处门控）。
     * {@code BundledTradeGroups.prepareDefaultSuppression} 在 postInit 设置；
     * 旧数据生成方法仅作为兼容入口保留，默认内容由 jar 来源和独立覆盖文件装配。
     */
    private static volatile boolean defaultTradesSuppressed = false;

    /** Includes the pre-asset fixed UUID defaults, whose old files did not carry defaultEntry. */
    public static boolean isBuiltInDefaultEntry(NekoTradeEntry entry) {
        return entry.isDefaultEntry() || entry.isPresetBuiltin()
            || isHistoricalDefaultId(entry.getId())
            || com.miaokatze.gtit.trade.api.NekoTradeIntegrationAPI.isUnmodifiedBundledAssetEntry(entry);
    }

    private static final class LegacyDefaultIds {

        static final java.util.Set<String> IDS = new java.util.HashSet<>();

        static {
            for (NekoTradeEntry entry : createLegacyDefaultTrades().getTrades()) IDS.add(entry.getId());
        }
    }

    public static boolean isHistoricalDefaultId(String id) {
        if (LegacyDefaultIds.IDS.contains(id)) return true;
        if (id == null || !id.matches("MIAO[1-9][0-9]?")) return false;
        return Integer.parseInt(id.substring(4)) <= 92;
    }

    // --- 内部数据类 ---

    /**
     * 交易配置数据
     */
    public static class NekoTradeData {

        private int version = 1;
        private List<NekoTradeEntry> trades = new ArrayList<>();
        private transient List<String> loadFailures = new ArrayList<>();

        public boolean isComplete() {
            return loadFailures == null || loadFailures.isEmpty();
        }

        public List<String> getLoadFailures() {
            return loadFailures == null ? Collections.emptyList() : Collections.unmodifiableList(loadFailures);
        }

        private void failed(String source) {
            if (loadFailures == null) loadFailures = new ArrayList<>();
            loadFailures.add(source);
        }

        public int getVersion() {
            return version;
        }

        public void setVersion(int version) {
            this.version = version;
        }

        public List<NekoTradeEntry> getTrades() {
            return trades;
        }

        public void setTrades(List<NekoTradeEntry> trades) {
            this.trades = trades;
        }
    }

    /**
     * 单个 tab 文件的数据结构（v1.7.7 G4）
     * <p>
     * 文件命名 {@code tab_<id>.json}，根对象含 tabId 与该 tab 的交易列表。
     */
    public static class TabFileData {

        private int version = 1;
        private int tabId;
        private List<NekoTradeEntry> trades = new ArrayList<>();

        public int getVersion() {
            return version;
        }

        public void setVersion(int version) {
            this.version = version;
        }

        public int getTabId() {
            return tabId;
        }

        public void setTabId(int tabId) {
            this.tabId = tabId;
        }

        public List<NekoTradeEntry> getTrades() {
            return trades;
        }

        public void setTrades(List<NekoTradeEntry> trades) {
            this.trades = trades;
        }
    }

    // --- 核心方法 ---

    /**
     * 初始化配置目录，无 tab 文件时按默认组策略初始化
     */
    public static synchronized void init() {
        try {
            new PresetFileTransaction(TradeConfigPaths.gameRoot()).recover();
            Path dir = getTradeDirPath();
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            if (!hasAnyTabFile()) {
                if (defaultTradesSuppressed || !DefaultContentConfig.loadDefaultTradeGroups()) {
                    // E4a: 内置基础贸易组就绪，旧 42 条默认不落盘——
                    // 默认内容由 DefaultTradeSources 在加载阶段直接装配。
                    LOG.info("猫猫售货机交易配置：内置基础贸易组抑制旧默认交易生成，目录: {}", dir);
                } else {
                    NekoTradeData defaults = getDefaultTrades();
                    loadPresetTrades(defaults.getTrades());
                    save(defaults);
                    LOG.info("猫猫售货机交易配置已生成默认文件，目录: {}", dir);
                }
            }
        } catch (Exception e) {
            LOG.error("猫猫售货机交易配置初始化失败", e);
        }
    }

    /**
     * 从 tab 文件目录加载并合并交易数据
     * <p>
     * 缺少分片时按默认组策略返回数据。
     */
    public static synchronized NekoTradeData load() {
        try {
            new PresetFileTransaction(TradeConfigPaths.gameRoot()).recover();
            Path dir = getTradeDirPath();
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            if (!hasAnyTabFile()) {
                LOG.info("猫猫售货机交易配置不存在，返回{}", defaultTradesSuppressed ? "空数据（旧默认已被内置组抑制）" : "默认数据");
                NekoTradeData fallback = suppressedFallback();
                loadPresetTrades(fallback.getTrades());
                return fallback;
            }

            NekoTradeData data = new NekoTradeData();
            List<NekoTradeEntry> allTrades = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "tab_*.json")) {
                for (Path file : stream) {
                    try {
                        String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                        NekoTradeJson.validateDepth(json);
                        TabFileData tab = GSON.fromJson(json, TabFileData.class);
                        if (tab == null || tab.getTrades() == null) throw new IOException("Invalid trade tab document");
                        // 文件名是权威 tabId（防止文件内容与文件名不一致）
                        int tabId = parseTabIdFromFileName(
                            file.getFileName()
                                .toString());
                        if (tabId <= 0) {
                            tabId = tab.getTabId();
                        }
                        for (NekoTradeEntry entry : tab.getTrades()) {
                            if (entry == null) continue;
                            if (tabId > 0) {
                                entry.setTabId(tabId);
                            }
                            allTrades.add(entry);
                        }
                    } catch (Exception e) {
                        data.failed(file.toString());
                        LOG.warn("猫猫售货机交易 tab 文件损坏或无法解析，已跳过: {}", file, e);
                    }
                }
            }
            loadPresetTrades(allTrades);
            data.setTrades(allTrades);
            LOG.info("猫猫售货机交易配置已加载（{} 条交易）", allTrades.size());
            return data;
        } catch (Exception e) {
            LOG.error("猫猫售货机交易配置加载失败，返回{}", defaultTradesSuppressed ? "空数据（旧默认已被内置组抑制）" : "默认数据", e);
            NekoTradeData failed = suppressedFallback();
            failed.failed(e.toString());
            return failed;
        }
    }

    /**
     * 保存交易数据：按 tabId 分组写入各 tab 文件
     * <p>
     * 写入前清理当前已不存在交易的 tab 文件，避免删除操作后旧文件残留。
     */
    public static synchronized void save(NekoTradeData data) {
        try {
            PresetFileTransaction files = new PresetFileTransaction(TradeConfigPaths.gameRoot());
            files.recover();
            Map<String, byte[]> changes = planChanges(data);
            if (!changes.isEmpty()) files.commit(changes);
        } catch (IOException failure) {
            throw new IllegalStateException("Trade configuration could not be committed", failure);
        }
    }

    /** Includes inactive market windows and entries hidden by the player's quest or search filters. */
    public static String offerRevision(List<NekoTradeEntry> offers) {
        return Hashing.sha256()
            .hashString(GSON.toJson(offers), StandardCharsets.UTF_8)
            .toString();
    }

    /** Commit only this tab and its order watermark. An empty file keeps a cleared last tab explicit. */
    public static synchronized int clearOffers(int tabId, String expected) throws IOException {
        if (expected == null || expected.length() != 64) return 0;
        PresetFileTransaction files = new PresetFileTransaction(TradeConfigPaths.gameRoot());
        files.recover();
        Map<String, byte[]> changes = new LinkedHashMap<>();
        List<NekoTradeEntry> offers;
        if (TradePresetLayout.builtinId(tabId) != null) {
            offers = DefaultTradeSources.planClearOffers(tabId, changes);
        } else {
            if (tabId <= 0) return 0;
            String relative = TradePresetLayout.tabPath(tabId);
            Path path = getTabFilePath(tabId);
            if (!Files.isRegularFile(path)) return 0;
            String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            NekoTradeJson.validateDepth(json);
            JsonObject tab = new JsonParser().parse(json)
                .getAsJsonObject();
            offers = GSON.fromJson(tab, TabFileData.class)
                .getTrades();
            if (offers == null || offers.contains(null)) throw new IOException("Invalid trade page");
            // The filename is authoritative, as in load().
            for (NekoTradeEntry offer : offers) offer.setTabId(tabId);
            tab.add("trades", new JsonArray());
            changes.put(
                relative,
                GSON.toJson(tab)
                    .getBytes(StandardCharsets.UTF_8));
        }
        if (offers.isEmpty() || !expected.equals(offerRevision(offers))) return 0;
        int high = -1;
        for (NekoTradeEntry offer : offers) high = Math.max(high, offer.getOrderId());
        planOrderWatermarks(Collections.singletonMap(tabId, high), changes);
        files.commit(changes);
        return offers.size();
    }

    /** Detached preparation shared by ordinary edits and combined page/trade edits. */
    static synchronized Map<String, byte[]> planChanges(NekoTradeData data) throws IOException {
        if (data == null) return new LinkedHashMap<>();
        if (!data.isComplete()) throw new IllegalStateException(
            "Cannot save partially loaded trade configuration: " + data.getLoadFailures());
        if (data.getTrades() != null) for (NekoTradeEntry entry : data.getTrades()) {
            if (entry != null) entry.validateSchedule();
        }
        List<NekoTradeEntry> trades = data.getTrades() == null ? new ArrayList<>() : data.getTrades();
        // Stage every override, write and removal before the first disk mutation. The same
        // journal already used by presets rolls back a failed multi-file ordinary edit.
        Map<String, byte[]> changes = new LinkedHashMap<>(DefaultTradeSources.planTradeChanges(trades));
        Map<Integer, List<NekoTradeEntry>> groups = new HashMap<>();
        for (NekoTradeEntry entry : trades) {
            if (entry == null || TradePresetLayout.builtinId(entry.getTabId()) != null) continue;
            groups.computeIfAbsent(entry.getTabId(), k -> new ArrayList<>())
                .add(entry);
        }
        stageRemovedTabs(getTradeDirPath(), groups, changes, false);
        stageRemovedTabs(TradeConfigPaths.resolve(TradePresetLayout.TRADES_PATH), groups, changes, true);
        for (Map.Entry<Integer, List<NekoTradeEntry>> group : groups.entrySet()) {
            TabFileData tab = new TabFileData();
            tab.setTabId(group.getKey());
            tab.setTrades(group.getValue());
            changes.put(
                relativePath(getTabFilePath(group.getKey())),
                GSON.toJson(tab)
                    .getBytes(StandardCharsets.UTF_8));
        }
        return changes;
    }

    private static void stageRemovedTabs(Path directory, Map<Integer, List<NekoTradeEntry>> groups,
        Map<String, byte[]> changes, boolean managedOnly) throws IOException {
        if (!Files.exists(directory)) return;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "tab_*.json")) {
            for (Path file : stream) {
                int id = parseTabIdFromFileName(
                    file.getFileName()
                        .toString());
                if ((!managedOnly || TradePresetLayout.isManagedPage(id)) && !groups.containsKey(id)) {
                    changes.put(relativePath(file), null);
                }
            }
        }
    }

    private static String relativePath(Path file) {
        return TradeConfigPaths.gameRoot()
            .relativize(
                file.toAbsolutePath()
                    .normalize())
            .toString()
            .replace('\\', '/');
    }

    private static void loadPresetTrades(List<NekoTradeEntry> trades) throws IOException {
        trades.addAll(com.miaokatze.gtit.trade.preset.DefaultTradeSources.trades());
        Path directory = TradeConfigPaths.resolve(TradePresetLayout.TRADES_PATH);
        if (!Files.exists(directory)) return;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "tab_*.json")) {
            for (Path path : stream) {
                int id = parseTabIdFromFileName(
                    path.getFileName()
                        .toString());
                if (!TradePresetLayout.isManagedPage(id)) continue;
                String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                NekoTradeJson.validateDepth(json);
                TabFileData tab = GSON.fromJson(json, TabFileData.class);
                if (tab == null || tab.getTrades() == null) throw new IOException("默认贸易组交易文件损坏: " + path);
                for (NekoTradeEntry entry : tab.getTrades()) {
                    if (entry == null) continue;
                    entry.setTabId(id);
                    trades.add(entry);
                }
            }
        }
    }

    /**
     * 将交易数据序列化为 JSON 字符串（v1.7.0 目标 5：配置同步包载荷用）
     *
     * @param data 交易数据
     * @return JSON 字符串；data 为 null 时返回空对象串
     */
    public static synchronized String toJson(NekoTradeData data) {
        return GSON.toJson(data == null ? new NekoTradeData() : data);
    }

    // --- orderId 高水位分配（v1.8.17 默认贸易体系） ---

    /** orderId 高水位文件（相对游戏根目录）：tabId → 该页已分配过的最大 orderId，删除不复用 */
    private static final String ORDER_WATERMARK_PATH = "config/gtit/trade/order_watermark.json";

    /** 高水位文件数据结构 */
    public static class OrderWatermarkData {

        private int version = 1;
        private Map<Integer, Integer> watermarks = new HashMap<>();

        public int getVersion() {
            return version;
        }

        public void setVersion(int version) {
            this.version = version;
        }

        public Map<Integer, Integer> getWatermarks() {
            return watermarks;
        }

        public void setWatermarks(Map<Integer, Integer> watermarks) {
            this.watermarks = watermarks;
        }
    }

    /**
     * 为指定标签页分配下一个 orderId（新建条目用，v1.8.17）
     * <p>
     * 取「现有最大 orderId」与「高水位记录」的较大者 +1 并回写高水位：
     * 条目删除后其 ID 位置永不复用，页中保持空位。
     *
     * @param tabId      标签页 ID
     * @param currentMax 该页现有条目的最大 orderId（无条目时传 -1）
     * @return 分配的 orderId
     */
    public static synchronized int allocateOrderId(int tabId, int currentMax) {
        int order = Math.max(
            currentMax,
            loadOrderWatermarks().getWatermarks()
                .getOrDefault(tabId, -1))
            + 1;
        raiseOrderWatermark(tabId, order);
        return order;
    }

    /**
     * 抬高指定标签页的 orderId 高水位（仅升高不降低，落盘）
     * <p>
     * 贸易组应用（{@code registerToDisk}）时对组内各页调用，
     * 保证被删除的默认条目 ID 位置在复原之外不被新建条目占用。
     *
     * @param tabId   标签页 ID
     * @param orderId 本页条目 orderId（仅当大于现有水位时生效）
     */
    public static synchronized void raiseOrderWatermark(int tabId, int orderId) {
        if ((tabId <= 0 && !TradePresetLayout.isManagedPage(tabId)) || orderId < 0) return;
        try {
            PresetFileTransaction files = new PresetFileTransaction(TradeConfigPaths.gameRoot());
            files.recover();
            Map<String, byte[]> changes = new LinkedHashMap<>();
            planOrderWatermarks(Collections.singletonMap(tabId, orderId), changes);
            if (!changes.isEmpty()) files.commit(changes);
        } catch (Exception e) {
            throw new IllegalStateException("Order watermark could not be committed", e);
        }
    }

    static synchronized void planOrderWatermarks(Map<Integer, Integer> requested, Map<String, byte[]> changes) {
        if (requested.isEmpty()) return;
        OrderWatermarkData data = loadOrderWatermarks();
        boolean changed = false;
        for (Map.Entry<Integer, Integer> entry : requested.entrySet()) {
            int tab = entry.getKey(), order = entry.getValue();
            if ((tab <= 0 && !TradePresetLayout.isManagedPage(tab)) || order < 0) continue;
            Integer previous = data.getWatermarks()
                .get(tab);
            if (previous == null || previous < order) {
                data.getWatermarks()
                    .put(tab, order);
                changed = true;
            }
        }
        if (changed) changes.put(
            ORDER_WATERMARK_PATH,
            GSON.toJson(data)
                .getBytes(StandardCharsets.UTF_8));
    }

    /** 读取 orderId 高水位（文件缺失/损坏时返回空记录） */
    private static OrderWatermarkData loadOrderWatermarks() {
        try {
            Path path = TradeConfigPaths.resolve(ORDER_WATERMARK_PATH);
            if (Files.exists(path)) {
                String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                OrderWatermarkData data = GSON.fromJson(json, OrderWatermarkData.class);
                if (data != null && data.getWatermarks() != null) {
                    return data;
                }
                throw new IllegalStateException("Invalid existing order watermark");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Existing order watermark is unreadable; allocation denied", e);
        }
        return new OrderWatermarkData();
    }

    /**
     * 从 JSON 字符串反序列化交易数据（v1.7.0 目标 5：客户端接收同步包后解析用）
     *
     * @param json JSON 字符串
     * @return 交易数据；解析失败或为空时回退默认数据（不写盘）
     */
    public static synchronized NekoTradeData fromJson(String json) {
        if (json != null && !json.isEmpty()) {
            try {
                NekoTradeJson.validateDepth(json);
                NekoTradeData data = GSON.fromJson(json, NekoTradeData.class);
                if (data != null && data.getTrades() != null) {
                    return data;
                }
            } catch (Exception e) {
                LOG.error("反序列化同步交易配置失败，回退默认数据", e);
            }
        }
        return getDefaultTrades();
    }

    /**
     * 生成默认交易数据
     */
    public static NekoTradeData getDefaultTrades() {
        return DefaultContentConfig.loadDefaultTradeGroups() ? createLegacyDefaultTrades() : new NekoTradeData();
    }

    private static NekoTradeData createLegacyDefaultTrades() {
        NekoTradeData data = new NekoTradeData();
        List<NekoTradeEntry> trades = new ArrayList<>();

        // 标签页3 (GTIT) 默认交易
        trades.add(
            createDefaultTrade(
                "110fef48-6d6e-43d0-b0da-d4616062c086",
                3,
                1,
                "shimmeringNeko",
                8,
                null,
                "gtit:ring_distant_grasp",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "60189809-61fe-4c58-b7e9-6a75822a1d95",
                3,
                2,
                "shimmeringNeko",
                8,
                null,
                "gtit:ring_skywalk",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "626f57f4-f7a8-4fc0-8342-25a22a416600",
                3,
                3,
                "shimmeringNeko",
                12,
                "harvestcraft:delightedmealItem:0:16",
                "gtit:ring_gluttony",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "9b41d48a-04e1-42ff-8740-2d033058bff8",
                3,
                4,
                "shimmeringNeko",
                8,
                null,
                "gtit:ring_ironheart",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "c9cca16c-a897-4151-b014-7e10c27b6107",
                3,
                5,
                "shimmeringNeko",
                12,
                null,
                "gtit:ring_dragon_breath",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "62c2e2dd-0d43-4470-813e-05ea97c0361f",
                3,
                6,
                "shimmeringNeko",
                12,
                null,
                "gtit:ring_mountainbreaker",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "c49c7365-a3fd-462a-938a-e1adc8cccdab",
                3,
                7,
                "shimmeringNeko",
                12,
                null,
                "gtit:ring_tempest",
                0,
                1,
                null,
                0,
                -1,
                ""));
        // 与内置 MIAO89 交易一致：两组原料兑换一枚多通道单元。
        trades.add(
            createDefaultTrade(
                "549030c9-b3f4-4c9d-9a99-eed53ab851ce",
                3,
                8,
                "shimmeringNeko",
                512,
                "appliedenergistics2:item.ItemAdvancedStorageCell.16384k:0:4;ae2fc:multi_fluid_storage16384:0:4",
                "gtit:gtit.neko_infinity_unit",
                0,
                1,
                "CgAAAA==",
                0,
                -1,
                ""));

        // 标签页1 (猫猫币) 默认交易 — 物品兑换猫猫币
        trades.add(
            createDefaultTrade(
                "0deb35e7-4451-42be-a5f4-2e9654a7cd97",
                1,
                1,
                null,
                0,
                "minecraft:cobblestone:0:512",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "a2b70611-2f52-4e94-bd0b-37cb3bcef55b",
                1,
                2,
                null,
                0,
                "minecraft:iron_ingot:0:128",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "bf6eff9e-5251-4c7f-add6-435bcf36ba3e",
                1,
                3,
                null,
                0,
                "gregtech:gt.metaitem.01:11035:128",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "d394dcd4-df58-47fc-ba23-f9a54f20ba8f",
                1,
                4,
                null,
                0,
                "gregtech:gt.metaitem.01:11057:128",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "1584789d-6e9a-4551-9ef6-6317976d2c09",
                1,
                5,
                null,
                0,
                "minecraft:wheat:0:128",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "ec3da15d-f7eb-4032-8357-bf57bb8a2ded",
                1,
                6,
                null,
                0,
                "Natura:barleyFood:3:128",
                "gtit:neko_coin",
                0,
                1,
                null,
                21600,
                -1,
                ""));

        // 标签页1 (猫猫币) — 多需求物品交易
        trades.add(
            createDefaultTrade(
                "aa9ba48b-fad0-4b04-9fa8-92ccf4780b0a",
                1,
                7,
                null,
                0,
                "minecraft:bone:0:64;minecraft:gunpowder:0:64;minecraft:rotten_flesh:0:64",
                "gtit:neko_coin",
                0,
                3,
                null,
                14400,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "88cd599d-9a36-49b4-878a-24f38644074b",
                1,
                8,
                null,
                0,
                "minecraft:blaze_rod:0:256",
                "gtit:neko_coin",
                0,
                8,
                null,
                14400,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "87e43fed-1cd2-43ad-a754-d2f99dc7eaa1",
                1,
                9,
                null,
                0,
                "OpenBlocks:filledbucket:0:4",
                "gtit:neko_coin",
                0,
                4,
                null,
                14400,
                -1,
                ""));

        // 标签页2 (闪烁猫猫币) 默认交易
        trades.add(
            createDefaultTrade(
                "63545a4e-28aa-4928-bf52-63ae039bf312",
                2,
                1,
                "neko",
                64,
                null,
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "7c0fa8ce-9288-4408-a5f0-7e05b1c485dd",
                2,
                2,
                null,
                0,
                "DraconicEvolution:dezilsMarshmallow:0:1",
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                3600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "f123df0a-5d35-4a1e-9ba5-21aff513e39d",
                2,
                3,
                null,
                0,
                "EMT:TaintedMjolnir:0:1",
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                3600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "b6f3f205-bf18-47be-9c44-e4c4d0a95127",
                2,
                4,
                null,
                0,
                "minecraft:nether_star:0:1",
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                3600,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "8ad43f0d-4ffa-4682-940a-cd7922613e53",
                2,
                5,
                null,
                0,
                "Thaumcraft:ItemLootBag:2:8;Thaumcraft:ItemLootBag:1:2;Thaumcraft:ItemLootBag:0:16",
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                3600,
                -1,
                ""));

        // 标签页4 (周期领取) 默认交易
        trades.add(
            createDefaultTrade(
                "27d89836-e791-44cd-b8d5-4db8dcc83df0",
                4,
                1,
                null,
                0,
                null,
                "gtit:neko_coin",
                0,
                4,
                null,
                43200,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "ae6f275f-94f0-44e1-bd94-7f9f6edc9b0b",
                4,
                2,
                null,
                0,
                null,
                "gtit:shimmering_neko_coin",
                0,
                1,
                null,
                79200,
                -1,
                ""));

        // 标签页4 (周期领取) — 战利品袋交易
        // bqQuestId 使用 base64 格式，直接从 BQ 任务文件名复制
        trades.add(
            createDefaultTrade(
                "55595119-1f35-49b7-84bb-d9f084877fb6",
                4,
                3,
                null,
                0,
                "gregtech:gt.metaitem.01:11032:1",
                "enhancedlootbags:lootbag",
                1,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAADw=="));
        trades.add(
            createDefaultTrade(
                "1942e1bb-b13b-4834-acd5-1b2744ed8ca5",
                4,
                4,
                null,
                0,
                "gregtech:gt.metaitem.01:11300:1",
                "enhancedlootbags:lootbag",
                2,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAALA=="));
        trades.add(
            createDefaultTrade(
                "6b1d203c-919c-496d-a823-1816917c045d",
                4,
                5,
                null,
                0,
                "gregtech:gt.metaitem.01:11305:1",
                "enhancedlootbags:lootbag",
                4,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAAWA=="));
        trades.add(
            createDefaultTrade(
                "e975c6c9-c8f0-4925-bafc-0249e146ae20",
                4,
                6,
                null,
                0,
                "gregtech:gt.metaitem.01:11019:1",
                "enhancedlootbags:lootbag",
                5,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAEfA=="));
        trades.add(
            createDefaultTrade(
                "fdba714d-ff93-4d8d-8801-dda17b2456ef",
                4,
                7,
                null,
                0,
                "gregtech:gt.metaitem.01:11306:1",
                "enhancedlootbags:lootbag",
                6,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAAoA=="));
        trades.add(
            createDefaultTrade(
                "988de282-d271-41d0-91ec-c46ae81c2b2d",
                4,
                8,
                null,
                0,
                "gregtech:gt.metaitem.01:11028:1",
                "enhancedlootbags:lootbag",
                7,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAAsA=="));
        trades.add(
            createDefaultTrade(
                "969b2359-f5a5-4311-a79d-f97074e5ac86",
                4,
                9,
                null,
                0,
                "gregtech:gt.metaitem.01:11316:1",
                "enhancedlootbags:lootbag",
                8,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAA1Q=="));
        trades.add(
            createDefaultTrade(
                "e3ac8621-6353-4598-8337-0f6be47394a8",
                4,
                10,
                null,
                0,
                "bartworks:gt.bwMetaGeneratedingot:88:1",
                "enhancedlootbags:lootbag",
                41,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAF1Q=="));
        trades.add(
            createDefaultTrade(
                "57f16b2b-1619-4337-b66a-b190d6a11e24",
                4,
                11,
                null,
                0,
                "gregtech:gt.metaitem.01:11084:1",
                "enhancedlootbags:lootbag",
                42,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAKMg=="));
        trades.add(
            createDefaultTrade(
                "f301d0c6-58fb-4f76-ae35-89404b4cd5e3",
                4,
                12,
                null,
                0,
                "gregtech:gt.metaitem.01:11083:1",
                "enhancedlootbags:lootbag",
                43,
                3,
                "CgAACQAEZW5jaAoAAAABAgACaWQAIwIAA2x2bAADAAA=",
                79200,
                -1,
                "AAAAAAAAAAAAAAAAAAAKNQ=="));

        // 标签页5 (基础) 默认交易
        trades.add(
            createDefaultTrade(
                "7bd36a81-5b1b-4bd5-9051-f35dd856d5eb",
                5,
                1,
                "neko",
                2,
                "minecraft:iron_ingot:0:128",
                "TConstruct:materials",
                43,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "8dc838ed-e4f3-4437-a8ca-dd0d0972f3b5",
                5,
                2,
                "neko",
                1,
                null,
                "minecraft:dye",
                15,
                128,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "7ba241dc-1a6f-431c-ac16-91997c652ffe",
                5,
                3,
                null,
                0,
                "minecraft:bread:0:1",
                "enhancedlootbags:lootbag",
                29,
                3,
                null,
                79200,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "960f1d6a-8941-4ca4-a4f8-6be3b3c39524",
                5,
                4,
                "neko",
                1,
                "minecraft:chest:0:64",
                "IronChest:BlockIronChest",
                9,
                8,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "d07cd29d-2105-49b1-a1d1-a16bca0ebe42",
                5,
                5,
                "shimmeringNeko",
                2,
                null,
                "DraconicEvolution:dezilsMarshmallow",
                0,
                1,
                null,
                0,
                -1,
                ""));
        trades.add(
            createDefaultTrade(
                "5ebd4131-6cbe-44dc-82c2-02e3e06bb636",
                5,
                6,
                "neko",
                8,
                null,
                "OpenBlocks:filledbucket",
                0,
                4,
                null,
                0,
                -1,
                ""));

        data.setTrades(trades);
        return data;
    }

    /**
     * 创建默认交易条目
     *
     * @param id           条目ID
     * @param tabId        标签页ID
     * @param orderId      顺序ID
     * @param currencyType 货币类型（null=无货币）
     * @param currencyAmt  货币数量
     * @param fromItemStr  需求物品（格式 "modid:item:meta:amount"，null=无需求物品）
     * @param toItem       产物物品注册名
     * @param toMeta       产物metadata
     * @param toAmount     产物数量
     * @param toNbtBase64  产物NBT Base64（null=无NBT）
     * @param cooldown     冷却时间
     * @param maxTrades    最大交易次数
     * @param bqQuestId    绑定任务ID
     */
    private static NekoTradeEntry createDefaultTrade(String id, int tabId, int orderId, String currencyType,
        int currencyAmt, String fromItemStr, String toItem, int toMeta, int toAmount, String toNbtBase64, int cooldown,
        int maxTrades, String bqQuestId) {
        NekoTradeEntry entry = new NekoTradeEntry();
        entry.setId(id);
        entry.setTabId(tabId);
        entry.setOrderId(orderId);
        if (currencyType != null) {
            entry.setCurrency(new NekoTradeEntry.NekoCurrencyCost(currencyType, currencyAmt));
        }
        if (fromItemStr != null) {
            List<NekoTradeEntry.ItemEntry> fromItems = new ArrayList<>();
            // 支持多 fromItems，用分号分隔：item1:meta1:amount1;item2:meta2:amount2
            String[] itemStrs = fromItemStr.split(";");
            for (String itemStr : itemStrs) {
                String[] parts = itemStr.split(":");
                String fromItemName = parts[0] + ":" + parts[1];
                int fromMeta = Integer.parseInt(parts[2]);
                int fromAmount = Integer.parseInt(parts[3]);
                fromItems.add(new NekoTradeEntry.ItemEntry(fromItemName, fromMeta, fromAmount));
            }
            entry.setFromItems(fromItems);
        }
        List<NekoTradeEntry.ItemEntry> toItems = new ArrayList<>();
        NekoTradeEntry.ItemEntry toEntry = new NekoTradeEntry.ItemEntry(toItem, toMeta, toAmount);
        if (toNbtBase64 != null) {
            toEntry.setNbtBase64(toNbtBase64);
        }
        toItems.add(toEntry);
        entry.setToItems(toItems);
        entry.setCooldown(cooldown);
        entry.setMaxTrades(maxTrades);
        entry.setBqQuestId(bqQuestId);
        return entry;
    }

    // --- 辅助方法 ---

    /**
     * E4a: 默认数据兜底分流——抑制生效时返回空数据（由内置组接管），
     * 否则返回旧 42 条默认。仅用于 load/init 的"无配置可用"分支，
     * 不影响 {@link #fromJson} 的客户端同步回退。
     */
    private static NekoTradeData suppressedFallback() {
        return defaultTradesSuppressed || !DefaultContentConfig.loadDefaultTradeGroups() ? new NekoTradeData()
            : getDefaultTrades();
    }

    /**
     * E4a: 置内置基础贸易组抑制标志（postInit 由 BundledTradeGroups 调用）
     */
    public static void setDefaultTradesSuppressed(boolean suppressed) {
        defaultTradesSuppressed = suppressed;
    }

    /**
     * E4a: 内置基础贸易组抑制标志是否生效
     */
    public static boolean isDefaultTradesSuppressed() {
        return defaultTradesSuppressed;
    }

    /**
     * 获取交易 tab 文件存放目录
     */
    private static Path getTradeDirPath() {
        return TradeConfigPaths.resolve(TRADES_DIR);
    }

    /**
     * 获取指定 tabId 的交易文件路径
     */
    private static Path getTabFilePath(int tabId) {
        return TradeConfigPaths.resolve(TradePresetLayout.tabPath(tabId));
    }

    /**
     * 检查交易目录是否已存在任意 tab 文件
     */
    private static boolean hasAnyTabFile() {
        Path dir = getTradeDirPath();
        if (!Files.exists(dir) || !Files.isDirectory(dir)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "tab_*.json")) {
            return stream.iterator()
                .hasNext();
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 从文件名解析 tabId（{@code tab_<id>.json}）
     *
     * @return 解析成功返回正整数；失败返回 -1
     */
    private static int parseTabIdFromFileName(String fileName) {
        if (fileName == null || !fileName.startsWith("tab_") || !fileName.endsWith(".json")) {
            return -1;
        }
        try {
            return Integer.parseInt(fileName.substring(4, fileName.length() - 5));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}

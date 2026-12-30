// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.crossmod.bq;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.world.WorldEvent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.Tags;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaokatzecore.api.bq.QuestDefinitionPreflight;
import com.miaokatze.miaokatzecore.api.bq.QuestPackPreflight;
import com.miaokatze.miaokatzecore.api.bq.QuestProgressRecovery;

import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api.utils.NBTConverter;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestInstance;
import betterquesting.questing.QuestLine;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.questing.QuestLineEntry;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * Inject only GTIT definitions after BQ and any other ServerStarting database reloads.
 * Restore progress only for reconstructed quests; a live quest is authoritative.
 * Commit the GTIT stamp after native BQ save, without broadcasting the whole book.
 */
public final class BqQuestInjector {

    private static final String ASSET_ROOT = "assets/gtit/bqquests/";
    private static final long QUEST_HIGH = 5139813699862659072L;
    private static final String STAMP_KEY = "gtit";

    /** 前排有序表（规范.md §6 条款 10，2026-09-07 拍板）：gtsr→gtswn→gtit 依序占据任务书前排槽位 */
    private static final long[] FRONT_ROW_LINE_HIGH = { 0x4754535200000000L, 0x4754574E00000000L, 0x4754495400000000L };

    private static final String STAMP_FILE_NAME = "gtit-injected.json";
    private static final int DEFINITION_REVISION = 3;

    private static ExpectedDefinitions pending;
    private static File pendingWorld;
    private static boolean verifierRegistered;

    private BqQuestInjector() {}

    public static void registerCommitVerifier() {
        if (verifierRegistered) return;
        MinecraftForge.EVENT_BUS.register(new CommitVerifier());
        verifierRegistered = true;
    }

    /** Runs after the native NORMAL-priority BQ save, which waits for its file writes. */
    public static final class CommitVerifier {

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void saved(WorldEvent.Save event) {
            if (!event.world.isRemote && event.world.provider.dimensionId == 0) verifyCommit();
        }
    }

    static void verifyCommit() {
        if (pending == null || pendingWorld == null || !pendingWorld.equals(BQ_Settings.curWorldDir)) return;
        File database = new File(pendingWorld, "QuestDatabase.json");
        try (Reader reader = Files.newBufferedReader(database.toPath(), StandardCharsets.UTF_8)) {
            NBTTagCompound disk = NBTConverter.JSONtoNBT_Object(
                new JsonParser().parse(reader)
                    .getAsJsonObject(),
                new NBTTagCompound(),
                true);
            if (!disk.hasKey("questDatabase", Constants.NBT.TAG_LIST)
                || !disk.hasKey("questLines", Constants.NBT.TAG_LIST)) {
                throw new IllegalStateException("Missing native BQ definitions");
            }
            NBTTagList liveQuests = QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
            NBTTagList liveLines = QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
            if (matchesDefinitions(disk, liveQuests, liveLines, pending)) {
                if (writeStamp()) pending = null;
            } else {
                SaveLoadHandler.INSTANCE.markDirty();
                GTInterestingThing.LOG.warn("[GTIT-BQ] 定义尚未落盘，下次保存继续核对");
            }
        } catch (Exception failure) {
            SaveLoadHandler.INSTANCE.markDirty();
            GTInterestingThing.LOG.warn("[GTIT-BQ] 无法回读世界任务定义，下次保存继续核对", failure);
        }
    }

    private static boolean matchesDefinitions(NBTTagCompound disk, NBTTagList liveQuests, NBTTagList liveLines,
        ExpectedDefinitions expected) {
        NBTConverter.UuidValueType quest = NBTConverter.UuidValueType.QUEST;
        NBTConverter.UuidValueType line = NBTConverter.UuidValueType.QUEST_LINE;
        Map<UUID, NBTTagCompound> quests = ownedDefinitions(liveQuests, quest);
        Map<UUID, NBTTagCompound> lines = ownedDefinitions(liveLines, line);
        return expected.quests.equals(quests.keySet()) && expected.lines.equals(lines.keySet())
            && quests.equals(ownedDefinitions((NBTTagList) disk.getTag("questDatabase"), quest))
            && lines.equals(ownedDefinitions((NBTTagList) disk.getTag("questLines"), line));
    }

    private static Map<UUID, NBTTagCompound> ownedDefinitions(NBTTagList tags, NBTConverter.UuidValueType type) {
        Map<UUID, NBTTagCompound> definitions = new HashMap<>();
        for (int i = 0; i < tags.tagCount(); i++) {
            NBTTagCompound tag = tags.getCompoundTagAt(i);
            UUID id = type.tryReadId(tag)
                .orElseThrow(() -> new IllegalStateException("Missing native BQ UUID"));
            if (id.getMostSignificantBits() == QUEST_HIGH && definitions.put(id, tag) != null) {
                throw new IllegalStateException("Duplicate native BQ definition: " + id);
            }
        }
        return definitions;
    }

    static void inject() {
        if (!BqCompat.isBqLoaded() || !Loader.isModLoaded("betterquesting")) {
            return;
        }
        if (BQ_Settings.curWorldDir == null) {
            GTInterestingThing.LOG.warn("[GTIT-BQ] curWorldDir 未就绪（BQ 世界装载未完成），跳过本次任务注入: {}", ASSET_ROOT);
            return;
        }
        pendingWorld = BQ_Settings.curWorldDir;
        pending = null;
        try {
            String indexResource = ASSET_ROOT + "index.json";
            JsonObject index = readJsonResource(indexResource);
            if (index == null) {
                // 资产尚未由内容编辑就位（或包未随版本发布）——info 级静默降级，不算错误
                GTInterestingThing.LOG.info("[GTIT-BQ] 未找到任务清单 {}，跳过任务注入", indexResource);
                return;
            }
            JsonArray lines = index.getAsJsonArray("questLines");
            if (lines == null) {
                GTInterestingThing.LOG.info("[GTIT-BQ] 任务清单缺少 questLines 数组，跳过任务注入: {}", indexResource);
                return;
            }
            // Missing/corrupt resources are not deletions. Validate the entire pack before replacing
            // any live definitions, pruning owned quests, or writing a successful version stamp.
            Map<String, NBTTagCompound> resources = prepareResources(lines, BqQuestInjector::readNbtResource);
            boolean refresh = isDefinitionRefreshNeeded();
            int questCount = 0;
            int refreshedCount = 0;
            int skippedCount = 0;
            Set<UUID> expected = new HashSet<>();
            Set<UUID> expectedLines = new HashSet<>();
            Set<UUID> recreatedOwnedQuests = new HashSet<>();
            for (int i = 0; i < lines.size(); i++) {
                int[] r = loadQuestLine(
                    lines.get(i)
                        .getAsJsonObject(),
                    refresh,
                    expected,
                    expectedLines,
                    resources,
                    recreatedOwnedQuests);
                questCount += r[0];
                refreshedCount += r[1];
                skippedCount += r[2];
            }
            int prunedCount = pruneDeletedQuests(expected);
            int prunedLineCount = pruneDeletedQuestLines(expectedLines);
            QuestProgressRecovery.Summary recovery = QuestProgressRecovery
                .restore(BQ_Settings.curWorldDir, recreatedOwnedQuests);
            GTInterestingThing.LOG.info("[BQ] Progress recovery: {}", recovery);
            int orderFixedCount = applyFrontRowOrdering();
            if (refresh) pending = new ExpectedDefinitions(expected, expectedLines);
            // 启动时不排队广播：迟到的全书定义包会清空单机共享任务库的进度。
            // 本机直接共享数据库，远程玩家由 BQ 原生登录同步接收定义与进度。
            SaveLoadHandler.INSTANCE.markDirty();
            GTInterestingThing.LOG.info(
                "[GTIT-BQ] 任务注入完成：{} 条任务线，{} 个新任务，{} 个定义刷新{}，{} 个已存在跳过，{} 个已删除任务清理，{} 条任务线清理，前排有序 {} 条 ({})",
                lines.size(),
                questCount,
                refreshedCount,
                refresh ? "（对齐版本 " + Tags.VERSION + "）" : "",
                skippedCount,
                prunedCount,
                prunedLineCount,
                orderFixedCount,
                ASSET_ROOT);
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[GTIT-BQ] 任务注入失败（不影响 GTIT 主功能）: " + ASSET_ROOT, t);
        }
    }

    static Map<String, NBTTagCompound> prepareResources(JsonArray lines, Function<String, NBTTagCompound> reader) {
        if (lines.size() == 0) throw new IllegalStateException("GTIT quest manifest must not be empty");
        // Pack ownership belongs to GTIT, while syntax and detached native parsing are shared.
        for (JsonElement element : lines) {
            JsonObject line = element.getAsJsonObject();
            requireOwned(new UUID(requireLong(line, "idHigh"), requireLong(line, "idLow")));
        }
        return QuestPackPreflight.prepareResources(lines, path -> {
            NBTTagCompound tag = reader.apply(path);
            if (tag != null) {
                if (tag.hasKey("questIDHigh")) requireOwned(requireId(tag, "questID"));
                if (tag.hasKey("questLineIDHigh")) requireOwned(requireId(tag, "questLineID"));
            }
            return tag;
        });
    }

    private static long requireLong(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()
            || !value.getAsJsonPrimitive()
                .isNumber()) {
            throw new IllegalStateException("Missing/non-numeric BQ manifest field: " + key);
        }
        // Gson getAsLong silently truncates fractional and overflowing numbers, changing identity.
        return new BigDecimal(value.getAsString()).longValueExact();
    }

    private static UUID requireId(NBTTagCompound tag, String prefix) {
        // BQ readId/getLong silently substitutes zero for absent or incorrectly typed fields.
        // Bundled BQ UUID assets use two long tags; do not turn corruption into a different quest.
        if (!tag.hasKey(prefix + "High", Constants.NBT.TAG_LONG)
            || !tag.hasKey(prefix + "Low", Constants.NBT.TAG_LONG)) {
            throw new IllegalStateException("Missing/invalid BQ identity: " + prefix);
        }
        return new UUID(tag.getLong(prefix + "High"), tag.getLong(prefix + "Low"));
    }

    private static void requireOwned(UUID id) {
        if (id.getMostSignificantBits() != QUEST_HIGH) {
            throw new IllegalStateException("BQ pack references a foreign definition: " + id);
        }
    }

    private static int[] loadQuestLine(JsonObject lineSpec, boolean refresh, Set<UUID> expected,
        Set<UUID> expectedLines, Map<String, NBTTagCompound> resources, Set<UUID> recreatedOwnedQuests) {
        UUID lineId = new UUID(
            lineSpec.get("idHigh")
                .getAsLong(),
            lineSpec.get("idLow")
                .getAsLong());
        int orderIndex = lineSpec.get("orderIndex")
            .getAsInt();
        expectedLines.add(lineId);

        IQuestLine line = QuestLineDatabase.INSTANCE.get(lineId);
        boolean lineCreated = false;
        if (line == null || refresh) {
            NBTTagCompound lineTag = resources.get(
                lineSpec.get("lineFile")
                    .getAsString());
            QuestLine desired = new QuestLine();
            desired.readFromNBT(lineTag);
            if (line == null) {
                line = desired;
                QuestLineDatabase.INSTANCE.put(lineId, line);
                lineCreated = true;
            } else {
                line.setProperty(NativeProps.NAME, desired.getProperty(NativeProps.NAME));
                line.setProperty(NativeProps.DESC, desired.getProperty(NativeProps.DESC));
            }
        }
        // setOrderIndex 幂等（仅重排 lineOrder 列表），无条件执行
        QuestLineDatabase.INSTANCE.setOrderIndex(lineId, orderIndex);

        int created = 0;
        int refreshed = 0;
        int skipped = 0;
        JsonArray entries = lineSpec.getAsJsonArray("entries");
        for (int i = 0; i < entries.size(); i++) {
            JsonObject entry = entries.get(i)
                .getAsJsonObject();
            NBTTagCompound questTag = resources.get(
                entry.get("questFile")
                    .getAsString());
            UUID questId = NBTConverter.UuidValueType.QUEST.readId(questTag);
            expected.add(questId);
            IQuest existing = QuestDatabase.INSTANCE.get(questId);
            if (existing == null) {
                IQuest quest = new QuestInstance();
                quest.readFromNBT(questTag);
                QuestDatabase.INSTANCE.put(questId, quest);
                recreatedOwnedQuests.add(questId);
                created++;
            } else if (refresh) {
                // 版本升级：重读定义（名称/描述/前置/奖励/任务整体替换），玩家进度按快照回填保留
                refreshDefinition(existing, questTag);
                refreshed++;
            } else {
                skipped++;
            }
            // 任务必须挂线（/bq_admin purge_hidden_quests 会清未挂线任务）：未挂才 put；
            // 已挂线且刷新中则用新条目整体替换（map 语义覆盖），同步编辑器坐标
            if (line.get(questId) == null) {
                NBTTagCompound entryTag = resources.get(
                    entry.get("entryFile")
                        .getAsString());
                line.put(questId, new QuestLineEntry(entryTag));
            } else if (refresh) {
                NBTTagCompound entryTag = resources.get(
                    entry.get("entryFile")
                        .getAsString());
                line.put(questId, new QuestLineEntry(entryTag));
            }
        }
        if (lineCreated || created > 0 || refreshed > 0) {
            GTInterestingThing.LOG.info(
                "[GTIT-BQ] 任务线 {} 装载：线新建={}，新任务={}，刷新定义={}，跳过={}",
                lineId,
                lineCreated,
                created,
                refreshed,
                skipped);
        }
        return new int[] { created, refreshed, skipped };
    }

    /**
     * 定义刷新（新任务覆盖老任务的核心步骤）：先快照进度，再重读定义，最后 merge 回填。
     * <p>
     * 完成状态与奖励领取标记整体保留在 completeUsers；子任务进度随快照回填，
     * 若新版定义的任务数量/顺序变化，超出部分的子任务细粒度进度被丢弃
     * （任务级完成与奖励领取不受影响）。
     */
    private static void refreshDefinition(IQuest quest, NBTTagCompound defTag) {
        NBTTagCompound progress = quest.writeProgressToNBT(new NBTTagCompound(), null);
        quest.readFromNBT(defTag);
        quest.readProgressFromNBT(progress, true);
    }

    /**
     * 剪枝（无条件执行，与版本戳无关）：任务数据库中 UUID high 等于该包常量、
     * 但不在本包 index.json 清单内的任务视为已删除——先摘线（从所有任务线移除条目）
     * 再移出任务数据库（进度文件残留无害，进度回放只更新库内任务）。
     * <p>
     * 与 GTSWN 范本的差异：GTSWN 为线内剪枝（只处理本线已挂条目），此处放宽为
     * 按 {@link #QUEST_HIGH} 的数据库级剪枝，可覆盖未挂线/挂错线的遗留任务。
     *
     * @return 本次剪枝删除的任务数
     */
    private static int pruneDeletedQuests(Set<UUID> expected) {
        List<UUID> stale = QuestDatabase.INSTANCE.orderedEntries()
            .map(Map.Entry::getKey)
            .filter(id -> id.getMostSignificantBits() == QUEST_HIGH && !expected.contains(id))
            .collect(Collectors.toList());
        for (UUID id : stale) {
            QuestLineDatabase.INSTANCE.removeQuest(id);
            QuestDatabase.INSTANCE.remove(id);
        }
        if (!stale.isEmpty()) {
            GTInterestingThing.LOG.info("[GTIT-BQ] 包 {} 清理已删除任务 {} 个: {}", STAMP_KEY, stale.size(), stale);
        }
        return stale.size();
    }

    /**
     * 清理属于该包但不在清单中的任务线本体。removeQuest 只摘条目不移线，
     * 因此需直接从任务线数据库移除，先收集再逐个 remove 避免并发修改。
     *
     * @return 本次剪枝删除的任务线数量
     */
    private static int pruneDeletedQuestLines(Set<UUID> expectedLines) {
        List<UUID> staleLines = QuestLineDatabase.INSTANCE.orderedEntries()
            .map(Map.Entry::getKey)
            .filter(id -> id.getMostSignificantBits() == QUEST_HIGH && !expectedLines.contains(id))
            .collect(Collectors.toList());
        for (UUID lineId : staleLines) {
            QuestLineDatabase.INSTANCE.remove(lineId);
        }
        if (!staleLines.isEmpty()) {
            GTInterestingThing.LOG.info("[GTIT-BQ] 包 {} 清理已删除任务线 {} 条: {}", STAMP_KEY, staleLines.size(), staleLines);
        }
        return staleLines.size();
    }

    /**
     * 前排有序规则（规范.md §6 条款 10）：按 gtsr→gtswn→gtit 的完整 UUID high（ASCII 标识左移 32 位）
     * 顺序，对库内存在（UUID high 位命中）的线依序 setOrderIndex(lineId, slot)（slot=存在线相对序位）。
     * setOrderIndex 幂等（remove+clamp 插入），与跨 mod 注入次序无关，最后执行者定最终序；
     * 禁用 setOrderedEntries（其首行整库 clear）。
     *
     * @return 本次执行 setOrderIndex 的线数
     */
    private static int applyFrontRowOrdering() {
        int applied = 0;
        // Chapter IDs share a pack namespace. Their low bits follow the chapter order in index.json.
        for (long high : FRONT_ROW_LINE_HIGH) {
            List<UUID> chapters = QuestLineDatabase.INSTANCE.keySet()
                .stream()
                .filter(id -> id.getMostSignificantBits() == high)
                .sorted()
                .collect(Collectors.toList());
            for (UUID chapter : chapters) {
                QuestLineDatabase.INSTANCE.setOrderIndex(chapter, applied++);
            }
        }
        if (applied > 0) {
            GTInterestingThing.LOG.info("[GTIT-BQ] 前排有序完成：依序 setOrderIndex {} 条（gtsr→gtswn→gtit）", applied);
        }
        return applied;
    }

    /** Historical string stamps lack a definition revision and require one refresh. */
    private static boolean isDefinitionRefreshNeeded() {
        JsonObject root = readStampFile();
        JsonElement stamp = root == null ? null : root.get(STAMP_KEY);
        if (stamp == null) return true;
        if (!stamp.isJsonObject()) return true;
        JsonObject gtit = stamp.getAsJsonObject();
        JsonElement revision = gtit.get("definitionRevision");
        return !currentVersion(gtit.get("version")) || revision == null
            || !revision.isJsonPrimitive()
            || !revision.getAsJsonPrimitive()
                .isNumber()
            || !Integer.toString(DEFINITION_REVISION)
                .equals(revision.getAsString());
    }

    private static boolean currentVersion(JsonElement version) {
        return version != null && version.isJsonPrimitive()
            && version.getAsJsonPrimitive()
                .isString()
            && Tags.VERSION.equals(version.getAsString());
    }

    /**
     * 读取世界侧版本戳文件（{@value #STAMP_FILE_NAME}），返回其 JSON 根对象；
     * 缺失或解析失败返回 null（调用方按需要刷新处理）。
     */
    private static JsonObject readStampFile() {
        File f = new File(BQ_Settings.curWorldDir, STAMP_FILE_NAME);
        if (!f.isFile()) {
            return null;
        }
        try (BufferedReader br = new BufferedReader(
            new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8),
            1024)) {
            return new JsonParser().parse(br)
                .getAsJsonObject();
        } catch (Exception e) {
            GTInterestingThing.LOG.warn("[GTIT-BQ] 版本戳读取失败，本次按需要刷新处理", e);
            return null;
        }
    }

    /** Preserve all keys outside GTIT, even if they are not recognized by this version. */
    private static boolean writeStamp() {
        File f = new File(pendingWorld, STAMP_FILE_NAME);
        try {
            JsonObject stamp = new JsonObject();
            stamp.addProperty("version", Tags.VERSION);
            stamp.addProperty("definitionRevision", DEFINITION_REVISION);
            BqStampFile.update(f, STAMP_KEY, stamp);
            return true;
        } catch (Exception e) {
            GTInterestingThing.LOG.warn("[GTIT-BQ] 版本戳写入失败（下次启动可能重复刷新一次定义）", e);
            return false;
        }
    }

    /**
     * 从 classloader 资源读 JSON 并转为 NBTTagCompound。
     * <p>
     * 与 BQ 官方装载同构：{@code NBTConverter.JSONtoNBT_Object(json, tag, format=true)}
     * （"键:类型ID" 后缀在此剥离）。dev（classes 目录）与 prod（jar）行为一致。
     *
     * @param path 资源路径（完整 classpath 路径）
     * @return NBT 化的定义，资源缺失或解析失败返回 null
     */
    private static NBTTagCompound readNbtResource(String path) {
        JsonObject json = readJsonResource(path);
        if (json == null) {
            return null;
        }
        validateResourceIds(json);
        return NBTConverter.JSONtoNBT_Object(json, new NBTTagCompound(), true);
    }

    static void validateResourceIds(JsonObject json) {
        QuestDefinitionPreflight.validateJsonIds(json);
    }

    /**
     * 从 classloader 资源读 JsonObject（Gson 用 MC 1.7.10 自带 com.google.gson，
     * 与 BQ JsonHelper.ReadFromFile 的解析方式对齐：UTF-8 + 32KB 缓冲）。
     *
     * @param path 资源路径
     * @return 解析结果，资源缺失或解析失败返回 null
     */
    private static JsonObject readJsonResource(String path) {
        InputStream is = BqQuestInjector.class.getClassLoader()
            .getResourceAsStream(path);
        if (is == null) {
            return null;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8), 32768)) {
            return new JsonParser().parse(br)
                .getAsJsonObject();
        } catch (Exception e) {
            GTInterestingThing.LOG.error("[GTIT-BQ] 资源 JSON 解析失败: {}", path, e);
            return null;
        }
    }

    private static final class ExpectedDefinitions {

        final Set<UUID> quests;
        final Set<UUID> lines;

        ExpectedDefinitions(Set<UUID> quests, Set<UUID> lines) {
            this.quests = quests;
            this.lines = lines;
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.reincarnation.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * 周目「许可字段」持久化仓库（混淆加密 + 原子写；v1.9.x D1 起仅承载跨存档字段）。
 * <p>
 * 文件路径固定为 {@code <minecraft dir>/} + {@link #RELATIVE_PATH}
 * （即 {@code config/gtit/reincarnation.dat}）。"config" 拼接只出现在
 * {@link #RELATIVE_PATH} 这一处常量；运行目录由构造参数
 * {@code baseDir}（Minecraft 运行目录）注入。
 * <p>
 * <b>v2 载荷切分（D1）</b>：每存档进度（15 列外壳/解锁标记/行数/寄存物品快照）已迁入
 * 每存档隔离的 {@code reincarnation/storage/ReincarnationWorldData}（overworld
 * MapStorage），本全局文件只留「许可字段」：
 * <ul>
 * <li>{@code uuid}：载荷归属玩家（防串档校验）；</li>
 * <li>{@code executedFingerprints}：已执行轮回的永久时间线指纹集合；</li>
 * <li>{@code mailbox}：<b>投胎信箱</b>（{@code items} + {@code grantInFlight} 幂等标记
 * + {@code delivered} 已交付前缀计数）。四语义：确认轮回推进 EXECUTED 的<b>同一事务</b>
 * （同一次原子写）写入物品快照（写）；发放路径经 {@link #load} 读出（读）；发放成功
 * （或按既有溢出落地）后才随 {@code claimGrant+save} 清空（成功清空）；发放未完成
 * （掉线/异常/崩溃）则保留（失败保留）。{@code grantInFlight} 在演出启动时置位、
 * 清信箱时复位——崩溃重进后发放幂等（已清空即不再发放，不复制）。
 * {@code delivered}（v2 可选字段，旧载荷缺省 0）承担<b>逐件发放</b>的续跑账本：信箱
 * 物品按前缀 [0, delivered) 视为已交付（演出中逐件发放的进度），掉线/崩溃重进从
 * delivered 续发剩余后缀，配合 {@link #markGrantDelivered} 单调推进保证
 * 「重复发放不复制、发放不丢账」；清信箱时随载荷整体复位。</li>
 * </ul>
 * <p>
 * 只允许 2.1.x 已预约的拆分事务由原存档完成，未结前不暴露信箱。识别出 v1 后，
 * 无预约、玩家不匹配或结构异常均拒绝使用和改写，不能当成新玩家。
 * <p>
 * 混淆级加密（<b>非安全级</b>）：AES/CBC/PKCS5Padding，密钥与 IV 以常量内置在
 * 发行 jar 中。目的仅是防止玩家直接手改明文 JSON（软混淆），<b>不构成机密性边界</b>。
 * 玩家间防串档依赖解密后的 UUID 校验。
 * <p>
 * 其余格式的最后仁慈路径：文件不存在、魔数不符、解密失败、
 * JSON 结构损坏、formatVersion 不识别、载荷 UUID 与请求不匹配——一律视同
 * "文件不存在"，返回全新空记录/null，不抛出、不阻塞玩家进入下一周目。
 * 核心包刻意零日志依赖（失败路径语义已定义），保证纯 JVM 无头测试可直跑。
 * <p>
 * 写入原子性：先写同目录临时文件 {@code reincarnation.dat.tmp}，再
 * {@code ATOMIC_MOVE} 替换旧文件（不支持则拒绝写入），进程崩溃不会留下
 * 半写状态损坏旧档。
 */
public final class ReincarnationStore {

    /** 相对 Minecraft 运行目录的固定存储路径（"config" 拼接唯一出现处） */
    public static final String RELATIVE_PATH = "config/gtit/reincarnation.dat";

    /**
     * 载荷格式版本（不识别即按最后仁慈路径兜底）。
     * v1 = 全字段混载（旧）；v2 = 仅许可字段（uuid/指纹/投胎信箱）。
     */
    static final int FORMAT_VERSION = 2;

    /** 仅识别尚未结算的历史预约 */
    static final int LEGACY_FORMAT_VERSION = 1;

    private static final String LEGACY_MIGRATION_OWNER = "migrationOwner";

    /** 文件魔数（"GTIR"）：快速识别本格式，不符即兜底 */
    private static final byte[] MAGIC = { 0x47, 0x54, 0x49, 0x52 };

    // 混淆级常量密钥/IV（各 16 字节 = AES-128）：非安全级，见类 javadoc
    private static final byte[] OBF_KEY = "gtit$r1ncarn@te!".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OBF_IV = "GTIT#re#cycle#24".getBytes(StandardCharsets.UTF_8);

    /** 存储文件（baseDir 注入后唯一落点） */
    private final File file;

    /** 已由旧版本写入全局许可、待原存档确认的进度。 */
    public static final class LegacyRecord {

        public final String worldId;
        public final int[] hullProgress;
        public final boolean[] unlockedColumns;
        public final int unlockedRows;
        public final List<ReincarnationCycle.ItemRef> depositedItems;

        LegacyRecord(String worldId, int[] hullProgress, boolean[] unlockedColumns, int unlockedRows,
            List<ReincarnationCycle.ItemRef> depositedItems) {
            this.worldId = worldId;
            this.hullProgress = hullProgress;
            this.unlockedColumns = unlockedColumns;
            this.unlockedRows = unlockedRows;
            this.depositedItems = depositedItems;
        }
    }

    public static final class RefusedReservation extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        public RefusedReservation(String message) {
            super(message);
        }
    }

    private static final class RecordView {

        final Set<String> fingerprints;
        final List<ReincarnationCycle.ItemRef> mailboxItems;
        final boolean grantInFlight;
        final int delivered;
        final LegacyRecord reserved;

        RecordView(Set<String> fingerprints, List<ReincarnationCycle.ItemRef> mailboxItems, boolean grantInFlight,
            int delivered, LegacyRecord reserved) {
            this.fingerprints = fingerprints;
            this.mailboxItems = mailboxItems;
            this.grantInFlight = grantInFlight;
            this.delivered = delivered;
            this.reserved = reserved;
        }
    }

    /**
     * @param baseDir Minecraft 运行目录（非 null）；实际文件为
     *                {@code new File(baseDir, RELATIVE_PATH)}
     */
    public ReincarnationStore(File baseDir) {
        if (baseDir == null) {
            throw new IllegalArgumentException("baseDir 不能为 null");
        }
        this.file = new File(baseDir, RELATIVE_PATH);
    }

    /** @return 存储文件落点（测试与运维检查用） */
    public File getFile() {
        return file;
    }

    // ==================== 读 ====================

    /** 只返回已完成拆分的许可；世界进度由调用方合并。 */
    public ReincarnationCycle load(String uuid) {
        ReincarnationCycle fresh = new ReincarnationCycle(uuid);
        RecordView view = readView(uuid);
        if (view == null) {
            return fresh;
        }
        if (view.reserved != null) {
            throw new RefusedReservation("Pending reincarnation receipt must be recovered by the original world");
        }
        return ReincarnationCycle.restore(
            uuid,
            view.mailboxItems.isEmpty() ? ReincarnationCycle.CycleState.IDLE : ReincarnationCycle.CycleState.EXECUTED,
            view.mailboxItems,
            new int[ReincarnationCycle.COLUMN_COUNT],
            new boolean[ReincarnationCycle.COLUMN_COUNT],
            ReincarnationCycle.MIN_UNLOCKED_ROWS,
            view.fingerprints);
    }

    /** @return 投胎信箱是否处于「发放已启动未完成」状态（无信箱/文件缺失/损坏一律 false） */
    public boolean isGrantInFlight(String uuid) {
        RecordView view = readView(uuid);
        return view != null && view.grantInFlight && !view.mailboxItems.isEmpty();
    }

    /**
     * @return 投胎信箱的逐件发放已交付前缀计数（信箱物品 {@code [0, delivered)} 已交付）。
     *         无信箱/文件缺失/损坏一律 0；计数可能超过信箱长度仅在载荷被手改时出现，
     *         调用方按 {@code min(delivered, size)} 收敛。
     */
    public int readGrantDelivered(String uuid) {
        RecordView view = readView(uuid);
        return view == null ? 0 : Math.max(0, view.delivered);
    }

    /**
     * 置投胎信箱「发放已启动未完成」幂等标记（幂等；重复置位安全）。
     * 无信箱/文件缺失/损坏时不产生任何副作用（失败不写口径）。
     */
    public void markGrantInFlight(String uuid) {
        RecordView view = readView(uuid);
        if (view == null || view.mailboxItems.isEmpty() || view.grantInFlight) {
            return;
        }
        writeLicense(uuid, view.fingerprints, view.mailboxItems, true, view.delivered);
    }

    /**
     * 单调推进逐件发放已交付前缀计数（逐件发放进度账本，持久化）。
     * <p>
     * 幂等 + 单调：仅当 {@code delivered} <b>严格大于</b>当前计数且信箱在场时才写盘
     * （回退值/等值重复推进一律无副作用，防演出重放或乱序调度把账本拨回）；
     * 计数超过信箱长度按长度封顶（前缀语义的自然上界）。
     * 无信箱/文件缺失/损坏时不产生任何副作用（失败不写口径）。
     */
    public void markGrantDelivered(String uuid, int delivered) {
        markGrantDelivered(uuid, delivered, false);
    }

    /**
     * Delivery acknowledgment: unlike the compatibility no-op mutation above, a
     * missing/unreadable mailbox cannot acknowledge an active inventory handoff.
     */
    public void checkpointGrantDelivered(String uuid, int delivered) {
        markGrantDelivered(uuid, delivered, true);
    }

    private void markGrantDelivered(String uuid, int delivered, boolean requireMailbox) {
        RecordView view = readView(uuid);
        if (view == null || view.mailboxItems.isEmpty()) {
            if (requireMailbox) {
                throw new IllegalStateException("Cannot acknowledge delivery without a readable mailbox");
            }
            return;
        }
        if (requireMailbox && (delivered < 0 || delivered > view.mailboxItems.size())) {
            throw new IllegalStateException("Delivery prefix is outside the active mailbox");
        }
        int clamped = Math.min(Math.max(0, delivered), view.mailboxItems.size());
        if (clamped <= view.delivered) {
            return;
        }
        writeLicense(uuid, view.fingerprints, view.mailboxItems, true, clamped);
    }

    /** 只读已有预约，不允许创建新预约。 */
    public LegacyRecord readLegacyV1(String uuid) {
        RecordView view = readView(uuid);
        return view == null ? null : view.reserved;
    }

    /** 接收存档的回执落盘后才可完成；写入前重新核对所有者。 */
    public void consumeLegacyV1(String uuid, String worldId) {
        RecordView view = readView(uuid);
        if (view == null || view.reserved == null || !view.reserved.worldId.equals(worldId)) {
            throw new RefusedReservation("Reincarnation reservation unavailable or owned by another world");
        }
        writeLicense(uuid, view.fingerprints, view.mailboxItems, false, 0, true);
    }

    // ==================== 写 ====================

    /**
     * 保存玩家周目许可字段（原子写：临时文件 + rename，见类 javadoc）。
     * <p>
     * 投胎信箱按模型状态收敛：EXECUTED（含非空待领取清单）写入信箱快照
     * （确认轮回推进 EXECUTED 的同一事务；已有 {@code grantInFlight} 幂等标记保留）；
     * 其余状态信箱为空 + 标记复位（claimGrant 后的成功清空）。
     *
     * @throws IllegalStateException 加密或磁盘写入失败（旧文件不受影响）
     */
    public void save(ReincarnationCycle cycle) {
        List<ReincarnationCycle.ItemRef> mailbox = new ArrayList<>();
        boolean grantInFlight = false;
        int delivered = 0;
        if (cycle.getCycleState() == ReincarnationCycle.CycleState.EXECUTED) {
            mailbox.addAll(cycle.getPendingItems());
            if (!mailbox.isEmpty()) {
                // 已在发放中的信箱保留幂等标记与逐件发放已交付账本（发放路径 markGrantInFlight /
                // markGrantDelivered 后的进度保存不丢标记、不回拨账本）
                RecordView view = readView(cycle.getUuid());
                grantInFlight = view != null && view.grantInFlight;
                delivered = view == null ? 0 : Math.max(0, view.delivered);
            }
        }
        writeLicense(cycle.getUuid(), cycle.getExecutedFingerprints(), mailbox, grantInFlight, delivered);
    }

    // ==================== JSON 载荷 ====================

    /** v2 许可载荷写盘（唯一写入口；原子 + 加密） */
    private void writeLicense(String uuid, Set<String> fingerprints, List<ReincarnationCycle.ItemRef> mailbox,
        boolean grantInFlight, int delivered) {
        writeLicense(uuid, fingerprints, mailbox, grantInFlight, delivered, false);
    }

    private void writeLicense(String uuid, Set<String> fingerprints, List<ReincarnationCycle.ItemRef> mailbox,
        boolean grantInFlight, int delivered, boolean completingMigration) {
        if (!completingMigration && readLegacyV1(uuid) != null) {
            throw new IllegalStateException("Recover reserved world progress before changing its license");
        }
        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", FORMAT_VERSION);
        root.addProperty("uuid", uuid);

        JsonArray fps = new JsonArray();
        for (String fingerprint : fingerprints) {
            fps.add(new JsonPrimitive(fingerprint));
        }
        root.add("executedFingerprints", fps);

        JsonObject box = new JsonObject();
        JsonArray items = new JsonArray();
        for (ReincarnationCycle.ItemRef item : mailbox) {
            JsonObject itemJson = new JsonObject();
            itemJson.addProperty("id", item.getId());
            itemJson.addProperty("meta", item.getMeta());
            items.add(itemJson);
        }
        box.add("items", items);
        box.addProperty("grantInFlight", grantInFlight);
        box.addProperty("delivered", Math.max(0, delivered));
        root.add("mailbox", box);

        writeEncrypted(
            root.toString()
                .getBytes(StandardCharsets.UTF_8));
    }

    private RecordView readView(String requestUuid) {
        byte[] fileBytes = readAllQuiet();
        if (fileBytes == null || !startsWith(fileBytes, MAGIC)) {
            return null;
        }
        byte[] plain;
        try {
            Cipher cipher = newObfuscationCipher(Cipher.DECRYPT_MODE);
            plain = cipher.doFinal(fileBytes, MAGIC.length, fileBytes.length - MAGIC.length);
        } catch (GeneralSecurityException e) {
            // 解密失败（密文被篡改/截断/非本格式）→ 最后仁慈路径
            return null;
        }
        return parsePayload(requestUuid, plain);
    }

    private static RecordView parsePayload(String requestUuid, byte[] plain) {
        boolean reservedFormat = false;
        try {
            JsonElement rootElement = new JsonParser().parse(new String(plain, StandardCharsets.UTF_8));
            if (!rootElement.isJsonObject()) {
                return null;
            }
            JsonObject root = rootElement.getAsJsonObject();
            JsonElement version = root.get("formatVersion");
            if (version == null || !version.isJsonPrimitive()) {
                return null;
            }
            int formatVersion = version.getAsInt();
            reservedFormat = formatVersion == LEGACY_FORMAT_VERSION;
            JsonElement payloadUuid = root.get("uuid");
            if (payloadUuid == null || !payloadUuid.isJsonPrimitive()
                || !uuidMatches(payloadUuid.getAsString(), requestUuid)) {
                if (reservedFormat) {
                    throw new RefusedReservation("Reincarnation reservation does not match player");
                }
                return null;
            }
            Set<String> fingerprints = readFingerprints(root.get("executedFingerprints"));
            if (formatVersion == FORMAT_VERSION) {
                JsonObject box = root.get("mailbox")
                    .getAsJsonObject();
                List<ReincarnationCycle.ItemRef> items = readPendingItems(box.get("items"));
                boolean inFlight = box.get("grantInFlight")
                    .getAsBoolean();
                // delivered 为逐件发放账本（可选字段）：旧 v2 载荷/手改缺失按 0，
                // 类型异常并入整体"结构不可信"仁慈路径，负值收敛为 0
                JsonElement deliveredElement = box.get("delivered");
                int delivered = deliveredElement == null || !deliveredElement.isJsonPrimitive() ? 0
                    : Math.max(0, deliveredElement.getAsInt());
                return new RecordView(fingerprints, items, inFlight, delivered, null);
            }
            if (reservedFormat) {
                String owner = root.has(LEGACY_MIGRATION_OWNER) ? root.get(LEGACY_MIGRATION_OWNER)
                    .getAsString() : "";
                if (owner.isEmpty() || !UUID.fromString(owner)
                    .toString()
                    .equals(owner)) {
                    throw new RefusedReservation("No valid 2.1.x reservation for legacy reincarnation data");
                }
                ReincarnationCycle.CycleState state = ReincarnationCycle.CycleState.valueOf(
                    root.get("cycleState")
                        .getAsString());
                List<ReincarnationCycle.ItemRef> pending = readPendingItems(root.get("pendingItems"));
                List<ReincarnationCycle.ItemRef> mailbox = state == ReincarnationCycle.CycleState.EXECUTED ? pending
                    : new ArrayList<ReincarnationCycle.ItemRef>();
                LegacyRecord reserved = new LegacyRecord(
                    owner,
                    readFixedLengthIntArray(root.get("hullProgress")),
                    readFixedLengthBooleanArray(root.get("unlockedColumns")),
                    root.get("unlockedRows")
                        .getAsInt(),
                    state == ReincarnationCycle.CycleState.DEPOSITED ? pending
                        : new ArrayList<ReincarnationCycle.ItemRef>());
                return new RecordView(fingerprints, mailbox, false, 0, reserved);
            }
            return null;
        } catch (RefusedReservation refused) {
            throw refused;
        } catch (RuntimeException e) {
            if (reservedFormat) {
                throw new RefusedReservation("Malformed legacy reincarnation reservation");
            }
            return null;
        }
    }

    private static List<ReincarnationCycle.ItemRef> readPendingItems(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("pendingItems 缺失或非数组");
        }
        List<ReincarnationCycle.ItemRef> items = new ArrayList<>();
        for (JsonElement itemElement : (JsonArray) element) {
            if (!itemElement.isJsonObject()) {
                throw new IllegalArgumentException("pendingItems 元素非对象");
            }
            JsonObject itemJson = itemElement.getAsJsonObject();
            JsonElement id = itemJson.get("id");
            JsonElement meta = itemJson.get("meta");
            if (id == null || !id.isJsonPrimitive() || meta == null || !meta.isJsonPrimitive()) {
                throw new IllegalArgumentException("pendingItems 元素字段缺失");
            }
            items.add(new ReincarnationCycle.ItemRef(id.getAsString(), meta.getAsInt()));
        }
        return items;
    }

    private static int[] readFixedLengthIntArray(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("hullProgress 缺失或非数组");
        }
        JsonArray array = (JsonArray) element;
        if (array.size() != ReincarnationCycle.COLUMN_COUNT) {
            throw new IllegalArgumentException("hullProgress 长度非法: " + array.size());
        }
        int[] values = new int[ReincarnationCycle.COLUMN_COUNT];
        for (int i = 0; i < array.size(); i++) {
            values[i] = array.get(i)
                .getAsInt();
        }
        return values;
    }

    private static boolean[] readFixedLengthBooleanArray(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("unlockedColumns 缺失或非数组");
        }
        JsonArray array = (JsonArray) element;
        if (array.size() != ReincarnationCycle.COLUMN_COUNT) {
            throw new IllegalArgumentException("unlockedColumns 长度非法: " + array.size());
        }
        boolean[] values = new boolean[ReincarnationCycle.COLUMN_COUNT];
        for (int i = 0; i < array.size(); i++) {
            values[i] = array.get(i)
                .getAsBoolean();
        }
        return values;
    }

    private static Set<String> readFingerprints(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("executedFingerprints 缺失或非数组");
        }
        Set<String> fingerprints = new HashSet<>();
        for (JsonElement fingerprint : (JsonArray) element) {
            fingerprints.add(fingerprint.getAsString());
        }
        return fingerprints;
    }

    // ==================== 加解密与文件工具 ====================

    private void writeEncrypted(byte[] json) {
        byte[] payload;
        try {
            Cipher cipher = newObfuscationCipher(Cipher.ENCRYPT_MODE);
            byte[] cipherText = cipher.doFinal(json);
            payload = new byte[MAGIC.length + cipherText.length];
            System.arraycopy(MAGIC, 0, payload, 0, MAGIC.length);
            System.arraycopy(cipherText, 0, payload, MAGIC.length, cipherText.length);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("周目记录加密失败", e);
        }
        try {
            ReincarnationAtomicFile.write(this.file.toPath(), payload);
        } catch (IOException e) {
            throw new IllegalStateException("周目记录写入失败: " + this.file, e);
        }
    }

    private static Cipher newObfuscationCipher(int opMode) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(opMode, new SecretKeySpec(OBF_KEY, "AES"), new IvParameterSpec(OBF_IV));
        return cipher;
    }

    private byte[] readAllQuiet() {
        try {
            return Files.readAllBytes(file.toPath());
        } catch (IOException e) {
            // 文件不存在/不可读 → 按文件不存在语义兜底
            return null;
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean uuidMatches(String payloadUuid, String requestUuid) {
        try {
            return UUID.fromString(payloadUuid)
                .toString()
                .equals(
                    UUID.fromString(requestUuid)
                        .toString());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}

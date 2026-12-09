// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable.Result;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.infinitycell.IInfinityCellItem;
import com.miaokatze.gtit.common.items.infinitycell.InfinityCellConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelDriver;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelSessions;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.common.items.pocket.mage.CoinGate;
import com.miaokatze.gtit.common.items.pocket.mage.CoinHolder;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalGate;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalSink;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCoinChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCrystalDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketEssenceTransmuteDriver;
import com.miaokatze.gtit.common.items.pocket.mage.PocketWandChargeDriver;
import com.miaokatze.gtit.common.items.pocket.mage.WandVisGate;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetDriver;
import com.miaokatze.gtit.common.machine.neko.NekoMusicEventHandler;
import com.miaokatze.gtit.common.machine.v2.VendingServerActions;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumBridgeApi;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.gui.pocket.NekoEssenceGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoMagnetGhostCell;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketContainer;
import com.miaokatze.gtit.gui.pocket.NekoPocketEssenceColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketFluidSlot;
import com.miaokatze.gtit.gui.pocket.NekoPocketLeftColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.gui.pocket.PocketGuiTextureContract;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;
import com.mojang.authlib.GameProfile;

import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.StorageChannel;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

public final class PocketGhostFlagsTest {

    private PocketGhostFlagsTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("ghost_attr_migration_truth_table", PocketGhostFlagsTest::ghostAttrMigrationTruthTable);
        cases.put("ghost_flag_request_grammar_and_rejects", PocketGhostFlagsTest::ghostFlagRequestGrammarAndRejects);
        cases.put("ghost_flag_empty_cell_enters_state_only", PocketGhostFlagsTest::ghostFlagEmptyCellEntersStateOnly);
        cases.put("ghost_flag_payload_from_server_truth", PocketGhostFlagsTest::ghostFlagPayloadFromServerTruth);
        cases.put("ghost_flags_persistence_pairwise", PocketGhostFlagsTest::ghostFlagsPersistencePairwise);
        cases.put("ghost_flags_blob_roundtrip", PocketGhostFlagsTest::ghostFlagsBlobRoundTrip);
        cases.put("ghost_badge_readouts_are_empty_when_not_applicable", PocketGhostFlagsTest::ghostBadgeReadoutsAreEmptyWhenNotApplicable);
        cases.put("ghost_flag_cross_region_key_rejected", PocketGhostFlagsTest::ghostFlagCrossRegionKeyRejected);
        cases.put("ghost_apply_flag_unchanged_guard_kept", PocketGhostFlagsTest::ghostApplyFlagUnchangedGuardKept);
        cases.put("ghost_client_flags_merge_survives_instance_swap", PocketGhostFlagsTest::ghostClientFlagsMergeSurvivesInstanceSwap);
        TestRunner.run(PocketGhostFlagsTest.class, cases);
    }

    // ================================================================= ★R97 S3 批（需求④：幽灵物品六连修）
    //
    // 六连修里 R1/R3/R4 的<b>本体</b>能在纯 JVM 里跑（PocketFilterConfig / PocketInventory 的数据面）；
    // R2/R5/R6 的运行时链（Container 钩子 / MUI2 同步管理器）零依赖套件构造不出 ⇒ 它们的判据落在
    // 「行为可跑的半边」（R5 记账就在 PocketInventory 实例上）+「源码机检的接线半边」
    // （detectAndSendChanges 覆写 / forceSyncSlot 消费 / SYNC_UPGRADE_ACTIVE 镜像接线），
    // 运行时观感（L 放入游标扣减 / 拒收无残留 / 堆叠预测档）挂检查表 §二十一。

    /**
     * ★★<b>R97 R1：ghost blob 换实例不得再抹掉客户端 attr/P 位表</b>（用户报④「L 锁定格放进那一种
     * 出幽灵物品」的正身）。双源场景：载荷来自 SYNC_GHOST blob、attr/P 来自 SYNC_GHOST_FLAGS 镜像，
     * 旧形状 {@code replaceFilters} 每换一次实例就把预测读的那份位表抹成 NONE ⇒ 服务端按 MEMORY 收、
     * 客户端按 NONE 预测拒 ⇒ 满栈幽灵游标（vanilla 救援被 MUI2 恒返 null 杀死，见 NekoPocketContainer
     * 的 R2 取证）。本用例钉：① 病灶正控（blob 本来就不带 attr）；② 并入后双格属性存活；
     * ③ 预测链（allowsPlayerPlacement）读到并入后的真值；④ 面板两条接线形状（applyGhostView 先并后换、
     * applyGhostFlagsView 同步推进预测那份）；⑤ R6 的升级位图镜像接线（同一批「客户端读侧换同步镜像」）。
     */
    private static void ghostClientFlagsMergeSurvivesInstanceSwap() {
        final PocketFilterConfig.Kind item = PocketFilterConfig.Kind.ITEM;
        // ---- ① 双源场景：服务端真值 = 2 条载荷声明 + 3 格属性（MEMORY 带载荷 / 纯 P / pending-L 无载荷）----
        final PocketFilterConfig truth = new PocketFilterConfig();
        SimpleAssert.that(truth.add(2, new PocketFilterConfig.ItemFilter(2, 2621, 0, "")), "第 2 格：MEMORY + 载荷");
        SimpleAssert.that(truth.add(5, new PocketFilterConfig.ItemFilter(5, 2622, 0, "")), "第 5 格：载荷 + 纯 P");
        truth.setAttr(item, 2, PocketConstants.GHOST_ATTR_MEMORY);
        truth.setUploadBlocked(item, 5, true);
        truth.setAttr(item, 7, PocketConstants.GHOST_ATTR_MEMORY);
        // 客户端 clientGhostFlags 镜像 = SYNC_GHOST_FLAGS 的解码结果（与 applyGhostFlagsView 同一条链）
        final PocketFilterConfig clientFlags = new PocketFilterConfig();
        SimpleAssert.eq(
            3,
            PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(truth), clientFlags),
            "镜像解码 3 条全落（R91-a 那对编解码的既有回归，本条只当前置）");
        // ---- ② 病灶正控 + 并入 ----
        final PocketFilterConfig parsed = NekoPocketPanel.parseGhostBlob(NekoPocketPanel.ghostBlobOf(truth));
        SimpleAssert.eq(2, parsed.size(), "blob 只带载荷（2 条），不产属性");
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_NONE,
            parsed.attrAt(item, 2),
            "★病灶正控：重建实例的位表为空（防恒真假绿——若 blob 哪天自带了 attr，本用例要红着重审）");
        SimpleAssert.eq(Boolean.FALSE, parsed.uploadBlockedAt(item, 5), "病灶正控（P 位同样不在 blob 里）");
        // R1 的并入本体：与 applyGhostView 同一对编解码函数（flagsBlobOf → applyFlagsBlob）
        PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(clientFlags), parsed);
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_MEMORY,
            parsed.attrAt(item, 2),
            "★并入后 MEMORY 存活（replaceFilters 换实例不再抹 attr）");
        SimpleAssert.that(parsed.uploadBlockedAt(item, 5), "★P 位存活（正交位一并并入）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, parsed.attrAt(item, 7), "★pending-L 格（无载荷）也存活");
        // ---- ③ 预测链读到并入后的真值：客户端 isItemValid 的 L 腿与服务端同判 ----
        SimpleAssert.that(
            parsed.allowsPlayerPlacement(item, 2, PocketFilterConfig.itemKey(2621, 0, "")),
            "★同键放置按 MEMORY 放行（预测与执法同源 ⇒ 不再「服务端收、客户端拒」）");
        SimpleAssert
            .that(!parsed.allowsPlayerPlacement(item, 2, PocketFilterConfig.itemKey(2622, 0, "")), "异键仍拒（L 只放那一种）");
        SimpleAssert.that(
            parsed.allowsPlayerPlacement(item, 7, PocketFilterConfig.itemKey(2621, 0, "")),
            "pending 格不限制（放第一件顺手定档的前置）");
        final PocketInventory mirror = PocketInventory.readFrom(null);
        mirror.replaceFilters(parsed);
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_MEMORY,
            mirror.filters()
                .attrAt(item, 2),
            "★replaceFilters 之后 filters().attrAt 仍在（客户端 isItemValid 预测读的就是这份）");
        // ---- ④ 接线形状：面板两条应用点都并入（blob 先并后换；属性包到时同步推进预测那份）----
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒ R1 的接线半边【未验】（★不是通过）");
            return;
        }
        final int view = methodStart(panel, "private void applyGhostView(String blob) {");
        SimpleAssert.that(view >= 0, "★按签名定位 applyGhostView");
        final int viewEnd = methodEnd(panel, view);
        final int mergeAt = firstCodeLineWith(panel, view, viewEnd, "applyFlagsBlob(");
        final int replaceAt = firstCodeLineWith(panel, view, viewEnd, "replaceFilters(");
        SimpleAssert
            .that(mergeAt >= 0 && replaceAt > mergeAt, "★applyGhostView 里位表并入必须排在 replaceFilters 之前（换实例前并入才不会被自己抹掉）");
        final int flagsView = methodStart(panel, "private void applyGhostFlagsView(String blob) {");
        SimpleAssert.that(flagsView >= 0, "★按签名定位 applyGhostFlagsView");
        SimpleAssert.eq(
            2,
            countRegionCode(panel, flagsView, methodEnd(panel, flagsView), "applyFlagsBlob("),
            "★属性镜像更新要写两处：clientGhostFlags 镜像本体 + 预测读的 inventory.filters()（先清后写 ⇒ 撤属性两头都掉）");
        // ---- ⑤ R6 接线形状：STACK 探针客户端读侧换 SYNC_UPGRADE_ACTIVE 镜像 ----
        SimpleAssert
            .that(countCodeLinesIn(panel, "SYNC_UPGRADE_ACTIVE") >= 2, "★R6：常量定义 + 注册点都在（pocket.upgrade.active）");
        final int ctor = methodStart(
            panel,
            "private NekoPocketPanel(PlayerInventoryGuiData data, PanelSyncManager syncManager, UISettings settings) {");
        SimpleAssert.eq(
            1,
            countRegionCode(panel, ctor, methodEnd(panel, ctor), "setClientStackMirror("),
            "★R6：客户端镜像注入恰 1 处（且不占 setUpgradeProbes 那个「恰 1」的单点口径）");
        final int stackRead = methodStart(panel, "public boolean storageStackUpgraded() {");
        SimpleAssert.that(
            regionContainsCode(panel, stackRead, methodEnd(panel, stackRead), "clientUpgradeActive("),
            "★R6：面板读口客户端腿走镜像（服务端腿仍 isActive 现读活载体）");
        final java.util.List<String> inventorySrc = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (inventorySrc != null) {
            // ★判据是「javadoc 点名」⇒ 用全文正则（javadoc 是注释行，countCodeLinesIn 会剥掉它）
            SimpleAssert.that(
                textMatches(inventorySrc, "SYNC_UPGRADE_ACTIVE"),
                "★R6：PocketInventory#storageStackUpgraded 的 javadoc 点名同步镜像（判据：客户端读侧走同步值）");
        }
    }

    // ================================================================== ★R91-C（S3）格子三属性与手势重排
    //
    // 十二条分别钉住：① attr 迁移真值表与越界收口 ② FLG 文法与全部拒绝面 ③ 空格只进状态、不带载荷
    // ④ 载荷取服务端真值（PayloadSource 注入）⑤ 位表持久化成对（旧形状消失 + 新形状在场）
    // ⑥ S2C 属性 blob 往返 ⑦ 角标"不适用即为空"（★本仓通则：javadoc 声称不绘制必须有此钉）
    // ⑧ NEI 拖拽四行分派表 ⑨ MEMORY 不产生任何 AE 拉取 ⑩ L 的入槽执法档位
    // ⑪ 三组格件 × 三手势逐个接线 ⑫ R91-e 的 shift 位真的传到。
    // 共同点：判定面纯 JVM 可达（PocketConstants / PocketFilterConfig / PocketGhostRequest /
    // PocketEssenceIntake 都是零依赖件）；三个 widget 与 NekoPocketPanel 不可在纯 JVM 构造
    // （私有构造器 + MUI2 宿主）⇒ 手势与接线半边一律走"源码机检 + 同一条扫描面的正控"，
    // 与 R91-B 段同形。★读不到仓库根一律打 [NOTE] 按【未验】处理，不算通过。

    /** ★R91-C：{@code FLG} 支"格内有物 ⇒ 按该物记录"的注入桩件（可记被问次数、可返回外来键、可抛）。 */
    private static final class RecordingPayloads implements PocketGhostRequest.PayloadSource {

        String key;
        int queries;
        boolean hostile;
        PocketFilterConfig.Kind lastKind;
        int lastSlot = PocketConstants.FILTER_SLOT_UNSET;

        RecordingPayloads(String key) {
            this.key = key;
        }

        @Override
        public String payloadKeyAt(PocketFilterConfig.Kind kind, int slotIndex) {
            queries++;
            lastKind = kind;
            lastSlot = slotIndex;
            if (hostile) {
                throw new IllegalStateException("模拟真实内容读取抛（注册表缺席 / 栈已被改）");
            }
            return key;
        }
    }

    /**
     * ★R91-⑤ 的属性迁移真值表 + attr 越界收口（★一格只可能有一个 attr；同格重复同手势 = 撤销）。
     * <p>
     * 期望值<b>逐格写死</b>，★不写成"再算一遍 nextAttr"的算式 —— 那等于用实现验实现，真值表被改错
     * 方向时两边一起错（本仓 R85"判据与实现同源即假绿"的同族）。越界入参必须先归一再迁移，
     * 否则伪造包能把一格推成第四种属性。
     */
    private static void ghostAttrMigrationTruthTable() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        final String gBind = PocketConstants.GHOST_FLAG_BIND;
        final String gMemory = PocketConstants.GHOST_FLAG_MEMORY;
        final String gBlock = PocketConstants.GHOST_FLAG_UPLOAD_BLOCK;
        // ---- ① normalizeGhostAttr：三档原样；越界（含负数、大数、边界外一格）一律回落 NONE ----
        SimpleAssert.eq(none, PocketConstants.normalizeGhostAttr(none), "NONE 原样");
        SimpleAssert.eq(bind, PocketConstants.normalizeGhostAttr(bind), "BIND 原样");
        SimpleAssert.eq(memory, PocketConstants.normalizeGhostAttr(memory), "MEMORY 原样");
        SimpleAssert.eq(2, memory, "★值域上界就是 MEMORY（动上界必须同时动这条与下面那条循环）");
        SimpleAssert.eq(memory, PocketConstants.GHOST_ATTR_MAX, "GHOST_ATTR_MAX 与最大合法档同值（单源，不留第二个 2）");
        for (int raw : new int[] { -1, -8, Integer.MIN_VALUE, 3, 4, 99, Integer.MAX_VALUE }) {
            SimpleAssert.eq(none, PocketConstants.normalizeGhostAttr(raw), "★越界必须回落 NONE（不钳到「最近的一档」）：" + raw);
        }
        // ---- ② nextAttr 的 3×2 全表（行 = 当前 attr，列 = 手势）----
        // 中键 B：NONE→BIND（挂上）/ BIND→NONE（★重复同手势 = 撤销）/ MEMORY→BIND（互斥换档，不是并存）
        SimpleAssert.eq(bind, PocketGhostRequest.nextAttr(none, gBind), "NONE + 中键 ⇒ BIND");
        SimpleAssert.eq(none, PocketGhostRequest.nextAttr(bind, gBind), "★BIND + 中键 ⇒ NONE（同格重复同手势 = 撤销）");
        SimpleAssert.eq(bind, PocketGhostRequest.nextAttr(memory, gBind), "★MEMORY + 中键 ⇒ BIND（互斥单值：换档）");
        // alt+左 M：NONE→MEMORY / BIND→MEMORY（★换档， attr 不会变成两个）/ MEMORY→NONE
        SimpleAssert.eq(memory, PocketGhostRequest.nextAttr(none, gMemory), "NONE + alt+左 ⇒ MEMORY");
        SimpleAssert.eq(memory, PocketGhostRequest.nextAttr(bind, gMemory), "★BIND + alt+左 ⇒ MEMORY（换档）");
        SimpleAssert.eq(none, PocketGhostRequest.nextAttr(memory, gMemory), "★MEMORY + alt+左 ⇒ NONE（撤销）");
        // ---- ③ ★attr 与 P 正交：P 手势永不改 attr，B/M 手势永不改 P ----
        for (int cur : new int[] { none, bind, memory }) {
            SimpleAssert.eq(cur, PocketGhostRequest.nextAttr(cur, gBlock), "★P 手势不改 attr（正交位）：" + cur);
            SimpleAssert.eq(cur, PocketGhostRequest.nextAttr(cur, "Z"), "不认得的手势 ⇒ 原值返回，★不猜：" + cur);
            SimpleAssert.eq(cur, PocketGhostRequest.nextAttr(cur, ""), "空手势 ⇒ 原值返回：" + cur);
            SimpleAssert.eq(cur, PocketGhostRequest.nextAttr(cur, null), "null 手势 ⇒ 原值返回：" + cur);
            // 越界入参先归一再迁移 ⇒ 一格不会被伪造包推成第四档
            SimpleAssert.eq(bind, PocketGhostRequest.nextAttr(7, gBind), "越界 7 先归一成 NONE 再挂 BIND");
            SimpleAssert.eq(bind, PocketGhostRequest.nextAttr(-3, gBind), "★负数先归一成 NONE ⇒ 中键挂上 BIND（不得停在负数档）");
            SimpleAssert.eq(memory, PocketGhostRequest.nextAttr(-3, gMemory), "负数归一后 alt+左 ⇒ MEMORY");
        }
        SimpleAssert.eq(
            memory,
            PocketGhostRequest.nextAttr(PocketConstants.GHOST_ATTR_MAX + 1, gMemory),
            "★越界 3 归一成 NONE ⇒ MEMORY 手势挂上 MEMORY（越界不得造出第四档，也不得被当成 MEMORY 而撤销）");
        // ---- ④ nextUploadBlocked：只有 P 翻转，且与 attr 无关 ----
        SimpleAssert.eq(Boolean.TRUE, PocketGhostRequest.nextUploadBlocked(false, gBlock), "off + alt+右 ⇒ on");
        SimpleAssert
            .eq(Boolean.FALSE, PocketGhostRequest.nextUploadBlocked(true, gBlock), "on + alt+右 ⇒ off（★翻转不是「只挂不撤」）");
        for (String gesture : new String[] { gBind, gMemory, "Z", "", null }) {
            SimpleAssert
                .eq(Boolean.TRUE, PocketGhostRequest.nextUploadBlocked(true, gesture), "非 P 手势保持原值 true：" + gesture);
            SimpleAssert
                .eq(Boolean.FALSE, PocketGhostRequest.nextUploadBlocked(false, gesture), "非 P 手势保持原值 false：" + gesture);
        }
        // ---- ⑤ 手势白名单（★伪造包在这一步被拒，applyFlag 用它）----
        SimpleAssert.that(PocketGhostRequest.isAttrGesture(gBind), "B 是 attr 手势");
        SimpleAssert.that(PocketGhostRequest.isAttrGesture(gMemory), "M 是 attr 手势");
        SimpleAssert.eq(Boolean.FALSE, PocketGhostRequest.isAttrGesture(gBlock), "★P 不是 attr 手势（否则它会顺手改 attr）");
        SimpleAssert.that(PocketGhostRequest.isKnownGesture(gBlock), "P 在文法白名单内");
        SimpleAssert.eq(Boolean.FALSE, PocketGhostRequest.isKnownGesture("Z"), "Z 不在白名单（伪造包）");
        SimpleAssert.eq(Boolean.FALSE, PocketGhostRequest.isKnownGesture("b"), "★大小写敏感：小写 b 不是 BIND（不得宽松匹配）");
        SimpleAssert.eq(Boolean.FALSE, PocketGhostRequest.isKnownGesture(null), "null 不在白名单");
        // ---- ⑥ 位表读写口：同值返 false（⇒ 调用方不写档、不刷虚化）、撤属性真的删条目 ----
        final PocketFilterConfig cfg = new PocketFilterConfig();
        SimpleAssert.that(cfg.hasNoFlags(), "新表一个属性都没有（⇒ 不落第四枚列表、blob 是空串）");
        SimpleAssert.eq(0, cfg.flagEntryCount(), "空表条目数 0");
        SimpleAssert.eq(none, cfg.attrAt(Kind.ITEM, 0), "★缺条目 = NONE（不是「未初始化」的第三种读数）");
        SimpleAssert.eq(Boolean.FALSE, cfg.uploadBlockedAt(Kind.ITEM, 0), "缺条目 = 不拦上传");
        SimpleAssert.that(cfg.setAttr(Kind.ITEM, 0, bind), "NONE→BIND 是改变 ⇒ true");
        SimpleAssert.eq(Boolean.FALSE, cfg.setAttr(Kind.ITEM, 0, bind), "★同值再挂 ⇒ false（同值即不写档的读口前提）");
        SimpleAssert.eq(bind, cfg.attrAt(Kind.ITEM, 0), "读回 BIND");
        SimpleAssert.that(cfg.setAttr(Kind.ITEM, 0, none), "撤属性 ⇒ true");
        SimpleAssert.eq(0, cfg.flagEntryCount(), "★撤完条目真的消失（remove 语义，不是留一条 NONE 占位）");
        SimpleAssert.eq(Boolean.FALSE, cfg.setAttr(Kind.ITEM, 0, none), "本来就没有属性 ⇒ false（★不得把「撤一个不存在的东西」报成改变）");
        SimpleAssert.that(cfg.setAttr(Kind.FLUID, 0, memory), "★同索引不同区域互不覆盖（中栏第 0 格 ≠ 流体第 0 列）");
        SimpleAssert.eq(none, cfg.attrAt(Kind.ITEM, 0), "★流体列的属性不渗进中栏第 0 格");
        SimpleAssert.eq(memory, cfg.attrAt(Kind.FLUID, 0), "流体第 0 列读回 MEMORY");
        SimpleAssert.eq(Boolean.FALSE, cfg.setAttr(null, 0, bind), "★null 区域 ⇒ 拒绝写入（返回 false，不炸）");
        SimpleAssert.eq(Boolean.FALSE, cfg.setAttr(Kind.ITEM, -1, bind), "负槽号 ⇒ 拒绝写入");
        SimpleAssert.eq(Boolean.FALSE, cfg.setUploadBlocked(null, 3, true), "★P 支同样拒 null");
        SimpleAssert.eq(Boolean.FALSE, cfg.setUploadBlocked(Kind.ESSENCE, -2, true), "★P 支同样拒负号");
        // ---- ⑦ 并集计数与插入序快照（★blob 的编码源）----
        cfg.setAttr(Kind.ITEM, 5, bind);
        cfg.setUploadBlocked(Kind.ITEM, 5, true);
        cfg.setUploadBlocked(Kind.ESSENCE, 7, true);
        SimpleAssert.eq(3, cfg.flagEntryCount(), "attr 与 P 的【并集】：同格两attr算一条 + 只有 P 的一格算一条");
        SimpleAssert.that(!cfg.hasNoFlags(), "挂了属性 ⇒ hasNoFlags 为假（★写档侧「只在真有条目时才挂列表」的前提）");
        final List<PocketFilterConfig.FlagRecord> records = cfg.flagRecords();
        SimpleAssert.eq(3, records.size(), "快照条数 = 并集条数");
        PocketFilterConfig.FlagRecord both = null;
        for (PocketFilterConfig.FlagRecord record : records) {
            if (record.kind == Kind.ITEM && record.slotIndex == 5) {
                both = record;
            }
        }
        SimpleAssert.that(both != null, "同时挂 attr 与 P 的那格必须在快照里");
        SimpleAssert.eq(bind, both.attr, "★一格两个属性（attr=BIND + P）是合法形状，快照不得丢任何一个");
        SimpleAssert.eq(Boolean.TRUE, both.uploadBlocked, "同上：P 也要读到");
        SimpleAssert
            .eq(none, new PocketFilterConfig.FlagRecord(Kind.ITEM, 1, 9, false).attr, "★值对象自己也归一越界 attr（blob/档两条路都过它）");
    }

    /**
     * ★R91-⑥ 的 C2S 文法与<b>全部</b>拒绝面。
     * <p>
     * 三条纪律各一半：① 式样（恰 4 段、区域字母、手势字母）；② 越界（负号与三区各自白名单上界）；
     * ③ ★段数本身就是判据 —— FLG 与 CAP 同为 4 段，因此 {@code split(…,4)} 一个字都不必改；
     * 这里同时钉"CAP 少一段也红"，防止有人为了放行 FLG 而放宽那条共享判据。
     */
    private static void ghostFlagRequestGrammarAndRejects() {
        final String gBind = PocketConstants.GHOST_FLAG_BIND;
        final String gMemory = PocketConstants.GHOST_FLAG_MEMORY;
        final String gBlock = PocketConstants.GHOST_FLAG_UPLOAD_BLOCK;
        // ---- ① 拼装式样：三区域字母 × 三手势，逐字符钉死 ----
        SimpleAssert.eq("FLG|5|I|B", PocketGhostRequest.flagRequest(5, Kind.ITEM, gBind), "中栏第 5 格挂 BIND 的字面式样");
        SimpleAssert.eq("FLG|0|F|M", PocketGhostRequest.flagRequest(0, Kind.FLUID, gMemory), "流体第 0 列挂 MEMORY");
        SimpleAssert.eq("FLG|71|E|P", PocketGhostRequest.flagRequest(71, Kind.ESSENCE, gBlock), "源质第 71 格翻 P");
        SimpleAssert
            .eq("FLG|-1|I|B", PocketGhostRequest.flagRequest(-1, Kind.ITEM, gBind), "★拼装口不校验槽号（校验在服务端一次做完 = 单点）");
        SimpleAssert.eq(
            4,
            PocketGhostRequest.flagRequest(5, Kind.ITEM, gBind)
                .split("\\|").length,
            "★恰 4 段（与 CAP 同形）");
        // ---- ② 三种合法手势都被服务端认下，且各自改到对的那一位 ----
        final PocketFilterConfig ok = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(3, Kind.ITEM, gBind), ok).outcome,
            "B 合法 ⇒ APPLIED");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, ok.attrAt(Kind.ITEM, 3), "B 落的是 attr");
        SimpleAssert.eq(Boolean.FALSE, ok.uploadBlockedAt(Kind.ITEM, 3), "★B 手势不得同时改 P");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(3, Kind.ITEM, gMemory), ok).outcome,
            "M 合法 ⇒ APPLIED");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, ok.attrAt(Kind.ITEM, 3), "M 换档成功（★互斥单值不是叠加）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(3, Kind.ITEM, gBlock), ok).outcome,
            "P 合法 ⇒ APPLIED");
        SimpleAssert.that(ok.uploadBlockedAt(Kind.ITEM, 3), "P 落的是正交位");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, ok.attrAt(Kind.ITEM, 3), "★P 手势不得动 attr（MEMORY 还在）");
        // ---- ③ 拒绝面穷举（★伪造包 / 半截包 / 越界 / 陌生字母一个都不许放行）----
        final PocketFilterConfig strict = new PocketFilterConfig();
        for (String bad : new String[] { "FLG|3|I", // 只有 3 段
            "FLG|3|I|B|X", // 5 段（第 5 段被 split(…,4) 并进手势位 ⇒ 手势不认得）
            "FLG|3|I|Z", // 陌生手势
            "FLG|3|I|b", // 小写手势
            "FLG|3|I|", // 空手势
            "FLG|3|I|1", // 手势位填数字
            "FLG|3|X|B", // 陌生区域字母
            "FLG|3|i|B", // 小写区域字母
            "FLG|3||B", // 缺区域字母
            "FLG||I|B", // 缺槽号
            "FLG|abc|I|B", // 槽号不是数字
            "FLG|207|I|B", // 中栏越界（上界 = 135 ⇒ 135 本身非法）
            "FLG|36|F|B", // 流体列越界
            "FLG|120|E|B", // 源质格越界
            "FLG|-1|I|B", // 负槽号
            "FLG", "FLG|", "", "ZZZ|3|I|B", "SET|3|i:1:0:|FLG|3|I|B" }) {
            SimpleAssert
                .eq(PocketGhostRequest.Outcome.REJECTED, PocketGhostRequest.apply(bad, strict).outcome, "★必须拒收：" + bad);
        }
        SimpleAssert
            .eq(PocketGhostRequest.Outcome.REJECTED, PocketGhostRequest.apply(null, strict).outcome, "null 包 ⇒ 拒");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("FLG|3|I|B", null).outcome,
            "★配置表为 null ⇒ 拒（不得 NPE）");
        SimpleAssert.eq(0, strict.flagEntryCount(), "★上面一整批被拒之后位表一个字都没写（拒收 = 零副作用）");
        // ---- ④ 段数判据是共享的：CAP 少一段也红（防"为放行 FLG 而放宽 split"）----
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CAP|3|I", strict).outcome,
            "★CAP 三段仍被拒 ⇒ 那条 split(…,4) 没有被为了 FLG 而放宽");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CAP|3|I|1600", strict).outcome,
            "CAP 四段但 cap 非整数 ⇒ 拒（★同一条槽位/cap 判据没被 FLG 顺带动坏）");
        // ---- ⑤ 同一格反复同一手势：撤销 → 再挂，两次都是 APPLIED（★不得 UNCHANGED 也不得 REJECTED）----
        final PocketFilterConfig loop = new PocketFilterConfig();
        final PocketGhostRequest.Decision first = PocketGhostRequest
            .apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gBind), loop);
        final PocketGhostRequest.Decision second = PocketGhostRequest
            .apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gBind), loop);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, first.outcome, "第一次挂 ⇒ APPLIED");
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, second.outcome, "★第二次（撤销）也是 APPLIED：撤销不是「没变化」");
        SimpleAssert.eq(Kind.ITEM, second.kind, "Decision 带回区域（面板据此刷那一格的虚化）");
        SimpleAssert.eq(9, second.slotIndex, "Decision 带回槽号");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, loop.attrAt(Kind.ITEM, 9), "两次之后回到 NONE");
        SimpleAssert.eq(0, loop.flagEntryCount(), "★撤干净 ⇒ 条目数为 0 ⇒ 写档侧回到旧形状（成对门禁的另一半）");
        // ---- ⑥ P 连按两次回到原值（★翻转不是"只挂不撤"的读数复述）----
        final PocketFilterConfig flip = new PocketFilterConfig();
        PocketGhostRequest.apply(PocketGhostRequest.flagRequest(2, Kind.FLUID, gBlock), flip);
        SimpleAssert.that(flip.uploadBlockedAt(Kind.FLUID, 2), "第一次 ⇒ on");
        PocketGhostRequest.apply(PocketGhostRequest.flagRequest(2, Kind.FLUID, gBlock), flip);
        SimpleAssert.eq(Boolean.FALSE, flip.uploadBlockedAt(Kind.FLUID, 2), "第二次 ⇒ off");
        SimpleAssert.eq(0, flip.flagEntryCount(), "★off 之后不留条目（否则 P 撤了还在写档）");
        // ---- ⑦ 三条 C2S 出口共用一条通道（★零新动作码、零新同步键的静态面）----
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒「FLG 复用 SYNC_GHOST_REQUEST」的接线半边【未验】（★不是通过）");
        } else {
            final int start = methodStart(
                panel,
                "boolean requestGhostFlag(PocketFilterConfig.Kind kind, int slotIndex, String gesture) {");
            SimpleAssert.that(start >= 0, "★面板必须有一条三组格件共用的属性请求出口");
            final int end = methodEnd(panel, start);
            SimpleAssert.that(
                regionContainsCode(panel, start, end, "sendGhostRequest(PocketGhostRequest.flagRequest("),
                "出口只发请求，★本地一个字节都不改");
            SimpleAssert.that(
                regionContainsCode(panel, start, end, "isAllowedSlotIndex("),
                "★越界槽号在客户端就早退（与三组格件的 slotIndex<0 早退同形）");
            SimpleAssert.eq(0, countRegionCode(panel, start, end, "setAttr("), "★客户端不得自己迁移 attr（第二处真相）");
        }
    }

    /**
     * ★★R91-b 的核心承诺：<b>空格也能进属性状态</b>，而且进状态时<b>不带任何载荷</b>。
     * <p>
     * 用户原话"没东西则进入这个状态，然后 NEI 再拖动时记录为对应的状态"——前半句就是这条：
     * 三条区域 × 两个 attr 手势各钉一遍（attr 进位表、载荷表零增长、遮罩在场）；后半句由
     * {@link #ghostDragDispatchByAttrFourRows()} 钉。★另钉 P 在空格上<b>不遮罩</b>（用户口径：
     * P 不携带内容，观感只是角标），以及旧三参形态（{@code payloads == null}）行为逐字不变。
     */
    private static void ghostFlagEmptyCellEntersStateOnly() {
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        // ---- ① 三区域 × 两手势：空格挂上去 ⇒ 位表多一条、载荷表一条都不多 ----
        for (Kind kind : new Kind[] { Kind.ITEM, Kind.FLUID, Kind.ESSENCE }) {
            for (int gesture = 0; gesture < 2; gesture++) {
                final String letter = gesture == 0 ? PocketConstants.GHOST_FLAG_BIND
                    : PocketConstants.GHOST_FLAG_MEMORY;
                final int expected = gesture == 0 ? bind : memory;
                final PocketFilterConfig cfg = new PocketFilterConfig();
                final RecordingPayloads payloads = new RecordingPayloads("");
                final PocketGhostRequest.Decision decision = PocketGhostRequest
                    .apply(PocketGhostRequest.flagRequest(4, kind, letter), cfg, null, payloads);
                SimpleAssert.eq(
                    PocketGhostRequest.Outcome.APPLIED,
                    decision.outcome,
                    "★空格也能进属性状态（" + kind + '/' + letter + "）");
                SimpleAssert.eq(expected, cfg.attrAt(kind, 4), "attr 落在「这一格」，区域不混（" + kind + "）");
                SimpleAssert.eq(null, cfg.at(kind, 4), "★载荷表一个字都不多（无载荷的声明在本仓表达不了 ⇒ 才要位表）");
                SimpleAssert.eq(0, cfg.size(), "★声明表条数仍是 0 ⇒ size() 不受属性影响（载荷表零增长）");
                SimpleAssert.eq(1, cfg.flagEntryCount(), "位表条目恰 1");
                SimpleAssert.eq(1, payloads.queries, "★只问一次载荷（一次手势一条请求，不是两条往返）");
                SimpleAssert.eq(kind, payloads.lastKind, "问的是「被点的那一格所在区域」");
                SimpleAssert.eq(4, payloads.lastSlot, "问的是「被点的那一格」");
                SimpleAssert.that(
                    PocketGhostRequest.drawsGhostMask(false, expected),
                    "★pending 态（格内空 + 有 attr）必须虚化，观感与已建档一致（" + kind + '/' + letter + "）");
                SimpleAssert.that(!cfg.uploadBlockedAt(kind, 4), "★attr 手势不得顺带挂 P（正交位）");
            }
        }
        // ---- ② 旧三参形态（payloads == null）⇒ 同样只进状态，★既有回归用例行为逐字不变 ----
        final PocketFilterConfig legacy = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(0, Kind.ITEM, PocketConstants.GHOST_FLAG_BIND),
                legacy,
                null).outcome,
            "三参形态：FLG 仍生效");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, legacy.attrAt(Kind.ITEM, 0), "attr 照落");
        SimpleAssert.eq(null, legacy.at(Kind.ITEM, 0), "★载荷照旧为空（三参与四参在「格内空」这一档同行为）");
        // ---- ③ ★P 在空格上只挂正交位：不挂 attr、【不遮罩】（用户口径原话）----
        final PocketFilterConfig onlyP = new PocketFilterConfig();
        final RecordingPayloads neverAsked = new RecordingPayloads("i:2621:0:");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(6, Kind.ITEM, PocketConstants.GHOST_FLAG_UPLOAD_BLOCK),
                onlyP,
                null,
                neverAsked).outcome,
            "alt+右 在空格上合法");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, onlyP.attrAt(Kind.ITEM, 6), "★P 不携带内容 ⇒ attr 仍是 NONE");
        SimpleAssert.that(onlyP.uploadBlockedAt(Kind.ITEM, 6), "P 位落了");
        SimpleAssert.eq(0, neverAsked.queries, "★P 支【不问】载荷（问了就是「alt+右 也建档」，与裁定相反）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketGhostRequest.drawsGhostMask(false, PocketConstants.GHOST_ATTR_NONE),
            "★只有 P 的格【不遮】（角标不是遮罩）");
        SimpleAssert
            .eq("", PocketGhostRequest.memoryBadgeText(onlyP.attrAt(Kind.ITEM, 6)), "★只有 P 的格不画蓝 L（attr 不适用 ⇒ 读空）");
        SimpleAssert
            .eq("P", PocketGhostRequest.uploadBlockBadgeText(onlyP.uploadBlockedAt(Kind.ITEM, 6)), "只有 P 的格画绿 P");
        // ---- ④ pending 态的载荷表形状必须与"根本没有这一格"同形（★旧档零污染）----
        final NBTTagCompound root = new NBTTagCompound();
        onlyP.writeTo(root);
        final NBTTagCompound domain = root.getCompoundTag(PocketConstants.FILTERS);
        SimpleAssert.eq(
            0,
            domain.getTagList(PocketConstants.FILTER_ITEMS, 10)
                .tagCount(),
            "★中栏载荷列表仍是空的（只挂了 P）");
        SimpleAssert.eq(
            1,
            domain.getTagList(PocketConstants.FILTER_FLAGS, 10)
                .tagCount(),
            "位表落了 1 条（只有 P）");
    }

    /**
     * ★R91-⑤"格内有物 ⇒ 按该物记录"的<b>载荷取服务端真值</b>。
     * <p>
     * 四条必须分开：① 有物时一次写全（attr + 载荷）；② 已有载荷的格<b>不再问</b>也<b>不覆盖</b>
     * （SET 的活儿 FLG 不抢）；③ 注入口给出解不出/不合法的键 ⇒ attr 照落、载荷停在 pending（★服务端不猜）；
     * ④ 源质格必须走<b>归属对账</b>（R90 E3 D3 那道门），绕开它就是"属性顺手写了一条不属于本格的声明"。
     * ★注入口抛异常也不许崩服务端（内容读取要碰 ItemStack 与注册表）。
     */
    private static void ghostFlagPayloadFromServerTruth() {
        final String gBind = PocketConstants.GHOST_FLAG_BIND;
        final String gMemory = PocketConstants.GHOST_FLAG_MEMORY;
        // ---- ① 有物 ⇒ 一次手势写全 ----
        final PocketFilterConfig cfg = new PocketFilterConfig();
        final String itemKey = PocketFilterConfig.itemKey(2621, 7, "AAA");
        final RecordingPayloads payloads = new RecordingPayloads(itemKey);
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gBind), cfg, null, payloads).outcome,
            "中键 = 建档（旧 alt+左 的语义迁到这里）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, cfg.attrAt(Kind.ITEM, 9), "attr 落了");
        SimpleAssert.that(cfg.at(Kind.ITEM, 9) != null, "★载荷也落了（用户原话「格内有物就按那个东西记」）");
        SimpleAssert.eq(
            itemKey,
            cfg.at(Kind.ITEM, 9)
                .key(),
            "落的是注入口给的那一条键，★不是客户端抄上来的");
        SimpleAssert.eq(1, payloads.queries, "问了一次");
        // ---- ② 已有载荷 ⇒ 不再问、不覆盖 ----
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest
                .apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gMemory), cfg, null, payloads).outcome,
            "同格再挂 MEMORY ⇒ 换档");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, cfg.attrAt(Kind.ITEM, 9), "换档成功");
        SimpleAssert.eq(
            itemKey,
            cfg.at(Kind.ITEM, 9)
                .key(),
            "★换档不动载荷");
        SimpleAssert.eq(1, payloads.queries, "★本格已有载荷 ⇒ 一次都不再问（不覆盖玩家调过的东西）");
        // ---- ③ 外来/解不出的键 ⇒ attr 照落，载荷停在 pending（★不猜）----
        for (String junk : new String[] { "", null, "junk", "z:1", "i", "e:essentia", "x:1:2:AAA", "i:1:2:3|4" }) {
            final PocketFilterConfig pending = new PocketFilterConfig();
            final PocketGhostRequest.Decision decision = PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(11, Kind.ITEM, gBind),
                pending,
                null,
                new RecordingPayloads(junk));
            SimpleAssert
                .eq(PocketGhostRequest.Outcome.APPLIED, decision.outcome, "★键解不出也不能把属性手势本身弄成 REJECTED（" + junk + "）");
            SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, pending.attrAt(Kind.ITEM, 11), "attr 落了（" + junk + "）");
            SimpleAssert.eq(null, pending.at(Kind.ITEM, 11), "★载荷不落成 ⇒ 等 NEI 拖拽落成（" + junk + "）");
        }
        // ---- ④ ★注入口抛异常 ⇒ 属性已落、载荷这一次不要它（不得崩）----
        final PocketFilterConfig boom = new PocketFilterConfig();
        final RecordingPayloads hostile = new RecordingPayloads(itemKey);
        hostile.hostile = true;
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(12, Kind.ITEM, gBind), boom, null, hostile).outcome,
            "★注入口抛 ⇒ 仍然 APPLIED（内容读取碰注册表，桩件与真实档都可能抛）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, boom.attrAt(Kind.ITEM, 12), "属性已经落了，不因抛异常回退");
        SimpleAssert.eq(null, boom.at(Kind.ITEM, 12), "载荷这一次不要它");
        // ---- ⑤ 撤属性 ⇒ 载荷随解绑一起撤（★留一条载荷就是玩家眼里"我没清掉的需求"）----
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest
                .apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gMemory), cfg, null, payloads).outcome,
            "MEMORY + alt+左 ⇒ 撤销 attr");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, cfg.attrAt(Kind.ITEM, 9), "attr 回 NONE");
        SimpleAssert.eq(null, cfg.at(Kind.ITEM, 9), "★载荷一起撤（回到「普通格」）");
        SimpleAssert.eq(0, cfg.flagEntryCount(), "位表清空 ⇒ 写档形状回到旧形状");
        // ---- ⑥ P 支【永不】碰 attr 也【永不】碰载荷 ----
        final PocketFilterConfig pOnly = new PocketFilterConfig();
        final RecordingPayloads pAsked = new RecordingPayloads(itemKey);
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.flagRequest(9, Kind.ITEM, gBind), pOnly, null, pAsked).outcome,
            "前置：先挂 BIND + 落载荷");
        SimpleAssert.that(pOnly.at(Kind.ITEM, 9) != null, "前置：载荷在场");
        final int queriesBefore = pAsked.queries;
        PocketGhostRequest.apply(
            PocketGhostRequest.flagRequest(9, Kind.ITEM, PocketConstants.GHOST_FLAG_UPLOAD_BLOCK),
            pOnly,
            null,
            pAsked);
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, pOnly.attrAt(Kind.ITEM, 9), "★P 不动 attr");
        SimpleAssert.eq(
            itemKey,
            pOnly.at(Kind.ITEM, 9)
                .key(),
            "★P 不动载荷");
        SimpleAssert.eq(queriesBefore, pAsked.queries, "★P 不问载荷");
        SimpleAssert.that(pOnly.uploadBlockedAt(Kind.ITEM, 9), "P 落了（一格两属性合法）");
        // ---- ⑦ ★流体支同源：读的是真 tank，不是声明样本 ----
        final PocketFilterConfig fluid = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(3, Kind.FLUID, gBind),
                fluid,
                null,
                new RecordingPayloads(PocketFilterConfig.fluidKey("lava"))).outcome,
            "流体列中键建档");
        SimpleAssert.that(fluid.at(Kind.FLUID, 3) instanceof PocketFilterConfig.FluidFilter, "落的是流体声明（★区域由键自己决定）");
        SimpleAssert.eq(
            PocketFilterConfig.fluidKey("lava"),
            fluid.at(Kind.FLUID, 3)
                .key(),
            "键逐字落地");
        // ---- ⑧ ★源质支必须走归属对账（R90 E3 D3 那道门，绕开就是第二处真相）----
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("aer", 8);
        final int cell = store.cellOf("aer");
        SimpleAssert.that(cell >= 0, "前置：桩件源质已占一格");
        final PocketFilterConfig wrongOwner = new PocketFilterConfig();
        final PocketGhostRequest.Decision mismatched = PocketGhostRequest.apply(
            PocketGhostRequest.flagRequest(cell, Kind.ESSENCE, gBind),
            wrongOwner,
            store,
            new RecordingPayloads(PocketFilterConfig.essenceKey("essentia", "ignis")));
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, mismatched.outcome, "★归属不符也不毁掉属性手势本身");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, wrongOwner.attrAt(Kind.ESSENCE, cell), "attr 落了");
        SimpleAssert.eq(null, wrongOwner.at(Kind.ESSENCE, cell), "★载荷被归属对账挡下（不是「ignis」这种不属于本格的声明）");
        SimpleAssert.eq(0, store.get("ignis"), "★也没因此给盘凭空造出一格 ignis 归属");
        final PocketFilterConfig rightOwner = new PocketFilterConfig();
        PocketGhostRequest.apply(
            PocketGhostRequest.flagRequest(cell, Kind.ESSENCE, gBind),
            rightOwner,
            store,
            new RecordingPayloads(PocketFilterConfig.essenceKey("essentia", "aer")));
        SimpleAssert.that(rightOwner.at(Kind.ESSENCE, cell) != null, "★同 tag ⇒ 属性 + 载荷一次写全");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, rightOwner.attrAt(Kind.ESSENCE, cell), "attr 同场");
        // ---- ⑨ ★生产读数口按区域分支（不读声明样本、不自造第二种键）----
        final java.util.List<String> handler = guiPocketSource("NekoPocketServerHandler.java");
        if (handler == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒「ghostPayloadAt 按区域读真值」的接线半边【未验】（★不是通过）");
        } else {
            final int start = methodStart(
                handler,
                "String ghostPayloadAt(PocketFilterConfig.Kind kind, int slotIndex) {");
            SimpleAssert.that(start >= 0, "★服务端必须有一条唯一的载荷读数口");
            final int end = methodEnd(handler, start);
            for (String region : new String[] { "case ITEM:", "case FLUID:", "case ESSENCE:" }) {
                SimpleAssert.that(regionContainsCode(handler, start, end, region), "读数口按区域分支：" + region);
            }
            SimpleAssert.that(
                regionContainsCode(handler, start, end, "contentKey("),
                "★中栏读 contentKey（与 NEI 拖入、ghost 搬空同一个键式样）");
            SimpleAssert.that(regionContainsCode(handler, start, end, "ownTankFluid("), "★流体读真 tank（★不是会被声明样本替换的显示值）");
            SimpleAssert.that(regionContainsCode(handler, start, end, "tagAtCell("), "★源质读本格【当前归属】（R86 扣到 0 当场腾格）");
            SimpleAssert.eq(0, countRegionCode(handler, start, end, "declaredSample"), "★不读声明样本造第二份真值");
            SimpleAssert.that(regionContainsCode(handler, start, end, "return \"\";"), "解不出 ⇒ 空串（停在 pending，★不是猜一个）");
        }
    }

    /**
     * ★R91-⑥ 位表持久化的<b>成对</b>门禁：旧形状消失 + 新形状在场，两半边都钉。
     * <p>
     * 只钉"新形状在场"会放过一种很坏的实现：<i>无条件</i>往 {@code FILTERS} 域挂第四枚列表 —— 那会让
     * 从没做过任何属性手势的旧档也长出一个新键，"旧档形状逐字节不变"这条承诺当场作废（cap 那一条
     * 纪律当年就是这么立的）。★所以半边 A 必须先证明"没属性 ⇒ 没有 flags 键"，再配一条正控证明
     * 这条判据不是恒真（同一判据喂给真挂了属性的档必须为 true）。
     */
    private static void ghostFlagsPersistencePairwise() {
        // ---- 半边 A：旧形状消失（★无属性 ⇒ 域里根本没有 flags 键）----
        final PocketFilterConfig bare = new PocketFilterConfig();
        final NBTTagCompound bareRoot = new NBTTagCompound();
        bare.writeTo(bareRoot);
        final NBTTagCompound bareDomain = bareRoot.getCompoundTag(PocketConstants.FILTERS);
        SimpleAssert.eq(
            Boolean.FALSE,
            bareDomain.hasKey(PocketConstants.FILTER_FLAGS),
            "★没挂任何属性 ⇒ FILTERS 域下不得出现 flags 列表（旧档形状逐字节不变）");
        // ---- 半边 B：正控（同一条判据在"真挂了属性"的档上必须为 true，否则 A 是空转）----
        final PocketFilterConfig flagged = new PocketFilterConfig();
        flagged.setAttr(Kind.ITEM, 7, PocketConstants.GHOST_ATTR_BIND);
        final NBTTagCompound flaggedRoot = new NBTTagCompound();
        flagged.writeTo(flaggedRoot);
        SimpleAssert.that(
            flaggedRoot.getCompoundTag(PocketConstants.FILTERS)
                .hasKey(PocketConstants.FILTER_FLAGS),
            "★正控：挂了属性就必须落列表（读到 false ⇒ 上面那条 A 是恒真假绿）");
        // ---- 半边 C：三区域三档往返逐格相等 + "只写非默认条目"的计数 ----
        final PocketFilterConfig mixed = new PocketFilterConfig();
        mixed.add(7, new PocketFilterConfig.ItemFilter(7, 2621, 7, "AAA"));
        mixed.add(3, new PocketFilterConfig.FluidFilter(3, "lava"));
        mixed.add(12, new PocketFilterConfig.EssenceFilter(12, "essentia", "aer"));
        mixed.setAttr(Kind.ITEM, 7, PocketConstants.GHOST_ATTR_BIND);
        mixed.setAttr(Kind.FLUID, 3, PocketConstants.GHOST_ATTR_MEMORY);
        mixed.setAttr(Kind.ESSENCE, 12, PocketConstants.GHOST_ATTR_MEMORY);
        mixed.setUploadBlocked(Kind.ESSENCE, 12, true);
        mixed.setUploadBlocked(Kind.ITEM, 40, true); // ★只有 P、没有 attr 的一格
        mixed.add(40, new PocketFilterConfig.ItemFilter(40, 2621, 0, ""));
        final NBTTagCompound mixedRoot = new NBTTagCompound();
        mixed.writeTo(mixedRoot);
        final PocketFilterConfig back = PocketFilterConfig.readFrom(mixedRoot);
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, back.attrAt(Kind.ITEM, 7), "中栏 BIND 往返");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, back.attrAt(Kind.FLUID, 3), "流体 MEMORY 往返");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, back.attrAt(Kind.ESSENCE, 12), "源质 MEMORY 往返");
        SimpleAssert.that(back.uploadBlockedAt(Kind.ESSENCE, 12), "同格的 P 与 attr 各自往返（★并集条目不得只留一半）");
        SimpleAssert.that(back.uploadBlockedAt(Kind.ITEM, 40), "只有 P 的一格往返");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, back.attrAt(Kind.ITEM, 40), "★只有 P 的一格不得被读成 attr=NONE 之外的东西");
        SimpleAssert.eq(Boolean.FALSE, back.uploadBlockedAt(Kind.ITEM, 7), "★attr 那一格没挂 P（不得互相传染）");
        SimpleAssert.eq(4, back.flagEntryCount(), "并集条目数 = 4（attr 三条 + 只有 P 一条）");
        SimpleAssert.that(back.at(Kind.ITEM, 7) != null && back.at(Kind.ESSENCE, 12) != null, "★载荷三列表一位不掉（第四枚列表不接管载荷）");
        // ---- 半边 D：条目形状"只写非默认"——只有 P 的条目里不得出现 attr 键，反之亦然 ----
        final NBTTagList written = mixedRoot.getCompoundTag(PocketConstants.FILTERS)
            .getTagList(PocketConstants.FILTER_FLAGS, 10);
        SimpleAssert.eq(4, written.tagCount(), "★恰 4 条（★不给 220 格各留一条 NONE 占位）");
        int attrKeys = 0;
        int blockKeys = 0;
        PocketFilterConfig.FlagRecord pOnlyEntry = null;
        for (int i = 0; i < written.tagCount(); i++) {
            final NBTTagCompound entry = written.getCompoundTagAt(i);
            if (entry.hasKey(PocketConstants.FILTER_ATTR)) {
                attrKeys++;
            }
            if (entry.hasKey(PocketConstants.FILTER_UPLOAD_BLOCK)) {
                blockKeys++;
            }
            if (entry.getString(PocketConstants.FILTER_FLAG_KIND)
                .equals(Kind.ITEM.name()) && entry.getInteger(PocketConstants.FILTER_SLOT) == 40) {
                pOnlyEntry = new PocketFilterConfig.FlagRecord(
                    Kind.ITEM,
                    40,
                    entry.getInteger(PocketConstants.FILTER_ATTR),
                    entry.getInteger(PocketConstants.FILTER_UPLOAD_BLOCK) != 0);
                SimpleAssert.eq(
                    Boolean.FALSE,
                    Boolean.valueOf(entry.hasKey(PocketConstants.FILTER_ATTR)),
                    "★只有 P 的条目不得写 attr=0（与 cap「只写非默认」同一条纪律）");
            }
        }
        SimpleAssert.eq(3, attrKeys, "attr 键恰 3 条（★默认值不落档）");
        SimpleAssert.eq(2, blockKeys, "P 键恰 2 条（★off 不落档）");
        SimpleAssert.that(pOnlyEntry != null, "★正控：只有 P 的那一条确实被逐条扫到了（读到 null ⇒ 上面的计数是空转）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, pOnlyEntry.attr, "默认值读档自然回落 NONE");
        // ---- 半边 E：旧档（根本没有 flags 键）⇒ 三个读口回落、载荷一条不少 ----
        final NBTTagCompound legacyRoot = new NBTTagCompound();
        final NBTTagCompound legacyDomain = new NBTTagCompound();
        final NBTTagList legacyItems = new NBTTagList();
        final NBTTagCompound legacyEntry = new NBTTagCompound();
        legacyEntry.setInteger(PocketConstants.FILTER_SLOT, 20);
        legacyEntry.setInteger(PocketConstants.FILTER_ITEM_ID, 2621);
        legacyEntry.setInteger(PocketConstants.FILTER_META, 0);
        legacyEntry.setString(PocketConstants.FILTER_NBT, "");
        legacyItems.appendTag(legacyEntry);
        legacyDomain.setTag(PocketConstants.FILTER_ITEMS, legacyItems);
        legacyRoot.setTag(PocketConstants.FILTERS, legacyDomain);
        final PocketFilterConfig legacyBack = PocketFilterConfig.readFrom(legacyRoot);
        SimpleAssert.that(legacyBack.hasNoFlags(), "★旧档 ⇒ 位表整张为空（attr/P 两个读口都回落）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, legacyBack.attrAt(Kind.ITEM, 20), "旧档那一格读 NONE（不是「未初始化」）");
        SimpleAssert.eq(Boolean.FALSE, legacyBack.uploadBlockedAt(Kind.ITEM, 20), "旧档那一格不拦上传");
        SimpleAssert.that(legacyBack.at(Kind.ITEM, 20) != null, "★旧档的载荷一条不掉（第四枚列表缺键不得波及三枚载荷列表）");
        // ---- 半边 F：越界/陌生条目丢弃 ⇒ 按"无属性"处理，★宁可少读也不臆造 ----
        final NBTTagCompound junkRoot = new NBTTagCompound();
        final NBTTagCompound junkDomain = new NBTTagCompound();
        final NBTTagList junkFlags = new NBTTagList();
        for (Object[] row : new Object[][] {
            { "ITEM", Integer.valueOf(999), Integer.valueOf(PocketConstants.GHOST_ATTR_BIND) },
            { "BOGUS", Integer.valueOf(0), Integer.valueOf(PocketConstants.GHOST_ATTR_MEMORY) },
            { "", Integer.valueOf(0), Integer.valueOf(PocketConstants.GHOST_ATTR_BIND) },
            { "FLUID", Integer.valueOf(36), Integer.valueOf(PocketConstants.GHOST_ATTR_MEMORY) },
            { "ESSENCE", Integer.valueOf(PocketConstants.GHOST_ESSENCE_SLOT_LIMIT),
                Integer.valueOf(PocketConstants.GHOST_ATTR_BIND) } }) {
            final NBTTagCompound junk = new NBTTagCompound();
            junk.setString(PocketConstants.FILTER_FLAG_KIND, (String) row[0]);
            junk.setInteger(PocketConstants.FILTER_SLOT, ((Integer) row[1]).intValue());
            junk.setInteger(PocketConstants.FILTER_ATTR, ((Integer) row[2]).intValue());
            junkFlags.appendTag(junk);
        }
        junkDomain.setTag(PocketConstants.FILTER_FLAGS, junkFlags);
        junkRoot.setTag(PocketConstants.FILTERS, junkDomain);
        final PocketFilterConfig junkBack = PocketFilterConfig.readFrom(junkRoot);
        SimpleAssert.eq(0, junkBack.flagEntryCount(), "★五条越界/陌生条目全丢（臆造成「有属性」会凭空拦掉玩家的上传与落位）");
        SimpleAssert.that(junkBack.hasNoFlags(), "同上 ⇒ 位表仍为空");
        // attr 值越界但区域与槽号合法 ⇒ 归一成 NONE，★不丢整条（P 那一半可能还在）
        final NBTTagCompound clampRoot = new NBTTagCompound();
        final NBTTagCompound clampDomain = new NBTTagCompound();
        final NBTTagList clampFlags = new NBTTagList();
        final NBTTagCompound clampEntry = new NBTTagCompound();
        clampEntry.setString(PocketConstants.FILTER_FLAG_KIND, Kind.ITEM.name());
        clampEntry.setInteger(PocketConstants.FILTER_SLOT, 3);
        clampEntry.setInteger(PocketConstants.FILTER_ATTR, 99);
        clampEntry.setInteger(PocketConstants.FILTER_UPLOAD_BLOCK, 1);
        clampFlags.appendTag(clampEntry);
        clampDomain.setTag(PocketConstants.FILTER_FLAGS, clampFlags);
        clampRoot.setTag(PocketConstants.FILTERS, clampDomain);
        final PocketFilterConfig clampBack = PocketFilterConfig.readFrom(clampRoot);
        SimpleAssert
            .eq(PocketConstants.GHOST_ATTR_NONE, clampBack.attrAt(Kind.ITEM, 3), "★attr 越界值读档归一成 NONE（不钳到最近的一档）");
        SimpleAssert.that(clampBack.uploadBlockedAt(Kind.ITEM, 3), "★同条的 P 仍生效（一条坏值不许连坐另一个位）");
        // ---- 半边 G：clear() 一并清位表（★换实例时不残留角标）----
        final PocketFilterConfig cleared = new PocketFilterConfig();
        cleared.setAttr(Kind.ITEM, 1, PocketConstants.GHOST_ATTR_MEMORY);
        cleared.setUploadBlocked(Kind.ITEM, 1, true);
        cleared.clear();
        SimpleAssert.that(cleared.hasNoFlags(), "★clear() 必须连位表一起清（载荷与属性是同一格的两半）");
        SimpleAssert.eq(0, cleared.flagEntryCount(), "同上 ⇒ 条目 0");
        // ---- 半边 H：clearFlags() 只清位表，★一个字节都不碰载荷（两根通道各写各的半）----
        final PocketFilterConfig onlyFlagClear = new PocketFilterConfig();
        onlyFlagClear.add(7, new PocketFilterConfig.ItemFilter(7, 2621, 7, "AAA"));
        onlyFlagClear.setAttr(Kind.ITEM, 7, PocketConstants.GHOST_ATTR_BIND);
        onlyFlagClear.setUploadBlocked(Kind.FLUID, 2, true);
        onlyFlagClear.clearFlags();
        SimpleAssert.that(onlyFlagClear.hasNoFlags(), "位表清干净（★被服务端撤掉的属性必须真的从镜像上消失）");
        SimpleAssert.that(onlyFlagClear.at(Kind.ITEM, 7) != null, "★载荷一个字都不动（那是 SYNC_GHOST 那根通道的东西）");
        // ---- 半边 I：单源 accessor 的负控 —— attr 【不得】从载荷表派生（R91-b 明文）----
        final PocketFilterConfig derived = new PocketFilterConfig();
        derived.add(7, new PocketFilterConfig.ItemFilter(7, 2621, 7, "AAA"));
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_NONE,
            derived.attrAt(Kind.ITEM, 7),
            "★有载荷 ≠ 有属性（旧档的隐式 BIND 由 pullsFromCell 那一条保住，attr 读数仍是 NONE）");
        SimpleAssert.eq(Boolean.FALSE, derived.uploadBlockedAt(Kind.ITEM, 7), "★同上：有载荷不等于拦上传");
        SimpleAssert.that(derived.pullsFromCell(Kind.ITEM, 7), "★但抽取照旧发生（需求 4 不回退，见 ghostMemoryNeverPullsOthersDo）");
    }

    /**
     * ★R91-a/⑥：属性层的 S2C blob 往返（★独立的一根串，走面板新加的 {@code StringSyncValue}）。
     * <p>
     * 三条都要钉住：① 编解码互逆（含 attr 与 P 两个位）；② 解不出的记录<b>整条丢弃</b>、不炸面板，
     * 且 attr 越界值在解码侧同样归一（与读档侧同一条 {@code normalizeGhostAttr}）；
     * ③ ★解码<b>先清后写</b>且<b>一个字节都不写进载荷表</b> —— 这就是 R91-a"不把属性层焊回 ghost blob
     * 编解码"的兑现点：两根通道各自只写自己那半。
     */
    private static void ghostFlagsBlobRoundTrip() {
        // ---- ① 空表 ⇒ 空串（★不得写出"每格一条 NONE"的占位形状）----
        SimpleAssert.eq("", PocketGhostRequest.flagsBlobOf(new PocketFilterConfig()), "无属性 ⇒ 空串");
        SimpleAssert.eq("", PocketGhostRequest.flagsBlobOf(null), "★null 表 ⇒ 空串（不得 NPE）");
        // ---- ② 编解码互逆（三区域 × attr × P 的四种组合）----
        final PocketFilterConfig src = new PocketFilterConfig();
        src.setAttr(Kind.ITEM, 0, PocketConstants.GHOST_ATTR_BIND);
        src.setAttr(Kind.FLUID, 17, PocketConstants.GHOST_ATTR_MEMORY);
        src.setAttr(Kind.ESSENCE, 12, PocketConstants.GHOST_ATTR_MEMORY);
        src.setUploadBlocked(Kind.ESSENCE, 12, true);
        src.setUploadBlocked(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1, true);
        final String blob = PocketGhostRequest.flagsBlobOf(src);
        SimpleAssert.that(!blob.isEmpty(), "正控：挂了属性就必须编出东西（读到空串 ⇒ 下面那批断言全是空转）");
        SimpleAssert.eq(4, blob.split(";").length, "★并集 4 条记录（attr 三条，其中一格同挂 P；只有 P 的一条另算）");
        final PocketFilterConfig dst = new PocketFilterConfig();
        SimpleAssert.eq(4, PocketGhostRequest.applyFlagsBlob(blob, dst), "解码条数 = 编码条数");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, dst.attrAt(Kind.ITEM, 0), "中栏首格往返（★索引 0 是合法值，不得被「未设置」哨兵吃掉）");
        SimpleAssert
            .eq(PocketConstants.GHOST_ATTR_MEMORY, dst.attrAt(Kind.FLUID, 17), "★流体末列往返（上界 = FLUID_TANK_TOTAL = 18）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, dst.attrAt(Kind.ESSENCE, 12), "源质 attr 往返");
        SimpleAssert.that(dst.uploadBlockedAt(Kind.ESSENCE, 12), "★同格两属性都过（并集条目不得只带一半）");
        SimpleAssert.that(dst.uploadBlockedAt(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1), "中栏末格只有 P 也过");
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_NONE,
            dst.attrAt(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1),
            "★只有 P ⇒ attr 落 NONE（不是「没读到」的第三种读数）");
        SimpleAssert.eq(src.flagEntryCount(), dst.flagEntryCount(), "并集条数逐位相等");
        SimpleAssert.eq(0, dst.size(), "★一个字节都不写进载荷表（两根通道各写各的半 = R91-a 的兑现点）");
        // ---- ③ 载荷表在属性解码前后逐字不变（★同一条 src/dst 的成对复述）----
        final PocketFilterConfig withPayload = new PocketFilterConfig();
        withPayload.add(0, new PocketFilterConfig.ItemFilter(0, 2621, 7, "AAA"));
        withPayload.add(17, new PocketFilterConfig.FluidFilter(17, "lava"));
        final int sizeBefore = withPayload.size();
        PocketGhostRequest.applyFlagsBlob(blob, withPayload);
        SimpleAssert.eq(sizeBefore, withPayload.size(), "★解码不增删载荷条目");
        SimpleAssert.eq(
            PocketFilterConfig.itemKey(2621, 7, "AAA"),
            withPayload.at(Kind.ITEM, 0)
                .key(),
            "载荷键逐字不变");
        // ---- ④ 先清后写：第二条 blob 里没有的格必须真的掉下来（★撤属性不得只活服务端）----
        final PocketFilterConfig mirror = new PocketFilterConfig();
        PocketGhostRequest.applyFlagsBlob(blob, mirror);
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, mirror.attrAt(Kind.ITEM, 0), "前置：第一次覆盖写了");
        final PocketFilterConfig shrunk = new PocketFilterConfig();
        shrunk.setAttr(Kind.ESSENCE, 5, PocketConstants.GHOST_ATTR_MEMORY);
        PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(shrunk), mirror);
        SimpleAssert
            .eq(PocketConstants.GHOST_ATTR_NONE, mirror.attrAt(Kind.ITEM, 0), "★第二次覆盖必须先把镜像清干净（否则撤掉的属性永远留在客户端角标上）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, mirror.attrAt(Kind.FLUID, 17), "同上");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, mirror.attrAt(Kind.ESSENCE, 5), "★新 blob 里那条写了");
        PocketGhostRequest.applyFlagsBlob("", mirror);
        SimpleAssert.that(mirror.hasNoFlags(), "★空串 ⇒ 清空（服务端一个属性都没挂时客户端不得留旧角标）");
        SimpleAssert.eq(
            Boolean.FALSE,
            mirror.uploadBlockedAt(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1),
            "★P 也一样落回");
        // ---- ⑤ 脏记录整条丢弃、不炸面板（★"外来/陈旧串不许成为崩溃源"，与 parseGhostBlob 同口径）----
        final PocketFilterConfig junky = new PocketFilterConfig();
        junky.add(9, new PocketFilterConfig.ItemFilter(9, 2621, 0, ""));
        final String junkBlob = "I,0,1,0;I,0;X,0,1,0;I,999,1,0;I,0,zz,0;I,0,1,0,9;F,36,2,1;,;E,0,9,1;I,1,2,2;I,2,-4,0";
        final int applied = PocketGhostRequest.applyFlagsBlob(junkBlob, junky);
        SimpleAssert.eq(4, applied, "★十一条里只有 4 条合法（I,0,1,0 / E,0,9,1 / I,1,2,2 / I,2,-4,0）读到 " + applied);
        SimpleAssert.eq(3, junky.flagEntryCount(), "★合法 4 条里有一条两个位都是默认（I,2,-4,0）⇒ 并集条目 3（不得留空条目占位）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, junky.attrAt(Kind.ITEM, 0), "合法那条落了");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, junky.attrAt(Kind.ITEM, 1), "I,1,2,2 合法（MEMORY + P）");
        SimpleAssert.that(junky.uploadBlockedAt(Kind.ESSENCE, 0), "★attr 越界那条：attr 归一为 NONE，但 P 仍生效（一条坏值不连坐另一个位）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, junky.attrAt(Kind.ESSENCE, 0), "同上：attr 读 NONE");
        SimpleAssert.eq(Boolean.FALSE, junky.uploadBlockedAt(Kind.ITEM, 2), "★负 attr 那行（I,2,-4,0）⇒ P 也是 0 ⇒ 两个位都回落");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, junky.attrAt(Kind.ITEM, 2), "同上 attr");
        SimpleAssert.that(junky.at(Kind.ITEM, 9) != null, "★载荷表在这整批脏数据下分毫未动（★不炸、不清、不臆造）");
        SimpleAssert.eq(1, junky.size(), "载荷条数仍是 1");
        SimpleAssert.eq(0, PocketGhostRequest.applyFlagsBlob("I,0,1,0", null), "★目标表为 null ⇒ 返 0（不得 NPE）");
        // ---- ⑥ ★blob 里不得出现第四枚列表没有的段数/字段（防"顺手扩段"把 blob 焊回 ghost 编解码）----
        for (String record : blob.split(";")) {
            SimpleAssert.eq(4, record.split(",").length, "每格恰 4 字段（区域,槽号,attr,P）：" + record);
            SimpleAssert.that(!record.contains("|"), "★属性串不得含 ghost 请求的分隔符（两根通道互不解析）");
        }
        // ---- ⑦ 长度上界：最坏情况也远小于 blob 预算（★所以本串【不需要】预算回退逻辑）----
        final PocketFilterConfig worst = new PocketFilterConfig();
        for (int i = 0; i < PocketConstants.GHOST_ITEM_SLOT_LIMIT; i++) {
            worst.setAttr(Kind.ITEM, i, PocketConstants.GHOST_ATTR_MEMORY);
            worst.setUploadBlocked(Kind.ITEM, i, true);
        }
        for (int i = 0; i < PocketConstants.GHOST_FLUID_SLOT_LIMIT; i++) {
            worst.setAttr(Kind.FLUID, i, PocketConstants.GHOST_ATTR_MEMORY);
            worst.setUploadBlocked(Kind.FLUID, i, true);
        }
        for (int i = 0; i < PocketConstants.ESSENCE_DISPLAY_GRID; i++) {
            worst.setAttr(Kind.ESSENCE, i, PocketConstants.GHOST_ATTR_MEMORY);
            worst.setUploadBlocked(Kind.ESSENCE, i, true);
        }
        final String worstBlob = PocketGhostRequest.flagsBlobOf(worst);
        SimpleAssert.that(
            worstBlob.length() < PocketConstants.GHOST_BLOB_MAX_CHARS,
            "★全仓每格都挂两个属性时的长度（" + worstBlob.length() + "）必须仍在 blob 预算内 ⇒ 本串不需要截断回退（少一套会写错的代码）");
        final int ghostIndexTotal = PocketConstants.GHOST_ITEM_SLOT_LIMIT + PocketConstants.GHOST_FLUID_SLOT_LIMIT
            + PocketConstants.GHOST_ESSENCE_SLOT_LIMIT;
        SimpleAssert.eq(
            ghostIndexTotal,
            PocketGhostRequest.applyFlagsBlob(worstBlob, new PocketFilterConfig()),
            "★最坏情况逐格往返 = 三区 ghost 索引空间加总（★全部派生自常量，不留字面量）");
        SimpleAssert.eq(357, ghostIndexTotal, "★正控：135 + 18 + 72 = 225（★ghost 索引空间与 220 那个容器真实槽数是两套口径，不得混用）");
    }

    /**
     * ★★本仓通则（D-1 型不实防线）：javadoc 声称"某状态下不绘制 X"，就必须有用例钉住该状态下读数为空。
     * <p>
     * 三个角标/读数各两半：<b>不适用 ⇒ 恰空串</b>（不画）+ <b>适用 ⇒ 非空</b>
     * （★只钉前一半会把判据写成"恒空"也照样绿 —— 角标整个没接线同样是"某状态下不绘制"）。
     * 再钉住三者的<b>几何互不覆盖</b>（cap 右上、L 左上、P 左下）与三组格件的
     * "空文本 ⇒ 一条像素都不画"早退确实在场（★否则"返回空串"只是把判断推给了 drawText）。
     */
    private static void ghostBadgeReadoutsAreEmptyWhenNotApplicable() {
        // ---- ① 蓝 L：attr 不是 MEMORY ⇒ 空串（javadoc 的原话承诺）----
        SimpleAssert.eq("", PocketGhostRequest.memoryBadgeText(PocketConstants.GHOST_ATTR_NONE), "★NONE ⇒ 不画 L");
        SimpleAssert.eq(
            "",
            PocketGhostRequest.memoryBadgeText(PocketConstants.GHOST_ATTR_BIND),
            "★BIND ⇒ 不画 L（这是最容易写错的一格：L 不是「有属性」的意思）");
        SimpleAssert.eq(
            "L",
            PocketGhostRequest.memoryBadgeText(PocketConstants.GHOST_ATTR_MEMORY),
            "★正控：MEMORY ⇒ 非空（读到空 ⇒ 上面两条是恒真假绿）");
        for (int junk : new int[] { -1, -99, 3, 7, Integer.MAX_VALUE, Integer.MIN_VALUE }) {
            SimpleAssert.eq("", PocketGhostRequest.memoryBadgeText(junk), "★越界 attr ⇒ 空串（不得画出第四种角标）：" + junk);
        }
        // ---- ② 绿 P：位为 off ⇒ 空串 ----
        SimpleAssert.eq("", PocketGhostRequest.uploadBlockBadgeText(false), "★P=off ⇒ 不画 P");
        SimpleAssert.eq("P", PocketGhostRequest.uploadBlockBadgeText(true), "★正控：P=on ⇒ 非空");
        // ---- ③ 橙 cap：未设置 ⇒ 空串（★既有承诺，本轮新增两个角标不得把它挤掉）----
        SimpleAssert.eq("", PocketGhostRequest.capReadout(PocketConstants.FILTER_CAP_UNSET), "★cap 未设置 ⇒ 空串");
        SimpleAssert.eq("", PocketGhostRequest.capReadout(-1), "同上：负数一律空（★0 与正数都是合法读数）");
        SimpleAssert.eq("0", PocketGhostRequest.capReadout(0), "★正控：0 是真读数 ⇒ 必须画（不得把 0 当「未设置」吞掉）");
        SimpleAssert.that(
            !PocketGhostRequest.capReadout(1600000)
                .isEmpty(),
            "★正控：正常 cap 非空");
        // ---- ④ 三者的落点互不覆盖（同一格可以同时有三个读数）----
        final int cellHeight = 16;
        final float leftTop = PocketGhostRequest.memoryBadgeTop();
        final float leftBottom = PocketGhostRequest.uploadBlockBadgeTop(cellHeight);
        SimpleAssert.eq(
            Float.valueOf(PocketGhostRequest.CAP_READOUT_TOP),
            Float.valueOf(leftTop),
            "★蓝 L 走 cap 同一条上带（纵向复用，横向才换左对齐）");
        SimpleAssert.that(
            leftBottom > leftTop + PocketGhostRequest.CAP_READOUT_SCALE * 9f,
            "★L（左上）与 P（左下）不得重叠：上带 " + leftTop + " vs 下带 " + leftBottom);
        SimpleAssert.that(leftBottom < cellHeight, "★P 的下沿不得出格（" + leftBottom + " < " + cellHeight + "）");
        SimpleAssert.eq(
            Float.valueOf((float) PocketGhostRequest.CAP_READOUT_MARGIN),
            Float.valueOf(PocketGhostRequest.badgeLeftX()),
            "★两个角标左对齐，cap 右对齐 ⇒ 同带也不同侧（横向不覆盖）");
        // ★两只颜色读数口（memoryBadgeColor / uploadBlockBadgeColor）★刻意不在本套件里被调用：
        // 它们返回 ModularUI 的 Color.BLUE/GREEN.main，而既有套件对同族的 capReadoutColor() 也一律
        // 不调（★"蓝/绿确实不同色"只能实机判，已进 r91-s3-panel-todo.md 的实机项）。
        // 本用例钉的是【该不该画】（空串判据），不是【画成什么色】。
        // ---- ⑤ 遮罩"在场"判据的四行真值（★"有实物就不许遮"那条本体不得被 attr 放宽）----
        SimpleAssert
            .eq(Boolean.FALSE, PocketGhostRequest.drawsGhostMask(false, PocketConstants.GHOST_ATTR_NONE), "★普通格不遮");
        SimpleAssert
            .that(PocketGhostRequest.drawsGhostMask(true, PocketConstants.GHOST_ATTR_NONE), "已建档（旧形状）⇒ 遮（★需求 4 不回退）");
        SimpleAssert
            .that(PocketGhostRequest.drawsGhostMask(false, PocketConstants.GHOST_ATTR_BIND), "pending BIND ⇒ 遮");
        SimpleAssert
            .that(PocketGhostRequest.drawsGhostMask(false, PocketConstants.GHOST_ATTR_MEMORY), "pending MEMORY ⇒ 遮");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketGhostRequest.drawsGhostMask(false, PocketConstants.GHOST_ATTR_NONE),
            "★只有 P（attr=NONE）⇒【不遮】（用户口径：P 不携带内容）");
        SimpleAssert.that(
            PocketGhostRequest.drawsGhostMask(true, PocketConstants.GHOST_ATTR_NONE),
            "★正控：drawsGhostMask 不是恒真（上面那条 FALSE 才算读数）");
        // ---- ⑥ ★三组格件都真有"空文本 ⇒ 一条像素都不画"的早退（否则①②③的空串只是把判断推给 drawText）----
        // ★R100 片 F 翻新：三份逐字同形的 private drawBadge 收拢进共享助手 PocketBadgeDrawer
        // ⇒ 早退判据改钉单点（助手文件：空文本早退 + 恰一份绘制体），格件侧改钉「确实接了助手」
        // （L/P 两次调用各就位；旧的逐格 text.isEmpty() 读数随三份同形体一起退役）。
        final java.util.List<String> drawer = guiPocketSource("PocketBadgeDrawer.java");
        if (drawer == null) {
            System.out.println("[NOTE] 读不到 PocketBadgeDrawer.java ⇒「角标空文本即不画」的单源半边【未验】（★不是通过）");
        } else {
            SimpleAssert.that(
                countCodeLinesIn(drawer, "text.isEmpty()") >= 1,
                "★共享角标绘制体必须对空文本早退（读不到 ⇒ 所谓「不绘制」只是传了个空串给 drawText）");
            SimpleAssert
                .eq(1, countCodeLinesIn(drawer, "public static void drawBadge("), "★绘制体收拢后恰 1 份（助手内出现第二份 = 去重失败）");
            SimpleAssert.that(
                countCodeLinesIn(drawer, "PocketGhostRequest.badgeLeftX()") >= 1,
                "★角标横向几何读数必须仍走 PocketGhostRequest 单源（助手不得自算第二份几何）");
        }
        for (String fileName : ghostWidgetFiles()) {
            final java.util.List<String> lines = guiPocketSource(fileName);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + fileName + " ⇒「角标空文本即不画」的半边【未验】（★不是通过）");
                continue;
            }
            SimpleAssert.that(
                countCodeLinesIn(lines, "PocketBadgeDrawer.drawBadge(") >= 2,
                "★" + fileName
                    + " 必须经共享助手画 L/P 两个角标（读到 "
                    + countCodeLinesIn(lines, "PocketBadgeDrawer.drawBadge(")
                    + "；自己再留一份绘制体 = 三份同形还魂）");
            SimpleAssert.that(countCodeLinesIn(lines, "memoryBadgeText(") >= 1, "★" + fileName + " 必须消费蓝 L 的单源读数");
            SimpleAssert.that(countCodeLinesIn(lines, "uploadBlockBadgeText(") >= 1, "★" + fileName + " 必须消费绿 P 的单源读数");
            SimpleAssert.that(countCodeLinesIn(lines, "drawsGhostMask(") >= 1, "★" + fileName + " 的遮罩在场判据必须走单源");
            SimpleAssert.that(countCodeLinesIn(lines, "capReadout(") >= 1, "★同一条「空即不画」的家族：cap 读数也在这三组格件上");
        }
        // ---- ⑦ ★attr 的读数只能来自服务端同步（客户端不得自己从载荷推一个出来画图）----
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒「双源 accessor」的半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.that(
            textMatches(
                panel,
                "syncManager\\.isClient\\(\\)[^\\n]*\\?[\\s\\S]{0,80}clientGhostFlags[^\\n]*:[\\s\\S]{0,80}inventory\\.filters\\(\\)"),
            "★attr/P 的 accessor 必须是双源（服务端读权威表、客户端读 SYNC_GHOST_FLAGS 的镜像）——R86 那条「改判只活一半」的复现路径");
        SimpleAssert.that(
            regionContainsCode(panel, 0, panel.size(), "widget.setGhostAttr(ghostAttrAt("),
            "★中栏格件收 attr 只能经双源 accessor");
        SimpleAssert.that(regionContainsCode(panel, 0, panel.size(), "cell.setGhostAttr(ghostAttrAt("), "★源质格件同上");
        SimpleAssert.that(
            regionContainsCode(panel, 0, panel.size(), "widget.setUploadBlocked(ghostUploadBlockedAt("),
            "★P 也走同一对 accessor（★不许有第二条推断路径）");
    }

    /**
     * ★★<b>R91-h（S5 落码）：{@code FLG} 支缺「区字母 ↔ 载荷 kind」硬校验</b> —— R70 {@code CLR|0}
     * bug 家族（三区索引各自从 0 起，裸索引分不清哪一区）。裁定原文的教训形态：<i>伪造一条跨区域键
     * 就能把载荷写到不相干区域的同号格 ⇒ 测试假绿</i>。这里钉五件，缺一件就是"拦了个半截"：
     * ① 跨区域<b>合法</b>键 ⇒ 整条 REJECTED，attr / 载荷 / 位表<b>零副作用</b>（"不写、不猜"；
     * ★尤其不得落进"那个区同号的格"——槽号 9 在三区都合法，正是当年会静默串位的形状）；
     * ② 成对正控：<b>同区</b>合法键照常一次写全（证明①不是恒拒的门）；
     * ③ ★与"解不开的杂键"分家：杂键没有可比对的 kind ⇒ attr 照落、载荷停 pending（R91-B 用例③
     * 的形状不许被硬校验顺带改判 —— 把"解不出"也拒掉就是毁掉属性手势本身）；
     * ④ 源质区上的伪造物品键 ⇒ REJECTED 且<b>不触发建档 assignCell</b>（归属对账那道门不能被
     * "先过 kind 再说"绕过）；
     * ⑤ P 支永不问载荷 ⇒ 硬校验对 P 零触发（正交位不携带内容，R91-⑤ 口径）。
     */
    private static void ghostFlagCrossRegionKeyRejected() {
        final String gBind = PocketConstants.GHOST_FLAG_BIND;
        final String gMemory = PocketConstants.GHOST_FLAG_MEMORY;
        // 槽号 9 在中栏 / 流体 / 源质三区<b>全部合法</b> ⇒ "落进同号格"这个形状三向都验得到。
        final int slot = 9;
        SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.ITEM, slot), "前置：9 在中栏合法");
        SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, slot), "前置：9 在流体条合法");
        SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.ESSENCE, slot), "前置：9 在源质盘合法");
        final String foreignFluid = PocketFilterConfig.fluidKey("lava");
        final String foreignEssence = PocketFilterConfig.essenceKey("essentia", "aer");
        // ---- ① 物品区手势 × 两手势 × 两条他区合法键 ⇒ 整条 REJECTED，零副作用 ----
        for (String gesture : new String[] { gBind, gMemory }) {
            for (String foreign : new String[] { foreignFluid, foreignEssence }) {
                final PocketFilterConfig cfg = new PocketFilterConfig();
                final RecordingPayloads payloads = new RecordingPayloads(foreign);
                final PocketGhostRequest.Decision decision = PocketGhostRequest
                    .apply(PocketGhostRequest.flagRequest(slot, Kind.ITEM, gesture), cfg, null, payloads);
                SimpleAssert.eq(
                    PocketGhostRequest.Outcome.REJECTED,
                    decision.outcome,
                    "★伪造跨区域键 ⇒ REJECTED（" + gesture + " + " + foreign + "）");
                SimpleAssert.eq(Boolean.FALSE, Boolean.valueOf(decision.changed()), "REJECTED 不算「改过」（不写档、不刷虚化）");
                SimpleAssert
                    .eq(PocketConstants.GHOST_ATTR_NONE, cfg.attrAt(Kind.ITEM, slot), "★attr 也没落（先判后写，一个字节都不给）");
                SimpleAssert.eq(null, cfg.at(Kind.ITEM, slot), "本格载荷零写入");
                SimpleAssert.eq(0, cfg.flagEntryCount(), "★位表一个字都没多（拒收 = 零副作用，R70 假绿的根判据）");
                SimpleAssert.that(cfg.at(Kind.FLUID, slot) == null, "★载荷没被「翻译」进流体区同号格（applySet 的 kind 由键决定，不加校验就会落这里）");
                SimpleAssert.that(cfg.at(Kind.ESSENCE, slot) == null, "★也没落进源质区同号格");
                SimpleAssert.eq(1, payloads.queries, "问了一次就被拦下（★拦在 PocketGhostRequest 这一道门，不是只信读数口）");
                SimpleAssert.eq(Kind.ITEM, payloads.lastKind, "问的仍是手势所在区域（读数口按区域分三支的约定不变）");
            }
        }
        // ---- ② 成对正控：同区合法键 ⇒ 照常一次写全（上一条不是恒拒）----
        final PocketFilterConfig okCfg = new PocketFilterConfig();
        final String itemKey = PocketFilterConfig.itemKey(2621, 7, "AAA");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(slot, Kind.ITEM, gBind),
                okCfg,
                null,
                new RecordingPayloads(itemKey)).outcome,
            "★同区合法键仍 APPLIED（成对：只钉「拒」不钉「放」，门坏了也读绿）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, okCfg.attrAt(Kind.ITEM, slot), "attr 落了");
        SimpleAssert.that(okCfg.at(Kind.ITEM, slot) != null, "载荷落了，★且落在本格本区");
        SimpleAssert.eq(
            itemKey,
            okCfg.at(Kind.ITEM, slot)
                .key(),
            "键逐字落地");
        // ---- ③ 解不开的杂键【不是】跨区键：attr 照落、载荷停 pending（与 R91-B 用例③分家）----
        final PocketFilterConfig junkCfg = new PocketFilterConfig();
        final PocketGhostRequest.Decision junked = PocketGhostRequest.apply(
            PocketGhostRequest.flagRequest(slot, Kind.ITEM, gBind),
            junkCfg,
            null,
            new RecordingPayloads("junk:not:parseable"));
        SimpleAssert
            .eq(PocketGhostRequest.Outcome.APPLIED, junked.outcome, "★解不出的键没有可比对的 kind ⇒ 不得被硬校验顺带毁掉属性手势本身（R91-⑤ 共同规则）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_BIND, junkCfg.attrAt(Kind.ITEM, slot), "attr 照落（pending）");
        SimpleAssert.eq(null, junkCfg.at(Kind.ITEM, slot), "载荷停在「只挂 attr 无载荷」，等 NEI 拖拽落成");
        // ---- ④ 源质区手势 + 伪造物品键 ⇒ REJECTED，且不触发建档（归属对账不被绕过）----
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("aer", 8);
        final int essenceCell = store.cellOf("aer");
        SimpleAssert.that(essenceCell >= 0, "前置：桩件源质已占一格");
        final PocketFilterConfig essenceCfg = new PocketFilterConfig();
        final PocketGhostRequest.Decision essenceForged = PocketGhostRequest.apply(
            PocketGhostRequest.flagRequest(essenceCell, Kind.ESSENCE, gBind),
            essenceCfg,
            store,
            new RecordingPayloads(itemKey));
        SimpleAssert
            .eq(PocketGhostRequest.Outcome.REJECTED, essenceForged.outcome, "★源质格上伪造物品键 ⇒ 整条拒（不写、不猜；物品声明永远不该出现在 e 区）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_NONE, essenceCfg.attrAt(Kind.ESSENCE, essenceCell), "attr 未落");
        SimpleAssert.eq(
            null,
            essenceCfg.at(Kind.ESSENCE, essenceCell),
            "★载荷没落 ⇒ 也走不到 assignCell 建档（拦在 kind 这一道，门先于建档，盘不可能凭空多归属）");
        SimpleAssert.eq(8, store.get("aer"), "★盘分毫未动（原归属与点数逐字不变）");
        // ---- ⑤ P 支永不问载荷 ⇒ 硬校验零触发（正交位不携带内容）----
        final PocketFilterConfig pCfg = new PocketFilterConfig();
        final RecordingPayloads pPayloads = new RecordingPayloads(foreignFluid);
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(
                PocketGhostRequest.flagRequest(slot, Kind.ITEM, PocketConstants.GHOST_FLAG_UPLOAD_BLOCK),
                pCfg,
                null,
                pPayloads).outcome,
            "P 手势合法（它根本不解载荷）");
        SimpleAssert.eq(0, pPayloads.queries, "★P 支一次都不问载荷 ⇒ kind 校验对 P 天然零触发");
        SimpleAssert.eq(0, pCfg.size(), "载荷表零增长");
    }

    /**
     * ★<b>R91-r（S6 审查收尾）：{@code applyFlag} 的 UNCHANGED 兜底支保留 + 标注 C2S 不可达</b>。
     * <p>
     * 审查独立反推：手势字母已白名单、{@code nextAttr} 三值封顶、存档永不落 {@code attr=0}、越界由
     * {@code normalizeGhostAttr} 收口 ⇒ 合法 C2S 到不了那一支，它属"位表自相矛盾写歪"的防写歪支
     * （与 {@code applyCap} 的复核支同形）。裁定＝★保留、注释补一句理由，免得下一个人重做这轮推演。
     * 本用例钉两面：① 兜底支与它的标注都在场（被"顺手合并"掉就是假绿）；② 那条推演的<b>可执行部分</b>
     * ——从真实入口（{@code apply} 两支）驱动不出 UNCHANGED 兜底，正常等值支在方法顶部就返回。
     */
    private static void ghostApplyFlagUnchangedGuardKept() {
        // ---- ① 真实入口驱动的半边：UNCHANGED 在<b>合法输入矩阵上不可达</b>（审查那轮推演的可执行形态）----
        // 三档 attr × 三个手势字母全格覆盖：attr 支是互逆换档（NONE↔BIND/MEMORY、同手势撤销），
        // P 支恒翻转 ⇒ 每条合法 FLG 请求都真改到位表 ⇒ 顶部等值支与兜底支都拿不到 UNCHANGED。
        int unchangedHits = 0;
        for (int attr : new int[] { PocketConstants.GHOST_ATTR_NONE, PocketConstants.GHOST_ATTR_BIND,
            PocketConstants.GHOST_ATTR_MEMORY }) {
            for (String gesture : new String[] { PocketConstants.GHOST_FLAG_BIND, PocketConstants.GHOST_FLAG_MEMORY,
                PocketConstants.GHOST_FLAG_UPLOAD_BLOCK }) {
                final PocketFilterConfig filters = new PocketFilterConfig();
                filters.setAttr(Kind.ITEM, 7, attr);
                final PocketGhostRequest.Decision d = PocketGhostRequest
                    .apply(PocketGhostRequest.flagRequest(7, Kind.ITEM, gesture), filters);
                SimpleAssert.eq(
                    PocketGhostRequest.Outcome.APPLIED,
                    d.outcome,
                    "★attr=" + attr + " × 手势 " + gesture + " ⇒ 恒 APPLIED（UNCHANGED 两支都是防写歪，不是正常路径）");
                if (d.outcome == PocketGhostRequest.Outcome.UNCHANGED) {
                    unchangedHits++;
                }
            }
        }
        for (boolean blocked : new boolean[] { true, false }) {
            final PocketFilterConfig filters = new PocketFilterConfig();
            filters.setUploadBlocked(Kind.ITEM, 7, blocked);
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.APPLIED,
                PocketGhostRequest.apply(
                    PocketGhostRequest.flagRequest(7, Kind.ITEM, PocketConstants.GHOST_FLAG_UPLOAD_BLOCK),
                    filters).outcome,
                "★P 恒翻转 ⇒ blocked=" + blocked + " 也 APPLIED（矩阵补全：P 没有等值档）");
        }
        SimpleAssert.eq(0, unchangedHits, "★整张合法矩阵里 UNCHANGED 出洞数 = 0（正是 R91-r 反推的结论，现在可执行）");
        // ---- ② 源码半边：兜底支在场 + 标注在场 + 与 applyCap 复核支同形 ----
        final java.util.List<String> request = guiPocketSource("PocketGhostRequest.java");
        if (request == null) {
            System.out.println("[NOTE] 读不到 PocketGhostRequest.java ⇒ R91-r 半边【未验】（★不是通过）");
            return;
        }
        final int flag = methodStart(
            request,
            "private static Decision applyFlag(int slotIndex, String letter, String gesture, PocketFilterConfig filters,");
        SimpleAssert.that(flag >= 0, "★applyFlag 必须还能按签名定位");
        final int flagEnd = methodEnd(request, flag);
        SimpleAssert.eq(
            2,
            countRegionCode(request, flag, flagEnd, "Outcome.UNCHANGED, kind, slotIndex"),
            "★两条 UNCHANGED 各恰一次（顶部等值 + 兜底防写歪；跌破 2 = 有人把兜底支「顺手删了」）");
        final String region = String.join("\n", request.subList(flag, flagEnd));
        SimpleAssert.that(region.contains("C2S 不可达"), "★兜底支的注释点名「C2S 走不到」（审查那轮推演的结论落档）");
        SimpleAssert.that(region.contains("applyCap"), "★同形指针在场（下一处同类支有得对照）");
        SimpleAssert.eq(0, region.contains("TODO") ? 1 : 0, "★不许留 TODO 尸替代标注");
    }

}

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

public final class PocketEssenceStoreTest {

    private PocketEssenceStoreTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("源质表按每格上限封顶", PocketEssenceStoreTest::essenceCapsFollowPerTagCap);
        cases.put("essence_all_or_nothing_rejects_whole_round", PocketEssenceStoreTest::essenceAllOrNothingRejectsWholeRound);
        cases.put("源质表0值不落NBT", PocketEssenceStoreTest::essenceZeroIsNotWritten);
        cases.put("essence_aspects_list_roundtrip_zero_absent", PocketEssenceStoreTest::essenceAspectsListRoundTrip);
        cases.put("essence_cell_tag_match_required", PocketEssenceStoreTest::essenceCellTagMatchRequired);
        cases.put("essence_key_survives_namespaced_typeid", PocketEssenceStoreTest::essenceKeySurvivesNamespacedTypeId);
        cases.put("essence_cell_content_layer_follows_stock", PocketEssenceStoreTest::essenceCellContentLayerFollowsStock);
        cases.put("essence_cell_order_is_first_credit_and_persists", PocketEssenceStoreTest::essenceCellOrderIsFirstCreditAndPersists);
        cases.put("essence_blob_carries_cell_order_round_trip", PocketEssenceStoreTest::essenceBlobCarriesCellOrderRoundTrip);
        cases.put("essence_cell_is_released_when_drained_and_legacy_hole_folds", PocketEssenceStoreTest::essenceCellReleasedAndLegacyHoleFolds);
        cases.put("anti_loop_essence_matches_by_tag_not_raw_key", PocketEssenceStoreTest::antiLoopEssenceMatchesByTagNotRawKey);
        cases.put("essence_delta_records_and_symmetry", PocketEssenceStoreTest::essenceDeltaRecordsAndSymmetry);
        cases.put("essence_delta_reconciles_untapped_store_writes", PocketEssenceStoreTest::essenceDeltaReconcilesUntappedStoreWrites);
        cases.put("essence_delta_clears_at_persistence_boundary", PocketEssenceStoreTest::essenceDeltaClearsAtPersistenceBoundary);
        cases.put("drain_marks_dirty", PocketEssenceStoreTest::drainMarksDirty);
        cases.put("authority_loss_retains_accepted_inventory", PocketEssenceStoreTest::authorityLossRetainsAcceptedInventory);
        cases.put("essence_intake_crystal_still_consumes_no_shell", PocketEssenceStoreTest::essenceIntakeCrystalStillConsumesNoShell);
        cases.put("essence_intake_memory_gate_states", PocketEssenceStoreTest::essenceIntakeMemoryGateStates);
        cases.put("essence_intake_ok_lang_key_per_carrier", PocketEssenceStoreTest::essenceIntakeOkLangKeyPerCarrier);
        cases.put("essence_memory_gate_reads_landing_cell", PocketEssenceStoreTest::essenceMemoryGateReadsLandingCell);
        cases.put("essence_cap_not_driven_by_switch", PocketEssenceStoreTest::essenceCapNotDrivenBySwitch);
        TestRunner.run(PocketEssenceStoreTest.class, cases);
    }

    // ------------------------------------------------------------------ 源质表

    /**
     * ★R84：每格上限 64 → <b>256</b>，且它是用户裁定的<b>可配值</b> ⇒ 本用例全程按
     * {@code PocketConstants.ESSENCE_CAP_PER_TAG} 符号断言，不再钉死字面量（钉死数字的下次抬头就会
     * 让人去删断言而不是改常量）。
     */
    private static void essenceCapsFollowPerTagCap() {
        final int cap = PocketConstants.ESSENCE_CAP_PER_TAG;
        final PocketEssenceStore store = new PocketEssenceStore();
        SimpleAssert.eq(40, store.add("aer", 40), "首次入账 40 点应全额");
        SimpleAssert.eq(cap - 40, store.add("aer", cap), "超过单格上限的部分被逐格上限挡住（原语回报实收量）");
        SimpleAssert.eq(cap, store.get("aer"), "每格上限 = ESSENCE_CAP_PER_TAG");
        SimpleAssert.eq(0, store.add("aer", 5), "已满格不再入账");
        SimpleAssert.that(store.isFull("aer"), "到单格上限即满格");
        SimpleAssert.eq(Boolean.FALSE, store.isFull("ignis"), "未入账的 tag 不算满");
        SimpleAssert.eq(0, store.add("terra", -1), "非正数请求不入账");
        SimpleAssert.eq(0, store.add("", 10), "空 tag 不入账");
        SimpleAssert.eq(10, store.add("ignis", 10), "新 tag 仍可入账：存储与显示格数解耦（★R78② 后是 72 格，旧 48 口径不得留在文案里）");
        SimpleAssert.eq(cap - 10, store.roomFor("ignis"), "剩余容量按上限差给出");
        SimpleAssert.eq(
            2,
            store.tags()
                .size(),
            "只登记有货的 tag");
        // ⚠ isFull() 只服务 GUI 置灰：表里只有一格到顶时它仍是 false，"本轮消耗与否"不得用它
        SimpleAssert.eq(Boolean.FALSE, store.isFull(), "aer 到顶但 ignis 未满 ⇒ 表级 isFull 为 false");
    }

    /**
     * 全有全无（R29）：一轮候选里任一 tag 放不下 ⇒ 整轮零入账。
     * <p>
     * 这条替代了旧的"截断入账"用例：旧口径（放多少算多少、然后照扣物品）= 静默销毁价值，
     * 两说不得并存，故不保留任何"截断后仍算成功"的断言。
     */
    private static void essenceAllOrNothingRejectsWholeRound() {
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("aer", 60);
        store.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG); // ★R84：按符号顶满，不写死 64

        final Map<String, Integer> round = new LinkedHashMap<>();
        round.put("aer", 10);
        round.put("ignis", 3);
        SimpleAssert.eq(Boolean.FALSE, store.canAcceptAll(round), "ignis 已满 ⇒ 整轮判放不下（哪怕 aer 还收得进 4 点）");
        final int beforeAer = store.get("aer");
        final int beforeIgnis = store.get("ignis");
        // 上层（蒸馏侧）判 false 后不得提交，因此这里断言"整轮零变化"
        if (store.canAcceptAll(round)) {
            store.putAll(round);
        }
        SimpleAssert.eq(beforeAer, store.get("aer"), "预检不过 ⇒ aer 零变化");
        SimpleAssert.eq(beforeIgnis, store.get("ignis"), "预检不过 ⇒ ignis 零变化（一格都没进）");

        // 换成放得下的一份：两段式必须整体入账
        final Map<String, Integer> fits = new LinkedHashMap<>();
        fits.put("aer", 4);
        fits.put("terra", 30);
        SimpleAssert.that(store.canAcceptAll(fits), "整份候选都放得下");
        SimpleAssert.eq(34, store.putAll(fits), "putAll 提交全部候选");
        SimpleAssert.eq(64, store.get("aer"), "aer 补满到 64");
        SimpleAssert.eq(30, store.get("terra"), "新 tag 建立");

        // 未预检直接提交时按逐格上限兜底（宁少不炸），但仍不得据此消耗物品。
        // ★R84：cap 抬到 256 后"aer 补到 64"不再是满格样本 ⇒ 越界那份改用 cap 造，兜底分支必须继续被真实走到。
        final Map<String, Integer> over = new LinkedHashMap<>();
        over.put("aer", PocketConstants.ESSENCE_CAP_PER_TAG);
        over.put("terra", 5);
        SimpleAssert.eq(
            PocketConstants.ESSENCE_CAP_PER_TAG - store.get("aer") + 5,
            store.putAll(over),
            "兜底只收放得下的部分（aer 收到顶 + terra 全收），且不炸档");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG, store.get("aer"), "★兜底不会把超出单格上限的量硬塞进去（越界那份被丢弃在候选侧，不写进存储）");
        SimpleAssert.eq(35, store.get("terra"), "terra 累计 30+5（多次提交是叠加不是覆盖）");
        SimpleAssert.eq(0, store.putAll(null), "null 候选不入账");
        SimpleAssert.eq(0, store.putAll(new LinkedHashMap<>()), "空候选不入账");
        SimpleAssert.that(store.canAcceptAll(null), "null 候选天然放得下");
    }

    private static void essenceZeroIsNotWritten() {
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("aer", 10);
        store.add("terra", 7);
        store.add("ignis", 5);
        SimpleAssert.eq(10, store.extract("aer", 10), "整格取出应成功");
        SimpleAssert.eq(0, store.get("aer"), "取出后归零");
        SimpleAssert.eq(Boolean.FALSE, store.has("aer"), "0 点不算含有");
        SimpleAssert.eq(3, store.extract("terra", 3), "按请求量取出");
        SimpleAssert.eq(4, store.get("terra"), "扣减后余量正确");
        SimpleAssert.eq(5, store.extract("ignis", 99), "请求量超过存量时按存量给");
        SimpleAssert.eq(0, store.extract("aer", 1), "空格取出为 0");

        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);
        final NBTTagList aspects = aspectsOf(root);
        SimpleAssert.eq(1, aspects.tagCount(), "只有非 0 条目落档（0 值不落 NBT，防存量档膨胀）");
        final NBTTagCompound only = aspects.getCompoundTagAt(0);
        SimpleAssert.eq("terra", only.getString(PocketConstants.ASPECT_KEY), "条目 key 是 tag 字符串");
        SimpleAssert.eq((short) 4, only.getShort(PocketConstants.ASPECT_AMOUNT), "非零值必须落档");

        final PocketEssenceStore back = PocketEssenceStore.readFrom(root);
        SimpleAssert.eq(0, back.get("aer"), "读档后缺条目即 0");
        SimpleAssert.eq(4, back.get("terra"), "非零值往返一致");
        SimpleAssert.eq(
            1,
            back.tags()
                .size(),
            "读档不复活 0 值条目");
    }

    /** TC {@code AspectList} 形状：{@code ess → NBTTagList "Aspects" → [{key:String, amount:Short}]}。 */
    private static void essenceAspectsListRoundTrip() {
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("lux", 64);
        store.add("aer", 3);
        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);

        final NBTTagCompound ess = root.getCompoundTag(PocketConstants.ESSENCE);
        SimpleAssert.that(ess.hasKey(PocketConstants.ASPECTS, 9), "\"Aspects\" 必须是 NBTTagList（TAG_List=9）");
        SimpleAssert.eq(Boolean.FALSE, ess.hasKey("lux"), "旧的扁平 \"ess\"{tag:short} 形状必须已清除（不再是 TC 家族形状）");
        SimpleAssert.eq(Boolean.FALSE, ess.hasKey("aer"), "旧的扁平 \"ess\"{tag:short} 形状必须已清除");
        final NBTTagList aspects = aspectsOf(root);
        SimpleAssert.eq(2, aspects.tagCount(), "两条目");
        for (int i = 0; i < aspects.tagCount(); i++) {
            final NBTTagCompound entry = aspects.getCompoundTagAt(i);
            SimpleAssert.that(entry.hasKey(PocketConstants.ASPECT_KEY, 8), "key 必须是 TAG_String=8");
            SimpleAssert.that(entry.hasKey(PocketConstants.ASPECT_AMOUNT, 2), "amount 必须是 TAG_Short=2");
        }

        final PocketEssenceStore back = PocketEssenceStore.readFrom(root);
        SimpleAssert.eq(64, back.get("lux"), "按 tag 往返（存的是字符串，不依赖注册序）");
        SimpleAssert.eq(3, back.get("aer"), "第二条目往返");
        SimpleAssert.eq(Arrays.asList("lux", "aer"), new ArrayList<>(back.tags()), "入账序即列表序（无排序、无索引）");
        SimpleAssert.eq(67, back.totalPoints(), "总点数按在表条目求和");
        SimpleAssert.eq(
            64,
            store.snapshot()
                .get("lux"),
            "快照按 tag 取值（不可变副本）");

        // 读档钳制：外部/陈旧档写进 70 点不能直接吃下；0 值条目读档即丢；无 key 条目忽略
        final NBTTagCompound dirty = new NBTTagCompound();
        final NBTTagList dirtyList = new NBTTagList();
        // ★R84：上限抬到 256 后"70 点"不再是越界样本 ⇒ 改造 cap+6，钳制分支必须继续被真实走到
        dirtyList.appendTag(aspectEntry("lux", PocketConstants.ESSENCE_CAP_PER_TAG + 6));
        dirtyList.appendTag(aspectEntry("mortuus", 0));
        dirtyList.appendTag(new NBTTagCompound());
        final NBTTagCompound dirtyEss = new NBTTagCompound();
        dirtyEss.setTag(PocketConstants.ASPECTS, dirtyList);
        dirty.setTag(PocketConstants.ESSENCE, dirtyEss);
        boolean rejected = false;
        try {
            PocketEssenceStore.readFrom(dirty);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        SimpleAssert.that(rejected, "Malformed essence storage is rejected with raw data retained");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_CAP_PER_TAG + 6,
            (int) dirtyList.getCompoundTagAt(0)
                .getShort(PocketConstants.ASPECT_AMOUNT),
            "Loading must not truncate the original essence amount");
    }

    /**
     * ★R87-a 反成环铁律（源质面）：剔除按<b>语义载荷</b>（tag 字符串）匹配，<b>不按原始键串</b>——
     * 声明侧键的 typeId 段可以是第三方回落后的 "item"（{@code e:item:aer}），来源侧是空
     * （{@code e::aer}，口袋源质不属于任何通道），逐字比键会漏剔。同 tag 声明 ⇒ 该 tag 的
     * 口袋源质不进注入；异 tag 照常推。
     */
    private static void antiLoopEssenceMatchesByTagNotRawKey() {
        // ★R97 S2 判据同步：源质来源只会在源质席位上被尝试（item 席位无源不占对）⇒ 桩件必须开
        // E2 原生路由并把 essentia 席位种子成原生，"异 tag 照常推"的正控才有落点。被测对象仍是
        // 剔除判据本身（aer 整条不进注入相），路由形状与 E2 矩阵用例一致。
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "aer");
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "ignis");
        try {
            final StubOps ops = new StubOps();
            ops.essenceNativeRouting = true;
            ops.addSource(0, PocketFilterConfig.essenceKey("", "aer"), 10, PocketChannelOps.SourceKind.ESSENCE);
            ops.addSource(1, PocketFilterConfig.essenceKey("", "ignis"), 20, PocketChannelOps.SourceKind.ESSENCE);
            final PocketFilterConfig filters = new PocketFilterConfig();
            SimpleAssert.that(
                filters.add(9, new PocketFilterConfig.EssenceFilter(9, "item", "aer")),
                "声明第 9 源质格补 aer（typeId=第三方回落 item）");
            final PocketChannelRunner.Report report = PocketChannelRunner
                .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, filters);
            // 桩件镜像 C1 整瓶粒度：ignis 20 点搬 16（4 点零头留盘）
            SimpleAssert.eq(16, report.transferred, "★同 tag（aer）来源被剔除：只推 ignis（20 点按整瓶粒度搬 16）");
            SimpleAssert
                .that(!ops.servedKeys.contains(PocketFilterConfig.essenceKey("", "aer")), "aer 从未被投递（按 tag 匹配，键串不同也剔）");
            SimpleAssert.that(ops.servedKeys.contains(PocketFilterConfig.essenceKey("", "ignis")), "异 tag 照常推");

            // 负控：filters 为 null ⇒ 两支都推（铁律只剔与声明语义匹配的，不多剔；8 + 16 = 整瓶粒度）
            final StubOps bare = new StubOps();
            bare.essenceNativeRouting = true;
            bare.addSource(0, PocketFilterConfig.essenceKey("", "aer"), 10, PocketChannelOps.SourceKind.ESSENCE);
            bare.addSource(1, PocketFilterConfig.essenceKey("", "ignis"), 20, PocketChannelOps.SourceKind.ESSENCE);
            final PocketChannelRunner.Report pushed = PocketChannelRunner
                .runInjectBatch(bindingsOf(CELL_A), bare, Integer.MAX_VALUE, null);
            SimpleAssert.eq(24, pushed.transferred, "无声明 ⇒ 两支都推（10→8、20→16，各留零头）");
        } finally {
            EssenceNativeChannelTestFixtures.unseedNativesForTest();
        }
    }

    // ================================================================== R78 新增三条交付判据
    //
    // 这三条都是"任务包 §1/§3 点名要机检"的形态：D-1 的内容层按库存、R78③ 的首入账格序
    // （含持久化与不回收）、R78① 的背包格序映射。

    /**
     * ★钉 D-1（上一片交付不实）：<b>库存 0 的源质格 ⇒ 内容层为空；库存 &gt; 0 ⇒ 内容层为该 tag</b>。
     * <p>
     * 旧实现是"无条件 {@code cell.overlay(icon)}"，而它自己的 javadoc 写着"无货时只撤掉图标与文本"
     * ⇒ 注释声明了代码没做的事。现在判据是 {@link NekoEssenceGhostCell#drawsContentLayer} 单点，
     * 落地序列是 {@link NekoEssenceGhostCell#applyContentLayer} 单点，本用例★驱动的是<b>生产那一条
     * 静态序列</b>（用记录型 sink），所以断言的是"生产代码在库存 0 时走的是 clearIcon + 空文本"，
     * 不是把判据抄第二遍。
     * <p>
     * ★为什么不在这里 {@code new NekoEssenceGhostCell()} 然后读 {@code getOverlay()}：
     * 实测本 JVM 构造任何 MUI2 widget 都抛
     * {@code NoClassDefFoundError: it/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap}
     * （与 {@code PocketGuiTextures} 类注释同一条限制）⇒ "图标真的没画"这一半属<b>实机项</b>，
     * 这里如实记出而不假装验过。槽位底（background）由装配期设定、内容层从不撤它，
     * 这条也在实机项里（R73②"格子本身要显示"）。
     */
    private static void essenceCellContentLayerFollowsStock() {
        // ---- 判据本体（纯函数，装配、同步与生产落地序列读的都是它）----
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.drawsContentLayer("ignis", 0), "★库存 0 ⇒ 不画内容层");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.drawsContentLayer("ignis", -3), "负数同样不画");
        SimpleAssert.that(NekoEssenceGhostCell.drawsContentLayer("ignis", 1), "库存 1 ⇒ 画");
        SimpleAssert.that(NekoEssenceGhostCell.drawsContentLayer("ignis", 64), "库存满格也画");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.drawsContentLayer(null, 9), "该格无归属 tag ⇒ 不画");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.drawsContentLayer("", 9), "空 tag ⇒ 不画");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.drawsContentLayer(null, 0), "无主空格 ⇒ 不画");

        // ---- 生产落地序列：库存 0 ⇒ clearIcon + 空文本，且 showIcon 一次都不调 ----
        final Recorder empty = new Recorder();
        NekoEssenceGhostCell.applyContentLayer("ignis", 0, empty);
        SimpleAssert.eq(1, empty.clearCalls, "★库存 0 ⇒ 撤图标被调用一次");
        SimpleAssert.eq(0, empty.iconCalls, "★库存 0 ⇒ 画图标一次都没发生（旧实现就是这里恒为 1）");
        SimpleAssert.eq("", empty.amount, "★库存 0 ⇒ 数量文本是空串（不是留着旧数）");

        final Recorder full = new Recorder();
        NekoEssenceGhostCell.applyContentLayer("ignis", 12, full);
        SimpleAssert.eq(1, full.iconCalls, "库存 > 0 ⇒ 画图标一次");
        SimpleAssert.eq("ignis", full.lastIcon, "★内容层就是这个 tag 的图标");
        SimpleAssert.eq("12", full.amount, "数量文本按点数出");
        SimpleAssert.eq(0, full.clearCalls, "有货时不得去撤图标");

        // 从有货回到无货（玩家点取晶体的那条路）⇒ 两条动作都要重新发生
        final Recorder drained = new Recorder();
        NekoEssenceGhostCell.applyContentLayer("ignis", 5, drained);
        NekoEssenceGhostCell.applyContentLayer("ignis", 0, drained);
        SimpleAssert.eq(1, drained.clearCalls, "★扣光之后要撤一次图标");
        SimpleAssert.eq(1, drained.iconCalls, "同一序列被调两遍：只有有货那一次画图标（原位切换不重复画）");
        SimpleAssert.eq("", drained.amount, "扣光后文本也清空");

        // 没归属的格：即使档里有点数也不画（不会有这种档，但开关必须两维都判）
        final Recorder orphan = new Recorder();
        NekoEssenceGhostCell.applyContentLayer(null, 5, orphan);
        SimpleAssert.eq(0, orphan.iconCalls, "无主格不画图标");
        SimpleAssert.eq(1, orphan.clearCalls, "无主格走撤图标");
        SimpleAssert.eq("", orphan.amount, "无主格没有数量文本");
        // sink 为 null 不得炸（面板不得因一个空目标崩溃）
        NekoEssenceGhostCell.applyContentLayer("ignis", 3, null);
    }

    /** {@link NekoEssenceGhostCell.ContentSink} 的记录型实现（★只为把"生产走了哪条分支"变成读数）。 */
    private static final class Recorder implements NekoEssenceGhostCell.ContentSink {

        int iconCalls;
        int clearCalls;
        String lastIcon;
        String amount;

        @Override
        public void showIcon(String aspectTag) {
            iconCalls++;
            lastIcon = aspectTag;
        }

        @Override
        public void clearIcon() {
            clearCalls++;
        }

        @Override
        public void showAmount(String text) {
            amount = text;
        }
    }

    /**
     * ★R78③：源质格的<b>格序 = 首次入账顺序</b>，且①持久化、②重开不变、③<b>撤空不回收格位</b>。
     * <p>
     * 为什么这三条必须一起钉：只验"按入账序"的话，把归属表做成<b>每次现算</b>（例如
     * {@code aspectOrder()} 派生序，或按 tag 字典序）的实现同样能过；那玩家重开一次面板就
     * 全部重排（找不到东西）而 ghost 声明还会指向别的 tag（声明按<b>格号</b>索引）。
     */
    private static void essenceCellOrderIsFirstCreditAndPersists() {
        final int grid = PocketConstants.ESSENCE_DISPLAY_GRID;
        final PocketEssenceStore store = new PocketEssenceStore();
        // ---- ① 首次入账顺序 = 格序（后入账的不能挤掉先入账的格）----
        store.add("ignis", 10);
        store.add("aer", 10);
        store.add("ignis", 5);
        store.add("terra", 1);
        SimpleAssert.eq(0, store.cellOf("ignis"), "第一个入账的落 0 格");
        SimpleAssert.eq(1, store.cellOf("aer"), "第二个落 1 格");
        SimpleAssert.eq(2, store.cellOf("terra"), "第三个落 2 格");
        SimpleAssert.eq(-1, store.cellOf("ordo"), "★还没入过账的 tag 不占格（格位由入账触发，不由注册表预铺；-1 = 无格位）");
        SimpleAssert.eq(0, store.cellOf("ignis"), "★同一 tag 重复入账不搬家（第二次 add 仍落 0 格；assignCell 走幂等分支）");
        SimpleAssert.eq("ignis", store.tagAtCell(0), "格号反查 tag 与 cellOf 对称");
        SimpleAssert.eq("aer", store.tagAtCell(1), "同上");
        SimpleAssert.eq("terra", store.tagAtCell(2), "同上");
        SimpleAssert.eq(null, store.tagAtCell(3), "未占的格反查为 null（显示侧据此不画内容）");
        SimpleAssert.eq(null, store.tagAtCell(-1), "越界格反查为 null");
        SimpleAssert.eq(null, store.tagAtCell(grid), "上界外一格同样 null（不抛）");
        SimpleAssert.eq(3, store.assignedCellCount(), "已占格数 = 见过的 tag 数");
        SimpleAssert.eq(0, store.unplacedTagCount(), "3 个 tag 都有格位 ⇒ 无溢出");

        // ---- ③ ★R86 改判（作废 R78③「撤空不回收」）：扣到 0 当场腾格 ----
        store.extract("aer", 10);
        SimpleAssert.eq(0, store.get("aer"), "点数确实扣光了");
        SimpleAssert.eq(-1, store.cellOf("aer"), "★扣到 0 ⇒ 那一格当场腾出来（用户原话「清空的源质对应位置就空出来，不要 0/256」）");
        SimpleAssert.eq(null, store.tagAtCell(1), "格位归属表里那一行已置空（显示侧据此整格不画）");
        SimpleAssert.eq(2, store.assignedCellCount(), "占格数随腾格减一，不再「含曾经占过的格」");
        // 腾出来的格会被<b>新</b> tag 抢走 ⇒ 同 tag 再入账时落点<b>不必</b>是原来那一格（旧裁定「再灌回来
        // 还是原来那一格」随 R78③ 一起作废；这里显式钉住新形状，免得有人把它当回归改回去）。
        store.add("aqua", 3);
        SimpleAssert.eq(1, store.cellOf("aqua"), "新 tag 占最小空位 = 刚腾出来的 1 格");
        store.add("aer", 7);
        SimpleAssert.eq(3, store.cellOf("aer"), "★aer 回来时只能占下一个空位（3 格），不回原来的 1 格");
        SimpleAssert.eq(4, store.assignedCellCount(), "ignis / aqua / aer / terra 各占一格");

        // ---- ② 持久化：写出 → 读回 → 格序逐字不变（重开面板/重进世界不重排）----
        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);
        SimpleAssert.that(root.hasKey(PocketConstants.ESSENCE_CELL_ORDER), "★格位归属必须真的落 NBT（不落 = 重开就重排）");
        final PocketEssenceStore again = PocketEssenceStore.readFrom(root);
        SimpleAssert.eq(0, again.cellOf("ignis"), "重开后 ignis 仍在 0 格");
        SimpleAssert.eq(
            3,
            again.cellOf("aer"),
            "★重开后 aer 在它<b>腾过格之后重新占的</b>那一格（R86 起格位不再长期绑定；这一条钉的是「同一份档两次读出的格序一致」，不是「一辈子不回原格」）");
        SimpleAssert.eq(1, again.cellOf("aqua"), "重开后 aqua 抢到的那格（= aer 腾出来的）照回来");
        SimpleAssert.eq(2, again.cellOf("terra"), "重开后 terra 仍在 2 格");
        SimpleAssert.eq(7, again.get("aer"), "点数也回来了");
        SimpleAssert.eq(store.assignedCellCount(), again.assignedCellCount(), "占格数量逐字往返（R86 起只数有货的格）");
        for (int cell = 0; cell < grid; cell++) {
            final String before = store.tagAtCell(cell);
            final String after = again.tagAtCell(cell);
            SimpleAssert.eq(before == null ? "" : before, after == null ? "" : after, "第 " + cell + " 格归属不变");
        }

        // ---- 溢出兜底：>72 个 tag 时多出来的只存不显（★代码路径必须保留，R78 明文）----
        final PocketEssenceStore flood = new PocketEssenceStore();
        for (int index = 0; index < grid; index++) {
            SimpleAssert.eq(index, flood.assignCell("tag" + index), "前 72 个 tag 依次占满 0…71");
        }
        SimpleAssert.eq(-1, flood.assignCell("extra"), "★第 73 个 tag 没有格位 ⇒ assignCell 返回 -1");
        flood.add("extra", 5);
        SimpleAssert.eq(5, flood.get("extra"), "无格位的 tag 照样入账（存储与显示解耦，R26）");
        SimpleAssert.eq(-1, flood.cellOf("extra"), "它没有格号");
        SimpleAssert.eq(1, flood.unplacedTagCount(), "★溢出读数 = 有货但无格位的 tag 数（驱动 overflow_note）");
        SimpleAssert.eq(grid, flood.assignedCellCount(), "格位表长度恒等于格数（不随内容伸缩 ⇒ R32 前提不破）");

        // ---- 旧档兼容：没有归属表时按 Aspects 的入账顺序补占（不重排、不丢格）----
        final NBTTagCompound legacy = new NBTTagCompound();
        final NBTTagList aspects = new NBTTagList();
        final String[] legacyOrder = { "potentia", "bestia", "ignis" };
        for (int index = 0; index < legacyOrder.length; index++) {
            final NBTTagCompound entry = new NBTTagCompound();
            entry.setString(PocketConstants.ASPECT_KEY, legacyOrder[index]);
            entry.setShort(PocketConstants.ASPECT_AMOUNT, (short) (index + 1));
            aspects.appendTag(entry);
        }
        final NBTTagCompound ess = new NBTTagCompound();
        ess.setTag(PocketConstants.ASPECTS, aspects);
        legacy.setTag(PocketConstants.ESSENCE, ess);
        SimpleAssert.eq(Boolean.FALSE, legacy.hasKey(PocketConstants.ESSENCE_CELL_ORDER), "★这是一份 R78 之前的旧档");
        final PocketEssenceStore migrated = PocketEssenceStore.readFrom(legacy);
        SimpleAssert.eq(0, migrated.cellOf("potentia"), "旧档第 1 条落 0 格（插入序即首次入账序）");
        SimpleAssert.eq(1, migrated.cellOf("bestia"), "旧档第 2 条落 1 格");
        SimpleAssert.eq(2, migrated.cellOf("ignis"), "旧档第 3 条落 2 格");
        final NBTTagCompound migratedRoot = new NBTTagCompound();
        migrated.writeTo(migratedRoot);
        SimpleAssert.that(migratedRoot.hasKey(PocketConstants.ESSENCE_CELL_ORDER), "旧档一次读写即升到新形状（★只升不降）");
        final PocketEssenceStore twice = PocketEssenceStore.readFrom(migratedRoot);
        for (int index = 0; index < legacyOrder.length; index++) {
            SimpleAssert.eq(index, twice.cellOf(legacyOrder[index]), "旧档迁移后第二次读也不重排（幂等，★否则每次读写都会漂一次）");
        }
    }

    /**
     * ★R78③：格序映射必须<b>服务端算 + 随现有 blob 同步</b>（两端各算各的就是 R32 的头号风险）。
     * <p>
     * 这里钉的是那根通道的编解码：三段式（点数 / 每格 tag / 溢出数），★下标一律是<b>格号</b>；
     * 无主格写空串、外来/畸形 blob 一律回落成"该格为 0 / 无主"而不是抛。
     */
    private static void essenceBlobCarriesCellOrderRoundTrip() {
        final int grid = PocketConstants.ESSENCE_DISPLAY_GRID;
        final int[] points = new int[grid];
        final String[] tags = new String[grid];
        tags[0] = "ignis";
        points[0] = 12;
        tags[2] = "aer";
        points[2] = 0; // ★有主但空着：格位保留、点数为 0（D-1 的空态就长这样）
        final String blob = NekoPocketPanel.encodeEssenceBlob(points, tags, 3);
        final NekoPocketPanel.EssenceView view = NekoPocketPanel.decodeEssenceBlob(blob, grid);
        SimpleAssert.eq(12, view.points[0], "点数按格号回来");
        SimpleAssert.eq("ignis", view.tags[0], "tag 按格号回来");
        SimpleAssert.eq("aer", view.tags[2], "第 2 格仍归 aer（★中间的空格不能把后面的格整体前移）");
        SimpleAssert.eq(0, view.points[2], "有主空格的点数是 0 ⇒ 显示侧据此撤内容层");
        SimpleAssert.eq(null, view.tags[1], "无主格解出 null");
        SimpleAssert.eq(3, view.unplaced, "溢出数原样回来");
        // 畸形输入一律回落，不得抛（面板不得因一条坏 blob 崩）
        final NekoPocketPanel.EssenceView broken = NekoPocketPanel.decodeEssenceBlob("abc;def", grid);
        SimpleAssert.eq(0, broken.points[0], "非数字 ⇒ 0");
        SimpleAssert.eq(0, broken.unplaced, "缺第三段 ⇒ 0");
        final NekoPocketPanel.EssenceView empty = NekoPocketPanel.decodeEssenceBlob(null, grid);
        SimpleAssert.eq(grid, empty.points.length, "★解出来的数组长度恒等于格数（不随 blob 条数伸缩）");
        SimpleAssert.eq(grid, empty.tags.length, "同上");
        final NekoPocketPanel.EssenceView shortBlob = NekoPocketPanel.decodeEssenceBlob("1,2;ignis,abc", grid);
        SimpleAssert.eq(1, shortBlob.points[0], "短 blob 前两段照读");
        SimpleAssert.eq(2, shortBlob.points[1], "同上");
        SimpleAssert.eq(null, shortBlob.tags[2], "缺的格回落无主（不抛、不读脏）");
        SimpleAssert.eq(0, shortBlob.unplaced, "缺第三段 ⇒ 0");
    }

    // ================================================================== R86（实机 6 条）两条新判据

    /**
     * ★R86（缺陷 5，改判 R78③「撤空不回收」）：出账清零 ⇒ 当场腾格，并且<b>旧档</b>里
     * "有格位、无库存"的历史空洞在读档时被折叠掉——否则玩家手上那份 R78③ 期间写出的档会永远
     * 顶着几格 {@code 0/256}，正是他报的那句话。
     */
    private static void essenceCellReleasedAndLegacyHoleFolds() {
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", 12);
        store.add("aer", 30);
        SimpleAssert.eq(0, store.cellOf("ignis"), "先占两格：ignis = 0");
        SimpleAssert.eq(1, store.cellOf("aer"), "aer = 1");
        SimpleAssert.eq(30, store.extract("aer", 999), "请求超过存量 ⇒ 按存量给，不报负数");
        SimpleAssert.eq(-1, store.cellOf("aer"), "★清零即腾格（用户原话「清空的源质对应位置就空出来」）");
        SimpleAssert.eq(null, store.tagAtCell(1), "归属表里那一行已置空 ⇒ 显示侧整格不画");
        // 部分出账<b>不</b>腾格：还剩点数就必須留在原格，否则"点掉一半格子全跑"
        store.add("terra", 9);
        store.extract("terra", 4);
        SimpleAssert.eq(1, store.cellOf("terra"), "★terra 拿到的正是 aer 腾出来的 1 格；还剩 5 点 ⇒ 格位不动");
        SimpleAssert.eq(-1, store.cellOf("aer"), "腾出去的格被新 tag 占走后 aer 仍是无格位（不会自己「回来」）");
        // ---- 旧档折叠：手搭一份"格位表里有 aer、库存里没有"的档（R78③ 期间的合法形状）----
        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);
        final NBTTagList holes = new NBTTagList();
        holes.appendTag(new NBTTagString("ignis"));
        holes.appendTag(new NBTTagString("aer"));
        holes.appendTag(new NBTTagString("terra"));
        root.setTag(PocketConstants.ESSENCE_CELL_ORDER, holes);
        final PocketEssenceStore again = PocketEssenceStore.readFrom(root);
        SimpleAssert.eq(0, again.cellOf("ignis"), "有货的归属照回来");
        SimpleAssert.eq(-1, again.cellOf("aer"), "★读档时把「有格位无库存」那一行折叠掉（不折叠则旧档里的 0/256 占位永远清不掉）");
        SimpleAssert.eq(2, again.assignedCellCount(), "折叠后占格数只数真的有货的那两个");
        // 折叠不能把中间的空位挤成重排：terra 必须还在它自己那一格
        SimpleAssert.eq(2, again.cellOf("terra"), "★折叠只撤那一行，不做整体前移（前移＝换一套格序）");
    }

    // ================================================================== ★R90 E1（S1/S2）：源质增量日志 + 单点置脏 + 终态回滚
    //
    // D2 缺陷链：扣点只改内存不置脏 ⇒ writeSessionToCarrier 的 isDirty 门禁放行早退 ⇒ 序列化不发生
    // ⇒ 承载栈 NBT 里点数原样、AE2 侧瓶已到手 = 净复制。修复面三件：增量日志（PocketInventory 的
    // recordEssenceDelta/essenceDeltas/clearEssenceDeltas + 对表基点）、置脏（drainEssence 的
    // markDirty）、终态回滚（writeSessionToCarrier 找不到承载栈 ⇒ 逆施回基线）。NekoPocketPanel
    // 本体不可在纯 JVM 构造（私有构造器要 PlayerInventoryGuiData/PanelSyncManager，且 data.getUsedItemStack
    // 需要 MUI2 宿主）⇒ Panel 侧断言全部走「PocketInventory 层等价组合 + 源码机检」两半，
    // 面板级驱动属实机项（本组各用例 javadoc 原位标注）。

    /**
     * ★E1-1：增量日志的<b>登记与对称性</b>——{@code recordEssenceDelta} 按 tag 累计代数和，
     * ± 两向登记相抵后条目消失；净 0 条目恒不落日志。
     * <p>
     * 序列刻意照 {@code Panel#drainEssence}/{@code performEssenceOut} 的生产形状：先在
     * {@code essence()} 上造成等量变更（extract/add），再登记同符号的 delta。基线先经一次
     * {@code clearEssenceDeltas} 起算（等价于持久化边界之后的起点；边界本身的判据在 E1-3 单独钉）。
     */
    private static void essenceDeltaRecordsAndSymmetry() {
        final PocketInventory inv = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            80,
            inv.essence()
                .putAll(singletonPoints("aer", 80)),
            "存量 80 点先入账");
        inv.clearEssenceDeltas();
        SimpleAssert.that(
            inv.essenceDeltas()
                .isEmpty(),
            "基线起算后日志为空");
        // 取出侧（drainEssence / performEssenceOut 的登记序列）
        SimpleAssert.eq(
            80,
            inv.essence()
                .extract("aer", 80),
            "取出 80");
        inv.recordEssenceDelta("aer", -80);
        final Map<String, Integer> drained = inv.essenceDeltas();
        SimpleAssert.eq(Integer.valueOf(-80), drained.get("aer"), "日志 == {aer: −80}");
        SimpleAssert.eq(1, drained.size(), "只有这一条");
        SimpleAssert.eq(
            Integer.valueOf(0),
            inv.essence()
                .get("aer"),
            "盘里确实空了");
        // 逆向：回补 +80（performEssenceOut 物化失败时的退点形状）⇒ 净 0 ⇒ 条目消失
        SimpleAssert.eq(
            80,
            inv.essence()
                .add("aer", 80),
            "回补 80");
        inv.recordEssenceDelta("aer", 80);
        SimpleAssert.that(
            inv.essenceDeltas()
                .isEmpty(),
            "★± 对称 ⇒ 净 0 条目不留在日志里");
        inv.clearEssenceDeltas();
        SimpleAssert.that(
            inv.essenceDeltas()
                .isEmpty(),
            "clear 后仍为空");
        // 钝化入参：0 增量与空 tag 都不落条目
        inv.recordEssenceDelta("aer", 0);
        inv.recordEssenceDelta("", 5);
        inv.recordEssenceDelta(null, 5);
        SimpleAssert.that(
            inv.essenceDeltas()
                .isEmpty(),
            "0 增量 / 空 tag / null ⇒ 一条都不落");
    }

    /**
     * ★E1-2：<b>对表兜底</b>——源质表的写原语是 {@code PocketEssenceStore} 自己的，通道下传
     * （{@code extractEssence} 的 {@code store.putAll}）、蒸馏入账、注入支都<b>绕过</b>
     * {@code recordEssenceDelta} 直改 store ⇒ 日志完整性由「store 现值 − 基点」的漂移并入兜底。
     * 恒等式：日志累计 ≡ store 现值 − 基线。打点与直改混在同一 tag 上不双计（打点同步前移基点）。
     */
    private static void essenceDeltaReconcilesUntappedStoreWrites() {
        final PocketInventory inv = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            80,
            inv.essence()
                .putAll(singletonPoints("ignis", 80)),
            "直改入账 80（不经 recordEssenceDelta）");
        SimpleAssert.eq(
            Integer.valueOf(80),
            inv.essenceDeltas()
                .get("ignis"),
            "★对表并入 +80（credited 也能被回滚看见）");
        SimpleAssert.eq(
            1,
            inv.essenceDeltas()
                .size(),
            "只有这一条");
        SimpleAssert.eq(
            Integer.valueOf(80),
            inv.essenceDeltas()
                .get("ignis"),
            "第二次读不双计（基点已前移）");
        inv.essence()
            .extract("ignis", 30);
        SimpleAssert.eq(
            Integer.valueOf(50),
            inv.essenceDeltas()
                .get("ignis"),
            "后续直改继续并入（80 − 30 = 50）");

        // 混账：打点的那笔与未打点的那笔合起来恰好等于「store − 基线」，不重不漏
        final PocketInventory mixed = PocketInventory.readFrom(null);
        mixed.essence()
            .putAll(singletonPoints("aer", 100));
        mixed.clearEssenceDeltas(); // 基线 = 100
        mixed.essence()
            .extract("aer", 20);
        mixed.recordEssenceDelta("aer", -20); // 打点同一笔（基点同步前移 ⇒ 对表不会二次并入）
        SimpleAssert.eq(
            Integer.valueOf(-20),
            mixed.essenceDeltas()
                .get("aer"),
            "打点的那笔就报 −20");
        mixed.essence()
            .extract("aer", 10); // 再来一笔不打点的
        SimpleAssert.eq(
            Integer.valueOf(-30),
            mixed.essenceDeltas()
                .get("aer"),
            "★未打点的 −10 由对表并入 ⇒ 累计 −30");
        SimpleAssert.eq(
            Integer.valueOf(
                mixed.essence()
                    .get("aer") - 100),
            mixed.essenceDeltas()
                .get("aer"),
            "★恒等式：日志累计 ≡ store 现值 − 基线（S2 回滚的守恒前提）");
    }

    /**
     * ★E1-3：<b>持久化边界清日志</b>——{@code writeTo} 成功后增量日志必须为空，否则 S2 的终态回滚
     * 会把<b>已落盘</b>的那部分变更也逆施掉（凭空造点/扣点）。{@code readFrom} 同为边界：重开的
     * 会话从零起算。负控：没有边界发生时日志不会自己消失。
     */
    private static void essenceDeltaClearsAtPersistenceBoundary() {
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.essence()
            .putAll(singletonPoints("aer", 64)); // 直改（对表会并入）
        SimpleAssert.eq(
            Integer.valueOf(64),
            inv.essenceDeltas()
                .get("aer"),
            "落盘前日志非空（对照）");
        final NBTTagCompound root = new NBTTagCompound();
        inv.writeTo(root);
        SimpleAssert.eq(
            Integer.valueOf(64),
            inv.essenceDeltas()
                .get("aer"),
            "Detached encoding retains the uncommitted journal");
        inv.committedTo(root);
        SimpleAssert.that(
            inv.essenceDeltas()
                .isEmpty(),
            "★writeTo 成功后日志清零（防回滚逆施已落盘变更）");
        // 落盘的 64 点真的在 NBT 里，且重开的会话从零起算
        final PocketInventory reopened = PocketInventory.readFrom(root);
        SimpleAssert.eq(
            64,
            reopened.essence()
                .get("aer"),
            "落盘的 64 点读得回");
        SimpleAssert.that(
            reopened.essenceDeltas()
                .isEmpty(),
            "★readFrom 也是边界 ⇒ 新会话从零起算");
        reopened.essence()
            .putAll(singletonPoints("ignis", 16)); // 新会话里的直改
        SimpleAssert.eq(
            Integer.valueOf(16),
            reopened.essenceDeltas()
                .get("ignis"),
            "新会话的变更照常入日志");
        final NBTTagCompound again = new NBTTagCompound();
        reopened.writeTo(again);
        reopened.committedTo(again);
        SimpleAssert.that(
            reopened.essenceDeltas()
                .isEmpty(),
            "再次落盘又清零");
        // 负控：没有任何边界发生时，日志不会自己消失
        final PocketInventory held = PocketInventory.readFrom(null);
        held.essence()
            .putAll(singletonPoints("terra", 24));
        SimpleAssert.eq(
            Integer.valueOf(24),
            held.essenceDeltas()
                .get("terra"),
            "没有边界就不会清（对照）");
    }

    /**
     * ★E1-4：<b>置Dirty 单点</b>（D2 缺陷本体）——{@code extract>0} 的扣点必须把 {@code dirty}
     * 翻起来，否则 {@code writeSessionToCarrier} 的 {@code isDirty} 门禁放行早退、序列化永远不发生。
     * <p>
     * ★断言降级说明（任务包允许的那一档）：{@code NekoPocketPanel} 在纯 JVM 不可构造（私有构造器
     * {@code NekoPocketPanel(PlayerInventoryGuiData, PanelSyncManager, UISettings)} 要 MUI2 宿主，
     * 既有套件也零先例）⇒ 面板级驱动（真 Panel + 真 SyncManager）属<b>实机项</b>。这里钉两半：
     * ①行为半边 = {@code PocketInventory} 层按 {@code drainEssence} 的生产序列组合断言
     * （extract&gt;0 + recordEssenceDelta + markDirty ⇒ dirty 翻转；0 取出不翻转）；②源码半边 =
     * {@code Panel#drainEssence} 方法体机检（扣点 → removed&gt;0 守卫 → 登记 → 置脏的行序）。
     */
    private static void drainMarksDirty() {
        PocketRuntimeSession session = modelRuntime();
        session.essence()
            .add("aer", 100);
        session.markDirty();
        session.persistFinal();
        SimpleAssert.eq(16, session.drainEssence("aer", 16), "actual runtime removes accepted points");
        SimpleAssert.that(
            session.inventory()
                .isDirty(),
            "accepted deduction marks the runtime dirty");
        SimpleAssert.eq(
            Integer.valueOf(-16),
            session.inventory()
                .essenceDeltas()
                .get("aer"),
            "actual deduction enters compensation journal");
        session.persistFinal();
        SimpleAssert.that(
            !session.inventory()
                .isDirty(),
            "successful persistence clears dirty state");
        SimpleAssert.eq(0, session.drainEssence("ignis", 16), "empty tag removes zero");
        SimpleAssert.that(
            !session.inventory()
                .isDirty(),
            "zero deduction never dirties the session");
    }

    /**
     * ★E1-5：<b>终态回滚</b>——「找不到承载栈」分支把增量日志逐 tag <b>逆施</b>回「最后一次成功
     * 落盘」的基线并清空日志；± 混合日志两侧都要回得去；日志空 ⇒ 零动作（幂等，driver 每拍重试
     * 不刷屏）。与 E1-4 同一条断言降级：{@code rollbackEssenceToPersistedBaseline} 是 Panel 的
     * 私有方法且 Panel 不可构造 ⇒ 行为半边钉「日志可逐 tag 逆施」的契约（Panel 回滚消费的正是它），
     * 接线与幂等守卫由源码半边机检，面板级驱动属实机项。
     */
    private static void authorityLossRetainsAcceptedInventory() {
        PocketRuntimeSession session = modelRuntime();
        session.essence()
            .add("aer", 100);
        session.essence()
            .add("ignis", 24);
        session.markDirty();
        session.persistFinal();
        session.drainEssence("aer", 40);
        session.essence()
            .add("ignis", 16);
        PocketCarrierIdentity.capture(session.carrierStack(), true);
        session.persistFinal();
        session.persistFinal();
        SimpleAssert.eq(
            60,
            session.essence()
                .get("aer"),
            "failed persistence retains the accepted withdrawal");
        SimpleAssert.eq(
            40,
            session.essence()
                .get("ignis"),
            "failed persistence retains the accepted deposit");
        SimpleAssert.that(
            session.inventory()
                .essenceDeltas()
                .size() == 2,
            "uncommitted deltas remain available");
        SimpleAssert.that(
            session.inventory()
                .isDirty(),
            "other pending state remains dirty");
    }

    /**
     * ★R91-④ 的<b>覆盖关系</b>半边：晶化源质仍 {@code CONSUMED}、<b>不退空壳</b>（R86 那条对晶继续成立），
     * 外加退件叠的<b>单堆上限截断</b>。
     * <p>
     * ★"瓶改判退还、晶不改"两条口径必须在代码里分得开 —— 这条用例就是防止 S2 的改判<b>串</b>到晶那一档：
     * 一旦有人把退件判据写成"是载体就退壳"，本用例的 {@code drainCalls == 0} 与 {@code refund == null}
     * 立刻变红（生产实现对晶恒返 {@code EMPTY}，退回来的会是一只"内容没清空却画成空壳"的危险态）。
     */
    private static void essenceIntakeCrystalStillConsumesNoShell() {
        // ---- ① 退件分派表本身（单源真值表；★负控证明它不是恒真）----
        SimpleAssert.that(PocketIntakeOps.refundsEmptyCarrier(TaumDistillRules.PHIAL_CAPACITY), "★瓶档 = 退空壳（R91-④ 改判）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketIntakeOps.refundsEmptyCarrier(TaumDistillRules.CRYSTAL_CAPACITY),
            "★晶档 = 不退（R86 对晶继续成立：TC 会随机重赋型）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketIntakeOps.refundsEmptyCarrier(TaumDistillRules.CAPACITY_UNKNOWN),
            "第三方罐：不退（本仓不在游标上销毁它，也不替它造壳）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketIntakeOps.refundsEmptyCarrier(TaumDistillRules.CAPACITY_NOT_A_CONTAINER),
            "非容器：不退（负控）");
        // ---- ② 走 intake 的晶档全链：入账、销毁、零退件、不碰抽干 ----
        final StubGate gate = new StubGate();
        final ItemStack crystals = stack(9);
        gate.putCrystal(crystals, TaumAspectAmounts.single("ignis", TaumDistillRules.CRYSTAL_CAPACITY));
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketEssenceIntake.Result result = PocketEssenceIntake.intake(crystals, store, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, result.outcome, "旧晶仍可溶回盘（C2 只读不产，识别面留着）");
        SimpleAssert.eq(9, result.points, "9 枚 × 1 点/枚（★退件改判没动计点）");
        SimpleAssert.eq(Boolean.FALSE, result.refundsCarrier(), "★晶不退壳");
        SimpleAssert.eq(null, result.refund, "★晶的 refund 恒 null（不是「退 0 只」那种含糊形状）");
        SimpleAssert.eq(0, gate.drainCalls, "★晶一支都不碰 drainContainer（生产实现对它恒返 EMPTY）");
        SimpleAssert.eq(9, store.get("ignis"), "点数照常进盘");
        // ---- ③ 退件叠的单堆上限截断（★不可达兜底，但必须有用例钉着它真的夹得住）----
        final StubGate bigGate = new StubGate();
        final ItemStack oversized = stack(100);
        SimpleAssert.eq(100, oversized.stackSize, "前置：假物品不夹堆叠（否则本档在钉一条假分支）");
        bigGate.putContainer(oversized, TaumAspectAmounts.single("ignis", 1));
        bigGate.splitContentFallback = TaumAspectAmounts.single("ignis", 1);
        final PocketEssenceStore bigStore = new PocketEssenceStore();
        final PocketIntakeOps.IntakeResult clamped = PocketIntakeOps.injectCarrierStack(oversized, bigStore, bigGate);
        SimpleAssert.that(clamped.drained(), "瓶档走抽干支（★不是 CONSUMED）");
        SimpleAssert.eq(100, clamped.points, "100 只 × 1 点 = 100 点入账（★截断只作用于玻璃本体，不动点数）");
        SimpleAssert.that(clamped.returnedCarrier != null, "瓶档必返退件");
        SimpleAssert.eq(
            clamped.returnedCarrier.getMaxStackSize(),
            clamped.returnedCarrier.stackSize,
            "★退件叠夹进单堆上限（超堆叠栈 TC/AE 都不认，宁可少退）");
        SimpleAssert.eq(100, oversized.stackSize, "★游标本体未被就地改");
        SimpleAssert.eq(100, bigStore.get("ignis"), "入账与退件互不改写");
    }

    /** ★R91-C：源质记忆闸的桩件（★判据必须可注入，否则零依赖套件只能拿恒不拦的假绿 = R59b 同族陷阱）。 */
    private static final class StubMemoryGate implements PocketEssenceIntake.MemoryGate {

        final List<String> seen = new ArrayList<>();
        boolean locked;

        @Override
        public boolean isMemoryLockedOtherThan(String tag) {
            seen.add(tag);
            return locked;
        }
    }

    /**
     * ★R91-⑤ 的记忆闸档位（源质入槽侧 + 物品落位侧，两侧同一条裁定）。
     * <p>
     * 三条口径一条都不能少：① 非 MEMORY ⇒ 不判（★BIND 与无属性格照旧，旧行为逐字不变）；
     * ② MEMORY + 已有载荷 ⇒ 只放"那一种东西"，逐字比身份；③ MEMORY 但还没有载荷（pending 记忆）⇒
     * 无立场执法 ⇒ 不拦。另钉：★三参旧形态不判这一道（既有回归用例零回退）、★拒收时盘与载体分毫未动
     * 且<b>不退壳</b>、★源质格的归属是动态的（{@code cellOf < 0} ⇒ 无处可挂 ⇒ 如实放行）。
     */
    private static void essenceIntakeMemoryGateStates() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        // ---- ① 源质入槽的四档：null 闸 / 放行闸 / 拦下闸 / pending ----
        final StubGate gate = new StubGate();
        gate.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials = stack(2);
        gate.putContainer(phials, TaumAspectAmounts.single("ignis", unit));
        // a) 三参旧形态 ⇒ 不判
        final PocketEssenceStore legacy = new PocketEssenceStore();
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.ACCEPTED,
            PocketEssenceIntake.intake(phials, legacy, gate).outcome,
            "★三参形态（旧回归用例的调用形状）不判记忆闸 ⇒ 行为与 R90 逐字一致");
        // b) 注 null 闸 ⇒ 与三参同形
        final PocketEssenceStore nullGate = new PocketEssenceStore();
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.ACCEPTED,
            PocketEssenceIntake.intake(phials, nullGate, gate, null).outcome,
            "四参但闸为 null ⇒ 同三参");
        // c) 闸返 false ⇒ 放行
        final StubMemoryGate pass = new StubMemoryGate();
        final PocketEssenceStore opened = new PocketEssenceStore();
        final PocketEssenceIntake.Result ok = PocketEssenceIntake.intake(phials, opened, gate, pass);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, ok.outcome, "记忆格记的就是这一种 ⇒ 入账");
        SimpleAssert.eq(2 * unit, ok.points, "★放行支的入账算术一字不改（记忆闸不掺算点数）");
        SimpleAssert.that(ok.refundsCarrier(), "★放行支仍退空壳（S2 的改判不受本闸影响）");
        SimpleAssert.eq(1, pass.seen.size(), "★闸被问过恰一次");
        SimpleAssert.eq("ignis", pass.seen.get(0), "★问的是【解出来的 tag】，不是格号或载体（判据要能对上归属）");
        // d) 闸返 true ⇒ 整笔拒收
        final StubMemoryGate locked = new StubMemoryGate();
        locked.locked = true;
        final PocketEssenceStore refused = new PocketEssenceStore();
        refused.add("ignis", 4);
        final int drainBefore = gate.drainCalls;
        final PocketEssenceIntake.Result hit = PocketEssenceIntake.intake(phials, refused, gate, locked);
        SimpleAssert
            .eq(PocketEssenceIntake.Outcome.MEMORY_LOCKED, hit.outcome, "★本格记的不是这一种 ⇒ 独立一态（★不得并成 NO_ROOM：修法不同）");
        SimpleAssert.eq(0, hit.points, "零点数");
        SimpleAssert.eq(null, hit.refund, "★拒收不退壳（什么都没溶，退壳就是造瓶）");
        SimpleAssert.eq(Boolean.FALSE, hit.refundsCarrier(), "同上 ⇒ 分派位为假");
        SimpleAssert.eq(Boolean.FALSE, hit.accepted(), "同上 ⇒ 未入账");
        SimpleAssert.eq(4, refused.get("ignis"), "★盘分毫未动");
        SimpleAssert.eq(2, phials.stackSize, "★游标载体分毫未动");
        SimpleAssert.eq(drainBefore, gate.drainCalls, "★连抽干都不问（预检在抽取之前，与 NO_ROOM 同形）");
        SimpleAssert.eq(1, locked.seen.size(), "★拦下之前也问过恰一次（问都没有就问出个 MEMORY_LOCKED ⇒ 桩件被绕过）");
        SimpleAssert.eq("gtit.pocket.essence.intake.memory_locked", hit.langKey(), "★新态必须有独立回执键（静默或复用别键 = 本次缺陷本身）");
        // ★正控：同一条 langKey() 判据在旧态上给出旧键 ⇒ 上面那条新键不是"恒返新键"读出来的
        final StubGate tight = new StubGate();
        tight.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack tooMany = stack(10);
        tight.putContainer(tooMany, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceStore nearlyFull = new PocketEssenceStore();
        nearlyFull.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 4);
        final PocketEssenceIntake.Result noRoom = PocketEssenceIntake.intake(tooMany, nearlyFull, tight, pass);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.NO_ROOM, noRoom.outcome, "前置：同一条四参入口仍能走到 NO_ROOM（★记忆闸没把别的态吃掉）");
        SimpleAssert.eq("gtit.pocket.essence.intake.no_room", noRoom.langKey(), "★正控：langKey() 认得旧态 ⇒ 新键那条读数不是空转");
        SimpleAssert.eq(
            5,
            PocketEssenceIntake.Outcome.values().length,
            "★五态封顶（NOT_CRYSTAL/NO_OWNER/NO_ROOM/MEMORY_LOCKED/ACCEPTED）；少一态 = 有人把记忆并进了别的态");
        SimpleAssert.eq(
            Boolean.FALSE,
            Boolean.valueOf(PocketEssenceIntake.Outcome.MEMORY_LOCKED == PocketEssenceIntake.Outcome.NO_ROOM),
            "★两态必须分开（那是两种失败，玩家看到的修法完全不同）");
        // ---- ② ★位表侧的真值表（L 的三条口径，物品与源质各一张）----
        final PocketFilterConfig cfg = new PocketFilterConfig();
        final String itemKey = PocketFilterConfig.itemKey(2621, 7, "AAA");
        cfg.add(5, new PocketFilterConfig.ItemFilter(5, 2621, 7, "AAA"));
        final String otherKey = PocketFilterConfig.itemKey(2621, 7, "BBB");
        // a) 非 MEMORY ⇒ 一律不放行（R84"声明格是抽取落点、不是玩家输入口"一字不改）
        for (int attr : new int[] { PocketConstants.GHOST_ATTR_NONE, PocketConstants.GHOST_ATTR_BIND }) {
            cfg.setAttr(Kind.ITEM, 5, attr);
            SimpleAssert.eq(
                Boolean.FALSE,
                cfg.allowsPlayerPlacement(Kind.ITEM, 5, itemKey),
                "★attr=" + attr + " ⇒ 声明格仍禁放置（同种东西也不行）");
        }
        // b) MEMORY + 载荷 ⇒ 逐字比身份
        cfg.setAttr(Kind.ITEM, 5, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.allowsPlayerPlacement(Kind.ITEM, 5, itemKey), "★记忆格放行「那一种东西」");
        SimpleAssert.eq(
            Boolean.FALSE,
            cfg.allowsPlayerPlacement(Kind.ITEM, 5, otherKey),
            "★同 item 不同 NBT ⇒ 拒（★比的是整条载荷键，不是 itemId）");
        SimpleAssert.eq(Boolean.FALSE, cfg.allowsPlayerPlacement(Kind.ITEM, 5, ""), "空键 ⇒ 拒（不得把「读不出身份」当成放行）");
        SimpleAssert.eq(Boolean.FALSE, cfg.allowsPlayerPlacement(Kind.ITEM, 5, null), "★null 键 ⇒ 拒（不得 NPE，也不得放行）");
        // c) pending 记忆（还没有载荷）⇒ 不拦（★无立场执法）
        cfg.setAttr(Kind.ITEM, 60, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert
            .that(cfg.allowsPlayerPlacement(Kind.ITEM, 60, itemKey), "★pending 记忆 ⇒ 第一件东西放得进去（否则 R91-b 的空格建档永远落不成）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, cfg.attrAt(Kind.ITEM, 60), "★attr 不因放行了就被吃掉（它还是记忆格）");
        // d) 源质支：比较粒度是 tag，★不是整条载荷键（typeId 是通道读数，换整合包就会变）
        cfg.add(2, new PocketFilterConfig.EssenceFilter(2, "essentia", "aer"));
        cfg.setAttr(Kind.ESSENCE, 2, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsTag(Kind.ESSENCE, 2, "aer"), "★同 tag ⇒ 放行");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsTag(Kind.ESSENCE, 2, "ignis"), "★异 tag ⇒ 整笔拒");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsTag(Kind.ESSENCE, 2, null), "★null tag ⇒ 拒（不得放行成「什么都收」）");
        SimpleAssert.eq(
            Boolean.FALSE,
            cfg.memoryAllowsTag(Kind.ESSENCE, 2, "essentia:aer"),
            "★不许把整键塞进来蒙混（比的是 tag 段，不是 contains）");
        cfg.setAttr(Kind.ESSENCE, 2, PocketConstants.GHOST_ATTR_BIND);
        SimpleAssert.that(cfg.memoryAllowsTag(Kind.ESSENCE, 2, "ignis"), "★非 MEMORY ⇒ 本闸根本不判（异 tag 也放行，拦不拦由别处决定）");
        // e) ★本格声明不是源质声明（档位串了）⇒ 乐观看"不拦"，不凭猜测销毁玩家的入槽
        cfg.setAttr(Kind.ITEM, 3, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsTag(Kind.ITEM, 3, "aer"), "★那一格不是源质声明 ⇒ 不拦（数据被改坏的形状）");
        cfg.setAttr(Kind.ESSENCE, 71, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsTag(Kind.ESSENCE, 71, "aer"), "★pending 记忆格（无载荷）⇒ 不拦");
        SimpleAssert.that(cfg.memoryAllowsTag(null, 2, "aer"), "★null 区域 ⇒ 不拦（attrAt 回落 NONE，不得 NPE）");
        // ---- ③ 接线半边：服务端确实把闸接上，且判据不在 handler 里抄第二份 ----
        final java.util.List<String> handler = guiPocketSource("NekoPocketServerHandler.java");
        if (handler == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒「记忆闸接线」的半边【未验】（★不是通过）");
            return;
        }
        final int start = methodStart(handler, "void performEssenceIntake(int clickedCell) {");
        SimpleAssert.that(start >= 0, "★入槽执行体必须还能按签名定位");
        final int end = methodEnd(handler, start);
        SimpleAssert
            .that(regionContainsCode(handler, start, end, "memoryAllowsTag("), "★handler 把结论问给那张位表（★自己判 attr 就是第二处真相）");
        SimpleAssert
            .that(regionContainsCode(handler, start, end, "cellOf("), "★源质格归属是【动态】的（R86 扣到 0 当场腾格）⇒ 必须现读 cellOf");
        SimpleAssert.eq(0, countRegionCode(handler, start, end, "attrAt("), "★handler 不直接读 attr（判据整条住在位表里）");
        SimpleAssert.that(regionContainsCode(handler, start, end, "intake("), "★四参形态真的是生产入口");
        // 物品支：PocketInventory 的 isItemValid 链
        final java.util.List<String> inventory = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (inventory == null) {
            System.out.println("[NOTE] 读不到 PocketInventory.java ⇒「L 的物品执法腿」半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(1, countCodeLinesIn(inventory, "allowsPlayerPlacement("), "★物品支只问那一条单源判据（恰 1 处）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(inventory, "attrAt("),
                "★PocketInventory 不直接读 attr 位表（判据整条住在位表里；★原文案误写成 handler，本条查的是本文件）");
            SimpleAssert.that(countCodeLinesIn(inventory, "contentKey(") >= 1, "★放行判据用的是与 NEI 拖入同一条键函数（不造第二种键式样）");
        }
    }

    /**
     * ★<b>R91-o（S6 审查收尾）：ACCEPTED 回执键按档分开的两面</b>。
     * <p>
     * 审查报的实害：晶档与瓶档共用 {@code intake.ok}，而那句括注只说"被溶掉的空瓶已退回游标"——
     * 晶档 {@code refund == null}（不退壳，R86 只对晶继续成立）⇒ 溶晶的玩家读到假话。
     * ① 半边＝真判据：瓶档给 {@code .ok.phial}、晶档给 {@code .ok.crystal}，★分档读的是
     * {@code Result#refundsCarrier()}（那张单源分派表的投影），不是第二处档位判定；
     * ② 半边＝成对门禁：旧键在两份 lang 与代码字面量里<b>两面归零</b>（不留注释尸），新键<b>两份各恰一条</b>，
     * 且★括注信息没有"撤了不给落点"——瓶档那句仍说退瓶、晶档那句改说"不退空壳"，两条各自对齐实现。
     */
    private static void essenceIntakeOkLangKeyPerCarrier() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        // ---- ① 瓶档：退了等量空壳 ⇒ .ok.phial ----
        final StubGate phialGate = new StubGate();
        phialGate.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials = stack(2);
        phialGate.putContainer(phials, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceIntake.Result filled = PocketEssenceIntake
            .intake(phials, new PocketEssenceStore(), phialGate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, filled.outcome, "前置：瓶档入账");
        SimpleAssert.that(filled.refundsCarrier(), "★正控：瓶档真的退了壳（下面那条键读数不是恒返 phial）");
        SimpleAssert.eq("gtit.pocket.essence.intake.ok.phial", filled.langKey(), "瓶档走 .ok.phial（括注说退瓶 = 与 refund 一致）");
        // ---- ① 晶档：整叠销毁、不退壳 ⇒ .ok.crystal（★同一条 langKey() 的第二档）----
        final StubGate crystalGate = new StubGate();
        crystalGate.splitContentFallback = TaumAspectAmounts.single("aer", 1);
        final ItemStack crystals = stack(6);
        crystalGate.putCrystal(crystals, TaumAspectAmounts.single("aer", 1));
        final PocketEssenceIntake.Result burned = PocketEssenceIntake
            .intake(crystals, new PocketEssenceStore(), crystalGate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, burned.outcome, "前置：晶档也入账（C2 只读支仍收）");
        SimpleAssert.eq(Boolean.FALSE, burned.refundsCarrier(), "★晶档不退空壳（R86 的不对称，本片的文案就是照这条写）");
        SimpleAssert.eq(
            "gtit.pocket.essence.intake.ok.crystal",
            burned.langKey(),
            "★晶档走 .ok.crystal：同一 ACCEPTED 态给出另一条键 ⇒ 分档判据真的在跑（★不是恒返 phial）");
        // ---- ② 旧键两面归零 + 新键两份各恰一条 ----
        final java.util.List<String> intake = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceIntake.java");
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (intake == null || zh == null || en == null) {
            System.out.println("[NOTE] 读不到 intake/zh/en 源文件 ⇒「intake.ok 分键」的源码半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(0, countCodeLinesIn(intake, "\"gtit.pocket.essence.intake.ok\""), "★旧键字面量在代码里归零（还留着就是分档没落地）");
        for (java.util.List<String> lang : Arrays.asList(zh, en)) {
            final String tag = lang == zh ? "zh_CN" : "en_US";
            SimpleAssert
                .eq(0, countCodeLinesIn(lang, "gtit.pocket.essence.intake.ok="), "★旧键行在 " + tag + " 归零（旧话不再对任何人说）");
            SimpleAssert
                .eq(1, countCodeLinesIn(lang, "gtit.pocket.essence.intake.ok.phial="), "新键 ok.phial 在 " + tag + " 恰一条");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(lang, "gtit.pocket.essence.intake.ok.crystal="),
                "新键 ok.crystal 在 " + tag + " 恰一条");
        }
        // ★正控：键行检法确实认得这一族（否则上面两条「恰 1」可以是空转读数）
        SimpleAssert.eq(1, countCodeLinesIn(zh, "gtit.pocket.essence.intake.no_room="), "★正控：同族旧键在 zh 读到恰 1 ⇒ 检法不空转");
        // ---- ③ 括注信息与实现对齐（撤了没给落点 = 删信息，这条门禁反过来钉「给了两个落点」）----
        final String zhPhial = langLineOrEmpty(zh, "gtit.pocket.essence.intake.ok.phial=");
        final String zhCrystal = langLineOrEmpty(zh, "gtit.pocket.essence.intake.ok.crystal=");
        final String enPhial = langLineOrEmpty(en, "gtit.pocket.essence.intake.ok.phial=");
        final String enCrystal = langLineOrEmpty(en, "gtit.pocket.essence.intake.ok.crystal=");
        SimpleAssert.that(zhPhial.contains("退回") && enPhial.contains("went back"), "瓶档文案仍说退瓶（与 refund 非空一致）");
        SimpleAssert.that(
            zhCrystal.contains("不退空壳") && enCrystal.toLowerCase()
                .contains("returns no empty shells"),
            "★晶档文案明说不退壳（与 refund == null 一致 ⇒ 玩家读到的是真话）");
        for (String line : Arrays.asList(zhPhial, zhCrystal, enPhial, enCrystal)) {
            SimpleAssert.that(line.contains("%d") && !line.contains("%s"), "★两条新键各只带一个 %d（占位形状与投递面同旧）");
        }
    }

    /**
     * ★<b>R91-q（S6 审查收尾，取证结论：审查员【判错】⇒ 不为改而改，把等价关系钉成用例）</b>。
     * <p>
     * 审查的疑点："入槽的记忆闸读 {@code cellOf(tag)} 而非玩家点击的那一格"，并给了修法"改成按点击格判定"。
     * 实读否证：入槽的<b>落点格</b>由载体自带 tag 经 {@code assignCell} 幂等决定（{@code PocketEssenceIntake}
     * 类 javadoc：「点击格只是手势锚点，服务端不读它——本类签名里没有格号，就是这条纪律的执行形态」），
     * ⇒ {@code cellOf(tag)} <b>恰等于那一笔源质真正落进的那一格</b>，也就是"本格只能放那一种东西"这条
     * 记忆<b>唯一该保护的格</b>。若按点击格判定：玩家点别的格 ⇒ 拦错对象（假拒），而落点格的记忆反而漏拦。
     * 本用例钉住这条等价关系与两个方向，★不改代码（改了就破 {@code assignCell} 幂等这条既有纪律）。
     */
    private static void essenceMemoryGateReadsLandingCell() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        // ---- ① 等价关系：落点格 = cellOf(tag) = 闸问的那一格（生产 lambda 同形：现读 cellOf）----
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("aer", 8);
        store.add("ignis", 8);
        final int landing = store.cellOf("ignis");
        SimpleAssert.that(landing >= 0, "前置：ignis 已有归属格（入槽不落新格 ⇒ 点击格无从参与）");
        final PocketFilterConfig cfg = new PocketFilterConfig();
        cfg.add(landing, new PocketFilterConfig.EssenceFilter(landing, "essentia", "ignis"));
        cfg.setAttr(Kind.ESSENCE, landing, PocketConstants.GHOST_ATTR_MEMORY);
        final StubGate gate = new StubGate();
        gate.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials = stack(2);
        gate.putContainer(phials, TaumAspectAmounts.single("ignis", unit));
        final int[] asked = { -2 };
        final PocketEssenceIntake.Result same = PocketEssenceIntake.intake(phials, store, gate, tag -> {
            final int cell = store.cellOf(tag);
            asked[0] = cell;
            return cell >= 0 && !cfg.memoryAllowsTag(Kind.ESSENCE, cell, tag);
        });
        SimpleAssert.eq(landing, asked[0], "★闸被问的那一格 = 该 tag 的归属格");
        SimpleAssert.eq(landing, store.cellOf("ignis"), "★入账之后归属不搬家 ⇒ 那一格就是真落点（闸没问错对象）");
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, same.outcome, "落点格记的就是这一种 ⇒ 放行");
        // ---- ② 反向（假想"改按点击格判"会造出的两处失守，本形状钉住它不发生）----
        // 记忆挂在<b>另一格</b>（记的是别的东西），玩家拎着 ignis 去点那一格 ⇒ 拦不拦仍只看落点格。
        final PocketEssenceStore other = new PocketEssenceStore();
        other.add("aer", 8);
        other.add("ignis", 8);
        final int ignisCell = other.cellOf("ignis");
        final int wrongCell = ignisCell == 0 ? 1 : 0;
        final PocketFilterConfig otherCfg = new PocketFilterConfig();
        otherCfg.add(wrongCell, new PocketFilterConfig.EssenceFilter(wrongCell, "essentia", "aer"));
        otherCfg.setAttr(Kind.ESSENCE, wrongCell, PocketConstants.GHOST_ATTR_MEMORY);
        final StubGate gate2 = new StubGate();
        gate2.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials2 = stack(2);
        gate2.putContainer(phials2, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceIntake.Result notAboutCursorCell = PocketEssenceIntake.intake(phials2, other, gate2, tag -> {
            final int cell = other.cellOf(tag);
            return cell >= 0 && !otherCfg.memoryAllowsTag(Kind.ESSENCE, cell, tag);
        });
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.ACCEPTED,
            notAboutCursorCell.outcome,
            "★别的格记着另一种 ⇒ 不拦这一笔（它落的是自己的归属格；改判成点击格就会假拒）");
        // 落点格记的是<b>另一种</b> ⇒ 真拦（执法面正是玩家直觉里"那一格只能放那一种"的那一格）
        final PocketFilterConfig locked = new PocketFilterConfig();
        locked.add(ignisCell, new PocketFilterConfig.EssenceFilter(ignisCell, "essentia", "terra"));
        locked.setAttr(Kind.ESSENCE, ignisCell, PocketConstants.GHOST_ATTR_MEMORY);
        final StubGate gate3 = new StubGate();
        gate3.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials3 = stack(2);
        gate3.putContainer(phials3, TaumAspectAmounts.single("ignis", unit));
        final int beforeRefuse = other.get("ignis");
        final PocketEssenceIntake.Result refused = PocketEssenceIntake.intake(phials3, other, gate3, tag -> {
            final int cell = other.cellOf(tag);
            return cell >= 0 && !locked.memoryAllowsTag(Kind.ESSENCE, cell, tag);
        });
        SimpleAssert.eq(PocketEssenceIntake.Outcome.MEMORY_LOCKED, refused.outcome, "★落点格记的是另一种 ⇒ 整笔拒收");
        SimpleAssert.eq(beforeRefuse, other.get("ignis"), "★拒收后盘分毫未动（基线 = 上一段 ACCEPTED 之后的现值）");
        // ---- ③ 接线半边：服务端只把"格"当现读 cellOf，入槽判定流签名里没有格号 ----
        final java.util.List<String> intake = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceIntake.java");
        final java.util.List<String> handler = guiPocketSource("NekoPocketServerHandler.java");
        if (intake == null || handler == null) {
            System.out.println("[NOTE] 读不到 intake / server handler ⇒「记忆闸读落点格」的接线半边【未验】（★不是通过）");
            return;
        }
        // ★★<b>R92-④ 改写本段</b>（原三条钉的是"点击格号<b>结构上</b>进不了服务端"，那是 R91-q 当时为
        // "闸只按落点格判"设计的执行形态）。D4 之后 arg <b>必须</b>进得来 —— 放置定档要按玩家实点的那一格
        // 建档 ⇒ 判据从"进不来"换成"<b>进来了，但只给定档用；记忆闸仍现读 cellOf(tag)</b>"。改写不删除。
        SimpleAssert
            .eq(0, countCodeLinesIn(intake, "int cell"), "★入槽判定流（PocketEssenceIntake）的签名里仍不含格号 ⇒ 闸的判据拿不到点击格，这条未被本号放宽");
        final int hStart = methodStart(handler, "void performEssenceIntake(int clickedCell) {");
        SimpleAssert.that(hStart >= 0, "★R92-④：入槽执行体现在<b>带</b>点击格 arg（旧形状无参 ⇒ 定档没有落点）");
        final int hEnd = methodEnd(handler, hStart);
        SimpleAssert.that(regionContainsCode(handler, hStart, hEnd, "cellOf("), "★闸问的是【现读】归属格（R86 扣到 0 当场腾格）");
        // ★本号最关键的那条分离：arg 首次被用必须排在记忆闸<b>之后</b>（否则"闸改按点击格判"就悄悄发生了）
        final int gateLine = firstCodeLineWith(handler, hStart, hEnd, "memoryAllowsTag(");
        final int argLine = firstCodeLineWith(handler, hStart + 1, hEnd, "clickedCell");
        SimpleAssert.that(
            gateLine >= 0 && argLine > gateLine,
            "★R92-④：clickedCell 的首次使用排在记忆闸之后（闸的判据未被点击格污染；读到 gate=" + gateLine + " arg=" + argLine + "）");
        final java.util.List<String> panelSrc = guiPocketSource("NekoPocketPanel.java");
        SimpleAssert.that(panelSrc != null, "★读得到 NekoPocketPanel.java（下一条分发形状判据的宿主）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panelSrc, "server.performEssenceIntake(arg);"),
            "★R92-④ 收口 R91-q：动作分发处把 arg 交给服务端（旧形状把 arg 丢了 ⇒ 定档与按点击格判都无从落笔）");
        SimpleAssert.eq(0, countCodeLinesIn(panelSrc, "performEssenceIntake();"), "★撤形状成对：丢 arg 的旧无参调用必须消失");
    }

    /**
     * ★R96 S1 验收 5（P-4 裁定的钉）：<b>源质读档钳制不吃 enabled 开关</b>。
     * <p>
     * {@code PocketEssenceStore.readFrom} 的逐条钳制若改吃 {@code installed ∧ enabled}，玩家
     * "关 STACK → 重开面板 → 关屏落盘"会把 {@code >256} 的 tag <b>就地削平 = 源质点数永久蒸发</b>。
     * 本用例钉两面：关 STACK 后读档钳制仍按 4096；而<b>同一张档</b>的物品尺子已经回 64 ⇒ 第二条就是防恒真
     * （否则"源质没动"只是因为开关压根没接上）。★这条不对称（物品尺吃开关、源质尺不吃）是 P-4 的原话。
     */
    private static void essenceCapNotDrivenBySwitch() {
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.STACK);
        PocketUpgradeSwitches.setOff(root, PocketUpgradeType.STACK, true);
        final PocketEssenceStore seed = new PocketEssenceStore();
        seed.setCapPerTag(() -> PocketConstants.essenceCapPerTag(true));
        SimpleAssert.eq(1000, seed.add("aer", 1000), "前置：升级档下 1000 点入得了账");
        seed.writeTo(root);
        // ---- ① 读档钳制走 installed ⇒ 1000 点原样读回，不被削成 256 ----
        final PocketInventory offInv = PocketInventory.readFrom(root);
        SimpleAssert.eq(
            1000,
            offInv.essence()
                .get("aer"),
            "★关 STACK ⇒ 读档钳制仍按 installed(4096) ⇒ >256 的 tag 不被削平");
        SimpleAssert.eq(
            1000,
            offInv.essence()
                .snapshot()
                .get("aer")
                .intValue(),
            "snapshot 同一读数");
        // ---- ② 同一张档的物品尺子确实吃了开关（否则①是恒真：开关根本没接上，源质当然也不动）----
        SimpleAssert.that(!offInv.storageStackUpgraded(), "★防恒真：同一个 off 位已经让 STACK 的合成谓词落 false ⇒ 源质那一腿「不落」是裁定，不是漏接");
        SimpleAssert.eq(
            64,
            offInv.storage()
                .getSlotLimit(0),
            "防恒真：中栏槽位上限真的回 64（执法点换了尺子）");
        SimpleAssert.eq(256, offInv.essenceCapPerTag(), "★运行期入账上限吃开关（关了新账按 256 收）；<b>只有读档钳制不吃</b> —— 这条不对称就是 P-4");
        // ---- ③ 往返一次不蒸发：关着开关开面板再关屏，点数还是 1000 ----
        offInv.writeTo(root);
        SimpleAssert.eq(
            1000,
            PocketInventory.readFrom(root)
                .essence()
                .get("aer"),
            "★落盘再读回仍 1000 ⇒ 没有「关一次削一次」的蒸发路径");
        final NBTTagCompound legacy = new NBTTagCompound();
        final PocketEssenceStore base = new PocketEssenceStore();
        base.setCapPerTag(() -> PocketConstants.essenceCapPerTag(true));
        base.add("aer", 1000);
        base.writeTo(legacy);
        boolean rejected = false;
        try {
            PocketInventory.readFrom(legacy);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        SimpleAssert.that(rejected, "Over-capacity legacy data is retained for recovery");
        SimpleAssert.eq(
            1000,
            (int) aspectsOf(legacy).getCompoundTagAt(0)
                .getShort(PocketConstants.ASPECT_AMOUNT),
            "Missing upgrades never truncate the saved resource");
    }

    /** ★源质格：拖入物必须含本格 tag 才算声明；不含 ⇒ 不收（不吃栈）。 */
    private static void essenceCellTagMatchRequired() {
        final ItemStack firelog = stack(1);
        final ItemStack vessel = stack(1);
        final ItemStack junk = stack(1);
        final StubGate gate = new StubGate()
            .putDistill(firelog, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 2 }))
            .putContainer(vessel, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 7 }));

        // 蒸馏产出命中（普通物品）与容器内容命中（罐/瓶）两条路都算"含该 tag"
        SimpleAssert.that(NekoEssenceGhostCell.carriesTag(firelog, "ignis", gate), "可蒸馏物含本格 ignis ⇒ 含");
        SimpleAssert.that(NekoEssenceGhostCell.carriesTag(vessel, "aer", gate), "源质容器含本格 aer ⇒ 含（R31 接口探测口径）");
        SimpleAssert.eq(
            Boolean.FALSE,
            NekoEssenceGhostCell.carriesTag(firelog, "aer", gate),
            "★拖来的东西不含本格 tag ⇒ 不含（不许把任意东西当源质声明）");
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(vessel, "ignis", gate), "★容器侧同理：只有 aer 的罐子声明不了 ignis 格");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(junk, "ignis", gate), "无源质物品 ⇒ 不含");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(firelog, null, gate), "本格无 tag ⇒ 不含");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(firelog, "", gate), "空 tag ⇒ 不含");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(null, "ignis", gate), "null 栈 ⇒ 不含");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(firelog, "ignis", null), "null 探针 ⇒ 不含");
    }

    /**
     * R71 附带修正：AE2 第三方通道的 id 是<b>该通道自取</b>的字符串，带命名空间冒号完全合法
     * （内置两枚是 item/fluid 无冒号，故这一形状只有 addon 侧会踩）。
     * 切分点取<b>最后</b>一个分隔符 ⇒ typeId 不被从中间切断、tag 不混入残段。
     */
    private static void essenceKeySurvivesNamespacedTypeId() {
        final String typeId = "thaumicessence:channel";
        final String key = PocketFilterConfig.essenceKey(typeId, "ignis");
        final PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey(key);
        SimpleAssert.that(parsed instanceof PocketFilterConfig.EssenceFilter, "带冒号的 typeId 仍可反解");
        final PocketFilterConfig.EssenceFilter essence = (PocketFilterConfig.EssenceFilter) parsed;
        SimpleAssert.eq(typeId, essence.typeId, "typeId 完整（indexOf 切法会只剩前段）");
        SimpleAssert.eq("ignis", essence.tag, "tag 不混入 typeId 残段");
        SimpleAssert.eq(key, essence.key(), "键逐字往返");
    }

}

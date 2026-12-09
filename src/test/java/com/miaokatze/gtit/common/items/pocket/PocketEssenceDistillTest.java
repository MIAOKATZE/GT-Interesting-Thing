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

public final class PocketEssenceDistillTest {

    private PocketEssenceDistillTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("distill_no_aspect_does_not_advance", PocketEssenceDistillTest::distillNoAspectDoesNotAdvance);
        cases.put("distill_all_or_nothing_keeps_item_and_store", PocketEssenceDistillTest::distillAllOrNothingKeepsBoth);
        cases.put("distill_path_never_sees_container", PocketEssenceDistillTest::distillPathNeverSeesContainer);
        cases.put("inject_vessel_drains_into_store", PocketEssenceDistillTest::injectVesselDrainsIntoStore);
        cases.put("inject_full_store_leaves_vessel_untouched", PocketEssenceDistillTest::injectFullStoreLeavesVesselUntouched);
        cases.put("inject_crystal_consumes_whole_stack_into_store", PocketEssenceDistillTest::injectCrystalConsumesWholeStack);
        cases.put("dual_phase_runs_inject_then_refill", PocketEssenceDistillTest::dualPhaseRunsInjectThenRefill);
        cases.put("inject_batch_no_longer_stops_on_full", PocketEssenceDistillTest::injectBatchNoLongerStopsOnFull);
        cases.put("inject_phase_rotation_fairness_across_batches", PocketEssenceDistillTest::injectPhaseRotationFairnessAcrossBatches);
        cases.put("inject_unknown_channel_kind_conservative_pair", PocketEssenceDistillTest::injectUnknownChannelKindConservativePair);
        cases.put("inject_no_essence_seat_still_surfaces_no_channel", PocketEssenceDistillTest::injectNoEssenceSeatStillSurfacesNoChannel);
        cases.put("refill_cursor_untouched_by_inject_phase", PocketEssenceDistillTest::refillCursorUntouchedByInjectPhase);
        cases.put("essence_declared_tag_keeps_cell_on_drain_and_fold", PocketEssenceDistillTest::essenceDeclaredTagKeepsCellOnDrainAndFold);
        cases.put("native_present_undeclared_routes_to_native", PocketEssenceDistillTest::nativePresentUndeclaredRoutesToNative);
        cases.put("declared_tag_not_injected_antiloop", PocketEssenceDistillTest::declaredTagNotInjectedAntiloop);
        cases.put("native_absent_declared_extract_no_channel", PocketEssenceDistillTest::nativeAbsentDeclaredExtractNoChannel);
        cases.put("extract_symmetric_carriers_from_units", PocketEssenceDistillTest::extractSymmetricCarriersFromUnits);
        cases.put("declaration_tag_carrier_truth_table", PocketEssenceDistillTest::declarationTagCarrierTruthTable);
        cases.put("pseudo_aspect_carrier_never_credited", PocketEssenceDistillTest::pseudoAspectCarrierIsNeverCredited);
        cases.put("essence_probe_uses_container_contract_only", PocketEssenceDistillTest::essenceProbeUsesContainerContractOnly);
        cases.put("declaration_tag_single_source_is_wired", PocketEssenceDistillTest::declarationTagSingleSourceIsWired);
        cases.put("intake_prefilter_truth_table", PocketEssenceDistillTest::intakePrefilterTruthTable);
        cases.put("tag_of_carrier_prefers_cell_then_payload", PocketEssenceDistillTest::tagOfCarrierPrefersCellThenPayload);
        cases.put("r100_distill_driver_classifies_via_common_intake_ops", PocketEssenceDistillTest::r100DistillDriverClassifiesViaCommonIntakeOps);
        TestRunner.run(PocketEssenceDistillTest.class, cases);
    }

    // ================================================================== R87 批 · 通道方向修复（A 切片）

    /**
     * ★R87-a：双相批的可测本体——一次 {@code runDualPhase} 调用里注入相与补满相都跑，
     * 合并成一份 Report 且批尾只发一次网络通知；{@code refillPhase=false}（激活时算好的那次）
     * 则补满相整相不跑。
     */
    private static void dualPhaseRunsInjectThenRefill() {
        final StubOps ops = new StubOps();
        ops.fillSources(6);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final PocketFilterConfig filters = new PocketFilterConfig();
        SimpleAssert.that(filters.add(3, item(3, 2622, 0, "")), "第 3 格声明要 i:2622:0:（与注入的 i:1:0: 不同键）");
        ops.extractable.put(
            filters.at(Kind.ITEM, 3)
                .key(),
            4);
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runDualPhase(bindings, new PocketRotationCursor(), filters, true, ops, 8);
        SimpleAssert.eq(10, report.transferred, "★两相累加：注入 6 + 补满 4");
        SimpleAssert.eq(2, report.pairsServed, "★R97 S2：注入相 1 对（只有 item 通道有兼容源）+ 补满相 1 对");
        SimpleAssert.eq(1, ops.announcements.size(), "★两相合并后批尾只 post 一次（R7）");
        final List<PocketChannelOps.Delta> posted = ops.announcements.get(0);
        SimpleAssert.eq(2, posted.size(), "两个不同载荷键各一条带符号 delta（+6 与 -4，同键才合并）");

        // refillPhase=false：同一会话、同一声明，纯推送形状 ⇒ 补满相整相不跑
        final StubOps pure = new StubOps();
        pure.fillSources(6);
        final PocketChannelRunner.Report pushOnly = PocketChannelRunner
            .runDualPhase(bindingsOf(CELL_A), new PocketRotationCursor(), filters, false, pure, 8);
        SimpleAssert.eq(0, pure.extractCalls.size(), "refillPhase=false ⇒ 一次都不 extract（R39b 单点保留的语义）");
        SimpleAssert.eq(6, pushOnly.transferred, "纯推送照常");
    }

    /**
     * ★R97 S2 用例 (b)：双源（物品 + 流体）多批轮转公平性——注入相起始序号每批 +1（mod 通道数），
     * pairLimit=1 时 N 批内（N = 通道数 3）每个有源通道都吃到<b>首对</b>（R87-b 起丢失的轮转在
     * 注入相恢复；BURST 语义不变——MAX_VALUE 一次穿完，起始位只是圈序）。批间游标在内存延续。
     */
    private static void injectPhaseRotationFairnessAcrossBatches() {
        final PocketRotationCursor cursor = new PocketRotationCursor();
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final List<String> firstServed = new ArrayList<>();
        for (int batch = 0; batch < CHANNELS.size(); batch++) {
            final StubOps ops = new StubOps();
            ops.addSource(0, "i:1:0:", 4, PocketChannelOps.SourceKind.ITEM);
            ops.addSource(1, PocketFilterConfig.fluidKey("water"), 200, PocketChannelOps.SourceKind.FLUID);
            // 生产形状：SHORT/瞬时都走 runDualPhase 的注入相（refillPhase=false = 纯推送）
            final PocketChannelRunner.Report report = PocketChannelRunner
                .runDualPhase(bindings, cursor, null, false, ops, 1);
            SimpleAssert.eq(1, report.pairsServed, "pairLimit=1：每批恰一对（无源的 essentia 不占对）");
            firstServed.add(ops.servedChannels.get(0));
        }
        SimpleAssert
            .eq(Arrays.asList("item", "fluid", "item"), firstServed, "★首对在 item/fluid 间轮转（essentia 无源被跳过不占轮转位）");
        SimpleAssert.eq("essentia", cursor.lastInjectStartOf(CELL_A), "注入相游标停在最后一批的起始位（内存延续）");

        // 反控：换无游标入口（runInjectBatch）⇒ 服务序恒从 0 起（确定性入口不读不推游标）
        final StubOps cursorless = new StubOps();
        cursorless.addSource(0, "i:1:0:", 4, PocketChannelOps.SourceKind.ITEM);
        cursorless.addSource(1, PocketFilterConfig.fluidKey("water"), 200, PocketChannelOps.SourceKind.FLUID);
        PocketChannelRunner.runInjectBatch(bindings, cursorless, 1, null);
        SimpleAssert.eq(Arrays.asList("item"), distinctServedChannels(cursorless), "无游标入口恒从 item 起（游标读数为前置）");
        SimpleAssert.eq("essentia", cursor.lastInjectStartOf(CELL_A), "无游标入口不推进注入相游标");

        // 三源齐 ⇒ 3 批一轮回到 item：起始位 mod 通道数推进（essentia 有源时也吃得到首对）
        final PocketRotationCursor three = new PocketRotationCursor();
        final List<String> threeFirst = new ArrayList<>();
        for (int batch = 0; batch < 3; batch++) {
            final StubOps ops = new StubOps();
            ops.essenceNativeRouting = true;
            EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "aer");
            try {
                ops.addSource(0, "i:1:0:", 4, PocketChannelOps.SourceKind.ITEM);
                ops.addSource(1, PocketFilterConfig.fluidKey("water"), 200, PocketChannelOps.SourceKind.FLUID);
                ops.addSource(
                    PocketConstants.FILTER_SLOT_UNSET,
                    PocketFilterConfig.essenceKey("", "aer"),
                    16,
                    PocketChannelOps.SourceKind.ESSENCE);
                PocketChannelRunner.runDualPhase(bindings, three, null, false, ops, 1);
            } finally {
                EssenceNativeChannelTestFixtures.unseedNativesForTest();
            }
            threeFirst.add(ops.servedChannels.get(0));
        }
        SimpleAssert.eq(Arrays.asList("item", "fluid", "essentia"), threeFirst, "★N=通道数批内每个有源通道都吃到首对（公平性）");

        // BURST（MAX_VALUE）语义不变：一次穿完所有有源通道（起始位只影响圈序，不影响覆盖面）
        final StubOps burst = new StubOps();
        burst.addSource(0, "i:1:0:", 4, PocketChannelOps.SourceKind.ITEM);
        burst.addSource(1, PocketFilterConfig.fluidKey("water"), 200, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report burstReport = PocketChannelRunner
            .runDualPhase(bindings, new PocketRotationCursor(), null, false, burst, Integer.MAX_VALUE);
        SimpleAssert.eq(2, burstReport.pairsServed, "瞬时一次穿完所有有源通道（BURST 语义零改）");
        SimpleAssert.eq(204, burstReport.transferred, "两路全量");
    }

    /**
     * ★R97 S2 用例 (c)：未知第三方通道的保守规则——{@code kindOfChannel} 返回 null（本仓不猜
     * 第三方通道吃哪种来源）时，只要快照里有<b>任意</b>来源，该通道就照常占对、照常被服务。
     * 保守的方向：宁可多占一对（配额上限不被未识别通道绕过），不因识别不了而放行超配额服务。
     */
    private static void injectUnknownChannelKindConservativePair() {
        final StubOps ops = new StubOps();
        ops.channels = Arrays.asList("gt_matter", "item");
        ops.fillSource(0, "i:1:0:", 7, PocketChannelOps.SourceKind.ITEM);
        SimpleAssert.eq(null, ops.kindOfChannel("gt_matter"), "前置：桩件镜像生产——未知 typeId ⇒ null");
        final PocketChannelRunner.Report report = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(Arrays.asList("gt_matter"), ops.servedChannels, "★未知通道吃到唯一配额（保守规则：有任意源即视为可投、照常占对）");
        SimpleAssert.eq(1, report.pairsServed, "pairLimit=1 对未知通道同样是硬上限");
        SimpleAssert.eq(0, report.transferred, "item 来源对未知通道无事可做（桩件门镜像真实成对早退）⇒ 本批零成交");

        // pairLimit=2 ⇒ 轮到 item 通道：未知通道占掉的那一对计入配额（上限没有被绕过）
        ops.fillSource(0, "i:1:0:", 7, PocketChannelOps.SourceKind.ITEM);
        ops.servedChannels.clear();
        final PocketChannelRunner.Report two = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 2, null);
        SimpleAssert.eq(Arrays.asList("gt_matter", "item"), ops.servedChannels, "未知通道先占一对，item 通道随后");
        SimpleAssert.eq(2, two.pairsServed, "★未知通道占的那一对计入 pairLimit（不因识别不了而白送）");
        SimpleAssert.eq(7, two.transferred, "item 通道随后照常成交");

        // 反向排他：只有未知通道 + 只有流体源 ⇒ 仍被服务（不是只有「同类」才投）
        final StubOps anyKind = new StubOps();
        anyKind.channels = Arrays.asList("gt_matter");
        anyKind.fillSource(0, PocketFilterConfig.fluidKey("lava"), 300, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report served = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), anyKind, 1, null);
        SimpleAssert.eq(Arrays.asList("gt_matter"), anyKind.servedChannels, "★只有未知通道 + 只有流体源 ⇒ 未知通道仍被服务");
        SimpleAssert.eq(1, served.pairsServed, "占对成立（1 对）");
    }

    /**
     * ★R97 S2（R90 E2 钉子的接住面）：源质来源在场、但这批<b>连一个能尝试它的席位都没走到</b>
     * （生产里即 ThE 缺席：channelIdsOf 只剩内建 item/fluid）⇒ 不烧对，但拒收必须面呈——
     * {@code essenceNoChannel>0}、进 {@code failures()}、回执映射 {@code gtit.pocket.receipt.no_channel}，
     * 不被「无源不占对」吞成 nothing_to_do（AUQ-①=B 的"拒收必须面呈"裁定不被本轮推翻）。
     */
    private static void injectNoEssenceSeatStillSurfacesNoChannel() {
        final StubOps ops = new StubOps();
        ops.channels = Arrays.asList("item", "fluid");
        ops.essenceNativeRouting = true;
        ops.fillSource(
            PocketConstants.FILTER_SLOT_UNSET,
            PocketFilterConfig.essenceKey("", "aer"),
            64,
            PocketChannelOps.SourceKind.ESSENCE);
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(0, report.pairsServed, "零对被服务（item/fluid 都无源可投、不占对）");
        SimpleAssert.eq(0, ops.injectCalls, "连一次 inject 都没发生（没有席位可试）");
        SimpleAssert.eq(1, report.essenceNoChannel, "★源质来源逐条面呈拒收（不烧对也不静默）");
        SimpleAssert.eq(1, report.noChannel, "同计数进 noChannel（receiptOfReport 读得到）");
        SimpleAssert.that(report.failures() > 0, "★进 failures()（「整批只有源质无处可上」不被吞成 nothing_to_do）");
        SimpleAssert.eq(
            "gtit.pocket.receipt.no_channel",
            NekoPocketPanel.receiptOfReport(report),
            "★回执映射到既有 no_channel 键（R90 E2 的钉子由「无席位面呈」接住）");

        // 负控：混合来源（物品 + 无席位源质）⇒ item 通道照常占对搬运，源质拒收照常面呈（不互斥）
        final StubOps mixed = new StubOps();
        mixed.channels = Arrays.asList("item", "fluid");
        mixed.essenceNativeRouting = true;
        mixed.addSource(0, "i:1:0:", 3, PocketChannelOps.SourceKind.ITEM);
        mixed.addSource(
            PocketConstants.FILTER_SLOT_UNSET,
            PocketFilterConfig.essenceKey("", "aer"),
            64,
            PocketChannelOps.SourceKind.ESSENCE);
        final PocketChannelRunner.Report mixedReport = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), mixed, Integer.MAX_VALUE, null);
        SimpleAssert.eq(1, mixedReport.pairsServed, "只有 item 席位占对");
        SimpleAssert.eq(3, mixedReport.transferred, "物品照常搬走");
        SimpleAssert.eq(1, mixedReport.essenceNoChannel, "源质拒收照常面呈（与物品成交并存）");
    }

    /**
     * ★R97 S2 用例 (d)：补满相回归零变化——注入相轮转只推进<b>注入相</b>游标；补满相读数
     * （{@code lastServedOf}）与补满相自己的推进（{@code next} 的下一跳）都不受注入活动影响。
     */
    private static void refillCursorUntouchedByInjectPhase() {
        final PocketRotationCursor cursor = new PocketRotationCursor();
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final PocketFilterConfig filters = new PocketFilterConfig();
        SimpleAssert.that(filters.add(0, item(0, 2621, 0, "")), "第 0 格声明");
        final StubOps refillOps = new StubOps();
        refillOps.extractable.put(
            filters.at(Kind.ITEM, 0)
                .key(),
            64);
        PocketChannelRunner.runRefillBatch(bindings, cursor, filters, refillOps, 1, 64);
        PocketChannelRunner.runRefillBatch(bindings, cursor, filters, refillOps, 1, 64);
        SimpleAssert.eq("fluid", cursor.lastServedOf(CELL_A), "前置：补满相游标推进到 fluid（item→fluid）");

        // 注入相带游标跑两批（双源、pairLimit=1）⇒ 注入相游标推进，补满相读数一动不动
        for (int batch = 0; batch < 2; batch++) {
            final StubOps ops = new StubOps();
            ops.addSource(0, "i:1:0:", 4, PocketChannelOps.SourceKind.ITEM);
            ops.addSource(1, PocketFilterConfig.fluidKey("water"), 200, PocketChannelOps.SourceKind.FLUID);
            PocketChannelRunner.runDualPhase(bindings, cursor, null, false, ops, 1);
        }
        SimpleAssert.eq("fluid", cursor.lastServedOf(CELL_A), "★注入相两批后补满相游标仍在 fluid（两张表独立）");
        SimpleAssert.eq("fluid", cursor.lastInjectStartOf(CELL_A), "注入相游标推进到 fluid 起始（item→fluid 两批）");

        // 补满相的下一跳不受注入活动影响：从 fluid 的后一个（essentia）继续
        final StubOps moreRefill = new StubOps();
        moreRefill.extractable.put(
            filters.at(Kind.ITEM, 0)
                .key(),
            64);
        PocketChannelRunner.runRefillBatch(bindings, cursor, filters, moreRefill, 1, 64);
        SimpleAssert.eq("essentia", cursor.lastServedOf(CELL_A), "★补满相下一跳 = essentia（fluid 的后继，不被注入相起始位污染）");
    }

    /**
     * ★R87 饿死收窄（行为面）：FULL 记失败后<b>跳过该来源继续</b>（旧形状一次就 break）；
     * LOST/NO_ACCESS（元件此刻给不出）仍停批顺延下一轮。
     */
    private static void injectBatchNoLongerStopsOnFull() {
        final StubOps full = new StubOps();
        full.capacity.put(CELL_A + "#item", 0);
        full.fillSources(8, 8);
        final PocketChannelRunner.Report stuffed = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), full, 1, null);
        SimpleAssert.eq(2, full.injectCalls, "★第一格 FULL 后第二格仍被尝试（旧形状 1 次即 break ⇒ 收窄后 2 次）");
        SimpleAssert.eq(2, stuffed.full, "两次满各自计数");
        SimpleAssert.eq(0, stuffed.transferred, "满当然是零成交");

        // LOST：仍停批
        final StubOps lost = new StubOps();
        lost.fillSources(8, 8);
        lost.forcedInject.put("i:1:0:", PocketReceipt.LOST);
        final PocketChannelRunner.Report halted = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), lost, 1, null);
        SimpleAssert.eq(1, lost.injectCalls, "★LOST 停批：后续来源不再被叫（顺延下一轮）");
        SimpleAssert.eq(1, halted.lost, "失联计数");
        SimpleAssert.eq(PocketReceipt.LOST, halted.lastReceipt, "回执是失联");

        // NO_ACCESS：与 LOST 同一档
        final StubOps locked = new StubOps();
        locked.fillSources(8, 8);
        locked.forcedInject.put("i:1:0:", PocketReceipt.NO_ACCESS);
        final PocketChannelRunner.Report denied = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), locked, 1, null);
        SimpleAssert.eq(1, locked.injectCalls, "★NO_ACCESS 同样停批");
        SimpleAssert.eq(1, denied.noAccess, "无权限计数");
    }

    // ------------------------------------------------------------------ D 批 · S7 蒸馏

    /** 无源质产物 ⇒ 不推进、不消耗（判据照 {@code TileAlchemyFurnace.canSmelt()}，R28/C4）。 */
    private static void distillNoAspectDoesNotAdvance() {
        final StubGate gate = new StubGate();
        final ItemStack rock = stack(1);
        gate.putDistill(rock, TaumAspectAmounts.EMPTY);
        final PocketEssenceStore store = new PocketEssenceStore();

        final PocketDistillDriver.Batch batch = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { rock, null }, gate, store);
        SimpleAssert.eq(Boolean.FALSE, batch.advanceable, "该物品不含源质 ⇒ 本轮不可推进");
        SimpleAssert.eq(Boolean.FALSE, batch.accepted, "★唯一消耗判据：不可推进必然不消耗");
        SimpleAssert.eq(0, batch.sourceCount, "没有格参与本轮");
        SimpleAssert.eq(0, batch.points, "零候选");
        SimpleAssert.eq(0, store.totalPoints(), "源质表分毫未动");
        SimpleAssert.eq(1, gate.aspectQueries.size(), "只问了那一个非容器格（null 格不问）");
        SimpleAssert.eq(rock, gate.aspectQueries.get(0), "问的就是格 0 的那一枚");

        // 全是空容器/空格 ⇒ 同样不推进（且一个 aspectsOf 都不该问）
        final PocketDistillDriver.Batch empty = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { null, null }, gate, store);
        SimpleAssert.eq(Boolean.FALSE, empty.advanceable, "12 格全空 ⇒ 不推进");
        SimpleAssert.eq(1, gate.aspectQueries.size(), "全空时不再产生新的 TC 侧调用");
    }

    /**
     * ★R29 + R83 A2：全有全无仍然不许"截断了还照扣物品"，但作用单位由<b>整轮</b>收到<b>一组物品</b>——
     * 放不下的一组零入账、零消耗，放得下的组照常入账（旧实现让放得下的组陪绑 = 玩家读到"什么都不发生"）。
     */
    private static void distillAllOrNothingKeepsBoth() {
        final StubGate gate = new StubGate();
        // ★R84：工作单位是<b>格</b>，两格就是两个落点；这里换 damage 只为了让桩件产物是两种 tag
        // （aer / ignis），不再承担旧 β 口径的"分组"语义。
        final ItemStack aerItem = stackDistill(2, 0);
        final ItemStack ignisItem = stackDistill(3, 1);
        gate.putDistill(aerItem, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 30 }));
        gate.putDistill(ignisItem, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 40 }));
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 30); // ignis 只剩 30 点空间 < 40 ⇒ 那格放不下

        final ItemStack[] slots = new ItemStack[] { aerItem, ignisItem };
        final PocketDistillDriver.Batch batch = PocketDistillDriver.planDistillBatch(slots, gate, store);
        SimpleAssert.that(batch.advanceable, "两格都可蒸");
        SimpleAssert.eq(1, batch.sourceCount, "★按<b>格</b>全有全无：只有放得下的 aer 那格参与本轮（R84）");
        SimpleAssert.eq(0, batch.sourceSlots[0], "扣件落点就是 aer 那一格");
        SimpleAssert.eq(Boolean.TRUE, batch.accepted, "aer 那格收得进 ⇒ 本轮推进");
        SimpleAssert.eq(Boolean.FALSE, batch.needsRoom, "有格建效 ⇒ 不判'停在满格不重跑'（否则倒计时被冻住）");
        SimpleAssert.eq(1, batch.discardedGroups, "★被放弃的<b>格</b>要留下读数（R83 偏差 3c 不得静默；单位 R84 起是格）");
        SimpleAssert.eq(40, batch.discardedPoints, "被放弃的点数 = ignis 那格的 40 点");
        SimpleAssert.eq(Boolean.FALSE, batch.candidates.containsKey("ignis"), "★放不下的一格整份不进候选（不做截断）");
        // 生产侧的消耗动作被 accepted 门住（见 PocketDistillDriver#runBatch 按 sourceSlots 逐组扣件）
        store.putAll(batch.candidates);
        SimpleAssert
            .eq(PocketConstants.ESSENCE_CAP_PER_TAG - 30, store.get("ignis"), "预检不过的那格 ⇒ ignis 零变化（★按符号读，抬上限不得让这条假绿）");
        SimpleAssert.eq(30, store.get("aer"), "放得下的那组整份入账");
        SimpleAssert.eq(2, slots[0].stackSize, "planDistillBatch 是纯函数：自己不吃件");
        SimpleAssert.eq(3, slots[1].stackSize, "★被放弃的那组一件都不消耗 ⇒ 不销毁价值");

        // 只有一格、且它是被"存量挤满格子"挡下 ⇒ 这才是可解卡的"停在满格不重跑"。
        // ★R84：越界样本按符号造（只留 20 点空间 < 40）；旧桩件写死 `add(ignis, 40)` 靠的是"40+40>64"，
        // 上限抬到 256 后那个前提<b>静默失效</b> ⇒ 这条会假绿成"没在钉满格支"。
        final PocketEssenceStore jammed = new PocketEssenceStore();
        jammed.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 20);
        final PocketDistillDriver.Batch wait = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { ignisItem }, gate, jammed);
        SimpleAssert.eq(Boolean.FALSE, wait.accepted, "一格都没收下");
        SimpleAssert.eq(Boolean.TRUE, wait.needsRoom, "取走晶化源质即解卡 ⇒ 仍按 R29 停在满格");
        SimpleAssert.eq(Boolean.FALSE, wait.overCap, "★这与'单件原量超上限'是两件事，不得混成一个状态");

        // 换成放得下的局面：三格两组（中间那格无可蒸物）⇒ 两组各扣一件、一次入账
        final PocketEssenceStore room = new PocketEssenceStore();
        final ItemStack[] two = new ItemStack[] { stackDistill(2, 2), stackDistill(2, 3), stackDistill(2, 4) };
        gate.putDistill(two[0], TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 20 }));
        gate.putDistill(two[2], TaumAspectAmounts.of(new String[] { "terra", "mortuus" }, new int[] { 5, 3 }));
        final PocketDistillDriver.Batch ok = PocketDistillDriver.planDistillBatch(two, gate, room);
        SimpleAssert.that(ok.accepted, "两组都放得下");
        SimpleAssert.eq(2, ok.sourceCount, "只有 2 组有产物参与（第 2 格无可蒸物不计）");
        SimpleAssert.eq(28, ok.points, "原量合计 20+5+3=28 点（R28：不是每 aspect +1；★β：也不乘 stackSize=2）");
        SimpleAssert.eq(2, ok.sourceSlots.length, "扣件落点数 = 组数（多出来的下标不存在 ⇒ 不会重复吃件）");
        SimpleAssert.eq(0, ok.discardedGroups, "没有组被放弃");
        SimpleAssert.eq(28, room.putAll(ok.candidates), "putAll 一次提交");
        SimpleAssert.eq(20, room.get("aer"), "aer 原量入账");
        SimpleAssert.eq(5, room.get("terra"), "terra 原量入账（多 tag 同物也按原量）");
    }

    /**
     * ★R44c（R63b 改述：<b>容器不得进入蒸馏判定路径</b>）的可执行版本：
     * 桩件记录每一次 {@code aspectsOf} 调用，断言容器格<b>从未</b>被问过产物。
     * <p>
     * 这条判据的真实危害（S2 点出）：{@code getBonusTags} 会把栈内已有源质并入结果 ⇒
     * 满瓶进蒸馏 = 内容被当产出重复计入，甚至与"免蒸馏注入"成回路。分流器在入口就把它判给注入支。
     */
    private static void distillPathNeverSeesContainer() {
        final StubGate gate = new StubGate();
        final ItemStack ore = stack(4);
        final ItemStack vessel = stack(5);
        gate.putDistill(ore, TaumAspectAmounts.of(new String[] { "metallum" }, new int[] { 6 }));
        // 容器里"已有" 40 点：若它进了蒸馏判定，就会被当成产出重复计入
        gate.putContainer(vessel, TaumAspectAmounts.of(new String[] { "aquamen" }, new int[] { 40 }));

        SimpleAssert.that(gate.isContainer(vessel), "桩件认定 vessel 是容器");
        SimpleAssert
            .eq(PocketSlots.IncomingAction.INJECT, PocketSlots.classifyIncoming(vessel, gate), "有内容的容器 ⇒ 判给注入支（不是蒸馏）");
        SimpleAssert.eq(PocketSlots.IncomingAction.DISTILL, PocketSlots.classifyIncoming(ore, gate), "普通物品 ⇒ 判给蒸馏支");

        final PocketDistillDriver.Batch batch = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { ore, vessel }, gate, new PocketEssenceStore());
        SimpleAssert.eq(0, gate.containerQueries, "★蒸馏判定从未问过任何容器的产物");
        SimpleAssert.eq(1, batch.sourceCount, "只有那枚普通物品参与本轮");
        SimpleAssert.eq(6, batch.points, "产量只有物品自身的 6 点，不含容器里的 40 点");
        SimpleAssert.eq(Boolean.FALSE, batch.candidates.containsKey("aquamen"), "容器内容没被重复计成产出");
        SimpleAssert.eq(0, gate.drainCalls, "蒸馏本轮不注入，所以 drainContainer 也不该被调");

        // ★R88：两条载体（现役的瓶 / C2 只读的旧晶）与第三方罐同样是容器 ⇒ 一律走注入支，不开第二条路（R63b）
        final ItemStack legacyCrystal = stack(6);
        final ItemStack phialStack = stack(2);
        // 旧晶：单件 1 点；瓶：单件 PHIAL_CAPACITY 点 —— 两条都不许进蒸馏判定
        gate.putCrystal(legacyCrystal, TaumAspectAmounts.single("ignis", TaumDistillRules.CRYSTAL_CAPACITY));
        gate.putContainer(phialStack, TaumAspectAmounts.single("ignis", TaumDistillRules.PHIAL_CAPACITY));
        PocketDistillDriver
            .planDistillBatch(new ItemStack[] { legacyCrystal, phialStack }, gate, new PocketEssenceStore());
        SimpleAssert.eq(0, gate.containerQueries, "★旧晶与瓶都绝不进入蒸馏判定路径（getBonusTags 会把栈内源质当产出重复计入）");
        SimpleAssert.eq(
            PocketSlots.IncomingAction.INJECT,
            PocketSlots.classifyIncoming(legacyCrystal, gate),
            "旧晶入格 = 注入支（同一分流器，C2 只改生产不改分流）");
        SimpleAssert.eq(
            PocketSlots.IncomingAction.INJECT,
            PocketSlots.classifyIncoming(phialStack, gate),
            "★现役载体（瓶）入格 = 注入支，与旧晶同一条分流器");
    }

    // ------------------------------------------------------------------ D 批 · R63 注入支

    /**
     * 容器入 12 格 ⇒ 当场排空进源质盘（原量、全有全无），容器本身非消耗（R40a）。
     * <p>
     * ★<b>R88 重挂</b>：载体由"第三方罐（一叠只有一份内容）"换成 <b>TC 安瓿瓶</b>后，
     * {@code PocketSlots#injectContainer} 的第 1 条实质修正把候选量算成
     * <b>单件点数 × 只数</b>（TC 的 {@code ItemEssence} 整叠共享一份 {@code AspectList}，
     * 一只满瓶写的是 {@code add(tag, 8)}）。旧断言把 15 点登记在 {@code stack(7)} 上、
     * 又期望总共进 15 点 —— 那在新口径下正是"静默吞 504 点"的形状。
     * 故本用例改为：<b>每只瓶装满（= {@code PHIAL_CAPACITY} 点）</b>、7 只 ⇒ 7 × 8 = 56 点。
     */
    private static void injectVesselDrainsIntoStore() {
        final StubGate gate = new StubGate();
        final ItemStack phials = stack(7);
        // 单件内容 = 一整瓶（两条 aspect 合计 PHIAL_CAPACITY 点），一叠 7 只
        final int perPhial = TaumDistillRules.PHIAL_CAPACITY;
        final int aerPart = perPhial - 3;
        gate.putContainer(phials, TaumAspectAmounts.of(new String[] { "aer", "ignis" }, new int[] { aerPart, 3 }));
        final PocketEssenceStore store = new PocketEssenceStore();

        final PocketSlots.IntakeResult result = PocketSlots.injectContainer(phials, store, gate);
        SimpleAssert.eq(PocketSlots.Intake.DRAINED, result.kind, "装得下 ⇒ 抽干并入账");
        SimpleAssert.eq(perPhial * 7, result.points, "★点数 = 单瓶 " + perPhial + " 点 × 7 只（旧口径只读一份 NBT ⇒ 这里会少算 6/7）");
        SimpleAssert.eq(1, gate.drainCalls, "抽干动作恰好一次（整叠一次抹掉，逐只会重复入账）");
        SimpleAssert.eq(aerPart * 7, store.get("aer"), "aer 按叠入账");
        SimpleAssert.eq(3 * 7, store.get("ignis"), "ignis 按叠入账");
        // ★R88 新增两个收尾字段的"整叠"形状：一只都没剩、也没分裂出第二份容器
        SimpleAssert.eq(null, result.returnedCarrier, "★整叠都被抽干 ⇒ returnedCarrier 留在 null（调用方按 R40a 退回原栈）");
        SimpleAssert.eq(null, result.remainder, "★一叠塞得下 ⇒ 没有余量要写回格子");
        SimpleAssert.that(!result.consumed(), "瓶是抽干不是销毁 ⇒ 调用方必须退回空壳（晶那条 C2 只读支才不退回）");
        SimpleAssert.eq(
            PocketSlots.IncomingAction.REJECT,
            PocketSlots.classifyIncoming(phials, gate),
            "排空后的容器再判一次 ⇒ REJECT（空壳不收，等玩家取走）");
        // 非消耗：容器还在玩家手里（注入执行只动源质，不动 stackSize，也不 return null）
        SimpleAssert.eq(7, phials.stackSize, "容器 stackSize 未变（R40a 非消耗；退回动作由槽位侧执行）");
        // 已经空了的容器不得被反复"注入"出东西来
        final PocketSlots.IntakeResult twice = PocketSlots.injectContainer(phials, store, gate);
        SimpleAssert.eq(PocketSlots.Intake.NOTHING, twice.kind, "空容器注入无事发生");
        SimpleAssert.eq(1, gate.drainCalls, "没有第二次抽干");
        SimpleAssert.eq(perPhial * 7, store.totalPoints(), "源质盘没被重复入账");
    }

    /** ★R29 的注入侧（★R88 重挂到单只瓶）：任一 tag 放不下 ⇒ 一只都不抽（容器分毫未动，{@code still.inject_full}）。 */
    private static void injectFullStoreLeavesVesselUntouched() {
        final StubGate gate = new StubGate();
        final int perPhial = TaumDistillRules.PHIAL_CAPACITY;
        final int aerPart = perPhial - 3;
        // ★刻意单只：一叠的场合由 inject_phial_stack_over_cap_fits_down_carrier_by_carrier 负责，
        // 这一条钉的是"连一只都塞不下"这个 STORE_FULL 出口（R88 起它是该态唯一的触发条件）
        final ItemStack phial = stack(1);
        gate.putContainer(phial, TaumAspectAmounts.of(new String[] { "aer", "ignis" }, new int[] { aerPart, 3 }));
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG); // ignis 到顶，但 aer 还有满格空间

        final PocketSlots.IntakeResult result = PocketSlots.injectContainer(phial, store, gate);
        SimpleAssert.eq(PocketSlots.Intake.STORE_FULL, result.kind, "任一 tag 放不下 ⇒ 整轮判满");
        SimpleAssert.eq(0, result.points, "零入账");
        SimpleAssert.eq(0, gate.drainCalls, "★容器分毫未动（预检在抽取之前）");
        SimpleAssert.eq(
            perPhial,
            gate.readContainer(phial)
                .total(),
            "★内容也分毫未动（还能原样取走）");
        SimpleAssert.eq(0, store.get("aer"), "收得进的那格也不进（全有全无，不留半份）");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG, store.get("ignis"), "原有值未被覆盖或截断（★按符号读，抬上限不得让这条假绿）");

        // 腾出空间后同一只瓶即可注入（证明卡住的原因是"放不下"而不是"容器被拒"）
        store.extract("ignis", 3);
        final PocketSlots.IntakeResult after = PocketSlots.injectContainer(phial, store, gate);
        SimpleAssert.eq(PocketSlots.Intake.DRAINED, after.kind, "腾出空间后注入成功");
        SimpleAssert.eq(perPhial, after.points, "整只瓶一次入账");
    }

    /**
     * ★R86（缺陷 2）：晶化源质放进 12 格 ⇒ <b>整叠消耗</b>入账，且不走 {@code drainContainer}、不退空壳。
     * <p>
     * ★如实标注本用例<b>测不到</b>什么（档案 r86-ret-capgap §E 的假绿警示）：真缺陷住在
     * {@code TaumBridge#drainAll} 对晶的那道早退里，而桩 gate 没有那条早退。这里钉的是<b>上层消耗支</b>
     * 的契约形状：点数 = 单件 amount × {@code stackSize}、结论是 {@code CONSUMED} 而非 {@code DRAINED}、
     * 预检失败分毫不动、以及晶这一支一次都不该去调 {@code drainContainer}（白调，生产侧恒返 EMPTY）。
     */
    private static void injectCrystalConsumesWholeStack() {
        final StubGate gate = new StubGate();
        final ItemStack crystals = stack(64);
        gate.putCrystal(crystals, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 1 }));
        final PocketEssenceStore store = new PocketEssenceStore();

        final PocketSlots.IntakeResult result = PocketSlots.injectContainer(crystals, store, gate);
        SimpleAssert.that(result.consumed(), "★晶走整叠消耗支，不是瓶那条抽干支 ⇒ " + result.kind);
        SimpleAssert.that(!result.drained(), "消耗支不得同时报 drained（调用方靠这两个比特分清「退回 / 销毁」）");
        SimpleAssert.eq(64, result.points, "★整叠 64 枚各计 1 点 = 64 点（漏乘 stackSize 只会进 1 点）");
        SimpleAssert.eq(64, store.get("ignis"), "点数按整叠入账");
        SimpleAssert.eq(0, gate.drainCalls, "★晶一支都不碰 drainContainer（生产实现对它恒返 EMPTY）");
        // 全有全无：单格上限只剩 3 点，10 枚晶进不去 ⇒ 一格都不动
        final StubGate tight = new StubGate();
        final ItemStack more = stack(10);
        tight.putCrystal(more, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 1 }));
        final PocketEssenceStore full = new PocketEssenceStore();
        full.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 3);
        final PocketSlots.IntakeResult rejected = PocketSlots.injectContainer(more, full, tight);
        SimpleAssert.eq(PocketSlots.Intake.STORE_FULL, rejected.kind, "装不下 ⇒ STORE_FULL（与瓶支同一条 R29 出口）");
        SimpleAssert
            .eq(PocketConstants.ESSENCE_CAP_PER_TAG - 3, full.get("ignis"), "★预检失败时源质表分毫未动（只够 3 点也不截断消耗，R45c/FIX-6）");
        // 换算本体单独钉：多 tag 按各自 amount × 叠数
        final Map<String, Integer> single = new LinkedHashMap<>();
        single.put("aer", 8);
        single.put("ignis", 3);
        final Map<String, Integer> scaled = PocketSlots.scaledByStackSize(single, 5);
        SimpleAssert.eq(40, scaled.get("aer"), "8 × 5");
        SimpleAssert.eq(15, scaled.get("ignis"), "3 × 5");
        SimpleAssert.eq(
            40,
            PocketSlots.scaledByStackSize(scaled, 0)
                .get("aer"),
            "★叠数非正按 ×1 计：既不抹零也不二次放大");
        SimpleAssert.eq(
            40,
            PocketSlots.scaledByStackSize(scaled, -7)
                .get("aer"),
            "负叠数同样按 ×1（外来入参不得造出负点数）");
        SimpleAssert.eq(
            2,
            PocketSlots.scaledByStackSize(scaled, 1)
                .size(),
            "放大只动值、不动条目数");
    }

    /**
     * ★R87-f（缺陷 4b）：声明保格谓词注入后——清零支：声明中的 tag 保留格位（空置+遮罩锚点不漂），
     * 未声明 tag 照旧 R86 腾格；再入账幂等落回<b>原格</b>。折叠支：{@code readFrom} 的旧档空洞折叠
     * <b>只对无声明的空洞生效</b>（"声明中清零但格位保留"从历史残留变成合法现役状态）。
     */
    private static void essenceDeclaredTagKeepsCellOnDrainAndFold() {
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", 12);
        store.add("aer", 30);
        store.setDeclaredTagProbe(tag -> "ignis".equals(tag));
        SimpleAssert.eq(0, store.cellOf("ignis"), "前置：ignis 占 0 格");
        SimpleAssert.eq(12, store.extract("ignis", 999), "声明格清零照常给点数");
        SimpleAssert.eq(0, store.get("ignis"), "amounts 摘除照旧");
        SimpleAssert.eq(0, store.cellOf("ignis"), "★声明中的 tag 保留格位（不再 R86 腾格）");
        SimpleAssert.eq("ignis", store.tagAtCell(0), "归属表那一行还在 ⇒ 该格空置 + 遮罩锚点不漂");
        SimpleAssert.eq(2, store.assignedCellCount(), "占格计数含空置的声明格");
        // 未声明 tag 照旧腾格（R86 逐字保留）
        SimpleAssert.eq(30, store.extract("aer", 999), "未声明格清零照常给点数");
        SimpleAssert.eq(-1, store.cellOf("aer"), "★未声明 tag 清零仍腾格");
        // ---- 折叠支：先落一份「声明中清零、格位保留」的档（此刻 ignis = 0 点且仍占 0 格）----
        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);
        final PocketEssenceStore kept = PocketEssenceStore.readFrom(root, tag -> "ignis".equals(tag));
        SimpleAssert.eq(0, kept.cellOf("ignis"), "★readFrom 折叠 × 声明 ⇒ 保留（合法现役状态不被吃掉）");
        final PocketEssenceStore folded = PocketEssenceStore.readFrom(root);
        SimpleAssert.eq(-1, folded.cellOf("ignis"), "readFrom 折叠 × 无声明（null 谓词）⇒ 照折（R86 行为逐字一致）");
        // 再入账幂等落回原格（遮罩归位的主路径从此恒命中）
        store.add("ignis", 5);
        SimpleAssert.eq(0, store.cellOf("ignis"), "★同 tag 再入账经 assignCell 幂等支落回原格");
        // 无声明谓词在场时，未声明 tag 的历史空洞同样照折（只对声明开例外，不对折叠整体放水）
        final NBTTagCompound legacy = new NBTTagCompound();
        final PocketEssenceStore seeded = new PocketEssenceStore();
        seeded.add("ignis", 12);
        seeded.writeTo(legacy);
        final NBTTagList holes = new NBTTagList();
        holes.appendTag(new NBTTagString("ignis"));
        holes.appendTag(new NBTTagString("terra"));
        legacy.setTag(PocketConstants.ESSENCE_CELL_ORDER, holes);
        final PocketEssenceStore mixed = PocketEssenceStore.readFrom(legacy, tag -> "ignis".equals(tag));
        SimpleAssert.eq(0, mixed.cellOf("ignis"), "有货的归属照回来");
        SimpleAssert.eq(-1, mixed.cellOf("terra"), "★无声明的历史空洞（terra）折叠不因谓词在场而放水");
    }

    /**
     * ★E2-6：<b>原生在场 + 未声明</b> ⇒ 注入只到原生 typeId、moved&gt;0——种子在场时
     * {@code nativeChannelTypeId}（声明侧单源）返回该通道 id；且种子<b>不弱化</b>内建排除
     * （探针与单源换算件零种子引用、exclusion 在容器认门口之前——源码机检；测试 JVM 里
     * AE2 的类型单例不可触达，见节注释②③）。Runner 级（★R97 S2 后）：只有原生席位占对并成交，
     * delta 的通道段 = 原生 typeId，非原生两席位「无源可投不占对」整批不被服务（零拒收计数）。
     */
    private static void nativePresentUndeclaredRoutesToNative() {
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "aer");
        try {
            // 生产单源（声明侧读的那个方法）：种子在场 ⇒「在场」列可驱动（未种子时不可调——见节注释②）
            SimpleAssert.eq(
                NATIVE_TEST_TYPE_ID,
                EssenceNativeChannels.nativeChannelTypeId("aer"),
                "原生在场 ⇒ 第一条源质原生通道 id（声明侧单源的读数，e:essentia:aer 的 typeId 段就从这来）");
            // 直接可驱动的探针入参形态：空类型恒 null
            SimpleAssert.eq(null, EssenceNativeChannels.nativeProbe(null, "aer"), "空类型 ⇒ 探针恒 null");
            // 种子不弱化内建排除（源码机检：exclusion 在换算口之前、探针方法体零种子引用）
            assertNativeProbeExclusionPinned();
            // Runner 级（未声明 = 纯推送；70 点 ⇒ C1 整瓶粒度搬 64、6 点零头留盘）
            final StubOps ops = new StubOps();
            ops.essenceNativeRouting = true;
            ops.fillSource(
                PocketConstants.FILTER_SLOT_UNSET,
                PocketFilterConfig.essenceKey("", "aer"),
                70,
                PocketChannelOps.SourceKind.ESSENCE);
            final PocketChannelRunner.Report report = PocketChannelRunner
                .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, null);
            // ★R97 S2：快照里只有源质来源 ⇒ item/fluid 两席位「无源可投不占对」整批被跳过
            // （不再被服务、也就不再各记一次拒收），只有原生那一对被服务并成交。
            SimpleAssert.eq(1, report.pairsServed, "只有原生席位占对（item/fluid 无源质来源可投，不占对）");
            SimpleAssert.eq(64, report.transferred, "★moved>0：70 点按整瓶粒度搬 64（6 点零头留盘，C1）");
            SimpleAssert.eq(0, report.essenceNoChannel, "非原生两席位本批根本没被服务 ⇒ 零拒收计数");
            SimpleAssert.eq(0, report.noChannel, "noChannel 同为零（receiptOfReport 的读数面）");
            SimpleAssert.eq(1, ops.announcements.size(), "批尾一次通知");
            final List<PocketChannelOps.Delta> posted = ops.announcements.get(0);
            SimpleAssert.eq(1, posted.size(), "只有一条 delta（原生那一对成交）");
            SimpleAssert.eq(NATIVE_TEST_TYPE_ID, posted.get(0).typeId, "★delta 的通道段 = 原生 typeId（inject 只到原生）");
            SimpleAssert.eq(PocketFilterConfig.essenceKey("", "aer"), posted.get(0).contentKey, "载荷键原样（e::aer）");
            SimpleAssert.eq(64L, posted.get(0).amount, "带符号 +64");
            SimpleAssert.eq(
                "gtit.pocket.receipt.ok",
                NekoPocketPanel.receiptOfReport(report),
                "★R97 S2：搬了且零拒收（非原生席位不再被白试）⇒ ok（回执链可读）");
        } finally {
            EssenceNativeChannelTestFixtures.unseedNativesForTest();
        }
    }

    /**
     * ★E2-8：<b>已声明 tag 不进注入相</b>（反成环铁律在 R90 路由世界里的延伸）——原生通道在场时，
     * 与声明同 tag 的源质来源仍被整条剔除（不是拒收、不产生任何计数），异 tag 照常经原生通道搬走。
     * 参照既有 {@code anti_loop_essence_matches_by_tag_not_raw_key} 的形态，把「剔除」与「路由命中」
     * 叠在同一批里钉：原生通道的出现不得给永动环开新门。
     */
    private static void declaredTagNotInjectedAntiloop() {
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "aer");
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "ignis");
        try {
            final StubOps ops = new StubOps();
            ops.essenceNativeRouting = true;
            ops.addSource(
                PocketConstants.FILTER_SLOT_UNSET,
                PocketFilterConfig.essenceKey("", "aer"),
                64,
                PocketChannelOps.SourceKind.ESSENCE);
            ops.addSource(
                PocketConstants.FILTER_SLOT_UNSET,
                PocketFilterConfig.essenceKey("", "ignis"),
                64,
                PocketChannelOps.SourceKind.ESSENCE);
            final PocketFilterConfig filters = new PocketFilterConfig();
            SimpleAssert.that(
                filters.add(9, new PocketFilterConfig.EssenceFilter(9, NATIVE_TEST_TYPE_ID, "aer")),
                "声明第 9 格补 aer（typeId = 原生通道）");
            final PocketChannelRunner.Report report = PocketChannelRunner
                .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, filters);
            SimpleAssert.that(
                !ops.servedKeys.contains(PocketFilterConfig.essenceKey("", "aer")),
                "★已声明的 aer 从未被投递（按 tag 语义剔除）");
            SimpleAssert.that(ops.servedKeys.contains(PocketFilterConfig.essenceKey("", "ignis")), "未声明的 ignis 照常进注入相");
            SimpleAssert.eq(64, report.transferred, "ignis 64 点经原生通道搬走");
            // aer 是「整条剔除」而不是「拒收」；★R97 S2：item/fluid 席位无源可投不占对也不被试
            // ⇒ 拒收计数归零（旧计数 2 = ignis 在非原生两席位各被拒一次）
            SimpleAssert.eq(0, report.essenceNoChannel, "★aer 零拒收计数（剔除 ≠ 拒收；ignis 只经原生席位成交）");
            SimpleAssert.eq(1, ops.announcements.size(), "批尾一次通知");
            final List<PocketChannelOps.Delta> posted = ops.announcements.get(0);
            SimpleAssert.eq(1, posted.size(), "只有 ignis 一条 delta");
            SimpleAssert.eq(
                PocketFilterConfig.essenceKey("", "ignis"),
                posted.get(0).contentKey,
                "★delta 里没有 aer 的条目（推出去一拍、按声明抽回来一拍 = 永动环）");
            SimpleAssert.eq(NATIVE_TEST_TYPE_ID, posted.get(0).typeId, "ignis 走的也是原生通道");
        } finally {
            EssenceNativeChannelTestFixtures.unseedNativesForTest();
        }
    }

    /**
     * ★E2-9：<b>原生缺席 + 已声明</b> ⇒ 抽取侧 {@code EssenceFilter} 的 {@code NO_CHANNEL}
     * 同计数（下传对称）：{@code essenceNoChannel>0}、进 {@code failures()}、回执映射到
     * {@code gtit.pocket.receipt.no_channel}；非源质声明的 {@code NO_CHANNEL} 不进这一档（单列）。
     * 源码半边：{@code essenceStackFor} 的物品通道特判已删（换不出探针 ⇒ 每次 NO_CHANNEL，
     * 旧档 {@code e:item:} 死声明经此非静默收口）。
     */
    private static void nativeAbsentDeclaredExtractNoChannel() {
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final PocketFilterConfig filters = new PocketFilterConfig();
        final PocketFilterConfig.EssenceFilter declared = new PocketFilterConfig.EssenceFilter(
            5,
            NATIVE_TEST_TYPE_ID,
            "aer");
        SimpleAssert.that(filters.add(5, declared), "声明第 5 格补 aer（typeId = 原生通道的形状）");
        final StubOps ops = new StubOps();
        ops.forcedExtract.put(declared.key(), PocketReceipt.NO_CHANNEL); // 生产：换不出探针 ⇒ NO_CHANNEL
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runRefillBatch(bindings, null, filters, ops, 8, 64);
        SimpleAssert.eq(1, ops.extractCalls.size(), "该声明被叫到");
        SimpleAssert.eq(0, report.transferred, "零成交");
        SimpleAssert.eq(1, report.essenceNoChannel, "★抽取侧同计数（下传对称：源质声明的 NO_CHANNEL 单列）");
        SimpleAssert.eq(1, report.noChannel, "同计数进 noChannel");
        SimpleAssert.that(report.failures() > 0, "★进 failures()");
        SimpleAssert.eq("gtit.pocket.receipt.no_channel", NekoPocketPanel.receiptOfReport(report), "★回执键同一条（拒收必须面呈）");
        // 对照：非源质声明的 NO_CHANNEL 不进 essenceNoChannel（单列语义，不并档）
        final PocketFilterConfig mixed = new PocketFilterConfig();
        final PocketFilterConfig.Filter itemDecl = item(1, 2621, 0, "");
        final PocketFilterConfig.EssenceFilter essenceDecl = new PocketFilterConfig.EssenceFilter(
            6,
            NATIVE_TEST_TYPE_ID,
            "ignis");
        SimpleAssert.that(mixed.add(1, itemDecl), "混一条物品声明");
        SimpleAssert.that(mixed.add(6, essenceDecl), "再混一条源质声明");
        final StubOps mixedOps = new StubOps();
        mixedOps.forcedExtract.put(itemDecl.key(), PocketReceipt.NO_CHANNEL);
        mixedOps.forcedExtract.put(essenceDecl.key(), PocketReceipt.NO_CHANNEL);
        final PocketChannelRunner.Report mixedReport = PocketChannelRunner
            .runRefillBatch(bindings, null, mixed, mixedOps, 8, 64);
        SimpleAssert.eq(2, mixedReport.noChannel, "两条各计一次 noChannel（不停批）");
        SimpleAssert.eq(1, mixedReport.essenceNoChannel, "★essenceNoChannel 只收源质那条（物品的不并进来）");
        // 源码半边：essenceStackFor 无内建特判（物品通道兜底删除的判据面）
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (essenceOps == null) {
            System.out
                .println("[NOTE] 读不到 PocketEssenceChannelOps.java ⇒「essenceStackFor 无特判」的源码半边【未验】（★不是通过；上面的行为半边照验）");
            return;
        }
        final int stackForStart = methodStart(essenceOps, "private static IAEStack<?> essenceStackFor(");
        final int stackForEnd = methodStart(essenceOps, "static int carriersFromUnits(");
        SimpleAssert.that(stackForStart >= 0 && stackForEnd > stackForStart, "定位 essenceStackFor");
        SimpleAssert.that(
            regionContainsCode(essenceOps, stackForStart, stackForEnd, "channelStackFromContainer("),
            "★R91-③：换算只委派 EssenceNativeChannels 的容器契约单源（上传侧与探针倍率同源）");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(essenceOps.subList(stackForStart, stackForEnd), "convertStackFromItem("),
            "★旧的非容器换算口在 essenceStackFor 里消失（R90 判据不得还魂）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, stackForStart, stackForEnd, "AEItemStack"),
            "★无 AEItemStack 特判（旧物品通道兜底不得还魂）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, stackForStart, stackForEnd, "ITEM_STACK_TYPE"),
            "★无内建物品通道分支（换不出 ⇒ null ⇒ NO_CHANNEL）");
    }

    /**
     * ★E2-10：<b>下传对称的折算</b>——{@code extractEssence} 消费源质原生通道时，
     * {@code carriersFromUnits}/{@code unitsForCarriers} 以<b>探针读数</b>为唯一倍率成立：
     * 零头留元件、只数不超请求、回乘不超可得量、且「再多一只就装不下」（最大整瓶数）。
     * 倍率由对应 mod 的容器换算（{@code getStackFromContainerItem}）决定、本仓不写死 ⇒ 这里取 250（第三方实测值的
     * 形状，与 8 无关——钉的是算术与接线，不是某个具体倍率）。源码半边：注入与抽取两侧的
     * {@code unit} 都读自各自的探针换算（门与倍率同源，不造第二只探针）。
     */
    private static void extractSymmetricCarriersFromUnits() {
        final long unit = 250L; // 1 只满瓶折 250 通道单位（第三方决定，本仓不写死）
        SimpleAssert.eq(3, PocketEssenceChannelOps.carriersFromUnits(3 * unit + 7, unit, 8), "3 瓶余 7 单位 ⇒ 3 只（零头留元件侧）");
        SimpleAssert.eq(0, PocketEssenceChannelOps.carriersFromUnits(unit - 1, unit, 8), "不足一瓶 ⇒ 0（不为凑零头造半瓶）");
        SimpleAssert.eq(
            2,
            PocketEssenceChannelOps.carriersFromUnits(Long.MAX_VALUE / 4, unit, 2),
            "wantCarriers 上界自缚（请求多少就至多多少）");
        SimpleAssert.eq(3L * unit, PocketEssenceChannelOps.unitsForCarriers(3, unit), "逆运算与取整口径一致");
        SimpleAssert.eq(0L, PocketEssenceChannelOps.unitsForCarriers(0, unit), "非正数一律 0");
        // 最大整瓶数 + 回乘不超可得量（「抽了放不下」的唯一防线）
        final long available = 3 * unit + 249;
        final int carriers = PocketEssenceChannelOps.carriersFromUnits(available, unit, 8);
        SimpleAssert.eq(3, carriers, "available = 3 瓶 + 249 单位 ⇒ 恰 3 只");
        SimpleAssert.that(
            PocketEssenceChannelOps.unitsForCarriers(carriers, unit) <= available,
            "回乘不超可得量（" + PocketEssenceChannelOps.unitsForCarriers(carriers, unit) + " <= " + available + "）");
        SimpleAssert.that(
            PocketEssenceChannelOps.unitsForCarriers(carriers + 1, unit) > available,
            "★再多一只就装不下（最大整瓶数，零头必须留在元件侧）");
        for (long avail = 0; avail < 2_000; avail += 37) {
            final int whole = PocketEssenceChannelOps.carriersFromUnits(avail, unit, 8);
            SimpleAssert
                .that(PocketEssenceChannelOps.unitsForCarriers(whole, unit) <= avail, "折算不得超出元件可得量：available=" + avail);
        }
        // 源码半边：两侧 unit 同源（各读各的探针换算，不写死字面量）
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (essenceOps == null) {
            System.out.println("[NOTE] 读不到 PocketEssenceChannelOps.java ⇒「两侧 unit 同源」的源码半边【未验】（★不是通过；上面的算术半边照验）");
            return;
        }
        final int extractStart = methodStart(essenceOps, "Outcome extractEssence(");
        final int extractEnd = methodStart(essenceOps, "private static int pointsOf(");
        SimpleAssert.that(extractStart >= 0 && extractEnd > extractStart, "定位 extractEssence");
        // ★★R92-① 改写本条（原断言"下传消费 carriersFromUnits"）：瓶档原语仍在场、算术仍成立（上面那
        // 一批 eq 就是钉它的），但<b>下传腿不再直接消费它</b> —— 它现役只在 pointsFromUnits 的降级档里被调。
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, extractEnd, "channelUnitsForPoints("),
            "★R92-①：下传消费通道档唯一换算口（点数↔通道单位只有一处算式）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, extractEnd, "pointsFromUnits("),
            "★R92-①：下传的搬运量与入账点数取自逆运算（拿原始请求点数入账就是净吞点数）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, extractStart, extractEnd, "carriersFromUnits("),
            "★R92-① 撤形状成对：瓶档原语不得再被下传腿直接调用");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, extractEnd, "essenceStackFor("),
            "探针换算单源（essenceStackFor）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, extractEnd, "perCarrier.getStackSize()"),
            "★抽取侧 unit 读自探针（第三方倍率，不写死）");
        final int injectStart = methodStart(essenceOps, "static PocketChannelOps.Outcome injectEssenceSource(");
        final int injectEnd = methodStart(essenceOps, "private static void refundUnits(");
        SimpleAssert.that(injectStart >= 0 && injectEnd > injectStart, "定位 injectEssenceSource");
        SimpleAssert.that(
            regionContainsCode(essenceOps, injectStart, injectEnd, "probe.getStackSize()"),
            "★注入侧 unit 读自同一只探针（门与倍率同源，单趟不二次换算）");
    }

    // ================================================================== ★R91-A（S1 探针改口 + 载体单源）测试落地
    //
    // 本块钉两件事，各自的可驱动面不同，如实分开：
    // ① 声明侧 tag 反解（R91-⑦）是<b>纯 JVM 真判据</b>——StubGate 注入第 6 触点，载体清单六档全表可钉，
    // 含本仓通则那条"绝不入库存计点"必须有用例钉住"该状态下入账内容为空"；
    // ② 探针改口（R91-①②③）的<b>命中</b>路径不可驱动：本 JVM 既无 TC 也不能实现/代理 IAEStackType
    // （节注释①②：AE2 以 transitive=false 引入 ⇒ 实现类的链接期就要解析 fastutil 里的 ObjectLongPair）。
    // 因此那一半按既有降级形状钉<b>源码机检</b>（单源、门序、容错、交叉断言在 try 内），
    // 命中读数（真机 `isContainerItemForType(满瓶)` + 折多少单位）进 §9 实机项，不得声称已验。

    /**
     * ★R91-⑦：<b>「拖入栈 → 声明 tag」单源判据的载体全清单真值表</b>（取证
     * {@code r91-ret-nei-carrier.md} §6 的七行表；根-3 的正面积）。
     * <p>
     * 六档各自钉"声明侧读不读得出"，其中伪物品那档<b>成对</b>钉"同一栈入槽仍 {@code NOT_CRYSTAL}"
     * ——只钉前一半等于删信息（声明成功但计点闸门被顺手放宽，就是把 R91-⑦ 的边界做丢了）。
     */
    private static void declarationTagCarrierTruthTable() {
        final StubGate gate = new StubGate();
        // 档 1：白名单伪物品（NEI 的源质显示件；桩件里它就是"只有第 6 触点读数、不是容器"的栈）
        final ItemStack pseudo = stack(1);
        gate.putPseudoAspect(pseudo, "metallum");
        // 档 2：TC 满瓶（容器读数 8 点）
        final ItemStack phial = stack(1);
        gate.putContainer(phial, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 8 }));
        // 档 3：带 NBT 的旧晶（1 点，C2 只读支）
        final ItemStack crystal = stack(1);
        gate.putCrystal(crystal, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 1 }));
        // 档 4：第三方罐（容器但档位无证据）
        final ItemStack vessel = stack(1);
        gate.putUnknownVessel(vessel, TaumAspectAmounts.of(new String[] { "terra" }, new int[] { 12 }));
        // 档 5：空瓶（meta 0、无内容）／档 6：无 NBT 裸晶
        final ItemStack emptyPhial = stack(1);
        gate.putContainer(emptyPhial, TaumAspectAmounts.EMPTY);
        final ItemStack bareCrystal = stack(1);

        // ---- 声明侧（本格无归属 ⇒ 回落读栈）----
        SimpleAssert.eq(
            "metallum",
            NekoEssenceGhostCell.tagOfCarrier(pseudo, null, gate),
            "★伪物品 + 空格 ⇒ 第三档给出它 NBT 里那个 tag（这就是用户「无法绑定标记」的根-3 缺口）");
        SimpleAssert.eq("ignis", NekoEssenceGhostCell.tagOfCarrier(phial, null, gate), "满瓶 ⇒ 第二档（既有行为不变）");
        SimpleAssert.eq("aer", NekoEssenceGhostCell.tagOfCarrier(crystal, null, gate), "带 NBT 旧晶 ⇒ 第二档不变");
        SimpleAssert.eq("terra", NekoEssenceGhostCell.tagOfCarrier(vessel, null, gate), "第三方罐 ⇒ 可声明（档位与声明无关）");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(emptyPhial, null, gate), "空瓶 ⇒ 三档全空 ⇒ null");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(bareCrystal, null, gate), "无 NBT 裸晶 ⇒ null（R88 代价不变）");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(stack(1), null, gate), "普通物品 ⇒ null（白名单不放宽到任意 NBT）");
        // ---- 本格 tag 优先（第一档）：伪物品不得改口 ----
        SimpleAssert.eq("aer", NekoEssenceGhostCell.tagOfCarrier(pseudo, "aer", gate), "★本格有归属 ⇒ 恒本格 tag");
        SimpleAssert.eq("metallum", NekoEssenceGhostCell.tagOfCarrier(pseudo, "", gate), "空串归属视同无归属 ⇒ 回落读栈");
        // ---- 次序（防"第二判据"）：容器读数命中就不该再问伪物品 ----
        final int beforeOrdered = gate.pseudoQueries;
        SimpleAssert.eq("ignis", NekoEssenceGhostCell.tagOfCarrier(phial, null, gate), "容器档命中");
        SimpleAssert.eq(beforeOrdered, gate.pseudoQueries, "★真容器命中时<b>不再</b>问伪物品档（三档是回落次序，不是三处并联）");
        // ---- 兜底入参形态 ----
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(null, "aer", gate), "null 栈 ⇒ null（不看本格 tag）");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(pseudo, null, null), "null 探针 ⇒ null");

        // ---- carriesTag 同读那条单源（GUI 不抄第二份）----
        SimpleAssert.that(NekoEssenceGhostCell.carriesTag(pseudo, "metallum", gate), "★伪物品含本格 tag ⇒ 判「含」");
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(pseudo, "aer", gate), "★换个 tag 就漏进来 ⇒ 必红（同一条判据不放水）");
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(pseudo, null, gate), "空格（cellTag null）仍拒（R86 裁定不放开）");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(pseudo, "", gate), "空 tag 仍拒");
        // ---- 组键：伪物品 + typeId 在场 ⇒ 一条正常声明；typeId 缺席 ⇒ 仍不写死声明 ----
        SimpleAssert.eq(
            PocketFilterConfig.essenceKey("essentia", "metallum"),
            NekoEssenceGhostCell
                .ghostKeyFor(0, true, true, NekoEssenceGhostCell.tagOfCarrier(pseudo, null, gate), "essentia"),
            "★拖伪物品能组出载荷键（e:essentia:metallum）⇒ 建档声明成立");
        SimpleAssert.eq(
            "",
            NekoEssenceGhostCell.ghostKeyFor(0, true, true, NekoEssenceGhostCell.tagOfCarrier(pseudo, null, gate), ""),
            "★通道缺席 ⇒ 伪物品同样组不出键（政策四项第 1 条不因载体扩面而放水）");
    }

    /**
     * ★R91-⑦ 的<b>边界腿</b>（★本仓通则：声称"某状态下不产出 X"必须有用例钉住该状态下内容为空）：
     * 伪物品<b>只可声明、绝不入库存计点</b>。钉三件——① 入槽结论 {@code NOT_CRYSTAL}；
     * ② 源质表<b>分毫未动</b>；③ 计点那条路径<b>根本没问过</b>第 6 触点（读数 = 0 ⇒ 不是"问了但没加"，
     * 而是那条路压根不认它）。★同时钉"闸门没被加第二道"：{@code isAcceptedCarrierCapacity} 的入参
     * 仍是档位，伪物品天然落 {@code CAPACITY_NOT_A_CONTAINER}。
     */
    private static void pseudoAspectCarrierIsNeverCredited() {
        final StubGate gate = new StubGate();
        final ItemStack pseudo = stack(3); // 叠数放大也一样的结论（"不许数叠"由档位判据天然成立）
        gate.putPseudoAspect(pseudo, "metallum");
        final PocketEssenceStore store = new PocketEssenceStore();

        SimpleAssert.eq(
            TaumDistillRules.CAPACITY_NOT_A_CONTAINER,
            gate.capacityOf(pseudo),
            "★桩件与生产同形：伪物品不是容器 ⇒ 档位天然落非容器档（不需要第二道门）");
        SimpleAssert
            .eq(Boolean.FALSE, PocketEssenceIntake.isAcceptedCarrierCapacity(gate.capacityOf(pseudo)), "计点闸门不收它");

        final int pseudoQueriesBefore = gate.pseudoQueries;
        final PocketEssenceIntake.Result result = PocketEssenceIntake.intake(pseudo, store, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.NOT_CRYSTAL, result.outcome, "拖得进声明 ≠ 点得进盘：入槽仍拒收");
        SimpleAssert.eq(0, result.points, "零点数");
        SimpleAssert.eq(null, result.tag, "失败态不带 tag");
        SimpleAssert.eq(0, store.totalPoints(), "★源质表分毫未动（该状态下内容层为空）");
        SimpleAssert.eq(pseudoQueriesBefore, gate.pseudoQueries, "★计点那条路径压根没问第 6 触点（不是「问了又丢弃」）");
        SimpleAssert.eq(0, gate.drainCalls, "更不抽干它（伪物品没有可抽内容）");

        // 对照腿：满瓶与旧晶仍照常入账 ⇒ 这条边界没有把两档现役载体一起挡掉（撤了要给落点）
        final ItemStack phial = stack(1);
        gate.putContainer(phial, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 8 }));
        final PocketEssenceStore credited = new PocketEssenceStore();
        final PocketEssenceIntake.Result in = PocketEssenceIntake.intake(phial, credited, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, in.outcome, "满瓶仍入账（闸门未收 narrow 过头）");
        SimpleAssert.eq(8, in.points, "8 点/只不变");
        SimpleAssert.eq(8, credited.totalPoints(), "★真载体照常入账（负控：上面那个 0 不是「谁都拒」）");
    }

    /**
     * ★R91-①②③：探针改口的<b>静态半边</b>（命中路径不可驱动，见本块节注释②）。
     * 钉四件：容器两口<b>各恰一处</b>且同在那只单源换算件里、旧的非容器换算口全仓消失、
     * 上传侧委派同一只件、探针方法体里<b>没有硬编码点数</b>且交叉断言在 {@code try} 内
     * （{@code assertNativeProbeExclusionPinned} 已钉门序与容错，本用例补"倍率算术零改动"那一半）。
     */
    private static void essenceProbeUsesContainerContractOnly() {
        final java.util.List<String> nativeChannels = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/EssenceNativeChannels.java");
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (nativeChannels == null || essenceOps == null) {
            System.out.println("[NOTE] 读不到通道侧源码 ⇒「探针容器契约」的源码半边【未验】（★不是通过）");
            return;
        }
        // 单源：两口在判据文件里各恰一处（多一处就是第二判据藏身的地方）
        SimpleAssert.eq(1, countCodeLinesIn(nativeChannels, "isContainerItemForType("), "★认门口全类恰一处");
        SimpleAssert.eq(1, countCodeLinesIn(nativeChannels, "getStackFromContainerItem("), "★换算口全类恰一处");
        SimpleAssert.eq(
            2,
            countCodeLinesIn(nativeChannels, "channelStackFromContainer("),
            "★单源换算件：定义 + 探针委派合计恰两处（第三处就是第二判据藏身处）");
        SimpleAssert.eq(0, countCodeLinesIn(nativeChannels, "convertStackFromItem("), "★旧口在本类零命中（含注释由 shell 段总门禁扫）");
        // 上传侧同口改：essenceStackFor 委派、自己不碰任何 AE2 换算口
        final int stackForStart = methodStart(essenceOps, "private static IAEStack<?> essenceStackFor(");
        final int stackForEnd = methodStart(essenceOps, "static int carriersFromUnits(");
        SimpleAssert.that(stackForStart >= 0 && stackForEnd > stackForStart, "定位 essenceStackFor");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(essenceOps.subList(stackForStart, stackForEnd), "type.getStackFromContainerItem("),
            "★上传侧不直调容器换算（否则就是第二处真相）");
        SimpleAssert.eq(0, countCodeLinesIn(essenceOps, "convertStackFromItem("), "上传侧文件对旧口零命中");
        // 倍率算术零改动：unit 仍读探针栈量，且探针方法体里不出现点数常数
        final int probeStart = methodStart(nativeChannels, "public static IAEStack<?> nativeProbe(");
        final int helperStart = methodStart(nativeChannels, "public static IAEStack<?> channelStackFromContainer(");
        final java.util.List<String> probeBody = nativeChannels.subList(probeStart, helperStart);
        SimpleAssert.that(
            regionContainsCode(nativeChannels, probeStart, helperStart, "channelStackFromContainer("),
            "★探针经单源换算件（禁第二判据）");
        SimpleAssert.that(
            !regionContainsCode(nativeChannels, probeStart, helperStart, "setStackSize("),
            "探针不改堆量（unit 语义原样透传给上传/抽取两侧）");
        int digits = 0;
        for (final String line : probeBody) {
            if (isCommentLine(line)) {
                continue;
            }
            for (int i = 0; i < line.length(); i++) {
                if (line.charAt(i) == '8') {
                    digits++;
                }
            }
        }
        SimpleAssert.eq(0, digits, "★探针方法体不含字面量点数（R91-②「不硬编码」；读到 8 即常数被搬回本仓）");
    }

    /**
     * ★R91-⑦ 的<b>接线与归属</b>半边：单源判据定义恰一处、消费点恰两处（声明侧两个入口都改读它 ⇒
     * ★防"写了判据没人调"的假绿）、解析本体只住 {@code crossmod/taum/} 一份、
     * 字面 NBT 键与第三方注册名<b>不进 GUI</b>、{@code EssenceGate} 第 6 触点与 {@code TAUM} 转调各恰一处。
     */
    private static void declarationTagSingleSourceIsWired() {
        final java.util.List<String> intake = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceIntake.java");
        final java.util.List<String> cell = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoEssenceGhostCell.java");
        final java.util.List<String> gate = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/distill/EssenceGate.java");
        final java.util.List<String> bridge = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/crossmod/taum/TaumBridge.java");
        if (intake == null || cell == null || gate == null || bridge == null) {
            System.out.println("[NOTE] 读不到载体侧源码 ⇒「声明 tag 单源接线」的源码半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(1, countCodeLinesIn(intake, "public static String declarationTagOf("), "单源判据定义恰一处");
        SimpleAssert.eq(
            2,
            countCodeLinesIn(cell, "declarationTagOf("),
            "★消费点恰两处（tagOfCarrier + carriesTag 同调它；GUI 抄第二份就是这条先红）");
        // 判据本体：三档回落 + 第 6 触点只在那一处被消费
        final int declStart = methodStart(intake, "public static String declarationTagOf(");
        final int declEnd = methodStart(intake, "public static boolean carriesEssence(");
        SimpleAssert.that(declStart >= 0 && declEnd > declStart, "定位 declarationTagOf（改名即红）");
        SimpleAssert.that(regionContainsCode(intake, declStart, declEnd, "firstTagOf("), "★第二档 = 真容器首 tag（与入槽共读同一条）");
        SimpleAssert.that(regionContainsCode(intake, declStart, declEnd, "pseudoAspectTag("), "★第三档 = 第 6 触点");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(intake, "pseudoAspectTag("),
            "★第 6 触点在整份入槽文件里只被问一次（计点侧一次都不问 ⇒ 见 pseudoAspectCarrierIsNeverCredited）");
        // 计点闸门零改动（R91-⑦「不新增第二道门」）：档位判据体内不含任何伪物品读数
        final int capStart = methodStart(intake, "public static boolean isAcceptedCarrierCapacity(");
        final int capEnd = declStart;
        SimpleAssert.that(capStart >= 0 && capEnd > capStart, "定位 isAcceptedCarrierCapacity");
        SimpleAssert.that(!regionContainsCode(intake, capStart, capEnd, "pseudoAspectTag("), "★计点闸门未被塞进第三档（不新增第二道门）");
        // 边界：伪物品读数不参与 capacityOf（生产与桩件同形）
        final int capAt = methodStart(bridge, "public int capacityOf(ItemStack stack) {");
        final int capTo = methodStart(bridge, "public String pseudoAspectTag(ItemStack stack) {");
        SimpleAssert.that(capAt >= 0 && capTo > capAt, "定位 TaumBridge#capacityOf");
        SimpleAssert.that(!regionContainsCode(bridge, capAt, capTo, "pseudoAspectTag("), "★档位判定不问伪物品 ⇒ 只声明的边界在实现层成立");
        // 三条硬边界的静态形状
        SimpleAssert
            .eq(2, countCodeLinesIn(bridge, "MODID_ASPECT_RECIPE_INDEX"), "★注册名白名单：定义 + 唯一引用点（不扫全注册表、不猜别家 key）");
        SimpleAssert.eq(2, countCodeLinesIn(bridge, "NBT_PSEUDO_ASPECT"), "字面键常量：定义 + 唯一引用（键名在桥接层之外不出现）");
        SimpleAssert.that(regionContainsCode(bridge, capTo, capTo + 40, "Aspect.getAspect("), "★TC 复核在场（外部 NBT 不自证）");
        SimpleAssert.that(regionContainsCode(bridge, capTo, capTo + 40, "catch (Throwable"), "桥接层永不抛出纪律随迁");
        // GUI 侧不得出现第二份解析：字面键 / 第三方注册名 / unlocalized 字面量
        SimpleAssert.eq(0, countCodeLinesIn(cell, "\"Aspect\""), "★GUI 无字面 NBT 键");
        SimpleAssert.eq(0, countCodeLinesIn(cell, "aspectrecipeindex"), "★GUI 无第三方 modId");
        SimpleAssert.eq(0, countCodeLinesIn(cell, "item.aspect"), "★GUI 无伪物品 unlocalized 字面量");
        // EssenceGate 第 6 触点 + TAUM 转调各恰一处
        SimpleAssert.eq(1, countCodeLinesIn(gate, "String pseudoAspectTag(ItemStack stack);"), "接口第 6 触点签名恰一处");
        SimpleAssert
            .eq(1, countCodeLinesIn(gate, "TaumCompat.pseudoAspectTag("), "★TAUM 匿名实现转调恰一处（判据不入桩件 = R59b 假绿同族，见本块节注释）");
    }

    // ================================================================== ★R90 E3（S3+S5）批 2 测试落地
    //
    // 四条分别钉住：D1 手势三分的预筛唯一判据（isEmptyPhialCarrier / carriesEssence 真值表）、
    // 「格→瓶取出」的整瓶守卫（floor 门与扣点量）、D3 组键取源次序（tagOfCarrier）、
    // D3 服务端归属对账（apply 三参）。共同点：判定面纯 JVM 可达（StubGate 桩件注入），
    // 面板私有执行体（performEssenceOutToPhial / dispatchEssenceCellPress）不可构造 ⇒ 按既有
    // E1-4 的降级形状钉「等价组合 + 源码机检」两半，面板级驱动属实机项。

    /**
     * ★R90 E3（D1 手势三分）：<b>预筛唯一判据</b>的真值表——{@code PocketEssenceIntake#isEmptyPhialCarrier}
     * （「格→瓶取出」的载体白名单：isPhial 档位 + meta 0 + 内容空）与
     * {@code PocketEssenceIntake#carriesEssence}（内容非空，{@code gate.readContainer} =
     * {@code IEssentiaContainerItem.getAspects} 口径）。
     * <p>
     * 判据三件全走 {@link StubGate}（生产 = {@code EssenceGate.TAUM}，TC 缺席恒空 ⇒ 桩件注入）；
     * 负控覆盖 C2 白名单的全部落点：满瓶两形状（meta1 / meta0 有内容）、带 NBT 旧晶、第三方罐、
     * 非容器、null——「会动游标上那叠东西」的唯一执法点不得在 GUI 侧再抄第二份。
     */
    private static void intakePrefilterTruthTable() {
        final StubGate gate = new StubGate();
        // ---- 空瓶（meta 0、容器内容空）= 唯一放行档 ----
        final ItemStack blankPhial = stack(3);
        gate.putContainer(blankPhial, TaumAspectAmounts.EMPTY);
        SimpleAssert
            .that(PocketEssenceIntake.isEmptyPhialCarrier(blankPhial, gate), "★空瓶（meta0 + 容器空）⇒ true（「格→瓶取出」的唯一白名单档）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.carriesEssence(blankPhial, gate),
            "空瓶内容空 ⇒ carriesEssence=false（负控：白名单与内容判据确实是两件事）");
        // ---- 满瓶两形状都必须 false ----
        final ItemStack filledPhial = stack(1);
        gate.putContainer(filledPhial, TaumAspectAmounts.single("ignis", TaumDistillRules.PHIAL_CAPACITY));
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(filledPhial, gate),
            "★满瓶（meta0 但有内容）⇒ false（它走既有入槽支，不触发取出）");
        SimpleAssert.that(PocketEssenceIntake.carriesEssence(filledPhial, gate), "有内容 ⇒ carriesEssence=true（正控）");
        final ItemStack metaOne = stackDistill(1, 1);
        gate.putContainer(metaOne, TaumAspectAmounts.single("ignis", TaumDistillRules.PHIAL_CAPACITY));
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(metaOne, gate),
            "★meta1（TC 装瓶位）⇒ false——满瓶即便档位正确也不是本支的「空瓶」");
        final ItemStack metaOneEmpty = stackDistill(2, 1);
        gate.putContainer(metaOneEmpty, TaumAspectAmounts.EMPTY);
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(metaOneEmpty, gate),
            "★meta1 + 内容空（NBT 被第三方清空）⇒ 仍 false（meta 守卫先于内容判据：异常 NBT 不放行）");
        // ---- C2 白名单的其余负控：晶 / 第三方罐 / 非容器 / null ----
        final ItemStack legacyCrystal = stack(4);
        gate.putCrystal(legacyCrystal, TaumAspectAmounts.single("ignis", TaumDistillRules.CRYSTAL_CAPACITY));
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(legacyCrystal, gate),
            "★带 NBT 旧晶（CRYSTAL_CAPACITY 档）⇒ false（走识别支，不触发取出）");
        final ItemStack jar = stack(1);
        gate.putUnknownVessel(jar, TaumAspectAmounts.single("aer", 40));
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(jar, gate),
            "★第三方罐（CAPACITY_UNKNOWN，即便带着 40 点）⇒ false（档位无证据不进白名单）");
        final ItemStack plain = stack(1);
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isEmptyPhialCarrier(plain, gate),
            "★非容器 ⇒ false（交回 super，由「游标已被占用」回执说话）");
        SimpleAssert.eq(Boolean.FALSE, PocketEssenceIntake.isEmptyPhialCarrier(null, gate), "null 栈 ⇒ false");
        SimpleAssert
            .eq(Boolean.FALSE, PocketEssenceIntake.isEmptyPhialCarrier(blankPhial, null), "null 探针 ⇒ false（不猜）");
        // ---- carriesEssence 的负控半边（内容读数的唯一落点）----
        SimpleAssert.eq(Boolean.FALSE, PocketEssenceIntake.carriesEssence(null, gate), "null 栈 ⇒ 无内容");
        SimpleAssert
            .eq(Boolean.FALSE, PocketEssenceIntake.carriesEssence(filledPhial, null), "null 探针 ⇒ 无内容（恒 false，不猜）");
        SimpleAssert.eq(Boolean.FALSE, PocketEssenceIntake.carriesEssence(plain, gate), "非容器（读数空）⇒ false");
    }

    /**
     * ★R90 E3（D3）：组键 tag 的取源次序——本格 tag 恒优先；本格<b>无归属</b>时回落<b>拖入物自带的
     * 可读 tag</b>（{@code NekoEssenceGhostCell#tagOfCarrier}，与 {@code PocketEssenceIntake#firstTagOf}
     * 单源）；读不出 tag 的拖入物（裸晶 / 裸栈 / 非容器）⇒ null ⇒ {@code carriesTag} 的既有拒收入口
     * （need_stock 文案面）生效。末尾按 {@code handleDragAndDrop} 的同一形状串组键链。
     */
    private static void tagOfCarrierPrefersCellThenPayload() {
        final StubGate gate = new StubGate();
        final ItemStack fullPhial = stack(2);
        gate.putContainer(fullPhial, TaumAspectAmounts.single("ignis", TaumDistillRules.PHIAL_CAPACITY));
        // ---- 本格有 tag ⇒ 恒本格 tag（不受拖入物影响，与 R88 行为逐字一致）----
        SimpleAssert
            .eq("aer", NekoEssenceGhostCell.tagOfCarrier(fullPhial, "aer", gate), "★本格有归属 ⇒ 恒本格 tag（拖入物自带 ignis 也不改口）");
        // ---- 空格 + 满瓶 ⇒ 瓶自带 tag ----
        SimpleAssert
            .eq("ignis", NekoEssenceGhostCell.tagOfCarrier(fullPhial, null, gate), "★空格 + 满瓶 ⇒ 瓶自带 tag（空格建档的入口）");
        SimpleAssert.eq("ignis", NekoEssenceGhostCell.tagOfCarrier(fullPhial, "", gate), "空串归属视同无归属 ⇒ 同上");
        // ---- 空格 + 裸晶 / 裸栈 / null ⇒ null ----
        final ItemStack bareCarrier = stack(1);
        gate.putContainer(bareCarrier, TaumAspectAmounts.EMPTY);
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(bareCarrier, null, gate), "空格 + 无 NBT 裸晶（读数空）⇒ null");
        final ItemStack plain = stack(1);
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(plain, null, gate), "空格 + 非容器裸栈 ⇒ null");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(null, "aer", gate), "null 栈 ⇒ null（不看拖入物，即便本格有归属）");
        SimpleAssert.eq(null, NekoEssenceGhostCell.tagOfCarrier(fullPhial, null, null), "null 探针 ⇒ null");
        // ---- 组键链（handleDragAndDrop 的同一形状）：空格 + 自带 tag 可组键；裸栈仍空键 ----
        final String carrierTag = NekoEssenceGhostCell.tagOfCarrier(fullPhial, null, gate);
        SimpleAssert.that(NekoEssenceGhostCell.carriesTag(fullPhial, carrierTag, gate), "自带 tag 回代 carriesTag ⇒ 匹配");
        SimpleAssert.eq(
            "e:essentia:ignis",
            NekoEssenceGhostCell.ghostKeyFor(
                0,
                true,
                NekoEssenceGhostCell.carriesTag(fullPhial, carrierTag, gate),
                carrierTag,
                "essentia"),
            "★空格 + 自带 tag ⇒ 可组键发出建档声明（服务端对账后放行，见下一条用例）");
        final String bareTag = NekoEssenceGhostCell.tagOfCarrier(plain, null, gate);
        SimpleAssert.eq(
            "",
            NekoEssenceGhostCell
                .ghostKeyFor(0, true, NekoEssenceGhostCell.carriesTag(plain, bareTag, gate), bareTag, "essentia"),
            "★裸栈（tag=null）⇒ 仍空键（need_stock 拒收入口生效，不写死声明）");
    }

    /**
     * ★R100 片 F：蒸馏 driver 的分流判定改走 common 侧 {@link PocketIntakeOps}
     * （原经 gui 侧 {@code PocketSlots} 的继承名）——本条钉住改道之后两条名字<b>解析到同一段代码</b>
     * （同一枚枚举常量 + 两路调用结果逐值相同），并以源码机检钉住 driver 代码位对
     * {@code PocketSlots} 的引用恒 0。
     */
    private static void r100DistillDriverClassifiesViaCommonIntakeOps() {
        // ---- ① 枚举同一性：PocketSlots.IncomingAction 是继承名，必须就是 PocketIntakeOps 的那一枚 ----
        SimpleAssert.that(
            PocketSlots.IncomingAction.DISTILL == PocketIntakeOps.IncomingAction.DISTILL
                && PocketSlots.IncomingAction.INJECT == PocketIntakeOps.IncomingAction.INJECT,
            "★继承名与 common 名必须是同一枚枚举常量（两枚 = 分流真相分叉）");
        // ---- ② 行为等值：容器 ⇒ INJECT / 普通物品 ⇒ DISTILL，两路调用同判 ----
        final StubGate gate = new StubGate();
        final ItemStack ore = stack(4);
        final ItemStack vessel = stack(5);
        gate.putDistill(ore, TaumAspectAmounts.of(new String[] { "metallum" }, new int[] { 6 }));
        gate.putContainer(vessel, TaumAspectAmounts.of(new String[] { "aquamen" }, new int[] { 40 }));
        SimpleAssert.eq(
            PocketSlots.classifyIncoming(ore, gate),
            PocketIntakeOps.classifyIncoming(ore, gate),
            "★普通物品：gui 继承名与 common 名同一判定（DISTILL 支）");
        SimpleAssert.eq(
            PocketIntakeOps.IncomingAction.DISTILL,
            PocketIntakeOps.classifyIncoming(ore, gate),
            "普通物品 ⇒ 蒸馏支（正控，判据本体没被改道碰掉）");
        SimpleAssert.eq(
            PocketSlots.classifyIncoming(vessel, gate),
            PocketIntakeOps.classifyIncoming(vessel, gate),
            "★有内容的容器：两路同一判定（INJECT 支，容器绝不进蒸馏路径）");
        // ---- ③ 源码半边：driver 代码位改道证据 ----
        final java.util.List<String> driver = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/distill/PocketDistillDriver.java");
        if (driver == null) {
            System.out.println("[NOTE] 读不到 PocketDistillDriver.java ⇒ 分流改道半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(0, countCodeLinesIn(driver, "PocketSlots"), "★driver 代码位不得再引用 PocketSlots（javadoc 提及不算）");
        SimpleAssert.that(
            countCodeLinesIn(driver, "PocketIntakeOps.classifyIncoming(") >= 1,
            "★分流读点必须落在 PocketIntakeOps（改道要有正面证据）");
    }

}

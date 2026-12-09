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

public final class PocketChannelDriverTest {

    private PocketChannelDriverTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("冷却剩余按墙钟口径", PocketChannelDriverTest::cooldownUsesWallClock);
        cases.put("冷却设备维与玩家维取严", PocketChannelDriverTest::cooldownChecksBothDimensions);
        cases.put("瞬时冷却写入口袋NBT", PocketChannelDriverTest::burstCooldownPersistsToDeviceNbt);
        cases.put("同tick不可重入", PocketChannelDriverTest::sameTickLatchBlocksSecondRequest);
        cases.put("轮转序号按typeId推进", PocketChannelDriverTest::rotationAdvancesByTypeId);
        cases.put("轮转键为diskuuid字符串不复用序号", PocketChannelDriverTest::rotationKeyedByUuidString);
        cases.put("轮转游标不被注入批读写（R87-b）", PocketChannelDriverTest::rotationSurvivesHandlerRecreation);
        cases.put("分区拒收与元件满分开发码", PocketChannelDriverTest::filterRejectAndFullAreDistinct);
        cases.put("批尾一次通知且delta合并", PocketChannelDriverTest::oneMergedPostPerBatch);
        cases.put("配置载荷键不含通道索引", PocketChannelDriverTest::filterKeysCarryNoChannelIndex);
        cases.put("burst_cooldown_wallclock_remaining", PocketChannelDriverTest::burstCooldownUsesWallClockOnly);
        cases.put("pull_mode_when_filter_present_else_push", PocketChannelDriverTest::pullModeWhenFilterPresentElsePush);
        cases.put("partition_whitelist_receipt_differs_from_cell_full", PocketChannelDriverTest::partitionWhitelistReceiptDiffersFromCellFull);
        cases.put("ticks_per_second_is_single_source_and_ceils", PocketChannelDriverTest::ticksPerSecondSingleSource);
        cases.put("extract_batch_stops_only_on_cell_side_receipts", PocketChannelDriverTest::extractBatchStopCondition);
        cases.put("report_merge_semantics_pinned", PocketChannelDriverTest::reportMergeSemanticsPinned);
        cases.put("multi_channel_cell_serves_all_channels_with_pair_cap", PocketChannelDriverTest::multiChannelCellServesAllChannelsWithPairCap);
        cases.put("onupdate_gate_removed_keeps_all_drivers", PocketChannelDriverTest::onUpdateGateRemovedKeepsAllDrivers);
        TestRunner.run(PocketChannelDriverTest.class, cases);
    }

    /**
     * ★R85：抽取方向的停批判据（钉 {@code PocketReceipt#stopsExtractBatch}，档案 r85-review A1/A3）。
     * <p>
     * 两条判据分开的理由（★不是口味）：注入方向的 {@code stopsBatch()} 是为"元件侧拒收 ⇒ 余量顺延
     * 下一轮"设计的；而抽取方向<b>每条声明有自己的落点</b>（物品 = 各自的声明格、流体 = 各自的 tank），
     * "这一条的落点满了 / 这只元件没有这个通道"与本条以外的一条都不相干。沿用 {@code stopsBatch} 的
     * 形状是：队首一条补满 ⇒ 后面全部<b>永久饿死</b>（每秒重跑仍卡在同一条）。
     * <p>
     * 本条同时钉<b>行为面</b>（走真的 {@code runRefillBatch}，取证档案点名"JVM 套件对该方法零用例"）
     * 与<b>语义面</b>（枚举断言），并把"注入方向仍照旧停批"钉在同一处 ⇒ 有人把两条并回一条就会红。
     */
    private static void extractBatchStopCondition() {
        // ---- 语义面：抽取方向只有"元件此刻给不出"才停 ----
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.OK.stopsExtractBatch(), "OK 不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.NO_CHANNEL.stopsExtractBatch(), "★没有该通道 = 这一条声明的事，不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.TARGET_FULL.stopsExtractBatch(), "★落点已满 = 这一条声明的事，不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.PARTIAL.stopsExtractBatch(), "部分成交不停批（余量本就该由下一条继续要）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FULL.stopsExtractBatch(), "元件满是注入方向的结论，抽取侧不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FILTER_REJECTED.stopsExtractBatch(), "分区拒收同上（抽取本就不受分区限制）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.LOST.stopsExtractBatch(), "★失联 ⇒ 停批（这只元件给不出更多，顺延下一轮）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.NO_ACCESS.stopsExtractBatch(), "★无读权限 ⇒ 停批（同上一条同类）");
        // ★旧谓词的本体语义一字未动（R87 只给注入批换了新谓词 stopsInjectBatch，别处还在用旧的两个）
        SimpleAssert.eq(
            Boolean.TRUE,
            PocketReceipt.NO_CHANNEL.stopsBatch(),
            "stopsBatch() 本体未动（R87 起注入批不再读它，改读 stopsInjectBatch）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.TARGET_FULL.stopsBatch(), "同上（本体语义保持，防把三条判据的本体合并改写）");
        // ★R87 饿死收窄：注入方向的新停批判据——只有"元件此刻给不出"才停批
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.LOST.stopsInjectBatch(), "★失联仍停批（顺延下一轮）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.NO_ACCESS.stopsInjectBatch(), "★无写权限仍停批（同类）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FULL.stopsInjectBatch(), "★元件满不停批（记失败后跳过该来源继续）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FILTER_REJECTED.stopsInjectBatch(), "★分区拒收不停批（同上）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.NO_CHANNEL.stopsInjectBatch(), "★无该通道不停批（计数留痕后继续）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.PARTIAL.stopsInjectBatch(), "部分成交不停批（余量留原槽，后续来源继续）");

        // ---- 行为面：走真的 runRefillBatch（档案点名的零覆盖面）----
        // 队首那条声明"没有该通道" ⇒ 后面两条必须照样被叫到
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final PocketFilterConfig filters = new PocketFilterConfig();
        final PocketFilterConfig.Filter first = item(1, 2621, 0, "");
        final PocketFilterConfig.Filter second = item(2, 2622, 0, "");
        final PocketFilterConfig.Filter third = item(3, 2623, 0, "");
        SimpleAssert.that(filters.add(1, first), "声明第 1 格");
        SimpleAssert.that(filters.add(2, second), "声明第 2 格");
        SimpleAssert.that(filters.add(3, third), "声明第 3 格");
        final StubOps skipper = new StubOps();
        skipper.forcedExtract.put(first.key(), PocketReceipt.NO_CHANNEL);
        skipper.extractable.put(second.key(), 5);
        skipper.extractable.put(third.key(), 5);
        final PocketChannelRunner.Report keptGoing = PocketChannelRunner
            .runRefillBatch(bindings, null, filters, skipper, 1, 64);
        SimpleAssert.eq(3, skipper.extractCalls.size(), "★队首 NO_CHANNEL 之后，第 2、3 条声明仍被叫到（旧形状在此 break ⇒ 只有 1 次）");
        SimpleAssert.eq(1, keptGoing.noChannel, "NO_CHANNEL 计了数（不停批但必须留痕，玩家读得到）");
        SimpleAssert.eq(10, keptGoing.transferred, "后面的声明真的搬到了东西（10 件）");
        SimpleAssert.eq(0, keptGoing.failures(), "NO_CHANNEL 不进 failures()（它不是「哪条声明挡住了全队」那种失败）");

        // 队首那条失联 ⇒ 必须停批（这是"元件此刻给不出"的那一档，顺延下一轮）
        final StubOps stopper = new StubOps();
        stopper.forcedExtract.put(first.key(), PocketReceipt.LOST);
        stopper.extractable.put(second.key(), 5);
        stopper.extractable.put(third.key(), 5);
        final PocketChannelRunner.Report stopped = PocketChannelRunner
            .runRefillBatch(bindings, null, filters, stopper, 1, 64);
        SimpleAssert.eq(1, stopper.extractCalls.size(), "★队首 LOST 必须 break 掉本对的剩余声明（顺延下一轮）");
        SimpleAssert.eq(1, stopped.lost, "LOST 计数走 accountFailure（玩家读得到「没认出的元件」）");
        // 队首 TARGET_FULL 同样不停批（R85 A1 的稳态：每条声明最后都会补满，一停就全队饿死）
        final StubOps fullTarget = new StubOps();
        fullTarget.forcedExtract.put(first.key(), PocketReceipt.TARGET_FULL);
        fullTarget.extractable.put(second.key(), 5);
        fullTarget.extractable.put(third.key(), 5);
        PocketChannelRunner.runRefillBatch(bindings, null, filters, fullTarget, 1, 64);
        SimpleAssert.eq(3, fullTarget.extractCalls.size(), "★队首 TARGET_FULL 不停批（「落点满」是这一条的稳态）");
    }

    /**
     * ★R80③ tick→秒收成 {@code PocketConstants.TICKS_PER_SECOND} 单源。
     * <p>
     * 两半：① 语义半边纯 JVM 可测（基数、派生量、向上取整表的每个边界）；
     * ② "除定义处外不得再出现 {@code / 20} 与 {@code + 19}"是<b>源码文本</b>判据 ⇒
     * 走 {@link #countPocketSourceLinesMatching}：仓库根找不到（在别的目录跑测试）就打 NOTE 并跳过，
     * <b>不把"没测"写成"测过"</b>。
     */
    private static void ticksPerSecondSingleSource() {
        SimpleAssert.eq(20, PocketConstants.TICKS_PER_SECOND, "Minecraft 固定 20 tick / 秒（★不可配，也不可在别处写 20）");
        SimpleAssert.eq(50, PocketConstants.MILLISECONDS_PER_TICK, "一刻 = 1000/20 = 50 ms（★同理不得在别处写 50）");
        SimpleAssert.eq(
            PocketConstants.TICKS_PER_SECOND,
            PocketConstants.CHANNEL_TICK_PERIOD,
            "短效通道节拍 = 每 tick→秒基数一批（旧实现里这里是第二个字面量 20）");
        SimpleAssert.eq(
            100,
            PocketConstants.BURST_SHOW_TICKS,
            "burst 显示窗口 = 5000ms / 50ms = 100 tick（★派生自 TICKS_PER_SECOND，不写 50）");
        SimpleAssert.eq(
            600,
            PocketConstants.SHORT_CHANNEL_SECONDS * PocketConstants.TICKS_PER_SECOND,
            "短效通道 30 秒 = 600 tick（★秒↔tick 只走 TICKS_PER_SECOND 这一个基数）");
        SimpleAssert.eq(
            (int) (PocketConstants.BURST_ANIMATION_MS / PocketConstants.MILLISECONDS_PER_TICK),
            PocketConstants.BURST_SHOW_TICKS,
            "burst 显示窗口的 tick 数必须由 MILLISECONDS_PER_TICK 派生（不得再写 50）");
        // ---- 向上取整的每一个边界 ----
        SimpleAssert.eq(0, PocketConstants.ticksToSecondsCeil(0), "没有剩余 ⇒ 0 秒（不得显示成「还剩 1 秒」）");
        SimpleAssert.eq(0, PocketConstants.ticksToSecondsCeil(-5), "负数按 0 处理（倒计时键被外来的档写坏也不炸）");
        SimpleAssert.eq(1, PocketConstants.ticksToSecondsCeil(1), "1 tick ⇒ 1 秒");
        SimpleAssert.eq(1, PocketConstants.ticksToSecondsCeil(19), "19 tick ⇒ 1 秒（★向下取整会给 0 秒 = 骗玩家说已结束）");
        SimpleAssert.eq(1, PocketConstants.ticksToSecondsCeil(20), "20 tick ⇒ 1 秒（整除边界）");
        SimpleAssert.eq(2, PocketConstants.ticksToSecondsCeil(21), "21 tick ⇒ 2 秒");
        SimpleAssert.eq(5, PocketConstants.ticksToSecondsCeil(100), "100 tick ⇒ 5 秒（蒸馏一轮的间隔）");
        SimpleAssert.eq(6, PocketConstants.ticksToSecondsCeil(101), "101 tick ⇒ 6 秒");
        SimpleAssert.eq(
            5,
            PocketConstants.ticksToSecondsCeil(TaumDistillRules.DISTILL_INTERVAL_TICKS),
            "★tooltip 的「蒸馏一轮几秒」必须走同一个换算函数（旧实现是内联 / 20）");
        // ---- 源码文本半边 ----
        final int inlineDivide20 = countPocketSourceLinesMatching("/\\s*20\\b", true);
        final int inlinePlus19 = countPocketSourceLinesMatching("\\+\\s*19\\b", true);
        final int helperUses = countPocketSourceLinesMatching("ticksToSecondsCeil\\(", false);
        if (inlineDivide20 < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ TICKS_PER_SECOND 的「源码内联」半边未验（★不是通过）");
            return;
        }
        SimpleAssert.eq(0, inlineDivide20, "★pocket 源码里（注释行除外）不得再有内联的 / 20（全部走 ticksToSecondsCeil）");
        SimpleAssert.eq(0, inlinePlus19, "★向上取整的 + 19 也只能活在 PocketConstants 那一处（注释行除外）");
        SimpleAssert.that(helperUses >= 3, "三处换算点必须都改走 ticksToSecondsCeil（读到 " + helperUses + " 处）");
    }

    // ------------------------------------------------------------------ 冷却

    private static void cooldownUsesWallClock() {
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(0L, BASE_MS, 10), "从未触发即无冷却");
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS, 0), "冷却秒数非正即无冷却");
        SimpleAssert.eq(10L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS, 10), "刚触发即满冷却");
        // 口径照 NekoTradeHistory:61：(now - last) / 1000 后与冷却秒数相减
        SimpleAssert
            .eq(6L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS + 4_500L, 10), "过 4.5 秒余 6 秒（整除向下取整）");
        SimpleAssert.eq(1L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS + 9_000L, 10), "过 9 秒余 1 秒");
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS + 10_000L, 10), "恰好到点即无冷却");
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS + 60_000L, 10), "过期不返回负数");

        final PocketChannelState state = new PocketChannelState();
        state.markBurst(BASE_MS);
        SimpleAssert.that(state.showBurstAnimation(BASE_MS + 4_999L), "5 秒动画窗口内仍显示");
        SimpleAssert.eq(Boolean.FALSE, state.showBurstAnimation(BASE_MS + 5_000L), "满 5 秒即停止显示");
    }

    private static void cooldownChecksBothDimensions() {
        // 设备维（口袋 NBT，随物品共享给任何持有者）与玩家维（内存）取严
        SimpleAssert.eq(
            1L,
            PocketChannelState.burstCooldownRemaining(BASE_MS, 0L, BASE_MS + 9_000L, 10),
            "只有设备维刚用过 ⇒ 仍受 1 秒约束");
        SimpleAssert.eq(
            9L,
            PocketChannelState.burstCooldownRemaining(0L, BASE_MS + 8_000L, BASE_MS + 9_000L, 10),
            "只有玩家维刚用过 ⇒ 受 9 秒约束");
        SimpleAssert.eq(
            9L,
            PocketChannelState.burstCooldownRemaining(BASE_MS, BASE_MS + 8_000L, BASE_MS + 9_000L, 10),
            "双维都用过 ⇒ 取严 max(1,9)");
        SimpleAssert.eq(
            0L,
            PocketChannelState.burstCooldownRemaining(BASE_MS - 10_000L, BASE_MS - 10_000L, BASE_MS + 1_000L, 10),
            "双维都过期 ⇒ 放行");
    }

    private static void burstCooldownPersistsToDeviceNbt() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources("i:1:0:", 12);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final NBTTagCompound pocketTag = new NBTTagCompound();

        SimpleAssert.that(PocketChannelManager.INSTANCE.requestBurst(player, bindings, pocketTag, ops), "首次瞬时通道应受理");
        SimpleAssert.eq(BASE_MS, PocketChannelState.readDeviceLastBurstAtMs(pocketTag), "冷却起点必须写入口袋 NBT（设备维）");
        SimpleAssert.eq(
            BASE_MS,
            PocketChannelManager.INSTANCE.peek(player)
                .lastBurstAtMs(),
            "玩家维内存条目同步刷新");
        SimpleAssert.eq(1, ops.announcements.size(), "瞬时通道一次调用内只发一次网络通知");

        ops.tick += 20L;
        ops.nowMs = BASE_MS + 5_000L;
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketChannelManager.INSTANCE.requestBurst(player, bindings, pocketTag, ops),
            "冷却期内二次瞬时通道必须被挡住");
        SimpleAssert.eq(BASE_MS, PocketChannelState.readDeviceLastBurstAtMs(pocketTag), "被挡时不得刷新冷却起点");

        ops.tick += 20L;
        ops.nowMs = BASE_MS + 10_000L;
        SimpleAssert.that(PocketChannelManager.INSTANCE.requestBurst(player, bindings, pocketTag, ops), "满 10 秒后应可再用");
        SimpleAssert.eq(BASE_MS + 10_000L, PocketChannelState.readDeviceLastBurstAtMs(pocketTag), "再次触发要写回新的冷却起点");
        PocketChannelManager.INSTANCE.reset();
    }

    private static void sameTickLatchBlocksSecondRequest() {
        final PocketChannelState state = new PocketChannelState();
        SimpleAssert.that(state.tryLatchTick(100L), "同 tick 首个请求放行");
        SimpleAssert.eq(Boolean.FALSE, state.tryLatchTick(100L), "同 tick 第二个请求必须拒");
        SimpleAssert.that(state.tryLatchTick(101L), "下一 tick 重新放行");

        SimpleAssert.that(state.enterBatch(), "进入传输段应成功");
        SimpleAssert.eq(Boolean.FALSE, state.enterBatch(), "段内再入必须拒（防 injectItems 经宿主回调链自重入）");
        state.leaveBatch();
        SimpleAssert.eq(Boolean.FALSE, state.inBatch(), "finally 释放后不在段内");
        SimpleAssert.that(state.enterBatch(), "释放后可再进");
        state.leaveBatch();
    }

    // ------------------------------------------------------------------ 轮转

    private static void rotationAdvancesByTypeId() {
        final PocketRotationCursor cursor = new PocketRotationCursor();
        SimpleAssert.eq("item", cursor.next(CELL_A, CHANNELS), "首轮从第 0 个通道开始");
        SimpleAssert.eq("fluid", cursor.next(CELL_A, CHANNELS), "次轮推进到第 1 个 typeId");
        SimpleAssert.eq("essentia", cursor.next(CELL_A, CHANNELS), "第三轮到最后一个 typeId");
        SimpleAssert.eq("item", cursor.next(CELL_A, CHANNELS), "末尾回绕到 0");
        SimpleAssert.eq("item", cursor.lastServedOf(CELL_A), "游标记录的是上次实际服务的 typeId");
        SimpleAssert.eq(null, cursor.next(CELL_A, Collections.<String>emptyList()), "候选为空返回 null（据此报 NO_CHANNEL）");
        cursor.forget(CELL_A);
        SimpleAssert.eq("item", cursor.next(CELL_A, CHANNELS), "forget 后从头开始");
        SimpleAssert.eq(1, cursor.trackedCells(), "只跟踪一枚元件");
        // 上次服务过的通道不再在候选里（mod 掉线）⇒ 从 0 重来，不做隐式对齐
        SimpleAssert.eq("fluid", cursor.next(CELL_A, CHANNELS), "先推进一轮");
        SimpleAssert.eq("item", cursor.next(CELL_A, Arrays.asList("item", "essentia")), "候选收缩后找不到上次 typeId 即从 0 开始");
    }

    private static void rotationKeyedByUuidString() {
        final PocketRotationCursor cursor = new PocketRotationCursor();
        // 两枚同类型（候选列表完全相同）但 diskuuid 不同的桩件：
        // 若序号按实例或全局共享（v1.8.26 修过的同款 bug），CELL_B 首轮就会被推到 fluid。
        SimpleAssert.eq("item", cursor.next(CELL_A, CHANNELS), "CELL_A 首轮 item");
        SimpleAssert.eq("item", cursor.next(CELL_B, CHANNELS), "CELL_B 必须独立从 item 开始，不复用 A 的序号");
        SimpleAssert.eq("fluid", cursor.next(CELL_A, CHANNELS), "CELL_A 推进到 fluid");
        SimpleAssert.eq("fluid", cursor.next(CELL_B, CHANNELS), "CELL_B 同步推进到自己的 fluid");
        SimpleAssert.eq(2, cursor.trackedCells(), "两枚元件各占一个游标条目");

        cursor.forget(CELL_A);
        SimpleAssert.eq(1, cursor.trackedCells(), "按 uuid 字符串逐个清理");
        SimpleAssert.eq("essentia", cursor.next(CELL_B, CHANNELS), "清理 A 不影响 B 的推进");
        SimpleAssert.eq("item", cursor.next(CELL_A, CHANNELS), "A 重新开始且不干扰 B");
        SimpleAssert.eq("item", cursor.next(CELL_B, CHANNELS), "B 也正好回绕到 item");
    }

    /**
     * ★R97 S2 改钉（R87-b 的「注入向不读写游标」已被注入相<b>独立</b>游标取代）：注入相与补满相
     * 各用各的游标、互不推进——补满相把游标推到某处后，注入批不改写补满相读数；{@code runInjectBatch}
     * 是<b>无游标</b>入口（生产全走 {@code runDualPhase} 的注入相），服务序恒从 0 起、两条游标都不动。
     */
    private static void rotationSurvivesHandlerRecreation() {
        final StubOps ops = new StubOps();
        final PocketRotationCursor cursor = new PocketRotationCursor();
        // 先用补满相把游标推到一个非零位置：候选序 item→fluid→essentia，推两次 ⇒ 停在 fluid
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final PocketFilterConfig filters = new PocketFilterConfig();
        filters.add(0, item(0, 2621, 0, ""));
        ops.extractable.put(
            filters.at(Kind.ITEM, 0)
                .key(),
            1);
        PocketChannelRunner.runRefillBatch(bindings, cursor, filters, ops, 1, 64);
        PocketChannelRunner.runRefillBatch(bindings, cursor, filters, ops, 1, 64);
        SimpleAssert.eq("fluid", cursor.lastServedOf(CELL_A), "前置：补满相确实把游标推进到了 fluid");
        // 注入批跑完：补满相游标一字不动；快照里只有物品来源 ⇒ 只有 item 通道占对（无源通道不服务）
        ops.fillSources(4);
        ops.servedChannels.clear();
        ops.injectCalls = 0;
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindings, ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq("fluid", cursor.lastServedOf(CELL_A), "★注入向不推进补满相游标（R97 S2：两条游标独立）");
        SimpleAssert.eq(1, report.pairsServed, "★只有 item 通道有兼容源 ⇒ 只占 1 对（无源可投的通道不占对）");
        SimpleAssert.eq(Arrays.asList("item"), ops.servedChannels, "fluid/essentia 无源可投 ⇒ 不被服务");
        SimpleAssert.eq(null, cursor.lastInjectStartOf(CELL_A), "★无游标入口不推进注入相游标（服务序恒从 0 起）");
    }

    private static void filterRejectAndFullAreDistinct() {
        final StubOps ops = new StubOps();
        ops.capacity.put(CELL_A + "#item", 100);
        ops.rejected.add("i:1:0:");
        ops.fillSources(8);

        final PocketChannelRunner.Report report = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(PocketReceipt.FILTER_REJECTED, report.lastReceipt, "分区 WHITELIST 未列出的物品要报「拒收」");
        SimpleAssert.eq(1, report.filterRejected, "拒收计数独立于满");
        SimpleAssert.eq(0, report.full, "拒收不得算成元件满");
        SimpleAssert.eq(0, report.transferred, "被拒收的东西一件都没进");
        SimpleAssert.eq(8, ops.sources.get(0).count, "拒收时余量原样留在源槽（否则玩家体验为丢件）");
        SimpleAssert.that(report.deltas.isEmpty(), "拒收不发网络通知");
        SimpleAssert.eq(0, ops.announcements.size(), "没有 delta 就完全不 post，避免空批白刷全网");

        // classify 的优先级：失联 > 无请求量/全量入仓 > 无写权限 > 分区拒收 > 满 > 部分
        SimpleAssert.eq(PocketReceipt.LOST, PocketReceipt.classify(false, true, true, 8, 8), "解析不到元件优先报失联");
        SimpleAssert.eq(PocketReceipt.NO_ACCESS, PocketReceipt.classify(true, false, false, 8, 8), "无写权限不得被误报成分区问题");
        SimpleAssert.eq(PocketReceipt.FULL, PocketReceipt.classify(true, true, true, 8, 8), "可接受但原样退回即元件满");
        SimpleAssert.eq(PocketReceipt.PARTIAL, PocketReceipt.classify(true, true, true, 8, 3), "退回量小于请求量即部分写入");
        SimpleAssert.eq(PocketReceipt.OK, PocketReceipt.classify(true, true, true, 8, 0), "无余量即全部成功");
        SimpleAssert.eq(PocketReceipt.OK, PocketReceipt.classify(true, true, false, 8, 0), "请求量为正但零余量按成功");
        SimpleAssert.that(PocketReceipt.FILTER_REJECTED.stopsBatch(), "拒收要停批顺延下一轮");
        SimpleAssert.that(!PocketReceipt.OK.stopsBatch(), "全部成功不停批");
    }

    private static void oneMergedPostPerBatch() {
        final StubOps ops = new StubOps();
        // 三格同一内容的物品 + 一格另一种内容，全走同一 (元件,通道) 对
        ops.fillSources(16, 16, 16, 5);
        ops.sources.set(1, new PocketChannelOps.SourceSlot(1, "i:2:0:", 16));
        ops.sources.set(3, new PocketChannelOps.SourceSlot(3, "i:2:0:", 5));

        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A, CELL_B), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(53, report.transferred, "瞬时通道一次穿完全部");
        // ★R84：服务面只吃绑定序前 ALLOWED_BOUND_CELLS(=1) 枚 ⇒ 第二枚即使还在表里也不再被服务。
        // 旧断言"两枚各服务一对"钉的是已被推翻的口径；本用例<b>刻意</b>让 CELL_B 继续留在表里，
        // 正是为了钉住"在表 ≠ 在跑"（数据层不收缩与入口面拒收是同一枚硬币的两面）。
        // ★R97 S2：快照里只有物品来源 ⇒ 只有 item 通道占对（fluid/essentia 无源可投不占对，
        // 桩件 typeId 门对它们的"无事可做"连尝试都不再发生）——transferred 不变、pairsServed 变 1。
        SimpleAssert.eq(1, report.pairsServed, "★一对元件 × 有源通道 = 1 对（R97 S2 无源通道不占对）");
        SimpleAssert.eq(1, ops.announcements.size(), "一次调用内只发一次网络通知（delta 合并）");
        final List<PocketChannelOps.Delta> posted = ops.announcements.get(0);
        SimpleAssert.eq(2, posted.size(), "同 (元件,通道,内容) 的多笔 delta 必须合并成一条");
        long total = 0L;
        for (PocketChannelOps.Delta delta : posted) {
            total += delta.amount;
            SimpleAssert.that(delta.amount > 0L, "注入方向的 delta 必须为正（抽取方向为负）");
            SimpleAssert.eq(CELL_A, delta.diskuuid, "第二枚元件本轮零入仓，不产生 delta");
        }
        SimpleAssert.eq(53L, total, "合并后的带符号量总和等于实际穿入量");
        SimpleAssert.eq("item", posted.get(0).typeId, "首轮通道 = item（轮转按 diskuuid 独立）");
    }

    /**
     * ★R16/R62 的分工：<b>冷却走墙钟，节拍走倒计时</b>。
     * <p>
     * 这里刻意只用 {@code ops.tick} 大步前进（等价于"跑了很久"）而墙钟不动 ⇒ 冷却必须<b>纹丝不动</b>；
     * 反过来墙钟推进而 tick 不动 ⇒ 冷却照减。两个方向一起断言，才能证明冷却没有被偷偷挂到 tick 上。
     */
    private static void burstCooldownUsesWallClockOnly() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources("i:1:0:", 4);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final NBTTagCompound pocketTag = new NBTTagCompound();

        SimpleAssert.that(PocketChannelManager.INSTANCE.requestBurst(player, bindings, pocketTag, ops), "首次瞬时通道应受理");
        SimpleAssert.eq(
            (long) PocketConstants.BURST_COOLDOWN_SECONDS,
            PocketChannelManager.burstRemaining(PocketChannelManager.INSTANCE.peek(player), pocketTag, BASE_MS + 1L),
            "刚触发即满冷却");

        final long tickBefore = ops.tick;
        ops.tick += 20L * 600L; // 十分钟的游戏内 tick
        SimpleAssert.eq(
            (long) PocketConstants.BURST_COOLDOWN_SECONDS - 1L,
            PocketChannelManager
                .burstRemaining(PocketChannelManager.INSTANCE.peek(player), pocketTag, BASE_MS + 1_000L),
            "tick 大步前进而墙钟只走 1 秒 ⇒ 冷却几乎不减（证明冷却不吃 tick）");
        SimpleAssert.that(ops.tick > tickBefore, "本用例确实推进了 tick 基准");

        SimpleAssert.eq(
            5L,
            PocketChannelManager
                .burstRemaining(PocketChannelManager.INSTANCE.peek(player), pocketTag, BASE_MS + 5_000L),
            "墙钟过 5 秒 ⇒ 余 5 秒");
        SimpleAssert.eq(
            1L,
            PocketChannelManager
                .burstRemaining(PocketChannelManager.INSTANCE.peek(player), pocketTag, BASE_MS + 9_999L),
            "墙钟过 9.999 秒 ⇒ 整除向下取整仍余 1 秒（口径照 NekoTradeHistory）");
        SimpleAssert.eq(
            0L,
            PocketChannelManager
                .burstRemaining(PocketChannelManager.INSTANCE.peek(player), pocketTag, BASE_MS + 10_000L),
            "满 10 秒 ⇒ 放行");
        ops.nowMs = BASE_MS + 10_000L;
        ops.fillSources("i:1:0:", 4);
        SimpleAssert
            .that(PocketChannelManager.INSTANCE.requestBurst(player, bindings, pocketTag, ops), "冷却到点后再次瞬时通道应受理");
        SimpleAssert.eq(BASE_MS + 10_000L, PocketChannelState.readDeviceLastBurstAtMs(pocketTag), "设备维冷却起点随新一次触发刷新");
        PocketChannelManager.INSTANCE.reset();
    }

    // ------------------------------------------------------------------ ghost 配置

    private static void filterKeysCarryNoChannelIndex() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(config.add(7, item(7, 2621, 7, "AAA")), "物品声明可加入");
        SimpleAssert.eq(Boolean.FALSE, config.add(7, item(7, 2621, 7, "AAA")), "同槽二次声明是覆盖，不报新增");
        SimpleAssert.that(config.add(0, fluid(0, "water")), "流体声明可加入（索引 0 合法）");
        SimpleAssert.that(config.add(47, essence(47, "essentia", "aer")), "源质声明可加入");
        SimpleAssert.eq(3, config.size(), "三条声明");

        final NBTTagCompound root = new NBTTagCompound();
        config.writeTo(root);
        assertNoChannelIndexCarried(root);

        final PocketFilterConfig back = PocketFilterConfig.readFrom(root);
        // 载荷键式样不变：三类键里都没有任何索引
        SimpleAssert.eq(
            Arrays.asList("i:2621:7:AAA", "f:water", "e:essentia:aer"),
            keysOf(back),
            "载荷键式样与往返必须逐字稳定（声明序 = 插入序，跨区域不重排）");

        // 通道注册序变化（整合包 mod 增减）后落档内容必须一字不差：证明载荷键里确实没存通道索引
        final NBTTagCompound again = new NBTTagCompound();
        back.writeTo(again);
        SimpleAssert.eq(root.toString(), again.toString(), "二次往返必须完全一致（任何通道索引参与落档都会在这里暴露）");

        SimpleAssert
            .eq("e:essentia:aer", PocketFilterConfig.essenceKey("essentia", "aer"), "源质键 = typeId 字符串 + aspect tag");
        SimpleAssert.eq("f:lava", PocketFilterConfig.fluidKey("lava"), "流体键 = fluidName");
        SimpleAssert.eq("i:2621:7:", PocketFilterConfig.itemKey(2621, 7, ""), "无 nbt 的物品键尾部仍是空串");
        final PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey("i:2621:7:AAA");
        SimpleAssert.that(parsed instanceof PocketFilterConfig.ItemFilter, "物品键可反解");
        SimpleAssert.eq("i:2621:7:AAA", parsed.key(), "反解后键不变");
        SimpleAssert.eq(PocketConstants.FILTER_SLOT_UNSET, parsed.slotIndex(), "反解出的载荷不带槽位（未设置哨兵）");
        SimpleAssert.eq(Boolean.FALSE, config.add(1, parsed), "未挂槽的载荷不得入表");
        SimpleAssert.that(config.removeAt(Kind.FLUID, 0), "按（区域, 槽）解绑");
        SimpleAssert.eq(2, config.size(), "解绑后剩两条");
        SimpleAssert.eq(Boolean.FALSE, config.contains("f:water"), "解绑后不再含该载荷键");
        SimpleAssert.eq(Boolean.FALSE, config.removeAt(Kind.FLUID, 0), "重复解绑必须无副作用");
    }

    /**
     * 载荷侧不得出现任何"通道索引/列表下标"：源质与流体声明每个字段都必须是 TAG_String=8；
     * 物品声明允许的整数字段只有 {@code itemId}、{@code meta}（它们本身就是身份）与
     * {@code slotIndex}（R38 要求的被转换槽索引，与通道索引无关）。
     */
    private static void assertNoChannelIndexCarried(NBTTagCompound root) {
        final NBTTagCompound domain = domainOf(root);
        final NBTTagList essentia = domain.getTagList(PocketConstants.FILTER_ESSENTIA, 10);
        SimpleAssert.eq(1, essentia.tagCount(), "源质声明一条");
        assertAllStringFields(essentia.getCompoundTagAt(0), "源质声明");
        final NBTTagList fluids = domain.getTagList(PocketConstants.FILTER_FLUIDS, 10);
        assertAllStringFields(fluids.getCompoundTagAt(1), "流体声明");
        final NBTTagCompound itemEntry = domain.getTagList(PocketConstants.FILTER_ITEMS, 10)
            .getCompoundTagAt(0);
        SimpleAssert.that(
            itemEntry.hasKey(PocketConstants.FILTER_ITEM_ID, 3) && itemEntry.hasKey(PocketConstants.FILTER_META, 3)
                && itemEntry.hasKey(PocketConstants.FILTER_SLOT, 3),
            "物品声明只允许 itemId/meta/slotIndex 三个整数字段");
        for (String key : itemEntry.func_150296_c()) {
            SimpleAssert.that(
                PocketConstants.FILTER_ITEM_ID.equals(key) || PocketConstants.FILTER_META.equals(key)
                    || PocketConstants.FILTER_NBT.equals(key)
                    || PocketConstants.FILTER_SLOT.equals(key),
                "物品声明出现额外字段：只允许 itemId/meta/nbt/slotIndex，实得 " + key);
        }
    }

    private static void assertAllStringFields(NBTTagCompound entry, String label) {
        for (String key : entry.func_150296_c()) {
            if (PocketConstants.FILTER_SLOT.equals(key)) {
                SimpleAssert.that(entry.hasKey(key, 3), label + " 的 slotIndex 必须是 TAG_Int=3");
                continue;
            }
            SimpleAssert.that(entry.hasKey(key, 8), label + " 的字段 " + key + " 必须是字符串（TAG_String=8）");
        }
    }

    private static List<String> keysOf(PocketFilterConfig config) {
        final List<String> keys = new ArrayList<>();
        for (PocketFilterConfig.Filter filter : config.filters()) {
            keys.add(filter.key());
        }
        return keys;
    }

    // ------------------------------------------------------------------ D 批 · S6 通道服务端

    /**
     * ★R87-a 改钉（旧钉"推送/拉取互斥"已被双相并存覆盖）+ R39b 保留点：
     * <ul>
     * <li>无 ghost ⇒ 纯推送：只跑注入相，{@code extract} 一次都不调；</li>
     * <li>有 ghost ⇒ <b>双相</b>：注入相照常跑（推送不再被声明关死），补满相按声明抽取，
     * 两相合并成一份 Report、批尾仍只发一次网络通知；补满相 delta 为<b>负</b>（R7 带符号通知，
     * 与注入相同键合并后可为净负）。</li>
     * </ul>
     * 中途把 ghost 配置清空/加上也不能改变本次运行的相构成（{@link PocketChannelState#pullMode()}
     * 是激活时算的那一次，R87-a 起语义 = "本次运行含补满相"），这条也在本用例里钉住。
     */
    private static void pullModeWhenFilterPresentElsePush() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final PocketCellBindings bindings = bindingsOf(CELL_A);

        // 1) 无 ghost ⇒ 纯推送（只有注入相）
        final StubOps push = new StubOps();
        push.fillSources(3, 3);
        SimpleAssert.that(
            PocketChannelManager.INSTANCE
                .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), push, 1),
            "推送模式通道应受理");
        final PocketChannelState pushed = PocketChannelManager.INSTANCE.peek(player);
        SimpleAssert.eq(Boolean.FALSE, pushed.pullMode(), "无 ghost 声明 ⇒ pullMode=false（本次运行不含补满相）");
        driveToBatch(player, bindings, push);
        SimpleAssert.that(push.injectCalls > 0, "推送模式确实调了 inject");
        SimpleAssert.eq(0, push.extractCalls.size(), "推送模式一次都没调 extract");
        SimpleAssert.eq(Boolean.FALSE, pushed.pullMode(), "跑过一批后模式位不变（激活时算一次）");
        PocketChannelManager.INSTANCE.reset();

        // 2) 有 ghost ⇒ 双相：注入照跑 + 按声明补满（R87-a：互斥口径作废）
        final StubOps pull = new StubOps();
        pull.extractable.put("i:1:0:", 7);
        pull.fillSources(4);
        final PocketFilterConfig filters = new PocketFilterConfig();
        SimpleAssert.that(filters.add(5, item(5, 1, 0, "")), "第 5 格声明要 i:1:0:");
        SimpleAssert.that(
            PocketChannelManager.INSTANCE
                .openChannel(player, PocketChannelState.Mode.SHORT, bindings, filters, new NBTTagCompound(), pull, 1),
            "双相模式通道应受理");
        final PocketChannelState pulling = PocketChannelManager.INSTANCE.peek(player);
        SimpleAssert.that(pulling.pullMode(), "ghost 配置非空 ⇒ pullMode=true（服务端算的那一次 = 本次运行含补满相）");
        driveToBatch(player, bindings, pull);
        SimpleAssert.that(pull.injectCalls > 0, "★R87-a：有声明也照常注入（推送向不再被互斥关死）");
        SimpleAssert.that(!pull.extractCalls.isEmpty(), "补满相确实按声明抽取");
        SimpleAssert.eq("i:1:0:", pull.extractCalls.get(0), "抽取用的就是那条 ghost 声明的载荷键");
        SimpleAssert.eq(5, pull.extractSlots.get(0), "抽取回填时带回了声明占用的槽号（复合键的后半段）");
        SimpleAssert.eq(1, pull.announcements.size(), "★双相合并后一批仍只发一次网络通知（R7）");
        // 两相合并的账目：注入 +4、补满 -7，同键合并成一条净负 delta
        final PocketChannelRunner.Report merged = pulling.lastReport();
        SimpleAssert.eq(11, merged.transferred, "★Report 合并：两相 transferred 累加（4 + 7）");
        SimpleAssert.eq(2, merged.pairsServed, "★Report 合并：pairsServed 累加（注入相 1 对 + 补满相 1 对；pairLimit 按相生效）");
        for (PocketChannelOps.Delta delta : pull.announcements.get(0)) {
            SimpleAssert.eq("i:1:0:", delta.contentKey, "delta 用载荷键标识内容（不含通道索引，R17）");
            SimpleAssert.eq(-3L, delta.amount, "★同键带符号合并：+4（注入）与 -7（抽取）合为净负一条");
        }

        // 3) 运行中途清空 ghost 配置 ⇒ 模式位仍是激活时算的那一次（不得中途换轨）
        filters.clear();
        SimpleAssert.that(pulling.pullMode(), "模式在激活时算一次：运行中删光 ghost 也不改本次轨道");
        PocketChannelManager.INSTANCE.reset();
    }

    /** 把短效通道推到第一批真的跑起来（★R100 起激活即 due=0 ⇒ 一次驱动就是第一批；旧"逐 tick 驱动到整拍"口径随开启即首批一起翻案）。 */
    private static void driveToBatch(UUID player, PocketCellBindings bindings, StubOps ops) {
        PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
    }

    /**
     * ★R87-a：Report 合并语义（用测试钉住）——计数与 deltas 全累加；lastReceipt
     * <b>失败码优先于成功码</b>、同为失败取后相、加数为 null 让位。
     */
    private static void reportMergeSemanticsPinned() {
        final PocketChannelRunner.Report inject = new PocketChannelRunner.Report();
        inject.pairsServed = 3;
        inject.transferred = 5;
        inject.full = 1;
        inject.lastReceipt = PocketReceipt.FULL;
        inject.deltas.add(new PocketChannelOps.Delta(CELL_A, "item", "i:1:0:", 5L));

        final PocketChannelRunner.Report refill = new PocketChannelRunner.Report();
        refill.pairsServed = 1;
        refill.transferred = 7;
        refill.lost = 1;
        refill.noChannel = 2;
        refill.lastReceipt = PocketReceipt.LOST;
        refill.deltas.add(new PocketChannelOps.Delta(CELL_A, "item", "i:2622:0:", -7L));

        final PocketChannelRunner.Report merged = new PocketChannelRunner.Report();
        PocketChannelRunner.mergeInto(merged, inject);
        PocketChannelRunner.mergeInto(merged, refill);
        SimpleAssert.eq(4, merged.pairsServed, "pairsServed 累加");
        SimpleAssert.eq(12, merged.transferred, "transferred 累加");
        SimpleAssert.eq(1, merged.full, "full 累加");
        SimpleAssert.eq(1, merged.lost, "lost 累加");
        SimpleAssert.eq(2, merged.noChannel, "noChannel 累加");
        SimpleAssert.eq(2, merged.deltas.size(), "deltas 拼接（批尾 flush 前合并，双相批正是这么用的）");
        SimpleAssert.eq(PocketReceipt.LOST, merged.lastReceipt, "★同为失败码取后相（补满相的 LOST 覆盖注入相的 FULL）");

        // 失败码优先于成功码（两个方向都钉）
        final PocketChannelRunner.Report failThenOk = new PocketChannelRunner.Report();
        failThenOk.lastReceipt = PocketReceipt.FULL;
        final PocketChannelRunner.Report okAdd = new PocketChannelRunner.Report();
        okAdd.lastReceipt = PocketReceipt.OK;
        PocketChannelRunner.mergeInto(failThenOk, okAdd);
        SimpleAssert.eq(PocketReceipt.FULL, failThenOk.lastReceipt, "★失败码优先：补满相的 OK 不得盖掉注入相的 FULL");
        final PocketChannelRunner.Report okThenFail = new PocketChannelRunner.Report();
        okThenFail.lastReceipt = PocketReceipt.OK;
        final PocketChannelRunner.Report failAdd = new PocketChannelRunner.Report();
        failAdd.lastReceipt = PocketReceipt.FULL;
        PocketChannelRunner.mergeInto(okThenFail, failAdd);
        SimpleAssert.eq(PocketReceipt.FULL, okThenFail.lastReceipt, "★反向同规则：后相的失败照样胜出");

        // null 让位：加数没有回执 ⇒ 保留原值
        final PocketChannelRunner.Report keep = new PocketChannelRunner.Report();
        keep.lastReceipt = PocketReceipt.PARTIAL;
        PocketChannelRunner.mergeInto(keep, new PocketChannelRunner.Report());
        SimpleAssert.eq(PocketReceipt.PARTIAL, keep.lastReceipt, "加数 lastReceipt 为 null ⇒ 让位");
    }

    /**
     * ★R97 S2 改钉（R87-b「全通道各服务一轮」的<b>新口径</b>）：多通道件每批对<b>有兼容来源的</b>通道
     * 各服务一轮、无源通道<b>不占对</b>；{@code pairLimit} 仍是硬上限。三通道都出现在候选里，正是
     * R87-c（handlerOf 直问元件）的消费侧表现：通道发现不再被宿主 cellsMap 的"只注册第一个命中"截成一条。
     */
    private static void multiChannelCellServesAllChannelsWithPairCap() {
        final StubOps ops = new StubOps();
        ops.addSource(0, "i:1:0:", 2, PocketChannelOps.SourceKind.ITEM);
        ops.addSource(1, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report all = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(2, all.pairsServed, "★有兼容源的两通道各服务一轮，essentia 无源不占对");
        // servedChannels 按每次 inject 记账（一对会尝试快照里的全部来源）⇒ 判序前先去重
        SimpleAssert
            .eq(Arrays.asList("item", "fluid"), distinctServedChannels(ops), "服务序 = channelIdsOf 的稳定序（无源通道被跳过）");
        SimpleAssert.eq(1002, all.transferred, "两路都真的搬了（物品 2 + 流体 1000）");

        // pairLimit=2 ⇒ 硬上限恰好放行两对；pairLimit=1 ⇒ 只有排在首位的 item 通道吃到配额
        ops.sources.clear();
        ops.addSource(0, "i:1:0:", 2, PocketChannelOps.SourceKind.ITEM);
        ops.addSource(1, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        ops.servedChannels.clear();
        final PocketChannelRunner.Report cappedTwo = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, 2, null);
        SimpleAssert.eq(2, cappedTwo.pairsServed, "pairLimit=2 两对都吃到");

        ops.sources.clear();
        ops.addSource(0, "i:1:0:", 2, PocketChannelOps.SourceKind.ITEM);
        ops.addSource(1, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        ops.servedChannels.clear();
        final PocketChannelRunner.Report cappedOne = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(1, cappedOne.pairsServed, "pairLimit 仍是硬上限（无源通道不占对 ⇒ 有源的两对分得开）");
        SimpleAssert.eq(Arrays.asList("item"), distinctServedChannels(ops), "唯一配额给了首位的 item 通道（跨批轮转见注入相公平用例）");

        // 候选为空 ⇒ noChannel 计数留痕（玩家读得到"这只元件没有通道"）
        final StubOps blind = new StubOps();
        blind.fillSources(2);
        blind.lost.add(CELL_A);
        final PocketChannelRunner.Report gone = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), blind, Integer.MAX_VALUE, null);
        SimpleAssert.eq(1, gone.lost, "失联元件走 lost 计数（不进通道循环）");
    }

    /**
     * ★R10：「分区 WHITELIST 拒收」与「元件已满」必须是两条玩家可见的通道。
     * <p>
     * 除了断言两个回执码本身不同，还断言<b>玩家读到的文案键</b>不同 —— 映射表
     * （{@code NekoPocketPanel#receiptOfReport}）把两者并成一条就是本条裁定的实质失效，
     * 而编译与运行都不会报错。
     */
    private static void partitionWhitelistReceiptDiffersFromCellFull() {
        // 元件容量无限、但该载荷不在分区白名单里
        final StubOps rejected = new StubOps();
        rejected.capacity.put(CELL_A + "#item", 100);
        rejected.rejected.add("i:1:0:");
        rejected.fillSources(8);
        final PocketChannelRunner.Report denied = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), rejected, 1, null);

        // 分区放行、但元件一点空间都没有
        final StubOps full = new StubOps();
        full.capacity.put(CELL_A + "#item", 0);
        full.fillSources(8);
        final PocketChannelRunner.Report stuffed = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), full, 1, null);

        SimpleAssert.eq(PocketReceipt.FILTER_REJECTED, denied.lastReceipt, "分区未列出 ⇒ FILTER_REJECTED");
        SimpleAssert.eq(PocketReceipt.FULL, stuffed.lastReceipt, "容量为零 ⇒ FULL");
        SimpleAssert.that(denied.lastReceipt != stuffed.lastReceipt, "两个码不得是同一个常量");
        SimpleAssert.eq(0, denied.full, "拒收不得计成元件满");
        SimpleAssert.eq(0, stuffed.filterRejected, "元件满不得计成分区拒收");
        SimpleAssert.eq(1, denied.filterRejected, "拒收自己计数");
        SimpleAssert.eq(1, stuffed.full, "满自己计数");
        SimpleAssert.eq(8, rejected.sources.get(0).count, "两种失败余量都原样留在源槽（不吞件）");
        SimpleAssert.eq(8, full.sources.get(0).count, "同上（元件满）");

        final String deniedKey = NekoPocketPanel.receiptOfReport(denied);
        final String fullKey = NekoPocketPanel.receiptOfReport(stuffed);
        SimpleAssert.eq("gtit.pocket.receipt.partition_denied", deniedKey, "拒收 → 分区文案键");
        SimpleAssert.eq("gtit.pocket.receipt.cell_full", fullKey, "元件满 → 满文案键");
        SimpleAssert.that(!deniedKey.equals(fullKey), "玩家可见文案必须两条（混用即'东西不见了'）");
    }

    /**
     * ★R95 门控放宽（推翻 R24/R70 的"selected 即门控"旧口径）：{@code onUpdate} 体内不得再有
     * {@code !selected} 字面、也不得按槽号重新加门（vanilla 只 tick 手持 36 格，证据
     * {@code InventoryPlayer.java:343-348}），而三个 driver 的挂载必须都还在（摘门 ≠ 撤功能）；
     * {@code isWorkActive} 含 CHANNEL_PERSIST 常亮腿（帧带常亮的唯一来源）。
     */
    private static void onUpdateGateRemovedKeepsAllDrivers() {
        final java.util.List<String> item = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java");
        if (item == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 「关背包续作」的源码半边【未验】（★不是通过）");
            return;
        }
        final int upd = methodStart(
            item,
            "public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {");
        // ★R96 S11：体段搬进 runPassives ⇒ 视野按 passiveRegionEnd 扩到那一法之尾（★断言原文与数值未动）
        final int updEnd = passiveRegionEnd(item, upd);
        SimpleAssert.that(upd >= 0, "★必须按 5 参签名定位 onUpdate（GT-compat 形参元数变了要同步本判据）");
        SimpleAssert.eq(0, countRegionCode(item, upd, updEnd, "!selected"), "★R95 摘掉的正是这条门：体内不得再有 !selected 字面");
        SimpleAssert.eq(0, countRegionCode(item, upd, updEnd, "slot !="), "同理不得按槽号重新加门（背包任意格 ⇒ 槽号不参与判定）");
        SimpleAssert.that(
            regionContainsCode(item, upd, updEnd, "world.isRemote || !(entity instanceof EntityPlayer"),
            "只保留服务端 + 玩家两条检查");
        for (final String leg : new String[] { "PocketChannelDriver.onItemTick(", "PocketDistillDriver.onItemTick(",
            "PocketMagnetDriver.onItemTick(" }) {
            SimpleAssert.that(regionContainsCode(item, upd, updEnd, leg), "★门放宽后三个 driver 都还挂着：" + leg);
        }
        SimpleAssert.that(
            regionContainsCode(item, upd, updEnd, "tickDown(root, PocketConstants.UI_WORK_TICKS)"),
            "工作倒计时仍在（帧带的 tick 账没被摘门顺手带走）");
        // ---- isWorkActive 的常亮腿 ----
        final int work = methodStart(item, "public static boolean isWorkActive(ItemStack stack) {");
        final int workEnd = methodStart(item, "public static boolean isOpenFlag(ItemStack stack) {");
        SimpleAssert.that(work >= 0 && workEnd > work, "定位 isWorkActive / isOpenFlag");
        SimpleAssert.that(
            regionContainsCode(item, work, workEnd, "isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)"),
            "★常亮腿含 CHANNEL_PERSIST 组合谓词（★R96 起这一型是组合谓词，关掉开关即不常亮）");
        // ★★R96 S5 改口（断言改、用例名不动，验收 B4）：旧断言写作"常亮腿排在倒计时两键之前 ⇒
        // 有位就不再依赖倒计时"，而那<b>正是假读数本身</b> —— 位一置起帧带就常亮，而那一版谁都开不起
        // 通道（激活真空，r96-ret1 §2.5）。S5 把常亮腿挪进唯一判据 isChannelWorkLive，并给它加了
        // 第二问"有活通道在场" ⇒ 这里改钉"帧带经那条唯一判据问位图"，位置先后不再是判据。
        SimpleAssert.that(
            regionContainsCode(item, work, methodEnd(item, work), "isChannelWorkLive("),
            "★常亮腿改走唯一判据（★不再由裸位图单独点亮；第二问「有活通道在场」的判据与用例见 " + "channel_always_on_promise_requires_live_channel）");
        SimpleAssert.that(
            item.stream()
                .anyMatch(s -> s.contains("InventoryPlayer.java:343")),
            "javadoc 里必须留着 vanilla tick 链的证据指针（摘门的依据可追溯）");
    }

}

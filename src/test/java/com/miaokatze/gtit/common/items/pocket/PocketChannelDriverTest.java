// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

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
        cases
            .put("pull_mode_when_filter_present_else_push", PocketChannelDriverTest::pullModeWhenFilterPresentElsePush);
        cases.put(
            "partition_whitelist_receipt_differs_from_cell_full",
            PocketChannelDriverTest::partitionWhitelistReceiptDiffersFromCellFull);
        cases.put("ticks_per_second_is_single_source_and_ceils", PocketChannelDriverTest::ticksPerSecondSingleSource);
        cases.put("extract_batch_stops_only_on_cell_side_receipts", PocketChannelDriverTest::extractBatchStopCondition);
        cases.put("report_merge_semantics_pinned", PocketChannelDriverTest::reportMergeSemanticsPinned);
        cases.put(
            "multi_channel_cell_serves_all_channels_with_pair_cap",
            PocketChannelDriverTest::multiChannelCellServesAllChannelsWithPairCap);
        cases.put("refill_only_missing_quantity", PocketChannelDriverTest::refillOnlyMissingQuantity);
        TestRunner.run(PocketChannelDriverTest.class, cases);
    }

    private static void extractBatchStopCondition() {

        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.OK.stopsExtractBatch(), "OK 不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.NO_CHANNEL.stopsExtractBatch(), "★没有该通道 = 这一条声明的事，不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.TARGET_FULL.stopsExtractBatch(), "★落点已满 = 这一条声明的事，不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.PARTIAL.stopsExtractBatch(), "部分成交不停批（余量本就该由下一条继续要）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FULL.stopsExtractBatch(), "元件满是注入方向的结论，抽取侧不停批");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FILTER_REJECTED.stopsExtractBatch(), "分区拒收同上（抽取本就不受分区限制）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.LOST.stopsExtractBatch(), "★失联 ⇒ 停批（这只元件给不出更多，顺延下一轮）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.NO_ACCESS.stopsExtractBatch(), "★无读权限 ⇒ 停批（同上一条同类）");

        SimpleAssert.eq(
            Boolean.TRUE,
            PocketReceipt.NO_CHANNEL.stopsBatch(),
            "stopsBatch() 本体未动（R87 起注入批不再读它，改读 stopsInjectBatch）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.TARGET_FULL.stopsBatch(), "同上（本体语义保持，防把三条判据的本体合并改写）");

        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.LOST.stopsInjectBatch(), "★失联仍停批（顺延下一轮）");
        SimpleAssert.eq(Boolean.TRUE, PocketReceipt.NO_ACCESS.stopsInjectBatch(), "★无写权限仍停批（同类）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FULL.stopsInjectBatch(), "★元件满不停批（记失败后跳过该来源继续）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.FILTER_REJECTED.stopsInjectBatch(), "★分区拒收不停批（同上）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.NO_CHANNEL.stopsInjectBatch(), "★无该通道不停批（计数留痕后继续）");
        SimpleAssert.eq(Boolean.FALSE, PocketReceipt.PARTIAL.stopsInjectBatch(), "部分成交不停批（余量留原槽，后续来源继续）");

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

        final StubOps stopper = new StubOps();
        stopper.forcedExtract.put(first.key(), PocketReceipt.LOST);
        stopper.extractable.put(second.key(), 5);
        stopper.extractable.put(third.key(), 5);
        final PocketChannelRunner.Report stopped = PocketChannelRunner
            .runRefillBatch(bindings, null, filters, stopper, 1, 64);
        SimpleAssert.eq(1, stopper.extractCalls.size(), "★队首 LOST 必须 break 掉本对的剩余声明（顺延下一轮）");
        SimpleAssert.eq(1, stopped.lost, "LOST 计数走 accountFailure（玩家读得到「没认出的元件」）");

        final StubOps fullTarget = new StubOps();
        fullTarget.forcedExtract.put(first.key(), PocketReceipt.TARGET_FULL);
        fullTarget.extractable.put(second.key(), 5);
        fullTarget.extractable.put(third.key(), 5);
        PocketChannelRunner.runRefillBatch(bindings, null, filters, fullTarget, 1, 64);
        SimpleAssert.eq(3, fullTarget.extractCalls.size(), "★队首 TARGET_FULL 不停批（「落点满」是这一条的稳态）");
    }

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

    }

    private static void cooldownUsesWallClock() {
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(0L, BASE_MS, 10), "从未触发即无冷却");
        SimpleAssert.eq(0L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS, 0), "冷却秒数非正即无冷却");
        SimpleAssert.eq(10L, PocketChannelState.remainingCooldownSeconds(BASE_MS, BASE_MS, 10), "刚触发即满冷却");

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

        SimpleAssert.eq("fluid", cursor.next(CELL_A, CHANNELS), "先推进一轮");
        SimpleAssert.eq("item", cursor.next(CELL_A, Arrays.asList("item", "essentia")), "候选收缩后找不到上次 typeId 即从 0 开始");
    }

    private static void rotationKeyedByUuidString() {
        final PocketRotationCursor cursor = new PocketRotationCursor();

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

    private static void rotationSurvivesHandlerRecreation() {
        final StubOps ops = new StubOps();
        final PocketRotationCursor cursor = new PocketRotationCursor();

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
        SimpleAssert.that(ops.announcements.isEmpty(), "拒收不发网络通知");
        SimpleAssert.eq(0, ops.announcements.size(), "没有 delta 就完全不 post，避免空批白刷全网");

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

        ops.fillSources(16, 16, 16, 5);
        ops.sources.set(1, new PocketChannelOps.SourceSlot(1, "i:2:0:", 16));
        ops.sources.set(3, new PocketChannelOps.SourceSlot(3, "i:2:0:", 5));

        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A, CELL_B), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(53, report.transferred, "瞬时通道一次穿完全部");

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

        SimpleAssert.eq(
            Arrays.asList("i:2621:7:AAA", "f:water", "e:essentia:aer"),
            keysOf(back),
            "载荷键式样与往返必须逐字稳定（声明序 = 插入序，跨区域不重排）");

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

    private static void pullModeWhenFilterPresentElsePush() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final PocketCellBindings bindings = bindingsOf(CELL_A);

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

        final PocketChannelRunner.Report merged = pulling.lastReport();
        SimpleAssert.eq(11, merged.transferred, "★Report 合并：两相 transferred 累加（4 + 7）");
        SimpleAssert.eq(2, merged.pairsServed, "★Report 合并：pairsServed 累加（注入相 1 对 + 补满相 1 对；pairLimit 按相生效）");
        for (PocketChannelOps.Delta delta : pull.announcements.get(0)) {
            SimpleAssert.eq("i:1:0:", delta.contentKey, "delta 用载荷键标识内容（不含通道索引，R17）");
            SimpleAssert.eq(-3L, delta.amount, "★同键带符号合并：+4（注入）与 -7（抽取）合为净负一条");
        }

        filters.clear();
        SimpleAssert.that(pulling.pullMode(), "模式在激活时算一次：运行中删光 ghost 也不改本次轨道");
        PocketChannelManager.INSTANCE.reset();
    }

    private static void driveToBatch(UUID player, PocketCellBindings bindings, StubOps ops) {
        PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
    }

    private static void reportMergeSemanticsPinned() {
        StubOps ops = new StubOps();
        ops.fillSources(5, 7);
        ops.sources.set(1, new PocketChannelOps.SourceSlot(1, "i:2:0:", 7));
        ops.forcedInject.put("i:1:0:", PocketReceipt.FULL);
        PocketFilterConfig filters = new PocketFilterConfig();
        filters.add(2, item(2, 3, 0, ""));
        ops.extractable.put("i:3:0:", 4);
        PocketChannelRunner.Report report = PocketChannelRunner
            .runDualPhase(bindingsOf(CELL_A), null, filters, true, ops, 1);
        SimpleAssert.eq(2, report.pairsServed, "Independent quotas");
        SimpleAssert.eq(11, report.transferred, "Full first slot does not prevent push and refill");
        SimpleAssert.eq(1, report.full, "Full counted once");
        SimpleAssert.eq(PocketReceipt.FULL, report.lastReceipt, "A later success cannot mask a failure");
        SimpleAssert.eq(1, ops.announcements.size(), "One notification");
        SimpleAssert.eq(
            2,
            ops.announcements.get(0)
                .size(),
            "Two changed keys");
    }

    private static void multiChannelCellServesAllChannelsWithPairCap() {
        final StubOps ops = new StubOps();
        ops.addSource(0, "i:1:0:", 2, PocketChannelOps.SourceKind.ITEM);
        ops.addSource(1, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report all = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(2, all.pairsServed, "★有兼容源的两通道各服务一轮，essentia 无源不占对");

        SimpleAssert
            .eq(Arrays.asList("item", "fluid"), distinctServedChannels(ops), "服务序 = channelIdsOf 的稳定序（无源通道被跳过）");
        SimpleAssert.eq(1002, all.transferred, "两路都真的搬了（物品 2 + 流体 1000）");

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

        final StubOps blind = new StubOps();
        blind.fillSources(2);
        blind.lost.add(CELL_A);
        final PocketChannelRunner.Report gone = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), blind, Integer.MAX_VALUE, null);
        SimpleAssert.eq(1, gone.lost, "失联元件走 lost 计数（不进通道循环）");
    }

    private static void partitionWhitelistReceiptDiffersFromCellFull() {

        final StubOps rejected = new StubOps();
        rejected.capacity.put(CELL_A + "#item", 100);
        rejected.rejected.add("i:1:0:");
        rejected.fillSources(8);
        final PocketChannelRunner.Report denied = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), rejected, 1, null);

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

    private static void refillOnlyMissingQuantity() {
        for (int cap : new int[] { 1, 64, 1024, 4096, 2_000_000_000, Integer.MAX_VALUE }) {
            for (long stored : new long[] { 0, cap - 1L, cap, cap + 1L, 16_000_000_000L }) {
                int missing = PocketAeChannelOps.demand(Integer.MAX_VALUE, Long.MAX_VALUE, stored, cap);
                SimpleAssert.eq(Math.max(0L, cap - stored), (long) missing, "Refill only the gap");
                SimpleAssert.eq(
                    0,
                    PocketAeChannelOps.demand(Integer.MAX_VALUE, Long.MAX_VALUE, stored + missing, cap),
                    "A second refill is idempotent");
            }
        }
    }
}

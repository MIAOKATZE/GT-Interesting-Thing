// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelDriver;
import com.miaokatze.gtit.common.items.pocket.channel.PocketChannelSessions;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketChannelPersistTest {

    private PocketChannelPersistTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("short_channel_uses_relative_countdown", PocketChannelPersistTest::shortChannelCadence);
        cases.put("short_channel_survives_tick_base_rewind", PocketChannelPersistTest::tickBaseRewindKeepsCadence);
        cases.put(
            "channel_persist_refuels_at_batch_boundary",
            PocketChannelPersistTest::channelPersistRefuelsAtBatchBoundary);
        cases.put(
            "channel_persist_activation_reachable_from_production",
            PocketChannelPersistTest::channelPersistActivationReachableFromProduction);
        cases.put(
            "channel_persist_closed_loop_never_presses_button",
            PocketChannelPersistTest::channelPersistClosedLoopNeverPressesButton);
        cases.put("channel_persist_burst_still_payable", PocketChannelPersistTest::channelPersistBurstStillPayable);
        cases.put(
            "channel_always_on_promise_requires_live_channel",
            PocketChannelPersistTest::channelAlwaysOnPromiseRequiresLiveChannel);
        cases.put(
            "channel_persist_switch_off_stops_channel_immediately",
            PocketChannelPersistTest::channelPersistSwitchOffStopsChannelImmediately);
        cases.put(
            "channel_freq_seconds_codec_default_and_commit",
            PocketChannelPersistTest::channelFreqSecondsCodecDefaultAndCommit);
        cases.put("channel_first_batch_fires_on_open", PocketChannelPersistTest::channelFirstBatchFiresOnOpen);
        cases.put("channel_conservative_skip_zero_write", PocketChannelPersistTest::channelConservativeSkipZeroWrite);
        cases.put("channel_session_restore_three_guards", PocketChannelPersistTest::channelSessionRestoreThreeGuards);
        cases.put(
            "channel_persist_tier_cadence_and_retime",
            PocketChannelPersistTest::channelPersistTierCadenceAndRetime);
        TestRunner.run(PocketChannelPersistTest.class, cases);
    }

    private static void shortChannelCadence() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources(2, 2);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final NBTTagCompound pocketTag = new NBTTagCompound();

        SimpleAssert.that(
            PocketChannelManager.INSTANCE
                .openChannel(player, PocketChannelState.Mode.SHORT, bindings, pocketTag, ops, 1),
            "短效通道应受理");
        final PocketChannelState state = PocketChannelManager.INSTANCE.peek(player);
        SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, state.remainingBatches(), "短效通道共 30 批（30 秒）");

        SimpleAssert.eq(0, state.ticksUntilDue(), "★R100 开启即首批：激活后倒计时为 0（下一次驱动立刻到期）");
        SimpleAssert.eq(0L, PocketChannelState.readDeviceLastBurstAtMs(pocketTag), "短效通道不写瞬时冷却字段（两码事）");
        SimpleAssert.eq(PocketChannelState.Mode.SHORT, state.mode(), "模式已登记");
        SimpleAssert.eq(PocketConstants.CHANNEL_TICK_PERIOD, state.periodTicks(), "手动道节拍恒 1s（R100 用户裁决：可调档位只作用于持续化道）");

        SimpleAssert.that(
            PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
            "★R100 开启瞬间立即执行第一批（激活后的第一次驱动就到期跑批）");
        SimpleAssert.eq(1, ops.announcements.size(), "第一批每拍一次 post");
        SimpleAssert
            .eq(PocketConstants.CHANNEL_TICK_PERIOD, state.ticksUntilDue(), "跑完一批重新装填整拍（finishBatch 不再引用 nowTick）");

        for (int tick = 1; tick < PocketConstants.CHANNEL_TICK_PERIOD; tick++) {
            SimpleAssert.eq(
                Boolean.FALSE,
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
                "第 " + (tick + 1) + " 次驱动未到拍（倒计时尚未归零）");
        }
        ops.fillSources(2, 2);
        SimpleAssert.that(
            PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
            "满 " + PocketConstants.CHANNEL_TICK_PERIOD + " 次驱动跑第二批（节拍仍是 1s 一批）");

        int batches = 2;
        while (batches < PocketConstants.SHORT_CHANNEL_BATCHES) {

            for (int tick = 1; tick < PocketConstants.CHANNEL_TICK_PERIOD; tick++) {

                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
            }
            ops.fillSources(2, 2);
            if (PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1)) {
                batches++;
            }
        }
        SimpleAssert
            .eq(PocketConstants.SHORT_CHANNEL_BATCHES, batches, "共跑满 30 批（立即首批计入预算，SHORT_CHANNEL_BATCHES 语义不动）");
        SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, ops.announcements.size(), "短效通道每一拍各发一次网络通知（每秒一次 post）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
            "30 批用尽后不再传输（短效通道故意不持久化，重载即止）");
        SimpleAssert.eq(0, PocketChannelManager.INSTANCE.trackedPlayers(), "停用的条目自然回收，不留内存");
        PocketChannelManager.INSTANCE.reset();
    }

    private static void tickBaseRewindKeepsCadence() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final StubOps ops = new StubOps();
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        ops.tick = 10_000L;
        SimpleAssert.that(
            PocketChannelManager.INSTANCE
                .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
            "短效通道应受理");

        int batches = 0;
        for (int i = 0; i < PocketConstants.CHANNEL_TICK_PERIOD * 3; i++) {

            if (i % 7 == 0) {
                ops.tick -= 500L;
            }
            ops.fillSources(2);
            if (PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1)) {
                batches++;
            }
        }
        SimpleAssert.eq(3, batches, "tick 基准一路回退仍按 20 次驱动一批推进（3 批）");
        SimpleAssert.that(ops.tick < 10_000L, "本用例确实把 tick 拨回了（否则是空转）");
        SimpleAssert.eq(
            PocketConstants.SHORT_CHANNEL_BATCHES - 3,
            PocketChannelManager.INSTANCE.peek(player)
                .remainingBatches(),
            "批数只随实际跑掉的批次递减");
        PocketChannelManager.INSTANCE.reset();
    }

    private static void channelPersistRefuelsAtBatchBoundary() {

        final PocketChannelState state = new PocketChannelState();
        SimpleAssert.that(state.activate(PocketChannelState.Mode.SHORT, 0L, 0L), "SHORT 装填报告发生了变化");
        SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, state.remainingBatches(), "起点 = 30 批");
        for (int i = 0; i < 3; i++) {
            state.finishBatch();
        }
        SimpleAssert
            .eq(PocketConstants.SHORT_CHANNEL_BATCHES - 3, state.remainingBatches(), "跑掉 3 批 ⇒ 27（finishBatch 逐批递减）");
        SimpleAssert.that(
            state.activate(PocketChannelState.Mode.SHORT, 0L, 0L),
            "★持续化的回满 = 再叫一次 activate（无新激活事件 ⇒ 无处扣费、无处进冷却）");
        SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, state.remainingBatches(), "★回满到 30（有位 ⇒ 不衰减）");
        SimpleAssert.eq(PocketConstants.CHANNEL_TICK_PERIOD, state.ticksUntilDue(), "节拍同值重装无害（仍是整拍）");
        SimpleAssert.eq(PocketChannelState.Mode.SHORT, state.mode(), "回满不改变模式");
        for (int i = 0; i < PocketConstants.SHORT_CHANNEL_BATCHES; i++) {
            state.finishBatch();
        }
        SimpleAssert.eq(0, state.remainingBatches(), "不再回满 ⇒ 30 批用尽归零");
        SimpleAssert.eq(PocketChannelState.Mode.NONE, state.mode(), "★无位时归零即回收（stop 分支仍在 ⇒ 常亮不是免死金牌）");
    }

    private static void channelPersistActivationReachableFromProduction() {
        PocketChannelManager manager = PocketChannelManager.INSTANCE;
        manager.reset();
        try {
            UUID player = UUID.fromString(CELL_A);
            ItemStack bag = s5PersistCarrier();
            PocketCellBindings bindings = bindingsOf(CELL_A);
            PocketFilterConfig filters = new PocketFilterConfig();
            SimpleAssert.that(
                !manager.ensurePersistentShortChannel(player, bag, new PocketCellBindings(), filters),
                "An unbound bag cannot own a channel");
            SimpleAssert
                .that(manager.ensurePersistentShortChannel(player, bag, bindings, filters), "Bound and enabled");
            PocketChannelState active = manager.peek(player);
            active.finishBatch();
            SimpleAssert.that(
                manager.ensurePersistentShortChannel(player, bag, bindings, filters),
                "Enabling an active channel is idempotent");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES - 1, active.remainingBatches(), "No budget reset");
            SimpleAssert.that(
                !manager.ensurePersistentShortChannel(player, bag, bindingsOf(CELL_B), filters),
                "Another bag cannot take over an active channel");
            SimpleAssert.that(active.sessionBindings() == bindings, "Preserve original owner");
        } finally {
            manager.reset();
        }
    }

    private static void channelPersistClosedLoopNeverPressesButton() {
        final UUID player = UUID.fromString(CELL_A);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources(2, 2);
        try {

            PocketChannelManager.INSTANCE.reset();
            final ItemStack carrier = s5PersistCarrier();
            SimpleAssert
                .that(PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.CHANNEL_PERSIST), "前置：持续化生效（位图 ∧ 未关闭）");
            SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "起点：peek 不建条目 ⇒ 真空");
            int witness = 0;
            for (int tick = 0; tick < 1000; tick++) {
                if (PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1)) {
                    witness++;
                }
            }
            SimpleAssert.eq(0, witness, "★半边①：光有位、只问裸节拍 ⇒ 1000 拍一次传输都没有（这条把「记为完成」读成假的）");
            SimpleAssert.eq(0, ops.announcements.size(), "★半边①：一条网络通知都没发");
            SimpleAssert.eq(0, PocketChannelManager.INSTANCE.trackedPlayers(), "★半边①：连条目都不会被建出来");

            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);

            PocketSessions.register(new S5SessionShell(player, carrier, bindings, new PocketFilterConfig()));
            ops.fillSources(2, 2);
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            final PocketChannelState armed = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.that(
                armed != null && !armed.idle(),
                "★★B2 的决定性读数：装好插件、一次按钮都没按，走一拍<b>生产宿主腿</b>之后必须已经有活通道（修前读 null ⇒ 激活真空）");
            SimpleAssert.eq(PocketChannelState.Mode.SHORT, armed.mode(), "★装出来的就是短效那一种模式（不是新造的第三种状态）");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, armed.remainingBatches(), "一条完整的 30 批（激活口不打折）");
            SimpleAssert.that(
                armed.sessionBindings() == bindings,
                "★快照的绑定表就是会话那一份的<b>对象身份</b>（否则下一拍被 driver 的实例守卫停道 = R85 D1 那一族）");
            SimpleAssert.that(armed.sessionFilters() != null, "ghost 配置成对挂上（缺它 ⇒ pullMode 无来源 ⇒ 补满相静默消失）");
            int batches = 0;

            final int driveBudget = PocketConstants.SHORT_CHANNEL_BATCHES
                * PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT)
                + PocketConstants.CHANNEL_TICK_PERIOD;
            for (int tick = 0; tick < driveBudget; tick++) {
                if (PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1)) {
                    batches++;
                }
                ops.fillSources(2, 2);
            }
            SimpleAssert
                .eq(PocketConstants.SHORT_CHANNEL_BATCHES, batches, "★被装起来的通道真的把 30 批穿完了（不是只建条目不跑货；按默认 5s 档的节拍）");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, ops.announcements.size(), "每批各一次网络通知");

            SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "30 批用尽即自然回收（★不留「已停但占内存」的条目）");
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE.peek(player) != null,
                "★回收后的下一拍又被装回来 ⇒ 有位 ⇒ 通道不会停（激活口幂等重入 = 永不停的另一半）");
            PocketChannelManager.INSTANCE.reset();
            PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, true);
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "★关掉开关 ⇒ 这一路跟着断（激活口读组合谓词，S1 的语义不许被绕过）");
            SimpleAssert.that(
                PocketUpgrades.hasUpgrade(carrier, PocketUpgradeType.CHANNEL_PERSIST),
                "★阳性对照：位还在 ⇒ 上面那个 null 确实是开关挡的，不是「顺手把插件卸了」");
        } finally {
            PocketChannelManager.INSTANCE.reset();
            PocketSessions.forget(player);
        }
    }

    private static void channelPersistBurstStillPayable() {

        PocketChannelManager.INSTANCE.reset();
        try {
            final UUID player = UUID.fromString(CELL_B);
            final PocketCellBindings bindings = bindingsOf(CELL_A);
            final StubOps ops = new StubOps();
            ops.fillSources(3, 3);
            final ItemStack carrier = s5PersistCarrier();
            final NBTTagCompound root = carrier.getTagCompound();
            SimpleAssert.that(
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.BURST, bindings, null, root, ops, 1),
                "★半边①：持续化位在场，瞬时通道在通道层仍被受理（manager 本来就没读这一位）");
            SimpleAssert.that(ops.announcements.size() >= 1, "受理之后真穿了货（★受理 ≠ 有效：这条不钉就是又一个绿≠有效）");
            SimpleAssert.that(PocketChannelState.readDeviceLastBurstAtMs(root) > 0L, "★设备维冷却照记（旧门一条不放宽）");
            ops.tick += 100L;
            SimpleAssert.eq(
                Boolean.FALSE,
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.BURST, bindings, null, root, ops, 1),
                "★第二次仍被冷却挡住 ⇒「恢复可用」不是「取消冷却」");
            PocketChannelManager.INSTANCE.reset();
            PocketChannelManager manager = PocketChannelManager.INSTANCE;
            SimpleAssert.that(
                manager.ensurePersistentShortChannel(player, carrier, bindings, new PocketFilterConfig()),
                "Persistent channel still available after burst");
            SimpleAssert.that(
                !manager.openChannel(player, PocketChannelState.Mode.BURST, bindings, null, root, ops, 1),
                "The same cooldown still applies");
            SimpleAssert.eq(
                PocketChannelState.Mode.SHORT,
                manager.peek(player)
                    .mode(),
                "Rejected burst does not cancel background transfer");
        } finally {
            PocketChannelManager.INSTANCE.reset();
        }
    }

    private static void channelAlwaysOnPromiseRequiresLiveChannel() {

        final ItemStack bare = s5PersistCarrier();
        SimpleAssert.eq(
            Boolean.FALSE,
            ItemNekoDimensionPocket.isWorkActive(bare),
            "★★B4：只装了持续化插件、一条通道都没在跑 ⇒ 帧带不得常亮（R95 读裸位图 ⇒ 修前此处必红）");
        ItemNekoDimensionPocket.startWorkTicks(bare, PocketConstants.CHANNEL_TICK_PERIOD);
        SimpleAssert.that(ItemNekoDimensionPocket.isWorkActive(bare), "★driver 续上的 work 位在场 ⇒ 常亮（真读数的等价物）");
        final ItemStack plain = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        plain.setTagCompound(new NBTTagCompound());
        ItemNekoDimensionPocket.startWorkTicks(plain, PocketConstants.CHANNEL_TICK_PERIOD);
        SimpleAssert.that(ItemNekoDimensionPocket.isWorkActive(plain), "★无位的普通短效通道照旧亮（本片只砍「位图单独点亮」这一条腿，倒计时那条一字不动）");
        final ItemStack switchedOff = s5PersistCarrier();
        PocketUpgradeSwitches.setOff(switchedOff.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, true);
        ItemNekoDimensionPocket.startWorkTicks(switchedOff, PocketConstants.CHANNEL_TICK_PERIOD);
        SimpleAssert.that(ItemNekoDimensionPocket.isWorkActive(switchedOff), "关着开关时 work 位仍单独成立（★S1 的倒计时腿不被本片改动）");
        ItemNekoDimensionPocket.startWorkTicks(switchedOff, -1);
        SimpleAssert.eq(
            Boolean.FALSE,
            ItemNekoDimensionPocket.isWorkActive(switchedOff),
            "★清掉 work 位 ⇒ 关着开关 + 没在跑 ⇒ 不亮（三态逐条对上）");
    }

    private static void channelPersistSwitchOffStopsChannelImmediately() {

        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources(2, 2);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        SimpleAssert.that(
            PocketChannelManager.INSTANCE
                .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
            "前置：装一条短效通道（与手动付费入口同一个激活口）");
        final PocketChannelState running = PocketChannelManager.INSTANCE.peek(player);
        SimpleAssert.that(running != null, "前置：条目在场");
        for (int tick = 0; tick < 2 * PocketConstants.CHANNEL_TICK_PERIOD; tick++) {
            ops.fillSources(2, 2);
            PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
        }
        SimpleAssert.eq(
            PocketConstants.SHORT_CHANNEL_BATCHES - 2,
            running.remainingBatches(),
            "★前置：两批已过而批次仍在 ⇒ 这一刻就是旧口径里「还要再等 28 秒」的那一段");
        running.markBurst(7_777_000L);
        final long burstMark = running.lastBurstAtMs();
        SimpleAssert.eq(Boolean.TRUE, PocketChannelManager.INSTANCE.stopChannel(player), "★停道口对一条在跑的通道返回 true");
        SimpleAssert.eq(running, PocketChannelManager.INSTANCE.peek(player), "Preserve the owner cooldown");
        SimpleAssert.that(
            PocketChannelManager.burstRemaining(running, new NBTTagCompound(), burstMark) > 0L,
            "Switching bags cannot bypass the cooldown");
        SimpleAssert.eq(PocketChannelState.Mode.NONE, running.mode(), "状态机回到 NONE");
        SimpleAssert.eq(0, running.remainingBatches(), "批次字段当场归零（旧口径这一刻读数是 28）");
        SimpleAssert.eq(0, running.ticksUntilDue(), "节拍倒计时一并归零");
        SimpleAssert.eq(null, running.sessionBindings(), "会话快照被清（★不是 openChannel(Mode.NONE) 那种挂回去的形状）");
        SimpleAssert.eq(burstMark, running.lastBurstAtMs(), "★停道不洗 burst 冷却（PocketChannelState#stop 明写不动冷却）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketChannelManager.INSTANCE.stopChannel(player),
            "第二次调用返回 false 且零写入（幂等：同值重复到达不许被变成「停两次」）");

        PocketChannelManager.INSTANCE.stateOf(player)
            .markBurst(8_888_000L);
        SimpleAssert
            .eq(Boolean.FALSE, PocketChannelManager.INSTANCE.stopChannel(player), "★空闲条目（含冷却镜像）不被 stopChannel 摘除");
        SimpleAssert.eq(1, PocketChannelManager.INSTANCE.trackedPlayers(), "条目仍在 ⇒ 玩家维冷却镜像仍在");
        PocketChannelManager.INSTANCE.reset();
    }

    private static void channelFreqSecondsCodecDefaultAndCommit() {

        SimpleAssert.eq(11, PocketConstants.CHANNEL_FREQ_TIERS_SECONDS.length, "档位表恰 11 档（兼容读口）");
        for (int tier = 1; tier < PocketConstants.CHANNEL_FREQ_TIERS_SECONDS.length; tier++) {
            SimpleAssert.that(
                PocketConstants.channelFreqTierSeconds(tier) > PocketConstants.channelFreqTierSeconds(tier - 1),
                "档位单调升（第 " + tier + " 档必须比前一档慢）");
        }
        SimpleAssert
            .eq(5, PocketConstants.channelFreqTierSeconds(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT), "默认档 = 5 秒/批");
        SimpleAssert.eq(
            100,
            PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT),
            "5s × 20 tick = 100（秒→tick 唯一换算点）");

        SimpleAssert.eq(1, PocketConstants.CHANNEL_FREQ_SECONDS_MIN, "★秒值域下界 1s（与手动道最快节拍同款）");
        SimpleAssert.eq(60, PocketConstants.CHANNEL_FREQ_SECONDS_MAX, "★秒值域上界 60s（R101 任务拍板）");
        SimpleAssert.eq(
            PocketConstants.CHANNEL_FREQ_SECONDS_DEFAULT,
            PocketConstants.channelFreqTierSeconds(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT),
            "默认秒值 = 旧默认档的秒值（不手抄 5）");
        SimpleAssert.eq(1, PocketConstants.channelFreqSecondsClamp(0), "0s 钳到下界");
        SimpleAssert.eq(60, PocketConstants.channelFreqSecondsClamp(60), "上界含 60");
        SimpleAssert.eq(60, PocketConstants.channelFreqSecondsClamp(61), "61s 钳回上界");
        SimpleAssert.eq(20, PocketConstants.channelFreqSecondsTicks(1), "1s = 20 tick");
        SimpleAssert.eq(1200, PocketConstants.channelFreqSecondsTicks(60), "60s = 1200 tick");

        final NBTTagCompound bareRoot = new NBTTagCompound();
        SimpleAssert.eq(
            PocketConstants.CHANNEL_FREQ_SECONDS_DEFAULT,
            PocketConstants.readChannelFreqSeconds(bareRoot),
            "无键 = 默认 5s（旧存档零迁移）");
        SimpleAssert.eq(false, bareRoot.hasKey(PocketConstants.CHANNEL_FREQ_SECONDS_KEY), "★读路径不建档（R53c）");
        final NBTTagCompound legacy = new NBTTagCompound();
        legacy.setInteger(PocketConstants.CHANNEL_FREQ_TIER_KEY, 1);
        SimpleAssert.eq(2, PocketConstants.readChannelFreqSeconds(legacy), "只有旧档位键 ⇒ 按表映射成秒（第 1 档 = 2s）");
        final NBTTagCompound legacySlow = new NBTTagCompound();
        legacySlow.setInteger(PocketConstants.CHANNEL_FREQ_TIER_KEY, 10);
        SimpleAssert.eq(60, PocketConstants.readChannelFreqSeconds(legacySlow), "旧最慢档 600s 越新域 ⇒ 读侧钳到 60s");
        final NBTTagCompound dirtyTier = new NBTTagCompound();
        dirtyTier.setInteger(PocketConstants.CHANNEL_FREQ_TIER_KEY, 99);
        SimpleAssert.eq(5, PocketConstants.readChannelFreqSeconds(dirtyTier), "脏档位（越界档）经默认档映射 = 5s");
        final NBTTagCompound both = new NBTTagCompound();
        both.setInteger(PocketConstants.CHANNEL_FREQ_TIER_KEY, 10);
        both.setInteger(PocketConstants.CHANNEL_FREQ_SECONDS_KEY, 10);
        SimpleAssert.eq(10, PocketConstants.readChannelFreqSeconds(both), "两键同场 ⇒ 新键优先");
        final NBTTagCompound dirty = new NBTTagCompound();
        dirty.setInteger(PocketConstants.CHANNEL_FREQ_SECONDS_KEY, 99);
        SimpleAssert.eq(60, PocketConstants.readChannelFreqSeconds(dirty), "脏秒值（越上界）钳回 60，不抛、不写");

        SimpleAssert.eq(30, PocketConfigPanel.parseFreqSecondsInput("30"), "合法十进制整数原样回");
        SimpleAssert.eq(5, PocketConfigPanel.parseFreqSecondsInput(" 5 "), "首尾空白容忍");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput(""), "空串 ⇒ 0（调用方回显现值）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput(null), "null ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("5s"), "带字母 ⇒ 0（仅全数字）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("3.5"), "小数点 ⇒ 0（仅全数字）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("0"), "0 越下界 ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("61"), "61 越上界 ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("99999999999"), "溢出 ⇒ 0");

        SimpleAssert.eq(false, PocketConstants.writeChannelFreqSeconds(null, 30), "无根 ⇒ 不写");
        final NBTTagCompound fresh = new NBTTagCompound();
        SimpleAssert.eq(false, PocketConstants.writeChannelFreqSeconds(fresh, 0), "越下界 ⇒ 拒写");
        SimpleAssert.eq(false, fresh.hasKey(PocketConstants.CHANNEL_FREQ_SECONDS_KEY), "拒写 ⇒ 键都没建（不建档纪律）");
        SimpleAssert.eq(
            false,
            PocketConstants.writeChannelFreqSeconds(fresh, PocketConstants.CHANNEL_FREQ_SECONDS_DEFAULT),
            "目标 = 现读（默认 5s）⇒ 同值零写入（连点不刷整栈同步）");
        SimpleAssert.eq(false, fresh.hasKey(PocketConstants.CHANNEL_FREQ_SECONDS_KEY), "同值 ⇒ 键都没建");
        SimpleAssert.that(PocketConstants.writeChannelFreqSeconds(fresh, 60), "真改（5s → 60s）写入成立");
        SimpleAssert.eq(60, PocketConstants.readChannelFreqSeconds(fresh), "写后读回同一值");
        SimpleAssert.eq(false, PocketConstants.writeChannelFreqSeconds(fresh, 60), "重复同一目标 ⇒ 第二次零写入（目标值语义，不是翻一下）");
        final NBTTagCompound legacyCarrier = new NBTTagCompound();
        legacyCarrier.setInteger(PocketConstants.CHANNEL_FREQ_TIER_KEY, 6);
        SimpleAssert.that(PocketConstants.writeChannelFreqSeconds(legacyCarrier, 60), "旧档载体真改 ⇒ 写入成立");
        SimpleAssert.that(legacyCarrier.hasKey(PocketConstants.CHANNEL_FREQ_TIER_KEY), "★写腿只写新键：旧档位键一字不动（键名冻结纪律）");
        SimpleAssert.eq(60, legacyCarrier.getInteger(PocketConstants.CHANNEL_FREQ_SECONDS_KEY), "新键落的是秒值");
    }

    private static void channelFirstBatchFiresOnOpen() {
        PocketChannelManager.INSTANCE.reset();
        PocketSessions.forget(UUID.fromString(CELL_A));
        try {

            final UUID player = UUID.fromString(CELL_A);
            final StubOps ops = new StubOps();
            ops.fillSources(2, 2);
            final PocketCellBindings bindings = bindingsOf(CELL_A);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
                "前置：手动短效道受理");
            final PocketChannelState manual = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.eq(0, manual.ticksUntilDue(), "★手动道激活即 due=0（fireFirstBatchNow）");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, manual.remainingBatches(), "立即首批不动批预算（首批照常计入 30 批）");
            SimpleAssert
                .that(PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1), "★开启后的第一次驱动立即跑第一批");
            SimpleAssert.eq(1, ops.announcements.size(), "首批一次网络通知");
            PocketChannelManager.INSTANCE.reset();

            PocketSessions.forget(player);
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);
            final ItemStack carrier = s5PersistCarrier();
            PocketSessions.register(new S5SessionShell(player, carrier, bindings, new PocketFilterConfig()));
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            final PocketChannelState armed = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.that(armed != null && !armed.idle(), "前置：一拍宿主腿把持续化道装起来");
            SimpleAssert.eq(0, armed.ticksUntilDue(), "★★持续化道同样开启即 due=0（两条激活口一个口径）");
            SimpleAssert.eq(
                PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT),
                armed.periodTicks(),
                "持续化道节拍 = 载体档位（无键 ⇒ 默认 5s = 100 tick，不是手动道的 1s）");
            ops.fillSources(2, 2);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
                "★持续化道开启后的第一次驱动立即跑第一批（免开背包的第一批货不用等一整拍）");
        } finally {
            PocketChannelManager.INSTANCE.reset();
            PocketSessions.forget(UUID.fromString(CELL_A));
        }
    }

    private static void channelConservativeSkipZeroWrite() {
        PocketChannelManager.INSTANCE.reset();
        try {
            final UUID player = UUID.fromString(CELL_A);
            final StubOps ops = new StubOps();

            final PocketCellBindings bindings = bindingsOf(CELL_A);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
                "前置：纯推送道（pullMode=false ⇒ 无补满相）受理");
            final PocketChannelState state = PocketChannelManager.INSTANCE.peek(player);

            SimpleAssert.eq(
                Boolean.FALSE,
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
                "★空口袋 + 无补满相 ⇒ 本拍早退（不执行方法体）");
            SimpleAssert.eq(0, ops.announcements.size(), "★零同步（一条网络通知都没发）");
            SimpleAssert.eq(0, ops.injectCalls, "★方法体未执行（inject 一次都没被叫到）");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES, state.remainingBatches(), "★零批消耗（30 批预算只被真跑过的批扣）");
            SimpleAssert.eq(PocketChannelState.Mode.SHORT, state.mode(), "★通道不断开（仍是 SHORT）");
            SimpleAssert
                .eq(PocketConstants.CHANNEL_TICK_PERIOD, state.ticksUntilDue(), "★跳过后按原节拍重装倒计时（每节拍问一次，不是每 tick）");

            for (int tick = 1; tick < PocketConstants.CHANNEL_TICK_PERIOD; tick++) {
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
            }
            SimpleAssert.eq(
                Boolean.FALSE,
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
                "第二个到期拍仍跳（空转幂等）");
            SimpleAssert.eq(0, ops.announcements.size(), "空转一整拍后仍零同步");

            ops.fillSources(2, 2);
            int drove = 0;
            boolean ran = false;
            while (!ran && drove < PocketConstants.CHANNEL_TICK_PERIOD + 1) {
                ran = PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
                drove++;
            }
            SimpleAssert.that(ran, "★货一到位，批照常跑（跳过没有把通道卡死）");
            SimpleAssert.eq(PocketConstants.SHORT_CHANNEL_BATCHES - 1, state.remainingBatches(), "真跑过的第一批照常扣预算");
            PocketChannelManager.INSTANCE.reset();

            final StubOps pull = new StubOps();
            final PocketFilterConfig filters = new PocketFilterConfig();
            SimpleAssert.that(filters.add(5, item(5, 1, 0, "")), "第 5 格声明（⇒ 本次运行含补满相）");
            pull.extractable.put("i:1:0:", 3);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE.openChannel(
                    player,
                    PocketChannelState.Mode.SHORT,
                    bindings,
                    filters,
                    new NBTTagCompound(),
                    pull,
                    1),
                "前置：双相道受理");
            SimpleAssert.that(
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, pull, 1),
                "★含补满相 ⇒ 口袋侧快照为空也不跳（补满需求在元件侧，口袋读数不许冒充元件事实）");
            SimpleAssert.that(!pull.extractCalls.isEmpty(), "补满相确实被问到（跳过判据没把补满一起吞掉）");
        } finally {
            PocketChannelManager.INSTANCE.reset();
        }
    }

    private static void channelSessionRestoreThreeGuards() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_B);
        PocketSessions.forget(player);
        try {
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);

            final ItemStack bare = s5PersistCarrier();
            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(holder, bare), "★空绑定 ⇒ 不复原（R96 S5 前置③）");
            SimpleAssert.eq(null, PocketSessions.peek(player), "★零登记（会话表里没有条目）");
            SimpleAssert.eq(
                false,
                bare.getTagCompound()
                    .hasKey(PocketConstants.BOUND_CELLS),
                "★零 NBT 写（没为判定建任何键）");
            SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "★零通道条目（ensure 没被问到）");

            final ItemStack switchedOff = s5PersistCarrier();
            PocketUpgradeSwitches.setOff(switchedOff.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, true);
            bindingsOf(CELL_A).writeTo(switchedOff.getTagCompound());
            SimpleAssert
                .eq(null, PocketChannelSessions.restoreIfBound(holder, switchedOff), "★关着持续化 ⇒ 不复原（S1 语义不被复原腿绕过）");
            SimpleAssert.eq(null, PocketSessions.peek(player), "关着开关 ⇒ 仍零登记");

            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(null, bare), "null 玩家 ⇒ 不复原");
            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(holder, null), "null 载体 ⇒ 不复原");

            final ItemStack carrier = s5PersistCarrier();
            bindingsOf(CELL_A).writeTo(carrier.getTagCompound());

            holder.inventory.mainInventory[12] = carrier;
            final PocketSession restored = PocketChannelSessions.restoreIfBound(holder, carrier);
            SimpleAssert.that(restored != null, "persist 生效 + 绑定非空 ⇒ 复原成立");
            SimpleAssert.eq(restored, PocketSessions.peek(player), "★复原出的会话已登记（与面板开屏同一个登记单点）");
            SimpleAssert.eq(false, restored.isOpen(), "★headless 恒 isOpen=false（retire 判据一致，防复原-退役振荡）");
            SimpleAssert.eq(player, restored.playerId(), "会话认的是本玩家");
            SimpleAssert.that(restored.isHeldByOwner(), "Native inventory contains this session's carrier");
            holder.inventory.mainInventory[12] = null;
            SimpleAssert.that(!restored.isHeldByOwner(), "Detached carrier cannot retain live ownership");
            holder.inventory.mainInventory[12] = carrier;
            SimpleAssert.eq(
                false,
                restored.bindings()
                    .isEmpty(),
                "绑定表随之在场");
            SimpleAssert.eq(
                CELL_A,
                restored.bindings()
                    .cells()
                    .get(0),
                "绑定读得回同一枚元件（档 → 内存同源）");

            PocketSessions.forget(player);
            PocketChannelManager.INSTANCE.reset();
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            final PocketChannelState armed = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.that(armed != null && !armed.idle(), "★★免开背包的正身：登录后一拍生产宿主腿 = 复原会话 + 装起活道（R95 时代这条路必须先开一次界面）");
            SimpleAssert.that(PocketSessions.peek(player) != null, "驱动腿复原出的会话已登记（下一拍的会话身份守卫认的就是它）");
        } finally {
            PocketChannelManager.INSTANCE.reset();
            PocketSessions.forget(player);
        }
    }

    private static void channelPersistTierCadenceAndRetime() {

        final int slowest = PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIERS_SECONDS.length - 1);
        final PocketChannelState state = new PocketChannelState();
        state.activate(PocketChannelState.Mode.SHORT, 0L, 0L, slowest);
        SimpleAssert.eq(slowest, state.ticksUntilDue(), "四参 activate 按档位装整拍（600s = 12000 tick）");
        SimpleAssert.eq(slowest, state.periodTicks(), "节拍随激活进状态");
        for (int tick = 0; tick < slowest; tick++) {
            state.advanceClock();
        }
        SimpleAssert.that(state.due(), "走满整拍到期");
        state.finishBatch();
        SimpleAssert.eq(slowest, state.ticksUntilDue(), "finishBatch 按<b>本次</b>节拍重装（不是全局 1s 常量）");
        for (int tick = 0; tick < 10; tick++) {
            state.advanceClock();
        }
        state.retime(PocketConstants.channelFreqTierTicks(0));
        SimpleAssert.eq(PocketConstants.channelFreqTierTicks(0), state.periodTicks(), "retime 换新节拍（600s → 1s）");
        SimpleAssert
            .eq(PocketConstants.channelFreqTierTicks(0), state.ticksUntilDue(), "★倒计时钳进新节拍（旧档余量不带过来：调档当场生效的正身）");
        state.retime(slowest);
        SimpleAssert.eq(PocketConstants.channelFreqTierTicks(0), state.ticksUntilDue(), "★retime 只钳不放（往慢调不把剩余倒计时放大）");
        SimpleAssert.eq(
            PocketConstants.SHORT_CHANNEL_BATCHES - 1,
            state.remainingBatches(),
            "retime 不动批预算（批次数只归 finishBatch 管）");

        PocketChannelManager.INSTANCE.reset();
        try {
            final UUID player = UUID.fromString(CELL_A);
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);
            final PocketCellBindings bindings = bindingsOf(CELL_A);

            final ItemStack carrier = s5PersistCarrier();
            PocketSessions.register(new S5SessionShell(player, carrier, bindings, new PocketFilterConfig()));
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            PocketChannelState armed = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.that(armed != null, "前置：默认档载体装道");
            SimpleAssert.eq(
                PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT),
                armed.periodTicks(),
                "无键 ⇒ 活道节拍 = 默认 5s 档（旧存档零迁移）");

            SimpleAssert.that(
                PocketConstants
                    .writeChannelFreqSeconds(carrier.getTagCompound(), PocketConstants.CHANNEL_FREQ_SECONDS_MAX),
                "前置：频率写到上界 60s");
            PocketChannelManager.INSTANCE.retimePersistentChannel(player, carrier);
            SimpleAssert.eq(
                PocketConstants.channelFreqSecondsTicks(PocketConstants.CHANNEL_FREQ_SECONDS_MAX),
                armed.periodTicks(),
                "★频率立即生效：写腿后活道当场换到新节拍");

            PocketChannelManager.INSTANCE.reset();
            final StubOps ops = new StubOps();
            ops.fillSources(2);
            final ItemStack plainCarrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
            plainCarrier.setTagCompound(new NBTTagCompound());
            SimpleAssert.that(
                PocketConstants.writeChannelFreqSeconds(plainCarrier.getTagCompound(), 30),
                "前置：载体带上 30s 频率值（手动道不被改写的对照要有数据在场）");
            SimpleAssert.that(
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
                "前置：手动道受理（载体没装持续化）");
            final PocketChannelState manual = PocketChannelManager.INSTANCE.peek(player);
            PocketChannelManager.INSTANCE.retimePersistentChannel(player, plainCarrier);
            SimpleAssert.eq(
                PocketConstants.CHANNEL_TICK_PERIOD,
                manual.periodTicks(),
                "★手动付费道节拍不被频率腿改写（R100 用户裁决：可调档位只作用于持续化道）");
        } finally {
            PocketChannelManager.INSTANCE.reset();
            PocketSessions.forget(UUID.fromString(CELL_A));
        }
    }

    private static final class S5SessionShell extends MageSessionShell {

        private final PocketCellBindings s5Bindings;
        private final PocketFilterConfig s5Filters;
        int idles;

        S5SessionShell(UUID playerId, ItemStack carrier, PocketCellBindings bindings, PocketFilterConfig filters) {
            super(playerId, carrier);
            this.s5Bindings = bindings;
            this.s5Filters = filters;
        }

        @Override
        public PocketCellBindings bindings() {
            return s5Bindings;
        }

        @Override
        public PocketFilterConfig filters() {
            return s5Filters;
        }

        @Override
        public void persistIdle() {
            idles++;
        }

        @Override
        public int distillInputSlots() {
            return 0;
        }

        @Override
        public ItemStack distillInputStack(int index) {
            return null;
        }
    }

}

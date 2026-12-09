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

public final class PocketChannelPersistTest {

    private PocketChannelPersistTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("short_channel_uses_relative_countdown", PocketChannelPersistTest::shortChannelCadence);
        cases.put("short_channel_survives_tick_base_rewind", PocketChannelPersistTest::tickBaseRewindKeepsCadence);
        cases.put("channel_persist_refuels_at_batch_boundary", PocketChannelPersistTest::channelPersistRefuelsAtBatchBoundary);
        cases.put("channel_persist_activation_reachable_from_production", PocketChannelPersistTest::channelPersistActivationReachableFromProduction);
        cases.put("channel_persist_closed_loop_never_presses_button", PocketChannelPersistTest::channelPersistClosedLoopNeverPressesButton);
        cases.put("channel_persist_burst_still_payable", PocketChannelPersistTest::channelPersistBurstStillPayable);
        cases.put("channel_always_on_promise_requires_live_channel", PocketChannelPersistTest::channelAlwaysOnPromiseRequiresLiveChannel);
        cases.put("channel_persist_switch_off_stops_channel_immediately", PocketChannelPersistTest::channelPersistSwitchOffStopsChannelImmediately);
        cases.put("channel_freq_seconds_codec_default_and_commit", PocketChannelPersistTest::channelFreqSecondsCodecDefaultAndCommit);
        cases.put("channel_first_batch_fires_on_open", PocketChannelPersistTest::channelFirstBatchFiresOnOpen);
        cases.put("channel_conservative_skip_zero_write", PocketChannelPersistTest::channelConservativeSkipZeroWrite);
        cases.put("channel_session_restore_three_guards", PocketChannelPersistTest::channelSessionRestoreThreeGuards);
        cases.put("channel_persist_tier_cadence_and_retime", PocketChannelPersistTest::channelPersistTierCadenceAndRetime);
        TestRunner.run(PocketChannelPersistTest.class, cases);
    }

    /**
     * 短效通道的节拍 = <b>相对 tick 倒计时</b>（R62 修正 R60 后的定稿口径）。
     * <p>
     * 本用例在 D 批被改写过一次：旧写法驱动的是"绝对到期时刻"（把 {@code ops.tick} 一次 +20
     * 然后调用一次 {@code tickShortChannel}），而 {@code nextDueTick = nowTick + 20} 与
     * 跨维不连续的 {@code player.ticksExisted} 绑在一起正是 R59e 点名的静默停摆根因。
     * 现在的驱动方式与真实宿主一致：<b>每 tick 调一次</b> {@code tickShortChannel}
     * （vanilla 的 {@code InventoryPlayer#decrementAnimations} 就是这个节奏）。
     */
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
        // ★★R100 翻案（需求 4：开启瞬间立即执行第一批，due=0 形式）：旧钉「激活时装填整拍倒计时
        // （不在激活那一拍跑第一批）」随 PocketChannelManager#openChannel 里那条旧裁定一起作废——
        // 激活口自己把倒计时清零（fireFirstBatchNow），下一次宿主驱动（≤1 tick 后）就是第一批。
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
        // 之后每 20 次驱动一批（第 1…19 次驱动都不到拍：倒计时 19→1）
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
            // 每拍重新装满源槽：等价于玩家往背包里补货，用来验证"每秒一次 post"的节拍而非容量
            for (int tick = 1; tick < PocketConstants.CHANNEL_TICK_PERIOD; tick++) {
                // 每拍整批要 20 次驱动：这里喂满 19 次，第 20 次由下面的调用完成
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

    /**
     * ★R62 的正向断言：<b>tick 基准回退不影响推进</b>。
     * <p>
     * 1.7.10 跨维会重建 {@code EntityPlayerMP}，{@code ticksExisted} 因此不连续（R59e）。
     * 绝对到期在这种基准上会"永远等不到"；相对倒计时只认"被驱动了几次"，所以把
     * {@code ops.currentTick()} 一路往回拨，通道仍必须每 20 次驱动跑一批。
     */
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
            // 每 7 次驱动就把 tick 基准往回拨一大截（模拟跨维重建后的计数归零/回退）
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

    /**
     * ★R95 通道持续化：SHORT 模式的批边界<b>回满</b>与无位时的照旧衰减，两半都在
     * {@link PocketChannelState} 上真驱动（回满复用 {@code activate} 这一个装填单点 ⇒ 不是第二台状态机）；
     * driver 的接线与服务端按钮早退走源码半边机检。
     * <p>
     * ★★<b>R96 S4 改口（原注释的自辩被同文件证伪，不许留）</b>：这一句原来把"扫源码"整块推给一条
     * 做不到的前提，写作「World / EntityPlayer / <b>MUI2 的面板类在本 JVM 里造不出来</b>」。事实是
     * ① 同文件 {@code real_slot_count_assertion_...} 早就在纯 JVM 真造 189 个 {@code ModularSlot}，
     * ② R96 S4 的 {@code stack_limit_enforcement_asked_by_modular_container} 更进一步真调
     * {@code ModularContainer.stackLimit}（<b>MUI2 的类可以加载、静态方法可以直接调</b>）。
     * 真正不可构造的只有 <b>Panel 本体</b>（私有构造器 + 需要 {@code PlayerInventoryGuiData}）与
     * {@code World}/{@code EntityPlayer} ⇒ 本用例走源码半边的<b>真实理由</b>是那两样，不是「MUI2 碰不得」。
     * 后续任何「JVM 造不出来所以只钉文本」的说法，先在同文件找反例。
     */
    private static void channelPersistRefuelsAtBatchBoundary() {
        // ---- 行为半边：衰减 ⇒ 回满 ⇒ 不再回满时归零回收 ----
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
        // ---- 源码半边①：driver 的回满点在批边界、只复用 activate 一个装填口 ----
        final java.util.List<String> driver = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/channel/PocketChannelDriver.java");
        if (driver == null) {
            System.out.println("[NOTE] 读不到 PocketChannelDriver.java ⇒ 「批边界回满」的接线半边【未验】（★不是通过）");
        } else {
            final int tick = methodStart(
                driver,
                "public static void onItemTick(ItemStack stack, World world, EntityPlayer player, int slot, boolean isHeld) {");
            final int tickEnd = methodEnd(driver, tick);
            SimpleAssert.that(tick >= 0, "★必须按签名定位 driver.onItemTick（改名/挪签名即红）");
            final int ranBatch = firstCodeLineWith(driver, tick, tickEnd, "if (ranBatch)");
            // ★R96 S5 改口（断言改、用例名不动）：这一判的位图读点从 1 处变 2 处 —— 原来只有批边界
            // 回满那一处，S5 在真空支又补了一处"有位 ⇒ 保证有道"。因此"回满紧随位判定"必须<b>在
            // if (ranBatch) 之后</b>找那一位判定，否则读到的是真空支那一处，行序判据就空转了。
            final int persistIf = firstCodeLineWith(
                driver,
                ranBatch,
                tickEnd,
                "PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)");
            final int refuel = firstCodeLineWith(driver, tick, tickEnd, "state.activate(");
            SimpleAssert.that(ranBatch >= 0 && persistIf > ranBatch, "★回满在批边界之内（if (ranBatch) 之后），不是独立状态机");
            SimpleAssert.that(refuel > persistIf, "回满点紧随 CHANNEL_PERSIST 位判定");
            // ★R101 钉值翻新：回满那一行的节拍来自频率秒值口 channelFreqSecondsTicks(readChannelFreqSeconds)
            // （秒值域 [1,60]、旧档位键映射兼容，单源在 PocketConstants；旧 channelFreqTierTicks 钉随秒值化作废，
            // 语义一行不动、只换节拍来源）。
            SimpleAssert.that(
                regionContainsCode(driver, tick, tickEnd, "channelFreqSecondsTicks("),
                "★回满装填的节拍来自频率秒值口（channelFreqSecondsTicks 单源换算，域 [1,60]），不是全局 1s 常量");
            SimpleAssert.eq(
                1,
                countRegionCode(driver, tick, tickEnd, "state.activate("),
                "★全方法体内 activate 恰 1 处（批次装填单点只有一个，不回满第二条路；★R96 S5 的真空支"
                    + "那条腿走 PocketChannelManager 的激活口，不在这里多出一条 activate）");
            SimpleAssert.eq(
                2,
                countRegionCode(driver, tick, tickEnd, "isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)"),
                "★持续化读点恰 2 处 = 批边界回满 + 真空支激活（读到 1 = S5 那条腿被摘掉 ⇒ 激活真空回来；" + "读到 3 = 长出第三个说法）");
            SimpleAssert.eq(
                0,
                countRegionCode(driver, tick, tickEnd, "remainingBatches = "),
                "driver 不自己写批次字段（批次权威只在 PocketChannelState）");
        }
        // ---- 源码半边②：服务端常开支（★R96 S5 整段重写，见下方删除说明）----
        final java.util.List<String> handler = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        if (handler == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒ 「performChannelRequest 常开支」的半边【未验】");
        } else {
            // ★★R96 S5（TP-S5 验收 5）本用例的旧钉 <b>已被删除</b>，不是被改弱：
            // 被删的是这三行 + 那两条断言 ——
            // final int ret = firstCodeLineWith(handler, receipt, reqEnd, "return;");
            // final int identify = firstCodeLineWith(handler, req, reqEnd, "gtit.pocket.receipt.unrecognised");
            // final int deduct = firstCodeLineWith(handler, req, reqEnd, "tryDeduct");
            // SimpleAssert.that(ret > receipt && ret < identify, "★早退在识别/冷却/扣费三重点检之前");
            // SimpleAssert.that(deduct > identify, "扣费点仍在其后");
            // 它把"早退排在三重点检之前"当成<b>通过条件</b>来钉，而那正是造成激活真空的那一行本身
            // （r96-ret1 §3.2 点名："这条用例主动锁死了造成激活真空的那一行"）。留着它，S5 修好也
            // 会红；改弱它，就等于没人记得那里曾钉错过 ⇒ 整段删掉，可达性改由
            // channel_persist_activation_reachable_from_production 用行为与形状两条一起钉。
            final int req = methodStart(handler, "void performChannelRequest(PocketChannelState.Mode mode) {");
            final int reqEnd = methodEnd(handler, req);
            SimpleAssert.that(req >= 0, "定位 performChannelRequest");
            final int persistIf = firstCodeLineWith(
                handler,
                req,
                reqEnd,
                "isActive(runtime.knownCarrier(), PocketUpgradeType.CHANNEL_PERSIST)");
            final int receipt = firstCodeLineWith(handler, req, reqEnd, "gtit.pocket.channel.always_on");
            SimpleAssert.that(persistIf >= 0 && receipt > persistIf, "★有位 ⇒ 回 always_on 粘性回执（不静默吞掉点击）");
            SimpleAssert.eq(1, countRegionCode(handler, req, reqEnd, "always_on"), "常开回执键恰 1 处（单源）");
            // ★★R96 S2 收口（旧断言只改文本、名字不动）：常开支的判据从位图直读换成组合谓词。
            // 留成 hasUpgrade 的后果比"开关对按钮没作用"更坏 —— driver 的回满腿（S1 读点③）已经吃开关，
            // 这里却还按位图早退 ⇒ 玩家关掉常开后<b>既不自动续批、也按不动按钮</b>，两头都不通而两侧断言全绿。
            // ★阳性对照：把这一行改回 hasUpgrade ⇒ 下面那条 0 立刻红。
            // ★R96 S5 之后"早退排在三重点检之前"这个<b>形状</b>仍然成立（短效那一支照旧不扣费、不进冷却），
            // 但它不再是本用例的通过条件 —— 它锁死过可达性（见上面那段删除说明）。
            SimpleAssert.that(
                regionContainsCode(handler, req, reqEnd, "PocketUpgradeSwitches.isActive("),
                "★常开支必须读组合谓词（开关一置起，这一判就该放行到手动通道）");
            SimpleAssert.eq(
                0,
                countRegionCode(handler, req, reqEnd, "PocketUpgrades.hasUpgrade("),
                "★阳性对照就位：服务端按钮早退改回位图直读 ⇒ 本行红");
        }
    }

    // ================================================================== ★R96 S5（TP-S5）通道持续化：四条反证
    //
    // ★★这一组四条的存在理由：R95 把「通道持续化」记为已完成、套件全绿、门禁 0 FAIL，而玩家实机
    // 什么都没发生（取证 {@code .qoder/tmp/r96-ret1.md} §2）。算式一直是对的
    // （{@code PocketChannelState#activate} 的回满不清快照），错的是<b>可达性</b>：全仓唯一能造出
    // SHORT 状态的生产入口是 {@code performChannelRequest} 尾部那条 {@code openChannel}，而它被
    // <b>同一个位</b>的早退关在门外；driver 的续批腿又排在 {@code if (ranBatch)} 之内，而
    // {@code ranBatch} 要求"已经有活通道"（{@code peek} 不建条目）⇒ 闭环死锁。
    // ⇒ 四条判据一律钉<b>执法点被问到</b>，一条都不再钉算式；★B1/B2 修前必须是红的。
    // 与既有用例的分工：{@code channel_persist_refuels_at_batch_boundary} 钉回满<b>算式</b>（保留），
    // {@code short_channel_uses_relative_countdown} 钉<b>节拍</b>（保留），本组钉<b>位→道那条路</b>。

    /** ★S5 四条共用的源文件路径（通道三件 + 载体类 + GUI 两件）。 */
    private static final String R96_S5_DRIVER = "src/main/java/com/miaokatze/gtit/common/items/pocket/channel/PocketChannelDriver.java";

    private static final String R96_S5_MANAGER = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketChannelManager.java";

    private static final String R96_S5_ITEM = "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java";

    private static final String R96_S5_HANDLER = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java";

    private static final String R96_S5_BAND = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketBottomBand.java";

    private static final String R96_S5_PANEL = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java";

    private static final String R96_S5_REQUEST_SIG = "void performChannelRequest(PocketChannelState.Mode mode) {";

    /**
     * ★★验收 <b>B1（可达性，决定性的那条）</b>：{@code isActive(CHANNEL_PERSIST)} 为真的世界里，
     * <b>必须存在一条从生产代码到 {@code state.mode() == SHORT && !idle()} 的路</b>。
     * <p>
     * ★形状照 r96-ret1 §3.3 B1 的原文：那条二选一（常开支自己激活<b>或</b> driver 的真空支读持续化）
     * 在 R95 的代码里<b>两半都为假</b> ⇒ 本用例修前必红。三段各钉一处：
     * ① 激活口本体（住在 {@code PocketChannelManager}，★复用 {@code activate} 单点，不建第二台状态机）；
     * ② driver 的真空支问到它（"从不按按钮"那条路 = B2 的静态孪生）；
     * ③ 服务端的常开支不再是"什么都不做"（伪造包 / 旧客户端那一按也得把道起起来）。
     */
    private static void channelPersistActivationReachableFromProduction() {
        final java.util.List<String> driver = sourceLinesOrNull(R96_S5_DRIVER);
        final java.util.List<String> manager = sourceLinesOrNull(R96_S5_MANAGER);
        final java.util.List<String> handler = sourceLinesOrNull(R96_S5_HANDLER);
        if (driver == null || manager == null || handler == null) {
            System.out.println("[NOTE] 读不到 driver / manager / handler ⇒ B1 可达性【未验】（★不是通过）");
            return;
        }
        // ---- ① 生产激活口本体：ret1 §2.4 的穷尽表里它原本<b>不存在</b> ----
        final int arm = methodStart(manager, "public boolean ensurePersistentShortChannel(");
        SimpleAssert.that(arm >= 0, "★PocketChannelManager 上必须有一条「有位 ⇒ 保证有一条活 SHORT 通道」的生产激活口");
        final java.util.List<String> armBody = methodBodyOf(manager, arm);
        SimpleAssert
            .that(countCodeLinesIn(armBody, "PocketUpgradeSwitches.isActive(") >= 1, "★激活口自己读组合谓词（关掉开关 ⇒ 这条路也必须跟着断）");
        SimpleAssert
            .eq(0, countCodeLinesIn(armBody, "PocketUpgrades.hasUpgrade("), "★阳性对照就位：激活口改回裸位图 ⇒ 本行红（关着开关还能白拿一条道）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(armBody, "state.activate("),
            "★装填只走 PocketChannelState.activate 这一个单点（★禁止第二台通道状态机）");
        SimpleAssert.that(
            countCodeLinesIn(armBody, "attachSession(") >= 1,
            "★activate 与 attachSession 成对（缺快照 ⇒ 下一拍被 driver 的 sessionBindings 守卫就地停道）");
        SimpleAssert.eq(0, countCodeLinesIn(armBody, "new PocketChannelState("), "不新建状态条目（一律经 stateOf 拿那一份）");
        SimpleAssert.eq(0, countCodeLinesIn(armBody, "remainingBatches"), "激活口不写批次字段 ⇒ 批次权威仍只在 PocketChannelState 一处");
        // ---- ② driver 的真空支必须问到它（今天这一支是"无条件 retireIdleSession + return"）----
        final int dtick = methodStart(driver, R96_S5_DRIVER_SIG);
        SimpleAssert.that(dtick >= 0, "按签名定位 driver.onItemTick（改名/挪签名即红）");
        final int dtickEnd = methodEnd(driver, dtick);
        final int idleBranch = firstCodeLineWith(driver, dtick, dtickEnd, "if (state == null || state.idle())");
        final int afterIdle = firstCodeLineWith(driver, idleBranch, dtickEnd, "state.sessionBindings()");
        SimpleAssert.that(
            idleBranch >= 0 && afterIdle > idleBranch,
            "定位 driver 的真空支区间 [state == null || state.idle() , sessionBindings)");
        SimpleAssert.that(
            regionContainsCode(driver, idleBranch, afterIdle, "ensurePersistentShortChannel("),
            "★★B1 的决定性读数：真空支里必须问到激活口 —— 读到 0 就是「激活真空」本身（R95 的形状：这一支无条件回收会话后 return）");
        SimpleAssert.eq(
            1,
            countRegionCode(driver, dtick, dtickEnd, "state.activate("),
            "★driver 的 activate 仍恰 1 处（批边界回满那一条，不因本片多出一条路）");
        // ---- ③ 服务端的常开支不得是"什么都不做" ----
        final int req = methodStart(handler, R96_S5_REQUEST_SIG);
        SimpleAssert.that(req >= 0, "定位 performChannelRequest");
        final int reqEnd = methodEnd(handler, req);
        final int persistIf = firstCodeLineWith(
            handler,
            req,
            reqEnd,
            "isActive(runtime.knownCarrier(), PocketUpgradeType.CHANNEL_PERSIST)");
        final int receipt = firstCodeLineWith(handler, persistIf, reqEnd, "gtit.pocket.channel.always_on");
        final int branchReturn = firstCodeLineWith(handler, receipt, reqEnd, "return;");
        SimpleAssert
            .that(persistIf >= 0 && receipt > persistIf && branchReturn > receipt, "有位 ⇒ 回 always_on 粘性回执（★不静默吞点击）");
        SimpleAssert.that(
            regionContainsCode(handler, persistIf, branchReturn, "ensurePersistentShortChannel("),
            "★常开支从「什么都不做」改成「幂等地保证有一条活 SHORT」⇒ 伪造包 / 旧客户端那一按也把道起起来");
    }

    /**
     * ★★验收 <b>B2（闭环反证，纯 JVM，不需 MUI2 / World 真身）</b>：把老用例
     * {@code short_channel_uses_relative_countdown} 的<b>前提交设反过来</b> —— 那条先
     * {@code openChannel} 再 tick，于是把"被质疑的那一步"当给定用，因此全绿（这正是它没抓到缺陷的原因）。
     * <p>
     * 三个半边：
     * ① <b>真空见证</b>（改前改后都该绿）：只装插件、只问裸节拍 ⇒ 1000 拍一次传输都没有
     * ⇒ 钉死「位 = 效果」这个假设是假的（= R95 台账犯的那件事）；
     * ② <b>★决定性半边（修前必红）</b>：装好插件、<b>一次按钮都没按</b>，走<b>一拍</b>生产宿主腿
     * {@link PocketChannelDriver#onItemTick} ⇒ 必须已经有一条活 SHORT 通道，并且此后每拍问的
     * 都是 driver 在批边界问的那一条生产方法 ⇒ 30 批真的穿完；
     * ③ 用尽回收后的<b>下一拍又被装回来</b>（"永不停"的另一半）+ 关掉开关 ⇒ 这条路跟着断（S1 语义不被绕过）。
     */
    private static void channelPersistClosedLoopNeverPressesButton() {
        final UUID player = UUID.fromString(CELL_A);
        final PocketCellBindings bindings = bindingsOf(CELL_A);
        final StubOps ops = new StubOps();
        ops.fillSources(2, 2);
        try {
            // ================= 半边①：真空见证 =================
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
            // ================= 半边②：★修前必红 =================
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);
            // ★会话在场是激活口的硬前置（不是便利）：R85 D1 那条"只许把 A 的绑定搬到 A"的守卫认的是
            // 会话与承载栈的<b>对象身份</b>，无会话 ⇒ 宁可不开道，也绝不在无主对象上跑传输。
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
            // ★R100 钉值翻新：驱动上界 1000 → 30 批 × 默认档节拍（5s = 100 tick）+ 余量。旧 1000 是
            // 「持续化道 = 手动道 1s 节拍」时代的账；频率片起持续化道按载体档位走（本载体无键 ⇒ 默认
            // 5s 档），30 批要 29×100+1 拍 ⇒ 旧上界只能跑 10 批（改前实测正是这个数）。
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
            // ================= 半边③：用尽即装回 + 关开关即断 =================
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

    /**
     * ★验收 <b>B3（瞬时通道不得被顺带禁掉）</b>：{@code performChannelRequest(BURST)} 在
     * {@code CHANNEL_PERSIST} 位在场时的期望行为<b>显式写进用例</b>，不许再靠"早退不分 mode"隐式决定。
     * <p>
     * ★本轮裁定 = <b>瞬时通道恢复可用</b>。理由（ret1 §2.5 的派生事实 1）：README 代价 33 只承诺了
     * "短效通道批边界自动续批"，从没承诺"顺带禁掉瞬时"；那条早退排在三重点检之前且<b>不分 mode</b>
     * ⇒ 装了持续化之后连"一次穿完"都没了，是玩家可感知的功能损失，不是设计意图的证据。
     * ★恢复可用 <b>≠</b> 免费：瞬时那一支仍走识别 → 冷却 → 扣费三重点检（★旧门一条不放宽）。
     */
    private static void channelPersistBurstStillPayable() {
        // ---- 半边①（行为）：通道层从来没有为持续化挡过瞬时 ⇒ 挡它的只能是按钮那一支 ----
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
            // ---- 半边②（源码）：服务端那一判必须分 mode ----
            final java.util.List<String> handler = sourceLinesOrNull(R96_S5_HANDLER);
            final java.util.List<String> band = sourceLinesOrNull(R96_S5_BAND);
            if (handler == null || band == null) {
                System.out.println("[NOTE] 读不到 handler / BottomBand ⇒ B3 的两条 mode 分岔【未验】（★不是通过）");
                return;
            }
            final int req = methodStart(handler, R96_S5_REQUEST_SIG);
            SimpleAssert.that(req >= 0, "定位 performChannelRequest");
            final int reqEnd = methodEnd(handler, req);
            final int persistIf = firstCodeLineWith(
                handler,
                req,
                reqEnd,
                "isActive(runtime.knownCarrier(), PocketUpgradeType.CHANNEL_PERSIST)");
            final int receipt = firstCodeLineWith(handler, persistIf, reqEnd, "gtit.pocket.channel.always_on");
            SimpleAssert.that(persistIf >= 0 && receipt > persistIf, "定位常开支");
            SimpleAssert.that(
                countRegionCode(handler, req, persistIf + 1, "Mode.BURST") >= 1,
                "★★B3 服务端半边：常开早退必须<b>分 mode</b>（R95 不分 ⇒ 位一置起连瞬时都按不动；读到 0 就是那条隐式决定本身）");
            final int deduct = firstCodeLineWith(handler, receipt, reqEnd, "tryDeduct");
            SimpleAssert.that(deduct > persistIf, "★瞬时那一支仍然落在扣费点之后 ⇒ 恢复可用 ≠ 白送（成本 33 的「一次性付过激活费」语义照旧）");
            SimpleAssert.eq(1, countRegionCode(handler, req, reqEnd, "always_on"), "常开回执键仍恰 1 处（单源）");
            // ---- 半边③（源码）：客户端吞击那一腿也要分按钮 ----
            final int manual = methodStart(
                band,
                "private static IWidget channelButton(NekoPocketPanel ui, int currency, int row) {");
            final int merged = methodStart(band, "private static IWidget persistChannelButton(NekoPocketPanel ui) {");
            SimpleAssert.that(
                regionContainsCode(
                    band,
                    manual,
                    methodEnd(band, manual),
                    "!ui.upgradeInstalledNow(PocketUpgradeType.CHANNEL_PERSIST)"),
                "manual paid controls only without persistence module");
            SimpleAssert.that(
                regionContainsCode(
                    band,
                    merged,
                    methodEnd(band, merged),
                    ".setEnabledIf(widget -> ui.upgradeInstalledNow(PocketUpgradeType.CHANNEL_PERSIST))"),
                "installed persistence enables the merged control");
            SimpleAssert.that(
                textMatches(
                    band.subList(merged, methodEnd(band, merged)),
                    "requestUpgradeSwitch\\s*\\(\\s*PocketUpgradeType\\s*\\.\\s*CHANNEL_PERSIST"),
                "merged control sends guarded switch action");
            SimpleAssert.eq(
                0,
                countRegionCode(band, merged, methodEnd(band, merged), "requestChannel("),
                "merged toggle does not request paid mode");
        } finally {
            PocketChannelManager.INSTANCE.reset();
        }
    }

    /**
     * ★验收 <b>B4（假读数门）</b>：状态行 / tooltip / 帧带的「常开」承诺除位图外
     * <b>再问一次活通道在场</b>。界面三处早已在承诺这个行为（ret1 §2.5 派生事实 2），而 R95 什么都
     * 没推进 ⇒ 玩家看到的是"帧带亮着、状态行写着常开、通道一批都没走过"。
     * <p>
     * ★★裁定（两条候选择一）：走"<b>除位图外再问一次在场</b>"，而"在场"的读数<b>复用</b> S1 定案
     * 那条机制 —— driver 在批边界把 {@code UI_WORK_TICKS} 续到
     * {@code remainingBatches × CHANNEL_TICK_PERIOD + ticksUntilDue}（有位 ⇒ 每批都回满 ⇒
     * 该键在活通道的整个寿命内永不 lapse）⇒ 常亮因此是<b>真读数的等价物</b>。
     * <p>
     * ★为什么不问 {@code PocketChannelManager#peek}：那台状态机是<b>服务端内存</b>条目，而这三个
     * 承诺面全在客户端被问（{@code hasEffect}/{@code pickIcon} 每帧、{@code tooltipDynamic} 每次打开、
     * 状态行走 {@code StringSyncValue} 的客户端侧）⇒ 客户端恒读不到，"再问一次在场"会把
     * <b>常亮改成常暗</b>（比假读数更坏的恒假显示），还得为显示新建第二条同步 = 两处真相。
     * {@code UI_WORK_TICKS} 随载体 NBT 同步到客户端，正是"有活通道在场"的唯一客户端镜像。
     */
    private static void channelAlwaysOnPromiseRequiresLiveChannel() {
        // ---- 半边①（行为，★帧带：修前必红的那一行）----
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
        // ---- 半边②（源码）：状态行与 tooltip 共用的那条单源判据也要问"在场" ----
        final java.util.List<String> panel = sourceLinesOrNull(R96_S5_PANEL);
        final java.util.List<String> item = sourceLinesOrNull(R96_S5_ITEM);
        if (panel == null || item == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel / ItemNekoDimensionPocket ⇒ B4 的 GUI 半边【未验】（★不是通过）");
            return;
        }
        final int read = methodStart(panel, "boolean channelPersistActive() {");
        SimpleAssert.that(read >= 0, "★按签名定位面板那条单源判据（S2 的门禁也认这个签名，改名两边一起红）");
        SimpleAssert.that(
            regionContainsCode(panel, read, methodEnd(panel, read), "PocketUpgradeSwitches.isActive("),
            "★S1/S2 的读点仍在组合谓词上（本片一条不动）");
        SimpleAssert.that(
            regionContainsCode(panel, read, methodEnd(panel, read), "isChannelWorkLive("),
            "★★B4 GUI 半边：面板这条单源判据除位图外再问一次活通道在场 ⇒ 状态行 + 两处 tooltip + 客户端吞击<b>一次改口四处同时闭</b>");
        final int status = methodStart(panel, "String channelStatusText() {");
        SimpleAssert.that(
            regionContainsCode(panel, status, methodEnd(panel, status), "channelPersistActive()"),
            "状态行确实走这一条单源判据（★不在状态行里另抄一份位图读法 = 第二处真相）");
        final int work = methodStart(item, "public static boolean isWorkActive(ItemStack stack) {");
        SimpleAssert.that(work >= 0, "定位 isWorkActive");
        SimpleAssert.that(
            regionContainsCode(item, work, methodEnd(item, work), "isChannelWorkLive("),
            "★帧带也走同一条「在场」判据（三处承诺共用一条，而不是三处各写一遍）");
        final int live = methodStart(item, "public static boolean isChannelWorkLive(ItemStack stack) {");
        SimpleAssert.that(live >= 0, "★「活通道在场」的唯一判据必须落在载体类（帧带与 GUI 两头都能问它）");
        SimpleAssert.that(
            regionContainsCode(item, live, methodEnd(item, live), "PocketConstants.UI_WORK_TICKS"),
            "★在场读数 = work 位（driver 每批边界续写的那一条），★不是第二份计时真相");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(item, "PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)"),
            "★全文件持续化组合谓词恰 1 处，且就在 isChannelWorkLive 里（与 verify-pocket.sh 的 WORK_LEG"
                + " 是同一条读数 ⇒ 两边不许分叉；★R96 S5 起这一处从 isWorkActive 挪进唯一判据）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(item, "isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)"),
            "★阳性对照就位：有人把持续化读点再抄一份（帧带与唯一判据各问一遍）⇒ 本行变 2 立刻红");
    }

    /**
     * ★★<b>R98 S1（需求 3，改判片）：关掉「通道持续化」⇒ 通道<b>当场</b>停，不再等最长 30 批自然衰减。</b>
     * <p>
     * <b>本用例钉的是 R96 S1 那条旧裁定的反面</b>（旧判：「★刻意不主动 stop()……自然衰减已足够」，
     * 散在 {@code PocketChannelDriver} 的回满注释、{@code ItemNekoDimensionPocket#isWorkActive} 的
     * javadoc、{@code PocketUpgradeGuards} 的两处，并由本文件两条用例文本复述）。R98 判其作废的理由：
     * 关开关的效果只是"下一批不再回满"，于是上一次回满装好的 30 批继续逐秒走完 —— 那 30 秒里
     * 搬运<b>分文不取、不进冷却</b>，玩家读到的是"开关已关、货还在搬、还不要钱"。
     * <p>
     * <b>三条腿</b>（全部离线可证；{@code PocketChannelState}/{@code Manager} 是纯内存件，
     * 停道行为腿不需要 {@code World}/{@code EntityPlayer}）：
     * <ol>
     * <li><b>行为腿</b>：真装一条短效道、真跑两批（证明"停"发生在<b>真在跑</b>的道之后），
     * 再调 {@code stopChannel} ⇒ 条目当场消失、批次当场归零、会话快照被清、
     * burst 冷却<b>不被洗</b>（{@code stop()} 明写不动冷却）、二次调用幂等 {@code false}；</li>
     * <li><b>源码腿</b>：handler 的边沿支判据是 {@code type + Outcome.TURNED_OFF}，
     * ★<b>不是</b>再读一次 {@code isActive}（那条谓词在本文件里恰 1 处 = 门禁读数，
     * 与 {@code verify-pocket.sh} 的 HU_HANDLER_PRED 同源），且停道口只 1 处、清 workTicks 只 1 处、
     * 零聊天消息、★不复用 {@code openChannel(Mode.NONE)}（那条路会把会话快照挂回去）；
     * manager 的 {@code stopChannel} 必须是 {@code stop()} + {@code forget} <b>成对</b>；</li>
     * <li><b>顺序腿</b>：身份判 → 写腿（off-mask 真落成关闭）→ 才停道；配两条<b>阳性对照</b>
     * （R57 族纪律：没有正控的 0 读数不算干净）。</li>
     * </ol>
     * ★<b>不含</b>的半边（据实登记，不假装绿）：玩家真点一次开关 ⇒ 那一拍帧带/状态行/按钮置灰
     * 是否同拍翻转，属实机项（检查表 §二十二 X-4）。而"停完之后不会被重新装回来"这一半<b>不在本用例里</b>
     * 重复证明 —— 既有用例 {@code channel_persist_closed_loop_never_presses_button} 的半边③
     * （关掉开关 ⇒ 激活口读组合谓词，这一路跟着断）已经钉住它，两条合起来才是"立刻停且停得住"。
     */
    private static void channelPersistSwitchOffStopsChannelImmediately() {
        // ================= 腿①：行为（纯内存状态机真跑一遍"在跑 ⇒ 当场停"）=================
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
        SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "★关的同一拍条目就摘除（★不是等下一个批边界 ⇒ 这一条就是本需求本身）");
        SimpleAssert.eq(
            0,
            PocketChannelManager.INSTANCE.trackedPlayers(),
            "★不留「已停但占内存」的死条目（tickShortChannel 的自清理只挂在「跑过一批且跑完为 idle」那一支）");
        SimpleAssert.eq(PocketChannelState.Mode.NONE, running.mode(), "状态机回到 NONE");
        SimpleAssert.eq(0, running.remainingBatches(), "批次字段当场归零（旧口径这一刻读数是 28）");
        SimpleAssert.eq(0, running.ticksUntilDue(), "节拍倒计时一并归零");
        SimpleAssert.eq(null, running.sessionBindings(), "会话快照被清（★不是 openChannel(Mode.NONE) 那种挂回去的形状）");
        SimpleAssert.eq(burstMark, running.lastBurstAtMs(), "★停道不洗 burst 冷却（PocketChannelState#stop 明写不动冷却）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketChannelManager.INSTANCE.stopChannel(player),
            "第二次调用返回 false 且零写入（幂等：同值重复到达不许被变成「停两次」）");
        // ★idle 条目不得被顺手摘掉：一条 mode==NONE 的条目仍可能持有 burst 的玩家维冷却镜像（R16 双维），
        // 停道口若把它一起 forget，等于给玩家刷新一次瞬时冷却。
        PocketChannelManager.INSTANCE.stateOf(player)
            .markBurst(8_888_000L);
        SimpleAssert
            .eq(Boolean.FALSE, PocketChannelManager.INSTANCE.stopChannel(player), "★空闲条目（含冷却镜像）不被 stopChannel 摘除");
        SimpleAssert.eq(1, PocketChannelManager.INSTANCE.trackedPlayers(), "条目仍在 ⇒ 玩家维冷却镜像仍在");
        PocketChannelManager.INSTANCE.reset();
        // ================= 腿②：源码（handler 边沿支的判据形状 + manager 停道口的成对形状）=================
        final java.util.List<String> sheet = sourceLinesOrNull(R96_S5_HANDLER);
        final java.util.List<String> manager = sourceLinesOrNull(R96_S5_MANAGER);
        if (sheet == null || manager == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler / PocketChannelManager ⇒ R98 停道腿的接线半边【未验】（★不是通过）");
            return;
        }
        final int toggle = methodStart(sheet, "void performUpgradeSwitchToggle(int arg) {");
        SimpleAssert.that(toggle >= 0, "★按签名定位开关入口（改名/挪签名即红）");
        final int toggleEnd = methodEnd(sheet, toggle);
        SimpleAssert.that(
            regionContainsCode(sheet, toggle, toggleEnd, "type == PocketUpgradeType.CHANNEL_PERSIST"),
            "★边沿支必须问到「切的是持续化这一型」");
        SimpleAssert.that(
            regionContainsCode(sheet, toggle, toggleEnd, "outcome == PocketConfigPanel.Outcome.TURNED_OFF"),
            "★且只在 ON→OFF 那一个<b>边沿</b>停道（NO_CHANGE / 守卫拒 / 不在档上 / 打开方向都不许停）");
        SimpleAssert
            .that(regionContainsCode(sheet, toggle, toggleEnd, "runtime.playerId()"), "停道用的 uuid 与身份判同源（否则可能停掉别人的道）");
        SimpleAssert.eq(1, countRegionCode(sheet, toggle, toggleEnd, "stopChannel("), "★入口只有一条停道口（恰 1，不多头停）");
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, toggle, toggleEnd, "startWorkTicks("),
            "★停道同一拍清 workTicks 镜像（漏它 ⇒ 道停了而帧带/状态行还亮着 ≤30 秒 = 假读数）");
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, toggle, toggleEnd, "isActive("),
            "★边沿支不许长成第二个 isActive 读数（候选 B/C 的形状；与 verify-pocket.sh 的 HU_HANDLER_PRED 恰 1 同源）");
        SimpleAssert.eq(0, countRegionCode(sheet, toggle, toggleEnd, "addChatMessage("), "★停道不发聊天消息（R88 口袋域零输出）");
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, toggle, toggleEnd, "openChannel("),
            "★不复用 openChannel(Mode.NONE) 当停道口（它随后会 attachSession 把会话快照挂回去）");
        // manager 的停道口：stop 与 forget 成对，且不装填、不挂快照（★只做 stop 会留永不回收的死条目）
        final int stop = methodStart(manager, "public boolean stopChannel(UUID player) {");
        SimpleAssert.that(stop >= 0, "★PocketChannelManager 上必须有 stopChannel 这一条即刻停道单点");
        final java.util.List<String> stopBody = methodBodyOf(manager, stop);
        SimpleAssert.eq(1, countCodeLinesIn(stopBody, "state.stop()"), "停道用既有 stop() 原语（恰 1，不新造第二台状态机）");
        SimpleAssert.that(countCodeLinesIn(stopBody, "forget(") >= 1, "★stop 与 forget 成对（只 stop ⇒ idle 死条目永不回收）");
        SimpleAssert.eq(0, countCodeLinesIn(stopBody, "attachSession("), "★停道口不挂会话快照");
        SimpleAssert.eq(0, countCodeLinesIn(stopBody, "activate("), "停道口不写批次字段（批次权威只在 PocketChannelState）");
        // ================= 腿③：顺序 + 阳性对照 =================
        final String offEdgeOrder = "serverGuardOk\\s*\\(\\s*\\)[\\s\\S]*PocketConfigPanel\\s*\\.\\s*commitSwitch\\s*\\("
            + "[\\s\\S]*stopChannel\\s*\\(";
        SimpleAssert.that(
            textMatches(sheet.subList(toggle, toggleEnd), offEdgeOrder),
            "★顺序：身份判 → 写腿（off-mask 真落成关闭）→ 才停道（反过来＝先把玩家的道收了，再问他买没买到）");
        final java.util.List<String> wrongShape = Arrays.asList(
            "        if (!serverGuardOk()) {",
            "            view.report(PocketConfigPanel.identityReceiptKey(), 0);",
            "            return;",
            "        }",
            "        PocketChannelManager.INSTANCE.stopChannel(runtime.playerId());",
            "        final PocketConfigPanel.Outcome outcome = PocketConfigPanel.commitSwitch(carrier, type, wantOff, inv,",
            "            cursor);",
            "        if (PocketUpgradeSwitches.isActive(runtime.knownCarrier(), PocketUpgradeType.CHANNEL_PERSIST)) {",
            "            ItemNekoDimensionPocket.startWorkTicks(carrier, -1);",
            "        }");
        SimpleAssert.that(!textMatches(wrongShape, offEdgeOrder), "★阳性对照①：把停道排在写腿之前 ⇒ 上面那条顺序判据必须读红（否则它只是在数行号）");
        SimpleAssert.eq(
            1,
            countRegionCode(wrongShape, 0, wrongShape.size(), "isActive("),
            "★阳性对照②：把边沿判据写成现读谓词 ⇒ isActive 读数从 0 变 1（证明上面那条 0 不是空转）");
    }

    // ================================================================== ★R100（频率片）五条新判据
    //
    // 四件事的离线验收面：① 频率秒值域与三段优先读（含写腿的拒写与同值零写）；② 开启瞬间立即第一批
    // （短效 + 持续化两条激活口）；③ 保守跳过（四要素齐才跳，跳的那拍零写零同步零批消耗）；
    // ④ 会话自动复原的三前置（空绑定零写入）+ 秒值节拍进状态机（含 retime 的"只钳不放"）。

    /**
     * ★R101：频率秒值的<b>单源账</b>——旧档位表形状（兼容读口 + 手动道节拍源，仍冻结）/ 秒值域钳制 /
     * 三段优先读（新键 → 旧档位键映射 → 默认）/ 写腿 {@code PocketConstants#writeChannelFreqSeconds}
     * 的越域拒写、同值零写与"只写新键不碰旧键"；输入解析 {@code parseFreqSecondsInput} 域外一律回 0。
     */
    private static void channelFreqSecondsCodecDefaultAndCommit() {
        // ---- 旧档位表本体（兼容读口，仍冻结）：11 档、单调升、默认档恰是 5s 那档（一个数都不许手抄在别处）----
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
        // ---- 秒值域：边界常量 + 钳制 + 秒→tick ----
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
        // ---- 三段优先读：新键 → 旧档位键映射 → 默认；读路径不建档（R53c）----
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
        // ---- 输入解析：合法回秒值，其余一律回 0（不许猜最近合法值替玩家做主）----
        SimpleAssert.eq(30, PocketConfigPanel.parseFreqSecondsInput("30"), "合法十进制整数原样回");
        SimpleAssert.eq(5, PocketConfigPanel.parseFreqSecondsInput(" 5 "), "首尾空白容忍");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput(""), "空串 ⇒ 0（调用方回显现值）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput(null), "null ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("5s"), "带字母 ⇒ 0（仅全数字）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("3.5"), "小数点 ⇒ 0（仅全数字）");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("0"), "0 越下界 ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("61"), "61 越上界 ⇒ 0");
        SimpleAssert.eq(0, PocketConfigPanel.parseFreqSecondsInput("99999999999"), "溢出 ⇒ 0");
        // ---- 写腿：null/越域拒写 + 同值零写入 + 只写新键不碰旧键 ----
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

    /**
     * ★R100-②：开启瞬间立即执行第一批——<b>短效与持续化两条激活口都 due=0</b>（需求 4 的翻案正身；
     * 手动道的完整节拍账在 {@code short_channel_uses_relative_countdown}，本条只钉"开启那一拍"）。
     */
    private static void channelFirstBatchFiresOnOpen() {
        PocketChannelManager.INSTANCE.reset();
        PocketSessions.forget(UUID.fromString(CELL_A));
        try {
            // ---- 手动付费短效道：激活后第一次驱动就是第一批 ----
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
            // ---- 持续化激活口（ensurePersistentShortChannel，经生产宿主腿 onItemTick 到达）----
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

    /**
     * ★R100-③：保守跳过——四要素齐（物品来源空 + 无流体 + 无源质 + 无补满相）才跳，跳的那一拍
     * <b>零方法体、零 NBT、零同步、零批消耗、通道不断开</b>；补满相在场就<b>不跳</b>（保守性）。
     */
    private static void channelConservativeSkipZeroWrite() {
        PocketChannelManager.INSTANCE.reset();
        try {
            final UUID player = UUID.fromString(CELL_A);
            final StubOps ops = new StubOps();
            // ★刻意不 fillSources：口袋侧一件可传的货都没有（快照为空）
            final PocketCellBindings bindings = bindingsOf(CELL_A);
            SimpleAssert.that(
                PocketChannelManager.INSTANCE
                    .openChannel(player, PocketChannelState.Mode.SHORT, bindings, new NBTTagCompound(), ops, 1),
                "前置：纯推送道（pullMode=false ⇒ 无补满相）受理");
            final PocketChannelState state = PocketChannelManager.INSTANCE.peek(player);
            // 第一拍（due=0）：四要素齐 ⇒ 跳过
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
            // 再空转一整个节拍：仍是跳（幂等，无累计副作用）
            for (int tick = 1; tick < PocketConstants.CHANNEL_TICK_PERIOD; tick++) {
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1);
            }
            SimpleAssert.eq(
                Boolean.FALSE,
                PocketChannelManager.INSTANCE.tickShortChannel(player, bindings, ops, 1),
                "第二个到期拍仍跳（空转幂等）");
            SimpleAssert.eq(0, ops.announcements.size(), "空转一整拍后仍零同步");
            // 货来了：下一拍照常跑批（跳过不吞批、不吞节拍）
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
            // ---- 保守性半边：补满相在场（pullMode=true）⇒ 口袋侧空也<b>不跳</b>（需求面在元件侧）----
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

    /**
     * ★R100-④：会话自动复原的三前置（isActive / 载体身份 / 绑定非空）——任一不满足 ⇒ <b>零写入</b>
     * 返回 null（不建会话、不建通道条目、不写一个字节 NBT）；成功支 = 会话登记 + isOpen=false
     * （retire 判据一致）+ 一拍生产宿主腿把道装起来（免开背包的正身）。
     */
    private static void channelSessionRestoreThreeGuards() {
        PocketChannelManager.INSTANCE.reset();
        final UUID player = UUID.fromString(CELL_B);
        PocketSessions.forget(player);
        try {
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);
            // ---- 前置③：绑定表空（旧档形状：boundCells 键都不在）⇒ null + 零写入 ----
            final ItemStack bare = s5PersistCarrier();
            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(holder, bare), "★空绑定 ⇒ 不复原（R96 S5 前置③）");
            SimpleAssert.eq(null, PocketSessions.peek(player), "★零登记（会话表里没有条目）");
            SimpleAssert.eq(
                false,
                bare.getTagCompound()
                    .hasKey(PocketConstants.BOUND_CELLS),
                "★零 NBT 写（没为判定建任何键）");
            SimpleAssert.eq(null, PocketChannelManager.INSTANCE.peek(player), "★零通道条目（ensure 没被问到）");
            // ---- 前置①：persist 位关着（组合谓词）⇒ 绑定非空也不复原 ----
            final ItemStack switchedOff = s5PersistCarrier();
            PocketUpgradeSwitches.setOff(switchedOff.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, true);
            bindingsOf(CELL_A).writeTo(switchedOff.getTagCompound());
            SimpleAssert
                .eq(null, PocketChannelSessions.restoreIfBound(holder, switchedOff), "★关着持续化 ⇒ 不复原（S1 语义不被复原腿绕过）");
            SimpleAssert.eq(null, PocketSessions.peek(player), "关着开关 ⇒ 仍零登记");
            // ---- 前置②：载体缺席（null 玩家 / null 栈）⇒ null ----
            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(null, bare), "null 玩家 ⇒ 不复原");
            SimpleAssert.eq(null, PocketChannelSessions.restoreIfBound(holder, null), "null 载体 ⇒ 不复原");
            // ---- 成功支：persist 生效 + 绑定非空 ⇒ 复原 + 登记 + 一拍装道（免开背包）----
            final ItemStack carrier = s5PersistCarrier();
            bindingsOf(CELL_A).writeTo(carrier.getTagCompound());
            // The production headless session resolves ownership from the native inventory.
            // A detached stack must not become a live channel merely because it has bindings.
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
            // ---- 生产宿主腿（不开界面，一次 onItemTick）----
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

    /**
     * ★R100-⑤：档位节拍进状态机——四参 activate 按档装填、finishBatch 按本次节拍重装、
     * retime <b>只钳不放</b>（600s→1s 立刻收口，1s→600s 不把倒计时放大）、
     * manager 的 retimePersistentChannel 只碰 persist 生效的道（手动 1s 语义不被改写）。
     */
    private static void channelPersistTierCadenceAndRetime() {
        // ---- 状态机半边：装填 / 重装 / retime ----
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
        // ---- manager 半边：档位进活道 + 手动道不被改写 ----
        PocketChannelManager.INSTANCE.reset();
        try {
            final UUID player = UUID.fromString(CELL_A);
            final World world = mageServerWorldShell();
            final EntityPlayer holder = magePlayerShell(player, world);
            final PocketCellBindings bindings = bindingsOf(CELL_A);
            // 无键载体 ⇒ 默认 5s 档
            final ItemStack carrier = s5PersistCarrier();
            PocketSessions.register(new S5SessionShell(player, carrier, bindings, new PocketFilterConfig()));
            PocketChannelDriver.onItemTick(carrier, world, holder, 12, false);
            PocketChannelState armed = PocketChannelManager.INSTANCE.peek(player);
            SimpleAssert.that(armed != null, "前置：默认档载体装道");
            SimpleAssert.eq(
                PocketConstants.channelFreqTierTicks(PocketConstants.CHANNEL_FREQ_TIER_DEFAULT),
                armed.periodTicks(),
                "无键 ⇒ 活道节拍 = 默认 5s 档（旧存档零迁移）");
            // 频率写腿 + retime 腿：在跑的道当场换新节拍（★R101 秒值域：写上界 60s，不再有 600s 旧慢档）
            SimpleAssert.that(
                PocketConstants
                    .writeChannelFreqSeconds(carrier.getTagCompound(), PocketConstants.CHANNEL_FREQ_SECONDS_MAX),
                "前置：频率写到上界 60s");
            PocketChannelManager.INSTANCE.retimePersistentChannel(player, carrier);
            SimpleAssert.eq(
                PocketConstants.channelFreqSecondsTicks(PocketConstants.CHANNEL_FREQ_SECONDS_MAX),
                armed.periodTicks(),
                "★频率立即生效：写腿后活道当场换到新节拍");
            // 手动道（persist 未生效的载体）不被频率腿改写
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

    /**
     * ★S5 的会话壳：在 {@link MageSessionShell} 之上只补<b>通道这一腿</b>会问到的四面（绑定表 /
     * ghost 配置 / 蒸馏两读 / {@code persistIdle}），其余照旧一被问就抛。
     * <p>
     * ★为什么必须有它（而不是在套件里直接调那条新激活口）：B2 要钉的是<b>生产宿主腿</b>
     * {@code PocketChannelDriver#onItemTick}，而它认的是"开界面那一枚口袋"的<b>对象身份</b>
     * （{@code session.carrierStack() != stack} 与 {@code state.sessionBindings() != session.bindings()}
     * 两道守卫，R85 D1 的跨口袋串档防线）。真面板在本 JVM 不可构造（私有构造子 + 需要
     * {@code PlayerInventoryGuiData}，理由同 {@code channel_persist_refuels_at_batch_boundary}
     * 那条改口注释）⇒ 壳补的全是<b>造不出来的容器</b>，判据与算式一处都没被替身顶掉。
     */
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

        /** ★蒸馏那两读答"空"（不是抛）：{@code retireIdleSession} 每拍都会问它，答抛就成了壳的噪声。 */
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

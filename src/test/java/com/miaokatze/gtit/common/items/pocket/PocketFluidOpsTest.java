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

public final class PocketFluidOpsTest {

    private PocketFluidOpsTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("fluid_output_row_read_only", PocketFluidOpsTest::fluidOutputRowIsWriteProtected);
        cases.put("fluid_gate_reasons_u5_u6_empty", PocketFluidOpsTest::fluidGateReasonsU5U6Empty);
        cases.put("fluid_plan_caps_and_partial", PocketFluidOpsTest::fluidPlanCapsAndPartial);
        cases.put("fluid_plan_prefers_mergeable_tank", PocketFluidOpsTest::fluidPlanPrefersMergeableTank);
        cases.put("fill_own_tank_marks_dirty", PocketFluidOpsTest::fillOwnTankMarksDirty);
        cases.put("fluid_head_truth_single_sync_enforcement", PocketFluidOpsTest::fluidHeadTruthSingleSyncEnforcement);
        cases.put("fluid_truth_never_exceeds_int_head", PocketFluidOpsTest::fluidTruthNeverExceedsIntHead);
        cases.put("world_tap_uses_capacity_choice_point", PocketFluidOpsTest::worldTapUsesCapacityChoicePoint);
        TestRunner.run(PocketFluidOpsTest.class, cases);
    }

    /**
     * ★R96 S3 判据 3：把"2G 档下真值永远越不过 int 顶 ⇒ README 代价 30 的「超顶收 0」这一支不可达"
     * <b>钉成用例</b>，而不是只把文档那句话删掉。
     * <p>
     * 钉三件事：① 前提事实（升级档确为 2G 且 2G ≤ {@code Integer.MAX_VALUE}）——这条不成立就说明有人
     * 又把档位抬回去了，本用例必须红而不是静默通过；② 两档各自<b>灌满</b>后
     * {@code tankTruthAt(i) <= Integer.MAX_VALUE} 且 {@code head == truth}（头轨不再被钳在 int 顶 ⇒
     * 双轨重新同值）；③ 落档双数逐位一致（{@code Amount == AmountL} ⇒ 旧版读侧与新版读侧看到同一个数）。
     * <p>
     * ★<b>不许</b>因为"2G 更小了所以安全"就删双轨与任何一条 {@code min(…, Integer.MAX_VALUE)}：
     * 本用例钉的是<b>当前读数</b>，执法面（{@code fluid_head_truth_single_sync_enforcement}）照旧独立在场。
     */
    private static void fluidTruthNeverExceedsIntHead() {
        // ---- ① 前提事实（纯 JVM 恒跑；有人把档位抬回 int 顶之上 ⇒ 这里先红，不留后面的假绿）----
        SimpleAssert.eq(2_000_000_000L, PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML, "判据输入：升级档确为 2G");
        SimpleAssert.that(
            PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML <= Integer.MAX_VALUE,
            "★前提事实：升级档 ≤ int 顶（不成立 ⇒ 「超顶支不可达」这个命题作废，必须重写用例而不是默默通过）");
        SimpleAssert.that(PocketConstants.FLUID_BAR_CAPACITY_ML <= Integer.MAX_VALUE, "未升级档当然也在 int 顶之内（20M）");
        // ---- ② 行为半边：灌满每一槽 ⇒ 真值不越顶、头与真值逐位相等 ----
        if (!fluidsUsable()) {
            System.out.println("[NOTE] 本 JVM 不可构造真实流体 ⇒ 灌满后的 头==真值 属实机项（★不是通过；前提事实半边已机检）");
            return;
        }
        final net.minecraftforge.fluids.Fluid water = FluidRegistry.getFluid("water");
        final NBTTagCompound capRoot = new NBTTagCompound();
        PocketUpgrades.install(capRoot, PocketUpgradeType.CAPACITY);
        final PocketInventory upgraded = PocketInventory.readFrom(capRoot);
        final PocketInventory base = PocketInventory.readFrom(new NBTTagCompound());
        for (int tank = 0; tank < PocketConstants.FLUID_TANK_TOTAL; tank++) {
            // 一次要 3G（> 2G 容量）⇒ 真值域必须按容量夹住，绝不超发
            final long got = upgraded.fillOwnTankL(tank, water, 3_000_000_000L);
            SimpleAssert.eq(2_000_000_000L, got, "升级档 tank " + tank + "：要 3G 只实收 2G（夹在容量，不超发）");
            final long truth = upgraded.tankTruthAt(tank);
            SimpleAssert
                .that(truth <= Integer.MAX_VALUE, "★tank " + tank + " 满槽真值 " + truth + " 必须 ≤ int 顶（2G 档下超顶支不可达）");
            SimpleAssert.eq(
                truth,
                Long.valueOf(
                    upgraded.tankAt(tank)
                        .getFluidAmount()),
                "★tank " + tank + " 头 == 真值（双轨同值 ⇒ 不存在「原版容器口径收 0」那一支）");
            SimpleAssert.eq(
                20_000_000L,
                base.fillOwnTank(tank, new FluidStack(water, 32_000_000)),
                "未升级 tank " + tank + "：要 32M 只实收 20M");
            SimpleAssert.eq(
                base.tankTruthAt(tank),
                Long.valueOf(
                    base.tankAt(tank)
                        .getFluidAmount()),
                "未升级 tank " + tank + " 头 == 真值");
        }
        // ---- ③ 落档双数逐位一致（旧版读侧只认 Amount ⇒ 它与 AmountL 不等就是真降级损失）----
        final NBTTagCompound saved = new NBTTagCompound();
        upgraded.writeTo(saved);
        final NBTTagList bar = saved.getTagList(PocketConstants.FLUID_BAR, 10);
        SimpleAssert.eq(PocketConstants.FLUID_TANK_TOTAL, bar.tagCount(), "18 槽全满 ⇒ 18 条都落档");
        for (int i = 0; i < bar.tagCount(); i++) {
            final NBTTagCompound entry = bar.getCompoundTagAt(i);
            SimpleAssert.eq(
                Long.valueOf(entry.getInteger(PocketConstants.FLUID_BAR_AMOUNT)),
                Long.valueOf(entry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L)),
                "★第 " + i + " 条：Amount（int 头）与 AmountL（long 真值）逐位相等 ⇒ 旧版读侧零降级损失");
        }
        final PocketInventory back = PocketInventory.readFrom(saved);
        for (int tank = 0; tank < PocketConstants.FLUID_TANK_TOTAL; tank++) {
            SimpleAssert.eq(2_000_000_000L, back.tankTruthAt(tank), "写读往返后 tank " + tank + " 真值仍是 2G 精确");
        }
    }

    /**
     * ★R96 S3 判据 4（本片唯一的<b>行为性</b>漏点）：世界侧抽液必须按容量<b>选择点</b>夹取。
     * <p>
     * 旧形状是 {@code PocketWorldFluidTap} 把静态 {@code FLUID_BAR_CAPACITY_ML} 直传给
     * {@link PocketFluidExtraction#plan}，不经 {@code fluidTankCapacityMl(boolean)} ⇒
     * 装了 CAPACITY 的口袋在世界侧永远只按未升级档抽（升级档对本路径不可见）。
     * <p>
     * 三条腿：① <b>行为</b>——{@code tankCapacityFor(true)} 逐位等于选择点的升级档读数、且明显不等于静态
     * 基值；把它喂进真的 {@code plan} ⇒ want 能顶到 2G（旧写法只能顶到 20M）；② <b>反向对照</b>——同一
     * 入参配静态基值 ⇒ want 被夹在 20M，这条把"漏点的形状"本身钉住；③ <b>源码接线</b>——
     * {@code tap} 的方法体里必须出现 {@code tankCapacityFor(} 且 {@code FLUID_BAR_CAPACITY_ML} 命中数恰 0
     * （★改回直传静态常量 ⇒ ③ 立刻红；这就是计划要的阳性对照）。
     */
    private static void worldTapUsesCapacityChoicePoint() {
        // ---- ① 行为半边：世界侧的夹取上界就是选择点的读数 ----
        SimpleAssert.eq(2_000_000_000, PocketWorldFluidTap.tankCapacityFor(true), "★装了 CAPACITY ⇒ 夹取上界 = 2G（旧漏点是 20M）");
        SimpleAssert.eq(20_000_000, PocketWorldFluidTap.tankCapacityFor(false), "未装 / 开关关掉 ⇒ 夹取上界 = 未升级档 20M");
        SimpleAssert.eq(
            (int) PocketConstants.fluidTankCapacityMl(true),
            PocketWorldFluidTap.tankCapacityFor(true),
            "★逐位同源：世界侧读数必须正好等于 fluidTankCapacityMl(true)（这里再写一个数就是第二处真相）");
        SimpleAssert.that(
            PocketWorldFluidTap.tankCapacityFor(true) != PocketConstants.FLUID_BAR_CAPACITY_ML,
            "★阳性对照的形状判据：升级档读数若等于静态基值 ⇒ 说明选择点又被旁路了");
        final PocketFluidExtraction.Plan viaChoice = PocketFluidExtraction
            .plan(2_000_000_000, new int[] { 0 }, new boolean[] { true }, PocketWorldFluidTap.tankCapacityFor(true));
        SimpleAssert.eq(2_000_000_000, viaChoice.want, "★机器给 2G、空槽、升级档 ⇒ want 顶到 2G（漏点下这一条只有 20M）");
        // ---- ② 反向对照：直传静态基值就是当年那个漏点的读数 ----
        final PocketFluidExtraction.Plan viaStatic = PocketFluidExtraction
            .plan(2_000_000_000, new int[] { 0 }, new boolean[] { true }, PocketConstants.FLUID_BAR_CAPACITY_ML);
        SimpleAssert.eq(20_000_000, viaStatic.want, "对照：静态基值 ⇒ want 被夹在 20M（这正是被封掉的漏点形状）");
        SimpleAssert.that(viaChoice.want > viaStatic.want, "★两条腿的差值就是「升级档对世界侧不可见」的那部分量（相等 ⇒ 说明封漏点白封了）");
        // ---- ③ 源码接线半边：tap 必须走 tankCapacityFor，不得再直传静态常量 ----
        final java.util.List<String> tap = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketWorldFluidTap.java");
        if (tap == null) {
            System.out.println("[NOTE] 读不到 PocketWorldFluidTap.java ⇒ 「tap 接上选择点」的源码半边【未验】（★不是通过）");
            return;
        }
        final int tapStart = methodStart(
            tap,
            "public static boolean tap(EntityPlayer player, ItemStack stack, BaseMetaTileEntity tile) {");
        SimpleAssert.that(tapStart >= 0, "★必须按签名定位 tap（改名/挪签名即红，不接受全文件 grep）");
        final int tapEnd = methodEnd(tap, tapStart);
        SimpleAssert.that(
            regionContainsCode(
                tap,
                tapStart,
                tapEnd,
                "tankCapacityFor(capacityUpgraded ? PocketUpgrades.capacityUpgradeCount(stack) : 0)"),
            "★tap 方法体内必须真的经 tankCapacityFor 取容量（只在别处定义而不调用 = 漏点照旧）");
        SimpleAssert.that(
            regionContainsCode(
                tap,
                tapStart,
                tapEnd,
                "PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CAPACITY)"),
            "★升级位必须走组合谓词 isActive（读裸位图 = 旁路 S1 的开关，关了开关还按 2G 抽）");
        SimpleAssert.eq(
            0,
            countRegionCode(tap, tapStart, tapEnd, "FLUID_BAR_CAPACITY_ML"),
            "★★阳性对照：tap 方法体内 FLUID_BAR_CAPACITY_ML 命中必须恰 0（改回直传静态常量 ⇒ 本行立刻红）");
        SimpleAssert.eq(
            2,
            countCodeLinesIn(tap, "PocketConstants.fluidTankCapacityMl("),
            "count production and bool compatibility helpers each delegate choice point");
        final int countHelper = methodStart(tap, "static int tankCapacityFor(int count) {");
        final int legacyHelper = methodStart(tap, "static int tankCapacityFor(boolean capacityUpgraded) {");
        SimpleAssert.eq(
            1,
            countRegionCode(tap, countHelper, methodEnd(tap, countHelper), "fluidTankCapacityMl(count)"),
            "production helper count delegates formula");
        SimpleAssert.eq(
            1,
            countRegionCode(tap, legacyHelper, methodEnd(tap, legacyHelper), "fluidTankCapacityMl(capacityUpgraded)"),
            "boolean compatibility helper remains");
        SimpleAssert.eq(
            0,
            countRegionCode(tap, tapStart, tapEnd, "tankCapacityFor(capacityUpgraded)"),
            "production does not call legacy boolean helper");
    }

    // ================================================================== ★R90 E4（S6）决策核 + 口袋侧灌入
    //
    // 前三条把 E4 临时直测的断言组搬进套件（machineGate 判因 / plan 落点与 want / 防御分支），
    // 第四条钉 PocketInventory#fillOwnTank 的「实收>0 ⇒ 置脏」。世界站适配器
    // （PocketWorldFluidTap 的真 drain / 绕门禁直探 / 差额注回）与 ItemNekoDimensionPocket
    // 的实机手势（潜行右击 GT5U 机器）属 in-game-checklist 项，不在此声称已验证。

    /**
     * ★S6 门禁判因真值表（{@code PocketFluidExtraction#machineGate}，决策核零 MC/GT5U import）：
     * U5 太新（{@code mTickTimer <= 5}）/ 门开 / U6 禁输出（门禁量 0 但直探有货）/ 无液 /
     * 合并档（探针不可用不瞎指），外加阈值单源与边界。
     */
    private static void fluidGateReasonsU5U6Empty() {
        SimpleAssert.eq(
            5L,
            PocketFluidExtraction.GATE_TICK_THRESHOLD,
            "★阈值只允许活在 GATE_TICK_THRESHOLD 一处（GT5U 门禁式 mTickTimer > 5）");
        // ---- U5 太新：timer <= 5 一律放行失败（先于其它判据）----
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.MACHINE_TOO_NEW,
            PocketFluidExtraction.machineGate(5, 1_000, 1_000),
            "timer=5（恰在阈值上）⇒ 太新（门禁式是 > 5，不是 >= 5）");
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.MACHINE_TOO_NEW,
            PocketFluidExtraction.machineGate(0, 1_000, 1_000),
            "timer=0 ⇒ 太新（刚放置/刚加载区块；即便直探有货也先报太新）");
        // ---- 门开：门禁模拟量 > 0 ----
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.GATE_OPEN,
            PocketFluidExtraction.machineGate(6, 1, 0),
            "timer=6 + 门禁量 1 ⇒ 门开");
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.GATE_OPEN,
            PocketFluidExtraction.machineGate(Long.MAX_VALUE, 2_000_000, -1),
            "门开不看直探读数（探针缺席不影响门开判因）");
        // ---- U6 禁输出：门禁量 0 但绕门禁直探有货 ----
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.MACHINE_LOCKED,
            PocketFluidExtraction.machineGate(6, 0, 1),
            "★gate=0 + probe>0 ⇒ 禁输出（螺丝刀禁用被点名，不并档）");
        // ---- 无液：门禁量 0 且直探也无货 ----
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.MACHINE_EMPTY,
            PocketFluidExtraction.machineGate(6, 0, 0),
            "gate=0 + probe=0 ⇒ 无液");
        // ---- 合并档：直探不可用（-1）⇒ 宁可并档也不瞎指 ----
        SimpleAssert.eq(
            PocketFluidExtraction.Reason.MACHINE_EMPTY_OR_LOCKED,
            PocketFluidExtraction.machineGate(6, 0, -1),
            "★gate=0 + probe=-1 ⇒ 无液或禁输出（合并档）");
        for (long timer = GATE_PROBE_TIMER_MIN; timer <= GATE_PROBE_TIMER_MIN + 2; timer++) {
            SimpleAssert.eq(
                PocketFluidExtraction.Reason.GATE_OPEN,
                PocketFluidExtraction.machineGate(timer, 500, -1),
                "timer>5 即过太新判（timer=" + timer + "）");
        }
    }

    /** 门禁边界探针的起点（= 阈值 + 1，第一条放行档）。 */
    private static final long GATE_PROBE_TIMER_MIN = PocketFluidExtraction.GATE_TICK_THRESHOLD + 1;

    /**
     * ★S6 落点规划的未升级档夹取与「部分搬运」未搬量：want = min(机器模拟量, 落点余量)（先按口袋容量
     * 求量再真抽 = 不丢量契约）；★R96 S3 后未升级档 = 20M，U7 口径 tier≥4 数字罐 32M 起超单 tank ⇒
     * {@code remainingAfter} 必须如实报「机器里还有多少」。
     */
    private static void fluidPlanCapsAndPartial() {
        final int cap = PocketConstants.FLUID_BAR_CAPACITY_ML;
        SimpleAssert.eq(20_000_000, cap, "单 tank 容量 20M（plan 的夹取上界来自这里，不是第二个字面量）");
        // ---- 20M 夹取：机器 32M、空槽 ⇒ want=20M ----
        final PocketFluidExtraction.Plan capped = PocketFluidExtraction
            .plan(32_000_000, new int[] { 0 }, new boolean[] { true }, cap);
        SimpleAssert.eq(PocketFluidExtraction.Reason.GATE_OPEN, capped.reason, "机器量 32M ⇒ 仍 GATE_OPEN（有得搬）");
        SimpleAssert.eq(20_000_000, capped.want, "★want 夹到落点容量 20M（口袋必然装得下才真抽）");
        SimpleAssert.eq(0, capped.tank, "落点 = 第一个空 tank");
        // ---- 部分搬运：机器 32M、实收 20M ⇒ 机器里还剩 12M ----
        SimpleAssert.eq(
            12_000_000,
            PocketFluidExtraction.remainingAfter(32_000_000, 20_000_000),
            "★tier≥4 数字罐 32M 起超未升级单 tank 20M ⇒ 未搬 12M（回执如实报「实收 X、机器里还有约 Y」）");
        SimpleAssert.eq(0, PocketFluidExtraction.remainingAfter(32_000_000, 32_000_000), "搬完 ⇒ 0");
        SimpleAssert.eq(0, PocketFluidExtraction.remainingAfter(5, 10), "实收 > 机器量（异常入参）⇒ 钳 0，不造负数");
        SimpleAssert.eq(0, PocketFluidExtraction.remainingAfter(-4, 0), "负机器量 ⇒ 钳 0");
        SimpleAssert.eq(0, PocketFluidExtraction.remainingAfter(0, 0), "零量 ⇒ 0");
        // ---- want 恒 ≤ min(机器量, 落点余量)：不丢量与不超装的双向防线 ----
        for (int machine = 1; machine <= 2 * cap; machine += 4_000_000) {
            for (int held = 0; held < cap; held += 4_000_000) {
                final PocketFluidExtraction.Plan plan = PocketFluidExtraction
                    .plan(machine, new int[] { held }, new boolean[] { true }, cap);
                SimpleAssert.eq(
                    PocketFluidExtraction.Reason.GATE_OPEN,
                    plan.reason,
                    "单兼容未满槽恒有落点（machine=" + machine + " held=" + held + "）");
                SimpleAssert.that(
                    plan.want <= Math.min(machine, cap - held),
                    "want ≤ min(机器量, 落点余量)：machine=" + machine + " held=" + held);
                SimpleAssert.that(plan.want >= 1, "GATE_OPEN 恒 want>0（" + plan.want + "）");
            }
        }
        final PocketFluidExtraction.Plan full = PocketFluidExtraction
            .plan(32_000_000, new int[] { cap }, new boolean[] { true }, cap);
        SimpleAssert.eq(PocketFluidExtraction.Reason.POCKET_NO_ROOM, full.reason, "唯一 tank 已满 ⇒ POCKET_NO_ROOM");
        SimpleAssert.eq(0, full.want, "不搬 ⇒ want=0");
        SimpleAssert.eq(-1, full.tank, "不搬 ⇒ tank=-1");
    }

    /**
     * ★S6 落点规则：同流体合并优先（余量最大者胜、同余量取最靠前）、同流体满落空槽、
     * 全满异流体 ⇒ POCKET_NO_ROOM，与空数组 / null / 长度不齐 / 非正参的防御分支；
     * 附 {@code tankRoom} 的纯算术（与 {@code PocketInventory#barRoom} 同语义、自含实现）。
     */
    private static void fluidPlanPrefersMergeableTank() {
        final int cap = PocketConstants.FLUID_BAR_CAPACITY_ML;
        // ---- 同流体合并优先：余 3M 的槽胜过整空槽（先合并、不散装。★R96 S3：现有量按 20M 档重排）----
        final PocketFluidExtraction.Plan merge = PocketFluidExtraction
            .plan(4_000_000, new int[] { cap - 3_000_000, 0 }, new boolean[] { true, true }, cap);
        SimpleAssert.eq(PocketFluidExtraction.Reason.GATE_OPEN, merge.reason, "有可合并槽 ⇒ 搬");
        SimpleAssert.eq(0, merge.tank, "★余 3M 的 0 号槽胜过整空的 1 号槽（合并支优先于空槽支）");
        SimpleAssert.eq(3_000_000, merge.want, "want = min(机器量 4M, 合并余量 3M)");
        // ---- 多个同流体槽：取余量最大 ----
        final PocketFluidExtraction.Plan widest = PocketFluidExtraction.plan(
            40_000_000,
            new int[] { cap - 7_000_000, cap - 12_000_000, cap - 4_000_001 },
            new boolean[] { true, true, true },
            cap);
        SimpleAssert.eq(1, widest.tank, "★三个同流体槽 ⇒ 余量最大者（12M）胜，不是最靠前");
        SimpleAssert.eq(12_000_000, widest.want, "want = 落点余量 12M（机器量 40M 被余量夹掉）");
        final PocketFluidExtraction.Plan tie = PocketFluidExtraction
            .plan(40_000_000, new int[] { cap - 12_000_000, cap - 12_000_000 }, new boolean[] { true, true }, cap);
        SimpleAssert.eq(0, tie.tank, "同余量 ⇒ 取最靠前（严格大于才替换）");
        // ---- 同流体满落空槽 ----
        final PocketFluidExtraction.Plan spill = PocketFluidExtraction
            .plan(40_000_000, new int[] { cap, 0 }, new boolean[] { true, true }, cap);
        SimpleAssert.eq(1, spill.tank, "★同流体槽已满（余 0）⇒ 落第一个空槽");
        SimpleAssert.eq(20_000_000, spill.want, "空槽余量 = 容量 ⇒ want 夹到 20M（★机器量 40M 故意大于容量）");
        // ---- 全满 / 异流体 ⇒ NO_ROOM ----
        final PocketFluidExtraction.Plan blocked = PocketFluidExtraction
            .plan(40_000_000, new int[] { cap, cap }, new boolean[] { true, false }, cap);
        SimpleAssert
            .eq(PocketFluidExtraction.Reason.POCKET_NO_ROOM, blocked.reason, "★18 格全是别种流体（异流体不兼容）⇒ POCKET_NO_ROOM");
        SimpleAssert.eq(0, blocked.want, "不搬 ⇒ want=0");
        SimpleAssert.eq(-1, blocked.tank, "不搬 ⇒ tank=-1");
        // ---- 防御分支：null / 空数组 / 长度不齐 / 非正参一律按不搬处理 ----
        for (final PocketFluidExtraction.Plan defensive : new PocketFluidExtraction.Plan[] {
            PocketFluidExtraction.plan(40_000_000, null, null, cap),
            PocketFluidExtraction.plan(40_000_000, new int[0], new boolean[0], cap),
            PocketFluidExtraction.plan(40_000_000, new int[] { 0, 0 }, new boolean[] { true }, cap),
            PocketFluidExtraction.plan(0, new int[] { 0 }, new boolean[] { true }, cap),
            PocketFluidExtraction.plan(-1, new int[] { 0 }, new boolean[] { true }, cap),
            PocketFluidExtraction.plan(40_000_000, new int[] { 0 }, new boolean[] { true }, 0) }) {
            SimpleAssert.eq(PocketFluidExtraction.Reason.POCKET_NO_ROOM, defensive.reason, "防御分支一律按不搬处理");
            SimpleAssert.eq(-1, defensive.tank, "不搬 ⇒ tank=-1");
            SimpleAssert.eq(0, defensive.want, "不搬 ⇒ want=0");
        }
        SimpleAssert.eq(
            0,
            PocketFluidExtraction.plan(100, new int[] { -7, -7 }, new boolean[] { true, true }, cap).tank,
            "负现有量按 0 处理（防御，不造负余量）");
        // ---- tankRoom 的纯算术（与 PocketInventory#barRoom 同语义、不 import gui 包）----
        SimpleAssert.eq(16_000_000, PocketFluidExtraction.tankRoom(cap, 4_000_000, true), "兼容 ⇒ 容量 20M − 现有量 4M");
        SimpleAssert.eq(0, PocketFluidExtraction.tankRoom(cap, 4_000_000, false), "异流体 ⇒ 0");
        SimpleAssert.eq(0, PocketFluidExtraction.tankRoom(cap, cap, true), "满 ⇒ 0");
        SimpleAssert.eq(0, PocketFluidExtraction.tankRoom(0, 0, true), "非正容量 ⇒ 0");
        SimpleAssert.eq(cap, PocketFluidExtraction.tankRoom(cap, -3, true), "负现有量钳 0 ⇒ 整槽");
        SimpleAssert.eq(0, PocketFluidExtraction.tankRoom(cap, cap + 5, true), "超装读数 ⇒ 0（不出现负余量）");
    }

    /**
     * ★S6 口袋侧灌入原语 {@code PocketInventory#fillOwnTank}：实收 &gt;0 ⇒ 置脏（世界侧没有关屏钩子
     * 可依赖）、异流体拒返 0 且不置脏、★R96 S3 的 20M 夹取、null/非正量/越界防御；{@code depositFluidIntoBar}
     * 委托它（同语义单源）。
     * <p>
     * 行为半边需要真实 {@code FluidStack}/{@code FluidRegistry}（先例：十八 tank NBT 用例），
     * 按 {@link #fluidsUsable()} 探针走；不可用时退纯算术半边并显式声明真实灌入属实机项。
     * 源码半边（fill 守卫与置脏的行序 + 委托关系）无条件机检。
     */
    private static void fillOwnTankMarksDirty() {
        // ---- 源码半边：灌入原语的守卫与置脏（无条件）----
        final java.util.List<String> inventory = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (inventory == null) {
            System.out.println("[NOTE] 读不到 PocketInventory.java ⇒ 「fillOwnTank 置脏」的源码半边【未验】（★不是通过）");
        } else {
            final int fillStart = methodStart(inventory, "public int fillOwnTank(int tank, FluidStack fluid) {");
            final int fillEnd = methodStart(inventory, "public FluidStack ownTankFluid(int tank) {");
            SimpleAssert.that(fillStart >= 0 && fillEnd > fillStart, "★必须能按签名定位 fillOwnTank（改名/挪动即红）");
            // ★★R95-W1（审查修复）形状变更：头类 FluidStackTank.fill 的「非空同流体合并」与 drain 的
            // 「部分抽出」两支直改头 amount 不触发 setter 钩子（字节码实证）⇒ 真值不动，saveTanks 写前
            // 钳回 = 入侧蒸发 / 出侧复制。原语因此改走真值域单式 advanceTruthFill（与 long 档同源）。
            SimpleAssert.that(
                regionContainsCode(inventory, fillStart, fillEnd, "advanceTruthFill(tank, fluid.amount"),
                "★R95-W1：灌入原语走真值域单式（int/long 档同源，不再经头类 fill）");
            SimpleAssert
                .that(!regionContainsCode(inventory, fillStart, fillEnd, "tanks[tank].fill"), "★头类 fill 的增量旁路不得在原语里复活");
            final int coreStart = methodStart(
                inventory,
                "private long advanceTruthFill(int tank, long amount, java.util.function.Supplier<FluidStack> emptyHeadFactory) {");
            final int coreEnd = methodStart(inventory, "private long advanceTruthDrain(int tank, long amount) {");
            SimpleAssert.that(coreStart >= 0 && coreEnd > coreStart, "★必须能按签名定位 advanceTruthFill（改名即红）");
            SimpleAssert.that(regionContainsCode(inventory, coreStart, coreEnd, "if (moved <= 0L)"), "实收守卫（≤0 双轨全不碰）");
            SimpleAssert
                .that(regionContainsCode(inventory, coreStart, coreEnd, "syncHead(tank);"), "★真值写完立即 syncHead 回同步头");
            final int syncAt = firstCodeLineWith(inventory, coreStart, coreEnd, "syncHead(tank);");
            final int dirtyAt = firstCodeLineWith(inventory, coreStart, coreEnd, "dirty = true;");
            SimpleAssert.that(syncAt >= 0 && dirtyAt > syncAt, "★实收>0 ⇒ 先 syncHead 再置脏（0 实收不置脏；脏标记世界侧灌入点自含的口径不变）");
            final int depositStart = methodStart(
                inventory,
                "public int depositFluidIntoBar(int tank, FluidStack fluid) {");
            SimpleAssert
                .that(depositStart >= 0 && depositStart < fillStart, "定位 depositFluidIntoBar（在 fillOwnTank 之前）");
            SimpleAssert.that(
                regionContainsCode(inventory, depositStart, fillStart, "return fillOwnTank(tank, fluid);"),
                "★depositFluidIntoBar 委托 fillOwnTank（同语义单源，不抄第二份 fill 逻辑）");
        }
        // ---- 行为半边：真实 FluidStackTank（本 JVM 可构造时）----
        if (!fluidsUsable()) {
            final int cap = PocketConstants.FLUID_BAR_CAPACITY_ML;
            SimpleAssert.eq(cap, PocketInventory.barRoom(cap, 0, true), "空槽余量 = 容量（灌入前的夹取上界）");
            SimpleAssert.eq(0, PocketInventory.barRoom(cap, cap, true), "满槽 ⇒ 0（夹取上界归零）");
            SimpleAssert.eq(0, PocketInventory.barRoom(cap, 500, false), "异流体 ⇒ 0（拒收读数）");
            System.out.println("[NOTE] 本 JVM 不可构造真实流体 ⇒ fillOwnTank 的真实灌入半边【实机项】（源码半边照验）");
            return;
        }
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.markClean();
        SimpleAssert.that(!inv.isDirty(), "起点干净");
        SimpleAssert.eq(
            1_234,
            inv.fillOwnTank(0, new FluidStack(FluidRegistry.getFluid("water"), 1_234)),
            "★实收如实返回（1234 mB，供回执报「实收」）");
        SimpleAssert.that(inv.isDirty(), "★fill>0 ⇒ dirty 翻转（不置脏 = 灌入只活在内存 = 净复制）");
        SimpleAssert.eq(
            1_234,
            inv.tankAt(0)
                .getFluidAmount(),
            "tank 0 真的进了这些量");
        // 异流体拒返 0，且拒收不置脏
        final PocketInventory mixed = PocketInventory.readFrom(null);
        mixed.fillOwnTank(3, new FluidStack(FluidRegistry.getFluid("water"), 500));
        mixed.markClean();
        SimpleAssert
            .eq(0, mixed.fillOwnTank(3, new FluidStack(FluidRegistry.getFluid("lava"), 500)), "★异流体拒返 0（一个 tank 只装一种）");
        SimpleAssert.that(!mixed.isDirty(), "★拒收 ⇒ 不置脏（moved=0 守卫）");
        SimpleAssert.eq(
            500,
            mixed.tankAt(3)
                .getFluidAmount(),
            "原有内容未被异流体冲掉");
        // 20M 夹取（★R96 S3：期望值读常量 ⇒ 自动跟；这里只如实标出当前档）
        final PocketInventory clamp = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            PocketConstants.FLUID_BAR_CAPACITY_ML,
            clamp.fillOwnTank(5, new FluidStack(FluidRegistry.getFluid("water"), 32_000_000)),
            "★32M 只实收 20M（tank 容量夹取；真抽侧按 want 契约根本不会多抽）");
        SimpleAssert.eq(
            PocketConstants.FLUID_BAR_CAPACITY_ML,
            clamp.tankAt(5)
                .getFluidAmount(),
            "tank 5 恰满不溢出");
        SimpleAssert.eq(0, clamp.fillOwnTank(5, new FluidStack(FluidRegistry.getFluid("water"), 1)), "满后再灌 ⇒ 0");
        // 防御：null 流体 / 非正量 / 越界 tank ⇒ 0
        SimpleAssert.eq(0, clamp.fillOwnTank(5, null), "null 流体 ⇒ 0");
        SimpleAssert.eq(0, clamp.fillOwnTank(5, new FluidStack(FluidRegistry.getFluid("water"), 0)), "非正量 ⇒ 0");
        SimpleAssert.eq(0, clamp.fillOwnTank(-1, new FluidStack(FluidRegistry.getFluid("water"), 100)), "负 tank 号 ⇒ 0");
        SimpleAssert
            .eq(0, clamp.fillOwnTank(18, new FluidStack(FluidRegistry.getFluid("water"), 100)), "tank=18 越界（0…17）⇒ 0");
        // 委托等价：depositFluidIntoBar 与 fillOwnTank 同语义（既有 GUI/通道调用方零行为变化）
        final PocketInventory delegated = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            77,
            delegated.depositFluidIntoBar(2, new FluidStack(FluidRegistry.getFluid("water"), 77)),
            "depositFluidIntoBar ⇒ 同一实收");
        SimpleAssert.eq(
            77,
            delegated.tankAt(2)
                .getFluidAmount(),
            "落点同一 tank");
    }

    /**
     * ★★<b>R95-W1（审查修复的回归钉）：双轨的头轨不充当存储轨，一切头写点走「改真值 → syncHead 单点回同步」</b>。
     * <p>
     * 缺陷本体（reviewer 字节码实证，MUI2 2.3.91 {@code FluidStackTank}）：{@code fill} 的非空同流体
     * 合并支与 {@code drain} 的部分抽出支直改 getter 返回栈的 amount、<b>不触发 setter 钩子</b> ⇒
     * 入侧真值不动被 saveTanks 钳回（<b>差额蒸发</b>，源容器已耗），出侧头减量无真值反证（<b>流体复制</b>）。
     * <p>
     * 静态/反射半边<b>无条件跑</b>（纯 JVM 可达）：①原语不再经头类 fill/drain；②头 amount 的落点恒 3 处
     * （syncHead 运行时单点 + loadTanks 读钳 + saveTanks 写前防御钳）；③构造期把 fill/drain 覆写为原语
     * 转发（外部头轨调用者——GUI {@code FluidSlotSyncHandler} 点击灌排、{@code PocketFluidTransfer}
     * 经 {@code tankAt} 的容器搬运——自动走执法入口）；④:222 注释如实改口；⑤反射实证覆写装在当前实例上；
     * ⑥空槽守卫面在本 JVM 真驱动（不触 FluidStack 构造）。
     * 守恒行为半边（堵蒸发 / 堵复制 / 连点 20 次 / 未升级档回归）需要真实 {@code FluidStack}——
     * Forge 的构造子必触 {@code FluidRegistry}（实测 {@code ExceptionInInitializerError}，与本 JVM 的
     * fluidsUsable 探针同一事实），不可构造时显式声明<b>实机项</b>。
     */
    private static void fluidHeadTruthSingleSyncEnforcement() {
        // ---- 静态半边（读不到源 ⇒ NOTE，不算通过）----
        final java.util.List<String> inventory = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (inventory == null) {
            System.out.println("[NOTE] 读不到 PocketInventory.java ⇒ W1 静态半边【未验】（★不是通过）");
        } else {
            // ② 头 amount 的直接落点恒 3 处：syncHead（唯一运行时回同步）+ loadTanks + saveTanks 防御钳
            int headWrites = 0;
            for (final String line : inventory) {
                if (!isCommentLine(line) && line.contains(".amount = headAmountOf")) {
                    headWrites++;
                }
            }
            SimpleAssert
                .eq(3, headWrites, "★头 amount 落点恒 3（syncHead/loadTanks/saveTanks；原语与 applyHeadWrite 一律经 syncHead）");
            // ③ 构造期覆写：两条头类变更方法都在，且各自转发到原语
            SimpleAssert.that(
                methodStart(inventory, "public int fill(FluidStack resource, boolean doFill) {") >= 0
                    && regionContainsCode(inventory, 0, inventory.size(), "return fillOwnTank(tank, resource);"),
                "★头类 fill 被覆写为 fillOwnTank 转发（GUI 点击 / 容器搬运的增量旁路进执法入口）");
            SimpleAssert.that(
                methodStart(inventory, "public FluidStack drain(int maxDrain, boolean doDrain) {") >= 0
                    && regionContainsCode(
                        inventory,
                        0,
                        inventory.size(),
                        "final int moved = drainOwnTank(tank, maxDrain);"),
                "★头类 drain 被覆写为 drainOwnTank 转发（出侧防复制）");
            // ④ 注释改口（:222 的旧承诺不成立，就不许留在源码里当下一次旁路的邀请函）
            boolean honestDoc = false;
            boolean oldClaimGone = true;
            for (final String line : inventory) {
                if (line.contains("只捕获「整替换」写")) {
                    honestDoc = true;
                }
                if (line.contains("所有头写入的唯一进口")) {
                    oldClaimGone = false;
                }
            }
            SimpleAssert.that(honestDoc, "★applyHeadWrite 注释如实改口：setter 钩子只捕获「整替换」写");
            SimpleAssert.that(oldClaimGone, "「所有头写入的唯一进口」旧话不得复活");
        }
        // ---- 反射半边（不需要流体，恒跑）：当前实例的 fill/drain 不是头类原实现 ----
        final PocketInventory probe = PocketInventory.readFrom(null);
        try {
            final Class<?> installed = probe.tankAt(0)
                .getClass();
            SimpleAssert.that(
                installed != com.cleanroommc.modularui.utils.fluid.FluidStackTank.class,
                "★tank 是构造期生成的执法子类（不是头类原样）");
            SimpleAssert.that(
                installed.getMethod("fill", FluidStack.class, boolean.class)
                    .getDeclaringClass() == installed,
                "★fill 覆写装在当前实例上（FluidSlotSyncHandler 经接口虚分派命中它）");
            SimpleAssert.that(
                installed.getMethod("drain", int.class, boolean.class)
                    .getDeclaringClass() == installed,
                "★drain 覆写装在当前实例上");
        } catch (ReflectiveOperationException e) {
            SimpleAssert.that(false, "反射取 fill/drain 失败：" + e);
        }
        // ---- 空槽守卫半边（本 JVM 可驱动：守卫面不触 FluidStack 构造）----
        probe.markClean();
        SimpleAssert.eq(0, probe.fillOwnTank(0, null), "原语 null 流体 ⇒ 0");
        SimpleAssert.eq(
            0,
            probe.tankAt(0)
                .fill(null, true),
            "头轨入口 null 资源 ⇒ 0（覆写守卫，不动双轨）");
        SimpleAssert.eq(
            0,
            probe.tankAt(0)
                .fill(null, false),
            "simulate 支同样拒 null");
        SimpleAssert.that(
            probe.tankAt(0)
                .drain(1_000, true) == null,
            "空头 drain ⇒ null");
        SimpleAssert.that(
            probe.tankAt(0)
                .drain(1_000, false) == null,
            "空头 simulate drain ⇒ null");
        SimpleAssert.eq(0, probe.drainOwnTank(0, 1_000), "空头原语 ⇒ 0");
        SimpleAssert.that(!probe.isDirty(), "★守卫面一滴未动 ⇒ 不置脏");
        final NBTTagCompound capRoot = new NBTTagCompound();
        PocketUpgrades.install(capRoot, PocketUpgradeType.CAPACITY);
        SimpleAssert.eq(
            PocketConstants.FLUID_BAR_CAPACITY_ML,
            probe.tankAt(0)
                .getCapacity(),
            "未升级头容量 = 20M（覆写后 IntSupplier 接线仍成立）");
        SimpleAssert.eq(
            2_000_000_000,
            PocketInventory.readFrom(capRoot)
                .tankAt(0)
                .getCapacity(),
            "★R96 S3：升级头容量 = min(2G, int 顶) = 2G（16G 时代这里读到的是 int 顶，换档后收口侧变成容量本身）");
        // ---- 行为半边：需要真实 FluidStack ⇒ fluidsUsable 探针，不可用显式声明实机项 ----
        if (!fluidsUsable()) {
            System.out.println(
                "[NOTE] 本 JVM 不可构造 FluidStack（构造子必触 FluidRegistry，实测 ExceptionInInitializerError）"
                    + " ⇒ 堵蒸发/堵复制/连点守恒/未升级回归四条属实机项（静态+反射+守卫半边已机检）");
            return;
        }
        final net.minecraftforge.fluids.Fluid water = FluidRegistry.getFluid("water");
        final net.minecraftforge.fluids.Fluid lava = FluidRegistry.getFluid("lava");
        // ---- T1 堵蒸发：非空同流体二次灌入（★R96 S3：2G 档；差额必须活在真值并如实落档）----
        final PocketInventory a = PocketInventory.readFrom(capRoot);
        SimpleAssert.eq(1_000_000, a.fillOwnTank(0, new FluidStack(water, 1_000_000)), "第一笔 1M 全收");
        SimpleAssert.eq(2_000_000, a.fillOwnTank(0, new FluidStack(water, 2_000_000)), "第二笔同流体 2M 全收");
        SimpleAssert.eq(3_000_000L, a.tankTruthAt(0), "★真值 = 两次之和（旧缺陷停 1M ⇒ 差额蒸发）");
        SimpleAssert.eq(
            3_000_000,
            a.tankAt(0)
                .getFluidAmount(),
            "头 = min(真值, 容量)");
        final NBTTagCompound aSaved = new NBTTagCompound();
        a.writeTo(aSaved);
        final NBTTagCompound aEntry = aSaved.getTagList(PocketConstants.FLUID_BAR, 10)
            .getCompoundTagAt(0);
        SimpleAssert.eq(3_000_000, aEntry.getInteger("Amount"), "写档 Amount = 头");
        SimpleAssert.eq(3_000_000L, aEntry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L), "★写档 AmountL = 真值（钳回无差额可吞）");
        // ★R96 S3：旧版这里灌 2.5G 让"真值越过 int 顶、头钳在顶"再追加 1M —— 那三笔在 2G 档下<b>不可达</b>
        // （2.5G > 2G 容量）⇒ 已删，改取"容量之内的 L 灌 + int 追加"，钉的仍是<b>同一条</b>执法面：
        // L 轨与 int 轨都推进真值、写档双数各自如实（超顶支的不可达由 fluid_truth_never_exceeds_int_head 钉）。
        final PocketInventory a2 = PocketInventory.readFrom(capRoot);
        SimpleAssert.eq(1_500_000_000L, a2.fillOwnTankL(0, water, 1_500_000_000L), "L 灌 1.5G");
        SimpleAssert.eq(
            1_000_000,
            a2.fillOwnTank(0, new FluidStack(water, 1_000_000)),
            "★L 灌过后 int 档追加 1M 仍全收（旧行为头满收 0 的分支已改真值域）");
        SimpleAssert.eq(1_501_000_000L, a2.tankTruthAt(0), "真值 = 1.5G + 1M（两轨都记进真值）");
        SimpleAssert.eq(
            1_501_000_000,
            a2.tankAt(0)
                .getFluidAmount(),
            "★头 = 真值（2G 档下 min(真值, INT_MAX) 是恒等式 ⇒ 双轨恒等）");
        final NBTTagCompound a2Saved = new NBTTagCompound();
        a2.writeTo(a2Saved);
        final NBTTagCompound a2Entry = a2Saved.getTagList(PocketConstants.FLUID_BAR, 10)
            .getCompoundTagAt(0);
        SimpleAssert.eq(1_501_000_000, a2Entry.getInteger("Amount"), "写档 Amount = 头（★不再被钳在 int 顶）");
        SimpleAssert.eq(1_501_000_000L, a2Entry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L), "写档 AmountL = 真值");
        SimpleAssert
            .eq(499_000_000L, a2.fillOwnTankL(0, water, 1_000_000_000L), "★余量收口：再要 1G 只实收余下 499M ⇒ 恰满 2G，一滴不超发");
        // ---- T2 堵复制：满箱/半箱部分抽出（抽出量 = 头减量 = 真值减量 三方对账）----
        final PocketInventory b = PocketInventory.readFrom(capRoot);
        SimpleAssert.eq(2_000_000_000L, b.fillOwnTankL(0, water, 2_000_000_000L), "★R96 S3：L 灌恰满 2G");
        SimpleAssert.eq(500, b.drainOwnTank(0, 500), "满箱部分抽出 500");
        SimpleAssert.eq(2_000_000_000L - 500L, b.tankTruthAt(0), "★真值同扣 500（旧缺陷真值不动 ⇒ 钳回头「复活」= 复制）");
        SimpleAssert.eq(
            2_000_000_000 - 500,
            b.tankAt(0)
                .getFluidAmount(),
            "★头同减 500 = 真值（2G 档下头不再钳在 int 顶 ⇒ 抽出量、头减量、真值减量三方逐位对账）");
        final NBTTagCompound bSaved = new NBTTagCompound();
        b.writeTo(bSaved);
        final NBTTagCompound bEntry = bSaved.getTagList(PocketConstants.FLUID_BAR, 10)
            .getCompoundTagAt(0);
        SimpleAssert.eq(
            2_000_000_000L - 500L,
            bEntry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L),
            "写档真值 = 2G−500（抽走的 500 不回流）");
        // 未升级半箱：抽出后头 = min(真值, 容量) 逐位一致
        final PocketInventory c = PocketInventory.readFrom(new NBTTagCompound());
        c.fillOwnTank(1, new FluidStack(water, 10_000_000));
        SimpleAssert.eq(4_000_000, c.drainOwnTank(1, 4_000_000), "半箱抽 4M");
        SimpleAssert.eq(
            6_000_000,
            c.tankAt(1)
                .getFluidAmount(),
            "头 6M");
        SimpleAssert.eq(6_000_000L, c.tankTruthAt(1), "★真值 6M（头=真值双轨恒等）");
        // ---- T3 连点 20 次交替 fill/drain 质量守恒 ----
        final PocketInventory d = PocketInventory.readFrom(capRoot);
        long sumIn = 0L;
        long sumOut = 0L;
        for (int i = 0; i < 20; i++) {
            sumIn += d.fillOwnTank(7, new FluidStack(water, 777_777));
            sumOut += d.drainOwnTank(7, 333_333);
        }
        SimpleAssert.eq(sumIn - sumOut, d.tankTruthAt(7), "★真值净变 = Σ入 − Σ出（20 连点）");
        SimpleAssert.eq(
            (int) Math.min(sumIn - sumOut, Integer.MAX_VALUE),
            d.tankAt(7)
                .getFluidAmount(),
            "头 = min(真值, int 顶)");
        final NBTTagCompound dSaved = new NBTTagCompound();
        d.writeTo(dSaved);
        SimpleAssert.eq(
            d.tankTruthAt(7),
            PocketInventory.readFrom(dSaved)
                .tankTruthAt(7),
            "连点结果 writeTo→readFrom 零损失（Amount/AmountL 双写对账）");
        // ---- T4 未升级档（★R96 S3：头容量 20M、真值远 < 2.1G）同一路径守恒回归（R75 既有功能）----
        final PocketInventory e = PocketInventory.readFrom(new NBTTagCompound());
        SimpleAssert.eq(9_000_000, e.fillOwnTank(0, new FluidStack(water, 9_000_000)), "未升级第一笔 9M");
        SimpleAssert.eq(9_000_000, e.fillOwnTank(0, new FluidStack(water, 9_000_000)), "第二笔 9M 也全收（20M 档余 11M）");
        SimpleAssert.eq(2_000_000, e.fillOwnTank(0, new FluidStack(water, 5_000_000)), "★第三笔 5M 只实收 2M（20M 夹取如实回报）");
        SimpleAssert.eq(20_000_000L, e.tankTruthAt(0), "真值 20M 恰满");
        SimpleAssert.eq(20_000_000, e.drainOwnTank(0, 25_000_000), "要 25M 只实抽存量 20M");
        SimpleAssert.eq(0L, e.tankTruthAt(0), "真值归零");
        SimpleAssert.that(
            e.tankAt(0)
                .getFluid() == null,
            "头随之置 null（抽空清身份）");
        SimpleAssert.eq(3_000_000, e.fillOwnTank(0, new FluidStack(water, 3_000_000)), "重灌立身份 3M");
        final NBTTagCompound eSaved = new NBTTagCompound();
        e.writeTo(eSaved);
        final PocketInventory eBack = PocketInventory.readFrom(eSaved);
        SimpleAssert.eq(3_000_000L, eBack.tankTruthAt(0), "未升级档写读往返守恒");
        SimpleAssert.eq(
            3_000_000,
            eBack.tankAt(0)
                .getFluidAmount(),
            "往返后头 = 真值");
        // ---- 头轨入口与原语同账（覆写的存在性用行为再证一遍：GUI/容器搬运走的就是这条路）----
        final PocketInventory g = PocketInventory.readFrom(capRoot);
        g.markClean();
        SimpleAssert.eq(
            1_500_000,
            g.tankAt(3)
                .fill(new FluidStack(water, 1_500_000), true),
            "头轨入口第一笔");
        SimpleAssert.eq(
            600_000,
            g.tankAt(3)
                .fill(new FluidStack(water, 600_000), true),
            "头轨入口第二笔（旧缺陷主案：只动头）");
        SimpleAssert.eq(2_100_000L, g.tankTruthAt(3), "★经头轨入口灌入同样推真值（防蒸发·外部侧）");
        final FluidStack viaHead = g.tankAt(3)
            .drain(400_000, true);
        SimpleAssert.that(viaHead != null && viaHead.amount == 400_000, "头轨入口抽出如实给量");
        SimpleAssert.eq(1_700_000L, g.tankTruthAt(3), "★经头轨入口抽出同样扣真值（防复制·外部侧）");
        SimpleAssert.eq(
            1_700_000,
            g.tankAt(3)
                .getFluidAmount(),
            "抽出后头 = min(真值, 容量)");
        SimpleAssert.that(g.isDirty(), "驱动过 ⇒ 置脏");
        final PocketInventory f = PocketInventory.readFrom(capRoot);
        f.fillOwnTank(2, new FluidStack(water, 500));
        f.markClean();
        SimpleAssert.eq(
            0,
            f.tankAt(2)
                .fill(new FluidStack(lava, 500), true),
            "★头轨入口异种拒（覆写守卫与头类等语义）");
        SimpleAssert.eq(
            0,
            f.tankAt(2)
                .fill(new FluidStack(lava, 500), false),
            "simulate 异种也拒");
        SimpleAssert.that(!f.isDirty(), "拒收一滴未动 ⇒ 不置脏");
    }

    /**
     * ★★<b>R93-②（A 项）：流体列的出格（下行格）只收处理产物、拒绝玩家放置</b>。
     * <p>
     * 用户实机："在流体槽的输出格，也能提取和放置流体，这是不对的，应该只有输入格才可以。"
     * ★取证证死根因不是"判据恒真"，而是<b>这条链上从来没有行判据</b>：{@code moveFluidBetweenTanks}
     * 体内零次行号判断，而 {@code tankOfInteractionSlot} 对本列进格与出格<b>返回同一个 tank</b>
     * ⇒ 两格在效果上完全同权。★本轮撤销的是 R83 D-2 刻意保留的"输入侧两格同权"半条。
     * <p>
     * ★可测边界：{@code ModularSlot} 的构造需要 MUI2 宿主 ⇒ 装配侧那道 {@code accessibility} 只能钉
     * <b>源码形状</b>；行为半边钉在<b>纯 JVM 的行身份单源</b>上（真值表 + 进/出互补 + 与 tank 映射正交），
     * 加上"处理永不从出格发起"这条服务端形状。★"放不进去的手感"与"产物仍落在出格"属实机项（§十六）。
     */
    private static void fluidOutputRowIsWriteProtected() {
        // ---- ① 行身份单源的真值表（★这是唯一允许存在的行号算术）----
        final int perGroup = PocketInventory.FLUID_INTERACTION_PER_GROUP;
        final int columns = PocketConstants.FLUID_COLUMN_COUNT;
        SimpleAssert.that(!PocketInventory.isLowerInteractionRow(0), "组内第 0 格 = 上行（进格）");
        SimpleAssert.that(!PocketInventory.isLowerInteractionRow(columns - 1), "上行最后一格仍是上行");
        SimpleAssert.that(PocketInventory.isLowerInteractionRow(columns), "跨过上界即下行（出格）");
        SimpleAssert.that(PocketInventory.isLowerInteractionRow(perGroup - 1), "组内最后一格 = 下行");
        for (int index = 0; index < PocketInventory.FLUID_INTERACTION_SLOTS; index++) {
            final boolean lower = PocketInventory.isLowerInteractionRow(index);
            // ★进/出必须严格互补，且 partner 一定落在另一行——否则"落位不对称"会算出自指
            final int partner = PocketInventory.partnerInteractionSlotOf(index);
            SimpleAssert.that(
                !lower == PocketInventory.isLowerInteractionRow(partner),
                "★配对格必须落在另一行（index=" + index + "）⇒ 出格的 partner 是进格、反之亦然");
            SimpleAssert.eq(index, PocketInventory.partnerInteractionSlotOf(partner), "partner 必须是对合的");
            SimpleAssert.eq(
                PocketInventory.tankOfInteractionSlot(index),
                PocketInventory.tankOfInteractionSlot(partner),
                "★同列两格共用同一个 tank（这正是旧口径下两格完全同权的几何根因）");
            SimpleAssert.eq(
                lower ? index : partner,
                PocketInventory.outputInteractionSlotOf(index),
                "★出格 = 下行格（唯一权威），index=" + index);
            SimpleAssert.eq(
                lower ? partner : index,
                PocketInventory.inputInteractionSlotOf(index),
                "★进格 = 上行格（唯一权威），index=" + index);
        }
        // ---- ② 服务端权威兜底：处理链第一跳就挡掉出格，且排在旧闩之前 ----
        final java.util.List<String> slots = guiPocketSource("PocketSlots.java");
        final int moveStart = methodStart(
            slots,
            "private void moveFluidBetweenTanks(PocketInventory inv, int interactionIndex, ModularSlot slot) {");
        SimpleAssert.that(moveStart >= 0, "★定位搬运入口（改名/换签名即红，不是放水）");
        final int moveEnd = methodEnd(slots, moveStart);
        final int rowGuard = firstCodeLineWith(slots, moveStart, moveEnd, "isLowerInteractionRow(interactionIndex)");
        final int latch = firstCodeLineWith(slots, moveStart, moveEnd, "hitFluidOutputLatch(");
        final int tank = firstCodeLineWith(slots, moveStart, moveEnd, "tankOfInteractionSlot(");
        SimpleAssert.that(
            rowGuard >= 0 && latch >= 0 && tank >= 0 && rowGuard < latch && latch < tank,
            "★出格守卫必须排在旧闩与取 tank 之前（读到 guard=" + rowGuard + " / latch=" + latch + " / tank=" + tank + "）");
        SimpleAssert.eq(
            1,
            countRegionCode(slots, moveStart, moveEnd, "isLowerInteractionRow("),
            "★服务端只问一次那一条单源谓词（问两次 = 两条门各判各的）");
        // ---- ③ 装配侧：出格 accessibility(false,true) + canDragInto(false) ----
        final int asmStart = methodStart(
            slots,
            "public ModularSlot fluidInteraction(PocketInventory inv, int index) {");
        SimpleAssert.that(asmStart >= 0, "★定位交互格装配口");
        final int asmEnd = methodEnd(slots, asmStart);
        SimpleAssert.that(
            regionContainsCode(slots, asmStart, asmEnd, "isLowerInteractionRow(index)"),
            "★装配侧必须按同一条谓词分派（★不得自己写 % 取模 = 第二处行号算术）");
        SimpleAssert.that(
            regionContainsCode(slots, asmStart, asmEnd, "accessibility(false, true)"),
            "★出格 = 禁放置、<b>可取出</b>（禁取出会把落在里头的产物永久关死）");
        SimpleAssert.that(
            regionContainsCode(slots, asmStart, asmEnd, "canDragInto(false)"),
            "★拖拽入口也要挡（只挡 accessibility 会漏掉拖拽分堆那条）");
        SimpleAssert.eq(0, countRegionCode(slots, asmStart, asmEnd, "FLUID_COLUMN_COUNT"), "★装配侧不长出第二处行号算术");
        // ---- ④ 三条不许破的既有链路 ----
        final int placeStart = methodStart(slots, "private void placeProcessed(PocketInventory inv, int sourceIndex,");
        SimpleAssert.that(placeStart >= 0, "★定位产物落位（本轮的因果前提：产物仍要能落进出格）");
        final int placeEnd = methodEnd(slots, placeStart);
        SimpleAssert.that(
            regionContainsCode(slots, placeStart, placeEnd, "outputInteractionSlotOf("),
            "★产物仍按出格落位（服务端那道挡的是「玩家发起」，不许把 placeProcessed 一起挡死）");
        final java.util.List<String> transfer = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFluidTransfer.java");
        final int drainStart = methodStart(
            transfer,
            "public static void drainIntoTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units,");
        final int drainEnd = methodEnd(transfer, drainStart);
        SimpleAssert.eq(
            2,
            countRegionCode(transfer, drainStart, drainEnd, "cells.memoryDeclareFromIntake("),
            "★R92-④ 的流体定档腿两个成功点都还在（本轮加的服务端守卫排在它之前，不得把它一起短掉）");
        final java.util.List<String> left = guiPocketSource("NekoPocketLeftColumn.java");
        SimpleAssert.that(
            countCodeLinesIn(left, "new FluidSlotSyncHandler(target)") >= 1,
            "★流体槽本体的同步 handler 必须在场（用户明写「本体槽仍可用储罐直接交互」）");
        // ---- ⑤ 玩家可见文案与代码同口径（改述而非删键）----
        final java.util.List<String> langZh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> langEn = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        SimpleAssert.that(langZh != null && langEn != null, "★两份 lang 都读得到");
        if (langZh != null) {
            SimpleAssert.eq(1, countCodeLinesIn(langZh, "gtit.pocket.legend.in_out_same="), "图例键在 zh 里恰一条（改述非撤键）");
            legendSaysOnlyTopRow(langZh, "上一行");
        }
        if (langEn != null) {
            SimpleAssert.eq(1, countCodeLinesIn(langEn, "gtit.pocket.legend.in_out_same="), "图例键在 en 里恰一条（改述非撤键）");
            legendSaysOnlyTopRow(langEn, "Only the top row");
        }
    }

    /**
     * ★R93-②：图例文案必须已经改口到"只有上行可放"，且旧口径"两行都可放"必须从值里消失。
     * <p>
     * ★单独成方法是因为两份 lang 都要跑一遍同一条判据（★不在循环里写两份断言 = 抄第二处判据）。
     */
    private static void legendSaysOnlyTopRow(java.util.List<String> lang, String newWord) {
        for (final String line : lang) {
            if (!line.startsWith("gtit.pocket.legend.in_out_same=")) {
                continue;
            }
            final String value = line.substring("gtit.pocket.legend.in_out_same=".length());
            SimpleAssert.that(value.contains(newWord), "★图例文案必须已改口到新口径（读到 '" + value + "'）⇒ 否则玩家读到的是假话");
            SimpleAssert.that(!value.contains("上下两行都") && !value.contains("Either row"), "★旧口径「两行都可放」必须从文案里消失（撤形状成对）");
        }
    }

}

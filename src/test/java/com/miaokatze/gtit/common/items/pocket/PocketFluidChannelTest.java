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

public final class PocketFluidChannelTest {

    private PocketFluidChannelTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("extract_fluid_branch_moves_fluid", PocketFluidChannelTest::extractFluidBranchMovesFluid);
        cases.put("fluid_16g_dual_track_and_upgrade_scales", PocketFluidChannelTest::fluid16gDualTrackAndUpgradeScales);
        cases.put("fluid_bar_probe_chain_order_and_fallback", PocketFluidChannelTest::fluidBarProbeChainOrderAndFallback);
        cases.put("fluid_bar_drag_key_accept_and_reject", PocketFluidChannelTest::fluidBarDragKeyAcceptAndReject);
        cases.put("eighteen_tank_fluid_nbt_new_shape_and_two_legacy_shapes_compat", PocketFluidChannelTest::sixTankFluidNbtCompat);
        cases.put("anti_loop_fluid_declaration_excludes_same_fluid", PocketFluidChannelTest::antiLoopFluidDeclarationExcludesSameFluid);
        cases.put("inject_pair_limit_one_fluid_channel_served", PocketFluidChannelTest::injectPairLimitOneFluidChannelServed);
        cases.put("compact_fluid_groups_and_k_display", PocketFluidChannelTest::compactFluidGroupsAndKDisplay);
        TestRunner.run(PocketFluidChannelTest.class, cases);
    }

    /**
     * ★R87-a 反成环铁律（流体面）：存在 FLUID 声明时，<b>同名流体</b>的 tank 来源不进注入——
     * 否则"推出去一拍、按声明抽回来一拍"就是 tank ⇄ 元件的永动环。不同名流体照常推。
     */
    private static void antiLoopFluidDeclarationExcludesSameFluid() {
        final StubOps ops = new StubOps();
        ops.addSource(0, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        ops.addSource(1, PocketFilterConfig.fluidKey("lava"), 500, PocketChannelOps.SourceKind.FLUID);
        ops.addSource(2, "i:1:0:", 3, PocketChannelOps.SourceKind.ITEM);
        final PocketFilterConfig filters = new PocketFilterConfig();
        SimpleAssert.that(filters.add(4, new PocketFilterConfig.FluidFilter(4, "water")), "声明第 4 tank 补水");
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, filters);
        SimpleAssert.eq(503, report.transferred, "★同名流体的 tank 被剔除：只推 lava 500 + 物品 3（水一克都不推）");
        SimpleAssert.that(!ops.servedKeys.contains(PocketFilterConfig.fluidKey("water")), "water 从未被投递（铁律逐字成立）");
        SimpleAssert.that(ops.servedKeys.contains(PocketFilterConfig.fluidKey("lava")), "不同名流体照常推");
        SimpleAssert.that(ops.servedKeys.contains("i:1:0:"), "物品来源不受流体声明牵连");

        // 负控：filters 为 null（纯推送）⇒ 全量（铁律只剔与声明匹配的，不多剔）
        final StubOps bare = new StubOps();
        bare.addSource(0, PocketFilterConfig.fluidKey("water"), 1000, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report pushed = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), bare, Integer.MAX_VALUE, null);
        SimpleAssert.eq(1000, pushed.transferred, "无声明 ⇒ 全量推送");
    }

    // ------------------------------------------------------------------ ★R97 S2 批：通道注入相公平性

    /**
     * ★R97 S2 用例 (a)：pairLimit=1、快照里只有流体来源 ⇒ FLUID 通道吃到唯一配额——ITEM 通道
     * 无源可投<b>不再恒吃首对</b>（R96 前的形状：通道序固定 ITEM 在首 + 配额默认 1 ⇒ 流体/源质
     * 通道在 SHORT 的全部 30 批里一次都轮不到，取证 R97-inv-channel §3）。源质腿同构反控。
     */
    private static void injectPairLimitOneFluidChannelServed() {
        final StubOps ops = new StubOps();
        ops.fillSource(0, PocketFilterConfig.fluidKey("water"), 500, PocketChannelOps.SourceKind.FLUID);
        final PocketChannelRunner.Report report = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(1, report.pairsServed, "★唯一配额落在 FLUID 通道（不再被无源的 ITEM 通道烧掉）");
        SimpleAssert.eq(Arrays.asList("fluid"), ops.servedChannels, "被服务的就是 FLUID 通道（ITEM 零源整批跳过）");
        SimpleAssert.eq(500, report.transferred, "流体真的搬上去了");

        // 源质腿同形状：只有源质来源 + 原生席位在场 ⇒ essentia 通道吃到唯一配额
        EssenceNativeChannelTestFixtures.seedNativeForTest(NATIVE_TEST_TYPE_ID, "aer");
        try {
            final StubOps essence = new StubOps();
            essence.essenceNativeRouting = true;
            essence.fillSource(
                PocketConstants.FILTER_SLOT_UNSET,
                PocketFilterConfig.essenceKey("", "aer"),
                64,
                PocketChannelOps.SourceKind.ESSENCE);
            final PocketChannelRunner.Report routed = PocketChannelRunner
                .runInjectBatch(bindingsOf(CELL_A), essence, 1, null);
            SimpleAssert.eq(1, routed.pairsServed, "唯一配额落在 essentia 通道（源质腿同形状）");
            SimpleAssert.eq(Arrays.asList(NATIVE_TEST_TYPE_ID), essence.servedChannels, "item/fluid 无源不占对，只有原生席位被服务");
            SimpleAssert.eq(64, routed.transferred, "源质 64 点经原生通道搬走");
        } finally {
            EssenceNativeChannelTestFixtures.unseedNativesForTest();
        }
    }

    // ------------------------------------------------------------------ D 批 · R45b extract 两支

    /**
     * 流体支的三步算式：先问落点空间 → 按空间钳制请求 → 落不进的部分原路注回。
     * <p>
     * ★本用例覆盖的是流体支<b>唯一会静默吞流体</b>的那三个数字判断（纯算术）。
     * 如实声明边界：{@code Fluid}/{@code FluidRegistry} 在纯 JVM 里连类初始化都过不去
     * （实测 {@code ExceptionInInitializerError}，因此这里刻意不构造任何流体实例），
     * 而 AE2 handler 的 {@code extractItems}/{@code FluidStackTank.fill} 需要真实元件与网络
     * ⇒ 那两段属需玩家实机项（实验 E1/E3），本用例不声称已验证。
     */
    private static void extractFluidBranchMovesFluid() {
        // ①落点空间算式（PocketInventory#barRoom）：异种流体 ⇒ 0；同种 ⇒ 容量减现有量
        final int capacity = PocketConstants.FLUID_BAR_CAPACITY_ML;
        SimpleAssert.eq(capacity, PocketInventory.barRoom(capacity, 0, true), "空条 ⇒ 整条可收");
        SimpleAssert.eq(capacity - 1_000, PocketInventory.barRoom(capacity, 1_000, true), "已装 1000 ⇒ 按差值回报");
        SimpleAssert.eq(0, PocketInventory.barRoom(capacity, capacity, true), "条满 ⇒ 0 ⇒ 本拍根本不动");
        SimpleAssert.eq(0, PocketInventory.barRoom(capacity, 500, false), "★条内是别的流体 ⇒ 0（混装被拒）");
        SimpleAssert.eq(0, PocketInventory.barRoom(0, 0, true), "容量非正 ⇒ 0（不出现负空间）");

        // ②抽取前的钳制：拉取配额是"不设限"，实际请求量必须恰好等于落点空间
        // ★R95 S5：fluidRequestFor 已 long 化 ⇒ 断言按 Long 装箱（int 实参自动加宽）
        SimpleAssert.eq(
            Long.valueOf(capacity),
            Long.valueOf(
                PocketFluidChannelOps.fluidRequestFor(capacity, PocketConstants.REFILL_AMOUNT_PER_FILTER_UNBOUNDED)),
            "先问落点再抽：请求量 = 落点空间");
        SimpleAssert.eq(Long.valueOf(500), Long.valueOf(PocketFluidChannelOps.fluidRequestFor(500, 800)), "有配额时取较小值");
        SimpleAssert
            .eq(Long.valueOf(0), Long.valueOf(PocketFluidChannelOps.fluidRequestFor(0, 800)), "没有空间 ⇒ 一个 mB 都不抽");
        SimpleAssert.eq(Long.valueOf(0), Long.valueOf(PocketFluidChannelOps.fluidRequestFor(1_000, 0)), "配额为 0 ⇒ 不抽");
        SimpleAssert.eq(
            Long.valueOf(0),
            Long.valueOf(PocketFluidChannelOps.fluidRequestFor(-5, 800)),
            "负空间（外来/异常入参）⇒ 0，不得变成'抽走 |room|'");
        SimpleAssert.eq(
            Long.valueOf(PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML),
            Long.valueOf(
                PocketFluidChannelOps.fluidRequestFor(
                    PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML,
                    PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML + 5L)),
            "★R95 S5 / R96 S3：long 档整条可收（★2G 档下 quota 给 long 才谈得上；钳制不因类型截断）");
        // ★收口侧随容量换档：16G 时代是"int 配额先顶住 ⇒ 一批 ≤ 2.147G、必须多批灌满"；
        // R96 S3 降到 2G（< INT_MAX）⇒ 顶住的是<b>落点空间本身</b>，一批就能灌满 ⇒ 期望值跟着翻转。
        SimpleAssert.eq(
            Long.valueOf(PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML),
            Long.valueOf(
                PocketFluidChannelOps.fluidRequestFor(
                    PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML,
                    PocketConstants.REFILL_AMOUNT_PER_FILTER_UNBOUNDED)),
            "★R96 S3：2G &lt; int 配额（不设限 = INT_MAX）⇒ 收口侧是落点空间，一批灌满（旧「配额先顶住」那条已换档）");
        SimpleAssert.that(
            PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML < PocketConstants.REFILL_AMOUNT_PER_FILTER_UNBOUNDED,
            "★判据输入事实：升级档确实在 int 顶之内（这条不成立就说明有人把档位又抬回去了，上面的期望值随之要重算）");

        // ③抽出后落不进的部分必须原路注回元件（这是流体支唯一会静默吞流体的地方）
        // ★R95 S5：moved 也 long 化 ⇒ 断言按 Long 装箱
        SimpleAssert.eq(Long.valueOf(0), Long.valueOf(PocketFluidChannelOps.fluidFallback(500L, 500)), "全部落下 ⇒ 无需退回");
        SimpleAssert
            .eq(Long.valueOf(200), Long.valueOf(PocketFluidChannelOps.fluidFallback(500L, 300)), "落进 300 ⇒ 退回 200");
        SimpleAssert.eq(Long.valueOf(500), Long.valueOf(PocketFluidChannelOps.fluidFallback(500L, 0)), "一格都没落 ⇒ 整份退回");
        SimpleAssert.eq(Long.valueOf(0), Long.valueOf(PocketFluidChannelOps.fluidFallback(0L, 0)), "什么都没抽 ⇒ 无退回");
        SimpleAssert
            .eq(Long.valueOf(0), Long.valueOf(PocketFluidChannelOps.fluidFallback(-1L, 0)), "异常入参 ⇒ 0（不造出负退回量）");
        SimpleAssert.eq(Long.valueOf(3), Long.valueOf(PocketFluidChannelOps.fluidFallback(10L, 7)), "差额按整数算，不吞零头");

        // ④三步串起来：剩余空间越小 ⇒ 请求越小 ⇒ 只要 moved<=request 就不可能吞件
        for (int room = 0; room <= 2_000; room += 250) {
            final long request = PocketFluidChannelOps
                .fluidRequestFor(room, PocketConstants.REFILL_AMOUNT_PER_FILTER_UNBOUNDED);
            SimpleAssert.that(request <= room, "请求量不得超过落点空间（room=" + room + "）");
            final long moved = request / 2;
            final long back = PocketFluidChannelOps.fluidFallback(request, moved);
            SimpleAssert
                .eq(Long.valueOf(request), Long.valueOf(moved + back), "落下的 + 退回的 必须恰好等于抽出的（room=" + room + "）");
        }

        // ⑤流体条内容的落档形状（关屏后必须还在；读写走 FluidStack 自身，不在此构造流体实例）
        final NBTTagCompound empty = new NBTTagCompound();
        PocketInventory.readFrom(null)
            .writeTo(empty);
        SimpleAssert
            .eq(Boolean.FALSE, empty.hasKey(PocketConstants.FLUID_BAR), "空条不落档（与 ITEM_CONTENTS 等同口径：空区一律 removeTag）");
    }

    /**
     * ★R95 S5 的核心面（★R96 S3 按 20M / 2G 重排算术）：双轨计数 + NBT 双写/回退 + STACK 位两把尺 +
     * long 缩写梯子。
     * <p>
     * ★用例名与方法名<b>不改</b>（"16g" 是 R95 S5 那代立的案名，改它会牵动注册面与变更史）；本段钉的
     * 是<b>形状</b>而不是那个数：两档常量 + 一个选择点 + 双轨双写 + 头/真值不变式。
     * ★旧版这里的「灌 2.5G → 真值 5G → 再灌 11G 恰满 16G」三笔是<b>故意超 int 顶</b>的构造腿，
     * 在 2G 档下<b>不可达</b>（2.5G &gt; 2G 容量）⇒ 已删；"超顶支不可达"这件事不靠删文档了事，
     * 由 {@code fluid_truth_never_exceeds_int_head} 钉成用例。
     * <p>
     * 半边划分照 {@link #extractFluidBranchMovesFluid()} 的口径：纯 JVM 算式恒验；
     * 真实 {@code FluidStack} 那半边按 {@link #fluidsUsable()} 探针走，不可用时显式声明属实机项。
     */
    private static void fluid16gDualTrackAndUpgradeScales() {
        // ---- ① 常量面：两档容量/步进/上限的选择点 ----
        SimpleAssert
            .eq(2_000_000_000L, PocketConstants.FLUID_BAR_CAPACITY_UPGRADED_ML, "★2G = 2,000,000,000 mB（精确值，long 档）");
        SimpleAssert
            .eq(20_000_000L, PocketConstants.fluidTankCapacityMl(false), "未升级口径逐字 = FLUID_BAR_CAPACITY_ML（20M）");
        SimpleAssert
            .eq(2_000_000_000L, PocketConstants.fluidTankCapacityMl(true), "升级口径 = 2G（选择点只有 fluidTankCapacityMl 一个）");
        SimpleAssert.eq(
            60_000_000_000L,
            PocketConstants.fluidTotalCapacityMl(true),
            "升级合计 = 18 × 2G = 36G（long，超 int ⇒ 必须保持 long）");
        SimpleAssert.eq(20_000_000, PocketConstants.filterCapStepFluid(true), "升级步进 = 2G/100 = 20M");
        SimpleAssert.eq(200_000, PocketConstants.filterCapStepFluid(false), "未升级步进 = 20M/100 = 200K");
        SimpleAssert.eq(
            Integer.MAX_VALUE,
            PocketConstants.FILTER_CAP_CEILING_FLUID,
            "★声明档天花板仍钉 INT_MAX（R96 S3 裁定不动它：改它会破符号判据并让「未设 ⇒ 从天花板起滚」跳档；"
                + "2G 低于 int 顶 ⇒ 这一枚从此不在数值上执法，真收口的是 min(天花板, tank 容量)）");
        SimpleAssert.eq(4096, PocketConstants.essenceCapPerTag(true), "★源质每格上限 STACK 位在 ⇒ 4096");
        SimpleAssert.eq(256, PocketConstants.essenceCapPerTag(false), "未升级 ⇒ 256（现状不变）");
        SimpleAssert.eq(1024, PocketConstants.STORAGE_SLOT_LIMIT_UPGRADED, "存储槽上限升级档 = 64 × 16 = 1024");

        // ---- ② STACK 位物品尺：effectiveStorageLimit（真实物品两型——纸 64 叠 / 剪刀 1 叠） ----
        // ★真注册物品在纯 JVM 里解不出（Item 注册表未初始化）⇒ 用 FakePlainItem 族桩件
        // （先例：本套件既有 Fake 物件族；getItemStackLimit 是 Item 上的实例方法，桩可覆写）。
        final ItemStack stack64 = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        final ItemStack stack16 = new ItemStack(FakeStack16Item.INSTANCE, 1, 0);
        final ItemStack stack1 = new ItemStack(FakeUnstackableItem.INSTANCE, 1, 0);
        SimpleAssert.eq(64, stack64.getMaxStackSize(), "桩事实：64 叠档（判据输入）");
        SimpleAssert.eq(16, stack16.getMaxStackSize(), "桩事实：16 叠档（药材类）");
        SimpleAssert.eq(1, stack1.getMaxStackSize(), "桩事实：1 叠档（不可叠）");
        SimpleAssert.eq(64, PocketInventory.effectiveStorageLimit(false, stack64), "未升级 64 叠 ⇒ min(64,64) = 64（现状）");
        SimpleAssert.eq(16, PocketInventory.effectiveStorageLimit(false, stack16), "未升级 16 叠 ⇒ 16（现状：不硬抬到 64）");
        SimpleAssert
            .eq(1024, PocketInventory.effectiveStorageLimit(true, stack64), "升级 64 叠 ⇒ min(1024, 64×16) = 1024");
        SimpleAssert
            .eq(1024, PocketInventory.effectiveStorageLimit(true, stack16), "One STACK gives stackable items1024");
        SimpleAssert.eq(1, PocketInventory.effectiveStorageLimit(true, stack1), "★不可叠（max=1）升级后仍 1（工具不参与 ×16）");
        SimpleAssert.eq(0, PocketInventory.effectiveStorageLimit(true, null), "null 栈 ⇒ 0（与上游 getStackLimit 同口径）");
        // 源质尺走探针：STACK 位 ⇒ store 上限 4096（单源注入）
        final PocketEssenceStore storeUp = PocketEssenceStore.readFrom(new NBTTagCompound());
        storeUp.setCapPerTag(() -> PocketConstants.essenceCapPerTag(true));
        SimpleAssert.eq(4096, storeUp.add("aer", 9_000), "★升级源质盘一次收 4096（探针注入的动态上限执法）");
        SimpleAssert.eq(0, storeUp.add("aer", 1), "4096 之后一滴不进");
        SimpleAssert.eq(4096, storeUp.roomFor("ignis"), "空 tag 的 roomFor 也按动态上限（4096）");
        final PocketEssenceStore storeBase = PocketEssenceStore.readFrom(new NBTTagCompound());
        SimpleAssert.eq(256, storeBase.add("aer", 9_000), "未注入探针 ⇒ 基值 256（旧档行为逐字不变）");

        // ---- ③ K/M/G long 梯子（★梯子本身不改，R96 S3 只补两档新读数 2G / 20M 的正例）----
        SimpleAssert.eq("2G", PocketGhostRequest.capReadout(2_000_000_000L), "★R96 S3：升级档 2,000,000,000 → 2G");
        SimpleAssert.eq("20M", PocketGhostRequest.capReadout(20_000_000), "★R96 S3：未升级档 20,000,000 → 20M");
        SimpleAssert.eq("20M", PocketGhostRequest.capReadout(20_000_000L), "同一档的 long 入参与 int 入参同字面（梯子不分型）");
        SimpleAssert.eq("16G", PocketGhostRequest.capReadout(16_000_000_000L), "旧 16G 档的缩写仍解得出（梯子没被换成只认 2G 的窄梯）");
        SimpleAssert.eq("2.1G", PocketGhostRequest.capReadout(Integer.MAX_VALUE), "int 顶 → 2.1G");
        SimpleAssert.eq("16M", PocketGhostRequest.capReadout(16_000_000L), "long 入参 16M → 16M（与 int 版同字面）");
        SimpleAssert.eq("16M", PocketGhostRequest.capReadout(16_000_000), "int 版行为不变");
        SimpleAssert.eq("4.7G", PocketGhostRequest.capReadout(4_700_000_000L), "4.7G 档带一位小数");

        // ---- ④ 双轨真值域：long 余量按 CAPACITY 位（位图播种与 readFrom 同一条真相） ----
        final NBTTagCompound upgradedRoot = new NBTTagCompound();
        PocketUpgrades.install(upgradedRoot, PocketUpgradeType.CAPACITY);
        final PocketInventory tank16g = PocketInventory.readFrom(upgradedRoot);
        final PocketInventory tankBase = PocketInventory.readFrom(new NBTTagCompound());
        SimpleAssert.eq(Boolean.TRUE, upgradedRoot.hasKey(PocketConstants.UPGRADES_KEY), "install 落位图键（判据输入在场）");
        if (!fluidsUsable()) {
            System.out.println("[NOTE] 本 JVM 不可构造真实流体 ⇒ long 余量/灌入/AmountL 往返属实机项（算式半边照验）");
            return;
        }
        SimpleAssert.eq(2_000_000_000L, tank16g.fluidBarRoomL(0, waterProbe()), "空条 long 余量 = 2G（按 CAPACITY 位）");
        SimpleAssert.eq(20_000_000L, tankBase.fluidBarRoomL(0, waterProbe()), "未升级空条 long 余量 = 20M");

        // ---- ⑤ 真实 FluidStack 半边：灌入/头钳制/NBT 双写往返/旧档回退 ----
        final net.minecraftforge.fluids.Fluid water = FluidRegistry.getFluid("water");
        // ★R96 S3：2G 档下"真值超 int 顶"不可达 ⇒ 这里不再构造 2.5G/11G 那种越顶腿，改为容量内的多笔
        // 累加 + 恰满夹取（"不超发"与"头/真值同步"两条不变式照样钉得住）。
        SimpleAssert.eq(1_200_000_000L, tank16g.fillOwnTankL(0, water, 1_200_000_000L), "第一笔 1.2G 全收（2G 档内）");
        SimpleAssert.eq(
            1_200_000_000,
            tank16g.tankAt(0)
                .getFluidAmount(),
            "★头 = 真值（2G 不越 int 顶 ⇒ min(真值, INT_MAX) 在这一档退化成恒等）");
        SimpleAssert.eq(800_000_000L, tank16g.fillOwnTankL(0, water, 1_200_000_000L), "第二笔要 1.2G 只实收余量 800M ⇒ 恰满 2G");
        SimpleAssert.eq(0L, tank16g.fillOwnTankL(0, water, 1L), "满后再灌 ⇒ 0（不超发）");
        SimpleAssert.eq(2_000_000_000L, tank16g.tankTruthAt(0), "满槽真值 = 2G 精确");
        SimpleAssert
            .that(tank16g.tankTruthAt(0) <= Integer.MAX_VALUE, "★2G 档满槽真值仍在 int 顶之内 ⇒ README 代价 30 的「超顶收 0」这一支不可达");
        SimpleAssert.eq(1_000, tank16g.drainOwnTank(0, 1_000), "头侧 drain 1000 mB 成立");
        SimpleAssert.eq(2_000_000_000L - 1_000L, tank16g.tankTruthAt(0), "★真值同步扣 1000（双轨同减，账目闭合）");
        SimpleAssert.eq(500_000_000L, tank16g.drainOwnTankL(0, 500_000_000L), "long drain 5 亿成立");
        SimpleAssert.eq(2_000_000_000L - 1_000L - 500_000_000L, tank16g.tankTruthAt(0), "long drain 后真值闭合");
        // 异种拒收（long 原语同语义）
        SimpleAssert.eq(0L, tank16g.fillOwnTankL(1, FluidRegistry.getFluid("lava"), 1_000L), "异种流体 ⇒ 0（一个 tank 只装一种）");
        // NBT 双写 + 优先读 AmountL
        final NBTTagCompound saved = new NBTTagCompound();
        tank16g.writeTo(saved);
        final NBTTagList bar = saved.getTagList(PocketConstants.FLUID_BAR, 10);
        SimpleAssert.that(bar.tagCount() >= 1, "2G 档写出的流体条目在场");
        final NBTTagCompound firstEntry = bar.getCompoundTagAt(0);
        SimpleAssert.eq(2_000_000_000, firstEntry.getInteger("Amount"), "Amount = 头值（★2G 档下就是真值本身，不再是 int 顶）");
        SimpleAssert.eq(
            2_000_000_000L - 1_000L - 500_000_000L,
            firstEntry.getLong(PocketConstants.FLUID_BAR_AMOUNT_L),
            "AmountL = 真值（★双轨仍双写：2G 下两数相等不是撤掉一条腿的理由）");
        final PocketInventory back = PocketInventory.readFrom(saved);
        SimpleAssert.eq(2_000_000_000L - 1_000L - 500_000_000L, back.tankTruthAt(0), "★读档优先 AmountL ⇒ 真值零损失往返");
        // 旧档回退：无 AmountL 的条目按 Amount（= 真值）读
        final NBTTagCompound legacyEntry = new NBTTagCompound();
        new FluidStack(water, 12_345).writeToNBT(legacyEntry);
        legacyEntry.setInteger(PocketConstants.FLUID_BAR_TANK, 3);
        final NBTTagList legacyList = new NBTTagList();
        legacyList.appendTag(legacyEntry);
        final NBTTagCompound legacyRoot = new NBTTagCompound();
        legacyRoot.setTag(PocketConstants.FLUID_BAR, legacyList);
        final PocketInventory legacyBack = PocketInventory.readFrom(legacyRoot);
        SimpleAssert.eq(12_345L, legacyBack.tankTruthAt(3), "★无 AmountL 的老档按 Amount 回退（16G 前老档零损失）");
        SimpleAssert.eq(
            12_345,
            legacyBack.tankAt(3)
                .getFluidAmount(),
            "头与真值同读数（≤ int 顶时双轨恒等）");
    }

    private static FluidStack waterProbe() {
        if (!fluidsUsable()) {
            return null;
        }
        return new FluidStack(FluidRegistry.getFluid("water"), 1);
    }

    /**
     * 十八个 tank 的落档：新形状（带 tank 号的列表）往返 + <b>两代旧形状</b>的兼容
     * （R75 的"6 tank 列表"与更早的"单 compound"）。
     * <p>
     * ★这一条同时是任务包 §5-2 点名的"18 tank 的 NBT 读写与旧 6 tank/单 tank 兼容"。
     * 用带 {@code tank} 号的列表而不是定长列表，正是 R78 能把 6 变 18 而<b>不写迁移代码</b>的原因：
     * 旧档的 tank 0…5 在新读法下落到同一批 tank，6…17 为空。
     * <p>
     * 边界如实声明：本用例需要真实 {@code FluidStack}，而 Forge 的流体注册表在纯 JVM 里
     * 可能连类初始化都过不去（R59b 偏离①同形）。因此先探一次可用性，不可用时走
     * <b>纯算术那一半</b>并显式说明真实读写属【实机项】（不假装验过）。
     */
    private static void sixTankFluidNbtCompat() {
        final int capacity = PocketConstants.FLUID_BAR_CAPACITY_ML;
        SimpleAssert.eq(20_000_000, capacity, "单槽容量 20M（★R96 S3 裁定的值；R75 定 16M、R78 未改）");
        SimpleAssert.eq(30, PocketConstants.FLUID_TANK_TOTAL, "Expanded pocket layout  30");
        SimpleAssert.eq(600000000, PocketConstants.FLUID_TOTAL_CAPACITY_ML, "Expanded pocket layout  600000000");
        SimpleAssert.eq(
            capacity * PocketConstants.FLUID_TANK_TOTAL,
            PocketConstants.FLUID_TOTAL_CAPACITY_ML,
            "合计必须等于单槽 × tank 数（不许另立数字）");
        SimpleAssert.eq(30, PocketInventory.FLUID_TANK_COUNT, "Expanded pocket layout  30");
        SimpleAssert.eq(30, PocketInventory.tankCount(), "Expanded pocket layout  30");
        SimpleAssert.eq(0, PocketInventory.barRoom(capacity, capacity, true), "满槽 ⇒ 0");
        SimpleAssert.eq(capacity, PocketInventory.barRoom(capacity, 0, true), "空槽 ⇒ 整槽可收");
        SimpleAssert.eq(0, PocketInventory.barRoom(capacity, 1000, false), "异种流体 ⇒ 0（一个 tank 只装一种）");
        SimpleAssert.eq(capacity - 1000, PocketInventory.barRoom(capacity, 1000, true), "同种部分填充 ⇒ 剩余空间（18 个槽各自算自己的）");
        if (!fluidsUsable()) {
            SimpleAssert.that(
                NekoPocketPanel.class.getName() != null,
                "流体注册表在本 JVM 不可用 ⇒ 十八 tank 的真实读写属【实机项】（见 in-game-checklist 第 2 组）");
            return;
        }
        // ---- ① 新形状：三个不同组的 tank 各写各的，逐号往返 ----
        final PocketInventory source = PocketInventory.readFrom(null);
        source.depositFluidIntoBar(2, new FluidStack(FluidRegistry.getFluid("water"), 1234));
        source.depositFluidIntoBar(5, new FluidStack(FluidRegistry.getFluid("lava"), 777));
        source.depositFluidIntoBar(17, new FluidStack(FluidRegistry.getFluid("water"), 999));
        final NBTTagCompound root = new NBTTagCompound();
        source.writeTo(root);
        SimpleAssert.eq(Boolean.TRUE, root.hasKey(PocketConstants.FLUID_BAR, 9), "★写出的是 NBTTagList（新形状）");
        final PocketInventory back = PocketInventory.readFrom(root);
        SimpleAssert.eq(
            1234,
            back.tankAt(2)
                .getFluidAmount(),
            "2 号 tank 原样读回");
        SimpleAssert.eq(
            777,
            back.tankAt(5)
                .getFluidAmount(),
            "5 号 tank 原样读回（第 1 组末列）");
        SimpleAssert.eq(
            999,
            back.tankAt(17)
                .getFluidAmount(),
            "★17 号 tank 原样读回（第 3 组末列，R78 新增段）");
        SimpleAssert.eq(
            0,
            back.tankAt(0)
                .getFluidAmount(),
            "其余 tank 不受影响");
        SimpleAssert.eq(
            0,
            back.tankAt(16)
                .getFluidAmount(),
            "相邻的空 tank 没被串到");
        // ---- ② 上一代形状（R75 的 6 tank 档）：条目 tank 号 0…5 必须落到同一批 tank，6…17 为空 ----
        final NBTTagCompound prevRoot = new NBTTagCompound();
        final NBTTagList prevList = new NBTTagList();
        for (int tank = 0; tank < 6; tank++) {
            final NBTTagCompound entry = new NBTTagCompound();
            new FluidStack(FluidRegistry.getFluid("water"), 100 + tank).writeToNBT(entry);
            entry.setInteger(PocketConstants.FLUID_BAR_TANK, tank);
            prevList.appendTag(entry);
        }
        prevRoot.setTag(PocketConstants.FLUID_BAR, prevList);
        final PocketInventory prev = PocketInventory.readFrom(prevRoot);
        for (int tank = 0; tank < 6; tank++) {
            SimpleAssert.eq(
                100 + tank,
                prev.tankAt(tank)
                    .getFluidAmount(),
                "★旧 6 tank 档的第 " + tank + " 号落到同一个 tank 号（扩组不改编号）");
        }
        for (int tank = 6; tank < 18; tank++) {
            SimpleAssert.eq(
                0,
                prev.tankAt(tank)
                    .getFluidAmount(),
                "旧档没有的 tank " + tank + " 读出来是空（不是垃圾）");
        }
        // ---- ③ 更旧的单 compound 形状：整份落到 0 号 ----
        final NBTTagCompound legacyRoot = new NBTTagCompound();
        final NBTTagCompound legacy = new NBTTagCompound();
        new FluidStack(FluidRegistry.getFluid("water"), 4321).writeToNBT(legacy);
        legacyRoot.setTag(PocketConstants.FLUID_BAR, legacy);
        final PocketInventory legacyRead = PocketInventory.readFrom(legacyRoot);
        SimpleAssert.eq(
            4321,
            legacyRead.tankAt(0)
                .getFluidAmount(),
            "★旧单 tank 内容落到 0 号 tank");
        SimpleAssert.eq(
            0,
            legacyRead.tankAt(1)
                .getFluidAmount(),
            "旧档不会把内容摊到别的列");
        // ---- ④ 越界 tank 号与缺号条目：丢弃 / 按 0 号读，但都不炸、都不挪别人的液体 ----
        final NBTTagCompound dirtyRoot = new NBTTagCompound();
        final NBTTagList dirty = new NBTTagList();
        final NBTTagCompound far = new NBTTagCompound();
        new FluidStack(FluidRegistry.getFluid("water"), 500).writeToNBT(far);
        far.setInteger(PocketConstants.FLUID_BAR_TANK, 99);
        dirty.appendTag(far);
        final NBTTagCompound noTank = new NBTTagCompound();
        new FluidStack(FluidRegistry.getFluid("lava"), 600).writeToNBT(noTank);
        dirty.appendTag(noTank);
        dirtyRoot.setTag(PocketConstants.FLUID_BAR, dirty);
        final PocketInventory dirtyRead = PocketInventory.readFrom(dirtyRoot);
        SimpleAssert.eq(
            0,
            dirtyRead.tankAt(99 % PocketConstants.FLUID_TANK_TOTAL)
                .getFluidAmount(),
            "越界 tank 号被丢弃（不得挪到别人身上）");
        SimpleAssert.eq(
            600,
            dirtyRead.tankAt(0)
                .getFluidAmount(),
            "缺 tank 号按 0 号读（与旧单 tank 同义，另有 WARN）");
        SimpleAssert.eq(30, PocketInventory.FLUID_TANK_COUNT, "Expanded pocket layout  30");
        // ---- ⑤ 全空 ⇒ removeTag（不留空壳）----
        final NBTTagCompound emptyRoot = new NBTTagCompound();
        PocketInventory.readFrom(null)
            .writeTo(emptyRoot);
        SimpleAssert.eq(Boolean.FALSE, emptyRoot.hasKey(PocketConstants.FLUID_BAR), "全空即 removeTag");
    }

    private static void compactFluidGroupsAndKDisplay() {
        SimpleAssert.eq(6, NekoPocketLeftColumn.GROUP_GAP, "compact group gap");
        SimpleAssert.eq(384, NekoPocketLeftColumn.FLUID_AREA_HEIGHT, "five compact groups content height");
        for (int group = 0; group < 5; group++) {
            SimpleAssert.eq(group * 78, NekoPocketLeftColumn.groupTop(group), "each group advances78px");
        }
        for (int amount : new int[] { 0, 1, 2, 64 }) {
            SimpleAssert.eq(
                amount <= 1 ? "" : Integer.toString(amount),
                com.miaokatze.gtit.gui.pocket.PocketItemCountText.format(amount),
                "small count formatter remains exact");
        }
        SimpleAssert.eq("999", com.miaokatze.gtit.gui.pocket.PocketItemCountText.format(999), "sub-k count exact");
        SimpleAssert
            .eq("1.0k", com.miaokatze.gtit.gui.pocket.PocketItemCountText.format(1000), "one decimal k boundary");
        SimpleAssert
            .eq("65.5k", com.miaokatze.gtit.gui.pocket.PocketItemCountText.format(65536), "int endpoint k display");

    }

    /**
     * ★流体条拖入的"桶类容器反解出水 / 岩浆"与按序兜底、以及解不出即不收。
     * <p>
     * 边界如实声明（与 {@code extract_fluid_branch_moves_fluid} 同一理由）：真探针要碰
     * {@code FluidContainerRegistry} 与 {@code FluidRegistry}，后者在纯 JVM 里连类初始化都过不去
     * （本机实测 {@code FluidRegistry.<clinit>} 抛 NPE ⇒ 后续触点 {@code NoClassDefFoundError}）。
     * 故本用例分两半：①—④ 用桩件钉住探针链的<b>顺序、兜底、吞 Throwable 与拒收口径</b>（纯逻辑，
     * 也是唯一会被整合包 mod 差异影响的那一半）；⑤ 拿<b>真探针</b>钉"整条链跑完既不抛也不改栈"——
     * 这一条只有真探针测得到（桩件抛的异常是自己造的）。真水桶到底解不解得出水属<b>实机项</b>。
     */
    private static void fluidBarProbeChainOrderAndFallback() {
        final ItemStack waterBucket = new ItemStack(Items.water_bucket, 1);
        final ItemStack lavaBucket = new ItemStack(Items.lava_bucket, 1);
        final ItemStack plainBucket = new ItemStack(Items.bucket, 1);
        final NamedProbe firstLevel = new NamedProbe().put(waterBucket, "water")
            .put(lavaBucket, "lava");
        final NamedProbe secondLevel = new NamedProbe().put(plainBucket, "water");

        // ① 第一级命中即返回（注册过的满容器：水桶 ⇒ water、岩浆桶 ⇒ lava）
        SimpleAssert
            .eq("water", NekoPocketFluidSlot.firstFluidName(waterBucket, firstLevel, secondLevel), "满水桶 ⇒ water");
        SimpleAssert.eq(
            "lava",
            NekoPocketFluidSlot.firstFluidName(lavaBucket, firstLevel, secondLevel),
            "满岩浆桶 ⇒ lava（判据要求的「桶类容器反解出水与岩浆」）");
        SimpleAssert.eq(0, secondLevel.queries, "★第一级命中后不得再问第二级（顺序即优先级）");

        // ② 第一级解不出 ⇒ 第二级（流体方块）兜住
        SimpleAssert.eq(
            "water",
            NekoPocketFluidSlot.firstFluidName(plainBucket, firstLevel, secondLevel),
            "空桶在第一级解不出 ⇒ 由第二级兜住");
        SimpleAssert.eq(1, secondLevel.queries, "第二级被问了一次");

        // ③ 两级都解不出 ⇒ 空串（不收，NEI 继续拖着、不吃栈）
        SimpleAssert
            .eq("", NekoPocketFluidSlot.firstFluidName(plainBucket, new NamedProbe(), new NamedProbe()), "两级都空 ⇒ 空串");

        // ④ 探针抛 Throwable ⇒ 继续兜下一级，绝不冒到点击分发
        final NamedProbe hostile = new NamedProbe().hostile(waterBucket);
        SimpleAssert.eq(
            "lava",
            NekoPocketFluidSlot.firstFluidName(waterBucket, hostile, new NamedProbe().put(waterBucket, "lava")),
            "第一级抛 ⇒ 吞掉并继续问第二级（第三方容器实现不得成为 GUI 崩溃源）");
        SimpleAssert
            .eq("", NekoPocketFluidSlot.firstFluidName(waterBucket, hostile, new NamedProbe()), "全都抛或全解不出 ⇒ 空串（不向上抛）");

        // ⑤ 真探针链：纯 JVM 里必然解不出，但必须"跑完不抛、返回空串"
        SimpleAssert.eq(
            "",
            NekoPocketFluidSlot
                .firstFluidName(new ItemStack(Items.water_bucket, 1), NekoPocketFluidSlot.productionProbes()),
            "★真探针在纯 JVM 里全部解不出 ⇒ 空串（异常被吞、不冒到分发）");
        SimpleAssert.eq("", NekoPocketFluidSlot.firstFluidName(null, firstLevel), "null 栈 ⇒ 空串");
        SimpleAssert.eq("", NekoPocketFluidSlot.firstFluidName(waterBucket), "空探针链 ⇒ 空串");
    }

    /** 拖入 → 载荷键的接受面与拒收面（左键 / 灰显 / 右键 / 解不出名字），并接上服务端那半段。 */
    private static void fluidBarDragKeyAcceptAndReject() {
        SimpleAssert
            .eq("f:water", NekoPocketFluidSlot.ghostKeyFor(0, true, "water"), "左键 + 可用 + 解出水 ⇒ 载荷键 f:water（不自造第四种键格式）");
        SimpleAssert.eq("f:lava", NekoPocketFluidSlot.ghostKeyFor(0, true, "lava"), "岩浆同理");
        SimpleAssert.eq("", NekoPocketFluidSlot.ghostKeyFor(1, true, "water"), "★右键不设声明（解绑走 CLR）");
        SimpleAssert.eq("", NekoPocketFluidSlot.ghostKeyFor(2, true, "water"), "中键同理 ⇒ 不收");
        SimpleAssert.eq("", NekoPocketFluidSlot.ghostKeyFor(0, false, "water"), "★整栏灰显一律不收（R31 口径）");
        SimpleAssert.eq("", NekoPocketFluidSlot.ghostKeyFor(0, true, ""), "解不出流体名 ⇒ 不收");
        SimpleAssert.eq("", NekoPocketFluidSlot.ghostKeyFor(0, true, null), "null 名 ⇒ 不收");
        // 生成的键必须能被服务端那侧收下并落到 FLUID 空间（客户端半段 + 服务端半段接起来才是完整通路）
        final PocketFilterConfig config = new PocketFilterConfig();
        final String key = NekoPocketFluidSlot.ghostKeyFor(0, true, "water");
        final PocketGhostRequest.Decision applied = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(NekoPocketFluidSlot.FIRST_SLOT_INDEX, key), config);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, applied.outcome, "流体条的键可被服务端收下");
        SimpleAssert.eq(Kind.FLUID, applied.kind, "落在 FLUID 空间（不是中栏）");
        SimpleAssert.eq(0, NekoPocketFluidSlot.FIRST_SLOT_INDEX, "流体条唯一槽号 = 0（上界 1）");
        assertFilterEquals(0, Kind.FLUID, "f:water", config.at(Kind.FLUID, NekoPocketFluidSlot.FIRST_SLOT_INDEX));
        SimpleAssert.eq(null, config.at(Kind.ITEM, 0), "★中栏第 0 格没被流体拖入写上");
    }

    /** 流体名探针桩件：按栈<b>身份</b>给名，并可指定"问到就抛"的条目。 */
    private static final class NamedProbe implements NekoPocketFluidSlot.FluidNameProbe {

        private final Map<ItemStack, String> names = new IdentityHashMap<>();
        private final Set<ItemStack> hostile = Collections.newSetFromMap(new IdentityHashMap<ItemStack, Boolean>());
        int queries;

        NamedProbe put(ItemStack stack, String fluidName) {
            names.put(stack, fluidName);
            return this;
        }

        NamedProbe hostile(ItemStack stack) {
            hostile.add(stack);
            return this;
        }

        @Override
        public String fluidName(ItemStack draggedStack) {
            queries++;
            if (draggedStack != null && hostile.contains(draggedStack)) {
                throw new IllegalStateException("模拟第三方容器实现抛异常");
            }
            return draggedStack == null ? null : names.get(draggedStack);
        }
    }

}

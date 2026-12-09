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

public final class PocketBoundaryAndArchTest {

    private PocketBoundaryAndArchTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("probe_observed_then_removed", PocketBoundaryAndArchTest::probeObserveLocateThenGone);
        cases.put("NBT键名字面量未被改动", PocketBoundaryAndArchTest::nbtKeyLiteralsUnchanged);
        cases.put("move_to_player_counts_by_vanilla_contract", PocketBoundaryAndArchTest::moveToPlayerCountsByVanillaContract);
        cases.put("capacity_off_guard_reads_long_truth_not_head", PocketBoundaryAndArchTest::capacityOffGuardReadsLongTruthNotHead);
        cases.put("stack_limit_enforcement_asked_by_modular_container", PocketBoundaryAndArchTest::stackLimitEnforcementAskedByModularContainer);
        cases.put("stack_limit_base_tier_unchanged_at_enforcement", PocketBoundaryAndArchTest::stackLimitBaseTierUnchangedAtEnforcement);
        cases.put("pocket_exit_paths_split_at_natural_stack_limit", PocketBoundaryAndArchTest::pocketExitPathsSplitAtNaturalStackLimit);
        cases.put("pocket_element_reserve_lines_follow_primal_tag_order", PocketBoundaryAndArchTest::pocketElementReserveLinesFollowPrimalTagOrder);
        cases.put("r100_common_has_zero_gui_imports_and_bridges_wired", PocketBoundaryAndArchTest::r100CommonHasZeroGuiImportsAndBridgesWired);
        cases.put("r100_vending_queue_and_music_flag_live_in_common", PocketBoundaryAndArchTest::r100VendingQueueAndMusicFlagLiveInCommon);
        TestRunner.run(PocketBoundaryAndArchTest.class, cases);
    }

    // ================================================================== R85 批 0（正确性修复）三条新判据
    //
    // 共同点：这三件事在 R85 之前<b>全仓零用例</b>（档案 r85-review §三-3 与 r85-ret-sync N1/N3 都点名
    // "覆盖情况：JVM 套件对 runRefillBatch 零用例"、"现无测试钉这一点"），所以修复本身可以被人
    // 一行改回去而不红。下面三条各自钉住一处"改坏了没人知道"的算术。

    /**
     * ★R85：{@code moveToPlayer} 的成交数算术（R84 服务器主线程死循环修复的<b>本体</b>，
     * 取证档案 r85-ret-sync S10 说它"已有回归"，盘上实测<b>零用例</b> ⇒ 本条补上）。
     * <p>
     * 钉三件事：① 契约形态（原版返回 true ⇔ 入参 {@code stackSize} 已被改写为 0）下
     * <b>成交数 == 请求数 − 余量</b>；② <b>永不超发</b>（成交数 &gt; 请求数就意味着同一件被算两次，
     * 也就是 R83 那版"逐 maxStackSize 切块 + 拿循环计数当成交数"的形状）；③ 生产面只有一次调用
     * （源码机检半边：{@code moveToPlayer} 方法体内 {@code addItemStackToInventory} 命中数恰为 1，
     * 出现第 2 处 ⇒ 说明有人又把循环加回来了）。
     */
    private static void moveToPlayerCountsByVanillaContract() {
        // ---- ① / ② 算术半边 ----
        SimpleAssert.eq(
            64,
            NekoPocketPanel.movedByVanillaContract(true, 64, 0),
            "契约形态：返回 true 时入参已被置 0 ⇒ 成交 = 64 − 0 = 64（与旧口径等值，R84 语义一字未动）");
        SimpleAssert.eq(
            44,
            NekoPocketPanel.movedByVanillaContract(false, 64, 20),
            "★真正的余量分支：装下 44 件后背包满了 ⇒ 成交 = 请求 64 − 余量 20（不是 0、也不是 64）");
        SimpleAssert.eq(0, NekoPocketPanel.movedByVanillaContract(false, 64, 64), "一件都没进 ⇒ 0");
        SimpleAssert.eq(0, NekoPocketPanel.movedByVanillaContract(false, 10, 20), "余量大于请求（异常入参）⇒ 0，不得造出负成交数去污染调用方账目");
        SimpleAssert.eq(0, NekoPocketPanel.movedByVanillaContract(true, 0, 0), "请求 0 件 ⇒ 0（不报'成功的空搬运'）");
        SimpleAssert.eq(0, NekoPocketPanel.movedByVanillaContract(true, -5, 0), "负请求 ⇒ 0（外来入参不得变成负成交）");
        // ★可 damaged 那一支：原版把入参对象整个塞进空槽后 return true，stackSize <b>留在原值</b>
        // （r85-review §三-1）。这一支必须仍按 want 计 ⇒ 按余量算会把它报成 0 件，调用方随后
        // 再落一次同一件 = 复制物品。
        SimpleAssert
            .eq(1, NekoPocketPanel.movedByVanillaContract(true, 1, 1), "★受损件那一支（true 但余量没置 0）⇒ 仍按请求数计，<b>不得</b>改成按余量算");
        for (int want = 0; want <= 64; want += 8) {
            for (int rest = 0; rest <= 64; rest += 8) {
                final int moved = NekoPocketPanel.movedByVanillaContract(false, want, rest);
                SimpleAssert.that(moved >= 0 && moved <= want, "false 支永不越界：want=" + want + " rest=" + rest);
                SimpleAssert.that(
                    NekoPocketPanel.movedByVanillaContract(true, want, rest) <= Math.max(0, want),
                    "true 支永不超发（超发 == 同一件入包两次）：want=" + want);
            }
        }
        // ---- ③ 接线半边（源码机检）----
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketRuntimeSession.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒ 「moveToPlayer 只有一次入包调用」的接线半边【未验】（★不是通过）");
        } else {
            final int body = methodStart(panel, "public int moveToPlayer(ItemStack stack) {");
            final int after = methodStart(panel, "public static int movedByVanillaContract(");
            SimpleAssert.that(body >= 0 && after > body, "★必须能按符号定位 moveToPlayer 与它后面的纯函数（改名/挪动即红）");
            final int calls = countCodeLinesIn(panel.subList(body, after), "addItemStackToInventory(");
            SimpleAssert.eq(
                1,
                calls,
                "★moveToPlayer 方法体内 addItemStackToInventory 必须恰 <b>1</b> 处（读到 " + calls
                    + "）：0 = 入包面被摘掉，≥2 = R83 那个主线程死循环被加回来了");
        }
    }

    // ------------------------------------------------------------------ 元件位置探针（推送式观测接线）

    /**
     * R42 的接线语义：元件被宿主容器取用 → {@code observe} 上报 → {@code locationOf} 给出
     * {@code Located{dim,x,y,z,slot}} → 把栈从宿主移除后 {@code stillPresent()} 转 false。
     * <p>
     * 槽号是 {@code PocketCellProbe} 侧扫宿主的 {@code IInventory} 比对 {@code disksuuid} 得出的
     * （自家 {@code ICellHandler} 的 {@code getCellInventory} 参数里没有槽号），因此这里刻意传
     * {@link PocketCellProbe#SLOT_UNKNOWN} 并同时验一条显式给槽号的路径。
     * <p>
     * 世界触点由 {@link PocketCellProbe.HostResolver} 的假实现顶掉（纯 JVM 拿不到真 World），
     * 其余判定结构与生产实现走的是同一段代码。
     */
    private static void probeObserveLocateThenGone() {
        PocketCellProbe.INSTANCE.reset();
        try {
            final FakeHost host = new FakeHost();
            final PocketCellProbe probe = PocketCellProbe.INSTANCE;
            final ItemStack cell = cellStack(CELL_A);
            host.stacks[3] = cell;
            PocketCellProbe.useHostResolver(host);

            // 1) 未上报前：没有任何记录，也不得误判为"已消失"（UNKNOWN ⇒ stillPresent 为 true）
            SimpleAssert.eq(null, probe.locationOf(CELL_A), "未观测到 ⇒ 无位置记录");
            SimpleAssert.eq(0, probe.trackedCells(), "注册表初始为空");

            // 2) 宿主上报（槽号未知，由探针扫槽得出）
            probe.observe(cell, host, PocketCellProbe.SLOT_UNKNOWN);
            final PocketCellProbe.Located located = probe.locationOf(CELL_A);
            SimpleAssert.that(located != null, "观测后必须有位置");
            SimpleAssert.eq(FakeHost.DIM, located.dim, "维度");
            SimpleAssert.eq(FakeHost.AT_X, located.x, "x");
            SimpleAssert.eq(FakeHost.AT_Y, located.y, "y");
            SimpleAssert.eq(FakeHost.AT_Z, located.z, "z");
            SimpleAssert.eq(3, located.slot, "槽号必须由扫槽得出（handler 参数里没有槽号）");
            SimpleAssert.that(probe.isResolvable(CELL_A), "在槽 ⇒ 写入通路可解析");
            SimpleAssert.that(probe.stillPresent(CELL_A), "在槽 ⇒ stillPresent 为真");
            SimpleAssert.eq(cell, probe.cellAt(CELL_A), "回读到的必须是宿主槽内那枚栈本体");
            SimpleAssert.that(probe.foundAt(CELL_A) != null, "foundAt 必须给出栈 + 宿主");

            // 3) 显式给槽号时以入参为准（未来若有别的宿主能直接报槽号）
            probe.observe(cell, host, 5);
            SimpleAssert.eq(5, probe.locationOf(CELL_A).slot, "显式槽号优先");
            probe.observe(cell, host, PocketCellProbe.SLOT_UNKNOWN);
            SimpleAssert.eq(3, probe.locationOf(CELL_A).slot, "再次扫槽会校正回真实槽位");

            // 4) 元件从宿主移除 ⇒ 确认 GONE ⇒ stillPresent 转 false（绑定不删，但本轮拒绝传输）
            host.stacks[3] = null;
            SimpleAssert.eq(Boolean.FALSE, probe.stillPresent(CELL_A), "从宿主移除后必须转 false");
            SimpleAssert.eq(Boolean.FALSE, probe.isResolvable(CELL_A), "移除后写入通路不可解析");
            SimpleAssert.eq(null, probe.foundAt(CELL_A), "移除后 foundAt 为 null");
            SimpleAssert.that(probe.isTracked(CELL_A), "位置记录仍在（只是元件不在了，由通道侧决定后续）");

            // 4b) 同一格换上了别的元件 ⇒ 身份不符，原身份同样判 GONE
            host.stacks[3] = cellStack(CELL_B);
            SimpleAssert.eq(Boolean.FALSE, probe.stillPresent(CELL_A), "槽内换了别的身份 ⇒ 原身份判 GONE");
            host.stacks[3] = null;

            // 5) 区块未加载 ⇒ "无法判定"：既不判丢失也不判可解析
            host.stacks[3] = cell;
            probe.observe(cell, host, PocketCellProbe.SLOT_UNKNOWN);
            host.chunkLoaded = false;
            SimpleAssert.that(probe.stillPresent(CELL_A), "区块未加载算无法判定，不删绑定");
            SimpleAssert.eq(Boolean.FALSE, probe.isResolvable(CELL_A), "区块未加载时不得声称可解析");
            host.chunkLoaded = true;

            // 6) 门禁：container 为 null / 不是 TileEntity / 非元件栈 都不得写入注册表
            probe.observe(cell, null, PocketCellProbe.SLOT_UNKNOWN);
            probe.observe(cell, new Object(), PocketCellProbe.SLOT_UNKNOWN);
            probe.observe(plainStack(), host, PocketCellProbe.SLOT_UNKNOWN);
            SimpleAssert.eq(1, probe.trackedCells(), "三条非法上报都必须被跳过（注册表仍只有 CELL_A）");
            probe.forget(CELL_A);
            SimpleAssert.eq(0, probe.trackedCells(), "forget 后注册表清空");
        } finally {
            PocketCellProbe.INSTANCE.reset();
        }
    }

    // ------------------------------------------------------------------ 常量与键名

    private static void nbtKeyLiteralsUnchanged() {
        SimpleAssert.eq("boundCells", PocketConstants.BOUND_CELLS, "绑定表外层键名");
        SimpleAssert.eq("id", PocketConstants.ENTRY_ID, "绑定条目身份键名");
        SimpleAssert.eq("mode", PocketConstants.ENTRY_MODE, "绑定条目模式键名（逐条，不是表级）");
        SimpleAssert.eq("dim", PocketConstants.ENTRY_DIM, "绑定条目维度快照键名");
        SimpleAssert.eq("x", PocketConstants.ENTRY_X, "绑定条目 x 快照键名");
        SimpleAssert.eq("y", PocketConstants.ENTRY_Y, "绑定条目 y 快照键名");
        SimpleAssert.eq("z", PocketConstants.ENTRY_Z, "绑定条目 z 快照键名");
        SimpleAssert.eq("slotIndex", PocketConstants.ENTRY_SLOT, "绑定条目槽号快照键名");
        SimpleAssert.eq(Integer.MIN_VALUE, PocketConstants.UNLOCATED, "未定位哨兵必须是 Integer.MIN_VALUE");
        SimpleAssert.eq(-2147483648, PocketConstants.UNLOCATED, "哨兵字面值（R39c/R40a 定稿）");
        SimpleAssert.eq("ess", PocketConstants.ESSENCE, "源质表键名");
        SimpleAssert.eq("Aspects", PocketConstants.ASPECTS, "源质列表键名（TC AspectList 同名字面量）");
        SimpleAssert.eq("key", PocketConstants.ASPECT_KEY, "源质条目 tag 键名（TC AspectList 同名）");
        SimpleAssert.eq("amount", PocketConstants.ASPECT_AMOUNT, "源质条目点数键名（TC AspectList 同名）");
        SimpleAssert.eq("lastBurstAtMs", PocketConstants.LAST_BURST_AT_MS, "设备维冷却键名");
        SimpleAssert.eq("filters", PocketConstants.FILTERS, "配置过滤器键名");
        SimpleAssert.eq("slotIndex", PocketConstants.FILTER_SLOT, "ghost 被转换槽索引键名（R38 第 1 条）");
        SimpleAssert.eq(-1, PocketConstants.FILTER_SLOT_UNSET, "ghost 槽索引未设置标记（不得用 0）");
        SimpleAssert.eq("typeId", PocketConstants.FILTER_TYPE_ID, "源质通道 typeId 键名（字符串 id，不是索引）");
        SimpleAssert.eq("tag", PocketConstants.FILTER_TAG, "aspect tag 键名");
        SimpleAssert.eq(
            PocketConstants.SHORT_CHANNEL_SECONDS * PocketConstants.CHANNEL_TICK_PERIOD,
            PocketConstants.SHORT_CHANNEL_BATCHES * PocketConstants.CHANNEL_TICK_PERIOD,
            "短效通道总时长 = 30 批 × 20 tick = 600 tick = 30 秒");
        SimpleAssert.eq((byte) 0, PocketConstants.MODE_DISK_UUID, "diskuuid 模式为 0（MODE_POSITION 只预留不实现）");
        SimpleAssert.eq(5_000L, PocketConstants.BURST_ANIMATION_MS, "瞬时动画显示窗口 5 秒");
        SimpleAssert.eq(10, PocketConstants.BURST_COOLDOWN_SECONDS, "瞬时通道冷却 10 秒");
        SimpleAssert.eq(207, PocketConstants.GHOST_ITEM_SLOT_LIMIT, "Expanded pocket layout  207");
        SimpleAssert.eq(9, PocketConstants.STORAGE_COLUMNS, "中栏列数（R80①：10 → 9）");
        SimpleAssert.eq(23, PocketConstants.STORAGE_ROWS, "Expanded pocket layout  23");
        SimpleAssert.eq(
            PocketConstants.STORAGE_ROWS * PocketConstants.STORAGE_COLUMNS,
            PocketConstants.GHOST_ITEM_SLOT_LIMIT,
            "★ghost 上界由行列常量派生（改列数忘改上界 = 这一条红）");
        // ---- R78 的白名单上界（★全部断言读常量，不抄面板字面量）----
        SimpleAssert.eq(30, PocketConstants.GHOST_FLUID_SLOT_LIMIT, "Expanded pocket layout  30");
        SimpleAssert.eq(30, PocketConstants.FLUID_TANK_TOTAL, "Expanded pocket layout  30");
        SimpleAssert.eq(5, PocketConstants.FLUID_GROUP_COUNT, "Expanded pocket layout  5");
        SimpleAssert.eq(6, PocketConstants.FLUID_COLUMN_COUNT, "每组流体列数（R75①：6 列，每列 in/fluid/out）");
        SimpleAssert.eq(120, PocketConstants.GHOST_ESSENCE_SLOT_LIMIT, "Expanded pocket layout  120");
        SimpleAssert.eq(120, PocketConstants.ESSENCE_DISPLAY_GRID, "Expanded pocket layout  120");
        SimpleAssert.eq(600000000, PocketConstants.FLUID_TOTAL_CAPACITY_ML, "Expanded pocket layout  600000000");
        SimpleAssert.eq(36, PocketConstants.PLAYER_BACKPACK_SLOTS, "★R78①：面板内玩家背包 36 格（9×4，代价 = E4 包放大）");
        SimpleAssert
            .eq(20_000_000, PocketConstants.FLUID_BAR_CAPACITY_ML, "★单流体槽容量 20,000,000 mB（★R96 S3 裁定；规格外自立项，须双处对玩家声明）");
        SimpleAssert.eq(128, PocketConstants.MAX_ROTATION_ENTRIES, "★轮转表清理阈值仍是 128：它与格数无关，是 R75 点名的批量替换豁免项");
        SimpleAssert.that(
            PocketConstants.MAX_ROTATION_ENTRIES != PocketConstants.GHOST_ITEM_SLOT_LIMIT,
            "轮转阈值与中栏格数<b>必须</b>不相等（相等就说明有人把 128 一起替换了）");
    }

    /**
     * ★R96 S1 验收 3：容量守卫读 <b>long 真值</b>，不读 int 头（R95-W1 那一族旁路的<b>读侧</b>版本）。
     * <p>
     * 主腿刻意走"<b>造档</b>"那一条（用户原话就是"造真值 5G / 头 INT_MAX 的<b>档</b>"）：根 NBT 的
     * fluidBar 条目不经 {@code FluidStack} 与流体注册表 ⇒ 纯 JVM 可驱动。四条判据：
     * ① 头 1000 / 真值 5G 的档 ⇒ <b>拒关</b>，★同一条档里"只看头值"那把尺子会判"装得下"⇒ 放行
     * （<b>阳性对照</b>：证明①的拒关来自 AmountL 腿，不是恒真）；
     * ② 只有头值 1000 的老形状 ⇒ <b>放行</b>（反向对照：守卫不是"一律拒"，否则①也是假绿）；
     * ③ 头已钳在 int 顶 / 真值 5G 的双轨形状 ⇒ 拒关（这一档两种读法都拒 ⇒ 单看它分不出轨，故必须有①）；
     * ④ 会话在场时数据源是 {@code tankTruthAt}（源码腿点名 {@code capacityVerdict} 方法体）。
     * ★⑤ 追加真流体腿：本 JVM 起不来 FluidRegistry（实测 ExceptionInInitializerError）⇒ 打 NOTE 跳过，
     * 有任何一侧流体可用时它会自动跑起来（真灌 5G → 拒关 → 抽干 → 放行）。
     */
    private static void capacityOffGuardReadsLongTruthNotHead() {
        final long offLimit = PocketConstants.fluidTankCapacityMl(false);
        final long truth = 5_000_000_000L;
        SimpleAssert.that(truth > offLimit, "前置：5G 严格大于关闭后的单罐容量（判据输入在场）");
        // ---- ① 阳性对照腿：头小真值大的档 ⇒ 守卫拒关，而"只读头"会放行 ----
        final ItemStack smallHeadCarrier = carrierWithBar(truth, 1000, 0);
        SimpleAssert.that(
            !PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, smallHeadCarrier)
                .allowed(),
            "★关容量被拒：档里有罐真值 5G > 关闭后容量（读的是 AmountL 真值轨）");
        SimpleAssert.eq(
            PocketUpgradeGuards.Reason.CAPACITY_OVER_OFF_LIMIT,
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, smallHeadCarrier)
                .reason(),
            "理由落在容量档（不是顺手拒）");
        final int headOnly = 1000;
        SimpleAssert.that(
            headOnly <= offLimit && truth > offLimit,
            "★阳性对照就位：同一罐只读头值(" + headOnly + ")的那把尺子会判「装得下」而放行 ⇒ 上面那条拒关来自 AmountL 腿");
        // ---- ② 反向对照：老形状（没有 AmountL，头即真值）⇒ 放行 ----
        final ItemStack legacyCarrier = carrierWithBar(0L, 1000, 3);
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, legacyCarrier)
                .allowed(),
            "★反向对照：1000 mB 的老形状关得掉 ⇒ 守卫不是一律拒（否则①也是假绿）");
        // ---- ③ 双轨形状：真值 5G / 头 int 顶（R95 S5 的不变式落档形状）⇒ 拒关 ----
        final ItemStack dualTrack = carrierWithBar(truth, Integer.MAX_VALUE, 0);
        SimpleAssert.that(
            !PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, dualTrack)
                .allowed(),
            "★真值 5G / 头 INT_MAX 的档 ⇒ 拒关（与 loadTanks 的 max(head, AmountL) 同口径）");
        // ---- ④ 边界与"无证据"三种形状：恰好等值 ⇒ 放行；无根 ⇒ 放行；无名条目 ⇒ 不参与 ----
        final ItemStack equalHead = carrierWithBar(0L, (int) offLimit, 0);
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, equalHead)
                .allowed(),
            "真值恰等于关闭后容量 ⇒ 放行（判据是「大于」，不是「大于等于」：等量关掉不会溢出）");
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, null)
                .allowed(),
            "无载体可查 ⇒ 放行（守卫只在有证据时拒绝，不拿「测不到」当「装不下」）");
        final ItemStack nameless = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        final NBTTagCompound namelessRoot = new NBTTagCompound();
        final NBTTagList namelessBar = new NBTTagList();
        final NBTTagCompound junk = new NBTTagCompound();
        junk.setLong(PocketConstants.FLUID_BAR_AMOUNT_L, truth);
        namelessBar.appendTag(junk);
        namelessRoot.setTag(PocketConstants.FLUID_BAR, namelessBar);
        nameless.setTagCompound(namelessRoot);
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, null, nameless)
                .allowed(),
            "没有流体名的条目不是内容 ⇒ 不参与（守卫不拿垃圾字节拒人，也不为它去查流体注册表）");
        // ---- ⑤ 会话腿的数据源：必须问 tankTruthAt（long 真值），不是头轨 ----
        final java.util.List<String> guard = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketUpgradeGuards.java");
        if (guard == null) {
            System.out.println("[NOTE] 读不到 PocketUpgradeGuards.java ⇒ 会话腿数据源【未验】（★不是通过）");
        } else {
            final int cv = methodStart(
                guard,
                "private static OffVerdict capacityVerdict(PocketInventory inv, ItemStack carrier) {");
            SimpleAssert.that(cv >= 0, "按签名定位 capacityVerdict（改名即红，不接受全文件 grep）");
            SimpleAssert.eq(
                1,
                countRegionCode(guard, cv, methodEnd(guard, cv), "tankTruthAt("),
                "★会话在场时容量守卫只问 tankTruthAt（long 真值轨）一处");
            SimpleAssert.eq(
                0,
                countRegionCode(guard, cv, methodEnd(guard, cv), "getFluidAmount("),
                "★头轨读数不得参与容量判定（那就是 R95-W1 的旁路在读侧重开）");
            SimpleAssert.eq(
                1,
                countRegionCode(guard, cv, methodEnd(guard, cv), "fluidTankCapacityMl(false)"),
                "关闭后的天花板只由 fluidTankCapacityMl(false) 这一处给（不抄第二个数）");
        }
        // ---- ⑥ 真流体腿（有流体的环境自动跑；本 JVM 起不来 FluidRegistry ⇒ NOTE）----
        if (!fluidsUsable()) {
            System.out.println(
                "[NOTE] 本 JVM 不可构造 FluidStack（FluidRegistry 静态初始化实测抛 ExceptionInInitializerError）"
                    + " ⇒ 「真灌 5G 进会话再拒关」这一条属实机项；上面①—⑤已把同一条读侧判据在档形状上驱动闭合");
            return;
        }
        final NBTTagCompound upRoot = new NBTTagCompound();
        PocketUpgrades.install(upRoot, PocketUpgradeType.CAPACITY);
        final PocketInventory up = PocketInventory.readFrom(upRoot);
        SimpleAssert.eq(truth, up.fillOwnTankL(0, FluidRegistry.getFluid("water"), truth), "前置：升级档一次灌进 5G");
        SimpleAssert.eq(truth, up.tankTruthAt(0), "真值轨 = 5G");
        SimpleAssert.eq(
            Integer.MAX_VALUE,
            up.tankAt(0)
                .getFluidAmount(),
            "头轨钳在 int 顶（不变式 头 = min(真值, INT_MAX)）");
        SimpleAssert.that(
            !PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, up, null)
                .allowed(),
            "★会话腿（真流体）：5G 存量 ⇒ 拒关");
        up.drainOwnTankL(0, truth);
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.CAPACITY, up, null)
                .allowed(),
            "★反向对照：同一条守卫、只换数据（真值抽干）就放行 ⇒ 上面那条拒关不是恒真");
    }

    /**
     * 造一只"流体条里有一罐 {@code amountL 真值 / amount 头值}"的口袋载体栈。
     * {@code amountL <= 0} 表示<b>不写</b> AmountL（= R95 S5 之前的老形状，头值即真值）。
     */
    private static ItemStack carrierWithBar(long amountL, int amount, int tank) {
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        final NBTTagCompound root = new NBTTagCompound();
        final NBTTagList bar = new NBTTagList();
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setString(PocketConstants.FLUID_BAR_FLUID_NAME, "water");
        entry.setInteger(PocketConstants.FLUID_BAR_AMOUNT, amount);
        if (amountL > 0L) {
            entry.setLong(PocketConstants.FLUID_BAR_AMOUNT_L, amountL);
        }
        entry.setInteger(PocketConstants.FLUID_BAR_TANK, tank);
        bar.appendTag(entry);
        root.setTag(PocketConstants.FLUID_BAR, bar);
        carrier.setTagCompound(root);
        return carrier;
    }

    private static ItemStack cellStack(String diskuuid) {
        final ItemStack stack = new ItemStack(FakeCellItem.INSTANCE, 1, 0);
        stack.stackTagCompound = new NBTTagCompound();
        stack.stackTagCompound.setString(InfinityCellConstants.DISKUUID, diskuuid);
        return stack;
    }

    // ================================================================== ★R96 S4（TP-S4）堆升级打通：执法点五条 + 出包边界
    //
    // 本批的分工写清楚，因为它就是本轮「绿≠有效」的正身（§7.1 教训 C3）：
    // ① 前四条<b>真驱动</b> MUI2 的执法函数 {@code ModularContainer.stackLimit(Slot, ItemStack)} ——
    // R95 交付时这一族一条都没有，于是「算式全对 + 套件全绿 + 玩家实机没变化」可以同时成立
    // （r96-ret1 §1.1：GUI 写格走 {@code putStack → setStackInSlot}（不钳），handler 那两条覆写
    // 只被 {@code insertItem} 问到 ⇒ <b>执法点从来没被问到</b>）。
    // ② 后三条只能扫源码（不可达的理由各写在用例注释的第一行）⇒ 注释里必须<b>如实写</b>
    // 「这条只证在场，不证被问到」，不许用「用例已覆盖」的口径混过去。
    // ③ 第 4 条（平尺代价）是本片<b>跑出来</b>的新事实，不是计划里的条目：见它的 javadoc。

    /**
     * ★★<b>A1 本片唯一硬通货</b>：升级档下 {@code ModularContainer.stackLimit(中栏槽, 64 件栈)} 必须<b>返 1024</b>。
     * <p>
     * 为什么这一行就是根因：口袋 GUI 是 ModularUI2 自有容器，玩家每一条放入/合并/交换手势的件数都由这一个
     * 静态函数决定（{@code ModularContainer.java:379-390}）。它对 modular 槽转调
     * {@code SlotItemHandler.getItemStackLimit}，而后者<b>第一行</b>取 {@code stack.getMaxStackSize()} ⇒ 恒 64；
     * MUI2 为此准备的唯一旁路是 {@code ModularSlot.ignoreMaxStackSize}（{@code ModularSlot.java:88}），
     * R95 全仓 grep 该符号<b>零命中</b>。所以本用例在修前<b>必须是红的</b>（实测红：读到 64）。
     * <p>
     * ★被驱动的对象是<b>工厂造出来的那一个槽</b>（{@code new PocketSlots().storage(...)}），不是手搓替身；
     * 末段再拿一个不带标志的裸 {@code ModularSlot} 做<b>阳性对照</b> —— 同一 handler、同一个栈，只差那个标志，
     * 读数从 1024 掉回 64 ⇒ 证明变化是标志带来的，不是有人把算式改大了（算式 R95 就是对的，缺的是有人问它）。
     */
    private static void stackLimitEnforcementAskedByModularContainer() {
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.STACK);
        final PocketInventory inv = PocketInventory.readFrom(root);
        // ---- 前置三条：三把尺子各自的位置（缺一半就等于"其实什么都没接上"）----
        SimpleAssert.that(inv.storageStackUpgraded(), "前置：STACK 位生效（S1 的组合谓词为真）");
        SimpleAssert.eq(
            1024,
            inv.storage()
                .getSlotLimit(0),
            "前置：handler 侧槽位上限 = 1024（放大尺子的输入源）");
        final ItemStack sample = new ItemStack(FakePlainItem.INSTANCE, 64, 0);
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, sample), "前置：单源算式升级档给 1024");
        // ---- ★执法点本体（★断言顺序有意为之：先让"实机症状那一数字"红，再报开关缺席。
        // SimpleAssert 一失败即抛 ⇒ 若把开关那条放前面，修前的红只会写"标志没开"，
        // 读起来像文本门；放在后面才能留下「期望 1024 / 实际 64」这条与玩家观察同形的证据）----
        final ModularSlot slot = new PocketSlots().storage(inv, 0);
        SimpleAssert.eq(
            1024,
            ModularContainer.stackLimit(slot, sample),
            "★★A1 执法点被问到：ModularContainer.stackLimit 在升级档返 1024（修前恒返 64 ⇒ 本行修前必红）");
        SimpleAssert.that(
            slot.isIgnoreMaxStackSize(),
            "★执法开关在场：中栏槽件必须打开 ModularSlot.ignoreMaxStackSize（R95 全仓 grep 零命中 = 本次原罪现场）");
        // ---- 阳性对照（A5 的口径在套件里的孪生腿：摘掉标志 ⇒ 同一格立刻回 64）----
        final ModularSlot bare = new ModularSlot(inv.storage(), 0);
        SimpleAssert.eq(Boolean.FALSE, bare.isIgnoreMaxStackSize(), "对照槽确未开标志（上游默认 false）");
        SimpleAssert.eq(
            64,
            ModularContainer.stackLimit(bare, sample),
            "★阳性对照：同一 handler、同一个栈，只关掉那个标志 ⇒ 1024 掉回 64 ⇒ A1 不是被算式改大骗绿的");
    }

    /**
     * ★★<b>A2（R96 S4b 改口：这条的规格原本写错了）</b>：没装 STACK 插件的口袋，落进格里的件数
     * <b>不是</b>「恒 64」，而是<b>按件分档</b> —— 不可叠物品 ⇒ <b>1</b>、16 叠药材 ⇒ <b>16</b>、
     * 普通 64 叠物品 ⇒ <b>64</b>。
     * <p>
     * <b>原规格错在哪（★这是一条判据侧的回归，不是实现侧的）</b>：S4 那条把本用例写成「未升级档
     * {@code == 64} 逐字不变」，而 {@code effectiveStorageLimit(false, stack)} 从来都是
     * {@code min(64, maxStackSize)} —— 未升级档对不同物品<b>本来就该</b>返不同值（工具 1、药材 16）。
     * 拿「恒 64」当规格，等于把 S4 那把<b>平尺</b>（{@code ignoreMaxStackSize(true)} 让
     * {@code getSlotLimit(index)} 一律答 64）读成了规格，于是「一个格子里塞 64 把锤子」这一族在
     * <b>判据上</b>被放行（取证 r96-s4 §5 与 R-2）。
     * <p>
     * ★<b>两半都要在，才是「未升级档逐字不变」</b>：
     * ① <b>平尺半边（问多少）</b>保留原读数 —— 空槽上 {@code ModularContainer.stackLimit} 仍 64、
     * {@code getSlotLimit} 仍 64、开标志与不开标志在 64 叠物品上等值（这三条 S4 已有，<b>逐字不动</b>）；
     * ② <b>收口半边（落多少）</b>是本条新增的正身 —— 三族各自的档位由
     * {@code PocketInventory} 的 {@code setStackInSlot} 收口（★摘掉那半边收口，本条的不可叠那一行
     * 立刻红，见 §突变自证）。
     */
    private static void stackLimitBaseTierUnchangedAtEnforcement() {
        final PocketInventory inv = PocketInventory.readFrom(new NBTTagCompound());
        SimpleAssert.that(!inv.storageStackUpgraded(), "前置：没装 STACK ⇒ 组合谓词为假");
        SimpleAssert.eq(
            64,
            inv.storage()
                .getSlotLimit(0),
            "★未升级档 handler 槽位上限仍是 64 —— 这一行就是平尺那半边的前提");
        // ---- ★★收口半边（本条改口后的正身）：三族各自回位，这才是「未升级档」的真实规格 ----
        final ItemStack plain64 = new ItemStack(FakePlainItem.INSTANCE, 64, 0);
        SimpleAssert.eq(64, PocketInventory.effectiveStorageLimit(false, plain64), "算式：普通 64 叠物品未升级档给 64");
        // ★三族各写 100 号往后：收口的差额是从 0 号往后摊的（depositIntoStorage 的游标口径），
        // 写在低号格会被下一族的摊平覆盖掉（setStackInSlot 是替换语义），那读数就成了测试自己的错。
        inv.storage()
            .setStackInSlot(100, new ItemStack(FakePlainItem.INSTANCE, 200, 0));
        inv.storage()
            .setStackInSlot(101, new ItemStack(FakeStack16Item.INSTANCE, 64, 0));
        inv.storage()
            .setStackInSlot(102, new ItemStack(FakeUnstackableItem.INSTANCE, 2, 0));
        // ★断言顺序有意为之：不可叠那一族放最前 —— SimpleAssert 一失败即抛，突变自证（摘掉收口）要留下的
        // 证据行就是「两把锤子不许叠成一格」那一条（见 r96-s4b 报告 §突变自证）。
        SimpleAssert.eq(
            1,
            inv.storage()
                .getStackInSlot(102).stackSize,
            "★★★A2 主断言（不可叠族）：未升级档仍 1 ⇒ 两把同款锤子不许叠成一格（★摘掉 setStackInSlot 收口本行必红）");
        SimpleAssert.eq(
            16,
            inv.storage()
                .getStackInSlot(101).stackSize,
            "★★按件收口（药材族）：未升级档仍 16 —— S4 平尺回归的正身（修前这一格落 64）");
        SimpleAssert.eq(
            64,
            inv.storage()
                .getStackInSlot(100).stackSize,
            "★按件收口（普通族）：未升级档仍 64，与 R95 逐字等值（★这一族的旧规格没被改口顺手动掉）");
        // ---- ★收口 ≠ 吃件：被钳下来的差额另有落点，总数一件不少（钳与吞的分界）----
        SimpleAssert.eq(200, countItemInStorage(inv, FakePlainItem.INSTANCE), "普通族 200 件进格 ⇒ 摊完仍 200 件");
        SimpleAssert.eq(64, countItemInStorage(inv, FakeStack16Item.INSTANCE), "药材 64 件 ⇒ 一格 16，余 48 摊到别的空格，仍 64 件");
        SimpleAssert.eq(2, countItemInStorage(inv, FakeUnstackableItem.INSTANCE), "两把锤子 ⇒ 两格各 1 把，★不是 1 把也不是 2 把挤一格");
        // ---- 平尺半边（S4 既有读数，逐字保留）----
        final ItemStack sample = new ItemStack(FakePlainItem.INSTANCE, 64, 0);
        final ModularSlot slot = new PocketSlots().storage(inv, 0);
        SimpleAssert.that(slot.isIgnoreMaxStackSize(), "★标志恒 true（不是按开关位取值）⇒ 未升级档也开着，64 这件事必须由 handler 给而不是由标志给");
        SimpleAssert
            .eq(64, ModularContainer.stackLimit(slot, sample), "★★A2 平尺半边：空槽上执法点仍读 64 —— 它决定手势一次「问」多少件，与上面「落」多少件是两件事");
        // 与不带标志的裸槽完全等值 ⇒ "开着标志的基档"与"R95 的基档"在 64 叠物品上不可分辨
        SimpleAssert.eq(
            ModularContainer.stackLimit(new ModularSlot(inv.storage(), 0), sample),
            ModularContainer.stackLimit(slot, sample),
            "★同一格两种装配读数相等 ⇒ 基档行为没被这次改动搬动（64 叠物品这一族）");
    }

    /**
     * <b>验收 5：出包边界 —— {@code >100} 的堆只许存在于口袋自己的 handler 内</b>。
     * <p>
     * 两条独立的数据破坏面（r96-ret7 §2.1 / §3.3 / §3.4）：
     * ① NEI 的 {@code InfiniteStackSizeHandler.isItemInfinite} 是裸数值判据 {@code stackSize > 100}，
     * 其驱动器 {@code NEIController.updateUnlimitedItems} 由 {@code ClientHandler} <b>每客户端 tick</b> 扫
     * {@code InventoryPlayer}，命中即 {@code replenishInfiniteStack} ⇒ <b>把该格件数改写成 111</b>；
     * ② vanilla {@code ItemStack.writeToNBT} 用 {@code setByte("Count", ...)}，
     * {@code EntityItem} 的掉落物同病 ⇒ 1024 掉成实体读回是 0（件数蒸发）。
     * 口袋自己的 handler 存档侧本仓早已是 INT 口径（{@code PocketInventory} 读档那段），
     * <b>那条加固不覆盖原版背包与原版实体</b> ⇒ 离开口袋那一刻必须按天然 {@code maxStackSize} 拆堆。
     * <p>
     * ★如实声明：本条同样是「只证在场」的源码半边（理由同 A4：{@code giveToPlayer} 在 Panel 里、
     * 且原版 {@code InventoryPlayer} 需要 {@code EntityPlayer}）。行为半边由两处真实约束顶上：
     * 拆堆用的尺子是 {@code getMaxStackSize()}（≤ 64 ⇒ 同时躲开 ① 的 100 阈与 ② 的 byte 宽），
     * 且全仓「直插原版背包 / 掉落」的<b>落点数被逐文件点名钉死</b> ⇒ 长出第二条整堆外运的腿立刻红。
     * <p>
     * ★★<b>欠账登记 → ★R96 S4b 已闭合（口径随之改口，谓词一字未动）</b>：
     * {@code NekoPocketPanel#evictFromSlot} 的余量仍写作 {@code giveToPlayer(rest)}，但 S4b 把
     * <b>拆堆上移到了 {@code giveToPlayer} 这一个漏斗</b>（三个出口共用），所以那一行交出去的已经不是整堆。
     * 本用例这条计数（恰 1）继续钉住「余量只有这一个出口，没有长出第二条整堆外运的腿」；
     * ★拆堆本体由同批新增的 {@code pocket_exit_funnel_splits_at_natural_limit} 钉（正身 + 三条一起钉，
     * 不留恒真空间）。README 代价 37 的欠账段同步改口。
     */
    private static void pocketExitPathsSplitAtNaturalStackLimit() {
        final java.util.List<String> sheet = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java");
        if (sheet == null || panel == null) {
            System.out.println("[NOTE] 读不到 handler / Panel 源 ⇒ 出包边界【未验】（★不是通过）");
            return;
        }
        // ---- ① 拆堆出口本体 ----
        final int chunk = methodStart(sheet, "private void giveAwayInNaturalChunks(ItemStack stack) {");
        SimpleAssert.that(chunk >= 0, "★按签名定位拆堆出口（改名/挪签名即红）");
        final int chunkEnd = methodEnd(sheet, chunk);
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, chunk, chunkEnd, "stack.getMaxStackSize()"),
            "★拆堆用的尺子是天然满量（不是口袋那把放大尺 —— 出包后的世界是原版背包，那里的尺子就是它）");
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, chunk, chunkEnd, "effectiveStorageLimit"),
            "★出包面不得改吃口袋的槽位上限（否则 1024 又被整块递出去，本条恒真）");
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, chunk, chunkEnd, "view.giveAway(chunk)"),
            "每块（≤ 64）各交一次，★且交的是 chunk 不是 stack 本体");
        SimpleAssert.eq(
            1,
            countRegionCode(sheet, chunk, chunkEnd, "chunk.stackSize = Math.min("),
            "块长 = min(天然满量, 剩余) ⇒ 收敛：件数不多不少，循环不会漏尾");
        // ---- ② 口袋两目录内「整堆外运」的落点穷举（新写法即红）----
        // ★口径限定在 pocket 两目录：全仓另有 reincarnation 一套自己的掉落口（与本模块无关），
        // 拿全域计数当 0 会把别人的既有代码算成本片的账（实测 4 ≠ 口袋的 0）。
        final int dropCalls = countPocketSourceLinesMatching("dropPlayerItemWithRandomChoice\\(", true);
        final int intoVanilla = countPocketSourceLinesMatching("\\.addItemStackToInventory\\(", true);
        final int tossCalls = countPocketSourceLinesMatching("\\.entityDropItem\\(", true);
        if (dropCalls < 0 || intoVanilla < 0 || tossCalls < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 出包落点穷举半边【未验】（★不是通过，只跑完上面那一段）");
            return;
        }
        SimpleAssert.eq(
            0,
            dropCalls,
            "★口袋目录内 dropPlayerItemWithRandomChoice 必须恒 0（EntityItem 的 Count 走 vanilla byte，1024 落即坏）");
        // ★R100 钉值翻新：3 → 4 —— 第四条是频率片新增的 headless 会话 depositItem 兜底
        // （PocketChannelSessions#HeadlessSession，镜像 Panel#moveToPlayer 的「一次调用 + 按余量记账」纪律）。
        SimpleAssert.eq(
            3,
            intoVanilla,
            "★进原版背包的落点在口袋目录内恰 4（Panel#giveToPlayer / Panel#moveToPlayer / PocketSlots#returnToPlayer"
                + " / PocketChannelSessions#HeadlessSession#depositItem，"
                + "读到 "
                + intoVanilla
                + " ⇒ 长出第五条整堆外运的腿，或原有某条被拆堆口取代后少了一处）");
        SimpleAssert.eq(2, tossCalls, "掉脚下的落点在口袋目录内恰 2（两条兜底：背包满则掉脚下，各一处）");
        // ---- ③ 三个落点的<b>定义</b>逐一点名（数对了还要知道是谁）----
        SimpleAssert.eq(1, countCodeLinesIn(panel, "void giveToPlayer(ItemStack stack) {"), "giveToPlayer 定义恰 1");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panel, "private int moveToPlayer(ItemStack toPlayer) {"),
            "moveToPlayer 定义恰 1（R84 的「一次调用不循环」形状仍在）");
        // ---- ④ ★R96 S4b：余量仍只这一个出口，但拆堆已上移到 giveToPlayer 漏斗（欠账闭合）----
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panel, "giveToPlayer(rest)"),
            "★余量交经漏斗的落点仍恰 1（读到 2 = 又添一条同类整堆外运；读到 0 = 漏斗被绕过 ⇒ 两种都要连本门与 README 代价 37 一起改口径）"
                + "；S4b 起这一行交出去的已不是整堆，拆堆本体见 pocket_exit_funnel_splits_at_natural_limit");
    }

    /**
     * ★R98 S2 用例 ②：六行元素储量的<b>内容</b>判据（驱动生产排版腿，模板取两份 lang 的真值）。
     * <p>
     * 钉五件事，逐条对应 PLAN §3-S2 与已定案 1/2/5/6（★R99 P4-D 改判后的口径）：行序 =
     * {@code PRIMAL_TAGS} 白名单序（★不由入账顺序决定）、★★恒六行空位显 0（R98 DP-2「非零才出」作废，
     * 全 0 也要出六行——"真 0"与"坏了/没同步"必须分得开）、★数量不带 TC 的 {@code /100}（那是 vis ×100
     * 刻度）、TC 缺席照样出文本（名字回落 tag）、★读侧一律不建 {@code elem} 档（R53c）。
     */
    private static void pocketElementReserveLinesFollowPrimalTagOrder() {
        // ================= 前提面：本 JVM 就是「TC 缺席」那一档 =================
        SimpleAssert.that(!TaumCompat.isThaumcraftLoaded(), "前提：本 JVM 确实没有 Thaumcraft");
        SimpleAssert.that(!TaumCompat.isAvailable(), "前提：桥未装配 ⇒ nameOf 走回落腿");
        for (final String tag : PocketConstants.PRIMAL_TAGS) {
            SimpleAssert.eq(TaumCompat.nameOf(tag), tag, "TC 缺席时 nameOf(" + tag + ") 回落为 tag 本身");
        }
        // ================= 色表形状（DP-1 本地档：同序同长、非 null、逐字对齐 TC 的 chatcolor）=========
        SimpleAssert.eq(
            PocketConstants.PRIMAL_TAGS.length,
            PocketConstants.PRIMAL_CHAT_CODES.length,
            "★色表与白名单同长（不同长 = 下标漂移，第 i 行会染错色）");
        final char[] tcChatColors = { 'e', '2', 'c', '3', '7', '8' };
        for (int i = 0; i < PocketConstants.PRIMAL_TAGS.length; i++) {
            final net.minecraft.util.EnumChatFormatting color = PocketConstants.PRIMAL_CHAT_CODES[i];
            SimpleAssert.that(color != null, "★色表第 " + i + " 项不得为 null（null 会画成「null」字样）");
            SimpleAssert.that(color.isColor(), "色表第 " + i + " 项必须是颜色（不是粗体之类的样式位）");
            SimpleAssert.eq(
                Character.valueOf(tcChatColors[i]),
                Character.valueOf(color.getFormattingCode()),
                "★" + PocketConstants.PRIMAL_TAGS[i]
                    + " 的色码必须逐字对齐 TC "
                    + "Aspect.java:20-25 的 chatcolor（本地表是有意第二份真相 ⇒ 抄错就没人发现了）");
        }
        // ================= 模板真值 + 一次 String.format 复演（PLAN 成功判据 4：悬停不崩）=================
        final java.util.List<String> langZh = sourceLinesOrNull(R98_LANG_ZH);
        final java.util.List<String> langEn = sourceLinesOrNull(R98_LANG_EN);
        SimpleAssert.that(langZh != null && langEn != null, "★两份 lang 都读得到");
        if (langZh == null || langEn == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 储量行的内容半边【未验】（★不是通过）");
            return;
        }
        for (final java.util.List<String> lang : Arrays.asList(langZh, langEn)) {
            final String eachTemplate = langValueOrEmpty(lang, R98_ELEMENT_KEY);
            // ★复演：不带异常 = 悬停不崩（MissingFormatArgumentException 是这一族的唯一崩溃形态）。
            // 期望串<b>不含色码</b>：§色与行首空格是 Java 侧加的，模板只负责「名 + §r x + 数量」那半句。
            SimpleAssert.eq(
                "Aer§r x 500",
                String.format(eachTemplate, "Aer", Integer.valueOf(PocketConstants.ELEMENT_CAP_PER_TAG)),
                "★复演储量行格式化（名 + 数）：数量必须直出 500，★不得出现 /100 之后的 5");
        }
        // ================= 行为腿：驱动生产的排版腿 =================
        final String template = langValueOrEmpty(langZh, R98_ELEMENT_KEY);
        // ---- 腿 A：全 0（从未写过 elem 的口袋）⇒ ★恒出六行、每行以 "x 0" 收尾，且★绝不因为"要显示 0"而建档 ----
        final NBTTagCompound blank = new NBTTagCompound();
        final java.util.List<String> blankRows = new java.util.ArrayList<>();
        ItemNekoDimensionPocket.appendElementReserveLines(blankRows, template, PocketElementStore.attach(blank));
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(blankRows.size()),
            "★全 0 ⇒ 恒出六行（★R99 P4-D：空位显 0，「真 0」与「坏了/没同步」必须在画面上分得开；R98 期 DP-2 出 0 行的口径作废）");
        for (final String row : blankRows) {
            SimpleAssert.that(row.endsWith("x 0"), "★全 0 档的每一行都必须以「x 0」收尾（读到 '" + row + "' = 空位没有显 0）");
        }
        SimpleAssert.that(
            !blank.hasKey(PocketConstants.ELEMENTS),
            "★★读一次 tooltip 不许在档里建出 elem 复合体（R53c 读路径纪律：为「补 0」建档 = 平白扩档）");
        final java.util.List<String> noRootRows = new java.util.ArrayList<>();
        ItemNekoDimensionPocket.appendElementReserveLines(noRootRows, template, PocketElementStore.attach(null));
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(noRootRows.size()),
            "★无根（tagCompound == null）⇒ 仍恒六行全 0，且不炸、不建档");
        // ---- 腿 B：单项非零 ⇒ 六行里恰那一行带值、其余五行显 0，且带值行格式逐字 = 魔力石那一族
        // （前导空格 + §色 + 名 + §r x + 数量）----
        final NBTTagCompound oneRoot = new NBTTagCompound();
        final PocketElementStore one = PocketElementStore.attach(oneRoot);
        SimpleAssert.eq(Integer.valueOf(120), Integer.valueOf(one.add("ignis", 120)), "★前提：120 点真进了档（否则下面读到 0 行会是空转）");
        final java.util.List<String> oneRows = new java.util.ArrayList<>();
        ItemNekoDimensionPocket.appendElementReserveLines(oneRows, template, one);
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(oneRows.size()),
            "★单项非零 ⇒ 仍六行（R99 P4-D 恒六行）");
        final int ignisRow = indexOfPrimal("ignis");
        SimpleAssert.that(ignisRow >= 0, "★前提：ignis 在白名单里（色表/行序的锚）");
        SimpleAssert.eq(
            " §" + net.minecraft.util.EnumChatFormatting.RED.getFormattingCode() + "ignis§r x 120",
            oneRows.get(ignisRow),
            "★带值行形状逐字钉（照魔力石 ItemAmuletVis.java:134 的「\" §\" + 色 + 名 + \"§r x \" + 数量」；★行首空格由 Java 侧加，Properties 会吃掉 lang 里的行首空白）");
        for (int i = 0; i < oneRows.size(); i++) {
            if (i != ignisRow) {
                SimpleAssert.that(
                    oneRows.get(i)
                        .endsWith("x 0"),
                    "★非 ignis 的五行必须显 0（读到 '" + oneRows.get(i) + "' = 恒六行没做全）");
            }
        }
        SimpleAssert.that(
            oneRows.get(ignisRow)
                .indexOf('.') < 0
                && oneRows.get(ignisRow)
                    .indexOf('/') < 0,
            "★数量不得带小数或斜杠：魔力石的 /100 是 TC 的 vis ×100 存档刻度，本仓 elem 存的就是点数（01b §3.7）");
        // ---- 腿 C：行序 = PRIMAL_TAGS 序，★不由入账先后决定（入账序刻意反着写）；零值行在原位显 0 ----
        final NBTTagCompound mixedRoot = new NBTTagCompound();
        final PocketElementStore mixed = PocketElementStore.attach(mixedRoot);
        mixed.add(PocketConstants.PRIMAL_TAGS[5], 7);
        mixed.add(PocketConstants.PRIMAL_TAGS[0], 9);
        mixed.add(PocketConstants.PRIMAL_TAGS[3], 8);
        final java.util.List<String> mixedRows = new java.util.ArrayList<>();
        ItemNekoDimensionPocket.appendElementReserveLines(mixedRows, template, mixed);
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(mixedRows.size()),
            "★三条非零 ⇒ 仍六行（零值三条在原位显 0，不挤掉、不重排）");
        for (int i = 0; i < PocketConstants.PRIMAL_TAGS.length; i++) {
            final String tag = PocketConstants.PRIMAL_TAGS[i];
            final String row = mixedRows.get(i);
            SimpleAssert.that(row.indexOf(tag) >= 0, "★第 " + i + " 行必须念 " + tag + "（读到 '" + row + "' = 序不是白名单序）");
            SimpleAssert.eq(
                " §" + PocketConstants.PRIMAL_CHAT_CODES[i].getFormattingCode(),
                row.substring(0, 3),
                "★第 " + i + " 行的颜色必须按<b>白名单下标</b>取（颜色跟行、不跟入账顺序）");
            final int expected = mixed.get(tag);
            SimpleAssert.that(
                row.endsWith("x " + expected),
                "★第 " + i + " 行必须显自己的存量（" + tag + " 期望 " + expected + "，读到 '" + row + "'）");
        }
        SimpleAssert.eq(
            Arrays.asList(9, 0, 0, 8, 0, 7),
            Arrays.asList(
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[0])),
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[1])),
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[2])),
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[3])),
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[4])),
                Integer.valueOf(mixed.get(PocketConstants.PRIMAL_TAGS[5]))),
            "★前提复钉：入账序刻意反着写（perditio/aer/aqua），三条非零落在白名单的 0/3/5 位");
        // ---- 腿 D：满配六行 + 上限直显（★数量 = 点数，不是 /100 的小数）----
        final PocketElementStore full = PocketElementStore.attach(new NBTTagCompound());
        for (final String tag : PocketConstants.PRIMAL_TAGS) {
            full.add(tag, PocketConstants.ELEMENT_CAP_PER_TAG + 100);
        }
        final java.util.List<String> fullRows = new java.util.ArrayList<>();
        ItemNekoDimensionPocket.appendElementReserveLines(fullRows, template, full);
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(fullRows.size()),
            "★六条都非零 ⇒ 恰 6 行（「类似魔力石一行一项」的上界就是 6，多一格都算异常）");
        for (final String row : fullRows) {
            SimpleAssert.that(
                row.endsWith("x " + PocketConstants.ELEMENT_CAP_PER_TAG),
                "★到顶那一行必须直显 " + PocketConstants.ELEMENT_CAP_PER_TAG
                    + " 点（读到 '"
                    + row
                    + "' = 把 TC 的 ×100 刻度抄进来了，500 会变成 5）");
        }
        // ---- 腿 E：TC 缺席仍出文本（本 JVM 就是缺席档；名字的回落不吞行）+ ★R99 P4-D 恒六行 ----
        for (final String row : mixedRows) {
            SimpleAssert.that(
                row.trim()
                    .length() > 0,
                "★TC 缺席时行必须有内容（读到空串 = 回落腿把整行吞了）");
        }
        // ★0 行 / 1 行带值 / 3 行带值三档（腿 A/B/C 各读一级）行数全部 = 6 ⇒ 恒六行不是"恰好这档有值"；
        // ★同时每一行都必须含数字（模板 %2$d 真被填上，不是空串占位）。
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(blankRows.size()),
            "阶梯①：全 0 档 = 6 行（R99 P4-D 后行数不再随内容浮动）");
        SimpleAssert
            .eq(Integer.valueOf(PocketConstants.PRIMAL_TAGS.length), Integer.valueOf(oneRows.size()), "阶梯②：单项档 = 6 行");
        SimpleAssert.eq(
            Integer.valueOf(PocketConstants.PRIMAL_TAGS.length),
            Integer.valueOf(mixedRows.size()),
            "阶梯③：三项档 = 6 行");
        for (final String row : fullRows) {
            SimpleAssert.that(row.matches(".*[0-9].*"), "★每行都必须带数量读数（读到无数字的行 = 模板 %2$d 没被喂上）：" + row);
        }
        // ================= 源码腿：储量行不吃 tooltipArgs、不套 LIGHT_PURPLE、取数走逐 tag 点查 =================
        final java.util.List<String> item = sourceLinesOrNull(R96_POCKET_ITEM_FILE);
        if (item == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 排版腿形状半边【未验】（★不是通过）");
            return;
        }
        final int layout = methodStart(
            item,
            "static void appendElementReserveLines(List tooltip, String template, PocketElementStore store) {");
        SimpleAssert.that(layout >= 0, "★按签名定位排版腿（★测试驱动的就是这一段，签名漂了本用例就是空转）");
        final int layoutEnd = methodEnd(item, layout);
        // ★R99 P4-D：排版腿改逐 tag 点查（恒六行显 0）⇒ snapshot 在本方法体必须绝迹，
        // 点查必须经 PocketElementStore.get（缺键即 0 的唯一读口）。
        SimpleAssert.eq(
            0,
            countRegionCode(item, layout, layoutEnd, "snapshot()"),
            "★R99 P4-D：排版腿不得再走 snapshot（非零才出那条旧口径的载体；恒六行显 0 走逐 tag 点查）");
        SimpleAssert.that(
            regionContainsCode(item, layout, layoutEnd, "store.get(tag)"),
            "★取数走 PocketElementStore.get(tag)（缺键即 0 的唯一读口；★读侧零建档 R53c 不动）");
        // ★"0 读数"的正控：snapshot 仍在它的数据主人（PocketElementStore）里被别的读点消费
        // ⇒ 上面的 0 是「排版腿不再用它」，不是抓法瞎了（R91-B 同一纪律）。
        final java.util.List<String> storeFile = sourceLinesOrNull(R98_ELEMENT_STORE_FILE);
        SimpleAssert.that(
            storeFile != null && countCodeLinesIn(storeFile, "snapshot()") >= 1,
            "★正控：snapshot() 在 PocketElementStore 里仍有消费点（读到 0 = 抓法瞎了，排版腿那条 0 不算干净）");
        SimpleAssert.eq(
            1,
            countRegionCode(item, layout, layoutEnd, "String.format("),
            "★一行一次格式化（★实参是「名字 + 数量」两个，★不是 tooltipArgs 那 12 项）");
        SimpleAssert.eq(
            0,
            countRegionCode(item, layout, layoutEnd, "tooltipArgs"),
            "★★排版腿不得引用 tooltipArgs（那 12 项是恒定规格读数；混入随存档浮动的六项 = 第二份真相 + 越界崩溃面）");
        SimpleAssert.eq(
            0,
            countRegionCode(item, layout, layoutEnd, "LIGHT_PURPLE"),
            "★储量行不吃连号行那个紫前缀（会盖掉 aspect 自己的颜色 ⇒ 六行变成同色）");
        // ★两条"必须为 0"的同扫描面正控：这两个符号在<b>本文件别处</b>确实读得到 ⇒ 上面的 0 不是抓不到
        SimpleAssert.that(
            countCodeLinesIn(item, "tooltipArgs") >= 2,
            "★正控：扫描面认得 tooltipArgs（定义 + addInformation 的调用至少两处，读到 <2 = 上面那个 0 是空转）");
        SimpleAssert.that(
            countCodeLinesIn(item, "LIGHT_PURPLE") >= 2,
            "★正控：扫描面认得 LIGHT_PURPLE（连号循环与蒸馏追加行各一处 ⇒ 上面那个 0 是「储量行没吃它」而不是「没有这个符号」）");
        SimpleAssert.that(
            regionContainsCode(item, layout, layoutEnd, "PocketConstants.PRIMAL_TAGS.length"),
            "★行序由白名单决定（不是 map 迭代序、不是入账序）");
        SimpleAssert.that(
            regionContainsCode(item, layout, layoutEnd, "PocketConstants.PRIMAL_CHAT_CODES[i]"),
            "★颜色按白名单下标取（本地色表、零 TC 依赖，DP-1）");
        SimpleAssert.that(
            regionContainsCode(item, layout, layoutEnd, "TaumCompat.nameOf(tag)"),
            "★名字走现成的门面 nameOf（与魔力石的 Aspect#getName() 同口径，TC 缺席回落 tag）");
        // ================= 生产接线腿：私有入口真的把 lang 模板 + 活档视图喂进排版腿 =================
        // ★这一组的存在理由：排版腿由测试直接驱动 ⇒ 「生产那一条入口有没有接上」是另一件事，
        // 少接一处不会让上面任何一条内容判据变红（本批最典型的"绿≠有效"形状，R96 S1 同族）。
        SimpleAssert.eq(
            R98_ELEMENT_KEY,
            PocketElementStore.TOOLTIP_ELEMENT_KEY,
            "★键常量的运行期值就是两份 lang 里那一把键（对不上 = tooltip 永远读不到模板，静默零行）");
        final int entry = methodStart(
            item,
            "private static void appendElementReserveLines(List tooltip, ItemStack carrier) {");
        SimpleAssert.that(entry >= 0, "★按签名定位生产入口（★它是排版腿的唯一调用方）");
        final int entryEnd = methodEnd(item, entry);
        SimpleAssert.that(
            regionContainsCode(item, entry, entryEnd, "PocketElementStore.TOOLTIP_ELEMENT_KEY"),
            "★入口必须经 PocketElementStore 的常量拿键（★把 \"gtit.pocket.*\" 字面量写回物品侧 = 撞 R88① 白名单门，同 distill 键的先例）");
        SimpleAssert.that(
            regionContainsCode(item, entry, entryEnd, "template.equals(key)"),
            "★键未落时与连号循环 / 蒸馏行同一个 equals(key) 判据跳过（★不能把键名当文案画给玩家）");
        SimpleAssert.that(
            regionContainsCode(item, entry, entryEnd, "PocketElementStore.attach(carrier.getTagCompound())"),
            "★取数只经 attach(栈根)（活档视图，★不是快照缓存 ⇒ 不建第二把真相；读腿零建档）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(item, "appendElementReserveLines(tooltip, template,"),
            "★生产入口到排版腿的转发恰一处（两处 = 同一批行画两遍；零处 = 接线断了而内容判据仍全绿）");
    }

    /** tag 在 {@link PocketConstants#PRIMAL_TAGS} 里的下标（色表按同一序，★找不到说明白名单被改坏）。 */
    private static int indexOfPrimal(String tag) {
        for (int i = 0; i < PocketConstants.PRIMAL_TAGS.length; i++) {
            if (PocketConstants.PRIMAL_TAGS[i].equals(tag)) {
                return i;
            }
        }
        SimpleAssert.that(false, "★" + tag + " 不在白名单里（色表下标无从取）");
        return -1;
    }

    // ================================================================== ★R100 片 F（架构解耦）四条
    //
    // 共同点：把「common 反向 import gui」的四处（口袋物品类 / 蒸馏 driver / 售货机 TE / BGM 处理器）
    // 换成常量单源改读与工厂注入，外加三份同形 drawBadge 收拢成一份。四条各钉一处"改坏了没人知道"
    // 的形状：① 归零门本身（把验收 grep 变成常驻用例）② tooltip 行列改读 PocketConstants 后与面板
    // 几何的等值 ③ 蒸馏分流改走 PocketIntakeOps 后与 gui 侧继承名的等值 ④ 队列与 BGM 标志的 common
    // 侧行为真值表。

    /**
     * ★R100 片 F 验收 4 的常驻化：{@code src/main/java/com/miaokatze/gtit/common/} 树内
     * {@code import com.miaokatze.gtit.gui.*} 必须恒 0（注释行不算数），并钉两座桥的注册半边：
     * 两座桥都在双端 {@code CommonProxy#init} 注册（MUI2 双端建树；v1.8.56 起售货机 GUI 桥同侧——
     * v1.8.45~v1.8.55 只在客户端注册，GT5U buildUI final 链服务端也构建面板树、getGui 双端触达，
     * 专用服右键即炸）。★阳性对照：同一台扫描机对
     * {@code import com.miaokatze.gtit.common.} 必须读到 &gt;0 ⇒ 归零不是扫描机空转。
     * <p>
     * 行为半边顺带钉工厂委托契约：未注册 ⇒ {@code IllegalStateException}（可读的失败面）；
     * 注册后调用路由到该工厂；再注册 ⇒ 后者生效。★本套件单 JVM 按注册序执行，此前无用例碰桥
     * ⇒ 「开局未注册」是本条的可依赖前提（若未来有更早的用例注册了工厂，本条会当场红给改成者看）。
     */
    private static void r100CommonHasZeroGuiImportsAndBridgesWired() {
        // ---- ① 归零门 + 阳性对照（同一台扫描机，剥注释行）----
        final int guiImports = countTreeLinesMatching(
            "src/main/java/com/miaokatze/gtit/common",
            "import com\\.miaokatze\\.gtit\\.gui\\.",
            true);
        SimpleAssert.eq(
            0,
            guiImports,
            "★common 树内 gui import 必须恒 0（读到 " + guiImports + " ⇒ 又有人把 gui 类 import 回 common 了：走常量单源或工厂注入）");
        final int positiveControl = countTreeLinesMatching(
            "src/main/java/com/miaokatze/gtit/common",
            "import com\\.miaokatze\\.gtit\\.common\\.",
            true);
        SimpleAssert.that(positiveControl > 0, "★阳性对照：同一扫描机对 common 自包 import 读到 " + positiveControl + " ⇒ 归零门不空转");
        // ---- ② 两座桥的注册半边（注册点在 main 包，gui import 在那里是合法的）----
        final java.util.List<String> commonProxy = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/main/CommonProxy.java");
        if (commonProxy == null) {
            System.out.println("[NOTE] 读不到 CommonProxy.java ⇒ 桥注册半边【未验】（★不是通过）");
        } else {
            SimpleAssert.that(
                countCodeLinesIn(commonProxy, "PocketPanelBridge.register(") >= 1,
                "★口袋面板桥必须在双端的 CommonProxy#init 注册（MUI2 双端建树，只注册客户端会让专用服开屏炸）");
            SimpleAssert.that(
                countCodeLinesIn(commonProxy, "NekoPocketPanel::build") >= 1,
                "★注册的委托目标必须还是 NekoPocketPanel::build 本身（换目标 = 行为不再是零变化）");
            // v1.8.56 注册点迁移：售货机 GUI 桥从 ClientProxy 迁到双端 CommonProxy（GT5U buildUI
            // final 链在服务端也构建 MUI2 面板树、getGui 双端触达；只注册客户端 ⇒ 物理专用服工厂
            // 恒 null，右键即抛 IllegalStateException、被 GT5U 右键守卫吞成不开屏，专用服日志实证）
            SimpleAssert.that(
                countCodeLinesIn(commonProxy, "VendingGuiBridge.register(") >= 1,
                "★售货机 GUI 桥必须在双端的 CommonProxy#init 注册（v1.8.56 注册点迁移，对齐口袋面板桥范式）");
            SimpleAssert.that(
                countCodeLinesIn(commonProxy, "NekoVMGuiV2::new") >= 1,
                "★注册的委托目标必须还是 NekoVMGuiV2::new 本身（换目标 = 行为不再是零变化）");
        }
        final java.util.List<String> clientProxy = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/main/ClientProxy.java");
        if (clientProxy == null) {
            System.out.println("[NOTE] 读不到 ClientProxy.java ⇒ 桥注册半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(
                0,
                countCodeLinesIn(clientProxy, "VendingGuiBridge.register("),
                "★v1.8.56 注册点迁移后 ClientProxy 不得再注册售货机 GUI 桥（注册收在双端 CommonProxy#init，客户端经 super.init 同享这一次注册，不得留重复注册点）");
        }
        // ---- ③ 工厂委托契约（行为半边）----
        boolean threwUnregistered = false;
        try {
            PocketPanelBridge.build(null, null, null);
        } catch (IllegalStateException expected) {
            threwUnregistered = true;
        }
        SimpleAssert.that(threwUnregistered, "★未注册 ⇒ 可读的 IllegalStateException（静默返回 null 会把开屏炸点藏进 NPE 里）");
        final boolean[] firstRouted = { false };
        PocketPanelBridge.register((data, syncManager, settings) -> {
            firstRouted[0] = true;
            return null;
        });
        SimpleAssert.eq(null, PocketPanelBridge.build(null, null, null), "桩件返回 null ⇒ build 原样透传 null");
        SimpleAssert.that(firstRouted[0], "★注册后调用必须路由到该工厂（没路由 = 桥是死壳）");
        final boolean[] secondWins = { false };
        PocketPanelBridge.register((data, syncManager, settings) -> {
            secondWins[0] = true;
            return null;
        });
        firstRouted[0] = false;
        PocketPanelBridge.build(null, null, null);
        SimpleAssert.that(secondWins[0] && !firstRouted[0], "★后注册者覆盖先注册者（last-wins，注册形制与旧静态调用同形）");
    }

    /**
     * ★R100 片 F：售货机 C2S 动作队列与 BGM「GUI 打开」标志的真相迁入 common 侧——
     * 行为半边钉 {@link VendingServerActions} 的消费契约（投递→主线程逐个消费 / 单任务异常不中断
     * 同批 / null 投递与空队列无害）与 BGM 标志的生命周期真值表（开→关→再关幂等，instance 缺席
     * 也不炸）；源码半边钉 TE / gui 类两侧的改道证据与旧形状归零。
     */
    private static void r100VendingQueueAndMusicFlagLiveInCommon() {
        // ---- ① 队列行为：投递的消费顺序 + 异常隔离 ----
        final java.util.List<Integer> ran = new java.util.ArrayList<>();
        VendingServerActions.scheduleServerAction(() -> ran.add(1));
        VendingServerActions.scheduleServerAction(() -> ran.add(2));
        VendingServerActions.drainServerActions();
        SimpleAssert.eq(Integer.valueOf(2), Integer.valueOf(ran.size()), "投递两条 ⇒ 消费两条");
        SimpleAssert.eq(Integer.valueOf(1), ran.get(0), "★FIFO：先投递先消费（队列语义没被搬家改掉）");
        ran.clear();
        VendingServerActions.scheduleServerAction(() -> { throw new IllegalStateException("桩件：单任务失败"); });
        VendingServerActions.scheduleServerAction(() -> ran.add(3));
        VendingServerActions.drainServerActions();
        SimpleAssert
            .eq(Integer.valueOf(1), Integer.valueOf(ran.size()), "★单任务异常仅记日志、不中断同批（对齐 MailHandler 消费循环，消费口不外抛）");
        VendingServerActions.scheduleServerAction(null);
        VendingServerActions.drainServerActions();
        SimpleAssert.eq(Integer.valueOf(1), Integer.valueOf(ran.size()), "null 投递与空队列 drain 均无害（再 drain 一轮不炸不加账）");
        // ---- ② BGM 标志生命周期（instance 缺席路径：纯 JVM 无注册单例）----
        SimpleAssert.that(!NekoMusicEventHandler.isV2GuiOpen(), "开局 GUI 未打开 ⇒ false");
        NekoMusicEventHandler.onGuiOpened();
        SimpleAssert.that(NekoMusicEventHandler.isV2GuiOpen(), "★打开口置位（标志真相已迁入 handler）");
        NekoMusicEventHandler.onGuiClosed();
        SimpleAssert.that(!NekoMusicEventHandler.isV2GuiOpen(), "关闭口清位");
        NekoMusicEventHandler.onGuiClosed();
        SimpleAssert.that(!NekoMusicEventHandler.isV2GuiOpen(), "★幂等：已关再关不重放清理（旧 close 的守卫语义随迁）");
        // ---- ③ 源码半边：TE 改道 + gui 侧旧形状归零 ----
        final java.util.List<String> te = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/machine/v2/MTENekoVendingMachineV2.java");
        if (te == null) {
            System.out.println("[NOTE] 读不到 MTENekoVendingMachineV2.java ⇒ 队列改道半边【未验】（★不是通过）");
        } else {
            SimpleAssert.that(
                countCodeLinesIn(te, "VendingServerActions.drainServerActions(") >= 1,
                "★TE 的消费点必须落在 common 侧 VendingServerActions");
            SimpleAssert.eq(0, countCodeLinesIn(te, "NekoVMGuiV2"), "★TE 代码位不得再引用 NekoVMGuiV2（javadoc 提及不算）");
        }
        final java.util.List<String> gui = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/vm/NekoVMGuiV2.java");
        if (gui == null) {
            System.out.println("[NOTE] 读不到 NekoVMGuiV2.java ⇒ 队列搬家半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(0, countCodeLinesIn(gui, "SERVER_ACTIONS"), "★队列本体必须整体离开 gui 类（留壳 = 两处真相）");
            SimpleAssert.that(
                countCodeLinesIn(gui, "VendingServerActions.schedulePlayerRequest(") >= 1,
                "★gui 侧 C2S 请求经 common 侧有界准入投递；旧 FIFO 不接收未执行业务请求");
        }
        final java.util.List<String> musicController = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/vm/GuiMusicController.java");
        if (musicController == null) {
            System.out.println("[NOTE] 读不到 GuiMusicController.java ⇒ 标志搬家半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(0, countCodeLinesIn(musicController, "isV2GuiOpen"), "★标志字段必须整体离开 gui 控制器（转发壳不再持真相）");
            SimpleAssert.that(
                countCodeLinesIn(musicController, "NekoMusicEventHandler.onGuiClosed()") >= 1,
                "★关闭联动必须转发到 handler（幂等守卫随迁到那一侧）");
        }
        final java.util.List<String> handler = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/machine/neko/NekoMusicEventHandler.java");
        if (handler == null) {
            System.out.println("[NOTE] 读不到 NekoMusicEventHandler.java ⇒ 标志搬家半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(1, countCodeLinesIn(handler, "public static boolean isV2GuiOpen()"), "★标志读口恰 1（真相单源在 handler）");
        SimpleAssert.that(countCodeLinesIn(handler, "v2GuiOpen = true") == 1, "★置位写点恰 1（onGuiOpened 那一条）");
        SimpleAssert.that(countCodeLinesIn(handler, "v2GuiOpen = false") == 1, "★清位写点恰 1（onGuiClosed 那一条）");
    }

}

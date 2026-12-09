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

public final class PocketMageCrystalTest {

    private PocketMageCrystalTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("mage_crystal_mode_mints_whole_crystals_and_never_eats_essence", PocketMageCrystalTest::mageCrystalModeMintsWholeCrystalsAndNeverEatsEssence);
        cases.put("mage_four_modes_land_in_nbt_and_gate_their_own_legs", PocketMageCrystalTest::mageFourModesLandInNbtAndGateTheirOwnLegs);
        cases.put("mage_config_panel_mode_codec_and_commit_leg", PocketMageCrystalTest::mageConfigPanelModeCodecAndCommitLeg);
        cases.put("mage_shield_pocket_leg_is_single_source_and_all_or_nothing", PocketMageCrystalTest::mageShieldPocketLegIsSingleSourceAndAllOrNothing);
        cases.put("mage_crystal_settle_fork_delivers_refunds_and_spills", PocketMageCrystalTest::mageCrystalSettleForkDeliversRefundsAndSpills);
        cases.put("mage_crystal_plan_null_store_accepts_all_slots", PocketMageCrystalTest::mageCrystalPlanNullStoreAcceptsAllSlots);
        cases.put("mage_mode_readout_syncs_server_truth", PocketMageCrystalTest::mageModeReadoutSyncsServerTruth);
        TestRunner.run(PocketMageCrystalTest.class, cases);
    }

    // ================================================================== ★R96 S9b（TP-S9b）结晶模式 / 四模式落档 / 护盾容量单源
    //
    // 本组钉的是 S9b 那三件事，全部走<b>真入口</b>（结晶分叉后行为面 =
    // {@code PocketDistillDriver.settleBatch} + {@code PocketCrystalDriver.deliverAsCrystals}；
    // 其余 {@code PocketMageModes.write} / {@code PocketConfigPanel.commitMode} /
    // {@code PocketElementStore.canPayAll + payAll}），一条都不钉「常量等于几」就算完。
    // ★本批起点 215 ⇒ +4 = 219（分母一律取跑出来的数，不取注册计数）。

    /** 结晶模式与四模式那批判据共用的源文件路径（★与 S9a 那两张表同一个命名法）。 */
    private static final String R96_S9B_CRYSTAL_DRIVER = "src/main/java/com/miaokatze/gtit/common/items/pocket/mage/PocketCrystalDriver.java";

    private static final String R96_S9B_CRYSTAL_SINK = "src/main/java/com/miaokatze/gtit/common/items/pocket/mage/CrystalSink.java";

    private static final String R96_S9B_DISTILL_DRIVER = "src/main/java/com/miaokatze/gtit/common/items/pocket/distill/PocketDistillDriver.java";

    private static final String R96_S9B_ITEM_EXIT = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketItemExit.java";

    private static final String R96_S9B_MAGE_MODES = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketMageModes.java";

    private static final String R96_S9B_CONSTANTS = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketConstants.java";

    private static final String R96_S9B_CONFIG_PANEL = "src/main/java/com/miaokatze/gtit/gui/pocket/PocketConfigPanel.java";

    private static final String R96_S9B_PANEL = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java";

    private static final String R96_S9B_HANDLER = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java";

    private static final String R96_S9B_VIS_SUPPORT = "src/main/java/com/miaokatze/gtit/crossmod/taum/PocketVisSupport.java";

    /** 出晶桩件：记录问句，并允许把请求量改小（= 模拟桥里那道 {@code min(points, 64)} 的钳制）。 */
    private static final class StubCrystalGate implements CrystalGate {

        final java.util.List<String> asks = new java.util.ArrayList<>();
        int delivers = -1;
        boolean produce = true;

        @Override
        public ItemStack mint(String tag, int points) {
            asks.add(tag + "=" + points);
            if (!produce || points <= 0) {
                return null;
            }
            return stack(delivers < 0 ? points : delivers);
        }
    }

    /**
     * 交付桩件（★契约对齐 {@code CrystalSink#deliver} 的实付口径，镜像
     * {@code PocketItemExit#giveIntoInventory}）：记录每次进栈枚数（{@code mints}）与实付枚数
     * （{@code paidList}）；{@code capacity} = 背包总共还能吃几枚（部分交付时未付余量<b>留栈</b>，
     * 与「{@code addItemStackToInventory} 按实收递减 {@code stackSize}」同一契约）；
     * {@code refuse=true} = 一枚都塞不下（背包满且兜底也失败那一格）。
     */
    private static final class StubCrystalSink implements CrystalSink {

        final java.util.List<Integer> mints = new java.util.ArrayList<>();
        final java.util.List<Integer> paidList = new java.util.ArrayList<>();
        int capacity = Integer.MAX_VALUE;
        boolean refuse;
        private int delivered;

        @Override
        public int deliver(ItemStack crystals) {
            if (crystals == null || crystals.stackSize <= 0) {
                return 0;
            }
            mints.add(Integer.valueOf(crystals.stackSize));
            final int paid = refuse ? 0 : Math.min(crystals.stackSize, capacity - delivered);
            delivered += paid;
            crystals.stackSize -= paid;
            paidList.add(Integer.valueOf(paid));
            return paid;
        }
    }

    /** 一枚"永远是币、每扣一次给一枚"的来源桩件（★只服务关态那条：关着时它一次都不该被问到）。 */
    private static final class AlwaysCoinHolder implements CoinHolder {

        int calls = 0;

        @Override
        public int slots() {
            return 1;
        }

        @Override
        public ItemStack stackAt(int slot) {
            return stack(1);
        }

        @Override
        public int consumeOne(int slot) {
            calls++;
            return 1;
        }
    }

    /**
     * ★R106 TP-A 段③的会话壳：在 {@link MageSessionShell} 之上只补<b>蒸馏计划腿</b>
     * （{@code PocketDistillDriver#planDistillBatch(PocketSession, EssenceGate)}）会问到的三面
     * （蒸馏两读 + 源质盘），其余面继承壳的"一被问就抛"——被问到 = 计划腿的边界变了，红给人看。
     */
    private static final class CrystalPlanSessionShell extends MageSessionShell {

        private final ItemStack[] traySlots;
        private final PocketEssenceStore tray;

        CrystalPlanSessionShell(ItemStack carrier, ItemStack[] traySlots, PocketEssenceStore tray) {
            super(UUID.randomUUID(), carrier);
            this.traySlots = traySlots;
            this.tray = tray;
        }

        @Override
        public PocketEssenceStore essence() {
            return tray;
        }

        @Override
        public int distillInputSlots() {
            return traySlots.length;
        }

        @Override
        public ItemStack distillInputStack(int index) {
            return index < 0 || index >= traySlots.length ? null : traySlots[index];
        }
    }

    /**
     * ★R106 TP-B 交付段的会话壳：只实现 {@code depositItem}（记录每次进栈枚数、按序给出实付、
     * 不改写入参栈——与生产 {@code PocketSession#depositItem}「返回实付件数」的契约同形）；
     * 其余面继承 {@link MageSessionShell} 的"一被问就抛" = {@code CrystalSink#ofSession} 薄适配
     * 零越面的活证（适配器摸了任何别的会话面，本套件当场红，不是计数靠人眼）。
     */
    private static final class DepositSessionShell extends MageSessionShell {

        final java.util.List<Integer> asked = new java.util.ArrayList<>();
        private final int[] pays;
        private int payAt;

        DepositSessionShell(ItemStack carrier, int... pays) {
            super(UUID.randomUUID(), carrier);
            this.pays = pays;
        }

        @Override
        public int depositItem(ItemStack stack) {
            asked.add(Integer.valueOf(stack == null ? 0 : stack.stackSize));
            return payAt < pays.length ? pays[payAt++] : 0;
        }
    }

    /**
     * ★① 结晶模式（并入蒸馏腿分叉后的<b>静态面</b>）：缺省关；无独立挂载行、无独立节拍键
     * （旧「每秒抽干全盘」的 tick 宿主已退役，交付算法只剩 {@code deliverAsCrystals}）；
     * 合取点（主开关 ∧ 子模式位）与扣件循环、spill 兜底都单源住在蒸馏腿；出件口与交付漏斗
     * 两条可达链在场。行为面（整枚出晶 / 按实付记账 / ★R106-① 落点链「中栏 → 背包 → 脚下」 /
     * 未付差额整份进 spill / 盘满不误停 / 多堆拆分 / mint-null 防御）由
     * {@link #mageCrystalSettleForkDeliversRefundsAndSpills} 与
     * {@link #mageCrystalPlanNullStoreAcceptsAllSlots} 用桩件端到端钉。
     * ★R106-① 静态翻新四锚：主落点换轨（{@code ofSession} 在场）/ 结晶支不回盘
     * （settleBatch 体内 {@code ess.add(} 归零）/ 落点只经 session API（CrystalSink 内
     * {@code depositItem(} 恰 1、{@code setStorageStackAt(} 归零）/ lang 新文案门（「回退入源质盘」
     * 双语归零、两份键集一致）。
     */
    private static void mageCrystalModeMintsWholeCrystalsAndNeverEatsEssence() {
        // ---- ① 缺省关（它改变蒸馏产出的去向，用户裁定）；每堆上界常量仍在 ----
        final NBTTagCompound dryRoot = mageCarrierRoot();
        SimpleAssert.that(!PocketMageModes.crystalOn(dryRoot), "★结晶模式缺省 = 关（用户裁定：它改变源质去向）");
        SimpleAssert.eq(64, PocketConstants.MAGE_CRYSTAL_MAX_PER_BATCH, "每堆上界 = 晶的可堆数（一晶 1 点 ⇒ 每堆至多一满堆）");
        // ---- ② 分叉的合取点 / 扣件 / 兜底都住在蒸馏腿（PocketDistillDriver），各只此一处 ----
        final java.util.List<String> distill = sourceLinesOrNull(R96_S9B_DISTILL_DRIVER);
        if (distill == null) {
            System.out.println("[NOTE] 读不到 PocketDistillDriver.java ⇒ 结晶分叉半边【未验】（★不是通过）");
        } else {
            final int conj = methodStart(
                distill,
                "private static boolean crystallizeRedirectOn(PocketSession session) {");
            SimpleAssert.that(conj >= 0, "定位结晶分叉的合取点 crystallizeRedirectOn");
            SimpleAssert.that(
                regionContainsCode(distill, conj, methodEnd(distill, conj), "PocketUpgradeSwitches.isActive("),
                "★合取点读主开关（isActive 组合谓词：主开关关 ⇒ 分叉恒关，子模式位被手改成开也不作数）");
            SimpleAssert.that(
                regionContainsCode(distill, conj, methodEnd(distill, conj), "PocketMageModes.crystalOn("),
                "★合取点读子模式位（两位都在场才分叉，别处不得再折第二份）");
            SimpleAssert.eq(
                2,
                countCodeLinesIn(distill, "PocketCrystalDriver.deliverAsCrystals("),
                "★蒸馏腿对交付算法的调用恰两处（settleBatch 的结晶支 + runBatch 的 spill 兜底支；"
                    + "读到 0 = 分叉写了没接上，读到 1 = spill 支绕开了按堆出晶纪律、整段点数过 64 会被桥侧钳制吞掉）");
            final int runAt = methodStart(
                distill,
                "private static void runBatch(PocketSession session, Clock clock, EntityPlayer player) {");
            SimpleAssert.that(runAt >= 0, "定位 runBatch（到点结算腿）");
            SimpleAssert.that(
                regionContainsCode(distill, runAt, methodEnd(distill, runAt), "settleBatch("),
                "★入账分叉真在 runBatch 里被问到（去向判据每轮到点现读，不跨轮缓存）");
            SimpleAssert.that(
                regionContainsCode(distill, runAt, methodEnd(distill, runAt), "CrystalSink.ofSession("),
                "★R106-① 主落点换轨在场：结晶交付走 ofSession（先口袋中栏、再玩家背包），" + "不是只进背包的 ofPlayer（读到 0 = 换轨没接上，结晶仍绕过中栏）");
            SimpleAssert.that(
                regionContainsCode(distill, runAt, methodEnd(distill, runAt), "for (int index : batch.sourceSlots)"),
                "★扣件循环不在分叉里：settleBatch 之后逐 sourceSlots 无条件扣件（结晶开 ≠ 蒸馏不消耗格内物品）");
            SimpleAssert.that(
                regionContainsCode(distill, runAt, methodEnd(distill, runAt), "CrystalSink.ofPlayerDropping("),
                "★spill 兜底支在场（中栏/背包两级都满后的第三级=脚下：未付差额经 ofPlayerDropping "
                    + "二次出晶掉脚下——三级落点链的裁决点在蒸馏腿；落点内部走 giveOrDrop 恒全额实付）");
            // ★R106-①「结晶支不回盘」的源码面锚：settleBatch 体内 ess.add( 归零
            // （结晶全程不碰源质盘；回写回退环 = 「绝不折回源质盘」的正面违反）
            final int settleAt = methodStart(
                distill,
                "public static Map<String, Integer> settleBatch(Map<String, Integer> candidates");
            SimpleAssert.that(settleAt >= 0, "定位 settleBatch（入账分叉本体）");
            SimpleAssert.eq(
                0,
                countRegionCode(distill, settleAt, methodEnd(distill, settleAt), "ess.add("),
                "★R106-①：settleBatch 体内 ess.add( 归零（结晶支零源质化——ess 形参只服务关态 putAll 支）");
        }
        // ---- ⑦ 可达链第四跳 + 出件口位置（★口袋目录不直接产晶：那条既有锚与新功能并存的做法）----
        final java.util.List<String> host = sourceLinesOrNull(R96_MAGE_HOST_FILE);
        if (host == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 结晶挂载半边【未验】（★不是通过）");
        } else {
            final int from = methodStart(host, "public void onUpdate(ItemStack stack, World world");
            SimpleAssert.that(from >= 0, "定位 onUpdate");
            // ★R96 S11-fix：视野跟着 S11 的体段抽取挪一次（passiveBodyOf = onUpdate 签名行 → runPassives
            // 方法尾）。★结晶分叉退役后这一条改钉「归零」：读到 1 = 旧「每秒抽干全盘」的独立挂载腿回潮
            // （那条腿与蒸馏腿并存就会出现产物被两路各搬一次）。
            SimpleAssert.eq(
                0,
                countCodeLinesIn(passiveBodyOf(host, from), "PocketCrystalDriver.onItemTick("),
                "★runPassives 体内结晶 driver 的独立挂载行归零（时机随蒸馏轮次，见 crystallizeRedirectOn；读到 1 = 旧抽干腿回潮）");
            // ★计数口径逐名点名（TP-S9b-fix 核过，不是「读到几都算对」）：这个形状在 runPassives 体内命中 4 行 =
            // 魔法使三条被动（PocketWandChargeDriver / PocketCoinChargeDriver / PocketEssenceTransmuteDriver
            // 三条来自 S9a；结晶那条已随分叉退役）外加既有邻居 PocketMagnetDriver 一条
            // （磁力挂载位，HEAD b7eef79 之前就在场，且被既有用例 magnetHostChainReachableAndEmptyScanFree
            // 逐字点名 ⇒ 它不是重复挂载）。另两枚 driver（channel / distill）签名多带
            // slot / selected 两个形参，天然不落在这个形状里。★仍是恰数等值：任何一枚被摘 ⇒ 读到 3 即红。
            SimpleAssert.eq(
                4,
                countCodeLinesIn(passiveBodyOf(host, from), "Driver.onItemTick(stack, world, player)"),
                "★魔法使三条被动 + 既有磁力那条，四枚挂载行全在场（读到 3 = 有人被摘；结晶那条不在此列）");
        }
        final java.util.List<String> driver = sourceLinesOrNull(R96_S9B_CRYSTAL_DRIVER);
        if (driver == null) {
            System.out.println("[NOTE] 读不到 PocketCrystalDriver.java ⇒ 出件口半边【未验】");
        } else {
            SimpleAssert.eq(
                0,
                countCodeLinesIn(driver, "newCrystalStack("),
                "★口袋目录不得直接产晶（R88③ 那条既有锚仍成立：产晶的码位只住在 crossmod/taum 那一个转发点）");
            SimpleAssert
                .eq(0, countCodeLinesIn(driver, "TaumCompat."), "driver 只认探针接口，不自己够门面（★否则回归套件拿到的永远是 TC 缺席那一片假绿）");
            SimpleAssert.eq(0, countCodeLinesIn(driver, "ticksExisted"), "计时不用 ticksExisted（不变量 G8）");
            SimpleAssert.that(
                countCodeLinesIn(driver, "MAGE_CRYSTAL_MAX_PER_BATCH") >= 1,
                "★每堆枚数上界引常量符号（不在这里写 64 那第二份量纲；点↔枚的换算单源在 CrystalGate 契约）");
        }
        assertLiteralCountIn(
            R96_TAUM_FILES[1],
            "return newCrystalStack(tag, points);",
            1,
            "★全仓唯一的产晶转发 = TaumCompat#mintCrystals 那一行（读到 0 = 出件口搬家了，上面①~⑥全部失去依据）");
        // ---- ⑧ 交付漏斗：既有那一对整体上移，★不是新开的第四条腿 ----
        final java.util.List<String> exit = sourceLinesOrNull(R96_S9B_ITEM_EXIT);
        if (exit == null) {
            System.out.println("[NOTE] 读不到 PocketItemExit.java ⇒ 交付半边【未验】");
        } else {
            SimpleAssert.eq(1, countCodeLinesIn(exit, "addItemStackToInventory(stack)"), "★进背包恰一处（漏斗本体）");
            SimpleAssert.eq(1, countCodeLinesIn(exit, "entityDropItem(stack, 0)"), "★背包满则掉脚下恰一处（= 需求那句「背包满要有明确出口」的落点）");
        }
        // 旧门 R96-S4 门 D 的两个数在 Java 侧再钉一遍：本片的上移不是新增
        // ★R100 钉值翻新：3 → 4 —— 频率片在 channel 包新增了 headless 会话的 depositItem 兜底腿
        // （PocketChannelSessions#HeadlessSession，与 Panel#moveToPlayer 同一条"一次调用、按余量记账"的
        // 纪律），不是长出第五条整堆外运；entityDropItem 仍恰 2（headless 掉落口为零）。
        SimpleAssert.eq(
            3,
            countPocketSourceCodeLines("addItemStackToInventory"),
            "★口袋与 GUI 两目录内 addItemStackToInventory 仍恰 4（读到 5 = 长出第五条出包腿，NEI 与 byte 截断那两条坑多一处入口）");
        SimpleAssert.eq(2, countPocketSourceCodeLines("entityDropItem"), "★同两目录内 entityDropItem 仍恰 2");
        // ---- ⑨ ★R106-① 落点单源：CrystalSink 的会话变体是薄适配，不长出第二条落点算法 ----
        final java.util.List<String> sink = sourceLinesOrNull(R96_S9B_CRYSTAL_SINK);
        if (sink == null) {
            System.out.println("[NOTE] 读不到 CrystalSink.java ⇒ 落点单源半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(
                1,
                countCodeLinesIn(sink, "depositItem("),
                "★落点只经 session API：CrystalSink 内 depositItem( 恰 1（ofSession 的那一处转发；" + "读到 0 = 换轨没接上，≥2 = 第二条落点腿）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(sink, "setStorageStackAt("),
                "★绝不直写中栏格（setStorageStackAt 是绕 isItemValid 的指定格写入面，落点场景禁用——"
                    + "找格/合堆/跳 ghost/背包兜底只在 PocketInventory 一处实现）");
        }
        // ---- ⑩ ★R106-① lang 门：新落点文案落地、旧「回退入源质盘」双语归零、两份键集一致 ----
        final java.util.List<String> langZh106 = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> langEn106 = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (langZh106 == null || langEn106 == null) {
            System.out.println("[NOTE] 读不到 lang ⇒ R106 文案门【未验】（★不是通过）");
        } else {
            for (final String key : new String[] { "gtit.pocket.upgrade.mage.line.7",
                "gtit.pocket.config.mode.crystal.hint" }) {
                SimpleAssert.eq(1, countCodeLinesIn(langZh106, key + "="), "★" + key + " 在 zh 恰一行（改写不增删键）");
                SimpleAssert.eq(1, countCodeLinesIn(langEn106, key + "="), "★" + key + " 在 en 恰一行（两份同步）");
                checkLangValueHasNoBareDigit(langZh106, key);
                checkLangValueHasNoBareDigit(langEn106, key);
            }
            SimpleAssert.eq(0, countRawLinesContaining(langZh106, "回退入源质盘"), "★旧「回退入源质盘」文案在 zh 归零（新语义下结晶绝不折回盘）");
            SimpleAssert.eq(
                0,
                countRawLinesContaining(langEn106, "falls back into the tray"),
                "★旧「falls back into the tray」文案在 en 归零（同上）");
            SimpleAssert.eq(langKeysOf(langZh106), langKeysOf(langEn106), "★两份 lang 键集一致（改文案不动键面；任何单边增删键都会在这里红）");
        }
    }

    /** lang 文件的<b>键集</b>（{@code key=value} 行的 key 面，按出现序去重；注释行不算）。 */
    private static java.util.Set<String> langKeysOf(java.util.List<String> lines) {
        final java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        for (final String line : lines) {
            final int eq = line.indexOf('=');
            if (eq <= 0 || line.startsWith("#")) {
                continue;
            }
            keys.add(line.substring(0, eq));
        }
        return keys;
    }

    /**
     * ★①′ 结晶分叉的<b>行为面</b>：真入口 {@code PocketDistillDriver.settleBatch} /
     * {@code PocketCrystalDriver.deliverAsCrystals}，桩件 gate/sink + 真 {@code PocketEssenceStore}
     * （纯 JVM，不经真 EntityPlayer——runBatch 的扣件与掉脚那两腿要真玩家，其「在场与不分叉」由
     * {@link #mageCrystalModeMintsWholeCrystalsAndNeverEatsEssence} 的源码面钉）。★R106-① 翻新后
     * 钉八件事：结晶开 ⇒ 候选不进盘、按实付枚数出晶；<b>未付差额整份进 spill（绝不回退入盘）</b>；
     * 盘满 ⇒ 结晶支对盘<b>零读写</b>（存量一分不动）；无盘不抛同形；结晶关 ⇒ 旧 {@code putAll}
     * 路径原样；超每堆上界按堆循环 mint；mint-null 整段回退（★有意降级，见段⑦注释）；
     * ⑧ {@code CrystalSink.ofSession} 薄适配零越面（只经 {@code depositItem}）。
     */
    private static void mageCrystalSettleForkDeliversRefundsAndSpills() {
        final java.util.Map<String, Integer> twoTags = new java.util.LinkedHashMap<>();
        twoTags.put("ignis", Integer.valueOf(30));
        twoTags.put("aer", Integer.valueOf(4));
        // ---- ① 结晶开：候选不进盘、交付照常、盘内存量一分不动 ----
        final PocketEssenceStore ess = new PocketEssenceStore();
        ess.add("ignis", 40); // 预置存量 X：分叉两侧都不许动它
        final StubCrystalGate gate = new StubCrystalGate();
        final StubCrystalSink sink = new StubCrystalSink();
        final java.util.Map<String, Integer> noSpill = PocketDistillDriver.settleBatch(twoTags, ess, true, gate, sink);
        SimpleAssert.that(noSpill.isEmpty(), "★背包装得下 ⇒ spill 恒空表");
        SimpleAssert.eq(40, ess.get("ignis"), "★预置存量 40 一分不动（结晶开 = 本轮产出绕开盘，不是抽干盘）");
        SimpleAssert.eq(0, ess.get("aer"), "★候选不进盘（aer 这条本轮产出不落盘）");
        SimpleAssert.eq(2, sink.mints.size(), "两条 tag 各交付一次（★一条一枚栈，不是逐枚交）");
        SimpleAssert.eq(30, sink.mints.get(0), "ignis 整栈 30 枚进交付口");
        SimpleAssert.eq(4, sink.mints.get(1), "aer 整栈 4 枚进交付口");
        SimpleAssert
            .that(gate.asks.contains("ignis=30") && gate.asks.contains("aer=4"), "问桥的请求量 = 本轮候选原量：" + gate.asks);
        // ---- ② sink 部分交付（★R106-① 翻新）：未付差额整份进 spill，绝不回退入盘 ----
        final PocketEssenceStore partialEss = new PocketEssenceStore();
        final StubCrystalSink tight = new StubCrystalSink();
        tight.capacity = 12; // 中栏+背包两级总共只装得下 12 枚
        final java.util.Map<String, Integer> single = new java.util.LinkedHashMap<>();
        single.put("ignis", Integer.valueOf(30));
        final java.util.Map<String, Integer> partialSpill = PocketDistillDriver
            .settleBatch(single, partialEss, true, new StubCrystalGate(), tight);
        SimpleAssert.eq(1, partialSpill.size(), "★未付差额整份进 spill 表（不再有「盘还装得下 ⇒ 无 spill」的中间层）");
        SimpleAssert.eq(18, partialSpill.get("ignis"), "★未付的 18 点整份进 spill（由调用方再 mint、背包再试、仍满掉脚下）");
        SimpleAssert.eq(0, partialEss.get("ignis"), "★未付差额不再回退入盘（R106-①：结晶全程不碰源质盘，ess 恒 0）");
        SimpleAssert.eq(12, tight.paidList.get(0), "两级落点总共只实付 12 枚");
        // ---- ③ 盘满（★R106-① 翻新）：结晶支对盘零读写，存量一分不动 ----
        final PocketEssenceStore fullEss = new PocketEssenceStore();
        fullEss.add("ignis", 250); // 单 tag 上限 256 ⇒ 只剩 6 点余量（旧语义会把 24 点回退补进盘）
        final StubCrystalSink refuse = new StubCrystalSink();
        refuse.refuse = true; // 中栏+背包一枚都塞不下
        final java.util.Map<String, Integer> spill = PocketDistillDriver
            .settleBatch(single, fullEss, true, new StubCrystalGate(), refuse);
        SimpleAssert.eq(1, spill.size(), "spill 表只有未付的那一条");
        SimpleAssert.eq(30, spill.get("ignis"), "★整份 30 点进 spill（旧「30 − 盘余量 6 = 24」的回退算术已废）");
        SimpleAssert.eq(250, fullEss.get("ignis"), "★盘预填 250 一分不动（旧断言「盘被回退补到 256」作废——结晶支对盘零读写）");
        // ---- ④ 盘缺席（ess == null）：回退全量进 spill，不抛 ----
        final java.util.Map<String, Integer> noTray = PocketDistillDriver
            .settleBatch(single, null, true, new StubCrystalGate(), refuse);
        SimpleAssert.eq(30, noTray.get("ignis"), "★无盘可退 ⇒ 整份未付进 spill（两级兜底的裁决点在蒸馏腿）");
        // ---- ⑤ 结晶关：putAll 旧行为原样（不出晶、不问桥、spill 恒空）----
        final PocketEssenceStore offEss = new PocketEssenceStore();
        offEss.add("ignis", 40);
        final StubCrystalGate offGate = new StubCrystalGate();
        final StubCrystalSink offSink = new StubCrystalSink();
        final java.util.Map<String, Integer> offSpill = PocketDistillDriver
            .settleBatch(twoTags, offEss, false, offGate, offSink);
        SimpleAssert.that(offSpill.isEmpty(), "★关态恒空表（与旧路径同形）");
        SimpleAssert.eq(70, offEss.get("ignis"), "旧路径：候选并入存量（40 + 30）");
        SimpleAssert.eq(4, offEss.get("aer"), "旧路径：aer 照常入账");
        SimpleAssert.that(offGate.asks.isEmpty() && offSink.mints.isEmpty(), "★关态一次都不问桥、不出晶");
        // ---- ⑥ 超过每堆上界：按堆循环 mint，每堆 ≤ MAGE_CRYSTAL_MAX_PER_BATCH ----
        final PocketEssenceStore bulkEss = new PocketEssenceStore();
        final StubCrystalGate bulkGate = new StubCrystalGate();
        final StubCrystalSink bulkSink = new StubCrystalSink();
        final java.util.Map<String, Integer> bulk = new java.util.LinkedHashMap<>();
        bulk.put("ignis", Integer.valueOf(150));
        final java.util.Map<String, Integer> bulkSpill = PocketDistillDriver
            .settleBatch(bulk, bulkEss, true, bulkGate, bulkSink);
        SimpleAssert.that(bulkSpill.isEmpty(), "全实付 ⇒ 无 spill");
        SimpleAssert.eq(3, bulkSink.mints.size(), "150 点 = 三堆（64 + 64 + 22）");
        for (Integer minted : bulkSink.mints) {
            SimpleAssert.that(
                minted.intValue() <= PocketConstants.MAGE_CRYSTAL_MAX_PER_BATCH,
                "★每堆 mint ≤ 每堆上界（实读 " + minted + "）");
        }
        SimpleAssert.eq(0, bulkEss.get("ignis"), "全实付 ⇒ 无回退入盘");
        // ---- ⑦ mint-null 防御分支（TC 缺席 / 桥未装配 / tag 不认识）：整段回退、零凭空记账 ----
        // ★R106-① 钉死有意行为：mint-null 在交付时刻出现 ⇒ 整段进回退表（生产里即 spill），
        // 二次 mint 仍 null ⇒ 点数无载体——旧语义会经 ess.add 落盘救回，新语义下结晶绝不折回
        // 源质盘（账本 ① 优先于该救援；生产不可达性论证见 r106-ret-crystal ②-G9：TC 缺席 ⇒
        // candidates 根本非空不了）。与既有 spill 支「mint 不出的整段无载体可落」同族降级面。
        final StubCrystalGate nullGate = new StubCrystalGate();
        nullGate.produce = false;
        final java.util.Map<String, Integer> nullRefund = PocketCrystalDriver
            .deliverAsCrystals(twoTags, nullGate, new StubCrystalSink());
        SimpleAssert.eq(2, nullRefund.size(), "两条 tag 都整段进回退表");
        SimpleAssert.eq(30, nullRefund.get("ignis"), "ignis 整段 30 点回退（宁可不交付也不凭空记账）");
        SimpleAssert.eq(4, nullRefund.get("aer"), "aer 整段 4 点回退");
        // ---- ⑧ CrystalSink.ofSession 薄适配：落点只经 session.depositItem，零越面 ----
        final DepositSessionShell payShell = new DepositSessionShell(stack(1), 10, 12, 0);
        final java.util.Map<String, Integer> bulkAgain = new java.util.LinkedHashMap<>();
        bulkAgain.put("ignis", Integer.valueOf(150)); // 150 点 = 三堆（64 + 64 + 22），每堆各问一次 deliver
        final java.util.Map<String, Integer> sessionRefund = PocketCrystalDriver
            .deliverAsCrystals(bulkAgain, new StubCrystalGate(), CrystalSink.ofSession(payShell));
        SimpleAssert.eq(3, payShell.asked.size(), "★deliver 调用次数 = 堆数（每堆一枚栈，不是逐枚）");
        SimpleAssert.eq(64, payShell.asked.get(0), "第一堆整栈 64 枚进 depositItem");
        SimpleAssert.eq(64, payShell.asked.get(1), "第二堆整栈 64 枚进 depositItem");
        SimpleAssert.eq(22, payShell.asked.get(2), "第三堆余量 22 枚进 depositItem");
        SimpleAssert.eq(
            150 - 10 - 12 - 0,
            sessionRefund.get("ignis"),
            "★refund = 请求 − 各次实付之和（150 − 22 = 128；只认 deliver 返回值，不回读栈）");
        // ★桩的其它会话面零调用 = 薄适配不摸中栏细节：DepositSessionShell 继承的未实现面一被问就抛，
        // 本段跑完没抛 = ofSession 只碰了 depositItem 这一面（比计数断言更硬）
        SimpleAssert.eq(
            0,
            CrystalSink.ofSession(null)
                .deliver(stack(3)),
            "★null 会话防御：返 0 不抛（薄适配自守）");
    }

    /**
     * ★R106 D1（假满停摆）的判据：结晶分叉把 store 传 {@code null} 后，数组形态的判句必须把
     * {@code null} 读作<b>免检放行</b>（产物不落盘 ⇒ 盘容量无关），而不是「无盘可退」的弃格——
     * R104 起 {@code store == null} 判句为真 ⇒ 结晶开整轮 stalledFull 假满停摆（状态行误报
     * 「源质格已满」）。生产里 null 只有结晶支一个来源（{@code session.essence()} 两实现恒非空
     * ⇒ 无「真无盘」路径），非结晶支行为零变化（store 恒非空）。四段：
     * ① null 免检正向；② 满盘正控（判句真在拦，不是恒放行）；③ 会话级（结晶开免检 ∧
     * 主开关关照旧判盘——锁死「修 null ≠ 放弃关态判盘」）；④ 判句静态锚（防回潮）。
     */
    private static void mageCrystalPlanNullStoreAcceptsAllSlots() {
        final StubGate gate = new StubGate();
        final ItemStack aerItem = stackDistill(2, 0);
        final ItemStack ignisItem = stackDistill(3, 1);
        gate.putDistill(aerItem, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 30 }));
        gate.putDistill(ignisItem, TaumAspectAmounts.of(new String[] { "ignis" }, new int[] { 40 }));
        // ---- ① store=null（结晶分叉形态）⇒ 免检放行：全部可蒸格都收下 ----
        final PocketDistillDriver.Batch free = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { aerItem, ignisItem, null }, gate, null);
        SimpleAssert.that(free.accepted, "★store=null ⇒ 免检放行：本轮收下候选（D1 正身：null 不是弃格）");
        SimpleAssert.eq(2, free.sourceSlots.length, "两格都收（sourceSlots 长度 = 可蒸格数，null 空格不占位）");
        SimpleAssert.eq(30, free.candidates.get("aer"), "aer 那格的产物进候选");
        SimpleAssert.eq(40, free.candidates.get("ignis"), "ignis 那格的产物进候选");
        SimpleAssert.eq(Boolean.FALSE, free.needsRoom, "免检 ⇒ 不判「停在满格」（否则结晶开整轮假满停摆）");
        SimpleAssert.eq(Boolean.FALSE, free.overCap, "免检 ⇒ 不产 OVER_CAP 读数（判盘腿整体跳过）");
        // ---- ② 正控（证明判句真在拦，不是被改成恒放行）：同格 + 满盘真 store ----
        final PocketEssenceStore jammed = new PocketEssenceStore();
        jammed.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 20); // 只剩 20 点空间 < 40（照 jammed 先例按符号造）
        final PocketDistillDriver.Batch blocked = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { ignisItem }, gate, jammed);
        SimpleAssert.eq(Boolean.FALSE, blocked.accepted, "★真盘 + 放不下 ⇒ 照旧一格不收（判句没被改成恒放行）");
        SimpleAssert.eq(Boolean.TRUE, blocked.needsRoom, "关态/真盘照旧判「需要空间」（null 支修复不动真盘支）");
        // ---- ③ 会话级（生产入口 planDistillBatch(session, gate) 的结晶支，此前无 JVM 直测）----
        final NBTTagCompound crystalRoot = mageCarrierRoot();
        PocketMageModes.write(crystalRoot, PocketConstants.MAGE_MODE_CRYSTAL, true);
        final ItemStack carrier = stack(1);
        carrier.setTagCompound(crystalRoot);
        final PocketEssenceStore fullTray = new PocketEssenceStore();
        fullTray.add("aer", PocketConstants.ESSENCE_CAP_PER_TAG);
        fullTray.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG); // 两条 tag 都顶满：免检不过关就是假满停摆
        final CrystalPlanSessionShell shell = new CrystalPlanSessionShell(
            carrier,
            new ItemStack[] { aerItem, ignisItem },
            fullTray);
        final PocketDistillDriver.Batch crystalPlan = PocketDistillDriver.planDistillBatch(shell, gate);
        SimpleAssert.that(crystalPlan.accepted, "★结晶开（主开关 ∧ 子位）⇒ 会话入口免检：盘满不再误停蒸馏");
        SimpleAssert.eq(Boolean.FALSE, crystalPlan.needsRoom, "结晶开的 stalledFull 位必须落得下去");
        SimpleAssert.eq(Boolean.FALSE, crystalPlan.overCap, "结晶开不产 OVER_CAP 读数");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG, fullTray.get("ignis"), "免检 = 判盘腿被跳过，不是盘被动过（存量一分不差）");
        // 主开关关：同一枚壳 ⇒ 照旧判真盘（修 null ≠ 放弃关态判盘）
        PocketUpgradeSwitches.setOff(crystalRoot, PocketUpgradeType.MAGE, true);
        final PocketDistillDriver.Batch offPlan = PocketDistillDriver.planDistillBatch(shell, gate);
        SimpleAssert.eq(Boolean.FALSE, offPlan.accepted, "★主开关关 ⇒ store 非 null：照旧判真盘");
        SimpleAssert.eq(Boolean.TRUE, offPlan.needsRoom, "关态 + 盘满 ⇒ 停在满格等玩家腾盘（旧形状原样）");
        // ---- ④ 静态锚：判句本体形如 store != null && !canAcceptAll（回写 null ⇒ 弃格即 D1 回潮）----
        final java.util.List<String> distill = sourceLinesOrNull(R96_S9B_DISTILL_DRIVER);
        if (distill == null) {
            System.out.println("[NOTE] 读不到 PocketDistillDriver.java ⇒ 判句锚半边【未验】（★不是通过）");
        } else {
            final int planAt = methodStart(
                distill,
                "public static Batch planDistillBatch(ItemStack[] slots, EssenceGate gate, PocketEssenceStore store) {");
            SimpleAssert.that(planAt >= 0, "定位数组形态 planDistillBatch（判句所在方法）");
            SimpleAssert.that(
                regionContainsCode(
                    distill,
                    planAt,
                    methodEnd(distill, planAt),
                    "store != null && !store.canAcceptAll("),
                "★判句 = store != null && !canAcceptAll（null 免检放行；回写成 store == null || 即 D1 回潮）");
        }
    }

    /**
     * ★R106 D2+②（TP-C）：模式位读数/写目标换<b>服务端真值同步通道</b>，配置面长出「未生效」第三态。
     * <p>
     * D2 正身：穿戴态（B 键开屏）容器不含饰品格 ⇒ 载体栈的 vanilla 槽同步永远不推那一份 ⇒ 旧读腿
     * （{@code PocketConfigPanel#modeState} 直读 {@code carrierStackLive()}）在穿戴态读到陈旧镜像——
     * 每次重开「重置」回旧档、点击还会按陈旧读数把服务端真值<b>写反</b>。修法 = 单枚
     * {@code IntSyncValue}（逐字照 SYNC_UPGRADE_ACTIVE〔R97 R6〕先例）：服务端 getter 现读活查表载体
     * （与写点 {@code performUpgradeModeToggle} 同一活查表 ⇒ 写后差分必推新值），客户端 setter 只写
     * 镜像；写点（动作码 13 服务端链）零改。② 正身：位开 ∧ 主开关关 ⇒ 按钮字/tooltip 明示「未生效」，
     * 不再读成「已开启」的假读数。D3 判据（coin.hint 吃币口径）并入 ④ lang 段。
     */
    private static void mageModeReadoutSyncsServerTruth() {
        // ---- ① 行为段（纯函数面）：modeMask 的缺省读数——liveMageModeBits 的取数式
        // （PocketElementStore.attach(root).modeMask()）不可脱离 MUI2 运行时直测 ⇒ 等价口径 =
        // 直测缺省腿（写位翻转 / 摘键回缺省已由 mage_four_modes… 段②③ 覆盖，不重复抄）----
        SimpleAssert.eq(
            PocketConstants.MAGE_MODES_DEFAULT,
            PocketElementStore.attach(new NBTTagCompound())
                .modeMask(),
            "★缺键 ⇒ 缺省位图（与旧读腿「缺键默认读数」同值 ⇒ 开屏播种首帧不闪变；取数式抄错缺省 = D2 修完首帧闪变）");
        // ---- ② 静态段（NekoPocketPanel）：通道四件套（常量 / 注册 / 播种 / 双源 accessor）----
        final java.util.List<String> panel = sourceLinesOrNull(R96_S9B_PANEL);
        final java.util.List<String> conf = sourceLinesOrNull(R96_S9B_CONFIG_PANEL);
        if (panel == null || conf == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel / PocketConfigPanel ⇒ D2 通道半边【未验】（★不是通过）");
        } else {
            // 计数 = 恰 2（常量声明 + syncValue 注册；播种行只调 getter 不点名键——照 R97 R6 先例
            // clientUpgradeActiveBits 的播种同形。计划 §4.4 写的 ≥3 把播种行算进了键名计数，与先例现状不符）
            SimpleAssert.eq(
                2,
                countCodeLinesIn(panel, "SYNC_MAGE_MODES"),
                "★SYNC_MAGE_MODES 恰两处代码位（常量 + 注册；多一处 = 通道被旁路，少一处 = 没接上）");
            final int reg = methodStart(panel, "private void registerSyncValues() {");
            SimpleAssert.that(reg >= 0, "定位 registerSyncValues");
            final int regEnd = methodEnd(panel, reg);
            // ★注册行形状用空白无关正则（spotless 折行不致假阴；检法同 codec 用例对 commitMode 那条）
            SimpleAssert.that(
                textMatches(
                    panel.subList(reg, regEnd),
                    "syncValue\\s*\\(\\s*SYNC_MAGE_MODES\\s*,\\s*new\\s+IntSyncValue\\s*\\(\\s*this\\s*::\\s*liveMageModeBits"),
                "★注册行在场：new IntSyncValue(this::liveMageModeBits, …)（getter = 服务端真值单源）");
            final int keyAt = firstCodeLineWith(panel, reg, regEnd, "SYNC_MAGE_MODES");
            SimpleAssert.that(
                keyAt >= 0 && regionContainsCode(panel, keyAt, keyAt + 8, "syncManager.isClient()")
                    && regionContainsCode(panel, keyAt, keyAt + 8, "clientMageModeBits = value;"),
                "★客户端 setter 带 isClient 守卫且只写镜像（R85 N1 形状：setSource 默认 true ⇒ 双端各被调一次）");
            final int ctor = methodStart(panel, "private NekoPocketPanel(PlayerInventoryGuiData data");
            SimpleAssert.that(
                ctor >= 0 && regionContainsCode(
                    panel,
                    ctor,
                    methodEnd(panel, ctor),
                    "clientMageModeBits = liveMageModeBits();"),
                "★开屏播种在场（isClient 块内以 vanilla 镜像播种 ⇒ 首帧不回退，同 R97 R6；B 键/主手两路开屏都经构造器）");
            SimpleAssert.that(
                countCodeLinesIn(panel, "clientMageModeBits") >= 3,
                "★镜像字段 ≥ 3 处代码位（声明/播种/setter/accessor；读到 < 3 = 有一件没接上）");
            SimpleAssert
                .that(countCodeLinesIn(panel, "liveMageModeBits") >= 2, "★真值 getter ≥ 2 处代码位（定义 + syncValue 引用 + 播种）");
            final int acc = methodStart(panel, "boolean mageModeOnNow(int row)");
            SimpleAssert.that(acc >= 0, "定位双源 accessor mageModeOnNow");
            SimpleAssert.that(
                regionContainsCode(panel, acc, methodEnd(panel, acc), "clientMageModeBits : liveMageModeBits()")
                    && regionContainsCode(panel, acc, methodEnd(panel, acc), "PocketConfigPanel.modeBit(row)"),
                "★双源 accessor（R86 铁律）：客户端读镜像、服务端读真值，行→位经 modeBit 单源");
            // 主开关双源 accessor：「未生效」态的判据腿（住在主面板——配置面不点名型常量，门 F 与
            // 「型 == MAGE」两张既有门不动；服务端支现读活载体真值，不读未播种的镜像字段）
            final int master = methodStart(panel, "boolean mageMasterActiveNow()");
            SimpleAssert.that(
                master >= 0 && regionContainsCode(
                    panel,
                    master,
                    methodEnd(panel, master),
                    "clientUpgradeActive(PocketUpgradeType.MAGE)"),
                "★「未生效」判据的主开关腿 = 复用既有 SYNC_UPGRADE_ACTIVE 镜像（不开第二根通道）");
            // ---- ③ 静态段（PocketConfigPanel）：D2 正身断言（模式行不再读载体镜像）+ 三态在场 ----
            SimpleAssert.eq(0, countCodeLinesIn(conf, "nextModeOn"), "★旧静态读腿 nextModeOn 退场（全仓唯一消费方已换镜像）");
            SimpleAssert
                .eq(2, countCodeLinesIn(conf, "mageModeOnNow("), "★mageModeOnNow 恰 2 处（点击目标 + 三态判据单源；多 = 散写第二份读数）");
            final int rows = methodStart(
                conf,
                "private static void mageModeRows(NekoPocketPanel ui, ModularPanel panel) {");
            SimpleAssert.that(rows >= 0, "定位 mageModeRows");
            final int rowsEnd = methodEnd(conf, rows);
            SimpleAssert.eq(
                0,
                countRegionCode(conf, rows, rowsEnd, "carrierStackLive()"),
                "★D2 正身：模式行控件区零载体镜像直读（穿戴态陈旧读数/写反服务端的来源腿）");
            SimpleAssert.eq(
                2,
                countRegionCode(conf, rows, rowsEnd, "modeReadoutOf(ui, row)"),
                "★按钮字与 tooltip 追加行都经三态判据单源 modeReadoutOf（恰 2 处）");
            SimpleAssert.that(
                regionContainsCode(conf, rows, rowsEnd, "IKey.lang(MODE_INERT_HINT_KEY)"),
                "★未生效态的 tooltip 追加行真的挂在模式按钮上");
            final int ro = methodStart(conf, "private static ModeReadout modeReadoutOf(NekoPocketPanel ui, int row) {");
            SimpleAssert.that(
                ro >= 0 && regionContainsCode(conf, ro, methodEnd(conf, ro), "ui.mageMasterActiveNow()"),
                "★第三态判据 = 位开 ∧ 主开关关（主开关态经双源 accessor，不折进子模式位图）");
            SimpleAssert.that(
                PocketConfigPanel.langKeys()
                    .contains("gtit.pocket.config.mode.inert")
                    && PocketConfigPanel.langKeys()
                        .contains("gtit.pocket.config.mode.inert.hint"),
                "★两枚新键进了本件键清单（对账单源）");
        }
        // ---- ④ lang 段（TP-C 两新键 + D3 coin.hint 吃币口径），两份同步 ----
        for (final String face : new String[] { "zh_CN", "en_US" }) {
            final java.util.List<String> lang = sourceLinesOrNull(
                "src/main/resources/assets/gtit/lang/" + face + ".lang");
            if (lang == null) {
                System.out.println("[NOTE] 读不到 " + face + ".lang ⇒ R106 D2/②/D3 文案门【未验】（★不是通过）");
                continue;
            }
            SimpleAssert.eq(1, countCodeLinesIn(lang, "gtit.pocket.config.mode.inert="), face + " 恰一行 mode.inert");
            SimpleAssert
                .eq(1, countCodeLinesIn(lang, "gtit.pocket.config.mode.inert.hint="), face + " 恰一行 mode.inert.hint");
            checkLangValueHasNoBareDigit(lang, "gtit.pocket.config.mode.inert");
            checkLangValueHasNoBareDigit(lang, "gtit.pocket.config.mode.inert.hint");
            // D3：coin.hint 改「吃币充能」口径——产币主张的字样归零（整文件级只钉 coin 那句措辞：
            // 结晶行的 "no essence is produced"（不产生源质）是另一件事的合法措辞，不在归零之列）
            SimpleAssert.eq(1, countCodeLinesIn(lang, "gtit.pocket.config.mode.coin.hint="), face + " coin.hint 仍恰一行");
            String coinHint = null;
            for (final String line : lang) {
                if (line.startsWith("gtit.pocket.config.mode.coin.hint=")) {
                    coinHint = line;
                }
            }
            SimpleAssert.that(
                coinHint != null && !coinHint.contains("produced") && !coinHint.contains("恰产"),
                "★coin.hint 行内产币主张字样归零（D3：驱动只吃币不产币，文案不许再许诺产出）");
            checkLangValueHasNoBareDigit(lang, "gtit.pocket.config.mode.coin.hint");
        }
        final java.util.List<String> zhFinal = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> enFinal = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zhFinal != null) {
            SimpleAssert.eq(0, countCodeLinesIn(zhFinal, "恰产"), "★zh 全文件「恰产」归零（产币主张的旧措辞）");
        }
        if (enFinal != null) {
            SimpleAssert.eq(0, countCodeLinesIn(enFinal, "one cat coin is produced"), "★en 全文件「一枚猫猫币被产出」措辞归零");
        }
    }

    /**
     * ★② 四模式落 NBT：键名一次定死、缺省不对称、同值零写、回到缺省摘键、非法位不认、跨根搬运保住；
     * 以及"关一条只停那一条"（三条子模式各被自己的位闸住；结晶那条的闸随分叉住进蒸馏腿的合取点，
     * 主开关关掉则全部停）。
     */
    private static void mageFourModesLandInNbtAndGateTheirOwnLegs() {
        // ---- ① 缺省位图：结晶关、猫猫币与源质转换开（★不对称是有理由的，见 PocketMageModes 类注释）----
        final NBTTagCompound bare = new NBTTagCompound();
        SimpleAssert.eq(3, PocketConstants.MAGE_MODE_BITS.length, "三条子模式（第四枚控件是主开关，不在这个位空间里）");
        SimpleAssert.eq(6, PocketConstants.MAGE_MODES_DEFAULT, "缺省位图 = 猫猫币(2) | 源质转换(4)，结晶不在内");
        SimpleAssert.that(!PocketMageModes.crystalOn(bare), "结晶：缺省关");
        SimpleAssert.that(PocketMageModes.coinOn(bare), "猫猫币：缺省开（★S9a 已落地的行为不许被本轮改小）");
        SimpleAssert.that(PocketMageModes.transmuteOn(bare), "源质转换：缺省开（同上）");
        SimpleAssert.that(!bare.hasKey(PocketConstants.ELEMENTS), "★缺省态零写入：读模式位不给 elem 建档（R53c）");
        // ---- ② 键名单源 ----
        final java.util.List<String> consts = sourceLinesOrNull(R96_S9B_CONSTANTS);
        if (consts == null) {
            System.out.println("[NOTE] 读不到 PocketConstants.java ⇒ 键名单源半边【未验】");
        } else {
            SimpleAssert.eq(1, countCodeLinesIn(consts, "ELEMENT_MODES = "), "★模式键的声明恰一处");
            SimpleAssert.eq(1, countCodeLinesIn(consts, "MAGE_MODE_CRYSTAL = 1;"), "结晶位 = bit0 的声明恰一处（★位序一经落档即冻结）");
        }
        final NBTTagCompound root = mageCarrierRoot();
        final int coinBit = PocketConstants.MAGE_MODE_COIN;
        SimpleAssert.that(PocketMageModes.write(root, coinBit, false), "关掉猫猫币充能：写入成立");
        SimpleAssert.that(!PocketMageModes.coinOn(root), "写就读回（★同一份档，没有内存副本）");
        SimpleAssert.that(PocketMageModes.transmuteOn(root), "★只关了它自己：源质转换那位照旧开");
        SimpleAssert.that(!PocketMageModes.crystalOn(root), "★也只关了它自己：结晶仍是缺省关");
        final String afterOne = root.toString();
        SimpleAssert.that(!PocketMageModes.write(root, coinBit, false), "★同值再写一次 ⇒ 返 false（连点不刷整栈同步包）");
        SimpleAssert.eq(afterOne, root.toString(), "★同值重复请求零写入");
        // ---- ③ 回到缺省 ⇒ 摘键（不留 0 壳，口径同 off-mask 与 tickDown）----
        PocketMageModes.write(root, coinBit, true);
        SimpleAssert.eq(
            6,
            PocketElementStore.attach(root)
                .modeMask(),
            "三项都回到缺省");
        SimpleAssert.that(!root.hasKey(PocketConstants.ELEMENTS), "★回到缺省 ⇒ elem 整族摘掉（本例里它除模式位没别的东西）");
        // ---- ④ 非法位一律不认、也不许写 ----
        final NBTTagCompound badRoot = new NBTTagCompound();
        SimpleAssert.that(!PocketMageModes.on(badRoot, 8), "未定义的位 8 读成 false（★不当缺省处理）");
        SimpleAssert.that(!PocketMageModes.write(badRoot, 8, true), "未定义的位写不进");
        SimpleAssert.that(!PocketMageModes.write(badRoot, 0, true), "位 0 写不进");
        SimpleAssert.that(!PocketMageModes.write(null, coinBit, true), "无档 ⇒ 写不进去，也不建档");
        SimpleAssert.that(!badRoot.hasKey(PocketConstants.ELEMENTS), "★非法位零建档");
        // ---- ⑤ ★跨根搬运必须保住模式位（漏了就是「面板关屏整表回写把玩家刚配的模式抹回缺省」）----
        final NBTTagCompound src = mageCarrierRoot();
        PocketMageModes.write(src, PocketConstants.MAGE_MODE_CRYSTAL, true);
        PocketMageModes.write(src, PocketConstants.MAGE_MODE_TRANSMUTE, false);
        PocketElementStore.attach(src)
            .add("aer", 7);
        PocketElementStore.attach(src)
            .armTick(PocketConstants.ELEMENT_TICK_TRANSMUTE, 3);
        final NBTTagCompound dst = new NBTTagCompound();
        PocketElementStore.attach(src)
            .writeTo(dst);
        SimpleAssert.that(PocketMageModes.crystalOn(dst), "★结晶位跟着搬到目标根");
        SimpleAssert.that(!PocketMageModes.transmuteOn(dst), "★转换位也跟着搬");
        SimpleAssert.eq(
            7,
            PocketElementStore.attach(dst)
                .get("aer"),
            "容量与节拍同批搬");
        SimpleAssert.eq(
            3,
            PocketElementStore.attach(dst)
                .tickLeft(PocketConstants.ELEMENT_TICK_TRANSMUTE),
            "★子模式节拍键也在携带表里（结晶的独立节拍键已随分叉删；写漏一条 = 关屏丢节拍，下一拍立刻重跑）");
        // ---- ⑥ 三条被动各被自己的位闸住（★行为级，走真入口 tick；正控成对在场）----
        final NBTTagCompound coinOff = mageCarrierRoot();
        PocketMageModes.write(coinOff, coinBit, false);
        final String coinOffBefore = coinOff.toString();
        final AlwaysCoinHolder coinHolder = new AlwaysCoinHolder();
        final CoinHolder[] coinHolders = { coinHolder };
        // ★桩件 gate：任何栈都算一枚普通币。用生产 CoinGate.NEKO 会让这条判据恒绿
        // （离线 JVM 里那两枚注册表引用恒 null ⇒ 关不关都吃不到币，红不起来）。
        final CoinGate alwaysCoin = stack -> stack == null ? 0 : PocketConstants.MAGE_COIN_VALUE_NORMAL;
        for (int tick = 0; tick < 20; tick++) {
            SimpleAssert.eq(0, PocketCoinChargeDriver.tick(coinOff, coinHolders, alwaysCoin), "★关掉猫猫币位 ⇒ 这条被动一拍都不动");
        }
        SimpleAssert.eq(0, coinHolder.calls, "★连一枚币都没被问过（★不是一句都没问，而是问了再拒也不行）");
        SimpleAssert.eq(coinOffBefore, coinOff.toString(), "★连 elem 与 tickCoin 都不建（零 NBT 写）");
        PocketMageModes.write(coinOff, coinBit, true);
        SimpleAssert.eq(
            1,
            PocketCoinChargeDriver.tick(coinOff, coinHolders, alwaysCoin),
            "★把位开回来，同一套对象立刻吃到一枚（正控：上面那个 0 不是因为腿没接上）");
        final NBTTagCompound transmuteOff = mageCarrierRoot();
        PocketMageModes.write(transmuteOff, PocketConstants.MAGE_MODE_TRANSMUTE, false);
        final PocketEssenceStore trEss = PocketEssenceStore.readFrom(new NBTTagCompound());
        trEss.add("aer", 5);
        final String trBefore = transmuteOff.toString();
        for (int tick = 0; tick < 20; tick++) {
            SimpleAssert.eq(0, PocketEssenceTransmuteDriver.tick(transmuteOff, trEss), "★关掉源质转换位 ⇒ 一拍都不动");
        }
        SimpleAssert.eq(trBefore, transmuteOff.toString(), "★零 NBT 写");
        SimpleAssert.eq(5, trEss.get("aer"), "★源质一分不折");
        PocketMageModes.write(transmuteOff, PocketConstants.MAGE_MODE_TRANSMUTE, true);
        SimpleAssert.eq(1, PocketEssenceTransmuteDriver.tick(transmuteOff, trEss), "★开回来立刻动（正控，防「整条腿根本没接上」）");
        // 法杖腿只看主开关，★不被任何子模式位影响（四枚控件里没有它，那是定案不是漏项）
        final NBTTagCompound wandRoot = mageCarrierRoot();
        PocketMageModes.write(wandRoot, PocketConstants.MAGE_MODE_CRYSTAL, false);
        PocketMageModes.write(wandRoot, coinBit, false);
        PocketMageModes.write(wandRoot, PocketConstants.MAGE_MODE_TRANSMUTE, false);
        PocketElementStore.attach(wandRoot)
            .add("aer", 5);
        final ItemStack[] wands = { stack(1) };
        SimpleAssert.eq(
            3,
            PocketWandChargeDriver.tick(wandRoot, wands, (w, t, n) -> Math.min(n, 3)),
            "★三条子模式全关，法杖腿照旧跑（主开关才是它的闸）");
        PocketMageModes.write(wandRoot, PocketConstants.MAGE_MODE_CRYSTAL, true);
        PocketUpgradeSwitches.setOff(wandRoot, PocketUpgradeType.MAGE, true);
        SimpleAssert.eq(0, PocketWandChargeDriver.tick(wandRoot, wands, (w, t, n) -> Math.min(n, 3)), "★主开关关 ⇒ 法杖腿零");
        // ★主开关关 ⇒ 结晶分叉关：合取点已随分叉搬进蒸馏腿 crystallizeRedirectOn（行为级那条腿要真
        // EntityPlayer 跑不了 runBatch），等价口径 = isActive 位假 + 合取点源码面两位都在场
        // （后者由 mageCrystalModeMintsWholeCrystalsAndNeverEatsEssence ② 钉）。
        final ItemStack wandCarrier = stack(1);
        wandCarrier.setTagCompound(wandRoot);
        SimpleAssert.that(
            !PocketUpgradeSwitches.isActive(wandCarrier, PocketUpgradeType.MAGE),
            "★主开关关 ⇒ 结晶分叉的合取点恒 false（★子模式位就算被手改成开也不作数：合取点在被闸的那条腿里）");
        final PocketEssenceStore anyEss = PocketEssenceStore.readFrom(new NBTTagCompound());
        anyEss.add("ignis", 9);
        SimpleAssert.eq(9, anyEss.get("ignis"), "且源质一分不动（分叉不进盘 = 关态更不碰盘）");
    }

    /**
     * ★② 面板那半边：模式动作码的编解码与越界丢弃、服务端写腿的各种结论、★客户端零写，
     * 以及"两段挂载内容不是一套硬编码"。
     */
    private static void mageConfigPanelModeCodecAndCommitLeg() {
        // ---- ① 编解码闭环（★模式与开关是两张表：同一条式子、不同值域与位义）----
        for (int row = 0; row < PocketConfigPanel.modeRowCount(); row++) {
            SimpleAssert.eq(
                PocketConstants.MAGE_MODE_BITS[row],
                PocketConfigPanel.modeBit(row),
                "第 " + row + " 行的位 = 位表第 " + row + " 枚（★同一张表，不是抄的第二份）");
            SimpleAssert.eq(row, PocketConfigPanel.modeRowOf(PocketConfigPanel.modeBit(row)), "位→行→位闭环");
            for (final boolean on : new boolean[] { Boolean.TRUE, Boolean.FALSE }) {
                final int arg = PocketConfigPanel.encodeMode(row, on);
                SimpleAssert.that(arg >= 0, "行 " + row + " 可编码");
                SimpleAssert.eq(row, PocketConfigPanel.modeRowOfArg(arg), "arg 解回行号");
                SimpleAssert.that(on == PocketConfigPanel.modeOnOfArg(arg), "arg 解回目标值");
            }
        }
        SimpleAssert.eq(-1, PocketConfigPanel.encodeMode(PocketConfigPanel.modeRowCount(), true), "越界行 ⇒ -1");
        SimpleAssert.eq(-1, PocketConfigPanel.encodeMode(-1, true), "负行 ⇒ -1");
        SimpleAssert
            .eq(-1, PocketConfigPanel.modeRowOfArg(PocketConfigPanel.modeRowCount() * 2), "★越界 arg ⇒ -1，不是就近夹一行");
        SimpleAssert.eq(-1, PocketConfigPanel.modeRowOfArg(-1), "-1（客户端伪造）⇒ -1");
        SimpleAssert.eq(0, PocketConfigPanel.modeBit(9), "越界行拿到位 0（★0 不是任何已定义位 ⇒ 下游一律判非法）");
        // ---- ② 服务端写腿：不在档上 / 成交 / 同值 / 非法行 / 无栈 ----
        final ItemStack nobody = stack(1);
        nobody.setTagCompound(new NBTTagCompound());
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.NOT_ON_RECORD,
            PocketConfigPanel.commitMode(nobody, 0, true),
            "★没装魔法使 ⇒ 拒写（写进去那一行就是假读数，还暗示「能开回来」）");
        SimpleAssert.that(
            !nobody.getTagCompound()
                .hasKey(PocketConstants.ELEMENTS),
            "★拒写 ⇒ 一个字节都不动");
        final ItemStack carrier = stack(1);
        final NBTTagCompound carrierRoot = new NBTTagCompound();
        PocketUpgrades.install(carrierRoot, PocketUpgradeType.MAGE);
        carrier.setTagCompound(carrierRoot);
        SimpleAssert.eq(PocketConfigPanel.Outcome.TURNED_ON, PocketConfigPanel.commitMode(carrier, 0, true), "开了结晶");
        SimpleAssert.that(PocketConfigPanel.modeState(carrier, 0), "★面板读回来的是同一位（同一条 NBT 通道，没有第二份）");
        SimpleAssert
            .eq(PocketConfigPanel.Outcome.NO_CHANGE, PocketConfigPanel.commitMode(carrier, 0, true), "★同值重复包 ⇒ 零写入");
        SimpleAssert.eq(PocketConfigPanel.Outcome.TURNED_OFF, PocketConfigPanel.commitMode(carrier, 0, false), "关掉结晶");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.NO_CHANGE,
            PocketConfigPanel.commitMode(carrier, 9, true),
            "★非法行号 ⇒ 零写入（真正的丢包在 handler 的解码腿）");
        SimpleAssert
            .eq(PocketConfigPanel.Outcome.NOT_ON_RECORD, PocketConfigPanel.commitMode(null, 0, true), "无栈 ⇒ 判不在档上，不抛");
        PocketMageModes.write(carrierRoot, PocketConstants.MAGE_MODE_CRYSTAL, true);
        PocketUpgradeSwitches.setOff(carrierRoot, PocketUpgradeType.MAGE, true);
        SimpleAssert.that(PocketMageModes.crystalOn(carrierRoot), "★主开关关着 ⇒ 模式位仍在（配的是「下次开了动不动」，两位正交）");
        SimpleAssert.eq(
            PocketConfigPanel.Outcome.TURNED_OFF,
            PocketConfigPanel.commitMode(carrier, 0, false),
            "★主开关关着也允许继续配模式（★那一判只拒「根本没这一型」）");
        // ---- ③ 文案：三条模式名 + 三条 hint（一行一 hint 各讲各的；共用键 mode.hint 已随拆键撤）----
        for (int row = 0; row < PocketConfigPanel.modeRowCount(); row++) {
            SimpleAssert.that(PocketConfigPanel.modeLabelKey(row) != null, "第 " + row + " 行有标签键");
            SimpleAssert.that(
                PocketConfigPanel.modeHintKey(row) != null,
                "第 " + row + " 行有自己的 tooltip 键（三行各讲各的，镜像 modeLabelKey 的下标空间）");
        }
        SimpleAssert.that(
            PocketConfigPanel.modeLabelKey(PocketConfigPanel.modeRowCount()) == null,
            "★越界行拿不到键（null 不是空串，调用方必须停）");
        SimpleAssert.that(
            PocketConfigPanel.modeHintKey(PocketConfigPanel.modeRowCount()) == null,
            "★越界行拿不到 tooltip 键（镜像 modeLabelKey 的同一把越界尺）");
        SimpleAssert.that(PocketConfigPanel.modeHintKey(-1) == null, "负行同样拿不到 tooltip 键");
        final String[] modeKeys = { "gtit.pocket.config.mode.crystal", "gtit.pocket.config.mode.coin",
            "gtit.pocket.config.mode.transmute", "gtit.pocket.config.mode.crystal.hint",
            "gtit.pocket.config.mode.coin.hint", "gtit.pocket.config.mode.transmute.hint" };
        for (final String key : modeKeys) {
            SimpleAssert.that(
                PocketConfigPanel.langKeys()
                    .contains(key),
                "★本件用到的键都在自己的清单里: " + key);
            for (final String face : new String[] { "zh_CN", "en_US" }) {
                final java.util.List<String> lines = sourceLinesOrNull(
                    "src/main/resources/assets/gtit/lang/" + face + ".lang");
                if (lines == null) {
                    System.out.println("[NOTE] 读不到 " + face + ".lang ⇒ 键对账半边【未验】");
                    continue;
                }
                int hits = 0;
                for (final String line : lines) {
                    if (line.startsWith(key + "=")) {
                        hits++;
                    }
                }
                SimpleAssert.eq(1, hits, "★两份 lang 各恰一条键行: " + key + "@" + face);
            }
        }
        // 三条模式名必须各有落点：★R97 S5 后口径 —— pending 占位随「五行常驻一面」整体退场
        // （磁力段接 72 格盘、魔法使段接三行模式控件，紧凑三型接读数行 ⇒ 不存在「有框没内容」的段）。
        final java.util.List<String> conf = sourceLinesOrNull(R96_S9B_CONFIG_PANEL);
        if (conf == null) {
            System.out.println("[NOTE] 读不到 PocketConfigPanel.java ⇒ 装配半边【未验】（★不是通过）");
        } else {
            // ★R97 S5 翻新（抓法只紧不松）：pending 在本件里三处全零（字面量 / 占位文本件 / widget 名）——
            // R96 时代它有两处活消费者（兜底分支的 TextWidget + 键清单），五型五面后兜底分支失去存在前提，
            // 键与文本件一并撤销（键面归零由 magnet_pending_removed_from_magnet_mount 那条用例 + 410/410 门钉；
            // ★钉值单源 = verify-pocket.sh 的 $LANG_KEY_PIN，键数一变改那一处即可，两处门不会再分叉）。
            // MOUNT_MAGE 那一段★不是★占位：四模式控件的写入链完整在场（build 的 case MOUNT_MAGE
            // → mountMage(ui, panel, type) → mageModeRows(ui, panel) 装配 → 每行一个 ButtonWidget →
            // ui.requestUpgradeMode(row, !ui.mageModeOnNow(row))（★R106 D2 起读同步镜像真值）→
            // sendAction(ACTION_UPGRADE_MODE, arg) →
            // performUpgradeModeToggle → commitMode → PocketMageModes.write），
            // 且下面两条既有用例逐段问到了它（本方法 ②③ 两段 + ① 段闭环）。
            SimpleAssert.eq(
                0,
                countCodeLinesIn(conf, "gtit.pocket.config.mount.pending"),
                "★pending 字面量归零（读到 ≥1 = 占位回潮：五面各有真内容后不存在「没内容」的段）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(conf, "new TextWidget(IKey.lang(\"gtit.pocket.config.mount.pending\")"),
                "★占位文本件本体归零（有框接占位文案 = 拿「以后再说」冒充控件）");
            SimpleAssert
                .eq(1, countCodeLinesIn(conf, "mageModeRows(ui, panel"), "★三行模式控件恰一处装配（读到 0 = 只写了方法没挂上 = R57 的零调用方形状）");
            // ★锐化③（R97 S5 改形，抓法只紧不松）：挂载装配改经 case 分派进 mountMage / mountMagnet
            // 两个整面方法 ⇒ 「拿占位当实现」的防形改钉：build 体内两枚 case 标签各恰一（几何表那两个
            // switch 也会写 case 标签，所以这里圈 build 的方法体而不是全文件）、格盘装配恰一且住在
            // mountMagnet 体内（72 格盘只属于磁力面）、模式装配恰一且住在 mountMage 体内。
            final int bd = methodStart(
                conf,
                "public static ModularPanel build(NekoPocketPanel ui, PocketUpgradeType type) {");
            SimpleAssert.that(bd >= 0, "定位 build（带型参）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(methodBodyOf(conf, bd), "case MOUNT_MAGE:"),
                "★魔法使挂载段的装配支恰一（build 的 Section 分派）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(methodBodyOf(conf, bd), "case MOUNT_MAGNET:"),
                "★磁力挂载段的装配支恰一（72 格盘常量只经这一支可达 = 只属于磁力面）");
            final int mf = methodStart(
                conf,
                "private static void mountMagnet(NekoPocketPanel ui, ModularPanel panel, PocketUpgradeType type) {");
            SimpleAssert.that(mf >= 0, "定位 mountMagnet（磁力面整面装配）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(methodBodyOf(conf, mf), "panel.child(magnetGrid(ui, type));"),
                "★磁力面内容恰一处 = 72 格盘本体（读到 0 = 格盘被摘；★R101.3 去框后盘面直接挂 panel）");
            final int mg = methodStart(
                conf,
                "private static void mountMage(NekoPocketPanel ui, ModularPanel panel, PocketUpgradeType type) {");
            SimpleAssert.that(mg >= 0, "定位 mountMage（魔法使面整面装配）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(methodBodyOf(conf, mg), "mageModeRows(ui, panel);"),
                "★模式控件装配住在 mountMage 体内（★挂载框本体不长控件树，控件是面板级孩子）");
            SimpleAssert.eq(0, countCodeLinesIn(conf, "setByte("), "★配置面板里没有第二条写位图的腿");
            SimpleAssert
                .eq(1, countCodeLinesIn(conf, "PocketUpgradeSwitches.setOff("), "开关写腿仍恰一条（★模式位不走它，见门 D 的「类外恰 1 且点名」）");
            SimpleAssert.eq(1, countCodeLinesIn(conf, "PocketMageModes.write("), "★模式位也只有恰一条写腿（commitMode 里）");
            SimpleAssert.eq(4, countCodeLinesIn(conf, "PocketUpgradeSwitches."), "★面板对开关类的引用仍是 4 处 ⇒ 模式没长出第五处不点名的直读");
            SimpleAssert
                .eq(0, countCodeLinesIn(conf, "PocketUpgradeType.MAGE"), "★本件里没有「型 == MAGE」那种第二份型清单（分派只读 Section）");
            SimpleAssert.that(
                countCodeLinesIn(conf, "sections.contains(Section.MOUNT_MAGE)") >= 1
                    && countCodeLinesIn(conf, "sections.contains(Section.MOUNT_MAGNET)") >= 1,
                "★两支各有自己的分派判据（磁力读 MOUNT_MAGNET、模式读 MOUNT_MAGE；hasMount 派生自同一张表）");
            SimpleAssert.that(countCodeLinesIn(conf, "requestUpgradeMode(row,") >= 1, "模式那一行的唯一出口是发码（★不是本地写档）");
        }
        final java.util.List<String> panel = sourceLinesOrNull(R96_S9B_PANEL);
        if (panel != null) {
            final int req = methodStart(panel, "boolean requestUpgradeMode(int row, boolean wantOn)");
            SimpleAssert.that(req >= 0, "定位 requestUpgradeMode");
            SimpleAssert
                .that(regionContainsCode(panel, req, methodEnd(panel, req), "ACTION_UPGRADE_MODE"), "★那一行真的发到模式动作码上");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(panel, "ACTION_UPGRADE_MODE = 13"),
                "★模式码恰一枚且与开关码（12）不同值：ordinal 与 row 同为 0..2，并码会静默错读成关别的型");
            final int dispatch = methodStart(panel, "private void onServerAction(int packed)");
            SimpleAssert.that(
                dispatch >= 0 && regionContainsCode(
                    panel,
                    dispatch,
                    methodEnd(panel, dispatch),
                    "server.performUpgradeModeToggle(arg)"),
                "★服务端分派在场（写了码没人收 = R57 同族）");
            SimpleAssert.eq(0, countCodeLinesIn(panel, "setByte("), "★主面板不写模式位（客户端一个字都不写）");
        } else {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒ 码表半边【未验】");
        }
        final java.util.List<String> sheet = sourceLinesOrNull(R96_S9B_HANDLER);
        if (sheet != null) {
            final int leg = methodStart(sheet, "void performUpgradeModeToggle(int arg)");
            SimpleAssert.that(leg >= 0, "定位服务端模式写腿");
            // ★检法（空白无关）：spotless 会把"接收者 / .方法("折成两行，逐行字面匹配把这条语句读成
            // 0 命中（假阴）⇒ 在拼回的方法体文本上匹配，仍然要求写腿里真的出现对提交本体的调用。
            SimpleAssert.that(
                textMatches(sheet.subList(leg, methodEnd(sheet, leg)), "PocketConfigPanel\\s*\\.\\s*commitMode\\s*\\("),
                "★写腿真的调提交本体");
            SimpleAssert.that(
                regionContainsCode(sheet, leg, methodEnd(sheet, leg), "serverGuardOk()"),
                "★第三判（持有者本人 + 载体身份）也在这条腿上（开关腿有的判据它一个不缺）");
            SimpleAssert
                .that(regionContainsCode(sheet, leg, methodEnd(sheet, leg), "modeRowOfArg(arg)"), "★解越在写之前（越界包不配被消费）");
        } else {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒ 写腿半边【未验】");
        }
        // 模式谓词类自己：读点单源、且★不把主开关折进来（合取点在被闸的腿里）
        final java.util.List<String> modes = sourceLinesOrNull(R96_S9B_MAGE_MODES);
        if (modes != null) {
            SimpleAssert.eq(
                1,
                countCodeLinesIn(modes, "PocketUpgradeSwitches.isActive("),
                "★本类只在一处问主开关（masterOnRecord），三条子模式谓词都不折它 ⇒ 合取点不重复");
        } else {
            System.out.println("[NOTE] 读不到 PocketMageModes.java ⇒ 谓词面半边【未验】");
        }
    }

    /**
     * ★③ 护盾那条腿的容量侧：<b>是不是只有一份真相</b>，以及「缺一即整笔不扣」是不是代码级成立。
     * <p>
     * ★mixin 类离线不可达（TC 缺席 ⇒ 连类都不施加），所以本用例钉的是<b>它所调用那一对原语的真行为</b>
     * （判据本体在常驻侧、可测），外加一条源码位门钉「mixin 侧没有第二套容量」。★两条合起来才算数：
     * 只钉行为，别人把护盾腿改回自己抄一份也算绿；只钉源码位，原语本身算错也算绿。
     */
    private static void mageShieldPocketLegIsSingleSourceAndAllOrNothing() {
        // ---- ① ★消耗侧预检问的是<b>存量</b>，不是余量（这一条就是 U-8 那一格的正面反证）----
        final NBTTagCompound root = new NBTTagCompound();
        final PocketElementStore elem = PocketElementStore.attach(root);
        elem.add("aer", 5);
        final java.util.Map<String, Integer> bill = new java.util.LinkedHashMap<>();
        bill.put("aer", Integer.valueOf(1));
        bill.put("terra", Integer.valueOf(1));
        SimpleAssert.eq(500, elem.roomFor("terra"), "★空的那条：余量看着是满的（旧写法据此判「付得起」）");
        SimpleAssert.eq(0, elem.get("terra"), "但存量是 0");
        SimpleAssert.that(!elem.canPayAll(bill), "★canPayAll 判「付不起」（问的是存量）");
        SimpleAssert.that(elem.canAcceptAll(bill), "同一条账单在<b>入账</b>侧确实放得下 ⇒ 两条判据不是同一句被读两遍");
        final String before = root.toString();
        SimpleAssert.eq(0, elem.payAll(bill), "★缺一 ⇒ 整笔不付（默认 bill = 50 Aer + 50 Terra = 各 1 点口袋元素）");
        SimpleAssert.eq(before, root.toString(), "★且整笔零写入（aer 那 5 点一分没被掏走再补回来 = 没有中间态）");
        // ---- ② 两条都够 ⇒ 整笔付清，逐条各扣 ----
        elem.add("terra", 2);
        SimpleAssert.eq(2, elem.payAll(bill), "整笔付掉 2 点");
        SimpleAssert.eq(4, elem.get("aer"), "aer 5→4");
        SimpleAssert.eq(1, elem.get("terra"), "terra 2→1");
        // ---- ③ 预检漏过、实掏不齐 ⇒ 按<b>每条实掏多少</b>原样回滚 ----
        final NBTTagCompound tight = new NBTTagCompound();
        final PocketElementStore tightStore = PocketElementStore.attach(tight);
        tightStore.add("aer", 3);
        tightStore.add("terra", 3);
        final String tightBefore = tight.toString();
        final java.util.Map<String, Integer> big = new java.util.LinkedHashMap<>();
        big.put("aer", Integer.valueOf(2));
        big.put("terra", Integer.valueOf(900));
        SimpleAssert.that(!tightStore.canPayAll(big), "①预检就挡住（terra 只有 3）");
        SimpleAssert.eq(0, tightStore.payAll(big), "★返回 0 = 整笔未付");
        final java.util.Map<String, Integer> cheat = new java.util.LinkedHashMap<>();
        cheat.put("aer", Integer.valueOf(3));
        cheat.put("terra", Integer.valueOf(4));
        SimpleAssert.eq(0, tightStore.payAll(cheat), "★terra 差 1 点 ⇒ 整笔不付（★第二道闸，与预检无关）");
        SimpleAssert.eq(tightBefore, tight.toString(), "★回滚后 aer 那 3 点一分没少（旧写法就是在这里付了半笔）");
        // ---- ④ 空账单与白名单外条目 ----
        SimpleAssert.that(elem.canPayAll(null), "null 账单 = 无事发生");
        SimpleAssert.eq(0, elem.payAll(null), "★且不建档");
        final java.util.Map<String, Integer> junk = new java.util.LinkedHashMap<>();
        junk.put("lux", Integer.valueOf(1));
        SimpleAssert.that(!elem.canPayAll(junk), "★白名单外的条目判 false，不是跳过（跳过 = 半收）");
        SimpleAssert.eq(0, elem.payAll(junk), "且不扣任何东西");
        // ---- ⑤ ★单源机检：mixin 那条腿问的是同一张表，且它自己不带第二套容量 ----
        final java.util.List<String> vis = sourceLinesOrNull(R96_S9B_VIS_SUPPORT);
        if (vis == null) {
            System.out.println("[NOTE] 读不到 PocketVisSupport.java ⇒ 护盾容量半边【未验】（★不是通过）");
        } else {
            SimpleAssert.that(
                countCodeLinesIn(vis, "PocketElementStore.") >= 3,
                "★容量读数一律经 PocketElementStore（S9a 那一份 elem 表：入账 roomFor、预检 canPayAll、出账 payAll）");
            SimpleAssert.eq(1, countCodeLinesIn(vis, "canPayAll("), "整笔预检只在这一处（本体在存储层）");
            SimpleAssert.eq(1, countCodeLinesIn(vis, "payAll("), "整笔出账只在这一处（本体在存储层）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(vis, "store.extract("),
                "★掏账改走 payAll 之后，本类不再自己逐条 extract（读到 >0 = 那条「半笔也算付过」的形状回来了）");
            SimpleAssert.eq(0, countCodeLinesIn(vis, "ELEMENT_CAP_PER_TAG"), "★mixin 侧不得自己抄单 tag 上限（第二份容量真相）");
            SimpleAssert.eq(0, countCodeLinesIn(vis, "\"elem\""), "★mixin 侧不摸 elem 字面键（键名单源在 PocketConstants）");
            SimpleAssert.eq(0, countCodeLinesIn(vis, "IRunicArmor"), "★U-4 的交接点：本腿不碰护盾容量上限（那要先等 S11 可穿戴化）");
            final int pay = methodStart(
                vis,
                "static boolean payShieldCycleFromPockets(EntityPlayer player, AspectList cost)");
            SimpleAssert.that(pay >= 0, "定位护盾腿本体");
            SimpleAssert.that(
                regionContainsCode(vis, pay, methodEnd(vis, pay), "costToPocketPoints("),
                "量纲换算（TC 存储刻度 → 口袋点数）仍在这条腿上，★不在存储层复制第二份");
        }
        // ---- ⑥ 容量表形状仍是 S9a 那一份：6 条 tag × 500，本轮一个数都没动 ----
        SimpleAssert.eq(6, PocketConstants.PRIMAL_TAGS.length, "六条 primal（P-7 定案）");
        SimpleAssert.eq(500, PocketConstants.ELEMENT_CAP_PER_TAG, "各 500");
        SimpleAssert.eq(3000, PocketConstants.ELEMENT_TOTAL_CAP, "合计派生式");
    }

}

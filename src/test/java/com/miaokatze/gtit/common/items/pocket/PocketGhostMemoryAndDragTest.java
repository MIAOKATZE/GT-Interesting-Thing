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

public final class PocketGhostMemoryAndDragTest {

    private PocketGhostMemoryAndDragTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("ghost_cap_readout_skips_memory", PocketGhostMemoryAndDragTest::ghostCapReadoutSkipsMemoryAttr);
        cases.put("ghost_memory_placement_declares", PocketGhostMemoryAndDragTest::ghostMemoryPlacementDeclaresOnlyPending);
        cases.put("essence_ghost_drag_lands_essence_space", PocketGhostMemoryAndDragTest::essenceGhostDragLandsEssenceSpace);
        cases.put("ghost_drag_dispatch_by_attr_four_rows", PocketGhostMemoryAndDragTest::ghostDragDispatchByAttrFourRows);
        cases.put("ghost_memory_never_pulls_others_do", PocketGhostMemoryAndDragTest::ghostMemoryNeverPullsOthersDo);
        cases.put("ghost_three_widgets_gestures_wired", PocketGhostMemoryAndDragTest::ghostThreeWidgetsGesturesWired);
        cases.put("ghost_memory_pending_placement_unrestricted", PocketGhostMemoryAndDragTest::ghostMemoryPendingPlacementUnrestricted);
        cases.put("ghost_drag_route_doc_matches_server_reality", PocketGhostMemoryAndDragTest::ghostDragRouteDocMatchesServerReality);
        cases.put("ghost_fluid_memory_gate_two_legs", PocketGhostMemoryAndDragTest::ghostFluidMemoryGateTwoLegs);
        TestRunner.run(PocketGhostMemoryAndDragTest.class, cases);
    }

    /**
     * ★★<b>R92-③（D3）：右上角橙色<b>组上限读数</b>只在"声明格且 attr ≠ MEMORY"时在场</b>。
     * <p>
     * 用户实机报的是"左键 alt 会唤出右上角橙色，不要这样，仅中键才会"。取证证死那抹橙<b>不是</b>
     * {@code L} 角标而是<b>上限读数</b>，旧判据只看 {@code ghost}（有没有载荷）⇒ alt+左落了载荷就亮。
     * ★本号取"排除 MEMORY"而非"只认 BIND"：NEI 直接拖入建档的格子 {@code attr == NONE}（今天照样拉货），
     * 只认 BIND 会让它<b>永久失去上限读数</b> = 撤信息没有落点。
     * <p>
     * 三条立论：真值表四格齐 / 遮罩与 L、P 两个角标一字未动（★防"顺手把整个 attr 分派都改了"）/
     * 三个格件的早退都改问同一条谓词（源码半边成对：谓词单源 + 三家消费 + 裸 {@code ghost ?} 读数形状消失）。
     */
    private static void ghostCapReadoutSkipsMemoryAttr() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        // ---- ① 真值表（★四格齐：漏一格就是"按实现反推断言"）----
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, none), "有载荷 + NONE（NEI 拖入建档）⇒ 画");
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, bind), "有载荷 + BIND（中键绑定）⇒ 画");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(true, memory), "★有载荷 + MEMORY（alt+左）⇒ <b>不画</b>");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, none), "无载荷 ⇒ 不画（NONE 档不遮也不报）");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, bind), "无载荷 + BIND（pending 绑定）⇒ 不画");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, memory), "无载荷 + MEMORY（pending 记忆）⇒ 不画");
        // 越界 attr 经 normalize 落回 NONE ⇒ 仍然画（★不得因为"未知值"把信息面撤掉）
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, 99), "★越界 attr ⇒ normalize 成 NONE ⇒ 照画（不误撤）");
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, -7), "负 attr 同上");
        // ---- ② 一字未动的那三条（★本号只管右上那一条橙字）----
        SimpleAssert.that(PocketGhostRequest.drawsGhostMask(true, memory), "MEMORY + 有载荷 ⇒ 遮罩仍在场（R91-⑤ 未动）");
        SimpleAssert.that(PocketGhostRequest.drawsGhostMask(false, memory), "MEMORY pending ⇒ 遮罩在场（未动）");
        SimpleAssert.that(!PocketGhostRequest.drawsGhostMask(false, none), "NONE 无载荷 ⇒ 不遮（未动）");
        SimpleAssert.eq("L", PocketGhostRequest.memoryBadgeText(memory), "★左上 L 仍随 MEMORY 画（用户要撤的是<b>右上橙字</b>，不是 L）");
        SimpleAssert.eq("", PocketGhostRequest.memoryBadgeText(bind), "L 只在 MEMORY 有（未动）");
        SimpleAssert.eq("", PocketGhostRequest.capReadout(-1), "capReadout 对负数仍空串（未动，★与可见性判据是两条不同的门）");
        // ---- ③ 接线半边：三家都改问同一条谓词，旧的裸 {@code ghost ?} 读数形状消失 ----
        final java.util.List<String> request = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/PocketGhostRequest.java");
        final String[] cells = { "NekoFilterSlot.java", "NekoPocketFluidSlot.java", "NekoEssenceGhostCell.java" };
        if (request == null) {
            System.out.println("[NOTE] 读不到 PocketGhostRequest.java ⇒ R92-③ 的接线半边【未验】（★不是通过；真值表照验）");
            return;
        }
        final int defCount = countCodeLinesIn(request, "public static boolean capReadoutVisible(");
        SimpleAssert.eq(1, defCount, "★可见性判据定义恰 1（三类共用一份，写三遍迟早有一遍漏改）");
        for (final String cell : cells) {
            final java.util.List<String> lines = sourceLinesOrNull(
                "src/main/java/com/miaokatze/gtit/gui/pocket/" + cell);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + cell + " ⇒ 该支的接线半边未验（★不是通过）");
                continue;
            }
            final int use = countCodeLinesIn(lines, "capReadoutVisible(");
            SimpleAssert.that(use >= 1, "★" + cell + " 必须改问同一条谓词（读到 " + use + "）");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(lines, "ghost ? PocketGhostRequest.capReadout("),
                "★" + cell + " 的旧形状「只看 ghost 就画橙字」必须消失（撤形状成对）");
        }
    }

    /**
     * ★★<b>R92-④（D4）：放置即配置 —— 只有「记忆档 + 尚无声明」的格子会被一次放置定档</b>。
     * <p>
     * 取证 B2 的结论是：现状"没被拦、但<b>根本没有配置口</b>"——全仓只有 NEI 拖入与手势两条路写声明，
     * 放置 / 灌流体 / 入瓶三条路径一行都不写 ⇒ 记忆档空格永远停在 pending。本号补三条落档腿，
     * 判据全部单源在 {@link PocketFilterConfig}（准入 = {@code memoryPendingForPlacement}、
     * 写入 = {@code declare}），三条腿各自只"报一次事实"。
     * <p>
     * ★P2 裁定（用户拍板）：已定档的记忆格放<b>异类</b> ⇒ <b>拒绝、声明不变</b>，换声明走 NEI 拖入或手势。
     * 所以本用例的反控半边（防"过开"）与正控半边一样重要。
     */
    private static void ghostMemoryPlacementDeclaresOnlyPending() {
        final PocketFilterConfig.Kind item = PocketFilterConfig.Kind.ITEM;
        // ---- ① 准入判据真值表（三支共用的那一条单源）----
        final PocketFilterConfig table = PocketFilterConfig.readFrom(new NBTTagCompound());
        final int slot = 3;
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "NONE + 无声明 ⇒ 不定档（普通格/未锁格放置不产生配置）");
        table.setAttr(item, slot, PocketConstants.GHOST_ATTR_BIND);
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "BIND + 无声明 ⇒ 不定档（★D4 只开 memory 档）");
        table.setAttr(item, slot, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(table.memoryPendingForPlacement(item, slot), "★MEMORY + 无声明（pending）⇒ 可定档");
        table.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 7, "", PocketConstants.FILTER_CAP_UNSET));
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "★MEMORY + 已有声明 ⇒ <b>不再定档</b>（P2：放置不覆盖配置）");
        // ---- ② 物品腿的行为半边：pending 记忆格被放进东西 ⇒ 以那一件建档 ----
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.filters()
            .setAttr(item, slot, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(
            inv.filters()
                .at(item, slot) == null,
            "开局该格无声明（pending 态）");
        // ★R92-④（审查 B2 修）：定档的准入信号只有 isItemValid（原版六条玩家放入分支共同的闸），
        // 程序化写入走 setStackInSlot / insertItem ★不经过它 ⇒ 用例必须按真实契约两步走；
        // 直接 setStackInSlot 就不是"玩家放置"，而是本号明确不许建档的那一类自动落点。
        inv.storage()
            .isItemValid(slot, stack(1));
        inv.storage()
            .setStackInSlot(slot, stack(1));
        final PocketFilterConfig.Filter declared = inv.filters()
            .at(item, slot);
        SimpleAssert.that(declared != null, "★放置成功 ⇒ 本格以那一件建档（用户要的「玩家直接放东西上去配置」）");
        SimpleAssert.eq(
            PocketAeChannelOps.contentKey(stack(1)),
            declared == null ? "" : declared.key(),
            "★声明的载荷键 = 格内实栈的键（同一只键函数，不造第二份键式样）");
        SimpleAssert.eq(
            PocketConstants.GHOST_ATTR_MEMORY,
            inv.filters()
                .attrAt(item, slot),
            "★定档不改属性（定档 ≠ 转 BIND ⇒ 不会替玩家发明需求外的自动拉货）");
        // ---- ③ 反控一：已定档的记忆格再放<b>异类</b> ⇒ 声明一个字都不变（P2 裁定）----
        inv.storage()
            .isItemValid(slot, stackDistill(1, 7));
        inv.storage()
            .setStackInSlot(slot, stackDistill(1, 7));
        final PocketFilterConfig.Filter afterOther = inv.filters()
            .at(item, slot);
        SimpleAssert.that(
            afterOther != null && afterOther.key()
                .equals(declared.key()),
            "★放异类不得改写既有声明（换了就是「放置与定档永久耦合」）");
        // ---- ④ 反控二：NONE / BIND 格放置既不建档也不被本号放开 ----
        final PocketInventory plain = PocketInventory.readFrom(null);
        plain.storage()
            .setStackInSlot(5, stack(1));
        SimpleAssert.that(
            plain.filters()
                .at(item, 5) == null,
            "普通格放置 ⇒ 不产生声明（NONE 档不在 D4 范围内）");
        plain.filters()
            .setAttr(item, 6, PocketConstants.GHOST_ATTR_BIND);
        plain.storage()
            .setStackInSlot(6, stack(1));
        SimpleAssert.that(
            plain.filters()
                .at(item, 6) == null,
            "★BIND 档空格放置 ⇒ 同样不自动建档（只开 memory 档）");
        // ---- ④b ★审查 B2 的正证：记忆档 pending 格被<b>程序化落点</b>填上 ⇒ 不得建档 ----
        final PocketInventory auto = PocketInventory.readFrom(null);
        auto.filters()
            .setAttr(item, 7, PocketConstants.GHOST_ATTR_MEMORY);
        auto.storage()
            .setStackInSlot(7, stack(1)); // ★不经 isItemValid = 整理 / 产物重塞 / 拉取落点 / 读档那一类
        SimpleAssert.that(
            auto.filters()
                .at(item, 7) == null,
            "★程序化写入不得定档（旧形状把定档挂在 onContentsChanged 上 ⇒ 一次自动落点就能把无关物品记成该格的记忆）");
        auto.storage()
            .isItemValid(7, stack(1));
        auto.storage()
            .setStackInSlot(7, stack(1));
        final String autoDeclaredKey = auto.filters()
            .at(item, 7) == null ? ""
                : auto.filters()
                    .at(item, 7)
                    .key();
        SimpleAssert.that(!autoDeclaredKey.isEmpty(), "★玩家那一次确实定档了");
        auto.storage()
            .setStackInSlot(7, stackDistill(1, 9));
        SimpleAssert.that(
            autoDeclaredKey.equals(
                auto.filters()
                    .at(item, 7)
                    .key()),
            "★意图一次性：消费之后不留悬垂状态给后续程序化写入");
        // ---- ⑤ 读档窗口闭闸（源码半边：行为半边要手改 ghost blob，成本不划算 ⇒ 按计划退阶成形状判据）----
        final java.util.List<String> inventorySrc = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (inventorySrc == null) {
            System.out.println("[NOTE] 读不到 PocketInventory.java ⇒ R92-④ 的意图机制半边【未验】（★不是通过）");
            return;
        }
        final int hookStart = methodStart(inventorySrc, "private void declareMemoryFromPlacement(int slot) {");
        SimpleAssert.that(hookStart >= 0, "★物品腿落档方法必须在场（按签名定位）");
        final int hookEnd = methodEnd(inventorySrc, hookStart);
        SimpleAssert.that(
            regionContainsCode(inventorySrc, hookStart, hookEnd, "placementIntentSlot"),
            "★落档必须先消费玩家放置意图（★审查 B2：旧形状只看回调，整理 / 产物重塞 / 拉取落点都会误定档）");
        SimpleAssert
            .eq(0, countCodeLinesIn(inventorySrc, "loadingFromNbt"), "★旧的读档闭闸必须随意图机制一起撤掉（两套并存 = 同一条纪律两处真相，且旧名不得留尸）");
        final int validStart = methodStart(inventorySrc, "public boolean isItemValid(int slot, ItemStack stack) {");
        final int validEnd = methodEnd(inventorySrc, validStart);
        SimpleAssert.that(validStart >= 0 && validEnd > validStart, "★定位 isItemValid（意图的唯一登记口）");
        SimpleAssert.that(
            regionContainsCode(inventorySrc, validStart, validEnd, "recordPlacementIntent("),
            "★意图只能在 isItemValid 登记（它是玩家放入分支唯一的公共闸，程序化写入不经过它）");
        final int intentReg = firstCodeLineWith(inventorySrc, validStart, validEnd, "recordPlacementIntent(");
        final int ghostEarly = firstCodeLineWith(inventorySrc, validStart, validEnd, "!isGhostItemSlot(slot)");
        SimpleAssert
            .that(intentReg >= 0 && ghostEarly > intentReg, "★登记必须排在 !isGhostItemSlot 早退之前（pending 格按定义无声明，走到早退就再没机会）");
        SimpleAssert.that(
            regionContainsCode(inventorySrc, hookStart, hookEnd, "memoryPendingForPlacement("),
            "★准入判据问单源（本文件不含第二份位表读法）");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(inventorySrc, "attrAt("),
            "★PocketInventory 全文件不得直接读 attr 位表（与 R91-⑤ 那条同判据，本号新增腿也没破它）");
        // ★旧形状在这里钉的是"读档闭闸排在 loadGroup 之前"；意图机制下读档根本拿不到意图 ⇒
        // 那条形状判据随机制一起作废，换成钉"新会话的意图起点为空"（读档天然安全，不需要第二道闸）。
        final PocketInventory fresh = PocketInventory.readFrom(null);
        fresh.storage()
            .setStackInSlot(4, stack(1));
        SimpleAssert.that(
            fresh.filters()
                .at(item, 4) == null,
            "★新会话里任何不经 isItemValid 的写入都不定档（意图起点为空 = 读档必然不定档）");
        // ---- ⑥ 流体腿与源质腿的接线半边：各只有一个落笔点，且抽取方向不建档 ----
        final java.util.List<String> transfer = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFluidTransfer.java");
        if (transfer != null) {
            final int drain = methodStart(
                transfer,
                "public static void drainIntoTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units,");
            final int drainEnd = methodEnd(transfer, drain);
            SimpleAssert.eq(
                2,
                countRegionCode(transfer, drain, drainEnd, "cells.memoryDeclareFromIntake("),
                "★流体腿两个成功点各建档一次（接口型容器支 + 注册表/NBT 型支），★不多不少");
            final int fillFrom = methodStart(
                transfer,
                "public static void fillFromTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units) {");
            SimpleAssert.eq(
                0,
                countRegionCode(transfer, fillFrom, methodEnd(transfer, fillFrom), "memoryDeclareFromIntake("),
                "★抽取/回滚方向不建档（退液不是放置）");
        }
        final java.util.List<String> cell = guiPocketSource("NekoEssenceGhostCell.java");
        if (cell != null) {
            SimpleAssert
                .eq(0, countCodeLinesIn(cell, "!ghost &&"), "★R92-④ 撤形状：源质格的「已声明就整条关掉左键分流」必须消失（否则放瓶入口在属性闸之前就不可达）");
        }
    }

    /**
     * ★★R91-b 的 NEI 拖拽分派表：<b>四行</b>真值 + 三组格件都真按它分派。
     * <p>
     * 四行：显式 BIND ⇒ 载荷写进 BIND（既有语义）；显式 MEMORY ⇒ 载荷写进 MEMORY（★attr 优先，
     * 不"借拖拽顺手改成另一种属性"）；<b>无 attr 无 P 的空格 ⇒ 隐式建档</b>（★需求 4 一字不许回退）；
     * <b>只有 P ⇒ 不响应</b>（用户原话"alt 右键的锁格子是没效果的"）。
     * ★接线半边必须钉<b>行序</b>：IGNORE 判在 {@code draggedStack.stackSize = 0} 之前 ——
     * 判晚了就是"P 格把玩家拖着的虚拟栈吃掉"，那比没反应更坏。
     */
    private static void ghostDragDispatchByAttrFourRows() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        final PocketGhostRequest.DragRoute explicitBind = PocketGhostRequest.DragRoute.EXPLICIT_BIND;
        final PocketGhostRequest.DragRoute explicitMemory = PocketGhostRequest.DragRoute.EXPLICIT_MEMORY;
        final PocketGhostRequest.DragRoute implicitBind = PocketGhostRequest.DragRoute.IMPLICIT_BIND;
        final PocketGhostRequest.DragRoute ignore = PocketGhostRequest.DragRoute.IGNORE;
        // ---- ① 四行真值（★逐行写死，不给算式）----
        SimpleAssert.eq(explicitBind, PocketGhostRequest.dragRouteOf(bind, false), "行 1：显式 BIND ⇒ EXPLICIT_BIND");
        SimpleAssert.eq(
            explicitBind,
            PocketGhostRequest.dragRouteOf(bind, true),
            "★行 1b：BIND + P ⇒ attr 优先（仍是 EXPLICIT_BIND，★不得被 P 弄成 IGNORE）");
        SimpleAssert
            .eq(explicitMemory, PocketGhostRequest.dragRouteOf(memory, false), "行 2：显式 MEMORY ⇒ EXPLICIT_MEMORY");
        SimpleAssert.eq(explicitMemory, PocketGhostRequest.dragRouteOf(memory, true), "★行 2b：MEMORY + P ⇒ attr 优先");
        SimpleAssert.eq(implicitBind, PocketGhostRequest.dragRouteOf(none, false), "★行 3：无 attr 无 P ⇒ 隐式建档（需求 4 不回退）");
        SimpleAssert.eq(ignore, PocketGhostRequest.dragRouteOf(none, true), "★行 4：只有 P ⇒ 不响应");
        // ---- ② 越界 attr 先归一，再走行 3/4（★伪造的第四档不得成为第五种行为）----
        for (int junk : new int[] { -1, 3, 9, Integer.MAX_VALUE, Integer.MIN_VALUE }) {
            SimpleAssert.eq(implicitBind, PocketGhostRequest.dragRouteOf(junk, false), "越界 " + junk + " + 无 P ⇒ 隐式建档");
            SimpleAssert.eq(ignore, PocketGhostRequest.dragRouteOf(junk, true), "越界 " + junk + " + P ⇒ 不响应");
        }
        // ---- ③ 分派表只有四档（★枚举形状本身就是判据：加一档就是"多一个状态要画/多一支要测"）----
        SimpleAssert.eq(4, PocketGhostRequest.DragRoute.values().length, "★四行封顶，第五档要重新裁定");
        // ---- ④ 三档"会建档"的档位在请求面上是<b>同一条 SET</b>（attr 只能由 FLG 改）----
        SimpleAssert.that(
            explicitBind != ignore && explicitMemory != ignore && implicitBind != ignore,
            "★正控：前三档互不相同且都不等于 IGNORE（否则下面的行序判据在拿恒等式骗自己）");
        // ---- ⑤ 接线半边：三组格件都按这张表分派，且 IGNORE 判在吃栈之前 ----
        for (String fileName : ghostWidgetFiles()) {
            final java.util.List<String> lines = guiPocketSource(fileName);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + fileName + " ⇒「拖拽分派表接线」的半边【未验】（★不是通过）");
                continue;
            }
            final int start = methodStart(
                lines,
                "public boolean handleDragAndDrop(ItemStack draggedStack, int button) {");
            SimpleAssert.that(start >= 0, "★" + fileName + " 的拖拽入口必须能按签名定位（签名漂了本段读数不算）");
            final int end = methodEnd(lines, start);
            final int route = firstCodeLineWith(lines, start, end, "dragRouteOf(");
            final int swallow = firstCodeLineWith(lines, start, end, "draggedStack.stackSize = 0");
            SimpleAssert.that(route >= 0, "★" + fileName + " 的拖拽必须问那张唯一的分派表（读到 -1 ⇒ 本格件自己抄了一份判据 = 第二处真相）");
            SimpleAssert
                .that(regionContainsCode(lines, route, end, "DragRoute.IGNORE"), "★" + fileName + " 必须显式拒 IGNORE 档");
            SimpleAssert.that(
                swallow < 0 || route < swallow,
                "★★IGNORE 判据必须排在吃栈【之前】（" + fileName
                    + "：route="
                    + route
                    + " swallow="
                    + swallow
                    + "）——判晚了就是「P 格吃掉玩家拖着的虚拟栈」");
            SimpleAssert.that(regionContainsCode(lines, route, end, "requestGhost("), "★三档建档都发同一条 SET（★不得为拖拽另造动作码）");
            // ★SET 永不顺手改 attr（"已有显式 attr 时 attr 优先"的落点侧）
            SimpleAssert.eq(
                0,
                countRegionCode(lines, start, end, "setGhostAttr("),
                "★" + fileName + " 的拖拽体不得自己改 attr（客户端直改位表 = 第二处真相）");
            SimpleAssert.eq(
                0,
                countRegionCode(lines, start, end, "GHOST_FLAG_"),
                "★" + fileName + " 的拖拽体不得顺手发 FLG（那会变成「一次拖拽两条请求」的半态）");
        }
        // ---- ⑥ ★服务端 SET 支也不顺手改 attr（成对：两端都不改，才叫"attr 只由手势管"）----
        final java.util.List<String> request = guiPocketSource("PocketGhostRequest.java");
        if (request == null) {
            System.out.println("[NOTE] 读不到 PocketGhostRequest.java ⇒「SET 不动 attr」的半边【未验】（★不是通过）");
        } else {
            final int setStart = methodStart(
                request,
                "private static Decision applySet(int slotIndex, String payloadKey");
            SimpleAssert.that(setStart >= 0, "★applySet 必须还能按签名定位（签名漂了 ⇒ 下面两条读数不算）");
            SimpleAssert.eq(
                0,
                countRegionCode(request, setStart, methodEnd(request, setStart), "setAttr("),
                "★★SET 支一个 attr 都不写（否则拖一次 MEMORY 格就把它改回 BIND，四行表第 2 行当场作废）");
            SimpleAssert.eq(
                0,
                countRegionCode(request, setStart, methodEnd(request, setStart), "setUploadBlocked("),
                "★SET 支也不写 P（P 只能由 alt+右 挂上）");
        }
    }

    /**
     * ★R91-⑤ 的裁定原文：<b>{@code L}（记忆）纯过滤，不产生任何 AE 拉取行为；补货行为仍只认 BIND</b>。
     * <p>
     * ★刻意<b>不</b>写成"只有 BIND 才拉"：那会回退需求 4 —— 从没做过手势的旧声明（{@code NONE} + 有载荷）
     * 今天就在拉，用户没抱怨过它。所以真值只有 MEMORY 一档不拉。
     * 三条成对：① MEMORY 不拉、另两档拉；② ★{@code L} 不改变上传结论（只有 P 拦上传）；
     * ③ ★闸门真的只住在 {@code PocketChannelRunner} 的补货循环里一处（写进 extract 就得把两张表传下去）。
     */
    private static void ghostMemoryNeverPullsOthersDo() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        // ---- ① 抽取闸门真值表（三档 + 越界）----
        final PocketFilterConfig cfg = new PocketFilterConfig();
        cfg.add(7, new PocketFilterConfig.ItemFilter(7, 2621, 7, "AAA"));
        cfg.add(3, new PocketFilterConfig.FluidFilter(3, "lava"));
        cfg.add(12, new PocketFilterConfig.EssenceFilter(12, "essentia", "aer"));
        SimpleAssert.that(cfg.pullsFromCell(Kind.ITEM, 7), "★无 attr 的旧声明照旧拉（需求 4 不回退 = 这条最容易写反）");
        cfg.setAttr(Kind.ITEM, 7, bind);
        SimpleAssert.that(cfg.pullsFromCell(Kind.ITEM, 7), "BIND 拉（它【就是】补货请求）");
        cfg.setAttr(Kind.ITEM, 7, memory);
        SimpleAssert.eq(Boolean.FALSE, cfg.pullsFromCell(Kind.ITEM, 7), "★MEMORY 一格都不拉（纯过滤）");
        cfg.setAttr(Kind.ITEM, 7, none);
        SimpleAssert.that(cfg.pullsFromCell(Kind.ITEM, 7), "★撤掉记忆后立刻恢复抽取（同值语义：NONE 是「没做过手势」，不是「禁止」）");
        for (Kind kind : new Kind[] { Kind.ITEM, Kind.FLUID, Kind.ESSENCE }) {
            SimpleAssert
                .that(cfg.pullsFromCell(kind, 99), "★闸门只看 attr、不看有没有载荷（没声明的格 attr=NONE ⇒ 读数仍是「拉」；补货循环本就只遍历声明表，问不到那一格）");
            cfg.setAttr(kind, 3, memory);
            SimpleAssert.eq(Boolean.FALSE, cfg.pullsFromCell(kind, 3), "★" + kind + " 区域的 MEMORY 同样不拉（三区同一条判据）");
            cfg.setAttr(kind, 3, bind);
            SimpleAssert.that(cfg.pullsFromCell(kind, 3), "★" + kind + " 区域的 BIND 同样拉");
            cfg.setAttr(kind, 3, none);
            SimpleAssert.that(cfg.pullsFromCell(kind, 3), "★" + kind + " 区域归 NONE 后仍拉");
        }
        for (int junk : new int[] { -1, 5, 99 }) {
            cfg.setAttr(Kind.ESSENCE, 12, junk);
            SimpleAssert.that(cfg.pullsFromCell(Kind.ESSENCE, 12), "★越界 attr 归一成 NONE ⇒ 仍拉（不得凭空停掉一条补货）：" + junk);
        }
        // ---- ② ★L 不改变上传结论：只有 P 拦注入向（成对：两半都要读数）----
        final PocketFilterConfig up = new PocketFilterConfig();
        up.add(2, new PocketFilterConfig.ItemFilter(2, 2621, 0, ""));
        for (int attr : new int[] { none, bind, memory }) {
            up.setAttr(Kind.ITEM, 2, attr);
            SimpleAssert
                .eq(Boolean.FALSE, up.blocksUpload(Kind.ITEM, 2), "★attr=" + attr + " 都【不】拦上传（否则两种属性会互相改变对方语义）");
            up.setUploadBlocked(Kind.ITEM, 2, true);
            SimpleAssert.that(up.blocksUpload(Kind.ITEM, 2), "★P=on 才拦（attr=" + attr + " 不影响这一位）");
            up.setUploadBlocked(Kind.ITEM, 2, false);
        }
        up.setAttr(Kind.ITEM, 2, memory);
        up.setUploadBlocked(Kind.ITEM, 2, true);
        SimpleAssert
            .that(up.blocksUpload(Kind.ITEM, 2) && !up.pullsFromCell(Kind.ITEM, 2), "★一格两属性（L + P）合法且各判各的：既不拉也不上传");
        // ---- ③ 执法腿的形状：attr 的读法只有一处（★PocketInventory / Runner / ChannelOps 都不抄第二份位表）----
        SimpleAssert.eq(
            1,
            countMainJavaCodeLinesMatching("public\\s+int\\s+attrAt\\("),
            "attr 的读口定义恰 1 处（PocketFilterConfig#attrAt）");
        SimpleAssert.eq(1, countMainJavaCodeLinesMatching("public\\s+boolean\\s+uploadBlockedAt\\("), "P 的读口定义恰 1 处");
        SimpleAssert.eq(1, countMainJavaCodeLinesMatching("public\\s+boolean\\s+pullsFromCell\\("), "抽取闸门判据定义恰 1 处");
        SimpleAssert.eq(1, countMainJavaCodeLinesMatching("public\\s+boolean\\s+blocksUpload\\("), "上传闸门判据定义恰 1 处");
        if (countMainJavaCodeLinesMatching("public\\s+int\\s+attrAt\\(") < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 上面四条「判据唯一性」的读数【未验】（★不是通过）");
        }
        // ---- ④ 接线半边：Runner 的补货循环里闸门排在 extract 之前，且只此一处 ----
        final java.util.List<String> runner = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketChannelRunner.java");
        if (runner == null) {
            System.out.println("[NOTE] 读不到 PocketChannelRunner.java ⇒「MEMORY 不抽取」的接线半边【未验】（★不是通过）");
            return;
        }
        final int pulls = firstCodeLineWith(runner, 0, runner.size(), "pullsFromCell(");
        final int extract = firstCodeLineWith(runner, 0, runner.size(), "ops.extract(");
        SimpleAssert.that(pulls >= 0, "★补货循环必须问那条闸门（读到 -1 ⇒ L 只是画了个角标，「纯过滤」是空话）");
        SimpleAssert.that(extract >= 0, "★抽取调用点必须还在（正控：证明这条扫描面认得这个文件，上面的 -1 判据不是空转）");
        SimpleAssert.that(pulls < extract, "★闸门排在抽取【之前】（" + pulls + " < " + extract + "）——判晚了东西已经进格了");
        SimpleAssert.eq(1, countCodeLinesIn(runner, "pullsFromCell("), "★整个 Runner 只问一次（两张表各问一遍就是两处真相）");
        // ---- ⑤ ★P 的三条注入向执法腿都接上了（物品 / 流体 / 源质；源质要经格位归属反查）----
        final java.util.List<String> ops = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketAeChannelOps.java");
        if (ops == null) {
            System.out.println("[NOTE] 读不到 PocketAeChannelOps.java ⇒「P 的注入向执法」接线半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(3, countCodeLinesIn(ops, "blocksUpload("), "★三条来源支各问一次（物品 / 流体 / 源质；少一支 = 那一类照样上传）");
        SimpleAssert.eq(0, countCodeLinesIn(ops, "attrAt("), "★注入向【不看】attr（只有 P 拦，见本用例②）⇒ 这里不得出现第二判据");
        SimpleAssert.that(
            textMatches(ops, "blocksUpload\\(PocketFilterConfig\\.Kind\\.ESSENCE,\\s*cell\\)"),
            "★源质支必须按【反查到的格位】问 P（来源是 tag 级、P 挂在格上，少一次 cellOf 就是漏一支）");
        SimpleAssert.that(countCodeLinesIn(ops, "cellOf(") >= 1, "★正控：cellOf 的调用确实在场（上面那条多行正则才有意义）");
    }

    /** ★R91-C：三组格件的手势接线（★逐个控件 × 逐个手势，一条都不许多也不许少）。 */
    private static void ghostThreeWidgetsGesturesWired() {
        final String bind = PocketConstants.GHOST_FLAG_BIND;
        final String memory = PocketConstants.GHOST_FLAG_MEMORY;
        final String block = PocketConstants.GHOST_FLAG_UPLOAD_BLOCK;
        SimpleAssert.eq("B", bind, "★中键的手势字母（改它 = 改文法，两份端都要红）");
        SimpleAssert.eq("M", memory, "★alt+左的手势字母");
        SimpleAssert.eq("P", block, "★alt+右的手势字母");
        // ---- ① 三组格件 × 三手势：逐个接线 + 排序判据 + 中键早退不调 super ----
        for (String fileName : ghostWidgetFiles()) {
            final java.util.List<String> lines = guiPocketSource(fileName);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + fileName + " ⇒「三手势接线」的半边【未验】（★不是通过）");
                continue;
            }
            final int start = methodStart(lines, "Result onMousePressed(int mouseButton) {");
            SimpleAssert.that(start >= 0, "★" + fileName + " 的手势入口必须能按签名定位（改派后签名漂了 ⇒ 本段读数不算）");
            final int end = methodEnd(lines, start);
            final int bindAt = firstCodeLineWith(
                lines,
                start,
                end,
                "requestGhostFlag(PocketConstants." + "GHOST_FLAG_BIND");
            final int memoryAt = firstCodeLineWith(
                lines,
                start,
                end,
                "requestGhostFlag(PocketConstants." + "GHOST_FLAG_MEMORY");
            final int blockAt = firstCodeLineWith(
                lines,
                start,
                end,
                "requestGhostFlag(PocketConstants." + "GHOST_FLAG_UPLOAD_BLOCK");
            final int clearAt = firstCodeLineWith(lines, start, end, "requestGhostClear(");
            SimpleAssert.that(bindAt >= 0, "★" + fileName + " 的中键必须挂 BIND（R91-⑤ 的「中键 = 请求绑定」）");
            SimpleAssert.that(memoryAt >= 0, "★" + fileName + " 的 alt+左必须挂 MEMORY（旧「绑本格存量」已迁走）");
            SimpleAssert.that(blockAt >= 0, "★" + fileName + " 的 alt+右必须挂 P");
            SimpleAssert.that(clearAt >= 0, "★" + fileName + " 的右键解绑支必须还在（改派不是删口）");
            // ★★取证 G3：alt+右 必须排在【既有】的 "ghost && mouseButton == 1" 解绑支之前，
            // 否则声明格上的 alt+右会先被读成解绑 —— 玩家按出来的就不是 P。
            SimpleAssert.that(
                blockAt < clearAt,
                "★★排序即判据：" + fileName + " 的 alt+右(" + blockAt + ") 必须排在解绑(" + clearAt + ") 【之前】");
            SimpleAssert.that(bindAt < memoryAt && bindAt < blockAt, "★中键支排最前（与旧「中键早退」纪律同形）：" + fileName);
            // ★中键支必须早退且【不调 super】（原版把 button 2 读成 keyBindPickBlock ⇒ 创造取物）
            final int firstReturn = firstCodeLineWith(lines, bindAt, end, "return ");
            SimpleAssert.that(firstReturn > bindAt, "★" + fileName + " 的中键支必须自己 return（不早退 = 事件穿透）");
            SimpleAssert.eq(
                0,
                countRegionCode(lines, bindAt, firstReturn + 1, "super."),
                "★★中键支不得调 super（" + fileName + "）：原版 button 2 = 创造取物，这条安全语义与「整理走自家动作码」无关");
            // ★alt+左 无条件停住（不得交回原版读成普通左键放置）
            final int memoryReturn = firstCodeLineWith(lines, memoryAt, end, "return ");
            SimpleAssert.that(memoryReturn > memoryAt, "★" + fileName + " 的 alt+左支必须自己 return");
            SimpleAssert
                .eq(0, countRegionCode(lines, memoryAt, memoryReturn + 1, "super."), "★alt+左支也不得调 super（同一条手感纪律）");
            // ★三条出口都只能经面板那一条 FLG 通道，★本地一个字节都不改
            SimpleAssert.that(
                regionContainsCode(lines, start, end, "GHOST_REQUEST_SEPARATOR") == false,
                "★" + fileName + " 不得自己拼 C2S 串（拼装单源在 PocketGhostRequest#flagRequest）");
            SimpleAssert.eq(
                0,
                countRegionCode(lines, start, end, "setGhostAttr("),
                "★格件不得自改 attr 显示（attr 只能由 SYNC_GHOST_FLAGS 推回来）");
            SimpleAssert
                .eq(0, countRegionCode(lines, start, end, "sendGhostRequest("), "★格件不得绕开面板直接发包（区域/槽号的合法性校验只有一处）");
            // ★旧的两条 alt+左 支（"已是声明格 ⇒ 停住"与"绑本格存量"）必须合并掉，不留尸
            SimpleAssert.eq(
                0,
                countCodeLinesIn(lines, "requestBindFromContents(") + countCodeLinesIn(lines, "requestBindFromTank(")
                    + countCodeLinesIn(lines, "requestBindFromStock("),
                "★被改派的三个「绑本格存量」方法必须整体删除（R84 的 U2 纪律：不留注释尸）：" + fileName);
            // ★attr 与 P 的显示侧写入口 + 角标消费点都在
            SimpleAssert
                .that(countCodeLinesIn(lines, "setGhostAttr(") >= 1, "★" + fileName + " 必须有 attr 的显示侧写入口（面板推送落点）");
            SimpleAssert.that(countCodeLinesIn(lines, "setUploadBlocked(") >= 1, "★" + fileName + " 必须有 P 的显示侧写入口");
            SimpleAssert.that(
                countCodeLinesIn(lines, "ghostAttr()") >= 1,
                "★" + fileName + " 必须有 attr 的读数口（面板/tooltip 都问它，★不得只留字段）");
        }
        // ---- ② ★可写性三档：只有 MEMORY 的声明格开"放"这一侧（中栏真实格）----
        final java.util.List<String> filterSlot = guiPocketSource("NekoFilterSlot.java");
        if (filterSlot != null) {
            final int start = methodStart(filterSlot, "private void applyAccessibility() {");
            SimpleAssert.that(start >= 0, "★可写性必须收进一个唯一落点（两条路径各设一遍 accessibility 迟早分叉）");
            final int end = methodEnd(filterSlot, start);
            SimpleAssert.that(
                regionContainsCode(filterSlot, start, end, "ghostAttr == PocketConstants.GHOST_ATTR_MEMORY"),
                "★三档真值里必须有「MEMORY 开放置」那一档（否则记忆格永远放不进「那一种东西」，L 是死字）");
            SimpleAssert.that(
                regionContainsCode(filterSlot, start, end, "slot.canDragInto(!ghost)"),
                "★拖入侧仍按载荷判（★P 的拒收在 handleDragAndDrop 里，不在这里）");
            SimpleAssert.that(
                countCodeLinesIn(filterSlot, "applyAccessibility();") >= 2,
                "★setGhost 与 setGhostAttr 都必须经它（★同一条纪律，两条路径不各自判 accessibility）");
        } else {
            System.out.println("[NOTE] 读不到 NekoFilterSlot.java ⇒「可写性三档」的半边【未验】（★不是通过）");
        }
        // ---- ③ 面板的三手势出口与双源 accessor（★一根通道一个所有者）----
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒「SYNC_GHOST_FLAGS 与三组格件推送」的半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.that(
            textMatches(
                panel,
                "syncValue\\(\\s*SYNC_GHOST_FLAGS,\\s*new StringSyncValue\\(\\s*this::composeGhostFlags,\\s*this::applyGhostFlagsView\\s*\\)\\s*\\)"),
            "★属性层必须走【另一枚】StringSyncValue（R91-a 裁定 (b)：不扩 SYNC_GHOST 的段数、不焊回它的编解码）");
        SimpleAssert.that(
            textMatches(
                panel,
                "syncValue\\(\\s*SYNC_GHOST\\s*\\+\\s*\"\\.\"\\s*\\+\\s*partIndex,\\s*new StringSyncValue\\(")
                && countCodeLinesIn(panel, "ghostBlobPartOf(inventory.filters(), partIndex)") == 1
                && countCodeLinesIn(panel, "applyGhostPart(partIndex, blob)") == 1,
            "载荷按稳定索引分片注册独立S2C键，仍与属性通道分离");
        SimpleAssert
            .that(countCodeLinesIn(panel, "ghostAttrAt(") >= 4, "★三组格件各推一次 + accessor 定义（少于 4 = 有一组格件收不到 attr）");
        SimpleAssert.that(countCodeLinesIn(panel, "ghostUploadBlockedAt(") >= 4, "★同上：P 也要三组都推到");
        SimpleAssert.eq(
            6,
            countCodeLinesIn(panel, "clientGhostFlags"),
            "★客户端镜像恰六个代码位（★R97 R1 前为 4）：字段声明 + 覆盖两处（镜像本体 + 预测读的 inventory.filters()）"
                + " + applyGhostView 并入一处 + 两个 accessor（多一处 = 有第二根通道在抹它）");
        SimpleAssert.that(
            textMatches(panel, "PocketGhostRequest\\.applyFlagsBlob\\(\\s*blob,\\s*clientGhostFlags\\s*\\)"),
            "★镜像整体覆盖经单源解码口");
        SimpleAssert.that(regionContainsCode(panel, 0, panel.size(), "syncManager.isClient()"), "★双源 accessor 的分支在场");
        // ---- ④ ★整理仍由 R 键承担（中键让位之后，需求 5 那半不能凭空少一只手势）----
        final java.util.List<String> sortSlot = guiPocketSource("NekoFilterSlot.java");
        if (sortSlot != null) {
            final int start = methodStart(
                sortSlot,
                "public Interactable.Result onKeyPressed(char typedChar, int keyCode) {");
            SimpleAssert.that(start >= 0, "★R 键整理的挂点必须还在（中键让位后它是【唯一】的整理手势）");
            final int end = methodEnd(sortSlot, start);
            SimpleAssert.that(regionContainsCode(sortSlot, start, end, "Keyboard.KEY_R"), "★挂的键仍是 R");
            SimpleAssert.that(
                regionContainsCode(sortSlot, start, end, "requestSortFromWidget()"),
                "★按 R 真的发整理请求（走自家动作码，★不是中键那条）");
        }
    }

    /**
     * ★<b>R91-i（S5 落码）：pending 档（挂了 L、还没有载荷）的放置语义 = 不限制放置</b>——
     * 裁定不再留在"推演为不可达"栏（本仓通则：能用一行源码判真伪的前提，不许靠调用方形状推断）：
     * {@code allowsPlayerPlacement} 的返回值<b>本身就是契约</b>，本用例<b>直接调它</b>钉死，
     * 与"调用方今天问不问得到"无关。四档真值逐格钉：
     * ① MEMORY + 无载荷 ⇒ 任何键都放行（还没记住东西 ⇒ 无立场执法；载荷只由 NEI 拖拽或
     * "格内有物时再按一次手势"定档 = R91-⑤ 共同规则）；
     * ② MEMORY + 有载荷 ⇒ 只放被记住的那一条（逐字比键）；
     * ③ BIND/NONE + 有载荷 ⇒ 一律不放（R84 需求格禁放置原样）；
     * ④ 正交位 P 不参与本判据（挂了 P 不改上面三档的任何一条）。
     */
    private static void ghostMemoryPendingPlacementUnrestricted() {
        final String remembered = PocketFilterConfig.itemKey(2621, 0, "");
        final String other = PocketFilterConfig.itemKey(2622, 0, "");
        // ---- ① pending（attr=MEMORY、无载荷）⇒ 不限制放置 ----
        final PocketFilterConfig pending = new PocketFilterConfig();
        pending.setAttr(Kind.ITEM, 5, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.eq(null, pending.at(Kind.ITEM, 5), "前置：载荷表没有这一格（★这一档对物品调用方今天是问不到的，但契约在这）");
        SimpleAssert.eq(
            Boolean.TRUE,
            Boolean.valueOf(pending.allowsPlayerPlacement(Kind.ITEM, 5, remembered)),
            "★R91-i：pending ⇒ 放行（还没有可比载荷，限制无从谈起）");
        SimpleAssert.eq(
            Boolean.TRUE,
            Boolean.valueOf(pending.allowsPlayerPlacement(Kind.ITEM, 5, other)),
            "★放行对<b>任何</b>键成立（不是「恰好比中了什么」）");
        // ---- ② 定档之后接管：MEMORY + 有载荷 ⇒ 只放那一种 ----
        final PocketFilterConfig set = new PocketFilterConfig();
        set.setAttr(Kind.ITEM, 5, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(
            set.add(5, new PocketFilterConfig.ItemFilter(5, 2621, 0, "")),
            "前置：定档 = 拖拽落成载荷（NEI 拖 / 格内有物再按一次手势的共同规则）");
        SimpleAssert
            .eq(Boolean.TRUE, Boolean.valueOf(set.allowsPlayerPlacement(Kind.ITEM, 5, remembered)), "被记住的那一种放得进");
        SimpleAssert.eq(
            Boolean.FALSE,
            Boolean.valueOf(set.allowsPlayerPlacement(Kind.ITEM, 5, other)),
            "★另一种放不进（pending 的「放行」不留到定档之后）");
        // ---- ③ 另外两档不享有 pending 豁免 ----
        final PocketFilterConfig bindPending = new PocketFilterConfig();
        bindPending.setAttr(Kind.ITEM, 6, PocketConstants.GHOST_ATTR_BIND);
        SimpleAssert.eq(
            Boolean.FALSE,
            Boolean.valueOf(bindPending.allowsPlayerPlacement(Kind.ITEM, 6, remembered)),
            "BIND（含 pending BIND）⇒ 需求格默认禁放置（R84 口径，L 才开口子）");
        SimpleAssert.eq(
            Boolean.FALSE,
            Boolean.valueOf(new PocketFilterConfig().allowsPlayerPlacement(Kind.ITEM, 7, remembered)),
            "NONE ⇒ 不放行（默认禁放置是这条判据的地面真值，不是漏网）");
        // ---- ④ P 正交：挂不挂 P 不改三档真值 ----
        final PocketFilterConfig withP = new PocketFilterConfig();
        withP.setAttr(Kind.ITEM, 5, PocketConstants.GHOST_ATTR_MEMORY);
        withP.setUploadBlocked(Kind.ITEM, 5, true);
        SimpleAssert.eq(
            Boolean.TRUE,
            Boolean.valueOf(withP.allowsPlayerPlacement(Kind.ITEM, 5, other)),
            "★pending + P ⇒ 仍按 pending 放行放置（P 只管注入向，不管玩家放入）");
        withP.add(5, new PocketFilterConfig.ItemFilter(5, 2621, 0, ""));
        SimpleAssert
            .eq(Boolean.FALSE, Boolean.valueOf(withP.allowsPlayerPlacement(Kind.ITEM, 5, other)), "定档 + P ⇒ 照旧只放那一种");
        // ---- ⑤ 显式返回的源码形状：pending 支是一条真早退，不是布尔巧合 ----
        final java.util.List<String> cfg = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFilterConfig.java");
        if (cfg == null) {
            System.out.println("[NOTE] 读不到 PocketFilterConfig.java ⇒「pending 支显式返回」的半边【未验】（★不是通过）");
            return;
        }
        final int start = methodStart(
            cfg,
            "public boolean allowsPlayerPlacement(Kind kind, int slotIndex, String contentKey) {");
        SimpleAssert.that(start >= 0, "★L 的物品执法腿必须还能按签名定位");
        final int end = methodEnd(cfg, start);
        SimpleAssert.that(
            regionContainsCode(cfg, start, end, "return true;"),
            "★pending 档是一条【显式的】return true（R91-i：裁定写成返回，不写成「推演」）");
        SimpleAssert.eq(1, countRegionCode(cfg, start, end, "declared == null"), "★空载荷的读取点恰一处（判据本体，不复制第二份）");
    }

    /**
     * ★<b>R91-n（S6 审查收尾）：拖拽分派表 javadoc 与执法面对齐</b>。
     * <p>
     * 审查实读：{@code applySet} 从不问 {@code dragRouteOf} ⇒ 旧注释"服务端 SET 支也认它"是<b>代码说的
     * ≠ 文案说的</b>（D-1 型不实）。裁定＝<b>原文改述</b>，★<b>不</b>给 SET 支补那一问（那会为一句注释
     * 开出第二条执法腿与第二处真相）。本用例钉两面：① 旧不实句在两份源文件里<b>消失</b>（README 那句
     * "三处逐字同形"指的是手势族，不受影响）；② 新形状的<b>在场</b>——三个客户端格件各调一次 {@code dragRouteOf}、
     * 服务端 SET 支一处都不调（★"只在客户端"这句现在是可以机检的真话）。
     */
    private static void ghostDragRouteDocMatchesServerReality() {
        final java.util.List<String> request = guiPocketSource("PocketGhostRequest.java");
        if (request == null) {
            System.out.println("[NOTE] 读不到 PocketGhostRequest.java ⇒ R91-n 半边【未验】（★不是通过）");
            return;
        }
        // ★判据收窄（R82 的同一条教训：把"由 X 改成 Y"这段取舍理由一起删掉，下一个改判的人就看不见为什么改）：
        // 要拦的是<b>把旧句当当下契约的活句</b>，不是"这串字不许出现在仓库里"
        // ⇒ 带「不实」更正标记的叙述面按 R82 保留，去掉限定词的活句为零才算干净。
        final java.util.function.ToIntFunction<java.util.List<String>> liveOldClaim = lines -> {
            int hits = 0;
            for (String line : lines) {
                if (line.contains("SET 支也认它") && !line.contains("不实")) {
                    hits++;
                }
            }
            return hits;
        };
        SimpleAssert.eq(0, liveOldClaim.applyAsInt(request), "★旧不实句不得作为当下契约存在（带「不实」标记的叙述面按 R82 保留）");
        SimpleAssert.eq(Boolean.TRUE, textMatches(request, "只活在那一侧"), "★改述后的真话在场：IGNORE 只活在三个客户端格件");
        SimpleAssert.eq(Boolean.TRUE, textMatches(request, "R91-n"), "★改述留痕：这一条更正挂在 R91-n 上（下一个改判的人能回看裁定）");
        // SET 支一侧：服务端入口到 applySet，全程不问分派表（★补上那一问就是本条要拦的回归）
        final int setStart = methodStart(request, "private static Decision applySet(int slotIndex, String payloadKey,");
        SimpleAssert.that(setStart >= 0, "★applySet 必须还能按签名定位");
        final int setEnd = methodEnd(request, setStart);
        SimpleAssert
            .eq(0, countRegionCode(request, setStart, setEnd, "dragRouteOf("), "★SET 支一处都不问 dragRouteOf（与注释逐字对齐）");
        // 三个客户端格件：各调一次，★不多不少（多了 = 第二处判据，少了 = 手势族断线）
        for (String widget : Arrays
            .asList("NekoFilterSlot.java", "NekoPocketFluidSlot.java", "NekoEssenceGhostCell.java")) {
            final java.util.List<String> src = guiPocketSource(widget);
            SimpleAssert.that(src != null, "★读得到格件源码：" + widget);
            final int drag = methodStart(src, "public boolean handleDragAndDrop(ItemStack draggedStack, int button) {");
            final int dragEnd = methodEnd(src, drag);
            SimpleAssert.that(drag >= 0 && dragEnd > drag, "格件拖入口必须还能按签名定位：" + widget);
            SimpleAssert
                .eq(1, countRegionCode(src, drag, dragEnd, "dragRouteOf("), "★" + widget + " 的拖入口恰调一次 dragRouteOf");
        }
        // ★正控（两种检法各一条，否则上面的 0 / TRUE 都可能是空转读数）：
        SimpleAssert.eq(
            1,
            liveOldClaim.applyAsInt(Arrays.asList("旧行", "     * 三个格件都调它，服务端 SET 支也认它）：", "尾行")),
            "★正控 A：去掉限定词的<b>活句</b>样本会被报出来 ⇒ 上面那条「活句 = 0」是真读数");
        SimpleAssert.eq(
            0,
            liveOldClaim.applyAsInt(Collections.singletonList("     * ★R91-n 更正（原句「服务端 SET 支也认它」不实，已改述）")),
            "★正控 B：带「不实」标记的<b>叙述面</b>不被误报 ⇒ 收窄不是放水，是把判据精确到当下契约");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(
                Collections.singletonList("        final DragRoute route = dragRouteOf(attr, blocked);"),
                "dragRouteOf("),
            "★正控：调用形态检法认得 dragRouteOf( ⇒ 格件「恰 1」与 SET 支「恰 0」不是空转");
        // ★★成对负控（裁定要拦的那条路）：不许有人"为对齐注释"给 SET 支补上那一问 ⇒ 第二条执法腿。
        SimpleAssert
            .eq(0, countCodeLinesIn(request, "DragRoute route = dragRouteOf"), "SET 支没有被补上第二问（钉住 R91-n 裁定的另一半）");
    }

    /**
     * ★<b>R91-p（S6 审查收尾，非阻断项里最重的一条）：流体列的 {@code L} 真的有执法面</b>。
     * <p>
     * 用户原话点名「alt 左键会虚化<b>物品/流体/源质</b>」三处，而上一片的实读是 L 只有物品与源质两支，
     * 流体列挂了 {@code L} 一句都不拦。本片补第三支：判据单源住
     * {@code PocketFilterConfig#memoryAllowsFluid}（与物品 {@code allowsPlayerPlacement}、源质
     * {@code memoryAllowsTag} 同一条三口径），★两条调用通道都只问结论、不含第二份位表读法。
     * <p>
     * 取证结论：流体条<b>存在</b>"玩家放入"这条路径（不是补不了），且它只有两个入口 ⇒
     * ① 交互格里放容器 → {@code PocketFluidTransfer#drainIntoTank}（薄委托自 {@code PocketSlots}）；
     * ② 光标拎着容器点流体槽 → MUI2 {@code FluidSlotSyncHandler#fillFluid}，本仓在装配处挂库自带的
     * {@code filter} 谓词拦在预检。<b>抽取方向与灌回滚刻意不在闸内</b>（L 纯过滤，一条退液都不改变），
     * 本用例把这三条边界各钉一面。FluidStack 纯 JVM 不可构造（同 {@code fluidBarRoom} 那一条的实机项），
     * ⇒ 真值表半边调判据本体，接线半边按既有降级形状钉源码。
     */
    private static void ghostFluidMemoryGateTwoLegs() {
        // ---- ① 真值表：三条口径（非 MEMORY 不判 / 无载荷不拦 / 载荷不同才拒），★与源质支同族 ----
        final PocketFilterConfig cfg = new PocketFilterConfig();
        cfg.add(3, new PocketFilterConfig.FluidFilter(3, "water"));
        for (int attr : new int[] { PocketConstants.GHOST_ATTR_NONE, PocketConstants.GHOST_ATTR_BIND }) {
            cfg.setAttr(Kind.FLUID, 3, attr);
            SimpleAssert
                .that(cfg.memoryAllowsFluid(Kind.FLUID, 3, "lava"), "★attr=" + attr + " ⇒ 本闸根本不判（需求列仍可灌任意流体，R84 未动）");
        }
        cfg.setAttr(Kind.FLUID, 3, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 3, "water"), "★记忆列放行它记住的那一种");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, "lava"), "★另一种流体 ⇒ 拒（这才叫「只能放那一种」）");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, ""), "空名 ⇒ 拒（不得把「读不出身份」当放行）");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, null), "★null 名 ⇒ 拒（不得 NPE，也不得放行）");
        SimpleAssert
            .eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, "water:lava"), "★不许拿整键/拼接串蒙混（比的是流体名段，不是 contains）");
        // pending 档（挂了 L 还没定档）⇒ 不拦：R91-i 那条裁定在三处同一口径
        cfg.setAttr(Kind.FLUID, 9, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 9, "lava"), "★pending 记忆列 ⇒ 第一份流体灌得进（否则空格永远定不了档）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, cfg.attrAt(Kind.FLUID, 9), "★放行不吃掉 L（那一格仍是记忆列）");
        // 档位在别处（数据被改坏的形状）⇒ 乐观不拦，与源质支同一条口径
        cfg.setAttr(Kind.FLUID, 12, PocketConstants.GHOST_ATTR_MEMORY);
        cfg.add(12, new PocketFilterConfig.ItemFilter(12, 2621, 0, ""));
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 12, "lava"), "★本格声明不是流体声明 ⇒ 不拦（不凭猜测销毁玩家动作）");
        SimpleAssert.that(cfg.memoryAllowsFluid(null, 3, "lava"), "★null 区域 ⇒ 不拦（attrAt 回落 NONE，不得 NPE）");
        // P 正交：挂 P 不改本闸真值
        cfg.setUploadBlocked(Kind.FLUID, 3, true);
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 3, "water"), "★挂 P 的记忆列仍放行记住的那种（P 只管注入向）");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, "lava"), "★挂 P 也不给第二种流体开口子（两条纪律互不改写）");
        // ---- ② 接线半边：判据单源 + 两条通道 + 抽取方向不在闸内 ----
        final java.util.List<String> filterSrc = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFilterConfig.java");
        final java.util.List<String> transfer = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFluidTransfer.java");
        final java.util.List<String> slots = guiPocketSource("PocketSlots.java");
        final java.util.List<String> left = guiPocketSource("NekoPocketLeftColumn.java");
        final java.util.List<String> inventory = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java");
        if (filterSrc == null || transfer == null || slots == null || left == null || inventory == null) {
            System.out.println("[NOTE] 读不到流体支源码 ⇒ R91-p 的接线半边【未验】（★不是通过）");
            return;
        }
        final int def = methodStart(
            filterSrc,
            "public boolean memoryAllowsFluid(Kind kind, int slotIndex, String fluidName) {");
        SimpleAssert.that(def >= 0, "★流体支判据必须住在 PocketFilterConfig（三处同一张位表）");
        final int defEnd = methodEnd(filterSrc, def);
        SimpleAssert.eq(1, countRegionCode(filterSrc, def, defEnd, "attrAt("), "★判据体内 attrAt 恰一处（★不复制第二份位表读法）");
        SimpleAssert.eq(1, countRegionCode(filterSrc, def, defEnd, "fluidName.equals("), "★比较点是流体名，恰一处");
        // 通道一：交互格容器 → tank，闸排在任何容器副本被碰之前
        final int drain = methodStart(
            transfer,
            "public static void drainIntoTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units,");
        final int drainEnd = methodEnd(transfer, drain);
        SimpleAssert.that(drain >= 0 && drainEnd > drain, "★通道一必须还能按签名定位");
        SimpleAssert
            .eq(1, countRegionCode(transfer, drain, drainEnd, "cells.memoryAllowsFluid("), "通道一恰问一次判据（★不在本类自己判 attr）");
        final int gate = firstCodeLineWith(transfer, drain, drainEnd, "cells.memoryAllowsFluid(");
        final int target = firstCodeLineWith(transfer, drain, drainEnd, "cells.tank(tank)");
        SimpleAssert.that(gate >= 0 && target >= 0 && gate < target, "★拒收排在取 tank 之前（什么都没碰就回绝）");
        SimpleAssert.that(
            regionContainsCode(transfer, drain, drainEnd, "KEY_TANK_MEMORY_LOCKED"),
            "★通道一的拒收会说话（与 tank_full 同一条「整笔放弃必给回执」纪律）");
        // 通道一不得被灌装/回滚支复用（L 纯过滤，一条退液都不改变）
        final int fillFrom = methodStart(
            transfer,
            "public static void fillFromTank(Cells cells, int sourceIndex, int tank, ItemStack unit, int units) {");
        final int fillFromEnd = methodEnd(transfer, fillFrom);
        SimpleAssert
            .eq(0, countRegionCode(transfer, fillFrom, fillFromEnd, "memoryAllowsFluid("), "★抽取方向不在本闸内（对齐「纯过滤」承诺）");
        // gui 侧只转发结论
        final int cellsImpl = methodStart(slots, "public boolean memoryAllowsFluid(int tank, FluidStack content) {");
        SimpleAssert.that(cellsImpl >= 0, "★通道一的端口实现必须在场");
        // ★★<b>R92-④：区间收口改用「下一个方法签名」，不再用 methodEnd</b> —— 适配器里的成员是 12 空格缩进，
        // 而 methodEnd 找的是"类方法级 4 空格闭括号" ⇒ 它给的是<b>整个工厂方法</b>的末、区间混进邻居。
        // 本号新增的落档腿恰好落在隔壁，把"恰 1 条 accessor"顶成 2 才暴露出来：<b>那条读数一直在偏松地跑</b>
        // （不是本号改坏的，是本号顺手补的硬）。改成逐方法各钉一次。
        final int declareImpl = methodStart(
            slots,
            "public void memoryDeclareFromIntake(int tank, FluidStack content) {");
        SimpleAssert.that(declareImpl > cellsImpl, "★R92-④：流体支的落档腿端口必须在场（放置即配置的接线面）");
        final int cellsImplEnd = declareImpl;
        SimpleAssert.eq(1, countRegionCode(slots, cellsImpl, cellsImplEnd, "filters()"), "★端口体内只经那一条 accessor 问位表");
        SimpleAssert.eq(0, countRegionCode(slots, cellsImpl, cellsImplEnd, "attrAt("), "★端口体内不含第二份 attr 读法（单源纪律）");
        final int declareImplEnd = methodStart(slots, "public void placeProcessed(");
        SimpleAssert.that(declareImplEnd > declareImpl, "★定位落档腿端口区间末（placeProcessed 签名）");
        SimpleAssert
            .eq(1, countRegionCode(slots, declareImpl, declareImplEnd, "filters()"), "★R92-④：落档腿同样只经一条 accessor");
        SimpleAssert.eq(0, countRegionCode(slots, declareImpl, declareImplEnd, "attrAt("), "★落档腿不抄第二份位表读法");
        SimpleAssert.that(
            regionContainsCode(slots, declareImpl, declareImplEnd, "memoryPendingForPlacement("),
            "★R92-④：准入判据问单源（不在适配器里自己拼「attr + 有无声明」两条）");
        SimpleAssert.that(
            regionContainsCode(slots, declareImpl, declareImplEnd, ".declare("),
            "★R92-④：写入走 PocketFilterConfig#declare 那一条唯一原语");
        SimpleAssert.eq(
            0,
            countRegionCode(transfer, fillFrom, fillFromEnd, "memoryDeclareFromIntake("),
            "★R92-④：灌装回抽支不建档（退液不是放置，与「L 纯过滤、一条退液都不改变」同形）");
        // 通道二：光标拎容器点流体槽 → MUI2 handler 的 filter 谓词，落在 fillFluid 预检
        final int bars = methodStart(left, "private static IWidget fluidSlots(NekoPocketPanel ui) {");
        final int barsEnd = methodEnd(left, bars);
        SimpleAssert.eq(
            1,
            countRegionCode(left, bars, barsEnd, ".filter("),
            "★通道二恰挂一处库自带 filter 谓词（★不改 phantom/canFill/canDrain 开关）");
        SimpleAssert.eq(1, countRegionCode(left, bars, barsEnd, "memoryAllowsFluid("), "通道二同样只问那张位表");
        SimpleAssert.eq(0, countRegionCode(left, bars, barsEnd, "phantom("), "★没把槽改成 phantom（改了会把流体写进真实槽 = 破需求 2）");
        SimpleAssert.eq(0, countRegionCode(left, bars, barsEnd, "attrAt("), "★装配处不抄判定");
        // 旧假话的另一面：README 里"三条执法腿"的说明在场，且流体那条点了两个入口 —— ★该断言已随
        // v1.8.52（R103，1548c8b）的 README 洗版退场：那轮把口袋小节极限精简成文风化描述，
        // 「三条执法腿 / drainIntoTank / filter」的技术说明整体移除 ⇒ README 不再对这功能作声明，
        // 「不得写补好了而其实没接」的宿主没了（写回去等于让测试替 README 立它没立的承诺）。
        // 代码侧两条执法腿的接线判据（上面全部）原样保留，README 侧这半边退账。
    }

    /** ★源质格匹配则落 ESSENCE 空间；不匹配 / 无通道 / 灰显 / 右键一律不收。 */
    private static void essenceGhostDragLandsEssenceSpace() {
        final String typeId = "essentia";
        SimpleAssert.eq(
            "e:essentia:ignis",
            NekoEssenceGhostCell.ghostKeyFor(0, true, true, "ignis", typeId),
            "匹配 ⇒ e:typeId:tag（键格式仍是 PocketFilterConfig 那三种之一）");
        SimpleAssert.eq("", NekoEssenceGhostCell.ghostKeyFor(0, true, false, "ignis", typeId), "★tag 不匹配 ⇒ 不收");
        SimpleAssert.eq("", NekoEssenceGhostCell.ghostKeyFor(1, true, true, "ignis", typeId), "右键 ⇒ 不收（解绑走 CLR|格号|E）");
        SimpleAssert.eq("", NekoEssenceGhostCell.ghostKeyFor(0, false, true, "ignis", typeId), "TC 不在场灰显 ⇒ 不收");
        SimpleAssert.eq(
            "",
            NekoEssenceGhostCell.ghostKeyFor(0, true, true, "ignis", ""),
            "没有任何已注册通道能吃下这一 tag ⇒ 不收（不写死声明再静默空转）");
        SimpleAssert.eq("", NekoEssenceGhostCell.ghostKeyFor(0, true, true, null, typeId), "本格无 tag ⇒ 不收");

        final PocketFilterConfig config = new PocketFilterConfig();
        final String key = NekoEssenceGhostCell.ghostKeyFor(0, true, true, "ignis", typeId);
        final PocketGhostRequest.Decision applied = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(13, key), config);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, applied.outcome, "服务端收下源质声明");
        SimpleAssert.eq(Kind.ESSENCE, applied.kind, "★落在 ESSENCE 空间");
        assertFilterEquals(13, Kind.ESSENCE, "e:essentia:ignis", config.at(Kind.ESSENCE, 13));
        SimpleAssert.eq(null, config.at(Kind.ITEM, 13), "★中栏第 13 格没被顺手写上");
        SimpleAssert.that(
            PocketGhostRequest.apply(PocketGhostRequest.clearRequest(Kind.ESSENCE, 13), config)
                .changed(),
            "E 字母只解源质格那一格");
        SimpleAssert.eq(0, config.size(), "整表清空");
    }

}

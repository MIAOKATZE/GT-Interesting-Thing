// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.gui.pocket.NekoEssenceGhostCell;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketGhostMemoryAndDragTest {

    private PocketGhostMemoryAndDragTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("ghost_cap_readout_skips_memory", PocketGhostMemoryAndDragTest::ghostCapReadoutSkipsMemoryAttr);
        cases.put(
            "ghost_memory_placement_declares",
            PocketGhostMemoryAndDragTest::ghostMemoryPlacementDeclaresOnlyPending);
        cases.put(
            "essence_ghost_drag_lands_essence_space",
            PocketGhostMemoryAndDragTest::essenceGhostDragLandsEssenceSpace);
        cases.put(
            "ghost_drag_dispatch_by_attr_four_rows",
            PocketGhostMemoryAndDragTest::ghostDragDispatchByAttrFourRows);
        cases.put("ghost_memory_never_pulls_others_do", PocketGhostMemoryAndDragTest::ghostMemoryNeverPullsOthersDo);

        cases.put(
            "ghost_memory_pending_placement_unrestricted",
            PocketGhostMemoryAndDragTest::ghostMemoryPendingPlacementUnrestricted);
        cases.put("ghost_fluid_memory_gate_two_legs", PocketGhostMemoryAndDragTest::ghostFluidMemoryGateTwoLegs);
        TestRunner.run(PocketGhostMemoryAndDragTest.class, cases);
    }

    private static void ghostCapReadoutSkipsMemoryAttr() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, none), "有载荷 + NONE（NEI 拖入建档）⇒ 画");
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, bind), "有载荷 + BIND（中键绑定）⇒ 画");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(true, memory), "★有载荷 + MEMORY（alt+左）⇒ <b>不画</b>");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, none), "无载荷 ⇒ 不画（NONE 档不遮也不报）");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, bind), "无载荷 + BIND（pending 绑定）⇒ 不画");
        SimpleAssert.that(!PocketGhostRequest.capReadoutVisible(false, memory), "无载荷 + MEMORY（pending 记忆）⇒ 不画");
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, 99), "★越界 attr ⇒ normalize 成 NONE ⇒ 照画（不误撤）");
        SimpleAssert.that(PocketGhostRequest.capReadoutVisible(true, -7), "负 attr 同上");
        SimpleAssert.that(PocketGhostRequest.drawsGhostMask(true, memory), "MEMORY + 有载荷 ⇒ 遮罩仍在场（R91-⑤ 未动）");
        SimpleAssert.that(PocketGhostRequest.drawsGhostMask(false, memory), "MEMORY pending ⇒ 遮罩在场（未动）");
        SimpleAssert.that(!PocketGhostRequest.drawsGhostMask(false, none), "NONE 无载荷 ⇒ 不遮（未动）");
        SimpleAssert.eq("L", PocketGhostRequest.memoryBadgeText(memory), "★左上 L 仍随 MEMORY 画（用户要撤的是<b>右上橙字</b>，不是 L）");
        SimpleAssert.eq("", PocketGhostRequest.memoryBadgeText(bind), "L 只在 MEMORY 有（未动）");
        SimpleAssert.eq("", PocketGhostRequest.capReadout(-1), "capReadout 对负数仍空串（未动，★与可见性判据是两条不同的门）");
    }

    private static void ghostMemoryPlacementDeclaresOnlyPending() {
        final PocketFilterConfig.Kind item = PocketFilterConfig.Kind.ITEM;
        final PocketFilterConfig table = PocketFilterConfig.readFrom(new NBTTagCompound());
        final int slot = 3;
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "NONE + 无声明 ⇒ 不定档（普通格/未锁格放置不产生配置）");
        table.setAttr(item, slot, PocketConstants.GHOST_ATTR_BIND);
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "BIND + 无声明 ⇒ 不定档（★D4 只开 memory 档）");
        table.setAttr(item, slot, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(table.memoryPendingForPlacement(item, slot), "★MEMORY + 无声明（pending）⇒ 可定档");
        table.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 7, "", PocketConstants.FILTER_CAP_UNSET));
        SimpleAssert.that(!table.memoryPendingForPlacement(item, slot), "★MEMORY + 已有声明 ⇒ <b>不再定档</b>（P2：放置不覆盖配置）");
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.filters()
            .setAttr(item, slot, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(
            inv.filters()
                .at(item, slot) == null,
            "开局该格无声明（pending 态）");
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
        final PocketInventory auto = PocketInventory.readFrom(null);
        auto.filters()
            .setAttr(item, 7, PocketConstants.GHOST_ATTR_MEMORY);
        auto.storage()
            .setStackInSlot(7, stack(1));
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
    }

    private static void ghostDragDispatchByAttrFourRows() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
        final PocketGhostRequest.DragRoute explicitBind = PocketGhostRequest.DragRoute.EXPLICIT_BIND;
        final PocketGhostRequest.DragRoute explicitMemory = PocketGhostRequest.DragRoute.EXPLICIT_MEMORY;
        final PocketGhostRequest.DragRoute implicitBind = PocketGhostRequest.DragRoute.IMPLICIT_BIND;
        final PocketGhostRequest.DragRoute ignore = PocketGhostRequest.DragRoute.IGNORE;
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
        for (int junk : new int[] { -1, 3, 9, Integer.MAX_VALUE, Integer.MIN_VALUE }) {
            SimpleAssert.eq(implicitBind, PocketGhostRequest.dragRouteOf(junk, false), "越界 " + junk + " + 无 P ⇒ 隐式建档");
            SimpleAssert.eq(ignore, PocketGhostRequest.dragRouteOf(junk, true), "越界 " + junk + " + P ⇒ 不响应");
        }
        SimpleAssert.eq(4, PocketGhostRequest.DragRoute.values().length, "★四行封顶，第五档要重新裁定");
        SimpleAssert.that(
            explicitBind != ignore && explicitMemory != ignore && implicitBind != ignore,
            "★正控：前三档互不相同且都不等于 IGNORE（否则下面的行序判据在拿恒等式骗自己）");
    }

    private static void ghostMemoryNeverPullsOthersDo() {
        final int none = PocketConstants.GHOST_ATTR_NONE;
        final int bind = PocketConstants.GHOST_ATTR_BIND;
        final int memory = PocketConstants.GHOST_ATTR_MEMORY;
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
    }

    private static void ghostMemoryPendingPlacementUnrestricted() {
        final String remembered = PocketFilterConfig.itemKey(2621, 0, "");
        final String other = PocketFilterConfig.itemKey(2622, 0, "");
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
    }

    private static void ghostFluidMemoryGateTwoLegs() {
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
        cfg.setAttr(Kind.FLUID, 9, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 9, "lava"), "★pending 记忆列 ⇒ 第一份流体灌得进（否则空格永远定不了档）");
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, cfg.attrAt(Kind.FLUID, 9), "★放行不吃掉 L（那一格仍是记忆列）");
        cfg.setAttr(Kind.FLUID, 12, PocketConstants.GHOST_ATTR_MEMORY);
        cfg.add(12, new PocketFilterConfig.ItemFilter(12, 2621, 0, ""));
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 12, "lava"), "★本格声明不是流体声明 ⇒ 不拦（不凭猜测销毁玩家动作）");
        SimpleAssert.that(cfg.memoryAllowsFluid(null, 3, "lava"), "★null 区域 ⇒ 不拦（attrAt 回落 NONE，不得 NPE）");
        cfg.setUploadBlocked(Kind.FLUID, 3, true);
        SimpleAssert.that(cfg.memoryAllowsFluid(Kind.FLUID, 3, "water"), "★挂 P 的记忆列仍放行记住的那种（P 只管注入向）");
        SimpleAssert.eq(Boolean.FALSE, cfg.memoryAllowsFluid(Kind.FLUID, 3, "lava"), "★挂 P 也不给第二种流体开口子（两条纪律互不改写）");
    }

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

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

public final class PocketMagnetFilterTest {

    private PocketMagnetFilterTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("magnet_filter_three_state_enforcement", PocketMagnetFilterTest::magnetFilterEnforcementThreeStates);
        cases.put("magnet_filter_one_scan_gate_per_scan", PocketMagnetFilterTest::magnetFilterOneScanGatePerScan);
        cases.put("magnet_filter_cycle_keeps_entries", PocketMagnetFilterTest::magnetFilterCycleKeepsEntries);
        cases.put("magnet_filter_key_round_trip_and_malformed", PocketMagnetFilterTest::magnetFilterKeyRoundTripAndMalformed);
        cases.put("magnet_filter_call_chain_and_no_real_slot", PocketMagnetFilterTest::magnetFilterCallChainAndNoRealSlot);
        cases.put("magnet_config_ui_reaches_enforcement", PocketMagnetFilterTest::magnetConfigUiReachesEnforcement);
        cases.put("magnet_drag_records_without_consuming", PocketMagnetFilterTest::magnetDragRecordsWithoutConsuming);
        cases.put("magnet_three_state_ui_semantics", PocketMagnetFilterTest::magnetThreeStateUiSemantics);
        cases.put("magnet_panel_geometry_closes", PocketMagnetFilterTest::magnetPanelGeometryCloses);
        cases.put("magnet_pending_removed_from_magnet_mount", PocketMagnetFilterTest::magnetPendingRemovedFromMagnetMount);
        cases.put("magnet_blob_roundtrip_grammar_and_malformed", PocketMagnetFilterTest::magnetBlobRoundtripGrammarAndMalformed);
        TestRunner.run(PocketMagnetFilterTest.class, cases);
    }

    // ------------------------------------------------------------------ ★R96 S7a · 磁力三态名单（数据层 + 进执法）
    //
    // 本批五条把 S7 的"名单数据层 + 进执法"那一半钉住（UI 与拖入归 S7b）。两条口径先写在这里：
    // ① ★三态读法（"无限制"= 名单保留在场但不生效）同时活在<b>用例</b>与 PocketMagnetFilter 的类注释里，
    // S7b 的 tooltip 文案清单要引同一段（交付报告 r96-s7a.md 里已列逐字文案），不许只靠实现隐含；
    // ② 驱动本体（EntityItem / World）在本 JVM 不可造（既存的 [NOTE] 已承认这是实机项）⇒
    // "摘掉判定腿必红"这半边由<b>源码腿</b>承担（判定实参逐字 + 行序 + 数量），行为的三态翻转由
    // PocketMagnetFilter 的真实读路承担。两条合起来才是验收 1 的完整证据链。

    /** 名单数据层源码（与驱动同一批读点；三条"只有一处"的读数都按这个文件跑）。 */
    private static final String R96_MAGNET_FILTER_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketMagnetFilter.java";

    // ★S7a 补：上一手写五条用例时引用了下面五枚路径常量却<b>没有定义</b>（离线 javac 实测报"找不到符号"，
    // 即本文件在补齐前根本编不过）。此处按各用例的读点语义补齐定义，路径与 R96_READPOINT_FILES /
    // R96_MAGNET_FILES 同一清单口径，不引入新文件、不改任何判据。
    /** 键常量宿主（"根键字面量恰一处"与"冻结口径写在档上"两条源码腿的读点）。 */
    private static final String R96_POCKET_CONSTANTS_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketConstants.java";

    /** 服务端写口（跳 6 四条 perform* 与"读现态/落档各恰一处"的读点）。 */
    private static final String R96_SERVER_HANDLER_FILE = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java";

    /** 真实槽口径（"PocketSlots 不提名单格数"反向读数的读点）。 */
    private static final String R96_POCKET_SLOTS_FILE = "src/main/java/com/miaokatze/gtit/gui/pocket/PocketSlots.java";

    /** 会话容器（"PocketInventory 不参与名单"反向读数的读点）。 */
    private static final String R96_POCKET_INVENTORY_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketInventory.java";

    /**
     * ★S7a 验收 1：<b>名单真的被问到</b> —— 同一批条目、同一个实例，只换三态，结论必须翻转：
     * 白名单外的即使落在同一 AABB 也不吸、黑名单内的不吸、无限制档<b>名单在场但全部放行</b>。
     * 另钉"白名单 + 空名单 = 什么都不吸"这条不顺着 {@code NONE} 含糊的读法，以及"执法读的是<b>落档那一份</b>"。
     */
    private static void magnetFilterEnforcementThreeStates() {
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        SimpleAssert.that(filter.addEntry(100, 0), "加第一条");
        SimpleAssert.that(filter.addEntry(200, 3), "加第二条");
        SimpleAssert.eq(Boolean.FALSE, filter.addEntry(100, 0), "★同 id 同 meta 重复条目 ⇒ 幂等失败（不写第二份真相）");
        SimpleAssert.that(filter.addEntry(100, 4), "★meta 不同就是另一条条目（itemId + meta 才是身份）");
        SimpleAssert.eq(3, filter.size(), "去重后共三条");
        // ---- 档 1：无限制 = 名单在场但一律放行（三态读法第 1 条）----
        SimpleAssert.that(!filter.isEmpty(), "★前提：名单确实<b>在场</b>，否则这一档等于没测");
        SimpleAssert.that(
            filter.allows(100, 0) && filter.allows(200, 3) && filter.allows(999, 7),
            "★NONE 档：名单内、名单外全部放行（读法写在 PocketMagnetFilter 类注释，用例在此复述一遍）");
        // ---- 档 2：白名单 ----
        SimpleAssert.that(filter.setMode(PocketMagnetFilter.Mode.WHITELIST), "切白名单 = 真改变");
        SimpleAssert.that(filter.allows(100, 0) && filter.allows(200, 3), "白名单内的放行");
        SimpleAssert.that(!filter.allows(999, 7), "★白名单外 ⇒ 不吸（同一 AABB 里也不吸：判定排在位移之前）");
        SimpleAssert.that(filter.allows(100, 4), "★100:4 在第三条登记过 ⇒ 吸（离线跑暴露的自相矛盾：旧腿把已登记的 100:4 当成了「未登记」反例）");
        SimpleAssert.that(!filter.allows(100, 5), "★白名单登记了 100:0/100:4 而未登记 100:5 ⇒ 不吸（meta 参与判定）");
        // ---- 档 3：黑名单 ----
        SimpleAssert.that(filter.setMode(PocketMagnetFilter.Mode.BLACKLIST), "切黑名单 = 真改变");
        SimpleAssert.that(!filter.allows(100, 0), "★黑名单内 ⇒ 不吸");
        SimpleAssert.that(filter.allows(999, 7), "★黑名单外照吸（阳性对照：不是把磁力整体关死）");
        SimpleAssert
            .eq(Boolean.FALSE, filter.setMode(PocketMagnetFilter.Mode.BLACKLIST), "★同值 ⇒ 返回\"没改变\"（调用方据此不写档、不刷虚化）");
        // ---- 空名单在两档下的读法（不顺着 NONE 含糊）----
        final PocketMagnetFilter bare = new PocketMagnetFilter();
        SimpleAssert.that(bare.allows(1, 0), "NONE + 空名单 = 全放行");
        bare.setMode(PocketMagnetFilter.Mode.WHITELIST);
        SimpleAssert.that(!bare.allows(1, 0), "★白名单 + 空名单 = 什么都不吸（这是玩家显式选的姿态，不是「没配过」）");
        bare.setMode(PocketMagnetFilter.Mode.BLACKLIST);
        SimpleAssert.that(bare.allows(1, 0), "黑名单 + 空名单 = 全放行（表里没有该被拦的）");
        // ---- 执法读的是"落档那一份"：写出→读回，判定必须逐字相同 ----
        final NBTTagCompound root = new NBTTagCompound();
        filter.writeTo(root);
        final PocketMagnetFilter back = PocketMagnetFilter.readFrom(root);
        SimpleAssert.eq(PocketMagnetFilter.Mode.BLACKLIST, back.mode(), "往返后三态不变");
        SimpleAssert.eq(3, back.size(), "往返后条目数不变");
        SimpleAssert.that(!back.allows(100, 0) && back.allows(999, 7), "★往返后执法判定相同（驱动读的是档，不是谁手里那份现造的）");
        SimpleAssert.eq(0, back.readDropped(), "正向对照：自家写出的档零丢弃（畸形那条另测）");
        // ---- 源码腿：判定腿确实在抓取路径上、且实参逐字是 itemId + meta（★摘掉/换判据即红）----
        final java.util.List<String> mag = sourceLinesOrNull(R96_MAGNET_FILES[0]);
        if (mag == null) {
            System.out.println("[NOTE] 读不到 PocketMagnetDriver.java ⇒ 「执法腿的实参与位置」【未验】（★不是通过）");
            return;
        }
        final int tick = methodStart(
            mag,
            "public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {");
        final int tickEnd = methodEnd(mag, tick);
        final int loop = firstCodeLineWith(mag, tick, tickEnd, "for (EntityItem drop : nearby)");
        final int claim = firstCodeLineWith(mag, tick, tickEnd, "PocketMagnetClaims.claim(owner");
        final int allows = firstCodeLineWith(
            mag,
            tick,
            tickEnd,
            "if (!gate.allows(Item.getIdFromItem(content.getItem()), content.getItemDamage())) {");
        SimpleAssert.that(loop >= 0 && claim > loop, "前提：能定位实体循环与登记认领那一行");
        SimpleAssert.that(
            allows > loop && allows < claim,
            "★判定腿在实体循环<b>之内</b>、在登记认领<b>之前</b> ⇒ 被拦下的那件不位移、不认领（continue 就排在下一行）");
        SimpleAssert
            .eq(1, countRegionCode(mag, tick, tickEnd, "gate.allows("), "★每实体那一步只问一次（两处 = 两份判据，迟早有一处漏 meta 或 NBT）");
    }

    /**
     * ★S7a 验收 2：<b>每扫一次构建一次集合</b>（不是每实体一次）—— S6 成本纪律的延续。
     * 行为腿用 {@code scanGatesBuilt()} 那根计数探针真跑（1 次"扫" + 5000 次"实体"），
     * 源码腿钉"构建点恰一处、且不在收口拍"。
     */
    private static void magnetFilterOneScanGatePerScan() {
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        filter.setMode(PocketMagnetFilter.Mode.WHITELIST);
        for (int i = 0; i < PocketConstants.MAGNET_FILTER_SLOTS; i++) {
            SimpleAssert.that(filter.addEntry(32000 - i, i), "满档预算内第 " + i + " 条应可加");
        }
        SimpleAssert.eq(Boolean.FALSE, filter.addEntry(999999, 0), "★越出 72 格预算 ⇒ 拒收（不是先塞进集合再裁剪）");
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, filter.size(), "名单恰好装满");
        SimpleAssert.eq(0, filter.scanGatesBuilt(), "刚配好名单时一次集合都没建（构建只发生在扫描）");
        // ---- 一次"扫描" = 一个上下文；随后 5000 次"逐实体判定"不再建任何集合 ----
        final PocketMagnetFilter.ScanGate gate = filter.newScanGate();
        SimpleAssert.eq(1, filter.scanGatesBuilt(), "★一次扫描建一个上下文");
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, gate.size(), "★上下文真的带走了那 72 条（不是回表再查）");
        int hits = 0;
        for (int round = 0; round < 5000; round++) {
            if (gate.allows(
                32000 - (round % PocketConstants.MAGNET_FILTER_SLOTS),
                round % PocketConstants.MAGNET_FILTER_SLOTS)) {
                hits++;
            }
            gate.allows(999999, 0);
        }
        SimpleAssert.eq(1, filter.scanGatesBuilt(), "★5000 次逐实体判定之后仍是 1 ⇒ 集合构建次数 = 扫描次数，不是实体数");
        SimpleAssert.eq(5000, hits, "正控：命中的确在放行（判据不是恒假凑数）");
        // ---- NONE / 空名单那一档连复制都不做 ----
        final PocketMagnetFilter loose = new PocketMagnetFilter();
        SimpleAssert.eq(
            0,
            loose.newScanGate()
                .size(),
            "NONE 档的上下文里一个条目都不带（名单在场但不生效 ⇒ 不必复制）");
        SimpleAssert.eq(1, loose.scanGatesBuilt(), "探针照样计数（★探针本身不是构建，见下一段源码腿）");
        final PocketMagnetFilter black = new PocketMagnetFilter();
        black.setMode(PocketMagnetFilter.Mode.BLACKLIST);
        SimpleAssert.eq(
            0,
            black.newScanGate()
                .size(),
            "空名单 + 黑名单 ⇒ 零条目集合");
        // ---- 源码腿：构建点的位置与数量 ----
        final java.util.List<String> mag = sourceLinesOrNull(R96_MAGNET_FILES[0]);
        final java.util.List<String> filt = sourceLinesOrNull(R96_MAGNET_FILTER_FILE);
        if (mag == null || filt == null) {
            System.out.println("[NOTE] 读不到驱动或名单源码 ⇒ 「集合构建次数 = 扫描次数」的源码半边【未验】（★不是通过）");
            return;
        }
        final int tick = methodStart(
            mag,
            "public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {");
        final int tickEnd = methodEnd(mag, tick);
        final int settle = settleStart(mag);
        final int loop = firstCodeLineWith(mag, tick, tickEnd, "for (EntityItem drop : nearby)");
        final int emptyBack = firstCodeLineWith(mag, tick, tickEnd, "nearby == null || nearby.isEmpty()");
        SimpleAssert.eq(1, countRegionCode(mag, tick, tickEnd, "newScanGate("), "★位移拍里构建点恰一处（两处 = 两份集合）");
        SimpleAssert.that(
            firstCodeLineWith(mag, tick, tickEnd, "newScanGate(") > emptyBack
                && firstCodeLineWith(mag, tick, tickEnd, "newScanGate(") < loop,
            "★构建排在空 AABB 早退之后、实体循环之前 ⇒ 每扫一次一个，且无实体那一拍根本不建");
        SimpleAssert.eq(
            0,
            countRegionCode(mag, settle, methodEnd(mag, settle), "newScanGate("),
            "★收口拍不再建集合（入账按实体 id 取回，不重问名单）");
        SimpleAssert.eq(1, countCodeLinesIn(mag, "PocketMagnetFilter.readFrom("), "驱动里读名单恰一处（禁每实体读档）");
        // ★探针本体只是 int 自增：它自己不得变成第二次集合构建，否则"为了数构建而构建"
        SimpleAssert.eq(1, countCodeLinesIn(filt, "scanGatesBuilt++"), "计数探针本体恰一处自增");
        SimpleAssert.that(
            !filt.get(firstCodeLineWith(filt, 0, filt.size(), "scanGatesBuilt++"))
                .contains("new "),
            "★探针那一行不建任何对象（热路径成本只是 ++int）");
        SimpleAssert
            .eq(0, countCodeLinesIn(filt, "ordinal() + 1) % 3"), "★三态循环不写死模 3（将来加态不会静默漏改；序 = 声明序 + values().length）");
    }

    /**
     * ★S7a 验收 3：三态循环的<b>序</b>与「无限制保留名单」不丢数据 ——
     * 切到无限制再切回白名单，条目还在（含跨存读档那一圈）。
     */
    private static void magnetFilterCycleKeepsEntries() {
        final PocketMagnetFilter.Mode[] all = PocketMagnetFilter.Mode.values();
        SimpleAssert.eq(3, all.length, "★三态恰三个（第四态要么经 PocketFilterConfig.Kind 讨论、要么根本不该存在）");
        SimpleAssert.eq(PocketMagnetFilter.Mode.WHITELIST, PocketMagnetFilter.Mode.NONE.next(), "NONE → 白名单");
        SimpleAssert.eq(PocketMagnetFilter.Mode.BLACKLIST, PocketMagnetFilter.Mode.WHITELIST.next(), "白名单 → 黑名单");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, PocketMagnetFilter.Mode.BLACKLIST.next(), "黑名单 → NONE（回环）");
        for (PocketMagnetFilter.Mode mode : all) {
            SimpleAssert.that(mode.next() != mode, mode + " 的下一态不能是它自己（按钮按下去必须真的动）");
        }
        SimpleAssert.eq(null, PocketMagnetFilter.Mode.of("NOPE"), "★不认识的态名 ⇒ null（由读档侧回落 NONE 并计入丢弃）");
        SimpleAssert.eq(null, PocketMagnetFilter.Mode.of(null), "null 态名 ⇒ null，不抛");
        // ---- 循环一整圈不丢名单（★"无限制"是松开判定，不是清空清单）----
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        filter.addEntry(100, 0);
        filter.addEntry(200, 3);
        final List<String> before = filter.entryKeys();
        SimpleAssert.that(filter.cycleMode(), "第 1 次推进（→ 白名单）");
        SimpleAssert.eq(before, filter.entryKeys(), "白名单档条目一字不变");
        SimpleAssert.that(filter.cycleMode(), "第 2 次推进（→ 黑名单）");
        SimpleAssert.eq(before, filter.entryKeys(), "黑名单档条目一字不变");
        SimpleAssert.that(filter.cycleMode(), "第 3 次推进（→ NONE）");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, filter.mode(), "一整圈回到 NONE");
        SimpleAssert.eq(2, filter.size(), "★切到无限制<b>没有</b>清名单（插入序也保持：S7b 的格序靠这个）");
        SimpleAssert.eq(before, filter.entryKeys(), "★回环后条目与顺序逐字相同（不许只数条数不数序）");
        SimpleAssert.that(filter.cycleMode(), "再推进一次回白名单");
        SimpleAssert.that(filter.allows(100, 0) && !filter.allows(999, 7), "★切回白名单后判定立刻照旧生效（数据没被「路过 NONE」洗掉）");
        // ---- 跨存读档那一圈也不丢：NONE 档写出（名单在场 ⇒ 仍占键）→ 读回 → 切回白名单 ----
        final NBTTagCompound root = new NBTTagCompound();
        filter.setMode(PocketMagnetFilter.Mode.NONE);
        filter.writeTo(root);
        SimpleAssert.that(
            root.getCompoundTag(PocketConstants.MAGNET_FILTER)
                .hasKey(PocketConstants.MAGNET_FILTER_LIST, 9),
            "★NONE + 有条目 ⇒ 名单照样落档（模式位缺键 = NONE，条目位必须在）");
        final PocketMagnetFilter back = PocketMagnetFilter.readFrom(root);
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, back.mode(), "读回 = NONE（缺态名的读法）");
        SimpleAssert.eq(before, back.entryKeys(), "★读回后条目与顺序仍在（无限制保留名单跨重启成立）");
        back.setMode(PocketMagnetFilter.Mode.WHITELIST);
        SimpleAssert.that(!back.allows(999, 7), "切回白名单后名单真的还能用");
        // ---- 其余写口都返"真改变"（照 PocketFilterConfig#setAttr 的 :289-300 那一形状）----
        SimpleAssert.eq(Boolean.FALSE, filter.addEntry(100, 0), "重复条目 ⇒ false");
        SimpleAssert.that(filter.removeAt(0), "按格号摘第一条");
        SimpleAssert.eq(Boolean.FALSE, filter.removeAt(9), "越界格号 ⇒ false（不抛）");
        SimpleAssert.that(filter.removeEntry(200, 3), "按身份摘第二条");
        SimpleAssert.eq(Boolean.FALSE, filter.removeEntry(200, 3), "★重复摘 ⇒ false（幂等无副作用）");
        SimpleAssert.eq(Boolean.FALSE, filter.clearEntries(), "空名单再清 ⇒ false");
        // ---- "非默认才占键"三条（同 cap / 位表那条纪律 ⇒ 没配过的档逐字节等于旧档）----
        // ★S7a 补前置：上一段"跨存读档那一圈"结束时态已被显式切回 NONE，而这一段要读的是
        // "态非默认 + 名单已空"的形状 ⇒ 这里显式回到白名单（离线跑暴露：不补这一句时下面两条
        // 读的是整根键被摘掉的空 compound，属测试自己的前置漂移，不是产品形状）。
        SimpleAssert.that(filter.setMode(PocketMagnetFilter.Mode.WHITELIST), "前置：切回白名单（态非默认）");
        final NBTTagCompound cleared = new NBTTagCompound();
        filter.writeTo(cleared);
        final NBTTagCompound clearedDomain = cleared.getCompoundTag(PocketConstants.MAGNET_FILTER);
        SimpleAssert.that(
            clearedDomain.hasKey(PocketConstants.MAGNET_FILTER_MODE, 8),
            "★白名单（非默认态）⇒ 落态位；此时名单已被清空但<b>态</b>仍不是默认的");
        SimpleAssert.that(
            !clearedDomain.hasKey(PocketConstants.MAGNET_FILTER_LIST, 9),
            "★空列表不占键（写了个空 NBTTagList 就是把「没配过」和「配过又清干净」混成一态）");
        final NBTTagCompound blank = new NBTTagCompound();
        new PocketMagnetFilter().writeTo(blank);
        SimpleAssert
            .that(!blank.hasKey(PocketConstants.MAGNET_FILTER, 10), "★NONE + 空 ⇒ 整根键摘掉（默认形状一个字节都不占，R53c 的写侧对偶）");
    }

    /**
     * ★S7a 验收 4：{@code itemId + meta} 键的<b>写出→读回等价</b>；★未知/畸形条目按
     * 「丢弃 + 一次性 WARN」处理 —— 不静默吞、也不抛。另钉与 {@code PocketFilterConfig} 的<b>同形</b>
     * （Kind-free 复用：不给那枚枚举加第四值，但 S7b 可以直接喂现成的 {@code contentKey}）。
     */
    private static void magnetFilterKeyRoundTripAndMalformed() {
        // ---- 与 PocketFilterConfig.itemKey(id, meta, "") 逐字符同形（★同形而不共享 Kind）----
        SimpleAssert.eq(
            PocketFilterConfig.itemKey(1543, 12, ""),
            PocketMagnetFilter.itemKey(1543, 12),
            "★磁力键 = PocketFilterConfig 物品键的「空 NBT 尾段」形状 ⇒ S7b 的拖入腿不需要第三份键式样");
        SimpleAssert.eq(
            "i:1543:12:",
            PocketMagnetFilter.itemKey(1543, 12),
            "前缀 i + 分隔符 : + itemId + meta + 空 NBT 段（写出形状逐字钉住，改形即红）");
        // ---- 往返等价 ----
        final long[] parsed = PocketMagnetFilter.parseEntry(PocketMagnetFilter.itemKey(1543, 12));
        SimpleAssert.that(parsed != null, "自家写出的键必可解回");
        SimpleAssert.eq(1543L, parsed[0], "itemId 往返等价");
        SimpleAssert.eq(12L, parsed[1], "meta 往返等价");
        final long[] negativeMeta = PocketMagnetFilter.parseEntry(PocketMagnetFilter.itemKey(0, -1));
        SimpleAssert.that(negativeMeta != null && negativeMeta[1] == -1L, "负 meta（原版 wildcard 那一族）也要能往返");
        // ---- ★带 NBT 尾段的键：丢掉尾段、保住身份（P-11 不做 NBT 敏感匹配）----
        final long[] withNbt = PocketMagnetFilter.parseEntry("i:1543:12:{Display:{Name:x}}");
        SimpleAssert.that(
            withNbt != null && withNbt[0] == 1543L && withNbt[1] == 12L,
            "★NEI 递来的 contentKey（四段）⇒ 只取身份，NBT 段被丢掉而不是把整条拒了");
        SimpleAssert.that(
            PocketMagnetFilter.parseEntry(PocketMagnetFilter.itemKey(1543, 12)) != null,
            "自家 itemKey 自家 parseEntry 必可解（★不存在第三种键形状：既不加 Kind，也不另立前缀）");
        // ---- 畸形/未知：null，不抛 ----
        for (String junk : new String[] { null, "", "i", "i:", "i:1", "i:abc:1:", "x:1:2:", "1:2:3:", "i:-5:0:" }) {
            SimpleAssert.eq(null, PocketMagnetFilter.parseEntry(junk), "★畸形键必须解不出（返回 null，不抛）：" + junk);
        }
        // ---- 读档侧：畸形条目 = 丢弃 + 计数 + 一次性 WARN（★不静默吞）----
        final NBTTagCompound dirty = new NBTTagCompound();
        final NBTTagCompound domain = new NBTTagCompound();
        final NBTTagList list = new NBTTagList();
        for (String junk : new String[] { "junk", "i:abc:1:", "x:7:7:", "i:-1:0:", "" }) {
            list.appendTag(new NBTTagString(junk));
        }
        list.appendTag(new NBTTagString(PocketMagnetFilter.itemKey(42, 1)));
        domain.setTag(PocketConstants.MAGNET_FILTER_LIST, list);
        domain.setString(PocketConstants.MAGNET_FILTER_MODE, "WHITELISTT");
        dirty.setTag(PocketConstants.MAGNET_FILTER, domain);
        final PocketMagnetFilter recovered = PocketMagnetFilter.readFrom(dirty);
        SimpleAssert.eq(6, recovered.readDropped(), "★五条坏条目 + 一项坏态名 = 六条丢弃读数（不静默吞）");
        SimpleAssert.eq(1, recovered.size(), "★唯一合法的那条落进名单（外来档不该让整枚口袋读不出来）");
        SimpleAssert.that(
            recovered.entryKeys()
                .contains(PocketMagnetFilter.itemKey(42, 1)),
            "合法条目逐字保留");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, recovered.mode(), "★坏态名回落 NONE（「没配过」那一态），不臆造成白/黑");
        // ---- 一次性 WARN 的形状（日志本体只能靠源码腿读）----
        final java.util.List<String> filt = sourceLinesOrNull(R96_MAGNET_FILTER_FILE);
        final java.util.List<String> consts = sourceLinesOrNull(R96_POCKET_CONSTANTS_FILE);
        if (filt == null || consts == null) {
            System.out.println("[NOTE] 读不到名单或常量源码 ⇒ 「一次性 WARN / 键名冻结」【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(1, countCodeLinesIn(filt, "LOG.warn("), "★丢弃必有一条 WARN（配好的名单凭空少一条必须看得见账）");
        SimpleAssert.eq(1, countCodeLinesIn(filt, "droppedWarnedKeys.add("), "一次性闩恰一处（同 PocketFilterConfig 的既存纪律）");
        SimpleAssert.eq(0, countCodeLinesIn(filt, "throw "), "★解析与读档全程不抛（外来档最多丢条目，不该炸掉整枚口袋）");
        SimpleAssert.that(
            countCodeLinesIn(filt, "import net.minecraft.item") == 0 && countCodeLinesIn(filt, "import appeng") == 0
                && countCodeLinesIn(filt, "import thaumcraft") == 0,
            "★纯 JVM 纪律：不 import MC 物品 / AE2 / TC 类型（物品↔键的换算住在驱动里）");
        SimpleAssert.eq(0, countCodeLinesIn(filt, "Kind"), "★Kind-free：本类一个字都不提 PocketFilterConfig.Kind（更不给它加第四值）");
        SimpleAssert.eq(1, countCodeLinesIn(consts, "\"magnetFilter\""), "★根键字面量全仓恰一处（PocketConstants 单源）");
        // ★S7a 修（离线跑暴露：本腿原用 countCodeLinesIn = 剥注释口径数"一经落档即冻结"，而冻结口径
        // 按定义只可能写在注释位 ⇒ 剥注释后结构性恒 0，本腿构造上永不可能满足，属 R57 同族的悬空判据）。
        // 改成逐字面行（含注释）计数：PocketConstants 内"一经落档即冻结"必须 ≥2 处（upgradesOff 一条 +
        // magnetFilter 一条 + 根键预留位注释一条），语义"口径写在档上"不变、且更强（字面量在场被钉死）。
        int freezeMentions = 0;
        for (String line : consts) {
            if (line.contains("一经落档即冻结")) {
                freezeMentions++;
            }
        }
        SimpleAssert.that(freezeMentions >= 2, "键名冻结的口径要写在档上（原行数=" + freezeMentions + "，★含注释位；S13 文档腿引它）");
        // ---- 满档预算的<b>算术</b>（S7b 决定同步载体用；★这里量的是真串长度，不是注释里的期望）----
        final PocketMagnetFilter full = new PocketMagnetFilter();
        for (int i = 0; i < PocketConstants.MAGNET_FILTER_SLOTS; i++) {
            full.addEntry(32000 - i, 32767);
        }
        int blobChars = 0;
        for (String key : full.entryKeys()) {
            blobChars += key.length() + 1;
        }
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, full.size(), "满档恰 72 条");
        SimpleAssert.that(
            blobChars <= 1800,
            "★72 条<b>最宽</b>身份键（5+5 位）实测串长 = " + blobChars
                + " B ≤ 1800 B ⇒ 距 StringSyncValue 的"
                + " 32693 字节墙（Short.MAX_VALUE-74）有 ≥18 倍余量 ⇒ 不撞墙、不需要 GHOST_BLOB_MAX_CHARS 那条预算");
    }

    /**
     * ★S7a 验收 6（调用方在场）+ 验收 5（守恒 225 零改动）：从宿主 tick 链到 {@code PocketMagnetFilter}
     * 判定的<b>静态可达链逐跳点名</b>，并反向钉"名单条目不是真实槽"。
     */
    private static void magnetFilterCallChainAndNoRealSlot() {
        final java.util.List<String> host = sourceLinesOrNull(R96_POCKET_ITEM_FILE);
        final java.util.List<String> mag = sourceLinesOrNull(R96_MAGNET_FILES[0]);
        final java.util.List<String> filt = sourceLinesOrNull(R96_MAGNET_FILTER_FILE);
        final java.util.List<String> write = sourceLinesOrNull(R96_SERVER_HANDLER_FILE);
        if (host == null || mag == null || filt == null || write == null) {
            System.out.println("[NOTE] 读不到宿主/驱动/名单/写口源码 ⇒ 「静态可达链逐跳」【未验】（★不是通过）");
            return;
        }
        // ---- 跳 1：宿主 vanilla tick 链（S6 已钉，这里只复述"链头还在"）----
        SimpleAssert.eq(1, countCodeLinesIn(host, "PocketMagnetDriver.onItemTick("), "★跳 1：宿主调用点恰一处");
        // ---- 跳 2：驱动签名 + 读名单 ----
        final int tick = methodStart(
            mag,
            "public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {");
        final int tickEnd = methodEnd(mag, tick);
        final int read = firstCodeLineWith(mag, tick, tickEnd, "PocketMagnetFilter.readFrom(stack.getTagCompound())");
        SimpleAssert.that(read >= 0, "★跳 2：驱动从<b>载体栈根 NBT</b>读名单（不是从别处复制一份真相）");
        // ---- 跳 3：建上下文 ----
        final int gate = firstCodeLineWith(mag, tick, tickEnd, ".newScanGate()");
        SimpleAssert.that(gate > read, "★跳 3：读完立刻建上下文（同一行也算：顺序按读数判）");
        // ---- 跳 4：每实体问一次 ----
        final int allows = firstCodeLineWith(mag, tick, tickEnd, "gate.allows(");
        SimpleAssert.that(allows > gate, "★跳 4：上下文真被问");
        // ---- 跳 5：ScanGate → 三态判据本体 ----
        final int gateMethod = methodStart(filt, "public static final class ScanGate {");
        SimpleAssert.that(gateMethod >= 0, "跳 5：ScanGate 本体可定位（改名即红）");
        SimpleAssert.eq(1, countCodeLinesIn(filt, "private static boolean allowsMode("), "★三态判据本体恰一份（不留第二份读法）");
        SimpleAssert
            .eq(2, countCodeLinesIn(filt, "allowsMode(mode, itemId, meta,"), "两处调用（直问口 + 上下文口）都汇到那一本体 ⇒ 执法与 UI 预览不会分叉");
        SimpleAssert.that(
            countCodeLinesIn(filt, "case WHITELIST:") == 1 && countCodeLinesIn(filt, "case BLACKLIST:") == 1
                && countCodeLinesIn(filt, "default:") >= 1,
            "★三态在判据本体里各有其位（NONE 走 default 恒放行 = 那条读法）");
        // ---- 跳 6：写口（配置面归 S7b，但执行体必须已在场且被同一根键收口）----
        for (String mouth : new String[] { "boolean performMagnetModeCycle() {",
            "boolean performMagnetEntryAdd(String key) {", "boolean performMagnetEntryRemove(String key) {",
            "boolean performMagnetClearEntries() {" }) {
            SimpleAssert.eq(1, countCodeLinesIn(write, mouth), "写口在位：" + mouth);
        }
        SimpleAssert.eq(1, countCodeLinesIn(write, "PocketMagnetFilter.readFrom("), "★写口读现态恰一处（第二处就是第二份真相）");
        SimpleAssert.eq(1, countCodeLinesIn(write, "filter.writeTo(root)"), "★写口落档恰一处（与驱动读的那根键同源）");
        SimpleAssert.eq(0, countCodeLinesIn(write, "new ItemSlot"), "★本片零 UI：不造格件、不接 C2S（72 格与拖入全归 S7b）");
        // ---- 验收 5 的反向读数：名单格数不是真实槽（守恒 225 与本常量无关）----
        final java.util.List<String> slots = sourceLinesOrNull(R96_POCKET_SLOTS_FILE);
        final java.util.List<String> inventory = sourceLinesOrNull(R96_POCKET_INVENTORY_FILE);
        if (slots != null && inventory != null) {
            SimpleAssert.eq(0, countCodeLinesIn(slots, "MAGNET_FILTER"), "★PocketSlots 一个字都不提名单格数");
            SimpleAssert.eq(0, countCodeLinesIn(inventory, "MAGNET_FILTER"), "★PocketInventory 同样不参与名单（守恒 225 零改动）");
        } else {
            System.out.println("[NOTE] 读不到 PocketSlots/PocketInventory ⇒ 「名单不占真实槽」【未验】（★不是通过）");
        }
        // ---- 同形口径：12 行 × 6 列 = 72 = 源质显示格数（刻意不引 ESSENCE_DISPLAY_GRID，见常量注释）----
        SimpleAssert.eq(72, PocketConstants.MAGNET_FILTER_SLOTS, "★与源质格同形（12×6=72）；S7b 反转排布只改磁力那两个常量，不动源质格");
        SimpleAssert.eq(
            PocketConstants.MAGNET_FILTER_ROWS * PocketConstants.MAGNET_FILTER_COLUMNS,
            PocketConstants.MAGNET_FILTER_SLOTS,
            "格数 = 行 × 列的派生式（不留裸 72）");
    }

    // ================================================================== ★R96 S7b（TP-S7b）磁力名单的配置面五条
    //
    // ★分工与 S7a 划清：数据层（三态判定、条目集合、键往返）已由 S7a 那五条钉死，本片只补
    // 「UI 这一侧到底接没接到执法」的四件事 + pending 归零：
    // ① 72 格名单格件是 phantom（显示侧不进 Container ⇒ 守恒 225 零冲突）；
    // ② NEI 拖入「不吃不放、只记录」；③ 游标持物点格★不清游标（与源质那条腿<b>相反</b>，是有意的差别）；
    // ④ 三态循环 + 吸取目标两档（★「无限制保留名单但不生效」在两处可见）；⑥ 磁力段的 pending 消失。
    // ★两条★突变自证（判据 1 / 判据 2）的实测输出行在交付报告里；本段的形状保证「摘掉必红」：
    // 每一判都落在方法体区间或真对象上，★没有一条是只读注释的。
    // ★一次读齐五个源文件，任一读不到 ⇒ 相关用例整条按【未验】早退（不给假绿，同 S2 那条口径）。

    /** ★R96 S7b 新落地的名单格件（72 格的 phantom 单件）。 */
    private static final String R96_MAGNET_GHOST_CELL_FILE = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoMagnetGhostCell.java";

    /**
     * ★★R96 S7b 验收 1：UI 写口真接到执法 —— 从「玩家点那一格」到「{@code PocketMagnetDriver} 换判定」
     * 的<b>静态可达链逐跳点名</b>（★每跳按方法体区间判，不接受"这符号在文件里出现过"，同 S2 那条纪律）。
     * <p>
     * 三条腿各自闭合，缺任一跳玩家点到的就是一块画出来的死控件（R57/C3 那一族"全绿但什么都没发生"）：
     * <ul>
     * <li><b>带载荷的录入腿</b>：格件两条手势 → {@code requestMagnetEntryAdd} → {@code SYNC_MAGNET_REQUEST}
     * （C2S）→ {@code receiveMagnetRequest} → {@code onServerMagnetRequest} → {@code performMagnetEntryAdd}
     * → {@code commitMagnetFilter} → {@code writeTo(root)}；</li>
     * <li><b>四条无载荷码腿</b>：三枚按钮 + 右键摘格 → {@code sendAction} → {@code onServerAction} 的 case
     * → handler 的 {@code performMagnet*}；</li>
     * <li><b>读数回到格件的闭环</b>：{@code invalidateMagnetSnapshot} → {@code composeMagnetBlob} 重算
     * → {@code applyMagnetBlob} → {@code applyMagnetCells}（★漏掉这一圈 = 名单写了档但盘面永远念旧的）。</li>
     * </ul>
     * ★阳性对照（本片第一次突变自证 = 摘掉跳⑥ 的 {@code commitMagnetFilter(filter)}）：⑥ 与 ⑦ 两行同红。
     */
    private static void magnetConfigUiReachesEnforcement() {
        final java.util.List<String> cell = sourceLinesOrNull(R96_MAGNET_GHOST_CELL_FILE);
        final java.util.List<String> conf = sourceLinesOrNull(R96_CONFIG_PANEL_FILE);
        final java.util.List<String> panel = sourceLinesOrNull(R96_POCKET_PANEL_FILE);
        final java.util.List<String> sheet = sourceLinesOrNull(R96_SERVER_HANDLER_FILE);
        final java.util.List<String> driver = sourceLinesOrNull(R96_MAGNET_FILES[0]);
        if (cell == null || conf == null || panel == null || sheet == null || driver == null) {
            System.out.println("[NOTE] 读不到格件/次级面板/主面板/写口/驱动源码 ⇒ ★S7b 的可达链【未验】（★不是通过）");
            return;
        }
        // ---- 跳①：格件的两条录入腿都真的把键交给面板（★断链 = 后面六跳再直也是死树）----
        final int press = methodStart(cell, "public Result onMousePressed(int mouseButton) {");
        SimpleAssert.that(press >= 0, "★跳①：必须定位格件覆写的 onMousePressed（改名/换成 lambda 委托 ⇒ 本行红）");
        final int pressEnd = methodEnd(cell, press);
        SimpleAssert.that(
            regionContainsCode(cell, press, pressEnd, "applyCursorPress(")
                && regionContainsCode(cell, press, pressEnd, "owner.requestMagnetEntryAdd(key);"),
            "★跳①a：游标持物点格真的走记录腿并交给面板（★判据序列只有一份，手势入口不重写第二份）");
        SimpleAssert.that(
            regionContainsCode(cell, press, pressEnd, "owner.requestMagnetEntryRemoveAt(cellIndex);"),
            "跳①b：右键摘的是<b>本格格号</b>（★键由服务端按插入序自取，客户端一个字的内容都不抄上去）");
        final int drag = methodStart(cell, "public boolean handleDragAndDrop(ItemStack draggedStack, int button) {");
        SimpleAssert.that(drag >= 0, "★跳①：必须定位 NEI 拖入口（RecipeViewerGhostIngredientSlot 那条支）");
        final int dragEnd = methodEnd(cell, drag);
        SimpleAssert.that(
            regionContainsCode(cell, drag, dragEnd, "applyDrop(")
                && regionContainsCode(cell, drag, dragEnd, "owner.requestMagnetEntryAdd(key);"),
            "★跳①：NEI 拖入与游标点格共用同一条 apply 序列 + 同一个出口");
        SimpleAssert.that(
            regionContainsCode(cell, drag, dragEnd, "return result.accepted();"),
            "★跳①：返回值由 DragResult 说（★不许「成交与否靠返回值猜」——那正是源质那一支的一次机会坑）");
        SimpleAssert.eq(
            2,
            countCodeLinesIn(cell, "owner.requestMagnetEntryAdd(key);"),
            "两条手势汇到同一个出口恰 2 处（3 = 长出第三条录入腿，1 = 有一条手势根本没接线）");
        // ---- 跳①c：装配侧真的把格件画出来并登记（写了类没人 child = R57 同族）----
        final int grid = methodStart(
            conf,
            "private static IWidget magnetGrid(NekoPocketPanel ui, PocketUpgradeType type) {");
        SimpleAssert.that(grid >= 0, "★定位 magnetGrid（72 格的装配点；★R101.3 去框后签名收成 ui + type）");
        final int gridEnd = methodEnd(conf, grid);
        SimpleAssert.that(
            regionContainsCode(conf, grid, gridEnd, "index < MAGNET_COLUMNS * MAGNET_ROWS"),
            "★格数由行列常数派生（★不是裸 72，也不是「名单有几条就画几格」——那会让 widget 树随数据伸缩）");
        SimpleAssert
            .that(regionContainsCode(conf, grid, gridEnd, "grid.child(magnetCell(ui, index));"), "★72 格真的被 child 进盘面");
        final int cellBuild = methodStart(conf, "private static IWidget magnetCell(NekoPocketPanel ui, int index) {");
        final int cellBuildEnd = methodEnd(conf, cellBuild);
        SimpleAssert.that(
            regionContainsCode(conf, cellBuild, cellBuildEnd, "new NekoMagnetGhostCell()"),
            "★每格用的是本片那个 phantom 格件（★不是 ItemSlot、★不是 NekoFilterSlot 本体）");
        SimpleAssert.that(
            regionContainsCode(conf, cellBuild, cellBuildEnd, "ui.trackMagnetCell(index, cell)"),
            "★格件登记进面板登记表（服务端推来的名单才能原位刷这一格）");
        // ---- 跳①d（★R101 收口改写）：逐条描述退场 = 格件装配区零拒收键、tooltip 只剩物品显示名 ----
        // （旧判据"四条拒收支各有说法恰一次"随任务拍板作废：tooltip 收到只剩物品显示名，REFUSE 键族
        // 与格件 DragResult 的 refusalKey 一起物理归零——留一半就是"键还在但没人读"的第二份僵尸。）
        SimpleAssert
            .eq(0, countRegionCode(conf, cellBuild, cellBuildEnd, "REFUSE_"), "★格件装配区零拒收键（R101 收口：拒收说明不再进格件 tooltip）");
        SimpleAssert.eq(0, countCodeLinesIn(cell, "REFUSE_"), "★格件类源码零拒收键（DragResult 只报成没成）");
        SimpleAssert.that(
            regionContainsCode(conf, cellBuild, cellBuildEnd, "entryTitleOf(key)"),
            "★格件 tooltip 仍念物品显示名（收口 ≠ 无读数）");
        // ---- 跳②：面板那侧的出口是发请求，★不是本地写档 ----
        final int add = methodStart(panel, "boolean requestMagnetEntryAdd(String key) {");
        SimpleAssert.that(add >= 0, "★定位 requestMagnetEntryAdd");
        final int addEnd = methodEnd(panel, add);
        final int packLine = firstCodeLineWith(panel, add, addEnd, "final String request = magnetAddRequest(key);");
        final int sendLine = firstCodeLineWith(
            panel,
            add,
            addEnd,
            "findSyncHandler(SYNC_MAGNET_REQUEST, StringSyncValue.class)");
        final int setLine = firstCodeLineWith(panel, add, addEnd, ".setValue(request);");
        SimpleAssert.that(
            packLine >= 0 && sendLine > packLine && setLine > sendLine,
            "★跳②：拼请求 → 找同步口 → setValue，判序如此（★请求文法的拼装与解读共用同一条式子）");
        SimpleAssert.that(
            firstCodeLineWith(panel, add, addEnd, "if (syncManager.isClient()) {") < sendLine,
            "★跳②：只有客户端那一侧才发（服务端分支直调 handler，★不在服务端再绕一次网络）");
        SimpleAssert.eq(0, countRegionCode(panel, add, addEnd, "writeTo("), "★★客户端零写档（这里若长出写腿 ⇒ 双端各写一份）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, add, addEnd, "setCursorItem("),
            "★★★游标腿正向对照：录入这条链一个字都不动游标（源质入槽那条相反，见 magnet_drag 那条用例）");
        // ---- 跳③：通道注册（allowC2S + 单枚 StringSyncValue，★不嵌 base64 NBT）----
        final int reg = methodStart(panel, "private void registerSyncValues() {");
        final int regEnd = methodEnd(panel, reg);
        SimpleAssert.that(
            regionContainsCode(panel, reg, regEnd, "this::receiveMagnetRequest).allowC2S()"),
            "★跳③：请求通道带 allowC2S（不带 = 玩家点了永远到不了服务端）");
        SimpleAssert.that(
            regionContainsCode(
                panel,
                reg,
                regEnd,
                "new StringSyncValue(this::composeMagnetBlob, this::applyMagnetBlob)"),
            "★跳③：名单载体是<b>一枚</b> StringSyncValue（S7a 预算：满档 ≤1800 B ≪ 32693 B 墙）");
        SimpleAssert.eq(1, countRegionCode(panel, reg, regEnd, "SYNC_MAGNET,"), "★名单轨的同步键在注册点恰一次（另一根是请求轨 ⇒ 两枚封顶）");
        SimpleAssert.eq(0, countRegionCode(panel, reg, regEnd, "Base64"), "★不嵌 base64 NBT（硬约束逐字复钉）");
        // ---- 跳④：C2S 落到服务端，守卫在前 ----
        final int recv = methodStart(panel, "private void receiveMagnetRequest(String request) {");
        SimpleAssert.that(recv >= 0, "★定位 receiveMagnetRequest（allowC2S 的 setter 双端都被调 ⇒ 必须自守）");
        final int recvEnd = methodEnd(panel, recv);
        SimpleAssert.that(
            firstCodeLineWith(panel, recv, recvEnd, "if (syncManager.isClient()) {") < firstCodeLineWith(
                panel,
                recv,
                recvEnd,
                "ServerTaskScheduler.trySchedulePlayerRequest(sender, () -> server.onServerMagnetRequest(request));"),
            "★跳④：客户端早退排在投递之前（★同 R85 N1 那条 ghost 同形纪律）");
        // ---- 跳⑤：服务端解请求，防伪守卫在写腿之前 ----
        final int req = methodStart(sheet, "void onServerMagnetRequest(String request) {");
        SimpleAssert.that(req >= 0, "★定位 onServerMagnetRequest");
        final int reqEnd = methodEnd(sheet, req);
        final int guard = firstCodeLineWith(sheet, req, reqEnd, "serverGuardOk()");
        final int parse = firstCodeLineWith(sheet, req, reqEnd, "NekoPocketPanel.magnetAddKeyOf(request)");
        final int mouth = firstCodeLineWith(sheet, req, reqEnd, "performMagnetEntryAdd(key);");
        SimpleAssert
            .that(guard >= 0 && parse > guard && mouth > parse, "★跳⑤：守卫 → 解键 → 写腿（★反过来就是「先写给完再想写给谁」）；解不出只回一条说法、★不写档");
        SimpleAssert.that(
            regionContainsCode(sheet, req, reqEnd, "view.report(MAGNET_RECEIPT_UNPARSED, 0);"),
            "跳⑤：畸形包有说法（不静默丢弃）");
        // ---- 跳⑥：写口只在真改变时落档（★本片第一次突变的摘除点）----
        final int perfAdd = methodStart(sheet, "boolean performMagnetEntryAdd(String key) {");
        final int perfAddEnd = methodEnd(sheet, perfAdd);
        final int change = firstCodeLineWith(sheet, perfAdd, perfAddEnd, "filter.addEntryKey(key)");
        final int commit = firstCodeLineWith(sheet, perfAdd, perfAddEnd, "commitMagnetFilter(filter);");
        SimpleAssert.that(
            perfAdd >= 0 && change >= 0 && commit > change,
            "★★跳⑥：addEntryKey 返回真才落档（★写口返「本次是否真改变」那条 S7a 契约在本片被消费；" + "摘掉这一行 = 名单永远不进 NBT ⇒ 本行与跳⑦ 同红）");
        SimpleAssert.that(
            regionContainsCode(sheet, perfAdd, perfAddEnd, "view.report(magnetAddRefusalKey(filter, key), 0);"),
            "跳⑥：三种「加不进去」各有各的回执（重复 ≠ 已满 ≠ 键不认识）");
        // ---- 跳⑦：落档 + 让快照失效 + 置脏 ----
        final int commitBody = methodStart(sheet, "private void commitMagnetFilter(PocketMagnetFilter filter) {");
        SimpleAssert.that(commitBody >= 0, "★定位 commitMagnetFilter（名单唯一的落档后段）");
        final int commitEnd = methodEnd(sheet, commitBody);
        final int write = firstCodeLineWith(sheet, commitBody, commitEnd, "filter.writeTo(root);");
        final int invalid = firstCodeLineWith(sheet, commitBody, commitEnd, "view.magnetChanged();");
        final int dirty = firstCodeLineWith(sheet, commitBody, commitEnd, "markDirty();");
        SimpleAssert.that(
            write >= 0 && invalid > write && dirty > invalid,
            "★跳⑦：writeTo → 快照失效 → markDirty 三件事齐备且判序如此" + "（★漏中间那一件 = 服务端写了档但客户端盘面永远念旧名单 = 本片验收 1 要防的「画了控件没接线」）");
        SimpleAssert.eq(1, countCodeLinesIn(sheet, "filter.writeTo(root);"), "全 handler 落档恰一处（第二处 = 第二份真相）");
        SimpleAssert.eq(1, countCodeLinesIn(sheet, "view.magnetChanged();"), "作废快照恰一处（就在落档之后）");
        // ---- 跳⑧：读数回到格件（同步 getter 重算 → 客户端镜像 → 原位刷格）----
        final int compose = methodStart(panel, "private String composeMagnetBlob() {");
        final int composeEnd = methodEnd(panel, compose);
        SimpleAssert.that(
            regionContainsCode(panel, compose, composeEnd, "serverMagnetBlob == null"),
            "★跳⑧：失效判据（null 串）真的被 getter 读到，否则作废了也没重算");
        SimpleAssert.that(regionContainsCode(panel, compose, composeEnd, "encodeMagnetBlob("), "★跳⑧：重算走那条单源编码器");
        final int apply = methodStart(panel, "private void applyMagnetBlob(String blob) {");
        final int applyEnd = methodEnd(panel, apply);
        SimpleAssert.that(
            regionContainsCode(panel, apply, applyEnd, "applyMagnetCells();"),
            "★跳⑧：客户端收到新串后<b>原位</b>刷 72 格（★不重建 widget）");
        final int cells = methodStart(panel, "void applyMagnetCells() {");
        SimpleAssert.that(
            methodStart(panel, "void applyMagnetCells() {") >= 0 && regionContainsCode(
                panel,
                cells,
                methodEnd(panel, cells),
                "widget.setEntryKey(clientMagnetKeys[index]);"),
            "★跳⑧末：格件的内容层取的是镜像里那一格（★客户端不排序）");
        // ---- 跳⑨：执法腿自己（★与 S7a 同一根 NBT 键，配置面写的就是驱动读的那一份）----
        final int tick = methodStart(
            driver,
            "public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {");
        SimpleAssert.that(
            regionContainsCode(
                driver,
                tick,
                methodEnd(driver, tick),
                "PocketMagnetFilter.readFrom(stack.getTagCompound())"),
            "★跳⑨：驱动读的仍是载体栈根层那一份名单");
        final java.util.List<String> filt = sourceLinesOrNull(R96_MAGNET_FILTER_FILE);
        if (filt == null) {
            System.out.println("[NOTE] 读不到 PocketMagnetFilter.java ⇒ 「写口与执法同根键」【未验】（★不是通过）");
        } else {
            SimpleAssert.that(
                countCodeLinesIn(filt, "PocketConstants.MAGNET_FILTER") >= 2,
                "★读写两侧都走同一枚根键常量（★字符串抄两遍 = 改一处就静默失联）");
        }
        // ---- 反向钉：格件本体不碰 Container、不碰真实槽、不自己写档 ----
        for (final String forbidden : new String[] { "ItemSlot", "PhantomItemSlotSH", "NekoFilterSlot",
            "SlotGroupWidget", "setCursorItem", "writeTo(", "stackSize =", "setItemDamage(" }) {
            SimpleAssert
                .eq(0, countCodeLinesIn(cell, forbidden), "★格件里不得出现 " + forbidden + "（守恒 225 / 不吃栈 / 不清游标三条硬约束的结构面）");
        }
        SimpleAssert.that(
            regionContainsCode(cell, 0, cell.size(), "extends ButtonWidget<NekoMagnetGhostCell>")
                || regionContainsCode(cell, 0, cell.size(), "ButtonWidget<NekoMagnetGhostCell>"),
            "★格件照的是源质那一支的形状（ButtonWidget + RecipeViewerGhostIngredientSlot ⇒ 显示侧不进 Container）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(cell, "RecipeViewerGhostIngredientSlot<ItemStack>"),
            "NEI 分发认的是那个接口（★零注册：库侧按 hover + instanceof 派发）");
        // ---- 四条无载荷码腿逐条点名（码位 + case + 执行体，★缺 case = R57 同族）----
        // ★TP-S7c 合并改口：S7b 原写"接续 13…16"，master 侧 S9b 已把 13 判给 ACTION_UPGRADE_MODE
        // （两侧各自都对，合成即撞码 = 同一 case 标签编译不过）。让位的是未验证未交付的磁力四腿 ⇒
        // 整族平移为 14…17；"不许平移"钉的是<b>合并后</b>这版码表不许再被单方面挪动（13 归模式码，
        // 由 S9b 的用例 mage_config_panel_mode_codec_and_commit_leg 钉着）。
        final int dispatch = methodStart(panel, "private void onServerAction(int packed) {");
        final int dispatchEnd = methodEnd(panel, dispatch);
        final String[][] legs = {
            { "ACTION_MAGNET_MODE_CYCLE = 14;", "requestMagnetModeCycle()", "case ACTION_MAGNET_MODE_CYCLE:",
                "server.performMagnetModeCycle();" },
            { "ACTION_MAGNET_TARGET_CYCLE = 15;", "requestMagnetTargetCycle()", "case ACTION_MAGNET_TARGET_CYCLE:",
                "server.performMagnetTargetCycle();" },
            { "ACTION_MAGNET_CLEAR = 16;", "requestMagnetClear()", "case ACTION_MAGNET_CLEAR:",
                "server.performMagnetClearEntries();" },
            { "ACTION_MAGNET_REMOVE_AT = 17;", "requestMagnetEntryRemoveAt(", "case ACTION_MAGNET_REMOVE_AT:",
                "server.performMagnetEntryRemoveAt(arg);" } };
        for (final String[] leg : legs) {
            SimpleAssert.eq(1, countCodeLinesIn(panel, leg[0]), "码位常量恰一处且不许平移：" + leg[0]);
            final int sender = methodStart(
                panel,
                "boolean " + leg[1].replace("(", "")
                    .trim() + " {");
            SimpleAssert.that(
                sender >= 0 || regionContainsCode(panel, 0, panel.size(), "boolean " + leg[1]),
                "★客户端出口在位：" + leg[1]);
            final int caseLine = firstCodeLineWith(panel, dispatch, dispatchEnd, leg[2]);
            final int callLine = firstCodeLineWith(panel, caseLine, dispatchEnd, leg[3]);
            SimpleAssert.that(
                caseLine >= 0 && callLine > caseLine,
                "★跳④（码腿）：case 在场且真的落到 handler 的执行体（读到 case=" + caseLine
                    + " 调用="
                    + callLine
                    + "）⇒ 缺这一跳玩家按到的就是一枚会响但什么都不做的按钮");
        }
        SimpleAssert.that(regionContainsCode(panel, dispatch, dispatchEnd, "default:"), "分发仍有 default（未知码不吞动作）");
    }

    /**
     * ★★R96 S7b 验收 2：拖入「不吃不放、只记录」+ 游标持物点格「不清游标」。
     * <p>
     * ★这一条是<b>真对象</b>跑的，不是文本门：拿真 {@code ItemStack} 进 {@code applyDrop} /
     * {@code applyCursorPress}（★就是生产那两条静态序列），出来逐字段核 {@code stackSize} 与 {@code meta}，
     * 并让 sink 真调 {@code PocketMagnetFilter#addEntryKey} ⇒ 同一条 JVM 里同时看到
     * 「原件一件没少」与「名单落了档 + 执法判定翻转」两件事。
     * <p>
     * ★中间那一跳（网络）不由本条负责，由 {@code magnet_config_ui_reaches_enforcement} 的源码腿负责 ⇒
     * 两条用例合起来才是完整的可达链，★任何一条被摘掉本条都不会变成假绿。
     * <p>
     * ★阳性对照（本片第二次突变自证）：把 {@code applyDrop} 里那条"只记录"改成源质那一支的
     * {@code carried.stackSize = 0} ⇒ 本条第一行红（实测输出在交付报告）。
     */
    /**
     * ★只在测试侧用的 JVM 补偿（★不是放宽断言、也不是生产代码的一部分）：本 JVM 没跑 Forge 的注册流程 ⇒
     * 真栈经 {@code identityKeyOf} 只能算出带非法 id 的键，而 {@code PocketMagnetFilter#addEntryKey}
     * <b>按契约</b>拒收它（这一拒本身正是 {@code magnet_filter_key_round_trip_and_malformed} 钉的行为）。
     * 为了让「名单落档 + 执法判定翻转」那两行仍然走<b>真的</b>名单判据，这里把那颗非法 id 顶成一枚固定
     * 合法样本：<b>键的式子、段数、meta、判定本体一字不动</b>；被顶掉的那一跳在上一条注释里点名属实机项。
     */
    private static String legalizeForJvmRegistry(String key, int legalId, int meta) {
        return PocketMagnetFilter.parseEntry(key) == null ? PocketMagnetFilter.itemKey(legalId, meta) : key;
    }

    private static void magnetDragRecordsWithoutConsuming() {
        // ★★本 JVM 的注册表限制（实测读数见下面那行 NOTE，逐字登记进交付报告的实机项）：
        // 没跑 Forge 注册流程 ⇒ {@code Item.getIdFromItem} 对桩件物品给 -1、对 vanilla 物品给 0 而
        // {@code ItemStack#getItem()} 又读成 null ⇒ <b>任何</b>真栈经 {@code identityKeyOf} 都只能算出
        // {@code i:-1:3:} 这种「形状对、身份非法」的键。所以：
        // · 「原件件数 / meta 不被写」「四条拒收支」「键式子单源」这三条 —— 用<b>真栈真对象</b>跑，★一字不打折；
        // · 「名单落档 + 执法判定翻转」那两行 —— 用同一条 {@code itemKey} 式子的<b>合法样本</b>跑，
        // 唯一被顶掉的是那颗非法 id（★不改式子、不改判定、★不放宽任何断言）；
        // 真栈 → 合法 id 那一跳本身属【实机项】，不在这里假装证过。
        final int meta = 3;
        final int legalId = Item.getIdFromItem(FakePlainItem.INSTANCE);
        final ItemStack carried = new ItemStack(FakePlainItem.INSTANCE, 37, meta);
        final int stackId = Item.getIdFromItem(carried.getItem());
        System.out.println(
            "[NOTE] 本 JVM 注册表读数：Item.getIdFromItem(栈内物品) = " + stackId
                + "（★非法 ⇒ 落档那两行改走同一条键式子的合法样本 "
                + legalId
                + "；真栈→合法 id 那一跳属【实机项】）");
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        filter.setMode(PocketMagnetFilter.Mode.WHITELIST);
        final java.util.List<String> sent = new java.util.ArrayList<>();
        final NekoMagnetGhostCell.RecordSink sink = new NekoMagnetGhostCell.RecordSink() {

            @Override
            public void recordEntry(String key) {
                sent.add(key);
                filter.addEntryKey(legalizeForJvmRegistry(key, legalId, meta));
            }
        };
        final String key = NekoMagnetGhostCell.identityKeyOf(carried);
        SimpleAssert.that(!key.isEmpty(), "★前提：栈里那件的身份键形状解得出来（读到 " + key + "）⇒ 否则下面全是空转");
        SimpleAssert.eq(
            PocketMagnetFilter.itemKey(stackId, meta),
            key,
            "★★键就是 PocketMagnetFilter.itemKey 那一条式子的产物（★装配侧与判定侧共读一份式子）");
        SimpleAssert.that(!filter.allows(legalId, meta), "★前提：白名单里还没有它 ⇒ 判定这一腿有东西可翻转（防恒绿）");
        // ---- ① NEI 拖入：★件数一件都不动，名单落档 ----
        final NekoMagnetGhostCell.DragResult dragged = NekoMagnetGhostCell
            .applyDrop(carried, 0, true, filter.size(), sink);
        SimpleAssert.that(dragged.accepted(), "★拖入成交（左键 + 可编辑 + 手里有东西 + 没满）");
        SimpleAssert.eq(1, sent.size(), "★那条键交给服务端写口恰一次");
        SimpleAssert.eq(key, sent.get(0), "★交的是身份键本身（同 PocketMagnetFilter.itemKey 那枚式子）");
        SimpleAssert.eq(37, carried.stackSize, "★★★原件件数一件没少（源质那一支在这里写 stackSize = 0，磁力的语义是「只记录」）");
        SimpleAssert.eq(meta, carried.getItemDamage(), "★meta 也没被动过");
        SimpleAssert.eq(1, filter.size(), "★名单真的落了那一条（同一条 JVM 里读得到）");
        SimpleAssert.that(filter.allows(legalId, meta), "★★落档后执法判定翻转（白名单内 ⇒ 放行）⇒ 配置面到执法不是装饰");
        SimpleAssert.eq(
            Boolean.FALSE,
            filter.addEntryKey(legalizeForJvmRegistry(key, legalId, meta)),
            "★同一件第二次登记幂等失败（判重在服务端，★客户端不判）");
        SimpleAssert.eq(1, filter.size(), "重复请求不会把名单撑长");
        SimpleAssert.eq(37, carried.stackSize, "★★重复那一圈之后件数仍然一件没少");
        // ---- ② 游标持物点格：同一条序列，★也不清游标 ----
        final NekoMagnetGhostCell.DragResult cursorPress = NekoMagnetGhostCell
            .applyCursorPress(carried, true, filter.size(), sink);
        SimpleAssert.that(cursorPress.accepted(), "★游标持物点格成交");
        SimpleAssert.eq(37, carried.stackSize, "★★★游标那件溶不掉（与源质入槽<b>相反</b>，这条是有意差别：★玩家拿着样本可以逐个点过去）");
        SimpleAssert.eq(2, sent.size(), "两条手势共用同一个出口（读到 " + sent.size() + " 次投递）");
        SimpleAssert.that(NekoMagnetGhostCell.consumesDraggedStack() == false, "★拖入永远不构成「吃掉这一件」（本方法是这条语义的可见面）");
        // ---- ③ 四条拒收支：★R101 收口 = 静默拒收（不给说法），且★都不写任何东西 ----
        sent.clear();
        final NekoMagnetGhostCell.DragResult wrongButton = NekoMagnetGhostCell.applyDrop(carried, 1, true, 0, sink);
        SimpleAssert.that(!wrongButton.accepted(), "拒收①：非左键 ⇒ 不成交");
        SimpleAssert.that(!wrongButton.accepted() && sent.isEmpty(), "★拒收支一个字节都不投（★不是投出去再让服务端拒）");
        SimpleAssert.eq(37, carried.stackSize, "★拒收也不动原件");
        final NekoMagnetGhostCell.DragResult locked = NekoMagnetGhostCell.applyDrop(carried, 0, false, 0, sink);
        SimpleAssert.that(!locked.accepted() && sent.isEmpty(), "拒收②：本栏不可编辑（未固化）⇒ 不成交且不投递");
        final NekoMagnetGhostCell.DragResult full = NekoMagnetGhostCell
            .applyDrop(carried, 0, true, PocketConstants.MAGNET_FILTER_SLOTS, sink);
        SimpleAssert.that(!full.accepted() && sent.isEmpty(), "拒收③：名单已满 ⇒ 不成交（★客户端先挡，不发那条注定被拒的请求）");
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, full.capacity, "★满格的读数是那 72 格预算（不是裸字面量）");
        final NekoMagnetGhostCell.DragResult nothing = NekoMagnetGhostCell.applyDrop(null, 0, true, 0, sink);
        SimpleAssert.that(!nothing.accepted() && sent.isEmpty(), "拒收④a：手里空的 ⇒ 不成交（★外来入参也不炸）");
        final ItemStack zero = new ItemStack(FakePlainItem.INSTANCE, 0, meta);
        final NekoMagnetGhostCell.DragResult nothing2 = NekoMagnetGhostCell.applyDrop(zero, 0, true, 0, sink);
        SimpleAssert.that(!nothing2.accepted(), "拒收④b：件数为 0 的那件不算「手里的东西」");
        SimpleAssert.eq(0, zero.stackSize, "★连 0 都不被改写（★没有任何一支写回件数）");
        // ---- ④ 键 → 物品的换算只服务图标，★判定腿不碰注册表 ----
        SimpleAssert.eq(stackId, NekoMagnetGhostCell.itemIdOf(key), "身份键的 itemId 段读回的就是那颗注册表读数（★本 JVM 非法 ⇒ 上面已登记为实机项）");
        // ★TP-S7c 首跑改口（S7b 未验证提交的自带缺陷，与本片合并无关：参与的三个文件都不在冲突面上）：
        // 本 JVM 那颗 id = −1 ⇒ parseEntry 按生产口径拒解负 id（外来档防线，PocketMagnetFilter 的
        // isLegalIdentity），metaOf("i:-1:3:") 读到 0 是实现的<b>正确行为</b>、旧断言拿它要 3 是把
        // 「非法键」误当「可回读键」⇒ 本 JVM 必红。往返改在同一条 itemKey 式子的<b>合法样本</b>上量
        // （与落档那两行同一个 legalizeForJvmRegistry 口径：★不改式子、不改判定、真栈→合法 id 那一跳
        // 仍登记为实机项），并★把「非法 id 的键必须解不出」这半步也钉上——旧写法两头都没量到。
        final String legalKey = legalizeForJvmRegistry(key, legalId, meta);
        SimpleAssert.eq(meta, NekoMagnetGhostCell.metaOf(legalKey), "★身份键的 meta 段在合法样本上读回同一个值");
        SimpleAssert.eq(legalId, NekoMagnetGhostCell.itemIdOf(legalKey), "★身份键的 itemId 段在合法样本上读回那颗合法 id");
        if (stackId < 0) {
            SimpleAssert.eq(
                0,
                NekoMagnetGhostCell.metaOf(key),
                "★负 id 的键必须解不出（parseEntry 的外来档防线：它若解出任何 meta 都算破防，这一条把『拒解』钉成读数）");
            System.out.println("[NOTE] metaOf 往返走合法样本（本 JVM 无注册表 ⇒ 实机项：真栈真 id 的往返与上面两条同一条式子）");
        }
        SimpleAssert.that(NekoMagnetGhostCell.itemOf("i:not-a-number:0:") == null, "解不出的键 ⇒ 不画图标（★不静默当空格）");
        SimpleAssert.that(
            NekoMagnetGhostCell.drawsEntryLayer(key) && !NekoMagnetGhostCell.drawsEntryLayer(""),
            "内容层判据：有键才画（空格只留槽位底，同 R73② 口径）");
        // ---- ⑤ 源码腿：磁力这几条腿里 setCursorItem 命中恰 0，而同一条检法在源质入槽腿上读到 ≥1 ----
        final java.util.List<String> panel = sourceLinesOrNull(R96_POCKET_PANEL_FILE);
        final java.util.List<String> sheet = sourceLinesOrNull(R96_SERVER_HANDLER_FILE);
        if (panel == null || sheet == null) {
            System.out.println("[NOTE] 读不到主面板/写口源码 ⇒ 「不清游标」的源码半边【未验】（★不是通过）");
            return;
        }
        for (final String mouth : new String[] { "boolean requestMagnetEntryAdd(String key) {",
            "boolean requestMagnetModeCycle() {", "boolean requestMagnetTargetCycle() {",
            "boolean requestMagnetClear() {", "boolean requestMagnetEntryRemoveAt(int index) {",
            "private void receiveMagnetRequest(String request) {", "ItemStack magnetCursorStack() {" }) {
            final int at = methodStart(panel, mouth);
            SimpleAssert.that(at >= 0, "★定位磁力出口 " + mouth + "（改名/挪走 ⇒ 本检法空转，故先钉它在场）");
            SimpleAssert
                .eq(0, countRegionCode(panel, at, methodEnd(panel, at), "setCursorItem("), "★磁力那条腿绝不清游标：" + mouth);
        }
        final int intake = methodStart(sheet, "void performEssenceIntake(int clickedCell) {");
        SimpleAssert.that(intake >= 0, "★定位源质入槽那条腿（★同一检法的阳性对照，读到 0 就说明检法坏了）");
        SimpleAssert.that(
            countRegionCode(sheet, intake, methodEnd(sheet, intake), "view.setCursor(") >= 1,
            "★阳性对照在场：源质入槽<b>确实</b>清游标（消耗语义）⇒ 上面那串 0 不是空转，而是两条语义的<b>真差别</b>");
        SimpleAssert.eq(
            1,
            countRegionCode(
                panel,
                methodStart(panel, "ItemStack magnetCursorStack() {"),
                methodEnd(panel, methodStart(panel, "ItemStack magnetCursorStack() {")),
                "return syncManager.getCursorItem();"),
            "游标读数口只读一次（★磁力格件读的就是这一处，不在别处再拿一份游标）");
    }

    /**
     * ★★R96 S7b 验收 4：三态与吸取目标的 <b>UI 语义</b>。
     * <p>
     * 钉三件事：① ★「无限制保留名单但不生效」这条不对称在<b>两处</b>都看得见（常驻读数行 + tooltip），
     * ★不许只靠实现隐含；② 三态各一句、两档各一句（★并成一句就是假读数，同 S2 那六条回执的理由）；
     * ③ 吸取目标两档的写腿与"清空 ≠ 切无限制"这条分界真落在档上。
     */
    private static void magnetThreeStateUiSemantics() {
        // ---- ① 三态循环与"保留名单"（真对象，跨存读档那一圈）----
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        filter.setMode(PocketMagnetFilter.Mode.WHITELIST);
        SimpleAssert.that(filter.addEntry(4101, 0) && filter.addEntry(4102, 5), "前置：先落两条");
        final int id = 4102;
        SimpleAssert.that(!filter.allows(id, 9), "★白名单外不吸（防恒真的正控）");
        SimpleAssert.that(filter.cycleMode(), "白名单 → 黑名单 = 真改变");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, filter.cycleMode() ? filter.mode() : null, "黑名单 → NONE");
        SimpleAssert.eq(2, filter.size(), "★★切到无限制，名单一条都没掉（保留但不生效那条不对称的数据半边）");
        SimpleAssert.that(filter.allows(id, 9), "★NONE ⇒ 名单外也放行（★「不生效」就是这意思）");
        SimpleAssert.that(filter.allows(4101, 0) && filter.allows(4102, 5), "★NONE ⇒ 名单内的同样放行（不是反过来）");
        final NBTTagCompound root = new NBTTagCompound();
        filter.writeTo(root);
        SimpleAssert.that(
            PocketMagnetFilter.readFrom(root)
                .mode() == PocketMagnetFilter.Mode.NONE,
            "NONE 不占 mode 键（非默认才占键那条纪律）");
        SimpleAssert.that(
            PocketMagnetFilter.readFrom(root)
                .size() == 2,
            "★NONE 档下条目仍然落档（★「不生效」≠「不落档」，这是本片那条不对称的档面）");
        // ---- ② 两档按钮的循环 / 写口 / 缺键读法（真对象）----
        SimpleAssert.eq(2, PocketMagnetFilter.Target.values().length, "吸取目标恰两档");
        SimpleAssert.eq(PocketMagnetFilter.Target.PLAYER, PocketMagnetFilter.Target.POCKET.next(), "口袋 → 玩家背包");
        SimpleAssert.eq(PocketMagnetFilter.Target.POCKET, PocketMagnetFilter.Target.PLAYER.next(), "玩家背包 → 口袋（回环）");
        SimpleAssert.eq(Boolean.FALSE, filter.setTarget(null), "★null 目标 ⇒ 视为没改变（不写脏档）");
        SimpleAssert.that(filter.cycleTarget(), "第一次推进 = 真改变");
        SimpleAssert.eq(PocketMagnetFilter.Target.PLAYER, filter.target(), "读到玩家背包档");
        SimpleAssert.eq(2, filter.size(), "★★切目标不动条目（目标位与条目集合是两件事）");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, filter.mode(), "★★切目标也不动三态");
        SimpleAssert.that(filter.cycleTarget(), "第二圈（玩家背包 → 口袋）也是真改变");
        SimpleAssert.eq(PocketMagnetFilter.Target.POCKET, filter.target(), "★两档按钮就这一条循环序：转两圈回到口袋档");
        SimpleAssert
            .eq(Boolean.FALSE, filter.setTarget(PocketMagnetFilter.Target.POCKET), "★同值 ⇒ 返回「没改变」（调用方据此不写档、不刷虚化）");
        final PocketMagnetFilter untouched = new PocketMagnetFilter();
        SimpleAssert.that(untouched.isDefaultShape(), "★默认三件（NONE + 空 + POCKET）⇒ 一个字节都不必落档");
        untouched.setTarget(PocketMagnetFilter.Target.PLAYER);
        SimpleAssert.that(!untouched.isDefaultShape(), "★只改目标也算「不是默认形状」 ⇒ 必须落档");
        final NBTTagCompound targetRoot = new NBTTagCompound();
        untouched.writeTo(targetRoot);
        SimpleAssert.eq(
            PocketMagnetFilter.Target.PLAYER,
            PocketMagnetFilter.readFrom(targetRoot)
                .target(),
            "目标档往返");
        // ---- ②b 缺键 / 畸形档的读法（★不炸档、也不静默抹成空，★并留下丢弃读数）----
        SimpleAssert.eq(
            PocketMagnetFilter.Target.POCKET,
            PocketMagnetFilter.readFrom(new NBTTagCompound())
                .target(),
            "★根层完全没有这一档 ⇒ 读回 POCKET（= 本特性出现前的行为，字节形状一字不变）");
        SimpleAssert.eq(
            PocketMagnetFilter.Mode.NONE,
            PocketMagnetFilter.readFrom(new NBTTagCompound())
                .mode(),
            "★根层完全没有这一档 ⇒ 读回 NONE（同上）");
        final NBTTagCompound bogusDomain = new NBTTagCompound();
        bogusDomain.setString(PocketConstants.MAGNET_FILTER_TARGET, "INTO_THE_MOON");
        final NBTTagCompound bogusRoot = new NBTTagCompound();
        bogusRoot.setTag(PocketConstants.MAGNET_FILTER, bogusDomain);
        final PocketMagnetFilter readBogus = PocketMagnetFilter.readFrom(bogusRoot);
        SimpleAssert.eq(PocketMagnetFilter.Target.POCKET, readBogus.target(), "★不认识的目标名 ⇒ 回落默认档（不炸档）");
        SimpleAssert.eq(1, readBogus.readDropped(), "★★但计入丢弃读数（外来档必须留下读数，★静默回落就是假绿）");
        // ---- ③ UI 文案的三态各一句 / 两档各一句（★键单源，装配侧与用例读同一张表）----
        final java.util.Set<String> labels = new java.util.LinkedHashSet<>();
        final java.util.Set<String> notes = new java.util.LinkedHashSet<>();
        for (final PocketMagnetFilter.Mode mode : PocketMagnetFilter.Mode.values()) {
            SimpleAssert.that(
                PocketConfigPanel.modeLabelKey(mode) != null && !PocketConfigPanel.modeLabelKey(mode)
                    .isEmpty(),
                "三态各有按钮文字键：" + mode);
            SimpleAssert.that(PocketConfigPanel.noteKeyOf(mode) != null, "三态各有不对称说明键：" + mode);
            labels.add(PocketConfigPanel.modeLabelKey(mode));
            notes.add(PocketConfigPanel.noteKeyOf(mode));
        }
        SimpleAssert.eq(3, labels.size(), "★三态的按钮文字键互不相同（同一句糊三态 = 假读数）");
        SimpleAssert.eq(3, notes.size(), "★三态各有一句不对称说明（NONE 是「名单在但不生效」、白名单与黑名单各不同）");
        final java.util.Set<String> targetLabels = new java.util.LinkedHashSet<>();
        for (final PocketMagnetFilter.Target target : PocketMagnetFilter.Target.values()) {
            targetLabels.add(PocketConfigPanel.targetLabelKey(target));
        }
        SimpleAssert.eq(2, targetLabels.size(), "★两档各有按钮文字键");
        // ---- ④ 不对称的两个可见面（★R100 片 D 判据翻新：说明行从「面板常驻 + tooltip」改成「两处 tooltip」）----
        // 用户 2026-09-28 明令「详细描述改悬浮 Tooltip」⇒ 常驻读数行（R97/R98「验收 4」的面一）退场，
        // 两处可见面 = 三态钮 tooltip + 任意格件 tooltip；键不删（⑤仍在两份 lang 逐键点名）⇒ 信息面收缩不是删文案。
        final java.util.List<String> conf = sourceLinesOrNull(R96_CONFIG_PANEL_FILE);
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (conf == null) {
            System.out.println("[NOTE] 读不到次级面板源码 ⇒ 「两处可见面」【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(0, countCodeLinesIn(conf, "magnetNoteLine"), "★常驻说明行归零（R100 迁 tooltip 的正身：留着它 = 「面板显著简化」没兑现）");
        final int modeButton = methodStart(conf, "private static IWidget magnetModeButton(NekoPocketPanel ui) {");
        SimpleAssert.that(
            regionContainsCode(conf, modeButton, methodEnd(conf, modeButton), "noteKeyOf(ui.magnetMode())"),
            "★面一：三态按钮的 tooltip 按当前三态念那句不对称说明（★tooltipDynamic + tooltipAutoUpdate，动态内容不走装配期一次性）");
        final int cellBuild = methodStart(conf, "private static IWidget magnetCell(NekoPocketPanel ui, int index) {");
        SimpleAssert.that(
            !regionContainsCode(conf, cellBuild, methodEnd(conf, cellBuild), "noteKeyOf"),
            "★面二（R101 ④ 翻新）：格件不再逐格念说明——tooltip 只剩物品显示名一条，悬停解释收敛到三态钮");
        SimpleAssert.that(
            regionContainsCode(conf, modeButton, methodEnd(conf, modeButton), "ui.requestMagnetModeCycle()"),
            "★三态按钮的唯一出口是发码（★客户端不自己 next()）");
        final int targetButton = methodStart(conf, "private static IWidget magnetTargetButton(NekoPocketPanel ui) {");
        SimpleAssert.that(
            regionContainsCode(conf, targetButton, methodEnd(conf, targetButton), "ui.requestMagnetTargetCycle()"),
            "★两档按钮的唯一出口是发码");
        SimpleAssert.that(
            regionContainsCode(conf, targetButton, methodEnd(conf, targetButton), "targetLabelKey(ui.magnetTarget())"),
            "★两档按钮的文字读的是当前档（★不是写死「吸进口袋栏」）");
        // ---- ⑤ 两份 lang 的文案半边（★缺键与"句子等于标签"都红）----
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 三态/两档文案【未验】（★不是通过）");
            return;
        }
        for (final String key : notes) {
            SimpleAssert.that(countCodeLinesIn(zh, key + "=") >= 1, "★zh 缺不对称说明键：" + key);
            SimpleAssert.that(countCodeLinesIn(en, key + "=") >= 1, "★en 缺不对称说明键：" + key);
        }
        for (final String key : labels) {
            SimpleAssert.that(
                countCodeLinesIn(zh, key + "=") >= 1 && countCodeLinesIn(en, key + "=") >= 1,
                "★两份 lang 都缺按钮键：" + key);
        }
        for (final String key : targetLabels) {
            SimpleAssert.that(
                countCodeLinesIn(zh, key + "=") >= 1 && countCodeLinesIn(en, key + "=") >= 1,
                "★两份 lang 都缺目标档键：" + key);
        }
        final String noneNote = PocketConfigPanel.noteKeyOf(PocketMagnetFilter.Mode.NONE);
        final String noneLabel = PocketConfigPanel.modeLabelKey(PocketMagnetFilter.Mode.NONE);
        SimpleAssert.that(
            !formatLang(zh, noneNote).equals(formatLang(zh, noneLabel)),
            "★NONE 那句说明不许只是把标签重念一遍（★「无限制」三个字承载不了「名单还在」这条不对称）");
        SimpleAssert.that(formatLang(zh, noneNote).contains("名单"), "★zh 的 NONE 说明必须念到「名单」（验收 4 原文「保留名单但不生效」的文案落地）");
        // ---- ⑥ 清空 ≠ 切无限制（源码腿：两条腿各自只动该动的东西）----
        final java.util.List<String> sheet = sourceLinesOrNull(R96_SERVER_HANDLER_FILE);
        if (sheet == null) {
            System.out.println("[NOTE] 读不到写口源码 ⇒ 「清空只抹条目」【未验】（★不是通过）");
            return;
        }
        final int clear = methodStart(sheet, "boolean performMagnetClearEntries() {");
        SimpleAssert.that(
            clear >= 0 && regionContainsCode(sheet, clear, methodEnd(sheet, clear), "filter.clearEntries()"),
            "★清空腿真调 clearEntries");
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, clear, methodEnd(sheet, clear), "setMode("),
            "★★清空<b>不动</b>三态（与「切到无限制」是两件事：那条保留条目、这条抹掉条目）");
        final int modeCycle = methodStart(sheet, "boolean performMagnetModeCycle() {");
        SimpleAssert.eq(
            0,
            countRegionCode(sheet, modeCycle, methodEnd(sheet, modeCycle), "clearEntries("),
            "★★反过来：三态循环<b>不抹</b>条目（不对称的另一半，摘掉这判就成了「切一次没一次」）");
        // ★R101 收口：isEmptyCursor 判定随格件 tooltip 一起退场（它的唯一消费面是那句"手上没东西"
        // 的拒收说明），游标判据的正身回到 NekoMagnetGhostCell.applyDrop 的 identityKeyOf/stackSize 两段。
    }

    /**
     * ★★R101.3 实锤：文法漂移无人抓 —— 编码侧 {@code encodeMagnetBlob} 发三字符头
     * {@code <态字母><目标字母>|}，解码侧却在 R96 S7b（dc7eb39，提交信息自带"未验证"）被写成按两字符头验
     * （{@code charAt(1)=='|'} 且目标字母也取 {@code charAt(1)}）⇒ 两处自相矛盾，<b>不存在任何串能通过</b>。
     * 后果：服务端写链完好、客户端镜像自 R96 S7b 起从未刷新（计数恒 0/72、72 格恒无图标），
     * 同一件第二次拖入触发 DUPLICATE 回执（"这一件已经在名单里了"），实机被判「NEI 拖入无效」；
     * 而当时全仓唯一覆盖是一条文本域门（compose 区含 {@code encodeMagnetBlob(}）——零条往返行为用例。
     * 本用例把这条洞钉死：四类输入驱动 encode→decode 往返并断言视图等值，任一侧再单方面改文法
     * （头长 / 分隔位 / 字母表）而不同步另一侧 ⇒ 这里红。
     */
    private static void magnetBlobRoundtripGrammarAndMalformed() {
        final int cells = PocketConstants.MAGNET_FILTER_SLOTS;
        // ---- (a) 空名单：0 条 / 72 空位，三态与目标读默认档（★修复前这类串同样过不了解码头）----
        final PocketMagnetFilter empty = new PocketMagnetFilter();
        final String emptyBlob = NekoPocketPanel.encodeMagnetBlob(empty);
        SimpleAssert.eq('|', emptyBlob.charAt(2), "(a) 线上形状先钉住：分隔竖线恒在下标 2（三字符头）");
        final NekoPocketPanel.MagnetView emptyView = NekoPocketPanel.decodeMagnetBlob(emptyBlob, cells);
        SimpleAssert.that(!emptyView.malformed, "★(a) 空名单的串必须被认出（修复前它走的是畸形支）");
        SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, emptyView.mode, "(a) 三态往返 = 默认 NONE");
        SimpleAssert.eq(PocketMagnetFilter.Target.POCKET, emptyView.target, "(a) 目标往返 = 默认 POCKET");
        SimpleAssert.eq(0, emptyView.count, "(a) 空名单 0 条");
        SimpleAssert.eq(cells, emptyView.keys.length, "(a) 键位长度恒 = cells");
        for (final String key : emptyView.keys) {
            SimpleAssert.eq(null, key, "(a) 空名单不应有任何键位被填");
        }
        // ---- (b) 1 条真实形状键（i:<itemId>:<meta:>）：三态/目标/键集合/计数逐字一致 ----
        final PocketMagnetFilter one = new PocketMagnetFilter();
        one.setMode(PocketMagnetFilter.Mode.WHITELIST);
        one.setTarget(PocketMagnetFilter.Target.PLAYER);
        SimpleAssert.that(one.addEntry(2621, 7), "(b) 前置：落一条");
        final String oneBlob = NekoPocketPanel.encodeMagnetBlob(one);
        final NekoPocketPanel.MagnetView oneView = NekoPocketPanel.decodeMagnetBlob(oneBlob, cells);
        SimpleAssert.that(!oneView.malformed, "(b) 一条名单的串必须被认出");
        SimpleAssert.eq("WP", oneBlob.substring(0, 2), "(b) 头两字符 = 态字母 W + 目标字母 P（字母表单源往返）");
        SimpleAssert.eq(PocketMagnetFilter.Mode.WHITELIST, oneView.mode, "(b) 三态往返");
        SimpleAssert.eq(PocketMagnetFilter.Target.PLAYER, oneView.target, "(b) 目标往返");
        SimpleAssert.eq(1, oneView.count, "(b) 计数往返");
        SimpleAssert.eq(PocketMagnetFilter.itemKey(2621, 7), oneView.keys[0], "(b) 键逐字一致（i:<id>:<meta>:）");
        // ---- (c) 满档 72 条：计数与键序逐位一致（服务端定序 = 插入序，客户端不重排）----
        final PocketMagnetFilter full = new PocketMagnetFilter();
        full.setMode(PocketMagnetFilter.Mode.BLACKLIST);
        for (int i = 0; i < PocketConstants.MAGNET_FILTER_SLOTS; i++) {
            SimpleAssert.that(full.addEntry(1000 + i, i % 16), "(c) 前置：第 " + i + " 条应落档");
        }
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, full.size(), "(c) 前置：满 72 条");
        final NekoPocketPanel.MagnetView fullView = NekoPocketPanel
            .decodeMagnetBlob(NekoPocketPanel.encodeMagnetBlob(full), cells);
        SimpleAssert.that(!fullView.malformed, "(c) 满档的串必须被认出");
        SimpleAssert.eq(PocketMagnetFilter.Mode.BLACKLIST, fullView.mode, "(c) 三态往返");
        SimpleAssert.eq(PocketConstants.MAGNET_FILTER_SLOTS, fullView.count, "(c) 计数 = 72（读数 = 服务端一共几条）");
        final java.util.List<String> expectedKeys = full.entryKeys();
        for (int i = 0; i < PocketConstants.MAGNET_FILTER_SLOTS; i++) {
            SimpleAssert.eq(expectedKeys.get(i), fullView.keys[i], "(c) 键序逐位一致（插入序往返）：第 " + i + " 位");
        }
        // ---- (d) 畸形输入：不抛、一律折成畸形视图（默认档 + 0 条 + 恒长空位），按既有畸形纪律整串丢弃 ----
        // "N|i:1:0:" 是修复前唯一能过旧头判定（charAt(1)=='|'）的形状（随后仍死在目标字母上），
        // 如今按三字符头口径同样判畸形 ⇒ 旧病头不再有特例。"NK|i:1:0:,junk" 钉"单条解不出 = 整串不认识"。
        for (final String bad : new String[] { null, "", "N", "N|", "NK", "N|i:1:0:", "XK|i:1:0:", "NZ|i:1:0:",
            "NK|i:1:0:,junk", "NKK|i:1:0:" }) {
            final NekoPocketPanel.MagnetView badView = NekoPocketPanel.decodeMagnetBlob(bad, cells);
            SimpleAssert.that(badView.malformed, "(d) 畸形串必须判畸形（且不抛）：<" + bad + ">");
            SimpleAssert.eq(PocketMagnetFilter.Mode.NONE, badView.mode, "(d) 畸形串给默认三态：<" + bad + ">");
            SimpleAssert.eq(PocketMagnetFilter.Target.POCKET, badView.target, "(d) 畸形串给默认目标：<" + bad + ">");
            SimpleAssert.eq(0, badView.count, "(d) 畸形串 0 条：<" + bad + ">");
            SimpleAssert.eq(cells, badView.keys.length, "(d) 畸形串仍给恒长键位（widget 树不随数据伸缩）：<" + bad + ">");
        }
    }

    /**
     * ★★R96 S7b 验收 5：几何账（★R101.3 横盘重排后：72 格盘的显示朝向 = 12 列 × 6 行 = 216×108，
     * 对调关系与整面横排布局逐字钉住）。
     * <p>
     * 与 S2 那条 {@code config_panel_geometry_within_secondary_caps} 的分工：那条量<b>整块面板</b>与
     * 两份 lang 的像素账，本条量<b>磁力格盘自己的</b>行列乘式与对调关系、按钮行在盘上方、盘面居中、
     * 计数行贴盘下、横纵两条闭合、★格件是 phantom（守恒 225 的结构性证据）。
     * ★两条都不动主面板 {@code HEIGHT == 360} 那本账。
     */
    private static void magnetPanelGeometryCloses() {
        // ---- 朝向定案（★R101.3 横盘）：显示 12 列 × 6 行 = 216×108；对调关系逐字钉住（数据层两常量一字不动）----
        SimpleAssert.eq(12, PocketConfigPanel.MAGNET_COLUMNS, "★显示列数 = 12（R101.3 横盘：新列数 = 数据层行数）");
        SimpleAssert.eq(6, PocketConfigPanel.MAGNET_ROWS, "★显示行数 = 6（R101.3 横盘：新行数 = 数据层列数）");
        SimpleAssert.eq(
            PocketConstants.MAGNET_FILTER_ROWS,
            PocketConfigPanel.MAGNET_COLUMNS,
            "★列数 = 数据层 MAGNET_FILTER_ROWS（显示朝向对调，单源仍在数据层）");
        SimpleAssert.eq(
            PocketConstants.MAGNET_FILTER_COLUMNS,
            PocketConfigPanel.MAGNET_ROWS,
            "★行数 = 数据层 MAGNET_FILTER_COLUMNS（显示朝向对调，单源仍在数据层）");
        SimpleAssert.eq(18, PocketConfigPanel.CELL, "★单格 18px（与主面板三栏同一把尺，不另立第二档）");
        SimpleAssert.eq(NekoPocketPanel.GRID, PocketConfigPanel.CELL, "★格尺单源（不抄第二份 18）");
        SimpleAssert.eq(216, PocketConfigPanel.MAGNET_GRID_WIDTH, "★盘面宽 = 12 × 18 = 216");
        SimpleAssert.eq(108, PocketConfigPanel.MAGNET_GRID_HEIGHT, "★盘面高 = 6 × 18 = 108");
        SimpleAssert.eq(
            PocketConstants.MAGNET_FILTER_SLOTS,
            PocketConfigPanel.MAGNET_ROWS * PocketConfigPanel.MAGNET_COLUMNS,
            "★格数 = 行列乘积 = 数据层条目预算（★两处真相迟早分叉；R101.3 对调后乘积不变 = 72）");
        SimpleAssert.eq(
            72,
            PocketConfigPanel.MAGNET_ROWS * PocketConfigPanel.MAGNET_COLUMNS,
            "★与源质格同乘积（72），但★不共用那两个常量（S7a 的裁定）");
        // ---- 磁力面自己的两条硬顶（★R97 S5 起磁力是一块独立面板，读它自己的尺寸，不再共用一对 WIDTH/HEIGHT）----
        SimpleAssert.that(
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) <= PocketConfigPanel.MAX_WIDTH,
            "★磁力面宽 ≤ 380（读到 " + PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) + "）");
        SimpleAssert.that(
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET) <= PocketConfigPanel.MAX_HEIGHT,
            "★磁力面高 ≤ 340（读到 " + PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET) + "）");
        SimpleAssert.that(
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) < NekoPocketPanel.WIDTH
                && PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET) < NekoPocketPanel.HEIGHT,
            "★严格小于主面板（★主面板那本账 398×360 由 S2 那条用例钉，本条只验不被搬高）");
        // ---- ★R101.3 横排布局的三条正身：按钮行在盘上方 / 盘面横向居中 / 计数行贴盘下 ----
        SimpleAssert.eq(
            PocketConfigPanel.CONTENT_TOP,
            PocketConfigPanel.MAGNET_BUTTON_ROW_Y,
            "★按钮行贴内容段顶（三钮横排在格盘之上，用户判「按钮放名单上面」的落点）");
        SimpleAssert.that(
            PocketConfigPanel.MAGNET_BUTTON_ROW_Y + PocketConfigPanel.MAGNET_BUTTON_HEIGHT
                <= PocketConfigPanel.MAGNET_GRID_Y,
            "★按钮行整行落在格盘上方（钮底 " + (PocketConfigPanel.MAGNET_BUTTON_ROW_Y + PocketConfigPanel.MAGNET_BUTTON_HEIGHT)
                + " ≤ 盘顶 "
                + PocketConfigPanel.MAGNET_GRID_Y
                + "）");
        SimpleAssert.eq(
            (PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) - PocketConfigPanel.MAGNET_GRID_WIDTH) / 2,
            PocketConfigPanel.magnetGridXOf(PocketUpgradeType.MAGNET),
            "★横盘居中（盘 x = (面宽 − 盘宽)/2；258 宽的面上 = 21）");
        SimpleAssert.eq(
            2 * PocketConfigPanel.magnetGridXOf(PocketUpgradeType.MAGNET) + PocketConfigPanel.MAGNET_GRID_WIDTH,
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET),
            "★盘面两侧余量相等（居中的派生式复钉）");
        SimpleAssert.eq(
            PocketConfigPanel.MAGNET_GRID_Y + PocketConfigPanel.MAGNET_GRID_HEIGHT + PocketConfigPanel.READOUT_GAP,
            PocketConfigPanel.MAGNET_COUNT_Y,
            "★计数行贴盘下（盘底 + 一条缝；旧「左列第 4 段」口径作废）");
        // ---- 横向 / 纵向闭合（与 static 块同账双钉：按钮行带宽 = 面板可用宽；计数行下沿 = 底部两件之上）----
        SimpleAssert.eq(
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET),
            PocketConfigPanel.MARGIN + PocketConfigPanel.MAGNET_BUTTON_ROW_WIDTH + PocketConfigPanel.MARGIN,
            "★按钮行 + 两边距恰好收满面板宽（3×78 + 2×4 = 242）");
        SimpleAssert.eq(
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET) - PocketConfigPanel.BOTTOM_STACK,
            PocketConfigPanel.MAGNET_COUNT_Y + PocketConfigPanel.READOUT_HEIGHT,
            "★计数行下沿恰好落在底部两件之上（面高由常量派生，不手抄）");
        SimpleAssert.that(
            PocketConfigPanel.magnetGridY() + PocketConfigPanel.MAGNET_GRID_HEIGHT
                <= PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET) - PocketConfigPanel.BOTTOM_STACK,
            "★盘面纵向下沿落在底部两件之上");
        SimpleAssert.that(PocketConfigPanel.MAGNET_COUNT_WIDTH > 0, "★计数读数行有宽度可占");
        SimpleAssert.that(
            PocketConfigPanel.labelWidthOf(PocketUpgradeType.MAGNET) + 2 + PocketConfigPanel.SWITCH_WIDTH
                <= PocketConfigPanel.switchRowWidthOf(PocketUpgradeType.MAGNET),
            "★行带横向闭合（型名 + 缝 + 开关 ≤ 行带宽）");
        // ---- ★守恒 225 的结构性证据：次级面板与格件零真实槽、零同步值 ----
        final java.util.List<String> conf = sourceLinesOrNull(R96_CONFIG_PANEL_FILE);
        final java.util.List<String> cell = sourceLinesOrNull(R96_MAGNET_GHOST_CELL_FILE);
        if (conf == null || cell == null) {
            System.out.println("[NOTE] 读不到次级面板/格件源码 ⇒ 「名单格是 phantom」【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(0, countCodeLinesIn(conf, "SlotGroupWidget"), "★次级面板不用槽组控件");
            SimpleAssert.eq(0, countCodeLinesIn(conf, "syncValue("), "★次级面板零同步值（名单载体在主面板那一枚）");
            SimpleAssert.eq(0, countCodeLinesIn(cell, "Container"), "★格件不碰 Container");
            SimpleAssert.eq(
                0,
                countCodeLinesIn(conf, "TOTAL_REAL_SLOTS"),
                "★次级面板一个字都不引用真实槽账 ⇒ 守恒 225 与本片无关这件事是<b>结构</b>上的，不是「恰好没改」");
        }
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
    }

    /**
     * ★★R97 S5 后的口径（用例名保留、判据翻新）：R96 的「pending 占位」随「五行常驻一面」一起
     * <b>整体退场</b>——五型五面后每一段都有真内容（容量/堆叠/常开是读数段、磁力是 72 格盘、魔法使是
     * 三行模式控件），「分派表说有框但内容还没落地」的兜底分支失去了存在前提 ⇒ 占位文本件、键清单里的
     * 键、两份 lang 的键行<b>三处一起归零</b>。
     * <p>
     * ★判据强度不降反升：R96 的检法钉「结构上到不了」（pending 还在文件里、只是分支到不了它），
     * 本检法钉「物理上不存在」（源码与两份 lang 一处都不许再有）。配<b>阳性对照</b>：同一条计数检法喂
     * 一段含 pending 的假清单必须读到 1 ⇒ 上面的 0 是结构读数，不是检法空转（R57 那一族）。
     * 撤键 ⇒ 两份 lang 的 410/410 与差集门随之翻新（R96 先例：键数变动就地改钉值；★R98 S5 起钉值单源 =
     * {@code verify-pocket.sh} 的 {@code LANG_KEY_PIN}，本行与它同批：418 → S2 撤 tooltip 说明书 6 行
     * +1 元素储量键 = 413 → S4 撤配置面板三条静态说明 = 410）。
     */
    private static void magnetPendingRemovedFromMagnetMount() {
        final java.util.List<String> conf = sourceLinesOrNull(R96_CONFIG_PANEL_FILE);
        if (conf == null) {
            System.out.println("[NOTE] 读不到 PocketConfigPanel.java ⇒ ★pending 退场【未验】（★不是通过）");
            return;
        }
        // ---- 分派表这一侧：磁力与魔法使的挂载段都接的是真控件（★前提：不是「段都没画」的空读数）----
        SimpleAssert.that(
            PocketConfigPanel.sectionsOf(PocketUpgradeType.MAGNET)
                .contains(PocketConfigPanel.Section.MOUNT_MAGNET),
            "★前提：分派表说磁力有挂载段");
        SimpleAssert.that(PocketConfigPanel.hasMount(PocketUpgradeType.MAGE), "★前提：魔法使仍有挂载段（接的是三行模式真控件）");
        // ---- pending 的三处物理归零（源码 / 键清单 / 两份 lang）----
        SimpleAssert.eq(
            0,
            countCodeLinesIn(conf, "gtit.pocket.config.mount.pending"),
            "★占位键在配置面板源码里归零（R96 时代它有两处活消费者：兜底分支的 TextWidget + 键清单那一条）");
        SimpleAssert
            .eq(0, countCodeLinesIn(conf, "pocket_config_mount_pending_"), "★占位文本件（widget 名）也归零（★防「键撤了、件还挂着别的键」的半截退场）");
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ pending 键面【未验】（★不是通过）");
            return;
        }
        SimpleAssert.that(
            !PocketConfigPanel.langKeys()
                .contains("gtit.pocket.config.mount.pending"),
            "★键清单不再点 pending（它已经没有消费者）");
        SimpleAssert.eq(0, countCodeLinesIn(zh, "gtit.pocket.config.mount.pending="), "★zh 已撤 pending 键行");
        SimpleAssert.eq(0, countCodeLinesIn(en, "gtit.pocket.config.mount.pending="), "★en 已撤 pending 键行");
        // ---- 阳性对照：同一条计数检法喂一段含 pending 的假清单，必须读到 1 ----
        final java.util.List<String> fake = java.util.Arrays
            .asList("        box.child(new TextWidget(IKey.lang(\"gtit.pocket.config.mount.pending\")));");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(fake, "gtit.pocket.config.mount.pending"),
            "★检法活着：假清单被读出 1 ⇒ 上面那三处 0 是「真的没了」，不是检法失灵（R57 那一族「全绿但什么都没发生」）");
        // ---- 两段真内容仍在（★撤占位 ≠ 撤挂载段本体）----
        final int magnet = methodStart(
            conf,
            "private static void mountMagnet(NekoPocketPanel ui, ModularPanel panel, PocketUpgradeType type) {");
        SimpleAssert.that(magnet >= 0, "★定位 mountMagnet（★R97 S5：磁力面的整面装配，签名带 ui 与 type）");
        SimpleAssert.that(
            regionContainsCode(conf, magnet, methodEnd(conf, magnet), "panel.child(magnetGrid(ui, type));"),
            "★磁力挂载段里画的仍是 72 格盘本体（真控件，不是一句话；★R101.3 去框后盘面直接挂 panel）");
        final int mage = methodStart(
            conf,
            "private static void mountMage(NekoPocketPanel ui, ModularPanel panel, PocketUpgradeType type) {");
        SimpleAssert.that(mage >= 0, "★定位 mountMage（★R97 S5：魔法使面的整面装配）");
        SimpleAssert.that(
            regionContainsCode(conf, mage, methodEnd(conf, mage), "mageModeRows(ui, panel);"),
            "★魔法使挂载段里画的仍是三行模式控件（真控件）");
        // ---- ★磁力段的键族整批在场（三态 ×3 + 说明 ×3 + 两档 ×2 + 提示 ×2 + count/clear/clear.hint；
        // ★R101 ④ 免逐条描述：逐格解释键族 5 键撤 ⇒ 钉值 18 → 13）----
        final java.util.List<String> used = PocketConfigPanel.langKeys();
        int magnetKeys = 0;
        for (final String key : used) {
            if (key.startsWith("gtit.pocket.magnet.")) {
                magnetKeys++;
            }
        }
        SimpleAssert.that(magnetKeys >= 13, "★磁力配置面点名的键数 ≥ 13（读到 " + magnetKeys + "）");
        if (zh != null && en != null) {
            for (final String key : used) {
                if (!key.startsWith("gtit.pocket.magnet.")) {
                    continue;
                }
                SimpleAssert.that(countCodeLinesIn(zh, key + "=") >= 1, "★zh 缺磁力配置面键：" + key);
                SimpleAssert.that(countCodeLinesIn(en, key + "=") >= 1, "★en 缺磁力配置面键：" + key);
            }
            // ★服务端写口的五条回执（★客户端的 tooltip 说法与服务端的回执说法是两码事，两份都要有键）
            for (final String receipt : new String[] { "gtit.pocket.receipt.magnet.duplicate",
                "gtit.pocket.receipt.magnet.full", "gtit.pocket.receipt.magnet.unparsed",
                "gtit.pocket.receipt.magnet.out_of_range", "gtit.pocket.receipt.magnet.unchanged" }) {
                SimpleAssert.that(countCodeLinesIn(zh, receipt + "=") >= 1, "★zh 缺写口回执键：" + receipt);
                SimpleAssert.that(countCodeLinesIn(en, receipt + "=") >= 1, "★en 缺写口回执键：" + receipt);
            }
        }
    }

}

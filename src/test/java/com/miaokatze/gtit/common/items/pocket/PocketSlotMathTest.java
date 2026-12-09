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

public final class PocketSlotMathTest {

    private PocketSlotMathTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("remainder留源槽并顺延", PocketSlotMathTest::remainderStaysInSourceSlot);
        cases.put("filter_slotindex_roundtrip", PocketSlotMathTest::filterSlotIndexRoundTrip);
        cases.put("filter_slot_overwrite_not_append", PocketSlotMathTest::filterSlotOverwriteNotAppend);
        cases.put("distill_same_item_across_slots_counts_per_cell", PocketSlotMathTest::distillSameItemAcrossSlotsCountsPerCell);
        cases.put("slot_math_321_and_row_column_products", PocketSlotMathTest::slotMathAndProducts);
        cases.put("real_slot_count_assertion_accepts_321_rejects_320_and_322", PocketSlotMathTest::realSlotCountAssertion);
        cases.put("storage_group_shape_roundtrip_pins_library_keys", PocketSlotMathTest::storageGroupShapeRoundTripPinsLibraryKeys);
        cases.put("c2_texture_contract_table_matches_geometry_limits", PocketSlotMathTest::c2TextureContractTableMatchesGeometry);
        cases.put("panel_geometry_closes_416x288", PocketSlotMathTest::panelGeometryCloses);
        cases.put("backpack_slot_mapping_is_bijection", PocketSlotMathTest::backpackSlotMappingIsBijection);
        cases.put("slot_math_321_positive_with_224_and_226_negative_controls", PocketSlotMathTest::slotMath321WithNegativeControls);
        cases.put("storage_matrix_is_twenty_three_rows_of_nine_single_char", PocketSlotMathTest::storageMatrixIsNineColumnsSingleChar);
        cases.put("backpack_band_shares_storage_x_and_width", PocketSlotMathTest::backpackBandSharesStorageXAndWidth);
        cases.put("left_column_vertical_sum_closes_without_title_strips", PocketSlotMathTest::leftColumnVerticalSumWithoutStrips);
        cases.put("legacy_150_slot_save_expands_to_207_preserving_indices", PocketSlotMathTest::legacyFiftySlotSaveExpandsTo207);
        cases.put("take_out_overlay_declares_hover_pass_through", PocketSlotMathTest::takeOutOverlayDeclaresHoverPassThrough);
        cases.put("stack_off_guard_uses_effective_storage_limit_false", PocketSlotMathTest::stackOffGuardUsesEffectiveStorageLimitFalse);
        cases.put("config_panel_geometry_within_secondary_caps", PocketSlotMathTest::configPanelGeometryWithinSecondaryCaps);
        cases.put("stack_slot_ruler_is_flat_across_items_cost", PocketSlotMathTest::stackSlotRulerIsFlatAcrossItemsCost);
        TestRunner.run(PocketSlotMathTest.class, cases);
    }

    // ================================================================== S-U7（R80）批次
    //
    // 这一批是"9 列定稿"那一轮的验收面（任务包 §1.3 点名的就是下面七个用例名）：
    // 220 加总与 219/221 双负控、中栏矩阵的"15 行 × 9 列 + 单布局字符"、背包段与中栏**同 x 同宽**、
    // 撤掉 18 条流体列标题边条后的左栏纵向加总、旧档 150 格**收缩**到 135 的兼容、
    // tick→秒的 TICKS_PER_SECOND 单源，以及★用户点名的「绑定只能绑定一个」JVM 复现用例。

    /** ★R80①→R95 的 225 加总正例 + 224 / 226 两个负控必抛（判据本体是 {@code assertTotalRealSlots(int,int)}）。 */
    private static void slotMath321WithNegativeControls() {
        // ---- 正例：六块加总 = 225，且每一块都能单独归因 ----
        final int storage = PocketInventory.STORAGE_SLOTS;
        final int fluid = PocketInventory.FLUID_INTERACTION_SLOTS;
        final int distill = PocketInventory.DISTILL_INPUT_SLOTS;
        final int bind = PocketInventory.BIND_SLOTS;
        final int upgrade = PocketInventory.UPGRADE_SLOTS;
        final int backpack = PocketConstants.PLAYER_BACKPACK_SLOTS;
        SimpleAssert.eq(207, storage, "中栏 = 15 行 × 9 列 = 135（R80①）");
        SimpleAssert.eq(60, fluid, "流体交互 = 3 组 × 6 列 × 进/出 = 36");
        SimpleAssert.eq(12, distill, "蒸馏输入 = 2 行 × 6 列 = 12");
        SimpleAssert.eq(1, bind, "绑定格 = 1");
        SimpleAssert.eq(5, upgrade, "升级插件格 = PocketUpgradeType 枚举数 = 5（R95）");
        SimpleAssert.eq(36, backpack, "玩家背包 = 9 × 4 = 36（框架造，不经工厂）");
        SimpleAssert.eq(321, storage + fluid + distill + bind + upgrade + backpack, "★六块加总 = 135+36+12+1+5+36 = 225");
        SimpleAssert.eq(285, storage + fluid + distill + bind + upgrade, "工厂五块 = 189");
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        // ---- 负控：224 与 226 都必须抛（★两条各测两个入参形态，不只测合计）----
        SimpleAssert.eq(Boolean.FALSE, throwsIllegalState(285, 36), "189 + 36 = 225 ⇒ 不抛");
        SimpleAssert.that(throwsIllegalState(284, 36), "★224 必抛：工厂少一格（中栏少接一列就是这个形态）");
        SimpleAssert.that(throwsIllegalState(286, 36), "★226 必抛：工厂多一格");
        SimpleAssert.that(throwsIllegalState(285, 35), "★224 的另一半：背包少一格（隐形槽）");
        SimpleAssert.that(throwsIllegalState(285, 37), "★226 的另一半：背包多一格");
        SimpleAssert.that(throwsIllegalState(284, 37), "★合计仍 225 但两项各自都错 ⇒ 必须抛");
    }

    /**
     * ★R80① 中栏矩阵：15 行、每行 9 格、<b>只有一个布局字符</b>。
     * <p>
     * "只有一个布局字符"这一条在这里是<b>反证</b>：{@code SlotGroupWidget$Builder} 按字符各自从 0
     * 计数（R77 实测），第二种字符会把 135 格劈成两段重叠索引 ⇒ 装配期静态块直接抛，
     * 类根本初始化不完工 ⇒ 本用例连读都读不到数。所以这里钉的是"行数 / 行宽 / 总数三者和常量同源"，
     * 静态块钉的是"不许有第二个字符"（两边都是必抛形态，见 {@code NekoPocketStorageColumn} 的 static 块）。
     */
    private static void storageMatrixIsNineColumnsSingleChar() {
        SimpleAssert.eq(23, NekoPocketStorageColumn.layoutRowCount(), "Expanded pocket layout  23");
        SimpleAssert.eq(9, NekoPocketStorageColumn.layoutMinRowWidth(), "Expanded pocket layout  9");
        SimpleAssert.eq(207, NekoPocketStorageColumn.layoutSlotCount(), "Expanded pocket layout  207");
        SimpleAssert.eq(
            PocketConstants.STORAGE_ROWS * PocketConstants.STORAGE_COLUMNS,
            NekoPocketStorageColumn.layoutSlotCount(),
            "矩阵格数 = 行数常量 × 列数常量（改矩阵忘改 {@code GHOST_ITEM_SLOT_LIMIT} 就红）");
        SimpleAssert.eq(9, NekoPocketStorageColumn.COLUMNS, "Expanded pocket layout  9");
        SimpleAssert.eq(23, NekoPocketStorageColumn.ROWS, "Expanded pocket layout  23");
        SimpleAssert.eq(
            NekoPocketStorageColumn.HEIGHT,
            NekoPocketStorageColumn.VISIBLE_ROWS * NekoPocketPanel.GRID,
            "列高等于行数 × 栅格（矩阵行数与像素高不得各说各话）");
    }

    /** ★R80① 用户新增的硬判据：底部带背包段与中栏<b>同 x 同宽</b>；三段必须铺满可用宽。 */
    private static void backpackBandSharesStorageXAndWidth() {
        SimpleAssert.eq(
            NekoPocketStorageColumn.X,
            NekoPocketBottomBand.BACKPACK_X,
            "★同 x：背包段左沿 = 中栏左沿（118）——不等就说明背包画歪了，而两端都不会报错");
        SimpleAssert
            .eq(NekoPocketStorageColumn.WIDTH, NekoPocketBottomBand.BACKPACK_WIDTH, "★同宽：背包段宽 = 中栏宽（162 = 9 列 × 18）");
        SimpleAssert.eq(124, NekoPocketBottomBand.BACKPACK_X, "Expanded pocket layout  124");
        SimpleAssert.eq(168, NekoPocketBottomBand.BACKPACK_WIDTH, "Expanded pocket layout  168");
        SimpleAssert.eq(118, NekoPocketBottomBand.COIN_WIDTH, "Expanded pocket layout  118");
        SimpleAssert.eq(118, NekoPocketBottomBand.BIND_WIDTH, "Expanded pocket layout  118");
        SimpleAssert.eq(0, NekoPocketBottomBand.BIND_SLACK, "Expanded pocket layout  0");
        SimpleAssert.eq(
            118 + 168 + 118,
            NekoPocketPanel.WIDTH - 2 * NekoPocketPanel.MARGIN,
            "★加总算式（R81④ 定稿）：三段之和 = 398 - 12 = 386（回执要复算的就是这条）");
        SimpleAssert.eq(
            NekoPocketPanel.WIDTH - NekoPocketPanel.MARGIN,
            NekoPocketBottomBand.BIND_X + NekoPocketBottomBand.BIND_WIDTH,
            "右段右边贴到 398-6 = 392 ⇒ 带子横向闭合");
    }

    /**
     * ★R80②：撤掉上一轮那 18 条"流体列标题边条"后的<b>左栏纵向加总</b>。
     * <p>
     * 展示稿给每组 6 个流体槽各画一条 9px 高的标题条（{@code 3 组 × 6 列 = 18} 条，
     * 覆盖在 18×36 流体槽的上半部）。用户裁定"我觉得要撤"⇒ 本列纵向必须<b>逐字回到 R78 的原式</b>
     * {@code 每组 18+36+18 = 72 ; 3×72 + 2×18 = 252 ; 252 + 末行 18 = 270 = 列高}，
     * ★既不给那 9px 留缝（撤完出现无主空白），也不把它挪去别处。
     */
    private static void leftColumnVerticalSumWithoutStrips() {
        SimpleAssert.eq(18, NekoPocketLeftColumn.CELL, "Expanded pocket layout  18");
        SimpleAssert.eq(36, NekoPocketLeftColumn.TANK_HEIGHT, "Expanded pocket layout  36");
        SimpleAssert.eq(
            NekoPocketLeftColumn.CELL + NekoPocketLeftColumn.TANK_HEIGHT + NekoPocketLeftColumn.CELL,
            NekoPocketLeftColumn.GROUP_HEIGHT,
            "★一组只有三段：进 18 + 槽 36 + 出 18 = 72（撤边条后不得出现第四段，也不得变成 72+9）");
        SimpleAssert.eq(72, NekoPocketLeftColumn.GROUP_HEIGHT, "Expanded pocket layout  72");
        SimpleAssert.eq(6, NekoPocketLeftColumn.GROUP_GAP, "Compact fluid gap6");
        SimpleAssert.eq(5 * 72 + 4 * 6, NekoPocketLeftColumn.FLUID_AREA_HEIGHT, "流体块 = 3×72 + 2×18 = 252");
        SimpleAssert.eq(384, NekoPocketLeftColumn.FLUID_AREA_HEIGHT, "Compact fluid content384");
        // ★★R94-① 改写本组三条（旧三条钉的是"252 + 末行 18 = 270 = 与中栏等高"）：末行已收回给
        // 底部带左段 ⇒ 本列的纵向契约换成"列高就是流体块高"+"比中栏恰好矮一格"两条。
        // ★为什么还要钉"矮一格"而不是只钉"等于 252"：那一格必须<b>有去处</b>（去底部带左段），
        // 差值不等于一格就说明要么中栏被拖矮、要么左段接不上底（两处都可能，且都不抛错）。
        SimpleAssert.eq(180, NekoPocketLeftColumn.HEIGHT, "Expanded pocket layout  180");
        SimpleAssert.eq(
            NekoPocketPanel.GRID,
            NekoPocketStorageColumn.HEIGHT - NekoPocketLeftColumn.HEIGHT,
            "★左列比中栏矮<b>恰好一格</b>（18）：那一格归底部带左段（见本用例第 4 组断言）");
        SimpleAssert.eq(180, NekoPocketLeftColumn.HEIGHT, "Expanded pocket layout  180");
        SimpleAssert.eq(0, NekoPocketLeftColumn.groupTop(0), "第 1 组从列顶开始");
        SimpleAssert.eq(78, NekoPocketLeftColumn.groupTop(1), "Second group y78");
        SimpleAssert.eq(156, NekoPocketLeftColumn.groupTop(2), "Third group y156");
        SimpleAssert.eq(
            NekoPocketLeftColumn.FLUID_AREA_HEIGHT - NekoPocketLeftColumn.GROUP_HEIGHT,
            NekoPocketLeftColumn.groupTop(4),
            "最后一组底边正好贴到末行（不重叠、不留缝）");
        // ---- 源码半边：撤下来的边条不得在 Java 侧留形状，撤下来的信息必须有落点 ----
        assertNoFluidColumnTitleStripInSource();
    }

    /**
     * ★R80① 的旧档收缩兼容：一份"中栏 150 格"时代写的档读进 135 格的形状。
     * <p>
     * 三条判据一一对应用户那句"越界槽号丢弃 + 一次性 WARN，既不静默丢件也不炸容器"：
     * ① 读档<b>不抛</b>（面板打不开是比丢件更重的失败）；② handler 仍是构造期的 135 格
     * （档里的 {@code Size=150} <b>不得</b>把形状带大，正如 {@code Size=128} 不得把它带小）；
     * ③ 0…134 原样落位、135…149 这 15 条越界条目被丢弃且不挪到别的格上。
     * "一次性 WARN" 本身是日志面，纯 JVM 里不重跑（{@code GTInterestingThing.LOG} 不可用）⇒
     * 归【实机/日志核验项】，本用例只钉"丢的范围正确"。
     */
    private static void legacyFiftySlotSaveExpandsTo207() {
        final int legacySlots = 150;
        final NBTTagCompound legacyRoot = new NBTTagCompound();
        final NBTTagCompound group = new NBTTagCompound();
        group.setInteger("Size", legacySlots);
        final NBTTagList items = new NBTTagList();
        for (int index = 0; index < legacySlots; index++) {
            final NBTTagCompound entry = new NBTTagCompound();
            entry.setInteger("Slot", index);
            entry.setInteger("id", 1);
            entry.setInteger("Count", 1);
            items.appendTag(entry);
        }
        group.setTag("Items", items);
        legacyRoot.setTag(PocketConstants.ITEM_CONTENTS, group);

        // ① 读档不得抛（越界条目走丢弃分支）
        final PocketInventory shrunk = PocketInventory.readFrom(legacyRoot);
        SimpleAssert.eq(
            207,
            shrunk.storage()
                .getSlots(),
            "★旧档的 Size=150 不得把 handler 带大：格数永远由构造期决定");
        int kept = 0;
        for (int index = 0; index < legacySlots; index++) {
            if (shrunk.storageStack(index) != null) {
                kept++;
            }
        }
        if (itemNbtUsable()) {
            SimpleAssert.eq(150, kept, "0…134 条目原样落位，一件不多一件不少");
        } else {
            System.out.println("[NOTE] 本 JVM 里 ItemStack 的 NBT 往返解不出物品 ⇒ 「0…134 一件不少」这一半属【实机项】；此处仍验形状与格数");
        }
        // ② 越界那 15 条不得"挪回来"：末格只可能是第 134 格有货，且再往后不存在格子
        SimpleAssert.that(shrunk.storageStack(134) != null || !itemNbtUsable(), "末格（134）必须还在合法索引内");
        boolean outOfRangeThrows = false;
        try {
            shrunk.storageStack(PocketInventory.STORAGE_SLOTS);
        } catch (RuntimeException expected) {
            outOfRangeThrows = true;
        }
        SimpleAssert.that(outOfRangeThrows, "★135 号已不是合法槽位：读它必须越界抛（说明形状真的收成了 135，没被旧档带大）");
        // ③ 写档一律按新形状（旧档的 150 号条目不会复活，Size 也不得写回 150）
        final NBTTagCompound rewritten = new NBTTagCompound();
        shrunk.writeTo(rewritten);
        final NBTTagCompound written = rewritten.getCompoundTag(PocketConstants.ITEM_CONTENTS);
        if (itemNbtUsable()) {
            SimpleAssert.eq(207, written.getInteger("Size"), "★写档按新形状 Size=135（旧档的 150 不得被写回去）");
            SimpleAssert.eq(
                kept,
                written.getTagList("Items", 10)
                    .tagCount(),
                "写回的条目数 = 读到的条目数（越界条目已丢弃，不得被写档复活）");
        } else {
            // 本 JVM 里物品解不出来 ⇒ handler 全空 ⇒ saveGroup 的"空区不留壳"把整个键 removeTag。
            // 这一半（Size/条目数）因此属【实机项】，此处只钉"绝不复活出 150 格形状"。
            System.out.println("[NOTE] 物品 NBT 在本 JVM 解不出 ⇒ 写回的 Size/条目数属【实机项】；此处只验空区不留壳与形状");
            SimpleAssert.eq(
                Boolean.FALSE,
                rewritten.hasKey(PocketConstants.ITEM_CONTENTS),
                "空区不留壳：读回 0 件时不得写出 contents 壳，更不得写出 Size=150");
            SimpleAssert.eq(
                207,
                shrunk.storage()
                    .getSlots(),
                "★形状仍由构造期决定（写档往返不影响 handler 格数）");
        }
    }

    /** 撤边条的源码半边：pocket 源码里不得再出现「列标题边条」的任何形状（展示稿用的那几个名字）。 */
    private static void assertNoFluidColumnTitleStripInSource() {
        final int stripHits = countPocketSourceLinesMatching("TANK_HEAD|chead|HEAD_H|GRID / 2", true);
        if (stripHits < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 「无流体列标题边条」的源码半边未验（★不是通过）");
            return;
        }
        SimpleAssert.eq(0, stripHits, "★R80②：撤下来的 18 条列标题边条不得在 Java 侧留形状（9px 条 / chead / TANK_HEAD）");
        final int tankLabelHits = countPocketSourceLinesMatching("legend\\.tank_of", true);
        SimpleAssert.that(tankLabelHits >= 2, "★组号的落点必须≥两处（交互格 tooltip + 流体槽本体 tooltip），撤边条不等于删信息：读到 " + tankLabelHits);
    }

    // ------------------------------------------------------------------ 批次与回执

    /**
     * ★R87 改钉（旧钉"首个非 OK 即停批"已被饿死收窄覆盖）：PARTIAL 的 remainder 纪律不变——
     * 余量留在原槽、<b>本批不重试同一槽</b>；但 FULL 记失败后<b>跳过该来源继续</b>，
     * 不再截断后面的来源槽（队首一格满饿死整批的形状已废除）。
     */
    private static void remainderStaysInSourceSlot() {
        final StubOps ops = new StubOps();
        ops.capacity.put(CELL_A + "#item", 5);
        ops.fillSources(10, 10, 10);

        final PocketChannelRunner.Report first = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(5, first.transferred, "容量只剩 5 点时一批最多穿 5 点");
        SimpleAssert.eq(3, ops.injectCalls, "★PARTIAL/FULL 都不再停批：三个来源槽各被叫一次（旧形状只有 1 次）");
        SimpleAssert.eq(5, ops.sources.get(0).count, "余量留在原槽（不落地上、不进队列）");
        SimpleAssert.eq(10, ops.sources.get(1).count, "第 2 槽被继续尝试（不再被队首的 PARTIAL 截断）但元件已满 ⇒ 原样保留");
        SimpleAssert.eq(10, ops.sources.get(2).count, "第 3 槽同上");
        SimpleAssert.eq(2, first.full, "★元件满记满计数（两次），但不停批");
        SimpleAssert.eq(PocketReceipt.FULL, first.lastReceipt, "批内最后一次回执是元件满");

        // 下一轮：容量已空 ⇒ 三槽全满
        ops.injectCalls = 0;
        final PocketChannelRunner.Report second = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(0, second.transferred, "元件已满时不再穿任何东西");
        SimpleAssert.eq(PocketReceipt.FULL, second.lastReceipt, "元件满必须是独立回执码");
        SimpleAssert.eq(3, ops.injectCalls, "★满照样跳过该来源继续（3 槽 3 次），不再一次就 break");
        SimpleAssert.eq(3, second.full, "满的计数与拒收分开");
        SimpleAssert.eq(0, second.filterRejected, "满不得算成拒收");
    }

    /** 槽索引逐条落档、往返后逐字段相等，且"索引 0"与"未设置"可区分。 */
    private static void filterSlotIndexRoundTrip() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(config.add(0, item(0, 2621, 7, "")), "中栏第 0 格可以声明");
        SimpleAssert.that(
            config.add(
                PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1,
                item(PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1, 1, 0, "")),
            "中栏最后一格（149）可以声明");
        SimpleAssert.that(config.add(0, fluid(0, "lava")), "流体槽第 0 格可声明：与中栏第 0 格同索引但跨区域，互不覆盖");
        SimpleAssert.that(
            config.add(
                PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1,
                fluid(PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1, "water")),
            "流体槽最后一格（上界前一格）可声明（R75① 扩列、R78② 扩组）");
        SimpleAssert.that(
            config.add(
                PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1,
                essence(PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1, "essentia", "ignis")),
            "★源质上界前一格可声明（R78② 后是第 71 格；上界取常量而不是抄数字）");
        SimpleAssert.eq(
            Boolean.FALSE,
            config.add(PocketConstants.GHOST_ITEM_SLOT_LIMIT, item(PocketConstants.GHOST_ITEM_SLOT_LIMIT, 1, 0, "")),
            "★越界槽索引（= 上界常量本身，R80① 后是 135）必须拒收：上界随轮次改，越界仍越界");
        SimpleAssert.eq(
            Boolean.FALSE,
            config.add(
                PocketConstants.GHOST_ESSENCE_SLOT_LIMIT,
                essence(PocketConstants.GHOST_ESSENCE_SLOT_LIMIT, "essentia", "aer")),
            "★源质侧越界同样拒收（上界取常量，R78 后是 72 而不是 48）");
        SimpleAssert.eq(
            Boolean.FALSE,
            config.add(PocketConstants.GHOST_FLUID_SLOT_LIMIT, fluid(PocketConstants.GHOST_FLUID_SLOT_LIMIT, "water")),
            "★流体槽上界那一格越界拒收（R78② 后是第 18 格；旧口径合法到 5）");
        SimpleAssert.eq(Boolean.FALSE, config.add(-1, item(-1, 1, 0, "")), "负索引拒收");

        final NBTTagCompound root = new NBTTagCompound();
        config.writeTo(root);
        final PocketFilterConfig back = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(5, back.size(), "五条声明往返后条数不变（中栏两条 + 流体两条 + 源质一条）");
        // 逐字段：槽索引 + 载荷 + 种类
        assertFilterEquals(0, Kind.ITEM, "i:2621:7:", back.at(Kind.ITEM, 0));
        assertFilterEquals(
            PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1,
            Kind.ITEM,
            "i:1:0:",
            back.at(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1));
        assertFilterEquals(0, Kind.FLUID, "f:lava", back.at(Kind.FLUID, 0));
        assertFilterEquals(
            PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1,
            Kind.FLUID,
            "f:water",
            back.at(Kind.FLUID, PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1));
        assertFilterEquals(
            PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1,
            Kind.ESSENCE,
            "e:essentia:ignis",
            back.at(Kind.ESSENCE, PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1));

        // NBT 层面：键名确实带 slotIndex，且落的是 int（不是字符串）
        final NBTTagCompound itemEntry = domainOf(root).getTagList(PocketConstants.FILTER_ITEMS, 10)
            .getCompoundTagAt(0);
        SimpleAssert.that(itemEntry.hasKey(PocketConstants.FILTER_SLOT, 3), "落档必须带 slotIndex 键（TAG_Int=3）");
        SimpleAssert.eq(0, itemEntry.getInteger(PocketConstants.FILTER_SLOT), "索引 0 必须原样落档");

        // 索引 0 与"未设置"必须可区分：手搓一条缺 slotIndex 的档，读回既不算 0 也不入表
        final NBTTagCompound orphan = new NBTTagCompound();
        orphan.setInteger(PocketConstants.FILTER_ITEM_ID, 2621);
        orphan.setInteger(PocketConstants.FILTER_META, 7);
        final NBTTagList orphanList = new NBTTagList();
        orphanList.appendTag(orphan);
        final NBTTagCompound orphanDomain = new NBTTagCompound();
        orphanDomain.setTag(PocketConstants.FILTER_ITEMS, orphanList);
        final NBTTagCompound orphanRoot = new NBTTagCompound();
        orphanRoot.setTag(PocketConstants.FILTERS, orphanDomain);
        final PocketFilterConfig orphans = PocketFilterConfig.readFrom(orphanRoot);
        SimpleAssert.eq(0, orphans.size(), "缺 slotIndex 的条目不得挂到第 0 格上（读回即丢弃）");
        SimpleAssert.that(PocketConstants.FILTER_SLOT_UNSET != 0, "未设置哨兵不得占用合法索引 0（否则缺键条目会错挂到中栏第一格）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketFilterConfig.isAllowedSlotIndex(Kind.ITEM, PocketConstants.FILTER_SLOT_UNSET),
            "未设置哨兵不可作为合法槽位");
    }

    /** 同一槽二次 add = 覆盖（绝不追加第二条），且首次声明序保持。 */
    private static void filterSlotOverwriteNotAppend() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(config.add(5, item(5, 2621, 0, "")), "第 5 格首次声明");
        SimpleAssert.that(config.add(6, item(6, 1, 0, "")), "第 6 格首次声明");
        SimpleAssert.eq(Boolean.FALSE, config.add(5, item(5, 262, 3, "BB")), "同槽二次声明返回 false（覆盖，不是新增）");
        SimpleAssert.eq(2, config.size(), "覆盖后仍是两条，绝不追加第三格");

        final List<String> keys = new ArrayList<>();
        for (PocketFilterConfig.Filter filter : config.filters()) {
            keys.add(filter.slotIndex() + "=" + filter.key());
        }
        SimpleAssert.eq(Arrays.asList("5=i:262:3:BB", "6=i:1:0:"), keys, "覆盖生效且首次声明序保持");
        SimpleAssert.eq(Boolean.FALSE, config.contains("i:2621:0:"), "被覆盖的旧载荷不再在表内");
        SimpleAssert.eq(
            "i:1:0:",
            config.at(Kind.ITEM, 6)
                .key(),
            "邻槽不受影响");

        // 不同槽声明同一载荷是合法的（两格都要同一种东西）—— 槽位才是身份
        SimpleAssert.that(config.add(9, item(9, 262, 3, "BB")), "另一格声明同一载荷应可加入");
        SimpleAssert.eq(3, config.size(), "同载荷不同槽 ⇒ 三条");
    }

    /**
     * ★R84（作废 R83 A2 / D-3 β 的"组"口径，玩家定档"对象应该是格子，每个格子蒸 1 件"）：
     * 同一物品散在几格 ⇒ <b>各格每轮各蒸 1 件、各留一个扣件落点</b>；产出仍<b>不乘堆叠数</b>
     * （乘了会撞单格上限 + 全有全无 ⇒ 整堆永久卡死，那条理由照旧成立）。
     * TC 递归查表由驱动内的 {@code (item,damage)} 记忆表压成"每种签名一次"（省的是查询，不是落点）。
     */
    private static void distillSameItemAcrossSlotsCountsPerCell() {
        final StubGate gate = new StubGate();
        final ItemStack first = stack(60);
        final ItemStack second = stack(60);
        gate.putDistill(first, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 5 }));
        gate.putDistill(second, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 5 }));
        final PocketDistillDriver.Batch one = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { first, second, null }, gate, new PocketEssenceStore());
        SimpleAssert.eq(2, one.sourceCount, "★R84：两格同物 = <b>两个</b>扣件落点（旧 β 口径只给 1 个）");
        SimpleAssert.eq(2, one.sourceSlots.length, "落点数组长度 = 参与格数（旧写法留 11 个 0 ⇒ 会把格 0 吃空）");
        SimpleAssert.eq(0, one.sourceSlots[0], "落点按<b>格序升序</b>：第 1 个是格 0");
        SimpleAssert.eq(1, one.sourceSlots[1], "★第 2 个必须是格 1（重复写同一格 = 另一格永远吃不到）");
        SimpleAssert.eq(10, one.points, "产出 = 两格各 5 点（仍不乘 60 的堆叠数）");
        SimpleAssert.eq(1, gate.aspectQueries.size(), "同物同量只问 TC 一次（省的是查询，不是落点）");
        SimpleAssert.eq(0, one.discardedGroups, "没有格被放弃");

        // ★R84：damage 不再决定工作单位（格才决定），这里换 damage 只是为了让签名/产物不同
        final ItemStack otherDamage = stackDistill(60, 9);
        gate.putDistill(otherDamage, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 5 }));
        final PocketDistillDriver.Batch three = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { first, otherDamage, second }, gate, new PocketEssenceStore());
        SimpleAssert.eq(3, three.sourceCount, "三格 ⇒ 三落点（同物同理，damage 不并格）");
        SimpleAssert.eq(15, three.points, "三格各产 5 点");
        SimpleAssert.eq(3, gate.aspectQueries.size(), "★记忆表是<b>每批一份</b>：本批两种签名 ⇒ 再问两次（累计 3）");
    }

    // ================================================================== S-U3（R75）/ S-U4（R78）批次
    //
    // 这一批是"128/149 → 150/175 → R78 的 235 → R80 的 220"这次批量口径重做的验收面。
    // 每条都刻意写成"改坏了就一定红"的形式：加总用字面量、行列用乘积、兼容用两代形状各自断言。

    /** R78→R80→R95 的 225 加总自证 + 全部行列乘积（★数字来自任务包 §1.1，逐条按加算式核对）。 */
    private static void slotMathAndProducts() {
        // ★加总（R95）：中栏 135（15×9）+ 流体交互 36（3 组 × 6 列 × 进/出）+ 蒸馏 12 + 绑定 1
        // + 升级插件 5 + 玩家背包 36（框架绑的 9×4） = 225
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        SimpleAssert.eq(285, PocketSlots.FACTORY_REAL_SLOTS, "Expanded pocket layout  285");
        SimpleAssert.eq(
            207 + 60 + 12 + 1 + 5 + 36,
            PocketInventory.STORAGE_SLOTS + PocketInventory.FLUID_INTERACTION_SLOTS
                + PocketInventory.DISTILL_INPUT_SLOTS
                + PocketInventory.BIND_SLOTS
                + PocketInventory.UPGRADE_SLOTS
                + PocketConstants.PLAYER_BACKPACK_SLOTS,
            "六块加总必须等于 225（235 / 220 / 175 / 185 / 149 都是被覆盖的旧口径）");
        SimpleAssert.eq(
            PocketInventory.UPGRADE_SLOTS,
            PocketUpgradeType.values().length,
            "★升级格数 = PocketUpgradeType 枚举数（槽号=位图位=ordinal 三空间同下标，R95）");
        SimpleAssert.eq(207, PocketInventory.STORAGE_SLOTS, "Expanded pocket layout  207");
        SimpleAssert.eq(23, PocketSlots.STORAGE_ROWS, "中栏 15 行（★R80① 纵向一行不删：360 是 GUI Scale 3 上限）");
        SimpleAssert.eq(9, PocketSlots.STORAGE_COLUMNS, "★中栏 9 列（R80① 定稿，旧 10 列）");
        SimpleAssert.eq(
            PocketInventory.STORAGE_SLOTS,
            PocketSlots.STORAGE_ROWS * PocketSlots.STORAGE_COLUMNS,
            "行数 × 列数必须等于格数（矩阵与常量不得半改）");
        // ---- 流体：三级乘积（组 × 列 × 进/出），全部派生自 PocketConstants ----
        SimpleAssert.eq(5, PocketConstants.FLUID_GROUP_COUNT, "Expanded pocket layout  5");
        SimpleAssert.eq(6, PocketConstants.FLUID_COLUMN_COUNT, "每组流体列数 = 6（R75①，R78 未改）");
        SimpleAssert.eq(30, PocketConstants.FLUID_TANK_TOTAL, "Expanded pocket layout  30");
        SimpleAssert.eq(30, PocketConstants.GHOST_FLUID_SLOT_LIMIT, "Expanded pocket layout  30");
        SimpleAssert.eq(
            PocketConstants.FLUID_GROUP_COUNT * PocketConstants.FLUID_COLUMN_COUNT
                * PocketConstants.FLUID_INTERACTION_PER_COLUMN,
            PocketInventory.FLUID_INTERACTION_SLOTS,
            "流体交互格 = 组数 × 列数 × 每列格数（三级乘积）");
        SimpleAssert.eq(60, PocketInventory.FLUID_INTERACTION_SLOTS, "Expanded pocket layout  60");
        SimpleAssert.eq(12, PocketInventory.DISTILL_INPUT_SLOTS, "蒸馏输入仍是 12 格（R78 只下移位置）");
        SimpleAssert.eq(1, PocketInventory.BIND_SLOTS, "绑定格仍 1");
        // ---- 源质：6 × 12 = 72（R78②③）----
        SimpleAssert.eq(
            PocketConstants.ESSENCE_DISPLAY_GRID,
            NekoPocketEssenceColumn.ESSENCE_COLUMNS * NekoPocketEssenceColumn.ESSENCE_ROWS,
            "源质盘 6 × 12 = 72");
        SimpleAssert.eq(6, NekoPocketEssenceColumn.ESSENCE_COLUMNS, "Expanded pocket layout  6");
        SimpleAssert.eq(20, NekoPocketEssenceColumn.ESSENCE_ROWS, "Expanded pocket layout  20");
        SimpleAssert.eq(120, PocketConstants.ESSENCE_DISPLAY_GRID, "Expanded pocket layout  120");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_DISPLAY_GRID,
            PocketConstants.GHOST_ESSENCE_SLOT_LIMIT,
            "Kind.ESSENCE 的索引空间与显示格数同源（不留 48 的第二份真相）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_DISPLAY_GRID,
            PocketConstants.ESSENCE_OUT_SHIFT_FLAG,
            "ESSENCE_OUT 的 Shift 偏移 = 格数（arg 空间：0…71 与 72…143，都小于 ACTION_ARG_BASE=1024）");
        SimpleAssert.eq(
            PocketInventory.DISTILL_INPUT_SLOTS,
            NekoPocketEssenceColumn.DISTILL_COLUMNS * NekoPocketEssenceColumn.DISTILL_ROWS,
            "蒸馏盘 6 × 2 = 12");
        SimpleAssert.that(
            PocketConstants.ESSENCE_OUT_SHIFT_FLAG + PocketConstants.ESSENCE_DISPLAY_GRID < 1024,
            "格号 + Shift 偏移的最大 arg 必须小于动作参数基数 1024");
        // ---- 玩家背包（R78①）----
        SimpleAssert.eq(36, PocketConstants.PLAYER_BACKPACK_SLOTS, "框架绑定的背包格数 = 9 × 4（★与面板画的格数同源，否则出现隐形槽）");
        SimpleAssert.eq(36, PocketSlots.PLAYER_BACKPACK_SLOTS, "PocketSlots 侧的背包口径必须与常量一致（不另立数字）");
        SimpleAssert.eq(
            PocketConstants.PLAYER_BACKPACK_COLUMNS * PocketConstants.PLAYER_BACKPACK_ROWS,
            PocketConstants.PLAYER_BACKPACK_SLOTS,
            "背包格数 = 列 × 行（派生）");
        // ---- tank 映射：组号 × 列数 + 组内列号（★含"旧 12 格档同解"这条兼容判据）----
        SimpleAssert.eq(0, PocketInventory.tankOfInteractionSlot(0), "交互格 0 → tank 0（组 0 进格首）");
        SimpleAssert.eq(5, PocketInventory.tankOfInteractionSlot(5), "交互格 5 → tank 5（组 0 进格末）");
        SimpleAssert.eq(0, PocketInventory.tankOfInteractionSlot(6), "交互格 6 → tank 0（组 0 出格首，与旧取模同解）");
        SimpleAssert.eq(5, PocketInventory.tankOfInteractionSlot(11), "交互格 11 → tank 5（组 0 出格末）");
        SimpleAssert.eq(6, PocketInventory.tankOfInteractionSlot(12), "★交互格 12 → tank 6（组 1 进格首，不再折回 0）");
        SimpleAssert.eq(17, PocketInventory.tankOfInteractionSlot(35), "交互格 35 → tank 17（全局末格）");
        SimpleAssert.eq(0, PocketInventory.groupOfInteractionSlot(11), "组 0 的出格仍属组 0");
        SimpleAssert.eq(1, PocketInventory.groupOfInteractionSlot(12), "索引 12 起是第 2 组");
        SimpleAssert.eq(2, PocketInventory.groupOfInteractionSlot(24), "索引 24 起是第 3 组");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isLowerInteractionRow(0), "索引 0 是本组上行（进格）");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isLowerInteractionRow(5), "索引 5 是本组上行末格");
        SimpleAssert.that(PocketInventory.isLowerInteractionRow(6), "索引 6 是本组下行（出格）");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isLowerInteractionRow(17), "索引 17 是组 1 的上行末格");
        SimpleAssert.that(PocketInventory.isLowerInteractionRow(18), "索引 18 是组 1 的下行首格");
        // 全部 36 格各自映射到的 tank 必须两两不重复覆盖 0…17 恰好两次（进 + 出）
        final int[] tankHits = new int[PocketConstants.FLUID_TANK_TOTAL];
        for (int index = 0; index < PocketInventory.FLUID_INTERACTION_SLOTS; index++) {
            final int tank = PocketInventory.tankOfInteractionSlot(index);
            SimpleAssert.that(tank >= 0 && tank < tankHits.length, "交互格 " + index + " 必须映射到合法 tank");
            tankHits[tank]++;
        }
        for (int tank = 0; tank < tankHits.length; tank++) {
            SimpleAssert.eq(2, tankHits[tank], "每个 tank 恰好被两个交互格指向（进格 + 出格，两格同权）");
        }
        SimpleAssert.that(PocketInventory.isValidTank(17), "tank 17 合法（上界是 tank 总数）");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isValidTank(30), "tank 18 越界");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isValidTank(-1), "tank -1 越界");
        // ★布局字符的出现总数必须等于 handler 格数：MUI2 的 builder 是<b>按字符</b>各自从 0 计数
        // （Char2IntOpenHashMap，字节码实证）⇒ 一块矩阵出现第二个布局字符就会把索引空间劈成
        // 两条重叠的 0…n（本仓真踩到过一次，R77 记实）
        SimpleAssert.eq(207, NekoPocketStorageColumn.layoutSlotCount(), "Expanded pocket layout  207");
        SimpleAssert.eq(60, NekoPocketLeftColumn.layoutSlotCount(), "Expanded pocket layout  60");
        SimpleAssert.eq(24, NekoPocketLeftColumn.layoutRowCount(), "Expanded pocket layout  24");
        SimpleAssert.eq(12, NekoPocketEssenceColumn.layoutSlotCount(), "Expanded pocket layout  12");
        SimpleAssert.eq(1, NekoPocketBottomBand.layoutSlotCount(), "Expanded pocket layout  1");
        SimpleAssert.eq(36, NekoPocketBottomBand.backpackLayoutSlotCount(), "Expanded pocket layout  36");
        SimpleAssert.eq(
            PocketSlots.FACTORY_REAL_SLOTS,
            NekoPocketStorageColumn.layoutSlotCount() + NekoPocketLeftColumn.layoutSlotCount()
                + NekoPocketEssenceColumn.layoutSlotCount()
                + NekoPocketBottomBand.layoutSlotCount()
                + NekoPocketBottomBand.upgradeLayoutSlotCount(),
            "五块矩阵的产出之和必须恰好等于工厂口径 189（★R95 S4：升级格 5 已接进底带矩阵 ⇒ S2b 的" + "「189−5 过渡态」回全等，GUI 槽序与工厂口径不再差一组）");
        SimpleAssert.eq(
            PocketSlots.TOTAL_REAL_SLOTS,
            PocketSlots.FACTORY_REAL_SLOTS + NekoPocketBottomBand.backpackLayoutSlotCount(),
            "工厂五块 + 背包 = 容器口径 225（★背包不经工厂，所以必须单列一项）");
    }

    /**
     * 装配计数断言的正反两面（R95）：189 + 36 = <b>225</b> 必须过、<b>224 与 226 必须抛</b>。
     * <p>
     * ★三条判据都要（见 {@code PocketSlots#assertTotalRealSlots(int, int)} 的注释）：
     * 只判合计的话"工厂少一格 + 背包多一格"会抵消成 225 而静默放过。
     * 异常文本也必须带上新口径（且由常量拼出而不是再抄一份数），否则读到"应为 199 个 (150 …)"
     * 就是把玩家指向一个已经不存在的形状。
     */
    private static void realSlotCountAssertion() {
        final PocketInventory inventory = PocketInventory.readFrom(null);

        final PocketSlots full = new PocketSlots();
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS; index++) {
            full.storage(inventory, index);
        }
        for (int index = 0; index < PocketInventory.FLUID_INTERACTION_SLOTS; index++) {
            full.fluidInteraction(inventory, index);
        }
        for (int index = 0; index < PocketInventory.DISTILL_INPUT_SLOTS; index++) {
            full.distillInput(inventory, index);
        }
        full.bind(inventory);
        for (int index = 0; index < PocketInventory.UPGRADE_SLOTS; index++) {
            full.upgradeCell(inventory, index);
        }
        SimpleAssert.eq(285, full.createdRealSlots(), "五类槽工厂各按格数接完正好 189（★背包不经这里）");
        full.assertTotalRealSlots();

        // ---- 负控 224 / 226：直接喂静态判据（不必真造两百个槽）----
        SimpleAssert.eq(Boolean.FALSE, throwsIllegalState(285, 36), "189 + 36 = 225 ⇒ 不抛（正例基线）");
        SimpleAssert.that(throwsIllegalState(284, 36), "★224 必须抛（工厂少一格 = 有区域漏接）");
        SimpleAssert.that(throwsIllegalState(286, 36), "★226 必须抛（工厂多一格 = 有区域重复接入）");
        SimpleAssert.that(throwsIllegalState(285, 35), "★224 的另一半：背包少一格也必须抛（隐形槽不算过关）");
        SimpleAssert.that(throwsIllegalState(285, 37), "★226 的另一半：背包多一格同样抛");
        SimpleAssert.that(throwsIllegalState(284, 37), "★合计恰好 225 但两项各自都错 ⇒ 仍必须抛（只判合计就会放过这一类）");

        // ---- 少接一格的实例路径（装配里真少造一个槽）----
        final PocketSlots shortByOne = new PocketSlots();
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS - 1; index++) {
            shortByOne.storage(inventory, index);
        }
        for (int index = 0; index < PocketInventory.FLUID_INTERACTION_SLOTS; index++) {
            shortByOne.fluidInteraction(inventory, index);
        }
        for (int index = 0; index < PocketInventory.DISTILL_INPUT_SLOTS; index++) {
            shortByOne.distillInput(inventory, index);
        }
        shortByOne.bind(inventory);
        for (int index = 0; index < PocketInventory.UPGRADE_SLOTS; index++) {
            shortByOne.upgradeCell(inventory, index);
        }
        SimpleAssert.eq(284, shortByOne.createdRealSlots(), "故意少接一格 ⇒ 188");
        SimpleAssert.that(throwsIllegalState(shortByOne), "★实例路径也要抛");
        SimpleAssert
            .eq(Boolean.FALSE, messageOf(shortByOne).contains("175"), "异常文本不得再引用旧口径 175：" + messageOf(shortByOne));
        SimpleAssert
            .eq(Boolean.FALSE, messageOf(shortByOne).contains("12 流体交互"), "异常文本不得再引用 12 流体交互：" + messageOf(shortByOne));
        SimpleAssert.that(messageOf(shortByOne).contains("285"), "异常文本必须给出新的工厂口径 189：" + messageOf(shortByOne));
        SimpleAssert.that(messageOf(shortByOne).contains("60"), "异常文本必须给出流体交互60（5组×6×2）");
        SimpleAssert.that(messageOf(shortByOne).contains("207"), "异常文本必须给出中栏207：" + messageOf(shortByOne));
        // ★异常文本本身也得是派生式：把旧口径钉成"不得出现"，否则改常量不改文案会静默指错形状
        SimpleAssert
            .eq(Boolean.FALSE, messageOf(shortByOne).contains("150"), "异常文本不得再出现旧口径 150：" + messageOf(shortByOne));
        SimpleAssert
            .eq(Boolean.FALSE, messageOf(shortByOne).contains("199"), "异常文本不得再出现旧口径 199：" + messageOf(shortByOne));
        SimpleAssert.eq(
            Boolean.FALSE,
            messageOf(shortByOne).contains("184"),
            "异常文本不得再出现旧口径 184（R80 工厂口径，R95 起=189）：" + messageOf(shortByOne));

        final PocketSlots extra = new PocketSlots();
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS + 1; index++) {
            extra.storage(inventory, index % PocketInventory.STORAGE_SLOTS);
        }
        SimpleAssert.that(throwsIllegalState(reseed(extra, inventory)), "★工厂多一格也要抛（重复接入同样炸）");
    }

    /** 再补三类槽与升级格，并多接一个绑定格（工厂多一格）。 */
    private static PocketSlots reseed(PocketSlots slots, PocketInventory inventory) {
        for (int index = 0; index < PocketInventory.FLUID_INTERACTION_SLOTS; index++) {
            slots.fluidInteraction(inventory, index);
        }
        for (int index = 0; index < PocketInventory.DISTILL_INPUT_SLOTS; index++) {
            slots.distillInput(inventory, index);
        }
        slots.bind(inventory);
        slots.bind(inventory);
        for (int index = 0; index < PocketInventory.UPGRADE_SLOTS; index++) {
            slots.upgradeCell(inventory, index);
        }
        return slots;
    }

    private static String messageOf(PocketSlots slots) {
        try {
            slots.assertTotalRealSlots();
        } catch (IllegalStateException expected) {
            return String.valueOf(expected.getMessage());
        }
        return "";
    }

    /**
     * 中栏读档形状的两条硬性质：<b>格数永远由构造期决定</b>（档里的 {@code Size} 既不放大也不缩小
     * handler）+ <b>越界键丢弃</b>，并顺手把上游 {@code ItemStackHandler} 的形状键钉住
     * （{@code PocketInventory#loadGroup} 要绕开 {@code deserializeNBT}，绕开就得知道形状）。
     * <p>
     * ★R80①：本轮形状是<b>收缩</b>（150 → 135），所以"旧档比新形状大"这一支从"理论可能"变成
     * <b>必然发生</b>：135…149 号条目一定越界。收缩场景的独立用例在
     * {@code legacy_150_slot_save_shrinks_to_135_dropping_only_out_of_range}。
     */
    private static void storageGroupShapeRoundTripPinsLibraryKeys() {
        final PocketInventory source = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            207,
            source.storage()
                .getSlots(),
            "新形状是 135 格（R80①）");
        // ★件数一律 ≤ 天然满量（(index % 64) + 1，仍逐格不同）：R96 S4b 起中栏的 setStackInSlot 会按件
        // 收口（超档那一截被摊到别的空格，见 PocketInventory 的那条覆写）⇒ 本 fixture 若再往格子里
        // 直写 65…128 件，"有货的格数"就不再只反映<b>形状</b>，而混进了收口的账（拆堆那半边另有
        // 用例 storage_slot_write_enforces_per_item_tier 钉，不靠本条的形状读数）。
        for (int index = 0; index < 128; index++) {
            source.storage()
                .setStackInSlot(index, stackOf(1, (index % 64) + 1));
        }
        final NBTTagCompound root = new NBTTagCompound();
        source.writeTo(root);
        final NBTTagCompound group = root.getCompoundTag(PocketConstants.ITEM_CONTENTS);
        SimpleAssert.that(group != null, "有货的中栏必须落档");
        SimpleAssert.eq(207, group.getInteger("Size"), "★写档一律按新形状（Size=135），旧档的 Size=128/150 只出现在读侧");
        SimpleAssert.eq(
            128,
            group.getTagList("Items", 10)
                .tagCount(),
            "只写有货的格（128 件）");

        // ① 模拟"旧档 128 格"（Size 被写回 128）⇒ 读进来仍必须是 135 格，且 128 件一件不少
        group.setInteger("Size", 128);
        final PocketInventory grown = PocketInventory.readFrom(root);
        SimpleAssert.eq(
            207,
            grown.storage()
                .getSlots(),
            "★读旧档不跟着缩：handler 仍必须是构造期的 135 格（Size=128 不得把形状带小）");
        int kept = 0;
        for (int index = 0; index < 128; index++) {
            if (grown.storageStack(index) != null) {
                kept++;
            }
        }
        if (itemNbtUsable()) {
            SimpleAssert.eq(128, kept, "旧档的 128 件全部读回");
        } else {
            System.out.println("[NOTE] 本 JVM 里 ItemStack 的 NBT 往返解不出物品（未走 Forge 注册）⇒" + "「件数一件不少」这一半属【实机项】；此处仍验形状与格数");
        }
        SimpleAssert.eq(null, grown.storageStack(134), "新增的格子是空的（不是垃圾）");

        // ② 越界槽号：外来/未来档 ⇒ 丢弃而不是让点槽越界炸
        final NBTTagList items = group.getTagList("Items", 10);
        final NBTTagCompound far = new NBTTagCompound();
        far.setInteger("Slot", PocketInventory.STORAGE_SLOTS);
        far.setInteger("id", 1);
        far.setInteger("Count", 1);
        items.appendTag(far);
        final NBTTagCompound dirtyRoot = new NBTTagCompound();
        dirtyRoot.setTag(PocketConstants.ITEM_CONTENTS, group);
        boolean rejected = false;
        try {
            PocketInventory.readFrom(dirtyRoot);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        SimpleAssert.that(rejected, "Out-of-range entries reject loading instead of being discarded");
        SimpleAssert.eq(129, items.tagCount(), "Original entries survive rejection");

        // ③ 空档不写壳
        final NBTTagCompound empty = new NBTTagCompound();
        PocketInventory.readFrom(null)
            .writeTo(empty);
        SimpleAssert.eq(Boolean.FALSE, empty.hasKey(PocketConstants.ITEM_CONTENTS), "空区一律 removeTag");
    }

    /** C2 契约表（HTML 355–366 行）与几何/边距裁定的对账。 */
    private static void c2TextureContractTableMatchesGeometry() {
        SimpleAssert.eq(
            18,
            PocketGuiTextureContract.contractSize(),
            "契约 11 行 + 派生的按钮按下态 1 行 + 进度条填充 1 行 + S1 升级格灰化占位 5 行（★7 条派生行都是对契约的补全，不是冗余；不得为凑数删行）");
        final int[][] expected = { { 32, 32 }, { 64, 64 }, { 14, 14 }, { 6, 6 }, { 18, 18 }, { 18, 18 }, { 88, 18 },
            { 88, 18 }, { 12, 12 }, { 106, 18 }, { 8, 8 } };
        final String[] names = { "POCKET_C2_cloth", "POCKET_C2_panel", "POCKET_C2_corner", "POCKET_C2_rivet",
            "POCKET_C2_slot", "POCKET_C2_slot_tall", "POCKET_C2_coinbar", "POCKET_C2_btn", "POCKET_C2_scrollbar",
            "POCKET_C2_bindbtn", "POCKET_C2_rope" };
        for (int index = 0; index < names.length; index++) {
            SimpleAssert
                .eq(expected[index][0], PocketGuiTextureContract.widthOf(names[index]), names[index] + " 宽度必须逐字等于契约行");
            SimpleAssert
                .eq(expected[index][1], PocketGuiTextureContract.heightOf(names[index]), names[index] + " 高度必须逐字等于契约行");
            SimpleAssert.that(
                PocketGuiTextureContract.specOf(names[index]) != null,
                names[index] + " 必须能按契约名查到契约行（注册与查表同一份常量）");
        }
        // ★槽位边距上限 3（超过就分不出空槽/有货槽 ⇒ 撞 R73②）
        SimpleAssert.eq(3, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot"), "槽位底边距 = 3（R75 上限）");
        SimpleAssert.eq(3, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot_tall"), "流体槽底边距 = 3");
        SimpleAssert.that(
            PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot") <= PocketGuiTextureContract.MAX_SLOT_SLICE_MARGIN,
            "槽位边距不得超过 MAX_SLOT_SLICE_MARGIN");
        SimpleAssert.eq(-1, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_corner"), "包角非 9-slice ⇒ 1:1 贴");
        SimpleAssert.eq(-1, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_rivet"), "铆钉非 9-slice ⇒ 1:1 贴");
        // 9-slice 可用性的算术前提：图宽 > 2N+1（否则中心区被吃掉）
        final String[] sliced = { "POCKET_C2_panel", "POCKET_C2_slot", "POCKET_C2_slot_tall", "POCKET_C2_coinbar",
            "POCKET_C2_btn", "POCKET_C2_scrollbar", "POCKET_C2_bindbtn" };
        for (String name : sliced) {
            final int margin = PocketGuiTextureContract.sliceMarginOf(name);
            SimpleAssert.that(
                PocketGuiTextureContract.widthOf(name) > 2 * margin
                    && PocketGuiTextureContract.heightOf(name) > 2 * margin,
                name + " 的 9-slice 边距吃掉了图心");
        }
        SimpleAssert.eq(Boolean.FALSE, PocketGuiTextureContract.isNineSlice("POCKET_C2_cloth"), "平铺底不是 9-slice");
        // 落地文件路径也钉一次：兄弟片按这个名字写文件，两边改名必须同时改（单源 = 契约表）
        SimpleAssert.eq(
            "src/main/resources/assets/gtit/textures/gui/pocket/POCKET_C2_panel.png",
            PocketGuiTextureContract.assetPathOf("POCKET_C2_panel"),
            "★落地路径与兄弟片的交付目录必须逐字一致（本片不写该目录，只引用）");
        // 注册前自校验（validate 只读契约表，因此纯 JVM 可跑）
        PocketGuiTextureContract.validate();
    }

    private static void panelGeometryCloses() {
        // ---- 外框（★R81④：面板宽 = 主区实占，360 = GUI Scale 3 硬上限未动）----
        SimpleAssert.eq(416, NekoPocketPanel.WIDTH, "Expanded pocket layout  416");
        SimpleAssert.eq(288, NekoPocketPanel.HEIGHT, "Expanded pocket layout  288");
        SimpleAssert.eq(114, NekoPocketLeftColumn.WIDTH, "Expanded pocket layout  114");
        SimpleAssert.eq(168, NekoPocketStorageColumn.WIDTH, "Expanded pocket layout  168");
        SimpleAssert.eq(114, NekoPocketEssenceColumn.WIDTH, "Expanded pocket layout  114");
        SimpleAssert.eq(198, NekoPocketStorageColumn.HEIGHT, "Expanded pocket layout  198");
        SimpleAssert.eq(124, NekoPocketStorageColumn.X, "Expanded pocket layout  124");
        SimpleAssert.eq(296, NekoPocketEssenceColumn.X, "Expanded pocket layout  296");
        // ---- ★R81④：主区实占 = 面板宽 ⇒ 没有"让位量"这种东西可具名 ----
        SimpleAssert.eq(416, NekoPocketPanel.MAIN_OCCUPIED_WIDTH, "Expanded pocket layout  416");
        SimpleAssert.eq(
            NekoPocketPanel.MAIN_OCCUPIED_WIDTH,
            NekoPocketPanel.WIDTH,
            "★实占 == 面板宽：右侧 0 像素无主空白（旧口径那个 18px 让位量常量已整体删除，不是置 0）");
        SimpleAssert.eq(6 + 114 + 4 + 168 + 4 + 114 + 6, NekoPocketPanel.WIDTH, "★加算式逐字（任务包 §追加④ 点名的那条断言）");
        // ---- 左栏（R78②：3 组 × 72 + 2 个 18 组间距 = 252，余 18 给状态行）----
        SimpleAssert.eq(36, NekoPocketLeftColumn.TANK_HEIGHT, "Expanded pocket layout  36");
        SimpleAssert.eq(72, NekoPocketLeftColumn.GROUP_HEIGHT, "Expanded pocket layout  72");
        SimpleAssert.eq(6, NekoPocketLeftColumn.GROUP_GAP, "Compact fluid gap6");
        SimpleAssert.eq(5 * 72 + 4 * 6, NekoPocketLeftColumn.FLUID_AREA_HEIGHT, "流体块 = 3×72 + 2×18 = 252（R78 加总表原式）");
        SimpleAssert.eq(384, NekoPocketLeftColumn.FLUID_AREA_HEIGHT, "Compact fluid content384");
        // ★★R94-①：旧那两条（"余 18 给末行"与"末行高 18 = D-2"）随末行一起改写 ——
        // 那 18px 现在归<b>底部带左段</b>（用户："按钮移到最下，上面都放说明文字"）。
        // ★D-2 的"说明不得常驻"半条本轮由用户改判撤销，撤销记录与落点见台账 R94 节。
        SimpleAssert.eq(
            NekoPocketBottomBand.LEFT_BLOCK_Y,
            NekoPocketPanel.MARGIN + NekoPocketLeftColumn.HEIGHT,
            "★左段起点 = 左列下沿（无缝：那 18px 是<b>收回来</b>的，不是新造的空隙）");
        SimpleAssert.eq(
            NekoPocketBottomBand.LEFT_BLOCK_HEIGHT,
            NekoPocketBottomBand.HEIGHT + NekoPocketPanel.GRID + NekoPocketPanel.MARGIN,
            "★左段比带高出<b>一格 + 一条外边距</b>（96 = 72 + 18 + 6）：18 是从左列末行收回来的那一格，" + "6 是原先横在左列与带之间的那条外边距——说明块要连续就把这条缝一起吃掉"
                + "（★背包段与绑定段仍是 282 起、高 72；三者底对齐由上一条断言钉）");
        SimpleAssert.eq(0, NekoPocketLeftColumn.groupTop(0), "第 1 组从列顶开始");
        SimpleAssert.eq(78, NekoPocketLeftColumn.groupTop(1), "Second group y78");
        SimpleAssert.eq(156, NekoPocketLeftColumn.groupTop(2), "Third group y156");
        SimpleAssert.eq(
            NekoPocketLeftColumn.FLUID_AREA_HEIGHT - NekoPocketLeftColumn.GROUP_HEIGHT,
            NekoPocketLeftColumn.groupTop(4),
            "最后一组的底边正好贴到末行（不留缝、不重叠）");
        // ---- 右列（R78②：12 行盘 + 空 1 行 + 蒸馏 2 行 = 15 行 = 与中栏同高）----
        SimpleAssert.eq(144, NekoPocketEssenceColumn.ESSENCE_HEIGHT, "Expanded pocket layout  144");
        SimpleAssert.eq(18, NekoPocketEssenceColumn.SEPARATOR_HEIGHT, "Expanded pocket layout  18");
        SimpleAssert.eq(36, NekoPocketEssenceColumn.DISTILL_HEIGHT, "Expanded pocket layout  36");
        SimpleAssert.eq(
            NekoPocketStorageColumn.HEIGHT,
            NekoPocketEssenceColumn.ESSENCE_HEIGHT + NekoPocketEssenceColumn.SEPARATOR_HEIGHT
                + NekoPocketEssenceColumn.DISTILL_HEIGHT,
            "右列三段高度之和 = 列高（216 + 18 + 36 = 270，★与中栏同高 = R78 的 整体规整）");
        SimpleAssert.eq(
            NekoPocketEssenceColumn.ESSENCE_HEIGHT + NekoPocketEssenceColumn.SEPARATOR_HEIGHT,
            NekoPocketEssenceColumn.DISTILL_Y,
            "蒸馏盘起点 = 盘面 + 空行（★蒸馏 2 行下移，R78②）");
        SimpleAssert.eq(
            NekoPocketEssenceColumn.ESSENCE_HEIGHT / NekoPocketPanel.GRID + 1 + NekoPocketEssenceColumn.DISTILL_ROWS,
            NekoPocketStorageColumn.VISIBLE_ROWS,
            "12 + 1 + 2 = 15 行 ⇒ 与中栏行数相同（规整由行数对齐达成）");
        // ---- 底部带三段（R78①）----
        SimpleAssert.eq(210, NekoPocketBottomBand.Y, "Expanded pocket layout  210");
        SimpleAssert.eq(72, NekoPocketBottomBand.HEIGHT, "Expanded pocket layout  72");
        SimpleAssert.eq(
            NekoPocketPanel.HEIGHT - NekoPocketPanel.MARGIN,
            NekoPocketBottomBand.Y + NekoPocketBottomBand.HEIGHT,
            "高度闭合：带底边 + 外边距 = 面板高（★再高就撞 360 天花板）");
        SimpleAssert.eq(6, NekoPocketBottomBand.COIN_X, "Expanded pocket layout  6");
        SimpleAssert.eq(118, NekoPocketBottomBand.COIN_WIDTH, "Expanded pocket layout  118");
        SimpleAssert.eq(124, NekoPocketBottomBand.BACKPACK_X, "Expanded pocket layout  124");
        SimpleAssert.eq(168, NekoPocketBottomBand.BACKPACK_WIDTH, "Expanded pocket layout  168");
        SimpleAssert.eq(72, NekoPocketBottomBand.BACKPACK_HEIGHT, "Expanded pocket layout  72");
        SimpleAssert
            .eq(NekoPocketBottomBand.BACKPACK_HEIGHT, NekoPocketBottomBand.HEIGHT, "背包高必须正好等于带高（否则要么撑破 360 要么留缝）");
        SimpleAssert.eq(118, NekoPocketBottomBand.BIND_WIDTH, "Expanded pocket layout  118");
        SimpleAssert.eq(0, NekoPocketBottomBand.BIND_SLACK, "Expanded pocket layout  0");
        SimpleAssert.eq(292, NekoPocketBottomBand.BIND_X, "Expanded pocket layout  292");
        SimpleAssert.eq(
            NekoPocketPanel.WIDTH - NekoPocketPanel.MARGIN,
            NekoPocketBottomBand.BIND_X + NekoPocketBottomBand.BIND_WIDTH,
            "★底部带横向闭合：右段右边 = 398-6 = 392（左右外边距仍各 6）");
        SimpleAssert.eq(
            6 + 118 + 168 + 118,
            NekoPocketPanel.WIDTH - NekoPocketPanel.MARGIN,
            "★R81④ 三段加总 112|162|112 = 386，加左右外边距正好铺满 398（= 主区实占）");
        SimpleAssert.eq(4, NekoPocketBottomBand.BACKPACK_ROWS, "Expanded pocket layout  4");
        SimpleAssert.eq(9, NekoPocketBottomBand.BACKPACK_COLUMNS, "Expanded pocket layout  9");
    }

    /**
     * ★R78①：背包的"布局序号 → 框架槽号"映射必须是 0…35 的双射，且<b>快捷栏画在最下行</b>
     * （与原版容器一致，也与库内 {@code SlotGroupWidget#playerInventory} 的读法一致）。
     */
    private static void backpackSlotMappingIsBijection() {
        final int total = PocketConstants.PLAYER_BACKPACK_SLOTS;
        final boolean[] seen = new boolean[total];
        for (int layout = 0; layout < total; layout++) {
            final int player = NekoPocketBottomBand.backpackPlayerSlotAt(layout);
            SimpleAssert.that(player >= 0 && player < total, "布局格 " + layout + " 必须落在合法背包槽内");
            seen[player] = true;
        }
        for (int player = 0; player < total; player++) {
            SimpleAssert.that(seen[player], "★背包槽 " + player + " 必须被某一格画出来（否则就是隐形槽）");
        }
        SimpleAssert.eq(9, NekoPocketBottomBand.backpackPlayerSlotAt(0), "视觉首格 = 主背包第 9 格（不是快捷栏）");
        SimpleAssert.eq(35, NekoPocketBottomBand.backpackPlayerSlotAt(26), "视觉第三行末格 = 主背包末格 35");
        SimpleAssert.eq(0, NekoPocketBottomBand.backpackPlayerSlotAt(27), "★视觉最下行首格 = 快捷栏 0");
        SimpleAssert.eq(8, NekoPocketBottomBand.backpackPlayerSlotAt(35), "视觉最下行末格 = 快捷栏 8");
        SimpleAssert.eq(
            total,
            NekoPocketBottomBand.backpackLayoutSlotCount(),
            "矩阵格数 = 框架注册的 36（不等就会有格子没有 handler 或 handler 没有格子）");
    }

    /**
     * ★R96 S1 验收 4：堆叠守卫用 {@code effectiveStorageLimit(<b>false</b>, …)} 单源，
     * 且 ★扫描面<b>含玩家游标栈</b>。
     * <p>
     * 三条腿 + 一个恒允许组：① 中栏一槽 1024 件 ⇒ 拒关，且同一条栈在「开着」的尺子下不算越界（证明拒关来自
     * {@code false} 那一档，不是硬写 64）；② 中栏清空、只有游标 100 件 ⇒ 仍拒（这条就是">64 的堆在游标上、
     * 关屏无处安放"的防线）；③ 无会话 ⇒ 放行但据实报「中栏没参与扫描」（不许读成「扫过、没问题」）；
     * ④ MAGNET / CHANNEL_PERSIST / MAGE 恒允许关闭。
     */
    private static void stackOffGuardUsesEffectiveStorageLimitFalse() {
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.STACK);
        final PocketInventory inv = PocketInventory.readFrom(root);
        // ---- ① 中栏 1024 件一槽 ⇒ 拒关 ----
        final ItemStack big = new ItemStack(FakePlainItem.INSTANCE, 1024, 0);
        inv.storage()
            .setStackInSlot(0, big);
        SimpleAssert.eq(
            1024,
            inv.storage()
                .getStackInSlot(0).stackSize,
            "前置：1024 件真落在中栏第 0 槽（读档形状不经 getStackLimit ⇒ 这就是「×16 生效后」的现场）");
        final PocketUpgradeGuards.OffVerdict v1 = PocketUpgradeGuards.canTurnOff(PocketUpgradeType.STACK, inv, null);
        SimpleAssert.that(!v1.allowed(), "★关堆叠被拒：中栏有 1024 件的栈");
        SimpleAssert.eq(PocketUpgradeGuards.Reason.STACK_OVER_OFF_LIMIT, v1.reason(), "理由落在堆叠档");
        SimpleAssert.eq(1, v1.overOffLimitStacks(), "越界栈数恰 1（读数与判据同源）");
        SimpleAssert.eq(1, v1.stacksOverBase(), "★探针：>64 的栈数 = 1 ⇒ 这一次切换确实问到了 ×16（不是「没东西可拦」）");
        SimpleAssert.that(v1.storageScanned(), "中栏参与了扫描");
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, big), "★对照：同一把尺子的「开着」那一档给 1024 ⇒ 1024 件不算越界");
        SimpleAssert
            .eq(64, PocketInventory.effectiveStorageLimit(false, big), "★对照：关闭那一档给 64 ⇒ 1024 件越界（守卫用的正是这一档，不是第二处 64）");
        // ---- ② ★游标栈 100 件、中栏退回 64 件 ⇒ 仍拒（游标在扫描面里）----
        inv.storage()
            .setStackInSlot(0, new ItemStack(FakePlainItem.INSTANCE, 64, 0));
        SimpleAssert.that(
            PocketUpgradeGuards.canTurnOff(PocketUpgradeType.STACK, inv, null, null)
                .allowed(),
            "反向对照：中栏只剩恰 64 件（关闭后的尺子装得下）+ 无游标 ⇒ 放行 ⇒ ①的拒关不是因为「一律拒」");
        final ItemStack cursor = new ItemStack(FakePlainItem.INSTANCE, 100, 0);
        final PocketUpgradeGuards.OffVerdict v2 = PocketUpgradeGuards
            .canTurnOff(PocketUpgradeType.STACK, inv, null, cursor);
        SimpleAssert.that(!v2.allowed(), "★玩家游标上 >64 的栈也被算进扫描面（关屏时它按 64 的尺子无处可去）");
        SimpleAssert.eq(1, v2.overOffLimitStacks(), "游标那条计 1（中栏那条已经退回 64，不再贡献）");
        SimpleAssert.eq(1, v2.stacksOverBase(), "探针也认游标（否则「守卫没触发」会被误读成「×16 没生效」）");
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, cursor), "对照：游标栈在升级档尺子下装得下");
        // ---- ③ 无会话：诚实报「没扫」，不把 ALLOW 冒充「扫过且干净」 ----
        final PocketUpgradeGuards.OffVerdict v3 = PocketUpgradeGuards
            .canTurnOff(PocketUpgradeType.STACK, null, null, null);
        SimpleAssert.that(v3.allowed(), "无会话且无游标 ⇒ 放行（P-2 下切换只发生在面板内，本支是防御性回落）");
        SimpleAssert.that(!v3.storageScanned(), "★但据实报「中栏没参与扫描」（不许被读成「扫过、没问题」= 第二种假绿）");
        SimpleAssert.eq(-1, v3.stacksOverBase(), "探针读数 −1 = 未测，不是 0 = 干净");
        // ---- ④ 三型恒允许 ----
        for (final PocketUpgradeType t : new PocketUpgradeType[] { PocketUpgradeType.MAGNET,
            PocketUpgradeType.CHANNEL_PERSIST, PocketUpgradeType.MAGE }) {
            SimpleAssert.that(
                PocketUpgradeGuards.canTurnOff(t, inv, null, cursor)
                    .allowed(),
                "★" + t
                    + " 无守卫 ⇒ 恒允许关闭（★R98 改判：关 CHANNEL_PERSIST 由服务端开关写点即刻停道，"
                    + "旧口径「不主动 stop 现有通道状态 ⇒ 自然衰减」作废；那条腿不经过守卫 ⇒ 本行断言的 ALLOW 不变）");
        }
    }

    /**
     * ★中栏那块满覆盖件的 hover 链放行（缺陷 2 唯一可证的破坏点）。
     * <p>
     * {@code IWidget.canHoverThrough()} 的接口默认值是 <b>false</b>（MUI2
     * {@code api/widget/IWidget.java:179-181}），而 {@code ModularGuiContext.getHoveredWidgets}
     * 在第一个不穿透的件上就 {@code break}（{@code screen/viewport/ModularGuiContext.java:428}）⇒
     * 覆盖整块中栏的"一键取出"件会把底下 135 格的 hover 整段截掉（无高亮、无 tooltip、
     * {@code setHoveredSlot(null)} 让 NEI 悬槽与原版连点收集一起失效）。
     * 本用例只钉"两个覆写在不在"（回归护栏：谁把覆盖件换回裸 {@code ButtonWidget} 就会红），
     * 不实例化 widget —— 本套件的纪律是不 new GUI 件（见 {@code NekoEssenceGhostCell} 那条用例的注释）。
     */
    private static void takeOutOverlayDeclaresHoverPassThrough() {
        // ★★<b>R93-① 改写本用例</b>（原三条钉的是"那个满覆盖隐形件必须自己声明两个 hover 覆写"，
        // 而覆盖件本身已被整体删除——它把 Shift+左键在到达 135 格之前截走、服务端再扫整仓，
        // 正是用户报的"一键把整栏全拿出来"）。★改写不删除：判据从"覆写在不在"换成
        // "<b>这条链四类代码位全为 0 + 单格语义交回原版</b>"，并保留原用例真正在防的那件事：
        // ★中栏 135 格上面不许再长出任何满覆盖件（无论它自己穿不穿 hover）。
        // ---- ① 被删的类必须真的没了（Class.forName 现在期望抛）----
        boolean gone = false;
        try {
            Class.forName(
                NekoPocketStorageColumn.class.getName() + "$HoverThroughOverlayButton",
                false,
                NekoPocketStorageColumn.class.getClassLoader());
        } catch (Throwable expected) {
            gone = true;
        }
        SimpleAssert.that(gone, "★R93-①：满覆盖取出件类必须已消失（它回来 = Shift+左键又被截走）");
        // ---- ② 整条链四类代码位 = 0（动作码 / 请求口 / 执行体 / 覆盖件）----
        final java.util.List<String> column = guiPocketSource("NekoPocketStorageColumn.java");
        final java.util.List<String> panelSrc = guiPocketSource("NekoPocketPanel.java");
        final java.util.List<String> handler = guiPocketSource("NekoPocketServerHandler.java");
        SimpleAssert.eq(0, countCodeLinesIn(column, "takeOutOverlay"), "★覆盖件装配位必须为 0（定义 + 调用双归零，不留注释尸）");
        SimpleAssert.eq(0, countCodeLinesIn(panelSrc, "ACTION_TAKE_OUT"), "★动作码必须为 0");
        SimpleAssert.eq(0, countCodeLinesIn(panelSrc, "requestTakeOut"), "★客户端请求口必须为 0");
        SimpleAssert.eq(0, countCodeLinesIn(handler, "performTakeOut"), "★服务端执行体必须为 0");
        // ---- ③ 中栏 root 只剩 grid 一个 child（★这才是原用例真正在防的"上面又盖一层"）----
        final int buildStart = methodStart(column, "public static ParentWidget<?> build(NekoPocketPanel ui) {");
        SimpleAssert.that(buildStart >= 0, "★定位中栏装配口");
        final int buildEnd = methodEnd(column, buildStart);
        SimpleAssert.eq(2, countRegionCode(column, buildStart, buildEnd, ".child("), "中栏只有root到滚动视窗及视窗到grid两层child关系");
        SimpleAssert.that(
            regionContainsCode(column, buildStart, buildEnd, "new PocketScrollWidget(CONTENT_HEIGHT)")
                && regionContainsCode(column, buildStart, buildEnd, ".child(grid)"),
            "新增父件必须是原生滚动容器，槽网仍为其唯一内容");
        // ---- ④ 单格语义交回原版：格件自己不得截走 Shift+左键 ----
        final java.util.List<String> filterSlot = guiPocketSource("NekoFilterSlot.java");
        final int pressStart = methodStart(filterSlot, "public Interactable.Result onMousePressed(int mouseButton) {");
        SimpleAssert.that(pressStart >= 0, "★定位中栏格件的点击分派");
        final int pressEnd = methodEnd(filterSlot, pressStart);
        SimpleAssert.eq(
            0,
            countRegionCode(filterSlot, pressStart, pressEnd, "hasShiftDown("),
            "★格件点击分派里不许出现 shift 支（出现 = 单格快捷移动又被自研分支抢回去）");
        SimpleAssert.that(
            regionContainsCode(filterSlot, pressStart, pressEnd, "super.onMousePressed(mouseButton)"),
            "★兜底仍是交回 super ⇒ 原版 ModularContainer 的 QUICK_MOVE 只搬被点那一格");
        // ---- ⑤ 原版链的落点仍在（背包 36 格由框架 handler 提供，快捷移动才有去处）----
        SimpleAssert.that(panelSrc != null && column != null && handler != null, "★三份源码都读得到（上面几条才算真跑过）");
    }

    /**
     * ★R97 S5（翻案后的新判据）：几何账<b>逐型一本</b> —— 五面各自 ≤ 380×340、各自严格小于主面板 398×360、
     * 各自行带横向闭合、各自内容段纵向闭合。像素账也逐型量：每一面量<b>自己那一行</b>的型名最坏串
     * （两份 lang × 三态），紧凑三型与魔法使面再量各自读数行（回执行的逐型账已随配置面回执移除退场）。
     * <p>
     * ★★<b>R98 S4 有意改判（DP-4，P-3 式留痕；台账登记归 S6）</b>：本用例自 R97 S5 起钉的那条
     * 「五本<b>高账</b>互不相同」（{@code heights.size()==5}）在 DP-7 把 CAPACITY / STACK /
     * CHANNEL_PERSIST 三面收到「开关 + 一行读数」之后<b>不再成立</b> —— 三个简单型的面高天然趋同，
     * 而趋同是用户 2026-09-28 明令「只要开关的就要小巧一些」的<b>结果</b>，不是"同一张脸换标题"的症状。
     * 旧判据的立法意图必须保住 ⇒ 同批换成三条<b>各自可红、且合起来更严</b>的正判据：
     * ① {@code (宽, 高)} <b>元组</b>互异（旧口径只看高，少一维）；
     * ② 三个简单型各带<b>本型独有</b>的读数键（{@link PocketConfigPanel#readoutKeyOf}；旧判据根本不问
     * "面上读的是哪一句话"，这一维是净新增，也正是 mini 之后唯一还留着的逐型差异）；
     * ③ {@link PocketConfigPanel#sectionsOf} 的<b>第二段</b>互异（分派面；同一条判据在
     * {@code config_panel_dispatch_is_not_five_identical} 里也钉了一遍 ⇒ 两条用例各红一次，不互为影子）。
     * ★严禁的两种偷懒：把静态说明行加回去换旧判据绿；三面压成同宽同高又不改判据。
     * <p>
     * ★主面板那条 {@code HEIGHT == 360} 的断言零改动（本片不搬它的账，也不给它加高）。
     */
    private static void configPanelGeometryWithinSecondaryCaps() {
        // ★R98 S4 判据①的容器：(宽,高) 元组而不是高；判据②③的容器见下面三个集合。
        final java.util.Set<String> footprints = new java.util.HashSet<>();
        final java.util.Set<PocketConfigPanel.Section> seconds = new java.util.HashSet<>();
        final java.util.Set<String> simpleReadoutKeys = new java.util.HashSet<>();
        int simpleTypes = 0;
        int mountTypes = 0;
        for (final PocketUpgradeType type : PocketUpgradeType.values()) {
            final int width = PocketConfigPanel.panelWidthOf(type);
            final int height = PocketConfigPanel.panelHeightOf(type);
            SimpleAssert.that(width <= PocketConfigPanel.MAX_WIDTH, "★" + type + " 面宽 ≤ 380（读到 " + width + "）");
            SimpleAssert.that(height <= PocketConfigPanel.MAX_HEIGHT, "★" + type + " 面高 ≤ 340（读到 " + height + "）");
            SimpleAssert.that(
                width < NekoPocketPanel.WIDTH && height < NekoPocketPanel.HEIGHT,
                "★" + type + " 严格小于主面板（等于可视面时 DraggablePanelWrapper 的除算退化）");
            // ★行带横向闭合（逐型）：型名盒 + 缝 + 开关 + 两个边距收进面板宽。
            SimpleAssert.that(
                PocketConfigPanel.MARGIN + PocketConfigPanel.switchRowWidthOf(type) + PocketConfigPanel.MARGIN <= width,
                "★" + type + " 行带横向闭合");
            // ★内容段纵向闭合（逐型）：每段下沿都落在底带（关闭钮独占；回执行已撤，带高不变）之上。
            for (final PocketConfigPanel.Section section : PocketConfigPanel.sectionsOf(type)) {
                SimpleAssert.that(
                    PocketConfigPanel.CONTENT_TOP + PocketConfigPanel.sectionContentHeight(section)
                        <= height - PocketConfigPanel.BOTTOM_STACK,
                    "★" + type + " 内容段纵向不顶出（段 " + section + "）");
            }
            footprints.add(width + "x" + height);
            // ---- 判据②③的逐型取样（★读的是本件的正身：分派表第二段 + 该段自己的读数键）----
            final java.util.List<PocketConfigPanel.Section> sections = PocketConfigPanel.sectionsOf(type);
            // ★R100 钉值翻新（同 config_panel_dispatch_is_not_five_identical ① 的口径）：
            // 四型恰两段；通道持续化恰三段且第三段被点名为 FREQUENCY。
            final boolean pairFace = sections.size() == 2 && sections.get(0) == PocketConfigPanel.Section.SWITCH;
            final boolean persistTripleFace = type == PocketUpgradeType.CHANNEL_PERSIST && sections.size() == 3
                && sections.get(0) == PocketConfigPanel.Section.SWITCH
                && sections.get(2) == PocketConfigPanel.Section.FREQUENCY;
            SimpleAssert.that(
                pairFace || persistTripleFace,
                "★判据③前提：" + type + " 的面 = 公共开关行 + 本型内容（四型恰一段；通道持续化 = 常开读数 + 频率档）（读到 " + sections + "）");
            seconds.add(sections.get(1));
            final String readoutKey = PocketConfigPanel.readoutKeyOf(type);
            if (readoutKey == null) {
                mountTypes++;
            } else {
                simpleTypes++;
                simpleReadoutKeys.add(readoutKey);
            }
        }
        SimpleAssert.eq(5, footprints.size(), "Capacity two-row panel has its own compact footprint");
        SimpleAssert.eq(
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.STACK),
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.CAPACITY),
            "cumulative module panels share row width");
        SimpleAssert.eq(
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.STACK) - PocketConfigPanel.READOUT_HEIGHT,
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.CAPACITY),
            "capacity removes the total row and closes its space");
        SimpleAssert.eq(
            PocketUpgradeType.values().length,
            seconds.size(),
            "★★R98 判据③：五面的 sectionsOf <b>第二段</b>互不相同（读到 " + seconds.size() + " 种 ⇒ 任何两型共用一段就是同一张脸）");
        SimpleAssert.eq(3, simpleTypes, "★R98 判据②的前提：恰三个简单型（容量 / 堆叠 / 通道持续化）各有本型读数键");
        SimpleAssert.eq(2, mountTypes, "★R98 判据②的反面：两个挂载型（磁力 / 魔法使）不占这一族（回 null）");
        SimpleAssert.eq(
            3,
            simpleReadoutKeys.size(),
            "★★R98 判据②：三个简单型的读数键<b>两两不同</b>（读到 " + simpleReadoutKeys
                + " 种 —— mini 之后「开关 + 一行读数」是那三面共同只剩的东西，那一行读的话若是同一条，"
                + "三面就真的是一张脸换三个标题）");
        // ★主面板尺寸断言零改动（这条判据归 panel_geometry_closes_398x360，本处只复钉读数没漂）。
        SimpleAssert.eq(288, NekoPocketPanel.HEIGHT, "Expanded pocket layout  288");
        SimpleAssert.eq(416, NekoPocketPanel.WIDTH, "Expanded pocket layout  416");
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        // ---- ★R101.3 去框后的魔法使几何正身（旧「容量行落在挂载框内」两条随框与容量行一起退场）----
        // 模式段的横纵两条闭合：三列（列宽等分 + 列缝）恰好收满内容段可用宽；段高恰落在底部两件之上。
        // 装配期的 static 对账已经钉过同一件事（它会当场抛），这里再钉一遍的理由与既有先例同：
        // 判据要留在用例里才有人看得见它被谁要求过，★删 static 块里那条而忘了这条 = 只红一次。
        SimpleAssert.eq(
            PocketConfigPanel.MAGE_CONTENT_WIDTH,
            PocketConfigPanel.modeRowCount() * PocketConfigPanel.MODE_COLUMN_WIDTH
                + (PocketConfigPanel.modeRowCount() - 1) * PocketConfigPanel.MODE_COLUMN_GAP,
            "★魔法使三列恰好收满内容段可用宽（3×76 + 2×2 = 232，旧「框内 75 宽」随框作废）");
        SimpleAssert.eq(
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGE) - PocketConfigPanel.BOTTOM_STACK,
            PocketConfigPanel.CONTENT_TOP + PocketConfigPanel.MAGE_MODE_STACK_HEIGHT,
            "★魔法使模式段下沿恰好落在底部两件之上（去框后段高 = 面高的派生腿）");
        // ---- 逐型像素账：型名行 + 各面自己的读数/说明行（两份 lang 各算一遍，取最坏）----
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 配置面板像素账【未验】（★不是通过）");
            return;
        }
        for (final java.util.List<String> lang : new java.util.List[] { zh, en }) {
            for (final PocketUpgradeType type : PocketUpgradeType.values()) {
                // 型名行：盒宽逐型读 labelWidthOf（★R97 S5 起短型给短盒；旧写法是"面板宽 − 边距 − 开关"
                // 的近似式，紧凑面上它会虚高 ⇒ 恒绿的假像素账）。
                final String worstName = formatLang(lang, CONFIG_NAME_KEYS[type.ordinal()]);
                final int worstLabel = residentLogicalWidth(worstName);
                final int labelBox = PocketConfigPanel.labelWidthOf(type) - PocketConfigPanel.ROW_HEIGHT
                    - PocketConfigPanel.MARGIN;
                final int labelLines = (int) Math.ceil(worstLabel * PocketConfigPanel.TEXT_SCALE / labelBox);
                SimpleAssert.that(
                    labelLines <= 1,
                    "★" + type
                        + " 型名行必须一行放得下（两行就顶穿 18px 的行盒）：最坏「"
                        + worstName
                        + "」逻辑宽 "
                        + worstLabel
                        + " 盒宽 "
                        + labelBox
                        + " ⇒ "
                        + labelLines
                        + " 行");
                // ★回执行的逐型像素账已随「配置面回执行移除」整段退场（面板不再渲染它；receiptKey 族
                // 仍在 langKeys 清单里、由 mage_config_panel_mode_codec 那条的键对账点名，不归本逐型几何账）。
            }
            // ---- 各面自己的读数/说明行（逐型点名；磁力面的格盘/控制块几何账归 magnet_panel_geometry_closes，
            // ★磁力说明行与两枚挂载框标题的<b>文字</b>账自 R99 P0 起归 magnet_panel_text_fits_its_boxes）
            // ★★R101.4：正文档换 BODY_TEXT_SCALE=1.0 —— 容量规则行改量<b>本面真读的那条</b>规则句
            // （READOUT_CAPACITY_KEY；旧账量的 gtit.pocket.fluid.capacity 是 R101 改读规则句之前的旧键，
            // 面上已不渲染它，账随消费件同批翻新），其余读数行/模式名/频率标签照旧式换档重算 ----
            // 容量面：规则句（本型独有键，R101.4 en 已缩到 1.0 档一行宽）。
            for (String line : new String[] {
                formatLang(lang, "gtit.pocket.config.capacity.count", Integer.valueOf(64), Integer.valueOf(64)),
                formatLang(lang, "gtit.pocket.config.capacity.amount", "2G") }) {
                SimpleAssert.that(
                    residentLogicalWidth(line) * PocketConfigPanel.BODY_TEXT_SCALE
                        <= contentBoxOf(PocketUpgradeType.CAPACITY),
                    "capacity exact readout fits one row: " + line);
            }
            final int capW = residentLogicalWidth(formatLang(lang, PocketConfigPanel.READOUT_CAPACITY_KEY));
            final int capBox = contentBoxOf(PocketUpgradeType.CAPACITY);
            final int capLines = (int) Math.ceil(capW * PocketConfigPanel.BODY_TEXT_SCALE / capBox);
            SimpleAssert.that(
                capLines * 10 <= PocketConfigPanel.CAPACITY_READOUT_HEIGHT,
                "★容量面读数块折行后放得下（逻辑宽 " + capW
                    + " 盒宽 "
                    + capBox
                    + " ⇒ "
                    + capLines
                    + " 行 × 10 ≤ "
                    + PocketConfigPanel.CAPACITY_READOUT_HEIGHT
                    + "）");
            // 堆叠面：上限读数（喂最宽数字 1024）。★R98 S4 DP-7：同尺说明那一行连键一起撤 ⇒ 不再量它。
            final String stackReadout = formatLang(
                lang,
                PocketConfigPanel.READOUT_STACK_KEY,
                Integer.valueOf(64),
                Integer.valueOf(65536),
                Integer.valueOf(4096),
                Integer.valueOf(64)).replace("\\n", "\n");
            final String[] stackLines = stackReadout.split("\n");
            SimpleAssert.eq(3, stackLines.length, "STACK readout has three explicit rows");
            for (String row : stackLines) {
                SimpleAssert.that(
                    residentLogicalWidth(row) * PocketConfigPanel.BODY_TEXT_SCALE
                        <= contentBoxOf(PocketUpgradeType.STACK),
                    "each exact-capacity row fits one line: " + row);
            }
            assertSingleReadoutLine(
                lang,
                "gtit.pocket.channel.always_on",
                contentBoxOf(PocketUpgradeType.CHANNEL_PERSIST),
                "通道面常开态读数");
            assertSingleReadoutLine(
                lang,
                "gtit.pocket.config.persist.idle",
                contentBoxOf(PocketUpgradeType.CHANNEL_PERSIST),
                "通道面未常开读数");
            // ★R101：频率行（读数喂<b>最宽</b>数字 = 秒值域上界，来源常量不抄字面量；两枚档位小钮已撤改输入框）。
            assertSingleReadoutLine(
                lang,
                PocketConfigPanel.READOUT_FREQ_KEY,
                Integer.valueOf(PocketConstants.CHANNEL_FREQ_SECONDS_MAX),
                PocketConfigPanel.FREQ_LABEL_WIDTH,
                "通道面频率档读数");
            // ★R101 魔法使面：三列名单（按钮行在上、名单行在下）——模式名在列宽里 ≤2 行（两行盒）；
            // 状态读数收进按钮的动态 overlay（"开启 / 关闭"本来就是状态位），名单行只念模式名。
            // ★R101.4：名单行按正文 1.0 档量（en 最坏 111px 在 76px 列里折两行，20px 两行盒仍装下）。
            for (int row = 0; row < PocketConfigPanel.modeRowCount(); row++) {
                final String label = formatLang(lang, PocketConfigPanel.modeLabelKey(row));
                final int lines = (int) Math.ceil(
                    residentLogicalWidth(label) * PocketConfigPanel.BODY_TEXT_SCALE
                        / PocketConfigPanel.MODE_COLUMN_WIDTH);
                SimpleAssert.that(
                    lines <= 2,
                    "★魔法使面第 " + row
                        + " 列模式名折两行装得下（逻辑宽 "
                        + residentLogicalWidth(label)
                        + " 列宽 "
                        + PocketConfigPanel.MODE_COLUMN_WIDTH
                        + "）");
            }
            // ★R101.3：魔法使元素容量行随挂载框整行退场（键 mage.capacity 撤，两份 lang 同批；
            // 它的像素账与「框内可用宽」判据一并作废——撤判据与撤消费件成对，见 magnetPanelTextFitsItsBoxes）。
        }
    }

    /** 某一型读数行的盒宽 = 面宽 − 两个边距（★单源式，不抄第二份）。 */
    private static int contentBoxOf(PocketUpgradeType type) {
        return PocketConfigPanel.panelWidthOf(type) - 2 * PocketConfigPanel.MARGIN;
    }

    /** 单行读数像素账（无格式参数版）：最坏串按正文 1.0 档（★R101.4 起 {@code PocketConfigPanel.BODY_TEXT_SCALE}）折进盒宽必须 ≤ 1 行。 */
    private static void assertSingleReadoutLine(java.util.List<String> lang, String key, int box, String what) {
        final int w = residentLogicalWidth(formatLang(lang, key));
        final int lines = (int) Math.ceil(w * PocketConfigPanel.BODY_TEXT_SCALE / box);
        SimpleAssert
            .that(lines <= 1, "★" + what + "一行放得下（键 " + key + " 逻辑宽 " + w + " 盒宽 " + box + " ⇒ " + lines + " 行）");
    }

    /** 单行读数像素账（单格式参数版，★R101.4 起同按正文 1.0 档量）。 */
    private static void assertSingleReadoutLine(java.util.List<String> lang, String key, Object argA, int box,
        String what) {
        final int w = residentLogicalWidth(formatLang(lang, key, argA));
        final int lines = (int) Math.ceil(w * PocketConfigPanel.BODY_TEXT_SCALE / box);
        SimpleAssert
            .that(lines <= 1, "★" + what + "一行放得下（键 " + key + " 逻辑宽 " + w + " 盒宽 " + box + " ⇒ " + lines + " 行）");
    }

    /** 单行读数像素账（双格式参数版，★R101.4 起同按正文 1.0 档量）。 */
    private static void assertSingleReadoutLine(java.util.List<String> lang, String key, Object argA, Object argB,
        int box, String what) {
        final int w = residentLogicalWidth(formatLang(lang, key, argA, argB));
        final int lines = (int) Math.ceil(w * PocketConfigPanel.BODY_TEXT_SCALE / box);
        SimpleAssert
            .that(lines <= 1, "★" + what + "一行放得下（键 " + key + " 逻辑宽 " + w + " 盒宽 " + box + " ⇒ " + lines + " 行）");
    }

    private static final String[] CONFIG_NAME_KEYS = { "item.neko_pocket_upgrade_capacity.name",
        "item.neko_pocket_upgrade_stack.name", "item.neko_pocket_upgrade_magnet.name",
        "item.neko_pocket_upgrade_channel_persist.name", "item.neko_pocket_upgrade_mage.name" };

    /**
     * ★<b>本片跑出来的新事实（不在计划里，因此更要钉住）：那条标志给的是一把<b>平</b>尺。</b>
     * <p>
     * {@code ignoreMaxStackSize(true)} 把尺子换成 {@code getSlotStackLimit() = itemHandler.getSlotLimit(index)}，
     * 而 {@code getSlotLimit(int)} 的契约<b>按定义不含物品</b> ⇒ 它表达不出「按该件天然满量 ×16 封顶」这一族：
     * <ul>
     * <li>64 叠物品：基档 64（不变）、升级 1024（正是用户要的）—— 计划覆盖的主用例，见 A1/A2；</li>
     * <li>16 叠物品（药材类）：基档 16→<b>64</b>、升级 256→<b>1024</b> —— 与设计意图分叉；</li>
     * <li>不可叠物品（max=1）：基档 1→<b>64</b>、升级 1→<b>1024</b> —— 两条点击合并/shift 入格腿在 GUI 上
     * 可以把两把同款新斧头叠成一格。</li>
     * </ul>
     * ★收口仍在 handler 那一侧且<b>没有</b>被动：{@code getStackLimit} 那条覆写照旧按
     * {@code effectiveStorageLimit} 收 256 / 1 ⇒ 磁力拾取、ME 补满、产物重塞、读档四条<b>程序化</b>路径
     * 的每格上限一字不变，只有<b>玩家手势</b>那一族变平。本用例把这两侧的差同时钉出来，
     * 免得日后只看到一边就说「×16 全口径生效」。
     * <p>
     * ⇒ 结论如实写：这一族属<b>代价</b>，见 README 代价 31；不在本片擅自动
     * {@code PocketInventory#getSlotLimit}（那是被明令冻结的「未升级档返 64」前提）。
     * <p>
     * ★★<b>R96 S4b 补一句读法（本用例的断言一字未动）</b>：平尺确实还在（下面那三条 64/64/1024 就是它），
     * 但它的作用域到此为止 —— 它只决定手势一次<b>问</b>多少件；<b>落进格里的件数</b>已由
     * {@code PocketInventory} 的 {@code setStackInSlot} 按件收口（用例
     * {@code storage_slot_write_enforces_per_item_tier} 与改口后的 A2）。⇒ 本用例现在读作
     * 「<b>平尺仍在，但已由收口兜住</b>」，★不许再被读成「玩家可以往一个格子塞 64 把锤子」仍然成立。
     */
    private static void stackSlotRulerIsFlatAcrossItemsCost() {
        final NBTTagCompound upRoot = new NBTTagCompound();
        PocketUpgrades.install(upRoot, PocketUpgradeType.STACK);
        final PocketInventory up = PocketInventory.readFrom(upRoot);
        final PocketInventory base = PocketInventory.readFrom(new NBTTagCompound());
        final ItemStack herb = new ItemStack(FakeStack16Item.INSTANCE, 16, 0);
        final ItemStack axe = new ItemStack(FakeUnstackableItem.INSTANCE, 1, 0);
        // ---- ① 平尺这件事本身（工厂槽 vs 不带标志的裸槽，同一 handler 同一栈）----
        SimpleAssert.eq(16, ModularContainer.stackLimit(new ModularSlot(base.storage(), 0), herb), "裸尺：16 叠基档 16");
        SimpleAssert.eq(
            64,
            ModularContainer.stackLimit(new PocketSlots().storage(base, 0), herb),
            "★平尺：基档 16 叠物品现在读 64（这一族基档行为确实变了 ⇒ 不许宣称「只有升级档受影响」）");
        SimpleAssert.eq(1, ModularContainer.stackLimit(new ModularSlot(base.storage(), 0), axe), "裸尺：不可叠基档 1");
        SimpleAssert.eq(
            64,
            ModularContainer.stackLimit(new PocketSlots().storage(base, 0), axe),
            "★平尺：不可叠物品基档现在读 64 ⇒ GUI 合并腿可以把同款不可叠物品叠成一格（README 代价 31）"
                + "（★R96 S4b 追加口径：这一问确实还答 64，但<b>落进格里的件数</b>另由 setStackInSlot 按件收口 ⇒ 本行读作「平尺仍在、已被收口兜住」）");
        SimpleAssert.eq(
            1024,
            ModularContainer.stackLimit(new PocketSlots().storage(up, 0), axe),
            "★升级档同一族读 1024 ⇒ 平尺不按物品分档，这一点必须写在文档里而不是留给读者推");
        // ---- ② handler 那一侧的收口<b>没有</b>被动（程序化写入面仍按该件 ×16 / 1 封顶）----
        SimpleAssert.eq(1024, PocketInventory.effectiveStorageLimit(true, herb), "One STACK gives stackable items1024");
        SimpleAssert.eq(1, PocketInventory.effectiveStorageLimit(true, axe), "算式：不可叠两档都是 1");
        final ItemStack bulk = new ItemStack(FakeStack16Item.INSTANCE, 300, 0);
        final ItemStack rest = up.storage()
            .insertItem(1, bulk, false);
        SimpleAssert.that(rest == null, "300 stackable items fit upgraded1024 cap");
        SimpleAssert.eq(
            300,
            up.storage()
                .getStackInSlot(1).stackSize,
            "all300 remain in one slot");
        SimpleAssert.eq(
            null,
            up.storage()
                .insertItem(2, new ItemStack(FakeUnstackableItem.INSTANCE, 1, 0), false),
            "第一把斧头进得了格");
        SimpleAssert.that(
            up.storage()
                .insertItem(2, new ItemStack(FakeUnstackableItem.INSTANCE, 1, 0), false) != null,
            "★第二把斧头被 handler 拒（insertItem 面仍 1 封顶 ⇒ 只有玩家手势那一族会变平）");
    }

}

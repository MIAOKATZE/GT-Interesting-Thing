// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketEssenceColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketLeftColumn;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.gui.pocket.PocketGuiTextureContract;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketSlotMathTest {

    private PocketSlotMathTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("remainder留源槽并顺延", PocketSlotMathTest::remainderStaysInSourceSlot);
        cases.put("filter_slotindex_roundtrip", PocketSlotMathTest::filterSlotIndexRoundTrip);
        cases.put("filter_slot_overwrite_not_append", PocketSlotMathTest::filterSlotOverwriteNotAppend);
        cases.put(
            "distill_same_item_across_slots_counts_per_cell",
            PocketSlotMathTest::distillSameItemAcrossSlotsCountsPerCell);
        cases.put("slot_math_321_and_row_column_products", PocketSlotMathTest::slotMathAndProducts);
        cases.put(
            "real_slot_count_assertion_accepts_321_rejects_320_and_322",
            PocketSlotMathTest::realSlotCountAssertion);
        cases.put(
            "storage_group_shape_roundtrip_pins_library_keys",
            PocketSlotMathTest::storageGroupShapeRoundTripPinsLibraryKeys);
        cases.put(
            "c2_texture_contract_table_matches_geometry_limits",
            PocketSlotMathTest::c2TextureContractTableMatchesGeometry);
        cases.put("panel_fits_compact_and_regular_layout", PocketSlotMathTest::panelGeometryCloses);
        cases.put("native_player_inventory", PocketSlotMathTest::nativePlayerInventory);
        cases.put("tank_widget_pairs", PocketSlotMathTest::fluidGroupsFit);
        cases.put("slot_count_negative_controls", PocketSlotMathTest::slotMath321WithNegativeControls);
        cases.put("stack_off_guard", PocketSlotMathTest::stackOffGuardUsesEffectiveStorageLimitFalse);
        cases.put("config_panel_geometry", PocketSlotMathTest::configPanelGeometryWithinSecondaryCaps);
        cases.put("gui_and_storage_limits_agree", PocketSlotMathTest::guiAndStorageLimitsAgree);
        TestRunner.run(PocketSlotMathTest.class, cases);
    }

    private static void panelGeometryCloses() {
        final int grid = NekoPocketPanel.GRID;
        SimpleAssert.eq(18, grid, "native slot pitch");
        SimpleAssert.eq(8, NekoPocketLeftColumn.X, "fluid column left edge");
        SimpleAssert.eq(128, NekoPocketStorageColumn.X, "item column left edge");
        SimpleAssert.eq(302, NekoPocketEssenceColumn.X, "essentia column left edge");
        SimpleAssert.eq(424, NekoPocketPanel.WIDTH, "approved width");
        SimpleAssert.eq(
            NekoPocketPanel.WIDTH,
            NekoPocketEssenceColumn.X + NekoPocketEssenceColumn.WIDTH + NekoPocketPanel.MARGIN,
            "equal left and right margins");
        SimpleAssert.eq(341, NekoPocketPanel.HEIGHT, "regular panel");
        SimpleAssert.eq(207, NekoPocketStorageColumn.COLUMNS * NekoPocketStorageColumn.ROWS, "storage size");
        SimpleAssert.eq(9 * grid, NekoPocketStorageColumn.GRID_WIDTH, "storage aligns with player inventory");
        for (int rows : new int[] { 6, 11 }) {
            int view = rows * grid;
            int band = NekoPocketStorageColumn.Y + view;
            int height = rows == 6 ? 251 : 341;
            SimpleAssert.eq(height, band + NekoPocketBottomBand.HEIGHT + NekoPocketPanel.MARGIN, "bottom margin");
            SimpleAssert.eq(height - 8 - grid, band + NekoPocketBottomBand.HOTBAR_Y, "last row at lower edge");
            SimpleAssert.that(view <= NekoPocketStorageColumn.CONTENT_HEIGHT, "item viewport fits grid");
            SimpleAssert.that(view <= NekoPocketEssenceColumn.ESSENCE_CONTENT_HEIGHT, "essentia viewport fits grid");
            SimpleAssert.that(
                NekoPocketBottomBand.SLOTS_Y + NekoPocketEssenceColumn.DISTILL_HEIGHT + 16
                    <= NekoPocketBottomBand.HOTBAR_Y,
                "upgrade label fits between distillery and upgrades");
            SimpleAssert.eq(
                view - grid - NekoPocketLeftColumn.GROUP_GAP,
                NekoPocketLeftColumn.viewportHeight(rows),
                "one gap separates the last output row from the balances");
        }
    }

    private static void nativePlayerInventory() {
        List<String> calls = compiledCalls("gui/pocket/NekoPocketBottomBand", "build");
        SimpleAssert.eq(
            1,
            java.util.Collections.frequency(calls, "SlotGroupWidget.playerInventory"),
            "the panel binds the framework inventory once");
        SimpleAssert.eq(
            4,
            NekoPocketBottomBand.HOTBAR_Y - NekoPocketBottomBand.SLOTS_Y - 3 * NekoPocketPanel.GRID,
            "the lower controls follow the native four-pixel hotbar gap");
    }

    private static void fluidGroupsFit() {
        SimpleAssert.eq(84, NekoPocketLeftColumn.viewportHeight(6), "one full group in compact view");
        SimpleAssert.eq(174, NekoPocketLeftColumn.viewportHeight(11), "two full groups in regular view");
        SimpleAssert.eq(48, NekoPocketLeftColumn.TANK_HEIGHT, "tank uses reclaimed readout height");
        for (int group = 0; group < PocketConstants.FLUID_GROUP_COUNT; group++) {
            SimpleAssert.eq(90 * group, NekoPocketLeftColumn.groupTop(group), "six-pixel gap between fluid groups");
        }
        SimpleAssert.eq(
            NekoPocketLeftColumn.FLUID_AREA_HEIGHT,
            NekoPocketLeftColumn.groupTop(4) + NekoPocketLeftColumn.GROUP_HEIGHT,
            "final output is reachable");
    }

    private static void slotMath321WithNegativeControls() {
        final int storage = PocketInventory.STORAGE_SLOTS;
        final int fluid = PocketInventory.FLUID_INTERACTION_SLOTS;
        final int distill = PocketInventory.DISTILL_INPUT_SLOTS;
        final int bind = PocketInventory.BIND_SLOTS;
        final int upgrade = PocketInventory.UPGRADE_SLOTS;
        final int backpack = PocketConstants.PLAYER_BACKPACK_SLOTS;
        SimpleAssert.eq(207, storage, "中栏 = 23 行 × 9 列 = 207");
        SimpleAssert.eq(60, fluid, "流体交互 = 60");
        SimpleAssert.eq(12, distill, "蒸馏输入 = 2 行 × 6 列 = 12");
        SimpleAssert.eq(1, bind, "绑定格 = 1");
        SimpleAssert.eq(5, upgrade, "升级插件格 = PocketUpgradeType 枚举数 = 5（R95）");
        SimpleAssert.eq(36, backpack, "玩家背包 = 9 × 4 = 36（框架造，不经工厂）");
        SimpleAssert.eq(321, storage + fluid + distill + bind + upgrade + backpack, "★六块加总 = 207+60+12+1+5+36 = 321");
        SimpleAssert.eq(285, storage + fluid + distill + bind + upgrade, "工厂五块 = 285");
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        SimpleAssert.eq(Boolean.FALSE, throwsIllegalState(285, 36), "285 + 36 = 321 ⇒ 不抛");
        SimpleAssert.that(throwsIllegalState(284, 36), "★320 必抛：工厂少一格（中栏少接一列就是这个形态）");
        SimpleAssert.that(throwsIllegalState(286, 36), "★322 必抛：工厂多一格");
        SimpleAssert.that(throwsIllegalState(285, 35), "★320 的另一半：背包少一格（隐形槽）");
        SimpleAssert.that(throwsIllegalState(285, 37), "★322 的另一半：背包多一格");
        SimpleAssert.that(throwsIllegalState(284, 37), "★合计仍 321 但两项各自都错 ⇒ 必须抛");
    }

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

        ops.injectCalls = 0;
        final PocketChannelRunner.Report second = PocketChannelRunner.runInjectBatch(bindingsOf(CELL_A), ops, 1, null);
        SimpleAssert.eq(0, second.transferred, "元件已满时不再穿任何东西");
        SimpleAssert.eq(PocketReceipt.FULL, second.lastReceipt, "元件满必须是独立回执码");
        SimpleAssert.eq(3, ops.injectCalls, "★满照样跳过该来源继续（3 槽 3 次），不再一次就 break");
        SimpleAssert.eq(3, second.full, "满的计数与拒收分开");
        SimpleAssert.eq(0, second.filterRejected, "满不得算成拒收");
    }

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

        final NBTTagCompound root = writeNbt(config::writeTo);
        final PocketFilterConfig back = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(5, back.size(), "五条声明往返后条数不变（中栏两条 + 流体两条 + 源质一条）");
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

        final NBTTagCompound itemEntry = domainOf(root).getTagList(PocketConstants.FILTER_ITEMS, 10)
            .getCompoundTagAt(0);
        SimpleAssert.that(itemEntry.hasKey(PocketConstants.FILTER_SLOT, 3), "落档必须带 slotIndex 键（TAG_Int=3）");
        SimpleAssert.eq(0, itemEntry.getInteger(PocketConstants.FILTER_SLOT), "索引 0 必须原样落档");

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

        SimpleAssert.that(config.add(9, item(9, 262, 3, "BB")), "另一格声明同一载荷应可加入");
        SimpleAssert.eq(3, config.size(), "同载荷不同槽 ⇒ 三条");
    }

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

        final ItemStack otherDamage = stackDistill(60, 9);
        gate.putDistill(otherDamage, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 5 }));
        final PocketDistillDriver.Batch three = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { first, otherDamage, second }, gate, new PocketEssenceStore());
        SimpleAssert.eq(3, three.sourceCount, "三格 ⇒ 三落点（同物同理，damage 不并格）");
        SimpleAssert.eq(15, three.points, "三格各产 5 点");
        SimpleAssert.eq(3, gate.aspectQueries.size(), "★记忆表是<b>每批一份</b>：本批两种签名 ⇒ 再问两次（累计 3）");
    }

    private static void slotMathAndProducts() {
        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        SimpleAssert.eq(285, PocketSlots.FACTORY_REAL_SLOTS, "Expanded pocket layout  285");
        SimpleAssert.eq(
            207 + 60 + 12 + 1 + 5 + 36,
            PocketInventory.STORAGE_SLOTS + PocketInventory.FLUID_INTERACTION_SLOTS
                + PocketInventory.DISTILL_INPUT_SLOTS
                + PocketInventory.BIND_SLOTS
                + PocketInventory.UPGRADE_SLOTS
                + PocketConstants.PLAYER_BACKPACK_SLOTS,
            "总格数");
        SimpleAssert.eq(
            PocketInventory.UPGRADE_SLOTS,
            PocketUpgradeType.values().length,
            "★升级格数 = PocketUpgradeType 枚举数（槽号=位图位=ordinal 三空间同下标，R95）");
        SimpleAssert.eq(207, PocketInventory.STORAGE_SLOTS, "Expanded pocket layout  207");
        SimpleAssert.eq(23, PocketSlots.STORAGE_ROWS, "23 行");
        SimpleAssert.eq(9, PocketSlots.STORAGE_COLUMNS, "★中栏 9 列（R80① 定稿，旧 10 列）");
        SimpleAssert.eq(
            PocketInventory.STORAGE_SLOTS,
            PocketSlots.STORAGE_ROWS * PocketSlots.STORAGE_COLUMNS,
            "行数 × 列数必须等于格数（矩阵与常量不得半改）");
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
        SimpleAssert.eq(
            PocketConstants.ESSENCE_DISPLAY_GRID,
            NekoPocketEssenceColumn.ESSENCE_COLUMNS * NekoPocketEssenceColumn.ESSENCE_ROWS,
            "源质盘 6 × 20 = 120");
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
        SimpleAssert.eq(36, PocketConstants.PLAYER_BACKPACK_SLOTS, "框架绑定的背包格数 = 9 × 4（★与面板画的格数同源，否则出现隐形槽）");
        SimpleAssert.eq(36, PocketSlots.PLAYER_BACKPACK_SLOTS, "PocketSlots 侧的背包口径必须与常量一致（不另立数字）");
        SimpleAssert.eq(
            PocketConstants.PLAYER_BACKPACK_COLUMNS * PocketConstants.PLAYER_BACKPACK_ROWS,
            PocketConstants.PLAYER_BACKPACK_SLOTS,
            "背包格数 = 列 × 行（派生）");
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
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isValidTank(30), "tank 30 越界");
        SimpleAssert.eq(Boolean.FALSE, PocketInventory.isValidTank(-1), "tank -1 越界");
    }

    private static void realSlotCountAssertion() {
        PocketInventory inventory = PocketInventory.readFrom(null);
        for (int delta : new int[] { -1, 0, 1 }) {
            PocketSlots slots = new PocketSlots();
            for (int i = 0; i < PocketInventory.STORAGE_SLOTS + delta; i++) {
                slots.storage(inventory, i % PocketInventory.STORAGE_SLOTS);
            }
            for (int i = 0; i < PocketInventory.FLUID_INTERACTION_SLOTS; i++) slots.fluidInteraction(inventory, i);
            for (int i = 0; i < PocketInventory.DISTILL_INPUT_SLOTS; i++) slots.distillInput(inventory, i);
            slots.bind(inventory);
            for (int i = 0; i < PocketInventory.UPGRADE_SLOTS; i++) slots.upgradeCell(inventory, i);
            SimpleAssert.eq(285 + delta, slots.createdRealSlots(), "factory inventory");
            SimpleAssert.eq(delta != 0, throwsIllegalState(slots), "reject missing and duplicate slots");
        }
    }

    private static void storageGroupShapeRoundTripPinsLibraryKeys() {
        final PocketInventory source = PocketInventory.readFrom(null);
        SimpleAssert.eq(
            207,
            source.storage()
                .getSlots(),
            "构造期固定 207 格");
        for (int index = 0; index < 128; index++) {
            source.storage()
                .setStackInSlot(index, stackOf(1, (index % 64) + 1));
        }
        final NBTTagCompound root = writeNbt(source::writeTo);
        final NBTTagCompound group = root.getCompoundTag(PocketConstants.ITEM_CONTENTS);
        SimpleAssert.that(group != null, "有货的中栏必须落档");
        SimpleAssert.eq(207, group.getInteger("Size"), "存档写入当前容量");
        SimpleAssert.eq(
            128,
            group.getTagList("Items", 10)
                .tagCount(),
            "只写有货的格（128 件）");

        final PocketInventory restored = PocketInventory.readFrom(root);
        for (int index = 0; index < 128; index++) {
            SimpleAssert.eq((index % 64) + 1, restored.storageStack(index).stackSize, "exact stack count " + index);
        }
        SimpleAssert.eq(null, restored.storageStack(206), "unoccupied tail stays empty");
        group.setInteger("Size", Integer.MAX_VALUE);
        NBTTagCompound before = (NBTTagCompound) root.copy();
        assertThrowsIllegalState(() -> PocketInventory.readFrom(root), "oversize group must fail closed");
        SimpleAssert.eq(before, root, "no mutation on bad group size");
        group.setInteger("Size", PocketInventory.STORAGE_SLOTS);
        final NBTTagList items = group.getTagList("Items", 10);
        final NBTTagCompound far = new NBTTagCompound();
        far.setInteger("Slot", PocketInventory.STORAGE_SLOTS);
        far.setInteger("id", 1);
        far.setInteger("Count", 1);
        items.appendTag(far);
        final NBTTagCompound dirtyRoot = new NBTTagCompound();
        dirtyRoot.setTag(PocketConstants.ITEM_CONTENTS, group);
        assertThrowsIllegalState(
            () -> PocketInventory.readFrom(dirtyRoot),
            "Out-of-range entries reject loading instead of being discarded");
        SimpleAssert.eq(129, items.tagCount(), "Original entries survive rejection");

        final NBTTagCompound empty = writeNbt(PocketInventory.readFrom(null)::writeTo);
        SimpleAssert.eq(Boolean.FALSE, empty.hasKey(PocketConstants.ITEM_CONTENTS), "空区一律 removeTag");
    }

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
        SimpleAssert.eq(3, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot"), "槽位底边距 = 3（R75 上限）");
        SimpleAssert.eq(3, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot_tall"), "流体槽底边距 = 3");
        SimpleAssert.that(
            PocketGuiTextureContract.sliceMarginOf("POCKET_C2_slot") <= PocketGuiTextureContract.MAX_SLOT_SLICE_MARGIN,
            "槽位边距不得超过 MAX_SLOT_SLICE_MARGIN");
        SimpleAssert.eq(-1, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_corner"), "包角非 9-slice ⇒ 1:1 贴");
        SimpleAssert.eq(-1, PocketGuiTextureContract.sliceMarginOf("POCKET_C2_rivet"), "铆钉非 9-slice ⇒ 1:1 贴");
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
        SimpleAssert.eq(
            "src/main/resources/assets/gtit/textures/gui/pocket/POCKET_C2_panel.png",
            PocketGuiTextureContract.assetPathOf("POCKET_C2_panel"),
            "★落地路径与兄弟片的交付目录必须逐字一致（本片不写该目录，只引用）");
        PocketGuiTextureContract.validate();
    }

    private static void stackOffGuardUsesEffectiveStorageLimitFalse() {
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.STACK);
        final PocketInventory inv = PocketInventory.readFrom(root);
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
        final PocketUpgradeGuards.OffVerdict v3 = PocketUpgradeGuards
            .canTurnOff(PocketUpgradeType.STACK, null, null, null);
        SimpleAssert.that(v3.allowed(), "无会话且无游标 ⇒ 放行（P-2 下切换只发生在面板内，本支是防御性回落）");
        SimpleAssert.that(!v3.storageScanned(), "★但据实报「中栏没参与扫描」（不许被读成「扫过、没问题」= 第二种假绿）");
        SimpleAssert.eq(-1, v3.stacksOverBase(), "探针读数 −1 = 未测，不是 0 = 干净");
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

    private static void configPanelGeometryWithinSecondaryCaps() {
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
            SimpleAssert.that(
                PocketConfigPanel.MARGIN + PocketConfigPanel.switchRowWidthOf(type) + PocketConfigPanel.MARGIN <= width,
                "★" + type + " 行带横向闭合");
            for (final PocketConfigPanel.Section section : PocketConfigPanel.sectionsOf(type)) {
                SimpleAssert.that(
                    PocketConfigPanel.CONTENT_TOP + PocketConfigPanel.sectionContentHeight(section)
                        <= height - PocketConfigPanel.BOTTOM_STACK,
                    "★" + type + " 内容段纵向不顶出（段 " + section + "）");
            }
            footprints.add(width + "x" + height);
            final java.util.List<PocketConfigPanel.Section> sections = PocketConfigPanel.sectionsOf(type);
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

        SimpleAssert.eq(321, PocketSlots.TOTAL_REAL_SLOTS, "Expanded pocket layout  321");
        SimpleAssert.eq(
            PocketConfigPanel.MAGE_CONTENT_WIDTH,
            PocketConfigPanel.modeRowCount() * PocketConfigPanel.MODE_COLUMN_WIDTH
                + (PocketConfigPanel.modeRowCount() - 1) * PocketConfigPanel.MODE_COLUMN_GAP,
            "★魔法使三列恰好收满内容段可用宽（3×76 + 2×2 = 232，旧「框内 75 宽」随框作废）");
        SimpleAssert.eq(
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGE) - PocketConfigPanel.BOTTOM_STACK,
            PocketConfigPanel.CONTENT_TOP + PocketConfigPanel.MAGE_MODE_STACK_HEIGHT,
            "★魔法使模式段下沿恰好落在底部两件之上（去框后段高 = 面高的派生腿）");
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 配置面板像素账【未验】（★不是通过）");
            return;
        }
        for (final java.util.List<String> lang : new java.util.List[] { zh, en }) {
            for (final PocketUpgradeType type : PocketUpgradeType.values()) {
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
            }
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
            assertSingleReadoutLine(
                lang,
                PocketConfigPanel.READOUT_FREQ_KEY,
                PocketConfigPanel.FREQ_LABEL_WIDTH,
                "通道面频率档读数",
                Integer.valueOf(PocketConstants.CHANNEL_FREQ_SECONDS_MAX));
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
        }
    }

    private static int contentBoxOf(PocketUpgradeType type) {
        return PocketConfigPanel.panelWidthOf(type) - 2 * PocketConfigPanel.MARGIN;
    }

    private static void assertSingleReadoutLine(java.util.List<String> lang, String key, int box, String what,
        Object... args) {
        final int w = residentLogicalWidth(formatLang(lang, key, args));
        final int lines = (int) Math.ceil(w * PocketConfigPanel.BODY_TEXT_SCALE / box);
        SimpleAssert
            .that(lines <= 1, "★" + what + "一行放得下（键 " + key + " 逻辑宽 " + w + " 盒宽 " + box + " ⇒ " + lines + " 行）");
    }

    private static final String[] CONFIG_NAME_KEYS = { "item.neko_pocket_upgrade_capacity.name",
        "item.neko_pocket_upgrade_stack.name", "item.neko_pocket_upgrade_magnet.name",
        "item.neko_pocket_upgrade_channel_persist.name", "item.neko_pocket_upgrade_mage.name" };

    private static void guiAndStorageLimitsAgree() {
        final ItemStack herb = new ItemStack(FakeStack16Item.INSTANCE, 16, 0);
        final ItemStack axe = new ItemStack(FakeUnstackableItem.INSTANCE, 1, 0);
        for (int count = 0; count <= PocketConstants.STACK_UPGRADE_MAX_COUNT; count++) {
            PocketInventory inventory = PocketInventory.readFrom(null);
            int installed = count;
            inventory.setStackCountProbe(() -> installed);
            inventory.setClientStackMirror(() -> installed > 0);
            ModularSlot slot = new PocketSlots().storage(inventory, 0);
            for (ItemStack item : new ItemStack[] { herb, axe, stackOf(1, 64) }) {
                int cap = PocketInventory.effectiveStorageLimit(count, item);
                SimpleAssert.eq(cap, ModularContainer.stackLimit(slot, item), "MUI2 transfer respects per-item cap");
                ItemStack probe = item.copy();
                probe.stackSize = cap + 1;
                ItemStack remainder = inventory.storage()
                    .insertItem(0, probe, true);
                SimpleAssert.eq(1, remainder.stackSize, "insertion simulation and GUI agree");
                SimpleAssert.eq(null, inventory.storageStack(0), "simulation preserves the original slot");
            }
        }
        final NBTTagCompound upRoot = new NBTTagCompound();
        PocketUpgrades.install(upRoot, PocketUpgradeType.STACK);
        final PocketInventory up = PocketInventory.readFrom(upRoot);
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
            "不可堆叠的物品不能合并");
    }

}

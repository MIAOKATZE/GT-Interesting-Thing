// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketBindingTest {

    private PocketBindingTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("绑定表NBT往返与顺序保持", PocketBindingTest::bindingRoundTripKeepsOrder);
        cases.put("绑定表陈旧重复档折叠", PocketBindingTest::bindingReadFoldsLegacyDuplicates);
        cases.put("bind_position_roundtrip", PocketBindingTest::bindPositionRoundTrip);
        cases.put("bind_identity_dedup_overwrite_position", PocketBindingTest::bindIdentityDedupOverwritesPosition);
        cases.put("绑定表逐条mode与缺键回落", PocketBindingTest::bindingPerEntryModeAndMissingKeys);
        cases.put("unbind_last_and_clear_all_semantics", PocketBindingTest::unbindLastAndClearAllSemantics);
        cases.put(
            "bind_two_distinct_uuids_keeps_two_rows_in_memory_nbt_and_blob",
            PocketBindingTest::bindTwoDistinctUuidsKeepsTwoRows);
        cases.put(
            "bind_new_cell_without_identity_materializes_and_succeeds",
            PocketBindingTest::bindNewCellWithoutIdentityMaterializesAndSucceeds);
        cases.put("bind_receipt_distinguishes_four_states", PocketBindingTest::bindReceiptDistinguishesFourStates);
        cases.put("bind_row_corruption_is_local", PocketBindingTest::invalidRowsDoNotHideHealthyBindings);
        cases.put("bind_position_glyphs", PocketBindingTest::bindingCoordinatesHaveVisibleSeparators);
        TestRunner.run(PocketBindingTest.class, cases);
    }

    private static void bindTwoDistinctUuidsKeepsTwoRows() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bindings.bind(CELL_A, PocketConstants.MODE_DISK_UUID), "第一枚（CELL_A）绑定应新增条目");
        SimpleAssert.that(
            bindings.bind(CELL_B, PocketConstants.MODE_DISK_UUID),
            "★第二枚（CELL_B，不同 uuid）绑定也必须新增条目 —— 复现点就在这一步的返回值");
        SimpleAssert.eq(2, bindings.size(), "★环①：连续绑两枚不同 uuid 后 size() 必须是 2");
        SimpleAssert.eq(
            2,
            bindings.entries()
                .size(),
            "entries() 也必须是两条（顺序即轮转外层序）");
        SimpleAssert.eq(
            CELL_A,
            bindings.entries()
                .get(0).id,
            "第一条是先到的那枚（★不得被后一条挤掉）");
        SimpleAssert.eq(
            CELL_B,
            bindings.entries()
                .get(1).id,
            "第二条是后到那枚");
        SimpleAssert.that(bindings.contains(CELL_A), "contains 认得第一枚");
        SimpleAssert.that(bindings.contains(CELL_B), "contains 认得第二枚");
        SimpleAssert.that(bindings.hasRoom(), "两枚远未到 MAX_BOUND_CELLS=64 ⇒ 仍应有空位");

        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);
        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(2, back.size(), "★环②：NBT 往返后仍必须是 2 条（塌回 1 = 写侧覆盖或读侧键撞）");
        SimpleAssert.eq(
            CELL_A,
            back.entries()
                .get(0).id,
            "往返后第一条身份不变");
        SimpleAssert.eq(
            CELL_B,
            back.entries()
                .get(1).id,
            "往返后第二条身份不变");

        final List<NekoPocketBottomBand.Row> rows = new ArrayList<>();
        for (PocketCellBindings.Entry entry : back.entries()) {
            rows.add(
                new NekoPocketBottomBand.Row(
                    entry.id,
                    NekoPocketBottomBand.Row.STATUS_UNLOCATED,
                    PocketConstants.UNLOCATED,
                    PocketConstants.UNLOCATED,
                    PocketConstants.UNLOCATED,
                    PocketConstants.UNLOCATED,
                    PocketConstants.UNLOCATED));
        }
        final String blob = NekoPocketBottomBand.Row.compose(rows);
        SimpleAssert.eq(
            2,
            NekoPocketBottomBand.Row.parse(blob)
                .size(),
            "★环③：绑定行 blob 解码后必须仍是 2 行（只解出 1 行 = 玩家「只能看到一个」的直接根因）");
        final String unlocated = "|" + PocketConstants.UNLOCATED
            + "|"
            + PocketConstants.UNLOCATED
            + "|"
            + PocketConstants.UNLOCATED
            + "|"
            + PocketConstants.UNLOCATED
            + "|"
            + PocketConstants.UNLOCATED;
        final String productionShape = CELL_A + "|"
            + NekoPocketBottomBand.Row.STATUS_UNLOCATED
            + unlocated
            + ";"
            + CELL_B
            + "|"
            + NekoPocketBottomBand.Row.STATUS_UNLOCATED
            + unlocated;
        final List<NekoPocketBottomBand.Row> parsed = NekoPocketBottomBand.Row.parse(productionShape);
        SimpleAssert.eq(2, parsed.size(), "★生产形状的 blob（两枚未定位）也必须解出 2 行");
        SimpleAssert.eq(CELL_A, parsed.get(0).id, "生产形状解出的第一枚身份");
        SimpleAssert.eq(CELL_B, parsed.get(1).id, "生产形状解出的第二枚身份");
        SimpleAssert
            .that(parsed.get(0).status != NekoPocketBottomBand.Row.STATUS_LOCATED, "未定位行不得被解成已定位（bind.unlocated 是正常态）");
    }

    private static final class LazyIdentityCell implements PocketBindFlow.Identity {

        private final String uuid;
        private final boolean materializable;
        private String written;
        int reads;
        int materializations;

        LazyIdentityCell(String uuid, boolean materializable) {
            this.uuid = uuid;
            this.materializable = materializable;
        }

        @Override
        public String read() {
            reads++;
            return written;
        }

        @Override
        public void materialize() {
            materializations++;
            if (materializable && written == null) {
                written = uuid;
            }
        }
    }

    private static void bindNewCellWithoutIdentityMaterializesAndSucceeds() {
        final LazyIdentityCell precondition = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(null, precondition.read(), "★前置条件：从未进过驱动器的新元件读不到身份（R81 根因形状）");
        SimpleAssert.eq(1, precondition.reads, "读一次就够（读侧不写 NBT，两端都能读）");

        final PocketCellBindings bindings = new PocketCellBindings();

        final LazyIdentityCell clientCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.NO_IDENTITY,
            PocketBindFlow.bind(bindings, true, clientCell, false),
            "客户端点绑定 ⇒ 无身份（★不是 slot_hint：格子里确实有元件）");
        SimpleAssert.eq(0, clientCell.materializations, "★客户端一次都不许调用 materialize()");
        SimpleAssert.eq(1, clientCell.reads, "客户端只读一次，读到空就收工");
        SimpleAssert.eq(0, bindings.size(), "客户端那一跳不写表");

        final LazyIdentityCell serverCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.ADDED,
            PocketBindFlow.bind(bindings, true, serverCell, true),
            "服务端点绑定 ⇒ 物化身份后新增成功（★修前这里是误导回执）");
        SimpleAssert.eq(1, serverCell.materializations, "服务端只物化一次（第二次点击不该再写 NBT）");
        SimpleAssert.eq(2, serverCell.reads, "★读两次 = 物化前 1 次 + 物化后**重读** 1 次（少一次就是没重读、拿返回值当真相）");
        SimpleAssert.eq(1, bindings.size(), "新元件绑定后 size = 1");
        SimpleAssert.that(bindings.contains(CELL_A), "物化出来的身份就是表里那条");

        final LazyIdentityCell secondCell = new LazyIdentityCell(CELL_B, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.FULL,
            PocketBindFlow.bind(bindings, true, secondCell, true),
            "★第二枚不同身份 ⇒ FULL（已达 ALLOWED_BOUND_CELLS）");
        SimpleAssert.eq(1, bindings.size(), "绑定表仍只有第一枚，第二枚不得进表");
        SimpleAssert.that(!bindings.contains(CELL_B), "第二枚的身份没有进表");
        SimpleAssert.eq(1, secondCell.materializations, "★被拒也要物化过一次（否则玩家解绑第一枚后还得把元件再塞回去重新触发）");
        final LazyIdentityCell rebindSame = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.DUPLICATE,
            PocketBindFlow.bind(bindings, true, rebindSame, true),
            "表已满时同身份重绑仍走 DUPLICATE（R81 口径：contains 那一支永远先行放行）");
        SimpleAssert.eq(1, bindings.size(), "同身份重绑不涨条目");

        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);
        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(1, back.size(), "物化 + 绑定后的 NBT 往返仍是 1 条");
        SimpleAssert.eq(
            CELL_A,
            back.entries()
                .get(0).id,
            "往返后第一条身份不变");

        final PocketCellBindings stuffed = new PocketCellBindings();
        for (int index = 0; index < PocketConstants.MAX_BOUND_CELLS; index++) {
            SimpleAssert.that(stuffed.bind(uuidOf(index), PocketConstants.MODE_DISK_UUID), "装满上限内每条都新增");
        }
        final LazyIdentityCell overflow = new LazyIdentityCell(uuidOf(900), true);
        SimpleAssert.eq(
            PocketBindFlow.Result.FULL,
            PocketBindFlow.bind(stuffed, true, overflow, true),
            "表满 ⇒ FULL（★身份照样被物化出来，但条目不涨，旧口径逐字保留）");
        SimpleAssert.eq(PocketConstants.MAX_BOUND_CELLS, stuffed.size(), "★MAX_BOUND_CELLS 未被本次修复改动，且表满不产生第二条目");
    }

    private static void bindReceiptDistinguishesFourStates() {
        final Map<String, String> keys = new LinkedHashMap<>();
        for (PocketBindFlow.Result result : PocketBindFlow.Result.FOUR_STATES) {
            final String key = PocketBindFlow.langKeyOf(result);
            SimpleAssert.that(key != null && key.startsWith("gtit.pocket.bind."), result + " 必须有 gtit.pocket.bind.* 键");
            keys.put(result.name(), key);
        }
        SimpleAssert.eq(4, PocketBindFlow.Result.FOUR_STATES.length, "四态枚举恰好四个（表满 FULL 是第五态，沿用 R43a 的旧键）");
        SimpleAssert.eq("gtit.pocket.bind.added", keys.get("ADDED"), "成功 → bind.added（修前静默不发回执）");
        SimpleAssert.eq("gtit.pocket.bind.slot_hint", keys.get("NOT_A_CELL"), "非元件 → 旧键 slot_hint（★唯一措辞与事实相符的一支）");
        SimpleAssert
            .eq("gtit.pocket.bind.no_identity", keys.get("NO_IDENTITY"), "无身份 → 新键 no_identity（★不得复用 slot_hint）");
        SimpleAssert.eq("gtit.pocket.bind.dup", keys.get("DUPLICATE"), "同身份重绑 → 新键 dup（修前完全静默）");
        final Set<String> distinct = new LinkedHashSet<>(keys.values());
        SimpleAssert.eq(4, distinct.size(), "★四态回执键必须两两不同（相同 = 玩家仍分不清这四种情况）");
        SimpleAssert.that(
            !distinct.contains("gtit.pocket.bind.slot_hint") || distinct.size() == 4,
            "slot_hint 只许出现在 NOT_A_CELL 一支");

        final PocketCellBindings bindings = new PocketCellBindings();

        final LazyIdentityCell notCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.NOT_A_CELL,
            PocketBindFlow.bind(bindings, false, notCell, true),
            "格内非元件 ⇒ NOT_A_CELL");
        SimpleAssert.eq(0, notCell.materializations, "★非元件不得触发物化（否则误导文案换了个方向）");
        SimpleAssert.eq(0, bindings.size(), "非元件不写表");

        final LazyIdentityCell stubborn = new LazyIdentityCell(CELL_A, false);
        SimpleAssert.eq(
            PocketBindFlow.Result.NO_IDENTITY,
            PocketBindFlow.bind(bindings, true, stubborn, true),
            "物化失败 ⇒ NO_IDENTITY");
        SimpleAssert.eq(1, stubborn.materializations, "服务端确实试过物化一次");
        SimpleAssert.eq(0, bindings.size(), "无身份不写表");

        SimpleAssert.eq(
            PocketBindFlow.Result.ADDED,
            PocketBindFlow.bind(bindings, true, new LazyIdentityCell(CELL_A, true), true),
            "有身份（或物化得出）⇒ ADDED");

        final PocketBindFlow.Result again = PocketBindFlow
            .bind(bindings, true, new LazyIdentityCell(CELL_A, true), true);
        SimpleAssert.eq(PocketBindFlow.Result.DUPLICATE, again, "同身份第二次 ⇒ DUPLICATE（修前静默）");
        SimpleAssert.eq(1, bindings.size(), "★同身份重绑不涨条目（追加语义只认不同身份，R81 无罪面①）");
        SimpleAssert.that(
            !keys.get("DUPLICATE")
                .equals(keys.get("ADDED")),
            "同身份重绑的回执必须与新增不同（修前两者都无回执）");
    }

    private static void invalidRowsDoNotHideHealthyBindings() {
        String bad = CELL_A + "||1|2|3|4|5;bad;bad|N|x|1|2|3|4;";
        String good = CELL_B + "|L|-1|100|77|200|4";
        List<NekoPocketBottomBand.Row> rows = NekoPocketBottomBand.Row.parse(bad + good);
        SimpleAssert.eq(1, rows.size(), "bad rows are isolated");
        SimpleAssert.eq(good, NekoPocketBottomBand.Row.compose(rows), "next valid cell remains visible");
    }

    private static void bindingRoundTripKeepsOrder() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bind(bindings, CELL_B), "首次绑定应成功");
        SimpleAssert.that(bind(bindings, CELL_A), "第二枚绑定应成功");
        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);

        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(2, back.size(), "往返后条数不变");
        SimpleAssert.eq(Arrays.asList(CELL_B, CELL_A), back.cells(), "往返后必须保持绑定顺序");
    }

    private static void bindingReadFoldsLegacyDuplicates() {
        final NBTTagList list = new NBTTagList();
        list.appendTag(bindingEntry(CELL_A));
        list.appendTag(bindingEntry(CELL_A));
        list.appendTag(bindingEntry(CELL_B));
        list.appendTag(new NBTTagCompound());
        final NBTTagCompound root = new NBTTagCompound();
        root.setTag(PocketConstants.BOUND_CELLS, list);

        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(Arrays.asList(CELL_A, CELL_B), back.cells(), "陈旧档里的重复/空条目必须在读档时折叠");
        SimpleAssert.eq(
            Boolean.FALSE,
            back.entry(CELL_A)
                .located(),
            "缺位置键的条目读回即未定位");
        SimpleAssert.eq(PocketConstants.UNLOCATED, back.entry(CELL_A).slotIndex, "未定位哨兵 = Integer.MIN_VALUE");
    }

    private static void bindPositionRoundTrip() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bindings.bind(CELL_A, 0, 128, 64, -200, 5, PocketConstants.MODE_DISK_UUID), "带位置快照的绑定应成功");
        SimpleAssert.that(
            bindings.bind(CELL_B, -1, 9_999, 7, -8_888, PocketConstants.UNLOCATED, PocketConstants.MODE_DISK_UUID),
            "第二枚带位置的绑定应成功");
        SimpleAssert.that(
            bindings.entry(CELL_A)
                .located(),
            "已定位条目 located() 为真");
        SimpleAssert.eq(
            Boolean.FALSE,
            bindings.entry(CELL_B)
                .located(),
            "槽号仍是哨兵 ⇒ 整体算未定位（五键要么齐、要么不算定位过）");

        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);
        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        assertEntryEquals(
            new PocketCellBindings.Entry(CELL_A, PocketConstants.MODE_DISK_UUID, 0, 128, 64, -200, 5),
            back.entry(CELL_A),
            "带位置条目逐字段往返");
        assertEntryEquals(
            new PocketCellBindings.Entry(
                CELL_B,
                PocketConstants.MODE_DISK_UUID,
                -1,
                9_999,
                7,
                -8_888,
                PocketConstants.UNLOCATED),
            back.entry(CELL_B),
            "半哨兵条目逐字段往返");

        final PocketCellBindings bare = new PocketCellBindings();
        SimpleAssert.that(bind(bare, CELL_A), "未定位绑定应成功");
        final NBTTagCompound bareRoot = new NBTTagCompound();
        bare.writeTo(bareRoot);
        final PocketCellBindings bareBack = PocketCellBindings.readFrom(bareRoot);
        assertEntryEquals(bare.entry(CELL_A), bareBack.entry(CELL_A), "未定位条目逐字段往返");
        SimpleAssert.eq(
            Boolean.FALSE,
            bareBack.entry(CELL_A)
                .located(),
            "未定位条目往返后仍未定位");
    }

    private static void bindIdentityDedupOverwritesPosition() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bindings.bind(CELL_A, 0, 1, 2, 3, 4, PocketConstants.MODE_DISK_UUID), "首绑成功");
        SimpleAssert.that(bindings.bind(CELL_B, 0, 9, 9, 9, 9, PocketConstants.MODE_DISK_UUID), "第二枚成功");
        SimpleAssert
            .eq(Boolean.FALSE, bindings.bind(CELL_A, 0, 70, 71, 72, 1, PocketConstants.MODE_DISK_UUID), "重复身份不追加条目");
        SimpleAssert.eq(2, bindings.size(), "表里仍是两枚");
        SimpleAssert.eq(Arrays.asList(CELL_A, CELL_B), bindings.cells(), "绑定序不受重绑影响（首绑位置保持）");
        final PocketCellBindings.Entry moved = bindings.entry(CELL_A);
        SimpleAssert.eq(70, moved.x, "重复绑定覆盖位置快照的 x");
        SimpleAssert.eq(1, moved.slotIndex, "重复绑定覆盖位置快照的槽号");

        SimpleAssert.that(bindings.recordLocation(CELL_B, 0, 5, 6, 7, 2), "回填应报变化");
        SimpleAssert.eq(5, bindings.entry(CELL_B).x, "回填写进 x");
        SimpleAssert.eq(Boolean.FALSE, bindings.recordLocation(CELL_B, 0, 5, 6, 7, 2), "同值回填不算变化");
        SimpleAssert.eq(Boolean.FALSE, bindings.recordLocation(uuidOf(12345), 0, 1, 1, 1, 1), "未绑定身份不得回填");
    }

    private static void bindingPerEntryModeAndMissingKeys() {
        final PocketCellBindings bindings = new PocketCellBindings();
        bindings.bind(CELL_A, PocketConstants.MODE_DISK_UUID);
        bindings.bind(CELL_B, 0, 1, 2, 3, 4, (byte) 7);
        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);
        final NBTTagList list = root.getTagList(PocketConstants.BOUND_CELLS, 10);
        SimpleAssert.eq(
            PocketConstants.MODE_DISK_UUID,
            list.getCompoundTagAt(0)
                .getByte(PocketConstants.ENTRY_MODE),
            "第一条 mode 逐条落档");
        SimpleAssert.eq(
            (byte) 7,
            list.getCompoundTagAt(1)
                .getByte(PocketConstants.ENTRY_MODE),
            "第二条 mode 独立落档（表级字段做不到这一点）");
        for (int i = 0; i < 2; i++) {
            final NBTTagCompound entry = list.getCompoundTagAt(i);
            for (String key : new String[] { PocketConstants.ENTRY_DIM, PocketConstants.ENTRY_X,
                PocketConstants.ENTRY_Y, PocketConstants.ENTRY_Z, PocketConstants.ENTRY_SLOT }) {
                SimpleAssert.that(entry.hasKey(key, 3), "位置五键必须逐条写出（缺键即内存/落档形状不一致），实缺 " + key);
            }
        }
        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq((byte) 7, back.entry(CELL_B).mode, "mode 往返");
        SimpleAssert.eq(PocketConstants.MODE_DISK_UUID, back.entry(CELL_A).mode, "未定位条目的 mode 往返");

        final NBTTagCompound foreign = new NBTTagCompound();
        foreign.setTag(PocketConstants.BOUND_CELLS, listOf(bindingEntry(CELL_A), bindingEntry(CELL_B)));
        foreign.setTag(PocketConstants.ESSENCE, new NBTTagCompound());
        SimpleAssert.eq(
            2,
            PocketCellBindings.readFrom(foreign)
                .size(),
            "无关键不得干扰绑定表读取");
    }

    private static void assertEntryEquals(PocketCellBindings.Entry expected, PocketCellBindings.Entry actual,
        String label) {
        if (actual == null) {
            throw new AssertionError(label + "：读回为空");
        }
        SimpleAssert.eq(expected.id, actual.id, label + " 的 id");
        SimpleAssert.eq(expected.mode, actual.mode, label + " 的 mode");
        SimpleAssert.eq(expected.dim, actual.dim, label + " 的 dim");
        SimpleAssert.eq(expected.x, actual.x, label + " 的 x");
        SimpleAssert.eq(expected.y, actual.y, label + " 的 y");
        SimpleAssert.eq(expected.z, actual.z, label + " 的 z");
        SimpleAssert.eq(expected.slotIndex, actual.slotIndex, label + " 的 slotIndex");
        SimpleAssert.eq(expected.located(), actual.located(), label + " 的 located()");
    }

    private static void unbindLastAndClearAllSemantics() {
        final PocketCellBindings bindings = new PocketCellBindings();
        bindings.bind(CELL_A, PocketConstants.MODE_DISK_UUID);
        bindings.bind(CELL_B, PocketConstants.MODE_DISK_UUID);
        final String third = uuidOf(7);
        bindings.bind(third, PocketConstants.MODE_DISK_UUID);
        SimpleAssert.eq(Arrays.asList(CELL_A, CELL_B, third), bindings.cells(), "绑定序就是 entries 序（前置条件）");
        SimpleAssert.that(bindings.unbindLast(), "解绑最后一条应成功");
        SimpleAssert.eq(Arrays.asList(CELL_A, CELL_B), bindings.cells(), "★只摘尾部，前两条顺序不变");
        SimpleAssert.that(bindings.unbindLast(), "再摘一次尾部");
        SimpleAssert.eq(Arrays.asList(CELL_A), bindings.cells(), "只剩首条");
        SimpleAssert.that(bindings.unbindLast(), "摘掉最后一条");
        SimpleAssert.eq(Boolean.FALSE, bindings.unbindLast(), "★空表必须返回 false（调用方据此给回执）");
        bindings.bind(CELL_A, PocketConstants.MODE_DISK_UUID);
        bindings.bind(CELL_B, PocketConstants.MODE_DISK_UUID);
        bindings.clear();
        SimpleAssert.that(bindings.isEmpty(), "清空全部 ⇒ 空表");
        SimpleAssert.that(bindings.hasRoom(), "清空后仍可绑定（上限只约束条目数）");
    }

    private static void bindingCoordinatesHaveVisibleSeparators() {
        for (final String langFile : new String[] { "zh_CN", "en_US" }) {
            final java.util.List<String> lang = sourceLinesOrNull(
                "src/main/resources/assets/gtit/lang/" + langFile + ".lang");
            if (lang == null) {
                System.out.println("[NOTE] 读不到 " + langFile + ".lang ⇒ 分隔符半边【未验】（★不是通过）");
                continue;
            }
            SimpleAssert.eq(0, countIdeographicSpaces(lang), "★" + langFile + " 仍含 U+3000（全角空格）⇒ 玩家读到的是那个认不出的符号");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(lang, "gtit.pocket.bind.located="),
                "★bind.located 必须还在（改的是分隔符，不是删键）：" + langFile);
        }
    }

    private static int countIdeographicSpaces(java.util.List<String> lines) {
        int hits = 0;
        for (final String line : lines) {
            if (line.indexOf('　') >= 0) {
                hits++;
            }
        }
        return hits;
    }

    private static NBTTagList listOf(NBTTagCompound... entries) {
        final NBTTagList list = new NBTTagList();
        for (NBTTagCompound entry : entries) {
            list.appendTag(entry);
        }
        return list;
    }

}

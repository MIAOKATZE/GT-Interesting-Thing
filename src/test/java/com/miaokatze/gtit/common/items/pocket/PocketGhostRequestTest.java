// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.cleanroommc.modularui.api.UpOrDown;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest.Tool;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketGhostRequestTest {

    private PocketGhostRequestTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("ghost_slot_composite_key_roundtrip", PocketGhostRequestTest::ghostSlotCompositeKeyRoundTrip);
        cases.put("edit_tools_preserve_stock", PocketGhostRequestTest::editToolsPreserveStock);
        cases.put("relative_steps_use_server_limit", PocketGhostRequestTest::relativeStepsUseServerLimit);
        cases.put("edit_conflicts_are_atomic", PocketGhostRequestTest::editConflictsAreAtomic);
        cases.put("ghost_request_grammar_and_letters", PocketGhostRequestTest::ghostRequestGrammarAndLetters);
        cases.put(
            "ghost_clear_carries_kind_no_cross_clobber",
            PocketGhostRequestTest::ghostClearCarriesKindNoCrossClobber);
        cases.put("ghost_clear_without_kind_rejected", PocketGhostRequestTest::ghostClearWithoutKindIsRejected);
        cases.put("ghost_set_dispatches_kind_from_payload", PocketGhostRequestTest::ghostSetDispatchesKindFromPayload);
        cases.put("ghost_set_region_bounds_rejected", PocketGhostRequestTest::ghostSetRegionBoundsRejected);
        cases.put(
            "ghost_set_empty_or_foreign_payload_rejected",
            PocketGhostRequestTest::ghostSetEmptyOrForeignPayloadRejected);
        cases.put("ghost_request_repeat_is_unchanged", PocketGhostRequestTest::ghostRequestRepeatIsUnchanged);
        cases.put("ghost_request_malformed_rejected", PocketGhostRequestTest::ghostRequestMalformedRejected);
        cases.put("ghost_applied_survives_blob_roundtrip", PocketGhostRequestTest::ghostAppliedSurvivesBlobRoundTrip);
        cases.put(
            "fluid_ghost_index_space_is_thirty_tanks_with_zero_still_valid",
            PocketGhostRequestTest::fluidGhostIndexSpaceSixColumns);
        cases.put(
            "ghost_fixed_parts_full_stock_updates_and_empty_parts",
            PocketGhostRequestTest::ghostFixedPartsFullStockUpdatesAndEmptyParts);
        cases.put("ghost_slots_reject_placement_at_open", PocketGhostRequestTest::ghostSlotsRejectPlacementAtOpen);
        cases.put("ghost_blob_budget_stops_tail_byte_identical_prefix", PocketGhostRequestTest::ghostBlobBudgetShape);
        cases.put(
            "ghost_request_unowned_cell_assigns_idempotent",
            PocketGhostRequestTest::ghostRequestUnownedCellAssignsIdempotent);
        cases.put(
            "ghost_placement_intent_survives_temp_null_probe",
            PocketGhostRequestTest::ghostPlacementIntentSurvivesTempNullProbe);
        cases.put(
            "ghost_blob_budget_32k_realistic_and_tailstop",
            PocketGhostRequestTest::ghostBlobBudget32kRealisticAndTailStop);
        TestRunner.run(PocketGhostRequestTest.class, cases);
    }

    private static void ghostBlobBudgetShape() {
        final String fatNbt = repeated('A', 4_000);
        final PocketFilterConfig filters = new PocketFilterConfig();
        final PocketFilterConfig.Filter head = new PocketFilterConfig.ItemFilter(1, 2621, 0, repeated('a', 20));
        final PocketFilterConfig.Filter fat = new PocketFilterConfig.ItemFilter(2, 2622, 0, fatNbt);
        final PocketFilterConfig.Filter tail = new PocketFilterConfig.ItemFilter(3, 2623, 0, repeated('z', 20));
        SimpleAssert.that(filters.add(1, head), "声明第 1 格（短 NBT）");
        SimpleAssert.that(filters.add(2, fat), "声明第 2 格（★带肥 NBT，一条就能顶爆整根通道）");
        SimpleAssert.that(filters.add(3, tail), "声明第 3 格（短 NBT，排在肥条目<b>之后>）");
        SimpleAssert.eq(3, filters.size(), "三条声明都进了表");

        final int budget = 1_000;
        final String trimmed = NekoPocketPanel.ghostBlobOf(filters, budget);
        SimpleAssert.that(trimmed.length() <= budget, "★超预算时必须收在预算内（读到 " + trimmed.length() + " > " + budget + "）");
        final PocketFilterConfig parsedBack = NekoPocketPanel.parseGhostBlob(trimmed);
        SimpleAssert.eq(1, parsedBack.size(), "预算只装得下第一条 ⇒ 尾部两条整条不写（★不是截半条）");
        final PocketFilterConfig onlyHead = new PocketFilterConfig();
        SimpleAssert.that(onlyHead.add(1, head), "对照组：只声明第一条");
        SimpleAssert.eq(
            NekoPocketPanel.ghostBlobOf(onlyHead, Integer.MAX_VALUE),
            trimmed,
            "★已写部分必须与「没有预算时」逐字节相同（分隔符都不许多一个少一个 ⇒ 解析器与旧客户端都不用改）");
        SimpleAssert
            .eq(filters.size() - parsedBack.size(), 2, "未同步条数 = 3 − 1 = 2（★ghost.not_synced 那行文案用的就是这个差，不得另造第二个数）");
        SimpleAssert.that(
            PocketConstants.GHOST_BLOB_MAX_CHARS > 0 && PocketConstants.GHOST_BLOB_MAX_CHARS <= 32_693,
            "★预算必须落在 (0, 32693] 里——上游 NetworkUtils 的硬顶是 Short.MAX_VALUE - 74 = 32,693 字节，"
                + "本 blob 全是 ASCII 单字节字符 ⇒ 字符数就是字节数；超出去就是静默截断");
        final PocketFilterConfig small = new PocketFilterConfig();
        SimpleAssert.that(small.add(3, tail), "一条短声明（槽号必须与声明自带的 slotIndex 一致）");
        SimpleAssert.eq(
            "ITEM|3|" + tail.key() + "|-1",
            NekoPocketPanel.ghostBlobOf(small),
            "★默认预算下正常条目逐字节照旧（三段式载荷键 + 第 4 段 cap 原始值 -1）");
    }

    private static void ghostPlacementIntentSurvivesTempNullProbe() {
        final PocketFilterConfig.Kind item = PocketFilterConfig.Kind.ITEM;
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.filters()
            .setAttr(item, 3, PocketConstants.GHOST_ATTR_MEMORY);
        SimpleAssert.that(
            inv.storage()
                .isItemValid(3, stack(3)),
            "pending-L 格预检放行（顺带登记意图）");
        inv.storage()
            .setStackInSlot(3, null);
        inv.storage()
            .setStackInSlot(3, null);
        inv.storage()
            .setStackInSlot(3, stack(3));
        final PocketFilterConfig.Filter declared = inv.filters()
            .at(item, 3);
        SimpleAssert.that(declared != null, "★探测没吃掉意图 ⇒ 真放置落档（实机「放置即配置」恢复）");
        SimpleAssert.eq(
            PocketAeChannelOps.contentKey(stack(3)),
            declared == null ? "" : declared.key(),
            "★落档键 = 放进去那一件的载荷键（服务端自算，不吃客户端输入）");
        inv.storage()
            .setStackInSlot(3, stackDistill(1, 9));
        SimpleAssert.eq(
            PocketAeChannelOps.contentKey(stack(3)),
            inv.filters()
                .at(item, 3) == null ? ""
                    : inv.filters()
                        .at(item, 3)
                        .key(),
            "★已定档格换放异类不改配置（且不再登记新意图）");
        inv.filters()
            .setAttr(item, 4, PocketConstants.GHOST_ATTR_MEMORY);
        inv.storage()
            .isItemValid(4, stackDistill(1, 9));
        inv.storage()
            .setStackInSlot(4, stackDistill(1, 9));
        SimpleAssert.that(
            inv.filters()
                .at(item, 4) != null,
            "第 4 格同样定档（已带载荷 ⇒ L 开始执法）");
        SimpleAssert.eq(-1, inv.consumeRejectedPlacementSlot(), "放行/落档路径不记账（强推只在真拒收的那一拍发生）");
        SimpleAssert.that(
            !inv.storage()
                .isItemValid(4, stack(1)),
            "★L 已定档 ⇒ 异键拒收（客户端镜像缺声明时的反向幽灵入口）");
        SimpleAssert.eq(4, inv.consumeRejectedPlacementSlot(), "★R5：拒收记账读到被点槽号（forceSyncSlot 的目标）");
        SimpleAssert.eq(-1, inv.consumeRejectedPlacementSlot(), "★读一次即清（第二次 = -1 ⇒ 强推不重复、不陈旧触发）");
    }

    private static void ghostBlobBudget32kRealisticAndTailStop() {
        SimpleAssert.eq(
            32_000,
            PocketConstants.GHOST_BLOB_MAX_CHARS,
            "★R4：预算钉 32,000（上游 writeStringSafe 硬顶 Short.MAX_VALUE-74 = 32,693，余 693 字节帧余量）");
        final PocketFilterConfig realistic = new PocketFilterConfig();
        for (int slot = 0; slot < PocketConstants.GHOST_ITEM_SLOT_LIMIT; slot++) {
            SimpleAssert.that(
                realistic.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 112))),
                "现实档第 " + slot + " 格声明");
        }
        final String full = NekoPocketPanel.ghostBlobOf(realistic);
        SimpleAssert.that(
            full.length() > 24_000 && full.length() <= PocketConstants.GHOST_BLOB_MAX_CHARS,
            "★现实规模整串落在 (24,000, 32,000]（读到 " + full.length() + "）——24k 时代必截断、32k 全量，正是 R4 改值的动机与边界");
        final int parsedCount = NekoPocketPanel.parseGhostBlob(full)
            .size();
        SimpleAssert.eq(PocketConstants.GHOST_ITEM_SLOT_LIMIT, parsedCount, "Full storage filter mirror");
        SimpleAssert.eq(realistic.size() - parsedCount, 0, "★not_synced 读数 = 权威 − 解析 = 0（现实档零截断）");
        final PocketFilterConfig oversized = new PocketFilterConfig();
        for (int slot = 0; slot < PocketConstants.GHOST_ITEM_SLOT_LIMIT; slot++) {
            oversized.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 180)));
        }
        final String expandedBlob = NekoPocketPanel.ghostBlobOf(oversized);
        final int visible = NekoPocketPanel.parseGhostBlob(expandedBlob)
            .size();
        SimpleAssert.eq(207, oversized.size(), "扩容后全部声明保留在服务端");
        SimpleAssert.that(expandedBlob.length() <= PocketConstants.GHOST_BLOB_MAX_CHARS, "扩容重配置仍遵守上游字符串预算");
        SimpleAssert.that(visible < oversized.size(), "超预算重配置使用已有截尾与not_synced读数");
        final PocketFilterConfig pathological = new PocketFilterConfig();
        final PocketFilterConfig.Filter head = new PocketFilterConfig.ItemFilter(0, 2621, 0, repeated('a', 20));
        final PocketFilterConfig.Filter fat = new PocketFilterConfig.ItemFilter(1, 2622, 0, repeated('f', 31_990));
        final PocketFilterConfig.Filter tail = new PocketFilterConfig.ItemFilter(2, 2623, 0, repeated('z', 20));
        SimpleAssert.that(pathological.add(0, head), "病理档：短头");
        SimpleAssert.that(pathological.add(1, fat), "病理档：肥 NBT 一条顶爆");
        SimpleAssert.that(pathological.add(2, tail), "病理档：短尾");
        final String trimmed = NekoPocketPanel.ghostBlobOf(pathological);
        SimpleAssert
            .that(trimmed.length() <= PocketConstants.GHOST_BLOB_MAX_CHARS, "病理档收在预算内（读到 " + trimmed.length() + "）");
        final int trimmedCount = NekoPocketPanel.parseGhostBlob(trimmed)
            .size();
        SimpleAssert.eq(1, trimmedCount, "★肥条目装不下 ⇒ 连同它的 ';' 整条不写（不是截半条）");
        SimpleAssert.eq(pathological.size() - trimmedCount, 2, "★not_synced 读数 = 3 − 1 = 2（读数语义逐字不变）");
        final PocketFilterConfig onlyHead = new PocketFilterConfig();
        SimpleAssert.that(onlyHead.add(0, head), "对照组：只声明第一条");
        SimpleAssert.eq(
            NekoPocketPanel.ghostBlobOf(onlyHead, Integer.MAX_VALUE),
            trimmed,
            "★已写部分与「无预算」逐字节相同（解析器与旧客户端零改动 ⇒ 兼容性逐字不动）");
    }

    private static void ghostSlotCompositeKeyRoundTrip() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(config.add(0, item(0, 2621, 7, "AAA")), "中栏第 0 格声明");
        SimpleAssert.that(config.add(0, fluid(0, "lava")), "流体条第 0 格声明（同索引、跨区域 ⇒ 不得互相覆盖）");
        SimpleAssert.that(config.add(0, essence(0, "essentia", "aer")), "源质第 0 格声明（同上）");
        SimpleAssert.eq(3, config.size(), "三条各自独立");

        final String blob = NekoPocketPanel.ghostBlobOf(config);
        final PocketFilterConfig back = NekoPocketPanel.parseGhostBlob(blob);
        SimpleAssert.eq(3, back.size(), "blob 往返后三条都在（裸索引会只剩一条）");
        assertFilterEquals(0, Kind.ITEM, "i:2621:7:AAA", back.at(Kind.ITEM, 0));
        assertFilterEquals(0, Kind.FLUID, "f:lava", back.at(Kind.FLUID, 0));
        assertFilterEquals(0, Kind.ESSENCE, "e:essentia:aer", back.at(Kind.ESSENCE, 0));

        SimpleAssert.eq(blob, NekoPocketPanel.ghostBlobOf(back), "blob 二次编码逐字符一致");

        final PocketFilterConfig backAgain = NekoPocketPanel.parseGhostBlob(blob);
        SimpleAssert.eq(
            Boolean.FALSE,
            backAgain.add(PocketConstants.GHOST_ITEM_SLOT_LIMIT, item(PocketConstants.GHOST_ITEM_SLOT_LIMIT, 1, 0, "")),
            "Storage slot at upper bound is rejected");
        SimpleAssert.eq(3, backAgain.size(), "拒收不改变条数");
        SimpleAssert.eq(
            0,
            NekoPocketPanel.parseGhostBlob("WAT|notanumber|i:1:0:;x;y")
                .size(),
            "坏条目全部丢弃");
        SimpleAssert.eq(
            0,
            NekoPocketPanel.parseGhostBlob(null)
                .size(),
            "null blob 视为空表");
        SimpleAssert.that(backAgain.removeAt(Kind.FLUID, 0), "按复合键解绑");
        SimpleAssert.that(backAgain.at(Kind.ITEM, 0) != null, "同索引的中栏声明不受影响");
        SimpleAssert.eq(2, backAgain.size(), "解绑后剩两条");
        final NBTTagCompound root = new NBTTagCompound();
        config.writeTo(root);
        final PocketFilterConfig fromNbt = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(NekoPocketPanel.ghostBlobOf(fromNbt), blob, "NBT 往返与 blob 往返给出同一份声明表（两处形状不得分叉）");
    }

    private static void fluidGhostIndexSpaceSixColumns() {
        final int tanks = PocketConstants.FLUID_TANK_TOTAL;
        SimpleAssert.eq(30, tanks, "本用例的前提：tank 总数是 18（3 组 × 6 列）");
        final PocketFilterConfig config = new PocketFilterConfig();
        for (int tank = 0; tank < tanks; tank++) {
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.APPLIED,
                set(config, tank, PocketFilterConfig.fluidKey("water" + tank)).outcome,
                "流体槽第 " + tank + " 格应可声明（上界 18）");
        }
        SimpleAssert.eq(30, config.size(), "十八列各一条，互不覆盖");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, tanks, PocketFilterConfig.fluidKey("water18")).outcome,
            "第 18 格越界 ⇒ 拒收");
        final PocketFilterConfig legacy = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(legacy, 0, PocketFilterConfig.fluidKey("lava")).outcome,
            "索引 0 合法（旧 FLUID:0 键的形状）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(legacy, PocketConstants.FLUID_COLUMN_COUNT - 1, PocketFilterConfig.fluidKey("oil")).outcome,
            "索引 5 合法（旧口径的上界那一格）");
        SimpleAssert.eq(
            0,
            legacy.at(Kind.FLUID, 0)
                .slotIndex(),
            "旧 FLUID:0 解出来的槽号仍是 0");
        SimpleAssert.eq(
            5,
            legacy.at(Kind.FLUID, 5)
                .slotIndex(),
            "★旧 FLUID:5 解出来的槽号仍是 5（扩组只往后加，不重编号）");
        SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, 0), "isAllowedSlotIndex 对 0 为真（只增不减）");
        SimpleAssert
            .that(PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, 5), "isAllowedSlotIndex 对旧上界 5 仍为真（★旧声明不会被判非法）");
        SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, 17), "isAllowedSlotIndex 对新上界 17 为真");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, tanks),
            "isAllowedSlotIndex 对 tank 总数本身为假");
        final PocketFilterConfig built = new PocketFilterConfig();
        for (int tank = 0; tank < tanks; tank++) {
            set(built, tank, PocketFilterConfig.fluidKey("fluid" + tank));
        }
        set(built, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1, PocketFilterConfig.itemKey(2621, 7, "AAA"));
        set(built, PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1, PocketFilterConfig.essenceKey("ess", "ignis"));
        final PocketFilterConfig back = NekoPocketPanel.parseGhostBlob(NekoPocketPanel.ghostBlobOf(built));
        SimpleAssert.eq(32, back.size(), "blob 往返后条数不变（18 流体 + 1 物品 + 1 源质）");
        SimpleAssert.eq(
            "f:fluid17",
            back.at(Kind.FLUID, 17)
                .key(),
            "最后一组最后一列的声明原样回来");
        SimpleAssert.eq(
            "f:fluid5",
            back.at(Kind.FLUID, 5)
                .key(),
            "第 1 组末列的声明原样回来（旧档位置不变）");
        SimpleAssert.eq(
            PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1,
            back.at(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1)
                .slotIndex(),
            "中栏末格（R80① 后是 134）能声明也能同步回来");
        SimpleAssert.eq(
            PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1,
            back.at(Kind.ESSENCE, PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1)
                .slotIndex(),
            "★源质末格（71，R78 新增的那 24 格之一）能声明也能同步回来");
        SimpleAssert.eq(
            Boolean.FALSE,
            back.at(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT) != null,
            "越界的中栏索引不会被 blob 解出来");
    }

    private static void ghostFixedPartsFullStockUpdatesAndEmptyParts() {
        final PocketFilterConfig filters = new PocketFilterConfig();
        for (int slot = 0; slot < PocketConstants.GHOST_ITEM_SLOT_LIMIT; slot++) {
            filters.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 180)));
        }
        final String[] clientParts = new String[NekoPocketPanel.GHOST_PART_COUNT];
        for (int part = 0; part < clientParts.length; part++) {
            clientParts[part] = NekoPocketPanel.ghostBlobPartOf(filters, part);
            SimpleAssert.that(clientParts[part].length() <= 32_000, "每片符合原生字符串预算");
        }
        SimpleAssert.eq(
            207,
            NekoPocketPanel.parseGhostBlob(NekoPocketPanel.joinGhostParts(clientParts))
                .size(),
            "207格每格180字符NBT全量同步");
        final PocketFilterConfig mixed = new PocketFilterConfig();
        for (int slot = 0; slot < 207; slot++) {
            mixed.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 180)));
        }
        for (int slot = 0; slot < 30; slot++) {
            mixed.add(slot, new PocketFilterConfig.FluidFilter(slot, "water" + slot));
        }
        for (int slot = 0; slot < 120; slot++) {
            mixed.add(slot, new PocketFilterConfig.EssenceFilter(slot, "ess", "aspect" + slot));
        }
        final String[] mixedParts = new String[NekoPocketPanel.GHOST_PART_COUNT];
        for (int part = 0; part < mixedParts.length; part++) {
            mixedParts[part] = NekoPocketPanel.ghostBlobPartOf(mixed, part);
            SimpleAssert.that(mixedParts[part].length() <= 32_000, "混合区域每片仍在预算内");
        }
        final PocketFilterConfig mixedBack = NekoPocketPanel.parseGhostBlob(NekoPocketPanel.joinGhostParts(mixedParts));
        SimpleAssert.eq(357, mixedBack.size(), "三区满配按kind与index独立往返");
        SimpleAssert.that(mixedBack.at(Kind.ITEM, 206) != null && mixedBack.at(Kind.FLUID, 0) != null, "物品与流体共享片边界均保留");
        SimpleAssert
            .that(mixedBack.at(Kind.FLUID, 29) != null && mixedBack.at(Kind.ESSENCE, 0) != null, "流体与源质共享片边界均保留");
        SimpleAssert.that(mixedBack.at(Kind.ESSENCE, 119) != null, "源质末格完整往返");
        final String otherPart = clientParts[1];
        filters.removeAt(Kind.ITEM, 0);
        clientParts[0] = NekoPocketPanel.ghostBlobPartOf(filters, 0);
        SimpleAssert.eq(otherPart, NekoPocketPanel.ghostBlobPartOf(filters, 1), "删除前片条目不改变后片边界");
        SimpleAssert.eq(
            null,
            NekoPocketPanel.parseGhostBlob(NekoPocketPanel.joinGhostParts(clientParts))
                .at(Kind.ITEM, 0),
            "跨片合并后删除生效");
        filters.add(16, new PocketFilterConfig.ItemFilter(16, 2622, 7, "changed"));
        clientParts[1] = NekoPocketPanel.ghostBlobPartOf(filters, 1);
        SimpleAssert.eq(
            PocketFilterConfig.itemKey(2622, 7, "changed"),
            NekoPocketPanel.parseGhostBlob(NekoPocketPanel.joinGhostParts(clientParts))
                .at(Kind.ITEM, 16)
                .key(),
            "另一片载荷更新生效");
        for (int slot = 0; slot < NekoPocketPanel.GHOST_SLOTS_PER_PART; slot++) {
            filters.removeAt(Kind.ITEM, slot);
        }
        clientParts[0] = NekoPocketPanel.ghostBlobPartOf(filters, 0);
        SimpleAssert.eq("", clientParts[0], "删除片内全部声明产生空包");
        final PocketFilterConfig flags = new PocketFilterConfig();
        flags.setAttr(Kind.ITEM, 16, PocketConstants.GHOST_ATTR_MEMORY);
        final PocketFilterConfig combined = NekoPocketPanel.parseGhostBlob(NekoPocketPanel.joinGhostParts(clientParts));
        PocketGhostRequest.applyFlagsBlob(PocketGhostRequest.flagsBlobOf(flags), combined);
        SimpleAssert.eq(PocketConstants.GHOST_ATTR_MEMORY, combined.attrAt(Kind.ITEM, 16), "分片合并后仍并入独立属性层");
        SimpleAssert.eq(null, combined.at(Kind.ITEM, 15), "空包覆盖清除客户端旧条目");
        filters.clear();
        for (int part = 0; part < clientParts.length; part++) {
            clientParts[part] = NekoPocketPanel.ghostBlobPartOf(filters, part);
        }
        SimpleAssert.eq("", NekoPocketPanel.joinGhostParts(clientParts), "全部空片能清空整幅镜像");
        filters.add(0, new PocketFilterConfig.ItemFilter(0, 2621, 0, repeated('x', 33_000)));
        SimpleAssert.eq("", NekoPocketPanel.ghostBlobPartOf(filters, 0), "单条超包仍留在服务端并计为未同步");
    }

    private static void ghostRequestUnownedCellAssignsIdempotent() {
        final String typeId = "essentia";
        final String key = PocketFilterConfig.essenceKey(typeId, "ignis");
        final PocketFilterConfig filters = new PocketFilterConfig();
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketGhostRequest.Decision first = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(5, key), filters, store);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, first.outcome, "无归属格 + 载荷 tag ⇒ APPLIED（放行建档）");
        SimpleAssert.that(store.cellOf("ignis") >= 0, "建档同时占格（cellOf >= 0）");
        SimpleAssert.eq(5, store.cellOf("ignis"), "声明占用选中的格");
        assertFilterEquals(5, Kind.ESSENCE, key, filters.at(Kind.ESSENCE, 5));
        final PocketGhostRequest.Decision repeat = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(5, key), filters, store);
        SimpleAssert.eq(PocketGhostRequest.Outcome.UNCHANGED, repeat.outcome, "重复同请求 ⇒ UNCHANGED");
        SimpleAssert.eq(5, store.cellOf("ignis"), "重复操作不改变槽位");
        SimpleAssert.eq(1, filters.size(), "声明表仍只有一条");
        final PocketFilterConfig owned = new PocketFilterConfig();
        final PocketEssenceStore stocked = new PocketEssenceStore();
        stocked.add("aer", 8);
        SimpleAssert.eq(0, stocked.cellOf("aer"), "前置：aer 已占 0 号格");
        final PocketGhostRequest.Decision foreign = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(0, key), owned, stocked);
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            foreign.outcome,
            "★有归属（aer）+ 载荷 tag（ignis）不匹配 ⇒ 拒（伪造 C2S 不再能往别人的格上写声明）");
        SimpleAssert.eq(0, owned.size(), "★声明表零写入（一个字节都不写）");
        SimpleAssert.eq(-1, stocked.cellOf("ignis"), "格位表也不为新 tag 占格");
        SimpleAssert.eq(8, stocked.get("aer"), "存量分毫未动");
        final PocketGhostRequest.Decision matching = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(0, PocketFilterConfig.essenceKey(typeId, "aer")), owned, stocked);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, matching.outcome, "归属与载荷同 tag ⇒ 照旧建档");
        SimpleAssert.eq(0, stocked.cellOf("aer"), "归属格不因匹配建档而漂移");
        final PocketFilterConfig legacy = new PocketFilterConfig();
        final PocketEssenceStore legacyStore = new PocketEssenceStore();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.setRequest(5, key), legacy).outcome,
            "两参旧形态对同一请求保持旧 APPLIED（遗留口径：不做归属对账）");
        SimpleAssert.eq(-1, legacyStore.cellOf("ignis"), "★旧形态不碰格位表（与三参形态的分界即此）");
    }

    private static void ghostRequestGrammarAndLetters() {
        SimpleAssert.eq(
            "SET|7|i:2621:7:AAA",
            PocketGhostRequest.setRequest(7, PocketFilterConfig.itemKey(2621, 7, "AAA")),
            "SET 式样 = SET|slot|载荷键");
        SimpleAssert.eq("CLR|0|F", PocketGhostRequest.clearRequest(Kind.FLUID, 0), "CLR 式样 = CLR|slot|区域字母（流体条 = F）");
        SimpleAssert.eq("CLR|127|I", PocketGhostRequest.clearRequest(Kind.ITEM, 127), "中栏解绑的字母是 I");
        SimpleAssert.eq("CLR|47|E", PocketGhostRequest.clearRequest(Kind.ESSENCE, 47), "源质格解绑的字母是 E");
        for (Kind kind : Kind.values()) {
            final String letter = PocketGhostRequest.letterOf(kind);
            SimpleAssert.that(letter.length() == 1, "区域字母必须恰好一个字符：" + kind);
            SimpleAssert.eq(kind, PocketGhostRequest.kindOf(letter), "letterOf 与 kindOf 互逆：" + kind);
        }
        SimpleAssert.eq(null, PocketGhostRequest.kindOf("X"), "不认识的字母 ⇒ null（上层据此拒收）");
        SimpleAssert.eq(null, PocketGhostRequest.kindOf(null), "null 字母 ⇒ null");
        SimpleAssert.eq("", PocketGhostRequest.letterOf(null), "null 区域 ⇒ 空字母");
        SimpleAssert.eq(PocketConstants.GHOST_KIND_ITEM, PocketGhostRequest.letterOf(Kind.ITEM), "I 只来自常量");
        SimpleAssert.eq(PocketConstants.GHOST_KIND_FLUID, PocketGhostRequest.letterOf(Kind.FLUID), "F 只来自常量");
        SimpleAssert.eq(PocketConstants.GHOST_KIND_ESSENCE, PocketGhostRequest.letterOf(Kind.ESSENCE), "E 只来自常量");
    }

    private static void ghostClearCarriesKindNoCrossClobber() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(set(config, 0, PocketFilterConfig.itemKey(2621, 7, "")).changed(), "中栏第 0 格 SET 应生效");
        SimpleAssert
            .that(set(config, 0, PocketFilterConfig.fluidKey("water")).changed(), "流体条第 0 格 SET 应生效（与中栏同索引、不同区域）");
        SimpleAssert
            .that(set(config, 0, PocketFilterConfig.essenceKey("essentia", "aer")).changed(), "源质格第 0 格 SET 应生效（同上）");
        SimpleAssert.eq(3, config.size(), "三条各占各的区域，互不覆盖");

        for (Kind kind : Kind.values()) {
            final PocketGhostRequest.Decision cleared = PocketGhostRequest
                .apply(PocketGhostRequest.clearRequest(kind, 0), config);
            SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, cleared.outcome, "解绑应生效：" + kind);
            SimpleAssert.eq(kind, cleared.kind, "解绑命中的区域 = 请求里那个字母：" + kind);
            SimpleAssert.eq(0, cleared.slotIndex, "解绑命中的槽号");
            SimpleAssert.eq(null, config.at(kind, 0), "该区域第 0 格应已无声明：" + kind);
            SimpleAssert.eq(2, config.size(), "★另两个区域的第 0 格一条都没被误清：" + kind);
            set(config, 0, payloadOf(kind));
            SimpleAssert.eq(3, config.size(), "回填后仍是三条（本轮结论不受回填影响）");
        }

        for (Kind kind : Kind.values()) {
            SimpleAssert.that(
                PocketGhostRequest.apply(PocketGhostRequest.clearRequest(kind, 0), config)
                    .changed(),
                "按区域逐个解绑：" + kind);
        }
        SimpleAssert.eq(0, config.size(), "三条都解绑后表为空");
    }

    private static void ghostClearWithoutKindIsRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(set(config, 0, PocketFilterConfig.fluidKey("lava")).changed(), "先声明流体条");
        for (String bare : new String[] { "CLR|0", "CLR|0|", "CLR|0|?", "CLR|0|item", "CLR|0|II" }) {
            final PocketGhostRequest.Decision decision = PocketGhostRequest.apply(bare, config);
            SimpleAssert.eq(PocketGhostRequest.Outcome.REJECTED, decision.outcome, "缺或错区域字母必须拒收：" + bare);
            SimpleAssert.that(config.at(Kind.FLUID, 0) != null, "★拒收不得动到已存在的声明：" + bare);
            SimpleAssert.that(config.at(Kind.ITEM, 0) == null, "★也不得顺手往中栏写或清任何东西：" + bare);
        }
        SimpleAssert.eq(1, config.size(), "五轮拒收后表里仍是那一条流体声明");
    }

    private static void ghostSetDispatchesKindFromPayload() {
        final PocketFilterConfig config = new PocketFilterConfig();
        final PocketGhostRequest.Decision fluid = set(config, 0, PocketFilterConfig.fluidKey("lava"));
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, fluid.outcome, "流体声明应生效");
        SimpleAssert.eq(Kind.FLUID, fluid.kind, "f 前缀 ⇒ Kind.FLUID（不再按「只有物品」一刀切拒收）");
        SimpleAssert.eq(0, fluid.slotIndex, "流体条槽号原样回报");
        SimpleAssert.eq(null, config.at(Kind.ITEM, 0), "★没有把流体声明错挂到中栏第 0 格");

        final PocketGhostRequest.Decision essence = set(config, 7, PocketFilterConfig.essenceKey("essentia", "ignis"));
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, essence.outcome, "源质声明应生效");
        SimpleAssert.eq(Kind.ESSENCE, essence.kind, "e 前缀 ⇒ Kind.ESSENCE");
        SimpleAssert.eq(7, essence.slotIndex, "源质格格号原样回报");
        SimpleAssert.eq(null, config.at(Kind.ITEM, 7), "★没有把源质声明错挂到中栏第 7 格");

        final PocketGhostRequest.Decision item = set(config, 7, PocketFilterConfig.itemKey(2621, 7, "AAA"));
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, item.outcome, "物品声明应生效");
        SimpleAssert.eq(Kind.ITEM, item.kind, "i 前缀 ⇒ Kind.ITEM");
        assertFilterEquals(7, Kind.ITEM, "i:2621:7:AAA", config.at(Kind.ITEM, 7));
        assertFilterEquals(7, Kind.ESSENCE, "e:essentia:ignis", config.at(Kind.ESSENCE, 7));
        assertFilterEquals(0, Kind.FLUID, "f:lava", config.at(Kind.FLUID, 0));
        SimpleAssert.eq(3, config.size(), "三个区域各一条（同为槽号 7 的 ITEM 与 ESSENCE 互不覆盖）");
    }

    private static void ghostSetRegionBoundsRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1, PocketFilterConfig.itemKey(1, 0, "")).outcome,
            "中栏最后一格（R80① 后是第 134 格）合法");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1, PocketFilterConfig.fluidKey("water")).outcome,
            "流体槽最后一格合法（R78② 后上界是 18 ⇒ 第 17 格）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, PocketConstants.GHOST_FLUID_SLOT_LIMIT - 6, PocketFilterConfig.fluidKey("lava")).outcome,
            "流体槽第 0 格仍合法 ⇒ <b>旧档的 FLUID:0 键读回来还在自己的索引里</b>");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(
                config,
                PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1,
                PocketFilterConfig.essenceKey("essentia", "aer")).outcome,
            "源质格上界前一格合法（R78② 后是 71）");
        SimpleAssert.eq(4, config.size(), "四个边界正例各占一格（流体侧多了「第 0 格仍合法」这一条）");

        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.GHOST_ITEM_SLOT_LIMIT, PocketFilterConfig.itemKey(1, 0, "")).outcome,
            "Storage upper bound is exclusive");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.GHOST_FLUID_SLOT_LIMIT, PocketFilterConfig.fluidKey("water")).outcome,
            "★流体槽上界那一格越界 ⇒ 拒收（R78② 后是第 18 格；旧口径合法到 5、新口径合法到 17）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(
                config,
                PocketConstants.GHOST_ESSENCE_SLOT_LIMIT,
                PocketFilterConfig.essenceKey("essentia", "aer")).outcome,
            "★源质格上界那一格越界 ⇒ 拒收（R78② 后是第 72 格）");
        SimpleAssert.eq(4, config.size(), "越界的三条一个字节都没写进表（仍是那四条正例）");

        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1, PocketFilterConfig.fluidKey("water")).outcome,
            "流体槽没有中栏末格那一个号 ⇒ 拒收（不得退化成往中栏末格写）");
        SimpleAssert.eq(
            "i:1:0:",
            config.at(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1)
                .key(),
            "★中栏末格上那条**物品**声明没被这条流体请求改写");
        SimpleAssert.eq(4, config.size(), "无副作用");

        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.FILTER_SLOT_UNSET, PocketFilterConfig.itemKey(1, 0, "")).outcome,
            "槽号 -1（未设置哨兵）⇒ 拒收");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, -5, PocketFilterConfig.fluidKey("water")).outcome,
            "负槽号 ⇒ 拒收");
    }

    private static void ghostSetEmptyOrForeignPayloadRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        for (String payload : new String[] { "f:", "e::aer", "e:essentia:", "i:abc", "i:1", "f:water|extra",
            "z:whatever", "" }) {
            final PocketGhostRequest.Decision decision = set(config, 0, payload);
            SimpleAssert.eq(PocketGhostRequest.Outcome.REJECTED, decision.outcome, "载荷解不出或缺必要字段 ⇒ 拒收：" + payload);
        }
        SimpleAssert.eq(0, config.size(), "八次拒收后表仍为空（不留下任何永远抽不出东西的死声明）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, 0, PocketFilterConfig.fluidKey("water")).outcome,
            "补一条合法声明作为对照");
        SimpleAssert.eq(1, config.size(), "对照组生效");
    }

    private static void ghostRequestRepeatIsUnchanged() {
        final PocketFilterConfig config = new PocketFilterConfig();
        final String key = PocketFilterConfig.essenceKey("essentia", "aer");
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, set(config, 3, key).outcome, "首次 SET ⇒ APPLIED");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.UNCHANGED,
            set(config, 3, key).outcome,
            "同格重复拖入同一载荷 ⇒ UNCHANGED（同槽覆盖是合法语义，但不算状态改变了）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, 3, PocketFilterConfig.essenceKey("essentia", "ignis")).outcome,
            "同格换成别的载荷 ⇒ APPLIED（覆盖确实改变了状态）");
        SimpleAssert.eq(1, config.size(), "同格始终只有一条声明");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.clearRequest(Kind.ESSENCE, 3), config).outcome,
            "解绑生效一次");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.UNCHANGED,
            PocketGhostRequest.apply(PocketGhostRequest.clearRequest(Kind.ESSENCE, 3), config).outcome,
            "重复解绑 ⇒ UNCHANGED（无副作用）");
        SimpleAssert.eq(0, config.size(), "表回到空");
    }

    private static void ghostRequestMalformedRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        for (String request : new String[] { null, "", "SET", "SET|", "SET|0", "SET|x|f:water", "CLR", "CLR|",
            "RUN|0|i:1:0:", "|0|f:water", "clr|0|F", "set|0|f:water" }) {
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.REJECTED,
                PocketGhostRequest.apply(request, config).outcome,
                "不合法请求必须拒收：<" + request + ">");
        }
        SimpleAssert.eq(0, config.size(), "拒收不留痕");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("SET|0|f:water|extra", config).outcome,
            "载荷段带分隔符的假键 ⇒ 拒收（切分 limit=3 会让尾段整个落进流体名，故由「载荷键不含竖线」的式样不变量拦下）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("SET|0|f:water", null).outcome,
            "filters 为 null ⇒ 拒收而不是 NPE");
    }

    private static void ghostAppliedSurvivesBlobRoundTrip() {
        final PocketFilterConfig config = new PocketFilterConfig();
        set(config, 127, PocketFilterConfig.itemKey(2621, 7, "AAA"));
        set(config, 0, PocketFilterConfig.fluidKey("water"));
        set(config, 47, PocketFilterConfig.essenceKey("essentia", "ignis"));
        SimpleAssert.eq(3, config.size(), "三个区域各一条");

        final PocketFilterConfig back = NekoPocketPanel.parseGhostBlob(NekoPocketPanel.ghostBlobOf(config));
        SimpleAssert.eq(3, back.size(), "blob 往返三类齐备");
        assertFilterEquals(127, Kind.ITEM, "i:2621:7:AAA", back.at(Kind.ITEM, 127));
        assertFilterEquals(0, Kind.FLUID, "f:water", back.at(Kind.FLUID, 0));
        assertFilterEquals(47, Kind.ESSENCE, "e:essentia:ignis", back.at(Kind.ESSENCE, 47));
        SimpleAssert.eq(
            NekoPocketPanel.ghostBlobOf(config),
            NekoPocketPanel.ghostBlobOf(back),
            "blob 文本二次生成逐字相同（顺序 = 插入序 = 补满序）");

        final NBTTagCompound root = new NBTTagCompound();
        config.writeTo(root);
        final PocketFilterConfig reloaded = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(3, reloaded.size(), "NBT 往返后三条都在");
        assertFilterEquals(0, Kind.FLUID, "f:water", reloaded.at(Kind.FLUID, 0));
        assertFilterEquals(47, Kind.ESSENCE, "e:essentia:ignis", reloaded.at(Kind.ESSENCE, 47));
        final PocketGhostRequest.Decision cleared = PocketGhostRequest
            .apply(PocketGhostRequest.clearRequest(Kind.FLUID, 0), back);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, cleared.outcome, "镜像表也能按 F 解绑流体条");
        SimpleAssert.eq(2, back.size(), "★镜像表的另外两条（同槽号 0 的东西都没有）不受影响");
    }

    private static void ghostSlotsRejectPlacementAtOpen() {
        final PocketInventory seed = PocketInventory.readFrom(null);
        final PocketFilterConfig config = new PocketFilterConfig();
        config.add(0, item(0, 2621, 7, ""));
        config.add(5, item(5, 2621, 7, ""));
        config.add(3, fluid(3, "water"));
        seed.replaceFilters(config);
        final NBTTagCompound root = new NBTTagCompound();
        seed.writeTo(root);

        final PocketInventory reopened = PocketInventory.readFrom(root);
        SimpleAssert.that(reopened.isGhostItemSlot(0), "重开后台账里第 0 格仍是绑定格");
        SimpleAssert.that(reopened.isGhostItemSlot(5), "重开后台账里第 5 格仍是绑定格");
        SimpleAssert.eq(Boolean.FALSE, reopened.isGhostItemSlot(1), "没声明过的第 1 格仍是真实格");

        final ItemStack probe = stack(1);
        SimpleAssert.eq(
            Boolean.FALSE,
            reopened.storage()
                .isItemValid(0, probe),
            "★绑定格不接受玩家放入（点击/Shift 落点/拖拽分堆共用这一道判据）");
        SimpleAssert.eq(
            Boolean.FALSE,
            reopened.storage()
                .isItemValid(5, probe),
            "第二个绑定格同样拒收");
        SimpleAssert.that(
            reopened.storage()
                .isItemValid(1, probe),
            "非绑定格仍可放（不得把整栏刷成禁放）");
        SimpleAssert.that(
            reopened.storage()
                .isItemValid(3, probe),
            "★流体侧的声明不得串到中栏第 3 格（复合键含 kind，R59b 口径）");
        SimpleAssert.that(
            reopened.fluidInteraction()
                .isItemValid(0, probe),
            "流体交互格不受本判据误伤");
        SimpleAssert.that(
            reopened.distillInput()
                .isItemValid(0, probe),
            "蒸馏输入格不受本判据误伤");
        SimpleAssert.that(
            reopened.bindSlot()
                .isItemValid(0, probe),
            "绑定格不受本判据误伤");

        reopened.storage()
            .setStackInSlot(0, probe.copy());
        SimpleAssert.eq(1, reopened.storageStack(0).stackSize, "服务端自己写格仍可行（判据只拦玩家输入）");
        SimpleAssert.eq(1, reopened.depositIntoStorage(probe.copy()), "非绑定格承接落位");
        SimpleAssert.eq(1, reopened.storageStack(0).stackSize, "★绑定格一格都没多（depositIntoStorage 的显式跳过）");
    }

    private static void editToolsPreserveStock() {
        for (Kind kind : Kind.values()) {
            PocketFilterConfig filters = new PocketFilterConfig();
            PocketEssenceStore cells = new PocketEssenceStore();
            String key = switch (kind) {
                case ITEM -> PocketAeChannelOps.contentKey(stack(1));
                case FLUID -> PocketFilterConfig.fluidKey("water");
                case ESSENCE -> PocketFilterConfig.essenceKey("essentia", "aer");
            };
            String refill = PocketGhostRequest.editRequest(kind, 4, Tool.REFILL, key);
            SimpleAssert.that(
                PocketGhostRequest.apply(refill, filters, cells)
                    .changed(),
                "补货可设样品");
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.UNCHANGED,
                PocketGhostRequest.apply(refill, filters, cells).outcome,
                "重新选中补货格不会解绑");
            if (kind == Kind.ESSENCE) {
                cells.add("aer", 12);
                SimpleAssert.eq(4, cells.cellOf("aer"), "样品落在目标格");
            }
            String memory = PocketGhostRequest.editRequest(kind, 4, Tool.MEMORY, "");
            String keep = PocketGhostRequest.editRequest(kind, 4, Tool.KEEP, "");
            String reset = PocketGhostRequest.editRequest(kind, 4, Tool.RESET, "");
            SimpleAssert.that(
                PocketGhostRequest.apply(keep, filters, cells)
                    .changed(),
                "禁止上传");
            SimpleAssert.that(
                PocketGhostRequest.apply(memory, filters, cells)
                    .changed(),
                "记忆取代补货");
            SimpleAssert.that(!filters.pullsFromCell(kind, 4) && filters.blocksUpload(kind, 4), "记忆和阻拦可共存");
            SimpleAssert.eq(
                key,
                filters.at(kind, 4)
                    .key(),
                "更换模式不清空样品");
            PocketGhostRequest.apply(keep, filters, cells);
            SimpleAssert.that(!filters.blocksUpload(kind, 4), "同格切回上传");
            PocketGhostRequest.apply(keep, filters, cells);
            SimpleAssert.that(
                PocketGhostRequest.apply(reset, filters, cells)
                    .changed(),
                "清除单格全部配置");
            SimpleAssert.that(filters.hasNoFlags() && filters.isEmpty(), "清除后不残留属性或样品");
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.UNCHANGED,
                PocketGhostRequest.apply(reset, filters, cells).outcome,
                "重复清除无副作用");
            if (kind == Kind.ESSENCE) {
                SimpleAssert.eq(12, cells.get("aer"), "清除设置不删除库存");
                SimpleAssert.eq(4, cells.cellOf("aer"), "有库存的源质格保持位置");
            }
        }
    }

    private static void relativeStepsUseServerLimit() {
        PocketFilterConfig filters = new PocketFilterConfig();
        PocketEssenceStore cells = new PocketEssenceStore();
        String sample = PocketFilterConfig.essenceKey("essentia", "aer");
        PocketGhostRequest.apply(PocketGhostRequest.editRequest(Kind.ESSENCE, 7, Tool.REFILL, sample), filters, cells);
        String minus = PocketGhostRequest.stepRequest(Kind.ESSENCE, 7, UpOrDown.DOWN, false);
        for (int i = 1; i <= 12; i++) {
            PocketGhostRequest.apply(minus, filters, cells, null, 1, 0);
            SimpleAssert.eq(
                PocketConstants.essenceCapPerTag(true) - i,
                filters.at(Kind.ESSENCE, 7)
                    .cap(),
                "连续减量必须累计");
        }
        PocketGhostRequest
            .apply(PocketGhostRequest.stepRequest(Kind.ESSENCE, 7, UpOrDown.UP, true), filters, cells, null, 1, 0);
        SimpleAssert.eq(
            PocketConstants.essenceCapPerTag(true) - 2,
            filters.at(Kind.ESSENCE, 7)
                .cap(),
            "快速步进");
        PocketGhostRequest.apply(PocketGhostRequest.editRequest(Kind.ESSENCE, 7, Tool.RESET, ""), filters, cells);
        SimpleAssert.eq(-1, cells.cellOf("aer"), "无库存的源质格释放占位");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply(minus, filters, cells).outcome,
            "迟到的上限指令不会重建已清除的格");
    }

    private static void editConflictsAreAtomic() {
        PocketFilterConfig filters = new PocketFilterConfig();
        PocketInventory inventory = PocketInventory.readFrom(null);
        inventory.storage()
            .setStackInSlot(7, stack(24));
        String other = PocketFilterConfig.itemKey(2, 0, "");
        for (String bad : new String[] { PocketGhostRequest.editRequest(Kind.ITEM, 7, Tool.MEMORY, other),
            PocketGhostRequest.editRequest(Kind.ITEM, 7, Tool.REFILL, other),
            PocketGhostRequest.setRequest(7, other) }) {
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.REJECTED,
                PocketGhostRequest.apply(
                    bad,
                    inventory.filters(),
                    null,
                    (kind, slot) -> PocketAeChannelOps.contentKey(inventory.storageStack(slot))).outcome,
                bad);
            SimpleAssert.eq(24, inventory.storageStack(7).stackSize, "冲突样品不得移走物品");
            SimpleAssert.that(
                inventory.filters()
                    .isEmpty()
                    && inventory.filters()
                        .hasNoFlags(),
                "冲突保留槽位原属性");
        }
        String water = PocketFilterConfig.fluidKey("water");
        String lava = PocketFilterConfig.fluidKey("lava");
        for (String bad : new String[] { PocketGhostRequest.editRequest(Kind.FLUID, 2, Tool.REFILL, lava),
            PocketGhostRequest.editRequest(Kind.ITEM, 2, Tool.MEMORY, water),
            PocketGhostRequest.editRequest(Kind.FLUID, 2, Tool.RESET, water), PocketGhostRequest.setRequest(2, lava),
            "EDIT|2|F|MEMORY|", "EDIT|-1|I|REFILL", "EDIT|4|F|NO", "STEP|4|I|99999", "STEP|4|I|-2147483648" }) {
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.REJECTED,
                PocketGhostRequest.apply(bad, filters, null, (k, i) -> water).outcome,
                bad);
            SimpleAssert.that(filters.isEmpty() && filters.hasNoFlags(), "拒绝时不写入任何字段");
        }
        SimpleAssert.that(
            PocketGhostRequest
                .apply(
                    PocketGhostRequest.editRequest(Kind.FLUID, 2, Tool.MEMORY, ""),
                    filters,
                    null,
                    (kind, index) -> water)
                .changed(),
            "空手编辑取服务端实际内容");
        SimpleAssert.eq(
            water,
            filters.at(Kind.FLUID, 2)
                .key(),
            "服务端库存身份");
    }
}

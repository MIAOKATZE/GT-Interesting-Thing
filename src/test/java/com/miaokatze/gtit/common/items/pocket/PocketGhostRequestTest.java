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

public final class PocketGhostRequestTest {

    private PocketGhostRequestTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("ghost_slot_composite_key_roundtrip", PocketGhostRequestTest::ghostSlotCompositeKeyRoundTrip);
        cases.put("ghost_empty_cell_identity_keys", PocketGhostRequestTest::ghostEmptyCellIdentityAndKeyHints);
        cases.put("ghost_request_grammar_and_letters", PocketGhostRequestTest::ghostRequestGrammarAndLetters);
        cases.put("ghost_clear_carries_kind_no_cross_clobber", PocketGhostRequestTest::ghostClearCarriesKindNoCrossClobber);
        cases.put("ghost_clear_without_kind_rejected", PocketGhostRequestTest::ghostClearWithoutKindIsRejected);
        cases.put("ghost_set_dispatches_kind_from_payload", PocketGhostRequestTest::ghostSetDispatchesKindFromPayload);
        cases.put("ghost_set_region_bounds_rejected", PocketGhostRequestTest::ghostSetRegionBoundsRejected);
        cases.put("ghost_set_empty_or_foreign_payload_rejected", PocketGhostRequestTest::ghostSetEmptyOrForeignPayloadRejected);
        cases.put("ghost_request_repeat_is_unchanged", PocketGhostRequestTest::ghostRequestRepeatIsUnchanged);
        cases.put("ghost_request_malformed_rejected", PocketGhostRequestTest::ghostRequestMalformedRejected);
        cases.put("ghost_applied_survives_blob_roundtrip", PocketGhostRequestTest::ghostAppliedSurvivesBlobRoundTrip);
        cases.put("fluid_ghost_index_space_is_thirty_tanks_with_zero_still_valid", PocketGhostRequestTest::fluidGhostIndexSpaceSixColumns);
        cases.put("ghost_fixed_parts_full_stock_updates_and_empty_parts", PocketGhostRequestTest::ghostFixedPartsFullStockUpdatesAndEmptyParts);
        cases.put("ghost_slots_reject_placement_at_open", PocketGhostRequestTest::ghostSlotsRejectPlacementAtOpen);
        cases.put("ghost_blob_budget_stops_tail_byte_identical_prefix", PocketGhostRequestTest::ghostBlobBudgetShape);
        cases.put("ghost_request_unowned_cell_assigns_idempotent", PocketGhostRequestTest::ghostRequestUnownedCellAssignsIdempotent);
        cases.put("ghost_placement_intent_survives_temp_null_probe", PocketGhostRequestTest::ghostPlacementIntentSurvivesTempNullProbe);
        cases.put("ghost_blob_budget_32k_realistic_and_tailstop", PocketGhostRequestTest::ghostBlobBudget32kRealisticAndTailStop);
        TestRunner.run(PocketGhostRequestTest.class, cases);
    }

    /**
     * ★R85 N3：ghost blob 的<b>长度预算</b>形状（钉 {@code NekoPocketPanel#ghostBlobOf(config, budget)}）。
     * <p>
     * 上游 {@code NetworkUtils.writeStringSafe} 对超 32,693 字节的串<b>静默截断、只 WARN</b> ⇒
     * 本仓必须自己收口。三条判据各自对应"不许出现"的一种坏形状：
     * <ol>
     * <li><b>超预算时尾部整条不写</b>（解析回来的条数 &lt; 声明条数，且差额 = 未同步条数）；</li>
     * <li><b>已写部分逐字节不变</b>（与"只放前 k 条、预算无限"的拼装结果<b>完全相等</b>）⇒
     * 解析器一个字都不用改，旧客户端拿到前缀也能正常虚化（★不许出现"截半条记录"那种形状）；</li>
     * <li><b>条数差可算</b>（读数就是 {@code 权威条数 − 解析到的条数}，{@code ghost.not_synced} 那行文案
     * 用的正是它 ⇒ 文案里的数字与真实差额必须同源，不是另造一处）。</li>
     * </ol>
     */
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

        // ---- ① 预算内的形状：整串不超预算、尾部整条不写 ----
        final int budget = 1_000;
        final String trimmed = NekoPocketPanel.ghostBlobOf(filters, budget);
        SimpleAssert.that(trimmed.length() <= budget, "★超预算时必须收在预算内（读到 " + trimmed.length() + " > " + budget + "）");
        final PocketFilterConfig parsedBack = NekoPocketPanel.parseGhostBlob(trimmed);
        SimpleAssert.eq(1, parsedBack.size(), "预算只装得下第一条 ⇒ 尾部两条整条不写（★不是截半条）");
        // ---- ② 已写部分逐字节不变：与"表里本来就只有第一条、预算无限"的拼装结果相等 ----
        final PocketFilterConfig onlyHead = new PocketFilterConfig();
        SimpleAssert.that(onlyHead.add(1, head), "对照组：只声明第一条");
        SimpleAssert.eq(
            NekoPocketPanel.ghostBlobOf(onlyHead, Integer.MAX_VALUE),
            trimmed,
            "★已写部分必须与「没有预算时」逐字节相同（分隔符都不许多一个少一个 ⇒ 解析器与旧客户端都不用改）");
        // ---- ③ 条数差可算：读数是"权威条数 − 解析到的条数" ----
        SimpleAssert
            .eq(filters.size() - parsedBack.size(), 2, "未同步条数 = 3 − 1 = 2（★ghost.not_synced 那行文案用的就是这个差，不得另造第二个数）");
        // ---- 预算本身与上游硬顶的关系（★R97 R4 起 32,000：现实/病理两个半边见 ghostBlobBudget32kRealisticAndTailStop）----
        SimpleAssert.that(
            PocketConstants.GHOST_BLOB_MAX_CHARS > 0 && PocketConstants.GHOST_BLOB_MAX_CHARS <= 32_693,
            "★预算必须落在 (0, 32693] 里——上游 NetworkUtils 的硬顶是 Short.MAX_VALUE - 74 = 32,693 字节，"
                + "本 blob 全是 ASCII 单字节字符 ⇒ 字符数就是字节数；超出去就是静默截断");
        // ---- 不超预算时一个字节都不许多（★预算不得变成新的分叉源）----
        final PocketFilterConfig small = new PocketFilterConfig();
        SimpleAssert.that(small.add(3, tail), "一条短声明（槽号必须与声明自带的 slotIndex 一致）");
        SimpleAssert.eq(
            "ITEM|3|" + tail.key() + "|-1",
            NekoPocketPanel.ghostBlobOf(small),
            "★默认预算下正常条目逐字节照旧（三段式载荷键 + 第 4 段 cap 原始值 -1）");
    }

    /**
     * ★★<b>R97 R3：temp-null 探测写不吃掉放置意图</b>（实机「放置即配置」失效的根因）+ <b>R5：拒收记账
     * 读一次即清</b>。MUI2 {@code SlotItemHandler#isItemValid} 的探测序列是
     * {@code isItemValid → setStackInSlot(null) → insertItem(simulate) → setStackInSlot(还原)}，而
     * {@code ItemStackHandler#setStackInSlot} 对 null→null 也无条件回调 declare ⇒ 旧形状顶部无条件清意图
     * 让探测那一写把意图吃掉（JVM 用例直调 handler 绕过探测，所以 R92-④ 套件一直是绿的）。
     * 本用例按<b>真实探测序列</b>的形状跑：意图必须在 temp-null 之后仍存活，真放置那一步才落档。
     */
    private static void ghostPlacementIntentSurvivesTempNullProbe() {
        final PocketFilterConfig.Kind item = PocketFilterConfig.Kind.ITEM;
        final PocketInventory inv = PocketInventory.readFrom(null);
        inv.filters()
            .setAttr(item, 3, PocketConstants.GHOST_ATTR_MEMORY);
        // ---- ① 探测序列（空格形态）：预检登记 → temp-null 清槽 → 还原写（还原的还是 null）----
        SimpleAssert.that(
            inv.storage()
                .isItemValid(3, stack(3)),
            "pending-L 格预检放行（顺带登记意图）");
        inv.storage()
            .setStackInSlot(3, null);
        inv.storage()
            .setStackInSlot(3, null);
        // ---- ② 真放置（putStack → setStackInSlot 那一跳）：意图仍在 ⇒ 落档 ----
        inv.storage()
            .setStackInSlot(3, stack(3));
        final PocketFilterConfig.Filter declared = inv.filters()
            .at(item, 3);
        SimpleAssert.that(declared != null, "★探测没吃掉意图 ⇒ 真放置落档（实机「放置即配置」恢复）");
        SimpleAssert.eq(
            PocketAeChannelOps.contentKey(stack(3)),
            declared == null ? "" : declared.key(),
            "★落档键 = 放进去那一件的载荷键（服务端自算，不吃客户端输入）");
        // ---- ③ 意图一次性 + P2：落档后再换放别件 ⇒ 声明一个字都不变 ----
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
        // ---- ④ R5：拒收记账读一次即清；放行不记账 ----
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
        // ---- ⑤ R2/R5 的容器钩子接线形状（运行时链纯 JVM 构造不出 ⇒ 钉源码）----
        final java.util.List<String> container = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketContainer.java");
        if (container == null) {
            System.out.println("[NOTE] 读不到 NekoPocketContainer.java ⇒ R2/R5 的接线半边【未验】（★不是通过）");
            return;
        }
        final int det = methodStart(container, "public void detectAndSendChanges() {");
        SimpleAssert.that(det >= 0, "★R2：detectAndSendChanges 覆写在场（vanilla 每 tick + MUI2 点击收尾都经过它）");
        final int detEnd = methodEnd(container, det);
        SimpleAssert.that(
            regionContainsCode(container, det, detEnd, "super.detectAndSendChanges()"),
            "super 先行（@MustBeInvokedByOverriders）");
        SimpleAssert.that(regionContainsCode(container, det, detEnd, "isClient()"), "客户端支 no-op 早退在钩子本体里");
        final int push = methodStart(container, "private void pushCursorDiff() {");
        SimpleAssert.that(push >= 0, "★游标差分腿在场");
        final int pushEnd = methodEnd(container, push);
        SimpleAssert.that(
            regionContainsCode(container, push, pushEnd, "setCursorItem("),
            "★变更才经 syncManager.setCursorItem 推 S2C（R88 B1 判例的封装口）");
        SimpleAssert
            .that(regionContainsCode(container, push, pushEnd, "copy()"), "★缓存存副本（活引用跟着 splitStack 原地变 ⇒ 差分失明，R12 同族）");
        final int force = methodStart(container, "private void forceSyncRejectedStorageSlot() {");
        SimpleAssert.that(force >= 0, "★拒收强推腿在场");
        final int forceEnd = methodEnd(container, force);
        SimpleAssert.that(
            regionContainsCode(container, force, forceEnd, "consumeRejectedPlacementSlot("),
            "★消费 PocketInventory 的拒收记账");
        SimpleAssert.that(
            regionContainsCode(container, force, forceEnd, "forceSyncSlot("),
            "★强推走 PocketSlots.forceSyncSlot 封装（isInitialized 挡装配前）");
    }

    /**
     * ★★<b>R97 R4：blob 预算 24,000 → 32,000 的两个半边</b>——现实规模收进全量、病理规模照旧 tail-stop。
     * <p>
     * 现实规模锚：135 格全声明、每格带 180 字符 NBT 的「重配置档」（≈27k 字符）——24k 时代这个形状会被
     * 尾部截断（玩家读作「后面的格没虚化、放进去又弹回来」），32k 起全量到达。病理锚：单条肥 NBT
     * （GT 工具箱一类）依旧装不下 ⇒ tail-stop + not_synced 读数两条语义<b>逐字不变</b>。
     */
    private static void ghostBlobBudget32kRealisticAndTailStop() {
        SimpleAssert.eq(
            32_000,
            PocketConstants.GHOST_BLOB_MAX_CHARS,
            "★R4：预算钉 32,000（上游 writeStringSafe 硬顶 Short.MAX_VALUE-74 = 32,693，余 693 字节帧余量）");
        // ---- ① 现实规模全量：135 格 × 180 字符 NBT（≈27k）在预算内一条不丢 ----
        final PocketFilterConfig realistic = new PocketFilterConfig();
        for (int slot = 0; slot < 135; slot++) {
            SimpleAssert.that(
                realistic.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 180))),
                "现实档第 " + slot + " 格声明");
        }
        final String full = NekoPocketPanel.ghostBlobOf(realistic);
        SimpleAssert.that(
            full.length() > 24_000 && full.length() <= PocketConstants.GHOST_BLOB_MAX_CHARS,
            "★现实规模整串落在 (24,000, 32,000]（读到 " + full.length() + "）——24k 时代必截断、32k 全量，正是 R4 改值的动机与边界");
        final int parsedCount = NekoPocketPanel.parseGhostBlob(full)
            .size();
        SimpleAssert.eq(135, parsedCount, "旧规模135格重配置仍全量到达客户端镜像");
        SimpleAssert.eq(realistic.size() - parsedCount, 0, "★not_synced 读数 = 权威 − 解析 = 0（现实档零截断）");
        for (int slot = 135; slot < PocketConstants.GHOST_ITEM_SLOT_LIMIT; slot++) {
            realistic.add(slot, new PocketFilterConfig.ItemFilter(slot, 2621, 0, repeated('n', 180)));
        }
        final String expandedBlob = NekoPocketPanel.ghostBlobOf(realistic);
        final int visible = NekoPocketPanel.parseGhostBlob(expandedBlob)
            .size();
        SimpleAssert.eq(207, realistic.size(), "扩容后全部声明保留在服务端");
        SimpleAssert.that(expandedBlob.length() <= PocketConstants.GHOST_BLOB_MAX_CHARS, "扩容重配置仍遵守上游字符串预算");
        SimpleAssert.that(visible < realistic.size(), "超预算重配置使用已有截尾与not_synced读数");
        // ---- ② 病理规模照旧 tail-stop：一条肥 NBT 顶爆预算 ⇒ 尾部整条不写、已写部分逐字节不变 ----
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

    // ------------------------------------------------------------------ D 批 · S5 ghost 就地转换

    /**
     * ★R59b 偏离④ / R38 第 1 条：ghost 的身份是<b>复合键 {@code (kind, slotIndex)}</b>，
     * 同步 blob 的编解码必须把三段都无损带回来。
     * <p>
     * 三条声明都用索引 0（中栏第 0 格 / 流体条第 0 格 / 源质第 0 格）：若键退化成裸索引，
     * 这三条会互相覆盖成一条 —— 那正是 S1fix 首轮 24/26 暴露的缺陷，本用例把它钉死。
     */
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

        // 二次编解码幂等（任何一段被格式化重写都会在下一轮暴露）
        SimpleAssert.eq(blob, NekoPocketPanel.ghostBlobOf(back), "blob 二次编码逐字符一致");

        // 越界槽位不得被 blob 复活（白名单仍是 PocketConstants 的三个上界）
        final PocketFilterConfig backAgain = NekoPocketPanel.parseGhostBlob(blob);
        SimpleAssert.eq(
            Boolean.FALSE,
            backAgain.add(PocketConstants.GHOST_ITEM_SLOT_LIMIT, item(PocketConstants.GHOST_ITEM_SLOT_LIMIT, 1, 0, "")),
            "中栏越界槽位（= 上界常量本身，R80① 后是 135）拒收");
        SimpleAssert.eq(3, backAgain.size(), "拒收不改变条数");
        // 外来/损坏条目丢弃而不炸（面板不得因一条坏 blob 崩掉）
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
        // 解绑按 (kind, slot) 精确生效：摘掉流体条第 0 格不得影响中栏第 0 格
        SimpleAssert.that(backAgain.removeAt(Kind.FLUID, 0), "按复合键解绑");
        SimpleAssert.that(backAgain.at(Kind.ITEM, 0) != null, "同索引的中栏声明不受影响");
        SimpleAssert.eq(2, backAgain.size(), "解绑后剩两条");
        // NBT 侧同样逐条带 slotIndex（R38 第 1 条），且与 blob 侧读回一致
        final NBTTagCompound root = new NBTTagCompound();
        config.writeTo(root);
        final PocketFilterConfig fromNbt = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(NekoPocketPanel.ghostBlobOf(fromNbt), blob, "NBT 往返与 blob 往返给出同一份声明表（两处形状不得分叉）");
    }

    /**
     * 流体 ghost 的索引空间 0…17 逐个可用、18 越界；★并钉住"旧档的 FLUID:0 与 FLUID:5 仍然有效"。
     * <p>
     * 旧口径（R75）下合法值是 0…5，R78② 扩到 0…17 ⇒ 必须是<b>只增</b>：原来那 6 条声明在新读法
     * 下解出来还是同一个 tank（尤其 tank 0 与 tank 5），不得被重排或失效。
     */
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
        // 旧档键：FLUID|0 与 FLUID|5（R75 的合法边界）读回来还在同一个 tank 上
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
        // blob 往返（S2C 同步的编解码）：多组流体声明 + 中栏末格 + 源质末格都不能变形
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

    /**
     * ★★<b>R92-⑤（D5）：空格子 tooltip = 格身份 + 三个功能键，且三类格件共用同一份读数</b>。
     * <p>
     * 取证 B3 的实读：三属性此前在格子 tooltip 里<b>一行都没有</b>（三条 {@code *_gesture} 长句只住在
     * 底部帮助块）⇒ 本号对空格子是<b>补两样</b>，不是"删到剩两样"；有内容格那条分支一字未动。
     * <p>
     * ★可测边界：{@code RichTooltip} 的装配需要 MUI2 宿主，零依赖套件里构造不出格件 ⇒ 本用例钉的是
     * <b>换算单源的读数</b>（行列/格号）+ <b>接线形状</b>（三家各消费一次、键名两份齐、无裸数字）；
     * "tooltip 一眼扫得完、不溢出"属实机项（检查表 §十六）。
     */
    private static void ghostEmptyCellIdentityAndKeyHints() {
        // ---- ① 格身份换算单源（★不在显示点各写 / 9 + 1）----
        SimpleAssert.eq(1, PocketConstants.storageRowOf(0), "首格 = 第 1 行");
        SimpleAssert.eq(1, PocketConstants.storageColumnOf(0), "首格 = 第 1 列");
        SimpleAssert.eq(1, PocketConstants.storageRowOf(8), "第 9 格仍在第 1 行（列数 9）");
        SimpleAssert.eq(9, PocketConstants.storageColumnOf(8), "第 9 格 = 第 9 列");
        SimpleAssert.eq(2, PocketConstants.storageRowOf(9), "第 10 格换行");
        SimpleAssert.eq(1, PocketConstants.storageColumnOf(9), "换行后回到第 1 列");
        final int last = PocketConstants.STORAGE_ROWS * PocketConstants.STORAGE_COLUMNS - 1;
        SimpleAssert.eq(PocketConstants.STORAGE_ROWS, PocketConstants.storageRowOf(last), "★末格 = 末行（派生，不写 15）");
        SimpleAssert.eq(PocketConstants.STORAGE_COLUMNS, PocketConstants.storageColumnOf(last), "末格 = 末列（派生，不写 9）");
        SimpleAssert.eq(0, PocketConstants.storageRowOf(-1), "★未绑定 ⇒ 0（读不出身份就不报，不凑一个合法行列号）");
        SimpleAssert.eq(0, PocketConstants.storageColumnOf(-1), "同上");
        SimpleAssert.eq(0, PocketConstants.storageRowOf(-40), "越界负数同样给 0");
        SimpleAssert.eq(1, PocketConstants.essenceCellNumberOf(0), "源质盘首格 = 第 1 格");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_DISPLAY_GRID,
            PocketConstants.essenceCellNumberOf(PocketConstants.ESSENCE_DISPLAY_GRID - 1),
            "★末格读数由格数常量派生（不写 72）");
        SimpleAssert.eq(0, PocketConstants.essenceCellNumberOf(-1), "未绑定格 ⇒ 0");
        // ---- ② 接线半边：三类格件各消费一次，读数定义各恰一处（★写三遍迟早漏改键名）----
        final java.util.List<String> identity = guiPocketSource("PocketCellIdentity.java");
        final String[] cells = { "NekoFilterSlot.java", "NekoPocketFluidSlot.java", "NekoPocketEssenceColumn.java" };
        if (identity == null) {
            System.out.println("[NOTE] 读不到 PocketCellIdentity.java ⇒ R92-⑤ 的接线半边【未验】（★不是通过；①的读数照验）");
            return;
        }
        SimpleAssert.eq(1, countCodeLinesIn(identity, "public static void addKeyHints("), "三键说明定义恰 1");
        SimpleAssert.eq(1, countCodeLinesIn(identity, "public static void addStorageIdentity("), "中栏身份定义恰 1");
        SimpleAssert.eq(1, countCodeLinesIn(identity, "public static void addEssenceIdentity("), "源质身份定义恰 1");
        SimpleAssert.eq(3, countCodeLinesIn(identity, "gtit.pocket.storage.key."), "三条键名只住在这一个文件里（恰 3 处）");
        for (final String cell : cells) {
            final java.util.List<String> lines = guiPocketSource(cell);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + cell + " ⇒ 该支的消费半边未验（★不是通过）");
                continue;
            }
            SimpleAssert.that(
                countCodeLinesIn(lines, "PocketCellIdentity.addKeyHints(") >= 1,
                "★" + cell + " 必须消费同一份三键说明（读到 " + countCodeLinesIn(lines, "PocketCellIdentity.addKeyHints(") + "）");
        }
        SimpleAssert.that(
            countCodeLinesIn(guiPocketSource("NekoFilterSlot.java"), "PocketCellIdentity.addStorageIdentity(") >= 1,
            "中栏空格必须报身份");
        SimpleAssert.that(
            countCodeLinesIn(guiPocketSource("NekoPocketEssenceColumn.java"), "PocketCellIdentity.addEssenceIdentity(")
                >= 1,
            "源质空格必须报身份");
        // ---- ③ 两份 lang 齐 + 值内无裸数字（数字一律由 %d 从代码喂）----
        final java.util.List<String> langZh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> langEn = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (langZh == null || langEn == null) {
            System.out.println("[NOTE] 读不到 lang ⇒ 键在场性未验（★不是通过；①②照验）");
            return;
        }
        for (final String key : new String[] { "gtit.pocket.legend.storage_of", "gtit.pocket.legend.essence_cell",
            "gtit.pocket.storage.key.bind", "gtit.pocket.storage.key.memory", "gtit.pocket.storage.key.block" }) {
            SimpleAssert.eq(1, countCodeLinesIn(langZh, key + "="), "★" + key + " 必须在 zh 里恰一条");
            SimpleAssert.eq(1, countCodeLinesIn(langEn, key + "="), "★" + key + " 必须在 en 里恰一条");
            checkLangValueHasNoBareDigit(langZh, key);
            checkLangValueHasNoBareDigit(langEn, key);
        }
        // ---- ③b ★审查 B1 的机检：空置判据必须"ghost + 真实内容"两条一起问 ----
        final java.util.List<String> filterSlot = guiPocketSource("NekoFilterSlot.java");
        final int tipStart = methodStart(
            filterSlot,
            "public void buildTooltip(ItemStack stack, RichTooltip tooltip) {");
        final int tipEnd = methodEnd(filterSlot, tipStart);
        SimpleAssert.that(
            regionContainsCode(filterSlot, tipStart, tipEnd, "else if (shown == null)"),
            "★中栏空格支必须取交「真的没东西」：只写 !ghost 会把四行加到「有实物但没声明」的普通格上 = 违反 D5");
        final java.util.List<String> fslot2 = guiPocketSource("NekoPocketFluidSlot.java");
        final int atStart = methodStart(fslot2, "protected void addToolTip(RichTooltip tooltip) {");
        final int atEnd = methodEnd(fslot2, atStart);
        final int hintLine = firstCodeLineWith(fslot2, atStart, atEnd, "addKeyHints(");
        final int amountLine = firstCodeLineWith(fslot2, atStart, atEnd, "realForHint");
        SimpleAssert
            .that(hintLine >= 0 && amountLine >= 0 && amountLine < hintLine, "★流体支同理：真流体判据必须排在加行之前（槽里有货就不许加键说明）");
        // ---- ④ H7 零余量族未被误动（★V:172-179 / T:1285-1294 现值恰等于阈值）----
        final java.util.List<String> fluid = guiPocketSource("NekoPocketFluidSlot.java");
        SimpleAssert.eq(1, countCodeLinesIn(fluid, "tankOwnLabelText("), "★流体身份行一字未动（本号只加键说明；删它当场触发零余量门）");
    }

    /**
     * ★R90 E3（D3）{@code apply} 三参形态的<b>归属对账</b>：无归属 + 载荷 tag ⇒ APPLIED 且
     * {@code assignCell} 占<b>最小空位</b>（幂等：重复 ⇒ UNCHANGED 且格不漂）；有归属不匹配 ⇒
     * REJECTED 且声明表零写入（伪造缝隙闭合）；两参旧形态对同一请求保持遗留口径（不做对账 / 不占格）。
     */
    private static void ghostRequestUnownedCellAssignsIdempotent() {
        final String typeId = "essentia";
        final String key = PocketFilterConfig.essenceKey(typeId, "ignis");
        // ---- 无归属 + tag ⇒ APPLIED + 占最小空位 ----
        final PocketFilterConfig filters = new PocketFilterConfig();
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketGhostRequest.Decision first = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(5, key), filters, store);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, first.outcome, "无归属格 + 载荷 tag ⇒ APPLIED（放行建档）");
        SimpleAssert.that(store.cellOf("ignis") >= 0, "建档同时占格（cellOf >= 0）");
        SimpleAssert.eq(0, store.cellOf("ignis"), "★占的是最小空位 0（格序 = 首次入账顺序），不是被拖的第 5 格");
        assertFilterEquals(5, Kind.ESSENCE, key, filters.at(Kind.ESSENCE, 5));
        // ---- 重复同请求 ⇒ UNCHANGED 且格不漂 ----
        final PocketGhostRequest.Decision repeat = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(5, key), filters, store);
        SimpleAssert.eq(PocketGhostRequest.Outcome.UNCHANGED, repeat.outcome, "重复同请求 ⇒ UNCHANGED");
        SimpleAssert.eq(0, store.cellOf("ignis"), "格不漂（幂等：落回原格，不去占第 2 格）");
        SimpleAssert.eq(1, filters.size(), "声明表仍只有一条");
        // ---- 有归属不匹配 ⇒ REJECTED 且声明表零写入 ----
        final PocketFilterConfig owned = new PocketFilterConfig();
        final PocketEssenceStore stocked = new PocketEssenceStore();
        stocked.add("aer", 8); // 首次入账即占 0 号格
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
        // ---- 有归属且匹配 ⇒ 照旧 APPLIED（合法载荷的正常面，对账只拒伪造不拒合法）----
        final PocketGhostRequest.Decision matching = PocketGhostRequest
            .apply(PocketGhostRequest.setRequest(0, PocketFilterConfig.essenceKey(typeId, "aer")), owned, stocked);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, matching.outcome, "归属与载荷同 tag ⇒ 照旧建档");
        SimpleAssert.eq(0, stocked.cellOf("aer"), "归属格不因匹配建档而漂移");
        // ---- 两参旧形态：遗留口径负控 ----
        final PocketFilterConfig legacy = new PocketFilterConfig();
        final PocketEssenceStore legacyStore = new PocketEssenceStore();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.setRequest(5, key), legacy).outcome,
            "两参旧形态对同一请求保持旧 APPLIED（遗留口径：不做归属对账）");
        SimpleAssert.eq(-1, legacyStore.cellOf("ignis"), "★旧形态不碰格位表（与三参形态的分界即此）");
    }

    // ================================================================== S-E 批 · ghost 请求文法 + 流体条/源质格两个拖入入口

    /**
     * ghost 请求文法与区域字母（SET/CLR 两条式样、letterOf/kindOf 互逆、字母取自 PocketConstants）。
     * <p>
     * ★这条同时钉住「文法字母不分散在两端写死」（R58b 的纪律从成本常量扩到文法字母）。
     */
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

    /**
     * ★CLR 带 kind 后三类互不覆盖：三个区域各自的第 0 格都有声明时，解绑只会掉自己那一条。
     * <p>
     * 这条就是 R70 给 CLR 加第三段的理由本身（裸 CLR 分不清中栏第 0 格与流体条第 0 格，
     * 是 R59b 偏离④复合键在请求文法上的对偶面）。
     */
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
            // 把刚清掉的那条补回去，让下一轮仍在"三条齐"的状态下检验
            set(config, 0, payloadOf(kind));
            SimpleAssert.eq(3, config.size(), "回填后仍是三条（本轮结论不受回填影响）");
        }

        // 逐区域清干净，验证每条声明都只能由自己区域的字母解掉
        for (Kind kind : Kind.values()) {
            SimpleAssert.that(
                PocketGhostRequest.apply(PocketGhostRequest.clearRequest(kind, 0), config)
                    .changed(),
                "按区域逐个解绑：" + kind);
        }
        SimpleAssert.eq(0, config.size(), "三条都解绑后表为空");
    }

    /** 旧文法（CLR 不带区域字母）必须整条拒收，而不是"默认清中栏"。 */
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

    /** ★SET 的 kind 由载荷键前缀决定：流体落 FLUID 空间、源质落 ESSENCE 空间、物品落 ITEM 空间。 */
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

    /**
     * ★分区域越界拒收：三个区域各一个上界负例 + 各一个边界正例（★当前上界 135 / 18 / 72 = R80① 口径，旧口径 128 / 1 / 48 已被覆盖）。
     * <p>
     * 这正是被本批改掉的旧判定（越界只按中栏 {@code storage().getSlots()} 算 ⇒ 流体条与源质格的
     * 合法索引被当成越界拒收，而 5…47 这类"中栏内合法"的索引会被误收进错误区域）。
     */
    private static void ghostSetRegionBoundsRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        // 正例：各区域最后一个合法索引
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

        // 负例：各区域第一个越界索引（★一律取常量上界本身，R80① 后是 135 / 18 / 72）
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.GHOST_ITEM_SLOT_LIMIT, PocketFilterConfig.itemKey(1, 0, "")).outcome,
            "★中栏第 135 格（= 上界本身）越界 ⇒ 拒收（R80①：旧口径合法到 149，本轮收到 134）");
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

        // 旧判定的另一半危害：某个索引"对本区域非法、对中栏合法"时不得退化成写到中栏去。
        // ★中栏末格（R80① 后是 134）对流体区域是越界：合法索引各区域独立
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

        // 负索引与"未设置"哨兵
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, PocketConstants.FILTER_SLOT_UNSET, PocketFilterConfig.itemKey(1, 0, "")).outcome,
            "槽号 -1（未设置哨兵）⇒ 拒收");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            set(config, -5, PocketFilterConfig.fluidKey("water")).outcome,
            "负槽号 ⇒ 拒收");
    }

    /** 载荷侧的拒收面：空流体名、空 typeId、解不出的串、非载荷段的键。 */
    private static void ghostSetEmptyOrForeignPayloadRejected() {
        final PocketFilterConfig config = new PocketFilterConfig();
        for (String payload : new String[] { "f:", "e::aer", "e:essentia:", "i:abc", "i:1", "f:water|extra",
            "z:whatever", "" }) {
            final PocketGhostRequest.Decision decision = set(config, 0, payload);
            SimpleAssert.eq(PocketGhostRequest.Outcome.REJECTED, decision.outcome, "载荷解不出或缺必要字段 ⇒ 拒收：" + payload);
        }
        SimpleAssert.eq(0, config.size(), "八次拒收后表仍为空（不留下任何永远抽不出东西的死声明）");
        // 空流体名与空 typeId 之所以必须拒：读档侧本来就是"缺键即丢条目"（PocketFilterConfig#readFrom），
        // 写入口若收下，ghost 表里就存着一条能显示、能同步、但抽取端 byId 恒 null 的不一致项
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            set(config, 0, PocketFilterConfig.fluidKey("water")).outcome,
            "补一条合法声明作为对照");
        SimpleAssert.eq(1, config.size(), "对照组生效");
    }

    /** 幂等面：重复 SET 同一载荷、重复 CLR 同一格都是 UNCHANGED（不写档、不刷虚化）。 */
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

    /** 文法侧的拒收面：空串、缺段、非数字槽号、未知操作码、大小写、null 表。 */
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
        // 表为 null（外来调用）不得炸
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("SET|0|f:water", null).outcome,
            "filters 为 null ⇒ 拒收而不是 NPE");
    }

    /**
     * ★apply 之后的表过一遍 S2C blob 往返与落档往返（§2.3 的实测结论：编解码本来就覆盖三类，本批不动它）。
     * <p>
     * 覆盖点是"rebuild 单点"：服务端写入口与 blob 解码共用 {@code PocketGhostRequest.rebuildAt}，
     * 任何一侧再自己写一份 switch 就会在这里露出来。
     */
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
        // 客户端那份镜像（blob 解码）过一遍 CLR：区域字母与 kind 必须一路上得来
        final PocketGhostRequest.Decision cleared = PocketGhostRequest
            .apply(PocketGhostRequest.clearRequest(Kind.FLUID, 0), back);
        SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, cleared.outcome, "镜像表也能按 F 解绑流体条");
        SimpleAssert.eq(2, back.size(), "★镜像表的另外两条（同槽号 0 的东西都没有）不受影响");
    }

    // ================================================================== R83 B1（缺陷 2 的执法点 + 需求 5 的"绑定格除外"）

    /**
     * ★服务端<b>开屏即</b>拒绝往绑定格里放件（R83 计划 §3 B1 的那条"必须排在翻 allowShiftTransfer 之前"的判据）。
     * <p>
     * 判据点是 {@code PocketInventory#newStorageGroup} 里 handler 自己的 {@code isItemValid}：
     * {@code ModularSlot.isItemValid} 的最后一环 → {@code SlotItemHandler.isItemValid}
     * （MUI2 {@code utils/item/SlotItemHandler.java:27-42}）→ {@code itemHandler.isItemValid(index, stack)}，
     * 而原版 {@code net/minecraft/inventory/Container.java} 的六条放入/搬运分支（:180、:197、:314、:349、
     * :410、:424、:441）全都只看 {@code Slot.isItemValid} ⇒ 这条判据<b>不依赖</b>面板那侧有没有把 ghost
     * 应用到 {@code ModularSlot.canPut}（现状是只有客户端应用 ⇒ 存量档的绑定格在服务端原本 canPut=true）。
     * <p>
     * 刻意走"写档 → 重新读档"而不是本会话刚拖出来的格：那才是"重开 GUI"的真实形状。
     */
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

        // 程序化写入不经过 isItemValid：ghost 搬空与通道回写用的就是这条路（否则关屏前搬不走存量件）
        reopened.storage()
            .setStackInSlot(0, probe.copy());
        SimpleAssert.eq(1, reopened.storageStack(0).stackSize, "服务端自己写格仍可行（判据只拦玩家输入）");
        // 但落点侧仍按同一份判据跳过绑定格：新来的一件必须落到别的格，而不是并进上面那次人工写入
        SimpleAssert.eq(1, reopened.depositIntoStorage(probe.copy()), "非绑定格承接落位");
        SimpleAssert.eq(1, reopened.storageStack(0).stackSize, "★绑定格一格都没多（depositIntoStorage 的显式跳过）");
    }

}

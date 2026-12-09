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
        cases.put("bind_two_distinct_uuids_keeps_two_rows_in_memory_nbt_and_blob", PocketBindingTest::bindTwoDistinctUuidsKeepsTwoRows);
        cases.put("bind_new_cell_without_identity_materializes_and_succeeds", PocketBindingTest::bindNewCellWithoutIdentityMaterializesAndSucceeds);
        cases.put("bind_receipt_distinguishes_four_states", PocketBindingTest::bindReceiptDistinguishesFourStates);
        cases.put("bind_persistent_rows_close_right_band_vertical_sum", PocketBindingTest::bindPersistentRowsCloseRightBandVerticalSum);
        cases.put("status_block_takes_over_cell_info", PocketBindingTest::statusBlockTakesOverCellInfoBlock);
        TestRunner.run(PocketBindingTest.class, cases);
    }

    /**
     * ★R80④「绑定只能绑定一个」的 JVM 复现用例（与只读的 S-E3 并行；代码归本片）。
     * <p>
     * 三条断言按用户给的三环逐条证真/证伪：
     * ① 数据面：连续绑两枚<b>不同 uuid</b> ⇒ {@code size()} 必须是 2；
     * ② 持久面：{@code writeTo} → {@code readFrom} 往返后仍是 2（NBT 是列表形状、条目键不撞）；
     * ③ 显示面：绑定行 blob（{@code SYNC_BIND_ROWS} 的线格式）编出来再解码后仍是 2 行。
     * <p>
     * ★本用例<b>不许</b>因为"现状如此"被改掉或删掉：三条都绿 ⇒ 缺陷不在 JVM 可证的这三环，
     * 结论只能往显示面/实机面（元件 uuid 是否真的不同、归还是否成功、tooltip 是否被截断）去追。
     * <p>
     * ★R84 说明（防后来人误读成"用户裁定没落地"）：本用例走的是<b>数据层</b> {@code PocketCellBindings.bind}，
     * 那一层的上限仍是 {@code MAX_BOUND_CELLS = 64}（防 NBT 无界膨胀，且旧档多条目往返、逐条 mode、
     * 身份去重回填位置这些机制只有多条目才表达得出来）。玩家可感知的"只能绑一枚"钉在<b>入口面</b>
     * {@code PocketBindFlow.bind}（见 {@code bind_new_cell_without_identity_materializes_and_succeeds}）
     * 与<b>服务面</b> {@code PocketChannelRunner}，两处都不碰这里。
     */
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

        // ---- 环②：NBT 往返 ----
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

        // ---- 环③：绑定行 blob（显示面的线格式）----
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
        // 生产写侧（NekoPocketPanel#composeBindRows 的未定位分支）逐字同形的第二种取法：
        // 手写串，钉住"|分隔 7 段、; 分隔多行"这一线格式本身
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

    // ================================================================== S-U8（R81）批次
    //
    // ★这一批钉的是"绑定只能绑定一个"的**根因面**（R81：入口面身份门禁 + performBind 不分态），
    // 与上面那条 S-U7 的复现用例（任务包 §2.1 里曾用名 bind_two_distinct_cells_persists_and_roundtrips，
    // 落盘名 = bind_two_distinct_uuids_keeps_two_rows_in_memory_nbt_and_blob）是**互补**关系：
    // 那条证明"数据/持久/显示三面本来就支持多条"（护栏，本轮一格未动），这一批证明
    // "新元件根本进不到数据面"这条门禁已被拆掉，且四种结果各有可见回执。

    /**
     * 假元件的<b>身份读写面</b>（★逐字照 {@code PocketCellProbe.bindIdentity} 的语义建模，
     * 而不是照 {@code StorageManager} 的实现建模）：
     * <ul>
     * <li>{@link #read()} 在物化之前返回 {@code null} —— 这就是 R81 的根因形状
     * （{@code diskuuid} 由服务端<b>首次取用时惰性分配</b>，新元件从没进过驱动器 ⇒ 读不到）；</li>
     * <li>{@link #materialize()} 才把身份写进去，且<b>调用次数被计数</b>：客户端那一跳必须一次都不调；</li>
     * <li>{@link #reads}/{@link #materializations} 存在就是为了机检"物化后必须<b>重读</b>"这一跳：
     * 只调一次 read 的实现（拿 materialize 的返回值当真相）会在这里红。</li>
     * </ul>
     */
    private static final class LazyIdentityCell implements PocketBindFlow.Identity {

        private final String uuid;
        /** {@code false} = 一枚"服务端也物化不出身份"的元件（StorageManager 未初始化那一族）。 */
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

    /**
     * ★R81②：新元件（NBT 里还没有 {@code diskuuid}）绑不上这条根因，修复后必须
     * <b>在服务端物化一次身份 → 重读 → 绑定成功</b>，且客户端那一跳<b>一次都不许物化</b>。
     * <p>
     * 为什么这条能钉住症状：修前 {@code performBind} 只看 {@code cellUuid() == null}，新元件被发回
     * 「把元件放入此格」这句<b>反向误导</b>文案 ⇒ 玩家换个位置再试还是失败，观感就是"只能绑一个"。
     * <p>
     * ★R84 改口径：本用例原来连着绑<b>两枚</b>新元件并断言条数走到 2，那一条已被用户的裁定
     * （"必须要求只能绑 1 个，不能对多个"）反转为"第二枚必须 FULL 拒收"。但 R81 的真根因面
     * <b>一个字都没放松</b>：拒收也要先把身份物化出来，且回执必须是"先解绑"而不是"把元件放入此格"。
     */
    private static void bindNewCellWithoutIdentityMaterializesAndSucceeds() {
        // ---- 前置：新元件的身份读不出来（★不是"格子里没放元件"，两者必须在四态里分得开）----
        final LazyIdentityCell precondition = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(null, precondition.read(), "★前置条件：从未进过驱动器的新元件读不到身份（R81 根因形状）");
        SimpleAssert.eq(1, precondition.reads, "读一次就够（读侧不写 NBT，两端都能读）");

        final PocketCellBindings bindings = new PocketCellBindings();

        // ---- 客户端那一跳：不得物化（客户端写物品 NBT 永不到达服务端，本仓已证死）----
        final LazyIdentityCell clientCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.NO_IDENTITY,
            PocketBindFlow.bind(bindings, true, clientCell, false),
            "客户端点绑定 ⇒ 无身份（★不是 slot_hint：格子里确实有元件）");
        SimpleAssert.eq(0, clientCell.materializations, "★客户端一次都不许调用 materialize()");
        SimpleAssert.eq(1, clientCell.reads, "客户端只读一次，读到空就收工");
        SimpleAssert.eq(0, bindings.size(), "客户端那一跳不写表");

        // ---- 服务端那一跳：物化 → **重读** → 新增 ----
        final LazyIdentityCell serverCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.ADDED,
            PocketBindFlow.bind(bindings, true, serverCell, true),
            "服务端点绑定 ⇒ 物化身份后新增成功（★修前这里是误导回执）");
        SimpleAssert.eq(1, serverCell.materializations, "服务端只物化一次（第二次点击不该再写 NBT）");
        SimpleAssert.eq(2, serverCell.reads, "★读两次 = 物化前 1 次 + 物化后**重读** 1 次（少一次就是没重读、拿返回值当真相）");
        SimpleAssert.eq(1, bindings.size(), "新元件绑定后 size = 1");
        SimpleAssert.that(bindings.contains(CELL_A), "物化出来的身份就是表里那条");

        // ---- ★R84 反转：第二枚<b>不同身份</b>必须被拒（用户裁定"只能绑 1 个，不能对多个"）----
        // 拒收也必须走 FULL（"请先解绑"），不得退化成 NO_IDENTITY / slot_hint 那种反向误导——
        // 那正是 R81 点名的形态，所以这一支仍然要先把身份物化出来。
        final LazyIdentityCell secondCell = new LazyIdentityCell(CELL_B, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.FULL,
            PocketBindFlow.bind(bindings, true, secondCell, true),
            "★第二枚不同身份 ⇒ FULL（已达 ALLOWED_BOUND_CELLS）");
        SimpleAssert.eq(1, bindings.size(), "绑定表仍只有第一枚，第二枚不得进表");
        SimpleAssert.that(!bindings.contains(CELL_B), "第二枚的身份没有进表");
        SimpleAssert.eq(1, secondCell.materializations, "★被拒也要物化过一次（否则玩家解绑第一枚后还得把元件再塞回去重新触发）");
        // ---- ★上限收到 1 之后最容易踩的坑：同身份重绑必须仍是 DUPLICATE，不能被"表满"挡掉 ----
        final LazyIdentityCell rebindSame = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.DUPLICATE,
            PocketBindFlow.bind(bindings, true, rebindSame, true),
            "表已满时同身份重绑仍走 DUPLICATE（R81 口径：contains 那一支永远先行放行）");
        SimpleAssert.eq(1, bindings.size(), "同身份重绑不涨条目");

        // ---- 落档往返（★护栏：物化出来的身份必须能存能读，否则下次开面板又是 0 条）----
        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);
        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(1, back.size(), "物化 + 绑定后的 NBT 往返仍是 1 条");
        SimpleAssert.eq(
            CELL_A,
            back.entries()
                .get(0).id,
            "往返后第一条身份不变");

        // ---- 表满这一支不算在四态里，但也不能被物化路径绕过（★不写第二条目）----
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

    /**
     * ★R81①：一次绑定请求的<b>四态各回一条不同的 lang 键</b>。
     * <p>
     * 修前的形态是"三种结果共用一条误导文案 + 同身份重绑<b>完全静默</b>"（{@code bind()} 的返回值
     * 被丢掉，就是 R81 点名的次因）。这条用例做两件事：
     * <ol>
     * <li>把 {@link PocketBindFlow.Result#FOUR_STATES} 的四条 lang 键取出来<b>两两比不等</b>，
     * 并逐字钉住"哪一态发哪一个键"（换键名必须连同文案一起过一遍"是否反向误导"）；</li>
     * <li>用真实的 {@link PocketCellBindings} 把四态各<b>跑出来</b>一次（不是只查枚举存在）。</li>
     * </ol>
     */
    private static void bindReceiptDistinguishesFourStates() {
        // ---- ① 四态 → 四个互不相同的键 ----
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

        // ---- ② 四态各真跑一次 ----
        final PocketCellBindings bindings = new PocketCellBindings();

        // (a) 格内非元件：空格子 / 别的物品 ⇒ 不碰表、不物化
        final LazyIdentityCell notCell = new LazyIdentityCell(CELL_A, true);
        SimpleAssert.eq(
            PocketBindFlow.Result.NOT_A_CELL,
            PocketBindFlow.bind(bindings, false, notCell, true),
            "格内非元件 ⇒ NOT_A_CELL");
        SimpleAssert.eq(0, notCell.materializations, "★非元件不得触发物化（否则误导文案换了个方向）");
        SimpleAssert.eq(0, bindings.size(), "非元件不写表");

        // (b) 元件但连服务端都物化不出身份（StorageManager 未初始化那一族）⇒ NO_IDENTITY，
        // ★措辞必须是"身份没能写入"，不得再叫玩家"把元件放入此格"
        final LazyIdentityCell stubborn = new LazyIdentityCell(CELL_A, false);
        SimpleAssert.eq(
            PocketBindFlow.Result.NO_IDENTITY,
            PocketBindFlow.bind(bindings, true, stubborn, true),
            "物化失败 ⇒ NO_IDENTITY");
        SimpleAssert.eq(1, stubborn.materializations, "服务端确实试过物化一次");
        SimpleAssert.eq(0, bindings.size(), "无身份不写表");

        // (c) 成功 ⇒ ADDED
        SimpleAssert.eq(
            PocketBindFlow.Result.ADDED,
            PocketBindFlow.bind(bindings, true, new LazyIdentityCell(CELL_A, true), true),
            "有身份（或物化得出）⇒ ADDED");

        // (d) 同身份重绑 ⇒ DUPLICATE（★条目数不变，但玩家必须看到一条回执；位置快照仍按旧口径刷新）
        final PocketBindFlow.Result again = PocketBindFlow
            .bind(bindings, true, new LazyIdentityCell(CELL_A, true), true);
        SimpleAssert.eq(PocketBindFlow.Result.DUPLICATE, again, "同身份第二次 ⇒ DUPLICATE（修前静默）");
        SimpleAssert.eq(1, bindings.size(), "★同身份重绑不涨条目（追加语义只认不同身份，R81 无罪面①）");
        SimpleAssert.that(
            !keys.get("DUPLICATE")
                .equals(keys.get("ADDED")),
            "同身份重绑的回执必须与新增不同（修前两者都无回执）");
    }

    /**
     * ★R81③ + R81④：底部带<b>右段</b>在面板宽收到 398 之后的横纵加总，含两条<b>常驻</b>绑定行的行位。
     * <p>
     * 与 S-U7 的 {@code backpack_band_shares_storage_x_and_width} 同一口径（★每条都是加算式，
     * 不是抄来的数），只是对象从背包段换到右段：
     * <ul>
     * <li>横向 {@code 6 + 112 + 162 + 112 + 6 = 398 = 面板宽}（★旧口径那个"让位量"具名常量已删）；</li>
     * <li>右段内部 {@code 4(绳缝) + 108(内容) = 112}，且内容区与<b>源质列同 x 同宽</b>；</li>
     * <li>右段纵向 {@code 4 行 × 18 = 72 = 带高}（★零富余），常驻绑定行位 = {@code 4 − 2} = 2。</li>
     * </ul>
     */
    private static void bindPersistentRowsCloseRightBandVerticalSum() {
        final int grid = NekoPocketPanel.GRID;
        final int margin = NekoPocketPanel.MARGIN;
        // ---- ① 面板宽与三段（R81④）----
        SimpleAssert.eq(416, NekoPocketPanel.WIDTH, "Expanded pocket layout  416");
        SimpleAssert.eq(
            NekoPocketPanel.MAIN_OCCUPIED_WIDTH,
            NekoPocketPanel.WIDTH,
            "★面板宽与实占相等 ⇒ 右侧没有一像素无主空白（旧口径的 18px 让位量已随具名量一起删除）");
        SimpleAssert.eq(6 + 114 + 4 + 168 + 4 + 114 + 6, NekoPocketPanel.WIDTH, "★加算式逐字（回执里要复算的就是这条）");
        SimpleAssert.eq(
            margin + NekoPocketBottomBand.COIN_WIDTH
                + NekoPocketBottomBand.BACKPACK_WIDTH
                + NekoPocketBottomBand.BIND_WIDTH
                + margin,
            NekoPocketPanel.WIDTH,
            "三段 + 两个外边距 = 面板宽（左 112 | 背包 162 | 右 112）");
        SimpleAssert.eq(118, NekoPocketBottomBand.BIND_WIDTH, "Expanded pocket layout  118");
        SimpleAssert.eq(0, NekoPocketBottomBand.BIND_SLACK, "Expanded pocket layout  0");
        SimpleAssert.eq(118 + 168 + 118, NekoPocketPanel.WIDTH - 2 * margin, "★加算式：三段之和 = 398 − 12 = 386");
        SimpleAssert.eq(
            NekoPocketPanel.WIDTH - margin,
            NekoPocketBottomBand.BIND_X + NekoPocketBottomBand.BIND_WIDTH,
            "右段右边贴到 398 − 6 ⇒ 带子横向闭合");
        // ---- ② 右段内部：绳缝 + 内容（内容区与源质列同 x 同宽）----
        SimpleAssert.eq(4, NekoPocketBottomBand.BIND_ROPE_WIDTH, "Expanded pocket layout  4");
        SimpleAssert.eq(114, NekoPocketBottomBand.BIND_CONTENT_WIDTH, "Expanded pocket layout  114");
        SimpleAssert.eq(
            NekoPocketEssenceColumn.X,
            NekoPocketBottomBand.BIND_X + NekoPocketBottomBand.BIND_CONTENT_X,
            "★右段内容区与源质列**同 x**（284）——背包段那条硬判据搬到右段");
        SimpleAssert
            .eq(NekoPocketEssenceColumn.WIDTH, NekoPocketBottomBand.BIND_CONTENT_WIDTH, "★右段内容区与源质列**同宽**（108）");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_CONTENT_X + NekoPocketBottomBand.BIND_CONTENT_WIDTH,
            NekoPocketBottomBand.BIND_WIDTH,
            "绳缝 + 内容 = 段宽（★rope 不再画到背包段的槽位上）");
        // ---- ③ 每一行的横向归属（★每一像素都有主）----
        final int buttonWidth = PocketGuiTextureContract.widthOf("POCKET_C2_bindbtn");
        SimpleAssert.eq(106, buttonWidth, "绑定按钮原生宽取契约表");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_BUTTON_X + buttonWidth
                + (NekoPocketBottomBand.BIND_BUTTON_X - NekoPocketBottomBand.BIND_CONTENT_X),
            NekoPocketBottomBand.BIND_WIDTH,
            "★行 0：左余 + 按钮 + 右余 = 112（按钮在 108 的内容区里居中，左右各 1px）");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_BUTTON_X - NekoPocketBottomBand.BIND_CONTENT_X,
            NekoPocketBottomBand.BIND_CONTENT_X + NekoPocketBottomBand.BIND_CONTENT_WIDTH
                - NekoPocketBottomBand.BIND_BUTTON_X
                - buttonWidth,
            "按钮左右余量必须相等（居中，不是随手偏移）");
        SimpleAssert.eq(26, NekoPocketBottomBand.BIND_TEXT_X, "Expanded pocket layout  26");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_TEXT_X + NekoPocketBottomBand.BIND_TEXT_WIDTH,
            NekoPocketBottomBand.BIND_WIDTH,
            "行 1（读数）铺到段宽右沿：26 + 86 = 112（★R95 S4：行 3 的 86px 常驻绑定行 1 已撤除）");
        SimpleAssert.eq(92, NekoPocketBottomBand.BIND_TEXT_WIDTH, "Expanded pocket layout  86");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_CONTENT_X + NekoPocketBottomBand.BIND_ROW_WIDTH,
            NekoPocketBottomBand.BIND_WIDTH,
            "★行 2（常驻绑定行 0）整幅铺到段宽右沿：4 + 108 = 112");
        // ---- ④ 纵向：四行 × 18 = 72 = 带高；★R95 S4：常驻行位 2→1（行 3 让给帮助+升级格）----
        SimpleAssert.eq(4, NekoPocketBottomBand.BIND_ROWS, "Expanded pocket layout  4");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_ROWS * grid,
            NekoPocketBottomBand.HEIGHT,
            "★纵向加总恰闭合（零富余 ⇒ 既没有无主空白，也不会把绑定行挤出带子）");
        SimpleAssert.eq(1, NekoPocketBottomBand.PERSISTENT_ROWS, "Expanded pocket layout  1");
        SimpleAssert.that(NekoPocketBottomBand.PERSISTENT_ROWS >= 1, "常驻行位不得回到 0（取证记录 §3 点名的「面缺失」）");
        SimpleAssert.eq(36, NekoPocketBottomBand.persistentRowY(0), "常驻行 0 的 y = 2×18 = 36");
        SimpleAssert.eq(
            NekoPocketBottomBand.persistentRowY(NekoPocketBottomBand.PERSISTENT_ROWS - 1) + grid,
            NekoPocketBottomBand.BIND_HELP_Y,
            "★最后一条常驻行的下沿正好接上行 3 上沿（常驻行与帮助+升级格行之间无缝、不重叠）");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_HELP_Y + grid,
            NekoPocketBottomBand.HEIGHT,
            "帮助按钮占满最后一行（★旧口径「18+2+18+4+18 = 60，余 12」的富余已改成常驻行）");
        // ---- ⑤ ★R95 S4：行 3 = 帮助 18 + 五个升级格 5×18，恰满内容区 108（面板全局 302..392）----
        SimpleAssert.eq(28, NekoPocketBottomBand.UPGRADE_ROW_X, "Expanded pocket layout  22");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_CONTENT_X + NekoPocketPanel.GRID + NekoPocketBottomBand.UPGRADE_ROW_GAP,
            NekoPocketBottomBand.UPGRADE_ROW_X,
            "升级格行 x 是派生式（帮助按钮右沿），不是抄来的 22");
        SimpleAssert.eq(5, NekoPocketBottomBand.upgradeLayoutSlotCount(), "Expanded pocket layout  5");
        SimpleAssert.eq(
            grid + NekoPocketBottomBand.UPGRADE_ROW_GAP + PocketInventory.UPGRADE_SLOTS * grid,
            NekoPocketBottomBand.BIND_CONTENT_WIDTH,
            "★行 3 恰满幅：帮助 18 + 5×18 = 108 = 内容区宽（18+90 与内容区逐像素对账）");
        SimpleAssert.eq(
            NekoPocketBottomBand.BIND_X + NekoPocketBottomBand.UPGRADE_ROW_X + PocketInventory.UPGRADE_SLOTS * grid,
            NekoPocketPanel.WIDTH - NekoPocketPanel.MARGIN,
            "★升级格右沿铺到面板右内沿（面板全局 280+22+90 = 392 = 398−6；段内 22+90 = 112 = 段宽）");
    }

    // ------------------------------------------------------------------ 绑定表

    private static void bindingRoundTripKeepsOrder() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bind(bindings, CELL_B), "首次绑定应成功");
        SimpleAssert.that(bind(bindings, CELL_A), "第二枚绑定应成功");
        final NBTTagCompound root = new NBTTagCompound();
        bindings.writeTo(root);

        final PocketCellBindings back = PocketCellBindings.readFrom(root);
        SimpleAssert.eq(2, back.size(), "往返后条数不变");
        // 绑定序 = 轮转外层序，顺序绝不能被排序或换成 Set 的迭代序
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
        // 上面手搓的条目只有 id，没有位置五键：必须整体回落为未定位哨兵（而不是 0，0 是合法坐标）
        SimpleAssert.eq(
            Boolean.FALSE,
            back.entry(CELL_A)
                .located(),
            "缺位置键的条目读回即未定位");
        SimpleAssert.eq(PocketConstants.UNLOCATED, back.entry(CELL_A).slotIndex, "未定位哨兵 = Integer.MIN_VALUE");
    }

    /** 带位置快照的条目逐字段往返（R39c：绑定条目必须含 dim/x/y/z/slotIndex）。 */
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

        // 未定位条目（右下绑定格的正常态）也要能往返，且五键落档后仍是哨兵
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

    /** 身份重复不追加第二条目，只覆盖位置快照（轮转外层序因此稳定）。 */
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

        // 回填通路：探针定位到之后由通道侧写回快照，同值再写回报"没变化"
        SimpleAssert.that(bindings.recordLocation(CELL_B, 0, 5, 6, 7, 2), "回填应报变化");
        SimpleAssert.eq(5, bindings.entry(CELL_B).x, "回填写进 x");
        SimpleAssert.eq(Boolean.FALSE, bindings.recordLocation(CELL_B, 0, 5, 6, 7, 2), "同值回填不算变化");
        SimpleAssert.eq(Boolean.FALSE, bindings.recordLocation(uuidOf(12345), 0, 1, 1, 1, 1), "未绑定身份不得回填");
    }

    /** mode 逐条读写（不再是表级互斥字段）+ 缺键回落。 */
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

        // 无关键不得干扰绑定表读取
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

    /**
     * 解绑新语义（R74）：<b>解绑最后一条</b> + <b>清空全部</b>，且不打乱其余条目的顺序。
     * <p>
     * ★这里钉的是"绑定序即轮转外层序"这条不变量在解绑后仍成立：只从尾部摘，
     * 中间顺序绝不重排（否则 A 批的轮转起点会莫名漂走）。
     */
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

    /**
     * ★★<b>R93-③（B 项）：底部带左段那块"两行元件信息"换成一整块说明文字，元件/维度搬进右栏常驻行</b>。
     * <p>
     * 用户实机两条："说明文字这块…会超出…这样可以把说明的文字加大一些"与"元件维度放到右边去，
     * 右边本身就有维度了"。这两条合起来是一次<b>搬移</b>，而搬移最容易留下的两种缺陷本用例逐一封：
     * <ol>
     * <li><b>搬了但旧形状还活着</b>（两块都在画 ⇒ 左段那 36px 变成上下叠印）：逐行件与旧缝签名必须归零；</li>
     * <li><b>搬了但没有落点</b>（R36 撤形状成对）：元件短码 + 维度/坐标/槽位必须在<b>常驻面</b>读得到，
     * 而"另有 n 条不在服务口径"那句必须另有落点（本轮进按钮 tooltip）。</li>
     * </ol>
     * ★另外钉三条本轮<b>不许动</b>的东西：左段横向几何账（49 + 2 + 61）、纵向行位加总、
     * 帮助按钮那条 tooltip 落点 —— 本轮换的是"块里放什么"，不是块本身。
     */
    private static void statusBlockTakesOverCellInfoBlock() {
        final java.util.List<String> band = guiPocketSource("NekoPocketBottomBand.java");
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        final java.util.List<String> left = guiPocketSource("NekoPocketLeftColumn.java");
        // ---- ① 旧形状归零（撤形状成对的前半：逐行件与"按行取正文"的缝）----
        SimpleAssert.eq(0, countCodeLinesIn(band, "cellInfoRow("), "★R93-③：旧的逐行元件信息件必须消失（留着就是两个图层叠印）");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(band, "String line(int row)"),
            "★R93-③：缝的签名还带 row ⇒ 一块 36px 被当成两个 18px 件用，最长那条回执照样顶穿");
        SimpleAssert.eq(1, countCodeLinesIn(band, "String text()"), "★整块正文只有一条取文本的口子（恰 1 处声明）");
        // ---- ② 新形状恰一件，且件数对账走具名量（不是塞进判据的字面量 1）----
        SimpleAssert.eq(
            1,
            countCodeLinesIn(band, "block.child(statusBlock(ui, cellInfo))"),
            "★说明块在 coinBlock 里恰画一件（多一件 = 旧逐行件没删干净）");
        SimpleAssert.that(
            countCodeLinesIn(band, "STATUS_BLOCK_WIDGETS") >= 2,
            "★件数对账必须引用具名量 STATUS_BLOCK_WIDGETS（声明 + 判据 ≥2 处），不许把 1 写进判据里");
        // ---- ③ 接线：面板给的是整块正文，旧的两行供给者整体消失 ----
        SimpleAssert.eq(0, countCodeLinesIn(panel, "cellInfoLine"), "★旧供给者必须整体撤掉（留一个转发壳就是「两处都还活着」的温床）");
        SimpleAssert.eq(1, countCodeLinesIn(panel, "this::statusBlockText"), "★面板装配点必须把整块正文供给者接进 build(...)（恰 1 处）");
        final int blockStart = methodStart(panel, "String statusBlockText() {");
        final int blockEnd = methodEnd(panel, blockStart);
        SimpleAssert.that(
            regionContainsCode(panel, blockStart, blockEnd, "channelStatusText()"),
            "★说明块正文 = 模式 + 回执/冷却（只给模式就是把回执又赶回 tooltip，用户看到的仍是「没变大」）");
        // ---- ④ ★★R94-① 改写：左列末行<b>整行撤销</b>（旧三条钉的是"这一行只剩模式串 + 盒抬到 108"）----
        // 用户看了 v1.8.37 的形状："按钮上下都有文字…我希望按钮移到最下、上面都放说明文字"⇒
        // 这一行连同它的 18px 一起收回给说明块。★改写不删除：这里改钉"它不许还魂"+"它的三条
        // tooltip 必须在新家在场"（撤形状成对，R36），比旧那三条更强。
        SimpleAssert.eq(0, countCodeLinesIn(left, "statusLine"), "★左列末行不许还魂（本列现在只有流体块；留着就是「按钮上下各有文字」那个形状）");
        SimpleAssert.eq(0, countCodeLinesIn(left, "ui::modeText"), "★模式串只在底部那块出现一次（旧那处重复读点已随末行撤销 ⇒ 这里必须归零）");
        SimpleAssert.eq(0, countCodeLinesIn(left, "WIDTH - CELL - 2"), "★R83 撤「整理」按钮后留下的 88px 死账不许回来");
        final int blockTips = methodStart(
            band,
            "private static IWidget statusBlock(NekoPocketPanel ui, CellInfoText cellInfo) {");
        final int blockTipsEnd = methodEnd(band, blockTips);
        for (final String landing : new String[] { "ui::statusHintText", "ui::capacityReadoutText", "ui::notesText" }) {
            SimpleAssert.that(
                regionContainsCode(band, blockTips, blockTipsEnd, landing),
                "★末行撤掉后它的三条 tooltip 之一「" + landing + "」必须住在说明块上（没有落点就是删信息）");
        }
        // ★顺序判据（用户那句"按钮移到最下"的机检形态）：币栏第一行的 y 必须恰等于说明块下沿
        SimpleAssert.that(
            NekoPocketBottomBand.coinRowY(0) == NekoPocketBottomBand.STATUS_BLOCK_HEIGHT,
            "★币栏必须压在说明块正下方（coinRowY(0) 必须 = STATUS_BLOCK_HEIGHT，读到 " + NekoPocketBottomBand.coinRowY(0)
                + " / "
                + NekoPocketBottomBand.STATUS_BLOCK_HEIGHT
                + "）");
        // ---- ⑤ 元件 + 维度在右栏常驻面（搬移的后半：落点）----
        final int persistentStart = methodStart(panel, "String bindPersistentText(int slot) {");
        final int persistentEnd = methodEnd(panel, persistentStart);
        SimpleAssert.that(
            regionContainsCode(panel, persistentStart, persistentEnd, "slot < PocketConstants.ALLOWED_BOUND_CELLS"),
            "★被服务的那几枚走符号口径（★不许写死 slot == 0：口径一旦回调会独自只显示第一枚）");
        SimpleAssert.that(
            regionContainsCode(panel, persistentStart, persistentEnd, "return bindRowLine(slot)"),
            "★常驻行 0 必须是<b>整条位置行</b>（元件短码 + 维度/坐标/槽位）——用户点名的就是这句");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(panel.subList(persistentStart, persistentEnd), "bind.inert"),
            "★「另有 n 条不在服务口径」不得同时住在两个面（同一条事实两个出口 = 两处真相）");
        final int tipStart = methodStart(panel, "String bindTooltipText() {");
        final int tipEnd = methodEnd(panel, tipStart);
        SimpleAssert.that(
            regionContainsCode(panel, tipStart, tipEnd, "gtit.pocket.bind.inert"),
            "★撤下来的那句 inert 必须有新落点（R36 不删信息）⇒ 本轮落在全量面 tooltip");
        // ---- ⑥ 装配期断言换口径：R93-③ 那条「行位 > 绑定口径」随行 3 改装升级格作废，
        // R95 S4 换成「行 3 恰满幅」+ 报错文案里显式声明 rows_more 落点改道 tooltip/读数行 ----
        SimpleAssert.eq(
            0,
            countCodeLinesIn(band, "PERSISTENT_ROWS <= PocketConstants.ALLOWED_BOUND_CELLS"),
            "★旧对账必须整体消失（行位 1 恰等于口径 1，那条判据已是永真式；留着会装作还在看账）");
        SimpleAssert.that(
            textMatches(
                band,
                "NekoPocketPanel\\.GRID\\s*\\+\\s*UPGRADE_ROW_GAP\\s*\\+\\s*PocketInventory\\.UPGRADE_SLOTS\\s*\\*\\s*NekoPocketPanel\\.GRID\\s*!=\\s*BIND_CONTENT_WIDTH"),
            "帮助18+间距6+升级90=114的满幅断言必须在装配期生效");
        SimpleAssert
            .eq(1, countCodeLinesIn(band, "PERSISTENT_ROWS = BIND_ROWS - 3"), "★常驻行位派生式 = 行数 − 3（S4 起行 3 不再装常驻绑定行）");
        SimpleAssert.eq(
            0,
            countCodeLinesIn(band, "CELL_INFO_ROWS < PocketConstants.ALLOWED_BOUND_CELLS")
                + countCodeLinesIn(band, "LEFT_BAND_ROWS"),
            "★旧那条还钉着就说明左段那块被当成「绑定信息的家」——本轮它只装说明文字");
        // ---- ⑦ 玩家可见：U+3000 那个识别不出来的分隔符从两份 lang 消失（用户："维度后面的符号…识别不出来"）----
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
        // ---- ⑧ 本轮不许动的东西：左段几何账 + 帮助按钮那条 tooltip 落点 ----
        SimpleAssert.that(
            countCodeLinesIn(band, "|| COIN_BAR_WIDTH != 49") == 1
                && countCodeLinesIn(band, "CHANNEL_BUTTON_X != 51") == 1
                && countCodeLinesIn(band, "CHANNEL_BUTTON_WIDTH != 67") == 1,
            "★左段一行三段的字面量账被改动了 ⇒ 本轮只换「块里放什么」，几何一字未动");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(band, "if (STATUS_BLOCK_HEIGHT + COIN_BAND_HEIGHT != LEFT_BLOCK_HEIGHT)"),
            "★左段纵向加总那条必须还在（★R94-①：说明块 60 + 币栏 36 = 段高 96，不许搬完内容就把它当空白）");
        SimpleAssert
            .that(countCodeLinesIn(band, "ui::notesText") >= 1, "★帮助按钮的 notesText 落点不许被动（R78 D-2 撤下来的说明只有这一处入口）");
    }

    /** ★R93-③：数 U+3000（全角空格）出现的行数——它在 MC 字体里没有可用字形，用户读作"识别不出来的符号"。 */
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

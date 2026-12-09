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

public final class PocketEssencePhialTest {

    private PocketEssencePhialTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("inject_phial_stack_over_cap_fits_down_carrier_by_carrier", PocketEssencePhialTest::injectPhialStackFitsDownCarrierByCarrier);
        cases.put("extract_essence_branch_yields_phials", PocketEssencePhialTest::extractEssenceBranchYieldsPhials);
        cases.put("essence_out_rounds_down_to_whole_phials", PocketEssencePhialTest::essenceOutRoundsDownToWholePhials);
        cases.put("essence_channel_tier_one_point", PocketEssencePhialTest::essenceChannelTierOnePoint);
        cases.put("essence_batch_cap_256_fits_tray", PocketEssencePhialTest::essenceBatchCap256FitsTrayRoom);
        cases.put("essence_channel_download_lands_in_tray_not_inventory", PocketEssencePhialTest::essenceChannelDownloadLandsInTrayNotInventory);
        cases.put("essence_carries_tag_matches_phial_content_only_stocked_cells", PocketEssencePhialTest::essenceCarriesTagMatchesPhialContentOnlyStockedCells);
        cases.put("essence_intake_carrier_from_cursor_four_states", PocketEssencePhialTest::essenceIntakeCarrierFromCursorFourStates);
        cases.put("essence_legacy_crystal_is_read_only_but_still_soluble", PocketEssencePhialTest::essenceLegacyCrystalIsReadOnlyButStillSoluble);
        cases.put("native_absent_undeclared_no_channel_no_phial", PocketEssencePhialTest::nativeAbsentUndeclaredNoChannelNoPhial);
        cases.put("phial_fill_count_and_leftover_truth_table", PocketEssencePhialTest::phialFillCountAndLeftoverTruthTable);
        cases.put("essence_intake_phial_refunds_empty_carriers", PocketEssencePhialTest::essenceIntakePhialRefundsEmptyCarriers);
        cases.put("phial_self_materialization_revoked_pairwise", PocketEssencePhialTest::phialSelfMaterializationRevokedPairwise);
        cases.put("essence_out_shift_bit_is_carried", PocketEssencePhialTest::essenceOutShiftBitIsCarried);
        cases.put("essence_out_packed_arg_bounds_rejected", PocketEssencePhialTest::essenceOutPackedArgBoundsRejected);
        cases.put("phial_take_guard_floors", PocketEssencePhialTest::phialTakeGuardFloors);
        cases.put("intake_no_owner_still_rejects_empty_phial", PocketEssencePhialTest::intakeNoOwnerStillRejectsEmptyPhial);
        TestRunner.run(PocketEssencePhialTest.class, cases);
    }

    /**
     * ★R88（{@code PocketSlots#injectContainer} 的第 2 条实质修正）：<b>一叠满瓶超过单 tag 上限</b>
     * ⇒ 逐只<b>向下收口</b>，能吃几只吃几只，抽干的那一份退回玩家、余量留在格内。
     * <p>
     * 钉的是 R86 缺陷 2 的瓶皮回归：64 只 × 8 点 = 512 点 &gt; {@code ESSENCE_CAP_PER_TAG}(256)，
     * 若仍按"整叠全有全无"判，这一叠<b>永远</b>塞不进空盘（全空也只收 32 只）⇒ 症状还是
     * "放进去无事发生"。这里断言的是收口后的三个数：入账点数、退回只数、留在格里的只数。
     */
    private static void injectPhialStackFitsDownCarrierByCarrier() {
        final StubGate gate = new StubGate();
        final int perPhial = TaumDistillRules.PHIAL_CAPACITY;
        final ItemStack phials = stack(64);
        gate.putContainer(phials, TaumAspectAmounts.single("ignis", perPhial));
        // 真实现的容器内容挂在<b>栈</b>上（splitStack 复制 NBT）⇒ 桩件按身份查表查不到分裂出的那一段，
        // 显式打开"按单件内容兜底"这一档（只对本用例开，别处仍是身份表，见 StubGate 的说明）
        gate.splitContentFallback = TaumAspectAmounts.single("ignis", perPhial);
        final PocketEssenceStore store = new PocketEssenceStore();

        final PocketSlots.IntakeResult result = PocketSlots.injectContainer(phials, store, gate);
        final int fit = PocketConstants.ESSENCE_MAX_PHIALS_PER_TAG;
        SimpleAssert.eq(PocketSlots.Intake.DRAINED, result.kind, "★装得下 32 只就必须吃 32 只，而不是整叠判满");
        SimpleAssert.eq(fit * perPhial, result.points, "入账 = 实际吃下的只数 × 单瓶点数（= 盘的上限，不超一行）");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG, store.get("ignis"), "★恰好塞满单 tag 上限，一点不多");
        SimpleAssert.eq(1, gate.drainCalls, "向下收口只发生在预检，抽取仍只调一次");
        SimpleAssert.that(result.returnedCarrier != null && result.remainder != null, "部分抽干 ⇒ 两个收尾字段都得有值");
        SimpleAssert.eq(fit, result.returnedCarrier.stackSize, "★退回玩家的空壳只数 = 被抽干的只数");
        SimpleAssert.eq(64 - fit, result.remainder.stackSize, "★留在格内的余量只数 = 没被抽走的只数（不是 0、也不是整叠）");
        SimpleAssert.eq(64, result.returnedCarrier.stackSize + result.remainder.stackSize, "★两条收尾相加 = 进来的总只数（少一只就是吃件）");
    }

    /**
     * 源质支的物化换算：把"通道单位 ⇄ <b>瓶只数</b>"这条纯算术钉住。
     * <p>
     * ★<b>R88 重挂</b>（旧名 {@code extract_essence_branch_yields_crystal}，旧算式的 {@code unit}
     * 语义是"1 晶 = 多少单位"）：载体换成 TC 安瓿瓶后一条瓶 = {@code ESSENCE_OUT_UNIT_POINTS} 点，
     * 于是"零头不足一只容器"从"给得出晶"变成"<b>一只都不给</b>"（旧用例里那条
     * {@code carriersFromUnits(5, 1, 64) == 5} 的形状在本口径下必须是 0）。
     * 换算函数本身也已随 E1 改名（{@code crystalsFromUnits} → {@code carriersFromUnits}），
     * 旧名在 {@code PocketEssenceChannelOps} 里只剩一行转发的过渡别名 ⇒ 本用例重挂后
     * <b>那两个别名全仓零调用方</b>（删除属 Java 侧动作，见交付报告"代码侧待修"）。
     * <p>
     * 边界如实声明：AE2 第三方通道的 {@code getStackFromContainerItem}/{@code extractItems} 属实机项
     * （实验 E3：元件侧源质栈格式仍属该 mod 私有），本用例覆盖的是<b>换算</b>那一半。
     */
    private static void extractEssenceBranchYieldsPhials() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        SimpleAssert.eq(0, PocketEssenceChannelOps.carriersFromUnits(0L, unit, unit), "元件没有该 tag ⇒ 0 只瓶");
        SimpleAssert.eq(0, PocketEssenceChannelOps.carriersFromUnits(5L, 0L, unit), "单位换算未知(0) ⇒ 不猜，返回 0");
        SimpleAssert.eq(0, PocketEssenceChannelOps.carriersFromUnits(5L, unit, 0), "本轮不要 ⇒ 0");
        SimpleAssert.eq(
            0,
            PocketEssenceChannelOps.carriersFromUnits(5L, unit, unit),
            "★R88：5 单位不足一瓶 ⇒ 0 只（旧晶口径这里是 5；「零头不搬运」是瓶的固有代价）");
        SimpleAssert.eq(
            12,
            PocketEssenceChannelOps.carriersFromUnits(100L, unit, 64),
            "1 只瓶 = 8 单位时：100 单位只够 12 只，余 4 单位留在元件侧（向下取整 = 不销毁价值）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION,
            PocketEssenceChannelOps.carriersFromUnits(1_000L, unit, PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION),
            "★受一次动作上界自缚（瓶数上界由点数上界 ÷ 粒度派生，不是第二个字面量）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_MAX_PHIALS_PER_TAG,
            PocketConstants.ESSENCE_CAP_PER_TAG / unit,
            "★一格存满折算的只数（Shift 到底的读数）与派生常量同源");
        SimpleAssert.eq(96L, PocketEssenceChannelOps.unitsForCarriers(12, unit), "逆运算与取整口径一致");
        SimpleAssert.eq(0L, PocketEssenceChannelOps.unitsForCarriers(0, unit), "非正数一律 0");
        // 取整后再回乘，必须永远不超过可用量（这是"抽了放不下"的唯一防线）
        for (long available = 0; available < 200; available++) {
            for (long perCarrier = 1; perCarrier <= 8; perCarrier++) {
                final int carriers = PocketEssenceChannelOps.carriersFromUnits(available, perCarrier, 64);
                SimpleAssert.that(
                    PocketEssenceChannelOps.unitsForCarriers(carriers, perCarrier) <= available,
                    "换算不得超出元件可得量：available=" + available + " unit=" + perCarrier);
            }
        }

        // ★R88 起这一段只服务**物品通道**的落点纪律（ghost 格不是落点、装满必须回报 0）；
        // 源质支的落点已改到源质盘 ⇒ 那半边由
        // essence_channel_download_lands_in_tray_not_inventory 单独钉（本用例不再宣称它）。
        final PocketInventory inventory = PocketInventory.readFrom(null);
        final ItemStack carriers = stack(9);
        carriers.stackSize = 30;
        final int carrierId = Item.getIdFromItem(carriers.getItem());
        final PocketFilterConfig ghostZero = new PocketFilterConfig();
        ghostZero.add(0, item(0, carrierId, 0, ""));
        inventory.replaceFilters(ghostZero);
        SimpleAssert.that(inventory.isGhostItemSlot(0), "第 0 格已被就地转成配置格");
        SimpleAssert.eq(30, inventory.depositIntoStorage(carriers.copy()), "别的格仍是落点");
        SimpleAssert.eq(null, inventory.storageStack(0), "★配置格里一个产物都没落（R38 第 2 条'产物不能进自己'）");
        SimpleAssert.eq(30, inventory.storageStack(1).stackSize, "落到第一个非 ghost 空槽");
        SimpleAssert.that(!inventory.isGhostItemSlot(1), "第 1 格仍是真实格");

        final PocketInventory allGhost = PocketInventory.readFrom(null);
        final PocketFilterConfig everywhere = new PocketFilterConfig();
        for (int index = 0; index < PocketInventory.STORAGE_SLOTS; index++) {
            everywhere.add(index, item(index, 1, 0, ""));
        }
        allGhost.replaceFilters(everywhere);
        SimpleAssert
            .eq(0, allGhost.depositIntoStorage(carriers.copy()), "全栏都是配置格 ⇒ 回报 0 个都没放下（调用方据此发 TARGET_FULL 并回滚源侧）");
        // 一格真实容量换一条声明：128 是上限口径，转 N 格 ghost 就只剩 128−N 格能装东西（R38 第 3 条）
        final PocketInventory oneReal = PocketInventory.readFrom(null);
        final PocketFilterConfig allButOne = new PocketFilterConfig();
        for (int index = 1; index < PocketInventory.STORAGE_SLOTS; index++) {
            allButOne.add(index, item(index, 1, 0, ""));
        }
        oneReal.replaceFilters(allButOne);
        SimpleAssert
            .eq(64, oneReal.depositIntoStorage(stackOf(carrierId, 64 + 30)), "只剩 1 格真实容量 ⇒ 一次只收得下一堆（64），其余 30 个由调用方退回");
        SimpleAssert.eq(64, oneReal.storageStack(0).stackSize, "那一格收满 64");
    }

    // ================================================================== R87 批（B 切片）：源质 GUI 面修复
    //
    // carriesTag 晶族特判（R87-e）/ 声明 tag 保格（R87-f）/ 结晶点击入槽判定流四态（R87-d）。
    // 共同点：这三件事都在纯 JVM 可达的判定面上（晶识别走 StubGate.capacityOf、保格走谓词注入、
    // intake 走纯静态判定），实机面（点击派发、聊天播报、遮罩渲染）不在此声称已验证。

    /**
     * ★R88（重挂 R87-e 缺陷 4a 那条）：{@code carriesTag} 的唯一判据是<b>"本格 tag 真的出现在容器
     * 或蒸馏读数里"</b>——R87-e 那条"晶族（{@code capacityOf == CRYSTAL_CAPACITY}）恒真"特判已随
     * 载体改判作废（★C2 旧晶只读不产 ⇒ 无 NBT 的裸晶判不出归属，玩家要拖的是<b>装满该 tag 的瓶</b>）。
     * <p>
     * 四条断言各有归属：
     * <ul>
     * <li>满瓶 × 本格 tag ⇒ 收（NEI 里每种源质一条、条目自带 {@code add(tag,8)}）；</li>
     * <li>满瓶 × <b>另一种</b>有货格 ⇒ 拒（★旧恒真正好漏掉的那一维，现在是主判据）；</li>
     * <li>带 NBT 的旧晶 × 它自己那个 tag ⇒ 仍收（C2 的"识别留着"半边）；</li>
     * <li>无 NBT 裸晶 × 任意有货格 ⇒ 拒（★C2 的代价，须在 {@code essence.need_stock} 文案里说出来）。</li>
     * </ul>
     * 空格（{@code cellTag} 为 null/空串）的拒收原样保留（R86 裁定不放开）。
     */
    private static void essenceCarriesTagMatchesPhialContentOnlyStockedCells() {
        final ItemStack phial = stack(1);
        final ItemStack legacyCrystalWithNbt = stack(1);
        final ItemStack bareCrystal = stack(1);
        final ItemStack vessel = stack(1);
        final StubGate gate = new StubGate()
            // 满瓶：现役载体，容器读数里就是本格 tag（一瓶 PHIAL_CAPACITY 点）
            .putContainer(phial, TaumAspectAmounts.single("ignis", TaumDistillRules.PHIAL_CAPACITY))
            // 带 NBT 的旧晶（玩家存档里既存的那批）：读得到 add(tag,1) ⇒ 仍判得出
            .putCrystal(legacyCrystalWithNbt, TaumAspectAmounts.single("ignis", TaumDistillRules.CRYSTAL_CAPACITY))
            // 无 NBT 裸晶：NEI 物品面板给的就是这一种（内容恒空）
            .putCrystal(bareCrystal, TaumAspectAmounts.EMPTY)
            // 第三方罐：只有 aer
            .putContainer(vessel, TaumAspectAmounts.of(new String[] { "aer" }, new int[] { 7 }));
        // 前置：三个档位判据真的成立（否则本用例在钉一条假分支）
        SimpleAssert.eq(TaumDistillRules.PHIAL_CAPACITY, gate.capacityOf(phial), "前置：这一栈确实被判成瓶（现役载体）");
        SimpleAssert.eq(
            TaumDistillRules.CRYSTAL_CAPACITY,
            gate.capacityOf(bareCrystal),
            "前置：这一栈确实被判成晶族（★但 R88 起「族」本身不再构成放行理由）");
        // ① 瓶 × 本格 tag ⇒ 收
        SimpleAssert
            .that(NekoEssenceGhostCell.carriesTag(phial, "ignis", gate), "★满瓶 × 有货格（ignis）⇒ 收：判据来自瓶自己的 NBT，不看物品族");
        // ② 瓶 × 另一种有货格 ⇒ 拒（旧恒真漏掉的那一维）
        SimpleAssert.eq(
            Boolean.FALSE,
            NekoEssenceGhostCell.carriesTag(phial, "aer", gate),
            "★装了 ignis 的瓶声明不了 aer 格（R87-e 的恒真特判正是把这一维吃掉的元凶）");
        // ③ 带 NBT 的旧晶 ⇒ 仍按内容命中（C2 只读不产，但识别留着）
        SimpleAssert.that(
            NekoEssenceGhostCell.carriesTag(legacyCrystalWithNbt, "ignis", gate),
            "★C2：存量旧晶带着 NBT 时仍判得出 ⇒ 溶回盘那条路不吃件");
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(legacyCrystalWithNbt, "aer", gate), "★同一条判据也不给它放水");
        // ④ 无 NBT 裸晶 ⇒ 不再放行（★R88 作废 R87-e，代价已写进 essence.need_stock 文案）
        SimpleAssert.eq(
            Boolean.FALSE,
            NekoEssenceGhostCell.carriesTag(bareCrystal, "ignis", gate),
            "★无 NBT 裸晶 × 任意有货格 ⇒ 拒：晶族恒真特判已删（本条即那条删除的机检）");
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(bareCrystal, "aer", gate), "★同上，换一格也拒（不是「换个 tag 就漏进来」）");
        // 空格的拒收原样保留（R86 裁定不放开）
        SimpleAssert
            .eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(phial, null, gate), "★空格（cellTag null）仍拒：R86 裁定不放开");
        SimpleAssert.eq(Boolean.FALSE, NekoEssenceGhostCell.carriesTag(phial, "", gate), "★空格（cellTag 空串）仍拒");
        // 罐子仍按容器内容判（非晶非瓶路径零变化，负控）
        SimpleAssert.eq(
            Boolean.FALSE,
            NekoEssenceGhostCell.carriesTag(vessel, "ignis", gate),
            "★第三方罐仍按两条探针判：只有 aer 的罐子声明不了 ignis 格");
    }

    /**
     * ★R87-d（缺陷 1）／★R88 重挂：点击入槽的服务端判定流<b>四态</b>（游标桩件 + StubGate），
     * 各态的 lang 键一并对账（回执文案键与判定态不得错位）。
     * <p>
     * 与 R87 版的三处差异（都是载体改判的直接后果）：
     * <ul>
     * <li>门禁从"== 晶档"换成 {@code PocketEssenceIntake.isAcceptedCarrierCapacity}
     * （瓶 ∪ 旧晶，拒容量不明的第三方罐）⇒ 本用例把那条<b>真值表</b>也钉住，
     * 因为它是"游标上的东西会不会被销毁"的唯一执法点，GUI 预筛与点击入槽共读它；</li>
     * <li>态 4 的点数从"枚数 × 1"换成"只数 × {@code ESSENCE_OUT_UNIT_POINTS}"（★C2 之后
     * 旧晶仍按 ×1，两条载体共用同一条乘法）；</li>
     * <li>空瓶与无 NBT 裸晶同落态 2（{@code no_owner}）⇒ 这条键的文案必须能同时说两者，
     * lang 侧已按此改值。</li>
     * </ul>
     * ★仍然测不到的一半（实机项）：点击派发、面板粘性回执的实际渲染、游标清空后的客户端表现。
     */
    private static void essenceIntakeCarrierFromCursorFourStates() {
        // ---- 门禁真值表（四档各一判，负控防"恒真式放行"）----
        SimpleAssert
            .that(PocketEssenceIntake.isAcceptedCarrierCapacity(TaumDistillRules.PHIAL_CAPACITY), "★瓶（现役载体）必须过门禁");
        SimpleAssert.that(
            PocketEssenceIntake.isAcceptedCarrierCapacity(TaumDistillRules.CRYSTAL_CAPACITY),
            "★旧晶必须过门禁（C2 只读不产 ⇒ 识别面留着）");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isAcceptedCarrierCapacity(TaumDistillRules.CAPACITY_UNKNOWN),
            "★第三方罐（档位无证据）刻意不收：在游标上销毁它就是「把猜当真相」");
        SimpleAssert.eq(
            Boolean.FALSE,
            PocketEssenceIntake.isAcceptedCarrierCapacity(TaumDistillRules.CAPACITY_NOT_A_CONTAINER),
            "★非容器当然不收（负控：证明上面两条不是恒真读数）");
        // ---- 态 1：NOT_CRYSTAL（空游标 / 非容器 / 容量不明）----
        final PocketEssenceStore store = new PocketEssenceStore();
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.NOT_CRYSTAL,
            PocketEssenceIntake.intake(null, store, new StubGate()).outcome,
            "空游标 ⇒ 不是载体");
        final ItemStack plain = stack(4);
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.NOT_CRYSTAL,
            PocketEssenceIntake.intake(plain, store, new StubGate()).outcome,
            "非载体物品 ⇒ 不是载体");
        SimpleAssert.eq(0, store.totalPoints(), "态 1 分毫不动");
        // ---- 态 2：NO_OWNER（载体存在但内容空 = 无源质归属）----
        final StubGate emptyGate = new StubGate();
        final ItemStack blankPhial = stack(3);
        emptyGate.putContainer(blankPhial, TaumAspectAmounts.EMPTY);
        final PocketEssenceIntake.Result noOwner = PocketEssenceIntake.intake(blankPhial, store, emptyGate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.NO_OWNER, noOwner.outcome, "★空瓶（R88 起的新落点，旧形状只有裸晶）⇒ 没有归属");
        SimpleAssert.eq("gtit.pocket.essence.intake.no_owner", noOwner.langKey(), "态 2 回执键对账");
        SimpleAssert.eq(3, blankPhial.stackSize, "态 2 瓶分毫未动（本路径不替 TC 灌装）");
        final ItemStack bareCrystal = stack(1);
        emptyGate.putCrystal(bareCrystal, TaumAspectAmounts.EMPTY);
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.NO_OWNER,
            PocketEssenceIntake.intake(bareCrystal, store, emptyGate).outcome,
            "★无 NBT 裸晶仍落同一态（C2 的只读支认得它，但它也没东西可入账）");
        // ---- 态 3：NO_ROOM（全有全无失败，源质盘与载体都分毫未动）----
        final StubGate gate = new StubGate();
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        final ItemStack phials = stack(10);
        gate.putContainer(phials, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceStore full = new PocketEssenceStore();
        full.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 4);
        final PocketEssenceIntake.Result noRoom = PocketEssenceIntake.intake(phials, full, gate);
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.NO_ROOM,
            noRoom.outcome,
            "10 只 × " + unit + " 点 = 80 点 > 余 4 点 ⇒ 余量不足（★瓶口径下一叠就是比旧晶大一个量级，这一态更容易出现）");
        SimpleAssert.eq("gtit.pocket.essence.intake.no_room", noRoom.langKey(), "态 3 回执键对账");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG - 4, full.get("ignis"), "★态 3 源质盘分毫未动");
        SimpleAssert.eq(10, phials.stackSize, "★态 3 载体分毫未动（不截断消耗，R45c/FIX-6 同源纪律）");
        // ---- 态 4：ACCEPTED（整叠入账，tag = 载体自带；点数 = 单只点数 × 只数）----
        final ItemStack fewPhials = stack(3);
        gate.putContainer(fewPhials, TaumAspectAmounts.single("ignis", unit));
        // 退件抽干的是 {@code carriers.copy()}，而 StubGate 按<b>对象身份</>查表 ⇒ 必须显式打开共享内容
        // （真实现里副本与原栈共用同一份 AspectList，所以生产不走降级支；本行与 :5750 那条同法）
        gate.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final PocketEssenceIntake.Result ok = PocketEssenceIntake.intake(fewPhials, store, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, ok.outcome, "空盘整瓶装得下 ⇒ 入账");
        SimpleAssert.that(ok.accepted(), "accepted() 是调用方清游标的唯一判据");
        SimpleAssert.eq("ignis", ok.tag, "★目标 tag = 载体自带的 tag");
        SimpleAssert.eq(3 * unit, ok.points, "★点数 = 一只 " + unit + " 点 × 3 只（旧晶口径这里会算成 3 点）");
        SimpleAssert.eq(
            "gtit.pocket.essence.intake.ok.phial",
            ok.langKey(),
            "态 4 回执键对账（★R88 起该键只有一个 %d = 点数，tag 名不再上文案；★R91-o 按档分键后瓶档走 .ok.phial）");
        SimpleAssert.that(ok.refundsCarrier(), "★态 4 的正控前提：这条 ACCEPTED 退了壳 ⇒ 分键判据读到的是瓶档");
        SimpleAssert.eq(3 * unit, store.get("ignis"), "源质盘真的进了这些点数");
        // 失败三键（态 1）最后对账，凑齐四态
        SimpleAssert.eq(
            "gtit.pocket.essence.intake.not_crystal",
            PocketEssenceIntake.intake(plain, store, gate)
                .langKey(),
            "态 1 回执键对账");
        final ItemStack jar = stack(2);
        final StubGate jarGate = new StubGate();
        jarGate.putUnknownVessel(jar, TaumAspectAmounts.single("aer", 40));
        SimpleAssert.eq(
            PocketEssenceIntake.Outcome.NOT_CRYSTAL,
            PocketEssenceIntake.intake(jar, store, jarGate).outcome,
            "★第三方罐即使带着 40 点也走态 1（档位无证据 ⇒ 不在游标上销毁它；12 格那条路仍收它）");
    }

    // ================================================================== ★R88 批（E3 切片）：载体改判的三条自立判据
    //
    // 三条分别钉住：C1（整瓶向下取整 / 余数留盘）、C2（旧晶只读不产但仍能溶回盘）、
    // 以及"下传落点是源质盘而不是物品栏"。共同点：判定面全部纯 JVM 可达；
    // 实机项（TC 在场时瓶的真 NBT、AE2 通道倍率、GUI 取放手感）在 in-game-checklist 的 R88 节里逐条列出。

    /**
     * ★C1（取出量向下取整到整瓶，余数留盘）：把"一次动作实际出几只满瓶"这条算式钉死。
     * <p>
     * 三条立论：
     * <ol>
     * <li><b>向下</b>取整（{@code floorToPhialUnits} / {@code phialCountFor}）与<b>向上</b>取整
     * （{@code containerCountFor}，服务"这堆点要几只容器装"）是两回事，混用即净吞点数
     * ——E1 在 javadoc 里点了这个坑，这里给出可执行版本；</li>
     * <li>面板取出的三步（算整瓶 → {@code extract} 扣点 → 剩余额留盘）串起来跑一遍真实数字：
     * 20 点 ⇒ 2 只瓶（16 点）+ 盘里留 4 点；再点一次 ⇒ 凑不满一瓶 ⇒ 一分都不扣；</li>
     * <li>★两条上限必须是粒度的整数倍（{@code PocketConstants} 里那条 {@code static{}} 运行期断言的
     * 离线等价物，两处同源）：一旦不再整除，折算瓶数会静默少一瓶而 tooltip 与实机读数各说各话。</li>
     * </ol>
     * ★顺带把 E1 登记在常量注释里的那条<b>张力</b>钉成事实读数：★<b>R92-① 已收口</b>——ghost 组上限步进
     * 仍是 1 点（{@code FILTER_CAP_STEP_ESSENCE}），而<b>通道档</b>也改成 1 点 ⇒ 两者重新重合，停在非 8
     * 倍数（如 3）的那一档<b>搬得动了</b>。旧形状（R88～R91）"那一档一瓶也搬不动"在这里以<b>对照</b>形式
     * 保留：同一条点数走<b>瓶档</b>（取瓶路）仍然取整到 0，证明 R92-① 只收窄了执法面、没有改判 C1。
     */
    private static void essenceOutRoundsDownToWholePhials() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        SimpleAssert.eq(TaumDistillRules.PHIAL_CAPACITY, unit, "★取出粒度与瓶的真实容量同源（PocketConstants 只做转发，不留第二份 8）");
        // ---- ① 向下 vs 向上：两条取整的差就是"余数瓶 vs 整瓶" ----
        SimpleAssert.eq(16, TaumDistillRules.floorToPhialUnits(20), "20 点 ⇒ 16 点（2 只满瓶）");
        SimpleAssert.eq(2, TaumDistillRules.phialCountFor(20), "20 点 ⇒ 2 只瓶，余 4 点不凑");
        SimpleAssert
            .eq(3, TaumDistillRules.containerCountFor(20, unit), "★向上取整那条给 3 只（末瓶装余数）⇒ 与 phialCountFor 混用就是净吞/净多 4 点");
        SimpleAssert.eq(0, TaumDistillRules.floorToPhialUnits(7), "不足一瓶 ⇒ 0 点");
        SimpleAssert.eq(0, TaumDistillRules.phialCountFor(7), "不足一瓶 ⇒ 0 只（★不是「1 只半瓶」）");
        SimpleAssert.eq(8, TaumDistillRules.floorToPhialUnits(8), "恰好一瓶 ⇒ 整瓶");
        SimpleAssert.eq(unit * 3, TaumDistillRules.floorToPhialUnits(unit * 3 + 2), "任意 3 瓶 + 2 点零头 ⇒ 只给 3 瓶的量");
        SimpleAssert.eq(0, TaumDistillRules.floorToPhialUnits(0), "0 点 ⇒ 0（不是负数）");
        SimpleAssert.eq(0, TaumDistillRules.floorToPhialUnits(-5), "★外来负数 ⇒ 0（不得造出负取整量去污染扣点账）");
        SimpleAssert.eq(0, TaumDistillRules.phialCountFor(-5), "同上，瓶数一侧也夹住");
        // ---- ② 面板那三步：用真实数字串一遍 ----
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", 20);
        final int wanted = Math.min(store.get("ignis"), PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION);
        final int whole = TaumDistillRules.floorToPhialUnits(wanted);
        final int leftover = wanted - whole;
        SimpleAssert.eq(16, whole, "第一次左键：请求 20 → 实际取 16");
        SimpleAssert.eq(4, leftover, "★留盘 4 点（这条余数就是 partial_leftover 回执的第二个数）");
        final int moved = store.extract("ignis", whole);
        SimpleAssert.eq(16, moved, "扣点按整瓶量");
        SimpleAssert.eq(4, store.get("ignis"), "盘里剩 4 点 = 余数（★不是 0、也不是 20）");
        SimpleAssert.eq(2, moved / unit, "到手 2 只瓶");
        // 第二次点：只剩 4 点 ⇒ 一瓶都凑不满 ⇒ 什么都不动（走 not_enough_phial 而不是静默）
        final int secondWanted = TaumDistillRules
            .floorToPhialUnits(Math.min(store.get("ignis"), PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION));
        SimpleAssert.eq(0, secondWanted, "★凑不满一瓶 ⇒ 本轮零扣点（旧晶口径这里会扣 4 点、给 4 枚晶）");
        SimpleAssert.eq(0, store.extract("ignis", secondWanted), "extract 收到 0 ⇒ 一分不给，盘里仍是那 4 点");
        SimpleAssert.eq(4, store.get("ignis"), "余数留在原格（配 partial_leftover / not_enough_phial 文案）");
        // ---- ③ 上限必须整除粒度（PocketConstants 的 static{} 断言的离线等价物，两处同源）----
        SimpleAssert
            .eq(0, PocketConstants.ESSENCE_CAP_PER_TAG % unit, "★单 tag 上限不是整瓶 ⇒ 折算瓶数静默少一只（运行期 static{} 会抛，这里离线先红）");
        SimpleAssert
            .eq(0, PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION % unit, "★一次动作的点数上界不是整瓶 ⇒ 同上（运行期 static{} 的另一半）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_MAX_PHIALS_PER_TAG,
            PocketConstants.ESSENCE_CAP_PER_TAG / unit,
            "满格折算只数必须等于派生常量（tooltip 与回执读数用它，不是第二个字面量）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION,
            PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION / unit,
            "一次动作折算只数同上");
        SimpleAssert.that(
            PocketConstants.ESSENCE_MAX_PHIALS_PER_TAG <= 64,
            "★一格存满的只数必须仍在瓶的堆叠上限内（TC ItemEssence 单堆 64）⇒ 否则「满格 32 只并堆」这条实机判据先天不成立");
        // ---- ④ ★R92-① 收口 E1 那条张力：组上限停在非整瓶时那一档<b>不再零搬运</b>（瓶档留作对照）----
        final int offGridCap = 3;
        final int offGridWanted = PocketFilterConfig
            .resolveCap(new PocketFilterConfig.EssenceFilter(0, "essentia", "ignis", offGridCap), 0);
        SimpleAssert.eq(3, offGridWanted, "★resolveCap 未被换档污染：玩家停在 3 点就读到 3 点");
        SimpleAssert.eq(
            0,
            TaumDistillRules.floorToPhialUnits(offGridWanted),
            "对照：同一条点数在<b>瓶档</b>（取瓶路）仍取整到 0 ⇒ C1 对取瓶路原样有效，R92-① 没改判它");
        SimpleAssert.eq(
            3L,
            PocketEssenceChannelOps.channelUnitsForPoints(offGridWanted, unit),
            "★R92-①：同一档在<b>通道档</b>（1 单位/点的原生通道）搬得动 3 点 ⇒ 旧形状那条「零搬运」已收口");
        SimpleAssert.eq(
            unit * 2 + 1,
            PocketEssenceChannelOps
                .pointsFromUnits(PocketEssenceChannelOps.channelUnitsForPoints(unit * 2 + 1, unit), unit),
            "停在 17 点 ⇒ 通道档<b>往返无损</b>（旧瓶档这里只给 16 点、余 1 点顺延，正是用户报的「以 8 为单位」）");
    }

    /**
     * ★★<b>R92-①（D1）：源质通道档 = 1 点，与瓶物化档 = 8 点两档并立</b>。
     * <p>
     * 用户实机报的是「源质向元件上下传时以 8 为单位」——取证证死那个 8 住在<b>我们侧</b>
     * （{@code TaumDistillRules.PHIAL_CAPACITY → ESSENCE_OUT_UNIT_POINTS}，被两条搬运路各自
     * {@code floorToPhialUnits} 一次），AE2 原生通道本身支持 1 点。本片把<b>通道档</b>换成 1 点，
     * <b>取瓶路（面向玩家）仍是整瓶</b>（TC 的瓶没有半瓶语义，R88 C1 未被改判）。
     * <p>
     * 三条立论：
     * <ol>
     * <li><b>换算单源</b>：点数 ↔ 通道单位只有 {@code channelUnitsForPoints}/{@code pointsFromUnits}
     * 这一对，且两条搬运腿都只经它（源码半边成对：新形状在场 + 旧形状 {@code floorToPhialUnits} 从两腿消失）；</li>
     * <li><b>精确档往返无损</b>：倍率是瓶档整数倍时 {@code pointsFromUnits(channelUnitsForPoints(p)) == p}
     * ⇒ 1 点也搬得动、17 点不折成 16 点；</li>
     * <li><b>P1 降级档不静默</b>：倍率除不尽瓶档 ⇒ 整体退回<b>瓶档等式</b>（与改判前逐位一致，宁少不丢），
     * 并由 {@code channelTierExact} 给出可见的降级信号（INFO 在调用侧）。</li>
     * </ol>
     * ★可测边界：AE2 handler 在零依赖套件里拿不到（本类源质支 javadoc 早已写明），所以"上传 5 点真守恒"
     * 属<b>实机项</b>（检查表 §十六 首条）；这里钉的是算术与接线，不为此扩套件桩改主源。
     */
    private static void essenceChannelTierOnePoint() {
        final int phial = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        final int channel = PocketConstants.ESSENCE_CHANNEL_UNIT_POINTS;
        // ---- ① 两档并立：不是同一个数的两个名字 ----
        SimpleAssert.eq(8, phial, "瓶物化档 = TC 一只满瓶的点数（R88 C1，取瓶路）");
        SimpleAssert.eq(1, channel, "★通道档 = 1 点（R92-①，通道路）");
        SimpleAssert.that(phial != channel, "★两档必须真的不同值：写成同一个常量就是没换档（本条也是「改判没落地」的哨兵）");
        SimpleAssert.eq(0, phial % channel, "通道档必须整除瓶档 ⇒ 否则取瓶与通道会各自丢余数");
        // ---- ② 精确档：点数 ↔ 通道单位往返无损 ----
        SimpleAssert.eq(1L, PocketEssenceChannelOps.channelUnitsForPoints(1, 8L), "★1 点 ⇒ 1 个通道单位（用户要的最小档）");
        SimpleAssert.eq(5L, PocketEssenceChannelOps.channelUnitsForPoints(5, 8L), "5 点 ⇒ 5 单位（旧形状这里给 0）");
        SimpleAssert.eq(10L, PocketEssenceChannelOps.channelUnitsForPoints(5, 16L), "倍率 2 单位/点 ⇒ 5 点折 10 单位");
        SimpleAssert.eq(17L, PocketEssenceChannelOps.channelUnitsForPoints(17, 8L), "17 点原样 17 单位（旧瓶档折成 16）");
        SimpleAssert
            .eq(5, PocketEssenceChannelOps.pointsFromUnits(5L, 8L), "逆运算：5 单位读回 5 点（1 瓶 = 8 点 = 8 单位 ⇒ 逐点一一对应）");
        SimpleAssert.eq(17, PocketEssenceChannelOps.pointsFromUnits(17L, 8L), "逆运算：17 单位读回 17 点");
        SimpleAssert.eq(0L, PocketEssenceChannelOps.channelUnitsForPoints(0, 8L), "0 点 ⇒ 0（不是负数）");
        SimpleAssert.eq(0L, PocketEssenceChannelOps.channelUnitsForPoints(-5, 8L), "★外来负数 ⇒ 0（不得造出负量去污染扣点账）");
        SimpleAssert.eq(0, PocketEssenceChannelOps.pointsFromUnits(-1L, 8L), "负单位 ⇒ 0");
        SimpleAssert.eq(0L, PocketEssenceChannelOps.channelUnitsForPoints(8, 0L), "倍率未知(0) ⇒ 不猜，返回 0");
        SimpleAssert.eq(0, PocketEssenceChannelOps.pointsFromUnits(8L, 0L), "同上，逆运算一侧也夹住");
        for (int points = 0; points <= 300; points++) {
            for (final long rate : new long[] { 8L, 16L, 80L }) {
                final long units = PocketEssenceChannelOps.channelUnitsForPoints(points, rate);
                SimpleAssert.eq(
                    (long) points,
                    (long) PocketEssenceChannelOps.pointsFromUnits(units, rate),
                    "★精确档往返必须无损（points=" + points + " rate=" + rate + "）⇒ 有损就是净吞点数");
                SimpleAssert.eq((long) points * (rate / 8L), units, "正向 = 点数 × 每点单位数（rate=" + rate + "）");
            }
        }
        // ---- ③ P1 降级档：退回瓶档等式，与改判前逐位一致（宁少不丢）----
        final long odd = 250L; // 一只满瓶折 250 单位：250 % 8 = 2 ⇒ 除不尽
        SimpleAssert.that(!PocketEssenceChannelOps.channelTierExact(odd), "★降级信号必须报得出来（否则 INFO 永不可达 = 假绿）");
        SimpleAssert.that(PocketEssenceChannelOps.channelTierExact(odd * 4L), "正控：4 瓶 = 1000 单位是瓶档整数倍 ⇒ 精确档");
        SimpleAssert.that(!PocketEssenceChannelOps.channelTierExact(0L), "倍率 0 ⇒ 不算精确档（探针没读数就没有判据）");
        SimpleAssert.that(!PocketEssenceChannelOps.channelTierExact(-8L), "负倍率 ⇒ 同上，不猜");
        for (int points = 0; points <= 300; points++) {
            SimpleAssert.eq(
                TaumDistillRules.floorToPhialUnits(points),
                PocketEssenceChannelOps
                    .pointsFromUnits(PocketEssenceChannelOps.channelUnitsForPoints(points, odd), odd),
                "★降级档必须等于改判前的瓶档读数（points=" + points + "）⇒ 换档不得让老通道多搬或少搬");
        }
        SimpleAssert
            .eq(2L * odd, PocketEssenceChannelOps.channelUnitsForPoints(20, odd), "20 点 ⇒ 2 只瓶 × 250 单位（余 4 点留原侧）");
        SimpleAssert.eq(16, PocketEssenceChannelOps.pointsFromUnits(2L * odd + 249L, odd), "零头不足一瓶 ⇒ 读回 16 点（不四舍五入）");
        // ---- ④ 接线半边：两条搬运腿都只经这一对，旧形状消失（★撤形状成对）----
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (essenceOps == null) {
            System.out.println("[NOTE] 读不到 PocketEssenceChannelOps.java ⇒「通道档单源」的接线半边【未验】（★不是通过；上面的算术半边照验）");
            return;
        }
        final int defCount = countCodeLinesIn(essenceOps, "static long channelUnitsForPoints(");
        SimpleAssert.eq(1, defCount, "★换算口定义恰 1（两处真相就是 R92-① 要消灭的东西）");
        final int injectStart = methodStart(essenceOps, "static PocketChannelOps.Outcome injectEssenceSource(");
        final int injectEnd = methodStart(essenceOps, "private static void refundUnits(");
        final int extractStart = methodStart(essenceOps, "Outcome extractEssence(");
        final int extractEnd = methodStart(essenceOps, "private static int pointsOf(");
        SimpleAssert.that(injectStart >= 0 && injectEnd > injectStart, "定位 injectEssenceSource");
        SimpleAssert.that(extractStart >= 0 && extractEnd > extractStart, "定位 extractEssence");
        for (final String leg : new String[] { "inject", "extract" }) {
            final int from = "inject".equals(leg) ? injectStart : extractStart;
            final int to = "inject".equals(leg) ? injectEnd : extractEnd;
            SimpleAssert
                .that(regionContainsCode(essenceOps, from, to, "channelUnitsForPoints("), "★" + leg + " 腿必须走通道档唯一换算口");
            SimpleAssert.that(
                regionContainsCode(essenceOps, from, to, "pointsFromUnits("),
                "★" + leg + " 腿的点数读数取自逆运算（拿原始请求点数记账就是净吞点数）");
            SimpleAssert.that(
                !regionContainsCode(essenceOps, from, to, "floorToPhialUnits("),
                "★" + leg + " 腿的旧形状「按整瓶取整」必须消失（本条与上一条成对：撤了要给落点）");
        }
        // 回补腿同样换档（守恒类事件：精确档无损 ⇒ 那条 INFO 只在降级档可达）
        final int refundStart = injectEnd;
        final int refundEnd = methodStart(essenceOps, "Outcome extractEssence(");
        SimpleAssert.that(
            regionContainsCode(essenceOps, refundStart, refundEnd, "channelUnitsForPoints("),
            "★回补腿也走同一换算口（第二处「一次回补多少」就是分叉）");
    }

    /**
     * ★★<b>R92-②（D2）：声明档天花板抬到 256 之后，一批 256 点必须<b>逐点</b>落得进源质盘</b>。
     * <p>
     * 这条用例钉的是 <b>S1 → S2 的顺序闸</b>：R84 当年否决"天花板跟着每格上限走"的理由是
     * "抽取支按瓶取整 ⇒ 256 点折算不成整数 ⇒ 净吞点数"。R92-① 把通道档换成 1 点、落点预检换成一次
     * {@code roomFor} 之后，该前提消失 ⇒ 本用例把"消失"钉成读数（若有人把 S1 撤了却留着 256，本条立刻红）。
     * ★判据全部走现成 API（{@code roomFor}/{@code canAcceptAll}/{@code putAll}），不新造算式。
     */
    private static void essenceBatchCap256FitsTrayRoom() {
        final int ceiling = PocketConstants.FILTER_CAP_CEILING_ESSENCE;
        SimpleAssert.eq(256, ceiling, "★R92-②：本用例的边界值就是这条天花板（字面锚）");
        // ---- ① 盘内已有存量 ⇒ 一轮收口到余量，且收口值整份放得下（零净吞）----
        final PocketEssenceStore store = new PocketEssenceStore();
        store.add("ignis", 200);
        SimpleAssert.eq(56, store.roomFor("ignis"), "落点余量单源读数：256 − 200");
        final int wanted = Math.min(ceiling, store.roomFor("ignis"));
        SimpleAssert.eq(56, wanted, "★一次收口：按点夹到余量（旧形状是逐瓶回退 ⇒ 只搬 48 点、留 8 点零头）");
        SimpleAssert.that(store.canAcceptAll(singletonPoints("ignis", wanted)), "收口后的候选必须整份放得下（与全有全无判据同源）");
        SimpleAssert.eq(wanted, store.putAll(singletonPoints("ignis", wanted)), "入账 = 收口值 ⇒ 零净吞");
        SimpleAssert.eq(256, store.get("ignis"), "盘到顶");
        SimpleAssert.eq(0, store.roomFor("ignis"), "到顶后余量 0 ⇒ 下一拍走 TARGET_FULL 早退，一克都不从元件抽");
        // ---- ② 未登记 tag 从 0 起算 ⇒ 一整批 256 点一次进得去 ----
        final PocketEssenceStore fresh = new PocketEssenceStore();
        SimpleAssert.eq(256, fresh.roomFor("terra"), "空格余量 = 每格上限");
        final int freshWanted = Math.min(ceiling, fresh.roomFor("terra"));
        SimpleAssert.eq(
            256L,
            PocketEssenceChannelOps.channelUnitsForPoints(freshWanted, 8L),
            "★256 点 ⇒ 256 通道单位（逐点，不按瓶取整）⇒ R84 的否决前提已消除");
        SimpleAssert.eq(256, fresh.putAll(singletonPoints("terra", freshWanted)), "一批 256 点整份入账");
        // ---- ③ 非整瓶的零头也必须落得下（R92-① 之后 3 点就是一批 3 点）----
        final PocketEssenceStore odd = new PocketEssenceStore();
        odd.add("aer", 253);
        SimpleAssert.eq(3, Math.min(ceiling, odd.roomFor("aer")), "★余 3 点 ⇒ 搬 3 点（旧瓶档这里收口到 0）");
        SimpleAssert.eq(3, odd.putAll(singletonPoints("aer", 3)), "3 点整份入账，不凑半瓶");
        // ---- ④ 取瓶动作上界未被连带抬走（两义不同常量，★R92-② 的另一半）----
        SimpleAssert.eq(
            64,
            PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION,
            "★一次<b>取瓶</b>动作仍是 64 点 = 8 只满瓶：声明档抬到 256 不得顺手把掏瓶量也抬走");
        SimpleAssert.eq(8, PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION, "瓶数账未被本号牵动（派生式仍成立）");
        // ---- ⑤ 角标换成 3 位数的像素账（离线能证的那一半；真实字形压不压线仍属实机项）----
        final String badge = PocketGhostRequest.capReadout(PocketConstants.FILTER_CAP_CEILING_ESSENCE);
        SimpleAssert.eq("256", badge, "★读数不缩写（低于千位走原样）⇒ 玩家看到的就是 256 而不是 0.3K");
        final float badgeWidth = PocketGhostRequest.capReadoutWidth(badge);
        SimpleAssert.eq(9, (int) badgeWidth, "估宽 = 3 字符 × 最宽字形 6px × scale 0.5（保守估宽，不直读 fontRenderer）");
        SimpleAssert.eq(6, (int) PocketGhostRequest.capReadoutX(16, badgeWidth), "右对齐落点 = 16 − 内缩 1 − 9");
        SimpleAssert.that(
            badgeWidth + PocketGhostRequest.CAP_READOUT_MARGIN * 2 <= 16f,
            "★16px 格内净空必须容得下 3 位数 ⇒ 容不下就是数字被裁一半（旧档 2 位数天然过，这条才是本号的增量风险）");
        SimpleAssert.that(
            PocketGhostRequest.capReadoutX(16, badgeWidth) >= PocketGhostRequest.CAP_READOUT_MARGIN,
            "不越过左边界（越过 = 与左上角的 L 读数同一列）");
    }

    /**
     * ★C2（旧晶只读不产）：识别面留着、生产面撤掉。两半边都机检。
     * <ul>
     * <li><b>读得到</b>：存量旧晶放进 12 格 ⇒ 走 {@code CONSUMED} 支、整叠换点数（1 点/枚）；
     * 点击入槽同样收它 ⇒ 不吃件；</li>
     * <li><b>产不出</b>：pocket 两个源码目录里 {@code newCrystalStack(} 的<b>代码位</b>命中必须为 0
     * （定义住在 {@code crossmod/taum}，不在扫描面），并配一条正控 {@code newFilledContainer(} ≥ 1
     * ⇒ 证明扫描面真的在跑、0 不是空转读数。</li>
     * </ul>
     */
    private static void essenceLegacyCrystalIsReadOnlyButStillSoluble() {
        // ---- 半边 A：读得到（12 格 / 游标两条路）----
        final StubGate gate = new StubGate();
        final ItemStack legacy = stack(9);
        gate.putCrystal(legacy, TaumAspectAmounts.single("ignis", TaumDistillRules.CRYSTAL_CAPACITY));
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketSlots.IntakeResult injected = PocketSlots.injectContainer(legacy, store, gate);
        SimpleAssert.that(injected.consumed(), "★旧晶仍走整叠消耗支（不退空壳，R86 缺陷 2 的理由没变）");
        SimpleAssert.eq(9, injected.points, "9 枚 × 1 点/枚 = 9 点（C2 只改生产，不改计点）");
        SimpleAssert.eq(9, store.get("ignis"), "旧晶的源质溶进了盘 ⇒ 玩家不吃件");
        SimpleAssert.eq(0, gate.drainCalls, "★晶一支都不碰 drainContainer（生产实现对它恒返 EMPTY）");
        final ItemStack onCursor = stack(4);
        gate.putCrystal(onCursor, TaumAspectAmounts.single("aer", TaumDistillRules.CRYSTAL_CAPACITY));
        final PocketEssenceIntake.Result intake = PocketEssenceIntake.intake(onCursor, store, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, intake.outcome, "★游标上的旧晶仍可点击入槽（C2 的「仍能溶回」半边）");
        SimpleAssert.eq(4, intake.points, "同样按 ×1 计点");
        // ---- 半边 B：产不出（源码机检 + 同面正控）----
        final int crystalFactories = countPocketSourceLinesMatching("newCrystalStack\\(", true);
        if (crystalFactories < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒「pocket 域不再产晶」的源码半边未验（★不是通过；上面的读回半边照验）");
        } else {
            SimpleAssert.eq(0, crystalFactories, "★C2：pocket 两个源码目录的代码位不得再调用 newCrystalStack（定义在 crossmod/taum，不在扫描面）");
            final int phialFactories = countPocketSourceLinesMatching("newFilledContainer\\(", true);
            SimpleAssert.that(
                phialFactories >= 1,
                "★同一条扫描面的正控：瓶的唯一出件口必须命得中（读到 " + phialFactories + "；为 0 说明扫描器空转，上面那条 0 不算干净）");
        }
    }

    /**
     * ★用户裁定第 2 条（下传即溶回源质盘）：落点是 {@code PocketEssenceStore}，不再进物品栏。
     * <p>
     * 两半边：
     * <ul>
     * <li><b>算式半边（纯 JVM）</b>：把 {@code extractEssence} 入账腿用的同三个原语按站点顺序组一次
     * （向下收口的 {@code canAcceptAll} → {@code putAll} → 读回 {@code get}/{@code tagAtCell}），
     * 证"点数进的是盘"并且<b>塞不下时一只都不抽</b>（预检在抽取之前）；</li>
     * <li><b>接线半边（源码机检）</b>：{@code extractEssence} 方法体内必须真有 {@code store.putAll(}
     * 与 {@code markDirty()}，且 {@code depositItem} / {@code depositIntoStorage} 的代码位命中为 0
     * ——旧实现正是那两句，留着它们就是"下传落物品槽"这条实机缺陷的形状本身。</li>
     * </ul>
     * ★不覆盖：AE2 handler 的 SIMULATE/MODULATE 返回量、真瓶的 NBT 内容（TC 缺席）⇒ 属实机项。
     */
    private static void essenceChannelDownloadLandsInTrayNotInventory() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        // ---- ① 算式半边：预检 → 入账 → 读回 ----
        final Map<String, Integer> want = new LinkedHashMap<>();
        want.put("ignis", 4 * unit);
        final PocketEssenceStore open = new PocketEssenceStore();
        SimpleAssert.that(open.canAcceptAll(want), "空盘整只 4 瓶都塞得下");
        SimpleAssert.eq(4 * unit, open.putAll(want), "★入账 = 请求点数（落点是盘，不是任何 ItemStack）");
        SimpleAssert.eq(4 * unit, open.get("ignis"), "读回同一份点数（这条即 pointsOf → putAll 之后的账面）");
        SimpleAssert.eq(1, open.assignedCellCount(), "★入账只在 72 格盘里占了一格 ⇒ 全程没有产生任何 ItemStack（旧形状是往物品栏塞一叠晶）");
        SimpleAssert.eq("ignis", open.tagAtCell(open.cellOf("ignis")), "归属表那一行就是本格（下传后可被左键取出的前提）");
        SimpleAssert.eq(-1, open.cellOf("aer"), "★没进过盘的 tag 不占格（不落物品栏，也不凭空多一格归属）");
        // 塞不下 ⇒ 一只都不抽（向下收口由 fit 循环完成，这里钉它必须停在 0 而不是截断一半）
        final PocketEssenceStore tight = new PocketEssenceStore();
        tight.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - (unit - 1));
        int fit = 4;
        while (fit > 0 && !tight.canAcceptAll(singletonPoints("ignis", fit * unit))) {
            fit--;
        }
        SimpleAssert.eq(0, fit, "★余 " + (unit - 1) + " 点连一只瓶都放不下 ⇒ 收口到 0 只（不是「抽 1 只再退回」）");
        SimpleAssert
            .eq(PocketConstants.ESSENCE_CAP_PER_TAG - (unit - 1), tight.get("ignis"), "预检失败时盘分毫未动（R29 全有全无的落点侧）");
        // ---- ② 接线半边：extractEssence 方法体（源码机检）----
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (essenceOps == null) {
            System.out.println("[NOTE] 找不到仓库根或读不到 PocketEssenceChannelOps.java ⇒「下传落点」的接线半边【未验】（★不是通过；上面的算式半边照验）");
            return;
        }
        final int extractStart = methodStart(essenceOps, "Outcome extractEssence(");
        SimpleAssert.that(extractStart >= 0, "★extractEssence 必须还能按签名定位（改名/合并即红，不是判据放水）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, essenceOps.size(), "store.putAll("),
            "★下传腿必须真的把点数写进源质盘（只写在注释里 = 没有落点）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, essenceOps.size(), ".markDirty()"),
            "★入账后必须打脏，否则这一笔只活在内存里、关屏即丢（R53c 的一次读一次写）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, extractStart, essenceOps.size(), "depositItem("),
            "★旧形状必须消失：下传不得再 depositItem 进物品栏（用户报的那条缺陷本体）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, extractStart, essenceOps.size(), "depositIntoStorage("),
            "★同上，也不得改走中栏落点");
        // 负控：证明上面这套区间扫描不是恒真/恒假读数
        SimpleAssert.that(
            !regionContainsCode(essenceOps, extractStart, essenceOps.size(), "putAllButThisTokenDoesNotExist("),
            "★负控：区间扫描对不存在的片段必须报 false");
        // ★★R92-① 改写本条（原断言是"下传腿必须走 floorToPhialUnits"，随 D1 改判换档；<b>改写不删除</b>）：
        // 判据的形状没变（下传腿必须走<b>唯一</b>的换算口，自己写 / 8 * 8 就是第二处真相），变的只是那个
        // 唯一口的名字与粒度。两条成对：新形状在场 + 旧形状从下传腿消失。
        final int extractBodyEnd = methodStart(essenceOps, "private static int pointsOf(");
        SimpleAssert.that(extractBodyEnd > extractStart, "★定位 extractEssence 方法体末（pointsOf 签名）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, extractStart, extractBodyEnd, "channelUnitsForPoints("),
            "★R92-①：下传腿必须走通道档的唯一换算口（自己写 / 8 * 8 或再 floor 一次就是第二处真相）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, extractStart, extractBodyEnd, "floorToPhialUnits("),
            "★R92-① 撤形状成对：旧形状「下传也按整瓶取整」必须已从下传腿消失（改判前这条是正断言，见本用例改写史）");
    }

    /**
     * ★E2-7：<b>原生缺席 + 未声明</b> ⇒ {@code Outcome(NO_CHANNEL,0)} + {@code report.essenceNoChannel>0}
     * + {@code failures()>0} + 回执映射到既有键 {@code gtit.pocket.receipt.no_channel}；且（源码级）
     * 上传路径<b>零瓶物化</b>——路由门前置在 handler 解析之前，方法体不造瓶、不进物品栏/中栏，
     * {@code newFilledPhial}（R90 已删的出件函数）全文件零命中。
     */
    private static void nativeAbsentUndeclaredNoChannelNoPhial() {
        // 生产判据半边：直接可驱动的探针入参形态 + 内建排除的源码机检（类型单例不可触达，见节注释②③）
        SimpleAssert.eq(null, EssenceNativeChannels.nativeProbe(null, "aer"), "空类型 ⇒ 探针恒 null");
        SimpleAssert.eq(null, EssenceNativeChannels.nativeProbe(null, null), "空 tag ⇒ 同样恒 null");
        assertNativeProbeExclusionPinned();
        // Runner 行为半边（桩件镜像路由门；未种子 ⇒ 第三方席位也缺席）
        final StubOps ops = new StubOps();
        ops.essenceNativeRouting = true;
        ops.fillSource(
            PocketConstants.FILTER_SLOT_UNSET,
            PocketFilterConfig.essenceKey("", "aer"),
            64,
            PocketChannelOps.SourceKind.ESSENCE);
        final PocketChannelRunner.Report report = PocketChannelRunner
            .runInjectBatch(bindingsOf(CELL_A), ops, Integer.MAX_VALUE, null);
        SimpleAssert.eq(0, report.transferred, "一件都没动");
        // ★R97 S2：item/fluid 两席位「无源可投不占对」不被服务（旧计数 3 = 三席位各试一次）；
        // 只有 essentia 席位占对并按路由门拒收一次。「连 essentia 席位都没有」的整族拒收面呈
        // 由 inject_no_essence_seat_still_surfaces_no_channel 用例单钉。
        SimpleAssert.eq(1, report.pairsServed, "只有 essentia 席位占对（item/fluid 无源质来源可投）");
        SimpleAssert.eq(1, report.essenceNoChannel, "★该席位按「无源质原生通道」拒收计数");
        SimpleAssert.eq(1, report.noChannel, "同计数进 noChannel");
        SimpleAssert.that(report.failures() > 0, "★进 failures()（面板「全失败退款」口径读得到，不再被吞成 nothing_to_do）");
        SimpleAssert.eq(
            "gtit.pocket.receipt.no_channel",
            NekoPocketPanel.receiptOfReport(report),
            "★回执映射到既有 no_channel 键（非静默拒收）");
        // Outcome 形状（桩件镜像路由门的直接读数）
        final PocketChannelOps.SourceSlot source = ops.snapshotSources()
            .get(0);
        final PocketChannelOps.Outcome viaItem = ops.inject(source, CELL_A, "item");
        SimpleAssert.eq(PocketReceipt.NO_CHANNEL, viaItem.receipt, "Outcome.receipt = NO_CHANNEL（内建席位走真判据）");
        SimpleAssert.eq(0, viaItem.moved, "Outcome.moved = 0");
        final PocketChannelOps.Outcome viaThirdParty = ops.inject(source, CELL_A, NATIVE_TEST_TYPE_ID);
        SimpleAssert.eq(PocketReceipt.NO_CHANNEL, viaThirdParty.receipt, "第三方席位未种子 ⇒ 同样 NO_CHANNEL（缺席列）");
        SimpleAssert.eq(0, viaThirdParty.moved, "0 点成交");
        // 源码级：上传路径零瓶物化
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (essenceOps == null) {
            System.out.println("[NOTE] 找不到仓库根或读不到 PocketEssenceChannelOps.java ⇒「上传零瓶物化」的源码半边【未验】（★不是通过；上面的行为半边照验）");
            return;
        }
        final int injectStart = methodStart(essenceOps, "static PocketChannelOps.Outcome injectEssenceSource(");
        final int injectEnd = methodStart(essenceOps, "private static void refundUnits(");
        SimpleAssert.that(injectStart >= 0 && injectEnd > injectStart, "★必须能按签名定位 injectEssenceSource（改名/合并即红）");
        SimpleAssert.that(regionContainsCode(essenceOps, injectStart, injectEnd, "nativeProbe("), "路由门在场（单源判据）");
        SimpleAssert.that(
            regionContainsCode(essenceOps, injectStart, injectEnd, ".reserveOutgoingEssence("),
            "上传先经 runtime 预留；扣点与凭据先于外部回调持久化");
        SimpleAssert.that(
            firstCodeLineWith(essenceOps, injectStart, injectEnd, ".reserveOutgoingEssence(")
                < firstCodeLineWith(essenceOps, injectStart, injectEnd, ".injectItems("),
            "源质预留必须早于目标注入，不能以再次注入补偿源扣减失败");
        final int gateAt = firstCodeLineWith(essenceOps, injectStart, injectEnd, "nativeProbe(");
        final int handlerAt = firstCodeLineWith(essenceOps, injectStart, injectEnd, "handlerOfCached(");
        SimpleAssert.that(gateAt >= 0 && handlerAt > gateAt, "★路由门前置在 handler 解析之前（不是原生通道就没有「能不能收」可问）");
        SimpleAssert.that(
            !regionContainsCode(essenceOps, injectStart, injectEnd, "newFilledContainer("),
            "★上传方法体不造瓶（探针构造已单源下沉且只读）");
        SimpleAssert.that(!regionContainsCode(essenceOps, injectStart, injectEnd, "depositItem("), "★不物化进物品栏");
        SimpleAssert.that(!regionContainsCode(essenceOps, injectStart, injectEnd, "depositIntoStorage("), "★也不走中栏落点");
        SimpleAssert.eq(0, countCodeLinesIn(essenceOps, "newFilledPhial"), "★newFilledPhial 全文件零命中（R90 已删的出件函数不得还魂）");
        SimpleAssert.eq(0, countCodeLinesIn(essenceOps, "AEItemStack"), "★源质支零 AEItemStack 特判（物品通道兜底已彻底删除）");
    }

    // ================================================================== ★R91-B（S2）瓶往返改判（R91-④）
    //
    // 四条分别钉住：① 取出侧算式单源（phialsToFill / leftoverOnFloor 的真值表，含「空游标 ⇒ 零产出」那条
    // 通则的正身）；② 入槽退件按档分派（瓶退等量空壳、空壳确实是可再装的空瓶形态）；③ 晶档仍不退壳
    // （防串改：R86 对晶继续成立）+ 退件只数守恒与单堆上限截断；④「自造瓶口消失 + 新落点在场」源码机检对。
    // 判定面全部纯 JVM 可达（StubGate 注入）；面板私有执行体不可构造 ⇒ 按既有 E1-4 的降级形状钉
    // 「等价组合 + 源码机检」两半（真瓶的 NBT/meta 翻转、游标推送那半程、装不进背包的回滚手感＝实机项）。

    /**
     * ★R91-④ 取出侧唯一的量值算式：{@code PocketEssenceIntake#phialsToFill} 与 {@code leftoverOnFloor}。
     * <p>
     * ★本仓通则「javadoc 声称某状态下不产出 X ⇒ 必须有用例钉住该状态下内容为空」在这里的正身：
     * <b>游标上没有空瓶 ⇒ 一支都不产</b>（0 只与负数两档都钉）。旧形状（R90 D1 的 {@code newPhialStack}）
     * 在这一档会凭空造出一叠满瓶；今天那条路径在生产侧已不存在（机检对见
     * {@link #phialSelfMaterializationRevokedPairwise()}）。
     */
    private static void phialFillCountAndLeftoverTruthTable() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        SimpleAssert.eq(TaumDistillRules.PHIAL_CAPACITY, unit, "前置：取出粒度与瓶容量同源（不是第二份 8）");
        // ---- ① 空游标 ⇒ 零产出（★R91-④ 的正身：拿瓶子去装，不是点一下长瓶子）----
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(0, 200, false), "★0 只空瓶 ⇒ 0 支（旧形状这里凭空造一叠满瓶）");
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(0, 200, true), "★0 只空瓶 + Shift ⇒ 仍 0 支（「整份」不等于「造瓶」）");
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(-3, 200, true), "★负数只数 ⇒ 0（外来入参不得反向产出）");
        // ---- ② 有瓶 ⇒ C1 向下取整 + 余数留盘 ----
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(1, 7, false), "手里有瓶但该格只有 7 点 ⇒ 0 支（凑不满一瓶一支都不给）");
        SimpleAssert.eq(1, PocketEssenceIntake.phialsToFill(1, 8, false), "恰好一瓶 ⇒ 1 支");
        SimpleAssert.eq(1, PocketEssenceIntake.phialsToFill(1, 20, false), "★游标只有 1 只 ⇒ 只灌 1 支（消耗 1 只空瓶）");
        // ★★<b>R91-e 翻案</b>（原两行按 S2 的"一次点把整叠灌满"写法）：左键 = <b>消耗 1 只空瓶、装 1 只</b>，
        // shift 才走"既有单动作上限"。手持 3 只 + 20 点 ⇒ 过去 2 支，现在 <b>1</b> 支（余 12 点留盘）。
        SimpleAssert.eq(1, PocketEssenceIntake.phialsToFill(3, 20, false), "★R91-e：3 只瓶 + 20 点 + 非 Shift ⇒ 只 1 支");
        SimpleAssert
            .eq(1, PocketEssenceIntake.phialsToFill(16, 200, false), "★R91-e：一叠 16 只 + 200 点 + 非 Shift ⇒ 仍 1 支");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION,
            PocketEssenceIntake.phialsToFill(64, 200, true),
            "★R91-e：Shift = <b>既有单动作上限</b> ESSENCE_OUT_MAX_POINTS_PER_ACTION（= 8 只，派生常量不留字面量）");
        SimpleAssert.eq(2, PocketEssenceIntake.phialsToFill(2, 200, true), "★Shift 也被游标瓶数夹住 ⇒ 2 支（多出来的点留在盘里）");
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(4, 0, true), "该格 0 点 ⇒ 0 支（声明保格的现役空态）");
        SimpleAssert.eq(0, PocketEssenceIntake.phialsToFill(4, -8, false), "★负存量 ⇒ 0 支（不造负扣点）");
        // ---- ③ 留盘余数读数与取整算式同源（partial_leftover 回执的那第二个数）----
        // ★★<b>R91-e 翻案</b>：留盘余数是"本次<b>请求量</b>里没成瓶的那一截"，而请求量本身按 shift 二分
        // （左键 = 1 只 = 8 点 ⇒ 20 点里请求的 8 点整瓶、留 0；剩下 12 点根本没进本次请求，也就无所谓"余数"）。
        SimpleAssert.eq(0, PocketEssenceIntake.leftoverOnFloor(20, false), "★R91-e：左键请求 8 点（整瓶）⇒ 本档留 0");
        SimpleAssert.eq(0, PocketEssenceIntake.leftoverOnFloor(8, false), "整瓶 ⇒ 留 0");
        SimpleAssert.eq(7, PocketEssenceIntake.leftoverOnFloor(7, false), "不足一瓶 ⇒ 全部留盘（not_enough_phial 的读数）");
        SimpleAssert.eq(3, PocketEssenceIntake.leftoverOnFloor(59, true), "★Shift 请求 min(59,64)=59 点 ⇒ 59−56=3 点留盘");
        SimpleAssert
            .eq(0, PocketEssenceIntake.leftoverOnFloor(203, true), "★Shift 顶到 64 上界（整瓶）⇒ 本档留 0（余下的 139 点根本没进本次请求）");
        SimpleAssert.eq(0, PocketEssenceIntake.leftoverOnFloor(200, false), "非 Shift 请求 64 点（整瓶）⇒ 本档不报余数");
        SimpleAssert.eq(0, PocketEssenceIntake.leftoverOnFloor(0, true), "0 点 ⇒ 0（不是负数）");
        SimpleAssert.eq(0, PocketEssenceIntake.leftoverOnFloor(-5, false), "★负数入参 ⇒ 0（污染不了回执）");
        // ---- ④ 两条读数的成对不变式：灌出去的点 + 留下的点 == 请求量 ----
        for (int stock = 0; stock <= 200; stock += 7) {
            for (boolean shift : new boolean[] { false, true }) {
                for (int carried = 0; carried <= 40; carried += 8) {
                    final int bottles = PocketEssenceIntake.phialsToFill(carried, stock, shift);
                    SimpleAssert.that(bottles <= carried, "只数不得超过手里的空瓶（凭空造瓶的算术前提）：" + bottles + '/' + carried);
                    SimpleAssert.that(
                        bottles * unit <= PocketEssenceIntake.leftoverOnFloor(stock, shift) + stock,
                        "★扣点 + 留盘 == 该格存量的一侧：不得出现「扣得比盘里多」");
                    SimpleAssert.that(
                        bottles * unit <= stock,
                        "★扣点恒 ≤ 存量（" + bottles + " 支 × " + unit + " 点 vs stock=" + stock + "）");
                }
            }
        }
    }

    /**
     * ★R91-④ 入槽（满瓶 → 盘）<b>退回空瓶</b>：数量守恒 + 退件形态 + 三条失败/非瓶档不退。
     * <p>
     * ★桩件说明：退件抽干的是<b>游标那一叠的副本</b>（游标本体不许就地改，见 {@code Result#refund} 的
     * javadoc），而 {@link StubGate} 按<b>对象身份</b>查表 ⇒ 必须显式打开 {@code splitContentFallback}
     * 那一档（生产侧 TC 的 {@code AspectList} 挂在栈 NBT 上、{@code copy()} 天然带着同一份内容，
     * 这条 R88 早就写在桩件注释里）。不开这一档就退不出壳 —— 那正是"少退一只 = 吞玻璃"的读数。
     */
    private static void essenceIntakePhialRefundsEmptyCarriers() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        final StubGate gate = new StubGate();
        gate.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack phials = stack(3);
        gate.putContainer(phials, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketEssenceIntake.Result accepted = PocketEssenceIntake.intake(phials, store, gate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.ACCEPTED, accepted.outcome, "前置：满瓶一叠照常入账");
        SimpleAssert.eq(3 * unit, accepted.points, "点数 = 单只 8 点 × 3 只（★退件不改计点）");
        SimpleAssert.that(accepted.refundsCarrier(), "★R91-④：瓶档必须退件（旧形状这里整叠销毁玻璃）");
        SimpleAssert.eq(3, accepted.refund.stackSize, "★退件只数 == 被溶掉的只数（少一只 = 吞玻璃，多一只 = 凭空造瓶）");
        SimpleAssert.that(
            PocketEssenceIntake.isEmptyPhialCarrier(accepted.refund, gate),
            "★退回那叠确实是「空瓶」形态（与取出白名单同一条判据 ⇒ 玩家能立刻再拿去装）");
        SimpleAssert.eq(3, phials.stackSize, "★游标本体不被就地改（结算必须由调用方走 setCursorItem）");
        SimpleAssert.eq(3 * unit, store.get("ignis"), "源质进了盘");
        SimpleAssert.that(gate.drainCalls >= 1, "瓶档走抽干（退壳的前提）");
        // ---- 非成功态与"非瓶档"一律不退（★成对：0 不是"谁都退"读出来的）----
        final StubGate tight = new StubGate();
        tight.splitContentFallback = TaumAspectAmounts.single("ignis", unit);
        final ItemStack tooMany = stack(10);
        tight.putContainer(tooMany, TaumAspectAmounts.single("ignis", unit));
        final PocketEssenceStore nearlyFull = new PocketEssenceStore();
        nearlyFull.add("ignis", PocketConstants.ESSENCE_CAP_PER_TAG - 4);
        final PocketEssenceIntake.Result noRoom = PocketEssenceIntake.intake(tooMany, nearlyFull, tight);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.NO_ROOM, noRoom.outcome, "全有全无：塞不下 ⇒ 一格都不动");
        SimpleAssert.eq(Boolean.FALSE, noRoom.refundsCarrier(), "★NO_ROOM 不退壳（什么都没溶，退壳就是造瓶）");
        SimpleAssert.eq(10, tooMany.stackSize, "★失败态载体分毫未动");
        SimpleAssert.eq(0, tight.drainCalls, "★失败态连抽干都不问（R29 预检在抽取之前）");
        SimpleAssert.eq(PocketConstants.ESSENCE_CAP_PER_TAG - 4, nearlyFull.get("ignis"), "盘分毫未动");
        final StubGate jarGate = new StubGate();
        jarGate.splitContentFallback = TaumAspectAmounts.single("aer", 40);
        final ItemStack jar = stack(2);
        jarGate.putUnknownVessel(jar, TaumAspectAmounts.single("aer", 40));
        final PocketEssenceIntake.Result rejectedJar = PocketEssenceIntake
            .intake(jar, new PocketEssenceStore(), jarGate);
        SimpleAssert.eq(PocketEssenceIntake.Outcome.NOT_CRYSTAL, rejectedJar.outcome, "★第三方罐仍走态 1（档位无证据 ⇒ 不在游标上销毁它）");
        SimpleAssert.eq(Boolean.FALSE, rejectedJar.refundsCarrier(), "★非瓶档不退件（分派表只认瓶）");
        SimpleAssert.eq(0, jarGate.drainCalls, "★非瓶档不碰抽干");
    }

    /**
     * ★R91-④ 的<b>成对门禁</b>（撤了没给落点＝删信息也要红）：旧自造瓶口在 {@code src/main/java}
     * 的代码位命中<b>归零</b>，且新落点（灌装 helper / 退件落点 / 转发口）逐条在场。
     * <p>
     * ★判据一律<b>剥注释</b>（撤销说明留在 javadoc 里是刻意的，不能让"提到旧名字"算成调用），
     * 且每个 0 读数都配一条同扫描面的正控 ⇒ 0 不是扫描器空转。
     */
    private static void phialSelfMaterializationRevokedPairwise() {
        // ---- 先证明扫描面活着（读不到仓库根 ⇒ 整段按【未验】处理，不是通过）----
        final int fillSites = countMainJavaCodeLinesMatching("addEssentia\\s*\\(");
        if (fillSites < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒「瓶往返改判」的源码半边【未验】（★不是通过）");
            return;
        }
        // ---- 半边 A：旧形状消失（全仓代码位）----
        SimpleAssert.eq(0, countMainJavaCodeLinesMatching("newPhialStack\\s*\\("), "★newPhialStack 调用位 = 0（定义也已删）");
        SimpleAssert.eq(0, countMainJavaCodeLinesMatching("handPhialsToCursor\\s*\\("), "空游标自造瓶支 = 0");
        SimpleAssert.eq(0, countMainJavaCodeLinesMatching("depositPhialsToPlayer\\s*\\("), "Shift 自造瓶支 = 0");
        SimpleAssert.eq(0, countMainJavaCodeLinesMatching("private\\s+static\\s+ItemStack\\s+newPhialStack"), "定义 = 0");
        // ---- 半边 B：同一条扫描面的正控（证明上面那四个 0 不是空转）----
        SimpleAssert.that(fillSites >= 1, "★正控：灌装 helper 的调用面必须命得中（读到 0 就说明扫描面错了，上面那四个 0 不算干净）");
        SimpleAssert.that(
            countMainJavaCodeLinesMatching("newFilledContainer\\s*\\(") >= 1,
            "★正控：通道侧的出件口仍在（R91-④ 撤的是面板取出，不是容器 helper 本身）");
        // ---- 半边 C：新落点逐条在场 ----
        final java.util.List<String> handler = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        if (handler == null) {
            System.out.println("[NOTE] 读不到 NekoPocketServerHandler.java ⇒「退件落点 / 转发口」的源码半边【未验】（★不是通过）");
            return;
        }
        final int outStart = methodStart(handler, "void performEssenceOut(int packedArg) {");
        SimpleAssert.that(outStart >= 0, "★ACTION_ESSENCE_OUT 的入口必须还在（改派不是删口：删了玩家左键就是纯静默）");
        final int outEnd = methodEnd(handler, outStart);
        SimpleAssert
            .that(regionContainsCode(handler, outStart, outEnd, "performEssenceOutToPhial("), "★取出改派到单点（两条动作码共读一处出瓶口）");
        SimpleAssert
            .eq(0, countRegionCode(handler, outStart, outEnd, "markDirty()"), "★转发体内不再有第二处库存写入（SC5 的落点随之搬到单点里）");
        SimpleAssert.eq(0, countRegionCode(handler, outStart, outEnd, "recordEssenceDelta"), "★同上：扣点记账也只能在单点里发生一次");
        final int intakeStart = methodStart(handler, "void performEssenceIntake(int clickedCell) {");
        final int intakeEnd = methodEnd(handler, intakeStart);
        SimpleAssert.that(intakeStart >= 0 && intakeEnd > intakeStart, "★入槽执行体必须还能按签名定位");
        SimpleAssert.that(
            regionContainsCode(handler, intakeStart, intakeEnd, "refundsCarrier()"),
            "★退件落点：面板按 Result 的比特分派（不在面板里数瓶子档位）");
        SimpleAssert.that(
            regionContainsCode(handler, intakeStart, intakeEnd, "view.setCursor("),
            "★退件走 syncManager 那条唯一正解（裸写 inventory 永不到客户端 = R88 凭空复制）");
        SimpleAssert.that(
            regionContainsCode(handler, intakeStart, intakeEnd, "markDirty()"),
            "★新增的库存写入（退回空瓶）显式标脏 —— SC5 那条铁律的落点");
        SimpleAssert.eq(
            0,
            countRegionCode(handler, intakeStart, intakeEnd, "newPhialStack("),
            "★入槽侧也不许留自造瓶口（退的是玩家自己的玻璃，不是新造的）");
        // ---- 半边 D：分派表只住 PocketIntakeOps 一份（★面板不得再判一遍档位）----
        SimpleAssert.eq(
            1,
            countMainJavaCodeLinesMatching("public\\s+static\\s+boolean\\s+refundsEmptyCarrier"),
            "退件分派表定义恰 1 处");
        SimpleAssert.eq(
            1,
            countMainJavaCodeLinesMatching("refundsEmptyCarrier\\s*\\(\\s*gate\\.capacityOf"),
            "★唯一消费点在 PocketIntakeOps 体内（读 gate 的档位，不读物品类）");
        SimpleAssert.eq(0, countCodeLinesIn(handler, "refundsEmptyCarrier("), "★面板/handler 侧不问档位 ⇒ 分派表没有被抄第二份");
    }

    /**
     * ★★R91-e（裁 S2 交回的第一处）：取出动作的 <b>shift 位真的传到了</b>。
     * <p>
     * S2 的取出单点<b>早已</b>按 {@code packedArg} 自己解析 shift（两条动作码共用同一个单点），
     * 缺的只是面板把 {@code Interactable.hasShiftDown()} 折进 arg ⇒ 补上之前<b>批量支永不可达</b>。
     * 因此本用例要钉三件，缺一件就是"看着接了、其实没通"：
     * ① 编码空间的算术正确（★位的值必须恰好落在"第一个非格号"上 ⇒ 与格号不冲突、可无损还原）；
     * ② 那一位<b>两端都被消费</b>（客户端折进去、服务端解出来，★中间不得被别处再算一遍）；
     * ③ 解出来的 shift 真会<b>改变产出</b>（★否则传一位没人读的"接线"是纯装饰）。
     */
    private static void essenceOutShiftBitIsCarried() {
        final int flag = PocketConstants.ESSENCE_OUT_SHIFT_FLAG;
        final int grid = PocketConstants.ESSENCE_DISPLAY_GRID;
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        // ---- ① 编码空间：位 = 第一个非格号，与格号不冲突且可无损还原 ----
        SimpleAssert.eq(grid, flag, "★shift 位的值恰好 = 显示格数（唯一能让 packed 不歧义的取值）");
        for (int cell = 0; cell < grid; cell++) {
            final int packedNoShift = cell;
            final int packedShift = cell + flag;
            final boolean shiftNo = packedNoShift >= flag;
            final boolean shiftYes = packedShift >= flag;
            SimpleAssert.eq(Boolean.FALSE, Boolean.valueOf(shiftNo), "无 shift 的 packed 必须解成 false（格 " + cell + "）");
            SimpleAssert.eq(Boolean.TRUE, Boolean.valueOf(shiftYes), "带 shift 的 packed 必须解成 true（格 " + cell + "）");
            SimpleAssert.eq(cell, shiftYes ? packedShift - flag : packedShift, "★格号无损还原（格 " + cell + "）");
            SimpleAssert.that(PocketFilterConfig.isAllowedSlotIndex(Kind.ESSENCE, cell), "前置：格号在白名单内（" + cell + "）");
            SimpleAssert.that(
                packedShift < 2 * flag,
                "★最大 packed（" + packedShift + "）不得越出第二枚位（上界 " + (2 * flag) + "）⇒ 再加位要重新裁定");
        }
        SimpleAssert.that(flag + (grid - 1) < 2 * flag, "★最大 packed = " + (flag + grid - 1) + " 仍在「一位」内（再加位要重新裁定）");
        // ---- ② ★那一位真的改变产出（"没人读的位"当场变红）----
        SimpleAssert.eq(1, PocketEssenceIntake.phialsToFill(3, 3 * unit, false), "★左键 = 消耗 1 只、装 1 只（3 只瓶 + 24 点 ⇒ 1）");
        SimpleAssert.eq(3, PocketEssenceIntake.phialsToFill(3, 3 * unit, true), "★shift = 装到既有单动作上限（3 只瓶 + 24 点 ⇒ 3）");
        SimpleAssert.that(
            PocketEssenceIntake.phialsToFill(8, 8 * unit, false) != PocketEssenceIntake.phialsToFill(8, 8 * unit, true),
            "★★同一格输入按 shift 二分必须给出不同结果（读到相等 ⇒ 那一位没人读，接线是装饰）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_OUT_UNIT_POINTS,
            PocketEssenceIntake.phialsToFill(8, 8 * unit, false) * unit,
            "★左键支的扣点恰一只瓶（账本 R91-④ 字面「消耗 1 只空瓶」）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION,
            PocketEssenceIntake.phialsToFill(64, 8 * PocketConstants.ESSENCE_OUT_MAX_PHIALS_PER_ACTION * unit, true),
            "★shift 支顶到既有的单动作上界（★派生常量，不留字面量、不新增第二套算式）");
        // ---- ③ 接线半边：客户端折位、服务端解位，★中间不得有第二处算式 ----
        final java.util.List<String> panel = guiPocketSource("NekoPocketPanel.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒「shift 位折进 arg」的半边【未验】（★不是通过）");
            return;
        }
        // ★R92-④：分流口签名多带 {@code declared}（放开已声明格的入槽向）⇒ shift 的读取点随之内移
        final int dispatch = methodStart(panel, "boolean dispatchEssenceCellPress(int cell, boolean declared) {");
        SimpleAssert.that(dispatch >= 0, "★分流口必须还能按签名定位（★它现在是【唯一】的取出请求入口）");
        final int dispatchEnd = methodEnd(panel, dispatch);
        SimpleAssert.that(
            regionContainsCode(panel, dispatch, dispatchEnd, "Interactable.hasShiftDown()"),
            "★★分流口必须读 shift（S2 丢的就是这一位 ⇒ 丢了就是批量支永不可达）");
        SimpleAssert.that(
            regionContainsCode(panel, dispatch, dispatchEnd, "requestEssenceOutToPhial(cell, shift)"),
            "★读到的 shift 必须原样交给请求口（★不得在客户端预判成别的东西）");
        SimpleAssert
            .eq(0, countRegionCode(panel, dispatch, dispatchEnd, "phialsToFill("), "★客户端【不算】只数（R18/R19：真值只在服务端一处）");
        final int request = methodStart(panel, "boolean requestEssenceOutToPhial(int cell, boolean shift) {");
        SimpleAssert.that(request >= 0, "★请求口必须是【格号 + shift】两参形状（★丢弃 shift 的那个重载已删除）");
        final int requestEnd = methodEnd(panel, request);
        SimpleAssert.that(
            regionContainsCode(panel, request, requestEnd, "ACTION_ESSENCE_OUT_TO_PHIAL"),
            "★仍走取出那条动作码（★不开第二条通道）");
        SimpleAssert.that(
            regionContainsCode(panel, request, requestEnd, "PocketConstants.ESSENCE_OUT_SHIFT_FLAG"),
            "★位在这一行折进 arg");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panel, "boolean requestEssenceOutToPhial("),
            "★★只剩一形（S2 那个丢弃 shift 的重载必须整体删除，不留注释尸；留着 = 有人迟早点到它）");
        final java.util.List<String> handler = guiPocketSource("NekoPocketServerHandler.java");
        final int perform = methodStart(handler, "void performEssenceOutToPhial(int packedArg) {");
        SimpleAssert.that(perform >= 0, "★取出单点必须还能按签名定位");
        final int performEnd = methodEnd(handler, perform);
        SimpleAssert.that(
            regionContainsCode(handler, perform, performEnd, "packedArg >= PocketConstants.ESSENCE_OUT_SHIFT_FLAG"),
            "★服务端把那一位解回来（★两端各算一次迁移 = 两处真相）");
        SimpleAssert.that(
            regionContainsCode(handler, perform, performEnd, "packedArg - PocketConstants.ESSENCE_OUT_SHIFT_FLAG"),
            "★格号无损还原");
        SimpleAssert.that(
            regionContainsCode(handler, perform, performEnd, "phialsToFill(carried.stackSize, stock, shift)"),
            "★解出的 shift 真的进了算式（★否则②那三条改变产出的断言只是纯函数的自证）");
        // ---- ④ 成对负控：另一条动作码（ACTION_ESSENCE_OUT）转发到同一点，★不各留一份算式 ----
        SimpleAssert.that(
            textMatches(panel, "performEssenceOutToPhial\\(\\s*arg\\s*\\)"),
            "★旧动作码原样转发到同一个单点（两条码共读一处出瓶口 = S2 立的形状，本轮补的是那一位）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(handler, "final int bottles = PocketEssenceIntake.phialsToFill("),
            "★取出只数在整份面板里恰一处（第二处 = 面板抄了第二份取整算式）");
    }

    /**
     * ★<b>R91-j（S5 落码）：shift 位与格号共用同一枚 int 通道 —— 接受形状，但钉两条</b>：
     * ① <b>位移区间不重叠</b>：非 shift 段 {@code [0, FLAG)} 与 shift 段 {@code [FLAG, 2×FLAG)}
     * 互斥且拼满编码域 ⇒ 编码 (格号, shift) ↔ packed 是双射（日后加第二枚标志位必须先重新裁定）；
     * ② <b>越界 arg 拒绝而非截断</b>：负数、{@code ≥ 2×FLAG} 这类编码域外值一旦解出的格号越出
     * {@code [0, GHOST_ESSENCE_SLOT_LIMIT)} ⇒ 服务端单点整条拒（不扣点、不动游标、不标脏），
     * ★绝不取模 / 钳位回一个"看着合法"的格号（把"越界"读成"玩家点了那一格"= R70 防伪同族）。
     * Panel 纯 JVM 构造不出 ⇒ ②走"编码算术 + 源码接线"两半成对（与 R91-B/R91-C 段同形）。
     */
    private static void essenceOutPackedArgBoundsRejected() {
        final int flag = PocketConstants.ESSENCE_OUT_SHIFT_FLAG;
        final int grid = PocketConstants.GHOST_ESSENCE_SLOT_LIMIT;
        // ---- ① 区间不重叠 ⇔ 位值恰 = 格数（双射的两半）----
        SimpleAssert.eq(grid, flag, "★FLAG = 格数上界 ⇒ packed = cell + shift×FLAG 在 [0, 2×FLAG) 上是双射");
        for (int packed = 0; packed < 2 * flag; packed++) {
            final boolean shift = packed >= flag;
            final int cell = shift ? packed - flag : packed;
            SimpleAssert.that(cell >= 0 && cell < grid, "编码域内每个 packed 都解回合法格（" + packed + " ⇒ " + cell + "）");
            SimpleAssert.eq(packed, cell + (shift ? flag : 0), "★反向重编码逐点还原（互不重叠的操作性证明）");
        }
        // 编码域外 ⇒ 解出的格号必然越界（这条推论就是"拒绝而非截断"能靠一个区间判断做完的理由）
        final int outside = 2 * flag;
        SimpleAssert.eq(Boolean.FALSE, Boolean.valueOf(outside - flag < grid), "★packed = 2×FLAG ⇒ 格号越界（无截断则必然落进拒绝支）");
        // ---- ② 服务端单点的显式拒绝（源码半边 + 成对负控"没有截断"）----
        final java.util.List<String> panel = guiPocketSource("NekoPocketServerHandler.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒「越界 arg 显式拒绝」的半边【未验】（★不是通过）");
            return;
        }
        final int perform = methodStart(panel, "void performEssenceOutToPhial(int packedArg) {");
        SimpleAssert.that(perform >= 0, "★取出单点必须还能按签名定位");
        final int performEnd = methodEnd(panel, perform);
        SimpleAssert.that(regionContainsCode(panel, perform, performEnd, "packedArg < 0"), "★负数 arg 显式拒绝（R91-j②）");
        SimpleAssert.that(
            regionContainsCode(panel, perform, performEnd, "cell >= PocketConstants.GHOST_ESSENCE_SLOT_LIMIT"),
            "★解出的格号按【白名单上界】拒绝（★不是拿显示格数写死第二枚数）");
        SimpleAssert.that(regionContainsCode(panel, perform, performEnd, "return;"), "拒绝支真早退（只 log 不写）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, perform, performEnd, "packedArg %"),
            "★体内无「packedArg % …」——越界不得被取模截断回合法格（截断 = 把伪造读成点击）");
        SimpleAssert.that(
            textMatches(guiPocketSource("NekoPocketPanel.java"), "ACTION_ARG_BASE = 1024"),
            "★前置：动作通道是 code×1024 + arg 的打包式样（下面那条「装得下」判据的真基数）");
        SimpleAssert.that(
            2 * flag - 1 < 1024,
            "★最大 packed（" + (2 * flag - 1)
                + "）远小于 arg 基数 ⇒ 一个 int 同时装「哪一格」与「要不要多取」成立；"
                + "再加第二枚标志位 ⇒ 2×域会顶穿基数，必须先重新裁定编码（R91-j①的防线）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, perform, performEnd, "Math.min(")
                + countRegionCode(panel, perform, performEnd, "Math.max("),
            "★体内无钳位回合法域的 Math.min/max（本单点的既有 Math.min 只在 phialsToFill 里，★不在这里）");
        // 行序成对：守卫早退必须排在游标读取与任何库存写入之前（拒绝 = 分毫不动）
        final int guard = firstCodeLineWith(panel, perform, performEnd, "packedArg < 0");
        final int cursor = firstCodeLineWith(panel, perform, performEnd, "view.cursor()");
        SimpleAssert.that(guard >= 0 && cursor >= 0 && guard < cursor, "★拒绝排在读游标/扣点之前（越界一笔都不碰）");
    }

    /**
     * ★R90 E3（D1）「格→瓶取出」的整瓶守卫：stock ∈ {7, 8, 20} ⇒ 拒 / 动 / 动且余 12。
     * <p>
     * ★断言降级说明（任务包允许的那一档，与 {@code drainMarksDirty} 同形）：取出执行体
     * {@code NekoPocketPanel#performEssenceOutToPhial} 是面板私有方法、Panel 在纯 JVM 不可构造
     * （私有构造器 + MUI2 宿主）⇒ 行为半边在 {@code PocketEssenceStore} 层按生产序列组合断言
     * （{@code floorToPhialUnits(stock) >= 1} 守卫 → {@code extract(tag, ESSENCE_OUT_UNIT_POINTS)}
     * 恰取一瓶，与空游标取出支同一条整瓶判据单源），源码半边机检守卫与扣点量真的住在方法体内；
     * 面板级驱动属实机项。
     */
    private static void phialTakeGuardFloors() {
        final int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        SimpleAssert.eq(TaumDistillRules.PHIAL_CAPACITY, unit, "一瓶 = PHIAL_CAPACITY 点（格→瓶取出与空游标支共用同一条粒度）");
        // ---- stock = 7：floor 门 = 拒 ----
        final PocketEssenceStore seven = new PocketEssenceStore();
        seven.add("ignis", 7);
        SimpleAssert.eq(0, TaumDistillRules.floorToPhialUnits(seven.get("ignis")), "7 点 ⇒ 整瓶量 0");
        SimpleAssert
            .that(TaumDistillRules.floorToPhialUnits(seven.get("ignis")) < 1, "★守卫挡下：凑不满一瓶 ⇒ 一瓶都不产、一分都不扣（余数 = 全部存量留盘）");
        SimpleAssert.eq(7, seven.get("ignis"), "7 点分毫未动");
        // ---- stock = 8：floor 门 = 动 ----
        final PocketEssenceStore eight = new PocketEssenceStore();
        eight.add("ignis", 8);
        SimpleAssert.that(TaumDistillRules.floorToPhialUnits(eight.get("ignis")) >= 1, "恰好一瓶 ⇒ 守卫放行");
        SimpleAssert.eq(8, eight.extract("ignis", unit), "一次点击恰扣一瓶（8 点）");
        SimpleAssert.eq(0, eight.get("ignis"), "盘清到 0");
        // ---- stock = 20：动且余 12（整瓶判据同源，但一次只取一瓶）----
        final PocketEssenceStore twenty = new PocketEssenceStore();
        twenty.add("ignis", 20);
        SimpleAssert.that(TaumDistillRules.floorToPhialUnits(twenty.get("ignis")) >= 1, "20 点（2 瓶 + 4 点零头）⇒ 守卫放行");
        SimpleAssert.eq(8, twenty.extract("ignis", unit), "★一次点击仍只扣一瓶（8 点），不是空游标支的一次 16 点");
        SimpleAssert.eq(12, twenty.get("ignis"), "★余 12 点留盘（20 − 8；再点两次后余 4 点进 not_enough_phial）");
        SimpleAssert.eq(0, TaumDistillRules.floorToPhialUnits(4), "余 4 点时下一次点击会被同一守卫挡下（口径闭环）");

        // ---- 源码半边：守卫与扣点量住在 performEssenceOutToPhial 方法体内（★R91-④ 改判后的形状）----
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel.java ⇒ 「格→瓶取出守卫」的源码半边【未验】（★不是通过）");
            return;
        }
        final int takeStart = methodStart(panel, "void performEssenceOutToPhial(int packedArg) {");
        SimpleAssert.that(takeStart >= 0, "★必须还能按签名定位取出单点（改名/挪动即红；★R91-④ 起它是包私有且吃 packedArg）");
        final int takeEnd = methodEnd(panel, takeStart);
        SimpleAssert.that(
            regionContainsCode(panel, takeStart, takeEnd, "isEmptyPhialCarrier("),
            "权威复验：空瓶白名单在服务端方法体内复验（客户端分流不可信）");
        SimpleAssert.that(
            regionContainsCode(panel, takeStart, takeEnd, ".tagAtCell(cell)"),
            "tag 由格位归属表反查（R18/R19：不吃客户端送来的 tag）");
        SimpleAssert.that(
            regionContainsCode(panel, takeStart, takeEnd, "PocketEssenceIntake.phialsToFill("),
            "★C1 的取整与「一次几只」改走 PocketEssenceIntake 单源（面板不再自己写 floorToPhialUnits）");
        SimpleAssert.that(
            !regionContainsCode(panel, takeStart, takeEnd, "floorToPhialUnits("),
            "★成对：面板体内不得再出现第二份 floor 算式（两条搬运路取同一个整 = 单源那条的理由）");
        SimpleAssert.that(
            regionContainsCode(
                panel,
                takeStart,
                takeEnd,
                ".extract(tag, bottles * PocketConstants.ESSENCE_OUT_UNIT_POINTS)"),
            "★扣点量 = 只数 × ESSENCE_OUT_UNIT_POINTS（只数由单点算式给，不是第二个字面量）");
        SimpleAssert.that(
            regionContainsCode(panel, takeStart, takeEnd, "TaumCompat.addEssentia("),
            "★R91-④ 新落点：灌装走 TC 容器 helper 那一份真相（meta0→meta1 + Aspects NBT 由它做）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, takeStart, takeEnd, "newPhialStack("),
            "★成对：自造瓶口在本方法体内为 0（R90 D1 那条「无中生有」已撤销）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, takeStart, takeEnd, "newFilledContainer("),
            "★单点不得自己另开 TaumCompat 出件口（那等于把自造瓶搬进新方法体）");
        SimpleAssert
            .eq(0, countRegionCode(panel, takeStart, takeEnd, "new ItemStack("), "★不凭空造容器：满瓶只能是「玩家那几只瓶的副本」灌出来的");
        SimpleAssert.that(
            regionContainsCode(panel, takeStart, takeEnd, "carried.copy()"),
            "正控：确有「复制玩家手里的瓶」这一步（上面那三个 0 不是「什么都不做」的读数）");
        SimpleAssert.that(regionContainsCode(panel, takeStart, takeEnd, "markDirty()"), "成功面置脏");
        // 动作码接线：字面量 = 11 且 dispatch case 真的落到本方法
        SimpleAssert.that(
            methodStart(
                guiPocketSource("NekoPocketPanel.java"),
                "private static final int ACTION_ESSENCE_OUT_TO_PHIAL = 11;") >= 0,
            "★动作码字面量 = 11（改码位即红；与既有 0…10 不冲突）");
        SimpleAssert.that(
            regionContainsCode(
                guiPocketSource("NekoPocketPanel.java"),
                0,
                Integer.MAX_VALUE,
                "case ACTION_ESSENCE_OUT_TO_PHIAL:"),
            "onServerAction 的 dispatch 真的接到「格→瓶取出」");
    }

    /**
     * ★R90 E3 纵深负控：上游左键分流（D1 手势三分）把空瓶改派「格→瓶取出」之后，
     * {@code intake} 的 {@code NO_OWNER} 拒收<b>原样保留</b>——伪造 / 旧客户端 / 分流竞态下空瓶
     * 仍会落进 intake，语义仍是「分毫不动 + 粘性回执」，不因上游新增分流而放水
     * （按既有 {@code essence_intake_carrier_from_cursor_four_states} 的风格延伸）。
     */
    private static void intakeNoOwnerStillRejectsEmptyPhial() {
        final StubGate gate = new StubGate();
        final ItemStack blankPhial = stack(3);
        gate.putContainer(blankPhial, TaumAspectAmounts.EMPTY);
        SimpleAssert.that(PocketEssenceIntake.isEmptyPhialCarrier(blankPhial, gate), "前置：这一栈确实是空瓶（会触发新分流的同一形状）");
        final PocketEssenceStore store = new PocketEssenceStore();
        final PocketEssenceIntake.Result result = PocketEssenceIntake.intake(blankPhial, store, gate);
        SimpleAssert
            .eq(PocketEssenceIntake.Outcome.NO_OWNER, result.outcome, "★空瓶绕过分流落进 intake ⇒ 仍 NO_OWNER（纵深防御不因 D1 放水）");
        SimpleAssert.eq("gtit.pocket.essence.intake.no_owner", result.langKey(), "回执键对账（粘性面板回执）");
        SimpleAssert.eq(null, result.tag, "失败态无 tag");
        SimpleAssert.eq(0, result.points, "失败态 0 点");
        SimpleAssert.eq(3, blankPhial.stackSize, "★载体分毫未动（空瓶不会被点击入槽销毁）");
        SimpleAssert.eq(0, store.totalPoints(), "★源质表分毫未动");
        SimpleAssert.that(!result.accepted(), "调用方不得清游标（accepted=false）");
    }

}

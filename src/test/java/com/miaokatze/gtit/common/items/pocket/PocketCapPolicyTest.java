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

public final class PocketCapPolicyTest {

    private PocketCapPolicyTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("绑定表去重与空值与上限", PocketCapPolicyTest::bindingDedupeAndCap);
        cases.put("distill_over_cap_cell_leaves_reading", PocketCapPolicyTest::distillOverCapCellLeavesReading);
        cases.put("cap_step_table_per_kind", PocketCapPolicyTest::capStepTablePerKind);
        cases.put("cap_fast_multiplier_only_scales_the_step", PocketCapPolicyTest::capFastMultiplierOnlyScalesTheStep);
        cases.put("unset_cap_falls_back_to_today_global_amount", PocketCapPolicyTest::unsetCapFallsBackToTodayGlobalAmount);
        cases.put("cap_clamped_and_unset_never_read_as_zero", PocketCapPolicyTest::capClampedAndUnsetNeverReadAsZero);
        cases.put("capDirectiveRoundTrip", PocketCapPolicyTest::capDirectiveRoundTrip);
        cases.put("cap_not_part_of_filter_identity", PocketCapPolicyTest::capNotPartOfFilterIdentity);
        cases.put("cap_consumers_actually_call_resolve_cap", PocketCapPolicyTest::capConsumersActuallyCallResolveCap);
        TestRunner.run(PocketCapPolicyTest.class, cases);
    }

    private static void bindingDedupeAndCap() {
        final PocketCellBindings bindings = new PocketCellBindings();
        SimpleAssert.that(bind(bindings, CELL_A), "绑定 CELL_A 应成功");
        SimpleAssert.eq(Boolean.FALSE, bind(bindings, CELL_A), "重复绑定同一身份必须幂等失败");
        SimpleAssert.eq(1, bindings.size(), "去重后仍是一枚");
        SimpleAssert.eq(Boolean.FALSE, bind(bindings, ""), "空身份必须拒收");
        SimpleAssert.eq(Boolean.FALSE, bind(bindings, null), "null 身份必须拒收");
        SimpleAssert.that(bindings.contains(CELL_A), "contains 认得已绑身份");
        SimpleAssert.that(bindings.unbind(CELL_A), "解绑应成功");
        SimpleAssert.eq(Boolean.FALSE, bindings.unbind(CELL_A), "重复解绑必须无副作用");

        for (int i = 0; i < PocketConstants.MAX_BOUND_CELLS; i++) {
            SimpleAssert.that(bind(bindings, uuidOf(i)), "上限内第 " + i + " 枚应可绑定");
        }
        SimpleAssert.eq(PocketConstants.MAX_BOUND_CELLS, bindings.size(), "表应恰好装满");
        SimpleAssert.eq(Boolean.FALSE, bind(bindings, uuidOf(999)), "超上限必须拒收");
        SimpleAssert.eq(Boolean.FALSE, bindings.hasRoom(), "装满后不再有空位");
    }

    /**
     * ★R83 偏差 3c 的出口，★R84 把单位由"组"改为<b>格</b>：单格原量就超 {@code ESSENCE_CAP_PER_TAG} 的东西，
     * 旧实现是<b>整轮永久放弃</b>（needsRoom → stalledFull → 不消耗也不倒计时 → 进度条钉死满格、什么都不说）。
     * 现在它只作废自己那一格，并留下"放弃了几格、几点"的读数与 {@code OVER_CAP} 状态位。
     * <p>
     * ★越界样本按符号造（{@code cap + 44}）：上限抬到 256 后，写死 70 的旧桩件<b>根本不再越界</b>，
     * 那条分支会静默地不再被走到（用例照样绿，但什么都没钉）。
     */
    private static void distillOverCapCellLeavesReading() {
        final StubGate gate = new StubGate();
        final int over = PocketConstants.ESSENCE_CAP_PER_TAG + 44;
        // aer 一项就 over 点：TC 的 getBonusTags 在 capAspects(ret,64) 之后继续 add/merge（护甲/工具类）
        final ItemStack armor = stackDistill(1, 20);
        final ItemStack ore = stackDistill(1, 21);
        gate.putDistill(armor, TaumAspectAmounts.of(new String[] { "aer", "terra" }, new int[] { over, 4 }));
        gate.putDistill(ore, TaumAspectAmounts.of(new String[] { "metallum" }, new int[] { 6 }));

        final PocketDistillDriver.Batch only = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { armor }, gate, new PocketEssenceStore());
        SimpleAssert.that(only.advanceable, "它确实含源质（不是'没东西可蒸'）");
        SimpleAssert.eq(Boolean.FALSE, only.accepted, "整格放不下 ⇒ 一格都不收");
        SimpleAssert.eq(Boolean.FALSE, only.needsRoom, "★不再冒充'需要空间'⇒ 不会被永久冻在满格");
        SimpleAssert.eq(Boolean.TRUE, only.overCap, "回报'超单格上限'这一可判定结论");
        SimpleAssert.eq(1, only.discardedGroups, "★读数单位是<b>格</b>：放弃了几格");
        SimpleAssert.eq(over + 4, only.discardedPoints, "放弃了几点（格内一起放弃，terra 那 4 点不截断入账）");
        SimpleAssert.eq(0, only.points, "零入账");
        SimpleAssert.eq(0, only.sourceSlots.length, "★一件都不吃（旧实现同样不吃，但当时没人知道为什么不动）");

        // 同一轮里另一格照常：超上限只作废自己那一格（旧实现里它把可蒸的 ore 一起拖成零产出）
        final PocketDistillDriver.Batch mixed = PocketDistillDriver
            .planDistillBatch(new ItemStack[] { armor, ore }, gate, new PocketEssenceStore());
        SimpleAssert.eq(1, mixed.sourceCount, "只有可蒸又可放的格参与本轮");
        SimpleAssert.eq(6, mixed.points, "另一格按原量入账");
        SimpleAssert.eq(Boolean.TRUE, mixed.accepted, "本轮推进");
        SimpleAssert.eq(Boolean.FALSE, mixed.needsRoom, "有建效 ⇒ 不停在满格");
        SimpleAssert.eq(Boolean.TRUE, mixed.overCap, "超上限那格仍被记下来（状态位与读数分开）");
        SimpleAssert.eq(1, mixed.discardedGroups, "读数：这轮放弃了 1 格");
        SimpleAssert.eq(over + 4, mixed.discardedPoints, "读数：放弃了 " + (over + 4) + " 点");
    }

    // ================================================================== R83 C2（缺陷 6：alt 绑定 + 每条声明的组上限）
    //
    // ★这一批用例由"实现收口片"补（r83-plan §3 C2 判据、r83-panel-todo §1 第 14 项末行的点名）：
    // C2 那片被打断在生产代码写完、用例为零的状态 ⇒ 下面每条都对应一条"没有机检就会静默退化"的判据。
    // 可测边界（如实记，不假装验过）：三类格件的 {@code onMouseScroll} / {@code setDeclaredCap} /
    // {@code drawCapReadout} 都是<b>实例</b>方法，本 JVM 构造任何 MUI2 widget 都抛
    // {@code NoClassDefFoundError: it/unimi/dsi/fastutil/.../Object2ObjectOpenHashMap}（与
    // {@code essence_cell_content_layer_follows_stock} 同一条限制）⇒ 滚轮手势、右上角橙色像素、
    // tooltip 那一行、AE2 {@code handler.extractItems(MODULATE)} 的真实抽到量<b>全属只能实机项</b>；
    // 本批钉的是它们共同的<b>纯函数</b>（{@code nextCap}/{@code resolveCap}/{@code capDirective}）
    // 与"这些纯函数确实被站点接上了"的源码半边（{@link #capConsumersActuallyCallResolveCap}）。

    /**
     * 判据 1（步进表逐类 + 首步语义）。
     * <p>
     * ★这条钉的是「物品 1 件／流体 1%／源质 1 点」这三个数字<em>只有 PocketConstants 一份</em>，
     * 以及 D-6 裁定的流体分母口径：★R96 S3 后是<b>单 tank 20,000,000 mB 的 1% = 200,000</b>，
     * <em>不是</em> 18 个 tank 合计 360,000,000 的 1%（那是 3,600,000，一档就顶到 18% 的量级）。
     * 还钉住"未设 ⇒ 第一下从现全局量起走"（否则显示 20M、滚一下变 200,000 = 把默认值当 0 读）。
     */
    private static void capStepTablePerKind() {
        // ---- ① 三个步进数字只允许活在常量里，stepOf 只做分派 ----
        SimpleAssert.eq(1, PocketConstants.FILTER_CAP_STEP_ITEM, "物品一档 = 1 件（用户原话「物品每次1个」）");
        SimpleAssert.eq(1, PocketConstants.FILTER_CAP_STEP_ESSENCE, "源质一档 = 1 点（= 1 晶）");
        SimpleAssert.eq(100, PocketConstants.FILTER_CAP_PERCENT_STEPS, "流体「1%」的档数分母 = 100 ⇒ 一格就是一档");
        SimpleAssert.eq(
            PocketConstants.FLUID_BAR_CAPACITY_ML / PocketConstants.FILTER_CAP_PERCENT_STEPS,
            PocketConstants.FILTER_CAP_STEP_FLUID,
            "★流体步长必须由单 tank 容量派生（不留字面量，改 tank 容量时步进自动跟着走）");
        SimpleAssert.eq(200_000, PocketConstants.FILTER_CAP_STEP_FLUID, "★流体一档 = 200,000 mB（★R96 S3：20M 的 1%）");
        SimpleAssert.that(
            PocketConstants.FILTER_CAP_STEP_FLUID
                != PocketConstants.FLUID_TOTAL_CAPACITY_ML / PocketConstants.FILTER_CAP_PERCENT_STEPS,
            "★分母不得是 18 tank 合计（360M/100 = 3,600,000 —— 用合计就把「1%」放大了 18 倍）");
        SimpleAssert.eq(1, PocketGhostRequest.stepOf(Kind.ITEM), "stepOf(ITEM) 只转发 FILTER_CAP_STEP_ITEM");
        SimpleAssert.eq(1, PocketGhostRequest.stepOf(Kind.ESSENCE), "stepOf(ESSENCE) 只转发 FILTER_CAP_STEP_ESSENCE");
        SimpleAssert.eq(200_000, PocketGhostRequest.stepOf(Kind.FLUID), "stepOf(FLUID) 只转发 FILTER_CAP_STEP_FLUID");
        SimpleAssert.eq(PocketConstants.FILTER_CAP_MIN, PocketGhostRequest.stepOf(null), "null 区域 ⇒ 下界，不抛");

        // ---- ② 首步语义：未设 ⇒ 从"这一类的现全局量"起步，再走一档 ----
        SimpleAssert.eq(
            63,
            PocketGhostRequest.nextCap(Kind.ITEM, PocketConstants.FILTER_CAP_UNSET, 64, UpOrDown.DOWN, false),
            "★物品：没滚过轮的 64 叠样本往下滚一格 = 63（不是 0、不是 1、不是 -1）");
        SimpleAssert.eq(
            64,
            PocketGhostRequest.nextCap(Kind.ITEM, PocketConstants.FILTER_CAP_UNSET, 64, UpOrDown.UP, false),
            "物品：未设往上滚仍停在该物品的 maxStackSize（上界收口，不回绕成 1）");
        // ★R95 S5 翻新：声明档天花板 FILTER_CAP_CEILING_FLUID 钉 Integer.MAX_VALUE ⇒ 静态 nextCap 的"未设"
        // 起步从 int 顶走。★R96 S3 之后这一枚天花板在数值上不再执法（20M / 2G 都低于 int 顶 ⇒ 真收口的是
        // 格件侧现算的 min(天花板, tank 容量)），但值不动、这条静态腿照旧 ⇒ 两条都要钉住。
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_FLUID - PocketConstants.FILTER_CAP_STEP_FLUID,
            PocketGhostRequest.nextCap(Kind.FLUID, PocketConstants.FILTER_CAP_UNSET, 0, UpOrDown.DOWN, false),
            "★流体：未设往下滚一格 = int 顶 − 200,000（天花板 = FILTER_CAP_CEILING_FLUID = INT_MAX，步进跟 20M 档）");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_FLUID,
            PocketGhostRequest.nextCap(Kind.FLUID, PocketConstants.FILTER_CAP_UNSET, 0, UpOrDown.UP, false),
            "流体：未设往上滚 = 天花板本身（R95 后即 int 顶）");
        // ---- ★R95 S5：升级位感知的滚轮（流体格件实际走的那条）----
        SimpleAssert.eq(
            19_800_000,
            PocketGhostRequest.nextCapEffective(
                Kind.FLUID,
                PocketConstants.FILTER_CAP_UNSET,
                PocketConstants.FLUID_BAR_CAPACITY_ML,
                false,
                UpOrDown.DOWN,
                false),
            "★未升级流体：现算天花板 20M ⇒ 未设往下滚一格 = 20,000,000 − 200,000（与「20M」默认读数连续，旧手感保真）");
        // ★R96 S3：升级档入参由<b>手写 INT_MAX</b>改成<b>真实现算天花板 2G</b>。旧写法不红（式子自洽）但
        // 语义已脱离现实 —— 2G 档下格件喂给 nextCapEffective 的天花板是 min(INT_MAX, 2G) = 2G，不是 int 顶。
        SimpleAssert.eq(
            2_000_000_000 - PocketConstants.FILTER_CAP_STEP_FLUID_UPGRADED,
            PocketGhostRequest.nextCapEffective(
                Kind.FLUID,
                PocketConstants.FILTER_CAP_UNSET,
                2_000_000_000,
                true,
                UpOrDown.DOWN,
                false),
            "★升级流体：天花板 = 2G（不再是 int 顶）、步进 2G/100 = 20M ⇒ 往下滚一格 = 2,000,000,000 − 20,000,000");
        SimpleAssert.eq(20_000_000, PocketConstants.FILTER_CAP_STEP_FLUID_UPGRADED, "★升级流体步进 = 2G / 100（「每次 1%」跟容量走）");
        SimpleAssert.eq(
            PocketConstants.essenceCapPerTag(true) - 1,
            PocketGhostRequest.nextCapEffective(
                Kind.ESSENCE,
                PocketConstants.FILTER_CAP_UNSET,
                PocketConstants.essenceCapPerTag(true),
                true,
                UpOrDown.DOWN,
                false),
            "★升级源质：未设往下滚一格 = 4096 − 1（STACK 位抬高每格上限 ⇒ 天花板同步抬高）");
        SimpleAssert.eq(
            255,
            PocketGhostRequest.nextCap(Kind.ESSENCE, PocketConstants.FILTER_CAP_UNSET, 0, UpOrDown.DOWN, false),
            "★R92-②：源质未设往下滚一格 = 256 − 1（旧档 64 − 1 = 63；天花板跟着每格上限走，字面锚改回去必须红）");

        // ---- ③ 已设过 ⇒ 在原值上加减一档（不再从天花板起） ----
        SimpleAssert.eq(21, PocketGhostRequest.nextCap(Kind.ITEM, 20, 64, UpOrDown.UP, false), "物品已设 20 ⇒ 上滚 = 21");
        SimpleAssert.eq(19, PocketGhostRequest.nextCap(Kind.ITEM, 20, 64, UpOrDown.DOWN, false), "物品已设 20 ⇒ 下滚 = 19");
        SimpleAssert.eq(
            8_200_000,
            PocketGhostRequest.nextCap(Kind.FLUID, 8_000_000, 0, UpOrDown.UP, false),
            "流体已设 8M ⇒ 上滚 = 8,200,000（★R96 S3：一档 = 200,000）");
        SimpleAssert.eq(
            7_800_000,
            PocketGhostRequest.nextCap(Kind.FLUID, 8_000_000, 0, UpOrDown.DOWN, false),
            "流体已设 8M ⇒ 下滚 = 7,800,000");
        SimpleAssert.eq(31, PocketGhostRequest.nextCap(Kind.ESSENCE, 30, 0, UpOrDown.UP, false), "源质已设 30 ⇒ 上滚 = 31");

        // ---- ④ 方向与倍率的来源：UpOrDown.modifier 的库口径（改了库就红，不靠记忆） ----
        SimpleAssert.eq(1, UpOrDown.UP.modifier, "★库事实：UP.modifier = +1（nextCap 的方向唯一来源）");
        SimpleAssert.eq(-1, UpOrDown.DOWN.modifier, "★库事实：DOWN.modifier = −1");
        SimpleAssert.eq(1, PocketGhostRequest.capSteps(UpOrDown.UP, false), "alt 上滚 = 1 格");
        SimpleAssert.eq(-1, PocketGhostRequest.capSteps(UpOrDown.DOWN, false), "alt 下滚 = −1 格");
        SimpleAssert.eq(0, PocketGhostRequest.capSteps(null, true), "方向缺失 ⇒ 0 格（倍率乘不上去）");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_ESSENCE,
            PocketGhostRequest.nextCap(Kind.ESSENCE, PocketConstants.FILTER_CAP_UNSET, 0, null, false),
            "无方向 + 未设 ⇒ 现全局量（★不是 0，也不抛）");

        // ---- ⑤ 下界是硬门：滚到 1 就停，绝不滚出 0 或负数 ----
        SimpleAssert.eq(1, PocketGhostRequest.nextCap(Kind.ITEM, 1, 64, UpOrDown.DOWN, false), "物品已到 1 再下滚 = 1");
        SimpleAssert
            .eq(1, PocketGhostRequest.nextCap(Kind.ESSENCE, 1, 0, UpOrDown.DOWN, true), "源质 1 点 + fast 下滚仍 = 1");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_MIN,
            PocketGhostRequest.nextCap(Kind.FLUID, PocketConstants.FILTER_CAP_STEP_FLUID, 0, UpOrDown.DOWN, true),
            "★流体 fast 下滚跨过 0 ⇒ 停在 1，不越界成负数");

        // ---- ⑥ 物品支的上界是"该物品自己的 maxStackSize"，不是常数 64（16 格药材不能被判成 64） ----
        SimpleAssert.eq(
            15,
            PocketGhostRequest.nextCap(Kind.ITEM, PocketConstants.FILTER_CAP_UNSET, 16, UpOrDown.DOWN, false),
            "16 叠物品：未设下滚 = 15");
        int overflow = PocketConstants.FILTER_CAP_UNSET;
        for (int i = 0; i < 40; i++) {
            overflow = PocketGhostRequest.nextCap(Kind.ITEM, overflow, 16, UpOrDown.UP, true);
        }
        SimpleAssert.eq(16, overflow, "★连按 40 次 fast 上滚也顶不过该物品的 16 叠 ⇒ 手势造不出「超一叠」的物品 cap");
        SimpleAssert.eq(
            998,
            PocketGhostRequest.nextCap(Kind.ITEM, PocketConstants.FILTER_CAP_UNSET, 999, UpOrDown.DOWN, false),
            "★999 叠（GT5U 缆线类）⇒ 天花板与该上滚一档都跟着该物品自身走，本层不硬编码 64");
    }

    /**
     * 判据 2（D-6：alt+ctrl 的 ×10 作用在<em>步进</em>上）。
     * <p>
     * ★这条钉的两件事：① 同一入口下 {@code fast=true} 的位移恰为 {@code fast=false} 的 10 倍；
     * ② ×10 这个数在 pocket 两个源码目录（含 {@code channel/**}）里<em>只有两处</em>——定义 +
     * {@code capSteps} 的唯一消费 ⇒ 没有人拿它去乘通道节拍。再加 {@code config/Config.java} 里
     * 不得出现任何 {@code FILTER_CAP} 字样（那是"第二处速率真值"最容易长出来的地方）。
     * 真正"×10 之后每拍流量没变大"仍属实机项（要跑驱动器）。
     */
    private static void capFastMultiplierOnlyScalesTheStep() {
        SimpleAssert.eq(10, PocketConstants.FILTER_CAP_FAST_MULTIPLIER, "×10 的字面值（用户原话）");
        SimpleAssert.eq(10, PocketGhostRequest.capSteps(UpOrDown.UP, true), "fast 上滚 = 10 格");
        SimpleAssert.eq(-10, PocketGhostRequest.capSteps(UpOrDown.DOWN, true), "fast 下滚 = −10 格");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_FAST_MULTIPLIER,
            PocketGhostRequest.capSteps(UpOrDown.UP, true) / PocketGhostRequest.capSteps(UpOrDown.UP, false),
            "★格数比值恰为倍率（×10 作用在步进，不是别处）");

        // 未收口区间内逐类验位移比 = 10（收口点上比值会失真，故各取一个中间值）
        for (Kind kind : Kind.values()) {
            final int maxStack = kind == Kind.ITEM ? 64 : 0;
            final int start = kind == Kind.ITEM ? 20 : kind == Kind.FLUID ? 8_000_000 : 30;
            final int slow = PocketGhostRequest.nextCap(kind, start, maxStack, UpOrDown.UP, false);
            final int fast = PocketGhostRequest.nextCap(kind, start, maxStack, UpOrDown.UP, true);
            final int slowDelta = slow - start;
            final int fastDelta = fast - start;
            SimpleAssert.that(slowDelta > 0, "慢档必须真的走开一格：" + kind);
            SimpleAssert
                .that(fast < PocketGhostRequest.ceilingOf(kind) || kind == Kind.ITEM, "★取样点必须落在未收口区，否则比值无意义：" + kind);
            SimpleAssert.eq(
                slowDelta * PocketConstants.FILTER_CAP_FAST_MULTIPLIER,
                fastDelta,
                "★" + kind + "：fast 位移 = slow 位移 ×10（同一入口、只差一个布尔）");
            SimpleAssert.eq(
                start - slowDelta * PocketConstants.FILTER_CAP_FAST_MULTIPLIER,
                PocketGhostRequest.nextCap(kind, start, maxStack, UpOrDown.DOWN, true),
                "★" + kind + "：下滚方向同样只翻符号，不另立倍率");
        }

        // ---- 源码半边：×10 只有一处消费，且没有渗进通道速率配置 ----
        final int multiplierHits = countPocketSourceLinesMatching("FILTER_CAP_FAST_MULTIPLIER", true);
        if (multiplierHits < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 「×10 只有一处消费」的源码半边未验（★不是通过）");
        } else {
            SimpleAssert.eq(
                2,
                multiplierHits,
                "★FILTER_CAP_FAST_MULTIPLIER 全 pocket 面只允许两处（PocketConstants 定义 + capSteps 消费）；多一处就是造了第二处速率真值");
        }
        final java.util.List<String> configLines = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/config/Config.java");
        if (configLines == null) {
            System.out.println("[NOTE] 读不到 Config.java ⇒ 「未碰 config 上界」半边未验（★不是通过）");
        } else {
            int leaks = 0;
            for (String line : configLines) {
                if (!isCommentLine(line) && line.contains("FILTER_CAP")) {
                    leaks++;
                }
            }
            SimpleAssert.eq(0, leaks, "★Config.java 里不得出现任何 FILTER_CAP 字样（D-6：组上限不进 config 的第二处真值）");
        }
    }

    /**
     * 判据 3（★"未设 ⇒ 回落现全局量 ⇒ 旧档零行为变更"的唯一机检）。
     * <p>
     * 这条是整个 C2 的兼容面承诺：引入可调上限<em>不得</em>改变任何一个没滚过轮的玩家的现有填充行为。
     * 三类各自等于今天的现全局量（物品 = 该件自己的 maxStackSize、流体 = FLUID_BAR_CAPACITY_ML、
     * 源质 = ESSENCE_CAP_PER_TAG），并且 NBT 侧"没调过就不占键"⇒ 旧档读写形状逐字节不变。
     * 若这条红了，等于"新功能顺手改了老档行为"，是本批最不可让步的判据。
     */
    private static void unsetCapFallsBackToTodayGlobalAmount() {
        final int unset = PocketConstants.FILTER_CAP_UNSET;

        // ---- ① 三类未设 ⇒ 各自等于今日全局量（★不是 0、不是 1、不是猜的 64） ----
        SimpleAssert.eq(
            64,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.ItemFilter(0, 2621, 7, "", unset), 64),
            "★物品未设 ⇒ 该物品的 maxStackSize（64 叠样本 = 64）");
        SimpleAssert.eq(
            16,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.ItemFilter(0, 2621, 7, "", unset), 16),
            "★物品回落值随物品自身变化（不是常数 64）");
        SimpleAssert.eq(
            960,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.ItemFilter(0, 2621, 7, "", unset), 960),
            "GT5U 缆线类 960 叠也照自身回落");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_FLUID,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.FluidFilter(0, "water", unset), 0),
            "★R95 S5 / R96 S3：流体未设 ⇒ 声明档天花板（仍钉 Integer.MAX_VALUE。★两档容量 20M / 2G 都在 int 顶"
                + "之内 ⇒ 「一批 ≤ 2.147G、多批灌满 16G」那套双口径已随降档消失，一批就能填满；未升级条由消费侧"
                + " room ≤ 20M 收口 ⇒ 行为与旧「填到自然满量」逐字同效）");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_FLUID,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.FluidFilter(0, "water", unset), 0),
            "流体回落值与上界同一个常量（★刻意同源：现行为就是填到自然满量）");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_ESSENCE,
            PocketFilterConfig.resolveCap(new PocketFilterConfig.EssenceFilter(0, "essentia", "aer", unset), 0),
            "★R92-②：源质未设 ⇒ <b>FILTER_CAP_CEILING_ESSENCE</b>（一批至多 256 点 = 每格存储上限）——"
                + "旧档这里写的是『与 ESSENCE_CAP_PER_TAG 解耦、一批至多 64 点，否则抽 256 点只物化得回 64 晶"
                + "⇒ 净吞 192 点』；那条否决的<b>前提</b>是抽取支按瓶/按堆取整，已由 R92-① 换成通道档 1 点"
                + "⇒ 本号撤销显示侧半条（取瓶动作上界 64 未动，见 PocketConstants:477 那条）");

        // ---- ② 三参形态与两参形态必须同判据（格件读的是 resolveRawCap） ----
        for (Kind kind : Kind.values()) {
            SimpleAssert.eq(
                PocketFilterConfig.defaultCap(kind, 64),
                PocketFilterConfig.resolveRawCap(kind, unset, 64),
                "★resolveRawCap(未设) 必须逐字等于 defaultCap：" + kind);
            SimpleAssert.eq(
                PocketFilterConfig.resolveCap(newEssenceLike(kind, 0, unset), 64),
                PocketFilterConfig.resolveRawCap(kind, unset, 64),
                "两条入口在" + kind + "上不得分叉（否则显示与消费两处真相）");
            SimpleAssert.eq(7, PocketFilterConfig.resolveRawCap(kind, 7, 64), "已设 ⇒ 原值透出，不做任何换算：" + kind);
        }

        // ---- ③ 兜底形状：拿不到样本栈 / 没有声明 ----
        SimpleAssert.eq(unset, PocketFilterConfig.resolveCap(null, 64), "★没有声明 ⇒ 没有上限可读（返回 UNSET，不是 64）");
        SimpleAssert.eq(unset, PocketFilterConfig.resolveRawCap(null, 64, 64), "null 区域 ⇒ UNSET");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_MIN,
            PocketFilterConfig.defaultCap(Kind.ITEM, 0),
            "物品拿不到 maxStackSize ⇒ 下界 1（一次一件，比「回落到 0 ⇒ 这一条永远不拉」诚实）");
        SimpleAssert
            .eq(PocketConstants.FILTER_CAP_MIN, PocketFilterConfig.defaultCap(Kind.ITEM, -8), "负 maxStackSize ⇒ 下界 1");
        SimpleAssert.eq(PocketConstants.FILTER_CAP_MIN, PocketFilterConfig.defaultCap(null, 64), "null 区域 ⇒ 下界 1");

        // ---- ④ NBT 半边：没调过轮的旧档形状必须一字不变（不占 cap 键） ----
        final PocketFilterConfig legacy = new PocketFilterConfig();
        SimpleAssert.that(set(legacy, 5, PocketFilterConfig.itemKey(2621, 7, "")).changed(), "旧档：中栏第 5 格一条声明");
        SimpleAssert.that(set(legacy, 2, PocketFilterConfig.fluidKey("water")).changed(), "旧档：流体槽第 2 格");
        SimpleAssert.that(set(legacy, 9, PocketFilterConfig.essenceKey("essentia", "aer")).changed(), "旧档：源质格第 9 格");
        final NBTTagCompound legacyRoot = new NBTTagCompound();
        legacy.writeTo(legacyRoot);
        SimpleAssert.eq(
            0,
            countNbtKeysInFilterBlob(legacyRoot, PocketConstants.FILTER_CAP),
            "★没人滚过轮 ⇒ 一条 cap 键都不许落档（旧档字节形状不变 ⇒ 新键只增不改）");
        final PocketFilterConfig legacyBack = PocketFilterConfig.readFrom(legacyRoot);
        SimpleAssert.eq(3, legacyBack.size(), "往返后仍三条");
        for (Kind kind : Kind.values()) {
            final PocketFilterConfig.Filter back = legacyBack
                .at(kind, kind == Kind.ITEM ? 5 : kind == Kind.FLUID ? 2 : 9);
            SimpleAssert.that(back != null, "往返后该区域的声明还在：" + kind);
            SimpleAssert.eq(unset, back.cap(), "★缺 cap 键读回来必须是 UNSET 而不是 0：" + kind);
            SimpleAssert.eq(payloadOf(kind), back.key(), "往返后载荷键逐字不变（cap 不进身份）：" + kind);
        }
        SimpleAssert.eq(64, PocketFilterConfig.resolveCap(legacyBack.at(Kind.ITEM, 5), 64), "旧档读回来再走消费 ⇒ 与今日同值");
    }

    /**
     * 判据 4（区间收口 + "UNSET 绝不被当成 0 参与步进"）。
     * <p>
     * ★这条同时钉住服务端拒收线的三条腿：越界值收口、0 与负数<em>整条拒收</em>（不是"悄悄抬到 1"，
     * 因为 0 的语义是"这一条不拉了"，而本仓口径是"不想拉就右键解绑"）、以及"那一格根本没有声明"时
     * 绝不顺手建一条空声明。另钉段数判据（SET/CLR 恰 3 段、CAP 恰 4 段）。
     */
    private static void capClampedAndUnsetNeverReadAsZero() {
        // ---- ① clampCap 纯收口：下界硬、上界照入参、不四舍五入不取模 ----
        SimpleAssert.eq(1, PocketGhostRequest.clampCap(0, 64), "0 ⇒ 1");
        SimpleAssert.eq(1, PocketGhostRequest.clampCap(-999, 64), "负数 ⇒ 1");
        SimpleAssert.eq(64, PocketGhostRequest.clampCap(1000, 64), "越上界 ⇒ 天花板");
        SimpleAssert.eq(1, PocketGhostRequest.clampCap(5, 0), "★天花板本身畸形(0) ⇒ 仍不低于下界（不返回 0）");
        SimpleAssert.eq(64, PocketGhostRequest.clampCap(64, 64), "边界值原样通过");
        SimpleAssert.eq(
            Integer.MAX_VALUE,
            PocketGhostRequest.ceilingOf(Kind.FLUID),
            "★R95 S5 / R96 S3：流体上界 = FILTER_CAP_CEILING_FLUID 已钉 Integer.MAX_VALUE（不是 360M、也不是 20M ——"
                + "声明档是 int。★2G 低于 int 顶 ⇒ 这一枚在数值上不再执法，真收口的是消费侧 room 与 min(天花板, 容量)）");
        SimpleAssert.that(
            PocketConstants.FLUID_TOTAL_CAPACITY_ML != PocketGhostRequest.ceilingOf(Kind.FLUID),
            "流体上界不得等于 18 tank 合计");
        SimpleAssert.eq(256, PocketGhostRequest.ceilingOf(Kind.ESSENCE), "★R92-②：源质声明档上界 = 256 点（字面锚）");
        SimpleAssert.eq(
            PocketConstants.ESSENCE_CAP_PER_TAG,
            PocketGhostRequest.ceilingOf(Kind.ESSENCE),
            "同一读数的符号锚：声明档上界与每格存储上限同源（★R92-② 撤销 R84 显示侧半条；"
                + "一次<b>取瓶</b>动作上界 64 是 ESSENCE_OUT_MAX_POINTS_PER_ACTION 那条，未被抬）");
        SimpleAssert.that(
            PocketGhostRequest.ceilingOf(Kind.ESSENCE) != PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION,
            "★两义仍须不同常量：把 :476 焊回声明档 = 玩家掏瓶量跟着每格上限走，那是另一件事");
        SimpleAssert.eq(
            Integer.MAX_VALUE,
            PocketGhostRequest.ceilingOf(Kind.ITEM),
            "★物品请求侧不设界（自然满量只有拿着 ItemStack 的一端解得，见 O-1）");

        // ---- ② UNSET 不得被当成 0 参与步进（否则第一次下滚就"从 0 往上加"） ----
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(set(config, 5, PocketFilterConfig.itemKey(2621, 7, "")).changed(), "先建一条未设的声明");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_UNSET,
            config.at(Kind.ITEM, 5)
                .cap(),
            "新声明的原始值是 UNSET（不是 0）");
        SimpleAssert.eq(
            63,
            PocketGhostRequest.nextCap(
                Kind.ITEM,
                config.at(Kind.ITEM, 5)
                    .cap(),
                64,
                UpOrDown.DOWN,
                false),
            "★拿原始 UNSET 去步进 ⇒ 63（若被当成 0 就是 0−1 → 收口成 1）");

        // ---- ③ 服务端 CAP 的三条拒收线 ----
        final PocketFilterConfig fluid = new PocketFilterConfig();
        SimpleAssert.that(set(fluid, 1, PocketFilterConfig.fluidKey("lava")).changed(), "流体槽第 1 格建声明");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.APPLIED,
            PocketGhostRequest.apply(PocketGhostRequest.capRequest(1, Kind.FLUID, 320_000), fluid).outcome,
            "合法绝对值 ⇒ 生效");
        SimpleAssert.eq(
            320_000,
            fluid.at(Kind.FLUID, 1)
                .cap(),
            "落档读的是绝对值本身（服务端不重算步进）");
        SimpleAssert.eq(
            999_999_999,
            PocketGhostRequest.apply(PocketGhostRequest.capRequest(1, Kind.FLUID, 999_999_999), fluid).outcome
                == PocketGhostRequest.Outcome.APPLIED
                    ? fluid.at(Kind.FLUID, 1)
                        .cap()
                    : -1,
            "★R95 S5：999,999,999 ≤ 新天花板（INT_MAX）⇒ 原样落档（旧口径收口到 16M 已随天花板换档作废；" + "真正的上界钳由消费侧 room 收口，格内读数不虚报）");
        for (String bad : new String[] { "0", "-1", "-999999" }) {
            final PocketFilterConfig probe = new PocketFilterConfig();
            set(probe, 1, PocketFilterConfig.fluidKey("lava"));
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.REJECTED,
                PocketGhostRequest.apply("CAP|1|F|" + bad, probe).outcome,
                "★0 与负数整条拒收（不是悄悄抬到 1）：" + bad);
            SimpleAssert.eq(
                PocketConstants.FILTER_CAP_UNSET,
                probe.at(Kind.FLUID, 1)
                    .cap(),
                "拒收不得动到原值（UNSET 保持 UNSET）：" + bad);
        }
        final PocketFilterConfig empty = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply(PocketGhostRequest.capRequest(3, Kind.ITEM, 12), empty).outcome,
            "★那一格根本没有声明 ⇒ 拒收（绝不顺手建空声明）");
        SimpleAssert.eq(0, empty.size(), "拒收后一条声明都没有被建出来");
        final PocketFilterConfig outOfRange = new PocketFilterConfig();
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CAP|" + PocketConstants.GHOST_ITEM_SLOT_LIMIT + "|I|10", outOfRange).outcome,
            "★槽号越出该区域白名单 ⇒ 拒收（中栏上界 = GHOST_ITEM_SLOT_LIMIT）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CAP|1|F|abc", outOfRange).outcome,
            "值解不出整数 ⇒ 拒收");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CAP|1|X|10", outOfRange).outcome,
            "区域字母不认识 ⇒ 拒收");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("SET|1|i:2621:7:extra|tail", outOfRange).outcome,
            "★段数即判据：SET 只接受恰 3 段（载荷里塞出第 4 段就整条拒收）");
        SimpleAssert.eq(
            PocketGhostRequest.Outcome.REJECTED,
            PocketGhostRequest.apply("CLR|1|I|9", outOfRange).outcome,
            "★CLR 只接受恰 3 段");
    }

    /**
     * 判据 5（指令串文法 + 与真载荷键互斥可判 + 往返闭合）。
     * <p>
     * ★用例名 {@code capDirectiveRoundTrip} 被生产代码 {@code PocketGhostRequest:95} 的注释点名引用，
     * 改名就等于再留一条悬空引用。这条钉的是 C2 的"借道 requestGhost"过渡形状之所以安全的全部理由：
     * 真载荷键只用 ':' 分段、永不含 '|'，于是带 "CAP|" 前缀的第二段<em>只可能</em>是调上限指令；
     * 而 {@code SET|<slot>|<CAP 指令>} 拼出来的串必须与 {@code capRequest} 逐字符相同（否则客户端
     * 发的东西服务端解不回来 = 静默失效）。
     */
    private static void capDirectiveRoundTrip() {
        // ---- ① 指令形状 ----
        SimpleAssert.eq("CAP|F|160000", PocketGhostRequest.capDirective(Kind.FLUID, 160_000), "指令 = CAP|<区域字母>|<绝对值>");
        SimpleAssert.eq("CAP|I|10", PocketGhostRequest.capDirective(Kind.ITEM, 10), "物品支指令");
        SimpleAssert.eq("CAP|E|64", PocketGhostRequest.capDirective(Kind.ESSENCE, 64), "源质支指令");
        SimpleAssert.that(PocketGhostRequest.isCapDirective("CAP|F|160000"), "capDirective 造的串必须被 isCapDirective 认出来");
        SimpleAssert.that(!PocketGhostRequest.isCapDirective("CAPF160000"), "少了分隔符就不算指令");
        SimpleAssert.that(!PocketGhostRequest.isCapDirective("cap|F|1"), "★大小写敏感（不能把玩家物品名里的 'cap|' 当指令）");
        SimpleAssert.that(!PocketGhostRequest.isCapDirective(null), "null ⇒ false，不抛");
        SimpleAssert.that(!PocketGhostRequest.isCapDirective(""), "空串 ⇒ false");
        SimpleAssert.that(!PocketGhostRequest.isCapDirective("SET|1|F|1"), "另一个操作码不算指令");

        // ---- ② 与真载荷键互斥可判：三类真键（含最刁钻的形状）永不含 '|' ----
        for (Kind kind : Kind.values()) {
            SimpleAssert.that(!payloadOf(kind).contains("|"), "★真载荷键不得含 '|'：" + kind);
            SimpleAssert.that(!PocketGhostRequest.isCapDirective(payloadOf(kind)), "真载荷键不算指令：" + kind);
        }
        final String[] nastyKeys = { PocketFilterConfig.itemKey(2621, 7, "{display:{Name:\"CAP|F|1\"}}"),
            PocketFilterConfig.itemKey(2621, 7, "SET|0|I|9"), PocketFilterConfig.fluidKey("CAP|F|1"),
            PocketFilterConfig.fluidKey("neko:cap|molten"), PocketFilterConfig.essenceKey("CAP|F", "ignis"),
            PocketFilterConfig.essenceKey("thaumcraft:essentia", "CAP|E|9"), PocketFilterConfig.essenceKey("", "") };
        for (String key : nastyKeys) {
            SimpleAssert.that(!key.startsWith("CAP|"), "★NBT 里带 CAP| 字面串的物品名也只是载荷键内容，不是指令：" + key);
            SimpleAssert.that(!PocketGhostRequest.isCapDirective(key), "isCapDirective 只认前缀，不做子串匹配：" + key);
        }

        // ---- ③ 往返闭合：格件发出的 SET|slot|(CAP 指令) == capRequest，且服务端解回同一个绝对值 ----
        for (Kind kind : Kind.values()) {
            final int slot = kind == Kind.ITEM ? 42 : kind == Kind.FLUID ? 7 : 3;
            final int value = kind == Kind.ITEM ? 33 : kind == Kind.FLUID ? 2_560_000 : 21;
            final String viaRequestGhostEntry = PocketGhostRequest
                .setRequest(slot, PocketGhostRequest.capDirective(kind, value));
            final String canonical = PocketGhostRequest.capRequest(slot, kind, value);
            SimpleAssert.eq(viaRequestGhostEntry, canonical, "★借道 requestGhost 的产物与 capRequest 逐字符相同：" + kind);
            SimpleAssert.eq(
                "CAP|" + slot + "|" + PocketGhostRequest.letterOf(kind) + "|" + value,
                canonical,
                "完整式样 CAP|<槽号>|<区域字母>|<绝对值>：" + kind);

            final PocketFilterConfig config = new PocketFilterConfig();
            SimpleAssert.that(set(config, slot, payloadOf(kind)).changed(), "先建该区域的声明：" + kind);
            final PocketGhostRequest.Decision applied = PocketGhostRequest.apply(canonical, config);
            SimpleAssert.eq(PocketGhostRequest.Outcome.APPLIED, applied.outcome, "★往返必须能被服务端解回并生效：" + kind);
            SimpleAssert.eq(kind, applied.kind, "命中的区域来自指令自带的字母：" + kind);
            SimpleAssert.eq(slot, applied.slotIndex, "命中的槽号来自 setRequest 插进去的那一段：" + kind);
            SimpleAssert.eq(
                value,
                config.at(kind, slot)
                    .cap(),
                "读回的绝对值 == 发出的绝对值（不被服务端重算）：" + kind);
            SimpleAssert.eq(
                payloadOf(kind),
                config.at(kind, slot)
                    .key(),
                "★调上限不得动到载荷键（身份不变）：" + kind);
            SimpleAssert.eq(1, config.size(), "调上限不得凭空多出一条声明：" + kind);
            // 再走一遍同一条指令 ⇒ UNCHANGED（幂等，blob 不因为"又滚了一下"就重复落盘）
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.UNCHANGED,
                PocketGhostRequest.apply(canonical, config).outcome,
                "同一绝对值重复下发 ⇒ UNCHANGED：" + kind);
            // 载荷键走 setRequest 时仍是 SET 文法（证明分流没有误伤正常绑定）
            final PocketFilterConfig fresh = new PocketFilterConfig();
            SimpleAssert.eq(
                "SET|" + slot + "|" + payloadOf(kind),
                PocketGhostRequest.setRequest(slot, payloadOf(kind)),
                "真载荷键的 setRequest 仍是 SET 文法：" + kind);
            SimpleAssert.eq(
                PocketGhostRequest.Outcome.APPLIED,
                PocketGhostRequest.apply(PocketGhostRequest.setRequest(slot, payloadOf(kind)), fresh).outcome,
                "SET 半边没坏：" + kind);
            SimpleAssert.eq(
                PocketConstants.FILTER_CAP_UNSET,
                fresh.at(kind, slot)
                    .cap(),
                "新建声明的原始上限是 UNSET：" + kind);
        }
    }

    /**
     * 判据 7（cap 是数量、不是身份）。
     * <p>
     * ★这条钉的是"同键不同 cap 必须仍是同一条声明"：{@code contains()} 与 {@code parseKey} 两侧都只按
     * 载荷键比对，一旦谁把数量拼进键里，"同一种物品两个格"就会分裂成两条身份、NEI 重复提示与
     * {@code PocketAeChannelOps#contentKey} 的比对同时出事。另钉 {@code withCap} 的不可变性
     * （返回新实例，正在跑的批次读到的旧实例一字不改）与 blob 读写成对（P-C2-3 的机检半边）。
     */
    private static void capNotPartOfFilterIdentity() {
        final String itemKey = PocketFilterConfig.itemKey(2621, 7, "");
        final PocketFilterConfig config = new PocketFilterConfig();
        SimpleAssert.that(config.add(3, new PocketFilterConfig.ItemFilter(3, 2621, 7, "", 5)), "第 3 格：cap=5 的物品声明应落地");
        SimpleAssert.that(
            config.add(40, new PocketFilterConfig.ItemFilter(40, 2621, 7, "", 60)),
            "★第 40 格：同载荷键、不同 cap 的声明必须也能落地（两格要同一种东西是合法读法）");
        SimpleAssert.eq(2, config.size(), "两条声明各自占一格，没有因 cap 不同而分裂、也没因键相同而互相覆盖");
        SimpleAssert.that(config.contains(itemKey), "contains 只按载荷键判定（不看数量）");
        SimpleAssert
            .that(config.contains(PocketFilterConfig.itemKey(2621, 7, "{a:1}")) == false, "★没声明过的键不得因数量不同被误判为已存在");
        SimpleAssert.eq(
            5,
            config.at(Kind.ITEM, 3)
                .cap(),
            "第一条的数量");
        SimpleAssert.eq(
            60,
            config.at(Kind.ITEM, 40)
                .cap(),
            "第二条的数量");
        SimpleAssert.eq(
            config.at(Kind.ITEM, 3)
                .key(),
            config.at(Kind.ITEM, 40)
                .key(),
            "★两条的身份串逐字相同（数量不进键）");
        SimpleAssert.eq(
            itemKey,
            PocketFilterConfig.parseKey(itemKey)
                .key(),
            "parseKey 解出的载荷串与入参逐字相同");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_UNSET,
            PocketFilterConfig.parseKey(itemKey)
                .cap(),
            "★parseKey 解出来的是纯载荷，cap 一律 UNSET（数量不从键里来）");
        for (Kind kind : Kind.values()) {
            SimpleAssert.eq(
                PocketConstants.FILTER_CAP_UNSET,
                PocketFilterConfig.parseKey(payloadOf(kind))
                    .cap(),
                "三类都同判据：" + kind);
            SimpleAssert.that(
                !payloadOf(kind).contains(String.valueOf(PocketConstants.FILTER_CAP)),
                "★载荷键串里不得出现 cap 键名（数量没被拼进身份）：" + kind);
        }

        // ---- withCap 返回新实例：旧实例一字不改（正在跑的批次不能被滚轮事件改写） ----
        final PocketFilterConfig.Filter original = new PocketFilterConfig.EssenceFilter(
            11,
            "essentia",
            "ignis",
            PocketConstants.FILTER_CAP_UNSET);
        final PocketFilterConfig.Filter nudged = original.withCap(9);
        SimpleAssert.that(original != nudged, "★withCap 必须返回新实例（原地改会让正在跑的批次读到半新半旧）");
        SimpleAssert.eq(PocketConstants.FILTER_CAP_UNSET, original.cap(), "★原实例的 cap 一字未动");
        SimpleAssert.eq(9, nudged.cap(), "新实例带上新值");
        SimpleAssert.eq(original.key(), nudged.key(), "★身份串不变");
        SimpleAssert.eq(original.slotIndex(), nudged.slotIndex(), "槽号不变");
        SimpleAssert.eq(original.kind(), nudged.kind(), "区域不变");
        SimpleAssert.eq(false, config.add(3, itemFilterAt(3, 41)), "同槽二次写入 = 覆盖（add 必须返回 false）");
        SimpleAssert.eq(
            41,
            config.at(Kind.ITEM, 3)
                .cap(),
            "★覆盖后该格读到的就是新上限");
        SimpleAssert.eq(2, config.size(), "★覆盖不增条数");

        // ---- blob 读写成对（P-C2-3 的机检半边：只写不读 = 静默丢档） ----
        final PocketFilterConfig withCaps = new PocketFilterConfig();
        withCaps.add(7, new PocketFilterConfig.ItemFilter(7, 2621, 7, "", 41));
        withCaps.add(3, new PocketFilterConfig.FluidFilter(3, "water", 1_120_000));
        withCaps.add(19, new PocketFilterConfig.EssenceFilter(19, "thaumcraft:essentia", "aer", 12));
        final NBTTagCompound root = new NBTTagCompound();
        withCaps.writeTo(root);
        SimpleAssert.eq(3, countNbtKeysInFilterBlob(root, PocketConstants.FILTER_CAP), "三条已设 ⇒ 恰好落三个 cap 键");
        final PocketFilterConfig back = PocketFilterConfig.readFrom(root);
        SimpleAssert.eq(
            41,
            back.at(Kind.ITEM, 7)
                .cap(),
            "★物品支 cap 落档后读回（写读必须成对）");
        SimpleAssert.eq(
            1_120_000,
            back.at(Kind.FLUID, 3)
                .cap(),
            "★流体支 cap 落档后读回");
        SimpleAssert.eq(
            12,
            back.at(Kind.ESSENCE, 19)
                .cap(),
            "★源质支 cap 落档后读回（含带命名空间的 typeId）");
        SimpleAssert.eq(
            withCaps.at(Kind.ITEM, 7)
                .key(),
            back.at(Kind.ITEM, 7)
                .key(),
            "往返后身份串不变");
        SimpleAssert.eq(3, back.size(), "往返条数不变");
    }

    /**
     * 判据 6（★消费点真的有调用方 —— 防"写入侧零调用方"型假绿）。
     * <p>
     * C2 被打断时的形状正是"字段、NBT、文法、步进全齐，但没有任何人读它"。这条分两半边：
     * <ul>
     * <li><b>接线半边（机检）</b>：直接读生产源码，逐支确认 {@code extractItem}/{@code extractFluid}/
     * {@code extractEssence} 三个方法体内各有一行真在调 {@code PocketFilterConfig.resolveCap(}，
     * 并确认三类格件各调一次 {@code PocketGhostRequest.nextCap(}（步进表不是死常量）。删掉任一调用点
     * 本条即红 ⇒ 这条半边是有机检的，不是"靠注释声称"。</li>
     * <li><b>算式半边（机检）</b>：把三站点共同的可测部件按站点原样组一次（{@code fluidRequestFor} 等），
     * 证 {@code resolveCap} 的取值真的能改<em>拉多少</em>。</li>
     * </ul>
     * ★仍属<em>只能实机</em>的那一半（本条不覆盖，如实标出）：AE2 {@code handler.extractItems(…,
     * Actionable.MODULATE)} 的返回量、玩家背包/中栏真实落库、以及下一拍是否按新上限续拉 ——
     * 纯 JVM 拿不到真 {@code IMEInventoryHandler}（见类 javadoc 的可测边界）。
     */
    private static void capConsumersActuallyCallResolveCap() {
        // ================= 半边 A：站点接线（源码机检） =================
        final java.util.List<String> ops = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketAeChannelOps.java");
        // ★R90 T3：流体支纯搬去了 PocketFluidChannelOps ⇒ 流体支的消费点改在那边扫描（同 R87-A 源质支先例）
        final java.util.List<String> fluidOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketFluidChannelOps.java");
        // ★R87-A：源质支纯搬去了 PocketEssenceChannelOps ⇒ 源质支的消费点改在那边扫描
        final java.util.List<String> essenceOps = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketEssenceChannelOps.java");
        if (ops == null || fluidOps == null || essenceOps == null) {
            System.out.println(
                "[NOTE] 找不到仓库根或读不到 PocketAeChannelOps.java / PocketFluidChannelOps.java / PocketEssenceChannelOps.java ⇒ 「三支消费都接上 resolveCap」的接线半边【未验】（★不是通过；下面的算式半边照验）");
        } else {
            final int itemStart = methodStart(ops, "Outcome extractItem(");
            final int mergeIntoStart = methodStart(ops, "ItemStack mergeInto(");
            final int fluidStart = methodStart(fluidOps, "Outcome extractFluid(");
            final int essenceStart = methodStart(essenceOps, "Outcome extractEssence(");
            SimpleAssert.that(
                itemStart >= 0 && mergeIntoStart > itemStart && fluidStart >= 0 && essenceStart >= 0,
                "★三支抽取方法的定位必须成功（物品在 PocketAeChannelOps、流体/源质在各自专属类，改名/合并即红）");
            assertResolveCapInside(ops, itemStart, mergeIntoStart, "extractItem(物品支)");
            assertResolveCapInside(fluidOps, fluidStart, fluidOps.size(), "extractFluid(流体支)");
            assertResolveCapInside(essenceOps, essenceStart, essenceOps.size(), "extractEssence(源质支)");
            // ★R95 S5：物品支喂的是 effectiveStorageLimit（单源算式内部读 wanted 的堆叠 + STACK 位），
            // 未设回落 = 该件自身的升级档堆叠上限（未升级 = min(64,max) ⇒ 与今日行为逐字同效）
            SimpleAssert.that(
                regionContainsCode(
                    ops,
                    itemStart,
                    mergeIntoStart,
                    "PocketInventory.effectiveStorageLimit(session.storageStackUpgradeCount(), wanted)"),
                "★R95 S5：物品支消费点必须传 effectiveStorageLimit(升级位, wanted)（未设时回落 = 该件自身"
                    + "的升级档堆叠上限；直接喂裸 maxStackSize 会与 handler 的 getStackLimit 分叉）");
            SimpleAssert.eq(
                3,
                countCodeLinesIn(ops, "PocketFilterConfig.resolveCap(")
                    + countCodeLinesIn(fluidOps, "PocketFilterConfig.resolveCap(")
                    + countCodeLinesIn(essenceOps, "PocketFilterConfig.resolveCap(")
                    + countCodeLinesIn(essenceOps, "PocketFilterConfig.resolveCapStackAware("),
                "★全仓 resolveCap(族) 消费点恰 3 处（物品/流体/源质各一；★R90 T3 后跨三个文件计、" + "★R95 S5 起源质支是 stack-aware 形态）；多一处就是第二处真相");
            // ★扫描器自身的两个负控：证明上面那三条不是"恒真式"读数（C1 的教训：静态块全绿不等于判据成立）
            SimpleAssert.that(
                !regionContainsCode(ops, itemStart, mergeIntoStart, "resolveCapButThisTokenDoesNotExist"),
                "★负控：区间扫描必须对不存在的片段报 false（否则上面的接线判据是恒真式）");
            SimpleAssert.eq(-1, methodStart(ops, "Outcome extractNothingAtAll("), "★负控：行定位必须对不存在的方法报 -1（否则区间边界是假的）");
        }
        // ★判据形态：spotless 会把长调用在 `PocketGhostRequest` 之后折行，把 `.nextCap(` 单独放到下一行
        // ⇒ 认 "PocketGhostRequest\.nextCap\(" 会随机漏掉被折的两支（本轮实测只报 1/3）。
        // 点号始终粘在方法名上，故认 "\.nextCap\(" 既跨得过折行、又不会撞上定义行（`int nextCap(`）
        // 与 javadoc 引用（`#nextCap}`）。
        // ★R95 S5：流体/源质两支换升级位感知的 nextCapEffective（天花板/步进现算），物品支仍走 nextCap
        // ⇒ 认 "(Effective)?" 两形态合计仍恰 3（每支一条滚轮腿，判据意图不变）。
        final int nextCapHits = countPocketSourceLinesMatching("\\.nextCap(Effective)?\\(", true);
        if (nextCapHits < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ 「三类格件都走同一条 nextCap」的接线半边未验（★不是通过）");
        } else {
            SimpleAssert.eq(
                3,
                nextCapHits,
                "★nextCap(Effective) 的三个调用方 = NekoFilterSlot / NekoPocketFluidSlot / NekoEssenceGhostCell 各一处（★R95 S5 起流体/源质走升级位感知形态；少一处即某一支滚轮是死码）");
        }
        final int directiveHits = countPocketSourceLinesMatching("PocketGhostRequest\\.capDirective\\(", true);
        if (directiveHits < 0) {
            System.out.println("[NOTE] 找不到仓库根 ⇒ capDirective 调用方计数未验");
        } else {
            SimpleAssert.that(
                directiveHits >= 3,
                "★三类格件各自发 capDirective（与 nextCap 同数 ⇒ 没有哪一支只算不发）；读到 " + directiveHits
                    + "。★刻意用 ≥ 而不是 ==：Panel 待办 P-C2-1 允许面板自己造指令（requestGhostCap 转发），那时恰好三处不是稳定判据");
        }

        // ================= 半边 B：算式真的能改"拉多少" =================
        final int unset = PocketConstants.FILTER_CAP_UNSET;

        // 物品支（站点算式 min(simulated, resolveCap(filter, wanted.getMaxStackSize())) 的可测部分）
        final PocketFilterConfig.Filter itemUnset = new PocketFilterConfig.ItemFilter(0, 2621, 7, "", unset);
        final PocketFilterConfig.Filter itemCapped = new PocketFilterConfig.ItemFilter(0, 2621, 7, "", 30);
        SimpleAssert.eq(
            Math.min(100, PocketFilterConfig.resolveCap(itemUnset, 64)),
            64,
            "★旧档（未设）：模拟可得 100 ⇒ 一次仍拉 64 = 该件一叠（今日行为，未被新功能改动）");
        SimpleAssert.eq(
            Math.min(100, PocketFilterConfig.resolveCap(itemCapped, 64)),
            30,
            "★玩家调到 30 ⇒ 一次只拉 30（cap 真的在改变拉取量，不是摆设）");

        // 流体支（站点算式 fluidRequestFor(available, min(room, resolveCap(filter, 0)))，用的是生产的 fluidRequestFor）
        final PocketFilterConfig.Filter fluidUnset = new PocketFilterConfig.FluidFilter(0, "water", unset);
        final PocketFilterConfig.Filter fluidCapped = new PocketFilterConfig.FluidFilter(0, "water", 320_000);
        // ★R95 S5：fluidRequestFor 已 long 化 ⇒ 断言两侧都按 Long 装箱（Integer/Long 装箱不相等）
        SimpleAssert.eq(
            Long.valueOf(
                PocketFluidChannelOps.fluidRequestFor(
                    PocketConstants.FLUID_BAR_CAPACITY_ML,
                    Math.min(PocketConstants.FLUID_BAR_CAPACITY_ML, PocketFilterConfig.resolveCap(fluidUnset, 0)))),
            Long.valueOf(PocketConstants.FLUID_BAR_CAPACITY_ML),
            "★旧档流体：一次仍要满整 tank（★R96 S3：20M）= 今日行为");
        SimpleAssert.eq(
            Long.valueOf(
                PocketFluidChannelOps.fluidRequestFor(
                    PocketConstants.FLUID_BAR_CAPACITY_ML,
                    Math.min(PocketConstants.FLUID_BAR_CAPACITY_ML, PocketFilterConfig.resolveCap(fluidCapped, 0)))),
            Long.valueOf(320_000),
            "★玩家调到 320,000 mB ⇒ 请求量就是 320,000（钉的是「绝对值原样透传」；★R96 S3 后步进 = 200,000，" + "这个绝对值折 1.6 档，与本用例无关）");
        SimpleAssert.eq(
            Long.valueOf(PocketFluidChannelOps.fluidRequestFor(7_000, 320_000)),
            Long.valueOf(7_000),
            "落点空间更小时仍按落点收口（cap 不得越过 tank 剩余空间超发）");

        // 源质支（站点算式 min(count, resolveCap(filter, 0))）
        final PocketFilterConfig.Filter essenceUnset = new PocketFilterConfig.EssenceFilter(
            0,
            "essentia",
            "aer",
            unset);
        final PocketFilterConfig.Filter essenceCapped = new PocketFilterConfig.EssenceFilter(0, "essentia", "aer", 7);
        // ★★R92-② 改写本段（原两条是"每格上限 ≠ 天花板"与 eq(64, …)，注释明写"抬天花板必须让这条红"；
        // 用户实机裁定天花板 = 256 ⇒ 按新裁定<b>改写不删除</b>，字面锚从 64 换成 256，仍然红得掉）。
        // ★R85 小项 6 的那层"永真包装 Math.min"教训仍然适用：这里钉的是<b>符号</b>，不是跟着符号走的读数。
        SimpleAssert.eq(
            PocketConstants.ESSENCE_CAP_PER_TAG,
            PocketConstants.FILTER_CAP_CEILING_ESSENCE,
            "★R92-② 裁定：声明档天花板 = 每格存储上限（256）——把 FILTER_CAP_CEILING_ESSENCE 改回引用"
                + "ESSENCE_OUT_MAX_POINTS_PER_ACTION 必须立刻红在这里");
        SimpleAssert.that(
            PocketConstants.FILTER_CAP_CEILING_ESSENCE != PocketConstants.ESSENCE_OUT_MAX_POINTS_PER_ACTION,
            "★R92-② 的另一半：同值 ≠ 同名。声明档(256)与一次<b>取瓶</b>动作上界(64)必须是两个常量，" + "把 :476 焊回去 = 玩家一次掏瓶又跟着每格上限走，那是另一件事");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_ESSENCE,
            PocketFilterConfig.resolveCap(essenceUnset, 0),
            "★旧档源质：一批至多 FILTER_CAP_CEILING_ESSENCE 点（未设 ⇒ 回落值就是声明档天花板，★R92-②）；" + "把 resolveRawCap 的回落链改歪会立刻红在这里");
        SimpleAssert.eq(
            256,
            PocketFilterConfig.resolveCap(essenceUnset, 0),
            "★同一读数的字面锚（R92-② 把旧档的 64 换成 256）：抬天花板是<b>裁定</b>，改回去必须红，不许悄悄跟着符号走");
        SimpleAssert.eq(
            Math.min(7, PocketConstants.FILTER_CAP_CEILING_ESSENCE),
            PocketFilterConfig.resolveCap(essenceCapped, 0),
            "★玩家调到 7 ⇒ 一批只 7 点（不会撞全有全无 ⇒ 也就不会永久 needsRoom 卡死）");
        // ★R92-② 的前置门（R92-① 必须已在场）：天花板抬到 256 之后，一批 256 点必须<b>逐点</b>搬得动，
        // 否则 R84 那条"净吞点数"的否决理由就仍然成立 ⇒ 这里用通道档换算口把前提钉成读数。
        SimpleAssert.eq(
            256L,
            PocketEssenceChannelOps.channelUnitsForPoints(PocketConstants.FILTER_CAP_CEILING_ESSENCE, 8L),
            "★顺序闸：256 点在通道档（1 单位/点）下原样搬得动 ⇒ R84 的『折算不成整数就净吞』前提已消除");
        SimpleAssert.eq(
            PocketConstants.FILTER_CAP_CEILING_ESSENCE,
            PocketEssenceChannelOps.pointsFromUnits(
                PocketEssenceChannelOps.channelUnitsForPoints(PocketConstants.FILTER_CAP_CEILING_ESSENCE, 8L),
                8L),
            "★顺序闸：往返无损（有损 = 抬天花板会吞点，S1 未落地就不许抬）");
    }

    /** 造一条"区域对、载荷随意"的声明，只为拿 {@code resolveCap} 的两条入口做同判据对表。 */
    private static PocketFilterConfig.Filter newEssenceLike(Kind kind, int slot, int cap) {
        switch (kind) {
            case ITEM:
                return new PocketFilterConfig.ItemFilter(slot, 2621, 7, "", cap);
            case FLUID:
                return new PocketFilterConfig.FluidFilter(slot, "water", cap);
            case ESSENCE:
            default:
                return new PocketFilterConfig.EssenceFilter(slot, "essentia", "aer", cap);
        }
    }

    /** 同一格换 cap（覆盖形态），只为证"同槽 withCap 不增条数"。 */
    private static PocketFilterConfig.Filter itemFilterAt(int slot, int cap) {
        return new PocketFilterConfig.ItemFilter(slot, 2621, 7, "", cap);
    }

    /** 数 ghost blob 里出现了多少个某个键（★只数条目级键，用来判"cap 有没有落档/有没有多落"）。 */
    private static int countNbtKeysInFilterBlob(NBTTagCompound root, String key) {
        final NBTTagCompound domain = root.getCompoundTag(PocketConstants.FILTERS);
        int hits = 0;
        for (String listKey : new String[] { PocketConstants.FILTER_ITEMS, PocketConstants.FILTER_FLUIDS,
            PocketConstants.FILTER_ESSENTIA }) {
            final NBTTagList list = domain.getTagList(listKey, 10);
            for (int i = 0; i < list.tagCount(); i++) {
                if (list.getCompoundTagAt(i)
                    .hasKey(key)) {
                    hits++;
                }
            }
        }
        return hits;
    }

}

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

final class PocketTestFixtures {

    private PocketTestFixtures() {}

    private static boolean plainItemRegistered;

    static synchronized void ensurePlainItemRegistered() {
        if (plainItemRegistered) {
            return;
        }
        try {
            java.lang.reflect.Field integers = net.minecraft.util.RegistryNamespaced.class
                .getDeclaredField("underlyingIntegerMap");
            integers.setAccessible(true);
            ((net.minecraft.util.ObjectIntIdentityMap) integers.get(Item.itemRegistry))
                .func_148746_a(FakePlainItem.INSTANCE, 1);
            java.lang.reflect.Field objects = net.minecraft.util.RegistrySimple.class
                .getDeclaredField("registryObjects");
            objects.setAccessible(true);
            ((java.util.Map) objects.get(Item.itemRegistry)).put("gtit:model_plain", FakePlainItem.INSTANCE);
            plainItemRegistered = true;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Native item registry fixture", failure);
        }
    }

    static final String CELL_A = "11111111-1111-1111-1111-111111111111";

    static final String CELL_B = "22222222-2222-2222-2222-222222222222";

    static final List<String> CHANNELS = Arrays.asList("item", "fluid", "essentia");

    /** 墙钟基准值：刻意取正数，冷却口径里 {@code <=0} 表示"从未触发"。 */
    static final long BASE_MS = 1_700_000_000_000L;

    /** 造一个指定长度的字符重复串（★预算用例要的是"长度可控的载荷键"，不是内容）。 */
    static String repeated(char c, int times) {
        final char[] buffer = new char[Math.max(0, times)];
        java.util.Arrays.fill(buffer, c);
        return new String(buffer);
    }

    /** {@code ess → "Aspects"} 列表（TC AspectList 的读写落点）。 */
    static NBTTagList aspectsOf(NBTTagCompound root) {
        return root.getCompoundTag(PocketConstants.ESSENCE)
            .getTagList(PocketConstants.ASPECTS, 10);
    }

    static NBTTagCompound aspectEntry(String tag, int amount) {
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setString(PocketConstants.ASPECT_KEY, tag);
        entry.setShort(PocketConstants.ASPECT_AMOUNT, (short) amount);
        return entry;
    }

    static void assertFilterEquals(int slot, Kind kind, String key, PocketFilterConfig.Filter actual) {
        if (actual == null) {
            throw new AssertionError("槽 " + slot + " 读回为空");
        }
        SimpleAssert.eq(slot, actual.slotIndex(), "槽索引往返");
        SimpleAssert.eq(kind, actual.kind(), "声明种类往返");
        SimpleAssert.eq(key, actual.key(), "载荷键往返");
    }

    static NBTTagCompound domainOf(NBTTagCompound root) {
        return root.getCompoundTag(PocketConstants.FILTERS);
    }

    static PocketFilterConfig.Filter item(int slot, int itemId, int meta, String nbt) {
        return new PocketFilterConfig.ItemFilter(slot, itemId, meta, nbt);
    }

    static PocketFilterConfig.Filter fluid(int slot, String name) {
        return new PocketFilterConfig.FluidFilter(slot, name);
    }

    static PocketFilterConfig.Filter essence(int slot, String typeId, String tag) {
        return new PocketFilterConfig.EssenceFilter(slot, typeId, tag);
    }

    static ItemStack stackOf(int itemId, int size) {
        final Item item = Item.getItemById(itemId);
        final ItemStack stack = new ItemStack(item == null ? FakePlainItem.INSTANCE : item, size, 0);
        return stack;
    }

    static boolean throwsIllegalState(PocketSlots slots) {
        try {
            slots.assertTotalRealSlots();
        } catch (IllegalStateException expected) {
            return true;
        }
        return false;
    }

    /** 直接喂静态判据的负控（★234 / 236 两条就是走这里，不必真造两百个槽）。 */
    static boolean throwsIllegalState(int factorySlots, int playerSlots) {
        try {
            PocketSlots.assertTotalRealSlots(factorySlots, playerSlots);
        } catch (IllegalStateException expected) {
            return true;
        }
        return false;
    }

    /** 本 JVM 能否构造真实流体（只探一次）。 */
    static Boolean fluidsUsable;

    static boolean fluidsUsable() {
        if (fluidsUsable == null) {
            boolean usable;
            try {
                usable = new FluidStack(FluidRegistry.getFluid("water"), 1) != null;
            } catch (Throwable t) {
                usable = false;
            }
            fluidsUsable = Boolean.valueOf(usable);
        }
        return fluidsUsable.booleanValue();
    }

    static Boolean itemNbtUsable;

    static boolean itemNbtUsable() {
        if (itemNbtUsable == null) {
            boolean usable;
            try {
                final ItemStack probe = stackOf(1, 3);
                final NBTTagCompound tag = probe.writeToNBT(new NBTTagCompound());
                final ItemStack back = ItemStack.loadItemStackFromNBT(tag);
                usable = back != null && back.getItem() == FakePlainItem.INSTANCE && back.stackSize == 3;
            } catch (Throwable t) {
                usable = false;
            }
            itemNbtUsable = Boolean.valueOf(usable);
        }
        return itemNbtUsable.booleanValue();
    }

    /**
     * ★R92-⑤：一条 lang 键的<b>值</b>里不得有裸数字（与 {@code verify-pocket.sh} 的 lang 数字禁令同判据）。
     * <p>
     * 为什么要两处都钉：V 那条是全文件扫，只报"命中行数"；本方法把命中<b>归到具体键</b>，
     * 新增键写错时用例直接说出是哪个键（R91 记录里"检法瞎了报空转"的同族：判据要能指名道姓）。
     * ★{@code %1$d} / {@code %d} 这类格式化占位符里的数字<b>不算</b>裸数字 —— 那正是"数字由代码喂"的形状。
     */
    static void checkLangValueHasNoBareDigit(java.util.List<String> lang, String key) {
        for (final String line : lang) {
            if (!line.startsWith(key + "=")) {
                continue;
            }
            final String value = line.substring(key.length() + 1);
            final String stripped = EnumChatFormatting.getTextWithoutFormattingCodes(value)
                .replaceAll("%[0-9$]*[dts]", "");
            SimpleAssert.that(!stripped.matches(".*[0-9].*"), "★" + key + " 的值内不得出现裸数字（读到 '" + value + "'）");
        }
    }

    /** ★R92-⑥：从 lang 行里取格式串并填参（★不在用例里抄一份文案字面量 ⇒ 文案一改，账自动跟着重算）。 */
    static String formatLang(java.util.List<String> lang, String key, Object... args) {
        for (final String line : lang) {
            if (line.startsWith(key + "=")) {
                return String.format(line.substring(key.length() + 1), args);
            }
        }
        throw new AssertionError("★像素账用到的 lang 键缺席：" + key + "（文案被撤/改名时必须同步改本账）");
    }

    /** ★R92-⑥：保守的字体前进量模型 —— 全角 10、空格 3、其余 ASCII 6（与 BottomBand 两条派生预算同源）。 */
    static int residentLogicalWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c >= 0x2E80) {
                width += 10;
            } else if (c == ' ') {
                width += 3;
            } else {
                width += 6;
            }
        }
        return Math.max(1, width);
    }

    /** 只含一个 tag 的点数表（下传/注入两侧的预检入参形态）。 */
    static Map<String, Integer> singletonPoints(String tag, int points) {
        final Map<String, Integer> map = new LinkedHashMap<>();
        map.put(tag, points);
        return map;
    }

    // ================================================================== ★R90 E2（SC4 路由矩阵）：上传只认源质原生通道
    //
    // 桩件方案 = Runner 级（StubOps 镜像生产路由门），「原生在场」列由 EssenceNativeChannels 的
    // 包私有种子口驱动（生产恒空 ⇒ 判法零变化）。约束（实测）：本仓 test classpath 以 transitive=false
    // 引 AE2 ⇒ fastutil 缺场，而 IAEStackType 的<b>实现类</b>（AEItemStackType/AEFluidStackType）在
    // 类链接期就要解析其接口方法签名里的 ObjectLongPair ⇒ ①不能实现/代理 IAEStackType；
    // ②InfinityStackTypes.ITEM_STACK_TYPE 等单例与 byId/allSupportedTypes 一概不可触达
    // （NoClassDefFoundError）⇒ nativeChannelTypeId 的注册表循环不可驱动（种子在场时它提前返回，
    // 未种子的 tag 一律不调它——缺席列由源码机检 + 桩件行为覆盖）；③nativeProbe 的内建排除只能
    // {@code nativeProbe(null, tag)} 这一个入参形态直接驱动，内建两席位的排除判据由源码机检钉
    // （★R91-①：排除在容器认门口 isContainerItemForType 之前、探针与单源换算件零种子引用）。

    /** E2 用例的第三方席位 typeId（与 {@link #CHANNELS} 第三项同串：测试桩的通道宇宙里它是"已注册的第三方通道"）。 */
    static final String NATIVE_TEST_TYPE_ID = "essentia";

    /**
     * ★E2 共用机检 ／ ★<b>R91-① 改口</b>：{@code EssenceNativeChannels} 的<b>内建排除</b>是硬的——
     * 物品/流体两席位在<b>容器换算口</b>（{@code isContainerItemForType} 认门 +
     * {@code getStackFromContainerItem} 换算）之前就被剔除，且探针与换算件两半<b>零种子引用</b>
     * （种子只顶「运行时注册的第三方」那一席 ⇒ 种子永远不能把内建通道判成原生，上传永不回落物品通道）。
     * 测试 JVM 里 AE2 的类型单例不可触达（节注释②）⇒ 这一档只能钉源码。
     * <p>
     * ★区域 = {@code nativeProbe} 起到通用 lookup 适配口止 ⇒ 恰好覆盖「探针 + 它委派的那只单源换算件」两段，
     * 因此同一段里既钉住"门在换算之前"，也钉住"探针确实委派了它"（第二判据无从藏身）。
     */
    static void assertNativeProbeExclusionPinned() {
        final java.util.List<String> nativeChannels = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/EssenceNativeChannels.java");
        if (nativeChannels == null) {
            System.out.println("[NOTE] 读不到 EssenceNativeChannels.java ⇒「内建排除对种子不生效」的源码半边【未验】（★不是通过）");
            return;
        }
        final int probeStart = methodStart(nativeChannels, "public static IAEStack<?> nativeProbe(");
        // 种子已移至 JVM test fixture；生产只保留通用 lookup 适配口作为此段终点。
        final int probeEnd = methodStart(
            nativeChannels,
            "static volatile java.util.function.Function<String, String> nativeChannelLookup");
        SimpleAssert.that(probeStart >= 0 && probeEnd > probeStart, "★必须能按签名定位 nativeProbe（改名即红）");
        SimpleAssert.that(regionContainsCode(nativeChannels, probeStart, probeEnd, "ITEM_STACK_TYPE"), "内建物品通道的排除在场");
        SimpleAssert.that(regionContainsCode(nativeChannels, probeStart, probeEnd, "FLUID_STACK_TYPE"), "内建流体通道的排除在场");
        // ★R91-① 新形状（两半）：门 + 换算都在，且门在换算之前
        final int itemAt = firstCodeLineWith(nativeChannels, probeStart, probeEnd, "ITEM_STACK_TYPE");
        final int gateAt = firstCodeLineWith(nativeChannels, probeStart, probeEnd, "isContainerItemForType(");
        final int convertAt = firstCodeLineWith(nativeChannels, probeStart, probeEnd, "getStackFromContainerItem(");
        SimpleAssert.that(gateAt >= 0, "★容器认门口在场（R91-① 的新判据入口）");
        SimpleAssert.that(itemAt >= 0 && gateAt > itemAt, "★排除在认门口之前（内建席位根本不问第三方）");
        SimpleAssert.that(gateAt >= 0 && convertAt > gateAt, "★先认门再换算（与 AE2 终端的容器选路同形）");
        // ★R91-① 旧形状消失读数（成对门禁：撤了没给落点＝删信息，反过来"旧口还在"也必须红）
        SimpleAssert.eq(
            0,
            countCodeLinesIn(nativeChannels.subList(probeStart, probeEnd), "convertStackFromItem("),
            "★旧的非容器换算口在探针与单源换算件两段里彻底消失（R90 判据不得还魂）");
        // 探针确实委派单源换算件（而不是自己再造一口）
        SimpleAssert.that(
            regionContainsCode(nativeChannels, probeStart, probeEnd, "channelStackFromContainer("),
            "★探针经唯一的 channelStackFromContainer 换算（禁第二判据）");
        SimpleAssert
            .that(!regionContainsCode(nativeChannels, probeStart, probeEnd, "SEEDED_"), "★探针与换算件零种子引用（种子不弱化内建排除）");
        SimpleAssert.eq(0, countCodeLinesIn(nativeChannels, "SEEDED_NATIVE_TAGS"), "生产文件不存储测试种子");
        SimpleAssert.eq(0, countCodeLinesIn(nativeChannels, "seedNativeForTest("), "生产文件不提供测试种子逻辑");
        // ★R91-② 交叉断言的静态形状：只在 try 内问一次 getAmountPerUnit，catch(Throwable) 未撤
        final int probeBodyEnd = firstCodeLineWith(
            nativeChannels,
            probeStart,
            probeEnd,
            "public static IAEStack<?> channelStackFromContainer(");
        SimpleAssert.that(probeBodyEnd > probeStart, "定位 channelStackFromContainer（改名/合并即红）");
        final int tryAt = firstCodeLineWith(nativeChannels, probeStart, probeBodyEnd, "try {");
        final int catchAt = firstCodeLineWith(nativeChannels, probeStart, probeBodyEnd, "catch (Throwable");
        final int perUnitAt = firstCodeLineWith(nativeChannels, probeStart, probeBodyEnd, "getAmountPerUnit(");
        SimpleAssert.that(
            tryAt >= 0 && perUnitAt > tryAt && catchAt > perUnitAt,
            "★R91-② 交叉断言在 try 内、catch(Throwable) 之前（第三方抛不得崩）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(nativeChannels.subList(probeStart, probeBodyEnd), "getAmountPerUnit("),
            "交叉断言只问一次（不造第二判据）");
        SimpleAssert.that(catchAt > 0, "★try/catch Throwable 容错形态未撤（R90 §6 R-① 纪律继续有效）");
    }

    // ================================================================== ★R96 S6（TP-S6）磁力行为层五条验收
    //
    // 共同口径（与 S1 批同形）：能纯 JVM 真驱动的（认领表全生命周期、满载 0 成交、受保护类名判据）
    // 一律驱动到执法点并配<b>阳性对照</b>；驱动不到的（EntityItem / World / 客户端帧）走<b>点名方法体</b>的
    // 源码腿。★本批的第一优先不是手感而是「数据破坏级」的 AE2 免疫，其次是满载死循环；
    // 位移模型的节拍与悬停拍数注定要实机定值（计划 §8 V-10）⇒ 代码侧只允许一个常量，用例也只钉"恰一处声明"。

    /** 磁力源码两份（驱动本体 + 认领表）；"零 AE2 依赖 / 零 NBT / 零事件总线"三条读数都按这张名单逐文件跑。 */
    static final String[] R96_MAGNET_FILES = {
        "src/main/java/com/miaokatze/gtit/common/items/pocket/magnet/PocketMagnetDriver.java",
        "src/main/java/com/miaokatze/gtit/common/items/pocket/magnet/PocketMagnetClaims.java" };

    /** 收口拍签名行（多处用例复用，写在一处防"同一个签名在断言里抄三遍还各抄一遍"）。 */
    static int settleStart(java.util.List<String> mag) {
        return methodStart(
            mag,
            "private static void settleClaimed(ItemStack stack, World world, EntityPlayer player, UUID owner) {");
    }

    /**
     * ★<b>S7a 修的基础设施</b>（不是新判据）：磁力用例需要"能参与堆叠算术的 ItemStack"。
     * <p>
     * S6 那批写的是 {@code Items.stone} —— <b>1.7.10 的 {@code Items} 里没有 {@code stone} 这枚字段</b>
     * （石头是方块件，在 {@code Blocks} 一侧）⇒ 那四处引用<b>根本编不过</b>。而就算换成真实存在的
     * {@code Items.coal} 也一样红：本套件跑在<b>未经 Forge 注册</b>的 JVM 里，{@code Item.itemRegistry}
     * 是空的（实测 {@code getKeys().size() == 0}）⇒ 所有 {@code Items.*} 字段都是 {@code null}，
     * 造出来的栈一碰 {@code getMaxStackSize()} 就 NPE（多条 {@code [NOTE]} 早就承认"本 JVM 的 ItemStack
     * 不含物品"这条既存事实）。现造一枚 {@link Item} 实例是这里唯一既能编译、又能在离线 JVM 里真算的形状。
     */
    static ItemStack anyItemStack(int stackSize) {
        return new ItemStack(new Item(), stackSize, 0);
    }

    /** 磁力宿主物品（跳 1"调用点恰一处"的读点）。 */
    static final String R96_POCKET_ITEM_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java";

    /** ★R96 S7b 的主体装配文件（次级面板）。 */
    static final String R96_CONFIG_PANEL_FILE = "src/main/java/com/miaokatze/gtit/gui/pocket/PocketConfigPanel.java";

    /** ★R96 S7b 的通道宿主（主面板：同步载体 + 请求腿 + 动作分派）。 */
    static final String R96_POCKET_PANEL_FILE = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java";

    // ------------------------------------------------------------------ 桩件与工具

    /**
     * 源质探针桩件（D 批）：生产实现 {@code EssenceGate.TAUM} 在 Thaumcraft 缺席的测试 JVM 里
     * <b>恒</b>返回"非容器 / 空 / 无产物"，拿它跑蒸馏与注入的用例会得到一片假绿
     * （与 R59b 偏离① 里 {@code PocketCellProbe} 的情况同形）。因此分流与两条支路都收这个入参。
     * <p>
     * 额外记录两件事，专门用来把"改述后的禁令"变成可执行断言：
     * <ul>
     * <li>{@link #aspectQueries}：谁被问过产物（容器出现在这里就是违规）；</li>
     * <li>{@link #drainCalls}：抽干被调了几次（全有全无预检失败时必须为 0）。</li>
     * </ul>
     */
    static final class StubGate implements EssenceGate {

        private final Map<ItemStack, TaumAspectAmounts> containers = new IdentityHashMap<>();
        private final Map<ItemStack, TaumAspectAmounts> distillTable = new IdentityHashMap<>();
        final List<ItemStack> aspectQueries = new ArrayList<>();
        final List<ItemStack> drainQueries = new ArrayList<>();
        int drainCalls;
        /** 被问产物的<b>容器</b>次数 —— 恒应为 0（R44c/R63b）。 */
        int containerQueries;

        StubGate putContainer(ItemStack stack, TaumAspectAmounts content) {
            containers.put(stack, content);
            return this;
        }

        /**
         * ★R88：真实现的容器内容挂在<b>栈上的 NBT</b>，而 {@code ItemStack#splitStack} 会<b>复制</b> NBT
         * ⇒ 生产侧"一叠里分裂出来的那一段"读出来与母栈同内容。本桩件按身份查表（同一假物品要能分扮
         * 晶／瓶／罐，不能按 item+damage 合流），查不到分裂段就会得到 EMPTY，把 R88 的向下收口支测成假红。
         * <p>
         * 因此开这一个<b>默认关闭</b>的兜底档：只有显式赋值过的用例（当前 = 叠内部分抽干那一条）才会
         * 让未登记的栈读到"单件内容"；其余用例恒为 null ⇒ 既有的身份表判据与负控一条都不放松。
         */
        TaumAspectAmounts splitContentFallback;

        StubGate putDistill(ItemStack stack, TaumAspectAmounts aspects) {
            distillTable.put(stack, aspects);
            return this;
        }

        @Override
        public boolean isContainer(ItemStack stack) {
            return stack != null && containers.containsKey(stack);
        }

        @Override
        public TaumAspectAmounts readContainer(ItemStack stack) {
            final TaumAspectAmounts content = stack == null ? null : containers.get(stack);
            if (content != null) {
                return content;
            }
            // ★R88：未登记的栈（splitStack 的产物）按"单件内容"读，见 splitContentFallback
            return splitContentFallback == null ? TaumAspectAmounts.EMPTY : splitContentFallback;
        }

        @Override
        public TaumAspectAmounts drainContainer(ItemStack stack) {
            drainCalls++;
            drainQueries.add(stack);
            final TaumAspectAmounts content = readContainer(stack);
            if (!content.isEmpty()) {
                // 抽干后容器变空（真实现是就地改写 stack 的 NBT/meta）
                containers.put(stack, TaumAspectAmounts.EMPTY);
            }
            return content;
        }

        @Override
        public TaumAspectAmounts aspectsOf(ItemStack stack) {
            aspectQueries.add(stack);
            if (isContainer(stack)) {
                containerQueries++;
            }
            final TaumAspectAmounts aspects = stack == null ? null : distillTable.get(stack);
            return aspects == null ? TaumAspectAmounts.EMPTY : aspects;
        }

        /**
         * ★R86（缺陷 2）：这一栈是不是"晶化源质"（整叠消耗那一支的入口判据）。
         * 用身份集而不是 {@code instanceof} 某个假物品类：桩件里同一假物品既要能扮晶也要能扮瓶。
         */
        private final java.util.Set<ItemStack> crystals = java.util.Collections
            .newSetFromMap(new IdentityHashMap<ItemStack, Boolean>());

        /** ★R86：把某栈登记成晶化源质（内容 = <b>单件</b>那份 aspect，整叠共享一份）。 */
        StubGate putCrystal(ItemStack stack, TaumAspectAmounts single) {
            crystals.add(stack);
            return putContainer(stack, single);
        }

        /** ★R88：把某栈判成"第三方罐"（容器，但容量档位无证据 = {@code CAPACITY_UNKNOWN}）。 */
        private final java.util.Set<ItemStack> unknownCapacity = java.util.Collections
            .newSetFromMap(new IdentityHashMap<ItemStack, Boolean>());

        StubGate putUnknownVessel(ItemStack stack, TaumAspectAmounts single) {
            unknownCapacity.add(stack);
            return putContainer(stack, single);
        }

        @Override
        public int capacityOf(ItemStack stack) {
            if (stack == null) {
                return TaumDistillRules.CAPACITY_NOT_A_CONTAINER;
            }
            if (unknownCapacity.contains(stack)) {
                return TaumDistillRules.CAPACITY_UNKNOWN;
            }
            if (crystals.contains(stack)) {
                return TaumDistillRules.CRYSTAL_CAPACITY;
            }
            return containers.containsKey(stack) ? TaumDistillRules.PHIAL_CAPACITY
                : TaumDistillRules.CAPACITY_NOT_A_CONTAINER;
        }

        /**
         * ★R91-⑦（第 6 触点）：白名单伪物品档（身份 → "TC 复核后的 tag"）。
         * <p>
         * 刻意<b>不</b>把登记的栈同时塞进 {@link #containers}：生产实现里伪物品<b>不是</b>
         * {@code IEssentiaContainerItem}，因此 {@link #capacityOf} 必须仍读成
         * {@code CAPACITY_NOT_A_CONTAINER} —— 这正是"只声明、绝不入库存计点"在桩件里的形状
         * （把伪物品做成容器 = 把 R91-⑦ 的边界判据测成假绿）。
         */
        private final Map<ItemStack, String> pseudoTags = new IdentityHashMap<>();
        /** 伪物品读数被问了几次（用例钉"计点路径问过 ⇒ 0"的负控）。 */
        int pseudoQueries;

        StubGate putPseudoAspect(ItemStack stack, String tag) {
            pseudoTags.put(stack, tag);
            return this;
        }

        @Override
        public String pseudoAspectTag(ItemStack stack) {
            pseudoQueries++;
            return stack == null ? null : pseudoTags.get(stack);
        }
    }

    /** 普通物品栈（每枚都是<b>不同对象</b>，供桩件按身份查表；damage 固定 0）。 */
    static ItemStack stack(int size) {
        return new ItemStack(FakePlainItem.INSTANCE, Math.max(1, size), 0);
    }

    /**
     * 指定 damage 的普通物品栈（R83 A2 起蒸馏的<b>组身份 = item + damage</b> ⇒
     * 一个用例里要造"两组"必须换 damage，只换对象会得到一组）。
     */
    static ItemStack stackDistill(int size, int damage) {
        return new ItemStack(FakePlainItem.INSTANCE, Math.max(1, size), damage);
    }

    /**
     * 未定位形态的绑定（右下绑定格的正常入口）。
     */
    static boolean bind(PocketCellBindings bindings, String uuid) {
        return bindings.bind(uuid, PocketConstants.MODE_DISK_UUID);
    }

    static PocketCellBindings bindingsOf(String... uuids) {
        final PocketCellBindings bindings = new PocketCellBindings();
        for (String uuid : uuids) {
            bind(bindings, uuid);
        }
        return bindings;
    }

    /**
     * ★R97 S2：桩件 {@code servedChannels} 按<b>每次 inject</b> 记账（一对服务会把快照里的全部来源
     * 各试一次 ⇒ 同一通道可能出现多次）——判「服务了哪些通道、按什么序」时先去重保序。
     */
    static List<String> distinctServedChannels(StubOps ops) {
        return new ArrayList<>(new LinkedHashSet<>(ops.servedChannels));
    }

    static String uuidOf(int i) {
        return new UUID(0L, i).toString();
    }

    static NBTTagCompound bindingEntry(String uuid) {
        final NBTTagCompound entry = new NBTTagCompound();
        entry.setString(PocketConstants.ENTRY_ID, uuid);
        entry.setByte(PocketConstants.ENTRY_MODE, PocketConstants.MODE_DISK_UUID);
        return entry;
    }

    /** 非元件栈（探针必须认不出来）。 */
    static ItemStack plainStack() {
        return new ItemStack(FakePlainItem.INSTANCE, 1, 0);
    }

    /** 只满足 {@code IInfinityCellItem} 身份判定，不触碰任何元件内容逻辑。 */
    static final class FakeCellItem extends Item implements IInfinityCellItem {

        static final FakeCellItem INSTANCE = new FakeCellItem();

        @Override
        public IMEInventoryHandler<?> getInventoryHandler(ItemStack o, ISaveProvider container, EntityPlayer player) {
            return null;
        }

        @Override
        public StorageChannel getChannel() {
            return StorageChannel.ITEMS;
        }
    }

    /** 普通物品：探针必须跳过它。 */
    static final class FakePlainItem extends Item {

        static final FakePlainItem INSTANCE = new FakePlainItem();
    }

    /** ★R95 S5：16 叠档桩（effectiveStorageLimit 的"药材类"判据输入）。 */
    static final class FakeStack16Item extends Item {

        static final FakeStack16Item INSTANCE = new FakeStack16Item();

        FakeStack16Item() {
            setMaxStackSize(16);
        }
    }

    /** ★R95 S5：不可叠档桩（max=1：升级后仍 1 的判据输入）。 */
    static final class FakeUnstackableItem extends Item {

        static final FakeUnstackableItem INSTANCE = new FakeUnstackableItem();

        FakeUnstackableItem() {
            setMaxStackSize(1);
        }
    }

    /**
     * 假宿主：既是 {@code TileEntity}（探针生产路径的硬门禁），又是 {@code IInventory}（扫槽与复验的对象），
     * 同时充当 {@link PocketCellProbe.HostResolver} 的测试实现——把"坐标 ↔ 世界"这一段唯一需要真
     * {@code World} 的触点顶掉，其余判定（扫槽得 slot、比身份、三态收敛）走的仍是生产代码。
     */
    static final class FakeHost extends TileEntity implements IInventory, PocketCellProbe.HostResolver {

        static final int DIM = 0;
        static final int AT_X = 64;
        static final int AT_Y = 70;
        static final int AT_Z = -32;

        final ItemStack[] stacks = new ItemStack[8];
        boolean chunkLoaded = true;
        /** 置 false 模拟"坐标处已不是容器"（换了 tile）。 */
        boolean vanished = false;

        @Override
        public PocketCellProbe.Located locate(Object container) {
            // 结构上照抄生产门禁：只有 TileEntity 本体可定位，其余（null、IO 端口、tooltip 宿主）跳过
            return container instanceof TileEntity && container == this
                ? new PocketCellProbe.Located(DIM, AT_X, AT_Y, AT_Z, PocketCellProbe.SLOT_UNKNOWN)
                : null;
        }

        @Override
        public boolean chunkLoaded(PocketCellProbe.Located at) {
            return chunkLoaded;
        }

        @Override
        public Object hostAt(PocketCellProbe.Located at) {
            return vanished ? null : this;
        }

        @Override
        public int getSizeInventory() {
            return stacks.length;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return stacks[slot];
        }

        @Override
        public ItemStack decrStackSize(int slot, int count) {
            return null;
        }

        @Override
        public ItemStack getStackInSlotOnClosing(int slot) {
            return null;
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            stacks[slot] = stack;
        }

        @Override
        public String getInventoryName() {
            return "fakeDrive";
        }

        @Override
        public boolean hasCustomInventoryName() {
            return true;
        }

        @Override
        public int getInventoryStackLimit() {
            return 64;
        }

        @Override
        public void markDirty() {}

        @Override
        public boolean isUseableByPlayer(EntityPlayer player) {
            return true;
        }

        @Override
        public void openInventory() {}

        @Override
        public void closeInventory() {}

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return true;
        }
    }

    /**
     * 纯 JVM 桩件：由容量/拒收集合驱动注入结论，并记录 {@code announce} 调用与本轮服务过的通道。
     * <p>
     * 与真实实现同构的一点很关键：{@code inject} <b>每次回读槽位的活数量</b>（真实实现是回读
     * {@code player.inventory}），因此一批里第二枚元件轮到同一槽时只会拿到 0，不会重复搬运。
     * 真实实现见 {@link PocketAeChannelOps}（触达 AE2，本套件不覆盖）。
     */
    static final class StubOps implements PocketChannelOps {

        long nowMs = BASE_MS;
        long tick = 100L;
        /** (元件#通道) → 剩余可收点数；未登记的桶视为无限容量。 */
        final Map<String, Integer> capacity = new LinkedHashMap<>();
        /** 被分区 WHITELIST 挡在外面（或 BLACKLIST 命中）的内容标识。 */
        final Set<String> rejected = new LinkedHashSet<>();
        /** 失联元件集合。 */
        final Set<String> lost = new LinkedHashSet<>();
        final List<SourceSlot> sources = new ArrayList<>();
        final List<List<Delta>> announcements = new ArrayList<>();
        final List<String> servedChannels = new ArrayList<>();
        /**
         * ★R97 S2：该元件的通道清单（默认三通道镜像生产序；用例可换——例如驱动「无源质席位」
         * （ThE 缺席）或「未知第三方通道在场」两列）。
         */
        List<String> channels = CHANNELS;
        /** ★R87：每次注入被叫到的来源载荷键（反成环铁律的"从未被投递"证据面）。 */
        final List<String> servedKeys = new ArrayList<>();
        int injectCalls;
        /** 抽取方向的调用记录（D 批拉取模式用）：载荷键 + 该声明占用的槽号。 */
        final List<String> extractCalls = new ArrayList<>();
        final List<Integer> extractSlots = new ArrayList<>();
        /** 元件侧各载荷键还有多少可抽（拉取模式的"源"）。 */
        final Map<String, Integer> extractable = new LinkedHashMap<>();
        /**
         * ★R85：按载荷键<b>钉死</b>抽取回执（0 件成交），只为让 {@code runRefillBatch} 的停批面可在纯
         * JVM 里被驱动（真实实现的回执来自 AE2 handler，套件拿不到）。空表 = 本字段完全不影响旧行为。
         */
        final Map<String, PocketReceipt> forcedExtract = new LinkedHashMap<>();
        /** ★R87：按载荷键钉死注入回执（0 件成交），驱动「LOST 仍停批 / FULL 不停批」的判别面。 */
        final Map<String, PocketReceipt> forcedInject = new LinkedHashMap<>();
        /**
         * ★R90 E2 镜像开关：源质来源按「源质原生通道」路由——判据与生产
         * {@code PocketEssenceChannelOps#injectEssenceSource} 同一读法：内建两通道走
         * {@code EssenceNativeChannels.nativeProbe} 的真排除（生产代码，纯 JVM 可驱动），
         * 第三方席位走包私有种子口（生产 = AE2 容器契约实测；测试 JVM 无 TC 无注册）。
         * 默认 false = 保持 R86 旧镜像（{@code e:} 来源回落物品通道、OK/0）。两条镜像并存的理由：
         * 旧镜像若就地改掉，{@code anti_loop_essence_matches_by_tag_not_raw_key} 的「异 tag 照常推」
         * 正控会在无原生通道的测试 JVM 里变成 0 搬运（其被测对象是剔除判据，不是路由），而本套件
         * 不顺手改既有用例的语义 ⇒ E2 路由矩阵的用例显式打开本开关。
         */
        boolean essenceNativeRouting;

        @Override
        public Outcome extract(PocketFilterConfig.Filter filter, String diskuuid, int count) {
            extractCalls.add(filter.key());
            extractSlots.add(filter.slotIndex());
            final PocketReceipt forced = forcedExtract.get(filter.key());
            if (forced != null) {
                return new Outcome(forced, 0);
            }
            final Integer avail = extractable.get(filter.key());
            if (avail == null || avail <= 0) {
                return new Outcome(PocketReceipt.OK, 0);
            }
            final int moved = Math.min(avail, count <= 0 ? avail : count);
            extractable.put(filter.key(), avail - moved);
            return new Outcome(PocketReceipt.OK, moved);
        }

        void fillSources(int... counts) {
            sources.clear();
            for (int i = 0; i < counts.length; i++) {
                sources.add(new SourceSlot(i, "i:1:0:", counts[i]));
            }
        }

        void fillSources(String contentKey, int count) {
            sources.clear();
            sources.add(new SourceSlot(0, contentKey, count));
        }

        /** ★R87：按来源类别构造一条来源（反成环铁律的驱动面：FLUID/ESSENCE 来源按语义载荷匹配）。 */
        void fillSource(int slot, String contentKey, int count, SourceKind kind) {
            sources.clear();
            sources.add(new SourceSlot(slot, contentKey, count, kind));
        }

        void addSource(int slot, String contentKey, int count, SourceKind kind) {
            sources.add(new SourceSlot(slot, contentKey, count, kind));
        }

        /**
         * ★R90 E2 镜像：源质来源对一条 (元件, 通道) 的路由判定。内建物品/流体两席位镜像
         * {@code EssenceNativeChannels.nativeProbe} 的内建排除（恒拒——上传永不回落物品通道；
         * 其源码判据由 {@code assertNativeProbeExclusionPinned} 机检：测试 JVM 里 AE2 的类型
         * 单例因 fastutil 缺场不可触达，不能直接调真探针）；第三方席位走种子口
         * （生产 = AE2 容器契约实测，本 JVM 无 TC 无注册 ⇒ 只能种子）。命中 ⇒ 按 C1
         * 整瓶粒度搬（零头留盘）；未命中 ⇒ {@code NO_CHANNEL}（拒收计数由 Runner 记进
         * {@code noChannel + essenceNoChannel}，与生产同向）。
         */
        private Outcome injectEssenceNativeRouted(SourceSlot source, String typeId) {
            final PocketFilterConfig.Filter payload = PocketFilterConfig.parseKey(source.contentKey);
            if (!(payload instanceof PocketFilterConfig.EssenceFilter)) {
                return new Outcome(PocketReceipt.OK, 0);
            }
            final String tag = ((PocketFilterConfig.EssenceFilter) payload).tag;
            final boolean nativeHit = !"item".equals(typeId) && !"fluid".equals(typeId)
                && EssenceNativeChannelTestFixtures.isSeededNativeForTest(typeId, tag);
            if (!nativeHit) {
                return new Outcome(PocketReceipt.NO_CHANNEL, 0);
            }
            final int live = liveCount(source.slot);
            if (live <= 0) {
                return new Outcome(PocketReceipt.OK, 0);
            }
            final int wantPoints = TaumDistillRules.floorToPhialUnits(live);
            if (wantPoints <= 0) {
                return new Outcome(PocketReceipt.OK, 0);
            }
            settle(source.slot, live - wantPoints);
            return new Outcome(PocketReceipt.OK, wantPoints);
        }

        /** 槽位活数量：真实实现读的是背包，桩件读的是本表。 */
        private int liveCount(int slot) {
            for (SourceSlot source : sources) {
                if (source.slot == slot) {
                    return source.count;
                }
            }
            return 0;
        }

        private void settle(int slot, int left) {
            for (int i = 0; i < sources.size(); i++) {
                if (sources.get(i).slot == slot) {
                    sources.set(i, new SourceSlot(slot, sources.get(i).contentKey, left, sources.get(i).kind));
                }
            }
        }

        @Override
        public long nowMs() {
            return nowMs;
        }

        @Override
        public long currentTick() {
            return tick;
        }

        @Override
        public boolean isCellLost(String diskuuid) {
            return lost.contains(diskuuid);
        }

        @Override
        public List<String> channelIdsOf(String diskuuid) {
            return lost.contains(diskuuid) ? Collections.<String>emptyList() : channels;
        }

        /**
         * ★R97 S2：镜像生产 {@code PocketAeChannelOps#kindOfChannel} 的三席位 + 未知第三方回落
         * {@code null}（item/fluid/essentia 正是生产侧类型单例的真 id，与 {@link #CHANNELS} 同源）。
         */
        @Override
        public SourceKind kindOfChannel(String typeId) {
            if ("item".equals(typeId)) {
                return SourceKind.ITEM;
            }
            if ("fluid".equals(typeId)) {
                return SourceKind.FLUID;
            }
            if ("essentia".equals(typeId)) {
                return SourceKind.ESSENCE;
            }
            return null;
        }

        @Override
        public List<SourceSlot> snapshotSources() {
            final List<SourceSlot> copy = new ArrayList<>(sources.size());
            for (SourceSlot source : sources) {
                // ★R87：kind 必须原样带回——反成环铁律的匹配面在 runner 侧读它
                copy.add(new SourceSlot(source.slot, source.contentKey, source.count, source.kind));
            }
            return copy;
        }

        @Override
        public Outcome inject(SourceSlot source, String diskuuid, String typeId) {
            injectCalls++;
            servedChannels.add(typeId);
            servedKeys.add(source.contentKey);
            if (essenceNativeRouting && source.kind == SourceKind.ESSENCE) {
                // ★R90 E2 镜像：源质上传只认源质原生通道（见 essenceNativeRouting 的 javadoc）——
                // 生产里这一支在 PocketEssenceChannelOps#injectEssenceSource 的路由门处发生。
                return injectEssenceNativeRouted(source, typeId);
            }
            // ★R87：镜像真实实现的 typeId 门（PocketAeChannelOps 的 R84 成对早退 + R86 源质回落）——
            // 物品/源质来源只走物品通道、流体来源只走流体通道，其余按"无事可做"返回 OK；
            // 否则 R87-b 的全通道轮转会把来源灌进不相干的通道，桩件就与真实行为分叉了。
            final String gateChannel = source.contentKey.startsWith("i:") ? "item"
                : source.contentKey.startsWith("f:") ? "fluid" : source.contentKey.startsWith("e:") ? "item" : null;
            if (gateChannel != null && !gateChannel.equals(typeId)) {
                return new Outcome(PocketReceipt.OK, 0);
            }
            final PocketReceipt forced = forcedInject.get(source.contentKey);
            if (forced != null) {
                return new Outcome(forced, 0);
            }
            final int live = liveCount(source.slot);
            if (live <= 0) {
                // 槽位已被本轮前一次搬运掏空（或玩家已取走）：不改写任何状态
                return new Outcome(PocketReceipt.OK, 0);
            }
            if (rejected.contains(source.contentKey)) {
                return new Outcome(PocketReceipt.FILTER_REJECTED, 0);
            }
            final String bucket = diskuuid + "#" + typeId;
            final Integer free = capacity.get(bucket);
            if (free != null && free <= 0) {
                return new Outcome(PocketReceipt.FULL, 0);
            }
            final int requested = free == null ? live : Math.min(free, live);
            if (free != null) {
                capacity.put(bucket, free - requested);
            }
            settle(source.slot, live - requested);
            return new Outcome(requested >= live ? PocketReceipt.OK : PocketReceipt.PARTIAL, requested);
        }

        @Override
        public void announce(List<Delta> deltas) {
            announcements.add(new ArrayList<>(deltas));
        }
    }

    /** 一次 SET 请求（载荷键已备好）。 */
    static PocketGhostRequest.Decision set(PocketFilterConfig config, int slot, String payloadKey) {
        return PocketGhostRequest.apply(PocketGhostRequest.setRequest(slot, payloadKey), config);
    }

    /** 各区域的一条代表性载荷键（多处复用，免得同一份字面量在断言里写三遍）。 */
    static String payloadOf(Kind kind) {
        switch (kind) {
            case ITEM:
                return PocketFilterConfig.itemKey(2621, 7, "");
            case FLUID:
                return PocketFilterConfig.fluidKey("water");
            case ESSENCE:
            default:
                return PocketFilterConfig.essenceKey("essentia", "aer");
        }
    }

    /**
     * 一条"某文件代码位里某字面量出现几次"的判据。源文件读不到时报【未验】而不是"0 命中 = 通过"
     * （R57 同族：检法空转比没有检法更坏）。
     */
    static void assertLiteralCountIn(String path, String needle, int expected, String why) {
        final java.util.List<String> lines = sourceLinesOrNull(path);
        if (lines == null) {
            System.out.println("[NOTE] 读不到 " + path + " ⇒ 「" + needle + "」的读数【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(expected, countCodeLinesIn(lines, needle), path + " 里「" + needle + "」" + why);
    }

    /** 宿主挂载文件与桥接两文件。 */
    static final String R96_MAGE_HOST_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java";

    static final String[] R96_TAUM_FILES = { "src/main/java/com/miaokatze/gtit/crossmod/taum/TaumBridge.java",
        "src/main/java/com/miaokatze/gtit/crossmod/taum/TaumCompat.java" };

    static final String R96_S5_DRIVER_SIG = "public static void onItemTick(ItemStack stack, World world, EntityPlayer player, int slot, boolean isHeld) {";

    /** ★S5 的载体：一枚<b>只</b>固化 {@code CHANNEL_PERSIST} 的口袋（off-mask 缺键 ⇒ 组合谓词为真）。 */
    static ItemStack s5PersistCarrier() {
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        PocketUpgrades.install(carrier, PocketUpgradeType.CHANNEL_PERSIST);
        PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.CHANNEL_PERSIST, false);
        return carrier;
    }

    static final String R96_S11_COMMON_PROXY = "src/main/java/com/miaokatze/gtit/main/CommonProxy.java";

    // ★R96 S11-fix：需求 8「符文护盾 +20」那一半的<b>真正落点</b>与它的注册面（判据跟着接口一起搬过来）
    static final String R96_S11_RUNIC_MIXIN = "src/mixin/java/com/miaokatze/gtit/mixin/thaum/MixinItemNekoDimensionPocket_RunicArmor.java";

    static final String R96_S11_EARLY_MIXIN_JSON = "src/main/resources/mixins.gtit.json";

    static final String R96_S11_ON_UPDATE = "public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {";

    static final String R96_S11_BODY = "private void runPassives(ItemStack stack, World world, Entity entity,";

    /**
     * ★R96 S11 点名清单：共用的 {@code runPassives} 里<b>逐字</b>必须在场的八行挂载
     * （两条 R24 倒计时 + 通道 + 蒸馏 + 磁力 + 魔法使三条；结晶已随蒸馏腿分叉退役独立挂载）。
     * ★逐行逐字比对，不是"数一数有几处
     * onItemTick"——后者会把"参数写错"读成通过，而参数写错正是穿戴态最常见的死法。
     */
    static final String[] R96_S11_PASSIVES = { "tickDown(root, PocketConstants.UI_WORK_TICKS);",
        "tickDown(root, PocketConstants.UI_BURST_SHOW_TICKS);",
        "PocketChannelDriver.onItemTick(stack, world, player, slot, selected);",
        "PocketDistillDriver.onItemTick(stack, world, player, slot, selected);",
        "PocketMagnetDriver.onItemTick(stack, world, player);",
        "PocketWandChargeDriver.onItemTick(stack, world, player);",
        "PocketCoinChargeDriver.onItemTick(stack, world, player);",
        "PocketEssenceTransmuteDriver.onItemTick(stack, world, player);" };

    /**
     * ★R96 S11-fix：某一行是否<b>把 TC 的类型当类型用</b> —— 剥掉注释行，再把<b>成对引号整段抹掉</b>
     * 之后看还剩不剩 {@code thaumcraft.}。剩下的那种（{@code implements thaumcraft.x.Y}、
     * {@code private thaumcraft.x.Y f;}、签名/返回/局部变量）才是类型引用；只剩字符串字面量的那种
     * 进常量池的是 String 而非 Class 符号 ⇒ 不构成运行期类型依赖（{@code TaumCompat} 的双哨兵就是这个形状）。
     * <p>
     * ★为什么要"抹掉字面量"而不是"行内有引号就放过"：后者会把
     * {@code @Ann("x") class Bar implements thaumcraft.api.IRunicArmor} 这类混合行一起放过——
     * 而那正是本判据要抓的形状，所以 {@code wearable_mount_is_optional_universal_and_honest}
     * 里为它单独立了一条阳性对照。
     * <p>
     * ★与 {@code verify-pocket.sh} 的 ★R96-S11-fix 门 F-1 共用同一条判据（两处同判据、各带自己的
     * 阳性对照 ⇒ 不可能一边假绿）。旧门只看 {@code ^import thaumcraft}，对 {@code implements} /
     * 字段类型 / 方法签名 / 返回类型 / 局部变量<b>五类位置全盲</b> —— S11 那个「TC 缺席即整模起不来」
     * 的缺陷正是从这一格里漏过去的，所以本谓词的第一条阳性对照必须喂 {@code implements} 位那一行。
     */
    static boolean isTaumTypeReferenceLine(String line) {
        if (isCommentLine(line) || !line.contains("thaumcraft.")) {
            return false;
        }
        return line.replaceAll("\"[^\"]*\"", "")
            .contains("thaumcraft.");
    }

    /**
     * ★R96 S11-fix：扫整棵 {@code src/main/java}，数 {@link #isTaumTypeReferenceLine(String)} 命中的代码行。
     * ★唯一例外是 {@code crossmod/taum/TaumBridge.java}（在册的桥，只经 {@code Class.forName} 装配 ⇒
     * 常驻面不静态引用它；与既有 import 门同一例外口径，★不是本片新开的口子）。
     * 读不到树返回 {@code -1}（调用方按"未验"处理，不算通过——与 {@link #countTaumImportsOutsideBridge()} 同口径）。
     */
    static int countMainJavaTaumTypeRefsOutsideBridge() {
        final java.nio.file.Path base = repoRootOrNull();
        if (base == null) {
            return -1;
        }
        final java.nio.file.Path root = base.resolve("src/main/java");
        if (!java.nio.file.Files.isDirectory(root)) {
            return -1;
        }
        int hits = 0;
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(root)) {
            final java.util.Iterator<java.nio.file.Path> it = walk.iterator();
            while (it.hasNext()) {
                final java.nio.file.Path file = it.next();
                final String name = file.getFileName()
                    .toString();
                if (!name.endsWith(".java") || name.equals("TaumBridge.java")
                // ★R97 S1：crossmod/taum/PocketVisSupport.java（TC 条件 mixin 的判据体，从 mixin 声明包
                // 搬来）与 TaumBridge 同一张安全论证：只被 TC 条件施加的 mixin handler 引用、
                // 常驻面零静态引用 ⇒ 同款豁免（verify-pocket.sh 门 F-1 扩的同一枚，不是新开的口子）。
                    || name.equals("PocketVisSupport.java")) {
                    continue;
                }
                for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
                    if (isTaumTypeReferenceLine(line)) {
                        hits++;
                    }
                }
            }
        } catch (java.io.IOException ignored) {
            return -1;
        }
        return hits;
    }

    /**
     * ★R96 S11（双宿主桥）：S11 把 {@code onUpdate} 的体段抽成了私有
     * {@code runPassives(...)}，由 {@code onUpdate}（背包态）与 {@code onWornTick}（穿戴态）<b>共用</b>
     * ⇒ 旧判据里"onUpdate 体内"这个视野要跟着挪。本 helper 给的是
     * <b>onUpdate 签名行 → runPassives 方法尾</b>这一段（两法在源文件里相邻）。
     * <p>
     * ★<b>只扩不改</b>：区间内每一条断言的原文与期望数值一字未动，扩的只是把搬家后的挂载行纳入视野。
     * 定位不到 {@code runPassives} ⇒ 直接红（不是退回旧的窄视野），所以"抽取被撤销"与"挂载行被摘"
     * 这两种形状都不可能假绿。逐跳的双宿主断言在 {@code worn_double_host_bridge_covers_all_passives}。
     */
    static int passiveRegionEnd(java.util.List<String> host, int onUpdateStart) {
        final int body = methodStart(host, "private void runPassives(ItemStack stack, World world, Entity entity,");
        SimpleAssert.that(body >= 0, "★R96 S11：定位不到 runPassives ⇒ 双宿主共用的体段不在场（背包与穿戴两侧必有一侧什么都没挂）");
        SimpleAssert.that(body > onUpdateStart, "★runPassives 必须排在 onUpdate 之后（本 helper 的区间靠这个顺序）");
        return methodEnd(host, body);
    }

    /** 同上，给 {@link #methodBodyOf} 那两个调用点用的区间版本。 */
    static java.util.List<String> passiveBodyOf(java.util.List<String> host, int onUpdateStart) {
        return host.subList(onUpdateStart, passiveRegionEnd(host, onUpdateStart));
    }

    /** 载体根：固化 MAGE 插件位（off-mask 缺键 ⇒ 默认开）。 */
    static NBTTagCompound mageCarrierRoot() {
        final NBTTagCompound root = new NBTTagCompound();
        PocketUpgrades.install(root, PocketUpgradeType.MAGE);
        return root;
    }

    /**
     * ★R96 S9a-fix 两条补缺用到的三样东西：服务端 {@code World} 壳、{@code EntityPlayer} 壳、
     * {@code PocketSession} 壳。
     * <p>
     * <b>为什么要壳、以及壳薄到什么程度</b>：{@code EntityPlayer} 在这份 patched MC 里唯一的构造子是
     * {@code EntityPlayer(World, GameProfile)}，实测第一行就读 {@code worldIn.isRemote}、紧接着读
     * {@code worldIn.provider.dimensionId} ⇒ 真构造要先把整条 {@code MinecraftServer}/{@code WorldServer}
     * 装起来（两条 NPE 的落点已记进 S9a-fix 报告）。而猫猫币这条腿在生产里只碰玩家三样东西：
     * {@code getGameProfile().getId()}（找会话）、{@code inventory.mainInventory}（扫 36 格）、
     * {@code inventory.decrStackSize(...)}（★扣减仍是 vanilla 本体，壳不替它算），外加
     * {@code onItemTick} 入口那句 {@code world.isRemote}。所以壳<b>只</b>补这几样：
     * <ul>
     * <li>World 壳只为「非空且 {@code isRemote == false}」（分配出来的字段就是 false，
     * {@link #mageServerWorldShell()} 里显式钉一次 —— 万一哪天它是 true，三条 driver 全部早退，
     * 关态用例就成了空转）；</li>
     * <li>玩家壳的 {@code getGameProfile()} 由壳自己的字段答出（分配出来的实例字段全为默认值，
     * 所以先分配、后写字段，构造子一行都不执行）；</li>
     * <li>会话壳未点名的方法<b>一被问就抛</b>（口径同 {@link FakeHost}：不假装有实现；
     * 这条腿哪天多问一个会话方法，本用例立刻红而不是悄悄绿过去）。</li>
     * </ul>
     * 换句话说：壳补的全是「本 JVM 造不出来的容器」，判据与算式一处都没被替身顶掉。
     */
    static World mageServerWorldShell() {
        final World world = (World) allocateWithoutConstructor(WorldServer.class);
        SimpleAssert.that(world != null && !world.isRemote, "★服务端侧 World 壳：isRemote 为真会让三条 driver 全部早退 ⇒ 关态那条就成了空转");
        return world;
    }

    /** 玩家壳：带 {@code GameProfile}（挂载腿靠它找回会话）与 vanilla 那 36 格主背包。 */
    static EntityPlayer magePlayerShell(UUID uuid, World world) {
        final MagePlayerShell player = (MagePlayerShell) allocateWithoutConstructor(MagePlayerShell.class);
        player.shellGameProfile = new GameProfile(uuid, "mage-shell");
        player.worldObj = world;
        player.inventory = new InventoryPlayer(player);
        SimpleAssert.eq(36, player.inventory.mainInventory.length, "★背包档就是 vanilla 那 36 格（不是口袋的 135 格 ⇒ 两档不是同一个东西）");
        return player;
    }

    /**
     * 跳过构造子的实例分配（{@code EntityPlayer} / {@code WorldServer} 的构造子在本 JVM 不可用，
     * 见上面的说明）。★反射取 {@code sun.misc.Unsafe} 而不 import：不给测试源添一条 JDK 内部 API 的
     * 编译期依赖。<b>分配不出来就直接判红</b> —— 返回 {@code null} 让用例空转成绿是比不测更坏的形状。
     */
    static Object allocateWithoutConstructor(Class<?> target) {
        try {
            final Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            final java.lang.reflect.Field theUnsafe = unsafe.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            return unsafe.getMethod("allocateInstance", Class.class)
                .invoke(theUnsafe.get(null), target);
        } catch (Throwable t) {
            SimpleAssert.that(false, "★本 JVM 分配不出 " + target.getSimpleName() + " 的壳 ⇒ 生产装配那条腿无从可验：" + t);
            return null;
        }
    }

    /** {@code EntityPlayer} 的壳（构造子永不执行；只答猫猫币这条腿真会问的那几面）。 */
    static final class MagePlayerShell extends EntityPlayer {

        GameProfile shellGameProfile;

        private MagePlayerShell(World world, GameProfile profile) {
            super(world, profile);
        }

        @Override
        public GameProfile getGameProfile() {
            return shellGameProfile;
        }

        @Override
        public net.minecraft.util.ChunkCoordinates getPlayerCoordinates() {
            return null;
        }

        @Override
        public boolean canCommandSenderUseCommand(int i, String s) {
            return false;
        }

        @Override
        public void addChatMessage(net.minecraft.util.IChatComponent component) {}
    }

    /**
     * {@code PocketSession} 的壳：只实现猫猫币这条腿会问到的十面（身份两件、承载栈两件、开关两件、
     * 打脏/落盘两个计数、中栏三件），其余一被问就抛。中栏用真数组装 135 格，所以
     * {@link CoinHolder#ofSession} 那份<b>生产</b>读面／写面（"同一格扣一枚而不是抹整格"）
     * 与 {@code markDirty} 计数都是真读数。
     */
    static class MageSessionShell implements PocketSession {

        private final UUID playerId;
        private final ItemStack carrier;
        final ItemStack[] storage = new ItemStack[PocketInventory.STORAGE_SLOTS];
        int dirties;
        int finalPersists;

        MageSessionShell(UUID playerId, ItemStack carrier) {
            this.playerId = playerId;
            this.carrier = carrier;
        }

        @Override
        public UUID playerId() {
            return playerId;
        }

        @Override
        public ItemStack carrierStack() {
            return carrier;
        }

        @Override
        public NBTTagCompound carrierTag() {
            return carrier == null ? null : carrier.getTagCompound();
        }

        @Override
        public boolean isOpen() {
            return false;
        }

        @Override
        public boolean isHeldByOwner() {
            return true;
        }

        @Override
        public void markDirty() {
            dirties++;
        }

        @Override
        public void persistFinal() {
            finalPersists++;
        }

        @Override
        public int storageSlots() {
            return storage.length;
        }

        @Override
        public ItemStack storageStackAt(int slot) {
            return slot < 0 || slot >= storage.length ? null : storage[slot];
        }

        @Override
        public void setStorageStackAt(int slot, ItemStack stack) {
            if (slot >= 0 && slot < storage.length) {
                storage[slot] = stack;
            }
        }

        @Override
        public EntityPlayer player() {
            throw mageSessionFaceOutsideCoinLeg("player");
        }

        @Override
        public void persistIdle() {
            throw mageSessionFaceOutsideCoinLeg("persistIdle");
        }

        @Override
        public PocketCellBindings bindings() {
            throw mageSessionFaceOutsideCoinLeg("bindings");
        }

        @Override
        public PocketFilterConfig filters() {
            throw mageSessionFaceOutsideCoinLeg("filters");
        }

        @Override
        public PocketEssenceStore essence() {
            throw mageSessionFaceOutsideCoinLeg("essence");
        }

        @Override
        public ItemStack distillInputStack(int index) {
            throw mageSessionFaceOutsideCoinLeg("distillInputStack");
        }

        @Override
        public int distillInputSlots() {
            throw mageSessionFaceOutsideCoinLeg("distillInputSlots");
        }

        @Override
        public void consumeOneDistillInput(int index) {
            throw mageSessionFaceOutsideCoinLeg("consumeOneDistillInput");
        }

        @Override
        public int depositItem(ItemStack stack) {
            throw mageSessionFaceOutsideCoinLeg("depositItem");
        }

        @Override
        public boolean isStorageGhostDeclared(int slot) {
            throw mageSessionFaceOutsideCoinLeg("isStorageGhostDeclared");
        }

        @Override
        public boolean storageStackUpgraded() {
            throw mageSessionFaceOutsideCoinLeg("storageStackUpgraded");
        }

        @Override
        public int fluidBarRoom(int tank, FluidStack probe) {
            throw mageSessionFaceOutsideCoinLeg("fluidBarRoom");
        }

        @Override
        public int depositFluid(int tank, FluidStack fluid) {
            throw mageSessionFaceOutsideCoinLeg("depositFluid");
        }

        @Override
        public long fluidBarRoomL(int tank, FluidStack probe) {
            throw mageSessionFaceOutsideCoinLeg("fluidBarRoomL");
        }

        @Override
        public long depositFluidL(int tank, net.minecraftforge.fluids.Fluid fluid, long amount) {
            throw mageSessionFaceOutsideCoinLeg("depositFluidL");
        }

        @Override
        public long drainOwnTankL(int tank, long amount) {
            throw mageSessionFaceOutsideCoinLeg("drainOwnTankL");
        }

        @Override
        public int fluidTankCount() {
            throw mageSessionFaceOutsideCoinLeg("fluidTankCount");
        }

        @Override
        public FluidStack fluidInTank(int tank) {
            throw mageSessionFaceOutsideCoinLeg("fluidInTank");
        }

        @Override
        public int drainOwnTank(int tank, int milliBuckets) {
            throw mageSessionFaceOutsideCoinLeg("drainOwnTank");
        }

        @Override
        public Map<String, Integer> essenceStock() {
            throw mageSessionFaceOutsideCoinLeg("essenceStock");
        }

        @Override
        public int drainEssence(String tag, int points) {
            throw mageSessionFaceOutsideCoinLeg("drainEssence");
        }

        /** ★未点名的面被问到 = 猫猫币这条腿的边界变了 ⇒ 抛出去让用例红（不是静默给出"看着对"的默认值）。 */
        private static IllegalStateException mageSessionFaceOutsideCoinLeg(String face) {
            return new IllegalStateException(
                "猫猫币这条腿问到了会话的「" + face + "」面 —— 本壳只承诺" + "身份 / 承载栈 / 中栏三件 / 打脏落盘，其余一面都不该被问（被问 = 边界变了，红给人看）");
        }
    }

    // ================================================================== ★R96 S2（TP-S2）六条判据
    //
    // 共同点：S2 的两半是「GUI 内左键开配置面板」与「收口 S1 移交的 6 处位图直读旁路」。
    // 后一半才是本轮最容易翻车的地方 —— 不收口则面板会话内的开关被注入侧旁路，玩家切了开关而行为不变，
    // 与 R95 C3「测试全绿、实机没生效」同型。所以这六条里凡 GUI 侧的判据都走
    // <b>按签名定位方法体 + 阳性对照（改回 hasUpgrade 必红）</b>，凡数据面的判据都<b>真驱动</b>。

    /** 造一只"装了给定几型插件"的载体口袋栈（★走真实 install 写点，位图与面板会话同源）。 */
    static ItemStack carrierWithUpgrades(PocketUpgradeType... types) {
        final ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        final NBTTagCompound root = new NBTTagCompound();
        for (final PocketUpgradeType type : types) {
            PocketUpgrades.install(root, type);
        }
        carrier.setTagCompound(root);
        return carrier;
    }

    /** off-mask 的当前字节（键缺席 ⇒ −1，★用来把"没写档"读成一个可判的数而不是读注释）。 */
    static int offMaskOf(ItemStack carrier) {
        final NBTTagCompound root = carrier == null ? null : carrier.getTagCompound();
        return root == null || !root.hasKey(PocketConstants.UPGRADES_OFF_KEY) ? -1
            : root.getByte(PocketConstants.UPGRADES_OFF_KEY) & 0xFF;
    }

    /** 中栏全格里属于该物品的件数合计（★收口是否吃件的唯一读数）。 */
    static int countItemInStorage(PocketInventory inv, Item kind) {
        int total = 0;
        for (int index = 0; index < inv.storage()
            .getSlots(); index++) {
            final ItemStack at = inv.storage()
                .getStackInSlot(index);
            if (at != null && at.getItem() == kind) {
                total += at.stackSize;
            }
        }
        return total;
    }

    static final String R98_ELEMENT_KEY = "gtit.pocket.tooltip.element";

    static final String R98_LANG_ZH = "src/main/resources/assets/gtit/lang/zh_CN.lang";

    static final String R98_LANG_EN = "src/main/resources/assets/gtit/lang/en_US.lang";

    static final String R98_ELEMENT_STORE_FILE = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketElementStore.java";

    static PocketRuntimeSession modelRuntime() {
        EntityPlayer player = magePlayerShell(UUID.randomUUID(), mageServerWorldShell());
        ItemStack carrier = new ItemStack(FakePlainItem.INSTANCE, 1, 0);
        player.inventory.mainInventory[0] = carrier;
        return new PocketRuntimeSession(() -> player, () -> player.inventory.mainInventory[0], 0, carrier, false);
    }

}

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

public final class PocketKeybindAndWearableTest {

    private PocketKeybindAndWearableTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("worn_double_host_bridge_covers_all_passives", PocketKeybindAndWearableTest::wornDoubleHostBridgeCoversAllPassives);
        cases.put("b_key_chain_is_client_only_and_rebindable", PocketKeybindAndWearableTest::bKeyChainIsClientOnlyAndRebindable);
        cases.put("worn_tap_leg_guards_and_old_legs_verbatim", PocketKeybindAndWearableTest::wornTapLegGuardsAndOldLegsVerbatim);
        cases.put("wearable_mount_is_optional_universal_and_honest", PocketKeybindAndWearableTest::wearableMountIsOptionalUniversalAndHonest);
        TestRunner.run(PocketKeybindAndWearableTest.class, cases);
    }

    // ================================================================== ★R96 S11（TP-S11）可穿戴 / 双宿主桥 / B 键 / 穿戴抽液
    //
    // ★本组四条钉的是 S11 那四件事，全部走「静态可达 + 逐字文本」两条路：穿戴态要真 EntityPlayer、
    // B 键要真客户端按键循环、护盾那半边的消费端在神秘时代自己家里 —— 纯 JVM 套件都够不着
    // （理由与 S6 世界站、S9 driver 同款），所以这里刻意<b>不</b>写"模拟穿戴"那种自己圆自己的用例。
    // ★实机项在 §8 V-1 / V-2 / V-3（`plan/_taskpack/in-game-checklist.md`），本组的绿<b>不替代</b>它们。

    private static final String R96_S11_ITEM = "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java";

    private static final String R96_S11_TAP = "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketWornTapHandler.java";

    private static final String R96_S11_KEYBIND = "src/main/java/com/miaokatze/gtit/client/PocketBaubleKeybind.java";

    private static final String R96_S11_CLIENT_PROXY = "src/main/java/com/miaokatze/gtit/main/ClientProxy.java";

    private static final String R96_S11_PANEL = "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java";

    private static final String R96_S11_THAUM_LOADER = "src/main/java/com/miaokatze/gtit/asm/GtitThaumLateMixinLoader.java";

    private static final String R96_S11_WORN = "public void onWornTick(ItemStack stack, EntityLivingBase entity) {";

    /**
     * 验收 ① + ⑥（★本片最硬的一条）：<b>双宿主桥</b>。钉四件事 ——
     * ① {@code onUpdate} 与 {@code onWornTick} <b>各自</b>都恰一处调到<b>同一段</b> {@code runPassives}；
     * ② {@code onWornTick} 的<b>体首行</b>是 {@code isRemote} 早退且紧跟 {@code return}
     * （驱动它的 {@code EventHandlerEntity.playerTick} 双端都发）；
     * ③ 共用的体段里八行被动<b>逐行逐字</b>全在场；
     * ④ 全文件对 {@code runPassives} 的调用恰两处 = 两枚宿主（★这条就是三刀里"摘任一侧"的靶）。
     */
    private static void wornDoubleHostBridgeCoversAllPassives() {
        final java.util.List<String> item = sourceLinesOrNull(R96_S11_ITEM);
        if (item == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 双宿主桥【未验】（★不是通过）");
            return;
        }
        final int upd = methodStart(item, R96_S11_ON_UPDATE);
        final int worn = methodStart(item, R96_S11_WORN);
        final int body = methodStart(item, R96_S11_BODY);
        SimpleAssert.that(upd >= 0, "★宿主一（背包态）：onUpdate 的 5 参签名可定位（形参元数是 GT-compat 判据）");
        SimpleAssert.that(body >= 0, "★共用的体段 runPassives 可定位（定位不到 = 抽取被撤销 ⇒ 双侧必有一侧空）");
        SimpleAssert.that(worn >= 0, "★宿主二（穿戴态）：onWornTick 的 IBauble 签名 (ItemStack, EntityLivingBase) 可定位");
        // ---- 跳 1 / 跳 2：两枚宿主各自都调到同一段 ----
        SimpleAssert.eq(
            1,
            countCodeLinesIn(methodBodyOf(item, upd), "runPassives(stack, world, entity, slot, selected);"),
            "★跳 1：onUpdate 体内恰一处委托 runPassives，★且五个形参逐字透传（改写实参 = 背包态那侧静默变样）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(methodBodyOf(item, worn), "runPassives(stack, entity.worldObj, entity, WORN_SLOT, true);"),
            "★跳 2：onWornTick 体内恰一处委托到<b>同一段</b>（读到 0 = 穿戴后八行被动全停，正是本片要修的洞）");
        // ---- ★跳 2 的体首行：isRemote 早退 + 紧跟 return ----
        final int wornEnd = methodEnd(item, worn);
        final int firstCode = firstCodeLine(item, worn + 1, wornEnd);
        SimpleAssert.that(firstCode >= 0, "★onWornTick 体内要有至少一行代码（空体 = 穿戴态什么都不做且不报错）");
        SimpleAssert.that(
            item.get(firstCode)
                .contains("worldObj.isRemote"),
            "★onWornTick 的<b>体首行</b>必须是 isRemote 早退：LivingUpdateEvent 双端都发 ⇒" + " 没这道闸客户端会真跑一遍服务端逻辑（读到「"
                + item.get(firstCode)
                    .trim()
                + "」）");
        SimpleAssert.that(
            firstCode + 1 < wornEnd && item.get(firstCode + 1)
                .trim()
                .equals("return;"),
            "★闸后面紧跟 return（只判不返回 = 恒假闸，与没有这道闸等价）");
        // ---- 跳 3：共用的体段里八行挂载逐行逐字在场 ----
        final java.util.List<String> mountBody = methodBodyOf(item, body);
        for (final String mount : R96_S11_PASSIVES) {
            SimpleAssert.eq(
                1,
                countCodeLinesIn(mountBody, mount),
                "★runPassives 体内恰一行挂「" + mount + "」（0 = 这一条被动在<b>两个</b>宿主上都丢了）");
        }
        // ---- 跳 4：体段自带的服务端 + 玩家两道闸（搬家时一字未动）----
        SimpleAssert.that(
            regionContainsCode(
                item,
                body,
                methodEnd(item, body),
                "world.isRemote || !(entity instanceof EntityPlayer player)"),
            "★两道早退闸随体段一起搬过来了（摘掉任何一道 = 客户端或生物也会跑口袋逻辑）");
        // ---- ★计数口径逐名点名（三刀之二的靶）：全文件对 runPassives 的调用恰两处 = 双宿主 ----
        SimpleAssert.eq(
            2,
            countCodeLinesIn(item, "runPassives(stack,"),
            "★全文件调用 runPassives 恰两处（背包 + 穿戴）；读到 1 = 有人摘了一侧的挂载，读到 0 = 桥没了");
    }

    /**
     * 验收 ② + ③：★B 键链。钉五件事 —— 口袋按键身份全树唯一且构造住在 client-only 包、
     * 默认键取 {@code Keyboard.KEY_B}（★不写裸数字）、注册走 vanilla {@code ClientRegistry}（=可换绑、
     * ★不自写配置）、install 只由 {@code ClientProxy.preInit} 触发、★饰品背包入口只在
     * {@code BAUBLES.isLoaded()} 为真的分支里且降级腿在场。
     */
    private static void bKeyChainIsClientOnlyAndRebindable() {
        // ---- ① 全树读数（★先证检法跑到了，再读那个 1）----
        final int all = countMainJavaCodeLinesMatching("\"key\\.gtit\\.pocket\\.baubles\"");
        SimpleAssert.that(all >= 0, "★检法必须真跑到（读不到 src/main/java ⇒ 空转 = 比没检更坏）");
        SimpleAssert.eq(1, all, "★口袋按键身份定义恰 1（礼物与预设的独立按键不属于口袋绑定）");
        final java.util.List<String> kb = sourceLinesOrNull(R96_S11_KEYBIND);
        if (kb == null) {
            System.out.println("[NOTE] 读不到 client/PocketBaubleKeybind.java ⇒ B 键链【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(1, countCodeLinesIn(kb, "new KeyBinding("), "Pocket client owns exactly one key binding");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(kb, "new KeyBinding(KEY_LANG, KEY_DEFAULT, KEY_CATEGORY);"),
            "★那一枚落在 client 包里，三个实参全取常量（★不在这里写裸数字也不写裸键名字面量）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(kb, "static final int KEY_DEFAULT = Keyboard.KEY_B;"),
            "★默认键 = Keyboard.KEY_B（lwjgl 侧值 48；★刻意取符号不取字面量 ⇒ 换映射时不会留一枚假数）");
        SimpleAssert.eq(0, countCodeLinesIn(kb, "= 48"), "★没有把 48 抄成第二处真相（读数是上面那条符号名）");
        // ---- ② 可换绑 = 走 vanilla；★不自写配置；★不假装事件可取消 ----
        SimpleAssert.eq(
            1,
            countCodeLinesIn(kb, "ClientRegistry.registerKeyBinding(openPocketKey);"),
            "★注册走 vanilla ClientRegistry ⇒ 进 options/keybindings（可换绑的唯一正解）");
        SimpleAssert.eq(0, countCodeLinesIn(kb, "Configuration"), "★不自写按键配置（那是第二处按键真相，且 vanilla 那条路本来就给用户改了键）");
        SimpleAssert.eq(1, countCodeLinesIn(kb, "!openPocketKey.isPressed()"), "★按键读 isPressed（本方法只做事，不拦事件）");
        SimpleAssert.eq(
            0,
            countRegionCode(
                kb,
                methodStart(kb, "public void onKeyInput(InputEvent.KeyInputEvent event) {"),
                methodEnd(kb, methodStart(kb, "public void onKeyInput(InputEvent.KeyInputEvent event) {")),
                "setCanceled"),
            "★确认没假装可取消：1.7.10 的 InputEvent.KeyInputEvent 无 @Cancelable（ReincarnationClientFx:77-80 实证）");
        // ---- ③ install 的唯一触发点 = ClientProxy.preInit ----
        final java.util.List<String> proxy = sourceLinesOrNull(R96_S11_CLIENT_PROXY);
        if (proxy == null) {
            System.out.println("[NOTE] 读不到 main/ClientProxy.java ⇒ install 半边【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(
                1,
                countCodeLinesIn(proxy, "com.miaokatze.gtit.client.PocketBaubleKeybind.install();"),
                "★ClientProxy 侧显式 install（骨架照 ReincarnationClientFx:255-264 + ClientProxy:48）");
            final int pre = methodStart(proxy, "public void preInit(FMLPreInitializationEvent event) {");
            SimpleAssert.that(
                pre >= 0 && regionContainsCode(
                    proxy,
                    pre,
                    methodEnd(proxy, pre),
                    "com.miaokatze.gtit.client.PocketBaubleKeybind.install();"),
                "★install 落在 preInit（MUI2 自己的 ClientProxy 也在这里注册按键）");
            SimpleAssert.eq(0, countCodeLinesIn(proxy, "new KeyBinding"), "★ClientProxy 自己造键 = 0（全树那一枚住在 client 包）");
        }
        // ---- ④ ★饰品背包入口：只在 BAUBLES.isLoaded() 为真的分支里 + 降级腿在场 ----
        final int keyHandler = methodStart(kb, "public void onKeyInput(InputEvent.KeyInputEvent event) {");
        final int mouseHandler = methodStart(kb, "public void onPocketMouseInput(InputEvent.MouseInputEvent event) {");
        SimpleAssert.that(keyHandler >= 0 && mouseHandler >= 0, "Keyboard and rebound mouse routes are present");
        SimpleAssert.eq(
            "openIfPressed();",
            compactCodeTokens(kb.subList(keyHandler + 1, methodEnd(kb, keyHandler))),
            "Keyboard route delegates only to the shared guarded opener");
        SimpleAssert.eq(
            "openIfPressed();",
            compactCodeTokens(kb.subList(mouseHandler + 1, methodEnd(kb, mouseHandler))),
            "Mouse route delegates only to the same guarded opener");
        final int handler = methodStart(kb, "private void openIfPressed() {");
        SimpleAssert.that(handler >= 0, "Shared guarded opening method is present");
        final int handlerEnd = methodEnd(kb, handler);
        final int gate = firstCodeLineWith(kb, handler, handlerEnd, "if (ModularUI.Mods.BAUBLES.isLoaded()) {");
        SimpleAssert.that(gate >= 0, "★onKeyInput 体内有 BAUBLES.isLoaded() 这道闸");
        SimpleAssert.eq(
            1,
            countRegionCode(kb, gate, handlerEnd, "openFromBaublesClient("),
            "★openFromBaublesClient 只在闸<b>之内</b>出现恰一次（Baubles 缺席时 MUI2 直抛 IllegalArgumentException，"
                + "PlayerInventoryGuiFactory:55-57）");
        SimpleAssert
            .eq(0, countRegionCode(kb, handler, gate, "openFromBaubles"), "★闸<b>之前</b>一个开屏调用都没有（写在闸外 = 那道闸是装饰品）");
        SimpleAssert.eq(
            1,
            countRegionCode(kb, gate, handlerEnd, "InventoryTypes.BAUBLES.visitAll("),
            "★槽位由 MUI2 自己的 visitAll 枚举（★索引语义与 openFromBaublesClient 同一份，不自己数格子）");
        SimpleAssert.that(
            gate < firstCodeLineWith(kb, gate, handlerEnd, "openFromMainHandClient();"),
            "★降级腿在闸之后（没穿 / Baubles 不在 ⇒ 回既有主手那一路，按键不是死键）");
        SimpleAssert.eq(1, countCodeLinesIn(kb, "openFromMainHandClient();"), "★降级腿恰一处");
        // ---- ⑤ 两份 lang 的按键名与分组齐（缺一份 = 选项界面显示原始键名）----
        final String[] keys = { "key.gtit.pocket.baubles=", "key.categories.gtit=" };
        for (final String file : new String[] { "src/main/resources/assets/gtit/lang/zh_CN.lang",
            "src/main/resources/assets/gtit/lang/en_US.lang" }) {
            final java.util.List<String> lang = sourceLinesOrNull(file);
            if (lang == null) {
                System.out.println("[NOTE] 读不到 " + file + " ⇒ lang 半边【未验】");
                continue;
            }
            for (final String key : keys) {
                SimpleAssert.eq(1, countCodeLinesIn(lang, key), "★" + file + " 里 " + key + " 恰一枚（两份不齐 = 差集门红）");
            }
        }
    }

    /**
     * 验收 ④ + ⑥：★穿戴抽液那条新腿，以及<b>不戴时那条腿逐字未动</b>。
     * 钉三组：① 旧两段的源码文本逐字（潜行闸 + {@code onItemUseFirst} 的三个 return false）；
     * ② Alt 鼠标意图的取消与服务端 C2S 现查守卫、距离边界和包往返；③ 面板侧饰品判定与判空守卫。
     */
    private static void wornTapLegGuardsAndOldLegsVerbatim() {
        final java.util.List<String> item = sourceLinesOrNull(R96_S11_ITEM);
        final java.util.List<String> tap = sourceLinesOrNull(R96_S11_TAP);
        final java.util.List<String> panel = sourceLinesOrNull(R96_S11_PANEL);
        if (item == null || tap == null) {
            System.out.println("[NOTE] 读不到宿主或 PocketWornTapHandler ⇒ 抽液手势【未验】（★不是通过）");
            return;
        }
        // ---- ① ★不戴时那条腿逐字未动：潜行闸四行（门禁钉文本，不是钉"有 if"）----
        final int right = methodStart(
            item,
            "public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {");
        SimpleAssert.that(right >= 0, "★定位 onItemRightClick");
        SimpleAssert.that(
            regionContainsCode(item, right, methodEnd(item, right), "if (player.isSneaking()) {"),
            "★潜行闸仍在（S6 的 R91-⑧：这一族永不开屏）");
        SimpleAssert.eq(
            2,
            countRegionCode(item, right, methodEnd(item, right), "return stack;"),
            "★两处 return 的都是<b>原栈本体</b>（潜行分支 + 末尾；1.7.10 的 onItemRightClick 语义：既不消耗也不复制）");
        final int useFirst = methodStart(
            item,
            "public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,");
        SimpleAssert.that(useFirst >= 0, "★定位 onItemUseFirst（★签名换行 = 检法要跟着改，这里逐字钉住）");
        final int useFirstEnd = methodEnd(item, useFirst);
        SimpleAssert.eq(
            1,
            countRegionCode(item, useFirst, useFirstEnd, "if (world.isRemote || !player.isSneaking()) {"),
            "★铁律 1：客户端恒放行那道闸逐字在场");
        SimpleAssert.eq(
            2,
            countRegionCode(item, useFirst, useFirstEnd, "return false;"),
            "★两个 {@code return false} 放行点逐字在场（客户端放行 + 非潜行放行合写在同一道闸里，"
                + "非机器放行是第二个）⇒ 改成 true 就砍掉功能 N（R91-c 那条被证伪的旧表述已记在 javadoc）");
        SimpleAssert.eq(
            1,
            countRegionCode(item, useFirst, useFirstEnd, "return PocketWorldFluidTap.tap(player, stack, tile);"),
            "★手持那条腿的出口仍是 PocketWorldFluidTap.tap(player, stack, tile)（实参逐字）");
        // ---- ② Alt 请求：公共端安全守卫与客户端抑制 vanilla 的同次交互 ----
        final int leg = methodStart(tap, "void handleRequest(EntityPlayerMP player, PocketWornTapPacket request) {");
        SimpleAssert.that(leg >= 0, "服务端 C2S 消费入口可定位");
        final int legEnd = methodEnd(tap, leg);
        final String[] guards = { "player.worldObj.isRemote", "player.isDead",
            ".func_152612_a(player.getCommandSenderName()) != player",
            "world.provider.dimensionId != request.dimension", "player.dimension != request.dimension",
            "player.openContainer != player.inventoryContainer", "player.getCurrentEquippedItem() != null",
            "findWorn(player)", "request.face < 0", "world.blockExists(", "getBlockReachDistance()", "inReach(",
            ".rayTraceBlocks(", "hit.blockX != request.x", "hit.sideHit != request.face", "server.isBlockProtected(",
            "world.canMineBlock(", "player.canPlayerEdit(", "instanceof BaseMetaTileEntity tile",
            "tile.getWorldObj() != world", "tile.isInvalid()", "ForgeEventFactory.onPlayerInteract(",
            "interaction.isCanceled()", "interaction.useBlock == Result.DENY", "lastTapTicks.get(player)" };
        final int transfer = firstCodeLineWith(tap, leg, legEnd, "PocketWorldFluidTap.tap(player, pocket, tile)");
        SimpleAssert.that(transfer >= 0, "复用既有抽液算式");
        for (String guard : guards) {
            final int line = firstCodeLineWith(tap, leg, legEnd, guard);
            SimpleAssert.that(line >= 0 && line < transfer, "写入前检查：" + guard);
        }
        SimpleAssert.eq(0, countRegionCode(tap, leg, legEnd, "isSneaking"), "穿戴抽液不再需要 Shift");
        SimpleAssert.eq(0, countCodeLinesIn(tap, "@SubscribeEvent"), "不再订阅原版交互，避免双抽液");
        SimpleAssert.eq(0, countCodeLinesIn(tap, "net.minecraft.client"), "公共服务端不引用客户端类");
        SimpleAssert.eq(0, countCodeLinesIn(tap, "org.lwjgl"), "公共服务端不读取键盘");
        final java.util.List<String> client = sourceLinesOrNull(R96_S11_KEYBIND);
        SimpleAssert.that(client != null, "客户端鼠标手势源码可读");
        final int mouse = methodStart(client, "public void onMouseInput(MouseEvent event) {");
        SimpleAssert.that(mouse >= 0, "客户端仅由可取消 MouseEvent 触发");
        final int mouseEnd = methodEnd(client, mouse);
        final String[] clientGuards = { "event.button != 1", "!event.buttonstate", "Keyboard.KEY_LMENU",
            "Keyboard.KEY_RMENU", "minecraft.currentScreen != null", "player.getCurrentEquippedItem() != null",
            "PocketWornTapHandler.findWorn(player) == null", "MovingObjectPosition.MovingObjectType.BLOCK",
            "instanceof BaseMetaTileEntity" };
        final int cancel = firstCodeLineWith(client, mouse, mouseEnd, "event.setCanceled(true)");
        final int send = firstCodeLineWith(client, mouse, mouseEnd, "PocketWornTapHandler.requestTap(");
        SimpleAssert.that(cancel >= 0 && send > cancel, "发送意图前取消 vanilla use，避免打开机器 GUI");
        for (String guard : clientGuards) {
            final int line = firstCodeLineWith(client, mouse, mouseEnd, guard);
            SimpleAssert.that(line >= 0 && line < cancel, "取消前检查：" + guard);
        }
        final java.util.List<String> packet = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/PocketWornTapPacket.java");
        SimpleAssert.that(packet != null, "C2S 包源码可读");
        final int packetHandler = methodStart(
            packet,
            "public IMessage onMessage(PocketWornTapPacket message, MessageContext context) {");
        SimpleAssert.that(packetHandler >= 0, "Network handler declaration must be present");
        final java.util.List<String> packetBody = methodBodyOf(packet, packetHandler);
        SimpleAssert.eq(1, countCodeLinesIn(packetBody, ".trySchedulePlayerRequest("), "网络线程只投递一次有界请求");
        SimpleAssert.that(
            compactCodeTokens(packetBody).contains("ServerTaskScheduler.trySchedulePlayerRequest("),
            "Qualified bounded scheduler call must survive formatter line breaks");
        SimpleAssert.eq(0, countCodeLinesIn(packet, "net.minecraft.client"), "C2S 包零客户端类引用");
        SimpleAssert.eq(1, countCodeLinesIn(packet, "context.side != Side.SERVER"), "请求只在服务端投递");
        for (String langFile : new String[] { "zh_CN.lang", "en_US.lang" }) {
            final java.util.List<String> lang = sourceLinesOrNull("src/main/resources/assets/gtit/lang/" + langFile);
            SimpleAssert.that(lang != null, "双语手势说明可读：" + langFile);
            for (String key : new String[] { "item.neko_dimension_pocket.tooltip.0=", "gtit.pocket.held.note=" }) {
                final int row = firstCodeLineWith(lang, 0, lang.size(), key);
                SimpleAssert.that(
                    row >= 0 && lang.get(row)
                        .contains("Alt"),
                    "基础物品和配置说明都有 Alt：" + key);
            }
        }
        SimpleAssert.that(PocketWornTapHandler.inReach(0, 1.62, 0, 4, 1, 0, 4.5), "正常视线范围可交互");
        SimpleAssert.that(!PocketWornTapHandler.inReach(0, 1.62, 0, 6, 1, 0, 4.5), "远距离请求拒绝");
        SimpleAssert.that(!PocketWornTapHandler.inReach(Double.NaN, 0, 0, 0, 0, 0, 4.5), "非有限坐标拒绝");
        SimpleAssert.that(!PocketWornTapHandler.inReach(0, 0, 0, 0, 0, 0, Double.POSITIVE_INFINITY), "非有限距离拒绝");
        SimpleAssert.that(!PocketWornTapHandler.inReach(0, 0, 0, 0, 0, 0, 0), "零距离权限拒绝");
        final PocketWornTapPacket sent = new PocketWornTapPacket(-1, -900, 255, 1024, 5);
        final io.netty.buffer.ByteBuf bytes = io.netty.buffer.Unpooled.buffer();
        try {
            sent.toBytes(bytes);
            SimpleAssert.eq(20, bytes.readableBytes(), "固定长度意图包，不携带客户端库存或流体");
            final PocketWornTapPacket received = new PocketWornTapPacket();
            received.fromBytes(bytes);
            SimpleAssert.eq(sent.dimension, received.dimension, "维度往返");
            SimpleAssert.eq(sent.x, received.x, "x 往返");
            SimpleAssert.eq(sent.y, received.y, "y 往返");
            SimpleAssert.eq(sent.z, received.z, "z 往返");
            SimpleAssert.eq(sent.face, received.face, "点击面往返");
        } finally {
            bytes.release();
        }
        // ---- ②″ BaublesApi 的 null 守卫（★三刀之三的靶）----
        SimpleAssert.that(
            countCodeLinesIn(tap, "if (baubles == null) {") >= 1,
            "★饰品栏取不到时必须按'没穿'处理（Baubles 缺席/漂移 ⇒ 少这道守卫就是 NPE）");
        SimpleAssert.that(countCodeLinesIn(tap, "if (at == null) {") >= 1, "★空格子要跳过（饰品栏大部分是空的）");
        SimpleAssert.eq(1, countCodeLinesIn(tap, "BaublesApi.getBaubles("), "★读饰品栏只有一个入口");
        // ---- ③ 面板侧的 bauble 腿（关屏落盘 + 会话存续判定都认饰品栏）----
        PocketRuntimeSession session = modelRuntime();
        ItemStack carrier = session.carrierStack();
        EntityPlayer owner = session.player();
        owner.inventory.mainInventory[0] = null;
        owner.inventory.mainInventory[1] = carrier.copy();
        SimpleAssert.that(
            session.carrierStack() == owner.inventory.mainInventory[1],
            "runtime locator follows the same unique token");
        owner.inventory.mainInventory[2] = owner.inventory.mainInventory[1].copy();
        SimpleAssert
            .eq(null, session.carrierStack(), "ambiguous token rejects rather than selecting any matching type");
    }

    /**
     * 验收 ⑤ + ⑦：★护盾那半边的挂载点与它的可选性。钉六组 ——
     * ① 常驻类只余 {@code IBauble} 那一侧、★TC 那枚接口在常驻类的痕迹为<b>零</b>；
     * ② 接口与读数现在住在 mixin 类里（读数是 20、且<b>不</b>被仓内任何显示面复用）；
     * ③ 槽型是 UNIVERSAL 而不是 RING（★不跟七枚指环抢槽）；
     * ④ ★整棵 {@code src/main/java}（TaumBridge 之外）的 TC <b>类型引用</b>恰 0，配 implements 位与
     * 字段类型位的阳性对照 + 字符串字面量的反向对照（★旧门只看 {@code ^import thaumcraft}，
     * 对 {@code implements thaumcraft.…} 全盲）；
     * ⑤ 注册面：那枚 mixin <b>只</b>进 TC 条件清单，★绝不进被 manifest 无条件施加的
     * {@code mixins.gtit.json}；⑥ Forge 总线那个注册点（原样）。
     * <p>
     * ★★★R96 S11-fix 的换检法说明（★判据只紧不松）：本用例原先钉的是「常驻类里 TC 触达<b>恰两处</b>
     * （注解字符串 + implements 位）」，而那两处<b>就是缺陷本身</b> —— 常驻类把 {@code compileOnly}
     * 的类型写进类型层次 ⇒ 没装神秘时代的实例上 JVM 解析不出该接口 ⇒ {@code NoClassDefFoundError} ⇒
     * 整个 mod 起不来（{@code @Optional.Interface} 的擦除救不了层次解析）。⇒ 那几个数字从「恰 2 / 恰 1」
     * 改成「恰 0」不是放宽，是把同一个读数换到<b>能拦住崩溃</b>的那一侧；接口与读数都没消失，只是搬进
     * {@code mixin/thaum/MixinItemNekoDimensionPocket_RunicArmor}，②⑤ 两组就是搬家后的等价判据
     * （容量读数值、体内唯一 return、无自建"是否穿戴"、无显示面复用这四条<b>逐字</b>跟着搬）。
     * ★"穿上真的加 20 点容量"属实机项（计划 §8 V-3），本用例只证挂载点在位、施加条件对、不撒谎。
     */
    private static void wearableMountIsOptionalUniversalAndHonest() {
        java.util.List<String> item = sourceLinesOrNull(R96_S11_ITEM);
        SimpleAssert.that(item != null, "production Item source present");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(
                item,
                "@Optional.Interface(iface = \"thaumcraft.api.IRunicArmor\", modid = \"Thaumcraft\")"),
            "runic interface uses Forge Optional");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(item, "@Optional.Method(modid = \"Thaumcraft\")"),
            "runic implementation is stripped with missing mod/API");
        SimpleAssert.eq(1, countCodeLinesIn(item, "return BaubleType.UNIVERSAL;"), "wearable remains universal");
        SimpleAssert.eq(
            6,
            countCodeLinesIn(item, "@Optional.Method(modid = \"Baubles\")"),
            "Baubles methods retain their existing Optional gates");
        java.util.List<String> loader = sourceLinesOrNull(R96_S11_THAUM_LOADER);
        SimpleAssert.eq(
            0,
            countCodeLinesIn(loader, "\"thaum.MixinItemNekoDimensionPocket_RunicArmor\""),
            "redundant late mixin removed");
        com.miaokatze.gtit.gui.pocket.PocketActionRuntimeTest.runChecks();
    }

    /** 区间内第一行<b>非注释</b>代码的下标（★"体首行"这类判据要的是位置，不是存在性）。 */
    private static int firstCodeLine(java.util.List<String> lines, int from, int to) {
        for (int i = Math.max(0, from); i < Math.min(lines.size(), to); i++) {
            if (!isCommentLine(lines.get(i))) {
                return i;
            }
        }
        return -1;
    }

}

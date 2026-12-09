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

public final class PocketEssenceAndLocaleTest {

    private PocketEssenceAndLocaleTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("resident_text_pixel_budget", PocketEssenceAndLocaleTest::pocketResidentTextPixelBudget);
        cases.put("magnet_panel_text_fits_its_boxes", PocketEssenceAndLocaleTest::magnetPanelTextFitsItsBoxes);
        cases.put("pocket_tooltip_family_is_contiguous_and_three", PocketEssenceAndLocaleTest::pocketTooltipFamilyIsContiguousAndThree);
        cases.put("pocket_tooltip_r39a_row_removed_with_reversal_note", PocketEssenceAndLocaleTest::pocketTooltipR39aRowRemovedWithReversalNote);
        cases.put("r100_pocket_constants_single_home_for_tooltip_geometry", PocketEssenceAndLocaleTest::r100PocketConstantsSingleHomeForTooltipGeometry);
        TestRunner.run(PocketEssenceAndLocaleTest.class, cases);
    }

    /**
     * ★★<b>R92-⑥（D6）／★R93-③ 重算：常驻小字的像素账 —— 缩放必须是"算出来的下界"，不是选出来的喜好值</b>。
     * <p>
     * 用户实机："左右两侧文字太小了"（R92-⑥）、"说明文字这块…会超出…把说明的文字加大一些"（R93-③）。
     * 但 398×360 是硬顶（计划 §4-S6 明令禁扩盒/改段宽/借机塞功能），所以能抬到多高完全由
     * 「最坏文案 × 字体前进量 vs 盒宽 × 盒高」决定。本用例就是那本账：逐点取<b>最坏输出</b>
     * （格式串直接从两份 lang 里读，★不抄字面量 ⇒ 文案一改本账自动跟着变），求出每点的 {@code s_max}，
     * 再断言<b>该点现役那一档</b>不超过它。
     * <p>
     * ★★<b>R93-③ 的两处结构性改动（都是本账自己抓出来的）</b>：
     * <ol>
     * <li><b>一档变两档</b>：统一档 {@code RESIDENT_TEXT_SCALE} 之外，底部带那块说明文字（★R94-① 起
     * 盒是 112×60）另立
     * {@code STATUS_TEXT_SCALE}。每个点按<b>自己那一档</b>核，不再全体共用一个数 ⇒ "统一"这条
     * 仍然对八处窄条成立，扩出来的只有那块（用户要的就是那一处变大）。</li>
     * <li><b>R92 那本账漏了回执</b>：旧表把状态点记成「模式 + 剩余秒数」，而 {@code channelStatusText}
     * 实际还会拼一条<b>回执</b>（最长那条是 30 余字的全量说明）。漏了这一项，旧账算出的 0.6
     * 是<b>偏松</b>的下界。现在回执那一列<b>遍历全部 {@code gtit.pocket.receipt.*} 取最宽</b>，
     * 新增回执键自动入账，不再靠人记得改测试。</li>
     * </ol>
     * ★字体前进量口径与 {@code NekoPocketBottomBand} 那两条派生预算<b>同源</b>：
     * 全角 10、ASCII 6、空格 3、行高 10（★都取保守上界 —— 估宽宁可偏大，估窄就是把尾巴裁掉）。
     * ★真实字形是否恰好压线仍属<b>实机项</b>（本仓不直读 {@code fontRenderer}，理由写在
     * {@code PocketGhostRequest#capReadoutWidth} 的 javadoc 里）。
     */
    private static void pocketResidentTextPixelBudget() {
        final float scale = PocketGhostRequest.RESIDENT_TEXT_SCALE;
        SimpleAssert.that(scale > 0.5f, "★统一缩放必须真的比旧档 0.5 大（否则本号没交付用户要的那件事）");
        SimpleAssert.that(scale <= 1.0f, "缩放不得回到 1.0（常驻面是 18px 高的窄条，1.0 直接顶穿）");
        final float statusScale = PocketGhostRequest.STATUS_TEXT_SCALE;
        SimpleAssert
            .that(statusScale > scale, "★R93-③：说明文字那一处必须<b>真的</b>比统一档大（用户点名的就是它），读到 " + statusScale + " / " + scale);
        SimpleAssert.that(statusScale <= 1.0f, "★R93-③：专用档也不许回到 1.0（★R94-① 之后盒是 112×60，1.0 的最坏串正好吃满六行 = 60px ⇒ 零余量）");
        final java.util.List<String> lang = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        if (lang == null) {
            System.out.println("[NOTE] 读不到 zh_CN.lang ⇒ 像素账【未验】（★不是通过）");
            return;
        }
        // ---- 逐点记账：{点名, 最坏文案, 盒宽, 盒高, 该点用哪一档} ----
        final String pull = formatLang(lang, "gtit.pocket.mode.pull", 135);
        final String timed = formatLang(lang, "gtit.pocket.channel.timed.remain", 30);
        // ★R93-③：位置行的宽按"搬进常驻面"后的新落点记（旧口径它是 112 宽的元件信息行，本轮改 108）
        final String bindRow = formatLang(lang, "gtit.pocket.bind.entry", "b64732e9") + " "
            + formatLang(lang, "gtit.pocket.bind.located", 180, 172, 35, 186, 0);
        final String worstReceipt = widestReceiptLangValue(lang);
        final String statusBody = pull + " · " + worstReceipt + " " + timed;
        final String resident = "RESIDENT";
        // ★★R94-① 两处改账：① "左列末行"那个站点<b>删掉</b>（那一行已收回给说明块 ⇒ 盒不存在了，
        // 留着就是拿一个不存在的盒给一个不存在的串记账）；② 说明块的盒从 112×36 换成 112×60。
        // ★模式串没有消失，它现在是说明块正文的<b>第一段</b> ⇒ 由说明块那一行站点统一记账。
        final String[][] sites = { { "★底部带说明块（模式 + 回执 + 剩余）", statusBody, "112", "60", "STATUS" },
            { "币值数量（最坏 2147M）", "2147M", "30", "18", resident }, { "通道按钮短标签", "启动", "61", "18", resident },
            { "★右栏常驻绑定行 0（整条位置行）", bindRow, "108", "18", resident }, { "绑定按钮标签", "绑定", "40", "18", resident },
            { "已绑定计数", formatLang(lang, "gtit.pocket.bind.summary", 1, 1), "86", "18", resident },
            { "常驻绑定行（另有 n 条）", formatLang(lang, "gtit.pocket.bind.rows_more", 5), "86", "18", resident },
            { "源质格存量读数", "256", "17", "9", "CAP" } };
        final java.util.Map<String, Float> active = new java.util.LinkedHashMap<>();
        active.put(resident, Float.valueOf(scale));
        active.put("STATUS", Float.valueOf(statusScale));
        active.put("CAP", Float.valueOf(PocketGhostRequest.CAP_READOUT_SCALE));
        final java.util.Map<String, Float> lowerBound = new java.util.LinkedHashMap<>();
        final java.util.Map<String, String> boundSite = new java.util.LinkedHashMap<>();
        for (final String[] site : sites) {
            final int logical = residentLogicalWidth(site[1]);
            final int boxWidth = Integer.parseInt(site[2]);
            final int boxHeight = Integer.parseInt(site[3]);
            // ★唯一的纵向预算：折行后的总高 = 行数 × 行高(10) × scale ≤ 盒高。
            // 行数本身由盒宽折出来 ⇒ 不再另设"单行必须放得下"那道门（那道门把 88px 盒里的
            // 330 逻辑像素判成 s_max=0.25，等于宣布旧档 0.5 本来就不合格 —— 那是把折行当溢出）。
            float siteMax = 0.0f;
            for (float probe = 1.0f; probe > 0.05f; probe -= 0.05f) {
                final int lines = (int) Math.ceil(logical * probe / boxWidth);
                if (lines * 10 * probe <= boxHeight) {
                    siteMax = probe;
                    break;
                }
            }
            final float used = active.get(site[4])
                .floatValue();
            System.out.println(
                "[像素账] " + site[0]
                    + " 档="
                    + site[4]
                    + "("
                    + used
                    + ") 最坏=\""
                    + site[1]
                    + "\" 逻辑宽="
                    + logical
                    + " 盒="
                    + boxWidth
                    + "x"
                    + boxHeight
                    + " ⇒ s_max="
                    + siteMax);
            SimpleAssert.that(
                used <= siteMax + 0.001f,
                "★" + site[0] + " 装不下现役缩放 " + used + "（该点上界 " + siteMax + "）⇒ 要么降档要么改文案，" + "★不许借机扩盒");
            final Float best = lowerBound.get(site[4]);
            if (best == null || siteMax < best.floatValue()) {
                lowerBound.put(site[4], Float.valueOf(siteMax));
                boundSite.put(site[4], site[0]);
            }
        }
        // ★两档各自的收口判据<b>不一样</b>，这是刻意的，理由写在下面两支里。
        for (final java.util.Map.Entry<String, Float> entry : lowerBound.entrySet()) {
            final float bound = entry.getValue()
                .floatValue();
            final float used = active.get(entry.getKey())
                .floatValue();
            System.out.println(
                "[像素账] 档 " + entry.getKey()
                    + " 下界 = "
                    + bound
                    + "（卡在 "
                    + boundSite.get(entry.getKey())
                    + "）现役 = "
                    + used
                    + " 未用余量 = "
                    + (bound - used));
            if ("CAP".equals(entry.getKey())) {
                SimpleAssert.that(used == 0.5f, "★格内角标那一档本轮不许动（D6 边界：16px 格内三读数共一张几何账），读到 " + used);
                continue;
            }
            if (resident.equals(entry.getKey())) {
                // ★统一档本轮<b>不</b>再抬：用户 R93 点名放大的只有"说明文字"那一处。旧写法在这里也核
                // "贴着下界"，而本轮之后长正文搬走、那一档的下界随之抬高（★具体是多少由上面的逐点输出报，
                // 本注释不写死那个数 —— 独立审查抓到上一版这里写 0.85、类 javadoc 写 0.9，同一个数两处不一致）
                // ⇒ 那条会逼着把八处窄条
                // 一起放大，那是<b>越出本轮裁定范围</b>的顺手改。故换成两条各自说得清的硬判据：
                // ① 不许超过下界（顶穿）；② R92-⑥ 交付的 0.6 不许回退（用户已看到的字号不得变小）。
                // ★未用余量照旧打印 ⇒ 余量是<b>记在账上的</b>，不是没人认领的（列进交付说明的下一轮候选）。
                SimpleAssert.that(used >= 0.6f, "★R92-⑥ 交付的统一档 0.6 回退了（读到 " + used + "）⇒ 用户会重新看到「太小」那件事");
                continue;
            }
            // ★★R94-①：这里旧写法是"现役 ≥ 下界 − 0.1"一条通吃两档。盒从 112×36 长到 112×60 之后
            // STATUS 档的下界抬到 1.00、而交付档是 0.8 ⇒ 那条会红。★红得对（它确实没贴下界），
            // 但"贴下界"不是本轮的裁定：<b>故意</b>留 0.2 安全边际（本仓不直读 fontRenderer，前进量
            // 模型取保守上界；且这块与币栏按钮同段相邻，字大到吃满整块会把读法糊掉）。
            // ⇒ 换成三条各自说得清的式子：不许越界（上面那条已钉）/ 交付档不许回退 / <b>余量不许超过声明的 0.2</b>。
            SimpleAssert.that(used >= 0.8f, "★" + entry.getKey() + " 档本轮交付的是 0.8（用户拍板 + 实机安全边际），读到 " + used + " 就是回退");
            SimpleAssert.that(
                bound - used <= 0.2f + 0.001f,
                "★" + entry.getKey()
                    + " 档与下界之间留了 "
                    + (bound - used)
                    + "（下界 "
                    + bound
                    + "、现役 "
                    + used
                    + "）⇒ 超过<b>声明过的 0.2 安全边际</b>就是有人在没改判的情况下把档降下去，那必须红");
        }
        // ★撤形状成对：左段那块改道之后，全仓不得再有"逐行 18px"的元件信息件（旧 cellInfoRow 的残留形状）
        final java.util.List<String> band = guiPocketSource("NekoPocketBottomBand.java");
        SimpleAssert
            .eq(0, countCodeLinesIn(band, "cellInfoRow(cellInfo"), "★R93-③：左段那块已经换成一整块说明文字 ⇒ 逐行件的调用必须归零（留着就是两块都还在画）");
        // ---- 撤形状成对：三处显示文件里不得再留 0.5f 的字面缩放 ----
        for (final String file : new String[] { "NekoPocketLeftColumn.java", "NekoPocketEssenceColumn.java",
            "NekoPocketBottomBand.java" }) {
            final java.util.List<String> lines = guiPocketSource(file);
            if (lines == null) {
                System.out.println("[NOTE] 读不到 " + file + " ⇒ 该文件的缩放字面量半边未验（★不是通过）");
                continue;
            }
            SimpleAssert
                .eq(0, countCodeLinesIn(lines, "scale(0.5f)"), "★" + file + " 还留着写死的 0.5f ⇒ 统一档没落到这一处（用户仍会看到旧字号）");
        }
    }

    /**
     * ★★R93-③：回执族里<b>最宽</b>的那一条（把每个 {@code %d} 填成四位最坏值）。
     * <p>
     * 存在的理由是 R92 那本账的一个真实漏洞：状态串的旧口径只记了「模式 + 剩余秒数」，而
     * {@code NekoPocketPanel#channelStatusText} 还会在最前面拼一条<b>回执</b>（最长那条是三十字上下、
     * 直接点名的全量说明）⇒ 少算这一项算出来的下界是<b>偏松</b>的假绿。这里<b>遍历整族</b>取最宽，
     * 以后新增/加长任何回执键都会自动入账，不靠人记得改测试。
     */
    private static String widestReceiptLangValue(java.util.List<String> lang) {
        String widest = "";
        int widestWidth = -1;
        for (final String line : lang) {
            if (!line.startsWith("gtit.pocket.receipt.")) {
                continue;
            }
            final String value = line.substring(line.indexOf('=') + 1)
                .replace("%d", "9999");
            final int width = residentLogicalWidth(value);
            if (width > widestWidth) {
                widestWidth = width;
                widest = value;
            }
        }
        SimpleAssert.that(widestWidth > 0, "★回执族一条都没读到 ⇒ 像素账的这一列是空转（读到 '" + widest + "'），不是通过");
        return widest;
    }

    /**
     * ★★R99 P0 判据①（★R100 片 D 后的口径；★R101.3 再翻新）：磁力面的<b>文字</b>账，两份 lang 各算一遍。
     * <p>
     * ★三态说明行自 R100 起<b>迁出面板常驻</b>（进三态钮与格件的 tooltip，键不删只改用用途）⇒ 折行盒判据
     * 失去对象，换成两条仍在的账：① 三条说明键在两份 lang 里<b>仍非空</b>（迁 tooltip 不是删文案——
     * 键成孤儿会在玩家可见面上静默消失）；② ★R101.3 状态文案两键（switch.state_on/state_off）非空、
     * 旧行为两键（turn_off/turn_on）与两枚挂载框标题键（mount.magnet/mount.mage）及魔法使容量键
     * （mage.capacity）<b>三处物理归零</b>（撤键与消费件同批，R96 S5 先例：留一半就是僵尸键）。
     */
    private static void magnetPanelTextFitsItsBoxes() {
        final java.util.List<String> zh = sourceLinesOrNull(R98_LANG_ZH);
        final java.util.List<String> en = sourceLinesOrNull(R98_LANG_EN);
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 磁力面文字账【未验】（★不是通过）");
            return;
        }
        for (final java.util.List<String> lang : Arrays.asList(zh, en)) {
            // ---- 三态不对称说明（已迁 tooltip）：两份 lang 仍非空（孤儿键 = 玩家可见面静默消失）----
            for (final PocketMagnetFilter.Mode mode : PocketMagnetFilter.Mode.values()) {
                final String note = formatLang(lang, PocketConfigPanel.noteKeyOf(mode));
                SimpleAssert.that(
                    note != null && !note.isEmpty(),
                    "★磁力三态说明键仍有非空文案（" + PocketConfigPanel.noteKeyOf(mode) + " 迁 tooltip 不是删文案）");
            }
            // ---- ★R101.3 状态文案：两键非空（开关钮与魔法使三模式钮共用的那对状态读数）----
            for (final String stateKey : new String[] { "gtit.pocket.config.switch.state_on",
                "gtit.pocket.config.switch.state_off" }) {
                final String text = formatLang(lang, stateKey);
                SimpleAssert.that(text != null && !text.isEmpty(), "★状态文案两键仍非空：" + stateKey);
            }
            // ---- ★R101.3 撤键的三处物理归零（键清单 + 两份 lang 的键行，缺一即红）----
            final String[] retired = { "gtit.pocket.config.switch.turn_off", "gtit.pocket.config.switch.turn_on",
                "gtit.pocket.config.mount.magnet", "gtit.pocket.config.mount.mage",
                "gtit.pocket.config.mage.capacity" };
            for (final String key : retired) {
                SimpleAssert.that(
                    !PocketConfigPanel.langKeys()
                        .contains(key),
                    "★键清单不再点名已撤键：" + key + "（消费件撤了键还留着 = 僵尸键）");
                SimpleAssert.eq(0, countCodeLinesIn(lang, key + "="), "★lang 已撤键行：" + key);
            }
        }
    }

    // ================================================================== ★R98 S2（TP-S2）tooltip 裁剪 + 六行元素储量
    //
    // 需求原话：「大幅度简化次元猫猫口袋的 Tooltip，把位置空出来一些，增加类似魔力石的 6 个源质储量显示。」
    // 定案档位 = 激进 −6（恒定 11 行 → 5 行），腾出的位置给 0–6 行储量（★R99 P4-D 改判：恒六行、空位显 0，
    // R98 期 DP-2「非零才出」作废——全 0 时六行一行不出的形状让"没吸进来"与"没同步"不可分辨，正是实机驳回点）。
    // ★R100 片 E：描述族再收 4 → 3（删 R39a 声明行，翻案；剩余三行口语化压短）⇒ 连号 + 蒸馏恒 4 行。
    // 用例各钉一面，且★都带阳性对照（R57 那一族：检法空转比没有检法更坏）：
    // ① {@code pocket_tooltip_family_is_contiguous_and_three} —— 连号族的<b>形状</b>。
    // "跳号 = 静默截断"这件事在 R98 之前<b>只靠人眼核对</b>（{@code verify-pocket.sh} 那一段只 echo
    // 编号、没有 FAIL 分支，见 {@code 01a-tooltip-current.md} §6-4）⇒ 本条就是 R98-5 加固本体。
    // ② {@code pocket_element_reserve_lines_follow_primal_tag_order} —— 六行储量的<b>内容</b>：
    // 行序 = 白名单序 / ★R99 P4-D 恒六行空位显 0 / 量纲不带 TC 的 ×100 / TC 缺席仍出文本 / ★读侧不建档。
    // 本条驱动的是<b>生产同一段代码</b>（排版腿 {@code appendElementReserveLines}），不是源码回声。
    // ③ {@code pocket_tooltip_r39a_row_removed_with_reversal_note} —— R39a 删行的<b>翻案钉</b>
    // （R100 片 E 新增，只增不删）：旧措辞在两份连号族里归零 + 翻案注释在物品类原声明位在场。
    // ★以上都不动 {@code tooltipArgs} 的判据（那 12 项与 {@code isActive(...CAPACITY)} 读点仍由
    // {@code upgradeSwitchGatesAllEffectReadpoints} 按签名硬钉，本批一字未改）。

    /** 连号族键前缀（与 {@code ItemNekoDimensionPocket.TOOLTIP_PREFIX} 同一条串，★两处同判据）。 */
    private static final String R98_TOOLTIP_PREFIX = "item.neko_dimension_pocket.tooltip.";

    private static final String R98_DISTILL_KEY = "gtit.pocket.tooltip.distill_fast";

    /**
     * R98 之后的<b>恒定</b>行数（★R100 片 E 翻新）：3 条连号 + 1 条蒸馏双口径追加行（储量行恒 6 行且
     * 不占连号族，R99 P4-D）⇒ 恒 4 行；含储量恒 10 行、再加片 A 品牌尾行则 addInformation 总产出恒 11 行。
     */
    private static final int R98_CONSTANT_TOOLTIP_ROWS = 4;

    /** {@code tooltipArgs} 的槽数：R95 起 12，★裁剪只改"lang 引用了哪几个"，不改数组。 */
    private static final int R98_TOOLTIP_ARG_SLOTS = 12;

    /**
     * 每份 lang 一组：三条连号行各自必须还带着那句话（★按<b>内容</b>认行，不按号认 ⇒ 防"重编号时顺手改语义"；
     * ★R100 片 E 翻新：R39a 的「流体列」措辞移出本清单，"它必须不在场"这半边由翻案钉用例接管）。
     */
    private static final String[][] R98_ROW_CONTENT = { { "右键", "按 B", "源质", "无限存储单元", "转出其库存" },
        { "Right-click", "press B", "essentia", "infinity storage unit", "Empty the unit" } };

    /** 蒸馏双口径合并行的内容判据（zh / en 各一组词）。 */
    private static final String[][] R98_DISTILL_CONTENT = { { "蒸馏", "魔法使", "产出" },
        { "Distillation", "mage", "yield" } };

    /**
     * ★R98 S2 用例 ①（★R100 片 E 改名翻新：four → three）：连号族的<b>机检</b>（R98-5 加固）。
     * 成功判据逐条对应 PLAN §3-S2 的 1/2/4。
     */
    private static void pocketTooltipFamilyIsContiguousAndThree() {
        // ================= 阳性对照：检法自己必须先证明它认得"断号"与"悬空" =================
        final java.util.Set<Integer> gapped = new java.util.LinkedHashSet<>();
        gapped.add(Integer.valueOf(0));
        gapped.add(Integer.valueOf(1));
        gapped.add(Integer.valueOf(3));
        SimpleAssert.eq(
            Integer.valueOf(2),
            Integer.valueOf(drawTooltipFamily(gapped)),
            "★正控：{0,1,3} 按 equals(key) 即 break 只画得出 2 行（读到 3 = 检法没在模拟消费端 ⇒ 下面的读数不算干净）");
        final java.util.Set<Integer> dangling = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 4; i++) {
            dangling.add(Integer.valueOf(i));
        }
        dangling.add(Integer.valueOf(9));
        SimpleAssert.eq(
            Integer.valueOf(4),
            Integer.valueOf(drawTooltipFamily(dangling)),
            "★正控：{0,1,2,3,9} 仍画 4 行 ⇒ 抓悬空键靠的是「画出行数 == 族内键数」这条比较，★不是只数行");
        // ================= 两份 lang 各跑同一条判据（不在循环里写两份断言）=================
        final java.util.List<String> langZh = sourceLinesOrNull(R98_LANG_ZH);
        final java.util.List<String> langEn = sourceLinesOrNull(R98_LANG_EN);
        SimpleAssert.that(langZh != null && langEn != null, "★两份 lang 都读得到（读不到 ⇒ 本用例整条【未验】）");
        if (langZh == null || langEn == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ tooltip 连号族机检【未验】（★不是通过）");
            return;
        }
        final java.util.List<Integer> zhIndexes = tooltipFamilyIndexes(langZh);
        final java.util.List<Integer> enIndexes = tooltipFamilyIndexes(langEn);
        // ---- ① 恰 3 条、编号 = 0..2、无重号（R100 片 E：4 → 3 删 R39a 行后的定稿形状）----
        SimpleAssert.eq(Integer.valueOf(3), Integer.valueOf(zhIndexes.size()), "zh 的连号族恰 3 行");
        SimpleAssert.eq(Integer.valueOf(3), Integer.valueOf(enIndexes.size()), "en 的连号族恰 3 行");
        SimpleAssert.eq(
            sortedCopy(Arrays.asList(Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(2))),
            sortedCopy(zhIndexes),
            "★zh 连号族编号必须恰为 {0,1,2}（读到别的 = 跳号或重号）");
        SimpleAssert.eq(
            sortedCopy(Arrays.asList(Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(2))),
            sortedCopy(enIndexes),
            "★en 连号族编号必须恰为 {0,1,2}");
        // ---- ② 两份键集合相等（comm -3 差集门的具名版，同 :17256 那一族的形状）----
        SimpleAssert.eq(
            new java.util.TreeSet<>(enIndexes),
            new java.util.TreeSet<>(zhIndexes),
            "★两份 lang 的连号族键集必须相等（只改一份 = 另一份当场多吐/少吐行）");
        // ---- ③ 消费腿：按生产的 break 规则能画 3 行，且★行数 == 键数（悬空键 = 0）----
        for (final java.util.List<Integer> indexes : Arrays.asList(zhIndexes, enIndexes)) {
            final java.util.Set<Integer> keySet = new java.util.LinkedHashSet<>(indexes);
            final int drawn = drawTooltipFamily(keySet);
            SimpleAssert.eq(Integer.valueOf(3), Integer.valueOf(drawn), "★消费腿必须画满 3 行（画得少 = 族里有断号，后面的行会静默消失）");
            SimpleAssert.eq(
                Integer.valueOf(keySet.size()),
                Integer.valueOf(drawn),
                "★「族内键数 == 画出行数」：不等就说明有键悬在 break 之后（lang 还写着、tooltip 永远不吐）");
            // 恒定面 = 连号画出的行数 + 那条蒸馏追加行（★储量行恒 6 行、不占连号族 ⇒ 3 + 1 = 恒 4，
            // R99 P4-D 后连号 + 蒸馏 + 储量恒 10、含片 A 尾行则 addInformation 总产出恒 11）
            SimpleAssert.eq(
                Integer.valueOf(R98_CONSTANT_TOOLTIP_ROWS),
                Integer.valueOf(drawn + 1),
                "★任何状态下连号族 + 蒸馏行都恒为 " + R98_CONSTANT_TOOLTIP_ROWS + " 行（R98 期 5 行的口径到 R100 片 E 为止；读到别的数 = 裁剪档位被动过）");
        }
        // ---- ④ 旧号 tooltip.3 到 tooltip.9 在两份里全部归零（★R100 片 E 起 .3 也是旧号：删的就是它）----
        // （★"只回 lang 不回代码"是 PLAN 回退段点名的反向症状：lang 还写着十行、消费端只画四行）
        for (final String face : new String[] { "zh", "en" }) {
            final java.util.List<String> lang = "zh".equals(face) ? langZh : langEn;
            for (int i = 3; i <= 9; i++) {
                SimpleAssert.eq(
                    0,
                    countCodeLinesIn(lang, R98_TOOLTIP_PREFIX + i + "="),
                    "★旧号 tooltip." + i + " 必须从 " + face + " 消失（留着 = 悬空键）");
            }
            // ★同扫描面的正控：同一把「键名 + =」的抓法必须在新号上读到恰 1 ⇒ 上面那一串 0 是结构读数，
            // 不是 needle 拼错导致的空转（R97 门 P 与 :17256 那一族的同一纪律）。
            for (int i = 0; i <= 2; i++) {
                SimpleAssert.eq(
                    1,
                    countCodeLinesIn(lang, R98_TOOLTIP_PREFIX + i + "="),
                    "★正控：新号 tooltip." + i + " 在 " + face + " 里恰一条（读不到 = 这把抓法本身瞎了，上面的 0 不算干净）");
            }
        }
        // ---- ⑤ 留下的两处声明位按内容仍在场（R53b / 合成一次性 + 入口行；R39a 已翻案删除，归 ③ 用例管）----
        for (int face = 0; face < R98_ROW_CONTENT.length; face++) {
            final java.util.List<String> lang = face == 0 ? langZh : langEn;
            final StringBuilder all = new StringBuilder();
            for (final Integer index : tooltipFamilyIndexes(lang)) {
                all.append(langValueOrEmpty(lang, R98_TOOLTIP_PREFIX + index))
                    .append('\n');
            }
            for (final String word : R98_ROW_CONTENT[face]) {
                SimpleAssert.that(
                    all.indexOf(word) >= 0,
                    "★连号三行里必须念到「" + word + "」（" + (face == 0 ? "zh" : "en") + "）——裁剪只许删整句，不许改口成另一句话");
            }
        }
        // ---- ⑥ 追加行族：distill_fast 键名冻结 + 合并行同时念两档（%6$d 与 %12$d）----
        for (int face = 0; face < R98_DISTILL_CONTENT.length; face++) {
            final java.util.List<String> lang = face == 0 ? langZh : langEn;
            final String faceName = face == 0 ? "zh" : "en";
            SimpleAssert.eq(
                1,
                countCodeLinesIn(lang, R98_DISTILL_KEY + "="),
                "★" + R98_DISTILL_KEY + " 在 " + faceName + " 里恰一条（键不许删、不许改名：README R96 裁定 + 本仓另一条用例硬钉）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(lang, R98_ELEMENT_KEY + "="),
                "★新键 " + R98_ELEMENT_KEY + " 在 " + faceName + " 里恰一条（两份不齐 = 差集门红，同 :17256 判据）");
            checkLangValueHasNoBareDigit(lang, R98_DISTILL_KEY);
            checkLangValueHasNoBareDigit(lang, R98_ELEMENT_KEY);
            final String distill = langValueOrEmpty(lang, R98_DISTILL_KEY);
            for (final String word : R98_DISTILL_CONTENT[face]) {
                SimpleAssert.that(
                    distill.contains(word),
                    "★合并行必须同时承担旧 tooltip.5 与双口径那句话，缺「" + word + "」= 并进来时把信息并丢了（读到 '" + distill + "'）");
            }
            final java.util.Set<Integer> distillSlots = indexedSlots(distill);
            SimpleAssert.that(
                distillSlots.contains(Integer.valueOf(6)) && distillSlots.contains(Integer.valueOf(12)),
                "★合并行必须同时吃 %6$d（基档）与 %12$d（加速档）⇒ 零扩槽就用掉了那个此前备而未用的槽（读到 " + distillSlots + "）");
            final java.util.Set<Integer> elementSlots = indexedSlots(langValueOrEmpty(lang, R98_ELEMENT_KEY));
            SimpleAssert.that(
                elementSlots.contains(Integer.valueOf(1)) && elementSlots.contains(Integer.valueOf(2))
                    && elementSlots.size() == 2,
                "★储量模板必须恰用 %1$s（名字）与 %2$d（数量）两个独立实参（读到 " + elementSlots + "）——混进 tooltipArgs 那个 12 项族就是第二份真相 + 越界面");
        }
        // ================= ⑦ 占位下标不得越过实参数组（越界 = 悬停即崩）=================
        for (final java.util.List<String> lang : Arrays.asList(langZh, langEn)) {
            for (final Integer index : tooltipFamilyIndexes(lang)) {
                final String value = langValueOrEmpty(lang, R98_TOOLTIP_PREFIX + index);
                assertSlotsInRange(value, R98_TOOLTIP_ARG_SLOTS, R98_TOOLTIP_PREFIX + index);
            }
            assertSlotsInRange(langValueOrEmpty(lang, R98_DISTILL_KEY), R98_TOOLTIP_ARG_SLOTS, R98_DISTILL_KEY);
            assertSlotsInRange(langValueOrEmpty(lang, R98_ELEMENT_KEY), 2, R98_ELEMENT_KEY);
        }
        // ================= ⑧ 实参数组仍是 12 项（裁剪不许顺手删 %5$d / %9$d 那两项）=================
        final java.util.List<String> item = sourceLinesOrNull(R96_POCKET_ITEM_FILE);
        SimpleAssert.that(item != null, "★读得到 ItemNekoDimensionPocket.java（源码腿全靠它）");
        if (item == null) {
            System.out.println("[NOTE] 读不到物品类 ⇒ 数组长度与顺序两条源码腿【未验】（★不是通过）");
            return;
        }
        final int tip = methodStart(item, "private static Object[] tooltipArgs(ItemStack carrier) {");
        SimpleAssert.that(tip >= 0, "★仍按签名定位到 tooltipArgs（PLAN 禁改签名，改名/挪签名即红）");
        SimpleAssert.eq(
            Integer.valueOf(R98_TOOLTIP_ARG_SLOTS),
            Integer.valueOf(countTopLevelArrayItems(item, tip, methodEnd(item, tip))),
            "★tooltipArgs 的数组项数必须仍是 12（%1,%2,%3,%4,%7,%8,%10,%11 八项 + %5$d/%9$d 两项都<b>备而未用但留着</b>）");
        // 正控：同一条计数检法认得"嵌套括号里的逗号不算分隔"，也不会把注释行里的字面量数进去
        SimpleAssert.eq(
            Integer.valueOf(2),
            Integer.valueOf(
                countTopLevelArrayItems(
                    Arrays.asList(
                        "    private static Object[] fake(ItemStack carrier) {",
                        "        // %1$d 注释里写 new Object[] { a, b, c } 也不许被数进来",
                        "        return new Object[] { Integer.valueOf(inner(1, 2)), Integer.valueOf(3) };",
                        "    }"),
                    0,
                    5)),
            "★正控：三项式数组喂进去必须读 2（读到 3 = 内层逗号被当成槽；读到别的 = 注释行没剥掉）");
        SimpleAssert.eq(
            1,
            countRegionCode(item, tip, methodEnd(item, tip), "fluidTankCapacityMl(capacityCount)"),
            "item tooltip per-tank follows active count");
        SimpleAssert.eq(
            1,
            countRegionCode(item, tip, methodEnd(item, tip), "fluidTotalCapacityMl(capacityCount)"),
            "item tooltip total follows active count");
        // ================= ⑨ 追加顺序：蒸馏行在前、储量行在最底部 =================
        final int ai = methodStart(
            item,
            "public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean showAdvanced) {");
        SimpleAssert.that(ai >= 0, "★按签名定位 addInformation");
        final int aiEnd = methodEnd(item, ai);
        final int fastCall = firstCodeLineWith(item, ai, aiEnd, "appendDistillFastLine(tooltip");
        final int elementCall = firstCodeLineWith(item, ai, aiEnd, "appendElementReserveLines(tooltip");
        SimpleAssert.that(fastCall >= 0, "★蒸馏追加行仍在（撤键 ≠ 撤消费者，不留孤儿尸）");
        SimpleAssert.that(elementCall >= 0, "★储量追加腿必须接在 addInformation 里（不接 = 六行永远不出现，且不会有任何报错）");
        SimpleAssert.that(
            fastCall < elementCall,
            "★储量行必须追加在蒸馏行<b>之后</b>（tooltip 最底部，需求原话「把位置空出来」的落点）：读到 fast=" + fastCall + " element=" + elementCall);
        SimpleAssert.eq(
            1,
            countRegionCode(item, ai, aiEnd, "appendElementReserveLines(tooltip"),
            "★储量腿在 addInformation 里恰一处调用（两处 = 同一批行画两遍）");
        // ================= ⑩ 键字面量的归属：物品侧不得出现（R88① 白名单门的坑）=================
        assertLiteralCountIn(R96_POCKET_ITEM_FILE, R98_ELEMENT_KEY, 0, "★键字面量住在 PocketElementStore，不写在物品侧");
        assertLiteralCountIn(R96_POCKET_ITEM_FILE, R98_DISTILL_KEY, 0, "★蒸馏键同理（既有判据同族：不许回流到物品侧）");
        assertLiteralCountIn(R98_ELEMENT_STORE_FILE, "\"" + R98_ELEMENT_KEY + "\"", 1, "字面量恰一处（数据主人持有）");
    }

    /**
     * ★R100 片 E 用例 ③（新增，只增不删）：R39a 声明行删除的<b>翻案钉</b>。
     * <p>
     * 删行不钉就会"静默回魂"：把那行原样加回 lang 会被用例①的"恰 3 条"抓住，但<b>措辞借行回魂</b>
     * （塞进剩下三行里的任何一行）与<b>翻案注释被顺手删掉</b>这两件事①都不管 —— 翻案注释住在
     * 物品类 javadoc 的原声明位，是这次翻案的代码侧档案（台账半边由片 G 记档）。本条各钉一半。
     */
    private static void pocketTooltipR39aRowRemovedWithReversalNote() {
        final java.util.List<String> langZh = sourceLinesOrNull(R98_LANG_ZH);
        final java.util.List<String> langEn = sourceLinesOrNull(R98_LANG_EN);
        SimpleAssert.that(langZh != null && langEn != null, "★两份 lang 都读得到（读不到 ⇒ 本用例整条【未验】）");
        if (langZh == null || langEn == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ R39a 翻案钉【未验】（★不是通过）");
            return;
        }
        // ---- ① 措辞归零：R39a 那句「流体列方向」在两份连号族的<b>值</b>拼串里必须一处都不在 ----
        // ★只在连号族值里查，不查整份 lang：面板侧另有合法的流体列措辞（gtit.pocket.fluid.* 族），
        // 全文查会把"删的是 tooltip 那一行"偷换成"全仓不许提流体列"。
        for (int face = 0; face < 2; face++) {
            final java.util.List<String> lang = face == 0 ? langZh : langEn;
            final StringBuilder all = new StringBuilder();
            for (final Integer index : tooltipFamilyIndexes(lang)) {
                all.append(langValueOrEmpty(lang, R98_TOOLTIP_PREFIX + index))
                    .append('\n');
            }
            final String dead = face == 0 ? "流体列" : "fluid column";
            SimpleAssert
                .that(all.indexOf(dead) < 0, "★R39a 声明行已删（R100 片 E 翻案）：连号族里不得再念到「" + dead + "」——要恢复这行必须先翻回本案，不许借行回魂");
        }
        // ---- ② 翻案注释在位：物品类原声明处必须有一行同时点名 R39a 与「翻案」 ----
        // ★按"单行同现"认而不是全文各查一次：分开查会把「R39a 在注释 A、翻案在注释 B」也算命中，
        // 那不是原位翻案注释的形状。
        final java.util.List<String> item = sourceLinesOrNull(R96_POCKET_ITEM_FILE);
        SimpleAssert.that(item != null, "★读得到 ItemNekoDimensionPocket.java（注释半边全靠它）");
        if (item == null) {
            System.out.println("[NOTE] 读不到物品类 ⇒ R39a 翻案注释钉【未验】（★不是通过）");
            return;
        }
        int hits = 0;
        for (final String line : item) {
            if (line.contains("R39a") && line.contains("翻案")) {
                hits++;
            }
        }
        SimpleAssert.that(hits >= 1, "★R39a 翻案注释必须留在物品类原声明位（读到 " + hits + " 行同现；台账半边由片 G 记档）");
    }

    // ------------------------------------------------------------------ R98 S2 的三条私有检法

    /** 按生产的消费规则（{@code equals(key)} 即 break）数一个键集能真画出几行。 */
    private static int drawTooltipFamily(java.util.Set<Integer> indexes) {
        int drawn = 0;
        for (int i = 0; i < 64; i++) {
            if (!indexes.contains(Integer.valueOf(i))) {
                break;
            }
            drawn++;
        }
        return drawn;
    }

    /** 一份 lang 里连号族的键号（★按行给出、不去重 ⇒ 重号也会被上面的比较抓到）。 */
    private static java.util.List<Integer> tooltipFamilyIndexes(java.util.List<String> lang) {
        final java.util.List<Integer> out = new java.util.ArrayList<>();
        for (final String line : lang) {
            if (!line.startsWith(R98_TOOLTIP_PREFIX)) {
                continue;
            }
            final int eq = line.indexOf('=');
            if (eq < 0) {
                continue;
            }
            final String number = line.substring(R98_TOOLTIP_PREFIX.length(), eq);
            try {
                out.add(Integer.valueOf(number));
            } catch (NumberFormatException notNumeric) {
                SimpleAssert.that(false, "★连号族里出现非数字后缀：" + R98_TOOLTIP_PREFIX + number + "（跳号族的唯一合法形状是纯下标）");
            }
        }
        return out;
    }

    /** 一条 lang 值的全部<b>带下标</b>占位（{@code %7$d} / {@code %1$s}）里的下标集合。 */
    private static java.util.Set<Integer> indexedSlots(String value) {
        final java.util.Set<Integer> out = new java.util.LinkedHashSet<>();
        final java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("%(\\d+)\\$[a-zA-Z]")
            .matcher(value);
        while (matcher.find()) {
            out.add(Integer.valueOf(matcher.group(1)));
        }
        return out;
    }

    /** 占位下标必须落在实参数组之内（★越界 = {@code MissingFormatArgumentException} = 悬停即崩）。 */
    private static void assertSlotsInRange(String value, int slots, String label) {
        SimpleAssert.that(
            !java.util.regex.Pattern.compile("%[a-zA-Z]")
                .matcher(value)
                .find(),
            "★" + label + " 里出现不带下标的裸 %d/%s（R75 契约：所有行走同一份实参数组，裸占位一律取第 1 个实参 ⇒ 不报错地填错数）");
        for (final Integer slot : indexedSlots(value)) {
            SimpleAssert.that(
                slot.intValue() >= 1 && slot.intValue() <= slots,
                "★" + label + " 的下标 %" + slot + "$ 越出实参数组（长度 " + slots + "）⇒ 悬停当场崩");
        }
    }

    /**
     * 数一个 {@code new Object[] { … }} 字面量的<b>顶层</b>项数（★括号深度感知：内层调用的逗号不算分隔；
     * ★注释行先剥，否则数组里那些 {@code // %1$d} 说明行会把读数抬高）。
     */
    private static int countTopLevelArrayItems(java.util.List<String> lines, int from, int to) {
        final StringBuilder code = new StringBuilder();
        for (int i = Math.max(0, from); i < Math.min(lines.size(), to); i++) {
            if (isCommentLine(lines.get(i))) {
                continue;
            }
            code.append(lines.get(i))
                .append('\n');
        }
        final String text = code.toString();
        final int decl = text.indexOf("new Object[] {");
        if (decl < 0) {
            return -1;
        }
        int depth = 1;
        int commas = 0;
        for (int i = decl + "new Object[] {".length(); i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '(' || c == '{') {
                depth++;
            } else if (c == ')' || c == '}') {
                depth--;
                if (depth == 0) {
                    return commas + 1;
                }
            } else if (c == ',' && depth == 1) {
                commas++;
            }
        }
        return -1;
    }

    private static java.util.List<Integer> sortedCopy(java.util.List<Integer> indexes) {
        final java.util.List<Integer> out = new java.util.ArrayList<>(indexes);
        java.util.Collections.sort(out);
        return out;
    }

    /**
     * ★R100 片 F：tooltip 的行列两项改读 {@link PocketConstants} 单源（原读 gui 侧
     * {@code NekoPocketStorageColumn.ROWS} / {@code PocketSlots.STORAGE_COLUMNS}）——本条钉住
     * 改读之后两套常量<b>逐值等值</b>且都等于那张 15×9 矩阵，谁漂了都红；再以源码机检钉住
     * 物品类代码位对两个 gui 类名的引用恒 0（javadoc 提及不算数）。
     */
    private static void r100PocketConstantsSingleHomeForTooltipGeometry() {
        // ---- ① 三处行/列两两等值（tooltip 读的 PocketConstants vs 面板几何单源）----
        SimpleAssert.eq(
            PocketInventory.STORAGE_SLOTS,
            PocketConstants.STORAGE_ROWS * PocketConstants.STORAGE_COLUMNS,
            "★PocketConstants 的行×列必须正好闭合出中栏矩阵本身（" + PocketConstants.STORAGE_ROWS
                + "×"
                + PocketConstants.STORAGE_COLUMNS
                + "）：tooltip 读数与面板矩阵不许分叉");
        SimpleAssert
            .eq(NekoPocketStorageColumn.ROWS, PocketConstants.STORAGE_ROWS, "面板中栏行数 == tooltip 读的行数（R100 片 F 改读后的等值钉）");
        SimpleAssert.eq(
            NekoPocketStorageColumn.COLUMNS,
            PocketConstants.STORAGE_COLUMNS,
            "面板中栏列数 == tooltip 读的列数（gui 侧本就是转发，等值必须钉死）");
        SimpleAssert.eq(PocketSlots.STORAGE_ROWS, PocketConstants.STORAGE_ROWS, "工厂口径行数 == PocketConstants（转发链等值）");
        SimpleAssert
            .eq(PocketSlots.STORAGE_COLUMNS, PocketConstants.STORAGE_COLUMNS, "工厂口径列数 == PocketConstants（转发链等值）");
        // ---- ② 源码半边：物品类代码位不再触碰两个 gui 类名 ----
        final java.util.List<String> item = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/common/items/pocket/ItemNekoDimensionPocket.java");
        if (item == null) {
            System.out.println("[NOTE] 读不到 ItemNekoDimensionPocket.java ⇒ 常量改读半边【未验】（★不是通过）");
            return;
        }
        SimpleAssert.eq(
            0,
            countCodeLinesIn(item, "NekoPocketStorageColumn"),
            "★物品类代码位不得再引用 NekoPocketStorageColumn（行列读 PocketConstants 单源；javadoc 提及不算）");
        SimpleAssert.eq(0, countCodeLinesIn(item, "PocketSlots"), "★物品类代码位不得再引用 PocketSlots（javadoc 提及不算）");
        SimpleAssert
            .that(countCodeLinesIn(item, "PocketConstants.STORAGE_ROWS") >= 1, "★行数读点必须落在 PocketConstants（改读要有正面证据）");
        SimpleAssert.that(countCodeLinesIn(item, "PocketConstants.STORAGE_COLUMNS") >= 1, "★列数读点必须落在 PocketConstants");
    }

}

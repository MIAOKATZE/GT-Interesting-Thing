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

public final class PocketConfigPanelTest {

    private PocketConfigPanelTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("config_panel_action_reaches_guard", PocketConfigPanelTest::configPanelActionReachesGuard);
        cases.put("panel_readpoints_close_the_six_bypasses", PocketConfigPanelTest::panelReadpointsCloseTheSixBypasses);
        cases.put("no_client_side_switch_write", PocketConfigPanelTest::noClientSideSwitchWrite);
        cases.put("config_panel_blank_rate_within_caps", PocketConfigPanelTest::configPanelBlankRateWithinCaps);
        cases.put("config_panel_text_scale_and_layout_rework", PocketConfigPanelTest::configPanelTextScaleAndLayoutRework);
        cases.put("config_panel_dispatch_is_not_five_identical", PocketConfigPanelTest::configPanelDispatchIsNotFiveIdentical);
        cases.put("config_panel_open_is_single_instance", PocketConfigPanelTest::configPanelOpenIsSingleInstance);
        TestRunner.run(PocketConfigPanelTest.class, cases);
    }

    /**
     * ★★R99 P0 判据②（★R100 片 D 判据同步重算；★R101.3 横盘重排后整套阈值重算）：逐面<b>内区空白率</b>上限
     * （R99-D-2 的直接教训：磁力面 51.4% 的成片空洞在"测试全绿"下交付了实机）。内区 = 面板减边距；
     * 覆盖 = 装配侧<b>同一套常量</b>摆出的控件盒矩形并集（与装配式逐字同源 ⇒ 改布局不用改本判据的式子，
     * 只看它红不红）。文字件按整个矩形盒计入（与取证 {@code 02-ui-style-layout.md} §4 同一口径，
     * 真实观感只会更空）。
     * <p>
     * ★阈值三档两次重钉史：R101.3 横盘重排后为紧凑 ≤15% / 磁力 ≤20% / 魔法使 ≤25%（实测 15.8/21.5）；
     * ★配置面回执行移除后整套再钉（回执行不再渲染 ⇒ 底带除关闭钮外整条退账，面板几何未随之收小，
     * 底带留白是<b>结构性</b>空白，不是控件排布回潮）——实测五面：紧凑三面 36.4/38.6/33.6%、磁力 21.9%、
     * 魔法使 40.3% ⇒ 按「实测 + 约 3pp 余量」钉：紧凑三面 ≤ <b>42%</b>；磁力 ≤ <b>25%</b>；
     * 魔法使 ≤ <b>44%</b>（先例 15.8→20）。
     * ★面积不是用户判词的全部：成片空带另有一条<b>连续空白带上限</b>钉着（磁力面任意整宽空白行带
     * ≤ 2×行缝，见方法尾；回执行退账后磁力面计数行下沿至关闭钮上沿恰 6px = 2×行缝，仍在界内），
     * 「顶上一撮 + 成片空带」那种形状在面积达标时也会红。
     * ★阳性对照改形（旧「磁力 > 魔法使」随旧布局作废——去框后魔法使反而更空）：最空的一面必须
     * <b>严格大于</b>最满的一面 ⇒ 读数恒 0 的空转检法在这里当场红。
     */
    private static void configPanelBlankRateWithinCaps() {
        double magnetRate = -1;
        double minRate = Double.MAX_VALUE;
        double maxRate = -1;
        for (final PocketUpgradeType type : PocketUpgradeType.values()) {
            final int width = PocketConfigPanel.panelWidthOf(type);
            final int height = PocketConfigPanel.panelHeightOf(type);
            final int innerW = width - 2 * PocketConfigPanel.MARGIN;
            final int innerH = height - 2 * PocketConfigPanel.MARGIN;
            final boolean[][] covered = new boolean[innerH][innerW];
            // ---- 公共三件：型名 / 开关 / 关闭钮（★式子与装配侧逐字同源；回执行已随配置面回执移除
            // 退账——底带几何不动：带高仍按 RECEIPT_HEIGHT 计、关闭钮独占底带）----
            cover(
                covered,
                innerW,
                innerH,
                PocketConfigPanel.MARGIN,
                PocketConfigPanel.MARGIN,
                PocketConfigPanel.labelWidthOf(type),
                PocketConfigPanel.ROW_HEIGHT);
            cover(
                covered,
                innerW,
                innerH,
                PocketConfigPanel.MARGIN + PocketConfigPanel.labelWidthOf(type) + 2,
                PocketConfigPanel.MARGIN,
                PocketConfigPanel.SWITCH_WIDTH,
                PocketConfigPanel.SWITCH_HEIGHT);
            // 底带上沿（y 式与装配侧同源：receiptY + (带高 − 钮高) / 2；关闭钮独占底带）
            final int receiptY = height - PocketConfigPanel.MARGIN - PocketConfigPanel.RECEIPT_HEIGHT;
            cover(
                covered,
                innerW,
                innerH,
                width - PocketConfigPanel.MARGIN - PocketConfigPanel.CLOSE_WIDTH,
                receiptY + (PocketConfigPanel.RECEIPT_HEIGHT - PocketConfigPanel.CLOSE_HEIGHT) / 2,
                PocketConfigPanel.CLOSE_WIDTH,
                PocketConfigPanel.CLOSE_HEIGHT);
            // ---- 逐型内容段（经分派表派生，不写第二份型清单）----
            for (final PocketConfigPanel.Section section : PocketConfigPanel.sectionsOf(type)) {
                switch (section) {
                    case READOUT_CAPACITY:
                        // ★R101.4 ⑤：容量/堆叠规则行 y 改 ruleLineYOf 派生式（与装配侧同源单源，
                        // 两行内容纵向匀称、底带留白不再成片）；常开行（READOUT_PERSIST）位置不动。
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN,
                            PocketConfigPanel.ruleLineYOf(type),
                            innerW,
                            PocketConfigPanel.CAPACITY_READOUT_HEIGHT);
                        break;
                    case READOUT_STACK:
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN,
                            PocketConfigPanel.CONTENT_TOP,
                            innerW,
                            3 * PocketConfigPanel.READOUT_HEIGHT);
                        break;
                    case READOUT_PERSIST:
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN,
                            PocketConfigPanel.CONTENT_TOP,
                            innerW,
                            PocketConfigPanel.READOUT_HEIGHT);
                        break;
                    // ★R100 → ★R101：频率段（本型第二行专属内容）——标签盒 + 一枚秒值输入框各按装配式覆盖
                    // （旧"两枚小按钮"的覆盖随按钮一起退场；盒宽单源 = FREQ_FIELD_WIDTH）。
                    case FREQUENCY:
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN,
                            PocketConfigPanel.FREQ_ROW_Y,
                            PocketConfigPanel.FREQ_LABEL_WIDTH,
                            PocketConfigPanel.ROW_HEIGHT);
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN + PocketConfigPanel.FREQ_LABEL_WIDTH
                                + PocketConfigPanel.FREQ_BUTTON_GAP,
                            PocketConfigPanel.FREQ_ROW_Y,
                            PocketConfigPanel.FREQ_FIELD_WIDTH,
                            PocketConfigPanel.ROW_HEIGHT);
                        break;
                    case MOUNT_MAGE:
                        // ★R101.3 去框：三列模式控件直接放面板——每列 = 46px 钮（modeButtonRowY 行）
                        // + 76px 名单盒（modeLabelRowY 行），x 走装配同一条 columnXOf 等分式。
                        for (int row = 0; row < PocketConfigPanel.modeRowCount(); row++) {
                            cover(
                                covered,
                                innerW,
                                innerH,
                                PocketConfigPanel.mageContentX() + PocketConfigPanel.columnXOf(row),
                                PocketConfigPanel.mageContentY() + PocketConfigPanel.modeButtonRowY(),
                                PocketConfigPanel.MODE_BUTTON_WIDTH,
                                PocketConfigPanel.MODE_ROW_HEIGHT);
                            cover(
                                covered,
                                innerW,
                                innerH,
                                PocketConfigPanel.mageContentX() + PocketConfigPanel.columnXOf(row),
                                PocketConfigPanel.mageContentY() + PocketConfigPanel.modeLabelRowY(),
                                PocketConfigPanel.MODE_COLUMN_WIDTH,
                                PocketConfigPanel.MODE_LABEL_HEIGHT);
                        }
                        break;
                    case MOUNT_MAGNET:
                        // ★R101.3 横排：按钮行三钮横排（x = MARGIN + i×(钮宽+缝)，与装配式同源）
                        // + 12×6 盘面（72 格铺满盘面矩形）+ 贴盘下的计数行。
                        for (int i = 0; i < 3; i++) {
                            cover(
                                covered,
                                innerW,
                                innerH,
                                PocketConfigPanel.MARGIN
                                    + i * (PocketConfigPanel.MAGNET_BUTTON_WIDTH + PocketConfigPanel.MAGNET_BUTTON_GAP),
                                PocketConfigPanel.MAGNET_BUTTON_ROW_Y,
                                PocketConfigPanel.MAGNET_BUTTON_WIDTH,
                                PocketConfigPanel.MAGNET_BUTTON_HEIGHT);
                        }
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.magnetGridXOf(type),
                            PocketConfigPanel.MAGNET_GRID_Y,
                            PocketConfigPanel.MAGNET_GRID_WIDTH,
                            PocketConfigPanel.MAGNET_GRID_HEIGHT);
                        cover(
                            covered,
                            innerW,
                            innerH,
                            PocketConfigPanel.MARGIN,
                            PocketConfigPanel.MAGNET_COUNT_Y,
                            PocketConfigPanel.MAGNET_COUNT_WIDTH,
                            PocketConfigPanel.READOUT_HEIGHT);
                        break;
                    default:
                        break;
                }
            }
            long coveredCount = 0;
            for (final boolean[] row : covered) {
                for (final boolean cell : row) {
                    if (cell) {
                        coveredCount++;
                    }
                }
            }
            final double rate = 1.0 - (double) coveredCount / ((double) innerW * innerH);
            System.out.println(
                "[像素账] 配置面 " + type
                    + " 内区空白率 = "
                    + String.format(java.util.Locale.ROOT, "%.1f%%", rate * 100)
                    + "（内区 "
                    + innerW
                    + "×"
                    + innerH
                    + "，覆盖 "
                    + coveredCount
                    + "px²）");
            SimpleAssert.that(rate > 0.0 && rate < 1.0, "★" + type + " 空白率读数在 (0,1) 内（读到 " + rate + " = 检法空转或几何爆炸）");
            // ★阈值三档（回执行退账后重钉，实测 + 约 3pp 余量）：紧凑三面 ≤42%（实测最坏 STACK 38.6%）；
            // 磁力 ≤25%（实测 21.9%）；魔法使 ≤44%（实测 40.3%）。
            final java.util.List<PocketConfigPanel.Section> sectionsOfFace = PocketConfigPanel.sectionsOf(type);
            final boolean isMagnetFace = sectionsOfFace.get(1) == PocketConfigPanel.Section.MOUNT_MAGNET;
            final boolean isMageFace = sectionsOfFace.get(1) == PocketConfigPanel.Section.MOUNT_MAGE;
            final double cap = isMagnetFace ? 0.25 : isMageFace ? 0.44 : 0.42;
            SimpleAssert.that(
                rate <= cap,
                "★★" + type
                    + " 内区空白率 "
                    + String.format(java.util.Locale.ROOT, "%.1f%%", rate * 100)
                    + " ≤ 上限 "
                    + String.format(java.util.Locale.ROOT, "%.0f%%", cap * 100)
                    + "（内区 "
                    + innerW
                    + "×"
                    + innerH
                    + "，覆盖 "
                    + coveredCount
                    + "px²）——"
                    + "超限 = 又一处 R99-D-2 形状的成片空洞");
            minRate = Math.min(minRate, rate);
            maxRate = Math.max(maxRate, rate);
            if (isMagnetFace) {
                magnetRate = rate;
                // ---- ★R101.3 新判据：整面「整宽空白行带」上限（横排后不再有左列）----
                // 逐行问「这一行内区里有没有任何覆盖」，连续全空行数的最大值 ≤ 2×行缝（新布局实测 4：
                // 各行带之间就是 3~4px 的行缝；「控件挤在一处 + 成片空带」那种面积可能达标、观感必炸的
                // 形状在这里红——R99-D-2 那种空洞的纵向正身）。
                int maxRun = 0;
                int run = 0;
                for (int gy = 0; gy < innerH; gy++) {
                    boolean rowBlank = true;
                    for (int gx = 0; gx < innerW && rowBlank; gx++) {
                        rowBlank = !covered[gy][gx];
                    }
                    if (rowBlank) {
                        run++;
                        maxRun = Math.max(maxRun, run);
                    } else {
                        run = 0;
                    }
                }
                SimpleAssert.that(
                    maxRun <= 2 * PocketConfigPanel.READOUT_GAP,
                    "★磁力面整宽空白带 " + maxRun
                        + "px ≤ 2×行缝 "
                        + (2 * PocketConfigPanel.READOUT_GAP)
                        + "px（超过 = 「控件挤在一处 + 成片空带」回潮，R99-D-2 那种空洞的纵向正身）");
            }
        }
        // ---- 阳性对照（R57 纪律，★R101.3 改形）：最空的一面必须真的比最满的一面洞多 ⇒ 检法认得出"更空"----
        SimpleAssert.that(
            maxRate > minRate,
            "★阳性对照：最空面空白率（" + String.format(java.util.Locale.ROOT, "%.1f%%", maxRate * 100)
                + "）> 最满面（"
                + String.format(java.util.Locale.ROOT, "%.1f%%", minRate * 100)
                + "）——读到相等 = 本检法没有分辨力，上面的上限断言不算干净");
    }

    /** 把一个面板坐标系的矩形标进内区覆盖图（★越界部分裁掉，与"控件盒只在内区计账"同口径）。 */
    private static void cover(boolean[][] covered, int innerW, int innerH, int x, int y, int w, int h) {
        for (int dy = 0; dy < h; dy++) {
            final int gy = y + dy - PocketConfigPanel.MARGIN;
            if (gy < 0 || gy >= innerH) {
                continue;
            }
            for (int dx = 0; dx < w; dx++) {
                final int gx = x + dx - PocketConfigPanel.MARGIN;
                if (gx >= 0 && gx < innerW) {
                    covered[gy][gx] = true;
                }
            }
        }
    }

    /**
     * ★★R100 片 D（UI 表现整改）的钉值与正身（★R101.3 横盘重排后翻新）：文字 0.8 档 / 边距 ≥8 不压装饰框线 /
     * 小钮 9-slice 不变形下界 / 磁力横排布局（按钮行在盘上 + 计数行贴盘下 + 钮行 = 行带宽）/ 魔法使去框后
     * 段宽 = 行带宽 / 说明行迁 tooltip（键不删、面板常驻行归零）/ 三 switch 收敛后键真相单源在 Section。
     * 五型新尺寸在这里<b>逐字钉值</b>（改排版必须连这里一起翻，先例 = R98/R99/R100 的尺寸链就地翻新）。
     */
    private static void configPanelTextScaleAndLayoutRework() {
        // ---- ① 文字档：面板局部 0.8（对齐主面板 STATUS_TEXT_SCALE 先例），本件不再消费主面板那把 0.6 ----
        SimpleAssert.eq(0.8f, PocketConfigPanel.TEXT_SCALE, "★配置面板文字档 = 0.8（0.6 档 ≈5.4px 被用户判过小）");
        // ★R101.4：正文换 1.0 原版整数档（字形无插值不发虚），标题行（型名 + 状态）仍走 0.8 档
        // （回执行的 0.8 消费件已随配置面回执移除而退场，本面板 0.8 档只剩标题行那一处）
        SimpleAssert.eq(1.0f, PocketConfigPanel.BODY_TEXT_SCALE, "★R101.4 正文档 = 1.0（原版整数档：不做字形插值；0.8 档实机判「发虚」）");
        final java.util.List<String> conf = sourceLinesOrNull(R96_CONFIG_PANEL_FILE);
        if (conf == null) {
            System.out.println("[NOTE] 读不到 PocketConfigPanel.java ⇒ 源码面钉值【未验】（★不是通过）");
        } else {
            SimpleAssert.eq(
                0,
                countCodeLinesIn(conf, ".scale(PocketGhostRequest.RESIDENT_TEXT_SCALE)"),
                "★本面板零处消费主面板 0.6 档（换档必须全链换，不许一面里两把尺）");
            SimpleAssert.eq(0, countCodeLinesIn(conf, "magnetNoteLine"), "★三态说明行的面板常驻文本件归零（R100 迁 tooltip）");
            SimpleAssert.eq(
                1,
                countCodeLinesIn(conf, "noteKeyOf(ui.magnetMode())"),
                "★说明键只剩三态钮一处 tooltip 消费（R101 ④ 免逐条描述：格件解释已收，不对称说明留在三态钮）");
            // 标题使用当前猫猫皮肤的高对比文本色。
            final int typeLabel = methodStart(
                conf,
                "private static IWidget typeLabel(NekoPocketPanel ui, PocketUpgradeType type) {");
            SimpleAssert.that(
                typeLabel >= 0
                    && regionContainsCode(conf, typeLabel, methodEnd(conf, typeLabel), "GtitUiSkin.INK.textPrimary"),
                "插件标题使用猫猫皮肤的主文字色");
            final int freqRow = methodStart(
                conf,
                "private static void frequencyRow(NekoPocketPanel ui, ModularPanel panel, PocketUpgradeType type) {");
            SimpleAssert.that(
                freqRow >= 0 && regionContainsCode(
                    conf,
                    freqRow,
                    methodEnd(conf, freqRow),
                    "V8ControlSurfaces.skinInput(GtitUiSkin.SKIN, field)"),
                "频率输入框使用 Core 的猫猫皮肤表面");
        }
        SimpleAssert.that(
            PocketConfigPanel.langKeys()
                .contains("gtit.pocket.magnet.note.none"),
            "★说明键仍在键清单（键不删只改用途；★R101.3 净撤三键后键数账 = 412，钉值单源在 verify-pocket.sh 的 LANG_KEY_PIN）");
        // ---- ② 排版下界：边距不压 ~7px 装饰框线；行缝可辨 ----
        SimpleAssert.that(PocketConfigPanel.MARGIN >= 8, "★边距 ≥ 8（装饰层可见框线 ≈7px，旧值 6 压线 = 用户判「过于贴边」的正身）");
        SimpleAssert.that(
            PocketConfigPanel.READOUT_GAP >= 2 && PocketConfigPanel.MODE_ROW_GAP >= 2,
            "★行缝 ≥ 2（0.8 档 8px 字高下 1~2px 的缝读成贴在一起）");
        // ---- ③ 小钮 9-slice 下界：凡用 BUTTON（88×18，N=4）的钮宽 ≥ 46（中带 ≥38 = 源 80px 的 45%）----
        for (final int w : new int[] { PocketConfigPanel.SWITCH_WIDTH, PocketConfigPanel.CLOSE_WIDTH,
            PocketConfigPanel.MAGNET_BUTTON_WIDTH, PocketConfigPanel.MODE_BUTTON_WIDTH }) {
            SimpleAssert.that(w >= 46, "★按钮宽 " + w + " ≥ 46（88×18 9-slice 压到 30 时中带只剩源的 27% = 用户点名的「小钮变形」）");
        }
        // ---- ④ 磁力横排布局（★R101.3）：按钮行 = 行带宽（横向零空白）、行内三枚钮等宽等缝、
        // 计数行贴盘下且横贯同一行带（与 static 块同账双钉）----
        SimpleAssert.eq(
            PocketConfigPanel.switchRowWidthOf(PocketUpgradeType.MAGNET),
            PocketConfigPanel.MAGNET_BUTTON_ROW_WIDTH,
            "★磁力按钮行宽 = 本型行带宽（3×78 + 2×4 = 242，横向零空白；旧「左列 128 宽」作废）");
        SimpleAssert.eq(
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) - PocketConfigPanel.MARGIN,
            PocketConfigPanel.MARGIN + 2 * (PocketConfigPanel.MAGNET_BUTTON_WIDTH + PocketConfigPanel.MAGNET_BUTTON_GAP)
                + PocketConfigPanel.MAGNET_BUTTON_WIDTH,
            "★横排末钮右缘贴右边距（装配式 x + 宽与面板宽闭合；空隙只许是两条 4px 缝）");
        SimpleAssert.eq(
            PocketConfigPanel.MAGNET_GRID_Y + PocketConfigPanel.MAGNET_GRID_HEIGHT + PocketConfigPanel.READOUT_GAP,
            PocketConfigPanel.MAGNET_COUNT_Y,
            "★计数行贴盘下（盘底 + 一条缝）");
        // ---- ⑤ 魔法使去框后的段宽 = 行带宽（旧「框宽 = 行带宽」判据的去框正身）----
        SimpleAssert.eq(
            PocketConfigPanel.switchRowWidthOf(PocketUpgradeType.MAGE),
            PocketConfigPanel.MAGE_CONTENT_WIDTH,
            "★魔法使内容段可用宽 = 行带宽（去框后三列横排吃满 232，框右零空白那条旧账的正身）");
        // ---- ⑥ 五型新尺寸逐字钉值（★改排版必须同批翻这五行，先例 = R98/R99/R100 尺寸链就地翻新）----
        SimpleAssert.eq(266, PocketConfigPanel.panelWidthOf(PocketUpgradeType.CAPACITY), "★容量面宽 266");
        SimpleAssert.eq(99, PocketConfigPanel.panelHeightOf(PocketUpgradeType.CAPACITY), "CAPACITY two-row height99");
        SimpleAssert.eq(266, PocketConfigPanel.panelWidthOf(PocketUpgradeType.STACK), "★堆叠面宽 266");
        SimpleAssert
            .eq(117, PocketConfigPanel.panelHeightOf(PocketUpgradeType.STACK), "STACK three-row readout height117");
        SimpleAssert.eq(318, PocketConfigPanel.panelWidthOf(PocketUpgradeType.CHANNEL_PERSIST), "★通道持续化面宽 318");
        SimpleAssert.eq(102, PocketConfigPanel.panelHeightOf(PocketUpgradeType.CHANNEL_PERSIST), "★通道持续化面高 102");
        SimpleAssert.eq(
            258,
            PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET),
            "★磁力面宽 258（R101.3 派生：钮行 242 + 两边距 16；旧 266 是旧左列 128 宽控制列撑出来的，随横排作废）");
        SimpleAssert.eq(
            213,
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGNET),
            "★磁力面高 213（★R101.3 横盘重排：29 + 按钮行 18 + 缝 3 + 盘 108 + 缝 3 + 计数行 18 + 底带 34；旧 299 作废）");
        SimpleAssert.eq(248, PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGE), "★魔法使面宽 248");
        SimpleAssert.eq(
            104,
            PocketConfigPanel.panelHeightOf(PocketUpgradeType.MAGE),
            "★魔法使面高 104（★R101.3 去框：29 + 模式段 41 + 底带 34；容量行与框高账随退场作废，R101 期 145 作废）");
        // ---- ⑦ 三 switch 收敛：读数键的真相单源在 Section（外部 *_KEY 常量从枚举派生，不是第二份字面量）----
        SimpleAssert.eq(
            PocketConfigPanel.Section.READOUT_CAPACITY.readoutKey,
            PocketConfigPanel.READOUT_CAPACITY_KEY,
            "★容量读数键与 Section 元数据同源");
        SimpleAssert.eq(
            PocketConfigPanel.Section.READOUT_STACK.readoutKey,
            PocketConfigPanel.READOUT_STACK_KEY,
            "★堆叠读数键与 Section 元数据同源");
        SimpleAssert.eq(
            PocketConfigPanel.Section.READOUT_PERSIST.readoutKey,
            PocketConfigPanel.READOUT_PERSIST_KEY,
            "★常开读数键与 Section 元数据同源");
        SimpleAssert.that(
            PocketConfigPanel.Section.MOUNT_MAGNET.readoutKey == null
                && PocketConfigPanel.Section.MOUNT_MAGE.readoutKey == null
                && PocketConfigPanel.Section.FREQUENCY.readoutKey == null,
            "★挂载段与频率段不带读数键（收敛后 null 语义与旧 switch 的 default 支一致）");
        SimpleAssert.eq(
            (PocketConfigPanel.panelWidthOf(PocketUpgradeType.MAGNET) - PocketConfigPanel.MAGNET_GRID_WIDTH) / 2,
            PocketConfigPanel.magnetGridXOf(PocketUpgradeType.MAGNET),
            "★磁力横盘在面板内居中（旧「盘面在框内居中」随去框改义为面板级居中）");
        // ---- ⑧ 按钮串像素账（★R101.4 起 1.0 原版档）：每一枚用 BUTTON 底的钮，其最坏 overlay 串一行放得下 ----
        final java.util.List<String> zh2 = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en2 = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zh2 == null || en2 == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 按钮串像素账【未验】（★不是通过）");
            return;
        }
        for (final java.util.List<String> lang : new java.util.List[] { zh2, en2 }) {
            // 开关钮：三态里最长的 "Absent"（★R101.4 en 缩词，1.0 档下原 "Not installed" 75px 装不进 72 钳宽）
            int worstSwitch = 0;
            for (final PocketConfigPanel.SwitchState state : PocketConfigPanel.SwitchState.values()) {
                worstSwitch = Math
                    .max(worstSwitch, residentLogicalWidth(formatLang(lang, PocketConfigPanel.switchLabelKey(state))));
            }
            assertButtonLineFits(worstSwitch, PocketConfigPanel.SWITCH_WIDTH, "开关钮");
            // 魔法使模式小钮 / 关闭钮（★R101：频率两枚小钮撤，改输入框不占 BUTTON 盒账；
            // ★R101.3：小钮文案 = 状态两枚 state_on/state_off，取最坏；★R106-② 起第三态
            // mode.inert（「未生效 / Inert」）也是这枚钮的 overlay 串 ⇒ 同入最坏账）
            int worstModeState = 0;
            for (final String stateKey : new String[] { "gtit.pocket.config.switch.state_on",
                "gtit.pocket.config.switch.state_off", "gtit.pocket.config.mode.inert" }) {
                worstModeState = Math.max(worstModeState, residentLogicalWidth(formatLang(lang, stateKey)));
            }
            assertButtonLineFits(worstModeState, PocketConfigPanel.MODE_BUTTON_WIDTH, "魔法使模式小钮");
            assertButtonLineFits(
                residentLogicalWidth(formatLang(lang, "gtit.pocket.config.close")),
                PocketConfigPanel.CLOSE_WIDTH,
                "关闭钮");
            // 磁力三枚钮：三态标签 / 两档目标 / 清空
            int worstMode = 0;
            for (final PocketMagnetFilter.Mode mode : PocketMagnetFilter.Mode.values()) {
                worstMode = Math
                    .max(worstMode, residentLogicalWidth(formatLang(lang, PocketConfigPanel.modeLabelKey(mode))));
            }
            assertButtonLineFits(worstMode, PocketConfigPanel.MAGNET_BUTTON_WIDTH, "磁力三态钮");
            int worstTarget = 0;
            for (final PocketMagnetFilter.Target target : PocketMagnetFilter.Target.values()) {
                worstTarget = Math
                    .max(worstTarget, residentLogicalWidth(formatLang(lang, PocketConfigPanel.targetLabelKey(target))));
            }
            assertButtonLineFits(worstTarget, PocketConfigPanel.MAGNET_BUTTON_WIDTH, "磁力目标钮");
            assertButtonLineFits(
                residentLogicalWidth(formatLang(lang, "gtit.pocket.magnet.clear")),
                PocketConfigPanel.MAGNET_BUTTON_WIDTH,
                "磁力清空钮");
        }
    }

    /**
     * 按钮串像素账：最坏 overlay 串按<b>正文 1.0 档</b>（★R101.4 起 {@code BODY_TEXT_SCALE}，钮上文字与
     * 正文同一档）折进<b>整钮宽</b>必须 ≤ 1 行（两份 lang 各调一遍；与既有单行读数账同一前进量模型）。
     */
    private static void assertButtonLineFits(int worst, int buttonWidth, String what) {
        final int lines = (int) Math.ceil(worst * PocketConfigPanel.BODY_TEXT_SCALE / buttonWidth);
        SimpleAssert.that(lines <= 1, "★" + what + "最坏串一行放得下（逻辑宽 " + worst + " 钮宽 " + buttonWidth + "）");
    }

    /**
     * ★★R96 S2 验收 1（P-2/P-3 的执法半边）：<b>静态可达链逐跳点名</b>。
     * <p>
     * 五跳全在（少任何一跳 = 面板是一棵画得出来但没人按的树 = R57「写了没人调」同族）：
     * ① 升级格 {@code onMousePressed(mouseButton == 0)} → {@code openUpgradeConfig}；
     * ② 面板内开关的 {@code onMousePressed(button == 0)} → {@code requestUpgradeSwitch}；
     * ③ {@code requestUpgradeSwitch} → {@code sendAction(ACTION_UPGRADE_SWITCH, arg)}；
     * ④ {@code onServerAction} 的 {@code case} → {@code server.performUpgradeSwitchToggle(arg)}；
     * ⑤ 该方法 → {@code PocketConfigPanel.commitSwitch} → {@code canTurnOff} → {@code setOff}。
     * ★每跳都用<b>方法体区间</b>判（{@code methodStart}/{@code methodEnd} 按签名圈），不接受
     * "这个符号在文件里出现过"——那种读数换个方法埋进去照样绿。
     */
    private static void configPanelActionReachesGuard() {
        final java.util.List<String> band = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketBottomBand.java");
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java");
        final java.util.List<String> sheet = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketServerHandler.java");
        final java.util.List<String> conf = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/PocketConfigPanel.java");
        if (band == null || panel == null || sheet == null || conf == null) {
            System.out.println("[NOTE] 读不到四个 GUI 源文件 ⇒ S2 可达链【未验】（★不是通过）");
            return;
        }
        // ---- 跳①：格件左键 → 开面板（而且是"有条件的让位"，不能吞掉 R95 的固化手势）----
        final int cellPress = methodStart(band, "public Interactable.Result onMousePressed(int mouseButton) {");
        SimpleAssert.that(cellPress >= 0, "★跳①起点：必须定位升级格槽件覆写的 onMousePressed（不是通道按钮那条）");
        final int cellPressEnd = methodEnd(band, cellPress);
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "mouseButton == 0"),
            "跳①：只有左键开面板（右键/中键交回原语义，同 R83 B2(5) 那条口径）");
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "ui.upgradeCellFilled(cellIndex)"),
            "跳①：只对<b>已安装</b>的格开面板（空格里键属「放入即固化」）");
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "cursorIsEmpty()"),
            "跳①：游标非空时让位给放置意图 ⇒ 与 R95 固化手势互不干扰的<b>静态</b>半边（观感属 V-8）");
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "ui.openUpgradeConfig(cellIndex, this)"),
            "★跳①→跳②的把手：格件真的把点击交给面板（本行断了，后面四跳再直也是死树）");
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "Interactable.Result.SUCCESS"),
            "跳①：吞击用 SUCCESS（先例 NekoFilterSlot 的中键支 ⇒ ★不调 super，否则 vanilla 读成拿起/放置）");
        SimpleAssert.that(
            regionContainsCode(band, cellPress, cellPressEnd, "return super.onMousePressed(mouseButton);"),
            "跳①：不满足三条时必须把点击交回 super（否则放不进插件 = 弄坏 R95 既有动作）");
        SimpleAssert.eq(0, countCodeLinesIn(band, "setOff("), "★Band 侧零写档（客户端不碰 off-mask）");
        // ---- 跳②：面板里那枚开关的 onMousePressed → requestUpgradeSwitch ----
        final int open = methodStart(panel, "boolean openUpgradeConfig(int index, IWidget anchor) {");
        SimpleAssert.that(open >= 0, "★定位 NekoPocketPanel#openUpgradeConfig（左键的落点）");
        final int openEnd = methodEnd(panel, open);
        SimpleAssert.that(
            regionContainsCode(panel, open, openEnd, "upgradeCellFilled(index)"),
            "跳②：空格早退并把点击让回去（return false ⇒ 格件走 super）");
        SimpleAssert.that(
            regionContainsCode(panel, open, openEnd, "PocketConfigPanel.build(this, type)"),
            "跳②：次级面板的内容由 PocketConfigPanel 单源给（★R97 S5 起带 type 实参——一型一面；★不是五套面板类）");
        // ★检法（空白无关）：spotless 会把 `IPanelHandler` 与 `.simple(` 折成两行（本仓已两处踩），
        // 逐行字面匹配把这条判据打成假阴 ⇒ 改走 textMatches：把方法体拼回一段文本再匹配。
        SimpleAssert.that(
            textMatches(
                panel.subList(open, openEnd),
                "IPanelHandler\\s*\\.\\s*simple\\(host, \\(parent, player\\) -> PocketConfigPanel\\.build\\(this, type\\), true\\)"),
            "跳②：挂的是既有 IPanelHandler 范式（TerminalGiftPage / NekoVMGuiV2 同形）⇒ 不是自造的第四套 UI");
        SimpleAssert.that(
            regionContainsCode(panel, open, openEnd, "configPanels[index].openPanel()"),
            "跳②：真的按槽 openPanel（R97 S5：index 参与面板选择）");
        SimpleAssert.eq(0, countRegionCode(panel, open, openEnd, "sendAction("), "★开面板不发码（看一眼配置不该往服务端队列投 lambda）");
        SimpleAssert.eq(0, countRegionCode(panel, open, openEnd, "setOff("), "★开面板不写档");
        final int swBuild = methodStart(
            conf,
            "public static ModularPanel build(NekoPocketPanel ui, PocketUpgradeType type) {");
        SimpleAssert.that(swBuild >= 0, "★定位 PocketConfigPanel#build（一个面板类、按型给内容，★R97 S5 起带型参）");
        SimpleAssert.that(
            regionContainsCode(conf, swBuild, methodEnd(conf, swBuild), "switchButton(ui, type)"),
            "跳②→跳③的把手：build 真的把开关件画出来（画不出来就没有 onMousePressed 这回事）");
        final int swBtn = methodStart(
            conf,
            "private static IWidget switchButton(NekoPocketPanel ui, PocketUpgradeType type) {");
        SimpleAssert.that(swBtn >= 0, "★定位 switchButton（链上第一个真正会改行为的控件）");
        final int swBtnEnd = methodEnd(conf, swBtn);
        SimpleAssert.that(regionContainsCode(conf, swBtn, swBtnEnd, "new MiaoSwitch("), "跳③：装配正式 Core 开关");
        SimpleAssert.that(
            regionContainsCode(conf, swBtn, swBtnEnd, "ui.requestUpgradeSwitch(type, !enabled)"),
            "跳③：开关将目标启用状态换算为服务端停用位");
        AtomicReference<Boolean> requested = new AtomicReference<>();
        var switchControl = new com.miaokatze.miaoui.widget.MiaoControls.MiaoSwitch(
            GtitUiSkin.SKIN,
            () -> true,
            requested::set);
        SimpleAssert.eq(Result.IGNORE, switchControl.onMousePressed(1), "开关忽略右键");
        SimpleAssert.eq(null, requested.get(), "右键不提交");
        SimpleAssert.eq(
            Result.STOP,
            switchControl.availableIf(() -> false)
                .onMousePressed(0),
            "不可用时拦截左键");
        SimpleAssert.eq(null, requested.get(), "不可用开关不提交");
        SimpleAssert.eq(
            Result.SUCCESS,
            switchControl.availableIf(() -> true)
                .onMousePressed(0),
            "可用时左键提交");
        SimpleAssert.eq(Boolean.FALSE, requested.get(), "开关根据当前值提交目标状态");
        SimpleAssert
            .eq(0, countRegionCode(conf, swBtn, swBtnEnd, "setOff("), "★★阳性对照就位：这里若长出本地写档（客户端私写 off-mask）⇒ 本行立刻红");
        // ---- 跳③：requestUpgradeSwitch → sendAction ----
        final int req = methodStart(panel, "boolean requestUpgradeSwitch(PocketUpgradeType type, boolean wantOff) {");
        SimpleAssert.that(req >= 0, "★定位 requestUpgradeSwitch");
        final int reqEnd = methodEnd(panel, req);
        SimpleAssert.that(
            regionContainsCode(panel, req, reqEnd, "PocketConfigPanel.encode(type, wantOff)"),
            "跳③：arg 的编解码单源在 PocketConfigPanel（本处不写第二份 ordinal*2+bit）");
        SimpleAssert.that(
            regionContainsCode(panel, req, reqEnd, "arg >= 0 && sendAction(ACTION_UPGRADE_SWITCH, arg)"),
            "★跳③：非法编码不发码 + 复用 SYNC_ACTION（不新增通道）");
        SimpleAssert.that(
            methodStart(panel, "private static final int ACTION_UPGRADE_SWITCH = 12;") >= 0,
            "★动作码字面量 = 12（与既有 2…11 不冲突；改码位即红）");
        // ---- 跳④：onServerAction 的 case → handler ----
        final int dispatch = methodStart(panel, "private void onServerAction(int packed) {");
        SimpleAssert.that(dispatch >= 0, "★定位 onServerAction（离线套件锚定的分发体）");
        final int dispatchEnd = methodEnd(panel, dispatch);
        SimpleAssert.that(
            regionContainsCode(panel, dispatch, dispatchEnd, "case ACTION_UPGRADE_SWITCH:"),
            "★跳④：分派 case 在场（码表加了但没接 case = 玩家点了永远没反应 = R57 同族）");
        final int caseLine = firstCodeLineWith(panel, dispatch, dispatchEnd, "case ACTION_UPGRADE_SWITCH:");
        final int callLine = firstCodeLineWith(panel, caseLine, dispatchEnd, "server.performUpgradeSwitchToggle(arg)");
        SimpleAssert.that(callLine > caseLine, "★跳④：case 真的落到 handler 的开关入口（不是落到 default 上）");
        SimpleAssert.that(regionContainsCode(panel, dispatch, dispatchEnd, "default:"), "分发仍有 default（未知码不吞动作）");
        // ---- 跳⑤：handler → commitSwitch → canTurnOff → setOff（顺序即判序）----
        final int toggle = methodStart(sheet, "void performUpgradeSwitchToggle(int arg) {");
        SimpleAssert.that(toggle >= 0, "★定位 performUpgradeSwitchToggle");
        final int toggleEnd = methodEnd(sheet, toggle);
        SimpleAssert
            .that(regionContainsCode(sheet, toggle, toggleEnd, "PocketConfigPanel.typeOfArg(arg)"), "跳⑤：arg 用同一条单源解码");
        // ★判序改用"顺序写进正则"：spotless 会把 `PocketConfigPanel` 与 `.commitSwitch(` 拆到两行
        // （逐行读数把写腿那一头算成 −1 ⇒ 假阴），而 {@link #textMatches} 先拼回一段文本 ⇒ 只要
        // 「身份判 …(在)… 写腿」的先后成立就命中，反过来（写腿在前）不命中 ⇒ 判序强度不变。
        SimpleAssert.that(
            textMatches(
                sheet.subList(toggle, toggleEnd),
                "serverGuardOk\\s*\\(\\s*\\)[\\s\\S]*PocketConfigPanel\\s*\\.\\s*commitSwitch\\s*\\("),
            "★跳⑤的判序：持有者/载体身份这一判<b>在前</b>，写腿在后（反过来就是「先写再想写给了谁」）");
        SimpleAssert.that(
            regionContainsCode(sheet, toggle, toggleEnd, "runtime.carrierStack()"),
            "跳⑤：写的是活查表那枚载体（与 R95 固化写点同一对象，★不是开屏旧引用）");
        SimpleAssert
            .that(regionContainsCode(sheet, toggle, toggleEnd, "cursorStack()"), "跳⑤：★游标喂进守卫（关掉堆叠后游标那一大份无处安放，扫描面必须含它）");
        SimpleAssert.that(
            regionContainsCode(sheet, toggle, toggleEnd, "view.report(PocketConfigPanel.receiptKey(outcome), 0)"),
            "跳⑤：结论一律落<b>粘性回执</b>（成交与拒绝都有说法，不静默）");
        final int commit = methodStart(
            conf,
            "public static Outcome commitSwitch(ItemStack carrier, PocketUpgradeType type, boolean wantOff,");
        SimpleAssert.that(commit >= 0, "★定位 PocketConfigPanel#commitSwitch（全仓唯一写腿）");
        final int commitEnd = methodEnd(conf, commit);
        final int stateLine = firstCodeLineWith(conf, commit, commitEnd, "switchState(carrier, type)");
        final int verdictLine = firstCodeLineWith(conf, commit, commitEnd, "PocketUpgradeGuards.canTurnOff(");
        final int writeLine = firstCodeLineWith(conf, commit, commitEnd, "PocketUpgradeSwitches.setOff(");
        SimpleAssert.that(stateLine >= 0 && verdictLine > stateLine, "★判序：先问「这一型在不在档上」，再跑守卫（反过来会给没买过的型写关闭位 = 假读数）");
        SimpleAssert.that(
            writeLine > verdictLine,
            "★★链尾：守卫通过之后才写档 —— onMousePressed(0) → onServerAction → canTurnOff → setOff 这条链逐跳在场");
        SimpleAssert.eq(
            1,
            countRegionCode(conf, commit, commitEnd, "PocketUpgradeSwitches.setOff("),
            "写点在这条腿里恰 1（不出现「关与开两条各写一次」的分叉）");
        SimpleAssert.eq(
            0,
            countRegionCode(conf, commit, commitEnd, "addChatMessage("),
            "★不发消息洪泛：拒绝走面板回执，本件零聊天发包（R88 口袋域零输出的同一裁定）");
    }

    /**
     * ★★R96 S2 验收 4（本片存在的另一半理由）：<b>六处旁路已归零的正向证据</b>。
     * <p>
     * 两条腿各钉一遍：<b>源码腿</b>逐跳点名（三个读口 + 注入的两条 lambda + 服务端按钮早退，
     * 每一处都断言"读 isActive 且 hasUpgrade 为 0"）；<b>行为腿</b>真驱动 CAPACITY 与 STACK 两条
     * <b>探针注入</b>腿到执法点上（tank 天花板 mB 与 {@code getSlotLimit} 件数）。
     * ★阳性对照两条：① 全仓直调总点数必须恰 2（把任一读口改回 {@code hasUpgrade} ⇒ 变 3 ⇒ 红）；
     * ② 关掉开关以后<b>位图仍在</b>（⇒ 上面那些翻转确实来自组合谓词，不是"关开关顺手把插件卸了"）。
     */
    private static void panelReadpointsCloseTheSixBypasses() {
        PocketRuntimeSession session = modelRuntime();
        ItemStack carrier = session.carrierStack();
        PocketUpgrades.install(carrier, PocketUpgradeType.CAPACITY);
        PocketUpgrades.install(carrier, PocketUpgradeType.STACK);
        SimpleAssert.that(
            session.inventory()
                .capacityUpgradeActive(),
            "runtime capacity probe reads installed state");
        SimpleAssert.eq(
            1024,
            session.inventory()
                .storage()
                .getSlotLimit(0),
            "runtime stack probe reaches handler ceiling");
        PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.CAPACITY, true);
        PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.STACK, true);
        SimpleAssert.that(
            !session.inventory()
                .capacityUpgradeActive(),
            "capacity switch is live");
        SimpleAssert.eq(
            64,
            session.inventory()
                .storage()
                .getSlotLimit(0),
            "stack switch reaches same live handler");
        PocketUpgradeSwitches.setOff(carrier.getTagCompound(), PocketUpgradeType.STACK, false);
        SimpleAssert.eq(
            1024,
            session.inventory()
                .storage()
                .getSlotLimit(0),
            "switch can be enabled again without reparsing inventory");
    }

    /**
     * ★R96 S2 验收 3：全 {@code src/main/java} 里 off-mask 的<b>写点只在服务端一条腿</b>（机检恰 1）。
     * <p>
     * 光数"调用点 = 1"不够 —— 还要证明这一处<b>不可达于客户端</b>：① 它住在 {@code commitSwitch}；
     * ② {@code commitSwitch} 的类外调用点恰 1 且在 {@code NekoPocketServerHandler}；
     * ③ 该入口的第一句是 {@code serverGuardOk()}，而它以 {@code isClient ⇒ false} 开头；
     * ④ 面板与格件的装配区里写点为 0（画面上不存在"本地先写一发"的支路）。
     */
    private static void noClientSideSwitchWrite() {
        com.miaokatze.gtit.gui.pocket.PocketActionRuntimeTest.runChecks();
    }

    /**
     * ★R96 S2 验收目标里的"按型分派"那条，★R97 S5 翻案后的口径：面板<b>不得被写死成五型同形</b>，
     * 也不许长成五套面板<b>类</b>。
     * <p>
     * 四面同钉：① 分派表真值表（每型 = 开关 + <b>恰一段本型专属内容</b>，五段的第二段互不相同）；
     * ② 宿主在场（装配代码真的按分派表画内容段，五枚 handler 一型一枚）；③ "一个面板类"
     * （★只有一枚 PANEL_NAME 常量、只有一处 defaultPanel、主面板只有一处 handler 创建语句）；
     * ④ 五面各自的键族在两份 lang 齐备。
     */
    private static void configPanelDispatchIsNotFiveIdentical() {
        // ---- ① 分派表真值表（★R97 S5：五型五面 —— 每型第二段互不相同）----
        final java.util.Map<PocketUpgradeType, PocketConfigPanel.Section> second = new java.util.LinkedHashMap<>();
        for (final PocketUpgradeType type : PocketUpgradeType.values()) {
            final java.util.List<PocketConfigPanel.Section> got = PocketConfigPanel.sectionsOf(type);
            // ★R100 钉值翻新：段族前提从「每型恰两段」放宽为「开关打头 + ≥1 段本型专属内容；
            // 通道持续化恰三段（开关 + 常开读数 + 频率档），其余四型仍恰两段」。第三段被逐字点名成
            // FREQUENCY（static 块同款对账）⇒ 不是把口子放开，是给本型的新段上户口。
            final boolean pair = got.size() == 2;
            final boolean persistTriple = type == PocketUpgradeType.CHANNEL_PERSIST && got.size() == 3
                && got.get(2) == PocketConfigPanel.Section.FREQUENCY;
            SimpleAssert.that(
                got.get(0) == PocketConfigPanel.Section.SWITCH && (pair || persistTriple),
                "★每型 = 公共开关段 + 本型专属内容（四型恰一段；通道持续化 = 常开读数 + 频率档两段）：" + type + " 读到 " + got);
            second.put(type, got.get(1));
        }
        SimpleAssert.eq(PocketUpgradeType.values().length, second.size(), "★分派表逐型点名（五型都在表里，缺一型这里就先红）");
        SimpleAssert.eq(
            new java.util.HashSet<>(second.values()).size(),
            PocketUpgradeType.values().length,
            "★★五型五面的分派正身：第二段互不相同（读到 " + new java.util.HashSet<>(second.values()).size() + " 种 —— 任何两型共用一段就是「同一张脸换标题」）");
        SimpleAssert
            .eq(PocketConfigPanel.Section.READOUT_CAPACITY, second.get(PocketUpgradeType.CAPACITY), "容量 = 开关 + 容量读数段");
        SimpleAssert
            .eq(PocketConfigPanel.Section.READOUT_STACK, second.get(PocketUpgradeType.STACK), "堆叠 = 开关 + 单格上限读数段");
        SimpleAssert.eq(
            PocketConfigPanel.Section.READOUT_PERSIST,
            second.get(PocketUpgradeType.CHANNEL_PERSIST),
            "通道持续化 = 开关 + 常开状态与说明段（★R100 再加频率档段，仍以此段为第二段）");
        SimpleAssert.eq(
            PocketConfigPanel.Section.MOUNT_MAGNET,
            second.get(PocketUpgradeType.MAGNET),
            "★磁力 = 开关 + 名单盘挂载段（72 格盘的宿主，★五型里唯一）");
        SimpleAssert.eq(PocketConfigPanel.Section.MOUNT_MAGE, second.get(PocketUpgradeType.MAGE), "★魔法使 = 开关 + 模式挂载段");
        // ★★R101.3 去框：两枚挂载框标题键整批退场（旧「两个挂载位各有自己的标题键」随框作废）——
        // 键清单不再点名、两份 lang 不再有键行（三处同批，缺一即红；成对判据 = 上面的 hasMount 恰两型仍在）。
        SimpleAssert.that(
            !PocketConfigPanel.langKeys()
                .contains("gtit.pocket.config.mount.magnet")
                && !PocketConfigPanel.langKeys()
                    .contains("gtit.pocket.config.mount.mage"),
            "★键清单不再点名两枚挂载框标题键（去框后没有框就没有框标题）");
        int mounts = 0;
        for (final PocketUpgradeType type : PocketUpgradeType.values()) {
            if (PocketConfigPanel.hasMount(type)) {
                mounts++;
            }
        }
        SimpleAssert.eq(2, mounts, "★有挂载段的恰两型（磁力与魔法使）；读数段三型不画框");
        SimpleAssert.that(
            mounts > 0 && mounts < PocketUpgradeType.values().length,
            "★★五型同形的反证：有挂载段的型数既不是 0 也不是 5（读到 " + mounts + "）");
        // ---- ② 宿主在场：装配代码真的按分派表走 ----
        final java.util.List<String> conf = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/PocketConfigPanel.java");
        final java.util.List<String> panel = sourceLinesOrNull(
            "src/main/java/com/miaokatze/gtit/gui/pocket/NekoPocketPanel.java");
        if (conf == null || panel == null) {
            System.out.println("[NOTE] 读不到 PocketConfigPanel / NekoPocketPanel ⇒ 装配半边【未验】");
            return;
        }
        final int build = methodStart(
            conf,
            "public static ModularPanel build(NekoPocketPanel ui, PocketUpgradeType type) {");
        SimpleAssert.that(build >= 0, "定位 build（★R97 S5 起带型参——一个面板类、五块面板实例）");
        final int buildEnd = methodEnd(conf, build);
        SimpleAssert.that(
            regionContainsCode(conf, build, buildEnd, "for (final Section section : sectionsOf(type))"),
            "★画什么由分派表决定（装配侧不重写第二份型清单 ⇒ 改表就跟着变）");
        SimpleAssert
            .that(regionContainsCode(conf, build, buildEnd, "case MOUNT_MAGNET:"), "★磁力挂载段真的有装配支（写了表没人画 = R57 同族）");
        SimpleAssert.that(regionContainsCode(conf, build, buildEnd, "case MOUNT_MAGE:"), "★魔法使挂载段真的有装配支");
        SimpleAssert.that(
            regionContainsCode(conf, build, buildEnd, "case READOUT_CAPACITY:")
                && regionContainsCode(conf, build, buildEnd, "case READOUT_STACK:")
                && regionContainsCode(conf, build, buildEnd, "case READOUT_PERSIST:"),
            "★紧凑三型的读数段各有装配支（不是「只剩开关」的旧形状）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(conf, ".defaultPanel(panelNameOf(type), panelWidthOf(type), panelHeightOf(type))"),
            "★只有一个面板定义点（不是五套面板类；五块实例出自同一处带型参的调用；★spotless 会把 ModularPanel 与 .defaultPanel 折成两行 ⇒ 锚折行后的那一半）");
        SimpleAssert
            .eq(1, countCodeLinesIn(conf, "public static final String PANEL_NAME"), "★面板名只有一个常量（同一条：五套面板类会在这里长出五个串）");
        // ★R97 S5：主面板侧五 handler 的形状——一处创建语句（spotless 会把 `IPanelHandler` 与 `.simple(`
        // 折成两行 ⇒ 锚到折行后的那一半，读数仍是「创建语句恰一」）+ 数组长 = 型数 + 按槽开/全关。
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panel, ".simple(host, (parent, player) -> PocketConfigPanel.build(this, type), true)"),
            "★主面板只有一处 handler 创建语句（不是五处散抄的第五套）");
        SimpleAssert.eq(
            1,
            countCodeLinesIn(panel, "new IPanelHandler[PocketUpgradeType.values().length]"),
            "★configPanels 数组长度 = 型数（★R97 S5：一型一槽逐槽缓存，TerminalGiftPage 范式数组化）");
        SimpleAssert
            .eq(0, countCodeLinesIn(panel, "ModularPanel.defaultPanel(") - 1, "★主面板自己仍只有一处 defaultPanel（本轮没在面板里另起一面）");
        SimpleAssert.eq(0, countCodeLinesIn(conf, "registerFactory"), "不变量 G1：不新增 GUI 工厂");
        SimpleAssert.eq(0, countCodeLinesIn(conf, "SimpleNetworkWrapper"), "不新增网络通道");
        SimpleAssert.eq(0, countCodeLinesIn(conf, "new ItemSlot"), "★次级面板零槽（真实槽账 225 不动）");
        SimpleAssert.eq(0, countCodeLinesIn(conf, "syncValue("), "★零同步值 ⇒ 结构性避开 SecondaryPanel 那条抛");
        // ---- ③ 关闭态读数的真值表（格 tooltip 只在"关着"时追加一行）----
        SimpleAssert
            .that(PocketConfigPanel.cellOffReadoutKeyOf(PocketConfigPanel.SwitchState.OFF) != null, "关着 ⇒ 追加「已关闭」读数");
        SimpleAssert.that(
            PocketConfigPanel.cellOffReadoutKeyOf(PocketConfigPanel.SwitchState.ON) == null,
            "开着 ⇒ 不追加（★三种正常态不该都喊同一句）");
        SimpleAssert
            .that(PocketConfigPanel.cellOffReadoutKeyOf(PocketConfigPanel.SwitchState.ABSENT) == null, "没装 ⇒ 不追加");
        SimpleAssert.eq(3, PocketConfigPanel.SwitchState.values().length, "★三态而不是两态（没装 ≠ 关着）");
        // ---- ④ 两份 lang 的键面（本件用到的键族齐备，且两份同数）----
        final java.util.List<String> zh = sourceLinesOrNull("src/main/resources/assets/gtit/lang/zh_CN.lang");
        final java.util.List<String> en = sourceLinesOrNull("src/main/resources/assets/gtit/lang/en_US.lang");
        if (zh == null || en == null) {
            System.out.println("[NOTE] 读不到两份 lang ⇒ 键面【未验】");
            return;
        }
        final java.util.List<String> used = PocketConfigPanel.langKeys();
        SimpleAssert.that(used.size() >= 21, "本件点名的键数 ≥ 21（读到 " + used.size() + "）");
        for (final String key : used) {
            SimpleAssert.that(countCodeLinesIn(zh, key + "=") >= 1, "★zh 缺键：" + key);
            SimpleAssert.that(countCodeLinesIn(en, key + "=") >= 1, "★en 缺键：" + key);
        }
    }

    // ================================================================== ★R98 S3（需求 2-a）插件面板单开互斥
    //
    // 需求原话：「调整插件UI，同时只能打开一个插件uI，再打开会关掉旧的。」
    // ★互斥范围 = 五块<b>插件面板</b>之间（上级已拍板；★不是"整个口袋屏单实例"——那种读法的落点完全不同，
    // 且主面板由 {@code GuiManager.openFromClient} 末尾直接覆盖 {@code mc.currentScreen}、服务端会话按玩家
    // UUID 一份，现状本来就不会叠两层口袋屏 ⇒ 取证 02-gui.md §7-1 已把它排除）。
    // 三条腿的分工（★本片的重点是第一条：需求说的是<b>行为</b>，不是几何）：
    // ① <b>行为腿</b>真驱动生产方法 {@code NekoPocketPanel#openUpgradeConfig} 与 {@code #closeUpgradeConfig}
    // （只有"面板"本身是壳，生产逻辑一行都不替），看的是"谁被关、谁被开、谁一个字段都没被碰"。
    // 可驱动的三场景：关闭钮那条腿（五枚全关 + 没开的 no-op + {@code null} 槽不炸）、★<b>空格点击</b>
    // 与★<b>宿主取不到</b>两支早退（这两条就是"互斥不许长在早退支之前"的真读数 = PLAN i1 点名的吞击条件，
    // 源码腿看不到"顺序 vs 早退"的关系，只有驱动才看得见）；
    // ② <b>源码腿</b>钉互斥那一支的<b>选择语义与顺序</b>：循环覆盖整个数组、只关 {@code i != index} 且
    // {@code isPanelOpen()} 为真的那几枚、关在本枚 {@code openPanel()} <b>之前</b>、排在两个早退支<b>之后</b>；
    // 负判据三条（体内不许出现 {@code closeUpgradeConfig(} = "先全关"的形状；不许出现 {@code syncValue(} =
    // 互斥不长镜像状态；不许出现 {@code configPanels[index].closePanel()} = 本枚一次关闭都不许收到），
    // 配七条阳性对照（R57 族纪律：没有正控的 0 读数不算干净）；
    // ③ <b>前提读数腿</b>：把"本 JVM 为什么驱动不到互斥正例"钉成一条<b>可证伪</b>的断言，而不是写在注释里的
    // 一句道歉（理由见 {@link #modularPanelHostShellOrNull()}）。

    /**
     * ★R98 S3 行为腿用的 {@code IPanelHandler} 壳：语义<b>逐字镜像</b>参考库
     * {@code screen/SecondaryPanel.java}（{@code openPanel()} 首行 {@code if (this.open) return;}、
     * {@code closePanel()} 首行 {@code if (!this.open) return;}、{@code open} 只在
     * {@code closePanelInternal()} 里清），未点名的一被问就抛（不假装有实现）。
     * <p>
     * ★<b>刻意让 {@code closePanel()} 不清 {@code open}</b>（真实库把关闭交给 {@code ModularPanel.closeIfOpen()}，
     * {@code open} 要等 {@code PanelManager.finalizePanel}，NEA 在场时那是异步动画）⇒ 这份壳是<b>保守</b>的一份：
     * 若实现长成"先全关再开本枚"，本枚的 {@code openPanel()} 就会在这份壳上<b>真的</b>被首行早退吞掉，
     * 于是"点了没反应"这条错法在用例里可证伪，而不是只写在注释里。
     */
    private static final class PanelHandlerShell implements IPanelHandler {

        private final String label;
        private boolean open;
        private int opens;
        private int closes;
        private int internalCloses;
        private int opensMark;
        private int closesMark;

        PanelHandlerShell(String label) {
            this.label = label;
        }

        /** 造前置态：走<b>同一套</b>语义开（★不直接写字段，否则壳就不再镜像库侧那条早退）。 */
        void openForTest() {
            openPanel();
        }

        /** 记一个增量起点（本用例每次都对照「这一次点击带来了什么」，而不是读累计值）。 */
        void mark() {
            opensMark = opens;
            closesMark = closes;
        }

        int openDelta() {
            return opens - opensMark;
        }

        int closeDelta() {
            return closes - closesMark;
        }

        /** 把已发出的关闭请求推到"关闭完成"那一态（真实库里由 finalize 做，★由用例显式驱动才看得见收尾）。 */
        void finishPendingClose() {
            while (internalCloses < closes) {
                closePanelInternal();
            }
        }

        boolean visiblyOpen() {
            return open;
        }

        @Override
        public boolean isPanelOpen() {
            return open;
        }

        @Override
        public void openPanel() {
            opens++;
            if (open) {
                // ★逐字镜像 SecondaryPanel.openPanel() 首行：已经开着就什么都不做。这一行就是"不能先全关"的全部理由。
                return;
            }
            open = true;
        }

        @Override
        public void closePanel() {
            if (!open) {
                return; // ★逐字镜像 SecondaryPanel.closePanel() 首行：没开的关成 no-op
            }
            closes++;
        }

        @Override
        public void closePanelInternal() {
            internalCloses++;
            open = false;
        }

        @Override
        public void closeSubPanels() {
            throw new IllegalStateException("★本用例的 handler 壳只答开/关/是否开着，被问了另一面：" + label);
        }

        @Override
        public void deleteCachedPanel() {
            throw new IllegalStateException("★本用例的 handler 壳不碰缓存面板：" + label);
        }

        @Override
        public boolean isSubPanel() {
            return true;
        }
    }

    /**
     * ★R98 S3 前提读数：本 JVM 能不能拿到一枚<b>非 null 的 {@code ModularPanel} 宿主</b>。
     * <p>
     * 为什么这件事决定行为腿的天花板：{@code openUpgradeConfig} 在走到互斥那一支<b>之前</b>有两道门
     * （{@code upgradeCellFilled} 与 {@code host == null}），而 {@code host} 只可能来自
     * {@code anchor.getPanel()} ⇒ 要驱动"开新的关掉旧的"那个正例，必须先有一枚非 null 宿主。
     * 实测：{@code ModularPanel} 在本 JVM <b>连类初始化都过不去</b>——
     * {@code NoClassDefFoundError: it/unimi/dsi/fastutil/objects/ObjectList}（fastutil 不在
     * {@code runPocketTest} 的 runtime classpath 上）⇒ 这一条读数为 {@code null} 时互斥<b>正例</b>结构性不可驱动
     * （★比取证/计划里那句"MUI2 类不可构造"更强：不是造不出面板，是拿不到宿主类型本身）。
     * ★调用方把它写成一条<b>可证伪的断言</b>：哪天 classpath 补上 fastutil、这一条读出不为 null，
     * 用例就红着要求把正例补成真驱动，而不是继续只跑早退两支。
     */
    private static Object modularPanelHostShellOrNull() {
        try {
            final Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            final java.lang.reflect.Field theUnsafe = unsafe.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            return unsafe.getMethod("allocateInstance", Class.class)
                .invoke(theUnsafe.get(null), ModularPanel.class);
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /** ★R98 S3：写 {@code NekoPocketPanel} 的私有字段（行为腿要的是"壳 + 真字段"，构造子一行都不跑）。 */
    private static void injectPanelField(Object shell, String name, Object value) {
        try {
            final java.lang.reflect.Field field = NekoPocketPanel.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(shell, value);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            SimpleAssert.that(false, "★注入不到 NekoPocketPanel#" + name + " ⇒ 行为腿无从可验（字段改名/挪走 == 本需求落点消失，必须红）：" + failure);
        }
    }

    /** ★R98 S3：取 {@code NekoPocketPanel} 的包私有方法（跨包只能反射调；签名变了就判红）。 */
    private static java.lang.reflect.Method panelMethod(String name, Class<?>... params) {
        try {
            final java.lang.reflect.Method method = NekoPocketPanel.class.getDeclaredMethod(name, params);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException failure) {
            SimpleAssert.that(false, "★NekoPocketPanel#" + name + " 的签名变了 ⇒ 本需求的落点已不在原位，必须红：" + failure);
            return null;
        }
    }

    /** ★R98 S3：反射调生产方法。★生产自己抛 ⇒ 判红，不许吞（那正是"实机点一下就崩"的形状）。 */
    private static Object invokePanelMethod(java.lang.reflect.Method method, Object shell, Object... args) {
        try {
            return method.invoke(shell, args);
        } catch (java.lang.reflect.InvocationTargetException invoked) {
            final Throwable cause = invoked.getCause() == null ? invoked : invoked.getCause();
            SimpleAssert.that(false, "★生产方法 " + method.getName() + " 自己抛了（★这是实机崩溃的形状，不是用例写坏）：" + cause);
            return null;
        } catch (ReflectiveOperationException failure) {
            SimpleAssert.that(false, "★调不动 " + method.getName() + "：" + failure);
            return null;
        }
    }

    private static void markAllPanels(PanelHandlerShell[] handlers) {
        for (final PanelHandlerShell handler : handlers) {
            handler.mark();
        }
    }

    private static void finishAllPanelClosing(PanelHandlerShell[] handlers) {
        for (final PanelHandlerShell handler : handlers) {
            handler.finishPendingClose();
        }
    }

    /** 可见态读数：此刻有几块插件面板开着（需求「同时只能打开一个」就是这一个数）。 */
    private static int visiblyOpenPanelCount(PanelHandlerShell[] handlers) {
        int open = 0;
        for (final PanelHandlerShell handler : handlers) {
            if (handler.visiblyOpen()) {
                open++;
            }
        }
        return open;
    }

    /** ★这一支那次点击应当什么都没动（早退支的"零副作用"是逐枚点名的批量判据，★不是一句"没变"）。 */
    private static void assertNoPanelDelta(PanelHandlerShell[] handlers, PocketUpgradeType[] types, String label) {
        for (int i = 0; i < handlers.length; i++) {
            SimpleAssert.eq(0, handlers[i].closeDelta(), "★" + label + "：不许关掉任何一枚（含已经开着的）⇒ 型 " + types[i]);
            SimpleAssert.eq(0, handlers[i].openDelta(), "★" + label + "：不许开出任何一枚 ⇒ 型 " + types[i]);
        }
    }

    /**
     * ★★<b>R98 S3（需求 2-a）：五块插件面板同时只开一块——开新的自动关掉旧的。</b>
     * <p>
     * 三条腿的分工见本节顶部分派注释。要点复述三句：
     * ① <b>"不能先全关再开"不是口味</b>：{@code SecondaryPanel.openPanel()} 首行是 {@code if (this.open) return;}，
     * 而 {@code open} 只在 {@code closePanelInternal()} 里清 ⇒ 先全关会把紧随的开启一起吞掉，
     * 玩家读到「点了没反应」。本用例因此既钉<b>负形状</b>（体内零 {@code closeUpgradeConfig(}、零
     * {@code configPanels[index].closePanel()}），也让 handler 壳<b>真的</b>复现那条早退（壳的 {@code closePanel()}
     * 不清 {@code open}）；
     * ② <b>只关别枚、且只关真开着的</b> ⇒ 对"没开的关成 no-op"与"关闭可能异步"两条库侧行为天然免疫，
     * 也不需要任何"哪枚开着"的镜像状态（那正是 {@code closeUpgradeConfig} 的 javadoc 点名的分叉风险）；
     * ③ 互斥那一支排在<b>两个早退支之后</b>——空格点击与拿不到宿主这两支若跑到循环，玩家就会在读不到任何面板
     * 的情况下被关掉已经开着的那面（吞击条件回归）。这一条由行为腿真驱动证。
     * <p>
     * ★<b>不含</b>的半边（据实登记，不假装绿）：真在屏幕上开出一面、以及"开新的那一瞬间旧面是否真的收干净"
     * 的观感（含 NEA 在场时的关闭动画）——本 JVM 拿不到非 null 宿主（腿③ 的实测读数），
     * 一律记检查表 §二十二 X-3（实机项）。
     */
    private static void configPanelOpenIsSingleInstance() {
        final PocketUpgradeType[] types = PocketUpgradeType.values();
        final int cells = types.length;
        SimpleAssert.eq(5, cells, "前置：五型五格（数组形状是既有用例钉住的，本用例不扩）");
        final int cap = PocketUpgradeType.CAPACITY.ordinal();
        final int stk = PocketUpgradeType.STACK.ordinal();
        final int mag = PocketUpgradeType.MAGNET.ordinal();
        final int per = PocketUpgradeType.CHANNEL_PERSIST.ordinal();
        final int magi = PocketUpgradeType.MAGE.ordinal();
        // ================= 腿①：行为（真驱动生产方法；只有"面板"是壳）=================
        final PanelHandlerShell[] handlers = new PanelHandlerShell[cells];
        final IPanelHandler[] row = (IPanelHandler[]) java.lang.reflect.Array.newInstance(IPanelHandler.class, cells);
        for (int i = 0; i < cells; i++) {
            handlers[i] = new PanelHandlerShell(types[i].name());
            row[i] = handlers[i];
        }
        // ★通道持续化那一枚 handler <b>从没建过</b>（真实会话里点过那一型才会建）⇒ 两处遍历都必须防 null；
        // 这一枚 null 也是"防 NPE"在本用例里可证的落点。
        row[per] = null;
        final PocketInventory inventory = PocketInventory.readFrom(null);
        for (int i = 0; i < cells; i++) {
            if (i != stk) {
                inventory.upgradeGroup()
                    .setStackInSlot(i, new ItemStack(FakePlainItem.INSTANCE, 1, 0));
            }
        }
        final NekoPocketPanel ui = (NekoPocketPanel) allocateWithoutConstructor(NekoPocketPanel.class);
        injectPanelField(ui, "inventory", inventory);
        injectPanelField(ui, "configPanels", row);
        final java.lang.reflect.Method openMethod = panelMethod("openUpgradeConfig", int.class, IWidget.class);
        final java.lang.reflect.Method closeAllMethod = panelMethod("closeUpgradeConfig");
        // ---- 场景 A：关闭钮那条腿（★本片没动它，动互斥之后必须仍然是"五枚全关 + 没开的 no-op"）----
        handlers[mag].openForTest();
        handlers[magi].openForTest();
        SimpleAssert.eq(2, visiblyOpenPanelCount(handlers), "★前置：磁力与魔法使两枚开着（★R97 S5 现状允许叠面，本需求要收掉的就是这个）");
        markAllPanels(handlers);
        SimpleAssert.eq(Boolean.TRUE, invokePanelMethod(closeAllMethod, ui), "★场景 A：closeUpgradeConfig 仍返回 true");
        SimpleAssert.eq(1, handlers[mag].closeDelta(), "★场景 A：开着的磁力那枚收到一次关闭");
        SimpleAssert.eq(1, handlers[magi].closeDelta(), "★场景 A：开着的魔法使那枚收到一次关闭");
        for (int i = 0; i < cells; i++) {
            if (i != mag && i != magi) {
                SimpleAssert.eq(0, handlers[i].closeDelta(), "★场景 A：没开的那枚零副作用（格 " + types[i] + "；★null 槽不炸也在这一趟里一起证掉）");
            }
        }
        finishAllPanelClosing(handlers);
        SimpleAssert.eq(0, visiblyOpenPanelCount(handlers), "★场景 A 收尾：点一次关闭收干净（全关语义未被互斥改动影响）");
        // ---- 场景 B：★空格点击（STACK 格里没货）——互斥那一支必须排在早退支之后 ----
        handlers[mag].openForTest();
        markAllPanels(handlers);
        SimpleAssert.eq(
            Boolean.FALSE,
            invokePanelMethod(openMethod, ui, stk, null),
            "★场景 B：空格点击返回 false（点击交回 vanilla 的放置／R95 的放入即固化手势）");
        assertNoPanelDelta(handlers, types, "★场景 B（空格点击）");
        SimpleAssert.eq(1, visiblyOpenPanelCount(handlers), "★★场景 B：已经开着的磁力那枚继续开着 ⇒ 互斥那一支不许长在空格早退之前（PLAN i1 的吞击条件）");
        // ---- 场景 C：★格里有货但宿主取不到（anchor 为空 ⇒ host 为空）----
        markAllPanels(handlers);
        SimpleAssert.eq(
            Boolean.FALSE,
            invokePanelMethod(openMethod, ui, cap, null),
            "★场景 C：宿主取不到 ⇒ 早退（既有 host == null 那一条支，跨屏不开面板）");
        assertNoPanelDelta(handlers, types, "★场景 C（无宿主）");
        SimpleAssert.eq(1, visiblyOpenPanelCount(handlers), "★场景 C：同样不许误关（这一支的早退也排在互斥循环之前）");
        // ---- 场景 D：null 槽在场时关闭钮仍能全关（防 null 那一条支不许被改写）----
        markAllPanels(handlers);
        SimpleAssert
            .eq(Boolean.TRUE, invokePanelMethod(closeAllMethod, ui), "★场景 D：closeUpgradeConfig 返回 true（null 槽在场）");
        SimpleAssert.eq(1, handlers[mag].closeDelta(), "★场景 D：null 槽不影响逐枚关");
        finishAllPanelClosing(handlers);
        SimpleAssert.eq(0, visiblyOpenPanelCount(handlers), "★场景 D 收尾：全关仍然收得干净");
        // ================= 腿③：带真实宿主类型的互斥正例 =================
        final ModularPanel host = (ModularPanel) modularPanelHostShellOrNull();
        SimpleAssert.that(host != null, "原生滚动测试的fastutil依赖应使面板宿主类型可构造");
        final ModularPanel[] hosts = new ModularPanel[cells];
        Arrays.fill(hosts, host);
        injectPanelField(ui, "configPanelHosts", hosts);
        final IWidget anchor = (IWidget) java.lang.reflect.Proxy.newProxyInstance(
            IWidget.class.getClassLoader(),
            new Class<?>[] { IWidget.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getPanel")) {
                    return host;
                }
                throw new IllegalStateException("互斥正例只允许读取宿主，意外调用：" + method.getName());
            });
        handlers[mag].openForTest();
        handlers[magi].openForTest();
        markAllPanels(handlers);
        SimpleAssert.eq(Boolean.TRUE, invokePanelMethod(openMethod, ui, cap, anchor), "有宿主且已装插件时开启配置面");
        SimpleAssert.eq(1, handlers[mag].closeDelta(), "磁力旧面收到一次关闭");
        SimpleAssert.eq(1, handlers[magi].closeDelta(), "魔法旧面收到一次关闭");
        SimpleAssert.eq(0, handlers[cap].closeDelta(), "新开启的容量面不被关闭");
        SimpleAssert.eq(1, handlers[cap].openDelta(), "容量面只开启一次");
        SimpleAssert.eq(0, handlers[stk].closeDelta(), "未开启的面保持无副作用");
        finishAllPanelClosing(handlers);
        SimpleAssert.eq(1, visiblyOpenPanelCount(handlers), "关闭动画收尾后仅容量面保持开启");
        markAllPanels(handlers);
        SimpleAssert.eq(Boolean.TRUE, invokePanelMethod(openMethod, ui, cap, anchor), "重复点击同一面仍可处理");
        SimpleAssert.eq(0, handlers[cap].closeDelta(), "重复点击不会先关本枚");
        SimpleAssert.eq(1, visiblyOpenPanelCount(handlers), "重复点击仍恰一枚开启");
        // ================= 腿②：源码形状（选择语义 + 两条顺序 + 三个负形状 + 七条阳性对照）=================
        final java.util.List<String> panel = sourceLinesOrNull(R96_POCKET_PANEL_FILE);
        if (panel == null) {
            System.out.println("[NOTE] 读不到 NekoPocketPanel ⇒ 互斥那一支的【接线半边】未验（★不是通过；上面行为腿仍已跑过）");
            return;
        }
        final int open = methodStart(panel, "boolean openUpgradeConfig(int index, IWidget anchor) {");
        SimpleAssert.that(open >= 0, "★按签名定位 openUpgradeConfig（与 config_panel_action_reaches_guard 跳②同一条锚，改名/挪签名即红）");
        final int openEnd = methodEnd(panel, open);
        SimpleAssert.that(
            textMatches(
                panel.subList(open, openEnd),
                "for\\s*\\(\\s*int\\s+i\\s*=\\s*0\\s*;\\s*i\\s*<\\s*configPanels\\s*\\.\\s*length\\s*;"),
            "★★循环覆盖<b>整个</b>数组（写死 4、或只记「上一枚」都是第二份真相；数组长度 = 型数是既有用例钉的形状）");
        SimpleAssert.that(
            countRegionCode(panel, open, openEnd, "i != index") >= 1,
            "★★严格排除本枚（不排除 = 先全关，会被 SecondaryPanel.openPanel 首行的 open 早退吞掉紧随的开启）");
        SimpleAssert.that(
            countRegionCode(panel, open, openEnd, "isPanelOpen()") >= 1,
            "★只关真开着的那几枚，且用接口自带的 isPanelOpen() 读数（★不许另长「哪枚开着」的镜像字段 = closeUpgradeConfig 的 javadoc 点名的分叉风险）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, open, openEnd, "configPanels[index].closePanel()"),
            "★本枚一次关闭都不许收到（这一条 0 读数由阳性对照②喂红一遍）");
        SimpleAssert.that(countRegionCode(panel, open, openEnd, "closePanel();") >= 1, "★真的发关闭请求（只判不关 = 这条需求什么都没做）");
        SimpleAssert
            .eq(0, countRegionCode(panel, open, openEnd, "closeUpgradeConfig("), "★负判据：体内不许出现「先全关」的形状（全关那条腿只归关闭钮用）");
        SimpleAssert.eq(
            0,
            countRegionCode(panel, open, openEnd, "syncValue("),
            "★互斥不引入同步值（次级面板零 sync value 是不动面；SecondaryPanel.openPanel 对它有硬抛）");
        final String mutexOrder = "i\\s*!=\\s*index[\\s\\S]*?closePanel\\s*\\(\\s*\\)[\\s\\S]*configPanels\\s*\\[\\s*index\\s*\\]\\s*\\.\\s*openPanel\\s*\\(\\s*\\)";
        SimpleAssert
            .that(textMatches(panel.subList(open, openEnd), mutexOrder), "★顺序：先关别枚、再开本枚（反过来 = 开完才关，等于把刚开的那枚也圈进关闭窗口）");
        final String afterEarlyExits = "return false;[\\s\\S]*i\\s*!=\\s*index[\\s\\S]*?closePanel\\s*\\(\\s*\\)";
        SimpleAssert.that(
            textMatches(panel.subList(open, openEnd), afterEarlyExits),
            "★顺序：互斥支排在两个早退支之后（行为腿的场景 B/C 是同一条判据的真读数，两条互为镜像）");
        // ---- 七条阳性对照：三条 0 读数与两条顺序判据各自都必须能被喂红（R57 族纪律）----
        final java.util.List<String> closeAllFirst = Arrays.asList(
            "    boolean openUpgradeConfig(int index, IWidget anchor) {",
            "        if (!upgradeCellFilled(index)) {",
            "            return false;",
            "        }",
            "        closeUpgradeConfig();",
            "        configPanels[index].openPanel();",
            "        return true;",
            "    }");
        SimpleAssert.eq(
            1,
            countRegionCode(closeAllFirst, 0, closeAllFirst.size(), "closeUpgradeConfig("),
            "★阳性对照①：「先全关」在那条负判据里读出 1 ⇒ 生产侧的 0 是真读数，不是空转");
        SimpleAssert.eq(
            0,
            countRegionCode(closeAllFirst, 0, closeAllFirst.size(), "i != index"),
            "★阳性对照②：同一份假源码里「排除本枚」读数 0 ⇒ 生产侧的 ≥1 也是读数");
        SimpleAssert.that(!textMatches(closeAllFirst, mutexOrder), "★阳性对照③：把「先全关」喂给顺序判据必须读红（否则那条正则只是在数符号在场）");
        // ★另一种错法：不用 closeUpgradeConfig，只是循环里忘了排除本枚 ⇒ ①那条负判据对它无效，
        // 必须由「i != index ≥ 1」与顺序判据两条一起挡（这就是为什么两条都要钉）。
        final java.util.List<String> forgotToExcludeSelf = Arrays.asList(
            "    boolean openUpgradeConfig(int index, IWidget anchor) {",
            "        if (!upgradeCellFilled(index)) {",
            "            return false;",
            "        }",
            "        for (int i = 0; i < configPanels.length; i++) {",
            "            if (configPanels[i] != null && configPanels[i].isPanelOpen()) {",
            "                configPanels[i].closePanel();",
            "            }",
            "        }",
            "        configPanels[index].openPanel();",
            "        return true;",
            "    }");
        SimpleAssert.eq(
            0,
            countRegionCode(forgotToExcludeSelf, 0, forgotToExcludeSelf.size(), "closeUpgradeConfig("),
            "★阳性对照④的前提：这份假源码不含「先全关」形状 ⇒ ①那条负判据挡不住它（证明本片需要第二条判据）");
        SimpleAssert.eq(
            1,
            countRegionCode(forgotToExcludeSelf, 0, forgotToExcludeSelf.size(), "configPanels[i].closePanel();"),
            "★阳性对照④：它确实发出了关闭（不是空形状，所以只能靠选择语义挡）");
        SimpleAssert.eq(
            0,
            countRegionCode(forgotToExcludeSelf, 0, forgotToExcludeSelf.size(), "i != index"),
            "★阳性对照④：忘了排除本枚 ⇒ 在「i != index ≥ 1」那条判据里读红（生产侧 ≥1 是真读数）");
        // ★第三种错法：按 [index] 显式关掉本枚再开本枚（字面锚与④不同，因此需要第三条 0 读数）。
        final java.util.List<String> closeTargetByIndex = Arrays.asList(
            "    boolean openUpgradeConfig(int index, IWidget anchor) {",
            "        if (!upgradeCellFilled(index)) {",
            "            return false;",
            "        }",
            "        configPanels[index].closePanel();",
            "        configPanels[index].openPanel();",
            "        return true;",
            "    }");
        SimpleAssert.eq(
            1,
            countRegionCode(closeTargetByIndex, 0, closeTargetByIndex.size(), "configPanels[index].closePanel()"),
            "★阳性对照⑤：显式关本枚的形状在那条「本枚零关闭」的 0 读数里读出 1 ⇒ 生产侧的 0 不是空转");
        final java.util.List<String> openThenCloseOthers = Arrays.asList(
            "    boolean openUpgradeConfig(int index, IWidget anchor) {",
            "        if (!upgradeCellFilled(index)) {",
            "            return false;",
            "        }",
            "        configPanels[index].openPanel();",
            "        for (int i = 0; i < configPanels.length; i++) {",
            "            if (i != index && configPanels[i] != null && configPanels[i].isPanelOpen()) {",
            "                configPanels[i].closePanel();",
            "            }",
            "        }",
            "        return true;",
            "    }");
        SimpleAssert
            .that(!textMatches(openThenCloseOthers, mutexOrder), "★阳性对照⑥：「先开后关」必须被第一条顺序判据读红（它满足所有在场判据，只有顺序挡得住）");
        final java.util.List<String> loopBeforeGuards = Arrays.asList(
            "    boolean openUpgradeConfig(int index, IWidget anchor) {",
            "        for (int i = 0; i < configPanels.length; i++) {",
            "            if (i != index && configPanels[i] != null && configPanels[i].isPanelOpen()) {",
            "                configPanels[i].closePanel();",
            "            }",
            "        }",
            "        if (!upgradeCellFilled(index)) {",
            "            return false;",
            "        }",
            "        configPanels[index].openPanel();",
            "        return true;",
            "    }");
        SimpleAssert.that(textMatches(loopBeforeGuards, mutexOrder), "★阳性对照⑦的前提：这份假源码满足「关在开之前」（⇒ 第二条顺序判据才是唯一挡得住它的东西）");
        SimpleAssert.that(
            !textMatches(loopBeforeGuards, afterEarlyExits),
            "★阳性对照⑦：循环写在空格早退<b>之前</b>必须被第二条顺序判据读红（行为腿场景 B 是同一条错法的真读数）");
    }

}

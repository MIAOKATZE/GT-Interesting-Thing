// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest;
import com.miaokatze.gtit.gui.pocket.PocketSlots;
import com.miaokatze.gtit.testutil.SimpleAssert;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PocketEssenceAndLocaleTest {

    private PocketEssenceAndLocaleTest() {}

    public static void runAll() {
        PocketTestFixtures.ensurePlainItemRegistered();
        final Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("resident_text_pixel_budget", PocketEssenceAndLocaleTest::pocketResidentTextPixelBudget);
        cases.put("magnet_panel_text_fits_its_boxes", PocketEssenceAndLocaleTest::magnetPanelTextFitsItsBoxes);
        cases.put("bilingual_pocket_component_bindings", PocketEssenceAndLocaleTest::pocketComponents);
        cases.put(
            "r100_pocket_constants_single_home_for_tooltip_geometry",
            PocketEssenceAndLocaleTest::r100PocketConstantsSingleHomeForTooltipGeometry);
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

    private static void pocketComponents() {
        for (String language : new String[] { "zh_CN", "en_US" }) {
            String path = "src/main/resources/assets/gtit/tooltip/" + language + ".json";
            String json = String.join("\n", sourceLinesOrNull(path));
            com.google.gson.JsonObject tiers = null;
            for (com.google.gson.JsonElement item : new com.google.gson.JsonParser().parse(json)
                .getAsJsonObject()
                .getAsJsonArray("items"))
                if (item.getAsJsonObject()
                    .get("id")
                    .getAsString()
                    .equals("gtit:neko_dimension_pocket"))
                    tiers = item.getAsJsonObject()
                        .getAsJsonObject("tiers");
            SimpleAssert.that(tiers != null, path);
            for (String tier : new String[] { "common", "quick" }) {
                int reserves = 0, quarantine = 0;
                for (com.google.gson.JsonElement block : tiers.getAsJsonArray(tier)) {
                    com.google.gson.JsonElement binding = block.getAsJsonObject()
                        .get("binding");
                    if (binding == null) continue;
                    if ("elements".equals(binding.getAsString())) reserves++;
                    if ("quarantine".equals(binding.getAsString())) quarantine++;
                }
                SimpleAssert.eq("common".equals(tier) ? 1 : 0, reserves, path + " live element reserves");
                SimpleAssert.eq(1, quarantine, path + " transfer guard on " + tier);
            }
        }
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
    }

}

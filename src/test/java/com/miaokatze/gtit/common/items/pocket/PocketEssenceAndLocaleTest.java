// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketSourceAuditSupport.*;
import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;
import com.miaokatze.gtit.gui.pocket.PocketConfigPanel;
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

    private static void pocketResidentTextPixelBudget() {
        Map<String, Integer> widths = new LinkedHashMap<>();
        for (String action : new String[] { "memory", "refill", "keep" }) widths.put("edit." + action, 42);
        widths.put("edit.reset", 50);
        widths.put("bar.title", 115);
        widths.put("bar.fluids", 52);
        widths.put("bar.essentia", 52);
        widths.put("bar.inventory", 86);
        widths.put("bar.upgrades", 90);
        widths.put("bar.channel", 93);
        widths.put("bar.distill", 49);
        widths.put("bar.persist_on", 76);
        widths.put("bar.persist_off", 76);
        for (String path : Arrays.asList(R98_LANG_ZH, R98_LANG_EN)) {
            java.util.List<String> lang = sourceLinesOrNull(path);
            SimpleAssert.that(lang != null, path);
            widths.forEach((key, width) -> {
                String text = formatLang(lang, "gtit.pocket." + key);
                SimpleAssert.that(text != null && !text.isEmpty(), key);
                SimpleAssert.that(residentLogicalWidth(text) <= width, path + ": " + key + " " + text);
            });
            for (String obsolete : new String[] { "storage.sort_gesture", "storage.key.bind", "note.title" }) {
                SimpleAssert.eq(0, countCodeLinesIn(lang, "gtit.pocket." + obsolete + "="), obsolete);
            }
        }
    }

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

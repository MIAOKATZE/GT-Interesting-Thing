// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.preset.DefaultTradeSources;
import com.miaokatze.gtit.trade.preset.PresetFileTransaction;
import com.miaokatze.gtit.trade.preset.TradePresetLayout;

import cpw.mods.fml.common.Loader;

/** Real page/trade edit entry points and bounded journal recovery, confined to a temporary game root. */
public final class TradeEditTransactionTest {

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(TradeEditTransactionTest.class, args)) return;
        Path root = Files.createTempDirectory("gtit-combined-edit-");
        Field config = ReflectTestHelper.field(Loader.class, "canonicalConfigDir");
        Object previous = config.get(Loader.instance());
        Field defaults = ReflectTestHelper.field(DefaultContentConfig.class, "tradeGroups");
        boolean previousDefaults = defaults.getBoolean(null);
        try {
            Files.createDirectories(root.resolve("config"));
            config.set(
                Loader.instance(),
                root.resolve("config")
                    .toFile());
            defaults.setBoolean(null, false);
            NekoTradeConfig.setDefaultTradesSuppressed(true);
            NekoPageConfig.NekoPageData pages = new NekoPageConfig.NekoPageData();
            pages.getPages()
                .add(new NekoPageEntry(1, "before", "minecraft:chest", 0, false));
            NekoTradeConfig.NekoTradeData trades = new NekoTradeConfig.NekoTradeData();
            NekoTradeEntry entry = new NekoTradeEntry();
            entry.setId("combined-edit");
            entry.setTabId(1);
            trades.getTrades()
                .add(entry);
            NekoPageConfig.saveWithTrades(pages, trades);
            Path pageFile = root.resolve("config/gtit/trade/pages.json");
            Path tradeFile = root.resolve("config/gtit/trade/trades/tab_1.json");
            byte[] pageBefore = Files.readAllBytes(pageFile), tradeBefore = Files.readAllBytes(tradeFile);
            Path blockedReceiptParent = root.resolve("config/gtit/trade/integrated");
            Files.write(blockedReceiptParent, new byte[] { 9 });
            pages.getPages()
                .get(0)
                .setName("receipt-must-not-commit");
            boolean receiptFailed = false;
            try {
                NekoPageConfig.saveWithTrades(
                    pages,
                    trades,
                    java.util.Collections.singletonMap(1, 77),
                    java.util.Collections
                        .singletonMap("config/gtit/trade/integrated/combined-edit.json", new byte[] { 3 }));
            } catch (RuntimeException expected) {
                receiptFailed = true;
            }
            check(
                receiptFailed && Arrays.equals(pageBefore, Files.readAllBytes(pageFile))
                    && Arrays.equals(tradeBefore, Files.readAllBytes(tradeFile))
                    && !Files.exists(root.resolve("config/gtit/trade/order_watermark.json")),
                "late ownership receipt failure rolls back page/trade/watermark as one edit");
            Files.delete(blockedReceiptParent);
            pages.getPages()
                .get(0)
                .setName("before");
            Path managed = root.resolve(TradePresetLayout.PAGES_PATH);
            Files.createDirectories(managed.getParent());
            Files.createDirectory(managed);
            pages.getPages()
                .get(0)
                .setName("after");
            boolean failed = false;
            try {
                NekoPageConfig.saveWithTrades(pages, trades);
            } catch (RuntimeException expected) {
                failed = true;
            }
            check(
                failed && Arrays.equals(pageBefore, Files.readAllBytes(pageFile))
                    && Arrays.equals(tradeBefore, Files.readAllBytes(tradeFile)),
                "later page preparation failure preserves both earlier files");
            Files.delete(managed);
            NekoPageRegistry.applySyncedPages(NekoPageConfig.load());
            long version = NekoPageRegistry.getVersion();
            Path blocked = root.resolve("config/gtit/trade/trades/tab_3.json");
            Files.createDirectory(blocked);
            failed = false;
            try {
                NekoPageRegistry.deletePage(1);
            } catch (RuntimeException expected) {
                failed = true;
            }
            check(
                failed && NekoPageRegistry.hasPage(1)
                    && NekoPageRegistry.getVersion() == version
                    && Arrays.equals(pageBefore, Files.readAllBytes(pageFile))
                    && Arrays.equals(tradeBefore, Files.readAllBytes(tradeFile)),
                "failed delete publishes neither disk metadata nor the in-memory page/version");
            Files.delete(blocked);
            NekoPageRegistry.deletePage(1);
            check(
                !NekoPageRegistry.hasPage(1) && !Files.exists(tradeFile)
                    && NekoTradeConfig.load()
                        .getTrades()
                        .get(0)
                        .getTabId() == 3,
                "successful delete commits page removal and relocated trade together");
            Path first = root.resolve("MiaoTrade/first.json"), second = root.resolve("MiaoTrade/second.json");
            Files.createDirectories(first.getParent());
            Files.write(first, new byte[] { 1 });
            Files.write(second, new byte[] { 2 });
            Path journal = root.resolve("config/gtit/trade/preset_transaction.json");
            String recovery = "{\"before\":{\"MiaoTrade/first.json\":\"!invalid-base64!\",\"MiaoTrade/second.json\":\""
                + Base64.getEncoder()
                    .encodeToString(new byte[] { 3 })
                + "\"}}";
            Files.write(journal, recovery.getBytes(StandardCharsets.UTF_8));
            failed = false;
            try {
                new PresetFileTransaction(root).recover();
            } catch (java.io.IOException expected) {
                failed = true;
            }
            check(
                failed && Arrays.equals(new byte[] { 1 }, Files.readAllBytes(first))
                    && Arrays.equals(new byte[] { 2 }, Files.readAllBytes(second))
                    && Files.exists(journal),
                "all journal payloads are validated before any restoration; damaged journal stays available for repair");
            Files.delete(journal);
            NekoTradeConfig.raiseOrderWatermark(3, 500);
            check(
                Files.readAllBytes(root.resolve("config/gtit/trade/order_watermark.json")).length > 0,
                "watermark uses the same allowed transaction path");
            com.miaokatze.gtit.trade.api.NekoTradeGroupDef queued = new com.miaokatze.gtit.trade.api.NekoTradeGroupDef(
                "queue-snapshot",
                1);
            com.miaokatze.gtit.trade.api.NekoTradeIntegrationAPI.registerTradeGroup(queued);
            queued.setVersion(9);
            Field pending = ReflectTestHelper
                .field(com.miaokatze.gtit.trade.api.NekoTradeIntegrationAPI.class, "PENDING");
            java.util.Queue<?> queue = (java.util.Queue<?>) pending.get(null);
            Object copied = queue.poll();
            check(
                copied instanceof com.miaokatze.gtit.trade.api.NekoTradeGroupDef
                    && ((com.miaokatze.gtit.trade.api.NekoTradeGroupDef) copied).getVersion() == 1,
                "later caller mutation cannot change queued registration snapshot");
            checkClearPage(root);
            defaults.setBoolean(null, true);
            Files.write(
                root.resolve("config/gtit/trade/preset_state.json"),
                "{\"selectedIds\":[\"gtit-caravan-tech\",\"gtit-ae-basic\"]}".getBytes(StandardCharsets.UTF_8));
            checkClearBuiltin(-400001, true);
            Path override = root.resolve("config/gtit/trade/default_overrides/gtit-base.json");
            JsonObject raw = new JsonParser().parse(new String(Files.readAllBytes(override), StandardCharsets.UTF_8))
                .getAsJsonObject();
            JsonObject sibling = raw.getAsJsonArray("tabs")
                .get(0)
                .getAsJsonObject();
            sibling.addProperty("futureExtension", 888);
            Files.write(
                override,
                raw.toString()
                    .getBytes(StandardCharsets.UTF_8));
            checkClearBuiltin(-400081, true);
            check(
                sibling.equals(
                    new JsonParser().parse(new String(Files.readAllBytes(override), StandardCharsets.UTF_8))
                        .getAsJsonObject()
                        .getAsJsonArray("tabs")
                        .get(0)),
                "clearing another built-in page preserves sibling extension fields");
            checkClearBuiltin(-100008, false);
            if (TradePresetLayout.builtinId(-10001) != null) checkClearBuiltin(-10001, true);
            System.out.println("TradeEditTransactionTest: PASS (combined edit, rollback, move, journal, scoped clear)");
        } finally {
            config.set(Loader.instance(), previous);
            defaults.setBoolean(null, previousDefaults);
        }
    }

    private static void checkClearPage(Path root) throws Exception {
        NekoPageConfig.NekoPageData pages = new NekoPageConfig.NekoPageData();
        pages.getPages()
            .add(new NekoPageEntry(7, "left", "minecraft:book", 0, false));
        pages.getPages()
            .add(new NekoPageEntry(8, "right", "minecraft:book", 0, false));
        NekoTradeEntry a = NekoTradeEntry.createDefault();
        NekoTradeEntry b = NekoTradeEntry.createDefault();
        NekoTradeEntry c = NekoTradeEntry.createDefault();
        a.setTabId(7);
        b.setTabId(7);
        b.setOrderId(37);
        c.setTabId(8);
        NekoTradeConfig.NekoTradeData data = new NekoTradeConfig.NekoTradeData();
        data.setTrades(Arrays.asList(a, b, c));
        NekoPageConfig.saveWithTrades(pages, data);
        Path left = root.resolve(TradePresetLayout.tabPath(7));
        Path right = root.resolve(TradePresetLayout.tabPath(8));
        Path watermark = root.resolve("config/gtit/trade/order_watermark.json");
        byte[] before = Files.readAllBytes(left), sibling = Files.readAllBytes(right),
            saved = Files.readAllBytes(watermark);
        String token = NekoTradeConfig.offerRevision(Arrays.asList(a, b));
        a.setCooldown(123);
        String stale = NekoTradeConfig.offerRevision(Arrays.asList(a, b));
        check(
            NekoTradeConfig.clearOffers(8, token) == 0 && NekoTradeConfig.clearOffers(7, stale) == 0,
            "wrong page or changed definition cannot clear");
        Files.write(watermark, new byte[] { '{' });
        boolean failed = false;
        try {
            NekoTradeConfig.clearOffers(7, token);
        } catch (IllegalStateException expected) {
            failed = true;
        } finally {
            Files.write(watermark, saved);
        }
        check(failed && Arrays.equals(before, Files.readAllBytes(left)), "preflight failure retains every offer");
        check(
            NekoTradeConfig.clearOffers(7, token) == 2 && NekoTradeConfig.clearOffers(7, token) == 0,
            "clear is scoped and cannot be replayed");
        check(
            Arrays.equals(sibling, Files.readAllBytes(right)) && NekoTradeConfig.load()
                .getTrades()
                .size() == 1
                && NekoPageConfig.load()
                    .getPages()
                    .stream()
                    .anyMatch(p -> p.getId() == 7 && p.canAddOffer())
                && NekoTradeConfig.allocateOrderId(7, -1) == 38,
            "empty tab remains editable with intact history");
    }

    private static void checkClearBuiltin(int id, boolean editable) throws Exception {
        List<NekoTradeEntry> all = DefaultTradeSources.trades();
        List<NekoTradeEntry> target = all.stream()
            .filter(t -> t.getTabId() == id)
            .collect(Collectors.toList());
        check(!target.isEmpty(), "nonempty fixture " + id);
        int count = NekoTradeConfig.clearOffers(id, NekoTradeConfig.offerRevision(target));
        check(count == (editable ? target.size() : 0), "honor built-in editing rights " + id);
        if (editable) all.removeAll(target);
        check(
            NekoTradeConfig.offerRevision(all)
                .equals(NekoTradeConfig.offerRevision(DefaultTradeSources.trades()))
                && DefaultTradeSources.pages()
                    .stream()
                    .anyMatch(p -> p.getId() == id && p.canAddOffer() == editable),
            "only this tab changes, including hidden rotations, and survives reload " + id);
    }

}

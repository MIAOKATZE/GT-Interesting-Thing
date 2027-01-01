// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;
import static com.miaokatze.gtit.testutil.SimpleAssert.eq;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoTradeEntry;

/** Exercise the same startup path without placing a refresh marker on the test or production classpath. */
final class MarketRefreshTest {

    private static final String STATE = "config/gtit/trade/preset_state.json";
    private static final String BASE = DefaultTradeSources.BASE_ID;
    private static final String BASIC = "gtit-ae-basic";
    private static final String BACKUPS = "config/gtit/trade/default_migration_backup/market_v2_";

    private MarketRefreshTest() {}

    static void run(Path root) throws Exception {
        eq(2, MarketRefresh.version(" { \"version\": 2 }\n"), "explicit marker");
        for (String bad : Arrays.asList(
            "{}",
            "{\"version\":0}",
            "{\"version\":1.5}",
            "{\"version\":\"2\"}",
            "{\"version\":2147483648}",
            "{\"version\":3,\"version\":4}")) {
            try {
                MarketRefresh.version(bad);
                throw new AssertionError("accepted invalid marker: " + bad);
            } catch (IOException expected) {}
        }
        TradePresetStore store = new TradePresetStore(root, 0);
        TradePresetDefinition custom = DefaultTradeSources.bundled("gtit-base-decoration");
        custom.id = "local";
        Path template = root.resolve("MiaoTrade/local.json");
        Files.write(template, TradePresetStore.bytes(custom));
        store.reload();
        store.select(store.revision(), Arrays.asList(BASIC, "local"), ignored -> {});
        List<String> selected = store.selectedIds();
        Path installed = root.resolve(
            TradePresetLayout.tabPath(
                store.installedTabs("local")
                    .get(0)));
        Path user = root.resolve(TradePresetLayout.tabPath(1001));
        Files.createDirectories(user.getParent());
        Files.write(user, "{\"trades\":[]}".getBytes(StandardCharsets.UTF_8));
        Map<Path, byte[]> untouched = new LinkedHashMap<>();
        for (Path path : Arrays.asList(template, installed, user)) untouched.put(path, Files.readAllBytes(path));

        Files.createDirectories(root.resolve(DefaultTradeSources.OVERRIDES));
        Map<String, String> before = new LinkedHashMap<>();
        before.put(STATE, encoded(root.resolve(STATE)));
        before.put(MarketRefresh.RECEIPT, null);
        for (String id : TradePresetStore.BUILTIN_IDS) {
            TradePresetDefinition old = DefaultTradeSources.installed(id, root);
            TradePresetDefinition.Tab first = old.tabs.get(0);
            first.page.setName("edited");
            NekoTradeEntry editedOffer = first.trades.get(0);
            editedOffer.setCooldown(editedOffer.getCooldown() == 3600 ? 7200 : 3600);
            first.trades.remove(first.trades.size() - 1);
            if (BASE.equals(id) || BASIC.equals(id)) first.trades.add(addition(first.page.getId(), id));
            if (BASE.equals(id)) {
                TradePresetDefinition.Tab retired = new TradePresetDefinition.Tab();
                int tabId = TradePresetLayout.pageId(id, 99999);
                retired.page = new NekoPageEntry(tabId, "retired", "minecraft:book", 0, false);
                retired.page.setSource(PageSourceIdentity.presetSource(id));
                retired.trades.add(addition(tabId, "retired"));
                old.tabs.add(retired);
            }
            String file = DefaultTradeSources.OVERRIDES + id + ".json";
            Files.write(root.resolve(file), TradePresetStore.bytes(old));
            before.put(file, encoded(root.resolve(file)));
            before.put(BACKUPS + id + ".json", null);
        }
        Path receipt = root.resolve(MarketRefresh.RECEIPT);
        Path base = root.resolve(DefaultTradeSources.OVERRIDES + BASE + ".json");
        byte[] oldBase = Files.readAllBytes(base);
        long revision = store.revision();
        eq(revision, new TradePresetStore(root, 0).revision(), "unmarked jar does not reset");
        check(!Files.exists(receipt) && Arrays.equals(oldBase, Files.readAllBytes(base)), "unmarked override intact");
        JsonObject broken = TradePresetStore.GSON.fromJson(DefaultTradeSources.read(base), JsonObject.class);
        broken.addProperty("id", BASIC);
        Files.write(base, TradePresetStore.bytes(broken));
        expectFailure(root);
        check(!Files.exists(receipt) && !Files.exists(root.resolve(BACKUPS + BASIC + ".json")), "no partial reset");
        eq(before.get(STATE), encoded(root.resolve(STATE)), "failed reset retains state");
        broken.addProperty("id", BASE);
        broken.getAsJsonArray("tabs")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("trades")
            .get(0)
            .getAsJsonObject()
            .addProperty("defaultEntry", false);
        Files.write(base, TradePresetStore.bytes(broken));
        expectFailure(root);
        check(!Files.exists(receipt), "conflicting custom id never commits");
        Files.write(base, oldBase);
        Files.write(receipt, "{}".getBytes(StandardCharsets.UTF_8));
        expectFailure(root);
        check(Arrays.equals(oldBase, Files.readAllBytes(base)), "invalid receipt leaves edits intact");
        Files.delete(receipt);

        store = new TradePresetStore(root, 2);
        eq(selected, store.selectedIds(), "selected groups retained");
        eq(revision + 1, store.revision(), "one revision for the entire catalog");
        for (String id : TradePresetStore.BUILTIN_IDS) {
            String file = DefaultTradeSources.OVERRIDES + id + ".json";
            eq(before.get(file), encoded(root.resolve(BACKUPS + id + ".json")), "exact backup " + id);
            check(!store.defaultUpdateAvailable(id), "applied fingerprint " + id);
            TradePresetDefinition fresh = DefaultTradeSources.install(DefaultTradeSources.bundled(id));
            TradePresetDefinition actual = DefaultTradeSources.installed(id, root);
            if (BASE.equals(id) || BASIC.equals(id)) {
                TradePresetDefinition.Tab first = fresh.tabs.get(0);
                first.trades.add(addition(first.page.getId(), id));
            } else check(!Files.exists(root.resolve(file)), "stock-only overlay removed " + id);
            if (BASE.equals(id)) {
                TradePresetDefinition.Tab retired = actual.tabs.remove(actual.tabs.size() - 1);
                eq(
                    "local-retired",
                    retired.trades.get(0)
                        .getId(),
                    "addition on retired page");
                eq(TradePresetLayout.pageId(id, 99999), retired.page.getId(), "retained page identity");
            }
            eq(TradePresetStore.GSON.toJsonTree(fresh), TradePresetStore.GSON.toJsonTree(actual), "merged " + id);
        }
        for (Map.Entry<Path, byte[]> entry : untouched.entrySet())
            check(Arrays.equals(entry.getValue(), Files.readAllBytes(entry.getKey())), "untouched " + entry.getKey());
        TradePresetDefinition edited = DefaultTradeSources.installed(BASE, root);
        edited.tabs.get(0).trades.get(0)
            .setCooldown(567);
        byte[] later = TradePresetStore.bytes(edited);
        Files.write(base, later);
        for (int version : new int[] { 2, 0, 1, 2 }) {
            store = new TradePresetStore(root, version);
            store.select(store.revision(), selected, ignored -> {});
            eq(revision + 1, store.revision(), "same or older jar keeps revision");
            check(Arrays.equals(later, Files.readAllBytes(base)), "post-refresh edits survive restart and downgrade");
        }

        // Simulate a crash after replacements and before the transaction journal was deleted.
        JsonObject journal = new JsonObject();
        journal.add("before", TradePresetStore.GSON.toJsonTree(before));
        Files.write(root.resolve("config/gtit/trade/preset_transaction.json"), TradePresetStore.bytes(journal));
        eq(revision, new TradePresetStore(root, 0).revision(), "rollback restores prior revision");
        for (Map.Entry<String, String> entry : before.entrySet()) {
            Path path = root.resolve(entry.getKey());
            eq(entry.getValue(), Files.exists(path) ? encoded(path) : null, "rollback " + entry.getKey());
        }
        eq(revision + 1, new TradePresetStore(root, 2).revision(), "retry after recovery");
        eq(revision + 2, new TradePresetStore(root, 3).revision(), "higher marker advances once");
        eq(revision + 2, new TradePresetStore(root, 3).revision(), "higher marker stays applied");
        check(Arrays.equals(oldBase, Files.readAllBytes(root.resolve(BACKUPS + BASE + ".json"))), "first backup kept");
        System.out.println("MarketRefreshTest passed");
    }

    private static NekoTradeEntry addition(int tab, String id) {
        NekoTradeEntry result = NekoTradeEntry.createDefault();
        result.setTabId(tab);
        result.setId("local-" + id);
        result.setPresetBuiltin(true);
        return result;
    }

    private static String encoded(Path path) throws IOException {
        return Base64.getEncoder()
            .encodeToString(Files.readAllBytes(path));
    }

    private static void expectFailure(Path root) throws IOException {
        try {
            new TradePresetStore(root, 2);
            throw new AssertionError("damaged file allowed reset");
        } catch (IOException expected) {}
    }
}

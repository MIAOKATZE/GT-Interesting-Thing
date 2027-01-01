// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import static com.miaokatze.gtit.testutil.SimpleAssert.eq;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.miaokatze.gtit.trade.NekoTradeEntry;

/** Standalone regression entry using isolated preset directories. */
public final class TradePresetStoreTest {

    public static void main(String[] args) throws Exception {
        Path fixture = Files.createTempDirectory("gtit-trade-presets-")
            .toAbsolutePath()
            .normalize();
        try {
            Map<String, Boolean> checks = TradePresetProbe.run(fixture, UUID.randomUUID());
            for (Map.Entry<String, Boolean> check : checks.entrySet()) {
                if (!Boolean.TRUE.equals(check.getValue())) throw new AssertionError(check.getKey());
                System.out.println("PASS " + check.getKey());
            }
            System.out.println("TradePresetStoreTest: " + checks.size() + " checks passed");
            fullCatalog(fixture.resolve("full-catalog"));
            caravanMigration(fixture.resolve("caravan-migration"), false);
            caravanMigration(fixture.resolve("caravan-second-wave"), true);
            MarketRefreshTest.run(fixture.resolve("market-refresh"));
            Path runtime = fixture.resolve("runtime-config-fixture");
            Files.createDirectories(runtime);
            Files.write(runtime.resolve("preset-runtime-fixture.marker"), new byte[0]);
            String classpath = Arrays.stream(
                System.getProperty("java.class.path")
                    .split(java.io.File.pathSeparator))
                .map(
                    path -> java.nio.file.Paths.get(path)
                        .toAbsolutePath()
                        .toString())
                .collect(java.util.stream.Collectors.joining(java.io.File.pathSeparator));
            String javaExecutable = java.nio.file.Paths.get(System.getProperty("java.home"), "bin", "java")
                .toString();
            OptionalTradePresetTest.run(fixture.resolve("extensions"), javaExecutable, classpath);
            Process process = new ProcessBuilder(
                javaExecutable,
                "-cp",
                classpath,
                TradePresetRuntimeTest.class.getName()).directory(runtime.toFile())
                    .inheritIO()
                    .start();
            if (process.waitFor() != 0) throw new AssertionError("TradePresetRuntimeTest failed");
        } finally {
            try (java.util.stream.Stream<Path> paths = Files.walk(fixture)) {
                for (Path path : paths.sorted(Comparator.reverseOrder())
                    .collect(java.util.stream.Collectors.toList())) {
                    if (!path.toAbsolutePath()
                        .normalize()
                        .startsWith(fixture)) throw new IllegalStateException("fixture cleanup escaped root");
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void fullCatalog(Path root) throws Exception {
        TradePresetStore store = new TradePresetStore(root);
        eq(
            Arrays.asList(DefaultTradeSources.BASE_ID, TradePresetLayout.TECH),
            DefaultTradeSources.selected(root),
            "new worlds start with base and technology caravan");
        for (boolean advanced : new boolean[] { true, false }) {
            List<String> selected = new ArrayList<>(TradePresetStore.BUILTIN_IDS);
            selected.remove(advanced ? "gtit-ae-basic" : "gtit-ae-advanced");
            store.select(store.revision(), selected, ignored -> {});
            long revision = store.revision();
            store = new TradePresetStore(root);
            eq(revision, store.revision(), "stable catalog on restart");
            eq(
                advanced ? 85 : 77,
                DefaultTradeSources.pages(root)
                    .size(),
                "all compatible pages");
            List<NekoTradeEntry> trades = DefaultTradeSources.trades(root);
            int expectedTrades = 0;
            for (String id : selected) {
                for (TradePresetDefinition.Tab tab : DefaultTradeSources.bundled(id).tabs) {
                    expectedTrades += tab.trades.size();
                }
            }
            eq(expectedTrades, trades.size(), "all compatible trades");
            stagedCaravans(trades);
            TradePresetStore.Installed installed = store.new Installed();
            eq(trades.size(), installed.installedTradeCount(), "snapshot trade count");
            eq(
                advanced ? 85 : 77,
                installed.pages()
                    .size(),
                "snapshot page count");
            String id = TradePresetLayout.TECH;
            List<Integer> original = installed.installedTabs(id);
            TradePresetDefinition edited = DefaultTradeSources.installed(id, root);
            edited.tabs.get(0).trades.remove(0);
            Path override = root.resolve(DefaultTradeSources.OVERRIDES + id + ".json");
            Files.createDirectories(override.getParent());
            Files.write(override, DefaultTradeSources.bytes(edited));
            eq(original, installed.installedTabs(id), "consistent tab identities");
            eq(trades.size(), installed.installedTradeCount(), "one coherent snapshot");
            eq(trades.size() - 1, store.installedTradeCount(), "next snapshot reads current overrides");
            Files.delete(override);
            eq(
                (long) trades.size(),
                trades.stream()
                    .map(NekoTradeEntry::getId)
                    .distinct()
                    .count(),
                "unique history");
        }
    }

    private static void caravanMigration(Path root, boolean firstWave) throws Exception {
        new TradePresetStore(root);
        Path state = root.resolve("config/gtit/trade/preset_state.json");
        JsonObject old = TradePresetStore.GSON.fromJson(DefaultTradeSources.read(state), JsonObject.class);
        old.remove("caravanStockExtended");
        if (!firstWave) old.remove("caravanOrdersExpanded");
        old.addProperty("catalogFingerprint", "before-expansion");
        List<String> routes = Arrays.asList(TradePresetLayout.TECH, "gtit-caravan-world");
        for (String id : routes) {
            TradePresetDefinition previous = DefaultTradeSources.bundled(id);
            for (TradePresetDefinition.Tab tab : previous.tabs) {
                tab.trades.removeIf(
                    trade -> trade.getId()
                        .startsWith(id + "-v8f-")
                        || (!firstWave && trade.getId()
                            .startsWith(id + "-v8b-")));
            }
            if (TradePresetLayout.TECH.equals(id)) {
                old.getAsJsonObject("appliedFingerprints")
                    .addProperty(id, TradePresetStore.definitionFingerprint(previous));
            }
            DefaultTradeSources.install(previous);
            var first = previous.tabs.get(0).trades;
            first.remove(0);
            first.get(0)
                .setOrderId(300);
            Path override = root.resolve(DefaultTradeSources.OVERRIDES + id + ".json");
            Files.createDirectories(override.getParent());
            Files.write(override, DefaultTradeSources.bytes(previous));
        }
        Files.write(state, TradePresetStore.bytes(old));
        TradePresetStore updated = new TradePresetStore(root);
        eq(false, updated.defaultUpdateAvailable(TradePresetLayout.TECH), "reselect does not reset override");
        eq(false, updated.selected(routes.get(1)), "disabled route stays disabled");
        for (String id : routes) {
            var installed = DefaultTradeSources.installed(id, root);
            int expected = TradePresetLayout.TECH.equals(id) ? 673 : 675;
            int slot = 0;
            for (var tab : installed.tabs) {
                eq(slot++, tab.page.caravanSlot(), "new offers inherit their tab's actual route");
                eq(true, tab.page.canAddOffer(), "creation available on both built-in routes");
            }
            eq(
                expected,
                installed.tabs.stream()
                    .mapToInt(tab -> tab.trades.size())
                    .sum(),
                "deletion retained");
            var trades = installed.tabs.get(0).trades;
            eq(
                300,
                trades.get(0)
                    .getOrderId(),
                "user edit retained");
            eq(
                firstWave ? 330 : 360,
                trades.get(trades.size() - 1)
                    .getOrderId(),
                "new stock after existing user edits");
            trades.remove(trades.size() - 1);
            Path override = root.resolve(DefaultTradeSources.OVERRIDES + id + ".json");
            Files.write(override, DefaultTradeSources.bytes(installed));
            new TradePresetStore(root);
            eq(
                expected - 1,
                DefaultTradeSources.installed(id, root).tabs.stream()
                    .mapToInt(tab -> tab.trades.size())
                    .sum(),
                "new stock deleted after upgrade stays deleted");
        }
    }

    private static void stagedCaravans(List<NekoTradeEntry> trades) {
        Map<String, Set<String>> orders = new HashMap<>();
        Set<Integer> visits = new HashSet<>();
        String[] modifiers = { "TConstruct:materials@6", "TConstruct:materials@7", "TConstruct:materials@26",
            "TConstruct:creativeModifier@0" };
        Set<String> modifierIds = new HashSet<>();
        for (String suffix : Arrays.asList("moss", "lava", "silky", "crystal"))
            modifierIds.add(TradePresetLayout.tradeId(TradePresetLayout.TECH, "gtit-caravan-tech-v8-tinker-" + suffix));
        int common = 0;
        for (NekoTradeEntry trade : trades) {
            var market = trade.getMarket();
            if (market == null || !market.isCaravan()) continue;
            if (market.stage() != null) {
                String key = market.slot() + "/" + market.order();
                eq(
                    true,
                    orders.computeIfAbsent(key, ignored -> new HashSet<>())
                        .add(market.stage()),
                    key);
                eq(1, market.limit(), key);
            } else if (modifierIds.contains(trade.getId())) {
                eq(true, visits.add(market.visit()), "one modifier per visit");
                eq(0, market.slot(), "survey only");
                eq("稀有", market.rarity(trade.getCooldown()), "rare modifier");
                eq(1, market.limit(), "modifier quota");
                eq(
                    1,
                    trade.getToItems()
                        .size(),
                    "one modifier");
                var item = trade.getToItems()
                    .get(0);
                eq(1, item.getAmount(), "one modifier unit");
                eq(modifiers[market.visit()], item.getItem() + "@" + item.getMeta(), "modifier variant");
                eq(null, item.getNbtBase64(), "unrestricted modifier");
            } else common++;
        }
        eq(521, common, "original caravan shelf");
        eq(4, visits.size(), "four manifests");
        eq(55, orders.size(), "staged offers");
        for (Set<String> stages : orders.values()) eq(15, stages.size(), "one offer per stage");
    }

    static void aeUpgrade(Path root, String scenario) throws Exception {
        String id = "gtit-ae-advanced";
        String offer = "gtit-ae-advanced-full-e8e4652324f6";
        TradePresetStore store = new TradePresetStore(root);
        if (!"disabled".equals(scenario))
            store.select(store.revision(), java.util.Collections.singletonList(id), ignored -> {});
        TradePresetDefinition old = DefaultTradeSources.bundled(id);
        NekoTradeEntry upgrade = old.tabs.stream()
            .flatMap(tab -> tab.trades.stream())
            .filter(entry -> offer.equals(entry.getId()))
            .findFirst()
            .get();
        if (upgrade.getCurrency()
            .getAmount() != 24 || upgrade.getCooldown() != 7200)
            throw new AssertionError("AE upgrade price or cooldown");
        upgrade.getCurrency()
            .setAmount(2);
        Path state = root.resolve("config/gtit/trade/preset_state.json");
        Path override = state.resolveSibling("default_overrides/" + id + ".json");
        JsonObject snapshot = TradePresetStore.GSON.fromJson(DefaultTradeSources.read(state), JsonObject.class);
        snapshot.remove("aeUpgradePriceMigrated");
        if (store.selected(id)) snapshot.getAsJsonObject("appliedFingerprints")
            .addProperty(id, TradePresetStore.definitionFingerprint(old));
        Files.write(state, DefaultTradeSources.bytes(snapshot));
        DefaultTradeSources.install(old);
        if (!"stock".equals(scenario)) {
            old.tabs.get(0).trades.get(0)
                .setCooldown(321);
            if ("price".equals(scenario)) upgrade.getCurrency()
                .setAmount(7);
            if ("changed".equals(scenario)) upgrade.setCooldown(123);
            if ("deleted".equals(scenario)) old.tabs.forEach(tab -> tab.trades.remove(upgrade));
            Files.createDirectories(override.getParent());
            Files.write(override, DefaultTradeSources.bytes(old));
        }
        store = new TradePresetStore(root);
        if (store.selected(id) == "disabled".equals(scenario)) throw new AssertionError("selection changed");
        store.select(store.revision(), java.util.Collections.singletonList(id), ignored -> {});
        if ("stock".equals(scenario)) {
            if (Files.exists(override)) throw new AssertionError("created stock override");
        } else {
            if ("other".equals(scenario) || "disabled".equals(scenario)) upgrade.getCurrency()
                .setAmount(24);
            if (!TradePresetStore.GSON.toJsonTree(old)
                .equals(TradePresetStore.GSON.fromJson(DefaultTradeSources.read(override), JsonObject.class)))
                throw new AssertionError("overwrote edits in " + scenario);
            upgrade.getCurrency()
                .setAmount(2);
            Files.write(override, DefaultTradeSources.bytes(old));
            new TradePresetStore(root);
            if (!java.util.Arrays.equals(Files.readAllBytes(override), DefaultTradeSources.bytes(old)))
                throw new AssertionError("reapplied migration");
        }
        System.out.println("PASS AE upgrade " + scenario);
    }
}

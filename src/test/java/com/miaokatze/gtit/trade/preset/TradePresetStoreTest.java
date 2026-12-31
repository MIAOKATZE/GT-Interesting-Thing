// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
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
            for (String scenario : new String[] { "stock", "other", "price", "changed", "deleted", "disabled" }) {
                aeUpgrade(fixture.resolve(scenario), scenario);
            }
            Path runtime = fixture.resolve("runtime-config-fixture");
            Files.createDirectories(runtime);
            Files.write(runtime.resolve("preset-runtime-fixture.marker"), new byte[0]);
            String classpath = java.util.Arrays.stream(
                System.getProperty("java.class.path")
                    .split(java.io.File.pathSeparator))
                .map(
                    path -> java.nio.file.Paths.get(path)
                        .toAbsolutePath()
                        .toString())
                .collect(java.util.stream.Collectors.joining(java.io.File.pathSeparator));
            String javaExecutable = java.nio.file.Paths.get(System.getProperty("java.home"), "bin", "java")
                .toString();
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

    private static void aeUpgrade(Path root, String scenario) throws Exception {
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

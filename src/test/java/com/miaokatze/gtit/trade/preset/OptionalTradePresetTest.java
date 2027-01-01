// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.preset;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

import com.miaokatze.gtit.gui.vm.TradePageRefreshTest;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageSource;
import com.miaokatze.gtit.trade.NekoTradeEntry;

/** Resource discovery must work with any subset of shipped extensions, including an older jar with just four groups. */
public final class OptionalTradePresetTest {

    private static final String TECH = TradePresetLayout.TECH;
    private static final String WORLD = "gtit-caravan-world";
    private static final String BASE = DefaultTradeSources.BASE_ID;

    static void run(Path root, String java, String classpath) throws Exception {
        check(
            TradePresetLayout.available(new ClassLoader(null) {})
                .equals(TradePresetLayout.IDS),
            "legacy catalog");
        for (String id : Arrays.asList(TECH, WORLD)) {
            TradePresetDefinition fixture = new TradePresetDefinition();
            fixture.id = fixture.name = id;
            TradePresetDefinition.Tab tab = new TradePresetDefinition.Tab();
            tab.page = new NekoPageEntry(1, "Tab", "minecraft:book", 0, false);
            NekoTradeEntry trade = new NekoTradeEntry();
            trade.setId("fixture-" + id);
            trade.getToItems()
                .add(new NekoTradeEntry.ItemEntry("minecraft:book", 0, 1));
            tab.trades.add(trade);
            fixture.tabs.add(tab);
            Path file = root.resolve(TradePresetLayout.resource(id));
            Files.createDirectories(file.getParent());
            Files.write(file, DefaultTradeSources.bytes(fixture));
        }
        // The legacy price migration recognizes a retired offer. Only the isolated child should see that catalog.
        try (InputStream old = OptionalTradePresetTest.class.getResourceAsStream("legacy-ae-advanced.json")) {
            Files.copy(old, root.resolve(TradePresetLayout.resource("gtit-ae-advanced")));
        }
        Process child = new ProcessBuilder(
            java,
            "-cp",
            root + File.pathSeparator + classpath,
            OptionalTradePresetTest.class.getName()).directory(root.toFile())
                .inheritIO()
                .start();
        check(child.waitFor() == 0, "optional preset regression");
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get("")
            .toAbsolutePath()
            .normalize();
        check(Files.isRegularFile(root.resolve(TradePresetLayout.resource(TECH))), "isolated resource fixture");
        for (String scenario : new String[] { "stock", "other", "price", "changed", "deleted", "disabled" }) {
            TradePresetStoreTest.aeUpgrade(root.resolve(scenario), scenario);
        }
        TradePresetStore store = new TradePresetStore(root, 0);
        check(
            DefaultTradeSources.selected(root)
                .equals(Arrays.asList(BASE, TECH)),
            "fresh technology default");
        check(
            TradePresetLayout.pageId(TECH, 1) == -10001 && TradePresetLayout.pageId(WORLD, 1) == -16001,
            "slot gaps never change page identity");
        for (String id : TradePresetLayout.EXTENSIONS) {
            if (!TradePresetStore.BUILTIN_IDS.contains(id)) continue;
            for (int i = 1; i <= 999; i++) {
                int page = TradePresetLayout.pageId(id, i);
                check(
                    TradePresetLayout.isManagedPage(page) && id.equals(TradePresetLayout.builtinId(page)),
                    "owned page");
            }
            for (String moved : Arrays.asList("MIAO98", "MIAO117", "MIAO751801", "MIAO752110")) check(
                TradePresetLayout.tradeId(BASE, moved)
                    .equals(TradePresetLayout.tradeId(id, moved)),
                "moved history");
        }
        check(
            !TradePresetLayout.isManagedPage(-1) && !TradePresetLayout.isManagedPage(-10000)
                && !TradePresetLayout.isManagedPage(-17001)
                && TradePresetLayout.builtinId(-500000) == null,
            "preserve favourites, unowned pages and custom namespace");
        check(
            TradePresetLayout.tradeId(WORLD, "MIAO770101")
                .startsWith("MIAO506")
                && TradePresetLayout.tradeId("custom", "MIAO98")
                    .startsWith("MIAO900"),
            "separate trade identities");
        NekoPageEntry page = DefaultTradeSources.installed(TECH, root).tabs.get(0).page;
        check(
            page.isPresetBuiltin() && page.getSource() == NekoPageSource.PRESET
                && TECH.equals(page.getSourcePresetId()),
            "preset provenance");
        store.select(store.revision(), Collections.singletonList(WORLD), ignored -> {});
        store = new TradePresetStore(root, 1);
        check(!store.selected(TECH) && store.selected(WORLD), "marked update respects disabled technology");
        store = new TradePresetStore(root, 1);
        check(
            DefaultTradeSources.selected(root)
                .equals(Arrays.asList(BASE, WORLD)),
            "persisted selection");
        store.select(store.revision(), Arrays.asList(TECH, WORLD), ignored -> {});
        check(
            DefaultTradeSources.selected(root)
                .equals(Arrays.asList(BASE, TECH, WORLD)),
            "both caravans");
        Path legacy = root.resolve("legacy");
        Path state = legacy.resolve("config/gtit/trade/preset_state.json");
        Files.createDirectories(state.getParent());
        Files.write(state, ("{\"selectedIds\":[\"" + WORLD + "\"]}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(
            new TradePresetStore(legacy, 0).selected(WORLD) && !DefaultTradeSources.selected(legacy)
                .contains(TECH),
            "unmarked old save keeps its selection");
        check(
            new TradePresetStore(legacy, 2).selected(TECH) && DefaultTradeSources.selected(legacy)
                .contains(WORLD),
            "first marked upgrade adds technology without removing prior selections");
        TradePageRefreshTest.checkCaravanSelection();
        System.out.println("PASS optional presets");
    }
}

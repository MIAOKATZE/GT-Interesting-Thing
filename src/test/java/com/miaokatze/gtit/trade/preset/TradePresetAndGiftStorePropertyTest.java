// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.preset;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.gift.GiftDefinition;
import com.miaokatze.gtit.gift.GiftIconCatalog;
import com.miaokatze.gtit.gift.GiftNbt;
import com.miaokatze.gtit.gift.GiftRegistry;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageSource;
import com.miaokatze.gtit.trade.NekoTradeEntry;

/**
 * Pure-JVM jqwik property suite covering {@link TradePresetLayout}, {@link PageSourceIdentity},
 * {@link PresetFileTransaction}, {@link TradePresetStore} validation, {@link GiftNbt},
 * {@link GiftDefinition}, and {@link GiftRegistry}.
 */
public final class TradePresetAndGiftStorePropertyTest {

    @Provide
    Arbitrary<String> builtinIds() {
        return Arbitraries.of(TradePresetStore.BUILTIN_IDS);
    }

    @Provide
    Arbitrary<String> validPresetIds() {
        return Arbitraries.strings()
            .withChars("abcdefghijklmnopqrstuvwxyz0123456789_-")
            .ofMinLength(1)
            .ofMaxLength(24)
            .filter(id -> !TradePresetStore.BUILTIN_IDS.contains(id));
    }

    @Provide
    Arbitrary<String> validGiftIds() {
        return Arbitraries.strings()
            .withChars("abcdefghijklmnopqrstuvwxyz0123456789")
            .ofMinLength(1)
            .ofMaxLength(16)
            .map(s -> "custom_" + s);
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder())
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {}
                });
        }
    }

    private static TradePresetDefinition minimalPreset(String id, String... exclusiveWith) {
        final TradePresetDefinition def = new TradePresetDefinition();
        def.schemaVersion = 1;
        def.id = id;
        def.name = "Preset " + id;
        def.description = "desc";
        def.icon = new TradePresetManager.Icon();
        def.icon.item = "minecraft:stone";
        def.icon.nbtBase64 = "";
        def.mutuallyExclusiveIds = Arrays.asList(exclusiveWith);
        final TradePresetDefinition.Tab tab = new TradePresetDefinition.Tab();
        tab.page = new NekoPageEntry(1, "Tab 1", "minecraft:stone", 0, false);
        final NekoTradeEntry entry = new NekoTradeEntry();
        entry.setId("entry-" + id);
        entry.setToItems(Collections.singletonList(new NekoTradeEntry.ItemEntry("minecraft:stone", 0, 1)));
        tab.trades = Collections.singletonList(entry);
        def.tabs = Collections.singletonList(tab);
        return def;
    }

    @Property(tries = 200)
    void tradePresetLayoutBuiltinBijectionAndCustomNamespaceIsolation(@ForAll("builtinIds") String builtinId,
        @ForAll @IntRange(min = 1, max = 99_999) int sourceId, @ForAll("validPresetIds") String customKey,
        @ForAll @Size(min = 0, max = 5) List<@IntRange(min = 0, max = 10) Integer> extraCollisions) {
        final int pageId = TradePresetLayout.pageId(builtinId, sourceId);
        assertTrue(TradePresetLayout.isManagedPage(pageId));
        assertEquals(builtinId, TradePresetLayout.builtinId(pageId));
        assertTrue(
            TradePresetLayout.tabPath(pageId)
                .startsWith(TradePresetLayout.TRADES_PATH + "/tab_"));

        final Set<Integer> occupied = new HashSet<>();
        final int firstCustom = TradePresetLayout.customPageId(customKey, occupied);
        assertTrue(TradePresetLayout.isManagedPage(firstCustom));
        assertTrue(firstCustom <= -500_000);
        assertNull(TradePresetLayout.builtinId(firstCustom));

        occupied.add(firstCustom);
        for (int offset : extraCollisions) {
            occupied.add(firstCustom - offset);
        }
        final int nextCustom = TradePresetLayout.customPageId(customKey, occupied);
        assertFalse(occupied.contains(nextCustom));
        assertTrue(TradePresetLayout.isManagedPage(nextCustom));
        assertNull(TradePresetLayout.builtinId(nextCustom));

        // Positive user page IDs are never managed.
        assertFalse(TradePresetLayout.isManagedPage(sourceId));
        assertNull(TradePresetLayout.builtinId(sourceId));
        assertEquals("config/gtit/trade/trades/tab_" + sourceId + ".json", TradePresetLayout.tabPath(sourceId));
    }

    @Property(tries = 200)
    void tradePresetLayoutTradeIdDeterminismAndSeriesPrefix(@ForAll("builtinIds") String builtinId,
        @ForAll("validPresetIds") String customId, @ForAll("validPresetIds") String sourceTradeId) {
        final int series = TradePresetStore.BUILTIN_IDS.indexOf(builtinId) + 1;
        final String builtinTradeId = TradePresetLayout.tradeId(builtinId, sourceTradeId);
        assertEquals(builtinTradeId, TradePresetLayout.tradeId(builtinId, sourceTradeId));
        assertTrue(builtinTradeId.startsWith("MIAO" + series + "00"));

        final String customTradeId = TradePresetLayout.tradeId(customId, sourceTradeId);
        assertEquals(customTradeId, TradePresetLayout.tradeId(customId, sourceTradeId));
        assertTrue(customTradeId.startsWith("MIAO900"));
        assertNotEquals(builtinTradeId, customTradeId);
    }

    @Property(tries = 200)
    void pageSourceIdentityPrecedenceAndLegacyFallback(@ForAll("builtinIds") String builtinId,
        @ForAll("validPresetIds") String customId, @ForAll @IntRange(min = 1, max = 99_999) int positiveId) {
        assertEquals(NekoPageSource.DEFAULT, PageSourceIdentity.presetSource(DefaultTradeSources.BASE_ID));
        assertEquals(NekoPageSource.PRESET, PageSourceIdentity.presetSource(customId));

        // Explicit owner takes highest precedence over storage path.
        final NekoPageEntry userPage = new NekoPageEntry(positiveId, "User", "minecraft:stone", 0, false);
        userPage.setSourcePresetId(customId);
        assertEquals(
            PageSourceIdentity.presetSource(builtinId),
            PageSourceIdentity.derive(userPage, "config/gtit/trade/pages.json", builtinId));
        assertEquals(
            NekoPageSource.PRESET,
            PageSourceIdentity.derive(userPage, "config/gtit/trade/pages.json", customId));

        // Without owner, default_overrides path determines source from filename.
        assertEquals(
            PageSourceIdentity.presetSource(builtinId),
            PageSourceIdentity.derive(userPage, "config/gtit/trade/default_overrides/" + builtinId + ".json", null));

        // Detached positive user page with historical sourcePresetId still derives CUSTOM on ordinary user path.
        assertEquals(NekoPageSource.CUSTOM, PageSourceIdentity.derive(userPage, "config/gtit/trade/pages.json", null));

        // Managed page in preset_pages.json falls back to legacySource.
        final NekoPageEntry managedPreset = new NekoPageEntry(-600_000 - positiveId, "P", "minecraft:stone", 0, false);
        managedPreset.setSourcePresetId(customId);
        assertEquals(
            NekoPageSource.PRESET,
            PageSourceIdentity.derive(managedPreset, TradePresetLayout.PAGES_PATH, null));
    }

    @Property(tries = 200)
    void presetFileTransactionCommitAndCrashRollbackAtomicity(@ForAll("validPresetIds") String presetId,
        @ForAll @IntRange(min = 1, max = 500) int payloadA, @ForAll @IntRange(min = 1, max = 500) int payloadB)
        throws IOException {
        final Path tempRoot = Files.createTempDirectory("gtit-tx-prop");
        try {
            final PresetFileTransaction tx = new PresetFileTransaction(tempRoot);
            final String fileA = "MiaoTrade/" + presetId + ".json";
            final String fileB = "config/gtit/trade/pages.json";
            final byte[] beforeA = ("{\"v\":" + payloadA + "}").getBytes(StandardCharsets.UTF_8);
            final byte[] afterA = ("{\"v\":" + (payloadA + payloadB) + "}").getBytes(StandardCharsets.UTF_8);
            final byte[] afterB = ("{\"pages\":[" + payloadB + "]}").getBytes(StandardCharsets.UTF_8);

            // Commit initial fileA.
            final Map<String, byte[]> initial = new LinkedHashMap<>();
            initial.put(fileA, beforeA);
            tx.commit(initial);
            assertArrayEquals(beforeA, Files.readAllBytes(tx.checked(fileA)));
            assertFalse(Files.exists(tx.checked("config/gtit/trade/preset_transaction.json")));

            // Simulate a crash after journal write and partial modification of fileA + creation of fileB.
            final String journalJson = "{\"before\":{\"" + fileA
                + "\":\""
                + Base64.getEncoder()
                    .encodeToString(beforeA)
                + "\",\""
                + fileB
                + "\":null}}";
            Files.write(tx.checked(fileA), afterA);
            Files.createDirectories(
                tx.checked(fileB)
                    .getParent());
            Files.write(tx.checked(fileB), afterB);
            Files.write(
                tx.checked("config/gtit/trade/preset_transaction.json"),
                journalJson.getBytes(StandardCharsets.UTF_8));

            // Recovery must restore fileA to beforeA, delete newly created fileB, and delete the journal.
            tx.recover();
            assertArrayEquals(beforeA, Files.readAllBytes(tx.checked(fileA)));
            assertFalse(Files.exists(tx.checked(fileB)));
            assertFalse(Files.exists(tx.checked("config/gtit/trade/preset_transaction.json")));

            // Disallowed paths must be rejected.
            assertThrows(IOException.class, () -> tx.checked("../escape.json"));
            assertThrows(IOException.class, () -> tx.checked("config/other/file.json"));
        } finally {
            deleteTree(tempRoot);
        }
    }

    @Property(tries = 200)
    void tradePresetStoreValidationAndMutualExclusionInvariants(@ForAll("validPresetIds") String idA,
        @ForAll("validPresetIds") String idB) {
        TradePresetStore.validId(idA);
        assertThrows(IllegalArgumentException.class, () -> TradePresetStore.validId(""));
        assertThrows(IllegalArgumentException.class, () -> TradePresetStore.validId("UPPER_" + idA));
        assertThrows(IllegalArgumentException.class, () -> TradePresetStore.validId(idA + " space"));

        final String secondId = idA.equals(idB) ? idB + "_2" : idB;
        final TradePresetDefinition defA = minimalPreset(idA, secondId);
        final TradePresetDefinition defB = minimalPreset(secondId);
        TradePresetStore.validate(defA);
        TradePresetStore.validate(defB);

        // Definition fingerprint is deterministic across repeated calls.
        assertEquals(TradePresetStore.definitionFingerprint(defA), TradePresetStore.definitionFingerprint(defA));

        final Map<String, TradePresetDefinition> catalog = new LinkedHashMap<>();
        catalog.put(idA, defA);
        catalog.put(secondId, defB);

        // Individual selections succeed; mutually exclusive pair fails in either order.
        assertEquals(
            Collections.singleton(idA),
            TradePresetStore.validateSelection(Collections.singletonList(idA), catalog, d -> {}));
        assertEquals(
            Collections.singleton(secondId),
            TradePresetStore.validateSelection(Collections.singletonList(secondId), catalog, d -> {}));
        assertThrows(
            IllegalArgumentException.class,
            () -> TradePresetStore.validateSelection(Arrays.asList(idA, secondId), catalog, d -> {}));
        assertThrows(
            IllegalArgumentException.class,
            () -> TradePresetStore.validateSelection(Arrays.asList(secondId, idA), catalog, d -> {}));
        // Duplicate selection fails.
        assertThrows(
            IllegalArgumentException.class,
            () -> TradePresetStore.validateSelection(Arrays.asList(idA, idA), catalog, d -> {}));
    }

    @Property(tries = 200)
    void giftNbtEncodeDecodeRoundTripAndSizeBounds(@ForAll @IntRange(min = -100_000, max = 100_000) int intVal,
        @ForAll @LongRange(min = -1_000_000L, max = 1_000_000L) long longVal,
        @ForAll @Size(min = 0, max = 64) String textVal, @ForAll @IntRange(min = 0, max = 32) int byteLen) {
        assertNull(GiftNbt.encode(null));

        final NBTTagCompound root = new NBTTagCompound();
        root.setInteger("i", intVal);
        root.setLong("l", longVal);
        root.setString("s", textVal);
        final byte[] payload = new byte[byteLen];
        for (int i = 0; i < byteLen; i++) payload[i] = (byte) (i * 31 + intVal);
        root.setByteArray("b", payload);
        final NBTTagCompound child = new NBTTagCompound();
        child.setBoolean("flag", (intVal & 1) == 0);
        root.setTag("nested", child);

        final String encoded = GiftNbt.encode(root);
        assertNotNull(encoded);
        final NBTTagCompound decoded = GiftNbt.decode(encoded);
        assertEquals(root, decoded);

        // Trailing bytes or invalid base64 must be rejected.
        final byte[] raw = Base64.getDecoder()
            .decode(encoded);
        final byte[] withTrailing = Arrays.copyOf(raw, raw.length + 1);
        assertThrows(
            IllegalArgumentException.class,
            () -> GiftNbt.decode(
                Base64.getEncoder()
                    .encodeToString(withTrailing)));
        assertThrows(IllegalArgumentException.class, () -> GiftNbt.decode("not valid base64!!!"));
    }

    @Property(tries = 200)
    void giftDefinitionValidateAndCopyInvariants(@ForAll("validGiftIds") String giftId,
        @ForAll GiftDefinition.Trigger trigger, @ForAll @LongRange(min = 0, max = 999_999L) long wirelessEu,
        @ForAll @IntRange(min = 0, max = 10) int questLow, @ForAll boolean enabled) {
        final GiftDefinition def = new GiftDefinition();
        def.id = giftId;
        def.name = "Gift " + giftId;
        def.trigger = trigger;
        def.questId = trigger == GiftDefinition.Trigger.FIRST_LOGIN ? "" : "0:" + questLow;
        def.wirelessEU = Long.toString(wirelessEu);
        def.shellKey = GiftIconCatalog.DEFAULT_KEYS[questLow % GiftIconCatalog.DEFAULT_KEYS.length];
        def.enabled = enabled;
        def.validate();

        final GiftDefinition copy = def.copy();
        assertEquals(def.id, copy.id);
        assertEquals(def.name, copy.name);
        assertEquals(def.trigger, copy.trigger);
        assertEquals(def.questId, copy.questId);
        assertEquals(def.wirelessEU, copy.wirelessEU);
        assertEquals(def.shellKey, copy.shellKey);

        // Invalid randomCount (> randomRewards.size()) must fail validation.
        copy.randomCount = 1;
        assertThrows(IllegalArgumentException.class, copy::validate);
        copy.randomCount = 0;

        // Invalid wirelessEU must fail validation.
        copy.wirelessEU = "-5";
        assertThrows(IllegalArgumentException.class, copy::validate);
        copy.wirelessEU = Long.toString(wirelessEu);

        // Missing quest ID on enabled non-FIRST_LOGIN trigger must fail validation.
        if (enabled && trigger != GiftDefinition.Trigger.FIRST_LOGIN) {
            copy.questId = "";
            assertThrows(IllegalArgumentException.class, copy::validate);
        }
    }

    @Property(tries = 200)
    void giftRegistrySaveGetDeleteAndOptimisticConcurrency(@ForAll("validGiftIds") String giftId,
        @ForAll @LongRange(min = 1, max = 100_000L) long euAmount, @ForAll boolean enabled) throws IOException {
        final Path tempDir = Files.createTempDirectory("gtit-gift-reg");
        try {
            final GiftRegistry registry = new GiftRegistry();
            registry.init(tempDir.resolve("gifts.json"));
            assertTrue(registry.isReady());

            final GiftDefinition def = new GiftDefinition();
            def.id = giftId;
            def.name = "Custom " + giftId;
            def.trigger = GiftDefinition.Trigger.FIRST_LOGIN;
            def.wirelessEU = Long.toString(euAmount);
            def.shellKey = "festival";
            def.enabled = enabled;

            final GiftDefinition saved = registry.save(def, 0);
            assertNotNull(saved);
            assertTrue(saved.revision >= 1);
            assertFalse(saved.builtIn);

            final GiftDefinition fetched = registry.get(giftId);
            assertNotNull(fetched);
            assertEquals(saved.revision, fetched.revision);
            assertEquals(Long.toString(euAmount), fetched.wirelessEU);
            assertEquals(enabled, registry.isEnabled(fetched));

            final boolean appearsInBound = registry.boundDefinitions("festival")
                .stream()
                .anyMatch(g -> g.id.equals(giftId));
            assertEquals(enabled, appearsInBound);

            // Stale expectedRevision must be rejected by optimistic concurrency check.
            assertThrows(IllegalStateException.class, () -> registry.save(def, 0));
            assertThrows(IllegalStateException.class, () -> registry.delete(giftId, saved.revision + 99));

            registry.delete(giftId, saved.revision);
            assertNull(registry.get(giftId));
        } finally {
            deleteTree(tempDir);
        }
    }
}

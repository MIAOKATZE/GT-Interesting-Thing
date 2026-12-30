// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.vm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonObject;
import com.miaokatze.gtit.lottery.LotteryDeliveryPlan;
import com.miaokatze.gtit.lottery.LotteryDrawResult;
import com.miaokatze.gtit.lottery.LotteryEntry;
import com.miaokatze.gtit.lottery.LotteryPool;
import com.miaokatze.gtit.lottery.LotteryPoolSlots;
import com.miaokatze.gtit.lottery.LotteryRarity;
import com.miaokatze.gtit.lottery.LotteryWheelLayout;
import com.miaokatze.gtit.lottery.PityConfig;
import com.miaokatze.gtit.trade.v2.NekoBqQuestIdParser;
import com.miaokatze.gtit.util.NbtBase64Util;

/**
 * Pure-JVM jqwik property suite covering {@link NekoNavigationMemory}, {@link NekoVendingLayout},
 * {@link CoinWithdrawalPlan}, {@link NekoBqQuestIdParser}, {@link PityConfig},
 * {@link LotteryPoolSlots}, {@link LotteryWheelLayout}, and {@link LotteryDeliveryPlan}.
 */
public final class VendingStateAndCodecPropertyTest {

    private static Item itemWithLimit(int maxStack) {
        final Item item = new Item() {};
        item.setMaxStackSize(maxStack);
        return item;
    }

    private static final class StubLotteryEntry extends LotteryEntry {

        private final Item itemObj;
        private final NBTTagCompound tag;

        StubLotteryEntry(Item itemObj, int minAmount, int maxAmount, NBTTagCompound tag) {
            this.itemObj = itemObj;
            this.tag = tag;
            setId("stub");
            setItem("test:stub");
            setWeight(10);
            setRarity(LotteryRarity.RARE);
            setMinAmount(minAmount);
            setMaxAmount(maxAmount);
            if (tag != null) {
                setNbtBase64(NbtBase64Util.nbtToBase64(tag));
            }
        }

        @Override
        public ItemStack toItemStack(int amount) {
            final ItemStack stack = new ItemStack(itemObj, Math.max(1, amount), 0);
            if (tag != null) {
                stack.setTagCompound((NBTTagCompound) tag.copy());
            }
            return stack;
        }
    }

    @Property(tries = 200)
    void navigationMemoryEditIsolationAndBrowsingPersistence(@ForAll @IntRange(min = 0, max = 3) int mainTab,
        @ForAll @IntRange(min = 0, max = 2) int scope, @ForAll @IntRange(min = -200, max = 200) int tabId,
        @ForAll @IntRange(min = 0, max = 3) int signInTab, @ForAll @IntRange(min = 0, max = 4) int mailTab)
        throws IOException {
        final Path tempDir = Files.createTempDirectory("gtit-nav-prop");
        final Path prefFile = tempDir.resolve("nav.properties");
        try {
            final NekoNavigationMemory mem = new NekoNavigationMemory(prefFile);
            final String poolId = "pool_" + mainTab + "_" + scope;

            // Edit mode must never write to disk or alter browsing selection.
            mem.remember(true, mainTab, scope, tabId, signInTab, mailTab, poolId);
            assertFalse(Files.exists(prefFile), "Edit mode must never persist to disk");
            assertEquals(0, mem.browsing.mainTab);
            assertEquals(mainTab, mem.selection(true).mainTab);

            // Browsing mode persists when state changes.
            mem.remember(false, mainTab, scope, tabId, signInTab, mailTab, poolId);
            final boolean changedFromDefault = mainTab != 0 || scope != 0
                || tabId != -1
                || signInTab != 0
                || mailTab != 0
                || !poolId.isEmpty();
            assertEquals(changedFromDefault, Files.exists(prefFile));

            // Reloading into a fresh instance recovers exact browsing state.
            final NekoNavigationMemory reloaded = new NekoNavigationMemory(prefFile);
            reloaded.load();
            assertEquals(mainTab, reloaded.browsing.mainTab);
            assertEquals(scope, reloaded.browsing.scope);
            assertEquals(tabId, reloaded.browsing.tabIds[scope]);
            assertEquals(signInTab, reloaded.browsing.signInTab);
            assertEquals(mailTab, reloaded.browsing.mailTab);
            assertEquals(poolId, reloaded.browsing.poolId);
        } finally {
            Files.deleteIfExists(prefFile);
            Files.deleteIfExists(tempDir);
        }
    }

    @Property(tries = 200)
    void vendingLayoutContainmentAndNonOverlapInvariants(@ForAll @IntRange(min = 320, max = 3840) int screenWidth,
        @ForAll @IntRange(min = 240, max = 2160) int screenHeight) {
        final NekoVendingLayout layout = new NekoVendingLayout();
        layout.resize(screenWidth, screenHeight);

        assertTrue(layout.width >= NekoVendingLayout.MIN_WIDTH);
        assertTrue(layout.height >= NekoVendingLayout.MIN_HEIGHT);
        assertTrue(layout.scale > 0f && layout.scale <= 1f);

        // Repeating the exact same dimensions must report no change.
        assertFalse(layout.resize(screenWidth, screenHeight));

        final NekoVendingLayout.Rect[] rects = { layout.header, layout.tools, layout.mainRail, layout.categories,
            layout.business, layout.inventory, layout.detail, layout.input, layout.scene, layout.outputStats,
            layout.editor, layout.catalog, layout.tradeEditor, layout.tradeCatalog, layout.detailActions,
            layout.purchaseDock, layout.rightPane, layout.footer };
        for (NekoVendingLayout.Rect r : rects) {
            assertNotNull(r);
            assertTrue(r.width >= 1 && r.height >= 1);
            assertTrue(r.x >= 0 && r.y >= 0);
            assertTrue(r.right() <= layout.width);
            assertTrue(r.bottom() <= layout.height);
        }
        assertEquals(0, layout.header.y);
        assertEquals(layout.height, layout.footer.bottom());
        assertTrue(layout.categories.right() <= layout.business.x, "Categories and business must not overlap");
        assertTrue(layout.business.right() <= layout.rightPane.x, "Business must remain left of rightPane");
    }

    @Property(tries = 200)
    void coinWithdrawalPlanBoundsAndSlotCeilingConservation(@ForAll @IntRange(min = -5, max = 100_000) int balance,
        @ForAll @IntRange(min = -5, max = 100_000) int requested,
        @ForAll @IntRange(min = -2, max = 64) int availableSlots,
        @ForAll @IntRange(min = -2, max = 64) int stackLimit) {
        final int amount = CoinWithdrawalPlan.amount(balance, requested, availableSlots, stackLimit);
        if (balance <= 0 || requested <= 0 || availableSlots <= 0 || stackLimit <= 0) {
            assertEquals(0, amount);
            return;
        }
        assertTrue(amount >= 0);
        assertTrue(amount <= balance);
        assertTrue(amount <= requested);
        assertTrue(amount <= (long) availableSlots * stackLimit);

        final int slots = CoinWithdrawalPlan.slots(amount, stackLimit);
        assertTrue(slots <= availableSlots);
        if (amount > 0) {
            assertTrue((long) slots * stackLimit >= amount);
            assertTrue((long) (slots - 1) * stackLimit < amount);
        } else {
            assertEquals(0, slots);
        }
        assertThrows(IllegalArgumentException.class, () -> CoinWithdrawalPlan.slots(1, 0));
    }

    @Property(tries = 200)
    void bqQuestIdParserMultiFormatRoundTripAndRejection(@ForAll long msb, @ForAll long lsb) {
        final UUID expected = new UUID(msb, lsb);
        final byte[] raw = ByteBuffer.allocate(16)
            .putLong(msb)
            .putLong(lsb)
            .array();
        final String stdBase64 = Base64.getEncoder()
            .encodeToString(raw);
        final String urlUnpadded = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(raw);
        final String singlePadded = stdBase64.substring(0, 23);

        assertEquals(expected, NekoBqQuestIdParser.parse(expected.toString()));
        assertEquals(expected, NekoBqQuestIdParser.parse(msb + ":" + lsb));
        assertEquals(expected, NekoBqQuestIdParser.parse("  " + msb + " : " + lsb + "  "));
        assertEquals(expected, NekoBqQuestIdParser.parse(stdBase64));
        assertEquals(expected, NekoBqQuestIdParser.parse(urlUnpadded));
        assertEquals(expected, NekoBqQuestIdParser.parse(singlePadded));
        assertTrue(NekoBqQuestIdParser.isValidFormat(stdBase64));

        assertNull(NekoBqQuestIdParser.parse(null));
        assertNull(NekoBqQuestIdParser.parse(""));
        assertNull(NekoBqQuestIdParser.parse("not-a-quest-id"));
        assertFalse(NekoBqQuestIdParser.isValidFormat(""));
    }

    @Property(tries = 200)
    void pityConfigMonotonicSoftBonusAndHardTriggerThreshold(@ForAll boolean enabled,
        @ForAll @IntRange(min = 0, max = 50) int softThreshold,
        @ForAll @DoubleRange(min = 0.0, max = 10.0) double softIncrement,
        @ForAll @IntRange(min = 0, max = 80) int hardThreshold, @ForAll @IntRange(min = 0, max = 100) int count) {
        final PityConfig cfg = new PityConfig();
        cfg.setEnabled(enabled);
        cfg.setSoftPityThreshold(softThreshold);
        cfg.setSoftPityIncrement(softIncrement);
        cfg.setHardPityThreshold(hardThreshold);

        final double bonus = cfg.getSoftPityBonus(count);
        final double nextBonus = cfg.getSoftPityBonus(count + 1);
        assertTrue(bonus >= 1.0);
        assertTrue(nextBonus >= bonus, "Soft pity bonus must be monotonically non-decreasing");

        if (!enabled || softThreshold <= 0 || count < softThreshold) {
            assertEquals(1.0, bonus, 1e-9);
        } else {
            final double expected = 1.0 + (count - softThreshold + 1) * softIncrement;
            assertEquals(expected, bonus, 1e-9);
        }

        final boolean expectedHard = enabled && hardThreshold > 0 && count >= hardThreshold;
        assertEquals(expectedHard, cfg.isHardPityTriggered(count));

        cfg.setGuaranteedRarity("unknown_rarity");
        assertEquals(LotteryRarity.COMMON, cfg.getGuaranteedRarity());
    }

    @Property(tries = 200)
    void lotteryPoolSlotsResizeConservationAndValidation(@ForAll @IntRange(min = 1, max = 10) int initialCount,
        @ForAll @IntRange(min = 1, max = 10) int targetCount, @ForAll boolean creating) {
        final JsonObject json = new JsonObject();
        json.addProperty("entryCount", targetCount);
        final int minAllowed = creating ? LotteryPoolSlots.MIN_NEW_COUNT
            : Math.min(LotteryPoolSlots.MIN_NEW_COUNT, Math.max(1, initialCount));
        if (targetCount < minAllowed) {
            assertThrows(
                IllegalArgumentException.class,
                () -> LotteryPoolSlots.requestedCount(json, initialCount, creating));
        } else {
            assertEquals(targetCount, LotteryPoolSlots.requestedCount(json, initialCount, creating));
        }

        final LotteryPool pool = new LotteryPool();
        LotteryPoolSlots.resize(pool, initialCount);
        assertEquals(
            initialCount,
            pool.getEntries()
                .size());

        // Populate slot 0 with a real prize; resizing down to >= 1 succeeds, while resizing down over a populated tail
        // fails.
        pool.getEntries()
            .get(0)
            .setItem("minecraft:stone");
        pool.getEntries()
            .get(0)
            .setWeight(10);
        LotteryPoolSlots.resize(pool, targetCount);
        assertEquals(
            targetCount,
            pool.getEntries()
                .size());
        assertEquals(
            "minecraft:stone",
            pool.getEntries()
                .get(0)
                .getItem());

        final Set<String> ids = new HashSet<>();
        for (LotteryEntry e : pool.getEntries()) {
            assertTrue(ids.add(e.getId()), "Every slot must have a unique entry ID");
        }

        if (targetCount >= 2) {
            pool.getEntries()
                .get(targetCount - 1)
                .setWeight(5);
            assertThrows(IllegalArgumentException.class, () -> LotteryPoolSlots.resize(pool, targetCount - 1));
        }
    }

    @Property(tries = 200)
    void lotteryWheelLayoutSlotCoordinatesAndHitTestRoundTrip(
        @ForAll @IntRange(min = 1, max = LotteryWheelLayout.MAX_SLOTS) int count,
        @ForAll @IntRange(min = 140, max = 320) int size, @ForAll @IntRange(min = 0, max = 9) int rawSlot,
        @ForAll @IntRange(min = 0, max = 50) int offsetX, @ForAll @IntRange(min = 0, max = 50) int offsetY) {
        final int slot = rawSlot % count;
        final int[] topLeft = LotteryWheelLayout.slotTopLeft(slot, count, size, size);
        final int centerX = topLeft[0] + LotteryWheelLayout.SLOT_SIZE / 2 + offsetX;
        final int centerY = topLeft[1] + LotteryWheelLayout.SLOT_SIZE / 2 + offsetY;

        final int hit = LotteryWheelLayout
            .hitSlot(centerX, centerY, count, size, size, (x, y) -> x + offsetX, (x, y) -> y + offsetY);
        assertEquals(slot, hit);

        // Far outside point must miss all slots.
        assertEquals(-1, LotteryWheelLayout.hitSlot(-1000, -1000, count, size, size, (x, y) -> x, (x, y) -> y));
        // Compact (< 132) rectangular ring layout also produces valid coordinates for all slots.
        for (int i = 0; i < count; i++) {
            final int[] compact = LotteryWheelLayout.slotTopLeft(i, count, 120, 90);
            assertEquals(2, compact.length);
        }
    }

    @Property(tries = 200)
    void lotteryDeliveryPlanSlotBoundAndSplitPrizeConservation(@ForAll @IntRange(min = 1, max = 10) int draws,
        @ForAll @IntRange(min = 1, max = 64) int rawStackLimit, @ForAll @IntRange(min = 1, max = 200) int minAmt,
        @ForAll @IntRange(min = 0, max = 200) int extraAmt, @ForAll boolean withNbt) {
        final int maxAmt = minAmt + extraAmt;
        final int stackLimit = rawStackLimit == 1 ? 1 : rawStackLimit <= 16 ? 16 : 64;
        final NBTTagCompound tag = withNbt ? new NBTTagCompound() : null;
        if (tag != null) tag.setInteger("k", minAmt);

        final StubLotteryEntry entry = new StubLotteryEntry(itemWithLimit(stackLimit), minAmt, maxAmt, tag);
        final LotteryDeliveryPlan plan = LotteryDeliveryPlan.prepare(Collections.singletonList(entry), draws);

        final long slotsPerDraw = ((long) maxAmt + stackLimit - 1) / stackLimit;
        if (slotsPerDraw * draws > 100) {
            assertNull(plan);
            return;
        }
        assertNotNull(plan);
        assertEquals((int) (slotsPerDraw * draws), plan.reservedSlots());

        final int drawnAmount = minAmt + (extraAmt / 2);
        final LotteryDrawResult result = new LotteryDrawResult(entry, false, true, 0, drawnAmount);
        final List<ItemStack> split = plan.splitPrize(result);
        assertTrue(split.size() <= slotsPerDraw);
        int sum = 0;
        for (ItemStack s : split) {
            assertTrue(s.stackSize >= 1 && s.stackSize <= stackLimit);
            if (tag != null) assertEquals(tag, s.getTagCompound());
            sum += s.stackSize;
        }
        assertEquals(drawnAmount, sum);

        // Out-of-range draw counts must be rejected.
        assertNull(LotteryDeliveryPlan.prepare(Collections.singletonList(entry), 0));
        assertNull(LotteryDeliveryPlan.prepare(Collections.singletonList(entry), 11));
    }
}

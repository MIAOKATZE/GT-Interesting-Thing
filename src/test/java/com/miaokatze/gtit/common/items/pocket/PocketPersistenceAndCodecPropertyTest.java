// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.PocketChannelState.Mode;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.EssenceFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Filter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.FluidFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.ItemFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.gui.pocket.PocketSlots;

/**
 * D3 + D5 property-based suite locking:
 * - D3 atomic partial-withdrawal persistence & pending-inventory preservation (2f70cc1, cdb0af6)
 * - D5 Pocket/Filter/Channel/Essence NBT codec round-trip & malformed-input rejection
 * Runs in pure JVM without booting a Minecraft world.
 */
public final class PocketPersistenceAndCodecPropertyTest {

    static {
        PocketTestFixtures.ensurePlainItemRegistered();
    }

    private static Item plainItem() {
        return (Item) Item.itemRegistry.getObject("gtit:model_plain");
    }

    @Provide
    Arbitrary<String> aspectTags() {
        return Arbitraries.strings()
            .withCharRange('a', 'z')
            .ofMinLength(2)
            .ofMaxLength(14);
    }

    @Provide
    Arbitrary<String> fluidNames() {
        return Arbitraries.strings()
            .withCharRange('a', 'z')
            .withChars('_', '.')
            .ofMinLength(2)
            .ofMaxLength(18)
            .filter(s -> !s.isEmpty());
    }

    @Provide
    Arbitrary<String> namespacedTypeIds() {
        final Arbitrary<String> plain = Arbitraries.of("item", "fluid", "essentia", "gas");
        final Arbitrary<String> namespaced = Arbitraries
            .of("thaumicenergistics:essentia", "ae2fc:fluid", "gtit:custom:channel");
        return Arbitraries.oneOf(plain, namespaced);
    }

    @Provide
    Arbitrary<Integer> validGhostAttr() {
        return Arbitraries
            .of(PocketConstants.GHOST_ATTR_NONE, PocketConstants.GHOST_ATTR_BIND, PocketConstants.GHOST_ATTR_MEMORY);
    }

    @Provide
    Arbitrary<String> malformedFilterKeys() {
        return Arbitraries.of(
            "",
            "x",
            "i:",
            "i:abc:0:",
            "i:1:xyz:",
            "i:1",
            "e:no_colon_tag",
            "z:unknown:payload",
            "no_separator_at_all");
    }

    /**
     * D3 (2f70cc1): Native partial withdrawal mutates the live ItemStack count in-place and notifies
     * ModularSlot.onSlotChanged(). The pocket slot must mark PocketInventory dirty and persist the
     * exact remaining count across writeTo -> readFrom rather than reverting to pre-withdrawal stock.
     */
    @Property(tries = 200)
    void partialWithdrawalMarksDirtyAndPersistsRemainingCount(
        @ForAll @IntRange(min = 0, max = PocketInventory.STORAGE_SLOTS - 1) int slotIndex,
        @ForAll @IntRange(min = 2, max = 64) int initialCount, @ForAll @IntRange(min = 0, max = 15) int meta,
        @ForAll @IntRange(min = 1, max = 63) int rawTake) {
        final int take = Math.min(rawTake, initialCount - 1);
        final PocketInventory inv = PocketInventory.readFrom(new NBTTagCompound());
        inv.storage()
            .setStackInSlot(slotIndex, new ItemStack(plainItem(), initialCount, meta));

        final NBTTagCompound carrier = new NBTTagCompound();
        inv.writeTo(carrier);
        inv.markClean();
        assertFalse(inv.isDirty());

        final ModularSlot slot = new PocketSlots().storage(inv, slotIndex);
        final ItemStack live = inv.storageStack(slotIndex);
        assertNotNull(live);
        live.stackSize -= take;
        slot.onSlotChanged();

        assertTrue(inv.isDirty(), "In-place partial withdrawal must mark PocketInventory dirty");

        inv.writeTo(carrier);
        final PocketInventory reloaded = PocketInventory.readFrom(carrier);
        final ItemStack persisted = reloaded.storageStack(slotIndex);
        assertNotNull(persisted);
        assertEquals(initialCount - take, persisted.stackSize);
        assertEquals(meta, persisted.getItemDamage());
    }

    /**
     * D3 (cdb0af6): PocketInventory.writeTo persists storage + essence + filters atomically while
     * preserving unrelated top-level carrier NBT keys (such as pending transfer reservations or
     * external metadata), and readFrom restores every stored item and essence entry identically.
     */
    @Property(tries = 200)
    void atomicWriteToPreservesCarrierMetadataAndRoundTripsContents(
        @ForAll @Size(
            min = 1,
            max = 8) List<@IntRange(min = 0, max = PocketInventory.STORAGE_SLOTS - 1) Integer> rawSlots,
        @ForAll @Size(min = 1, max = 8) List<@IntRange(min = 1, max = 64) Integer> counts,
        @ForAll @Size(min = 1, max = 6) List<@IntRange(min = 1, max = 256) Integer> essenceAmounts,
        @ForAll @LongRange(min = 1L, max = Long.MAX_VALUE) long foreignToken) {
        final PocketInventory inv = PocketInventory.readFrom(new NBTTagCompound());
        final Map<Integer, Integer> expectedSlots = new LinkedHashMap<>();
        final int itemOps = Math.min(rawSlots.size(), counts.size());
        for (int i = 0; i < itemOps; i++) {
            final int slot = rawSlots.get(i);
            final int count = counts.get(i);
            inv.storage()
                .setStackInSlot(slot, new ItemStack(plainItem(), count, i % 16));
            expectedSlots.put(slot, count);
        }

        final Map<String, Integer> expectedEssence = new LinkedHashMap<>();
        for (int i = 0; i < essenceAmounts.size(); i++) {
            final String tag = "aspect_" + i;
            final int added = inv.essence()
                .add(tag, essenceAmounts.get(i));
            assertEquals(
                essenceAmounts.get(i)
                    .intValue(),
                added);
            expectedEssence.put(tag, added);
        }

        final NBTTagCompound carrier = new NBTTagCompound();
        carrier.setLong("gtit_unrelated_marker", foreignToken);
        final NBTTagCompound pending = new NBTTagCompound();
        pending.setLong("reservationToken", foreignToken);
        carrier.setTag(PocketTransferReservation.NBT_KEY, pending);

        inv.writeTo(carrier);
        assertEquals(foreignToken, carrier.getLong("gtit_unrelated_marker"));
        assertTrue(carrier.hasKey(PocketTransferReservation.NBT_KEY, 10));
        assertEquals(
            foreignToken,
            carrier.getCompoundTag(PocketTransferReservation.NBT_KEY)
                .getLong("reservationToken"));

        final PocketInventory reloaded = PocketInventory.readFrom(carrier);
        for (final Map.Entry<Integer, Integer> entry : expectedSlots.entrySet()) {
            final ItemStack stack = reloaded.storageStack(entry.getKey());
            assertNotNull(stack);
            assertEquals(
                entry.getValue()
                    .intValue(),
                stack.stackSize);
        }
        for (final Map.Entry<String, Integer> entry : expectedEssence.entrySet()) {
            assertEquals(
                entry.getValue()
                    .intValue(),
                reloaded.essence()
                    .get(entry.getKey()));
        }
    }

    /**
     * D3 + D5 (cdb0af6): Corrupted storage or essence container types in carrier NBT must be
     * rejected with IllegalStateException while leaving the caller's original NBT completely untouched.
     */
    @Property(tries = 200)
    void malformedPocketNbtIsRejectedWithoutMutatingOriginalTag(@ForAll @IntRange(min = -1000, max = 1000) int bogusInt,
        @ForAll boolean corruptStorageInsteadOfEssence) {
        final NBTTagCompound root = new NBTTagCompound();
        root.setString("sentinel", "preserve_me");
        if (corruptStorageInsteadOfEssence) {
            root.setInteger(PocketConstants.ITEM_CONTENTS, bogusInt);
        } else {
            root.setInteger(PocketConstants.ESSENCE, bogusInt);
        }
        final NBTTagCompound snapshotBefore = (NBTTagCompound) root.copy();

        assertThrows(IllegalStateException.class, () -> PocketInventory.readFrom(root));
        assertEquals(snapshotBefore, root, "Rejected read must never mutate original NBT");
    }

    @Property(tries = 160)
    void unversionedMui2InventoryMigratesOnceWithoutMutatingItsSource(
        @ForAll @IntRange(min = 0, max = PocketInventory.STORAGE_SLOTS - 1) int slot,
        @ForAll @IntRange(min = 1, max = 65536) int count, @ForAll boolean byteCount, @ForAll long token) {
        NBTTagCompound legacy = new NBTTagCompound();
        NBTTagCompound receipt = new NBTTagCompound();
        receipt.setLong("nonce", token);
        receipt.setString("state", "unknown");
        legacy.setTag(PocketTransferReservation.NBT_KEY, receipt);
        legacy.setLong("foreign", token);

        // v2.2.30 used the library serializer directly, including integer counts and slot indices.
        ItemStackHandler original = new ItemStackHandler(PocketInventory.STORAGE_SLOTS);
        int stored = byteCount ? 1 + count % 64 : count;
        ItemStack item = new ItemStack(plainItem(), stored, 37);
        item.setTagCompound(new NBTTagCompound());
        item.getTagCompound()
            .setLong("owner", token);
        original.setStackInSlot(slot, item);
        NBTTagCompound group = original.serializeNBT();
        group.setLong("groupExtra", token);
        NBTTagCompound entry = group.getTagList("Items", 10)
            .getCompoundTagAt(0);
        if (byteCount) entry.setByte("Count", (byte) stored);
        entry.setLong("slotExtra", token);
        legacy.setTag(PocketConstants.ITEM_CONTENTS, group);

        NBTTagCompound cell = new NBTTagCompound();
        cell.setString(PocketConstants.ENTRY_ID, PocketTestFixtures.CELL_A);
        cell.setLong("bindingExtra", token);
        NBTTagList bindings = new NBTTagList();
        bindings.appendTag(cell);
        legacy.setTag(PocketConstants.BOUND_CELLS, bindings);

        NBTTagCompound originalSnapshot = (NBTTagCompound) legacy.copy();
        PocketInventory live = PocketInventory.readFrom(legacy);
        assertFalse(live.isDirty());
        assertTrue(PocketInventory.containsStoredItem(legacy, plainItem(), null));
        assertEquals(stored, live.storageStack(slot).stackSize);
        assertEquals(
            37,
            live.storageStack(slot)
                .getItemDamage());
        ItemStack carrier = new ItemStack(plainItem(), 1);
        carrier.setTagCompound(legacy);
        live.persistTo(carrier);
        NBTTagCompound published = carrier.getTagCompound();
        assertEquals(PocketStorageCodec.CURRENT, published.getInteger(PocketStorageCodec.VERSION));
        assertEquals(receipt, published.getTag(PocketTransferReservation.NBT_KEY));
        assertEquals(token, published.getLong("foreign"));
        assertEquals(
            token,
            published.getTagList(PocketConstants.BOUND_CELLS, 10)
                .getCompoundTagAt(0)
                .getLong("bindingExtra"));
        NBTTagCompound saved = published.getCompoundTag(PocketConstants.ITEM_CONTENTS);
        assertEquals(token, saved.getLong("groupExtra"));
        NBTTagCompound savedItem = saved.getTagList("Items", 10)
            .getCompoundTagAt(0);
        assertEquals(token, savedItem.getLong("slotExtra"));
        assertTrue(savedItem.hasKey("Count", 3));
        assertEquals(stored, savedItem.getInteger("Count"));
        assertEquals(slot, savedItem.getInteger("Slot"));

        // Neither the loaded stack nor its metadata may alias a past or published carrier snapshot.
        live.storageStack(slot)
            .getTagCompound()
            .setLong("owner", ~token);
        assertEquals(originalSnapshot, legacy);
        assertEquals(
            token,
            savedItem.getCompoundTag("tag")
                .getLong("owner"));
        PocketInventory reopened = PocketInventory.readFrom(published);
        reopened.persistTo(carrier);
        assertEquals(published, carrier.getTagCompound());
    }

    @Property(tries = 40)
    void malformedInventoryAndFutureVersionsFailClosed(@ForAll @IntRange(min = 2) int future,
        @ForAll @IntRange(min = 0, max = PocketInventory.STORAGE_SLOTS - 1) int slot) {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger(PocketStorageCodec.VERSION, future);
        root.setString("foreign", "do not overwrite");
        NBTTagCompound before = (NBTTagCompound) root.copy();
        assertFalse(PocketInventory.supportsFormat(root));
        assertThrows(IllegalStateException.class, () -> PocketInventory.readFrom(root));
        assertThrows(IllegalStateException.class, () -> PocketInventory.prepareRoot(root));
        assertThrows(
            IllegalStateException.class,
            () -> PocketInventory.readFrom(null)
                .writeTo(root));
        assertEquals(before, root);

        root.removeTag(PocketStorageCodec.VERSION);
        ItemStackHandler original = new ItemStackHandler(PocketInventory.STORAGE_SLOTS);
        original.setStackInSlot(slot, new ItemStack(plainItem(), 1024));
        NBTTagCompound saved = original.serializeNBT();
        root.setTag(PocketConstants.ITEM_CONTENTS, saved);
        NBTTagList items = saved.getTagList("Items", 10);
        NBTTagCompound entry = items.getCompoundTagAt(0);
        entry.setShort("id", (short) 32766);
        NBTTagCompound missing = (NBTTagCompound) root.copy();
        assertThrows(IllegalStateException.class, () -> PocketInventory.readFrom(root));
        assertEquals(missing, root);

        entry.setShort("id", (short) Item.getIdFromItem(plainItem()));
        items.appendTag(entry.copy());
        NBTTagCompound duplicate = (NBTTagCompound) root.copy();
        assertThrows(IllegalStateException.class, () -> PocketInventory.readFrom(root));
        assertEquals(duplicate, root);
    }

    @Property(tries = 40)
    void failedPublicationLeavesAllPreviousGroupsIntact(@ForAll @IntRange(min = 1, max = 63) int count) {
        NBTTagCompound root = new NBTTagCompound();
        PocketInventory inventory = PocketInventory.readFrom(root);
        inventory.storage()
            .setStackInSlot(0, new ItemStack(plainItem(), count));
        inventory.writeTo(root);
        NBTTagCompound before = (NBTTagCompound) root.copy();
        inventory.storage()
            .setStackInSlot(0, null);
        inventory.distillInput()
            .setStackInSlot(0, new ItemStack(plainItem(), 0));
        assertThrows(IllegalStateException.class, () -> inventory.writeTo(root));
        assertEquals(before, root);
        assertTrue(inventory.isDirty());
    }

    /**
     * D5: PocketFilterConfig NBT codec round-trip preserves item/fluid/essence declarations
     * (including namespaced essence typeIds containing colons), per-slot caps, attr flags,
     * orthogonal uploadBlocked flags, and enforcement predicates.
     */
    @Property(tries = 200)
    void filterConfigCodecRoundTripPreservesFiltersCapsAndFlags(
        @ForAll @IntRange(min = 0, max = PocketConstants.GHOST_ITEM_SLOT_LIMIT - 1) int itemSlot,
        @ForAll @IntRange(min = 1, max = 4096) int itemId, @ForAll @IntRange(min = 0, max = 32767) int itemMeta,
        @ForAll @IntRange(min = 0, max = PocketConstants.GHOST_FLUID_SLOT_LIMIT - 1) int fluidSlot,
        @ForAll("fluidNames") String fluidName,
        @ForAll @IntRange(min = 0, max = PocketConstants.GHOST_ESSENCE_SLOT_LIMIT - 1) int essenceSlot,
        @ForAll("namespacedTypeIds") String typeId, @ForAll("aspectTags") String aspectTag,
        @ForAll @IntRange(min = 0, max = 4096) int rawCap, @ForAll("validGhostAttr") int itemAttr,
        @ForAll boolean uploadBlocked) {
        final int cap = rawCap == 0 ? PocketConstants.FILTER_CAP_UNSET : rawCap;
        final PocketFilterConfig original = new PocketFilterConfig();
        assertTrue(original.add(itemSlot, new ItemFilter(itemSlot, itemId, itemMeta, "", cap)));
        assertTrue(original.add(fluidSlot, new FluidFilter(fluidSlot, fluidName, cap)));
        assertTrue(original.add(essenceSlot, new EssenceFilter(essenceSlot, typeId, aspectTag, cap)));
        original.setAttr(Kind.ITEM, itemSlot, itemAttr);
        original.setUploadBlocked(Kind.ITEM, itemSlot, uploadBlocked);

        final NBTTagCompound root = new NBTTagCompound();
        original.writeTo(root);
        final PocketFilterConfig decoded = PocketFilterConfig.readFrom(root);

        assertEquals(3, decoded.size());
        final Filter dItem = decoded.at(Kind.ITEM, itemSlot);
        final Filter dFluid = decoded.at(Kind.FLUID, fluidSlot);
        final Filter dEssence = decoded.at(Kind.ESSENCE, essenceSlot);
        assertNotNull(dItem);
        assertNotNull(dFluid);
        assertNotNull(dEssence);

        assertEquals(
            original.at(Kind.ITEM, itemSlot)
                .key(),
            dItem.key());
        assertEquals(
            original.at(Kind.FLUID, fluidSlot)
                .key(),
            dFluid.key());
        assertEquals(
            original.at(Kind.ESSENCE, essenceSlot)
                .key(),
            dEssence.key());
        assertEquals(cap, dItem.cap());
        assertEquals(cap, dFluid.cap());
        assertEquals(cap, dEssence.cap());

        // parseKey must round-trip every generated key back to an identical payload key.
        assertEquals(
            dItem.key(),
            PocketFilterConfig.parseKey(dItem.key())
                .key());
        assertEquals(
            dFluid.key(),
            PocketFilterConfig.parseKey(dFluid.key())
                .key());
        assertEquals(
            dEssence.key(),
            PocketFilterConfig.parseKey(dEssence.key())
                .key());

        assertEquals(itemAttr, decoded.attrAt(Kind.ITEM, itemSlot));
        assertEquals(uploadBlocked, decoded.uploadBlockedAt(Kind.ITEM, itemSlot));
        assertEquals(itemAttr != PocketConstants.GHOST_ATTR_MEMORY, decoded.pullsFromCell(Kind.ITEM, itemSlot));
        assertEquals(uploadBlocked, decoded.blocksUpload(Kind.ITEM, itemSlot));
    }

    /**
     * D5: Out-of-bounds slot indices and malformed payload keys are cleanly rejected.
     */
    @Property(tries = 200)
    void filterConfigRejectsOutOfBoundsSlotsAndMalformedKeys(@ForAll @IntRange(min = -50, max = -1) int negativeSlot,
        @ForAll @IntRange(min = 0, max = 50) int excessOffset, @ForAll("malformedFilterKeys") String badKey) {
        assertNull(PocketFilterConfig.parseKey(badKey));

        final PocketFilterConfig config = new PocketFilterConfig();
        assertFalse(PocketFilterConfig.isAllowedSlotIndex(Kind.ITEM, negativeSlot));
        assertFalse(
            PocketFilterConfig.isAllowedSlotIndex(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT + excessOffset));
        assertFalse(
            PocketFilterConfig.isAllowedSlotIndex(Kind.FLUID, PocketConstants.GHOST_FLUID_SLOT_LIMIT + excessOffset));
        assertFalse(
            PocketFilterConfig
                .isAllowedSlotIndex(Kind.ESSENCE, PocketConstants.GHOST_ESSENCE_SLOT_LIMIT + excessOffset));

        final Filter validPayload = new ItemFilter(PocketConstants.FILTER_SLOT_UNSET, 1, 0, "");
        assertNull(config.declare(Kind.ITEM, negativeSlot, validPayload));
        assertNull(config.declare(Kind.ITEM, PocketConstants.GHOST_ITEM_SLOT_LIMIT + excessOffset, validPayload));
        assertTrue(config.isEmpty());
    }

    /**
     * D5: PocketEssenceStore round-trips amounts + cell order through NBT under both default (256)
     * and STACK-upgraded (4096) caps, releases cells upon full extraction, and rejects malformed NBT
     * (empty key, duplicate key, out-of-range amount, oversized cell-order list).
     */
    @Property(tries = 200)
    void essenceStoreCodecRoundTripAndMalformedRejection(
        @ForAll @Size(min = 1, max = 10) List<@IntRange(min = 1, max = 4096) Integer> rawAmounts,
        @ForAll boolean stackUpgraded, @ForAll @IntRange(min = 1, max = 500) int excessOverCap) {
        final int cap = PocketConstants.essenceCapPerTag(stackUpgraded);
        final PocketEssenceStore store = new PocketEssenceStore();
        store.setCapPerTag(() -> cap);

        final List<String> tags = new ArrayList<>();
        final Map<String, Integer> expected = new LinkedHashMap<>();
        for (int i = 0; i < rawAmounts.size(); i++) {
            final String tag = "ess_" + i;
            final int amt = Math.min(rawAmounts.get(i), cap);
            assertEquals(amt, store.add(tag, amt));
            tags.add(tag);
            expected.put(tag, amt);
        }

        final NBTTagCompound root = new NBTTagCompound();
        store.writeTo(root);
        final PocketEssenceStore reloaded = PocketEssenceStore.readFrom(root, null, () -> cap);

        for (final String tag : tags) {
            assertEquals(
                expected.get(tag)
                    .intValue(),
                reloaded.get(tag));
            assertEquals(store.cellOf(tag), reloaded.cellOf(tag));
        }

        // Full extraction frees the cell when undeclared.
        final String firstTag = tags.get(0);
        final int firstAmt = reloaded.get(firstTag);
        assertEquals(firstAmt, reloaded.extract(firstTag, firstAmt));
        assertEquals(0, reloaded.get(firstTag));
        assertEquals(-1, reloaded.cellOf(firstTag));

        // Malformed NBT: amount exceeding cap must be rejected.
        final NBTTagCompound overCapRoot = new NBTTagCompound();
        final NBTTagCompound ess = new NBTTagCompound();
        final NBTTagList list = new NBTTagList();
        final NBTTagCompound badEntry = new NBTTagCompound();
        badEntry.setString(PocketConstants.ASPECT_KEY, "ignis");
        badEntry.setShort(PocketConstants.ASPECT_AMOUNT, (short) Math.min(Short.MAX_VALUE, cap + excessOverCap));
        list.appendTag(badEntry);
        ess.setTag(PocketConstants.ASPECTS, list);
        overCapRoot.setTag(PocketConstants.ESSENCE, ess);
        assertThrows(IllegalStateException.class, () -> PocketEssenceStore.readFrom(overCapRoot, null, () -> cap));

        // Malformed NBT: duplicate aspect key must be rejected.
        final NBTTagCompound dupRoot = new NBTTagCompound();
        final NBTTagCompound dupEss = new NBTTagCompound();
        final NBTTagList dupList = new NBTTagList();
        dupList.appendTag(PocketTestFixtures.aspectEntry("aqua", 5));
        dupList.appendTag(PocketTestFixtures.aspectEntry("aqua", 7));
        dupEss.setTag(PocketConstants.ASPECTS, dupList);
        dupRoot.setTag(PocketConstants.ESSENCE, dupEss);
        assertThrows(IllegalStateException.class, () -> PocketEssenceStore.readFrom(dupRoot, null, () -> cap));

        // Malformed NBT: cell order longer than display grid must be rejected.
        final NBTTagCompound longOrderRoot = new NBTTagCompound();
        final NBTTagList orderList = new NBTTagList();
        for (int i = 0; i <= PocketConstants.ESSENCE_DISPLAY_GRID; i++) {
            orderList.appendTag(new NBTTagString("t" + i));
        }
        longOrderRoot.setTag(PocketConstants.ESSENCE_CELL_ORDER, orderList);
        assertThrows(IllegalStateException.class, () -> PocketEssenceStore.readFrom(longOrderRoot, null, () -> cap));
    }

    /**
     * D5: PocketChannelState relative-tick countdown, retime clamping, skipBeat budget preservation,
     * device cooldown NBT round-trip, and dual-dimension burst cooldown monotonicity.
     */
    @Property(tries = 200)
    void channelStateCountdownRetimeSkipAndCooldownInvariants(@ForAll @IntRange(min = 1, max = 200) int initialPeriod,
        @ForAll @IntRange(min = 1, max = 200) int newPeriod, @ForAll @IntRange(min = 0, max = 250) int advanceTicks,
        @ForAll @LongRange(min = 1_000_000L, max = 2_000_000_000_000L) long deviceBurstMs,
        @ForAll @LongRange(min = 1_000_000L, max = 2_000_000_000_000L) long playerBurstMs,
        @ForAll @LongRange(min = 0L, max = 600_000L) long elapsedMs,
        @ForAll @IntRange(min = -10, max = 300) int cooldownSeconds) {
        final PocketChannelState state = new PocketChannelState();
        state.activate(Mode.SHORT, 100L, deviceBurstMs, initialPeriod);
        assertEquals(Mode.SHORT, state.mode());
        assertEquals(initialPeriod, state.periodTicks());
        assertEquals(initialPeriod, state.ticksUntilDue());
        assertEquals(PocketConstants.SHORT_CHANNEL_BATCHES, state.remainingBatches());

        for (int i = 0; i < advanceTicks; i++) {
            final int before = state.ticksUntilDue();
            state.advanceClock();
            final int after = state.ticksUntilDue();
            assertTrue(after >= 0, "Countdown must never go negative");
            assertEquals(Math.max(0, before - 1), after);
        }
        assertEquals(state.ticksUntilDue() == 0, state.due());

        // Retime must clamp ticksUntilDue to newPeriod and never inflate it.
        final int beforeRetime = state.ticksUntilDue();
        state.retime(newPeriod);
        assertEquals(newPeriod, state.periodTicks());
        assertEquals(Math.min(beforeRetime, newPeriod), state.ticksUntilDue());

        // skipBeat reloads periodTicks without consuming remainingBatches.
        final int batchesBeforeSkip = state.remainingBatches();
        state.skipBeat();
        assertEquals(batchesBeforeSkip, state.remainingBatches());
        assertEquals(newPeriod, state.ticksUntilDue());

        // finishBatch decrements remainingBatches and transitions to NONE on exhaustion.
        for (int b = batchesBeforeSkip; b > 0; b--) {
            state.finishBatch();
            if (b > 1) {
                assertEquals(Mode.SHORT, state.mode());
                assertEquals(b - 1, state.remainingBatches());
                assertEquals(newPeriod, state.ticksUntilDue());
            } else {
                assertEquals(Mode.NONE, state.mode());
                assertTrue(state.idle());
                assertEquals(0, state.remainingBatches());
            }
        }

        // Device cooldown NBT round-trip and dual-dimension cooldown symmetry.
        final NBTTagCompound carrier = new NBTTagCompound();
        PocketChannelState.writeDeviceLastBurstAtMs(carrier, deviceBurstMs);
        assertEquals(deviceBurstMs, PocketChannelState.readDeviceLastBurstAtMs(carrier));

        final long nowMs = Math.max(deviceBurstMs, playerBurstMs) + elapsedMs;
        final long devRem = PocketChannelState.remainingCooldownSeconds(deviceBurstMs, nowMs, cooldownSeconds);
        final long plyRem = PocketChannelState.remainingCooldownSeconds(playerBurstMs, nowMs, cooldownSeconds);
        final long dualRem = PocketChannelState
            .burstCooldownRemaining(deviceBurstMs, playerBurstMs, nowMs, cooldownSeconds);
        assertTrue(devRem >= 0L && plyRem >= 0L && dualRem >= 0L);
        assertEquals(Math.max(devRem, plyRem), dualRem);
        if (cooldownSeconds <= 0) {
            assertEquals(0L, dualRem);
        }
    }
}

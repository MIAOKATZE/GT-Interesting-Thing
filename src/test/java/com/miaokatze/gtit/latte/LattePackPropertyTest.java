// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.google.common.collect.ArrayListMultimap;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.gtit.main.GTInterestingThing;

import cpw.mods.fml.common.DummyModContainer;
import cpw.mods.fml.common.ModMetadata;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent.Action;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent.MissingMapping;

class LattePackPropertyTest {

    @Property(tries = 250)
    void pickupOnlyMovesTheAvailableAmount(@ForAll @IntRange(min = 1, max = 64) int limit,
        @ForAll @IntRange(min = 0, max = 576) int occupied, @ForAll @IntRange(min = 1, max = 128) int requested) {
        LatteLedger ledger = new LatteLedger("test");
        LattePack pack = ledger.adopt(UUID.randomUUID()).pack;
        Item item = new Item().setMaxStackSize(limit);
        int capacity = 9 * limit;
        int used = Math.min(capacity, occupied);
        int moved = Math.min(requested, capacity - used);
        if (used > 0) assertEquals(used, pack.deposit(new ItemStack(item, used), false));
        ledger.setDirty(false);
        ItemStack drop = new ItemStack(item, requested);
        assertEquals(moved, pack.deposit(drop, true));
        assertFalse(ledger.isDirty());
        assertEquals(moved, pack.deposit(drop, false));
        assertEquals(moved > 0, ledger.isDirty());
        assertEquals(requested, drop.stackSize);
        int total = 0;
        for (int i = 0; i < LattePack.SIZE; i++) {
            ItemStack stack = pack.getStackInSlot(i);
            if (stack == null) continue;
            assertTrue(i >= LattePack.CARGO && i < LattePack.CARGO + 9);
            assertNotSame(drop, stack);
            assertTrue(stack.stackSize > 0 && stack.stackSize <= limit);
            total += stack.stackSize;
        }
        assertEquals(used + moved, total);
    }

    @Test
    void expansionIsNotAContainerAndShrinkingCannotStrandItems() {
        LattePack pack = new LattePack(null);
        ItemStack bag = new ItemStack(new LatteSupply(Kind.PACK));
        ItemStack frame = new ItemStack(new LatteSupply(Kind.FRAME));
        ItemStack cargo = new ItemStack(new Item());
        assertEquals(9, pack.capacity());
        assertSame(cargo, pack.insert(LattePack.CARGO + 9, cargo, false));
        assertSame(cargo, pack.insert(LattePack.BAG, cargo, false));
        assertTrue(pack.accepts(LattePack.CARGO, bag));
        assertNull(pack.insert(LattePack.BAG, bag, false));
        assertEquals(18, pack.capacity());
        assertNull(pack.insert(LattePack.CARGO + 17, cargo, false));
        assertNull(pack.extract(LattePack.BAG, 1, true));
        assertNull(pack.extract(LattePack.BAG, 1, false));
        assertSame(bag, pack.getStackInSlot(LattePack.BAG));
        assertTrue(pack.accepts(LattePack.BAG, frame));
        pack.set(LattePack.BAG, frame);
        assertEquals(27, pack.capacity());
        assertEquals(35, LattePack.CARGO_END - 1);
        assertNull(pack.insert(LattePack.CARGO_END - 1, cargo.copy(), false));
        assertFalse(pack.accepts(LattePack.BAG, bag));
        assertNotNull(pack.extract(LattePack.CARGO_END - 1, 1, false));
        assertTrue(pack.accepts(LattePack.BAG, bag));
        assertFalse(pack.canTake(LattePack.BAG));
        assertSame(cargo, pack.extract(LattePack.CARGO + 17, 1, false));
        assertSame(frame, pack.extract(LattePack.BAG, 1, false));
        assertEquals(9, pack.capacity());
    }

    @Test
    void equipmentUsesOriginalGearAndBrokenWeaponsAreCleared() {
        LatteLedger ledger = new LatteLedger("test");
        Bond bond = ledger.adopt(UUID.randomUUID());
        ItemStack charm = new ItemStack(new LatteCharm(LatteCharm.Kind.BELL));
        assertFalse(bond.pack.accepts(LattePack.BOOTS, charm));
        assertNull(bond.pack.insert(LattePack.CHARM, charm, false));
        assertSame(charm, bond.gear[0]);
        assertEquals(1, bond.pack.limit(LattePack.MELEE));
        assertEquals(64, bond.pack.limit(LattePack.AMMO));
        ItemStack blade = new ItemStack(new Item());
        bond.pack.set(LattePack.MELEE, blade);
        ledger.setDirty(false);
        blade.stackSize = 0;
        bond.pack.used(LattePack.MELEE);
        assertTrue(ledger.isDirty());
        assertNull(bond.pack.getStackInSlot(LattePack.MELEE));
    }

    @Property(tries = 8)
    void everyCharmSlotIsIndependentOfTheBagAndRejectsRenamedDuplicates(@ForAll @IntRange(min = 0, max = 7) int n) {
        LatteLedger ledger = new LatteLedger("test");
        Bond bond = ledger.adopt(UUID.randomUUID());
        LattePack pack = bond.pack;
        int slot = LattePack.charmSlot(n);
        int other = LattePack.charmSlot((n + 1) % LattePack.CHARM_COUNT);
        assertEquals(n == 0 ? 0 : 35 + n, slot);
        assertTrue(LattePack.isCharmSlot(slot));
        assertEquals(1, pack.limit(slot));
        assertTrue(pack.canTake(slot));
        assertFalse(pack.accepts(slot, new ItemStack(new Item())));
        ItemStack bell = new ItemStack(new LatteCharm(LatteCharm.Kind.BELL));
        assertNull(pack.insert(slot, bell, false));
        ItemStack spare = new ItemStack(new LatteCharm(LatteCharm.Kind.BELL)).setStackDisplayName("second");
        ledger.setDirty(false);
        assertTrue(pack.accepts(slot, spare));
        assertFalse(pack.accepts(other, spare));
        assertSame(spare, pack.insert(other, spare, true));
        assertSame(spare, pack.insert(other, spare, false));
        pack.set(other, spare);
        assertNull(pack.getStackInSlot(other));
        assertFalse(ledger.isDirty());
        assertEquals(1, pack.deposit(spare, false));
        assertNull(pack.getStackInSlot(other));
        assertEquals(
            "second",
            pack.getStackInSlot(LattePack.CARGO)
                .getDisplayName());
        assertNull(pack.insert(other, new ItemStack(new LatteCharm(LatteCharm.Kind.STAR)), false));
        assertTrue(bond.charm(LatteCharm.Kind.BELL));
        assertTrue(bond.charm(LatteCharm.Kind.STAR));
        assertSame(bell, pack.extract(slot, 1, false));
        assertFalse(bond.charm(LatteCharm.Kind.BELL));
        assertTrue(bond.charm(LatteCharm.Kind.STAR));
        assertNull(pack.insert(slot, spare, false));
        assertTrue(bond.charm(LatteCharm.Kind.BELL));
    }

    @Test
    void aFullCharmRowDoesNotReplaceGearAndRemovingOneReopensOnlyThatSlot() {
        Bond bond = new LatteLedger("test").adopt(UUID.randomUUID());
        LattePack pack = bond.pack;
        LatteCharm.Kind[] kinds = LatteCharm.Kind.values();
        ItemStack[] worn = new ItemStack[LattePack.CHARM_COUNT];
        for (int i = 0; i < worn.length; i++) {
            assertEquals(LattePack.charmSlot(i), pack.emptyCharmSlot());
            worn[i] = new ItemStack(new LatteCharm(kinds[i]));
            assertNull(pack.insert(pack.emptyCharmSlot(), worn[i], false));
        }
        assertEquals(-1, pack.emptyCharmSlot());
        ItemStack spare = new ItemStack(new LatteCharm(kinds[worn.length]));
        assertEquals(1, pack.deposit(spare, false));
        assertFalse(bond.charm(kinds[worn.length]));
        for (int i = 0; i < worn.length; i++) {
            assertSame(worn[i], pack.getStackInSlot(LattePack.charmSlot(i)));
            assertTrue(bond.charm(kinds[i]));
        }
        int slot = LattePack.charmSlot(4);
        assertSame(worn[4], pack.extract(slot, 1, false));
        assertFalse(bond.charm(kinds[4]));
        assertEquals(slot, pack.emptyCharmSlot());
        assertNull(pack.insert(slot, pack.extract(LattePack.CARGO, 1, false), false));
        assertEquals(-1, pack.emptyCharmSlot());
        assertTrue(bond.charm(kinds[worn.length]));
        assertNull(pack.getStackInSlot(LattePack.CARGO));
    }

    @Test
    void offhandAndAppendedCharmsNeverOccupyCargoOrTrapAnEmptyBag() {
        LattePack pack = new LatteLedger("test").adopt(UUID.randomUUID()).pack;
        assertEquals(8, LattePack.CHARM_COUNT);
        assertEquals(43, LattePack.OFFHAND);
        assertEquals(44, LattePack.SIZE);
        assertThrows(IndexOutOfBoundsException.class, () -> LattePack.charmSlot(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> LattePack.charmSlot(LattePack.CHARM_COUNT));
        for (int i = -1; i <= LattePack.SIZE; i++) {
            assertEquals(i == 0 || i >= 36 && i <= 42, LattePack.isCharmSlot(i));
            assertEquals(i >= 9 && i <= 35, LattePack.isCargoSlot(i));
        }
        ItemStack shield = new ItemStack(new LatteShield());
        ItemStack charm = new ItemStack(new LatteCharm(LatteCharm.Kind.RIBBON));
        int last = LattePack.charmSlot(7);
        assertEquals(64, pack.limit(LattePack.OFFHAND));
        assertFalse(pack.accepts(LattePack.OFFHAND, charm));
        assertFalse(pack.accepts(LattePack.OFFHAND, new ItemStack(shield.getItem(), 2)));
        assertFalse(pack.accepts(last, shield));
        for (int i = LattePack.MELEE; i <= LattePack.AMMO; i++) assertFalse(pack.accepts(i, shield));
        assertNull(pack.insert(LattePack.OFFHAND, shield, false));
        assertEquals(1, pack.limit(LattePack.OFFHAND));
        ItemStack spare = shield.copy();
        assertSame(spare, pack.insert(LattePack.OFFHAND, spare, false));
        assertNull(pack.insert(last, charm, false));
        ItemStack frame = new ItemStack(new LatteSupply(Kind.FRAME));
        assertNull(pack.insert(LattePack.BAG, frame, false));
        assertEquals(27 * 64, pack.deposit(new ItemStack(new Item(), 27 * 64 + 1), true));
        assertSame(frame, pack.extract(LattePack.BAG, 1, false));
        assertEquals(9, pack.capacity());
        assertSame(charm, pack.extract(last, 1, false));
        assertSame(shield, pack.extract(LattePack.OFFHAND, 1, false));
    }

    @Test
    void replacingAFrameWithEighteenOccupiedSlotsStillWorksAndBothBagsSurviveASave() {
        LattePack pack = new LattePack(null);
        int firstHidden = LattePack.CARGO + 18;
        ItemStack frame = new ItemStack(new LatteSupply(Kind.FRAME)).setStackDisplayName("original");
        ItemStack smaller = new ItemStack(new LatteSupply(Kind.PACK)).setStackDisplayName("replacement");
        pack.set(LattePack.BAG, frame);
        for (int i = LattePack.CARGO; i <= firstHidden; i++) pack.set(i, new ItemStack(new Item(), 64));
        assertFalse(pack.accepts(LattePack.BAG, smaller));
        pack.set(firstHidden, null);
        assertTrue(pack.accepts(LattePack.BAG, smaller));
        assertTrue(pack.canSwap(LattePack.BAG, smaller));
        pack.set(LattePack.BAG, smaller);
        int revision = pack.revision();
        LattePack saved = pack.includingCursor(LattePack.BAG, frame);
        assertTrue(ItemStack.areItemStacksEqual(frame, saved.getStackInSlot(LattePack.BAG)));
        assertTrue(ItemStack.areItemStacksEqual(smaller, saved.getStackInSlot(firstHidden)));
        assertEquals(27, saved.capacity());
        assertEquals(18, pack.capacity());
        assertSame(smaller, pack.getStackInSlot(LattePack.BAG));
        assertNull(pack.getStackInSlot(firstHidden));
        assertEquals(revision, pack.revision());
        assertNull(pack.putBack(LattePack.BAG, frame));
        for (int i = 0; i < LattePack.SIZE; i++)
            assertTrue(ItemStack.areItemStacksEqual(saved.getStackInSlot(i), pack.getStackInSlot(i)));
    }

    @Property(tries = 63)
    void partialShiftFromLegacySlotsDebitsExactlyWhatFit(@ForAll @IntRange(min = 2, max = 64) int count) {
        LatteLedger ledger = new LatteLedger("test");
        LattePack pack = ledger.adopt(UUID.randomUUID()).pack;
        ItemStack food = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), count).setStackDisplayName("For later");
        ItemStack nested = new ItemStack(new Item(), count);
        nested.setTagInfo("Contents", food.writeToNBT(new NBTTagCompound()));
        for (int room = 1; room < count; room++) {
            // A verified return can restore the old stack without registering a synthetic item in Forge.
            assertNull(pack.putBack(LattePack.OFFHAND, food.copy()));
            pack.set(LattePack.CARGO, nested.copy());
            partialShift(ledger, pack, LattePack.OFFHAND, room);
            partialShift(ledger, pack, LattePack.CARGO, room);
        }
    }

    private static void partialShift(LatteLedger ledger, LattePack pack, int slot, int room) {
        ItemStack source = pack.getStackInSlot(slot);
        assertTrue(pack.canTake(slot));
        assertFalse(pack.accepts(slot, source));
        int count = source.stackSize;
        int revision = pack.revision();
        ledger.setDirty(false);
        // MUI2 merges a copy into the player's inventory before writing the remainder to the source.
        ItemStack remainder = source.copy();
        ItemStack moved = remainder.splitStack(room);
        ItemStack expected = remainder.copy();
        assertTrue(pack.reduceLegacy(slot, remainder));
        ItemStack saved = pack.getStackInSlot(slot);
        assertTrue(ItemStack.areItemStacksEqual(expected, saved));
        assertEquals(count, moved.stackSize + saved.stackSize);
        assertEquals(revision + 1, pack.revision());
        assertTrue(ledger.isDirty());
        assertFalse(pack.accepts(slot, saved));
        rejectedReduction(pack, slot, expected);
        assertSame(saved, pack.extract(slot, count, false));
    }

    @Test
    void anOldOversizedStackUsesNormalWritesOnceItFitsAgain() {
        LattePack pack = new LatteLedger("test").adopt(UUID.randomUUID()).pack;
        int slot = LattePack.CARGO;
        Item item = new Item().setMaxStackSize(8);
        // A single handler extraction would cap the first debit at eight and leave the wrong remainder.
        pack.set(slot, new ItemStack(item, 29));
        for (int remaining : new int[] { 12, 8 }) {
            assertTrue(pack.reduceLegacy(slot, new ItemStack(item, remaining)));
            assertEquals(remaining, pack.getStackInSlot(slot).stackSize);
        }
        rejectedReduction(pack, slot, new ItemStack(item, 7));
    }

    @Test
    void aLegacyRemainderCannotReplaceAnItemOrChangeItsTags() {
        LatteLedger ledger = new LatteLedger("test");
        LattePack pack = ledger.adopt(UUID.randomUUID()).pack;
        int slot = LattePack.OFFHAND;
        ItemStack food = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), 8).setStackDisplayName("For later");
        assertNull(pack.putBack(slot, food));
        ItemStack other = new ItemStack(new LatteCafe(LatteCafe.Kind.ROLL), 7).setStackDisplayName("For later");
        ItemStack changed = food.copy();
        changed.stackSize = 7;
        changed.setItemDamage(1);
        ItemStack renamed = food.copy()
            .setStackDisplayName("Today");
        renamed.stackSize = 7;
        ledger.setDirty(false);
        rejectedReduction(pack, slot, null);
        rejectedReduction(pack, slot, other);
        rejectedReduction(pack, slot, changed);
        rejectedReduction(pack, slot, renamed);
        for (int count : new int[] { -1, 0, 8, 9 }) {
            ItemStack invalid = food.copy();
            invalid.stackSize = count;
            rejectedReduction(pack, slot, invalid);
        }
        assertFalse(ledger.isDirty());
    }

    @Test
    void emptyValidAndInaccessibleSlotsCannotUseTheReductionPath() {
        LattePack pack = new LattePack(null);
        int slot = LattePack.OFFHAND;
        ItemStack food = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), 8);
        rejectedReduction(pack, slot, new ItemStack(food.getItem(), 7));
        pack.set(slot, food);
        assertTrue(pack.accepts(slot, food));
        rejectedReduction(pack, slot, new ItemStack(food.getItem(), 7));
        ItemStack named = food.copy()
            .setStackDisplayName("For later");
        pack.set(LattePack.CARGO, named);
        ItemStack remainder = named.copy();
        remainder.stackSize--;
        rejectedReduction(pack, LattePack.CARGO, remainder);
        int hidden = LattePack.CARGO + pack.capacity();
        pack.set(hidden, named.copy());
        assertFalse(pack.canTake(hidden));
        rejectedReduction(pack, hidden, remainder);
        assertFalse(pack.reduceLegacy(-1, remainder));
        assertFalse(pack.reduceLegacy(LattePack.SIZE, remainder));
    }

    private static void rejectedReduction(LattePack pack, int slot, ItemStack remainder) {
        int revision = pack.revision();
        ItemStack source = pack.getStackInSlot(slot);
        ItemStack before = ItemStack.copyItemStack(source);
        assertFalse(pack.reduceLegacy(slot, remainder));
        assertSame(source, pack.getStackInSlot(slot));
        assertTrue(ItemStack.areItemStacksEqual(before, source));
        assertEquals(revision, pack.revision());
    }

    @Test
    void nestedInventoryIsRefusedWhileCustomNamesAndDifferentTagsSurvive() {
        LattePack pack = new LattePack(null);
        ItemStack first = new ItemStack(new Item(), 12);
        first.setStackDisplayName("sugar");
        ItemStack second = first.copy()
            .setStackDisplayName("salt");
        assertEquals(12, pack.deposit(first, false));
        assertEquals(12, pack.deposit(second, false));
        assertEquals(
            "sugar",
            pack.getStackInSlot(LattePack.CARGO)
                .getDisplayName());
        assertEquals(
            "salt",
            pack.getStackInSlot(LattePack.CARGO + 1)
                .getDisplayName());
        NBTTagCompound inner = new NBTTagCompound();
        inner.setShort("id", (short) 1);
        inner.setByte("Count", (byte) 1);
        NBTTagList entries = new NBTTagList();
        entries.appendTag(inner);
        NBTTagCompound block = new NBTTagCompound();
        block.setTag("Items", entries);
        first.getTagCompound()
            .setTag("BlockEntityTag", block);
        assertEquals(0, pack.deposit(first, false));
        assertFalse(pack.accepts(LattePack.CARGO, first));
        assertNull(pack.getStackInSlot(LattePack.CARGO + 2));
    }

    @Test
    void onlyTheValidatedChamberStackIsExemptFromTheNestedInventoryCheck() {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound tool = new NBTTagCompound();
        NBTTagCompound bolt = new NBTTagCompound();
        bolt.setShort("id", (short) 77);
        bolt.setByte("Count", (byte) 1);
        tool.setTag("LoadedItem", bolt);
        root.setTag("InfiTool", tool);
        assertTrue(LattePack.nested(root, 0, false));
        assertFalse(LattePack.nested(root, 0, true));
        root.setTag("Other", tool.copy());
        assertTrue(LattePack.nested(root, 0, true));
        root.removeTag("Other");
        tool.setTag("Spare", bolt.copy());
        assertTrue(LattePack.nested(root, 0, true));
        tool.removeTag("Spare");
        NBTTagList items = new NBTTagList();
        items.appendTag(bolt.copy());
        NBTTagCompound payload = new NBTTagCompound();
        payload.setTag("Items", items);
        bolt.setTag("tag", payload);
        assertTrue(LattePack.nested(root, 0, true));
        NBTTagList rows = new NBTTagList();
        rows.appendTag(items);
        payload.setTag("Items", rows);
        assertTrue(LattePack.nested(root, 0, true));
        assertEquals(1, rows.tagCount());
        assertEquals(1, items.tagCount());
        bolt.removeTag("tag");
        assertFalse(LattePack.nested(root, 0, true));
    }

    @Test
    void onlyRetiredItemsInOurForgeNamespaceAreIgnored() {
        ModMetadata mod = new ModMetadata();
        mod.modId = GTInterestingThing.MODID;
        ArrayListMultimap<String, MissingMapping> missing = ArrayListMultimap.create();
        // Forge prefixes saved registry names with 1 for blocks and 2 for items.
        MissingMapping item = new MissingMapping("\u0002gtit:latte_relic", 23000);
        MissingMapping block = new MissingMapping("\u0001gtit:latte_relic", 2000);
        MissingMapping active = new MissingMapping("\u0002gtit:latte_sentinel", 23001);
        MissingMapping other = new MissingMapping("\u0002example:latte_relic", 23002);
        missing.put(mod.modId, item);
        missing.put(mod.modId, block);
        missing.put(mod.modId, active);
        missing.put("example", other);
        FMLMissingMappingsEvent event = new FMLMissingMappingsEvent(missing);
        event.applyModContainer(new DummyModContainer(mod));
        new GTInterestingThing().onMissingMappings(event);
        assertEquals(Action.IGNORE, item.getAction());
        assertEquals(Action.DEFAULT, block.getAction());
        assertEquals(Action.DEFAULT, active.getAction());
        assertEquals(Action.DEFAULT, other.getAction());
    }

    @Test
    void onlyExplicitlyRetiredItemNamesFreeSavedGearAndCargoSlots() {
        Bond bond = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound saved = bond.write();
        saved.setTag("Gear0", savedStack("gtit:latte_hourglass"));
        saved.setTag("Pack42", savedStack("gtit:latte_hourglass"));
        saved.setTag("Pack9", savedStack("gtit:latte_striker"));
        saved.setTag("Pack35", savedStack("gtit:latte_relic"));
        saved.setTag("Pack10", savedStack("example:latte_relic"));
        saved.setTag("Pack11", savedStack("gtit:latte_relic_extra"));
        bond.read(saved);
        NBTTagCompound restored = bond.write();
        for (String key : new String[] { "Gear0", "Pack42", "Pack9", "Pack35" }) {
            assertFalse(restored.hasKey(key));
        }
        assertEquals(LattePack.CHARM, bond.pack.emptyCharmSlot());
        assertTrue(bond.pack.canTake(42));
        assertTrue(bond.pack.canTake(LattePack.BAG));
        assertFalse(bond.pack.locked(9));
        for (int slot : new int[] { 10, 11 }) {
            assertTrue(bond.pack.locked(slot));
            assertEquals(saved.getTag("Pack" + slot), restored.getTag("Pack" + slot));
        }
        assertFalse(LatteSupply.retired("gtit:latte_sentinel"));
        assertFalse(LatteSupply.retired(null));
    }

    private static NBTTagCompound savedStack(String name) {
        NBTTagCompound stack = new NBTTagCompound();
        stack.setShort("id", (short) 23000);
        stack.setByte("Count", (byte) 1);
        stack.setString("gtitItem", name);
        return stack;
    }

    @Test
    void packWritesNativeStackFieldsOnlyOnceAndClearsEmptySlots() {
        // NativeScenario checks item ID resolution inside the real Forge registry. Never mutate it from JUnit.
        LatteLedger ledger = new LatteLedger("test");
        Bond bond = ledger.adopt(UUID.randomUUID());
        Item item = new Item();
        bond.gear[0] = new ItemStack(item);
        bond.pack.set(LattePack.CARGO, new ItemStack(item, 7, 11).setStackDisplayName("home"));
        NBTTagCompound tag = bond.write();
        assertTrue(tag.hasKey("Gear0"));
        assertFalse(tag.hasKey("Pack0"));
        NBTTagCompound cargo = tag.getCompoundTag("Pack" + LattePack.CARGO);
        assertEquals(7, cargo.getByte("Count"));
        assertEquals(11, cargo.getShort("Damage"));
        assertEquals(
            "home",
            cargo.getCompoundTag("tag")
                .getCompoundTag("display")
                .getString("Name"));
        ledger.setDirty(false);
        bond.pack.read(new NBTTagCompound());
        assertFalse(ledger.isDirty());
        assertNull(bond.pack.getStackInSlot(LattePack.CARGO));
        assertSame(bond.gear[0], bond.pack.getStackInSlot(LattePack.CHARM));
        bond.pack.write(tag);
        assertFalse(tag.hasKey("Pack" + LattePack.CARGO));
        assertTrue(tag.hasKey("Gear0"));
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.CARGO;
import static com.miaokatze.gtit.latte.LattePack.OFFHAND;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteContainer.Lifted;

class LatteContainerPropertyTest {

    @Test
    void promotionAndWardrobeSkipKeepsakesAndDistinguishThemFromMissingMaterials() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        owner.inventory = new InventoryPlayer(owner);
        for (LatteSupply.Kind kind : new LatteSupply.Kind[] { LatteSupply.Kind.COOKIE, LatteSupply.Kind.SENTINEL,
            LatteSupply.Kind.TREAT }) {
            ItemStack[] slots = owner.inventory.mainInventory = new ItemStack[36];
            ItemStack ordinary = new ItemStack(new LatteSupply(kind));
            assertEquals(-1, LatteSupply.find(owner, kind));
            slots[0] = ordinary.copy()
                .setStackDisplayName("Our first trip");
            slots[1] = ordinary.copy();
            NBTTagList lines = new NBTTagList();
            lines.appendTag(new NBTTagString("Souvenir"));
            NBTTagCompound display = new NBTTagCompound();
            display.setTag("Lore", lines);
            slots[1].setTagInfo("display", display);
            slots[2] = ordinary.copy();
            slots[2].setTagInfo("ench", new NBTTagList());
            slots[35] = ordinary;
            assertEquals(35, LatteSupply.find(owner, kind));
            slots[35] = null;
            assertEquals(LatteSupply.PROTECTED, LatteSupply.find(owner, kind));
        }
    }

    @Property(tries = 100)
    void partialPlacementAndDragKeepOnlyTheUnspentPartOfTheOriginalStack(@ForAll @IntRange(min = 3, max = 64) int count,
        @ForAll boolean occupied) {
        LattePack pack = new LattePack(null);
        ItemStack source = new ItemStack(new Item(), count);
        ItemStack cursor = source.splitStack(count);
        Lifted lifted = Lifted.take(CARGO, source, count, cursor);
        assertNotNull(lifted);
        ItemStack placed = cursor.splitStack(1);
        assertSame(lifted, lifted.remainder(cursor, false));
        ItemStack drag = cursor.copy();
        drag.stackSize--;
        assertSame(lifted, lifted.remainder(drag, true));
        assertFalse(lifted.matches(cursor));
        ItemStack blocker = new ItemStack(new Item());
        if (occupied) pack.set(CARGO, blocker);
        assertNull(lifted.restore(pack, drag, drag));
        ItemStack restored = pack.getStackInSlot(occupied ? CARGO + 1 : CARGO);
        assertTrue(restored.isItemEqual(placed));
        assertEquals(count, restored.stackSize + placed.stackSize + 1);
        if (occupied) assertSame(blocker, pack.getStackInSlot(CARGO));
        assertFalse(lifted.matches(drag));
    }

    @Property(tries = 100)
    void aMidDragSaveOwnsTheExactRemainderWithoutMovingTheLiveCursor(@ForAll @IntRange(min = 2, max = 64) int count,
        @ForAll boolean split) {
        var bond = new LatteLedger("snapshot").adopt(UUID.randomUUID());
        var owner = allocate(EntityPlayerMP.class);
        owner.inventory = new InventoryPlayer(owner);
        var session = new LatteSession(owner, bond);
        var book = allocate(LatteContainer.class);
        set(book, "session", session);
        owner.openContainer = book;
        ItemStack source = new ItemStack(new Item(), count);
        source.setTagCompound(new NBTTagCompound());
        source.getTagCompound()
            .setInteger("order", count);
        bond.pack.set(CARGO, source);
        int taken = split ? (count + 1) / 2 : count;
        // ModularContainer#slotClick splits in place, then writes the shortened stack back to its slot.
        ItemStack held = source.splitStack(taken);
        bond.pack.set(CARGO, source.stackSize == 0 ? null : source);
        Lifted lifted = Lifted.take(CARGO, source, count, held);
        assertNotNull(lifted);
        owner.inventory.setItemStack(held);
        set(book, "lifted", lifted);
        int revision = bond.pack.revision();
        for (int i = 0; i < 2; i++) {
            LattePack snapshot = LatteContainer.forSave(session);
            assertNotSame(bond.pack, snapshot);
            assertEquals(count, snapshot.getStackInSlot(CARGO).stackSize);
            snapshot.getStackInSlot(CARGO)
                .getTagCompound()
                .setInteger("order", -1);
            assertEquals(
                count,
                held.getTagCompound()
                    .getInteger("order"));
            assertEquals(taken, held.stackSize);
            assertSame(held, owner.inventory.getItemStack());
            assertTrue(lifted.matches(held));
            if (split) {
                assertEquals(count - taken, source.stackSize);
                assertEquals(
                    count,
                    source.getTagCompound()
                        .getInteger("order"));
            } else assertNull(bond.pack.getStackInSlot(CARGO));
            assertEquals(revision, bond.pack.revision());
        }
        owner.inventory.setItemStack(held.copy());
        assertSame(bond.pack, LatteContainer.forSave(session));
        owner.inventory.setItemStack(null);
        assertSame(bond.pack, LatteContainer.forSave(session));
    }

    @Property(tries = 80)
    void sharingOneBiteWithAFullInventoryReturnsTheRemainingFood(@ForAll @IntRange(min = 2, max = 64) int count) {
        InventoryPlayer inventory = new InventoryPlayer(null);
        Item filler = new Item();
        for (int i = 0; i < inventory.mainInventory.length; i++) inventory.mainInventory[i] = new ItemStack(filler, 64);
        ItemStack source = new ItemStack(new ItemFood(3, false), count);
        ItemStack before = source.splitStack(count);
        Lifted lifted = Lifted.take(CARGO, source, count, before);
        inventory.setItemStack(before);
        ItemStack serving = LatteHunger.takeCursor(inventory, false);
        ItemStack after = inventory.getItemStack();
        assertNotNull(serving);
        assertNotSame(before, after);
        assertSame(lifted, lifted.served(before, after));
        LattePack pack = new LattePack(null);
        assertNull(lifted.restore(pack, after, after));
        assertEquals(count, serving.stackSize + pack.getStackInSlot(CARGO).stackSize);
        for (ItemStack stack : inventory.mainInventory) {
            assertSame(filler, stack.getItem());
            assertEquals(64, stack.stackSize);
        }
    }

    @Property
    void aSingleServingNeedsALegalReturnForItsBowl(@ForAll boolean fromHand, @ForAll boolean freeCargo) {
        var bond = new LatteLedger("meal").adopt(UUID.randomUUID());
        var owner = allocate(EntityPlayerMP.class);
        owner.inventory = new InventoryPlayer(owner);
        var session = new LatteSession(owner, bond);
        var book = allocate(LatteContainer.class);
        set(book, "session", session);
        set(book, "viewer", owner);
        set(book, "pack", bond.pack);
        owner.openContainer = book;
        Item filler = new Item(), bowl = new Item();
        for (int i = 0; i < owner.inventory.mainInventory.length; i++)
            owner.inventory.mainInventory[i] = new ItemStack(filler, 64);
        for (int i = 0; i < bond.pack.capacity(); i++) bond.pack.set(CARGO + i, new ItemStack(filler, 64));
        if (freeCargo) bond.pack.set(CARGO + 1, null);
        int slot = fromHand ? OFFHAND : CARGO;
        var soup = new ItemFood(4, false).setContainerItem(bowl);
        bond.pack.set(slot, new ItemStack(soup));
        ItemStack held = bond.pack.extract(slot, 1, false);
        owner.inventory.setItemStack(held);
        set(book, "lifted", Lifted.take(slot, held, 1, held));
        ItemStack meal = LatteHunger.takeCursor(owner.inventory, false);
        boolean refused = fromHand && !freeCargo;
        assertEquals(refused, meal == null);
        assertTrue(LatteContainer.holdingFromPack(session));
        Item expected = refused ? soup : bowl;
        assertSame(
            expected,
            owner.inventory.getItemStack()
                .getItem());
        LattePack saved = LatteContainer.forSave(session);
        assertNotSame(bond.pack, saved);
        assertSame(
            expected,
            saved.getStackInSlot(fromHand && freeCargo ? CARGO + 1 : slot)
                .getItem());
        assertNull(bond.pack.getStackInSlot(slot));
        if (fromHand && freeCargo) assertNull(saved.getStackInSlot(OFFHAND));
    }

    @Property(tries = 64)
    void swappingRequiresEnoughSpaceForTheWholeDisplacedStack(@ForAll @IntRange(min = 1, max = 64) int amount,
        @ForAll @IntRange(min = 1, max = 64) int occupied) {
        LattePack pack = new LattePack(null);
        Item stored = new Item(), filler = new Item();
        for (int i = 0; i < pack.capacity(); i++) pack.set(CARGO + i, new ItemStack(filler, 64));
        ItemStack first = new ItemStack(stored, amount), second = new ItemStack(stored, occupied);
        pack.set(CARGO, first);
        pack.set(CARGO + 1, second);
        int revision = pack.revision();
        assertEquals(amount + occupied <= 64, pack.canSwap(CARGO, new ItemStack(filler)));
        assertTrue(pack.canSwap(CARGO, first.copy()));
        assertEquals(revision, pack.revision());
        assertEquals(amount, first.stackSize);
        assertEquals(occupied, second.stackSize);
        second.setStackDisplayName("Reserved");
        assertFalse(pack.canSwap(CARGO, new ItemStack(filler)));
    }

    @Test
    void aLegacyCargoLiftCanOnlyReturnToItsOwnSlot() {
        LattePack pack = new LattePack(null);
        ItemStack legacy = new ItemStack(new Item());
        legacy.setTagInfo("Contents", new ItemStack(new Item()).writeToNBT(new NBTTagCompound()));
        assertFalse(pack.accepts(CARGO, legacy));
        pack.set(CARGO, legacy);
        ItemStack held = pack.extract(CARGO, 1, false);
        Lifted lift = Lifted.take(CARGO, legacy, 1, held);
        assertNotSame(pack, pack.includingCursor(CARGO, held));
        assertNull(pack.getStackInSlot(CARGO));
        assertNull(lift.restore(pack, held, held));
        assertTrue(ItemStack.areItemStacksEqual(legacy, pack.getStackInSlot(CARGO)));
        assertFalse(pack.canSwap(CARGO, new ItemStack(new Item())));
        assertNull(pack.getStackInSlot(CARGO + 1));
    }

    @Test
    void handbookUsesExactlyTheVisiblePlayerSlotsEvenWhenBackhandIsActive() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        InventoryPlayer inv = owner.inventory = new InventoryPlayer(owner);
        inv.mainInventory = new ItemStack[37];
        inv.currentItem = 36;
        owner.openContainer = allocate(LatteContainer.class);
        Item meal = new ItemFood(4, false);
        inv.mainInventory[36] = new ItemStack(meal, 9);
        inv.mainInventory[35] = new ItemStack(meal, 3);
        assertNull(LatteMeal.takeFrom(owner, 36));
        var dishes = LatteMeal.choices(owner, false);
        assertEquals(1, dishes.size());
        assertEquals(3, dishes.get(0).count);
        assertEquals(35, dishes.get(0).serving.find(owner));
        inv.mainInventory[36] = new ItemStack(new LatteSupply(LatteSupply.Kind.TREAT));
        assertEquals(-1, LatteSupply.find(owner, LatteSupply.Kind.TREAT));
        inv.mainInventory[35] = inv.mainInventory[36].copy();
        assertEquals(35, LatteSupply.find(owner, LatteSupply.Kind.TREAT));

        Item filler = new Item();
        for (int i = 0; i < 36; i++) inv.mainInventory[i] = new ItemStack(filler, 64);
        Item bowl = new Item();
        Item soup = new ItemFood(4, false).setContainerItem(bowl);
        for (int amount : new int[] { 0, 1 }) {
            ItemStack remainder = amount == 0 ? null : new ItemStack(bowl);
            inv.mainInventory[36] = remainder;
            ItemStack held = new ItemStack(soup, 2);
            inv.setItemStack(held);
            assertNull(LatteHunger.takeCursor(inv, false));
            assertSame(remainder, inv.mainInventory[36]);
            if (remainder != null) assertEquals(1, remainder.stackSize);
            assertSame(held, inv.getItemStack());
            assertEquals(2, held.stackSize);
        }

        inv.setItemStack(null);
        inv.mainInventory[36] = new ItemStack(soup);
        owner.capabilities = new net.minecraft.entity.player.PlayerCapabilities();
        assertTrue(LatteHunger.takeServing(owner, 36));
        assertSame(bowl, inv.mainInventory[36].getItem());
    }

    @Test
    void aDropAndAnOffhandBowlWaitForTheRealPackCursorButNotTheOpenHandbook() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        owner.inventory = new InventoryPlayer(owner);
        DataWatcher watcher = new DataWatcher(owner);
        watcher.addObject(6, 20F);
        set(owner, "dataWatcher", watcher);
        LatteSession session = new LatteSession(owner, new LatteLedger("book").adopt(UUID.randomUUID()));
        session.body = allocate(LatteActor.class);
        session.bond.pickup = true;
        LatteContainer book = allocate(LatteContainer.class);
        set(book, "session", session);
        owner.openContainer = book;
        assertTrue(session.canManage());
        assertFalse(LatteContainer.holdingFromPack(session));

        LattePack pack = session.bond.pack;
        for (int i = CARGO; i < CARGO + pack.capacity(); i++) pack.set(i, new ItemStack(new Item(), 64));
        Item bowl = new Item();
        Item soup = new ItemFood(6, false).setContainerItem(bowl);
        pack.set(OFFHAND, new ItemStack(soup));
        LatteHunger hunger = session.bond.hunger;
        NBTTagCompound seed = new NBTTagCompound();
        seed.setInteger("Hunger", LatteHunger.AUTO);
        hunger.read(seed);
        ItemStack cursor = pack.extract(CARGO, 64, false);
        Lifted lifted = Lifted.take(CARGO, cursor, 64, cursor);
        set(book, "lifted", lifted);
        owner.inventory.setItemStack(cursor.copy());
        assertFalse(LatteContainer.holdingFromPack(session));
        owner.inventory.setItemStack(cursor);
        assertTrue(LatteContainer.holdingFromPack(session));
        owner.openContainer = null;
        assertFalse(LatteContainer.holdingFromPack(session));
        owner.openContainer = book;

        assertEquals(1, pack.deposit(new ItemStack(new Item()), true));
        LattePickup.tick(session);
        assertEquals(0, pack.nextPickup);
        hunger.tick(session, 100, true);
        assertSame(
            soup,
            pack.getStackInSlot(OFFHAND)
                .getItem());
        assertNull(pack.getStackInSlot(CARGO));
        hunger.write(seed);
        assertTrue(seed.getInteger("HungerProgress") > 0);

        // Put the stack away without closing the window. The blocked search must not have started a cooldown.
        owner.inventory.mainInventory[0] = cursor;
        owner.inventory.setItemStack(null);
        assertFalse(LatteContainer.holdingFromPack(session));
        assertSame(
            soup,
            hunger.automaticMeal(pack, 101, true)
                .getItem());
        assertSame(
            bowl,
            pack.getStackInSlot(CARGO)
                .getItem());
        assertNull(pack.getStackInSlot(OFFHAND));
        assertEquals(64, cursor.stackSize);
    }

    @Test
    void theOriginalSlotReceivesOnlyWhatDidNotFitInPlayerInventory() {
        LattePack pack = new LattePack(null);
        ItemStack source = new ItemStack(new Item(), 20);
        ItemStack cursor = source.splitStack(10);
        pack.set(CARGO, source);
        Lifted lifted = Lifted.take(CARGO, source, 20, cursor);
        ItemStack rest = cursor.copy();
        rest.stackSize = 3;
        assertNull(lifted.restore(pack, cursor, rest));
        assertEquals(13, pack.getStackInSlot(CARGO).stackSize);
        assertNull(pack.getStackInSlot(CARGO + 1));
    }

    @Test
    void aReplacementStackTagChangeExtraUnitsOrEmptySourceNeverEarnsAReturn() {
        ItemStack item = new ItemStack(new Item(), 8, 2);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("order", 12);
        item.setTagCompound(tag);
        assertNull(Lifted.take(CARGO, null, 8, item));
        assertNull(Lifted.take(CARGO, item.copy(), 8, item));
        assertNull(Lifted.take(-1, item, 8, item));
        Lifted lifted = Lifted.take(CARGO, item, 8, item);
        assertNotNull(lifted);
        ItemStack copy = item.copy();
        assertFalse(lifted.matches(copy));
        assertNull(lifted.remainder(copy, false));
        assertNull(lifted.remainder(copy, true));
        copy.stackSize--;
        assertNull(lifted.remainder(copy, false));
        assertNull(lifted.served(item.copy(), copy));
        assertNull(lifted.served(item, new ItemStack(new Item(), 7)));
        copy.getTagCompound()
            .setLong("order", 13);
        assertNull(lifted.served(item, copy));
        LattePack pack = new LattePack(null);
        assertSame(copy, lifted.restore(pack, item, copy));
        assertNull(pack.getStackInSlot(CARGO));
        item.stackSize++;
        assertNull(lifted.remainder(item, false));
        item.stackSize = 6;
        item.setItemDamage(3);
        assertNull(lifted.remainder(item, false));
        item.setItemDamage(2);
        tag.setLong("order", 14);
        assertNull(lifted.remainder(item, false));
        assertFalse(lifted.matches(item));
        assertNull(lifted.remainder(null, false));
    }
}

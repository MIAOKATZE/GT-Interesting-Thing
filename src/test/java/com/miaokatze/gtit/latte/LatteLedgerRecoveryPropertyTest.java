// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.MapStorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

class LatteLedgerRecoveryPropertyTest {

    private static final String NAME = "gtit_latte";
    private static final UUID OWNER = new UUID(489, 142);

    private static MapStorage storage(Path directory) {
        ISaveHandler handler = (ISaveHandler) Proxy.newProxyInstance(
            ISaveHandler.class.getClassLoader(),
            new Class<?>[] { ISaveHandler.class },
            (proxy, method, args) -> {
                if (!method.getName()
                    .equals("getMapFileFromName")) throw new UnsupportedOperationException();
                return directory.resolve(args[0] + ".dat")
                    .toFile();
            });
        return new MapStorage(handler);
    }

    @Test
    void onlyProvenNewFilesStartEmptyAndMapStorageCanReopenThem(@TempDir Path directory) {
        Path file = directory.resolve(NAME + ".dat");
        assertFalse(
            LatteLedger.fresh(null)
                .available());
        assertFalse(new LatteLedger(NAME).available());
        MapStorage first = storage(directory);
        assertNull(first.loadData(LatteLedger.class, NAME));
        LatteLedger data = LatteLedger.fresh(file.toFile());
        first.setData(NAME, data);
        Bond b = data.adopt(OWNER);
        assertTrue(b.growth.start(10, -12));
        assertTrue(b.growth.hit(42));
        first.saveAllData();
        assertTrue(Files.isRegularFile(file));
        assertFalse(
            LatteLedger.fresh(file.toFile())
                .available());
        LatteLedger reopened = (LatteLedger) storage(directory).loadData(LatteLedger.class, NAME);
        assertTrue(reopened.available());
        assertNull(reopened.adopt(OWNER));
        Bond restored = reopened.find(OWNER);
        assertEquals(Trial.DUET, restored.growth.trial);
        assertEquals(LatteGrowth.TABBY_HP - 42, restored.growth.health);
        NBTTagCompound legacy = restored.write();
        legacy.setBoolean("OwnerParticipated", true);
        restored.read(legacy);
        assertTrue(restored.growth.withdraw());
        assertEquals(Trial.NONE, restored.growth.trial);
        assertFalse(
            restored.write()
                .hasKey("OwnerParticipated"));
        assertTrue(restored.growth.start(10, -12));
        assertEquals(LatteGrowth.TABBY_HP, restored.growth.health);
    }

    @Test
    void upgradingOlderLedgersWritesAVersionThatCannotBeMistakenForTheOldSlotLayout() {
        NBTTagCompound legacy = new LatteLedger("test").adopt(OWNER)
            .write();
        legacy.setString("Gear0", "reserved charm");
        legacy.setString("Pack35", "reserved cargo");
        NBTTagList entries = new NBTTagList();
        entries.appendTag(legacy);
        for (int previous = -1; previous <= 2; previous++) {
            NBTTagCompound old = new NBTTagCompound();
            old.setTag("Companions", entries);
            if (previous >= 0) old.setInteger("Schema", previous);
            LatteLedger upgraded = new LatteLedger(NAME);
            upgraded.readFromNBT(old);
            Bond bond = upgraded.find(OWNER);
            assertNotNull(bond);
            assertTrue(bond.pack.locked(0));
            assertTrue(bond.pack.locked(35));
            assertEquals(36, bond.pack.emptyCharmSlot());
            NBTTagCompound current = new NBTTagCompound();
            upgraded.writeToNBT(current);
            assertEquals(3, current.getInteger("Schema"));
            assertEquals(entries, current.getTag("Companions"));
        }
    }

    @Test
    void unsupportedFileCachedByMapStorageCannotBeRepopulatedOrOverwritten(@TempDir Path directory) throws Exception {
        Path file = directory.resolve(NAME + ".dat");
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound future = new NBTTagCompound();
        future.setInteger("Schema", 4);
        future.setTag("Companions", new NBTTagList());
        root.setTag("data", future);
        try (OutputStream out = Files.newOutputStream(file)) {
            CompressedStreamTools.writeCompressed(root, out);
        }
        byte[] original = Files.readAllBytes(file);
        MapStorage map = storage(directory);
        LatteLedger data = (LatteLedger) map.loadData(LatteLedger.class, NAME);
        assertSame(data, map.loadData(LatteLedger.class, NAME));
        assertFalse(data.available());
        assertNull(data.adopt(OWNER));
        data.markDirty();
        assertFalse(data.isDirty());
        assertThrows(IllegalStateException.class, () -> data.writeToNBT(new NBTTagCompound()));
        map.saveAllData();
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void failedReloadNeverPublishesAPrefixOrDiscardsPreviousOwners() {
        LatteLedger data = new LatteLedger("memories");
        Bond original = data.adopt(OWNER);
        UUID other = new UUID(467, 112);
        NBTTagCompound next = new LatteLedger("test").adopt(other)
            .write();
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("Schema", 1);
        assertThrows(IllegalStateException.class, () -> data.readFromNBT(root));
        NBTTagList list = new NBTTagList();
        root.setTag("Companions", list);
        list.appendTag(next);
        list.appendTag(next.copy());
        assertThrows(IllegalStateException.class, () -> data.readFromNBT(root));
        list.getCompoundTagAt(1)
            .removeTag("Most");
        assertThrows(IllegalStateException.class, () -> data.readFromNBT(root));
        assertSame(original, data.find(OWNER));
        assertNull(data.find(other));
        list.removeTag(1);
        data.readFromNBT(root);
        assertNotNull(data.find(other));
    }

    @Test
    void oldGearAndNewLoadoutKeepTheirOwnKeysAndReserveMissingItemsAcrossReloads() {
        Bond owner = new LatteLedger("test").adopt(OWNER);
        LattePack pack = owner.pack;
        assertEquals(0, pack.emptyCharmSlot());
        assertNull(pack.insert(0, new ItemStack(new LatteCharm(LatteCharm.Kind.BELL)), false));
        assertEquals(36, pack.emptyCharmSlot());
        ItemStack star = new ItemStack(new LatteCharm(LatteCharm.Kind.STAR)).setStackDisplayName("twilight");
        assertNull(pack.insert(42, star, false));
        assertNull(pack.insert(43, new ItemStack(new LatteShield()), false));
        NBTTagCompound saved = owner.write();
        assertTrue(saved.hasKey("Gear0", 10));
        assertFalse(saved.hasKey("Pack0"));
        assertFalse(saved.hasKey("Gear42"));
        assertEquals(
            1,
            saved.getCompoundTag("Pack43")
                .getByte("Count"));
        assertEquals(
            "twilight",
            saved.getCompoundTag("Pack42")
                .getCompoundTag("tag")
                .getCompoundTag("display")
                .getString("Name"));
        // Use absent names instead of registering synthetic items in the global Forge registry.
        for (String key : new String[] { "Gear0", "Pack42", "Pack43" }) {
            saved.getCompoundTag(key)
                .setString("gtitItem", "absent:fixture");
        }
        for (int i = 36; i < 41; i++) saved.setString("Pack" + i, "reserved");
        Bond restored = new LatteLedger("test").adopt(OWNER);
        restored.read(saved);
        assertEquals(saved, restored.write());
        assertFalse(restored.charm(LatteCharm.Kind.STAR));
        assertEquals(41, restored.pack.emptyCharmSlot());
        assertTrue(restored.pack.canTake(LattePack.BAG));
        assertNull(restored.pack.insert(41, star, false));
        assertEquals(-1, restored.pack.emptyCharmSlot());
        assertTrue(restored.charm(LatteCharm.Kind.STAR));
        assertSame(star, restored.pack.extract(41, 1, false));
        assertEquals(saved, restored.write());
        NBTTagCompound legacy = (NBTTagCompound) saved.copy();
        for (int i = 36; i <= 43; i++) legacy.removeTag("Pack" + i);
        restored.read(legacy);
        assertEquals(36, restored.pack.emptyCharmSlot());
        assertEquals(legacy, restored.write());
    }

    @Test
    void unresolvedEquipmentAndCargoAreRetainedWithoutBlockingOtherSlots() {
        Bond b = new LatteLedger("test").adopt(OWNER);
        NBTTagCompound saved = b.write();
        NBTTagCompound absent = new NBTTagCompound();
        absent.setShort("id", (short) 1);
        absent.setByte("Count", (byte) 12);
        absent.setShort("Damage", (short) 71);
        absent.setString("gtitItem", "absent:missing_item");
        saved.setTag("Gear4", absent.copy());
        saved.setTag("Pack9", absent.copy());
        saved.setString("Pack35", "invalid");
        NBTTagCompound old = (NBTTagCompound) absent.copy();
        old.removeTag("gtitItem");
        old.setShort("id", (short) -1);
        saved.setTag("Pack6", old);
        b.read(saved);
        saved.getCompoundTag("Pack9")
            .removeTag("Count");
        ItemStack stack = new ItemStack(new Item(), 7);
        for (int index : new int[] { LattePack.HEAD, LattePack.RANGED, LattePack.CARGO, LattePack.CARGO_END - 1 }) {
            assertTrue(b.pack.locked(index));
            assertEquals(0, b.pack.limit(index));
            assertFalse(b.pack.canTake(index));
            assertFalse(b.pack.accepts(index, stack));
            assertSame(stack, b.pack.insert(index, stack, false));
            b.pack.set(index, stack);
            assertNull(b.pack.getStackInSlot(index));
        }
        assertFalse(b.pack.fits(null));
        assertFalse(b.pack.canTake(LattePack.BAG));
        assertEquals(7, b.pack.deposit(stack, true));
        assertEquals(7, b.pack.deposit(stack, false));
        assertNull(b.pack.getStackInSlot(LattePack.CARGO));
        assertEquals(7, b.pack.getStackInSlot(LattePack.CARGO + 1).stackSize);
        b.write()
            .getCompoundTag("Gear4")
            .removeTag("gtitItem");
        NBTTagCompound rewritten = b.write();
        assertEquals(absent, rewritten.getTag("Gear4"));
        assertEquals(absent, rewritten.getTag("Pack9"));
        assertEquals(old, rewritten.getTag("Pack6"));
        assertEquals("invalid", rewritten.getString("Pack35"));
        b.read(new NBTTagCompound());
        assertFalse(b.pack.locked(LattePack.CARGO));
        assertFalse(b.pack.locked(LattePack.HEAD));
        assertTrue(b.pack.fits(null));
    }
}

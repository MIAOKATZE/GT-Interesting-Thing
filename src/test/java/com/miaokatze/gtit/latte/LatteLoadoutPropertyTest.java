// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;
import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteWeapons.Kind;
import com.miaokatze.gtit.latte.LatteWeapons.Shot;

class LatteLoadoutPropertyTest {

    private static LattePack pack(int rows) {
        LattePack pack = new LattePack(null);
        if (rows > 1)
            pack.set(BAG, new ItemStack(new LatteSupply(rows == 2 ? LatteSupply.Kind.PACK : LatteSupply.Kind.FRAME)));
        return pack;
    }

    @Property(tries = 100)
    void magazineReceiptsOnlyCoverPaidRoundsAndNeverMutateWhileSelecting(
        @ForAll @IntRange(min = 0, max = 12) int rounds, @ForAll @IntRange(min = 0, max = 12) int paid,
        @ForAll @IntRange(min = 0, max = 12) int receipted) {
        ItemStack gun = new ItemStack(new Item());
        NBTTagCompound root = new NBTTagCompound(), state = new NBTTagCompound();
        gun.setTagCompound(root);
        root.setTag("gtsr.weapon", state);
        state.setInteger("magazine", rounds);
        state.setInteger("paidMagazine", paid);
        NBTTagList receipts = new NBTTagList();
        for (int i = 0; i < receipted; i++) {
            NBTTagCompound source = new NBTTagCompound();
            source.setInteger("paid", 1);
            source.setString("id", "belt" + i);
            receipts.appendTag(source);
        }
        state.setTag("magazinePayments", receipts);
        ItemStack before = gun.copy();
        assertEquals(paid <= rounds && paid == receipted ? rounds : -1, LatteGuns.magazine(Kind.QLZ, gun));
        assertTrue(ItemStack.areItemStacksEqual(before, gun));
    }

    @Test
    void unrelatedOrBrokenReceiptsCannotBeReplacedByTakingAnotherRoundFromTheBag() {
        ItemStack gun = new ItemStack(new Item());
        assertEquals(0, LatteGuns.magazine(Kind.NODE, gun));
        assertFalse(gun.hasTagCompound());
        NBTTagCompound root = new NBTTagCompound(), state = new NBTTagCompound(), source = new NBTTagCompound();
        gun.setTagCompound(root);
        root.setString("gtsr.weapon", "invalid");
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        root.setTag("gtsr.weapon", state);
        state.setInteger("magazine", 1);
        assertEquals(1, LatteGuns.magazine(Kind.NODE, gun));
        state.setInteger("paidMagazine", 1);
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        NBTTagList list = new NBTTagList();
        source.setInteger("paid", 1);
        list.appendTag(source);
        state.setTag("magazinePayments", list);
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        source.setString("id", "");
        assertEquals(1, LatteGuns.magazine(Kind.NODE, gun));
        source.setString("tag", "invalid");
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        source.setTag("tag", new NBTTagCompound());
        assertEquals(1, LatteGuns.magazine(Kind.NODE, gun));
        state.setInteger("magazine", 0);
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        state.setInteger("paidMagazine", 0);
        assertEquals(-1, LatteGuns.magazine(Kind.NODE, gun));
        assertEquals(0, LatteGuns.magazine(Kind.T20, gun));
    }

    @Property(tries = 120)
    void onlyActiveCargoIsSearchedAndAnEquippedWeaponAlwaysWins(@ForAll @IntRange(min = 1, max = 3) int rows,
        @ForAll @IntRange(min = CARGO, max = SIZE - 1) int slot) {
        LattePack pack = pack(rows);
        ItemStack wrong = new ItemStack(new Item());
        ItemStack right = new ItemStack(new Item());
        pack.set(slot, right);
        int end = CARGO + 9 * rows;
        assertEquals(end, LatteLoadout.end(pack));
        assertEquals(slot < end, LatteLoadout.accessible(pack, slot));
        for (int primary : new int[] { MELEE, RANGED, AMMO }) {
            int found = LatteLoadout.find(pack, primary, stack -> stack == right);
            if (slot < end) assertEquals(slot, found);
            else assertTrue(found < 0);
            pack.set(primary, wrong);
            found = LatteLoadout.find(pack, primary, stack -> stack == right);
            if (primary == AMMO && slot < end) assertEquals(slot, found);
            else assertTrue(found < 0);
            pack.set(primary, right.copy());
            assertEquals(primary, LatteLoadout.find(pack, primary, stack -> stack.getItem() == right.getItem()));
            pack.set(primary, null);
        }
    }

    @Test
    void aRoundIsNeverReadFromAnArmorBagCharmOrShieldSlot() {
        LattePack pack = pack(3);
        for (int i = 0; i < SIZE; i++) {
            if (i == MELEE || i == RANGED || i == AMMO || i >= CARGO && i < CARGO_END) continue;
            assertFalse(LatteLoadout.accessible(pack, i));
        }
        assertFalse(LatteLoadout.accessible(pack, -1));
        assertFalse(LatteLoadout.accessible(pack, SIZE));
    }

    @Test
    void swappingShrinkingOrChangingTheLiveStackInvalidatesTheStagedDraw() {
        LattePack pack = pack(3);
        int barrel = CARGO + 8, belt = CARGO_END - 1;
        ItemStack gun = new ItemStack(new Item());
        ItemStack rounds = new ItemStack(new Item(), 12);
        gun.setTagCompound(new NBTTagCompound());
        pack.set(barrel, gun);
        pack.set(belt, rounds);
        LatteLoadout selected = new LatteLoadout(pack, barrel, belt, Kind.QLZ);
        Shot shot = new Shot(selected);
        shot.ammo.stackSize--;
        shot.weapon.getTagCompound()
            .setInteger("magazine", 1);
        assertTrue(shot.unchanged(pack));
        assertTrue(shot.matches(selected));
        assertEquals(12, rounds.stackSize);
        assertFalse(
            gun.getTagCompound()
                .hasKey("magazine"));
        pack.set(belt, rounds.copy());
        assertFalse(shot.unchanged(pack));
        assertFalse(shot.matches(new LatteLoadout(pack, barrel, belt, Kind.QLZ)));
        pack.set(belt, rounds);
        rounds.stackSize--;
        assertFalse(shot.unchanged(pack));
        rounds.stackSize++;
        gun.getTagCompound()
            .setBoolean("reload", true);
        assertFalse(shot.matches(selected));
        gun.getTagCompound()
            .removeTag("reload");
        assertTrue(shot.unchanged(pack));
        pack.set(BAG, null);
        assertFalse(shot.unchanged(pack));
        assertEquals(12, rounds.stackSize);
    }

    @Test
    void throwingWeaponsStageOneStackAndPreloadedWeaponsIgnoreUnrelatedSupplies() {
        LattePack pack = pack(1);
        ItemStack knife = new ItemStack(new Item());
        pack.set(CARGO, knife);
        Shot thrown = new Shot(new LatteLoadout(pack, CARGO, CARGO, Kind.KNIFE));
        assertSame(thrown.weapon, thrown.ammo);
        assertNotSame(knife, thrown.weapon);
        assertTrue(thrown.unchanged(pack));
        Shot loaded = new Shot(new LatteLoadout(pack, CARGO, LatteLoadout.INTERNAL, Kind.CROSS));
        pack.set(AMMO, new ItemStack(new Item()));
        assertNull(loaded.ammo);
        assertTrue(loaded.unchanged(pack));
        pack.set(CARGO, knife.copy());
        assertFalse(thrown.unchanged(pack));
        assertFalse(loaded.unchanged(pack));
    }
}

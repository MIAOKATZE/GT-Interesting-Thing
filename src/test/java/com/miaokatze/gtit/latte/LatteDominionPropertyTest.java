// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteWeapons.Kind;
import com.miaokatze.gtit.latte.LatteWeapons.ReserveFeed;
import com.miaokatze.gtit.latte.LatteWeapons.Shot;
import com.miaokatze.miaokatzecore.api.firearm.FireMode;
import com.miaokatze.miaokatzecore.api.firearm.Magazine.Bolt;

class LatteDominionPropertyTest {

    private static ItemStack gun(int rounds, boolean chamber) {
        ItemStack weapon = new ItemStack(new Item());
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("magazine", rounds);
        data.setBoolean("chamber", chamber);
        weapon.setTagInfo("gttaczCombat", data);
        weapon.getTagCompound()
            .setString("GunId", "miaokatze:mz_conv_mp5a3");
        return weapon;
    }

    private static NBTTagCompound state(ItemStack gun) {
        return gun.getTagCompound()
            .getCompoundTag("gttaczCombat");
    }

    @Test
    void onlyTheRegisteredGunFamilyIsEligibleAndCalibersAreNeverGloballyInterchangeable() {
        assertEquals(Kind.GTMD, LatteWeapons.identify("gtmd:modern_kinetic_gun"));
        assertEquals(Kind.GTMD_AMMO, LatteWeapons.identify("gtmd:ammo"));
        assertEquals(Kind.NONE, LatteWeapons.identify("gttacz:modern_kinetic_gun"));
        assertEquals(LattePack.RANGED, Kind.GTMD.slot());
        assertEquals(LattePack.AMMO, Kind.GTMD_AMMO.slot());
        assertFalse(Kind.GTMD.permitted(Form.KITTEN));
        assertFalse(Kind.GTMD.pairs(Kind.GTMD_AMMO));
        assertFalse(Kind.GTMD.pairs(Kind.LIGHT));
    }

    @Property(tries = 100)
    void aReloadAndFirstShotAccountForEveryPaidRound(@ForAll @IntRange(min = 1, max = 200) int capacity,
        @ForAll @IntRange(min = 1, max = 64) int supplied, @ForAll boolean closed, @ForAll boolean reserve) {
        ItemStack live = gun(0, false), rounds = new ItemStack(new Item(), supplied);
        Bolt bolt = closed ? Bolt.CLOSED : Bolt.OPEN;
        Shot shot = new Shot(live, rounds);
        assertTrue(LatteDominion.debit(shot, reserve, capacity, 46, bolt, FireMode.AUTO));
        assertEquals(0, state(live).getInteger("magazine"));
        assertEquals(supplied, rounds.stackSize);
        if (reserve) {
            assertTrue(ItemStack.areItemStacksEqual(live, shot.weapon));
            assertTrue(ItemStack.areItemStacksEqual(rounds, shot.ammo));
            assertEquals(capacity, shot.feedCapacity);
            assertEquals(46, shot.feedReload);
        } else {
            int remaining = Math.min(capacity, supplied) - 1;
            NBTTagCompound state = state(shot.weapon);
            assertEquals(supplied - remaining - 1, shot.ammo.stackSize);
            assertEquals(closed && remaining > 0, state.getBoolean("chamber"));
            assertEquals(
                remaining,
                LatteDominion.magazine(state, capacity, bolt)
                    .total());
            assertEquals("AUTO", state.getString("mode"));
        }
    }

    @Test
    void theCharmCannotCreateAChamberOrConvertAnExistingMagazine() {
        ItemStack loaded = gun(30, true);
        for (boolean reserve : new boolean[] { true, false }) {
            Shot staged = new Shot(loaded, null);
            assertTrue(LatteDominion.debit(staged, reserve, 30, 46, Bolt.CLOSED, FireMode.SEMI));
            assertEquals(reserve ? 30 : 29, state(staged.weapon).getInteger("magazine"));
            assertTrue(state(staged.weapon).getBoolean("chamber"));
            assertFalse(
                LatteDominion.debit(new Shot(gun(0, false), null), reserve, 30, 46, Bolt.CLOSED, FireMode.AUTO));
            assertFalse(
                LatteDominion
                    .debit(new Shot(loaded, new ItemStack(new Item())), reserve, 30, 46, Bolt.CLOSED, FireMode.AUTO));
        }
        assertNull(LatteDominion.magazine(state(loaded), 30, Bolt.OPEN));
        assertNull(LatteDominion.magazine(state(loaded), 29, Bolt.CLOSED));
        state(loaded).setInteger("magazineCarryover", 1);
        assertNull(LatteDominion.magazine(state(loaded), 30, Bolt.CLOSED));
        state(loaded).removeTag("magazineCarryover");
        state(loaded).setString("magazine", "30");
        assertNull(LatteDominion.magazine(state(loaded), 30, Bolt.CLOSED));
    }

    @Test
    void aWaivedFeedStillReloadsAndCannotMoveToAnotherGunOrRoundInTheSameStack() {
        ItemStack weapon = gun(0, false), rounds = new ItemStack(new Item());
        rounds.setTagCompound(new NBTTagCompound());
        ReserveFeed feed = new ReserveFeed();
        assertEquals(2, feed.afterShot(weapon, rounds, 2, 46, 2));
        assertTrue(feed.same(weapon, rounds));
        assertEquals(46, feed.afterShot(weapon, rounds, 2, 46, 2));
        state(weapon).setString("mode", "SEMI");
        assertFalse(feed.same(weapon, rounds));
        assertEquals(2, feed.afterShot(weapon, rounds, 2, 46, 2));
        rounds.getTagCompound()
            .setString("AmmoId", "miaokatze:mz_round_nine");
        assertFalse(feed.same(weapon, rounds));
    }
}

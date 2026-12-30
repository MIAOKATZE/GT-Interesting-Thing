// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
        shot.reserve = reserve;
        var magazine = new com.miaokatze.miaokatzecore.api.firearm.Magazine(capacity, 0, false);
        int available = LatteGunCycle.take(shot, capacity);
        assertEquals(available, magazine.load(available));
        assertTrue(magazine.fire(bolt));
        assertEquals(0, state(live).getInteger("magazine"));
        assertEquals(supplied, rounds.stackSize);
        if (reserve) {
            assertEquals(capacity - 1, magazine.total());
            assertTrue(ItemStack.areItemStacksEqual(live, shot.weapon));
            assertTrue(ItemStack.areItemStacksEqual(rounds, shot.ammo));
        } else {
            int remaining = Math.min(capacity, supplied) - 1;
            assertEquals(supplied - remaining - 1, shot.ammo.stackSize);
            assertEquals(closed && remaining > 0, magazine.chamber());
            assertEquals(remaining, magazine.total());
        }
    }

    @Test
    void aWaiverStillRequiresARealSupplyAndDoesNotConvertTheChamber() {
        for (boolean reserve : new boolean[] { true, false }) {
            Shot staged = new Shot(gun(30, true), null);
            staged.reserve = reserve;
            assertEquals(0, LatteGunCycle.take(staged, 30));
            assertEquals(30, state(staged.weapon).getInteger("magazine"));
            assertTrue(state(staged.weapon).getBoolean("chamber"));
            Shot empty = new Shot(gun(0, false), new ItemStack(new Item(), 0));
            empty.reserve = reserve;
            assertEquals(0, LatteGunCycle.take(empty, 30));
        }
        NBTTagCompound n = state(gun(30, true));
        n.setString("magazine", "30");
        assertFalse(LatteDominion.valid(n));
    }

    @Property(tries = 64)
    void ammoWaiverKeepsPhysicalFeedButNeverUndoesActionState(@ForAll @IntRange(min = 0, max = 30) int paid,
        @ForAll boolean chamber, @ForAll boolean preserve) {
        ItemStack live = gun(paid, chamber);
        state(live).setString("mode", "BURST");
        state(live).setInteger("magazineCarryover", 1);
        state(live).setBoolean("retainedChamber", chamber);
        live.getTagCompound()
            .setString("gtmdRound", "paid");
        Shot shot = new Shot(live, null);
        shot.preserve = preserve;
        shot.reserve = !preserve;
        assertEquals(preserve, LatteGunCycle.waive(shot, "gttacz.flux.electric"));
        assertEquals(!preserve, LatteGunCycle.waive(shot, "gttacz.flux.singularity"));
        shot.weapon.getTagCompound()
            .setInteger("gttaczLoomBolts", 6);
        shot.weapon.getTagCompound()
            .setString("gtmdRound", "virtual");
        state(shot.weapon).setInteger("magazine", 30);
        state(shot.weapon).setBoolean("chamber", !chamber);
        state(shot.weapon).removeTag("magazineCarryover");
        state(shot.weapon).setBoolean("retainedChamber", !chamber);
        state(shot.weapon).setDouble("heat", 9);
        state(shot.weapon).setInteger("manualCycleTicks", 11);
        LatteGunCycle.restorePaid(shot.weapon.getTagCompound(), live.getTagCompound());
        assertEquals(
            "paid",
            shot.weapon.getTagCompound()
                .getString("gtmdRound"));
        assertFalse(
            shot.weapon.getTagCompound()
                .hasKey("gttaczLoomBolts"));
        assertEquals(paid, state(shot.weapon).getInteger("magazine"));
        assertEquals(chamber, state(shot.weapon).getBoolean("chamber"));
        assertEquals(1, state(shot.weapon).getInteger("magazineCarryover"));
        assertEquals(chamber, state(shot.weapon).getBoolean("retainedChamber"));
        assertEquals("BURST", state(shot.weapon).getString("mode"));
        assertEquals(9, state(shot.weapon).getDouble("heat"));
        assertEquals(11, state(shot.weapon).getInteger("manualCycleTicks"));
    }

    @Test
    void onlyAnUnsetSelectorCanUseThePackDefault() {
        for (FireMode chosen : FireMode.values()) {
            for (FireMode fallback : FireMode.values()) {
                java.util.List<FireMode> available = java.util.Arrays.asList(chosen, fallback);
                assertSame(chosen, LatteDominion.selector(chosen.name(), available, fallback));
                assertSame(
                    chosen,
                    LatteDominion.selector(
                        chosen.name()
                            .toLowerCase(java.util.Locale.ROOT),
                        available,
                        fallback));
                assertSame(fallback, LatteDominion.selector("", available, fallback));
                assertNull(LatteDominion.selector("unsupported", available, fallback));
                if (chosen != fallback) assertNull(
                    LatteDominion.selector(chosen.name(), java.util.Collections.singletonList(fallback), fallback));
            }
        }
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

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
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteWeapons.Kind;

class LatteGunsModePropertyTest {

    @Test
    void containmentOnlyKeepsAnAreaSlotForTheStationaryMode() {
        ItemStack gun = new ItemStack(new Item());
        assertTrue(LatteGuns.persistent(Kind.CONTAINMENT, gun));
        assertFalse(gun.hasTagCompound());
        NBTTagCompound state = new NBTTagCompound();
        gun.setTagInfo("gtsr.weapon", state);
        assertEquals(-1, LatteGuns.selected(state));
        for (int mode = 0; mode < 2; mode++) {
            state.setInteger("mode", mode);
            for (int type = 0; type < 2; type++) {
                state.setInteger("ammoType", type);
                state.setInteger("loadedType", 1 - type);
                ItemStack before = gun.copy();
                assertEquals(type, LatteGuns.selected(state));
                assertEquals(mode == 0, LatteGuns.persistent(Kind.CONTAINMENT, gun));
                assertTrue(LatteGuns.persistent(Kind.NODE, gun));
                assertFalse(LatteGuns.persistent(Kind.LM12, gun));
                assertTrue(ItemStack.areItemStacksEqual(before, gun));
            }
        }
    }

    @Property(tries = 64)
    void aLegacyPaidCoreAlwaysPrecedesLooseCores(@ForAll boolean reserve,
        @ForAll @IntRange(min = 1, max = 64) int loose) {
        ItemStack rounds = new ItemStack(new Item(), loose);
        NBTTagCompound n = new NBTTagCompound(), row = new NBTTagCompound();
        n.setInteger("magazine", 1);
        n.setInteger("paidMagazine", 1);
        n.setInteger("mode", 1);
        row.setInteger("paid", 1);
        row.setString("id", "");
        NBTTagList payments = new NBTTagList();
        payments.appendTag(row);
        n.setTag("magazinePayments", payments);
        assertTrue(LatteGuns.core(n, rounds, reserve));
        assertEquals(loose, rounds.stackSize);
        assertEquals(reserve ? 1 : 0, n.getInteger("magazine"));
        assertEquals(reserve ? 1 : 0, payments.tagCount());
        if (reserve) assertTrue(LatteGuns.core(n, rounds, false));
        assertEquals(0, n.getInteger("paidMagazine"));
        assertEquals(0, payments.tagCount());
        assertTrue(LatteGuns.core(n, rounds, reserve));
        assertEquals(loose - (reserve ? 0 : 1), rounds.stackSize);
        assertEquals(0, n.getInteger("magazine"));
        assertEquals(1, n.getInteger("mode"));
        assertFalse(LatteGuns.core(n, null, true));
        n.setInteger("paidMagazine", 1);
        assertFalse(LatteGuns.core(n, rounds, true));
    }

    @Property(tries = 96)
    void nativeSparkArcPassesThroughAimPointAtBothSpeeds(@ForAll boolean charged,
        @ForAll @IntRange(min = 3, max = 24) int range, @ForAll @IntRange(min = -4, max = 4) int height) {
        double speed = charged ? .9 : .45, gravity = charged ? .0063 : .00315;
        double rise = LatteGuns.rise(range, height, speed, gravity);
        double length = Math.hypot(range, rise), x = .5 * range / length, y = .5 * rise / length;
        double dx = speed * range / length, dy = speed * rise / length;
        for (int i = 0; i < 64 && x + dx < range; i++) {
            x += dx;
            y += dy;
            dy -= gravity;
        }
        assertTrue(x + dx >= range);
        assertEquals(height, y + (range - x) * dy / dx, .001);
    }

    @Test
    void motorCannotBankSpinWhileIdleAndItsStateNeverCrossesAClockReset() {
        assertEquals(36, LatteGuns.advance(20, 20, 120, 2, 8, 8));
        assertEquals(120, LatteGuns.advance(119, 20, 120, 2, 1, 1));
        assertEquals(60, LatteGuns.advance(58, 12, 60, 2, 2, 2));
        assertEquals(52, LatteGuns.advance(60, 12, 60, 2, 2, 3));
        assertEquals(12, LatteGuns.advance(60, 12, 60, 2, 2, 1000));
        assertEquals(20, LatteGuns.advance(120, 20, 120, 2, 1, -1));
    }

    @Property(tries = 80)
    void changingModeNeverShortensAnExistingDeadline(@ForAll @IntRange(min = 1, max = 80) int delay) {
        NBTTagCompound state = new NBTTagCompound();
        state.setLong("nextShot", 500 + delay);
        state.setInteger("mode", 1);
        assertEquals(delay, LatteGuns.cooldown(state, 500));
        assertEquals(1, LatteGuns.cooldown(state, 499 + delay));
        assertEquals(0, LatteGuns.cooldown(state, 500 + delay));
        assertEquals(0, LatteGuns.cooldown(state, 0));
    }
}

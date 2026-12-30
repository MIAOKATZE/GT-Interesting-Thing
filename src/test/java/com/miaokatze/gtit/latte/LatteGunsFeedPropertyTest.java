// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteWeapons.Kind;

class LatteGunsFeedPropertyTest {

    @Property(tries = 80)
    void everyNativeFeedWaitsForTheLatchAndDiscardsDeadlinesOutsideItsOwnClock(
        @ForAll @IntRange(min = 1, max = 70) int remaining) {
        NBTTagCompound state = new NBTTagCompound();
        state.setLong("feedReady", 500 + remaining);
        for (int duration : new int[] { 0, 44, 62, 70 }) {
            assertEquals(remaining <= duration ? remaining : 0, LatteGuns.latch(state, 500, duration));
            assertEquals(0, LatteGuns.latch(state, 500 + remaining, duration));
            assertEquals(0, LatteGuns.latch(state, 499 + remaining - duration, duration));
        }
    }

    @Property(tries = 44)
    void aBeltClosesOnItsOwnClockBeforeTheMotorRampsWithoutMovingTheShotDeadline(
        @ForAll @IntRange(min = 0, max = 20) int cooldown, @ForAll boolean alternate) {
        int start = alternate ? 6 : 10;
        for (int reload : new int[] { 0, 50, 62 }) {
            int duration = reload + cooldown + start;
            LatteWeapons.Windup clock = new LatteWeapons.Windup();
            for (int tick = 0; tick <= duration; tick++) {
                LatteWeapons.Fire beat = clock.aim(tick, tick == 0, duration, 8, () -> true);
                int age = LatteGuns.Observer.motorAge(duration, duration - tick, reload, start);
                assertEquals(tick < reload ? -1 : Math.max(0, tick - reload - cooldown), age);
                assertEquals(tick == duration ? LatteWeapons.Fire.RELEASE : LatteWeapons.Fire.DRAW, beat);
            }
        }
    }

    // Exercise the optional native call signatures without installing the GTSR client.
    private static final class Controller {

        static int remaining(ItemStack stack) {
            return stack.stackSize;
        }

        static ItemStack firstReserve(ItemStack[] items, Kind kind, int type, String loaded) {
            assertEquals(1, type);
            assertEquals(Kind.T20, kind);
            return items[0];
        }

        static ItemStack findPack(ItemStack[] items, Kind kind, int type, String id) {
            assertEquals(1, type);
            assertEquals(Kind.T20, kind);
            ItemStack match = null;
            for (ItemStack item : items) {
                if (item == null || !LatteGunsFeedPropertyTest.id(item)
                    .equals(id)) continue;
                if (match != null) return null;
                match = item;
            }
            return match;
        }
    }

    private static String id(ItemStack stack) {
        return stack.hasTagCompound() ? stack.getTagCompound()
            .getCompoundTag("gtsr.weapon")
            .getString("id") : "";
    }

    private static ItemStack belt(String id) {
        ItemStack item = new ItemStack(new Item());
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", id);
        item.setTagInfo("gtsr.weapon", tag);
        return item;
    }

    @Test
    void nativeLookupPrefersTheSeatedBeltAndRejectsAmbiguousReloadSources() throws Throwable {
        LatteGuns.Feed feed = new LatteGuns.Feed(Controller.class, Kind.class);
        NBTTagCompound state = new NBTTagCompound();
        state.setInteger("ammoType", 1);
        state.setInteger("mode", 1);
        state.setString("loadedPack", "seated");
        ItemStack spare = belt("spare"), loaded = belt("seated");
        ItemStack[] items = { spare, null, loaded };
        assertSame(loaded, feed.select(items, Kind.T20, state, true));
        items[1] = loaded.copy();
        assertSame(spare, feed.select(items, Kind.T20, state, true));
        items[2] = spare.copy();
        // Moving the original away left a single seated copy. It still outranks both duplicate spares.
        assertSame(items[1], feed.select(items, Kind.T20, state, true));
        items[1] = null;
        assertNull(feed.select(items, Kind.T20, state, true));
        items[0] = new ItemStack(new Item());
        assertSame(items[0], feed.select(items, Kind.T20, state, true));
        assertFalse(items[0].hasTagCompound());
        assertEquals("seated", state.getString("loadedPack"));
        assertEquals(1, state.getInteger("mode"));
    }

    static final class Ledger {

        private long tick, last = -1;
        private UUID shooter, target;

        void advance(long now) {
            tick = now;
        }

        boolean claim(UUID source, UUID victim) {
            if (source.equals(shooter) && victim.equals(target) && tick - last < 5) return false;
            shooter = source;
            target = victim;
            last = tick;
            return true;
        }
    }

    @Test
    void stationaryAreasShareOneNativePulseWindowPerShooterAndVictim() throws Throwable {
        LatteGuns.Pulses pulses = new LatteGuns.Pulses(Ledger.class);
        UUID source = UUID.randomUUID(), victim = UUID.randomUUID();
        assertTrue(pulses.claim(null, 90, source, victim));
        assertFalse(pulses.claim(null, 90, source, victim));
        assertFalse(pulses.claim(null, 94, source, victim));
        assertTrue(pulses.claim(null, 95, source, victim));
        assertTrue(pulses.claim(null, 95, UUID.randomUUID(), victim));
    }

    @Test
    void onlyTheFlyingSparkLocksAnotherSparkAndRetiringCancelsItBehindNewerAreas() {
        LatteWeapons weapons = new LatteWeapons();
        LatteGuns.Field node = allocate(LatteGuns.Field.class);
        EntityArrow spark = allocate(EntityArrow.class);
        set(node, "spark", spark);
        weapons.deploy(node);
        weapons.deploy(allocate(LatteGuns.Field.class));
        assertTrue(weapons.inFlight(Kind.NODE));
        assertFalse(weapons.inFlight(Kind.CONTAINMENT));
        spark.isDead = true;
        assertFalse(weapons.inFlight(Kind.NODE));
        spark.isDead = false;
        weapons.retire();
        assertTrue(spark.isDead);
        assertNull(weapons.field);
    }
}

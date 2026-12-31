// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteGrowth.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.View;

import io.netty.buffer.Unpooled;

class LatteLifePropertyTest {

    private final UUID owner = new UUID(17, 42);

    @Test
    void inactiveTimeNeverPaysOrResetsACooldown() {
        LatteGrowth g = new LatteGrowth();
        LatteLife life = new LatteLife(owner, g);
        assertTrue(life.activity(PET, -1));
        assertEquals(56, g.mood);
        assertEquals(51, g.bond);
        life.read(life.write());
        assertFalse(life.activity(PET, -1));
        for (int i = 0; i < 300; i++) life.second();
        life.activity(PET, -1);
        assertEquals(62, g.mood);
        for (int i = 300; i < 600; i++) life.second();
        assertEquals(60, g.mood);
        assertEquals(51, g.bond);
        life.seconds = 35999;
        life.second();
        assertEquals(53, g.bond);
        life.read(life.write());
        life.second();
        assertEquals(53, g.bond);
        assertEquals(1500, LatteLife.anniversary(1999));
    }

    @Property(tries = 120)
    void onlyRealMatchesRevealTwoDifferentSnacksAndWishPaymentIsIdempotent(@ForAll long n) {
        LatteGrowth g = new LatteGrowth();
        LatteLife life = new LatteLife(new UUID(9, n), g);
        LatteWishes w = life.wishes;
        assertEquals(-1, w.revealed(0));
        for (int i = 0; i < 6; i++) w.discover(MEAL, i);
        assertNotEquals(w.revealed(0), w.revealed(1));
        assertTrue(w.due >= 7200 && w.due <= 14400);
        life.seconds = w.due;
        w.offer(false, false, false, false);
        assertTrue(w.wish > 0 && w.wish <= 5 || w.wish == 10);
        assertTrue(w.choose(Action.LATER, w.due, life.seconds));
        assertEquals(life.seconds + 900, w.due);
        life.seconds = w.due;
        w.offer(false, false, false, false);
        assertFalse(w.choose(Action.ACCEPT, w.due - 1, life.seconds));
        assertTrue(w.choose(Action.ACCEPT, w.due, life.seconds));
        life.read(life.write());
        for (int i = 1; i <= 2048; i <<= 1) w.finish(i, life);
        assertEquals(1, w.completed);
        assertEquals(51, g.bond);
        assertFalse(w.accepted);
        assertEquals(0, w.wish);
    }

    @Test
    void oldBondsNeverInventHoursOrTechnologyOrLoseGrowth() {
        LatteLedger.Bond b = new LatteLedger("old").adopt(owner);
        b.growth.bond = 150;
        b.growth.experience = 65;
        b.growth.care = CRAFT;
        b.growth.progress = HEART_UNITS;
        NBTTagCompound tag = b.write();
        tag.removeTag("Life");
        LatteLedger.Bond copy = new LatteLedger("new").adopt(owner);
        copy.read(tag);
        assertEquals(65, copy.growth.experience);
        assertEquals(150, copy.growth.bond);
        assertEquals(HEART_UNITS, copy.growth.progress);
        assertEquals(0, copy.life.seconds | copy.life.team | copy.life.solo | copy.life.personal);
        assertTrue((copy.life.milestones & 32) != 0);
        assertTrue(copy.growth.remember(PET));
        assertEquals(75, copy.growth.experience);
    }

    @Property
    void historyIsNotACraftingReceipt(@ForAll @IntRange(min = 1, max = 7) int tier) {
        LatteLife life = new LatteLife(owner, new LatteGrowth());
        assertTrue(life.technology(tier, true));
        assertFalse(life.technology(tier, true));
        assertEquals(0, life.solo | life.personal);
        assertEquals(1 << (tier - 1), life.team);
        assertTrue(life.technology(tier, false));
        assertEquals(0, life.personal);
        assertEquals(tier > 1, life.hull(9 + tier));
        life.read(life.write());
        assertEquals(life.team, life.solo);
        assertEquals(life.team & 126, life.personal);
    }

    @Test
    void bookmarksOutliveTheRollingWindowAndSyncToTheOwner() {
        LatteGrowth g = new LatteGrowth();
        LatteLife life = new LatteLife(owner, g);
        for (int i = 1; i <= 70; i++) {
            g.memories = i;
            g.album = g.album.append(i, 1, PET | (i < 40 ? MEAL : CRAFT), Form.COMPANION, 0);
            assertEquals(i <= 24, life.star(true, i));
        }
        assertEquals(31, g.album.size());
        assertEquals(1, g.album.number(0));
        assertEquals(41, g.album.number(1));
        assertEquals(0, g.album.habits()[0]);
        assertEquals(24, life.stars.size());
        assertTrue(life.star(false, 11));
        assertFalse(life.star(true, 11));
        assertTrue(life.star(true, 70));
        life.read(life.write());
        View v = new View();
        v.story = new LatteChannel.Story(life);
        v.cue = LatteChannel.Cue.SHOW;
        v.memories = g.memories;
        v.album = g.album;
        var buffer = Unpooled.buffer();
        try {
            v.toBytes(buffer);
            View result = new View();
            result.fromBytes(buffer);
            assertFalse(buffer.isReadable());
            assertArrayEquals(g.album.encoded(), result.album.encoded());
            assertArrayEquals(life.stars.encoded(), result.story.stars.encoded());
        } finally {
            buffer.release();
        }
    }
}

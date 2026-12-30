// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteGrowth.Trial;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteStoragePropertyTest {

    @Property(tries = 150)
    void oneBondAcrossSavesIncludingActiveMatches(@ForAll long msb, @ForAll long lsb, @ForAll Trial trial,
        @ForAll boolean stay) {
        UUID id = new UUID(msb, lsb);
        LatteLedger data = new LatteLedger("test");
        Bond b = data.adopt(id);
        assertNull(data.adopt(id));
        LatteGrowth g = b.growth;
        g.experience = 100;
        assertTrue(g.change(Form.COMPANION));
        g.experience = 100;
        assertTrue(g.change(Form.SOLDIER));
        assertTrue(g.pin(Form.KITTEN.ordinal()));
        g.bond = trial.duelling() ? 87 : 151;
        g.progress = 17123;
        g.journey = 255;
        g.care = LatteGrowth.JOURNEY | LatteGrowth.HELP;
        g.lastMemory = LatteGrowth.MEAL | LatteGrowth.PET;
        g.memories = 98765;
        b.nextNeglect = 123456;
        g.power = g.guard = g.agility = 100;
        g.targetX = -125;
        g.targetZ = 800;
        if (trial.duelling()) {
            assertTrue(g.start(g.targetX, g.targetZ));
            assertTrue(g.hit(62));
        }
        g.focus = 2;
        b.place(-1, 12.5, 72, -4);
        b.rescue = 99999999;
        b.exercise = 57;
        b.voice = 2;
        b.stay = stay;
        b.pickup = true;
        b.counterTicks = 19;
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        assertEquals(3, tag.getInteger("Schema"));
        LatteLedger loaded = new LatteLedger("test");
        loaded.readFromNBT(tag);
        assertNull(loaded.adopt(id));
        Bond r = loaded.find(id);
        assertEquals(g.form(), r.growth.form());
        assertEquals(Form.KITTEN, r.growth.appearance());
        assertEquals(Form.SOLDIER, r.growth.training);
        assertEquals(trial, r.growth.trial());
        assertEquals(g.health, r.growth.health);
        assertEquals(g.bond(), r.growth.bond());
        assertEquals(17123, r.growth.progress);
        assertEquals(255, r.growth.journey);
        assertEquals(g.care, r.growth.care);
        assertEquals(g.lastMemory, r.growth.lastMemory);
        assertEquals(98765, r.growth.memories);
        assertEquals(123456, r.nextNeglect);
        assertEquals(stay, r.stay);
        assertTrue(r.pickup);
        assertEquals(99999999, r.rescue);
        assertEquals(57, r.exercise);
        assertEquals(2, r.voice);
        assertEquals(-1, r.dimension);
        assertEquals(12.5, r.x);
        NBTTagCompound saved = new NBTTagCompound();
        loaded.writeToNBT(saved);
        assertEquals(tag, saved);
        if (trial.duelling()) {
            assertTrue(r.growth.withdraw());
            assertEquals(Trial.NONE, r.growth.trial());
        }
        loaded.rollback(b);
        assertSame(r, loaded.find(id));
        loaded.rollback(r);
        assertNotNull(loaded.adopt(id));
    }

    @Test
    void pendingActivitiesCrossTheTimeBoundaryOnceAfterReloadAndRetainRemaindersAcrossPromotion() {
        UUID id = UUID.randomUUID();
        Bond b = new LatteLedger("test").adopt(id);
        b.growth.bond = 127;
        b.growth.experience = 95;
        b.growth.progress = 14398;
        assertFalse(b.growth.remember(LatteGrowth.PET));
        assertFalse(b.growth.remember(LatteGrowth.JOURNEY));
        Bond restored = new LatteLedger("test").adopt(id);
        restored.read(b.write());
        LatteGrowth g = restored.growth;
        assertEquals(95, g.experience);
        assertEquals(59, g.minutes());
        assertTrue(g.accompany(true));
        assertEquals(128, g.bond());
        assertEquals(100, g.experience);
        assertEquals(3, g.progress);
        assertTrue(g.change(Form.COMPANION));
        restored.read(restored.write());
        assertFalse(g.accompany(true));
        assertEquals(128, g.bond());
        assertEquals(0, g.experience);
        assertEquals(0, g.care);
        assertEquals(1, g.memories);
        assertEquals(LatteGrowth.PET | LatteGrowth.JOURNEY, g.lastMemory);
        assertEquals(8, g.progress);
    }

    @Test
    void retiringOldFormsPreservesTheOwnerSlotsAndEveryAlbumPage() {
        for (int path : new int[] { 2, 3, 4 }) {
            for (int trial = 0; trial <= 5; trial++) {
                UUID id = new UUID(13, 74);
                NBTTagCompound old = new NBTTagCompound();
                old.setLong("Most", id.getMostSignificantBits());
                old.setLong("Least", id.getLeastSignificantBits());
                old.setInteger("Training", path);
                old.setInteger("Pinned", path);
                old.setInteger("Trial", trial);
                old.setInteger("Voice", trial % 3);
                old.setInteger("Bond", 91);
                old.setInteger("Experience", 73);
                old.setInteger("Company", 999);
                old.setInteger("Health", 150);
                old.setInteger("Memories", 5);
                old.setLong("Rescue", 65100);
                old.setString("Gear0", "preserve unavailable gear");
                old.setString("Pack35", "preserve unavailable cargo");
                old.setBoolean("OwedSeal", true);
                old.setInteger("RebelDelay", 124);
                old.setLong("Skill", 540);
                int[] album = { 1, 3, 2, 3 | 3 << 4, 5, 5 | 4 << 4 | 1 << 7 | 1 << 9 };
                old.setIntArray("Album", album.clone());
                NBTTagList entries = new NBTTagList();
                entries.appendTag(old);
                NBTTagCompound root = new NBTTagCompound();
                root.setInteger("Schema", 1);
                root.setTag("Companions", entries);
                LatteLedger data = new LatteLedger("test");
                data.readFromNBT(root);
                Bond b = data.find(id);
                assertEquals(id, b.owner);
                assertNull(data.adopt(id));
                assertEquals(trial % 3 == 2 ? 2 : 0, b.voice);
                assertEquals(91, b.growth.bond());
                assertEquals(73, b.growth.experience);
                assertEquals(999, b.growth.progress);
                assertEquals(65100, b.rescue);
                assertEquals(0, b.growth.care);
                assertEquals(0, b.growth.journey);
                assertEquals(0, b.growth.lastMemory);
                assertEquals(5, b.growth.memories);
                assertEquals(trial == 1 ? 150 : 0, b.growth.health);
                assertEquals(trial == 1 ? Trial.DUET : Trial.NONE, b.growth.trial());
                assertEquals(Form.SOLDIER.ordinal(), b.growth.pinned);
                assertEquals(Form.SOLDIER, b.growth.form());
                assertEquals(7, b.growth.unlocked);
                assertEquals(3, b.growth.album.size());
                assertEquals(Form.KITTEN, b.growth.album.form(0));
                assertEquals(Form.SOLDIER, b.growth.album.form(1));
                assertEquals(Form.SOLDIER, b.growth.album.form(2));
                assertEquals(5, b.growth.album.events(2));
                assertEquals(1, b.growth.album.focus(2));
                assertEquals(2, b.growth.album.count(2));
                assertArrayEquals(album, old.getIntArray("Album"));
                NBTTagCompound normalized = b.write();
                for (String key : new String[] { "OwedSeal", "RebelDelay", "Skill", "DefendingCrown",
                    "OwnerParticipated" }) assertFalse(normalized.hasKey(key));
                assertEquals(old.getString("Gear0"), normalized.getString("Gear0"));
                assertEquals(old.getString("Pack35"), normalized.getString("Pack35"));
                b.read(normalized);
                assertEquals(normalized, b.write());
            }
        }
    }

    @Test
    void activeRetiredStylesMapToSoldierButAPinAloneCannotPromote() {
        Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound old = new NBTTagCompound();
        old.setInteger("Training", 1);
        old.setInteger("Pinned", 4);
        b.read(old);
        assertEquals(Form.COMPANION, b.growth.form());
        assertEquals(-1, b.growth.pinned);
        assertFalse(b.growth.trained());
        old.setInteger("Learned", 1 << 3);
        b.read(old);
        assertEquals(Form.COMPANION, b.growth.form());
        assertEquals(Form.SOLDIER, b.growth.appearance());
        assertTrue(b.growth.change(Form.SOLDIER));
        old.removeTag("Learned");
        for (int trial : new int[] { 4, 5, 1 }) {
            old.setInteger("Trial", trial);
            old.setBoolean("DefendingCrown", trial == 1);
            b.read(old);
            assertEquals(Form.SOLDIER, b.growth.form());
            assertEquals(trial == 1 ? Trial.DUET : Trial.NONE, b.growth.trial());
            assertEquals(7, b.growth.unlocked);
        }
    }

    @Test
    void unknownSchemasCannotEraseTheLedger() {
        LatteLedger data = new LatteLedger("test");
        Bond b = data.adopt(UUID.randomUUID());
        NBTTagCompound future = new NBTTagCompound();
        future.setInteger("Schema", Integer.MAX_VALUE);
        assertThrows(IllegalStateException.class, () -> data.readFromNBT(future));
        assertSame(b, data.find(b.owner));
    }

    @Test
    void equipmentChangesArmorAndStorageWithoutSelectingALook() {
        Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        b.growth.experience = 100;
        assertTrue(b.growth.change(Form.COMPANION));
        assertTrue(b.growth.pin(Form.KITTEN.ordinal()));
        ItemStack helmet = new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.IRON, 2, 0));
        assertNull(b.pack.insert(LattePack.HEAD, helmet, false));
        assertNull(b.pack.insert(LattePack.CHARM, new ItemStack(new LatteCharm(LatteCharm.Kind.BELL)), false));
        assertNull(b.pack.insert(LattePack.BAG, new ItemStack(new LatteSupply(LatteSupply.Kind.FRAME)), false));
        assertEquals(2, b.armor());
        assertEquals(27, b.pack.capacity());
        assertTrue(b.charm(LatteCharm.Kind.BELL));
        assertEquals(Form.KITTEN, b.growth.appearance());
        assertEquals(Form.COMPANION, b.growth.form());
        assertTrue(b.growth.pin(-1));
        assertEquals(Form.COMPANION, b.growth.appearance());
        assertEquals(3, b.growth.unlocked);
    }

    @Property(tries = 400)
    void snapshotIsFixedAndPreservesCoordinatesAndUnsignedTimes(@ForAll Form form, @ForAll Trial trial,
        @ForAll LattePose pose, @ForAll @IntRange(min = 0, max = 65535) int cooldown, @ForAll int dimension,
        @ForAll int x, @ForAll int z, @ForAll Cue cue) {
        View a = new View();
        a.form = form;
        a.pose = pose;
        a.trial = trial;
        a.cue = cue;
        a.training = Form.SOLDIER;
        a.appearance = Form.COMPANION;
        a.unlocked = 1 | (x & LatteGrowth.ALL);
        a.pinned = Math.floorMod(z, Form.values().length + 1) - 1;
        a.focus = x & 3;
        a.bond = 200;
        a.experience = 100;
        a.care = x & LatteGrowth.EVENTS;
        a.mood = Math.floorMod(z, 101);
        a.pending = x < 0;
        a.reserve = Math.floorMod(z, 5);
        a.lastMemory = z & LatteGrowth.EVENTS;
        a.minutes = Math.floorMod(x, 121);
        a.memories = dimension & Integer.MAX_VALUE;
        a.power = 99;
        a.guard = 89;
        a.agility = 12;
        a.voice = 2;
        a.actor = -1;
        a.dimension = dimension;
        a.targetX = x;
        a.targetZ = z;
        a.rescue = cooldown;
        a.meal = 32768;
        a.hunger = Math.floorMod(x, 21);
        a.journey = 255;
        a.replyDelay = 100;
        a.topic = LatteChannel.Topic.CATCH;
        a.pet = 0;
        a.health = LatteGrowth.TABBY_HP;
        a.foePose = (x & 1) == 0 ? LattePose.HISS : LattePose.CHEW;
        a.foeTicks = cooldown & 255;
        a.camera = (x & 1) != 0;
        a.mounted = (x & 2) != 0;
        a.near = (x & 4) != 0;
        a.stay = (x & 8) != 0;
        a.loading = (x & 16) != 0;
        a.pickup = (x & 32) != 0;
        a.canManage = (x & 64) != 0;
        a.busy = (x & 512) != 0;
        a.together = (x & 128) != 0;
        a.returning = (x & 256) != 0;
        a.stationed = (x & 512) != 0;
        a.arrived = (x & 1024) != 0;
        a.sheltered = (x & 2048) != 0;
        a.posePhase = cooldown & 255;
        a.lockedSlots = 1L << 35 | 1L << 42 | 1L << 43;
        ByteBuf buf = Unpooled.buffer();
        try {
            a.toBytes(buf);
            int header = cue == Cue.SHOW || cue == Cue.MEMORY ? 65 : cue == Cue.TALK || cue == Cue.INVITE ? 57 : 56;
            assertEquals(header + (pose.eating() ? 4 : 0) + (trial.duelling() ? 2 : 0), buf.readableBytes());
            View b = new View();
            b.fromBytes(buf);
            assertFalse(buf.isReadable());
            assertEquals(cue == Cue.SHOW || cue == Cue.MEMORY ? a.lockedSlots : 0L, b.lockedSlots);
            assertEquals(b.locked(35), b.locked(LattePack.charmSlot(7)));
            assertEquals(b.locked(35), b.locked(LattePack.OFFHAND));
            assertFalse(b.locked(36));
            assertEquals(form, b.form);
            assertEquals(trial, b.trial);
            assertEquals(trial.duelling() ? a.foePose : LattePose.IDLE, b.foePose);
            assertEquals(trial.duelling() ? a.foeTicks : 0, b.foeTicks);
            assertEquals(pose, b.pose);
            assertEquals(cue, b.cue);
            assertEquals(a.stationed, b.stationed);
            assertEquals(a.arrived, b.arrived);
            assertEquals(a.sheltered, b.sheltered);
            assertEquals(a.training, b.training);
            assertEquals(a.appearance, b.appearance);
            assertEquals(a.unlocked, b.unlocked);
            for (Form path : Form.values()) assertEquals((a.unlocked & 1 << path.ordinal()) != 0, b.unlocked(path));
            assertEquals(a.pinned, b.pinned);
            assertEquals(a.focus, b.focus);
            assertEquals(a.bond, b.bond);
            assertEquals(a.experience, b.experience);
            assertEquals(a.care, b.care);
            assertEquals(a.mood, b.mood);
            assertEquals(a.pending, b.pending);
            assertEquals(a.reserve, b.reserve);
            assertEquals(a.lastMemory, b.lastMemory);
            assertEquals(a.minutes, b.minutes);
            assertEquals(a.memories, b.memories);
            assertEquals(a.power, b.power);
            assertEquals(a.guard, b.guard);
            assertEquals(a.agility, b.agility);
            assertEquals(a.voice, b.voice);
            assertEquals(a.actor, b.actor);
            assertEquals(cooldown, b.rescue);
            assertEquals(32768, b.meal);
            assertEquals(a.hunger, b.hunger);
            assertEquals(255, b.journey);
            assertEquals(100, b.replyDelay);
            assertEquals(
                cue == Cue.TALK || cue == Cue.INVITE ? LatteChannel.Topic.CATCH : LatteChannel.Topic.NONE,
                b.topic);
            assertEquals(0, b.pet);
            assertEquals(LatteGrowth.TABBY_HP, b.health);
            assertEquals(a.camera, b.camera);
            assertEquals(a.mounted, b.mounted);
            assertEquals(a.near, b.near);
            assertEquals(a.stay, b.stay);
            assertEquals(a.loading, b.loading);
            assertEquals(a.pickup, b.pickup);
            assertEquals(a.canManage, b.canManage);
            assertEquals(a.together, b.together);
            assertEquals(a.busy, b.busy);
            assertEquals(a.returning, b.returning);
            assertEquals(a.posePhase, b.posePhase);
            assertEquals(x, b.targetX);
            assertEquals(z, b.targetZ);
            assertEquals(dimension, b.dimension);
        } finally {
            buf.release();
        }
    }

    @Property(tries = 100)
    void invalidStoredCountersCannotOverflowOnTheNextSecond(@ForAll int value) {
        Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound tag = new NBTTagCompound();
        for (String key : new String[] { "Bond", "Experience", "Journey", "Care", "LastMemory", "Memories", "Company",
            "Focus", "Power", "CounterTicks" }) tag.setInteger(key, value);
        tag.setInteger("Pinned", 4);
        tag.setBoolean("DefendingCrown", true);
        b.read(tag);
        int positive = Math.max(0, value);
        assertEquals(Math.min(200, positive), b.growth.bond());
        assertEquals(Math.min(100, positive), b.growth.experience);
        assertEquals(Math.min(255, positive), b.growth.journey);
        assertEquals(value >= 0 && value <= LatteGrowth.EVENTS ? value : 0, b.growth.care);
        assertEquals(value >= 0 && value <= LatteGrowth.EVENTS ? value : 0, b.growth.lastMemory);
        assertEquals(positive, b.growth.memories);
        assertEquals(Math.min(28800, positive), b.growth.progress);
        assertEquals(Math.min(120, positive / 240), b.growth.minutes());
        assertEquals(Math.min(3, positive), b.growth.focus);
        assertEquals(Math.min(100, positive), b.growth.power);
        assertEquals(Math.min(19, positive), b.counterTicks);
        assertEquals(-1, b.growth.pinned);
        assertEquals(Form.KITTEN, b.growth.form());
        b.growth.accompany(true);
        assertTrue(b.growth.progress >= 0 && b.growth.progress <= 28800);
        assertTrue(b.growth.memories >= 0);
        assertTrue(b.growth.power >= 0 && b.growth.power <= 100);
    }

    @Property
    void everyRegionGetsOneCandidateAwayFromChunkEdges(@ForAll long seed,
        @ForAll @IntRange(min = -46000, max = 46000) int rx, @ForAll @IntRange(min = -46000, max = 46000) int rz) {
        long k = BattlefieldMap.candidate(seed, rx, rz);
        assertEquals(k, BattlefieldMap.candidate(seed, rx, rz));
        int x = (int) (k >> 32), z = (int) k;
        assertEquals(k, BattlefieldMap.key(x, z));
        assertEquals(8, x & 15);
        assertEquals(8, z & 15);
        int width = BattlefieldMap.REGION * 16;
        assertEquals(rx, Math.floorDiv(x, width));
        assertEquals(rz, Math.floorDiv(z, width));
        assertTrue(Math.floorMod(x, width) >= 64 && Math.floorMod(z, width) >= 64);
        assertTrue(Math.floorMod(x, width) < width - 64 && Math.floorMod(z, width) < width - 64);
    }

    @Test
    void unknownIdsCannotTurnACorruptCompanionIntoAnOpponent() {
        LatteLedger.Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Training", LatteActor.TABBY);
        tag.setInteger("Trial", -1);
        tag.setInteger("Agility", Integer.MAX_VALUE);
        tag.setInteger("Bond", Integer.MIN_VALUE);
        b.read(tag);
        assertEquals(Form.KITTEN, b.growth.form());
        assertEquals(Trial.NONE, b.growth.trial());
        assertEquals(100, b.growth.agility);
        assertEquals(0, b.growth.bond);
        assertEquals(LatteGrowth.NO_CLUE, b.growth.targetX);
    }
}

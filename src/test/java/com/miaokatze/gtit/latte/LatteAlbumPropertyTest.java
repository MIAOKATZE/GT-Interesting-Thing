// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteGrowth.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteAlbumPropertyTest {

    @Test
    void arrivingPacketsCannotSwapThePlateOrUnlockASlotHalfwayThroughAFrame() {
        var inbox = new LatteChannel.HandleView();
        View bite = new View(), idle = new View(), change = new View();
        bite.cue = Cue.MEMORY;
        bite.pose = LattePose.EAT;
        bite.lockedSlots = 1L << 35;
        bite.album = LatteAlbum.EMPTY.append(1, 1, PET | MEAL, Form.KITTEN, 0);
        change.cue = Cue.SHOW;
        try {
            View before = LatteChannel.current();
            inbox.onMessage(bite, null);
            assertSame(before, LatteChannel.current());
            assertSame(bite, LatteChannel.nextView());
            inbox.onMessage(idle, null);
            inbox.onMessage(change, null);
            assertSame(bite, LatteChannel.current());
            assertSame(LattePose.EAT, LatteChannel.current().pose);
            assertSame(idle, LatteChannel.nextView());
            assertSame(bite.album, idle.album);
            assertTrue(idle.locked(35));
            assertSame(change, LatteChannel.nextView());
            assertFalse(change.locked(35));
            assertSame(LatteAlbum.EMPTY, change.album);
            assertNull(LatteChannel.nextView());
            assertSame(change, LatteChannel.current());
            inbox.onMessage(bite, null);
            LatteChannel.discardPending();
            assertNull(LatteChannel.nextView());
        } finally {
            LatteChannel.discardPending();
            LatteChannel.clearView();
        }
    }

    @Property(tries = 150)
    void keepsFirstAndRecentHistoryOnly(
        @ForAll @Size(min = 1, max = 48) List<@IntRange(min = 0, max = 255) Integer> samples) {
        LatteAlbum book = LatteAlbum.EMPTY;
        int number = 0;
        int[] masks = { PET | MEAL, PET | JOURNEY, MEAL | JOURNEY, PET | HELP, MEAL | HELP, PLAY | CATCH, MEAL | CATCH,
            PLAY | MEAL, PLAY | HELP, EVENTS };
        Form[] forms = Form.values();
        int firstCount = 1 + (samples.get(0) & 1);
        for (int sample : samples) {
            int count = 1 + (sample & 1);
            number += count;
            int events = masks[(sample / 2) % masks.length];
            int focus = sample / 64;
            Form form = forms[sample % forms.length];
            LatteAlbum old = book;
            int[] copy = old.encoded();
            book = old.append(number, count, events, form, focus);
            assertArrayEquals(copy, old.encoded());
            assertTrue(book.size() <= 5);
            assertEquals(firstCount, book.number(0));
            int last = book.size() - 1;
            assertEquals(number, book.number(last));
            assertEquals(events, book.events(last));
            assertEquals(focus, book.focus(last));
            assertEquals(form, book.form(last));
            assertEquals(count, book.count(last));
            assertTrue(book.line(last) >= 0 && book.line(last) < 28);
            assertArrayEquals(
                book.encoded(),
                LatteAlbum.read(book.encoded(), number)
                    .encoded());
        }
    }

    @Test
    void originalRoleAndLatestFocusSurvivePinningReloadAndBothNetworkEvents() {
        UUID id = new UUID(112, 75);
        LatteLedger.Bond b = new LatteLedger("album").adopt(id);
        LatteGrowth g = b.growth;
        for (int n = 0; n < 8; n++) {
            if (n == 1) {
                g.experience = 100;
                assertTrue(g.change(Form.COMPANION));
                assertTrue(g.pin(0));
                g.focus = 2;
            }
            g.progress = HEART_UNITS * 2;
            g.remember(PET);
            assertTrue(g.remember(MEAL));
        }
        assertEquals(2, g.album.size());
        assertEquals(2, g.album.number(0));
        assertEquals(16, g.album.number(1));
        assertEquals(Form.KITTEN, g.album.form(0));
        assertEquals(Form.COMPANION, g.album.form(1));
        assertEquals(Form.KITTEN, g.appearance());
        assertEquals(2, g.album.focus(1));
        LatteLedger.Bond restored = new LatteLedger("album").adopt(id);
        restored.read(b.write());
        assertArrayEquals(g.album.encoded(), restored.growth.album.encoded());

        for (Cue cue : new Cue[] { Cue.SHOW, Cue.MEMORY, Cue.SYNC }) {
            View from = new View();
            from.cue = cue;
            from.memories = g.memories;
            from.album = g.album;
            from.lockedSlots = 1L << 3 | 1L << 35;
            ByteBuf bfr = Unpooled.buffer();
            try {
                from.toBytes(bfr);
                assertEquals(cue == Cue.SYNC ? 56 : 81, bfr.readableBytes());
                View to = new View();
                to.fromBytes(bfr);
                assertFalse(bfr.isReadable());
                assertEquals(cue != Cue.SYNC, to.locked(35));
                assertEquals(cue != Cue.SYNC, to.locked(3));
                assertFalse(to.locked(5) || to.locked(-1) || to.locked(67));
                if (cue == Cue.SYNC) assertSame(LatteAlbum.EMPTY, to.album);
                else assertArrayEquals(from.album.encoded(), to.album.encoded());
            } finally {
                bfr.release();
            }
        }
    }

    @Test
    void addingNewDetailsLeavesAllOldPagesBitExact() {
        for (Form form : Form.values()) {
            for (int focus = 0; focus < 4; focus++) {
                for (int events = 0; events <= EVENTS; events++) {
                    if (!enoughActivities(events)) continue;
                    LatteAlbum page = LatteAlbum.EMPTY.append(42, 2, events, form, focus);
                    if (events < REPLY) assertArrayEquals(
                        new int[] { 42, (events & 15) | form.ordinal() << 4 | focus << 7 | 512 | (events & 48) << 6 },
                        page.encoded());
                    LatteAlbum stored = LatteAlbum.read(page.encoded(), 42);
                    assertEquals(form, stored.form(0));
                    assertEquals(focus, stored.focus(0));
                    assertEquals(events, stored.events(0));
                    assertEquals(2, stored.count(0));
                }
            }
        }
    }

    @Test
    void newScenesNeverAssumeAPlayerPattedOrFedHer() {
        int[] masks = { HOME | PET, CRAFT | PLAY, COFFEE | CATCH, REPLY | MEAL };
        for (int i = 0; i < masks.length; i++) {
            LatteAlbum a = LatteAlbum.EMPTY.append(1, 1, masks[i], Form.KITTEN, 0);
            assertEquals(20 + i * 2, a.line(0));
            LatteAlbum b = a.complete();
            assertEquals(a.line(0), b.line(0));
            assertEquals(1, a.count(0));
            assertEquals(2, b.count(0));
            assertEquals(2, b.number(0));
        }
    }

    @Test
    void aPendingPageSurvivesReloadAndFinishesOnlyOnceEvenAfterChangingFocus() {
        LatteLedger.Bond owner = new LatteLedger("story").adopt(new UUID(13, 17));
        LatteGrowth g = owner.growth;
        g.progress = HEART_UNITS + 1;
        g.focus = 1;
        assertFalse(g.remember(COFFEE));
        assertTrue(g.remember(CRAFT));
        LatteAlbum first = g.album;
        g.focus = 3;
        owner.read(owner.write());
        assertTrue(g.pending);
        assertEquals(52, g.mood);
        for (int i = 0; i < 3600; i++) g.accompany(false);
        assertEquals(1, g.album.size());
        assertEquals(1, first.number(0));
        assertEquals(2, g.album.number(0));
        assertEquals(2, g.album.count(0));
        assertEquals(1, g.album.focus(0));
        assertEquals(COFFEE | CRAFT, g.album.events(0));
        assertEquals(1, g.progress);
        var duplicate = owner.write();
        duplicate.setBoolean("PendingMemory", true);
        owner.read(duplicate);
        assertFalse(g.pending);
        for (int i = 0; i < 7200; i++) g.accompany(false);
        assertEquals(10, g.experience);
        assertEquals(52, g.bond);
        assertEquals(52, g.mood);
        assertEquals(2, g.memories);
    }

    @Test
    void neitherALegacySingleNorAMissingOrMismatchedPageCanAwardAnotherHour() {
        LatteLedger.Bond owner = new LatteLedger("story").adopt(new UUID(13, 17));
        LatteGrowth g = owner.growth;
        g.progress = HEART_UNITS;
        g.remember(PET);
        g.remember(MEAL);
        for (String missing : new String[] { "PendingMemory", "LastMemory", "Album", "Memories" }) {
            var broken = owner.write();
            broken.removeTag("Mood");
            broken.setBoolean("PendingMemory", true);
            broken.removeTag(missing);
            LatteLedger.Bond restored = new LatteLedger("story").adopt(owner.owner);
            restored.read(broken);
            assertEquals(50, restored.growth.mood);
            assertFalse(restored.growth.pending);
            for (int i = 0; i < 3600; i++) restored.growth.accompany(false);
            assertEquals(5, restored.growth.experience);
            assertEquals(60, restored.growth.minutes());
        }
    }

    @Test
    void invalidPagesNeverInventPastExperiencesOrAccessInvalidForms() {
        for (int[] raw : new int[][] { { 0, 3 }, { 1 }, { 1, 0 }, { 3, JOURNEY | HELP }, { 4, -1 }, { 1, 3 | (7 << 4) },
            { 2, 3, 2, 3 }, { 1, 3, 2, 515 }, { 6, 3 }, { 3, 65539 }, new int[12] })
            assertSame(LatteAlbum.EMPTY, LatteAlbum.read(raw, 5));
    }
}

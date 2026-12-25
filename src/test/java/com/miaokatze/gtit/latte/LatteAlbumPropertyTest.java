// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
            assertTrue(book.line(last) >= 0 && book.line(last) < 20);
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
                    if (events < 16) assertArrayEquals(
                        new int[] { 42, events | form.ordinal() << 4 | focus << 7 | 512 },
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
    void invalidPagesNeverInventPastExperiencesOrAccessInvalidForms() {
        for (int[] raw : new int[][] { { 0, 3 }, { 1 }, { 1, 0 }, { 3, JOURNEY | HELP }, { 4, -1 }, { 1, 3 | (7 << 4) },
            { 2, 3, 2, 3 }, { 1, 3, 2, 515 }, { 6, 3 }, { 3, 4099 }, new int[12] })
            assertSame(LatteAlbum.EMPTY, LatteAlbum.read(raw, 5));
    }
}

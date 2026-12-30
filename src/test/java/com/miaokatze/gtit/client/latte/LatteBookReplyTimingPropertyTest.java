// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.client.latte.LatteBubbleTiming.Tone;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;

class LatteBookReplyTimingPropertyTest {

    @Test
    void anInjuryInterruptsAnIdleReplyButNeverTheRescue() {
        for (boolean book : new boolean[] { false, true }) {
            for (Cue idle : new Cue[] { Cue.TALK, Cue.FEATHER, Cue.PET, Cue.TRAIL, Cue.FLOWER }) {
                assertTrue(LatteBubble.replaces(idle, Cue.WORRY, 0, book));
                assertFalse(LatteBubble.replaces(Cue.WORRY, idle, 5, book));
                assertTrue(LatteBubble.replaces(idle, Cue.RESCUE, 0, book));
                assertFalse(LatteBubble.replaces(Cue.RESCUE, idle, 5, book));
            }
            assertTrue(LatteBubble.replaces(Cue.WORRY, Cue.RESCUE, 0, book));
            assertFalse(LatteBubble.replaces(Cue.RESCUE, Cue.WORRY, 1, book));
            assertTrue(LatteBubble.replaces(null, Cue.TALK, 0, book));
        }
        assertFalse(LatteBubble.replaces(Cue.TALK, Cue.TRAIL, 19, false));
        assertTrue(LatteBubble.replaces(Cue.TALK, Cue.TRAIL, 20, false));
    }

    @Test
    void bothPhrasesHaveReadingTimeAndOnlyOneSoundIsPlayedPerReply() {
        for (Cue cue : new Cue[] { Cue.PET, Cue.FEED, Cue.FOLLOW, Cue.STAY, Cue.MEMORY, Cue.COFFEE }) {
            assertTrue(LatteBubbleTiming.bookCue(cue));
            for (Form form : Form.values()) {
                LatteBubbleTiming timing = new LatteBubbleTiming(cue, form, false, "这只摸过了。|还有一只呢？");
                assertTrue(timing.length() > 38);
                assertEquals(0, timing.bookLine(18, 2));
                assertEquals(1, timing.bookLine(38, 2));
                int count = 0;
                for (int age = 0; age < timing.length(); age++) {
                    Tone sound = timing.bookSound(age, LatteBubbleTiming.COOLDOWN);
                    if (sound == null) continue;
                    count++;
                    assertSame(timing.sound(age, LatteBubbleTiming.COOLDOWN), sound);
                    if (sound.meow()) assertNull(timing.bookSound(age, LatteBubbleTiming.COOLDOWN - 1));
                }
                assertEquals(1, count);
            }
        }
    }

    @Test
    void aSinglePhraseStaysInPlaceAndRoutineSyncDoesNotStartAReply() {
        LatteBubbleTiming timing = new LatteBubbleTiming(Cue.FEED, Form.COMPANION, false, "你那份呢？");
        for (int age = 0; age < timing.length(); age++) assertEquals(0, timing.bookLine(age, 1));
        assertFalse(LatteBubbleTiming.bookCue(Cue.SHOW));
        assertFalse(LatteBubbleTiming.bookCue(Cue.SYNC));
    }
}

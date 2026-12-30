// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.client.latte.LatteBubbleTiming.Tone;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;

class LatteBubbleTimingPropertyTest {

    @Test
    void anEverydayReplyCanNeverStartAStringOfSounds() {
        for (Cue cue : Cue.values()) {
            for (Form form : Form.values()) {
                for (boolean book : new boolean[] { true, false }) {
                    var timing = new LatteBubbleTiming(cue, form, true, "听到脚步声了。|你回来啦。");
                    int heard = 0;
                    for (int t = 0; t < timing.length(); t++) {
                        if (timing.replySound(cue, book, t, LatteBubbleTiming.COOLDOWN) != null) heard++;
                    }
                    if (!book && (cue == Cue.WELCOME || cue == Cue.GROW)) assertTrue(heard > 1);
                    else assertEquals(1, heard, cue.name());
                }
            }
        }
    }

    @Test
    void bubbleMetricsRespectChatAndShrinkTheStampBeforeText() {
        for (int available : new int[] { 36, 48, 62, 69, 112, 154, 188 }) {
            int left = 73;
            for (int text = 1; text <= 230; text++) {
                int w = LatteBubble.widthFor(available, text, true);
                assertTrue(w >= 32 && w <= available);
                if (text + 14 <= available) assertTrue(w >= text + 14);
                if (text + 28 <= available) assertTrue(w >= text + 28);
                else assertEquals(LatteBubble.widthFor(available, text, false), w);
                for (int center : new int[] { -1, 0, left, left + w / 2, left + w, left + 500 }) {
                    int cursor = LatteBubble.tailAt(center, left, w);
                    assertTrue(cursor >= left + 12 && cursor <= left + w - 12);
                }
            }
        }
    }

    @Test
    void shortCallsMatchTheReviewedTimingsInClientTicks() {
        row(Cue.WELCOME, Form.KITTEN, "喵~ 我叫拿铁！|刚才跳得高不高？", Tone.HELLO, 3, 18, 24, 32);
        row(Cue.GROW, Form.COMPANION, "快看！|我是不是长高了？", Tone.GROW, 3, 10, 16, 24);
        row(Cue.PET, Form.COMPANION, "喵~ 再摸一会儿嘛。", Tone.PET, 4, 11, 21);
        row(Cue.WORRY, Form.COMPANION, "吓我一跳……", Tone.WORRY, 3, 15);
    }

    private static void row(Cue cue, Form form, String text, Tone call, int... beats) {
        LatteBubbleTiming timing = new LatteBubbleTiming(cue, form, cue == Cue.WORRY, text);
        assertSame(Tone.OPEN, timing.sound(0, 80));
        int seen = 0;
        for (int t = 1; t < timing.length(); t++) {
            Tone tone = timing.sound(t, 80);
            if (tone == null) continue;
            assertEquals(beats[seen], t, text);
            assertSame(seen == 0 ? call : seen == beats.length - 1 ? Tone.END : Tone.TYPE, tone, text);
            if (tone.meow()) assertNull(timing.sound(t, 79));
            else assertSame(tone, timing.sound(t, 0));
            seen++;
        }
        assertEquals(beats.length, seen);
    }

    @Test
    void instantRescueOnlyPopsOnceAndChatNeverAddsACall() {
        for (Form form : Form.values()) {
            LatteBubbleTiming timing = new LatteBubbleTiming(Cue.RESCUE, form, false, "接住！");
            assertEquals(3, timing.letters(0));
            assertEquals(29, timing.length());
            assertSame(Tone.ALERT, timing.sound(0, 80));
            for (int t = 1; t < timing.length(); t++) assertNull(timing.sound(t, 80));
            LatteBubbleTiming chat = new LatteBubbleTiming(Cue.TALK, form, false, "喵~|听得见。");
            assertEquals(0, chat.letters(0));
            assertEquals(6, chat.letters(chat.length() - 1));
            for (int t = 0; t < chat.length(); t++) {
                Tone tone = chat.sound(t, 80);
                assertTrue(tone == null || !tone.meow());
            }
        }
        assertEquals(.25F * .73F, Tone.ALERT.volume);
        assertEquals(1.09F, Tone.ALERT.pitch);
    }

    @Test
    void longAndShortLocalizationsRespectTheCallAndNeverProduceMoreThanTwoTaps() {
        assertEquals(80, LatteBubbleTiming.COOLDOWN);
        assertEquals(.25F, Tone.OPEN.volume);
        assertEquals(.25F, Tone.TYPE.volume);
        assertEquals(.25F, Tone.END.volume);
        for (Cue cue : Cue.values()) {
            for (Form form : Form.values()) {
                for (String text : new String[] { "嗯", "I looked back.|There you were.", "……🐾，你呀！|谁让你停了？" }) {
                    LatteBubbleTiming timing = new LatteBubbleTiming(cue, form, false, text);
                    int taps = 0, lastTap = -6, calls = 0;
                    double clear = 0;
                    String shown = text.replace("|", "");
                    for (int t = 0; t < timing.length(); t++) {
                        int n = timing.letters(t);
                        if (n != 0) assertFalse(Character.isHighSurrogate(shown.charAt(n - 1)));
                        Tone tone = timing.sound(t, 80);
                        if (tone == null) continue;
                        if (tone.meow()) {
                            clear = t * 50 + tone.duration + 90;
                            calls++;
                        } else if (tone == Tone.TYPE || tone == Tone.END) {
                            assertTrue(t * 50 >= clear);
                            if (tone == Tone.TYPE) {
                                assertTrue(t * 50 > 225 && t - lastTap >= 6);
                                lastTap = t;
                                taps++;
                            }
                        }
                    }
                    boolean paired = cue == Cue.WELCOME
                        || form == Form.COMPANION && (cue == Cue.PET || cue == Cue.GROW);
                    assertEquals(paired ? 1 : 0, calls);
                    assertTrue(taps <= 2);
                    assertEquals(shown.length(), timing.letters(timing.length() - 1));
                }
            }
        }
    }
}

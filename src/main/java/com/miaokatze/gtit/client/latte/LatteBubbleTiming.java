// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteGrowth.Form;

/** One caption, timed once in milliseconds and rounded to the nearest client tick. */
final class LatteBubbleTiming {

    static final int COOLDOWN = 80;

    enum Tone {

        // The three OGGs already contain the reviewed open/type/end gains of .62/.57/.49.
        OPEN("open", 1F, 1F, 0, 0),
        ALERT("open", 1.09F, .73F, 0, 0),
        TYPE("type", 1F, 1F, 0, 0),
        END("end", 1F, 1F, 0, 0),
        HELLO("hello", 1F, 1F, 152, 346),
        GROW("bright", 1F, .93F, 144, 218),
        PET("pet", 1F, 1F, 218, 202),
        WORRY("worry", 1F, 1F, 141, 292);

        final String clip;
        final float pitch;
        final float volume;
        final int start;
        final double duration;

        Tone(String clip, float pitch, float gain, int start, int milliseconds) {
            this.clip = clip;
            this.pitch = pitch;
            this.volume = .25F * gain;
            this.start = start;
            this.duration = milliseconds / (double) pitch;
        }

        boolean meow() {
            return duration > 0;
        }
    }

    private final int[] visible;
    private final Tone[] sounds;
    private final Tone reply;

    static boolean bookCue(Cue cue) {
        return switch (cue) {
            case PET, FEED, SATED, FOLLOW, STAY, MEMORY, COFFEE, TALK, FLOWER, FEATHER, THREAD, AROMA, BELL, SPARKLE, READING, OUTING, TICKING, ROD, BALL, CIRCUIT, GROW, APPEARANCE, WAVE, SPECIAL, WORRY, RESCUE -> true;
            default -> false;
        };
    }

    static Form lineForm(Cue cue, Form appearance, Form stage) {
        // A growth line marks the new stage even when a favourite look is pinned.
        return bookCue(cue) && cue != Cue.GROW ? appearance : stage;
    }

    static boolean instant(Cue cue) {
        return cue == Cue.RESCUE;
    }

    private static Tone call(Cue cue, Form form, boolean stay) {
        return switch (cue) {
            case WELCOME -> Tone.HELLO;
            case PET -> form == Form.COMPANION ? Tone.PET : null;
            case GROW -> form == Form.COMPANION ? Tone.GROW : null;
            case WORRY -> stay ? Tone.WORRY : null;
            default -> null;
        };
    }

    LatteBubbleTiming(Cue cue, Form form, boolean stay, String text) {
        boolean fast = instant(cue);
        Tone call = call(cue, form, stay);
        reply = call == null ? Tone.OPEN : call;
        double meowEnd = call == null ? 0 : call.start + call.duration;
        // Leave 90 ms clear even if rounding moved the actual meow later than its authored onset.
        int clear = call == null ? 0 : tick(call.start) + (int) Math.ceil((call.duration + 90) / 50);
        int total = fast ? 0 : 86;
        int first = -1, second = -1;
        int[] starts = new int[text.length()];
        int count = 0;
        for (int i = 0; i < text.length();) {
            int ch = text.codePointAt(i);
            int size = Character.charCount(ch);
            i += size;
            if (ch == '|') {
                if (!fast) total += 164;
                continue;
            }
            // drawString uses UTF-16 offsets. Never reveal half a surrogate pair.
            for (int j = 0; j < size; j++) starts[count++] = tick(total);
            if (fast) continue;
            boolean stop = "，。！、？　…~ ".indexOf(ch) >= 0;
            if (!stop && total > Math.max(meowEnd + 90, 225)) {
                if (first < 0) first = total;
                else if (second < 0 && total - first > 260) second = total;
            }
            total += ch == '…' ? 138 : stop ? 124 : 58;
        }
        int read = tick(Math.max(total + 1250, Math.max(meowEnd + 680, fast ? 1450 : 2250)));
        visible = new int[read];
        sounds = new Tone[read];
        for (int t = 0, n = 0; t < read; t++) {
            while (n < count && starts[n] <= t) n++;
            visible[t] = n;
        }
        sounds[0] = fast ? Tone.ALERT : Tone.OPEN;
        if (fast) return;
        if (call != null) sounds[tick(call.start)] = call;
        if (first >= 0) {
            int at = Math.max(tick(first), clear);
            sounds[at] = Tone.TYPE;
            if (second >= 0) sounds[Math.max(tick(second), at + 6)] = Tone.TYPE;
        }
        sounds[Math.max(tick(total + 178), clear)] = Tone.END;
    }

    private static int tick(double milliseconds) {
        return (int) Math.round(milliseconds / 50);
    }

    int length() {
        return visible.length;
    }

    int letters(int age) {
        return visible[age];
    }

    /** Give each phrase its own beat in the space between the ears and the tabs. */
    int bookLine(int age, int lines) {
        return lines == 1 || age < Math.min(26, length() / 2) ? 0 : 1;
    }

    Tone bookSound(int age, int sinceMeow) {
        Tone tone = sound(age, sinceMeow);
        return tone == reply ? tone : null;
    }

    /** Keep the full sound sequence for the two milestones. Everyday gestures get at most one short sound. */
    Tone replySound(Cue cue, boolean book, int age, int sinceMeow) {
        if (instant(cue) || !book && (cue == Cue.WELCOME || cue == Cue.GROW)) return sound(age, sinceMeow);
        return bookSound(age, sinceMeow);
    }

    Tone sound(int age, int sinceMeow) {
        Tone tone = sounds[age];
        return tone != null && tone.meow() && sinceMeow < COOLDOWN ? null : tone;
    }
}

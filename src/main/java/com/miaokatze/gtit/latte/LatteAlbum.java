// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.Arrays;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

/** One permanent first outing and thirty recent entries. Immutable so a queued view cannot change under Netty. */
final class LatteAlbum {

    static final int PAGES = 31;
    static final int KEEPSAKES = 24;
    static final LatteAlbum EMPTY = new LatteAlbum(new int[0]);
    private static final Form[] FORMS = Form.values();
    // Each page stores its last lifetime memory number and an activity/role/focus snapshot. No wall clock or position.
    private static final int DOUBLE = 1 << 9;
    // Four original event bits precede the fixed form/focus/count fields. New details use the free high bits.
    private static final int ORIGINAL = 0xF;
    private static final int EXTRA = LatteGrowth.EVENTS & ~ORIGINAL;
    private static final int SHIFT = 6;
    private static final int FIELDS = ((DOUBLE << 1) - 1) | (EXTRA << SHIFT);
    private final int[] pages;

    private LatteAlbum(int[] data) {
        pages = data;
    }

    int size() {
        return pages.length / 2;
    }

    int number(int i) {
        return pages[i * 2];
    }

    private int code(int i) {
        return pages[i * 2 + 1];
    }

    int events(int i) {
        return (code(i) & ORIGINAL) | ((code(i) >>> SHIFT) & EXTRA);
    }

    Form form(int i) {
        return FORMS[(code(i) >>> 4) & 7];
    }

    int focus(int i) {
        return (code(i) >>> 7) & 3;
    }

    int count(int i) {
        return (code(i) & DOUBLE) == 0 ? 1 : 2;
    }

    int line(int i) {
        int mask = events(i);
        // Never refer to a pat if playing was the only way she got attention.
        int scene;
        boolean meal = (mask & LatteGrowth.MEAL) != 0;
        if ((mask & LatteGrowth.HOME) != 0) scene = 10;
        else if ((mask & LatteGrowth.CRAFT) != 0) scene = 11;
        else if ((mask & LatteGrowth.COFFEE) != 0) scene = 12;
        else if ((mask & LatteGrowth.REPLY) != 0) scene = 13;
        else if ((mask & LatteGrowth.CATCH) != 0) scene = meal ? 7 : 6;
        else if ((mask & LatteGrowth.PLAY) != 0 && (mask & LatteGrowth.PET) == 0) scene = meal ? 8 : 9;
        else if ((mask & LatteGrowth.HELP) != 0) scene = meal ? 5 : 4;
        else if ((mask & LatteGrowth.JOURNEY) != 0) scene = meal ? 3 : 2;
        else scene = form(i) == Form.KITTEN ? 0 : 1;
        return scene * 2 + ((number(i) - count(i)) & 1);
    }

    LatteAlbum append(int number, int count, int events, Form form, int focus) {
        if (size() > 0 && number <= number(size() - 1)) return this;
        int kind = (events & ORIGINAL) | (events & EXTRA) << SHIFT | form.ordinal() << 4 | focus << 7;
        int[] next = Arrays.copyOf(pages, Math.min(PAGES * 2, pages.length + 2));
        if (size() == PAGES) System.arraycopy(pages, 4, next, 2, pages.length - 4);
        next[next.length - 2] = number;
        next[next.length - 1] = kind | (count == 2 ? DOUBLE : 0);
        return new LatteAlbum(next);
    }

    // A double page counts as two paid hours. Missing legacy pages never fill gaps.
    int[] habits() {
        int[] counts = new int[LatteWishes.HABITS.length];
        for (int i = size() - 1, left = 30; i >= 0 && left > 0; i--) {
            int weight = Math.min(left, count(i));
            for (int j = 0; j < counts.length; j++) if ((events(i) & LatteWishes.HABITS[j]) != 0) counts[j] += weight;
            left -= weight;
        }
        int[] top = { -1, -1 };
        for (int j = 0; j < counts.length; j++) {
            if (counts[j] == 0) continue;
            if (top[0] < 0 || counts[j] > counts[top[0]]) {
                top[1] = top[0];
                top[0] = j;
            } else if (top[1] < 0 || counts[j] > counts[top[1]]) top[1] = j;
        }
        return top;
    }

    int index(int number) {
        for (int i = 0; i < size(); i++) if (number(i) == number) return i;
        return -1;
    }

    LatteAlbum remove(int number) {
        int at = index(number);
        if (at < 0) return this;
        int[] next = Arrays.copyOf(pages, pages.length - 2);
        System.arraycopy(pages, at * 2 + 2, next, at * 2, next.length - at * 2);
        return new LatteAlbum(next);
    }

    LatteAlbum save(LatteAlbum source, int number) {
        int from = source.index(number);
        if (from < 0 || size() >= KEEPSAKES || index(number) >= 0) return this;
        int at = 0;
        while (at < size() && number(at) < number) at++;
        int[] next = Arrays.copyOf(pages, pages.length + 2);
        System.arraycopy(pages, at * 2, next, at * 2 + 2, pages.length - at * 2);
        System.arraycopy(source.pages, from * 2, next, at * 2, 2);
        return new LatteAlbum(next);
    }

    boolean canComplete(int memories, int events) {
        int i = size() - 1;
        return i >= 0 && number(i) == memories && count(i) == 1 && events(i) == events;
    }

    /** Extend even the first page in place in the new snapshot. Its original scene and wording stay the same. */
    LatteAlbum complete() {
        int[] next = pages.clone();
        next[next.length - 2]++;
        next[next.length - 1] |= DOUBLE;
        return new LatteAlbum(next);
    }

    int[] encoded() {
        return pages.clone();
    }

    static LatteAlbum read(int[] data, int memories) {
        if (data.length == 0 || data.length > PAGES * 2 || (data.length & 1) != 0) return EMPTY;
        LatteAlbum album = new LatteAlbum(data.clone());
        int previous = 0;
        for (int i = 0; i < album.size(); i++) {
            int bits = album.code(i);
            if ((bits & ~FIELDS) != 0 || (bits >>> 4 & 7) >= FORMS.length
                || album.number(i) > memories
                || (long) album.number(i) - album.count(i) < previous
                || !LatteGrowth.enoughActivities(album.events(i))) return EMPTY;
            previous = album.number(i);
        }
        return album;
    }
}

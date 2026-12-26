// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

/** Only animation rows are retained. Both projections sample the same contact. */
final class LatteGesture {

    static final int LEFT = 9, RIGHT = 10, KEY = 11, OTHER = 12, BOTH = 13, ROLL = 14;
    static final int ENTER = 16, SPACE = 17, SHIFT_LEFT = 18, SHIFT_RIGHT = 19;
    static final float CONTACT = 2F / 7;
    private static final float REBOUND = 3F / 7;

    private long start, lift, impact;
    private int active, queued, held, landed;
    private boolean heard;
    private boolean alternate;
    private boolean demo;
    float phase;

    void reset() {
        active = queued = held = landed = 0;
        heard = false;
        phase = 0;
    }

    int row() {
        return active;
    }

    static boolean keyboard(int row) {
        return row == KEY || row == OTHER || special(row);
    }

    private static boolean special(int row) {
        return row >= ENTER && row <= SHIFT_RIGHT;
    }

    boolean holding() {
        return held != 0;
    }

    boolean showImpact(long now) {
        return !special(active) || heard && now >= impact && now - impact < 105_000_000L;
    }

    boolean held(int row) {
        return special(row) && (held & 1 << row) != 0;
    }

    boolean hold(int row, long now) {
        if (!special(row) || held(row)) return false;
        held |= 1 << row;
        play(row, now, false);
        return true;
    }

    void release(int row, long now) {
        if (!held(row)) return;
        held &= ~(1 << row);
        landed &= held;
        if (active != row) return;
        if (holding()) {
            // A second Shift may still be down. It may not have had a frame to land yet.
            active = Integer.numberOfTrailingZeros(held);
            heard = (landed & 1 << active) != 0;
            phase = heard ? CONTACT : 0;
        } else lift = Math.max(lift, now);
    }

    void key(long now, boolean preview) {
        if (holding()) return;
        alternate = !alternate;
        begin(alternate ? KEY : OTHER, now, preview);
    }

    void begin(int row, long now, boolean preview) {
        if (holding()) return;
        // A quick second key may follow the impact. A stream of keys cannot keep rewinding the lift.
        if (!preview && !special(active)
            && active != 0
            && now >= start
            && (now - start < 110_000_000L || (!heard && active != ROLL && now - start < 260_000_000L))) {
            if (active != ROLL || row == ROLL) {
                if (row != ROLL) queued = row;
                return;
            }
        }
        play(row, now, preview);
    }

    private void play(int row, long now, boolean preview) {
        active = row;
        start = now;
        lift = now + (preview ? 141_000_000L : 89_000_000L);
        queued = 0;
        heard = false;
        phase = 0;
        demo = preview;
    }

    /** Returns the sound cue once, even if the HUD and the pointer are both drawn this frame. */
    int sample(long now) {
        if (active == 0) return 0;
        double ms = (now - start) / 1_000_000D;
        boolean keycap = special(active);
        if (ms < 0 || (keycap ? !holding() && now - lift >= 650_000_000L : ms >= 650)) {
            reset();
            return 0;
        }
        // Even a slow frame must show the strike and its sound together before the next lift.
        if (!heard && active != ROLL && ms >= 60 && (keycap || ms < (demo ? 426 : 269))) {
            heard = true;
            impact = now;
            phase = CONTACT;
            if (holding()) landed |= 1 << active;
            if (keycap) lift = Math.max(lift, now);
            return active;
        }
        if (queued != 0 && ms >= 110 && ms < 260) {
            begin(queued, now, false);
            return 0;
        }
        if (active == ROLL) phase = (float) (ms / 482);
        else if (!heard && ms < 60) phase = (float) (ms * CONTACT / 60);
        else if (holding() || now <= lift) phase = CONTACT;
        else {
            // A brief tap can arrive entirely between two frames. Show the spring at least once.
            float next = CONTACT + (float) ((now - lift) * (1D - CONTACT) / (demo ? 285_000_000L : 180_000_000L));
            phase = keycap && phase < REBOUND && next > REBOUND ? REBOUND : next;
        }
        if (phase >= 1) reset();
        return 0;
    }

    static int cutoff(int row, float phase, int height) {
        if (!keyboard(row)) return 0;
        double t = phase * 7;
        double push = smooth((t - 1.15) / .85) * (1 - smooth(t - 2));
        double spring = smooth(t - 2) * (1 - smooth(t - 3));
        double hidden = (47 - 8 * push + 1.8 * spring) * smooth(Math.min(t / .63, (7 - t) / .81));
        return (int) Math.round(height * hidden / LatteProjection.SIZE);
    }

    private static double smooth(double x) {
        double t = Math.max(0, Math.min(1, x));
        return t * t * (3 - 2 * t);
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

/** One live button owns the stroke until release. Both projections sample the same contact. */
final class LatteGesture {

    static final int LEFT = 9, RIGHT = 10, KEY = 11, OTHER = 12, BOTH = 13, ROLL = 14;
    static final int ENTER = 16, SPACE = 17, SHIFT_LEFT = 18, SHIFT_RIGHT = 19;
    static final int FLANK_LEFT = 20, FLANK_RIGHT = 21, FLANKS = 22, DRAG = 23;
    static final int PERCH_LEFT = 24, PERCH_RIGHT = 25, NAP_LEFT = 26, NAP_RIGHT = 27;
    static final int WASH = 28, SIT = 29, LIE = 30, RISE = 31, WALK = 32;
    static final int STALK = 33, PAT = 34, PET = 35;
    static final float CONTACT = 2F / 7;
    private static final float REBOUND = 3F / 7;

    private long start, lift, impact;
    private int active, queued, owner, legend;
    private boolean reverse, sustained;
    private boolean heard;
    private boolean alternate;
    private boolean demo;
    float phase;

    void reset() {
        active = queued = owner = legend = 0;
        reverse = false;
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
        return owner != 0;
    }

    boolean showImpact(long now) {
        return heard && now >= impact && now - impact < 105_000_000L;
    }

    float accent(long now) {
        return CONTACT + (float) Math.min(4D / 7, Math.max(0, now - impact) * 4D / 735_000_000L);
    }

    static boolean flank(int row) {
        return row >= FLANK_LEFT && row <= FLANKS;
    }

    static boolean paw(int row) {
        return row == LEFT || row == RIGHT || row == BOTH || flank(row) || row >= PERCH_LEFT && row <= NAP_RIGHT;
    }

    static boolean right(int row) {
        return row == RIGHT || row == FLANK_RIGHT || row == PERCH_RIGHT || row == NAP_RIGHT;
    }

    static int button(int index, int rest) {
        return switch (index) {
            case 0, 1 -> (rest == 15 ? NAP_LEFT : rest == 0 ? PERCH_LEFT : LEFT) + index;
            case 2 -> FLANKS;
            case 3 -> FLANK_LEFT;
            case 4 -> FLANK_RIGHT;
            default -> 0;
        };
    }

    int owner() {
        return owner;
    }

    boolean held(int row) {
        return holding() && active == row;
    }

    int legend() {
        return legend;
    }

    boolean hold(int row, long now) {
        if (!special(row) || !down(row, row, now)) return false;
        legend = 0;
        return true;
    }

    // Positive tokens are physical LWJGL positions, negative tokens are mouse buttons.
    // Keep just the current token to match its release, never a stack of earlier keys.
    boolean down(int token, int row, long now) {
        if (token == 0 || token == owner) return false;
        if (row == 0) {
            alternate = !alternate;
            row = alternate ? KEY : OTHER;
        }
        // Rapid typing may change the cap several times during a single lift.
        // Keep its deadline. Only the newest key can land or release.
        boolean approach = keyboard(active) && keyboard(row) && !heard && now >= start && now - start < 105_000_000L;
        owner = token;
        reverse = false;
        play(row, approach ? start : now, false);
        // A quick tap may already be up by the first draw. Retain only the print
        // on this one cap until it leaves the screen or another pose replaces it.
        if (token > 0 && keyboard(row)) legend = token;
        return true;
    }

    void release(int token, long now) {
        if (owner != token || token == 0) return;
        owner = 0;
        lift = Math.max(lift, now);
    }

    boolean wheel(int sign, long now) {
        if (sign == 0 || active == ROLL && reverse == (sign < 0)) return false;
        owner = 0;
        reverse = sign < 0;
        play(ROLL, now, false);
        return true;
    }

    /** A burst of wheel ticks shares the current lift. Reversing selects the other paw without delaying impact. */
    boolean flick(int row, long now) {
        boolean lifting = !sustained && !heard
            && (active == FLANK_LEFT || active == FLANK_RIGHT)
            && now >= start
            && now - start < 110_000_000L;
        if (lifting && active == row) return false;
        owner = 0;
        reverse = false;
        play(row, lifting ? start : now, false);
        return true;
    }

    double progress() {
        return active == ROLL && reverse ? 1 - phase : phase;
    }

    void previewKey(int code, long now) {
        int row = LatteCursorKeys.gesture(code);
        if (row == 0) key(now, true);
        else begin(row, now, true);
        legend = code;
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
        legend = 0;
        start = now;
        lift = now + (preview ? 141_000_000L : 89_000_000L);
        queued = 0;
        heard = false;
        phase = 0;
        demo = preview;
        sustained = holding() || special(row);
    }

    boolean winding() {
        return demo && (active == STALK || active == PAT && !heard);
    }

    /** Only the handbook asks for these deliberate, interruptible interactions. */
    private int inspect(double ms, long now) {
        if (ms < 0 || ms >= (active == PET ? 1620 : 1180)) {
            reset();
        } else if (active == PET) {
            phase = (float) (ms / 1620);
        } else if (ms < 500) {
            phase = (float) (ms / 1160);
        } else {
            active = PAT;
            phase = (float) ((ms - 500) / 680);
            if (!heard && ms >= 720) {
                heard = true;
                impact = now;
                return PAT;
            }
        }
        return 0;
    }

    /** Returns the sound cue once, even if the HUD and the pointer are both drawn this frame. */
    int sample(long now) {
        if (active == 0) return 0;
        double ms = (now - start) / 1_000_000D;
        if (demo && (active == STALK || active == PAT || active == PET)) return inspect(ms, now);
        if (ms < 0 || (sustained ? !holding() && now - lift >= 650_000_000L : ms >= 650)) {
            reset();
            return 0;
        }
        // Even a slow frame must show the strike and its sound together before the next lift.
        if (!heard && active != ROLL && ms >= 60 && (sustained || ms < (demo ? 426 : 269))) {
            heard = true;
            impact = now;
            phase = CONTACT;
            if (sustained) lift = Math.max(lift, now);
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
            phase = sustained && phase < REBOUND && next > REBOUND ? REBOUND : next;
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

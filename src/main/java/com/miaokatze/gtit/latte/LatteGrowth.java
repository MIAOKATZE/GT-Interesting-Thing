// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.Locale;

/** Server progression, independent of the transient body. Retired form ids 3-4 and trial ids 2-5 stay reserved. */
public final class LatteGrowth {

    public enum Form {

        KITTEN,
        COMPANION,
        SOLDIER;

        public String key() {
            return "gtit.latte.form." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Trial {

        NONE,
        DUET;

        public boolean duelling() {
            return this == DUET;
        }

        public boolean busy() {
            return duelling();
        }
    }

    public static final int MAX = 100;
    public static final int MAX_BOND = 200;
    public static final int TABBY_HP = 600;
    public static final int NO_CLUE = Integer.MIN_VALUE;

    // Quarter-seconds of active company. A bell adds one unit per second, so switching it cannot cash in past time.
    static final int HEART_UNITS = 60 * 60 * 4;
    static final int PET = 1;
    static final int MEAL = 2;
    public static final int JOURNEY = 4;
    public static final int HELP = 8;
    static final int PLAY = 16;
    static final int CATCH = 32;
    static final int REPLY = 64;
    static final int CRAFT = 128;
    static final int HOME = 256;
    static final int COFFEE = 512;
    static final int ATTENTION = PET | PLAY | REPLY;
    static final int SHARING = MEAL | COFFEE;
    static final int OUTING = JOURNEY | HELP | CATCH | CRAFT | HOME;
    static final int EVENTS = ATTENTION | SHARING | OUTING;
    private static final Form[] FORMS = Form.values();
    static final int ALL = (1 << FORMS.length) - 1;

    int bond = 50;
    int mood = 50;
    int experience;
    int journey;
    int care;
    int lastMemory;
    boolean pending;
    int memories;
    LatteAlbum album = LatteAlbum.EMPTY;
    int power;
    int guard;
    int agility;
    int progress;
    int focus;
    int unlocked = 1;
    int pinned = -1;
    Form training = Form.KITTEN;
    Trial trial = Trial.NONE;
    int health;
    int targetX = NO_CLUE;
    int targetZ = NO_CLUE;

    public Form form() {
        return training;
    }

    public Form appearance() {
        return pinned >= 0 && pinned < FORMS.length && unlocked(FORMS[pinned]) ? FORMS[pinned] : form();
    }

    public Trial trial() {
        return trial;
    }

    public int bond() {
        return bond;
    }

    public int total() {
        return power + guard + agility;
    }

    public boolean experienced() {
        return training == Form.SOLDIER;
    }

    public boolean ready() {
        return !trial.busy();
    }

    static int bit(Form path) {
        return 1 << path.ordinal();
    }

    public boolean unlocked(Form path) {
        return (unlocked & bit(path)) != 0;
    }

    static int xpPerMemory(Form form) {
        return form == Form.KITTEN ? 10 : 5;
    }

    boolean canChange(Form path) {
        if (trial.busy() || path == null || path == training || path == Form.KITTEN) return false;
        if (training == Form.KITTEN && path != Form.COMPANION) return false;
        return unlocked(path) || experience >= MAX;
    }

    /** Called only after the owner and all required ingredients have been checked in one server action. */
    boolean change(Form path) {
        if (!canChange(path)) return false;
        if (!unlocked(path)) {
            experience = 0;
            // Banked time and unspent activities belong to the owner. Only the paid story ends here.
            pending = false;
        }
        unlocked |= bit(path);
        training = path;
        return true;
    }

    boolean pin(int ordinal) {
        if (trial.busy() || ordinal == pinned || ordinal < -1 || ordinal >= FORMS.length) return false;
        if (ordinal >= 0 && !unlocked(FORMS[ordinal])) return false;
        pinned = ordinal;
        return true;
    }

    boolean trained() {
        return unlocked(Form.SOLDIER);
    }

    int protectionTicks() {
        return 200 + guard / 5;
    }

    // At full attributes the diary still turns pages. No bank grows once the diary counter is exhausted.
    boolean recording() {
        return memories < Integer.MAX_VALUE;
    }

    boolean affection(int delta) {
        int old = bond;
        bond = (int) Math.max(0L, Math.min(MAX_BOND, (long) bond + delta));
        return bond != old;
    }

    int minutes() {
        return progress / (60 * 4);
    }

    /** A valid full bank waits for an activity. Older saves with both conditions met settle on the next second. */
    boolean clockRunning() {
        return progress < 2 * HEART_UNITS || enoughActivities(care);
    }

    /** Time and experiences can arrive in either order. Neither expires at midnight or on logout. */
    boolean accompany(boolean bell) {
        if (trial.busy() || !recording()) return false;
        progress = Math.min(2 * HEART_UNITS, progress + (bell ? 5 : 4));
        return settle();
    }

    boolean remember(int event) {
        if (trial.busy() || !recording()
            || (care & event) != 0
            || Integer.bitCount(event & EVENTS) != 1
            || (event & ~EVENTS) != 0) return false;
        care |= event;
        return enoughActivities(care) && settle();
    }

    /** Keep the detail in the diary, but count a whole family of activities just once. */
    static boolean enoughActivities(int events) {
        return activityCount(events) >= 2;
    }

    static int activityCount(int events) {
        return ((events & ATTENTION) == 0 ? 0 : 1) + ((events & SHARING) == 0 ? 0 : 1)
            + ((events & OUTING) == 0 ? 0 : 1);
    }

    static int readEvents(int mask) {
        return (mask & ~EVENTS) == 0 ? mask : 0;
    }

    private boolean settle() {
        if (progress < HEART_UNITS) return false;
        boolean fresh = enoughActivities(care);
        if (!fresh && !pending) return false;
        int hours = progress / HEART_UNITS;
        progress %= HEART_UNITS;
        int added = Math.min(Integer.MAX_VALUE - memories, hours);
        memories += added;
        // A new pair supersedes any unused second hour. A partial pair survives a continuation.
        // There is only one open story, and the clock always pays before any points are granted.
        pending = fresh && hours == 1 && recording();
        if (fresh) {
            lastMemory = care;
            care = 0;
            album = album.append(memories, added, lastMemory, form(), focus);
        } else {
            album = album.complete();
        }
        if (!trained()) experience = clip(experience + xpPerMemory(training) * hours);
        affection(hours * ((lastMemory & HELP) != 0 ? 2 : 1));
        for (int i = 0; i < hours; i++) trainOnce();
        return true;
    }

    /** Spend six points per memory. Recheck the weakest stat after each spare point, even in a double payout. */
    private void trainOnce() {
        int target = Math.min(3 * MAX, total() + 6);
        int base = focus == 0 ? 2 : 1;
        power = clip(power + (focus == 1 ? 4 : base));
        guard = clip(guard + (focus == 2 ? 4 : base));
        agility = clip(agility + (focus == 3 ? 4 : base));
        while (total() < target) {
            // Break ties in handbook order.
            if (power <= guard && power <= agility) power++;
            else if (guard <= agility) guard++;
            else agility++;
        }
    }

    public boolean start(int x, int z) {
        if (x == NO_CLUE || z == NO_CLUE || !ready()) return false;
        targetX = x;
        targetZ = z;
        trial = Trial.DUET;
        health = TABBY_HP;
        return true;
    }

    /** The encounter validates the attacker. Either partner can finish, with no progression or loot attached. */
    public boolean hit(float damage) {
        if (!trial.duelling() || !(damage > 0) || !Float.isFinite(damage)) return false;
        health -= Math.min(120, (int) Math.ceil(damage));
        if (health <= 0) withdraw();
        return true;
    }

    public boolean withdraw() {
        if (!trial.duelling()) return false;
        health = 0;
        trial = Trial.NONE;
        return true;
    }

    static int clip(int value) {
        return Math.max(0, Math.min(MAX, value));
    }

    static <E> E read(E[] list, int ordinal) {
        return ordinal >= 0 && ordinal < list.length ? list[ordinal] : list[0];
    }
}

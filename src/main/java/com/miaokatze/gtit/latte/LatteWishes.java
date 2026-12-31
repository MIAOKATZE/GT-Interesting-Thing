// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteGrowth.*;

import java.util.Random;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;

/** Only successful, owner-driven actions reveal tastes. No inventory or trade rewards. */
final class LatteWishes {

    private static final int QUIET = 2048;
    private static final int[] REQUESTS = { 0, PET, MEAL, PLAY, CRAFT, JOURNEY, COFFEE, CATCH, HOME, HELP, QUIET };
    static final int[] HABITS = { CRAFT, JOURNEY, HOME, CATCH, MEAL, COFFEE, HELP, PLAY };
    private static final Cue[] TOYS = { Cue.FEATHER, Cue.THREAD, Cue.BALL, Cue.FLOWER, Cue.READING, Cue.TICKING };
    private final long seed;
    private final int[] preference = new int[5];
    int known;
    int due;
    int wish;
    int completed;
    boolean accepted;
    private int quiet;
    private int deferred;

    LatteWishes(UUID owner) {
        seed = owner.getMostSignificantBits() ^ Long.rotateLeft(owner.getLeastSignificantBits(), 23);
        Random r = new Random(seed);
        preference[0] = r.nextInt(6);
        preference[1] = (preference[0] + 1 + r.nextInt(5)) % 6;
        preference[2] = r.nextInt(TOYS.length);
        preference[3] = r.nextInt(4);
        preference[4] = r.nextInt(HABITS.length);
        schedule(0);
    }

    static int toy(Cue cue) {
        for (int i = 0; i < TOYS.length; i++) if (cue == TOYS[i]) return i;
        return -1;
    }

    int revealed(int i) {
        return (known & (1 << i)) == 0 ? -1 : preference[i];
    }

    int discover(int event, int detail) {
        int flags = 0;
        if (event == MEAL) {
            if (detail == preference[0]) flags |= 1;
            if (detail == preference[1]) flags |= 2;
        }
        if (event == PLAY && detail == preference[2]) flags |= 4;
        if (event == COFFEE && detail == preference[3]) flags |= 8;
        if (event == HABITS[preference[4]]) flags |= 16;
        known |= flags;
        return flags;
    }

    private void schedule(int now) {
        due = now + 7200 + new Random(seed + now * 31L).nextInt(7201);
        wish = quiet = deferred = 0;
        accepted = false;
    }

    boolean choose(Action action, int token, int now) {
        if (wish == 0 || token != due) return false;
        switch (action) {
            case ACCEPT -> {
                if (accepted) return false;
                accepted = true;
                quiet = 0;
            }
            case LATER -> {
                deferred = wish;
                due = now + 900;
                wish = quiet = 0;
                accepted = false;
            }
            case SKIP -> schedule(now);
            default -> {
                return false;
            }
        }
        return true;
    }

    boolean tick(LatteSession s, LatteLife life) {
        if (wish == 0 && life.seconds >= due) {
            boolean brewer = s.bond.charm(LatteCharm.Kind.BREWER);
            boolean rod = s.owner.inventory.hasItem(Items.fishing_rod);
            offer(s.bond.stay, brewer, rod, s.growth.trained());
            return true;
        }
        if (accepted && REQUESTS[wish] == QUIET) {
            if (s.threat != null || s.busy() || !s.together() || s.owner.isSprinting()) quiet = 0;
            else if (++quiet >= 60) return finish(QUIET, life);
        }
        return false;
    }

    void offer(boolean stay, boolean brewer, boolean rod, boolean trained) {
        int picked = 0;
        Random r = new Random(seed + due);
        for (int i = 1, n = 0; i < REQUESTS.length; i++) {
            int event = REQUESTS[i];
            if (event == COFFEE && !brewer || event == CATCH && !rod
                || event == HOME && !stay
                || event == JOURNEY && stay
                || event == HELP && (!trained || stay)) continue;
            if (i == deferred) {
                picked = i;
                break;
            }
            if (r.nextInt(++n) == 0) picked = i;
        }
        wish = picked;
        deferred = 0;
    }

    boolean travelling() {
        return accepted && REQUESTS[wish] == JOURNEY;
    }

    boolean finish(int event, LatteLife life) {
        if (!accepted || wish == 0 || REQUESTS[wish] != event) return false;
        if (completed < Integer.MAX_VALUE) completed++;
        schedule(life.seconds);
        life.fulfilled();
        return true;
    }

    void write(NBTTagCompound n) {
        n.setInteger("Deferred", deferred);
        n.setInteger("Known", known);
        n.setInteger("Due", due);
        n.setInteger("Wish", wish);
        n.setBoolean("Accepted", accepted);
        n.setInteger("Done", completed);
    }

    void read(NBTTagCompound n, int now) {
        known = n.getInteger("Known") & 31;
        completed = Math.max(0, n.getInteger("Done"));
        int time = n.getInteger("Due");
        int id = n.getInteger("Wish");
        if (time < 1 || time > now + 14400 || id < 0 || id >= REQUESTS.length || id != 0 && time > now) {
            schedule(now);
            return;
        }
        due = time;
        wish = id;
        int later = n.getInteger("Deferred");
        deferred = id == 0 && later > 0 && later < REQUESTS.length ? later : 0;
        accepted = wish > 0 && n.getBoolean("Accepted");
    }
}

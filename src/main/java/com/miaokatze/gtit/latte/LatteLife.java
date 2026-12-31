// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

/** All timers use eligible owner seconds. Neither wall time nor a faster growth clock earns extra turns. */
final class LatteLife {

    static final int HIT = 1024;

    enum Feeling {
        NONE,
        CURIOUS,
        PROUD,
        WORRIED,
        RELIEVED,
        CONTENT,
        SLEEPY,
        PLAYFUL,
        SURPRISED
    }

    private final LatteGrowth growth;
    static final int ALL = (1 << 20) - 1;
    static final int STAY = 7;
    private static final int[] SCENES = { 0, LatteGrowth.PET, LatteGrowth.MEAL, LatteGrowth.JOURNEY, LatteGrowth.CATCH,
        LatteGrowth.CRAFT, LatteGrowth.HELP, 0, LatteGrowth.HOME, 0, 0, LatteGrowth.COFFEE };
    int milestones = 1;
    int personal, team, solo;
    private int nextFirst;
    LatteAlbum stars = LatteAlbum.EMPTY;

    void settled() {
        int last = growth.album.size() - 1;
        if (last >= 0 && growth.album.count(last) == 2 && stars.index(growth.memories - 1) >= 0)
            stars = stars.complete();
    }

    boolean star(boolean add, int number) {
        LatteAlbum before = stars;
        stars = add ? stars.save(growth.album, number) : stars.remove(number);
        return before != stars;
    }

    private static int scenes(int event) {
        int mask = 0;
        for (int i = 1; i < SCENES.length; i++) if ((event & SCENES[i]) != 0) mask |= 1 << i;
        return mask;
    }

    private int reached() {
        int found = 1;
        if (growth.unlocked(LatteGrowth.Form.COMPANION)) found |= 1 << 10;
        if (growth.trained()) found |= 1 << 14;
        if (growth.bond >= 100) found |= 1 << 15;
        if (growth.bond >= 150) found |= 1 << 16;
        if (growth.total() >= 300) found |= 1 << 17;
        if (growth.bond >= 200) found |= 1 << 18;
        if (seconds >= 360000) found |= 1 << 19;
        return found;
    }

    void restore(LatteLedger.Bond bond) {
        int seen = growth.care | growth.lastMemory;
        for (int i = 0; i < growth.album.size(); i++) seen |= growth.album.events(i);
        milestones |= scenes(seen) | reached() | gear(bond);
        if (bond.manualPost()) milestones |= 1 << STAY;
    }

    private int gear(LatteLedger.Bond bond) {
        int bits = bond.pack.capacity() > 9 ? 1 << 13 : 0;
        for (int i = 1; i <= 4; i++) if (bond.gear[i] == null) return bits;
        return bits | 1 << 12;
    }

    boolean refresh(LatteLedger.Bond bond) {
        int fresh = (reached() | gear(bond)) & ~milestones;
        if (fresh == 0) return false;
        milestones |= fresh;
        return true;
    }

    boolean first(int mask) {
        if ((mask & ~milestones) == 0) return false;
        milestones |= mask;
        if (seconds >= nextFirst) {
            growth.affection(1);
            nextFirst = seconds + 7200;
        }
        return true;
    }

    boolean technology(int tier, boolean shared) {
        if (tier < 1 || tier > 7) return false;
        int bit = 1 << (tier - 1);
        if (((shared ? team : solo) & bit) != 0) return false;
        if (shared) team |= bit;
        else solo |= bit;
        return true;
    }

    boolean hull(int meta) {
        if (meta < 11 || meta > 16) return false;
        int bit = 1 << (meta - 10);
        if ((personal & bit) != 0) return false;
        personal |= bit;
        return true;
    }

    final LatteWishes wishes;
    int seconds;
    private final int[] ready = new int[11];
    Feeling feeling = Feeling.NONE;
    private int until;

    LatteLife(UUID owner, LatteGrowth growth) {
        wishes = new LatteWishes(owner);
        this.growth = growth;
    }

    static int relation(int bond) {
        return bond >= 200 ? 6 : bond >= 150 ? 5 : bond >= 100 ? 4 : bond / 25;
    }

    static int mood(int value) {
        return Math.min(4, value / 20);
    }

    static int anniversary(int hours) {
        if (hours >= 500) return hours / 500 * 500;
        return hours >= 200 ? 200 : hours >= 100 ? 100 : hours >= 50 ? 50 : hours >= 25 ? 25 : hours >= 10 ? 10 : 0;
    }

    boolean second() {
        if (seconds >= Integer.MAX_VALUE - 86400) return false;
        seconds++;
        boolean changed = false;
        if (seconds % 3600 == 0 && anniversary(seconds / 3600) == seconds / 3600) {
            growth.affection(2);
            feel(Feeling.PROUD);
            changed = true;
        }
        if (seconds % 600 == 0 && growth.mood != 55) {
            growth.mood += Math.max(-2, Math.min(2, 55 - growth.mood));
            changed = true;
        }
        if (feeling != Feeling.NONE && seconds >= until) {
            feeling = Feeling.NONE;
            changed = true;
        }
        return changed;
    }

    void feel(Feeling next) {
        feeling = next;
        until = seconds + 25;
    }

    boolean event(int event, boolean favorite) {
        boolean fresh = first(scenes(event));
        int points, delay;
        switch (event) {
            case LatteGrowth.PET -> {
                points = 6;
                delay = 300;
            }
            case LatteGrowth.PLAY -> {
                points = 8;
                delay = 300;
            }
            case LatteGrowth.MEAL -> {
                points = favorite ? 10 : 5;
                delay = 600;
            }
            case LatteGrowth.COFFEE -> {
                points = 8;
                delay = 900;
            }
            case LatteGrowth.REPLY -> {
                points = 6;
                delay = 0;
            }
            case LatteGrowth.HOME -> {
                points = 10;
                delay = 1200;
            }
            case LatteGrowth.HELP -> {
                points = 8;
                delay = 600;
            }
            case LatteGrowth.CRAFT -> {
                points = 0;
                delay = 300;
            }
            case HIT -> {
                points = -6;
                delay = 600;
            }
            default -> {
                return fresh;
            }
        }
        int i = Integer.numberOfTrailingZeros(event);
        if (seconds < ready[i]) return fresh;
        ready[i] = seconds + delay;
        growth.mood = LatteGrowth.clip(growth.mood + points);
        feel(switch (event) {
            case LatteGrowth.CRAFT -> Feeling.CURIOUS;
            case LatteGrowth.HELP -> Feeling.PROUD;
            case LatteGrowth.PLAY -> Feeling.PLAYFUL;
            case LatteGrowth.HOME -> Feeling.RELIEVED;
            case HIT -> Feeling.WORRIED;
            default -> favorite ? Feeling.SURPRISED : Feeling.CONTENT;
        });
        return true;
    }

    void fulfilled() {
        growth.affection(1);
        growth.mood = LatteGrowth.clip(growth.mood + 6);
        feel(Feeling.PROUD);
    }

    boolean activity(int event, int detail) {
        int old = wishes.known;
        int favorite = wishes.discover(event, detail);
        boolean changed = event(event, (favorite & 15) != 0);
        return wishes.finish(event, this) || changed || old != wishes.known;
    }

    void rescue() {
        first(1 << 9);
        growth.mood = LatteGrowth.clip(growth.mood - 10);
        feel(Feeling.WORRIED);
    }

    NBTTagCompound write() {
        NBTTagCompound n = new NBTTagCompound();
        wishes.write(n);
        n.setInteger("Seconds", seconds);
        n.setInteger("Milestones", milestones);
        n.setInteger("NextFirst", nextFirst);
        n.setInteger("Crafted", personal);
        n.setInteger("Party", team);
        n.setInteger("Solo", solo);
        if (stars.size() > 0) n.setIntArray("Keepsakes", stars.encoded());
        n.setIntArray("Ready", ready.clone());
        return n;
    }

    void read(NBTTagCompound n) {
        seconds = Math.max(0, Math.min(Integer.MAX_VALUE - 86400, n.getInteger("Seconds")));
        wishes.read(n, seconds);
        milestones = 1 | (n.getInteger("Milestones") & ALL);
        nextFirst = Math.min(seconds + 7200, Math.max(0, n.getInteger("NextFirst")));
        personal = n.getInteger("Crafted") & 126;
        team = n.getInteger("Party") & 127;
        solo = n.getInteger("Solo") & 127;
        stars = LatteAlbum.read(n.getIntArray("Keepsakes"), growth.memories);
        if (stars.size() > LatteAlbum.KEEPSAKES) stars = LatteAlbum.EMPTY;
        int[] saved = n.getIntArray("Ready");
        for (int i = 0; i < ready.length; i++)
            ready[i] = i < saved.length ? Math.max(0, Math.min(seconds + 1200, saved[i])) : 0;
        feeling = Feeling.NONE;
    }
}

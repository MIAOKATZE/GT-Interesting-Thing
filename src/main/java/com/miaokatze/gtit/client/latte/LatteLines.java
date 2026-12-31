// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtit.latte.LatteCafe;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteGrowth;

/** Local replies use only gameplay cues. No player's messages or book contents are read. */
final class LatteLines {

    private static final String KEY = "gtit.latte.line.";
    private static final int TOPICS = Cue.values().length;
    private final int[] left = new int[TOPICS + Topic.values().length];
    private final int[] last = new int[left.length];
    private String lastTaste;
    private int celebration;
    private int recollection;

    void reset() {
        lastTaste = null;
        celebration = recollection = 0;
        java.util.Arrays.fill(left, 0);
        java.util.Arrays.fill(last, -1);
    }

    LatteLines() {
        reset();
    }

    /** Draw without replacement. No repeat at a shuffle boundary, even if a new bond tier just opened. */
    int choose(Cue cue, int count) {
        return choose(cue.ordinal(), count);
    }

    private int choose(int idx, int count) {
        int options = (1 << count) - 1;
        int available = left[idx] & options;
        if (available == 0) available = options;
        if (last[idx] >= 0 && Integer.bitCount(available) > 1) available &= ~(1 << last[idx]);
        int rank = ThreadLocalRandom.current()
            .nextInt(Integer.bitCount(available));
        int bits = available;
        for (int i = 0; i < rank; i++) bits &= bits - 1;
        int pick = Integer.numberOfTrailingZeros(bits);
        if ((left[idx] & options) == 0) left[idx] = options;
        left[idx] &= ~(1 << pick);
        return last[idx] = pick;
    }

    private static String taste(ItemStack stack) {
        if (stack == null) return null;
        LatteCafe.Kind snack = LatteCafe.kind(stack);
        if (snack != null && snack.nutrition() > 0) return snack.name()
            .toLowerCase(Locale.ROOT);
        Item item = stack.getItem();
        if (item == Items.fish || item == Items.cooked_fished) return "fish";
        if (item == Items.apple || item == Items.melon) return "fruit";
        if (item == Items.bread || item == Items.cookie) return "crumb";
        if (item == Items.mushroom_stew) return "soup";
        if (item == Items.cooked_chicken || item == Items.cooked_beef || item == Items.cooked_porkchop) return "roast";
        if (item == Items.carrot || item == Items.baked_potato) return "garden";
        return null;
    }

    /** Name a new treat on the first bite. Vary the reply on repeat servings. */
    boolean mentionTaste(String taste) {
        lastTaste = taste != null && !taste.equals(lastTaste) ? taste : null;
        return lastTaste != null;
    }

    String phrase(View view) {
        Cue cue = view.cue;
        String key = KEY + cue.name()
            .toLowerCase(Locale.ROOT);
        // Visual remarks refer to the hat and ears actually on screen, including a pinned look.
        int form = LatteBubbleTiming.lineForm(cue, view.appearance, view.form)
            .ordinal();
        switch (cue) {
            case TALK -> {
                if (view.topic != Topic.NONE) {
                    int pick = choose(TOPICS + view.topic.ordinal(), 3);
                    key = KEY + "after."
                        + view.topic.name()
                            .toLowerCase(Locale.ROOT)
                        + "."
                        + pick;
                    break;
                }
                int hours = view.reflection();
                if (hours > 0 && hours != celebration) {
                    celebration = hours;
                    key = KEY + "hours." + (hours > 1000 ? "more" : Integer.toString(hours));
                    break;
                }
                int memories = view.recollections();
                if (memories != 0 && ++recollection % 3 == 0) {
                    int rank = (recollection / 3 - 1) % Integer.bitCount(memories);
                    for (int i = 0; i < rank; i++) memories &= memories - 1;
                    key = KEY + "recall." + Integer.numberOfTrailingZeros(memories);
                    break;
                }
                int n = choose(cue, view.bond >= LatteGrowth.MAX_BOND ? 12 : view.bond >= LatteGrowth.MAX ? 10 : 8);
                if (n < 4) key += "." + form + "." + n;
                else if (n < 8) key += (view.together ? ".near." : ".away.") + (n - 4);
                else key += "." + form + "." + (n - 4);
            }
            case FLOWER, THREAD, FEATHER, AROMA, BELL, SPARKLE, READING, OUTING, TICKING, ROD, BALL, CIRCUIT -> key += "."
                + choose(cue, 3);
            case WORRY -> {
                key += view.together ? ".near." : ".away.";
                key += switch (choose(cue, 3)) {
                    case 0 -> Integer.toString(form);
                    case 1 -> "fright";
                    default -> "check";
                };
            }
            case FEED -> {
                String meal = taste(view.serving);
                if (mentionTaste(meal)) key = KEY + "taste." + meal;
                else if (choose(cue, 2) == 0 && StatCollector.canTranslate(key + "." + form)) key += "." + form;
            }
            case PET -> {
                int variation = choose(cue, view.bond >= LatteGrowth.MAX ? 4 : 3);
                if (variation == 3) key += ".close." + form;
                else if (variation > 0) key += ".purr." + form + "." + variation;
                else if (StatCollector.canTranslate(key + "." + form)) key += "." + form;
            }
            default -> {
                if (StatCollector.canTranslate(key + "." + form)) key += "." + form;
            }
        }
        return StatCollector.canTranslate(key) ? StatCollector.translateToLocal(key) : null;
    }
}

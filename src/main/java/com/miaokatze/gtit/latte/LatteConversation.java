// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;

/** One recent detail for the next conversation the owner starts. Never a queue, quest or reward. */
final class LatteConversation {

    private Topic thought = Topic.NONE;
    private long remembered;
    private long expires;
    private long apart = -1;
    private long next;
    private boolean greeted;
    private long lastGreeting;

    static boolean free(LattePose pose) {
        return switch (pose) {
            case IDLE, WALK, RUN, SEATED, DOZE, NAP, FISH, WATCH_FLOAT, HABIT, LISTEN -> true;
            default -> false;
        };
    }

    boolean begin(LattePose pose, long time) {
        if (time < next || !free(pose)) return false;
        next = time + 100;
        return true;
    }

    int delay(long now) {
        return (int) Math.min(100, Math.max(0, next - now));
    }

    /** Coming back to someone who stayed home feels different from walking across a room. */
    boolean distance(boolean together, boolean waiting, long now) {
        if (!together) {
            if (!waiting) apart = -1;
            else if (apart < 0 || now < apart) apart = now;
            return false;
        }
        boolean back = waiting && apart >= 0 && now - apart >= 20 * 60;
        apart = -1;
        if (!back || greeted && now >= lastGreeting && now - lastGreeting < 5 * 60 * 20) return false;
        greeted = true;
        lastGreeting = now;
        return remember(Topic.HOME, now);
    }

    void notice(Cue cue, long now) {
        Topic topic = switch (cue) {
            case FEED -> Topic.MEAL;
            case PET -> Topic.PET;
            case FLOWER -> Topic.FLOWER;
            case THREAD, FEATHER, BALL -> Topic.PLAY;
            case COFFEE -> Topic.COFFEE;
            case WORRY -> Topic.WORRY;
            case RESCUE -> Topic.RESCUE;
            case GROW -> Topic.GROW;
            default -> Topic.NONE;
        };
        if (topic != Topic.NONE) remember(topic, now);
    }

    boolean remember(Topic topic, long now) {
        if (topic == Topic.NONE
            || live(now) && (thought == Topic.RESCUE || thought == Topic.WORRY && topic != Topic.RESCUE
                || thought == Topic.GROW && topic != Topic.RESCUE && topic != Topic.WORRY))
            return false;
        thought = topic;
        remembered = now;
        expires = now + 20 * switch (topic) {
            case RESCUE, GROW -> 120;
            case HOME, WORRY, CATCH, FIND, FIGHT -> 60;
            default -> 25;
        };
        return true;
    }

    private boolean live(long now) {
        return thought != Topic.NONE && now >= remembered && now < expires;
    }

    /** Only a deliberate chat consumes the observation. Merely opening the book changes nothing. */
    Topic take(long now, LattePose pose, boolean together, boolean watching) {
        Topic topic = live(now) ? thought : Topic.NONE;
        thought = Topic.NONE;
        if (topic == Topic.RESCUE || topic == Topic.WORRY || topic == Topic.GROW) return topic;
        if (pose == LattePose.NAP || pose == LattePose.DOZE) return Topic.SLEEP;
        if (watching && together) return Topic.FLOAT;
        if (topic == Topic.HOME && !together) return Topic.NONE;
        return topic;
    }
}

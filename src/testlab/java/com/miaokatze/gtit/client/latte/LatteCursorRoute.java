// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.Locale;
import java.util.Properties;

import org.lwjgl.input.Keyboard;

/** Advance the production controller, without polling a device or writing the viewer's preferences. */
final class LatteCursorRoute {

    private static final long FRAME = 16_000_000L;
    static final String[] FRAMES = { "follow-kitten", "follow-regular", "follow-soldier", "follow-block", "ribbon",
        "peek-space", "brake", "jump-charge", "jump-flight", "jump-land", "dizzy", "laser", "scroll-forward",
        "scroll-reverse", "nuzzle", "edge-small", "edge-large", "chest-idle", "chest-open", "chest-drag",
        "chest-catch" };
    private final LatteCursorSettings defaults = new LatteCursorSettings(new Properties());
    private final int w, h;
    private final LatteCursorSession actor = new LatteCursorSession();
    private final LatteCursorPath path = actor.path;
    private final LatteChest chest = actor.chest;
    private int index, prize, events;
    private boolean blending;
    private long now;

    LatteCursorRoute(int width, int height, long start) {
        w = width;
        h = height;
        now = start;
    }

    private void start(int look, int percent, double x, double y) {
        actor.reset();
        LatteCursorSettings options = defaults.with("shape", look + 1)
            .with("size", percent);
        if ("ribbon".equals(FRAMES[index])) options = options.with("ribbon", true);
        if ("peek-space".equals(FRAMES[index])) options = options.toggleKey(Keyboard.KEY_SPACE, true);
        actor.step(w, h, x, y, now += FRAME, options, options.shape(0), false);
        if (actor.look != look || options.size != percent) throw new AssertionError("Incorrect replay settings");
    }

    private void advance(double x, double y, int frames, boolean pulled) {
        double sx = actor.pointerX, sy = actor.pointerY;
        for (int i = 1; i <= frames; i++) {
            actor.step(
                w,
                h,
                sx + (x - sx) * i / frames,
                sy + (y - sy) * i / frames,
                now += FRAME,
                actor.options,
                actor.look,
                pulled);
            if (actor.motion != 0) events |= 1 << actor.motion;
        }
    }

    private void hold(int frames) {
        advance(actor.pointerX, actor.pointerY, frames, false);
    }

    private boolean event(int id) {
        return (events & 1 << id) != 0;
    }

    private boolean follow(int look) {
        start(look, 100, w * .58, h * .30);
        double x = actor.pointerX, y = actor.pointerY;
        double direction = (look & 1) == 0 ? 1 : -1;
        advance(x + direction * 1.36 * actor.side, y + .84 * actor.side, 17, false);
        return actor.follow && !path.jumping
            && !path.dizzy
            && path.speed > 280
            && path.sprint > .25
            && direction * path.vx > 0
            && path.vy > 0
            && actor.row >= 2
            && actor.row <= 6;
    }

    private boolean sample(String name) {
        switch (name) {
            case "follow-kitten":
                return follow(0);
            case "follow-regular":
                return follow(1);
            case "follow-soldier":
                return follow(2);
            case "follow-block":
            case "ribbon":
                return follow(3) && actor.options.ribbon == "ribbon".equals(name);
            case "peek-space":
                start(1, 100, w * .57, h * .32);
                if (!actor.options.accepts(Keyboard.KEY_SPACE, false, true)
                    || !actor.key(Keyboard.KEY_SPACE, true, now)) return false;
                hold(43);
                return actor.row == LatteGesture.SPACE && actor.gesture.holding() && actor.attention.peek > .6;
            case "brake":
                start(2, 100, w * .46, h * .36);
                advance(actor.pointerX + 2.12 * actor.side, actor.pointerY, 13, false);
                double speed = path.speed;
                hold(4);
                return !path.jumping && speed > 620 && path.speed < .6 * speed && path.braking > .35;
            case "jump-charge":
                start(0, 100, w * .38, h * .4);
                advance(w * .82, h * .4, 2, false);
                hold(8);
                return actor.row == LatteGesture.STALK && path.jumping && path.prowl > .6 && path.flight == 0;
            case "jump-flight":
                for (int i = 0; i < 40 && path.flight < .45; i++) hold(1);
                return event(LatteCursorSession.JUMP) && path.jumping && path.flight < .56 && path.lift > 12;
            case "jump-land":
                hold(4);
                return event(LatteCursorSession.LAND) && path.land > .6 && path.lift == 0;
            case "dizzy":
                start(1, 100, w * .56, h * .34);
                double radius = actor.side * .62;
                for (int i = 0; i < 120 && !path.dizzy; i++) {
                    double angle = Math.PI * i / 24;
                    advance(w * .56 + radius * Math.cos(angle), h * .34 + radius * Math.sin(angle), 1, false);
                }
                hold(17);
                return event(LatteCursorSession.DIZZY) && path.dizzy && !path.jumping;
            case "laser":
                start(3, 100, w * .47, h * .32);
                actor.button(0, true, actor.pointerX, actor.pointerY, now);
                advance(actor.pointerX + actor.side * 1.58, actor.pointerY + actor.side * .45, 16, true);
                return actor.laser && actor.row == LatteGesture.DRAG && path.chaseRun > .4 && path.prowl > .1;
            case "scroll-forward":
                start(1, 100, w * .54, h * .35);
                actor.wheel(1, now);
                hold(9);
                return actor.row == LatteGesture.ROLL && actor.scroll.active && actor.scroll.drive > 0;
            case "scroll-reverse":
                double angle = actor.scroll.angle;
                actor.wheel(-2, now);
                hold(8);
                return actor.row == LatteGesture.ROLL && actor.scroll.drive < 0 && actor.scroll.angle < angle;
            case "nuzzle":
                start(0, 100, w * .57, h * .36);
                hold(22);
                double x = actor.pointerX;
                for (int sign : new int[] { 1, -1, 1 }) {
                    advance(x + sign * actor.side * .082, actor.pointerY, 1, false);
                    hold(5);
                }
                hold(11);
                return actor.attention.cheer > 0 && actor.attention.nuzzle > .8 && !path.dizzy;
            case "edge-small":
            case "edge-large":
                boolean small = "edge-small".equals(name);
                start(2, small ? 50 : 150, small ? 0 : w - 1, small ? 0 : h - 1);
                actor.button(0, true, actor.pointerX, actor.pointerY, now);
                hold(5);
                return actor.row == LatteGesture.LEFT && actor.phase >= LatteGesture.CONTACT;
            case "chest-idle":
                start(1, 100, w * .53, h * .32);
                hold(1874);
                if (chest.visible) throw new AssertionError("Early chest at 29.984s");
                hold(1);
                if (!chest.visible) throw new AssertionError("No chest after 30s");
                hold(16);
                return chest.kind == 0 && chest.opacity > .9;
            case "chest-open":
                advance(chest.x, chest.y, 4, false);
                if (!chest.hover || !chest.hit(actor.pointerX, actor.pointerY)) return false;
                chest.down(false, actor.pointerX, actor.pointerY, now);
                hold(17);
                prize = chest.kind;
                return event(LatteCursorSession.OPEN) && prize > 0 && chest.emerging && chest.reveal > .8;
            case "chest-drag":
                advance(w * .4, h * .43, 18, false);
                return chest.kind == prize && chest.held && chest.chase && path.chaseRun > .35 && !actor.laser;
            case "chest-catch":
                actor.button(0, false, actor.pointerX, actor.pointerY, now);
                for (int i = 0; i < 56 && !event(LatteCursorSession.CATCH); i++) hold(1);
                hold(9);
                return event(LatteCursorSession.CATCH) && chest.kind == prize
                    && !chest.held
                    && chest.afterCatch < .25
                    && actor.attention.blink > .5;
            default:
                throw new AssertionError("Unexpected cursor replay " + name);
        }
    }

    LatteCursorSession next(String name) {
        if (index >= FRAMES.length || !FRAMES[index].equals(name))
            throw new AssertionError("Unexpected motion " + name + " at " + index);
        if (!blending) {
            events = 0;
            // The renderer starts its blend on the first submitted pose. Give takeoff and touchdown their
            // own fresh world frames before measuring the airborne and compressed silhouettes.
            int cue = "jump-flight".equals(name) ? LatteCursorSession.JUMP
                : "jump-land".equals(name) ? LatteCursorSession.LAND : 0;
            if (cue != 0) {
                for (int i = 0; i < 40 && !event(cue); i++) hold(1);
                if (!event(cue)) throw new AssertionError("Missed transition to " + name);
                blending = true;
                return actor;
            }
        }
        blending = false;
        if (!sample(name)) throw new AssertionError("Missing motion " + name + " at " + index + " " + detail());
        index++;
        return actor;
    }

    boolean blending() {
        return blending;
    }

    String detail() {
        return String.format(
            Locale.ROOT,
            "look=%d size=%d ribbon=%b speed=%.1f brake=%.2f prowl=%.2f lift=%.2f land=%.2f dizzy=%b laser=%b "
                + "chase=%.2f scroll=%.2f peek=%.2f nuzzle=%.2f chest=%b prize=%d held=%b caught=%b",
            actor.look,
            actor.options.size,
            actor.options.ribbon,
            path.speed,
            path.braking,
            path.prowl,
            path.lift,
            path.land,
            path.dizzy,
            actor.laser,
            path.chaseRun,
            actor.scroll.drive,
            actor.attention.peek,
            actor.attention.nuzzle,
            chest.visible,
            chest.kind,
            chest.held,
            event(LatteCursorSession.CATCH));
    }
}

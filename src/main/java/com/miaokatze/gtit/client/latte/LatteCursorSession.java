// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

/** A single actor and its props. Menus, live input and deterministic replays never share clocks. */
final class LatteCursorSession {

    static final int JUMP = 1, LAND = 2, DIZZY = 3, OPEN = 4, CATCH = 5;
    final LatteCursorPath path = new LatteCursorPath();
    final LatteGesture gesture = new LatteGesture();
    final LatteScroll scroll = new LatteScroll();
    final LatteAttention attention = new LatteAttention();
    final LatteToy toy = new LatteToy();
    final LatteChest chest = new LatteChest();
    LatteCursorSettings options;
    private LatteCursorSettings layout;
    LatteChest.Space space;
    int row, look, width, height, cue, motion;
    double side, phase, centerX, centerY, pointerX, pointerY;
    float heading, yaw, pitch;
    boolean laser, follow, hud;
    private boolean editing;
    private boolean pointerTap;
    private double pressX, pressY;
    double tipX, tipY, flash;
    private long last;
    long now;

    void reset() {
        gesture.reset();
        scroll.reset();
        attention.reset();
        toy.clear();
        path.reset();
        chest.reset();
        last = now = 0;
        pointerTap = laser = false;
        side = phase = flash = 0;
        row = cue = motion = 0;
    }

    void activity(boolean keyboard, long time) {
        chest.activity(keyboard, time);
    }

    void editing(boolean focused) {
        if (editing == focused) return;
        editing = focused;
        if (focused) {
            gesture.reset();
            scroll.reset();
            toy.clear();
            chest.reset();
            pointerTap = laser = false;
        }
    }

    void carry(long time) {
        // A pickup may happen between button-down and the next client tick. A carried stack and
        // native drag-splitting have priority over all local props, even when the next input is a release.
        if (chest.visible) chest.reset();
        else chest.activity(false, time);
        if (scroll.active) scroll.reset();
        if (LatteGesture.paw(gesture.row())) gesture.reset();
        pointerTap = laser = false;
        toy.clear();
    }

    boolean key(int code, boolean down, long time) {
        if (!down) {
            gesture.release(code, time);
            return false;
        }
        activity(true, time);
        if (!gesture.down(code, LatteCursorKeys.gesture(code), time)) return false;
        scroll.reset();
        pointerTap = false;
        attention.type(time * 1e-9);
        toy.start(options.toy, gesture.row(), 0, time);
        return true;
    }

    void button(int index, boolean down, double x, double y, long time) {
        if (!down) {
            gesture.release(-1 - index, time);
            if (index == 0) chest.up(time);
            return;
        }
        int next = LatteGesture.button(index, path.resting());
        if (next == 0 || !gesture.down(-1 - index, next, time)) return;
        activity(false, time);
        scroll.reset();
        pointerTap = !hud;
        pressX = x;
        pressY = y;
        toy.start(options.toy, next, 0, time);
    }

    void wheel(int detents, long time) {
        if (detents == 0 || options.reducedMotion) return;
        activity(false, time);
        if (options.toy != 0) {
            int next = detents > 0 ? LatteGesture.FLANK_RIGHT : LatteGesture.FLANK_LEFT;
            if (gesture.flick(next, time)) toy.start(options.toy, next, detents, time);
        } else if (options.scroll) {
            gesture.reset();
            toy.clear();
            scroll.push(detents, path.heading, time);
        }
        pointerTap = false;
    }

    static double size(int w, int h, int percent) {
        return min(min(w, h), min(96, max(45, h * .1725)) * percent * .01);
    }

    void preview(int form, double x, double y, double w, double h) {
        look = form;
        double scale = LatteRig.relativeHeight(look);
        side = (min(w, h) - 2) * scale;
        centerX = x + w * .5;
        centerY = y + h * .5;
        motion = 0;
        if (!chest.visible) return;
        w *= scale;
        h *= scale;
        chest.previewStep(centerX - w * .5, centerY - h * .5, w, h, now, options.reducedMotion);
        motion = chest.opened ? OPEN : 0;
        chest.opened = false;
        if (chest.visible) centerX -= w * .15 * chest.opacity;
    }

    void step(int w, int h, double x, double y, long time, LatteCursorSettings settings, int form, boolean pulled) {
        if (w < 1 || h < 1 || !Double.isFinite(x) || !Double.isFinite(y)) {
            reset();
            return;
        }
        if (last != 0 && (time < last || width != w || height != h || form != look)) reset();
        now = time;
        flash = 0;
        double dt = last == 0 ? 0 : (now - last) * 1e-9;
        last = now;
        width = w;
        height = h;
        options = settings;
        look = form;
        pointerX = x;
        pointerY = y;
        if (layout != settings) {
            layout = settings;
            path.arrange(settings.position, settings.distance);
        }
        // The cursor rigs share a nominal height. Scale their whole canvas before solving paths and contacts.
        side = size(w, h, settings.size) * LatteRig.relativeHeight(look);
        boolean quiet = editing || settings.reducedMotion;
        if (!settings.scroll || quiet || !settings.mouse || settings.toy != 0) scroll.reset();
        if (!settings.chest || hud || editing || !settings.mouse) chest.reset();
        else {
            if (gesture.holding() || pulled) chest.activity(false, time);
            chest.step(w, h, x, y, path.x, path.y + side * 38 / 128, side, now, quiet, space);
        }
        boolean prize = chest.chase;
        boolean drag = pulled && settings.mouse && !quiet && (settings.laser || settings.toy != 0);
        if (drag && gesture.owner() == -1) gesture.reset();
        cue = gesture.sample(time);
        follow = !scroll.sample(time) && gesture.row() == 0;
        laser = follow && drag && !prize && settings.toy == 0;
        if (dt > .32) attention.reset();
        attention.watch(
            time * 1e-9,
            x,
            y,
            side,
            path.rest,
            follow && !quiet && !drag && !prize && !path.jumping && !path.dizzy,
            settings.nuzzle);
        int flags = (settings.leap ? LatteCursorPath.LEAP : 0) | (settings.dizzy ? LatteCursorPath.DIZZY : 0)
            | (laser ? LatteCursorPath.LASER : 0)
            | (prize || drag && settings.toy != 0 ? LatteCursorPath.TOY : 0)
            | (form == 3 ? LatteCursorPath.BLOCK : 0)
            | (follow ? 0 : LatteCursorPath.BUSY);
        path.move(
            dt,
            prize ? chest.x : attention.targetX,
            prize ? chest.y : attention.targetY,
            side,
            w,
            h,
            prize || drag,
            quiet,
            settings.intensity,
            flags);
        row = scroll.active ? LatteGesture.ROLL : follow ? path.displayRow() : gesture.row();
        phase = scroll.active ? scroll.phase() : follow ? path.displayPhase() : gesture.progress();
        heading = scroll.active ? (float) scroll.yaw : follow && !quiet ? path.heading : Float.NaN;
        yaw = follow ? path.lookX : 0;
        pitch = follow ? path.lookY : 0;
        centerX = path.x;
        centerY = path.y;
        if (pointerTap && !quiet && settings.toy == 0 && row != LatteGesture.FLANKS && gesture.showImpact(now))
            clickSpark();
        attention.pose(now * 1e-9, dt, look, row, phase, gesture.age(now), path.rest, quiet || path.dizzy, scroll);
        if (follow) chest.notice(attention, centerX);
        if (drag && settings.toy != 0 && !prize) {
            double k = 128 / side;
            toy.pull((x - path.x) * k, (y - path.y) * k, path.vx * k, path.vy * k, time);
        }
        motion = chest.opened ? OPEN
            : chest.caught ? CATCH : path.tookOff ? JUMP : path.landed ? LAND : path.dazed ? DIZZY : 0;
        chest.opened = chest.caught = false;
    }

    // Only the spark follows the press. Paw and keyboard strokes share the normal cursor path.
    private void clickSpark() {
        tipX = 64 + (pressX - centerX) * 128 / side;
        tipY = 64 + (pressY - centerY) * 128 / side;
        flash = 1 - (gesture.accent(now) - LatteGesture.CONTACT) * 1.75;
    }

    boolean draw() {
        return side >= 1 && LatteCursor.present(this);
    }
}

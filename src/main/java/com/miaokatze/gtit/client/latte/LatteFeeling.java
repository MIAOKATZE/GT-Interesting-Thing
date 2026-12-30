// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteScroll.smooth;

import com.miaokatze.gtit.latte.LatteChannel.Topic;
import com.miaokatze.gtit.latte.LattePose;

/** Owner's one unspoken invitation and the small follow-through after a kind gesture. No idle timer. */
final class LatteFeeling {

    private Topic thought = Topic.NONE;
    private int start;
    private boolean happy;
    private boolean live;

    void invite(Topic topic, int now) {
        start = now;
        thought = topic;
        happy = false;
        live = topic != Topic.NONE;
    }

    void brighten(int now) {
        start = now;
        thought = Topic.NONE;
        live = happy = true;
    }

    void clear() {
        live = happy = false;
        thought = Topic.NONE;
    }

    boolean asking() {
        return thought != Topic.NONE;
    }

    boolean dots(int now) {
        int age = now - start;
        return asking() && age >= 10 && age < 70;
    }

    void tick(int now, boolean interrupted) {
        if (live && (now - start >= (happy ? 86 : 74) || interrupted)) clear();
    }

    /** Only the upper body is expressive. Keep both feet, the eating grip and rescue untouched. */
    static final class Face {

        float turn, nod, tilt, eye, left, right;

        void rest() {
            turn = nod = tilt = eye = left = right = 0;
        }
    }

    void sample(Face face, int style, LattePose pose, int mood, float ticks, int clock) {
        face.rest();
        boolean quiet = pose == LattePose.IDLE || pose == LattePose.SEATED || pose == LattePose.WALK;
        if (!quiet && pose != LattePose.RUN
            && pose != LattePose.PET
            && pose != LattePose.PET_SEATED
            && pose != LattePose.TALK
            && pose != LattePose.TALK_SEATED) return;
        double amplitude = style == 0 ? 1.16 : style == 2 ? .76 : 1;
        double ease = Math.max(0, Math.min(1, (mood - 50) / 50.));
        if (quiet && ease > 0) {
            face.nod = (float) (-2.8 * ease);
            face.left = face.right = (float) (.28 * ease);
        }
        if (!live) return;
        double t = clock - start + ticks;
        double strength = amplitude * (.83 + .38 * ease);
        if (happy) {
            double rub = pulse(t, 32, 45, 47, 59) - .65 * pulse(t, 47, 60, 62, 80);
            double lift = pulse(t, 36, 44, 52, 75);
            face.left += (float) (strength * (.8 * pulse(t, 4, 7, 10, 17) + .56 * lift));
            face.right += (float) (strength * (.8 * pulse(t, 7, 11, 13, 21) + .63 * pulse(t, 42, 46, 54, 70)));
            if (quiet) {
                face.tilt = (float) (strength * 7.4 * rub);
                face.nod -= (float) (strength * 5.3 * lift);
                face.eye = (float) (3 * rub);
            }
            return;
        }
        double look = pulse(t, 0, 10, 13, 24);
        double wait = pulse(t, 12, 23, 42, 73);
        double side = switch (thought) {
            case HOME, WAKE -> -1;
            case CATCH, FIND, CRAFT, SMELT -> 1;
            default -> .55;
        };
        double down = switch (thought) {
            case CRAFT, SMELT, CATCH, FIND, SNACK -> 9;
            case FIGHT, WAKE -> 5;
            default -> -4;
        };
        face.turn = (float) (side * 9 * look);
        face.eye = (float) (side * (16 * pulse(t, 0, 4, 10, 18) - 4 * wait));
        face.nod += (float) (down * look - 3.5 * wait);
        face.tilt = (float) (strength * side * 8 * wait);
        face.left += (float) (strength * (pulse(t, 1, 4, 6, 13) + .44 * wait));
        face.right += (float) (strength * (pulse(t, 4, 8, 10, 16) + .67 * pulse(t, 30, 34, 36, 45)));
    }

    private static double pulse(double time, double start, double peak, double hold, double end) {
        return smooth((time - start) / (peak - start)) * (1 - smooth((time - hold) / (end - hold)));
    }
}

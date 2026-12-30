// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

/** One native watcher change at onset, another at expiry. Turn updates never restart the clock. */
final class LatteAid {

    private static final int TURN = 1023, CLOCK = (1 << 19) - 1;

    private LatteAid() {}

    static int duration(int kind) {
        return switch (kind) {
            case 1, 2 -> LattePose.RESCUE_STAND;
            case 3 -> 10;
            case 4 -> 18;
            default -> 0;
        };
    }

    static int signal(int kind, long tick, float angle) {
        return turn((int) tick << 13 | kind, angle);
    }

    static int turn(int signal, float angle) {
        int value = Float.isFinite(angle) ? 1 + Math.floorMod(Math.round(2 * angle), 720) : 0;
        return (signal & ~(TURN << 3)) | value << 3;
    }

    static boolean hasTarget(int signal) {
        return (signal >>> 3 & TURN) != 0;
    }

    static float degrees(int signal) {
        int value = (signal >>> 3 & TURN) - 1;
        return value < 0 ? 0 : (value > 360 ? value - 720 : value) * .5F;
    }

    static int age(int signal, long tick) {
        int elapsed = ((int) tick - (signal >>> 13)) & CLOCK;
        // An observer's world clock can be a few ticks behind the spawn packet.
        if (elapsed > CLOCK / 2) return 0;
        return elapsed < duration(signal & 7) ? elapsed : -1;
    }
}

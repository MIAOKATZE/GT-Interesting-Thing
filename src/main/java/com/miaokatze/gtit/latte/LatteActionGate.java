// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import com.miaokatze.gtit.latte.LatteChannel.Action;

/** Per owner. Allow distinct clicks batched by the network while keeping the sustained rate at one per three ticks. */
final class LatteActionGate {

    enum Decision {
        ALLOW,
        WARN,
        DROP
    }

    private static final int INTERVAL = 3;
    private static final int BURST = 3;
    private final long[] retryAt = new long[Action.values().length];
    private long next;
    private long nextHint;

    Decision check(Action action, long tick) {
        int key = action.ordinal();
        // A short burst can borrow at most two future intervals. Rejections never extend the wait.
        if (tick >= retryAt[key] && next <= tick + (BURST - 1) * INTERVAL) {
            retryAt[key] = tick + INTERVAL;
            next = Math.max(next, tick) + INTERVAL;
            return Decision.ALLOW;
        }
        if (tick < nextHint) return Decision.DROP;
        nextHint = tick + 40;
        return Decision.WARN;
    }
}

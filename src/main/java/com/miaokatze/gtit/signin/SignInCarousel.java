// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

/** One clock per visible page. The tooltip, item icons and labels read the same frame. */
final class SignInCarousel {

    static final int WIDTH = 6;
    private static final long INTERVAL_MS = 4000;
    private long deadline = -1, now;
    private int step;

    void frame(long timeMs) {
        now = timeMs;
        if (deadline < 0 || timeMs < deadline - INTERVAL_MS) {
            step = 0;
            hold();
        } else if (timeMs >= deadline) {
            ++step;
            hold();
        }
    }

    void hold() {
        deadline = now + INTERVAL_MS;
    }

    int first(int count) {
        int pages = pages(count);
        return pages == 1 ? 0 : Math.min(step % pages * WIDTH, count - WIDTH);
    }

    private static int pages(int count) {
        return Math.max(1, (count + WIDTH - 1) / WIDTH);
    }

    /** The thumb moves freely, but reward slots always show complete tiers. */
    static int tierOffset(int pixels, int stride, int visible, int count) {
        int last = Math.max(0, count - visible);
        return Math.max(0, Math.min(last, Math.round((float) pixels / stride)));
    }
}

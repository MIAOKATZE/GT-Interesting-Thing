// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

public final class SignInCarouselTest {

    private SignInCarouselTest() {}

    public static void main(String[] args) {
        for (int n = 0; n <= 256; n++) {
            SignInCarousel clock = new SignInCarousel();
            for (int visible : new int[] { 2, 3 }) {
                int stride = visible == 2 ? 157 : 52;
                int last = Math.max(0, n - visible);
                int previous = 0;
                for (int px = -stride; px <= (last + 1) * stride; px++) {
                    int first = SignInCarousel.tierOffset(px, stride, visible, n);
                    if (first < previous || first > previous + 1 || first > last)
                        throw new AssertionError("skipped tier " + n);
                    if (px % stride == 0 && first != Math.max(0, Math.min(last, px / stride)))
                        throw new AssertionError("wrong scroll destination " + n);
                    previous = first;
                }
                if (previous != last || SignInCarousel.tierOffset(last * stride, stride, visible, 1) != 0)
                    throw new AssertionError("shrinking list " + n);
            }
            int end = 0;
            int pages = Math.max(1, (n + 5) / 6);
            for (int page = 0; page < pages; page++) {
                long start = 4000L * page;
                clock.frame(start);
                int first = clock.first(n);
                if (first != Math.max(0, Math.min(end, n - 6))) throw new AssertionError("gap " + n);
                end = first + Math.min(n, 6);
                clock.frame(start + 3999);
                if (clock.first(n) != first) throw new AssertionError("early transition " + n);
            }
            if (end != n) throw new AssertionError("tail " + n);
            clock.frame(4000L * pages);
            if (clock.first(n) != 0) throw new AssertionError("loop " + n);
        }
        SignInCarousel clock = new SignInCarousel();
        clock.frame(1000);
        clock.frame(4900);
        clock.hold();
        clock.frame(8899);
        if (clock.first(20) != 0) throw new AssertionError("hover");
        clock.frame(8900);
        if (clock.first(20) != 6) throw new AssertionError("resume");
    }
}

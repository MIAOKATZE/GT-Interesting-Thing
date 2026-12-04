// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;

/** Covers all three quantity representations against an independent arithmetic oracle. */
public final class InfinityExactAmountTest {

    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private InfinityExactAmountTest() {}

    public static void main(String[] args) {
        run();
        System.out.println("Infinity exact amount arithmetic checks passed");
    }

    static void run() {
        longBoundary();
        limbBoundaries();
        decimalBudget();
        randomOperations();
    }

    private static void longBoundary() {
        final InfinityExactAmount near = InfinityExactAmount.of(Long.MAX_VALUE - 1);
        final InfinityExactAmount limit = near.add(1);
        checkAmount(LONG_MAX, limit);
        checkAmount(LONG_MAX.add(BigInteger.ONE), limit.add(1));
        checkAmount(LONG_MAX.add(BigInteger.valueOf(2)), limit.add(2));
        checkAmount(
            LONG_MAX.subtract(BigInteger.ONE),
            limit.add(2)
                .subtract(3));
        checkAmount(BigInteger.ZERO, limit.subtract(Long.MAX_VALUE));
        checkAmount(LONG_MAX.subtract(BigInteger.ONE), near);
        expectInvalid(() -> InfinityExactAmount.of(-1));
        expectInvalid(() -> limit.subtract(-1));
        expectInvalid(() -> near.subtract(Long.MAX_VALUE));
    }

    private static void limbBoundaries() {
        for (int width = 63; width <= 567; width += 63) {
            final BigInteger boundary = BigInteger.ONE.shiftLeft(width);
            final BigInteger below = boundary.subtract(BigInteger.ONE);
            final InfinityExactAmount initial = InfinityExactAmount.parse(below.toString());
            final InfinityExactAmount at = initial.add(1);
            checkAmount(below, initial);
            checkAmount(boundary, at);
            checkAmount(boundary.add(BigInteger.ONE), at.add(1));
            checkAmount(below, at.subtract(1));
            checkAmount(boundary.subtract(LONG_MAX), at.subtract(Long.MAX_VALUE));
            checkAmount(below.add(below), initial.add(initial));
        }
    }

    private static void decimalBudget() {
        final char[] digits = new char[65535];
        Arrays.fill(digits, '9');
        final String maximum = new String(digits);
        final InfinityExactAmount cap = InfinityExactAmount.parse(maximum);
        check(
            cap.toDecimalString()
                .equals(maximum),
            "Full NBT string must round trip");
        check(cap.isPersistable() && cap.remainingPersistableCapacity() == 0, "Capacity at the decimal limit");
        check(
            cap.subtract(13)
                .isPersistable()
                && cap.subtract(13)
                    .remainingPersistableCapacity() == 13,
            "Capacity within the last limb");
        check(
            cap.subtract(Long.MAX_VALUE)
                .remainingPersistableCapacity() == Long.MAX_VALUE,
            "Capacity across the last limb boundary");
        check(
            cap.subtract(Long.MAX_VALUE)
                .subtract(1)
                .remainingPersistableCapacity() == Long.MAX_VALUE,
            "Capacity below the final limb");
        check(
            !cap.add(1)
                .isPersistable(),
            "Unserializable addition exceeds the decimal limit");
        expectInvalid(() -> InfinityExactAmount.parse(maximum + '9'));
        expectInvalid(() -> InfinityExactAmount.parse("-1"));
        expectInvalid(() -> InfinityExactAmount.parse("+1"));
        expectInvalid(() -> InfinityExactAmount.parse(" 1"));
        expectInvalid(() -> InfinityExactAmount.parse(""));
        expectInvalid(() -> InfinityExactAmount.parse("\uff19"));
    }

    private static void randomOperations() {
        final Random random = new Random(0x63922E);
        for (int i = 0; i < 256; i++) {
            final BigInteger first = new BigInteger(random.nextInt(1200), random);
            final BigInteger second = new BigInteger(random.nextInt(1200), random);
            final InfinityExactAmount lhs = InfinityExactAmount.parse(first.toString());
            final InfinityExactAmount rhs = InfinityExactAmount.parse(second.toString());
            final long debit = random.nextLong() & Long.MAX_VALUE;
            checkAmount(first, lhs);
            checkAmount(second, rhs);
            checkAmount(first.add(second), lhs.add(rhs));
            checkAmount(first.add(BigInteger.valueOf(debit)), lhs.add(debit));
            if (lhs.visible() >= debit) checkAmount(first.subtract(BigInteger.valueOf(debit)), lhs.subtract(debit));
        }
    }

    private static void checkAmount(BigInteger expected, InfinityExactAmount actual) {
        check(
            expected.toString()
                .equals(actual.toDecimalString()),
            "Expected " + expected + " decimal");
        check(
            expected.min(LONG_MAX)
                .longValueExact() == actual.visible(),
            "Expected " + expected + " projection");
        check((expected.compareTo(LONG_MAX) > 0) == actual.exceedsLong(), "Expected " + expected + " representation");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    private static void expectInvalid(Runnable operation) {
        try {
            operation.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid amount to be rejected");
    }
}

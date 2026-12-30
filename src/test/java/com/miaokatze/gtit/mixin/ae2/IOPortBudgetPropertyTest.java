// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.math.BigInteger;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.Positive;

class IOPortBudgetPropertyTest {

    @Example
    void staticMixinHelpersMustBePrivate() {
        for (var method : MixinTileIOPort.class.getDeclaredMethods()) {
            int modifiers = method.getModifiers();
            if (Modifier.isStatic(modifiers)) assertTrue(Modifier.isPrivate(modifiers), method.getName());
        }
    }

    @Property
    void poweredRequestsPreserveUnitsAndLeaveTheRemainderAtSource(@ForAll @Positive int scale) {
        for (int unit : new int[] { 1, 1000, 1_000_000, Integer.MAX_VALUE, scale }) {
            long limit = Long.MAX_VALUE - unit;
            long capped = Long.MAX_VALUE / unit * unit;
            for (long budget : new long[] { 0, 1, 256L * unit, limit, limit + 1, capped, Long.MAX_VALUE }) {
                long request = new MixinTileIOPort().gtit$safePoweredAmount(budget, unit);
                if (budget <= limit) assertEquals(budget, request);
                else assertEquals(0L, request % unit);
                assertTrue(request >= 0 && request <= budget);
                long tail = budget - request;
                assertTrue(tail < 2L * unit);
                // Both chunks must be payable with AE2's native add-before-divide arithmetic.
                long cost = (Math.addExact(request, unit) - 1) / unit + (Math.addExact(tail, unit) - 1) / unit;
                assertEquals(budget / unit + (budget % unit == 0 ? 0 : 1), cost);
            }
        }
    }

    @Property
    void remainingUnitsMatchExactCeiling(@ForAll @Positive int scale) {
        for (long unit : new long[] { 1, 1000, 1_000_000, scale }) {
            long capped = Long.MAX_VALUE / unit * unit;
            for (long left : new long[] { 0, 1, unit, Long.MAX_VALUE - unit, Long.MAX_VALUE - unit + 1, capped - 1,
                capped, Long.MAX_VALUE }) {
                long expected = BigInteger.valueOf(left)
                    .add(BigInteger.valueOf(unit - 1))
                    .divide(BigInteger.valueOf(unit))
                    .longValueExact();
                long actual = new MixinTileIOPort().gtit$remainingUnits(
                    left,
                    unit,
                    args -> (Math.addExact((long) args[0], (long) args[1]) - 1) / (long) args[1]);
                assertEquals(expected, actual);
            }
        }
    }
}

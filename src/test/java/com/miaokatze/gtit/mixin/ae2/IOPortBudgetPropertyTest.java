// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.Positive;

class IOPortBudgetPropertyTest {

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

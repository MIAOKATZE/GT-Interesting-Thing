// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import java.math.BigInteger;
import java.util.Arrays;

/** Non-negative inventory quantity, normalized to a long, two limbs, or many limbs. */
final class InfinityExactAmount {

    private static final int LIMB_BITS = Long.SIZE - 1;
    private static final long LIMB_MASK = Long.MAX_VALUE;
    // NBT uses DataOutput.writeUTF. Each ASCII decimal digit takes one byte.
    private static final int MAX_DECIMAL_DIGITS = 65535;
    private static final int MAX_DECIMAL_BITS = 217703; // bit length of 10^65535 - 1
    private static final InfinityExactAmount ZERO = new InfinityExactAmount(0, 0, null);

    private final long low;
    private final long high;
    // Little-endian base 2^63. This array exists only for three or more limbs.
    private final long[] segments;

    private InfinityExactAmount(long low, long high, long[] segments) {
        this.low = low;
        this.high = high;
        this.segments = segments;
    }

    static InfinityExactAmount of(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative infinity cell amount");
        return amount == 0 ? ZERO : new InfinityExactAmount(amount, 0, null);
    }

    static InfinityExactAmount parse(String decimal) {
        if (decimal.isEmpty() || decimal.length() > MAX_DECIMAL_DIGITS) {
            throw new IllegalArgumentException("Invalid infinity cell amount length");
        }
        for (int i = 0; i < decimal.length(); i++) {
            if (decimal.charAt(i) < '0' || decimal.charAt(i) > '9') {
                throw new IllegalArgumentException("Infinity cell amount must contain only ASCII digits");
            }
        }
        return fromBigInteger(new BigInteger(decimal));
    }

    InfinityExactAmount add(long amount) {
        return add(of(amount));
    }

    InfinityExactAmount add(InfinityExactAmount amount) {
        if (amount == ZERO) return this;
        if (this == ZERO) return amount;
        if (segments == null && amount.segments == null) {
            final long nextLow = low + amount.low;
            final long nextHigh = high + amount.high + (nextLow >>> LIMB_BITS);
            if (nextHigh >= 0) return new InfinityExactAmount(nextLow & LIMB_MASK, nextHigh, null);
            return new InfinityExactAmount(0, 0, new long[] { nextLow & LIMB_MASK, nextHigh & LIMB_MASK, 1 });
        }

        final int size = Math.max(limbCount(), amount.limbCount());
        final long[] sum = new long[size];
        long carry = 0;
        for (int i = 0; i < size; i++) {
            final long value = limb(i) + amount.limb(i) + carry;
            sum[i] = value & LIMB_MASK;
            carry = value >>> LIMB_BITS;
        }
        if (carry == 0) return new InfinityExactAmount(0, 0, sum);
        final long[] extended = Arrays.copyOf(sum, size + 1);
        extended[size] = carry;
        return new InfinityExactAmount(0, 0, extended);
    }

    InfinityExactAmount subtract(long amount) {
        if (amount < 0 || amount > visible()) throw new IllegalArgumentException("Invalid infinity cell amount debit");
        if (amount == 0) return this;
        if (segments == null) {
            if (high == 0) return of(low - amount);
            if (low >= amount) return new InfinityExactAmount(low - amount, high, null);
            return new InfinityExactAmount((low - amount) & LIMB_MASK, high - 1, null);
        }

        final long[] reduced = segments.clone();
        final boolean borrow = reduced[0] < amount;
        reduced[0] = (reduced[0] - amount) & LIMB_MASK;
        if (borrow) {
            int i = 1;
            while (reduced[i] == 0) reduced[i++] = LIMB_MASK;
            reduced[i]--;
        }
        final int last = reduced.length - 1;
        if (reduced[last] != 0) return new InfinityExactAmount(0, 0, reduced);
        if (last == 2) return new InfinityExactAmount(reduced[0], reduced[1], null);
        return new InfinityExactAmount(0, 0, Arrays.copyOf(reduced, last));
    }

    boolean exceedsLong() {
        return high != 0 || segments != null;
    }

    long visible() {
        return exceedsLong() ? Long.MAX_VALUE : low;
    }

    boolean isPersistable() {
        return compareToPersistenceLimit() <= 0;
    }

    long remainingPersistableCapacity() {
        // The maximum ends in a full base-2^63 limb because 10^65535 is divisible by 2^63.
        // A lower upper portion therefore leaves space for one entire long request.
        final int comparison = compareToPersistenceLimit();
        if (comparison < 0) return Long.MAX_VALUE;
        if (comparison > 0) return 0;
        return LIMB_MASK - segments[0];
    }

    private int compareToPersistenceLimit() {
        if (segments == null) return -1;
        final int bitComparison = Integer.compare(segmentedBitLength(), MAX_DECIMAL_BITS);
        if (bitComparison != 0) return bitComparison;
        final long[] limit = PersistenceLimit.MAXIMUM.segments;
        for (int i = segments.length - 1; i > 0; i--) {
            final int comparison = Long.compare(segments[i], limit[i]);
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    String toDecimalString() {
        if (segments == null) {
            if (high == 0) return Long.toString(low);
            return BigInteger.valueOf(high)
                .shiftLeft(LIMB_BITS)
                .add(BigInteger.valueOf(low))
                .toString();
        }
        final byte[] bytes = new byte[(segmentedBitLength() + Byte.SIZE - 1) / Byte.SIZE];
        int limbIndex = 0;
        int bitOffset = 0;
        for (int i = bytes.length - 1; i >= 0; i--) {
            long octet = limb(limbIndex) >>> bitOffset;
            if (LIMB_BITS - bitOffset < Byte.SIZE) octet |= limb(limbIndex + 1) << (LIMB_BITS - bitOffset);
            bytes[i] = (byte) octet;
            bitOffset += Byte.SIZE;
            if (bitOffset >= LIMB_BITS) {
                bitOffset -= LIMB_BITS;
                limbIndex++;
            }
        }
        return new BigInteger(1, bytes).toString();
    }

    private int segmentedBitLength() {
        return (segments.length - 1) * LIMB_BITS + Long.SIZE - Long.numberOfLeadingZeros(segments[segments.length - 1]);
    }

    private int limbCount() {
        if (segments != null) return segments.length;
        return high == 0 ? 1 : 2;
    }

    private long limb(int index) {
        if (segments != null) return index < segments.length ? segments[index] : 0;
        if (index == 0) return low;
        return index == 1 ? high : 0;
    }

    private static InfinityExactAmount fromBigInteger(BigInteger amount) {
        final int bits = amount.bitLength();
        if (bits <= LIMB_BITS) return of(amount.longValueExact());
        if (bits <= 2 * LIMB_BITS) {
            return new InfinityExactAmount(
                amount.longValue() & LIMB_MASK,
                amount.shiftRight(LIMB_BITS)
                    .longValue(),
                null);
        }
        final byte[] bytes = amount.toByteArray();
        final long[] limbs = new long[(bits + LIMB_BITS - 1) / LIMB_BITS];
        for (int i = 0; i < limbs.length; i++) {
            final int bit = i * LIMB_BITS;
            final int start = bytes.length - 1 - bit / Byte.SIZE;
            final int offset = bit % Byte.SIZE;
            long value = (bytes[start] & 0xffL) >>> offset;
            for (int j = 1, shift = Byte.SIZE - offset; shift < LIMB_BITS && j <= start; j++, shift += Byte.SIZE) {
                value |= (bytes[start - j] & 0xffL) << shift;
            }
            limbs[i] = value & LIMB_MASK;
        }
        return new InfinityExactAmount(0, 0, limbs);
    }

    private static final class PersistenceLimit {

        private static final InfinityExactAmount MAXIMUM = fromBigInteger(
            BigInteger.TEN.pow(MAX_DECIMAL_DIGITS)
                .subtract(BigInteger.ONE));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.minecraft.nbt.NBTTagCompound;

/** Saturate only the observation, never the oracle's counters. No wall clock or sleep in the model. */
public final class HistoryBoundsPropertyTest {

    private static final BigInteger LIMIT = BigInteger.valueOf(Long.MAX_VALUE);

    private enum Step {
        COMPLETE,
        MERGE,
        REOPEN,
        INVALID_COUNT,
        INVALID_TYPE,
        INVALID_MARKER
    }

    @Provide
    Arbitrary<List<Step>> steps() {
        return Arbitraries.of(Step.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(35);
    }

    @Provide
    Arbitrary<Long> counts() {
        return Arbitraries.oneOf(
            Arbitraries.of(0L, 1L, (long) Integer.MAX_VALUE, Long.MAX_VALUE - 1, Long.MAX_VALUE),
            Arbitraries.longs()
                .between(0, Long.MAX_VALUE));
    }

    @Property(tries = 240)
    void boundedHistorySurvivesMergesAndReopens(@ForAll("counts") long initial, @ForAll("counts") long incoming,
        @ForAll("steps") List<Step> actions) {
        BigInteger total = BigInteger.valueOf(initial);
        BigInteger window = BigInteger.valueOf(initial / 2);
        NekoTradeHistory history = loaded(initial, initial / 2);
        for (Step action : actions) {
            switch (action) {
                case COMPLETE:
                    history.recordTrade(0);
                    total = total.add(BigInteger.ONE);
                    window = window.add(BigInteger.ONE);
                    break;
                case MERGE:
                    NekoTradeHistory source = loaded(incoming, incoming);
                    source.transferAllTo(history);
                    total = total.add(BigInteger.valueOf(incoming));
                    window = window.add(BigInteger.valueOf(incoming));
                    assertEquals(
                        0L,
                        source.writeToNBT()
                            .getLong("tradeCount"),
                        "transferred count");
                    break;
                case REOPEN:
                    history = reopen(history);
                    break;
                default:
                    rejectWithoutMutation(history, action);
            }
            verify(history, total, window);
            verify(reopen(history), total, window);
        }
    }

    @Example
    void completedOnceNeverReopensAtSaturation() {
        NekoTradeHistory owner = loaded(Long.MAX_VALUE - 1, Long.MAX_VALUE - 1);
        loaded(2, 2).transferAllTo(owner);
        owner.recordTrade(0);
        verify(reopen(owner), LIMIT, LIMIT);
    }

    private static void rejectWithoutMutation(NekoTradeHistory history, Step action) {
        NBTTagCompound before = history.writeToNBT();
        NBTTagCompound broken = (NBTTagCompound) before.copy();
        if (action == Step.INVALID_COUNT) {
            broken.setLong("tradeCount", 1);
            broken.setLong("cooldownTradeCount", 2);
            broken.setLong("lastTradeTime", 10);
        } else if (action == Step.INVALID_TYPE) {
            broken.setString("tradeCount", "0");
        } else {
            broken.setInteger("notificationQueued", 1);
        }
        assertThrows(IllegalArgumentException.class, () -> history.loadFromNBT(broken));
        assertEquals(before, history.writeToNBT(), "invalid record cannot reopen a completed redemption");
    }

    private static NekoTradeHistory loaded(long total, long window) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("tradeCount", total);
        tag.setLong("cooldownTradeCount", window);
        tag.setLong("lastTradeTime", total == 0 ? -1 : 10);
        NekoTradeHistory result = new NekoTradeHistory();
        result.loadFromNBT(tag);
        return result;
    }

    private static NekoTradeHistory reopen(NekoTradeHistory history) {
        NekoTradeHistory result = new NekoTradeHistory();
        result.loadFromNBT(history.writeToNBT());
        return result;
    }

    private static void verify(NekoTradeHistory history, BigInteger total, BigInteger window) {
        assertEquals(
            total.min(LIMIT)
                .longValueExact(),
            history.getTradeCount());
        assertEquals(
            window.min(LIMIT)
                .longValueExact(),
            history.getCooldownTradeCount());
        assertTrue(history.getCooldownTradeCount() <= history.getTradeCount());
        assertEquals(total.signum() == 0, history.canTrade(-1, 1, -1), "one-time redemption");
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.trade.NekoTeamData;

/** The external server supplies absolute shifts. No simulated time or sleep is required here. */
public final class MarketVisitHistoryPropertyTest {

    private static final int COOLDOWN = 36_000;

    @Property(tries = 100)
    void splitReopenAndReunionChargeEachPurchaseOnce(@ForAll int shift, @ForAll @IntRange(min = 0, max = 8) int shared,
        @ForAll @IntRange(min = 0, max = 8) int left, @ForAll @IntRange(min = 0, max = 8) int right) {
        NekoTradeHistory first = new NekoTradeHistory();
        buy(first, shift, shared);
        NekoTradeHistory second = new NekoTradeHistory();
        second.copyFrom(first);
        first = reopen(first);
        second = reopen(second);
        buy(first, shift, left);
        buy(second, shift, right);
        first.mergeFrom(reopen(second));
        first.mergeFrom(second);
        second.transferAllTo(first);
        long expected = shared + left + right;
        assertEquals(expected, first.getVisitCount(shift));
        assertEquals(expected, first.getCooldownTradeCount());
        assertEquals(expected, first.getTradeCount());
        assertFalse(
            second.writeToNBT()
                .hasKey("visitCount"));
        second.recordMarketTrade(COOLDOWN, shift);
        assertEquals(expected + 1, reopen(first).getVisitCount(shift));
        assertEquals(expected + 1, second.getVisitCount(shift));
    }

    @Example
    void teamMovesCannotReopenAVisitOrTransferSpentQuotaTwice() {
        UUID member = UUID.randomUUID(), group = UUID.randomUUID();
        NekoTeamData home = new NekoTeamData(), other = new NekoTeamData();
        buy(home.getTradeHistory(group), 41, 3);
        buy(other.getTradeHistory(group), 41, 1);
        other.transferData(null, null, member, home, null);
        other = reopen(other);
        assertEquals(
            4,
            other.getTradeHistory(group)
                .getVisitCount(41));
        home.transferData(null, null, member, other, null);
        home = reopen(home);
        assertEquals(
            4,
            home.getTradeHistory(group)
                .getVisitCount(41));
        other.getTradeHistory(group)
            .recordMarketTrade(COOLDOWN, 41);
        home.mergeData(null, null, other);
        assertEquals(
            5,
            reopen(home).getTradeHistory(group)
                .getVisitCount(41));
        home.resetAllTradeHistories();
        assertEquals(
            0,
            reopen(home).getTradeHistory(group)
                .getVisitCount(41));
    }

    @Example
    void olderCallbackOnConsumedTeamCannotReopenRetiredVisit() {
        NekoTradeHistory oldTeam = new NekoTradeHistory(), team = new NekoTradeHistory();
        assertFalse(oldTeam.isPastVisit(-1));
        oldTeam.recordMarketTrade(COOLDOWN, 0);
        buy(team, 6, 2);
        oldTeam.transferAllTo(team);
        assertTrue(oldTeam.isPastVisit(0));
        assertEquals(0, oldTeam.getVisitCount(0));
        oldTeam.recordMarketTrade(COOLDOWN, 0);
        team = reopen(team);
        assertTrue(team.isPastVisit(0));
        assertFalse(team.isPastVisit(6));
        assertFalse(team.isPastVisit(12));
        assertEquals(4, team.getTradeCount());
        assertEquals(2, team.getVisitCount(6));
        team.reset();
        assertFalse(team.isPastVisit(0));
    }

    @Example
    void rollingCooldownAndVisitAreIndependentInBothMergeDirections() {
        for (boolean newTarget : new boolean[] { true, false }) {
            NekoTradeHistory last = new NekoTradeHistory();
            buy(last, 20, 3);
            NekoTradeHistory current = last.copy();
            long revision = current.revision();
            assertEquals(0, current.getVisitCount(26));
            assertEquals(3, current.getVisitCount(20));
            assertEquals(revision, current.revision());
            current.recordMarketTrade(COOLDOWN, 26);
            current.recordTrade(COOLDOWN);
            NekoTradeHistory target = newTarget ? current : last;
            target.mergeFrom(newTarget ? last : current);
            target.recordMarketTrade(COOLDOWN, 20); // Late completion cannot clear shift 26.
            target = reopen(target);
            assertEquals(1, target.getVisitCount(26));
            assertEquals(6, target.getCooldownTradeCount());
            NBTTagCompound expired = target.writeToNBT();
            expired.setLong("lastTradeTime", 1);
            target.loadFromNBT(expired);
            target.recordMarketTrade(COOLDOWN, 26);
            assertEquals(2, target.getVisitCount(26));
            assertEquals(1, target.getCooldownTradeCount());
            assertEquals(7, target.getTradeCount());
        }
    }

    @Example
    void oneCommitAndOldSavesCarryNoImplicitVisit() {
        NekoTradeHistory history = new NekoTradeHistory();
        NBTTagCompound old = new NBTTagCompound();
        old.setLong("lastTradeTime", 1);
        old.setInteger("tradeCount", 4);
        old.setInteger("cooldownTradeCount", 2);
        history.loadFromNBT(old);
        assertEquals(0, history.getVisitCount(0));
        assertFalse(
            history.writeToNBT()
                .hasKey("visitShift"));
        AtomicInteger calls = new AtomicInteger();
        history.observePersistence(() -> {
            calls.incrementAndGet();
            assertEquals(5, history.getTradeCount());
            assertEquals(1, history.getVisitCount(0));
        });
        history.recordMarketTrade(COOLDOWN, 0);
        assertEquals(1, calls.get());
        history.observePersistence(null);
        history.loadFromNBT(old);
        assertEquals(0, history.getVisitCount(0));
        assertEquals(4, history.getTradeCount());
    }

    @Example
    void damagedVisitCannotOpenQuotaOrMutateLiveState() {
        NekoTradeHistory history = new NekoTradeHistory();
        buy(history, 123, 3);
        history.setNotificationQueued(true);
        NBTTagCompound saved = history.writeToNBT();
        for (String key : new String[] { "visitShift", "visitCount", "visitOrigins" }) {
            NBTTagCompound partial = (NBTTagCompound) saved.copy();
            partial.removeTag(key);
            assertThrows(IllegalArgumentException.class, () -> history.loadFromNBT(partial));
            partial.setString(key, "bad");
            assertThrows(IllegalArgumentException.class, () -> history.loadFromNBT(partial));
        }
        for (int value : new int[] { -1, 0, 2, 4 }) {
            NBTTagCompound broken = (NBTTagCompound) saved.copy();
            broken.setLong("visitCount", value);
            assertThrows(IllegalArgumentException.class, () -> history.loadFromNBT(broken));
        }
        assertEquals(saved, history.writeToNBT());
        assertTrue(history.isNotificationQueued());
        history.copyFrom(null);
        assertFalse(
            history.writeToNBT()
                .hasKey("visitOrigins"));
        assertEquals(0, history.getVisitCount(123));
    }

    private static void buy(NekoTradeHistory history, long shift, int count) {
        for (int i = 0; i < count; i++) history.recordMarketTrade(COOLDOWN, shift);
    }

    private static NekoTradeHistory reopen(NekoTradeHistory history) {
        NekoTradeHistory result = new NekoTradeHistory();
        result.loadFromNBT(history.writeToNBT());
        return result;
    }

    private static NekoTeamData reopen(NekoTeamData team) {
        NBTTagCompound tag = new NBTTagCompound();
        team.writeToNBT(tag);
        NekoTeamData result = new NekoTeamData();
        result.readFromNBT(tag);
        return result;
    }
}

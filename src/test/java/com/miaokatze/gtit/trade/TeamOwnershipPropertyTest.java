// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.trade.v2.NekoTradeHistory;

/** Three retained handles, with a flat owner table rather than the production successor graph. */
public final class TeamOwnershipPropertyTest {

    private static final String COIN = "neko";
    private static final UUID GROUP = new UUID(0, 1);
    private static final UUID MEMBER = new UUID(0, 2);

    private enum Action {
        MERGE,
        MOVE_MEMBER,
        REFUND,
        COMPLETE
    }

    @Provide
    Arbitrary<List<Tuple.Tuple2<Action, Integer>>> callbacks() {
        return Arbitraries.of(Action.values())
            .flatMap(
                action -> Arbitraries.integers()
                    .between(0, action == Action.MERGE || action == Action.MOVE_MEMBER ? 8 : 2)
                    .map(endpoint -> Tuple.of(action, endpoint)))
            .list()
            .ofMinSize(1)
            .ofMaxSize(35);
    }

    @Property(tries = 220)
    void oldReferencesResolveToTheLiveOwner(@ForAll("callbacks") List<Tuple.Tuple2<Action, Integer>> steps) {
        Teams teams = new Teams();
        for (Tuple.Tuple2<Action, Integer> callback : steps) {
            teams.step(callback.get1(), callback.get2());
        }
    }

    @Example
    void movingAMemberCopiesOnlyHistoryAndDoesNotAliasIt() {
        Teams teams = new Teams();
        teams.step(Action.MOVE_MEMBER, 5); // 1 -> 2
        teams.step(Action.COMPLETE, 1);
        teams.step(Action.REFUND, 1);
        teams.step(Action.COMPLETE, 2);
        teams.step(Action.REFUND, 2);
    }

    @Example
    void twoDirectedMergesAndOneRetainedHandleOperation() {
        int sequences = 0;
        for (int first = 0; first < 9; first++) {
            for (int second = 0; second < 9; second++) {
                for (int handle = 0; handle < 3; handle++) {
                    for (Action late : new Action[] { Action.REFUND, Action.COMPLETE }) {
                        for (int position = 0; position < 3; position++) {
                            Teams teams = new Teams();
                            if (position == 0) teams.step(late, handle);
                            teams.step(Action.MERGE, first);
                            if (position == 1) teams.step(late, handle);
                            teams.step(Action.MERGE, second);
                            if (position == 2) teams.step(late, handle);
                            sequences++;
                        }
                    }
                }
            }
        }
        assertEquals(1458, sequences, "9 x 9 edges including self callbacks; 3 handles x 2 operations x 3 positions");
    }

    private static final class Teams {

        final int[] owner = { 0, 1, 2 };
        final long[] funds = { Integer.MAX_VALUE, 13, 29 };
        // Individual event IDs make the oracle independent of production's aggregated source counters.
        final BitSet[] trades = { new BitSet(), new BitSet(), new BitSet() };
        int nextPurchase;
        final NekoTeamData[] data = new NekoTeamData[3];
        final NekoWallet[] wallets = new NekoWallet[3];
        final NekoTradeHistory[] histories = new NekoTradeHistory[3];

        Teams() {
            for (int i = 0; i < 3; i++) {
                data[i] = new NekoTeamData();
                wallets[i] = data[i].getWallet();
                wallets[i].addCount(COIN, (int) funds[i]);
                histories[i] = data[i].getTradeHistory(GROUP);
                for (int j = 0; j < i; j++) {
                    trades[i].set(nextPurchase++);
                    histories[i].recordTrade(0);
                }
            }
        }

        void step(Action action, int endpoint) {
            int from = endpoint / 3, to = endpoint % 3;
            int source = owner[from], target = owner[to];
            switch (action) {
                case MERGE:
                    data[to].mergeData(null, null, data[from]);
                    if (source == from && source != target) {
                        funds[target] += funds[source];
                        trades[target].or(trades[source]);
                        funds[source] = 0;
                        trades[source].clear();
                        for (int i = 0; i < 3; i++) {
                            if (owner[i] == source) owner[i] = target;
                        }
                    }
                    break;
                case MOVE_MEMBER:
                    data[to].transferData(null, null, MEMBER, data[from], null);
                    if (source != target) trades[target].or(trades[source]);
                    break;
                case REFUND:
                    wallets[to].addCount(COIN, 7);
                    funds[target] += 7;
                    break;
                case COMPLETE:
                    histories[to].recordTrade(0);
                    trades[target].set(nextPurchase++);
                    break;
                default:
                    throw new AssertionError(action);
            }
            for (int i = 0; i < 3; i++) checkOwner(i);
        }

        void checkOwner(int i) {
            BigInteger live = BigInteger.valueOf(funds[owner[i]]);
            assertEquals(live, wallets[i].getExactCount(COIN), "retained wallet " + i);
            assertEquals(
                live,
                data[i].getWallet()
                    .getExactCount(COIN),
                "fresh wallet " + i);
            assertHistory(histories[i], trades[owner[i]].cardinality());
            assertHistory(data[i].getTradeHistory(GROUP), trades[owner[i]].cardinality());
            assertEquals(
                trades[i].cardinality(),
                histories[i].writeToNBT()
                    .getLong("tradeCount"),
                "raw record " + i);
            NBTTagCompound tag = new NBTTagCompound();
            data[i].writeToNBT(tag);
            if (owner[i] != i) {
                assertEquals(
                    0,
                    tag.getCompoundTag("wallet")
                        .func_150296_c()
                        .size(),
                    "consumed ledger " + i);
                assertEquals(
                    0,
                    tag.getTagList("tradeHistory", 10)
                        .tagCount(),
                    "consumed history " + i);
            }
            NekoTeamData disk = new NekoTeamData();
            disk.readFromNBT(tag);
            assertEquals(
                BigInteger.valueOf(funds[i]),
                disk.getWallet()
                    .getExactCount(COIN),
                "saved wallet " + i);
            assertHistory(disk.getTradeHistory(GROUP), trades[i].cardinality());
        }

        void assertHistory(NekoTradeHistory history, long expected) {
            assertEquals(expected, history.getTradeCount(), "lifetime count");
            assertEquals(expected, history.getCooldownTradeCount(), "no cooldown resets in this domain");
            assertEquals(expected == 0, history.canTrade(-1, 1, -1), "one-time redemption");
        }
    }
}

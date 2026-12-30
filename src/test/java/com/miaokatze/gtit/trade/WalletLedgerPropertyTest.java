// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

/** Model only the exact ledger. A physical offer and an already committed receipt are different events. */
public final class WalletLedgerPropertyTest {

    private static final String VERSION = "__gtit_wallet_version";
    private static final String EXACT = "__gtit_exact_balances_v1";
    private static final String[] COINS = { "neko", "shimmeringNeko", "future-coin" };
    private static final BigInteger LIMIT = BigInteger.valueOf(Integer.MAX_VALUE);

    private enum Operation {
        REWARD,
        ME_RECEIPT,
        REFUND,
        PARTIAL,
        WHOLE,
        DEBIT,
        ADJUST,
        REOPEN
    }

    @Provide
    Arbitrary<List<Tuple.Tuple3<Operation, String, Integer>>> operations() {
        Arbitrary<Integer> amounts = Arbitraries.oneOf(
            Arbitraries.of(Integer.MIN_VALUE, -1, 0, 1, 7, Integer.MAX_VALUE - 1, Integer.MAX_VALUE),
            Arbitraries.integers());
        return Combinators.combine(Arbitraries.of(Operation.values()), Arbitraries.of(COINS), amounts)
            .as(Tuple::of)
            .list()
            .ofMinSize(1)
            .ofMaxSize(60);
    }

    @Property(tries = 320)
    void mixedOperationsConserveEveryCurrency(
        @ForAll("operations") List<Tuple.Tuple3<Operation, String, Integer>> steps) {
        Ledger ledger = new Ledger();
        for (Tuple.Tuple3<Operation, String, Integer> step : steps) {
            ledger.apply(step.get1(), step.get2(), step.get3());
        }
    }

    @Example
    void overflowIsSpendable() {
        Ledger ledger = new Ledger();
        ledger.apply(Operation.REWARD, "neko", Integer.MAX_VALUE);
        ledger.apply(Operation.REFUND, "neko", 1);
        ledger.apply(Operation.DEBIT, "neko", Integer.MAX_VALUE);
        ledger.apply(Operation.ADJUST, "neko", Integer.MIN_VALUE);
        ledger.apply(Operation.ADJUST, "neko", -1);
        ledger.apply(Operation.WHOLE, "neko", 0);
        ledger.apply(Operation.ME_RECEIPT, "neko", Integer.MAX_VALUE);
        ledger.apply(Operation.PARTIAL, "future-coin", Integer.MAX_VALUE - 1);
        ledger.apply(Operation.WHOLE, "future-coin", 7);
        ledger.apply(Operation.PARTIAL, "future-coin", 7);
        ledger.apply(Operation.REOPEN, "neko", 0);
    }

    private static final class Ledger {

        final Map<String, BigInteger> amounts = new HashMap<>();
        NekoWallet wallet = new NekoWallet();

        void apply(Operation operation, String coin, int value) {
            BigInteger before = amounts.getOrDefault(coin, BigInteger.ZERO);
            int room = LIMIT.subtract(before)
                .max(BigInteger.ZERO)
                .intValueExact();
            int positive = Math.max(0, value);
            int delta = 0;
            switch (operation) {
                case PARTIAL:
                    delta = Math.min(positive, room);
                    assertEquals(delta, wallet.creditUpToCapacity(coin, value), "accepted physical units");
                    break;
                case WHOLE:
                    boolean accepted = value > 0 && value <= room;
                    assertEquals(accepted, wallet.tryCreditWithinCapacity(coin, value), "slot accepted as a whole");
                    if (accepted) delta = value;
                    break;
                case DEBIT:
                    boolean paid = before.compareTo(BigInteger.valueOf(value)) >= 0;
                    assertEquals(paid, wallet.tryDeduct(coin, value), "sufficient funds");
                    if (paid) delta = -positive;
                    break;
                case ME_RECEIPT:
                    // The caller has a committed partial receipt. A concurrent reward used up the quoted room.
                    int requested = Math.min(positive, room);
                    if (requested > 0) {
                        apply(Operation.REWARD, coin, room);
                        before = LIMIT;
                        delta = requested - requested / 4;
                        wallet.addCount(coin, delta);
                    }
                    break;
                case ADJUST:
                case REFUND:
                case REWARD:
                    delta = operation == Operation.ADJUST ? value : positive;
                    wallet.addCount(coin, delta);
                    break;
                case REOPEN:
                    wallet = reopen(wallet);
                    break;
                default:
                    throw new AssertionError(operation);
            }
            amounts.put(
                coin,
                before.add(BigInteger.valueOf(delta))
                    .max(BigInteger.ZERO));
            NekoWallet saved = reopen(wallet);
            for (String currency : COINS) {
                BigInteger exact = amounts.getOrDefault(currency, BigInteger.ZERO);
                assertEquals(exact, wallet.getExactCount(currency), operation + " live " + currency);
                assertEquals(exact, saved.getExactCount(currency), operation + " saved " + currency);
                assertEquals(
                    exact.min(LIMIT)
                        .intValueExact(),
                    wallet.getCount(currency),
                    "bounded display");
                assertEquals(
                    LIMIT.subtract(exact)
                        .max(BigInteger.ZERO)
                        .intValueExact(),
                    wallet.getCreditCapacity(currency));
            }
        }
    }

    private static NekoWallet reopen(NekoWallet wallet) {
        NekoWallet saved = new NekoWallet();
        saved.readFromNBT(wallet.writeToNBT());
        return saved;
    }

    @Property(tries = 180)
    void legacyAndExactLoadsAreTransactional(@ForAll @IntRange(min = 0) int amount,
        @ForAll @IntRange(min = 64, max = 1024) int bits, @ForAll @IntRange(min = 0, max = 8) int fault) {
        NBTTagCompound legacy = new NBTTagCompound();
        legacy.setLong("neko", amount);
        legacy.setInteger(VERSION, 17);
        legacy.setInteger(EXACT, 23);
        NekoWallet wallet = new NekoWallet();
        wallet.readFromNBT(legacy);
        NekoWallet copy = reopen(wallet);
        assertEquals(BigInteger.valueOf(amount), copy.getExactCount("neko"));
        assertEquals(17, copy.getCount(VERSION));
        assertEquals(23, copy.getCount(EXACT));

        BigInteger huge = BigInteger.ONE.shiftLeft(bits)
            .add(BigInteger.valueOf(amount));
        NBTTagCompound valid = wallet.writeToNBT();
        valid.setInteger("neko", Integer.MAX_VALUE);
        valid.getCompoundTag(EXACT)
            .setString("neko", huge.toString());
        wallet.readFromNBT(valid);
        assertEquals(huge, reopen(wallet).getExactCount("neko"));
        NBTTagCompound before = wallet.writeToNBT();
        NBTTagCompound broken = (NBTTagCompound) valid.copy();
        NBTTagCompound exact = broken.getCompoundTag(EXACT);
        switch (fault) {
            case 0:
                broken.setString("neko", "100");
                break;
            case 1:
                broken.setString(VERSION, "1");
                break;
            case 2:
                broken.setInteger(VERSION, 2);
                break;
            case 3:
                broken.setInteger("neko", 19);
                break;
            case 4:
                exact.setInteger("neko", 5);
                break;
            case 5:
                exact.setString("neko", "-1");
                break;
            case 6:
                exact.setString("neko", "not an integer");
                break;
            case 7:
                exact.setString("neko", "2");
                break;
            default:
                broken.setLong("other", -1);
        }
        assertThrows(IllegalArgumentException.class, () -> wallet.readFromNBT(broken));
        assertEquals(before, wallet.writeToNBT(), "failed read cannot replace any denomination");
        assertEquals(huge, wallet.getExactCount("neko"));
    }
}

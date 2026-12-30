// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.command.ICommandSender;

public final class TeamDisbandPropertyTest {

    private static final Set<UUID> OWNER = Collections.singleton(new UUID(0, 1));
    private static final Map<String, Integer> POOL = Collections.singletonMap("basic", 5);

    @Property
    void requireDistinctTimelyRequest(@ForAll @IntRange(min = -1, max = 31) int seconds) {
        final long start = Long.MAX_VALUE - 20;
        final List<ICommandSender> recipients = session();
        final var request = new TeamDisbandGuard.Confirmation(false, recipients, OWNER, OWNER, POOL, start);
        assertEquals(
            seconds >= 1 && seconds <= 30,
            request.matches(false, recipients, OWNER, OWNER, POOL, start + TimeUnit.SECONDS.toNanos(seconds)));
    }

    @Example
    void confirmationExpiresOnReloginRoleChangeMembershipOrNewPity() {
        final List<ICommandSender> recipients = session();
        final Set<UUID> members = new HashSet<>(OWNER);
        final Map<String, Integer> pity = new HashMap<>(POOL);
        final var request = new TeamDisbandGuard.Confirmation(false, recipients, members, OWNER, pity, 0);
        final long now = TimeUnit.SECONDS.toNanos(2);
        assertTrue(request.matches(false, recipients, members, OWNER, pity, now));
        assertFalse(request.matches(false, session(), members, OWNER, pity, now));
        assertFalse(request.matches(true, recipients, members, OWNER, pity, now));
        assertFalse(request.matches(false, recipients, members, Collections.emptySet(), pity, now));
        members.add(new UUID(0, 2));
        assertFalse(request.matches(false, recipients, members, OWNER, pity, now));
        pity.put("basic", 6);
        assertFalse(request.matches(false, recipients, OWNER, OWNER, pity, now));
    }

    @Example
    void retiredCurrenciesStillBlockDisbandUntilFullyWithdrawn() {
        final NekoWallet wallet = new NekoWallet();
        wallet.addCount("retired", Integer.MAX_VALUE);
        wallet.addCount("retired", 1);
        assertTrue(wallet.tryDeduct("retired", Integer.MAX_VALUE));
        assertTrue(TeamDisbandGuard.hasOtherFunds(wallet));
        assertTrue(wallet.tryDeduct("retired", 1));
        assertFalse(TeamDisbandGuard.hasOtherFunds(wallet));
    }

    @Example
    void rejectRetirementDuringNestedWalletOrTradeCalls() {
        NekoTeamData ledger = new NekoTeamData();
        assertFalse(ledger.transacting());
        synchronized (ledger.getWallet()) {
            assertTrue(ledger.transacting());
        }
        synchronized (ledger.getTradeHistory(new UUID(1, 2))) {
            assertTrue(ledger.transacting());
        }
        assertFalse(ledger.transacting());
    }

    @Example
    void emptyReplacementAndNewLoginBeatStaleSnapshots() {
        Object connection = new Object();
        NekoClientBalances.receive(connection, "first", 5, Collections.singletonMap("coin", 90));
        NekoClientBalances.receive(connection, "second", 6, Collections.emptyMap());
        NekoClientBalances.receive(connection, "first", 5, Collections.singletonMap("coin", 90));
        assertEquals("second", NekoClientBalances.owner());
        assertEquals(0, NekoClientBalances.getBalance("coin"));
        NekoClientBalances.receive(new Object(), "third", 1, Collections.singletonMap("coin", 7));
        assertEquals(7, NekoClientBalances.getBalance("coin"));
        NekoClientBalances.updateBalances(Collections.emptyMap());
    }

    private static List<ICommandSender> session() {
        return Collections.singletonList(
            (ICommandSender) Proxy.newProxyInstance(
                ICommandSender.class.getClassLoader(),
                new Class<?>[] { ICommandSender.class },
                (self, method, args) -> { throw new AssertionError("only session identity should be used"); }));
    }
}

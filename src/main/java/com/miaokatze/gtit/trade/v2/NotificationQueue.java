// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Per-world hints, never a second ledger. History callbacks may run under the history lock:
 * only enqueue there. Only the server thread edits the deadline index and calls out.
 */
final class NotificationQueue {

    static final class Notice {

        final UUID owner, group;
        final boolean team;
        final NekoTradeHistory history;
        long deadline;

        Notice(UUID owner, UUID group, boolean team, NekoTradeHistory history) {
            this.owner = owner;
            this.group = group;
            this.team = team;
            this.history = history;
        }
    }

    final Set<UUID> refresh = ConcurrentHashMap.newKeySet();
    private final Map<NekoTradeHistory, Notice> changed = new ConcurrentHashMap<>();
    private final Map<NekoTradeHistory, Notice> pending = new HashMap<>();
    private final TreeMap<Long, Set<Notice>> deadlines = new TreeMap<>();
    private long version;
    private boolean retired;

    synchronized void retire() {
        retired = true;
        refresh.clear();
        changed.clear();
        pending.clear();
        deadlines.clear();
    }

    private synchronized void wake(Notice notice) {
        if (!retired) changed.put(notice.history, notice);
    }

    void watch(UUID owner, UUID group, boolean team, NekoTradeHistory history) {
        Notice notice = new Notice(owner, group, team, history);
        history.observeNotification(() -> wake(notice));
    }

    synchronized void retry(Notice notice) {
        if (!retired) changed.putIfAbsent(notice.history, notice);
    }

    private void index(Notice notice) {
        NekoTradeHistory history = notice.history;
        Notice previous = pending.remove(history);
        if (previous != null) {
            Set<Notice> bucket = deadlines.get(previous.deadline);
            if (bucket != null && bucket.remove(previous) && bucket.isEmpty()) deadlines.remove(previous.deadline);
        }
        if (!history.hasLocalNotification()) return;
        pending.put(history, notice);
        NekoTradeGroup group = NekoTradeDatabase.INSTANCE.forHistory(notice.group);
        // A removed/disabled group may reappear under the same ID; retain only the hint until reload.
        if (group == null || group.getCooldown() <= 0) return;
        long time = history.getLastTradeTime(), duration = group.getCooldown() * 1000L;
        notice.deadline = time <= 0 ? 0 : time > Long.MAX_VALUE - duration ? Long.MAX_VALUE : time + duration;
        deadlines.computeIfAbsent(notice.deadline, ignored -> new HashSet<>())
            .add(notice);
    }

    void dispatch(long now, Consumer<Notice> action) {
        if (!changed.isEmpty()) {
            for (NekoTradeHistory history : new ArrayList<>(changed.keySet())) {
                Notice notice = changed.remove(history);
                if (notice != null) index(notice);
            }
        }
        long current = NekoTradeDatabase.INSTANCE.getVersion();
        if (current != version) {
            version = current;
            if (!pending.isEmpty()) new ArrayList<>(pending.values()).forEach(this::index);
        }
        while (!deadlines.isEmpty() && deadlines.firstKey() <= now) {
            for (Notice ready : deadlines.pollFirstEntry()
                .getValue()) {
                pending.remove(ready.history);
                NekoTradeGroup group = NekoTradeDatabase.INSTANCE.forHistory(ready.group);
                NekoMarketWindow market = group == null ? null : group.getMarket();
                if (market != null && !market.isOpen(now) && now != Long.MAX_VALUE) {
                    // Defer the original hint without touching history or polling closed slots.
                    ready.deadline = market.nextOpen(now);
                    pending.put(ready.history, ready);
                    deadlines.computeIfAbsent(ready.deadline, ignored -> new HashSet<>())
                        .add(ready);
                } else {
                    action.accept(ready);
                }
            }
        }
    }
}

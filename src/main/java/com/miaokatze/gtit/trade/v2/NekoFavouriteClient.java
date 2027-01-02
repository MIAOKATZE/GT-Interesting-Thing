// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** A personal, read-only mirror shared by NEI and vending screens in this connection. */
public final class NekoFavouriteClient {

    @com.github.bsideup.jabel.Desugar
    private record Key(UUID group, int index) {}

    private static volatile Map<Key, Boolean> entries = java.util.Collections.emptyMap();
    private static volatile long revision;
    private static volatile long serverTime;
    private static volatile long received;

    private NekoFavouriteClient() {}

    public static long revision() {
        return revision;
    }

    public static boolean fromNei(UUID group, int index) {
        return Boolean.TRUE.equals(entries.get(new Key(group, index)));
    }

    public static boolean isFavourite(UUID group, int index) {
        return entries.containsKey(new Key(group, index));
    }

    public static void forEach(BiConsumer<UUID, Integer> visitor) {
        entries.keySet()
            .forEach(key -> visitor.accept(key.group, key.index));
    }

    public static int unloadedCount(boolean neiOnly) {
        int count = 0;
        for (var entry : entries.entrySet()) {
            if (neiOnly && !entry.getValue()) continue;
            Key key = entry.getKey();
            NekoTradeGroup group = NekoTradeDatabase.INSTANCE.getTradeGroup(key.group);
            if (group == null || key.index >= group.getTrades()
                .size()) count++;
        }
        return count;
    }

    public static long now() {
        return serverTime == 0 ? System.currentTimeMillis() : serverTime + (System.nanoTime() - received) / 1_000_000L;
    }

    static void sync(String data, long time) {
        received = System.nanoTime();
        serverTime = time;
        accept(data);
    }

    public static synchronized boolean accept(String data) {
        Map<Key, Boolean> next = new HashMap<>();
        if (data != null && !data.isEmpty()) for (String item : data.split(",")) {
            String[] parts = item.split(":");
            if (parts.length < 2) continue;
            try {
                Key key = new Key(UUID.fromString(parts[0]), Integer.parseInt(parts[1]));
                if (key.index >= 0) next.put(key, parts.length == 3 && "n".equals(parts[2]));
            } catch (IllegalArgumentException invalid) {
                return false;
            }
        }
        if (entries.equals(next)) return false;
        entries = java.util.Collections.unmodifiableMap(next);
        revision++;
        return true;
    }

    public static void resetSession() {
        sync("", 0);
    }
}

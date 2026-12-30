// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.v2;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

/**
 * Each writer owns a monotonic prefix of purchases. Member moves copy the prefixes but never the
 * right to extend them. A reunion takes the longer prefix per writer, including across restarts.
 * Access is confined to the enclosing history monitor.
 */
final class HistoryCounter {

    private static final String WRITER = "writer";

    // Keep the hot writer unboxed. Unchanged or newly created groups need no UUID or map.
    private UUID writer;
    private long local;
    private Map<UUID, Long> inherited;
    private long total;

    long total() {
        return total;
    }

    void increment() {
        local = add(local, 1);
        total = add(total, 1);
    }

    private UUID writer() {
        if (writer == null) writer = UUID.randomUUID();
        return writer;
    }

    HistoryCounter fork() {
        HistoryCounter copy = new HistoryCounter();
        copy.merge(this);
        return copy;
    }

    void merge(HistoryCounter other) {
        if (other.local > 0) include(other.writer(), other.local);
        if (other.inherited != null) other.inherited.forEach(this::include);
    }

    private void include(UUID origin, long count) {
        if (origin.equals(writer)) {
            if (count <= local) return;
            total = add(total, count - local);
            local = count;
        } else {
            if (inherited == null) inherited = new HashMap<>();
            long previous = inherited.getOrDefault(origin, 0L);
            if (count <= previous) return;
            total = add(total, count - previous);
            inherited.put(origin, count);
        }
    }

    private static long add(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    void write(NBTTagCompound record, String key) {
        if (total == 0) return;
        NBTTagCompound origins = new NBTTagCompound();
        if (local > 0) {
            String id = writer().toString();
            origins.setString(WRITER, id);
            origins.setLong(id, local);
        }
        if (inherited != null) inherited.forEach((id, count) -> origins.setLong(id.toString(), count));
        record.setTag(key, origins);
    }

    static HistoryCounter read(NBTTagCompound record, String key, long expected) {
        HistoryCounter counter = new HistoryCounter();
        if (!record.hasKey(key)) {
            // Legacy totals have no provable common ancestry. Give each its own origin on first copy/save.
            counter.total = counter.local = expected;
            return counter;
        }
        if (!record.hasKey(key, 10)) throw new IllegalArgumentException("Invalid trade origins " + key);
        NBTTagCompound origins = record.getCompoundTag(key);
        if (origins.hasKey(WRITER)) counter.writer = parse(origins.getString(WRITER));
        for (String id : origins.func_150296_c()) {
            if (WRITER.equals(id)) continue;
            if (!origins.hasKey(id, 4) || origins.getLong(id) <= 0)
                throw new IllegalArgumentException("Invalid trade origin count");
            counter.include(parse(id), origins.getLong(id));
        }
        if (counter.total != expected || counter.writer != null && counter.local == 0)
            throw new IllegalArgumentException("Trade origins disagree with " + key);
        return counter;
    }

    private static UUID parse(String id) {
        UUID uuid = UUID.fromString(id);
        if (!uuid.toString()
            .equals(id)) throw new IllegalArgumentException("Invalid trade origin");
        return uuid;
    }
}

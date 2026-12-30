// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import static com.miaokatze.gtit.common.items.infinitycell.InfinityCellConstants.EXACT_STORED_AMOUNT;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Detached NBT committed by the world writer. Keys are transient and never enter the disk format. */
final class InfinityDiskSnapshots {

    static final class Update {

        final boolean replace;
        final Map<String, Map<Object, NBTTagCompound>> channels;

        Update(boolean replace, Map<String, Map<Object, NBTTagCompound>> channels) {
            this.replace = replace;
            this.channels = channels;
        }
    }

    private final InfinityDiskFiles files;
    private final Map<UUID, Map<String, Map<Object, NBTTagCompound>>> committed = new LinkedHashMap<>();

    InfinityDiskSnapshots(InfinityDiskFiles files) {
        this.files = files;
    }

    void seed(UUID uuid, Map<String, Map<Object, NBTTagCompound>> initial) {
        committed.put(uuid, initial);
    }

    void save(Map<UUID, Update> updates) throws IOException {
        final Map<UUID, Map<String, Map<Object, NBTTagCompound>>> next = new LinkedHashMap<>();
        final Map<UUID, NBTTagCompound> records = new LinkedHashMap<>();
        boolean writesExact = false;
        for (final Map.Entry<UUID, Update> change : updates.entrySet()) {
            final UUID uuid = change.getKey();
            final Update update = change.getValue();
            final Map<String, Map<Object, NBTTagCompound>> base = committed.getOrDefault(uuid, Collections.emptyMap());
            if (!update.replace && unchanged(base, update.channels)) continue;
            final Map<String, Map<Object, NBTTagCompound>> disk = update.replace ? update.channels
                : merge(base, update.channels);
            next.put(uuid, disk);
            final NBTTagCompound record = new NBTTagCompound();
            for (final Map.Entry<String, Map<Object, NBTTagCompound>> channel : disk.entrySet()) {
                final NBTTagList list = new NBTTagList();
                for (final NBTTagCompound entry : channel.getValue()
                    .values()) {
                    list.appendTag(entry);
                    writesExact |= entry.hasKey(EXACT_STORED_AMOUNT);
                }
                record.setTag(channel.getKey(), list);
            }
            records.put(uuid, record);
        }
        if (records.isEmpty()) return;
        files.save(records, writesExact);
        // A failed publication must leave the base used for the next attempt unchanged.
        next.forEach((uuid, disk) -> {
            if (disk.isEmpty()) committed.remove(uuid);
            else committed.put(uuid, disk);
        });
    }

    // Compare only the touched keys. A balanced deposit/withdrawal need not rebuild the entire disk.
    private static boolean unchanged(Map<String, Map<Object, NBTTagCompound>> base,
        Map<String, Map<Object, NBTTagCompound>> changes) {
        for (var channel : changes.entrySet()) {
            var previous = base.getOrDefault(channel.getKey(), Collections.emptyMap());
            for (var change : channel.getValue()
                .entrySet()) {
                if (!Objects.equals(previous.get(change.getKey()), change.getValue())) return false;
            }
        }
        return true;
    }

    private static Map<String, Map<Object, NBTTagCompound>> merge(Map<String, Map<Object, NBTTagCompound>> base,
        Map<String, Map<Object, NBTTagCompound>> changes) {
        final Map<String, Map<Object, NBTTagCompound>> result = new LinkedHashMap<>(base);
        changes.forEach((type, edits) -> {
            final Map<Object, NBTTagCompound> entries = new LinkedHashMap<>(
                result.getOrDefault(type, Collections.emptyMap()));
            edits.forEach((key, tag) -> {
                if (tag == null) entries.remove(key);
                else entries.put(key, tag);
            });
            if (entries.isEmpty()) result.remove(type);
            else result.put(type, entries);
        });
        return result;
    }
}

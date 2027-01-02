// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class PocketMagnetFilter {

    private static final Logger LOG = LogManager.getLogger("gtit");

    private static final char SEPARATOR = ':';
    private static final String ITEM_PREFIX = "i";

    private static final int TAG_COMPOUND = 10;
    private static final int TAG_STRING = 8;

    private static final Set<String> droppedWarnedKeys = new LinkedHashSet<>();

    public enum Mode {

        NONE,

        WHITELIST,

        BLACKLIST;

        public Mode next() {
            final Mode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static Mode of(String name) {
            if (name == null || name.isEmpty()) {
                return null;
            }
            for (Mode candidate : values()) {
                if (candidate.name()
                    .equals(name)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    public enum Target {

        POCKET,

        PLAYER;

        public Target next() {
            final Target[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static Target of(String name) {
            if (name == null || name.isEmpty()) {
                return null;
            }
            for (Target candidate : values()) {
                if (candidate.name()
                    .equals(name)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    private Mode mode = Mode.NONE;

    private Target target = Target.POCKET;

    private final Set<Long> entries = new LinkedHashSet<>();

    private int readDropped;

    private int scanGatesBuilt;

    public Mode mode() {
        return mode;
    }

    public Mode nextMode() {
        return mode.next();
    }

    public boolean setMode(Mode next) {
        if (next == null || next == mode) {
            return false;
        }
        mode = next;
        return true;
    }

    public boolean cycleMode() {
        return setMode(nextMode());
    }

    public Target target() {
        return target;
    }

    public Target nextTarget() {
        return target.next();
    }

    public boolean setTarget(Target next) {
        if (next == null || next == target) {
            return false;
        }
        target = next;
        return true;
    }

    public boolean cycleTarget() {
        return setTarget(nextTarget());
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public boolean isDefaultShape() {
        return mode == Mode.NONE && entries.isEmpty() && target == Target.POCKET;
    }

    public boolean addEntry(int itemId, int meta) {
        if (!isLegalIdentity(itemId)) {
            return false;
        }
        if (!entries.contains(composite(itemId, meta)) && entries.size() >= PocketConstants.MAGNET_FILTER_SLOTS) {
            return false;
        }
        return entries.add(Long.valueOf(composite(itemId, meta)));
    }

    public boolean addEntryKey(String key) {
        final long[] parsed = parseEntry(key);
        return parsed != null && addEntry((int) parsed[0], (int) parsed[1]);
    }

    public boolean removeEntry(int itemId, int meta) {
        return entries.remove(Long.valueOf(composite(itemId, meta)));
    }

    public boolean removeEntryKey(String key) {
        final long[] parsed = parseEntry(key);
        return parsed != null && removeEntry((int) parsed[0], (int) parsed[1]);
    }

    public boolean removeAt(int index) {
        if (index < 0 || index >= entries.size()) {
            return false;
        }
        int cursor = 0;
        for (Long holder : entries) {
            if (cursor++ == index) {
                return entries.remove(holder);
            }
        }
        return false;
    }

    public boolean clearEntries() {
        if (entries.isEmpty()) {
            return false;
        }
        entries.clear();
        return true;
    }

    public boolean allows(int itemId, int meta) {
        return allowsMode(mode, itemId, meta, entries);
    }

    private static boolean allowsMode(Mode mode, int itemId, int meta, Set<Long> keys) {
        switch (mode) {
            case WHITELIST:
                return keys.contains(Long.valueOf(composite(itemId, meta)));
            case BLACKLIST:
                return !keys.contains(Long.valueOf(composite(itemId, meta)));
            default:
                return true;
        }
    }

    public List<String> entryKeys() {
        final List<String> out = new ArrayList<>(entries.size());
        for (Long holder : entries) {
            out.add(itemKey(itemIdOf(holder.longValue()), metaOf(holder.longValue())));
        }
        return out;
    }

    public String entryKeyAt(int index) {
        if (index < 0 || index >= entries.size()) {
            return null;
        }
        int cursor = 0;
        for (Long holder : entries) {
            if (cursor++ == index) {
                return itemKey(itemIdOf(holder.longValue()), metaOf(holder.longValue()));
            }
        }
        return null;
    }

    public int readDropped() {
        return readDropped;
    }

    public int scanGatesBuilt() {
        return scanGatesBuilt;
    }

    public ScanGate newScanGate() {
        scanGatesBuilt++;
        return new ScanGate(
            mode,
            target,
            entries.isEmpty() || mode == Mode.NONE ? Collections.<Long>emptySet() : new LinkedHashSet<>(entries));
    }

    public static final class ScanGate {

        private final Mode mode;
        private final Target target;
        private final Set<Long> keys;

        private ScanGate(Mode mode, Target target, Set<Long> keys) {
            this.target = target;
            this.mode = mode;
            this.keys = keys;
        }

        public Target target() {
            return target;
        }

        public int size() {
            return keys.size();
        }

        public boolean allows(int itemId, int meta) {
            return allowsMode(mode, itemId, meta, keys);
        }
    }

    public static String itemKey(int itemId, int meta) {
        return ITEM_PREFIX + SEPARATOR + itemId + SEPARATOR + meta + SEPARATOR;
    }

    public static long[] parseEntry(String key) {
        if (key == null || key.length() < 5) {
            return null;
        }
        final int first = key.indexOf(SEPARATOR);
        if (first < 0 || !ITEM_PREFIX.equals(key.substring(0, first))) {
            return null;
        }
        final int second = key.indexOf(SEPARATOR, first + 1);
        if (second < 0) {
            return null;
        }
        try {
            final int itemId = Integer.parseInt(key.substring(first + 1, second));
            final int tail = key.indexOf(SEPARATOR, second + 1);
            final int meta = Integer.parseInt(tail < 0 ? key.substring(second + 1) : key.substring(second + 1, tail));
            return isLegalIdentity(itemId) ? new long[] { itemId, meta } : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isLegalIdentity(int itemId) {
        return itemId >= 0;
    }

    private static long composite(int itemId, int meta) {
        return ((long) itemId << 32) ^ (meta & 0xFFFFFFFFL);
    }

    private static int itemIdOf(long packed) {
        return (int) (packed >> 32);
    }

    private static int metaOf(long packed) {
        return (int) packed;
    }

    public static PocketMagnetFilter readFrom(NBTTagCompound root) {
        final PocketMagnetFilter filter = new PocketMagnetFilter();
        if (root == null || !root.hasKey(PocketConstants.MAGNET_FILTER)) return filter;
        if (!root.hasKey(PocketConstants.MAGNET_FILTER, TAG_COMPOUND)) {
            filter.readDropped = 1;
            return filter;
        }
        final NBTTagCompound domain = root.getCompoundTag(PocketConstants.MAGNET_FILTER);
        int dropped = 0;
        if (domain.hasKey(PocketConstants.MAGNET_FILTER_MODE)
            && !domain.hasKey(PocketConstants.MAGNET_FILTER_MODE, TAG_STRING)) dropped++;
        if (domain.hasKey(PocketConstants.MAGNET_FILTER_TARGET)
            && !domain.hasKey(PocketConstants.MAGNET_FILTER_TARGET, TAG_STRING)) dropped++;
        if (domain.hasKey(PocketConstants.MAGNET_FILTER_LIST) && !domain.hasKey(PocketConstants.MAGNET_FILTER_LIST, 9))
            dropped++;
        final String rawMode = domain.getString(PocketConstants.MAGNET_FILTER_MODE);
        if (rawMode != null && !rawMode.isEmpty()) {
            final Mode parsed = Mode.of(rawMode);
            if (parsed == null) {
                dropped++;
            } else {
                filter.mode = parsed;
            }
        }
        final String rawTarget = domain.getString(PocketConstants.MAGNET_FILTER_TARGET);
        if (rawTarget != null && !rawTarget.isEmpty()) {
            final Target parsedTarget = Target.of(rawTarget);
            if (parsedTarget == null) {
                dropped++;
            } else {
                filter.target = parsedTarget;
            }
        }
        final NBTTagList list = domain.getTagList(PocketConstants.MAGNET_FILTER_LIST, TAG_STRING);
        final int read = list.tagCount();
        for (int i = 0; i < read; i++) {
            if (!filter.addEntryKey(list.getStringTagAt(i))) {
                dropped++;
            }
        }
        filter.readDropped = dropped;
        if (dropped > 0 && droppedWarnedKeys.add(PocketConstants.MAGNET_FILTER)) {
            LOG.warn("[pocket] Unreadable magnet filter, retained original NBT ({} invalid entries)", dropped);
        }
        return filter;
    }

    public void writeTo(NBTTagCompound root) {
        if (root == null || !PocketInventory.supportsFormat(root) || readDropped != 0) return;
        // Preserve unrelated extension data when changing or clearing the three owned fields.
        NBTTagCompound domain = (NBTTagCompound) root.getCompoundTag(PocketConstants.MAGNET_FILTER)
            .copy();
        domain.removeTag(PocketConstants.MAGNET_FILTER_MODE);
        domain.removeTag(PocketConstants.MAGNET_FILTER_TARGET);
        domain.removeTag(PocketConstants.MAGNET_FILTER_LIST);
        if (isDefaultShape() && domain.hasNoTags()) {
            root.removeTag(PocketConstants.MAGNET_FILTER);
            return;
        }
        if (mode != Mode.NONE) {
            domain.setString(PocketConstants.MAGNET_FILTER_MODE, mode.name());
        }
        if (target != Target.POCKET) {
            domain.setString(PocketConstants.MAGNET_FILTER_TARGET, target.name());
        }
        if (!entries.isEmpty()) {
            final NBTTagList list = new NBTTagList();
            for (String key : entryKeys()) {
                list.appendTag(new NBTTagString(key));
            }
            domain.setTag(PocketConstants.MAGNET_FILTER_LIST, list);
        }
        root.setTag(PocketConstants.MAGNET_FILTER, domain);
    }
}

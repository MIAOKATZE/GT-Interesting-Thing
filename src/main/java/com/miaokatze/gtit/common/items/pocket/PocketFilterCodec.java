// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTERS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_ATTR;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_CAP;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_CAP_UNSET;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_FLAGS;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_FLAG_KIND;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_FLUID;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_ITEM_ID;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_META;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_NBT;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_SLOT;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_TAG;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_TYPE_ID;
import static com.miaokatze.gtit.common.items.pocket.PocketConstants.FILTER_UPLOAD_BLOCK;
import static com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.slotKey;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.EssenceFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Filter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.FlagRecord;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.FluidFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.ItemFilter;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;

/** The legacy lists are stable. Preserve extensions by slot, independently of list order and other regions. */
final class PocketFilterCodec {

    private static final int INT = 3, STRING = 8, COMPOUND = 10;
    private final Map<String, NBTTagCompound> declarations = new HashMap<>();
    private final Map<String, NBTTagCompound> flags = new HashMap<>();
    private NBTTagCompound domain;
    private boolean valid = true;

    boolean valid() {
        return valid;
    }

    void read(NBTTagCompound root, PocketFilterConfig config) {
        if (root == null || !root.hasKey(FILTERS)) return;
        if (!root.hasKey(FILTERS, COMPOUND)) {
            valid = false;
            return;
        }
        NBTTagCompound source = root.getCompoundTag(FILTERS);
        domain = extras(source, Kind.ITEM.listKey, Kind.FLUID.listKey, Kind.ESSENCE.listKey, FILTER_FLAGS);
        for (Kind kind : Kind.values()) {
            NBTTagList entries = list(source, kind.listKey);
            for (int i = 0; i < entries.tagCount(); i++) {
                NBTTagCompound entry = entries.getCompoundTagAt(i);
                int index = entry.getInteger(FILTER_SLOT);
                if (!entry.hasKey(FILTER_SLOT, INT) || !optional(entry, FILTER_CAP, INT)
                    || !PocketFilterConfig.isAllowedSlotIndex(kind, index)
                    || config.at(kind, index) != null) {
                    valid = false;
                    continue;
                }
                String slot = slotKey(kind, index);
                int cap = entry.hasKey(FILTER_CAP) ? entry.getInteger(FILTER_CAP) : FILTER_CAP_UNSET;
                Filter filter = decode(entry, kind, index, cap);
                if (filter == null || !config.add(index, filter)) {
                    valid = false;
                    continue;
                }
                NBTTagCompound extra = switch (kind) {
                    case ITEM -> extras(entry, FILTER_SLOT, FILTER_CAP, FILTER_ITEM_ID, FILTER_META, FILTER_NBT);
                    case FLUID -> extras(entry, FILTER_SLOT, FILTER_CAP, FILTER_FLUID);
                    case ESSENCE -> extras(entry, FILTER_SLOT, FILTER_CAP, FILTER_TYPE_ID, FILTER_TAG);
                };
                if (extra != null) declarations.put(slot, extra);
            }
        }
        NBTTagList rows = list(source, FILTER_FLAGS);
        for (int i = 0; i < rows.tagCount(); i++) {
            if (!readFlags(rows.getCompoundTagAt(i), config)) valid = false;
        }
    }

    private NBTTagList list(NBTTagCompound source, String key) {
        if (!source.hasKey(key)) return new NBTTagList();
        if (source.getTag(key) instanceof NBTTagList list && (list.tagCount() == 0 || list.func_150303_d() == COMPOUND))
            return list;
        valid = false;
        return new NBTTagList();
    }

    private static boolean optional(NBTTagCompound entry, String key, int type) {
        return !entry.hasKey(key) || entry.hasKey(key, type);
    }

    private static boolean text(NBTTagCompound entry, String key) {
        return entry.hasKey(key, STRING) && !entry.getString(key)
            .isEmpty();
    }

    private static Filter decode(NBTTagCompound entry, Kind kind, int slot, int cap) {
        return switch (kind) {
            case ITEM -> entry.hasKey(FILTER_ITEM_ID, INT) && optional(entry, FILTER_META, INT)
                && optional(entry, FILTER_NBT, STRING)
                    ? new ItemFilter(
                        slot,
                        entry.getInteger(FILTER_ITEM_ID),
                        entry.getInteger(FILTER_META),
                        entry.getString(FILTER_NBT),
                        cap)
                    : null;
            case FLUID -> text(entry, FILTER_FLUID) ? new FluidFilter(slot, entry.getString(FILTER_FLUID), cap) : null;
            case ESSENCE -> text(entry, FILTER_TYPE_ID) && text(entry, FILTER_TAG)
                ? new EssenceFilter(slot, entry.getString(FILTER_TYPE_ID), entry.getString(FILTER_TAG), cap)
                : null;
        };
    }

    private boolean readFlags(NBTTagCompound entry, PocketFilterConfig config) {
        if (!entry.hasKey(FILTER_SLOT, INT) || !text(entry, FILTER_FLAG_KIND)
            || !optional(entry, FILTER_ATTR, INT)
            || !optional(entry, FILTER_UPLOAD_BLOCK, INT)) return false;
        final Kind kind;
        try {
            kind = Kind.valueOf(entry.getString(FILTER_FLAG_KIND));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
        int index = entry.getInteger(FILTER_SLOT);
        String slot = slotKey(kind, index);
        if (slot == null || config.attrAt(kind, index) != PocketConstants.GHOST_ATTR_NONE
            || config.uploadBlockedAt(kind, index)) return false;
        int raw = entry.getInteger(FILTER_ATTR);
        int attr = PocketConstants.normalizeGhostAttr(raw);
        int blocked = entry.getInteger(FILTER_UPLOAD_BLOCK);
        if (!config.setFlags(kind, index, attr, blocked != 0)) return false;
        NBTTagCompound extra = extras(entry, FILTER_SLOT, FILTER_FLAG_KIND, FILTER_ATTR, FILTER_UPLOAD_BLOCK);
        if (extra != null) flags.put(slot, extra);
        return attr == raw && (blocked == 0 || blocked == 1);
    }

    void write(NBTTagCompound root, PocketFilterConfig config) {
        if (!valid) throw new IllegalStateException("Unresolved pocket filters; original NBT retained");
        NBTTagCompound out = copy(domain);
        for (Kind kind : Kind.values()) out.setTag(kind.listKey, new NBTTagList());
        for (Filter filter : config.filters()) {
            int index = filter.slotIndex();
            NBTTagCompound entry = copy(declarations.get(slotKey(filter.kind(), index)));
            entry.setInteger(FILTER_SLOT, index);
            if (filter.cap() != FILTER_CAP_UNSET) entry.setInteger(FILTER_CAP, filter.cap());
            if (filter instanceof ItemFilter item) {
                entry.setInteger(FILTER_ITEM_ID, item.itemId);
                entry.setInteger(FILTER_META, item.meta);
                entry.setString(FILTER_NBT, item.nbtString);
            } else if (filter instanceof FluidFilter fluid) {
                entry.setString(FILTER_FLUID, fluid.fluidName);
            } else if (filter instanceof EssenceFilter essence) {
                entry.setString(FILTER_TYPE_ID, essence.typeId);
                entry.setString(FILTER_TAG, essence.tag);
            } else {
                throw new IllegalStateException("Unsupported pocket filter");
            }
            out.getTagList(filter.kind().listKey, COMPOUND)
                .appendTag(entry);
        }
        if (!config.hasNoFlags()) {
            NBTTagList rows = new NBTTagList();
            for (FlagRecord record : config.flagRecords()) {
                NBTTagCompound entry = copy(flags.get(slotKey(record.kind, record.slotIndex)));
                entry.setString(FILTER_FLAG_KIND, record.kind.name());
                entry.setInteger(FILTER_SLOT, record.slotIndex);
                if (record.attr != PocketConstants.GHOST_ATTR_NONE) entry.setInteger(FILTER_ATTR, record.attr);
                if (record.uploadBlocked) entry.setInteger(FILTER_UPLOAD_BLOCK, 1);
                rows.appendTag(entry);
            }
            out.setTag(FILTER_FLAGS, rows);
        }
        root.setTag(FILTERS, out);
    }

    private static NBTTagCompound extras(NBTTagCompound source, String... known) {
        NBTTagCompound extra = null;
        outer: for (String key : source.func_150296_c()) {
            for (String name : known) {
                if (name.equals(key)) continue outer;
            }
            if (extra == null) extra = new NBTTagCompound();
            extra.setTag(
                key,
                source.getTag(key)
                    .copy());
        }
        return extra;
    }

    private static NBTTagCompound copy(NBTTagCompound extra) {
        return extra == null ? new NBTTagCompound() : (NBTTagCompound) extra.copy();
    }

    void removeDeclaration(String slot) {
        declarations.remove(slot);
    }

    void removeFlags(String slot) {
        flags.remove(slot);
    }

    void clearFlags() {
        flags.clear();
    }

    void clearSlots() {
        declarations.clear();
        clearFlags();
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;

/** Per-slot requests in refill order. The upload lock also applies to empty slots. */
public final class PocketFilterConfig {

    private static final char SEPARATOR = ':';
    private static final String ITEM_PREFIX = "i";
    private static final String FLUID_PREFIX = "f";
    private static final String ESSENCE_PREFIX = "e";

    public enum Kind {

        ITEM(PocketConstants.GHOST_ITEM_SLOT_LIMIT, PocketConstants.FILTER_ITEMS),
        FLUID(PocketConstants.GHOST_FLUID_SLOT_LIMIT, PocketConstants.FILTER_FLUIDS),
        ESSENCE(PocketConstants.GHOST_ESSENCE_SLOT_LIMIT, PocketConstants.FILTER_ESSENTIA);

        final String listKey;
        private final String[] slots;

        Kind(int limit, String listKey) {
            this.listKey = listKey;
            this.slots = new String[limit];
            for (int i = 0; i < limit; i++) slots[i] = name() + SEPARATOR + i;
        }
    }

    public static boolean isAllowedSlotIndex(Kind kind, int slotIndex) {
        return kind != null && slotIndex >= 0 && slotIndex < kind.slots.length;
    }

    // Each kind has its own index space. Share the fixed addresses across all bags and lookups.
    static String slotKey(Kind kind, int index) {
        return isAllowedSlotIndex(kind, index) ? kind.slots[index] : null;
    }

    public interface Filter {

        int slotIndex();

        Kind kind();

        String key();

        int cap();

        Filter withCap(int cap);
    }

    private abstract static class BaseFilter implements Filter {

        final int slotIndex;
        final int cap;
        private final String key;

        BaseFilter(int slotIndex, int cap, String key) {
            this.slotIndex = slotIndex;
            this.cap = cap;
            this.key = key;
        }

        @Override
        public final String key() {
            return key;
        }

        @Override
        public final int slotIndex() {
            return slotIndex;
        }

        @Override
        public final int cap() {
            return cap;
        }
    }

    public static final class ItemFilter extends BaseFilter {

        public final int itemId;
        public final int meta;
        public final String nbtString;

        public ItemFilter(int slotIndex, int itemId, int meta, String nbtString) {
            this(slotIndex, itemId, meta, nbtString, PocketConstants.FILTER_CAP_UNSET);
        }

        public ItemFilter(int slotIndex, int itemId, int meta, String nbtString, int cap) {
            super(slotIndex, cap, itemKey(itemId, meta, nbtString));
            this.itemId = itemId;
            this.meta = meta;
            this.nbtString = nbtString == null ? "" : nbtString;
        }

        @Override
        public Kind kind() {
            return Kind.ITEM;
        }

        @Override
        public Filter withCap(int cap) {
            return new ItemFilter(slotIndex, itemId, meta, nbtString, cap);
        }
    }

    public static final class FluidFilter extends BaseFilter {

        public final String fluidName;

        public FluidFilter(int slotIndex, String fluidName) {
            this(slotIndex, fluidName, PocketConstants.FILTER_CAP_UNSET);
        }

        public FluidFilter(int slotIndex, String fluidName, int cap) {
            super(slotIndex, cap, fluidKey(fluidName));
            this.fluidName = fluidName == null ? "" : fluidName;
        }

        @Override
        public Kind kind() {
            return Kind.FLUID;
        }

        @Override
        public Filter withCap(int cap) {
            return new FluidFilter(slotIndex, fluidName, cap);
        }
    }

    public static final class EssenceFilter extends BaseFilter {

        public final String typeId;
        public final String tag;

        public EssenceFilter(int slotIndex, String typeId, String tag) {
            this(slotIndex, typeId, tag, PocketConstants.FILTER_CAP_UNSET);
        }

        public EssenceFilter(int slotIndex, String typeId, String tag, int cap) {
            super(slotIndex, cap, essenceKey(typeId, tag));
            this.typeId = typeId == null ? "" : typeId;
            this.tag = tag == null ? "" : tag;
        }

        @Override
        public Kind kind() {
            return Kind.ESSENCE;
        }

        @Override
        public Filter withCap(int cap) {
            return new EssenceFilter(slotIndex, typeId, tag, cap);
        }
    }

    public static final class FlagRecord {

        public final PocketFilterConfig.Kind kind;
        public final int slotIndex;
        public final int attr;
        public final boolean uploadBlocked;

        public FlagRecord(Kind kind, int slotIndex, int attr, boolean uploadBlocked) {
            this.kind = kind;
            this.slotIndex = slotIndex;
            this.attr = PocketConstants.normalizeGhostAttr(attr);
            this.uploadBlocked = uploadBlocked;
        }
    }

    private final Map<String, Filter> declarations = new LinkedHashMap<>();
    private final Map<String, FlagRecord> flags = new LinkedHashMap<>();
    private final PocketFilterCodec codec = new PocketFilterCodec();
    private List<Filter> ordered;
    private List<FlagRecord> orderedFlags;
    private Set<String> keys;
    private Set<String> essenceTags;
    private long revision;

    /** Compare within one configuration instance. Loading a replacement starts a new timeline. */
    public long revision() {
        return revision;
    }

    private void changed() {
        ordered = null;
        keys = null;
        essenceTags = null;
        revision++;
    }

    public Filter at(Kind kind, int slotIndex) {
        return declarations.get(slotKey(kind, slotIndex));
    }

    /** The return value distinguishes insertion from replacement. A replacement retains its priority. */
    public boolean add(int slotIndex, Filter filter) {
        if (!(filter instanceof BaseFilter) || slotIndex != filter.slotIndex()) return false;
        if (filter instanceof FluidFilter fluid && fluid.fluidName.isEmpty()) return false;
        if (filter instanceof EssenceFilter essence && (essence.typeId.isEmpty() || essence.tag.isEmpty()))
            return false;
        final String slot = slotKey(filter.kind(), slotIndex);
        if (slot == null) return false;
        final Filter old = declarations.get(slot);
        if (old != null && old.cap() == filter.cap()
            && old.key()
                .equals(filter.key()))
            return false;
        declarations.put(slot, filter);
        changed();
        return old == null;
    }

    public boolean removeAt(Kind kind, int slotIndex) {
        final String slot = slotKey(kind, slotIndex);
        if (declarations.remove(slot) == null) return false;
        codec.removeDeclaration(slot);
        changed();
        return true;
    }

    public void clear() {
        if (declarations.isEmpty() && flags.isEmpty()) return;
        flags.clear();
        declarations.clear();
        codec.clearSlots();
        orderedFlags = null;
        changed();
    }

    public List<Filter> filters() {
        if (ordered == null) ordered = Collections.unmodifiableList(new ArrayList<>(declarations.values()));
        return ordered;
    }

    public int size() {
        return declarations.size();
    }

    public boolean isEmpty() {
        return declarations.isEmpty();
    }

    public boolean contains(String key) {
        if (keys == null) {
            keys = new HashSet<>();
            for (Filter filter : declarations.values()) keys.add(filter.key());
        }
        return keys.contains(key);
    }

    public boolean containsEssence(String tag) {
        if (tag == null || tag.isEmpty()) return false;
        if (essenceTags == null) {
            essenceTags = new HashSet<>();
            for (Filter filter : declarations.values()) {
                if (filter instanceof EssenceFilter essence) essenceTags.add(essence.tag);
            }
        }
        return essenceTags.contains(tag);
    }

    public int attrAt(Kind kind, int slotIndex) {
        final FlagRecord record = flags.get(slotKey(kind, slotIndex));
        return record == null ? PocketConstants.GHOST_ATTR_NONE : record.attr;
    }

    public boolean uploadBlockedAt(Kind kind, int slotIndex) {
        final FlagRecord record = flags.get(slotKey(kind, slotIndex));
        return record != null && record.uploadBlocked;
    }

    public boolean setAttr(Kind kind, int slotIndex, int attr) {
        return setFlags(kind, slotIndex, PocketConstants.normalizeGhostAttr(attr), uploadBlockedAt(kind, slotIndex));
    }

    public boolean setUploadBlocked(Kind kind, int slotIndex, boolean blocked) {
        return setFlags(kind, slotIndex, attrAt(kind, slotIndex), blocked);
    }

    boolean setFlags(Kind kind, int index, int attr, boolean blocked) {
        final String slot = slotKey(kind, index);
        if (slot == null) return false;
        final FlagRecord old = flags.get(slot);
        if (attr == PocketConstants.GHOST_ATTR_NONE && !blocked) {
            if (old == null) return false;
            flags.remove(slot);
            codec.removeFlags(slot);
        } else {
            if (old != null && old.attr == attr && old.uploadBlocked == blocked) return false;
            flags.put(slot, new FlagRecord(kind, index, attr, blocked));
        }
        orderedFlags = null;
        revision++;
        return true;
    }

    public int flagEntryCount() {
        return flags.size();
    }

    public boolean hasNoFlags() {
        return flags.isEmpty();
    }

    public List<FlagRecord> flagRecords() {
        if (orderedFlags == null) orderedFlags = Collections.unmodifiableList(new ArrayList<>(flags.values()));
        return orderedFlags;
    }

    public void clearFlags() {
        if (flags.isEmpty()) return;
        flags.clear();
        codec.clearFlags();
        orderedFlags = null;
        revision++;
    }

    public boolean allowsPlayerPlacement(Kind kind, int slotIndex, String contentKey) {
        if (attrAt(kind, slotIndex) != PocketConstants.GHOST_ATTR_MEMORY) {
            return false;
        }
        final Filter declared = at(kind, slotIndex);
        if (declared == null) {
            // An empty memory slot learns its first successful deposit.
            return true;
        }
        return declared.key()
            .equals(contentKey);
    }

    public boolean memoryAllowsTag(Kind kind, int slotIndex, String tag) {
        if (attrAt(kind, slotIndex) != PocketConstants.GHOST_ATTR_MEMORY) {
            return true;
        }
        final Filter declared = at(kind, slotIndex);
        if (!(declared instanceof EssenceFilter essence)) {
            return true;
        }
        return tag != null && tag.equals(essence.tag);
    }

    public boolean memoryAllowsFluid(Kind kind, int slotIndex, String fluidName) {
        if (attrAt(kind, slotIndex) != PocketConstants.GHOST_ATTR_MEMORY) {
            return true;
        }
        final Filter declared = at(kind, slotIndex);
        if (!(declared instanceof FluidFilter fluid)) {
            return true;
        }
        return fluidName != null && fluidName.equals(fluid.fluidName);
    }

    /** Old declarations without flags were always refill requests. */
    public boolean pullsFromCell(Kind kind, int slotIndex) {
        return attrAt(kind, slotIndex) != PocketConstants.GHOST_ATTR_MEMORY;
    }

    public boolean blocksUpload(Kind kind, int slotIndex) {
        return uploadBlockedAt(kind, slotIndex);
    }

    /** Legacy inspection can display readable entries, but never write a partial result. */
    public static PocketFilterConfig readFrom(NBTTagCompound root) {
        final PocketFilterConfig config = new PocketFilterConfig();
        config.codec.read(root, config);
        config.revision = 0;
        return config;
    }

    public static PocketFilterConfig tryLoad(NBTTagCompound root) {
        final PocketFilterConfig config = readFrom(root);
        return config.codec.valid() ? config : null;
    }

    public void writeTo(NBTTagCompound root) {
        codec.write(root, this);
    }

    public static Filter rebuildAt(Kind kind, int slotIndex, Filter payload) {
        return rebuildAt(kind, slotIndex, payload, PocketConstants.FILTER_CAP_UNSET);
    }

    public static Filter rebuildAt(Kind kind, int slotIndex, Filter payload, int cap) {
        if (payload == null || kind != payload.kind()) return null;
        if (payload instanceof ItemFilter item)
            return new ItemFilter(slotIndex, item.itemId, item.meta, item.nbtString, cap);
        if (payload instanceof FluidFilter fluid) return new FluidFilter(slotIndex, fluid.fluidName, cap);
        if (payload instanceof EssenceFilter essence)
            return new EssenceFilter(slotIndex, essence.typeId, essence.tag, cap);
        return null;
    }

    public boolean memoryPendingForPlacement(Kind kind, int slotIndex) {
        return attrAt(kind, slotIndex) == PocketConstants.GHOST_ATTR_MEMORY && at(kind, slotIndex) == null;
    }

    public Filter declare(Kind kind, int slotIndex, Filter payload) {
        if (!isAllowedSlotIndex(kind, slotIndex)) return null;
        final Filter before = at(kind, slotIndex);
        final Filter rebuilt = rebuildAt(
            kind,
            slotIndex,
            payload,
            before == null ? PocketConstants.FILTER_CAP_UNSET : before.cap());
        if (rebuilt == null) {
            return null;
        }
        add(slotIndex, rebuilt);
        final Filter now = at(kind, slotIndex);
        return now != null && now.key()
            .equals(rebuilt.key()) ? now : null;
    }

    public static Filter parseKey(String key) {
        if (key == null || key.length() < 3) {
            return null;
        }
        final int sep = key.indexOf(SEPARATOR);
        if (sep < 0) {
            return null;
        }
        final String head = key.substring(0, sep);
        final String rest = key.substring(sep + 1);
        if (ITEM_PREFIX.equals(head)) {
            return parseItem(rest);
        }
        if (FLUID_PREFIX.equals(head)) {
            return new FluidFilter(PocketConstants.FILTER_SLOT_UNSET, rest);
        }
        if (ESSENCE_PREFIX.equals(head)) {
            // AE channel names may be namespaced, aspect tags cannot contain a colon.
            final int at = rest.lastIndexOf(SEPARATOR);
            return at < 0 || at == rest.length() - 1 ? null
                : new EssenceFilter(PocketConstants.FILTER_SLOT_UNSET, rest.substring(0, at), rest.substring(at + 1));
        }
        return null;
    }

    private static Filter parseItem(String rest) {
        final int metaStart = rest.indexOf(SEPARATOR);
        if (metaStart < 0) {
            return null;
        }
        final int nbtStart = rest.indexOf(SEPARATOR, metaStart + 1);
        try {
            final int itemId = Integer.parseInt(rest.substring(0, metaStart));
            final int meta = Integer
                .parseInt(nbtStart < 0 ? rest.substring(metaStart + 1) : rest.substring(metaStart + 1, nbtStart));
            return new ItemFilter(
                PocketConstants.FILTER_SLOT_UNSET,
                itemId,
                meta,
                nbtStart < 0 ? "" : rest.substring(nbtStart + 1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static String itemKey(int itemId, int meta, String nbtString) {
        return ITEM_PREFIX + SEPARATOR + itemId + SEPARATOR + meta + SEPARATOR + (nbtString == null ? "" : nbtString);
    }

    public static String fluidKey(String fluidName) {
        return FLUID_PREFIX + SEPARATOR + (fluidName == null ? "" : fluidName);
    }

    public static String essenceKey(String typeId, String tag) {
        return ESSENCE_PREFIX + SEPARATOR + (typeId == null ? "" : typeId) + SEPARATOR + (tag == null ? "" : tag);
    }

    public static int resolveCap(Filter filter, int itemMaxStackSize) {
        return filter == null ? PocketConstants.FILTER_CAP_UNSET
            : resolveRawCap(filter.kind(), filter.cap(), itemMaxStackSize);
    }

    public static int resolveRawCap(Kind kind, int rawCap, int itemMaxStackSize) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_UNSET;
        }
        return rawCap == PocketConstants.FILTER_CAP_UNSET ? defaultCap(kind, itemMaxStackSize) : rawCap;
    }

    public static int resolveRawCapStackAware(Kind kind, int rawCap, int itemMaxStackSize, boolean stackUpgraded) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_UNSET;
        }
        return rawCap == PocketConstants.FILTER_CAP_UNSET
            ? (kind == Kind.ESSENCE ? PocketConstants.essenceCapPerTag(stackUpgraded)
                : defaultCap(kind, itemMaxStackSize))
            : rawCap;
    }

    public static int defaultCap(Kind kind, int itemMaxStackSize) {
        if (kind == null) {
            return PocketConstants.FILTER_CAP_MIN;
        }
        return switch (kind) {
            case ITEM -> Math.max(PocketConstants.FILTER_CAP_MIN, itemMaxStackSize);
            case FLUID -> PocketConstants.FILTER_CAP_CEILING_FLUID;
            case ESSENCE -> PocketConstants.FILTER_CAP_CEILING_ESSENCE;
        };
    }

    public static int resolveCapStackAware(Filter filter, int itemMaxStackSize, boolean stackUpgraded) {
        return filter == null ? PocketConstants.FILTER_CAP_UNSET
            : resolveRawCapStackAware(filter.kind(), filter.cap(), itemMaxStackSize, stackUpgraded);
    }
}

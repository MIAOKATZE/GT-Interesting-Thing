// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/** Ordered TC aspect stock. A declaration may reserve a cell even when its stock is zero. */
public final class PocketEssenceStore {

    private final Map<String, Integer> amounts = new LinkedHashMap<>();
    private final Map<String, Integer> positions = new HashMap<>();
    private final String[] cells = new String[PocketConstants.ESSENCE_DISPLAY_GRID];
    private final Map<String, NBTTagCompound> entryExtras = new LinkedHashMap<>();
    private NBTTagCompound extras;
    private Predicate<String> declared;
    private IntSupplier limit;
    private Runnable onChange;
    private long version;
    private int total;

    void onChange(Runnable listener) {
        onChange = listener;
    }

    public long contentVersion() {
        return version;
    }

    private void changed() {
        version++;
        if (onChange != null) onChange.run();
    }

    public void setDeclaredTagProbe(Predicate<String> probe) {
        declared = probe;
    }

    public void setCapPerTag(IntSupplier probe) {
        limit = probe;
    }

    private int capPerTag() {
        int cap = limit == null ? 0 : limit.getAsInt();
        return cap <= 0 ? PocketConstants.ESSENCE_CAP_PER_TAG : cap;
    }

    public static PocketEssenceStore readFrom(NBTTagCompound root) {
        return readFrom(root, null);
    }

    public static PocketEssenceStore readFrom(NBTTagCompound root, Predicate<String> declaredTags) {
        return readFrom(root, declaredTags, null);
    }

    public static PocketEssenceStore readFrom(NBTTagCompound root, Predicate<String> declaredTags,
        IntSupplier capPerTag) {
        PocketEssenceStore store = new PocketEssenceStore();
        store.setCapPerTag(capPerTag);
        store.setDeclaredTagProbe(declaredTags);
        if (root == null) return store;

        PocketInventory.requireTagType(root, PocketConstants.ESSENCE, 10);
        NBTTagCompound ess = root.getCompoundTag(PocketConstants.ESSENCE);
        NBTTagList aspects = PocketInventory.readList(ess, PocketConstants.ASPECTS, 10);
        if (ess.func_150296_c()
            .size() > 1 || !ess.hasKey(PocketConstants.ASPECTS)) {
            store.extras = (NBTTagCompound) ess.copy();
            store.extras.removeTag(PocketConstants.ASPECTS);
        }
        int limit = store.capPerTag();
        for (int i = 0; i < aspects.tagCount(); i++) {
            NBTTagCompound entry = aspects.getCompoundTagAt(i);
            String tag = entry.getString(PocketConstants.ASPECT_KEY);
            int amount = entry.getShort(PocketConstants.ASPECT_AMOUNT);
            if (tag.isEmpty() || !entry.hasKey(PocketConstants.ASPECT_AMOUNT, 2)
                || amount < 0
                || amount > limit
                || store.amounts.put(tag, amount) != null) {
                throw new IllegalStateException("Invalid or duplicate pocket aspect: " + tag);
            }
            store.total = Math.addExact(store.total, amount);
            if (entry.func_150296_c()
                .size() > 2) {
                store.entryExtras.put(tag, (NBTTagCompound) entry.copy());
            }
        }
        store.amounts.values()
            .removeIf(value -> value == 0);

        NBTTagList order = PocketInventory.readList(root, PocketConstants.ESSENCE_CELL_ORDER, 8);
        if (order.tagCount() > store.cells.length) {
            throw new IllegalStateException("Pocket aspect order exceeds available cells");
        }
        for (int i = 0; i < order.tagCount(); i++) {
            String tag = order.getStringTagAt(i);
            if (tag.isEmpty() || (!store.has(tag) && !store.isDeclared(tag))) continue;
            if (!store.assignCellAt(tag, i))
                throw new IllegalStateException("Duplicate pocket aspect position: " + tag);
        }
        // Older saves have no position list. Allocate only missing entries, in their original TC order.
        store.amounts.keySet()
            .forEach(store::place);
        return store;
    }

    public void writeTo(NBTTagCompound root) {
        NBTTagCompound ess = extras == null ? new NBTTagCompound() : (NBTTagCompound) extras.copy();
        NBTTagList list = new NBTTagList();
        amounts.forEach((tag, amount) -> {
            NBTTagCompound metadata = entryExtras.get(tag);
            NBTTagCompound entry = metadata == null ? new NBTTagCompound() : (NBTTagCompound) metadata.copy();
            entry.setString(PocketConstants.ASPECT_KEY, tag);
            entry.setShort(PocketConstants.ASPECT_AMOUNT, amount.shortValue());
            list.appendTag(entry);
        });
        // A legacy zero-balance row may carry third-party metadata. Preserve it until the tag is used.
        entryExtras.forEach((tag, metadata) -> { if (!amounts.containsKey(tag)) list.appendTag(metadata.copy()); });
        ess.setTag(PocketConstants.ASPECTS, list);
        root.setTag(PocketConstants.ESSENCE, ess);
        if (positions.isEmpty()) {
            root.removeTag(PocketConstants.ESSENCE_CELL_ORDER);
            return;
        }
        int last = Collections.max(positions.values());
        NBTTagList order = new NBTTagList();
        for (int i = 0; i <= last; i++) order.appendTag(new NBTTagString(cells[i] == null ? "" : cells[i]));
        root.setTag(PocketConstants.ESSENCE_CELL_ORDER, order);
    }

    public int cellOf(String tag) {
        return positions.getOrDefault(tag, -1);
    }

    public String tagAtCell(int cell) {
        return cell < 0 || cell >= cells.length ? null : cells[cell];
    }

    public boolean assignCellAt(String tag, int cell) {
        if (tag == null || tag.isEmpty() || cell < 0 || cell >= cells.length) return false;
        if (tag.equals(cells[cell])) return true;
        if (cells[cell] != null || positions.containsKey(tag)) return false;
        bind(tag, cell);
        changed();
        return true;
    }

    private void bind(String tag, int cell) {
        cells[cell] = tag;
        positions.put(tag, cell);
    }

    private int place(String tag) {
        if (positions.containsKey(tag)) return cellOf(tag);
        if (positions.size() < cells.length) {
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] == null) {
                    bind(tag, i);
                    return i;
                }
            }
        }
        return -1;
    }

    public int assignCell(String tag) {
        if (tag == null || tag.isEmpty()) return -1;
        if (positions.containsKey(tag)) return cellOf(tag);
        int cell = place(tag);
        if (cell >= 0) changed();
        return cell;
    }

    private boolean isDeclared(String tag) {
        return declared != null && declared.test(tag);
    }

    private boolean release(String tag) {
        Integer cell = positions.remove(tag);
        if (cell == null) return false;
        cells[cell] = null;
        return true;
    }

    public void releaseIfEmpty(String tag) {
        if (tag != null && !has(tag) && !isDeclared(tag) && release(tag)) changed();
    }

    public int assignedCellCount() {
        return positions.size();
    }

    public int unplacedTagCount() {
        int count = 0;
        for (String tag : amounts.keySet()) {
            if (!positions.containsKey(tag)) count++;
        }
        return count;
    }

    public int get(String tag) {
        return amounts.getOrDefault(tag, 0);
    }

    public boolean has(String tag) {
        return amounts.containsKey(tag);
    }

    public int roomFor(String tag) {
        return Math.max(0, capPerTag() - get(tag));
    }

    public boolean isFull(String tag) {
        return roomFor(tag) == 0;
    }

    public boolean isFull() {
        if (amounts.isEmpty()) return false;
        int cap = capPerTag();
        for (int amount : amounts.values()) {
            if (amount < cap) return false;
        }
        return true;
    }

    public boolean exceedsCellCap(Map<String, Integer> candidates) {
        if (candidates == null) return false;
        int cap = capPerTag();
        for (Integer amount : candidates.values()) {
            if (amount != null && amount > cap) return true;
        }
        return false;
    }

    public boolean canAcceptAll(Map<String, Integer> candidates) {
        return canAcceptAll(candidates, null);
    }

    public boolean canAcceptAll(Map<String, Integer> candidates, Map<String, Integer> reserved) {
        if (candidates == null || candidates.isEmpty()) return true;
        int cap = capPerTag();
        long projected = total;
        for (Map.Entry<String, Integer> entry : candidates.entrySet()) {
            String tag = entry.getKey();
            Integer amount = entry.getValue();
            if (amount == null || amount <= 0) continue;
            if (tag == null || tag.isEmpty()) return false;
            Integer held = reserved == null ? null : reserved.get(tag);
            long promised = held == null ? 0L : Math.max(0, held);
            if (get(tag) + promised + amount > cap) return false;
            projected += amount;
        }
        return projected <= Integer.MAX_VALUE;
    }

    /** Batch commits are atomic. Only the single-tag add operation permits partial acceptance. */
    public int putAll(Map<String, Integer> candidates) {
        return putAll(candidates, -1);
    }

    int putAll(Map<String, Integer> candidates, int preferredCell) {
        if (candidates == null || !canAcceptAll(candidates)) return 0;
        if (preferredCell >= 0 && preferredCell < cells.length && cells[preferredCell] == null) {
            for (Map.Entry<String, Integer> entry : candidates.entrySet()) {
                if (entry.getValue() == null || entry.getValue() <= 0) continue;
                if (!positions.containsKey(entry.getKey())) bind(entry.getKey(), preferredCell);
                break;
            }
        }
        int before = total;
        candidates.forEach((tag, amount) -> { if (amount != null && amount > 0) credit(tag, amount); });
        int accepted = total - before;
        if (accepted > 0) changed();
        return accepted;
    }

    private void credit(String tag, int amount) {
        amounts.merge(tag, amount, Integer::sum);
        total += amount;
        place(tag);
    }

    public int add(String tag, int amount) {
        if (tag == null || tag.isEmpty() || amount <= 0) return 0;
        int added = Math.min(Math.min(amount, roomFor(tag)), Integer.MAX_VALUE - total);
        if (added == 0) return 0;
        credit(tag, added);
        changed();
        return added;
    }

    public int extract(String tag, int amount) {
        int current = get(tag);
        int taken = Math.min(current, amount);
        if (taken <= 0) return 0;
        if (taken == current) {
            amounts.remove(tag);
            entryExtras.remove(tag);
            if (!isDeclared(tag)) release(tag);
        } else {
            amounts.put(tag, current - taken);
        }
        total -= taken;
        changed();
        return taken;
    }

    public Map<String, Integer> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
    }

    public Set<String> tags() {
        return snapshot().keySet();
    }

    public int totalPoints() {
        return total;
    }

    public boolean isEmpty() {
        return amounts.isEmpty();
    }

    public void clear() {
        if (amounts.isEmpty() && positions.isEmpty()) return;
        total = 0;
        amounts.clear();
        positions.clear();
        entryExtras.clear();
        Arrays.fill(cells, null);
        changed();
    }
}

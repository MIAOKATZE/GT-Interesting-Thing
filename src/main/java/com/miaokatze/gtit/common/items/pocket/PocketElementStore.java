// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;

public final class PocketElementStore {

    public static final String TOOLTIP_ELEMENT_KEY = "gtit.pocket.tooltip.element";

    private NBTTagCompound root;

    void rebind(NBTTagCompound root) {
        this.root = root;
    }

    private PocketElementStore(NBTTagCompound root) {
        this.root = root;
    }

    public static PocketElementStore attach(NBTTagCompound root) {
        return new PocketElementStore(root);
    }

    public static PocketElementStore readFrom(NBTTagCompound root) {
        return attach(root);
    }

    public static boolean isTrackedTag(String tag) {
        return PocketConstants.isPrimalTag(tag);
    }

    public static int capPerTag() {
        return PocketConstants.ELEMENT_CAP_PER_TAG;
    }

    // A malformed balance cannot be withdrawn or filled. Keep the carrier untouched.
    private int balance(String tag) {
        if (root == null || !isTrackedTag(tag)) return -1;
        NBTTagCompound elem = raw(false);
        if (elem == null) return root.hasKey(PocketConstants.ELEMENTS) ? -1 : 0;
        if (!elem.hasKey(tag)) return 0;
        int value = elem.getInteger(tag);
        return elem.hasKey(tag, 3) && value >= 0 && value <= capPerTag() ? value : -1;
    }

    public int get(String tag) {
        return Math.max(0, balance(tag));
    }

    public int roomFor(String tag) {
        int current = balance(tag);
        return current < 0 ? 0 : capPerTag() - current;
    }

    public boolean isFull(String tag) {
        return roomFor(tag) == 0;
    }

    public int total() {
        int sum = 0;
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            sum += get(tag);
        }
        return sum;
    }

    public boolean isEmpty() {
        return total() <= 0;
    }

    public Map<String, Integer> snapshot() {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            final int amount = get(tag);
            if (amount > 0) {
                out.put(tag, amount);
            }
        }
        return Collections.unmodifiableMap(out);
    }

    public boolean canAcceptAll(Map<String, Integer> candidates) {
        return checkBatch(candidates, true);
    }

    public boolean canPayAll(Map<String, Integer> bill) {
        return checkBatch(bill, false);
    }

    private boolean checkBatch(Map<String, Integer> batch, boolean credit) {
        if (batch == null) return true;
        for (Map.Entry<String, Integer> entry : batch.entrySet()) {
            Integer amount = entry.getValue();
            if (amount == null || amount <= 0) continue;
            int available = credit ? roomFor(entry.getKey()) : get(entry.getKey());
            if (amount > available) return false;
        }
        return true;
    }

    public int putAll(Map<String, Integer> candidates) {
        return transfer(candidates, true);
    }

    public int payAll(Map<String, Integer> bill) {
        return transfer(bill, false);
    }

    private int transfer(Map<String, Integer> batch, boolean credit) {
        if (batch == null || !checkBatch(batch, credit)) return 0;
        int moved = 0;
        for (Map.Entry<String, Integer> entry : batch.entrySet()) {
            Integer amount = entry.getValue();
            if (amount == null || amount <= 0) continue;
            String tag = entry.getKey();
            set(tag, balance(tag) + (credit ? amount : -amount));
            moved += amount;
        }
        return moved;
    }

    private void set(String tag, int next) {
        NBTTagCompound elem = raw(true);
        if (next > 0) {
            elem.setInteger(tag, next);
        } else {
            elem.removeTag(tag);
            pruneIfEmpty();
        }
    }

    public int add(String tag, int amount) {
        int current = balance(tag);
        if (current < 0 || amount <= 0) return 0;
        int moved = Math.min(amount, capPerTag() - current);
        if (moved > 0) set(tag, current + moved);
        return moved;
    }

    public int extract(String tag, int amount) {
        int current = balance(tag);
        if (current <= 0 || amount <= 0) return 0;
        int moved = Math.min(current, amount);
        set(tag, current - moved);
        return moved;
    }

    /** Attached stores are already live. Copy the whole subtree, including addon and timer data. */
    public void writeTo(NBTTagCompound target) {
        if (target == null) return;
        validateRoot(root);
        if (target == root) return;
        NBTTagCompound elem = raw(false);
        if (elem == null || elem.hasNoTags()) target.removeTag(PocketConstants.ELEMENTS);
        else target.setTag(PocketConstants.ELEMENTS, elem.copy());
    }

    public boolean tickDue(String key) {
        if (key == null || key.isEmpty()) {
            return true;
        }
        final NBTTagCompound elem = raw(false);
        if (elem == null || !elem.hasKey(key)) {
            return true;
        }
        final int left = elem.getInteger(key);
        if (left > 1) {
            elem.setInteger(key, left - 1);
            return false;
        }
        elem.removeTag(key);
        pruneIfEmpty();
        return true;
    }

    public void armTick(String key, int period) {
        if (key == null || key.isEmpty() || period <= 0) {
            return;
        }
        final NBTTagCompound elem = raw(true);
        if (elem != null) {
            elem.setInteger(key, period);
        }
    }

    public int tickLeft(String key) {
        final NBTTagCompound elem = raw(false);
        return elem == null || key == null || !elem.hasKey(key) ? 0 : Math.max(0, elem.getInteger(key));
    }

    public int modeMask() {
        final NBTTagCompound elem = raw(false);
        if (elem == null || !elem.hasKey(PocketConstants.ELEMENT_MODES)) {
            return PocketConstants.MAGE_MODES_DEFAULT;
        }
        return elem.getByte(PocketConstants.ELEMENT_MODES) & 0xFF;
    }

    public boolean modeOn(int bit) {
        return PocketConstants.isMageModeBit(bit) && (modeMask() & bit) != 0;
    }

    public boolean setMode(int bit, boolean on) {
        if (!PocketConstants.isMageModeBit(bit)) {
            return false;
        }
        final int current = modeMask();
        final int next = on ? (current | bit) : (current & ~bit);
        if (next == current) {
            return false;
        }
        final NBTTagCompound elem = raw(true);
        if (elem == null) {

            return false;
        }
        if (next == PocketConstants.MAGE_MODES_DEFAULT) {
            elem.removeTag(PocketConstants.ELEMENT_MODES);
        } else {
            elem.setByte(PocketConstants.ELEMENT_MODES, (byte) next);
        }
        pruneIfEmpty();
        return true;
    }

    private NBTTagCompound raw(boolean create) {
        if (root == null) {
            return null;
        }
        if (!root.hasKey(PocketConstants.ELEMENTS)) {
            if (!create) {
                return null;
            }
            root.setTag(PocketConstants.ELEMENTS, new NBTTagCompound());
        }
        final Object held = root.getTag(PocketConstants.ELEMENTS);
        if (held instanceof NBTTagCompound) {
            return (NBTTagCompound) held;
        }

        return null;
    }

    public static void validateRoot(NBTTagCompound root) {
        if (root == null) return;
        PocketInventory.requireTagType(root, PocketConstants.ELEMENTS, 10);
        NBTTagCompound elem = root.getCompoundTag(PocketConstants.ELEMENTS);
        PocketInventory.requireTagType(elem, PocketConstants.ELEMENT_MODES, 1);
        PocketInventory.requireTagType(elem, PocketConstants.ELEMENT_TICK_WAND, 3);
        PocketInventory.requireTagType(elem, PocketConstants.ELEMENT_TICK_COIN, 3);
        PocketInventory.requireTagType(elem, PocketConstants.ELEMENT_TICK_TRANSMUTE, 3);
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            PocketInventory.requireTagType(elem, tag, 3);
            if (elem.getInteger(tag) < 0 || elem.getInteger(tag) > capPerTag())
                throw new IllegalStateException("Invalid pocket element amount: " + tag);
        }
    }

    private void pruneIfEmpty() {
        final NBTTagCompound elem = raw(false);
        if (elem != null && elem.hasNoTags()) {
            root.removeTag(PocketConstants.ELEMENTS);
        }
    }
}

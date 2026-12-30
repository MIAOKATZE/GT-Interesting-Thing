// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.cleanroommc.modularui.utils.item.CombinedInvWrapper;
import com.cleanroommc.modularui.utils.item.ItemHandlerHelper;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.utils.item.RangedWrapper;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.latte.LatteSupply.Kind;

/** The bag changes the accessible range. Contents belong to the bond, never to the removable bag item. */
public final class LattePack {

    // The handbook binds 27 backpack slots and the hotbar. Backhand appends an unrelated offhand to mainInventory.
    static final int PLAYER_SLOTS = 27 + 9;

    static int playerSlots(InventoryPlayer inventory) {
        return Math.min(PLAYER_SLOTS, inventory.mainInventory.length);
    }

    public static final int CHARM = 0;
    public static final int BOOTS = 1;
    public static final int LEGS = 2;
    public static final int CHEST = 3;
    public static final int HEAD = 4;
    public static final int MELEE = 5;
    public static final int RANGED = 6;
    public static final int AMMO = 7;
    public static final int BAG = 8;
    public static final int CARGO = 9;
    public static final int CARGO_END = 36;
    public static final int CHARM_COUNT = 8;
    public static final int OFFHAND = CARGO_END + CHARM_COUNT - 1;
    public static final int SIZE = OFFHAND + 1;

    static final String SLOTS = "latte.pack";
    private final Bond bond;
    private final ItemStack[] contents = new ItemStack[SIZE - MELEE];
    private final CombinedInvWrapper items;
    // A missing mod or malformed stack must not turn an occupied slot into a writable empty slot.
    private NBTBase[] unresolved;
    private boolean ammoDirty = true;
    private boolean ammoMissing;
    private LatteGrowth.Form ammoForm;
    private int revision;
    long nextPickup;
    int scanStart;

    LattePack(Bond bond) {
        this.bond = bond;
        // The first five entries are the original Gear0..Gear4 array, also used by combat and rendering.
        items = new CombinedInvWrapper(
            new Section(bond == null ? new ItemStack[MELEE] : bond.gear, 0),
            new Section(contents, MELEE));
    }

    /** Gear0 retains its original index. Additional charms follow the final cargo slot, Pack35. */
    public static int charmSlot(int ordinal) {
        if (ordinal < 0 || ordinal >= CHARM_COUNT) throw new IndexOutOfBoundsException("Charm " + ordinal);
        return ordinal == 0 ? CHARM : CARGO_END + ordinal - 1;
    }

    public static boolean isCharmSlot(int index) {
        return index == CHARM || index >= CARGO_END && index < OFFHAND;
    }

    static boolean isCargoSlot(int index) {
        return index >= CARGO && index < CARGO_END;
    }

    int emptyCharmSlot() {
        for (int i = 0; i < CHARM_COUNT; i++) {
            int slot = charmSlot(i);
            if (!locked(slot) && getStackInSlot(slot) == null) return slot;
        }
        return -1;
    }

    boolean hasCharm(LatteCharm.Kind kind, int except) {
        for (int i = 0; i < CHARM_COUNT; i++) {
            int slot = charmSlot(i);
            if (slot == except) continue;
            ItemStack stack = getStackInSlot(slot);
            if (stack != null && stack.stackSize > 0 && stack.getItem() instanceof LatteCharm c && c.kind == kind)
                return true;
        }
        return false;
    }

    public ItemStack getStackInSlot(int index) {
        return items.getStackInSlot(index);
    }

    /** Call after a weapon changes its durability, charge, magazine or stack count in place. */
    public void used(int index) {
        ItemStack stack = getStackInSlot(index);
        if (stack != null && stack.stackSize <= 0) items.setStackInSlot(index, null);
        else changed();
    }

    private void changed() {
        revision++;
        ammoDirty = true;
        if (bond != null) bond.changed();
    }

    int revision() {
        return revision;
    }

    /** The handbook asks from several widgets. Re-evaluate only after slot contents change. */
    boolean needsAmmo(LatteGrowth.Form form) {
        if (ammoDirty || form != ammoForm) {
            ammoForm = form;
            ammoMissing = LatteWeapons.hasRanged(this, form) && !LatteWeapons.hasAmmo(this, form);
            ammoDirty = false;
        }
        return ammoMissing;
    }

    public int capacity() {
        return capacity(LatteSupply.kind(getStackInSlot(BAG)));
    }

    static int capacity(Kind kind) {
        return kind == Kind.FRAME ? 27 : kind == Kind.PACK ? 18 : 9;
    }

    boolean fits(Kind kind) {
        for (int i = CARGO + capacity(kind); i < CARGO_END; i++) {
            if (locked(i) || getStackInSlot(i) != null) return false;
        }
        return true;
    }

    private boolean accessible(int index) {
        return index >= 0 && index < SIZE && !locked(index) && (!isCargoSlot(index) || index < CARGO + capacity());
    }

    boolean canTake(int index) {
        return accessible(index) && (index != BAG || fits(null));
    }

    boolean accepts(int index, ItemStack stack) {
        if (!accessible(index) || stack == null || stack.stackSize <= 0 || stack.getItem() == null) return false;
        if (isCharmSlot(index)) return stack.getItem() instanceof LatteCharm c && !hasCharm(c.kind, index);
        if (index == OFFHAND) return LatteShield.accepts(stack) || LatteHandOffer.isFood(stack);
        if (index <= HEAD) return stack.getItem() instanceof ItemArmor armor && armor.armorType == HEAD - index;
        if (index < BAG) return !LatteShield.accepts(stack) && LatteWeapons.accepts(index, stack)
            && (index != RANGED || LatteWeapons.kind(stack) != LatteWeapons.Kind.CROSS || cargo(stack));
        if (index == BAG) {
            Kind kind = LatteSupply.kind(stack);
            return (kind == Kind.PACK || kind == Kind.FRAME) && fits(kind);
        }
        return cargo(stack);
    }

    static boolean cargo(ItemStack stack) {
        if (stack.getItem() instanceof ItemNekoDimensionPocket) return false;
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) return true;
        boolean chamber = tag.hasKey("InfiTool", 10) && tag.getCompoundTag("InfiTool")
            .hasKey("LoadedItem");
        return (!chamber || LatteWeapons.loadedBolt(stack)) && !nested(tag, 0, chamber);
    }

    // Backpacks use different keys across mods. Look for serialized item stacks, including lists in BlockEntityTag.
    static boolean nested(NBTTagCompound tag, int depth, boolean boltPath) {
        // Only the prepaid bolt itself is exempt. Its tag and every sibling are still scanned.
        boolean bolt = boltPath && depth == 2;
        if (depth >= 12 || !bolt && tag.hasKey("id") && tag.hasKey("Count")) return true;
        for (String key : tag.func_150296_c()) {
            NBTBase value = tag.getTag(key);
            if (value instanceof NBTTagCompound child) {
                boolean next = boltPath
                    && (depth == 0 && key.equals("InfiTool") || depth == 1 && key.equals("LoadedItem"));
                if (nested(child, depth + 1, next)) return true;
            }
            if (value instanceof NBTTagList list && nestedList(list, depth + 1)) return true;
        }
        return false;
    }

    private static boolean nestedList(NBTTagList list, int depth) {
        if (depth >= 12) return true;
        if (list.func_150303_d() == 10) {
            for (int i = 0; i < list.tagCount(); i++) {
                if (nested(list.getCompoundTagAt(i), depth, false)) return true;
            }
        } else if (list.func_150303_d() == 9) {
            // 1.7.10 exposes no indexed list-of-lists getter. Consume a copy only for this uncommon shape.
            NBTTagList copy = (NBTTagList) list.copy();
            for (int i = copy.tagCount() - 1; i >= 0; i--) {
                if (!(copy.removeTag(i) instanceof NBTTagList child) || nestedList(child, depth + 1)) return true;
            }
        }
        return false;
    }

    /** Ground pickups never auto-equip. The input stack remains owned by the entity. */
    int deposit(ItemStack stack, boolean simulate) {
        if (stack == null || stack.stackSize <= 0 || stack.getItem() == null || !cargo(stack)) return 0;
        RangedWrapper cargo = new RangedWrapper(items, CARGO, CARGO + capacity());
        ItemStack rest = ItemHandlerHelper.insertItemStacked(cargo, simulate ? stack : stack.copy(), simulate);
        return stack.stackSize - (rest == null ? 0 : rest.stackSize);
    }

    int limit(int index) {
        return items.getSlotLimit(index);
    }

    ItemStack takeFood() {
        int end = CARGO + capacity();
        ItemStack serving = LatteHunger.take(items, OFFHAND, CARGO, end, true, false);
        for (int i = CARGO; serving == null && i < end; i++) {
            serving = LatteHunger.take(items, i, CARGO, end, true, false);
        }
        return serving;
    }

    void set(int index, ItemStack stack) {
        if (locked(index)) return;
        // The client receives slot swaps as separate packets. Only a live bond can judge the final loadout.
        if (bond != null && stack != null
            && (isCharmSlot(index) || index == OFFHAND)
            && (stack.stackSize > Math.min(limit(index), stack.getMaxStackSize()) || !accepts(index, stack))) return;
        items.setStackInSlot(index, stack);
    }

    ItemStack insert(int index, ItemStack stack, boolean simulate) {
        return accepts(index, stack) ? items.insertItem(index, stack, simulate) : stack;
    }

    ItemStack extract(int index, int amount, boolean simulate) {
        return amount > 0 && canTake(index) ? items.extractItem(index, amount, simulate) : null;
    }

    /** Shift already credited the player. Debit a take-only legacy stack without authorizing new inserts. */
    boolean reduceLegacy(int index, ItemStack remainder) {
        if (remainder == null || remainder.stackSize <= 0 || !canTake(index)) return false;
        ItemStack source = getStackInSlot(index);
        if (source == null || remainder.stackSize >= source.stackSize
            || !source.isItemEqual(remainder)
            || !ItemStack.areItemStackTagsEqual(source, remainder)
            || accepts(index, source) && source.stackSize <= Math.min(limit(index), source.getMaxStackSize()))
            return false;
        items.setStackInSlot(index, remainder.copy());
        return true;
    }

    /** Prefer the source, then any usable cargo slot. Never use the owner's inventory or a hidden row. */
    ItemStack putBack(int slot, ItemStack stack) {
        // Only a verified lift can undo a take from a legacy slot. Never redistribute a forbidden stack.
        ItemStack rest = accessible(slot) && (isCargoSlot(slot) || slot == OFFHAND && LatteHunger.edible(stack))
            ? items.insertItem(slot, stack, false)
            : insert(slot, stack, false);
        if (rest == null) return null;
        int stored = deposit(rest, false);
        if (stored >= rest.stackSize) return null;
        rest.stackSize -= stored;
        // A legal 27 -> 18 swap can fill every remaining slot. Undo it only in the save copy,
        // or on close if neither inventory can hold the frame. The reopened row was empty at swap time.
        if (slot == BAG && rest.stackSize == 1
            && LatteSupply.kind(rest) == Kind.FRAME
            && LatteSupply.kind(getStackInSlot(BAG)) == Kind.PACK
            && fits(Kind.PACK)) {
            ItemStack smaller = getStackInSlot(BAG);
            if (smaller.stackSize == 1 && cargo(smaller)) {
                set(BAG, rest);
                set(CARGO + capacity(Kind.PACK), smaller);
                return null;
            }
        }
        return rest;
    }

    /** Vanilla omits the cursor from a player's save. Project it back onto a detached pack for this save only. */
    LattePack includingCursor(int slot, ItemStack stack) {
        LattePack snapshot = snapshot();
        return snapshot.putBack(slot, stack.copy()) == null ? snapshot : this;
    }

    /** A swap occupies the original return slot. Check the new capacity and available cargo before taking it. */
    boolean canSwap(int slot, ItemStack incoming) {
        ItemStack outgoing = getStackInSlot(slot);
        if (outgoing == null || incoming == null
            || outgoing.isItemEqual(incoming) && ItemStack.areItemStackTagsEqual(outgoing, incoming)) return true;
        LattePack snapshot = snapshot();
        snapshot.set(slot, incoming.copy());
        return snapshot.putBack(slot, outgoing.copy()) == null;
    }

    private LattePack snapshot() {
        LattePack snapshot = new LattePack(null);
        snapshot.unresolved = unresolved;
        for (int i = 0; i < SIZE; i++) {
            ItemStack existing = getStackInSlot(i);
            if (existing != null) snapshot.set(i, existing.copy());
        }
        return snapshot;
    }

    void write(NBTTagCompound tag) {
        for (int i = MELEE; i < SIZE; i++) writeSlot(tag, "Pack" + i, i);
    }

    void read(NBTTagCompound tag) {
        revision++;
        ammoDirty = true;
        for (int i = MELEE; i < SIZE; i++) contents[i - MELEE] = readSlot(tag, "Pack" + i, i);
    }

    boolean locked(int index) {
        return unresolved != null && index >= 0 && index < SIZE && unresolved[index] != null;
    }

    void writeSlot(NBTTagCompound tag, String key, int index) {
        if (locked(index)) {
            tag.setTag(key, unresolved[index].copy());
            return;
        }
        ItemStack stack = getStackInSlot(index);
        if (stack == null) {
            tag.removeTag(key);
            return;
        }
        NBTTagCompound data = stack.writeToNBT(new NBTTagCompound());
        // Vanilla saves a numeric id. Keep a name alongside it to detect reassignment between modpacks.
        String name = Item.itemRegistry.getNameForObject(stack.getItem());
        if (name != null && !name.isEmpty()) data.setString("gtitItem", name);
        tag.setTag(key, data);
    }

    ItemStack readSlot(NBTTagCompound tag, String key, int index) {
        if (unresolved != null) unresolved[index] = null;
        NBTBase raw = tag.getTag(key);
        if (raw == null) return null;
        if (raw instanceof NBTTagCompound data) {
            // An intentionally retired item must not lock a charm slot or prevent shrinking a bag forever.
            if (data.hasKey("gtitItem", 8) && LatteSupply.retired(data.getString("gtitItem"))) return null;
            try {
                ItemStack stack = resolve((NBTTagCompound) data.copy());
                if (stack != null) return stack;
            } catch (RuntimeException | LinkageError ignored) {
                // Preserve the exact payload and retry when the world next loads with its dependencies.
            }
        }
        if (unresolved == null) unresolved = new NBTBase[SIZE];
        unresolved[index] = raw.copy();
        return null;
    }

    private static ItemStack resolve(NBTTagCompound data) {
        if (!data.hasKey("id", 2) || !data.hasKey("Count", 1)
            || data.getByte("Count") <= 0
            || data.hasKey("Damage") && !data.hasKey("Damage", 2)
            || data.hasKey("tag") && !data.hasKey("tag", 10)) return null;
        if (!data.hasKey("gtitItem")) return ItemStack.loadItemStackFromNBT(data);
        if (!data.hasKey("gtitItem", 8) || data.getString("gtitItem")
            .isEmpty()) return null;
        if (!(Item.itemRegistry.getObject(data.getString("gtitItem")) instanceof Item item)) return null;
        int id = Item.getIdFromItem(item);
        if (id < 0) return null;
        data.setShort("id", (short) id);
        ItemStack stack = ItemStack.loadItemStackFromNBT(data);
        return stack != null && stack.getItem() == item ? stack : null;
    }

    private final class Section extends ItemStackHandler {

        private final int offset;

        Section(ItemStack[] stacks, int offset) {
            super(stacks);
            this.offset = offset;
        }

        @Override
        public int getSlotLimit(int slot) {
            int index = slot + offset;
            if (locked(index)) return 0;
            if (index == OFFHAND) return LatteShield.accepts(getStackInSlot(slot)) ? 1 : 64;
            return index == AMMO || isCargoSlot(index) ? 64 : 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            changed();
        }
    }
}

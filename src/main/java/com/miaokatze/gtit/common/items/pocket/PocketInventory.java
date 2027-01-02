// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.utils.fluid.FluidStackTank;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.miaokatze.gtit.main.GTInterestingThing;

/** One live inventory per carrier. Persistence and Forge fluid projections have no independent mutable totals. */
public final class PocketInventory {

    public static final int STORAGE_SLOTS = PocketConstants.GHOST_ITEM_SLOT_LIMIT;
    public static final int FLUID_INTERACTION_SLOTS = PocketConstants.FLUID_INTERACTION_TOTAL;

    public static final int DISTILL_INPUT_SLOTS = 12;
    public static final int BIND_SLOTS = 1;

    public static final int UPGRADE_SLOTS = PocketConstants.UPGRADE_SLOTS;
    public static final int FLUID_TANK_COUNT = PocketConstants.FLUID_TANK_TOTAL;

    public static final int FLUID_INTERACTION_PER_GROUP = PocketConstants.FLUID_COLUMN_COUNT
        * PocketConstants.FLUID_INTERACTION_PER_COLUMN;

    private final PocketStorageCodec codec = new PocketStorageCodec();
    private boolean dirty;
    private long revision;
    private long publishedRevision;
    private Runnable onDirty;
    private int rawRewriteDepth;

    private int placementIntentSlot = -1;
    private String placementIntentKey = null;

    private int lastRejectedPlacementSlot = -1;
    private final ItemStackHandler storage = newStorageGroup(STORAGE_SLOTS);
    private final ItemStackHandler fluidInteraction = newSlotGroup(FLUID_INTERACTION_SLOTS);
    private final ItemStackHandler distillInput = newSlotGroup(DISTILL_INPUT_SLOTS);
    private final ItemStackHandler bindSlot = newSlotGroup(BIND_SLOTS);
    private final ItemStackHandler upgradeCells = newUpgradeGroup(UPGRADE_SLOTS);
    private final PocketTank[] tanks = new PocketTank[FLUID_TANK_COUNT];

    private java.util.function.BooleanSupplier capacityProbe = () -> false;
    private java.util.function.BooleanSupplier stackProbe = () -> false;
    private java.util.function.IntSupplier stackCountProbe = () -> 1;
    private java.util.function.IntSupplier capacityCountProbe = () -> PocketConstants.CAPACITY_UPGRADE_MAX_COUNT;
    private PocketEssenceStore essence;

    private PocketElementStore elements;
    private NBTTagCompound carrierRoot;
    private PocketCellBindings bindings;
    private PocketFilterConfig filters;
    private final java.util.Map<String, Integer> essenceDeltas = new java.util.LinkedHashMap<>();

    private final java.util.Map<String, Integer> essenceLastSeen = new java.util.LinkedHashMap<>();

    private PocketInventory() {
        for (int i = 0; i < tanks.length; i++) tanks[i] = new PocketTank(this::fluidTankCapacity, this::markDirty);
    }

    /** Cheap guard for independent passive writers. Full decoding also validates the actual contents. */
    public static boolean supportsFormat(NBTTagCompound root) {
        return PocketStorageCodec.supports(root);
    }

    /** Read-only prefilters, never a substitute for decoding before a mutation. */
    public static boolean containsStoredItem(NBTTagCompound root, Item first, Item second) {
        if (root == null || !supportsFormat(root) || !root.hasKey(PocketConstants.ITEM_CONTENTS, 10)) return false;
        NBTTagList items = root.getCompoundTag(PocketConstants.ITEM_CONTENTS)
            .getTagList("Items", 10);
        int firstId = first == null ? -1 : Item.getIdFromItem(first);
        int secondId = second == null ? -1 : Item.getIdFromItem(second);
        for (int i = 0; i < items.tagCount(); i++) {
            NBTTagCompound entry = items.getCompoundTagAt(i);
            int id = entry.getInteger("id");
            if (id > 0 && (id == firstId || id == secondId) && entry.getInteger("Count") > 0) return true;
        }
        return false;
    }

    public static boolean hasPrimalStock(NBTTagCompound root) {
        if (root == null || !supportsFormat(root) || !root.hasKey(PocketConstants.ESSENCE, 10)) return false;
        NBTTagList aspects = root.getCompoundTag(PocketConstants.ESSENCE)
            .getTagList(PocketConstants.ASPECTS, 10);
        for (int i = 0; i < aspects.tagCount(); i++) {
            NBTTagCompound aspect = aspects.getCompoundTagAt(i);
            if (aspect.getShort(PocketConstants.ASPECT_AMOUNT) > 0
                && PocketConstants.isPrimalTag(aspect.getString(PocketConstants.ASPECT_KEY))) return true;
        }
        return false;
    }

    public static PocketInventory readFrom(NBTTagCompound root) {
        PocketStorageCodec.checkVersion(root);
        if (root == null) root = new NBTTagCompound();
        PocketElementStore.validateRoot(root);
        PocketInventory inventory = new PocketInventory();
        inventory.carrierRoot = root;
        inventory.capacityProbe = () -> PocketUpgradeSwitches
            .isActive(inventory.carrierRoot, PocketUpgradeType.CAPACITY);
        inventory.stackProbe = () -> PocketUpgradeSwitches.isActive(inventory.carrierRoot, PocketUpgradeType.STACK);
        inventory.stackCountProbe = () -> PocketUpgrades.stackUpgradeCount(inventory.carrierRoot);
        inventory.capacityCountProbe = () -> PocketUpgrades.capacityUpgradeCount(inventory.carrierRoot);
        inventory.filters = PocketFilterConfig.tryLoad(root);
        if (inventory.filters == null)
            throw new IllegalStateException("Unresolved pocket filters; original NBT retained");
        inventory.bindings = inventory.codec.readBindings(root);
        inventory.elements = PocketElementStore.attach(root);
        inventory.essence = PocketEssenceStore.readFrom(
            root,
            tag -> PocketEssenceIntake.isDeclaredEssenceTag(inventory.filters, tag),
            () -> PocketConstants
                .essenceCapPerTag(PocketUpgrades.hasUpgrade(inventory.carrierRoot, PocketUpgradeType.STACK)));
        inventory.essence.onChange(inventory::markDirty);
        inventory.codec.load(inventory, root, inventory.tanks);

        // Older capacity upgrades were permanent and recorded only an installed bit.
        ItemStack capacityDisplay = inventory.upgradeCells.getStackInSlot(PocketUpgradeType.CAPACITY.ordinal());
        if (capacityDisplay != null && PocketUpgrades.hasUpgrade(root, PocketUpgradeType.CAPACITY)) {
            capacityDisplay.stackSize = PocketUpgrades.capacityUpgradeCount(root);
        }
        inventory.clearEssenceDeltas();
        inventory.dirty = false;
        inventory.revision = 0;
        return inventory;
    }

    private static long nextUnreadableWarning;

    public static PocketInventory tryReadFrom(NBTTagCompound root) {
        try {
            return readFrom(root);
        } catch (RuntimeException | LinkageError failure) {
            long now = System.nanoTime();
            if (nextUnreadableWarning == 0 || now - nextUnreadableWarning >= 0) {
                nextUnreadableWarning = now + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
                GTInterestingThing.LOG.error("[pocket] Unreadable inventory retained; operation rejected", failure);
            }
            return null;
        }
    }

    public void writeTo(NBTTagCompound root) {
        if (root == null) return;
        PocketStorageCodec.checkVersion(carrierRoot);
        codec.publish(this, tanks, root);
    }

    void committedTo(NBTTagCompound root, long encodedRevision) {
        attachCarrierRoot(root);
        publishedRevision = encodedRevision;
        if (revision != encodedRevision) return;
        clearEssenceDeltas();
        markClean();
    }

    void attachCarrierRoot(NBTTagCompound root) {
        carrierRoot = root;
        elements.rebind(root);
    }

    public void persistTo(ItemStack carrier) {
        if (carrier == null) throw new IllegalArgumentException("Missing pocket carrier");
        long encodedRevision = revision;
        NBTTagCompound root = prepareRoot(carrier.getTagCompound());
        writeTo(root);
        carrier.setTagCompound(root);
        committedTo(root, encodedRevision);
    }

    static NBTTagCompound prepareRoot(NBTTagCompound original) {
        return PocketStorageCodec.prepare(original);
    }

    static void requireTagType(NBTTagCompound root, String key, int type) {
        if (root.hasKey(key) && !root.hasKey(key, type))
            throw new IllegalStateException("Invalid pocket tag " + key + "; original NBT retained");
    }

    static NBTTagList readList(NBTTagCompound root, String key, int elementType) {
        requireTagType(root, key, 9);
        NBTTagList list = root.getTagList(key, elementType);

        if (root.hasKey(key) && ((NBTTagList) root.getTag(key)).tagCount() != list.tagCount())
            throw new IllegalStateException("Invalid pocket list " + key + "; original NBT retained");
        return list;
    }

    private ItemStackHandler newSlotGroup(final int size) {
        return new ItemStackHandler(size) {

            @Override
            protected void onContentsChanged(int slot) {
                PocketInventory.this.markDirty();
            }
        };
    }

    private ItemStackHandler newStorageGroup(int size) {
        return new ItemStackHandler(size) {

            @Override
            protected void onContentsChanged(int slot) {
                if (rawRewriteDepth == 0) declareMemoryFromPlacement(slot);
                markDirty();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (isPocket(stack)) return false;
                recordPlacementIntent(slot, stack);
                if (!isGhostItemSlot(slot)) return true;
                String key = stack == null ? "" : PocketAeChannelOps.contentKey(stack);
                boolean accepted = filters.allowsPlayerPlacement(PocketFilterConfig.Kind.ITEM, slot, key);
                if (!accepted) lastRejectedPlacementSlot = slot;
                return accepted;
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                // MUI2's programmatic insert bypasses isItemValid. Never consume a nested carrier.
                if (isPocket(stack) || stack != null && stack.stackSize <= 0) return stack;
                return super.insertItem(slot, stack, simulate);
            }

            @Override
            public void setStackInSlot(int slot, ItemStack stack) {
                ItemStack previous = getStackInSlot(slot);
                if (rawRewriteDepth > 0 || stack == null
                    || stack.stackSize <= 0
                    || previous == stack
                    || shrinking(previous, stack)) {
                    super.setStackInSlot(slot, stack);
                    return;
                }
                int limit = getStackLimit(slot, stack);
                if (limit <= 0 || stack.stackSize <= limit) {
                    super.setStackInSlot(slot, stack);
                    return;
                }
                // This API cannot return a remainder. Route excess to free slots, keeping any
                // unaccepted items in the source slot so a full inventory never deletes them.
                ItemStack excess = stack.copy();
                excess.stackSize -= limit;
                stack.stackSize = limit;
                super.setStackInSlot(slot, stack);
                int left = excess.stackSize - depositIntoStorage(excess);
                if (left > 0) {
                    stack.stackSize += left;
                    markDirty();
                }
            }

            @Override
            public int getSlotLimit(int slot) {
                int count = storageStackUpgradeCount();
                return count == 0 ? PocketConstants.STORAGE_SLOT_LIMIT_BASE
                    : PocketConstants.STORAGE_LIMIT_PER_STACK_UPGRADE * count;
            }

            @Override
            protected int getStackLimit(int slot, ItemStack stack) {
                return effectiveStorageLimit(storageStackUpgradeCount(), stack);
            }
        };
    }

    private static boolean shrinking(ItemStack previous, ItemStack next) {
        return previous != null && next.stackSize <= previous.stackSize
            && next.isItemEqual(previous)
            && ItemStack.areItemStackTagsEqual(previous, next);
    }

    private static boolean isPocket(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemNekoDimensionPocket;
    }

    /** The client uses SYNC_UPGRADE_ACTIVE to avoid predicting with stale carrier NBT. */
    boolean storageStackUpgraded() {
        return stackProbe.getAsBoolean();
    }

    public static int effectiveStorageLimit(boolean stackUpgraded, ItemStack stack) {
        return effectiveStorageLimit(stackUpgraded ? 1 : 0, stack);
    }

    public static int effectiveStorageLimit(int upgradeCount, ItemStack stack) {
        if (stack == null) {
            return 0;
        }
        final int max = stack.getMaxStackSize();
        if (upgradeCount <= 0) {
            return Math.min(PocketConstants.STORAGE_SLOT_LIMIT_BASE, max);
        }
        if (max == 1) {
            return 1;
        }
        return PocketConstants.STORAGE_LIMIT_PER_STACK_UPGRADE
            * Math.min(upgradeCount, PocketConstants.STACK_UPGRADE_MAX_COUNT);
    }

    public int storageStackUpgradeCount() {
        return storageStackUpgraded()
            ? Math.max(1, Math.min(PocketConstants.STACK_UPGRADE_MAX_COUNT, stackCountProbe.getAsInt()))
            : 0;
    }

    public void setStackCountProbe(java.util.function.IntSupplier probe) {
        stackCountProbe = probe == null ? () -> 1 : probe;
    }

    boolean capacityUpgradeActive() {
        return capacityProbe.getAsBoolean();
    }

    public int capacityUpgradeCount() {
        return capacityUpgradeActive()
            ? Math.max(1, Math.min(PocketConstants.CAPACITY_UPGRADE_MAX_COUNT, capacityCountProbe.getAsInt()))
            : 0;
    }

    public void setCapacityCountProbe(java.util.function.IntSupplier probe) {
        capacityCountProbe = probe == null ? () -> PocketConstants.CAPACITY_UPGRADE_MAX_COUNT : probe;
    }

    long fluidTankCapacity() {
        return PocketConstants.fluidTankCapacityMl(capacityUpgradeCount());
    }

    int essenceCapPerTag() {
        return PocketConstants.essenceCapPerTag(storageStackUpgraded());
    }

    public void setUpgradeProbes(java.util.function.BooleanSupplier capacity,
        java.util.function.BooleanSupplier stack) {
        this.capacityProbe = capacity == null ? () -> false : capacity;
        this.stackProbe = stack == null ? () -> false : stack;
        syncEssenceCapProbe();
    }

    public void setClientStackMirror(java.util.function.BooleanSupplier stackActive) {
        if (stackActive == null) {
            return;
        }
        this.stackProbe = stackActive;
        syncEssenceCapProbe();
    }

    private void syncEssenceCapProbe() {
        if (essence != null) {
            essence.setCapPerTag(this::essenceCapPerTag);
        }
    }

    private ItemStackHandler newUpgradeGroup(final int size) {
        return new ItemStackHandler(size) {

            @Override
            public int getSlotLimit(int slot) {
                return (slot == PocketUpgradeType.STACK.ordinal() || slot == PocketUpgradeType.CAPACITY.ordinal())
                    ? PocketConstants.STACK_UPGRADE_MAX_COUNT
                    : 1;
            }

            @Override
            protected void onContentsChanged(int slot) {
                PocketInventory.this.markDirty();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return acceptsUpgradeCell(slot, stack);
            }
        };
    }

    public static boolean acceptsUpgradeCell(int slot, ItemStack stack) {
        if (slot < 0 || slot >= PocketConstants.UPGRADE_SLOTS) {
            return false;
        }
        final PocketUpgradeType type = ItemPocketUpgrade.getType(stack);
        return type != null && type.ordinal() == slot;
    }

    private void declareMemoryFromPlacement(int slot) {

        final ItemStack placed = storage.getStackInSlot(slot);
        if (placed == null || placed.stackSize <= 0) {
            return;
        }
        final int intentSlot = placementIntentSlot;
        final String intentKey = placementIntentKey;

        placementIntentSlot = -1;
        placementIntentKey = null;
        if (slot != intentSlot || intentKey == null || intentKey.isEmpty()) {
            return;
        }
        if (!filters.memoryPendingForPlacement(PocketFilterConfig.Kind.ITEM, slot)) {
            return;
        }

        final String actualKey = PocketAeChannelOps.contentKey(placed);
        if (!intentKey.equals(actualKey)) {
            return;
        }
        final PocketFilterConfig.Filter payload = PocketFilterConfig.parseKey(actualKey);

        filters.declare(PocketFilterConfig.Kind.ITEM, slot, payload);
    }

    private void recordPlacementIntent(int slot, ItemStack stack) {
        placementIntentSlot = -1;
        placementIntentKey = null;
        if (stack == null || stack.stackSize <= 0) {
            return;
        }
        if (!filters.memoryPendingForPlacement(PocketFilterConfig.Kind.ITEM, slot)) {
            return;
        }
        placementIntentSlot = slot;
        placementIntentKey = PocketAeChannelOps.contentKey(stack);
    }

    public int consumeRejectedPlacementSlot() {
        final int slot = lastRejectedPlacementSlot;
        lastRejectedPlacementSlot = -1;
        return slot;
    }

    public boolean isDirty() {
        return dirty;
    }

    void onDirty(Runnable listener) {
        onDirty = listener;
    }

    public long revision() {
        return revision;
    }

    long publishedRevision() {
        return publishedRevision;
    }

    public void markDirty() {
        dirty = true;
        revision++;
        if (onDirty != null) onDirty.run();
    }

    public void markClean() {
        this.dirty = false;
    }

    public void beginStorageRawRewrite() {
        rawRewriteDepth++;
    }

    public void endStorageRawRewrite() {
        if (rawRewriteDepth == 0) throw new IllegalStateException("Unbalanced pocket storage rewrite");
        rawRewriteDepth--;
    }

    public ItemStackHandler storage() {
        return storage;
    }

    public ItemStackHandler fluidInteraction() {
        return fluidInteraction;
    }

    public ItemStackHandler distillInput() {
        return distillInput;
    }

    public ItemStackHandler bindSlot() {
        return bindSlot;
    }

    public ItemStackHandler upgradeGroup() {
        return upgradeCells;
    }

    public PocketEssenceStore essence() {
        return essence;
    }

    public PocketElementStore elements() {
        return elements;
    }

    public void recordEssenceDelta(String tag, int delta) {
        if (tag == null || tag.isEmpty() || delta == 0) {
            return;
        }
        mergeEssenceDelta(tag, delta);
        final int seen = essenceLastSeen.get(tag) == null ? 0 : essenceLastSeen.get(tag);
        essenceLastSeen.put(tag, seen + delta);
    }

    public java.util.Map<String, Integer> essenceDeltas() {
        reconcileEssenceDeltas();
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(essenceDeltas));
    }

    public void clearEssenceDeltas() {
        essenceDeltas.clear();
        essenceLastSeen.clear();
        essenceLastSeen.putAll(essence.snapshot());
    }

    private void reconcileEssenceDeltas() {
        final java.util.Map<String, Integer> now = essence.snapshot();
        final java.util.Set<String> tags = new java.util.LinkedHashSet<>();
        tags.addAll(now.keySet());
        tags.addAll(essenceLastSeen.keySet());

        for (final String tag : tags) {
            final int current = now.get(tag) == null ? 0 : now.get(tag);
            final int seen = essenceLastSeen.get(tag) == null ? 0 : essenceLastSeen.get(tag);
            final int drift = current - seen;
            if (drift != 0) {
                mergeEssenceDelta(tag, drift);
            }
        }
        essenceLastSeen.clear();
        essenceLastSeen.putAll(now);
    }

    private void mergeEssenceDelta(String tag, int delta) {
        final int merged = (essenceDeltas.get(tag) == null ? 0 : essenceDeltas.get(tag)) + delta;
        if (merged == 0) {
            essenceDeltas.remove(tag);
        } else {
            essenceDeltas.put(tag, merged);
        }
    }

    public PocketCellBindings bindings() {
        return bindings;
    }

    public PocketFilterConfig filters() {
        return filters;
    }

    public void replaceEssence(PocketEssenceStore store) {
        this.essence.onChange(null);
        this.essence = store == null ? PocketEssenceStore.readFrom(new NBTTagCompound()) : store;
        this.essence.onChange(this::markDirty);
        markDirty();

        clearEssenceDeltas();

        syncEssenceCapProbe();
    }

    public void replaceBindings(PocketCellBindings table) {
        this.bindings = table == null ? PocketCellBindings.readFrom(new NBTTagCompound()) : table;
        markDirty();
    }

    public void replaceFilters(PocketFilterConfig config) {
        this.filters = config == null ? PocketFilterConfig.readFrom(new NBTTagCompound()) : config;
        markDirty();
    }

    public ItemStack storageStack(int index) {
        return storage.getStackInSlot(index);
    }

    public static int tankOfInteractionSlot(int interactionIndex) {
        final int group = interactionIndex / FLUID_INTERACTION_PER_GROUP;
        final int columnInGroup = interactionIndex % PocketConstants.FLUID_COLUMN_COUNT;
        return group * PocketConstants.FLUID_COLUMN_COUNT + columnInGroup;
    }

    public static int groupOfInteractionSlot(int interactionIndex) {
        return interactionIndex / FLUID_INTERACTION_PER_GROUP;
    }

    public static boolean isLowerInteractionRow(int interactionIndex) {
        return interactionIndex % FLUID_INTERACTION_PER_GROUP >= PocketConstants.FLUID_COLUMN_COUNT;
    }

    public static int partnerInteractionSlotOf(int interactionIndex) {
        final int groupStart = interactionIndex - interactionIndex % FLUID_INTERACTION_PER_GROUP;
        final int columnInGroup = interactionIndex % PocketConstants.FLUID_COLUMN_COUNT;
        return isLowerInteractionRow(interactionIndex) ? groupStart + columnInGroup
            : groupStart + PocketConstants.FLUID_COLUMN_COUNT + columnInGroup;
    }

    public static int outputInteractionSlotOf(int interactionIndex) {
        return isLowerInteractionRow(interactionIndex) ? interactionIndex : partnerInteractionSlotOf(interactionIndex);
    }

    public static int inputInteractionSlotOf(int interactionIndex) {
        return isLowerInteractionRow(interactionIndex) ? partnerInteractionSlotOf(interactionIndex) : interactionIndex;
    }

    public static boolean isValidTank(int tank) {
        return tank >= 0 && tank < FLUID_TANK_COUNT;
    }

    public FluidStackTank tankAt(int tank) {
        return tanks[tank].view();
    }

    public static int tankCount() {
        return FLUID_TANK_COUNT;
    }

    public boolean isGhostItemSlot(int index) {
        return filters.at(PocketFilterConfig.Kind.ITEM, index) != null;
    }

    public int nextSortableStorageSlot(int from) {
        final int size = storage.getSlots();
        int index = Math.max(0, from);
        while (index < size && isGhostItemSlot(index)) {
            index++;
        }
        return index;
    }

    /** First merge compatible stacks, then consume free slots. Never mutate the offered stack. */
    public int depositIntoStorage(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0 || isPocket(stack)) return 0;
        ItemStack rest = stack.copy();
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = nextSortableStorageSlot(0); slot
                < storage.getSlots(); slot = nextSortableStorageSlot(slot + 1)) {
                if ((storageStack(slot) == null) != (pass == 1)) continue;
                rest = storage.insertItem(slot, rest, false);
                if (rest == null) return stack.stackSize;
            }
        }
        return stack.stackSize - rest.stackSize;
    }

    public int fluidBarRoom(int tank, FluidStack probe) {
        return probe == null || probe.amount <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, fluidBarRoomL(tank, probe));
    }

    public long fluidBarRoomL(int tank, FluidStack probe) {
        return isValidTank(tank) ? tanks[tank].room(probe) : 0L;
    }

    public static int barRoom(int capacity, int currentAmount, boolean compatible) {
        if (!compatible || capacity <= 0) {
            return 0;
        }
        return Math.max(0, capacity - Math.max(0, currentAmount));
    }

    public int depositFluidIntoBar(int tank, FluidStack fluid) {
        return fillOwnTank(tank, fluid);
    }

    public int fillOwnTank(int tank, FluidStack fluid) {
        return fluid == null ? 0 : (int) fillOwnTankL(tank, fluid, fluid.amount);
    }

    public FluidStack ownTankFluid(int tank) {
        return isValidTank(tank) ? tanks[tank].sample() : null;
    }

    public int drainOwnTank(int tank, int milliBuckets) {
        return (int) drainOwnTankL(tank, milliBuckets);
    }

    public long fillOwnTankL(int tank, Fluid fluid, long amount) {
        if (fluid == null || amount <= 0 || !isValidTank(tank)) return 0;
        return fillOwnTankL(tank, new FluidStack(fluid, 1), amount);
    }

    public long fillOwnTankL(int tank, FluidStack sample, long amount) {
        return isValidTank(tank) ? tanks[tank].fill(sample, amount, true) : 0;
    }

    public long drainOwnTankL(int tank, long amount) {
        return isValidTank(tank) ? tanks[tank].take(amount) : 0;
    }

    public long tankTruthAt(int tank) {
        return isValidTank(tank) ? tanks[tank].balance() : 0;
    }
}

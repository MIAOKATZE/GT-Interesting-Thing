// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.item.IItemHandlerModifiable;
import com.cleanroommc.modularui.utils.item.InvWrapper;
import com.cleanroommc.modularui.utils.item.ItemHandlerHelper;
import com.cleanroommc.modularui.utils.item.RangedWrapper;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.latte.LatteChannel.Cue;

/** The client holds an empty mirror until normal Container packets arrive. Only the server owns a bond. */
public final class LatteContainer extends ModularContainer implements IItemHandlerModifiable {

    private final EntityPlayer viewer;
    private final boolean client;
    private final LatteSession session;
    private final LattePack pack;
    private boolean cargoFirst;
    private boolean trayDirty;
    private Lifted lifted;

    /** Only a real extraction or swap from this window can grant a return to the companion's pack. */
    static final class Lifted {

        private final int slot;
        private final ItemStack expected;
        private ItemStack live;

        private Lifted(int slot, ItemStack stack) {
            this.slot = slot;
            live = stack;
            expected = stack.copy();
        }

        static Lifted take(int slot, ItemStack source, int count, ItemStack cursor) {
            if (slot < 0 || slot >= LattePack.SIZE
                || source == null
                || cursor == null
                || cursor.stackSize <= 0
                || cursor.stackSize > count
                || !cursor.isItemEqual(source)
                || !ItemStack.areItemStackTagsEqual(cursor, source)) return null;
            // MUI swaps the actual stack, or splits a copy off the original stack in place.
            int remaining = source == cursor ? 0 : source.stackSize;
            return count - cursor.stackSize == remaining ? new Lifted(slot, cursor) : null;
        }

        boolean matches(ItemStack stack) {
            return stack == live && ItemStack.areItemStacksEqual(expected, stack);
        }

        /** Ordinary placement mutates the same stack. Only vanilla drag-end and a paid serving create a copy. */
        Lifted remainder(ItemStack cursor, boolean copied) {
            if (cursor == null || cursor.stackSize <= 0
                || cursor.stackSize > expected.stackSize
                || cursor != live && (!copied || cursor.stackSize == expected.stackSize)
                || !expected.isItemEqual(cursor)
                || !ItemStack.areItemStackTagsEqual(expected, cursor)) return null;
            live = cursor;
            expected.stackSize = cursor.stackSize;
            return this;
        }

        Lifted served(ItemStack before, ItemStack after) {
            return matches(before) && after != null && after.stackSize == before.stackSize - 1 ? remainder(after, true)
                : null;
        }

        ItemStack restore(LattePack pack, ItemStack held, ItemStack rest) {
            if (!matches(held) || rest == null
                || rest.stackSize <= 0
                || rest.stackSize > held.stackSize
                || !held.isItemEqual(rest)
                || !ItemStack.areItemStackTagsEqual(held, rest)) return rest;
            live = null;
            return pack.putBack(slot, rest);
        }
    }

    private LatteContainer(EntityPlayer viewer, boolean client) {
        this.viewer = viewer;
        this.client = client;
        session = client ? null : LatteService.session(viewer);
        pack = session == null ? new LattePack(null) : session.bond.pack;
    }

    public static LattePack bind(EntityPlayer viewer, PanelSyncManager sync, UISettings settings) {
        LatteContainer container = new LatteContainer(viewer, sync.isClient());
        settings.customContainer(() -> container);
        settings.canInteractWith(container::canView);
        // One group keeps Shift strictly between player and companion. Never let a sorter move the equipment row.
        sync.registerSlotGroup(new SlotGroup(LattePack.SLOTS, 9).setAllowSorting(false));
        for (int i = 0; i < LattePack.SIZE; i++) {
            sync.itemSlot(
                LattePack.SLOTS,
                i,
                new PackSlot(container, i).slotGroup(LattePack.SLOTS)
                    .canDragInto(false));
        }
        // ModularSyncManager.construct binds the 36 real player slots if the factory has not already done so.
        return container.pack;
    }

    private boolean canView(EntityPlayer player) {
        return player == viewer && player.isEntityAlive()
            && (client || session != null && session.owner == player
                && session.bond.owner.equals(player.getUniqueID())
                && LatteService.session(player) == session);
    }

    private boolean writable() {
        return viewer.openContainer == this && canView(viewer)
            && (client ? LatteChannel.current().canManage : session.canManage());
    }

    @Override
    public int getSlots() {
        return LattePack.SIZE;
    }

    @Override
    public ItemStack getStackInSlot(int index) {
        return pack.getStackInSlot(index);
    }

    @Override
    public int getSlotLimit(int index) {
        return pack.limit(index);
    }

    @Override
    public boolean isItemValid(int index, ItemStack stack) {
        return !(cargoFirst && index == LattePack.OFFHAND) && writable() && pack.accepts(index, stack);
    }

    @Override
    public void setStackInSlot(int index, ItemStack stack) {
        // Client S30/S2F packets may update cargo before the capacity item. Never filter the server's mirror.
        if (!client) {
            if (!writable()) return;
            if (stack == null) {
                if (!pack.canTake(index)) return;
            } else if (!pack.accepts(index, stack)
                || stack.stackSize > Math.min(pack.limit(index), stack.getMaxStackSize())) {
                    pack.reduceLegacy(index, stack);
                    return;
                }
        }
        pack.set(index, stack);
    }

    @Override
    public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
        return writable() ? pack.insert(index, stack, simulate) : stack;
    }

    @Override
    public ItemStack extractItem(int index, int amount, boolean simulate) {
        return writable() ? pack.extract(index, amount, simulate) : null;
    }

    private void resync(Container window) {
        if (!client && viewer.openContainer == this
            && viewer instanceof EntityPlayerMP owner
            && owner.playerNetServerHandler != null) owner.sendContainerToPlayer(window);
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        // A temporary client screen may also invoke this callback. The cursor belongs to the active window.
        if (client || player != viewer || player.openContainer != this) return;
        ItemStack held = player.inventory.getItemStack();
        if (held != null) {
            // InventoryPlayer.addItemStackToInventory can consume overflow in creative mode.
            var main = new RangedWrapper(new InvWrapper(player.inventory), 0, LattePack.playerSlots(player.inventory));
            ItemStack rest = held.stackSize > 0 ? ItemHandlerHelper.insertItemStacked(main, held, false) : null;
            // A full inventory must not drop gear lifted from this very window on abrupt disconnect.
            // Never equip a different cursor stack or let a remote close act as a cargo transfer.
            if (rest != null && lifted != null) rest = lifted.restore(pack, held, rest);
            player.inventory.setItemStack(rest);
        }
        lifted = null;
        super.onContainerClosed(player);
        // A stack can return to the same slot cached by window zero before the handbook opened.
        if (held != null) resync(player.inventoryContainer);
    }

    /** Only called after the serving copy has been paid. The last serving can return a different item. */
    boolean served(ItemStack before, ItemStack after) {
        if (client || lifted == null || viewer.openContainer != this) return true;
        if (before.stackSize == 1 && after != null && lifted.matches(before)) {
            if (pack.includingCursor(lifted.slot, after) == pack) return false;
            lifted = new Lifted(lifted.slot, after);
        } else lifted = lifted.served(before, after);
        return true;
    }

    /** Don't fill the cursor's return space with a drop or an empty bowl between two clicks. */
    static boolean holdingFromPack(LatteSession s) {
        return s.owner.openContainer instanceof LatteContainer book && book.session == s
            && book.lifted != null
            && book.lifted.matches(s.owner.inventory.getItemStack());
    }

    static LattePack forSave(LatteSession s) {
        if (!holdingFromPack(s)) return s.bond.pack;
        LatteContainer book = (LatteContainer) s.owner.openContainer;
        return s.bond.pack.includingCursor(book.lifted.slot, s.owner.inventory.getItemStack());
    }

    @Override
    public ItemStack slotClick(int id, int button, int mode, EntityPlayer player) {
        if (!canView(player) || player.openContainer != this
            || id >= inventorySlots.size()
            || id < 0 && id != -999
            || mode < 0
            || mode > 6) return null;
        if (mode == 5) {
            // Only the start and end of a drag use the outside sentinel. Vanilla indexes the list in phase 1.
            int phase = func_94532_c(button);
            if (button < 0 || button > 7 || (id == -999 ? phase != 0 && phase != 2 : phase != 1)) {
                func_94533_d();
                return null;
            }
        } else if (id == -999 && (mode != 0 || button < 0 || button > 1)) return null;
        Slot target = id < 0 ? null : getSlot(id);
        if (target instanceof ModularSlot modular && !modular.func_111238_b()) {
            if (mode == 5) func_94533_d();
            // A page change and a predicted click on the player's inventory can arrive a tick apart.
            if (!(target instanceof PackSlot)) resync(this);
            return null;
        }
        if (!PocketSessions.prepareContainerMove(player, target == null ? null : target.getStack(), button, mode)) {
            return null;
        }
        ItemStack before = player.inventory.getItemStack();
        if (lifted != null && !lifted.matches(before)) lifted = null;
        if (mode == 1 || target instanceof PackSlot) {
            // Do not predict cross-inventory moves: combat, distance or an automatic pickup may have changed in flight.
            if (client || !writable() || button < 0 || button > 1 || mode != 0 && mode != 1) return null;
            if (!(target instanceof ModularSlot)) return null;
            if (mode == 1) {
                if (player.inventory.getItemStack() == null) transferStackInSlot(player, id);
            } else {
                ItemStack source = target.getStack();
                int count = source == null ? 0 : source.stackSize;
                if (before != null && source != null
                    && target.isItemValid(before)
                    && !pack.canSwap(target.getSlotIndex(), before)) return null;
                if (!swapBag(target, player)) super.slotClick(id, button, mode, player);
                ItemStack cursor = player.inventory.getItemStack();
                if (cursor != before) lifted = cursor == target.getStack() ? null
                    : Lifted.take(target.getSlotIndex(), source, count, cursor);
                else if (lifted != null) lifted = lifted.remainder(cursor, false);
                getSyncManager().setCursorItem(cursor);
            }
            // Flush before NetHandlerPlayServer sets isChangingQuantityOnly and suppresses S2F.
            detectAndSendChanges();
            return null;
        }
        ItemStack result = super.slotClick(id, button, mode, player);
        if (lifted != null) {
            boolean dragEnd = mode == 5 && func_94532_c(button) == 2;
            ItemStack cursor = player.inventory.getItemStack();
            // Vanilla also copies the cursor when every destination was already full.
            if (dragEnd && lifted.matches(before) && ItemStack.areItemStacksEqual(before, cursor))
                player.inventory.setItemStack(before);
            else lifted = lifted.remainder(cursor, dragEnd);
        }
        return result;
    }

    /** A direct upgrade can be safe even when removing the currently equipped bag would hide occupied slots. */
    private boolean swapBag(Slot slot, EntityPlayer player) {
        if (slot.getSlotIndex() != LattePack.BAG || slot.getStack() == null) return false;
        ItemStack held = player.inventory.getItemStack();
        if (held == null || held.stackSize != 1 || !slot.isItemValid(held)) return false;
        ItemStack old = slot.getStack();
        // ModularSlot.putStack skips equal writes. Never alias a still-equipped bag onto the cursor.
        if (ItemStack.areItemStacksEqual(held, old)) return true;
        slot.putStack(held);
        if (slot.getStack() == held) player.inventory.setItemStack(old);
        return true;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int id) {
        if (client || player != viewer || !writable() || id < 0 || id >= inventorySlots.size()) return null;
        if (!(getSlot(id) instanceof ModularSlot slot) || !slot.func_111238_b() || !slot.canTakeStack(player))
            return null;
        return super.transferStackInSlot(player, id);
    }

    @Override
    protected ItemStack transferItem(ModularSlot source, ItemStack stack) {
        // These equipment slots follow cargo in the save. Prefer wearing one before storing a spare.
        if (!(source instanceof PackSlot)) {
            int target = stack.getItem() instanceof LatteCharm ? pack.emptyCharmSlot()
                : LatteShield.accepts(stack) ? LattePack.OFFHAND : -1;
            if (target < 0 && LatteHunger.edible(stack)) {
                // The native merge pass would otherwise top up the offhand before trying empty cargo slots.
                cargoFirst = true;
                try {
                    stack = super.transferItem(source, stack);
                } finally {
                    cargoFirst = false;
                }
                if (stack == null || stack.stackSize == 0) return stack;
            }
            if (target < 0) return super.transferItem(source, stack);
            for (ModularSlot slot : getShiftClickSlots()) {
                if (slot instanceof PackSlot && slot.getSlotIndex() == target
                    && !slot.getHasStack()
                    && slot.isItemValid(stack)
                    && slot.getItemStackLimit(stack) > 0) {
                    slot.putStack(stack.splitStack(1));
                    return stack;
                }
            }
        }
        return super.transferItem(source, stack);
    }

    /** Do not let a double-click in the player's inventory gather matching ammunition or unequip a weapon. */
    @Override
    public boolean func_94530_a(ItemStack stack, Slot slot) {
        return !(slot instanceof PackSlot) && super.func_94530_a(stack, slot);
    }

    boolean consumeTrayChange() {
        if (!trayDirty) return false;
        trayDirty = false;
        return true;
    }

    @Override
    public void putStackInSlot(int index, ItemStack stack) {
        super.putStackInSlot(index, stack);
        if (client) trayDirty = true;
    }

    @Override
    public void putStacksInSlots(ItemStack[] items) {
        super.putStacksInSlots(items);
        if (client) trayDirty = true;
    }

    @Override
    public void onSlotChanged(ModularSlot slot, ItemStack stack, boolean amountOnly) {
        if (client) {
            trayDirty = true;
            return;
        }
        if (!(slot instanceof PackSlot) || !canView(viewer)) return;
        int index = slot.getSlotIndex();
        // MUI2 merges compatible stacks in place, bypassing the handler's setter.
        if (amountOnly) pack.used(index);
        if (!LattePack.isCargoSlot(index)) session.send(Cue.SYNC);
    }

    private static final class PackSlot extends ModularSlot {

        private final LatteContainer container;

        PackSlot(LatteContainer container, int index) {
            super(container, index);
            this.container = container;
        }

        // SlotItemHandler's default probes temporarily clear the slot. Validation must be side-effect free.
        @Override
        public boolean isItemValid(ItemStack stack) {
            return func_111238_b() && container.isItemValid(getSlotIndex(), stack);
        }

        @Override
        public int getItemStackLimit(ItemStack stack) {
            return Math.min(getSlotStackLimit(), stack.getMaxStackSize());
        }

        @Override
        public boolean canTakeStack(EntityPlayer player) {
            return func_111238_b() && player == container.viewer
                && container.writable()
                && container.pack.canTake(getSlotIndex());
        }
    }
}

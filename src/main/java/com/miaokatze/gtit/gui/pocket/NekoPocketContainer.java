// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.inventory.ClickType;
import com.cleanroommc.modularui.factory.PlayerInventoryGuiData;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.utils.item.ItemHandlerHelper;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;

/** MUI owns the click/drag state machine. The pocket owns routes, permanent upgrades and oversized piles. */
public class NekoPocketContainer extends ModularContainer {

    private final NekoPocketPanel panel;
    private ItemStack lastCursor;

    public NekoPocketContainer(NekoPocketPanel panel) {
        this.panel = panel;
    }

    boolean belongsToPanel(NekoPocketPanel candidate) {
        return panel == candidate;
    }

    @Override
    public void onModularContainerClosed() {
        super.onModularContainerClosed();
        panel.onContainerClosed();
    }

    private static boolean storage(Slot slot) {
        return slot instanceof ModularSlot modular && PocketSlots.GROUP_STORAGE.equals(modular.getSlotGroupName());
    }

    private static boolean oversized(ItemStack stack) {
        return stack != null && stack.stackSize > Math.min(64, stack.getMaxStackSize());
    }

    private boolean carrier(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemNekoDimensionPocket
            && (ItemNekoDimensionPocket.isOpenFlag(stack)
                || getGuiData() instanceof PlayerInventoryGuiData data && stack == data.getUsedItemStack());
    }

    @Override
    public boolean canDragIntoSlot(Slot slot) {
        if (!super.canDragIntoSlot(slot) || carrier(slot.getStack())) return false;
        // Vanilla distributes at the item's natural limit. An over-limit pile must never be
        // clamped during drag completion, as that would credit the difference to the cursor.
        return !storage(slot) || !oversized(slot.getStack());
    }

    @Override
    public boolean func_94530_a(ItemStack stack, Slot slot) {
        // Double-click collects from both inventories without emptying process or binding slots.
        return slot instanceof ModularSlot target && (storage(target) || ModularSlot.isPlayerSlot(target))
            && !carrier(target.getStack());
    }

    @Override
    public ItemStack slotClick(int slotId, int mouseButton, int mode, EntityPlayer player) {
        if (mode < 0 || mode >= ClickType.VALUES.length
            || slotId >= inventorySlots.size()
            || slotId < 0 && slotId != -999) return null;
        ClickType type = ClickType.fromNumber(mode);
        if (type == ClickType.QUICK_CRAFT) {
            int phase = func_94532_c(mouseButton);
            if (mouseButton < 0 || mouseButton > 7 || (slotId < 0 ? phase != 0 && phase != 2 : phase != 1)) {
                func_94533_d();
                return null;
            }
        } else if (slotId < 0 && (type != ClickType.PICKUP || mouseButton < 0 || mouseButton > 1)) return null;
        if (type == ClickType.SWAP && (slotId < 0 || mouseButton < 0 || mouseButton >= 9)) return null;

        ModularSlot slot = slotId < 0 ? null : getModularSlot(slotId);
        ItemStack clicked = slot == null ? null : slot.getStack();
        ItemStack held = player.inventory.getItemStack();
        if (carrier(clicked) || type == ClickType.SWAP && carrier(player.inventory.mainInventory[mouseButton]))
            return null;
        if (!PocketSessions.prepareContainerMove(player, clicked, mouseButton, mode)) return null;

        if (slotId == -999 && type == ClickType.PICKUP && !panel.persistBeforeCursorDrop(player)) {
            panel.syncManager()
                .setCursorItem(held);
            return null;
        }
        if (type == ClickType.PICKUP && slot != null && PocketSlots.GROUP_UPGRADE.equals(slot.getSlotGroupName())) {
            append(slot, player, mouseButton);
            syncUpgradePlacement(slot, player);
            return null;
        }
        if (storage(slot) && oversized(clicked)) {
            if (type == ClickType.PICKUP && held != null) {
                append(slot, player, mouseButton);
                syncOversizedStoragePlacement(slot, player);
                return null;
            }
            if (type == ClickType.SWAP || type == ClickType.QUICK_MOVE && held != null) {
                syncOversizedStoragePlacement(slot, player);
                return null;
            }
            // MUI caps pickup and quick move at one natural stack per iteration. Forge's
            // handler also caps decrStackSize for Q / Ctrl-Q. Drag checks canDragIntoSlot.
        }
        return super.slotClick(slotId, mouseButton, mode, player);
    }

    /** Installed modules and oversized piles accept a matching top-up but never a swap. */
    private static void append(ModularSlot slot, EntityPlayer player, int button) {
        ItemStack held = player.inventory.getItemStack();
        if (held == null || held.stackSize <= 0 || button < 0 || button > 1) return;
        ItemStack stored = slot.getStack();
        if (stored != null && !ItemHandlerHelper.canItemStacksStack(stored, held)) return;
        int existing = stored == null ? 0 : stored.stackSize;
        int moved = Math.min(button == 1 ? 1 : held.stackSize, slot.getItemStackLimit(held) - existing);
        if (moved <= 0 || !slot.isItemValid(held)) return;
        ItemStack merged = ItemHandlerHelper.copyStackWithSize(held, existing + moved);
        held.stackSize -= moved;
        if (held.stackSize == 0) player.inventory.setItemStack(null);
        slot.putStack(merged);
    }

    /** Never return an over-limit stack through the vanilla click confirmation (byte count). */
    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (index < 0 || index >= inventorySlots.size()) return null;
        ModularSlot source = getModularSlot(index);
        if (!source.canTakeStack(player) || carrier(source.getStack())) return null;
        ItemStack moved = super.transferStackInSlot(player, index);
        return oversized(moved) ? ItemHandlerHelper.copyStackWithSize(moved, Math.min(64, moved.getMaxStackSize()))
            : moved;
    }

    /**
     * MUI supplies the registered shift targets and repeats natural-size withdrawals. Restrict
     * each pass to one destination inventory, even if process outputs overflow the player.
     */
    @Override
    protected ItemStack transferItem(ModularSlot from, ItemStack stack) {
        boolean deposit = ModularSlot.isPlayerSlot(from);
        for (int pass = 0; pass < 2; pass++) {
            for (ModularSlot to : getShiftClickSlots()) {
                if (deposit ? !storage(to) : !ModularSlot.isPlayerSlot(to)) continue;
                if (to.isPhantom() || !to.func_111238_b()) continue;
                ItemStack current = to.getStack();
                if ((pass == 0) != (current != null)) continue;
                if (current != null && !ItemHandlerHelper.canItemStacksStack(current, stack)) continue;
                int count = current == null ? 0 : current.stackSize;
                int room = to.getItemStackLimit(stack) - count;
                if (room <= 0 || !to.isItemValid(stack)) continue;
                int moved = Math.min(room, stack.stackSize);
                to.putStack(ItemHandlerHelper.copyStackWithSize(stack, count + moved));
                stack.stackSize -= moved;
                if (stack.stackSize == 0) return stack;
            }
        }
        return stack;
    }

    protected void syncUpgradePlacement(ModularSlot slot, EntityPlayer player) {
        syncPlacement(slot, player);
    }

    protected void syncOversizedStoragePlacement(ModularSlot slot, EntityPlayer player) {
        syncPlacement(slot, player);
    }

    private void syncPlacement(ModularSlot slot, EntityPlayer player) {
        if (panel.syncManager()
            .isClient()) return;
        PocketSlots.forceSyncSlot(slot);
        publishCursor(player.inventory.getItemStack());
    }

    private void publishCursor(ItemStack cursor) {
        lastCursor = ItemStack.copyItemStack(cursor);
        panel.syncManager()
            .setCursorItem(cursor);
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (panel.syncManager()
            .isClient()) return;
        ItemStack cursor = panel.syncManager()
            .getCursorItem();
        int rejected = panel.inventory()
            .consumeRejectedPlacementSlot();
        if (rejected >= 0) {
            for (Slot slot : inventorySlots) {
                if (storage(slot) && slot.getSlotIndex() == rejected) {
                    PocketSlots.forceSyncSlot((ModularSlot) slot);
                    break;
                }
            }
        }
        if (rejected >= 0 || !ItemStack.areItemStacksEqual(cursor, lastCursor)) publishCursor(cursor);
    }

    // S2F and S30 only encode an eight-bit count. Storage has an authoritative MUI int
    // channel, including initial and empty snapshots. Never let a later byte overwrite it.
    @Override
    public void putStackInSlot(int index, ItemStack stack) {
        if (index < 0 || index >= inventorySlots.size()) return;
        if (!isClient() || !storage(getSlot(index))) super.putStackInSlot(index, stack);
    }

    @Override
    public void putStacksInSlots(ItemStack[] items) {
        for (int i = 0; i < Math.min(items.length, inventorySlots.size()); i++) {
            putStackInSlot(i, items[i]);
        }
    }
}

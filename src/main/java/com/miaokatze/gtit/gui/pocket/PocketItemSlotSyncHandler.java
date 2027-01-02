// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import java.io.IOException;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.utils.item.ItemHandlerHelper;
import com.cleanroommc.modularui.value.sync.ItemSlotSH;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;

/** 中栏复用原生槽交互；S2C以独立int传递数量，避免原版byte数量回绕。 */
public final class PocketItemSlotSyncHandler extends ItemSlotSH {

    private final PocketInventory inventory;
    private ItemStack lastStack;

    public PocketItemSlotSyncHandler(ModularSlot slot, PocketInventory inventory) {
        super(slot);
        this.inventory = inventory;
    }

    @Override
    public void checkUpdate() {
        detectAndSendChanges(false);
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        publish(init, false);
    }

    @Override
    public void forceSyncItem() {
        publish(false, true);
    }

    private void publish(boolean init, boolean force) {
        if (!isValid() || getSyncManager().isClient()) return;
        ItemStack current = getSlot().getStack();
        if (!init && !force && ItemStack.areItemStacksEqual(lastStack, current)) return;
        boolean amountChanged = ItemHandlerHelper.canItemStacksStack(lastStack, current)
            && lastStack.stackSize != current.stackSize;
        lastStack = ItemStack.copyItemStack(current);
        onSlotUpdate(current, amountChanged, false, init);
        syncToClient(SYNC_ITEM, buffer -> writeStackUpdate(buffer, current, amountChanged, init));
    }

    public static void writeStackUpdate(PacketBuffer buffer, ItemStack stack, boolean amountChanged, boolean init) {
        buffer.writeBoolean(amountChanged);
        final ItemStack icon = stack == null ? null : stack.copy();
        if (icon != null) {
            icon.stackSize = 1;
        }
        try {
            buffer.writeItemStackToBuffer(icon);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to encode pocket storage item", exception);
        }
        buffer.writeInt(stack == null ? 0 : stack.stackSize);
        buffer.writeBoolean(init);
    }

    public static ItemStack readStack(PacketBuffer buffer) {
        final ItemStack stack;
        try {
            stack = buffer.readItemStackFromBuffer();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to decode pocket storage item", exception);
        }
        final int count = buffer.readInt();
        if (stack == null || count <= 0) return null;
        stack.stackSize = count;
        return stack;
    }

    @Override
    public void readOnClient(int id, PacketBuffer buffer) {
        if (id != SYNC_ITEM) {
            super.readOnClient(id, buffer);
            return;
        }
        final boolean amountChanged = buffer.readBoolean();
        ItemStack snapshot = readStack(buffer);
        onSlotUpdate(snapshot, amountChanged, true, buffer.readBoolean());
        inventory.beginStorageRawRewrite();
        try {
            getSlot().putStack(snapshot);
        } finally {
            inventory.endStorageRawRewrite();
        }
    }
}

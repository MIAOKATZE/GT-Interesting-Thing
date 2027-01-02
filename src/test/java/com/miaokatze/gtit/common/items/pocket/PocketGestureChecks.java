// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.common.items.pocket.PocketTestFixtures.*;
import static com.miaokatze.gtit.testutil.SimpleAssert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.cleanroommc.modularui.core.mixins.early.minecraft.ContainerAccessor;
import com.cleanroommc.modularui.utils.item.PlayerMainInvWrapper;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.gui.pocket.NekoPocketContainer;
import com.miaokatze.gtit.gui.pocket.PocketSlots;

/** Real inventory handlers, vanilla drag state and MUI quick-move loop, without network transport. */
final class PocketGestureChecks extends NekoPocketContainer {

    private final EntityPlayer player = magePlayerShell(UUID.randomUUID(), mageServerWorldShell());
    private final PocketInventory bag = PocketInventory.readFrom(new NBTTagCompound());
    private final List<ModularSlot> targets = new ArrayList<>();

    private PocketGestureChecks() {
        super(null);
        player.openContainer = this;
        bag.setUpgradeProbes(null, () -> true);
        PocketSlots factory = new PocketSlots();
        for (int i = 0; i < 3; ++i) wire(factory.storage(bag, i));
        PlayerMainInvWrapper wrapper = new PlayerMainInvWrapper(player.inventory);
        for (int i = 0; i < 3; ++i) wire(new ModularSlot(wrapper, i));
        addSlotToContainer(factory.bind(bag));
        addSlotToContainer(factory.upgradeCell(bag, 0));
    }

    private void wire(ModularSlot slot) {
        addSlotToContainer(slot);
        targets.add(slot);
    }

    @Override
    public ContainerAccessor acc() {
        return () -> 0;
    }

    @Override
    public List<ModularSlot> getShiftClickSlots() {
        return targets;
    }

    @Override
    protected Slot findPlayerSlot(EntityPlayer owner, int index) {
        return getSlot(3 + index);
    }

    @Override
    public void detectAndSendChanges() {}

    @Override
    protected void syncOversizedStoragePlacement(ModularSlot slot, EntityPlayer owner) {}

    private int size(int index) {
        ItemStack at = index < 0 ? player.inventory.getItemStack() : getSlot(index).getStack();
        return at == null ? 0 : at.stackSize;
    }

    static void dragAndCollect() {
        for (int button : new int[] { 0, 1 }) {
            for (int count : new int[] { 2, 3, 8, 15, 16, 63, 64 }) {
                PocketGestureChecks c = new PocketGestureChecks();
                c.getSlot(2)
                    .putStack(stack(1024));
                c.getSlot(6)
                    .putStack(stack(9));
                c.player.inventory.setItemStack(stack(count));
                check(c.canDragIntoSlot(c.getSlot(0)), "normal storage accepts native drag");
                check(!c.canDragIntoSlot(c.getSlot(2)), "oversized is protected");
                check(!c.canDragIntoSlot(c.getSlot(7)), "modules require direct placement");
                c.slotClick(-999, button * 4, 5, c.player);
                for (int index : new int[] { 0, 1, 2 }) c.slotClick(index, button * 4 + 1, 5, c.player);
                c.slotClick(-999, button * 4 + 2, 5, c.player);
                int each = button == 0 ? count / 2 : 1;
                eq(each, c.size(0), "first share");
                eq(each, c.size(1), "second share");
                eq(count - 2 * each, c.size(-1), "cursor remainder");
                eq(1024, c.size(2), "never clamp an oversized pile while dragging");

                c.player.inventory.mainInventory[0] = stack(1);
                if (c.size(-1) == 0) c.slotClick(0, 0, 0, c.player);
                c.slotClick(4, 0, 6, c.player);
                eq(Math.min(count + 1, 64), c.size(-1), "collect both ordinary inventories");
                eq(9, c.size(6), "double click skips the binding slot");
                eq(1024, c.size(2), "double click skips oversized piles");
            }
        }
    }

    static void quickMove() {
        for (int count : new int[] { 1, 16, 64, 65, 127, 128, 192, 193, 1024 }) {
            PocketGestureChecks c = new PocketGestureChecks();
            c.getSlot(1)
                .putStack(stack(count));
            c.bag.setUpgradeProbes(null, () -> false);
            c.bag.markClean();
            check(
                c.getSlot(1)
                    .isItemValid(stack(1)),
                "ordinary slot admits matching items");
            check(!c.bag.isDirty(), "validation cannot rewrite or scatter a pile");
            c.handleQuickMove(c.player, 1, c.getSlot(1));
            eq(Math.max(0, count - 192), c.size(1), "disabled upgrade leaves remainder in its original slot");
            eq(0, c.size(0) + c.size(2), "no spill into unrelated storage");
            eq(Math.min(count, 192), c.size(3) + c.size(4) + c.size(5), "all space used");
            c.bag.setUpgradeProbes(null, () -> true);
            for (int i = 3; i <= 5; ++i) {
                check(c.size(i) <= 64, "withdrawal respects natural limit");
                c.handleQuickMove(c.player, i, c.getSlot(i));
            }
            eq(count, c.size(0) + c.size(1) + c.size(2), "bidirectional transfer conserves every item");
            eq(0, c.size(-1) + c.size(3) + c.size(4) + c.size(5), "no cursor/player residue");
            if (count > 192) eq(count, c.size(1), "merge before filling earlier empty slot");
        }
    }

    static void swapAndSnapshot() {
        PocketGestureChecks c = new PocketGestureChecks();
        c.getSlot(0)
            .putStack(stack(12));
        c.slotClick(0, 1, 2, c.player);
        eq(12, c.size(4), "number key moves to hotbar");
        eq(0, c.size(0), "number key clears storage");
        c.slotClick(0, 1, 2, c.player);
        eq(12, c.size(0), "number key returns to storage");
        eq(0, c.size(4), "hotbar returns to empty");

        c.getSlot(1)
            .putStack(new ItemStack(FakeStack16Item.INSTANCE, 33));
        c.slotClick(1, 0, 2, c.player);
        eq(33, c.size(1), "natural limit is per item, including a 16-stack item");
        eq(0, c.size(3), "no oversized swap to player");
        c.getSlot(2)
            .putStack(stack(1024));
        c.putStackInSlot(2, stack(1));
        c.putStacksInSlots(new ItemStack[] { null, null, null, stack(2) });
        eq(12, c.size(0), "late S30 does not overwrite precise state");
        eq(1024, c.size(2), "neither S2F nor S30 can truncate a pile");
        eq(2, c.size(3), "player inventory still receives vanilla snapshots");
    }
}

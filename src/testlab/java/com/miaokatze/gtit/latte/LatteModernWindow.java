// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.SimpleGuiFactory;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.value.sync.ItemSlotSH;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.main.GTInterestingThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A disposable integrated MUI 2 root with one machine input above the owner's inventory. */
@SideOnly(Side.CLIENT)
public final class LatteModernWindow implements IGuiHolder<GuiData> {

    public static final String ID = "lab_latte_inventory";
    private static final String INPUT = "lab_input";
    private static final SimpleGuiFactory UI = new SimpleGuiFactory("gtit:" + ID, new LatteModernWindow());

    @Override
    public ModularPanel buildUI(GuiData data, PanelSyncManager sync, UISettings settings) {
        // The two sides share this factory, never the contents. Only the server supplies the test stack.
        sync.itemSlot(INPUT, 0, new ModularSlot(new ItemStackHandler(1), 0));
        return ModularPanel.defaultPanel(ID, 176, 116)
            .child(
                new ItemSlot().syncHandler(INPUT, 0)
                    .pos(79, 7))
            .bindPlayerInventory();
    }

    @Override
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GTInterestingThing.MODID, panel);
    }

    static ModularContainer open(EntityPlayerMP owner) {
        if (!owner.mcServer.isSinglePlayer() || !LatteHandbook.ready(owner))
            throw new IllegalStateException("The MUI 2 fixture requires the integrated host and an empty window");
        UI.open(owner);
        if (!(owner.openContainer instanceof ModularContainer menu))
            throw new AssertionError("Missing server-owned MUI 2 root inventory");
        check(owner, menu, false);
        input(menu).putStack(new ItemStack(Items.stick, 2));
        menu.detectAndSendChanges();
        check(owner, menu, true);
        return menu;
    }

    private static ModularSlot input(ModularContainer menu) {
        ModularSlot slot = menu.getSyncManager()
            .getMainPSM()
            .findSyncHandler(INPUT, 0, ItemSlotSH.class)
            .getSlot();
        if (slot.isPhantom() || !(slot.getItemHandler() instanceof ItemStackHandler)
            || menu.getSlot(slot.slotNumber) != slot) throw new AssertionError("Expected a real machine input");
        return slot;
    }

    /** Called independently on both sides. A different item or amount is always an error. */
    public static boolean occupied(ModularContainer menu) {
        ItemStack stack = input(menu).getStack();
        if (stack == null) return false;
        if (stack.getItem() != Items.stick || stack.stackSize != 2)
            throw new AssertionError("Unexpected MUI 2 input " + stack);
        return true;
    }

    static void check(EntityPlayerMP owner, ModularContainer menu, boolean loaded) {
        if (owner.openContainer != menu || menu.isClient()
            || menu.inventorySlots.size() != 37
            || !menu.canInteractWith(owner)
            || !LatteHandOffer.supports(owner)
            || !menu.getSyncManager()
                .isOpen(ID)
            || owner.inventory.getItemStack() != null
            || occupied(menu) != loaded) throw new AssertionError("Changed server MUI 2 root or machine input");
    }

    static void clear(EntityPlayerMP owner, ModularContainer menu) {
        check(owner, menu, true);
        ItemStack removed = input(menu).decrStackSize(2);
        if (removed == null || removed.getItem() != Items.stick || removed.stackSize != 2)
            throw new AssertionError("Did not recover both fixture sticks");
        menu.detectAndSendChanges();
        check(owner, menu, false);
    }
}

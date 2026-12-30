// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.SimpleGuiFactory;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.main.GTInterestingThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only the authenticated owner's existing session may open a handbook. */
public final class LatteHandbook implements IGuiHolder<GuiData> {

    public static final String ID = "latte_book";
    private static final SimpleGuiFactory FACTORY = new SimpleGuiFactory("gtit:" + ID, new LatteHandbook()) {

        @Override
        public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
            if (player instanceof EntityPlayerMP || buffer.isReadable())
                throw new IllegalArgumentException("Use the owner action to open the handbook");
            return new GuiData(player);
        }

        @Override
        public boolean canInteractWith(EntityPlayer player, GuiData data) {
            return player == data.getPlayer() && player.isEntityAlive()
                && (!(player instanceof EntityPlayerMP owner) || LatteService.active(owner) != null);
        }
    };

    private LatteHandbook() {}

    public static void init() {
        FACTORY.init();
    }

    @SideOnly(Side.CLIENT)
    public static boolean showingCompanion() {
        int page = page();
        return page == 0 || page == 1 || page == 2 || page == 4 || page == LatteCanvas.INVENTORY;
    }

    @SideOnly(Side.CLIENT)
    public static boolean showingGear() {
        return page() == LatteCanvas.INVENTORY;
    }

    @SideOnly(Side.CLIENT)
    public static boolean showingCursor() {
        return page() == LatteCursorPage.PAGE;
    }

    @SideOnly(Side.CLIENT)
    private static int page() {
        ModularScreen screen = ModularScreen.getCurrent();
        return screen != null && !screen.getPanelManager()
            .isClosed() && screen.getMainPanel() instanceof LatteCanvas panel ? panel.page : -1;
    }

    /** MUI closes the previous container on open. Never discard its cursor or a half-finished recipe. */
    public static boolean ready(EntityPlayer player) {
        return player.openContainer == player.inventoryContainer && clearInventory(player);
    }

    /** Also check the player's crafting grid before closing another safe window to open this one. */
    public static boolean clearInventory(EntityPlayer player) {
        if (player.inventory.getItemStack() != null) return false;
        if (player.inventoryContainer instanceof ContainerPlayer inventory) {
            for (int i = 0; i < inventory.craftMatrix.getSizeInventory(); i++) {
                if (inventory.craftMatrix.getStackInSlot(i) != null) return false;
            }
        }
        return true;
    }

    public static void open(EntityPlayerMP player) {
        if (player != null && player.isEntityAlive() && LatteService.active(player) != null) FACTORY.open(player);
    }

    @Override
    public ModularPanel buildUI(GuiData data, PanelSyncManager sync, UISettings settings) {
        // ModularSyncManager adds the player's inventory on both sides.
        LattePack pack = LatteContainer.bind(data.getPlayer(), sync, settings);
        LatteMeal.bind(data.getPlayer(), sync);
        if (sync.isClient()) {
            settings.getRecipeViewerSettings()
                .disable();
            return LatteHandbookPanel.create(data.getPlayer(), pack, sync);
        }
        return new ModularPanel(ID);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GTInterestingThing.MODID, panel);
    }
}

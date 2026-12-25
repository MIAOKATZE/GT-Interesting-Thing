// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

import com.gtnewhorizons.modularui.api.ModularUITextures;
import com.gtnewhorizons.modularui.api.screen.ModularUIContext;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.screen.UIBuildContext;
import com.gtnewhorizons.modularui.common.builder.UIBuilder;
import com.gtnewhorizons.modularui.common.builder.UIInfo;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularGui;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A normal MUI 1 window ID in the disposable integrated host. No blocks, items or saved machines. */
@SideOnly(Side.CLIENT)
final class LatteLegacyWindow {

    static final int CHILD = 1;

    // Both sides of this integrated test use the same native UI mapper. Register once, on first use only.
    private static final UIInfo<?, ?> UI = UIBuilder.of()
        .container((player, world, x, y, z) -> inventory(player))
        .gui((player, world, x, y, z) -> new ModularGui(inventory(player)))
        .build();

    private static ModularUIContainer inventory(EntityPlayer player) {
        UIBuildContext build = new UIBuildContext(player);
        build.addSyncedWindow(
            CHILD,
            p -> ModularWindow.builder(116, 74)
                .setBackground(ModularUITextures.VANILLA_BACKGROUND)
                .build());
        ModularWindow root = ModularWindow.builder(176, 166)
            .setBackground(ModularUITextures.VANILLA_BACKGROUND)
            .bindPlayerInventory(player)
            .build();
        // ModularUIContext invokes this callback on widget updates, including a normal slot pickup.
        return new ModularUIContainer(new ModularUIContext(build, () -> player.inventory.markDirty()), root);
    }

    static ModularUIContainer open(EntityPlayerMP owner) {
        if (!owner.mcServer.isSinglePlayer() || owner.openContainer != owner.inventoryContainer)
            throw new IllegalStateException("The old UI fixture requires the integrated host and an empty window");
        UI.open(owner);
        if (!(owner.openContainer instanceof ModularUIContainer menu) || menu.windowId <= 0
            || menu.getContext()
                .isClient()
            || menu.getContext()
                .isClientOnly()
            || menu.inventorySlots.size() != 36) throw new AssertionError("Missing server-owned MUI 1 inventory");
        return menu;
    }
}

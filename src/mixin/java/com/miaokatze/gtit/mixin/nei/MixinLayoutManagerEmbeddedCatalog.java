// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin.nei;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cleanroommc.modularui.screen.ClientScreenHandler;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.miaokatze.gtit.client.gui.NekoTradeMainPanel;
import com.miaokatze.gtit.client.nei.NekoEmbeddedNeiSession;

import codechicken.nei.ButtonCycled;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.Widget;

/** Client-only late mixin for the trade screen and its editor-owned embedded catalog. */
@Mixin(targets = "codechicken.nei.LayoutManager", remap = false)
public abstract class MixinLayoutManagerEmbeddedCatalog {

    @Inject(method = "layout", at = @At("HEAD"), remap = false)
    private static void gtit$captureEmbeddedState(GuiContainer gui, CallbackInfo ci) {
        NekoEmbeddedNeiSession.beforeNativeLayout(gui);
    }

    @Inject(method = "layout", at = @At("TAIL"), remap = false)
    private static void gtit$embeddedCatalog(GuiContainer gui, CallbackInfo ci) {
        NekoEmbeddedNeiSession.afterNativeLayout(gui);
    }

    @WrapWithCondition(
        method = "updateWidgetVisiblities",
        at = @At(value = "INVOKE", target = "Lcodechicken/nei/LayoutManager;addWidget(Lcodechicken/nei/Widget;)V"),
        remap = false)
    private static boolean gtit$allowTradeWidget(Widget widget, GuiContainer gui) {
        return (widget != LayoutManager.options && widget != LayoutManager.bookmarksButton) || !gtit$isTradeScreen(gui);
    }

    @WrapWithCondition(
        method = "renderObjects",
        at = @At(value = "INVOKE", target = "Lcodechicken/nei/ButtonCycled;draw(II)V"),
        remap = false)
    private boolean gtit$allowDisabledTradeButton(ButtonCycled button, int mouseX, int mouseY, GuiContainer gui) {
        // Disabled NEI draws these two buttons directly instead of using its widget sets.
        return !gtit$isTradeScreen(gui);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, remap = false)
    private void gtit$skipDisabledTradeOptions(GuiContainer gui, int mouseX, int mouseY, int button,
        CallbackInfoReturnable<Boolean> cir) {
        // Disabled NEI handles options directly, bypassing the filtered control-widget set.
        if (!NEIClientConfig.isEnabled() && gtit$isTradeScreen(gui)) cir.setReturnValue(false);
    }

    @Unique
    private static boolean gtit$isTradeScreen(GuiContainer gui) {
        ModularScreen screen = ClientScreenHandler.getMuiScreen();
        return screen != null && (Object) screen.getScreenWrapper() == gui
            && screen.getMainPanel() instanceof NekoTradeMainPanel;
    }
}

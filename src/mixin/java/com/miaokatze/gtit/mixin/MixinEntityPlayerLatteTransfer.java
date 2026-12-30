// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.miaokatze.gtit.latte.LatteService;

/** A live player can be removed with a handbook cursor even before the dimension changes (End exit). */
@Mixin(EntityPlayer.class)
public abstract class MixinEntityPlayerLatteTransfer {

    @Inject(method = "setDead", at = @At("HEAD"), require = 1)
    private void gtit$closeHandbookBeforeTransfer(CallbackInfo ci) {
        if ((Object) this instanceof EntityPlayerMP owner && owner.isEntityAlive()) {
            // Vanilla closes window zero first, dropping the cursor before the handbook can return its contents.
            // The End exit removes the player while the old world and dimension still agree.
            LatteService.closeHandbook(owner);
        }
    }
}

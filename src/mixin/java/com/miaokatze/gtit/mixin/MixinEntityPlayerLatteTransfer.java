// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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

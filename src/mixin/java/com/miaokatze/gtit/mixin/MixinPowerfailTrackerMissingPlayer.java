// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin;

import net.minecraft.entity.player.EntityPlayerMP;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import gregtech.common.data.GTPowerfailTracker;

/** GT5U 5.09.54.279 can resolve a removed team ID as an offline player when draining its notification queue. */
@Mixin(value = GTPowerfailTracker.class, remap = false)
public abstract class MixinPowerfailTrackerMissingPlayer {

    @Inject(method = "sendPlayerPowerfailStatus", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtit$skipMissingRecipient(EntityPlayerMP player, CallbackInfo callback) {
        if (player == null) callback.cancel();
    }
}

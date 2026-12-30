// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin;

import net.minecraft.world.WorldServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.miaokatze.gtit.common.items.infinitycell.StorageManager;

@Mixin(WorldServer.class)
public abstract class MixinWorldServerProtectInfinityCells {

    @Inject(
        method = "saveAllChunks",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/WorldServer;saveLevel()V"),
        require = 1)
    private void gtit$protectInfinityCells(CallbackInfo ci) {
        StorageManager.beforeInventorySave();
    }
}

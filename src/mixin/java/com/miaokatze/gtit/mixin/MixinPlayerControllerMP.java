// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtit.client.latte.LatteCompanion;
import com.miaokatze.gtit.common.items.rings.BaseRing;
import com.miaokatze.gtit.common.items.rings.RingDistantGrasp;

@Mixin(PlayerControllerMP.class)
public class MixinPlayerControllerMP {

    // Also guard calls from click helpers that poll the mouse instead of dispatching GUI input events.
    @Inject(method = "windowClick", at = @At("HEAD"), cancellable = true)
    private void gtit$waitForLatteOffer(int windowId, int slot, int button, int mode, EntityPlayer player,
        CallbackInfoReturnable<ItemStack> cir) {
        if (LatteCompanion.awaitingCursor(player, windowId)) cir.setReturnValue(null);
    }

    @Inject(method = "getBlockReachDistance", at = @At("RETURN"), cancellable = true)
    private void onGetBlockReachDistance(CallbackInfoReturnable<Float> cir) {
        // This is a client-side mixin, we need to get the player from Minecraft
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;

        EntityPlayer player = mc.thePlayer;
        int count = BaseRing.countEquippedRings(player, RingDistantGrasp.class);
        if (count > 0) {
            cir.setReturnValue(cir.getReturnValueF() + (float) (count * RingDistantGrasp.REACH_BONUS_PER_RING));
        }
    }
}

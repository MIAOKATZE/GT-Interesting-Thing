// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.event;

import com.miaokatze.gtit.common.effect.PlayerEffectManager;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class PlayerEffectHandler {

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        PlayerEffectManager.restore(event.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        PlayerEffectManager.restore(event.player);
    }

    @SubscribeEvent
    public void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        PlayerEffectManager.restore(event.player);
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) PlayerEffectManager.tickEnd(event.player);
    }
}

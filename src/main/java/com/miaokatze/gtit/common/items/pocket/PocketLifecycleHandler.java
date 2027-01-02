// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;

import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class PocketLifecycleHandler {

    public static final PocketLifecycleHandler INSTANCE = new PocketLifecycleHandler();

    private PocketLifecycleHandler() {}

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP player)) return;
        final UUID uuid = PocketSessions.playerId(player);
        if (uuid == null) {
            return;
        }
        if (!PocketSessions.onLogout(uuid, player)) return;
        forgetDrivers(uuid);
        PocketSessions.sweepOrphans();
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.player instanceof EntityPlayerMP player)) return;
        UUID uuid = PocketSessions.playerId(player);
        if (uuid != null && !PocketSessions.afterRespawn(player)) forgetDrivers(uuid);
    }

    private static void forgetDrivers(UUID uuid) {
        PocketChannelManager.INSTANCE.forget(uuid);
        PocketDistillDriver.forget(uuid);
        PocketMagnetClaims.forget(uuid);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP player) {
            PocketSessions.retryAfterLogin(player);
        }
    }

    public static void onServerStopping() {
        PocketSessions.flushBeforeStop();
        PocketChannelManager.INSTANCE.reset();
        PocketDistillDriver.reset();
        PocketCellProbe.INSTANCE.reset();
        PocketMagnetClaims.reset();
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            PocketSessions.flushTick();
            PocketMagnetClaims.advanceTick();
        }
    }
}

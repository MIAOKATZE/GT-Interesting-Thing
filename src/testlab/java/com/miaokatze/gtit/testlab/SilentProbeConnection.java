// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.testlab;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.server.MinecraftServer;

/** A socket-free sink for normal server callbacks performed by synthetic actors. */
public final class SilentProbeConnection extends NetHandlerPlayServer {

    public SilentProbeConnection(EntityPlayerMP actor) {
        super(MinecraftServer.getServer(), new NetworkManager(false), actor);
    }

    @Override
    public void sendPacket(Packet packet) {}
}

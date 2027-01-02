// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentTranslation;

import com.miaokatze.gtit.util.ServerTaskScheduler;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** No client-supplied player id. A late NEI click must still refer to the same definition. */
public final class NekoFavouritePacket implements IMessage, IMessageHandler<NekoFavouritePacket, IMessage> {

    private UUID group;
    private int index;
    private boolean add;
    private String fingerprint;

    public static void request(NekoTradeGroup group, int index, boolean add) {
        if (!NekoTradeNetworkManager.isInitialized()) return;
        var packet = new NekoFavouritePacket();
        packet.group = group.getId();
        packet.index = index;
        packet.add = add;
        packet.fingerprint = NekoTradeDefinition.fingerprint(
            group,
            group.getTrades()
                .get(index));
        NekoTradeNetworkManager.getChannel()
            .sendToServer(packet);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        group = new UUID(buf.readLong(), buf.readLong());
        index = buf.readInt();
        add = buf.readBoolean();
        fingerprint = buf.toString(buf.readerIndex(), 64, StandardCharsets.US_ASCII);
        buf.skipBytes(64);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(group.getMostSignificantBits())
            .writeLong(group.getLeastSignificantBits());
        buf.writeInt(index)
            .writeBoolean(add)
            .writeBytes(fingerprint.getBytes(StandardCharsets.US_ASCII));
    }

    @Override
    public IMessage onMessage(NekoFavouritePacket request, MessageContext ctx) {
        EntityPlayerMP player = ctx.getServerHandler().playerEntity;
        ServerTaskScheduler.trySchedulePlayerRequest(player, () -> {
            if (!NekoTradeDefinition.matches(request.group, request.index, request.fingerprint)) {
                player.addChatMessage(new ChatComponentTranslation("gtit.nei.neko.unloaded"));
                return;
            }
            NekoFavouritesTracker.INSTANCE
                .setFavourite(player.getUniqueID(), request.group, request.index, request.add, true);
            send(player);
        });
        return null;
    }

    public static void send(EntityPlayerMP player) {
        if (!NekoTradeNetworkManager.isInitialized()) return;
        var packet = new Snapshot();
        packet.time = System.currentTimeMillis();
        packet.data = NekoFavouritesTracker.INSTANCE.snapshot(player.getUniqueID());
        NekoTradeNetworkManager.getChannel()
            .sendTo(packet, player);
    }

    public static final class Snapshot implements IMessage, IMessageHandler<Snapshot, IMessage> {

        private long time;
        private String data;

        @Override
        public void fromBytes(ByteBuf buf) {
            time = buf.readLong();
            data = buf.toString(StandardCharsets.US_ASCII);
            buf.skipBytes(buf.readableBytes());
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(time)
                .writeBytes(data.getBytes(StandardCharsets.US_ASCII));
        }

        @Override
        public IMessage onMessage(Snapshot packet, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) apply(packet, ctx.netHandler);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void apply(Snapshot packet, Object connection) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.func_152344_a(
                () -> {
                    if (connection != null && mc.getNetHandler() == connection)
                        NekoFavouriteClient.sync(packet.data, packet.time);
                });
        }
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;

import com.miaokatze.gtit.reward.StageRewards;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** Server quest identities used by the trade and caravan views. No rewards or player progress. */
public final class StageQuestSync implements IMessage {

    private static volatile StageQuestSync current;
    private final Map<String, UUID> quests = new LinkedHashMap<>();

    public static StageQuestSync current() {
        return current;
    }

    static void clear() {
        current = null;
    }

    public static UUID quest(String stage) {
        StageQuestSync snapshot = current;
        return snapshot == null ? null : snapshot.quests.get(stage);
    }

    public static String stage(UUID quest) {
        StageQuestSync snapshot = current;
        if (quest == null || snapshot == null) return null;
        for (Map.Entry<String, UUID> entry : snapshot.quests.entrySet()) {
            if (quest.equals(entry.getValue())) return entry.getKey();
        }
        return null;
    }

    static StageQuestSync create() {
        StageQuestSync data = new StageQuestSync();
        for (String id : StageRewards.stageIds()) {
            StageRewards.Tier tier = StageRewards.byId(id);
            data.quests.put(id, tier == null ? null : tier.quest);
        }
        return data;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        for (String id : StageRewards.stageIds()) {
            UUID quest = quests.get(id);
            buf.writeBoolean(quest != null);
            if (quest != null) buf.writeLong(quest.getMostSignificantBits())
                .writeLong(quest.getLeastSignificantBits());
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        for (String id : StageRewards.stageIds()) {
            quests.put(id, buf.readBoolean() ? new UUID(buf.readLong(), buf.readLong()) : null);
        }
    }

    public static final class Handler implements IMessageHandler<StageQuestSync, IMessage> {

        @Override
        public IMessage onMessage(StageQuestSync message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) handleClient(message, ctx);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void handleClient(StageQuestSync message, MessageContext context) {
            Object connection = context.netHandler;
            Minecraft mc = Minecraft.getMinecraft();
            mc.func_152344_a(() -> {
                if (connection != null && mc.getNetHandler() == connection
                    && mc.theWorld != null
                    && mc.thePlayer != null) current = message;
            });
        }
    }
}

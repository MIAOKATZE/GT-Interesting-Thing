// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.client.Minecraft;

import com.miaokatze.gtit.reward.StageRewards;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** Public, date-specific previews only. Never use a player's calendar, edit data or roll a reward here. */
public final class SignInCatalogue implements IMessage {

    public enum Kind {
        WEEKDAY,
        WEEKEND,
        OVERRIDE,
        STREAK,
        TOTAL,
        ONLINE
    }

    public static final class Row {

        public final Kind kind;
        public final int threshold;
        private final List<SignInReward> variants = new ArrayList<>();

        private Row(Kind kind, int threshold) {
            this.kind = kind;
            this.threshold = threshold;
        }

        public SignInReward reward(int tier) {
            return variants.get(variants.size() == 1 ? 0 : tier);
        }
    }

    private static volatile SignInCatalogue current;
    private final Map<String, UUID> quests = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private String date;

    public static SignInCatalogue current() {
        return current;
    }

    static void clear() {
        current = null;
    }

    public static UUID quest(String stage) {
        SignInCatalogue snapshot = current;
        return snapshot == null ? null : snapshot.quests.get(stage);
    }

    public static String stage(UUID quest) {
        SignInCatalogue snapshot = current;
        if (quest == null || snapshot == null) return null;
        for (Map.Entry<String, UUID> entry : snapshot.quests.entrySet()) {
            if (quest.equals(entry.getValue())) return entry.getKey();
        }
        return null;
    }

    public String date() {
        return date;
    }

    public List<Row> rows() {
        return Collections.unmodifiableList(rows);
    }

    static SignInCatalogue create() {
        SignInCatalogue data = new SignInCatalogue();
        data.date = DailySignInManager.getToday();
        for (String id : StageRewards.stageIds()) {
            StageRewards.Tier tier = StageRewards.byId(id);
            data.quests.put(id, tier == null ? null : tier.quest);
        }
        // A broken first-load configuration has no stages. Do not invent tier-specific rewards.
        if (data.quests.containsValue(null)) return data;
        data.add(Kind.WEEKDAY, 0, stage -> StageSignIn.daily(stage, false, data.date));
        data.add(Kind.WEEKEND, 0, stage -> StageSignIn.daily(stage, true, data.date));
        new TreeMap<>(DailySignInConfig.getDayOverrides())
            .forEach((day, reward) -> data.add(Kind.OVERRIDE, day, stage -> reward));
        data.milestones(Kind.STREAK, DailySignInConfig.getRewardTiers());
        data.milestones(Kind.TOTAL, DailySignInConfig.getCumulativeTiers());
        for (OnlineTimeRewardTier base : OnlineTimeConfig.getTiers()) {
            SignInReward fixed = online(base);
            data.add(Kind.ONLINE, base.getRequiredSeconds(), stage -> {
                OnlineTimeRewardTier actual = StageSignIn.online(stage, base, data.date);
                return actual == base ? fixed : online(actual);
            });
        }
        return data;
    }

    private void milestones(Kind kind, List<SignInRewardTier> tiers) {
        Set<Integer> days = new HashSet<>();
        for (SignInRewardTier base : tiers) {
            if (!days.add(base.getRequiredDays())) continue;
            add(
                kind,
                base.getRequiredDays(),
                stage -> StageSignIn.milestone(stage, base, kind == Kind.TOTAL, date)
                    .getReward());
        }
    }

    private static SignInReward online(OnlineTimeRewardTier tier) {
        return new SignInReward(
            tier.getCurrencyId(),
            tier.getCurrencyAmount(),
            tier.hasItemReward() ? Collections.singletonList(
                new RewardItem(
                    tier.getItemRewardId(),
                    tier.getItemRewardAmount(),
                    tier.getItemRewardMeta(),
                    tier.getItemNbt()))
                : null,
            tier.getPool());
    }

    private void add(Kind kind, int threshold, Function<StageRewards.Tier, SignInReward> project) {
        Row row = new Row(kind, threshold);
        for (String id : quests.keySet()) row.variants.add(project.apply(StageRewards.byId(id)));
        // Custom rows, including NBT, are the same template in every stage. Send them once.
        if (row.variants.stream()
            .allMatch(reward -> reward == row.variants.get(0))) {
            row.variants.subList(1, row.variants.size())
                .clear();
        }
        rows.add(row);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, date);
        for (UUID quest : quests.values()) {
            buf.writeBoolean(quest != null);
            if (quest != null) {
                buf.writeLong(quest.getMostSignificantBits());
                buf.writeLong(quest.getLeastSignificantBits());
            }
        }
        buf.writeInt(rows.size());
        for (Row row : rows) {
            buf.writeByte(row.kind.ordinal());
            buf.writeInt(row.threshold);
            buf.writeBoolean(row.variants.size() == 1);
            for (SignInReward reward : row.variants) reward.writeToByteBuf(buf);
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        date = ByteBufUtils.readUTF8String(buf);
        for (String id : StageRewards.stageIds()) {
            quests.put(id, buf.readBoolean() ? new UUID(buf.readLong(), buf.readLong()) : null);
        }
        int size = buf.readInt();
        if (size < 0 || size > buf.readableBytes() / 6) throw new IllegalArgumentException("Invalid reward row count");
        for (int i = 0; i < size; i++) {
            Row row = new Row(Kind.values()[buf.readUnsignedByte()], buf.readInt());
            int count = buf.readBoolean() ? 1 : quests.size();
            for (int j = 0; j < count; j++) row.variants.add(SignInReward.readFromByteBuf(buf));
            rows.add(row);
        }
    }

    public static final class Handler implements IMessageHandler<SignInCatalogue, IMessage> {

        @Override
        public IMessage onMessage(SignInCatalogue message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) handleClient(message, ctx);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void handleClient(SignInCatalogue message, MessageContext context) {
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

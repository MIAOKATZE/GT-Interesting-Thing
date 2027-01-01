// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.reward.StageRewards;

import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;

/** Immutable stage snapshot. Preview, editing and sync never call pick(). */
public final class SignInPool {

    public final String stage, key;
    public final StageRewards.Claim claim;
    public final int total;

    public SignInPool(String stage, String key, StageRewards.Claim claim) {
        this.stage = stage;
        this.key = key;
        this.claim = claim;
        int sum = 0;
        for (StageRewards.Bundle bundle : claim.pool) sum += bundle.weight;
        total = sum;
    }

    public int draws() {
        return claim.draws;
    }

    public int size() {
        return claim.pool.size();
    }

    public String chance(int index) {
        return chance(claim.pool.get(index).weight, total);
    }

    public static String chance(int weight, int sum) {
        int hundredths = (int) Math.round(weight * 10000.0 / sum);
        if (hundredths == 0) return "<0.01%";
        if (hundredths % 100 == 0) return hundredths / 100 + "%";
        return java.math.BigDecimal.valueOf(hundredths, 2)
            .stripTrailingZeros()
            .toPlainString() + "%";
    }

    SignInReward pick(Random random) {
        List<RewardItem> items = new ArrayList<>();
        for (StageRewards.Stack stack : claim.pick(random)) {
            items.add(new RewardItem(stack.item, stack.amount, stack.meta, ""));
        }
        return new SignInReward(claim.currency, claim.amount, items);
    }

    /** Optimistic edit check over this exact payout, ordered alternatives and item quantities. */
    public int revision() {
        int value = java.util.Objects.hash(stage, key, claim.currency, claim.amount, claim.draws, claim.shared);
        if (claim.local) value ^= 0x40000000;
        for (StageRewards.Bundle bundle : claim.pool) {
            value = value * 31 + bundle.weight;
            for (StageRewards.Stack item : bundle.items) {
                value = value * 31 + java.util.Objects.hash(item.item, item.meta, item.amount);
            }
        }
        // A mode change invalidates drafts even if all master weights happen to be one.
        return claim.uniform ? ~value : value;
    }

    // A one-option pool is invalid. Reserve that header for four draws followed by the option count.
    // Existing packets keep the original layout: draw count in the top two bits, option count in the low six.
    private static final int FOUR_DRAWS = 1;
    // A nonzero draw count with zero options was also invalid. Prefix the normal header and omit unit weights.
    private static final int UNIFORM = 1 << 6;
    // Also formerly invalid. Standalone overrides allow both zero and one item.
    private static final int LOCAL = 2 << 6;

    static void write(ByteBuf buf, SignInPool pool) {
        if (pool == null) {
            buf.writeByte(0);
            return;
        }
        if (pool.claim.local) buf.writeByte(LOCAL)
            .writeByte(pool.draws())
            .writeByte(pool.size());
        else {
            if (pool.claim.uniform) buf.writeByte(UNIFORM);
            int draws = pool.claim.shared ? pool.draws() : 0;
            if (draws == 4) buf.writeByte(FOUR_DRAWS)
                .writeByte(pool.size());
            else buf.writeByte(pool.size() | draws << 6);
        }
        ByteBufUtils.writeUTF8String(buf, pool.stage);
        ByteBufUtils.writeUTF8String(buf, pool.key);
        ByteBufUtils.writeUTF8String(buf, pool.claim.currency);
        buf.writeInt(pool.claim.amount);
        for (StageRewards.Bundle bundle : pool.claim.pool) {
            if (!pool.claim.uniform) buf.writeShort(bundle.weight);
            buf.writeByte(bundle.items.size());
            for (StageRewards.Stack stack : bundle.items) {
                ByteBufUtils.writeUTF8String(buf, stack.item);
                buf.writeShort(stack.meta);
                buf.writeByte(stack.amount);
            }
        }
    }

    static SignInPool read(ByteBuf buf) {
        int header = buf.readUnsignedByte();
        if (header == 0) return null;
        boolean local = header == LOCAL;
        boolean uniform = header == UNIFORM;
        if (uniform) header = buf.readUnsignedByte();
        int draws = local ? buf.readUnsignedByte() : header == FOUR_DRAWS ? 4 : header >>> 6;
        int n = local || header == FOUR_DRAWS ? buf.readUnsignedByte() : header & 63;
        if (uniform && draws == 0 || n < Math.max(local ? 0 : 2, draws) || n > StageRewards.MAX_CLAIM_OPTIONS)
            throw new IllegalArgumentException("Invalid claim pool size");
        String stage = ByteBufUtils.readUTF8String(buf);
        String key = ByteBufUtils.readUTF8String(buf);
        JsonObject payout = new JsonObject();
        payout.addProperty("currency", ByteBufUtils.readUTF8String(buf));
        payout.addProperty("amount", buf.readInt());
        JsonArray pool = new JsonArray();
        for (int i = 0; i < n; i++) {
            JsonObject bundle = new JsonObject();
            bundle.addProperty("weight", uniform ? 1 : buf.readUnsignedShort());
            int count = buf.readUnsignedByte();
            if (count > 4) throw new IllegalArgumentException("Invalid claim item count");
            JsonArray items = new JsonArray();
            for (int j = 0; j < count; j++) {
                JsonObject item = new JsonObject();
                item.addProperty("item", ByteBufUtils.readUTF8String(buf));
                item.addProperty("meta", buf.readUnsignedShort());
                item.addProperty("amount", buf.readUnsignedByte());
                items.add(item);
            }
            bundle.add("items", items);
            pool.add(bundle);
        }
        return new SignInPool(
            stage,
            key,
            local ? StageRewards.Claim.local(key, payout, pool, draws)
                : new StageRewards.Claim(key, payout, pool, draws, uniform));
    }
}

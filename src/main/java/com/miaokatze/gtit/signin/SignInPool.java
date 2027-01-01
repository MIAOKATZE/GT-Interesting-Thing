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
        for (StageRewards.Bundle bundle : claim.pool) {
            value = value * 31 + bundle.weight;
            for (StageRewards.Stack item : bundle.items) {
                value = value * 31 + java.util.Objects.hash(item.item, item.meta, item.amount);
            }
        }
        return value;
    }

    static void write(ByteBuf buf, SignInPool pool) {
        // Legacy payloads use only the low six bits. The top two carry shared-pool draws (1..3).
        buf.writeByte(pool == null ? 0 : pool.size() | (pool.claim.shared ? pool.draws() << 6 : 0));
        if (pool == null) return;
        ByteBufUtils.writeUTF8String(buf, pool.stage);
        ByteBufUtils.writeUTF8String(buf, pool.key);
        ByteBufUtils.writeUTF8String(buf, pool.claim.currency);
        buf.writeInt(pool.claim.amount);
        for (StageRewards.Bundle bundle : pool.claim.pool) {
            buf.writeShort(bundle.weight);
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
        int n = header & 63;
        if (n < 2 || n > 32) throw new IllegalArgumentException("Invalid claim pool size");
        String stage = ByteBufUtils.readUTF8String(buf);
        String key = ByteBufUtils.readUTF8String(buf);
        JsonObject payout = new JsonObject();
        payout.addProperty("currency", ByteBufUtils.readUTF8String(buf));
        payout.addProperty("amount", buf.readInt());
        JsonArray pool = new JsonArray();
        for (int i = 0; i < n; i++) {
            JsonObject bundle = new JsonObject();
            bundle.addProperty("weight", buf.readUnsignedShort());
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
        return new SignInPool(stage, key, new StageRewards.Claim(key, payout, pool, header >>> 6));
    }
}

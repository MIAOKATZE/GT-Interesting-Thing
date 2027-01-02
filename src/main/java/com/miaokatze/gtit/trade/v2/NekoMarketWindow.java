// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import com.github.bsideup.jabel.Desugar;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.miaokatze.gtit.reward.StageRewards;

/**
 * Daily offers and continuous 10h stops share a Beijing 1970-01-01 04:00 origin. Slot membership never replaces a
 * team's rolling cooldown.
 */
@Desugar
public record NekoMarketWindow(String kind, int slot, boolean allowProfit, int visit, int limit, String stage,
    String order) {

    private static final long DAY = 86_400_000L;
    private static final long OFFSET = 14_400_000L;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)
        .withZone(ZoneOffset.ofHours(8));
    private static final int CARAVAN_SLOTS = 6;

    public NekoMarketWindow(String kind, int slot, boolean allowProfit) {
        this(kind, slot, allowProfit, -1);
    }

    public NekoMarketWindow(String kind, int slot, boolean allowProfit, int visit) {
        this(kind, slot, allowProfit, visit, 1);
    }

    public NekoMarketWindow(String kind, int slot, boolean allowProfit, int visit, int limit) {
        this(kind, slot, allowProfit, visit, limit, null, null);
    }

    public NekoMarketWindow {
        if ((stage != null || order != null) && (!"caravan".equals(kind) || stage == null
            || !StageRewards.isStageId(stage)
            || order == null
            || !order.matches("[a-z0-9_-]{1,48}"))) throw new IllegalArgumentException("分档商队须指定有效时代和共享订单编号");
        if (limit < 1 || limit > 10 || (!"caravan".equals(kind) && limit != 1))
            throw new IllegalArgumentException("商队每人每趟限购 1 至 10 次");
        if (visit < -1 || visit > 3 || (visit != -1 && !"caravan".equals(kind)))
            throw new IllegalArgumentException("商队货单编号应为 0 至 3");
        if (!"deal".equals(kind) && !"request".equals(kind) && !"caravan".equals(kind))
            throw new IllegalArgumentException("未知的限时贸易类型");
        if (slot < 0 || slot >= ("caravan".equals(kind) ? CARAVAN_SLOTS : 4))
            throw new IllegalArgumentException("限时贸易批次超出范围");
    }

    public static NekoMarketWindow parse(JsonElement value, int cooldown) {
        if (value == null || value.isJsonNull()) return null;
        if (!value.isJsonObject()) throw new IllegalArgumentException("限时贸易须为对象");
        JsonObject json = value.getAsJsonObject();
        if (cooldown <= 0) throw new IllegalArgumentException("限时贸易须有正冷却");
        JsonPrimitive kind = primitive(json, "kind");
        JsonPrimitive slot = primitive(json, "slot");
        JsonPrimitive profit = json.has("allowProfit") ? primitive(json, "allowProfit") : new JsonPrimitive(false);
        if (!kind.isString() || !slot.isNumber()
            || !slot.getAsString()
                .matches("[0-5]")
            || !profit.isBoolean()) throw new IllegalArgumentException("限时贸易配置无效");
        int visit = -1;
        if (json.has("visit")) {
            JsonPrimitive batch = primitive(json, "visit");
            if (!batch.isNumber() || !batch.getAsString()
                .matches("[0-3]")) throw new IllegalArgumentException("商队货单无效");
            visit = batch.getAsInt();
        }
        int limit = 1;
        if (json.has("limit")) {
            JsonPrimitive count = primitive(json, "limit");
            if (!"caravan".equals(kind.getAsString()) || !count.isNumber()
                || !count.getAsString()
                    .matches("[1-9]|10"))
                throw new IllegalArgumentException("商队每人每趟限购 1 至 10 次");
            limit = count.getAsInt();
        }
        NekoMarketWindow market = new NekoMarketWindow(
            kind.getAsString(),
            slot.getAsInt(),
            profit.getAsBoolean(),
            visit,
            limit,
            json.has("stage") ? primitive(json, "stage").getAsString() : null,
            json.has("order") ? orderKey(json) : null);
        market.validateCooldown(cooldown);
        return market;
    }

    private static String orderKey(JsonObject json) {
        JsonPrimitive value = primitive(json, "order");
        if (!value.isString()) throw new IllegalArgumentException("商队订单编号须为字符串");
        return value.getAsString();
    }

    /** Empty signals unavailable BQ data. The ordinary shelf never requires a lookup. */
    public static String playerStage(UUID playerId) {
        var tier = StageRewards.forPlayer(playerId);
        return tier == null ? "" : tier.id;
    }

    public boolean matches(String playerStage) {
        return stage == null || stage.equals(playerStage);
    }

    void validateCooldown(int seconds) {
        if (seconds <= 0 || (isCaravan() && (seconds > 36000 || seconds % 3600 != 0)))
            throw new IllegalArgumentException("商队补货间隔应为 1 至 10 个整小时，其他限时贸易须有正冷却");
    }

    public static long shiftId(long now) {
        return Math.floorDiv(now, 36_000_000L) + (Math.floorMod(now, 36_000_000L) >= 36_000_000L - OFFSET ? 1 : 0);
    }

    public boolean inVisit(long shift) {
        return isCaravan() && Math.floorMod(shift, CARAVAN_SLOTS) == slot
            && (visit < 0 || Math.floorMod(Math.floorDiv(shift, CARAVAN_SLOTS), 4) == visit);
    }

    public static String departure(long shift) {
        return DATE.format(Instant.ofEpochMilli((shift + 1) * 36_000_000L - OFFSET));
    }

    public boolean isCaravan() {
        return "caravan".equals(kind);
    }

    public int teamLimit(int size) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(1, size) * limit);
    }

    public static long dayId(long now) {
        return Math.floorDiv(now + OFFSET, DAY);
    }

    public int rarityIndex(int seconds) {
        return Math.min(4, (seconds / 3600 - 1) / 2);
    }

    public String rarity(int seconds) {
        return switch (rarityIndex(seconds)) {
            case 0 -> "常见";
            case 1 -> "精选";
            case 2 -> "珍品";
            case 3 -> "稀有";
            default -> "典藏";
        };
    }

    private static JsonPrimitive primitive(JsonObject json, String key) {
        if (!json.has(key) || !json.get(key)
            .isJsonPrimitive()) throw new IllegalArgumentException("限时贸易字段无效 " + key);
        return json.getAsJsonPrimitive(key);
    }

    public String label() {
        return switch (kind) {
            case "deal" -> "每日特价";
            case "request" -> "溢价收购";
            default -> "第 " + (slot + 1) + " 班商队";
        };
    }

    private long period() {
        return "caravan".equals(kind) ? 36_000_000L : DAY;
    }

    private long cycle() {
        return period() * ("caravan".equals(kind) ? CARAVAN_SLOTS * (visit < 0 ? 1 : 4) : 4);
    }

    private long phase(long time) {
        long position = slot + Math.max(0, visit) * CARAVAN_SLOTS;
        return Math.floorMod(Math.floorMod(time, cycle()) + OFFSET - position * period(), cycle());
    }

    public boolean isOpen(long time) {
        return phase(time) < period();
    }

    /** First eligible instant at or after the cooldown deadline. Saturate corrupt far-future timestamps. */
    long nextOpen(long time) {
        long elapsed = phase(time);
        if (elapsed < period()) return time;
        long wait = cycle() - elapsed;
        return time > Long.MAX_VALUE - wait ? Long.MAX_VALUE : time + wait;
    }

    public String boundaryTime(long time) {
        long boundary = isOpen(time) ? time + period() - phase(time) : nextOpen(time);
        return DATE.format(Instant.ofEpochMilli(boundary));
    }

    public String description(long time) {
        return label() + (isOpen(time) ? "开放至 " : "下次开放 ") + boundaryTime(time) + " 北京时间";
    }

    void write(NBTTagCompound target) {
        NBTTagCompound data = new NBTTagCompound();
        data.setString("kind", kind);
        data.setInteger("slot", slot);
        if (visit >= 0) data.setInteger("visit", visit);
        if (isCaravan()) data.setInteger("limit", limit);
        if (stage != null) {
            data.setString("stage", stage);
            data.setString("order", order);
        }
        data.setBoolean("allowProfit", allowProfit);
        target.setTag("market", data);
    }

    static NekoMarketWindow read(NBTTagCompound target) {
        if (!target.hasKey("market")) return null;
        NBTTagCompound data = target.getCompoundTag("market");
        if (!data.hasKey("slot", 3)) throw new IllegalArgumentException("缺少限时贸易批次");
        if (data.hasKey("visit") && !data.hasKey("visit", 3)) throw new IllegalArgumentException("商队货单无效");
        return new NekoMarketWindow(
            data.getString("kind"),
            data.getInteger("slot"),
            data.getBoolean("allowProfit"),
            data.hasKey("visit") ? data.getInteger("visit") : -1,
            data.hasKey("limit") ? data.getInteger("limit") : 1,
            data.hasKey("stage") ? data.getString("stage") : null,
            data.hasKey("order") ? data.getString("order") : null);
    }
}

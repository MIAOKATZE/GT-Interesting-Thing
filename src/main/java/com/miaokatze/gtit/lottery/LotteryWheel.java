// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.lottery;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.reward.StageRewards;

/** An immutable set of candidates shared by all players at one voltage. Only the selected indexes are saved. */
final class LotteryWheel {

    static final class Prize {

        String item;
        int meta;
        int minAmount = 1, maxAmount = 1;
        String nbtBase64;

        Prize() {}

        Prize(LotteryEntry entry) {
            item = entry.getItem();
            meta = entry.getMeta();
            minAmount = entry.getMinAmount();
            maxAmount = entry.getMaxAmount();
            nbtBase64 = entry.getNbtBase64();
        }

        LotteryEntry in(LotteryEntry slot) {
            LotteryEntry value = LotteryEntry
                .createItemPrize(slot.getId(), item, meta, minAmount, maxAmount, slot.getWeight(), slot.getRarity());
            value.setNbtBase64(nbtBase64);
            return value;
        }
    }

    final List<List<LotteryEntry>> slots = new ArrayList<>();
    final List<LotteryEntry> candidates = new ArrayList<>();
    LotteryRarity top;
    boolean enabled;

    LotteryWheel(LotteryPool pool, StageRewards.Tier tier) {
        for (LotteryEntry original : pool.getEntries()) {
            List<LotteryEntry> options = choices(pool.getId(), original, tier);
            slots.add(options);
            candidates.addAll(options);
            LotteryEntry entry = options.get(0);
            if (!entry.isDrawable()) continue;
            if (options.size() > 1) enabled = true;
            if (top == null || entry.getRarity()
                .isAtLeast(top)) top = entry.getRarity();
        }
    }

    private static List<LotteryEntry> choices(String pool, LotteryEntry entry, StageRewards.Tier tier) {
        List<LotteryEntry> result = new ArrayList<>();
        if (entry.isNekoPrize()) {
            result.add(entry);
            return result;
        }
        String key = "lottery/" + pool + "/" + entry.getId();
        if (tier != null && entry.stageWheel != null && entry.stageWheel.containsKey(tier.id)) {
            for (Prize prize : entry.stageWheel.get(tier.id)) result.add(prize.in(entry));
        } else if (tier != null && !tier.items(key)
            .isEmpty()) {
                result.add(
                    option(
                        entry,
                        tier.items(key)
                            .get(0)));
                for (StageRewards.Stack prize : tier.wheel(key)) result.add(option(entry, prize));
            } else {
                result.add(entry);
                if (entry.wheel != null) for (Prize prize : entry.wheel) result.add(prize.in(entry));
            }
        if (result.size() > 1) validate(result);
        return result;
    }

    private static LotteryEntry option(LotteryEntry slot, StageRewards.Stack item) {
        return LotteryEntry.createItemPrize(
            slot.getId(),
            item.item,
            item.meta,
            item.minAmount,
            item.amount,
            slot.getWeight(),
            slot.getRarity());
    }

    /** Reject malformed alternatives while loading the file, before any player opens a pool. */
    static void validateDefinition(LotteryEntry entry) {
        if (entry == null || entry.getId() == null
            || entry.getId()
                .isEmpty()
            || entry.getRarity() == null) throw new IllegalArgumentException("请检查抽奖格的 ID 和稀有度");
        if (entry.isNekoPrize()) {
            if (entry.wheel != null && !entry.wheel.isEmpty()
                || entry.stageWheel != null && !entry.stageWheel.isEmpty())
                throw new IllegalArgumentException("返币格不能设置备选物品");
            return;
        }
        if (entry.wheel != null && !entry.wheel.isEmpty()) choices("", entry, null);
        if (entry.stageWheel != null) entry.stageWheel.forEach((stage, prizes) -> {
            if (!StageRewards.isStageId(stage)) throw new IllegalArgumentException("未知的奖池分档 " + stage);
            List<LotteryEntry> options = new ArrayList<>();
            for (Prize prize : prizes) options.add(prize.in(entry));
            validate(options);
        });
    }

    static void validate(List<LotteryEntry> options) {
        if (options.isEmpty() || options.size() > LotteryEntry.MAX_OPTIONS)
            throw new IllegalArgumentException("每格最多 12 个备选");
        Set<String> names = new HashSet<>();
        for (LotteryEntry item : options) {
            if (item.getItem() == null || item.getItem()
                .isEmpty()
                || item.getMeta() < 0
                || item.getMeta() > 32767
                || item.getMinAmount() <= 0
                || item.getMaxAmount() < item.getMinAmount()) throw new IllegalArgumentException("请选择物品并检查数量范围");
            String name = item.getItem() + "@"
                + item.getMeta()
                + "/"
                + (item.getNbtBase64() == null ? "" : item.getNbtBase64());
            if (!names.add(name)) throw new IllegalArgumentException("同一格的物品不能重复");
        }
    }

    int[] next(int[] current, Random random) {
        int[] next = new int[slots.size()];
        for (int i = 0; i < slots.size(); i++) {
            int n = slots.get(i)
                .size();
            if (n > 1) next[i] = (current[i] + 1 + random.nextInt(n - 1)) % n;
        }
        return next;
    }

    int[] read(NBTTagCompound record) {
        int[] indexes = new int[slots.size()];
        NBTTagCompound choices = record.getCompoundTag("choices");
        for (int i = 0; i < slots.size(); i++) {
            List<LotteryEntry> options = slots.get(i);
            int choice = choices.getInteger(
                options.get(0)
                    .getId());
            if (choice >= 0 && choice < options.size()) indexes[i] = choice;
        }
        return indexes;
    }

    NBTTagCompound write(int round, int[] indexes) {
        NBTTagCompound record = new NBTTagCompound();
        NBTTagCompound choices = new NBTTagCompound();
        for (int i = 0; i < slots.size(); i++) choices.setInteger(
            slots.get(i)
                .get(0)
                .getId(),
            indexes[i]);
        record.setInteger("round", round);
        record.setTag("choices", choices);
        return record;
    }
}

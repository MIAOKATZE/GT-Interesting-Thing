// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.reward.StageRewards;

/** Apply stage items to the original coin-only rows. The configuration objects remain editable templates. */
final class StageSignIn {

    private StageSignIn() {}

    static SignInReward daily(StageRewards.Tier stage, boolean weekend, String date) {
        SignInReward base = weekend ? DailySignInConfig.getWeekendDefault() : DailySignInConfig.getWeekdayDefault();
        return extend(stage, base, weekend ? "weekend" : "weekday", weekend ? 20 : 10, false, date);
    }

    static SignInRewardTier milestone(StageRewards.Tier stage, SignInRewardTier base, boolean cumulative, String date) {
        if (stage == null || base == null) return base;
        int day = base.getRequiredDays();
        int amount = milestoneAmount(day, cumulative);
        SignInReward reward = extend(
            stage,
            base.getReward(),
            (cumulative ? "total" : "streak") + day,
            amount,
            !cumulative && day == 30,
            date);
        return reward == base.getReward() ? base : new SignInRewardTier(day, reward);
    }

    static int milestoneAmount(int day, boolean cumulative) {
        return cumulative ? switch (day) {
            case 30 -> 100;
            case 100 -> 300;
            case 365 -> 1000;
            default -> 0;
        } : streakAmount(day);
    }

    private static int streakAmount(int day) {
        return switch (day) {
            case 7 -> 50;
            case 14 -> 150;
            case 30 -> 5;
            default -> 0;
        };
    }

    static boolean original(SignInReward base, int amount, boolean flash) {
        return amount > 0 && base.getCurrencyAmount() == amount
            && !base.hasItems()
            && (flash ? NekoCurrencyRegistrar.SHIMMERING_NEKO_ID : NekoCurrencyRegistrar.NEKO_ID)
                .equals(base.getCurrencyId());
    }

    private static SignInReward extend(StageRewards.Tier stage, SignInReward base, String key, int amount,
        boolean flash, String date) {
        if (stage == null || !original(base, amount, flash)) return base;
        StageRewards.Claim claim = stage.claim(key, date);
        if (claim != null)
            return new SignInReward(claim.currency, claim.amount, null, new SignInPool(stage.id, key, claim));
        List<StageRewards.Stack> entries = stage.items(key);
        if (entries.isEmpty()) return base;
        List<RewardItem> items = new ArrayList<>(entries.size());
        for (StageRewards.Stack entry : entries) {
            items.add(new RewardItem(entry.item, entry.amount, entry.meta, ""));
        }
        return new SignInReward(base.getCurrencyId(), amount, items);
    }

    static boolean originalOnline(OnlineTimeRewardTier base) {
        if (base.hasItemReward() || !NekoCurrencyRegistrar.NEKO_ID.equals(base.getCurrencyId())) return false;
        int seconds = base.getRequiredSeconds();
        int amount = switch (seconds) {
            case 1800 -> 5;
            case 7200 -> 20;
            case 18000 -> 50;
            default -> 0;
        };
        return amount > 0 && base.getCurrencyAmount() == amount;
    }

    static OnlineTimeRewardTier online(StageRewards.Tier stage, OnlineTimeRewardTier base, String date) {
        if (stage == null || !originalOnline(base)) return base;
        int seconds = base.getRequiredSeconds();
        String key = "online" + seconds;
        StageRewards.Claim claim = stage.claim(key, date);
        if (claim != null) return new OnlineTimeRewardTier(
            seconds,
            claim.currency,
            claim.amount,
            "",
            0,
            0,
            "",
            new SignInPool(stage.id, key, claim));
        List<StageRewards.Stack> entries = stage.items(key);
        if (entries.isEmpty()) return base;
        StageRewards.Stack item = entries.get(0);
        return new OnlineTimeRewardTier(
            seconds,
            base.getCurrencyId(),
            base.getCurrencyAmount(),
            item.item,
            item.amount,
            item.meta);
    }

    static SignInReward collect(SignInReward preview, Random random) {
        return preview.getPool() == null ? preview
            : preview.getPool()
                .pick(random);
    }

    static SignInRewardTier collect(SignInRewardTier tier, Random random) {
        if (tier == null || tier.getReward()
            .getPool() == null) return tier;
        return new SignInRewardTier(tier.getRequiredDays(), collect(tier.getReward(), random));
    }

    /** Custom streak calendars (e.g. a separate 60-day award) retain their exact thresholds. */
    static boolean repeats(List<SignInRewardTier> tiers) {
        if (tiers.size() != 3) return false;
        for (int i = 0; i < 3; i++) {
            int day = i == 0 ? 7 : i == 1 ? 14 : 30;
            SignInRewardTier row = tiers.get(i);
            if (row.getRequiredDays() != day || !original(row.getReward(), streakAmount(day), day == 30)) return false;
        }
        return true;
    }

    static int milestoneDay(int streak, boolean repeats) {
        return repeats && streak > 0 ? (streak - 1) % 30 + 1 : streak;
    }

    /** Preserve old receipt keys, even on an upgraded world. A 31-day month can contain two payouts. */
    static String receiptPeriod(String month, int streak, boolean repeats) {
        return repeats && streak > 30 ? month + "#" + (streak - 1) / 30 : month;
    }
}

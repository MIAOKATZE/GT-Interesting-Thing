// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeDefinition;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;

/** Display regression: wallet payment is rendered, never converted back into a physical input requirement. */
public final class NekoTradePresentationTest {

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(NekoTradePresentationTest.class, args)) return;
        Item oldOrdinary = NekoCurrencyRegistrar.nekoCoinItem;
        Item oldShiny = NekoCurrencyRegistrar.shimmeringNekoCoinItem;
        try {
            NekoCurrencyRegistrar.nekoCoinItem = Items.emerald;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = Items.diamond;
            NekoTrade trade = new NekoTrade();
            trade.getFromItems()
                .add(new NekoBigItemStack(new ItemStack(Items.emerald, 12)));
            trade.getToItems()
                .add(new NekoBigItemStack(new ItemStack(Items.iron_ingot, 2)));
            NekoTradeGroup group = new NekoTradeGroup(UUID.randomUUID());
            NekoTradeItemDisplay ordinary = NekoTradeItemDisplay.fromNekoTrade(trade, group, 0);
            check(
                !ordinary.hasInputs() && ordinary.getDisplayedRequirementCount() == 1,
                "coin-only is not no requirement");
            check(
                ordinary.getCurrencyCosts()
                    .get(NekoCurrencyRegistrar.NEKO_ID) == 12L,
                "ordinary amount is exact");
            check(ordinary.satisfiesSearch("猫猫币"), "displayed coin requirement is searchable");
            check(
                trade.getFromItems()
                    .size() == 1,
                "display never mutates physical definition");

            trade.getFromItems()
                .add(new NekoBigItemStack(new ItemStack(Items.diamond, 3)));
            trade.getFromItems()
                .add(new NekoBigItemStack(new ItemStack(Items.emerald, 5)));
            NekoBigItemStack iron = new NekoBigItemStack(new ItemStack(Items.iron_ingot, 8));
            iron.getAlternatives()
                .add(new NekoBigItemStack(new ItemStack(Items.gold_ingot, 4)));
            trade.getFromItems()
                .add(iron);
            trade.setRecordNBT(true);
            NekoTradeItemDisplay mixed = NekoTradeItemDisplay.fromNekoTrade(trade, group, 2);
            check(mixed.isRecordNBT() && !ordinary.isRecordNBT(), "receipt retains the actual NBT matching snapshot");
            check(
                mixed.getCurrencyCosts()
                    .size() == 2,
                "both wallet currencies visible");
            check(
                mixed.getCurrencyCosts()
                    .get(NekoCurrencyRegistrar.NEKO_ID) == 17L,
                "same currency aggregates");
            check(
                mixed.getCurrencyCosts()
                    .get(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID) == 3L,
                "shiny amount retained");
            check(mixed.getDisplayedRequirementCount() == 3, "two coin tokens plus one item choice");
            check(
                mixed.getInputs()
                    .size() == 1
                    && mixed.getInputs()
                        .get(0) == iron,
                "candidate input identity unchanged");
            check(
                mixed.getGroupId()
                    .equals(group.getId()) && mixed.getTradeIndex() == 2,
                "request identity unchanged");
            check(
                mixed.getDefinitionFingerprint()
                    .equals(NekoTradeDefinition.fingerprint(group, trade)),
                "stale request guard retained");
            trade.setRecordNBT(false);
            check(mixed.isRecordNBT(), "changing the definition does not mutate an existing receipt");
            try {
                mixed.getCurrencyCosts()
                    .put("neko", 0L);
                throw new AssertionError("wallet display snapshot must be read-only");
            } catch (UnsupportedOperationException expected) {}
            check(
                ordinary.getCurrencyCosts()
                    .size() == 1,
                "older display remains a snapshot");
            for (long amount : new long[] { 1, 999, 1000, 999499, 999950, Integer.MAX_VALUE, 3_000_000_000L,
                Long.MAX_VALUE }) {
                String label = NekoTradeItemDisplayWidget.compactQuantity(amount);
                check(
                    !label.startsWith("-") && label.length() <= 5,
                    "long compact amount fits a coin token: " + amount);
            }
            verifyTradeLabels(
                mixed,
                "en_US",
                "Locked",
                "Requirements not met",
                "Ready to trade",
                "Sold out",
                "shimmering neko coin");
            verifyTradeLabels(mixed, "zh_CN", "未解锁", "条件未满足", "可交易", "已售罄", "闪烁猫猫币");
            System.out.println("NekoTradePresentationTest: costs, snapshot identity and en_US/zh_CN status passed");
        } finally {
            NekoCurrencyRegistrar.nekoCoinItem = oldOrdinary;
            NekoCurrencyRegistrar.shimmeringNekoCoinItem = oldShiny;
        }
    }

    private static void verifyTradeLabels(NekoTradeItemDisplay trade, String locale, String locked, String missing,
        String ready, String soldOut, String coinQuery) throws Exception {
        MinecraftTestBootstrap.loadGtitLanguage(locale);
        check(trade.satisfiesSearch(coinQuery), locale + " localized wallet requirement is searchable");
        check(trade.satisfiesSearch("猫猫币"), locale + " existing wallet search still matches");
        trade.setOneTimeOnly(false);
        trade.setTradeable(true);
        trade.setBqLocked(true);
        check(NekoTradeItemDisplayWidget.tradeBorder(trade) == 0xffb33a31, "locked border");
        check(locked.equals(NekoTradeItemDisplayWidget.nativeStatus(trade)), locale + " BQ lock takes precedence");
        trade.setBqLocked(false);
        trade.setCooldownRemaining(28800);
        check(NekoTradeItemDisplayWidget.tradeBorder(trade) == 0, "neutral cooldown border");
        check("8h 0m".equals(NekoTradeItemDisplayWidget.nativeStatus(trade)), locale + " cooldown uses seconds");
        trade.setCooldownRemaining(0);
        check(NekoTradeItemDisplayWidget.tradeBorder(trade) == 0xff388343, "ready border");
        check(ready.equals(NekoTradeItemDisplayWidget.nativeStatus(trade)), locale + " ready status");
        trade.setTradeable(false);
        check(missing.equals(NekoTradeItemDisplayWidget.nativeStatus(trade)), locale + " missing requirement status");
        trade.setOneTimeOnly(true);
        trade.setOneTimeRedeemed(true);
        check(soldOut.equals(NekoTradeItemDisplayWidget.nativeStatus(trade)), locale + " one-time redemption status");
    }

}

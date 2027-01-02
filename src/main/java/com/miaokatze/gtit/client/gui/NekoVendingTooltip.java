// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.MinecraftForge;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.RichTooltipEvent;
import com.miaokatze.gtit.client.gui.VendingReceiptLayout.Line;
import com.miaokatze.gtit.client.gui.VendingReceiptLayout.Note;
import com.miaokatze.gtit.client.gui.VendingReceiptLayout.Tone;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.nei.NekoTradeBqClient;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeResult;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Opt-in styling and the shared receipt for trade cards and selected-trade details. */
public final class NekoVendingTooltip {

    private static final Set<RichTooltip> STYLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<RichTooltip> RECEIPTS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final String PREREQUISITE = NekoTradeResult.fail(NekoTradeResult.Status.CONDITION_NOT_SATISFIED)
        .getDisplayMessage();
    private static boolean registered;

    private NekoVendingTooltip() {}

    public static RichTooltip apply(RichTooltip tooltip) {
        if (!registered) {
            MinecraftForge.EVENT_BUS.register(new NekoVendingTooltip());
            registered = true;
        }
        STYLED.add(tooltip);
        return tooltip.textColor(NekoVendingTheme.TOOLTIP_INK)
            .textShadow(false)
            .titleMargin(2);
    }

    public static void describeTrade(RichTooltip tooltip, NekoTradeItemDisplay trade) {
        tooltip.clearText();
        apply(tooltip).titleMargin(0);
        RECEIPTS.add(tooltip);
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution screen = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        var activeScreen = ModularScreen.getCurrent();
        var panel = activeScreen == null ? null
            : activeScreen.getPanelManager()
                .getTopHoveredPanel();
        var skin = panel == null ? null
            : V8Skins.fromTheme(
                panel.getTheme()
                    .getId());
        boolean expanded = Interactable.hasShiftDown();
        int width = receiptWidth(screen.getScaledWidth(), activeScreen, expanded);
        var receipt = new VendingReceiptLayout(width, skin == null ? GtitUiSkin.SKIN : new UiSkin.Context(skin));
        receipt.header(trade);
        tradeState(receipt, trade);

        var inputs = trade.getInputs();
        var outputs = trade.getOutputs();
        receipt.add(receipt.section(tr("requires", trade.getDisplayedRequirementCount()), tr("and"), Tone.PAYMENT));
        for (Map.Entry<String, Long> currency : trade.getCurrencyCosts()
            .entrySet()) {
            String name = NekoVendingTheme.coinName(currency.getKey(), currency.getKey()) + " · " + tr("wallet");
            receipt.add(
                receipt.item(
                    NekoCurrencyRegistrar.getItemStack(currency.getKey(), 1),
                    currency.getValue(),
                    name,
                    "",
                    Tone.PAYMENT));
        }
        if (trade.hasInputs()) {
            receipt.add(receipt.note(tr(trade.isRecordNBT() ? "nbt_exact" : "nbt_ignored"), Tone.MUTED));
        } else if (!trade.hasCurrencyCost()) {
            receipt.add(receipt.note(tr("free"), Tone.MUTED));
        }
        Line outputHeading = receipt.section(
            tr(outputs.size() == 1 ? "output_single" : "outputs", outputs.size()),
            tr("independent"),
            Tone.GOOD);
        Line keys = receipt.shortcuts(expanded, trade.isFavourite());

        // MUI2 places the whole receipt as one drawable. Allocate the remaining height to actual item rows.
        int budget = screen.getScaledHeight() - 14 - receipt.height() - outputHeading.height() - keys.height();
        Line moreInputs = inputs.isEmpty() ? null : slotsLeft(receipt, false, inputs.size());
        Line moreOutputs = outputs.isEmpty() ? null : slotsLeft(receipt, true, outputs.size());
        int minInputs = minimumPreview(receipt, inputs, moreInputs, false);
        int minOutputs = minimumPreview(receipt, outputs, moreOutputs, true);
        int extra = budget - minInputs - minOutputs;
        int inputBudget;
        if (extra >= 0) {
            int inputWeight = previewWeight(inputs, expanded);
            int outputWeight = previewWeight(outputs, expanded);
            inputBudget = minInputs + extra * inputWeight / Math.max(1, inputWeight + outputWeight);
        } else {
            int inputSummaryHeight = moreInputs == null ? 0 : moreInputs.height();
            int outputSummaryHeight = moreOutputs == null ? 0 : moreOutputs.height();
            inputBudget = Math.max(inputSummaryHeight, budget - outputSummaryHeight);
        }
        int spent = choices(receipt, inputs, false, expanded, inputBudget);
        receipt.add(outputHeading);
        choices(receipt, outputs, true, expanded, budget - spent);
        receipt.add(keys);
        receipt.appendTo(tooltip);
    }

    private static int receiptWidth(int screenWidth, ModularScreen screen, boolean expanded) {
        int mouse = screen == null ? screenWidth / 2
            : Math.max(
                0,
                Math.min(
                    screenWidth,
                    screen.getContext()
                        .getAbsMouseX()));
        int available = Math.max(mouse, screenWidth - mouse);
        return Math.max(Math.min(124, screenWidth - 8), Math.min(expanded ? 310 : 272, available - 28));
    }

    private static void tradeState(VendingReceiptLayout receipt, NekoTradeItemDisplay trade) {
        long cooldown = trade.getCooldownRemaining();
        boolean locked = trade.isBqLocked();
        boolean redeemed = trade.isOneTimeRedeemed();
        Tone tone = trade.isTradeable() && !locked && cooldown == 0 ? Tone.GOOD : Tone.BAD;
        String status = redeemed ? tr("redeemed")
            : locked ? tr("bq_locked")
                : cooldown > 0 ? tr("cooldown", cooldown) : tr(trade.isTradeable() ? "ready" : "unavailable");
        List<Note> notices = new ArrayList<>();
        String failure = trade.getTradeFailure();
        var group = trade.getGroupId() == null ? null : NekoTradeDatabase.INSTANCE.getTradeGroup(trade.getGroupId());
        var quest = NekoTradeBqClient.quest(group);
        if (quest != null) notices.add(
            new Note(
                I18n.format("gtit.nei.trade.quest", NekoTradeBqClient.title(quest)),
                locked ? Tone.BAD : Tone.MUTED));
        if (group != null && group.getMarket() != null) {
            if (group.getMarket()
                .isCaravan()) {
                var market = group.getMarket();
                notices.add(
                    new Note(
                        (market.stage() == null ? "" : market.stage() + " · ") + market.rarity(group.getCooldown())
                            + " · "
                            + group.getCooldown() / 3600
                            + " 小时补货 · 每人每趟限 "
                            + market.limit()
                            + " 次",
                        Tone.MUTED));
            }
            long now = com.miaokatze.gtit.trade.v2.NekoFavouriteClient.now();
            notices.add(
                new Note(
                    group.getMarket()
                        .description(now),
                    Tone.MUTED));
        }
        if (!trade.isTradeable() && !failure.isEmpty()
            && !(locked && PREREQUISITE.equals(EnumChatFormatting.getTextWithoutFormattingCodes(failure)))) {
            notices.add(new Note(failure, Tone.BAD));
        }
        if (locked && redeemed) notices.add(new Note(tr("bq_locked"), Tone.BAD));
        if (locked && cooldown > 0) notices.add(new Note(tr("cooldown", cooldown), Tone.MUTED));
        Note ledger;
        if (trade.isOneTimeOnly()) {
            ledger = new Note(tr(redeemed ? "once_used" : "once"), tone);
        } else {
            int limit = trade.getMaxTradesInCooldown();
            ledger = new Note(
                tr("remaining", Math.max(0L, limit - trade.getUsedTradesInCooldown()), limit),
                Tone.MUTED);
        }
        receipt.stateBand(status, tone, notices, ledger);
    }

    private static int choices(VendingReceiptLayout receipt, List<NekoBigItemStack> slots, boolean output,
        boolean expanded, int budget) {
        int spent = 0;
        for (int i = 0; i < slots.size(); i++) {
            List<NekoBigItemStack> options = slots.get(i)
                .getOptions();
            int remainingSlots = slots.size() - i - 1;
            Line remaining = remainingSlots == 0 ? null : slotsLeft(receipt, output, remainingSlots);
            int reserve = remaining == null ? 0 : remaining.height();
            Line first = item(receipt, options.get(0), output, slotCaption(output, i, options.size()));
            Line fewer = optionCount(receipt, options.size() - 1);
            if (budget - spent < first.height() + reserve + (fewer == null ? 0 : fewer.height())) {
                Line summary = slotsLeft(receipt, output, slots.size() - i);
                receipt.add(summary);
                return spent + summary.height();
            }
            receipt.add(first);
            spent += first.height();
            int shown = 1;
            int limit = expanded ? options.size() : Math.min(3, options.size());
            while (shown < limit) {
                Line next = item(receipt, options.get(shown), output, "");
                Line nextFewer = optionCount(receipt, options.size() - shown - 1);
                if (budget - spent < next.height() + reserve + (nextFewer == null ? 0 : nextFewer.height())) break;
                receipt.add(next);
                spent += next.height();
                shown++;
                fewer = nextFewer;
            }
            if (fewer != null) {
                receipt.add(fewer);
                spent += fewer.height();
            }
        }
        return spent;
    }

    private static int minimumPreview(VendingReceiptLayout receipt, List<NekoBigItemStack> slots, Line summary,
        boolean output) {
        if (summary == null) return 0;
        var options = slots.get(0)
            .getOptions();
        Line first = item(receipt, options.get(0), output, slotCaption(output, 0, options.size()));
        Line fewer = optionCount(receipt, options.size() - 1);
        Line remaining = slots.size() > 1 ? slotsLeft(receipt, output, slots.size() - 1) : null;
        return Math.max(
            summary.height(),
            first.height() + (fewer == null ? 0 : fewer.height()) + (remaining == null ? 0 : remaining.height()));
    }

    private static int previewWeight(List<NekoBigItemStack> slots, boolean expanded) {
        int count = 0;
        for (NekoBigItemStack slot : slots) {
            int options = 1 + slot.getAlternatives()
                .size();
            count += expanded ? options : Math.min(3, options);
        }
        return count;
    }

    private static Line optionCount(VendingReceiptLayout receipt, int count) {
        return count == 0 ? null : receipt.note(tr("more_options", count), Tone.MUTED);
    }

    private static Line slotsLeft(VendingReceiptLayout receipt, boolean output, int count) {
        return receipt.note(tr(output ? "more_outputs" : "more_inputs", count), output ? Tone.GOOD : Tone.PAYMENT);
    }

    private static String slotCaption(boolean output, int index, int options) {
        return tr(options > 1 ? output ? "random" : "choice" : "slot", index + 1, options);
    }

    private static Line item(VendingReceiptLayout receipt, NekoBigItemStack option, boolean output, String caption) {
        String name = option.hasOreDict() ? tr(output ? "ore_output" : "ore_input", option.getOreDict())
            : option.getBaseStack()
                .getDisplayName();
        return receipt
            .item(option.getBaseStack(), option.getStackSize(), name, caption, output ? Tone.GOOD : Tone.PAYMENT);
    }

    static String tr(String key, Object... args) {
        return I18n.format("gtit.trade.tooltip." + key, args);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void color(RichTooltipEvent.Color event) {
        if (!STYLED.contains(event.getTooltip())) return;
        if (RECEIPTS.contains(event.getTooltip())) {
            // The receipt draws its own bevel and paper inside the normal MUI2 tooltip.
            event.setBackground(0);
            event.setBorderStart(0);
            event.setBorderEnd(0);
            return;
        }
        event.setBackground(0xf71d2e26);
        event.setBorderStart(0xff9b865c);
        event.setBorderEnd(0xff896037);
    }
}

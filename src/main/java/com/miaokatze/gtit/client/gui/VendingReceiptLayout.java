// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.github.bsideup.jabel.Desugar;
import com.miaokatze.miaoui.core.Motion;
import com.miaokatze.miaoui.skin.UiSkin;

import codegt.mui2.v7.modules.PixelDigitRenderer;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** The trade receipt's measured rows. MUI2 owns its position and the host owns the trade. */
final class VendingReceiptLayout {

    enum Tone {
        MUTED,
        GOOD,
        BAD,
        PAYMENT
    }

    @Desugar
    record Line(int height, IDrawable face) {}

    @Desugar
    record Note(String text, Tone tone) {}

    @Desugar
    private record Shortcut(String key, String action) {}

    private static final int GUTTER = 7;
    private static final int LINE_HEIGHT = 10;

    private final List<Line> lines = new ArrayList<>();
    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
    private final int width;
    private final IDrawable slot;
    private final int paper;
    private final int titleBand;
    private final int rule;
    private final int text;
    private final int muted;
    private final int good;
    private final int bad;
    private final int payment;
    private final int trim;

    VendingReceiptLayout(int width, UiSkin.Context context) {
        this.width = width;
        var skin = V7ModuleSkinAssets.tokens(context);
        paper = skin.light ? Motion.lerpColor(0xffefefec, skin.surfaceBg, .08f)
            : Motion.lerpColor(0xff252d34, skin.insetBg, .5f);
        text = skin.light ? 0xff20292f : skin.textPrimary;
        muted = skin.light ? 0xff444f57 : skin.textMuted;
        titleBand = Motion.lerpColor(paper, muted, .10f);
        rule = Motion.lerpColor(paper, muted, .31f);
        trim = Motion.lerpColor(paper, skin.outline, skin.light ? .60f : .78f);
        good = skin.light ? 0xff3d486f : Motion.lerpColor(skin.statusInfo, text, .25f);
        bad = skin.light ? 0xff813c3a : Motion.lerpColor(skin.statusError, text, .35f);
        payment = skin.light ? 0xff66502d : Motion.lerpColor(skin.accent, text, .30f);
        slot = V8ControlSurfaces.texture(context, Surface.SLOT_READ_ONLY);
    }

    void header(NekoTradeItemDisplay trade) {
        String id = "#" + trade.getOrderId();
        String product = clean(trade.getDisplayItemName());
        int nameWidth = width - 47 - measure(id);
        List<String> name = wrap(product, nameWidth);
        int scale = measure(product) * 2 <= nameWidth ? 2 : 1;
        boolean favourite = trade.isFavourite();
        ItemStack stack = trade.getDisplayStack();
        add(new Line(Math.max(32, 17 + LINE_HEIGHT * scale * name.size()), (ctx, x, y, w, h, theme) -> {
            GuiDraw.drawRect(x + 1, y + 1, w - 2, h - 1, titleBand);
            itemIcon(ctx, theme, stack, x + GUTTER, y + (h - 22) / 2, 22);
            int labelX = x + 35;
            for (int i = 0; i < name.size(); i++) {
                GuiDraw.drawText(name.get(i), labelX, y + 4 + i * scale * LINE_HEIGHT, scale, text, false);
            }
            draw(NekoTextFit.fit("GT Interesting Thing", w - 48, 1f, this::measure), labelX, y + h - 11, muted);
            right(id, x + w - GUTTER, y + 5, text);
            if (favourite) right("★", x + w - GUTTER, y + h - 11, payment);
        }));
    }

    void stateBand(String status, Tone tone, List<Note> notices, Note ledger) {
        String state = clean(status);
        String limit = clean(ledger.text());
        boolean shared = measure(state) + measure(limit) + 32 <= width;
        int color = ink(tone);
        List<String> statusLines = wrap(state, width - GUTTER * 2 - 12);
        add(new Line(8 + LINE_HEIGHT * statusLines.size(), (ctx, x, y, w, h, theme) -> {
            GuiDraw.drawRect(x + 1, y, w - 2, h, Motion.lerpColor(paper, color, .075f));
            GuiDraw.drawRect(x + GUTTER, y + 6, 5, 5, color);
            for (int i = 0; i < statusLines.size(); i++) {
                draw(statusLines.get(i), x + GUTTER + 10, y + 4 + i * LINE_HEIGHT, color);
            }
            if (shared) right(limit, x + w - GUTTER, y + 4, muted);
        }));
        for (Note notice : notices) add(note(notice.text(), notice.tone()));
        if (!shared) add(note(limit, ledger.tone()));
    }

    Line section(String title, String ruleText, Tone tone) {
        String caption = clean(title);
        String instruction = clean(ruleText);
        boolean stacked = measure(caption) + measure(instruction) + 25 > width;
        int captionWidth = width - 2 * GUTTER - 6;
        List<String> captions = wrap(caption, captionWidth);
        List<String> instructions = stacked ? wrap(instruction, captionWidth) : Collections.emptyList();
        int height = stacked ? 4 + LINE_HEIGHT * (captions.size() + instructions.size()) : 16;
        return new Line(height, (ctx, x, y, w, h, theme) -> {
            GuiDraw.drawRect(x + GUTTER, y + 1, w - 2 * GUTTER, 1, rule);
            GuiDraw.drawRect(x + GUTTER, y + 6, 2, 6, ink(tone));
            drawLines(captions, x + GUTTER + 6, y + 5, text);
            if (stacked) drawLines(instructions, x + GUTTER + 6, y + 5 + LINE_HEIGHT * captions.size(), muted);
            else right(instruction, x + w - GUTTER, y + 5, muted);
        });
    }

    Line item(ItemStack stack, long quantity, String name, String description, Tone tone) {
        String amount = "× " + quantity;
        int amountWidth = measure(amount) + 8;
        int itemWidth = width - 39 - amountWidth;
        boolean stacked = itemWidth < 48;
        if (stacked) itemWidth = width - 39;
        List<String> itemName = wrap(clean(name), itemWidth);
        List<String> detail = description.isEmpty() ? Collections.emptyList() : wrap(clean(description), itemWidth);
        int textHeight = LINE_HEIGHT * (itemName.size() + detail.size());
        int contentHeight = Math.max(22, 5 + textHeight);
        int color = ink(tone);
        return new Line(contentHeight + (stacked ? 15 : 0), (ctx, x, y, w, h, theme) -> {
            itemIcon(ctx, theme, stack, x + GUTTER, y + (contentHeight - 18) / 2, 18);
            int labelX = x + GUTTER + 23;
            int baseline = y + (contentHeight - textHeight) / 2 + 1;
            drawLines(itemName, labelX, baseline, text);
            drawLines(detail, labelX, baseline + LINE_HEIGHT * itemName.size(), muted);
            int amountY = y + (stacked ? contentHeight : (h - 13) / 2);
            GuiDraw
                .drawRect(x + w - GUTTER - amountWidth, amountY, amountWidth, 13, Motion.lerpColor(paper, color, .12f));
            right(amount, x + w - GUTTER - 4, amountY + 3, color);
        });
    }

    Line note(String value, Tone tone) {
        List<String> parts = wrap(clean(value), width - 2 * GUTTER);
        int color = ink(tone);
        return new Line(
            11 * parts.size(),
            (ctx, x, y, w, h, theme) -> {
                for (int i = 0; i < parts.size(); i++) draw(parts.get(i), x + GUTTER, y + 1 + 11 * i, color);
            });
    }

    Line shortcuts(boolean expanded, boolean favourite) {
        String click = NekoVendingTooltip.tr("key_click");
        List<Shortcut> keys = Arrays.asList(
            new Shortcut(click, NekoVendingTooltip.tr("view")),
            new Shortcut("Shift+" + click, NekoVendingTooltip.tr("trade")),
            new Shortcut("Shift", NekoVendingTooltip.tr(expanded ? "expanded" : "expand")),
            new Shortcut("Ctrl+" + click, NekoVendingTooltip.tr(favourite ? "unfavourite" : "favourite")));
        int leftWidth = Math.max(keyWidth(keys.get(0)), keyWidth(keys.get(2)));
        int rightWidth = Math.max(keyWidth(keys.get(1)), keyWidth(keys.get(3)));
        boolean paired = width >= leftWidth + rightWidth + GUTTER * 2 + 8;
        List<List<String>> actions = new ArrayList<>();
        int height = 7;
        for (Shortcut key : keys) {
            List<String> action = wrap(key.action(), width - GUTTER * 2 - measure(key.key()) - 10);
            actions.add(action);
            if (!paired) height += Math.max(12, action.size() * LINE_HEIGHT + 2);
        }
        return new Line(paired ? 31 : height, (ctx, x, y, w, h, theme) -> {
            GuiDraw.drawRect(x + 1, y + 2, w - 2, h - 2, titleBand);
            GuiDraw.drawRect(x + GUTTER, y + 2, w - GUTTER * 2, 1, rule);
            int second = x + w - GUTTER - rightWidth;
            int ky = y + 5;
            for (int i = 0; i < keys.size(); i++) {
                Shortcut key = keys.get(i);
                List<String> action = actions.get(i);
                int kx = paired && (i & 1) != 0 ? second : x + GUTTER;
                int keyY = paired ? y + 5 + i / 2 * 12 : ky;
                int badge = measure(key.key()) + 6;
                PixelDigitRenderer.drawPixelBevelBox(
                    kx,
                    keyY,
                    badge,
                    11,
                    rule,
                    paper,
                    Motion.lerpColor(rule, muted, .15f),
                    paper,
                    true);
                draw(key.key(), kx + 3, keyY + 2, text);
                drawLines(action, kx + badge + 4, keyY + 2, muted);
                ky += Math.max(12, action.size() * LINE_HEIGHT + 2);
            }
        });
    }

    private int keyWidth(Shortcut key) {
        return measure(key.key()) + 10 + measure(key.action());
    }

    void add(Line line) {
        lines.add(line);
    }

    int height() {
        return lines.stream()
            .mapToInt(Line::height)
            .sum();
    }

    void appendTo(RichTooltip tooltip) {
        int height = height() + 2;
        IDrawable receipt = (ctx, x, y, w, ignoredHeight, theme) -> {
            PixelDigitRenderer.drawPixelBevelBox(
                x - 3,
                y - 3,
                w + 6,
                height + 6,
                trim,
                Motion.lerpColor(paper, text, .17f),
                Motion.lerpColor(paper, text, .27f),
                paper,
                true);
            int top = y;
            for (Line row : lines) {
                row.face()
                    .draw(ctx, x, top, w, row.height(), theme);
                top += row.height();
            }
        };
        tooltip.addLine(
            receipt.asIcon()
                .size(width, height));
    }

    private void itemIcon(GuiContext ctx, WidgetTheme theme, ItemStack stack, int x, int y, int size) {
        slot.draw(ctx, x, y, size, size, theme);
        GuiDraw.drawItem(stack, x + (size - 16) / 2, y + (size - 16) / 2, 16, 16, ctx.getCurrentDrawingZ());
    }

    private void drawLines(List<String> values, int x, int y, int color) {
        for (int i = 0; i < values.size(); i++) draw(values.get(i), x, y + i * LINE_HEIGHT, color);
    }

    private int measure(String value) {
        return font.getStringWidth(value);
    }

    private static String clean(String value) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(value);
    }

    private static void draw(String value, int x, int y, int color) {
        GuiDraw.drawText(value, x, y, 1f, color, false);
    }

    private void right(String value, int x, int y, int color) {
        draw(value, x - measure(value), y, color);
    }

    private List<String> wrap(String value, int available) {
        if (measure(value) <= available) return Collections.singletonList(value);
        return font.listFormattedStringToWidth(value, Math.max(8, available));
    }

    private int ink(Tone tone) {
        return switch (tone) {
            case GOOD -> good;
            case BAD -> bad;
            case PAYMENT -> payment;
            case MUTED -> muted;
        };
    }
}

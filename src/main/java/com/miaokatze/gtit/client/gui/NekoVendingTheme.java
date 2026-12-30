// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;

import codegt.mui2.v7.modules.DomainIconButton.KeyTone;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** GTIT's vending appearance over the production MiaoUI skin. */
public final class NekoVendingTheme {

    public static final int INK = GtitUiSkin.INK.textPrimary;
    public static final int MUTED = GtitUiSkin.INK.textMuted;
    public static final int GOLD = GtitUiSkin.INK.accent;
    public static final int CYAN = GtitUiSkin.INK.statusInfo;
    public static final int TOOLTIP_INK = 0xffecdaba, TOOLTIP_TITLE = 0xfff1dfb0, TOOLTIP_MUTED = 0xffcdad89;
    public static final int GREEN = GtitUiSkin.INK.statusOnline;
    public static final int DANGER = GtitUiSkin.INK.statusError;
    public static final int LIGHT = GtitUiSkin.SKIN.skin()
        .palette()
        .textOnPrimary();
    public static final IDrawable PAPER = GtitUiSkin.PANEL;
    public static final IDrawable FRAME = GtitUiSkin.surface(Surface.CARD);
    public static final IDrawable PANEL = FRAME;
    public static final IDrawable INPUT = GtitUiSkin.surface(Surface.INPUT);
    public static final IDrawable SLOT = GtitUiSkin.surface(Surface.SLOT);
    public static final IDrawable BUTTON = GtitUiSkin.surface(Surface.BUTTON_NORMAL);
    public static final IDrawable HOVER = GtitUiSkin.surface(Surface.BUTTON_HOVER);
    public static final IDrawable PRESSED = GtitUiSkin.surface(Surface.BUTTON_SELECTED);
    public static final IDrawable SELECTED_HOVER = GtitUiSkin.surface(Surface.BUTTON_SELECTED_HOVER);
    public static final IDrawable DISABLED = GtitUiSkin.surface(Surface.BUTTON_DISABLED);
    public static final IDrawable WALLET = GtitUiSkin.surface(Surface.INSET);
    public static final IDrawable SHIMMER_WALLET = WALLET;

    private NekoVendingTheme() {}

    public static String text(String key, Object... arguments) {
        String langKey = "gtit.vending.ui." + key;
        return arguments.length == 0 ? StatCollector.translateToLocal(langKey)
            : StatCollector.translateToLocalFormatted(langKey, arguments);
    }

    /**
     * These player-facing names follow the item language, including in a detached preview without item registration.
     */
    public static String coinName(String currencyId, String fallback) {
        if (NekoCurrencyRegistrar.NEKO_ID.equals(currencyId)) {
            return StatCollector.translateToLocal("item.neko_coin.name");
        }
        if (NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(currencyId)) {
            return StatCollector.translateToLocal("item.shimmering_neko_coin.name");
        }
        return fallback;
    }

    /** Small stepped corners and a restrained pixel bevel, rather than stretching noisy paper textures. */
    public static IDrawable surface(int fill, int border) {
        return (context, x, y, width, height, theme) -> {
            GuiDraw.drawRect(x + 1, y, Math.max(0, width - 2), height, border);
            GuiDraw.drawRect(x, y + 1, width, Math.max(0, height - 2), border);
            GuiDraw.drawRect(x + 1, y + 1, Math.max(0, width - 2), Math.max(0, height - 2), fill);
            GuiDraw.drawRect(x + 2, y + 1, Math.max(0, width - 4), 1, 0x50ffffff);
            GuiDraw.drawRect(x + 1, y + 2, 1, Math.max(0, height - 4), 0x30ffffff);
            GuiDraw.drawRect(x + 2, y + height - 2, Math.max(0, width - 4), 1, 0x205a4526);
        };
    }

    public static IDrawable face(BooleanSupplier selected, BooleanSupplier active, boolean hover) {
        return (context, x, y, width, height, theme) -> {
            IDrawable face = !active.getAsBoolean() ? DISABLED
                : selected.getAsBoolean() ? hover ? SELECTED_HOVER : PRESSED : hover ? HOVER : BUTTON;
            face.draw(context, x, y, width, height, theme);
        };
    }

    /** Preserve the caller's click/sync handler while replacing vanilla blue button surfaces. */
    public static <B extends ButtonWidget<B>> B textButton(B button) {
        return GtitUiSkin.actionFace(button, () -> true, null, KeyTone.STANDARD);
    }

    public static ButtonWidget<?> button(Supplier<String> text, Runnable action) {
        return button(text, action, () -> false, () -> true);
    }

    public static ButtonWidget<?> button(Supplier<String> text, Runnable action, BooleanSupplier selected,
        BooleanSupplier active) {
        return GtitUiSkin.actionFace(new ButtonWidget<>().height(20), active, selected, KeyTone.STANDARD)
            .overlay(
                IKey.dynamic(text)
                    .color(() -> !active.getAsBoolean() ? GtitUiSkin.INK.textDisabled : INK)
                    .shadow(false))
            .onMousePressed(mouse -> {
                if (mouse != 0) return false;
                if (active.getAsBoolean()) action.run();
                return true;
            });
    }

    public static com.cleanroommc.modularui.screen.RichTooltip tooltip(
        com.cleanroommc.modularui.screen.RichTooltip tooltip) {
        // Builders are mirrored on the dedicated server; register client render events only client-side.
        return cpw.mods.fml.common.FMLCommonHandler.instance()
            .getEffectiveSide()
            .isClient() ? NekoVendingTooltip.apply(tooltip) : tooltip;
    }

    public static IDrawable row(BooleanSupplier selected) {
        return row(selected, false);
    }

    public static IDrawable row(BooleanSupplier selected, boolean hover) {
        IDrawable plain = GtitUiSkin.surface(Surface.ITEM_CELL);
        IDrawable hovered = GtitUiSkin.surface(Surface.ITEM_CELL_HOVER);
        IDrawable selection = GtitUiSkin.surface(Surface.ITEM_CELL_SELECTED);
        return (context, x, y, w, h, theme) -> (selected.getAsBoolean() ? selection : hover ? hovered : plain)
            .draw(context, x, y, w, h, theme);
    }
}

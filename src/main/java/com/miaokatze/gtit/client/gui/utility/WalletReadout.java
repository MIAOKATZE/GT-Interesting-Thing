// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui.utility;

import java.util.function.IntSupplier;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.Widget;
import com.miaokatze.miaoui.core.UiBehaviors;

import codegt.mui2.v7.modules.PixelDigitRenderer;

/** Common coin readout for the pocket and vending machine wallets. */
public final class WalletReadout extends Widget<WalletReadout> {

    private final IntSupplier amount;
    private int tint = GtitUiSkin.INK.textPrimary;

    public WalletReadout(IntSupplier amount) {
        this.amount = amount;
    }

    public void tint(int color) {
        tint = color;
    }

    public static String compact(int value) {
        if (value < 10_000) return Integer.toString(value);
        return value < 1_000_000 ? value / 1_000 + "K" : value / 1_000_000 + "M";
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        String text = compact(amount.getAsInt());
        int width = getArea().w();
        int height = getArea().h();
        if (PixelDigitRenderer.measureDotMatrixWidth(text, 1, 0, 1) <= width) {
            PixelDigitRenderer.drawDotMatrixString(text, 0, (height - 7) / 2, 1, 0, 1, tint, 0, false);
        } else {
            UiBehaviors.drawFittedSingleLine(text, 0, 0, width, height, tint, false, Alignment.CenterLeft);
        }
    }

    @Override
    public boolean canHoverThrough() {
        return true;
    }
}

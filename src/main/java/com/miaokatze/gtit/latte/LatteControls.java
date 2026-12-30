// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.miaoui.core.PixelFrame.*;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.latte.LatteCanvas.Glyph;
import com.miaokatze.miaoui.template.MiaoPageStyle;
import com.miaokatze.miaoui.template.MiaoPageStyle.Tone;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class LatteControls {

    private final LatteCanvas canvas;

    LatteControls(LatteCanvas canvas) {
        this.canvas = canvas;
    }

    static ParentWidget<?> surface(ParentWidget<?> p, int x, int y, int w, int h, IDrawable paint) {
        ParentWidget<?> info = new ParentWidget<>().pos(x, y)
            .size(w, h)
            .background(paint);
        p.child(info);
        return info;
    }

    static ButtonWidget<?> tap(ParentWidget<?> p, String id, int x, int y, int w, int h, BooleanSupplier enabled,
        Runnable action) {
        ButtonWidget<?> b = new ButtonWidget<>().name("latte-" + id)
            .pos(x, y)
            .size(w, h)
            .disableHoverBackground()
            .tooltipAutoUpdate(true)
            .onMouseTapped(button -> {
                if (button != 0 || !enabled.getAsBoolean()) return false;
                action.run();
                return true;
            });
        p.child(b);
        return b;
    }

    ButtonWidget<?> button(ParentWidget<?> p, String id, int x, int y, int w, Glyph icon, Supplier<String> label,
        Tone tone, BooleanSupplier enabled, Runnable action) {
        ButtonWidget<?> b = tap(p, id, x, y, w, 21, enabled, action);
        b.background((ctx, l, t, width, h, theme) -> {
            boolean active = enabled.getAsBoolean(), hot = b.isHovering() && active;
            int ink = canvas.style.button(l, t, width, h, tone, active, hot);
            String s = label.get();
            int reserve = icon == null ? 0 : 18;
            int offset = Math.max(
                3,
                (width - reserve
                    - TextRenderer.getFontRenderer()
                        .getStringWidth(s))
                    / 2);
            if (icon != null) icon.at(l + offset, t + 2);
            text(s, l + offset + reserve, t, width - 2 * offset - reserve + 1, h - 1, ink, Alignment.Center);
        });
        return b;
    }

    ButtonWidget<?> toggle(ParentWidget<?> p, String id, int x, int y, int w, Glyph icon, Supplier<String> label,
        BooleanSupplier on, String help, Runnable action) {
        ButtonWidget<?> b = tap(p, id, x, y, w, 23, () -> true, action);
        b.background((ctx, l, t, width, h, theme) -> {
            MiaoPageStyle style = canvas.style;
            boolean set = on.getAsBoolean(), hot = b.isHovering();
            int right = l + width - 27;
            pixels(r -> {
                if (hot) cut(r, l, t, width, h, style.hover);
                int rail = set ? style.light ? style.positive : 0xFF226762 : style.light ? style.border : 0xFF4C5978;
                int knob = style.light ? style.gleam : set ? style.positive : style.muted;
                plate(r, right, t + 6, 23, 11, hot ? style.accent : rail, rail, style.shade, rail);
                int start = right + (set ? 13 : 1);
                cut(r, start, t + 7 + LINE, 9, 9, style.shade);
                plate(r, start, t + 7, 9, 9, knob, knob, style.gleam, style.line);
            });
            if (icon != null) icon.at(l + 3, t + 3);
            int lead = icon == null ? 3 : 24;
            text(label.get(), l + lead, t, width - lead - 31, h, hot ? style.positive : style.ink);
        });
        b.addTooltipLine(IKey.lang(help));
        return b;
    }

    void heading(Glyph icon, String title, int x, int y, int w) {
        icon.at(x, y, 19);
        large(title, x + 24, y + 1, w - 24, canvas.style.ink);
    }
}

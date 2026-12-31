// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.client.latte.LatteCursorSettings.current;
import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.surface;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.*;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.latte.LatteArea;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.client.latte.LatteCompanion;
import com.miaokatze.gtit.client.latte.LatteCursorSettings;
import com.miaokatze.gtit.client.latte.LattePortrait;
import com.miaokatze.gtit.latte.LatteChannel.Action;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only the bond switch affects time together. Display choices stay on this client. */
@SideOnly(Side.CLIENT)
final class LatteMountPage {

    static final int PAGE = 8;
    private final LatteHandbookPanel menu;
    private final LatteCanvas panel;

    LatteMountPage(LatteHandbookPanel menu) {
        this.menu = menu;
        panel = menu.panel;
    }

    ParentWidget<?> page() {
        ParentWidget<?> p = scene();
        preview(p);
        ParentWidget<?> c = menu.card(p);
        surface(c, 13, 9, 198, 19, (ctx, x, y, w, h, t) -> panel.controls.heading(PIN, tr("mount.settings"), x, y, w));
        panel.controls.toggle(
            c,
            "mount",
            12,
            31,
            200,
            PAW,
            () -> tr("mount.enabled"),
            () -> v().mounted,
            KEY + "hint.mount",
            () -> menu.send(Action.MOUNT));
        surface(c, 13, 58, 198, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        toggle(c, 62, HOUSE, "portraitHud");
        toggle(c, 85, PACK, "portraitGui");
        toggle(c, 108, FEATHER, "portraitMotion");
        toggle(c, 131, CHAT, "invitations")
            .addTooltipLine(IKey.dynamic(() -> tr("mount.respond", LatteClient.responseBinding())));
        IPanelHandler editor = IPanelHandler.simple(panel, (parent, player) -> new LatteAreaEditor(panel, false), true);
        panel.controls
            .button(
                c,
                "portraitSize",
                13,
                157,
                96,
                null,
                () -> tr("mount.size", current().portraitSize),
                NORMAL,
                ALWAYS,
                editor::openPanel)
            .addTooltipLine(IKey.lang(KEY + "hint.portraitSize"));
        panel.controls.button(
            c,
            "portraitHideSeconds",
            115,
            157,
            96,
            CLOCK,
            () -> tr("mount.hide", current().portraitHideSeconds),
            NORMAL,
            ALWAYS,
            () -> {
                int seconds = current().portraitHideSeconds;
                current().with("portraitHideSeconds", seconds == 60 ? 15 : seconds * 2)
                    .apply();
            })
            .addTooltipLine(IKey.lang(KEY + "hint.portraitHideSeconds"));
        panel.controls
            .button(
                c,
                "mount-restore",
                13,
                181,
                198,
                PAW,
                () -> tr("mount.restore"),
                PRIMARY,
                LatteCompanion::hidden,
                LatteCompanion::restore)
            .setEnabledIf(w -> LatteCompanion.hidden());
        surface(c, 13, 181, 198, 21, (ctx, x, y, w, h, t) -> {
            String hint = !v().mounted ? LatteCursorPage.label("previewOnly")
                : current().portraitGui ? tr("mount.pause")
                    : current().portraitHud ? tr("mount.hudOnly") : LatteCursorPage.label("nowhere");
            text(hint, x, y, w, h, panel.style.muted, Alignment.Center);
        }).setEnabledIf(w -> !LatteCompanion.hidden());
        return p;
    }

    private ButtonWidget<?> toggle(ParentWidget<?> c, int y, Glyph icon, String key) {
        return panel.controls.toggle(
            c,
            key,
            12,
            y,
            200,
            icon,
            () -> tr(key),
            () -> current().on(key),
            KEY + "hint." + key,
            () -> current().with(key, !current().on(key))
                .apply());
    }

    private void preview(ParentWidget<?> p) {
        surface(p, 33, 43, 180, 162, (ctx, x, y, w, h, t) -> {
            int width = w * current().portraitSize / LatteArea.MAX_SIZE;
            int height = width * 9 / 10;
            LattePortrait
                .mounted(v().appearance, x + (w - width) / 2, y + h - height, width, height, ctx.getMuiContext());
        });
        surface(p, 20, 205, 206, 46, (ctx, x, y, w, h, t) -> {
            panel.style.sheet(x, y, w, h);
            boolean saved = LatteCursorSettings.saved();
            String line = saved ? tr("mount.inventory") : LatteCursorPage.label("unsaved");
            text(line, x + 8, y + 6, w - 16, 17, saved ? panel.style.ink : panel.style.negative, Alignment.Center);
            String sneak = LatteClient.sneakBinding();
            String open = sneak == null ? tr("shortcut", LatteClient.binding()) : tr("hint.offer", sneak);
            text(open, x + 8, y + 23, w - 16, 16, panel.style.muted, Alignment.Center);
        }).addTooltipLine(IKey.lang(KEY + "mount.drag"))
            .addTooltipLine(IKey.dynamic(() -> tr("mount.respond", LatteClient.responseBinding())));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.cleanroommc.modularui.drawable.GuiDraw.drawVerticalGradientRect;
import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.gtit.latte.LatteGrowth.MAX;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.*;
import static com.miaokatze.miaoui.core.PixelFrame.*;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.client.latte.LattePortrait;
import com.miaokatze.gtit.latte.LatteCanvas.Glyph;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.miaoui.core.Motion;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Growth and wardrobe share the same portrait tiles. Only the wardrobe owns a pending appearance choice. */
@SideOnly(Side.CLIENT)
final class LatteFormPages {

    private final LatteHandbookPanel menu;
    private final LatteCanvas panel;
    private Form path;
    private Form look;
    private boolean fixing;

    LatteFormPages(LatteHandbookPanel menu) {
        this.menu = menu;
        panel = menu.panel;
        path = v().training == Form.KITTEN ? Form.COMPANION : mastered() ? v().training : Form.SOLDIER;
        look = v().appearance;
    }

    void showPage(int index) {
        fixing = false;
        if (index == 2) look = v().appearance;
    }

    boolean cancelPreview() {
        if (!fixing) return false;
        fixing = false;
        return true;
    }

    private static final int[] SWATCH = { 0xFFAE6B69, 0xFF487F88, 0xFF4770A5 };

    // The gold rim follows the preview. The little check stays on the role actually in use.
    private void portraitTile(ParentWidget<?> c, Form form, int left, int top, boolean tree) {
        int size = 60;
        String id = tree ? form == Form.COMPANION ? "companion" : form.name() : "style-" + form.ordinal();
        ButtonWidget<?> b = tap(c, id, left, top, size, size + 1, () -> !fixing, () -> {
            if (tree) path = form;
            else look = form;
        });
        if (!tree) b.setEnabledIf(w -> !fixing);
        b.background((ctx, x, y, w, h, t) -> {
            boolean chosen = (tree ? path : look) == form;
            boolean hot = b.isHovering() && !fixing;
            boolean known = v().unlocked(form);
            int outline = chosen ? panel.style.accent
                : hot ? panel.style.positive : known ? panel.style.border : panel.style.track;
            pixels(r -> {
                cut(r, x, y + 1, w, h, panel.style.shade);
                plate(
                    r,
                    x,
                    y,
                    w,
                    h,
                    outline,
                    chosen ? panel.style.selected : panel.style.well,
                    panel.style.gleam,
                    panel.style.track);
            });
            int color = SWATCH[form.ordinal()];
            boolean visible = known || chosen || hot;
            int sky = panel.style.light ? Motion.lerpColor(color, panel.style.gleam, visible ? .48F : .73F)
                : visible ? color : 0xFF354360;
            int ground = panel.style.light ? panel.style.well : 0xFF222640;
            drawVerticalGradientRect(x + 2, y + 2, w - 4, h - 15, sky, ground);
            if (chosen || hot) pixels(r -> {
                star(r, x + 8, y + 9, chosen ? panel.style.accent : panel.style.positive);
                box(r, x + w - 8, y + 8, 2, 2, panel.style.ink);
            });
        })
            .overlay((ctx, x, y, w, h, t) -> {
                boolean active = (tree ? v().form : v().appearance) == form;
                boolean chosen = (tree ? path : look) == form;
                boolean known = v().unlocked(form);
                int edge = h - 15;
                LattePortrait.thumbnail(form, x + (w - edge) / 2, y + 2, edge, edge, ctx.getMuiContext());
                boolean ready = tree && !known && canChange(form);
                if (!known && !ready && !chosen && !b.isHovering())
                    drawRect(x + 2, y + 2, w - 4, h - 15, panel.style.light ? 0x54EAD4B7 : 0x6815203C);
                if (active || !known) {
                    pixels(r -> cut(r, x + w - 14, y - 1, 15, 14, panel.style.light ? panel.style.raised : 0xF0111D38));
                    (active ? CHECK : ready ? UP : LOCK).at(x + w - 13, y, 13);
                }
                text(
                    tr("style." + form.ordinal()),
                    x + 2,
                    y + h - 13,
                    w - 4,
                    12,
                    chosen ? panel.style.accent : known ? panel.style.ink : panel.style.muted,
                    Alignment.Center);
            })
            .addTooltipLine(IKey.dynamic(() -> {
                if (!tree) return tr(v().unlocked(form) ? "owned" : "locked", name(form));
                return tr(v().form == form ? "current" : v().unlocked(form) ? "learned" : "unlearned", name(form));
            }));
        if (tree) b.addTooltipLine(IKey.dynamic(() -> tr(switch (form) {
            case KITTEN -> "memoryRule";
            case COMPANION -> v().unlocked(form) ? "hint.base" : "hint.origin";
            case SOLDIER -> "hint.ranged";
        })));
    }

    ParentWidget<?> growth() {
        ParentWidget<?> p = scene();
        LattePortrait portrait = new LattePortrait(() -> path).preview();
        p.child(
            portrait.pos(20, 41)
                .size(169, 200)
                .background((ctx, x, y, w, h, t) -> shadow(x + w / 2, y + 193)));
        p.overlay((ctx, x, y, w, h, t) -> LatteClient.drawBookReply(x + 104, y + 31 + portrait.captionDrop()));
        ParentWidget<?> c = surface(p, 204, 38, 260, 222, (ctx, x, y, w, h, t) -> panel.style.sheet(x, y, w, h));
        surface(c, 12, 6, 236, 23, (ctx, x, y, w, h, t) -> {
            String title = path == v().form ? tr("next") : tr("previewPath", tr("style." + path.ordinal()));
            panel.controls.heading(LEAF, title, x, y + 1, 132);
            text(
                mastered() ? tr("done") : tr("xp", v().experience + " / " + MAX),
                x + 136,
                y + 1,
                100,
                12,
                panel.style.positive,
                Alignment.CenterRight);
            panel.style.meter(x + 136, y + 16, 100, mastered() ? MAX : v().experience, MAX, panel.style.positive);
        }).tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr(mastered() ? "hint.done" : "hint.xp")));
        surface(c, 12, 32, 236, 96, (ctx, x, y, w, h, t) -> pixels(b -> {
            for (int i = 0; i < 2; i++) {
                boolean unlocked = v().unlocked(i == 0 ? Form.COMPANION : Form.SOLDIER);
                int line = unlocked ? panel.style.positive : panel.style.border;
                int mid = x + 75 + 86 * i;
                box(b, mid - 13, y + 47 - LINE, 26, 2 * LINE, line);
                star(b, mid, y + 47, unlocked ? panel.style.positive : panel.style.accent);
            }
        }));
        for (Form form : Form.values()) portraitTile(c, form, 14 + 86 * form.ordinal(), 48, true);
        surface(c, 12, 132, 128, 30, (ctx, x, y, w, h, t) -> {
            Glyph emblem = switch (path) {
                case KITTEN -> PAW;
                case COMPANION -> COOKIE;
                case SOLDIER -> SHIELD;
            };
            emblem.at(x, y + 5, 20);
            text(trait(), x + 23, y + 1, w - 23, 14, panel.style.accent);
            text(need(), x + 23, y + 15, w - 23, 13, panel.style.muted);
        }).tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(this::growthHint))
            .addTooltipLine(IKey.dynamic(this::supplies));
        panel.controls
            .button(c, "change", 143, 137, 105, null, this::advanceLabel, PRIMARY, () -> canChange(path), this::change)
            .addTooltipLine(IKey.dynamic(() -> !close() ? tr("remote") : growthHint()))
            .addTooltipLine(IKey.dynamic(this::supplies))
            .addTooltipLine(IKey.dynamic(() -> mastered() ? tr("hint.done") : tr("newStage")));
        surface(c, 12, 166, 236, 19, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x, y, w);
            text(tr("focus." + v().focus), x, y + 2, w, h - 2, panel.style.muted);
        }).addTooltipLine(IKey.lang(KEY + "hint.stat"));
        stat(c, 0, Action.TRAIN_POWER, BLADE);
        stat(c, 1, Action.TRAIN_GUARD, SHIELD);
        stat(c, 2, Action.TRAIN_AGILITY, FEATHER);
        return p;
    }

    private String trait() {
        if (path == Form.SOLDIER) return tr("ranged");
        return path == Form.COMPANION && !v().unlocked(path) ? tr("growWith") : tr("style." + path.ordinal());
    }

    private String advanceLabel() {
        if (v().form == path) return tr("active");
        if (path == Form.KITTEN) return tr("originStage");
        return changeLabel();
    }

    private String need() {
        if (path == Form.KITTEN) return tr("beginning");
        return price();
    }

    private static int points(int i) {
        return i == 0 ? v().power : i == 1 ? v().guard : v().agility;
    }

    private void stat(ParentWidget<?> c, int i, Action a, Glyph symbol) {
        ButtonWidget<?> b = tap(c, a.name(), 12 + i * 80, 185, 76, 27, LatteHandbookPanel::close, () -> menu.send(a));
        b.background((ctx, x, y, w, h, t) -> {
            boolean selected = v().focus == i + 1;
            int color = selected ? panel.style.accent : panel.style.positive;
            pixels(r -> {
                cut(
                    r,
                    x,
                    y,
                    w,
                    h,
                    selected ? panel.style.selected : b.isHovering() ? panel.style.hover : panel.style.raised);
                if (selected) box(r, x, y + 3, 2, h - 6, panel.style.accent);
            });
            symbol.at(x + 3, y + 1);
            text(tr("stat." + i), x + 20, y + 1, w - 44, 17, selected ? panel.style.accent : panel.style.ink);
            text(Integer.toString(points(i)), x + w - 25, y + 1, 21, 17, color, Alignment.CenterRight);
            panel.style.meter(x + 5, y + h - 8, w - 10, points(i), MAX, color);
        })
            .addTooltipLine(IKey.lang(KEY + "hint.effect." + i))
            .addTooltipLine(IKey.lang(KEY + "hint.stat"));
    }

    private String price() {
        if (v().form == path) return tr("stage." + path.ordinal());
        if (v().unlocked(path)) return tr("free");
        return tr(path == Form.COMPANION ? "cookie" : "sentinel");
    }

    private String changeLabel() {
        String label = path == Form.COMPANION ? tr("style.1") : act(Action.SOLDIER);
        if (v().unlocked(path)) return tr("switch", label);
        if (path == Form.SOLDIER && v().training == Form.KITTEN) return tr("growFirst");
        if (v().experience < MAX) {
            int step = LatteGrowth.xpPerMemory(v().training);
            return tr("needXp", (MAX - v().experience + step - 1) / step);
        }
        if (!menu.has(Kind.COOKIE)) return tr("needCookie");
        if (path == Form.SOLDIER && !menu.has(Kind.SENTINEL)) return tr("needSentinel");
        return path == Form.COMPANION ? tr("grow") : tr("unlock", label);
    }

    private String growthHint() {
        if (path == Form.KITTEN) return tr("memoryRule");
        if (path == Form.SOLDIER) return tr("hint.ranged");
        return tr(v().unlocked(path) ? "hint.base" : "hint.origin");
    }

    private String supplies() {
        if (path == Form.KITTEN || v().unlocked(path)) return "";
        if (LatteSupply.find(menu.player, Kind.COOKIE) == LatteSupply.PROTECTED) return tr("keepCookie");
        if (path == Form.SOLDIER && LatteSupply.find(menu.player, Kind.SENTINEL) == LatteSupply.PROTECTED)
            return tr("keepSentinel");
        return tr(path == Form.SOLDIER ? "sourceSentinel" : "sourceCookie");
    }

    private boolean canChange(Form candidate) {
        if (!close() || !menu.freeHand() || v().form == candidate || candidate == Form.KITTEN) return false;
        if (v().unlocked(candidate)) return true;
        return v().experience >= MAX && menu.has(Kind.COOKIE)
            && (candidate == Form.COMPANION || v().training != Form.KITTEN && menu.has(Kind.SENTINEL));
    }

    private void change() {
        menu.send(path == Form.SOLDIER ? Action.SOLDIER : v().training == Form.KITTEN ? Action.GROW : Action.COMPANION);
    }

    ParentWidget<?> appearance() {
        ParentWidget<?> p = scene();
        LattePortrait portrait = hero(p, () -> look, true);
        p.overlay((ctx, x, y, w, h, t) -> LatteClient.drawBookReply(x + 123, y + 31 + portrait.captionDrop()));
        ParentWidget<?> c = menu.card(p);
        surface(c, 13, 7, 198, 21, (ctx, x, y, w, h, t) -> {
            panel.controls.heading(SHIRT, name(look), x, y + 1, 115);
            text(
                tr(v().pinned < 0 ? "auto" : "pinned", name(v().appearance)),
                x + 115,
                y + 1,
                83,
                20,
                v().pinned < 0 ? panel.style.muted : panel.style.positive,
                Alignment.CenterRight);
        }).addTooltipLine(IKey.lang(KEY + "lookRule"));
        for (Form form : Form.values()) portraitTile(c, form, 14 + 68 * form.ordinal(), 63, false);
        panel.controls
            .button(
                c,
                "pin",
                50,
                177,
                124,
                PIN,
                () -> tr(v().unlocked(look) ? "pin" : "lockedLook"),
                PRIMARY,
                () -> canPin() && menu.has(Kind.TREAT),
                () -> fixing = true)
            .setEnabledIf(w -> !fixing && look.ordinal() != v().pinned)
            .addTooltipLine(IKey.dynamic(this::pinHelp));
        panel.controls
            .button(
                c,
                "unpin",
                50,
                177,
                124,
                BACK,
                () -> tr("unpin"),
                NORMAL,
                () -> close() && v().pinned >= 0,
                this::unpin)
            .setEnabledIf(w -> !fixing && v().pinned == look.ordinal())
            .addTooltipLine(IKey.lang(KEY + "hint.unpin"));
        ParentWidget<?> prompt = surface(c, 8, 30, 208, 175, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x + 6, y + 2, w - 12);
            drawVerticalGradientRect(x + 69, y + 10, 70, 65, SWATCH[look.ordinal()], 0x00151F3C);
            LattePortrait.thumbnail(look, x + 71, y + 10, 66, 65, ctx.getMuiContext());
            text(tr("fixThis", name(look)), x + 8, y + 77, w - 16, 18, panel.style.ink, Alignment.Center);
            TREAT.at(x + 28, y + 97, 20);
            text(tr(menu.has(Kind.TREAT) ? "spendTreat" : "needTreat"), x + 52, y + 98, w - 61, 18, panel.style.accent);
            text(tr("lookRule"), x + 10, y + 151, w - 20, 16, panel.style.muted, Alignment.Center);
        });
        prompt.setEnabledIf(w -> fixing);
        panel.controls
            .button(prompt, "cancel-pin", 8, 120, 92, null, () -> tr("cancel"), NORMAL, ALWAYS, () -> fixing = false);
        panel.controls.button(
            prompt,
            "confirm-pin",
            108,
            120,
            92,
            PIN,
            () -> tr("pinYes"),
            PRIMARY,
            () -> fixing && canPin() && menu.has(Kind.TREAT),
            this::pin);
        return p;
    }

    private String pinHelp() {
        if (!v().unlocked(look)) return tr("locked", name(look));
        if (!close()) return tr("remote");
        if (LatteSupply.find(menu.player, Kind.TREAT) == LatteSupply.PROTECTED) return tr("keepTreat");
        return tr(menu.has(Kind.TREAT) ? "hint.pin" : "needTreat");
    }

    private boolean canPin() {
        return close() && menu.freeHand() && v().unlocked(look) && v().pinned != look.ordinal();
    }

    private void unpin() {
        menu.send(Action.UNPIN);
        look = v().form;
    }

    private void pin() {
        fixing = false;
        menu.send(switch (look) {
            case KITTEN -> Action.PIN_KITTEN;
            case COMPANION -> Action.PIN_COMPANION;
            case SOLDIER -> Action.PIN_SOLDIER;
        });
    }
}

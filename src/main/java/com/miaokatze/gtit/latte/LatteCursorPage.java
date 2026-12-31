// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.client.latte.LatteCursorSettings.LOOKS;
import static com.miaokatze.gtit.client.latte.LatteCursorSettings.current;
import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.ALWAYS;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.scene;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.v;
import static com.miaokatze.miaoui.core.PixelFrame.*;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import java.util.BitSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.miaokatze.gtit.client.latte.LatteCursor;
import com.miaokatze.gtit.client.latte.LatteCursorKeys;
import com.miaokatze.gtit.client.latte.LatteCursorSettings;
import com.miaokatze.gtit.client.latte.LatteKeyLayout;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Local preview and physical key choices. No inventory, server actions or keyboard listeners. */
@SideOnly(Side.CLIENT)
final class LatteCursorPage {

    static final int PAGE = 7;
    private static final String KEY = "gtit.latte.cursor.";
    private static final int WIDTH_INNER = 266;
    private static final ResourceLocation FACES = new ResourceLocation("gtit", "textures/latte/portraits.png");
    private final LatteHandbookPanel menu;
    private final LatteCanvas panel;
    private final PagedWidget.Controller tabs = new PagedWidget.Controller();
    private int section;
    private BitSet bound = new BitSet();

    LatteCursorPage(LatteHandbookPanel menu) {
        this.menu = menu;
        panel = menu.panel;
    }

    static String label(String suffix) {
        return StatCollector.translateToLocal(KEY + suffix);
    }

    private static ParentWidget<?> section() {
        return new ParentWidget<>().pos(0, 0)
            .size(WIDTH_INNER, 172);
    }

    ParentWidget<?> page() {
        ParentWidget<?> page = scene();
        preview(surface(page, 16, 42, 152, 214, (ctx, x, y, w, h, t) -> panel.style.sheet(x, y, w, h)));
        ParentWidget<?> card = surface(page, 178, 42, 286, 214, (ctx, x, y, w, h, t) -> panel.style.sheet(x, y, w, h));
        tab(card, 0, "display");
        tab(card, 1, "looks");
        tab(card, 2, "keys");
        tab(card, 3, "actions");
        card.child(
            new PagedWidget<>().name("latte-cursor-pages")
                .pos(10, 34)
                .size(WIDTH_INNER, 172)
                .controller(tabs)
                .onPageChange(index -> {
                    section = index;
                    if (index == 2) bound = LatteCursorKeys.bindings();
                })
                .addPage(display())
                .addPage(looks())
                .addPage(keys())
                .addPage(actions()));
        return page;
    }

    private void tab(ParentWidget<?> card, int index, String key) {
        choice(
            card,
            key,
            10 + 67 * index,
            9,
            65,
            21,
            () -> label(key),
            () -> section == index,
            () -> tabs.setPage(index));
    }

    private void preview(ParentWidget<?> card) {
        surface(card, 10, 8, 132, 21, (ctx, x, y, w, h, t) -> panel.controls.heading(PAW, label("title"), x, y, w));
        ButtonWidget<?> preview = tap(
            card,
            "cursor-preview",
            9,
            33,
            134,
            92,
            ALWAYS,
            () -> LatteCursor.tryPreview(false));
        preview.playClickSound(false)
            .background((ctx, x, y, w, h, t) -> {
                pixels(b -> cut(b, x, y, w, h, preview.isHovering() ? panel.style.hover : panel.style.well, 4));
                LatteCursor.renderPreview(x, y, w, h);
            });
        surface(card, 9, 125, 134, 19, (ctx, x, y, w, h, t) -> {
            boolean saved = LatteCursorSettings.saved();
            String caption = !saved ? label("unsaved") : preview.isHovering() ? label("hint.preview") : caption();
            text(caption, x, y, w, h, saved ? panel.style.accent : panel.style.negative, Alignment.Center);
        });
        toggle(card, "enabled", 9, 145, 134);
        panel.controls.button(
            card,
            "cursor-back",
            10,
            178,
            63,
            BACK,
            () -> label("back"),
            NORMAL,
            menu::freeHand,
            () -> menu.nav.setPage(4));
        panel.controls
            .button(
                card,
                "cursor-try",
                79,
                178,
                63,
                null,
                () -> label("try"),
                NORMAL,
                ALWAYS,
                () -> LatteCursor.tryPreview(true))
            .playClickSound(false)
            .addTooltipLine(IKey.lang(KEY + "hint.try"));
    }

    private String caption() {
        LatteCursorSettings s = current();
        if (!s.enabled) return label("previewOnly");
        if (!s.mui && !s.gui && !s.hud) return label("nowhere");
        if (s.mountedOnly && !v().mounted) return label("unmounted");
        if (section == 3) return label(s.reducedMotion ? "quiet" : "play");
        String shape = label("shape." + (s.shape(v().appearance.ordinal()) + 1));
        return s.toy == 0 || s.reducedMotion ? shape : shape + " · " + label("toy." + s.toy);
    }

    private ParentWidget<?> display() {
        ParentWidget<?> p = section();
        toggle(p, "mui", 0, 0, 130);
        toggle(p, "gui", 136, 0, 130);
        toggle(p, "hud", 0, 23, 130);
        toggle(p, "mountedOnly", 136, 23, 130);
        surface(p, 2, 49, WIDTH_INNER - 4, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        IPanelHandler editor = IPanelHandler.simple(panel, (parent, player) -> new LatteAreaEditor(panel, true), true);
        panel.controls
            .button(
                p,
                "cursor-area",
                1,
                55,
                128,
                PIN,
                () -> label("area") + "  " + current().size + "%",
                NORMAL,
                ALWAYS,
                editor::openPanel)
            .addTooltipLine(IKey.lang(KEY + "hint.area"));
        panel.controls
            .button(
                p,
                "cursor-intensity",
                137,
                55,
                128,
                null,
                () -> label("intensity") + "  " + label("intensity." + current().intensity),
                NORMAL,
                ALWAYS,
                () -> current().with("intensity", current().intensity % 3 + 1)
                    .apply())
            .addTooltipLine(IKey.lang(KEY + "hint.intensity"));
        toggle(p, "mouse", 0, 80, 130);
        toggle(p, "keyboard", 136, 80, 130);
        surface(p, 2, 109, WIDTH_INNER - 4, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        toggle(p, "glow", 0, 116, 130);
        toggle(p, "reducedMotion", 136, 116, 130);
        surface(p, 4, 146, 126, 21, (ctx, l, top, w, h, t) -> {
            int option = current().toy;
            text(label("toy"), l, top, 37, h, panel.style.ink);
            text(label("toy." + option), l + 40, top, w - 40, h, option == 0 ? panel.style.muted : panel.style.accent);
        });
        for (int i = 0; i <= 5; i++) toy(p, i);
        return p;
    }

    // The first frame of each row is a neutral pose baked from the same mesh as the live preview.
    private void toy(ParentWidget<?> p, int option) {
        ButtonWidget<?> b = tap(p, "cursor-toy-" + option, 136 + option * 22, 146, 20, 21, ALWAYS, () -> {
            if (current().toy != option) current().with("toy", option)
                .apply();
            LatteCursor.tryToy();
        });
        b.playClickSound(false)
            .background((ctx, x, y, w, h, t) -> {
                boolean selected = current().toy == option;
                int ink = panel.style.button(x, y, w, h, selected ? PRIMARY : NORMAL, true, b.isHovering());
                if (option == 0) emptyMark(x + w / 2, y + h / 2, ink);
                else icon(LatteCursor.TOY_SHEET, x + 1, y + 1, 18, 0, option - 1, 16, 16);
            })
            .addTooltipLine(IKey.lang(KEY + "toy." + option))
            .addTooltipLine(IKey.lang(KEY + "hint.toy"));
    }

    private void toggle(ParentWidget<?> p, String key, int x, int y, int width) {
        panel.controls.toggle(
            p,
            "cursor-" + key,
            x,
            y,
            width,
            null,
            () -> label(key),
            () -> current().on(key),
            KEY + "hint." + key,
            () -> current().with(key, !current().on(key))
                .apply());
    }

    private ParentWidget<?> looks() {
        ParentWidget<?> p = section();
        for (int i = 0; i <= LOOKS; i++) portrait(p, i);
        surface(p, 2, 137, WIDTH_INNER - 4, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        ButtonWidget<?> bow = panel.controls.toggle(
            p,
            "cursor-ribbon",
            1,
            144,
            WIDTH_INNER - 2,
            null,
            () -> label("ribbon"),
            () -> current().ribbon,
            KEY + "hint.ribbon",
            () -> current().with("ribbon", !current().ribbon)
                .apply());
        bow.playClickSound(false)
            .setEnabledIf(b -> current().shape == LOOKS);
        surface(p, 1, 144, WIDTH_INNER - 2, 23, (ctx, x, y, w, h, t) -> {
            int face = current().shape(v().appearance.ordinal()) + 1;
            text(label("habit." + face), x + 2, y, w - 4, h, panel.style.muted, Alignment.Center);
        }).setEnabledIf(b -> current().shape != LOOKS);
        return p;
    }

    private void portrait(ParentWidget<?> p, int shape) {
        boolean follow = shape == 0;
        ButtonWidget<?> b = tap(
            p,
            "cursor-shape-" + shape,
            follow ? 1 : 1 + (shape - 1) % 2 * 134,
            follow ? 1 : 31 + (shape - 1) / 2 * 52,
            follow ? 264 : 130,
            follow ? 25 : 48,
            ALWAYS,
            () -> {
                if (current().shape != shape) current().with("shape", shape)
                    .apply();
            });
        b.background((ctx, x, y, w, h, t) -> {
            boolean selected = current().shape == shape;
            int ink = panel.style.button(x, y, w, h, selected ? PRIMARY : NORMAL, true, b.isHovering());
            if (follow) {
                PAW.at(x + 7, y + 4, 16);
                text(label("shape.0"), x + 24, y, w - 48, h - 1, ink, Alignment.Center);
            } else {
                icon(FACES, x + 4, y + 3, 42, shape - 1, 0, LOOKS, 1);
                text(label("shape." + shape), x + 48, y, w - 52, h - 1, ink, Alignment.Center);
            }
            if (selected) CHECK.at(x + w - 17, y + h - 16, 12);
        })
            .addTooltipLine(IKey.lang(KEY + (follow ? "hint.auto" : "hint.shape")));
    }

    private ParentWidget<?> actions() {
        ParentWidget<?> p = section();
        toggle(p, "leap", 0, 0, 130);
        toggle(p, "dizzy", 136, 0, 130);
        toggle(p, "laser", 0, 23, 130);
        toggle(p, "nuzzle", 136, 23, 130);
        toggle(p, "scroll", 0, 46, 130);
        toggle(p, "chest", 136, 46, 130);
        surface(p, 2, 73, WIDTH_INNER - 4, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        toggle(p, "cursorSounds", 0, 78, 130);
        toggle(p, "rescueSounds", 136, 78, 130);
        toggle(p, "motionSounds", 0, 101, 130);
        panel.controls.button(
            p,
            "cursor-volume",
            137,
            102,
            128,
            null,
            () -> label("volume") + "  " + current().volume + "%",
            NORMAL,
            ALWAYS,
            () -> {
                int v = current().volume;
                current().with("volume", v == 100 ? 0 : v < 25 ? 25 : Math.min(100, v + 15))
                    .apply();
                LatteCursor.tryPreview(false);
            })
            .playClickSound(false)
            .addTooltipLine(IKey.lang(KEY + "hint.volume"));
        surface(p, 2, 130, WIDTH_INNER - 4, 1, (ctx, x, y, w, h, t) -> panel.style.rule(x, y, w));
        tryAction(p, 0, "scroll", COFFEE, LatteCursor::tryScroll);
        tryAction(p, 1, "nuzzle", HEART, LatteCursor::tryNuzzle);
        tryAction(p, 2, "chest", PACK, LatteCursor::tryChest);
        return p;
    }

    private void tryAction(ParentWidget<?> p, int index, String key, Glyph glyph, Runnable demo) {
        panel.controls
            .button(
                p,
                "cursor-try-" + key,
                1 + index * 89,
                139,
                86,
                glyph,
                () -> label("try." + key),
                NORMAL,
                () -> index == 2 || !current().reducedMotion,
                demo)
            .playClickSound(false)
            .addTooltipLine(IKey.lang(KEY + "hint." + key));
    }

    private static void emptyMark(int x, int y, int ink) {
        pixels(r -> {
            for (int i = -3; i <= 3; i++) {
                box(r, x - 1 + i, y - 1 + i, 2, 2, ink);
                box(r, x - 1 - i, y - 1 + i, 2, 2, ink);
            }
        });
    }

    // Sample within cell boundaries even at fractional GUI scales.
    private static void icon(ResourceLocation atlas, int x, int y, int size, int col, int row, int cols, int rows) {
        float edge = .5F / (atlas == FACES ? 128 : 64);
        GL11.glColor4f(1, 1, 1, 1);
        GuiDraw.drawTexture(
            atlas,
            x,
            y,
            x + size,
            y + size,
            (col + edge) / cols,
            (row + edge) / rows,
            (col + 1 - edge) / cols,
            (row + 1 - edge) / rows,
            true);
    }

    private ParentWidget<?> keys() {
        ParentWidget<?> p = section();
        PagedWidget<?> board = new PagedWidget<>().name("latte-cursor-key-groups")
            .pos(0, 23)
            .size(WIDTH_INNER, 103);
        for (LatteKeyLayout layout : LatteKeyLayout.values()) {
            int index = layout.ordinal();
            choice(
                p,
                "keys-" + layout.id,
                67 * index,
                0,
                65,
                19,
                () -> label("keys." + layout.id),
                () -> board.getCurrentPageIndex() == index,
                () -> board.setPage(index));
            board.addPage(keyGroup(layout));
        }
        p.child(board);
        toggle(p, "legends", 0, 129, 103);
        keyAction(
            p,
            "all",
            107,
            46,
            () -> current().allKeys(true)
                .apply());
        keyAction(
            p,
            "clear",
            156,
            46,
            () -> current().allKeys(false)
                .apply());
        keyAction(
            p,
            "reset",
            205,
            60,
            () -> current().resetKeys()
                .apply());
        surface(p, 2, 153, WIDTH_INNER - 4, 19, (ctx, x, y, w, h, t) -> {
            boolean active = current().keyboard;
            panel.style.rule(x, y, w);
            text(
                label(active ? "lit" : "keyboardOff"),
                x + 2,
                y + 1,
                w - 4,
                h - 1,
                active ? panel.style.muted : panel.style.negative);
        });
        return p;
    }

    private void keyAction(ParentWidget<?> p, String name, int x, int w, Runnable action) {
        panel.controls.button(p, "cursor-" + name + "-keys", x, 130, w, null, () -> label(name), NORMAL, ALWAYS, action)
            .addTooltipLine(IKey.lang(KEY + "hint." + name));
    }

    private ParentWidget<?> keyGroup(LatteKeyLayout layout) {
        ParentWidget<?> group = new ParentWidget<>().pos(0, 0)
            .size(WIDTH_INNER, 103);
        int top = (5 - layout.rowCount()) * 21 / 2;
        for (int row = 0; row < layout.rowCount(); row++) {
            int[] codes = layout.codes(row);
            int span = 0;
            for (int code : codes) span += keyWidth(layout, codes.length, code);
            int x = (WIDTH_INNER - span + 2) / 2;
            for (int code : codes) {
                int width = keyWidth(layout, codes.length, code);
                if (code != Keyboard.KEY_NONE) key(group, code, x, top + row * 21, width - 2);
                x += width;
            }
        }
        return group;
    }

    private static int keyWidth(LatteKeyLayout layout, int columns, int code) {
        if (layout == LatteKeyLayout.PAD) return code == Keyboard.KEY_NUMPAD0 ? 96 : 48;
        if (layout != LatteKeyLayout.MAIN) return Math.min(56, WIDTH_INNER / columns);
        return switch (code) {
            case Keyboard.KEY_BACK, Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT, Keyboard.KEY_TAB, Keyboard.KEY_RETURN -> 32;
            case Keyboard.KEY_CAPITAL -> 36;
            case Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, Keyboard.KEY_APPS -> 28;
            case Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA -> 26;
            case Keyboard.KEY_SPACE -> 78;
            default -> columns == 12 ? 20 : 18;
        };
    }

    private void key(ParentWidget<?> p, int code, int x, int y, int w) {
        BooleanSupplier chosen = () -> current().responds(code);
        ButtonWidget<?> b = choice(p, "key-" + code, x, y, w, 19, () -> keyName(code), chosen, () -> {
            current().toggleKey(code)
                .apply();
            if (chosen.getAsBoolean()) LatteCursor.tryKey(code);
        });
        b.playClickSound(false)
            .tooltipBuilder(t -> {
                t.addLine(IKey.dynamic(() -> keyHint(code)));
                t.addLine(IKey.lang(KEY + (chosen.getAsBoolean() ? "hint.ignore" : "hint.react")));
                if (bound.get(code)) t.addLine(IKey.lang(KEY + "hint.bound"));
            });
    }

    private static String keyName(int code) {
        return switch (code) {
            case Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT -> "Shift";
            case Keyboard.KEY_LMENU, Keyboard.KEY_RMENU -> "Alt";
            case Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL -> "Ctrl";
            case Keyboard.KEY_LMETA, Keyboard.KEY_RMETA -> "Win";
            case Keyboard.KEY_BACK -> label("backspace");
            case Keyboard.KEY_SPACE -> label("spacebar");
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> label("enter");
            default -> LatteCursorKeys.label(code);
        };
    }

    private static String keyHint(int code) {
        return switch (code) {
            case Keyboard.KEY_LSHIFT -> label("leftShift");
            case Keyboard.KEY_RSHIFT -> label("rightShift");
            case Keyboard.KEY_BACK -> "Backspace";
            case Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA -> LatteCursorKeys
                .label(code);
            default -> GameSettings.getKeyDisplayString(code);
        };
    }

    private ButtonWidget<?> choice(ParentWidget<?> p, String key, int x, int y, int width, int height,
        Supplier<String> title, BooleanSupplier selected, Runnable click) {
        ButtonWidget<?> b = tap(p, "cursor-" + key, x, y, width, height, ALWAYS, click);
        b.background((ctx, l, top, w, h, t) -> {
            boolean chosen = selected.getAsBoolean();
            int ink = panel.style.button(l, top, w, h, chosen ? PRIMARY : NORMAL, true, b.isHovering());
            text(title.get(), l + 2, top, w - 4, h - 1, ink, Alignment.Center);
            if (chosen) pixels(r -> box(r, l + w / 2 - 3, top + h - 4, 6, 1, ink));
        });
        return b;
    }
}

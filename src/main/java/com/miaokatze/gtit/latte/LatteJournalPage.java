// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.gtit.latte.LatteGrowth.ATTENTION;
import static com.miaokatze.gtit.latte.LatteGrowth.MAX;
import static com.miaokatze.gtit.latte.LatteGrowth.MEAL;
import static com.miaokatze.gtit.latte.LatteGrowth.OUTING;
import static com.miaokatze.gtit.latte.LatteGrowth.PET;
import static com.miaokatze.gtit.latte.LatteGrowth.SHARING;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.*;
import static com.miaokatze.miaoui.core.PixelFrame.*;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.latte.LatteCanvas.Glyph;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteGrowth.Form;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Current moments and immutable diary entries. A bookmark follows its memory number, not a slot. */
@SideOnly(Side.CLIENT)
final class LatteJournalPage {

    private final LatteHandbookPanel menu;
    private final LatteCanvas panel;
    private int bookmark;

    LatteJournalPage(LatteHandbookPanel menu) {
        this.menu = menu;
        panel = menu.panel;
    }

    private static String moments(int mask) {
        if (mask == 0) return tr("quiet");
        String text = "";
        for (int bit = PET; bit <= LatteGrowth.EVENTS; bit <<= 1) {
            if ((mask & bit) == 0) continue;
            String part = tr("moment." + bit);
            text = text.isEmpty() ? part : tr("together", text, part);
        }
        return text;
    }

    private static boolean continuing() {
        return v().pending && !LatteGrowth.enoughActivities(v().care);
    }

    private static String status() {
        if (continuing()) return tr("status.pending");
        int events = v().care;
        if (LatteGrowth.enoughActivities(events)) return tr("status.ready");
        if (events == 0 || !close()) return tr("status.quiet");
        return tr((events & ATTENTION) != 0 ? "status.share" : "status.pet");
    }

    private int minutesLeft() {
        int left = Math.max(0, 60 - v().minutes);
        return menu.pack.hasCharm(LatteCharm.Kind.BELL, -1) ? (4 * left + 4) / 5 : left;
    }

    private String invitation() {
        if (continuing()) return tr("pending", minutesLeft());
        int events = v().care;
        if (events == 0 && v().minutes < 60
            && mastered()
            && v().bond >= LatteGrowth.MAX_BOND
            && v().power == MAX
            && v().guard == MAX
            && v().agility == MAX) return tr("complete");
        if (v().minutes >= 120) return tr(events == 0 ? "doubleStart" : "doubleReady");
        if (events == 0) {
            if (v().minutes >= 60) return tr("needMoments");
            if (v().lastMemory != 0) return tr("last", moments(v().lastMemory));
            return tr("first");
        }
        if (!LatteGrowth.enoughActivities(events)) {
            if ((events & (LatteGrowth.REPLY | LatteGrowth.COFFEE | LatteGrowth.CRAFT | LatteGrowth.HOME)) != 0)
                return tr("now", moments(events));
            if (events == MEAL) return tr("afterMeal");
            if ((events & ATTENTION) != 0) return tr((events & LatteGrowth.PLAY) != 0 ? "afterPlay" : "afterPet");
            if ((events & LatteGrowth.CATCH) != 0) return tr("afterFishing");
            return tr((events & LatteGrowth.HELP) != 0 ? "afterBattle" : "afterJourney");
        }
        return tr("wait", minutesLeft());
    }

    void memories(ParentWidget<?> c) {
        surface(c, 14, 0, 196, 23, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x, y, w);
            CLOCK.at(x, y + 5, 15);
            int kinds = Math.min(2, LatteGrowth.activityCount(v().care));
            text(
                continuing() ? tr("pending", minutesLeft())
                    : tr(v().minutes > 60 ? "timeBank" : "time", v().minutes, kinds),
                x + 18,
                y + 4,
                114,
                18,
                panel.style.muted);
            for (int i = 0; i < 2; i++)
                panel.style.meter(x + 136 + i * 31, y + 10, 29, v().minutes - i * 60, 60, panel.style.accent);
        }).name("latte-company")
            .tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr("elapsed", v().minutes, v().minutes / 60)))
            .addTooltipLine(IKey.dynamic(this::invitation))
            .addTooltipLine(IKey.lang(KEY + "timeRule"))
            .addTooltipLine(IKey.lang(KEY + "bell"))
            .addTooltipLine(IKey.lang(KEY + "keep"))
            .addTooltipLine(IKey.dynamic(() -> tr("mood", v().mood)))
            .addTooltipLine(IKey.lang(KEY + "moodRule"));
        moment(c, 0, ATTENTION, PAW);
        moment(c, 1, SHARING, FISH);
        moment(c, 2, OUTING, COMPASS);
        ButtonWidget<?> book = tap(c, "album", 13, 49, 198, 34, ALWAYS, () -> {
            bookmark = Integer.MAX_VALUE;
            menu.nav.setPage(6);
        });
        book.background((ctx, x, y, w, h, t) -> {
            pixels(b -> cut(b, x, y, w, h, book.isHovering() ? panel.style.hover : panel.style.raised));
            BOOK.at(x + 5, y + 8, 18);
            boolean fresh = LatteClient.freshEntry(v().memories);
            if (fresh) {
                PAW.at(x + w - 41, y + 9, 15);
                pixels(b -> star(b, x + w - 42, y + 11, panel.style.accent));
            }
            text(
                v().memories == 0 ? tr("firstPage") : tr("count", v().memories),
                x + 28,
                y + 2,
                w - (fresh ? 76 : 52),
                15,
                book.isHovering() ? panel.style.positive : panel.style.ink);
            text(status(), x + 28, y + 17, w - (fresh ? 76 : 52), 14, panel.style.muted);
            RIGHT.at(x + w - 18, y + 10, 14);
        })
            .addTooltipLine(IKey.dynamic(() -> tr(LatteClient.freshEntry(v().memories) ? "album.ink" : "album.open")))
            .addTooltipLine(IKey.dynamic(this::invitation))
            .addTooltipLine(IKey.lang(KEY + "memoryRule"));
        panel.controls
            .button(
                c,
                "follow",
                13,
                90,
                96,
                HOUSE,
                () -> act(v().stay ? Action.FOLLOW : Action.STAY),
                NORMAL,
                () -> idle() && (v().stay || close()),
                () -> menu.send(v().stay ? Action.FOLLOW : Action.STAY))
            .addTooltipLine(IKey.lang(KEY + "hint.follow"));
        menu.action(c, 115, 90, 96, FEATHER, Action.RECALL, LatteHandbookPanel::idle);
    }

    private void moment(ParentWidget<?> c, int i, int mask, Glyph icon) {
        var card = surface(c, 13 + 67 * i, 25, 64, 18, (ctx, x, y, w, h, t) -> {
            boolean recorded = (v().care & mask) != 0;
            int color = recorded ? panel.style.positive : panel.style.muted;
            pixels(b -> cut(b, x, y, w, h, recorded ? panel.style.recorded : panel.style.well));
            icon.at(x + 1, y + 1);
            text(tr("activity." + i), x + 18, y, 34, h, color, Alignment.Center);
            if (i == 2 && !recorded && v().journey > 0)
                drawRect(x + 2, y + h - 2, Math.max(1, (w - 4) * v().journey / 256), 1, panel.style.accent);
            if (recorded) CHECK.at(x + w - 14, y + 2, 14);
            else pixels(b -> {
                cut(b, x + w - 10, y + 5, 7, 7, panel.style.border);
                cut(b, x + w - 9, y + 6, 5, 5, panel.style.well);
            });
        }).name("latte-moment-" + i)
            .tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr("now", moments(v().care))))
            .addTooltipLine(IKey.dynamic(this::invitation))
            .addTooltipLine(IKey.lang(KEY + "memoryRule"))
            .addTooltipLine(IKey.lang(KEY + (i == 0 ? "playRule" : i == 1 ? "hint.feed" : "journeyRule")));
        if (i == 2) card
            .addTooltipLine(IKey.dynamic(() -> tr("steps", (v().care & LatteGrowth.JOURNEY) != 0 ? 256 : v().journey)));
    }

    // Resolve a bookmark again after a MEMORY packet replaces the immutable album.
    private int entry(LatteAlbum album) {
        int i = 0;
        while (i + 1 < album.size() && album.number(i) < bookmark) i++;
        return i;
    }

    private String albumTitle() {
        LatteAlbum album = v().album;
        return album.size() == 0 ? tr("firstPage") : tr("album.page", entry(album) + 1, album.size());
    }

    private Form recordedForm() {
        View view = v();
        return view.album.size() == 0 ? view.form : view.album.form(entry(view.album));
    }

    private String recordedFocus() {
        View view = v();
        return tr("focus." + (view.album.size() == 0 ? view.focus : view.album.focus(entry(view.album))));
    }

    private String recordedMoments() {
        View view = v();
        int mask = view.album.size() == 0 ? view.care : view.album.events(entry(view.album));
        if (Integer.bitCount(mask) <= 3) return moments(mask);
        return moments(
            Integer.highestOneBit(mask & ATTENTION) | Integer.highestOneBit(mask & SHARING)
                | Integer.highestOneBit(mask & OUTING));
    }

    private String number() {
        LatteAlbum album = v().album;
        if (album.size() == 0) return tr("album.now");
        int i = entry(album);
        int last = album.number(i);
        if (panel.page == 6) LatteClient.readEntry(last);
        return album.count(i) == 1 ? tr("album.number", last) : tr("album.pair", last - 1, last);
    }

    private String note(int row) {
        LatteAlbum album = v().album;
        String line = album.size() == 0 ? "empty" : Integer.toString(album.line(entry(album)));
        return tr("album." + line + "." + row);
    }

    private int adjacent(boolean next) {
        LatteAlbum album = v().album;
        int index = entry(album) + (next ? 1 : -1);
        return index >= 0 && index < album.size() ? album.number(index) : -1;
    }

    ParentWidget<?> album() {
        ParentWidget<?> p = scene();
        hero(p, this::recordedForm, true);
        ParentWidget<?> c = menu.card(p);
        surface(c, 12, 8, 200, 24, (ctx, x, y, w, h, t) -> {
            panel.controls.heading(BOOK, albumTitle(), x, y + 2, 128);
            text(number(), x + 134, y, w - 134, h, panel.style.accent, Alignment.CenterRight);
        }).addTooltipLine(IKey.lang(KEY + "album.keep"))
            .addTooltipLine(IKey.lang(KEY + "album.merge"));
        surface(c, 13, 38, 198, 90, (ctx, x, y, w, h, t) -> {
            pixels(b -> {
                cut(b, x + 1, y + 2, w - 2, h, panel.style.shade);
                cut(b, x, y, w, h, 0xFFFFE4B1);
                cut(b, x + 1, y + 1, w - 2, h - 2, 0xFFFFF1D1);
                box(b, x + 14, y + 40, w - 28, 1, 0x42C28769);
                box(b, x + 14, y + 63, w - 28, 1, 0x42C28769);
                box(b, x + 11, y - 2, 24, 5, 0xD4D7786F);
                box(b, x + w - 35, y - 2, 24, 5, 0xD4D7786F);
            });
            text(name(recordedForm()), x + 14, y + 7, w - 28, 12, 0xFF8C4A43);
            large(note(0), x + 14, y + 21, w - 28, 0xFF402618);
            large(note(1), x + 14, y + 44, w - 28, 0xFF402618);
            PAW.at(x + w - 26, y + h - 22);
            text(recordedMoments(), x + 14, y + h - 22, w - 45, 16, 0xFF89533F);
        }).tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> {
                LatteAlbum album = v().album;
                return moments(album.size() == 0 ? v().care : album.events(entry(album)));
            }));
        surface(c, 14, 134, 196, 25, (ctx, x, y, w, h, t) -> {
            text(recordedFocus(), x, y, 102, h, panel.style.muted);
            int n = v().album.size(), at = entry(v().album);
            pixels(b -> {
                for (int i = 0; i < n; i++) {
                    int cx = x + w - 6 - (n - i - 1) * 11;
                    if (i == at) star(b, cx, y + 12, panel.style.accent);
                    else box(b, cx - 1, y + 11, 3, 3, panel.style.disabled);
                }
            });
            panel.style.rule(x, y + h, w);
        });
        panel.controls.button(
            c,
            "album-back",
            13,
            176,
            88,
            BACK,
            () -> tr("album.back"),
            NORMAL,
            ALWAYS,
            () -> menu.nav.setPage(0));
        turn(c, false);
        turn(c, true);
        return p;
    }

    private void turn(ParentWidget<?> c, boolean next) {
        String id = next ? "next" : "prev";
        panel.controls.button(
            c,
            "album-" + id,
            next ? 160 : 106,
            176,
            51,
            null,
            () -> tr("album." + id),
            NORMAL,
            () -> adjacent(next) > 0,
            () -> {
                int target = adjacent(next);
                if (target > 0) bookmark = target;
            });
    }
}

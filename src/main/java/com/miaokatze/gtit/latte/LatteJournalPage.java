// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
    private int section;
    private int leaf;

    private static LatteChannel.Story story() {
        return v().story == null ? LatteChannel.Story.EMPTY : v().story;
    }

    private LatteAlbum pages() {
        return section == 1 ? story().stars : v().album;
    }

    private int current() {
        LatteAlbum a = pages();
        return a.size() == 0 ? -1 : a.number(entry(a));
    }

    private boolean saved() {
        return story().stars.index(current()) >= 0;
    }

    private boolean canSave() {
        return section < 2 && current() > 0 && (saved() || story().stars.size() < LatteAlbum.KEEPSAKES);
    }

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
        if (story().wish > 0) return tr(story().accepted ? "wish.active" : "wish.ask");
        if (v().stay && !v().mounted && !v().canManage) return tr("paused");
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
        if (v().stay && !v().mounted && !close()) return tr("paused");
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
            section = story().wish == 0 ? 0 : 4;
            leaf = 0;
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
        LatteAlbum album = pages();
        return album.size() == 0 ? tr("firstPage") : tr("album.page", entry(album) + 1, album.size());
    }

    private Form recordedForm() {
        View view = v();
        return section >= 2 || pages().size() == 0 ? view.form : pages().form(entry(pages()));
    }

    private String recordedFocus() {
        View view = v();
        return tr("focus." + (pages().size() == 0 ? view.focus : pages().focus(entry(pages()))));
    }

    private String recordedMoments() {
        View view = v();
        int mask = pages().size() == 0 ? view.care : pages().events(entry(pages()));
        if (Integer.bitCount(mask) <= 3) return moments(mask);
        return moments(
            Integer.highestOneBit(mask & ATTENTION) | Integer.highestOneBit(mask & SHARING)
                | Integer.highestOneBit(mask & OUTING));
    }

    private String number() {
        LatteAlbum album = pages();
        if (album.size() == 0) return tr("album.now");
        int i = entry(album);
        int last = album.number(i);
        if (section == 0 && panel.page == 6) LatteClient.readEntry(last);
        return album.count(i) == 1 ? tr("album.number", last) : tr("album.pair", last - 1, last);
    }

    private String note(int row) {
        LatteAlbum album = pages();
        if (section == 1 && album.size() == 0) return tr("emptyStars." + row);
        String line = album.size() == 0 ? "empty" : Integer.toString(album.line(entry(album)));
        return tr("album." + line + "." + row);
    }

    private int adjacent(boolean next) {
        LatteAlbum album = pages();
        if (section >= 2) {
            int n = leaf + (next ? 1 : -1);
            return n < 0 || n >= (section == 2 ? 4 : section == 3 ? 7 : 4) ? -1 : n + 1;
        }
        int index = entry(album) + (next ? 1 : -1);
        return index >= 0 && index < album.size() ? album.number(index) : -1;
    }

    private String footer() {
        if (section < 2) return section == 1 ? tr("kept", story().stars.size()) : albumTitle();
        if (section == 2) return tr("milestones", Integer.bitCount(story().milestones));
        if (section == 3) return tr("tech.page", leaf + 1);
        return tr("hours", story().seconds / 3600, story().seconds / 60 % 60);
    }

    private String rightLabel() {
        if (section >= 2) return tr("chapter.0");
        return tr(saved() ? "forget" : story().stars.size() >= LatteAlbum.KEEPSAKES ? "full" : "keep");
    }

    private boolean rightEnabled() {
        return section >= 2 || canSave();
    }

    private void rightAction() {
        if (section >= 2) {
            section = 0;
            bookmark = Integer.MAX_VALUE;
            return;
        }
        if (canSave()) LatteChannel.ask(saved() ? Action.REMOVE_PAGE : Action.SAVE_PAGE, current());
    }

    private void details(int x, int y, int w) {
        LatteChannel.Story s = story();
        if (section == 2) {
            for (int i = 0; i < 5; i++) {
                int at = leaf * 5 + i;
                boolean seen = (s.milestones & (1 << at)) != 0;
                int row = y + i * 17;
                if (seen) pixels(b -> star(b, x + 5, row + 7, 0xFFBC652D));
                text(tr("entry." + at), x + 16, row, w - 16, 15, seen ? 0xFF71371A : 0xFF90765E);
            }
        } else if (section == 3) {
            text(tr("tier." + leaf), x, y, w, 16, 0xFF8C4A43);
            for (int i = 0; i < 3; i++) {
                int mask = i == 0 ? s.team : i == 1 ? s.solo : s.personal;
                boolean hit = (mask & (1 << leaf)) != 0;
                int row = y + 21 + i * 21;
                text(tr("tech." + i), x, row, w - 52, 16, 0xFF402618);
                text(
                    tr(i == 2 && leaf == 0 ? "na" : hit ? "seen" : "unknown"),
                    x + w - 52,
                    row,
                    52,
                    16,
                    hit ? 0xFF497032 : 0xFF87634A,
                    Alignment.CenterRight);
            }
        } else lifePage(x, y, w, s);
    }

    private LatteAlbum counted;
    private int[] habits;

    private void lifePage(int x, int y, int w, LatteChannel.Story s) {
        if (leaf == 0) {
            text(tr("wish.title", s.done), x, y, w, 16, 0xFF8C4A43);
            text(tr("wish." + s.wish), x, y + 22, w, 16, 0xFF402618);
            text(tr(s.wish == 0 ? "wish.wait" : s.accepted ? "wish.active" : "wish.ask"), x, y + 43, w, 16, 0xFF89533F);
            text(tr("wish.free"), x, y + 64, w, 16, 0xFF89533F);
        } else if (leaf == 1) {
            for (int i = 0; i < s.tastes.length; i++) {
                String group = i < 2 ? "snack" : i == 2 ? "toy" : i == 3 ? "drink" : "habit";
                String value = s.tastes[i] < 0 ? tr("hidden") : tr("taste." + group + "." + s.tastes[i]);
                text(tr("taste.slot." + i), x, y + i * 17, 65, 15, 0xFF8C4A43);
                text(value, x + 65, y + i * 17, w - 65, 15, 0xFF402618);
            }
        } else if (leaf == 3) {
            int hours = LatteLife.anniversary(s.seconds / 3600);
            text(tr("anniversary"), x, y, w, 16, 0xFF8C4A43);
            text(hours == 0 ? tr("hourWait") : tr("hourBadge", hours), x, y + 20, w, 16, 0xFF402618);
            text(tr("count", v().memories), x, y + 41, w, 16, 0xFF89533F);
            text(tr("hourRule"), x, y + 62, w, 16, 0xFF89533F);
        } else {
            if (counted != v().album) {
                counted = v().album;
                habits = counted.habits();
            }
            text(tr("relation." + LatteLife.relation(v().bond)) + "  " + v().bond + " / 200", x, y, w, 15, 0xFF8C4A43);
            text(
                tr("feeling." + (9 + LatteLife.mood(v().mood))) + "  " + v().mood + " / 100",
                x,
                y + 16,
                w,
                15,
                0xFF402618);
            text(tr("usual"), x, y + 34, w, 15, 0xFF8C4A43);
            for (int i = 0; i < 2; i++) text(
                habits[i] < 0 ? tr("hidden") : tr("taste.habit." + habits[i]),
                x,
                y + 50 + i * 16,
                w,
                15,
                0xFF402618);
        }
    }

    private boolean wishing() {
        return section == 4 && leaf == 0 && story().wish > 0;
    }

    private void choice(ParentWidget<?> c, int i, Action action) {
        ButtonWidget<?> b = tap(
            c,
            "wish-" + i,
            13 + i * 67,
            143,
            63,
            21,
            () -> wishing() && (i != 0 || !story().accepted),
            () -> LatteChannel.ask(action, story().due));
        b.background((ctx, x, y, w, h, t) -> {
            if (!wishing()) return;
            boolean active = i != 0 || !story().accepted;
            int color = panel.style.button(x, y, w, h, i == 0 ? PRIMARY : NORMAL, active, b.isHovering());
            text(tr(active ? "choice." + i : "choice.accepted"), x + 3, y, w - 6, h, color, Alignment.Center);
        });
        b.setEnabledIf(widget -> wishing());
    }

    ParentWidget<?> album() {
        ParentWidget<?> p = scene();
        hero(p, this::recordedForm, true);
        ParentWidget<?> c = menu.card(p);
        for (int i = 0; i < 5; i++) {
            int tab = i;
            ButtonWidget<?> b = tap(c, "chapter-" + i, 13 + 40 * i, 8, 38, 21, ALWAYS, () -> {
                section = tab;
                leaf = 0;
                bookmark = Integer.MAX_VALUE;
            });
            b.background((ctx, x, y, w, h, t) -> {
                int color = panel.style.button(x, y, w, h, section == tab ? PRIMARY : NORMAL, true, b.isHovering());
                text(tr("chapter." + tab), x + 2, y, w - 4, h - 1, color, Alignment.Center);
            })
                .addTooltipLine(IKey.lang(KEY + "chapter.tip." + i));
        }
        surface(c, 13, 37, 198, 96, (ctx, x, y, w, h, t) -> {
            pixels(b -> {
                cut(b, x + 1, y + 2, w - 2, h, panel.style.shade);
                cut(b, x, y, w, h, 0xFFFFE4B1);
                cut(b, x + 1, y + 1, w - 2, h - 2, 0xFFFFF1D1);
                box(b, x + 11, y - 2, 24, 5, 0xD4D7786F);
                box(b, x + w - 35, y - 2, 24, 5, 0xD4D7786F);
            });
            if (section >= 2) {
                details(x + 11, y + 6, w - 22);
                return;
            }
            text(name(recordedForm()), x + 12, y + 7, 93, 12, 0xFF8C4A43);
            text(number(), x + 106, y + 7, w - 118, 12, 0xFF8C4A43, Alignment.CenterRight);
            large(note(0), x + 12, y + 24, w - 24, 0xFF402618);
            large(note(1), x + 12, y + 47, w - 24, 0xFF402618);
            pixels(b -> box(b, x + 12, y + 68, w - 24, 1, 0x42C28769));
            PAW.at(x + w - 27, y + 73);
            text(recordedMoments(), x + 12, y + 72, w - 44, 16, 0xFF89533F);
        }).tooltipAutoUpdate(true)
            .addTooltipLine(
                IKey.dynamic(
                    () -> section >= 2 ? tr("chapter.tip." + section)
                        : recordedFocus() + "  " + moments(current() < 0 ? v().care : pages().events(entry(pages())))));
        choice(c, 0, Action.ACCEPT);
        choice(c, 1, Action.LATER);
        choice(c, 2, Action.SKIP);
        surface(c, 14, 143, 118, 21, (ctx, x, y, w, h, t) -> text(footer(), x, y, w, h, panel.style.muted))
            .addTooltipLine(IKey.lang(KEY + "album.keep"))
            .addTooltipLine(IKey.lang(KEY + "album.merge"))
            .setEnabledIf(widget -> !wishing());
        panel.controls
            .button(c, "keep", 134, 143, 77, null, this::rightLabel, PRIMARY, this::rightEnabled, this::rightAction)
            .setEnabledIf(widget -> !wishing());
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
                if (target > 0) {
                    if (section >= 2) leaf = target - 1;
                    else bookmark = target;
                }
            });
    }
}

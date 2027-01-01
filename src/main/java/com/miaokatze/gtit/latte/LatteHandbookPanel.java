// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.cleanroommc.modularui.drawable.GuiDraw.drawVerticalGradientRect;
import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.gtit.latte.LatteGrowth.MAX;
import static com.miaokatze.miaoui.core.PixelFrame.*;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.client.latte.LattePortrait;
import com.miaokatze.gtit.latte.LatteCanvas.Glyph;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoSwitch;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A client view over the owner's current session. Only the server can spend a stack or promote a form. */
@SideOnly(Side.CLIENT)
final class LatteHandbookPanel {

    private static final int[] ORDER = { 0, LatteCanvas.INVENTORY, 1, 2, 3, LatteMountPage.PAGE, 4 };
    private static final Glyph[] SYMBOLS = { PAW, PACK, LEAF, SHIRT, COMPASS, PIN, COG };
    static final BooleanSupplier ALWAYS = () -> true;
    static final String KEY = "gtit.latte.book.";
    final EntityPlayer player;
    final LattePack pack;
    private final LatteMealTray meals;
    final LatteCanvas panel = new LatteCanvas(this::back);
    final PagedWidget.Controller nav = new PagedWidget.Controller();
    private final LatteJournalPage journal;
    private final LatteFormPages forms;
    private boolean askedForArena;

    static ModularPanel create(EntityPlayer player, LattePack pack, PanelSyncManager sync) {
        return new LatteHandbookPanel(player, pack, sync).build();
    }

    private LatteHandbookPanel(EntityPlayer player, LattePack pack, PanelSyncManager sync) {
        this.player = player;
        this.pack = pack;
        meals = new LatteMealTray(player, pack, sync, panel);
        journal = new LatteJournalPage(this);
        forms = new LatteFormPages(this);
    }

    private ModularPanel build() {
        PagedWidget<?> pages = new PagedWidget<>().name("latte-pages")
            .pos(0, 0)
            .size(WIDTH, HEIGHT)
            .controller(nav)
            .onPageChange(index -> {
                panel.page = index;
                askedForArena = false;
                LatteClient.clearBookReply();
                meals.hide();
                forms.showPage(index);
            });
        pages.addPage(home())
            .addPage(forms.growth())
            .addPage(forms.appearance())
            .addPage(journey())
            .addPage(preferences())
            .addPage(new LatteGearPage(this).inventory())
            .addPage(journal.album())
            .addPage(new LatteCursorPage(this).page())
            .addPage(new LatteMountPage(this).page());
        panel.body.child(pages);
        for (int i = 0; i < ORDER.length; i++) {
            int index = ORDER[i];
            tab(panel, i, index, SYMBOLS[i], "tab." + index, this::freeHand, () -> nav.setPage(index));
        }
        exit(panel, this::freeHand);
        return panel;
    }

    static void exit(LatteCanvas panel, BooleanSupplier freeHand) {
        ButtonWidget<?> exit = tap(panel.bar, "exit", 449, 3, 22, 21, freeHand, panel::closeIfOpen);
        exit.background((ctx, x, y, w, h, t) -> pixels(b -> {
            if (exit.isHovering()) cut(b, x, y, w, h, panel.style.light ? 0xFFF4B5A4 : 0xFF994158);
            for (int i = 0; i < 8; i++) {
                box(b, x + 6 + i, y + 6 + i, 2, 2, panel.style.ink);
                box(b, x + 13 - i, y + 6 + i, 2, 2, panel.style.ink);
            }
        }))
            .addTooltipLine(
                IKey.dynamic(
                    () -> freeHand.getAsBoolean() ? tr("exit") : StatCollector.translateToLocal("gtit.latte.cursor")));
    }

    private boolean back() {
        if (!freeHand()) return true;
        if (meals.open()) {
            meals.hide();
            return true;
        }
        if (forms.cancelPreview()) return true;
        if (panel.page == LatteCursorPage.PAGE) nav.setPage(4);
        else if (panel.page == 6) nav.setPage(0);
        else return false;
        return true;
    }

    static void tab(LatteCanvas panel, int order, int index, Glyph icon, String label, BooleanSupplier freeHand,
        Runnable select) {
        ButtonWidget<?> tab = new ButtonWidget<>().name("latte-tab-" + index)
            .pos(13 + order * 62, 0)
            .size(60, TOP)
            .disableHoverBackground();
        tab.background((ctx, x, y, w, h, t) -> {
            boolean selected = index == panel.page || index == 0 && panel.page == 6
                || index == 4 && panel.page == LatteCursorPage.PAGE;
            boolean hot = tab.isHovering() && freeHand.getAsBoolean();
            if (selected || hot) {
                drawVerticalGradientRect(
                    x,
                    y,
                    w,
                    h - 1,
                    panel.style.panel & 0xFFFFFF,
                    selected ? panel.style.selected : panel.style.hover);
                pixels(b -> {
                    box(
                        b,
                        x + 3,
                        y + h - 2 * LINE,
                        w - 6,
                        2 * LINE,
                        selected ? panel.style.accent : panel.style.positive);
                    if (selected) star(b, x + w / 2, y + h - 2, panel.style.accent);
                });
            }
            icon.at(x + 4, y + 5);
            text(
                tr(label),
                x + 21,
                y + 1,
                w - 23,
                h - 3,
                selected ? panel.style.accent : hot ? panel.style.positive : panel.style.muted,
                Alignment.Center);
        })
            .onMousePressed(mouse -> {
                if (mouse != 0) return false;
                if (freeHand.getAsBoolean()) select.run();
                return true;
            })
            .tooltipAutoUpdate(true)
            .tooltipBuilder(t -> { if (!freeHand.getAsBoolean()) t.addLine(IKey.lang("gtit.latte.cursor")); });
        panel.bar.child(tab);
    }

    static View v() {
        return LatteChannel.current();
    }

    static String tr(String key, Object... args) {
        return args.length == 0 ? StatCollector.translateToLocal(KEY + key)
            : StatCollector.translateToLocalFormatted(KEY + key, args);
    }

    static String act(Action action) {
        return StatCollector.translateToLocal(
            "gtit.latte.act." + action.name()
                .toLowerCase(Locale.ROOT));
    }

    static String name(Form form) {
        return StatCollector.translateToLocal(form.key());
    }

    static boolean idle() {
        return !v().trial.busy();
    }

    static boolean mastered() {
        return v().unlocked(Form.SOLDIER);
    }

    static boolean close() {
        return idle() && v().canManage;
    }

    boolean freeHand() {
        return player.inventory.getItemStack() == null;
    }

    boolean has(Kind kind) {
        return LatteSupply.find(player, kind) >= 0;
    }

    void send(Action action) {
        LatteChannel.ask(action);
    }

    private static String timer(int ticks, String ready) {
        int seconds = LattePortrait.seconds(ticks);
        return seconds > 0 ? tr("seconds", seconds) : ready;
    }

    static ParentWidget<?> scene() {
        return new ParentWidget<>().pos(0, 0)
            .size(WIDTH, HEIGHT);
    }

    ParentWidget<?> card(ParentWidget<?> p) {
        return card(panel, p);
    }

    static ParentWidget<?> card(LatteCanvas panel, ParentWidget<?> p) {
        return surface(p, 235, 43, 224, 212, (ctx, x, y, w, h, t) -> panel.style.sheet(x, y, w, h));
    }

    static LattePortrait hero(ParentWidget<?> p, Supplier<Form> form, boolean preview) {
        int x = 123, top = 40, width = 168, height = 201;
        LattePortrait portrait = new LattePortrait(form);
        if (preview) portrait.preview();
        p.child(
            portrait.pos(x - width / 2, top)
                .size(width, height)
                .background((ctx, l, y, w, h, t) -> shadow(l + w / 2, y + Math.round(h * .963F))));
        return portrait;
    }

    private static void tip(ParentWidget<?> w, String key) {
        w.addTooltipLine(IKey.lang(KEY + key));
    }

    ButtonWidget<?> action(ParentWidget<?> p, int x, int y, int w, Glyph icon, Action a, BooleanSupplier enabled) {
        return panel.controls.button(p, a.name(), x, y, w, icon, () -> act(a), NORMAL, enabled, () -> send(a))
            .addTooltipLine(
                IKey.lang(
                    KEY + "hint."
                        + a.name()
                            .toLowerCase(Locale.ROOT)));
    }

    private boolean canTalk() {
        return !v().busy && freeHand()
            && LattePortrait.seconds(v().replyDelay) == 0
            && LatteConversation.free(v().pose);
    }

    void talk() {
        if (canTalk() && LatteHandbook.showingCompanion()) send(Action.TALK);
    }

    void pet() {
        if (close() && freeHand() && LatteHandbook.showingCompanion()) send(Action.PET);
    }

    private ParentWidget<?> home() {
        ParentWidget<?> p = scene();
        LattePortrait portrait = hero(p, () -> v().appearance, false).onTap(this::talk, this::pet, false)
            .name("latte-talk");
        p.overlay((ctx, x, y, w, h, t) -> LatteClient.drawBookReply(x + 123, y + 31 + portrait.captionDrop()));
        panel.controls
            .button(
                p,
                "chat",
                23,
                239,
                64,
                CHAT,
                () -> LatteClient.bookReplyVisible() && LattePortrait.seconds(v().replyDelay) > 0 ? tr("listen")
                    : act(Action.TALK),
                PRIMARY,
                this::canTalk,
                this::talk)
            .addTooltipLine(IKey.lang(KEY + "hint.talk"));
        panel.controls
            .button(
                p,
                "PET",
                91,
                239,
                64,
                PAW,
                () -> act(Action.PET),
                NORMAL,
                LatteHandbookPanel::close,
                () -> send(Action.PET))
            .addTooltipLine(IKey.lang(KEY + "hint.pet"));
        panel.controls
            .button(
                p,
                "feed",
                159,
                239,
                64,
                BOWL,
                () -> meals.open() ? tr("putAway") : tr("snack"),
                NORMAL,
                () -> meals.open() || close() && freeHand(),
                meals::toggleOpen)
            .addTooltipLine(IKey.dynamic(() -> tr(close() ? "hint.feed" : "remote")));
        ParentWidget<?> c = card(p);
        surface(
            c,
            13,
            7,
            74,
            26,
            (ctx, x, y, w, h, t) -> large(tr("style." + v().form.ordinal()), x + 2, y + 4, w - 2, panel.style.ink));
        surface(c, 89, 7, 52, 26, (ctx, x, y, w, h, t) -> {
            int points = v().hunger;
            BOWL.at(x, y + 4, 17);
            int color = points <= LatteHunger.AUTO ? panel.style.negative : panel.style.ink;
            text(points + "/" + LatteHunger.FULL, x + 19, y + 1, w - 20, 17, color, Alignment.Center);
            panel.style.meter(x + 19, y + 18, w - 20, points, LatteHunger.FULL, panel.style.accent);
        }).name("latte-hunger")
            .tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr("hunger", v().hunger, LatteHunger.FULL)))
            .addTooltipLine(IKey.dynamic(() -> tr("reserve", v().reserve, LatteHunger.MAX_RESERVE)))
            .addTooltipLine(IKey.dynamic(() -> tr("autoMeal", LatteHunger.AUTO)))
            .addTooltipLine(IKey.lang(KEY + "ownMeal"))
            .addTooltipLine(IKey.lang(KEY + "sharing"));
        surface(c, 145, 7, 66, 26, (ctx, x, y, w, h, t) -> {
            int col = v().stay ? panel.style.accent : panel.style.positive;
            pixels(b -> cut(b, x, y + 4, w, 17, panel.style.well));
            (v().stay ? HOUSE : BOOT).at(x + 3, y + 5, 15);
            text(
                tr(v().returning ? "visiting" : !v().stay ? "withYou" : v().loading ? "atHome" : "temporary"),
                x + 19,
                y + 4,
                w - 21,
                17,
                col,
                Alignment.Center);
        }).tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr(v().loading ? "loaded" : "unloaded")));
        ParentWidget<?> love = gauge(c, 36, false);
        love.addTooltipLine(IKey.dynamic(() -> tr("relation." + LatteLife.relation(v().bond))));
        love.addTooltipLine(IKey.dynamic(() -> tr("mood", v().mood)));
        tip(love, "moodRule");
        tip(love, "bondLimit");
        tip(love, "hint.bond");
        tip(love, "neglect");
        tip(love, "grace");
        tip(gauge(c, 60, true), "hint.xp");
        ParentWidget<?> day = new ParentWidget<>().pos(0, 87)
            .size(224, 112)
            .setEnabledIf(w -> !meals.open());
        c.child(day);
        journal.memories(day);
        meals.attach(c);
        return p;
    }

    private ParentWidget<?> gauge(ParentWidget<?> c, int top, boolean xp) {
        return surface(c, 13, top, 198, 23, (ctx, x, y, w, h, t) -> {
            boolean highest = xp && mastered();
            int points = xp ? (highest ? MAX : v().experience) : v().bond;
            int color = xp ? panel.style.positive : panel.style.negative;
            (xp ? LEAF : HEART).at(x, y + 2, 16);
            text(tr(xp ? "growth" : "affection"), x + 21, y, xp ? 84 : 46, 13, panel.style.ink);
            if (!xp) {
                String mood = v().feeling > 0 ? "feeling." + v().feeling : "feeling." + (9 + LatteLife.mood(v().mood));
                text(tr(mood), x + 72, y, 56, 13, panel.style.positive, Alignment.Center);
            }
            String value = highest ? tr("done") : points + " / " + (points > MAX ? LatteGrowth.MAX_BOND : MAX);
            text(value, x + 130, y, w - 130, 13, color, Alignment.CenterRight);
            panel.style.meter(x + 21, y + 15, w - 21, Math.min(points, MAX), MAX, color);
            if (points > MAX) {
                int width = (w - 23) * (points - MAX) / (LatteGrowth.MAX_BOND - MAX);
                drawRect(x + 22, y + 16, Math.max(1, width), 3, panel.style.accent);
            }
        }).tooltipAutoUpdate(true)
            .addTooltipLine(IKey.dynamic(() -> tr(xp ? mastered() ? "hint.done" : "newStage" : "loyalAt")));
    }

    private ParentWidget<?> journey() {
        ParentWidget<?> p = scene();
        hero(p, () -> v().appearance, false);
        ParentWidget<?> c = surface(p, 235, 82, 224, 134, (ctx, x, y, w, h, t) -> panel.style.sheet(x, y, w, h));
        surface(c, 13, 15, 198, 46, (ctx, x, y, w, h, t) -> {
            pixels(b -> cut(b, x, y, 80, 46, panel.style.border));
            LatteCanvas.court(x + 2, y + 2);
            panel.controls.heading(COMPASS, tr("arena"), x + 88, y + 13, 110);
        });
        panel.controls.button(
            c,
            "clue",
            13,
            74,
            198,
            COMPASS,
            () -> act(Action.CLUE),
            NORMAL,
            this::freeHand,
            () -> askedForArena = true);
        surface(c, 13, 101, 198, 20, (ctx, x, y, w, h, t) -> {
            if (askedForArena) text(
                StatCollector.translateToLocal("gtit.latte.offline"),
                x,
                y,
                w,
                h,
                panel.style.muted,
                Alignment.Center);
        });
        return p;
    }

    private ParentWidget<?> preferences() {
        ParentWidget<?> p = scene();
        LattePortrait portrait = hero(p, () -> v().appearance, false).onTap(this::talk, this::pet, false)
            .name("latte-settings-talk");
        p.overlay((ctx, x, y, w, h, t) -> LatteClient.drawBookReply(x + 123, y + 31 + portrait.captionDrop()));
        ParentWidget<?> c = card(p);
        surface(c, 13, 6, 198, 21, (ctx, x, y, w, h, t) -> {
            panel.controls.heading(COG, tr("settings"), x, y, 109);
            text(
                tr("shortcut", LatteClient.binding()),
                x + 109,
                y,
                w - 109,
                h,
                panel.style.muted,
                Alignment.CenterRight);
        }).addTooltipLine(IKey.lang(KEY + "hint.shortcut"));
        panel.controls
            .button(
                c,
                "mount-settings",
                13,
                28,
                198,
                PIN,
                () -> tr("mount.settings"),
                NORMAL,
                this::freeHand,
                () -> nav.setPage(LatteMountPage.PAGE))
            .addTooltipLine(IKey.lang(KEY + "hint.mount"));
        panel.controls.toggle(
            c,
            "voice",
            12,
            50,
            200,
            MUSIC,
            () -> act(Action.VOICE),
            () -> v().voice != 2,
            KEY + "hint.voice",
            () -> send(Action.VOICE));
        panel.controls.toggle(
            c,
            "camera",
            12,
            73,
            200,
            CAMERA,
            () -> tr("cinema"),
            () -> v().camera,
            KEY + "hint.camera",
            () -> send(Action.CAMERA));
        panel.controls
            .button(
                c,
                "cursor",
                13,
                98,
                198,
                PAW,
                () -> LatteCursorPage.label("title"),
                NORMAL,
                this::freeHand,
                () -> nav.setPage(LatteCursorPage.PAGE))
            .addTooltipLine(IKey.lang("gtit.latte.cursor.hint.title"));
        ParentWidget<?> ward = surface(c, 13, 123, 198, 23, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x, y, w);
            TOTEM.at(x + 2, y + 4);
            text(tr("ward"), x + 23, y, 68, h, panel.style.ink);
            int seconds = LattePortrait.seconds(v().rescue);
            text(
                tr("ward." + v().protection(seconds), seconds),
                x + 94,
                y,
                71,
                h,
                panel.style.muted,
                Alignment.CenterRight);
        });
        MiaoSwitch toggle = new MiaoSwitch(panel.skin, () -> !v().wardDisabled, ignored -> send(Action.WARD))
            .name("latte-ward")
            .pos(169, 5)
            .size(26, 13);
        ward.child(toggle);
        for (var widget : new com.cleanroommc.modularui.widget.Widget<?>[] { ward, toggle }) {
            widget.tooltipAutoUpdate(true)
                .addTooltipLine(
                    IKey.dynamic(() -> tr("hint.ward." + v().protection(LattePortrait.seconds(v().rescue)))))
                .addTooltipLine(IKey.dynamic(() -> tr("ward.time", timer(v().rescue, tr("ready")))))
                .addTooltipLine(IKey.lang(KEY + "hint.ward"));
        }
        action(c, 13, 149, 96, PAW, Action.WAVE, LatteHandbookPanel::close);
        action(c, 115, 149, 96, BOW, Action.BOW, LatteHandbookPanel::close);
        action(c, 13, 176, 96, FEATHER, Action.STRETCH, LatteHandbookPanel::close);
        action(c, 115, 176, 96, STAR, Action.POSE, LatteHandbookPanel::close);
        return p;
    }
}

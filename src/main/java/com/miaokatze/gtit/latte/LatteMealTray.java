// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.miaoui.core.PixelFrame.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.client.latte.LattePortrait;
import com.miaokatze.gtit.latte.LatteCoffee.Result;
import com.miaokatze.gtit.latte.LatteMeal.Dish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Recipe choices, never copies of live inventory slots. Recount on opening or changing shelves. */
@SideOnly(Side.CLIENT)
final class LatteMealTray {

    private static final String KEY = "gtit.latte.book.";
    private static final int PAGE_SIZE = 4;
    private static final LatteCafe.Kind[] SNACKS = Arrays.stream(LatteCafe.Kind.values())
        .filter(kind -> kind.nutrition() > 0)
        .toArray(LatteCafe.Kind[]::new);
    private static final LatteCoffee[] CUPS = LatteCoffee.values();
    private static final Glyph[] TABS = { BOWL, DESSERT, COFFEE };
    private final LatteCanvas panel;
    private final EntityPlayer player;
    private final LattePack pack;
    private final PanelSyncManager sync;
    private List<Dish> dishes = new ArrayList<>();
    private final ButtonWidget<?>[] food = new ButtonWidget<?>[PAGE_SIZE];
    private final ButtonWidget<?>[] sweets = new ButtonWidget<?>[SNACKS.length];
    private final Dish[] snacks = new Dish[SNACKS.length];
    private final ItemStack[] icons = new ItemStack[SNACKS.length];
    private final ButtonWidget<?>[] brews = new ButtonWidget<?>[CUPS.length];
    private final Result[] quotes = new Result[CUPS.length];
    private boolean beans;
    private int shelf;
    private boolean open;
    private int page;

    LatteMealTray(EntityPlayer player, LattePack pack, PanelSyncManager sync, LatteCanvas panel) {
        this.panel = panel;
        this.player = player;
        this.pack = pack;
        this.sync = sync;
    }

    private static String label(String key, Object... args) {
        return args.length == 0 ? StatCollector.translateToLocal(KEY + key)
            : StatCollector.translateToLocalFormatted(KEY + key, args);
    }

    void toggleOpen() {
        open = !open;
        if (open) {
            page = 0;
            select(0);
        }
    }

    private void select(int index) {
        shelf = index;
        if (shelf == 2) {
            beans = LatteCoffee.usesBeans(player);
            for (LatteCoffee cup : CUPS) quotes[cup.ordinal()] = cup.preview(player, pack);
            return;
        }
        dishes = LatteMeal.choices(player, shelf == 1);
        page = Math.min(page, pages() - 1);
        if (shelf == 1) {
            Arrays.fill(snacks, null);
            for (Dish dish : dishes) {
                for (int i = 0; i < SNACKS.length; i++) {
                    if (LatteCafe.kind(dish.icon) == SNACKS[i]) snacks[i] = dish;
                }
            }
        }
    }

    private int pages() {
        return Math.max(1, (dishes.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private Dish dish(int index) {
        int position = page * PAGE_SIZE + index;
        return position < dishes.size() ? dishes.get(position) : null;
    }

    boolean open() {
        return open;
    }

    void hide() {
        open = false;
    }

    private boolean nearby() {
        return open && LatteChannel.current().canManage && player.inventory.getItemStack() == null;
    }

    private int waitSeconds() {
        return LattePortrait.seconds(LatteChannel.current().meal);
    }

    private static int room() {
        LatteChannel.View view = LatteChannel.current();
        return LatteHunger.room(view.hunger, view.reserve);
    }

    private static String reserve() {
        return label("reserve", LatteChannel.current().reserve, LatteHunger.MAX_RESERVE);
    }

    private String detail() {
        if (!nearby()) return label("remote");
        if (shelf == 2) {
            for (int i = 0; i < CUPS.length; i++) {
                if (!brews[i].isHovering()) continue;
                return quotes[i] == Result.READY ? label("brewNow", label("cup." + i)) : reason(i);
            }
            return quotes[0] == Result.READY ? label("brewHint") : reason(0);
        }
        if (room() == 0) return label("sated", reserve());
        if (shelf == 0) {
            for (int i = 0; i < PAGE_SIZE; i++) {
                if (food[i].isHovering() && dish(i) != null) return nutrition(dish(i).points);
            }
            if (waitSeconds() != 0) return label("nextBite", waitSeconds());
            if (pages() > 1) return reserve() + "  ·  " + label("mealPage", page + 1, pages());
            return dishes.isEmpty() ? label("noMeal") : label("chooseMeal", reserve());
        }
        for (int i = 0; i < sweets.length; i++) {
            if (sweets[i].isHovering())
                return snacks[i] != null ? nutrition(snacks[i].points) : label("outOf", icons[i].getDisplayName());
        }
        if (waitSeconds() != 0) return label("nextBite", waitSeconds());
        return dishes.isEmpty() ? label("noSnacks") : label("chooseMeal", reserve());
    }

    private static String nutrition(int points) {
        return label("nutrition", reserve(), Math.min(points, room()));
    }

    private String reason(int i) {
        return label(
            "coffee." + quotes[i].name()
                .toLowerCase(Locale.ROOT));
    }

    void attach(ParentWidget<?> card) {
        ParentWidget<?> tray = surface(card, 13, 87, 198, 112, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x, y, w);
            int inset = shelf == 0 && pages() > 1 ? 25 : 0;
            text(detail(), x + inset, y + 88, w - inset * 2, 19, panel.style.ink, Alignment.Center);
        });
        // setEnabledIf also uses the update listener. Recounting must preserve the visibility and hit-test gate.
        tray.setEnabledIf(w -> open)
            .onUpdateListener(
                w -> {
                    if (open && player.openContainer instanceof LatteContainer book && book.consumeTrayChange())
                        select(shelf);
                },
                true);
        for (int i = 0; i < TABS.length; i++) {
            tab(tray, i);
            int index = i;
            ParentWidget<?> list = new ParentWidget<>().pos(0, 34)
                .size(198, 49)
                .setEnabledIf(w -> shelf == index);
            tray.child(list);
            if (i == 2) {
                for (LatteCoffee cup : CUPS) drink(list, cup);
            } else if (i == 1) {
                int pitch = 198 / SNACKS.length;
                for (int j = 0; j < SNACKS.length; j++) snack(list, j, 1 + j * pitch, pitch - 2);
            } else {
                homeCooking(list);
                turn(tray, -1);
                turn(tray, 1);
            }
        }
    }

    private void turn(ParentWidget<?> tray, int direction) {
        boolean next = direction > 0;
        ButtonWidget<?> b = tap(
            tray,
            next ? "more-food" : "prev-food",
            next ? 175 : 0,
            86,
            23,
            22,
            () -> shelf == 0 && pages() > 1,
            () -> page = Math.floorMod(page + direction, pages()));
        b.setEnabledIf(w -> shelf == 0 && pages() > 1)
            .background((ctx, x, y, w, h, t) -> {
                pixels(r -> cut(r, x, y, w, h, b.isHovering() ? panel.style.hover : panel.style.raised));
                (next ? RIGHT : LEFT).at(x + 4, y + 3, 15);
            });
    }

    private void homeCooking(ParentWidget<?> list) {
        surface(list, 0, 1, 198, 46, (ctx, x, y, w, h, t) -> {
            pixels(r -> cut(r, x, y, w, h, panel.style.well));
            BOWL.at(x + 17, y + 12, 22);
            text(label("emptyPlate"), x + 46, y, w - 57, h, panel.style.muted, Alignment.Center);
        }).setEnabledIf(w -> dishes.isEmpty());
        for (int i = 0; i < PAGE_SIZE; i++) {
            int index = i;
            ButtonWidget<?> b = tap(
                list,
                "dish-" + i,
                (i & 1) * 101,
                (i / 2) * 26,
                97,
                22,
                () -> canServe(0, dish(index)),
                () -> serve(dish(index)));
            food[i] = b;
            b.setEnabledIf(w -> dish(index) != null)
                .transform((w, matrix) -> {
                    int count = dishes.size() - page * PAGE_SIZE;
                    matrix.translate(count == 1 ? 50 : 0, count <= 2 ? 13 : 0);
                })
                .background((ctx, x, y, w, h, t) -> {
                    Dish choice = dish(index);
                    if (choice == null) return;
                    boolean active = canServe(0, choice);
                    boolean hot = active && b.isHovering();
                    pixels(r -> cut(r, x, y, w, h, hot ? panel.style.selected : panel.style.raised));
                    GuiDraw.drawItem(choice.icon, x + 3, y + 3, 16, 16, 0);
                    text(
                        choice.icon.getDisplayName(),
                        x + 22,
                        y,
                        w - 45,
                        h,
                        active ? panel.style.ink : panel.style.muted);
                    text(
                        Integer.toString(choice.count),
                        x + w - 22,
                        y,
                        18,
                        h,
                        active ? panel.style.positive : panel.style.muted,
                        Alignment.CenterRight);
                })
                .addTooltipLine(IKey.dynamic(() -> {
                    Dish d = dish(index);
                    return d == null ? "" : label("portion", d.icon.getDisplayName(), d.points);
                }));
        }
    }

    private boolean canServe(int index, Dish dish) {
        return nearby() && shelf == index && dish != null && room() > 0 && waitSeconds() == 0;
    }

    private void serve(Dish dish) {
        if (dish != null) {
            hide();
            dish.serving.choose(sync);
        }
    }

    private void tab(ParentWidget<?> parent, int i) {
        ButtonWidget<?> b = tap(parent, "tray-" + i, i * 66, 4, 66, 24, this::open, () -> select(i));
        b.background((ctx, x, y, w, h, t) -> {
            boolean selected = shelf == i;
            pixels(r -> {
                if (selected || b.isHovering())
                    cut(r, x + 1, y + 1, w - 2, h - 2, selected ? panel.style.selected : panel.style.hover);
                box(r, x + 3, y + h - LINE, w - 6, LINE, selected ? panel.style.accent : panel.style.line);
            });
            TABS[i].at(x + 5, y + 4);
            text(
                label("tray." + i),
                x + 23,
                y,
                w - 26,
                h,
                selected ? panel.style.accent : panel.style.ink,
                Alignment.Center);
        })
            .addTooltipLine(IKey.lang(KEY + "tray.tip." + i));
    }

    private void snack(ParentWidget<?> list, int i, int left, int width) {
        ItemStack icon = new ItemStack(LatteCafe.item(SNACKS[i]));
        icons[i] = icon;
        ButtonWidget<?> b = tap(
            list,
            "meal-" + (7 + i),
            left,
            0,
            width,
            46,
            () -> canServe(1, snacks[i]),
            () -> serve(snacks[i]));
        sweets[i] = b;
        b.background((ctx, x, y, w, h, t) -> {
            int count = snacks[i] == null ? 0 : snacks[i].count;
            tile(x, y, w, h, b.isHovering(), canServe(1, snacks[i]), icon, count == 0 ? "–" : Integer.toString(count));
        })
            .addTooltipLine(IKey.dynamic(() -> label("portion", icon.getDisplayName(), SNACKS[i].nutrition())));
    }

    private void drink(ParentWidget<?> list, LatteCoffee cup) {
        int i = cup.ordinal();
        ItemStack icon = cup.icon();
        quotes[i] = Result.BREWER;
        ButtonWidget<?> b = tap(
            list,
            "coffee-" + i,
            2 + 49 * i,
            0,
            46,
            46,
            () -> nearby() && shelf == 2 && quotes[i] == Result.READY,
            () -> {
                hide();
                cup.choose(sync);
            });
        brews[i] = b;
        b.background(
            (ctx, x, y, w, h,
                t) -> tile(x, y, w, h, b.isHovering(), quotes[i] == Result.READY, icon, label("cup." + i)))
            .addTooltipLine(IKey.dynamic(() -> icon.getDisplayName()))
            .addTooltipLine(IKey.dynamic(() -> label(beans ? "brew.beans" : "brew.base")));
        if (cup.milk) b.addTooltipLine(IKey.lang(KEY + "brew.milk"));
        if (cup.sweet) b.addTooltipLine(IKey.lang(KEY + "brew.sugar"));
        b.addTooltipLine(IKey.dynamic(() -> reason(i)));
    }

    private void tile(int x, int y, int w, int h, boolean hover, boolean ready, ItemStack icon, String caption) {
        boolean hot = hover && ready;
        int edge = hot ? panel.style.accent : ready ? panel.style.positive : panel.style.border;
        int face = hot ? panel.style.selected : ready ? panel.style.recorded : panel.style.well;
        pixels(r -> {
            cut(r, x, y + 1, w, h, panel.style.shade);
            plate(r, x, y, w, h, edge, face, panel.style.gleam, panel.style.track);
            box(r, x + 4, y + 27, w - 8, LINE, panel.style.line);
        });
        if (icon != null) GuiDraw.drawItem(icon, x + (w - 16) / 2, y + 6, 16, 16, 0);
        if (!ready && !hover) GuiDraw.drawRect(x + 2, y + 2, w - 4, 24, face & 0xFFFFFF | 0x64000000);
        text(caption, x + 2, y + 28, w - 4, 17, ready ? edge : panel.style.muted, Alignment.Center);
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.*;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.*;
import static com.miaokatze.gtit.latte.LattePack.*;
import static com.miaokatze.miaoui.core.PixelFrame.*;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.client.latte.LattePortrait;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.miaoui.core.MiaoI18n;
import com.miaokatze.miaoui.widget.MiaoSlots;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One inventory page. Slot ownership and validation remain with the shared pack and server container. */
@SideOnly(Side.CLIENT)
final class LatteGearPage {

    private final LatteHandbookPanel menu;
    private final LatteCanvas panel;

    LatteGearPage(LatteHandbookPanel menu) {
        this.menu = menu;
        panel = menu.panel;
    }

    private ItemSlot bagSlot(int index) {
        MiaoSlots.Kind style = isCargoSlot(index) ? MiaoSlots.Kind.INVENTORY : MiaoSlots.Kind.EQUIPMENT;
        ItemSlot slot = MiaoSlots
            .itemSlot(panel.skin, style, () -> !close() || v().locked(index), (ctx, x, y, w, h, t) -> {
                if (v().locked(index)) LOCK.at(x, y);
                else if (!isCargoSlot(index)) LatteSlotMarks.draw(index, x, y, panel.style.light);
            })
            .syncHandler(SLOTS, index);
        slot.tooltipAutoUpdate(true)
            .tooltipBuilder(t -> equipmentTip(t, index));
        slot.itemTooltip()
            .setAutoUpdate(true)
            .tooltipBuilder(t -> equipmentTip(t, index));
        return slot;
    }

    private void equipmentTip(RichTooltip t, int index) {
        if (v().locked(index)) t.addLine(IKey.lang(KEY + "unavailable"));
        else if (index == OFFHAND) t.addLine(IKey.lang(KEY + "offhand"));
        else if (!isCargoSlot(index)) t.addLine(IKey.lang(KEY + "slot." + (isCharmSlot(index) ? CHARM : index)));
        if ((index == RANGED || index == MELEE) && v().training == LatteGrowth.Form.KITTEN)
            t.addLine(IKey.lang(KEY + "young"));
        if (index >= BOOTS && index <= HEAD) t.addLine(IKey.lang(KEY + "armorRule"));
        if (index == AMMO && wrongAmmo()) t.addLine(IKey.lang(KEY + "ammo"));
        if (!close()) t.addLine(IKey.lang(KEY + "remote"));
    }

    private void gear(ParentWidget<?> p, int left, boolean charms, int... indices) {
        int width = charms ? 200 : 28;
        int height = charms ? 28 : 124;
        ParentWidget<?> rail = surface(p, left, charms ? 232 : 73, width, height, (ctx, x, y, w, h, t) -> {
            pixels(b -> {
                cut(b, x, y + 1, w, h, panel.style.shade, 5);
                plate(b, x, y, w, h, panel.style.border, panel.style.panel, panel.style.gleam, panel.style.track);
                if (!charms) star(b, x + w / 2, y + 1, panel.style.accent);
                for (int i = 0; i < indices.length; i++) {
                    int index = indices[i];
                    int l = x + (charms ? 7 + i * 24 : 5);
                    int top = y + (charms ? 5 : i * 30 + 8);
                    boolean accepts = close() && !v().locked(index)
                        && !menu.freeHand()
                        && menu.pack.accepts(index, menu.player.inventory.getItemStack());
                    boolean warn = index == AMMO && wrongAmmo() || restricted(index);
                    int mark = accepts ? panel.style.positive : warn ? panel.style.negative : panel.style.track;
                    float pad = accepts || warn ? 2 : 1;
                    cut(b, l - pad, top - pad, 18 + 2 * pad, 18 + 2 * pad, mark, 2);
                }
            });
        });
        for (int i = 0; i < indices.length; i++) {
            int index = indices[i];
            rail.child(
                bagSlot(index).name("latte-gear-" + index)
                    .pos(charms ? 7 + i * 24 : 5, charms ? 5 : i * 30 + 8));
        }
    }

    ParentWidget<?> inventory() {
        ParentWidget<?> p = scene();
        LattePortrait portrait = new LattePortrait(() -> v().appearance).onTap(menu::talk, menu::pet, true);
        p.child(
            portrait.name("latte-gear-talk")
                .pos(49, 46)
                .size(151, 186)
                .background((ctx, x, y, w, h, t) -> shadow(x + w / 2, y + 179)));
        p.overlay((ctx, x, y, w, h, t) -> LatteClient.drawGearReply(x + 124, y + 32 + portrait.captionDrop()));
        gear(p, 16, false, HEAD, CHEST, LEGS, BOOTS);
        gear(p, 204, false, MELEE, RANGED, AMMO, OFFHAND);
        int[] charms = new int[CHARM_COUNT];
        for (int i = 0; i < charms.length; i++) charms[i] = charmSlot(i);
        gear(p, 24, true, charms);
        surface(p, 23, 33, 202, 19, (ctx, x, y, w, h, t) -> {
            pixels(b -> cut(b, x, y, w, h, panel.style.panel));
            text(
                tr(!close() ? "remote" : restricted(MELEE) || restricted(RANGED) ? "youngWeapon" : "ammo"),
                x + 5,
                y,
                w - 10,
                h,
                panel.style.ink,
                Alignment.Center);
        }).setEnabledIf(
            w -> (!close() || restricted(MELEE) || restricted(RANGED) || wrongAmmo())
                && !LatteClient.gearReplyVisible());
        ParentWidget<?> c = surface(p, 246, 38, 206, 221, (ctx, x, y, w, h, t) -> {
            panel.style.sheet(x, y, w, h);
            panel.style.rule(x + 14, y + 101, w - 28);
            pixels(b -> {
                cut(b, x + 21, y + 35, 164, 56, panel.style.track);
                cut(b, x + 21, y + 128, 164, 56, panel.style.track);
                cut(b, x + 21, y + 186, 164, 20, panel.style.track);
            });
        });
        ItemSlot bag = bagSlot(LattePack.BAG);
        c.child(
            bag.name("latte-gear-" + LattePack.BAG)
                .pos(22, 10));
        c.overlay((ctx, x, y, w, h, t) -> {
            if (!close()) return;
            LatteSupply.Kind held = LatteSupply.kind(menu.player.inventory.getItemStack());
            if (held != LatteSupply.Kind.PACK && !(menu.freeHand() && bag.isHovering())) return;
            int keep = capacity(held);
            if (keep >= menu.pack.capacity()) return;
            int blocked = 0;
            for (int i = keep; i < CARGO_END - CARGO; i++) {
                if (!v().locked(CARGO + i) && menu.pack.getStackInSlot(CARGO + i) == null) continue;
                blocked++;
                int l = x + 22 + i % 9 * 18;
                int top = y + 36 + i / 9 * 18;
                pixels(b -> {
                    box(b, l, top, 18, 1, panel.style.negative);
                    box(b, l, top + 17, 18, 1, panel.style.negative);
                    box(b, l, top, 1, 18, panel.style.negative);
                    box(b, l + 17, top, 1, 18, panel.style.negative);
                });
            }
            if (blocked > 0)
                text(tr("clearSlots", blocked), x + 13, y + 90, 180, 12, panel.style.negative, Alignment.Center);
        });
        surface(
            c,
            45,
            9,
            74,
            21,
            (ctx, x, y, w, h, t) -> text(tr("capacity", menu.pack.capacity()), x, y, w, h, panel.style.ink))
                .addTooltipLine(IKey.lang(KEY + "shift"));
        panel.controls.toggle(
            c,
            "pickup",
            119,
            7,
            70,
            null,
            () -> act(Action.PICKUP),
            () -> v().pickup,
            KEY + "hint.pickup",
            () -> menu.send(Action.PICKUP));
        for (int i = 0; i < 27; i++) {
            int row = i / 9;
            c.child(
                bagSlot(CARGO + i).name("latte-cargo-" + i)
                    .pos(22 + 18 * (i % 9), 36 + 18 * row)
                    .setEnabledIf(slot -> menu.pack.capacity() > row * 9));
        }
        for (int row = 1; row <= 2; row++) {
            int tier = row;
            surface(c, 22, 36 + 18 * row, 162, 18, (ctx, x, y, w, h, t) -> {
                pixels(b -> {
                    for (int col = 0; col < 9; col++) {
                        well(b, x + col * 18, y, 18, 18, panel.style.well, panel.style.track, panel.style.raised);
                    }
                });
                LOCK.at(x + w / 2 - 7, y + 2, 14);
            }).addTooltipLine(IKey.lang(KEY + "extend." + tier))
                .setEnabledIf(w -> menu.pack.capacity() <= tier * 9);
        }
        surface(c, 22, 104, 162, 22, (ctx, x, y, w, h, t) -> {
            PACK.at(x, y + 3);
            text(MiaoI18n.tr("miaoui.gtnh.player_inv"), x + 20, y, w - 20, h, panel.style.ink);
        }).addTooltipLine(IKey.lang(KEY + "shift"));
        c.child(
            MiaoSlots.playerInventory(panel.skin)
                .pos(22, 129));
        return p;
    }

    private boolean restricted(int slot) {
        return (slot == MELEE || slot == RANGED) && v().training == LatteGrowth.Form.KITTEN
            && menu.pack.getStackInSlot(slot) != null
            && !LatteWeapons.permitted(v().training, menu.pack.getStackInSlot(slot));
    }

    private boolean wrongAmmo() {
        return menu.pack.needsAmmo(v().training);
    }
}

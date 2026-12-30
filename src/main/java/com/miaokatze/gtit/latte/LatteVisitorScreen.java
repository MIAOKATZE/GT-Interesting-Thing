// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteCanvas.*;
import static com.miaokatze.gtit.latte.LatteCanvas.Glyph.*;
import static com.miaokatze.gtit.latte.LatteControls.surface;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.*;
import static com.miaokatze.miaoui.core.PixelFrame.cut;
import static com.miaokatze.miaoui.core.PixelFrame.pixels;

import net.minecraft.client.Minecraft;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.miaokatze.gtit.latte.LatteChannel.Visit;
import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.main.GTInterestingThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** An independent snapshot, with no owner session, slots, action bindings or live handbook state. */
@SideOnly(Side.CLIENT)
public final class LatteVisitorScreen extends ModularScreen {

    public final String owner, state;
    public final boolean online;
    public final Form form, appearance;

    static void open(Visit visit, Object connection) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(() -> {
            if (connection == null || mc.getNetHandler() != connection
                || mc.currentScreen != null
                || mc.thePlayer == null
                || !mc.thePlayer.isEntityAlive()
                || !LatteHandbook.ready(mc.thePlayer)
                || mc.theWorld == null
                || !(mc.theWorld.getEntityByID(visit.entityId) instanceof LatteActor actor)
                || actor.isDead
                || mc.thePlayer.getDistanceSqToEntity(actor) > 64) return;
            UISettings settings = new UISettings();
            settings.getRecipeViewerSettings()
                .disable();
            ClientGUI.open(new LatteVisitorScreen(visit), settings);
        });
    }

    private LatteVisitorScreen(Visit visit) {
        super(GTInterestingThing.MODID, new LatteCanvas(() -> false));
        owner = visit.owner.isEmpty() ? "—" : visit.owner;
        online = visit.online;
        form = visit.form;
        appearance = visit.appearance;
        state = visit.fighting ? "fighting" : visit.stay ? "atHome" : "withYou";
        LatteCanvas panel = (LatteCanvas) getMainPanel();
        panel.page = -1;
        tab(panel, 0, panel.page, PAW, "visit.info", ALWAYS, () -> {});
        exit(panel, ALWAYS);
        hero(panel.body, () -> appearance, true).name("latte-visitor-portrait");
        ParentWidget<?> card = card(panel, panel.body);
        surface(card, 15, 13, 194, 20, (ctx, x, y, w, h, t) -> {
            panel.controls.heading(PAW, LatteHandbookPanel.name(appearance), x, y, w);
            panel.style.rule(x, y + h + 7, w);
        });
        surface(card, 15, 51, 194, 42, (ctx, x, y, w, h, t) -> {
            text(tr("visit.owner"), x, y, w - 64, 14, panel.style.muted);
            int color = online ? panel.style.positive : panel.style.muted;
            pixels(b -> cut(b, x + w - 60, y - 2, 60, 18, online ? panel.style.recorded : panel.style.well));
            text(tr(online ? "visit.online" : "visit.offline"), x + w - 59, y - 2, 58, 18, color, Alignment.Center);
            large(owner, x, y + 21, w, panel.style.ink);
        });
        row(panel, card, 103, LEAF, "visit.form", "style." + form.ordinal());
        row(
            panel,
            card,
            137,
            visit.fighting ? SHIELD : visit.stay ? HOUSE : BOOT,
            "visit.state",
            visit.fighting ? "visit.fighting" : visit.stay ? "atHome" : "visit.follow");
        surface(card, 15, 177, 194, 25, (ctx, x, y, w, h, t) -> {
            panel.style.rule(x, y - 4, w);
            LOCK.at(x, y + 4);
            text(tr("visit.readonly"), x + 21, y, w - 21, h, panel.style.muted);
        });
    }

    private static void row(LatteCanvas panel, ParentWidget<?> card, int top, Glyph icon, String label, String value) {
        surface(card, 15, top, 194, 28, (ctx, x, y, w, h, t) -> {
            pixels(b -> cut(b, x, y, w, h, panel.style.well));
            icon.at(x + 6, y + 6);
            text(tr(label), x + 28, y, 56, h, panel.style.muted);
            text(tr(value), x + 84, y, w - 91, h, panel.style.ink, Alignment.CenterRight);
        });
    }
}

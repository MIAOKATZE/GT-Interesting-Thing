// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.vm;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.UtilityControls;
import com.miaokatze.gtit.client.gui.utility.UtilityUiStyle;
import com.miaokatze.gtit.trade.TeamStatusPage;
import com.miaokatze.gtit.trade.TeamStatusPage.Member;
import com.miaokatze.gtit.trade.TeamStatusPage.Source;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoProgressBar;

/** Read-only team status subpanel. Register with syncedPanel on both logical sides. */
public final class NekoTeamStatusPanel {

    private NekoTeamStatusPanel() {}

    public static ModularPanel create(PanelSyncManager sm) {
        NekoTeamStatusSync sync = new NekoTeamStatusSync();
        sm.syncValue("neko_team_status", sync);
        ModularPanel panel = UiBehaviors.fitInsideViewport(
            UtilityUiStyle.panel("neko_team_status_panel", 340, 232)
                .disableThemeBackground(true),
            2);
        panel.child(
            UtilityUiStyle.closeButton(panel)
                .name("teams-close")
                .right(6)
                .top(6));
        panel.child(
            IKey.lang("gtit.gui.teams.title")
                .asWidget()
                .pos(12, 9)
                .size(296, 12)
                .color(UtilityUiStyle.TEXT));
        panel.child(
            IKey.lang("gtit.gui.teams.read_only")
                .asWidget()
                .pos(12, 25)
                .size(316, 12)
                .scale(0.8f)
                .color(UtilityUiStyle.MUTED));
        panel.child(
            button(sync, "gtit.gui.teams.bq", NekoTeamStatusSync.BQ, 12, 40, 152)
                .selected(() -> sync.view().source == Source.BQ));
        panel.child(
            button(sync, "gtit.gui.teams.neko", NekoTeamStatusSync.NEKO, 172, 40, 156)
                .selected(() -> sync.view().source == Source.NEKO));
        panel.child(
            IKey.dynamic(
                () -> text("gtit.gui.teams.team", sourceName(sync.view()), shortened(sync.view().teamName, 28)))
                .asWidget()
                .pos(12, 62)
                .size(316, 12)
                .scale(0.8f)
                .color(UtilityUiStyle.TEXT)
                .tooltipDynamic(t -> t.addLine(IKey.str(sourceName(sync.view()) + ": " + sync.view().teamName)))
                .tooltip(t -> t.setAutoUpdate(true)));
        panel.child(
            IKey.dynamic(() -> status(sync.view()))
                .asWidget()
                .pos(12, 75)
                .size(316, 12)
                .scale(0.8f)
                .color(UtilityUiStyle.MUTED));
        MiaoCard roster = new MiaoCard(GtitUiSkin.SKIN).name("teams-roster")
            .pos(8, 90)
            .size(324, 114)
            .title(() -> text("gtit.gui.teams.page_online", sync.view().onlineOnPage, sync.view().members.size()));
        roster.child(new MiaoProgressBar(GtitUiSkin.SKIN, null, () -> {
            TeamStatusPage page = sync.view();
            return page.members.isEmpty() ? 0 : page.onlineOnPage / (double) page.members.size();
        }).name("teams-page-online-progress")
            .pos(228, 7)
            .size(84, 5));
        panel.child(roster);
        for (int i = 0; i < TeamStatusPage.PAGE_SIZE; i++) {
            final int row = i;
            roster.child(
                IKey.dynamic(() -> memberName(sync.view(), row))
                    .asWidget()
                    .pos(5, 17 + i * 12)
                    .size(212, 12)
                    .scale(0.8f)
                    .color(UtilityUiStyle.TEXT)
                    .setEnabledIf(w -> row < sync.view().members.size())
                    .tooltipDynamic(t -> {
                        if (row < sync.view().members.size()) {
                            Member member = sync.view().members.get(row);
                            if (!member.name.isEmpty()) t.addLine(IKey.str(member.name));
                            t.addLine(IKey.str(sourceName(sync.view()) + ": " + member.id));
                        }
                    })
                    .tooltip(t -> t.setAutoUpdate(true)));
            roster.child(
                IKey.dynamic(() -> memberState(sync.view(), row))
                    .asWidget()
                    .pos(221, 17 + i * 12)
                    .size(98, 12)
                    .scale(0.8f)
                    .color(UtilityUiStyle.MUTED));
        }
        panel.child(
            button(sync, "gtit.gui.teams.previous", NekoTeamStatusSync.PREVIOUS, 12, 208, 64)
                .setEnabledIf(w -> sync.view().page > 0));
        panel.child(
            IKey.dynamic(
                () -> text(
                    "gtit.gui.teams.page",
                    sync.view().page + 1,
                    TeamStatusPage.lastPage(sync.view().total) + 1,
                    sync.view().total))
                .asWidget()
                .pos(80, 211)
                .size(132, 12)
                .scale(0.8f)
                .color(UtilityUiStyle.TEXT));
        panel.child(
            button(sync, "gtit.gui.teams.next", NekoTeamStatusSync.NEXT, 214, 208, 52)
                .setEnabledIf(w -> sync.view().page < TeamStatusPage.lastPage(sync.view().total)));
        panel.child(button(sync, "gtit.gui.teams.refresh", NekoTeamStatusSync.REFRESH, 272, 208, 56));
        return panel;
    }

    private static UtilityControls.ActionButton button(NekoTeamStatusSync sync, String label, int action, int x, int y,
        int width) {
        return new UtilityControls.ActionButton().pos(x, y)
            .size(width, 18)
            .overlay(IKey.lang(label))
            .onMousePressed(mouse -> {
                if (mouse == 0 && sync.getSyncManager()
                    .isClient()) sync.request(action);
                return true;
            });
    }

    private static String sourceName(TeamStatusPage page) {
        return text(page.source == Source.BQ ? "gtit.gui.teams.bq" : "gtit.gui.teams.neko");
    }

    private static String status(TeamStatusPage page) {
        return text(
            "gtit.gui.teams.state." + page.state.name()
                .toLowerCase(java.util.Locale.ROOT));
    }

    private static String memberName(TeamStatusPage page, int row) {
        if (row >= page.members.size()) return "";
        Member member = page.members.get(row);
        String id = member.id.toString();
        return member.name.isEmpty() ? text("gtit.gui.teams.unknown", id.substring(0, 8) + "…" + id.substring(30))
            : shortened(member.name, 32);
    }

    private static String memberState(TeamStatusPage page, int row) {
        if (row >= page.members.size()) return "";
        return text(page.members.get(row).online ? "gtit.gui.teams.online" : "gtit.gui.teams.offline");
    }

    private static String text(String key, Object... args) {
        return StatCollector.translateToLocalFormatted(key, args);
    }

    private static String shortened(String value, int limit) {
        return value.length() <= limit ? value : value.substring(0, limit - 1) + "…";
    }
}

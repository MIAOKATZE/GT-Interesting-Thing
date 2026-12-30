// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import com.gtnewhorizon.gtnhlib.teams.TeamEvents;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Forge events can precede registration/removal in TeamManager. Resolve the final owner only at END. */
public final class TeamHistoryEvents {

    @SubscribeEvent
    public void create(TeamEvents.TeamCreateEvent event) {
        NekoHistoryManager.INSTANCE.membershipChanged(event.owner);
    }

    @SubscribeEvent
    public void merge(TeamEvents.TeamMergeEvent event) {
        event.surviving.getMembers()
            .forEach(NekoHistoryManager.INSTANCE::membershipChanged);
        event.consumed.getMembers()
            .forEach(NekoHistoryManager.INSTANCE::membershipChanged);
    }

    @SubscribeEvent
    public void join(TeamEvents.TeamJoinEvent event) {
        NekoHistoryManager.INSTANCE.membershipChanged(event.player);
    }

    @SubscribeEvent
    public void leave(TeamEvents.TeamLeaveEvent event) {
        NekoHistoryManager.INSTANCE.membershipChanged(event.player);
    }

    @SubscribeEvent
    public void kick(TeamEvents.TeamKickEvent event) {
        NekoHistoryManager.INSTANCE.membershipChanged(event.kicked);
    }

    @SubscribeEvent
    public void disband(TeamEvents.TeamDisbandEvent event) {
        event.newTeamsByMember.keySet()
            .forEach(NekoHistoryManager.INSTANCE::membershipChanged);
    }
}

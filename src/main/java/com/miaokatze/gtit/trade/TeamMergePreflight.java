// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import com.gtnewhorizon.gtnhlib.teams.ITeamData;
import com.gtnewhorizon.gtnhlib.teams.Team;

/** GTNHLib migrates members before datum callbacks; reject damaged GTIT ledgers before that first mutation. */
public final class TeamMergePreflight {

    private TeamMergePreflight() {}

    public static void requireUsable(Team surviving, Team consumed) {
        if (surviving == null || consumed == null
            || surviving.getTeamId()
                .equals(consumed.getTeamId()))
            return;
        check(surviving);
        check(consumed);
    }

    private static void check(Team team) {
        ITeamData data = team.getData(NekoTeamData.ID);
        if (data instanceof NekoTeamData ledger) {
            ledger.requireUsable();
            if (ledger.transacting()) throw new IllegalStateException("Team transaction still active");
        }
    }
}

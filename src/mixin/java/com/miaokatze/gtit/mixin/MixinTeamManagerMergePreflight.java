// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mixin;

import org.apache.logging.log4j.LogManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;
import com.miaokatze.gtit.lottery.LotteryManager;
import com.miaokatze.gtit.trade.TeamMergePreflight;

/** GTNHLib 0.11.60 has no cancellable event before member migration. */
@Mixin(value = TeamManager.class, remap = false)
public abstract class MixinTeamManagerMergePreflight {

    @Inject(method = "mergeTeams", at = @At("HEAD"), require = 1)
    private static void gtit$preflight(Team surviving, Team consumed, CallbackInfo callback) {
        TeamMergePreflight.requireUsable(surviving, consumed);
        LotteryManager.INSTANCE.requireMergeable(surviving.getTeamId(), consumed.getTeamId());
    }

    @Inject(method = "mergeTeams", at = @At("RETURN"), require = 1)
    private static void gtit$mergePity(Team surviving, Team consumed, CallbackInfo callback) {
        try {
            LotteryManager.INSTANCE.mergePity(surviving.getTeamId(), consumed.getTeamId());
        } catch (IllegalStateException failure) {
            LogManager.getLogger("gtit")
                .error("Unable to complete team pity migration", failure);
        }
    }
}

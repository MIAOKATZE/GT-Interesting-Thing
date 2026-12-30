// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin;

import net.minecraft.command.ICommandSender;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamActions;
import com.miaokatze.gtit.trade.TeamDisbandGuard;

/** Library commands and MUI2 both reach this point. Its Forge event fires after all members have already moved. */
@Mixin(value = TeamActions.class, remap = false)
public abstract class MixinTeamActionsDisband {

    @Inject(method = "onDisband", at = @At("HEAD"), cancellable = true, require = 1)
    private static void gtit$checkAssets(Team team, boolean admin, ICommandSender sender, CallbackInfo callback) {
        if (!TeamDisbandGuard.allow(team, admin, sender)) callback.cancel();
    }

    @Inject(method = "onDisband", at = @At("RETURN"), require = 1)
    private static void gtit$finishDisband(Team team, boolean admin, ICommandSender sender, CallbackInfo callback) {
        TeamDisbandGuard.finish(team);
    }
}

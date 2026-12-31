// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mixin.bq;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.miaokatze.gtit.gift.GiftService;
import com.miaokatze.gtit.latte.LatteService;

import betterquesting.api.api.QuestingAPI;
import betterquesting.api.questing.IQuest;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestInstance;
import betterquesting.questing.party.PartyManager;

@Mixin(value = QuestInstance.class, remap = false)
public abstract class MixinQuestInstanceGift {

    // SyncPartyQuests also writes setComplete and BQ can publish COMPLETED after a party change.
    // Only snapshot at the two task evaluation sites, before BQ returns control to the server.
    @Inject(
        method = { "update", "detect" },
        at = @At(
            value = "INVOKE",
            target = "Lbetterquesting/questing/QuestInstance;setComplete(Ljava/util/UUID;J)V",
            shift = At.Shift.AFTER),
        require = 2)
    private void gtit$authorizeParty(EntityPlayer player, CallbackInfo ci) {
        if (player.worldObj.isRemote || !GiftService.INSTANCE.isReady()) return;
        UUID quest = QuestDatabase.INSTANCE.lookupKey((IQuest) (Object) this);
        if (quest == null) return;
        UUID id = QuestingAPI.getQuestingUUID(player);
        Set<UUID> members = new LinkedHashSet<>();
        members.add(id);
        var party = PartyManager.INSTANCE.getParty(id);
        if (party != null) members.addAll(
            party.getValue()
                .getMembers());
        LatteService.technology(player, members, party != null, GiftService.milestone(quest));
        GiftService.INSTANCE.onQuestCompleted(id, members, quest);
    }
}

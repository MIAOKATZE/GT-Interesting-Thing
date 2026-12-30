// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentTranslation;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;
import com.gtnewhorizon.gtnhlib.teams.TeamSaveStatus;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.lottery.LotteryManager;

/** Server-side gate before GTNHLib removes the first member. No tick work or persistent confirmation state. */
public final class TeamDisbandGuard {

    private static final Logger LOG = LogManager.getLogger("gtit");
    private static final Map<Team, Confirmation> pending = new WeakHashMap<>();

    private TeamDisbandGuard() {}

    public static synchronized boolean allow(Team team, boolean admin, ICommandSender sender) {
        if (team == null || team.isClientSide() || (admin && sender == null)) return false;
        final Confirmation previous = pending.remove(team);
        if (TeamManager.getTeamById(team.getTeamId()) != team || !team.canBeDisbanded()) return false;
        if (!admin && sender != null
            && (!(sender instanceof EntityPlayer player) || !team.isOwner(player.getUniqueID()))) return false;

        // GTNHLib 0.11.60 passes null from both owner entry points. Notify every online owner in that case.
        final List<ICommandSender> recipients = new ArrayList<>();
        if (sender != null) recipients.add(sender);
        else TeamManager.forEachOnlineTeamMember(
            team,
            player -> { if (team.isOwner(player.getUniqueID())) recipients.add(player); });
        try {
            final NekoTeamData data = TeamDataProvider.getData(team);
            if (data == null || data.transacting()) return deny(recipients, "unavailable");
            final NekoWallet wallet = data.getWallet()
                .copy();
            if (hasOtherFunds(wallet)) return deny(recipients, "other_funds");
            final var regular = wallet.getExactCount(NekoCurrencyRegistrar.NEKO_ID);
            final var shimmering = wallet.getExactCount(NekoCurrencyRegistrar.SHIMMERING_NEKO_ID);
            if (regular.signum() != 0 || shimmering.signum() != 0)
                return deny(recipients, "funds", regular.toString(), shimmering.toString());

            LotteryManager.INSTANCE.requireWritable(team.getTeamId());
            final Map<String, Integer> pity = LotteryManager.INSTANCE.getPityCounters(team.getTeamId());
            if (pity.values()
                .stream()
                .allMatch(value -> value == 0)) return true;
            if (recipients.isEmpty()) return false;
            final long now = System.nanoTime();
            if (previous != null && previous.matches(admin, recipients, team.getMembers(), team.getOwners(), pity, now))
                return true;
            pending.put(team, new Confirmation(admin, recipients, team.getMembers(), team.getOwners(), pity, now));
            return deny(recipients, "confirm", team.getTeamName());
        } catch (RuntimeException failure) {
            pending.remove(team);
            LOG.error("Blocked disband of unreadable team {}", team.getTeamId(), failure);
            return deny(recipients, "unavailable");
        }
    }

    // Legacy wallets may contain currencies no longer registered by this version. Never discard their balances.
    static boolean hasOtherFunds(NekoWallet wallet) {
        for (String id : wallet.getCurrencyIds()) {
            if (!NekoCurrencyRegistrar.NEKO_ID.equals(id) && !NekoCurrencyRegistrar.SHIMMERING_NEKO_ID.equals(id)
                && wallet.getExactCount(id)
                    .signum() != 0)
                return true;
        }
        return false;
    }

    private static boolean deny(List<ICommandSender> recipients, String reason, Object... args) {
        for (ICommandSender recipient : recipients) {
            recipient.addChatMessage(new ChatComponentTranslation("gtit.team.disband." + reason, args));
        }
        return false;
    }

    public static void finish(Team team) {
        if (team == null || team.getStatus() != TeamSaveStatus.REMOVED
            || TeamManager.getTeamById(team.getTeamId()) != null) return;
        try {
            LotteryManager.INSTANCE.discardPity(team.getTeamId());
        } catch (RuntimeException failure) {
            LOG.error("Could not retire lottery data for removed team {}", team.getTeamId(), failure);
        }
    }

    /** Explicit second request, same authorized sessions and unchanged stakes. Never pin a world via its players. */
    static final class Confirmation {

        private final boolean admin;
        private final List<WeakReference<ICommandSender>> recipients = new ArrayList<>();
        private final Set<UUID> members;
        private final Set<UUID> owners;
        private final Map<String, Integer> pity;
        private final long created;

        Confirmation(boolean admin, List<ICommandSender> recipients, Set<UUID> members, Set<UUID> owners,
            Map<String, Integer> pity, long created) {
            this.admin = admin;
            for (ICommandSender recipient : recipients) this.recipients.add(new WeakReference<>(recipient));
            this.members = new HashSet<>(members);
            this.owners = new HashSet<>(owners);
            this.pity = new HashMap<>(pity);
            this.created = created;
        }

        boolean matches(boolean admin, List<ICommandSender> recipients, Set<UUID> members, Set<UUID> owners,
            Map<String, Integer> pity, long now) {
            final long elapsed = now - created;
            if (elapsed < TimeUnit.SECONDS.toNanos(1) || elapsed > TimeUnit.SECONDS.toNanos(30)
                || admin != this.admin
                || this.recipients.size() != recipients.size()
                || !this.members.equals(members)
                || !this.owners.equals(owners)
                || !this.pity.equals(pity)) return false;
            for (int i = 0; i < recipients.size(); i++) {
                if (this.recipients.get(i)
                    .get() != recipients.get(i)) return false;
            }
            return true;
        }
    }
}

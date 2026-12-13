// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.miaokatze.gtit.trade.NekoTeamData;
import com.miaokatze.gtit.trade.TeamDataProvider;
import com.miaokatze.gtit.trade.v2.NotificationQueue.Notice;
import com.miaokatze.gtit.util.PlayerLookup;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Cooldown uses wall time; delivery stays on the original server END / 200-tick boundary. */
public class NekoNotificationScheduler {

    private static final Logger LOG = LogManager.getLogger("gtit");
    public static final NekoNotificationScheduler INSTANCE = new NekoNotificationScheduler();
    private static final int CHECK_INTERVAL = 200;
    private int tickCounter;

    private NekoNotificationScheduler() {}

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP)
            NekoHistoryManager.INSTANCE.membershipChanged(event.player.getUniqueID());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++tickCounter < CHECK_INTERVAL) return;
        tickCounter = 0;
        NekoHistoryManager manager = NekoHistoryManager.INSTANCE;
        NotificationQueue queue = manager.notifications();
        if (queue == null) return;
        if (!queue.refresh.isEmpty()) {
            Set<UUID> refreshed = new HashSet<>();
            for (UUID player : new ArrayList<>(queue.refresh)) {
                queue.refresh.remove(player);
                try {
                    manager.refreshNotifications(player, refreshed);
                } catch (RuntimeException | LinkageError failure) {
                    queue.refresh.add(player);
                    LOG.error("[NekoNotify] Unable to restore pending notifications for " + player, failure);
                }
            }
        }
        queue.dispatch(System.currentTimeMillis(), notice -> {
            try {
                if (queue == manager.notifications()) deliver(queue, notice);
            } catch (RuntimeException | LinkageError failure) {
                queue.retry(notice);
                LOG.error("[NekoNotify] Unable to resolve notification for " + notice.owner, failure);
            }
        });
    }

    private void deliver(NotificationQueue queue, Notice notice) {
        NekoTradeGroup group = NekoTradeDatabase.INSTANCE.getTradeGroup(notice.group);
        if (group == null || group.getCooldown() <= 0) {
            queue.retry(notice);
            return;
        }
        Team team = null;
        List<EntityPlayerMP> recipients = new ArrayList<>();
        if (notice.team) {
            team = TeamDataProvider.getTeamById(notice.owner);
            NekoTeamData data = TeamDataProvider.getData(team);
            if (data == null || !data.ownsHistory(notice.group, notice.history)) return;
            TeamDataProvider.forEachOnlineMember(team, recipients::add);
        } else {
            if (TeamDataProvider.getData(TeamDataProvider.getTeam(notice.owner)) != null) return;
            EntityPlayerMP player = PlayerLookup.getOnlinePlayerByUuid(notice.owner);
            if (player != null) recipients.add(player);
        }
        // A login or team transition will restore offline work from the authoritative marker.
        if (recipients.isEmpty()) return;
        NekoTradeHistory history = notice.history;
        long revision;
        synchronized (history) {
            if (!history.hasLocalNotification()) return;
            if (history.getCooldownRemaining(group.getCooldown()) > 0) {
                queue.retry(notice);
                return;
            }
            revision = history.revision();
        }
        // Never enter the manager, native team callbacks or client hooks with a history monitor held.
        broadcast(recipients, group);
        if (queue != NekoHistoryManager.INSTANCE.notifications() || !history.acknowledge(revision)) return;
        if (team != null) TeamDataProvider.markTeamDirty(team);
        else NekoHistoryManager.INSTANCE.markDirty(notice.owner);
    }

    private void broadcast(List<EntityPlayerMP> recipients, NekoTradeGroup group) {
        String groupName = "未知";
        if (group.getCategory() != null && group.getCategory()
            .getKey() != null) {
            groupName = group.getCategory()
                .getKey();
        }
        String message = EnumChatFormatting.YELLOW + "[猫猫售货机] "
            + EnumChatFormatting.GREEN
            + "交易组「"
            + groupName
            + "」冷却已结束，可以再次交易！"
            + EnumChatFormatting.RESET;
        for (EntityPlayerMP member : recipients) {
            try {
                member.addChatComponentMessage(new ChatComponentText(message));
                member.worldObj.playSoundAtEntity(member, "random.orb", 0.2F, 1.8F);
            } catch (RuntimeException | LinkageError failure) {
                LOG.error("[NekoNotify] 团队成员播报失败: " + member.getCommandSenderName(), failure);
            }
        }
    }
}

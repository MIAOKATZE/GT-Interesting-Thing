// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.v2;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.method;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.gtnhlib.teams.ITeamData;
import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamDataTransferReason;
import com.gtnewhorizon.gtnhlib.teams.TeamEvents;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;
import com.miaokatze.gtit.trade.NekoTeamData;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.NekoWalletManager;
import com.miaokatze.gtit.trade.TeamDataProvider;
import com.miaokatze.gtit.trade.TeamStatusPage;

import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Real END listener, native team membership and on-disk reopen; chat/sound callbacks, not client receipt. */
@SuppressWarnings("unchecked")
public final class NotificationDispatchTest {

    private static final NekoNotificationScheduler END = NekoNotificationScheduler.INSTANCE;
    private static final NekoHistoryManager HISTORY = NekoHistoryManager.INSTANCE;
    private static final NekoTradeDatabase DB = NekoTradeDatabase.INSTANCE;
    private static final UUID GROUP = UUID.randomUUID();
    private static final List<Player> ONLINE = new ArrayList<>();
    private static final TickEvent.ServerTickEvent TICK = new TickEvent.ServerTickEvent(TickEvent.Phase.END);
    private static final TickEvent.ServerTickEvent START = new TickEvent.ServerTickEvent(TickEvent.Phase.START);

    private static final class Player extends EntityPlayerMP {

        UUID id;
        int chats, sounds;
        Runnable duringChat;

        Player() {
            super(null, null, null, null);
        }

        @Override
        public UUID getUniqueID() {
            return id;
        }

        @Override
        public void addChatComponentMessage(IChatComponent message) {
            if (!(message instanceof ChatComponentTranslation)) return;
            ChatComponentTranslation translation = (ChatComponentTranslation) message;
            if (!"gtit.trade.cooldown_ready".equals(translation.getKey())) return;
            chats++;
            if (duringChat != null) duringChat.run();
        }
    }

    private static final class Level extends WorldServer {

        Level() {
            super(null, null, "", 0, null, null);
        }

        @Override
        public void playSoundAtEntity(Entity entity, String sound, float volume, float pitch) {
            if ("random.orb".equals(sound)) ((Player) entity).sounds++;
        }
    }

    private static Player player() {
        Player p = allocate(Player.class);
        p.id = UUID.randomUUID();
        p.worldObj = allocate(Level.class);
        ONLINE.add(p);
        return p;
    }

    private static void window() {
        for (int i = 0; i < 200; i++) {
            END.onServerTick(START);
            END.onServerTick(TICK);
        }
    }

    private static void ready(NekoTradeHistory h, long ageSeconds) {
        h.recordTrade(10);
        NBTTagCompound nbt = h.writeToNBT();
        nbt.setLong("lastTradeTime", System.currentTimeMillis() - ageSeconds * 1000L);
        nbt.setBoolean("notificationQueued", true);
        h.loadFromNBT(nbt);
    }

    private static NekoTradeGroup group(int seconds) {
        NekoTradeGroup group = new NekoTradeGroup(GROUP);
        group.setCooldown(seconds);
        DB.addTradeGroup(group);
        return group;
    }

    private static void login(Player p) {
        END.onLogin(new PlayerEvent.PlayerLoggedInEvent(p));
    }

    private static void personal(Player p, File directory) throws Exception {
        NekoTradeGroup g = group(1200);
        login(p);
        window();
        Map<?, ?> old = (Map<?, ?>) ((Map<?, ?>) get(HISTORY, "histories")).get(p.id);
        check(old == null || old.isEmpty(), "idle notifications must not mint group histories");
        NekoTradeHistory h = HISTORY.getHistory(p.id, GROUP);
        ready(h, 600);
        window();
        check(p.chats == 0 && h.isNotificationQueued(), "low TPS: ticks alone cannot finish wall-clock cooldown");
        g.setCooldown(5);
        h.recordTrade(5);
        h.setNotificationQueued(true);
        window();
        check(p.chats == 0, "recent completion replaces the shortened deadline");
        ready(h, 600);
        g.setCooldown(1200);
        window();
        check(p.chats == 0, "extension prevents early dispatch");
        long current = DB.getVersion();
        g.setCooldown(10);
        check(DB.getVersion() != current, "in-place edit invalidates the existing schedule");
        boolean[] held = { false };
        p.duringChat = () -> {
            held[0] = Thread.holdsLock(h) || Thread.holdsLock(HISTORY);
            h.recordTrade(10);
            h.setNotificationQueued(true);
        };
        window();
        p.duringChat = null;
        check(!held[0] && p.chats == 1 && h.isNotificationQueued(), "no lock or lost reentrant completion");
        ready(h, 600);
        DB.removeTradeGroup(GROUP);
        window();
        group(0);
        window();
        check(p.chats == 1 && h.isNotificationQueued(), "removed/disabled group remains pending");
        group(10);
        ONLINE.clear();
        window();
        check(p.chats == 1 && h.isNotificationQueued(), "offline owner not consumed");
        HISTORY.unloadPlayer(p.id);
        HISTORY.unloadAll();
        method(NekoHistoryManager.class, "bindSaveDirectory", File.class).invoke(HISTORY, directory);
        ONLINE.add(p);
        login(p);
        window();
        window();
        check(p.chats == 2 && p.sounds == 2, "old file plus relog wakes exactly once");
        NekoTradeHistory currentHistory = HISTORY.getHistory(p.id, GROUP);
        ready(h, 600);
        ready(currentHistory, 600);
        HISTORY.resetHistory(p.id, GROUP);
        window();
        check(p.chats == 2 && !currentHistory.isNotificationQueued(), "reset and retired references cannot re-arm");
    }

    private static Team team(Player... members) {
        Team team = new Team("dispatch", UUID.randomUUID(), false);
        ((Map<String, ITeamData>) get(team, "teamData")).put(NekoTeamData.ID, new NekoTeamData());
        ((List<Team>) get(TeamManager.class, "TEAMS")).add(team);
        ((Map<UUID, Team>) get(TeamManager.class, "TEAM_MAP")).put(team.getTeamId(), team);
        for (Player player : members) team.addMember(player.id);
        return team;
    }

    private static void teams(Player p) {
        Player q = player(), r = player();
        NekoTradeHistory captured = HISTORY.getHistory(r.id, GROUP);
        NekoWallet personal = NekoWalletManager.INSTANCE.getWallet(r.id);
        personal.addCount("neko", 41);
        Team first = team(p, q);
        set(TeamDataProvider.class, "available", true);
        login(p);
        login(q);
        window();
        ready(captured, 600);
        first.addMember(r.id);
        TeamHistoryEvents events = new TeamHistoryEvents();
        events.join(new TeamEvents.TeamJoinEvent(first, r.id, null));
        ONLINE.removeIf(player -> player == q);
        window();
        check(
            p.chats == 3 && q.chats == 0 && r.chats == 1,
            "new member source migrates; offline teammate skipped: " + p.chats + "," + q.chats + "," + r.chats);
        check(NekoTradeExecutor.getTeamMaxTrades(p.id) == 3, "limit uses total membership, not online count");
        NekoWallet teamWallet = NekoWalletManager.INSTANCE.getWallet(r.id);
        check(teamWallet != personal && teamWallet.getCount("neko") == 0, "frozen wallet stays personal");
        teamWallet.addCount("neko", 9);
        com.miaokatze.gtit.trade.NekoTeamStatusService.query(r, TeamStatusPage.Source.NEKO, 0);
        check(personal.getCount("neko") == 41 && teamWallet.getCount("neko") == 9, "status query is read only");

        Team second = team();
        NekoTeamData destination = TeamDataProvider.getData(second);
        destination.transferData(
            first,
            second,
            r.id,
            TeamDataProvider.getData(first),
            TeamDataTransferReason.JoinedExistingTeam);
        first.removeMember(r.id);
        second.addMember(r.id);
        // The native transfer alone must wake its destination, even with no Join event.
        ready(destination.getTradeHistory(GROUP), 600);
        window();
        check(r.chats == 2 && p.chats == 3, "direct transfer before membership change wakes the final owner");
        events.kick(new TeamEvents.TeamKickEvent(first, r.id, second, false));
        captured.recordTrade(10);
        captured.setNotificationQueued(true);
        window();
        check(
            NekoTradeExecutor.getTeamMaxTrades(p.id) == 2 && NekoTradeExecutor.getTeamMaxTrades(r.id) == 1,
            "kick changes both effective limits");
        check(p.chats == 3 && r.chats == 2, "old handle uses former team's cooldown");
        Team third = team();
        merge(events, second, first);
        merge(events, third, second);
        window();
        captured.recordTrade(10);
        captured.setNotificationQueued(true);
        NekoTradeHistory live = HISTORY.getHistory(r.id, GROUP);
        check(
            live.isNotificationQueued() && live.getTradeCount() == captured.getTradeCount(),
            "late completion follows chain of two merges");
        ready(live, 600);
        window();
        check(p.chats == 4 && q.chats == 0 && r.chats == 3, "one surviving group, one broadcast");
        third.removeMember(p.id);
        Team solo = team(p);
        TeamDataProvider.getData(solo)
            .transferData(third, solo, p.id, TeamDataProvider.getData(third), TeamDataTransferReason.JoinedNewTeam);
        events.leave(new TeamEvents.TeamLeaveEvent(third, p.id, solo, false));
        window();
        ready(
            TeamDataProvider.getData(solo)
                .getTradeHistory(GROUP),
            600);
        window();
        check(p.chats == 5 && r.chats == 3, "leave wakes only new owner");
        Team next = team(r);
        third.removeMember(r.id);
        TeamDataProvider.getData(next)
            .transferData(third, next, r.id, TeamDataProvider.getData(third), TeamDataTransferReason.JoinedNewTeam);
        ready(
            TeamDataProvider.getData(next)
                .getTradeHistory(GROUP),
            600);
        events.disband(new TeamEvents.TeamDisbandEvent(third, Collections.singletonMap(r.id, next), false));
        window();
        check(p.chats == 5 && r.chats == 4, "disband restores each destination separately");
        set(TeamDataProvider.class, "available", false);
        login(r);
        window();
        check(
            NekoWalletManager.INSTANCE.getWallet(r.id) == personal && personal.getCount("neko") == 41,
            "fallback still owns the original personal wallet");
    }

    private static void merge(TeamHistoryEvents events, Team to, Team from) {
        for (UUID id : from.getMembers()) to.addMember(id);
        TeamDataProvider.getData(to)
            .mergeData(from, to, TeamDataProvider.getData(from));
        events.merge(new TeamEvents.TeamMergeEvent(from, to));
        ((List<?>) get(TeamManager.class, "TEAMS")).remove(from);
        ((Map<?, ?>) get(TeamManager.class, "TEAM_MAP")).remove(from.getTeamId());
    }

    public static void run(File directory) throws Exception {
        DedicatedServer server = allocate(DedicatedServer.class);
        DedicatedPlayerList list = allocate(DedicatedPlayerList.class);
        set(list, "playerEntityList", ONLINE);
        set(server, "serverConfigManager", list);
        set(MinecraftServer.class, "mcServer", server);
        DB.clear();
        Player p = player();
        personal(p, directory);
        teams(p);
        System.out.println("NotificationDispatchTest: personal, reopen, team callbacks and reentrancy passed");
    }
}

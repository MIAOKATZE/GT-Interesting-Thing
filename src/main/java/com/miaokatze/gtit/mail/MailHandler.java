// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mail;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.lottery.LotteryHandler;
import com.miaokatze.gtit.util.PlayerLookup;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 邮件事件处理器
 * <p>
 * 监听玩家登录/登出/服务器 tick 事件：
 * <ul>
 * <li>登录：加载玩家邮箱数据 → 投递待发的首登/一次性奖励 → 推送同步包给客户端</li>
 * <li>登出：保存并从内存卸载玩家邮箱数据</li>
 * <li>tick：周期性全量保存（网络线程投递的任务自 O2-03 起统一走
 * {@code util.ServerTaskScheduler} 消费）</li>
 * </ul>
 * 在 {@code CommonProxy.preInit()} 中注册到 FML 事件总线。
 * <p>
 * 参照 {@code DailySignInHandler} 的事件分发模式。
 */
public class MailHandler {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /** tick 计数器（达到 {@link #TICK_SAVE_INTERVAL} 时做一次全量保存） */
    private int tickCounter = 0;
    /** 周期保存间隔（6000 tick = 5 分钟，防异常退出丢数据） */
    private static final int TICK_SAVE_INTERVAL = 6000;

    /** 登录未读邮件提醒延迟（毫秒，v1.7.8 用户确认：延迟 3 秒聊天框提醒 + 经验叮当声） */
    private static final long UNREAD_REMIND_DELAY_MS = 3000L;

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        UUID playerId = player.getUniqueID();
        MailManager manager = MailManager.INSTANCE;

        // 加载（或新建）数据，投递待发的首登/一次性奖励（内部有改动即落盘）
        boolean delivered;
        try {
            delivered = manager.deliverPendingRewards(playerId);
        } catch (IllegalStateException failure) {
            // A failed load is never cached. Don't sync an empty inbox or abort the FML login handshake.
            LOG.error("登录时无法处理玩家邮件，已跳过本次投递: " + playerId, failure);
            return;
        }
        try {
            delivered |= BlessingManager.INSTANCE.checkAndSend(player);
        } catch (IllegalStateException | IllegalArgumentException failure) {
            LOG.error("登录祝福投递失败，继续同步已有邮件: " + playerId, failure);
        }
        if (delivered) {
            player.addChatMessage(new ChatComponentText(EnumChatFormatting.GOLD + "你收到了新邮件，请到猫猫售货机查看！"));
        }
        // 推送完整数据给客户端，供邮件 GUI 渲染
        MailNetworkManager.sendSyncToClient(player, manager.getMailData(playerId));

        // v1.7.8：有未读邮件则延迟 3 秒聊天框提醒 + 经验叮当声（每次登录有未读都提醒）
        scheduleUnreadReminder(playerId);
    }

    /**
     * 延迟提醒未读邮件：复用 {@link LotteryHandler#scheduleDelayedTask}（主线程消费），
     * 延迟 {@link #UNREAD_REMIND_DELAY_MS} 后检查未读数（{@link MailData#getUnreadCount()}），
     * 有未读才提醒（与上方「本次新投递」提示互不影响）。
     * <p>
     * 延迟窗口内玩家可能已登出：按 UUID 重取在线实体，不在线静默跳过（不触碰离线数据）。
     */
    private void scheduleUnreadReminder(final UUID playerId) {
        final EntityPlayerMP actor = PlayerLookup.getOnlinePlayerByUuid(playerId);
        if (actor == null) return;
        LotteryHandler.scheduleDelayedTask(UNREAD_REMIND_DELAY_MS, () -> {
            try {
                EntityPlayerMP current = PlayerLookup.getOnlinePlayerByUuid(playerId);
                if (current != actor) return;
                int unread = MailManager.INSTANCE.getMailData(playerId)
                    .getUnreadCount();
                if (unread <= 0) return;
                current.addChatMessage(
                    new ChatComponentText(
                        EnumChatFormatting.GOLD + "[猫猫邮件]"
                            + EnumChatFormatting.RESET
                            + EnumChatFormatting.YELLOW
                            + " 你有 "
                            + unread
                            + " 封未读邮件，去猫猫售货机看看吧"));
                // 经验叮当声（先例 trade/v2/NekoNotificationScheduler）
                current.worldObj.playSoundAtEntity(current, "random.orb", 0.2F, 1.8F);
            } catch (Throwable t) {
                LOG.error("登录未读邮件提醒失败: {}", playerId, t);
            }
        });
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        // 保存并从内存卸载，避免离线玩家数据常驻
        MailNetworkManager.onDisconnect(event.player.getUniqueID());
        MailManager.INSTANCE.unloadMailData(event.player.getUniqueID());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        // 周期性全量保存（玩家数据 + 全局奖励表；网络线程投递的任务由 ServerTaskScheduler 统一消费）
        if (++tickCounter >= TICK_SAVE_INTERVAL) {
            tickCounter = 0;
            try {
                MailManager.INSTANCE.saveAll();
            } catch (Throwable t) {
                LOG.error("邮件周期保存失败", t);
            }
        }
    }
}

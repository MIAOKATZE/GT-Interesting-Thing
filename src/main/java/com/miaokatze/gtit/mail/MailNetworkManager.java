// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mail;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;

import com.miaokatze.gtit.lottery.LotteryHandler;
import com.miaokatze.gtit.util.PlayerLookup;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

/**
 * 邮件网络包管理器
 * <p>
 * 管理邮件相关的客户端-服务端通信（FML SimpleNetworkWrapper 模式）：
 * <ul>
 * <li>{@link MailSyncPacket}（id=0，S→C）：登录/投递/已读/领取/删除/互寄后的全量数据推送</li>
 * <li>{@link MailActionPacket}（id=1，C→S）：客户端已读/领取附件/删除/写邮件（compose）请求</li>
 * </ul>
 * 在 {@code CommonProxy.init()} 中调用 {@link #init()} 注册（双端都会执行，按 Side 注册方向）。
 * <p>
 * 参照 {@code SignInNetworkManager} 的通道注册模式。
 */
public class MailNetworkManager {

    private static SimpleNetworkWrapper channel;
    private static final String CHANNEL_NAME = "gtit_mail";
    private static boolean initialized = false;

    /** 包 ID：同步包（服务端→客户端） */
    private static final int ID_SYNC = 0;
    /** 包 ID：操作请求（客户端→服务端） */
    private static final int ID_ACTION = 1;

    /**
     * 注册网络通道与消息（幂等）
     */
    public static void init() {
        if (initialized) return;
        channel = NetworkRegistry.INSTANCE.newSimpleChannel(CHANNEL_NAME);
        channel.registerMessage(MailSyncPacket.Handler.class, MailSyncPacket.class, ID_SYNC, Side.CLIENT);
        channel.registerMessage(MailActionPacket.Handler.class, MailActionPacket.class, ID_ACTION, Side.SERVER);
        initialized = true;
    }

    /**
     * 客户端：向服务端发送邮件操作请求（GUI 已读/领取/删除按钮点击时调用）
     * <p>
     * 内部做侧检查，服务端构建 GUI 时误触不会发包。
     *
     * @param action 操作类型（{@link MailActionPacket#ACTION_READ} 等）
     * @param mailId 目标邮件 ID
     */
    public static void sendActionToServer(int action, String mailId) {
        if (!initialized || channel == null) return;
        if (FMLCommonHandler.instance()
            .getEffectiveSide() != Side.CLIENT) return;
        if (mailId == null || mailId.isEmpty()) return;
        channel.sendToServer(new MailActionPacket(action, mailId));
    }

    private static final long SYNC_COOLDOWN_MS = 250L;
    private static final Map<UUID, Long> nextSync = new ConcurrentHashMap<>();

    /** Coalesce a burst into one trailing snapshot. A scheduled slot is invalidated on logout. */
    public static void sendSyncToClient(EntityPlayerMP player, MailData data) {
        if (!initialized || channel == null || player == null) return;
        UUID id = player.getUniqueID();
        long now = System.currentTimeMillis();
        Long next = nextSync.get(id);
        if (next != null && next > now) {
            if (next == Long.MAX_VALUE) return;
            nextSync.put(id, Long.MAX_VALUE);
            LotteryHandler.scheduleDelayedTask(next - now, () -> {
                if (PlayerLookup.getOnlinePlayerByUuid(id) != player || !nextSync.remove(id, Long.MAX_VALUE)) return;
                sendSyncToClient(player, MailManager.INSTANCE.getMailData(id));
            });
            return;
        }
        nextSync.put(id, now + SYNC_COOLDOWN_MS);
        channel.sendTo(new MailSyncPacket(data), player);
    }

    static void onDisconnect(UUID id) {
        nextSync.remove(id);
    }

    /**
     * 客户端：向服务端发送写邮件请求（v1.7.6 G2② 写邮件页面发送按钮点击时调用）
     * <p>
     * 内部做侧检查，服务端构建 GUI 时误触不会发包。
     * 字段长度由服务端二次限长兜底（{@link MailActionPacket#MAX_RECIPIENT_LENGTH} 等），
     * 此处仅做 null 安全处理。
     *
     * @param recipientName 收件人名
     * @param title         标题（可为空，服务端有默认标题兜底）
     * @param content       正文（可含 \n 换行）
     * @param x/y/z/dim     触发机器坐标与维度（附件=机器输入槽物品定位）
     */
    public static void sendComposeToServer(String recipientName, String title, String content, int x, int y, int z,
        int dim) {
        if (!initialized || channel == null) return;
        if (FMLCommonHandler.instance()
            .getEffectiveSide() != Side.CLIENT) return;
        channel.sendToServer(new MailActionPacket(recipientName, title, content, x, y, z, dim));
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static SimpleNetworkWrapper getChannel() {
        return channel;
    }
}

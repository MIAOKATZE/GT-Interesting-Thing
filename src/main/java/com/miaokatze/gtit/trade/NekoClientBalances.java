// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 客户端钱包余额缓存（O2-B01）
 * <p>
 * 原先作为 {@code LotteryClientData.balances} 寄居在抽奖域客户端缓存中、
 * 由 trade 域的网络包跨域写入——O2-B01 余额通道自立（{@code WalletNetworkManager}，
 * 通道 {@code gtit_wallet}）后，缓存随通道迁入 trade 包，lottery 通道回归纯抽奖。
 * <p>
 * 写入方（均为 S→C，客户端主线程）：
 * <ul>
 * <li>{@code WalletBalancePacket}（余额轻量推送：脏标记节流冲刷/登录全量补推）</li>
 * <li>会话结束时由 {@code TerminalClientSession} 清空。抽奖包不再写入余额。</li>
 * </ul>
 * 读取方：抽奖页余额显示（{@code LotteryGui}）等客户端 GUI。
 * <p>
 * 服务端侧不会收到同步包，本类在服务端始终保持空数据（读到默认值 0，
 * 不影响服务端逻辑——钱包判定完全由 {@link NekoWalletManager} 在服务端权威执行）。
 */
public final class NekoClientBalances {

    /** 余额表（currencyId → 数量；volatile 引用供 GUI 线程无锁读取，写侧整表替换） */
    private static volatile Map<String, Integer> balances = new LinkedHashMap<>();

    private static java.lang.ref.WeakReference<Object> session;
    private static long revision;
    private static volatile String owner = "";

    public static String owner() {
        return owner;
    }

    static synchronized void receive(Object connection, String id, long sequence, Map<String, Integer> values) {
        if (session == null || session.get() != connection) {
            session = new java.lang.ref.WeakReference<>(connection);
            revision = 0;
        }
        if (sequence < revision || sequence == revision && revision != 0) return;
        revision = sequence;
        owner = id;
        updateBalances(values);
    }

    public static synchronized void resetSession() {
        session = null;
        revision = 0;
        owner = "";
        balances = new LinkedHashMap<>();
    }

    private NekoClientBalances() {}

    /**
     * 整表刷新余额维度（仅覆盖 balances，不动其他缓存）
     *
     * @param newBalances 钱包余额（currencyId → 数量；null 忽略）
     */
    public static synchronized void updateBalances(Map<String, Integer> newBalances) {
        if (newBalances != null) {
            balances = new LinkedHashMap<>(newBalances);
        }
    }

    /**
     * 指定货币的钱包余额（随同步包刷新；未同步前为 0）
     */
    public static int getBalance(String currencyId) {
        if (currencyId == null) return 0;
        Integer amount = balances.get(currencyId);
        return amount == null ? 0 : amount;
    }
}

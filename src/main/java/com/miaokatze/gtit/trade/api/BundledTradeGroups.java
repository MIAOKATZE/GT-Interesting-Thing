// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.trade.api;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.config.Config;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.trade.NekoTradeConfig;
import com.miaokatze.gtit.trade.preset.DefaultTradeSources;
import com.miaokatze.gtit.trade.v2.NekoTradeRegistryV2;

/**
 * Compatibility entry points only. DefaultTradeSources reads bundled groups and user overrides;
 * startup must never re-install jar defaults into player files.
 */
public final class BundledTradeGroups {

    private static final Logger LOG = LogManager.getLogger("gtit");

    public static final String BASE_GROUP_ID = DefaultTradeSources.BASE_ID;
    /** Persisted by existing integration receipts. These legacy values are also part of the GUI protocol. */
    public static final String UPDATE_TAG = "1.8.80";
    public static final String PROMPT_NONE = "";
    public static final String PROMPT_ASK = "ASK";
    public static final String PROMPT_FORCE = "FORCE";

    private BundledTradeGroups() {}

    /** Must precede client registry initialization, which can run before serverStarted in single player. */
    public static void prepareDefaultSuppression() {
        NekoTradeConfig.setDefaultTradesSuppressed(true);
    }

    public static void applyBundledGroups() {
        NekoTradeIntegrationAPI.removeRetiredGtmbGroup();
    }

    public static String getPromptState() {
        return PROMPT_NONE;
    }

    /** Only an explicit restore resets the override and publishes a successful registry reload. */
    public static boolean restoreDefaultGroup() {
        if (!DefaultContentConfig.loadDefaultTradeGroups()) return false;
        try {
            DefaultTradeSources.resetGroup(BASE_GROUP_ID);
            boolean refreshed = NekoTradeRegistryV2.reload();
            if (refreshed) com.miaokatze.gtit.trade.v2.NekoTradeNetworkManager.sendSyncToAll();
            return refreshed;
        } catch (java.io.IOException failure) {
            LOG.error("恢复默认贸易失败", failure);
            return false;
        }
    }

    /** No pending installation. Preserve legacy receipt validation, never rewrite the version. */
    public static void dismissDefaultGroupUpdate() {
        NekoTradeIntegrationAPI.GroupRecord.load(BASE_GROUP_ID);
    }

    public static void neverAskDefaultGroup() {
        Config.disableDefaultTradeUpdateNoticeAndSave();
        LOG.info("[TradeAPI] 玩家选择不再通知默认贸易组例行更新（配置 defaultTradeUpdateNotice=false 已写回）");
    }

    /** 标记当前更新标签已处理（覆盖通知"知道了"收束） */
    public static void markUpdateTagHandled() {
        NekoTradeIntegrationAPI.GroupRecord record = NekoTradeIntegrationAPI.GroupRecord.load(BASE_GROUP_ID);
        if (record == null) return;
        record.handledUpdateTag = UPDATE_TAG;
        record.save();
        LOG.info("[TradeAPI] 更新标签 {} 已处理", UPDATE_TAG);
    }

    /**
     * 点分段版本号比较（"1.8.16" &lt; "1.8.17"；null/空按 0 处理；非数字段按 0）
     *
     * @return 负数 a&lt;b，0 相等，正数 a&gt;b
     */
    static int compareVersions(String a, String b) {
        int[] pa = parseVersion(a);
        int[] pb = parseVersion(b);
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? pa[i] : 0;
            int vb = i < pb.length ? pb[i] : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int[] parseVersion(String v) {
        if (v == null || v.isEmpty()) return new int[] { 0 };
        String[] parts = v.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }
}

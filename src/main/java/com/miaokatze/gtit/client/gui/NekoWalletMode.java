// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import com.cleanroommc.modularui.api.drawable.IKey;

/** 钱包归属由服务端同步。 */
public enum NekoWalletMode {

    /** 个人钱包 - 仅消费玩家个人余额（无团队或 GTNHLib 不可用时使用） */
    PERSONAL("personal"),

    /** 团队钱包 - 消费团队共享余额（通过 NekoWalletManager 自动路由，GTNHLib Teams API 对接） */
    TEAM("team");

    /** 钱包模式的内部标识名 */
    private final String mode;

    NekoWalletMode(String mode) {
        this.mode = mode;
    }

    /**
     * 获取钱包模式的本地化名称
     * <p>
     * 本地化 key 格式：{@code gtit.gui.display_wallet_<mode>}
     *
     * @return 本地化后的钱包模式名称
     */
    public String getLocalizedName() {
        return IKey.lang("gtit.gui.display_wallet_" + this.mode)
            .toString();
    }
}

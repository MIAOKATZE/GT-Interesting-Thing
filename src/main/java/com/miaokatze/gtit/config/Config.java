// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.config;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * 模组配置管理类
 * 负责读取和保存模组的配置文件 (config/gtit.cfg)
 */
public class Config {

    // GregTech 元机器实体 (MTE) ID 分配的偏移量。
    // 注意：基准值 (BASE) 已在 MetaTileEntityID.java 中硬编码为 14600，以便按类型分段管理 ID。
    // 此配置仅用于在基准值基础上进行微调。
    public static int metaIdOffset = 0;

    // O2-01: 成就系统骨架总开关（v1.6.5 未完成——网络消息未注册、Trigger 钩子零调用）。
    // 默认 false：关闭成就网络包/BQ 桥接/成就管理器三处初始化，消除启动误导日志与误接线面；
    // 为 LongPlan M4 决策（补全或移除成就系统）留护栏。
    public static boolean enableAchievements = false;

    // E4a: 内置基础贸易组开关。
    // true 且 jar 内 assets/gtit/bqtrades/ 基础组资产可用时，注册内置基础贸易组
    // 并抑制旧 42 条默认交易的注入（getDefaultTrades 保留为资产缺失时的兜底）；
    // false 或资产缺失时沿用旧默认交易。
    public static boolean enhancedDefaultTrades = true;

    /** 配置文件引用（synchronizeConfiguration 时保存，供运行期写回配置项） */
    private static File configFileRef;

    /** 默认贸易组同步询问（v1.8.17）：true=版本更新且玩家改过默认条目时弹"是否复原"；升自更新标签之前的强制询问不受此项控制 */
    public static boolean defaultTradeUpdateNotice = true;

    // 钓鱼附赠：玩家每次成功钓到鱼后，服务端掷概率额外发放猫猫币（见 MixinEntityFishHook）。
    // 量纲：百分比 0-100，0=禁用；两项独立配置。
    // 语义：每次成功钓鱼先掷闪烁猫猫币概率，未中再掷普通猫猫币概率。
    public static double fishingNekoCoinChance = 10.0;
    public static double fishingShimmeringNekoCoinChance = 2.0;

    // 猫猫次元口袋「短效通道」每批可穿的「(元件, 通道) 对」数（R9 的"一次"窄口径）。
    // 语义与 ME-IO 端口的轮转一致：外层绑定序、内层 typeId 轮转，一秒一拍、共 30 拍；
    // 1 = 每拍只服务一对（最公平），调大即换吞吐。瞬时通道不受此项约束（一次穿完）。
    public static int pocketChannelPairsPerSecond = 1;

    /**
     * 同步配置文件
     * 从磁盘读取配置并更新静态变量，如果配置有变动则自动保存
     * 
     * @param configFile 配置文件对象
     */
    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);
        configFileRef = configFile;

        metaIdOffset = configuration.getInt(
            "metaIdOffset",
            Configuration.CATEGORY_GENERAL,
            metaIdOffset,
            -5000,
            5000,
            "应用于 MTE ID 基准值的偏移量 (用于预留 ID 区间)");

        enableAchievements = configuration.getBoolean(
            "enableAchievements",
            Configuration.CATEGORY_GENERAL,
            false,
            "是否启用成就系统骨架 (v1.6.5 未完成, 默认关闭; 关闭时跳过成就网络包/BQ 桥接/成就管理器初始化)");

        enhancedDefaultTrades = configuration.getBoolean(
            "enhancedDefaultTrades",
            Configuration.CATEGORY_GENERAL,
            true,
            "是否用内置基础贸易组替换旧 42 条默认交易 (资产缺失时自动回落旧默认)");

        defaultTradeUpdateNotice = configuration.getBoolean(
            "defaultTradeUpdateNotice",
            Configuration.CATEGORY_GENERAL,
            true,
            "默认贸易组更新通知 (v1.8.17): 版本更新且玩家改动过默认贸易条目时, 打开猫猫贸易机弹框询问是否复原; false=不弹框保持现状。升自更新标签之前的强制同步询问不受此项控制");

        fishingNekoCoinChance = configuration
            .get(
                Configuration.CATEGORY_GENERAL,
                "fishingNekoCoinChance",
                fishingNekoCoinChance,
                "每次成功钓到鱼后服务端额外附赠普通猫猫币的概率 (百分比 0-100, 0=禁用; 每次成功钓鱼先掷闪烁猫猫币, 未中再掷普通猫猫币)",
                0.0D,
                100.0D)
            .getDouble(fishingNekoCoinChance);

        fishingShimmeringNekoCoinChance = configuration
            .get(
                Configuration.CATEGORY_GENERAL,
                "fishingShimmeringNekoCoinChance",
                fishingShimmeringNekoCoinChance,
                "每次成功钓到鱼后服务端额外附赠闪烁猫猫币的概率 (百分比 0-100, 0=禁用; 每次成功钓鱼先掷闪烁猫猫币, 未中再掷普通猫猫币)",
                0.0D,
                100.0D)
            .getDouble(fishingShimmeringNekoCoinChance);

        pocketChannelPairsPerSecond = configuration.getInt(
            "pocketChannelPairsPerSecond",
            Configuration.CATEGORY_GENERAL,
            pocketChannelPairsPerSecond,
            1,
            64,
            "猫猫次元口袋「短效通道」每批可穿的 (元件, 通道) 对数 (1=每拍只服务一对最公平, 调大换吞吐; 瞬时通道一次穿完不受此项约束)");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    /**
     * 关闭默认贸易组更新通知并写回配置文件（v1.8.18）
     * <p>
     * "不再提醒"按钮的持久化路径（用户口径：普通的不再提醒就是配置关闭更新通知）——
     * 与配置文件中 defaultTradeUpdateNotice=false 完全等效，玩家选择后跨版本生效。
     * 仅服务端调用（弹框动作在服务端执行，写的是本端配置文件）。
     */
    public static synchronized void disableDefaultTradeUpdateNoticeAndSave() {
        defaultTradeUpdateNotice = false;
        try {
            if (configFileRef == null) return;
            Configuration configuration = new Configuration(configFileRef);
            configuration
                .get(
                    Configuration.CATEGORY_GENERAL,
                    "defaultTradeUpdateNotice",
                    false,
                    "默认贸易组更新通知 (v1.8.17): 版本更新且玩家改动过默认贸易条目时, 打开猫猫贸易机弹框询问是否复原; false=不弹框保持现状。升自更新标签之前的强制同步询问不受此项控制")
                .set(false);
            configuration.save();
        } catch (Exception e) {
            // 写回失败不阻断弹框流程：内存值已生效，重启后恢复配置原值
        }
    }
}

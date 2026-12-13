// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.main;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import com.miaokatze.gtit.Tags;
import com.miaokatze.gtit.client.gui.NekoWidgetThemes;
import com.miaokatze.gtit.command.GTITGiftCommand;
import com.miaokatze.gtit.common.items.infinitycell.InfinityCellHandler;
import com.miaokatze.gtit.common.items.infinitycell.StorageManager;
import com.miaokatze.gtit.common.items.pocket.PocketPanelBridge;
import com.miaokatze.gtit.common.items.terminal.TerminalGuiBridge;
import com.miaokatze.gtit.common.loot.LootRegistrar;
import com.miaokatze.gtit.common.machine.v2.VendingGuiBridge;
import com.miaokatze.gtit.config.Config;
import com.miaokatze.gtit.config.GiftConfig;
import com.miaokatze.gtit.config.MuteConfig;
import com.miaokatze.gtit.crossmod.bq.BqCompat;
import com.miaokatze.gtit.crossmod.miaogtnh.MiaoGtnhHost;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.event.PlayerLoginHandler;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.terminal.NekoRemoteVendingGui;
import com.miaokatze.gtit.gui.vm.NekoVMGuiV2;
import com.miaokatze.gtit.loader.ItemLoader;
import com.miaokatze.gtit.loader.MachineLoader;
import com.miaokatze.gtit.recipe.GTITRecipes;
import com.miaokatze.gtit.register.CreativeTabManager;
import com.miaokatze.gtit.register.TextureManager;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.NekoWalletManager;
import com.miaokatze.gtit.trade.TeamDataProvider;
import com.miaokatze.gtit.trade.api.BundledTradeGroups;
import com.miaokatze.gtit.trade.api.NekoTradeIntegrationAPI;
import com.miaokatze.gtit.trade.v2.NekoTradeRegistryV2;
import com.miaokatze.miaokatzecore.api.recipe.RecipeRegistration;

import appeng.api.AEApi;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLInterModComms;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.event.FMLServerStoppingEvent;
import gregtech.api.GregTechAPI;

/**
 * 通用代理类
 * 处理服务端和客户端共有的逻辑，如配置加载、机器注册、创造模式物品栏初始化等。
 */
public class CommonProxy {

    /**
     * 预初始化阶段 (PreInit)
     * 在此阶段读取配置文件，扩展Baubles戒指栏，并将机器注册任务添加到 GregTech 的处理队列中。
     */
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());
        com.miaokatze.gtit.config.DefaultContentConfig.init(event.getModConfigurationDirectory());
        // Recover a previous preset transaction before any page migration or default-content writes.
        com.miaokatze.gtit.trade.preset.TradePresetManager.recoverPendingChanges();
        TestLabBootstrap.initialize(event);

        // E4a: BQ 存在性反射探测（BqCompat 无任何 BQ 类型引用，缺席时静默降级）
        BqCompat.detect();

        GTInterestingThing.LOG.info("GTInterestingThing 开始初始化 (版本: " + Tags.VERSION + ")");

        // 强制加载 TextureManager，确保自定义材质在纹理缝合前注册到 GregTechAPI.sGTBlockIconload
        try {
            Class.forName(TextureManager.class.getName());
            GTInterestingThing.LOG.info("[0/3] TextureManager 已加载，自定义材质图标已注册");
        } catch (ClassNotFoundException e) {
            GTInterestingThing.LOG.error("[0/3] TextureManager 加载失败", e);
        }

        // 强制加载 NekoWidgetThemes，确保 WidgetThemeKey 在 DefaultTheme.initialize() 懒加载前注册
        // 否则 V2 GUI 首次打开时才触发 NekoWidgetThemes.<clinit>，此时 DefaultTheme 已初始化完成，
        // 新注册的 key 不会被纳入已存在的主题映射，导致 getWidgetTheme(key) 返回 null，widgetTheme 为 null，
        // Widget.getActiveWidgetTheme() 抛 NPE 崩溃。
        try {
            Class.forName(NekoWidgetThemes.class.getName());
            GTInterestingThing.LOG.info("[0/3] NekoWidgetThemes 已加载，Widget 主题已注册");
        } catch (ClassNotFoundException e) {
            GTInterestingThing.LOG.error("[0/3] NekoWidgetThemes 加载失败", e);
        }

        // 扩展 Baubles 戒指栏到 10 个
        expandBaublesRingSlots();

        // 注册物品
        GTInterestingThing.LOG.info("[0/3] 开始注册物品...");
        try {
            ItemLoader.initItems();
            GTInterestingThing.LOG.info("[0/3] 物品注册完成。");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 物品注册过程中发生严重错误，请检查日志", t);
        }

        // 初始化新手宝箱配置
        // B2-13：对齐邻侧 DailySignInConfig 的防御写法——吞异常后 GiftConfig 静态集合
        // 走声明期默认值，不应让配置解析失败中断整个 preInit
        try {
            GiftConfig.init();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 新手宝箱配置初始化失败", t);
        }

        // v1.7.0：初始化签到奖励配置（DailySignInConfig.CONFIG_PATH = config/gtit/signin/daily_signin.json，缺失时生成默认）
        try {
            com.miaokatze.gtit.signin.DailySignInConfig.init();
            GTInterestingThing.LOG.info("[0/3] 签到奖励配置已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 签到奖励配置初始化失败", t);
        }

        // v1.7.6 G2③：初始化在线时长奖励配置
        // （OnlineTimeConfig.CONFIG_PATH = config/gtit/signin/online_time_config.json，缺省 30min/2h/5h）
        try {
            com.miaokatze.gtit.signin.OnlineTimeConfig.init();
            GTInterestingThing.LOG.info("[0/3] 在线时长奖励配置已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 在线时长奖励配置初始化失败", t);
        }

        // v1.7.6 G5：初始化自动祝福邮件配置（BlessingConfig.CONFIG_PATH = config/gtit/mail/blessing_config.json，缺失时生成默认节日表+生日模板）
        // 注：默认配置仅写字币 ID 字符串，物品解析在发送时进行，故 preInit 阶段调用安全
        try {
            com.miaokatze.gtit.mail.BlessingConfig.init();
            GTInterestingThing.LOG.info("[0/3] 自动祝福邮件配置已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 自动祝福邮件配置初始化失败", t);
        }

        // 初始化机器工作音效静音配置
        // B2-13：同上防御——MuteConfig 静态布尔走默认值，不中断 preInit
        try {
            MuteConfig.init();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 机器工作音效静音配置初始化失败", t);
        }

        // 注册事件处理器
        // B2-13：注册失败仅损失登录礼包+指环刷新（降级可接受），不中断 preInit
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new PlayerLoginHandler());
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 玩家登录事件处理器注册失败（首登礼包/指环刷新将不可用）", t);
        }

        // O2-03：注册服务器主线程任务调度器（网络线程→主线程任务统一队列，
        // 邮件/抽奖/签到/交易编辑四链路网络包处理器共用，收编三份同构队列）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(com.miaokatze.gtit.util.ServerTaskScheduler.INSTANCE);
            GTInterestingThing.LOG.info("[0/3] 服务器主线程任务调度器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 服务器主线程任务调度器注册失败", t);
        }

        // === v1.6.0 骨架：签到事件监听器注册 ===
        // TODO: v1.6.3 启用
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new com.miaokatze.gtit.signin.DailySignInHandler());
            GTInterestingThing.LOG.info("[0/3] 签到事件监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 签到事件监听器注册失败", t);
        }

        // v1.6.28: 注册冷却完毕通知调度器（服务端 tick 事件，检查冷却结束并团队播报）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(com.miaokatze.gtit.trade.v2.NekoNotificationScheduler.INSTANCE);
            if (TeamDataProvider.isAvailable()) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS
                    .register(new com.miaokatze.gtit.trade.v2.TeamHistoryEvents());
            }
            GTInterestingThing.LOG.info("[NekoNotify] 冷却完毕通知调度器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[NekoNotify] 冷却完毕通知调度器注册失败", t);
        }

        // v1.8.22: 旧无限元件迁移提醒（AE2 非 @Mod 必需依赖，缺席时整块跳过）
        try {
            if (cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) {
                FMLCommonHandler.instance()
                    .bus()
                    .register(com.miaokatze.gtit.common.items.infinitycell.LegacyCellReminderScheduler.INSTANCE);
                GTInterestingThing.LOG.info("[LegacyCellRemind] 旧无限元件迁移提醒已注册");
            }
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[LegacyCellRemind] 旧无限元件迁移提醒注册失败", t);
        }

        // v1.7.1: 注册抽奖事件监听器（登录预载/登出落盘/抽奖任务队列/周期保存）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new com.miaokatze.gtit.lottery.LotteryHandler());
            GTInterestingThing.LOG.info("[0/3] 抽奖事件监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 抽奖事件监听器注册失败", t);
        }

        // v1.7.2: 注册邮件事件监听器（登录投递奖励/登出落盘/操作任务队列/周期保存）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new com.miaokatze.gtit.mail.MailHandler());
            GTInterestingThing.LOG.info("[0/3] 邮件事件监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 邮件事件监听器注册失败", t);
        }

        // BUG B1 修复：注册猫猫币钱包事件监听器（登出卸载/脏钱包周期落盘/余额推送节流冲刷）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new com.miaokatze.gtit.trade.NekoWalletHandler());
            GTInterestingThing.LOG.info("[0/3] 猫猫币钱包事件监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 猫猫币钱包事件监听器注册失败", t);
        }

        // 猫猫次元口袋：服务端内存状态的生命周期挂钩（玩家离线 → 会话落盘 + 通道条目摘除；
        // 停服复位见 serverStopping）。缺它则 PocketChannelManager 承诺的"防跨存档残留通道"落空（R57c④）。
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(com.miaokatze.gtit.common.items.pocket.PocketLifecycleHandler.INSTANCE);
            GTInterestingThing.LOG.info("[0/3] 猫猫次元口袋生命周期监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 猫猫次元口袋生命周期监听器注册失败（通道状态可能跨存档残留）", t);
        }

        // 穿戴口袋 Alt + 空手右击：双端注册 C2S；客户端 MouseEvent 监听只经 ClientProxy 安装。
        try {
            com.miaokatze.gtit.common.items.pocket.PocketWornTapHandler.initNetwork();
            GTInterestingThing.LOG.info("[0/3] 猫猫次元口袋穿戴抽液网络已注册（Alt + 空手右击）");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 猫猫次元口袋穿戴抽液网络注册失败（Alt + 空手右击抽液不会生效）", t);
        }

        // v1.7.0 目标 5: 注册交易配置同步监听器（登录时向客户端推送服务端交易/标签页配置）
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(new com.miaokatze.gtit.trade.v2.NekoTradeSyncHandler());
            GTInterestingThing.LOG.info("[0/3] 交易配置同步监听器已注册");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[0/3] 交易配置同步监听器注册失败", t);
        }

        // 定义机器注册任务
        Runnable registerRunnable = () -> {
            GTInterestingThing.LOG.info("[1/3] 开始执行机器注册流程...");
            try {
                MachineLoader.initMachines();
                GTInterestingThing.LOG.info("[1/3] 机器注册流程执行完毕。");
            } catch (Throwable t) {
                GTInterestingThing.LOG.error("[1/3] 机器注册过程中发生严重错误，请检查日志", t);
            }
        };

        // v1.6.34 方案 B3：将机器注册任务添加到 GregTech 的 sAfterGTPreload 队列
        // sAfterGTPreload 在 GregTechAPI 中静态初始化为 ArrayList，永不为 null，无需 null 检查
        //
        // 方案 B3 决策（v1.6.34，对齐 GTSR v1.7.22 / GTSWN v1.5.19）：
        // @Mod 改为 required-before:gregtech，确保 GTIT preInit 在 GT preInit 之前执行
        // 机器注册 Runnable 在 GTIT preInit 时加入 sAfterGTPreload 队列
        // GT preInit 末尾（GTMod.java:342-344）消费队列，执行 MachineLoader.initMachines()
        //
        // 时序分析（三队列可行性，含 v1.6.33 方案 D 懒加载后的重新评估）：
        // - sAfterGTPreload（PreInit 末尾）：✓ 构造函数检查通过（sPostloadStarted=false）
        // 懒加载后 <clinit> 不再访问 casingBlock → 本方案（v1.6.34）
        // MTE 注册时机早于 GT5U Init 阶段，GT5U Init 的 registerUnificationEntries 等会正常处理 GTIT MTE
        // - sAfterGTLoad（Init 末尾，v1.6.33 方案 D）：构造函数检查通过，懒加载 <clinit> 安全
        // 但 MTE 错过 GT5U Init 阶段的 registerUnificationEntries / GTItemIterator 等统一处理
        // 导致其他 mod 依赖 OreDict 统一的配方极个别丢失 → v1.6.34 弃用
        // - sAfterGTPostload（PostInit 末尾）：构造函数检查失败（sPostloadStarted=true）→ 不可用
        //
        // 懒加载关键（v1.6.33 引入，v1.6.34 保留）：MTENekoVendingMachineV2.NEKO_STRUCTURE_DEFINITION
        // 不再 static final 直接初始化，改为 getStructureDefinition() 首次调用时构建（运行时，casingBlock 必然就绪）
        // VM mod 的 after:vendingmachine 依赖确保 VM preInit（casingBlock 初始化）在 GTIT preInit 之前完成
        try {
            int before = GregTechAPI.sAfterGTPreload.size();
            GregTechAPI.sAfterGTPreload.add(registerRunnable);
            int after = GregTechAPI.sAfterGTPreload.size();
            GTInterestingThing.LOG.info("[1/3] 已将机器注册任务加入 GregTech PreInit 队列 (队列大小: " + before + " -> " + after + ")");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("无法将注册任务添加到 GregTech 队列", t);
        }
    }

    /**
     * 扩展 Baubles 戒指栏到 10 个
     * 使用 Baubles-Expanded 的 API，在 PREINIT 阶段调用
     */
    private void expandBaublesRingSlots() {
        try {
            boolean result = baubles.api.expanded.BaubleExpandedSlots.tryAssignSlotsUpToMinimum("ring", 10);
            if (result) {
                GTInterestingThing.LOG.info("Baubles 戒指栏已扩展到 10 个槽位");
            } else {
                GTInterestingThing.LOG.warn("Baubles 戒指栏扩展失败，尝试 INIT 阶段覆盖");
            }
        } catch (NoClassDefFoundError e) {
            GTInterestingThing.LOG.warn("Baubles-Expanded API 不可用，戒指栏扩展已跳过");
        } catch (Exception e) {
            GTInterestingThing.LOG.error("扩展 Baubles 戒指栏时发生错误", e);
        }
    }

    /**
     * INIT 阶段：使用 overrideSlots 确保正确的槽位顺序
     * 保留所有原有槽位类型，只将 ring 扩展到 10 个并连续排列
     */
    private void ensureBaublesRingSlots() {
        try {
            java.util.List<String> newSlots = new java.util.ArrayList<>();
            boolean ringsAdded = false;

            // 遍历当前槽位，保留非ring类型，ring位置扩展到10个
            for (int i = 0; i < baubles.api.expanded.BaubleExpandedSlots.slotsCurrentlyUsed(); i++) {
                String type = baubles.api.expanded.BaubleExpandedSlots.getSlotType(i);
                if ("ring".equals(type) && !ringsAdded) {
                    // 在第一个ring位置插入10个ring槽位
                    for (int j = 0; j < 10; j++) {
                        newSlots.add("ring");
                    }
                    ringsAdded = true;
                } else if (!"ring".equals(type)) {
                    newSlots.add(type);
                }
                // 后续的ring槽位跳过（已被10个替换）
            }

            if (!ringsAdded) {
                // 如果没有ring槽位，在amulet后添加
                int amuletIndex = newSlots.indexOf("amulet");
                if (amuletIndex >= 0) {
                    for (int j = 0; j < 10; j++) {
                        newSlots.add(amuletIndex + 1 + j, "ring");
                    }
                } else {
                    newSlots.add(0, "amulet");
                    for (int j = 0; j < 10; j++) {
                        newSlots.add("ring");
                    }
                    newSlots.add("belt");
                }
            }

            baubles.api.expanded.BaubleExpandedSlots.overrideSlots(newSlots.toArray(new String[0]));
            GTInterestingThing.LOG.info("Baubles 槽位已设置: " + newSlots);
        } catch (NoClassDefFoundError e) {
            GTInterestingThing.LOG.warn("Baubles-Expanded API 不可用，戒指栏扩展已跳过");
        } catch (Exception e) {
            GTInterestingThing.LOG.error("确保戒指栏扩展时发生错误", e);
        }
    }

    /**
     * 初始化阶段 (Init)
     */
    @SuppressWarnings({ "unused" })
    public void init(FMLInitializationEvent event) {
        com.miaokatze.gtit.gift.ui.GiftGuiFactory.init();
        com.miaokatze.gtit.trade.preset.ui.TradePresetUI.init();
        com.miaokatze.gtit.trade.preset.ui.TradePresetAccessHandler.install();
        FMLCommonHandler.instance()
            .bus()
            .register(com.miaokatze.gtit.gift.GiftService.INSTANCE);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(com.miaokatze.gtit.gift.GiftService.INSTANCE);
        // 确保 Baubles 戒指栏扩展（防止被 BaublesConfig 覆盖）
        ensureBaublesRingSlots();

        // ★R100 片 F（架构解耦）：口袋主面板的 gui 侧实现注入 —— common 侧 ItemNekoDimensionPocket
        // 不再静态 import gui.pocket，buildUI 经 PocketPanelBridge 委托。★必须双端注册：
        // IGuiHolder.buildUI 在服务端也要构建面板树（MUI2 双端同步），而本方法在专用服上同样执行
        // （ClientProxy.init 首行 super.init 已带上），两侧同享这一次注册。
        PocketPanelBridge.register(NekoPocketPanel::build);
        // The item-hosted terminal also builds its MUI sync tree on both physical sides.
        TerminalGuiBridge.registerPanel(NekoRemoteVendingGui::build);

        // v1.8.56 修复专用服打不开猫猫机 GUI：GT5U buildUI final 链双端构建 MUI2 面板树、
        // getGui 服务端亦触达（专用服日志实证），注册必须双端（对齐上方 PocketPanelBridge 范式；
        // v1.8.45~v1.8.55 只在 ClientProxy 注册 ⇒ 物理专用服工厂恒 null，右键即抛
        // IllegalStateException、被 GT5U 右键守卫吞成不开屏）。
        VendingGuiBridge.register(NekoVMGuiV2::new);

        // 注册猫猫币团队数据到 GTNHLib Teams
        // O2-04：Teams 探测/注册/降级日志统一走 TeamDataProvider 门面（不可用时统一回退个人模式）
        TeamDataProvider.registerTeamData();

        // 注册箱子战利品；ServerStarted 再补齐被整合包后置覆盖的池。
        LootRegistrar.init();

        GTInterestingThing.LOG.info("[2/3] 开始初始化创造模式物品栏...");

        CreativeTabManager.initCreativeTab();
        GTInterestingThing.LOG.info(
            "[2/3] 创造模式物品栏初始化完成，当前包含 " + CreativeTabManager.getItemsToAdd()
                .size() + " 个物品。");

        // === v1.6.0 骨架：网络包初始化 ===
        // TODO: v1.6.3~v1.6.5 启用
        try {
            com.miaokatze.gtit.signin.SignInNetworkManager.init();
            GTInterestingThing.LOG.info("[2/3] 签到网络包已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 签到网络包初始化失败", t);
        }
        // v1.7.1: 抽奖网络包（同步/请求/结果三通道）
        try {
            com.miaokatze.gtit.lottery.LotteryNetworkManager.init();
            GTInterestingThing.LOG.info("[2/3] 抽奖网络包已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 抽奖网络包初始化失败", t);
        }
        // O2-B01: 钱包余额通道自立（trade 域专用通道 gtit_wallet，余额推送不再借道抽奖通道）
        try {
            com.miaokatze.gtit.trade.WalletNetworkManager.init();
            GTInterestingThing.LOG.info("[2/3] 钱包余额网络包已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 钱包余额网络包初始化失败", t);
        }
        // O2-01: 成就骨架配置开关（默认 false）——关闭时跳过初始化，不再打印误导性"已初始化"日志
        if (Config.enableAchievements) {
            try {
                com.miaokatze.gtit.achievement.AchievementNetwork.init();
                GTInterestingThing.LOG.info("[2/3] 成就网络包已初始化");
            } catch (Throwable t) {
                GTInterestingThing.LOG.error("[2/3] 成就网络包初始化失败", t);
            }
        } else {
            GTInterestingThing.LOG.info("[2/3] 成就网络包已跳过（enableAchievements=false，未启用）");
        }
        // v1.7.2: 邮件网络包（同步/操作双通道）
        try {
            com.miaokatze.gtit.mail.MailNetworkManager.init();
            GTInterestingThing.LOG.info("[2/3] 邮件网络包已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 邮件网络包初始化失败", t);
        }
        // v1.7.0 目标 4: 编辑模式网络包（C→S 编辑操作）+ 编辑模式管理器（玩家登出自动清理）
        try {
            com.miaokatze.gtit.trade.v2.NekoEditNetworkManager.init();
            com.miaokatze.gtit.trade.v2.NekoEditModeManager.init();
            GTInterestingThing.LOG.info("[2/3] 编辑模式网络包与管理器已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 编辑模式网络包初始化失败", t);
        }
        // v1.7.0 目标 5: 交易配置网络包（S→C 交易/标签页配置全量同步）
        try {
            com.miaokatze.gtit.trade.v2.NekoTradeNetworkManager.init();
            GTInterestingThing.LOG.info("[2/3] 交易配置同步网络包已初始化");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 交易配置同步网络包初始化失败", t);
        }
        // Terminal T1: 管理终端网络包（打开/动作请求/结果回显/数据推送四通道）
        // v1.8.2 专用服静默化（门控在调用点，依 wiki client-class-contamination 案例 C：
        // 类链接期解析整类方法体引用——若在专用服调用 init()，TerminalNetworkManager 类
        // 本身的链接就会触达 Handler 链，in-method 门控来不及拦）：物理专用服务器根本
        // 不调用 init()，TerminalNetworkManager 及其 Handler 类零类加载；init() 内部
        // 同款门控保留为纵深防御。仅物理客户端打"已初始化"
        if (cpw.mods.fml.common.FMLCommonHandler.instance()
            .getSide() == cpw.mods.fml.relauncher.Side.SERVER) {
            GTInterestingThing.LOG.info("[terminal] 物理专用服务器：管理终端仅单机可用，跳过注册");
        } else {
            try {
                if (com.miaokatze.gtit.terminal.TerminalNetworkManager.init()) {
                    GTInterestingThing.LOG.info("[2/3] 管理终端网络包已初始化");
                }
            } catch (Throwable t) {
                GTInterestingThing.LOG.error("[2/3] 管理终端网络包初始化失败", t);
            }
        }
        // v1.9.0: 周目系统网络通道（S→C 四包；物理专用服务器由 ReincarnationNetwork.init()
        // 内联侧门控拒绝注册并跳过，与周目物品/配方门控同口径，返回 false 时不打"已初始化"）
        try {
            // v1.9.0 冒烟修正（20260909 R1/R2）：实体注册自带物理侧门控与"拒绝注册（实体）"
            // 日志，必须独立于网络门控调用——嵌在 init() 成功分支内会让专用服上实体拒绝
            // 标记结构性不可达。try 亦独立：单点失败不吞另一类的拒绝/初始化证据
            com.miaokatze.gtit.reincarnation.entity.ReincarnationEntities.register();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 周目系统实体注册失败", t);
        }
        try {
            if (com.miaokatze.gtit.reincarnation.network.ReincarnationNetwork.init()) {
                GTInterestingThing.LOG.info("[2/3] 周目系统网络包已初始化");
                // v1.9.0 S4: 服务端编排器安装（登录判定/倒计时/奖励/飞升编排/确认钩子注入）。
                // 仅功能可用（物理客户端门控通过）时装：专用服上周目物品/配方/实体均缺席
                com.miaokatze.gtit.reincarnation.handler.ReincarnationHandler.install();
                GTInterestingThing.LOG.info("[2/3] 周目系统服务端编排器已接线");
            }
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[2/3] 周目系统网络包初始化失败", t);
        }
    }

    /**
     * 后初始化阶段 (PostInit)
     */
    @SuppressWarnings({ "unused" })
    public void postInit(FMLPostInitializationEvent event) {
        RecipeRegistration.register("gtit", () -> {
            GTInterestingThing.LOG.info("[3/3] 开始注册配方...");
            GTITRecipes.init();
            GTInterestingThing.LOG.info("[3/3] 配方注册完成。");
        });

        // 初始化猫猫币货币注册表（物品在此阶段已全部注册完成）
        // 原因：之前因 getTooltip() NPE 崩溃而临时禁用，现 @SkipGenerateDescription 已修复根因
        try {
            NekoCurrencyRegistrar.init();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] 猫猫币注册失败", t);
        }

        // E4a: 内置基础贸易组预探测——base 资产可用时抑制旧 42 条默认注入。
        // 必须先于 NekoPageRegistry/NekoTradeRegistryV2 的客户端初始化执行：
        // 单人存档下 postInit 的 initializeClient 会触发 NekoTradeConfig.init() 的
        // 默认文件生成（早于 serverStarted），抑制标志在此前置设置才来得及生效。
        try {
            BundledTradeGroups.prepareDefaultSuppression();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] 内置基础贸易组预探测失败（回落旧默认交易）", t);
        }

        // 初始化标签页注册表
        // 原因：必须在 postInit 阶段初始化，确保专用服务器客户端也能加载
        // （FMLServerStartedEvent 不会在专用服务器客户端触发）
        // NekoPageRegistry: 加载标签页配置（V2 引用，安全）
        // V1 的 NekoTradeRegistry.initializeClient() 已移除（V1 反射注入 VM TradeDatabase 的逻辑不再需要）
        try {
            NekoPageRegistry.initialize();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] 猫猫售货机标签页初始化失败", t);
        }

        // 初始化 V2 交易注册表（客户端）
        // V2 交易系统是完全独立的实现，为新版猫猫售货机 V2 提供交易数据
        // 在 postInit 阶段调用，确保专用服务器客户端也能加载交易配置
        // V1 的 NekoTradeRegistry 和 BqEventBridge 已移除，V2 使用自己的 NekoBqBridge
        try {
            NekoTradeRegistryV2.initializeClient();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] V2 猫猫售货机交易映射客户端初始化失败", t);
        }

        // 注册 V2 BQ 桥接器（V2 独立于 VM 的 BqAdapter，直接对接 BQ API）
        // 解决两个问题：
        // 1. NekoBqBridge.init() 从未被调用导致 bqLoaded 永远为 false，所有 BQ 检查走安全回退返回 true（不锁定）
        // 2. V2 缺少 BQ 事件监听器导致无任务完成事件同步和玩家登录跨会话状态同步
        try {
            com.miaokatze.gtit.trade.v2.NekoBqBridge.register();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] V2 NekoBqBridge 注册失败", t);
        }

        try {
            com.miaokatze.gtit.gift.GiftRegistry.INSTANCE.init(
                cpw.mods.fml.common.Loader.instance()
                    .getConfigDir()
                    .toPath()
                    .resolve("gtit/gifts.json"));
            com.miaokatze.gtit.gift.GiftBqBridge.register();
        } catch (Exception failure) {
            GTInterestingThing.LOG.error("礼包定义载入失败，保留文件并暂停礼包发放", failure);
        }

        // 注册 AE2 Infinity Cell Handler
        try {
            AEApi.instance()
                .registries()
                .cell()
                .addCellHandler(new InfinityCellHandler());
            GTInterestingThing.LOG.info("[3/3] AE2 Infinity Cell Handler 注册完成。");
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("[3/3] AE2 Infinity Cell Handler 注册失败", t);
        }

        // === v1.6.0 骨架：BQ 成就对接桥接器注册 ===
        // TODO: v1.6.5 启用
        // O2-01: 成就骨架配置开关（默认 false）——关闭时跳过注册
        if (Config.enableAchievements) {
            try {
                com.miaokatze.gtit.achievement.BqAchievementBridge.register();
            } catch (Throwable t) {
                GTInterestingThing.LOG.error("[3/3] BqAchievementBridge 注册失败", t);
            }
        } else {
            GTInterestingThing.LOG.info("[3/3] BqAchievementBridge 已跳过（enableAchievements=false，未启用）");
        }
    }

    /**
     * 服务器启动阶段
     */
    @SuppressWarnings({ "unused" })
    public void serverStarting(FMLServerStartingEvent event) {
        com.miaokatze.gtit.util.ServerTaskScheduler.startRequests();
        com.miaokatze.gtit.lottery.LotteryHandler.clearDelayedTasks();
        event.registerServerCommand(new GTITGiftCommand());
        event.registerServerCommand(new com.miaokatze.gtit.command.PocketTransferCommand());
        event.registerServerCommand(new com.miaokatze.gtit.command.GiftLibraryCommand());
        TestLabBootstrap.serverStarting(event);
    }

    /**
     * 服务器启动完成阶段
     * 在此初始化猫猫币钱包管理器（需要 World 对象）
     */
    @SuppressWarnings({ "unused" })
    public void serverStarted(FMLServerStartedEvent event) {
        LootRegistrar.onServerStarted();

        // [GT-compat] BQ 任务注入时机兼容层（beta1/beta2/beta3/RC1）：GTNH 正式版发布时按当时事件顺序复核并移除本兼容口径
        // E4a: BQ 任务注入（GTIT 包注入 + MIAO 空包哨兵清理保险）。
        // 2026-09-07 迁移 ServerStarting→ServerStarted：观察发生版本 = GTNH 2.9.0-beta-3 专用服（史实，不删）——
        // dreamcraft 在更晚的 FMLServerStartingEvent 因 "Modpack has been updated" 整库
        // 重载默认任务库，会覆盖同波次注入；ServerStarted 时整波已结束且无清库者
        // （契约：BQ任务整合规范.md §6 条款 1/11）。BQ 缺席/资产未就位时注入器静默返回。
        // RC-1 专用服是否复现同一时序：未证（纯运行期观察 ⇒ OBS，不由本注释冒充结论），故本轮保留 ServerStarted 落点、不回退也不改用仅高版本事件。
        // BQ 声明值本轮不递进（仍为 3.8.72-GTNH，pin 落后属卫生项已裁），故 RC-1 上该时序结论面对的仍是同一 BQ 版本。
        // 判据出处：BQ任务整合规范.md §6 条款 1/11、plan/gtit-rc1-baseline-20260925/evidence/r2-compat-layer-inventory.md。
        try {
            MiaoGtnhHost.onServerStarted();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("BQ 任务包注入失败（不影响服务器启动）", t);
        }

        // 初始化猫猫币钱包管理器（需要 World 对象）
        // NekoPageRegistry 已在 postInit() 中初始化
        // V1 的 NekoTradeRegistry.initialize()（反射注入 VM TradeDatabase）已移除
        // V2 使用独立的 NekoTradeDatabase，不依赖 VM 的 TradeDatabase
        try {
            MinecraftServer server = MinecraftServer.getServer();
            if (server != null && server.getEntityWorld() != null) {
                NekoWalletManager.INSTANCE.init(server.getEntityWorld());
                try {
                    com.miaokatze.gtit.gift.GiftService.INSTANCE.init(server.getEntityWorld());
                } catch (Exception failure) {
                    GTInterestingThing.LOG.error("礼包账本载入失败，暂停发放", failure);
                }

                // 初始化 V2 交易注册表（服务端）
                // V2 交易系统是完全独立的实现，为新版猫猫售货机 V2 提供交易数据
                // 在 serverStarted 阶段调用，确保配置文件已就绪
                NekoTradeRegistryV2.initialize();

                // E4a: 磁盘权威装载完成后，应用内置贸易组（base / miao 替换）
                // 与外部注册队列（IMC/直连），记账门控保证玩家文件零破坏
                try {
                    BundledTradeGroups.applyBundledGroups();
                    NekoTradeIntegrationAPI.applyQueuedGroups();
                } catch (Throwable t2) {
                    GTInterestingThing.LOG.error("内置/外部贸易组应用失败（不影响后续模块初始化）", t2);
                }
                com.miaokatze.gtit.trade.preset.TradePresetManager.initialize(server);

                // 初始化 V2 交易历史管理器（需要 World 对象）
                // 负责持久化玩家交易历史到 <world>/gtit_neko_histories/<player_uuid>.dat
                com.miaokatze.gtit.trade.v2.NekoHistoryManager.INSTANCE.init(server.getEntityWorld());

                // 初始化 V2 收藏追踪器（需要 World 对象）
                // 负责持久化玩家收藏到 <world>/gtit_neko_favourites/<player_uuid>.dat
                com.miaokatze.gtit.trade.v2.NekoFavouritesTracker.INSTANCE.init(server.getEntityWorld());

                // === v1.6.0 骨架：各模块 Manager 初始化 ===
                // TODO: v1.6.3~v1.6.5 启用
                try {
                    com.miaokatze.gtit.signin.DailySignInManager.INSTANCE.init(server.getEntityWorld());
                    GTInterestingThing.LOG.info("签到系统已初始化");
                } catch (Throwable t2) {
                    GTInterestingThing.LOG.error("签到系统初始化失败", t2);
                }
                try {
                    com.miaokatze.gtit.lottery.LotteryManager.INSTANCE.init(server.getEntityWorld());
                    GTInterestingThing.LOG.info("抽奖系统已初始化");
                } catch (Throwable t2) {
                    GTInterestingThing.LOG.error("抽奖系统初始化失败", t2);
                }
                // E4b: 应用外部抽奖池组注册队列（IMC/jar 资产/直连，记账门控保证玩家文件零破坏）。
                // 时序依赖：必须在 LotteryManager.init（内部 loadConfig 装载 lottery.json）之后，
                // 否则抽奖配置装载会把刚合并的池覆盖回磁盘旧态
                try {
                    com.miaokatze.gtit.lottery.api.LotteryIntegrationAPI.applyQueuedPools();
                } catch (Throwable t2) {
                    GTInterestingThing.LOG.error("外部抽奖池组应用失败（不影响后续模块初始化）", t2);
                }
                // O2-01: 成就骨架配置开关（默认 false）——关闭时跳过初始化
                if (Config.enableAchievements) {
                    try {
                        com.miaokatze.gtit.achievement.AchievementManager.INSTANCE.init(server.getEntityWorld());
                        GTInterestingThing.LOG.info("成就系统已初始化");
                    } catch (Throwable t2) {
                        GTInterestingThing.LOG.error("成就系统初始化失败", t2);
                    }
                } else {
                    GTInterestingThing.LOG.info("成就系统已跳过（enableAchievements=false，未启用）");
                }
                // v1.7.2: 邮件系统（个人维度，<world>/gtit_mail/）
                try {
                    com.miaokatze.gtit.mail.MailManager.INSTANCE.init(server.getEntityWorld());
                    GTInterestingThing.LOG.info("邮件系统已初始化");
                } catch (Throwable t2) {
                    GTInterestingThing.LOG.error("邮件系统初始化失败", t2);
                }
            }
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("猫猫币钱包/交易初始化失败", t);
        }

        // Attach to the overworld save lifecycle and import any old WorldSavedData once.
        try {
            World world = MinecraftServer.getServer()
                .getEntityWorld();
            if (world != null) {
                StorageManager.openWorld(world);
                GTInterestingThing.LOG.info("Infinity Cell StorageManager 初始化完成。");
            }
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("Infinity Cell StorageManager 初始化失败", t);
        }
    }

    /**
     * 模组加载完成阶段
     */
    public void loadComplete(cpw.mods.fml.common.event.FMLLoadCompleteEvent event) {}

    /**
     * v1.9.0 S4：打开周目 GUI（仅物理客户端覆盖——ClientProxy 覆写本方法调用
     * client/gui 的 ReincarnationGuiOpener.openFor）。CommonProxy 空实现保证
     * common 物品类（ReincarnationCrystal 右击）零 client/gui 引用（类污染红线）；
     * 物理专用服务器上周目系统整体门控拒绝注册，本路径不可达。
     *
     * @param player 右击轮回水晶的玩家（调用方已保证服务端世界侧）
     */
    public void openReincarnationGui(EntityPlayer player) {}

    /**
     * IMC 消息分发阶段（E4a：外部贸易组注册通道之一；E4b：抽奖池组同构接入）
     * <p>
     * 消息路由与载荷解析见 {@code NekoTradeIntegrationAPI#handleImcMessages}
     * （含 {@code gtit:registerTradeGroup} 与 {@code gtit:registerTradeAsset} 两 key）
     * 与 {@code LotteryIntegrationAPI#handleImcMessages}（{@code gtit:registerLotteryPool}）；
     * 此时服务器未启动，组定义入队等待 serverStarted 统一应用。
     */
    public void processIMC(FMLInterModComms.IMCEvent event) {
        try {
            NekoTradeIntegrationAPI.handleImcMessages(event.getMessages());
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("IMC 贸易组消息处理失败（不影响 GTIT 主功能）", t);
        }
        try {
            com.miaokatze.gtit.lottery.api.LotteryIntegrationAPI.handleImcMessages(event.getMessages());
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("IMC 抽奖池组消息处理失败（不影响 GTIT 主功能）", t);
        }
    }

    /**
     * 服务器停止阶段（BUG B1 修复：钱包全量落盘钩子；v1.7.48 增加签到数据全量落盘）
     * <p>
     * 全量保存所有个人钱包，确保关服前最后一批未经过显式 saveWallet 覆盖的
     * 余额变动不丢账（此前 saveAll 全项目零调用，关服无批量落盘）。
     * 团队钱包由 GTNHLib Teams 随世界存档托管。
     * 签到模块 saveAll 此前全项目零调用，本钩子同步兜底。
     */
    @SuppressWarnings({ "unused" })
    public void serverStopping(FMLServerStoppingEvent event) {
        try {
            com.miaokatze.gtit.trade.v2.NekoFavouritesTracker.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("Failed to release world favourites; keeping old-directory data for retry", t);
        }
        TestLabBootstrap.serverStopping();
        com.miaokatze.gtit.trade.preset.ui.TradePresetAccessHandler.stop();
        com.miaokatze.gtit.gift.ui.GiftAccessHandler.stop();
        com.miaokatze.gtit.trade.preset.TradePresetManager.shutdown();
        com.miaokatze.gtit.gift.GiftService.INSTANCE.unload();
        try {
            NekoWalletManager.INSTANCE.saveAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("关服保存猫猫币钱包失败", t);
        }
        // v1.7.48：签到数据全量落盘（此前 DailySignInManager.saveAll 全项目零调用，
        // 崩溃/定时重启时在线玩家签到数据回档到上次登出点），对齐钱包 B1 修复形态
        try {
            com.miaokatze.gtit.signin.DailySignInManager.INSTANCE.saveAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("关服保存签到数据失败", t);
        }
        // Fence world-bound rewards before shutdown callbacks can access stale cached state.
        com.miaokatze.gtit.lottery.LotteryHandler.clearDelayedTasks();
        try {
            com.miaokatze.gtit.mail.MailManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服收尾邮件数据失败", t);
        }
        try {
            com.miaokatze.gtit.lottery.LotteryManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服收尾抽奖数据失败", t);
        }
        // O2-03：清空主线程任务队列（FMLServerStoppingEvent 不投递给事件总线监听器，
        // 由本生命周期钩子代清——防止单机连续开新世界时残留任务跨世界执行）
        com.miaokatze.gtit.util.ServerTaskScheduler.clear();
        try {
            com.miaokatze.gtit.trade.v2.NekoHistoryManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服保存交易历史失败", t);
        }
        // v1.8.5：HardcoreEnforcer 删档倒计时复位止血（事件不走总线，经本钩子转发——
        // 防单机连续开新世界时冻结倒计时跨档误删新存档）
        try {
            com.miaokatze.gtit.reincarnation.handler.ReincarnationHandler.onServerStopping();
            com.miaokatze.gtit.reincarnation.handler.HardcoreEnforcer.onServerStopping();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服复位时间线执法器失败", t);
        }
        // v1.8.22：旧无限元件坐标登记表复位（FMLServerStoppingEvent 不投递总线，
        // 防单机连续开新世界时把上一个存档的仓库坐标带进新档播报）
        try {
            com.miaokatze.gtit.common.items.infinitycell.LegacyCellReminderScheduler.reset();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服复位旧无限元件坐标登记失败", t);
        }
        // 猫猫次元口袋：会话落盘 + 通道/蒸馏/探针复位（FMLServerStoppingEvent 不投递总线，
        // 由本钩子转发，与上面两条同形；漏掉则单机连续开新世界会把上一档的 30 秒通道带进来）
        try {
            com.miaokatze.gtit.common.items.pocket.PocketLifecycleHandler.onServerStopping();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服复位猫猫次元口袋通道状态失败", t);
        }
    }

    /**
     * 服务器已停止阶段（BUG B1 修复：落盘收尾 + 清空钱包内存缓存）
     * <p>
     * 再次全量落盘（幂等兜底）后清空个人钱包缓存与脏标记，防止单机连续切换
     * 世界时旧世界的钱包对象驻留内存遮蔽新世界的 .dat 文件。
     * v1.7.48：同步对签到数据执行 unloadAll（先落盘后清空 signInDataMap）。
     */
    @SuppressWarnings({ "unused" })
    public void serverStopped(FMLServerStoppedEvent event) {
        StorageManager.closeWorld();
        try {
            com.miaokatze.gtit.trade.v2.NekoFavouritesTracker.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("Failed to release world favourites; keeping old-directory data for retry", t);
        }
        try {
            com.miaokatze.gtit.trade.v2.NekoHistoryManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服保存交易历史失败", t);
        }
        // Retry any failed stopping flush while each manager still owns its original directory.
        try {
            com.miaokatze.gtit.mail.MailManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("关服重试保存邮件数据失败", t);
        }
        try {
            com.miaokatze.gtit.lottery.LotteryManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("关服重试保存抽奖数据失败", t);
        }
        try {
            NekoWalletManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服收尾猫猫币钱包失败", t);
        }
        // v1.7.48：签到内存卸载（先落盘后清空 signInDataMap），防单机跨世界旧数据遮蔽，
        // 对齐钱包 unloadAll 收尾形态
        try {
            com.miaokatze.gtit.signin.DailySignInManager.INSTANCE.unloadAll();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服收尾签到数据失败", t);
        }
        // v1.8.5：HardcoreEnforcer 兜底复位 + 待删世界目录收尾删除（停服后再删档，
        // 消除在线删档期间的 CCL/LP 上游崩溃触发面；事件不走总线，经本钩子转发）
        try {
            com.miaokatze.gtit.reincarnation.handler.HardcoreEnforcer.onServerStopped();
        } catch (Throwable t) {
            GTInterestingThing.LOG.error("停服收尾时间线执法器失败", t);
        }
    }
}

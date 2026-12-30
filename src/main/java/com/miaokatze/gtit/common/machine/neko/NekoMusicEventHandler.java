// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.machine.neko;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.config.NekoMusicConfig;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 猫猫售货机 BGM 事件处理器
 * <p>
 * 为猫猫售货机播放自定义 BGM，支持：
 * - 淡入淡出效果（2秒，原版 VM 的 2 倍）
 * - 最大音量 50%（通过 SoundSystem.setVolume 精确控制）
 * - 退出 GUI 后自动停止（通过本类的 V2 GUI 打开标志 + tick 检测，A01 蓝图 G5 随域迁移；
 * ★R100 片 F 起标志真相迁回本类——写点只有 {@link #onGuiOpened()}/{@link #onGuiClosed()} 两条，
 * {@code GuiMusicController} 只是转发壳，common 侧不再 import gui 包）
 * - 防止叠加播放（先停止再播放）
 * - 接入 GUI 左上角的 BGM 切换按钮
 * - 随机选定的曲目以原生零延迟流循环播放，关闭/静音沿既有停止路径处理
 * <p>
 * 音量控制通过反射访问 SoundSystem 实现：
 * SoundHandler → SoundManager → SoundSystem.setVolume(sourceName, volume)
 * 声音 ID 通过 NekoSoundManagerMixin 在 SoundManager.playSound() 中捕获。
 */
@SideOnly(Side.CLIENT)
public class NekoMusicEventHandler {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    /** 猫猫 BGM 资源路径（对应 sounds.json 中的 track.neko_bgm，含 3 首随机变体） */
    public static final ResourceLocation NEKO_BGM = new ResourceLocation("gtit", "track.neko_bgm");

    /** 淡入淡出时长（2 秒 = 原版 VM 1 秒的 2 倍） */
    private static final long FADE_TIME_MS = 2000L;

    /** 最大音量（50% = 原音量的一半） */
    private static final float MAX_VOLUME = 0.5f;

    // 单例实例（由 ClientProxy 注册事件时创建）
    private static NekoMusicEventHandler instance;

    /**
     * ★R100 片 F：V2 GUI 是否打开（标志真相住本类，原 GuiMusicController.isV2GuiOpen 公有字段迁入）。
     * 写点只有 {@link #onGuiOpened()}/{@link #onGuiClosed()} 两条生命周期口（幂等语义随迁）。
     * ★不写 {@code = false} 初始化器：字段默认值即 false，且该字面量被回归套件计为「清位写点」，
     * 写第二次就是第二处真相。
     */
    private static boolean v2GuiOpen;

    /** V2 GUI 打开状态的唯一读口（原 GuiMusicController.isV2GuiOpen 字段读点）。 */
    public static boolean isV2GuiOpen() {
        return v2GuiOpen;
    }

    // 当前正在播放的 BGM 声音实例
    private ISound currentSound = null;

    // Mixin 捕获的声音源名称（用于 SoundSystem.setVolume）
    private String soundSourceName = null;

    // Mixin 捕获的声音信息（用于计算标准化音量）
    private ISound capturedSound = null;
    private SoundPoolEntry capturedEntry = null;
    private SoundCategory capturedCategory = null;

    // 淡入淡出状态
    private boolean fadingIn = false;
    private boolean fadingOut = false;
    private long fadeStartTime = 0;
    private float volumeAtFadeStart = 0.0f;

    // 强制停止截止时间（System.currentTimeMillis()），0 表示无倒计时
    // 淡出开始时设置为 FADE_TIME_MS + 1秒，超时后强制 stopSound，防止淡出卡死导致残留音
    private long forceStopDeadline = 0L;

    // 当前音量（0.0 ~ MAX_VOLUME）
    private float currentVolume = 0.0f;

    // 反射缓存
    private static Field sndManagerField;
    private static Field sndSystemField;
    private static Method getNormalizedVolumeMethod;
    // v1.5.11+: setVolume/playing 此前每 tick 反射查找 Method，BGM 播放期间每秒 20 次查找。
    // 现缓存为 static 字段。运行时 sys 实际类型是 SoundManager.SoundSystemStarterThread，
    // 它继承自 paulscode.sound.SoundSystem，setVolume/playing 声明在父类，故针对父类缓存。
    private static Method setVolumeMethod;
    private static Method playingMethod;
    // v1.6.9+: stop 方法缓存，用于在 stopSound 中直接停止底层音频流（双保险）
    private static Method stopMethod;

    public NekoMusicEventHandler() {
        instance = this;
        initReflectionCache();
    }

    /** 获取单例实例 */
    public static NekoMusicEventHandler getInstance() {
        return instance;
    }

    // ==================== 反射访问 SoundSystem ====================

    private static void initReflectionCache() {
        // paulscode.sound.SoundSystem 是 MC 1.7.10 内置音频库，setVolume/playing 声明在此类。
        // SoundManager.SoundSystemStarterThread 继承自它，运行时 sys 的实际类型是后者。
        // 此处针对父类查找方法，调用时对子类实例 invoke（多态生效）。
        Class<?> soundSystemClass = null;
        try {
            soundSystemClass = Class.forName("paulscode.sound.SoundSystem");
        } catch (ClassNotFoundException e) {
            LOG.warn("[NEKO] 未找到 paulscode.sound.SoundSystem 类，setVolume/playing 将回退到每次反射", e);
        }

        try {
            // 运行时使用 SRG 名称（GTNH 环境中字段名已被反混淆为 SRG 格式）
            // sndManager → field_147694_f, sndSystem → field_148620_e
            // getNormalizedVolume → func_148594_a
            sndManagerField = SoundHandler.class.getDeclaredField("field_147694_f");
            sndManagerField.setAccessible(true);

            sndSystemField = SoundManager.class.getDeclaredField("field_148620_e");
            sndSystemField.setAccessible(true);

            getNormalizedVolumeMethod = SoundManager.class
                .getDeclaredMethod("func_148594_a", ISound.class, SoundPoolEntry.class, SoundCategory.class);
            getNormalizedVolumeMethod.setAccessible(true);

            if (soundSystemClass != null) {
                setVolumeMethod = soundSystemClass.getMethod("setVolume", String.class, float.class);
                playingMethod = soundSystemClass.getMethod("playing", String.class);
                stopMethod = soundSystemClass.getMethod("stop", String.class);
            }

            LOG.info("[NEKO] 反射缓存初始化成功");
        } catch (Exception e) {
            LOG.error("[NEKO] 反射缓存初始化失败! 尝试 MCP 名称...", e);
            // 回退到 MCP 名称（开发环境可能使用 MCP 名）
            try {
                sndManagerField = SoundHandler.class.getDeclaredField("sndManager");
                sndManagerField.setAccessible(true);

                sndSystemField = SoundManager.class.getDeclaredField("sndSystem");
                sndSystemField.setAccessible(true);

                getNormalizedVolumeMethod = SoundManager.class
                    .getDeclaredMethod("getNormalizedVolume", ISound.class, SoundPoolEntry.class, SoundCategory.class);
                getNormalizedVolumeMethod.setAccessible(true);

                if (soundSystemClass != null) {
                    setVolumeMethod = soundSystemClass.getMethod("setVolume", String.class, float.class);
                    playingMethod = soundSystemClass.getMethod("playing", String.class);
                    stopMethod = soundSystemClass.getMethod("stop", String.class);
                }

                LOG.info("[NEKO] 反射缓存初始化成功（MCP 名称回退）");
            } catch (Exception e2) {
                LOG.error("[NEKO] 反射缓存初始化彻底失败! MCP 和 SRG 名称都无法找到字段", e2);
            }
        }
    }

    /**
     * 获取 SoundSystem 实例（通过反射访问 SoundHandler → SoundManager → SoundSystem）
     * <p>
     * SoundManager.SoundSystemStarterThread 是包私有的，无法直接引用，
     * 因此使用 Object 类型并通过反射调用其方法。
     */
    private Object getSoundSystem() {
        try {
            SoundHandler sh = Minecraft.getMinecraft()
                .getSoundHandler();
            SoundManager sm = (SoundManager) sndManagerField.get(sh);
            return sndSystemField.get(sm);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 获取声音的标准化音量（考虑 MC 音量设置和距离衰减）
     */
    private float getNormalizedVolume() {
        if (capturedSound == null || capturedEntry == null || capturedCategory == null) {
            return 1.0f;
        }
        try {
            SoundHandler sh = Minecraft.getMinecraft()
                .getSoundHandler();
            SoundManager sm = (SoundManager) sndManagerField.get(sh);
            return (float) getNormalizedVolumeMethod.invoke(sm, capturedSound, capturedEntry, capturedCategory);
        } catch (Exception e) {
            return 1.0f;
        }
    }

    /**
     * 设置声音音量（通过 SoundSystem.setVolume）
     * <p>
     * SoundSystemStarterThread 继承自 paulscode.sound.SoundSystem，
     * 使用反射调用 setVolume 和 playing 方法。
     */
    private void setSoundVolume(float volume) {
        if (soundSourceName == null) return;
        Object sys = getSoundSystem();
        if (sys == null) {
            LOG.warn("[NEKO] setSoundVolume: SoundSystem 为 null, 无法设置音量");
            return;
        }
        try {
            float normalizedVol = getNormalizedVolume();
            float finalVolume = volume * normalizedVol;
            // 反射调用 sys.setVolume(sourceName, finalVolume)
            // 优先使用缓存的 Method（针对 paulscode.sound.SoundSystem 父类查找），
            // 缓存缺失时回退到运行时类查找（兼容 SoundSystem 类不可用的环境）
            Method m = setVolumeMethod;
            if (m == null) {
                m = sys.getClass()
                    .getMethod("setVolume", String.class, float.class);
            }
            m.invoke(sys, soundSourceName, finalVolume);
        } catch (Exception e) {
            LOG.warn("[NEKO] setSoundVolume 失败: {}", e.getMessage());
        }
    }

    // ==================== Mixin 回调 ====================

    /**
     * Mixin 回调：当猫猫 BGM 声音被创建时调用
     * <p>
     * 由 NekoSoundManagerMixin 在 SoundManager.playSound() 中调用，
     * 捕获声音源名称和相关信息。
     */
    public static void onSoundCreated(String sourceName, ISound sound, SoundPoolEntry entry, SoundCategory category) {
        if (instance != null) {
            instance.handleSoundCreated(sourceName, sound, entry, category);
        }
    }

    private void handleSoundCreated(String sourceName, ISound sound, SoundPoolEntry entry, SoundCategory category) {
        this.soundSourceName = sourceName;
        this.capturedSound = sound;
        this.capturedEntry = entry;
        this.capturedCategory = category;

        // B2-10 防御：新声音开播即清残留强停倒计时（上一首自然结束路径若未及时清理，
        // 旧 deadline 不得波及本曲）
        this.forceStopDeadline = 0L;

        // 开始淡入
        this.fadingIn = true;
        this.fadingOut = false;
        this.fadeStartTime = System.currentTimeMillis();
        this.currentVolume = 0.0f;

        // 立即将音量设为 0（开始淡入的起点）
        setSoundVolume(0.0f);
    }

    // ==================== GUI 事件回调 ====================

    /**
     * GUI 打开时调用（原调用方 NekoVendingMachineGui.build() → GuiMusicController.onGuiOpened 的
     * 前半——置标志 + 通知——已随 ★R100 片 F 迁入本方法，顺序与旧形状逐字等价：先置标志再触发 BGM）。
     */
    public static void onGuiOpened() {
        v2GuiOpen = true;
        if (instance != null) {
            instance.handleGuiOpened();
        }
    }

    /**
     * GUI 关闭时调用（原 GuiMusicController.close 的幂等守卫 + 置标志 + 通知，三步已随 ★R100 片 F
     * 迁入本方法）：仅当 GUI 仍标记为打开时才执行清理，避免 onCloseAction 与 onDispose 重复调用
     * 导致淡出被反复重置、BGM 微弱未止的问题。
     */
    public static void onGuiClosed() {
        if (!v2GuiOpen) return;
        v2GuiOpen = false;
        if (instance != null) {
            instance.handleGuiClosed();
        }
    }

    private void handleGuiOpened() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;

        // 如果用户手动关闭了 BGM，不自动播放
        if (isMutedByUser()) {
            LOG.debug("[NEKO] handleGuiOpened: BGM 被用户手动关闭，跳过播放");
            return;
        }

        // V2 不需要停止 VM 原版 BGM（V2 独立于 VM 运行）
        // 停止已有猫猫 BGM（防止叠加）
        if (this.currentSound != null) {
            LOG.debug("[NEKO] handleGuiOpened: 停止已有猫猫 BGM（防叠加）");
            stopSound(mc);
        }

        // 播放猫猫 BGM
        try {
            this.currentSound = createLoopingMusic();
            mc.getSoundHandler()
                .playSound(this.currentSound);
            LOG.debug("[NEKO] handleGuiOpened: 已请求播放猫猫 BGM，等待 Mixin 回调...");
            // 淡入由 Mixin 回调 onSoundCreated 触发
        } catch (Exception e) {
            LOG.warn("[NEKO] 无法播放猫猫售货机 BGM: {}", e.getMessage());
            this.currentSound = null;
        }
    }

    /** Native zero-delay streaming loop; retain PositionedSoundRecord for the existing source-capture Mixin. */
    static PositionedSoundRecord createLoopingMusic() {
        return new PositionedSoundRecord(NEKO_BGM, 1F, 1F, 0F, 0F, 0F) {

            @Override
            public boolean canRepeat() {
                return true;
            }

            @Override
            public ISound.AttenuationType getAttenuationType() {
                return ISound.AttenuationType.NONE;
            }
        };
    }

    private void handleGuiClosed() {
        if (this.currentSound == null) return;
        if (this.soundSourceName == null) {
            // 没有捕获到声音 ID，直接停止
            stopSound(Minecraft.getMinecraft());
            return;
        }

        // 开始淡出
        this.fadingIn = false;
        this.fadingOut = true;
        this.fadeStartTime = System.currentTimeMillis();
        this.volumeAtFadeStart = this.currentVolume;
        // 设置强制停止截止时间：淡出时长 + 1 秒缓冲，超时后强制停止防止残留音
        this.forceStopDeadline = System.currentTimeMillis() + FADE_TIME_MS + 1000L;
    }

    // ==================== Tick 处理 ====================

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;

        // 安全检查：如果 GUI 已关闭但 BGM 还在播放且没有在淡出，触发淡出
        // V1 GUI (NekoVendingMachineGui) 已移除，仅检查 V2 (NekoVMGuiV2) 的 GUI 状态
        // （★R100 片 F：标志真相迁入本类，原 GuiMusicController.isV2GuiOpen 字段读点改走本类读口）
        boolean isOpen = isV2GuiOpen();
        if (!isOpen && this.currentSound != null && !this.fadingOut) {
            handleGuiClosed();
        }

        // 处理淡入淡出
        if ((this.fadingIn || this.fadingOut) && this.soundSourceName != null) {
            updateFade();
        } else if (this.currentSound != null && this.soundSourceName != null) {
            // BGM 正在播放但不在淡入淡出中，持续应用音量（响应用户音量调节）
            float effectiveVolume = this.currentVolume * NekoMusicConfig.music_volume;
            setSoundVolume(effectiveVolume);
        }

        // 强制停止倒计时保障：淡出超时后强制停止 BGM，防止淡出卡死导致关机残留音
        if (this.forceStopDeadline > 0 && System.currentTimeMillis() >= this.forceStopDeadline
            && this.currentSound != null) {
            LOG.warn("[NEKO] BGM 淡出超时，强制停止");
            stopSound(mc);
        }
    }

    /**
     * 更新淡入淡出音量（每 tick 调用）
     * <p>
     * 通过 SoundSystem.setVolume() 逐帧调整音量，实现平滑淡入淡出。
     * 淡入：0.0 → MAX_VOLUME（2 秒）
     * 淡出：currentVolume → 0.0（2 秒）
     */
    private void updateFade() {
        if (this.soundSourceName == null) {
            this.fadingIn = false;
            this.fadingOut = false;
            return;
        }

        // 检查声音是否还在播放
        Object sys = getSoundSystem();
        if (sys != null) {
            try {
                Method m = playingMethod;
                if (m == null) {
                    m = sys.getClass()
                        .getMethod("playing", String.class);
                }
                boolean isPlaying = (boolean) m.invoke(sys, this.soundSourceName);
                if (!isPlaying) {
                    // 声音已停止（可能播放完毕），清理状态
                    this.fadingIn = false;
                    this.fadingOut = false;
                    this.currentSound = null;
                    this.soundSourceName = null;
                    this.currentVolume = 0.0f;
                    // B2-10：曲目自然结束时一并清掉强停倒计时——否则残留 deadline
                    // 会在到期时把 3 秒内新开的 BGM 误当"淡出超时"强停（对齐 stopSound 尾部重置）
                    this.forceStopDeadline = 0L;
                    return;
                }
            } catch (Exception e) {
                // 无法检查播放状态，继续处理
            }
        }

        long elapsed = System.currentTimeMillis() - this.fadeStartTime;
        float progress = Math.min((float) elapsed / FADE_TIME_MS, 1.0f);

        if (this.fadingIn) {
            this.currentVolume = progress * MAX_VOLUME;
            if (progress >= 1.0f) {
                this.fadingIn = false;
                this.currentVolume = MAX_VOLUME;
            }
        } else if (this.fadingOut) {
            this.currentVolume = (1.0f - progress) * this.volumeAtFadeStart;
            // 早停判断：音量已低至听不见时立即停止，无需等满 2 秒
            // 阈值 0.01：effectiveVolume = currentVolume * music_volume < 0.01 时人耳不可察觉
            float effectiveVolume = this.currentVolume * NekoMusicConfig.music_volume;
            // v1.6.22：增加 progress > 0.5f 条件，避免淡出刚开始就触发早停
            // 早停时 paulscode 缓冲区音频最多，立即 stop 会导致最明显的残留音
            if (progress >= 1.0f || (progress > 0.5f && effectiveVolume < 0.01f)) {
                this.fadingOut = false;
                this.currentVolume = 0.0f;
                stopSound(Minecraft.getMinecraft());
                return;
            }
        }

        // 应用音量（考虑用户配置的音量倍率）
        float effectiveVolume = this.currentVolume * NekoMusicConfig.music_volume;
        setSoundVolume(effectiveVolume);
    }

    // ==================== 声音控制 ====================

    /**
     * 停止声音
     * <p>
     * 三阶段停止机制（v1.6.22 增强）：
     * 0. 先通过 setVolume(0) 静音，立即消除可听音量（防止 paulscode 缓冲区残留）
     * 1. 通过 SoundSystem.stop() 请求停止底层音频流（paulscode 层面，异步）
     * 2. 通过 SoundHandler.stopSound() 移除 MC 播放记录
     * <p>
     * paulscode 的 stop() 是异步操作，缓冲区可能还有 100-500ms 音频数据。
     * 通过先静音再停止，即使 stop 尚未生效也听不见残留音。
     */
    private void stopSound(Minecraft mc) {
        // 第零步：先将音量设为 0（静音），防止 paulscode 缓冲区残留音频继续播放
        // paulscode 的 stop() 是异步的，缓冲区可能还有 100-500ms 音频数据
        // 通过 setVolume(0) 立即静音，即使 stop 尚未生效也听不见残留音
        if (this.soundSourceName != null) {
            setSoundVolume(0.0f);
        }
        // 第一保险：通过 SoundSystem.stop() 直接停止底层音频流
        if (this.soundSourceName != null) {
            Object sys = getSoundSystem();
            if (sys == null) {
                LOG.warn("[NEKO] stopSound: SoundSystem 为 null, 跳过第一保险");
            } else {
                try {
                    Method m = stopMethod;
                    if (m == null) {
                        m = sys.getClass()
                            .getMethod("stop", String.class);
                    }
                    m.invoke(sys, this.soundSourceName);
                } catch (Exception e) {
                    LOG.warn("[NEKO] SoundSystem.stop() 失败: {}", e.getMessage());
                }
            }
        }
        // 第二保险：通过 SoundHandler.stopSound() 移除 MC 播放记录
        if (this.currentSound != null) {
            try {
                mc.getSoundHandler()
                    .stopSound(this.currentSound);
            } catch (Exception e) {
                LOG.warn("[NEKO] SoundHandler.stopSound() 失败: {}", e.getMessage());
            }
        }
        this.currentSound = null;
        this.soundSourceName = null;
        this.capturedSound = null;
        this.capturedEntry = null;
        this.capturedCategory = null;
        this.currentVolume = 0.0f;
        this.fadingIn = false;
        this.fadingOut = false;
        this.forceStopDeadline = 0L;
    }

    /**
     * 外部调用：立即停止 BGM（用于 BGM 切换按钮关闭时）
     */
    public void forceStopBGM() {
        this.fadingIn = false;
        this.fadingOut = false;
        NekoMusicConfig.setMusicMuted(true);
        stopSound(Minecraft.getMinecraft());
    }

    /**
     * 外部调用：启动 BGM（用于 BGM 切换按钮开启时）
     */
    public void forceStartBGM() {
        NekoMusicConfig.setMusicMuted(false);
        handleGuiOpened();
    }

    /**
     * 检查 BGM 是否正在播放
     */
    public boolean isPlaying() {
        return this.currentSound != null;
    }

    /**
     * 检查 BGM 是否被用户手动关闭
     */
    public boolean isMutedByUser() {
        return NekoMusicConfig.music_muted;
    }

    /**
     * 获取当前音量
     */
    public float getCurrentVolume() {
        return this.currentVolume;
    }
}

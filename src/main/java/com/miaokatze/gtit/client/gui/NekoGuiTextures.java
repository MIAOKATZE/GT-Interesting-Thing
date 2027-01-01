// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.ColorType;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.drawable.TabTexture;
import com.cleanroommc.modularui.drawable.UITexture;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;

/** 猫猫售货机及其子页面的纹理。 */
public final class NekoGuiTextures {

    public static final UITexture TEXT_FIELD_BACKGROUND = UITexture.builder()
        .location("gtit", "gui/background/text_field_light_gray")
        .imageSize(61, 12)
        .adaptable(1)
        .canApplyTheme()
        .name("text_field_background")
        .build();

    public static final UITexture OVERLAY_COOLDOWN = UITexture.builder()
        .location("gtit", "gui/overlay/tile_cooldown")
        .imageSize(47, 25)
        .adaptable(4)
        .nonOpaque()
        .name("overlay_cooldown")
        .build();

    public static final TabTexture TAB_LEFT = TabTexture.of(
        UITexture.fullImage(new ResourceLocation("gtit", "gui/tabs_left"), ColorType.DEFAULT),
        GuiAxis.X,
        false,
        32,
        28,
        4);

    // Toolbar PNGs are 12 x 12, including the two display modes and both sort orders.
    public static final UITexture MODE_TILE = icon("overlay/mode_tile", 12);
    public static final UITexture MODE_LIST = icon("overlay/mode_list", 12);
    public static final UITexture SORT_SMART = icon("overlay/sort_smart", 12);
    public static final UITexture SORT_ALPHABET = icon("overlay/sort_alphabet", 12);
    public static final UITexture WALLET_PERSONAL = icon("overlay/wallet_personal", 16);
    public static final UITexture SHOW_COINS = icon("overlay/show_coins", 12);
    public static final UITexture HIDE_COINS = icon("overlay/hide_coins", 12);
    public static final UITexture AUDIO_ON = icon("overlay/audio_on", 12);
    public static final UITexture AUDIO_OFF = icon("overlay/audio_off", 12);
    public static final UITexture EJECT_COINS = icon("overlay/coin_return", 16);
    public static final UITexture FAVOURITE_SPRITE = icon("icons/favourite_indicator", 16)
        .withColorOverride(0xffff773c);

    private static UITexture icon(String path, int size) {
        return UITexture.builder()
            .location("gtit", "gui/" + path)
            .imageSize(size, size)
            .fullImage()
            .name("neko_" + path.substring(path.lastIndexOf('/') + 1))
            .build();
    }

    // ==================== v1.7.0 主标签图标（32x32，完整图像） ====================

    /** 主标签-贸易图标 */
    public static final UITexture MAIN_TAB_TRADE = UITexture.builder()
        .location("gtit", "gui/main_tabs/tab_trade")
        .imageSize(32, 32)
        .fullImage()
        .name("main_tab_trade")
        .build();

    // Without an item registry the offline renderer can only show the first item frame.
    static final UITexture COIN_FRAME = UITexture.builder()
        .location("gtit", "items/miao_coin")
        .imageSize(32, 128)
        .fullImage()
        .build()
        .getSubArea(0f, 0f, 1f, .25f);

    public static IDrawable coinIcon(String currencyId) {
        ItemStack coin = NekoCurrencyRegistrar.getItemStack(currencyId, 1);
        return coin == null ? COIN_FRAME : new ItemDrawable(coin);
    }

    public static final UITexture TRADE_ARROWS = MAIN_TAB_TRADE.getSubArea(18 / 32f, 20 / 32f, 1f, 1f);

    /** 主标签-签到图标 */
    public static final UITexture MAIN_TAB_SIGNIN = UITexture.builder()
        .location("gtit", "gui/main_tabs/tab_signin")
        .imageSize(32, 32)
        .fullImage()
        .name("main_tab_signin")
        .build();

    /** 主标签-抽奖图标 */
    public static final UITexture MAIN_TAB_LOTTERY = UITexture.builder()
        .location("gtit", "gui/main_tabs/tab_lottery")
        .imageSize(32, 32)
        .fullImage()
        .name("main_tab_lottery")
        .build();

    public static final UITexture POST_ALL = icon("mail/post_all", 16);
    public static final UITexture POST_ADMIN = icon("mail/post_admin", 16);
    public static final UITexture POST_PLAYER = icon("mail/post_player", 16);
    public static final UITexture POST_SYSTEM = icon("mail/post_system", 16);
    public static final UITexture POST_BLESSING = icon("mail/post_blessing", 16);
    public static final UITexture POST_CLOCK = icon("mail/post_clock", 16);
    public static final UITexture POST_CALENDAR = icon("mail/post_calendar", 16);
    public static final UITexture POST_STAR = icon("mail/post_star", 16);

    /** 主标签-邮件图标 */
    public static final UITexture MAIN_TAB_MAIL = icon("mail/post_open", 16);

    /** 主标签-编辑模式图标（扳手） */
    public static final UITexture MAIN_TAB_EDIT = UITexture.builder()
        .location("gtit", "gui/main_tabs/tab_edit")
        .imageSize(32, 32)
        .fullImage()
        .name("main_tab_edit")
        .build();

    // ==================== v1.7.0 签到日历素材 ====================

    /** 签到日期格-普通（20x20） */
    public static final UITexture SIGNIN_CELL_NORMAL = UITexture.builder()
        .location("gtit", "gui/signin/cell_normal")
        .imageSize(20, 20)
        .fullImage()
        .name("signin_cell_normal")
        .build();

    /** 签到日期格-已签到（20x20） */
    public static final UITexture SIGNIN_CELL_SIGNED = UITexture.builder()
        .location("gtit", "gui/signin/cell_signed")
        .imageSize(20, 20)
        .fullImage()
        .name("signin_cell_signed")
        .build();

    /** 签到日期格-今天可签到（20x20，亮绿边） */
    public static final UITexture SIGNIN_CELL_TODAY = UITexture.builder()
        .location("gtit", "gui/signin/cell_today")
        .imageSize(20, 20)
        .fullImage()
        .name("signin_cell_today")
        .build();

    /** 签到日期格-有奖励可领（20x20，橙边） */
    public static final UITexture SIGNIN_CELL_REWARD = UITexture.builder()
        .location("gtit", "gui/signin/cell_reward")
        .imageSize(20, 20)
        .fullImage()
        .name("signin_cell_reward")
        .build();

    /** 签到猫爪印章（16x16，独立件） */
    public static final UITexture SIGNIN_PAW_STAMP = UITexture.builder()
        .location("gtit", "gui/signin/paw_stamp")
        .imageSize(16, 16)
        .fullImage()
        .nonOpaque()
        .name("signin_paw_stamp")
        .build();

    // Sidebar icons keep their own 16 px latch and rim at the native tab size.
    public static final UITexture SIGNIN_STREAK = icon("signin/streak", 16);
    public static final UITexture SIGNIN_TOTAL = icon("signin/total", 16);

    /** 7天连续签到小宝箱（24x24） */
    public static final UITexture SIGNIN_CHEST_7 = UITexture.builder()
        .location("gtit", "gui/signin/chest_7")
        .imageSize(24, 24)
        .fullImage()
        .name("signin_chest_7")
        .build();

    /** 14天连续签到中宝箱（24x24） */
    public static final UITexture SIGNIN_CHEST_14 = UITexture.builder()
        .location("gtit", "gui/signin/chest_14")
        .imageSize(24, 24)
        .fullImage()
        .name("signin_chest_14")
        .build();

    /** 30天连续签到大宝箱（24x24） */
    public static final UITexture SIGNIN_CHEST_30 = UITexture.builder()
        .location("gtit", "gui/signin/chest_30")
        .imageSize(24, 24)
        .fullImage()
        .name("signin_chest_30")
        .build();

    /** 签到领取按钮胚（48x24，绿色，无文字） */
    public static final UITexture SIGNIN_BTN_CLAIM = UITexture.builder()
        .location("gtit", "gui/signin/btn_claim")
        .imageSize(48, 24)
        .fullImage()
        .name("signin_btn_claim")
        .build();

    // ==================== v1.7.1 抽奖轮盘素材 ====================

    /** 抽奖槽位-普通（24x24，灰框，COMMON/RARE 稀有度底） */
    public static final UITexture LOTTERY_SLOT_NORMAL = UITexture.builder()
        .location("gtit", "gui/lottery/slot_normal")
        .imageSize(24, 24)
        .fullImage()
        .name("lottery_slot_normal")
        .build();

    /** 抽奖槽位-金边（24x24，EPIC 稀有度底） */
    public static final UITexture LOTTERY_SLOT_RARE = UITexture.builder()
        .location("gtit", "gui/lottery/slot_rare")
        .imageSize(24, 24)
        .fullImage()
        .name("lottery_slot_rare")
        .build();

    /** 抽奖槽位-闪角（24x24，LEGENDARY 稀有度底） */
    public static final UITexture LOTTERY_SLOT_EPIC = UITexture.builder()
        .location("gtit", "gui/lottery/slot_epic")
        .imageSize(24, 24)
        .fullImage()
        .name("lottery_slot_epic")
        .build();

    /** 抽奖轮盘指针（16x16，橙色倒三角，指示当前点亮格） */
    public static final UITexture LOTTERY_POINTER = UITexture.builder()
        .location("gtit", "gui/lottery/pointer")
        .imageSize(16, 16)
        .fullImage()
        .name("lottery_pointer")
        .build();

    /** 抽 1 次按钮胚（64x24，橙色长按钮，无文字） */
    public static final UITexture LOTTERY_BTN_DRAW = UITexture.builder()
        .location("gtit", "gui/lottery/btn_draw")
        .imageSize(64, 24)
        .fullImage()
        .name("lottery_btn_draw")
        .build();

    /** 抽 10 次按钮胚（64x24，橙粉双色长按钮，无文字） */
    public static final UITexture LOTTERY_BTN_DRAW10 = UITexture.builder()
        .location("gtit", "gui/lottery/btn_draw10")
        .imageSize(64, 24)
        .fullImage()
        .name("lottery_btn_draw10")
        .build();

    /** 猫猫币图标（16x16，金色，卡池价格/余额展示） */
    public static final UITexture LOTTERY_COIN_NEKO = UITexture.builder()
        .location("gtit", "gui/lottery/coin_neko")
        .imageSize(16, 16)
        .fullImage()
        .name("lottery_coin_neko")
        .build();

    /** 闪烁猫猫币图标（16x16，粉色，卡池价格/余额展示） */
    public static final UITexture LOTTERY_COIN_SHIMMER = UITexture.builder()
        .location("gtit", "gui/lottery/coin_shimmer")
        .imageSize(16, 16)
        .fullImage()
        .name("lottery_coin_shimmer")
        .build();

    /** 稀有度角标-蓝（8x8，RARE 条目右上角标） */
    public static final UITexture LOTTERY_CORNER_BLUE = UITexture.builder()
        .location("gtit", "gui/lottery/corner_blue")
        .imageSize(8, 8)
        .fullImage()
        .name("lottery_corner_blue")
        .build()
        .getSubArea(1f, 0f, 0f, 1f);

    /** 稀有度角标-紫（8x8，EPIC/LEGENDARY 条目右上角标） */
    public static final UITexture LOTTERY_CORNER_PURPLE = UITexture.builder()
        .location("gtit", "gui/lottery/corner_purple")
        .imageSize(8, 8)
        .fullImage()
        .name("lottery_corner_purple")
        .build()
        .getSubArea(1f, 0f, 0f, 1f);

    /** 稀有度角标-橙（8x8，LEGENDARY 条目右上角标） */
    public static final UITexture LOTTERY_CORNER_ORANGE = UITexture.builder()
        .location("gtit", "gui/lottery/corner_orange")
        .imageSize(8, 8)
        .fullImage()
        .name("lottery_corner_orange")
        .build()
        .getSubArea(1f, 0f, 0f, 1f);

    // ==================== v1.7.2 邮件素材 ====================

    /** 邮件条目底-未读（80x27，浅蓝紫灰长条+左侧未读亮点） */
    public static final UITexture MAIL_ENTRY_UNREAD = UITexture.builder()
        .location("gtit", "gui/mail/entry_unread")
        .imageSize(80, 27)
        .fullImage()
        .name("mail_entry_unread")
        .build();

    /** 邮件条目底-已读（80x27，微暗长条，无亮点） */
    public static final UITexture MAIL_ENTRY_READ = UITexture.builder()
        .location("gtit", "gui/mail/entry_read")
        .imageSize(80, 27)
        .fullImage()
        .name("mail_entry_read")
        .build();

    /** 未读亮点（8x8，青色菱形，列表行未读指示） */
    public static final UITexture MAIL_DOT = UITexture.builder()
        .location("gtit", "gui/mail/dot")
        .imageSize(8, 8)
        .fullImage()
        .name("mail_dot")
        .build();

    /** 未读邮件图标（16x16，闭合信封+猫爪火漆+感叹号角标） */
    public static final UITexture MAIL_ICON_UNREAD = icon("mail/post_closed", 16);

    /** 已读邮件图标（16x16，打开的信封，信纸露出） */
    public static final UITexture MAIL_ICON_READ = MAIN_TAB_MAIL;

    /** 附件物品槽（18x18，深色内凹小方槽） */
    public static final UITexture MAIL_SLOT = UITexture.builder()
        .location("gtit", "gui/mail/slot")
        .imageSize(18, 18)
        .fullImage()
        .name("mail_slot")
        .build();

    /** 领取附件按钮胚（48x20，金色圆角，无文字） */
    public static final UITexture MAIL_BTN_CLAIM = UITexture.builder()
        .location("gtit", "gui/mail/btn_claim")
        .imageSize(48, 20)
        .fullImage()
        .name("mail_btn_claim")
        .build();

    /** 删除图标（14x14，金属灰小垃圾桶） */
    public static final UITexture MAIL_TRASH = UITexture.builder()
        .location("gtit", "gui/mail/trash")
        .imageSize(14, 14)
        .fullImage()
        .name("mail_trash")
        .build();

    /** 信纸底纹（166x158，米白底+淡紫横线+猫爪水印，邮件详情背景） */
    public static final UITexture MAIL_PAPER = UITexture.builder()
        .location("gtit", "gui/mail/paper")
        .imageSize(166, 158)
        .fullImage()
        .name("mail_paper")
        .build();

    /** 撰写/发送图标（16x16，信封+羽毛笔，标题装饰） */
    public static final UITexture MAIL_WRITE = icon("mail/post_write", 16);

    private NekoGuiTextures() {}
}

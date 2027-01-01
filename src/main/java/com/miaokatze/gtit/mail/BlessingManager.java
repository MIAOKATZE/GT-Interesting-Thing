// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.mail;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.lottery.LotteryHandler;
import com.miaokatze.gtit.mail.lunar.LunarCalendar;
import com.miaokatze.gtit.mail.lunar.SolarTerms;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.signin.AnniversaryEntry;
import com.miaokatze.gtit.signin.DailySignInData;
import com.miaokatze.gtit.signin.DailySignInManager;
import com.miaokatze.gtit.trade.v2.NekoBqBridge;
import com.miaokatze.gtit.util.PlayerLookup;

/**
 * Login and midnight use the same receipt ledger. Festival rewards are fixed on first delivery,
 * including pending parcels in full mailboxes. Personal dates and solar terms remain same-day.
 */
public class BlessingManager {

    /** 统一 logger（O2-B02 去中心化：与主类同用 "gtit" logger 名，日志过滤口径不变） */
    private static final Logger LOG = LogManager.getLogger("gtit");

    public static final BlessingManager INSTANCE = new BlessingManager();

    /**
     * 发时令作物邮件的关键节气（v1.7.8 用户确认口径：24 节气全计算，
     * 仅这 11 个投递时令邮件；春 4 + 夏 2 + 秋 3 + 冬 2）
     */
    private static final Set<String> SOLAR_TERM_MAIL_TERMS = new LinkedHashSet<>(
        Arrays.asList(
            "立春",
            "春分",
            "清明",
            "谷雨", // 春
            "立夏",
            "夏至", // 夏
            "立秋",
            "秋分",
            "霜降", // 秋
            "立冬",
            "冬至" // 冬
        ));

    private BlessingManager() {}

    /**
     * 对单个在线玩家执行当日祝福检测并投递（登录/跨日 tick 共用入口）
     *
     * @param player 在线玩家
     * @return true 表示本次检测至少投递了一封祝福邮件（调用方可据此提示）
     */
    public boolean checkAndSend(EntityPlayerMP player) {
        return checkAndSend(player, true);
    }

    private boolean checkAndSend(EntityPlayerMP player, boolean retryIfPending) {
        if (player == null) return false;
        UUID playerId = player.getUniqueID();
        String today = DailySignInManager.getToday(); // yyyy-MM-dd
        if (today == null || today.length() < 10) return false;
        String monthDay = today.substring(5); // MM-dd
        String year = today.substring(0, 4); // yyyy

        DailySignInData signInData = DailySignInManager.INSTANCE.getSignInData(playerId);
        MailData mailData = MailManager.INSTANCE.getMailData(playerId);
        if (signInData == null || mailData == null) return false;

        boolean sentAny = false;
        String sender = BlessingConfig.getSender();

        // ---- 1. 生日（玩家自配 "MM-dd"）----
        String birthday = signInData.getBirthday();
        if (birthday != null && !birthday.isEmpty() && birthday.equals(monthDay)) {
            BlessingConfig.BirthdayBlessing template = BlessingConfig.getBirthday();
            sentAny |= trySend(
                playerId,
                mailData,
                "birthday_" + today,
                template.title,
                template.content,
                template.buildAttachments(),
                sender);
        }

        // ---- 2. 自定义纪念日（每年 MM-dd；条目带 year 时正文附「第 N 周年」）----
        int currentYear;
        try {
            currentYear = Integer.parseInt(year);
        } catch (NumberFormatException e) {
            currentYear = 0;
        }
        for (AnniversaryEntry entry : signInData.getAnniversaries()) {
            if (entry == null) continue;
            if (entry.getMonthDay() == null || entry.getMonthDay()
                .isEmpty()
                || !entry.getMonthDay()
                    .equals(monthDay)) {
                continue;
            }
            // B2-14：防重键改用 名称@月日（稳定标识）——原列表序号会因增删纪念日漂移，
            // 删除首条后其余条目序号前移，跨日 tick/重登即对同年纪念日再发一次。
            // 同名同日两条合并为一年一封（AnniversaryEntry 无稳定 id，此为最小语义取舍）
            String key = "anniversary_" + entry.getName() + "@" + entry.getMonthDay() + "_" + year;
            int yearsPassed = entry.getYear() > 0 ? currentYear - entry.getYear() : 0;
            String title = "纪念日：" + entry.getName();
            String content = yearsPassed >= 1 ? "今天是「" + entry.getName() + "」的第 " + yearsPassed + " 周年，猫猫售货机祝你纪念日快乐！"
                : "今天是「" + entry.getName() + "」，猫猫售货机祝你纪念日快乐！";
            // 纪念日无配置模板，纯文本祝福（无附件）
            sentAny |= trySend(playerId, mailData, key, title, content, null, sender);
        }

        LocalDate date = LocalDate.parse(today);
        StageRewards.Tier stage = null;
        boolean pending = false;
        for (BlessingConfig.FestivalBlessing festival : BlessingConfig.getFestivals()) {
            if (festival == null || festival.name == null) continue;
            StageRewards.Festival definition = NekoBqBridge.isBqLoaded() ? StageRewards.festival(festival.name) : null;
            LocalDate occurrence = occurrence(festival, date, definition == null ? 1 : definition.days);
            if (occurrence == null) continue;
            String key = "festival_" + festival.name + "_" + occurrence;
            if (mailData.hasClaimedBlessing(key)) continue;
            // Only our unedited templates opt into backfill and stage-specific attachments.
            if (definition == null || !BlessingConfig.isOriginal(festival)) {
                if (date.equals(occurrence)) sentAny |= trySend(
                    playerId,
                    mailData,
                    key,
                    festival.title,
                    festival.content,
                    festival.buildAttachments(),
                    sender);
                continue;
            }
            if (pending) continue;
            if (stage == null) stage = StageRewards.forPlayer(playerId);
            if (stage == null) {
                pending = true;
                continue;
            }
            List<ItemStack> parcel = parcel(stage, festival.name);
            if (parcel.isEmpty()) continue;
            Mail mail = new Mail(definition.title, definition.content, sender, parcel, Mail.TYPE_SYSTEM);
            sentAny |= deliver(playerId, mailData, key, mail, true);
        }

        // The quest database may still be loading during login. Retry once in the same connection.
        if (pending && retryIfPending) {
            LotteryHandler.scheduleDelayedTask(
                3000L,
                () -> { if (PlayerLookup.getOnlinePlayerByUuid(playerId) == player) checkAndSend(player, false); });
        }

        // ---- 4. 节气时令邮件（11 个关键节气，防重键按公历年）----
        sentAny |= trySendSolarTermMail(playerId, mailData, year, monthDay, sender);

        return sentAny;
    }

    /**
     * 对全部在线玩家执行当日祝福检测（跨日 tick 兜底：覆盖挂机跨零点的玩家）
     * <p>
     * 登录时已投递的祝福由防重键拦截，不会重复投递。
     */
    public void checkAllOnlinePlayers() {
        // O2-12：PlayerLookup 统一遍历，单个玩家异常不影响其余玩家
        PlayerLookup.forEachOnlinePlayer(player -> {
            try {
                checkAndSend(player);
            } catch (Throwable t) {
                LOG.error("跨日祝福检测失败: " + player.getCommandSenderName(), t);
            }
        });
    }

    // ==================== 内部辅助 ====================

    static LocalDate occurrence(BlessingConfig.FestivalBlessing template, LocalDate today, int days) {
        for (int offset = 0; offset < days; offset++) {
            LocalDate day = today.minusDays(offset);
            if (template.lunar != null && !template.lunar.isEmpty()) {
                LunarCalendar.LunarDate lunar = LunarCalendar
                    .solarToLunar(day.getYear(), day.getMonthValue(), day.getDayOfMonth());
                if (lunar != null && matchesLunarDate(template.lunar, lunar)) return day;
            } else if (day.toString()
                .substring(5)
                .equals(template.monthDay)) return day;
        }
        return null;
    }

    static List<ItemStack> parcel(StageRewards.Tier stage, String name) {
        List<ItemStack> result = new ArrayList<>();
        for (StageRewards.Stack item : stage.items("festival/" + name)) {
            ItemStack stack = new BlessingConfig.BlessingItem(item.item, item.meta, item.amount).toItemStack();
            if (stack == null) throw new IllegalArgumentException("Invalid festival attachment " + name);
            result.add(stack);
        }
        return result;
    }

    /**
     * 农历触发规格（"月-日"；日位 {@code L} = 该农历月最后一天）与今天农历比对
     * <p>
     * 闰月日一律不触发（如闰六月的初六不算端午/七夕等正常月节日）。
     */
    private static boolean matchesLunarDate(String lunarSpec, LunarCalendar.LunarDate today) {
        String[] parts = lunarSpec.split("-", 2);
        if (parts.length != 2) return false;
        if (today.leapMonth) return false;
        int month;
        try {
            month = Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException e) {
            LOG.warn("祝福农历规格非法: {}", lunarSpec);
            return false;
        }
        if (month < 1 || month > 12 || month != today.month) return false;
        String daySpec = parts[1].trim();
        if ("L".equalsIgnoreCase(daySpec)) {
            // 岁末日（除夕 = 腊月最后一天）：天数控表取该月天数
            return today.day == LunarCalendar.monthDays(today.year, today.month);
        }
        try {
            return Integer.parseInt(daySpec) == today.day;
        } catch (NumberFormatException e) {
            LOG.warn("祝福农历规格非法: {}", lunarSpec);
            return false;
        }
    }

    /**
     * 今天恰为 {@link #SOLAR_TERM_MAIL_TERMS} 之一时投递一封时令作物邮件
     * <p>
     * 作物按季：春=小麦+胡萝卜，夏=西瓜片+甘蔗，秋=南瓜+苹果，冬=马铃薯+烤马铃薯
     * （全部 Vanilla 物品/方块）。防重键 {@code solarterm_<节气名>_<年份>}——
     * 同一节气每公历年只发一次（key 复用 {@link MailData#getClaimedBlessings()} 现有机制）。
     */
    private boolean trySendSolarTermMail(UUID playerId, MailData mailData, String year, String monthDay,
        String sender) {
        int y, m, d;
        try {
            y = Integer.parseInt(year);
            String[] md = monthDay.split("-", 2);
            m = Integer.parseInt(md[0]);
            d = Integer.parseInt(md[1]);
        } catch (RuntimeException e) {
            LOG.warn("节气判定日期解析失败: year={}, monthDay={}", year, monthDay);
            return false;
        }
        String term = SolarTerms.getTermName(y, m, d);
        if (term == null || !SOLAR_TERM_MAIL_TERMS.contains(term)) return false;

        // 按季取作物 + 文案
        List<ItemStack> crops;
        String content;
        switch (term) {
            case "立春":
            case "春分":
            case "清明":
            case "谷雨":
                crops = Arrays.asList(new ItemStack(Items.wheat, 2), new ItemStack(Items.carrot, 2));
                content = "今日" + term + "，万物生长！猫猫售货机送上应季的小麦和胡萝卜，快去播种春天的希望吧！";
                break;
            case "立夏":
            case "夏至":
                crops = Arrays.asList(new ItemStack(Items.melon, 2), new ItemStack(Items.reeds, 2));
                content = "今日" + term + "，暑气渐盛！猫猫售货机送上清甜的西瓜和甘蔗，记得消暑补水哦！";
                break;
            case "立秋":
            case "秋分":
            case "霜降":
                crops = Arrays.asList(new ItemStack(Blocks.pumpkin, 2), new ItemStack(Items.apple, 2));
                content = "今日" + term + "，秋高气爽！猫猫售货机送上金黄的南瓜和苹果，祝你收获满满！";
                break;
            default: // 立冬 / 冬至
                crops = Arrays.asList(new ItemStack(Items.potato, 2), new ItemStack(Items.baked_potato, 2));
                content = "今日" + term + "，天寒地冻！猫猫售货机送上热乎乎的马铃薯和烤马铃薯，注意保暖多吃饭！";
                break;
        }
        return trySend(playerId, mailData, "solarterm_" + term + "_" + year, "今日" + term, content, crops, sender);
    }

    private boolean trySend(UUID playerId, MailData data, String key, String title, String content,
        List<ItemStack> attachments, String sender) {
        if (data.hasClaimedBlessing(key)) return false;
        return deliver(playerId, data, key, new Mail(title, content, sender, attachments, Mail.TYPE_SYSTEM), false);
    }

    private static boolean deliver(UUID playerId, MailData data, String key, Mail mail, boolean deferIfFull) {
        boolean delivered = data
            .commitBlessing(key, mail, deferIfFull, () -> MailManager.INSTANCE.saveMailData(playerId));
        if (delivered) {
            EntityPlayerMP player = MailManager.getPlayerByUUID(playerId);
            if (player != null) MailNetworkManager.sendSyncToClient(player, data);
        }
        return delivered;
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.terminal;

import java.util.List;

import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.client.gui.utility.UtilityControls;
import com.miaokatze.gtit.client.gui.utility.UtilityUiStyle;

/**
 * 管理终端-邮件运营页（T2 实现，纯客户端 MUI2 页面）
 * <p>
 * 静态页面构建类（范式照抄 {@code mail/MailGui} 列表+表单与
 * {@code signin/SignInCalendarGui} 静态页面类），由 {@link TerminalGui} 主内容
 * PagedWidget 添加为页 {@link TerminalGui#PAGE_MAIL}。页面结构（{@value #PAGE_WIDTH}x{@value #PAGE_HEIGHT}）：
 * <ul>
 * <li>目标玩家选择区：{@link TerminalClientData#getOnlinePlayers()} 打开快照列表
 * （4 行/页 + 翻页），点击行热区选中（选中态存页内静态字段，GUI 重建恢复）</li>
 * <li>表单区：标题（≤{@code MAX_TEXT1_LENGTH}）/ 正文（≤{@code MAX_TEXT2_LENGTH}）/
 * 奖励ID（≤{@code MAX_TEXT3_LENGTH}）输入框，草稿存页内静态字段</li>
 * <li>按钮区：发送邮件 / 查询模板 / 设置首登模板 / 清除首登模板（二次确认）/
 * 发布一次性奖励（二次确认，含不可撤回警示）</li>
 * <li>模板信息区：{@code IKey.dynamic} 绑定 {@link TerminalClientData} 首登模板缓存
 * （标题/正文首行/是否带附件，由 MAIL_FIRST_QUERY 服务端推送刷新）</li>
 * </ul>
 * <b>纯客户端约束</b>：无 MUI2 同步值/槽位；所有动作一律经
 * {@link TerminalNetworkManager#sendAction} 发 int 常量请求，权限/限长/白名单由服务端
 * {@link TerminalActionHandler} 五步校验链权威校验。<b>附件不经过客户端</b>——
 * 服务端读管理员执行者手持物品（MailOps 内完成），客户端不传物品数据。
 * <p>
 * <b>防抖</b>：全部动作按钮共享页内静态 {@code lastActionAt} + 1.5s 冷却
 * （{@code MailGui#COMPOSE_COOLDOWN_MS} 同款范式），冷却中忽略点击；
 * 二次确认按钮未点「确认」不发包。
 */
public final class TerminalMailPage {

    /** 页宽（与 TerminalGui 主内容区一致） */
    public static final int PAGE_WIDTH = TerminalGui.CONTENT_WIDTH;
    /** 页高 */
    public static final int PAGE_HEIGHT = TerminalGui.CONTENT_HEIGHT;
    private static final int TARGET_W = 108;
    private static final int FORM_X = TARGET_W + 16;
    private static final int FORM_W = PAGE_WIDTH - FORM_X - 4;

    // ==================== 布局常量（页内局部坐标） ====================

    /** 在线玩家列表每页可见行数 */
    private static final int PLAYERS_VISIBLE = 4;
    /** 玩家行高（含 1px 间距） */
    private static final int PLAYER_ROW_H = 11;
    /** 玩家列表区起始 Y */
    private static final int PLAYERS_Y = 10;
    /** 翻页行 Y（列表区之下） */
    private static final int PLAYER_PAGER_Y = 55;
    /** 翻页按钮宽/高 */
    private static final int PAGER_BTN_W = 18;
    private static final int PAGER_BTN_H = 10;

    /** 表单标签列宽 */
    private static final int LABEL_W = 34;
    /** 表单输入框 X */
    private static final int FIELD_X = 54;
    /** 表单输入框宽 */
    private static final int FIELD_W = FORM_W - FIELD_X - 6;
    /** 输入框高 */
    private static final int FIELD_H = 12;

    /** 标签行 Y */
    private static final int TITLE_Y = 24;
    /** 正文行 Y */
    private static final int BODY_Y = 41;
    /** 奖励ID 行 Y */
    private static final int REWARD_ID_Y = 58;
    /** 附件说明行 Y */
    private static final int HINT_Y = 75;

    /** 按钮行 1 Y（发送邮件 / 查询模板） */
    private static final int BTN_ROW1_Y = 92;
    /** 按钮行 2 Y（设置首登模板 / 清除首登模板） */
    private static final int BTN_ROW2_Y = 112;
    /** 按钮行 3 Y（发布一次性奖励，整行） */
    private static final int BTN_ROW3_Y = 132;
    /** 常规按钮宽/高 */
    private static final int BTN_W = (FORM_W - 18) / 2;
    private static final int BTN_H = 16;
    /** 整行按钮宽 */
    private static final int BTN_FULL_W = FORM_W - 12;

    /** 模板信息区标题行 Y */
    private static final int TEMPLATE_HEADER_Y = 91;
    /** 模板信息-标题行 Y */
    private static final int TEMPLATE_TITLE_Y = 111;
    /** 模板信息-正文行 Y */
    private static final int TEMPLATE_BODY_Y = 126;
    /** 模板信息-附件行 Y */
    private static final int TEMPLATE_ATTACH_Y = 142;

    /** 动作发送冷却（毫秒，客户端防抖，防连点重复发包；MailGui 同款 1.5s） */
    private static final long ACTION_COOLDOWN_MS = 1500L;

    private static IKey mailLabel(String name, Object... args) {
        return IKey.lang("gtit.terminal.mail." + name, args);
    }

    // ==================== 页内状态（GUI 重建恢复，MailGui 静态草稿先例） ====================

    /** 当前选中目标玩家名（空 = 未选择；渲染线程经 IKey.dynamic 读取，volatile） */
    private static volatile String selectedPlayer = "";
    /** 草稿：邮件标题 */
    private static String draftTitle = "";
    /** 草稿：邮件正文 */
    private static String draftBody = "";
    /** 草稿：一次性奖励 ID */
    private static String draftRewardId = "";
    /** 在线玩家列表当前页码（0 起） */
    private static int playerListPage = 0;
    /** 上次动作发包时间戳（1.5s 冷却防连点） */
    private static long lastActionAt = 0L;

    /** Keep drafts on same-world reopen, never carry targets or widget references into another world. */
    static void resetSession() {
        selectedPlayer = "";
        draftTitle = "";
        draftBody = "";
        draftRewardId = "";
        playerListPage = 0;
        lastActionAt = 0L;
    }

    private TerminalMailPage() {
        // 静态页面类，禁止实例化
    }

    /**
     * 构建邮件运营页
     *
     * @param controller 主内容分页控制器（本页不使用子分页）
     * @return 固定尺寸页根 Widget
     */
    public static IWidget createPage(PagedWidget.Controller controller) {
        ParentWidget<?> page = new ParentWidget<>().size(PAGE_WIDTH, PAGE_HEIGHT);
        page.child(UtilityUiStyle.section(0, 0, TARGET_W + 8, PAGE_HEIGHT));
        page.child(UtilityUiStyle.section(FORM_X - 4, 0, FORM_W + 8, PAGE_HEIGHT));
        page.child(
            IKey.lang("gtit.terminal.ui.recipients")
                .asWidget()
                .pos(6, 5)
                .size(TARGET_W, 12));
        page.child(
            IKey.lang("gtit.terminal.ui.mail")
                .asWidget()
                .pos(FORM_X + 4, 5)
                .size(FORM_W, 12));
        page.child(createTargetSection()); // 目标玩家选择区
        page.child(createFormSection()); // 标题/正文/奖励ID 输入 + 附件说明
        page.child(createButtonSection()); // 五个动作按钮
        page.child(createTemplateSection()); // 首登模板信息区

        return page;
    }

    // ==================== 目标玩家选择区 ====================

    /** 目标行 + 在线玩家列表（4 行热区）+ 翻页行 */
    private static IWidget createTargetSection() {
        ParentWidget<?> section = new ParentWidget<>().pos(4, 19)
            .size(TARGET_W, PLAYER_PAGER_Y + PAGER_BTN_H);

        // 目标标签 + 选中玩家显示
        section.child(
            new TextWidget<>(mailLabel("recipient")).pos(2, 1)
                .size(LABEL_W - 4, 9)
                .scale(0.8f)
                .shadow(false));
        section.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> selectedPlayer.isEmpty() ? EnumChatFormatting.DARK_GRAY + mailLabel("choose_player").get()
                        : EnumChatFormatting.DARK_GREEN + selectedPlayer)).pos(34, 1)
                            .size(TARGET_W - 36, 9)
                            .scale(0.8f)
                            .shadow(false));

        // 空列表提示（仅快照为空时显示）
        section.child(
            new TextWidget<>(mailLabel("empty_players").style(EnumChatFormatting.DARK_GRAY)).pos(0, 26)
                .size(TARGET_W, 9)
                .textAlign(Alignment.Center)
                .scale(0.8f)
                .shadow(false)
                .setEnabledIf(w -> onlinePlayers().isEmpty()));

        // 4 行玩家名热区按钮（点击选中；选中行绿字）
        for (int i = 0; i < PLAYERS_VISIBLE; i++) {
            final int index = i;
            int y = PLAYERS_Y + index * PLAYER_ROW_H;
            section.child(
                new TerminalButton().pos(0, y)
                    .size(TARGET_W, PLAYER_ROW_H - 1)
                    .selected(() -> selectedPlayer.equals(playerAt(index)))
                    .overlay(IKey.dynamic(() -> {
                        String name = playerAt(index);
                        if (name == null) return "";
                        return name.equals(selectedPlayer) ? EnumChatFormatting.GREEN + name : name;
                    }))
                    .onMouseTapped(mouse -> {
                        String name = playerAt(index);
                        if (mouse == 0 && name != null) {
                            selectedPlayer = name;
                            return true;
                        }
                        return false;
                    })
                    .setEnabledIf(w -> playerAt(index) != null));
        }

        // 翻页行：上一页 / 页码 / 下一页
        int pagerX = (TARGET_W - (PAGER_BTN_W * 2 + 22)) / 2;
        section.child(
            new TerminalButton().pos(pagerX, PLAYER_PAGER_Y)
                .size(PAGER_BTN_W, PAGER_BTN_H)
                .available(() -> playerListPage > 0)
                .overlay(IKey.str("<"))
                .onMouseTapped(mouse -> {
                    if (mouse == 0 && playerListPage > 0) {
                        playerListPage--;
                        return true;
                    }
                    return false;
                }));
        section.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> EnumChatFormatting.DARK_GRAY + String.valueOf(Math.min(playerListPage, maxPlayerPage()) + 1)
                        + "/"
                        + (maxPlayerPage() + 1))).pos(pagerX + PAGER_BTN_W + 2, PLAYER_PAGER_Y + 2)
                            .size(18, 9)
                            .textAlign(Alignment.Center)
                            .scale(0.75f)
                            .shadow(false));
        section.child(
            new TerminalButton().pos(pagerX + PAGER_BTN_W + 22, PLAYER_PAGER_Y)
                .size(PAGER_BTN_W, PAGER_BTN_H)
                .available(() -> playerListPage < maxPlayerPage())
                .overlay(IKey.str(">"))
                .onMouseTapped(mouse -> {
                    if (mouse == 0 && playerListPage < maxPlayerPage()) {
                        playerListPage++;
                        return true;
                    }
                    return false;
                }));

        return section;
    }

    // ==================== 表单区 ====================

    /** 标题/正文/奖励ID 三行输入框（草稿绑定）+ 附件说明行 */
    private static IWidget createFormSection() {
        ParentWidget<?> section = new ParentWidget<>().pos(FORM_X, 0)
            .size(FORM_W, PAGE_HEIGHT);

        // 标题
        section.child(
            new TextWidget<>(mailLabel("subject")).pos(2, TITLE_Y + 2)
                .size(FIELD_X - 7, 9)
                .scale(0.8f)
                .shadow(false));
        TextFieldWidget titleField = new UtilityControls.Field()
            .value(new StringValue.Dynamic(() -> draftTitle, val -> draftTitle = val))
            .setMaxLength(TerminalActionPacket.MAX_TEXT1_LENGTH);
        titleField.pos(FIELD_X, TITLE_Y)
            .size(FIELD_W, FIELD_H);
        titleField.tooltipBuilder(t -> {
            t.addLine(mailLabel("subject_hint"));
            t.addLine(mailLabel("length", TerminalActionPacket.MAX_TEXT1_LENGTH).style(EnumChatFormatting.GRAY));
        });
        titleField.tooltipAutoUpdate(true);
        section.child(titleField);

        // 正文
        section.child(
            new TextWidget<>(mailLabel("body")).pos(2, BODY_Y + 2)
                .size(FIELD_X - 7, 9)
                .scale(0.8f)
                .shadow(false));
        TextFieldWidget bodyField = new UtilityControls.Field()
            .value(new StringValue.Dynamic(() -> draftBody, val -> draftBody = val))
            .setMaxLength(TerminalActionPacket.MAX_TEXT2_LENGTH);
        bodyField.pos(FIELD_X, BODY_Y)
            .size(FIELD_W, FIELD_H);
        bodyField.tooltipBuilder(t -> {
            t.addLine(mailLabel("body_hint"));
            t.addLine(mailLabel("length", TerminalActionPacket.MAX_TEXT2_LENGTH).style(EnumChatFormatting.GRAY));
        });
        bodyField.tooltipAutoUpdate(true);
        section.child(bodyField);

        // 奖励ID（发布一次性奖励用）
        section.child(
            new TextWidget<>(mailLabel("reward_id")).pos(2, REWARD_ID_Y + 2)
                .size(FIELD_X - 7, 9)
                .scale(0.8f)
                .shadow(false));
        TextFieldWidget rewardIdField = new UtilityControls.Field()
            .value(new StringValue.Dynamic(() -> draftRewardId, val -> draftRewardId = val))
            .setMaxLength(TerminalActionPacket.MAX_TEXT3_LENGTH);
        rewardIdField.pos(FIELD_X, REWARD_ID_Y)
            .size(FIELD_W, FIELD_H);
        rewardIdField.tooltipBuilder(t -> {
            t.addLine(mailLabel("reward_id_hint"));
            t.addLine(mailLabel("length", TerminalActionPacket.MAX_TEXT3_LENGTH).style(EnumChatFormatting.GRAY));
        });
        rewardIdField.tooltipAutoUpdate(true);
        section.child(rewardIdField);

        // 附件说明（附件在服务端读取管理员手持物品，客户端不传物品数据）
        section.child(
            new TextWidget<>(mailLabel("attachment_hint").style(EnumChatFormatting.DARK_GRAY)).pos(2, HINT_Y)
                .size(FORM_W - 4, 8)
                .scale(0.65f)
                .shadow(false));

        return section;
    }

    // ==================== 按钮区 ====================

    /** 五个动作按钮：发送 / 查询 / 设置首登 / 清除首登（确认）/ 发布一次性（确认） */
    private static IWidget createButtonSection() {
        ParentWidget<?> section = new ParentWidget<>().pos(FORM_X, 0)
            .size(FORM_W, PAGE_HEIGHT);

        // 发送邮件（目标 = 选中玩家；未选中不发包）
        section.child(
            new TerminalButton().pos(6, BTN_ROW1_Y)
                .size(BTN_W, BTN_H)
                .available(
                    () -> !selectedPlayer.isEmpty() && !draftTitle.trim()
                        .isEmpty() && actionReady())
                .overlay(mailLabel("send"))
                .tooltipBuilder(t -> {
                    t.addLine(mailLabel("send_hint"));
                    t.addLine(mailLabel("attachment_hint").style(EnumChatFormatting.GRAY));
                })
                .tooltipAutoUpdate(true)
                .onMouseTapped(
                    mouse -> trySendAction(
                        mouse,
                        TerminalActionHandler.ACTION_MAIL_SEND,
                        selectedPlayer,
                        draftTitle,
                        draftBody,
                        "")));

        // 查询模板（服务端推送首登模板到信息区）
        section.child(
            new TerminalButton().pos(FORM_W - BTN_W - 6, BTN_ROW1_Y)
                .size(BTN_W, BTN_H)
                .name("terminal-mail-query")
                .available(TerminalMailPage::actionReady)
                .overlay(mailLabel("query_template"))
                .tooltipBuilder(t -> t.addLine(mailLabel("query_hint").style(EnumChatFormatting.GRAY)))
                .tooltipAutoUpdate(true)
                .onMouseTapped(
                    mouse -> trySendAction(mouse, TerminalActionHandler.ACTION_MAIL_FIRST_QUERY, "", "", "", "")));

        // 设置首登模板（覆盖旧的；标题必填）
        section.child(
            new TerminalButton().pos(6, BTN_ROW2_Y)
                .size(BTN_W, BTN_H)
                .available(
                    () -> !draftTitle.trim()
                        .isEmpty() && actionReady())
                .overlay(mailLabel("set_template"))
                .tooltipBuilder(t -> { t.addLine(mailLabel("set_hint")); })
                .tooltipAutoUpdate(true)
                .onMouseTapped(
                    mouse -> trySendAction(
                        mouse,
                        TerminalActionHandler.ACTION_MAIL_FIRST_SET,
                        "",
                        draftTitle,
                        draftBody,
                        "")));

        // 清除首登模板（二次确认；未确认不发包）
        ButtonWidget<?> clearBtn = new TerminalButton().pos(FORM_W - BTN_W - 6, BTN_ROW2_Y)
            .size(BTN_W, BTN_H)
            .available(TerminalMailPage::actionReady)
            .overlay(mailLabel("clear_template"));
        clearBtn.tooltipBuilder(t -> t.addLine(mailLabel("clear_hint").style(EnumChatFormatting.RED)));
        clearBtn.tooltipAutoUpdate(true);
        clearBtn.onMouseTapped(mouse -> {
            if (mouse != 0) return false;
            openConfirmDialog(
                clearBtn,
                mailLabel("confirm_clear").get(),
                () -> sendActionNow(TerminalActionHandler.ACTION_MAIL_FIRST_CLEAR, "", "", "", ""));
            return true;
        });
        section.child(clearBtn);

        // 发布一次性奖励（二次确认；未确认不发包；奖励ID 必填本地预检）
        ButtonWidget<?> onceBtn = new TerminalButton().pos(6, BTN_ROW3_Y)
            .size(BTN_FULL_W, BTN_H)
            .available(
                () -> !draftTitle.trim()
                    .isEmpty()
                    && !draftRewardId.trim()
                        .isEmpty()
                    && actionReady())
            .overlay(mailLabel("publish"));
        onceBtn.tooltipBuilder(t -> {
            t.addLine(mailLabel("publish_hint"));
            t.addLine(mailLabel("publish_timing").style(EnumChatFormatting.GRAY));
        });
        onceBtn.tooltipAutoUpdate(true);
        onceBtn.onMouseTapped(mouse -> {
            if (mouse != 0 || draftRewardId.trim()
                .isEmpty()) {
                return true;
            }
            openConfirmDialog(
                onceBtn,
                mailLabel("confirm_publish").get(),
                () -> sendActionNow(
                    TerminalActionHandler.ACTION_MAIL_ONCE,
                    "",
                    draftTitle,
                    draftBody,
                    draftRewardId.trim()));
            return true;
        });
        section.child(onceBtn);

        return section;
    }

    // ==================== 模板信息区 ====================

    /** 首登模板信息区：标题/正文首行/是否带附件（IKey.dynamic 绑定客户端缓存） */
    private static IWidget createTemplateSection() {
        ParentWidget<?> section = new ParentWidget<>().pos(4, 0)
            .size(TARGET_W, PAGE_HEIGHT);

        section.child(
            new TextWidget<>(mailLabel("template_heading").style(EnumChatFormatting.DARK_GRAY))
                .pos(0, TEMPLATE_HEADER_Y)
                .size(TARGET_W, 9)
                .textAlign(Alignment.Center)
                .scale(0.75f)
                .shadow(false));
        section.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> EnumChatFormatting.DARK_GRAY + mailLabel("subject").get()
                        + " "
                        + (TerminalClientData.getMailTemplateTitle()
                            .isEmpty() ? EnumChatFormatting.DARK_GRAY + mailLabel("template_no_data").get()
                                : TerminalGui.fitLine(TerminalClientData.getMailTemplateTitle(), TARGET_W - 38, 0.8f))))
                                    .pos(4, TEMPLATE_TITLE_Y)
                                    .size(TARGET_W - 8, 9)
                                    .scale(0.8f)
                                    .tooltipBuilder(t -> t.addLine(IKey.str(TerminalClientData.getMailTemplateTitle())))
                                    .tooltipAutoUpdate(true)
                                    .shadow(false));
        section.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> EnumChatFormatting.DARK_GRAY + mailLabel("body").get()
                        + " "
                        + (TerminalClientData.getMailTemplateBody()
                            .isEmpty()
                                ? EnumChatFormatting.DARK_GRAY + mailLabel("template_empty").get()
                                : TerminalGui.fitLine(
                                    firstBodyLine(TerminalClientData.getMailTemplateBody()),
                                    TARGET_W - 38,
                                    0.8f)))).pos(4, TEMPLATE_BODY_Y)
                                        .size(TARGET_W - 8, 9)
                                        .scale(0.8f)
                                        .tooltipBuilder(
                                            t -> t.addLine(IKey.str(TerminalClientData.getMailTemplateBody())))
                                        .tooltipAutoUpdate(true)
                                        .shadow(false));
        section.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> EnumChatFormatting.DARK_GRAY + mailLabel("attachment").get()
                        + " "
                        + (TerminalClientData.isMailTemplateHasAttachment()
                            ? EnumChatFormatting.DARK_GREEN + mailLabel("template_has_attachment").get()
                            : EnumChatFormatting.RED + mailLabel("template_empty").get()))).pos(4, TEMPLATE_ATTACH_Y)
                                .size(TARGET_W - 8, 9)
                                .scale(0.8f)
                                .shadow(false));

        return section;
    }

    // ==================== 动作发送与二次确认 ====================

    private static boolean actionReady() {
        return System.currentTimeMillis() - lastActionAt >= ACTION_COOLDOWN_MS;
    }

    /**
     * 按钮点击统一入口：本地预检 + 1.5s 冷却 + 发包
     *
     * @return true 表示点击已消费（MUI2 约定阻止事件继续传播）
     */
    private static boolean trySendAction(int mouse, int action, String target, String text1, String text2,
        String text3) {
        if (mouse != 0) return false;
        sendActionNow(action, target, text1, text2, text3);
        return true;
    }

    /** 冷却检查后发包（冷却中静默忽略，防连点重复发包） */
    private static void sendActionNow(int action, String target, String text1, String text2, String text3) {
        long now = System.currentTimeMillis();
        if (now - lastActionAt < ACTION_COOLDOWN_MS) return;
        lastActionAt = now;
        TerminalNetworkManager.sendAction(action, target, 0, text1, text2, text3);
    }

    /**
     * 打开二次确认弹框（纯客户端 Dialog；范式参照 {@code gui/vm/edit/TradeEditor} 的
     * {@code TerminalConfirmationDialog} + {@code IPanelHandler.simple} 用法，
     * 以触发按钮所在屏幕的主面板为宿主）
     */
    private static void openConfirmDialog(ButtonWidget<?> anchor, String message, Runnable onConfirm) {
        ModularScreen screen = anchor.getScreen();
        if (screen == null) return;
        TerminalConfirmationDialog dialog = new TerminalConfirmationDialog("gtit_terminal:mail_confirm");
        dialog.setParams(message, onConfirm);
        IPanelHandler.simple(screen.getMainPanel(), (parent, player) -> dialog, true)
            .openPanel();
    }

    // ==================== 数据辅助（动态 Supplier 调用） ====================

    /** 在线玩家名快照（不可变副本） */
    private static List<String> onlinePlayers() {
        return TerminalClientData.getOnlinePlayers();
    }

    /** 玩家列表最大页码（0 起；快照为空时 0） */
    private static int maxPlayerPage() {
        int size = onlinePlayers().size();
        return size == 0 ? 0 : (size - 1) / PLAYERS_VISIBLE;
    }

    /** 当前页第 index 行的玩家名（页码先 clamp 防越界；越界返回 null） */
    private static String playerAt(int index) {
        List<String> names = onlinePlayers();
        int page = Math.min(playerListPage, maxPlayerPage());
        int i = page * PLAYERS_VISIBLE + index;
        return i >= 0 && i < names.size() ? names.get(i) : null;
    }

    /** 正文首行（多行正文按 \n 取第一行，供信息区单行展示） */
    private static String firstBodyLine(String body) {
        String line = body.split("\n", 2)[0];
        return line.isEmpty() ? mailLabel("template_empty").get() : line;
    }
}

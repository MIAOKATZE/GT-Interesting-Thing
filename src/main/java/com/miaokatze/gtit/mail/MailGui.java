// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mail;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.sizer.Unit;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtit.client.gui.NekoComposeTextEditor;
import com.miaokatze.gtit.client.gui.NekoGuiTextures;
import com.miaokatze.gtit.client.gui.NekoTradeItemDisplayWidget;
import com.miaokatze.gtit.client.gui.NekoVendingTheme;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Client-side inbox and composer. Mail actions are validated by MailManager. */
public class MailGui {

    // ==================== 布局常量 ====================

    /** 邮件内容区宽度 */
    public static final int PAGE_WIDTH = 248;
    /** 邮件内容区高度 */
    public static final int PAGE_HEIGHT = 232;

    private static final int INNER_Y = 20;
    private static final int INNER_HEIGHT = MailPageLayout.HEIGHT;

    /** 条目宽（页面左右各留 2px） */
    private static final int ENTRY_W = PAGE_WIDTH - 4;
    /** 条目 X */
    private static final int ENTRY_X = 2;
    private static final int ENTRY_H = MailPageLayout.ENTRY_HEIGHT;
    private static final int PAGER_BTN_W = 20;
    private static final int PAGER_BTN_H = MailPageLayout.PAGER_HEIGHT;
    private static final int DETAIL_W = ENTRY_W;

    /** 附件槽边长（与 slot.png 素材一致） */
    private static final int SLOT_SIZE = 18;
    /** 附件槽间距 */
    private static final int SLOT_GAP = 2;
    private static final int CLAIM_W = 43;
    private static final int CLAIM_H = 20;
    // ---- 写邮件视图（内层页面局部坐标） ----

    /** 输入框高 */
    private static final int FIELD_H = 14;
    /** 输入框 X（标签列右侧） */
    private static final int FIELD_X = 44;
    /** 输入框宽 */
    private static final int FIELD_W = PAGE_WIDTH - FIELD_X - 4;
    /** 正文编辑器 Y */
    private static final int EDITOR_Y = 50;
    /** 正文编辑器高 */
    private static final int EDITOR_H = 106;
    /** 发送/清空按钮行 Y */
    private static final int COMPOSE_BTN_Y = 182;

    /** 发送冷却（毫秒，客户端防抖，防连点重复寄出） */
    private static final long COMPOSE_COOLDOWN_MS = 1500L;

    // ==================== 颜色常量（ARGB） ====================

    /** 选中条目高亮框色 */
    private static final int COLOR_SELECTED_FRAME = 0xffb78240;
    /** 详情底纹填充色（米白，替代 v1.7.2 的 paper.png 底图——高度压缩后底图不再适用） */
    private static final int COLOR_PAPER_FILL = 0xFFF5EBD7;
    /** 详情底纹边框色（棕） */
    private static final int COLOR_PAPER_FRAME = 0xFF8B6F47;
    /** 详情正文颜色（米白底上的深棕色） */
    private static final int COLOR_CONTENT = 0xff493420;
    /** 详情次要信息颜色（发件人/时间） */
    private static final int COLOR_META = 0xff725238;

    /** 列表过滤：全部（不过滤） */
    private static final String FILTER_ALL = null;

    /** 邮件时间格式（MM-dd HH:mm） */
    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT);

    // ==================== 写邮件草稿（客户端本地状态，GUI 重开保留） ====================

    /** 草稿：收件人名（TextFieldWidget 绑定） */
    private static String composeRecipient = "";
    /** 草稿：标题（TextFieldWidget 绑定） */
    private static String composeTitle = "";
    /** 草稿：正文（编辑器变化监听器回写，GUI 重建后据此恢复） */
    private static String composeContent = "";
    /** 上次发送时间戳（客户端发送冷却） */
    private static long lastComposeSendMs;

    private MailGui() {}

    // ==================== 页面构建入口 ====================

    /**
     * 构建邮件页（供 {@code NekoVMGuiV2} 主内容 PagedWidget 添加为页 3）
     *
     * @param machine       触发机器的 GT TileEntity（写邮件附件=机器输入槽定位；可为 null，
     *                      null 时写邮件发送按钮禁用）
     * @param subController 邮件 sub-page 分页控制器（{@code NekoVMGuiV2#mailPageController}，
     *                      左侧 sub-tab 标签列与本 PagedWidget 共用）
     * @return 邮件页根 Widget
     */
    public static IWidget createMailPage(IGregTechTileEntity machine, PagedWidget.Controller subController) {
        ParentWidget<?> page = new ParentWidget<>().size(PAGE_WIDTH, PAGE_HEIGHT);

        page.child(createTitle()); // 标题 + 未读数（公共区域）
        page.child(createSubPagedWidget(machine, subController)); // 内层 5 sub-page

        return page;
    }

    /**
     * 内层 sub-page PagedWidget：页 0-3 = 类型过滤列表视图，页 4 = 写邮件视图
     */
    private static IWidget createSubPagedWidget(IGregTechTileEntity machine, PagedWidget.Controller subController) {
        PagedWidget<?> subPaged = new PagedWidget<>().name("mailSubPaged")
            .pos(0, INNER_Y)
            .size(PAGE_WIDTH, INNER_HEIGHT)
            .controller(subController);

        // 页 0-3：全部/系统/玩家/管理员（同一模板，仅过滤类型不同）
        subPaged.addPage(createMailListView(FILTER_ALL));
        subPaged.addPage(createMailListView(Mail.TYPE_SYSTEM));
        subPaged.addPage(createMailListView(Mail.TYPE_PLAYER));
        subPaged.addPage(createMailListView(Mail.TYPE_ADMIN));
        // 页 4：写邮件
        subPaged.addPage(createComposeView(machine));

        return subPaged;
    }

    // ==================== 标题 ====================

    /** 未读数在标题右侧，无未读时隐藏。 */
    private static IWidget createTitle() {
        ParentWidget<?> bar = new ParentWidget<>().pos(0, 3)
            .size(PAGE_WIDTH, 12);
        bar.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.title"))).pos(0, 0)
                .size(PAGE_WIDTH, 12)
                .textAlign(Alignment.Center)
                .shadow(false));
        bar.child(
            new TextWidget<>(
                IKey.dynamic(
                    () -> MailClientData.getUnreadCount() > 0
                        ? NekoVendingTheme.text("mail.unread", MailClientData.getUnreadCount())
                        : "")).pos(0, 2)
                            .size(PAGE_WIDTH - 4, 9)
                            .textAlign(Alignment.CenterRight)
                            .scale(0.85f)
                            .color(COLOR_META)
                            .shadow(false));
        return bar;
    }

    // ==================== 列表视图（页 0-3 共用模板） ====================

    private static IWidget createMailListView(String filterType) {
        Inbox inbox = new Inbox(filterType);
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);
        view.child(createMailList(inbox));
        view.child(createPager(inbox));
        view.child(createDetailArea(inbox));
        view.onUpdateListener(w -> { if (inbox.refresh()) w.scheduleResize(); });
        return view;
    }

    private static IWidget createMailList(Inbox inbox) {
        ParentWidget<?> list = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);
        list.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.empty"))).center()
                .size(PAGE_WIDTH, 12)
                .textAlign(Alignment.Center)
                .color(COLOR_META)
                .shadow(false)
                .setEnabledIf(w -> inbox.layout.rows == 0));

        for (int i = 0; i < MailPageLayout.ENTRIES; i++) {
            final int index = i;
            int y = index * MailPageLayout.PITCH;

            // 条目底按钮（点击选中 + 未读时发已读请求）
            list.child(
                new ButtonWidget<>().pos(ENTRY_X, y)
                    .size(ENTRY_W, ENTRY_H)
                    .background(NekoVendingTheme.row(() -> entrySelected(inbox, index)))
                    .hoverBackground(NekoVendingTheme.row(() -> entrySelected(inbox, index), true))
                    .tooltipBuilder(t -> entryTooltip(t, inbox, index))
                    .tooltipAutoUpdate(true)
                    .onMouseTapped(mouse -> {
                        Mail mail = entryMail(inbox, index);
                        if (mouse == 0 && mail != null) {
                            MailClientData.setSelectedMailId(mail.getId());
                            if (!mail.isRead()) {
                                MailNetworkManager.sendActionToServer(MailActionPacket.ACTION_READ, mail.getId());
                            }
                            return true;
                        }
                        return false;
                    })
                    .setEnabledIf(w -> entryMail(inbox, index) != null));

            // 邮件图标（未读=闭合信封，已读=开封信封）
            list.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> entryIcon(inbox, index))).pos(ENTRY_X + 4, y + 5)
                    .size(16, 16)
                    .setEnabledIf(w -> entryMail(inbox, index) != null));

            // 标题
            list.child(
                new TextWidget<>(IKey.dynamic(() -> entryTitle(inbox, index))).pos(ENTRY_X + 24, y + 3)
                    .size(ENTRY_W - 44, 10)
                    .scale(0.9f)
                    .color(() -> entryTitleColor(inbox, index))
                    .shadow(false)
                    .setEnabledIf(w -> entryMail(inbox, index) != null));

            // 发件人 + 日期（第二行，提亮灰小字）
            list.child(
                new TextWidget<>(IKey.dynamic(() -> entryMeta(inbox, index))).pos(ENTRY_X + 24, y + 14)
                    .size(ENTRY_W - 44, 9)
                    .scale(0.8f)
                    .color(NekoVendingTheme.MUTED)
                    .shadow(false)
                    .setEnabledIf(w -> entryMail(inbox, index) != null));

            // 未读亮点（右侧，仅未读显示）
            list.child(new IDrawable.DrawableWidget((context, dx, dy, w, h, theme) -> {
                GuiDraw.drawRect(dx + 2, dy + 1, 4, 6, NekoVendingTheme.GOLD);
                GuiDraw.drawRect(dx + 1, dy + 2, 6, 4, NekoVendingTheme.GOLD);
            }).pos(ENTRY_X + ENTRY_W - 14, y + 9)
                .size(8, 8)
                .setEnabledIf(w -> {
                    Mail mail = entryMail(inbox, index);
                    return mail != null && !mail.isRead();
                }));

            // 选中高亮框（仅选中条目显示）
            list.child(new IDrawable.DrawableWidget((context, dx, dy, w, h, theme) -> {
                Mail mail = entryMail(inbox, index);
                if (mail == null || !mail.getId()
                    .equals(MailClientData.getSelectedMailId())) return;
                drawFrame(dx, dy, w, h, COLOR_SELECTED_FRAME);
            }).pos(ENTRY_X - 1, y - 1)
                .size(ENTRY_W + 2, ENTRY_H + 2));
        }
        return list;
    }

    /** 条目 tooltip：标题 + 类型 + 发件人 + 时间 + 附件提示 */
    private static void entryTooltip(com.cleanroommc.modularui.screen.RichTooltip t, Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        if (mail == null) return;
        t.addLine(IKey.str(EnumChatFormatting.GOLD + mail.getTitle()));
        t.addLine(
            IKey.str(
                EnumChatFormatting.GRAY + NekoVendingTheme.text(
                    "mail.entry_meta_tip",
                    typeDisplayName(mail.getType()),
                    mail.getSender(),
                    TIME_FORMAT.format(new Date(mail.getTimestamp())))));
        if (mail.hasUnclaimedAttachments()) {
            t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("mail.has_attachments")));
        }
        t.addLine(IKey.str(EnumChatFormatting.AQUA + NekoVendingTheme.text("mail.click_detail")));
    }

    // ==================== 翻页行 ====================

    private static IWidget createPager(Inbox inbox) {
        ParentWidget<?> row = new ParentWidget<>().top(() -> inbox.layout.pagerY, Unit.Measure.PIXEL)
            .size(PAGE_WIDTH, PAGER_BTN_H)
            .setEnabledIf(w -> inbox.layout.lastPage > 0);
        for (int delta : new int[] { -1, 1 }) {
            row.child(NekoVendingTheme.button(() -> delta < 0 ? "<" : ">", () -> {
                MailClientData.setListPage(inbox.layout.page + delta);
                MailClientData.setSelectedMailId("");
            }, () -> false, () -> delta < 0 ? inbox.layout.page > 0 : inbox.layout.page < inbox.layout.lastPage)
                .pos(PAGE_WIDTH / 2 + (delta < 0 ? -40 : 20), 0)
                .size(PAGER_BTN_W, PAGER_BTN_H));
        }
        row.child(
            new TextWidget<>(IKey.dynamic(() -> (inbox.layout.page + 1) + "/" + (inbox.layout.lastPage + 1)))
                .pos(PAGE_WIDTH / 2 - 17, 1)
                .size(34, 10)
                .textAlign(Alignment.Center)
                .scale(0.85f)
                .color(COLOR_META)
                .shadow(false));
        return row;
    }

    private static IWidget createDetailArea(Inbox inbox) {
        ParentWidget<?> detail = new ParentWidget<>().left(2)
            .top(() -> inbox.layout.detailY, Unit.Measure.PIXEL)
            .width(DETAIL_W)
            .bottom(0)
            .setEnabledIf(w -> inbox.layout.rows > 0);

        detail.background((context, dx, dy, w, h, theme) -> {
            GuiDraw.drawRect(dx, dy, w, h, COLOR_PAPER_FILL);
            drawFrame(dx, dy, w, h, COLOR_PAPER_FRAME);
            if (selectedMail(inbox) != null) GuiDraw.drawRect(dx + 8, dy + 23, w - 16, 1, 0xffd9c49d);
        });

        // 未选中提示（仅无选中邮件时显示）
        detail.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.select_hint"))).center()
                .size(DETAIL_W, 12)
                .textAlign(Alignment.Center)
                .shadow(false)
                .setEnabledIf(w -> selectedMail(inbox) == null));

        // 详情标题（居中，深棕色）
        detail.child(new TextWidget<>(IKey.dynamic(() -> {
            Mail mail = selectedMail(inbox);
            return mail == null ? "" : NekoTradeItemDisplayWidget.fit(mail.getTitle(), DETAIL_W - 12, 1f);
        })).pos(4, 3)
            .size(DETAIL_W - 8, 10)
            .tooltipBuilder(t -> {
                Mail mail = selectedMail(inbox);
                if (mail != null
                    && Minecraft.getMinecraft().fontRenderer.getStringWidth(mail.getTitle()) > DETAIL_W - 12) {
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + mail.getTitle()));
                }
            })
            .tooltipAutoUpdate(true)
            .textAlign(Alignment.Center)
            .shadow(false)
            .setEnabledIf(w -> selectedMail(inbox) != null));

        // 发件人 + 时间 + 类型
        detail.child(new TextWidget<>(IKey.dynamic(() -> {
            Mail mail = selectedMail(inbox);
            if (mail == null) return "";
            return NekoTradeItemDisplayWidget.fit(
                NekoVendingTheme.text(
                    "mail.detail_meta",
                    mail.getSender(),
                    TIME_FORMAT.format(new Date(mail.getTimestamp())),
                    typeDisplayName(mail.getType())),
                DETAIL_W - 12,
                .8f);
        })).pos(4, 14)
            .size(DETAIL_W - 8, 8)
            .textAlign(Alignment.Center)
            .scale(0.8f)
            .color(COLOR_META)
            .shadow(false)
            .setEnabledIf(w -> selectedMail(inbox) != null));

        LetterBody body = new LetterBody(inbox);
        for (int i = 0; i < MailPageLayout.MAX_LINES; i++) {
            final int line = i;
            detail.child(
                new TextWidget<>(IKey.dynamic(() -> body.line(line)))
                    .pos(8, MailPageLayout.BODY_TOP + i * MailPageLayout.LINE_HEIGHT)
                    .size(DETAIL_W - 16, MailPageLayout.LINE_HEIGHT)
                    .scale(LetterBody.SCALE)
                    .color(COLOR_CONTENT)
                    .shadow(false)
                    .setEnabledIf(w -> line < inbox.layout.lines && selectedMail(inbox) != null));
        }

        ParentWidget<?> footer = new ParentWidget<>().bottom(0)
            .size(DETAIL_W, MailPageLayout.FOOTER_HEIGHT);
        footer.background((ctx, x, y, w, h, theme) -> GuiDraw.drawRect(x + 8, y, w - 16, 1, 0xffd9c49d));
        detail.child(footer);
        footer.child(
            new TextWidget<>(IKey.dynamic(body::pageLabel)).pos(22, 12)
                .size(28, 10)
                .textAlign(Alignment.Center)
                .scale(.8f)
                .color(COLOR_META)
                .shadow(false));
        for (int delta : new int[] { -1, 1 }) {
            footer.child(
                NekoVendingTheme
                    .button(
                        () -> delta < 0 ? "<" : ">",
                        () -> body.page += delta,
                        () -> false,
                        () -> body.canTurn(delta))
                    .pos(delta < 0 ? 5 : 49, 8)
                    .size(18, 18)
                    .setEnabledIf(w -> body.hasPages()));
        }

        // 附件槽（最多 MAX_ATTACHMENTS 格；槽底 + 物品图标叠加）
        int slotsW = MailManager.MAX_ATTACHMENTS * (SLOT_SIZE + SLOT_GAP) - SLOT_GAP;
        int slotX = (DETAIL_W - slotsW) / 2;
        for (int i = 0; i < MailManager.MAX_ATTACHMENTS; i++) {
            final int index = i;
            int x = slotX + i * (SLOT_SIZE + SLOT_GAP);
            footer.child(
                new IDrawable.DrawableWidget(NekoVendingTheme.SLOT).pos(x, 8)
                    .size(SLOT_SIZE, SLOT_SIZE)
                    .setEnabledIf(w -> selectedMail(inbox) != null && attachmentStack(index) != null));
            footer.child(
                new IDrawable.DrawableWidget(new DynamicDrawable(() -> attachmentItem(index))).pos(x + 1, 9)
                    .size(16, 16)
                    .tooltipBuilder(t -> attachmentTooltip(t, index))
                    .tooltipAutoUpdate(true)
                    .setEnabledIf(w -> selectedMail(inbox) != null && attachmentStack(index) != null));
        }

        // 领取附件按钮（仅有待领取附件时可用）
        footer.child(
            new ButtonWidget<>().pos(DETAIL_W - CLAIM_W - 25, 7)
                .size(CLAIM_W, CLAIM_H)
                .background(NekoVendingTheme.face(MailGui::claimAvailable, MailGui::claimAvailable, false))
                .hoverBackground(NekoVendingTheme.face(MailGui::claimAvailable, MailGui::claimAvailable, true))
                .overlay(IKey.dynamic(() -> {
                    Mail mail = selectedMail(inbox);
                    return mail == null || mail.getAttachments()
                        .isEmpty() ? NekoVendingTheme.text("mail.no_attach")
                            : mail.hasUnclaimedAttachments() ? NekoVendingTheme.text("mail.claim")
                                : NekoVendingTheme.text("mail.claimed");
                })
                    .color(() -> claimAvailable() ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                    .shadow(false))
                .tooltipBuilder(t -> {
                    Mail mail = selectedMail(inbox);
                    if (mail != null && mail.hasUnclaimedAttachments()) {
                        t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("mail.claim_all_tip")));
                    }
                })
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    Mail mail = selectedMail(inbox);
                    if (mouse == 0 && mail != null && mail.hasUnclaimedAttachments()) {
                        MailNetworkManager.sendActionToServer(MailActionPacket.ACTION_CLAIM, mail.getId());
                        return true;
                    }
                    return false;
                })
                .setEnabledIf(w -> selectedMail(inbox) != null));

        // 删除按钮（选中邮件即显示；有未领取附件时服务端会拒绝并提示）
        footer.child(
            new ButtonWidget<>().pos(DETAIL_W - 21, 9)
                .size(16, 16)
                .background(IDrawable.EMPTY)
                .hoverBackground(NekoVendingTheme.HOVER)
                .overlay(NekoGuiTextures.MAIL_TRASH)
                .tooltipBuilder(t -> {
                    t.addLine(IKey.str(EnumChatFormatting.RED + NekoVendingTheme.text("mail.delete_tip")));
                    Mail mail = selectedMail(inbox);
                    if (mail != null && mail.hasUnclaimedAttachments()) {
                        t.addLine(IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("mail.claim_first_tip")));
                    }
                })
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    Mail mail = selectedMail(inbox);
                    if (mouse == 0 && mail != null && !mail.hasUnclaimedAttachments()) {
                        MailNetworkManager.sendActionToServer(MailActionPacket.ACTION_DELETE, mail.getId());
                        return true;
                    }
                    return false;
                })
                .setEnabledIf(w -> selectedMail(inbox) != null));

        return detail;
    }

    // ==================== 写邮件视图（页 4） ====================

    /**
     * 写邮件视图：收件人/标题单行输入 + 正文多行编辑器 + 附件说明 + 发送/清空按钮。
     * <p>
     * 附件机制：寄出时服务端自动取触发机器输入槽的非空物品（≤
     * {@link MailManager#MAX_ATTACHMENTS} 格）作为附件，<b>仅投递成功后</b>才清除槽位——
     * 收件人不存在/邮箱满/空邮件时物品原样保留。
     * 草稿（收件人/标题/正文）存于客户端静态字段，GUI 关闭重开后保留。
     */
    private static IWidget createComposeView(final IGregTechTileEntity machine) {
        ParentWidget<?> view = new ParentWidget<>().size(PAGE_WIDTH, INNER_HEIGHT);

        // ---- 收件人 ----
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.to_label"))).pos(4, 3)
                .size(38, 10)
                .shadow(false));
        TextFieldWidget recipientField = new TextFieldWidget()
            .value(new StringValue.Dynamic(() -> composeRecipient, val -> composeRecipient = val))
            .autoUpdateOnChange(true)
            .setMaxLength(MailActionPacket.MAX_RECIPIENT_LENGTH);
        recipientField.pos(FIELD_X, 0)
            .size(FIELD_W, FIELD_H);
        recipientField.tooltipBuilder(t -> {
            t.addLine(IKey.str(NekoVendingTheme.text("mail.to_tip")));
            t.addLine(
                IKey.str(
                    EnumChatFormatting.GRAY
                        + NekoVendingTheme.text("signin.max_chars", MailActionPacket.MAX_RECIPIENT_LENGTH)));
        });
        recipientField.tooltipAutoUpdate(true);
        view.child(recipientField);

        // ---- 标题 ----
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.subject_label"))).pos(4, 21)
                .size(38, 10)
                .shadow(false));
        TextFieldWidget titleField = new TextFieldWidget()
            .value(new StringValue.Dynamic(() -> composeTitle, val -> composeTitle = val))
            .autoUpdateOnChange(true)
            .setMaxLength(MailActionPacket.MAX_TITLE_LENGTH);
        titleField.pos(FIELD_X, 18)
            .size(FIELD_W, FIELD_H);
        titleField.tooltipBuilder(t -> {
            t.addLine(IKey.str(NekoVendingTheme.text("mail.subject_tip")));
            t.addLine(
                IKey.str(
                    EnumChatFormatting.GRAY
                        + NekoVendingTheme.text("signin.max_chars", MailActionPacket.MAX_TITLE_LENGTH)));
        });
        titleField.tooltipAutoUpdate(true);
        view.child(titleField);

        // ---- 正文（多行编辑器） ----
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.body_label"))).pos(4, 38)
                .size(38, 10)
                .shadow(false));
        view.child(
            new TextWidget<>(IKey.dynamic(() -> composeContent.length() + "/" + MailActionPacket.MAX_CONTENT_LENGTH))
                .pos(PAGE_WIDTH - 64, 38)
                .size(60, 10)
                .scale(.85f)
                .textAlign(Alignment.CenterRight)
                .color(
                    () -> composeContent.length() > MailActionPacket.MAX_CONTENT_LENGTH ? NekoVendingTheme.DANGER
                        : COLOR_META)
                .shadow(false));
        NekoComposeTextEditor composeEditor = new NekoComposeTextEditor();
        composeEditor.pos(4, EDITOR_Y)
            .size(PAGE_WIDTH - 8, EDITOR_H);
        // 恢复上次草稿 + 注册变化监听（实时回写草稿字段，GUI 重建后可恢复）
        composeEditor.setComposeText(composeContent);
        composeEditor.setChangeListener(text -> composeContent = text);
        composeEditor.hintText(NekoVendingTheme.text("mail.body_hint"));
        view.child(composeEditor);

        // ---- 附件说明 ----
        view.child(
            new TextWidget<>(
                IKey.dynamic(() -> NekoVendingTheme.text("mail.attach_note_1", MailManager.MAX_ATTACHMENTS)))
                    .pos(4, EDITOR_Y + EDITOR_H + 4)
                    .size(PAGE_WIDTH - 8, 8)
                    .scale(0.8f)
                    .shadow(false));
        view.child(
            new TextWidget<>(IKey.dynamic(() -> NekoVendingTheme.text("mail.attach_note_2")))
                .pos(4, EDITOR_Y + EDITOR_H + 13)
                .size(PAGE_WIDTH - 8, 8)
                .scale(0.8f)
                .shadow(false));

        // ---- 发送按钮 ----
        view.child(
            new ButtonWidget<>().pos(PAGE_WIDTH / 2 - 52, COMPOSE_BTN_Y)
                .size(48, 20)
                .background(NekoVendingTheme.face(() -> false, () -> composeSendAvailable(machine), false))
                .hoverBackground(NekoVendingTheme.face(() -> false, () -> composeSendAvailable(machine), true))
                .overlay(
                    IKey.dynamic(
                        () -> System.currentTimeMillis() - lastComposeSendMs < COMPOSE_COOLDOWN_MS
                            ? NekoVendingTheme.text("mail.sending")
                            : NekoVendingTheme.text("mail.send"))
                        .color(() -> composeSendAvailable(machine) ? NekoVendingTheme.INK : NekoVendingTheme.MUTED)
                        .shadow(false))
                .tooltipBuilder(t -> {
                    t.addLine(IKey.str(EnumChatFormatting.GOLD + NekoVendingTheme.text("mail.send_tip_1")));
                    t.addLine(
                        IKey.str(
                            EnumChatFormatting.GRAY
                                + NekoVendingTheme.text("mail.send_tip_2", MailManager.MAX_ATTACHMENTS)));
                    if (machine == null) {
                        t.addLine(IKey.str(EnumChatFormatting.RED + NekoVendingTheme.text("mail.no_machine")));
                    } else if (composeContent.length() > MailActionPacket.MAX_CONTENT_LENGTH) {
                        t.addLine(
                            IKey.str(
                                EnumChatFormatting.RED
                                    + NekoVendingTheme.text("signin.max_chars", MailActionPacket.MAX_CONTENT_LENGTH)));
                    } else if (composeRecipient.trim()
                        .isEmpty()) {
                            t.addLine(
                                IKey.str(EnumChatFormatting.YELLOW + NekoVendingTheme.text("mail.need_recipient")));
                        }
                })
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> trySendCompose(machine, mouse)));

        // ---- 清空按钮 ----
        view.child(
            new ButtonWidget<>().pos(PAGE_WIDTH / 2 + 4, COMPOSE_BTN_Y)
                .size(48, 20)
                .background(NekoVendingTheme.BUTTON)
                .hoverBackground(NekoVendingTheme.HOVER)
                .overlay(
                    IKey.dynamic(() -> NekoVendingTheme.text("mail.clear"))
                        .color(NekoVendingTheme.INK)
                        .shadow(false))
                .tooltipBuilder(
                    t -> t.addLine(IKey.str(EnumChatFormatting.GRAY + NekoVendingTheme.text("mail.clear_tip"))))
                .tooltipAutoUpdate(true)
                .onMouseTapped(mouse -> {
                    if (mouse != 0) return false;
                    composeRecipient = "";
                    composeTitle = "";
                    composeEditor.clearText();
                    return true;
                }));

        return view;
    }

    /**
     * 发送按钮点击：本地校验 → 发送冷却检查 → 发 compose 包。
     * <p>
     * 不在点击后清空字段——发送结果由服务端聊天提示反馈（收件人不存在/邮箱满等失败时
     * 草稿仍在，玩家修正后可重发）；客户端 1.5s 冷却防连点重复寄出。
     */
    private static boolean trySendCompose(IGregTechTileEntity machine, int mouse) {
        if (mouse != 0 || machine == null) return false;
        // 本地校验：收件人必填（其余由服务端权威校验并聊天反馈）
        if (composeContent.length() > MailActionPacket.MAX_CONTENT_LENGTH || composeRecipient.trim()
            .isEmpty()) {
            return true;
        }
        // 发送冷却（防连点重复寄出）
        long now = System.currentTimeMillis();
        if (now - lastComposeSendMs < COMPOSE_COOLDOWN_MS) {
            return true;
        }
        lastComposeSendMs = now;

        int dim = requestMachineDimension(machine);
        MailNetworkManager.sendComposeToServer(
            composeRecipient,
            composeTitle,
            composeContent,
            machine.getXCoord(),
            machine.getYCoord(),
            machine.getZCoord(),
            dim);
        return true;
    }

    private static int requestMachineDimension(IGregTechTileEntity machine) {
        return com.miaokatze.gtit.common.items.terminal.RemoteVendingDisplayTile.dimensionOf(machine);
    }

    // ==================== 数据辅助（动态 Supplier 调用） ====================

    /** Rebuild a category only when a new immutable mailbox arrives. Resize only when row count or pager changes. */
    private static final class Inbox {

        private final String filter;
        private final List<Mail> mails = new ArrayList<>();
        private List<Mail> snapshot;
        private int requested;
        private MailPageLayout layout;

        private Inbox(String filter) {
            this.filter = filter;
            refresh();
        }

        private boolean refresh() {
            List<Mail> current = MailClientData.getMails();
            int page = MailClientData.getListPage();
            if (snapshot == current && requested == page) return false;
            if (snapshot != current) {
                snapshot = current;
                mails.clear();
                for (Mail mail : current) {
                    if (mail != null && (filter == null || filter.equals(mail.getType()))) mails.add(mail);
                }
            }
            requested = page;
            MailPageLayout previous = layout;
            layout = new MailPageLayout(mails.size(), page);
            return previous == null || previous.detailY != layout.detailY;
        }
    }

    private static Mail entryMail(Inbox inbox, int index) {
        return index < inbox.layout.rows ? inbox.mails.get(inbox.layout.page * MailPageLayout.ENTRIES + index) : null;
    }

    /** 当前选中的邮件（选中 ID 在列表中不存在时返回 null） */
    private static Mail selectedMail() {
        return MailClientData.findMail(MailClientData.getSelectedMailId());
    }

    private static Mail selectedMail(Inbox inbox) {
        String id = MailClientData.getSelectedMailId();
        for (int row = 0; row < inbox.layout.rows; row++) {
            Mail mail = entryMail(inbox, row);
            if (mail.getId()
                .equals(id)) return mail;
        }
        return null;
    }

    private static boolean claimAvailable() {
        Mail mail = selectedMail();
        return mail != null && mail.hasUnclaimedAttachments();
    }

    private static boolean composeSendAvailable(IGregTechTileEntity machine) {
        return machine != null && composeContent.length() <= MailActionPacket.MAX_CONTENT_LENGTH
            && !composeRecipient.trim()
                .isEmpty()
            && System.currentTimeMillis() - lastComposeSendMs >= COMPOSE_COOLDOWN_MS;
    }

    /** 类型显示名（详情/悬浮提示用） */
    private static String typeDisplayName(String type) {
        if (Mail.TYPE_PLAYER.equals(type)) return NekoVendingTheme.text("mail.type_player");
        if (Mail.TYPE_ADMIN.equals(type)) return NekoVendingTheme.text("mail.type_admin");
        return NekoVendingTheme.text("mail.type_system");
    }

    private static boolean entrySelected(Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        return mail != null && mail.getId()
            .equals(MailClientData.getSelectedMailId());
    }

    /** 条目图标：未读=闭合信封，已读=开封信封 */
    private static IDrawable entryIcon(Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        if (mail == null) return IDrawable.EMPTY;
        return mail.isRead() ? NekoGuiTextures.MAIL_ICON_READ : NekoGuiTextures.MAIL_ICON_UNREAD;
    }

    /** 条目标题文本（纯文本，颜色由 {@link #entryTitleColor} 动态提供） */
    private static String entryTitle(Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        return mail == null ? "" : NekoTradeItemDisplayWidget.fit(mail.getTitle(), ENTRY_W - 44, .9f);
    }

    /** 条目标题颜色 */
    private static int entryTitleColor(Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        if (mail == null) return NekoVendingTheme.MUTED;
        return mail.isRead() ? NekoVendingTheme.MUTED : NekoVendingTheme.INK;
    }

    /** 条目次行文本：发件人 + 日期 */
    private static String entryMeta(Inbox inbox, int index) {
        Mail mail = entryMail(inbox, index);
        if (mail == null) return "";
        return NekoTradeItemDisplayWidget
            .fit(mail.getSender() + " · " + TIME_FORMAT.format(new Date(mail.getTimestamp())), ENTRY_W - 44, .8f);
    }

    /** Wrap once per selected letter/font. Long messages use the margins beside the attachments. */
    private static final class LetterBody {

        private static final float SCALE = .8f;
        private final Inbox inbox;
        private Mail letter;
        private FontRenderer font;
        private List<String> lines = java.util.Collections.emptyList();
        private int page;
        private int capacity;

        LetterBody(Inbox inbox) {
            this.inbox = inbox;
        }

        private void refresh() {
            Mail selected = selectedMail(inbox);
            FontRenderer current = Minecraft.getMinecraft().fontRenderer;
            if (capacity != inbox.layout.lines) {
                if (capacity > 0) page = inbox.layout.pageForLine(page * capacity);
                capacity = inbox.layout.lines;
            }
            if (letter == selected && font == current) return;
            boolean same = selected != null && letter != null
                && selected.getId()
                    .equals(letter.getId())
                && selected.getContent()
                    .equals(letter.getContent());
            letter = selected;
            if (same && font == current) return;
            font = current;
            page = 0;
            lines = letter == null ? java.util.Collections.emptyList()
                : font.listFormattedStringToWidth(letter.getContent(), (int) ((DETAIL_W - 18) / SCALE));
        }

        String line(int row) {
            refresh();
            int index = page * capacity + row;
            return row < capacity && index < lines.size() ? lines.get(index) : "";
        }

        String pageLabel() {
            return hasPages() ? (page + 1) + "/" + (1 + inbox.layout.pageForLine(lines.size() - 1)) : "";
        }

        boolean hasPages() {
            refresh();
            return lines.size() > capacity;
        }

        boolean canTurn(int delta) {
            refresh();
            return page + delta >= 0 && (page + delta) * capacity < lines.size();
        }
    }

    /** 附件槽第 index 格的物品堆（无选中邮件/越界/空槽返回 null） */
    private static ItemStack attachmentStack(int index) {
        Mail mail = selectedMail();
        if (mail == null) return null;
        List<ItemStack> attachments = mail.getAttachments();
        if (index < 0 || index >= attachments.size()) return null;
        ItemStack stack = attachments.get(index);
        return stack != null && stack.getItem() != null ? stack : null;
    }

    /** 附件槽物品图标（空槽返回 EMPTY） */
    private static IDrawable attachmentItem(int index) {
        ItemStack stack = attachmentStack(index);
        return stack != null ? new ItemDrawable(stack) : IDrawable.EMPTY;
    }

    /** 附件槽 tooltip：物品名 + 数量 + 领取状态 */
    private static void attachmentTooltip(com.cleanroommc.modularui.screen.RichTooltip t, int index) {
        ItemStack stack = attachmentStack(index);
        if (stack == null) return;
        t.addLine(IKey.str(stack.getDisplayName() + " x" + stack.stackSize));
        Mail mail = selectedMail();
        if (mail != null) {
            t.addLine(
                IKey.str(
                    mail.isAttachmentClaimed() ? EnumChatFormatting.GRAY + NekoVendingTheme.text("mail.claimed")
                        : EnumChatFormatting.YELLOW + NekoVendingTheme.text("mail.unclaimed")));
        }
    }

    /** 画矩形边框（1px，选中高亮/详情底纹边框用；与 LotteryGui 的 drawFrame 同款） */
    private static void drawFrame(int x, int y, int w, int h, int color) {
        GuiDraw.drawRect(x, y, w, 1, color);
        GuiDraw.drawRect(x, y + h - 1, w, 1, color);
        GuiDraw.drawRect(x, y + 1, 1, h - 2, color);
        GuiDraw.drawRect(x + w - 1, y + 1, 1, h - 2, color);
    }
}

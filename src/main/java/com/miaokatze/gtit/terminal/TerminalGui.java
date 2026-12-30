// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.CustomModularScreen;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.PageButton;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.client.gui.utility.UtilityControls;
import com.miaokatze.gtit.client.gui.utility.UtilityUiStyle;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.miaoui.core.UiBehaviors;

import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Native client-only terminal. The four pages use the existing packet and permission handlers. */
@SideOnly(Side.CLIENT)
public class TerminalGui extends CustomModularScreen {

    public static final int PANEL_WIDTH = 360;
    public static final int PANEL_HEIGHT = 226;
    private static final int CONTENT_X = 8;
    private static final int CONTENT_Y = 46;
    public static final int CONTENT_WIDTH = PANEL_WIDTH - CONTENT_X * 2;
    public static final int CONTENT_HEIGHT = PANEL_HEIGHT - CONTENT_Y - 8;

    /** 页索引：邮件 */
    public static final int PAGE_MAIL = 0;
    /** 页索引：签到 */
    public static final int PAGE_SIGNIN = 1;
    /** 页索引：交易 */
    public static final int PAGE_TRADE = 2;
    /** 页索引：礼包 */
    public static final int PAGE_GIFT = 3;

    public TerminalGui() {
        super(GTInterestingThing.MODID);
    }

    @Override
    public void onOpen() {
        useTheme(
            GtitUiSkin.SKIN.skin()
                .themeId());
    }

    @Override
    public ModularPanel buildUI(ModularGuiContext context) {
        ModularPanel panel = UiBehaviors.fitInsideViewport(
            UtilityUiStyle.panel("gtit_terminal", PANEL_WIDTH, PANEL_HEIGHT)
                .disableThemeBackground(true),
            3);
        PagedWidget.Controller controller = new PagedWidget.Controller();
        panel.child(
            IKey.lang("gtit.terminal.ui.title")
                .asWidget()
                .pos(8, 7)
                .size(120, 15)
                .color(GtitUiSkin.INK.textPrimary)
                .shadow(false));
        panel.child(
            new StatusFooterDock(GtitUiSkin.SKIN, "terminal-receipt").pos(126, 5)
                .size(210, 18)
                .tone(
                    () -> TerminalClientData.getLastResultAt() == 0 ? DockTone.READY
                        : (TerminalClientData.getLastStatus() == TerminalActionHandler.STATUS_SUCCESS ? DockTone.SUCCESS
                            : DockTone.ERROR))
                .message(
                    () -> TerminalClientData.getLastResultAt() == 0 ? IKey.lang("gtit.terminal.ui.ready")
                        .get()
                        : EnumChatFormatting.getTextWithoutFormattingCodes(TerminalClientData.getResultDisplayLine()))
                .addTooltipLine(IKey.dynamic(TerminalClientData::getResultDisplayLine)));
        panel.child(
            UtilityUiStyle.closeButton(panel)
                .name("terminal-close")
                .right(7)
                .top(8));
        panel.child(createTabRail(controller));
        PagedWidget<?> paged = new PagedWidget<>().name("terminalPaged")
            .pos(CONTENT_X, CONTENT_Y)
            .size(CONTENT_WIDTH, CONTENT_HEIGHT)
            .controller(controller);
        paged.addPage(TerminalMailPage.createPage(controller));
        paged.addPage(TerminalSignInPage.createPage(controller));
        paged.addPage(TerminalTradePage.createPage(controller));
        paged.addPage(TerminalGiftPage.createPage(controller));
        panel.child(paged);
        UtilityUiStyle.styleContent(panel);
        return panel;
    }

    private ParentWidget<?> createTabRail(PagedWidget.Controller controller) {
        Flow rail = Flow.row()
            .pos(CONTENT_X, 26)
            .size(CONTENT_WIDTH, 17)
            .childPadding(4);
        String[] tabs = { "mail", "signin", "trade", "gifts" };
        int width = (CONTENT_WIDTH - 12) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            PageButton tab = new UtilityControls.Page(i, controller).size(width, 17)
                .name("terminal-tab-" + tabs[i])
                .overlay(IKey.lang("gtit.terminal.ui." + tabs[i]));
            rail.child(tab);
        }
        return rail;
    }

    /** Keep a single-line preview within its actual font budget; tooltips retain the full text. */
    static String fitLine(String text, int width, float scale) {
        text = text.replace('\n', ' ')
            .replace('\r', ' ');
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        if (font == null || font.getStringWidth(text) * scale <= width) return text;
        int budget = Math.max(1, (int) (width / scale) - font.getStringWidth("..."));
        return font.trimStringToWidth(text, budget) + "...";
    }
}

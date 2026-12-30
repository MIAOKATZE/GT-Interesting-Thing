// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

/** Pure local geometry for compact cards. Framework viewport transforms own drawing and hit testing. */
public final class NekoTradeCardLayout {

    public static final int TILE_HEIGHT = 54, TILE_ROW_HEIGHT = 58;
    public static final int LIST_HEIGHT = 40, LIST_ROW_HEIGHT = 42;
    public static final int TOKEN_SIZE = 21, TOKEN_PITCH = 23;
    public static final int OVERFLOW_WIDTH = 14, OVERFLOW_GAP = 2;

    /** Keep every responsive card between ~130 and 195 px instead of stretching two columns forever. */
    public static int columns(int businessWidth) {
        return Math.max(2, (businessWidth - 4) / 134);
    }

    /** Reserve overflow before allocating icons; counts include currency and material tokens together. */
    public static final class TokenStrip {

        public final int visible, hidden, badgeX, badgeWidth;

        public TokenStrip(int available, int total) {
            available = Math.max(0, available);
            total = Math.max(0, total);
            int capacity = (available + TOKEN_PITCH - TOKEN_SIZE) / TOKEN_PITCH;
            if (total <= capacity) {
                visible = total;
                hidden = 0;
                badgeX = badgeWidth = 0;
            } else {
                badgeWidth = Math.min(OVERFLOW_WIDTH, available);
                int iconBudget = Math.max(0, available - badgeWidth - OVERFLOW_GAP);
                visible = Math.min(total, (iconBudget + TOKEN_PITCH - TOKEN_SIZE) / TOKEN_PITCH);
                hidden = total - visible;
                badgeX = available - badgeWidth;
            }
        }
    }

    public final int center, rowY, inputWidth, outputX, outputWidth, statusX, statusY, statusWidth;

    public NekoTradeCardLayout(int width, int height, boolean list, int requirements) {
        center = requirements >= 3 ? width * 3 / 5 : width / 2;
        rowY = list ? 18 : 13;
        inputWidth = Math.max(0, center - 14);
        outputX = center + 9;
        outputWidth = Math.max(0, width - center - 16);
        statusWidth = list ? 122 : width - 8;
        statusX = width - statusWidth - 4;
        statusY = list ? 2 : height - ACTION_HEIGHT - 3;
    }

    public static final int ACTION_HEIGHT = 15;
    public static final int SAVE_WIDTH = 45;
    public static final int BUY_WIDTH = 52;

    public enum Action {
        DETAILS,
        SAVE,
        BUY,
        NONE
    }

    public int buyX() {
        return statusX + statusWidth - BUY_WIDTH;
    }

    public int saveX() {
        return buyX() - 3 - SAVE_WIDTH;
    }

    public Action actionAt(int x, int y) {
        if (y < statusY || y >= statusY + ACTION_HEIGHT) return Action.DETAILS;
        if (x >= buyX() && x < buyX() + BUY_WIDTH) return Action.BUY;
        if (x >= saveX() && x < saveX() + SAVE_WIDTH) return Action.SAVE;
        return Action.DETAILS;
    }

    public static Action resolve(Action target, boolean shift, boolean ctrl, boolean available) {
        if (shift && ctrl) return Action.NONE;
        if (ctrl) return Action.SAVE;
        if (shift && target == Action.DETAILS) target = Action.BUY;
        return target == Action.BUY && !available ? Action.DETAILS : target;
    }
}

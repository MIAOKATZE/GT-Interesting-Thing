// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mail;

/** The letter grows into unused inbox rows. Its attachments and actions stay above the inventory. */
final class MailPageLayout {

    static final int ENTRIES = 3;
    static final int ENTRY_HEIGHT = 25;
    static final int PITCH = ENTRY_HEIGHT + 3;
    static final int PAGER_HEIGHT = 12;
    static final int HEIGHT = 210;
    static final int BODY_TOP = 29;
    static final int LINE_HEIGHT = 9;
    static final int FOOTER_HEIGHT = 34;
    static final int MAX_LINES = linesForTop(PITCH + 2);

    final int page;
    final int lastPage;
    final int rows;
    final int pagerY;
    final int detailY;
    final int lines;

    MailPageLayout(int count, int requested) {
        lastPage = Math.max(0, count - 1) / ENTRIES;
        page = Math.min(lastPage, Math.max(0, requested));
        rows = Math.min(ENTRIES, count - page * ENTRIES);
        pagerY = Math.max(1, rows) * PITCH + 2;
        detailY = pagerY + (lastPage == 0 ? 0 : PAGER_HEIGHT + 5);
        lines = linesForTop(detailY);
    }

    int pageForLine(int line) {
        return line / lines;
    }

    private static int linesForTop(int top) {
        return (HEIGHT - top - BODY_TOP - FOOTER_HEIGHT - 4) / LINE_HEIGHT;
    }
}

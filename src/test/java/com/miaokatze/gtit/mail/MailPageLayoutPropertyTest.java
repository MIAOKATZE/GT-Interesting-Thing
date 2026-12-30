// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

public final class MailPageLayoutPropertyTest {

    @Property
    void shortAndShrinkingListsGiveSpaceBackToTheLetter(@ForAll @IntRange(min = 1, max = 50) int count,
        @ForAll @IntRange(min = -1, max = 18) int requested) {
        MailPageLayout layout = new MailPageLayout(count, requested);
        int remaining = count - layout.page * MailPageLayout.ENTRIES;
        assertTrue(remaining > 0 && layout.page >= 0);
        assertEquals(Math.min(remaining, MailPageLayout.ENTRIES), layout.rows);
        int listBottom = (layout.rows - 1) * MailPageLayout.PITCH + MailPageLayout.ENTRY_HEIGHT;
        int gap = layout.detailY - listBottom;
        if (count > MailPageLayout.ENTRIES) {
            assertTrue(layout.pagerY > listBottom);
            assertTrue(layout.detailY > layout.pagerY + MailPageLayout.PAGER_HEIGHT);
            gap -= MailPageLayout.PAGER_HEIGHT;
        }
        assertTrue(gap > 0 && gap < MailPageLayout.ENTRY_HEIGHT);
        assertTrue(layout.lines >= 4 && layout.lines <= MailPageLayout.MAX_LINES);
        int bottom = layout.detailY + MailPageLayout.BODY_TOP + layout.lines * MailPageLayout.LINE_HEIGHT;
        assertTrue(bottom < MailPageLayout.HEIGHT - MailPageLayout.FOOTER_HEIGHT);
    }

    @Property
    void firstVisibleLineStaysOnScreenWhenRowsChange(@ForAll @IntRange(min = 1, max = 6) int count,
        @ForAll @IntRange(min = 0, max = 499) int line) {
        MailPageLayout layout = new MailPageLayout(count, 0);
        int first = layout.pageForLine(line) * layout.lines;
        assertTrue(first <= line && line < first + layout.lines);
    }
}

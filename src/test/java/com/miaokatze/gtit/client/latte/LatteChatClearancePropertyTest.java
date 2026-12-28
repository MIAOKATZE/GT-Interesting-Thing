// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.client.latte.LatteChatClearance.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.gui.ChatLine;

import org.junit.jupiter.api.Test;

class LatteChatClearancePropertyTest {

    private static boolean overlaps(List<?> rows, int start, int maxRows, int now, float opacity, float scale, int low,
        int high) {
        return occupied(rows, start, maxRows, now, opacity, scale, low, high, 320, null) > 0;
    }

    @Test
    void shortMessagesOnlyNeedTheirInkButOpaqueBackgroundsNeedTheWholePanel() {
        ChatLine shortLine = new ChatLine(100, null, 0);
        ChatLine wide = new ChatLine(10, null, 1);
        List<ChatLine> rows = Arrays.asList(shortLine, wide);
        java.util.function.ToIntFunction<ChatLine> ink = row -> row == wide ? 280 : 98;
        assertEquals(285 + 2, occupied(rows, 0, 2, 110, 1, 1, 0, 30, 320, ink));
        assertEquals(105, occupied(rows, 0, 2, 110, 1, 1, 0, 9, 320, ink));
        assertEquals(80, occupied(rows, 0, 2, 230, 1, .75F, 0, 30, 320, ink));
        assertEquals(329, occupied(rows, 0, 2, 110, 1, 1, 0, 9, 320, null));
        assertEquals(329, occupied(rows, 0, 2, 110, 1, 1, 0, 9, 320, row -> -1));
        assertEquals(0, occupied(rows, 0, 2, 310, 1, 1, 0, 30, 320, row -> fail()));
    }

    @Test
    void reservesTheWholePanelAtNativeAndFractionalScale() {
        assertEquals(329, rightEdge(320, 1F));
        assertEquals(47, rightEdge(40, .5F));
        assertEquals(49, rightEdge(40, .75F));
    }

    @Test
    void expandedChatKeepsItsLinksAndInputBarEvenWhenThereIsNoRoomAboveIt() {
        int right = rightEdge(320, 1F);
        for (int height : new int[] { 270, 360, 540 }) {
            for (int scale : new int[] { 75, 100, 125 }) {
                int top = height - 31 - 20 * 9;
                var f = LatteCompanion.chatCorner(480, height, top, right, scale);
                assertNotNull(f);
                assertFalse(f.covers(0, top, right, height - top));
                assertTrue(f.y() + f.height() <= height - 28);
                assertTrue(f.x() + f.width() <= 480);
            }
        }
    }

    @Test
    void hiddenHistoryAndRowsTouchingOnlyTheEdgeDoNotObstructTheHud() {
        List<ChatLine> rows = Arrays.asList(new ChatLine(1, null, 0), new ChatLine(300, null, 0));
        assertFalse(overlaps(rows, 0, 1, 300, 1, 1, 0, 90));
        assertFalse(overlaps(rows, 0, 2, 300, 1, 1, 0, 9));
        assertTrue(overlaps(rows, 0, 2, 300, 1, 1, 9, 10));
        assertFalse(overlaps(rows, 0, 2, 300, 1, 1, 18, 19));
        assertTrue(overlaps(rows, 1, 2, 300, 1, .5F, 4, 5));
        assertFalse(overlaps(rows, 1, 2, 300, 1, .5F, 5, 6));
    }

    @Test
    void fadeUsesTheSameVisibilityThresholdAsVanillaChat() {
        List<ChatLine> rows = Arrays.asList(new ChatLine(0, null, 0));
        assertTrue(overlaps(rows, 0, 10, 197, 1, 1, 0, 9));
        assertFalse(overlaps(rows, 0, 10, 198, 1, 1, 0, 9));
        assertTrue(overlaps(rows, 0, 10, 192, 0, 1, 0, 9));
        assertFalse(overlaps(rows, 0, 10, 193, 0, 1, 0, 9));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import com.miaokatze.gtit.client.PocketScreen.Input;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;

class PocketScreenPropertyTest {

    @Test
    void onlyTheCurrentBindingClosesAndNeverDuringMouseUse() {
        for (int key : new int[] { Keyboard.KEY_NONE, Keyboard.KEY_B, Keyboard.KEY_V, -97 }) {
            for (int code = -98; code < Keyboard.KEYBOARD_SIZE; code++) {
                for (int buttons = 0; buttons < 4; buttons++) {
                    assertEquals(
                        key != 0 && code == key && buttons == 0,
                        Input.close(key, code, (buttons & 1) != 0, (buttons & 2) != 0));
                }
            }
        }
    }

    @Test
    void modalSearchDragAndCarriedItemEachBlockBothShortcuts() {
        for (int panels = 0; panels < 4; panels++) {
            for (int mask = 0; mask < 8; mask++) {
                assertEquals(
                    panels == 1 && mask == 0,
                    Input.available(panels, (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0));
            }
        }
    }

    @Test
    void shiftSweepCannotStartOnOtherControlsOrWithdrawFromStorage() {
        for (int mask = 0; mask < 16; mask++) {
            assertEquals(mask == 7, Input.sweep((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0));
        }
    }

    @Test
    void allBackpackSlotsRemainDistinctFromTheClippedStorageRowsBehindThem() {
        int pitch = NekoPocketPanel.GRID;
        int overlaps = 0;
        for (int i = 0; i < PocketConstants.PLAYER_BACKPACK_SLOTS; i++) {
            int x = NekoPocketBottomBand.BACKPACK_X + i % PocketConstants.PLAYER_BACKPACK_COLUMNS * pitch;
            int y = NekoPocketBottomBand.Y + i / PocketConstants.PLAYER_BACKPACK_COLUMNS * pitch;
            int hits = 0;
            for (int row = 0; row < PocketConstants.STORAGE_ROWS; row++) {
                for (int col = 0; col < PocketConstants.STORAGE_COLUMNS; col++) {
                    int left = NekoPocketStorageColumn.X + col * pitch;
                    int top = NekoPocketStorageColumn.Y + row * pitch;
                    if (left == x && Math.abs(top - y) < 16) overlaps++;
                    if (Input.sameSlot(left, top, x, y)) hits++;
                }
            }
            assertEquals(0, hits);
            assertTrue(Input.sameSlot(x, y, x, y));
        }
        assertTrue(overlaps >= PocketConstants.PLAYER_BACKPACK_SLOTS);
    }
}

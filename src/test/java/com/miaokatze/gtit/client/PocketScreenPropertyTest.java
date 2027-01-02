// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import com.miaokatze.gtit.client.PocketScreen.Input;
import com.miaokatze.gtit.client.PocketScreen.Region;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.gui.pocket.NekoPocketBottomBand;
import com.miaokatze.gtit.gui.pocket.NekoPocketPanel;
import com.miaokatze.gtit.gui.pocket.NekoPocketStorageColumn;

class PocketScreenPropertyTest {

    @Test
    void releaseIncludesOnlyAnUnvisitedInventorySlotInAnExistingSplit() {
        for (Region target : Region.values()) {
            for (int button = -1; button <= 2; button++) {
                for (int mode = 0; mode < 3; mode++) {
                    boolean split = target != Region.NONE && button == mode && mode != 2;
                    assertEquals(split, Input.finishDrag(button, mode, target, 1, false));
                    assertEquals(false, Input.finishDrag(button, mode, target, 0, false));
                    assertEquals(false, Input.finishDrag(button, mode, target, 2, true));
                }
            }
        }
    }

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
    void shiftSweepInEitherDirectionCannotReverseAtInventoryBoundary() {
        for (Region start : Region.values()) {
            for (Region target : Region.values()) {
                assertEquals(start != Region.NONE && start == target, Input.sweep(start, target, false));
                assertEquals(false, Input.sweep(start, target, true));
            }
        }
    }

    @Test
    void neitherPlayerRowsNorHotbarAliasClippedStorageSlots() {
        int pitch = NekoPocketPanel.GRID;
        int main = NekoPocketBottomBand.SLOTS_Y;
        int hotbar = NekoPocketBottomBand.HOTBAR_Y;
        assertEquals(4, hotbar - main - 3 * pitch);
        for (int rows : new int[] { 6, 11 }) {
            int band = NekoPocketStorageColumn.Y + rows * pitch;
            for (int i = 0; i < PocketConstants.PLAYER_BACKPACK_SLOTS; i++) {
                int x = NekoPocketStorageColumn.X + i % 9 * pitch;
                int y = band + (i < 9 ? hotbar : main + (i - 9) / 9 * pitch);
                assertTrue(Input.sameSlot(x, y, x, y));
                for (int row = 0; row < PocketConstants.STORAGE_ROWS; row++) {
                    int top = NekoPocketStorageColumn.Y + row * pitch;
                    assertEquals(false, Input.sameSlot(x, top, x, y));
                }
            }
        }
    }
}

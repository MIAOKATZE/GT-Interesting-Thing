// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.client.gui.GuiHopper;
import net.minecraft.client.gui.inventory.GuiBrewingStand;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiDispenser;
import net.minecraft.client.gui.inventory.GuiFurnace;
import net.minecraft.inventory.ContainerBrewingStand;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerDispenser;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.inventory.ContainerHopper;
import net.minecraft.inventory.ContainerWorkbench;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LattePose;

class LatteCompanionPropertyTest {

    @Test
    void onlyMatchingStorageWindowsCanBeClosedForTheBook() {
        Class<?>[] screens = { GuiChest.class, GuiHopper.class, GuiFurnace.class, GuiDispenser.class,
            GuiBrewingStand.class };
        Class<?>[] menus = { ContainerChest.class, ContainerHopper.class, ContainerFurnace.class,
            ContainerDispenser.class, ContainerBrewingStand.class };
        for (int i = 0; i < screens.length; i++) {
            assertFalse(LatteCompanion.storage(screens[i], ContainerWorkbench.class));
            for (int j = 0; j < menus.length; j++) assertEquals(i == j, LatteCompanion.storage(screens[i], menus[j]));
        }
    }

    @Test
    void firstBiteNamesTheTreatAndRepeatedHelpingsAlternate() {
        LatteLines lines = new LatteLines();
        assertTrue(lines.mentionTaste("wafer"));
        assertFalse(lines.mentionTaste("wafer"));
        assertTrue(lines.mentionTaste("wafer"));
        assertTrue(lines.mentionTaste("dried"));
        assertFalse(lines.mentionTaste(null));
        assertTrue(lines.mentionTaste("dried"));
        lines.reset();
        assertTrue(lines.mentionTaste("dried"));
    }

    @Property(tries = 200)
    void theClickableFrameNeverCrossesIntoChatOrSlots(@ForAll @IntRange(min = 200, max = 1700) int h,
        @ForAll @IntRange(min = 0, max = 400) int chatEnd, @ForAll @IntRange(min = 78, max = 1024) int grid) {
        var frame = LatteCompanion.fit(h, chatEnd, grid - 7, h - 28);
        if (grid - 7 - chatEnd < 44) {
            assertNull(frame);
            return;
        }
        assertNotNull(frame);
        assertTrue(frame.hit(frame.centerX(), frame.centerY()));
        assertFalse(frame.hit(frame.x(), frame.y()));
        assertTrue(frame.x() >= chatEnd);
        assertTrue(frame.y() > 38);
        assertTrue(frame.height() <= h / 2);
        assertEquals(h - 28, frame.y() + frame.height());
        assertEquals(grid - 7, frame.x() + frame.width());
        assertFalse(frame.contains(grid - 7, frame.centerY()));
        assertFalse(frame.contains(frame.centerX(), h - 28));
        assertFalse(frame.covers(grid, 0, 176, h));
        assertTrue(frame.covers(frame.x(), frame.y() - 20, 1, 1));
    }

    @Test
    void serverUtilitiesSidebarLeavesThePortraitBesideTheInventory() {
        var initial = LatteCompanion.fit(360, 5, 225, 332);
        assertTrue(initial.covers(195, 103, 37, 71));
        var moved = initial.avoid(195, 103, 37, 71);
        assertEquals(new LatteCompanion.Frame(39, 194, 154, 138), moved);
        assertSame(moved, moved.avoid(195, 103, 37, 71));
        assertFalse(moved.covers(232, 97, 176, 166));
        var shortWindow = initial.avoid(12, 103, 220, 71);
        assertNotNull(shortWindow);
        assertEquals(131, shortWindow.width());
        assertFalse(shortWindow.covers(12, 103, 220, 71));
        assertNull(initial.avoid(0, 0, 640, 360));
    }

    @Property(tries = 400)
    void sidebarAvoidanceOnlyMovesLeftOrShrinksWithoutCoveringTheControl(@ForAll @IntRange(min = -60, max = 280) int x,
        @ForAll @IntRange(min = -25, max = 360) int y, @ForAll @IntRange(min = 0, max = 220) int w,
        @ForAll @IntRange(min = 0, max = 325) int h) {
        var start = LatteCompanion.fit(360, 5, 225, 332);
        var fit = start.avoid(x, y, w, h);
        if (!start.covers(x, y, w, h)) assertSame(start, fit);
        if (fit == null) return;
        assertFalse(fit.covers(x, y, w, h));
        assertTrue(fit.x() >= 5);
        assertTrue(fit.x() + fit.width() <= 225);
        assertTrue(fit.width() <= start.width());
        assertEquals(332, fit.y() + fit.height());
        assertSame(fit, fit.avoid(x, y, w, h));
    }

    @Test
    void pendingOfferProtectsTheCarriedStackButNeverTrapsAPlayerInTheScreen() {
        assertTrue(LatteCompanion.guardKey(true, false, 0));
        assertTrue(LatteCompanion.guardKey(true, false, 2999));
        assertFalse(LatteCompanion.guardKey(true, false, 3000));
        assertTrue(LatteCompanion.guardKey(true, true, 3001));
        assertTrue(LatteCompanion.guardKey(false, false, 5000));
    }

    @Test
    void repliesDoNotRepeatUntilEveryOptionWasHeard() {
        LatteLines lines = new LatteLines();
        for (int count : new int[] { 2, 3, 8, 10 }) {
            lines.reset();
            int previous = -1;
            for (int round = 0; round < 25; round++) {
                int used = 0;
                for (int i = 0; i < count; i++) {
                    int next = lines.choose(Cue.TALK, count);
                    assertTrue(next >= 0 && next < count);
                    assertNotEquals(previous, next);
                    assertEquals(0, used & 1 << next);
                    used |= 1 << next;
                    previous = next;
                }
                assertEquals((1 << count) - 1, used);
            }
        }
    }

    @Test
    void sittingRetainsTheActionAndNeverAllocatesANewPoseOnRepeatedSync() {
        for (LattePose pose : new LattePose[] { LattePose.PET, LattePose.TALK, LattePose.WORRY, LattePose.SMELL,
            LattePose.TEASE, LattePose.EAT, LattePose.SERVE }) {
            LattePose seated = pose.seatedVariant();
            assertTrue(seated.seated());
            assertSame(seated, seated.seatedVariant());
            assertEquals(pose.eating(), seated.eating());
            assertEquals(pose.serving(), seated.serving());
            assertSame(seated, LattePose.from(seated.ordinal()));
        }
        assertTrue(LattePose.NAP.seated());
        assertSame(LattePose.RESCUE, LattePose.RESCUE.seatedVariant());
    }
}

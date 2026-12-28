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

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LattePose;

class LatteCompanionPropertyTest {

    @Test
    void onlyAStableSneakRightClickOpensTheBook() {
        for (boolean press : new boolean[] { false, true }) {
            for (boolean release : new boolean[] { false, true }) {
                assertEquals(Action.TALK, LatteCompanion.tapAction(0, press, release));
                assertNull(LatteCompanion.tapAction(2, press, release));
                if (press != release) assertNull(LatteCompanion.tapAction(1, press, release));
                else assertEquals(press ? Action.OPEN : Action.INTERACT, LatteCompanion.tapAction(1, press, release));
            }
        }
    }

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

    @Property(tries = 230)
    void growthKeepsTheBaselineAndTextWidthButMovesTheInteractiveAreaWithTheSleeve(
        @ForAll @IntRange(min = 44, max = 193) int width, @ForAll boolean floating) {
        var adult = new LatteCompanion.Frame(5, 83, width, width * 9 / 10, floating);
        var kitten = adult.forLook(0);
        assertSame(adult, adult.forLook(1));
        assertSame(adult, adult.forLook(2));
        assertEquals(adult.centerX(), kitten.centerX());
        assertEquals(adult.y() + adult.height(), kitten.y() + kitten.height());
        assertEquals(adult.captionLeft(), kitten.captionLeft());
        assertEquals(adult.captionWidth(), kitten.captionWidth());
        assertEquals(adult.floating(), kitten.floating());
        double ratio = LatteRig.portraitScale(0);
        assertEquals(width * ratio, kitten.width(), .501);
        assertEquals(adult.height() * ratio, kitten.height(), .501);
        assertFalse(kitten.hit(kitten.centerX(), kitten.y() - 1));
        assertTrue(kitten.hit(kitten.centerX(), kitten.y()));
        assertTrue(kitten.hit(kitten.centerX(), kitten.centerY()));
        assertTrue(kitten.hideSize() >= 11 && kitten.hideSize() <= 26);
        assertTrue(kitten.hideX() + kitten.hideSize() < kitten.centerX());
        assertEquals(adult.y() + adult.height(), kitten.hideY() + kitten.hideSize());
        assertTrue(kitten.hideButton(kitten.hideX(), kitten.hideY()));
        assertFalse(kitten.hit(kitten.hideX() + kitten.hideSize() - 1, kitten.hideY()));
    }

    @Property(tries = 240)
    void aCrowdedWindowKeepsThePawButDoesNotTurnTheFigureIntoASecondControl(
        @ForAll @IntRange(min = 320, max = 1920) int w, @ForAll @IntRange(min = 180, max = 1080) int h,
        @ForAll @IntRange(min = 3, max = 5) int quarter) {
        int scale = 25 * quarter;
        var compact = LatteCompanion.corner(w, h, h - 28, scale);
        assertNotNull(compact);
        assertTrue(compact.floating());
        assertTrue(compact.x() >= 0 && compact.y() >= 38);
        assertTrue(compact.x() + compact.width() <= w);
        assertEquals(h - 28, compact.y() + compact.height());
        var full = LatteCompanion.fit(h, 5, w / 2 - 95, h - 28, scale);
        assertNotNull(full);
        assertFalse(full.floating());
        for (var frame : new LatteCompanion.Frame[] { compact, full }) {
            assertFalse(frame.hideButton(frame.x(), frame.y()));
            assertFalse(frame.hideButton(frame.centerX(), frame.centerY()));
            assertTrue(frame.hideSize() >= 11 && frame.hideSize() <= 26);
            assertTrue(frame.hideSize() * 4 <= frame.width());
            assertEquals(frame.y() + frame.height(), frame.hideY() + frame.hideSize());
            assertTrue(frame.hideY() > frame.centerY() && frame.hideX() >= 0);
            assertTrue(frame.hideX() + frame.hideSize() < frame.centerX());
            for (int dx = 0; dx < frame.hideSize(); dx++) {
                for (int dy = 0; dy < frame.hideSize(); dy++) {
                    int x = frame.hideX() + dx, y = frame.hideY() + dy;
                    assertTrue(frame.hideButton(x, y));
                    assertFalse(frame.hit(x, y));
                }
            }
        }
    }

    @Test
    void theReachAndHopPrecedeAnUninterruptedSlideEvenAboveTallChatPanels() {
        assertEquals(1500, LatteCompanion.Departure.MILLIS);
        assertEquals(.24F, LattePawKey.GRASP);
        for (int bottom : new int[] { 126, 260, 332, 360 }) {
            var f = LatteCompanion.corner(640, 360, bottom, 100);
            var exit = new LatteCompanion.Departure(f, 640, 360, 1, 0, LattePose.IDLE, 0);
            assertEquals(bottom, f.hideY() + f.hideSize());
            assertEquals(0, exit.offset(0));
            assertTrue(exit.offset(.18) > 0);
            assertTrue(exit.offset(.68) < 0);
            double last = exit.offset(.74);
            assertTrue(last < 0);
            for (int i = 75; i <= 100; ++i) {
                double delta = exit.offset(i * .01);
                assertTrue(delta >= last);
                assertTrue(f.y() + delta <= 360.0001);
                last = delta;
            }
            assertEquals(360, f.y() + last, .0001);
        }
    }

    @Test
    void thePawNeverInvadesTheFaceAndScalingKeepsTheFeetAnchored() {
        int last = 0;
        for (int scale : new int[] { 75, 100, 125 }) {
            var f = LatteCompanion.fit(360, 5, 225, 332, scale);
            assertTrue(f.width() > last);
            assertEquals(332, f.y() + f.height());
            assertEquals(225, f.x() + f.width());
            assertTrue(f.hit(f.centerX(), f.centerY()));
            last = f.width();
        }
        assertEquals(-7F, LatteCompanion.yaw(.5));
        assertEquals(0F, LatteCompanion.pitch(.36));
        assertEquals(13F, LatteCompanion.pitch(100));
        assertEquals(-27F, LatteCompanion.yaw(-100));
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

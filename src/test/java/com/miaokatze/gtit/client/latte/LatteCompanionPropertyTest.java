// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.client.gui.GuiButton;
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
    void thePortraitStaysInTheEditedAreaAndItsCaptionFitsOnScreen(@ForAll @IntRange(min = 44, max = 1920) int w,
        @ForAll @IntRange(min = 80, max = 1080) int h, @ForAll @IntRange(min = -1, max = 1000) int position,
        @ForAll @IntRange(min = 25, max = 200) int size, @ForAll @IntRange(min = 0, max = 2) int style) {
        var area = LatteMountArea.frame(w, h, position, size);
        var frame = LatteCompanion.mounted(w, h, position, size, style);
        assertNotNull(frame);
        assertEquals(h, frame.y() + frame.height());
        int right = frame.captionLeft() + frame.captionWidth();
        assertTrue(frame.captionLeft() >= 0 && frame.captionLeft() <= area.x());
        assertTrue(right <= w && right >= area.x() + area.width());
        assertEquals(Math.max(44, area.width()), frame.captionWidth());
        assertEquals(area.x() + area.width() / 2, frame.centerX());
        assertTrue(frame.hit(frame.centerX(), frame.centerY()));
        assertFalse(frame.hit(frame.x(), frame.y()));
        assertFalse(frame.contains(frame.x() + frame.width(), frame.centerY()));
        assertFalse(frame.contains(frame.centerX(), h));
    }

    @Test
    void aButtonCanOwnThePawOrFaceWithoutMovingThePortrait() {
        var frame = LatteCompanion.mounted(640, 360, 500, 100, 1);
        var button = new GuiButton(1, frame.hideX(), frame.hideY(), frame.hideSize(), frame.hideSize(), "");
        var controls = Collections.singletonList(button);
        assertTrue(frame.hideButton(button.xPosition, button.yPosition));
        assertTrue(LatteCursorInput.overButton(controls, frame.hideX(), frame.hideY(), 0));
        assertFalse(LatteCursorInput.overButton(controls, frame.hideX() + frame.hideSize(), frame.hideY(), 0));
        assertFalse(LatteCursorInput.overButton(controls, frame.centerX(), frame.centerY(), 0));
        button.xPosition = frame.centerX();
        button.yPosition = frame.centerY();
        assertTrue(LatteCursorInput.overButton(controls, frame.centerX(), frame.centerY(), 0));
        button.visible = false;
        assertFalse(LatteCursorInput.overButton(controls, frame.centerX(), frame.centerY(), 0));
        assertEquals(frame, LatteCompanion.mounted(640, 360, 500, 100, 1));
    }

    @Property(tries = 230)
    void growthKeepsTheBaselineAndTextWidthButMovesTheInteractiveAreaWithTheSleeve(
        @ForAll @IntRange(min = 44, max = 308) int width) {
        var adult = new LatteCompanion.Frame(5, 83, width, width * 9 / 10);
        var kitten = adult.forLook(0);
        assertSame(adult, adult.forLook(1));
        assertSame(adult, adult.forLook(2));
        assertEquals(adult.centerX(), kitten.centerX());
        assertEquals(adult.y() + adult.height(), kitten.y() + kitten.height());
        assertEquals(adult.captionLeft(), kitten.captionLeft());
        assertEquals(adult.captionWidth(), kitten.captionWidth());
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
    void thePawAndPortraitNeverClaimTheSameClick(@ForAll @IntRange(min = 44, max = 1920) int w,
        @ForAll @IntRange(min = 80, max = 1080) int h, @ForAll @IntRange(min = 25, max = 200) int size,
        @ForAll @IntRange(min = -1, max = 1000) int position, @ForAll @IntRange(min = 0, max = 2) int style) {
        var frame = LatteCompanion.mounted(w, h, position, size, style);
        assertFalse(frame.hideButton(frame.x(), frame.y()));
        assertFalse(frame.hideButton(frame.centerX(), frame.centerY()));
        assertTrue(frame.hideSize() >= 11 && frame.hideSize() <= 26);
        assertEquals(h, frame.hideY() + frame.hideSize());
        assertTrue(frame.hideX() >= 0 && frame.hideX() + frame.hideSize() <= w);
        assertTrue(
            frame.hideY() > frame.centerY() || frame.hideX() + frame.hideSize() <= frame.centerX()
                || frame.hideX() > frame.centerX());
        for (int dx = 0; dx < frame.hideSize(); dx++) {
            for (int dy = 0; dy < frame.hideSize(); dy++) {
                int x = frame.hideX() + dx, y = frame.hideY() + dy;
                assertTrue(frame.hideButton(x, y));
                assertFalse(frame.hit(x, y));
            }
        }
    }

    @Test
    void theReachAndHopPrecedeAnUninterruptedSlideAtEveryMountSize() {
        assertEquals(1500, LatteCompanion.Departure.MILLIS);
        assertEquals(.24F, LattePawKey.GRASP);
        for (int size : new int[] { 25, 75, 93, 100, 125, 200 }) {
            var f = LatteCompanion.mounted(640, 360, -1, size, 1);
            var exit = new LatteCompanion.Departure(f, 640, 360, 1, 0, LattePose.IDLE, 0);
            assertEquals(360, f.hideY() + f.hideSize());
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
        for (int scale : new int[] { 25, 75, 100, 125, 200 }) {
            var f = LatteCompanion.mounted(640, 360, -1, scale, 1);
            assertTrue(f.width() > last);
            assertEquals(360, f.y() + f.height());
            assertEquals(Math.max(224, f.width()), f.x() + f.width());
            assertTrue(f.hit(f.centerX(), f.centerY()));
            last = f.width();
        }
        assertEquals(-7F, LatteCompanion.yaw(.5));
        assertEquals(0F, LatteCompanion.pitch(.36));
        assertEquals(13F, LatteCompanion.pitch(100));
        assertEquals(-27F, LatteCompanion.yaw(-100));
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

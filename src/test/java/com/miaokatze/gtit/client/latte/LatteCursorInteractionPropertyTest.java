// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Properties;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

class LatteCursorInteractionPropertyTest {

    private static final long MS = 1_000_000L;
    private static final LatteCursorSettings STANDARD = new LatteCursorSettings(new Properties());

    @Test
    void onlyTheResolvedKittenLookShrinksThePointerAndItsPreview() {
        LatteCursorSession live = new LatteCursorSession(), demo = new LatteCursorSession();
        for (int shape = 0; shape <= LatteCursorSettings.LOOKS; ++shape) {
            LatteCursorSettings options = STANDARD.with("shape", shape);
            for (int appearance = 0; appearance < 3; ++appearance) {
                int look = options.shape(appearance);
                boolean kitten = shape == 0 ? appearance == 0 : shape == 1;
                double scale = kitten ? 1.548 / 1.96 : 1;
                for (int size : new int[] { 50, 100, 150 }) {
                    live.step(640, 360, 320, 180, MS, options.with("size", size), look, false);
                    assertEquals(scale, live.side / LatteCursorSession.size(640, 360, size), 1.e-6);
                    assertEquals(.58, (live.centerX - 320) / live.side, 1.e-6);
                }
                demo.options = options;
                demo.preview(look, 10, 8, 134, 92);
                assertEquals(scale, demo.side / 90, 1.e-6);
                assertEquals(77, demo.centerX);
                assertEquals(54, demo.centerY);
                demo.chest.preview(MS);
                demo.now = 1001 * MS;
                demo.preview(look, 10, 8, 134, 92);
                assertEquals(scale, demo.chest.side / (134 * .49), 1.e-6);
                assertTrue(demo.centerX < 77 && demo.chest.x > 77);
                demo.reset();
            }
        }
    }

    @Test
    void focusingSearchKeepsThePointerButRetiresKeysSoundsAndToys() {
        for (int look = 0; look < 4; ++look) {
            LatteCursorSession session = new LatteCursorSession();
            session.step(640, 360, 200, 180, MS, STANDARD, look, false);
            session.key(Keyboard.KEY_N, true, 2 * MS);
            assertTrue(session.gesture.holding());
            session.editing(true);
            double start = session.centerX;
            for (int i = 1; i < 400; i++) {
                session.step(640, 360, 520, 140, i * 100 * MS, STANDARD, look, false);
                assertTrue(session.side > 0);
                assertFalse(session.gesture.holding() || session.chest.visible || session.laser);
                assertEquals(0, session.motion);
                assertEquals(0, session.cue);
            }
            assertTrue(session.centerX > start);
            session.editing(false);
            assertTrue(session.key(Keyboard.KEY_N, true, 40001 * MS));
        }
    }

    @Test
    void nativeSlotOperationsRetirePropsAndPendingMouseHitsEvenWithinTheSameTick() {
        LatteCursorSession s = new LatteCursorSession();
        LatteCursorSettings play = STANDARD.with("toy", 3);
        s.step(640, 360, 240, 180, MS, play, 2, false);
        s.button(0, true, 240, 180, 2 * MS);
        assertTrue(s.gesture.holding());
        s.carry(2 * MS);
        s.step(640, 360, 270, 190, 70 * MS, play, 2, false);
        assertEquals(0, s.cue);
        assertFalse(s.gesture.holding() || s.laser);
        spawn(s.chest, 100 * MS);
        long opened = 30400 * MS;
        s.chest.down(false, s.chest.x, s.chest.y, opened);
        assertTrue(s.chest.held && s.chest.chase);
        s.carry(opened);
        assertFalse(s.chest.held || s.chest.visible || s.chest.chase || s.chest.opened);
        s.key(Keyboard.KEY_F10, true, opened);
        s.carry(opened);
        assertEquals(Keyboard.KEY_F10, s.gesture.legend());
    }

    @Test
    void everyPerchStaysOnScreenAndSpacingDoesNotChangeWhereSheCatchesAToy() {
        for (int form = 0; form < 4; ++form) {
            for (int position = 0; position <= 2; ++position) {
                double previous = 0, chase = 0;
                for (int distance = 0; distance < 3; ++distance) {
                    LatteCursorSettings settings = STANDARD.with("position", position)
                        .with("distance", distance);
                    LatteCursorSession actor = new LatteCursorSession();
                    actor.step(920, 516, 460, 260, MS, settings, form, false);
                    assertEquals(position == 2, actor.centerX < 460);
                    assertTrue(abs(actor.centerX - 460) > previous);
                    previous = abs(actor.centerX - 460);
                    actor.reset();
                    actor.step(920, 516, 460, 260, MS, settings, form, true);
                    if (distance > 0) assertEquals(chase, actor.centerX);
                    chase = actor.centerX;
                    for (double x : new double[] { 0, 920 }) {
                        actor.reset();
                        actor.step(920, 516, x, 260, MS, settings, form, false);
                        assertTrue(actor.centerX >= actor.side / 2 && actor.centerX <= 920 - actor.side / 2);
                        assertEquals(x == 0, actor.centerX > x);
                    }
                }
            }
        }
    }

    @Test
    void mouseAndKeyStrokesKeepEveryConfiguredPerchFromWindupThroughRelease() {
        for (int form = 0; form < LatteCursorSettings.LOOKS; form++) {
            for (int position = 0; position <= 2; position++) {
                for (int distance = 0; distance <= 2; distance++) {
                    LatteCursorSettings settings = STANDARD.with("position", position)
                        .with("distance", distance);
                    for (int token : new int[] { -1, -2, -3, -4, -5, Keyboard.KEY_A, Keyboard.KEY_RETURN })
                        checkPerch(settings, form, token);
                }
            }
        }
    }

    private static void checkPerch(LatteCursorSettings settings, int form, int token) {
        LatteCursorSession s = new LatteCursorSession();
        s.step(920, 516, 460, 260, MS, settings, form, false);
        double x = s.centerX, y = s.centerY;
        if (token > 0) assertTrue(s.key(token, true, 2 * MS));
        else s.button(-1 - token, true, 460, 260, 2 * MS);
        for (int ms : new int[] { 25, 75, 140, 240, 430, 680, 820 }) {
            if (ms == 140) {
                if (token > 0) s.key(token, false, ms * MS);
                else s.button(-1 - token, false, 460, 260, ms * MS);
            }
            s.step(920, 516, 460, 260, ms * MS, settings, form, false);
            assertEquals(x, s.centerX, 1.e-6);
            assertEquals(y, s.centerY, 1.e-6);
            if (ms == 75) assertNotEquals(0, s.cue);
            if (token > 0) assertEquals(0, s.flash);
        }
    }

    @Test
    void onlyTheShortSparkStaysAtTheOriginalButtonDownWhenTheMouseMoves() {
        for (int look = 0; look < LatteCursorSettings.LOOKS; ++look) checkLanding(look);
    }

    private static void checkLanding(int look) {
        for (int size : new int[] { 50, 100, 150 }) {
            for (int x : new int[] { 0, 301, 640 }) {
                for (int y : new int[] { 0, 184, 360 }) {
                    LatteCursorSession s = new LatteCursorSession();
                    LatteCursorSettings settings = STANDARD.with("size", size);
                    s.step(640, 360, x, y, MS, settings, look, false);
                    s.button(0, true, x, y, MS);
                    s.button(0, false, x, y, 40 * MS);
                    s.step(640, 360, x + 1, y + 1, 75 * MS, settings, look, false);
                    assertEquals(LatteGesture.LEFT, s.cue);
                    assertEquals(s.path.x, s.centerX);
                    assertEquals(s.path.y, s.centerY);
                    assertTrue(s.flash > 0 && s.flash <= 1);
                    assertEquals(x, s.centerX + (s.tipX - 64) * s.side / 128, 1.e-6);
                    assertEquals(y, s.centerY + (s.tipY - 64) * s.side / 128, 1.e-6);
                    s.step(640, 360, x, y, 181 * MS, settings, look, false);
                    assertEquals(0, s.flash);
                }
            }
        }
    }

    @Test
    void wheelMomentumIsIndependentOfFrameRateAndAReversalDoesNotTeleportThePaws() {
        LatteScroll dense = new LatteScroll(), sparse = new LatteScroll();
        int[] ticks = { 2, 1, -3, 1, -2, 1 };
        long now = MS;
        for (int count : ticks) {
            dense.push(count, 40, now);
            sparse.push(count, 40, now);
            for (long step = 1; step < 105; step++) assertTrue(dense.sample(now + step * MS));
            now += 105 * MS;
            assertTrue(dense.sample(now));
            assertTrue(sparse.sample(now));
            assertEquals(dense.angle, sparse.angle, 1.e-8);
            assertEquals(dense.show, sparse.show, 1.e-8);
            assertEquals(dense.drive, sparse.drive, 1.e-8);
            assertEquals(signum(count), signum(dense.drive));
            assertTrue(dense.phase() >= 0 && dense.phase() < 1);
        }
        dense.sample(now + 204 * MS);
        double visible = dense.show, position = dense.angle;
        dense.push(-1, -40, now + 204 * MS);
        assertEquals(visible, dense.show);
        assertEquals(position, dense.angle);
        assertTrue(dense.sample(now + 252 * MS));
        assertTrue(dense.show > visible);
        assertFalse(dense.sample(now + 694 * MS));
        assertEquals(0, dense.drive);
        assertEquals(0, dense.show);
        dense.push(Integer.MIN_VALUE, -1, now);
        assertTrue(dense.sample(now + MS));
        assertTrue(Double.isFinite(dense.drive) && dense.drive < 0);
        assertFalse(dense.sample(now));
    }

    @Test
    void aNudgeMovesOnlyHerEyesThenASecondDeliberateReversalEarnsASmile() {
        LatteAttention face = new LatteAttention();
        LatteScroll wheel = new LatteScroll();
        face.watch(0, 200, 200, 128, 1, true, true);
        face.watch(.01, 209, 200, 128, 1, true, true);
        face.pose(.03, .02, 0, 1, 0, 0, 1, false, wheel);
        assertEquals(200, face.targetX);
        assertTrue(face.eyesX > face.lookX / 10);
        assertEquals(0, face.cheer);
        face.watch(.18, 191, 200, 128, 1, true, true);
        face.pose(.24, .03, 0, 1, 0, 0, 1, false, wheel);
        assertEquals(0, face.cheer);
        face.watch(.31, 209, 200, 128, 1, true, true);
        face.pose(.61, .05, 0, 1, 0, 0, 1, false, wheel);
        assertTrue(face.nuzzle > .95 && face.blink > .95 && face.cheer > 0);
        for (int i = 0; i < 21; i++) face.watch(.71 + i * .1, (i % 2 == 0 ? 191 : 209), 200, 128, 1, true, true);
        face.pose(2.82, .05, 0, 1, 0, 0, 1, false, wheel);
        assertEquals(0, face.cheer, "A five-second refractory period prevents a train of hearts");
        face.watch(3, 240, 200, 128, 1, true, true);
        for (int i = 1; i <= 120; ++i) {
            face.watch(3 + i / 120D, 240 + .5 * i, 200, 128, 0, true, true);
            assertEquals(240 + .5 * i, face.targetX, "Slow movement must not keep triggering fixation");
        }
        face.reset();
        face.watch(8, 200, 200, 128, 1, true, false);
        for (int i = 0; i < 60; ++i) face.watch(8 + i / 60D, i % 2 == 0 ? 191 : 209, 200, 128, 1, true, false);
        face.pose(9, .02, 0, 0, 0, 0, 1, false, wheel);
        assertEquals(0, face.nuzzle);
        assertEquals(0, face.cheer);
    }

    @Test
    void holdAndReleaseCannotResurrectAnOlderKeyOrLeaveAFloatingRoll() {
        for (int form = 0; form < LatteCursorSettings.LOOKS; ++form) {
            LatteCursorSession s = new LatteCursorSession();
            long now = MS;
            s.step(798, 452, 315, 248, now, STANDARD, form, false);
            s.wheel(-1, now);
            assertTrue(s.scroll.active);
            assertTrue(s.key(Keyboard.KEY_SPACE, true, now += 40 * MS));
            assertFalse(s.scroll.active);
            for (int i = 0; i < 50; i++) s.step(798, 452, 315, 248, now += 16 * MS, STANDARD, form, false);
            assertEquals(LatteGesture.SPACE, s.row);
            assertEquals(LatteGesture.CONTACT, s.phase);
            assertTrue(s.attention.peek > .95);
            assertTrue(s.key(Keyboard.KEY_NEXT, true, now));
            s.key(Keyboard.KEY_SPACE, false, now);
            assertEquals(Keyboard.KEY_NEXT, s.gesture.legend());
            s.key(Keyboard.KEY_NEXT, false, now += MS);
            for (int i = 0; i < 32; i++) s.step(798, 452, 315, 248, now += 16 * MS, STANDARD, form, false);
            assertEquals(0, s.gesture.legend());
            assertFalse(s.gesture.holding());
            assertEquals(0, s.attention.peek);
            s.wheel(-3, now);
            s.step(798, 452, 316, 248, now += MS, STANDARD.with("reducedMotion", true), form, true);
            assertFalse(s.path.dizzy || s.path.jumping || s.laser || s.scroll.active);
        }
    }

    private static void at(LatteChest box, double x, double y, long time) {
        box.step(560, 360, x, y, 268, 220, 74, time, false, null);
    }

    private static void spawn(LatteChest box, long start) {
        box.reset();
        at(box, 210, 205, start);
        at(box, 210, 205, start + 29999 * MS);
        assertFalse(box.visible);
        at(box, 210, 205, start + 30000 * MS);
        assertTrue(box.visible);
        at(box, 210, 205, start + 30200 * MS);
        assertTrue(box.hit(box.x, box.y));
        assertFalse(box.hit(box.x + box.side * .4, box.y));
    }

    @Test
    void chestIsStationaryAndUsesTheFirstMovementDeadlineEvenWhenKeyReactionIsDisabled() {
        LatteChest box = new LatteChest();
        spawn(box, 0);
        double x = box.x, y = box.y;
        at(box, 251, 218, 31_000 * MS);
        at(box, 387, 309, 35_999 * MS);
        assertTrue(box.visible);
        assertEquals(x, box.x);
        assertEquals(y, box.y);
        at(box, 387, 309, 36_000 * MS);
        assertFalse(box.visible);
        spawn(box, 0);
        box.activity(true, 31_000 * MS);
        assertFalse(box.visible);
        at(box, 218, 210, 31_050 * MS);
        box.activity(true, 60_001 * MS);
        at(box, 218, 210, 90_000 * MS);
        assertFalse(box.visible);
        at(box, 218, 210, 90_001 * MS);
        assertTrue(box.visible);
        box.step(560, 359, 218, 210, 268, 220, 74, 90_010 * MS, false, null);
        assertFalse(box.visible, "Window changed");
        box.step(560, 359, 218, 210, 268, 220, 74, 120_010 * MS, false, (a, b, r) -> false);
        assertFalse(box.visible, "Occupied margins stay empty");
    }

    @Test
    void aHeldControlBlocksTheIdleDeadlineWithoutPollingEveryFrame() {
        LatteChest box = new LatteChest();
        LatteChest.Space busy = new LatteChest.Space() {

            @Override
            public boolean idle() {
                return false;
            }

            @Override
            public boolean clear(double x, double y, double radius) {
                return fail("No free-space lookup while a button is held");
            }
        };
        at(box, 210, 205, 0);
        box.step(560, 360, 210, 205, 268, 220, 74, 30_000 * MS, false, busy);
        assertFalse(box.visible);
        at(box, 210, 205, 59_999 * MS);
        assertFalse(box.visible);
        at(box, 210, 205, 60_000 * MS);
        assertTrue(box.visible);
    }

    @Test
    void aToyStopsOnTheLastFreePixelWhenThrownOrDraggedTowardsASlot() {
        for (boolean release : new boolean[] { false, true }) {
            LatteChest box = new LatteChest();
            spawn(box, 0);
            double x = box.x, y = box.y;
            double boundary = x + 10 + box.side * .36 + .1;
            LatteChest.Space room = (a, b, radius) -> a + radius < boundary;
            box.down(false, x, y, 30_300 * MS);
            box.kind = 5;
            box.step(560, 360, x + 10, y, 268, 220, 74, 30_316 * MS, false, room);
            assertTrue(box.held);
            assertEquals(x + 10, box.x, 1.e-6);
            if (release) box.up(30_317 * MS);
            for (int i = 1; i <= 60; ++i) {
                box.step(560, 360, x + 100, y, 268, 220, 74, (30_317 + 16 * i) * MS, false, room);
                assertTrue(box.visible && !box.held && !box.chase && !box.hover);
                assertEquals(x + 10, box.x, 1.e-6);
                assertEquals(y, box.y, 1.e-6);
                assertEquals(LatteToy.CHARGE, box.prize.mode);
                assertFalse(box.hit(x + 100, y));
            }
            box.activity(false, 31_300 * MS);
            box.step(560, 360, x + 100, y, 268, 220, 74, 31_310 * MS, false, (a, b, r) -> false);
            assertFalse(box.visible, "A newly opened widget takes precedence over an idle toy");
        }
    }

    @Test
    void negativeSlotOffsetsAndAScrollingPanelKeepTheirFullHitArea() {
        Slot fixture = new Slot(null, 0, -18, 12);
        Container inventory = new Container() {

            {
                addSlotToContainer(fixture);
            }

            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return false;
            }
        };
        for (int left : new int[] { 133, 187, 622 }) {
            int top = 83;
            for (int col = 1; col <= 6; col++) {
                fixture.xDisplayPosition = -18 * col;
                fixture.yDisplayPosition = 12 + col * 18;
                int cx = left + fixture.xDisplayPosition + 8, cy = top + fixture.yDisplayPosition + 8;
                for (int r = 0; r <= 30; r++) {
                    assertTrue(LatteCursorInput.overSlot(inventory, left, top, cx - 8 - r, cy, r));
                    assertTrue(LatteCursorInput.overSlot(inventory, left, top, cx + r, cy + r + 8, r));
                    assertFalse(LatteCursorInput.overSlot(inventory, left, top, cx - 10 - r, cy, r));
                    assertFalse(LatteCursorInput.overSlot(inventory, left, top, cx, cy + r + 10, r));
                }
            }
        }
    }

    @Test
    void movingOntoAChestRechecksHoverPanelsBeforeOfferingTheClick() {
        LatteChest box = new LatteChest();
        spawn(box, 0);
        box.step(560, 360, box.x, box.y, 268, 220, 74, 30_222 * MS, false, (x, y, r) -> false);
        assertFalse(box.visible || box.hit(box.x, box.y));
    }

    @Test
    void everyPrizeFollowsBothWheelDirectionsOnTheFirstImpulse() {
        for (int i = 1; i <= 5; i++) {
            LatteChest box = new LatteChest();
            spawn(box, 0);
            long now = 30_300 * MS;
            box.down(false, box.x, box.y, now);
            box.up(now);
            box.kind = i;
            at(box, box.x, box.y, now += 600 * MS);
            for (int sign : new int[] { -1, 1, -1 }) {
                double x = box.x;
                assertTrue(box.wheel(sign * 120, x, box.y, now));
                at(box, x, box.y, now += 40 * MS);
                assertTrue(sign * (box.x - x) > 0);
                assertEquals(LatteToy.WHEEL, box.prize.mode);
            }
        }
    }

    @Test
    void aQuickDownUpBetweenFramesKeepsThePrizeEvenIfAKeyArrives() {
        LatteChest box = new LatteChest();
        int last = 0;
        for (int i = 0; i < 96; ++i) {
            spawn(box, 0);
            long time = 31_000 * MS;
            box.down(false, box.x, box.y, time);
            box.up(time);
            box.activity(true, time);
            at(box, box.x, box.y, time + MS);
            assertTrue(box.visible && box.emerging && box.opened);
            assertTrue(box.kind >= 1 && box.kind <= 5 && box.kind != last);
            last = box.kind;
            time += 530 * MS;
            at(box, box.x, box.y, time);
            assertFalse(box.wheel(-1, 0, 0, time));
            assertTrue(box.wheel(1, box.x, box.y, time));
            at(box, box.x, box.y, time += 67 * MS);
            assertEquals(LatteToy.WHEEL, box.prize.mode);
            box.down(false, box.x, box.y, time);
            for (int j = 0; j < 50; j++) {
                at(box, 256 + cos(j * .23) * 520, 168 + sin(j * .21) * 450, time += 16 * MS);
                assertTrue(box.held && box.chase);
                assertTrue(box.x >= box.side * .4 && box.x <= 560 - box.side * .4);
                assertTrue(box.y >= box.side * .4 && box.y <= 360 - box.side * .4);
            }
            box.up(time);
            at(box, 219, 199, time + 15_999 * MS);
            assertTrue(box.visible && !box.held);
            at(box, 219, 199, time + 16_000 * MS);
            assertFalse(box.visible);
        }
    }

    @Test
    void distinctActionSoundsShareAQuietWindowExceptForMatchedEvents() {
        for (int a = 1; a <= 5; a++) {
            for (int b = 1; b <= 5; b++) {
                boolean pair = a == 1 && b == 2 || a == 2 && b == 1 || a == 4 && b == 5;
                assertFalse(LatteSound.canFollow(a, b, 104 * MS));
                assertEquals(pair, LatteSound.canFollow(a, b, 120 * MS));
                assertTrue(LatteSound.canFollow(a, b, 350 * MS));
            }
        }
    }
}

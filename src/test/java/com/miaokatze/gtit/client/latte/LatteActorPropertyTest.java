// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;

import org.junit.jupiter.api.Test;

class LatteActorPropertyTest {

    private static LatteActorPose.Frame frame() {
        LatteActorPose.Frame f = new LatteActorPose.Frame();
        f.gesture = new LatteGesture();
        f.path = new LatteCursorPath();
        f.scroll = new LatteScroll();
        f.mood = new LatteAttention();
        f.heading = Float.NaN;
        f.now = 1_000_000_000L;
        return f;
    }

    @Test
    void idleHeadingDoesNotKeepTheMeshAwake() {
        var f = frame();
        f.path.heading = 23;
        f.path.rest = 9;
        assertEquals(33_000_000L, LatteActorPose.period(0, f.path, f.mood));
        f.path.rest = 24;
        assertEquals(66_000_000L, LatteActorPose.period(15, f.path, f.mood));
        f.mood.ear = 1;
        assertEquals(8_000_000L, LatteActorPose.period(15, f.path, f.mood));
        f.mood.ear = f.path.rest = 0;
        assertEquals(8_000_000L, LatteActorPose.period(0, f.path, f.mood));
    }

    @Test
    void ornamentsFollowTheRightActorAndPreviewKeepsItsOwnClock() throws IOException {
        var views = LatteProjectionPropertyTest.pack();
        for (int look = 0; look < views.length; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + look);
            LatteJoints joints = rig.joints;
            assertNotNull(joints);
            assertEquals(look == 3, joints.ribbon >= 0);
            LatteMotion pose = new LatteMotion(rig);
            var f = frame();
            pose.articulate(rig, views[look], f);
            float[] neutral = pose.transforms.clone();
            boolean[] visible = pose.visible.clone();
            if (joints.cat) assertFalse(pose.visible[joints.ribbon / 9]);
            f.now += 25_000_000L;
            f.ribbon = true;
            f.heading = 90;
            f.mood.tilt = 1;
            f.row = LatteGesture.WALK;
            pose.articulate(rig, views[look], f);
            if (joints.cat) assertTrue(pose.visible[joints.ribbon / 9]);
            var preview = frame();
            preview.now = f.now + 10_000_000L;
            pose.articulate(rig, views[look], preview);
            assertArrayEquals(visible, pose.visible);
            // Dormant bones are not composed and have no world transform.
            for (int i = 0; i < neutral.length; i++)
                if (visible[i / 12]) assertEquals(neutral[i], pose.transforms[i], .0001F);
        }
    }

    @Test
    void springAndLandingStayInsideTheStickerAtEveryBearing() throws IOException {
        var views = LatteProjectionPropertyTest.pack();
        for (int look = 0; look < views.length; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + look);
            LatteMotion pose = new LatteMotion(rig);
            for (int yaw = 0; yaw < 360; yaw += 30) {
                var f = frame();
                f.heading = yaw;
                f.ribbon = true;
                for (int step = -1; step <= 13; step++) {
                    f.now += 24_000_000L;
                    f.row = step < 0 ? LatteGesture.STALK : step > 12 ? LatteStride.BRAKE : LatteStride.LEAP;
                    f.path.prowl = step < 0 ? 1 : 0;
                    f.path.land = step > 12 ? .9 : 0;
                    f.phase = f.path.flight = Math.max(0, Math.min(1, step / 12D));
                    f.path.lift = 30 * Math.sin(Math.PI * f.phase);
                    pose.articulate(rig, views[look], f);
                    assertTrue(LatteProjectionPropertyTest.minimumMargin(rig, pose, pose.lens) >= 2.99F);
                    LatteFraming framing = pose.actor.framing;
                    assertTrue(framing.count > 0);
                    for (int i = 0; i < framing.count; i++) assertTrue(Float.isFinite(framing.shadows[i]));
                }
            }
        }
    }

    @Test
    void wheelUsesTheLiveAngleAndTwoIndependentPawsWithoutKeycaps() throws IOException {
        var views = LatteProjectionPropertyTest.pack();
        for (int look = 0; look < views.length; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + look);
            LatteMotion pose = new LatteMotion(rig);
            var f = frame();
            f.row = LatteGesture.ROLL;
            f.heading = 23;
            f.scroll.active = true;
            f.scroll.show = 1;
            f.scroll.drive = .8;
            for (int i = 0; i < 36; i++) {
                f.now += 10_000_000L;
                f.scroll.angle = i * 10;
                f.scroll.stroke = Math.toRadians(2 * f.scroll.angle);
                pose.articulate(rig, views[look], f);
                var joints = rig.joints;
                assertTrue(pose.visible[joints.roller / 9] && pose.visible[joints.cradle / 9]);
                for (int slot : joints.switches) assertFalse(pose.visible[slot / 9]);
                assertEquals(f.scroll.angle, pose.pose[joints.roller], .001);
                assertTrue(LatteProjectionPropertyTest.minimumMargin(rig, pose, pose.lens) >= 2.99F);
                int near = Math.cos(f.scroll.stroke) > 0 ? 0 : 1;
                int hand = joints.sides[near].paw;
                double radius = Math.hypot(
                    pose.pose[hand + 4] - pose.pose[joints.roller + 4],
                    pose.pose[hand + 5] - pose.pose[joints.roller + 5]);
                assertEquals(13.65, radius, .9);
            }
        }
    }

    @Test
    void aNewLensDoesNotShrinkTheActorBeforeTheStrokeOrDelayTheDownbeat() throws IOException {
        var views = LatteProjectionPropertyTest.pack();
        for (int look = 0; look < views.length; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + look);
            int h = rig.joints.head / 9 * 12;
            for (int row : new int[] { LatteGesture.KEY, LatteGesture.ENTER, LatteGesture.RIGHT }) {
                var f = frame();
                f.row = LatteStride.BREATHE;
                f.heading = -24;
                LatteMotion pose = new LatteMotion(rig);
                pose.articulate(rig, views[look], f);
                float[] m = pose.transforms, a = new float[2], b = new float[2];
                pose.lens.project(m[h + 3], m[h + 7], m[h + 11], a);
                f.row = row;
                f.heading = Float.NaN;
                f.now += 16_666_667L;
                pose.articulate(rig, views[look], f);
                pose.lens.project(m[h + 3], m[h + 7], m[h + 11], b);
                assertTrue(Math.hypot(a[0] - b[0], a[1] - b[1]) < 6.5);
                f.now += 30_000_000L;
                f.phase = LatteGesture.CONTACT * .5;
                pose.articulate(rig, views[look], f);
                // A new key under the raised paws inherits the original
                // downbeat, even when that is only a few milliseconds away.
                f.row = LatteGesture.SPACE;
                f.phase = LatteGesture.CONTACT * .92;
                f.now += 25_000_000L;
                pose.articulate(rig, views[look], f);
                f.now += 5_000_000L;
                f.phase = LatteGesture.CONTACT;
                pose.articulate(rig, views[look], f);
                assertSame(views[look].views[f.row], pose.lens);
                LatteMotion landing = new LatteMotion(rig);
                landing.cursor(rig, rig.cursor[f.row], f.phase, 0, 0);
                for (var side : rig.joints.sides) {
                    int i = side.paw / 9 * 12;
                    for (int k = i; k < i + 12; k++) assertEquals(landing.transforms[k], m[k], .0001F);
                }
            }
        }
    }

    @Test
    void liveYawCrossesTheSeamWithoutASecondTurnDuringGaitChanges() throws IOException {
        var views = LatteProjectionPropertyTest.pack();
        for (int look = 0; look < views.length; look++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + look);
            LatteMotion pose = new LatteMotion(rig);
            var f = frame();
            for (int step = 0; step < 32; step++) {
                f.heading = (float) Math.IEEEremainder(124 + 11 * step, 360);
                f.row = step < 4 ? LatteGesture.WALK : step < 12 ? 4 : LatteGesture.STALK;
                f.now += 16_666_667L;
                f.phase = step / 32D;
                pose.articulate(rig, views[look], f);
                // Recover the camera rotation from the root's X axis,
                // factoring out the authored lean.
                double y = Math.toRadians(pose.pose[1]), z = Math.toRadians(pose.pose[2]);
                double local = Math.atan2(-Math.sin(y), Math.cos(z) * Math.cos(y));
                double world = Math.atan2(pose.transforms[8], pose.transforms[0]);
                double yaw = Math.toDegrees(local - world) + pose.lens.yaw;
                assertEquals(0, LatteStride.delta(f.heading, yaw), .001);
            }
        }
    }

}

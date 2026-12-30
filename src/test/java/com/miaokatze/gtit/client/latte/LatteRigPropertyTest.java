// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import net.minecraft.util.Vec3;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

/** The decoder is public. The artist's optional delivery tree is never a test classpath dependency. */
class LatteRigPropertyTest {

    @Test
    void malformedHeaderIsRejectedBeforeAllocation() {
        assertThrows(IOException.class, () -> LatteRig.read(0, new ByteArrayInputStream(new byte[48])));
    }

    @Test
    void approachingStrikingAndRecoveringKeepTheSelectedItemInItsAssignedPalm() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            for (Grip grip : Grip.values()) {
                if (grip == Grip.EMPTY) continue;
                LatteMotion motion = new LatteMotion(rig);
                LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
                int hand = (grip == Grip.BOW || grip == Grip.SHIELD ? battle.left : battle.right).socket;
                int time = 0;
                Beat action = switch (grip) {
                    case BLADE -> Beat.SWING;
                    case SHIELD -> Beat.GUARD;
                    default -> Beat.AIM;
                };
                for (Beat beat : new Beat[] { Beat.READY, action, Beat.READY, Beat.WARN, Beat.RETREAT, Beat.EASE }) {
                    LattePose base = switch (beat) {
                        case READY -> LattePose.RUN;
                        case RETREAT -> LattePose.WALK;
                        default -> LattePose.IDLE;
                    };
                    for (int tick = 0; tick < (beat == Beat.EASE ? 22 : 9); tick++) {
                        sample(rig, motion, style, time++, base, beat, grip);
                        String label = LatteRig.NAMES[style] + "/" + grip + "/" + beat + "/" + tick;
                        assertEquals(hand, battle.socket, label);
                        assertTrue(motion.visible[hand], label);
                        if (beat != Beat.AIM || grip != Grip.BOW) assertEquals(-1, battle.drawStage, label);
                        Vec3 at = point(motion.transforms, hand, rig.bones[hand].rest);
                        assertTrue(Double.isFinite(at.xCoord + at.yCoord + at.zCoord), label);
                    }
                }
                sample(rig, motion, style, time, LattePose.IDLE, Beat.NONE, Grip.EMPTY);
                assertEquals(-1, battle.socket);
            }
        }
    }

    @Test
    void aBlockedLaneLowersTheBowWithoutDrawingAgainOrReplacingAnInteraction() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteMotion motion = new LatteMotion(rig);
            LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
            sample(rig, motion, style, 0, LattePose.IDLE, Beat.AIM, Grip.BOW);
            sample(rig, motion, style, 29, LattePose.IDLE, Beat.AIM, Grip.BOW);
            assertEquals(2, battle.drawStage);
            float elevation = battle.elevation;
            sample(rig, motion, style, 30, LattePose.IDLE, Beat.WARN, Grip.BOW);
            assertEquals(elevation, battle.elevation, .001F);
            assertEquals(-1, battle.drawStage);
            sample(rig, motion, style, 35, LattePose.IDLE, Beat.WARN, Grip.BOW);
            assertTrue(battle.elevation > elevation);
            assertEquals(battle.left.socket, battle.socket);
            sample(rig, motion, style, 36, LattePose.PET, Beat.WARN, Grip.BOW);
            assertEquals(-1, battle.socket);
            assertEquals(Beat.NONE, battle.beat);
        }
    }

    @Test
    void aCutCarriesTheShoulderAndPalmAcrossTheTargetWithoutMovingEitherPlantedFoot() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory());
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteMotion motion = new LatteMotion(rig);
            LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
            int hand = battle.right.socket;
            int shoulder = rig.bones[rig.bones[rig.bones[hand].parent].parent].parent;
            for (int i = 0; i < 10; i++) sample(rig, motion, style, i, LattePose.IDLE, Beat.READY, Grip.BLADE);
            float[] guard = motion.transforms.clone();
            Vec3 home = point(guard, hand, rig.bones[hand].rest);
            Vec3 back = point(guard, shoulder, rig.bones[shoulder].rest);
            int planted = 0;
            for (int i = 0; i < rig.bones.length; i++) {
                if (!motion.visible[i] || !LatteStance.touchesFloor(rig.bones[i].mesh)) continue;
                assertTrue(Math.abs(guard[i * 12 + 11]) > 1, "Boots should be staggered");
                planted++;
            }
            assertEquals(2, planted);
            for (int i = 0; i < 10; i++) {
                sample(rig, motion, style, 10 + i, LattePose.ATTACK, Beat.SWING, Grip.BLADE);
                if (i == 3) {
                    Vec3 finish = point(motion.transforms, hand, rig.bones[hand].rest);
                    assertTrue(finish.xCoord > 1 && battle.angle > 50, "Finish across the body");
                }
                if (i == 2) {
                    Vec3 edge = point(motion.transforms, hand, rig.bones[hand].rest);
                    Vec3 front = point(motion.transforms, shoulder, rig.bones[shoulder].rest);
                    assertTrue(front.zCoord > back.zCoord + 2, "Shoulder must drive the strike");
                    assertTrue(edge.zCoord > home.zCoord + 5 && edge.xCoord > home.xCoord + 3);
                    assertTrue(battle.elevation > 65 && battle.elevation < 115);
                }
                for (int b = 0; b < rig.bones.length; b++) {
                    if (!motion.visible[b] || !LatteStance.touchesFloor(rig.bones[b].mesh)) continue;
                    for (int k = b * 12; k < b * 12 + 12; k++) assertEquals(guard[k], motion.transforms[k], .001F);
                }
            }
        }
    }

    @Test
    void drawingSeparatesTheHandsAndShootingRecoilsBothOfThem() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory());
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            for (Grip grip : new Grip[] { Grip.BOW, Grip.CROSSBOW }) {
                LatteMotion motion = new LatteMotion(rig);
                LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
                int right = battle.right.socket, left = battle.left.socket;
                for (int tick = 0; tick < 30; tick++) sample(rig, motion, style, tick, LattePose.IDLE, Beat.AIM, grip);
                Vec3 bow = point(motion.transforms, left, rig.bones[left].rest);
                Vec3 hand = point(motion.transforms, right, rig.bones[right].rest);
                assertTrue(bow.zCoord - hand.zCoord > (grip == Grip.BOW ? 5 : 3), LatteRig.NAMES[style]);
                if (grip == Grip.BOW) {
                    int elbow = rig.bones[rig.bones[right].parent].parent;
                    Vec3 at = point(motion.transforms, elbow, rig.bones[elbow].rest);
                    assertTrue(at.zCoord < hand.zCoord - 1 && at.yCoord > hand.yCoord - 1.8, "Draw elbow by cheek");
                }
                sample(rig, motion, style, 30, LattePose.ATTACK, Beat.RELEASE, grip);
                sample(rig, motion, style, 31, LattePose.ATTACK, Beat.RELEASE, grip);
                Vec3 released = point(motion.transforms, right, rig.bones[right].rest);
                assertTrue(released.zCoord < hand.zCoord - .2);
                if (grip != Grip.BOW) {
                    Vec3 support = point(motion.transforms, left, rig.bones[left].rest);
                    assertTrue(support.zCoord < bow.zCoord - .2);
                    assertTrue(battle.elevation < 0);
                }
            }
        }
    }

    @Test
    void nativeReachAndRecoilMoveTheFiringArmAndReturnToTheSameGuard() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory());
        for (int style = 1; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteMotion motion = new LatteMotion(rig);
            LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
            float[] guard = null;
            for (int frame = 0; frame <= 3; frame++) {
                long now = TimelineTimebase.fromLegacyTicks20(frame == 0 ? 1 : 21);
                battle.begin(LattePose.IDLE, now, 1, Beat.LOAD, Grip.GUN, style, 40, 0, 0, 0);
                float[] pose = battle.overlay(motion, LattePose.IDLE);
                battle.firearm(-5, -1, 4, 5, 0, 4, 0, 0, 0, frame == 1 ? 1 : 0, frame == 2 ? 1 : 0);
                int bone = rig.bones[battle.right.socket].parent;
                int start = rig.bones[bone].parent * 9;
                float[] arm = java.util.Arrays.copyOfRange(pose, start, start + 9);
                if (frame == 0) guard = arm;
                else if (frame == 3) assertArrayEquals(guard, arm, .0001F);
                else assertFalse(java.util.Arrays.equals(guard, arm));
                assertEquals(0F, battle.elevation);
            }
        }
    }

    @Test
    void theCommonOverlayAddsNoGunPitchAndTheMagazineCannotDragTheFiringArm() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory());
        for (int style = 1; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteMotion motion = new LatteMotion(rig);
            LatteBattlePose battle = motion.battle = new LatteBattlePose(rig);
            int tick = 0;
            for (float pitch : new float[] { 0, -17, 23 }) {
                for (Beat beat : new Beat[] { Beat.READY, Beat.LOAD, Beat.AIM, Beat.RELEASE, Beat.RELEASE, Beat.WARN,
                    Beat.READY }) {
                    long now = TimelineTimebase.fromLegacyTicks20(++tick);
                    battle.begin(LattePose.IDLE, now, tick, beat, Grip.GUN, style, 46, pitch, 0, 0);
                    float[] pose = battle.overlay(motion, LattePose.IDLE);
                    assertEquals(pitch, battle.elevation);
                    assertEquals(0F, battle.angle);
                    battle.twoHands(-3, -1, 3, 4, 0, 4, 0, 0, 0);
                    float[] fixed = pose.clone();
                    for (int dy = -38; dy <= 20; dy++) {
                        battle.twoHands(-3, -1, 3, 4, 0, 4, 2, dy, 9);
                        int bone = battle.right.socket;
                        for (int link = 0; link < 3; link++) {
                            bone = rig.bones[bone].parent;
                            for (int channel = bone * 9; channel < bone * 9 + 9; channel++)
                                assertEquals(fixed[channel], pose[channel]);
                        }
                    }
                    assertFalse(java.util.Arrays.equals(fixed, pose), "The free hand should still follow the magazine");
                }
            }
        }
    }

    @Test
    void repeatedArmedSwingsKeepTheOriginalStrideClock() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory());
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteMotion motion = new LatteMotion(rig);
            motion.battle = new LatteBattlePose(rig);
            for (int tick = 0; tick < 30; tick++) {
                long now = TimelineTimebase.fromLegacyTicks20(tick);
                motion.face.rest();
                LattePose base = motion.battle
                    .begin(LattePose.RUN, now, tick / 10 + 1, Beat.SWING, Grip.BLADE, style, 0, 0, 0, 0);
                assertEquals(LattePose.RUN, base);
                motion.update(rig, base, 0, now, 0, 0, 0, false);
                assertEquals(tick, motion.elapsedTicks(), .001F);
            }
        }
    }

    private static void sample(LatteRig rig, LatteMotion motion, int style, int time, LattePose base, Beat beat,
        Grip grip) {
        long now = TimelineTimebase.fromLegacyTicks20(time);
        motion.face.rest();
        LattePose pose = motion.battle.begin(base, now, beat.ordinal(), beat, grip, style, 30, 0, 0, 0);
        motion.update(rig, pose, 0, now, 0, 0, 0, false);
    }

    @Test
    void leavingStartsOnTheLastVisibleFrameAndCannotRewindTheLiveActor() throws IOException {
        File root = new File("plan/latte/runtime/assets/gtit/latte");
        assumeTrue(root.isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            for (LattePose pose : new LattePose[] { LattePose.IDLE, LattePose.SEATED, LattePose.NAP, LattePose.EAT }) {
                LatteMotion live = new LatteMotion(rig), exit = new LatteMotion(rig);
                live.mounted(style);
                for (int i = 0; i < 10; i++)
                    live.update(rig, pose, 0, TimelineTimebase.fromLegacyTicks20(i), i * 2, 6, 0, i > 4);
                float[] before = live.transforms.clone();
                exit.depart(rig, live, pose.seated(), 0);
                assertArrayEquals(live.visible, exit.visible);
                for (int i = 0; i < live.visible.length; i++) {
                    if (!live.visible[i]) continue;
                    for (int p = i * 12; p < (i + 1) * 12; p++) assertEquals(before[p], exit.transforms[p], .0001F);
                }
                for (int i = 1; i <= 30; i++) {
                    exit.depart(rig, live, pose.seated(), i / 30F);
                    for (float value : exit.transforms) assertTrue(Float.isFinite(value));
                }
                assertFalse(java.util.Arrays.equals(before, exit.transforms));
                assertArrayEquals(before, live.transforms);
                assertEquals(9F, live.elapsedTicks());
            }
        }
    }

    @Test
    void theKeyMatchesTheButtonAtPickupAndStaysBetweenBothPalmsThroughTheSlide() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            assertTrue(rig.palm >= 0);
            assertNotNull(rig.hug);
            assertNotNull(rig.hugSeated);
            checkGrip(rig, style, LattePose.IDLE, 25);
            checkGrip(rig, style, LattePose.SEATED, style == 2 ? 15.8F : 17);
        }
    }

    private static void checkGrip(LatteRig rig, int style, LattePose pose, float centerY) {
        float span = (float) (1.1 * Math.sqrt(18 * 18 + 22 * 22 + 16 * 16) / 1.73);
        var lens = new LatteProjection.Lens(9, 3.5F, span, LatteProjection.SIZE / 2);
        var right = rig.bones[rig.palm];
        var left = oppositePalm(rig, right.rest);
        LatteMotion live = new LatteMotion(rig), exit = new LatteMotion(rig);
        live.mounted(style);
        live.update(rig, pose, 0, 0, 0, 0, 0, false);
        Vec3 last = null;
        float[] pixel = new float[2], m = exit.transforms;
        int p = rig.palm * 12;
        for (int i = 24; i <= 100; i++) {
            String label = LatteRig.NAMES[style] + "/" + pose + " at " + i + "%";
            exit.depart(rig, live, pose.seated(), i / 100F);
            assertTrue(exit.visible[rig.palm], label);
            // The socket carries the key. Its parent still carries the actual palm at the same rest point.
            Vec3 key = point(m, rig.palm, right.rest);
            Vec3 hand = point(m, right.parent, right.rest);
            double width = Math.hypot(Math.hypot(m[p], m[p + 4]), m[p + 8]);
            lens.project((float) key.xCoord, (float) key.yCoord - centerY, (float) key.zCoord, pixel);
            // Portrait frames are 10:9. The orthographic span is measured along the shorter side.
            double x = .5 + .9 * (pixel[0] / LatteProjection.SIZE - .5), y = pixel[1] / LatteProjection.SIZE;
            assertEquals(.23, .9 * width / span, i == 24 ? .01 : .03, label);
            if (i == 24) {
                assertEquals(.16, x, .01, label);
                assertEquals(.84, y, .01, label);
                assertFacingCamera(m, p, width, lens, label);
            } else assertTrue(key.distanceTo(last) < width * (i <= 48 ? .16 : .08), label);
            if (i < 48) {
                assertTrue(hand.distanceTo(key) < .62 * width, label);
            } else {
                assertEquals(.5, x, .08, label);
                assertTrue(y > .56 && y < .86, label);
                assertTrue(exit.visible[left.parent], label);
                Vec3 other = point(m, left.parent, left.rest);
                assertEquals(.5, hand.distanceTo(key) / width, .15, label);
                assertEquals(.5, other.distanceTo(key) / width, .15, label);
                assertTrue(hand.distanceTo(other) > .6 * width, label);
            }
            last = key;
        }
    }

    private static void assertFacingCamera(float[] m, int p, double width, LatteProjection.Lens lens, String label) {
        // The handoff must preserve all three axes of the GUI key, including the raised paw relief.
        double sy = lens.sinYaw, cy = lens.cosYaw, sp = lens.sinPitch, cp = lens.cosPitch;
        double[] inverse = { cy, sy * sp, -sy * cp, 0, cp, sp, sy, -cy * sp, cy * cp };
        for (int i = 0; i < 9; i++) assertEquals(inverse[i], m[p + i + i / 3] / width, .04, label);
    }

    private static LatteRig.Bone oppositePalm(LatteRig rig, float[] rest) {
        // Only the prop hand carries a tag. The other hand has a matching empty locator across the body.
        for (var bone : rig.bones) {
            if (bone.mesh.length == 0 && bone.parent >= 0
                && Math.abs(bone.rest[0] + rest[0]) < .25
                && Math.abs(bone.rest[1] - rest[1]) < .1
                && Math.abs(bone.rest[2] - rest[2]) < .1) return bone;
        }
        return fail("Missing opposite palm locator");
    }

    private static Vec3 point(float[] m, int bone, float[] rest) {
        int p = bone * 12;
        float x = rest[0], y = rest[1], z = rest[2];
        return Vec3.createVectorHelper(
            m[p] * x + m[p + 1] * y + m[p + 2] * z + m[p + 3],
            m[p + 4] * x + m[p + 5] * y + m[p + 6] * z + m[p + 7],
            m[p + 8] * x + m[p + 9] * y + m[p + 10] * z + m[p + 11]);
    }

    @Test
    void theBoxKeepsItsScaleUntilReleaseAndTheKittenReachesFullHeightByLanding() {
        assertEquals(1.548F, LatteRig.visualHeight(0), 1e-6);
        assertEquals(1.96F, LatteRig.visualHeight(1));
        assertEquals(1.96F, LatteRig.visualHeight(2));
        assertEquals(3.35F, LatteRig.visualHeight(LatteRig.TABBY_RIG));
        float previous = 1.29F;
        for (int i = 0; i <= LattePose.EMERGE_TICKS * 10; i++) {
            float age = i / 10F;
            float height = LatteRig.openingHeight(age);
            if (age <= LattePose.EMERGE_RELEASE) assertEquals(1.29F, height);
            if (age >= LattePose.EMERGE_LAND) assertEquals(LatteRig.visualHeight(0), height);
            assertTrue(height >= previous && height - previous < .008F);
            previous = height;
        }
    }

    @Test
    void theKittenKeepsHerWorldProportionsAcrossBothSetsOfMeshes() throws IOException {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        double ratio = 1.548 / 1.96;
        double kitten = LatteProjectionPropertyTest.rig(0).height;
        double adult = LatteProjectionPropertyTest.rig(1).height;
        assertEquals(ratio, LatteRig.portraitScale(0) * kitten / adult, 1e-6);
        double pawKitten = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE).height;
        double pawAdult = LatteProjectionPropertyTest.rig(LatteRig.CURSOR_BASE + 1).height;
        assertEquals(ratio, LatteRig.relativeHeight(0) * pawKitten / pawAdult, 1e-6);
    }

    @Test
    void cartonOnlyDrawsDuringOpeningEvenIfTheGreetingIsInterrupted() throws IOException {
        File file = new File("plan/latte/runtime/assets/gtit/latte/kitten.ltv");
        assumeTrue(file.isFile(), "Optional private runtime pack");
        LatteRig rig = LatteRig.read(0, new ByteArrayInputStream(Files.readAllBytes(file.toPath())));
        int box = -1;
        for (int i = 0; i < rig.bones.length; i++) {
            if (rig.bones[i].mask == LatteMotion.PARCEL) box = i;
        }
        assertTrue(box >= 0);
        float[] closed = LatteCarton.mesh(rig);
        assertTrue(closed.length > 0);
        float tallest = 0;
        for (int face = 0; face < closed.length; face += LatteRig.FACE) {
            for (int a = face + 3; a < face + LatteRig.FACE; a += 5) {
                assertTrue(Math.abs(closed[a]) <= .4375F && Math.abs(closed[a + 2]) <= .4375F);
                assertTrue(closed[a + 1] >= 0 && closed[a + 1] <= .82F);
                tallest = Math.max(tallest, closed[a + 1]);
                assertTrue(closed[a + 3] >= 0 && closed[a + 3] <= 16);
                assertTrue(closed[a + 4] >= 0 && closed[a + 4] <= 16);
            }
        }
        assertEquals(.8125F, tallest, .006F);
        for (LattePose next : new LattePose[] { LattePose.HELLO, LattePose.HURT, LattePose.IDLE }) {
            LatteMotion motion = new LatteMotion(rig);
            motion.update(rig, LattePose.EMERGE, 0, 0, 0, 0, 11, false);
            assertTrue(motion.visible[box]);
            assertEquals(11F, motion.elapsedTicks());
            motion.update(rig, next, 255, TimelineTimebase.fromLegacyTicks20(1), 0, 0, 0, false);
            assertFalse(motion.visible[box]);
            motion.update(
                rig,
                LattePose.EMERGE,
                0,
                TimelineTimebase.fromLegacyTicks20(2),
                0,
                0,
                LattePose.EMERGE_TICKS - 1,
                false);
            assertFalse(motion.visible[box]);
        }
    }

    @Test
    void everyDistributedRigDecodesAndCanBeSampledWithoutOpenGl() throws IOException {
        File root = new File("plan/latte/runtime/assets/gtit/latte");
        assumeTrue(root.isDirectory(), "Optional private runtime pack");
        assertArrayEquals(
            new String[] { "kitten", "companion", "soldier", "maodie", "paw_kitten", "paw_companion", "paw_soldier",
                "paw_block", "toy_fish", "toy_mouse", "toy_bubble", "toy_feather", "toy_yarn", "paw_chest" },
            LatteRig.NAMES);
        assertEquals(LatteRig.NAMES.length, root.listFiles((dir, file) -> file.endsWith(".ltv")).length);
        for (int i = 0; i < LatteRig.NAMES.length; i++) {
            String name = LatteRig.NAMES[i];
            byte[] raw = Files.readAllBytes(new File(root, name + ".ltv").toPath());
            LatteRig rig = LatteRig.read(i, new ByteArrayInputStream(raw));
            assertTrue(rig.bones.length > 0, name);
            float[] pose = new float[rig.bones.length * 9];
            LatteRig.Motion idle = rig.clips.get(LattePose.IDLE);
            assertNotNull(idle, name);
            for (LattePose key : LattePose.values()) {
                if (i >= LatteRig.TOY_BASE && key != LattePose.IDLE) continue;
                LatteRig.Motion motion = rig.clips.get(key);
                assertNotNull(motion);
                if (key == LattePose.EMERGE) {
                    if (i == 0) {
                        assertNotSame(idle, motion);
                        assertFalse(motion.loop);
                        assertEquals(TimelineTimebase.fromLegacyTicks20(LattePose.EMERGE_TICKS), motion.duration);
                    } else assertSame(idle, motion, name);
                } else if (i < LatteRig.TABBY_RIG && key == LattePose.WATCH_FLOAT) {
                    // Breathing loops under the procedural downward gaze. The initial greeting remains a one-shot.
                    assertSame(idle, motion, name);
                    assertTrue(motion.loop, name);
                    assertFalse(rig.clips.get(LattePose.FISH).loop, name);
                } else if (i < LatteRig.TABBY_RIG && (key.seated() || key.ordinal() >= LattePose.PET.ordinal()
                    || key == LattePose.SIT
                    || key == LattePose.ATTACK
                    || key == LattePose.RESCUE
                    || key == LattePose.SPECIAL
                    || key == LattePose.EAT
                    || key == LattePose.SERVE
                    || key == LattePose.WORRY)) {
                        assertNotSame(idle, motion, name + "/" + key);
                    }
                if (i == LatteRig.TABBY_RIG && key.ordinal() >= LattePose.HISS.ordinal()
                    && key.ordinal() <= LattePose.POUNCE.ordinal()) assertNotSame(idle, motion, name + "/" + key);
                for (long time : new long[] { 0, motion.duration / 3, motion.duration, Long.MAX_VALUE }) {
                    motion.sample(time, pose);
                    for (float x : pose) if (!Float.isFinite(x)) fail(name + "/" + key);
                }
            }
            if (i < LatteRig.CURSOR_BASE) {
                assertEquals(0, rig.cursor.length, name);
            } else {
                boolean toy = i >= LatteRig.TOY_BASE && i < LatteRig.CHEST;
                boolean chest = i == LatteRig.CHEST;
                if (!toy && !chest) assertDoesNotThrow(() -> new LattePawKey(rig), name);
                if (chest) {
                    assertTrue(idle.loop, name);
                    assertEquals(3, rig.bones.length, name);
                    assertEquals(LatteRig.PAW_PALETTE, rig.texture);
                }
                if (toy) {
                    assertTrue(idle.loop, name);
                    assertEquals(LatteRig.TOY_PALETTE, rig.texture);
                }
                int count = toy ? LatteRig.TOY_CLIPS : chest ? LatteRig.CHEST_CLIPS : LatteRig.CURSOR_CLIPS;
                assertEquals(count, rig.cursor.length, name);
                for (int row = 0; row < count; row++) {
                    var clip = rig.cursor[row];
                    assertNotNull(clip, name + " cursor row " + row);
                    if (toy) {
                        assertFalse(clip.loop, name);
                        clip.sample(0, pose);
                        float[] start = pose.clone();
                        clip.sample(clip.duration / 4, pose);
                        assertFalse(java.util.Arrays.equals(pose, start), name + " cursor row " + row);
                        for (int j = 0; j < row; j++) assertNotSame(rig.cursor[j], clip, name);
                    }
                    for (int k = 0; k <= 8; k++) {
                        clip.sample((long) clip.duration * k / 8, pose);
                        for (float value : pose) if (!Float.isFinite(value)) fail(name + "/" + row);
                    }
                }
            }
            int style = i;
            raw[8] ^= 1;
            assertThrows(IOException.class, () -> LatteRig.read(style, new ByteArrayInputStream(raw)));
        }
    }
}

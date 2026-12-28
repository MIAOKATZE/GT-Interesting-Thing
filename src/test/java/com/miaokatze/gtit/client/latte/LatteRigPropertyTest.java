// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;

/** The decoder is public. The artist's optional delivery tree is never a test classpath dependency. */
class LatteRigPropertyTest {

    @Test
    void malformedHeaderIsRejectedBeforeAllocation() {
        assertThrows(IOException.class, () -> LatteRig.read(0, new ByteArrayInputStream(new byte[48])));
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

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class LatteProjectionPropertyTest {

    private static final Path PACK = Paths.get("plan/latte/runtime/assets/gtit/latte");

    @Test
    void rejectsTruncationTrailingDataInvalidScalesAndOutOfRangeSockets() throws IOException {
        int bytes = 4 + LatteProjection.LOOKS * (LatteProjection.CAM2_VIEWS * 16 + LatteProjection.SOCKETS * 14);
        ByteBuffer data = ByteBuffer.allocate(bytes + 1);
        data.putInt(0x43414D32);
        for (int i = 0; i < LatteProjection.LOOKS; i++) {
            for (int j = 0; j < LatteProjection.CAM2_VIEWS; j++) {
                data.putFloat(0)
                    .putFloat(0)
                    .putFloat(32)
                    .putFloat(113);
            }
            data.position(data.position() + LatteProjection.SOCKETS * 14);
        }
        assertEquals(LatteProjection.LOOKS, read(data, bytes).length);
        assertThrows(IOException.class, () -> read(data, bytes - 1));
        assertThrows(IOException.class, () -> read(data, bytes + 1));
        for (float span : new float[] { -1, 0, 200, Float.NaN, Float.NEGATIVE_INFINITY }) {
            data.putFloat(12, span);
            assertThrows(IOException.class, () -> read(data, bytes));
        }
        data.putFloat(12, 32)
            .putShort(4 + LatteProjection.CAM2_VIEWS * 16, (short) 512);
        assertThrows(IOException.class, () -> read(data, bytes));
    }

    private static LatteProjection[] read(ByteBuffer b, int length) throws IOException {
        return LatteProjection.read(new ByteArrayInputStream(b.array(), 0, length));
    }

    @Test
    void optionalPadDataCannotPartiallyReplaceTheLegacyLayout() throws IOException {
        LatteProjection[] lenses = pack();
        byte[] source = Files.readAllBytes(PACK.resolve("paw.pads"));
        assertEquals(4 + LatteProjection.LOOKS * 8, source.length);
        for (int size = 0; size < source.length; size++) {
            var truncated = new ByteArrayInputStream(source, 0, size);
            assertThrows(IOException.class, () -> LatteProjection.readPads(truncated, lenses));
        }
        byte[] extra = java.util.Arrays.copyOf(source, source.length + 1);
        assertThrows(IOException.class, () -> LatteProjection.readPads(new ByteArrayInputStream(extra), lenses));
        ByteBuffer.wrap(source)
            .putFloat(source.length - 4, Float.NaN);
        assertThrows(IOException.class, () -> LatteProjection.readPads(new ByteArrayInputStream(source), lenses));
        assertFalse(lenses[0].pad(0, 0, null, null));
    }

    @Test
    void tapEffectsUseTheRealPadAndStayThereOnRecoil() throws IOException {
        LatteProjection[] lenses = pack();
        try (var stream = Files.newInputStream(PACK.resolve("paw.pads"))) {
            LatteProjection.readPads(stream, lenses);
        }
        for (int i = 0; i < lenses.length; i++) {
            LatteRig rig = rig(LatteRig.CURSOR_BASE + i);
            LatteMotion motion = new LatteMotion(rig);
            for (int row = LatteGesture.LEFT; row <= LatteGesture.NAP_RIGHT; row++) {
                if (!LatteGesture.paw(row)) continue;
                LatteToy toy = new LatteToy();
                toy.start(1, row, 0, 0);
                motion.cursor(rig, rig.cursor[row], LatteGesture.CONTACT, 0, 0);
                toy.contact(row, LatteGesture.CONTACT, lenses[i], motion);
                float[] left = toy.pad(-1), right = toy.pad(1);
                String name = "Look " + i + " gesture " + row;
                assertNotNull(left, name);
                assertNotNull(right, name);
                float[] planted = LatteGesture.right(row) ? right : left;
                assertTrue(planted[0] >= 9 && planted[0] < 119, name + " x=" + planted[0]);
                assertTrue(planted[1] >= 91 && planted[1] <= 125, name + " y=" + planted[1]);
                if (LatteGesture.flank(row)) {
                    if (row != LatteGesture.FLANK_RIGHT) assertTrue(left[0] <= 42, name + " left=" + left[0]);
                    if (row != LatteGesture.FLANK_LEFT) assertTrue(right[0] >= 80, name + " right=" + right[0]);
                }
                float[] copy = left.clone();
                motion.cursor(rig, rig.cursor[row], .75, 0, 0);
                toy.contact(row, .75, lenses[i], motion);
                assertArrayEquals(copy, toy.pad(-1));
            }
        }
    }

    @Test
    void everyAccessoryFollowsItsOwnVisibleBoneAcrossAllClips() throws IOException {
        LatteProjection[] lenses = pack();
        float[] point = new float[2];
        for (int i = 0; i < lenses.length; i++) {
            LatteRig rig = rig(LatteRig.CURSOR_BASE + i);
            LatteMotion motion = new LatteMotion(rig);
            for (int row = 0; row < rig.cursor.length; row++) {
                for (int j = 0; j <= 14; j++) {
                    motion.cursor(rig, rig.cursor[row], j / 14D, 0, 0);
                    for (int socket = 0; socket < LatteProjection.SOCKETS; socket++) {
                        String where = "look " + i + " row " + row + " sample " + j + " socket " + socket;
                        assertTrue(lenses[i].pin(socket, row, motion, point), where);
                        for (float value : point) assertTrue(value >= -12 && value <= 140, where + " at " + value);
                    }
                }
            }
        }
    }

    @Test
    void everyVisiblePoseStaysInsideTheCursorCanvas() throws IOException {
        LatteProjection[] lenses = pack();
        for (int i = 0; i < lenses.length; i++) {
            int id = LatteRig.CURSOR_BASE + i;
            LatteRig rig = rig(id);
            LatteMotion motion = new LatteMotion(rig);
            for (int row = 0; row < rig.cursor.length; row++) {
                // Include the exact key contact and sample between the authored poses.
                for (int sample = 0; sample <= 56; sample++) {
                    motion.cursor(rig, rig.cursor[row], sample / 56D, 0, 0);
                    float margin = minimumMargin(rig, motion, lenses[i].views[row]);
                    String where = LatteRig.NAMES[id] + " row " + row + " sample " + sample;
                    assertTrue(margin >= 1 && Float.isFinite(margin), where + " margin=" + margin);
                }
            }
        }
    }

    private static float minimumMargin(LatteRig rig, LatteMotion motion, LatteProjection.Lens lens) {
        float margin = Float.POSITIVE_INFINITY;
        float[] xy = new float[2], m = motion.transforms;
        for (int i = 0; i < rig.bones.length; i++) {
            if (!motion.visible[i]) continue;
            int j = 12 * i;
            float[] mesh = rig.bones[i].mesh;
            for (int face = 0; face < mesh.length; face += LatteRig.FACE) {
                for (int v = face + 3; v < face + LatteRig.FACE; v += 5) {
                    lens.project(vertex(m, j, mesh, v), vertex(m, j + 4, mesh, v), vertex(m, j + 8, mesh, v), xy);
                    float far = LatteProjection.SIZE - Math.max(xy[0], xy[1]);
                    margin = Math.min(margin, Math.min(Math.min(xy[0], xy[1]), far));
                }
            }
        }
        return margin;
    }

    @Test
    void runningAndLeapingFitAtEveryHeading() throws IOException {
        LatteProjection[] lenses = pack();
        for (int i = 0; i < lenses.length; i++) {
            int id = LatteRig.CURSOR_BASE + i;
            LatteRig rig = rig(id);
            LatteMotion motion = new LatteMotion(rig);
            for (int row : new int[] { 2, 7, LatteGesture.WALK }) {
                LatteProjection.Lens lens = lenses[i].views[row];
                // Rotating a point about Y sweeps a circle with radius hypot(X,Z).
                // The projections of its horizontal and depth extrema bound the entire turn.
                for (int sample = 0; sample <= 56; sample++) {
                    motion.cursor(rig, rig.cursor[row], sample / 56D, 0, 0);
                    checkOrbit(rig, motion, lens, LatteRig.NAMES[id] + " row " + row + " sample " + sample);
                }
            }
        }
    }

    private static void checkOrbit(LatteRig rig, LatteMotion motion, LatteProjection.Lens lens, String label) {
        float[] m = motion.transforms;
        double margin = Double.POSITIVE_INFINITY;
        for (int i = 0; i < rig.bones.length; i++) {
            if (!motion.visible[i]) continue;
            int j = 12 * i;
            float[] mesh = rig.bones[i].mesh;
            for (int face = 0; face < mesh.length; face += LatteRig.FACE) {
                for (int v = face + 3; v < face + LatteRig.FACE; v += 5) {
                    float x = vertex(m, j, mesh, v), y = vertex(m, j + 4, mesh, v), z = vertex(m, j + 8, mesh, v);
                    margin = Math.min(margin, lens.orbitMargin(x, y, z));
                }
            }
        }
        assertTrue(margin >= 1 && Double.isFinite(margin), label + " margin=" + margin);
    }

    @Test
    void allToyClipsFitTheSameArticulatedLensIncludingTheOutline() throws IOException {
        pack();
        for (int i = LatteRig.TOY_BASE; i < LatteRig.NAMES.length; i++) {
            LatteRig rig = rig(i);
            LatteMotion motion = new LatteMotion(rig);
            boolean film = false;
            for (LatteRig.Bone bone : rig.bones) {
                assertTrue(bone.palette);
                film |= bone.film;
            }
            assertEquals("toy_bubble".equals(LatteRig.NAMES[i]), film);
            for (int row = 0; row < LatteRig.TOY_CLIPS; row++) {
                for (int k = 0; k <= 56; k++) {
                    motion.cursor(rig, rig.cursor[row], k / 56D, 0, 0);
                    float margin = minimumMargin(rig, motion, LatteToy.LENS);
                    String label = LatteRig.NAMES[i] + " row " + row + " frame " + k;
                    assertTrue(Float.isFinite(margin) && margin >= 3, label + " margin=" + margin);
                }
            }
        }
    }

    @Test
    void extendedKeysHaveDedicatedTakesAndWorldPortraitsCanFollowThem() throws IOException {
        pack();
        for (int i = 0; i < LatteRig.TOY_BASE; i++) {
            if (i == LatteRig.TABBY_RIG) continue;
            LatteRig rig = rig(i);
            for (int row = LatteGesture.ENTER; row <= LatteGesture.FLANKS; row++) {
                assertNotNull(rig.cursor[row]);
                for (int other = LatteGesture.LEFT; other < row; other++) {
                    assertNotSame(rig.cursor[other], rig.cursor[row], LatteRig.NAMES[i] + " row " + row);
                }
            }
        }
    }

    @Test
    void bothHandsReachTheSameKeyOnEachShoulderAndInThePortrait() throws IOException {
        LatteProjection[] lenses = pack();
        for (int i = 0; i < LatteRig.TOY_BASE; i++) {
            if (i == LatteRig.TABBY_RIG) continue;
            LatteRig rig = rig(i);
            LatteMotion motion = new LatteMotion(rig);
            for (int row = LatteGesture.KEY; row <= LatteGesture.SHIFT_RIGHT; row++) {
                if (!LatteGesture.keyboard(row) || row > LatteGesture.OTHER && i >= LatteRig.CURSOR_BASE) continue;
                LatteProjection.Lens lens = i < LatteRig.CURSOR_BASE ? LatteProjection.PORTRAIT
                    : lenses[i - LatteRig.CURSOR_BASE].views[row];
                String label = LatteRig.NAMES[i] + " row " + row;
                motion.cursor(rig, rig.cursor[row], 1D / 7, 0, 0);
                float[] raised = bottomOfHands(rig, motion, lens);
                motion.cursor(rig, rig.cursor[row], LatteGesture.CONTACT, 0, 0);
                float[] down = bottomOfHands(rig, motion, lens);
                for (int hand = 0; hand < 2; hand++) {
                    assertTrue(down[hand] >= 96 && down[hand] <= 111, label + " y=" + down[hand]);
                    assertTrue(raised[hand] + 4 < down[hand], label + " lift " + raised[hand] + " to " + down[hand]);
                }
                assertEquals(down[0], down[1], row == LatteGesture.ENTER ? 1F : 3F, label);
            }
        }
    }

    /** Test the projected vertices that survive the key mask, independent of the art's part names. */
    private static float[] bottomOfHands(LatteRig rig, LatteMotion motion, LatteProjection.Lens lens) {
        float[] bottom = new float[2], xy = new float[2];
        float[] m = motion.transforms;
        for (int i = 0; i < rig.bones.length; i++) {
            LatteRig.Bone bone = rig.bones[i];
            if (!motion.visible[i] || bone.modifier != 4) continue;
            // The Return key puts the right palm across the centre line. Identify
            // portrait hands by the shoulder they belong to, even during a lean.
            int arm = i;
            while (rig.bones[arm].parent >= 0) {
                int parent = rig.bones[arm].parent;
                if (rig.bones[parent].modifier != 4 && rig.bones[parent].modifier != 3) break;
                arm = parent;
            }
            boolean portrait = lens == LatteProjection.PORTRAIT;
            float[] mesh = bone.mesh;
            for (int face = 0; face < mesh.length; face += LatteRig.FACE) {
                for (int v = face + 3; v < face + LatteRig.FACE; v += 5) {
                    int j = 12 * i;
                    lens.project(vertex(m, j, mesh, v), vertex(m, j + 4, mesh, v), vertex(m, j + 8, mesh, v), xy);
                    int hand = (portrait ? rig.bones[arm].rest[0] : xy[0] - 64) < 0 ? 0 : 1;
                    if (!portrait && (Math.abs(xy[0] - 64) < 6 || Math.abs(xy[0] - 64) > 42)) continue;
                    bottom[hand] = Math.max(bottom[hand], xy[1]);
                }
            }
        }
        return bottom;
    }

    private static float vertex(float[] m, int i, float[] p, int j) {
        return m[i] * p[j] + m[i + 1] * p[j + 1] + m[i + 2] * p[j + 2] + m[i + 3];
    }

    private static LatteProjection[] pack() throws IOException {
        assumeTrue(Files.isDirectory(PACK), "Optional private runtime pack");
        try (var in = Files.newInputStream(PACK.resolve("paw.cam"))) {
            return LatteProjection.read(in);
        }
    }

    private static LatteRig rig(int i) throws IOException {
        try (var in = Files.newInputStream(PACK.resolve(LatteRig.NAMES[i] + ".ltv"))) {
            return LatteRig.read(i, in);
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

class BattlefieldPropertyTest {

    @Property(tries = 90)
    void exactlyFortyNineNewChunksInAnyOrderSurviveSaveAndReload(@ForAll long seed,
        @ForAll @IntRange(min = -1500, max = 1500) int rx, @ForAll @IntRange(min = -1500, max = 1500) int rz) {
        long k = BattlefieldMap.candidate(seed, rx, rz);
        int x = (int) (k >> 32), z = (int) k;
        List<Long> pieces = new ArrayList<>();
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) {
            long b = BattlefieldMap.bit(k, (x >> 4) + u, (z >> 4) + v);
            if (Math.abs(u) > 3 || Math.abs(v) > 3) assertEquals(0, b);
            else pieces.add(b);
        }
        assertEquals(49, pieces.size());
        Collections.shuffle(pieces, new Random(seed));
        BattlefieldMap a = new BattlefieldMap();
        int n = 0;
        for (long b : pieces) {
            assertEquals(1, Long.bitCount(b));
            long progress = a.record(k, b);
            assertEquals(++n, Long.bitCount(progress));
            assertEquals(n == 49, progress == BattlefieldMap.COMPLETE);
            assertEquals(progress, a.record(k, b));
            if (n == 23 || n == 48) a = reload(a);
        }
        assertEquals(BattlefieldMap.COMPLETE, reload(a).record(k, pieces.get(0)));
        assertEquals(0, reload(a).recordedHeight(x, z));
        int result = seed % 2 == 0 ? 82 : -1;
        a.remember(x, z, result);
        assertEquals(result, reload(a).recordedHeight(x, z));
        assertEquals(0, reload(a).record(k, pieces.get(0)));
    }

    @Test
    void southApproachStaysInBoundsAndStopsOnGround() {
        assertEquals(3, (8 + BattlefieldPlan.SOUTH + 1) >> 4);
        int marker = 79;
        for (int drop = -4; drop <= BattlefieldPlan.RUN + 2; drop++) {
            int flat = marker + BattlefieldPlan.MIN - drop;
            int reaches = 0;
            for (int row = 0; row <= BattlefieldPlan.RUN; row++) {
                int step = BattlefieldPlan.stairLevel(marker, row, flat + 1);
                if (step == 0) break;
                assertEquals(marker + BattlefieldPlan.MIN - row, step);
                assertTrue(step > flat);
                reaches++;
            }
            assertEquals(drop > 0 && drop <= BattlefieldPlan.RUN ? drop : 0, reaches);
        }
    }

    @Test
    void entranceNeedsTwoNeighbouringRoutesEvenWhenNoStairsAreRequired() {
        int[] lengths = new int[BattlefieldPlan.SOUTH_LANES];
        for (int mask = 0; mask < 1 << lengths.length; mask++) {
            for (int lane = 0; lane < lengths.length; lane++) {
                lengths[lane] = (mask & (1 << lane)) == 0 ? -1 : lane % (BattlefieldPlan.RUN + 1);
            }
            assertEquals((mask & (mask >> 1)) != 0, BattlefieldPlan.connectedApproach(lengths));
        }
    }

    @Test
    void approachMustReachClearGroundBeforeBuilding() {
        int[] air = new int[BattlefieldPlan.RUN + 1];
        for (int drop = -3; drop <= 10; drop++) {
            java.util.Arrays.fill(air, 80 + BattlefieldPlan.MIN - drop);
            int steps = drop < -1 || drop > BattlefieldPlan.RUN ? -1 : Math.max(0, drop);
            assertEquals(steps, BattlefieldPlan.approachLength(79, air));
            for (int row = 0; row <= steps; row++) {
                int old = air[row];
                air[row] = 0;
                assertEquals(-1, BattlefieldPlan.approachLength(79, air));
                air[row] = old;
            }
        }
    }

    @Property(tries = 64)
    void editingAnUnfinishedSitePermanentlyRetiresIt(@ForAll long seed,
        @ForAll @IntRange(min = 0, max = 49) int count) {
        long k = BattlefieldMap.candidate(seed, -2, 1);
        int x = (int) (k >> 32), z = (int) k;
        BattlefieldMap map = new BattlefieldMap();
        for (int i = 0; i < count; i++) map.record(k, 1L << i);
        map.protect(k, x + 7, z + 48);
        assertEquals(0, map.recordedHeight(x, z));
        map.protect(k, x - 6, z + (count % 2 == 0 ? 55 : -47));
        map = reload(map);
        assertEquals(-1, map.recordedHeight(x, z));
        for (int i = 0; i < 49; i++) assertEquals(0, map.record(k, 1L << i));
        map.remember(x, z, 79);
        map.protect(k, x, z);
        assertEquals(79, map.recordedHeight(x, z));
    }

    private static BattlefieldMap reload(BattlefieldMap sample) {
        NBTTagCompound saved = new NBTTagCompound();
        sample.writeToNBT(saved);
        BattlefieldMap copy = new BattlefieldMap();
        copy.readFromNBT(saved);
        return copy;
    }

    /** Standalone BGC1 example. Only the required flat court and activation marker, never installed in a world. */
    private static byte[] minimalCourt() throws IOException {
        ByteArrayOutputStream cells = new ByteArrayOutputStream();
        int radius = BattlefieldPlan.COURT;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (x * x + z * z > radius * radius) continue;
            cells.write(x);
            cells.write(BattlefieldPlan.FLOOR);
            cells.write(z);
            cells.write(x == 0 && z == 0 ? 1 : 0);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeBytes("BGC1");
        out.writeByte(2);
        out.writeUTF("minecraft:stone");
        out.writeByte(0);
        out.writeUTF("gtit:latte_bogu");
        out.writeByte(BattlefieldMarker.PAW_FLUSH);
        out.writeInt(cells.size() / 4);
        cells.writeTo(out);
        out.writeInt(0);
        byte[] result = bytes.toByteArray();
        repairChecksum(result);
        return result;
    }

    @Property(tries = 48)
    void everyCellOfTheMinimalCourtIsRequired(@ForAll int seed) throws IOException {
        byte[] bytes = minimalCourt();
        BattlefieldPlan plan = new BattlefieldPlan(new ByteArrayInputStream(bytes));
        assertEquals(BattlefieldPlan.FLOOR, plan.bottom[BattlefieldPlan.column(0, 0)]);
        int first = bytes.length - 4 - plan.cells.length;
        int index = Math.floorMod(seed, plan.cells.length / 4);
        bytes[first + index * 4 + 1]--;
        repairChecksum(bytes);
        assertThrows(IOException.class, () -> new BattlefieldPlan(new ByteArrayInputStream(bytes)));
    }

    private static byte[] resource() throws IOException {
        Path file = Paths.get("plan/latte/runtime" + BattlefieldPlan.RESOURCE);
        assumeTrue(Files.exists(file), "Optional private ToolGT building export");
        return Files.readAllBytes(file);
    }

    @Test
    void rejectBadDataBeforeTouchingTheWorld() throws IOException {
        assertThrows(IOException.class, () -> new BattlefieldPlan(new ByteArrayInputStream(new byte[15])));
        byte[] bytes = minimalCourt();
        bytes[bytes.length - 1] ^= 1;
        assertThrows(IOException.class, () -> new BattlefieldPlan(new ByteArrayInputStream(bytes)));
        // Even a correct checksum cannot authorize a substituted block name.
        bytes[7] = 'z';
        repairChecksum(bytes);
        assertThrows(IOException.class, () -> new BattlefieldPlan(new ByteArrayInputStream(bytes)));
    }

    private static void repairChecksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, bytes.length - 4);
        java.nio.ByteBuffer.wrap(bytes)
            .putInt(bytes.length - 4, (int) crc.getValue());
    }

    @Test
    void aValidChecksumDoesNotPermitAColumnAboveThePaw() throws IOException {
        byte[] original = minimalCourt();
        BattlefieldPlan plan = new BattlefieldPlan(new ByteArrayInputStream(original));
        int first = original.length - 4 - plan.cells.length;
        for (int height : new int[] { -1, 0, 3, 21, BattlefieldPlan.MAX }) {
            byte[] changed = original.clone();
            changed[first] = 0;
            changed[first + 1] = (byte) height;
            changed[first + 2] = 0;
            repairChecksum(changed);
            assertThrows(IOException.class, () -> new BattlefieldPlan(new ByteArrayInputStream(changed)));
        }
    }

    private static final int WIDTH = 99, LAYER = WIDTH * WIDTH;

    private static int cell(int x, int y, int z) {
        return (y + 8) * LAYER + (z + 49) * WIDTH + x + 49;
    }

    // Heights at the shared edge in half-block units. Stair metadata 0..3 rises E, W, S, N respectively.
    private static int edge(int material, int direction) {
        if (material == -1) return 1;
        return material == 1 + (direction ^ 1) ? 1 : 2;
    }

    @Test
    void walkFromEveryEntranceToThePawAndAllFiveShelfFloors() throws IOException {
        BattlefieldPlan plan = new BattlefieldPlan(new ByteArrayInputStream(resource()));
        BitSet occupied = new BitSet(), reached = new BitSet();
        byte[] a = plan.cells;
        byte[] surface = new byte[cell(48, BattlefieldPlan.MAX + 4, 48) + 1];
        for (int i = 0; i < a.length; i += 4) {
            int position = cell(a[i], a[i + 1] - BattlefieldPlan.FLOOR, a[i + 2]);
            occupied.set(position);
            String name = plan.names[a[i + 3]];
            if (name.endsWith("_stairs")) surface[position] = (byte) (1 + plan.meta[a[i + 3]]);
            if ("minecraft:stone_slab".equals(name)) surface[position] = -1;
        }
        assertTrue(occupied.cardinality() > 25000);
        int start = cell(0, -3, 47);
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        todo.add(start);
        reached.set(start);
        // Two blocks of headroom for standing. Stepping up also requires clearance above the departing tile.
        int[] steps = { 1, -1, WIDTH, -WIDTH };
        while (!todo.isEmpty()) {
            int from = todo.remove();
            for (int dir = 0; dir < steps.length; dir++) for (int dy = -1; dy <= 1; dy++) {
                int to = from + steps[dir] + dy * LAYER;
                if (reached.get(to) || !occupied.get(to) || occupied.get(to + LAYER) || occupied.get(to + 2 * LAYER))
                    continue;
                if (dy != 0 && occupied.get(Math.min(from, to) + 3 * LAYER)) continue;
                if (Math.abs(2 * dy + edge(surface[to], dir ^ 1) - edge(surface[from], dir)) > 1) continue;
                todo.add(to);
                reached.set(to);
            }
        }
        for (int p : new int[] { cell(0, 0, 0), cell(-47, -3, 0), cell(47, -3, 0), cell(5, -3, -47), cell(-5, -3, -47),
            cell(34, 0, -20) }) assertTrue(reached.get(p), "Blocked entrance " + p);
        for (int x = -38; x <= 38; x++) for (int z = -2; z <= 2; z++) assertTrue(reached.get(cell(x, 0, z)));
        for (int x = -6; x <= 6; x++) for (int z = 0; z <= 39; z++) assertTrue(reached.get(cell(x, 0, z)));
        // The four spawn candidates use a 2.85 by 2.95 block body, centred on block z = -8.
        for (int center : new int[] { -4, 4, -9, 9 }) {
            for (int x = center - 1; x <= center + 1; x++) for (int z = -9; z <= -7; z++) {
                assertTrue(reached.get(cell(x, 0, z)));
                for (int y = 1; y <= 3; y++) assertFalse(occupied.get(cell(x, y, z)));
            }
        }
        for (int h : new int[] { 13, 23, 35, 46, 55 }) {
            int n = 0;
            for (int x = -28; x <= 28; x++) for (int z = -35; z <= -29; z++) if (reached.get(cell(x, h, z))) n++;
            assertTrue(n >= 100, "Unreachable shelf at " + h);
        }
        for (int i = 0; i < a.length; i += 4) if (plan.names[a[i + 3]].endsWith("_stairs")) {
            assertTrue(
                reached.get(cell(a[i], a[i + 1] - BattlefieldPlan.FLOOR, a[i + 2])),
                "Unreachable stair at " + i);
        }
    }
}

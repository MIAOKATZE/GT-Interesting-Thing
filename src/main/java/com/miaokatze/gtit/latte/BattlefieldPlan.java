// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.BitSet;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;

/** Native ToolGT block states. The original survey datum stays two blocks above the inlaid paw. */
final class BattlefieldPlan {

    static final int RADIUS = 47, SIZE = 2 * RADIUS + 1, MIN = -5, MAX = 63;
    static final int COLUMNS = SIZE * SIZE;
    static final int FLOOR = -2;
    static final int COURT = 22;
    // The anchor is at local chunk offset 8. Reserve the last block of the seven chunks as a natural landing.
    static final int RUN = 7;
    static final int SOUTH_LANES = 13;
    static final int SOUTH = RADIUS + RUN;

    static int stairLevel(int anchor, int row, int firstAir) {
        int level = anchor + MIN - row;
        if (row < 0 || row >= RUN || firstAir < 2 || level < firstAir || level - firstAir >= RUN) return 0;
        return level;
    }

    /** Each entry is the first clear air block on safe soil, or zero for an obstruction. */
    static int approachLength(int anchor, int[] air) {
        int previous = anchor + MIN;
        for (int row = 0; row <= RUN; row++) {
            if (air[row] < 2) break;
            int top = stairLevel(anchor, row, air[row]);
            if (top == 0) return Math.abs(previous - (air[row] - 1)) <= 1 ? row : -1;
            previous = top;
        }
        return -1;
    }

    /** Two adjacent, unobstructed routes. A level landing requires zero stairs and still counts. */
    static boolean connectedApproach(int[] lengths) {
        for (int i = 1; i < lengths.length; i++) {
            if (lengths[i - 1] >= 0 && lengths[i] >= 0) return true;
        }
        return false;
    }

    static final String RESOURCE = "/assets/gtit/latte/bogu.gtb";

    final String[] names;
    final int[] meta;
    final byte[] cells;
    final byte[] bottom = new byte[COLUMNS];

    private static void check(boolean ok) throws IOException {
        if (!ok) throw new IOException("Invalid ToolGT battlefield data");
    }

    static int column(int x, int z) {
        return (z + RADIUS) * SIZE + x + RADIUS;
    }

    BattlefieldPlan(InputStream input) throws IOException {
        CRC32 crc = new CRC32();
        DataInputStream in = new DataInputStream(new CheckedInputStream(input, crc));
        check(in.readInt() == 0x42474331);
        int n = in.readUnsignedByte();
        check(n > 0 && n <= 96);
        names = new String[n];
        meta = new int[n];
        for (int i = 0; i < n; i++) {
            names[i] = in.readUTF();
            meta[i] = in.readUnsignedByte();
            check(approved(names[i], meta[i]));
        }
        int count = in.readInt();
        check(count >= 1 && count <= 30000);
        cells = new byte[count * 4];
        in.readFully(cells);
        int expected = (int) crc.getValue();
        check(in.readInt() == expected && in.read() == -1);
        java.util.Arrays.fill(bottom, Byte.MAX_VALUE);
        int anchors = 0;
        BitSet occupied = new BitSet(COLUMNS * (MAX - MIN + 1));
        for (int i = 0; i < cells.length; i += 4) {
            int x = cells[i], y = cells[i + 1], z = cells[i + 2], index = cells[i + 3];
            check(Math.abs(x) <= RADIUS && Math.abs(z) <= RADIUS && y >= MIN && y <= MAX && index >= 0 && index < n);
            int col = column(x, z), key = (y - MIN) * COLUMNS + col;
            check(!occupied.get(key));
            occupied.set(key);
            bottom[col] = (byte) Math.min(y, bottom[col]);
            if (x * x + z * z <= COURT * COURT) {
                check(y <= FLOOR);
                if (y == FLOOR) {
                    check(!names[index].endsWith("_stairs") && !"minecraft:stone_slab".equals(names[index]));
                }
            }
            if ("gtit:latte_bogu".equals(names[index]) && meta[index] == BattlefieldMarker.PAW_FLUSH) {
                check(x == 0 && y == FLOOR && z == 0);
                anchors++;
            }
        }
        check(anchors == 1 && bottom[column(0, 0)] == FLOOR);
        for (int x = -COURT; x <= COURT; x++) for (int z = -COURT; z <= COURT; z++) {
            if (x * x + z * z <= COURT * COURT) check(occupied.get((FLOOR - MIN) * COLUMNS + column(x, z)));
        }
    }

    /** A malformed or substituted resource may never spawn containers, machinery, fluids or arbitrary mod blocks. */
    private static boolean approved(String name, int meta) {
        return switch (name) {
            case "gtit:latte_bogu" -> meta == BattlefieldMarker.LANTERN || meta == BattlefieldMarker.PAW_FLUSH;
            case "minecraft:stone", "minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:double_stone_slab", "minecraft:stone_slab" -> meta
                == 0;
            case "minecraft:stonebrick", "minecraft:dark_oak_stairs", "minecraft:stone_brick_stairs" -> meta <= 3;
            case "minecraft:log", "minecraft:log2" -> meta == 1;
            case "minecraft:sandstone" -> meta == 1 || meta == 2;
            case "minecraft:planks" -> meta <= 5;
            case "minecraft:stained_hardened_clay" -> meta <= 15;
            default -> false;
        };
    }
}

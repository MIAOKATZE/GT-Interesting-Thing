// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.BattlefieldPlan.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBush;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockLog;
import net.minecraft.block.BlockOre;
import net.minecraft.block.BlockSapling;
import net.minecraft.block.BlockStem;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.BlockSnapshot;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.BlockRegistrar;

/** One server-thread transaction after the entire footprint has populated. No chunk requests during surveying. */
final class BattlefieldBuilder {

    private static final BattlefieldPlan PLAN = load();
    private final World world;
    private final int x;
    private final int z;
    private final Block[] palette;
    private final int[] terrain = new int[COLUMNS];
    private final int[] surface = new int[COLUMNS];

    private static BattlefieldPlan load() {
        try (InputStream input = BattlefieldBuilder.class.getResourceAsStream(RESOURCE)) {
            if (input != null) return new BattlefieldPlan(input);
            GTInterestingThing.LOG.warn("Latte battlefield pack not installed. Battlefield generation is disabled.");
        } catch (IOException e) {
            GTInterestingThing.LOG.error("Cannot read the Latte battlefield", e);
        }
        return null;
    }

    static boolean available() {
        return PLAN != null;
    }

    BattlefieldBuilder(World w, int centerX, int centerZ) {
        world = w;
        x = centerX;
        z = centerZ;
        palette = new Block[PLAN.names.length];
    }

    private int reject(String reason) {
        GTInterestingThing.LOG.debug("Skipping battlefield at {}, {} ({})", x, z, reason);
        return -1;
    }

    private boolean resolve() {
        for (int i = 0; i < palette.length; i++) {
            String name = PLAN.names[i];
            Block b = "gtit:latte_bogu".equals(name) ? BlockRegistrar.battlefield : Block.getBlockFromName(name);
            if (b == null || b == Blocks.air || b.hasTileEntity(PLAN.meta[i])) {
                GTInterestingThing.LOG.warn("Unresolved battlefield material {}#{}", name, PLAN.meta[i]);
                return false;
            }
            palette[i] = b;
        }
        return true;
    }

    private static boolean soil(Block b) {
        return b == Blocks.grass || b == Blocks.dirt
            || b == Blocks.sand
            || b == Blocks.sandstone
            || b == Blocks.gravel
            || b == Blocks.stone
            || b == Blocks.clay
            || b == Blocks.mycelium
            || b == Blocks.hardened_clay
            || b == Blocks.stained_hardened_clay
            || b == Blocks.snow
            || naturalSoil(Block.blockRegistry.getNameForObject(b));
    }

    private static boolean naturalSoil(String name) {
        if (name == null) return false;
        return switch (name) {
            case "BiomesOPlenty:mud", "BiomesOPlenty:driedDirt", "BiomesOPlenty:hardDirt", "BiomesOPlenty:hardSand", "BiomesOPlenty:newBopDirt", "BiomesOPlenty:bopGrass", "BiomesOPlenty:newBopGrass", "BiomesOPlenty:originGrass", "etfuturum:coarse_dirt" -> true;
            default -> false;
        };
    }

    /** RWG places boulders and GTNH adds gravel ore. They can support a deck but must never be cut or replaced. */
    private static boolean protectedGround(Block b) {
        if (b == Blocks.cobblestone || b == Blocks.mossy_cobblestone || b instanceof BlockOre) return true;
        String name = Block.blockRegistry.getNameForObject(b);
        if (name == null) return false;
        return switch (name) {
            case "gregtech:gt.blockgranites", "gregtech:gt.blockstones", "gregtech:gt.blockores", "gregtech:gt.blockores2", "gregtech:gt.blockores3", "gregtech:gt.blockores4", "gregtech:gt.blockores5", "gregtech:gt.blockores6", "gregtech:gt.blockores7", "dreamcraft:ZincGravelOre", "etfuturum:deepslate", "ProjRed|Exploration:projectred.exploration.lily" -> true;
            default -> false;
        };
    }

    private boolean cover(Block b, int px, int py, int pz) {
        Material m = b.getMaterial();
        // Includes the transparent wild gardens and Biomes O' Plenty ground cover missed by the height map.
        // Tile entities and cultivated soil are rejected separately.
        if (b instanceof BlockBush)
            return !(b instanceof BlockCrops || b instanceof BlockSapling || b instanceof BlockStem);
        return b instanceof BlockLog || b == Blocks.snow_layer
            || b == Blocks.pumpkin
            || b == Blocks.melon_block
            || b instanceof BlockVine
            || "com.pam.harvestcraft.BlockPamFruit".equals(
                b.getClass()
                    .getName())
            || b == Blocks.reeds
            || b == Blocks.water
            || b == Blocks.flowing_water
            || b == Blocks.cocoa
            || m == Material.cactus
            || b == Blocks.waterlily
            || m == Material.leaves
            || b.isWood(world, px, py, pz);
    }

    /** First pass measures actual ground, including transparent obstructions above the height map. */
    private int survey() {
        int[] levels = new int[COLUMNS];
        int n = 0, wet = 0, highWater = 0, required = 0;
        for (int i = 0; i < COLUMNS; i++) {
            if (PLAN.bottom[i] == Byte.MAX_VALUE) continue;
            int px = x + i % SIZE - RADIUS, pz = z + i / SIZE - RADIUS;
            Chunk c = world.getChunkFromBlockCoords(px, pz);
            if (!c.isTerrainPopulated) return reject("unpopulated chunk " + c.xPosition + "," + c.zPosition);
            int u = px & 15, v = pz & 15;
            boolean water = false;
            for (int y = c.getTopFilledSegment() + 15; y > 0; y--) {
                Block b = c.getBlock(u, y, v);
                if (b == Blocks.air) continue;
                if (surface[i] == 0) surface[i] = y;
                boolean natural = soil(b);
                boolean keep = !natural && protectedGround(b);
                if (!keep && b.hasTileEntity(c.getBlockMetadata(u, y, v)))
                    return reject("tile entity " + Block.blockRegistry.getNameForObject(b));
                if (natural || keep) {
                    if (keep) required = Math.max(required, y + 1 - Math.min(FLOOR, PLAN.bottom[i]));
                    terrain[i] = y;
                    levels[n++] = y;
                    if (water) wet++;
                    break;
                }
                if (!cover(b, px, y, pz)) return reject(
                    "obstruction " + Block.blockRegistry.getNameForObject(b) + " at " + px + "," + y + "," + pz);
                if (b.getMaterial() == Material.water) {
                    water = true;
                    highWater = Math.max(highWater, y);
                }
            }
            if (terrain[i] == 0) return reject("no ground");
        }
        if (n == 0 || wet > n / 4) return reject("water");
        Arrays.sort(levels, 0, n);
        int base = levels[n / 2];
        // A few blocks of plinth can bridge exposed resources. Never level ore, a machine or a structure.
        int y = Math.max(base - MIN, required);
        if (base < 2 || y + MAX >= world.getActualHeight()
            || y > base - MIN + 3
            || base - levels[0] > 10
            || levels[n - 1] - base > 10
            || highWater > base + 2)
            return reject(
                "relief " + levels[0]
                    + ".."
                    + levels[n - 1]
                    + " water "
                    + highWater
                    + " ceiling "
                    + world.getActualHeight());
        // Work downwards so a buried boulder can raise the plinth before a cut reaches it.
        // Increasing the anchor can only shrink the cut in columns already checked.
        for (int i = 0; i < COLUMNS; i++) {
            if (terrain[i] == 0) continue;
            int px = x + i % SIZE - RADIUS, pz = z + i / SIZE - RADIUS;
            int offset = Math.min(FLOOR, PLAN.bottom[i]);
            for (int level = terrain[i]; level >= y + offset; level--) {
                Block b = world.getBlock(px, level, pz);
                if (protectedGround(b)) {
                    y = Math.max(y, level + 1 - offset);
                    if (y > base - MIN + 3 || y + MAX >= world.getActualHeight()) return reject("buried outcrop");
                    break;
                }
                if (b != Blocks.air && !soil(b) || b.hasTileEntity(world.getBlockMetadata(px, level, pz)))
                    return reject("buried " + Block.blockRegistry.getNameForObject(b));
            }
        }
        for (Object o : world.playerEntities) {
            if (o instanceof EntityPlayer p && Math.abs(p.posX - x - .5) < RADIUS + 1
                && p.posZ >= z - RADIUS - .5
                && p.posZ <= z + SOUTH + 1.5
                && p.posY >= base - 11
                && p.posY < y + MAX + 2) return reject("player inside footprint");
        }
        return y;
    }

    private boolean write(int px, int py, int pz, Block b, int meta) {
        if (world.getBlock(px, py, pz) == b && world.getBlockMetadata(px, py, pz) == meta) return true;
        if (world.setBlock(px, py, pz, b, meta, 2)) return true;
        GTInterestingThing.LOG
            .warn("Failed to place {} at {}, {}, {}", Block.blockRegistry.getNameForObject(b), px, py, pz);
        return false;
    }

    /** Continue the south stairs over a falling grade. Only fill empty space on verified natural ground. */
    private boolean approach(int anchor) {
        int[][] lanes = new int[SOUTH_LANES][RUN + 1];
        int[] lengths = new int[SOUTH_LANES];
        for (int i = 0; i < SOUTH_LANES; i++) {
            int[] clear = lanes[i];
            int px = x + i - SOUTH_LANES / 2;
            for (int row = 0; row <= RUN; row++) {
                int pz = z + RADIUS + 1 + row;
                int air = world.getHeightValue(px, pz);
                if (air < 2) break;
                Block support = world.getBlock(px, air - 1, pz);
                if (!soil(support) || support.hasTileEntity(world.getBlockMetadata(px, air - 1, pz))) break;
                int top = stairLevel(anchor, row, air);
                int ceiling = top == 0 ? air + 1 : top + 2;
                int py = air;
                while (py <= ceiling && world.getBlock(px, py, pz) == Blocks.air) py++;
                if (py <= ceiling) break;
                clear[row] = air;
                if (top == 0) break;
            }
            lengths[i] = approachLength(anchor, clear);
        }
        if (!connectedApproach(lengths)) {
            reject("blocked south approach");
            return false;
        }
        for (int i = 0; i < SOUTH_LANES; i++) {
            int[] clear = lanes[i];
            int px = x + i - SOUTH_LANES / 2;
            for (int row = 0; row < lengths[i]; row++) {
                int pz = z + RADIUS + 1 + row;
                int top = stairLevel(anchor, row, clear[row]);
                for (int py = clear[row]; py < top; py++) if (!write(px, py, pz, Blocks.stonebrick, 0)) return false;
                if (!write(px, top, pz, Blocks.stone_brick_stairs, 3)) return false;
            }
        }
        return true;
    }

    private boolean construct(int y) {
        if (!approach(y)) return false;
        // Only fill the base under occupied floor columns. Eaves and balconies stay hollow.
        for (int i = 0; i < COLUMNS; i++) {
            if (terrain[i] == 0) continue;
            int px = x + i % SIZE - RADIUS, pz = z + i / SIZE - RADIUS;
            int first = y + Math.min(FLOOR, PLAN.bottom[i]);
            for (int h = surface[i]; h > first; h--) if (!write(px, h, pz, Blocks.air, 0)) return false;
            if (PLAN.bottom[i] <= FLOOR) {
                for (int h = terrain[i] + 1; h < first; h++) if (!write(px, h, pz, Blocks.cobblestone, 0)) return false;
            }
        }
        // Place roofs before the enclosed decks to avoid repeated sky updates along each column.
        byte[] a = PLAN.cells;
        for (int i = a.length - 4; i >= 0; i -= 4) {
            int id = a[i + 3];
            if (!write(x + a[i], y + a[i + 1], z + a[i + 2], palette[id], PLAN.meta[id])) return false;
        }
        return true;
    }

    int build() {
        if (world.isRemote || world.provider.dimensionId != 0
            || !resolve()
            || world.captureBlockSnapshots
            || world.restoringBlockSnapshots
            || !world.capturedBlockSnapshots.isEmpty()
            || !BattlefieldMap.loadedArea(world, x, z))
            return reject(
                "unavailable or busy world, capturing=" + world.captureBlockSnapshots
                    + " restoring="
                    + world.restoringBlockSnapshots
                    + " pending="
                    + world.capturedBlockSnapshots.size());
        int y = survey();
        if (y < 0) return -1;
        boolean success = false;
        List<BlockSnapshot> undo = world.capturedBlockSnapshots;
        world.captureBlockSnapshots = true;
        try {
            success = construct(y);
        } finally {
            world.captureBlockSnapshots = false;
            try {
                if (success) {
                    for (BlockSnapshot b : undo) {
                        world.markAndNotifyBlock(
                            b.x,
                            b.y,
                            b.z,
                            world.getChunkFromBlockCoords(b.x, b.z),
                            b.getReplacedBlock(),
                            b.getCurrentBlock(),
                            2);
                    }
                } else {
                    world.restoringBlockSnapshots = true;
                    for (int i = undo.size() - 1; i >= 0; i--) {
                        BlockSnapshot b = undo.get(i);
                        // All replaced cells are known non-TE. Use absolute coordinates even in negative chunks.
                        world.setBlock(b.x, b.y, b.z, b.getReplacedBlock(), b.meta, 2);
                    }
                }
            } finally {
                world.restoringBlockSnapshots = false;
                undo.clear();
            }
        }
        return success ? y : -1;
    }
}

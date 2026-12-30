// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.util.ServerTaskScheduler;

import cpw.mods.fml.common.IWorldGenerator;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** One randomly offset candidate per region. Looking up a clue must never load or populate distant chunks. */
public final class BattlefieldMap extends WorldSavedData implements IWorldGenerator {

    static final int REGION = 40;
    private static final String NAME = "gtit_bogu";
    // -1 means generation ruled the site out. Unknown sites remain unvisited leads.
    private final Map<Long, Integer> heights = new HashMap<>();

    public BattlefieldMap(String name) {
        super(name);
    }

    BattlefieldMap() {
        this(NAME);
    }

    static BattlefieldMap get(World world) {
        BattlefieldMap data = (BattlefieldMap) world.loadItemData(BattlefieldMap.class, NAME);
        if (data == null) {
            data = new BattlefieldMap();
            world.setItemData(NAME, data);
        }
        return data;
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    static long candidate(long seed, int regionX, int regionZ) {
        Random random = new Random(seed ^ 341873128712L * regionX ^ 132897987541L * regionZ ^ 0x4C41545445L);
        int cx = regionX * REGION + 4 + random.nextInt(REGION - 8);
        int cz = regionZ * REGION + 4 + random.nextInt(REGION - 8);
        return key(cx * 16 + 8, cz * 16 + 8);
    }

    static final int SPAN = 7;
    static final long COMPLETE = (1L << (SPAN * SPAN)) - 1;
    private final Map<Long, Long> fresh = new HashMap<>();
    private final java.util.Set<Long> scheduled = new java.util.HashSet<>();

    /** The center is always four chunks inside its region, so no other region can own this chunk. */
    static long bit(long site, int cx, int cz) {
        int dx = cx - ((int) (site >> 32) >> 4) + 3, dz = cz - ((int) site >> 4) + 3;
        if (dx < 0 || dz < 0 || dx >= SPAN || dz >= SPAN) return 0;
        return 1L << (dx + SPAN * dz);
    }

    static long site(World w, int cx, int cz) {
        return candidate(w.getSeed(), Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION));
    }

    @Override
    public void generate(Random random, int cx, int cz, World w, IChunkProvider generator, IChunkProvider provider) {
        if (w.isRemote || w.provider.dimensionId != 0) return;
        long k = site(w, cx, cz);
        long b = bit(k, cx, cz);
        if (b == 0 || !BattlefieldBuilder.available()) return;
        BattlefieldMap data = get(w);
        if (data.record(k, b) == COMPLETE) data.queue(w, k);
    }

    long record(long k, long b) {
        if (heights.containsKey(k) || b == 0) return 0;
        long old = fresh.getOrDefault(k, 0L);
        long mask = old | b;
        if (old != mask) {
            fresh.put(k, mask);
            markDirty();
        }
        return mask;
    }

    /** Once modified by a player, even a log or dirt column must not be mistaken for natural terrain. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void placed(BlockEvent.PlaceEvent event) {
        if (event.world.isRemote || event.world.provider.dimensionId != 0) return;
        if (event instanceof BlockEvent.MultiPlaceEvent multi) {
            for (BlockSnapshot block : multi.getReplacedBlockSnapshots()) protect(event.world, block.x, block.z);
        } else protect(event.world, event.x, event.z);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void broken(BlockEvent.BreakEvent event) {
        if (!event.world.isRemote && event.world.provider.dimensionId == 0) protect(event.world, event.x, event.z);
    }

    private static void protect(World world, int px, int pz) {
        long k = site(world, px >> 4, pz >> 4);
        if (bit(k, px >> 4, pz >> 4) != 0 && BattlefieldBuilder.available()) get(world).protect(k, px, pz);
    }

    void protect(long k, int px, int pz) {
        int x = (int) (k >> 32), z = (int) k;
        if (heights.containsKey(k)) return;
        int dx = Math.abs(px - x), dz = pz - z;
        if (dx <= BattlefieldPlan.RADIUS && Math.abs(dz) <= BattlefieldPlan.RADIUS
            || dx <= 6 && dz > BattlefieldPlan.RADIUS && dz <= BattlefieldPlan.SOUTH + 1) remember(x, z, -1);
    }

    /** A chunk may have unloaded between the first and last population events. Retry only on a load transition. */
    @SubscribeEvent
    public void loaded(ChunkEvent.Load e) {
        World w = e.world;
        if (w.isRemote || w.provider.dimensionId != 0 || !e.getChunk().isTerrainPopulated) return;
        int cx = e.getChunk().xPosition, cz = e.getChunk().zPosition;
        long k = site(w, cx, cz);
        if (bit(k, cx, cz) == 0 || !BattlefieldBuilder.available()) return;
        BattlefieldMap data = get(w);
        if (data.fresh.getOrDefault(k, 0L) == COMPLETE) data.queue(w, k);
    }

    private void queue(World w, long k) {
        if (!scheduled.add(k)) return;
        ServerTaskScheduler.scheduleServerTask(() -> {
            scheduled.remove(k);
            if (DimensionManager.getWorld(0) != w || fresh.getOrDefault(k, 0L) != COMPLETE) return;
            int x = (int) (k >> 32), z = (int) k;
            if (loadedArea(w, x, z)) raise(w, x, z);
        });
    }

    static boolean loadedArea(World w, int x, int z) {
        return w.checkChunksExist(
            x - BattlefieldPlan.RADIUS,
            0,
            z - BattlefieldPlan.RADIUS,
            x + BattlefieldPlan.RADIUS,
            255,
            z + BattlefieldPlan.SOUTH);
    }

    void raise(World w, int x, int z) {
        if (!BattlefieldBuilder.available() || !loadedArea(w, x, z) || heights.containsKey(key(x, z))) return;
        int y = -1;
        try {
            y = new BattlefieldBuilder(w, x, z).build();
        } catch (RuntimeException error) {
            GTInterestingThing.LOG.error("Unable to construct the ancient battlefield at {}, {}", x, z, error);
        }
        remember(x, z, y);
    }

    /** Keep the activation height stable for saved encounters. Never rewrite an existing player's court. */
    static boolean isMarker(World w, int x, int y, int z) {
        if (y <= 0 || y >= w.getActualHeight()) return false;
        if (w.getBlock(x, y, z) == BlockRegistrar.battlefield && w.getBlockMetadata(x, y, z) == BattlefieldMarker.PAW)
            return true;
        int floor = y + BattlefieldPlan.FLOOR;
        return floor > 0 && w.getBlock(x, floor, z) == BlockRegistrar.battlefield
            && w.getBlockMetadata(x, floor, z) == BattlefieldMarker.PAW_FLUSH;
    }

    void remember(int x, int z, int y) {
        long k = key(x, z);
        fresh.remove(k);
        Integer previous = heights.put(k, y);
        if (previous == null || previous != y) markDirty();
    }

    /** 0 until the scheduled survey completes, -1 when rejected, otherwise the saved activation height. */
    int recordedHeight(int x, int z) {
        return heights.getOrDefault(key(x, z), 0);
    }

    /** Do not retrofit even one previously populated chunk. Never call provideChunk on an unloaded column. */
    boolean excluded(World w, int x, int z) {
        long k = key(x, z);
        int y = recordedHeight(x, z);
        if (y < 0) return true;
        if (y > 0) {
            if (!w.blockExists(x, 64, z) || isMarker(w, x, y, z)) return false;
        } else {
            long mask = fresh.getOrDefault(k, 0L);
            if (mask == COMPLETE || !w.blockExists(x, 64, z)) return false;
            boolean old = false;
            for (int dx = -3; dx <= 3 && !old; dx++) for (int dz = -3; dz <= 3; dz++) {
                int px = x + (dx << 4), pz = z + (dz << 4);
                if ((mask & bit(k, px >> 4, pz >> 4)) != 0 || !w.blockExists(px, 64, pz)) continue;
                if (w.getChunkFromBlockCoords(px, pz).isTerrainPopulated) {
                    old = true;
                    break;
                }
            }
            if (!old) return false;
        }
        remember(x, z, -1);
        return true;
    }

    /** Prefer the nearest real, generated battlefield. Suggest an unexplored site only if none are known. */
    ChunkCoordinates nearest(World world, double x, double z) {
        if (!BattlefieldBuilder.available()) return null;
        int rx = Math.floorDiv(MathHelper.floor_double(x), REGION * 16);
        int rz = Math.floorDiv(MathHelper.floor_double(z), REGION * 16);
        double min = Double.POSITIVE_INFINITY;
        ChunkCoordinates best = null;
        for (Map.Entry<Long, Integer> entry : heights.entrySet()) {
            if (entry.getValue() <= 0) continue;
            long k = entry.getKey();
            int px = (int) (k >> 32), pz = (int) k;
            double distance = (px - x) * (px - x) + (pz - z) * (pz - z);
            if (distance < min && !excluded(world, px, pz)) {
                min = distance;
                best = new ChunkCoordinates(px, entry.getValue(), pz);
            }
        }
        if (best != null) return best;
        for (int r = 0; r <= 32 && r * 16.0 * REGION <= Math.sqrt(min) + 16 * REGION; r++) {
            for (int i = -r; i <= r; i++) {
                for (int j = -r; j <= r; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
                    long k = candidate(world.getSeed(), rx + i, rz + j);
                    int px = (int) (k >> 32), pz = (int) k;
                    double distance = (px - x) * (px - x) + (pz - z) * (pz - z);
                    if (distance >= min) continue;
                    if (excluded(world, px, pz)) continue;
                    min = distance;
                    best = new ChunkCoordinates(px, 0, pz);
                }
            }
        }
        return best;
    }

    @Override
    public void readFromNBT(NBTTagCompound root) {
        heights.clear();
        fresh.clear();
        scheduled.clear();
        NBTTagList sites = root.getTagList("Sites", 10);
        for (int i = 0; i < sites.tagCount(); i++) {
            NBTTagCompound s = sites.getCompoundTagAt(i);
            int y = s.getInteger("Y");
            long k = s.getLong("Location");
            if (y == -1 || y > 0 && y < 256) heights.put(k, y);
            else if (y == 0 && s.getLong("Population") > 0 && s.getLong("Population") <= COMPLETE)
                fresh.put(k, s.getLong("Population"));
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound root) {
        NBTTagList sites = new NBTTagList();
        heights.forEach((k, y) -> {
            NBTTagCompound s = new NBTTagCompound();
            s.setLong("Location", k);
            s.setInteger("Y", y);
            sites.appendTag(s);
        });
        fresh.forEach((k, mask) -> {
            NBTTagCompound s = new NBTTagCompound();
            s.setLong("Location", k);
            s.setLong("Population", mask);
            sites.appendTag(s);
        });
        root.setTag("Sites", sites);
    }
}

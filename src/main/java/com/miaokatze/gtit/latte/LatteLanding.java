// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.main.GTInterestingThing;

/** Only a saved seat may load terrain. A Forge ticket alone cannot wake an unloaded chunk for entity insertion. */
final class LatteLanding {

    private LatteLanding() {}

    static boolean inWorld(double x, double y, double z, float height) {
        return Math.abs(x) < 29999999 && Math.abs(z) < 29999999 && y >= 1 && y + height <= 256;
    }

    /** Newly opened boxes and short teleports use only nearby loaded ground. */
    static boolean free(World world, double x, double y, double z, Form form, LatteActor except) {
        float height = LatteActor.height(form);
        return inWorld(x, y, z, height) && clear(world, space(x, y, z, height), except);
    }

    /** Check both the real floor and the headroom without counting the unopened parcel as either. */
    static boolean canOpen(World world, int x, int y, int z) {
        double px = x + .5, pz = z + .5;
        float height = LatteActor.height(Form.KITTEN);
        return inWorld(px, y, pz, height) && clear(world, space(px, y, pz, height), null, true);
    }

    /** Prefer the front for a rescue and the rear for travel. */
    static Vec3 beside(EntityPlayerMP owner, LatteActor body, Form form, boolean emergency) {
        if (emergency && Float.isFinite(owner.rotationYaw)
            && inWorld(owner.posX, owner.boundingBox.minY, owner.posZ, 0)) {
            // Leave the kneeling silhouette clear of the hotbar. In a doorway keep the usual close fallback.
            Vec3 front = spot(owner, body, form, owner.rotationYaw, 3);
            if (front != null) return front;
        }
        return beside(owner, body, form, owner.rotationYaw + (emergency ? 0 : 180));
    }

    /** Interpose on the attacker's side. A close attacker can already occupy the first choice. */
    static Vec3 beside(EntityPlayerMP owner, LatteActor body, Form form, double bearing) {
        if (!inWorld(owner.posX, owner.boundingBox.minY, owner.posZ, 0) || !Double.isFinite(bearing)) return null;
        for (int ring = 0; ring < 2; ring++) {
            double radius = ring == 0 ? 2.2 : 1.25;
            for (int i = 0; i < 8; i++) {
                int turn = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 45;
                Vec3 place = spot(owner, body, form, bearing + turn, radius);
                if (place != null) return place;
            }
        }
        return null;
    }

    private static Vec3 spot(EntityPlayerMP owner, LatteActor body, Form form, double bearing, double radius) {
        World world = owner.worldObj;
        double x = owner.posX, z = owner.posZ;
        double a = Math.toRadians(bearing);
        double px = floor(x - radius * Math.sin(a)) + .5;
        double pz = floor(z + radius * Math.cos(a)) + .5;
        if ((px - x) * (px - x) + (pz - z) * (pz - z) < .81 || !loaded(world, x, z, px, pz)) return null;
        double py = surface(world, px, owner.boundingBox.minY, pz);
        if (!free(world, px, py, pz, form, body)) return null;
        Vec3 eye = Vec3.createVectorHelper(x, owner.posY + owner.getEyeHeight(), z);
        Vec3 hand = Vec3.createVectorHelper(px, py + LatteActor.height(form) * .6, pz);
        return world.func_147447_a(eye, hand, false, true, false) == null ? Vec3.createVectorHelper(px, py, pz) : null;
    }

    private static boolean loaded(World world, double x, double z, double px, double pz) {
        return world.checkChunksExist(
            floor(Math.min(x, px)),
            0,
            floor(Math.min(z, pz)),
            floor(Math.max(x, px)),
            255,
            floor(Math.max(z, pz)));
    }

    private static double surface(World world, double x, double feet, double z) {
        // The host's collision boxes include slabs, stairs and modded floors. Finish iterating its
        // reused list before calling free(), which asks for another collision list.
        double top = Double.NEGATIVE_INFINITY;
        for (Object part : world.func_147461_a(space(x, feet - 1.05, z, 2.1F))) {
            double level = ((AxisAlignedBB) part).maxY;
            if (level <= feet + 1.001 && level > top) top = level;
        }
        return top >= feet - 1.001 ? top : Double.NaN;
    }

    /** Reuse the same checks for login, a displaced sitter, and returning home after a rescue. */
    static WorldServer home(Bond b, LatteActor body) {
        float height = LatteActor.height(b.growth.form());
        if (!inWorld(b.x, b.y, b.z, height) || !DimensionManager.isDimensionRegistered(b.dimension)) return null;
        try {
            if (DimensionManager.getWorld(b.dimension) == null) DimensionManager.initDimension(b.dimension);
            WorldServer world = DimensionManager.getWorld(b.dimension);
            if (world == null) return null;
            AxisAlignedBB box = space(b.x, b.y, b.z, height);
            // A seat on a chunk seam may need two or four saved columns for a collision query.
            for (int cx = floor(box.minX) >> 4; cx <= floor(box.maxX) >> 4; cx++) {
                for (int cz = floor(box.minZ) >> 4; cz <= floor(box.maxZ) >> 4; cz++) {
                    if (world.blockExists(cx << 4, 64, cz << 4)) continue;
                    if (!(world.theChunkProviderServer.currentChunkLoader instanceof AnvilChunkLoader disk)
                        || !disk.chunkExists(world, cx, cz)) return null;
                    world.theChunkProviderServer.loadChunk(cx, cz);
                }
            }
            return clear(world, box, body) ? world : null;
        } catch (RuntimeException error) {
            GTInterestingThing.LOG.warn("Cannot verify Latte's saved seat for {}", b.owner, error);
            return null;
        }
    }

    private static int floor(double pos) {
        return MathHelper.floor_double(pos);
    }

    private static AxisAlignedBB space(double x, double y, double z, float height) {
        double r = LatteActor.WIDTH / 2;
        return AxisAlignedBB.getBoundingBox(x - r, y, z - r, x + r, y + height, z + r);
    }

    private static boolean clear(World world, AxisAlignedBB box, LatteActor except) {
        return clear(world, box, except, false);
    }

    private static boolean clear(World world, AxisAlignedBB box, LatteActor except, boolean opening) {
        // Neither a boat nor the parcel can act as the floor. The parcel occupies only its own block cell.
        AxisAlignedBB above = opening
            ? AxisAlignedBB.getBoundingBox(box.minX, box.minY + 1, box.minZ, box.maxX, box.maxY, box.maxZ)
            : box;
        AxisAlignedBB floor = AxisAlignedBB
            .getBoundingBox(box.minX, box.minY - .05, box.minZ, box.maxX, box.minY, box.maxZ);
        return world.checkChunksExist(
            floor(box.minX),
            floor(box.minY) - 1,
            floor(box.minZ),
            floor(box.maxX),
            floor(box.maxY),
            floor(box.maxZ)) && world.checkNoEntityCollision(box, except)
            && !world.isAnyLiquid(box)
            && !world.func_147470_e(box)
            && world.func_147461_a(above)
                .isEmpty()
            && !world.func_147461_a(floor)
                .isEmpty();
    }
}

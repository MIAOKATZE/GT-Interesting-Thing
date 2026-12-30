// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathNavigate;
import net.minecraft.pathfinding.PathPoint;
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

    /** The moving mesh peaks above the standing box. Pinned appearances use their own ears and tail. */
    static AxisAlignedBB descent(AxisAlignedBB box, int appearance) {
        boolean kitten = appearance == Form.KITTEN.ordinal();
        double x = (box.minX + box.maxX) * .5, z = (box.minZ + box.maxZ) * .5;
        double r = kitten ? .64 : .78, height = kitten ? 4.25 : 5.35;
        return AxisAlignedBB.getBoundingBox(x - r, box.minY, z - r, x + r, box.minY + height, z + r);
    }

    /** Only visuals use the extra room. A low roof must never veto an otherwise valid rescue. */
    static boolean lowCeiling(LatteActor body) {
        AxisAlignedBB rise = descent(body.boundingBox, body.style());
        return !body.worldObj.checkChunksExist(
            floor(rise.minX),
            floor(rise.minY) - 1,
            floor(rise.minZ),
            floor(rise.maxX),
            floor(rise.maxY),
            floor(rise.maxZ))
            || !body.worldObj.func_147461_a(rise)
                .isEmpty();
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

    static Vec3 interpose(EntityPlayerMP owner, LatteActor body, Form form, EntityLivingBase attacker) {
        double bearing = Math.toDegrees(Math.atan2(owner.posX - attacker.posX, attacker.posZ - owner.posZ));
        boolean busy = owner.isUsingItem() || owner.isSwingInProgress
            || owner.openContainer != owner.inventoryContainer;
        // A side attack can already be clear of the owner's aim. Test the actual snapped cell below
        // before rotating away from an attacker that would otherwise be in melee range.
        if (owner.getDistanceSqToEntity(attacker) < 6.25) bearing += 80;
        return beside(owner, body, form, bearing, attacker, busy);
    }

    static Vec3 beside(EntityPlayerMP owner, LatteActor body, Form form, double bearing) {
        return beside(owner, body, form, bearing, null, false);
    }

    /** A guard may need a different spot if the first candidate blocks an active shot. */
    private static Vec3 beside(EntityPlayerMP owner, LatteActor body, Form form, double bearing,
        EntityLivingBase attacker, boolean busy) {
        if (!inWorld(owner.posX, owner.boundingBox.minY, owner.posZ, 0) || !Double.isFinite(bearing)) return null;
        for (int ring = 0; ring < 2; ring++) {
            double radius = ring == 0 ? 2.2 : 1.25;
            for (int i = 0; i < 8; i++) {
                int turn = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 45;
                Vec3 place = spot(owner, body, form, bearing + turn, radius);
                if (place == null) continue;
                if (attacker == null) return place;
                if (place.squareDistanceTo(attacker.posX, attacker.posY, attacker.posZ) <= .81
                    || place.squareDistanceTo(body.posX, body.posY, body.posZ) < .01) continue;
                double yaw = Math.toDegrees(Math.atan2(owner.posX - place.xCoord, place.zCoord - owner.posZ));
                if (!busy || Math.abs(MathHelper.wrapAngleTo180_double(yaw - owner.rotationYaw)) > 35) return place;
            }
        }
        return null;
    }

    private static Vec3 spot(EntityPlayerMP owner, LatteActor body, Form form, double bearing, double radius) {
        double a = Math.toRadians(bearing);
        return offset(owner, body, form, -radius * Math.sin(a), radius * Math.cos(a));
    }

    /** Walking and teleporting agree on partial floors, liquids and the owner's personal space. */
    static Vec3 offset(EntityPlayerMP owner, LatteActor body, Form form, double dx, double dz) {
        World world = owner.worldObj;
        double px = floor(owner.posX + dx) + .5;
        double pz = floor(owner.posZ + dz) + .5;
        double x = px - owner.posX, z = pz - owner.posZ;
        if (x * x + z * z < .81 || !loaded(world, owner.posX, owner.boundingBox.minY, owner.posZ, px, pz)) return null;
        double py = surface(world, px, owner.boundingBox.minY, pz);
        if (!free(world, px, py, pz, form, body)) return null;
        Vec3 eye = Vec3.createVectorHelper(owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ);
        Vec3 hand = Vec3.createVectorHelper(px, py + LatteActor.height(form) * .6, pz);
        return world.func_147447_a(eye, hand, false, true, false) == null ? Vec3.createVectorHelper(px, py, pz) : null;
    }

    /** Never grow through a low ceiling. A single step into an adjacent open cell is enough. */
    static Vec3 roomToGrow(LatteActor body, Form form) {
        World world = body.worldObj;
        double x = body.posX, y = body.boundingBox.minY, z = body.posZ;
        if (free(world, x, y, z, form, body)) return Vec3.createVectorHelper(x, y, z);
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            double px = floor(x) + .5 + Math.round(Math.cos(angle));
            double pz = floor(z) + .5 + Math.round(Math.sin(angle));
            if (!loaded(world, x, y, z, px, pz)) continue;
            double py = surface(world, px, y, pz);
            if (!free(world, px, py, pz, form, body)) continue;
            if (Math.abs(py - y) < .05 && clear(world, body.boundingBox.addCoord(px - x, 0, pz - z), body))
                return Vec3.createVectorHelper(px, py, pz);
        }
        return null;
    }

    static boolean reaches(PathEntity path, int x, int y, int z) {
        PathPoint end = path == null ? null : path.getFinalPathPoint();
        return end != null && end.xCoord == x && end.yCoord == y && end.zCoord == z;
    }

    /** Strafe or back up without turning the shield away. World collision and ordinary ground drag still apply. */
    static boolean adjust(LatteActor body, Vec3 spot, double pace) {
        if (body == null || body.session == null || spot == null || !body.onGround) return false;
        double dx = spot.xCoord - body.posX, dz = spot.zCoord - body.posZ;
        double feet = body.boundingBox.minY, distance = Math.hypot(dx, dz);
        if (distance > 1.5 || Math.abs(feet - spot.yCoord) > .05) return walkTo(body, spot, pace);
        Form form = body.session.growth.form();
        World w = body.worldObj;
        if (!free(w, spot.xCoord, feet, spot.zCoord, form, body)
            || !clear(w, body.boundingBox.addCoord(dx, 0, dz), body)
            || distance > .6 && !free(w, body.posX + dx * .5, feet, body.posZ + dz * .5, form, body)) return false;
        body.getNavigator()
            .clearPathEntity();
        if (distance < .05) return true;
        double drag = w.getBlock(floor(body.posX), floor(feet) - 1, floor(body.posZ)).slipperiness * .91;
        double speed = pace * body.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getAttributeValue();
        double toward = (body.motionX * dx + body.motionZ * dz) / distance;
        double impulse = Math.min(speed, distance * (1 - drag) - toward);
        if (impulse > 0 && Double.isFinite(impulse)) strafe(body, dx / distance, dz / distance, (float) impulse);
        return true;
    }

    static void strafe(LatteActor body, double dx, double dz, float speed) {
        float yaw = body.rotationYaw * (float) Math.PI / 180;
        float sin = MathHelper.sin(yaw), cos = MathHelper.cos(yaw);
        body.moveFlying((float) (dx * cos + dz * sin), (float) (dz * cos - dx * sin), speed);
    }

    /** The vanilla pathfinder also returns partial paths. They may approach, but cannot prove a clear lane. */
    static boolean walkTo(LatteActor body, Vec3 spot, double pace) {
        if (spot == null || body == null || body.session == null && body.guard == null) return false;
        int x = floor(spot.xCoord), y = floor(spot.yCoord + .5), z = floor(spot.zCoord);
        if (!free(body.worldObj, x + .5, spot.yCoord, z + .5, body.form(), body)) return false;
        PathNavigate nav = body.getNavigator();
        if (!nav.noPath() && reaches(nav.getPath(), x, y, z)) {
            nav.setSpeed(pace);
            return true;
        }
        PathEntity path = pathTo(body, x, y, z, null);
        return reaches(path, x, y, z) && start(nav, path, pace);
    }

    /** Follow the owner's standing cell, but keep vanilla's exact entity target when pursuing an attacker. */
    static boolean approach(LatteActor body, EntityLivingBase target, double pace) {
        int x = floor(target.posX), y = floor(target.boundingBox.minY + .5), z = floor(target.posZ);
        PathEntity path = pathTo(body, x, y, z, body.session != null && target == body.session.owner ? null : target);
        return path != null && start(body.getNavigator(), path, pace);
    }

    private static boolean start(PathNavigate nav, PathEntity path, double pace) {
        if (nav.noPath()) nav.clearPathEntity();
        else if (path.isSamePath(nav.getPath())) {
            // setPath() restarts the vanilla stuck timer even when replacing a path with itself.
            nav.setSpeed(pace);
            return true;
        }
        return nav.setPath(path, pace);
    }

    private static PathEntity pathTo(LatteActor body, int x, int y, int z, EntityLivingBase enemy) {
        PathNavigate nav = body.getNavigator();
        // World builds a larger ChunkCache for entity targets. PathFinder also reads blocks directly
        // from the world around the goal, including when the goal is near the edge of that cache.
        float range = nav.getPathSearchRange();
        int radius = (int) (range + (enemy == null ? 8 : 16));
        int bx = floor(body.posX), bz = floor(body.posZ);
        int by = floor(body.posY + (enemy == null ? 0 : 1));
        int gx = floor((enemy == null ? x + .5F : enemy.posX) - body.width * .5);
        int gy = enemy == null ? y : floor(enemy.boundingBox.minY);
        int gz = floor((enemy == null ? z + .5F : enemy.posZ) - body.width * .5);
        World world = body.worldObj;
        int sy = floor(body.boundingBox.minY + .5), span = (int) Math.ceil(range);
        // CubicChunks checks every 16-block cube in Y too. Cover the actual vanilla ChunkCache,
        // then the possible drop and step-up probes of nodes strictly inside the goal radius.
        if (world.checkChunksExist(bx - radius, by - radius, bz - radius, bx + radius, by + radius, bz + radius)
            && searchLoaded(
                body,
                gx,
                gz,
                span,
                Math.min(sy, gy - span + 1) - body.getMaxSafePointTries() - 1,
                Math.max(sy, gy + span - 1) + floor(body.height + 1F)))
            return enemy == null ? nav.getPathToXYZ(x, y, z) : nav.getPathToEntityLiving(enemy);
        // A single loaded chunk can still contain an entire corridor. Limit the native pathfinder's
        // goal radius (including its four neighbour probes) instead of requesting the large cache.
        // PathFinder tests neighbours against a Euclidean radius around the goal. A Chebyshev
        // bound can reject both first steps on a diagonal, even with the whole route loaded.
        int reach = searchRadius(floor(body.boundingBox.minX) - gx, sy - gy, floor(body.boundingBox.minZ) - gz);
        if (!localSearchLoaded(body, gx, gy, gz, reach, range)) return null;
        PathFinder finder = new LocalFinder(
            world,
            nav,
            Math.min(sy, gy) - 2,
            Math.max(sy, gy) + floor(body.height + 1F));
        return enemy == null ? finder.createEntityPathTo(body, x, y, z, reach)
            : finder.createEntityPathTo(body, enemy, reach);
    }

    static int searchRadius(double dx, double dy, double dz) {
        return Math.max(2, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz)));
    }

    static boolean localSearchLoaded(LatteActor body, int gx, int gy, int gz, int reach, float range) {
        return body.onGround && reach <= range && searchLoaded(body, gx, gy, gz, reach);
    }

    /** One extra step at either end, including the floor below and the actor's entire headroom. */
    static boolean searchLoaded(LatteActor body, int gx, int gy, int gz, int reach) {
        int sy = floor(body.boundingBox.minY + .5);
        return searchLoaded(body, gx, gz, reach, Math.min(sy, gy) - 2, Math.max(sy, gy) + floor(body.height + 1F));
    }

    /**
     * getSafePoint can probe several blocks below a node. A missing floor must reject the step,
     * just like lava (-2), instead of being mistaken for solid support. Disable the unbounded swim scan.
     */
    static final class LocalFinder extends PathFinder {

        private final int bottom, top;

        LocalFinder(World world, PathNavigate nav, int bottom, int top) {
            super(world, true, nav.getCanBreakDoors(), nav.getAvoidsWater(), false);
            this.bottom = bottom;
            this.top = top;
        }

        @Override
        public int getVerticalOffset(Entity entity, int x, int y, int z, PathPoint size) {
            if (y < bottom || y + size.yCoord - 1 > top) return -2;
            return super.getVerticalOffset(entity, x, y, z, size);
        }
    }

    /**
     * PathFinder probes all four neighbours before filtering by distance. Its first node is the
     * lower corner of the actor's box and can already be outside the goal's search radius.
     */
    static boolean searchLoaded(LatteActor body, int x, int z, int reach) {
        return searchLoaded(body, x, floor(body.boundingBox.minY + .5), z, reach);
    }

    private static boolean searchLoaded(LatteActor body, int x, int z, int reach, int bottom, int top) {
        int sx = floor(body.boundingBox.minX), sz = floor(body.boundingBox.minZ);
        int extra = floor(body.width + 1F) - 1;
        return body.worldObj.checkChunksExist(
            Math.min(sx - 1, x - reach),
            bottom,
            Math.min(sz - 1, z - reach),
            Math.max(sx + 1, x + reach) + extra,
            top,
            Math.max(sz + 1, z + reach) + extra);
    }

    private static boolean loaded(World world, double x, double feet, double z, double px, double pz) {
        // surface() scans feet ±1.05 and World checks one block below every collision box.
        return world.checkChunksExist(
            floor(Math.min(x, px)),
            floor(feet - 1.05) - 1,
            floor(Math.min(z, pz)),
            floor(Math.max(x, px)),
            floor(feet + 2),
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
            if (b.temporarySeat) {
                WorldServer active = DimensionManager.getWorld(b.dimension);
                return active != null && free(active, b.x, b.y, b.z, b.growth.form(), body) ? active : null;
            }
            if (DimensionManager.getWorld(b.dimension) == null) DimensionManager.initDimension(b.dimension);
            WorldServer world = DimensionManager.getWorld(b.dimension);
            if (world == null) return null;
            AxisAlignedBB box = space(b.x, b.y, b.z, height);
            // A seat on a chunk seam may need two or four saved columns for a collision query.
            for (int cx = floor(box.minX) >> 4; cx <= floor(box.maxX) >> 4; cx++) {
                for (int cz = floor(box.minZ) >> 4; cz <= floor(box.maxZ) >> 4; cz++) {
                    if (world.blockExists(cx << 4, floor(b.y), cz << 4)) continue;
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
            floor(box.minX) - (box.minX < 0 ? 1 : 0),
            floor(floor.minY) - 1,
            floor(box.minZ) - (box.minZ < 0 ? 1 : 0),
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

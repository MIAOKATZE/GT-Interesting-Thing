// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityPigZombie;
import net.minecraft.entity.monster.IMob;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.github.bsideup.jabel.Desugar;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.SetMultimap;
import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.util.ServerTaskScheduler;

/** An offline owner's post. Sleeping posts hold no player, world, entity, chunk or Forge ticket. */
final class LatteGuard {

    @Desugar
    private record Column(int dim, int x, int z) {}

    private static final Map<UUID, LatteGuard> POSTS = new HashMap<>();
    // Watch the post and, during a chase, the occupied column. Either one may unload first.
    private static final SetMultimap<Column, LatteGuard> COLUMNS = HashMultimap.create();

    final Bond bond;
    private final Column home;
    private final int radius;
    private Column away;
    private LatteActor body;
    private EntityLiving enemy;
    private Vec3 seat;
    private int nextAttack, progressAt, scanAt;
    private double closest;
    private boolean queued, spawning;

    private LatteGuard(Bond bond) {
        this.bond = bond;
        home = new Column(bond.dimension, floor(bond.x) >> 4, floor(bond.z) >> 4);
        radius = LatteCombat.leash(bond.growth.form());
    }

    static void watch(Bond bond) {
        if (!(bond.autoStay || bond.manualPost()) || LatteService.online(bond.owner)
            || !LatteLanding.inWorld(bond.x, bond.y, bond.z, LatteActor.height(bond.growth.form()))) return;
        LatteGuard guard = new LatteGuard(bond);
        if (POSTS.putIfAbsent(bond.owner, guard) != null) return;
        COLUMNS.put(guard.home, guard);
        guard.queue();
    }

    static void dismiss(Bond bond) {
        LatteGuard guard = POSTS.get(bond.owner);
        if (guard != null && guard.bond == bond) dismiss(bond.owner);
    }

    static void dismiss(UUID owner) {
        LatteGuard guard = POSTS.remove(owner);
        if (guard == null) return;
        guard.sleep();
        COLUMNS.remove(guard.home, guard);
    }

    static void clear() {
        POSTS.values()
            .forEach(LatteGuard::sleep);
        POSTS.clear();
        COLUMNS.clear();
    }

    static void loaded(WorldServer world, int cx, int cz) {
        if (COLUMNS.isEmpty()) return;
        Column column = new Column(world.provider.dimensionId, cx, cz);
        for (LatteGuard guard : COLUMNS.get(column)) guard.queue();
    }

    static void unloaded(WorldServer world, int cx, int cz) {
        if (COLUMNS.isEmpty()) return;
        Column column = new Column(world.provider.dimensionId, cx, cz);
        if (!COLUMNS.containsKey(column)) return;
        for (LatteGuard guard : new ArrayList<>(COLUMNS.get(column))) {
            if (guard.body == null || guard.body.worldObj != world) continue;
            guard.sleep();
            if (!guard.home.equals(column)) guard.queue();
        }
    }

    static void unloaded(WorldServer world) {
        for (LatteGuard guard : POSTS.values()) if (guard.body != null && guard.body.worldObj == world) guard.sleep();
    }

    void enteredChunk(int cx, int cz) {
        if (away != null) COLUMNS.remove(away, this);
        away = cx == home.x && cz == home.z ? null : new Column(home.dim, cx, cz);
        if (away != null) COLUMNS.put(away, this);
    }

    private void sleep() {
        if (body != null) body.retire();
        body = null;
        enemy = null;
        seat = null;
        nextAttack = scanAt = 0;
        enteredChunk(home.x, home.z);
    }

    private void queue() {
        if (queued || body != null && !LatteSession.missing(body)) return;
        checkRemoval();
    }

    /** A force-removal call can unlink the actor after setDead() returns. Verify once at tick end. */
    void checkRemoval() {
        if (queued || spawning) return;
        queued = true;
        ServerTaskScheduler.scheduleServerTask(this::wake);
    }

    private void wake() {
        queued = false;
        if (POSTS.get(bond.owner) != this || bond.ledger.find(bond.owner) != bond) return;
        if (body != null) {
            if (!LatteSession.missing(body)) return;
            sleep();
        }
        // A load callback may have been followed by logout, login or a second unload in the same tick.
        WorldServer world = DimensionManager.getWorld(home.dim);
        if (world == null || !world.blockExists(floor(bond.x), floor(bond.y), floor(bond.z))) return;
        Vec3 spot = safeSeat(world);
        if (spot == null) return;
        body = new LatteActor(world);
        body.bind(this);
        settle(spot);
        LatteActor candidate = body;
        boolean spawned = false;
        spawning = true;
        try {
            spawned = world.spawnEntityInWorld(candidate) && owns(candidate) && !LatteSession.missing(candidate);
        } finally {
            spawning = false;
            if (!spawned) sleep();
        }
    }

    boolean owns(LatteActor actor) {
        return actor != null && actor == body && POSTS.get(bond.owner) == this;
    }

    boolean fighting() {
        return enemy != null;
    }

    private static int floor(double n) {
        return MathHelper.floor_double(n);
    }

    /** Only loaded ground. In particular never call LatteLanding.home, which can open a saved dimension. */
    private Vec3 safeSeat(WorldServer world) {
        if (LatteLanding.free(world, bond.x, bond.y, bond.z, bond.growth.form(), body))
            return Vec3.createVectorHelper(bond.x, bond.y, bond.z);
        for (int r = 1; r <= 2; r++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    double px = floor(bond.x) + x + .5, pz = floor(bond.z) + z + .5;
                    for (int dy = 0; dy <= 2; dy++) {
                        double py = floor(bond.y) + (dy == 2 ? -1 : dy);
                        if (LatteLanding.free(world, px, py, pz, bond.growth.form(), body))
                            return Vec3.createVectorHelper(px, py, pz);
                    }
                }
            }
        }
        return null;
    }

    private void settle(Vec3 spot) {
        enemy = null;
        seat = spot;
        body.getNavigator()
            .clearPathEntity();
        body.motionX = body.motionY = body.motionZ = body.fallDistance = 0;
        body.setLocationAndAngles(spot.xCoord, spot.yCoord, spot.zCoord, bond.seatYaw, 0);
        body.rotationYawHead = body.renderYawOffset = body.rotationYaw;
        body.combat(Beat.NONE, null);
        body.pose(LattePose.SEATED);
    }

    void rescue(LatteActor actor) {
        if (!owns(actor)) return;
        Vec3 spot = safeSeat((WorldServer) actor.worldObj);
        if (spot == null) sleep();
        else settle(spot);
    }

    private boolean inRange(EntityLiving mob) {
        if (!(mob instanceof IMob) || !LatteWeapons.opponent(body, mob)
            || mob.getDistanceSq(bond.x, bond.y, bond.z) > radius * radius
            || mob.worldObj.getEntityByID(mob.getEntityId()) != mob
            || mob.getTeam() != null && mob.getTeam() == mob.worldObj.getScoreboard()
                .getPlayersTeam(bond.ownerName))
            return false;
        if ((mob instanceof EntityPigZombie || mob instanceof EntityEnderman) && mob.getAttackTarget() == null)
            return false;
        return !(mob instanceof EntityCreeper creeper && (creeper.getCreeperState() > 0 || creeper.func_146078_ca()));
    }

    private boolean visible(EntityLiving mob) {
        // World.rayTraceBlocks may read a missing diagonal chunk even when both endpoints are loaded.
        return body.worldObj.checkChunksExist(
            floor(Math.min(body.posX, mob.posX)),
            floor(Math.min(body.posY, mob.posY)),
            floor(Math.min(body.posZ, mob.posZ)),
            floor(Math.max(body.posX, mob.posX)),
            floor(Math.max(body.posY + body.height, mob.posY + mob.height)),
            floor(Math.max(body.posZ, mob.posZ))) && body.canEntityBeSeen(mob);
    }

    private void acquire() {
        AxisAlignedBB area = AxisAlignedBB.getBoundingBox(bond.x, bond.y, bond.z, bond.x, bond.y, bond.z)
            .expand(radius, radius, radius);
        double best = Double.MAX_VALUE;
        for (Object entity : body.worldObj.getEntitiesWithinAABB(EntityLiving.class, area)) {
            if (!(entity instanceof EntityLiving mob) || !inRange(mob)) continue;
            double distance = body.getDistanceSqToEntity(mob);
            if (distance >= best || !visible(mob)) continue;
            best = distance;
            enemy = mob;
        }
        progressAt = body.ticksExisted;
        closest = best;
    }

    /** The actor is the only clock. No world scan, player impersonation, inventory access or weapon capability. */
    boolean tick(LatteActor actor) {
        if (!owns(actor)) {
            actor.retire();
            return false;
        }
        int now = actor.ticksExisted;
        if (actor.getDistanceSq(bond.x, bond.y, bond.z) > radius * radius) {
            rescue(actor);
            return body != null;
        }
        if (enemy != null && (!inRange(enemy) || now - progressAt >= 100)) {
            enemy = null;
            actor.getNavigator()
                .clearPathEntity();
            actor.combat(Beat.EASE, null);
        }
        if (enemy == null) {
            double distance = actor.getDistanceSq(seat.xCoord, seat.yCoord, seat.zCoord);
            if (distance > .25) {
                if (actor.pose() != LattePose.WALK) {
                    actor.pose(LattePose.WALK);
                    progressAt = now;
                }
                if (now - progressAt >= 100 || actor.getNavigator()
                    .noPath() && !LatteLanding.walkTo(actor, seat, 1.2)) rescue(actor);
                return body != null;
            }
            if (actor.pose() != LattePose.SEATED) settle(seat);
            if (now < scanAt) return true;
            scanAt = now + 10;
            acquire();
            if (enemy == null) return true;
        }
        EntityLiving target = enemy;
        LatteSession.face(actor, target);
        double distance = actor.getDistanceSqToEntity(target);
        if (distance + .25 < closest) {
            progressAt = now;
            closest = distance;
        }
        if (LatteSession.beyondReach(distance) || !visible(target)) {
            actor.pose(LattePose.RUN);
            if ((now & 7) == 0) LatteLanding.approach(actor, target, 1.2);
            return true;
        }
        actor.getNavigator()
            .clearPathEntity();
        if (now >= nextAttack) {
            nextAttack = now + LatteCombat.interval(bond.growth.form(), bond.growth.agility);
            actor.pose(LattePose.ATTACK);
            actor.combat(Beat.SWING, null);
            if (target.attackEntityFrom(DamageSource.causeMobDamage(actor), 5 + bond.growth.power / 6))
                progressAt = now;
        }
        return body != null;
    }
}

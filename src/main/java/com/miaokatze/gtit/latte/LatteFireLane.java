// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

import com.miaokatze.gtit.latte.LatteWeapons.Kind;

/** One selected shot. Borrowed weapons can fail the range check before the lane is queried. */
final class LatteFireLane {

    private Kind projectile;
    private double speed, mass, splash, margin;
    double rise;
    boolean automatic;
    LatteDominion dominion;

    boolean aim(LatteActor body, EntityLivingBase target, LatteLoadout choice, boolean duet) throws Throwable {
        Kind k = choice.type;
        ItemStack gun = choice.weapon, ammo = choice.ammo;
        projectile = k;
        rise = mass = speed = splash = 0;
        margin = .4;
        automatic = false;
        if (duet) return true;
        if (k == Kind.GTMD) {
            automatic = dominion.automatic();
            splash = dominion.splash;
            return true;
        }
        if (k == Kind.CORE) {
            automatic = gun.getMaxItemUseDuration() > 0;
            return true;
        }
        if (k.gun()) {
            int mode = gun.hasTagCompound() ? gun.getTagCompound()
                .getCompoundTag("gtsr.weapon")
                .getInteger("mode") : 0;
            automatic = k == Kind.LM12 || k == Kind.T20;
            if (k == Kind.NODE) {
                speed = LatteGuns.speed(gun);
                mass = LatteGuns.gravity(gun);
                rise = LatteGuns.rise(body, target, gun);
                return Double.isFinite(rise);
            }
            if (k == Kind.T20) {
                splash = mode == 1 ? 3 : 1;
                if (mode == 1) margin = 1.5;
            }
            if (k != Kind.QLZ) return true;
            speed = 3;
            splash = mode == 1 ? 2.5 : 2;
            double dx = target.posX - body.posX, dz = target.posZ - body.posZ;
            rise = target.posY + target.height * .55
                - body.posY
                - body.getEyeHeight()
                + .0175 * (dx * dx + dz * dz) / 9;
            return true;
        }
        projectile = ammo == null ? Kind.BOLT : LatteWeapons.kind(ammo);
        if (k == Kind.BOW) speed = 3;
        else {
            speed = LatteTinkers.speed(gun, gun == ammo);
            mass = LatteTinkers.mass(gun, ammo);
        }
        rise = LatteWeapons.elevation(body, target, projectile, speed, mass);
        return Double.isFinite(rise);
    }

    /** One broad phase for the whole arc, followed by short block and friendly hitbox traces at draw/release. */
    boolean clear(LatteSession s, EntityLivingBase target) {
        LatteActor from = s.body;
        Vec3 eye = Vec3.createVectorHelper(from.posX, from.posY + from.getEyeHeight(), from.posZ);
        Vec3 end = Vec3.createVectorHelper(target.posX, target.posY + target.height * .55, target.posZ);
        double dx = end.xCoord - eye.xCoord, dy = end.yCoord - eye.yCoord, dz = end.zCoord - eye.zCoord;
        double padding = Math.max(1, Math.max(splash, margin));
        AxisAlignedBB path = from.boundingBox.addCoord(dx, dy, dz)
            .addCoord(0, Math.max(0, rise - Math.max(0, dy)), 0)
            .expand(padding, padding, padding);
        List<AxisAlignedBB> friends = new ArrayList<>();
        for (EntityLivingBase other : from.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, path)) {
            if (other == from || other == target || !other.isEntityAlive() || LatteWeapons.hostile(s, other)) continue;
            AxisAlignedBB box = other.boundingBox;
            if (splash > 0 && distanceSq(box, end) <= splash * splash) return false;
            friends.add(box.expand(margin, margin, margin));
        }
        double horizontal = Math.hypot(dx, dz);
        if (speed == 0 || horizontal < .01) return clear(from, friends, eye, end);
        double scale = speed / Math.hypot(horizontal, rise);
        double step = horizontal * scale, up = rise * scale;
        double offset = projectile == Kind.NODE ? .5 / speed : 0;
        double x = step * offset, y = up * offset;
        double drag = drag(projectile);
        Vec3 start = eye;
        for (int tick = 1; tick <= (projectile == Kind.NODE ? 64 : 32); tick++) {
            if (x + step >= horizontal) return clear(from, friends, start, end);
            x += step;
            y += up;
            Vec3 next = eye.addVector(dx * x / horizontal, y, dz * x / horizontal);
            if (!clear(from, friends, start, next)) return false;
            start = next;
            step *= drag;
            up = up * drag - gravity(projectile, mass, tick);
        }
        return false;
    }

    private static boolean clear(LatteActor body, List<AxisAlignedBB> friends, Vec3 start, Vec3 end) {
        for (AxisAlignedBB box : friends)
            if (box.isVecInside(start) || box.calculateIntercept(start, end) != null) return false;
        // Vanilla's block trace advances the start vector in place.
        Vec3 copy = Vec3.createVectorHelper(start.xCoord, start.yCoord, start.zCoord);
        return body.worldObj.func_147447_a(copy, end, false, true, false) == null;
    }

    private static double distanceSq(AxisAlignedBB box, Vec3 at) {
        double x = Math.max(0, Math.max(box.minX - at.xCoord, at.xCoord - box.maxX));
        double y = Math.max(0, Math.max(box.minY - at.yCoord, at.yCoord - box.maxY));
        double z = Math.max(0, Math.max(box.minZ - at.zCoord, at.zCoord - box.maxZ));
        return x * x + y * y + z * z;
    }

    static double drag(Kind projectile) {
        return projectile == Kind.STAR ? .85 : projectile == Kind.QLZ || projectile == Kind.NODE ? 1 : .99;
    }

    static double gravity(Kind projectile, double mass, int tick) {
        return switch (projectile) {
            case SHAFT, BOLT -> mass / 36;
            case SPEAR -> .07;
            case STAR -> tick / 8 * .018;
            case QLZ -> .035;
            case NODE -> mass;
            default -> .05;
        };
    }
}

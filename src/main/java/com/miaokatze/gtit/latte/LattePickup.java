// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.List;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;

import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;
import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetDriver;

import cpw.mods.fml.common.eventhandler.Event.Result;

/** The companion picks up unclaimed drops at her feet. She never pulls items across the world to her owner. */
final class LattePickup {

    private static final int PERIOD = 10;
    private static final int BACKOFF = 40;
    private static final int MAX_CHECKS = 32;
    private static final int MAX_TRANSFERS = 4;
    private static final double MAGNET_RANGE = 4;

    private LattePickup() {}

    static void tick(LatteSession s) {
        if (!s.bond.pickup || s.owner.ticksExisted % PERIOD != 0 || !s.canManage() || LatteContainer.holdingFromPack(s))
            return;
        LattePack pack = s.bond.pack;
        long now = s.now();
        if (now < pack.nextPickup) return;
        pack.nextPickup = now + PERIOD;
        double radius = radius(s);
        int limit = s.bond.charm(LatteCharm.Kind.POUCH) ? MAX_TRANSFERS * 2 : MAX_TRANSFERS;
        @SuppressWarnings("unchecked")
        List<EntityItem> drops = s.body.worldObj
            .getEntitiesWithinAABB(EntityItem.class, s.body.boundingBox.expand(radius, 1, radius));
        if (drops.isEmpty()) return;
        int moved = 0;
        int checked = Math.min(drops.size(), MAX_CHECKS);
        for (int i = 0; i < checked && moved < limit; i++) {
            pack.scanStart %= drops.size();
            EntityItem drop = drops.get(pack.scanStart++);
            if (drop == null || !drop.isEntityAlive()) continue;
            // EntityItem.getEntityItem substitutes stone for a missing stack. Never mint that fallback.
            ItemStack stack = drop.getDataWatcher()
                .getWatchableObjectItemStack(10);
            if (!wanted(pack, stack) || pack.deposit(stack, true) <= 0 || !eligible(s, drop, radius)) continue;
            EntityItemPickupEvent event = new EntityItemPickupEvent(s.owner, drop);
            if (MinecraftForge.EVENT_BUS.post(event) || event.getResult() != Result.DEFAULT) continue;
            // Other mods can claim, teleport, consume or replace the drop from inside the callback.
            if (!s.bond.pickup || LatteService.session(s.owner) != s
                || !s.canManage()
                || LatteContainer.holdingFromPack(s)) return;
            if (!eligible(s, drop, radius(s)) || !wanted(pack, stack)
                || drop.getDataWatcher()
                    .getWatchableObjectItemStack(10) != stack)
                continue;
            int count = pack.deposit(stack, false);
            if (count <= 0) continue;
            stack.stackSize -= count;
            if (stack.stackSize == 0) {
                try {
                    s.body.onItemPickup(drop, count);
                } finally {
                    drop.setDead();
                }
            } else {
                drop.setEntityItemStack(stack);
            }
            moved++;
        }
        if (moved == 0) pack.nextPickup = now + BACKOFF;
    }

    static boolean wanted(LattePack pack, ItemStack stack) {
        if (stack == null || stack.stackSize <= 0 || stack.getItem() == null) return false;
        if (!pack.hasCharm(LatteCharm.Kind.BASKET, -1)) return true;
        int end = LattePack.CARGO + pack.capacity();
        for (int i = LattePack.CARGO; i < end; i++) {
            ItemStack sample = pack.getStackInSlot(i);
            if (sample != null && sample.stackSize > 0
                && sample.isItemEqual(stack)
                && ItemStack.areItemStackTagsEqual(sample, stack)) return true;
        }
        return false;
    }

    private static double radius(LatteSession s) {
        return s.bond.charm(LatteCharm.Kind.MAGNET) ? MAGNET_RANGE : 2.5;
    }

    private static boolean eligible(LatteSession s, EntityItem drop, double radius) {
        if (!drop.isEntityAlive() || drop.worldObj != s.body.worldObj
            || drop.delayBeforeCanPickup > 0
            || drop.getDistanceSqToEntity(s.body) > radius * radius
            || drop.func_145800_j() != null
            || PocketMagnetDriver.isProtectedEntity(drop)
            || PocketMagnetClaims.isClaimed(drop.getEntityId())) return false;
        String owner = drop.func_145798_i();
        if (owner != null && !owner.equals(s.owner.getCommandSenderName())) return false;
        return nearest(s.owner, drop, drop.worldObj.playerEntities) && reachable(s.body, drop, radius == MAGNET_RANGE);
    }

    static boolean nearest(EntityPlayer owner, EntityItem drop, List<?> players) {
        double distance = owner.getDistanceSqToEntity(drop);
        for (Object o : players) {
            if (o instanceof EntityPlayer other && other != owner
                && other.isEntityAlive()
                && other.getDistanceSqToEntity(drop) <= distance) return false;
        }
        return true;
    }

    /** A magnet may reach through one thin wall. Trace afresh in both directions as World advances the origin. */
    private static boolean reachable(LatteActor body, EntityItem drop, boolean magnet) {
        double y = body.boundingBox.minY + body.height * .5;
        double itemY = drop.boundingBox.minY + drop.height * .5;
        Vec3 start = Vec3.createVectorHelper(body.posX, y, body.posZ);
        Vec3 end = Vec3.createVectorHelper(drop.posX, itemY, drop.posZ);
        MovingObjectPosition near = body.worldObj.func_147447_a(start, end, false, true, false);
        if (near == null) return true;
        if (!magnet) return false;
        MovingObjectPosition far = body.worldObj
            .func_147447_a(end, Vec3.createVectorHelper(body.posX, y, body.posZ), false, true, false);
        return far != null && near.blockX == far.blockX && near.blockY == far.blockY && near.blockZ == far.blockZ;
    }
}

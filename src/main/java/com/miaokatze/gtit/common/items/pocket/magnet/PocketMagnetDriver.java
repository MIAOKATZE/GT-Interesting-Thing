// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.magnet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketItemExit;
import com.miaokatze.gtit.common.items.pocket.PocketMagnetFilter;
import com.miaokatze.gtit.common.items.pocket.PocketSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;

public final class PocketMagnetDriver {

    private static final int SCAN_PERIOD_TICKS = 5;

    private static final int HOVER_TICKS = 2;

    private static final double SCAN_RANGE = 8.0;

    private static final int PICKUP_HOLD_TICKS = 20;

    private static final int FULL_BACKOFF_SCANS = 8;

    private static final int MAX_PULL_PER_SCAN = 32;

    private static final double BELT_DROP_FROM_EYES = 0.62;

    private static final String PULL_SOUND = "random.orb";

    private static final float PULL_SOUND_VOLUME = 0.1F;

    private static final String[] PROTECTED_ENTITY_CLASSES = { "appeng.entity.EntityGrowingCrystal",
        "appeng.entity.EntityChargedQuartz", "appeng.entity.EntitySingularity", "appeng.entity.EntityFloatingItem" };

    private static final ArrayList<PocketMagnetClaims.Claim> RIPED = new ArrayList<>();

    private PocketMagnetDriver() {}

    public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {
        if (world.isRemote || player == null || stack == null) {
            return;
        }
        if (!PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.MAGNET)) {
            return;
        }
        final UUID owner = ownerId(player);
        if (owner == null || !PocketSessions.mayTickCarrier(owner, stack)) {
            return;
        }
        settleClaimed(stack, world, player, owner);
        if (player.ticksExisted % SCAN_PERIOD_TICKS != 0) {
            return;
        }
        if (PocketMagnetClaims.isScanCooling(owner)) {
            return;
        }
        @SuppressWarnings("unchecked")
        final List<EntityItem> nearby = world
            .getEntitiesWithinAABB(EntityItem.class, player.boundingBox.expand(SCAN_RANGE, SCAN_RANGE, SCAN_RANGE));
        if (nearby == null || nearby.isEmpty()) {
            return;
        }
        PocketMagnetFilter filter = PocketMagnetFilter.readFrom(stack.getTagCompound());
        if (filter.readDropped() > 0) return;
        PocketMagnetFilter.ScanGate gate = filter.newScanGate();
        final boolean soloWorld = world.playerEntities.size() < 2;
        final double beltY = player.posY + player.getEyeHeight() - BELT_DROP_FROM_EYES;
        int pulled = 0;
        for (EntityItem drop : nearby) {
            if (pulled >= MAX_PULL_PER_SCAN) {
                break;
            }
            if (drop == null || !drop.isEntityAlive() || drop.delayBeforeCanPickup > 0) {
                continue;
            }
            if (isProtectedEntity(drop)) {
                continue;
            }
            if (PocketMagnetClaims.isClaimed(drop.getEntityId())) {
                continue;
            }
            final ItemStack content = drop.getEntityItem();
            if (content == null || content.stackSize <= 0) {
                continue;
            }
            if (!gate.allows(Item.getIdFromItem(content.getItem()), content.getItemDamage())) {
                continue;
            }
            if (!soloWorld && world.getClosestPlayerToEntity(drop, SCAN_RANGE) != player) {
                continue;
            }
            // Reserve before touching the entity. At the per-player limit no unclaimed drops move.
            if (!PocketMagnetClaims.claim(owner, drop.getEntityId(), stack, HOVER_TICKS, gate.target())) break;
            drop.motionX = 0.0D;
            drop.motionY = 0.0D;
            drop.motionZ = 0.0D;
            drop.delayBeforeCanPickup = PICKUP_HOLD_TICKS;
            drop.setPosition(
                player.posX - 0.2D + world.rand.nextDouble() * 0.4D,
                beltY,
                player.posZ - 0.2D + world.rand.nextDouble() * 0.4D);
            pulled++;
        }
        if (pulled > 0) {
            world.playSoundAtEntity(player, PULL_SOUND, PULL_SOUND_VOLUME, pullPitch(world));
        }
    }

    private static void settleClaimed(ItemStack stack, World world, EntityPlayer player, UUID owner) {
        RIPED.clear();
        if (PocketMagnetClaims.ripeClaims(owner, stack, RIPED) == 0) {
            return;
        }
        final NBTTagCompound root = stack.getTagCompound();
        final PocketSession session = PocketSessions.peek(owner);
        final boolean viaSession = session != null && session.carrierStack() == stack;
        if (!viaSession && !PocketSessions.mayWriteIndependently(owner, stack)) return;
        if (root == null && !viaSession) {
            releaseAll(owner);
            return;
        }
        PocketInventory oneshot = null;
        boolean landed = false;
        for (int i = 0, n = RIPED.size(); i < n; i++) {
            final PocketMagnetClaims.Claim claim = RIPED.get(i);
            final int entityId = claim.entityId();
            final Entity entity = world.getEntityByID(entityId);
            if (!(entity instanceof EntityItem) || !entity.isEntityAlive()) {
                PocketMagnetClaims.release(owner, entityId);
                continue;
            }
            final EntityItem drop = (EntityItem) entity;
            final ItemStack content = drop.getEntityItem();
            if (content == null || content.stackSize <= 0) {
                PocketMagnetClaims.release(owner, entityId);
                continue;
            }
            if (!viaSession && oneshot == null) {
                oneshot = PocketInventory.tryReadFrom(root);
                if (oneshot == null) {
                    releaseAll(owner);
                    return;
                }
            }
            final int want = content.stackSize;
            int moved = deliver(content, claim.destination(), player, viaSession ? session : null, oneshot);
            PocketMagnetClaims.release(owner, entityId);
            if (moved <= 0) {
                PocketMagnetClaims.noteScanBackoff(owner, FULL_BACKOFF_SCANS);
                continue;
            }
            PocketMagnetClaims.noteProductive(owner);
            if (moved < want) {
                content.stackSize = want - moved;
                drop.delayBeforeCanPickup = PICKUP_HOLD_TICKS;
            } else {
                player.onItemPickup(drop, moved);
                drop.setDead();
            }
            landed = true;
        }
        if (!landed) return;
        if (oneshot != null && oneshot.isDirty()) oneshot.persistTo(stack);
        world.playSoundAtEntity(player, PULL_SOUND, PULL_SOUND_VOLUME, pullPitch(world));
    }

    /** Count receipts against a copy. The caller alone owns the entity and its remaining count. */
    public static int deliver(ItemStack source, PocketMagnetFilter.Target target, EntityPlayer player,
        PocketSession session, PocketInventory inventory) {
        if (source == null || source.stackSize <= 0 || (session == null && inventory == null)) return 0;
        ItemStack remaining = source.copy();
        if (target == PocketMagnetFilter.Target.PLAYER) giveToPlayer(player, remaining);
        if (remaining.stackSize > 0) {
            if (session != null) return source.stackSize - remaining.stackSize + session.depositItem(remaining);
            remaining.stackSize -= inventory.depositIntoStorage(remaining);
            if (target == PocketMagnetFilter.Target.POCKET) giveToPlayer(player, remaining);
        }
        return source.stackSize - remaining.stackSize;
    }

    private static void giveToPlayer(EntityPlayer player, ItemStack remaining) {
        int limit = Math.max(1, remaining.getMaxStackSize());
        while (remaining.stackSize > 0) {
            ItemStack chunk = remaining.copy();
            int requested = Math.min(limit, remaining.stackSize);
            chunk.stackSize = requested;
            int moved = PocketItemExit.giveIntoInventory(player, chunk);
            remaining.stackSize -= moved;
            if (moved < requested) break;
        }
    }

    private static void releaseAll(UUID owner) {
        for (int i = 0, n = RIPED.size(); i < n; i++) {
            PocketMagnetClaims.release(
                owner,
                RIPED.get(i)
                    .entityId());
        }
    }

    private static float pullPitch(World world) {
        return 1.0F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.2F;
    }

    public static boolean isProtectedEntity(Entity entity) {
        return entity != null && isProtectedClass(entity.getClass());
    }

    public static boolean isProtectedClass(Class<?> clazz) {
        for (Class<?> cursor = clazz; cursor != null && cursor != Entity.class; cursor = cursor.getSuperclass()) {
            if (isProtectedClassName(cursor.getName())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isProtectedClassName(String className) {
        if (className == null) {
            return false;
        }
        for (String protectedClass : PROTECTED_ENTITY_CLASSES) {
            if (protectedClass.equals(className)) {
                return true;
            }
        }
        return false;
    }

    public static String[] protectedEntityClasses() {
        return PROTECTED_ENTITY_CLASSES.clone();
    }

    private static UUID ownerId(EntityPlayer player) {
        return player.getGameProfile() == null ? null
            : player.getGameProfile()
                .getId();
    }
}

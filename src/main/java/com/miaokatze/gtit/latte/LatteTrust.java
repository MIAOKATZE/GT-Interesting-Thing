// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;
import net.minecraft.util.Vec3;

/** Evidence of a shared fight. Called only on real hits, never by a background proximity scan. */
final class LatteTrust {

    private static final int GRACE = 6 * 20;
    private static final int ENGAGED = 12 * 20; // Same inactivity window as LatteSession's threat.
    private int hits;
    private long first;
    private long lastEvent = -1;
    private long injuredUntil = -1;
    private long helpUntil = -1;
    private int opponent;
    private int supported;
    private int fought;
    private long foughtUntil = -1;
    private boolean penalized;
    private float lastYaw;
    private float lastPitch;

    /** A teammate taking over can excuse an absence, but can never earn the owner's shared-fight memory. */
    static boolean teamAid(EntityPlayerMP owner, EntityLivingBase foe) {
        return foe.getAITarget() instanceof EntityPlayerMP ally && ally != owner
            && owner.isOnSameTeam(ally)
            && ally.worldObj == owner.worldObj
            && ally.isEntityAlive()
            && foe.ticksExisted - foe.func_142015_aE() <= GRACE;
    }

    /** Only the negative outcome requires a clear view and an opportunity to respond. */
    static boolean witnessed(EntityPlayerMP owner, LatteActor body, EntityLivingBase foe) {
        if (owner == null || body == null
            || foe == null
            || owner.worldObj == null
            || owner.worldObj != body.worldObj
            || owner.worldObj != foe.worldObj
            || !owner.isEntityAlive()
            || !body.isEntityAlive()
            || !foe.isEntityAlive()
            || owner.isPlayerSleeping()
            || owner.isUsingItem()
            || owner.isSwingInProgress
            || owner.hurtTime > 0
            || owner.fishEntity != null
            || owner.isPotionActive(Potion.blindness)
            || owner.openContainer != owner.inventoryContainer) return false;
        Vec3 look = owner.getLook(1F);
        return visible(owner, look, body) && visible(owner, look, foe);
    }

    private static boolean visible(EntityPlayerMP owner, Vec3 look, EntityLivingBase target) {
        return !target.isInvisible()
            && inView(
                look,
                owner.getDistanceSqToEntity(target),
                target.posX - owner.posX,
                target.posY + target.getEyeHeight() - owner.posY - owner.getEyeHeight(),
                target.posZ - owner.posZ)
            && owner.canEntityBeSeen(target);
    }

    /** A conservative 45-degree half-angle, including pitch. The server cannot know the client's exact FOV. */
    static boolean inView(Vec3 look, double distanceSq, double dx, double dy, double dz) {
        if (look == null || !(distanceSq > 0 && distanceSq <= 144)) return false;
        double forward = look.xCoord * dx + look.yCoord * dy + look.zCoord * dz;
        double lengthSq = look.xCoord * look.xCoord + look.yCoord * look.yCoord + look.zCoord * look.zCoord;
        return forward > 0 && Double.isFinite(forward)
            && 2 * forward * forward >= (dx * dx + dy * dy + dz * dz) * lengthSq;
    }

    void reset() {
        hits = 0;
        lastEvent = -1;
        injuredUntil = -1;
        helpUntil = -1;
        foughtUntil = -1;
        penalized = false;
    }

    private void engage(long time) {
        if (time < lastEvent || time - lastEvent > ENGAGED) reset();
        lastEvent = time;
    }

    // Helping within the grace window counts even when the first shot was the owner's.
    int assist(int target, long time) {
        engage(time);
        supported = target;
        helpUntil = time + GRACE;
        boolean together = opponent == target && time <= injuredUntil || fought == target && time <= foughtUntil;
        hits = 0;
        injuredUntil = -1;
        return together ? 1 : 0;
    }

    boolean struck(int target, long time) {
        engage(time);
        fought = target;
        foughtUntil = time + GRACE;
        return time <= helpUntil && target == supported;
    }

    /**
     * Inventory, NEI and chat may all leave the vanilla inventory container open. A fixed gaze alone proves nothing.
     */
    int injured(int target, long time, boolean witnessed, float yaw, float pitch) {
        double turn = Math.abs(Math.IEEEremainder(yaw - lastYaw, 360));
        boolean tracked = turn >= 1 || Math.abs(pitch - lastPitch) >= 1;
        lastYaw = yaw;
        lastPitch = pitch;
        if (!tracked) hits = 0;
        return injured(target, time, witnessed && Float.isFinite(yaw) && Float.isFinite(pitch));
    }

    int injured(int target, long time, boolean witnessed) {
        engage(time);
        boolean consecutive = hits > 0 && opponent == target && time <= injuredUntil;
        // A timely counterattack still counts after she was hit out of view or the fight already cost one point.
        opponent = target;
        injuredUntil = time + GRACE;
        if (time <= helpUntil) return target == supported ? 1 : 0;
        if (!witnessed || penalized) {
            hits = 0;
            return 0;
        }
        if (!consecutive) {
            first = time;
            hits = 0;
        }
        if (++hits < 3 || time - first < GRACE) return 0;
        penalized = true;
        hits = 0;
        return -1;
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.stats.StatisticsFile;
import net.minecraftforge.common.FishingHooks.FishableCategory;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;

/** Watch a real float, then read Forge's catch counters once on retrieval. No loot or fishing RNG is touched. */
final class LatteFishing {

    private int watched = -1;
    private int fish, treasure, junk;
    private long celebrateAt;
    private long seen;

    boolean watching() {
        return watched != -1;
    }

    /** A live bobber can dip out of view during a bite. Keep listening for one second at most. */
    boolean attentive(long time) {
        return watching() && time >= seen && time - seen <= 20;
    }

    void clear() {
        watched = -1;
    }

    boolean watch(LatteSession s, long time, double distance) {
        EntityPlayerMP owner = s.owner;
        EntityFishHook hook = owner.fishEntity;
        if (watching() && (hook == null || hook.isDead || hook.getEntityId() != watched)) {
            boolean recent = attentive(time);
            clear();
            s.finishWatching(time);
            if (recent && distance <= 36 && s.together() && s.poseRemaining() == 0) landed(s, time);
        }
        if (hook == null) return false;
        if (!visible(owner, s.body, hook, distance)) {
            // A bobber briefly dips out of view on a bite. Never treat a cast at another entity as a catch.
            if (hook.field_146043_c != null || distance > 36 || time - seen > 20) clear();
            s.finishWatching(time);
            return false;
        }
        seen = time;
        if (s.poseRemaining() != 0 && s.body.pose() != LattePose.FISH) return false;
        s.watchFloat();
        s.body.getLookHelper()
            .setLookPositionWithEntity(hook, 18, 15);
        if (!s.bond.stay) s.body.faceEntity(hook, 18, 15);
        if (!watching()) {
            watched = hook.getEntityId();
            StatisticsFile stats = owner.func_147099_x();
            fish = read(stats, FishableCategory.FISH);
            treasure = read(stats, FishableCategory.TREASURE);
            junk = read(stats, FishableCategory.JUNK);
            if (!s.bond.stay) s.act(LattePose.FISH, 64, Cue.SYNC);
        }
        return true;
    }

    private static boolean visible(EntityPlayerMP owner, LatteActor body, EntityFishHook hook, double distance) {
        return !hook.isDead && hook.worldObj == body.worldObj
            && hook.worldObj == owner.worldObj
            && hook.field_146042_b == owner
            && hook.worldObj.getEntityByID(hook.getEntityId()) == hook
            && hook.field_146043_c == null
            && distance <= 36
            && body.onGround
            && !body.isInWater()
            && owner.getHeldItem() != null
            && owner.getHeldItem()
                .getItem() instanceof ItemFishingRod
            && hook.getDistanceSqToEntity(owner) <= 1024
            && hook.worldObj.isAABBInMaterial(hook.boundingBox, Material.water)
            && body.canEntityBeSeen(hook);
    }

    private static int read(StatisticsFile stats, FishableCategory kind) {
        return stats == null ? -1 : stats.writeStat(kind.stat);
    }

    static Topic catchType(int fish, int nowFish, int treasure, int nowTreasure, int junk, int nowJunk) {
        if (fish < 0 || treasure < 0 || junk < 0) return Topic.NONE;
        if (nowFish > fish) return Topic.CATCH;
        if (nowTreasure > treasure || nowJunk > junk) return Topic.FIND;
        return Topic.NONE;
    }

    private void landed(LatteSession s, long time) {
        StatisticsFile stats = s.owner.func_147099_x();
        Topic result = catchType(
            fish,
            read(stats, FishableCategory.FISH),
            treasure,
            read(stats, FishableCategory.TREASURE),
            junk,
            read(stats, FishableCategory.JUNK));
        if (result == Topic.NONE) return;
        s.conversation.remember(result, time);
        s.remember(LatteGrowth.CATCH);
        if (time < celebrateAt) return;
        celebrateAt = time + 30 * 20;
        LatteSession.face(s.body, s.owner);
        if (s.bond.stay) s.act(LattePose.TALK, 36, Cue.SYNC);
        else if (result == Topic.CATCH) s.act(LattePose.WIN, 40, Cue.SYNC);
        else s.act(LattePose.LISTEN, 20, Cue.SYNC);
    }
}

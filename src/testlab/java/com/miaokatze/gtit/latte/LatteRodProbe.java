// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.lang.reflect.Field;

import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.init.Items;

import com.miaokatze.gtit.testlab.ProbeContext;

import cpw.mods.fml.relauncher.ReflectionHelper;

/** The two playthroughs use the same actual rod and an independent observer of the first four ticks. */
final class LatteRodProbe {

    private static final Field CATCHABLE = ReflectionHelper.findField(EntityFishHook.class, "field_146045_ax");

    final StringBuilder trace = new StringBuilder();
    long castAt;
    boolean sampledGround, sampledPool;

    void cast(ProbeContext c, LatteSession s, int x, double y, int z) {
        EntityPlayerMP p = s.owner;
        if (p.fishEntity != null) throw new AssertionError("Previous fishing hook remained");
        Items.fishing_rod.onItemRightClick(p.getHeldItem(), p.worldObj, p);
        EntityFishHook hook = p.fishEntity;
        if (hook == null || hook.isDead) throw new AssertionError("No live fishing hook");
        c.onCleanup(hook::setDead);
        // Only the aim is fixed. Water, movement, bite and catch statistics come from the game.
        hook.setPosition(x + .5, y - .12, z + .5);
        hook.motionX = hook.motionY = hook.motionZ = 0;
        castAt = s.now();
        sampledGround = sampledPool = false;
        trace.setLength(0);
    }

    /** Read-only observer of the vanilla catch window. Neither timing, the loot table nor counters are set here. */
    static boolean biting(EntityFishHook hook) {
        try {
            return CATCHABLE.getInt(hook) > 0;
        } catch (IllegalAccessException failure) {
            throw new AssertionError("Cannot read the vanilla catch window", failure);
        }
    }

    void sample(LatteSession s, long time) {
        EntityPlayerMP p = s.owner;
        var hook = p.fishEntity;
        boolean polling = (time & 3) == 0;
        trace.append(" t+")
            .append(time - castAt)
            .append(polling ? "*" : "")
            .append(" ground=")
            .append(s.body.onGround)
            .append(" left=")
            .append(s.poseRemaining())
            .append(" pose=")
            .append(s.body.pose());
        if (hook == null) {
            trace.append(" gone");
            return;
        }
        boolean wet = hook.worldObj.isAABBInMaterial(hook.boundingBox, Material.water);
        boolean visible = s.body.canEntityBeSeen(hook);
        boolean live = !hook.isDead && hook.field_146042_b == p
            && hook.worldObj.getEntityByID(hook.getEntityId()) == hook
            && hook.field_146043_c == null;
        boolean ready = !s.bond.stay && !s.busy()
            && !s.body.isInWater()
            && s.body.getDistanceSqToEntity(p) <= 36
            && s.poseRemaining() == 0;
        trace.append(" wet=")
            .append(wet)
            .append(" visible=")
            .append(visible)
            .append(" live=")
            .append(live)
            .append(" ready=")
            .append(ready)
            .append(" xyz=")
            .append(hook.posX)
            .append(',')
            .append(hook.posY)
            .append(',')
            .append(hook.posZ);
        if (polling) {
            sampledGround = s.body.onGround;
            sampledPool = wet && visible && live && ready;
        }
    }
}

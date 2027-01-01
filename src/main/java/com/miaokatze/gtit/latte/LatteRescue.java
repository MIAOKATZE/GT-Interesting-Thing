// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import com.miaokatze.gtit.latte.LatteCharm.Kind;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

/** The owner survives immediately. A single physical landing follows on the server's pose clock. */
final class LatteRescue {

    private static final int RADIUS = 4;

    private LatteRescue() {}

    static void protect(EntityPlayerMP owner, Bond bond) {
        // 1.7.10's field_76434_w is Health Boost. Absorption is a different effect.
        grant(owner, Potion.field_76434_w, 1200, 4);
        grant(owner, Potion.regeneration, 1200, 4);
        grant(owner, Potion.damageBoost, 1200, 4);
        grant(owner, Potion.resistance, bond.growth.protectionTicks() + (bond.charm(Kind.KNOT) ? 40 : 0), 4);
        owner.setHealth(Math.max(1, owner.getMaxHealth() * (bond.charm(Kind.STAR) ? .50F : .30F)));
        owner.deathTime = 0;
        owner.hurtResistantTime = 40;
        owner.extinguish();
        owner.fallDistance = 0;
        owner.motionY = Math.max(0, owner.motionY);
        if (bond.charm(Kind.DEW)) {
            owner.removePotionEffect(Potion.poison.id);
            owner.removePotionEffect(Potion.wither.id);
            owner.removePotionEffect(Potion.blindness.id);
        }
        if (bond.charm(Kind.PEARL)) {
            grant(owner, Potion.waterBreathing, 900, 0);
            grant(owner, Potion.nightVision, 900, 0);
        }
    }

    static boolean improves(PotionEffect current, int duration, int amplifier) {
        return current == null || current.getAmplifier() < amplifier
            || current.getAmplifier() == amplifier && current.getDuration() < duration;
    }

    private static void grant(EntityPlayerMP owner, Potion effect, int duration, int amplifier) {
        // Avoid even re-applying attribute modifiers for a stronger or longer existing buff.
        if (improves(owner.getActivePotionEffect(effect), duration, amplifier))
            owner.addPotionEffect(new PotionEffect(effect.id, duration, amplifier));
    }

    static void face(LatteActor body, EntityLivingBase target) {
        body.faceEntity(target, 180, 90);
        body.rotationYawHead = body.renderYawOffset = body.rotationYaw;
        body.getLookHelper()
            .setLookPositionWithEntity(target, 180, 90);
    }

    static void faceOut(LatteActor body, EntityPlayerMP owner, EntityLivingBase foe) {
        double x = body.posX - owner.posX;
        double z = body.posZ - owner.posZ;
        if ((foe.posX - body.posX) * x + (foe.posZ - body.posZ) * z >= 0) {
            body.faceEntity(foe, 180, 90);
        } else {
            body.rotationYaw = (float) Math.toDegrees(Math.atan2(-x, z));
            body.rotationPitch = 0;
        }
        body.rotationYawHead = body.renderYawOffset = body.rotationYaw;
    }

    private static boolean attacking(EntityLiving mob, LatteSession s) {
        EntityLivingBase target = mob.getAttackTarget();
        if (target == s.owner || target == s.body) return true;
        // Old hostile AI stores its pursuit separately. Animals also use this slot to follow food.
        return mob instanceof IMob && mob instanceof EntityCreature creature
            && (creature.getEntityToAttack() == s.owner || creature.getEntityToAttack() == s.body);
    }

    /** Two local observations per rescue. No proximity targeting or forced changes to other mobs' AI. */
    static void survey(LatteSession s, long time, boolean landing) {
        LatteActor body = s.body;
        if (s.bond.wardDisabled || !s.together() || LatteSession.missing(body) || s.bond.stay || s.growth.trial.busy())
            return;
        int range = s.bond.charm(Kind.LENS) ? 24 : 18;
        var area = body.boundingBox.func_111270_a(s.owner.boundingBox)
            .expand(range, range, range);
        EntityLivingBase nearest = null;
        for (Object entry : body.worldObj.getEntitiesWithinAABB(EntityLiving.class, area)) {
            if (!(entry instanceof EntityLiving mob)) continue;
            boolean aiming = attacking(mob, s);
            if ((!aiming && !s.combat.attackedPair(mob, time)) || !s.combat.candidate(mob)) continue;
            if (aiming && LatteCombat.nearer(s.owner, mob, nearest)) nearest = mob;
            if (!landing) continue;
            boolean close = s.owner.getDistanceSqToEntity(mob) <= RADIUS * RADIUS;
            if ((!close && body.getDistanceSqToEntity(mob) > RADIUS * RADIUS) || !body.canEntityBeSeen(mob)) continue;
            // A creature between the pair is pushed away from the owner, never into them.
            EntityLivingBase center = close ? s.owner : body;
            double dx = center.posX - mob.posX;
            double dz = center.posZ - mob.posZ;
            // Vanilla normalizes this vector. An overlapping entity needs a nonzero direction too.
            if (dx * dx + dz * dz < 1e-6) {
                dx = -Math.sin(Math.toRadians(body.rotationYaw));
                dz = Math.cos(Math.toRadians(body.rotationYaw));
            }
            mob.knockBack(body, 1, dx, dz);
        }
        if (nearest != null) s.combat.offer(nearest, LatteCombat.GUARD, time, 20);
    }
}

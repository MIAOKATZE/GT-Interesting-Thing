// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteLedger.Bond;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.miaokatzecore.testlab.LabWorldPolicy;

/** Uses the same disconnected test owner and leased platform as native-latte. */
final class LatteRescueProbe {

    private final ProbeContext c;
    private final LatteSession s;
    private final long start;
    private final EntityZombie foe;
    private final float health;
    private EntityCow cow, rear, between;
    private EntityWolf pet;

    static void seat(ProbeContext c, LatteSession s) {
        s.owner.setPosition(c.x(5) + .5, c.y(2), c.z(3) + .5);
        if (!s.appear(c.world(), c.x(3) + .5, c.y(2), c.z(3) + .5)) throw new AssertionError("No seat");
        s.body.onGround = true;
        s.actions.run(Action.STAY);
        if (!s.bond.stay || !s.canManage()) throw new AssertionError("Owner cannot manage this seat");
    }

    static void away(ProbeContext c, LatteSession s) {
        s.owner.setPosition(c.x(14) + .5, c.y(2), c.z(13) + .5);
        s.owner.rotationYaw = 90;
        if (!s.canRescue(s.now())) throw new AssertionError("Rescue requires a remote, available seat");
    }

    private static boolean effect(EntityPlayerMP p, Potion potion, int ticks, int amplifier) {
        PotionEffect active = p.getActivePotionEffect(potion);
        return active != null && active.getDuration() == ticks && active.getAmplifier() == amplifier;
    }

    static void effects(ProbeContext c, LatteSession s) {
        EntityPlayerMP p = s.owner;
        c.check(
            "rescue-effects",
            p.getHealth() == p.getMaxHealth() * .5F && effect(p, Potion.field_76434_w, 1200, 4)
                && effect(p, Potion.regeneration, 1200, 4)
                && effect(p, Potion.damageBoost, 1200, 4)
                && effect(p, Potion.resistance, 200 + s.growth.guard / 5, 4)
                && !p.isPotionActive(Potion.field_76444_x)
                && !p.isPotionActive(Potion.fireResistance),
            "Star HP=" + p.getHealth() + "/" + p.getMaxHealth() + ", effects=" + p.getActivePotionEffects());
        Bond extra = new LatteLedger("rescue").adopt(s.bond.owner);
        extra.growth.guard = 100;
        extra.pack.set(LattePack.charmSlot(0), c.mark(GTITItemList.LatteKnot.get(1)));
        extra.pack.set(LattePack.charmSlot(1), c.mark(GTITItemList.LatteDew.get(1)));
        extra.pack.set(LattePack.charmSlot(2), c.mark(GTITItemList.LattePearl.get(1)));
        for (Potion bad : new Potion[] { Potion.poison, Potion.wither, Potion.blindness })
            p.addPotionEffect(new PotionEffect(bad.id, 100));
        p.addPotionEffect(new PotionEffect(Potion.damageBoost.id, 123, 5));
        p.addPotionEffect(new PotionEffect(Potion.regeneration.id, 1500, 4));
        p.addPotionEffect(new PotionEffect(Potion.fireResistance.id, 100, 0));
        LatteRescue.protect(p, extra);
        c.check(
            "rescue-charms",
            p.getHealth() == p.getMaxHealth() * .3F && effect(p, Potion.resistance, 260, 4)
                && effect(p, Potion.waterBreathing, 900, 0)
                && effect(p, Potion.nightVision, 900, 0)
                && !p.isPotionActive(Potion.poison)
                && !p.isPotionActive(Potion.wither)
                && !p.isPotionActive(Potion.blindness),
            "Knot, Dew and Pearl with full guard, no Star, effects=" + p.getActivePotionEffects());
        c.check(
            "rescue-stronger-effects",
            effect(p, Potion.damageBoost, 123, 5) && effect(p, Potion.regeneration, 1500, 4)
                && effect(p, Potion.fireResistance, 100, 0),
            "Stronger, longer and unrelated native effects survived");
        for (Potion potion : new Potion[] { Potion.waterBreathing, Potion.nightVision, Potion.fireResistance })
            p.removePotionEffect(potion.id);
        clear(p);
    }

    private static void clear(EntityPlayerMP p) {
        for (Potion potion : new Potion[] { Potion.field_76434_w, Potion.regeneration, Potion.damageBoost,
            Potion.resistance }) p.removePotionEffect(potion.id);
        p.setHealth(p.getMaxHealth());
        p.hurtResistantTime = 0;
    }

    static void priority(ProbeContext c, LatteSession s) {
        EntityPlayerMP p = s.owner;
        long due = s.bond.rescue;
        s.bond.rescue = 0;
        seat(c, s);
        away(c, s);
        s.bond.rescue = due;
        c.check(
            "rescue-not-early",
            !s.rescue(DamageSource.fall) && !s.canRescue(due - 1) && s.canRescue(due),
            "Ready exactly at tick " + due + " even after a fresh stay order");
        s.bond.rescue = 0;
        EntityWolf wolf = new EntityWolf(c.world());
        EntityZombie other = new EntityZombie(c.world());
        try {
            wolf.setPosition(p.posX - 3, p.posY, p.posZ);
            other.setPosition(p.posX - 1, p.posY, p.posZ);
            p.setHealth(0);
            p.onDeath(DamageSource.causeMobDamage(wolf));
            c.check(
                "joins-fight",
                p.isEntityAlive() && s.threat == wolf && s.returning(),
                "The actual neutral attacker was selected for retaliation");
            s.defend(other);
            c.check(
                "rescue-neutral-priority",
                s.retaliating(wolf) && LatteWeapons.hostile(s, wolf) && s.handingTotem(s.now()),
                "A later monster cannot replace the actual attacker during landing");
            wolf.setTamed(true);
            c.check("rescue-no-pet", !LatteWeapons.hostile(s, wolf), "Newly tamed animals cease to be enemies");
        } finally {
            wolf.setDead();
            other.setDead();
            s.threat = null;
            s.actions.run(Action.FOLLOW);
            clear(p);
        }
    }

    LatteRescueProbe(ProbeContext context, LatteSession session) {
        c = context;
        s = session;
        start = s.now();
        LatteActor b = s.body;
        double yaw = Math.toRadians(b.rotationYaw);
        double look = (s.owner.posZ - b.posZ) * Math.cos(yaw) - (s.owner.posX - b.posX) * Math.sin(yaw);
        c.check(
            "rescue-landing",
            b.posZ < s.owner.posZ && look > 0
                && s.poseRemaining() == 26
                && s.posePhase() == 1
                && s.bond.rescue == start + 2400,
            "Front landing without Star, owner facing north, look=" + look + ", remaining=" + s.poseRemaining());
        // A nearby hostile makes contact during the descent. Never add it to world AI or let it drop loot.
        foe = new EntityZombie(c.world());
        foe.getEntityAttribute(SharedMonsterAttributes.maxHealth)
            .setBaseValue(200);
        foe.setHealth(foe.getMaxHealth());
        health = foe.getHealth();
        foe.setPosition(b.posX - 1.5, b.posY, b.posZ);
        b.hurtResistantTime = 0;
        if (!b.attackEntityFrom(DamageSource.causeMobDamage(foe), 1) || s.threat != foe)
            throw new AssertionError("No contact during descent");
        c.onCleanup(foe::setDead);
    }

    private void spawn(EntityLiving animal, double dx, double dz) {
        animal.setPosition(s.body.posX + dx, s.body.posY, s.body.posZ + dz);
        c.onCleanup(animal::setDead);
        LabWorldPolicy.withFixtureSpawns(
            () -> {
                if (!c.world()
                    .spawnEntityInWorld(animal)) throw new AssertionError("No landing witness at " + animal);
            });
    }

    void before(long time) {
        if (time == start + 6) {
            cow = new EntityCow(c.world());
            cow.getEntityAttribute(SharedMonsterAttributes.knockbackResistance)
                .setBaseValue(0);
            pet = new EntityWolf(c.world());
            pet.setTamed(true);
            spawn(cow, -1.5, 0);
            rear = new EntityCow(c.world());
            between = new EntityCow(c.world());
            rear.getEntityAttribute(SharedMonsterAttributes.knockbackResistance)
                .setBaseValue(0);
            between.getEntityAttribute(SharedMonsterAttributes.knockbackResistance)
                .setBaseValue(0);
            double dz = s.owner.posZ - s.body.posZ;
            spawn(rear, s.owner.posX - s.body.posX, dz + 2);
            spawn(between, (s.owner.posX - s.body.posX) * .5, dz * .5);
            spawn(pet, 0, -1.5);
        }
        if (time == start + 6 || time == start + 7) {
            cow.motionX = cow.motionY = cow.motionZ = 0;
            rear.motionX = rear.motionY = rear.motionZ = 0;
            between.motionX = between.motionY = between.motionZ = 0;
            pet.motionX = pet.motionY = pet.motionZ = 0;
        }
    }

    boolean after(long time) {
        long age = time - start;
        if (age < 26
            && (s.body.pose() != LattePose.RESCUE || s.poseRemaining() != 26 - age || foe.getHealth() != health))
            throw new AssertionError("Interrupted rescue at " + age);
        if (age == 6) {
            c.check(
                "rescue-owner-shelter",
                rear.getDistanceSqToEntity(s.body) > 16 && rear.getDistanceSqToEntity(s.owner) <= 16
                    && rear.motionZ > 0
                    && between.motionZ < 0,
                "Away from the owner, rear=" + rear.motionZ + ", between=" + between.motionZ);
            c.check(
                "rescue-knockback",
                cow.motionX < 0 && cow.motionY > 0
                    && cow.getHealth() == cow.getMaxHealth()
                    && pet.motionX == 0
                    && pet.motionY == 0
                    && pet.motionZ == 0
                    && !LatteWeapons.hostile(s, cow),
                "Cow velocity " + cow.motionX + ", " + cow.motionY + ", pet velocity " + pet.motionY);
        }
        if (age == 7) {
            c.check(
                "rescue-push-once",
                cow.motionX == 0 && cow.motionY == 0 && cow.motionZ == 0 && rear.motionY == 0 && between.motionY == 0,
                "No second impulse after landing");
            cow.setDead();
            rear.setDead();
            between.setDead();
            pet.setDead();
        }
        if (age == 25) c.check("rescue-kneel", s.handingTotem(time), "No interruption or attack throughout 26 ticks");
        if (age < 26) return false;
        c.check(
            "rescue-stand",
            age == 26 && !s.handingTotem(time) && s.body.pose() != LattePose.RESCUE && foe.getHealth() < health,
            "First counterattack at +" + age + ", target HP " + health + " -> " + foe.getHealth());
        foe.setDead();
        s.threat = null;
        clear(s.owner);
        return true;
    }

    /** Vanilla indirect damage is not difficulty-scaled, including on a peaceful test server. */
    static final class Guard {

        private final ProbeContext c;
        private final LatteSession s;
        private final EntityIronGolem foe;
        private float health;
        private double x, z;

        Guard(ProbeContext context, LatteSession session) {
            c = context;
            s = session;
            clear(s.owner);
            s.owner.setAbsorptionAmount(0);
            s.bond.rescue = 0;
            s.appear(c.world(), c.x(14) + .5, c.y(2), c.z(14) + .5);
            foe = new EntityIronGolem(c.world());
            foe.setPosition(s.owner.posX - 4, s.owner.posY, s.owner.posZ);
            c.onCleanup(foe::setDead);
            c.check(
                "follow-no-totem",
                !s.bond.stay && !s.rescue(DamageSource.causeMobDamage(foe)) && s.bond.rescue == 0,
                "Following never grants a second life");
            hit();
        }

        private void hit() {
            EntityPlayerMP p = s.owner;
            health = p.getHealth();
            p.hurtResistantTime = 0;
            EntityArrow arrow = new EntityArrow(c.world());
            arrow.shootingEntity = foe;
            try {
                p.attackEntityFrom(DamageSource.causeArrowDamage(arrow, foe), 3);
            } finally {
                arrow.setDead();
            }
        }

        void again() {
            EntityPlayerMP p = s.owner;
            x = s.body.posX;
            z = s.body.posZ;
            c.check(
                "follow-counter",
                p.getHealth() < health && s.retaliating(foe)
                    && foe.getHealth() < foe.getMaxHealth()
                    && x > foe.posX
                    && x < p.posX
                    && Math.sin(Math.toRadians(s.body.rotationYaw)) > .9
                    && s.body.pose() != LattePose.RESCUE
                    && !s.returning()
                    && s.bond.rescue == 0
                    && !p.isPotionActive(Potion.resistance)
                    && !p.isPotionActive(Potion.field_76434_w),
                "Interposed and countered in the first server update, owner HP=" + p
                    .getHealth() + ", target HP=" + foe.getHealth() + ", yaw=" + s.body.rotationYaw);
            p.setPosition(p.posX, p.posY, p.posZ - 3);
            hit();
        }

        void finish() {
            c.check(
                "follow-no-repeat",
                s.owner.getHealth() < health && s.retaliating(foe)
                    && s.body.getDistanceSq(x, s.body.posY, z) < .25
                    && s.bond.rescue == 0
                    && !s.returning(),
                "A continuing fight did not teleport her back to the moving owner");
            foe.setDead();
            s.threat = null;
            clear(s.owner);
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import org.junit.jupiter.api.Test;

class LatteVitalityPropertyTest {

    private static LatteActor actor(boolean offline) {
        var body = allocate(LatteActor.class);
        body.worldObj = allocate(WorldServer.class);
        body.posY = 64;
        var watcher = new DataWatcher(body);
        set(body, "dataWatcher", watcher);
        watcher.addObject(0, (byte) 0);
        body.entityInit();
        body.applyEntityAttributes();
        if (offline) body.guard = allocate(LatteGuard.class);
        else {
            body.session = allocate(LatteSession.class);
            body.session.body = body;
        }
        body.setHealth(body.getMaxHealth());
        return body;
    }

    @Property(tries = 160)
    void onlyRetirementEndsALiveProjection(@ForAll int bits, @ForAll boolean offline, @ForAll LatteGrowth.Form form) {
        LatteActor body = actor(offline);
        body.getDataWatcher()
            .updateObject(20, form.ordinal());
        assertTrue(body.isEntityInvulnerable());
        assertFalse(body.canAttackWithItem());
        for (float value : new float[] { Float.intBitsToFloat(bits), 0, Float.NaN, Float.NEGATIVE_INFINITY }) {
            body.setHealth(value);
            assertEquals(body.getMaxHealth(), body.getHealth());
            body.getDataWatcher()
                .updateObject(6, value);
            assertEquals(body.getMaxHealth(), body.getHealth());
            body.onDeath(DamageSource.generic);
            body.onDeathUpdate();
            body.setDead();
            assertTrue(body.isEntityAlive());
            assertEquals(0, body.deathTime);
        }
        body.retire();
        assertTrue(body.isDead);
        assertNull(body.guard);
        assertNull(body.session);
    }

    @Test
    void invalidHealthCapsCannotTriggerDeath() {
        var body = actor(false);
        for (double cap : new double[] { 0, Double.NaN, Double.MAX_VALUE }) {
            body.getEntityAttribute(SharedMonsterAttributes.maxHealth)
                .setBaseValue(cap);
            body.setHealth(0);
            body.getDataWatcher()
                .updateObject(6, 0F);
            assertTrue(body.isEntityAlive());
            assertTrue(Float.isFinite(body.getHealth()));
        }
    }

    @Test
    void noDebuffsIgnitionOrSilentHitSideEffects() {
        var player = allocate(EntityPlayerMP.class);
        var zombie = allocate(EntityZombie.class);
        var arrow = allocate(EntityArrow.class);
        arrow.shootingEntity = player;
        for (boolean offline : new boolean[] { false, true }) {
            LatteActor body = actor(offline);
            for (Potion p : new Potion[] { Potion.poison, Potion.wither, Potion.moveSlowdown, Potion.blindness })
                assertFalse(body.isPotionApplicable(new PotionEffect(p.id, 400, 2)));
            body.setFire(30);
            assertFalse(body.isBurning());
            for (DamageSource source : new DamageSource[] { DamageSource.inFire, DamageSource.onFire,
                DamageSource.causePlayerDamage(player), DamageSource.causeArrowDamage(arrow, null),
                DamageSource.causeArrowDamage(arrow, zombie) }) {
                assertFalse(body.attackEntityFrom(source, Float.MAX_VALUE));
            }
            if (offline) assertFalse(body.attackEntityFrom(DamageSource.causeMobDamage(zombie), 8));
            assertEquals(0, body.hurtTime);
            assertEquals(0, body.hurtResistantTime);
            assertEquals(body.getMaxHealth(), body.getHealth());
        }
    }

    @Test
    void theTrialOpponentRemainsAttackable() {
        LatteActor body = actor(false);
        body.getDataWatcher()
            .updateObject(20, LatteActor.TABBY);
        assertFalse(body.isEntityInvulnerable());
        assertTrue(body.canAttackWithItem());
    }
}

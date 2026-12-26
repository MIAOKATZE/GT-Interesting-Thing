// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntitySmallFireball;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import org.junit.jupiter.api.Test;

class LatteRescuePropertyTest {

    private static LatteSession atDeath() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        DataWatcher watcher = new DataWatcher(owner);
        watcher.addObject(6, 0F);
        set(owner, "dataWatcher", watcher);
        LatteSession s = new LatteSession(owner, new LatteLedger("rescue").adopt(UUID.randomUUID()));
        s.body = allocate(LatteActor.class);
        s.bond.stay = true;
        s.bond.rescue = 2400;
        return s;
    }

    @Test
    void zeroHpCannotTurnTwelveBlocksIntoADistantSeat() {
        LatteSession s = atDeath();
        s.body.posX = 12;
        assertFalse(s.together());
        assertFalse(s.canRescue(2400));
        s.body.posX = Math.nextUp(12D);
        assertFalse(s.canRescue(2399));
        assertTrue(s.canRescue(2400));
        s.body.posX = 0;
        s.body.worldObj = allocate(WorldServer.class);
        assertTrue(s.canRescue(2400));
        s.bond.stay = false;
        assertFalse(s.canRescue(2400));
        s.bond.stay = true;
        s.bond.returnAt = 2440;
        assertFalse(s.canRescue(2400));
        s.bond.returnAt = 0;
        s.owner.posY = -1;
        assertFalse(s.canRescue(2400));
    }

    @Property(tries = 180)
    void onlyAnAvailableSeatOutsideTheThreeDimensionalVisitCanIntervene(@ForAll boolean stay,
        @ForAll @IntRange(min = -16, max = 16) int x, @ForAll @IntRange(min = -16, max = 16) int y,
        @ForAll @IntRange(min = -16, max = 16) int z, @ForAll @IntRange(min = 2398, max = 2402) int tick) {
        LatteSession s = atDeath();
        s.bond.stay = stay;
        s.body.posX = x;
        s.body.posY = y;
        s.body.posZ = z;
        assertEquals(stay && tick >= 2400 && x * x + y * y + z * z > 144, s.canRescue(tick));
    }

    @Property(tries = 100)
    void reconnectCanShortenALegacyDeadlineButCannotRestartIt(@ForAll @IntRange(min = -100, max = 4800) int wait) {
        LatteSession s = atDeath();
        s.bond.rescue = s.bond.returnAt = 10000L + wait;
        s.limitDeadlines(10000);
        assertEquals(10000L + Math.min(2400, wait), s.bond.rescue);
        assertEquals(10000L + Math.min(240, wait), s.bond.returnAt);
        s.bond.ledger.setDirty(false);
        s.limitDeadlines(10050);
        assertFalse(s.bond.ledger.isDirty());
        assertEquals(10000L + Math.min(2400, wait), s.bond.rescue);
    }

    @Test
    void playerOrCompanionAttributionAlwaysVetoesRemoteShots() {
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        EntityZombie zombie = allocate(EntityZombie.class);
        EntityArrow arrow = allocate(EntityArrow.class);
        arrow.shootingEntity = player;
        assertFalse(LatteService.ordinary(DamageSource.causePlayerDamage(player)));
        assertFalse(LatteService.ordinary(DamageSource.causeArrowDamage(arrow, null)));
        assertFalse(LatteService.ordinary(DamageSource.causeArrowDamage(arrow, arrow)));
        assertFalse(LatteService.ordinary(DamageSource.causeArrowDamage(arrow, zombie)));
        arrow.shootingEntity = allocate(LatteActor.class);
        assertFalse(LatteService.ordinary(DamageSource.causeArrowDamage(arrow, null)));
        arrow.shootingEntity = zombie;
        assertFalse(LatteService.ordinary(DamageSource.causeArrowDamage(arrow, player)));
        assertSame(zombie, LatteService.assailant(DamageSource.causeArrowDamage(arrow, null)));
        EntitySmallFireball shot = allocate(EntitySmallFireball.class);
        shot.shootingEntity = player;
        assertFalse(LatteService.ordinary(DamageSource.causeFireballDamage(shot, null)));
        assertTrue(LatteService.ordinary(DamageSource.causeMobDamage(allocate(EntityWolf.class))));
        assertTrue(LatteService.ordinary(DamageSource.fall));
        assertNull(LatteService.assailant(DamageSource.fall));
        assertFalse(LatteService.ordinary(DamageSource.outOfWorld));
        assertFalse(LatteService.ordinary(DamageSource.generic));
    }

    @Property
    void nativeEffectsOnlyImproveStrengthOrExtendTheSameLevel(@ForAll @IntRange(min = 0, max = 10) int level,
        @ForAll @IntRange(min = 1, max = 3600) int duration) {
        PotionEffect old = new PotionEffect(1, duration, level);
        assertEquals(level < 4 || level == 4 && duration < 1200, LatteRescue.improves(old, 1200, 4));
        assertEquals(level < 4 || level == 4 && duration < 200, LatteRescue.improves(old, 200, 4));
        assertEquals(level == 0 && duration < 900, LatteRescue.improves(old, 900, 0));
    }
}

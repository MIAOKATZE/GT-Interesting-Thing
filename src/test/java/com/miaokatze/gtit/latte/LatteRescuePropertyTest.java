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
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.IntHashMap;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

import org.junit.jupiter.api.Test;

class LatteRescuePropertyTest {

    private static WorldServer registered(LatteActor actor) {
        WorldServer world = allocate(WorldServer.class);
        IntHashMap entities = new IntHashMap();
        entities.addKey(actor.getEntityId(), actor);
        set(world, "entityIdMap", entities);
        return world;
    }

    private static LatteSession atDeath() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        DataWatcher watcher = new DataWatcher(owner);
        watcher.addObject(6, 0F);
        set(owner, "dataWatcher", watcher);
        LatteSession s = new LatteSession(owner, new LatteLedger("rescue").adopt(UUID.randomUUID()));
        s.body = allocate(LatteActor.class);
        s.body.worldObj = owner.worldObj = registered(s.body);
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
        s.body.worldObj = registered(s.body);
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

    @Test
    void aStaleBodyOrReusedIdCannotAuthorizeAnEmergency() {
        LatteSession s = atDeath();
        s.body.posZ = 12.01;
        assertTrue(s.rescuePosition());
        assertFalse(s.canRescue(2399));
        assertTrue(s.canRescue(2400));
        s.body.worldObj = registered(allocate(LatteActor.class));
        assertFalse(s.rescuePosition());
        assertFalse(s.canRescue(2401));
        assertEquals(2400, s.bond.rescue);
    }

    @Property(tries = 40)
    void hitsBreakStayButOnlyDangerInterruptsAReturn(@ForAll boolean stay, @ForAll boolean danger,
        @ForAll @IntRange(min = 1, max = 240) int ticks) {
        LatteSession s = atDeath();
        set(s.owner.worldObj, "worldInfo", allocate(WorldInfo.class));
        s.bond.stay = stay;
        s.bond.returnAt = stay ? 0 : ticks;
        LatteActor original = s.body;
        // A stale entity left behind during a teleport cannot evict the current one.
        s.dislodge(allocate(LatteActor.class));
        assertSame(original, s.body);
        assertEquals(stay, s.leavingPost());
        assertEquals(!stay, s.returning());
        // No landing on a dead owner's position. An unsafe body is parked until respawn.
        if (danger) s.recover(original);
        else s.dislodge(original);
        assertFalse(s.bond.stay);
        assertEquals(!danger && !stay ? ticks : 0, s.bond.returnAt);
        assertEquals(2400, s.bond.rescue);
        if (danger || stay) {
            assertNull(s.body);
            assertTrue(original.isDead);
            assertFalse(s.ticketed());
            assertFalse(
                s.bond.write()
                    .hasKey("ReturnAt"));
        } else assertSame(original, s.body);
    }

    @Test
    void delayedCallbacksCannotReopenThePreviousSessionOrRewriteTheNewPost() {
        LatteSession old = atDeath();
        LatteActor retired = old.body;
        old.close();
        old.bond.place(17, -16.5, 64, -32);
        old.bond.stay = true;
        var before = old.bond.write();
        old.restore();
        old.tick();
        old.recall();
        old.dislodge(retired);
        old.close();
        assertFalse(old.appear(old.owner.worldObj, 5, 64, 5));
        assertTrue(retired.isDead);
        assertNull(old.body);
        assertFalse(old.ticketed());
        assertEquals(before, old.bond.write());
    }

    @Test
    void temporarySeatsCannotBecomePermanentThroughAnEmergency() {
        LatteSession s = atDeath();
        s.bond.stay = false;
        s.bond.temporarySeat = true;
        s.bond.returnAt = 500;
        var saved = s.bond.write();
        assertFalse(saved.hasKey("ReturnAt"));
        assertFalse(saved.getBoolean("Stay"));
        assertTrue(s.returning());
        s.close();
        assertFalse(s.returning());
        assertFalse(s.bond.temporarySeat);
    }

    @Test
    void aSecondHitPostponesReturnAcrossReconnectEvenWhenTheFirstWarningWasEnough() {
        LattePresence p = new LattePresence();
        p.rescued(1000);
        p.sample(1230, 20);
        assertFalse(p.lostHealth(1230, 20));
        assertTrue(p.lostHealth(1230, 19));
        assertFalse(p.lostHealth(1230, 0));
        assertFalse(p.lostHealth(1232, 19));
        LatteSession s = atDeath();
        s.bond.stay = false;
        s.bond.returnAt = 1240;
        s.bond.extendReturn(1230);
        s.bond.read(s.bond.write());
        assertEquals(1470, s.bond.returnAt);
        s.cancelReturn();
        s.bond.extendReturn(1231);
        assertFalse(s.returning());
    }

    @Test
    void cinematicCameraIsOptInAndTheSavedChoiceWins() {
        var bond = atDeath().bond;
        assertFalse(bond.camera);
        bond.camera = true;
        bond.read(bond.write());
        assertTrue(bond.camera);
    }

    @Property(tries = 32)
    void pinnedAppearanceOwnsTheDescentEnvelope(@ForAll @IntRange(min = 1, max = 248) int y, @ForAll boolean halfSlab) {
        double feet = y + (halfSlab ? .5 : 0);
        for (var training : LatteGrowth.Form.values()) {
            var box = AxisAlignedBB.getBoundingBox(-1.8, feet, .2, -1.2, feet + LatteActor.height(training), .8);
            for (var appearance : LatteGrowth.Form.values()) {
                var rise = LatteLanding.descent(box, appearance.ordinal());
                boolean kitten = appearance == LatteGrowth.Form.KITTEN;
                assertEquals(feet, rise.minY);
                assertEquals(kitten ? 4.25 : 5.35, rise.maxY - feet, .0001);
                assertEquals(kitten ? .64 : .78, rise.maxX + 1.5, .0001);
                assertEquals(kitten ? .64 : .78, .5 - rise.minZ, .0001);
                assertEquals(feet + LatteActor.height(training), box.maxY);
            }
        }
    }

    @Property(tries = 80)
    void sameTickThreatsHaveAnOrderIndependentWinner(@ForAll @IntRange(min = 1, max = 18) int x,
        @ForAll @IntRange(min = 1, max = 18) int z) {
        var owner = allocate(EntityPlayerMP.class);
        var a = allocate(EntityZombie.class);
        var b = allocate(EntityZombie.class);
        a.setEntityId(11);
        b.setEntityId(12);
        a.posX = x;
        b.posZ = z;
        assertEquals(x <= z, LatteCombat.nearer(owner, a, b));
        assertEquals(x > z, LatteCombat.nearer(owner, b, a));
        assertTrue(LatteCombat.nearer(owner, b, null));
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
        boolean ready = stay && tick >= 2400 && x * x + y * y + z * z > 144;
        assertEquals(ready, s.canRescue(tick));
        s.bond.wardDisabled = true;
        assertFalse(s.canRescue(tick));
        s.bond.wardDisabled = false;
        assertEquals(ready, s.canRescue(tick));
        assertEquals(2400, s.bond.rescue);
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

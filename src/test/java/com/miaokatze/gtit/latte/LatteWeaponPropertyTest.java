// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteWeapons.*;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntitySmallFireball;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

class LatteWeaponPropertyTest {

    @Test
    void aCrossbowPublishesItsMaterialLayersButNotTheBoltOrToolInventory() {
        ItemStack live = new ItemStack(new Item());
        NBTTagCompound parts = new NBTTagCompound();
        parts.setInteger("RenderHandle", 3);
        parts.setInteger("RenderHead", 5);
        parts.setInteger("RenderAccessory", 7);
        parts.setInteger("RenderExtra", -1);
        parts.setInteger("Accessory", 2);
        parts.setInteger("HandleColor", 0x224488);
        parts.setInteger("ExtraColor", 0x555555);
        parts.setInteger("Effect1", 8);
        parts.setInteger("DrawSpeed", 17);
        parts.setBoolean("Loaded", true);
        NBTTagCompound expected = (NBTTagCompound) parts.copy();
        parts.setInteger("Reloading", 14);
        parts.setInteger("Damage", 42);
        parts.setTag("LoadedItem", new NBTTagCompound());
        parts.setString("HeadColor", "wrong type");
        live.setTagInfo("InfiTool", parts);
        live.getTagCompound()
            .setString("Private", "owner");

        ItemStack icon = LatteActor.displayItem(live);
        assertNotSame(live, icon);
        assertFalse(
            icon.getTagCompound()
                .hasKey("Private"));
        assertEquals(
            expected,
            icon.getTagCompound()
                .getCompoundTag("InfiTool"));
        parts.removeTag("Loaded");
        assertEquals(
            expected,
            icon.getTagCompound()
                .getCompoundTag("InfiTool"));
        expected.removeTag("Loaded");
        assertEquals(
            expected,
            LatteActor.displayItem(live)
                .getTagCompound()
                .getCompoundTag("InfiTool"));
        assertTrue(parts.hasKey("LoadedItem"));
    }

    @Test
    void tinkerFletchingUsesTheNativeBowSpecificMassDivisor() {
        assertEquals(2, LatteTinkers.spread(Kind.SHORT, 1, 80, 2));
        assertEquals(3, LatteTinkers.spread(Kind.LONG, 1, 80, 2));
        assertEquals(0, LatteTinkers.spread(Kind.SHORT, 1, 130, 2));
        assertEquals(1, LatteTinkers.spread(Kind.SHORT, 1, 80, 0));
        assertEquals(1, LatteTinkers.spread(Kind.SHORT, 1, 80, Float.NaN));
        assertEquals(1, LatteTinkers.spread(Kind.SHORT, 1, Float.POSITIVE_INFINITY, 2));
        assertEquals(.75, LatteTinkers.spread(Kind.CROSS, .75F, 60, 2));
    }

    @Test
    void aShieldChecksTheIncomingArrowEvenAfterTheArcherMoves() {
        LatteActor body = allocate(LatteActor.class);
        EntityZombie archer = allocate(EntityZombie.class);
        EntityArrow arrow = allocate(EntityArrow.class);
        DamageSource shot = DamageSource.causeArrowDamage(arrow, archer);
        archer.posZ = 5;
        arrow.motionZ = 1;
        assertFalse(LatteShield.facing(body, shot, 60));
        assertTrue(LatteShield.facing(body, DamageSource.causeMobDamage(archer), 60));
        assertTrue(
            LatteShield.facing(
                body,
                DamageSource.causeMobDamage(archer)
                    .setProjectile(),
                60));
        archer.posZ = -5;
        arrow.motionZ = -1;
        assertTrue(LatteShield.facing(body, shot, 60));
        assertTrue(LatteShield.facing(body, DamageSource.causeArrowDamage(arrow, null), 60));
        assertFalse(LatteShield.facing(body, DamageSource.causeArrowDamage(arrow, body), 60));
        assertFalse(LatteShield.facing(body, DamageSource.causeMobDamage(archer), 60));
        arrow.motionZ = 0;
        arrow.motionY = -1;
        assertFalse(LatteShield.facing(body, shot, 60));
    }

    @Property(tries = 70)
    void shieldAngleFollowsTheDefenderIncludingWrappedYaw(@ForAll @IntRange(min = -720, max = 720) int yaw) {
        for (int offset : new int[] { -180, -61, -60, -30, 0, 60, 61, 180 }) {
            double bearing = Math.toRadians(yaw + offset);
            assertEquals(Math.abs(offset) <= 60, LatteShield.facing(-Math.sin(bearing), Math.cos(bearing), yaw, 60));
        }
        assertFalse(LatteShield.facing(0, 0, yaw, 60));
        assertFalse(LatteShield.facing(Double.NaN, 0, yaw, 60));
        assertFalse(LatteShield.facing(0, 1, yaw, Float.NaN));
    }

    @Property(tries = 100)
    void aimingAccountsForTheActualProjectileAtDifferentHeights(@ForAll @IntRange(min = 4, max = 24) int range,
        @ForAll @IntRange(min = -2, max = 2) int height) {
        checkFlight(Kind.ARROW, 3, 0, range, height, .05);
        checkFlight(Kind.SHAFT, 3, 1.8, range, height, .05);
        checkFlight(Kind.BOLT, 3, 5.4, range, height, .15);
        checkFlight(Kind.SPEAR, 2, 0, range, height, .07);
        checkFlight(Kind.KNIFE, 2.2, 0, range, height, .05);
        checkFlight(Kind.STAR, 1.9, 0, Math.min(10, range), height, 0);
    }

    // Forward simulation of one ideal air shot, with no spread or collision before the target.
    private static void checkFlight(Kind kind, double speed, double mass, double distance, double height,
        double gravity) {
        double aim = elevation(kind, speed, mass, distance * distance, height);
        assertTrue(Double.isFinite(aim), kind.name());
        double scale = speed / Math.hypot(aim, distance);
        double vx = distance * scale, vy = aim * scale, x = 0, y = 0;
        double drag = kind == Kind.STAR ? .85 : .99;
        for (int tick = 1; tick <= 32; tick++) {
            if (x + vx >= distance) {
                assertEquals(height, y + vy * (distance - x) / vx, .04, kind.name());
                return;
            }
            x += vx;
            y += vy;
            vx *= drag;
            vy *= drag;
            vy -= kind == Kind.STAR ? tick / 8 * .018 : gravity;
        }
        fail(kind + " fell short");
    }

    @Test
    void unreachableOrMalformedShotsCloseToMeleeInsteadOfWastingAmmo() {
        for (int range = 13; range <= 24; range++)
            assertTrue(Double.isNaN(elevation(Kind.STAR, 1.9, 0, range * range, 0)));
        assertTrue(Double.isNaN(elevation(Kind.BOLT, 1, 9, 18 * 18, 0)));
        assertTrue(Double.isNaN(elevation(Kind.ARROW, 0, 0, 9, 0)));
        assertTrue(Double.isNaN(elevation(Kind.SHAFT, 3, Double.NaN, 9, 0)));
        assertTrue(Double.isNaN(elevation(Kind.SHAFT, 3, -1, 9, 0)));
        assertTrue(Double.isNaN(elevation(Kind.ARROW, 3, 0, 9, Double.POSITIVE_INFINITY)));
        assertTrue(Double.isNaN(elevation(Kind.ARROW, 3, 0, 0, 0)));
    }

    @Test
    void onlyAnotherPlayersAttributedHitsAreBlockedBeforeTheyCanWearTheShield() {
        EntityPlayerMP owner = allocate(EntityPlayerMP.class);
        EntityPlayerMP other = allocate(EntityPlayerMP.class);
        EntityZombie mob = allocate(EntityZombie.class);
        EntityArrow arrow = allocate(EntityArrow.class);
        assertTrue(foreignPlayerHit(owner, DamageSource.causePlayerDamage(other)));
        assertFalse(foreignPlayerHit(owner, DamageSource.causePlayerDamage(owner)));
        assertFalse(foreignPlayerHit(owner, DamageSource.causeMobDamage(mob)));
        assertFalse(foreignPlayerHit(owner, DamageSource.fall));
        assertFalse(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, null)));
        assertTrue(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, other)));
        arrow.shootingEntity = other;
        assertTrue(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, null)));
        assertTrue(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, arrow)));
        assertFalse(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, owner)));
        assertFalse(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, mob)));
        arrow.shootingEntity = mob;
        assertFalse(foreignPlayerHit(owner, DamageSource.causeArrowDamage(arrow, null)));
        EntitySmallFireball fireball = allocate(EntitySmallFireball.class);
        fireball.shootingEntity = other;
        assertTrue(foreignPlayerHit(owner, DamageSource.causeFireballDamage(fireball, null)));
    }

    public interface SharedApi {

        int windup();

        ClientOnly crosshair();
    }

    public interface ClientOnly {
    }

    @Test
    void dedicatedLookupDoesNotResolveAnUnrelatedClientOnlyReturnType() throws Exception {
        // Simulate IWindup after Forge strips CrosshairType from the server class path.
        class ServerLoader extends ClassLoader {

            ServerLoader() {
                super(null);
            }

            Class<?> loadApi() throws Exception {
                String name = SharedApi.class.getName();
                try (var stream = SharedApi.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
                    byte[] bytes = com.google.common.io.ByteStreams.toByteArray(stream);
                    return defineClass(name, bytes, 0, bytes.length);
                }
            }
        }
        Class<?> api = new ServerLoader().loadApi();
        assertEquals(
            int.class,
            virtualMethod(api, "windup", int.class).type()
                .returnType());
        assertThrows(NoClassDefFoundError.class, () -> api.getMethod("windup"));
    }

    @Test
    void aRuntimeFaultOnlyDelaysItsOwnKindAndOwnerAndCannotSpamLogs() {
        Failures first = new Failures(), other = new Failures();
        assertTrue(first.record(Kind.CROSS, 10));
        assertTrue(first.blocked(Kind.CROSS, 109));
        assertFalse(first.blocked(Kind.CROSS, 110));
        assertFalse(first.blocked(Kind.CROSS, 9));
        assertFalse(first.blocked(Kind.TOOL, 11));
        assertFalse(first.blocked(Kind.T20, 11));
        assertFalse(other.blocked(Kind.CROSS, 11));
        assertFalse(first.record(Kind.T20, 11));
        assertTrue(first.blocked(Kind.T20, 12));
        assertFalse(first.record(Kind.CROSS, 1209));
        assertTrue(first.record(Kind.NODE, 1210));
        assertTrue(other.record(Kind.CROSS, 12));
    }

    @Test
    void explicitPrimaryAndVariantRoundsNeverCrossCalibers() {
        String[][] expected = { { "PortableLM12", "Ammo762Pack", "MimicAmmo762Pack" },
            { "PortableT20", "Ammo20Pack", "MimicAmmo20Pack" }, { "PortableQLZ04", "Ammo35Pack", "MimicAmmo35Pack" },
            { "PortableSingularity", "SteamEntangledSingularity", "CriticalSteamEntangledSingularity" },
            { "PortableContainment", "ContainmentAmmo" } };
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        for (String[] pair : expected) {
            Kind weapon = identify("gtsr:" + pair[0]);
            assertTrue(weapon.gun());
            assertTrue(kinds.add(weapon));
            assertEquals(LattePack.RANGED, weapon.slot());
            for (String[] other : expected) for (int i = 1; i < other.length; i++) {
                Kind ammo = identify("gtsr:" + other[i]);
                assertEquals(LattePack.AMMO, ammo.slot());
                assertEquals(pair == other, weapon.pairs(ammo));
            }
        }
        for (String unsupported : new String[] { "other:PortableContainment", "other:PortableLM12",
            "other:ContainmentAmmo", "other:diamond_pickaxe", "minecraft:crossbow", "TConstruct:arrow", "minecraft:air",
            "" }) assertEquals(Kind.NONE, identify(unsupported));
    }

    @Test
    void onlyMimicPacksRegenerate() {
        assertEquals(10, LatteGuns.refill("gtsr:MimicAmmo762Pack"));
        assertEquals(3, LatteGuns.refill("gtsr:MimicAmmo20Pack"));
        assertEquals(1, LatteGuns.refill("gtsr:MimicAmmo35Pack"));
        for (String item : new String[] { "gtsr:Ammo762Pack", "gtsr:Ammo20Pack", "gtsr:Ammo35Pack",
            "gtsr:CriticalSteamEntangledSingularity", "other:MimicAmmo35Pack", "minecraft:arrow" })
            assertEquals(0, LatteGuns.refill(item));
    }

    @Test
    void invalidMimicDeadlineIsClampedOnceAndLegacyOwnersDoNotWait() {
        Bond bond = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound tag = bond.write();
        tag.removeTag("MimicReadyAt");
        bond.read(tag);
        assertFalse(waitingForMimic(bond, 1000));
        tag.setLong("MimicReadyAt", Long.MAX_VALUE);
        bond.read(tag);
        assertTrue(waitingForMimic(bond, 1000));
        assertEquals(
            1140,
            bond.write()
                .getLong("MimicReadyAt"));
        assertTrue(waitingForMimic(bond, 1139));
        assertFalse(waitingForMimic(bond, 1140));
    }

    @Property(tries = 140)
    void changingDimensionAndReconnectingCannotShortenTheMimicWait(@ForAll @IntRange(min = 0, max = 139) int gap) {
        long shot = 5000000000L;
        Bond bond = new LatteLedger("test").adopt(UUID.randomUUID());
        Bond other = bond.ledger.adopt(UUID.randomUUID());
        bond.ledger.setDirty(false);
        delayMimic(bond, shot);
        assertTrue(bond.ledger.isDirty());
        assertFalse(waitingForMimic(other, shot + gap));
        Bond resumed = new LatteLedger("test").adopt(bond.owner);
        resumed.read(bond.write());
        assertTrue(waitingForMimic(resumed, shot + gap));
        assertFalse(waitingForMimic(resumed, shot + 140));
    }

    @Property(tries = 40)
    void onePhysicalMimicPackHasOneClockAcrossSlotsAndOwners(@ForAll @IntRange(min = 0, max = 39) int gap) {
        ItemStack stack = new ItemStack(new Item(), 1, 27);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(LatteGuns.recharge(stack, data, "first", 1000, 10));
        assertEquals(27, stack.getItemDamage());
        assertFalse(LatteGuns.recharge(stack, data, "first", 1000 + gap, 10));
        assertTrue(LatteGuns.recharge(stack, data, "first", 1040, 10));
        assertEquals(17, stack.getItemDamage());
        assertEquals(1040, data.getLong("regenTick"));
        assertEquals("first", data.getString("regenOwner"));
        assertFalse(LatteGuns.recharge(stack, data, "first", 1040 + gap, 10));
        assertTrue(LatteGuns.recharge(stack, data, "second", 1080, 10));
        assertEquals(17, stack.getItemDamage());
        assertEquals("second", data.getString("regenOwner"));
        assertTrue(LatteGuns.recharge(stack, data, "second", 200, 10));
        assertEquals(17, stack.getItemDamage());
        assertTrue(LatteGuns.recharge(stack, data, "second", 240, 10));
        assertEquals(7, stack.getItemDamage());
        assertTrue(LatteGuns.recharge(stack, data, "second", 50000, 10));
        assertEquals(0, stack.getItemDamage());
    }

    @Test
    void arrowsAndBoltsAreNotInterchangeable() {
        assertEquals(Kind.HAND, identify("minecraft:iron_sword"));
        assertEquals(Kind.HAND, identify("minecraft:diamond_pickaxe"));
        assertEquals(Kind.HAND, identify("minecraft:iron_shovel"));
        assertEquals(Kind.TOOL, identify("TConstruct:rapier"));
        assertEquals(Kind.SHAFT, identify("TConstruct:GlassArrows"));
        for (Kind k : Kind.values()) {
            if (k.slot() != LattePack.RANGED) continue;
            assertEquals(k == Kind.CROSS, k.pairs(identify("TConstruct:BoltAmmo")));
            assertEquals(k == Kind.SHORT || k == Kind.LONG, k.pairs(identify("TConstruct:ArrowAmmo")));
            assertEquals(k == Kind.SHORT || k == Kind.LONG || k == Kind.BOW, k.pairs(identify("minecraft:arrow")));
            assertEquals(k == Kind.KNIFE || k == Kind.STAR || k == Kind.SPEAR, k.pairs(k));
            assertFalse(k.pairs(Kind.NONE));
        }
    }

    @Test
    void everyFormCanFightAndOnlySoldierRangedDamageGetsABonus() {
        for (Form form : Form.values()) {
            assertEquals(form == Form.SOLDIER ? 1.25F : 1F, multiplier(form, true));
            assertEquals(1F, multiplier(form, false));
        }
    }

    @Property(tries = 100)
    void coolingIsBoundedAndResumesOnTheTwentiethQuietTick(@ForAll @IntRange(min = 0, max = 5000) int elapsed,
        @ForAll @IntRange(min = 0, max = 5000) int split) {
        float once = LatteGuns.cooled(1, .012F, 10, 10, 10 + elapsed);
        assertTrue(once >= 0 && once <= 1);
        assertEquals(elapsed < 20, once == 1);
        float part = LatteGuns.cooled(1, .012F, 10, 10, 10 + Math.min(split, elapsed));
        assertEquals(once, LatteGuns.cooled(part, .012F, 10, 10 + Math.min(split, elapsed), 10 + elapsed), .00001F);
    }
}

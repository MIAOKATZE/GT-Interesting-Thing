// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Vec3;

import org.junit.jupiter.api.Test;

class LatteGunPosePropertyTest {

    @Test
    void routeAlreadyClassifiedGunsWithoutMaintainingASecondSteamCatalogue() {
        assertSame(LatteGunPose.Provider.DOMINION, LatteGunPose.candidate("gtmd:modern_kinetic_gun"));
        for (String kind : new String[] { "LM12", "T20", "QLZ04", "Singularity", "Containment" })
            assertSame(LatteGunPose.Provider.STEAM, LatteGunPose.candidate("gtsr:Portable" + kind));
        assertSame(LatteGunPose.Provider.STEAM, LatteGunPose.candidate("gtsr:FutureWeapon"));
        for (String name : new String[] { null, "", "gtmd:ammo", "other:modern_kinetic_gun",
            "gtsr_extra:PortableLM12" }) assertNull(LatteGunPose.candidate(name));
    }

    @Test
    void theCurrentRoundStaysVisibleUntilTheReplacementIsSeated() {
        NBTTagCompound state = new NBTTagCompound();
        state.setInteger("loadedType", 1);
        state.setInteger("ammoType", 0);
        state.setInteger("magazine", 1);
        assertEquals(1, LatteGunSteam.physicalAmmo(state, false));
        assertEquals(0, LatteGunSteam.physicalAmmo(state, true));
        state.setInteger("magazine", 0);
        assertEquals(0, LatteGunSteam.physicalAmmo(state, false));
        state.setBoolean("inFlight", true);
        assertEquals(1, LatteGunSteam.physicalAmmo(state, false));
    }

    @Test
    void nativePhaseClocksTakePriorityOverTheGeneralLoadingBeat() {
        for (String clock : new String[] { "heldReloadTick", "roundStarted", "manualCycleStart",
            "steamLoomServiceStart", "backpackFeedStart" }) {
            NBTTagCompound state = new NBTTagCompound();
            state.setInteger(clock, 10);
            assertFalse(LatteGunDominion.hasAction(state));
            state.setLong(clock, 10);
            assertTrue(LatteGunDominion.hasAction(state));
        }
    }

    @Test
    void ordinaryPlayerPalmsFollowTheArmRotationWithoutChangingItsLength() {
        ModelBiped model = new ModelBiped();
        double length = Math.hypot(1, 9);
        // Vec3 rotates with MathHelper's 65536-entry sine table. Allow one angular step per axis.
        double tolerance = length * 3 * 2 * Math.PI / 65536;
        for (int i = -12; i <= 12; i++) {
            var arm = model.bipedRightArm;
            arm.rotateAngleX = i * .2F;
            arm.rotateAngleY = i * -.16F;
            arm.rotateAngleZ = i * .06F;
            float[] palm = LatteGunDominion.hand(arm, -1, 9);
            double x = palm[0] - arm.rotationPointX, y = palm[1] - arm.rotationPointY, z = palm[2] - arm.rotationPointZ;
            assertEquals(length, Math.sqrt(x * x + y * y + z * z), tolerance);
        }
    }

    @Test
    void supportHandAndMovingReloadHandKeepTheirOffsetInTheRenderedWeaponFrame() throws Exception {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteGunPose p = new LatteGunPose(rig);
            double worldScale = LatteRig.visualHeight(style) / rig.height;
            for (int i = 0; i <= 16; i++) {
                float t = i / 16F;
                Vec3 grip = Vec3.createVectorHelper(0, .34, .28);
                Vec3 hand = Vec3.createVectorHelper(-.157 + .3 * t, -.105 + .16 * t, -.271 + .8 * t);
                double observer = .5 + t;
                double yaw = 360 * t - 180, s = Math.sin(Math.toRadians(yaw)), c = Math.cos(Math.toRadians(yaw));
                LatteGunSteam.fit(p, grip, hand, observer, .46, -.68, .38, yaw);
                assertEquals(observer, p.scale * worldScale, 1e-6);
                assertEquals(grip.xCoord, .46 + (p.x * c - p.z * s) * worldScale, 1e-6);
                assertEquals(grip.yCoord, -.68 + (p.originY + p.y + p.shoulder) * worldScale, 1e-6);
                assertEquals(grip.zCoord, .38 + (p.z * c + p.x * s) * worldScale, 1e-6);
                assertEquals(hand.xCoord, grip.xCoord + (p.dx * c - p.dz * s) * worldScale, 1e-6);
                assertEquals(hand.yCoord, grip.yCoord + p.dy * worldScale, 1e-6);
                assertEquals(hand.zCoord, grip.zCoord + (p.dz * c + p.dx * s) * worldScale, 1e-6);

                float[] right = { -.412F + t, 1.978F, -9.0796F };
                float[] left = { 2 - 5 * t, 5 * t, -14 + 8 * t };
                LatteGunDominion.fit(p, right, left);
                assertEquals(15D / 16, p.scale * worldScale, 1e-6);
                assertEquals(-right[2] * 15D / 256, p.z * worldScale, 1e-6);
                assertEquals(left[0], right[0] + 16 * p.dx / p.scale, 1e-6);
                assertEquals(left[1], right[1] - 16 * p.dy / p.scale, 1e-6);
                assertEquals(left[2], right[2] - 16 * p.dz / p.scale, 1e-6);
            }
        }
    }
}

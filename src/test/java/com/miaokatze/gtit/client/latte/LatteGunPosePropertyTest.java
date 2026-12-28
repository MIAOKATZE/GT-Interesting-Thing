// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;

import net.minecraft.util.Vec3;

import org.junit.jupiter.api.Test;

class LatteGunPosePropertyTest {

    @Test
    void routeAlreadyClassifiedGunsWithoutMaintainingASecondSteamCatalogue() {
        assertSame(LatteGunPose.Provider.DOMINION, LatteGunPose.candidate("gtmd:modern_kinetic_gun"));
        for (String kind : new String[] { "LM12", "T20", "QLZ04", "Singularity" })
            assertSame(LatteGunPose.Provider.STEAM, LatteGunPose.candidate("gtsr:Portable" + kind));
        assertSame(LatteGunPose.Provider.STEAM, LatteGunPose.candidate("gtsr:FutureWeapon"));
        for (String name : new String[] { null, "", "gtmd:ammo", "other:modern_kinetic_gun",
            "gtsr_extra:PortableLM12" }) assertNull(LatteGunPose.candidate(name));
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

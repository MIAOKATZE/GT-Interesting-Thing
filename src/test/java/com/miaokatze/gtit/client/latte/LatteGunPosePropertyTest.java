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
    void nativeObserversAreLimitedToTheOriginalWeapons() {
        assertSame(LatteGunPose.Provider.DOMINION, LatteGunPose.provider("gtmd:modern_kinetic_gun"));
        for (String kind : new String[] { "LM12", "T20", "QLZ04", "Singularity" })
            assertSame(LatteGunPose.Provider.STEAM, LatteGunPose.provider("gtsr:Portable" + kind));
        for (String name : new String[] { null, "", "gtmd:ammo", "other:modern_kinetic_gun", "gtsr:PortableLM12Part" })
            assertNull(LatteGunPose.provider(name));
    }

    @Test
    void supportHandAndMovingReloadHandKeepTheirOffsetInTheRenderedWeaponFrame() throws Exception {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteGunPose p = new LatteGunPose(LatteProjectionPropertyTest.rig(style));
            assertTrue(p.reach > 0);
            for (int i = 0; i <= 16; i++) {
                float t = i / 16F;
                Vec3 grip = Vec3.createVectorHelper(0, .34, .28);
                Vec3 hand = Vec3.createVectorHelper(-.157 + .3 * t, -.105 + .16 * t, -.271 + .8 * t);
                LatteGunSteam.fit(p, grip, hand);
                assertTrue(p.scale > 0);
                assertEquals(hand.xCoord, grip.xCoord - p.dx / p.scale, 1e-6);
                assertEquals(hand.yCoord, grip.yCoord + p.dy / p.scale, 1e-6);
                assertEquals(hand.zCoord, grip.zCoord - p.dz / p.scale, 1e-6);

                float[] right = { -.412F + t, 1.978F, -9.0796F };
                float[] left = { 2 - 5 * t, 5 * t, -14 + 8 * t };
                LatteGunDominion.fit(p, right, left);
                assertTrue(p.scale > 0);
                assertEquals(left[0], right[0] + 16 * p.dx / p.scale, 1e-6);
                assertEquals(left[1], right[1] - 16 * p.dy / p.scale, 1e-6);
                assertEquals(left[2], right[2] - 16 * p.dz / p.scale, 1e-6);
            }
        }
    }
}

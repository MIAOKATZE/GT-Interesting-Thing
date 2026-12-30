// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LattePose;

class LatteStancePropertyTest {

    @BeforeEach
    void requireAssets() {
        assumeTrue(new File("plan/latte/runtime/assets/gtit/latte").isDirectory(), "Optional private runtime pack");
    }

    @Test
    void crouchingTwistingAndChangingReachKeepBothSolesAtTheirOriginalContacts() throws Exception {
        // Recompose the modified sample through the game matrix path, without advancing or resampling its clip.
        Method compose = LatteMotion.class.getDeclaredMethod("compose", LatteRig.class, int.class);
        compose.setAccessible(true);
        for (int style = 0; style < LatteRig.TABBY_RIG; style++) {
            LatteRig rig = LatteProjectionPropertyTest.rig(style);
            LatteStance stance = new LatteStance(rig);
            LatteMotion m = new LatteMotion(rig);
            m.update(rig, LattePose.IDLE, 0, 0, 0, 0, 0, false);
            ArrayList<Integer> shoes = new ArrayList<>();
            for (int i = 0; i < rig.bones.length; i++) {
                if (m.visible[i] && minimumY(rig.bones[i].mesh, m.transforms, 12 * i) < .001) shoes.add(i);
            }
            assertEquals(2, shoes.size());
            int shin = rig.bones[shoes.get(0)].parent;
            int thigh = rig.bones[shin].parent;
            int fork = rig.bones[thigh].parent;
            int waist = rig.bones[fork].parent;
            int body = rig.bones[waist].parent;
            double span = rig.bones[thigh].rest[1] - rig.bones[shoes.get(0)].rest[1];
            float[] idle = m.pose.clone(), standing = m.transforms.clone();
            for (double drop : new double[] { 0, .001, .09, .5, 1, 1.8 }) {
                for (double advance : new double[] { -1, -.3, 0, .7, 1.5 }) {
                    for (double yaw : new double[] { -16, 0, 16 }) {
                        String label = LatteRig.NAMES[style] + "/" + drop + "/" + advance + "/" + yaw;
                        System.arraycopy(idle, 0, m.pose, 0, idle.length);
                        stance.plant(m.pose, drop, advance, yaw, 0);
                        compose.invoke(m, rig, 0);
                        double reach = Math.sqrt(span * span - (span - drop) * (span - drop));
                        assertEquals(-drop, m.pose[9 * body + 4], .0001, label);
                        assertEquals(Math.max(-reach, Math.min(reach, advance)), m.pose[9 * body + 5], .0001, label);
                        assertEquals(yaw, m.pose[9 * waist + 1], .0001, label);
                        assertEquals(-yaw, m.pose[9 * fork + 1], .0001, label);
                        for (int shoe : shoes) {
                            assertTrue(m.visible[shoe], label);
                            int knee = rig.bones[shoe].parent;
                            if (drop >= .5) assertTrue(m.pose[9 * knee] > 0, label);
                            // A fixed affine transform pins heel, toes and both edges, not just a single point.
                            for (int j = 12 * shoe; j < 12 * shoe + 12; j++)
                                assertEquals(standing[j], m.transforms[j], .0001F, label);
                            for (int i = knee + 1; i < rig.bones.length; i++) {
                                if (rig.bones[i].parent == knee && rig.bones[i].rest[1] == rig.bones[shoe].rest[1])
                                    assertEquals(m.pose[9 * shoe], m.pose[9 * i], .0001F, label);
                            }
                        }
                        for (int i = 0; i < rig.bones.length; i++) {
                            if (m.visible[i])
                                assertTrue(minimumY(rig.bones[i].mesh, m.transforms, 12 * i) >= -.0001, label);
                        }
                    }
                }
            }
        }
    }

    private static double minimumY(float[] mesh, float[] m, int j) {
        double low = Double.POSITIVE_INFINITY;
        for (int face = 0; face < mesh.length; face += LatteRig.FACE) {
            for (int v = face + 3; v < face + LatteRig.FACE; v += 5) {
                low = Math.min(low, m[j + 4] * mesh[v] + m[j + 5] * mesh[v + 1] + m[j + 6] * mesh[v + 2] + m[j + 7]);
            }
        }
        return low;
    }

    @Test
    void aRigWithoutThePairedLegChainKeepsItsOriginalSample() throws Exception {
        LatteRig rig = LatteProjectionPropertyTest.rig(LatteRig.TABBY_RIG);
        float[] channels = new float[rig.bones.length * 9];
        rig.clips.get(LattePose.IDLE)
            .sample(0, channels);
        float[] original = channels.clone();
        new LatteStance(rig).plant(channels, 1.6, 1, 15, 0);
        assertArrayEquals(original, channels);
    }
}

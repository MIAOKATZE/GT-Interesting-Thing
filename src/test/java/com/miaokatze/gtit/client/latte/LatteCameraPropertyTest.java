// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.api.animation.TimelineTimebase;
import com.miaokatze.miaokatzecore.api.camera.CameraBasis;
import com.miaokatze.miaokatzecore.api.camera.ProjectedPoint;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

class LatteCameraPropertyTest {

    @Test
    void turningOrOpeningAScreenEndsTheShotWithoutCapturingInput() {
        LatteCamera camera = new LatteCamera();
        assertEquals(
            WorldCameras.GuiPolicy.RELEASE,
            camera.settings()
                .guiPolicy());
        assertFalse(
            camera.settings()
                .input()
                .freeCursor());
        assertFalse(LatteCamera.changedAim(180, 30, -180, 30));
        assertFalse(LatteCamera.changedAim(-180, 30, 180.1F, 30));
        assertTrue(LatteCamera.changedAim(0, 0, .25F, 0));
        assertTrue(LatteCamera.changedAim(-180, 0, 179.5F, 0));
        assertTrue(LatteCamera.changedAim(120, 0, 120, -.25F));
        assertTrue(LatteCamera.changedAim(0, 0, Float.NaN, 0));
        camera.stop();
        camera.stop();
        assertNull(camera.sample(0, 640, 480));
    }

    @Test
    void bothFiguresRemainSeparatedAndInFrameFromLandingToCombat() {
        assertEquals(26, LatteCamera.END);
        for (double distance : new double[] { 2.2, 3, 3.71 }) {
            framed(distance);
        }
    }

    private static void framed(double distance) {
        for (int width : new int[] { 360, 640, 1280, 1920 }) {
            for (int degrees = 0; degrees < 360; degrees += 15) {
                double dx = -distance * Math.sin(Math.toRadians(degrees));
                double dz = distance * Math.cos(Math.toRadians(degrees));
                for (int dy = -1; dy <= 1; dy++) {
                    var stage = new LatteRescueShot(0, 0, 0, dx, dy, dz);
                    for (int side : new int[] { 1, -1 }) {
                        for (int tick = 3; tick <= LatteCamera.END; tick++) {
                            double t = (double) tick / LatteCamera.END;
                            WorldCameras.View shot = stage.frame(width, 720, stage.bearing(), side, t);
                            CameraBasis basis = new CameraBasis(shot.pose);
                            double gap = basis.rightX() * dx + basis.rightZ() * dz;
                            assertTrue(Math.abs(gap) > 1.6);
                            for (double h : new double[] { 0, 1.55, 2 }) {
                                inFrame(basis.project(shot.projection, 0, h, 0));
                                inFrame(basis.project(shot.projection, dx, dy + h, dz));
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void anObstructionOnThePreferredSideMirrorsTheShotAndTwoObstructionsLeaveControlAlone() {
        var stage = new LatteRescueShot(0, 0, 0, 0, 0, 2.2);
        assertEquals(1, stage.chooseSide(1.96, (ray, x, y, z) -> true));
        assertEquals(-1, stage.chooseSide(1.96, (ray, x, y, z) -> ray.originX() > 0));
        assertEquals(0, stage.chooseSide(1.96, (ray, x, y, z) -> false));
        for (double distance : new double[] { 0, 1.25, 6, 80, Double.NaN, Double.POSITIVE_INFINITY }) {
            var stale = new LatteRescueShot(0, 0, 0, 0, 0, distance);
            assertEquals(0, stale.chooseSide(1.29, (ray, x, y, z) -> fail("Unusable shot must not raycast")));
        }
    }

    @Test
    void everyRescueLandsOnTheImpactTickAndReturnsToTheGroundBeforeCombat() throws IOException {
        File root = new File("plan/latte/runtime/assets/gtit/latte");
        assumeTrue(root.isDirectory(), "Optional private runtime pack");
        for (int i = 0; i < LatteRig.TABBY_RIG; i++) {
            LatteRig rig;
            try (var in = Files.newInputStream(new File(root, LatteRig.NAMES[i] + ".ltv").toPath())) {
                rig = LatteRig.read(i, in);
            }
            assertTrue(rig.palm >= 0);
            assertEquals(
                TimelineTimebase.fromLegacyTicks20(LattePose.RESCUE_STAND),
                rig.clips.get(LattePose.RESCUE).duration);
            var motion = new LatteMotion(rig);
            motion.update(rig, LattePose.IDLE, 0, 0, 0, 0, 0, false);
            double previous = Double.POSITIVE_INFINITY;
            for (int tick = 0; tick <= LatteCamera.END; tick++) {
                motion.update(rig, LattePose.RESCUE, 0, TimelineTimebase.fromLegacyTicks20(tick), 0, 0, 0, false);
                double y = motion.transforms[7];
                if (tick < LattePose.RESCUE_LAND) {
                    assertTrue(y > 0 && y < previous);
                    previous = y;
                } else assertEquals(0, y, .0001);
                assertTrue(motion.visible[rig.palm]);
            }
        }
    }

    @Test
    void oneImpactAndTwoChimesWithoutRepeating() {
        int count = 0;
        for (int i = -1; i < 1000; ++i) if (LatteSound.effect(i) != null) count++;
        assertEquals(3, count);
        assertEquals("seal", LatteSound.effect(0));
        assertEquals("landing", LatteSound.effect(LattePose.RESCUE_LAND - 4));
        assertEquals("oath", LatteSound.effect(12));
    }

    private static void inFrame(ProjectedPoint point) {
        assertTrue(Math.abs(point.ndcX()) < 1);
        assertTrue(Math.abs(point.ndcY()) < 1);
        assertTrue(Math.abs(point.ndcZ()) < 1);
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import net.minecraft.util.Vec3;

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
    void bothFiguresRemainSeparatedAndInFrameFromThePalmToTheCatch() {
        assertEquals(23, LatteCamera.CATCH);
        for (int width : new int[] { 360, 640, 1280, 1920 }) {
            for (int degrees = 0; degrees < 360; degrees += 15) {
                double dx = -2.2 * Math.sin(Math.toRadians(degrees));
                double dz = 2.2 * Math.cos(Math.toRadians(degrees));
                for (int dy = -1; dy <= 1; dy++) {
                    var stage = new LatteRescueShot(0, 0, 0, dx, dy, dz);
                    for (int side : new int[] { 1, -1 }) {
                        for (int tick = 3; tick <= LatteCamera.CATCH; tick++) {
                            double t = (double) tick / LatteCamera.CATCH;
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
    void theActualMovingPalmAndTheFlightPathStayInBothShotsUntilTheCatch() throws IOException {
        File root = new File("plan/latte/runtime/assets/gtit/latte");
        assumeTrue(root.isDirectory(), "Optional private runtime pack");
        for (int i = 0; i < LatteRig.TABBY_RIG; i++) {
            LatteRig rig;
            try (var in = Files.newInputStream(new File(root, LatteRig.NAMES[i] + ".ltv").toPath())) {
                rig = LatteRig.read(i, in);
            }
            float scale = LatteRig.visualHeight(i) / rig.height;
            for (int dy = -1; dy <= 1; dy++) {
                var stage = new LatteRescueShot(0, 0, 0, 0, dy, 2.2);
                var motion = new LatteMotion(rig);
                assertTrue(rig.palm >= 0);
                for (int tick = 0; tick <= LatteTotem.CATCH; tick++) {
                    motion.update(rig, LattePose.RESCUE, 0, TimelineTimebase.fromLegacyTicks20(tick), 0, 0, 0, false);
                    // The ward scale remains zero through tick 3.4. No icon may float above an empty palm.
                    assertEquals(tick >= 4, motion.visible[rig.palm], LatteRig.NAMES[i] + " at " + tick);
                    if (tick < 4) continue;
                    Vec3 p = LatteTotem.palm(rig, motion, 0, dy, 2.2, 180F, scale);
                    double f = LatteTotem
                        .smooth((tick - LatteTotem.RELEASE) / (double) (LatteTotem.CATCH - LatteTotem.RELEASE));
                    LatteTotem.fly(p, f, Math.sin(Math.PI * f), 0, 1.55, 0, Vec3.createVectorHelper(0, 0, 1));
                    for (int side : new int[] { 1, -1 }) {
                        var shot = stage.frame(1280, 720, stage.bearing(), side, (double) tick / LatteCamera.CATCH);
                        inFrame(new CameraBasis(shot.pose).project(shot.projection, p.xCoord, p.yCoord, p.zCoord));
                    }
                    if (tick == LatteTotem.CATCH) {
                        assertEquals(0, p.xCoord, 1e-6);
                        assertEquals(1.55, p.yCoord, 1e-6);
                        assertEquals(.65, p.zCoord, 1e-6);
                    }
                }
            }
        }
    }

    private static void inFrame(ProjectedPoint point) {
        assertTrue(Math.abs(point.ndcX()) < 1);
        assertTrue(Math.abs(point.ndcY()) < 1);
        assertTrue(Math.abs(point.ndcZ()) < 1);
    }
}

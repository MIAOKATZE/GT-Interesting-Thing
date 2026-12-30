// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.input.Keyboard.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LatteKeyLegendPropertyTest {

    @Test
    void filterWindowFollowsTheCurrentProjectedInkAndFlipsTheFramebufferY() {
        LatteKeyLegend.Bounds bounds = new LatteKeyLegend.Bounds().reset();
        LatteProjection.Lens lens = new LatteProjection.Lens(0, 0, 128, 96);
        assertTrue(bounds.left >= bounds.right);
        bounds.include(lens, -10, 5, 0);
        bounds.include(lens, 8, -2, 0);
        assertEquals(53F / 128, bounds.left);
        assertEquals(73F / 128, bounds.right);
        assertEquals(29F / 128, bounds.bottom);
        assertEquals(38F / 128, bounds.top);
        bounds.reset();
        assertTrue(bounds.left >= bounds.right && bounds.bottom >= bounds.top);
    }

    @Test
    void eachPrintablePositionHasOneDistinctBoundedStamp() {
        Set<String> drawn = new HashSet<>();
        for (int code = -1; code <= KEYBOARD_SIZE; code++) {
            String key = LatteCursorKeys.label(code);
            boolean wide = code == KEY_BACK;
            assertNull(LatteKeyLegend.get(code, !wide), key);
            float[] mark = LatteKeyLegend.get(code, wide);
            if (key.isEmpty() || code == KEY_RETURN
                || code == KEY_NUMPADENTER
                || code == KEY_SPACE
                || code == KEY_LSHIFT
                || code == KEY_RSHIFT) {
                assertNull(mark, key);
                continue;
            }
            assertNotNull(mark, key);
            assertTrue(mark.length > 0 && mark.length % 4 == 0, key);
            assertTrue(drawn.add(Arrays.toString(mark)), key);
            for (int i = 0; i < mark.length; i += 4) {
                for (int axis = 0; axis < 2; axis++) {
                    float start = mark[i + axis], end = mark[i + axis + 2];
                    assertTrue(start >= -1.00001F && end <= 1.00001F && start < end, key);
                }
            }
        }
        assertTrue(drawn.size() > 100);
    }

    @Test
    void eachPackagedCursorHasExactlyTwoCalibratedPrintingSurfaces() throws IOException {
        Path root = Paths.get("plan/latte/runtime/assets/gtit/latte");
        assumeTrue(Files.isDirectory(root), "Optional private runtime pack");
        for (int style = LatteRig.CURSOR_BASE; style < LatteRig.TOY_BASE; style++) {
            LatteRig rig;
            try (var in = Files.newInputStream(root.resolve(LatteRig.NAMES[style] + ".ltv"))) {
                rig = LatteRig.read(style, in);
            }
            LatteRig.KeyTop normal = null, wide = null;
            for (LatteRig.Bone bone : rig.bones) {
                if (bone.keyTop == null) continue;
                assertTrue(bone.palette && bone.keyTop.emblem > 0 && bone.keyTop.emblem < bone.mesh.length);
                assertTrue(bone.keyTop.height(0, -1) > bone.keyTop.height(0, 1));
                if (bone.modifier == LatteRig.Bone.LETTER) {
                    assertNull(normal);
                    normal = bone.keyTop;
                } else {
                    assertNull(wide);
                    wide = bone.keyTop;
                }
            }
            assertNotNull(normal);
            assertNotNull(wide);
            assertTrue(wide.width > normal.width && wide.rim < normal.rim);
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.asm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

import org.junit.jupiter.api.Test;

/** Verifies the reviewed ServerUtilities 2.4.22 hook boundary and synchronous fallback for unverified versions. */
class GtitBackupBoundaryPropertyTest {

    @Test
    void reviewed2422SelectsBackupTaskHookAndAllowsBackgroundSaves() {
        final boolean selected = GtitBackupLateMixinLoader.shouldSelectBackupHook(true, "2.4.22");
        assertTrue(selected);
        assertEquals(
            Collections.singletonList("backup.MixinBackupTaskWaitForInfinityCells"),
            GtitBackupLateMixinLoader.mixinsForSelection(selected));
        assertTrue(GtitBackupLateMixinLoader.canSaveInBackground(true, selected));
    }

    @Test
    void unreviewed2512FallsBackToSynchronousSavesWithoutSelectingMixin() {
        final boolean selected = GtitBackupLateMixinLoader.shouldSelectBackupHook(true, "2.5.12");
        assertFalse(selected);
        assertEquals(Collections.emptyList(), GtitBackupLateMixinLoader.mixinsForSelection(selected));
        assertFalse(GtitBackupLateMixinLoader.canSaveInBackground(true, selected));
    }

    @Test
    void absentServerUtilitiesKeepsBackgroundSavesWithoutMixin() {
        final boolean selected = GtitBackupLateMixinLoader.shouldSelectBackupHook(false, null);
        assertFalse(selected);
        assertEquals(Collections.emptyList(), GtitBackupLateMixinLoader.mixinsForSelection(selected));
        assertTrue(GtitBackupLateMixinLoader.canSaveInBackground(false, selected));
    }

    @Property
    void anyUnreviewedInstalledVersionStaysSynchronous(@ForAll String version) {
        if ("2.4.22".equals(version)) return;
        final boolean selected = GtitBackupLateMixinLoader.shouldSelectBackupHook(true, version);
        assertFalse(selected);
        assertEquals(Collections.emptyList(), GtitBackupLateMixinLoader.mixinsForSelection(selected));
        assertFalse(GtitBackupLateMixinLoader.canSaveInBackground(true, selected));
    }
}

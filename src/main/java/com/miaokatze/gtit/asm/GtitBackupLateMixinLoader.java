// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.asm;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;

/** Owns the reviewed ServerUtilities backup barrier and the resulting background-save capability. */
@LateMixin
public final class GtitBackupLateMixinLoader implements ILateMixinLoader {

    private static final String MOD_ID = "serverutilities";
    private static final String REVIEWED_VERSION = "2.4.22";
    private static final String BACKUP_MIXIN = "backup.MixinBackupTaskWaitForInfinityCells";
    private static boolean backupHookSelected;

    @Override
    public String getMixinConfig() {
        return "mixins.gtit.backup.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        final ModContainer backupMod = Loader.instance()
            .getIndexedModList()
            .get(MOD_ID);
        final String version = backupMod == null ? null : backupMod.getVersion();
        backupHookSelected = shouldSelectBackupHook(loadedMods.contains(MOD_ID), version);
        return mixinsForSelection(backupHookSelected);
    }

    static boolean shouldSelectBackupHook(boolean serverUtilitiesLoaded, String version) {
        // 2.4.22 was reviewed for ordering: saves are suspended, queued writes drain, then copying starts.
        // 2.5.12 moved drainQueuedWrites() to BackupRoutine and stays on synchronous saves until reviewed.
        return serverUtilitiesLoaded && REVIEWED_VERSION.equals(version);
    }

    static List<String> mixinsForSelection(boolean hookSelected) {
        return hookSelected ? Collections.singletonList(BACKUP_MIXIN) : Collections.emptyList();
    }

    static boolean canSaveInBackground(boolean serverUtilitiesLoaded, boolean hookSelected) {
        // Without ServerUtilities there is no external backup copy to coordinate. When it is installed,
        // only the reviewed hook permits async writes; callers consume this capability, not version strings.
        return !serverUtilitiesLoaded || hookSelected;
    }

    public static boolean canSaveInBackground() {
        return canSaveInBackground(Loader.isModLoaded(MOD_ID), backupHookSelected);
    }
}

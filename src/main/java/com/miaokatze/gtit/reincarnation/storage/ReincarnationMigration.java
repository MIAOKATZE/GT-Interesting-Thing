// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.reincarnation.storage;

import net.minecraft.world.World;

import com.miaokatze.gtit.reincarnation.core.ReincarnationStore;

/** Only finish a reservation already persisted by 2.1.x. Never elect a new receiver. */
public final class ReincarnationMigration {

    private ReincarnationMigration() {}

    public static void migrateOnce(ReincarnationStore store, ReincarnationWorldData data, String uuid,
        World overworld) {
        ReincarnationStore.LegacyRecord pending = store.readLegacyV1(uuid);
        if (pending == null) return;
        if (data == null || overworld == null || !pending.worldId.equals(data.getMigrationId())) {
            throw new ReincarnationStore.RefusedReservation("Only the original world can recover this reservation");
        }
        if (!data.isMigrated()) {
            data.setHullProgress(pending.hullProgress);
            data.setUnlockedColumns(pending.unlockedColumns);
            data.setUnlockedRows(pending.unlockedRows);
            data.setDepositedItems(pending.depositedItems);
            data.setMigrated(true);
        }
        // A failed checkpoint can leave the receipt set in memory. Persist it again before consuming.
        data.saveImmediately(overworld);
        store.consumeLegacyV1(uuid, pending.worldId);
    }
}

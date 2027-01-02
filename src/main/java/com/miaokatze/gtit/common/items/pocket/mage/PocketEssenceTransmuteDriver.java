// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.mage;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketElementStore;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceStore;
import com.miaokatze.gtit.common.items.pocket.PocketMageModes;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;

public final class PocketEssenceTransmuteDriver {

    private PocketEssenceTransmuteDriver() {}

    public static int tick(NBTTagCompound root, PocketEssenceStore ess) {
        if (!PocketUpgradeSwitches.isActive(root, PocketUpgradeType.MAGE) || !PocketMageModes.transmuteOn(root)) {
            return 0;
        }
        if (root == null || ess == null) {
            return 0;
        }
        final PocketElementStore elem = PocketElementStore.attach(root);
        if (!elem.tickDue(PocketConstants.ELEMENT_TICK_TRANSMUTE)) {
            return 0;
        }
        return transmuteAndArm(elem, ess);
    }

    static int transmuteAndArm(PocketElementStore elem, PocketEssenceStore ess) {
        final int moved = transmuteOnce(elem, ess);
        if (moved > 0 || hasPrimalStock(ess)) {
            elem.armTick(PocketConstants.ELEMENT_TICK_TRANSMUTE, PocketConstants.MAGE_SECOND_INTERVAL_TICKS);
        }
        return moved;
    }

    private static boolean hasPrimalStock(PocketEssenceStore ess) {
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            if (ess.get(tag) > 0) {
                return true;
            }
        }
        return false;
    }

    public static int transmuteOnce(PocketElementStore elem, PocketEssenceStore ess) {
        if (elem == null || ess == null) {
            return 0;
        }
        final int batch = PocketConstants.MAGE_TRANSMUTE_POINTS_PER_BATCH;
        if (batch <= 0) {
            return 0;
        }
        int moved = 0;
        for (String tag : PocketConstants.PRIMAL_TAGS) {
            if (ess.get(tag) < batch || elem.roomFor(tag) < batch) {
                continue;
            }
            final int taken = ess.extract(tag, batch);
            if (taken <= 0) {
                continue;
            }
            moved += elem.add(tag, taken);
        }
        return moved;
    }
}

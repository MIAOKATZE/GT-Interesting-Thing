// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.channel;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketRuntimeSession;
import com.miaokatze.gtit.common.items.pocket.PocketSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;

public final class PocketChannelSessions {

    private PocketChannelSessions() {}

    public static PocketInventory parseCarrierInventory(ItemStack carrier) {
        return PocketInventory.readFrom(carrier == null ? null : carrier.getTagCompound());
    }

    public static PocketSession restoreIfBound(EntityPlayer player, ItemStack carrier) {
        if (player == null || carrier == null) {
            return null;
        }
        final UUID uuid = player.getGameProfile() == null ? null
            : player.getGameProfile()
                .getId();
        if (uuid == null) {
            return null;
        }
        if (!PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.CHANNEL_PERSIST)) {
            return null;
        }
        final NBTTagCompound root = carrier.getTagCompound();
        // Fast path for an installed, enabled but unbound upgrade. Decode only once when genuinely bound.
        if (root == null || !root.hasKey(PocketConstants.BOUND_CELLS, 9)
            || root.getTagList(PocketConstants.BOUND_CELLS, 10)
                .tagCount() == 0) {
            return null;
        }
        final PocketInventory inventory = PocketInventory.tryReadFrom(root);
        if (inventory == null) return null;
        if (inventory.bindings()
            .isEmpty()) {
            return null;
        }
        final PocketRuntimeSession session = new PocketRuntimeSession(
            () -> player,
            () -> null,
            -1,
            carrier,
            false,
            false,
            inventory);
        PocketSessions.register(session);
        return session;
    }

}

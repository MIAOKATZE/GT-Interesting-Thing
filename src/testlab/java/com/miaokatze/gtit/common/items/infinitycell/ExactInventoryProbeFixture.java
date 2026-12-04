// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

import java.math.BigInteger;
import java.util.LinkedHashMap;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.api.storage.data.IAEItemStack;

/** A wide boundary fixture for an isolated Testlab world, decoded by the production inventory. */
public final class ExactInventoryProbeFixture {

    public static final String EXACT = "gtitExactStoredAmount";

    private ExactInventoryProbeFixture() {}

    public static void seed(String uuid, IAEItemStack item, BigInteger amount) {
        final StorageManager manager = StorageManager.getInstance();
        final DataStorage storage = manager.getStorage(uuid, InfinityStackTypes.ITEM_STACK_TYPE);
        if (!storage.isEmpty() || storage.hasUnresolvedEntries())
            throw new IllegalStateException("Fixture already used");
        final NBTTagCompound payload = new NBTTagCompound();
        item.copy()
            .setStackSize(Long.MAX_VALUE)
            .writeToNBT(payload);
        final NBTTagCompound entry = InfinityItemIdentity.write(item, payload);
        entry.setString(EXACT, amount.toString());
        final NBTTagList list = new NBTTagList();
        list.appendTag(entry);
        storage.load(list, false, true, new LinkedHashMap<>());
        if (storage.hasUnresolvedEntries()) throw new IllegalStateException("Wide fixture was not decoded");
        manager.postChanges(storage);
    }
}

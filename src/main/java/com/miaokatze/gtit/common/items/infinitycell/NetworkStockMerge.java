// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;

/** Saturates positive stock contributions to an AE inventory snapshot. */
public final class NetworkStockMerge {

    private NetworkStockMerge() {}

    public static <T extends IAEStack<T>> T contribution(IItemList<T> destination, T incoming) {
        if (incoming == null || incoming.getStackSize() <= 0) return incoming;
        final T existing = destination.findPrecise(incoming);
        if (existing == null || existing.getStackSize() <= 0) return incoming;
        final long room = Long.MAX_VALUE - existing.getStackSize();
        if (incoming.getStackSize() <= room) return incoming;
        // Preserve crafting and requestable fields for the native add, even if stock contributes zero.
        return incoming.copy()
            .setStackSize(room);
    }
}

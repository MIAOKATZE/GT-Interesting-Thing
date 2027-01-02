// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

public enum PocketReceipt {

    OK,

    PARTIAL,

    FILTER_REJECTED,

    FULL,

    TARGET_FULL,

    NO_ACCESS,

    LOST,

    NO_CHANNEL;

    public boolean moved() {
        return this == OK || this == PARTIAL;
    }

    public boolean stopsBatch() {
        return this != OK;
    }

    public boolean stopsInjectBatch() {
        return this == LOST || this == NO_ACCESS;
    }

    public boolean stopsExtractBatch() {
        return this == LOST || this == NO_ACCESS;
    }

    public static PocketReceipt classify(boolean resolved, boolean hasWriteAccess, boolean acceptable, long requested,
        long leftover) {
        if (!resolved) {
            return LOST;
        }
        if (requested <= 0L || leftover <= 0L) {
            return OK;
        }
        if (!hasWriteAccess) {
            return NO_ACCESS;
        }
        if (!acceptable) {
            return FILTER_REJECTED;
        }
        return leftover >= requested ? FULL : PARTIAL;
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Collections;
import java.util.List;

public interface PocketChannelOps {

    enum SourceKind {
        ITEM,
        FLUID,
        ESSENCE
    }

    final class SourceSlot {

        public final int slot;

        public final String contentKey;

        public final int count;

        public final SourceKind kind;

        public SourceSlot(int slot, String contentKey, int count) {
            this(slot, contentKey, count, SourceKind.ITEM);
        }

        public SourceSlot(int slot, String contentKey, int count, SourceKind kind) {
            this.slot = slot;
            this.contentKey = contentKey == null ? "" : contentKey;
            this.count = count;
            this.kind = kind == null ? SourceKind.ITEM : kind;
        }
    }

    final class Delta {

        public final String diskuuid;
        public final String typeId;
        public final String contentKey;
        public final long amount;

        public Delta(String diskuuid, String typeId, String contentKey, long amount) {
            this.diskuuid = diskuuid;
            this.typeId = typeId;
            this.contentKey = contentKey;
            this.amount = amount;
        }
    }

    final class Outcome {

        public final PocketReceipt receipt;
        public final int moved;
        final String typeId;
        final long units;

        public Outcome(PocketReceipt receipt, int moved) {
            this(receipt, moved, null, moved);
        }

        Outcome(PocketReceipt receipt, int moved, String typeId, long units) {
            this.typeId = typeId;
            this.units = units;
            this.receipt = receipt == null ? PocketReceipt.LOST : receipt;
            this.moved = Math.max(0, moved);
        }

        public static Outcome of(PocketReceipt receipt, int moved) {
            return new Outcome(receipt, moved);
        }
    }

    Outcome NOTHING = new Outcome(PocketReceipt.OK, 0);

    List<SourceSlot> NO_SOURCES = Collections.emptyList();

    long nowMs();

    long currentTick();

    boolean isCellLost(String diskuuid);

    List<String> channelIdsOf(String diskuuid);

    SourceKind kindOfChannel(String typeId);

    List<SourceSlot> snapshotSources();

    Outcome inject(SourceSlot source, String diskuuid, String typeId);

    Outcome extract(PocketFilterConfig.Filter filter, String diskuuid, int count);

    void announce(List<Delta> deltas);
}

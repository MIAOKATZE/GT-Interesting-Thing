// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;

/** Build the wire image only after a configuration change, shared by all MUI value getters. */
final class PocketFilterSnapshot {

    private final String[] parts = new String[NekoPocketPanel.GHOST_PART_COUNT];
    private PocketFilterConfig source;
    private long version;
    private String flags;

    String part(PocketFilterConfig filters, int index) {
        refresh(filters);
        return parts[index];
    }

    String flags(PocketFilterConfig filters) {
        refresh(filters);
        return flags;
    }

    private void refresh(PocketFilterConfig filters) {
        if (filters == source && filters.revision() == version) return;
        for (int n = 0; n < parts.length; n++) {
            parts[n] = NekoPocketPanel.ghostBlobPartOf(filters, n);
        }
        flags = PocketGhostRequest.flagsBlobOf(filters);
        source = filters;
        version = filters.revision();
    }
}

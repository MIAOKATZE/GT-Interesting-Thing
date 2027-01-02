// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PocketRotationCursor {

    private final Map<String, String> lastServed = new LinkedHashMap<>();

    private final Map<String, String> injectStartedAt = new LinkedHashMap<>();

    public String next(String disk, List<String> channels) {
        int index = advance(lastServed, disk, channels);
        return index < 0 ? null : channels.get(index);
    }

    public int nextInjectStart(String disk, List<String> channels) {
        return advance(injectStartedAt, disk, channels);
    }

    // Store the type id instead of a positional index. AE can recreate or reorder its handlers.
    private int advance(Map<String, String> positions, String disk, List<String> channels) {
        if (channels == null || channels.isEmpty()) return -1;
        if (disk == null || disk.isEmpty()) return 0;
        if (!positions.containsKey(disk) && positions.size() >= PocketConstants.MAX_ROTATION_ENTRIES) {
            positions.remove(
                positions.keySet()
                    .iterator()
                    .next());
        }
        String last = positions.get(disk);
        int index = last == null ? 0 : (channels.indexOf(last) + 1) % channels.size();
        positions.put(disk, channels.get(index));
        return index;
    }

    public String lastServedOf(String diskuuid) {
        return diskuuid == null ? null : lastServed.get(diskuuid);
    }

    public String lastInjectStartOf(String diskuuid) {
        return diskuuid == null ? null : injectStartedAt.get(diskuuid);
    }

    public void forget(String diskuuid) {
        if (diskuuid != null) {
            lastServed.remove(diskuuid);
            injectStartedAt.remove(diskuuid);
        }
    }

    public void reset() {
        lastServed.clear();
        injectStartedAt.clear();
    }

    public int trackedCells() {
        return lastServed.size();
    }
}

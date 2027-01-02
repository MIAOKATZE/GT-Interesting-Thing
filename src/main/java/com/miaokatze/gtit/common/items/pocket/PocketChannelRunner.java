// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.miaokatze.gtit.common.items.pocket.PocketChannelOps.Delta;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps.Outcome;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps.SourceKind;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps.SourceSlot;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Filter;

/** One snapshot and one signed network update per batch. Push and refill have independent quotas. */
public final class PocketChannelRunner {

    public static final class Report {

        public int pairsServed;
        public int transferred;
        public int filterRejected;
        public int full;
        public int targetFull;
        public int noAccess;
        public int lost;
        public int noChannel;
        public int essenceNoChannel;
        public PocketReceipt lastReceipt;

        public boolean didWork() {
            return transferred > 0;
        }

        public int failures() {
            return filterRejected + full + targetFull + noAccess + lost + essenceNoChannel;
        }

        private void record(PocketReceipt receipt, boolean essence) {
            if (lastReceipt == null || !failed(lastReceipt) || failed(receipt)) lastReceipt = receipt;
            switch (receipt) {
                case FILTER_REJECTED -> filterRejected++;
                case FULL -> full++;
                case TARGET_FULL -> targetFull++;
                case NO_ACCESS -> noAccess++;
                case LOST -> lost++;
                case NO_CHANNEL -> {
                    noChannel++;
                    if (essence) essenceNoChannel++;
                }
                default -> {}
            }
        }

        private boolean failed(PocketReceipt receipt) {
            return !receipt.moved() && receipt != PocketReceipt.NO_CHANNEL;
        }
    }

    private final PocketChannelOps ops;
    private final PocketRotationCursor rotation;
    private final int limit;
    private final Report report = new Report();
    private final Map<List<String>, Long> changes = new LinkedHashMap<>();

    private PocketChannelRunner(PocketChannelOps ops, PocketRotationCursor rotation, int limit) {
        this.ops = ops;
        this.rotation = rotation;
        this.limit = limit;
    }

    public static Report runInjectBatch(PocketCellBindings bindings, PocketChannelOps ops, int pairLimit,
        PocketFilterConfig filters) {
        return runDualPhase(bindings, null, filters, false, ops, pairLimit);
    }

    public static Report runRefillBatch(PocketCellBindings bindings, PocketRotationCursor rotation,
        PocketFilterConfig filters, PocketChannelOps ops, int pairLimit, int amountPerFilter) {
        return new PocketChannelRunner(ops, rotation, pairLimit)
            .run(bindings, PocketChannelOps.NO_SOURCES, filters, amountPerFilter);
    }

    static Report runDualPhase(PocketCellBindings bindings, PocketRotationCursor rotation, PocketFilterConfig filters,
        boolean refillPhase, PocketChannelOps ops, int pairLimit) {
        if (bindings == null || bindings.isEmpty() || pairLimit <= 0) return new Report();
        return run(bindings, rotation, filters, refillPhase, ops, pairLimit, ops.snapshotSources());
    }

    static Report run(PocketCellBindings bindings, PocketRotationCursor rotation, PocketFilterConfig filters,
        boolean refillPhase, PocketChannelOps ops, int pairLimit, List<SourceSlot> sources) {
        return new PocketChannelRunner(ops, rotation, pairLimit)
            .run(bindings, sources, filters, refillPhase ? PocketConstants.REFILL_AMOUNT_PER_FILTER_UNBOUNDED : 0);
    }

    private Report run(PocketCellBindings bindings, List<SourceSlot> sources, PocketFilterConfig filters, int quota) {
        if (bindings == null || bindings.isEmpty() || limit <= 0) return report;
        final List<Filter> pulls = new ArrayList<>();
        final Set<String> retained = new HashSet<>();
        if (filters != null) {
            for (Filter filter : filters.filters()) {
                if (quota > 0 && filters.pullsFromCell(filter.kind(), filter.slotIndex())) pulls.add(filter);
                // Items are retained by slot in the snapshot. Fluids and aspects are retained by payload.
                if (filter instanceof PocketFilterConfig.FluidFilter) retained.add(filter.key());
                if (filter instanceof PocketFilterConfig.EssenceFilter essence) {
                    retained.add(PocketFilterConfig.essenceKey("", essence.tag));
                }
            }
        }
        final Map<SourceKind, List<SourceSlot>> uploads = new EnumMap<>(SourceKind.class);
        if (sources != null) {
            for (SourceSlot source : sources) {
                if (source == null || source.count <= 0 || source.contentKey.isEmpty()) continue;
                String key = source.contentKey;
                if (source.kind == SourceKind.ESSENCE && !retained.isEmpty()
                    && PocketFilterConfig.parseKey(key) instanceof PocketFilterConfig.EssenceFilter essence) {
                    key = PocketFilterConfig.essenceKey("", essence.tag);
                }
                if (!retained.contains(key)) uploads.computeIfAbsent(source.kind, k -> new ArrayList<>())
                    .add(source);
            }
        }
        if (uploads.isEmpty() && pulls.isEmpty()) return report;
        int refillPairs = 0;
        int uploadPairs = 0;
        int visited = 0;
        try {
            for (String disk : bindings.cells()) {
                if (++visited > PocketConstants.ALLOWED_BOUND_CELLS) break;
                if (ops.isCellLost(disk)) {
                    report.record(PocketReceipt.LOST, false);
                    continue;
                }
                final List<String> ids = ops.channelIdsOf(disk);
                if (ids == null || ids.isEmpty()) {
                    report.record(PocketReceipt.NO_CHANNEL, false);
                    continue;
                }
                if (!uploads.isEmpty() && uploadPairs < limit) {
                    uploadPairs += upload(disk, ids, uploads, limit - uploadPairs);
                }
                if (!pulls.isEmpty() && refillPairs < limit) {
                    refillPairs++;
                    final String first = rotation == null ? ids.get(0) : rotation.next(disk, ids);
                    report.pairsServed++;
                    for (Filter filter : pulls) {
                        Outcome result = ops.extract(filter, disk, quota);
                        if (result == null) continue;
                        add(
                            disk,
                            first,
                            filter.key(),
                            result,
                            true,
                            filter instanceof PocketFilterConfig.EssenceFilter);
                        if (result.receipt.stopsExtractBatch()) break;
                    }
                }
            }
        } finally {
            flush();
        }
        return report;
    }

    private int upload(String disk, List<String> ids, Map<SourceKind, List<SourceSlot>> uploads, int available) {
        int used = 0;
        final int start = rotation == null ? 0 : rotation.nextInjectStart(disk, ids);
        boolean essenceRoute = false;
        for (int i = 0; i < ids.size() && used < available; i++) {
            final String typeId = ids.get((start + i) % ids.size());
            if (typeId == null || typeId.isEmpty()) continue;
            final SourceKind kind = ops.kindOfChannel(typeId);
            if (kind == null || kind == SourceKind.ESSENCE) essenceRoute = true;
            if (kind != null && !uploads.containsKey(kind)) continue;
            used++;
            report.pairsServed++;
            // Unknown third-party types must be probed by the adapter.
            pair: for (Map.Entry<SourceKind, List<SourceSlot>> group : uploads.entrySet()) {
                if (kind != null && kind != group.getKey()) continue;
                for (SourceSlot source : group.getValue()) {
                    Outcome result = ops.inject(source, disk, typeId);
                    if (result == null) continue;
                    add(disk, typeId, source.contentKey, result, false, source.kind == SourceKind.ESSENCE);
                    if (result.receipt.stopsInjectBatch()) break pair;
                }
            }
        }
        if (!essenceRoute && uploads.containsKey(SourceKind.ESSENCE)) {
            for (SourceSlot ignored : uploads.get(SourceKind.ESSENCE)) report.record(PocketReceipt.NO_CHANNEL, true);
        }
        return used;
    }

    private void add(String disk, String type, String key, Outcome result, boolean pull, boolean essence) {
        report.record(result.receipt, essence);
        if (result.moved == 0) return;
        report.transferred = (int) Math.min(Integer.MAX_VALUE, (long) report.transferred + result.moved);
        // AE reports native units. In particular a single essentia point can represent multiple AE units.
        String id = result.typeId == null ? type : result.typeId;
        changes.merge(Arrays.asList(disk, id, key), pull ? -result.units : result.units, Long::sum);
    }

    private void flush() {
        if (changes.isEmpty()) return;
        final List<Delta> deltas = new ArrayList<>(changes.size());
        changes.forEach(
            (key, amount) -> { if (amount != 0L) deltas.add(new Delta(key.get(0), key.get(1), key.get(2), amount)); });
        if (!deltas.isEmpty()) ops.announce(deltas);
    }
}

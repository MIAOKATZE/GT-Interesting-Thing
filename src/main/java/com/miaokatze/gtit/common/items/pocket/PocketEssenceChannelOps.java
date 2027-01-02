// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Collections;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.items.infinitycell.InfinityStackTypes;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;

final class PocketEssenceChannelOps {

    private PocketEssenceChannelOps() {}

    static PocketChannelOps.Outcome injectEssenceSource(PocketAeChannelOps ops, PocketChannelOps.SourceSlot source,
        String disk, String typeId) {
        final IAEStackType<?> type = InfinityStackTypes.byId(typeId);
        if (type == null
            || !(PocketFilterConfig.parseKey(source.contentKey) instanceof PocketFilterConfig.EssenceFilter aspect))
            return PocketChannelOps.NOTHING;
        final String tag = aspect.tag;
        int stock = ops.session()
            .essence()
            .get(tag);
        if (stock <= 0) return PocketChannelOps.NOTHING;
        final IAEStack<?> probe = EssenceNativeChannels.nativeProbe(type, tag);
        if (probe == null || probe.getStackSize() <= 0L)
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        final long unit = probe.getStackSize();
        long units = channelUnitsForPoints(Math.min(source.count, stock), unit);
        int points = pointsFromUnits(units, unit);
        if (points <= 0) return PocketChannelOps.NOTHING;
        return ops.send(
            source,
            disk,
            type,
            probe.copy()
                .setStackSize(units),
            runtime -> runtime.reserveOutgoingEssence(tag, points, disk + "#" + typeId),
            left -> exactPoints(left, unit));
    }

    private static int exactPoints(long units, long unit) {
        int points = pointsFromUnits(units, unit);
        if (channelUnitsForPoints(points, unit) != units)
            throw new IllegalStateException("Non-integral aspect transfer");
        return points;
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    static PocketChannelOps.Outcome extractEssence(PocketAeChannelOps ops, PocketFilterConfig.EssenceFilter filter,
        String disk, int count, PocketRuntimeSession runtime) {
        final IAEStackType<?> type = InfinityStackTypes.byId(filter.typeId);
        final PocketEssenceStore store = runtime.essence();
        if (type == null || store == null) return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        int cap = PocketFilterConfig.resolveCapStackAware(filter, 0, runtime.storageStackUpgraded());
        int points = PocketAeChannelOps.demand(count, store.roomFor(filter.tag), store.get(filter.tag), cap);
        if (points <= 0) return PocketChannelOps.NOTHING;
        IAEStack<?> perCarrier = essenceStackFor(
            type,
            TaumCompat.newFilledContainer(filter.tag, PocketConstants.ESSENCE_OUT_UNIT_POINTS));
        if (perCarrier == null || perCarrier.getStackSize() <= 0L)
            return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        final long unit = perCarrier.getStackSize();
        final long requested = channelUnitsForPoints(points, unit);
        if (requested <= 0L) return PocketChannelOps.NOTHING;
        IMEInventoryHandler handler = ops.handlerOfCached(ops.foundOfCached(disk), type, disk);
        if (handler == null) return new PocketChannelOps.Outcome(PocketReceipt.NO_CHANNEL, 0);
        if (!handler.getAccess()
            .hasPermission(AccessRestriction.READ)) return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);

        IAEStack<?> request = perCarrier.copy()
            .setStackSize(requested);
        long available = PocketAeChannelOps.checkedUnits(
            request,
            handler.extractItems(request.copy(), Actionable.SIMULATE, PocketAeChannelOps.actionSource()));
        long whole = channelUnitsForPoints(pointsFromUnits(available, unit), unit);
        if (whole <= 0L) return PocketChannelOps.NOTHING;
        PocketTransferReservation ticket = PocketTransferReservation
            .essence(filter.tag, pointsFromUnits(whole, unit), disk + "#" + type.getId());
        if (!runtime.prepareIncoming(ticket)) return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        request.setStackSize(whole);
        long actual = PocketAeChannelOps.checkedUnits(
            request,
            handler.extractItems(request.copy(), Actionable.MODULATE, PocketAeChannelOps.actionSource()));
        if (actual == 0) {
            runtime.completeIncoming(ticket, 0);
            return PocketChannelOps.NOTHING;
        }
        int received = exactPoints(actual, unit);
        int credited = store.putAll(Collections.singletonMap(filter.tag, received));
        if (credited > 0) runtime.markDirty();
        runtime.completeIncoming(ticket, received - credited);
        ops.rememberPrototype(filter.key(), request);
        return new PocketChannelOps.Outcome(
            credited == received ? PocketReceipt.OK : PocketReceipt.PARTIAL,
            received,
            type.getId(),
            actual);
    }

    private static IAEStack<?> essenceStackFor(IAEStackType<?> type, ItemStack carrier) {
        return EssenceNativeChannels.channelStackFromContainer(type, carrier);
    }

    static int carriersFromUnits(long availableUnits, long unitPerCarrier, int wantCarriers) {
        if (availableUnits <= 0L || unitPerCarrier <= 0L || wantCarriers <= 0) {
            return 0;
        }
        final long whole = availableUnits / unitPerCarrier;
        return whole <= 0L ? 0 : (int) Math.min((long) wantCarriers, whole);
    }

    static long unitsForCarriers(int carriers, long unitPerCarrier) {
        return carriers <= 0 || unitPerCarrier <= 0L ? 0L : (long) carriers * unitPerCarrier;
    }

    static long channelUnitsForPoints(int points, long unitsPerPhial) {
        if (points <= 0 || unitsPerPhial <= 0L) {
            return 0L;
        }
        final long perPoint = unitsPerPoint(unitsPerPhial);
        if (perPoint <= 0L) {
            return unitsForCarriers(TaumDistillRules.phialCountFor(points), unitsPerPhial);
        }
        final int step = PocketConstants.ESSENCE_CHANNEL_UNIT_POINTS;
        final int whole = step <= 0 ? 0 : points - points % step;
        return (long) whole * perPoint;
    }

    static int pointsFromUnits(long units, long unitsPerPhial) {
        if (units <= 0L || unitsPerPhial <= 0L) {
            return 0;
        }
        final long perPoint = unitsPerPoint(unitsPerPhial);
        final long points = perPoint <= 0L
            ? (long) carriersFromUnits(units, unitsPerPhial, Integer.MAX_VALUE)
                * PocketConstants.ESSENCE_OUT_UNIT_POINTS
            : units / perPoint;
        return points > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) points;
    }

    static boolean channelTierExact(long unitsPerPhial) {
        return unitsPerPhial > 0L && unitsPerPoint(unitsPerPhial) > 0L;
    }

    private static long unitsPerPoint(long unitsPerPhial) {
        final int perPhial = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        return perPhial <= 0 || unitsPerPhial % perPhial != 0L ? 0L : unitsPerPhial / perPhial;
    }
}

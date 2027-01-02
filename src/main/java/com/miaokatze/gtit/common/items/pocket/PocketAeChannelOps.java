// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongToIntFunction;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.common.items.infinitycell.InfinityStackTypes;
import com.miaokatze.gtit.util.NbtBase64Util;

import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.implementations.tiles.IChestOrDrive;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.util.item.AEItemStack;

@SuppressWarnings({ "rawtypes", "unchecked" })
public final class PocketAeChannelOps implements PocketChannelOps {

    private static final Logger LOG = LogManager.getLogger("gtit");

    private static final BaseActionSource SOURCE = new BaseActionSource();

    private static final String ESSENTIA_CHANNEL_ID = "essentia";

    private final EntityPlayer player;

    private final ItemStack pocket;
    private final PocketCellProbe probe;

    private final PocketSession session;

    private final Map<String, IAEStack<?>> prototypes = new HashMap<>();

    private String cachedFoundId;

    private Found cachedFound;

    private String cachedHandlerKey;

    private IMEInventoryHandler cachedHandler;

    private long cachedTick = Long.MIN_VALUE;

    public PocketAeChannelOps(EntityPlayer player, ItemStack pocket) {
        this(player, pocket, PocketCellProbe.INSTANCE, null);
    }

    public PocketAeChannelOps(EntityPlayer player, ItemStack pocket, PocketSession session) {
        this(player, pocket, PocketCellProbe.INSTANCE, session);
    }

    PocketAeChannelOps(EntityPlayer player, ItemStack pocket, PocketCellProbe probe) {
        this(player, pocket, probe, null);
    }

    public PocketAeChannelOps(EntityPlayer player, ItemStack pocket, PocketCellProbe probe, PocketSession session) {
        this.player = player;
        this.pocket = pocket;
        this.probe = probe == null ? PocketCellProbe.INSTANCE : probe;
        this.session = session;
    }

    PocketSession session() {
        return session;
    }

    static BaseActionSource actionSource() {
        return SOURCE;
    }

    @Override
    public long nowMs() {
        return System.currentTimeMillis();
    }

    @Override
    public long currentTick() {
        return player == null ? 0L : player.ticksExisted;
    }

    @Override
    public boolean isCellLost(String diskuuid) {
        return !probe.isResolvable(diskuuid);
    }

    @Override
    public List<String> channelIdsOf(String diskuuid) {
        final List<String> ids = new ArrayList<>(3);
        final Found found = foundOfCached(diskuuid);
        if (found == null) {
            return ids;
        }

        for (final IAEStackType<?> type : InfinityStackTypes.allSupportedTypes()) {
            if (handlerOf(found, type) != null) {
                ids.add(type.getId());
            }
        }
        return ids;
    }

    @Override
    public SourceKind kindOfChannel(String typeId) {
        if (typeId == null || typeId.isEmpty()) {
            return null;
        }
        final IAEStackType<?> type = InfinityStackTypes.byId(typeId);
        if (type == InfinityStackTypes.ITEM_STACK_TYPE) {
            return SourceKind.ITEM;
        }
        if (type == InfinityStackTypes.FLUID_STACK_TYPE) {
            return SourceKind.FLUID;
        }
        if (ESSENTIA_CHANNEL_ID.equals(typeId)) {
            return SourceKind.ESSENCE;
        }
        return null;
    }

    @Override
    public List<SourceSlot> snapshotSources() {
        final List<SourceSlot> slots = new ArrayList<>();
        if (session == null) {
            return NO_SOURCES;
        }
        invalidateBatchCache();
        cachedTick = currentTick();
        final int size = session.storageSlots();
        for (int i = 0; i < size; i++) {
            final ItemStack stack = session.storageStackAt(i);
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            if (pocket != null && stack == pocket) {
                continue;
            }
            if (session.isStorageGhostDeclared(i)) {
                continue;
            }
            if (session.filters()
                .blocksUpload(PocketFilterConfig.Kind.ITEM, i)) {
                continue;
            }
            slots.add(new SourceSlot(i, contentKey(stack), stack.stackSize));
        }
        appendFluidSources(slots);
        appendEssenceSources(slots);
        return slots;
    }

    private void appendFluidSources(List<SourceSlot> slots) {
        final int tanks = session.fluidTankCount();
        for (int tank = 0; tank < tanks; tank++) {
            final FluidStack fluid = session.fluidInTank(tank);
            if (fluid == null || fluid.amount <= 0 || fluid.getFluid() == null) {
                continue;
            }
            if (session.filters()
                .blocksUpload(PocketFilterConfig.Kind.FLUID, tank)) {
                continue;
            }
            slots.add(
                new SourceSlot(
                    tank,
                    PocketFilterConfig.fluidKey(
                        fluid.getFluid()
                            .getName()),
                    fluid.amount,
                    SourceKind.FLUID));
        }
    }

    private void appendEssenceSources(List<SourceSlot> slots) {
        for (Map.Entry<String, Integer> entry : session.essenceStock()
            .entrySet()) {
            final String tag = entry.getKey();
            final Integer points = entry.getValue();
            if (tag == null || tag.isEmpty() || points == null || points <= 0) {
                continue;
            }
            final int cell = session.essence()
                .cellOf(tag);
            if (cell >= 0 && session.filters()
                .blocksUpload(PocketFilterConfig.Kind.ESSENCE, cell)) {
                continue;
            }
            slots.add(
                new SourceSlot(
                    PocketConstants.FILTER_SLOT_UNSET,
                    PocketFilterConfig.essenceKey("", tag),
                    points,
                    SourceKind.ESSENCE));
        }
    }

    public static String contentKey(ItemStack stack) {
        if (stack == null) {
            return "";
        }
        final Item item = stack.getItem();
        if (item == null) {
            return "";
        }
        final NBTTagCompound data = stack.stackTagCompound;
        final String nbt = data == null || data.hasNoTags() ? "" : NbtBase64Util.nbtToBase64(data);
        return PocketFilterConfig.itemKey(Item.getIdFromItem(item), stack.getItemDamage(), nbt == null ? "" : nbt);
    }

    private void invalidateBatchCache() {
        cachedFoundId = null;
        cachedFound = null;
        cachedHandlerKey = null;
        cachedHandler = null;
        cachedTick = Long.MIN_VALUE;
        prototypes.clear();
    }

    Found foundOfCached(String diskuuid) {
        touchCacheTick();
        if (diskuuid == null) {
            return null;
        }
        if (diskuuid.equals(cachedFoundId)) {
            return cachedFound;
        }
        final Found found = foundOf(diskuuid);
        cachedFoundId = diskuuid;
        cachedFound = found;
        return found;
    }

    IMEInventoryHandler handlerOfCached(Found found, IAEStackType<?> type, String diskuuid) {
        if (found == null || type == null) {
            return null;
        }
        final String key = diskuuid + '#' + type.getId();
        if (key.equals(cachedHandlerKey)) {
            return cachedHandler;
        }
        final IMEInventoryHandler handler = handlerOf(found, type);
        cachedHandlerKey = key;
        cachedHandler = handler;
        return handler;
    }

    private void touchCacheTick() {
        if (player == null) {
            if (cachedFound != null || cachedHandler != null) {
                invalidateBatchCache();
            }
            return;
        }
        final long tick = currentTick();
        if (tick != cachedTick) {
            invalidateBatchCache();
            cachedTick = tick;
        }
    }

    public static ItemStack stackFromContentKey(String contentKey, int count) {
        return stackOfKey(contentKey, count);
    }

    private static ItemStack stackOfKey(String contentKey, int count) {
        final PocketFilterConfig.Filter parsed = PocketFilterConfig.parseKey(contentKey);
        if (!(parsed instanceof PocketFilterConfig.ItemFilter item)) {
            return null;
        }
        final Item raw = Item.getItemById(item.itemId);
        if (raw == null) {
            return null;
        }
        final ItemStack stack = new ItemStack(raw, Math.max(1, count), item.meta);
        final NBTTagCompound data = NbtBase64Util.nbtFromBase64(item.nbtString);
        if (data == null && !item.nbtString.isEmpty()) return null;
        if (data != null) {
            stack.setTagCompound(data);
        }
        return stack;
    }

    @Override
    public Outcome inject(SourceSlot source, String disk, String typeId) {
        if (session == null || source == null || source.count <= 0) return NOTHING;
        try {
            return switch (source.kind) {
                case ITEM -> uploadItem(source, disk, typeId);
                case FLUID -> PocketFluidChannelOps.injectFluidSource(this, source, disk, typeId);
                case ESSENCE -> PocketEssenceChannelOps.injectEssenceSource(this, source, disk, typeId);
            };
        } catch (RuntimeException | LinkageError failure) {
            LOG.error("[Pocket] Upload failed for {}#{}", disk, typeId, failure);
            return new Outcome(PocketReceipt.NO_ACCESS, 0);
        }
    }

    private Outcome uploadItem(SourceSlot source, String disk, String typeId) {
        if (!InfinityStackTypes.ITEM_STACK_TYPE.getId()
            .equals(typeId)) return NOTHING;
        ItemStack stack = session.storageStackAt(source.slot);
        if (stack == null || stack.stackSize <= 0 || !contentKey(stack).equals(source.contentKey)) return NOTHING;
        int limit = PocketInventory.effectiveStorageLimit(session.storageStackUpgradeCount(), stack);
        int count = Math.min(source.count, Math.min(stack.stackSize, limit));
        IAEItemStack request = AEItemStack.create(copyOf(stack, count));
        if (request == null) return new Outcome(PocketReceipt.LOST, 0);
        return send(
            source,
            disk,
            InfinityStackTypes.ITEM_STACK_TYPE,
            request,
            runtime -> contentKey(stack).equals(source.contentKey)
                ? runtime.reserveOutgoingItem(source.slot, stack, count, disk + "#" + typeId)
                : null,
            Math::toIntExact);
    }

    /** The external call is the point of no return. Only an exact, validated remainder can be refunded. */
    Outcome send(SourceSlot source, String disk, IAEStackType<?> type, IAEStack<?> request,
        Function<PocketRuntimeSession, PocketTransferReservation> reserve, LongToIntFunction decode) {
        IMEInventoryHandler handler = handlerOfCached(foundOfCached(disk), type, disk);
        if (handler == null) return new Outcome(PocketReceipt.NO_CHANNEL, 0);
        if (!(session instanceof PocketRuntimeSession runtime) || !handler.getAccess()
            .hasPermission(AccessRestriction.WRITE)) return new Outcome(PocketReceipt.NO_ACCESS, 0);
        if (!handler.canAccept(request.copy())) return new Outcome(PocketReceipt.FILTER_REJECTED, 0);
        final long units = request.getStackSize();
        if (units <= 0) return NOTHING;
        rememberPrototype(source.contentKey, request);
        final PocketTransferReservation ticket = reserve.apply(runtime);
        if (ticket == null) return new Outcome(PocketReceipt.NO_ACCESS, 0);
        try {
            IAEStack<?> leftover = handler.injectItems(request.copy(), Actionable.MODULATE, SOURCE);
            long left = checkedUnits(request, leftover);
            int refused = decode.applyAsInt(left);
            runtime.completeOutgoing(ticket, refused);

            return new Outcome(
                PocketReceipt.classify(true, true, true, units, left),
                Math.toIntExact(ticket.offered - refused),
                type.getId(),
                units - left);
        } catch (RuntimeException | LinkageError unknown) {
            runtime.retainUnknownOutgoing(ticket, unknown);
            return new Outcome(PocketReceipt.NO_ACCESS, 0);
        }
    }

    static long checkedUnits(IAEStack<?> request, IAEStack<?> result) {
        if (result == null) return 0L;
        long units = result.getStackSize();
        boolean same = request instanceof IAEFluidStack fluid
            ? result instanceof IAEFluidStack other && fluid.getFluidStack()
                .isFluidEqual(other.getFluidStack())
            : result.isSameType(request);
        if (!same || units < 0 || units > request.getStackSize())
            throw new IllegalStateException("AE transfer returned invalid type or amount");
        return units;
    }

    @Override
    public Outcome extract(PocketFilterConfig.Filter filter, String disk, int count) {
        if (filter == null || count <= 0) return NOTHING;
        if (!(session instanceof PocketRuntimeSession runtime) || !runtime.beginIncoming())
            return new Outcome(PocketReceipt.NO_ACCESS, 0);
        try {
            if (filter instanceof PocketFilterConfig.ItemFilter item) return extractItem(item, disk, count, runtime);
            if (filter instanceof PocketFilterConfig.FluidFilter fluid)
                return PocketFluidChannelOps.extractFluid(this, fluid, disk, count, runtime);
            return PocketEssenceChannelOps
                .extractEssence(this, (PocketFilterConfig.EssenceFilter) filter, disk, count, runtime);
        } catch (RuntimeException | LinkageError failure) {
            LOG.error("[Pocket] Failed to receive from {} ({})", disk, filter.kind(), failure);
            return new Outcome(PocketReceipt.NO_ACCESS, 0);
        } finally {
            runtime.endIncoming();
        }
    }

    /** A configured cap is a final stock level, not an allowance to add on each pass. */
    static int demand(int quota, long room, long stored, int cap) {
        if (quota <= 0 || room <= 0 || stored < 0 || stored >= cap) return 0;
        return (int) Math.min(quota, Math.min(room, cap - stored));
    }

    private Outcome extractItem(PocketFilterConfig.ItemFilter filter, String disk, int count,
        PocketRuntimeSession runtime) {
        final int target = filter.slotIndex();
        final ItemStack wanted = stackOfKey(filter.key(), 1);
        if (target < 0 || target >= session.storageSlots() || wanted == null)
            return new Outcome(PocketReceipt.NO_CHANNEL, 0);
        final ItemStack held = session.storageStackAt(target);
        if (held != null && !matches(held, wanted)) return new Outcome(PocketReceipt.TARGET_FULL, 0);
        final int max = PocketInventory.effectiveStorageLimit(session.storageStackUpgradeCount(), wanted);
        final int stored = held == null ? 0 : held.stackSize;
        int amount = demand(count, max - stored, stored, PocketFilterConfig.resolveCap(filter, max));
        if (amount == 0) return NOTHING;
        final IMEInventoryHandler handler = handlerOfCached(
            foundOfCached(disk),
            InfinityStackTypes.ITEM_STACK_TYPE,
            disk);
        if (handler == null) return new Outcome(PocketReceipt.NO_CHANNEL, 0);
        if (!handler.getAccess()
            .hasPermission(AccessRestriction.READ)) return new Outcome(PocketReceipt.NO_ACCESS, 0);
        IAEItemStack request = AEItemStack.create(wanted);
        if (request == null) return new Outcome(PocketReceipt.LOST, 0);
        request.setStackSize(amount);
        long available = checkedUnits(request, handler.extractItems(request.copy(), Actionable.SIMULATE, SOURCE));
        if (available == 0) return NOTHING;
        PocketTransferReservation ticket = PocketTransferReservation
            .item(target, wanted, (int) available, disk + "#" + InfinityStackTypes.ITEM_STACK_TYPE.getId());
        if (!runtime.prepareIncoming(ticket)) return new PocketChannelOps.Outcome(PocketReceipt.NO_ACCESS, 0);
        request.setStackSize(available);
        final IAEItemStack taken = (IAEItemStack) handler.extractItems(request.copy(), Actionable.MODULATE, SOURCE);
        int received = (int) checkedUnits(request, taken);
        if (received == 0) {
            runtime.completeIncoming(ticket, 0);
            return PocketChannelOps.NOTHING;
        }

        // A handler callback can move the target stack, change a filter or fill the bag. Never overwrite it.
        ItemStack current = session.storageStackAt(target);
        int liveMax = PocketInventory.effectiveStorageLimit(session.storageStackUpgradeCount(), wanted);
        int liveCount = current == null ? 0 : current.stackSize;
        int accepted = current != null && !matches(current, wanted) ? 0
            : demand(
                received,
                liveMax - liveCount,
                liveCount,
                PocketFilterConfig.resolveRawCap(filter.kind(), filter.cap(), liveMax));
        if (accepted > 0) session.setStorageStackAt(target, mergeInto(current, wanted, accepted));
        String type = InfinityStackTypes.ITEM_STACK_TYPE.getId();
        runtime.completeIncoming(ticket, received - accepted);
        rememberPrototype(filter.key(), request);
        return new Outcome(accepted == received ? PocketReceipt.OK : PocketReceipt.PARTIAL, received, type, received);
    }

    private static ItemStack mergeInto(ItemStack current, ItemStack wanted, int accepted) {
        return current == null ? copyOf(wanted, accepted) : copyOf(current, current.stackSize + accepted);
    }

    private static boolean matches(ItemStack left, ItemStack right) {
        return left.isItemEqual(right) && ItemStack.areItemStackTagsEqual(left, right);
    }

    static final class Found {

        final ItemStack cellStack;
        final IChestOrDrive host;

        Found(ItemStack cellStack, IChestOrDrive host) {
            this.cellStack = cellStack;
            this.host = host;
        }
    }

    private Found foundOf(String diskuuid) {
        final PocketCellProbe.Found probed = probe.foundAt(diskuuid);
        if (probed == null || !(probed.tile instanceof IChestOrDrive device)) {
            return null;
        }
        return new Found(probed.stack, device);
    }

    private IMEInventoryHandler handlerOf(Found found, IAEStackType<?> type) {
        if (found == null || type == null) {
            return null;
        }
        try {
            return AEApi.instance()
                .registries()
                .cell()
                .getCellInventory(found.cellStack, found.host, type);
        } catch (Throwable t) {
            LOG.warn("[Pocket] 取元件 handler 失败（通道 {}）", type.getId(), t);
            return null;
        }
    }

    void rememberPrototype(String contentKey, IAEStack<?> prototype) {
        if (contentKey == null || prototype == null) {
            return;
        }
        prototypes.put(contentKey, prototype.copy());
    }

    @Override
    public void announce(List<Delta> deltas) {
        try {
            if (deltas == null || deltas.isEmpty()) {
                return;
            }
            final Map<String, List<Delta>> grouped = new LinkedHashMap<>();
            for (Delta delta : deltas) {
                grouped.computeIfAbsent(delta.diskuuid + '#' + delta.typeId, k -> new ArrayList<Delta>())
                    .add(delta);
            }
            for (Map.Entry<String, List<Delta>> entry : grouped.entrySet()) {
                final List<Delta> group = entry.getValue();
                announceGroup(group.get(0).diskuuid, group.get(0).typeId, group);
            }
        } finally {
            invalidateBatchCache();
        }
    }

    private void announceGroup(String diskuuid, String typeId, List<Delta> group) {
        final IAEStackType<?> type = InfinityStackTypes.byId(typeId);
        final Found found = foundOfCached(diskuuid);
        final IGrid grid = gridOf(found);
        if (grid == null) {
            return;
        }
        final List<IAEStack<?>> signed = new ArrayList<>(group.size());
        for (Delta delta : group) {
            final IAEStack<?> prototype = prototypes.get(delta.contentKey);
            if (prototype == null) {
                postCellArrayUpdate(grid);
                return;
            }
            signed.add(
                prototype.copy()
                    .setStackSize(delta.amount));
        }
        final IStorageGrid storage = grid.getCache(IStorageGrid.class);
        if (storage == null) {
            postCellArrayUpdate(grid);
            return;
        }
        try {
            storage.postAlterationOfStoredItems(type, signed, SOURCE);
        } catch (Throwable t) {
            LOG.warn("[gtit] 口袋通道 typed 通知失败，退回 MENetworkCellArrayUpdate", t);
            postCellArrayUpdate(grid);
        }
    }

    private void postCellArrayUpdate(IGrid grid) {
        try {
            grid.postEvent(new MENetworkCellArrayUpdate());
        } catch (Throwable t) {
            LOG.warn("[gtit] 口袋通道全表重建通知失败（本轮终端显示会陈旧，数据本身不受影响）", t);
        }
    }

    private IGrid gridOf(Found found) {
        if (found == null) {
            return null;
        }
        try {
            final IGridNode node = found.host.getActionableNode();
            return node == null ? null : node.getGrid();
        } catch (Throwable t) {
            return null;
        }
    }

    private static ItemStack copyOf(ItemStack stack, int size) {
        final ItemStack copy = stack.copy();
        copy.stackSize = size;
        return copy;
    }
}

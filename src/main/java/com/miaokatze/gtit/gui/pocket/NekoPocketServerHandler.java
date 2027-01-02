// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.common.items.pocket.EssenceNativeChannels;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketAeChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketBindFlow;
import com.miaokatze.gtit.common.items.pocket.PocketCellBindings;
import com.miaokatze.gtit.common.items.pocket.PocketCellProbe;
import com.miaokatze.gtit.common.items.pocket.PocketChannelManager;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketChannelRunner;
import com.miaokatze.gtit.common.items.pocket.PocketChannelState;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceIntake;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceStore;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketMagnetFilter;
import com.miaokatze.gtit.common.items.pocket.PocketRuntimeSession;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.main.GTInterestingThing;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.NekoWalletManager;

final class NekoPocketServerHandler {

    private final PocketRuntimeSession runtime;
    private final NekoPocketActionView view;

    NekoPocketServerHandler(PocketRuntimeSession runtime, NekoPocketActionView view) {
        this.runtime = runtime;
        this.view = view;
    }

    void performChannelRequest(PocketChannelState.Mode mode) {
        if (!serverGuardOk()) {
            return;
        }
        final UUID uuid = runtime.playerId();
        final EntityPlayer target = runtime.player();
        if (uuid == null || target == null) {
            return;
        }
        final boolean burst = mode == PocketChannelState.Mode.BURST;
        final PocketCellBindings bindings = runtime.inventory()
            .bindings();

        if (!burst && PocketUpgradeSwitches.isActive(runtime.knownCarrier(), PocketUpgradeType.CHANNEL_PERSIST)) {
            if (PocketChannelManager.INSTANCE.ensurePersistentShortChannel(
                uuid,
                runtime.knownCarrier(),
                bindings,
                runtime.inventory()
                    .filters())) {
                view.report("gtit.pocket.channel.always_on", 0);
                return;
            }
        }
        final PocketChannelOps ops = new PocketAeChannelOps(target, runtime.knownCarrier(), runtime);

        if (bindings.isEmpty() || !anyRecognised(bindings, ops)) {
            view.report("gtit.pocket.receipt.unrecognised", 0);
            return;
        }
        final int cost = burst ? PocketConstants.BURST_COST_NEKO : PocketConstants.SHORT_COST_SHIMMERING_NEKO;
        final String currency = burst ? NekoCurrencyRegistrar.NEKO_ID : NekoCurrencyRegistrar.SHIMMERING_NEKO_ID;
        if (cost <= 0) {
            GTInterestingThing.LOG.warn("[pocket] 通道成本非正（mode={}, cost={}），拒绝开道", mode, cost);
            view.report("gtit.pocket.receipt.nothing_to_do", 0);
            return;
        }

        final ItemStack pocket = runtime.knownCarrier();
        final NBTTagCompound root = pocket == null ? null : pocket.getTagCompound();
        final long cooldown = burst
            ? PocketChannelManager.burstRemaining(PocketChannelManager.INSTANCE.peek(uuid), root, ops.nowMs())
            : 0L;
        if (cooldown > 0L) {
            view.report("gtit.pocket.receipt.cooldown", 0);
            return;
        }

        final NekoWallet wallet = NekoWalletManager.INSTANCE.getWallet(uuid);
        if (wallet == null || wallet.getCount(currency) < cost) {
            view.report("gtit.pocket.receipt.no_funds", cost);
            return;
        }
        if (!wallet.tryDeduct(currency, cost)) {
            view.report("gtit.pocket.receipt.no_funds", cost);
            return;
        }

        final boolean accepted = PocketChannelManager.INSTANCE.openChannel(
            uuid,
            mode,
            bindings,
            runtime.inventory()
                .filters(),
            root,
            ops,
            PocketChannelManager.pairsPerBatchFromConfig());
        if (!accepted) {
            refund(wallet, currency, cost);
            view.report(burst ? "gtit.pocket.receipt.cooldown" : "gtit.pocket.receipt.nothing_to_do", 0);
            return;
        }
        if (burst) {
            final PocketChannelState state = PocketChannelManager.INSTANCE.peek(uuid);
            final PocketChannelRunner.Report report = state == null ? null : state.lastReport();
            if (report == null || (report.transferred <= 0 && report.failures() <= 0)) {
                refund(wallet, currency, cost);
                view.report("gtit.pocket.receipt.nothing_to_do", 0);
            } else {
                view.report(NekoPocketPanel.receiptOfReport(report), report.transferred, report.failures());
            }

            ItemNekoDimensionPocket
                .startWorkAnimation(pocket, PocketConstants.BURST_SHOW_TICKS, PocketConstants.BURST_SHOW_TICKS);
        }

    }

    void performUpgradeSwitchToggle(int arg) {
        final PocketUpgradeType type = PocketConfigPanel.typeOfArg(arg);
        if (type == null) {
            return;
        }

        if (!serverGuardOk()) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }

        final ItemStack carrier = runtime.carrierStack();
        if (carrier == null) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }
        final PocketConfigPanel.Outcome outcome = PocketConfigPanel
            .commitSwitch(carrier, type, PocketConfigPanel.offOfArg(arg), runtime.inventory(), cursorStack());
        view.report(PocketConfigPanel.receiptKey(outcome), 0);

        if (type == PocketUpgradeType.CHANNEL_PERSIST && outcome == PocketConfigPanel.Outcome.TURNED_OFF) {
            PocketChannelManager.INSTANCE.stopChannel(runtime.playerId());

            ItemNekoDimensionPocket.startWorkTicks(carrier, -1);
        }
    }

    void performUpgradeModeToggle(int arg) {
        final int row = PocketConfigPanel.modeRowOfArg(arg);
        if (row < 0) {
            return;
        }
        if (!serverGuardOk()) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }

        final ItemStack carrier = runtime.carrierStack();
        if (carrier == null) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }
        final PocketConfigPanel.Outcome outcome = PocketConfigPanel
            .commitMode(carrier, row, PocketConfigPanel.modeOnOfArg(arg));
        view.report(PocketConfigPanel.receiptKey(outcome), 0);
    }

    void onServerFreqRequest(String request) {
        final int seconds = NekoPocketPanel.freqSecondsOf(request);
        if (seconds <= 0) {
            return;
        }

        if (!serverGuardOk()) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }

        final ItemStack carrier = runtime.carrierStack();
        if (carrier == null) {
            view.report(PocketConfigPanel.identityReceiptKey(), 0);
            return;
        }
        if (!PocketConfigPanel.commitChannelFreqSeconds(carrier, seconds)) {
            return;
        }

        PocketChannelManager.INSTANCE.retimePersistentChannel(runtime.playerId(), carrier);

        view.report(PocketConfigPanel.READOUT_FREQ_KEY, seconds);
    }

    private ItemStack cursorStack() {
        final EntityPlayer target = runtime.player();
        return target == null || target.inventory == null ? null : target.inventory.getItemStack();
    }

    private static boolean anyRecognised(PocketCellBindings bindings, PocketChannelOps ops) {
        for (String id : bindings.cells()) {
            if (ops.isCellLost(id)) {
                continue;
            }
            final List<String> channels = ops.channelIdsOf(id);
            if (channels != null && !channels.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static void refund(NekoWallet wallet, String currency, int cost) {
        if (wallet != null && cost > 0) {
            wallet.addCount(currency, cost);
        }
    }

    void performBind() {
        if (!serverGuardOk()) {
            return;
        }

        final boolean server = !runtime.isClient();
        final ItemStack candidate = runtime.inventory()
            .bindSlot()
            .getStackInSlot(0);
        final PocketBindFlow.Result result = PocketBindFlow.bind(
            runtime.inventory()
                .bindings(),
            PocketCellProbe.isCell(candidate),
            PocketCellProbe.bindIdentity(candidate, server),
            server);
        view.report(
            PocketBindFlow.langKeyOf(result),
            runtime.inventory()
                .bindings()
                .size());
        if (result != PocketBindFlow.Result.ADDED && result != PocketBindFlow.Result.DUPLICATE) {
            return;
        }
        runtime.inventory()
            .markDirty();
        returnToPlayerFromBindSlot(candidate);

    }

    private void returnToPlayerFromBindSlot(ItemStack stack) {
        runtime.inventory()
            .bindSlot()
            .setStackInSlot(0, null);
        if (stack != null) {
            view.giveAway(stack);
        }
    }

    void performUnbindLast() {
        if (!serverGuardOk()) {
            return;
        }
        final PocketCellBindings bindings = runtime.inventory()
            .bindings();
        if (!bindings.unbindLast()) {
            view.report("gtit.pocket.bind.none", 0);
            return;
        }
        runtime.inventory()
            .markDirty();
    }

    void performUnbindAll() {
        if (!serverGuardOk()) {
            return;
        }
        final PocketCellBindings bindings = runtime.inventory()
            .bindings();
        if (bindings.isEmpty()) {
            view.report("gtit.pocket.bind.none", 0);
            return;
        }
        final int cleared = bindings.size();
        bindings.clear();
        runtime.inventory()
            .markDirty();
        view.report("gtit.pocket.bind.cleared", cleared);
    }

    void performEssenceOut(int packedArg) {
        if (!serverGuardOk()) {
            return;
        }
        performEssenceOutToPhial(packedArg);
    }

    void performEssenceIntake(int clickedCell) {
        if (!serverGuardOk()) {
            return;
        }
        if (clickedCell < 0 || clickedCell >= PocketConstants.ESSENCE_DISPLAY_GRID) return;
        PocketInventory inventory = runtime.inventory();
        PocketFilterConfig filters = inventory.filters();
        PocketEssenceStore store = inventory.essence();
        boolean pending = filters.memoryPendingForPlacement(PocketFilterConfig.Kind.ESSENCE, clickedCell);
        PocketEssenceIntake.Result result = PocketEssenceIntake.intake(view.cursor(), store, EssenceGate.TAUM, tag -> {
            int cell = store.cellOf(tag);
            return cell >= 0 && !filters.memoryAllowsTag(PocketFilterConfig.Kind.ESSENCE, cell, tag);
        }, pending ? clickedCell : -1);
        if (result.accepted()) {
            view.setCursor(result.refundsCarrier() ? result.refund : null);
            if (pending && store.cellOf(result.tag) == clickedCell) {
                declareEssenceFromIntake(clickedCell, result.tag);
                view.refreshGhosts();
            }
            inventory.markDirty();
        }
        view.report(result.langKey(), result.points);
    }

    private void declareEssenceFromIntake(int cell, String tag) {
        if (tag == null || tag.isEmpty()) {
            return;
        }
        final PocketInventory inventory = runtime.inventory();
        if (inventory == null) {
            return;
        }
        final PocketFilterConfig filters = inventory.filters();
        if (filters == null || !filters.memoryPendingForPlacement(PocketFilterConfig.Kind.ESSENCE, cell)) {
            return;
        }
        final String typeId = EssenceNativeChannels.nativeChannelTypeId(tag);
        if (typeId == null || typeId.isEmpty()) {
            return;
        }

        filters.declare(
            PocketFilterConfig.Kind.ESSENCE,
            cell,
            PocketFilterConfig.parseKey(PocketFilterConfig.essenceKey(typeId, tag)));
    }

    void onServerGhostRequest(String request) {
        if (runtime.isClient() || !serverGuardOk()) {
            return;
        }

        final PocketInventory inventory = runtime.inventory();
        final PocketGhostRequest.Decision decision = PocketGhostRequest.apply(
            request,
            inventory.filters(),
            inventory.essence(),
            this::ghostPayloadAt,
            runtime.storageStackUpgradeCount(),
            inventory.capacityUpgradeCount());
        if (!decision.changed()) {
            return;
        }
        runtime.inventory()
            .markDirty();
        view.refreshGhosts();
    }

    String ghostPayloadAt(PocketFilterConfig.Kind kind, int slotIndex) {
        if (kind == null || slotIndex < 0) {
            return "";
        }
        final PocketInventory held = runtime.inventory();
        switch (kind) {
            case ITEM: {
                final ItemStack stack = held.storageStack(slotIndex);
                return stack == null ? "" : PocketAeChannelOps.contentKey(stack);
            }
            case FLUID: {
                final FluidStack fluid = held.ownTankFluid(slotIndex);
                if (fluid == null || fluid.amount <= 0 || fluid.getFluid() == null) {
                    return "";
                }
                return PocketFilterConfig.fluidKey(
                    fluid.getFluid()
                        .getName());
            }
            case ESSENCE: {
                final String tag = held.essence()
                    .tagAtCell(slotIndex);
                if (tag == null || tag.isEmpty()) {
                    return "";
                }
                final String typeId = EssenceNativeChannels.nativeChannelTypeId(tag);
                if (typeId == null || typeId.isEmpty()) {
                    return "";
                }
                return PocketFilterConfig.essenceKey(typeId, tag);
            }
            default:
                return "";
        }
    }

    boolean performMagnetModeCycle() {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null || !filter.cycleMode()) {
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    boolean performMagnetEntryAdd(String key) {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null) {
            return false;
        }
        if (!filter.addEntryKey(key)) {
            view.report(magnetAddRefusalKey(filter, key), 0);
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    boolean performMagnetEntryRemoveAt(int index) {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null) {
            return false;
        }
        if (!filter.removeAt(index)) {
            view.report(
                index < 0 || index >= filter.size() ? MAGNET_RECEIPT_OUT_OF_RANGE : MAGNET_RECEIPT_UNCHANGED,
                0);
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    boolean performMagnetTargetCycle() {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null || !filter.cycleTarget()) {
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    private static final String MAGNET_RECEIPT_DUPLICATE = "gtit.pocket.receipt.magnet.duplicate";
    private static final String MAGNET_RECEIPT_FULL = "gtit.pocket.receipt.magnet.full";
    private static final String MAGNET_RECEIPT_UNPARSED = "gtit.pocket.receipt.magnet.unparsed";
    private static final String MAGNET_RECEIPT_OUT_OF_RANGE = "gtit.pocket.receipt.magnet.out_of_range";
    private static final String MAGNET_RECEIPT_UNCHANGED = "gtit.pocket.receipt.magnet.unchanged";

    private String magnetAddRefusalKey(PocketMagnetFilter filter, String key) {
        final long[] parsed = PocketMagnetFilter.parseEntry(key);
        if (parsed == null) {
            return MAGNET_RECEIPT_UNPARSED;
        }
        if (filter != null && filter.size() >= PocketConstants.MAGNET_FILTER_SLOTS
            && !filter.entryKeys()
                .contains(PocketMagnetFilter.itemKey((int) parsed[0], (int) parsed[1]))) {
            return MAGNET_RECEIPT_FULL;
        }
        return MAGNET_RECEIPT_DUPLICATE;
    }

    void onServerMagnetRequest(String request) {
        if (runtime.isClient() || !serverGuardOk()) {
            return;
        }
        final String key = NekoPocketPanel.magnetAddKeyOf(request);
        if (key.isEmpty()) {
            view.report(MAGNET_RECEIPT_UNPARSED, 0);
            return;
        }
        performMagnetEntryAdd(key);
    }

    boolean performMagnetEntryRemove(String key) {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null || !filter.removeEntryKey(key)) {
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    boolean performMagnetClearEntries() {
        final PocketMagnetFilter filter = magnetFilterToEdit();
        if (filter == null || !filter.clearEntries()) {
            return false;
        }
        commitMagnetFilter(filter);
        return true;
    }

    private PocketMagnetFilter magnetFilterToEdit() {
        if (runtime.isClient() || !serverGuardOk()) {
            return null;
        }
        final ItemStack carrier = runtime.knownCarrier();
        return carrier == null ? null : PocketMagnetFilter.readFrom(carrier.getTagCompound());
    }

    private void commitMagnetFilter(PocketMagnetFilter filter) {
        final ItemStack carrier = runtime.knownCarrier();
        if (carrier == null) {
            return;
        }
        NBTTagCompound root = carrier.getTagCompound();
        if (root == null) {
            root = new NBTTagCompound();
            carrier.setTagCompound(root);
        }
        filter.writeTo(root);
        view.magnetChanged();
        runtime.markDirty();
    }

    boolean serverGuardOk() {
        return !runtime.isClient() && view.isCurrent() && runtime.canInteract(runtime.player());
    }

    void performEssenceOutToPhial(int packedArg) {
        if (!serverGuardOk()) return;
        final boolean shift = packedArg >= PocketConstants.ESSENCE_OUT_SHIFT_FLAG;
        final int cell = shift ? packedArg - PocketConstants.ESSENCE_OUT_SHIFT_FLAG : packedArg;
        if (packedArg < 0 || cell < 0 || cell >= PocketConstants.GHOST_ESSENCE_SLOT_LIMIT) return;
        final ItemStack carried = view.cursor();
        if (!PocketEssenceIntake.isEmptyPhialCarrier(carried, EssenceGate.TAUM)) {
            view.report("gtit.pocket.essence.need_phial", 0);
            return;
        }
        PocketInventory inventory = runtime.inventory();
        PocketEssenceStore store = inventory.essence();
        String tag = store.tagAtCell(cell);
        if (tag == null) {
            view.report("gtit.pocket.still.idle", 0);
            return;
        }
        int stock = store.get(tag);
        final int bottles = PocketEssenceIntake.phialsToFill(carried.stackSize, stock, shift);
        if (bottles <= 0) {
            view.report("gtit.pocket.essence.not_enough_phial", stock);
            return;
        }

        ItemStack filled = carried.copy();
        filled.stackSize = bottles;
        int unit = PocketConstants.ESSENCE_OUT_UNIT_POINTS;
        if (TaumCompat.addEssentia(filled, tag, unit) != unit) {
            view.report("gtit.pocket.still.idle", 0);
            return;
        }
        int spent = PocketEssenceIntake.deliverPhials(store, tag, filled, product -> {
            if (carried.stackSize > 1) return runtime.depositToPlayerFirst(product);
            view.setCursor(product);
            return 1;
        });
        if (spent <= 0) {
            view.report("gtit.pocket.receipt.target_full_put", 0);
            return;
        }
        if (carried.stackSize > 1) {
            ItemStack rest = carried.copy();
            rest.stackSize -= spent / unit;
            view.setCursor(rest.stackSize > 0 ? rest : null);
        }
        inventory.recordEssenceDelta(tag, -spent);
        inventory.markDirty();
        int leftover = PocketEssenceIntake.leftoverOnFloor(stock, shift);
        if (leftover > 0) view.report("gtit.pocket.essence.partial_leftover", spent, leftover);
        else view.report("gtit.pocket.receipt.ok", spent);
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.miaokatze.gtit.main.GTInterestingThing;

/** Owns the live inventory and its carrier authority. No widgets or panel are retained after close. */
public final class PocketRuntimeSession implements PocketSession {

    private enum State {
        OPEN,
        BACKGROUND,
        DETACHED,
        RELEASED
    }

    private UUID playerId;
    private Supplier<EntityPlayer> owner;
    private final Supplier<ItemStack> clientSlot;
    private final PocketCarrierIdentity identity;
    private final PocketInventory inventory;
    private final boolean client;
    private State state;
    private ItemStack carrier;
    private MinecraftServer disconnectedServer;
    private NBTTagCompound disconnectBaseline;
    private EntityPlayerMP recovering;
    private boolean publishing;
    private boolean incoming;
    private NBTBase pendingOutgoing;
    private PocketTransferReservation outgoing;
    private NBTTagCompound lastTransferResolution;

    public PocketRuntimeSession(Supplier<EntityPlayer> owner, Supplier<ItemStack> originalSlot, int slotIndex,
        ItemStack carrier, boolean client) {
        this(owner, originalSlot, slotIndex, carrier, client, true, null);
    }

    public PocketRuntimeSession(Supplier<EntityPlayer> owner, Supplier<ItemStack> originalSlot, int slotIndex,
        ItemStack carrier, boolean client, boolean open, PocketInventory inventory) {
        this.owner = owner;
        this.clientSlot = client ? originalSlot : null;
        this.carrier = carrier;
        this.client = client;
        state = open ? State.OPEN : State.BACKGROUND;
        NBTTagCompound initial = carrier == null ? null : carrier.getTagCompound();
        this.inventory = inventory == null ? PocketInventory.tryReadFrom(initial) : inventory;
        if (this.inventory == null) throw new IllegalStateException("Unreadable pocket in slot " + slotIndex);
        // Read all foreign data before issuing a new token. Preserve undecodable receipts verbatim.
        if (initial != null && initial.hasKey(PocketTransferReservation.NBT_KEY)) {
            pendingOutgoing = initial.getTag(PocketTransferReservation.NBT_KEY)
                .copy();
            if (pendingOutgoing instanceof NBTTagCompound saved)
                outgoing = PocketTransferReservation.knownRefund(saved);
            if (outgoing != null) pendingOutgoing = outgoing.record;
        }
        identity = PocketCarrierIdentity.capture(carrier, !client);
        if (carrier != null) this.inventory.attachCarrierRoot(carrier.getTagCompound());
        // readFrom binds upgrade and declaration probes to the current root. Reuse those for every slot.
        // Existing essence stock survives disabled upgrades; additions enforce the active limit.
        this.inventory.essence()
            .setCapPerTag(this.inventory::essenceCapPerTag);
    }

    public PocketInventory inventory() {
        return inventory;
    }

    public boolean isClient() {
        return client;
    }

    public ItemStack knownCarrier() {
        return carrier;
    }

    boolean ownsCarrier(ItemStack stack) {
        return identity.matches(stack);
    }

    @Override
    public EntityPlayer player() {
        return owner == null ? null : owner.get();
    }

    @Override
    public UUID playerId() {
        if (playerId == null) playerId = PocketSessions.playerId(player());
        return playerId;
    }

    @Override
    public boolean isOpen() {
        return state == State.OPEN;
    }

    @Override
    public ItemStack carrierStack() {
        if (client) return clientSlot.get();
        ItemStack current = identity.resolve(recovering == null ? player() : recovering).carrier;
        if (current == null || !PocketInventory.supportsFormat(current.getTagCompound())) return null;
        carrier = current;
        inventory.attachCarrierRoot(current.getTagCompound());
        return current;
    }

    public boolean canInteract(EntityPlayer actor) {
        return isOpen() && actor != null && carrier != null && (client || actor == player() && carrierStack() != null);
    }

    @Override
    public NBTTagCompound carrierTag() {
        ItemStack stack = carrierStack();
        return stack == null ? null : stack.getTagCompound();
    }

    @Override
    public boolean isHeldByOwner() {
        return identity.resolve(player()).held;
    }

    @Override
    public void markDirty() {
        inventory.markDirty();
    }

    @Override
    public void persistIdle() {
        // All ordinary edits are coalesced by PocketSessions.
    }

    public void close() {
        if (!isOpen()) return;
        state = State.BACKGROUND;
        if (!client) {
            ItemNekoDimensionPocket.setOpenFlag(carrierStack(), false);
            persistFinal();
        }
    }

    public boolean persistBeforeCursorDrop(EntityPlayer actor) {
        if (client || !isOpen() || actor == null || actor.inventory == null) return true;
        ItemStack cursor = actor.inventory.getItemStack();
        if (!identity.matches(cursor)) return true;
        if (actor != player() || carrierStack() != cursor) return false;
        persistFinal();
        return !inventory.isDirty();
    }

    @Override
    public void persistFinal() {
        if (client || isDisconnected() || state == State.RELEASED || publishing) return;
        if (!inventory.isDirty() && !hasKnownRefund()) return;
        ItemStack current = carrierStack();
        if (current != null) publish(current);
    }

    void release() {
        inventory.onDirty(null);
        state = State.RELEASED;
        owner = null;
        disconnectedServer = null;
        disconnectBaseline = null;
    }

    void suspendAfterLogout(EntityPlayerMP player) {
        if (state == State.DETACHED || state == State.RELEASED) return;
        if (playerId == null) playerId = PocketSessions.playerId(player);
        state = State.DETACHED;
        owner = null;
        disconnectedServer = player.mcServer;
        if (identity.matches(carrier) && carrier.getTagCompound() != null)
            disconnectBaseline = (NBTTagCompound) carrier.getTagCompound()
                .copy();
    }

    boolean isDisconnected() {
        return state == State.DETACHED;
    }

    /** Vanilla copies inventory into a new player on keepInventory respawn and End return. */
    boolean rebindAfterClone(EntityPlayerMP replacement) {
        if (client || !(player() instanceof EntityPlayerMP previous)
            || previous.mcServer != replacement.mcServer
            || playerId() == null
            || !playerId().equals(PocketSessions.playerId(replacement))) return false;
        if (replacement == previous) return true;
        ItemStack copy = identity.resolve(replacement).carrier;
        if (copy == null || !identity.matches(carrier) || !ItemStack.areItemStackTagsEqual(carrier, copy)) return false;
        owner = () -> replacement;
        state = State.BACKGROUND;
        carrier = copy;
        inventory.attachCarrierRoot(copy.getTagCompound());
        ItemNekoDimensionPocket.setOpenFlag(copy, false);
        return true;
    }

    void retryAfterLogin(EntityPlayerMP player) {
        if (!isDisconnected() || disconnectedServer != player.mcServer
            || disconnectBaseline == null
            || playerId == null
            || !playerId.equals(PocketSessions.playerId(player))) return;
        ItemStack candidate = identity.resolve(player).carrier;
        if (candidate == null || !disconnectBaseline.equals(candidate.getTagCompound())) return;
        recovering = player;
        try {
            inventory.attachCarrierRoot(candidate.getTagCompound());
            publish(candidate);
            if (!inventory.isDirty()) ItemNekoDimensionPocket.setOpenFlag(candidate, false);
            else if (carrier == candidate) disconnectBaseline = (NBTTagCompound) candidate.getTagCompound()
                .copy();
        } finally {
            recovering = null;
        }
    }

    private boolean containsCarrier(ItemStackHandler slots) {
        for (int slot = 0; slot < slots.getSlots(); slot++) {
            if (identity.matches(slots.getStackInSlot(slot))) return true;
        }
        return false;
    }

    /** Stage the entire document, then revalidate ownership after any third-party stack serialization hooks. */
    private void publish(ItemStack stack) {
        publishing = true;
        try {
            settleKnownRefund();
            if (!inventory.isDirty()) return;
            if (containsCarrier(inventory.storage()) || containsCarrier(inventory.distillInput())
                || containsCarrier(inventory.fluidInteraction())
                || containsCarrier(inventory.bindSlot())
                || containsCarrier(inventory.upgradeGroup())) return;
            long revision = inventory.revision();
            NBTTagCompound baseline = stack.getTagCompound();
            NBTTagCompound next = encode(baseline);
            if (stack != carrierStack() || stack.getTagCompound() != baseline) return;
            stack.setTagCompound(next);
            inventory.committedTo(next, revision);
        } finally {
            publishing = false;
        }
    }

    private NBTTagCompound encode(NBTTagCompound baseline) {
        NBTTagCompound root = PocketInventory.prepareRoot(baseline);
        inventory.writeTo(root);
        if (pendingOutgoing == null) root.removeTag(PocketTransferReservation.NBT_KEY);
        else root.setTag(PocketTransferReservation.NBT_KEY, pendingOutgoing.copy());
        if (lastTransferResolution != null)
            root.setTag("gtitPocketOutgoingTransferLastResolution", lastTransferResolution.copy());
        return root;
    }

    MinecraftServer recoveryServer() {
        if (isDisconnected()) return disconnectedServer;
        return player() instanceof EntityPlayerMP serverPlayer ? serverPlayer.mcServer : null;
    }

    NBTTagCompound recoverySnapshot() {
        NBTTagCompound record = new NBTTagCompound();
        record.setInteger("format", 1);
        record.setLong("capturedAt", System.currentTimeMillis());
        NBTTagCompound root = disconnectBaseline;
        if (carrier != null) {
            if (root == null) root = carrier.getTagCompound();
            NBTTagCompound baseline = carrier.writeToNBT(new NBTTagCompound());
            if (root != null) baseline.setTag("tag", root.copy());
            record.setTag("carrierBaseline", baseline);
        }
        // The installed upgrade bits are needed to decode high-capacity essence and item balances.
        record.setString("sessionToken", identity.token());
        record.setTag("pendingContents", encode(root));
        return record;
    }

    public boolean hasPendingOutgoingTransfer() {
        return pendingOutgoing != null;
    }

    /** The receipt is diagnostic only. Its resource payload never enters the available inventory. */
    public String outgoingTransferDiagnostic() {
        if (pendingOutgoing == null) return "none";
        if (!(pendingOutgoing instanceof NBTTagCompound tag))
            return "damaged outgoing transfer receipt; inspect carrier NBT";
        return "token=" + tag.getString("token")
            + " direction="
            + ("incoming".equals(tag.getString("direction")) ? "incoming" : "outgoing")
            + " state="
            + tag.getString("state")
            + " kind="
            + tag.getString("kind")
            + " amount="
            + tag.getLong("amount")
            + " destination="
            + tag.getString("destination");
    }

    public PocketTransferReservation reserveOutgoingItem(int slot, ItemStack expected, int amount, String destination) {
        if (!canReserve() || expected == null
            || expected == carrier
            || storageStackAt(slot) != expected
            || amount <= 0
            || amount > expected.stackSize) return null;
        PocketTransferReservation ticket = PocketTransferReservation.item(slot, expected, amount, destination);
        ItemStack rest = amount == expected.stackSize ? null : expected.copy();
        if (rest != null) rest.stackSize -= amount;
        setStorageStackAt(slot, rest);
        return publishReservation(ticket);
    }

    public PocketTransferReservation reserveOutgoingFluid(int tank, FluidStack expected, long amount,
        String destination) {
        if (!canReserve()) return null;
        FluidStack current = fluidInTank(tank);
        if (current == null || expected == null
            || !current.isFluidEqual(expected)
            || amount <= 0
            || amount > inventory.tankTruthAt(tank)) return null;
        PocketTransferReservation ticket = PocketTransferReservation.fluid(tank, current, amount, destination);
        long taken = drainOwnTankL(tank, amount);
        if (taken != amount) {
            if (taken > 0) acceptReturn(ticket, taken);
            return null;
        }
        return publishReservation(ticket);
    }

    public PocketTransferReservation reserveOutgoingEssence(String tag, int amount, String destination) {
        if (!canReserve() || amount <= 0 || essence().get(tag) < amount) return null;
        PocketTransferReservation ticket = PocketTransferReservation.essence(tag, amount, destination);
        int taken = drainEssence(tag, amount);
        if (taken != amount) {
            if (taken > 0) acceptReturn(ticket, taken);
            return null;
        }
        return publishReservation(ticket);
    }

    private boolean canReserve() {
        return !client && !publishing && !incoming && pendingOutgoing == null && carrierStack() != null;
    }

    /** Hold the single receipt slot across a third-party extraction, including nested callbacks. */
    public boolean beginIncoming() {
        if (!canReserve()) return false;
        incoming = true;
        return true;
    }

    /** Store the intended withdrawal before the external inventory is allowed to mutate. */
    public boolean prepareIncoming(PocketTransferReservation ticket) {
        if (!incoming || ticket == null
            || pendingOutgoing != null
            || ticket.offered <= 0
            || !"unknown".equals(ticket.record.getString("state"))) return false;
        ticket.record.setString("direction", "incoming");
        return publishReservation(ticket) != null;
    }

    public void completeIncoming(PocketTransferReservation ticket, long uncredited) {
        if (!incoming || ticket == null || outgoing != ticket)
            throw new IllegalStateException("Stale incoming transfer receipt");
        acceptReturn(ticket, uncredited);
        persistFinal();
    }

    public void endIncoming() {
        if (incoming && !hasKnownRefund()) outgoing = null;
        incoming = false;
    }

    private PocketTransferReservation publishReservation(PocketTransferReservation ticket) {
        outgoing = ticket;
        pendingOutgoing = ticket.record;
        markDirty();
        try {
            persistFinal();
            if (!inventory.isDirty()) return ticket;
        } catch (RuntimeException failure) {
            GTInterestingThing.LOG.error("[pocket] Could not publish reservation, target was not called", failure);
        }
        // No external call took place. Only an upload has already removed resources from the pocket.
        if (incoming) {
            pendingOutgoing = null;
            outgoing = null;
            markDirty();
        } else {
            acceptReturn(ticket, ticket.offered);
        }
        return null;
    }

    private void acceptReturn(PocketTransferReservation ticket, long amount) {
        ticket.knownRemainder(amount);
        outgoing = ticket;
        pendingOutgoing = ticket.record;
        markDirty();
        settleKnownRefund();
    }

    public void completeOutgoing(PocketTransferReservation ticket, long knownRemainder) {
        if (incoming || ticket == null || outgoing != ticket)
            throw new IllegalStateException("Stale outgoing transfer receipt");
        acceptReturn(ticket, knownRemainder);
        persistFinal();
    }

    /** The pre-call receipt already exists on the carrier. Never replay an operation with unknown outcome. */
    public void retainUnknownOutgoing(PocketTransferReservation ticket, Throwable failure) {
        if (ticket == null || outgoing != ticket || hasKnownRefund()) {
            GTInterestingThing.LOG
                .error("[pocket] Failed to publish a resolved transfer, retaining dirty state", failure);
            return;
        }
        outgoing = null;
        GTInterestingThing.LOG.error(
            "[pocket] Outgoing transfer requires operator verification: " + outgoingTransferDiagnostic(),
            failure);
    }

    boolean hasKnownRefund() {
        return outgoing != null && "refund".equals(outgoing.record.getString("state"));
    }

    private void settleKnownRefund() {
        if (!hasKnownRefund()) return;
        long amount = outgoing.record.getLong("amount"), refunded = 0;
        if (amount > 0 && outgoing.item != null) {
            ItemStack rest = outgoing.item.copy();
            rest.stackSize = (int) amount;
            if (outgoing.sourceSlot >= 0 && outgoing.sourceSlot < storageSlots()) rest = inventory.storage()
                .insertItem(outgoing.sourceSlot, rest, false);
            int left = rest == null ? 0 : rest.stackSize;
            if (left > 0) left -= inventory.depositIntoStorage(rest);
            refunded = amount - left;
        } else if (amount > 0 && outgoing.fluid != null) {
            refunded = fillReservedFluid(outgoing.sourceSlot, outgoing.fluid, amount);
            for (int tank = 0; tank < fluidTankCount() && refunded < amount; tank++) {
                if (tank != outgoing.sourceSlot) refunded += fillReservedFluid(tank, outgoing.fluid, amount - refunded);
            }
        } else if (amount > 0 && outgoing.essenceTag != null) {
            refunded = essence().add(outgoing.essenceTag, (int) amount);
        }
        if (refunded > 0 || amount == 0) {
            outgoing.record.setLong("amount", amount - refunded);
            markDirty();
        }
        if (amount == refunded) {
            pendingOutgoing = null;
            outgoing = null;
        }
    }

    private long fillReservedFluid(int tank, FluidStack sample, long amount) {
        if (tank < 0 || tank >= fluidTankCount() || amount <= 0) return 0;
        return inventory.fillOwnTankL(tank, sample, amount);
    }

    /**
     * Operator-confirmed consumption only; there is deliberately no automatic or command refund for unknown outcomes.
     */
    public void acknowledgeOutgoingConsumed(String token, String operator) {
        if (client || incoming
            || publishing
            || outgoing != null
            || carrierStack() == null
            || !(pendingOutgoing instanceof NBTTagCompound saved)
            || saved.getInteger("version") != 1
            || !"unknown".equals(saved.getString("state"))
            || !saved.getString("token")
                .equals(token))
            throw new IllegalStateException("Current carrier and exact unknown receipt token required");
        UUID.fromString(token);
        NBTBase previous = pendingOutgoing;
        PocketTransferReservation previousOutgoing = outgoing;
        NBTTagCompound previousAudit = lastTransferResolution;
        NBTTagCompound audit = (NBTTagCompound) saved.copy();
        audit.setString("decision", "consumed-by-operator");
        audit.setString(
            "operator",
            operator == null ? "console" : operator.substring(0, Math.min(operator.length(), 64)));
        audit.setLong("resolvedAt", System.currentTimeMillis());
        lastTransferResolution = audit;
        pendingOutgoing = null;
        outgoing = null;
        markDirty();
        try {
            persistFinal();
            if (inventory.isDirty())
                throw new IllegalStateException("Resolution could not be persisted; receipt retained");
        } catch (RuntimeException failure) {
            pendingOutgoing = previous;
            outgoing = previousOutgoing;
            lastTransferResolution = previousAudit;
            markDirty();
            throw failure;
        }
    }

    @Override
    public PocketCellBindings bindings() {
        return inventory.bindings();
    }

    @Override
    public PocketFilterConfig filters() {
        return inventory.filters();
    }

    @Override
    public PocketEssenceStore essence() {
        return inventory.essence();
    }

    @Override
    public long distillRevision() {
        return inventory.revision();
    }

    @Override
    public ItemStack distillInputStack(int index) {
        return index < 0 || index >= distillInputSlots() ? null
            : inventory.distillInput()
                .getStackInSlot(index);
    }

    @Override
    public int distillInputSlots() {
        return inventory.distillInput()
            .getSlots();
    }

    @Override
    public void consumeOneDistillInput(int index) {
        ItemStack stack = distillInputStack(index);
        if (stack == null) return;
        ItemStack rest = stack.stackSize <= 1 ? null : stack.copy();
        if (rest != null) rest.stackSize--;
        inventory.distillInput()
            .setStackInSlot(index, rest);
        inventory.markDirty();
    }

    @Override
    public int depositItem(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return 0;
        int want = stack.stackSize;
        int moved = inventory.depositIntoStorage(stack);
        if (moved >= want) return moved;
        ItemStack rest = stack.copy();
        rest.stackSize = want - moved;
        return moved + moveToPlayer(rest);
    }

    public int moveToPlayer(ItemStack stack) {
        return PocketItemExit.giveIntoInventory(player(), stack);
    }

    public int depositToPlayerFirst(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return 0;
        int moved = moveToPlayer(stack.copy());
        if (moved >= stack.stackSize) return stack.stackSize;
        ItemStack rest = stack.copy();
        rest.stackSize -= moved;
        return moved + depositItem(rest);
    }

    public static int movedByVanillaContract(boolean accepted, int want, int rest) {
        return want <= 0 ? 0 : accepted ? want : Math.max(0, want - Math.max(0, rest));
    }

    @Override
    public int fluidBarRoom(int tank, FluidStack probe) {
        return inventory.fluidBarRoom(tank, probe);
    }

    @Override
    public int depositFluid(int tank, FluidStack stack) {
        return inventory.depositFluidIntoBar(tank, stack);
    }

    @Override
    public long fluidBarRoomL(int tank, FluidStack probe) {
        return inventory.fluidBarRoomL(tank, probe);
    }

    @Override
    public long depositFluidL(int tank, Fluid fluid, long amount) {
        return inventory.fillOwnTankL(tank, fluid, amount);
    }

    @Override
    public long drainOwnTankL(int tank, long amount) {
        return inventory.drainOwnTankL(tank, amount);
    }

    @Override
    public boolean storageStackUpgraded() {
        return inventory.storageStackUpgraded();
    }

    @Override
    public int storageStackUpgradeCount() {
        return inventory.storageStackUpgradeCount();
    }

    @Override
    public int fluidTankCount() {
        return PocketInventory.tankCount();
    }

    @Override
    public FluidStack fluidInTank(int tank) {
        return inventory.ownTankFluid(tank);
    }

    @Override
    public int drainOwnTank(int tank, int amount) {
        return inventory.drainOwnTank(tank, amount);
    }

    @Override
    public Map<String, Integer> essenceStock() {
        return inventory.essence()
            .snapshot();
    }

    @Override
    public int drainEssence(String tag, int points) {
        int removed = inventory.essence()
            .extract(tag, points);
        if (removed > 0) {
            inventory.recordEssenceDelta(tag, -removed);
            inventory.markDirty();
        }
        return removed;
    }

    @Override
    public int storageSlots() {
        return inventory.storage()
            .getSlots();
    }

    @Override
    public ItemStack storageStackAt(int slot) {
        return slot < 0 || slot >= storageSlots() ? null
            : inventory.storage()
                .getStackInSlot(slot);
    }

    @Override
    public void setStorageStackAt(int slot, ItemStack stack) {
        if (slot < 0 || slot >= storageSlots()) return;
        inventory.storage()
            .setStackInSlot(slot, stack);
        inventory.markDirty();
    }

    @Override
    public boolean isStorageGhostDeclared(int slot) {
        return inventory.isGhostItemSlot(slot);
    }
}

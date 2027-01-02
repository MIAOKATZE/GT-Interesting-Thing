// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Field;
import java.util.UUID;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.common.items.pocket.magnet.PocketMagnetClaims;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.gameevent.PlayerEvent;

/** Behavior tests of persistence/compensation ownership, without a Panel, widgets or an action-handler fixture. */
public final class PocketRuntimeSessionTest {

    private static final class Player extends EntityPlayerMP {

        GameProfile profile;
        int dropped;

        @Override
        public EntityItem entityDropItem(ItemStack stack, float height) {
            check(stack.getItem() == Items.gold_ingot && stack.stackSize <= 64, "only natural overflow may drop");
            dropped += stack.stackSize;
            return null;
        }

        private Player() {
            super(null, null, null, null);
        }

        @Override
        public GameProfile getGameProfile() {
            return profile;
        }
    }

    private static final class RefusingRoot extends NBTTagCompound {

        boolean refuse;

        @Override
        public NBTBase copy() {
            if (refuse) throw new IllegalStateException("injected serialization failure");
            return super.copy();
        }

        @Override
        public NBTBase getTag(String key) {
            if (refuse && "unknown".equals(key)) throw new IllegalStateException("injected metadata encoding failure");
            return super.getTag(key);
        }
    }

    private static final class Fixture {

        final Player player;
        final RefusingRoot root = new RefusingRoot();
        final ItemStack carrier = new ItemStack(Items.stick);
        final PocketRuntimeSession session;

        Fixture() throws Exception {
            player = player(new GameProfile(UUID.randomUUID(), "pocket-runtime"));
            root.setString("unknown", "keep");
            carrier.setTagCompound(root);
            player.inventory.mainInventory[0] = carrier;
            PocketInventory initial = PocketInventory.readFrom(root);
            initial.essence()
                .add("aer", 100);
            initial.writeTo(root);
            session = new PocketRuntimeSession(
                () -> player,
                () -> player.inventory.mainInventory[0],
                0,
                carrier,
                false);
        }
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(PocketRuntimeSessionTest.class, args)) return;
        PocketFluidOpsTest.verifyFluidPublication();
        Fixture clean = new Fixture();
        clean.session.drainEssence("aer", 16);
        clean.session.persistIdle();
        check(
            PocketInventory.readFrom(clean.carrier.getTagCompound())
                .essence()
                .get("aer") == 100,
            "open idle is read-only");
        clean.session.close();
        check(
            clean.carrier.getTagCompound() != clean.root && "keep".equals(clean.root.getString("unknown"))
                && PocketInventory.readFrom(clean.carrier.getTagCompound())
                    .essence()
                    .get("aer") == 84
                && !clean.session.inventory()
                    .isDirty(),
            "close publishes a fresh complete root and preserves unknown keys");
        Fixture failure = new Fixture();
        failure.session.drainEssence("aer", 16);
        failure.root.refuse = true;
        rejects(failure.session::persistFinal);
        check(
            failure.session.inventory()
                .isDirty()
                && failure.session.inventory()
                    .essenceDeltas()
                    .get("aer") == -16
                && PocketInventory.readFrom(failure.carrier.getTagCompound())
                    .essence()
                    .get("aer") == 100,
            "serialization failure retains baseline, dirty state and compensation journal");
        failure.root.refuse = false;
        failure.session.persistFinal();
        check(
            PocketInventory.readFrom(failure.carrier.getTagCompound())
                .essence()
                .get("aer") == 84,
            "failed save can retry exactly once");
        Fixture nested = new Fixture();
        nested.session.drainEssence("aer", 16);
        nested.session.setStorageStackAt(0, nested.carrier);
        nested.session.persistFinal();
        check(
            nested.session.inventory()
                .isDirty()
                && nested.session.essence()
                    .get("aer") == 84,
            "self nesting refuses serialization without destroying accepted state");
        PocketSessions.register(nested.session);
        rejects(() -> PocketSessions.flushBeforeReplacement(nested.session.playerId()));
        check(PocketSessions.peek(nested.session.playerId()) == nested.session, "unflushed session cannot be replaced");
        nested.session.setStorageStackAt(0, null);
        PocketSessions.flushBeforeReplacement(nested.session.playerId());
        PocketSessions.forget(nested.session.playerId());
        Fixture lost = new Fixture();
        lost.session.drainEssence("aer", 16);
        PocketCarrierIdentity.capture(lost.carrier, true);
        lost.session.persistFinal();
        lost.session.persistFinal();
        check(
            lost.session.essence()
                .get("aer") == 84
                && lost.session.inventory()
                    .essenceDeltas()
                    .get("aer") == -16
                && lost.session.inventory()
                    .isDirty(),
            "revoked authority retains the accepted quantity, dirty state and journal");
        Fixture duplicate = new Fixture();
        duplicate.player.inventory.mainInventory[1] = duplicate.carrier.copy();
        duplicate.session.drainEssence("aer", 16);
        duplicate.session.persistFinal();
        check(
            duplicate.session.carrierStack() == null && PocketInventory.readFrom(duplicate.root)
                .essence()
                .get("aer") == 100,
            "ambiguous token never chooses or overwrites either carrier");
        verifyDirtyWakeups();
        verifyRetryRenewal();
        verifyCleanRefundWakeup();
        verifyIncomingDelivery();
        verifyInterruptedIncoming();
        verifyRetiredWriter();
        verifyLongRefund();
        verifyClaimDeadlines();
        verifyCommitBoundaries();
        verifyCorruptInput();
        verifyPartialRefundReload();
        verifyRelocatedElementWrites();
        verifyRecoveryRecord();
        verifyDeliveryBeforeDeparture();
        verifyLogoutAndReconnect();
        verifyReconnectWithoutLogout();
        verifyRespawnCopy();
        verifyFailedSerializationOnLogout();
        System.out.println(
            "PocketRuntimeSessionTest: PASS (persistence, carrier authority, compensation, logout, reconnect, shutdown)");
    }

    private static void verifyDirtyWakeups() throws Exception {
        Fixture fixture = new Fixture();
        PocketRuntimeSession session = fixture.session;
        UUID id = session.playerId();
        PocketInventory inventory = session.inventory();
        inventory.storage()
            .setStackInSlot(0, new ItemStack(Items.gold_ingot, 3));
        PocketSessions.register(session);
        PocketSessions.flushTick();
        check(read(fixture).storageStack(0).stackSize == 3, "registration must notice earlier writes");

        inventory.essence()
            .add("aer", 2);
        PocketSessions.flushTick();
        check(
            read(fixture).essence()
                .get("aer") == 102,
            "direct essence change wakes a clean session");
        inventory.fillOwnTank(
            0,
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 1000));
        inventory.drainOwnTank(0, 100);
        PocketSessions.flushTick();
        check(read(fixture).tankTruthAt(0) == 900, "multiple fluid writes publish their final truth");
        inventory.storage()
            .setStackInSlot(0, new ItemStack(Items.gold_ingot, 6));
        inventory.storage()
            .extractItem(0, 1, false);
        PocketSessions.flushTick();
        check(read(fixture).storageStack(0).stackSize == 5, "direct handler callbacks wake at END");

        Field pending = ReflectTestHelper.field(PocketRuntimeSession.class, "pendingOutgoing");
        pending.set(session, new NBTTagCompound() {

            @Override
            public NBTBase copy() {
                session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 13));
                return super.copy();
            }
        });
        session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 7));
        PocketSessions.flushTick();
        check(
            inventory.isDirty() && read(fixture).storageStack(0).stackSize == 7,
            "a mutation after encoding is not acknowledged by that commit");
        pending.set(session, null);
        PocketSessions.flushTick();
        check(
            !inventory.isDirty() && read(fixture).storageStack(0).stackSize == 13,
            "a mutation during publication wakes the following END");

        fixture.player.inventory.mainInventory[0] = null;
        session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 14));
        PocketSessions.flushTick();
        check(inventory.isDirty(), "detached carrier cannot acknowledge inventory");
        fixture.player.inventory.mainInventory[0] = fixture.carrier;
        PocketSessions.flushBeforeReplacement(id);
        PocketRuntimeSession replacement = new PocketRuntimeSession(
            () -> fixture.player,
            () -> null,
            -1,
            fixture.carrier,
            false,
            false,
            read(fixture));
        PocketSessions.register(replacement);
        session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 15));
        replacement.inventory()
            .storage()
            .setStackInSlot(0, new ItemStack(Items.gold_ingot, 16));
        PocketSessions.flushTick();
        check(
            PocketSessions.peek(id) == replacement && read(fixture).storageStack(0).stackSize == 16
                && !replacement.inventory()
                    .isDirty()
                && inventory.isDirty(),
            "old retries cannot delay a headless replacement");
        PocketSessions.forget(id);
    }

    private static PocketInventory read(Fixture fixture) {
        return PocketInventory.readFrom(fixture.carrier.getTagCompound());
    }

    private static void verifyRetryRenewal() throws Exception {
        Fixture a = new Fixture();
        Fixture b = new Fixture();
        for (Fixture f : new Fixture[] { a, b }) {
            PocketSessions.register(f.session);
            f.player.inventory.mainInventory[0] = null;
        }
        long second = java.util.concurrent.TimeUnit.SECONDS.toNanos(1);
        a.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 17));
        PocketSessions.flushTick(0);
        b.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 17));
        PocketSessions.flushTick(second / 2);
        check(
            a.session.inventory()
                .isDirty()
                && b.session.inventory()
                    .isDirty(),
            "both missing carriers retain work");

        PocketSessions.flushTick(second);
        a.player.inventory.mainInventory[0] = a.carrier;
        b.player.inventory.mainInventory[0] = b.carrier;
        a.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 18));
        PocketSessions.flushTick(second + second / 2);
        check(
            read(b).storageStack(0).stackSize == 17 && read(a).storageStack(0) == null,
            "renewing the first retry cannot hide an earlier peer or bypass the delay");
        PocketSessions.flushTick(2 * second);
        check(read(a).storageStack(0).stackSize == 18, "retry captures later writes");
        PocketSessions.forget(a.session.playerId());
        PocketSessions.forget(b.session.playerId());
    }

    private static void verifyInterruptedIncoming() throws Exception {
        Fixture f = new Fixture();
        PocketTransferReservation ticket = PocketTransferReservation.essence("aer", 37, "external");
        check(f.session.beginIncoming() && f.session.prepareIncoming(ticket), "extraction registered");
        f.session.endIncoming();
        PocketRuntimeSession restored = new PocketRuntimeSession(() -> f.player, () -> f.carrier, 0, f.carrier, false);
        check(
            restored.hasPendingOutgoingTransfer() && !restored.beginIncoming()
                && !restored.hasKnownRefund()
                && restored.essence()
                    .get("aer") == 100
                && restored.outgoingTransferDiagnostic()
                    .contains(ticket.token()),
            "unknown extraction blocks replay and cannot mint a balance on reload");
        restored.acknowledgeOutgoingConsumed(ticket.token(), "test");
        check(restored.beginIncoming(), "operator acknowledgment releases the matching receipt");
        restored.endIncoming();
        check(
            read(f).essence()
                .get("aer") == 100,
            "acknowledgment never credits an unknown delivery");
    }

    private static void verifyRetiredWriter() throws Exception {
        Fixture f = new Fixture();
        PocketSessions.register(f.session);
        UUID player = f.session.playerId();
        f.session.setStorageStackAt(0, new ItemStack(Items.iron_ingot, 17));
        PocketSessions.forget(player);
        f.session.setStorageStackAt(0, new ItemStack(Items.iron_ingot, 42));
        f.session.persistFinal();
        PocketSessions.flushTick();
        check(
            read(f).storageStack(0).stackSize == 17 && f.session.carrierStack() == null,
            "late close and tick callbacks lose write authority after retirement");
    }

    private static void verifyIncomingDelivery() throws Exception {
        Fixture f = new Fixture();
        PocketRuntimeSession session = f.session;
        for (int slot = 0; slot < session.storageSlots(); slot++)
            session.setStorageStackAt(slot, new ItemStack(Items.iron_ingot, 64));
        check(session.beginIncoming(), "admit the external extraction");
        try {
            check(
                !session.beginIncoming() && session.reserveOutgoingEssence("aer", 1, "nested") == null,
                "a reentrant target cannot borrow the active receipt slot");
            PocketTransferReservation delivery = PocketTransferReservation
                .item(0, new ItemStack(Items.gold_ingot), 10, "incoming");
            check(session.prepareIncoming(delivery), "withdrawal recorded before external mutation");
            session.completeIncoming(delivery, 10);
        } finally {
            session.endIncoming();
        }
        check(!session.beginIncoming() && session.hasKnownRefund(), "an unplaced delivery is saved and protected");
        PocketRuntimeSession restored = new PocketRuntimeSession(() -> f.player, () -> f.carrier, 0, f.carrier, false);
        restored.setStorageStackAt(0, null);
        restored.persistFinal();
        restored.persistFinal();
        check(
            read(f).storageStack(0).stackSize == 10 && read(f).storageStack(0)
                .getItem() == Items.gold_ingot && !restored.hasPendingOutgoingTransfer(),
            "known incoming balance released only once after reload");

        PocketTransferReservation ticket = restored.reserveOutgoingItem(0, restored.storageStackAt(0), 10, "external");
        restored.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 60));
        restored.completeOutgoing(ticket, 8);
        rejects(() -> restored.completeOutgoing(ticket, 8));
        check(
            restored.storageStackAt(0).stackSize == 64 && f.carrier.getTagCompound()
                .getCompoundTag(PocketTransferReservation.NBT_KEY)
                .getLong("amount") == 4,
            "replaying a partly settled external response cannot inflate the return balance");
    }

    private static void verifyLongRefund() throws Exception {
        Fixture f = new Fixture();
        FluidStack water = new FluidStack(FluidRegistry.WATER, 1);
        water.tag = new NBTTagCompound();
        water.tag.setInteger("marker", 73);
        long balance = 3_000_000_000L;
        PocketTransferReservation legacy = PocketTransferReservation.fluid(0, water, balance, "legacy");
        legacy.knownRemainder(balance);
        legacy.record.setString("extension", "retained");
        f.carrier.getTagCompound()
            .setTag(PocketTransferReservation.NBT_KEY, legacy.record);
        for (int pass = 0; pass < 2; pass++) {
            PocketRuntimeSession restored = new PocketRuntimeSession(
                () -> f.player,
                () -> f.carrier,
                0,
                f.carrier,
                false);
            restored.persistFinal();
            PocketInventory saved = read(f);
            NBTTagCompound receipt = f.carrier.getTagCompound()
                .getCompoundTag(PocketTransferReservation.NBT_KEY);
            long accounted = receipt.getLong("amount");
            for (int tank = 0; tank < PocketInventory.tankCount(); tank++) {
                accounted += saved.tankTruthAt(tank);
                if (saved.tankTruthAt(tank) > 0) check(
                    saved.ownTankFluid(tank)
                        .isFluidEqual(water),
                    "tagged return keeps fluid identity");
            }
            check(
                receipt.getLong("amount") < balance && accounted == balance
                    && "retained".equals(receipt.getString("extension"))
                    && legacy.token()
                        .equals(receipt.getString("token")),
                "over-int legacy fluid balances survive retry without truncation or duplication");
        }
    }

    private static void verifyCleanRefundWakeup() throws Exception {
        Fixture fixture = new Fixture();
        PocketRuntimeSession session = fixture.session;
        for (int i = 1; i < session.storageSlots(); i++)
            session.setStorageStackAt(i, new ItemStack(Items.iron_ingot, 64));
        session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 64));
        PocketTransferReservation ticket = session.reserveOutgoingItem(0, session.storageStackAt(0), 10, "end-test");
        session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 64));
        session.completeOutgoing(ticket, 10);
        PocketRuntimeSession reopened = new PocketRuntimeSession(
            () -> fixture.player,
            () -> fixture.player.inventory.mainInventory[0],
            0,
            fixture.carrier,
            false);
        PocketSessions.register(reopened);
        PocketSessions.flushTick();
        check(
            !reopened.inventory()
                .isDirty() && reopened.hasPendingOutgoingTransfer(),
            "a full clean carrier retains its receipt");
        for (int i = 1; i <= 2; i++) {
            reopened.storageStackAt(0).stackSize -= 5;
            check(
                !reopened.inventory()
                    .isDirty(),
                "capacity became available without a dirty callback");
            PocketSessions.flushTick();
            check(
                reopened.storageStackAt(0).stackSize == 64 && read(fixture).storageStack(0).stackSize == 64
                    && fixture.carrier.getTagCompound()
                        .getCompoundTag(PocketTransferReservation.NBT_KEY)
                        .getLong("amount") == (2 - i) * 5L,
                "END settles just the available part of a clean pending refund");
        }
        check(!reopened.hasPendingOutgoingTransfer(), "refund receipt consumed once");
        PocketSessions.forget(reopened.playerId());
    }

    private static void verifyClaimDeadlines() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ItemStack a = new ItemStack(Items.stick);
        ItemStack b = a.copy();
        int id = 776;
        check(PocketMagnetClaims.claim(first, id, a, 2), "initial claim");
        PocketMagnetClaims.advanceTick();
        PocketMagnetClaims.release(first, id);
        check(PocketMagnetClaims.claim(second, id, b, 2), "entity may be reclaimed");
        PocketMagnetClaims.release(first, id);
        check(PocketMagnetClaims.isClaimed(id), "stale release cannot drop another owner's reservation");
        for (int i = 1; i < PocketMagnetClaims.CLAIM_STALE_TICKS; i++) PocketMagnetClaims.advanceTick();
        check(
            PocketMagnetClaims.isClaimed(id) && !PocketMagnetClaims.claim(first, id, a, 1),
            "previous deadline cannot remove a newer owner's claim");
        PocketMagnetClaims.advanceTick();
        check(!PocketMagnetClaims.isClaimed(id), "second claim expires without carrier activity");

        // Cancel an entire leading deadline while two later cohorts remain live.
        check(PocketMagnetClaims.claim(first, id, a, 2), "leading deadline");
        PocketMagnetClaims.advanceTick();
        check(PocketMagnetClaims.claim(second, id + 1, b, 2), "middle deadline");
        PocketMagnetClaims.advanceTick();
        check(PocketMagnetClaims.claim(second, id + 2, b, 2), "last deadline");
        PocketMagnetClaims.forget(first);
        for (int i = 2; i < PocketMagnetClaims.CLAIM_STALE_TICKS; i++) PocketMagnetClaims.advanceTick();
        check(PocketMagnetClaims.liveClaimCount() == 2, "cancelled deadline cannot expire later claims");
        PocketMagnetClaims.advanceTick();
        check(
            !PocketMagnetClaims.isClaimed(id + 1) && PocketMagnetClaims.isClaimed(id + 2),
            "wake exactly the next surviving cohort");
        PocketMagnetClaims.advanceTick();
        check(PocketMagnetClaims.liveClaimCount() == 0, "last deadline must remain armed");

        for (int i = 0; i < 128; i++) {
            check(PocketMagnetClaims.claim(first, id, a, 1), "cancel and rearm");
            PocketMagnetClaims.forget(first);
        }
        PocketMagnetClaims.noteScanBackoff(first, 2);
        for (int i = 0; i < 200; i++) PocketMagnetClaims.advanceTick();
        check(
            PocketMagnetClaims.scanBackoffLeft(first) == 2 && PocketMagnetClaims.isScanCooling(first)
                && PocketMagnetClaims.isScanCooling(first)
                && !PocketMagnetClaims.isScanCooling(first),
            "only carrier scans spend backoff");
        check(PocketMagnetClaims.claim(first, id, a, 1), "stop cleanup");
        PocketLifecycleHandler.onServerStopping();
        check(PocketMagnetClaims.liveClaimCount() == 0 && PocketSessions.liveSessions() == 0, "stop releases work");
    }

    private static void verifyCommitBoundaries() throws Exception {
        Fixture fixture = new Fixture();
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 7));
        fixture.session.inventory()
            .fillOwnTank(
                0,
                new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 1000));
        fixture.session.persistFinal();
        fixture.session.setStorageStackAt(0, null);
        fixture.session.inventory()
            .drainOwnTank(0, 1000);
        fixture.session.drainEssence("aer", 100);
        fixture.session.persistFinal();
        NBTTagCompound empty = fixture.carrier.getTagCompound();
        check(
            !empty.hasKey(PocketConstants.ITEM_CONTENTS) && !empty.hasKey(PocketConstants.FLUID_BAR)
                && !empty.hasKey(PocketConstants.ESSENCE_CELL_ORDER),
            "empty snapshots remove old items, fluids and essence order from the carrier");
        check(
            PocketInventory.readFrom(empty)
                .storage()
                .getStackInSlot(0) == null
                && PocketInventory.readFrom(empty)
                    .tankTruthAt(0) == 0
                && PocketInventory.readFrom(empty)
                    .essence()
                    .get("aer") == 0,
            "all three channels stay empty after reopening");
        PocketElementStore elements = fixture.session.inventory()
            .elements();
        elements.add("aer", 7);
        fixture.session.setStorageStackAt(0, new ItemStack(Items.iron_ingot));
        fixture.session.persistFinal();
        elements.add("aer", 3);
        check(
            PocketElementStore.attach(fixture.carrier.getTagCompound())
                .get("aer") == 10,
            "retained element views follow the published root across multiple commits");
        fixture.session.drainEssence("aer", 0);
        fixture.session.inventory()
            .essence()
            .add("aer", 20);
        fixture.session.markDirty();
        RefusingRoot receipt = new RefusingRoot();
        receipt.refuse = true;
        Field pending = ReflectTestHelper.field(PocketRuntimeSession.class, "pendingOutgoing");
        pending.set(fixture.session, receipt);
        rejects(fixture.session::persistFinal);
        check(
            fixture.session.inventory()
                .isDirty()
                && fixture.session.inventory()
                    .essenceDeltas()
                    .get("aer") == 20
                && PocketInventory.readFrom(fixture.carrier.getTagCompound())
                    .essence()
                    .get("aer") == 0,
            "receipt encoding failure after inventory encoding preserves baseline, quantity and journal");
        pending.set(fixture.session, null);
        fixture.session.persistFinal();
        check(
            !fixture.session.inventory()
                .isDirty() && fixture.session.inventory()
                    .essenceDeltas()
                    .isEmpty()
                && PocketInventory.readFrom(fixture.carrier.getTagCompound())
                    .essence()
                    .get("aer") == 20,
            "retry acknowledges only the successfully published inventory");
        PocketSessions.register(fixture.session);
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 11));
        fixture.session.persistIdle();
        check(
            PocketInventory.readFrom(fixture.carrier.getTagCompound())
                .storage()
                .getStackInSlot(0).stackSize == 1,
            "ordinary driver writes are deferred within the tick");
        PocketSessions.flushTick();
        check(
            PocketInventory.readFrom(fixture.carrier.getTagCompound())
                .storage()
                .getStackInSlot(0).stackSize == 11,
            "tick end publishes the accumulated changes");
        PocketSessions.forget(fixture.session.playerId());
    }

    private static void verifyCorruptInput() throws Exception {
        Fixture fixture = new Fixture();
        NBTTagCompound malformed = (NBTTagCompound) fixture.carrier.getTagCompound()
            .copy();
        malformed.setString(PocketConstants.ITEM_CONTENTS, "unreadable");
        NBTTagCompound original = (NBTTagCompound) malformed.copy();
        rejects(() -> PocketInventory.readFrom(malformed));
        check(malformed.equals(original), "wrong tag types retain the complete original document");
        NBTTagCompound duplicate = new NBTTagCompound();
        NBTTagCompound group = new NBTTagCompound();
        net.minecraft.nbt.NBTTagList entries = new net.minecraft.nbt.NBTTagList();
        NBTTagCompound item = new ItemStack(Items.gold_ingot).writeToNBT(new NBTTagCompound());
        item.setInteger("Slot", 0);
        entries.appendTag(item);
        entries.appendTag(item.copy());
        group.setTag("Items", entries);
        duplicate.setTag(PocketConstants.ITEM_CONTENTS, group);
        rejects(() -> PocketInventory.readFrom(duplicate));
        item.setInteger("Slot", -1);
        rejects(() -> PocketInventory.readFrom(duplicate));
        NBTTagCompound unknown = new NBTTagCompound();
        unknown.setString("FluidName", "gtit_missing_test_fluid");
        unknown.setInteger("Amount", 1000);
        NBTTagCompound fluidRoot = new NBTTagCompound();
        fluidRoot.setTag(PocketConstants.FLUID_BAR, unknown);
        rejects(() -> PocketInventory.readFrom(fluidRoot));
        check(unknown.getInteger("Amount") == 1000, "unregistered fluid data remains intact");
    }

    private static void verifyRecoveryRecord() throws Exception {
        Fixture fixture = new Fixture();
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 13));
        fixture.session.drainEssence("aer", 16);
        PocketUpgrades.installStackCount(fixture.carrier, 1);
        fixture.session.essence()
            .add("ignis", 777);
        NBTTagCompound record = fixture.session.recoverySnapshot();
        java.nio.file.Path directory = java.nio.file.Files.createTempDirectory("gtit-pocket-recovery-");
        java.nio.file.Path file = directory.resolve("pending.dat");
        try {
            com.miaokatze.gtit.util.AtomicNbtFile.writeCompressedAndSync(record, file.toFile(), path -> {
                try (java.io.InputStream input = java.nio.file.Files.newInputStream(path)) {
                    net.minecraft.nbt.CompressedStreamTools.readCompressed(input);
                }
            });
            NBTTagCompound saved;
            try (java.io.InputStream input = java.nio.file.Files.newInputStream(file)) {
                saved = net.minecraft.nbt.CompressedStreamTools.readCompressed(input);
            }
            PocketInventory pending = PocketInventory.readFrom(saved.getCompoundTag("pendingContents"));
            check(
                pending.storageStack(0).stackSize == 13 && pending.essence()
                    .get("aer") == 84
                    && pending.essence()
                        .get("ignis") == 777
                    && saved.getCompoundTag("carrierBaseline")
                        .hasKey("tag"),
                "durable recovery record retains the carrier baseline and pending quantities");
            check(
                fixture.session.inventory()
                    .isDirty()
                    && fixture.session.inventory()
                        .essenceDeltas()
                        .get("aer") == -16,
                "writing recovery material never acknowledges or reverses the pending inventory");
        } finally {
            java.nio.file.Files.deleteIfExists(file);
            java.nio.file.Files.deleteIfExists(directory);
        }
    }

    private static void verifyRelocatedElementWrites() throws Exception {
        Fixture fixture = new Fixture();
        PocketElementStore retained = fixture.session.inventory()
            .elements();
        retained.add("aer", 4);
        ItemStack moved = fixture.carrier.copy();
        fixture.player.inventory.mainInventory[0] = null;
        fixture.player.inventory.mainInventory[1] = moved;
        check(fixture.session.carrierStack() == moved, "the new host resolves the copied carrier");
        PocketElementStore.attach(moved.getTagCompound())
            .add("aer", 3);
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot));
        fixture.session.persistFinal();
        check(
            retained.get("aer") == 7 && PocketElementStore.attach(moved.getTagCompound())
                .get("aer") == 7,
            "passive writes after relocation survive the next complete snapshot");
        fixture.player.inventory.mainInventory[1] = null;
        fixture.session.setStorageStackAt(0, null);
        fixture.session.persistFinal();
        check(
            fixture.session.inventory()
                .isDirty()
                && PocketInventory.readFrom(moved.getTagCompound())
                    .storageStack(0) != null,
            "a detached cached carrier cannot acknowledge an unowned write");
    }

    private static void verifyPartialRefundReload() throws Exception {
        Fixture fixture = new Fixture();
        for (int slot = 1; slot < fixture.session.storageSlots(); slot++)
            fixture.session.setStorageStackAt(slot, new ItemStack(Items.iron_ingot, 64));
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 64));
        PocketTransferReservation transfer = fixture.session
            .reserveOutgoingItem(0, fixture.session.storageStackAt(0), 10, "refund-reload-test");
        check(transfer != null, "outgoing reservation publishes before the target is called");
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 64));
        fixture.session.completeOutgoing(transfer, 10);
        PocketRuntimeSession reloaded = new PocketRuntimeSession(
            () -> fixture.player,
            () -> fixture.player.inventory.mainInventory[0],
            0,
            fixture.carrier,
            false);
        reloaded.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 59));
        reloaded.persistFinal();
        check(
            fixture.carrier.getTagCompound()
                .getCompoundTag(PocketTransferReservation.NBT_KEY)
                .getLong("amount") == 5,
            "partial recovery publishes the remaining refund amount");
        PocketRuntimeSession next = new PocketRuntimeSession(
            () -> fixture.player,
            () -> fixture.player.inventory.mainInventory[0],
            0,
            fixture.carrier,
            false);
        next.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 59));
        next.persistFinal();
        check(
            next.storageStackAt(0).stackSize == 64 && !fixture.carrier.getTagCompound()
                .hasKey(PocketTransferReservation.NBT_KEY),
            "a second reload returns only the remaining five items and clears the completed receipt");
    }

    private static void verifyDeliveryBeforeDeparture() throws Exception {
        for (boolean creative : new boolean[] { false, true }) {
            for (int space : new int[] { 0, 5, 12, 64 }) {
                Fixture f = new Fixture();
                UUID id = f.session.playerId();
                f.player.capabilities = new PlayerCapabilities();
                f.player.capabilities.isCreativeMode = creative;
                ItemNekoDimensionPocket.setOpenFlag(f.carrier, true);
                PocketSessions.register(f.session);
                for (int slot = 0; slot < f.session.storageSlots(); slot++)
                    f.session.setStorageStackAt(slot, new ItemStack(Items.iron_ingot, 64));
                ItemStack[] main = f.player.inventory.mainInventory;
                for (int slot = 2; slot < main.length; slot++) main[slot] = new ItemStack(Items.iron_ingot, 64);
                if (space < 64) main[1] = new ItemStack(Items.gold_ingot, 64 - space);
                ItemStack source = new ItemStack(Items.gold_ingot, 12);
                int accepted = f.session.depositItem(source);
                check(
                    accepted == Math.min(space, 12) && source.stackSize == 12,
                    "pocket fallback must report only items actually stored, without consuming the caller's stack");
                source.stackSize -= accepted;
                if (source.stackSize > 0) {
                    check(f.session.depositItem(source) == 0, "retry against full inventory must consume nothing");
                    check(PocketItemExit.giveOrDrop(f.player, source), "unconditional delivery drops only overflow");
                }

                if (space == 64) PocketSessions.flushBeforeStop();
                else PocketLifecycleHandler.INSTANCE.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(f.player));
                InventoryPlayer restored = new InventoryPlayer(f.player);
                restored.readFromNBT(f.player.inventory.writeToNBT(new NBTTagList()));
                check(
                    restored.mainInventory[1].stackSize + f.player.dropped == 64 - space + 12,
                    "reloaded inventory and drops conserve the source quantity");
                check(
                    PocketSessions.peek(id) == null && !f.session.isOpen()
                        && !ItemNekoDimensionPocket.isOpenFlag(restored.mainInventory[0]),
                    "logout and stop close the session before the carrier is serialized");
                check(
                    PocketInventory.readFrom(restored.mainInventory[0].getTagCompound())
                        .storageStack(0).stackSize == 64,
                    "the last dirty pocket state survives departure");
            }
        }
    }

    private static void verifyLogoutAndReconnect() throws Exception {
        final Fixture fixture = new Fixture();
        final UUID uuid = fixture.session.playerId();
        fixture.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 37));
        fixture.player.inventory.mainInventory[1] = fixture.carrier.copy();
        PocketSessions.register(fixture.session);
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(fixture.player));
        check(
            PocketSessions.peek(uuid) == fixture.session && fixture.session.inventory()
                .isDirty(),
            "ambiguous carrier keeps the original dirty session without escaping the logout callback");
        rejects(() -> PocketSessions.flushBeforeReplacement(uuid));
        fixture.player.inventory.mainInventory[1] = null;
        PocketSessions.sweepOrphans();
        check(
            PocketInventory.readFrom(fixture.root)
                .storage()
                .getStackInSlot(0) == null,
            "sweeping an offline player must not write to the departed ItemStack reference");

        final Player rejoined = player(fixture.player.profile);
        final ItemStack candidate = fixture.carrier.copy();
        rejoined.inventory.mainInventory[0] = candidate;
        candidate.getTagCompound()
            .setString("unknown", "changed while offline");
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(rejoined));
        check(
            fixture.session.inventory()
                .isDirty()
                && "changed while offline".equals(
                    candidate.getTagCompound()
                        .getString("unknown")),
            "a matching token alone does not authorize overwriting a changed saved carrier");
        candidate.getTagCompound()
            .setString("unknown", "keep");
        rejoined.inventory.mainInventory[1] = candidate.copy();
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(rejoined));
        check(
            PocketSessions.peek(uuid) == fixture.session,
            "two matching carriers on reconnect keep the write pending");
        rejoined.inventory.mainInventory[1] = null;
        PocketSessions.flushBeforeOpening(rejoined);
        final ItemStack restored = PocketInventory.readFrom(candidate.getTagCompound())
            .storage()
            .getStackInSlot(0);
        check(
            PocketSessions.peek(uuid) == null && restored != null
                && restored.getItem() == Items.gold_ingot
                && restored.stackSize == 37,
            "reopening a unique unchanged carrier writes the pending items to the current player");
        check(
            PocketInventory.readFrom(fixture.root)
                .storage()
                .getStackInSlot(0) == null,
            "recovery leaves the departed player's carrier untouched");
    }

    private static void verifyReconnectWithoutLogout() throws Exception {
        final Fixture old = new Fixture();
        final UUID uuid = old.session.playerId();
        old.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 5));
        PocketSessions.register(old.session);
        final Player rejoined = player(old.player.profile);
        final ItemStack copy = old.carrier.copy();
        rejoined.inventory.mainInventory[0] = copy;
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(rejoined));
        final ItemStack restored = PocketInventory.readFrom(copy.getTagCompound())
            .storage()
            .getStackInSlot(0);
        check(
            PocketSessions.peek(uuid) == null && restored != null
                && restored.stackSize == 5
                && PocketInventory.readFrom(old.root)
                    .storage()
                    .getStackInSlot(0) == null,
            "new login may finish the pending write without mutating the old player object");
    }

    private static void verifyRespawnCopy() throws Exception {
        Fixture previous = new Fixture();
        PocketSessions.register(previous.session);
        ItemNekoDimensionPocket.setOpenFlag(previous.carrier, true);
        previous.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot, 17));
        Player respawned = player(previous.player.profile);
        respawned.inventory.copyInventory(previous.player.inventory);
        PocketLifecycleHandler.INSTANCE.onRespawn(new PlayerEvent.PlayerRespawnEvent(respawned));
        ItemStack current = respawned.inventory.mainInventory[0];
        check(
            previous.session.player() == respawned && previous.session.carrierStack() == current
                && !previous.session.isOpen()
                && !ItemNekoDimensionPocket.isOpenFlag(current)
                && PocketInventory.readFrom(current.getTagCompound())
                    .storageStack(0).stackSize == 17
                && read(previous).storageStack(0) == null,
            "vanilla respawn copy becomes the only active host");
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(previous.player));
        check(
            PocketSessions.peek(respawned.profile.getId()) == previous.session,
            "a late logout from the old player cannot release the respawned writer");
        PocketSessions.forget(respawned.profile.getId());
    }

    private static void verifyFailedSerializationOnLogout() throws Exception {
        final Fixture refusing = new Fixture();
        final UUID refusingId = refusing.session.playerId();
        refusing.session.setStorageStackAt(0, new ItemStack(Items.gold_ingot));
        refusing.root.refuse = true;
        PocketSessions.register(refusing.session);
        PocketLifecycleHandler.INSTANCE.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(refusing.player));
        check(
            PocketSessions.peek(refusingId) == refusing.session,
            "serialization exceptions keep the pending logout session");

        final Fixture other = new Fixture();
        final UUID otherId = other.session.playerId();
        other.session.drainEssence("aer", 12);
        PocketSessions.register(other.session);
        PocketSessions.flushBeforeStop();
        check(
            PocketSessions.peek(refusingId) == refusing.session && PocketSessions.peek(otherId) == null
                && PocketInventory.readFrom(other.carrier.getTagCompound())
                    .essence()
                    .get("aer") == 88,
            "a pending player must not prevent other sessions from saving at stop");
    }

    private static Player player(GameProfile profile) throws Exception {
        Player player = ReflectTestHelper.allocate(Player.class);
        player.profile = profile;
        player.inventory = new InventoryPlayer(player);
        return player;
    }

    private static void rejects(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("expected rejection");
    }

}

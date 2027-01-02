// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.distill;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceStore;
import com.miaokatze.gtit.common.items.pocket.PocketIntakeOps;
import com.miaokatze.gtit.common.items.pocket.PocketMageModes;
import com.miaokatze.gtit.common.items.pocket.PocketSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalGate;
import com.miaokatze.gtit.common.items.pocket.mage.CrystalSink;
import com.miaokatze.gtit.common.items.pocket.mage.PocketCrystalDriver;
import com.miaokatze.gtit.crossmod.taum.TaumDistillRules;

public final class PocketDistillDriver {

    public enum Status {

        IDLE,

        NO_ASPECT,

        RUNNING,

        STORE_FULL,

        OVER_CAP
    }

    public static final String TOOLTIP_DISTILL_FAST_KEY = "gtit.pocket.tooltip.distill_fast";
    private static final Map<UUID, Clock> CLOCKS = new LinkedHashMap<>();

    private PocketDistillDriver() {}

    private static final class Clock {

        PocketSession owner;
        long revision = -1;
        long essenceVersion;
        Status status = Status.IDLE;
        Batch batch;
        int ticksLeft;
        int interval;
        boolean crystal;

        void update(PocketSession session) {
            long next = session.distillRevision();
            long stock = session.essence()
                .contentVersion();
            if (session == owner && next >= 0 && revision == next && stock == essenceVersion) return;
            if (session != owner) ticksLeft = 0;
            owner = session;
            revision = next;
            essenceVersion = stock;
            crystal = crystallizeRedirectOn(session);
            interval = distillIntervalOf(session);
            batch = planDistillBatch(slotsOf(session), EssenceGate.TAUM, crystal ? null : session.essence());
            if (batch.accepted) status = Status.RUNNING;
            else if (batch.needsRoom) status = Status.STORE_FULL;
            else if (batch.overCap) status = Status.OVER_CAP;
            else status = hasInputs(session) ? Status.NO_ASPECT : Status.IDLE;
            if (!batch.advanceable) ticksLeft = 0;
        }
    }

    public static void onItemTick(ItemStack stack, World world, EntityPlayer player, int slot, boolean isHeld) {
        if (player == null || player.getGameProfile() == null || world == null || world.isRemote) return;
        UUID id = player.getGameProfile()
            .getId();
        PocketSession session = PocketSessions.peek(id);
        if (session == null) {
            forget(id);
            return;
        }
        if (session.carrierStack() != stack) return;
        Clock clock = CLOCKS.computeIfAbsent(id, ignored -> new Clock());
        clock.update(session);
        if (clock.status != Status.RUNNING) return;
        if (clock.ticksLeft <= 0) clock.ticksLeft = clock.interval;
        else if (--clock.ticksLeft == 0) runBatch(session, clock, player);
    }

    private static void runBatch(PocketSession session, Clock clock, EntityPlayer player) {
        Batch batch = clock.batch;
        // Invalidate before committing. A failed mint or a rejected batch must leave all inputs available.
        clock.revision = -1;
        clock.ticksLeft = clock.interval;
        List<ItemStack> products = new ArrayList<>();
        Map<String, Integer> rejected = settleBatch(
            batch.candidates,
            session.essence(),
            clock.crystal,
            CrystalGate.TAUM,
            crystals -> {
                products.add(crystals);
                return crystals.stackSize;
            });
        if (!rejected.isEmpty()) return;
        for (int index : batch.sourceSlots) session.consumeOneDistillInput(index);
        if (!products.isEmpty()) {
            CrystalSink pocket = CrystalSink.ofSession(session);
            CrystalSink fallback = CrystalSink.ofPlayerDropping(player);
            for (ItemStack stack : products) {
                int wanted = stack.stackSize;
                int remaining = wanted - pocket.deliver(stack);
                if (remaining <= 0) continue;
                stack.stackSize = remaining;
                fallback.deliver(stack);
            }
        }
        session.markDirty();
        session.persistIdle();
    }

    private static boolean crystallizeRedirectOn(PocketSession session) {
        final ItemStack carrier = session == null ? null : session.carrierStack();
        if (!PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.MAGE)) {
            return false;
        }
        return PocketMageModes.crystalOn(carrier == null ? null : carrier.getTagCompound());
    }

    public static Map<String, Integer> settleBatch(Map<String, Integer> candidates, PocketEssenceStore ess,
        boolean crystalMode, CrystalGate gate, CrystalSink sink) {
        if (candidates == null || candidates.isEmpty()) return new LinkedHashMap<>();
        if (crystalMode) {
            if (gate == null || sink == null) return new LinkedHashMap<>(candidates);
            return PocketCrystalDriver.deliverAsCrystals(candidates, gate, sink);
        }
        if (ess == null || ess.putAll(candidates) == 0) return new LinkedHashMap<>(candidates);
        return new LinkedHashMap<>();
    }

    private static int distillIntervalOf(PocketSession session) {
        final ItemStack carrier = session == null ? null : session.carrierStack();
        final boolean fast = PocketUpgradeSwitches.isActive(carrier, PocketUpgradeType.MAGE);
        return TaumDistillRules.distillIntervalTicks(fast);
    }

    public static Batch planDistillBatch(PocketSession session, EssenceGate gate) {
        return planDistillBatch(
            session == null ? null : slotsOf(session),
            gate,

            session == null ? null : (crystallizeRedirectOn(session) ? null : session.essence()));
    }

    public static Batch planDistillBatch(ItemStack[] slots, EssenceGate gate, PocketEssenceStore store) {
        int length = slots == null || gate == null ? 0 : slots.length;
        Map<String, Integer> reserved = new LinkedHashMap<>();
        Map<Integer, Map<String, Integer>> yields = new LinkedHashMap<>();
        int[] chosen = new int[length];
        int used = 0;
        int discarded = 0;
        long discardedPoints = 0;
        boolean full = false;
        boolean tooLarge = false;
        long total = 0;
        for (int index = 0; index < length; index++) {
            ItemStack stack = slots[index];
            if (stack == null || stack.stackSize <= 0) continue;
            if (PocketIntakeOps.classifyIncoming(stack, gate) != PocketIntakeOps.IncomingAction.DISTILL) continue;
            // TC bonuses can depend on NBT (e.g. enchantments), even for identical item and damage.
            int sample = index;
            for (int previous : yields.keySet()) {
                if (ItemStack.areItemStacksEqual(slots[previous], stack)) {
                    sample = previous;
                    break;
                }
            }
            Map<String, Integer> unit = yields
                .computeIfAbsent(sample, key -> PocketIntakeOps.toMap(gate.aspectsOf(stack)));
            if (unit.isEmpty()) continue;
            long points = 0;
            for (int amount : unit.values()) points += amount;
            boolean exceeds = total + points > Integer.MAX_VALUE || store != null && store.exceedsCellCap(unit);
            if (exceeds || store != null && !store.canAcceptAll(unit, reserved)) {
                tooLarge |= exceeds;
                full |= !exceeds;
                discarded++;
                discardedPoints += points;
                continue;
            }
            chosen[used++] = index;
            total += points;
            unit.forEach((tag, amount) -> reserved.merge(tag, amount, Integer::sum));
        }
        return new Batch(
            reserved,
            Arrays.copyOf(chosen, used),
            used,
            used + discarded > 0,
            used > 0,
            used == 0 && full,
            tooLarge,
            (int) total,
            discarded,
            (int) Math.min(Integer.MAX_VALUE, discardedPoints));
    }

    private static ItemStack[] slotsOf(PocketSession session) {
        final int slots = session.distillInputSlots();
        final ItemStack[] snapshot = new ItemStack[slots];
        for (int index = 0; index < slots; index++) {
            snapshot[index] = session.distillInputStack(index);
        }
        return snapshot;
    }

    public static double progressOf(UUID player) {
        Clock clock = CLOCKS.get(player);
        if (clock == null) return 0;
        if (clock.status == Status.STORE_FULL) return 1;
        if (clock.status != Status.RUNNING) return 0;
        return Math.max(0d, 1d - (double) clock.ticksLeft / clock.interval);
    }

    public static Status statusOf(UUID player) {
        Clock clock = CLOCKS.get(player);
        return clock == null ? Status.IDLE : clock.status;
    }

    public static int discardedGroupsOf(UUID player) {
        Clock clock = CLOCKS.get(player);
        return clock == null ? 0 : clock.batch.discardedGroups;
    }

    public static int discardedPointsOf(UUID player) {
        Clock clock = CLOCKS.get(player);
        return clock == null ? 0 : clock.batch.discardedPoints;
    }

    public static int secondsToNextBatch(UUID player) {
        Clock clock = CLOCKS.get(player);
        return clock == null || clock.status != Status.RUNNING ? 0
            : PocketConstants.ticksToSecondsCeil(clock.ticksLeft);
    }

    public static boolean hasInputs(PocketSession session) {
        if (session == null) return false;
        for (int i = 0; i < session.distillInputSlots(); i++) {
            ItemStack stack = session.distillInputStack(i);
            if (stack != null && stack.stackSize > 0) return true;
        }
        return false;
    }

    public static void forget(UUID player) {
        if (player != null) {
            CLOCKS.remove(player);
        }
    }

    public static int trackedPlayers() {
        return CLOCKS.size();
    }

    public static void reset() {
        CLOCKS.clear();
    }

    public static final class Batch {

        public final Map<String, Integer> candidates;

        public final int[] sourceSlots;

        public final int sourceCount;

        public final boolean advanceable;

        public final boolean accepted;

        public final boolean needsRoom;

        public final boolean overCap;

        public final int points;

        public final int discardedGroups;

        public final int discardedPoints;

        Batch(Map<String, Integer> candidates, int[] sourceSlots, int sourceCount, boolean advanceable,
            boolean accepted, boolean needsRoom, boolean overCap, int points, int discardedGroups,
            int discardedPoints) {
            this.candidates = candidates;
            this.sourceSlots = sourceSlots;
            this.sourceCount = sourceCount;
            this.advanceable = advanceable;
            this.accepted = accepted;
            this.needsRoom = needsRoom;
            this.overCap = overCap;
            this.points = points;
            this.discardedGroups = discardedGroups;
            this.discardedPoints = discardedPoints;
        }
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.channel;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.common.items.pocket.PocketAeChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketCellBindings;
import com.miaokatze.gtit.common.items.pocket.PocketCellProbe;
import com.miaokatze.gtit.common.items.pocket.PocketChannelManager;
import com.miaokatze.gtit.common.items.pocket.PocketChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketChannelState;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.common.items.pocket.distill.PocketDistillDriver;

public final class PocketChannelDriver {

    private static final Logger LOG = LogManager.getLogger("gtit");

    private PocketChannelDriver() {}

    public static void onItemTick(ItemStack stack, World world, EntityPlayer player, int slot, boolean isHeld) {
        if (stack == null || (world != null && world.isRemote) || player == null || player.getGameProfile() == null) {
            return;
        }
        final UUID uuid = player.getGameProfile()
            .getId();
        final PocketChannelState state = PocketChannelManager.INSTANCE.peek(uuid);
        if (state == null || state.idle()) {
            if (PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)) {
                PocketSession pending = PocketSessions.peek(uuid);
                if (pending == null) {
                    pending = PocketChannelSessions.restoreIfBound(player, stack);
                }
                if (pending != null && pending.carrierStack() == stack
                    && PocketChannelManager.INSTANCE
                        .ensurePersistentShortChannel(uuid, stack, pending.bindings(), pending.filters())) {
                    return;
                }
            }
            retireIdleSession(uuid, stack);
            return;
        }
        final PocketCellBindings bindings = state.sessionBindings();
        if (bindings == null) {
            PocketChannelManager.INSTANCE.stopChannel(uuid);
            return;
        }
        final PocketSession session = PocketSessions.peek(uuid);
        if (session == null || session.carrierStack() != stack) {
            return;
        }
        if (state.sessionBindings() != session.bindings()) {
            LOG.warn(
                "[gtit] 口袋通道：玩家 {} 的通道跑在另一枚口袋的绑定表上（当前会话承载={}）⇒ 就地停道，不跨口袋搬运",
                uuid,
                Integer.toHexString(System.identityHashCode(stack)));
            PocketChannelManager.INSTANCE.stopChannel(uuid);
            retireIdleSession(uuid, stack);
            return;
        }
        state.retargetCarrier(stack);
        if (!PocketChannelManager.advance(state)) return;
        final PocketChannelOps ops = new PocketAeChannelOps(player, stack, PocketCellProbe.INSTANCE, session);
        final boolean ranBatch = PocketChannelManager.INSTANCE
            .runDue(uuid, state, bindings, ops, PocketChannelManager.pairsPerBatchFromConfig());
        if (ranBatch) {
            if (state.mode() == PocketChannelState.Mode.SHORT
                && PocketUpgradeSwitches.isActive(stack, PocketUpgradeType.CHANNEL_PERSIST)) {
                state.activate(
                    PocketChannelState.Mode.SHORT,
                    0L,
                    0L,
                    PocketConstants
                        .channelFreqSecondsTicks(PocketConstants.readChannelFreqSeconds(stack.getTagCompound())));
            }

            ItemNekoDimensionPocket
                .startWorkTicks(stack, state.remainingBatches() * state.periodTicks() + state.ticksUntilDue());
            if (refreshLocationSnapshot(bindings)) {
                session.markDirty();
            }
            session.persistIdle();
        }
    }

    private static boolean refreshLocationSnapshot(PocketCellBindings bindings) {
        if (bindings == null) {
            return false;
        }
        boolean changed = false;
        for (String id : bindings.cells()) {
            final PocketCellProbe.Located at = PocketCellProbe.INSTANCE.locationOf(id);
            if (at == null) {
                continue;
            }
            changed |= bindings.recordLocation(id, at.dim, at.x, at.y, at.z, at.slot);
        }
        return changed;
    }

    private static void retireIdleSession(UUID uuid, ItemStack stack) {
        final PocketSession session = PocketSessions.peek(uuid);
        if (session == null || session.carrierStack() != stack
            || session.isOpen()
            || PocketDistillDriver.hasInputs(session)) {
            return;
        }
        PocketDistillDriver.forget(uuid);
        PocketSessions.retire(uuid, session);
    }
}

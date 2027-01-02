// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.mage;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketElementStore;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketSession;
import com.miaokatze.gtit.common.items.pocket.PocketSessions;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeSwitches;
import com.miaokatze.gtit.common.items.pocket.PocketUpgradeType;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;

/** One server-side decision about ownership and one inventory for all work due on this tick. */
public final class PocketMageDriver {

    private PocketMageDriver() {}

    public static void onItemTick(ItemStack stack, World world, EntityPlayer player) {
        if (world == null || world.isRemote || player == null || stack == null) return;
        NBTTagCompound root = stack.getTagCompound();
        if (!PocketUpgradeSwitches.isActive(root, PocketUpgradeType.MAGE) || !PocketInventory.supportsFormat(root))
            return;

        UUID owner = player.getGameProfile() == null ? null
            : player.getGameProfile()
                .getId();
        if (!PocketSessions.mayTickCarrier(owner, stack)) return;
        PocketSession session = PocketSessions.peek(owner);
        boolean live = session != null && session.carrierStack() == stack;
        if (!live && !PocketSessions.mayWriteIndependently(owner, stack)) return;

        // Wands draw last tick's reserves. Coins and essentia then replenish them in that order.
        try {
            PocketElementStore.validateRoot(root);
        } catch (IllegalStateException malformed) {
            return;
        }
        PocketElementStore elements = PocketElementStore.attach(root);
        if (PocketWandChargeDriver.due(elements)) {
            PocketWandChargeDriver
                .chargeAndArm(elements, PocketWandChargeDriver.candidatesOf(player), WandVisGate.TAUM);
        }
        int modes = elements.modeMask();
        boolean coins = (modes & PocketConstants.MAGE_MODE_COIN) != 0
            && elements.tickDue(PocketConstants.ELEMENT_TICK_COIN);
        boolean transmute = (modes & PocketConstants.MAGE_MODE_TRANSMUTE) != 0
            && elements.tickDue(PocketConstants.ELEMENT_TICK_TRANSMUTE);
        if (!live) {
            coins = coins && hasCoins(root, player);
            transmute = transmute && PocketInventory.hasPrimalStock(root);
        }
        if (!coins && !transmute) return;

        PocketInventory detached = live ? null : PocketInventory.tryReadFrom(root);
        if (!live && detached == null) return;
        int changed = 0;
        if (coins) {
            CoinHolder pocket = live ? CoinHolder.ofSession(session) : CoinHolder.ofStorage(detached);
            changed += PocketCoinChargeDriver
                .chargeAndArm(elements, new CoinHolder[] { pocket, CoinHolder.ofPlayer(player) }, CoinGate.NEKO);
        }
        if (transmute) {
            changed += PocketEssenceTransmuteDriver
                .transmuteAndArm(elements, live ? session.essence() : detached.essence());
        }
        if (changed == 0) return;
        if (live) session.markDirty();
        else detached.persistTo(stack);
    }

    private static boolean hasCoins(NBTTagCompound root, EntityPlayer player) {
        for (ItemStack candidate : player.inventory.mainInventory) {
            if (candidate != null && CoinGate.NEKO.valueOf(candidate) > 0) return true;
        }
        return PocketInventory
            .containsStoredItem(root, NekoCurrencyRegistrar.nekoCoinItem, NekoCurrencyRegistrar.shimmeringNekoCoinItem);
    }
}

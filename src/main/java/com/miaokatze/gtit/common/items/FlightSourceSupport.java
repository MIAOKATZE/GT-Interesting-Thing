// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items;

import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.effect.PlayerEffectManager;
import com.miaokatze.gtit.common.effect.PlayerEffectSource;
import com.miaokatze.gtit.util.PlayerLookup;

import baubles.api.BaublesApi;

/** Availability only: a depleted or removed GTIT source must not revoke another equipped source's flight. */
public final class FlightSourceSupport {

    private FlightSourceSupport() {}

    static boolean hasAvailableFlight(EntityPlayer player) {
        return PlayerEffectManager.grantsFlight(player) || hasAvailableFlight(player, null);
    }

    public static boolean hasCore(IInventory inventory) {
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack != null && stack.stackSize > 0
                && (stack.getItem() instanceof FloatCore || stack.getItem() instanceof ElectricFloatCore)) return true;
        }
        return false;
    }

    private static boolean hasAvailableFlight(EntityPlayer player, ItemStack departing) {
        return hasAvailableFlight(
            BaublesApi.getBaubles(player),
            player.getFoodStats()
                .getFoodLevel() >= 6,
            ElectricFloatCore::hasFlightPower,
            departing);
    }

    // Baubles can keep the dead entity as slot owner for 200 ticks. Worn ticks already have the live player.
    private static EntityPlayer wearer(EntityPlayer player) {
        if (player instanceof EntityPlayerMP mp
            && (mp.isDead || (mp.playerNetServerHandler != null && mp.playerNetServerHandler.playerEntity != mp))) {
            return PlayerLookup.getOnlinePlayerByUuid(mp.getUniqueID());
        }
        return player;
    }

    static void onEquipped(EntityPlayer player) {
        if (player.worldObj.isRemote) return;
        player = wearer(player);
        if (player == null || player.capabilities.allowFlying) return;
        player.capabilities.allowFlying = true;
        player.sendPlayerAbilities();
    }

    /** Both pre-clear and post-clear callbacks exclude only the departing stack. */
    public static void onUnequipped(EntityPlayer player, ItemStack departing) {
        if (player.worldObj.isRemote) return;
        player = wearer(player);
        if (player == null || player.capabilities.isCreativeMode) return;
        if ((player.capabilities.allowFlying || player.capabilities.isFlying)
            && !hasAvailableFlight(player, departing)) {
            player.capabilities.allowFlying = false;
            player.capabilities.isFlying = false;
            player.sendPlayerAbilities();
        }
    }

    /** The power predicate is a read-only canUse probe, never an energy or hunger debit. */
    static boolean hasAvailableFlight(IInventory baubles, boolean hasFood, Predicate<ItemStack> hasPower) {
        return hasAvailableFlight(baubles, hasFood, hasPower, null);
    }

    static boolean hasAvailableFlight(IInventory baubles, boolean hasFood, Predicate<ItemStack> hasPower,
        ItemStack departing) {
        if (baubles == null) return false;
        for (int i = 0; i < baubles.getSizeInventory(); i++) {
            ItemStack stack = baubles.getStackInSlot(i);
            // Reference identity, never item/NBT equality: another identical worn stack still grants flight.
            if (stack == null || stack == departing || stack.stackSize <= 0) continue;
            if (stack.getItem() instanceof PlayerEffectSource source && source.effects(stack).flight) return true;
            if (stack.getItem() instanceof FloatCore && hasFood) return true;
            if (stack.getItem() instanceof ElectricFloatCore && (hasFood || hasPower.test(stack))) return true;
        }
        return false;
    }
}

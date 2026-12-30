// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.util.ServerTaskScheduler;

/** A serving is a reference to one real inventory slot. The client never sends a stack or a nutrition value. */
final class LatteMeal {

    private static final String KEY = "latte.meal";
    private final int slot;
    private final LatteHandOffer expected;

    private LatteMeal(int slot, LatteHandOffer expected) {
        this.slot = slot;
        this.expected = expected;
    }

    static LatteMeal takeFrom(EntityPlayer player, int slot) {
        if (slot < 0 || slot >= LattePack.playerSlots(player.inventory)) return null;
        ItemStack stack = player.inventory.mainInventory[slot];
        if (!LatteHandOffer.isFood(stack)) return null;
        return new LatteMeal(slot, LatteHandOffer.snapshot(player.openContainer.windowId, stack));
    }

    int find(EntityPlayer player) {
        if (expected.windowId() != player.openContainer.windowId || slot >= LattePack.playerSlots(player.inventory))
            return -1;
        ItemStack stack = player.inventory.mainInventory[slot];
        return expected.matches(stack) && LatteHandOffer.isFood(stack) ? slot : -1;
    }

    /** Built only on shelf open or a real slot update. Keep identical servings together, hand first. */
    static List<Dish> choices(EntityPlayer player, boolean snacks) {
        List<Dish> choices = new ArrayList<>();
        int selected = player.inventory.currentItem;
        int slots = LattePack.playerSlots(player.inventory);
        for (int i = selected >= 0 && selected < slots ? -1 : 0; i < slots; i++) {
            if (i == selected) continue;
            int index = i == -1 ? selected : i;
            ItemStack item = player.inventory.mainInventory[index];
            if (item == null || (LatteCafe.nutrition(item) > 0) != snacks) continue;
            LatteMeal serving = takeFrom(player, index);
            if (serving == null) continue;
            Dish dish = findDish(choices, item);
            if (dish == null) choices.add(new Dish(item, serving));
            else dish.count += item.stackSize;
        }
        return choices;
    }

    private static Dish findDish(List<Dish> list, ItemStack stack) {
        for (Dish dish : list) {
            if (dish.icon.isItemEqual(stack)
                && (LatteCafe.nutrition(stack) > 0 || ItemStack.areItemStackTagsEqual(dish.icon, stack))) return dish;
        }
        return null;
    }

    static final class Dish {

        final LatteMeal serving;
        final ItemStack icon;
        final int points;
        int count;

        Dish(ItemStack stack, LatteMeal serving) {
            icon = stack.copy();
            icon.stackSize = 1;
            count = stack.stackSize;
            points = LatteHunger.servingPoints(stack);
            this.serving = serving;
        }
    }

    void choose(PanelSyncManager sync) {
        if (sync.isClient()) sync.callSyncedAction(KEY, this::write);
    }

    void write(PacketBuffer packet) {
        packet.writeByte(slot);
        expected.write(packet);
    }

    static LatteMeal read(PacketBuffer packet) {
        if (!packet.isReadable()) return null;
        int slot = packet.readUnsignedByte();
        LatteHandOffer expected = LatteHandOffer.read(packet);
        return slot < LattePack.PLAYER_SLOTS && expected != null ? new LatteMeal(slot, expected) : null;
    }

    static void bind(EntityPlayer viewer, PanelSyncManager sync) {
        sync.registerSyncedAction(KEY, false, true, packet -> {
            LatteMeal meal = read(packet);
            if (meal != null) schedule(viewer, sync, s -> s.request(Action.FEED, meal));
        });
        LatteCoffee.bind(viewer, sync);
    }

    // The MUI2 callback may run on Netty. Do not retain the packet or inspect a live slot here.
    static void schedule(EntityPlayer viewer, PanelSyncManager sync, Consumer<LatteSession> choice) {
        if (viewer instanceof EntityPlayerMP owner)
            ServerTaskScheduler.trySchedulePlayerRequest(owner, () -> serve(owner, sync, choice));
    }

    void serve(EntityPlayerMP owner, PanelSyncManager sync) {
        serve(owner, sync, s -> s.request(Action.FEED, this));
    }

    /** Recheck the exact window after scheduling, even if the same owner has already opened another handbook. */
    private static void serve(EntityPlayerMP owner, PanelSyncManager sync, Consumer<LatteSession> choice) {
        ModularSyncManager manager = sync.getModularSyncManager();
        if (manager.isClient() || !manager.isOpen()
            || manager.getMainPSM() != sync
            || !(owner.openContainer instanceof LatteContainer book)
            || manager.getContainer() != book
            || book.getPlayer() != owner
            || !book.canInteractWith(owner)
            || owner.inventory.getItemStack() != null) return;
        LatteSession session = LatteService.active(owner);
        if (session != null && session.canManage()) choice.accept(session);
    }
}

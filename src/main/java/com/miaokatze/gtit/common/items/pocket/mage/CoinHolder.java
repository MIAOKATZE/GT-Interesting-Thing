// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket.mage;

import java.util.function.BiConsumer;
import java.util.function.IntFunction;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.items.pocket.PocketInventory;
import com.miaokatze.gtit.common.items.pocket.PocketSession;

public interface CoinHolder {

    int slots();

    ItemStack stackAt(int slot);

    int consumeOne(int slot);

    static CoinHolder ofSession(PocketSession session) {
        return session == null ? null
            : inventory(session.storageSlots(), session::storageStackAt, session::setStorageStackAt);
    }

    static CoinHolder ofStorage(PocketInventory inventory) {
        if (inventory == null) return null;
        var storage = inventory.storage();
        return inventory(storage.getSlots(), storage::getStackInSlot, storage::setStackInSlot);
    }

    static CoinHolder inventory(int slots, IntFunction<ItemStack> read, BiConsumer<Integer, ItemStack> write) {
        return new CoinHolder() {

            @Override
            public int slots() {
                return slots;
            }

            @Override
            public ItemStack stackAt(int slot) {
                return slot < 0 || slot >= slots ? null : read.apply(slot);
            }

            @Override
            public int consumeOne(int slot) {
                ItemStack current = stackAt(slot);
                if (current == null || current.stackSize <= 0) return 0;
                ItemStack rest = current.stackSize == 1 ? null : current.copy();
                if (rest != null) rest.stackSize--;
                write.accept(slot, rest);
                return 1;
            }
        };
    }

    static CoinHolder ofPlayer(EntityPlayer player) {
        return new CoinHolder() {

            @Override
            public int slots() {
                final ItemStack[] main = player == null ? null : player.inventory.mainInventory;
                return main == null ? 0 : main.length;
            }

            @Override
            public ItemStack stackAt(int slot) {
                final ItemStack[] main = player == null ? null : player.inventory.mainInventory;
                return main == null || slot < 0 || slot >= main.length ? null : main[slot];
            }

            @Override
            public int consumeOne(int slot) {
                final ItemStack[] main = player == null ? null : player.inventory.mainInventory;
                if (main == null || slot < 0 || slot >= main.length) {
                    return 0;
                }
                final ItemStack current = main[slot];
                if (current == null || current.stackSize <= 0) {
                    return 0;
                }
                return player.inventory.decrStackSize(slot, 1) == null ? 0 : 1;
            }
        };
    }
}

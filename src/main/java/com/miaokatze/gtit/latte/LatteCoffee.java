// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.Arrays;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteCharm.Kind;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;

/** Serves GT's existing drinks. A recipe preview and a server commit use the same inventory plan. */
enum LatteCoffee {

    BLACK(ItemList.ThermosCan_Coffee, false, false),
    SWEET(ItemList.ThermosCan_Sweet_Coffee, true, false),
    LATTE(ItemList.ThermosCan_Latte, false, true),
    SWEET_LATTE(ItemList.ThermosCan_Sweet_Latte, true, true);

    enum Result {
        READY,
        BREWER,
        FROTHER,
        CAN,
        WATER,
        COFFEE,
        GRINDER,
        MILK,
        SUGAR,
        SPACE
    }

    private static final String KEY = "latte.coffee";
    private static final LatteCoffee[] MENU = values();
    final boolean sweet;
    final boolean milk;
    private final ItemList drink;

    LatteCoffee(ItemList drink, boolean sweet, boolean milk) {
        this.drink = drink;
        this.sweet = sweet;
        this.milk = milk;
    }

    ItemStack icon() {
        return drink.get(1);
    }

    void choose(PanelSyncManager sync) {
        if (sync.isClient()) sync.callSyncedAction(KEY, packet -> packet.writeByte(ordinal()));
    }

    static LatteCoffee read(PacketBuffer packet) {
        if (packet.readableBytes() != 1) return null;
        int id = packet.readUnsignedByte();
        return id < MENU.length ? MENU[id] : null;
    }

    static void bind(EntityPlayer viewer, PanelSyncManager sync) {
        sync.registerSyncedAction(KEY, false, true, packet -> {
            LatteCoffee choice = read(packet);
            if (choice != null) LatteMeal.schedule(viewer, sync, s -> s.order(choice));
        });
    }

    private static ItemStack[] ingredients(EntityPlayer owner) {
        return Arrays.copyOf(owner.inventory.mainInventory, LattePack.playerSlots(owner.inventory));
    }

    Result preview(EntityPlayer owner, LattePack pack) {
        return prepare(ingredients(owner), pack);
    }

    private static int dust(ItemStack[] slots) {
        return find(slots, GTOreDictUnificator.get(OrePrefixes.dust, Materials.Coffee, 1));
    }

    private static int beans(ItemStack[] slots) {
        return find(slots, new ItemStack(LatteCafe.item(LatteCafe.Kind.ROAST)));
    }

    static boolean usesBeans(EntityPlayer owner) {
        ItemStack[] slots = ingredients(owner);
        return dust(slots) < 0 && beans(slots) >= 0;
    }

    boolean brew(LatteSession s) {
        if (!s.canManage() || s.owner.inventory.getItemStack() != null) return false;
        ItemStack[] source = s.owner.inventory.mainInventory;
        ItemStack[] next = ingredients(s.owner);
        if (prepare(next, s.bond.pack) != Result.READY) return false;
        System.arraycopy(next, 0, source, 0, next.length);
        s.owner.inventory.markDirty();
        s.owner.openContainer.detectAndSendChanges();
        s.act(LattePose.SERVE, 40, Cue.COFFEE);
        s.remember(LatteGrowth.COFFEE);
        return true;
    }

    /** Copy-on-write slots. The empty flask and water bottle may be stacked in a modpack. */
    private Result prepare(ItemStack[] slots, LattePack pack) {
        if (!pack.hasCharm(Kind.BREWER, -1)) return Result.BREWER;
        if (milk && !pack.hasCharm(Kind.FROTHER, -1)) return Result.FROTHER;
        int can = find(slots, ItemList.ThermosCan_Empty.get(1));
        if (can < 0) return Result.CAN;
        int water = find(slots, new ItemStack(Items.potionitem, 1, 0));
        if (water < 0) return Result.WATER;
        int coffee = dust(slots);
        if (coffee < 0) {
            coffee = beans(slots);
            if (coffee < 0) return Result.COFFEE;
            if (!pack.hasCharm(Kind.GRINDER, -1)) return Result.GRINDER;
        }
        take(slots, coffee);
        if (milk) {
            int cream = find(slots, new ItemStack(LatteCafe.item(LatteCafe.Kind.CREAM)));
            if (cream < 0) return Result.MILK;
            take(slots, cream);
        }
        if (sweet) {
            int sugar = find(slots, new ItemStack(Items.sugar));
            if (sugar < 0) return Result.SUGAR;
            take(slots, sugar);
        }
        take(slots, can);
        take(slots, water);
        return place(slots, can, icon()) && place(slots, water, new ItemStack(Items.glass_bottle)) ? Result.READY
            : Result.SPACE;
    }

    private static boolean same(ItemStack a, ItemStack b) {
        return a != null && b != null && a.stackSize > 0 && a.isItemEqual(b) && ItemStack.areItemStackTagsEqual(a, b);
    }

    private static int find(ItemStack[] slots, ItemStack ingredient) {
        // Prefer a single serving so a full pack can still exchange the flask and bottle in place.
        int fallback = -1;
        for (int i = 0; i < slots.length; i++) {
            if (!same(slots[i], ingredient)) continue;
            if (slots[i].stackSize == 1) return i;
            if (fallback < 0) fallback = i;
        }
        return fallback;
    }

    private static void take(ItemStack[] slots, int index) {
        ItemStack old = slots[index];
        slots[index] = old.stackSize == 1 ? null : old.copy();
        if (slots[index] != null) slots[index].stackSize--;
    }

    private static boolean place(ItemStack[] slots, int preferred, ItemStack out) {
        if (out == null || out.getItem() == null || out.stackSize != 1) return false;
        if (slots[preferred] == null) {
            slots[preferred] = out;
            return true;
        }
        int free = -1;
        for (int i = 0; i < slots.length; i++) {
            if (same(slots[i], out) && slots[i].stackSize < Math.min(64, out.getMaxStackSize())) {
                slots[i] = slots[i].copy();
                slots[i].stackSize++;
                return true;
            }
            if (slots[i] == null && free < 0) free = i;
        }
        if (free < 0) return false;
        slots[free] = out;
        return true;
    }
}

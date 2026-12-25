// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.Arrays;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.latte.LatteCoffee.Result;
import com.miaokatze.gtit.testlab.ProbeContext;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
import io.netty.buffer.Unpooled;

/** Untagged ingredients live only in a disconnected owner's temporary inventory. */
final class LatteCoffeeProbe {

    private LatteCoffeeProbe() {}

    static void clearTable(LatteSession s) {
        if (s.body.pose() == LattePose.EAT || s.body.pose() == LattePose.SERVE)
            s.act(LattePose.IDLE, 0, LatteChannel.Cue.SYNC);
    }

    /** The caller leaves at least four real ticks between requests to avoid testing the click limiter. */
    static void busy(ProbeContext c, LatteSession s, boolean serving) {
        InventoryPlayer inventory = s.owner.inventory;
        ItemStack[] slots = inventory.mainInventory;
        ItemStack[] saved = slots.clone();
        int slot = LattePack.charmSlot(0);
        ItemStack charm = s.bond.pack.getStackInSlot(slot);
        long meal = s.bond.meal;
        try {
            Arrays.fill(slots, null);
            slots[9] = ItemList.ThermosCan_Empty.get(1);
            slots[10] = new ItemStack(Items.potionitem);
            slots[11] = powder(1);
            slots[12] = c.mark(new ItemStack(Items.cooked_beef));
            s.bond.pack.set(slot, c.mark(GTITItemList.LatteBrewer.get(1)));
            s.bond.meal = 0;
            ItemStack[] before = copy(slots);
            LatteMeal steak = LatteMeal.takeFrom(s.owner, 12);
            boolean ready = s.canManage() && inventory.getItemStack() == null
                && steak != null
                && steak.find(s.owner) == 12
                && LatteCoffee.BLACK.preview(s.owner, s.bond.pack) == Result.READY;
            if (serving) {
                s.act(LattePose.SERVE, 40, LatteChannel.Cue.COFFEE);
                s.request(LatteChannel.Action.FEED, steak);
            } else {
                s.body.serving(slots[12]);
                s.act(LattePose.EAT, 40, LatteChannel.Cue.FEED);
                s.order(LatteCoffee.BLACK);
            }
            c.check(
                serving ? "meal-during-coffee" : "coffee-during-meal",
                ready && same(slots, before)
                    && s.bond.meal == 0
                    && s.body.pose() == (serving ? LattePose.SERVE : LattePose.EAT),
                "An opposite request cannot spend supplies or replace a running table animation");
        } finally {
            clearTable(s);
            s.bond.meal = meal;
            s.bond.pack.set(slot, charm);
            System.arraycopy(saved, 0, slots, 0, saved.length);
            inventory.markDirty();
            s.owner.openContainer.detectAndSendChanges();
        }
    }

    static void run(ProbeContext c, LatteSession s) {
        checkMenu(c);
        InventoryPlayer inventory = s.owner.inventory;
        ItemStack[] slots = inventory.mainInventory;
        ItemStack[] saved = slots.clone();
        ItemStack cursor = inventory.getItemStack();
        int selected = inventory.currentItem;
        LattePack pack = s.bond.pack;
        ItemStack[] charms = new ItemStack[LattePack.CHARM_COUNT];
        for (int i = 0; i < charms.length; i++) charms[i] = pack.getStackInSlot(LattePack.charmSlot(i));
        try {
            Arrays.fill(slots, null);
            inventory.setItemStack(null);
            for (int i = 0; i < charms.length; i++) pack.set(LattePack.charmSlot(i), null);
            LatteCoffee black = LatteCoffee.BLACK;
            rejected(c, s, black, Result.BREWER, "brewer");
            pack.set(LattePack.charmSlot(0), c.mark(GTITItemList.LatteBrewer.get(1)));
            rejected(c, s, LatteCoffee.LATTE, Result.FROTHER, "frother");
            pack.set(LattePack.charmSlot(1), c.mark(GTITItemList.LatteFrother.get(1)));
            rejected(c, s, black, Result.CAN, "thermos");
            slots[9] = ItemList.ThermosCan_Empty.get(1);
            rejected(c, s, black, Result.WATER, "water");
            slots[10] = new ItemStack(Items.potionitem);
            if (slots.length == 37) {
                slots[36] = powder(1);
                rejected(c, s, black, Result.COFFEE, "offhand-ingredient");
                slots[36] = null;
            }
            slots[11] = powder(1).setStackDisplayName("Keep");
            rejected(c, s, black, Result.COFFEE, "named");
            slots[11] = c.mark(powder(1));
            rejected(c, s, black, Result.COFFEE, "tagged");
            slots[11] = GTITItemList.LatteRoast.get(1);
            rejected(c, s, black, Result.GRINDER, "grinder");
            pack.set(LattePack.charmSlot(2), c.mark(GTITItemList.LatteGrinder.get(1)));
            rejected(c, s, LatteCoffee.LATTE, Result.MILK, "cream");
            slots[12] = GTITItemList.LatteCream.get(1);
            rejected(c, s, LatteCoffee.SWEET_LATTE, Result.SUGAR, "sugar");
            ItemStack held = c.mark(new ItemStack(Items.stick));
            inventory.setItemStack(held);
            rejected(c, s, black, Result.READY, "cursor");
            c.check("coffee-held", inventory.getItemStack() == held, "The cursor stays untouched");
            inventory.setItemStack(null);

            // Even stacked empties from a pack with a raised stack limit must leave room for both outputs.
            for (int i = 0; i < slots.length; i++) slots[i] = new ItemStack(Items.coal, 64);
            slots[9] = ItemList.ThermosCan_Empty.get(2);
            slots[10] = new ItemStack(Items.potionitem);
            slots[11] = powder(2);
            rejected(c, s, black, Result.SPACE, "space");
            if (slots.length == 37) {
                ItemStack extra = slots[36];
                slots[36] = null;
                rejected(c, s, black, Result.SPACE, "offhand-space");
                slots[36] = extra;
            }
            slots[12] = GTITItemList.LatteCream.get(2);
            slots[13] = new ItemStack(Items.sugar, 2);
            slots[31] = ItemList.ThermosCan_Empty.get(1);
            ItemStack[] expected = copy(slots);
            expected[31] = ItemList.ThermosCan_Sweet_Latte.get(1);
            expected[10] = new ItemStack(Items.glass_bottle);
            for (int i = 11; i <= 13; i++) expected[i].stackSize--;
            c.check(
                "coffee-singleton",
                LatteCoffee.SWEET_LATTE.preview(s.owner, pack) == Result.READY && LatteCoffee.SWEET_LATTE.brew(s)
                    && same(slots, expected),
                "Full inventory uses the later single thermos instead of the earlier stack of two");
            clearTable(s);
            slots[10] = new ItemStack(Items.potionitem);
            slots[11] = powder(2);
            slots[22] = new ItemStack(Items.glass_bottle, 2);
            expected = copy(slots);
            expected[9].stackSize--;
            expected[10] = ItemList.ThermosCan_Coffee.get(1);
            expected[11].stackSize--;
            expected[22].stackSize++;
            c.check(
                "coffee-stack",
                black.brew(s) && same(slots, expected),
                "One free position and an existing bottle stack accommodate both outputs");

            for (LatteCoffee cup : LatteCoffee.values()) {
                clearTable(s);
                Arrays.fill(slots, null);
                boolean beans = cup == LatteCoffee.SWEET || cup == LatteCoffee.SWEET_LATTE;
                slots[9] = ItemList.ThermosCan_Empty.get(1);
                slots[10] = new ItemStack(Items.potionitem);
                slots[11] = beans ? GTITItemList.LatteRoast.get(2) : powder(2);
                slots[12] = GTITItemList.LatteCream.get(2);
                slots[13] = new ItemStack(Items.sugar, 2);
                if (!beans) slots[14] = GTITItemList.LatteRoast.get(1);
                ItemStack[] before = copy(slots);
                expected = copy(slots);
                expected[9] = switch (cup) {
                    case BLACK -> ItemList.ThermosCan_Coffee.get(1);
                    case SWEET -> ItemList.ThermosCan_Sweet_Coffee.get(1);
                    case LATTE -> ItemList.ThermosCan_Latte.get(1);
                    case SWEET_LATTE -> ItemList.ThermosCan_Sweet_Latte.get(1);
                };
                expected[10] = new ItemStack(Items.glass_bottle);
                expected[11].stackSize--;
                if (cup == LatteCoffee.LATTE || cup == LatteCoffee.SWEET_LATTE) expected[12].stackSize--;
                if (beans) expected[13].stackSize--;
                c.check(
                    "coffee-drink-" + cup.ordinal(),
                    cup.preview(s.owner, pack) == Result.READY && same(slots, before)
                        && cup.brew(s)
                        && same(slots, expected)
                        && !cup.brew(s)
                        && same(slots, expected),
                    cup.name() + " consumes each required ingredient once, returns the bottle and cannot replay");
            }
        } finally {
            clearTable(s);
            for (int i = 0; i < charms.length; i++) pack.set(LattePack.charmSlot(i), charms[i]);
            System.arraycopy(saved, 0, slots, 0, saved.length);
            inventory.setItemStack(cursor);
            inventory.currentItem = selected;
            inventory.markDirty();
            s.owner.openContainer.detectAndSendChanges();
        }
    }

    private static void rejected(ProbeContext c, LatteSession s, LatteCoffee cup, Result expected, String label) {
        ItemStack[] slots = s.owner.inventory.mainInventory;
        ItemStack[] before = copy(slots);
        Result actual = cup.preview(s.owner, s.bond.pack);
        c.check(
            "coffee-reject-" + label,
            actual == expected && same(slots, before) && !cup.brew(s) && same(slots, before),
            "Expected " + expected + ", previewed " + actual + ", both preview and failed commit preserve every slot");
    }

    private static ItemStack powder(int quantity) {
        return GTOreDictUnificator.get(OrePrefixes.dust, Materials.Coffee, quantity);
    }

    private static ItemStack[] copy(ItemStack[] source) {
        ItemStack[] out = source.clone();
        for (int i = 0; i < out.length; i++) out[i] = ItemStack.copyItemStack(source[i]);
        return out;
    }

    private static boolean same(ItemStack[] a, ItemStack[] b) {
        for (int i = 0; i < a.length; i++) if (!ItemStack.areItemStacksEqual(a[i], b[i])) return false;
        return true;
    }

    private static void checkMenu(ProbeContext c) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer(2));
        try {
            LatteCoffee[] menu = { LatteCoffee.BLACK, LatteCoffee.SWEET, LatteCoffee.LATTE, LatteCoffee.SWEET_LATTE };
            boolean valid = Arrays.equals(LatteCoffee.values(), menu) && LatteCoffee.read(packet) == null;
            for (int id = 0; id < 256; id++) {
                packet.clear();
                packet.writeByte(id);
                valid &= LatteCoffee.read(packet) == (id < menu.length ? menu[id] : null);
            }
            packet.clear();
            packet.writeShort(0);
            c.check("coffee-payload", valid && LatteCoffee.read(packet) == null, "Only four single-byte drink IDs");
        } finally {
            packet.release();
        }
    }
}

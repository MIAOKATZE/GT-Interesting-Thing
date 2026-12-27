// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.testlab.ProbeContext;

import io.netty.buffer.Unpooled;

/** The disconnected scenario owner exercises the server callback after admission, using the real open container. */
final class LatteMealProbe {

    private LatteMealProbe() {}

    static void run(ProbeContext c, LatteSession s, PanelSyncManager panel) {
        checkMenu(c, s.owner);
        EntityPlayerMP p = s.owner;
        Container book = p.openContainer;
        ItemStack[] saved = p.inventory.mainInventory.clone();
        int selected = p.inventory.currentItem;
        ItemStack cursor = p.inventory.getItemStack();
        long meal = s.bond.meal;
        NBTTagCompound hunger = new NBTTagCompound();
        s.bond.hunger.write(hunger);
        int care = s.growth.care;
        EntityLivingBase threat = s.threat;
        EntityZombie foe = new EntityZombie(c.world());
        double x = p.posX, y = p.posY, z = p.posZ;
        boolean creative = p.capabilities.isCreativeMode;
        try {
            LatteCoffeeProbe.clearTable(s);
            java.util.Arrays.fill(p.inventory.mainInventory, null);
            p.capabilities.isCreativeMode = false;
            p.inventory.currentItem = 8;
            ItemStack named = c.mark(new ItemStack(Items.fish, 2, 1).setStackDisplayName("Lunch"));
            ItemStack raw = c.mark(new ItemStack(Items.fish, 2, 1));
            ItemStack cooked = c.mark(new ItemStack(Items.cooked_fished, 3, 1));
            p.inventory.setInventorySlotContents(8, named);
            p.inventory.setInventorySlotContents(34, raw);
            p.inventory.setInventorySlotContents(35, cooked);
            LatteMeal salmon = LatteMeal.takeFrom(p, 34);
            LatteHungerProbe.nextMeal(s);
            c.check(
                "meal-count",
                count(p, raw) == 2 && count(p, cooked) == 3
                    && salmon.find(p) == 34
                    && s.actions.heldAction() == Action.FEED,
                "A named held salmon is available only by hand. Raw and cooked counts stay separate");

            p.openContainer = p.inventoryContainer;
            salmon.serve(p, panel);
            p.openContainer = book;
            p.inventory.setItemStack(c.mark(new ItemStack(Items.stick)));
            salmon.serve(p, panel);
            p.inventory.setItemStack(null);
            p.setPosition(x + 15, y, z);
            salmon.serve(p, panel);
            p.setPosition(x, y, z);
            s.threat = foe;
            salmon.serve(p, panel);
            s.threat = null;
            c.check(
                "meal-window",
                raw.stackSize == 2 && named.stackSize == 2 && s.bond.meal == 0 && s.growth.care == care,
                "A stale window, occupied cursor, distance or live enemy prevents consumption");

            salmon.serve(p, panel);
            long next = s.bond.meal;
            s.actions.run(Action.FEED);
            c.check(
                "meal-serve",
                raw.stackSize == 1 && named.stackSize == 2
                    && cooked.stackSize == 3
                    && p.getHeldItem() == named
                    && count(p, raw) == 1
                    && next == s.now() + 1200
                    && s.bond.meal == next
                    && s.growth.care == (care | LatteGrowth.MEAL),
                "One matching serving from the main inventory shares the hand-feeding cooldown and memory");

            LatteCoffeeProbe.clearTable(s);
            LatteHungerProbe.nextMeal(s);
            p.inventory.setInventorySlotContents(34, null);
            s.actions.run(Action.FEED, salmon);
            c.check(
                "meal-missing",
                s.bond.meal == 0 && named.stackSize == 2 && cooked.stackSize == 3 && count(p, raw) == 0,
                "An empty choice never falls back to a named serving or a different recipe");
            s.actions.run(s.actions.heldAction());
            c.check(
                "meal-named-hand",
                named.stackSize == 1 && s.bond.meal > s.now(),
                "Explicit hand feeding still accepts the named fish");

            LatteCoffeeProbe.clearTable(s);
            LatteHungerProbe.nextMeal(s);
            p.inventory.setInventorySlotContents(3, raw);
            ItemStack held = c.mark(new ItemStack(Items.fish, 3, 1));
            p.inventory.setInventorySlotContents(8, held);
            LatteMeal fresh = LatteMeal.choices(p, false)
                .get(0).serving;
            s.actions.run(Action.FEED, fresh);
            c.check(
                "meal-hand-first",
                held.stackSize == 2 && raw.stackSize == 1 && count(p, raw) == 3,
                "A matching held stack is used before an earlier matching hotbar slot");

            LatteCoffeeProbe.clearTable(s);
            LatteHungerProbe.fill(s);
            int priorCare = s.growth.care;
            LatteMeal full = LatteMeal.takeFrom(p, 8);
            if (full == null || full.find(p) != 8 || s.actions.heldAction() != Action.FEED)
                throw new AssertionError("Missing eligible serving for the full-reserve probe");
            s.actions.run(Action.FEED, full);
            s.actions.run(s.actions.heldAction());
            c.check(
                "meal-sated",
                s.bond.hunger.sated() && s.bond.meal == 0
                    && s.growth.care == priorCare
                    && p.getHeldItem() == held
                    && held.stackSize == 2
                    && raw.stackSize == 1
                    && !s.body.pose()
                        .eating(),
                "Both explicit food choices and the held serving stay untouched at 20 plus four points");
        } finally {
            LatteCoffeeProbe.clearTable(s);
            s.bond.hunger.read(hunger);
            s.threat = threat;
            foe.setDead();
            s.bond.meal = meal;
            s.growth.care = care;
            p.setPosition(x, y, z);
            p.openContainer = book;
            p.capabilities.isCreativeMode = creative;
            p.inventory.currentItem = selected;
            p.inventory.setItemStack(cursor);
            System.arraycopy(saved, 0, p.inventory.mainInventory, 0, saved.length);
            p.inventory.markDirty();
            book.detectAndSendChanges();
        }
    }

    private static int count(EntityPlayerMP owner, ItemStack item) {
        for (var dish : LatteMeal.choices(owner, false)) {
            if (dish.icon.isItemEqual(item) && ItemStack.areItemStackTagsEqual(dish.icon, item)) return dish.count;
        }
        return 0;
    }

    private static void checkMenu(ProbeContext c, EntityPlayerMP owner) {
        ItemStack[] slots = owner.inventory.mainInventory;
        ItemStack[] saved = slots.clone();
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            java.util.Arrays.fill(slots, null);
            slots[0] = new ItemStack(Items.fish, 4);
            slots[1] = new ItemStack(Items.fish, 1, 1);
            slots[2] = new ItemStack(Items.fish, 1, 2);
            slots[3] = new ItemStack(Items.cooked_fished);
            slots[4] = new ItemStack(Items.cooked_fished, 1, 1);
            slots[5] = new ItemStack(Items.cooked_chicken);
            slots[6] = new ItemStack(Items.cooked_beef);
            slots[7] = new ItemStack(Items.apple, 3);
            slots[8] = new ItemStack(Items.bread);
            slots[9] = new ItemStack(Items.mushroom_stew);
            slots[10] = new ItemStack(Items.apple, 2);
            slots[11] = new ItemStack(Items.fish, 1, 3);
            slots[12] = new ItemStack(Items.cooked_fished, 1, 2);
            slots[13] = new ItemStack(Items.golden_apple);
            slots[14] = new ItemStack(Items.cooked_beef).setStackDisplayName("Saved");
            slots[15] = new ItemStack(Items.rotten_flesh);
            int idx = 16;
            for (var kind : LatteCafe.Kind.values())
                if (kind.nutrition() > 0) slots[idx++] = new ItemStack(LatteCafe.item(kind));
            var meals = LatteMeal.choices(owner, false);
            var sweets = LatteMeal.choices(owner, true);
            c.check(
                "meal-stock",
                meals.size() == 10 && sweets.size() == 6 && count(owner, slots[7]) == 5,
                "Common meals page includes fruit, bread and bowls, groups matching apples and protects valuables");
            boolean exact = LatteMeal.read(packet) == null;
            LatteMeal apple = LatteMeal.takeFrom(owner, 7);
            for (int id = 0; id < 256; id++) {
                packet.clear();
                apple.write(packet);
                packet.setByte(0, id);
                LatteMeal choice = LatteMeal.read(packet);
                exact &= id < 36 ? choice != null && choice.find(owner) == (id == 7 ? 7 : -1) : choice == null;
            }
            packet.clear();
            apple.write(packet);
            packet.writeByte(1);
            exact &= LatteMeal.read(packet) == null;
            slots[7].stackSize--;
            exact &= apple.find(owner) == -1;
            slots[7] = new ItemStack(Items.bread, 3);
            exact &= apple.find(owner) == -1;
            c.check(
                "meal-payload",
                exact && !LatteActivities.edible(slots[11]) && !LatteActivities.edible(slots[12]),
                "All slot ids, stale counts, changed dishes, trailing bytes and unsafe fish are checked");
        } finally {
            packet.release();
            System.arraycopy(saved, 0, slots, 0, slots.length);
        }
    }
}

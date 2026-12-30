// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerBeacon;
import net.minecraft.inventory.ContainerBrewingStand;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerDispenser;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.inventory.ContainerHopper;
import net.minecraft.inventory.ContainerHorseInventory;
import net.minecraft.inventory.ContainerMerchant;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.inventory.ContainerRepair;
import net.minecraft.inventory.ContainerWorkbench;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteHandOfferPropertyTest {

    @Test
    void vanillaWindowsAreExactAndThePlayerWindowRequiresAnIdentityCheck() {
        for (Class<?> type : new Class<?>[] { ContainerChest.class, ContainerWorkbench.class, ContainerFurnace.class,
            ContainerBrewingStand.class, ContainerHopper.class, ContainerDispenser.class, ContainerEnchantment.class,
            ContainerRepair.class, ContainerBeacon.class, ContainerMerchant.class }) {
            assertTrue(LatteHandOffer.vanillaWindow(type), type.getName());
        }
        assertFalse(LatteHandOffer.vanillaWindow(Container.class));
        assertFalse(LatteHandOffer.vanillaWindow(ContainerPlayer.class));
        assertFalse(LatteHandOffer.vanillaWindow(ContainerHorseInventory.class));
        assertFalse(LatteHandOffer.vanillaWindow(LatteContainer.class));
    }

    @Property(tries = 80)
    void theCursorAlonePaysAndCreativeKeepsTheOriginal(@ForAll @IntRange(min = 1, max = 64) int count,
        @ForAll boolean creative) {
        InventoryPlayer inventory = new InventoryPlayer(null);
        ItemStack held = new ItemStack(new ItemFood(5, false), count);
        ItemStack selected = held.copy();
        inventory.mainInventory[0] = selected;
        inventory.setItemStack(held);
        ItemStack serving = LatteHunger.takeCursor(inventory, creative);
        assertNotNull(serving);
        assertSame(held.getItem(), serving.getItem());
        assertEquals(1, serving.stackSize);
        LatteHunger hunger = new LatteHunger();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setInteger("Hunger", 11);
        hunger.read(saved);
        assertTrue(hunger.refill(serving, 1000));
        assertEquals(16, hunger.level());
        assertSame(selected, inventory.mainInventory[0]);
        assertEquals(count, selected.stackSize);
        if (creative) assertSame(held, inventory.getItemStack());
        int left = inventory.getItemStack() == null ? 0 : inventory.getItemStack().stackSize;
        assertEquals(count - (creative ? 0 : 1), left);
    }

    @Test
    void oversizedBowlStacksCannotSpendFoodEvenWithEmptyReturnSlots() {
        InventoryPlayer inventory = new InventoryPlayer(null);
        Item soup = new ItemFood(6, false).setContainerItem(new Item())
            .setMaxStackSize(1);
        ItemStack held = new ItemStack(soup, 2);
        inventory.setItemStack(held);
        assertFalse(LatteHandOffer.isFood(held));
        assertNull(LatteHunger.takeCursor(inventory, false));
        assertSame(held, inventory.getItemStack());
        assertEquals(2, held.stackSize);
        for (ItemStack stack : inventory.mainInventory) assertNull(stack);
    }

    @Test
    void aVesselNeedsRealSpaceUnlessItReplacesTheLastServingOnTheCursor() {
        InventoryPlayer inventory = new InventoryPlayer(null);
        Item bowl = new Item();
        Item soup = new ItemFood(6, false).setContainerItem(bowl);
        ItemStack held = new ItemStack(soup, 2);
        inventory.setItemStack(held);
        Item filler = new Item();
        for (int i = 0; i < 36; i++) inventory.mainInventory[i] = new ItemStack(filler, 64);
        assertNull(LatteHunger.takeCursor(inventory, false));
        assertSame(held, inventory.getItemStack());
        assertEquals(2, held.stackSize);
        for (ItemStack armor : inventory.armorInventory) assertNull(armor);
        inventory.mainInventory[35] = new ItemStack(bowl, 63);
        assertSame(
            soup,
            LatteHunger.takeCursor(inventory, false)
                .getItem());
        assertEquals(64, inventory.mainInventory[35].stackSize);
        assertEquals(1, inventory.getItemStack().stackSize);
        assertSame(
            soup,
            LatteHunger.takeCursor(inventory, false)
                .getItem());
        assertSame(
            bowl,
            inventory.getItemStack()
                .getItem());
        assertEquals(1, inventory.getItemStack().stackSize);
        assertNull(LatteHunger.takeCursor(inventory, false));
        assertEquals(64, inventory.mainInventory[35].stackSize);
    }

    @Test
    void aPlainModTagDoesNotMakeAProtectedFoodEligible() {
        ItemStack food = new ItemStack(new ItemFood(4, false));
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("harmless", 1);
        food.setTagCompound(data);
        assertTrue(LatteHandOffer.isFood(food));
        assertFalse(
            LatteHandOffer.isFood(
                food.copy()
                    .setStackDisplayName("keep")));
        for (String key : new String[] { "ench", "CustomPotionEffects", "StoredEnchantments", "AttributeModifiers" }) {
            ItemStack marked = food.copy();
            marked.getTagCompound()
                .setTag(key, new NBTTagList());
            assertFalse(LatteHandOffer.isFood(marked));
        }
        data.setTag(
            "contents",
            food.writeToNBT(new NBTTagCompound())
                .copy());
        assertFalse(LatteHandOffer.isFood(food));
    }

    @Test
    void theWireFormatOnlyTakesFiveScalarsAndNeverAcceptsTrailingPayload() {
        ByteBuf wire = Unpooled.buffer();
        try {
            wire.writeInt(7)
                .writeInt(260)
                .writeInt(0)
                .writeInt(2)
                .writeInt(-12);
            LatteHandOffer offer = LatteHandOffer.read(wire);
            assertNotNull(offer);
            assertEquals(7, offer.windowId());
            assertFalse(wire.isReadable());
            offer.write(wire.clear());
            assertEquals(20, wire.readableBytes());
            assertEquals(260, wire.getInt(4));
            assertEquals(-12, wire.getInt(16));
            assertNull(LatteHandOffer.read(wire.slice(0, 19)));
            assertNull(LatteHandOffer.read(wire.writeByte(0)));
            for (int invalid : new int[] { -1, 0, 65, Integer.MAX_VALUE }) {
                wire.clear()
                    .writeInt(0)
                    .writeInt(260)
                    .writeInt(0)
                    .writeInt(invalid)
                    .writeInt(0);
                assertNull(LatteHandOffer.read(wire));
            }
        } finally {
            wire.release();
        }
    }
}

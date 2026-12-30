// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Offer;
import com.miaokatze.gtit.latte.LatteChannel.Receipt;
import com.miaokatze.gtit.latte.LatteHandOffer.Result;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class LatteCursorPropertyTest {

    @Test
    void onlyAnEmptyHandAnswersAndSneakingAlwaysComesFirst() {
        assertEquals(Action.INTERACT, LatteActivities.heldAction(false, null));
        assertEquals(Action.OPEN, LatteActivities.heldAction(true, null));
        assertHeldAction(new ItemFood(4, false), Action.FEED);
        assertHeldAction(new LatteCafe(LatteCafe.Kind.WAFER), Action.FEED);
        assertHeldAction(new LatteCafe(LatteCafe.Kind.ROAST), null);
        assertHeldAction(new Item(), null);
        for (LatteCharm.Kind kind : LatteCharm.Kind.values()) assertHeldAction(new LatteCharm(kind), Action.EQUIP);
        for (LatteSupply.Kind kind : LatteSupply.Kind.values()) assertHeldAction(new LatteSupply(kind), null);
    }

    private static void assertHeldAction(Item item, Action expected) {
        ItemStack held = new ItemStack(item).setStackDisplayName("mine");
        ItemStack before = held.copy();
        assertEquals(Action.OPEN, LatteActivities.heldAction(true, held));
        assertEquals(expected, LatteActivities.heldAction(false, held));
        assertTrue(ItemStack.areItemStacksEqual(before, held));
    }

    @Property(tries = 80)
    void theOwnerOnlySendsSixIntegers(@ForAll int serial, @ForAll @IntRange(min = 0, max = 255) int window,
        @ForAll @IntRange(min = 1, max = 64) int count, @ForAll int stamp) {
        ByteBuf wire = Unpooled.buffer();
        try {
            wire.writeInt(serial)
                .writeInt(window)
                .writeInt(260)
                .writeInt(0)
                .writeInt(count)
                .writeInt(stamp);
            Offer offer = new Offer();
            offer.fromBytes(wire);
            assertFalse(wire.isReadable());
            offer.toBytes(wire.clear());
            assertEquals(24, wire.readableBytes());
            for (int expected : new int[] { serial, window, 260, 0, count, stamp }) {
                assertEquals(expected, wire.readInt());
            }
        } finally {
            wire.release();
        }
    }

    @Property(tries = 80)
    void noChangeAndClearingTheLastServingAreDistinct(@ForAll int serial,
        @ForAll @IntRange(min = 0, max = 255) int window, @ForAll Result result) {
        ByteBuf wire = Unpooled.buffer();
        try {
            Receipt sent = new Receipt();
            sent.serial = serial;
            sent.window = window;
            sent.result = result;
            sent.held = new ItemStack(new Item()).setStackDisplayName("must stay private");
            sent.toBytes(wire);
            assertEquals(7, wire.readableBytes());
            assertFalse(wire.getBoolean(6));
            Receipt unchanged = decode(wire);
            assertEquals(serial, unchanged.serial);
            assertEquals(window, unchanged.window);
            assertEquals(result, unchanged.result);
            assertFalse(unchanged.replace);
            assertNull(unchanged.held);

            sent.result = Result.OK;
            sent.replace = true;
            sent.held = null;
            sent.toBytes(wire.clear());
            assertEquals(9, wire.readableBytes());
            assertEquals(-1, wire.getShort(7));
            Receipt empty = decode(wire);
            assertEquals(Result.OK, empty.result);
            assertTrue(empty.replace);
            assertNull(empty.held);
        } finally {
            wire.release();
        }
    }

    @Test
    void aReplacementCarriesItsRealSizeAndSharedTag() {
        ByteBuf wire = Unpooled.buffer();
        try {
            Receipt sent = new Receipt();
            sent.window = 255;
            sent.serial = -32;
            sent.result = Result.OK;
            sent.replace = true;
            Item apple = Items.apple == null ? new ItemFood(4, false) : Items.apple;
            sent.held = new ItemStack(apple, 17);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("batch", 123);
            sent.held.setTagCompound(tag);
            sent.toBytes(wire);
            assertTrue(wire.getBoolean(6));
            assertEquals(Item.getIdFromItem(apple), wire.getShort(7));
            assertEquals(17, wire.getUnsignedByte(9));
            // Plain JUnit has no vanilla registry. Use a positive wire ID for decoding without registering items.
            if (Items.apple == null) wire.setShort(7, 260);
            Receipt received = decode(wire);
            assertEquals(sent.window, received.window);
            assertEquals(sent.serial, received.serial);
            assertEquals(Result.OK, received.result);
            assertTrue(received.replace);
            assertNotNull(received.held);
            assertEquals(17, received.held.stackSize);
            assertEquals(tag, received.held.getTagCompound());
            if (Items.apple != null) assertSame(Items.apple, received.held.getItem());
        } finally {
            wire.release();
        }
    }

    private static Receipt decode(ByteBuf wire) {
        Receipt receipt = new Receipt();
        receipt.fromBytes(wire);
        assertFalse(wire.isReadable());
        return receipt;
    }

    @Test
    void aShortHeaderUnknownOutcomeOrTrailingDataCannotAuthorizeReplacement() {
        ByteBuf wire = Unpooled.buffer();
        try {
            wire.writeInt(12)
                .writeByte(1)
                .writeByte(Result.OK.ordinal())
                .writeBoolean(false);
            for (int size = 0; size < 7; size++) {
                Receipt truncated = new Receipt();
                truncated.fromBytes(wire.slice(0, size));
                assertNull(truncated.result);
            }
            Receipt unknown = new Receipt();
            unknown.fromBytes(
                wire.duplicate()
                    .setByte(5, 255));
            assertNull(unknown.result);
            Receipt extra = new Receipt();
            extra.fromBytes(
                wire.setByte(5, Result.OK.ordinal())
                    .writeByte(1));
            assertNull(extra.result);
        } finally {
            wire.release();
        }
    }

    @Test
    void charmsAndIngredientsCanBeShownButNeverEaten() {
        for (LatteCharm.Kind kind : LatteCharm.Kind.values()) {
            boolean playful = switch (kind) {
                case BELL, RIBBON, STAR, PLUME, KNOT, PEARL, LENS, CLOVER, MAPLE, BREWER, GRINDER, FROTHER, FLASK, PRESERVE, RESERVE -> true;
                case MAGNET, BASKET, DEW, SCARF, POUCH, HONEY -> false;
            };
            checkNonFood(new ItemStack(new LatteCharm(kind)), playful);
        }
        for (LatteSupply.Kind kind : LatteSupply.Kind.values()) {
            checkNonFood(new ItemStack(new LatteSupply(kind)), false);
        }
        for (Item toy : new Item[] { Items.feather, Items.string, Items.diamond, Items.emerald, Items.gold_nugget,
            Item.getItemFromBlock(Blocks.red_flower), Item.getItemFromBlock(Blocks.yellow_flower) }) {
            // Unregistered vanilla objects are covered by their charm counterparts above.
            if (toy != null) checkNonFood(new ItemStack(toy, 2), true);
        }
        checkNonFood(new ItemStack(new Item()), false);
    }

    private static void checkNonFood(ItemStack stack, boolean playful) {
        assertEquals(playful, LattePlay.accepts(stack));
        assertEquals(playful, LatteHandOffer.toy(stack));
        assertEquals(playful, LatteHandOffer.accepts(stack));
        assertNoDebit(stack);
    }

    @Property(tries = 64)
    void snacksAndCoffeeIngredientsHaveDisjointUses(@ForAll LatteCafe.Kind kind,
        @ForAll @IntRange(min = 1, max = 64) int count) {
        ItemStack held = new ItemStack(new LatteCafe(kind), count);
        if (kind == LatteCafe.Kind.ROAST || kind == LatteCafe.Kind.CREAM) {
            checkNonFood(held, true);
            return;
        }
        assertFalse(LattePlay.accepts(held));
        assertFalse(LatteHandOffer.toy(held));
        assertTrue(LatteHandOffer.isFood(held));
        InventoryPlayer player = new InventoryPlayer(null);
        player.setItemStack(held);
        ItemStack portion = LatteHunger.takeCursor(player, false);
        assertNotNull(portion);
        assertEquals(1, portion.stackSize);
        assertEquals(kind, LatteCafe.kind(portion));
        int left = player.getItemStack() == null ? 0 : player.getItemStack().stackSize;
        assertEquals(count - 1, left);
    }

    @Test
    void marksOnToysAndSnacksPreventUseWithoutRejectingOrdinaryModData() {
        for (Item item : new Item[] { new LatteCafe(LatteCafe.Kind.CREAM), new LatteCafe(LatteCafe.Kind.ONIGIRI),
            new LatteCharm(LatteCharm.Kind.BELL), new ItemFood(5, false) }) {
            ItemStack base = new ItemStack(item);
            NBTTagCompound data = new NBTTagCompound();
            data.setString("batch", "unit");
            base.setTagCompound(data);
            assertTrue(LatteHandOffer.accepts(base));
            assertProtected(
                base.copy()
                    .setStackDisplayName("keep"));
            for (String key : new String[] { "ench", "CustomPotionEffects", "StoredEnchantments",
                "AttributeModifiers" }) {
                ItemStack changed = base.copy();
                changed.setTagInfo(key, new NBTTagList());
                assertProtected(changed);
            }
            ItemStack lore = base.copy();
            NBTTagCompound display = new NBTTagCompound();
            display.setTag("Lore", new NBTTagList());
            lore.setTagInfo("display", display);
            assertProtected(lore);
            ItemStack container = base.copy();
            container.setTagInfo("BlockEntityTag", new NBTTagCompound());
            assertProtected(container);
            NBTTagList contents = new NBTTagList();
            contents.appendTag(
                base.copy()
                    .writeToNBT(new NBTTagCompound()));
            base.setTagInfo("contents", contents);
            assertProtected(base);
        }
    }

    private static void assertProtected(ItemStack stack) {
        assertFalse(LatteHandOffer.accepts(stack));
        assertNoDebit(stack);
    }

    private static void assertNoDebit(ItemStack stack) {
        assertFalse(LatteHandOffer.isFood(stack));
        InventoryPlayer player = new InventoryPlayer(null);
        player.setItemStack(stack);
        ItemStack before = stack.copy();
        assertNull(LatteHunger.takeCursor(player, false));
        assertSame(stack, player.getItemStack());
        assertTrue(ItemStack.areItemStacksEqual(before, stack));
        for (ItemStack slot : player.mainInventory) assertNull(slot);
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.miaokatze.gtit.latte.LatteLedger.Bond;

class LatteHungerPropertyTest {

    private static LatteHunger hunger(int level) {
        LatteHunger hunger = new LatteHunger();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Hunger", level);
        hunger.read(tag);
        return hunger;
    }

    @Property(tries = 120)
    void onlyOnlineTicksCountAndReloadPreservesEveryFraction(@ForAll boolean walk, @ForAll boolean fight,
        @ForAll boolean flask, @ForAll @IntRange(min = 0, max = 4) int reserve,
        @ForAll @IntRange(min = 0, max = 32000) int ticks) {
        LatteHunger h = new LatteHunger();
        NBTTagCompound initial = new NBTTagCompound();
        initial.setInteger("Hunger", 20);
        initial.setInteger("HungerReserve", reserve);
        h.read(initial);
        for (int i = 0; i < ticks; i++) {
            if (i == ticks / 2) {
                NBTTagCompound checkpoint = new NBTTagCompound();
                h.write(checkpoint);
                h = new LatteHunger();
                h.read(checkpoint);
            }
            h.advance(walk, fight, flask);
        }
        int spent = (4 + (walk ? 1 : 0) + (fight ? 2 : 0)) * (flask ? 3 : 4) * ticks;
        assertTrue(spent <= 32 * ticks);
        int remaining = 20 + reserve - spent / 115200;
        assertEquals(Math.min(20, remaining), h.level());
        NBTTagCompound saved = new NBTTagCompound();
        h.write(saved);
        assertEquals(Math.max(0, remaining - 20), saved.getInteger("HungerReserve"));
        assertEquals(spent % 115200, saved.getInteger("HungerProgress"));
    }

    @Test
    void aRiceBallAtFourteenSavesTwoPointsAndSpendsThemBeforeTheVisibleMeter() {
        Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        NBTTagCompound seed = new NBTTagCompound();
        seed.setInteger("Hunger", 14);
        seed.setInteger("HungerProgress", LatteHunger.POINT - 16);
        b.hunger.read(seed);
        ItemStack meal = new ItemStack(new LatteCafe(LatteCafe.Kind.ONIGIRI));
        assertNull(b.pack.insert(OFFHAND, meal, false));
        assertTrue(b.hunger.refill(b.hunger.automaticMeal(b.pack, 100, true), 100));
        assertNull(b.pack.getStackInSlot(OFFHAND));
        assertEquals(20, b.hunger.level());
        assertEquals(
            2,
            b.write()
                .getInteger("HungerReserve"));
        b.read(b.write());
        assertTrue(b.hunger.advance(false, false, false));
        assertEquals(
            1,
            b.write()
                .getInteger("HungerReserve"));
        for (int tick = 1; tick < 14400; tick++) assertEquals(tick == 7200, b.hunger.advance(false, false, false));
        assertEquals(20, b.hunger.level());
        assertEquals(
            0,
            b.write()
                .getInteger("HungerReserve"));
        assertTrue(b.hunger.advance(false, false, false));
        assertEquals(19, b.hunger.level());
    }

    @Test
    void repeatedMealsAndMalformedSavesCannotBankMoreThanFourPoints() {
        LatteHunger h = new LatteHunger();
        ItemStack snack = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER));
        assertFalse(h.sated());
        assertTrue(h.refill(snack, 0));
        assertFalse(h.sated());
        assertTrue(h.refill(snack, 1200));
        assertTrue(h.sated());
        for (int i = 2; i < 8; i++) assertFalse(h.refill(snack, i * 1200L));
        NBTTagCompound tag = new NBTTagCompound();
        h.write(tag);
        assertEquals(4, tag.getInteger("HungerReserve"));
        tag.setInteger("HungerReserve", Integer.MAX_VALUE);
        h.read(tag);
        h.write(tag);
        assertEquals(4, tag.getInteger("HungerReserve"));
        tag.setInteger("HungerReserve", Integer.MIN_VALUE);
        h.read(tag);
        h.write(tag);
        assertEquals(0, tag.getInteger("HungerReserve"));
        tag.setLong("HungerReserve", 4L);
        h.read(tag);
        h.write(tag);
        assertEquals(0, tag.getInteger("HungerReserve"));
        tag.setInteger("HungerReserve", 4);
        tag.setInteger("Hunger", 14);
        h.read(tag);
        h.write(tag);
        assertEquals(0, tag.getInteger("HungerReserve"));
        tag.setInteger("HungerReserve", 4);
        tag.removeTag("Hunger");
        h.read(tag);
        h.write(tag);
        assertEquals(20, h.level());
        assertEquals(0, tag.getInteger("HungerReserve"));
    }

    @Test
    void legacyStartsFullAndZeroDoesNotSpendTrustOrProgress() {
        Bond b = new LatteLedger("test").adopt(UUID.randomUUID());
        b.read(new NBTTagCompound());
        assertEquals(20, b.hunger.level());
        for (int t = 0; t < 7200 * 21; t++) b.hunger.advance(false, false, false);
        assertEquals(0, b.hunger.level());
        assertEquals(50, b.growth.bond);
        assertEquals(0, b.growth.memories);
        assertEquals(0, b.growth.experience);
        assertEquals(
            0,
            b.write()
                .getInteger("HungerProgress"));
        b.read(b.write());
        assertEquals(0, b.hunger.level());
        assertFalse(b.hunger.advance(true, true, false));
        assertEquals(20, hunger(Integer.MAX_VALUE).level());
        assertEquals(0, hunger(Integer.MIN_VALUE).level());
    }

    @Property(tries = 60)
    void aServingNeedsActualRoomAndAReserveDrainReopensIt(@ForAll @IntRange(min = 0, max = 4) int reserve) {
        LatteHunger h = new LatteHunger();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setInteger("Hunger", 20);
        saved.setInteger("HungerReserve", reserve);
        saved.setInteger("HungerProgress", LatteHunger.POINT - 16);
        h.read(saved);
        ItemStack wafer = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER));
        assertEquals(reserve == 4, h.sated());
        assertEquals(4 - reserve, LatteHunger.room(h.level(), h.reserve()));
        assertEquals(reserve < 4, h.refill(wafer, 10));
        h.write(saved);
        assertEquals(Math.min(4, reserve + 3), saved.getInteger("HungerReserve"));
        assertTrue(h.advance(false, false, false));
        assertEquals(20, h.level());
        assertFalse(h.sated());
        assertTrue(h.refill(wafer, 1210));
    }

    @Test
    void offhandPrecedesCargoAndTheNextServingWaitsForIdleAndCooldown() {
        LattePack pack = new LatteLedger("test").adopt(UUID.randomUUID()).pack;
        ItemStack snacks = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), 3);
        ItemStack bread = new ItemStack(new ItemFood(5, 0.6F, false), 6);
        assertNull(pack.insert(CARGO, bread, false));
        assertNull(pack.insert(OFFHAND, snacks, false));
        assertNull(hunger(15).automaticMeal(pack, 1000, true));
        LatteHunger h = hunger(11);
        assertNull(h.automaticMeal(pack, 1000, false));
        ItemStack serving = h.automaticMeal(pack, 1001, true);
        assertNotNull(serving);
        assertSame(snacks.getItem(), serving.getItem());
        assertEquals(1, serving.stackSize);
        assertTrue(h.refill(serving, 1001));
        assertEquals(14, h.level());
        assertEquals(2, pack.getStackInSlot(OFFHAND).stackSize);
        assertNull(h.automaticMeal(pack, 1100, true));
        assertNotNull(h.automaticMeal(pack, 1101, true));
        assertEquals(1, pack.getStackInSlot(OFFHAND).stackSize);
        assertEquals(6, bread.stackSize);
        pack.extract(OFFHAND, 1, false);
        ItemStack shield = new ItemStack(new LatteShield());
        assertNull(pack.insert(OFFHAND, shield, false));
        assertSame(
            bread.getItem(),
            pack.takeFood()
                .getItem());
        assertSame(shield, pack.getStackInSlot(OFFHAND));
        assertEquals(5, pack.getStackInSlot(CARGO).stackSize);
    }

    @Test
    void fishMetadataIsExactAndValuablesNeedAnExplicitChoice() {
        for (int meta = -1; meta <= 20; meta++) {
            assertEquals(meta >= 0 && meta <= 2, LatteHunger.allowed("minecraft:fish", meta, false));
            assertEquals(meta >= 0 && meta <= 1, LatteHunger.allowed("minecraft:cooked_fished", meta, true));
        }
        for (String id : new String[] { "minecraft:golden_apple", "minecraft:golden_carrot" }) {
            assertTrue(LatteHunger.allowed(id, 0, false));
            assertFalse(LatteHunger.allowed(id, 0, true));
            assertFalse(LatteHunger.allowed(id, 1, true));
        }
        for (String id : new String[] { "minecraft:rotten_flesh", "minecraft:spider_eye", "minecraft:poisonous_potato",
            "minecraft:chicken" }) assertFalse(LatteHunger.allowed(id, 0, false));
    }

    @Test
    void protectedMealsStayInCargoAndCannotOccupyTheOffhand() {
        for (String key : new String[] { "Lore", "StoredEnchantments", "AttributeModifiers", "BlockEntityTag" }) {
            LattePack pack = new LatteLedger("test").adopt(UUID.randomUUID()).pack;
            NBTTagCompound tag = new NBTTagCompound();
            if (key.equals("Lore")) {
                NBTTagCompound display = new NBTTagCompound();
                NBTTagList lines = new NBTTagList();
                lines.appendTag(new NBTTagString("Quest keepsake"));
                display.setTag(key, lines);
                tag.setTag("display", display);
            } else if (key.equals("BlockEntityTag")) tag.setTag(key, new NBTTagCompound());
            else tag.setTag(key, new NBTTagList());
            ItemStack snack = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), 2);
            ItemStack food = new ItemStack(new ItemFood(3, false), 3);
            snack.setTagCompound(tag);
            food.setTagCompound((NBTTagCompound) tag.copy());
            assertTrue(LatteHunger.edible(snack));
            assertTrue(LatteHunger.edible(food));
            assertFalse(LatteHandOffer.isFood(snack));
            assertFalse(LatteHandOffer.isFood(food));
            assertSame(snack, pack.insert(OFFHAND, snack, false));
            assertSame(food, pack.insert(OFFHAND, food, true));
            pack.set(OFFHAND, snack);
            assertNull(pack.getStackInSlot(OFFHAND));
            assertNull(pack.insert(CARGO + 2, snack, false));
            assertNull(pack.insert(CARGO, food, false));
            ItemStack plain = new ItemStack(food.getItem());
            assertNull(pack.insert(CARGO + 1, plain, false));
            assertSame(plain, hunger(14).automaticMeal(pack, 1, true));
            assertNull(pack.takeFood());
            assertSame(snack, pack.getStackInSlot(CARGO + 2));
            assertSame(food, pack.getStackInSlot(CARGO));
            assertEquals(2, snack.stackSize);
            assertEquals(3, food.stackSize);
        }
    }

    @Test
    void legacyOffhandMayBeRemovedOrReturnedAtFullCapacityWithoutBecomingAFreshOffering() {
        LattePack pack = new LattePack(null);
        for (int i = CARGO; i < CARGO + 9; i++) pack.set(i, new ItemStack(new Item(), 64));
        ItemStack keepsake = new ItemStack(new LatteCafe(LatteCafe.Kind.WAFER), 2).setStackDisplayName("For later");
        pack.set(OFFHAND, keepsake);
        assertNull(pack.takeFood());
        ItemStack held = pack.extract(OFFHAND, 2, false);
        assertSame(keepsake, held);
        assertSame(held, pack.insert(OFFHAND, held, false));
        assertTrue(
            ItemStack.areItemStacksEqual(
                held,
                pack.includingCursor(OFFHAND, held)
                    .getStackInSlot(OFFHAND)));
        assertNull(pack.getStackInSlot(OFFHAND));
        assertNull(pack.putBack(OFFHAND, held));
        assertTrue(ItemStack.areItemStacksEqual(keepsake, pack.extract(OFFHAND, 2, false)));
    }

    @Property(tries = 100)
    void previewReportsOnlyWhatThisServingAdds(@ForAll @IntRange(min = 0, max = 24) int total,
        @ForAll @IntRange(min = 1, max = 20) int points) {
        LatteHunger h = new LatteHunger();
        NBTTagCompound state = new NBTTagCompound();
        state.setInteger("Hunger", Math.min(20, total));
        state.setInteger("HungerReserve", Math.max(0, total - 20));
        h.read(state);
        int actual = Math.min(LatteHunger.room(h.level(), h.reserve()), points);
        assertEquals(actual > 0, h.refill(new ItemStack(new ItemFood(points, false)), 0));
        assertEquals(total + actual, h.level() + h.reserve());
    }

    @Test
    void hiddenRowsNamedStacksAndNestedItemsAreNotAutomaticMeals() {
        LattePack pack = new LattePack(null);
        LatteHunger h = hunger(14);
        ItemStack meal = new ItemStack(new ItemFood(4, false));
        ItemStack named = meal.copy()
            .setStackDisplayName("save for later");
        ItemStack nested = meal.copy();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Contents", meal.writeToNBT(new NBTTagCompound()));
        nested.setTagCompound(tag);
        assertTrue(LatteHunger.edible(named));
        assertFalse(LatteHunger.edible(nested));
        assertFalse(LatteHunger.edible(new ItemStack(new LatteCafe(LatteCafe.Kind.ROAST))));
        pack.set(OFFHAND, named);
        pack.set(CARGO, nested);
        pack.set(CARGO_END - 1, meal);
        assertNull(h.automaticMeal(pack, 1, true));
        assertNull(h.automaticMeal(pack, 1000, true));
        assertNull(pack.insert(BAG, new ItemStack(new LatteSupply(LatteSupply.Kind.FRAME)), false));
        assertSame(meal, h.automaticMeal(pack, 1001, true));
        assertSame(named, pack.getStackInSlot(OFFHAND));
        assertSame(nested, pack.getStackInSlot(CARGO));
        assertNull(pack.getStackInSlot(CARGO_END - 1));
    }

    @Test
    void fullCargoCannotDiscardAnOffhandContainerAndTheLastCargoServingFreesItsOwnSlot() {
        LattePack pack = new LattePack(null);
        Item bowl = new Item();
        Item soup = new ItemFood(6, false).setContainerItem(bowl);
        ItemStack servings = new ItemStack(soup, 2);
        assertNull(pack.insert(OFFHAND, servings, false));
        for (int i = CARGO; i < CARGO + 9; i++) pack.set(i, new ItemStack(new Item(), 64));
        int before = pack.revision();
        assertNull(pack.takeFood());
        assertEquals(before, pack.revision());
        assertSame(servings, pack.getStackInSlot(OFFHAND));
        assertEquals(2, servings.stackSize);
        pack.set(CARGO, new ItemStack(bowl, 63));
        assertSame(
            soup,
            pack.takeFood()
                .getItem());
        assertEquals(64, pack.getStackInSlot(CARGO).stackSize);
        assertEquals(1, pack.getStackInSlot(OFFHAND).stackSize);
        assertNull(pack.takeFood());
        pack.set(CARGO + 1, pack.extract(OFFHAND, 1, false));
        assertSame(
            soup,
            pack.takeFood()
                .getItem());
        assertSame(
            bowl,
            pack.getStackInSlot(CARGO + 1)
                .getItem());
        assertNull(pack.getStackInSlot(OFFHAND));
    }

    @Test
    void handFeedingNeverUsesArmorSpaceOrConsumesInCreative() {
        Item bowl = new Item();
        Item soup = new ItemFood(4, false).setContainerItem(bowl);
        ItemStack meal = new ItemStack(soup, 2).setStackDisplayName("hand picked");
        ItemStackHandler inventory = new ItemStackHandler(37);
        for (int i = 0; i < 36; i++) inventory.setStackInSlot(i, new ItemStack(new Item(), 64));
        inventory.setStackInSlot(4, meal);
        assertNotNull(LatteHunger.take(inventory, 4, 0, 36, false, true));
        assertNull(LatteHunger.take(inventory, 4, 0, 36, false, false));
        assertNull(inventory.getStackInSlot(36));
        assertSame(meal, inventory.getStackInSlot(4));
        assertEquals(2, meal.stackSize);
        inventory.setStackInSlot(35, null);
        assertNotNull(LatteHunger.take(inventory, 4, 0, 36, false, false));
        assertSame(
            bowl,
            inventory.getStackInSlot(35)
                .getItem());
        assertEquals(1, inventory.getStackInSlot(4).stackSize);
        assertNotNull(LatteHunger.take(inventory, 4, 0, 36, false, false));
        assertSame(
            bowl,
            inventory.getStackInSlot(4)
                .getItem());
    }
}

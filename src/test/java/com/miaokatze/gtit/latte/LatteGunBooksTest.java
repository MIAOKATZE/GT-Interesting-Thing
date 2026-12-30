// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGuns.BulletBooks;

public class LatteGunBooksTest {

    public static final class SharedBooks {

        public static final Enchantment economy = Enchantment.unbreaking;

        public static int level(ItemStack stack, Enchantment book) {
            return book == economy ? 4 : 0;
        }

        public static int fireSeconds(ItemStack stack) {
            return stack == null ? 0 : 15;
        }
    }

    public enum LegacyBooks {

        economy,
        incendiary,
        piercing;

        public static int level(ItemStack stack, LegacyBooks book) {
            return switch (book) {
                case economy -> 5;
                case incendiary -> 2;
                case piercing -> stack == null ? 0 : 1;
            };
        }
    }

    @Test
    void sharedBooksUseTheVanillaEnchantmentSignatureAndConvertSecondsToRanks() throws Throwable {
        BulletBooks books = new BulletBooks(Object.class, SharedBooks.class.getName());
        ItemStack gun = new ItemStack(new Item());
        assertEquals(4, books.economy(gun));
        assertFalse(books.acceptsEconomy(gun));
        ItemStack eligible = new ItemStack(new net.minecraft.item.ItemBow());
        assertFalse(eligible.isItemEnchanted());
        assertTrue(books.acceptsEconomy(eligible));
        assertEquals(3, books.fireLevel(gun));
        assertEquals(0, books.fireLevel(null));
    }

    @Test
    void aLegacyProviderOwnsItsBooksEvenWhenTheSharedClassIsMissing() throws Throwable {
        BulletBooks books = new BulletBooks(LegacyBooks.class, "missing.FirearmEnchantments");
        assertEquals(5, books.economy(null));
        assertEquals(2, books.fireLevel(null));
        assertEquals(0, books.fireLevel(new ItemStack(new Item())));
    }
}

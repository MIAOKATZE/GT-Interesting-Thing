// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;
import static com.miaokatze.gtit.common.effect.RingDefinition.Kind.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.ai.attributes.ServersideAttributeMap;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.FoodStats;

import com.miaokatze.gtit.common.items.rings.BaseRing;
import com.miaokatze.gtit.common.items.rings.RingDistantGrasp;
import com.miaokatze.gtit.common.items.rings.RingDragonBreath;
import com.miaokatze.gtit.common.items.rings.RingGluttony;
import com.miaokatze.gtit.common.items.rings.RingIronheart;
import com.miaokatze.gtit.common.items.rings.RingMountainbreaker;
import com.miaokatze.gtit.common.items.rings.RingSkywalk;
import com.miaokatze.gtit.common.items.rings.RingTempest;
import com.miaokatze.gtit.common.items.rings.RingWindrider;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.testutil.TestRunner;

public final class PlayerEffectTest {

    private PlayerEffectTest() {}

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(PlayerEffectTest.class, args)) return;
        Map<String, Runnable> cases = new LinkedHashMap<>();
        cases.put("all eight definitions, random ten-slot loadouts", PlayerEffectTest::loadouts);
        cases.put("composite source, fallback and invalid parameters", PlayerEffectTest::composite);
        cases.put("health rebuild and stale correction", PlayerEffectTest::health);
        cases.put("independent cooldown and native saturation", PlayerEffectTest::food);
        cases.put("only restore owned movement changes", PlayerEffectTest::step);
        TestRunner.run(PlayerEffectTest.class, cases);
    }

    private static void loadouts() {
        BaseRing[] rings = { new RingIronheart(), new RingDistantGrasp(), new RingWindrider(), new RingSkywalk(),
            new RingGluttony(), new RingDragonBreath(), new RingMountainbreaker(), new RingTempest() };
        Random rand = new Random(233);
        InventoryBasic slots = new InventoryBasic("rings", true, 10);
        for (int n = 0; n < 500; n++) {
            int[] counts = new int[9];
            for (int i = 0; i < 10; i++) {
                int r = n < 8 ? n : rand.nextInt(9);
                counts[r]++;
                slots.setInventorySlotContents(i, r == 8 ? null : new ItemStack(rings[r]));
            }
            PlayerEffectSnapshot s = PlayerEffectSnapshot.collect(slots);
            check(s.value(MAX_HEALTH) == 20 * counts[0] && s.value(REACH) == 2 * counts[1]);
            check(s.value(FLIGHT) == Math.min(counts[2], 1) && s.value(STEP_HEIGHT) == (counts[3] > 0 ? 1.1 : 0));
            check(s.food.size() == counts[4]);
            check(s.potions.size() == (counts[5] > 0 ? 4 : 0) + (counts[6] > 0 ? 2 : 0) + (counts[7] > 0 ? 2 : 0));
            for (Potion p : new Potion[] { Potion.regeneration, Potion.fireResistance, Potion.nightVision,
                Potion.resistance }) check(s.potions.getOrDefault(p.id, 0) == (counts[5] > 0 ? 1 : 0));
            for (Potion p : new Potion[] { Potion.damageBoost, Potion.digSpeed })
                check(s.potions.getOrDefault(p.id, 0) == (counts[6] > 0 ? 2 : 0));
            for (Potion p : new Potion[] { Potion.moveSpeed, Potion.jump })
                check(s.potions.getOrDefault(p.id, 0) == (counts[7] > 0 ? 2 : 0));
        }
    }

    private static void composite() {
        BaseRing combo = new BaseRing(
            "test",
            effect(MAX_HEALTH, 40),
            effect(REACH, 4),
            effect(FLIGHT, 1),
            potion(Potion.nightVision, 1),
            potion(Potion.regeneration, 2),
            effect(FOOD_RECOVERY, 1)) {};
        InventoryBasic slots = new InventoryBasic("composite", true, 4);
        slots.setInventorySlotContents(0, new ItemStack(new RingDragonBreath()));
        slots.setInventorySlotContents(1, new ItemStack(new RingIronheart()));
        slots.setInventorySlotContents(2, new ItemStack(new RingIronheart()));
        slots.setInventorySlotContents(3, new ItemStack(combo));
        PlayerEffectSnapshot s = PlayerEffectSnapshot.collect(slots);
        check(s.value(MAX_HEALTH) == 80 && s.value(REACH) == 4 && s.value(FLIGHT) == 1 && s.food.size() == 1);
        check(s.potions.get(Potion.regeneration.id) == 2 && s.potions.size() == 4);
        slots.decrStackSize(3, 1);
        s = PlayerEffectSnapshot.collect(slots);
        check(s.value(MAX_HEALTH) == 40 && s.potions.get(Potion.regeneration.id) == 1);
        slots.setInventorySlotContents(2, null);
        check(
            PlayerEffectSnapshot.collect(slots)
                .value(MAX_HEALTH) == 20);
        for (double v : new double[] { Double.NaN, Double.POSITIVE_INFINITY, 0, -1 }) {
            try {
                effect(REACH, v);
                throw new AssertionError();
            } catch (IllegalArgumentException expected) {}
        }
    }

    private static void health() {
        for (int i = 0; i < 2; i++) {
            IAttributeInstance health = new ServersideAttributeMap()
                .registerAttribute(SharedMonsterAttributes.maxHealth);
            health.setBaseValue(25);
            for (int n = 10; n >= 0; n--) {
                PlayerEffectManager.updateHealth(health, n * 20);
                PlayerEffectManager.updateHealth(health, n * 20);
                check(health.getAttributeValue() == 25 + n * 20);
            }
        }
    }

    private static void food() {
        InventoryBasic slots = new InventoryBasic("food", true, 2);
        RingGluttony ring = new RingGluttony();
        for (int i = 0; i < 2; i++) slots.setInventorySlotContents(i, new ItemStack(ring));
        FoodStats stats = new FoodStats();
        stats.setFoodLevel(4);
        PlayerEffectSnapshot s = PlayerEffectSnapshot.collect(slots);
        FoodEffects.apply(s.food.get(0), stats, 1200);
        check(stats.getFoodLevel() == 20 && stats.getSaturationLevel() == 20);
        stats.setFoodLevel(3);
        s = PlayerEffectSnapshot.collect(slots);
        FoodEffects.apply(s.food.get(0), stats, 2399);
        check(stats.getFoodLevel() == 4);
        FoodEffects.apply(s.food.get(1), stats, 2399);
        check(stats.getFoodLevel() == 20);
        stats.setFoodSaturationLevel(9);
        FoodEffects.apply(s.food.get(0), stats, 2400);
        check(stats.getSaturationLevel() == 10);
    }

    private static void step() {
        PlayerEffectManager m = new PlayerEffectManager();
        check(m.stepHeight(0.6f, 1.1f) == 1.1f);
        check(m.stepHeight(1.1f, 1.1f) == 1.1f);
        check(m.stepHeight(1.1f, 0) == 0.6f);
        check(m.stepHeight(2, 1.1f) == 2 && m.stepHeight(2, 0) == 2);
        check(m.stepHeight(0.8f, 1.1f) == 1.1f && m.stepHeight(3, 0) == 3);
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }
}

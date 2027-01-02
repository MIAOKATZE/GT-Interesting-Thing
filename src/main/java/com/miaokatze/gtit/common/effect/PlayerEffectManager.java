// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import static com.miaokatze.gtit.common.effect.RingDefinition.Kind.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.World;
import net.minecraftforge.common.IExtendedEntityProperties;

import com.miaokatze.gtit.common.items.FlightSourceSupport;

import baubles.api.BaublesApi;

/** Transient, entity-local state. No global player references or serialized copies of equipment. */
public final class PlayerEffectManager implements IExtendedEntityProperties {

    private static final String KEY = "gtit.wornEffects";
    private static final UUID HEALTH_ID = UUID.fromString("d7b9a2c4-5e6f-4a8b-9c1d-2e3f4a5b6c7d");

    private PlayerEffectSnapshot current = PlayerEffectSnapshot.EMPTY;
    private int seen;
    private boolean dirty;
    private boolean preserveFlight;
    private boolean ownsStep;
    private float appliedStep;
    private float previousStep;

    private static PlayerEffectManager find(EntityPlayer player) {
        return (PlayerEffectManager) player.getExtendedProperties(KEY);
    }

    private static PlayerEffectManager get(EntityPlayer player) {
        PlayerEffectManager manager = find(player);
        if (manager == null) {
            manager = new PlayerEffectManager();
            player.registerExtendedProperties(KEY, manager);
        }
        return manager;
    }

    public static boolean grantsFlight(EntityPlayer player) {
        PlayerEffectManager manager = find(player);
        return manager != null && manager.current.value(FLIGHT) != 0;
    }

    public static double reach(EntityPlayer player) {
        PlayerEffectManager manager = find(player);
        return manager == null ? 0 : manager.current.value(REACH);
    }

    /** Baubles calls onUnequipped both before and after clearing a slot. Read only at tick end. */
    public static void changed(EntityPlayer player) {
        PlayerEffectManager manager = find(player);
        if (manager != null) manager.dirty = true;
    }

    /** Full Baubles sync replaces stacks directly. Reuse its ordered worn callbacks to notice silent changes. */
    public static void worn(EntityPlayer player, ItemStack stack) {
        PlayerEffectManager manager = get(player);
        List<ItemStack> expected = manager.current.sources;
        int index = manager.seen++;
        if (index >= expected.size() || expected.get(index) != stack) manager.dirty = true;
    }

    public static void restore(EntityPlayer player) {
        get(player).rebuild(player, true);
    }

    public static void tickEnd(EntityPlayer player) {
        PlayerEffectManager manager = find(player);
        if (manager == null || player.isDead) return;
        boolean rebuild = manager.dirty || manager.seen != manager.current.sources.size();
        manager.seen = 0;
        if (rebuild) manager.rebuild(player, false);
        else if (manager.current.value(STEP_HEIGHT) != 0 || manager.current.value(FLIGHT) != 0)
            manager.movement(player, false);
        if (!player.worldObj.isRemote && manager.current != PlayerEffectSnapshot.EMPTY) {
            if (player.ticksExisted % 100 == 0 && !rebuild) manager.refreshPotions(player);
            if (player.ticksExisted % 20 == 0 && !manager.current.food.isEmpty()) {
                long time = player.worldObj.getTotalWorldTime();
                for (PlayerEffectSnapshot.Food source : manager.current.food)
                    FoodEffects.apply(source, player.getFoodStats(), time);
            }
        }
    }

    private void rebuild(EntityPlayer player, boolean force) {
        dirty = false;
        IInventory inventory = BaublesApi.getBaubles(player);
        if (inventory == null) return;
        PlayerEffectSnapshot old = current;
        current = PlayerEffectSnapshot.collect(inventory);
        // An existing survival grant with no GTIT core is external. A restored vanilla capability,
        // on the other hand, can be the ring's own saved grant.
        if (!player.worldObj.isRemote && old.value(FLIGHT) == 0 && current.value(FLIGHT) != 0) {
            preserveFlight = !force && !player.capabilities.isCreativeMode
                && player.capabilities.allowFlying
                && !FlightSourceSupport.hasCore(inventory);
        }
        movement(player, old.value(FLIGHT) != 0 && current.value(FLIGHT) == 0);
        if (player.worldObj.isRemote) return;
        double health = current.value(MAX_HEALTH);
        if (force || old.value(MAX_HEALTH) != health) {
            float before = player.getMaxHealth();
            updateHealth(player.getEntityAttribute(SharedMonsterAttributes.maxHealth), health);
            float after = player.getMaxHealth();
            if (after < before && player.getHealth() > after) player.setHealth(after);
        }
        if (force || player.ticksExisted % 100 == 0 || !old.potions.equals(current.potions)) refreshPotions(player);
    }

    // Vanilla reads attributes before clamping saved health. Keep this UUID saved so relogs preserve extra hearts.
    static void updateHealth(IAttributeInstance health, double bonus) {
        AttributeModifier old = health.getModifier(HEALTH_ID);
        if (old != null) {
            if (old.getAmount() == bonus && old.getOperation() == 0 && old.isSaved()) return;
            health.removeModifier(old);
        }
        if (bonus > 0) health.applyModifier(new AttributeModifier(HEALTH_ID, "gtit.ironheart", bonus, 0));
    }

    private void movement(EntityPlayer player, boolean lostFlight) {
        float minimum = (float) current.value(STEP_HEIGHT);
        if (minimum > 0 || ownsStep) {
            float height = stepHeight(player.stepHeight, minimum);
            if (height != player.stepHeight) player.stepHeight = height;
        }
        if (player.worldObj.isRemote) return;
        if (lostFlight && !preserveFlight) FlightSourceSupport.onUnequipped(player, null);
        else if (current.value(FLIGHT) != 0 && !player.capabilities.allowFlying) {
            preserveFlight = false;
            player.capabilities.allowFlying = true;
            player.sendPlayerAbilities();
        }
    }

    float stepHeight(float actual, float minimum) {
        if (ownsStep && actual == appliedStep && actual == minimum) return actual;
        if (ownsStep && actual != appliedStep) ownsStep = false;
        float baseline = ownsStep ? previousStep : actual;
        ownsStep = baseline < minimum;
        previousStep = baseline;
        appliedStep = Math.max(minimum, baseline);
        return appliedStep;
    }

    private void refreshPotions(EntityPlayer player) {
        for (Map.Entry<Integer, Integer> effect : current.potions.entrySet()) {
            player.addPotionEffect(new PotionEffect(effect.getKey(), 600, effect.getValue() - 1));
        }
    }

    @Override
    public void init(Entity entity, World world) {}

    @Override
    public void saveNBTData(NBTTagCompound tag) {}

    @Override
    public void loadNBTData(NBTTagCompound tag) {}
}

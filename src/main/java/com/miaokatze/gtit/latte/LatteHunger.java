// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.lang.reflect.Field;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.world.World;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.cleanroommc.modularui.utils.item.CombinedInvWrapper;
import com.cleanroommc.modularui.utils.item.IItemHandlerModifiable;
import com.cleanroommc.modularui.utils.item.InvWrapper;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.miaokatze.gtit.latte.LatteChannel.Cue;

import cpw.mods.fml.relauncher.ReflectionHelper;
import gregtech.mixin.interfaces.accessors.PotionAccessor;

/** Hunger is measured in connected ticks. It never consumes player food without an explicit hand feeding. */
final class LatteHunger {

    static final int FULL = 20;
    static final int MAX_RESERVE = 4;
    static final int POINT = 6 * 60 * 20 * 16;
    static final int AUTO = 14;
    private int level = FULL;
    private int reserve;
    private int progress;
    private long nextBite;
    private int checked = -1;
    private int scanned = -1;
    private boolean insulated;

    int level() {
        return level;
    }

    int reserve() {
        return reserve;
    }

    static int room(int level, int reserve) {
        return FULL + MAX_RESERVE - level - reserve;
    }

    /** A full meter still has room for four points. Check before taking anything from the owner. */
    boolean sated() {
        return room(level, reserve) == 0;
    }

    void write(NBTTagCompound tag) {
        tag.setInteger("Hunger", level);
        tag.setInteger("HungerReserve", reserve);
        tag.setInteger("HungerProgress", progress);
    }

    void read(NBTTagCompound tag) {
        boolean saved = tag.hasKey("Hunger", 3);
        level = saved ? Math.max(0, Math.min(FULL, tag.getInteger("Hunger"))) : FULL;
        reserve = saved && level == FULL && tag.hasKey("HungerReserve", 3)
            ? Math.max(0, Math.min(MAX_RESERVE, tag.getInteger("HungerReserve")))
            : 0;
        progress = saved && level > 0 && tag.hasKey("HungerProgress", 3)
            ? Math.max(0, Math.min(POINT - 1, tag.getInteger("HungerProgress")))
            : 0;
        nextBite = 0;
        checked = scanned = -1;
    }

    boolean advance(boolean walking, boolean fighting, boolean flask) {
        if (level == 0) return false;
        int rate = 16 + (walking ? 4 : 0) + (fighting ? 8 : 0);
        progress += flask ? rate * 3 / 4 : rate;
        if (progress < POINT) return false;
        progress -= POINT;
        if (reserve > 0) reserve--;
        else if (--level == 0) progress = 0;
        return true;
    }

    void tick(LatteSession s, long time, boolean canEat) {
        if (s.body == null) return;
        boolean fighting = s.threat != null || s.growth.trial.busy();
        if (s.bond.stay && !s.bond.mounted && !fighting && !s.canManage()) return;
        LattePack pack = s.bond.pack;
        if (checked != pack.revision()) {
            checked = pack.revision();
            insulated = s.bond.charm(LatteCharm.Kind.FLASK);
        }
        if (level > 0) {
            if (advance(s.body.limbSwingAmount > 0.13F, fighting, insulated)) s.send(Cue.SYNC);
            if (!s.bond.ledger.isDirty()) s.bond.changed();
        }
        ItemStack serving = automaticMeal(
            pack,
            time,
            canEat && !fighting && level <= AUTO && !LatteContainer.holdingFromPack(s));
        if (serving != null) s.eat(serving, true);
    }

    ItemStack automaticMeal(LattePack pack, long time, boolean canEat) {
        if (level > AUTO || !canEat || time < nextBite || scanned == pack.revision()) return null;
        // A failed search is valid until the next real inventory change.
        scanned = pack.revision();
        nextBite = time + 20;
        return pack.takeFood();
    }

    void feed(LatteSession s, ItemStack serving, boolean automatic) {
        if (refill(serving, s.now())) s.bond.changed();
    }

    boolean refill(ItemStack serving, long time) {
        if (sated()) return false;
        int points = nutrition(serving, false);
        if (points <= 0) return false;
        int total = level + reserve + points;
        level = Math.min(FULL, total);
        reserve = Math.min(MAX_RESERVE, total - level);
        nextBite = time + 100;
        return true;
    }

    static boolean edible(ItemStack stack) {
        return nutrition(stack, false) > 0;
    }

    static int servingPoints(ItemStack stack) {
        return nutrition(stack, true);
    }

    static boolean safeServing(ItemStack stack) {
        return servingPoints(stack) > 0;
    }

    private static final class FoodHooks {

        static final Field POTION = ReflectionHelper.findField(ItemFood.class, "potionId", "field_77851_ca");
        // Unrecognized onEaten overrides may return special containers or leave the food intact.
        static final ClassValue<Boolean> CUSTOM_FINISH = new ClassValue<Boolean>() {

            @Override
            protected Boolean computeValue(Class<?> type) {
                for (String name : new String[] { "onEaten", "func_77654_b" }) {
                    try {
                        return type.getMethod(name, ItemStack.class, World.class, EntityPlayer.class)
                            .getDeclaringClass() != ItemFood.class;
                    } catch (NoSuchMethodException ignored) {}
                }
                return true;
            }
        };
    }

    private static boolean bowl(Item item) {
        return "minecraft:mushroom_stew".equals(Item.itemRegistry.getNameForObject(item))
            || "mods.natura.items.BerryMedley".equals(
                item.getClass()
                    .getName());
    }

    static boolean allowed(String id, int meta, boolean automatic) {
        if (id == null) return true;
        return switch (id) {
            case "minecraft:rotten_flesh", "minecraft:spider_eye", "minecraft:poisonous_potato", "minecraft:chicken" -> false;
            case "minecraft:fish" -> meta >= 0 && meta <= 2;
            case "minecraft:cooked_fished", "minecraft:cooked_fish" -> meta == 0 || meta == 1;
            case "minecraft:golden_apple", "minecraft:golden_carrot" -> !automatic;
            default -> true;
        };
    }

    /** Read native hunger only. Never run a player's consumption callback on behalf of an actor. */
    private static int nutrition(ItemStack stack, boolean automatic) {
        if (stack == null || stack.stackSize <= 0 || stack.getItem() == null) return 0;
        try {
            Item item = stack.getItem();
            int snack = LatteCafe.nutrition(stack);
            if (snack <= 0 && !(item instanceof ItemFood)) return 0;
            if (automatic && (stack.hasDisplayName() || stack.isItemEnchanted())) return 0;
            NBTTagCompound tag = stack.getTagCompound();
            if (tag != null && (LattePack.nested(tag, 0, false) || tag.hasKey("CustomPotionEffects"))) return 0;
            if (snack > 0) return Math.min(FULL, snack);
            ItemFood food = (ItemFood) item;
            if (item instanceof IFluidContainerItem || food.getItemUseAction(stack) != EnumAction.eat) return 0;
            String id = Item.itemRegistry.getNameForObject(item);
            if (!allowed(id, stack.getItemDamage(), automatic)) return 0;
            // Some modded foods apply status effects in onFoodEaten rather than ItemFood.setPotionEffect.
            switch (item.getClass()
                .getName()) {
                case "mods.natura.items.NetherFoodItem", "mods.natura.items.NetherBerryItem", "mods.natura.items.BowlStew", "com.science.gtnl.common.item.items.SuspiciousStew" -> {
                    return 0;
                }
            }
            if ((id == null || !id.startsWith("minecraft:")) && FoodHooks.CUSTOM_FINISH.get(item.getClass())
                && !bowl(item)
                && !item.hasContainerItem(stack)) return 0;
            int effect = FoodHooks.POTION.getInt(food);
            if (effect != 0 && (effect < 0 || effect >= Potion.potionTypes.length
                || !(Potion.potionTypes[effect] instanceof PotionAccessor potion)
                || potion.gt5u$isBadEffect())) return 0;
            return Math.max(0, Math.min(FULL, food.func_150905_g(stack)));
        } catch (IllegalAccessException | RuntimeException | LinkageError unsupported) {
            return 0;
        }
    }

    static boolean takeServing(EntityPlayerMP player, int mainSlot) {
        if (player == null || player.isDead
            || mainSlot < 0
            || mainSlot >= player.inventory.mainInventory.length
            || player.inventory.getItemStack() != null) return false;
        return take(
            new InvWrapper(player.inventory),
            mainSlot,
            0,
            LattePack.playerSlots(player.inventory),
            false,
            player.capabilities.isCreativeMode) != null;
    }

    /** Slot zero is the cursor copy. Only a leftover container may enter the main inventory. */
    static ItemStack takeCursor(InventoryPlayer inventory, boolean creative) {
        ItemStack held = inventory.getItemStack();
        if (!LatteHandOffer.ordinary(held)) return null;
        ItemStackHandler cursor = new ItemStackHandler(new ItemStack[] { held.copy() });
        CombinedInvWrapper slots = new CombinedInvWrapper(cursor, new InvWrapper(inventory));
        ItemStack serving = take(slots, 0, 0, 1 + LattePack.playerSlots(inventory), true, creative);
        if (serving != null && !creative) {
            ItemStack after = cursor.getStackInSlot(0);
            if (inventory.player != null && inventory.player.openContainer instanceof LatteContainer book
                && !book.served(held, after)) return null;
            inventory.setItemStack(after);
            inventory.markDirty();
        }
        return serving;
    }

    /** The return range is strictly main inventory or active cargo, never armor, offhand or hidden bag rows. */
    static ItemStack take(IItemHandlerModifiable items, int slot, int start, int end, boolean automatic,
        boolean creative) {
        ItemStack source = items.getStackInSlot(slot);
        if (source == null || source.stackSize <= 0
            || !(source.getItem() instanceof ItemFood || source.getItem() instanceof LatteCafe)
            || automatic && !LatteHandOffer.ordinary(source)
            || items.getSlotLimit(slot) == 0) return null;
        ItemStack serving = source.copy();
        serving.stackSize = 1;
        if (nutrition(serving, automatic) <= 0) return null;
        if (creative) return serving;
        ItemStack vessel;
        try {
            Item item = serving.getItem();
            ItemStack sample = serving.copy();
            if (item.hasContainerItem(sample)) {
                vessel = item.getContainerItem(sample);
                if (vessel == null || vessel.getItem() == null
                    || vessel.stackSize != 1
                    || vessel.getItem() == item
                    || !LattePack.cargo(vessel)) return null;
                vessel = vessel.copy();
            } else if (bowl(item)) {
                vessel = new ItemStack(Items.bowl);
            } else vessel = null;
        } catch (RuntimeException | LinkageError unsupported) {
            return null;
        }
        // A player explicitly feeding with the offhand may receive that single serving's bowl in the same hand.
        // Latte's automatic meals always return the vessel to cargo, leaving her equipment slot usable.
        if (vessel != null && source.stackSize == 1 && (!automatic || slot >= start && slot < end)) {
            items.setStackInSlot(slot, vessel);
            return serving;
        }
        if (vessel != null) {
            int target = -1;
            for (int i = start; i < end; i++) {
                if (i == slot || items.getSlotLimit(i) == 0 || items.insertItem(i, vessel, true) != null) continue;
                target = i;
                if (items.getStackInSlot(i) != null) break;
            }
            if (target < 0 || items.insertItem(target, vessel, false) != null) return null;
        }
        return items.extractItem(slot, 1, false);
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerBeacon;
import net.minecraft.inventory.ContainerBrewingStand;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerDispenser;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.inventory.ContainerHopper;
import net.minecraft.inventory.ContainerMerchant;
import net.minecraft.inventory.ContainerRepair;
import net.minecraft.inventory.ContainerWorkbench;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer;

import io.netty.buffer.ByteBuf;

/** A click describes the cursor the owner saw. Only the server's current cursor is ever consumed. */
public final class LatteHandOffer {

    public enum Result {
        OK,
        CHANGED,
        FAR,
        BUSY,
        FULL,
        SPACE,
        UNSAFE
    }

    private final int window, item, damage, count, tag;

    private LatteHandOffer(int window, int item, int damage, int count, int tag) {
        this.window = window;
        this.item = item;
        this.damage = damage;
        this.count = count;
        this.tag = tag;
    }

    public int windowId() {
        return window;
    }

    public static boolean supports(EntityPlayer player) {
        if (player == null || !player.isEntityAlive()) return false;
        Container open = player.openContainer;
        if (open == null) return false;
        if (open == player.inventoryContainer) return open.windowId == 0;
        if (open.windowId <= 0 || open.windowId > 255) return false;
        if (vanillaWindow(open.getClass())) return true;
        // The original GT machine framework owns a real Container and a stack of nested windows.
        // The client and server must both still be on its root, outside any phantom filter editor.
        if (open.getClass() == ModularUIContainer.class) {
            var context = ((ModularUIContainer) open).getContext();
            return !context.isClientOnly() && context.getPlayer() == player
                && context.getContainer() == open
                && context.hasWindows()
                && context.getCurrentWindow() == context.getMainWindow()
                && context.getMainWindow()
                    .isInitialized();
        }
        return open instanceof ModularContainer menu && !menu.isClientOnly()
            && menu.getPlayer() == player
            && menu.getSyncManager()
                .isOpen();
    }

    // A modded subclass can have virtual slots and a completely different layout.
    static boolean vanillaWindow(Class<?> type) {
        return type == ContainerChest.class || type == ContainerWorkbench.class
            || type == ContainerFurnace.class
            || type == ContainerBrewingStand.class
            || type == ContainerHopper.class
            || type == ContainerDispenser.class
            || type == ContainerEnchantment.class
            || type == ContainerRepair.class
            || type == ContainerBeacon.class
            || type == ContainerMerchant.class;
    }

    public static boolean isFood(ItemStack stack) {
        return LatteHunger.safeServing(stack) && ordinary(stack);
    }

    public static boolean accepts(ItemStack stack) {
        return isFood(stack) || toy(stack);
    }

    static boolean toy(ItemStack stack) {
        return stack != null && stack.stackSize > 0
            && stack.getItem() != null
            && LattePlay.accepts(stack)
            && ordinary(stack)
            && !stack.hasDisplayName()
            && !stack.isItemEnchanted()
            && LattePack.cargo(stack);
    }

    static boolean ordinary(ItemStack stack) {
        if (stack == null || stack.stackSize < 1 || stack.getItem() == null) return false;
        try {
            if (stack.stackSize > Math.min(64, stack.getMaxStackSize())) return false;
        } catch (RuntimeException | LinkageError unsupported) {
            return false;
        }
        NBTTagCompound data = stack.getTagCompound();
        return data == null || !data.hasKey("CustomPotionEffects") && !data.hasKey("AttributeModifiers")
            && !data.hasKey("StoredEnchantments")
            && !data.hasKey("BlockEntityTag")
            && !data.getCompoundTag("display")
                .hasKey("Lore");
    }

    // Detect stale clicks on a stack with changed tags. This is never a substitute for server-side eligibility.
    private static int stamp(ItemStack stack) {
        return stack.hasTagCompound() ? stack.getTagCompound()
            .hashCode() : 0;
    }

    public static LatteHandOffer capture(EntityPlayer player) {
        if (!supports(player)) return null;
        ItemStack stack = player.inventory.getItemStack();
        if (!accepts(stack)) return null;
        return snapshot(player.openContainer.windowId, stack);
    }

    static LatteHandOffer snapshot(int window, ItemStack stack) {
        return new LatteHandOffer(
            window,
            Item.getIdFromItem(stack.getItem()),
            stack.getItemDamage(),
            stack.stackSize,
            stamp(stack));
    }

    boolean matches(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && Item.getIdFromItem(stack.getItem()) == item
            && stack.getItemDamage() == damage
            && stack.stackSize == count
            && stamp(stack) == tag;
    }

    public void write(ByteBuf out) {
        out.writeInt(window)
            .writeInt(item)
            .writeInt(damage)
            .writeInt(count)
            .writeInt(tag);
    }

    public static LatteHandOffer read(ByteBuf in) {
        if (in.readableBytes() != 5 * Integer.BYTES) return null;
        int window = in.readInt(), item = in.readInt(), damage = in.readInt(), count = in.readInt(), tag = in.readInt();
        if (window < 0 || window > 255
            || item < 1
            || item > 65535
            || damage < 0
            || damage > 65535
            || count < 1
            || count > 64) return null;
        return new LatteHandOffer(window, item, damage, count, tag);
    }

    /** Called on the server thread after resolving the active owner, never in a Netty handler. */
    Result serve(LatteSession s) {
        EntityPlayerMP player = s.owner;
        if (LatteService.active(player) != s || !s.bond.owner.equals(player.getUniqueID())) return Result.CHANGED;
        Container open = player.openContainer;
        if (!supports(player) || open.windowId != window
            || !open.isPlayerNotUsingContainer(player)
            || !open.canInteractWith(player)
            || !s.bond.mounted && !(open instanceof LatteContainer)) return Result.CHANGED;
        if (!s.canManage()) return s.growth.trial.busy() || s.threat != null ? Result.BUSY : Result.FAR;
        if (s.body.pose() == LattePose.RESCUE) return Result.BUSY;
        ItemStack stack = player.inventory.getItemStack();
        if (!matches(stack)) return Result.CHANGED;
        boolean food = isFood(stack);
        if (!food && !toy(stack)) return Result.UNSAFE;
        if (!food) return s.actions.play(stack) ? Result.OK : Result.BUSY;
        if (!s.allowOffer()) return Result.BUSY;
        long time = s.now();
        if (time < s.bond.meal || s.bond.hunger.sated()) return Result.FULL;
        ItemStack serving = LatteHunger.takeCursor(player.inventory, player.capabilities.isCreativeMode);
        if (serving == null) return Result.SPACE;
        s.actions.finishMeal(time, serving);
        return Result.OK;
    }
}

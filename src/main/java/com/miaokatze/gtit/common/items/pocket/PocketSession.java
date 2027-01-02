// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

/** One backing store for the open container and all background operations. */
public interface PocketSession {

    UUID playerId();

    EntityPlayer player();

    /** The unique live host. Missing, detached and ambiguous carriers all return null. */
    ItemStack carrierStack();

    NBTTagCompound carrierTag();

    boolean isOpen();

    /** Main inventory and Baubles receive ticks, a cursor stack does not. */
    boolean isHeldByOwner();

    void markDirty();

    /** Writes are batched at server tick end. */
    void persistIdle();

    /** Publish before a save, transfer of ownership or detach. */
    void persistFinal();

    PocketCellBindings bindings();

    PocketFilterConfig filters();

    PocketEssenceStore essence();

    /** Negative values indicate that the driver needs to compare its input slots. */
    default long distillRevision() {
        return -1L;
    }

    ItemStack distillInputStack(int index);

    int distillInputSlots();

    void consumeOneDistillInput(int index);

    /** Store in the pocket and then the player's inventory. Never drop an automatic transfer. */
    int depositItem(ItemStack stack);

    int storageSlots();

    ItemStack storageStackAt(int slot);

    void setStorageStackAt(int slot, ItemStack stack);

    boolean isStorageGhostDeclared(int slot);

    int fluidBarRoom(int tank, FluidStack probe);

    int depositFluid(int tank, FluidStack fluid);

    long fluidBarRoomL(int tank, FluidStack probe);

    long depositFluidL(int tank, net.minecraftforge.fluids.Fluid fluid, long amount);

    long drainOwnTankL(int tank, long amount);

    boolean storageStackUpgraded();

    default int storageStackUpgradeCount() {
        return storageStackUpgraded() ? 1 : 0;
    }

    int fluidTankCount();

    FluidStack fluidInTank(int tank);

    int drainOwnTank(int tank, int milliBuckets);

    Map<String, Integer> essenceStock();

    int drainEssence(String tag, int points);
}

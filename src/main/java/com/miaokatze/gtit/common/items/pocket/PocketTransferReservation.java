// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.pocket;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

/**
 * One bounded transfer escrow, including previously committed but unplaced deliveries. Unknown target outcomes are
 * never automatically refunded or replayed.
 */
public final class PocketTransferReservation {

    static final String NBT_KEY = "gtitPocketOutgoingTransfer";
    final NBTTagCompound record;
    final ItemStack item;
    final FluidStack fluid;
    final String essenceTag;
    final int sourceSlot;
    final long offered;

    /** Keep every field, including extension metadata and the original transfer token. */
    private PocketTransferReservation(NBTTagCompound saved, ItemStack item, FluidStack fluid, String tag) {
        record = saved;
        this.item = item;
        this.fluid = fluid;
        this.essenceTag = tag;
        sourceSlot = saved.getInteger("sourceSlot");
        offered = saved.getLong("offered");
    }

    private PocketTransferReservation(String kind, int slot, long amount, ItemStack item, FluidStack fluid,
        String essenceTag, String destination) {
        this.record = new NBTTagCompound();
        record.setInteger("version", 1);
        record.setString(
            "token",
            UUID.randomUUID()
                .toString());
        record.setString("kind", kind);
        record.setString("state", "unknown");
        record.setString("destination", destination);
        record.setInteger("sourceSlot", slot);
        record.setLong("offered", amount);
        record.setLong("amount", amount);
        this.item = item;
        this.fluid = fluid;
        this.essenceTag = essenceTag;
        this.sourceSlot = slot;
        this.offered = amount;
        if (item != null) {
            ItemStack sample = item.copy();
            sample.stackSize = 1;
            record.setTag("item", sample.writeToNBT(new NBTTagCompound()));
        }
        if (fluid != null) {
            FluidStack sample = fluid.copy();
            sample.amount = 1;
            record.setTag("fluid", sample.writeToNBT(new NBTTagCompound()));
        }
        if (essenceTag != null) record.setString("essenceTag", essenceTag);
    }

    static PocketTransferReservation item(int slot, ItemStack item, int amount, String destination) {
        return new PocketTransferReservation("item", slot, amount, item.copy(), null, null, destination);
    }

    static PocketTransferReservation fluid(int slot, FluidStack fluid, long amount, String destination) {
        return new PocketTransferReservation("fluid", slot, amount, null, fluid.copy(), null, destination);
    }

    static PocketTransferReservation essence(String tag, int amount, String destination) {
        return new PocketTransferReservation("essence", -1, amount, null, null, tag, destination);
    }

    public String token() {
        return record.getString("token");
    }

    /** Only explicitly known returned resources may be released from escrow. */
    void knownRemainder(long amount) {
        if (!"unknown".equals(record.getString("state"))) throw new IllegalStateException("Receipt already settled");
        if (amount < 0 || amount > offered) throw new IllegalArgumentException("Invalid transfer remainder");
        record.setLong("amount", amount);
        record.setString("state", "refund");
    }

    static PocketTransferReservation knownRefund(NBTTagCompound saved) {
        try {
            if (saved.getInteger("version") != 1 || !"refund".equals(saved.getString("state"))
                || !saved.hasKey("amount", 4)
                || !saved.hasKey("offered", 4)) return null;
            long amount = saved.getLong("amount"), offered = saved.getLong("offered");
            if (amount < 0 || amount > offered || offered <= 0 || !saved.hasKey("sourceSlot", 3)) return null;
            UUID.fromString(saved.getString("token"));
            String kind = saved.getString("kind");
            if ("fluid".equals(kind)) {
                // Legacy tanks supported 16 billion mB. Do not truncate their escrow to the int head.
                if (offered > 16_000_000_000L) return null;
                FluidStack fluid = FluidStack.loadFluidStackFromNBT(saved.getCompoundTag("fluid"));
                return fluid == null ? null : new PocketTransferReservation(saved, null, fluid, null);
            }
            if (offered > Integer.MAX_VALUE) return null;
            if ("item".equals(kind)) {
                ItemStack item = ItemStack.loadItemStackFromNBT(saved.getCompoundTag("item"));
                return item == null ? null : new PocketTransferReservation(saved, item, null, null);
            }
            String tag = saved.getString("essenceTag");
            if ("essence".equals(kind) && !tag.isEmpty()) return new PocketTransferReservation(saved, null, null, tag);
            return null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }
}

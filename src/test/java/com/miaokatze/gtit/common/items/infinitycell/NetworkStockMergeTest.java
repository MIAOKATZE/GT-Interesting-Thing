// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.items.infinitycell;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtit.testutil.NativeAeTestBootstrap;
import com.miaokatze.gtit.testutil.SimpleAssert;

import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.Platform;
import appeng.util.inv.ItemListIgnoreCrafting;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import appeng.util.item.FluidList;
import appeng.util.item.HashBasedItemList;
import appeng.util.item.ItemList;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public final class NetworkStockMergeTest {

    private static IAEItemStack iron(long count) {
        return AEItemStack.create(new ItemStack(Items.iron_ingot))
            .setStackSize(count);
    }

    private static IAEFluidStack water(long count) {
        return AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1))
            .setStackSize(count);
    }

    public static void main(String[] args) throws Exception {
        if (NativeAeTestBootstrap.enter(NetworkStockMergeTest.class, args)) run();
    }

    static void run() {
        final HashBasedItemList current = new HashBasedItemList();
        current.add(iron(Long.MAX_VALUE - 1));
        final IAEItemStack exact = iron(1);
        SimpleAssert.that(
            exact == NetworkStockMerge.contribution(current, exact),
            "exactly representable contributions reuse the original stack");
        current.add(exact);

        final IAEItemStack incoming = iron(73);
        incoming.setCraftable(true)
            .setCountRequestable(7)
            .setCountRequestableCrafts(2);
        current.add(NetworkStockMerge.contribution(current, incoming));
        final IAEItemStack total = current.findPrecise(incoming);
        SimpleAssert.eq(Long.MAX_VALUE, total.getStackSize(), "native primitive stock saturates");
        SimpleAssert.eq(73L, incoming.getStackSize(), "source snapshot count is unchanged");
        SimpleAssert.that(total.isCraftable(), "crafting state merges after stock saturates");
        SimpleAssert.eq(7L, total.getCountRequestable(), "requestable amount still merges");
        SimpleAssert.eq(2L, total.getCountRequestableCrafts(), "requestable craft count still merges");

        final ItemListIgnoreCrafting<IAEItemStack> priority = new ItemListIgnoreCrafting<>(new HashBasedItemList());
        priority.add(total);
        priority.add(NetworkStockMerge.contribution(priority, incoming));
        SimpleAssert.eq(
            Long.MAX_VALUE,
            priority.findPrecise(incoming)
                .getStackSize(),
            "priority stock saturates");
        SimpleAssert.that(
            !priority.findPrecise(incoming)
                .isCraftable(),
            "priority list still excludes craftable state");

        final ItemList materialized = new ItemList();
        materialized.add(iron(12));
        materialized.add(NetworkStockMerge.contribution(materialized, total));
        SimpleAssert.eq(
            Long.MAX_VALUE,
            materialized.findPrecise(total)
                .getStackSize(),
            "materialized stock saturates");
        final IAEItemStack decrement = iron(-4);
        SimpleAssert.that(
            decrement == NetworkStockMerge.contribution(materialized, decrement),
            "signed decreases retain native semantics");

        final FluidList fluids = new FluidList();
        fluids.add(water(Long.MAX_VALUE - 8));
        final IAEFluidStack moreWater = water(9);
        fluids.add(NetworkStockMerge.contribution(fluids, moreWater));
        SimpleAssert.eq(
            Long.MAX_VALUE,
            fluids.findPrecise(moreWater)
                .getStackSize(),
            "fluid stock saturates");
        SimpleAssert.eq(9L, moreWater.getStackSize(), "source fluid snapshot remains intact");
        AEStackTypeRegistry.initNetworkIds();
        final ByteBuf packet = Unpooled.buffer();
        try {
            // PacketMEInventoryUpdate uses this codec for both initial listings and changed stacks.
            Platform.writeStackByte(total, packet);
            Platform.writeStackByte(iron(Long.MAX_VALUE - 4), packet);
            SimpleAssert.eq(
                Long.MAX_VALUE,
                Platform.readStackByte(packet)
                    .getStackSize(),
                "initial update count");
            SimpleAssert.eq(
                Long.MAX_VALUE - 4,
                Platform.readStackByte(packet)
                    .getStackSize(),
                "changed update count");
        } finally {
            packet.release();
        }
        System.out.println("NetworkStockMergeTest: PASS (native lists and ME terminal packet quantities)");
    }
}

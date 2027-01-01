// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.machine.v2;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;

import com.miaokatze.gtit.trade.v2.NekoBigItemStack;

import appeng.api.config.Actionable;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;

/** Count scans and extraction probes, independently of hardware or timing. */
public final class NekoMeTradeStockTest {

    private final List<IAEItemStack> stock = new ArrayList<>();
    private final MachineSource source = new MachineSource(null);
    private boolean allow = true;
    private int scans;
    private int probes;

    private static IAEItemStack entry(ItemStack stack) {
        return (IAEItemStack) Proxy.newProxyInstance(
            IAEItemStack.class.getClassLoader(),
            new Class<?>[] { IAEItemStack.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getItem":
                        return stack.getItem();
                    case "getItemStack":
                        check(stack.getItem() != Items.apple, "unrelated ME entries must not copy NBT");
                        return stack.copy();
                    case "getStackSize":
                        return (long) stack.stackSize;
                    case "copy":
                        return entry(stack.copy());
                    case "setStackSize":
                        stack.stackSize = ((Long) args[0]).intValue();
                        return proxy;
                    default:
                        throw new AssertionError(method);
                }
            });
    }

    @SuppressWarnings("unchecked")
    private IMEMonitor<IAEItemStack> monitor() {
        Object list = Proxy.newProxyInstance(
            IItemList.class.getClassLoader(),
            new Class<?>[] { IItemList.class },
            (proxy, method, args) -> {
                if (!"iterator".equals(method.getName())) throw new AssertionError(method);
                scans++;
                return stock.iterator();
            });
        return (IMEMonitor<IAEItemStack>) Proxy.newProxyInstance(
            IMEMonitor.class.getClassLoader(),
            new Class<?>[] { IMEMonitor.class },
            (proxy, method, args) -> {
                if ("getStorageList".equals(method.getName())) return list;
                if (!"extractItems".equals(method.getName())) throw new AssertionError(method);
                check(args[1] == Actionable.SIMULATE && args[2] == source, "simulate as the original hatch");
                probes++;
                return allow ? args[0] : null;
            });
    }

    public static void run() {
        new NekoMeTradeStockTest().verify();
    }

    private void verify() {
        OreDictionary.registerOre("gtitTradeProbe", new ItemStack(Items.dye, 1, OreDictionary.WILDCARD_VALUE));
        OreDictionary.registerOre("gtitTradeProbe", new ItemStack(Items.gold_ingot));
        ItemStack tagged = new ItemStack(Items.dye, 5, 2);
        tagged.stackTagCompound = new NBTTagCompound();
        tagged.stackTagCompound.setString("owner", "test");
        stock.add(entry(tagged));
        stock.addAll(Collections.nCopies(4096, entry(new ItemStack(Items.apple))));
        stock.add(entry(new ItemStack(Items.gold_ingot, 3)));
        stock.add(entry(new ItemStack(Items.dye, 7, 2)));
        NekoBigItemStack dye = new NekoBigItemStack(new ItemStack(Items.dye, 1, 2));
        NekoBigItemStack ore = new NekoBigItemStack(1, "gtitTradeProbe", new ItemStack(Items.iron_ingot));
        ore.getAlternatives()
            .add(dye);
        List<NekoBigItemStack> prices = Arrays.asList(ore, dye);
        IMEMonitor<IAEItemStack> network = monitor();
        NekoMeTradeStock preview = new NekoMeTradeStock(network);
        for (int row = 0; row < 1024; row++) {
            List<ItemStack> items = preview.preview(prices, false, source);
            check(
                items.size() == 3 && items.get(0).stackSize == 5
                    && items.get(1).stackSize == 3
                    && items.get(2).stackSize == 7,
                "wildcard and overlapping options keep AE order and count each variant once");
        }
        check(scans == 1 && probes == 3, "one storage pass and one simulation per distinct candidate per preview");
        check(
            preview.preview(Collections.singletonList(dye), true, source)
                .size() == 1,
            "strict NBT excludes tagged alternatives");
        allow = false;
        check(
            NekoMeTradeStock.live(network, prices, false, source)
                .isEmpty(),
            "payment sees revoked extraction");
        check(scans == 2 && probes == 6, "payment rechecks the monitor independently");
        stock.clear();
        check(
            new NekoMeTradeStock(network).preview(prices, false, source)
                .isEmpty(),
            "next refresh sees new stock");
        check(scans == 3 && probes == 6, "empty networks need no simulation");
    }
}

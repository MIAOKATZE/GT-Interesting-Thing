// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.register;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.common.blocks.BlockNekoVendingCasing;
import com.miaokatze.gtit.latte.BattlefieldMarker;
import com.miaokatze.gtit.latte.CatBox;

import cpw.mods.fml.common.registry.GameRegistry;

/** Registration of GTIT's own multiblock casings during pre-init. */
public final class BlockRegistrar {

    public static BlockNekoVendingCasing nekoVendingCasing;

    public static CatBox latteBox;
    public static BattlefieldMarker battlefield;

    private BlockRegistrar() {}

    public static void init() {
        latteBox = new CatBox();
        GameRegistry.registerBlock(latteBox, CatBox.Parcel.class, "latte_box");
        GTITItemList.LatteBox.set(new ItemStack(latteBox));
        CreativeTabManager.addItemToTab(GTITItemList.LatteBox.get(1));
        battlefield = new BattlefieldMarker();
        GameRegistry.registerBlock(battlefield, (Class<? extends net.minecraft.item.ItemBlock>) null, "latte_bogu");
        nekoVendingCasing = new BlockNekoVendingCasing();
        GTITItemList.NekoVendingCasing.set(new ItemStack(nekoVendingCasing, 1, 0));
        CreativeTabManager.addItemToTab(GTITItemList.NekoVendingCasing.get(1));
    }
}

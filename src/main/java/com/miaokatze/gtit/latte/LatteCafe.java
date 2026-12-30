// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.List;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Ingredients and companion snacks. None are player food or growth supplies. */
public final class LatteCafe extends Item {

    public enum Kind {

        ROAST(GTITItemList.LatteRoast, 0),
        CREAM(GTITItemList.LatteCream, 0),
        DRIED(GTITItemList.LatteDried, 4),
        FILLET(GTITItemList.LatteFillet, 5),
        CUSTARD(GTITItemList.LatteCustard, 6),
        ROLL(GTITItemList.LatteRoll, 7),
        ONIGIRI(GTITItemList.LatteOnigiri, 8),
        WAFER(GTITItemList.LatteWafer, 3);

        private final GTITItemList entry;
        private final int nutrition;

        Kind(GTITItemList entry, int nutrition) {
            this.entry = entry;
            this.nutrition = nutrition;
        }

        public int nutrition() {
            return nutrition;
        }

        public String id() {
            return "latte_" + name().toLowerCase(Locale.ROOT);
        }
    }

    private final Kind kind;

    public LatteCafe(Kind kind) {
        this.kind = kind;
        setUnlocalizedName(kind.id());
        setTextureName("gtit:latte/" + kind.id());
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
    }

    public static Item item(Kind kind) {
        return kind != null && kind.entry.hasBeenSet() ? kind.entry.getItem() : null;
    }

    public static Kind kind(ItemStack stack) {
        return stack != null && stack.getItem() instanceof LatteCafe cafe ? cafe.kind : null;
    }

    public static int nutrition(ItemStack stack) {
        Kind kind = kind(stack);
        return kind == null || stack.stackSize <= 0 ? 0 : kind.nutrition();
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:" + kind.id());
    }
}

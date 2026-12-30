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

public final class LatteSupply extends Item {

    static final int PROTECTED = -2;

    public enum Kind {

        COOKIE(GTITItemList.LatteCookie),
        TREAT(GTITItemList.LatteTreat),
        PACK(GTITItemList.LattePack),
        FRAME(GTITItemList.LatteFrame),
        SENTINEL(GTITItemList.LatteSentinel);

        private final GTITItemList entry;

        Kind(GTITItemList entry) {
            this.entry = entry;
        }

        public String id() {
            return "latte_" + name().toLowerCase(Locale.ROOT);
        }
    }

    private final Kind kind;

    public LatteSupply(Kind kind) {
        this.kind = kind;
        setUnlocalizedName(kind.id());
        setTextureName("gtit:latte/" + kind.id());
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(kind == Kind.COOKIE || kind == Kind.TREAT ? 64 : 1);
    }

    static int find(EntityPlayer player, Kind ingredient) {
        int missing = -1;
        for (int i = 0, end = LattePack.playerSlots(player.inventory); i < end; i++) {
            ItemStack stack = player.inventory.mainInventory[i];
            if (stack == null || stack.stackSize <= 0 || kind(stack) != ingredient) continue;
            if (LatteHandOffer.ordinary(stack) && !stack.hasDisplayName()
                && !stack.isItemEnchanted()
                && LattePack.cargo(stack)) return i;
            missing = PROTECTED;
        }
        return missing;
    }

    public static Item item(Kind kind) {
        return kind != null && kind.entry.hasBeenSet() ? kind.entry.getItem() : null;
    }

    public static Kind kind(ItemStack stack) {
        return stack != null && stack.getItem() instanceof LatteSupply supply ? supply.kind : null;
    }

    /** Only these exact item names were retired from the early companion builds. */
    public static boolean retired(String registryName) {
        return "gtit:latte_striker".equals(registryName) || "gtit:latte_relic".equals(registryName)
            || "gtit:latte_hourglass".equals(registryName);
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:" + kind.id());
    }
}

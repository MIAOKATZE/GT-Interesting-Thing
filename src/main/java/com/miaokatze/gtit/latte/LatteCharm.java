// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.List;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class LatteCharm extends Item {

    public enum Kind {

        BELL,
        RIBBON,
        STAR,
        MAGNET,
        PLUME,
        KNOT,
        BASKET,
        DEW,
        PEARL,
        LENS,
        CLOVER,
        SCARF,
        MAPLE,
        POUCH,
        HONEY,
        BREWER,
        GRINDER,
        FROTHER,
        FLASK,
        PRESERVE,
        RESERVE;

        public String id() {
            return "latte_" + name().toLowerCase(Locale.ROOT);
        }
    }

    final Kind kind;

    public LatteCharm(Kind kind) {
        this.kind = kind;
        setUnlocalizedName(kind.id());
        setTextureName("gtit:latte/" + kind.id());
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(1);
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
        AuthoredTooltips.append(stack, tooltip, "gtit:" + kind.id());
    }
}

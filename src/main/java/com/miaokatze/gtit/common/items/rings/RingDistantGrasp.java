// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;
import static com.miaokatze.gtit.common.effect.RingDefinition.Kind.*;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public class RingDistantGrasp extends BaseRing {

    public static final double REACH_BONUS_PER_RING = 2.0;

    public RingDistantGrasp() {
        super("ring_distant_grasp", effect(REACH, REACH_BONUS_PER_RING));
    }

    @Override
    protected void addStackableInfo(ItemStack stack, EntityPlayer player, List tooltip) {
        int count = countEquippedRings(player, RingDistantGrasp.class);
        if (count > 0) {
            tooltip.add(
                EnumChatFormatting.AQUA + "+"
                    + (count * (int) REACH_BONUS_PER_RING)
                    + " "
                    + StatCollector.translateToLocal("gtit.tooltip.reach_distance"));
        }
    }
}

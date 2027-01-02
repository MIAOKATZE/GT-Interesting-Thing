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
public class RingIronheart extends BaseRing {

    private static final double HEALTH_BONUS_PER_RING = 20.0;

    public RingIronheart() {
        super("ring_ironheart", effect(MAX_HEALTH, HEALTH_BONUS_PER_RING));
    }

    @Override
    protected void addStackableInfo(ItemStack stack, EntityPlayer player, List tooltip) {
        int count = countEquippedRings(player, RingIronheart.class);
        if (count > 0) {
            tooltip.add(
                EnumChatFormatting.AQUA + "+"
                    + (count * (int) HEALTH_BONUS_PER_RING)
                    + " "
                    + StatCollector.translateToLocal("gtit.tooltip.max_health"));
        }
    }
}

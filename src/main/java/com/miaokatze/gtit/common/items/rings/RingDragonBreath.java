// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;

import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;

import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public class RingDragonBreath extends BaseRing {

    public RingDragonBreath() {
        super(
            "ring_dragon_breath",
            potion(Potion.fireResistance, 1),
            potion(Potion.nightVision, 1),
            potion(Potion.regeneration, 1),
            potion(Potion.resistance, 1));
    }

    @Override
    public boolean hasEffect(ItemStack stack, int pass) {
        return true;
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;

import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;

import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public class RingMountainbreaker extends BaseRing {

    public RingMountainbreaker() {
        super("ring_mountainbreaker", potion(Potion.damageBoost, 2), potion(Potion.digSpeed, 2));
    }

    @Override
    public boolean hasEffect(ItemStack stack, int pass) {
        return true;
    }
}

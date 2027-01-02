// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;
import static com.miaokatze.gtit.common.effect.RingDefinition.Kind.*;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public class RingWindrider extends BaseRing {

    public RingWindrider() {
        super("ring_windrider", effect(FLIGHT, 1));
    }

    @Override
    public boolean hasEffect(ItemStack stack, int pass) {
        return true;
    }
}

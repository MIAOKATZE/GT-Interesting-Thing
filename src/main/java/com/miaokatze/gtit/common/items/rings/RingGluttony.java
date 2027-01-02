// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.rings;

import static com.miaokatze.gtit.common.effect.RingDefinition.*;
import static com.miaokatze.gtit.common.effect.RingDefinition.Kind.*;

import cpw.mods.fml.common.Optional;

@Optional.Interface(iface = "baubles.api.IBauble", modid = "Baubles")
public class RingGluttony extends BaseRing {

    public RingGluttony() {
        super("ring_gluttony", effect(FOOD_RECOVERY, 1), effect(EMERGENCY_FOOD, 5));
    }
}

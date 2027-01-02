// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.effect;

import net.minecraft.item.ItemStack;

/** A worn stack supplies immutable definitions. Mutable state (e.g. cooldowns) belongs to the stack. */
public interface PlayerEffectSource {

    RingDefinition effects(ItemStack stack);
}

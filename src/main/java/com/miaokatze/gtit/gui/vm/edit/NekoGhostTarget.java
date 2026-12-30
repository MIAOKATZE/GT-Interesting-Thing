// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.vm.edit;

import net.minecraft.item.ItemStack;

/** Explicit allow-list for catalog copies. Implementations must only edit a draft, never inventory/cursor items. */
public interface NekoGhostTarget {

    boolean acceptNeiGhost(ItemStack stack, int button);
}

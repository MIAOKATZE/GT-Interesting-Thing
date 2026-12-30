// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.item.ItemStack;

/** Open-container effects of a validated action; authoritative storage belongs to the runtime. */
interface NekoPocketActionView {

    boolean isCurrent();

    void report(String key, int moved, int refused);

    default void report(String key, int moved) {
        report(key, moved, 0);
    }

    void refreshGhosts();

    void magnetChanged();

    void giveAway(ItemStack stack);

    ItemStack cursor();

    void setCursor(ItemStack stack);
}

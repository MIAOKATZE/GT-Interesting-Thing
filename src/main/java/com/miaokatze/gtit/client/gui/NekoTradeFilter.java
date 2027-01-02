// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.gui;

import java.util.Locale;

/** Client-only view over the server's row result. Match the enabled state of the redeem button. */
public enum NekoTradeFilter {

    ALL(-1),
    UNLOCKED(-1),
    READY(0),
    COOLDOWN(1),
    LOCKED(3),
    MISSING(2),
    UNAVAILABLE(4);

    final int rank;

    NekoTradeFilter(int rank) {
        this.rank = rank;
    }

    public static NekoTradeFilter state(NekoTradeItemDisplay display) {
        if (display.isOffMarket() || display.isOneTimeRedeemed()) return UNAVAILABLE;
        if (display.isBqLocked()) return LOCKED;
        if (display.getCooldownRemaining() > 0) return COOLDOWN;
        if (display.isTradeable()) return READY;
        return MISSING;
    }

    public boolean accepts(NekoTradeItemDisplay display) {
        if (this == ALL) return true;
        if (this == UNLOCKED) return !display.isBqLocked() && state(display) != UNAVAILABLE;
        return this == state(display);
    }

    public String label() {
        return NekoVendingTheme.text("filter_" + name().toLowerCase(Locale.ROOT));
    }

    public NekoTradeFilter step(int direction) {
        NekoTradeFilter[] filters = values();
        return filters[Math.floorMod(ordinal() + direction, filters.length)];
    }
}

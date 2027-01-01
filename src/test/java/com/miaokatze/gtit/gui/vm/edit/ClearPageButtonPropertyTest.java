// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.gui.vm.edit.ClearPageButton.Confirmation;

class ClearPageButtonPropertyTest {

    @Property
    void onlyTwoDeliberateClicksOnTheSameRevisionCanClear(@ForAll long start,
        @ForAll @LongRange(min = 0, max = 6000) long millis, @ForAll boolean samePage, @ForAll boolean sameVersion) {
        Confirmation confirmation = new Confirmation();
        assertFalse(confirmation.tap("A", 1, start));
        long now = start + millis * 1_000_000;
        boolean confirmed = confirmation.tap(samePage ? "A" : "B", sameVersion ? 1 : 2, now);
        assertEquals(samePage && sameVersion && millis >= 450 && millis < 5000, confirmed);
        if (confirmed) assertFalse(confirmation.pending(now));
    }

    @Test
    void cancellationAndChangingPagesDiscardTheOldConfirmation() {
        Confirmation confirmation = new Confirmation();
        long second = 1_000_000_000L;
        assertFalse(confirmation.tap("A", 1, 0));
        confirmation.cancel();
        assertFalse(confirmation.tap("A", 1, second));
        assertFalse(confirmation.tap("B", 1, second * 2));
        assertFalse(confirmation.tap("B", 2, second * 3));
        assertTrue(confirmation.tap("B", 2, second * 4));
        assertFalse(confirmation.tap("B", 2, second * 5));
        assertFalse(confirmation.tap("B", null, second * 6));
        assertFalse(confirmation.pending(second * 6));
    }
}

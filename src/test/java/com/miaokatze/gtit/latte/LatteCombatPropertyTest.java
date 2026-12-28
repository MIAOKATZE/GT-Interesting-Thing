// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

class LatteCombatPropertyTest {

    @Test
    void everySkillPointPreservesAttackOrderAndGradualRecovery() {
        for (int skill = 0; skill <= 100; skill++) {
            int fast = LatteCombat.interval(Form.SOLDIER, skill);
            int normal = LatteCombat.interval(Form.COMPANION, skill);
            int young = LatteCombat.interval(Form.KITTEN, skill);
            assertTrue(10 <= fast && fast <= 12 && fast < normal && normal < young && young <= 24);
            for (Form form : Form.values()) {
                int step = LatteCombat.interval(form, skill - 1) - LatteCombat.interval(form, skill);
                assertTrue(step == 0 || step == 1);
            }
            assertEquals(40 - skill / 5, LatteCombat.retreat(skill));
        }
        assertEquals(10, LatteCombat.interval(Form.SOLDIER, 100));
        assertEquals(4, LatteCombat.leash(Form.KITTEN));
        assertEquals(8, LatteCombat.leash(Form.COMPANION));
    }
}

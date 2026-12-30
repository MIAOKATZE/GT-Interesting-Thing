// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

class LatteCombatPropertyTest {

    private static LatteSession fighting() {
        LatteLedger.Bond bond = new LatteLedger("combat").adopt(UUID.randomUUID());
        LatteSession s = new LatteSession(allocate(EntityPlayerMP.class), bond);
        s.threat = allocate(EntityZombie.class);
        return s;
    }

    @Property(tries = 210)
    void onlyHeavyImpactsRetreatAndRepeatedHitsNeverExtendIt(@ForAll @IntRange(min = 0, max = 100) int guard,
        @ForAll boolean scarf) {
        LatteSession s = fighting();
        s.growth.guard = guard;
        if (scarf) s.bond.pack.set(LattePack.CHARM, new ItemStack(new LatteCharm(LatteCharm.Kind.SCARF)));
        int ticks = LatteCombat.retreat(guard);
        int end = 100 + (scarf ? (ticks + 1) / 2 : ticks);
        s.combat.injured(Math.nextDown(8F), 99);
        assertFalse(s.combat.retreating(99));
        s.combat.injured(8, 100);
        s.combat.injured(12, 108);
        assertTrue(s.combat.retreating(end - 1));
        assertFalse(s.combat.retreating(end));
        assertTrue(s.combat.due(end));
        s.combat.injured(Float.MAX_VALUE, 299);
        assertFalse(s.combat.retreating(299));
        s.combat.injured(8, 300);
        assertTrue(s.combat.retreating(300));
    }

    @Test
    void cloverPreventsExactlyOneEligibleRetreatWhileWornWithinThirtySeconds() {
        LatteSession s = fighting();
        ItemStack clip = new ItemStack(new LatteCharm(LatteCharm.Kind.CLOVER));
        s.bond.pack.set(LattePack.CHARM, clip);
        s.combat.comfort(100);
        s.combat.injured(7, 120);
        s.combat.injured(8, 600);
        assertFalse(s.combat.retreating(600));
        s.combat.injured(8, 699);
        assertTrue(s.combat.retreating(699));
        s.combat.comfort(700);
        s.combat.injured(8, 1300);
        assertTrue(s.combat.retreating(1300));
        s.combat.comfort(1301);
        s.bond.pack.set(LattePack.CHARM, null);
        s.combat.injured(8, 1500);
        assertTrue(s.combat.retreating(1500));
    }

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

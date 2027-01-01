// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteActionGate.Decision;
import com.miaokatze.gtit.latte.LatteChannel.Action;

class LatteActionGatePropertyTest {

    @Test
    void duringDeliveryCommandsRemainAvailableButCostlyChangesWait() {
        for (Action action : new Action[] { Action.FOLLOW, Action.RECALL, Action.STAY, Action.OPEN, Action.CAMERA,
            Action.MOUNT, Action.WARD, Action.WITHDRAW }) {
            assertTrue(LatteSession.duringHandoff(action), action.name());
        }
        for (Action action : new Action[] { Action.CLUE, Action.EQUIP, Action.HELMET, Action.GROW, Action.SOLDIER,
            Action.PIN_SOLDIER, Action.UNPIN, Action.DUET, Action.FEED, Action.PET, Action.TALK }) {
            assertFalse(LatteSession.duringHandoff(action), action.name());
        }
    }

    @Test
    void wardUsesOneByteWithoutChangingEarlierJournalPackets() {
        assertEquals(41, Action.WARD.ordinal());
        for (Action action : Action.values()) {
            boolean withPage = action == Action.SAVE_PAGE || action == Action.REMOVE_PAGE
                || action == Action.ACCEPT
                || action == Action.LATER
                || action == Action.SKIP;
            assertEquals(withPage, action.journal(), action.name());
        }
    }

    @Test
    void distinctClicksCanArriveTogetherAndIdleTimeRefillsTheBurst() {
        LatteActionGate gate = new LatteActionGate();
        for (long tick : new long[] { 0, 200 }) {
            assertEquals(Decision.ALLOW, gate.check(Action.OPEN, tick));
            assertEquals(Decision.ALLOW, gate.check(Action.PET, tick));
            assertEquals(Decision.ALLOW, gate.check(Action.FEED, tick));
            assertEquals(Decision.WARN, gate.check(Action.VOICE, tick));
            assertEquals(Decision.DROP, gate.check(Action.VOICE, tick + 2));
            assertEquals(Decision.ALLOW, gate.check(Action.VOICE, tick + 3));
        }
    }

    @Test
    void repeatedClicksCannotDelayOtherActionsOrOtherOwners() {
        LatteActionGate gate = new LatteActionGate();
        assertEquals(Decision.ALLOW, gate.check(Action.PET, 0));
        assertEquals(Decision.WARN, gate.check(Action.PET, 1));
        assertEquals(Decision.DROP, gate.check(Action.PET, 2));
        assertEquals(Decision.ALLOW, new LatteActionGate().check(Action.PET, 2));
        assertEquals(Decision.ALLOW, gate.check(Action.FEED, 2));
        assertEquals(Decision.ALLOW, gate.check(Action.FOLLOW, 2));
        assertEquals(Decision.ALLOW, gate.check(Action.PET, 3));
    }

    @Test
    void alternatingActionsAndWarningsRemainBounded() {
        LatteActionGate gate = new LatteActionGate();
        Action[] actions = { Action.PET, Action.FEED, Action.VOICE, Action.WAVE, Action.STAY };
        long start = Integer.MAX_VALUE - 1L;
        int accepted = 0;
        int warnings = 0;
        for (int tick = 0; tick < 120; tick++) {
            for (Action action : actions) {
                switch (gate.check(action, start + tick)) {
                    case ALLOW -> accepted++;
                    case WARN -> warnings++;
                    case DROP -> {}
                }
            }
            assertEquals(3 + tick / 3, accepted);
            assertEquals(1 + tick / 40, warnings);
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.Topic;

class LatteConversationPropertyTest {

    @Test
    void oneSoftInvitationPerOccasionWithIndependentGlobalAndPerTopicLimits() {
        LatteConversation chat = new LatteConversation();
        assertTrue(chat.remember(Topic.CRAFT, 0));
        assertFalse(chat.offer(9));
        assertTrue(chat.offer(10));
        assertEquals(Topic.CRAFT, chat.invitation(11));
        assertFalse(chat.remember(Topic.SMELT, 12));
        assertFalse(chat.offer(14));
        assertEquals(Topic.CRAFT, chat.take(15, LattePose.NAP, true, false));
        assertEquals(Topic.NONE, chat.invitation(16));
        assertTrue(chat.remember(Topic.WAKE, 11999));
        assertFalse(chat.offer(12009));
        assertFalse(chat.offer(12010));
        assertTrue(chat.remember(Topic.CATCH, 12010));
        assertTrue(chat.offer(12020));
        assertEquals(Topic.NONE, chat.invitation(13210));
        chat.remember(Topic.CRAFT, 24020);
        assertFalse(chat.offer(24030));
        chat.remember(Topic.CRAFT, 36000);
        assertTrue(chat.offer(36010));
        chat.notice(Cue.WORRY, 36011);
        assertEquals(Topic.NONE, chat.invitation(36011));
        assertEquals(Topic.WORRY, chat.take(36011, LattePose.IDLE, true, false));
    }

    @Test
    void aLateWindowCloseDoesNotResurrectAStaleInvitation() {
        for (Topic topic : Topic.values()) {
            LatteConversation chat = new LatteConversation();
            chat.remember(topic, 0);
            assertEquals(LatteConversation.occasion(topic), chat.waiting(0));
            assertFalse(chat.waiting(2400));
            assertFalse(chat.offer(2400));
            assertEquals(Topic.NONE, chat.invitation(2400));
            if (LatteConversation.occasion(topic)) {
                assertNotEquals(LattePose.TALK, LattePose.reply(topic));
                assertTrue(
                    LattePose.reply(topic)
                        .seatedVariant()
                        .seated());
            }
        }
    }

    @Property(tries = 80)
    void aSingleObservationCannotTurnIntoAnUnsolicitedConversation(@ForAll Topic topic,
        @ForAll @IntRange(min = 0, max = 499) int age) {
        LatteConversation chat = new LatteConversation();
        chat.remember(topic, 10);
        chat.notice(Cue.SYNC, 20);
        assertEquals(topic, chat.take(10 + age, LattePose.IDLE, true, false));
        assertEquals(Topic.NONE, chat.take(11 + age, LattePose.IDLE, true, false));
    }

    @Test
    void aRecentRescueOrScareTakesPriorityButDoesNotStick() {
        LatteConversation chat = new LatteConversation();
        chat.notice(Cue.GROW, 1);
        chat.notice(Cue.FEED, 2);
        chat.notice(Cue.WORRY, 3);
        chat.notice(Cue.PET, 4);
        assertEquals(Topic.WORRY, chat.take(5, LattePose.DOZE, true, true));
        chat.notice(Cue.RESCUE, 6);
        chat.notice(Cue.WORRY, 7);
        chat.notice(Cue.GROW, 8);
        assertEquals(Topic.RESCUE, chat.take(9, LattePose.NAP, true, true));
        assertEquals(Topic.FLOAT, chat.take(10, LattePose.FISH, true, true));
        assertTrue(LatteConversation.free(LattePose.WATCH_FLOAT));
        assertEquals(Topic.FLOAT, chat.take(10, LattePose.WATCH_FLOAT, true, true));
        assertEquals(Topic.SLEEP, chat.take(11, LattePose.NAP, true, false));
        chat.notice(Cue.RESCUE, 12);
        assertEquals(Topic.NONE, chat.take(2412, LattePose.IDLE, true, false));
        chat.notice(Cue.PET, 2500);
        assertEquals(Topic.NONE, chat.take(3000, LattePose.IDLE, true, false));
        chat.notice(Cue.PET, 3001);
        assertEquals(Topic.NONE, chat.take(2, LattePose.IDLE, true, false));
    }

    @Test
    void onlyARealReturnToAWaitingPartnerCanPromptAWelcome() {
        LatteConversation chat = new LatteConversation();
        assertFalse(chat.distance(false, false, 0));
        assertFalse(chat.distance(true, true, 6000));
        assertFalse(chat.distance(false, true, 6001));
        assertFalse(chat.distance(true, true, 7200));
        assertFalse(chat.distance(false, true, 7201));
        assertTrue(chat.distance(true, true, 8401));
        assertEquals(Topic.HOME, chat.take(8402, LattePose.SEATED, true, false));
        assertFalse(chat.distance(false, true, 8403));
        assertFalse(chat.distance(true, true, 9700));
        assertFalse(chat.distance(false, true, 9701));
        assertTrue(chat.distance(true, true, 14401));
        assertEquals(Topic.NONE, chat.take(14402, LattePose.IDLE, false, false));
    }

    @Test
    void aBusyPoseDoesNotSpendTheNextReplyAndRepeatedClicksNeverQueueOne() {
        LatteConversation chat = new LatteConversation();
        for (LattePose pose : new LattePose[] { LattePose.RESCUE, LattePose.ATTACK, LattePose.EAT, LattePose.SIT,
            LattePose.SERVE_SEATED, LattePose.TEASE_SEATED, LattePose.HELLO, LattePose.RISE })
            assertFalse(chat.begin(pose, 500));
        assertTrue(chat.begin(LattePose.NAP, 500));
        for (int i = 0; i < 100; i++) {
            assertEquals(100 - i, chat.delay(500 + i));
            assertFalse(chat.begin(LattePose.IDLE, 500 + i));
        }
        assertTrue(chat.begin(LattePose.SEATED, 600));
    }

    @Property(tries = 60)
    void onlyServerFishingStatisticsProveALanding(@ForAll @IntRange(min = 0, max = 1000000) int n) {
        assertEquals(Topic.NONE, LatteFishing.catchType(n, n, n, n, n, n));
        assertEquals(Topic.NONE, LatteFishing.catchType(-1, n, -1, n, -1, n));
        assertEquals(Topic.CATCH, LatteFishing.catchType(n, n + 1, n, n, n, n));
        assertEquals(Topic.FIND, LatteFishing.catchType(n, n, n, n + 1, n, n));
        assertEquals(Topic.FIND, LatteFishing.catchType(n, n, n, n, n, n + 1));
    }
}

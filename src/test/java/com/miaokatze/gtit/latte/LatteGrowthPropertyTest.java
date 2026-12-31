// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LatteGrowth.CATCH;
import static com.miaokatze.gtit.latte.LatteGrowth.COFFEE;
import static com.miaokatze.gtit.latte.LatteGrowth.CRAFT;
import static com.miaokatze.gtit.latte.LatteGrowth.Form.*;
import static com.miaokatze.gtit.latte.LatteGrowth.HELP;
import static com.miaokatze.gtit.latte.LatteGrowth.HOME;
import static com.miaokatze.gtit.latte.LatteGrowth.JOURNEY;
import static com.miaokatze.gtit.latte.LatteGrowth.MEAL;
import static com.miaokatze.gtit.latte.LatteGrowth.PET;
import static com.miaokatze.gtit.latte.LatteGrowth.PLAY;
import static com.miaokatze.gtit.latte.LatteGrowth.REPLY;
import static com.miaokatze.gtit.latte.LatteGrowth.Trial.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteGrowth.Form;

class LatteGrowthPropertyTest {

    private static LatteGrowth trained(int affection) {
        LatteGrowth g = new LatteGrowth();
        g.experience = 100;
        assertTrue(g.change(COMPANION));
        g.experience = 100;
        assertTrue(g.change(SOLDIER));
        g.bond = affection;
        return g;
    }

    @Property
    void firstAdvancesSpendGrowthAndNeverRequireOrResetBond(@ForAll @IntRange(min = 0, max = 200) int bond) {
        LatteGrowth g = new LatteGrowth();
        assertEquals(50, g.bond());
        g.bond = bond;
        g.experience = 99;
        assertFalse(g.change(COMPANION));
        g.experience = 100;
        assertFalse(g.change(SOLDIER));
        assertTrue(g.change(COMPANION));
        assertEquals(0, g.experience);
        assertEquals(bond, g.bond());
        assertFalse(g.change(KITTEN));
        g.experience = 99;
        assertFalse(g.change(SOLDIER));
        g.experience = 100;
        assertTrue(g.change(SOLDIER));
        assertEquals(0, g.experience);
        assertEquals(bond, g.bond());
        assertFalse(g.change(SOLDIER));
        assertTrue(g.change(COMPANION));
        assertTrue(g.change(SOLDIER));
        assertTrue(g.trained());
        assertEquals(LatteGrowth.ALL, g.unlocked);
        assertEquals(0, g.experience);
        assertEquals(bond, g.bond());
        assertEquals(0, g.total());
    }

    @Property
    void affectionSaturatesEvenForExtremeDeltas(@ForAll @IntRange(min = 0, max = 200) int initial, @ForAll int delta) {
        LatteGrowth g = new LatteGrowth();
        g.bond = initial;
        long expected = Math.max(0L, Math.min(200L, (long) initial + delta));
        assertEquals(expected != initial, g.affection(delta));
        assertEquals(expected, g.bond());
    }

    @Property(tries = 101)
    void guardExtendsProtectionForEveryStage(@ForAll @IntRange(min = 0, max = 100) int guard) {
        LatteGrowth g = new LatteGrowth();
        g.guard = guard;
        assertEquals(200 + guard / 5, g.protectionTicks());
        assertTrue(g.protectionTicks() >= 200 && g.protectionTicks() <= 220);
    }

    private static final int HOUR = 60 * 60 * 4;

    @Property(tries = 160)
    void theBellOnlyAcceleratesTimeActuallyWorn(@ForAll @IntRange(min = 0, max = 7200) int plainSeconds,
        @ForAll @IntRange(min = 0, max = 7200) int bellSeconds, @ForAll @IntRange(min = 0, max = 3) int focus) {
        LatteGrowth g = new LatteGrowth();
        g.focus = focus;
        for (int i = 0; i < plainSeconds + bellSeconds; i++) g.accompany(i >= plainSeconds);
        int units = Math.min(2 * HOUR, 4 * plainSeconds + 5 * bellSeconds);
        assertEquals(units, g.progress);
        assertEquals(units / 240, g.minutes());
        assertEquals(0, g.memories);
        assertEquals(0, g.total());
        assertEquals(50, g.bond());
        assertEquals(0, g.experience);
        g.remember(PET);
        g.remember(MEAL);
        int count = units / HOUR;
        assertEquals(units % HOUR, g.progress);
        assertEquals(count, g.memories);
        assertEquals(count * 10, g.experience);
        assertEquals(count + 50, g.bond());
        int[][] gains = { { 2, 2, 2 }, { 4, 1, 1 }, { 1, 4, 1 }, { 1, 1, 4 } };
        assertEquals(count * gains[focus][0], g.power);
        assertEquals(count * gains[focus][1], g.guard);
        assertEquals(count * gains[focus][2], g.agility);
        assertEquals(count == 0 ? (PET | MEAL) : 0, g.care);
        assertEquals(count > 0 ? (PET | MEAL) : 0, g.lastMemory);
    }

    private static void settleHome(LatteGrowth g, int hours) {
        g.progress = hours * HOUR;
        assertFalse(g.remember(PET));
        assertTrue(g.remember(MEAL));
    }

    @Test
    void everyFocusReachesAllThreeCapsOnTheFiftiethMemory() {
        for (int focus = 0; focus <= 3; focus++) {
            LatteGrowth g = new LatteGrowth();
            g.focus = focus;
            for (int count = 1; count <= 50; count++) {
                settleHome(g, 1);
                assertEquals(count * 6, g.total());
                assertEquals(count + 50, g.bond());
                assertEquals(count == 50, g.total() == 300);
                if (count == 20) assertTrue(g.change(COMPANION));
                if (count == 40) assertTrue(g.change(SOLDIER));
                int peak = Math.min(100, count * 4);
                int other = focus == 0 ? count * 2 : (6 * count - peak) / 2;
                assertEquals(focus == 1 ? peak : other, g.power);
                assertEquals(focus == 2 ? peak : other, g.guard);
                assertEquals(focus == 3 ? peak : other, g.agility);
            }
            assertTrue(g.start(10, 10));
        }
    }

    @Property(tries = 100)
    void switchingFocusNeverChangesThePointBudget(
        @ForAll @Size(min = 50, max = 50) List<@IntRange(min = 0, max = 3) Integer> choices) {
        LatteGrowth g = new LatteGrowth();
        for (int focus : choices) {
            g.focus = focus;
            settleHome(g, 1);
            assertEquals(6 * g.memories, g.total());
            assertTrue(g.power <= 100 && g.guard <= 100 && g.agility <= 100);
        }
        assertEquals(300, g.total());
    }

    @Property
    void doubleSettlementMatchesTwoSinglesForExistingStats(@ForAll @IntRange(min = 0, max = 100) int power,
        @ForAll @IntRange(min = 0, max = 100) int guard, @ForAll @IntRange(min = 0, max = 100) int agility,
        @ForAll @IntRange(min = 0, max = 3) int focus) {
        LatteGrowth pair = new LatteGrowth();
        LatteGrowth single = new LatteGrowth();
        pair.power = single.power = power;
        pair.guard = single.guard = guard;
        pair.agility = single.agility = agility;
        pair.focus = single.focus = focus;
        settleHome(pair, 2);
        settleHome(single, 1);
        assertEquals(Math.min(300, power + guard + agility + 6), single.total());
        settleHome(single, 1);
        assertEquals(Math.min(300, power + guard + agility + 12), pair.total());
        assertTrue(pair.power >= power && pair.power <= 100);
        assertTrue(pair.guard >= guard && pair.guard <= 100);
        assertTrue(pair.agility >= agility && pair.agility <= 100);
        assertEquals(single.power, pair.power);
        assertEquals(single.guard, pair.guard);
        assertEquals(single.agility, pair.agility);
        assertEquals(single.experience, pair.experience);
        assertEquals(single.bond(), pair.bond());
        assertEquals(single.memories, pair.memories);
    }

    @Test
    void overflowRechecksTheWeakestStatAfterEachPointAndEachMemory() {
        LatteGrowth g = new LatteGrowth();
        g.focus = 1;
        g.power = 99;
        g.guard = g.agility = 40;
        settleHome(g, 1);
        // Three spare points go to guard, agility and guard in handbook order.
        assertEquals(100, g.power);
        assertEquals(43, g.guard);
        assertEquals(42, g.agility);

        g.focus = 3;
        g.guard = 24;
        g.agility = 20;
        settleHome(g, 2);
        // The first memory brings both to 25. Pooling twelve points would instead produce 28 and 28.
        assertEquals(100, g.power);
        assertEquals(27, g.guard);
        assertEquals(29, g.agility);
    }

    @Test
    void aSingleCategoryNeverPaysEvenWhenBothJourneyAndCombatAreRecorded() {
        for (int event : new int[] { PET, MEAL, JOURNEY, HELP, PLAY, CATCH, HOME, CRAFT, COFFEE, REPLY }) {
            LatteGrowth g = new LatteGrowth();
            for (int i = 0; i < 9000; i++) {
                g.accompany(false);
                g.remember(event);
            }
            assertEquals(2 * HOUR, g.progress);
            assertEquals(0, g.memories);
            assertEquals(0, g.total());
            assertEquals(50, g.bond());
            assertEquals(0, g.experience);
        }
        LatteGrowth g = new LatteGrowth();
        g.progress = 2 * HOUR;
        g.remember(JOURNEY);
        g.remember(HELP);
        assertEquals(0, g.memories);
        assertEquals(2 * HOUR, g.progress);
        g.remember(MEAL);
        assertEquals(2, g.memories);
        assertEquals(JOURNEY | HELP | MEAL, g.lastMemory);
        assertEquals(54, g.bond());
        assertEquals(20, g.experience);
        assertEquals(12, g.total());
        assertEquals(0, g.care);
        assertEquals(0, g.progress);
    }

    @Test
    void anyTwoDifferentFamiliesAndOnlyThoseCanFillAnEntry() {
        int[][] kinds = { { PET, PLAY, REPLY }, { MEAL, COFFEE }, { CATCH, JOURNEY, HELP, HOME, CRAFT } };
        for (int a = 0; a < kinds.length; a++) {
            for (int b = 0; b < kinds.length; b++) {
                for (int first : kinds[a]) {
                    for (int next : kinds[b]) {
                        LatteGrowth g = new LatteGrowth();
                        g.progress = HOUR;
                        assertFalse(g.remember(first));
                        assertEquals(a != b, g.remember(next));
                        assertEquals(a == b ? 0 : first | next, g.lastMemory);
                        assertEquals(a == b ? 0 : 10, g.experience);
                        assertEquals(a == b ? first | next : 0, g.care);
                        assertEquals(a == b ? HOUR : 0, g.progress);
                    }
                }
            }
        }
    }

    @Test
    void fullStatsNeverCloseTheDiaryOrReopenLevelRewards() {
        LatteGrowth g = new LatteGrowth();
        g.power = g.guard = g.agility = 100;
        g.bond = 200;
        g.training = SOLDIER;
        g.unlocked = LatteGrowth.ALL;
        g.progress = HOUR - 4;
        assertFalse(g.remember(CATCH));
        assertFalse(g.remember(PLAY));
        assertTrue(g.accompany(false));
        assertEquals(0, g.experience);
        assertEquals(300, g.total());
        assertEquals(200, g.bond);
        assertEquals(PLAY | CATCH, g.album.events(0));
    }

    @Test
    void aFullClockFromAnEarlierSaveCanNeverStrandACompletedEntry() {
        for (int mask = 0; mask <= LatteGrowth.EVENTS; mask++) {
            LatteGrowth g = new LatteGrowth();
            g.progress = 2 * HOUR;
            g.care = mask;
            boolean ready = LatteGrowth.enoughActivities(mask);
            assertEquals(ready, g.clockRunning());
            assertEquals(ready, g.accompany(false));
            assertEquals(ready ? 2 : 0, g.memories);
            assertEquals(ready ? 0 : mask, g.care);
            assertEquals(ready ? 0 : 2 * HOUR, g.progress);
            assertFalse(g.accompany(true));
        }
    }

    @Test
    void invalidEventsCannotPayAndTheLifetimeCountNeverWraps() {
        LatteGrowth g = new LatteGrowth();
        g.progress = 2 * HOUR;
        g.memories = Integer.MAX_VALUE - 1;
        g.album = g.album.append(g.memories, 1, PET | MEAL, KITTEN, 0);
        for (int event : new int[] { 0, -1, 1024, PET | MEAL, HELP | PLAY, Integer.MIN_VALUE }) {
            assertFalse(g.remember(event));
            assertEquals(0, g.care);
            assertEquals(120, g.minutes());
        }
        assertFalse(g.remember(MEAL));
        assertTrue(g.remember(JOURNEY));
        assertEquals(Integer.MAX_VALUE, g.memories);
        assertEquals(
            2,
            LatteAlbum.read(g.album.encoded(), g.memories)
                .size());
        assertEquals(20, g.experience);
    }

    @Test
    void whicheverArrivesLastCompletesEachHalfOfTheStoryExactlyOnce() {
        for (int other : new int[] { MEAL, JOURNEY, HELP }) {
            for (boolean timeFirst : new boolean[] { true, false }) {
                LatteGrowth g = new LatteGrowth();
                g.progress = HOUR - 3;
                g.remember(PET);
                if (timeFirst) g.accompany(true);
                else g.remember(other);
                assertEquals(0, g.memories);
                if (timeFirst) g.remember(other);
                else g.accompany(true);
                assertEquals(1, g.memories);
                assertEquals(2, g.progress);
                assertEquals(0, g.care);
                assertEquals(PET | other, g.lastMemory);
                assertEquals(other == HELP ? 52 : 51, g.bond());
                assertEquals(10, g.experience);
                assertEquals(6, g.total());
                for (int i = 0; i < 3600; i++) g.accompany(false);
                assertEquals(2, g.memories);
                assertEquals(2, g.progress);
                assertEquals(20, g.experience);
                assertEquals(other == HELP ? 54 : 52, g.bond());
                assertEquals(12, g.total());
                assertFalse(g.pending);
                assertEquals(1, g.album.size());
                assertEquals(2, g.album.count(0));
            }
        }
    }

    @Test
    void earlyAndLateAttentionHaveTheSameTwoHourLimitWithoutPayingAhead() {
        for (boolean bell : new boolean[] { false, true }) {
            for (int minutes : new int[] { 59, 60, 119, 120, 121, 180 }) {
                LatteGrowth early = new LatteGrowth();
                LatteGrowth late = new LatteGrowth();
                early.remember(CRAFT);
                early.remember(REPLY);
                for (int i = 0; i < minutes * (bell ? 48 : 60); i++) {
                    early.accompany(bell);
                    if (late.clockRunning()) late.accompany(bell);
                }
                assertEquals(0, late.experience);
                assertEquals(50, late.bond);
                assertEquals(0, late.total());
                assertEquals(Math.min(120, minutes), late.minutes());
                late.remember(CRAFT);
                late.remember(REPLY);
                int count = Math.min(2, minutes / 60);
                for (LatteGrowth g : new LatteGrowth[] { early, late }) {
                    assertEquals(count, g.memories);
                    assertEquals(count == 1, g.pending);
                    assertEquals(10 * count, g.experience);
                    assertEquals(50 + count, g.bond);
                    assertEquals(50, g.mood);
                    assertEquals(6 * count, g.total());
                    assertEquals(count == 0 ? 0 : 1, g.album.size());
                }
                assertArrayEquals(early.album.encoded(), late.album.encoded());
                assertEquals(minutes - 60 * count, early.minutes());
                assertEquals(Math.min(120, minutes) - 60 * count, late.minutes());
            }
        }
    }

    @Test
    void naturalMomentsCannotTrainOrChangeMoodAndEachDeliberateActionCountsOnce() {
        LatteGrowth g = new LatteGrowth();
        for (int i = 0; i < 7200; i++) g.accompany(false);
        for (int event : new int[] { HOME, CRAFT, JOURNEY, CATCH, HELP }) assertFalse(g.remember(event));
        assertEquals(50, g.mood);
        assertEquals(50, g.bond);
        assertEquals(0, g.experience);
        assertEquals(0, g.total());
        assertEquals(0, g.memories);
        assertFalse(g.clockRunning());
        assertTrue(g.remember(REPLY));
        assertEquals(50, g.mood);
        assertEquals(54, g.bond);
        assertEquals(20, g.experience);
        for (int i = 0; i < 30; i++) {
            for (int event : new int[] { PET, PLAY, REPLY, COFFEE, MEAL }) assertFalse(g.remember(event));
        }
        assertEquals(50, g.mood);
        assertEquals(54, g.bond);
        assertEquals(20, g.experience);
        g.mood = 99;
        for (int i = 0; i < 3600; i++) g.accompany(false);
        g.remember(COFFEE);
        assertEquals(99, g.mood);
    }

    @Test
    void aPartialNewStorySurvivesTheSecondHourWithoutChangingTheOldBattleBonus() {
        LatteGrowth g = new LatteGrowth();
        g.progress = HOUR;
        g.remember(HOME);
        assertTrue(g.remember(PET));
        assertFalse(g.remember(HELP));
        for (int i = 0; i < 3600; i++) g.accompany(false);
        assertEquals(2, g.memories);
        assertEquals(52, g.bond);
        assertEquals(HELP, g.care);
        assertEquals(PET | HOME, g.lastMemory);
        assertFalse(g.pending);
        assertFalse(g.remember(COFFEE));
        for (int i = 0; i < 3600; i++) g.accompany(false);
        assertEquals(54, g.bond);
        assertTrue(g.pending);
        assertEquals(HELP | COFFEE, g.lastMemory);
        assertEquals(2, g.album.size());
    }

    @Test
    void aFreshPairReplacesAnUnusedHalfAndCannotQueueAFourthPayment() {
        LatteGrowth g = new LatteGrowth();
        g.progress = HOUR;
        g.remember(HELP);
        assertTrue(g.remember(PET));
        g.remember(CRAFT);
        g.remember(REPLY);
        for (int i = 0; i < 10800; i++) g.accompany(false);
        assertEquals(3, g.memories);
        assertEquals(30, g.experience);
        assertEquals(54, g.bond);
        assertFalse(g.pending);
        assertEquals(60, g.minutes());
        assertEquals(1, g.album.count(0));
        assertEquals(2, g.album.count(1));
        assertEquals(CRAFT | REPLY, g.lastMemory);
    }

    @Test
    void firstPromotionKeepsUnspentActivitiesButNotPaidStories() {
        for (boolean paid : new boolean[] { true, false }) {
            LatteGrowth g = new LatteGrowth();
            g.experience = paid ? 95 : 100;
            g.progress = HOUR + 37;
            g.remember(CRAFT);
            if (paid) assertTrue(g.remember(REPLY));
            assertTrue(g.change(COMPANION));
            assertEquals(paid ? 37 : HOUR + 37, g.progress);
            assertEquals(paid ? 0 : CRAFT, g.care);
            assertFalse(g.pending);
            for (int i = 0; i < 7200; i++) g.accompany(false);
            assertEquals(0, g.experience);
            assertEquals(paid ? 1 : 0, g.memories);
            assertEquals(paid ? 51 : 50, g.bond);
            assertEquals(50, g.mood);
        }
    }

    @Test
    void fullBankAndOneMomentCrossOnceEvenWithLegacyExperience() {
        LatteGrowth g = new LatteGrowth();
        g.experience = 95;
        g.progress = HOUR;
        g.remember(CRAFT);
        assertTrue(g.remember(PET));
        assertEquals(100, g.experience);
        for (int i = 0; i < 10800; i++) g.accompany(false);
        g.remember(MEAL);
        assertTrue(g.change(COMPANION));
        assertFalse(g.pending);
        assertEquals(2 * HOUR, g.progress);
        assertTrue(g.remember(PLAY));
        assertEquals(10, g.experience);
        assertFalse(g.remember(PLAY));
        assertEquals(4, g.memories);
    }

    @Test
    void twoPromotionsCostThirtyMemoriesAndLeaveRoomForFurtherAffection() {
        for (boolean bell : new boolean[] { false, true }) {
            LatteGrowth g = new LatteGrowth();
            int seconds = (bell ? 48 : 60) * 60;
            for (Form path : new Form[] { COMPANION, SOLDIER }) {
                int gain = path == COMPANION ? 10 : 5;
                for (int n = 0; n < 100 / gain; n++) {
                    g.remember(MEAL);
                    g.remember(PET);
                    for (int i = 1; i < seconds; i++) g.accompany(bell);
                    assertEquals(gain * n, g.experience);
                    assertFalse(g.change(path));
                    g.accompany(bell);
                }
                assertTrue(g.change(path));
                assertEquals(0, g.experience);
            }
            assertEquals(30, g.memories);
            assertEquals(80, g.bond());
            assertEquals(180, g.total());
            g.remember(HELP);
            g.remember(PET);
            for (int i = 0; i < seconds; i++) g.accompany(bell);
            assertEquals(0, g.experience);
            assertEquals(82, g.bond());
            assertEquals(31, g.memories);
            assertEquals(SOLDIER, g.form());
            assertEquals(NONE, g.trial());
        }
    }

    @Test
    void cappedStatsCannotOverflowOrPromoteTheKitten() {
        LatteGrowth g = new LatteGrowth();
        g.bond = 199;
        g.experience = g.power = g.guard = g.agility = 99;
        g.focus = 1;
        g.progress = 2 * HOUR;
        g.remember(HELP);
        g.remember(PET);
        assertEquals(300, g.total());
        assertEquals(200, g.bond());
        assertEquals(100, g.experience);
        assertEquals(100, g.power);
        assertEquals(KITTEN, g.form());
        assertFalse(g.change(SOLDIER));
        assertTrue(g.start(1, 1));
        assertEquals(KITTEN, g.form());
    }

    @Test
    void retiredIdentifiersStayOutsideBothLiveEnums() {
        assertArrayEquals(new Form[] { KITTEN, COMPANION, SOLDIER }, Form.values());
        assertArrayEquals(new LatteGrowth.Trial[] { NONE, DUET }, LatteGrowth.Trial.values());
        assertEquals(5, LatteActor.TABBY);
    }

    @Property
    void everyStageCanStartQuitWinAndReplayWithoutChangingProgress(@ForAll Form stage,
        @ForAll @IntRange(min = 0, max = 200) int affection, @ForAll @IntRange(min = 0, max = 100) int xp) {
        LatteGrowth g = new LatteGrowth();
        if (stage != KITTEN) {
            g.experience = 100;
            assertTrue(g.change(COMPANION));
            if (stage == SOLDIER) {
                g.experience = 100;
                assertTrue(g.change(SOLDIER));
            }
        }
        g.bond = affection;
        g.experience = xp;
        g.progress = HOUR;
        g.care = PET;
        int learned = g.unlocked;
        assertFalse(g.start(LatteGrowth.NO_CLUE, 8));
        assertFalse(g.start(8, LatteGrowth.NO_CLUE));
        for (boolean withdraw : new boolean[] { true, false, true }) {
            assertTrue(g.start(-8, 8));
            assertEquals(stage, g.form());
            assertFalse(g.ready());
            assertFalse(g.start(5, 5));
            assertFalse(g.change(COMPANION));
            assertFalse(g.pin(KITTEN.ordinal()));
            assertFalse(g.accompany(true));
            assertFalse(g.remember(MEAL));
            assertEquals(DUET, g.trial());
            assertEquals(LatteGrowth.TABBY_HP, g.health);
            for (int i = 0; i < 4; i++) assertTrue(g.hit(Float.MAX_VALUE));
            assertEquals(120, g.health);
            if (withdraw) assertTrue(g.withdraw());
            else assertTrue(g.hit(120));
            assertEquals(NONE, g.trial());
            assertEquals(0, g.health);
            assertTrue(g.ready());
            assertFalse(g.hit(5));
            assertFalse(g.withdraw());
            assertEquals(stage, g.form());
            assertEquals(learned, g.unlocked);
            assertEquals(affection, g.bond());
            assertEquals(xp, g.experience);
            assertEquals(0, g.total());
            assertEquals(HOUR, g.progress);
            assertEquals(PET, g.care);
            assertEquals(0, g.memories);
        }
    }

    @Test
    void pinnedLooksNeverGrantOrRemoveCombatTraining() {
        assertFalse(new LatteGrowth().pin(SOLDIER.ordinal()));
        LatteGrowth g = trained(100);
        for (int style : new int[] { -2, 3, 4, LatteActor.TABBY, Integer.MAX_VALUE }) assertFalse(g.pin(style));
        assertTrue(g.pin(SOLDIER.ordinal()));
        assertTrue(g.change(COMPANION));
        assertEquals(SOLDIER, g.appearance());
        assertEquals(COMPANION, g.form());
        assertEquals(1F, LatteWeapons.multiplier(g.training, true));
        assertTrue(g.change(SOLDIER));
        assertTrue(g.pin(KITTEN.ordinal()));
        assertFalse(g.pin(KITTEN.ordinal()));
        assertEquals(SOLDIER, g.form());
        assertEquals(KITTEN, g.appearance());
        assertEquals(1.25F, LatteWeapons.multiplier(g.training, true));
        assertTrue(g.pin(-1));
        assertEquals(SOLDIER, g.appearance());
    }

    @Property(tries = 400)
    void unsolicitedOrNonFiniteHitsCannotChangeAnEncounter(@ForAll @Size(max = 100) List<Float> sequence) {
        LatteGrowth g = trained(85);
        assertTrue(g.start(12, 12));
        for (float v : sequence) {
            int hp = g.health;
            boolean valid = hp > 0 && v > 0 && Float.isFinite(v);
            assertEquals(valid, g.hit(v));
            assertEquals(valid ? Math.max(0, hp - Math.min(120, (int) Math.ceil(v))) : hp, g.health);
            assertEquals(g.health > 0 ? DUET : NONE, g.trial());
        }
    }
}

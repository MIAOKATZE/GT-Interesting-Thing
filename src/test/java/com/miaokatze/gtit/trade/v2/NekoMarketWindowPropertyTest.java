// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

import com.google.gson.Gson;
import com.miaokatze.gtit.trade.NekoTradeEntry;

public final class NekoMarketWindowPropertyTest {

    @Example
    void caravanEditsCannotMoveAcrossSlotsOrOverwriteForeignMetadata() {
        Gson gson = new Gson();
        var entry = gson.fromJson(
            "{\"cooldown\":7200,\"market\":{\"kind\":\"caravan\",\"slot\":1,\"allowProfit\":true,\"custom\":23}}",
            NekoTradeEntry.class);
        var patch = gson.toJsonTree(entry)
            .getAsJsonObject()
            .getAsJsonObject("market");
        patch.addProperty("allowProfit", false);
        patch.addProperty("custom", 99);
        patch.addProperty("limit", 2);
        entry.editCaravan(patch, 1);
        assertTrue(
            entry.getMarket()
                .allowProfit());
        assertEquals(
            23,
            gson.toJsonTree(entry)
                .getAsJsonObject()
                .getAsJsonObject("market")
                .get("custom")
                .getAsInt());
        assertEquals(
            2,
            entry.getMarket()
                .limit());
        assertThrows(IllegalArgumentException.class, () -> entry.editCaravan(patch, 0));
        assertThrows(IllegalArgumentException.class, () -> entry.editCaravan(null, 1));
        patch.addProperty("stage", "HV");
        assertThrows(IllegalArgumentException.class, () -> entry.editCaravan(patch, 1));
        assertEquals(new NekoMarketWindow("caravan", 1, true, -1, 2), entry.getMarket());
    }

    @Property
    void oneSlotAndOneManifestAtEveryBoundary(@ForAll int index) {
        for (String kind : new String[] { "deal", "request", "caravan" }) {
            boolean caravan = kind.equals("caravan");
            int slots = caravan ? 6 : 4;
            long period = caravan ? 36_000_000L : 86_400_000L;
            long start = index * period - 14_400_000L;
            int active = Math.floorMod(index, slots);
            for (int slot = 0; slot < slots; slot++) {
                var window = new NekoMarketWindow(kind, slot, true);
                assertEquals(active == slot, window.isOpen(start));
                assertEquals(active == slot, window.isOpen(start + period - 1));
                assertEquals((active + slots - 1) % slots == slot, window.isOpen(start - 1));
                long next = window.nextOpen(start);
                assertTrue(next >= start && window.isOpen(next));
                if (next != start) assertFalse(window.isOpen(next - 1));
                if (!caravan) continue;
                for (int visit = 0; visit < 4; visit++) {
                    var special = new NekoMarketWindow(kind, slot, false, visit);
                    boolean offered = active == slot && visit == Math.floorMod(Math.floorDiv(index, 6), 4);
                    assertEquals(offered, special.isOpen(start));
                    assertEquals(offered, special.isOpen(start + period - 1));
                    assertEquals(offered, special.isOpen(start + 24 * period));
                    if (offered) assertEquals(start + 24 * period, special.nextOpen(start + period));
                }
            }
        }
    }

    @Property
    void eachTenHourVisitIsIndependent(@ForAll int visit) {
        long start = 36_000_000L * visit - 14_400_000L;
        assertEquals(visit, NekoMarketWindow.shiftId(start));
        assertEquals(visit - 1L, NekoMarketWindow.shiftId(start - 1));
        assertEquals(visit, NekoMarketWindow.shiftId(start + 35_999_999L));
    }

    @Example
    void restockNeverReplacesTheVisitLimit() {
        Gson gson = new Gson();
        String valid = "{cooldown:7200,market:{kind:caravan,slot:0,limit:3}}";
        var window = gson.fromJson(valid, NekoTradeEntry.class)
            .getMarket();
        assertEquals(3, window.teamLimit(1));
        assertEquals(24, window.teamLimit(8));
        assertEquals(Integer.MAX_VALUE, window.teamLimit(Integer.MAX_VALUE));
        var nbt = new net.minecraft.nbt.NBTTagCompound();
        window.write(nbt);
        assertEquals(window, NekoMarketWindow.read(nbt));
        for (String invalid : new String[] { valid.replace("caravan", "request"), valid.replace("7200", "3599"),
            valid.replace("7200", "36001"), valid.replace("7200", "5400"), valid.replace("limit:3", "limit:0"),
            valid.replace("limit:3", "limit:11"), valid.replace("limit:3", "limit:true") })
            assertThrows(
                IllegalArgumentException.class,
                () -> gson.fromJson(invalid, NekoTradeEntry.class)
                    .validateSchedule());
    }

    @Example
    void manifestRequiresCaravanAndSurvivesReload() {
        Gson gson = new Gson();
        String data = "{cooldown:36000,market:{kind:caravan,slot:2,visit:1}}";
        var special = gson.fromJson(data, NekoTradeEntry.class)
            .getMarket();
        assertEquals(new NekoMarketWindow("caravan", 2, false, 1), special);
        var nbt = new net.minecraft.nbt.NBTTagCompound();
        special.write(nbt);
        assertEquals(special, NekoMarketWindow.read(nbt));
        for (String invalid : new String[] { data.replace("caravan", "deal"), data.replace("visit:1", "visit:4"),
            data.replace("visit:1", "visit:-1"), data.replace("visit:1", "visit:null") })
            assertThrows(
                IllegalArgumentException.class,
                () -> gson.fromJson(invalid, NekoTradeEntry.class)
                    .validateSchedule());
    }

    @Example
    void stageIsExactAndMissingOrMalformedSelectorsNeverOpenTheShelf() {
        Gson gson = new Gson();
        String data = "{cooldown:3600,market:{kind:caravan,slot:2,stage:LuV,order:motor}}";
        var market = gson.fromJson(data, NekoTradeEntry.class)
            .getMarket();
        assertTrue(market.matches("LuV"));
        assertFalse(market.matches("IV"));
        assertFalse(market.matches("UXV"));
        assertFalse(market.matches(""));
        assertTrue(new NekoMarketWindow("caravan", 2, false).matches(""));
        var nbt = new net.minecraft.nbt.NBTTagCompound();
        market.write(nbt);
        assertEquals(market, NekoMarketWindow.read(nbt));
        nbt.getCompoundTag("market")
            .removeTag("stage");
        assertThrows(IllegalArgumentException.class, () -> NekoMarketWindow.read(nbt));
        for (String invalid : new String[] { data.replace("caravan", "request"), data.replace("LuV", "LUV"),
            data.replace("stage:LuV,", ""), data.replace(",order:motor", ""), data.replace("motor", "123"),
            data.replace("motor", "a.b"), data.replace("LuV", "null") })
            assertThrows(
                IllegalArgumentException.class,
                () -> gson.fromJson(invalid, NekoTradeEntry.class)
                    .validateSchedule());
    }

    @Example
    void changingVoltageDoesNotRefillTheTeamOrderOrUnlockAStaleClick() {
        var db = NekoTradeDatabase.INSTANCE;
        var owner = UUID.randomUUID();
        int slot = (int) Math.floorMod(NekoMarketWindow.shiftId(System.currentTimeMillis()), 6L);
        var low = new NekoTradeGroup();
        var high = new NekoTradeGroup();
        for (var group : new NekoTradeGroup[] { low, high }) {
            group.setCategory(NekoTradeCategory.UNKNOWN);
            group.setCooldown(3600);
            group.getTrades()
                .add(new NekoTrade());
            group.setMarket(new NekoMarketWindow("caravan", slot, false, -1, 1, group == low ? "LV" : "HV", "motor"));
            assertFalse(group.hasNoConditions());
        }
        assertNotEquals(low.getId(), high.getId());
        assertEquals(low.getHistoryId(), high.getHistoryId());
        var team = new com.miaokatze.gtit.trade.NekoTeamData();
        team.getTradeHistory(low.getHistoryId())
            .recordMarketTrade(3600, slot);
        assertEquals(
            1,
            team.getTradeHistory(high.getHistoryId())
                .getVisitCount(slot));
        var restored = new NekoTradeGroup();
        restored.loadFromNBT(high.writeToNBT());
        assertEquals(low.getHistoryId(), restored.getHistoryId());
        restored.setMarket(new NekoMarketWindow("caravan", (slot + 1) % 6, false, -1, 1, "HV", "motor"));
        assertNotEquals(low.getHistoryId(), restored.getHistoryId());
        restored.setMarket(new NekoMarketWindow("caravan", slot, false, -1, 1, "HV", "belt"));
        assertNotEquals(low.getHistoryId(), restored.getHistoryId());
        restored.setMarket(null);
        assertEquals(restored.getId(), restored.getHistoryId());
        db.addTradeGroup(low);
        try {
            assertEquals(low, db.forHistory(low.getHistoryId()));
            assertEquals(
                NekoTradeResult.Status.CONDITION_NOT_SATISFIED,
                NekoTradeExecutor.INSTANCE.checkPreview(owner, low.getId(), 0, null, null, "HV")
                    .getStatus());
            // No BQ progress is available in this fixture. Deny before accessing history, wallet or inventory.
            assertEquals(
                NekoTradeResult.Status.CONDITION_NOT_SATISFIED,
                NekoTradeExecutor.INSTANCE.executeTrade(owner, low.getId(), 0, null, null)
                    .getStatus());
        } finally {
            db.removeTradeGroup(low.getId());
        }
    }

    @Example
    void nativeRoundTripAndInvalidSlots() {
        Gson gson = new Gson();
        NekoTradeEntry old = gson.fromJson("{}", NekoTradeEntry.class);
        old.validateSchedule();
        gson.fromJson("{market:null}", NekoTradeEntry.class)
            .validateSchedule();
        assertEquals(null, old.getMarket());
        String valid = "{cooldown:86400,market:{kind:deal,slot:3,allowProfit:true}}";
        var entry = gson.fromJson(valid, NekoTradeEntry.class);
        assertEquals(new NekoMarketWindow("deal", 3, true), entry.getMarket());
        assertThrows(IllegalArgumentException.class, () -> entry.setCooldown(0));
        for (String invalid : new String[] { valid.replace("deal", "other"), valid.replace("slot:3", "slot:4"),
            valid.replace("slot:3,", ""), valid.replace("slot:3", "slot:1.5"), valid.replace("true", "0"),
            valid.replace("86400", "-1"), valid.replace("86400", "0") })
            assertThrows(
                IllegalArgumentException.class,
                () -> gson.fromJson(invalid, NekoTradeEntry.class)
                    .validateSchedule());
    }

    @Example
    void closedBeforeReadOrPaymentAndNoticeWaitsUntilNextOpening() {
        NekoTradeDatabase db = NekoTradeDatabase.INSTANCE;
        NekoTradeGroup group = new NekoTradeGroup();
        UUID owner = UUID.randomUUID();
        NekoTrade trade = new NekoTrade();
        group.getTrades()
            .add(trade);
        group.setCategory(NekoTradeCategory.UNKNOWN);
        group.setCooldown(10);
        String original = NekoTradeDefinition.fingerprint(group, trade);
        long now = System.currentTimeMillis();
        int current = (int) Math.floorMod(Math.floorDiv(now + 14_400_000L, 86_400_000L), 4L);
        var market = new NekoMarketWindow("deal", (current + 2) % 4, true);
        group.setMarket(market);
        var restored = new NekoTradeGroup();
        restored.loadFromNBT(group.writeToNBT());
        assertEquals(market, restored.getMarket());
        assertNotEquals(original, NekoTradeDefinition.fingerprint(group, trade));
        db.addTradeGroup(group);
        try {
            assertEquals(
                NekoTradeResult.Status.MARKET_CLOSED,
                NekoTradeExecutor.INSTANCE.checkTrade(owner, group.getId(), 0, null, null)
                    .getStatus());
            assertEquals(
                NekoTradeResult.Status.MARKET_CLOSED,
                NekoTradeExecutor.INSTANCE.executeTrade(owner, group.getId(), 0, null, null)
                    .getStatus());
            var queue = new NotificationQueue();
            var history = new NekoTradeHistory();
            queue.watch(owner, group.getId(), false, history);
            history.recordTrade(10);
            history.setNotificationQueued(true);
            List<NotificationQueue.Notice> notices = new ArrayList<>();
            long opening = market.nextOpen(now);
            queue.dispatch(opening - 1, notices::add);
            assertTrue(notices.isEmpty());
            queue.dispatch(opening, notices::add);
            queue.dispatch(opening + 1, notices::add);
            assertEquals(1, notices.size());
        } finally {
            db.removeTradeGroup(group.getId());
        }
    }
}

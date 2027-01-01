// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm.edit;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.google.gson.JsonObject;
import com.miaokatze.gtit.gui.vm.edit.EditOverlayController.EditOverlayType;
import com.miaokatze.gtit.mail.BlessingConfig;
import com.miaokatze.gtit.reward.StageRewards;
import com.miaokatze.gtit.testutil.MinecraftTestBootstrap;
import com.miaokatze.gtit.trade.NekoTradeEntry;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoMarketWindow;

/** Regression for all 32 local draft slots; the catalog adapter must not replace candidate/matcher semantics. */
public final class TradeEditorDraftContractTest {

    private static void caravanDrafts() {
        CaravanEditor draft = new CaravanEditor();
        for (int slot = 0; slot < 6; ++slot) {
            for (String stage : StageRewards.stageIds()) {
                for (int visit = -1; visit < 4; ++visit) {
                    int hours = 1 + slot + visit + 1;
                    int seconds = hours * 3600;
                    var source = new NekoMarketWindow("caravan", slot, false, visit, hours, stage, "demo");
                    draft.load(source);
                    check(draft.visible(), "caravan controls shown by default");
                    JsonObject payload = new JsonObject();
                    draft.write(payload, seconds);
                    var target = new NekoTradeEntry();
                    target.setCooldown(seconds);
                    target.editCaravan(payload.get("market"), slot);
                    check(source.equals(target.getMarket()), "all fields round-trip");
                    draft.load(new NekoMarketWindow("caravan", slot, false));
                    draft.write(payload, seconds);
                    target.editCaravan(payload.get("market"), slot);
                    check(
                        target.getMarket()
                            .stage() == null
                            && target.getMarket()
                                .visit() == -1,
                        "public stock");
                }
            }
        }
        draft.load(null);
        JsonObject empty = new JsonObject();
        draft.write(empty, 0);
        check(!draft.visible() && !empty.has("market"), "normal trades do not inherit caravan data");
    }

    public static void main(String[] args) throws Exception {
        if (!MinecraftTestBootstrap.enter(TradeEditorDraftContractTest.class, args)) return;
        caravanDrafts();
        TradeEditorDragBoundary.run();
        checkLazyEditors(false);
        checkLazyEditors(true);
        TradeEditor editor = new TradeEditor(null, () -> {}, () -> {});
        for (int index = 0; index < 32; index++) {
            ItemStack held = new ItemStack(Items.iron_ingot, index + 1);
            editor.putChoice(index, held);
            held.stackSize = 100;
            check(
                editor.choice(index)
                    .getStackSize() == index + 1,
                "copied stack count " + index);
            editor.toggleAppend(index);
            editor.putChoice(index, new ItemStack(Items.gold_ingot, 3));
            NekoBigItemStack draft = editor.choice(index);
            check(
                draft.getBaseStack()
                    .getItem() == Items.iron_ingot,
                "primary unchanged in append mode " + index);
            check(
                draft.getAlternatives()
                    .size() == 1,
                "one appended candidate " + index);
            for (int candidate = 1; candidate < 15; candidate++) {
                editor.putChoice(index, new ItemStack(Items.gold_ingot, candidate + 1));
            }
            check(
                draft.getAlternatives()
                    .size() == 15,
                "full 16-candidate contract " + index);
            editor.applyOre(index, "", 7);
            check(
                draft.getAlternatives()
                    .get(14)
                    .getStackSize() == 7,
                "count edits newest candidate " + index);
            editor.removeChoice(index, false);
            check(
                draft.getAlternatives()
                    .size() == 14 && editor.choice(index) == draft,
                "remove candidate not root " + index);
            editor.removeChoice(index, true);
            check(editor.choice(index) == null && !editor.isAppend(index), "clear slot and mode " + index);
            editor.putChoice(index, new ItemStack(Items.diamond));
            editor.putChoice(index, new ItemStack(Items.emerald));
            check(
                editor.choice(index)
                    .getBaseStack()
                    .getItem() == Items.emerald && editor.choice(index)
                        .getAlternatives()
                        .isEmpty(),
                "replace mode after clear " + index);
        }
        ItemStack catalog = new ItemStack(Items.diamond, Integer.MAX_VALUE);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("catalog", "中文目录");
        catalog.setTagCompound(tag);
        editor.putChoice(0, catalog);
        editor.putChoice(31, catalog);
        check(
            editor.choice(0)
                .getStackSize() == Integer.MAX_VALUE
                && editor.choice(31)
                    .getStackSize() == Integer.MAX_VALUE,
            "repeated catalog configuration preserves int quantity");
        catalog.stackSize = 1;
        catalog.getTagCompound()
            .setString("catalog", "changed");
        check(
            editor.choice(0)
                .getStackSize() == Integer.MAX_VALUE
                && editor.choice(31)
                    .getStackSize() == Integer.MAX_VALUE,
            "configured slots do not share source count");
        check(
            "中文目录".equals(
                editor.choice(0)
                    .getBaseStack()
                    .getTagCompound()
                    .getString("catalog"))
                && "中文目录".equals(
                    editor.choice(31)
                        .getBaseStack()
                        .getTagCompound()
                        .getString("catalog")),
            "repeated configuration does not share source NBT");
        editor.putChoice(0, new ItemStack(Items.diamond));
        editor.putChoice(31, new ItemStack(Items.emerald));
        editor.clearTradeEditState();
        for (int index = 0; index < 32; index++) check(editor.choice(index) == null, "close reset " + index);
        System.out.println(
            "TradeEditorDraftContractTest: 32 slots, copied quantities, append/remove/ore count and clear passed");
    }

    private static void checkLazyEditors(boolean client) {
        PanelSyncManager sync = new PanelSyncManager(new ModularSyncManager(client), true);
        EditOverlayController overlay = new EditOverlayController();
        TradeEditor trade = new TradeEditor(overlay, overlay::close, () -> {});
        SignInEditor signIn = new SignInEditor(overlay, overlay::close);
        OnlineTierEditor online = new OnlineTierEditor(overlay, overlay::close);
        LotteryEntryEditor lottery = new LotteryEntryEditor(overlay, overlay::close);
        LotteryPoolEditor pool = new LotteryPoolEditor(overlay, overlay::close);
        PageEditor page = new PageEditor(overlay, overlay::close);
        BlessingEditor blessing = new BlessingEditor(overlay, overlay::close);
        var festivals = BlessingConfig.getFestivals();
        var lunar = new BlessingConfig.FestivalBlessing("Spring", "", "1-1", "title", "body", null, "neko", 8);
        festivals.add(lunar);
        try {
            blessing.beginEdit("festival:" + (festivals.size() - 1));
            overlay.close();
        } finally {
            festivals.remove(lunar);
        }
        trade.registerSyncValues(sync);
        signIn.registerSyncValues(sync);
        online.registerSyncValues(sync);
        lottery.registerSyncValues(sync);
        pool.registerSyncValues(sync);
        page.registerSyncValues(sync);
        blessing.registerSyncValues(sync);
        overlay.registerPanel(EditOverlayType.TRADE, trade::buildEditPanel)
            .registerPanel(EditOverlayType.SIGNIN, signIn::buildEditPanel)
            .registerPanel(EditOverlayType.SIGNIN_DAY, signIn::buildDayEditPanel)
            .registerPanel(EditOverlayType.ONLINE_TIER, online::buildEditPanel)
            .registerPanel(EditOverlayType.LOTTERY, lottery::buildEditPanel)
            .registerPanel(EditOverlayType.LOTTERY_POOL, pool::buildEditPanel)
            .registerPanel(EditOverlayType.PAGE, page::buildEditPanel)
            .registerPanel(EditOverlayType.BLESSING, blessing::buildEditPanel);
        var panels = overlay.getRoot()
            .getChildren();
        check(panels.isEmpty(), "opening the vending machine does not build editor controls");
        int total = 0;
        for (EditOverlayType type : EditOverlayType.values()) {
            if (type == EditOverlayType.NONE) continue;
            int count = 0;
            String key = "nekoV2Editor." + type.name();
            while (sync.findSyncHandlerNullable(key, count) != null) {
                var handler = overlay.slot(type, count);
                check(handler == sync.findSyncHandlerNullable(key, count), "native handler bound to named channel");
                check(
                    !handler.getSlot()
                        .func_111238_b(),
                    "unused editor slot disabled");
                handler.getSlot()
                    .putStack(new ItemStack(Items.apple, ++count));
            }
            total += count;
            if (!client) continue;
            int index = panels.size();
            overlay.open(type);
            var panel = panels.get(index);
            overlay.close();
            overlay.open(type);
            check(panels.size() == index + 1 && panels.get(index) == panel, "reopening reuses the editor");
            int[] bound = { 0 };
            WidgetTree.foreachChild(panel, child -> {
                if (child instanceof PhantomItemSlot slot) {
                    check(slot.getSyncHandler() == overlay.slot(type, bound[0]), "original handler survives mounting");
                    check(
                        slot.getSlot()
                            .getStack().stackSize == ++bound[0],
                        "prefilled quantity survives mounting");
                } else if (child instanceof Widget<?>widget) check(!widget.isSynced(), "no late auto-sync handlers");
                return true;
            }, true);
            check(bound[0] == count, "all registered slots in " + type + " are mounted");
            overlay.close();
        }
        check(
            total == 20 + com.miaokatze.gtit.lottery.LotteryEntry.MAX_OPTIONS,
            "all native editor phantom slots registered on each side");
        check(
            blessing.draftChanges()
                .getAsJsonArray("items")
                .size() == 5,
            "all five blessing attachments loaded before clearing");
        blessing.clearAttachments();
        JsonObject cleared = blessing.draftChanges();
        check(
            cleared.getAsJsonArray("items")
                .size() == 0 && cleared.get("currency")
                    .getAsString()
                    .isEmpty()
                && cleared.get("currencyAmount")
                    .getAsInt() == 0,
            "blessing clear removes items and coins");
        check(
            !cleared.has("monthDay") && !cleared.has("title")
                && !cleared.has("content")
                && !cleared.has("name")
                && "Spring".equals(
                    cleared.get("expectedFestival")
                        .getAsString())
                && lunar.currencyAmount == 8,
            "clearing a lunar draft preserves the date, message, identity and saved rewards");
    }
}

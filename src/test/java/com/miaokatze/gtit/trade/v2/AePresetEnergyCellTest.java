// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.trade.v2;

import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtit.testutil.NativeAeTestBootstrap;
import com.miaokatze.gtit.testutil.ReflectTestHelper;
import com.miaokatze.gtit.trade.NekoTradeEntry;

import appeng.block.AEBaseItemBlockChargeable;
import appeng.block.networking.BlockEnergyCell;

/** Legacy AE requirements accept native energy NBT while explicitly strict trades remain strict. */
public final class AePresetEnergyCellTest {

    public static void main(String[] args) throws Exception {
        if (!NativeAeTestBootstrap.enter(AePresetEnergyCellTest.class, args)) return;
        BlockEnergyCell block = new BlockEnergyCell();
        java.lang.reflect.Field controllerField = ReflectTestHelper
            .field(cpw.mods.fml.common.Loader.class, "modController");
        Object controller = controllerField.get(cpw.mods.fml.common.Loader.instance());
        java.lang.reflect.Field owner = ReflectTestHelper
            .field(cpw.mods.fml.common.LoadController.class, "activeContainer");
        Object previousOwner = owner.get(controller);
        try {
            owner.set(
                controller,
                cpw.mods.fml.common.Loader.instance()
                    .getIndexedModList()
                    .get("appliedenergistics2"));
            cpw.mods.fml.common.registry.GameRegistry
                .registerBlock(block, AEBaseItemBlockChargeable.class, "tile.BlockEnergyCell");
        } finally {
            owner.set(controller, previousOwner);
        }
        AEBaseItemBlockChargeable item = (AEBaseItemBlockChargeable) Item.getItemFromBlock(block);
        checkCatalog("gtit-ae-basic", 100);
        checkCatalog("gtit-ae-advanced", 178);
        // Saved player presets can still contain the former two-cell upgrade.
        NekoTradeEntry entry = new NekoTradeEntry();
        entry.setRecordNBT(false);
        entry.getFromItems()
            .add(new NekoTradeEntry.ItemEntry("appliedenergistics2:tile.BlockEnergyCell", 0, 2));
        NekoTradeEntry.ItemEntry input = entry.getFromItems()
            .get(0);
        check(input.getMeta() == 0 && input.getAmount() == 2, "native energy cell requirement retains meta/count");
        ItemStack plain = new ItemStack(item, input.getAmount(), input.getMeta());
        NekoBigItemStack required = NekoBigItemStack.fromItemEntry(input);
        check(
            required != null && required.getBaseStack()
                .getItem() == item,
            "resource resolves to actual registered AE energy cell");
        ItemStack charged = plain.copy();
        item.injectAEPower(charged, 500);
        check(charged.hasTagCompound() && item.getAECurrentPower(charged) == 500, "native charging adds energy NBT");
        check(!required.matches(charged, true), "old strict-null requirement rejects native charged cell");
        check(required.matches(charged, entry.isRecordNBT()), "legacy upgrade accepts charged native cell");
        check(!hasPlan(required, true, charged), "old strict upgrade has no allocation for a charged cell");
        check(hasPlan(required, entry.isRecordNBT(), charged), "legacy charged input has a complete allocation");
        ItemStack drained = charged.copy();
        item.extractAEPower(drained, 500);
        check(drained.hasTagCompound() && item.getAECurrentPower(drained) == 0, "native empty cell retains energy NBT");
        check(!required.matches(drained, true), "old strict-null requirement also rejects emptied cell");
        check(required.matches(drained, entry.isRecordNBT()), "legacy upgrade accepts emptied native cell");
        check(hasPlan(required, entry.isRecordNBT(), drained), "legacy drained input has a complete allocation");
        check(required.matches(plain, entry.isRecordNBT()), "fresh cell remains accepted");

        NekoBigItemStack intentionallyCharged = new NekoBigItemStack(charged);
        check(intentionallyCharged.matches(charged.copy(), true), "explicit exact NBT still matches");
        check(!intentionallyCharged.matches(drained, true), "explicit exact NBT still distinguishes remaining energy");
        check(!intentionallyCharged.matches(plain, true), "explicit exact NBT still rejects absent tags");
        check(
            hasPlan(intentionallyCharged, true, charged) && !hasPlan(intentionallyCharged, true, drained),
            "intentional strict-NBT allocation still respects the exact energy tag");
        check(!required.matches(new ItemStack(item, 2, 1), entry.isRecordNBT()), "item metadata remains exact");
        System.out.println("AePresetEnergyCellTest: current catalogs and legacy charged/drained cells passed");
    }

    private static boolean hasPlan(NekoBigItemStack requirement, boolean strict, ItemStack supplied) {
        NekoTrade trade = new NekoTrade();
        trade.setRecordNBT(strict);
        trade.getFromItems()
            .add(requirement);
        NekoTradeExecutor.InputSlotAccessor inventory = new NekoTradeExecutor.InputSlotAccessor() {

            @Override
            public ItemStack[] getCopyOfInputs() {
                return new ItemStack[] { supplied.copy() };
            }

            @Override
            public void setInputs(ItemStack[] slots) {
                throw new AssertionError("Matching must not consume inputs");
            }
        };
        return NekoTradeMatcher.plan(trade, null, inventory) != null;
    }

    private static void checkCatalog(String id, int expected) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            AePresetEnergyCellTest.class.getResourceAsStream("/assets/gtit/trade_presets/" + id + ".json"),
            StandardCharsets.UTF_8)) {
            JsonObject preset = new JsonParser().parse(reader)
                .getAsJsonObject();
            int trades = 0;
            for (JsonElement tab : preset.getAsJsonArray("tabs")) {
                for (JsonElement value : tab.getAsJsonObject()
                    .getAsJsonArray("trades")) {
                    trades++;
                    for (JsonElement output : value.getAsJsonObject()
                        .getAsJsonArray("toItems")) {
                        String item = output.getAsJsonObject()
                            .get("item")
                            .getAsString();
                        check(
                            !"appliedenergistics2:tile.BlockEnergyCell".equals(item)
                                && !"appliedenergistics2:tile.BlockDenseEnergyCell".equals(item),
                            "retired cell sale or upgrade returned in " + id);
                    }
                }
            }
            check(trades == expected, id + " trade count");
        }
    }
}

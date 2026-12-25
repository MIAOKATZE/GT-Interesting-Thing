// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import com.google.gson.Gson;
import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.gtit.config.DefaultContentConfig;
import com.miaokatze.gtit.currency.NekoCurrencyRegistrar;
import com.miaokatze.gtit.latte.LatteSupply.Kind;
import com.miaokatze.gtit.testlab.ProbeContext;
import com.miaokatze.gtit.trade.NekoTradeConfig.NekoTradeData;
import com.miaokatze.gtit.trade.NekoTradeEntry;
import com.miaokatze.gtit.trade.NekoWallet;
import com.miaokatze.gtit.trade.api.JarAssetManifest;
import com.miaokatze.gtit.trade.preset.DefaultTradeSources;
import com.miaokatze.gtit.trade.preset.TradePresetLayout;
import com.miaokatze.gtit.trade.preset.TradePresetManager;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;
import com.miaokatze.gtit.trade.v2.NekoTrade;
import com.miaokatze.gtit.trade.v2.NekoTradeDatabase;
import com.miaokatze.gtit.trade.v2.NekoTradeExecutor;
import com.miaokatze.gtit.trade.v2.NekoTradeGroup;
import com.miaokatze.gtit.trade.v2.NekoTradeMatcher;
import com.miaokatze.miaokatzecore.api.recipe.RecipeRegistration;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;

/** Server-side queries only. Every consumable stack and the unattached wallet belong to this probe. */
final class LatteSupplyProbe {

    private LatteSupplyProbe() {}

    static void run(ProbeContext c) {
        // Core runs the registered callbacks on the first server tick. The lab can start on that same tick.
        c.check(
            "latte-recipe-lifecycle",
            RecipeRegistration.isComplete() && RecipeRegistration.registeredIds()
                .contains("gtit"),
            "Complete=" + RecipeRegistration.isComplete() + ", callbacks=" + RecipeRegistration.registeredIds());
        long version = NekoTradeDatabase.INSTANCE.getVersion();
        NekoTradeData stock = new Gson()
            .fromJson(JarAssetManifest.readJsonResource("assets/gtit/bqtrades/base_trades.json"), NekoTradeData.class);
        boolean enabled = DefaultContentConfig.loadDefaultTradeGroups();
        boolean overridden = enabled && TradePresetManager.snapshot(null).presets.stream()
            .anyMatch(p -> DefaultTradeSources.BASE_ID.equals(p.id) && p.overridden);
        boolean live = enabled && !overridden;
        if (!live) c.skip("latte-live-prices", overridden ? "Edited trade preset" : "Default trade groups disabled");
        trade(c, stock, live, "MIAO102", 17, Kind.COOKIE, 4, NekoCurrencyRegistrar.NEKO_ID, 8);
        trade(c, stock, live, "MIAO103", 18, Kind.TREAT, 2, NekoCurrencyRegistrar.SHIMMERING_NEKO_ID, 1);
        trade(c, stock, live, "MIAO104", 19, Kind.PACK, 1, NekoCurrencyRegistrar.SHIMMERING_NEKO_ID, 1);
        String normal = NekoCurrencyRegistrar.NEKO_ID;
        String rare = NekoCurrencyRegistrar.SHIMMERING_NEKO_ID;
        trade(c, stock, live, "MIAO98", 13, GTITItemList.LatteBox.get(1), rare, 4);
        trade(c, stock, live, "MIAO99", 14, GTITItemList.LatteBell.get(1), rare, 1);
        trade(c, stock, live, "MIAO100", 15, GTITItemList.LatteRibbon.get(1), rare, 8);
        trade(c, stock, live, "MIAO101", 16, GTITItemList.LatteStar.get(1), rare, 12);
        trade(c, stock, live, "MIAO105", 20, GTITItemList.LatteHoney.get(1), rare, 2);
        trade(c, stock, live, "MIAO106", 21, GTITItemList.LatteMaple.get(1), normal, 24);
        trade(c, stock, live, "MIAO107", 22, GTITItemList.LatteDew.get(1), rare, 3);
        trade(c, stock, live, "MIAO108", 23, GTITItemList.LatteKnot.get(1), rare, 4);
        trade(c, stock, live, "MIAO109", 24, GTITItemList.LattePearl.get(1), rare, 4);
        c.check(
            "latte-trade-reserved",
            stock != null && stock.getTrades()
                .stream()
                .noneMatch(row -> "MIAO110".equals(row.getId()) || row.getTabId() == 3 && row.getOrderId() == 25),
            "Reserved entry and position are empty while the rest of the page keeps its prices");
        trade(c, stock, live, "MIAO111", 26, GTOreDictUnificator.get(OrePrefixes.dust, Materials.Coffee, 1), normal, 2);
        trade(c, stock, live, "MIAO112", 27, GTITItemList.LatteRoast.get(4), normal, 4);
        trade(c, stock, live, "MIAO113", 28, GTITItemList.LatteGrinder.get(1), normal, 16);
        trade(c, stock, live, "MIAO114", 29, GTITItemList.LatteFrother.get(1), normal, 32);
        trade(c, stock, live, "MIAO115", 30, GTITItemList.LatteFlask.get(1), rare, 3);
        c.check("latte-trade-version", NekoTradeDatabase.INSTANCE.getVersion() == version, "No trade edits or reloads");

        craftPack(c);
        craftEquipment(c);
        craftCafe(c);
        assemble(
            c,
            GTITItemList.LatteBrewer.get(1),
            "latte_brewer",
            8,
            300,
            GTITItemList.NekoCoin.get(4),
            ItemList.Electric_Pump_LV.get(1),
            steel(OrePrefixes.plate, 2),
            new ItemStack(Blocks.glass_pane, 2),
            new ItemStack(Items.redstone, 2));
        assemble(
            c,
            Kind.SENTINEL,
            1,
            200,
            GTITItemList.NekoCoin.get(8),
            steel(OrePrefixes.plate, 2),
            new ItemStack(Items.leather),
            ItemList.Sensor_LV.get(1),
            steel(OrePrefixes.spring, 1));
        assemble(
            c,
            Kind.FRAME,
            3,
            300,
            GTITItemList.LattePack.get(1),
            steel(OrePrefixes.ring, 2),
            new ItemStack(Items.leather, 4),
            ItemList.Conveyor_Module_LV.get(1));
        assemble(
            c,
            GTITItemList.LatteMagnet.get(1),
            "latte_magnet",
            4,
            200,
            GTITItemList.NekoCoin.get(4),
            GTOreDictUnificator.get(OrePrefixes.stick, Materials.SteelMagnetic, 2),
            steel(OrePrefixes.ring, 1),
            new ItemStack(Items.redstone, 2));
        assemble(
            c,
            GTITItemList.LatteBasket.get(1),
            "latte_basket",
            5,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Robot_Arm_LV.get(1),
            new ItemStack(Items.leather, 2),
            steel(OrePrefixes.ring, 2));
        assemble(
            c,
            GTITItemList.LatteLens.get(1),
            "latte_lens",
            6,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Sensor_LV.get(1),
            new ItemStack(Blocks.glass_pane, 2),
            steel(OrePrefixes.ring, 1));
        assemble(
            c,
            GTITItemList.LattePouch.get(1),
            "latte_pouch",
            7,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Conveyor_Module_LV.get(1),
            new ItemStack(Items.leather, 2),
            steel(OrePrefixes.spring, 1));
    }

    private static void trade(ProbeContext c, NekoTradeData stock, boolean live, String id, int order, Kind output,
        int count, String currency, int price) {
        trade(c, stock, live, id, order, new ItemStack(LatteSupply.item(output), count), currency, price);
    }

    private static void trade(ProbeContext c, NekoTradeData stock, boolean live, String id, int order,
        ItemStack expected, String currency, int price) {
        String label = id + " " + price + " " + currency + " -> " + expected;
        NekoTradeEntry entry = null;
        int found = 0;
        if (stock != null) for (NekoTradeEntry row : stock.getTrades()) {
            if (!id.equals(row.getId())) continue;
            entry = row;
            found++;
        }
        boolean exact = found == 1 && entry.getTabId() == 3
            && entry.getOrderId() == order
            && entry.getCurrency() != null
            && currency.equals(
                entry.getCurrency()
                    .getType())
            && entry.getCurrency()
                .getAmount() == price
            && entry.getFromItems()
                .isEmpty()
            && entry.getToItems()
                .size() == 1
            && ItemStack.areItemStacksEqual(
                entry.getToItems()
                    .get(0)
                    .toItemStack(),
                expected);
        c.check("latte-stock-" + id, exact, label);
        if (!live) return;

        // Presets remap source IDs and tab numbers. Use the installed base page and its real V2 records.
        NekoTradeGroup selected = null;
        int matches = 0;
        for (NekoTradeGroup group : NekoTradeDatabase.INSTANCE.getAllTradeGroups()
            .values()) {
            if (!DefaultTradeSources.BASE_ID.equals(TradePresetLayout.builtinId(group.getTabId()))
                || group.getOrderId() != order
                || group.getTrades()
                    .size() != 1)
                continue;
            NekoTrade candidate = group.getTrades()
                .get(0);
            if (candidate.getToItems()
                .size() != 1
                || candidate.getToItems()
                    .get(0)
                    .getBaseStack() == null
                || !expected.isItemEqual(
                    candidate.getToItems()
                        .get(0)
                        .getBaseStack()))
                continue;
            selected = group;
            matches++;
        }
        boolean ready = matches == 1 && selected.hasNoConditions()
            && selected.getCooldown() == 0
            && selected.getMaxTrades() == -1;
        c.check("latte-installed-" + id, ready, label + ", matching runtime groups=" + matches);
        if (!ready) return;
        NekoTrade trade = selected.getTrades()
            .get(0);
        NekoWallet wallet = new NekoWallet();
        wallet.addCount(currency, price - 1);
        boolean shortRejected = NekoTradeMatcher.plan(trade, wallet, EMPTY) == null;
        wallet.addCount(currency, 1);
        NekoTradeMatcher.Plan plan = NekoTradeMatcher.plan(trade, wallet, EMPTY);
        boolean payable = trade.isPureCurrencyTrade() && Collections.singletonMap(currency, price)
            .equals(trade.getCurrencyCosts())
            && plan != null
            && plan.supplies.size() == 1
            && currency.equals(plan.supplies.get(0).currency)
            && plan.consumed[0] == price
            && wallet.getCount(currency) == price;
        c.check("latte-price-" + id, shortRejected && payable, label + ", one coin short rejected=" + shortRejected);
        List<NekoBigItemStack> results = NekoTradeMatcher.rollOutputs(trade, new Random(0));
        List<ItemStack> stacks = results != null && results.size() == 1 ? results.get(0)
            .getCombinedStacks() : Collections.emptyList();
        c.check(
            "latte-output-" + id,
            stacks.size() == 1 && ItemStack.areItemStacksEqual(stacks.get(0), expected)
                && trade.getToItems()
                    .get(0)
                    .getAlternatives()
                    .isEmpty(),
            label + ", native output selection and stack splitting");
    }

    // The full executor writes player history. Match a private wallet with no player, inventory or ME connection.
    private static final NekoTradeExecutor.InputSlotAccessor EMPTY = new NekoTradeExecutor.InputSlotAccessor() {

        @Override
        public ItemStack[] getCopyOfInputs() {
            return new ItemStack[0];
        }

        @Override
        public void setInputs(ItemStack[] inputs) {
            throw new IllegalStateException("Read-only trade probe");
        }
    };

    private static boolean product(ItemStack stack, Kind kind, int amount) {
        return LatteSupply.kind(stack) == kind && stack.getItem() == LatteSupply.item(kind)
            && stack.getItemDamage() == 0
            && stack.stackSize == amount
            && !stack.hasTagCompound();
    }

    private static InventoryCrafting grid() {
        return new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return false;
            }
        }, 3, 3);
    }

    private static void craftEquipment(ProbeContext c) {
        ItemStack leaf = new ItemStack(Blocks.leaves);
        ItemStack wool = new ItemStack(Blocks.wool);
        ItemStack plate = steel(OrePrefixes.plate, 1);
        ItemStack ring = steel(OrePrefixes.ring, 1);
        ItemStack string = new ItemStack(Items.string);
        ItemStack hide = new ItemStack(Items.leather);
        ItemStack feather = new ItemStack(Items.feather);
        ItemStack coin = GTITItemList.NekoCoin.get(1);
        craft(c, "plume", GTITItemList.LattePlume.get(1), 4, feather, null, feather, string, coin, string, null, ring);
        craft(c, "clover", GTITItemList.LatteClover.get(1), 4, null, leaf, null, leaf, coin, leaf, ring, leaf, ring);
        craft(c, "scarf", GTITItemList.LatteScarf.get(1), 4, wool, wool, wool, hide, coin, hide, string, null, string);
        craft(c, "shield", GTITItemList.LatteShield.get(1), 4, plate, plate, plate, wool, coin, wool, hide, ring, hide);
    }

    private static void craftCafe(ProbeContext c) {
        ItemStack paper = new ItemStack(Items.paper);
        ItemStack coffee = crop("cropCoffee");
        ItemStack rice = crop("cropRice");
        ItemStack egg = new ItemStack(Items.egg);
        ItemStack wheat = new ItemStack(Items.wheat);
        ItemStack sugar = new ItemStack(Items.sugar);
        ItemStack milk = new ItemStack(Items.milk_bucket);
        ItemStack fish = new ItemStack(Items.cooked_fished);
        craft(
            c,
            LatteCafe.Kind.ROAST,
            6,
            coffee,
            coffee,
            coffee,
            null,
            paper,
            null,
            null,
            new ItemStack(Items.coal, 1, 1));
        craft(c, LatteCafe.Kind.CREAM, 3, sugar, milk, sugar, paper, paper, paper);
        c.check(
            "cafe-bucket",
            milk.getItem()
                .hasContainerItem(milk)
                && ItemStack.areItemStacksEqual(
                    milk.getItem()
                        .getContainerItem(milk),
                    new ItemStack(Items.bucket)),
            "The milk bucket supplies its single native empty container");
        craft(
            c,
            LatteCafe.Kind.DRIED,
            2,
            fish,
            GTOreDictUnificator.get(OrePrefixes.dustTiny, Materials.Salt, 1),
            fish,
            null,
            paper);
        craft(
            c,
            LatteCafe.Kind.FILLET,
            2,
            null,
            wheat,
            null,
            wheat,
            new ItemStack(Items.cooked_fished, 1, 1),
            wheat,
            null,
            paper);
        craft(c, LatteCafe.Kind.CUSTARD, 2, egg, GTITItemList.LatteCream.get(1), egg, null, paper);
        craft(c, LatteCafe.Kind.ROLL, 2, egg, new ItemStack(Blocks.pumpkin), egg, null, paper);
        craft(c, LatteCafe.Kind.ONIGIRI, 2, rice, new ItemStack(Items.cooked_chicken), rice, null, paper);
        craft(c, LatteCafe.Kind.WAFER, 3, null, wheat, null, wheat, sugar, wheat, null, paper);
    }

    private static ItemStack crop(String id) {
        for (ItemStack value : OreDictionary.getOres(id)) {
            if (value == null || value.getItem() == null) continue;
            ItemStack sample = value.copy();
            sample.stackSize = 1;
            if (sample.getItemDamage() == OreDictionary.WILDCARD_VALUE) sample.setItemDamage(0);
            return sample;
        }
        throw new IllegalStateException("Missing crop for recipe " + id);
    }

    private static void craft(ProbeContext c, LatteCafe.Kind kind, int count, ItemStack... slots) {
        int paper = -1;
        for (int i = 0; i < slots.length; i++) if (slots[i] != null && slots[i].getItem() == Items.paper) paper = i;
        craft(c, kind.id(), new ItemStack(LatteCafe.item(kind), count), paper, slots);
    }

    private static void craft(ProbeContext c, String id, ItemStack expected, int required, ItemStack... slots) {
        InventoryCrafting grid = grid();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) continue;
            grid.setInventorySlotContents(i, slots[i].copy());
        }
        CraftingManager manager = CraftingManager.getInstance();
        ItemStack output = manager.findMatchingRecipe(grid, c.world());
        grid.setInventorySlotContents(required, null);
        ItemStack incomplete = manager.findMatchingRecipe(grid, c.world());
        c.check(
            "craft-" + id,
            ItemStack.areItemStacksEqual(output, expected) && (incomplete == null || !expected.isItemEqual(incomplete)),
            "Full registry result " + output + ", missing " + slots[required] + " must not produce " + id);
    }

    private static void craftPack(ProbeContext c) {
        InventoryCrafting grid = grid();
        for (int slot : new int[] { 0, 2, 6, 7, 8 }) grid.setInventorySlotContents(slot, new ItemStack(Items.leather));
        grid.setInventorySlotContents(1, new ItemStack(Items.string));
        grid.setInventorySlotContents(3, steel(OrePrefixes.ring, 1));
        grid.setInventorySlotContents(5, steel(OrePrefixes.ring, 1));
        CraftingManager recipes = CraftingManager.getInstance();
        boolean needsCoin = LatteSupply.kind(recipes.findMatchingRecipe(grid, c.world())) != Kind.PACK;
        grid.setInventorySlotContents(4, GTITItemList.NekoCoin.get(1));
        ItemStack output = recipes.findMatchingRecipe(grid, c.world());
        int registered = 0;
        boolean direct = false;
        StringBuilder detail = new StringBuilder();
        for (IRecipe candidate : recipes.getRecipeList()) {
            ItemStack advertised = candidate.getRecipeOutput();
            if (LatteSupply.kind(advertised) != Kind.PACK) continue;
            registered++;
            boolean matches = candidate.matches(grid, c.world());
            ItemStack result = matches ? candidate.getCraftingResult(grid) : null;
            direct |= product(result, Kind.PACK, 1);
            if (registered > 3) continue;
            detail.append(" ")
                .append(
                    candidate.getClass()
                        .getName())
                .append(" -> ")
                .append(advertised)
                .append(", matches=")
                .append(matches)
                .append(", crafted=")
                .append(result);
            if (candidate instanceof ShapedRecipes) {
                ShapedRecipes shaped = (ShapedRecipes) candidate;
                detail.append(", shape=")
                    .append(shaped.recipeWidth)
                    .append("x")
                    .append(shaped.recipeHeight)
                    .append(", ingredients=")
                    .append(Arrays.toString(shaped.recipeItems));
            }
        }
        c.check(
            "latte-pack-registry",
            direct,
            "Pack recipes=" + registered
                + "/"
                + recipes.getRecipeList()
                    .size()
                + detail);
        c.check(
            "latte-pack-crafting",
            needsCoin && product(output, Kind.PACK, 1),
            "5 leather, 1 string, 2 steel rings, 1 coin; empty center rejected=" + needsCoin + ", output=" + output);
    }

    private static ItemStack steel(OrePrefixes prefix, int count) {
        return GTOreDictUnificator.get(prefix, Materials.Steel, count);
    }

    private static void assemble(ProbeContext c, Kind output, int circuit, int ticks, ItemStack... parts) {
        assemble(c, new ItemStack(LatteSupply.item(output)), output.id(), circuit, ticks, parts);
    }

    private static void assemble(ProbeContext c, ItemStack output, String name, int circuit, int ticks,
        ItemStack... parts) {
        ItemStack[] inputs = Arrays.copyOf(parts, parts.length + 1);
        inputs[parts.length] = ItemList.Circuit_Integrated.getWithDamage(1, circuit);
        FluidStack tin = Materials.Tin.getMolten(144);
        GTRecipe recipe = RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(inputs)
            .fluids(tin)
            .voltage(TierEU.RECIPE_LV)
            .find();
        String key = "latte-assembler-" + name;
        String label = "Circuit " + circuit + ", " + Arrays.toString(inputs) + ", molten tin 144 L";
        // Compare the raw backend to the normal LV lookup. A direct hit never excuses a missing machine recipe.
        int registered = 0;
        GTRecipe direct = null;
        StringBuilder detail = new StringBuilder();
        for (GTRecipe candidate : RecipeMaps.assemblerRecipes.getAllRecipes()) {
            if (candidate.mOutputs.length == 0 || candidate.mOutputs[0] == null
                || !output.isItemEqual(candidate.mOutputs[0])) continue;
            registered++;
            boolean matches = candidate.isRecipeInputEqual(false, new FluidStack[] { tin }, inputs);
            if (matches && candidate.mEnabled && !candidate.mFakeRecipe) direct = candidate;
            if (registered > 3) continue;
            detail.append(" inputs=")
                .append(Arrays.toString(candidate.mInputs))
                .append(", outputs=")
                .append(Arrays.toString(candidate.mOutputs))
                .append(", matches=")
                .append(matches)
                .append(", enabled=")
                .append(candidate.mEnabled)
                .append(", fake=")
                .append(candidate.mFakeRecipe)
                .append(", EU/t=")
                .append(candidate.mEUt)
                .append(", ticks=")
                .append(candidate.mDuration);
            for (FluidStack fluid : candidate.mFluidInputs) {
                if (fluid != null) detail.append(", ")
                    .append(
                        fluid.getFluid()
                            .getName())
                    .append("=")
                    .append(fluid.amount);
            }
        }
        c.check(
            key + "-registry",
            direct != null,
            "Candidates=" + registered
                + "/"
                + RecipeMaps.assemblerRecipes.getAllRecipes()
                    .size()
                + detail);
        boolean exact = recipe != null && recipe.mEnabled
            && !recipe.mFakeRecipe
            && recipe.mEUt == TierEU.RECIPE_LV
            && recipe.mDuration == ticks
            && recipe.mInputs.length == inputs.length
            && recipe.mOutputs.length == 1
            && recipe.mFluidOutputs.length == 0
            && recipe.mFluidInputs.length == 1
            && recipe.mFluidInputs[0].isFluidEqual(tin)
            && recipe.mFluidInputs[0].amount == 144
            && recipe.getOutputChance(0) == 10000
            && recipe.getFluidInputChance(0) == 10000
            && ItemStack.areItemStacksEqual(recipe.getOutput(0), output);
        c.check(
            key,
            exact,
            label + (recipe == null ? " missing"
                : " -> " + recipe.getOutput(0) + ", " + recipe.mEUt + " EU/t, " + recipe.mDuration + " ticks"));
        if (exact) checkCost(c, key, recipe, tin, inputs, parts);
        else if (direct != null) checkCost(c, key + "-direct-only", direct, tin, inputs, parts);
    }

    private static void checkCost(ProbeContext c, String key, GTRecipe recipe, FluidStack tin, ItemStack[] inputs,
        ItemStack[] parts) {
        boolean positive = recipe.isRecipeInputEqual(false, new FluidStack[] { tin }, inputs);
        boolean needsCircuit = !recipe.isRecipeInputEqual(false, new FluidStack[] { tin }, parts);
        boolean needsTin = !recipe.isRecipeInputEqual(false, new FluidStack[] { Materials.Tin.getMolten(143) }, inputs);
        ItemStack[] wrong = inputs.clone();
        wrong[parts.length] = ItemList.Circuit_Integrated.getWithDamage(1, 24);
        boolean needsProgram = !recipe.isRecipeInputEqual(false, new FluidStack[] { tin }, wrong);
        // Only these probe-local copies are consumed. The circuit is a reusable program, never an ingredient.
        boolean consumed = recipe.isRecipeInputEqual(true, new FluidStack[] { tin }, inputs);
        boolean exhausted = true;
        for (int i = 0; i < parts.length; i++) exhausted &= inputs[i].stackSize == 0;
        c.check(
            key + "-cost",
            positive && needsCircuit
                && needsProgram
                && needsTin
                && consumed
                && exhausted
                && inputs[parts.length].stackSize == 1
                && tin.amount == 0,
            "Matched=" + positive
                + ", consumed="
                + consumed
                + ", ingredients exhausted="
                + exhausted
                + ", no circuit rejected="
                + needsCircuit
                + ", circuit 24 rejected="
                + needsProgram
                + ", 143 L rejected="
                + needsTin
                + ", remaining="
                + Arrays.toString(inputs)
                + ", tin="
                + tin.amount);
    }
}

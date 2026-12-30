// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.recipe;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.ShapedOreRecipe;

import com.miaokatze.gtit.common.api.enums.GTITItemList;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

final class LatteSupplyRecipes {

    private LatteSupplyRecipes() {}

    static void register() {
        GameRegistry.addShapedRecipe(
            GTITItemList.LattePack.get(1),
            "LSL",
            "RCR",
            "LLL",
            'L',
            Items.leather,
            'S',
            Items.string,
            'R',
            steel(OrePrefixes.ring, 1),
            'C',
            GTITItemList.NekoCoin.get(1));
        GameRegistry.addShapedRecipe(
            GTITItemList.LattePlume.get(1),
            "F F",
            "SCS",
            " R ",
            'F',
            Items.feather,
            'S',
            Items.string,
            'C',
            GTITItemList.NekoCoin.get(1),
            'R',
            steel(OrePrefixes.ring, 1));
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteClover.get(1),
            " L ",
            "LCL",
            "RLR",
            'L',
            new ItemStack(Blocks.leaves, 1, 0),
            'C',
            GTITItemList.NekoCoin.get(1),
            'R',
            steel(OrePrefixes.ring, 1));
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteScarf.get(1),
            "WWW",
            "LCL",
            "S S",
            'W',
            new ItemStack(Blocks.wool, 1, 0),
            'L',
            Items.leather,
            'C',
            GTITItemList.NekoCoin.get(1),
            'S',
            Items.string);
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteShield.get(1),
            "PPP",
            "WCW",
            "LRL",
            'P',
            steel(OrePrefixes.plate, 1),
            'W',
            new ItemStack(Blocks.wool, 1, 0),
            'C',
            GTITItemList.NekoCoin.get(1),
            'L',
            Items.leather,
            'R',
            steel(OrePrefixes.ring, 1));

        assemble(
            GTITItemList.LatteSentinel,
            1,
            200,
            GTITItemList.NekoCoin.get(8),
            steel(OrePrefixes.plate, 2),
            new ItemStack(Items.leather),
            ItemList.Sensor_LV.get(1),
            steel(OrePrefixes.spring, 1));
        assemble(
            GTITItemList.LatteFrame,
            3,
            300,
            GTITItemList.LattePack.get(1),
            steel(OrePrefixes.ring, 2),
            new ItemStack(Items.leather, 4),
            ItemList.Conveyor_Module_LV.get(1));
        assemble(
            GTITItemList.LatteMagnet,
            4,
            200,
            GTITItemList.NekoCoin.get(4),
            GTOreDictUnificator.get(OrePrefixes.stick, Materials.SteelMagnetic, 2),
            steel(OrePrefixes.ring, 1),
            new ItemStack(Items.redstone, 2));
        assemble(
            GTITItemList.LatteBasket,
            5,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Robot_Arm_LV.get(1),
            new ItemStack(Items.leather, 2),
            steel(OrePrefixes.ring, 2));
        assemble(
            GTITItemList.LatteLens,
            6,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Sensor_LV.get(1),
            new ItemStack(Blocks.glass_pane, 2),
            steel(OrePrefixes.ring, 1));
        assemble(
            GTITItemList.LattePouch,
            7,
            200,
            GTITItemList.NekoCoin.get(4),
            ItemList.Conveyor_Module_LV.get(1),
            new ItemStack(Items.leather, 2),
            steel(OrePrefixes.spring, 1));
        assemble(
            GTITItemList.LatteBrewer,
            8,
            300,
            GTITItemList.NekoCoin.get(4),
            ItemList.Electric_Pump_LV.get(1),
            steel(OrePrefixes.plate, 2),
            new ItemStack(Blocks.glass_pane, 2),
            new ItemStack(Items.redstone, 2));
        cafe();
    }

    private static void cafe() {
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                GTITItemList.LatteRoast.get(6),
                "CCC",
                " P ",
                " F ",
                'C',
                "cropCoffee",
                'P',
                Items.paper,
                'F',
                new ItemStack(Items.coal, 1, 1)));
        // Vanilla crafting returns the milk bucket's container. Do not issue a second bucket.
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteCream.get(3),
            "SMS",
            "PPP",
            'S',
            Items.sugar,
            'M',
            Items.milk_bucket,
            'P',
            Items.paper);
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteDried.get(2),
            "FSF",
            " P ",
            'F',
            new ItemStack(Items.cooked_fished, 1, 0),
            'S',
            GTOreDictUnificator.get(OrePrefixes.dustTiny, Materials.Salt, 1),
            'P',
            Items.paper);
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteFillet.get(2),
            " W ",
            "WFW",
            " P ",
            'W',
            Items.wheat,
            'F',
            new ItemStack(Items.cooked_fished, 1, 1),
            'P',
            Items.paper);
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteCustard.get(2),
            "ECE",
            " P ",
            'E',
            Items.egg,
            'C',
            GTITItemList.LatteCream.get(1),
            'P',
            Items.paper);
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteRoll.get(2),
            "EGE",
            " P ",
            'E',
            Items.egg,
            'G',
            new ItemStack(Blocks.pumpkin, 1, 0),
            'P',
            Items.paper);
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                GTITItemList.LatteOnigiri.get(2),
                "RCR",
                " P ",
                'R',
                "cropRice",
                'C',
                Items.cooked_chicken,
                'P',
                Items.paper));
        GameRegistry.addShapedRecipe(
            GTITItemList.LatteWafer.get(3),
            " W ",
            "WSW",
            " P ",
            'W',
            Items.wheat,
            'S',
            Items.sugar,
            'P',
            Items.paper);
    }

    private static ItemStack steel(OrePrefixes form, int count) {
        return GTOreDictUnificator.get(form, Materials.Steel, count);
    }

    private static void assemble(GTITItemList output, int circuit, int ticks, ItemStack... parts) {
        GTValues.RA.stdBuilder()
            .itemInputs(parts)
            .circuit(circuit)
            .itemOutputs(output.get(1))
            .fluidInputs(Materials.Tin.getMolten(144))
            .duration(ticks)
            .eut(TierEU.RECIPE_LV)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}

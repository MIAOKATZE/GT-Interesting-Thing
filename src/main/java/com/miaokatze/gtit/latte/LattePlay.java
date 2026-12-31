// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtit.latte.LatteChannel.Cue;

import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;

/** Show her an ordinary object. The object stays in the owner's hand, even in survival. */
public final class LattePlay {

    private LattePlay() {}

    public static boolean accepts(ItemStack stack) {
        return reaction(stack) != null;
    }

    private static Cue reaction(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0 || stack.getItem() == null) return null;
        Item item = stack.getItem();
        if (item == Items.feather) return Cue.FEATHER;
        if (item == Items.string || item == Item.getItemFromBlock(Blocks.wool)) return Cue.THREAD;
        if (item == Items.book || item == Items.paper) return Cue.READING;
        if (item == Items.compass || item == Items.map || item == Items.filled_map) return Cue.OUTING;
        if (item == Items.snowball || item == Items.slime_ball) return Cue.BALL;
        // Showing the numbered selector must never invoke its use handler or change its configuration.
        if (item instanceof ItemIntegratedCircuit && GTUtility.isAnyIntegratedCircuit(stack)) return Cue.CIRCUIT;
        if (item == Items.clock) return Cue.TICKING;
        if (item == Items.fishing_rod) return Cue.ROD;
        if (item == Item.getItemFromBlock(Blocks.red_flower) || item == Item.getItemFromBlock(Blocks.yellow_flower))
            return Cue.FLOWER;
        if (item == Items.diamond || item == Items.emerald || item == Items.gold_nugget) return Cue.SPARKLE;
        if (item instanceof LatteCharm charm) return switch (charm.kind) {
            case PLUME -> Cue.FEATHER;
            case RIBBON, KNOT -> Cue.THREAD;
            case CLOVER, MAPLE -> Cue.FLOWER;
            case BREWER, GRINDER, FROTHER, FLASK -> Cue.AROMA;
            case BELL -> Cue.BELL;
            case STAR, PEARL, LENS, PRESERVE, RESERVE -> Cue.SPARKLE;
            default -> null;
        };
        LatteCafe.Kind ingredient = LatteCafe.kind(stack);
        if (ingredient == LatteCafe.Kind.ROAST || ingredient == LatteCafe.Kind.CREAM) return Cue.AROMA;
        return null;
    }

    static void react(LatteSession session, ItemStack stack) {
        Cue cue = reaction(stack);
        if (cue == null) return;
        LattePose pose = switch (cue) {
            case FLOWER, AROMA -> LattePose.SMELL;
            case THREAD, FEATHER, ROD, BALL -> LattePose.TEASE;
            case BELL, OUTING, READING, TICKING, CIRCUIT -> LattePose.TALK;
            default -> LattePose.PET;
        };
        session.act(pose, pose == LattePose.PET ? 32 : 36, cue);
        session.remember(LatteGrowth.PLAY, LatteWishes.toy(cue));
    }
}

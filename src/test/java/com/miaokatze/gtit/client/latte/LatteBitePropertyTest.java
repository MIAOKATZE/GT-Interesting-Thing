// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static org.junit.jupiter.api.Assertions.*;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtit.latte.LatteActor.Beat;
import com.miaokatze.gtit.latte.LatteActor.Grip;

class LatteBitePropertyTest {

    private static ItemStack display(int speed) {
        ItemStack stack = new ItemStack(new Item() {

            @Override
            public boolean requiresMultipleRenderPasses() {
                return false;
            }

            @Override
            public int getRenderPasses(int damage) {
                return 0;
            }

            @Override
            public int getMaxItemUseDuration(ItemStack weapon) {
                return 72000;
            }
        });
        NBTTagCompound parts = new NBTTagCompound();
        parts.setInteger("DrawSpeed", speed);
        stack.setTagInfo("InfiTool", parts);
        return stack;
    }

    @Property(tries = 80)
    void nativeLayerTimeFollowsTheActualPullWithoutWritingToTheWatcher(@ForAll @IntRange(min = 1, max = 100) int speed,
        @ForAll @IntRange(min = 0, max = 100) int percent) {
        ItemStack stack = display(speed);
        NBTTagCompound original = (NBTTagCompound) stack.getTagCompound()
            .copy();
        LatteBattlePose pose = allocate(LatteBattlePose.class);
        pose.bowPull = percent / 100F;
        assertEquals(10, LatteBite.layers(stack));
        for (Grip grip : new Grip[] { Grip.BOW, Grip.CROSSBOW }) {
            pose.grip = grip;
            for (Beat beat : Beat.values()) {
                pose.beat = beat;
                int expected = beat == Beat.AIM || beat == Beat.LOAD ? 72000 - Math.round(speed * pose.bowPull) : -1;
                assertEquals(expected, LatteBite.useRemaining(stack, pose));
            }
        }
        assertEquals(original, stack.getTagCompound());
    }

    @Test
    void preloadedBoltsAndToolsWithoutDrawDataKeepTheirStaticIcons() {
        LatteBattlePose pose = allocate(LatteBattlePose.class);
        pose.grip = Grip.CROSSBOW;
        pose.beat = Beat.AIM;
        pose.bowPull = .5F;
        ItemStack loaded = display(18);
        loaded.getTagCompound()
            .getCompoundTag("InfiTool")
            .setBoolean("Loaded", true);
        assertEquals(-1, LatteBite.useRemaining(loaded, pose));
        assertEquals(-1, LatteBite.useRemaining(display(0), pose));
        assertEquals(-1, LatteBite.useRemaining(display(72001), pose));
        assertEquals(-1, LatteBite.useRemaining(display(12), null));
        assertEquals(1, LatteBite.layers(new ItemStack(new Item())));
    }
}

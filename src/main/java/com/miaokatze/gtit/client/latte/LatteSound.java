// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtit.latte.LattePose;

/** Short local effects. Their gain follows the game's player sound level. */
final class LatteSound extends PositionedSound {

    private static long lastTouch;

    private LatteSound(ResourceLocation sound, float gain, float pitch) {
        super(sound);
        volume = gain;
        field_147663_c = pitch;
        field_147666_i = ISound.AttenuationType.NONE;
    }

    static String effect(int age) {
        if (age == 0) return "seal";
        if (age == LattePose.RESCUE_LAND - 4) return "landing";
        if (age == 12) return "oath";
        return null;
    }

    static void rescue(int age) {
        String effect = effect(age);
        if (effect == null || !LatteCursorSettings.current().rescueSounds) return;
        // The landing sample carries .2 s of incoming air. Its initial transient lands on tick 6.
        float gain = switch (effect) {
            case "seal" -> .42F;
            case "landing" -> .69F;
            default -> .51F;
        };
        play(effect, gain, 1);
    }

    static void touch(boolean key, boolean right) {
        if (!LatteCursorSettings.current().cursorSounds) return;
        long now = System.nanoTime();
        if (lastTouch != 0 && now - lastTouch < 95_000_000L) return;
        lastTouch = now;
        play(key ? "key" : "paw", key ? .23F : .26F, right ? 1.06F : .97F);
    }

    private static void play(String effect, float gain, float pitch) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.gameSettings.getSoundLevel(SoundCategory.MASTER) <= 0) return;
        ResourceLocation sound = new ResourceLocation("gtit", "latte." + effect);
        if (mc.getSoundHandler()
            .getSound(sound) != null)
            mc.getSoundHandler()
                .playSound(new LatteSound(sound, gain, pitch));
    }
}

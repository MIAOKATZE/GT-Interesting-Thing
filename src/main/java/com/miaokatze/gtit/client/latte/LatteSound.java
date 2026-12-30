// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtit.latte.LattePose;

/** Short local effects. Their gain follows the game's player sound level. */
final class LatteSound extends PositionedSound {

    private static long lastTouch, lastMotion;
    private static int previous;
    private static final String[] PLAY = { "", "spring", "settle", "stars", "latch", "catch" };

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

    static void respond(LatteCursorSession s) {
        LatteCursorSettings options = s.options;
        if (!options.cursorSounds || options.volume == 0 || s.motion == 0 && s.cue == 0) return;
        long now = s.now;
        if (lastTouch != 0 && now - lastTouch < 75_000_000L) return;
        float scale = options.volume * .01F;
        if (s.motion != 0 && options.motionSounds) {
            if (!canFollow(previous, s.motion, now - lastMotion)) return;
            lastMotion = lastTouch = now;
            previous = s.motion;
            play(PLAY[s.motion], .71F * scale, 1);
        } else if (s.cue != 0) {
            lastTouch = now;
            boolean key = LatteGesture.keyboard(s.cue);
            boolean right = LatteGesture.right(s.cue) || s.cue == LatteGesture.OTHER
                || s.cue == LatteGesture.SHIFT_RIGHT
                || s.cue == LatteGesture.PAT;
            play(key ? "key" : "paw", (key ? .7F : .8F) * scale, right ? 1.06F : .97F);
        }
    }

    static boolean canFollow(int first, int next, long elapsed) {
        if (first == 0 || elapsed < 0) return true;
        boolean paired = first == LatteCursorSession.JUMP && next == LatteCursorSession.LAND
            || first == LatteCursorSession.LAND && next == LatteCursorSession.JUMP
            || first == LatteCursorSession.OPEN && next == LatteCursorSession.CATCH;
        return elapsed >= (paired ? 105_000_000L : 340_000_000L);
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

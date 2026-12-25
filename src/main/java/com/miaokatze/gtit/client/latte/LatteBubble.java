// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.utils.Alignment;
import com.miaokatze.gtit.client.latte.LatteBubbleTiming.Tone;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;
import com.miaokatze.miaoui.template.MiaoPageStyle;

/** A single short, owner-only caption. A hidden HUD never plays a queue of stale sounds. */
final class LatteBubble {

    private final LatteLines voices = new LatteLines();
    private UiSkin skin;
    private MiaoPageStyle style;
    private String[] lines;
    private LatteBubbleTiming timing;
    private int age;
    private int created;
    private int lastMeow = -LatteBubbleTiming.COOLDOWN;
    private int width;
    private int x0, x1, y0, y1;
    private boolean audible;
    private Cue current;
    private boolean book;
    private boolean inWorld;

    void clear() {
        dismiss();
        voices.reset();
        lastMeow = -LatteBubbleTiming.COOLDOWN;
    }

    private void dismiss() {
        lines = null;
        timing = null;
        current = null;
        book = inWorld = false;
    }

    boolean active() {
        return lines != null;
    }

    boolean worldReply() {
        return inWorld;
    }

    boolean bookReply() {
        return book;
    }

    void clearBookReply() {
        if (book) dismiss();
    }

    private static boolean important(Cue cue) {
        return switch (cue) {
            case WELCOME, GROW, WORRY -> true;
            default -> LatteBubbleTiming.instant(cue);
        };
    }

    /** Concern only fires once per injury. An idle reply must yield immediately, without queuing a replay. */
    static boolean replaces(Cue active, Cue next, int elapsed, boolean inBook) {
        if (active == null || next == Cue.RESCUE) return true;
        if (active == Cue.RESCUE) return false;
        if (important(next)) return true;
        if (active == Cue.WORRY && elapsed < 36) return false;
        if (inBook) return true;
        return important(active) ? elapsed >= 48 : elapsed >= 20 || LatteBubbleTiming.bookCue(next);
    }

    void accept(View view, int time, boolean inBook, boolean atActor) {
        audible = view.voice != 2;
        if (view.cue == Cue.SHOW) dismiss();
        // An unmounted companion can answer in person. A following sync must not cancel her sentence.
        if ((book || inWorld) && (view.cue == Cue.SYNC || view.cue == Cue.MEMORY)) return;
        if (!inBook && !atActor && !view.mounted) {
            dismiss();
            return;
        }
        if (view.cue == Cue.SYNC || view.cue == Cue.SHOW || view.cue == Cue.MEMORY) return;
        if (!replaces(current, view.cue, time - created, inBook)) return;
        String text = voices.phrase(view);
        if (text == null) return;
        book = inBook;
        inWorld = atActor;
        lines = text.split("\\|", 2);
        timing = new LatteBubbleTiming(
            view.cue,
            LatteBubbleTiming.lineForm(view.cue, view.appearance, view.form),
            view.stay,
            text);
        width = 0;
        age = -1;
        current = view.cue;
        created = time;
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        for (String line : lines) width = Math.max(width, font.getStringWidth(line));
    }

    void tick(int time, boolean visible) {
        if (lines == null) return;
        if (!visible || age + 1 >= timing.length()) {
            dismiss();
            return;
        }
        age++;
        if (!audible) return;
        Tone tone = book ? timing.bookSound(age, time - lastMeow) : timing.sound(age, time - lastMeow);
        if (tone == null) return;
        if (tone.meow()) lastMeow = time;
        play(tone);
    }

    private static void play(Tone tone) {
        ResourceLocation sound = new ResourceLocation("gtit", "latte." + tone.clip);
        Minecraft.getMinecraft()
            .getSoundHandler()
            .playSound(new PositionedSoundRecord(sound, tone.volume, tone.pitch, 0F, 0F, 0F) {

                @Override
                public ISound.AttenuationType getAttenuationType() {
                    return ISound.AttenuationType.NONE;
                }
            });
    }

    private MiaoPageStyle palette() {
        Minecraft mc = Minecraft.getMinecraft();
        UiSkin next = V8Skins.nekoAt(mc.theWorld == null ? 0 : mc.theWorld.getWorldTime());
        if (skin != next) {
            skin = next;
            style = new MiaoPageStyle(new UiSkin.Context(skin));
        }
        return style;
    }

    boolean contains(int x, int y) {
        return x >= x0 && x < x1 && y >= y0 && y < y1;
    }

    void draw(int minX, int maxX, int center, int bottom, String hint) {
        x0 = x1 = 0;
        if (book || inWorld || maxX - minX < 40 || bottom < 37) return;
        paint(minX, maxX, center, bottom, hint);
    }

    /** Same delivery and timing as the HUD, with vanilla nameplate orientation and normal terrain occlusion. */
    void drawWorld(double x, double y, double z, float yaw, float pitch, float scale) {
        if (!inWorld || lines == null || age < 0) return;
        GL11.glPushMatrix();
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glTranslated(x, y, z);
            GL11.glRotatef(-yaw, 0, 1, 0);
            GL11.glRotatef(pitch, 1, 0, 0);
            GL11.glScalef(-scale, -scale, scale);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(false);
            paint(-95, 95, 0, 0, null);
            x0 = x1 = 0;
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    private void paint(int minX, int maxX, int center, int bottom, String hint) {
        boolean talking = lines != null && age >= 0;
        if (!talking && hint == null) return;
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        String help = talking ? null : LatteClient.tr("cursor." + hint);
        int wanted = talking ? width : font.getStringWidth(help);
        int size = Math.min(maxX - minX - 4, wanted + 14);
        int left = Math.max(minX + 2, Math.min(maxX - size - 2, center - size / 2));
        int top = bottom - (talking ? lines.length : 1) * 11 - 14;
        x0 = left;
        x1 = left + size;
        y0 = top;
        y1 = bottom;
        frame(center, left, left + size, top, bottom);
        if (!talking) {
            UiBehaviors
                .drawFittedSingleLine(help, left + 4, top + 4, size - 8, 11, style.ink, false, Alignment.Center, false);
            return;
        }
        int remaining = timing.letters(age);
        int y = top + 5;
        // Scale relative to the complete line so the text never jumps while the letters appear.
        for (String line : lines) {
            if (remaining <= 0) break;
            int pixels = Math.max(1, font.getStringWidth(line));
            float scale = Math.min(1F, (float) (size - 10) / pixels);
            int count = Math.min(remaining, line.length());
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(left + (size - pixels * scale) * .5F, y + 4 * (1 - scale), 0);
                GL11.glScalef(scale, scale, 1);
                font.drawString(count == line.length() ? line : line.substring(0, count), 0, 0, style.ink);
            } finally {
                GL11.glPopMatrix();
            }
            remaining -= line.length();
            y += 11;
        }
    }

    void drawBook(int center, int top) {
        drawBookLine(center, top, lines[timing.bookLine(age, lines.length)]);
    }

    void drawBookLine(int center, int top, String phrase) {
        int half = Math.min(94, (Minecraft.getMinecraft().fontRenderer.getStringWidth(phrase) + 15) / 2);
        frame(center, center - half, center + half, top, top + 21);
        UiBehaviors.drawFittedSingleLine(
            phrase,
            center - half + 6,
            top + 3,
            half * 2 - 12,
            10,
            style.ink,
            false,
            Alignment.Center,
            false);
    }

    private void frame(int center, int left, int right, int top, int bottom) {
        MiaoPageStyle theme = palette();
        int edge = theme.light ? 0xff794939 : theme.accent;
        int fill = theme.light ? 0xfffff4d9 : theme.panel;
        center = Math.max(left + 6, Math.min(right - 6, center));
        Gui.drawRect(left + 2, top + 3, right - 1, bottom - 4, 0x5021142c);
        Gui.drawRect(left + 1, top, right - 1, bottom - 5, edge);
        Gui.drawRect(left, top + 1, right, bottom - 6, edge);
        Gui.drawRect(left + 1, top + 1, right - 1, bottom - 6, fill);
        for (int i = 0; i < 4; i++) {
            Gui.drawRect(center - 4 + i, bottom - 6 + i, center + 4 - i, bottom - 5 + i, edge);
            if (i < 3) Gui.drawRect(center - 3 + i, bottom - 6 + i, center + 3 - i, bottom - 5 + i, fill);
        }
    }
}

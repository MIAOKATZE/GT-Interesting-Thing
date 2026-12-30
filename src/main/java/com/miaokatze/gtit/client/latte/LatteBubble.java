// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.utils.Alignment;
import com.miaokatze.gtit.client.latte.LatteBubbleTiming.Tone;
import com.miaokatze.gtit.latte.LatteChannel.Cue;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.miaoui.core.UiBehaviors;

/** A single short, owner-only caption. A hidden HUD never plays a queue of stale sounds. */
final class LatteBubble {

    private final LatteLines voices = new LatteLines();
    private String[] lines;
    private LatteBubbleTiming timing;
    private int age;
    private int created;
    private int lastMeow = -LatteBubbleTiming.COOLDOWN;
    private int lastWorry = -WORRY_GAP;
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
        lastWorry = -WORRY_GAP;
    }

    void dismiss() {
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
        // Her body still reacts to every serious injury. No repeated warning captions during a rough trip.
        if (view.cue == Cue.WORRY && time - lastWorry < WORRY_GAP) return;
        if (!replaces(current, view.cue, time - created, inBook)) return;
        String text = voices.phrase(view);
        if (text == null) return;
        if (view.cue == Cue.WORRY) lastWorry = time;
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
        // The handbook has a one-line gap above the ears. Keep the setup and answer together when they fit.
        if (book && lines.length == 2) {
            String joined = lines[0] + " " + lines[1];
            if (font.getStringWidth(joined) + 2 * PADDING + MARK <= BOOK_WIDTH) lines = new String[] { joined };
        }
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
        Tone tone = timing.replySound(current, book, age, time - lastMeow);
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

    boolean contains(int x, int y) {
        return x >= x0 && x < x1 && y >= y0 && y < y1;
    }

    void draw(int minX, int maxX, int center, int bottom, String hint) {
        x0 = x1 = 0;
        if (book || inWorld || maxX - minX < 40 || bottom < 37) return;
        paint(minX, maxX, center, bottom, hint);
    }

    /** Same delivery and timing as the HUD, with vanilla nameplate orientation and normal terrain occlusion. */
    void drawWorld(double x, double y, double z, float yaw, float pitch, float scale, boolean dots) {
        if (!dots && (!inWorld || lines == null || age < 0)) return;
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
            paint(-95, 95, 0, 0, dots ? "..." : null);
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
        String help = talking ? null : switch (hint) {
            case "..." -> "...";
            case "open" -> LatteClient
                .tr("cursor.open", LatteBinding.label(Minecraft.getMinecraft().gameSettings.keyBindSneak));
            case "hide" -> LatteClient.tr("cursor.hide", LatteCursorSettings.current().portraitHideSeconds);
            default -> LatteClient.tr("cursor." + hint);
        };
        int wanted = talking ? width : font.getStringWidth(help);
        int size = widthFor(maxX - minX - 4, wanted, talking);
        int left = Math.max(minX + 2, Math.min(maxX - size - 2, center - size / 2));
        int top = bottom - (talking ? lines.length : 1) * 11 - 15;
        x0 = left;
        x1 = left + size;
        y0 = top;
        y1 = bottom;
        int content = frame(talking ? current : null, center, left, size, top, bottom, wanted);
        int textWidth = x1 - PADDING - content;
        if (!talking) {
            if ("...".equals(hint)) x0 = x1 = 0;
            UiBehaviors
                .drawFittedSingleLine(help, content, top + 4, textWidth, 11, INK, false, Alignment.Center, false);
            return;
        }
        // Give both lines the same origin and scale. A partially typed sentence never slides sideways.
        float scale = Math.min(1F, (float) textWidth / Math.max(width, 1));
        int remaining = timing.letters(age);
        int y = top + 5;
        for (String line : lines) {
            if (remaining <= 0) break;
            int count = Math.min(remaining, line.length());
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(content + Math.round((textWidth - width * scale) * .5F), y + 4 * (1 - scale), 0);
                GL11.glScalef(scale, scale, 1);
                font.drawString(count == line.length() ? line : line.substring(0, count), 0, 0, INK);
            } finally {
                GL11.glPopMatrix();
            }
            remaining -= line.length();
            y += 11;
        }
    }

    void drawBook(int center, int top) {
        bookLine(center, top, lines[timing.bookLine(age, lines.length)], current, width);
    }

    void drawBookLine(int center, int top, String phrase) {
        bookLine(center, top, phrase, null, Minecraft.getMinecraft().fontRenderer.getStringWidth(phrase));
    }

    private static void bookLine(int center, int top, String phrase, Cue cue, int wanted) {
        int size = widthFor(BOOK_WIDTH, wanted, cue != null);
        int left = center - size / 2;
        int text = frame(cue, center, left, size, top, top + 23, wanted);
        UiBehaviors.drawFittedSingleLine(
            phrase,
            text,
            top + 3,
            left + size - PADDING - text,
            10,
            INK,
            false,
            Alignment.Center,
            false);
    }

    static void drawHide(int x, int y, int size, boolean hot, boolean pressed) {
        LattePawKey key = LatteModels.pawKey();
        if (key != null) key.draw(x, y, size, hot, pressed);
        else {
            // Keep the control operable when a resource pack only contains the world rig.
            if (size >= 16) Art.BODY.draw(x, y, size, size);
            int pad = size >= 16 ? 3 : 0;
            Art.PAW.draw(x + pad, y + pad + (pressed ? 1 : 0), size - 2 * pad, size - 2 * pad);
        }
    }

    private static final int WORRY_GAP = 60 * 20;
    private static final int INK = 0xff502c29;
    private static final int PADDING = 7;
    private static final int MARK = 14;
    private static final int BOOK_WIDTH = 188;

    /** Drop decoration before shrinking text on compact screens. Keep room for the tail between the corners. */
    static int widthFor(int available, int text, boolean dialogue) {
        int plain = text + 2 * PADDING;
        int desired = dialogue && plain + MARK <= available ? plain + MARK : plain;
        return Math.min(available, Math.max(32, desired));
    }

    static int tailAt(int center, int left, int width) {
        return Math.max(left + 12, Math.min(left + width - 12, center));
    }

    private static int frame(Cue cue, int center, int left, int width, int top, int bottom, int text) {
        int panel = bottom - top - 5;
        Art.BODY.draw(left, top, width, panel);
        Art.TAIL.draw(tailAt(center, left, width) - 6, top + panel - 6, 13, 10);
        if (cue == null || text + 2 * PADDING + MARK > width) return left + PADDING;
        UITexture stamp = switch (cue) {
            case FEED, SATED -> Art.BISCUIT;
            case PET -> Art.HEART;
            case COFFEE -> Art.COFFEE;
            case GROW, WELCOME, SPECIAL, WAVE -> Art.STAR;
            default -> Art.PAW;
        };
        stamp.draw(left + 6, top + (panel - 12) / 2, 11, 10);
        return left + PADDING + MARK;
    }

    /** One small pixel atlas shared by the HUD, the handbook and the in-world billboards. */
    private static final class Art {

        private static final UITexture BODY = tile(0, 0, 24, 20, 8);
        private static final UITexture TAIL = tile(26, 0, 13, 10, 0);
        private static final UITexture PAW = tile(0, 21, 11, 10, 0);
        private static final UITexture BISCUIT = tile(13, 21, 11, 10, 0);
        private static final UITexture HEART = tile(26, 21, 11, 10, 0);
        private static final UITexture STAR = tile(39, 21, 11, 10, 0);
        private static final UITexture COFFEE = tile(52, 21, 11, 10, 0);

        private static UITexture tile(int x, int y, int w, int h, int border) {
            UITexture.Builder texture = UITexture.builder()
                .location("gtit", "textures/latte/reply.png")
                .imageSize(64, 32)
                .subAreaXYWH(x, y, w, h)
                .nonOpaque();
            if (border > 0) texture.adaptable(border);
            return texture.build()
                .withColorOverride(0xffffffff);
        }
    }
}

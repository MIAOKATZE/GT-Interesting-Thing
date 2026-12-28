// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.entity.player.EntityPlayer;

import cpw.mods.fml.relauncher.ReflectionHelper;

/** Read only the rows GuiNewChat will paint, including wrapping and Hodgepodge's compacted lines. */
final class LatteChatClearance {

    private static final Field ROWS = field("field_146253_i", "drawnChatLines");
    private static final Field SCROLL = field("field_146250_j", "scrollPos");

    private static final Map<ChatLine, Integer> WIDTHS = new WeakHashMap<>();
    private static final ToIntFunction<ChatLine> INK = transparent() ? LatteChatClearance::measure : null;

    private LatteChatClearance() {}

    /** Hodgepodge omits the black rectangle when chat is closed. Otherwise reserve the full vanilla backdrop. */
    private static boolean transparent() {
        try {
            return Class.forName("com.mitchej123.hodgepodge.config.TweaksConfig")
                .getField("transparentChat")
                .getBoolean(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static void clear() {
        WIDTHS.clear();
    }

    /** Vanilla and compact chat replace rows on wrap or edit. Never retain the message text. */
    private static int measure(ChatLine row) {
        Integer cached = WIDTHS.get(row);
        if (cached != null) return cached;
        if (row.func_151461_a() == null) return -1;
        int width = Minecraft.getMinecraft().fontRenderer.getStringWidth(
            row.func_151461_a()
                .getFormattedText());
        WIDTHS.put(row, width);
        return width;
    }

    private static Field field(String srg, String mapped) {
        try {
            return ReflectionHelper.findField(GuiNewChat.class, srg, mapped);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    /** Top edge of the native chat area, including the player's GUI scale and chat height settings. */
    static int above(int screenHeight) {
        GuiNewChat chat = Minecraft.getMinecraft().ingameGUI.getChatGUI();
        return screenHeight - 31 - (int) Math.ceil(chat.func_146232_i() * 9 * chat.func_146244_h());
    }

    /** Logical HUD coordinates, top inclusive and bottom exclusive. */
    static int leftLimit(int screenHeight, int top, int bottom) {
        // GuiIngameForge positions chat at height - 48. GuiNewChat translates another 20 before scaling.
        int baseline = screenHeight - 28;
        if (top >= bottom || top >= baseline || ROWS == null || SCROLL == null) return 0;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.ingameGUI == null || mc.gameSettings.chatVisibility == EntityPlayer.EnumChatVisibility.HIDDEN) return 0;
        GuiNewChat chat = mc.ingameGUI.getChatGUI();
        if (chat == null || chat.getChatOpen()) return 0;
        try {
            if (!(ROWS.get(chat) instanceof List<?>rows) || rows.isEmpty()) return 0;
            int start = SCROLL.getInt(chat);
            if (start < 0 || start >= rows.size()) return 0;
            float scale = chat.func_146244_h();
            if (!(scale > 0)) return 0;
            return occupied(
                rows,
                start,
                chat.func_146232_i(),
                mc.ingameGUI.getUpdateCounter(),
                mc.gameSettings.chatOpacity,
                scale,
                baseline - bottom,
                baseline - top,
                chat.func_146228_f(),
                INK);
        } catch (IllegalAccessException ignored) {}
        return 0;
    }

    /** Distances here run upward from the bottom edge of the newest chat row. */
    static int occupied(List<?> rows, int start, int maxRows, int now, float opacity, float scale, int low, int high,
        int panel, ToIntFunction<ChatLine> ink) {
        int longest = 0;
        int count = Math.min(rows.size() - start, maxRows);
        for (int i = 0; i < count; i++) {
            if (i * 9 * scale >= high) break;
            if ((i + 1) * 9 * scale <= low) continue;
            if (!(rows.get(start + i) instanceof ChatLine line) || !visible(now - line.getUpdatedCounter(), opacity))
                continue;
            int width = ink == null ? -1 : ink.applyAsInt(line);
            if (width < 0) return rightEdge(panel, scale);
            longest = Math.max(longest, width);
        }
        // Match the two-pixel inset, leave room for the shadow and keep a three-pixel gutter.
        return longest == 0 ? 0 : 5 + (int) Math.ceil((longest + 2) * scale);
    }

    static int rightEdge(int width, float scale) {
        // Left inset 2, full background including the four scaled padding pixels, then a 3 px gap.
        return 5 + (int) Math.ceil((Math.ceil(width / scale) + 4) * scale);
    }

    private static boolean visible(int age, float opacity) {
        if (age >= 200) return false;
        double fade = Math.min(1, (1 - age / 200D) * 10);
        int alpha = (int) (255 * (fade * fade));
        return (int) (alpha * (opacity * .9F + .1F)) > 3;
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.cleanroommc.modularui.drawable.GuiDraw.drawVerticalGradientRect;
import static com.miaokatze.miaoui.core.PixelFrame.LINE;
import static com.miaokatze.miaoui.core.PixelFrame.box;
import static com.miaokatze.miaoui.core.PixelFrame.pixels;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.drawable.BufferBuilder;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;
import com.miaokatze.miaoui.template.MiaoPageStyle;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A lakeside stage. The screen, child widgets, vanilla slots and the 3D camera share one viewport. */
@SideOnly(Side.CLIENT)
final class LatteCanvas extends ModularPanel {

    static final int WIDTH = 480;
    static final int HEIGHT = 270;
    static final int TOP = 28;
    static final int INVENTORY = 5;
    private static final ResourceLocation DAY = new ResourceLocation("gtit", "textures/latte/lakeside_day.png");
    private static final ResourceLocation LAKE = new ResourceLocation("gtit", "textures/latte/lakeside.png");
    private static final ResourceLocation ART = new ResourceLocation("gtit", "textures/latte/symbols.png");

    private static final ResourceLocation WARD = new ResourceLocation("gtit", "textures/latte/ward.png");
    private static final ResourceLocation COURT = new ResourceLocation("gtit", "textures/latte/court_badge.png");

    static void court(int x, int y) {
        GL11.glColor4f(1, 1, 1, 1);
        GuiDraw.drawTexture(COURT, x, y, x + 76, y + 42, 0F, 0F, 1F, 1F, true);
    }

    enum Glyph {

        PAW,
        PACK,
        LEAF,
        SHIRT,
        COMPASS,
        COG,
        HEART,
        BOOK,
        CLOCK,
        FISH,
        CHECK,
        LOCK,
        BACK,
        PIN,
        STAR,
        SHIELD,
        BLADE,
        CREST,
        COOKIE,
        TREAT,
        BELL,
        BOW,
        BAG,
        TOTEM,
        FEATHER,
        CAMERA,
        MUSIC,
        HOUSE,
        BOOT,
        PENDANT,
        LEFT,
        RIGHT,
        BOWL,
        COFFEE,
        DESSERT,
        UP,
        CHAT;

        void at(int x, int y) {
            at(x, y, 16);
        }

        void at(int x, int y, int n) {
            if (this == TOTEM) {
                GL11.glColor4f(1, 1, 1, 1);
                GuiDraw.drawTexture(WARD, x, y, x + n, y + n, 0F, 0F, 1F, 1F, true);
                return;
            }
            if (this == CHAT) {
                pixels(b -> {
                    int outline = 0xFF4C2A35;
                    int cream = 0xFFFFF4CD;
                    box(b, x + 3, y + 1, 10, 12, outline);
                    box(b, x + 1, y + 3, 14, 8, outline);
                    box(b, x + 2, y + 2, 12, 10, outline);
                    box(b, x + 3, y + 12, 4, 2, outline);
                    box(b, x + 3, y + 14, 2, 1, outline);
                    box(b, x + 3, y + 3, 10, 8, 0xFFEDA27E);
                    box(b, x + 2, y + 4, 12, 6, cream);
                    box(b, x + 3, y + 3, 10, 6, cream);
                    box(b, x + 4, y + 10, 2, 2, cream);
                    box(b, x + 4, y + 12, 1, 1, 0xFFEDA27E);
                    for (int i = 4; i <= 10; i += 3) box(b, x + i, y + 6, 2, 2, 0xFFA95354);
                });
                return;
            }
            float u = (ordinal() & 7) / 8F, v = (ordinal() >> 3) / 8F;
            GL11.glColor4f(1, 1, 1, 1);
            GuiDraw.drawTexture(ART, x, y, x + n, y + n, u, v, u + .125F, v + .125F, true);
        }
    }

    final UiSkin.Context skin = new UiSkin.Context(worldSkin());
    MiaoPageStyle style = new MiaoPageStyle(skin);
    final LatteControls controls = new LatteControls(this);
    int page;

    private static UiSkin worldSkin() {
        Minecraft mc = Minecraft.getMinecraft();
        return V8Skins.nekoAt(mc.theWorld == null ? 0L : mc.theWorld.getWorldTime());
    }

    private float scale = 1;
    private float padX;
    private float padY;
    final ParentWidget<?> bar = new ParentWidget<>().pos(0, 0)
        .size(WIDTH, TOP)
        .transform((widget, s) -> {
            s.translate(padX, 0);
            s.scale(scale, scale);
        });
    final ParentWidget<?> body = new ParentWidget<>().pos(0, 0)
        .size(WIDTH, HEIGHT)
        .transform((widget, s) -> {
            s.translate(padX, padY);
            s.scale(scale, scale);
        });

    private final BooleanSupplier back;

    LatteCanvas(BooleanSupplier back) {
        super(LatteHandbook.ID);
        this.back = back;
        skin.onChange(ignored -> style = new MiaoPageStyle(skin));
        pos(0, 0).size(WIDTH, HEIGHT)
            .disableHoverBackground()
            .background((ctx, x, y, w, h, t) -> landscape(w, h));
        child(body);
        child(bar);
    }

    @Override
    public boolean onKeyPressed(char typedChar, int keyCode) {
        if ((keyCode == Keyboard.KEY_ESCAPE
            || keyCode == Minecraft.getMinecraft().gameSettings.keyBindInventory.getKeyCode()) && back.getAsBoolean()) {
            return true;
        }
        return super.onKeyPressed(typedChar, keyCode);
    }

    @Override
    public void onOpen(ModularScreen screen) {
        skin.setSkin(worldSkin());
        skin.attachScreen(screen);
        super.onOpen(screen);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        // One clock for the whole panel. setSkin ignores identical instances and never rebuilds the container.
        skin.setSkin(worldSkin());
    }

    @Override
    public void onClose() {
        skin.attachScreen(null);
        super.onClose();
    }

    @Override
    public void beforeResize(boolean onOpen) {
        super.beforeResize(onOpen);
        if (getScreen() == null) return;
        int w = getScreen().getScreenArea().width, h = getScreen().getScreenArea().height;
        if (w < 1 || h < 1) return;
        scale = Math.min(w / (float) WIDTH, h / (float) HEIGHT);
        padX = (w - scale * WIDTH) / 2F;
        padY = (h - scale * HEIGHT) * .56F;
        pos(0, 0).size(w, h);
    }

    private void landscape(int w, int h) {
        GL11.glColor4f(1, 1, 1, 1);
        // Preserve the deck and tree on narrow screens and anchor the horizon on wide ones.
        float artWidth = Math.min(1F, w * 9F / (16F * h));
        float artHeight = Math.min(1F, h * 16F / (9F * w));
        float top = (1F - artHeight) * .78F;
        GuiDraw.drawTexture(style.light ? DAY : LAKE, 0, 0, w, h, 0F, top, artWidth, top + artHeight, true);
        drawVerticalGradientRect(0, 0, w, h * .23F, style.light ? 0x28CDB690 : 0x6B111531, 0x00131A31);
        drawVerticalGradientRect(0, h * .78F, w, h * .22F, 0x00131A31, style.light ? 0x365F3526 : 0x74141B37);
        drawVerticalGradientRect(0, 0, w, TOP * scale, style.panel, style.well);
        drawRect(0, (TOP - LINE) * scale, w, scale * LINE, style.border);
        drawVerticalGradientRect(0, TOP * scale, w, 4 * scale, style.shade, style.shade & 0xFFFFFF);
    }

    static void text(String s, int x, int y, int w, int h, int color) {
        text(s, x, y, w, h, color, Alignment.CenterLeft);
    }

    static void text(String s, int x, int y, int w, int h, int color, Alignment align) {
        UiBehaviors.drawFittedSingleLine(s, x, y, w, h, color, false, align, false);
    }

    static void large(String s, int x, int y, int w, int color) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef(1.5F, 1.5F, 1F);
            text(s, 0, 0, 2 * w / 3, 12, color);
        } finally {
            GL11.glPopMatrix();
        }
    }

    static void star(BufferBuilder b, int x, int y, int color) {
        box(b, x - 1, y - 1, 3, 3, color);
        box(b, x - 3, y, 7, 1, color);
        box(b, x, y - 3, 1, 7, color);
        box(b, x, y, 1, 1, 0xFFFFF5D8);
    }

    static void shadow(int x, int y) {
        pixels(b -> {
            box(b, x - 24, y - 4, 48, 1, 0x31221A32);
            box(b, x - 33, y - 3, 66, 2, 0x46221A32);
            box(b, x - 40, y - 1, 80, 4, 0x65221A32);
            box(b, x - 33, y + 3, 66, 2, 0x46221A32);
            box(b, x - 24, y + 5, 48, 1, 0x31221A32);
            box(b, x - 24, y - 1, 48, 3, 0x6C18152E);
        });
    }
}

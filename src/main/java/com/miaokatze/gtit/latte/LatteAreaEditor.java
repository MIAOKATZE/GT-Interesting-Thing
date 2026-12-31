// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.miaokatze.gtit.client.latte.LatteCursorSettings.current;
import static com.miaokatze.gtit.latte.LatteCanvas.text;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.ALWAYS;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.tr;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.v;
import static com.miaokatze.miaoui.core.PixelFrame.box;
import static com.miaokatze.miaoui.core.PixelFrame.pixels;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.miaokatze.gtit.client.latte.LatteArea;
import com.miaokatze.gtit.client.latte.LatteArea.Rect;
import com.miaokatze.gtit.client.latte.LatteCursorArea;
import com.miaokatze.gtit.client.latte.LatteMountArea;
import com.miaokatze.miaoui.template.MiaoPageStyle;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A screen-sized modal, independent of the handbook's scaled and padded page. */
@SideOnly(Side.CLIENT)
final class LatteAreaEditor extends Dialog<Void> {

    private final boolean cursor;
    private LatteArea draft, press, initial, defaults;
    private int grip, startX, startY;

    LatteAreaEditor(LatteCanvas canvas, boolean cursor) {
        super(cursor ? "gtit:latte-cursor-area" : "gtit:latte-mount-area");
        this.cursor = cursor;
        full().disableHoverBackground()
            .background((ctx, x, y, w, h, t) -> {
                drawRect(x, y, w, h, 0xB0101523);
                Rect rect = draft.frame(w, h);
                if (rect != null) drawBox(canvas.style, rect, x + w / 2, y + h / 2);
            });
        ParentWidget<?> toolbar = new ParentWidget<>().size(252, 49)
            .horizontalCenter()
            .top(4)
            .background((ctx, x, y, w, h, t) -> {
                canvas.style.sheet(x, y, w, h);
                String help = tr(cursor ? "cursor.adjust" : "mount.adjust");
                text(help, x + 5, y + 3, w - 44, 18, canvas.style.ink, Alignment.Center);
                text(draft.size() + "%", x + w - 40, y + 3, 35, 18, canvas.style.accent, Alignment.Center);
            });
        child(toolbar);
        canvas.controls.button(
            toolbar,
            "area-reset",
            8,
            22,
            76,
            null,
            () -> tr("mount.reset"),
            NORMAL,
            ALWAYS,
            () -> draft = defaults);
        canvas.controls
            .button(toolbar, "area-cancel", 88, 22, 76, null, () -> tr("cancel"), NORMAL, ALWAYS, this::closeIfOpen);
        canvas.controls.button(toolbar, "area-save", 168, 22, 76, null, () -> tr("mount.save"), PRIMARY, ALWAYS, () -> {
            if (draft != initial) {
                if (draft instanceof LatteCursorArea area) {
                    (draft == defaults ? current().resetCursorArea() : current().withCursorArea(area)).apply();
                } else if (draft instanceof LatteMountArea mount) {
                    current().with("portraitPosition", mount.position())
                        .with("portraitSize", mount.size())
                        .apply();
                }
            }
            closeIfOpen();
        });
    }

    @Override
    public void onOpen(ModularScreen screen) {
        if (cursor) {
            LatteCursorArea area = LatteCursorArea.from(current(), v().appearance.ordinal());
            initial = area;
            defaults = area.reset();
        } else {
            initial = new LatteMountArea(current().portraitPosition, current().portraitSize);
            defaults = LatteMountArea.DEFAULT;
        }
        draft = initial;
        press = null;
        super.onOpen(screen);
    }

    @Override
    public void beforeResize(boolean onOpen) {
        press = null;
        super.beforeResize(onOpen);
    }

    private void drawBox(MiaoPageStyle style, Rect box, int originX, int originY) {
        int hot = press == null ? box.hit(getContext().getAbsMouseX(), getContext().getAbsMouseY()) : grip;
        int x = box.x(), y = box.y(), w = box.width(), h = box.height();
        drawRect(x, y, w, h, style.accent);
        drawRect(x + 2, y + 2, w - 4, h - 4, hot == 0 ? style.selected : style.well);
        int side = box.handleSize();
        if (Math.min(w, h) >= 16 + side * 2) LatteCanvas.Glyph.PAW.at(x + w / 2 - 8, y + h / 2 - 8);
        if (cursor) pointer(originX, originY);
        // The pointer can overlap a tiny box. Always keep the four grips visible.
        for (int i = 1; i <= 4; i++) {
            int hx = box.handleX(i), hy = box.handleY(i);
            if (side >= 7) style.button(hx, hy, side, side, PRIMARY, true, hot == i);
            else drawRect(hx, hy, side, side, hot == i ? style.hover : style.ink);
        }
    }

    /** Only the tip denotes the origin. This marker never captures mouse input. */
    private static void pointer(int x, int y) {
        pixels(b -> {
            int outline = 0xFF191323, fill = 0xFFFFF5D8;
            for (int i = 0; i < 10; i++) box(b, x, y + i, i + 1, 1, outline);
            box(b, x, y + 10, 3, 1, outline);
            box(b, x, y + 11, 2, 1, outline);
            box(b, x + 3, y + 9, 4, 3, outline);
            box(b, x + 4, y + 11, 4, 3, outline);
            for (int i = 2; i < 9; i++) box(b, x + 1, y + i, i - 1, 1, fill);
            box(b, x + 1, y + 9, 2, 1, fill);
            box(b, x + 4, y + 9, 2, 2, fill);
            box(b, x + 5, y + 11, 2, 2, fill);
        });
    }

    @Override
    public boolean onKeyPressed(char typedChar, int keyCode) {
        if (keyCode != Keyboard.KEY_ESCAPE) return super.onKeyPressed(typedChar, keyCode);
        closeIfOpen();
        return true;
    }

    @Override
    public boolean onMousePressed(int button) {
        if (button == 0) {
            Rect box = draft.frame(getArea().width, getArea().height);
            startX = getContext().getAbsMouseX();
            startY = getContext().getAbsMouseY();
            grip = box == null ? -1 : box.hit(startX, startY);
            if (grip >= 0) {
                press = draft;
                return true;
            }
        }
        return super.onMousePressed(button);
    }

    @Override
    public boolean onMouseDrag(int button, long time) {
        if (button != 0 || press == null) return super.onMouseDrag(button, time);
        draft = press.drag(
            getArea().width,
            getArea().height,
            grip,
            getContext().getAbsMouseX() - startX,
            getContext().getAbsMouseY() - startY);
        return true;
    }

    @Override
    public boolean onMouseRelease(int button) {
        if (button != 0 || press == null) return super.onMouseRelease(button);
        onMouseDrag(button, 0);
        press = null;
        return true;
    }
}

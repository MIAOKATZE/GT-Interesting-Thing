// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.miaokatze.gtit.client.latte.LatteCursorSettings.current;
import static com.miaokatze.gtit.client.latte.LatteMountArea.HANDLE;
import static com.miaokatze.gtit.latte.LatteCanvas.text;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.ALWAYS;
import static com.miaokatze.gtit.latte.LatteHandbookPanel.tr;
import static com.miaokatze.miaoui.template.MiaoPageStyle.Tone.*;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.miaokatze.gtit.client.latte.LatteMountArea;
import com.miaokatze.gtit.client.latte.LatteMountArea.Rect;
import com.miaokatze.miaoui.template.MiaoPageStyle;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A screen-sized modal, independent of the handbook's scaled and padded page. */
@SideOnly(Side.CLIENT)
final class LatteMountEditor extends Dialog<Void> {

    private LatteMountArea draft, press;
    private int grip, startX, startY;

    LatteMountEditor(LatteCanvas canvas) {
        super("gtit:latte-mount-area");
        full().disableHoverBackground()
            .background((ctx, x, y, w, h, t) -> {
                drawRect(x, y, w, h, 0xB0101523);
                Rect rect = draft.frame(w, h);
                if (rect != null) drawBox(canvas.style, rect);
            });
        ParentWidget<?> toolbar = new ParentWidget<>().size(252, 49)
            .horizontalCenter()
            .top(4)
            .background((ctx, x, y, w, h, t) -> {
                canvas.style.sheet(x, y, w, h);
                text(tr("mount.adjust"), x + 6, y + 3, w - 12, 18, canvas.style.ink, Alignment.Center);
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
            () -> draft = LatteMountArea.DEFAULT);
        canvas.controls
            .button(toolbar, "area-cancel", 88, 22, 76, null, () -> tr("cancel"), NORMAL, ALWAYS, this::closeIfOpen);
        canvas.controls.button(toolbar, "area-save", 168, 22, 76, null, () -> tr("mount.save"), PRIMARY, ALWAYS, () -> {
            current().with("portraitPosition", draft.position())
                .with("portraitSize", draft.size())
                .apply();
            closeIfOpen();
        });
    }

    @Override
    public void onOpen(ModularScreen screen) {
        draft = new LatteMountArea(current().portraitPosition, current().portraitSize);
        super.onOpen(screen);
    }

    @Override
    public void beforeResize(boolean onOpen) {
        press = null;
        super.beforeResize(onOpen);
    }

    private void drawBox(MiaoPageStyle style, Rect box) {
        int hot = press == null ? box.hit(getContext().getAbsMouseX(), getContext().getAbsMouseY()) : grip;
        int x = box.x(), y = box.y(), w = box.width(), h = box.height();
        style.sheet(x, y, w, h);
        drawRect(x + 2, y + 2, w - 4, h - 4, hot == 0 ? style.selected : style.well);
        LatteCanvas.Glyph.PAW.at(x + w / 2 - 8, y + h / 2 - 15);
        text(draft.size() + "%", x, y + h / 2 + 2, w, 13, style.ink, Alignment.Center);
        for (int i = 1; i <= 4; i++) {
            style.button(box.handleX(i), box.handleY(i), HANDLE, HANDLE, PRIMARY, true, hot == i);
        }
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

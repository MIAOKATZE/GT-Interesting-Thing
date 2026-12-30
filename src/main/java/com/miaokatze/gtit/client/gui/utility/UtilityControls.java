// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui.utility;

import java.util.function.BooleanSupplier;

import com.cleanroommc.modularui.api.ITheme;
import com.cleanroommc.modularui.api.IThemeApi;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.theme.SelectableTheme;
import com.cleanroommc.modularui.theme.TextFieldTheme;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.PageButton;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;

import codegt.mui2.v7.modules.DomainIconButton.KeyTone;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** Native controls keep their original focus, click and sync paths under the shared skin. */
public final class UtilityControls {

    private static final int WHITE = 0xFFFFFFFF;
    private static final IDrawable ACTIVE_TAB = GtitUiSkin.surface(Surface.TAB_ACTIVE);
    private static final IDrawable INACTIVE_TAB = GtitUiSkin.surface(Surface.TAB_INACTIVE);

    private static final WidgetThemeEntry<WidgetTheme> BUTTON = new WidgetThemeEntry<>(
        IThemeApi.BUTTON,
        buttonTheme(UtilityUiStyle.TEXT));
    private static final WidgetThemeEntry<WidgetTheme> ACCENT_BUTTON = new WidgetThemeEntry<>(
        IThemeApi.BUTTON,
        buttonTheme(
            GtitUiSkin.SKIN.skin()
                .palette()
                .textOnPrimary()));
    private static final WidgetThemeEntry<SelectableTheme> TAB = new WidgetThemeEntry<>(
        IThemeApi.TOGGLE_BUTTON,
        selectable(INACTIVE_TAB, ACTIVE_TAB));
    private static final WidgetThemeEntry<SelectableTheme> TOGGLE = new WidgetThemeEntry<>(
        IThemeApi.TOGGLE_BUTTON,
        selectable(UtilityUiStyle.BUTTON, UtilityUiStyle.BUTTON_PRESSED));
    private static final WidgetThemeEntry<TextFieldTheme> FIELD = new WidgetThemeEntry<>(
        IThemeApi.TEXT_FIELD,
        new TextFieldTheme(
            56,
            18,
            UtilityUiStyle.INPUT,
            WHITE,
            UtilityUiStyle.TEXT,
            false,
            WHITE,
            GtitUiSkin.SKIN.skin()
                .palette()
                .rowSelected(),
            UtilityUiStyle.MUTED));

    private UtilityControls() {}

    private static WidgetTheme buttonTheme(int textColor) {
        return new WidgetTheme(18, 18, UtilityUiStyle.BUTTON, WHITE, textColor, false, WHITE);
    }

    private static SelectableTheme selectable(IDrawable normal, IDrawable active) {
        return new SelectableTheme(
            18,
            18,
            normal,
            WHITE,
            UtilityUiStyle.TEXT,
            false,
            WHITE,
            active,
            WHITE,
            UtilityUiStyle.TEXT,
            false,
            WHITE);
    }

    public static class Button<W extends Button<W>> extends ButtonWidget<W> {

        private BooleanSupplier available = () -> true;
        private BooleanSupplier selected = () -> false;
        private KeyTone tone = KeyTone.STANDARD;
        private IDrawable face = skinFace();

        public W available(BooleanSupplier available) {
            this.available = available;
            return getThis();
        }

        public W selected(BooleanSupplier selected) {
            this.selected = selected;
            return getThis();
        }

        public W tone(KeyTone tone) {
            this.tone = tone;
            this.face = skinFace();
            return getThis();
        }

        private IDrawable skinFace() {
            return V8ControlSurfaces
                .buttonFace(GtitUiSkin.SKIN, this, () -> available.getAsBoolean(), () -> selected.getAsBoolean(), tone);
        }

        @Override
        public WidgetThemeEntry<?> getWidgetThemeInternal(ITheme theme) {
            return tone != KeyTone.STANDARD && available.getAsBoolean() && !selected.getAsBoolean() ? ACCENT_BUTTON
                : BUTTON;
        }

        @Override
        public IDrawable getThemeBackground(WidgetThemeEntry<?> entry, WidgetTheme theme) {
            return face;
        }

        @Override
        public Result onMousePressed(int button) {
            return available.getAsBoolean() ? super.onMousePressed(button) : Result.STOP;
        }

        @Override
        public Result onMouseTapped(int button) {
            return available.getAsBoolean() ? super.onMouseTapped(button) : Result.STOP;
        }
    }

    public static final class ActionButton extends Button<ActionButton> {
    }

    public static final class Page extends PageButton {

        public Page(int index, PagedWidget.Controller controller) {
            super(index, controller);
        }

        @Override
        public WidgetThemeEntry<?> getWidgetThemeInternal(ITheme theme) {
            return TAB;
        }

        @Override
        public IDrawable getThemeBackground(WidgetThemeEntry<?> entry, WidgetTheme theme) {
            return isActive() ? ACTIVE_TAB : INACTIVE_TAB;
        }
    }

    public static final class Toggle extends ToggleButton {

        @Override
        public WidgetThemeEntry<?> getWidgetThemeInternal(ITheme theme) {
            return TOGGLE;
        }
    }

    public static final class Field extends TextFieldWidget {

        public Field() {
            V8ControlSurfaces.skinInput(GtitUiSkin.SKIN, this);
        }

        @Override
        public WidgetThemeEntry<?> getWidgetThemeInternal(ITheme theme) {
            return FIELD;
        }
    }

    /** The selection control underneath owns input and tooltips. */
    public static final class DecorativeItem extends ItemDisplayWidget {

        @Override
        public boolean canHover() {
            return false;
        }

        @Override
        public boolean canClickThrough() {
            return true;
        }
    }
}

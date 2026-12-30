// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui.utility;

import java.util.function.BooleanSupplier;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.BaseTextFieldWidget;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import codegt.mui2.v7.modules.DomainIconButton.KeyTone;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** Shared appearance for the native GTIT windows and their floating panels. */
public final class GtitUiSkin {

    public static final UiSkin.Context SKIN = new UiSkin.Context(V8Skins.of(BuiltinSkins.NEKO));
    public static final V7ModuleSkinAssets.Tokens INK = V7ModuleSkinAssets.tokens(SKIN);
    public static final IDrawable PANEL = SKIN.skin()
        .surfaces()
        .panelBackground();

    private GtitUiSkin() {}

    public static IDrawable surface(Surface surface) {
        return V8ControlSurfaces.texture(SKIN, surface);
    }

    public static <W extends BaseTextFieldWidget<W>> void skinInput(BaseTextFieldWidget<W> field) {
        V8ControlSurfaces.skinInput(SKIN, field.getThis());
    }

    public static <B extends ButtonWidget<B>> B actionFace(B button, BooleanSupplier available,
        BooleanSupplier selected, KeyTone tone) {
        return button.background(V8ControlSurfaces.buttonFace(SKIN, button, available, selected, tone))
            .disableThemeBackground(true)
            .disableHoverBackground();
    }
}

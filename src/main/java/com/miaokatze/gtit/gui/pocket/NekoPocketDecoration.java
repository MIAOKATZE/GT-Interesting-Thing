// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.Widget;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.miaoui.widget.MiaoDraw;

final class NekoPocketDecoration {

    private static final UITexture KITTEN = UITexture.builder()
        .location("gtit", "gui/pocket/neko_badge")
        .imageSize(16, 15)
        .fullImage()
        .nonOpaque()
        .build();

    private NekoPocketDecoration() {}

    static void apply(ModularPanel panel) {
        panel.background((ctx, x, y, w, h, theme) -> {
            GtitUiSkin.PANEL.draw(ctx, x, y, w, h, theme);
            MiaoDraw.drawNekoEars(ctx, GtitUiSkin.SKIN.skin(), x + 8, x + w - 23, y - 6);
        })
            .disableThemeBackground(true);
        panel.child(
            new Widget<>().pos(9, 7)
                .size(16, 15)
                .background(KITTEN));
    }
}

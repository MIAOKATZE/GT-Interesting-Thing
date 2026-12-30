// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.gui;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.DoubleValue.Dynamic;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.SliderWidget;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.config.NekoMusicConfig;
import com.miaokatze.miaoui.widget.MiaoButton;

/** Anchored sound preference with the native slider and live client configuration. */
public class NekoVolumeControlGui {

    public final ModularPanel createPanel(PanelSyncManager syncManager, IWidget parent) {
        ModularPanel panel = new ModularPanel("volume").size(162, 47)
            .background(GtitUiSkin.PANEL)
            .disableThemeBackground(true);
        if (!syncManager.isClient()) return panel;

        panel.relative(parent)
            .topRel(1f, 5, 0);
        panel.child(
            IKey.lang("gtit.gui.volume.title")
                .asWidget()
                .pos(6, 5)
                .size(99, 12)
                .alignment(Alignment.CenterLeft)
                .color(GtitUiSkin.INK.textPrimary)
                .shadow(false));
        panel.child(
            IKey.dynamic(() -> getVolumeAsString() + "%")
                .asWidget()
                .name("volume-value")
                .pos(106, 5)
                .size(35, 12)
                .alignment(Alignment.CenterRight)
                .color(GtitUiSkin.INK.textPrimary)
                .shadow(false));
        panel.child(
            nudge(-1).name("volume-less")
                .pos(6, 23)
                .size(18, 17));
        var surfaces = GtitUiSkin.SKIN.skin()
            .surfaces();
        panel.child(
            new SliderWidget().name("volume-slider")
                .pos(31, 27)
                .size(100, 10)
                .bounds(0.01f, 1f)
                .background(surfaces.progressTrack())
                .sliderTexture(surfaces.switchKnob())
                .disableThemeBackground(true)
                .disableHoverThemeBackground(true)
                .value(
                    new Dynamic(
                        () -> NekoMusicConfig.music_volume,
                        value -> NekoMusicConfig.setMusicVolume((float) value))));
        panel.child(
            nudge(1).name("volume-more")
                .pos(138, 23)
                .size(18, 17));
        panel.child(
            new MiaoButton(GtitUiSkin.SKIN).variant(MiaoButton.Variant.ICON)
                .icon("close")
                .action(panel::closeIfOpen)
                .name("volume-close")
                .top(4)
                .right(4)
                .size(12));
        return panel;
    }

    private static MiaoButton nudge(int delta) {
        MiaoButton button = new MiaoButton(GtitUiSkin.SKIN).label(delta > 0 ? "+" : "−")
            .availableIf(() -> delta > 0 ? percent() < 100 : percent() > 1)
            .action(() -> NekoMusicConfig.setMusicVolume((percent() + delta) / 100f));
        button.onMousePressed(mouse -> mouse == 0);
        button.onMouseTapped(mouse -> mouse == 0 && button.triggerIfAvailable());
        return button;
    }

    private static int percent() {
        return Math.round(NekoMusicConfig.music_volume * 100);
    }

    public static String getVolumeAsString() {
        return Integer.toString(percent());
    }
}

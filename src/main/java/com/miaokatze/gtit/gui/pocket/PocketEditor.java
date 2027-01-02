// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.miaokatze.gtit.client.gui.utility.GtitUiSkin;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig.Kind;
import com.miaokatze.gtit.gui.pocket.PocketGhostRequest.Tool;
import com.miaokatze.miaoui.widget.MiaoButton;

/** Local selection only. A click sends one edit to the server, never a simulated inventory click. */
final class PocketEditor {

    interface Target {

        Kind kind();

        int index();

        String label();

        String keyFor(ItemStack stack);

        boolean isGhost();

        int ghostAttr();

        boolean isUploadBlocked();

        int limit();

        int ceiling();
    }

    private final NekoPocketPanel ui;
    private Tool tool;
    private Target selected;

    PocketEditor(NekoPocketPanel ui) {
        this.ui = ui;
    }

    void build(ModularPanel panel) {
        button(panel, Tool.REFILL, "fill", "refill", 156, 60);
        button(panel, Tool.MEMORY, "lock", "memory", 220, 60);
        button(panel, Tool.KEEP, "shield", "keep", 284, 60);
        button(panel, Tool.RESET, "reset", "reset", 348, 68);

        panel.child(
            IKey.lang("gtit.pocket.edit.items")
                .asWidget()
                .pos(128, 28)
                .size(52, 12)
                .alignment(Alignment.CenterLeft)
                .color(0xff512e22)
                .shadow(false)
                .setEnabledIf(w -> !showLimit()));
        panel.child(
            IKey.dynamic(ui::itemCountText)
                .asWidget()
                .pos(225, 28)
                .size(64, 12)
                .alignment(Alignment.CenterRight)
                .color(0xff805332)
                .shadow(false)
                .setEnabledIf(w -> !showLimit()));
        panel.child(
            IKey.dynamic(this::selectedLabel)
                .asWidget()
                .pos(128, 28)
                .size(56, 12)
                .alignment(Alignment.CenterLeft)
                .color(0xff22597b)
                .shadow(false)
                .setEnabledIf(w -> showLimit()));
        panel.child(
            IKey.lang("gtit.pocket.edit.limit")
                .asWidget()
                .pos(186, 28)
                .size(30, 12)
                .alignment(Alignment.CenterLeft)
                .color(0xff805332)
                .shadow(false)
                .setEnabledIf(w -> showLimit()));
        // A one-unit change must remain visible even when the grid abbreviates large counts.
        for (boolean compact : new boolean[] { false, true }) {
            panel.child(
                IKey.dynamic(() -> selected == null ? "" : Integer.toString(selected.limit()))
                    .asWidget()
                    .pos(238, 28)
                    .size(38, 12)
                    .alignment(Alignment.Center)
                    .color(0xff22597b)
                    .scale(compact ? 0.6f : 1f)
                    .shadow(false)
                    .setEnabledIf(w -> showLimit() && (selected.limit() >= 1_000_000) == compact));
        }
        stepper(panel, "-", 218, UpOrDown.DOWN);
        stepper(panel, "+", 276, UpOrDown.UP);
    }

    private void button(ModularPanel panel, Tool mode, String icon, String label, int x, int width) {
        IKey title = IKey.lang("gtit.pocket.edit." + label);
        panel.child(
            new MiaoButton(GtitUiSkin.SKIN).icon(icon)
                .label(title::get)
                .selectedIf(() -> tool == mode)
                .action(() -> {
                    tool = tool == mode ? null : mode;
                    selected = null;
                })
                .name("pocket_edit_" + label)
                .pos(x, 6)
                .size(width, 18));
    }

    private boolean showLimit() {
        return tool == Tool.REFILL && selected != null
            && PocketGhostRequest.capReadoutVisible(selected.isGhost(), selected.ghostAttr());
    }

    private String selectedLabel() {
        if (selected == null || !ui.syncManager()
            .isClient()) {
            return "";
        }
        return net.minecraft.client.Minecraft.getMinecraft().fontRenderer.trimStringToWidth(selected.label(), 55);
    }

    private void stepper(ModularPanel panel, String text, int x, UpOrDown direction) {
        panel.child(
            new MiaoButton(GtitUiSkin.SKIN).label(text)
                .action(() -> adjust(direction))
                .availableIf(
                    () -> showLimit()
                        && (direction.isUp() ? selected.limit() < selected.ceiling() : selected.limit() > 1))
                .pos(x, 26)
                .size(20, 15)
                .setEnabledIf(w -> showLimit()));
    }

    private void adjust(UpOrDown direction) {
        if (!showLimit()) return;
        ui.sendGhostRequest(
            PocketGhostRequest
                .stepRequest(selected.kind(), selected.index(), direction, Interactable.hasControlDown()));
    }

    boolean active() {
        return tool != null;
    }

    boolean press(Target target, int button) {
        if (!active()) return false;
        if (button != 0) return true;
        ItemStack carried = ui.magnetCursorStack();
        String key = "";
        if (tool.acceptsSample() && carried != null && carried.stackSize > 0) {
            key = target.keyFor(carried.copy());
            if (key.isEmpty()) return true;
        }
        edit(target, tool, key);
        return true;
    }

    /** Only NEI's virtual drag stack is consumed. The player's carried stack is never modified. */
    boolean drop(Target target, ItemStack stack, int button) {
        if (button != 0 || stack == null || stack.stackSize <= 0) return false;
        Tool action = tool;
        if (action == null) {
            action = switch (PocketGhostRequest.dragRouteOf(target.ghostAttr(), target.isUploadBlocked())) {
                case IGNORE -> null;
                case EXPLICIT_MEMORY -> Tool.MEMORY;
                case EXPLICIT_BIND, IMPLICIT_BIND -> Tool.REFILL;
            };
        }
        if (action == null || !action.acceptsSample()) return false;
        String key = target.keyFor(stack.copy());
        if (key.isEmpty() || !edit(target, action, key)) return false;
        stack.stackSize = 0;
        return true;
    }

    private boolean edit(Target target, Tool action, String key) {
        if (!ui.sendGhostRequest(PocketGhostRequest.editRequest(target.kind(), target.index(), action, key))) {
            return false;
        }
        selected = active() ? target : null;
        return true;
    }

    void overlay(Target target, int width, int height) {
        if (PocketGhostRequest.capReadoutVisible(target.isGhost(), target.ghostAttr())) {
            String text = PocketGhostRequest.capReadout(target.limit());
            float x = PocketGhostRequest.capReadoutX(width, PocketGhostRequest.capReadoutWidth(text));
            GuiDraw.drawText(
                text,
                x,
                PocketGhostRequest.CAP_READOUT_TOP,
                PocketGhostRequest.CAP_READOUT_SCALE,
                PocketGhostRequest.capReadoutColor(),
                true);
        }
        PocketBadgeDrawer.drawBadge(
            PocketGhostRequest.memoryBadgeText(target.ghostAttr()),
            PocketGhostRequest.memoryBadgeTop(),
            PocketGhostRequest.memoryBadgeColor());
        PocketBadgeDrawer.drawBadge(
            PocketGhostRequest.uploadBlockBadgeText(target.isUploadBlocked()),
            PocketGhostRequest.uploadBlockBadgeTop(height),
            PocketGhostRequest.uploadBlockBadgeColor());
        if (target == selected) {
            GuiDraw.drawBorderInsideXYWH(0, 0, width, height, 2, 0xff138793);
        }
    }
}

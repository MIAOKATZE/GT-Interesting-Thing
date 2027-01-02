// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client;

import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.blamejared.controlling.keybinding.ComboKeyBinding;
import com.blamejared.controlling.keybinding.KeyModifier;
import com.cleanroommc.modularui.ModularUI;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiContainerAccessor;
import com.cleanroommc.modularui.overlay.OverlayStack;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.ItemNekoDimensionPocket;
import com.miaokatze.gtit.gui.pocket.PocketSlots;

import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The pocket alone has rows of clipped storage slots behind the player's inventory. */
@SideOnly(Side.CLIENT)
public final class PocketScreen extends GuiContainerWrapper {

    enum Region {
        NONE,
        PLAYER,
        STORAGE
    }

    private Region origin = Region.NONE;

    public PocketScreen(ModularContainer container, ModularScreen screen) {
        super(container, screen);
    }

    private GuiContainerAccessor access() {
        return (GuiContainerAccessor) (Object) this;
    }

    private boolean ready() {
        if (mc == null || mc.currentScreen != this
            || mc.thePlayer == null
            || mc.thePlayer.openContainer != inventorySlots) return false;
        var screen = getScreen();
        var panels = screen.getPanelManager();
        var context = screen.getContext();
        if (panels.isClosed() || screen.getMainPanel()
            .isOpening()
            || screen.getMainPanel()
                .isClosing()
            || OverlayStack.isHoveringOverlay()) return false;
        return Input.available(
            panels.getOpenPanels()
                .size(),
            context.isFocused() || ModularUI.Mods.NEI.isLoaded() && Nei.editing(),
            context.hasDraggable() || access().getDragSplitting() || access().getDraggedStack() != null,
            mc.thePlayer.inventory.getItemStack() != null);
    }

    boolean closeIfBound(KeyBinding binding, int code) {
        if (binding == null || !Input.close(binding.getKeyCode(), code, Mouse.isButtonDown(0), Mouse.isButtonDown(1))
            || !ready()) return false;
        if (Loader.isModLoaded("controlling") ? !Modifiers.match(binding, code) : modified(code)) return false;
        getScreen().close();
        return true;
    }

    void startDeposit(boolean pressed) {
        origin = pressed && isShiftKeyDown() && !Mouse.isButtonDown(1) && ready() ? region(hoveredSlot()) : Region.NONE;
    }

    private ModularSlot hoveredSlot() {
        var hovered = getScreen().getContext()
            .getTopHovered();
        if (!(hovered instanceof ItemSlot item) || !item.handleAsVanillaSlot()) return null;
        ModularSlot slot = item.getSlot();
        return slot.func_111238_b() && !slot.isPhantom() ? slot : null;
    }

    private static Region region(ModularSlot slot) {
        if (slot == null) return Region.NONE;
        if (ModularSlot.isPlayerSlot(slot)) return Region.PLAYER;
        return PocketSlots.GROUP_STORAGE.equals(slot.getSlotGroupName()) ? Region.STORAGE : Region.NONE;
    }

    /**
     * Mouse Tweaks queries every slot using its unscrolled rectangle. Only accept the slot
     * hit-tested by MUI so clipped rows cannot steal the player's clicks. A Shift sweep stays
     * in the region where it started, otherwise crossing the gap immediately undoes the move.
     */
    @Override
    protected boolean func_146978_c(int left, int top, int width, int height, int mouseX, int mouseY) {
        if (width != 16 || height != 16) return super.func_146978_c(left, top, width, height, mouseX, mouseY);
        ModularSlot slot = hoveredSlot();
        if (slot == null || !Input.sameSlot(left, top, slot.xDisplayPosition, slot.yDisplayPosition)) return false;
        Region target = region(slot);
        if (target == Region.NONE || OverlayStack.isHoveringOverlay()) return false;
        if (!Mouse.isButtonDown(0) || !isShiftKeyDown()) return true;
        if (!Input.sweep(origin, target, Mouse.isButtonDown(1)) || !ready()) return false;
        var stack = slot.getStack();
        return stack != null && !(stack.getItem() instanceof ItemNekoDimensionPocket)
            && slot.canTakeStack(mc.thePlayer);
    }

    @Override
    protected void mouseMovedOrUp(int mouseX, int mouseY, int button) {
        // MUI resolves slots during rendering. A single movement into the last cell can be
        // delivered before that frame, then release arrives without a second mouse movement.
        var gui = access();
        if (gui.getDragSplitting() && gui.getDraggedStack() == null && !OverlayStack.isHoveringOverlay()) {
            ModularSlot last = hoveredSlot();
            var selected = gui.getDragSplittingSlots();
            if (last != null && last == gui.getHoveredSlot()
                && Input.finishDrag(
                    button,
                    gui.getDragSplittingLimit(),
                    region(last),
                    selected.size(),
                    selected.contains(last))) {
                // Let vanilla validate the target and update its existing distribution set.
                super.mouseClickMove(mouseX, mouseY, button, 0L);
            }
        }
        super.mouseMovedOrUp(mouseX, mouseY, button);
    }

    static final class Input {

        static boolean finishDrag(int button, int mode, Region target, int count, boolean visited) {
            return (button == 0 || button == 1) && button == mode && target != Region.NONE && count > 0 && !visited;
        }

        static boolean available(int panels, boolean editing, boolean dragging, boolean carried) {
            return panels == 1 && !editing && !dragging && !carried;
        }

        static boolean sameSlot(int left, int top, int x, int y) {
            return left == x && top == y;
        }

        static boolean sweep(Region origin, Region target, boolean right) {
            return origin != Region.NONE && origin == target && !right;
        }

        static boolean close(int bound, int code, boolean left, boolean right) {
            return bound != Keyboard.KEY_NONE && bound == code && !left && !right;
        }
    }

    private static boolean modified(int code) {
        return code != Keyboard.KEY_LCONTROL && code != Keyboard.KEY_RCONTROL && isCtrlKeyDown()
            || code != Keyboard.KEY_LSHIFT && code != Keyboard.KEY_RSHIFT && isShiftKeyDown()
            || code != Keyboard.KEY_LMENU && code != Keyboard.KEY_RMENU
                && (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU));
    }

    private static final class Modifiers {

        static boolean match(KeyBinding key, int code) {
            if (!(key instanceof ComboKeyBinding combo)) return !modified(code);
            KeyModifier wanted = combo.controlling$getKeyModifier();
            for (KeyModifier modifier : KeyModifier.VALUES) {
                if (modifier == KeyModifier.NONE || modifier.matches(code)) continue;
                if (modifier.isActive() != (modifier == wanted)) return false;
            }
            return true;
        }
    }

    private static final class Nei {

        static boolean editing() {
            if (LayoutManager.instance() == null || NEIClientConfig.isHidden()) return false;
            return LayoutManager.getInputFocused() != null
                || LayoutManager.searchField != null && LayoutManager.searchField.focused()
                || LayoutManager.quantity != null && LayoutManager.quantity.focused()
                || LayoutManager.itemPanel != null && LayoutManager.itemPanel.draggedStack != null
                || LayoutManager.bookmarkPanel != null && LayoutManager.bookmarkPanel.inEditingState();
        }
    }
}

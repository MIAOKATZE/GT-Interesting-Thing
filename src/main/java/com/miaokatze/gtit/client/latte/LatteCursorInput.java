// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiCommandBlock;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

import com.cleanroommc.modularui.api.event.KeyboardInputEvent;
import com.cleanroommc.modularui.api.event.MouseInputEvent;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiContainerAccessor;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiScreenAccessor;
import com.cleanroommc.modularui.overlay.OverlayStack;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.RichTooltipEvent;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularGui;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

import appeng.client.gui.widgets.MEGuiTextField;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Observe the native queue once. Never advance it, consume a binding or read a typed character. */
@SideOnly(Side.CLIENT)
public final class LatteCursorInput {

    private static boolean installed;
    private static boolean nei;
    private static boolean ae;
    private static boolean overlayFocused;
    private boolean typingBefore;

    private LatteCursorInput() {}

    static void install() {
        if (installed) return;
        installed = true;
        nei = Loader.isModLoaded("NotEnoughItems");
        ae = Loader.isModLoaded("appliedenergistics2");
        LatteCursorInput input = new LatteCursorInput();
        MinecraftForge.EVENT_BUS.register(input);
        FMLCommonHandler.instance()
            .bus()
            .register(input);
    }

    static boolean visible(Minecraft mc) {
        View owner = LatteClient.view();
        if (owner == null || mc.theWorld == null
            || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive()
            || !Display.isCreated()
            || !Display.isActive()
            || WorldCameras.currentOwnerId() != null) return false;
        GuiScreen gui = mc.currentScreen;
        if (gui == null && (!mc.inGameHasFocus || mc.gameSettings.hideGUI || mc.gameSettings.showDebugInfo))
            return false;
        boolean mui = gui != null && ModularScreen.getCurrent() != null;
        return !(mui && LatteHandbook.showingCursor()) && LatteCursorSettings.current()
            .visible(mui, gui != null, owner.mounted);
    }

    static boolean typing(Minecraft mc) {
        GuiScreen gui = mc.currentScreen;
        if (gui == null) return false;
        if (gui instanceof GuiChat || gui instanceof GuiScreenBook
            || gui instanceof GuiEditSign
            || gui instanceof GuiCommandBlock
            || gui instanceof GuiControls controls && controls.buttonId != null) return true;
        ModularScreen mui = ModularScreen.getCurrent();
        if (nei && gui instanceof GuiContainer && LatteNei.active(mui) && LatteNei.editing()) return true;
        // An editor can also live in a MUI2 overlay above an ordinary inventory. Only inspect focus:
        // OverlayStack.interact would update event state and interfere with the original dispatch.
        overlayFocused = false;
        OverlayStack.foreach(
            screen -> overlayFocused |= screen.getContext()
                .isFocused(),
            true);
        if (overlayFocused) return true;
        // MUI2 always has a LocatedWidget wrapper. It enables repeat events for the whole screen, too.
        if (mui != null) return mui.getContext()
            .isFocused();
        if (gui instanceof ModularGui machine) return machine.getCursor()
            .getFocused() != null;
        return editorsFocused(gui);
    }

    // Recipe-viewer-free MUI2 panels skip the NEI draw hook. Their queued tooltip still paints in screen space.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void beforeTooltip(RichTooltipEvent.Pre event) {
        if (ModularScreen.getCurrent() == null) return;
        GuiScreen gui = Minecraft.getMinecraft().currentScreen;
        if (gui == null) return;
        if (!LatteCursor.drawn()) LatteCursor.screen(gui, event.getX(), event.getY());
    }

    // Enter may commit a single-line editor and remove its focus before the normal observer runs.
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void beforeKey(KeyboardInputEvent.Pre event) {
        Minecraft mc = Minecraft.getMinecraft();
        // Idle time is shared with the box. Even an ignored movement key interrupts it.
        if (mc.currentScreen == event.gui) LatteCursor.activity(true);
        typingBefore = mc.currentScreen == event.gui && !Keyboard.isRepeatEvent()
            && Keyboard.getEventKeyState()
            && visible(mc)
            && LatteCursorSettings.current().keyboard
            && typing(mc);
    }

    // MUI2 can consume its own controls in Pre, in which case Post never fires. Only observe its
    // screen after both of its keyboard phases. Never replay the same input in Post.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void modularKey(KeyboardInputEvent.Pre event) {
        if (!typingBefore && ModularScreen.getCurrent() != null) key(event.gui);
    }

    // Other screens, including terminals that auto-focus their search field on the first letter.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void screenKey(KeyboardInputEvent.Post event) {
        if (!typingBefore && ModularScreen.getCurrent() == null && !(event.gui instanceof GuiControls)) key(event.gui);
    }

    // Observe before a button changes the page or mouse focus. MUI2 handles button clicks at HIGH.
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void screenMouse(MouseInputEvent.Pre event) {
        pointer(event.gui, Mouse.getEventButton(), Mouse.getEventButtonState(), Mouse.getEventDWheel());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void worldKey(InputEvent.KeyInputEvent event) {
        key(null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void worldMouse(MouseEvent event) {
        pointer(null, event.button, event.buttonstate, event.dwheel);
    }

    private static void key(GuiScreen source) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != source || Keyboard.isRepeatEvent()
            || !visible(mc)
            || !LatteCursorSettings.current().keyboard
            || typing(mc)) return;
        int code = Keyboard.getEventKey();
        if (LatteCursorSettings.supported(code)) LatteCursor.press(code, Keyboard.getEventKeyState());
    }

    private static void pointer(GuiScreen source, int button, boolean down, int wheel) {
        if ((button < 0 || button > 4) && wheel == 0) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != source || !visible(mc) || !LatteCursorSettings.current().mouse || typing(mc)) return;
        if (source != null && LatteCursor.prop(button, down, wheel)) return;
        LatteCursor.activity(false);
        if (wheel != 0) LatteCursor.wheel(wheel);
        if (button >= 0 && button <= 4) {
            if (down) LatteCursor.tap(button);
            else LatteCursor.release(button);
        }
    }

    static boolean carried(Minecraft mc) {
        return mc.thePlayer == null || mc.thePlayer.inventory.getItemStack() != null
            || mc.currentScreen instanceof GuiContainer c && ((GuiContainerAccessor) c).getDragSplitting();
    }

    static final LatteChest.Space ROOM = new LatteChest.Space() {

        @Override
        public boolean clear(double x, double y, double radius) {
            return LatteCursorInput.clear(x, y, radius);
        }

        // Only queried when the idle clock expires. Once a toy is out, a held button drives the drag.
        @Override
        public boolean idle() {
            for (int i = 0; i < Mouse.getButtonCount(); ++i) if (Mouse.isButtonDown(i)) return false;
            for (int i = 1; i < Keyboard.KEYBOARD_SIZE; ++i) if (Keyboard.isKeyDown(i)) return false;
            return true;
        }
    };

    // The window keeps every native event. A prop can listen only in verified blank margins.
    static boolean clear(double x, double y, double r) {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen gui = mc.currentScreen;
        if (gui == null || mc.gameSettings.touchscreen || carried(mc) || OverlayStack.isHoveringOverlay()) return false;
        ModularScreen mui = ModularScreen.getCurrent();
        if (mui != null) {
            if (mui.getContext()
                .hasDraggable()
                || mui.getPanelManager()
                    .getOpenPanels()
                    .size() != 1)
                return false;
            var panel = mui.getMainPanel();
            var area = panel.getArea();
            if (panel.closeOnOutOfBoundsClick() || overlaps(x, y, r, area.x, area.y, area.width, area.height))
                return false;
        } else if (gui instanceof GuiContainer && !(gui instanceof ModularGui)) {
            GuiContainerAccessor c = (GuiContainerAccessor) gui;
            if (overlaps(x, y, r, c.getGuiLeft(), c.getGuiTop(), c.getXSize(), c.getYSize())) return false;
        } else return false;
        if (gui instanceof GuiContainer container) {
            GuiContainerAccessor base = (GuiContainerAccessor) container;
            if (overSlot(container.inventorySlots, base.getGuiLeft(), base.getGuiTop(), x, y, r)) return false;
            if (nei && LatteNei.reserved(container, x, y, r)) return false;
        }
        if (overButton(((GuiScreenAccessor) gui).getButtonList(), x, y, r)) return false;
        if (LatteCompanion.overlaps(gui, x, y, r)) return false;
        if (nei) {
            for (int i = -1; i <= 1; ++i) {
                for (int j = -1; j <= 1; ++j) {
                    if (!LatteNei.free((int) (x + i * r), (int) (y + j * r))) return false;
                }
            }
        }
        return true;
    }

    static boolean overButton(List<GuiButton> buttons, double x, double y, double radius) {
        for (GuiButton b : buttons) {
            if (b.visible && overlaps(x, y, radius, b.xPosition, b.yPosition, b.width, b.height)) return true;
        }
        return false;
    }

    // A container can expose genuine slots beyond its declared rectangle (e.g. Baubles at x = -18).
    // Read positions only for hit tests. Slots can scroll without changing their indices.
    static boolean overSlot(Container container, int left, int top, double x, double y, double radius) {
        if (container == null) return true;
        int count = container.inventorySlots.size();
        for (int i = 0; i < count; ++i) {
            Slot slot = container.getSlot(i);
            if (overlaps(x, y, radius, left + slot.xDisplayPosition - 1, top + slot.yDisplayPosition - 1, 18, 18))
                return true;
        }
        return false;
    }

    static boolean overlaps(double x, double y, double r, int left, int top, int w, int h) {
        // The first pixel past a slot can already be an outside-window drop. Match vanilla's half-open hit box.
        if (r == 0) return x >= left && x < left + w && y >= top && y < top + h;
        return x + r >= left && x - r <= left + w && y + r >= top && y - r <= top + h;
    }

    // GuiScreen has no shared focus API. Keep only the field descriptors, never screens, text or key events.
    private static final Field[] UNKNOWN = new Field[0];
    private static final ClassValue<Field[]> EDITORS = new ClassValue<Field[]>() {

        @Override
        protected Field[] computeValue(Class<?> type) {
            List<Field> found = new ArrayList<>();
            try {
                for (; type != null && type != GuiScreen.class; type = type.getSuperclass()) {
                    for (Field field : type.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers())) continue;
                        Class<?> editor = field.getType();
                        if (editor.isArray()) editor = editor.getComponentType();
                        if (!GuiTextField.class.isAssignableFrom(editor) && !(ae && Ae.editor(editor))) continue;
                        field.setAccessible(true);
                        found.add(field);
                    }
                }
                return found.toArray(new Field[0]);
            } catch (RuntimeException | LinkageError inaccessible) {
                return UNKNOWN;
            }
        }
    };

    private static boolean editorsFocused(GuiScreen gui) {
        Field[] editors = EDITORS.get(gui.getClass());
        if (editors == UNKNOWN) return true;
        // Custom editors without exposed text fields often request key repeat for the entire screen.
        if (editors.length == 0) return Keyboard.areRepeatEventsEnabled();
        try {
            for (Field field : editors) {
                Object editor = field.get(gui);
                if (editor instanceof Object[]fields) {
                    for (Object element : fields) {
                        if (focused(element)) return true;
                    }
                } else if (focused(editor)) return true;
            }
            return false;
        } catch (IllegalAccessException | RuntimeException | LinkageError inaccessible) {
            return true;
        }
    }

    private static boolean focused(Object editor) {
        if (editor == null) return false;
        return editor instanceof GuiTextField field ? field.isFocused() : ae && Ae.focused(editor);
    }

    /** AE2 wraps rather than extends the vanilla field. Do not load it in clients without AE2. */
    private static final class Ae {

        static boolean editor(Class<?> type) {
            return MEGuiTextField.class.isAssignableFrom(type);
        }

        static boolean focused(Object editor) {
            return editor instanceof MEGuiTextField field && field.isFocused();
        }
    }
}

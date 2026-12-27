// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiHopper;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiBrewingStand;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiDispenser;
import net.minecraft.client.gui.inventory.GuiFurnace;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerBrewingStand;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerDispenser;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.inventory.ContainerHopper;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.cleanroommc.modularui.api.event.KeyboardInputEvent;
import com.cleanroommc.modularui.api.event.MouseInputEvent;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiContainerAccessor;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiScreenAccessor;
import com.cleanroommc.modularui.overlay.OverlayStack;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.modularui.api.forge.PlayerMainInvWrapper;
import com.gtnewhorizons.modularui.common.internal.wrapper.BaseSlot;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularGui;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer;
import com.miaokatze.gtit.latte.LatteChannel;
import com.miaokatze.gtit.latte.LatteChannel.Action;
import com.miaokatze.gtit.latte.LatteChannel.Receipt;
import com.miaokatze.gtit.latte.LatteChannel.View;
import com.miaokatze.gtit.latte.LatteHandOffer;
import com.miaokatze.gtit.latte.LatteHandOffer.Result;
import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.gtit.latte.LattePose;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.common.gui.modularui.util.MTEItemStackHandler;

/** The same half portrait beside the hotbar and beside an unobstructed inventory. All input is in GUI units. */
public final class LatteCompanion {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final int MIN_WIDTH = 44;
    private static final int CAPTION = 38;
    private static boolean nei;
    private static boolean drawn;
    private static float partial;
    private static GuiScreen gesture;
    private static Tap tap;
    private static int swallowed;
    private static boolean picking;
    private static int carrying;
    private static int sequence;
    private static final Queue<Receipt> RECEIPTS = new ConcurrentLinkedQueue<>();
    private static Frame painted;
    private static Frame gear;
    private static String gearHint;
    private static ItemStack pending;
    private static long offeredAt;
    private static String hint;
    private static int hintTime;
    private static int hoverTime;

    private LatteCompanion() {}

    static void install() {
        LatteChannel.receiveOffers(RECEIPTS::offer);
        MinecraftForge.EVENT_BUS.register(new LatteCompanion());
        nei = Loader.isModLoaded("NotEnoughItems");
        if (nei) LatteNei.install();
    }

    @Desugar
    record Frame(int x, int y, int width, int height) {

        int centerX() {
            return x + width / 2;
        }

        int centerY() {
            return y + height / 2;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }

        boolean hit(int mx, int my) {
            if (!contains(mx, my)) return false;
            // Leave the transparent corners available to the screen.
            int row = 100 * (my - y) / height;
            int half = row < 10 ? 27 : row < 60 ? 39 : 45;
            return 100 * Math.abs(mx - centerX()) <= half * width;
        }

        boolean covers(int left, int top, int w, int h) {
            return w > 0 && h > 0 && left < x + width && top < y + height && left + w > x && top + h > y - CAPTION;
        }

        /** Keep the feet in place. Move left at full size before shrinking below a short sidebar. */
        Frame avoid(int left, int top, int w, int h) {
            if (!covers(left, top, w, h)) return this;
            int bottom = y + height;
            int beside = Math.min(width, left - 2 - 5);
            int below = Math.min(width, (bottom - top - h - CAPTION - 2) * 10 / 9);
            int size = Math.max(beside, below);
            if (size < MIN_WIDTH) return null;
            int right = beside >= below ? left - 2 : x + width;
            int tall = Math.min(height, size * 9 / 10);
            return new Frame(right - size, bottom - tall, size, tall);
        }
    }

    static Frame fit(int screenHeight, int left, int right, int bottom) {
        // The largest wave extends almost eleven model units to either side. Give the hands room
        // without moving the feet off the bottom of the window or changing scale between poses.
        int width = Math.min(right - left, Math.max(68, Math.min(154, screenHeight * 3 / 7)));
        if (width < MIN_WIDTH) return null;
        int height = Math.min(screenHeight / 2, width * 9 / 10);
        if (bottom < height + CAPTION + 2) return null;
        return new Frame(right - width, bottom - height, width, height);
    }

    static Frame hud(int width, int height) {
        View view = LatteClient.view();
        if (view != null && view.pose == LattePose.EMERGE) return null;
        int left = LatteChatClearance.leftLimit(height, height / 2 - CAPTION, height);
        return fit(height, left, width / 2 - 96, height);
    }

    static Frame bounds(GuiScreen screen) {
        View view = LatteClient.view();
        if (view == null || !view.mounted
            || view.pose == LattePose.EMERGE
            || MC.theWorld == null
            || screen != MC.currentScreen
            || !(screen instanceof GuiContainer gui)
            || gui instanceof GuiContainerCreative
            || MC.thePlayer == null
            || MC.gameSettings.touchscreen
            || MC.gameSettings.hideGUI
            || MC.gameSettings.showDebugInfo
            || WorldCameras.currentOwnerId() != null
            || gui.inventorySlots != MC.thePlayer.openContainer
            || !LatteHandOffer.supports(MC.thePlayer)
            || LatteCursorInput.typing(MC)) return null;
        GuiContainerAccessor access = (GuiContainerAccessor) gui;
        int left = access.getGuiLeft();
        int w = access.getXSize(), h = access.getYSize();
        ModularScreen modular = ModularScreen.getCurrent();
        if (modular != null) {
            if (!(gui.inventorySlots instanceof ModularContainer) || ModularScreen.isActive("gtit", LatteHandbook.ID)
                || modular.isOverlay()
                || modular.getContainer() != gui.inventorySlots
                || modular.getContext()
                    .getParentScreen() != null
                || modular.getMainPanel()
                    .isOpening()
                || modular.getMainPanel()
                    .isClosing()
                || modular.getPanelManager()
                    .isClosed()
                || modular.getPanelManager()
                    .getOpenPanels()
                    .size() != 1
                || modular.getContext()
                    .isFocused()
                || modular.getContext()
                    .hasDraggable())
                return null;
            var area = modular.getMainPanel()
                .getArea();
            left = area.x;
            w = area.width;
            h = area.height;
        } else if (gui.inventorySlots instanceof ModularUIContainer) {
            if (!(gui instanceof ModularGui machine) || machine.getContext()
                .getScreen() != machine
                || machine.getContext()
                    .getMainWindow()
                    .isClosing()
                || machine.getCursor()
                    .getFocused() != null
                || machine.getCursor()
                    .hasDraggable())
                return null;
        } else {
            if (gui.inventorySlots instanceof ModularContainer
                || gui.inventorySlots == MC.thePlayer.inventoryContainer && !(gui instanceof GuiInventory)) return null;
        }
        if (w < 1 || h < 1 || w * 5 >= gui.width * 4 || h * 10 >= gui.height * 9) return null;
        int footer = nei && LatteNei.hasFooter() ? 28 : 0;
        Frame frame = fit(gui.height, 5, left - 7, gui.height - footer);
        // NEI can re-center even with active effects. Use the actual potion column, not a GUI offset heuristic.
        int effects = gui instanceof GuiInventory ? MC.thePlayer.getActivePotionEffects()
            .size() : 0;
        int effectsHeight = effects > 0 ? 32 + (effects > 5 ? 132 / (effects - 1) : 33) * (effects - 1) : 0;
        while (frame != null) {
            Frame before = frame;
            if (gui instanceof ModularGui machine) {
                // Machine covers and tabs may sit to the left of the declared GUI rectangle.
                for (var widget : machine.getContext()
                    .getMainWindow()
                    .getChildren()) {
                    var pos = widget.getAbsolutePos();
                    if (pos.x >= left || !widget.isEnabled()) continue;
                    var size = widget.getSize();
                    frame = frame.avoid(pos.x, pos.y, size.width, size.height);
                    if (frame == null) return null;
                }
            }
            if (effects > 0) frame = frame.avoid(left - 124, access.getGuiTop(), 140, effectsHeight);
            if (frame == null) return null;
            // Baubles and machine slots can extend beyond the container's declared rectangle.
            for (int i = 0; i < gui.inventorySlots.inventorySlots.size(); ++i) {
                Slot slot = gui.inventorySlots.getSlot(i);
                if (access.getGuiLeft() + slot.xDisplayPosition - 1 >= left) continue;
                frame = frame.avoid(
                    access.getGuiLeft() + slot.xDisplayPosition - 1,
                    access.getGuiTop() + slot.yDisplayPosition - 1,
                    18,
                    18);
                if (frame == null) return null;
            }
            for (GuiButton b : ((GuiScreenAccessor) gui).getButtonList()) {
                if (b.visible) frame = frame.avoid(b.xPosition, b.yPosition, b.width, b.height);
                if (frame == null) return null;
            }
            // A move can uncover a different button. Each retry strictly reduces the right edge or width.
            if (before == frame) return !nei || LatteNei.clear(gui, frame) ? frame : null;
        }
        return null;
    }

    static void clear() {
        gesture = null;
        tap = null;
        swallowed = carrying = hintTime = hoverTime = 0;
        painted = gear = null;
        gearHint = null;
        pending = null;
        picking = false;
        RECEIPTS.clear();
        hint = null;
    }

    private static void focus(GuiScreen screen) {
        if (screen == gesture) return;
        clear();
        gesture = screen;
    }

    static void tick() {
        focus(MC.currentScreen);
        if (gesture == null) return;
        if (hintTime > 0) {
            hintTime--;
            // A temporary input can be returned by the server while the same root window stays open.
            if ("stow".equals(hint) && MC.thePlayer != null
                && (MC.thePlayer.inventory.getItemStack() != null || canSwitch(gesture))) hintTime = 0;
        }
        if (hoverTime > 0 && hoverTime < 20) hoverTime++;
        // Apply the server's cursor only for the exact screen, gesture and held stack that requested it.
        Receipt result;
        while ((result = RECEIPTS.poll()) != null) {
            if (pending == null || result.serial != sequence || MC.thePlayer.openContainer.windowId != result.window)
                continue;
            if (result.replace && ItemStack.areItemStacksEqual(pending, MC.thePlayer.inventory.getItemStack()))
                MC.thePlayer.inventory.setItemStack(result.held);
            pending = null;
            if (result.result != Result.OK && result.result != Result.CHANGED) note(
                result.result.name()
                    .toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static void note(String key) {
        hint = key;
        hintTime = 34;
    }

    @SubscribeEvent
    public void before(GuiScreenEvent.DrawScreenEvent.Pre e) {
        partial = e.renderPartialTicks;
        drawn = false;
        gear = null;
        gearHint = null;
    }

    @SubscribeEvent
    public void after(GuiScreenEvent.DrawScreenEvent.Post e) {
        if (!drawn) draw(e.gui, e.mouseX, e.mouseY);
    }

    /** NEI calls this before the vanilla cursor and tooltips. Post is a fallback for screens that skip NEI. */
    static void draw(GuiScreen screen, int mx, int my) {
        if (drawn || screen != MC.currentScreen) return;
        drawn = true;
        painted = null;
        Frame f = bounds(screen);
        if (f == null) {
            hoverTime = 0;
            return;
        }
        focus(screen);
        boolean hot = f.hit(mx, my);
        if (!hot) hoverTime = 0;
        else if (hoverTime == 0) hoverTime = 1;
        float yaw = (float) (20 * Math.tanh((mx - f.centerX()) / (double) f.width()) - 7);
        float pitch = (float) (13 * Math.tanh((my - f.y() - f.height() * .36) / f.height()));
        String prompt = prompt(hot, true);
        if (LatteClient.drawPortrait(f, screen.width, screen.height, partial, yaw, pitch, prompt)) painted = f;
    }

    static boolean interested(String prompt) {
        if (prompt == null) return false;
        return switch (prompt) {
            case "touch", "chat", "open", "pat", "play", "share" -> true;
            default -> false;
        };
    }

    static String prompt(boolean hot, boolean showTouch) {
        if (hintTime > 0) return hint;
        View view = LatteClient.view();
        if (!hot || pending != null || view == null) return null;
        ItemStack carried = MC.thePlayer.inventory.getItemStack();
        if (carried == null && (!showTouch || hoverTime < 9)) return null;
        boolean waiting = LatteClient.seconds(view.replyDelay) > 0;
        if (carried == null) {
            if (LatteBinding.held(MC.gameSettings.keyBindSneak))
                return view.busy ? "busy" : view.canManage ? "pat" : "far";
            if (view.canManage && !view.busy && MC.gameSettings.keyBindSneak.getKeyCode() != 0 && hoverTime >= 20)
                return "pat";
            if (!canSwitch(MC.currentScreen)) return view.busy || waiting ? "stow" : "chat";
            return view.busy || waiting ? "open" : "touch";
        }
        if (view.busy) return "busy";
        if (!LatteHandOffer.accepts(carried)) return "unsafe";
        if (!view.canManage) return "far";
        if (!LatteHandOffer.isFood(carried)) return waiting ? "busy" : "play";
        return LatteClient.seconds(view.meal) > 0 ? "full" : "share";
    }

    /** The inventory page offers its existing full figure. It never creates a second mounted portrait. */
    static void gearTarget(int x, int y, int width, int height, int mx, int my) {
        if (!(MC.currentScreen instanceof GuiContainer gui) || !LatteHandbook.showingGear()) return;
        focus(gui);
        gear = new Frame(x, y, width, height);
        gearHint = prompt(gear.contains(mx, my), false);
    }

    static String gearPrompt() {
        return gearHint;
    }

    static void shareInBook() {
        if (LatteHandbook.showingGear() && MC.currentScreen instanceof GuiContainer gui) {
            focus(gui);
            offer();
        }
    }

    private static void offer() {
        if (pending != null) return;
        ItemStack held = MC.thePlayer.inventory.getItemStack();
        if (held == null) return;
        LatteHandOffer offer = LatteHandOffer.capture(MC.thePlayer);
        if (offer == null) {
            note("unsafe");
            return;
        }
        pending = held.copy();
        offeredAt = Minecraft.getSystemTime();
        LatteChannel.offer(offer, ++sequence);
    }

    /** MouseTweaks can call windowClick directly between input events, before a serving is acknowledged. */
    public static boolean awaitingCursor(EntityPlayer player, int windowId) {
        return pending != null && gesture == MC.currentScreen
            && gesture instanceof GuiContainer gui
            && player == MC.thePlayer
            && player != null
            && gui.inventorySlots == player.openContainer
            && player.openContainer.windowId == windowId;
    }

    static boolean guardKey(boolean close, boolean repeat, long elapsedMillis) {
        // A fresh close press is always available if an acknowledgement is lost. Never retry an offer.
        return !close || repeat || elapsedMillis < 3000L;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void keyboard(KeyboardInputEvent.Pre e) {
        if (!Keyboard.getEventKeyState()) return;
        int code = Keyboard.getEventKey();
        boolean close = code == Keyboard.KEY_ESCAPE || LatteBinding.matches(MC.gameSettings.keyBindInventory, code);
        if (pending != null && gesture == e.gui) {
            // Closing a vanilla container drops its entire cursor, even while the server is processing the offer.
            if (guardKey(close, Keyboard.isRepeatEvent(), Minecraft.getSystemTime() - offeredAt)) {
                e.setCanceled(true);
                if (close) note("busy");
            }
            return;
        }
        if (!close && !Keyboard.isRepeatEvent() && shortcut(e.gui, code)) e.setCanceled(true);
    }

    static boolean shortcut(GuiScreen screen, int code) {
        if (!LatteClient.matchesShortcut(code) || LatteBinding.matches(MC.gameSettings.keyBindInventory, code))
            return false;
        return open(screen);
    }

    private static boolean canSwitch(GuiScreen screen) {
        if (MC.thePlayer == null || LatteClient.view() == null
            || LatteClient.view().pose == LattePose.EMERGE
            || MC.gameSettings.touchscreen
            || screen != MC.currentScreen
            || !(screen instanceof GuiContainer gui)
            || !LatteHandbook.clearInventory(MC.thePlayer)
            || pending != null
            || picking
            || carrying != 0
            || swallowed != 0
            || gui.inventorySlots != MC.thePlayer.openContainer
            || !LatteHandOffer.supports(MC.thePlayer)
            || ((GuiContainerAccessor) gui).getDragSplitting()
            || OverlayStack.isHoveringOverlay()
            || LatteCursorInput.typing(MC)) return false;
        Container window = gui.inventorySlots;
        if (gui instanceof GuiInventory) return window == MC.thePlayer.inventoryContainer;
        if (gui instanceof ModularGui && window.getClass() == ModularUIContainer.class
            || window.getClass() == ModularContainer.class) return machineReady(window);
        return storage(gui.getClass(), window.getClass());
    }

    // Crafting, repairs, trading and enchanting can drop inputs when closed. A beacon may be mid-payment.
    static boolean storage(Class<?> gui, Class<?> window) {
        return gui == GuiChest.class && window == ContainerChest.class
            || gui == GuiFurnace.class && window == ContainerFurnace.class
            || gui == GuiBrewingStand.class && window == ContainerBrewingStand.class
            || gui == GuiHopper.class && window == ContainerHopper.class
            || gui == GuiDispenser.class && window == ContainerDispenser.class;
    }

    // GT's modification table, for example, can drop a temporary tool if the inventory is full.
    private static boolean machineReady(Container window) {
        for (Object entry : window.inventorySlots) {
            Slot slot = (Slot) entry;
            if (slot.inventory == MC.thePlayer.inventory) continue;
            if (slot instanceof ModularSlot modern && (modern.isPhantom() || ModularSlot.isPlayerSlot(modern)
                || modern.getItemHandler() instanceof MTEItemStackHandler)) continue;
            if (slot instanceof BaseSlot legacy
                && (legacy.isPhantom() || legacy.getItemHandler() instanceof PlayerMainInvWrapper
                    || legacy.getItemHandler() instanceof MTEItemStackHandler))
                continue;
            if (slot.getHasStack()) return false;
        }
        return true;
    }

    private static boolean open(GuiScreen screen) {
        // A shortcut must respect the same root, editor, and drag checks as a click on the portrait.
        if (!(screen instanceof GuiInventory || screen instanceof GuiChest) && bounds(screen) == null) return false;
        if (!canSwitch(screen)) return false;
        // The old window must finish closing before OPEN. A late C0D or MUI close would close the new book.
        var modular = ModularScreen.getCurrent();
        if (modular != null) modular.close();
        else if (screen instanceof ModularGui machine) machine.getContext()
            .getMainWindow()
            .closeWindow();
        else MC.thePlayer.closeScreen();
        if (MC.currentScreen == null && MC.thePlayer != null && LatteHandbook.ready(MC.thePlayer))
            LatteChannel.ask(Action.OPEN);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void input(MouseInputEvent.Pre e) {
        int button = Mouse.getEventButton();
        if (pending != null && gesture == e.gui && (button > 1 || Mouse.getEventDWheel() != 0)) {
            e.setCanceled(true);
            return;
        }
        if (button > 1 && Mouse.getEventButtonState() && shortcut(e.gui, button - 100)) e.setCanceled(true);
        if (button < 0 || button > 1 || Mouse.getEventDWheel() != 0) return;
        int x = Mouse.getEventX() * e.gui.width / MC.displayWidth;
        int y = e.gui.height - Mouse.getEventY() * e.gui.height / MC.displayHeight - 1;
        if (mouse(e.gui, x, y, button, Mouse.getEventButtonState())) e.setCanceled(true);
    }

    static boolean mouse(GuiScreen screen, int x, int y, int button, boolean down) {
        return mouse(screen, x, y, button, down, button == 1 && LatteBinding.held(MC.gameSettings.keyBindSneak));
    }

    static boolean mouse(GuiScreen screen, int x, int y, int button, boolean down, boolean sneak) {
        if (screen != MC.currentScreen || !(screen instanceof GuiContainer)
            || MC.thePlayer == null
            || button < 0
            || button > 1) return false;
        focus(screen);
        int mask = 1 << button;
        if (down) {
            tap = null;
            // The next vanilla slot click must see the acknowledged stack size, even on a high latency connection.
            if (pending != null) {
                swallowed |= mask;
                return true;
            }
            // Taking a stack and releasing over her is one gesture. Vanilla still owns that slot's release.
            GuiContainerAccessor container = (GuiContainerAccessor) screen;
            // A press on the chest title can carry a stack without starting a split. Preserve its release
            // even if a second button taps the portrait, otherwise vanilla treats the release as slot -999.
            if ((container.getDragSplitting() || (carrying & ~mask) != 0 || button != 0 && picking)
                && paintedAt(screen, x, y)) {
                swallowed |= mask;
                return true;
            }
            boolean inside = x >= container.getGuiLeft() && x < container.getGuiLeft() + container.getXSize()
                && y >= container.getGuiTop()
                && y < container.getGuiTop() + container.getYSize();
            boolean held = MC.thePlayer.inventory.getItemStack() != null;
            carrying = (carrying & ~mask) | (inside && held ? mask : 0);
            if (button == 0) picking = inside && !held && !MC.gameSettings.touchscreen && !GuiScreen.isShiftKeyDown();
            if (!click(screen, x, y, button, sneak)) return false;
            if (button == 0) picking = false;
            carrying &= ~mask;
            swallowed |= mask;
            return true;
        }
        if ((swallowed & mask) != 0) {
            swallowed &= ~mask;
            Tap pressed = tap;
            if (pressed != null && pressed.button() == button) {
                tap = null;
                pressed.release(screen, x, y, sneak);
            }
            return true;
        }
        GuiContainerAccessor container = (GuiContainerAccessor) screen;
        boolean startedInside = (carrying & mask) != 0;
        carrying &= ~mask;
        boolean split = container.getDragSplitting();
        if (!MC.gameSettings.touchscreen && MC.thePlayer.inventory.getItemStack() != null
            && (split ? container.getDragSplittingSlots()
                .isEmpty() : startedInside)
            && paintedAt(screen, x, y)) {
            // A split with zero target slots would become a -999 drop on release, even over her face.
            // Vanilla cancels a split on a mismatched button, leaving any actual multi-slot drag untouched.
            GuiScreenAccessor mouse = (GuiScreenAccessor) screen;
            mouse.setEventButton(-1);
            if (split) {
                mouse.invokeMouseReleased(x, y, -1);
                if (ModularScreen.getCurrent() != null) ModularScreen.getCurrent()
                    .onMouseRelease(button);
            }
            picking = false;
            if (button == 0) click(screen, x, y, button, false);
            return true;
        }
        if (button == 0 && picking) {
            picking = false;
            if (MC.thePlayer.inventory.getItemStack() != null && !split) click(screen, x, y, 0, false);
        }
        return false;
    }

    static boolean overlaps(GuiScreen screen, double x, double y, double radius) {
        return screen == gesture && painted != null
            && LatteCursorInput
                .overlaps(x, y, radius, painted.x(), painted.y() - 24, painted.width(), painted.height() + 24);
    }

    private static boolean paintedAt(GuiScreen screen, int x, int y) {
        if (gear != null && screen == gesture && LatteHandbook.showingGear()) {
            // Empty-hand taps and turns belong to the actual MUI2 widget. Take only a carried stack.
            return MC.thePlayer.inventory.getItemStack() != null && gear.contains(x, y);
        }
        return screen == gesture && painted != null
            && (painted.contains(x, y) || LatteClient.onCaption(x, y))
            && !OverlayStack.isHoveringOverlay()
            && painted.equals(bounds(screen))
            && (!nei || LatteNei.free(x, y));
    }

    private static boolean click(GuiScreen screen, int x, int y, int button, boolean sneak) {
        if (button < 0 || button > 1) return false;
        if (!paintedAt(screen, x, y)) return false;
        ItemStack held = MC.thePlayer.inventory.getItemStack();
        if (gear == null && !painted.hit(x, y)) return held != null;
        if (pending != null) return true;
        hintTime = 0;
        hoverTime = 1;
        if (held == null) {
            Container window = MC.thePlayer.openContainer;
            if (swallowed == 0)
                tap = new Tap(painted, window, window.windowId, LatteClient.view().actor, button, sneak);
        } else if (button == 0) offer();
        // In particular, never translate a rejected stack into vanilla's outside-window drop (-999).
        return true;
    }

    /** Opening on release keeps the same mouse gesture from reaching the new handbook. */
    @Desugar
    private record Tap(Frame frame, Container window, int id, int actor, int button, boolean sneak) {

        void release(GuiScreen screen, int x, int y, boolean stillSneaking) {
            View view = LatteClient.view();
            if (view == null || view.actor != actor
                || MC.thePlayer.openContainer != window
                || window.windowId != id
                || MC.thePlayer.inventory.getItemStack() != null
                || pending != null
                || ((GuiContainerAccessor) screen).getDragSplitting()
                || !frame.equals(painted)
                || !frame.hit(x, y)
                || !paintedAt(screen, x, y)
                || button == 1 && sneak != stillSneaking) return;
            if (button == 1 && !sneak) {
                if (!open(screen)) note("stow");
            } else if (view.busy) note("busy");
            else if (button == 0) {
                if (LatteClient.seconds(view.replyDelay) == 0) LatteChannel.ask(Action.TALK);
            } else if (view.canManage) LatteChannel.ask(Action.PET);
            else note("far");
        }
    }
}

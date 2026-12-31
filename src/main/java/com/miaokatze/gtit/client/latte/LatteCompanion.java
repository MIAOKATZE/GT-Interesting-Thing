// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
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

/** One bottom-anchored portrait across the HUD and GUI. Native controls keep their input. */
public final class LatteCompanion {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final int CAPTION = 38;
    private static boolean nei;
    private static long hiddenUntil;
    private static Frame hiding;
    private static Departure departure;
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
    private static Container offeredIn;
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
    record Frame(int x, int y, int width, int height, int captionLeft, int captionWidth) {

        Frame(int x, int y, int width, int height) {
            this(x, y, width, height, x, width);
        }

        /** Growth changes the silhouette but keeps the mount and caption anchored. */
        Frame forLook(int style) {
            double scale = LatteRig.portraitScale(style);
            if (scale == 1) return this;
            int w = (int) Math.round(width * scale), h = (int) Math.round(height * scale);
            return new Frame(centerX() - w / 2, y + height - h, w, h, captionLeft, captionWidth);
        }

        int centerX() {
            return x + width / 2;
        }

        int centerY() {
            return y + height / 2;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }

        int hideSize() {
            return Math.max(11, Math.min(26, width / 4));
        }

        int hideX() {
            int size = hideSize();
            // At tiny scales keep the paw clickable without covering the face.
            if (height <= 2 * size) {
                return x >= size ? x - size : Math.min(x + width, captionLeft + captionWidth - size);
            }
            return Math.max(2, x + width / 14 - size / 2);
        }

        int hideY() {
            return y + height - hideSize();
        }

        boolean hideButton(int mx, int my) {
            int u = mx - hideX(), v = my - hideY();
            return u >= 0 && v >= 0 && u < hideSize() && v < hideSize();
        }

        boolean hit(int mx, int my) {
            if (!contains(mx, my) || hideButton(mx, my)) return false;
            // Leave the transparent corners available to the screen.
            int row = 100 * (my - y) / height;
            int half = row < 10 ? 27 : row < 60 ? 39 : 45;
            return 100 * Math.abs(mx - centerX()) <= half * width;
        }
    }

    static Frame mounted(int width, int height, int position, int size, int style) {
        var area = LatteMountArea.frame(width, height, position, size);
        if (area == null) return null;
        // Allow 40 units for the bubble and its margins even when the portrait is smaller.
        int caption = Math.max(44, area.width());
        int left = Math.max(0, Math.min(width - caption, area.x() + area.width() / 2 - caption / 2));
        return new Frame(area.x(), area.y(), area.width(), area.height(), left, caption).forLook(style);
    }

    /** A local pause follows the owner across screens, never changing the server's mounted flag. */
    public static boolean hidden() {
        return hiddenUntil != 0 && Minecraft.getSystemTime() < hiddenUntil;
    }

    public static void restore() {
        hiddenUntil = 0;
        departure = null;
    }

    static Frame hud(int width, int height) {
        LatteCursorSettings settings = LatteCursorSettings.current();
        if (!settings.portraitHud || hidden()) return null;
        View view = LatteClient.view();
        if (view == null || !view.mounted || view.pose == LattePose.EMERGE) return null;
        return mounted(width, height, settings.portraitPosition, settings.portraitSize, view.appearance.ordinal());
    }

    static Frame bounds(GuiScreen screen) {
        View view = LatteClient.view();
        if (view == null || !view.mounted
            || view.pose == LattePose.EMERGE
            || hidden()
            || MC.theWorld == null
            || screen == null
            || screen != MC.currentScreen
            || MC.thePlayer == null
            || !MC.thePlayer.isEntityAlive()
            || MC.gameSettings.hideGUI
            || MC.gameSettings.showDebugInfo
            || WorldCameras.currentOwnerId() != null) return null;
        // The handbook has its own live model and input targets, including the mount preview.
        LatteCursorSettings settings = LatteCursorSettings.current();
        if (!settings.portraitGui || ModularScreen.isActive("gtit", LatteHandbook.ID)) return null;
        return mounted(
            screen.width,
            screen.height,
            settings.portraitPosition,
            settings.portraitSize,
            view.appearance.ordinal());
    }

    /** Test only the pointer, never move the portrait to clear a panel, extended slot or bookmark. */
    private static boolean free(GuiScreen screen, int x, int y) {
        if (OverlayStack.isHoveringOverlay()
            || LatteCursorInput.overButton(((GuiScreenAccessor) screen).getButtonList(), x, y, 0)) return false;
        ModularScreen modular = ModularScreen.getCurrent();
        if (modular != null && modular.getContext()
            .isHovered()) return false;
        if (screen instanceof ModularGui machine && machine.getCursor()
            .getHovered() != null) return false;
        if (!(screen instanceof GuiContainer gui)) return true;
        GuiContainerAccessor access = (GuiContainerAccessor) gui;
        if (inside(access, x, y)
            || LatteCursorInput.overSlot(gui.inventorySlots, access.getGuiLeft(), access.getGuiTop(), x, y, 0))
            return false;
        return !nei || !LatteNei.active(modular) || LatteNei.free(x, y) && !LatteNei.reserved(gui, x, y, 0);
    }

    private static boolean root(ModularScreen screen) {
        var panels = screen.getPanelManager();
        if (screen.isOverlay() || panels.isClosed()
            || panels.getOpenPanels()
                .size() != 1)
            return false;
        var main = screen.getMainPanel();
        return screen.getContext()
            .getParentScreen() == null && !main.isOpening()
            && !main.isClosing();
    }

    private static boolean root(ModularGui gui) {
        var context = gui.getContext();
        return context.getScreen() == gui && context.hasWindows()
            && context.getCurrentWindow() == context.getMainWindow()
            && !context.getMainWindow()
                .isClosing();
    }

    private static boolean interactive(GuiScreen screen) {
        if (!(screen instanceof GuiContainer gui) || gui instanceof GuiContainerCreative
            || MC.gameSettings.touchscreen
            || gui.inventorySlots != MC.thePlayer.openContainer
            || !LatteHandOffer.supports(MC.thePlayer)
            || LatteCursorInput.typing(MC)) return false;
        ModularScreen modular = ModularScreen.getCurrent();
        if (modular != null)
            return gui.inventorySlots instanceof ModularContainer && modular.getContainer() == gui.inventorySlots
                && !ModularScreen.isActive("gtit", LatteHandbook.ID)
                && root(modular)
                && !modular.getContext()
                    .hasDraggable();
        if (gui.inventorySlots instanceof ModularUIContainer) return gui instanceof ModularGui machine && root(machine)
            && !machine.getCursor()
                .hasDraggable();
        return !(gui.inventorySlots instanceof ModularContainer)
            && (gui.inventorySlots != MC.thePlayer.inventoryContainer || gui instanceof GuiInventory);
    }

    static void clear() {
        restore();
        resetInput();
    }

    private static void resetInput() {
        gesture = null;
        hiding = null;
        departure = null;
        tap = null;
        swallowed = carrying = hintTime = hoverTime = 0;
        painted = gear = null;
        gearHint = null;
        pending = null;
        offeredIn = null;
        picking = false;
        RECEIPTS.clear();
        hint = null;
    }

    private static void focus(GuiScreen screen) {
        if (screen == gesture) return;
        resetInput();
        gesture = screen;
    }

    static void tick() {
        focus(MC.currentScreen);
        if (gesture == null) return;
        if (pending != null && !awaitingCursor(MC.thePlayer, offeredIn.windowId)) {
            pending = null;
            offeredIn = null;
        }
        if (hintTime > 0) {
            hintTime--;
            // A temporary input can be returned by the server while the same root window stays open.
            if ("stow".equals(hint) && MC.thePlayer != null
                && (MC.thePlayer.inventory.getItemStack() != null || canSwitch(gesture))) hintTime = 0;
        }
        if (hoverTime > 0 && hoverTime < 61) hoverTime++;
        // Apply the server's cursor only for the exact screen, gesture and held stack that requested it.
        Receipt result;
        while ((result = RECEIPTS.poll()) != null) {
            if (pending == null || result.serial != sequence || MC.thePlayer.openContainer.windowId != result.window)
                continue;
            if (result.replace && ItemStack.areItemStacksEqual(pending, MC.thePlayer.inventory.getItemStack()))
                MC.thePlayer.inventory.setItemStack(result.held);
            pending = null;
            offeredIn = null;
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
        painted = null;
        gear = null;
        gearHint = null;
    }

    /** Called once after screen, NEI and MUI2 foreground rendering. */
    static void draw(GuiScreen screen, int mx, int my, float partial) {
        if (screen == null || screen != MC.currentScreen) return;
        if (departure != null) {
            if (screen == gesture && departure.draw(screen, Minecraft.getSystemTime())) return;
            departure = null;
        }
        Frame f = bounds(screen);
        if (f == null) {
            hoverTime = 0;
            return;
        }
        focus(screen);
        boolean paw = f.hideButton(mx, my);
        boolean available = (paw || f.hit(mx, my)) && free(screen, mx, my) && !LatteCursorInput.typing(MC);
        boolean looking = !paw && available;
        boolean hot = looking && interactive(screen);
        if (!hot) hoverTime = 0;
        else if (hoverTime == 0) hoverTime = 1;
        float yaw = yaw((mx - f.x()) / (double) f.width());
        float pitch = pitch((my - f.y()) / (double) f.height());
        boolean hide = paw && available && MC.thePlayer.inventory.getItemStack() == null && pending == null;
        String prompt = hide ? "hide" : prompt(hot, true);
        boolean curious = looking && MC.thePlayer.inventory.getItemStack() == null || interested(prompt);
        if (LatteClient.drawPortrait(f, screen.width, screen.height, partial, yaw, pitch, prompt, curious)) {
            painted = f;
            LatteBubble.drawHide(f.hideX(), f.hideY(), f.hideSize(), hide, hide && f.equals(hiding));
        }
    }

    static float yaw(double u) {
        return (float) (20 * Math.tanh(u - .5) - 7);
    }

    static float pitch(double v) {
        return (float) (13 * Math.tanh(v - .36));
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
        if (carried == null && (!showTouch || hoverTime < 12 || hoverTime > 60)) return null;
        boolean waiting = LatteClient.seconds(view.replyDelay) > 0;
        if (carried == null) {
            boolean sneak = LatteBinding.held(MC.gameSettings.keyBindSneak);
            if (sneak || hoverTime >= 32 && MC.gameSettings.keyBindSneak.getKeyCode() != 0) {
                if (canSwitch(MC.currentScreen)) return "open";
                if (sneak) return "stow";
            }
            if (view.busy) return "busy";
            if (waiting) return view.canManage ? "pat" : null;
            return view.canManage ? "touch" : "chat";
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
        offeredIn = MC.thePlayer.openContainer;
        offeredAt = Minecraft.getSystemTime();
        LatteChannel.offer(offer, ++sequence);
    }

    /** MouseTweaks can call windowClick directly between input events, before a serving is acknowledged. */
    public static boolean awaitingCursor(EntityPlayer player, int windowId) {
        return pending != null && gesture == MC.currentScreen
            && gesture instanceof GuiContainer gui
            && player == MC.thePlayer
            && player != null
            && player.openContainer == offeredIn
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
        if (LatteBinding.matches(MC.gameSettings.keyBindInventory, code)) return false;
        if (LatteClient.matchesShortcut(code)) return open(screen);
        return LatteClient.matchesResponse(code) && gesture == screen
            && painted != null
            && canSwitch(screen)
            && painted.equals(bounds(screen))
            && LatteClient.respond();
    }

    private static boolean canSwitch(GuiScreen screen) {
        if (MC.thePlayer == null || LatteClient.view() == null
            || LatteClient.view().pose == LattePose.EMERGE
            || MC.gameSettings.touchscreen
            || screen != MC.currentScreen
            || !(screen instanceof GuiContainer gui)
            || !LatteHandbook.clearInventory(MC.thePlayer)
            || pending != null
            || hiding != null
            || picking
            || carrying != 0
            || swallowed != 0
            || ((GuiContainerAccessor) gui).getDragSplitting()
            || OverlayStack.isHoveringOverlay()
            || !interactive(screen)) return false;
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
        if (screen != MC.currentScreen || screen == null || MC.thePlayer == null || button < 0 || button > 1)
            return false;
        focus(screen);
        if (button == 0 && hideClick(screen, x, y, down)) return true;
        if (!(screen instanceof GuiContainer)) return false;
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
            boolean inside = inside(container, x, y);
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

    private static boolean inside(GuiContainerAccessor container, int x, int y) {
        return x >= container.getGuiLeft() && x < container.getGuiLeft() + container.getXSize()
            && y >= container.getGuiTop()
            && y < container.getGuiTop() + container.getYSize();
    }

    private static boolean hideClick(GuiScreen screen, int x, int y, boolean down) {
        if (!down && hiding == null) return false;
        Frame pressed = hiding;
        hiding = null;
        boolean over = painted != null && painted.hideButton(x, y)
            && free(screen, x, y)
            && !LatteCursorInput.typing(MC)
            && pending == null
            && MC.thePlayer.inventory.getItemStack() == null
            && !picking
            && carrying == 0
            && swallowed == 0
            && (!(screen instanceof GuiContainer) || !((GuiContainerAccessor) screen).getDragSplitting())
            && screen == gesture
            && painted.equals(bounds(screen));
        if (down) {
            if (over) hiding = painted;
            return over;
        }
        if (over && pressed.equals(painted)) {
            long now = Minecraft.getSystemTime();
            var settings = LatteCursorSettings.current();
            hiddenUntil = now + 1000L * settings.portraitHideSeconds;
            if (settings.portraitMotion) {
                View view = LatteClient.view();
                departure = new Departure(
                    pressed,
                    screen.width,
                    screen.height,
                    view.actor,
                    view.appearance.ordinal(),
                    view.pose,
                    now);
            }
            painted = null;
            tap = null;
            hoverTime = hintTime = 0;
        }
        return true;
    }

    /** A local gesture, including in paused menus. Neither the portrait nor the prop owns input. */
    @Desugar
    record Departure(Frame frame, int width, int height, int actor, int style, LattePose pose, long start) {

        static final int MILLIS = 1500;

        double offset(double phase) {
            double reach = .035 * LatteScroll.smooth(phase / .17) * (1 - LatteScroll.smooth((phase - .22) / .22));
            double hop = .066 * LatteScroll.smooth((phase - .56) / .13);
            double fall = LatteScroll.smooth((phase - .74) / .26);
            return frame.height() * (reach - hop) + (height - frame.y() + .066 * frame.height()) * fall;
        }

        boolean draw(GuiScreen screen, long now) {
            View view = LatteClient.view();
            if (view == null || view.actor != actor
                || screen.width != width
                || screen.height != height
                || now < start
                || now - start >= MILLIS
                || MC.gameSettings.hideGUI
                || WorldCameras.currentOwnerId() != null) return false;
            float phase = (now - start) / (float) MILLIS;
            double dy = offset(phase);
            double sx = (double) MC.displayWidth / width, sy = (double) MC.displayHeight / height;
            int bottom = (int) Math.round((height - frame.y() - frame.height() - dy) * sy);
            if (!LatteModels.depart(
                style,
                pose,
                phase,
                (int) Math.round(frame.x() * sx),
                bottom,
                (int) Math.round(frame.width() * sx),
                (int) Math.round(frame.height() * sy))) return false;
            // Spring out of the switch into the open hand. At contact the same mesh changes
            // from GUI coordinates to the palm socket inside the portrait's depth pass.
            LattePawKey key = LatteModels.pawKey();
            if (phase < LattePawKey.GRASP || key == null) {
                double take = LatteScroll.smooth((phase - .11) / (LattePawKey.GRASP - .11));
                double across = key == null ? LatteScroll.smooth((phase - LattePawKey.GRASP) / .25) : 0;
                double size = frame.hideSize() + (.23 * frame.width() - frame.hideSize()) * take;
                double x = frame.hideX() + (frame.hideSize() - size) / 2;
                double y = frame.hideY() + (frame.hideSize() - size) / 2;
                x += (frame.x() + (.16 + .34 * across) * frame.width() - size / 2 - x) * take;
                y += (frame.y() + (.84 - .13 * across) * frame.height() - size / 2 - y) * take + dy;
                if (key != null) key.draw(x, y, size, false, phase < .06F);
                else LatteBubble
                    .drawHide((int) Math.round(x), (int) Math.round(y), (int) Math.round(size), false, false);
            }
            return true;
        }
    }

    static boolean overlaps(GuiScreen screen, double x, double y, double radius) {
        // The cursor and its idle props can render before the mounted portrait.
        Frame frame = bounds(screen);
        if (frame == null) return false;
        int left = Math.min(frame.hideX(), frame.captionLeft());
        int right = Math.max(frame.hideX() + frame.hideSize(), frame.captionLeft() + frame.captionWidth());
        return LatteCursorInput
            .overlaps(x, y, radius, left, frame.y() - CAPTION, right - left, frame.height() + CAPTION);
    }

    private static boolean paintedAt(GuiScreen screen, int x, int y) {
        if (gear != null && screen == gesture && LatteHandbook.showingGear()) {
            // Empty-hand taps and turns belong to the actual MUI2 widget. Take only a carried stack.
            return MC.thePlayer.inventory.getItemStack() != null && gear.contains(x, y);
        }
        // Keep outside-window drop protection over blank pixels, even if the current container
        // does not allow feeding. A real slot or control always owns its own press and release.
        return screen == gesture && painted != null
            && screen instanceof GuiContainer
            && (painted.contains(x, y) || painted.hideButton(x, y) || LatteClient.onCaption(x, y))
            && painted.equals(bounds(screen))
            && free(screen, x, y);
    }

    private static boolean click(GuiScreen screen, int x, int y, int button, boolean sneak) {
        if (button < 0 || button > 1) return false;
        if (!paintedAt(screen, x, y)) return false;
        ItemStack held = MC.thePlayer.inventory.getItemStack();
        if (gear == null && (!painted.hit(x, y) || !interactive(screen))) return held != null;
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

    static Action tapAction(int button, boolean sneak, boolean stillSneaking) {
        if (button == 0) return Action.TALK;
        if (button != 1 || sneak != stillSneaking) return null;
        return sneak ? Action.OPEN : Action.INTERACT;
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
                || !interactive(screen)) return;
            Action action = tapAction(button, sneak, stillSneaking);
            if (action == null) return;
            if (action == Action.OPEN) {
                if (!open(screen)) note("stow");
            } else if (view.busy) note("busy");
            else if (action == Action.INTERACT || LatteClient.seconds(view.replyDelay) == 0) LatteChannel.ask(action);
        }
    }
}

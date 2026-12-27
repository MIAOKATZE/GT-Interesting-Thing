// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.MinecraftForge;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiContainerAccessor;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiScreenAccessor;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.gtnewhorizons.modularui.api.math.Pos2d;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularGui;
import com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer;
import com.miaokatze.gtit.latte.LatteActor;
import com.miaokatze.gtit.latte.LatteChannel;
import com.miaokatze.gtit.latte.LatteHandOffer;
import com.miaokatze.gtit.latte.LatteHandbook;
import com.miaokatze.gtit.latte.LatteModernWindow;
import com.miaokatze.gtit.latte.LattePose;

import codechicken.nei.BookmarkPanel;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Private integrated client only. Use GUI coordinates after LWJGL decoding, never the desktop pointer. */
@SideOnly(Side.CLIENT)
public final class LatteCompanionProbe {

    private static final String HIDE = "inventory.hidden";
    private static final int SAMPLE = -176641;
    private static final String SAMPLE_LINE = "前面那条小河，有鱼在跳。";
    private static final LatteCompanionProbe OBSERVER = new LatteCompanionProbe();
    private static boolean watching;
    private static int muted, audible, seatedAt;
    private static int binding;
    private static EntityPlayer.EnumChatVisibility visibility;
    private static Boolean original;

    private LatteCompanionProbe() {}

    public static void start() {
        if (watching) return;
        LatteBindingProbe.verify();
        muted = audible = 0;
        LatteCursorProbe.begin();
        MinecraftForge.EVENT_BUS.register(OBSERVER);
        watching = true;
    }

    @SubscribeEvent
    public void sound(PlaySoundEvent17 event) {
        if (event.sound == null || !event.name.startsWith("latte.")
            || !"gtit".equals(
                event.sound.getPositionedSoundLocation()
                    .getResourceDomain()))
            return;
        var view = LatteClient.view();
        if (view == null) return;
        LatteCursorProbe.observe(event.name);
        if (view.voice == 2) muted++;
        else audible++;
        System.out.println("[GTIT-LATTE-SOUND] " + event.name + " voice=" + view.voice + " pose=" + view.pose);
    }

    public static String shore(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        var view = LatteClient.view();
        var owner = mc.thePlayer;
        if (view == null || owner == null || mc.theWorld == null) return "no owner view";
        var live = mc.theWorld.getEntityByID(view.actor);
        var hook = owner.fishEntity;
        LattePose pose = switch (name) {
            case "fishing" -> LattePose.FISH;
            case "fishing-wait" -> LattePose.WATCH_FLOAT;
            default -> null;
        };
        int present = 0;
        String uuid = owner.getUniqueID()
            .toString();
        for (Object entity : mc.theWorld.loadedEntityList) {
            if (entity instanceof LatteActor a && !a.isDead && a.style() != LatteActor.TABBY && uuid.equals(a.owner()))
                present++;
        }
        boolean bank = present == 1 && live instanceof LatteActor actor
            && !actor.isDead
            && uuid.equals(actor.owner())
            && actor.getDistanceSqToEntity(owner) <= 36
            && mc.theWorld.loadedEntityList.contains(live)
            && (pose == null || actor.pose() == pose && view.pose == pose);
        boolean rod = owner.getHeldItem() != null && owner.getHeldItem()
            .getItem() == Items.fishing_rod;
        boolean floatInReach = hook != null && !hook.isDead && hook.getDistanceSqToEntity(owner) <= 64;
        if (bank && rod && (pose == null || floatInReach)) return null;
        return "owner=" + owner
            + " rod="
            + owner.getHeldItem()
            + " actor="
            + view.actor
            + "/"
            + view.pose
            + " live="
            + live
            + " pose="
            + (live instanceof LatteActor a ? a.pose() : null)
            + " present="
            + present
            + " tracked="
            + mc.theWorld.loadedEntityList.contains(live)
            + " float="
            + hook;
    }

    public static void quiet(String name) {
        if (!watching) throw new AssertionError("No sound observer for " + name);
        if ("home-seat".equals(name)) seatedAt = muted + audible;
        else if (seatedAt != muted + audible) throw new AssertionError("Companion audio during idle interval");
    }

    public static void checkBook(String name) {
        if (LatteCompanion.bounds(Minecraft.getMinecraft().currentScreen) != null)
            throw new AssertionError("Mounted portrait overlaps the full handbook: " + name);
        if (name.equals("book-muted") && (LatteClient.view().voice != 2 || muted != 0))
            throw new AssertionError("Muted reply produced a Latte audio event");
    }

    private static void hidden(boolean value) {
        if (NEIClientConfig.getBooleanSetting(HIDE) != value) NEIClientConfig.toggleBooleanSetting(HIDE);
        if (NEIClientConfig.getBooleanSetting(HIDE) != value) throw new AssertionError("NEI visibility stuck");
    }

    public static void restore() {
        LatteCursorProbe.restoreShaders();
        if (watching) {
            MinecraftForge.EVENT_BUS.unregister(OBSERVER);
            watching = false;
        }
        clearLine();
        if (original != null) {
            hidden(original);
            original = null;
        }
    }

    private static void clearLine() {
        if (visibility == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.chatVisibility = visibility;
        visibility = null;
        mc.ingameGUI.getChatGUI()
            .deleteChatLine(SAMPLE);
    }

    /** A local-only display line checks the live GuiNewChat row list; nothing is sent as player chat. */
    public static void checkLine() {
        Minecraft mc = Minecraft.getMinecraft();
        var chat = mc.ingameGUI.getChatGUI();
        var resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int height = resolution.getScaledHeight();
        int edge = LatteChatClearance.leftLimit(height, height / 2 - 38, height);
        var hud = LatteCompanion.hud(resolution.getScaledWidth(), height);
        int text = 2 + (int) Math.ceil((mc.fontRenderer.getStringWidth(SAMPLE_LINE) + 1) * chat.func_146244_h());
        if (edge < Math.min(text, chat.func_146228_f()) || hud != null && hud.x() < edge)
            throw new AssertionError("The portrait could cover a fresh chat line: " + edge + " / " + hud);
        if (edge + 44 <= resolution.getScaledWidth() / 2 - 96 && hud == null)
            throw new AssertionError("A short transparent chat message unnecessarily hid Latte");
        System.out.println(
            "[GTIT-LATTE-CHAT] text=" + text + " reserved=" + edge + " panel=" + chat.func_146228_f() + " hud=" + hud);
    }

    private static void cursor(Item item, int count) {
        ItemStack stack = Minecraft.getMinecraft().thePlayer.inventory.getItemStack();
        if (item == null ? stack != null : stack == null || stack.getItem() != item || stack.stackSize != count)
            throw new AssertionError("Client cursor expected " + item + " x" + count + ", found " + stack);
    }

    public static boolean verify(String frame, int code) {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen gui = mc.currentScreen;
        binding = code;
        if (!LatteClient.matchesShortcut(binding) || LatteCompanion.shortcut(gui, 0))
            throw new AssertionError("Missing remappable book shortcut or an unbound key was accepted");
        if (frame.equals("inv-chat")) {
            if (!(gui instanceof GuiChat)) return false;
            if (LatteCompanion.bounds(gui) != null) throw new AssertionError("Portrait intercepted chat");
            return true;
        }
        if (!(gui instanceof GuiContainer)) return false;
        if (frame.startsWith("inv-machine")) {
            if (!(gui instanceof ModularGui machine) || !(mc.thePlayer.openContainer instanceof ModularUIContainer menu)
                || menu.getContext() != machine.getContext()
                || menu.windowId <= 0
                || menu.getContext()
                    .isClientOnly()
                || !menu.getContext()
                    .isClient())
                throw new AssertionError("No synchronized machine GUI: " + frame);
            var context = menu.getContext();
            boolean child = frame.equals("inv-machine-nested");
            if (child != context.isWindowOpen(1) || !context.getMainWindow()
                .isInitialized() || child == (context.getCurrentWindow() == context.getMainWindow())) return false;
            if (child == LatteHandOffer.supports(mc.thePlayer))
                throw new AssertionError("Unexpected client-side offer eligibility on " + frame);
            if (child) {
                if (LatteCompanion.bounds(gui) != null || LatteCompanion.shortcut(gui, code))
                    throw new AssertionError("Portrait or shortcut active inside a machine editor");
                cursor(null, 0);
                return true;
            }
        } else if (frame.equals("inv-mui2-occupied") || frame.equals("inv-mui2-root")) {
            var screen = ModularScreen.getCurrent();
            if (screen == null || screen.isOverlay()
                || !(mc.thePlayer.openContainer instanceof ModularContainer menu)
                || screen.getContainer() != menu
                || ((GuiContainer) gui).inventorySlots != menu
                || !menu.isClient()
                || menu.isClientOnly()
                || !LatteHandOffer.supports(mc.thePlayer)
                || !menu.canInteractWith(mc.thePlayer)
                || menu.inventorySlots.size() != 37
                || !ModularScreen.isActive("gtit", LatteModernWindow.ID))
                throw new AssertionError("No synchronized MUI 2 root inventory");
            var root = screen.getMainPanel();
            boolean occupied = frame.equals("inv-mui2-occupied");
            if (root.isOpening() || root.isClosing() || LatteModernWindow.occupied(menu) != occupied) return false;
            if (screen.getPanelManager()
                .getOpenPanels()
                .size() != 1 || root.getArea().width != 176
                || root.getArea().height != 116) throw new AssertionError("Expected one compact MUI 2 root");
            cursor(null, 0);
            if (!occupied && "stow".equals(LatteCompanion.prompt(false, true)))
                throw new AssertionError("Stale refusal after the temporary input was returned");
            if (occupied && (LatteCompanion.shortcut(gui, code) || mc.currentScreen != gui
                || mc.thePlayer.openContainer != menu
                || !LatteModernWindow.occupied(menu))) throw new AssertionError("Shortcut interrupted a machine input");
        } else if (frame.startsWith("inv-chest") ? !(gui instanceof GuiChest) : !(gui instanceof GuiInventory))
            throw new AssertionError("Incorrect native screen on " + frame + ": " + gui.getClass());
        var bounds = LatteCompanion.bounds(gui);
        boolean nei = "inv-nei".equals(frame);
        if (nei == NEIClientConfig.isHidden()) throw new AssertionError("NEI in wrong state on " + frame);
        if (nei) {
            var previous = LayoutManager.getInputFocused();
            if (LayoutManager.searchField == null) throw new AssertionError("Missing NEI search field");
            try {
                LayoutManager.setInputFocused(LayoutManager.searchField);
                if (LatteCompanion.shortcut(gui, binding)) throw new AssertionError("Interrupted focused NEI input");
                if (LatteCompanion.bounds(gui) != null) throw new AssertionError("Companion covers focused NEI");
            } finally {
                LayoutManager.setInputFocused(previous);
            }
        }
        if (bounds == null) {
            if (nei) {
                System.out.println("[GTIT-LATTE-NEI] Portrait hidden to avoid other controls");
                return true;
            }
            throw new AssertionError("Missing mounted portrait in " + frame);
        }
        GuiContainerAccessor base = (GuiContainerAccessor) gui;
        int x = bounds.centerX(), y = bounds.centerY();
        if (bounds.x() < 0 || bounds.y() < 38
            || bounds.x() + bounds.width() > gui.width
            || bounds.y() + bounds.height() > gui.height
            || !bounds.hit(x, y)
            || bounds.covers(base.getGuiLeft(), base.getGuiTop(), base.getXSize(), base.getYSize()))
            throw new AssertionError("Portrait overlaps a native container on " + frame);
        for (Object entry : mc.thePlayer.openContainer.inventorySlots) {
            Slot slot = (Slot) entry;
            if (bounds.covers(
                base.getGuiLeft() + slot.xDisplayPosition - 1,
                base.getGuiTop() + slot.yDisplayPosition - 1,
                18,
                18)) throw new AssertionError("Portrait covers external slot " + slot.slotNumber + " on " + frame);
        }
        if (nei) {
            var target = LayoutManager.instance()
                .getWidgetUnderMouse(x, y);
            System.out.println(
                "[GTIT-LATTE-NEI] Portrait over " + (target == null ? "free area"
                    : target.getClass()
                        .getName()));
            if (target != null && !(target instanceof BookmarkPanel panel && panel.getSlotMouseOver(x, y) == null
                && !panel.inEditingState())) throw new AssertionError("Portrait intercepted an NEI widget");
        }
        if (base.getDragSplitting()) throw new AssertionError("A drag remained active after mouse-up: " + frame);
        if (frame.equals("inv-idle")) {
            boolean touch = mc.gameSettings.touchscreen;
            try {
                mc.gameSettings.touchscreen = true;
                if (LatteCompanion.bounds(gui) != null)
                    throw new AssertionError("Touchscreen inventory still has a portrait target");
            } finally {
                mc.gameSettings.touchscreen = touch;
            }
            if (!bounds.equals(LatteCompanion.bounds(gui)))
                throw new AssertionError("Missing portrait after touch mode");
        }
        switch (frame) {
            case "inv-stick", "inv-machine-stick" -> cursor(Items.stick, 2);
            case "inv-feather", "inv-tease" -> cursor(Items.feather, 2);
            case "inv-mixed", "inv-apple" -> cursor(Items.apple, 5);
            case "inv-right-slot", "inv-fed" -> cursor(Items.apple, 4);
            case "inv-drag-fed", "inv-edge", "inv-edge-safe", "inv-machine-fed" -> cursor(Items.apple, 3);
            case "inv-edge-fed" -> cursor(Items.apple, 2);
            case "inv-split-fed" -> cursor(Items.apple, 1);
            default -> cursor(null, 0);
        }
        if (mc.thePlayer.inventory.getItemStack() != null && LatteCompanion.shortcut(gui, binding))
            throw new AssertionError("Shortcut interrupted a carried stack in " + frame);
        return true;
    }

    /** Use a real window click, followed by the event handler at the center of the painted gear portrait. */
    public static void share(IWidget portrait, ItemSlot source) {
        Minecraft mc = Minecraft.getMinecraft();
        var gui = mc.currentScreen;
        var window = mc.thePlayer.openContainer;
        if (!LatteHandbook.showingGear() || LatteCompanion.awaitingCursor(mc.thePlayer, window.windowId))
            throw new AssertionError("The equipment screen was not ready");
        var transform = LocatedWidget.of(portrait)
            .getTransformationMatrix();
        int x = transform.transformX(portrait.getArea().width / 2f, portrait.getArea().height / 2f);
        int y = transform.transformY(portrait.getArea().width / 2f, portrait.getArea().height / 2f);
        if (source == null) {
            if (mc.thePlayer.inventory.getItemStack() == null || !LatteCompanion.mouse(gui, x, y, 0, true)
                || !LatteCompanion.mouse(gui, x, y, 0, false))
                throw new AssertionError("Carried offer missed the equipment portrait");
        } else {
            cursor(null, 0);
            var at = LocatedWidget.of(source)
                .getTransformationMatrix();
            int sx = at.transformX(source.getArea().width / 2f, source.getArea().height / 2f);
            int sy = at.transformY(source.getArea().width / 2f, source.getArea().height / 2f);
            if (LatteCompanion.mouse(gui, sx, sy, 0, true))
                throw new AssertionError("Equipment portrait intercepted the player's source slot");
            Slot slot = source.getSlot();
            if (window.getSlot(slot.slotNumber) != slot || !slot.getHasStack())
                throw new AssertionError("Detached or empty source slot");
            ItemStack expected = slot.getStack()
                .copy();
            mc.playerController.windowClick(window.windowId, slot.slotNumber, 0, 0, mc.thePlayer);
            if (slot.getHasStack() || !ItemStack.areItemStacksEqual(expected, mc.thePlayer.inventory.getItemStack()))
                throw new AssertionError("Equipment mouse-down did not pick up the stack");
            if (LatteCompanion.mouse(gui, x, y, 0, false))
                throw new AssertionError("An ordinary native slot release was swallowed on the equipment page");
        }
        if (!LatteCompanion.awaitingCursor(mc.thePlayer, window.windowId))
            throw new AssertionError("No offer request from the equipment page");
    }

    // Real mouse input reaches BogoSort's low-priority listener before vanilla slot prediction.
    // This headless driver starts after event decoding. Run its public entry point, never set its flags.
    private static void preparePickup(GuiContainer gui, Slot source) {
        var player = Minecraft.getMinecraft().thePlayer;
        boolean before = source.canTakeStack(player);
        if (cpw.mods.fml.common.Loader.isModLoaded("bogosorter")) {
            try {
                var listener = Class.forName("com.cleanroommc.bogosorter.ClientEventHandler")
                    .getMethod("handleInput", GuiContainer.class, boolean.class);
                if (Boolean.TRUE.equals(listener.invoke(null, gui, true)))
                    throw new AssertionError("Another inventory shortcut consumed the click");
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError("Unable to run the native inventory input listener", ex);
            }
        }
        System.out
            .println("[GTIT-LATTE-CRAFT] canTakeStack before=" + before + " after=" + source.canTakeStack(player));
        if (!source.canTakeStack(player)) throw new AssertionError("Player cannot pick up the probe stack");
    }

    public static boolean act(String key) {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen gui = mc.currentScreen;
        if (key.equals("line")) {
            if (gui != null) return false;
            visibility = mc.gameSettings.chatVisibility;
            mc.gameSettings.chatVisibility = EntityPlayer.EnumChatVisibility.FULL;
            mc.ingameGUI.getChatGUI()
                .printChatMessageWithOptionalDeletion(new ChatComponentText(SAMPLE_LINE), SAMPLE);
            return true;
        }
        if (key.equals("chat")) {
            if (gui != null) return false;
            clearLine();
            mc.displayGuiScreen(new GuiChat());
            return true;
        }
        if (key.equals("open") || key.equals("kitten")) {
            boolean kitten = key.equals("kitten");
            if (kitten ? gui != null : !(gui instanceof GuiChat)) return false;
            cursor(null, 0);
            if (original == null) original = NEIClientConfig.getBooleanSetting(HIDE);
            hidden(kitten);
            mc.thePlayer.sendQueue
                .addToSendQueue(new C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
            return true;
        }
        if (key.equals("feather")) {
            if (gui != null || mc.thePlayer.getHeldItem() == null
                || mc.thePlayer.getHeldItem()
                    .getItem() != Items.feather)
                return false;
            var state = LatteClient.view();
            var cat = mc.theWorld.getEntityByID(state.actor);
            if (state.mounted || cat == null || !state.canManage) return false;
            if (!mc.playerController.interactWithEntitySendPacket(mc.thePlayer, cat))
                throw new AssertionError("Right-clicking the world entity was refused");
            return true;
        }
        if (key.equals("finish")) {
            if (gui != null) return false;
            cursor(null, 0);
            restore();
            System.out.println("[GTIT-LATTE-SOUND] control=" + audible + " muted=" + muted);
            if (muted != 0) throw new AssertionError("Muted companion played " + muted + " sounds");
            return true;
        }
        if (!(gui instanceof GuiContainer)) return false;
        if (key.equals("hide")) {
            hidden(true);
            return true;
        }
        if (key.equals("leave")) {
            cursor(null, 0);
            mc.thePlayer.closeScreen();
            return true;
        }
        if (key.equals("book")) {
            cursor(null, 0);
            if (!(gui instanceof GuiChest) || !LatteCompanion.shortcut(gui, binding))
                throw new AssertionError("Refused the configured shortcut in an empty-handed chest");
            // Still within the same input callback: no inbound open-window packet can have run.
            if (mc.currentScreen != null || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer
                || mc.thePlayer.openContainer.windowId != 0)
                throw new AssertionError("Shortcut did not close the chest before requesting the handbook");
            cursor(null, 0);
            System.out.println("[GTIT-LATTE-CURSOR] Shortcut left no screen and restored window 0");
            return true;
        }
        if (key.startsWith("craft:")) {
            if (!(gui instanceof GuiInventory)) throw new AssertionError("Expected vanilla crafting slots");
            var window = mc.thePlayer.openContainer;
            if (!(window instanceof ContainerPlayer player) || player != mc.thePlayer.inventoryContainer)
                throw new AssertionError(
                    "Unexpected owner window " + window.getClass()
                        .getName());
            // Use the actual 2x2 IInventory rather than assuming that slot #1 is a crafting slot.
            Slot cell = window.getSlotFromInventory(player.craftMatrix, 0);
            Slot source = window.getSlotFromInventory(mc.thePlayer.inventory, Integer.parseInt(key.substring(6)));
            if (window.windowId != 0 || cell == null
                || cell.getHasStack()
                || source == null
                || !source.getHasStack()
                || source.getStack()
                    .getItem() != Items.stick
                || source.getStack().stackSize != 2
                || !LatteHandbook.ready(mc.thePlayer))
                throw new AssertionError("Expected two sticks and a free crafting cell");
            preparePickup((GuiContainer) gui, source);
            ItemStack originalStack = source.getStack()
                .copy();
            String context = " window=" + window.getClass()
                .getName()
                + " source="
                + source.slotNumber
                + " matrix="
                + cell.slotNumber
                + " controller="
                + mc.playerController.getClass()
                    .getName();
            System.out
                .println("[GTIT-LATTE-CRAFT]" + context + " pending=" + LatteCompanion.awaitingCursor(mc.thePlayer, 0));
            for (Slot from : new Slot[] { source, cell }) {
                Slot to = from == source ? cell : source;
                ItemStack picked = mc.playerController.windowClick(0, from.slotNumber, 0, 0, mc.thePlayer);
                if (from.getHasStack()
                    || !ItemStack.areItemStacksEqual(originalStack, mc.thePlayer.inventory.getItemStack()))
                    throw new AssertionError(
                        "Native pickup failed at " + from.slotNumber
                            + context
                            + " returned="
                            + picked
                            + " source="
                            + from.getStack()
                            + " cursor="
                            + mc.thePlayer.inventory.getItemStack());
                mc.playerController.windowClick(0, to.slotNumber, 0, 0, mc.thePlayer);
                cursor(null, 0);
                if (!ItemStack.areItemStacksEqual(to.getStack(), originalStack)) throw new AssertionError(
                    "Native placement failed at " + to.slotNumber + context + " found=" + to.getStack());
                if (to != cell) continue;
                if (!ItemStack.areItemStacksEqual(player.craftMatrix.getStackInSlot(0), originalStack))
                    throw new AssertionError("Visible slot did not update the live 2x2 grid" + context);
                if (LatteHandbook.ready(mc.thePlayer))
                    throw new AssertionError("Handbook accepted a nonempty 2x2 grid" + context);
                if (!act("refuse-book")) throw new AssertionError("No portrait beside the occupied crafting grid");
                if (LatteCompanion.shortcut(gui, binding) || mc.currentScreen != gui
                    || player != mc.thePlayer.openContainer)
                    throw new AssertionError("Shortcut interrupted a nonempty 2x2 grid" + context);
            }
            if (cell.getHasStack() || !LatteHandbook.ready(mc.thePlayer)
                || !ItemStack.areItemStacksEqual(source.getStack(), originalStack))
                throw new AssertionError("Crafting grid did not release the original stack");
            System.out.println("[GTIT-LATTE-CRAFT] Occupied matrix rejected, both sticks returned");
            return true;
        }
        var portrait = LatteCompanion.bounds(gui);
        if (portrait == null) throw new AssertionError("Missing portrait for " + key);
        int x = portrait.centerX(), y = portrait.centerY();
        if (key.equals("portrait-book") || key.equals("refuse-book") || key.equals("pet")) {
            cursor(null, 0);
            var window = mc.thePlayer.openContainer;
            boolean open = key.equals("portrait-book");
            boolean pet = key.equals("pet");
            if (open) {
                // A move off the rendered head or releasing sneak halfway through must cancel the tap.
                if (!LatteCompanion.mouse(gui, x, y, 1, true, false)
                    || !LatteCompanion.mouse(gui, portrait.x() - 1, y, 1, false, false)
                    || !LatteCompanion.mouse(gui, x, y, 1, true, true)
                    || !LatteCompanion.mouse(gui, x, y, 1, false, false)
                    || mc.currentScreen != gui
                    || mc.thePlayer.openContainer != window)
                    throw new AssertionError("Cancelled portrait gesture changed the window");
            }
            if (!LatteCompanion.mouse(gui, x, y, 1, true, pet) || mc.currentScreen != gui
                || mc.thePlayer.openContainer != window
                || !LatteCompanion.mouse(gui, x, y, 1, false, pet))
                throw new AssertionError("Portrait right click did not wait for release on " + key);
            if (open ? mc.currentScreen != null || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer
                : mc.currentScreen != gui || mc.thePlayer.openContainer != window)
                throw new AssertionError("Unexpected right-click destination on " + key);
            if (key.equals("refuse-book") && !"stow".equals(LatteCompanion.prompt(false, true)))
                throw new AssertionError("Missing explanation while a temporary input blocks opening the book");
            cursor(null, 0);
            System.out.println("[GTIT-LATTE-TAP] " + key + " window=" + window.windowId + " opened=" + open);
            return true;
        }
        boolean mixed = key.startsWith("mixed:");
        if (mixed || key.startsWith("distribute:")) {
            cursor(Items.apple, mixed ? 5 : 4);
            int button = mixed ? 1 : 0;
            int tx = x, ty = y;
            String[] indices = key.split(":");
            var container = (GuiContainerAccessor) gui;
            var mouse = (GuiScreenAccessor) gui;
            for (int i = 1; i < indices.length; i++) {
                Slot slot = mc.thePlayer.openContainer
                    .getSlotFromInventory(mc.thePlayer.inventory, Integer.parseInt(indices[i]));
                if (slot == null || slot.getHasStack()) throw new AssertionError("Occupied distribution slot");
                int sx = container.getGuiLeft() + slot.xDisplayPosition + 8;
                int sy = container.getGuiTop() + slot.yDisplayPosition + 8;
                if (i == 1) {
                    if (LatteCompanion.mouse(gui, sx, sy, button, true)) throw new AssertionError("Blocked drag start");
                    try {
                        mouse.invokeMouseClicked(sx, sy, button);
                    } catch (IOException ex) {
                        throw new AssertionError("Could not initiate split", ex);
                    }
                }
                if (mixed) {
                    // The first button belongs to vanilla. A second click must neither feed nor cancel it.
                    if (!container.getDragSplitting() || !act("left") || !container.getDragSplitting())
                        throw new AssertionError("Left portrait click disrupted a live right-button split");
                    cursor(Items.apple, 5);
                    tx = sx;
                    ty = sy;
                }
                mouse.invokeMouseClickMove(sx, sy, button, i * 90);
            }
            if (!container.getDragSplitting() || container.getDragSplittingSlots()
                .size() != (mixed ? 1 : 2)) throw new AssertionError("Unexpected target count for " + key);
            LatteCursorMargins.split(mixed);
            if (LatteCompanion.mouse(gui, tx, ty, button, false))
                throw new AssertionError("Companion intercepted a vanilla split");
            mouse.invokeMouseReleased(tx, ty, button);
            if (mixed) cursor(Items.apple, 4);
            else cursor(null, 0);
            return true;
        }
        if (key.startsWith("edge-") || key.startsWith("split:") || key.equals("last")) {
            int button = key.equals("edge-right") ? 1 : 0;
            boolean split = key.startsWith("split:");
            boolean chest = key.equals("last");
            var container = (GuiContainerAccessor) gui;
            var mouse = (GuiScreenAccessor) gui;
            int sx = container.getGuiLeft() + 1, sy = container.getGuiTop() + container.getYSize() / 2;
            if (chest) {
                if (!(gui instanceof GuiChest)) throw new AssertionError("Missing chest for mixed input");
                sx = container.getGuiLeft() + container.getXSize() / 2;
                sy = container.getGuiTop() + 5;
            }
            if (split) {
                Slot blank = mc.thePlayer.openContainer
                    .getSlotFromInventory(mc.thePlayer.inventory, Integer.parseInt(key.substring(6)));
                if (blank == null || blank.getHasStack()) throw new AssertionError("Occupied split slot");
                sx = container.getGuiLeft() + blank.xDisplayPosition + 8;
                sy = container.getGuiTop() + blank.yDisplayPosition + 8;
            } else {
                for (Object raw : mc.thePlayer.openContainer.inventorySlots) {
                    Slot slot = (Slot) raw;
                    int dx = sx - container.getGuiLeft() - slot.xDisplayPosition;
                    int dy = sy - container.getGuiTop() - slot.yDisplayPosition;
                    if (dx >= -1 && dx <= 16 && dy >= -1 && dy <= 16)
                        throw new AssertionError("Inventory edge hit a slot");
                }
            }
            cursor(Items.apple, chest ? 1 : split ? 2 : 3);
            if (LatteCompanion.mouse(gui, sx, sy, button, true))
                throw new AssertionError("Intercepted inventory press");
            try {
                mouse.invokeMouseClicked(sx, sy, button);
            } catch (IOException ex) {
                throw new AssertionError("Native held-stack press failed", ex);
            }
            mouse.invokeMouseClickMove(x, y, button, 170);
            if (split != container.getDragSplitting() || !container.getDragSplittingSlots()
                .isEmpty()) throw new AssertionError("Incorrect drag precondition " + key);
            if (chest) {
                if (!act("right") || LatteCompanion.awaitingCursor(mc.thePlayer, mc.thePlayer.openContainer.windowId))
                    throw new AssertionError("Right click fed the last apple before the left release");
                cursor(Items.apple, 1);
            }
            if (!LatteCompanion.mouse(gui, x, y, button, false))
                throw new AssertionError("Release would have reached the -999 outside-drop handler: " + key);
            if (chest) {
                if (!LatteCompanion.awaitingCursor(mc.thePlayer, mc.thePlayer.openContainer.windowId))
                    throw new AssertionError("Releasing the original left press did not feed the apple");
                System.out.println("[GTIT-LATTE-CURSOR] Chest title left drag survived a right click");
            }
            if (container.getDragSplitting() || !container.getDragSplittingSlots()
                .isEmpty()) throw new AssertionError("Stale split state after " + key);
            System.out
                .println("[GTIT-LATTE-CURSOR] " + key + " after mouse-up " + mc.thePlayer.inventory.getItemStack());
            return true;
        }
        if (key.startsWith("race:") || key.startsWith("ack:")) {
            String[] args = key.split(":");
            var window = mc.thePlayer.openContainer;
            Slot other = window.getSlotFromInventory(mc.thePlayer.inventory, Integer.parseInt(args[args.length - 1]));
            boolean before = key.startsWith("race:");
            cursor(Items.apple, before ? 5 : 4);
            if (window.windowId != 0 || other == null
                || !other.getHasStack()
                || other.getStack()
                    .getItem() != Items.carrot
                || other.getStack().stackSize != 2) throw new AssertionError("Missing occupied inventory slot");
            ItemStack apples = mc.thePlayer.inventory.getItemStack()
                .copy();
            ItemStack carrots = other.getStack()
                .copy();
            if (!before) {
                // Positive control: this exact same native call must swap the two real stacks after the receipt.
                if (LatteCompanion.awaitingCursor(mc.thePlayer, window.windowId))
                    throw new AssertionError("Cursor was not released after acknowledgement");
                mc.playerController.windowClick(window.windowId, other.slotNumber, 1, 0, mc.thePlayer);
                cursor(Items.carrot, 2);
                if (!ItemStack.areItemStacksEqual(other.getStack(), apples))
                    throw new AssertionError("Controller remained blocked after receipt");
                mc.playerController.windowClick(window.windowId, other.slotNumber, 1, 0, mc.thePlayer);
                if (!ItemStack.areItemStacksEqual(other.getStack(), carrots)
                    || !ItemStack.areItemStacksEqual(mc.thePlayer.inventory.getItemStack(), apples))
                    throw new AssertionError("Failed to put the two stacks back after the receipt");
                System.out.println("[GTIT-LATTE-CURSOR] Post-receipt swap restored both stacks");
                return true;
            }
            int index = Integer.parseInt(args[1]);
            var container = (GuiContainerAccessor) gui;
            Slot blank = mc.thePlayer.openContainer.getSlotFromInventory(mc.thePlayer.inventory, index);
            if (blank == null || blank.getHasStack()) throw new AssertionError("Expected a different empty slot");
            int sx = container.getGuiLeft() + blank.xDisplayPosition + 8;
            int sy = container.getGuiTop() + blank.yDisplayPosition + 8;
            cursor(Items.apple, 5);
            // No intervening render or client tick. The normal reply cannot have reached the UI yet.
            if (!act("left") || !LatteCompanion.mouse(gui, sx, sy, 0, true)
                || !LatteCompanion.mouse(gui, sx, sy, 0, false))
                throw new AssertionError("A pending offer allowed inventory prediction");
            if (!LatteCompanion.awaitingCursor(mc.thePlayer, window.windowId)
                || LatteCompanion.awaitingCursor(mc.thePlayer, window.windowId + 1))
                throw new AssertionError("Incorrect pending-offer window");
            mc.playerController.windowClick(window.windowId, other.slotNumber, 1, 0, mc.thePlayer);
            if (!ItemStack.areItemStacksEqual(mc.thePlayer.inventory.getItemStack(), apples)
                || !ItemStack.areItemStacksEqual(other.getStack(), carrots)
                || blank.getHasStack()) throw new AssertionError("Stale inventory prediction");
            System.out.println("[GTIT-LATTE-CURSOR] Raw windowClick blocked before receipt");
            System.out.println("[GTIT-LATTE-CURSOR] Blocked speculative placement in slot " + index);
            return true;
        }
        if (key.equals("caption")) {
            cursor(Items.apple, 4);
            if (!LatteCompanion.mouse(gui, x, portrait.y() - 14, 0, true)
                || !LatteCompanion.mouse(gui, x, portrait.y() - 14, 0, false))
                throw new AssertionError("Held food would drop through the speech bubble");
            return true;
        }
        if (key.equals("left") || key.equals("right")) {
            int button = key.equals("right") ? 1 : 0;
            // Never fall through to the native outside-slot drop path on a failed portrait hit.
            if (!LatteCompanion.mouse(gui, x, y, button, true) || !LatteCompanion.mouse(gui, x, y, button, false))
                throw new AssertionError("Portrait press/release not both handled: " + key);
            return true;
        }
        boolean drag = key.startsWith("drag:");
        if (!drag && !key.startsWith("slot:")) throw new IllegalArgumentException(key);
        int index = Integer.parseInt(key.substring(5));
        Slot slot = mc.thePlayer.openContainer.getSlotFromInventory(mc.thePlayer.inventory, index);
        if (slot == null && gui instanceof ModularGui && mc.thePlayer.openContainer.inventorySlots.size() == 36) {
            // This fixture binds only the player's 36 storage slots. MUI 1 uses wrappers around the vanilla slots.
            for (Object entry : mc.thePlayer.openContainer.inventorySlots)
                if (entry instanceof Slot candidate && candidate.getSlotIndex() == index) {
                    if (slot != null) throw new AssertionError("Ambiguous machine inventory slot " + index);
                    slot = candidate;
                }
        }
        if (slot == null || index < 0 || index >= 36) throw new AssertionError("Bad player slot " + index);
        GuiContainerAccessor container = (GuiContainerAccessor) gui;
        GuiScreenAccessor mouse = (GuiScreenAccessor) gui;
        int sx = container.getGuiLeft() + slot.xDisplayPosition + 8;
        int sy = container.getGuiTop() + slot.yDisplayPosition + 8;
        if (drag) cursor(null, 0);
        if (gui instanceof ModularGui old) return machineSlot(old, mouse, slot, drag, sx, sy, x, y);
        if (LatteCompanion.mouse(gui, sx, sy, 0, true)) throw new AssertionError("Companion intercepted slot " + index);
        try {
            mouse.invokeMouseClicked(sx, sy, 0);
        } catch (IOException ex) {
            throw new AssertionError("Vanilla mouse down failed", ex);
        }
        if (drag) {
            cursor(Items.apple, 4);
            mouse.invokeMouseClickMove(x, y, 0, 160);
        }
        int tx = drag ? x : sx, ty = drag ? y : sy;
        if (LatteCompanion.mouse(gui, tx, ty, 0, false))
            throw new AssertionError("Companion swallowed the native end of a slot press");
        mouse.invokeMouseReleased(tx, ty, 0);
        return true;
    }

    /** MUI 1 uses its last drawn logical cursor instead of the x/y arguments when it finds a hovered slot. */
    private static boolean machineSlot(ModularGui gui, GuiScreenAccessor mouse, Slot source, boolean drag, int sx,
        int sy, int x, int y) {
        Pos2d previous = gui.getMousePos();
        try {
            machinePointer(gui, new Pos2d(sx, sy));
            if (gui.getSlotAtPosition(sx, sy) != source)
                throw new AssertionError("MUI 1 did not resolve slot " + source.slotNumber + " at " + sx + "," + sy);
            if (LatteCompanion.mouse(gui, sx, sy, 0, true))
                throw new AssertionError("Portrait intercepted an old machine slot");
            mouse.invokeMouseClicked(sx, sy, 0);
            if (drag) {
                cursor(Items.apple, 4);
                machinePointer(gui, new Pos2d(x, y));
                if (gui.getSlotAtPosition(x, y) != null)
                    throw new AssertionError("A machine slot covered the portrait");
                mouse.invokeMouseClickMove(x, y, 0, 160);
            }
            int tx = drag ? x : sx, ty = drag ? y : sy;
            boolean consumed = LatteCompanion.mouse(gui, tx, ty, 0, false);
            if (consumed) throw new AssertionError("Lost the native MUI 1 release after a slot press");
            mouse.invokeMouseReleased(tx, ty, 0);
            if (drag) cursor(Items.apple, 4);
            System.out.println(
                "[GTIT-LATTE-LEGACY] window=" + gui.inventorySlots.windowId
                    + " slot="
                    + source.slotNumber
                    + " drag="
                    + drag);
            return true;
        } catch (IOException failure) {
            throw new AssertionError("MUI 1 mouse-down failed", failure);
        } finally {
            machinePointer(gui, previous);
        }
    }

    private static void machinePointer(ModularGui gui, Pos2d logical) {
        cpw.mods.fml.relauncher.ReflectionHelper.setPrivateValue(ModularGui.class, gui, logical, "mousePos");
        gui.getCursor()
            .updateHovered();
    }

    /** Replay an obsolete inventory-window receipt after the server has opened a new chest window. */
    public static void stale(int serial) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!(mc.currentScreen instanceof GuiChest) || mc.thePlayer.openContainer.windowId == 0)
            throw new AssertionError("Expected the new chest before replay");
        cursor(Items.apple, 1);
        LatteChannel.Receipt old = new LatteChannel.Receipt();
        old.serial = serial;
        old.window = 0;
        old.result = LatteHandOffer.Result.OK;
        old.replace = true;
        old.held = new ItemStack(Items.apple, 3);
        var packet = io.netty.buffer.Unpooled.buffer();
        try {
            old.toBytes(packet);
            LatteChannel.Receipt decoded = new LatteChannel.Receipt();
            decoded.fromBytes(packet);
            if (decoded.result != old.result || !decoded.replace
                || decoded.serial != serial
                || !ItemStack.areItemStacksEqual(decoded.held, old.held)) throw new AssertionError("Bad stale receipt");
            new LatteChannel.HandleReceipt().onMessage(decoded, null);
        } finally {
            packet.release();
        }
    }
}

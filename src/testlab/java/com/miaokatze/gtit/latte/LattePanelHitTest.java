// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.BAG;
import static com.miaokatze.gtit.latte.LattePack.CARGO;
import static com.miaokatze.gtit.latte.LattePack.SIZE;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.GuiViewportStack;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.cleanroommc.modularui.utils.HoveredWidgetList;
import com.cleanroommc.modularui.utils.ObjectList;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.PlayerSlotGroup;
import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.latte.LatteSupply.Kind;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Exercise MUI2's hit traversal without moving the desktop cursor or mutating the screen's hover list. */
@SideOnly(Side.CLIENT)
final class LattePanelHitTest {

    // Measure the first press while its button is still visible. Closing a book releases its samples.
    private static final Map<ModularPanel, Rectangle> PIN = new WeakHashMap<>();
    private static final Map<ModularPanel, Carry> CARRY = new WeakHashMap<>();
    private final ModularPanel panel;
    private final String action;
    private final ItemSlot[] player = new ItemSlot[36];
    private final ItemSlot[] pack = new ItemSlot[SIZE];
    private final GuiViewportStack stack = new GuiViewportStack();
    private final ObjectList<LocatedWidget> hits = ObjectList.create();
    private final List<Rectangle> interiors = new ArrayList<>();

    private LattePanelHitTest(ModularPanel panel, String action) {
        this.panel = panel;
        this.action = action;
        stack.pushViewport(
            null,
            panel.getScreen()
                .getScreenArea());
        stack.pushViewport(panel, panel.getArea());
        panel.transform(stack);
        panel.transformChildren(stack);
    }

    static void verifyFrame(ModularPanel panel, String capture) {
        boolean night = capture.endsWith("-night");
        String frame = capture.equals("book-carry-before") ? "book-carry"
            : night ? capture.substring(0, capture.length() - "-night".length()) : capture;
        if (capture.startsWith("book-greet-")) frame = "book-greet";
        if (capture.startsWith("book-talk-")) frame = "book-talk";
        if (capture.startsWith("book-brew-")) frame = "book-brew";
        if (capture.startsWith("book-share-")) frame = "book-share";
        if (capture.equals("book-from-legacy") || capture.equals("book-from-modern")) frame = "book-shortcut";
        if (frame.startsWith("book-cursor-")) {
            var picker = (PagedWidget<?>) WidgetTree.findFirstWithName(panel, "latte-cursor-pages");
            frame = com.miaokatze.gtit.client.latte.LatteCursorProbe
                .check(frame.substring("book-cursor-".length()), picker.getCurrentPageIndex());
            if ("book-cursor-looks".equals(frame)) {
                var ribbon = WidgetTree.findFirstWithName(panel, "latte-cursor-ribbon");
                if (ribbon.areAncestorsEnabled() != capture.startsWith("book-cursor-block"))
                    throw new AssertionError("Incorrect ribbon control visibility on " + capture);
            }
        }
        long time = Minecraft.getMinecraft().theWorld.getWorldTime() % 24000L;
        String expected = night ? "miaoui:v8_nekonight" : "miaoui:v8_neko";
        String actual = ((LatteCanvas) panel).skin.skin()
            .themeId();
        if (night != (time >= 12000) || !expected.equals(actual))
            throw new AssertionError(capture + " at " + time + ": expected " + expected + ", got " + actual);
        int page = switch (frame) {
            case "book-greet", "book-talk", "book-rotate", "book-muted", "book-shortcut" -> 0;
            case "book", "book-pat", "book-meal", "book-snacks", "book-coffee", "book-brew", "book-bite", "book-feed", "book-memory", "book-recent" -> 0;
            case "book-growth", "book-soldier", "book-companion", "book-paths", "book-tree" -> 1;
            case "book-looks", "book-locked", "book-confirm", "book-preview" -> 2;
            case "book-route", "book-duet", "book-withdrawn" -> 3;
            case "book-settings" -> 4;
            case "book-share" -> 5;
            case "book-empty", "book-supplies", "book-pack", "book-gear", "book-carry", "book-frame", "book-ready" -> 5;
            case "book-album", "book-first", "book-walk" -> 6;
            case "book-cursor-display", "book-cursor-looks", "book-cursor-keys", "book-cursor-actions" -> 7;
            default -> throw new AssertionError("Unknown handbook frame " + frame);
        };
        // The tray and the album share the same rectangle. A hidden meal must never intercept album clicks.
        int shelf = switch (frame) {
            case "book-meal" -> 0;
            case "book-snacks" -> 1;
            case "book-coffee" -> 2;
            default -> -1;
        };
        if (page == 0) {
            String[] targets = { "dish-0", "meal-7", "coffee-3", "album" };
            for (int i = 0; i < targets.length; i++) {
                var target = WidgetTree.findFirstWithName(panel, "latte-" + targets[i]);
                boolean expectedTarget = i == 3 ? shelf == -1 : i == shelf;
                if (target == null || target.areAncestorsEnabled() != expectedTarget)
                    throw new AssertionError("Unexpected click layer for " + targets[i] + " in " + capture);
            }
        }
        boolean reply = LatteClient.bookReplyVisible();
        if (frame.equals("book-share") && !capture.startsWith("book-share-ready") && !reply)
            throw new AssertionError("No reply on the equipment page: " + capture);
        if ((frame.equals("book-talk") || frame.equals("book-muted")) && !reply)
            throw new AssertionError("Missing portrait reply on " + capture);
        // Confirming a pin bows and answers on the appearance page before the daylight size matrix.
        if (capture.equals("book-looks-night") && !reply)
            throw new AssertionError("No confirmation reply on " + capture);
        if (page != 0 && page != 1 && page != 2 && page != 4 && !frame.equals("book-share") && reply)
            throw new AssertionError("Handbook reply on " + capture);
        if (!reply && (frame.equals("book-pat") || frame.equals("book-brew")
            || frame.equals("book-bite")
            || frame.equals("book-feed"))) throw new AssertionError("Missing handbook reply on " + capture);
        if (frame.equals("book-memory") && (reply || !LatteClient.freshEntry(1)))
            throw new AssertionError("The new album mark must outlive the meal reply on " + capture);
        if (frame.equals("book-carry")) {
            if (capture.equals("book-carry-before")) CARRY.put(panel, new Carry());
            Carry before = CARRY.get(panel);
            if (before == null) throw new AssertionError("Handbook was recreated on " + capture);
            before.check(capture);
            if (capture.equals(frame)) CARRY.remove(panel);
        }
        String anchor = switch (frame) {
            case "book-greet", "book-talk", "book-rotate" -> "talk";
            case "book-muted", "book-shortcut" -> "chat";
            case "book" -> "PET";
            case "book-pat" -> "feed";
            case "book-meal" -> "dish-1";
            case "book-snacks" -> "meal-7";
            case "book-coffee" -> "coffee-3";
            case "book-brew", "book-bite" -> "feed";
            case "book-growth" -> "TRAIN_GUARD";
            case "book-looks" -> "unpin";
            case "book-route" -> "clue";
            case "book-duet" -> "WITHDRAW";
            case "book-withdrawn" -> "DUET";
            case "book-settings" -> "mount";
            case "book-cursor-display" -> capture.startsWith("book-cursor-toy-") ? capture.substring("book-".length())
                .replace("-repeat", "") : "cursor-reducedMotion";
            case "book-cursor-looks" -> capture.startsWith("book-cursor-block") ? "cursor-ribbon" : "cursor-shape-4";
            case "book-cursor-actions" -> capture.startsWith("book-cursor-try-") ? capture.substring("book-".length())
                : "cursor-try-scroll";
            case "book-cursor-keys" -> capture.startsWith("book-cursor-key-")
                ? capture.substring("book-".length(), capture.length() - "-hit".length())
                : "cursor-key-17";
            case "book-share" -> "gear-talk";
            case "book-frame" -> "pickup";
            case "book-album", "book-first", "book-walk" -> "album-back";
            case "book-confirm" -> "confirm-pin";
            default -> null;
        };
        verify(panel, frame, anchor == null ? null : WidgetTree.findFirstWithName(panel, "latte-" + anchor), page);
    }

    private static final class Carry {

        final Slot[] slots;
        final ItemStack[] items;
        final ItemStack cursor;

        Carry() {
            var owner = Minecraft.getMinecraft().thePlayer;
            slots = new Slot[owner.openContainer.inventorySlots.size()];
            items = new ItemStack[slots.length];
            cursor = ItemStack.copyItemStack(owner.inventory.getItemStack());
            for (int i = 0; i < slots.length; i++) {
                slots[i] = owner.openContainer.getSlot(i);
                items[i] = ItemStack.copyItemStack(slots[i].getStack());
            }
        }

        void check(String capture) {
            var owner = Minecraft.getMinecraft().thePlayer;
            if (slots.length != owner.openContainer.inventorySlots.size() || cursor == null
                || !ItemStack.areItemStacksEqual(cursor, owner.inventory.getItemStack()))
                throw new AssertionError("Cursor or inventory changed on " + capture);
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] != owner.openContainer.getSlot(i)
                    || !ItemStack.areItemStacksEqual(items[i], slots[i].getStack()))
                    throw new AssertionError("Rebound or changed slot " + i + " on " + capture);
            }
        }
    }

    static void verify(ModularPanel panel, String id, IWidget widget) {
        verify(panel, id, widget, -1);
    }

    /** The caller has already hit-tested this center against all visible widgets using the real viewport. */
    static void portraitGesture(IWidget widget, Interactable control, boolean drag, int button) {
        var context = widget.getContext();
        var transform = LocatedWidget.of(widget)
            .getTransformationMatrix();
        int x = transform.transformX(widget.getArea().width / 2f, widget.getArea().height / 2f);
        int y = transform.transformY(widget.getArea().width / 2f, widget.getArea().height / 2f);
        int oldX = context.getAbsMouseX(), oldY = context.getAbsMouseY();
        float partial = context.getPartialTicks();
        boolean hovering = widget.isHovering();
        try {
            context.updateState(x, y, partial);
            if (!hovering) widget.onMouseStartHover();
            if (control.onMousePressed(button) != Interactable.Result.SUCCESS)
                throw new AssertionError("Portrait rejected press " + button);
            if (drag) {
                context.updateState(x + 12, y, partial);
                control.onMouseDrag(button, 120);
                context.updateState(x, y, partial);
                control.onMouseDrag(button, 240);
            }
            if (!control.onMouseRelease(button)) throw new AssertionError("Portrait ignored mouse-up");
        } finally {
            if (!hovering) widget.onMouseEndHover();
            context.updateState(oldX, oldY, partial);
        }
    }

    private static void verify(ModularPanel panel, String id, IWidget widget, int expectedPage) {
        var test = new LattePanelHitTest(panel, id);
        var pages = (PagedWidget<?>) WidgetTree.findFirstWithName(panel, "latte-pages");
        if (expectedPage >= 0 && pages.getCurrentPageIndex() != expectedPage)
            throw test.failure("Expected page " + expectedPage + ", got " + pages.getCurrentPageIndex());
        boolean gear = pages.getCurrentPageIndex() == 5;
        test.collect(panel);
        if (test.pack[BAG] == null) throw test.failure("Missing satchel slot");
        Kind bag = LatteSupply.kind(
            test.pack[BAG].getSlot()
                .getStack());
        int capacity = bag == Kind.FRAME ? 27 : bag == Kind.PACK ? 18 : 9;
        int expectedCapacity = switch (id) {
            case "book-empty", "book-supplies" -> 9;
            case "book-pack", "book-gear", "book-carry" -> 18;
            case "book-frame", "book-ready" -> 27;
            default -> capacity;
        };
        if (capacity != expectedCapacity)
            throw test.failure("Expected capacity " + expectedCapacity + ", got " + capacity);
        test.checkSlots(test.player, "player", gear ? 36 : 0);
        test.checkSlots(test.pack, "latte", gear ? CARGO + capacity : 0);
        if ("book-carry".equals(id)) test.checkCloseKeys(pages);
        if (widget == null) return;
        if (!widget.areAncestorsEnabled() || widget.getArea().width < 1 || widget.getArea().height < 1)
            throw test.failure("Control not visible: " + describe(widget));
        if (widget instanceof ItemSlot) {
            if (!gear) throw test.failure("Hidden click target");
        } else test.center(widget);
        switch (id) {
            case "book-meal" -> {
                var owner = Minecraft.getMinecraft().thePlayer;
                var chicken = WidgetTree.findFirstWithName(panel, "latte-dish-0");
                var dishes = LatteMeal.choices(owner, false);
                if (!chicken.areAncestorsEnabled() || dishes.size() < 2
                    || dishes.get(0).icon.getItem() != net.minecraft.init.Items.cooked_chicken
                    || dishes.get(0).count != 3
                    || dishes.get(1).icon.getItem() != net.minecraft.init.Items.cooked_beef
                    || dishes.get(1).count != 2
                    || test.bounds(chicken)
                        .intersects(test.bounds(widget)))
                    throw test.failure("Expected separate servings for three chicken and two steaks");
                test.center(chicken);
            }
            case "pin" -> PIN.put(panel, test.bounds(widget));
            case "book-confirm", "confirm-pin" -> test.separate(PIN.get(panel), widget);
        }
    }

    private void checkCloseKeys(PagedWidget<?> pages) {
        Minecraft mc = Minecraft.getMinecraft();
        var gui = mc.currentScreen;
        var container = mc.thePlayer.openContainer;
        ItemStack held = mc.thePlayer.inventory.getItemStack();
        if (held == null || held.stackSize <= 0
            || container != panel.getScreen()
                .getContainer())
            throw failure("Expected an occupied cursor in the live handbook container");
        ItemStack before = held.copy();
        int inventory = mc.gameSettings.keyBindInventory.getKeyCode();
        if (inventory == Keyboard.KEY_NONE || inventory == Keyboard.KEY_ESCAPE)
            throw failure("No distinct inventory shortcut in the test profile");
        for (int key : new int[] { Keyboard.KEY_ESCAPE, inventory }) {
            if (!panel.onKeyPressed(Character.MIN_VALUE, key) || mc.currentScreen != gui
                || mc.thePlayer.openContainer != container
                || !panel.isValid()
                || panel.isClosing()
                || !panel.getScreen()
                    .isActive()
                || pages.getCurrentPageIndex() != 5
                || !ItemStack.areItemStacksEqual(before, mc.thePlayer.inventory.getItemStack()))
                throw failure("Close key " + key + " was not consumed safely on the equipment page");
        }
    }

    private Rectangle bounds(IWidget button) {
        var matrix = LocatedWidget.of(button)
            .getTransformationMatrix();
        int x = matrix.transformX(0, 0);
        int y = matrix.transformY(0, 0);
        var area = button.getArea();
        Rectangle bounds = new Rectangle(
            x,
            y,
            matrix.transformX(area.width, area.height) - x,
            matrix.transformY(area.width, area.height) - y);
        if (bounds.isEmpty() || !panel.getScreen()
            .getScreenArea()
            .contains(bounds)) throw failure(describe(button) + " has invalid bounds " + bounds);
        return bounds;
    }

    private void separate(Rectangle first, IWidget confirmation) {
        Rectangle second = bounds(confirmation);
        if (first == null || first.intersects(second)) throw failure(
            describe(confirmation) + " at " + second + " is not separated from the first press at " + first);
    }

    // Include the inactive pages. Binding the same logical slot twice can otherwise make the last widget
    // to tick re-enable a slot that the current page just hid.
    private void collect(IWidget widget) {
        if (widget instanceof ItemSlot item) {
            var slot = item.getSlot();
            String group = slot.getSlotGroupName();
            ItemSlot[] side;
            if (PlayerSlotGroup.NAME.equals(group)) side = player;
            else if (LattePack.SLOTS.equals(group)) side = pack;
            else throw failure("Unexpected slot group " + group);
            int index = slot.getSlotIndex();
            if (index < 0 || index >= side.length || side[index] != null) {
                throw failure("Duplicate or invalid slot " + group + "[" + index + "]");
            }
            if (panel.getScreen()
                .getContainer()
                .getSlot(slot.slotNumber) != slot) {
                throw failure("Detached slot " + slot.slotNumber);
            }
            side[index] = item;
        }
        for (IWidget child : widget.getChildren()) collect(child);
    }

    private void checkSlots(ItemSlot[] side, String name, int visible) {
        for (int i = 0; i < side.length; i++) {
            ItemSlot widget = side[i];
            if (widget == null) throw failure("Missing " + name + "[" + i + "]");
            boolean expected = i < visible || side == pack && visible > 0 && i >= LattePack.CARGO_END;
            if (widget.areAncestorsEnabled() != expected || widget.getSlot()
                .func_111238_b() != expected) {
                throw failure(
                    name + "["
                        + i
                        + "] expected enabled="
                        + expected
                        + ", widget="
                        + widget.areAncestorsEnabled()
                        + ", slot="
                        + widget.getSlot()
                            .func_111238_b());
            }
            if (expected) center(widget);
        }
    }

    private void center(IWidget widget) {
        var matrix = LocatedWidget.of(widget)
            .getTransformationMatrix();
        float cx = widget.getArea().width / 2f;
        float cy = widget.getArea().height / 2f;
        int x = matrix.transformX(cx, cy);
        int y = matrix.transformY(cx, cy);
        var screen = panel.getScreen()
            .getScreenArea();
        if (!screen.contains(x, y)) throw failure(describe(widget) + " center outside the screen at " + x + "," + y);
        boolean item = widget instanceof ItemSlot;
        if (item) {
            int left = matrix.transformX(1, 1);
            int top = matrix.transformY(1, 1);
            Rectangle rect = new Rectangle(
                left,
                top,
                matrix.transformX(17, 17) - left,
                matrix.transformY(17, 17) - top);
            if (rect.isEmpty() || !screen.contains(rect)) throw failure(describe(widget) + " clipped " + rect);
            for (Rectangle other : interiors) {
                if (other.intersects(rect)) throw failure(describe(widget) + " overlaps " + other + " at " + rect);
            }
            interiors.add(rect);
        }
        hits.clear();
        panel.getWidgetsAt(stack, new HoveredWidgetList(hits), x, y);
        IWidget receiver = null;
        IWidget hover = null;
        int slots = 0;
        for (LocatedWidget hit : hits) {
            IWidget target = hit.getElement();
            if (!target.isValid()) continue;
            if (target instanceof ItemSlot) slots++;
            if (hover == null && target.canHover()) hover = target;
            if (receiver == null && (target instanceof Interactable || !target.canClickThrough())) receiver = target;
        }
        if (receiver != widget || item && hover != widget || slots != (item ? 1 : 0)) {
            throw failure(
                describe(widget) + " at "
                    + x
                    + ","
                    + y
                    + " received by "
                    + describe(receiver)
                    + ", hovered "
                    + describe(hover)
                    + ", slots="
                    + slots);
        }
    }

    private static String describe(IWidget widget) {
        if (widget == null) return "none";
        return widget.getName() == null ? widget.getClass()
            .getSimpleName() : widget.getName();
    }

    private AssertionError failure(String message) {
        return new AssertionError("Latte hit test " + action + " / " + message);
    }
}

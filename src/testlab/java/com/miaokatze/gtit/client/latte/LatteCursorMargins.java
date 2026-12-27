// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.awt.Rectangle;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiContainerAccessor;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiScreenAccessor;
import com.cleanroommc.modularui.overlay.OverlayStack;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtit.latte.LatteHandbook;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Real inventory layout, local animation inputs. No native clicks, keyboard polling or preference writes. */
@SideOnly(Side.CLIENT)
public final class LatteCursorMargins {

    private static LatteCursorMargins active;
    private static double emptyX, emptyY;
    private static int splits;
    private final Minecraft mc = Minecraft.getMinecraft();
    private final GuiScreen gui = mc.currentScreen;
    private final Container container = mc.thePlayer.openContainer;
    private final Rectangle panel;
    private final Rectangle[] slots;
    private final LatteCursorSession actor = new LatteCursorSession();
    private final LatteCursorSettings settings = LatteCursorSettings.current()
        .with("gui", true);
    private final LatteChest box = actor.chest;
    private final BitSet tested = new BitSet();
    private final StringBuilder candidates = new StringBuilder();
    private long now = System.nanoTime() - 32_000_000_000L;
    private int attempts, allowed, isolated;

    static void reset() {
        active = null;
        emptyX = emptyY = 0;
        splits = 0;
    }

    private LatteCursorMargins() {
        if (gui instanceof GuiInventory) {
            GuiContainerAccessor base = (GuiContainerAccessor) gui;
            panel = new Rectangle(base.getGuiLeft(), base.getGuiTop(), base.getXSize(), base.getYSize());
        } else {
            if (!ModularScreen.isActive("gtit", LatteHandbook.ID)) throw new AssertionError("Not the handbook");
            var area = ModularScreen.getCurrent()
                .getMainPanel()
                .getArea();
            panel = new Rectangle(area.x, area.y, area.width, area.height);
        }
        slots = new Rectangle[container.inventorySlots.size()];
        for (int i = 0; i < slots.length; i++) {
            Slot slot = container.getSlot(i);
            slots[i] = new Rectangle(panel.x + slot.xDisplayPosition - 1, panel.y + slot.yDisplayPosition - 1, 18, 18);
        }
        actor.space = this::vacancy;
    }

    private String obstacle(double x, double y, double r) {
        if (LatteCursorInput.carried(mc)) return "carried";
        if (mc.gameSettings.touchscreen) return "touch";
        if (OverlayStack.isHoveringOverlay()) return "overlay";
        if (LatteCursorInput.overlaps(x, y, r, panel.x, panel.y, panel.width, panel.height)) return "panel";
        for (var button : ((GuiScreenAccessor) gui).getButtonList()) {
            if (button.visible
                && LatteCursorInput.overlaps(x, y, r, button.xPosition, button.yPosition, button.width, button.height))
                return "button";
        }
        if (LatteCompanion.overlaps(gui, x, y, r)) return "portrait";
        for (Rectangle slot : slots) {
            if (LatteCursorInput.overlaps(x, y, r, slot.x, slot.y, 18, 18)) return "slot";
        }
        if (gui instanceof GuiInventory) {
            for (int i = -1; i <= 1; i++)
                for (int j = -1; j <= 1; j++) if (!LatteNei.free((int) (x + r * i), (int) (y + r * j))) return "nei";
        }
        return "unknown";
    }

    private boolean vacancy(double x, double y, double r) {
        boolean clear = LatteCursorInput.clear(x, y, r);
        attempts++;
        if (clear) allowed++;
        candidates.append(' ')
            .append((int) x)
            .append(',')
            .append((int) y)
            .append('/')
            .append((int) Math.ceil(r))
            .append('=')
            .append(clear ? "free" : obstacle(x, y, r));
        return clear;
    }

    private AssertionError failure(String reason) {
        return new AssertionError(
            reason + " gui="
                + gui.width
                + "x"
                + gui.height
                + " panel="
                + panel
                + " nei="
                + LatteNei.hasFooter()
                + " carried="
                + LatteCursorInput.carried(mc)
                + " actor="
                + actor.centerX
                + ","
                + actor.centerY
                + " chest="
                + box.x
                + ","
                + box.y
                + " choices="
                + allowed
                + "/"
                + attempts
                + candidates);
    }

    private void step(double x, double y, int ms) {
        actor.step(gui.width, gui.height, x, y, now += ms * 1_000_000L, settings, 1, false);
    }

    private void idle(boolean expected) {
        if (gui instanceof GuiInventory) {
            int cells = 0;
            for (Rectangle slot : slots) {
                double sx = slot.getCenterX(), sy = slot.getCenterY();
                if (!panel.contains(sx, sy)) continue;
                if (LatteCursorInput.clear(sx, sy, 1)) throw failure("An inventory slot admitted the toy " + slot);
                cells++;
            }
            if (cells < 36) throw failure("Missing player inventory in real screen");
        }
        double x = panel.x > 0 ? panel.x * .21 : gui.width * .25;
        double y = gui.height * .17;
        step(x, y, 0);
        for (int i = 0; i < 119; i++) step(x, y, 250);
        step(x, y, 234);
        if (box.visible || attempts != 0) throw failure("Chest checked before 30 seconds");
        step(x, y, 16);
        if (attempts == 0 || box.visible != expected || expected != (allowed > 0))
            throw failure("Unexpected placement after 30 seconds, expected=" + expected);
        step(x, y, 208);
    }

    /** Check the cells actually touched by the final blended pass, not the nominal bounds of the texture. */
    void pixel(double x, double y, boolean onlyProp) {
        if (onlyProp) isolated++;
        int cell = (int) y * gui.width + (int) x;
        if (tested.get(cell)) return;
        tested.set(cell);
        if (panel.contains(x, y)) throw failure("Painted inside inventory at " + x + "," + y);
        for (Rectangle slot : slots) if (slot.contains(x, y)) throw failure("Painted a slot " + slot);
        if (!LatteCursorInput.clear(x, y, 0)) throw failure("Painted " + obstacle(x, y, 0) + " at " + x + "," + y);
    }

    private int hitArea() {
        if (!box.hit(box.x, box.y)) throw failure("Inactive prop center");
        int count = 0;
        int radius = (int) Math.ceil(box.side / 2);
        for (int j = -radius; j <= radius; j++) {
            for (int i = -radius; i <= radius; i++) {
                double x = box.x + i, y = box.y + j;
                if (!box.hit(x, y)) continue;
                if (x < 0 || y < 0 || x >= gui.width || y >= gui.height || !LatteCursorInput.clear(x, y, 1))
                    throw failure("Occupied hit area at " + x + "," + y + " " + obstacle(x, y, 1));
                count++;
            }
        }
        return count;
    }

    private String paint(String stage) {
        if (!(gui instanceof GuiInventory) || mc.currentScreen != gui
            || LatteCursor.drawn()
            || LatteCursorInput.carried(mc)) throw failure("Expected one empty inventory cursor layer");
        if ("idle".equals(stage)) {
            idle(true);
            emptyX = box.x;
            emptyY = box.y;
        } else if ("open".equals(stage)) {
            step(box.x, box.y, 64);
            if (!box.hover || !LatteCursorInput.clear(box.x, box.y, 1)) throw failure("Chest unreachable");
            box.down(false, box.x, box.y, now);
            for (int i = 0; i < 17; i++) step(actor.pointerX, actor.pointerY, 16);
            if (box.kind == 0 || !box.emerging || !box.held || box.reveal < .8) throw failure("Chest did not open");
        } else if ("drag".equals(stage)) {
            double x = actor.pointerX, y = actor.pointerY;
            for (int i = 1; i <= 12; i++) {
                step(x - i * actor.side * .085, y, 16);
                if (!LatteCursorInput.clear(box.x, box.y, box.side * .25)) throw failure("Drag left the free margin");
            }
            if (!box.held || !box.chase || actor.path.chaseRun < .2 || x - box.x < actor.side * .65)
                throw failure("Toy drag did not engage");
        } else throw failure("Unknown stage " + stage);
        tested.clear();
        isolated = 0;
        int hits = hitArea();
        String pixels = LatteCursorProbe.inventory(mc, actor, this);
        if (hits == 0 || tested.isEmpty() || "idle".equals(stage) && isolated == 0)
            throw failure("Missing visible prop or usable hit area");
        String result = pixels + " freeCells="
            + tested.cardinality()
            + " freeHits="
            + hits
            + " isolatedProp="
            + isolated
            + " choices="
            + allowed
            + "/"
            + attempts
            + " prize="
            + box.kind
            + " propX="
            + (int) box.x
            + " propY="
            + (int) box.y
            + " nei="
            + LatteNei.hasFooter();
        if (!"drag".equals(stage)) return result;
        actor.button(0, false, actor.pointerX, actor.pointerY, now);
        if (box.held) throw failure("Stuck toy");
        return result + dragIntoSlot();
    }

    /** Re-grab after the screenshot. A single crossing frame makes the last safe position unambiguous. */
    private String dragIntoSlot() {
        int i = 0;
        for (; i < slots.length; i++) {
            Slot slot = container.getSlot(i);
            if (slot.inventory == mc.thePlayer.inventory && slot.getHasStack() && panel.contains(slots[i])) break;
        }
        if (i == slots.length) throw failure("No occupied player slot for the boundary drag");
        double tx = slots[i].getCenterX(), ty = slots[i].getCenterY();
        if (!box.hit(box.x, box.y) || !LatteCursorInput.clear(box.x, box.y, 1))
            throw failure("Cannot re-grab the toy on the free margin");
        int prize = box.kind;
        double start = box.x;
        box.down(false, box.x, box.y, now);
        step(start + actor.side * .085, box.y, 16);
        double safeX = box.x, safeY = box.y;
        if (!box.held || safeX <= start + 1 || !LatteCursorInput.clear(safeX, safeY, box.side * .25))
            throw failure("Second drag did not move on the free margin");
        step(tx, ty, 16);
        if (box.held) throw failure("Toy remained grabbed over occupied slot " + i);
        actor.button(0, false, tx, ty, now);
        // Cover the entire release glide. Probe both right-click guards without dispatching a click.
        for (int frame = 0; frame <= 32; frame++) {
            if (frame > 0) step(tx, ty, 16);
            if (box.held || box.hover || box.hit(tx, ty) || LatteCursorInput.clear(tx, ty, 1))
                throw failure("Toy intercepted occupied slot " + i + " at frame " + frame);
            if (box.kind != prize || !box.hit(safeX, safeY) || Math.hypot(box.x - safeX, box.y - safeY) > .001)
                throw failure("Toy left the last safe position " + safeX + "," + safeY + " at frame " + frame);
        }
        return " blockedSlot=" + i + " rolledBack=true rightHit=false";
    }

    private String blocked(boolean mui) {
        if (mui) {
            if (!panel.contains(0, 0, gui.width, gui.height)) throw failure("Expected a full-screen handbook");
        } else if (!LatteCursorInput.carried(mc) || emptyX == 0 || LatteCursorInput.clear(emptyX, emptyY, 1)) {
            throw failure("Carried stack did not block the previously free chest");
        }
        idle(false);
        return "blocked=true attempts=" + attempts + " carried=" + LatteCursorInput.carried(mc);
    }

    static void split(boolean mixed) {
        var probe = new LatteCursorMargins();
        String sample = probe.checked("split");
        splits |= mixed ? 1 : 2;
        System.out.println("[GTIT-LATTE-CURSOR-SPLIT] mixed=" + mixed + " " + sample);
    }

    public static boolean splits() {
        return splits == 3;
    }

    public static String capture(String stage) {
        if ("mui".equals(stage) || "carried".equals(stage)) return new LatteCursorMargins().checked(stage);
        if ("idle".equals(stage)) active = new LatteCursorMargins();
        try {
            return active.checked(stage);
        } finally {
            if ("drag".equals(stage)) active = null;
        }
    }

    private String checked(String stage) {
        GuiContainerAccessor base = gui instanceof GuiInventory ? (GuiContainerAccessor) gui : null;
        boolean split = base != null && base.getDragSplitting();
        if (split != "split".equals(stage)) throw failure("Unexpected vanilla drag state");
        Set<Slot> targets = base == null ? null : new HashSet<>(base.getDragSplittingSlots());
        ItemStack held = ItemStack.copyItemStack(mc.thePlayer.inventory.getItemStack());
        ItemStack[] snapshot = new ItemStack[slots.length];
        for (int i = 0; i < slots.length; i++) snapshot[i] = ItemStack.copyItemStack(
            container.getSlot(i)
                .getStack());
        LatteCursorSettings original = LatteCursorSettings.current();
        int strokes = LatteCursor.strokes();
        String result = switch (stage) {
            case "carried", "split", "mui" -> blocked("mui".equals(stage));
            default -> paint(stage);
        };
        if (mc.currentScreen != gui || mc.thePlayer.openContainer != container
            || original != LatteCursorSettings.current()
            || strokes != LatteCursor.strokes()
            || container.inventorySlots.size() != snapshot.length
            || !ItemStack.areItemStacksEqual(held, mc.thePlayer.inventory.getItemStack())
            || base != null && (base.getDragSplitting() != split || !targets.equals(base.getDragSplittingSlots())))
            throw failure("Cursor probe modified a native control");
        for (int i = 0; i < slots.length; i++) if (!ItemStack.areItemStacksEqual(
            snapshot[i],
            container.getSlot(i)
                .getStack()))
            throw failure("Cursor probe modified slot " + i);
        return result + " slots=" + slots.length + " unchanged=true";
    }
}

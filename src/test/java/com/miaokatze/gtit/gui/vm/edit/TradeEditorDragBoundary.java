// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.vm.edit;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.allocate;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.get;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.method;
import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.util.Collections;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.item.InvWrapper;
import com.cleanroommc.modularui.widget.AbstractWidget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.client.nei.NekoEmbeddedNeiGeometry;
import com.miaokatze.gtit.client.nei.NekoEmbeddedNeiSession;
import com.miaokatze.gtit.trade.v2.NekoBigItemStack;

import codechicken.nei.ItemPanels;
import cpw.mods.fml.common.Loader;

/**
 * Headless boundary: start just after NEI selected a ghost. Use the real session's motion, release,
 * viewport traversal, TradeChoiceSlot and ordinary Container, not a model of the dispatch rules.
 * The mounted widget bounds and captured press are fixtures. No native window, OS input or server.
 */
final class TradeEditorDragBoundary {

    private static final class Screen extends ModularScreen {

        private ModularPanel panel;

        private Screen() {
            super("gtit", (ModularPanel) null);
        }

        @Override
        public ModularPanel getMainPanel() {
            return panel;
        }

        @Override
        public Area getScreenArea() {
            return new Area(0, 0, 320, 240);
        }
    }

    private static final class Slots extends Container {

        Slots(ModularSlot slot) {
            addSlotToContainer(slot);
        }

        @Override
        public boolean canInteractWith(EntityPlayer player) {
            return true;
        }
    }

    private static void mount(ModularPanel panel, AbstractWidget widget) {
        panel.child(widget);
        widget.getArea()
            .set(10, 10, 18, 18);
        set(widget, "parent", panel);
        set(widget, "panel", panel);
        set(widget, "valid", true);
    }

    private static void capture(NekoEmbeddedNeiSession session, ItemStack selected) {
        set(NekoEmbeddedNeiSession.class, "owner", session);
        set(session, "ownedGhost", selected);
        ItemPanels.itemPanel.draggedStack = selected;
        set(session, "selectionPress", true);
        set(session, "capturedButton", 0);
    }

    private static void verify(InventoryPlayer inventory, ModularSlot slot, ItemStack original, boolean carried,
        TradeEditor editor, ItemStack ghost, String step) {
        check(ItemStack.areItemStacksEqual(inventory.getItemStack(), carried ? original : null), step + " cursor");
        check(
            ItemStack.areItemStacksEqual(inventory.getStackInSlot(0), carried ? null : original)
                && ItemStack.areItemStacksEqual(slot.getStack(), carried ? null : original),
            step + " physical slot");
        for (int i = 1; i < inventory.getSizeInventory(); i++)
            check(inventory.getStackInSlot(i) == null, step + " inventory");
        for (int i = 0; i < 32; i++) {
            NekoBigItemStack choice = editor.choice(i);
            if (i != 0 || ghost == null) check(choice == null, step + " no stray draft " + i);
            else check(
                choice != null && choice.getStackSize() == ghost.stackSize
                    && choice.getBaseStack()
                        .isItemEqual(ghost)
                    && ItemStack.areItemStackTagsEqual(choice.getBaseStack(), ghost),
                step + " selected draft");
        }
    }

    static void run() throws Exception {
        Object mods = get(Loader.instance(), "namedMods");
        try {
            set(Loader.instance(), "namedMods", Collections.emptyMap());
            dispatch();
        } finally {
            set(Loader.instance(), "namedMods", mods);
        }
    }

    private static void dispatch() throws Exception {
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        InventoryPlayer inventory = player.inventory = new InventoryPlayer(player);
        ItemStack original = new ItemStack(Items.iron_ingot, 7);
        original.setTagCompound(new NBTTagCompound());
        original.getTagCompound()
            .setString("owner", "real");
        inventory.setInventorySlotContents(0, original.copy());
        ModularSlot physical = new ModularSlot(new InvWrapper(inventory), 0);
        Slots container = new Slots(physical);
        TradeEditor editor = new TradeEditor(null, () -> {}, () -> {});
        Screen screen = allocate(Screen.class);
        ModularPanel panel = screen.panel = new ModularPanel("editor");
        panel.getArea()
            .set(0, 0, 310, 230);
        TradeChoiceSlot draft = new TradeChoiceSlot(editor, 0);
        ItemSlot cover = new ItemSlot().slot(physical);
        mount(panel, draft);
        mount(panel, cover);
        set(panel, "valid", true);
        Method mouse = method(
            NekoEmbeddedNeiSession.class,
            "mouse",
            int.class,
            int.class,
            int.class,
            boolean.class,
            int.class);
        NekoEmbeddedNeiSession session = allocate(NekoEmbeddedNeiSession.class);
        set(session, "screen", screen);
        set(session, "geometry", NekoEmbeddedNeiGeometry.fit(new Rectangle(120, 10, 180, 190), 320, 240, 18));
        ItemStack expected = new ItemStack(Items.gold_ingot, 13);
        expected.setTagCompound(new NBTTagCompound());
        expected.getTagCompound()
            .setString("source", "catalog");
        ItemStack selected = expected.copy();
        check(
            get(NekoEmbeddedNeiSession.class, "owner") == null && ItemPanels.itemPanel.draggedStack == null,
            "isolated session");
        try {
            verify(inventory, physical, original, false, editor, null, "start");
            container.slotClick(0, 0, 0, player);
            verify(inventory, physical, original, true, editor, null, "ordinary pickup");
            container.slotClick(0, 0, 0, player);
            verify(inventory, physical, original, false, editor, null, "ordinary return");
            for (boolean covered : new boolean[] { true, false }) {
                cover.setEnabled(covered);
                capture(session, selected);
                check((boolean) mouse.invoke(session, 15, 15, -1, false, 0), "drag motion stays captured");
                verify(inventory, physical, original, false, editor, null, "drag motion");
                check((boolean) mouse.invoke(session, 15, 15, 0, false, 0), "release stays captured");
                verify(
                    inventory,
                    physical,
                    original,
                    false,
                    editor,
                    covered ? null : expected,
                    covered ? "covered" : "uncovered");
                check(ItemStack.areItemStacksEqual(selected, expected), "catalog ghost unchanged");
            }
            editor.clearTradeEditState();
            capture(session, selected);
            session.deactivate();
            check(!(boolean) mouse.invoke(session, 15, 15, 0, false, 0), "cancel rejects delayed release");
            verify(inventory, physical, original, false, editor, null, "cancel");
            capture(session, selected);
            session.dispose();
            container.onContainerClosed(player);
            verify(inventory, physical, original, false, editor, null, "close");
            check(ItemPanels.itemPanel.draggedStack == null && !session.isActive(), "close clears selection");
        } finally {
            session.dispose();
        }
        System.out.println("Draft drag headless: ordinary pickup/return, covered, uncovered, cancel and close passed");
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.integration.recipeviewer.RecipeViewerGhostIngredientSlot;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.miaokatze.gtit.common.items.pocket.PocketAeChannelOps;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.PocketInventory;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class NekoFilterSlot extends ItemSlot
    implements RecipeViewerGhostIngredientSlot<ItemStack>, PocketEditor.Target {

    private static final int GHOST_MASK = 0x80FFFFFF;
    private boolean ghost;
    private ItemStack sample;
    private NekoPocketPanel owner;
    private int slotIndex = -1;
    private int declaredCap = PocketConstants.FILTER_CAP_UNSET;
    private int ghostAttr = PocketConstants.GHOST_ATTR_NONE;
    private boolean uploadBlocked;

    public NekoFilterSlot() {
        super();
        tooltipDynamic(tooltip -> {
            if (!isSynced()) {
                return;
            }
            buildTooltip(getSlot().getStack(), tooltip);
        });
        tooltip().setAutoUpdate(true);
    }

    public boolean isGhost() {
        return ghost;
    }

    public ItemStack ghostSample() {
        return sample;
    }

    public NekoFilterSlot setGhost(boolean ghost, ItemStack sample) {
        this.ghost = ghost;
        this.sample = sample == null ? null : sample.copy();
        if (!ghost) {
            this.declaredCap = PocketConstants.FILTER_CAP_UNSET;
        }
        applyAccessibility();
        markBothTooltipsDirty();
        return this;
    }

    private void applyAccessibility() {
        final ModularSlot slot = getSlot();
        if (!ghost || ghostAttr == PocketConstants.GHOST_ATTR_MEMORY) {
            slot.accessibility(true, true);
        } else {
            slot.accessibility(false, true);
        }
    }

    public NekoFilterSlot setGhostAttr(int attr) {
        final int next = PocketConstants.normalizeGhostAttr(attr);
        if (this.ghostAttr == next) {
            return this;
        }
        this.ghostAttr = next;
        applyAccessibility();
        markBothTooltipsDirty();
        return this;
    }

    public NekoFilterSlot setUploadBlocked(boolean blocked) {
        if (this.uploadBlocked == blocked) {
            return this;
        }
        this.uploadBlocked = blocked;
        markBothTooltipsDirty();
        return this;
    }

    public int ghostAttr() {
        return ghostAttr;
    }

    public boolean isUploadBlocked() {
        return uploadBlocked;
    }

    public NekoFilterSlot setGhost(boolean ghost) {
        return setGhost(ghost, this.sample);
    }

    private void markBothTooltipsDirty() {
        markTooltipDirty();
        tooltip().markDirty();
    }

    @Override
    public void buildTooltip(ItemStack stack, RichTooltip tooltip) {
        final ItemStack shown = stack == null && ghost ? sample : stack;
        super.buildTooltip(shown, tooltip);
        if (!ghost && stack != null && stack.stackSize >= 1000) {
            tooltip.addLine(IKey.lang("gtit.pocket.storage.exact_count", stack.stackSize));
        }
        if (PocketGhostRequest.capReadoutVisible(ghost, ghostAttr)) {
            tooltip.addLine(IKey.lang("gtit.pocket.cap.readout", Integer.toString(limit())));
        } else if (ghostAttr == PocketConstants.GHOST_ATTR_MEMORY) {
            tooltip.addLine(IKey.lang("gtit.pocket.edit.memory"));
        }
        if (uploadBlocked) tooltip.addLine(IKey.lang("gtit.pocket.edit.keep"));
    }

    @Override
    protected void drawOverlay() {
        super.drawOverlay();
        if (PocketGhostRequest.drawsGhostMask(ghost, ghostAttr) && storedSize() <= 0) {
            GuiDraw.drawRect(1, 1, 16, 16, GHOST_MASK);
        }
        if (owner != null) owner.editor.overlay(this, getArea().w(), getArea().h());
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void drawSlotAmountText(int amount, String format) {
        if (amount < 1000) {
            super.drawSlotAmountText(amount, format);
            return;
        }
        GuiDraw.drawScaledAlignedTextInBox(
            (format == null ? "" : format) + PocketItemCountText.format(amount),
            0,
            0,
            getArea().width,
            getArea().height,
            Alignment.BottomRight);
    }

    private int displayStopAmount() {
        final int natural = naturalMaxStackSize();
        return natural <= 0 ? ghostCap() : Math.min(ghostCap(), natural);
    }

    private int storedSize() {
        final ItemStack held = getSlot().getStack();
        return held == null ? 0 : held.stackSize;
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected ItemStack getItemStackForRendering(ItemStack itemstack, boolean dragging) {
        if (ghost && itemstack == null && sample != null) {
            return sample;
        }
        return super.getItemStackForRendering(itemstack, dragging);
    }

    public NekoFilterSlot bindGhost(NekoPocketPanel panel, int slotIndex) {
        this.owner = panel;
        this.slotIndex = slotIndex;
        return this;
    }

    public int ghostSlotIndex() {
        return slotIndex;
    }

    public NekoFilterSlot setDeclaredCap(int cap) {
        if (this.declaredCap == cap) {
            return this;
        }
        this.declaredCap = cap;
        markBothTooltipsDirty();
        return this;
    }

    public int ghostCap() {
        return PocketFilterConfig.resolveRawCap(PocketFilterConfig.Kind.ITEM, declaredCap, naturalMaxStackSize());
    }

    private int naturalMaxStackSize() {
        return PocketInventory.effectiveStorageLimit(owner == null ? 0 : owner.storageStackUpgradeCount(), sample);
    }

    @Override
    public PocketFilterConfig.Kind kind() {
        return PocketFilterConfig.Kind.ITEM;
    }

    @Override
    public int index() {
        return slotIndex;
    }

    @Override
    public String label() {
        return sample == null ? "" : sample.getDisplayName();
    }

    @Override
    public int limit() {
        return displayStopAmount();
    }

    @Override
    public int ceiling() {
        return naturalMaxStackSize();
    }

    @Override
    public String keyFor(ItemStack stack) {
        return PocketAeChannelOps.contentKey(stack);
    }

    @Override
    public boolean handleDragAndDrop(ItemStack draggedStack, int button) {
        return owner != null && slotIndex >= 0
            && areAncestorsEnabled()
            && owner.editor.drop(this, draggedStack, button);
    }

    public boolean editing() {
        return owner != null && owner.editor.active();
    }

    @Override
    public boolean handleAsVanillaSlot() {
        return !editing();
    }

    @Override
    public Interactable.Result onMousePressed(int mouseButton) {
        if (editing()) {
            if (areAncestorsEnabled() && isSynced()) owner.editor.press(this, mouseButton);
            return Interactable.Result.SUCCESS;
        }
        return super.onMousePressed(mouseButton);
    }

    @Override
    public boolean onMouseRelease(int mouseButton) {
        return editing() || super.onMouseRelease(mouseButton);
    }

    @Override
    public void onMouseDrag(int mouseButton, long timeSinceClick) {
        if (!editing()) super.onMouseDrag(mouseButton, timeSinceClick);
    }

    public boolean acceptsPlayerInput(ItemStack stack) {
        return stack != null && (!ghost || ghostAttr == PocketConstants.GHOST_ATTR_MEMORY && sample != null
            && sample.isItemEqual(stack)
            && ItemStack.areItemStackTagsEqual(sample, stack));
    }
}

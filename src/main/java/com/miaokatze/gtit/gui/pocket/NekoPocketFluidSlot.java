// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widgets.slot.FluidSlot;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;

public class NekoPocketFluidSlot extends FluidSlot implements PocketEditor.Target {

    public static final int FIRST_SLOT_INDEX = 0;

    private static final int GHOST_MASK = 0x80FFFFFF;

    public interface FluidNameProbe {

        String fluidName(ItemStack draggedStack);
    }

    private static final FluidNameProbe[] PROBE_CHAIN = { NekoPocketFluidSlot::filledContainerName,
        NekoPocketFluidSlot::blockFluidName, NekoPocketFluidSlot::containerItemFluidName };

    private NekoPocketPanel owner;
    private int slotIndex = FIRST_SLOT_INDEX;
    private boolean ghost;
    private String declaredName = "";
    private int declaredCap = PocketConstants.FILTER_CAP_UNSET;
    private int ghostAttr = PocketConstants.GHOST_ATTR_NONE;
    private boolean uploadBlocked;
    private String sampleName;
    private FluidStack sample;

    NekoPocketFluidSlot bindBar(NekoPocketPanel panel, int slotIndex) {
        this.owner = panel;
        this.slotIndex = slotIndex;
        return this;
    }

    public int ghostSlotIndex() {
        return slotIndex;
    }

    public boolean isGhost() {
        return ghost;
    }

    public String declaredFluidName() {
        return declaredName;
    }

    NekoPocketFluidSlot setGhost(boolean ghost, String declaredName) {
        final String name = declaredName == null ? "" : declaredName;
        if (this.ghost == ghost && this.declaredName.equals(name)) {
            return this;
        }
        this.ghost = ghost;
        this.declaredName = ghost ? name : "";
        if (!ghost) {
            this.sample = null;
            this.sampleName = null;
            this.declaredCap = PocketConstants.FILTER_CAP_UNSET;
        }
        markTooltipDirty();
        return this;
    }

    NekoPocketFluidSlot setDeclaredCap(int cap) {
        if (this.declaredCap == cap) {
            return this;
        }
        this.declaredCap = cap;
        markTooltipDirty();
        return this;
    }

    public long ghostCapL() {
        final long ceiling = ceiling();
        return declaredCap == PocketConstants.FILTER_CAP_UNSET ? ceiling : Math.min(declaredCap, ceiling);
    }

    NekoPocketFluidSlot setGhostAttr(int attr) {
        final int next = PocketConstants.normalizeGhostAttr(attr);
        if (this.ghostAttr == next) {
            return this;
        }
        this.ghostAttr = next;
        markTooltipDirty();
        return this;
    }

    NekoPocketFluidSlot setUploadBlocked(boolean blocked) {
        if (this.uploadBlocked == blocked) {
            return this;
        }
        this.uploadBlocked = blocked;
        markTooltipDirty();
        return this;
    }

    public int ghostAttr() {
        return ghostAttr;
    }

    public boolean isUploadBlocked() {
        return uploadBlocked;
    }

    @Override
    public PocketFilterConfig.Kind kind() {
        return PocketFilterConfig.Kind.FLUID;
    }

    @Override
    public int index() {
        return slotIndex;
    }

    @Override
    public int limit() {
        return (int) ghostCapL();
    }

    @Override
    public int ceiling() {
        long full = owner == null ? PocketConstants.FLUID_BAR_CAPACITY_ML : owner.fluidTankCapacityNow();
        return (int) Math.min(PocketConstants.FILTER_CAP_CEILING_FLUID, full);
    }

    @Override
    public String label() {
        FluidStack fluid = ghostSample();
        return fluid == null ? declaredName : fluid.getLocalizedName();
    }

    @Override
    public String keyFor(ItemStack stack) {
        return ghostKeyFor(0, true, firstFluidName(stack, PROBE_CHAIN));
    }

    @Override
    public boolean handleDragAndDrop(ItemStack stack, int button) {
        return owner != null && areAncestorsEnabled() && owner.editor.drop(this, stack, button);
    }

    @Override
    public Result onMousePressed(int mouseButton) {
        if (owner != null && owner.editor.press(this, mouseButton)) return Result.SUCCESS;
        return super.onMousePressed(mouseButton);
    }

    public static FluidNameProbe[] productionProbes() {
        return PROBE_CHAIN.clone();
    }

    public static String firstFluidName(ItemStack draggedStack, FluidNameProbe... probes) {
        if (draggedStack == null || probes == null) {
            return "";
        }
        for (FluidNameProbe probe : probes) {
            if (probe == null) {
                continue;
            }
            final String name;
            try {
                name = probe.fluidName(draggedStack);
            } catch (Throwable t) {
                continue;
            }
            if (name != null && !name.isEmpty()) {
                return name;
            }
        }
        return "";
    }

    public static String ghostKeyFor(int button, boolean regionEnabled, String fluidName) {
        if (button != 0 || !regionEnabled || fluidName == null || fluidName.isEmpty()) {
            return "";
        }
        return PocketFilterConfig.fluidKey(fluidName);
    }

    private static String filledContainerName(ItemStack draggedStack) {
        final FluidStack filled = FluidContainerRegistry.getFluidForFilledItem(draggedStack);
        if (filled == null) {
            return null;
        }
        final Fluid fluid = filled.getFluid();
        return fluid == null ? null : fluid.getName();
    }

    private static String blockFluidName(ItemStack draggedStack) {
        if (draggedStack.getItem() == null) {
            return null;
        }
        final Block block = Block.getBlockFromItem(draggedStack.getItem());
        if (block == null) {
            return null;
        }
        final Fluid fluid = FluidRegistry.lookupFluidForBlock(block);
        return fluid == null ? null : fluid.getName();
    }

    private static String containerItemFluidName(ItemStack draggedStack) {
        if (draggedStack == null || !(draggedStack.getItem() instanceof IFluidContainerItem)) {
            return null;
        }
        final FluidStack content = ((IFluidContainerItem) draggedStack.getItem()).getFluid(draggedStack);
        if (content == null || content.amount <= 0 || content.getFluid() == null) {
            return null;
        }
        return content.getFluid()
            .getName();
    }

    @Override
    public FluidStack getFluidStack() {
        final FluidStack real = super.getFluidStack();
        if (real != null && real.amount > 0) {
            return real;
        }
        return ghostSample();
    }

    private FluidStack ghostSample() {
        if (!ghost || declaredName.isEmpty()) {
            return null;
        }
        if (sample != null && declaredName.equals(sampleName)) {
            return sample;
        }
        final Fluid fluid = FluidRegistry.getFluid(declaredName);
        if (fluid == null) {
            sample = null;
            sampleName = declaredName;
            return null;
        }
        sample = new FluidStack(fluid, Math.max(1, getCapacitySafe()));
        sampleName = declaredName;
        return sample;
    }

    private int getCapacitySafe() {
        try {
            return getFluidTank().getCapacity();
        } catch (Throwable t) {
            return 1;
        }
    }

    @Override
    public void onMouseStartHover() {
        super.onMouseStartHover();
        if (owner != null) owner.inspectTank(slotIndex);
    }

    @Override
    protected boolean displayAmountText() {
        return false;
    }

    @Override
    public void drawOverlay(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        super.drawOverlay(context, widgetTheme);
        final FluidStack real = super.getFluidStack();
        if (PocketGhostRequest.drawsGhostMask(ghost, ghostAttr) && (real == null || real.amount <= 0)) {
            GuiDraw.drawRect(1, 1, getArea().w() - 2, getArea().h() - 2, GHOST_MASK);
        }
        drawTruthAmountText();
        if (owner != null) owner.editor.overlay(this, getArea().w(), getArea().h());
    }

    private void drawTruthAmountText() {
        if (owner == null) {
            return;
        }
        final FluidStack real = super.getFluidStack();
        final long truth = owner.tankAmountTruth(slotIndex);
        if (real == null || real.amount <= 0 || truth <= 0L) {
            return;
        }
        GuiDraw.drawScaledAlignedTextInBox(
            PocketGhostRequest.capReadout(truth),
            0,
            0,
            getArea().w(),
            getArea().h(),
            com.cleanroommc.modularui.utils.Alignment.BottomRight);
    }

    @Override
    protected void addToolTip(RichTooltip tooltip) {
        FluidStack real = super.getFluidStack();
        if (real != null && real.amount > 0) {
            super.addToolTip(tooltip);
        } else if (ghost) {
            tooltip.addLine(IKey.str(label()));
        }
        tooltip.addLine(IKey.dynamic(() -> owner == null ? "" : owner.tankOwnLabelText(slotIndex)));
        if (PocketGhostRequest.capReadoutVisible(ghost, ghostAttr)) {
            tooltip.addLine(IKey.lang("gtit.pocket.cap.readout", limit() + " mB"));
        } else if (ghostAttr == PocketConstants.GHOST_ATTR_MEMORY) {
            tooltip.addLine(IKey.lang("gtit.pocket.edit.memory"));
        }
        if (uploadBlocked) tooltip.addLine(IKey.lang("gtit.pocket.edit.keep"));
    }
}

// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.pocket;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.integration.recipeviewer.RecipeViewerGhostIngredientSlot;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.common.items.pocket.EssenceNativeChannels;
import com.miaokatze.gtit.common.items.pocket.PocketConstants;
import com.miaokatze.gtit.common.items.pocket.PocketEssenceIntake;
import com.miaokatze.gtit.common.items.pocket.PocketFilterConfig;
import com.miaokatze.gtit.common.items.pocket.distill.EssenceGate;
import com.miaokatze.gtit.crossmod.taum.TaumAspectAmounts;
import com.miaokatze.gtit.crossmod.taum.TaumCompat;

public class NekoEssenceGhostCell extends ButtonWidget<NekoEssenceGhostCell>
    implements RecipeViewerGhostIngredientSlot<ItemStack>, PocketEditor.Target {

    private static final int GHOST_MASK = 0x80FFFFFF;
    private NekoPocketPanel owner;
    private int cellIndex = -1;
    private String tag;
    private String declaredTag;
    private int stock;
    private String amountText = "";
    private boolean ghost;
    private int declaredCap = PocketConstants.FILTER_CAP_UNSET;
    private int ghostAttr = PocketConstants.GHOST_ATTR_NONE;
    private boolean uploadBlocked;

    public NekoEssenceGhostCell() {
        super();
        tooltip().setAutoUpdate(true);
    }

    NekoEssenceGhostCell bindCell(NekoPocketPanel panel, int index, String aspectTag) {
        this.owner = panel;
        this.cellIndex = index;
        return setCellContent(aspectTag, 0);
    }

    public interface ContentSink {

        void showIcon(String aspectTag);

        void clearIcon();

        void showAmount(String text);
    }

    public static void applyContentLayer(String aspectTag, int points, ContentSink sink) {
        if (sink == null) {
            return;
        }
        if (drawsContentLayer(aspectTag, points)) {
            sink.showIcon(aspectTag);
            sink.showAmount(String.valueOf(points));
        } else {
            sink.clearIcon();
            sink.showAmount("");
        }
    }

    public NekoEssenceGhostCell setCellContent(String aspectTag, int points) {
        if (java.util.Objects.equals(tag, aspectTag) && stock == points) return this;
        this.tag = aspectTag;
        this.stock = Math.max(0, points);
        applyContentLayer(this.tag, this.stock, new ContentSink() {

            @Override
            public void showIcon(String aspectTag) {
                showAspect(aspectTag);
            }

            @Override
            public void clearIcon() {
                showAspect(declaredTag);
            }

            @Override
            public void showAmount(String text) {
                NekoEssenceGhostCell.this.amountText = text == null ? "" : text;
            }
        });
        markTooltipDirty();
        return this;
    }

    private void showAspect(String aspect) {
        if (aspect == null || aspect.isEmpty()) {
            overlay();
            return;
        }
        UITexture icon = UITexture.builder()
            .location(TaumCompat.imageLocationOf(aspect))
            .fullImage()
            .nonOpaque()
            .build();
        int color = TaumCompat.colorOf(aspect);
        overlay(color == TaumCompat.COLOR_UNKNOWN ? icon : icon.withColorOverride(color));
    }

    public static boolean drawsContentLayer(String aspectTag, int points) {
        return aspectTag != null && !aspectTag.isEmpty() && points > 0;
    }

    public boolean hasContentLayer() {
        return getOverlay() != null;
    }

    public String stockText() {
        return amountText;
    }

    public String aspectTag() {
        return stock <= 0 && declaredTag != null ? declaredTag : tag;
    }

    public int essenceStock() {
        return stock;
    }

    public boolean isGhost() {
        return ghost;
    }

    NekoEssenceGhostCell setGhost(boolean ghost, String declaredTag) {
        String next = ghost ? declaredTag : null;
        if (this.ghost == ghost && java.util.Objects.equals(this.declaredTag, next)) return this;
        this.ghost = ghost;
        this.declaredTag = next;
        if (!ghost) this.declaredCap = PocketConstants.FILTER_CAP_UNSET;
        if (stock <= 0) showAspect(next);
        markTooltipDirty();
        return this;
    }

    NekoEssenceGhostCell setDeclaredCap(int cap) {
        if (this.declaredCap == cap) {
            return this;
        }
        this.declaredCap = cap;
        markTooltipDirty();
        return this;
    }

    public int ghostCap() {
        return PocketFilterConfig.resolveRawCapStackAware(
            PocketFilterConfig.Kind.ESSENCE,
            declaredCap,
            0,
            owner != null && owner.storageStackUpgraded());
    }

    NekoEssenceGhostCell setGhostAttr(int attr) {
        final int next = PocketConstants.normalizeGhostAttr(attr);
        if (this.ghostAttr == next) {
            return this;
        }
        this.ghostAttr = next;
        markTooltipDirty();
        return this;
    }

    NekoEssenceGhostCell setUploadBlocked(boolean blocked) {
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

    public int cellIndex() {
        return cellIndex;
    }

    public boolean isUploadBlocked() {
        return uploadBlocked;
    }

    @Override
    public PocketFilterConfig.Kind kind() {
        return PocketFilterConfig.Kind.ESSENCE;
    }

    @Override
    public int index() {
        return cellIndex;
    }

    @Override
    public int limit() {
        return Math.min(ghostCap(), ceiling());
    }

    @Override
    public int ceiling() {
        return PocketConstants.essenceCapPerTag(owner != null && owner.storageStackUpgraded());
    }

    @Override
    public String label() {
        String aspect = declaredTag == null ? tag : declaredTag;
        return aspect == null ? "" : TaumCompat.nameOf(aspect);
    }

    @Override
    public Result onMousePressed(int mouseButton) {
        if (owner != null && owner.editor.press(this, mouseButton)) return Result.SUCCESS;
        if (mouseButton == 0 && owner != null && cellIndex >= 0 && owner.dispatchEssenceCellPress(cellIndex, ghost)) {
            return Result.SUCCESS;
        }
        return super.onMousePressed(mouseButton);
    }

    @Override
    public boolean handleDragAndDrop(ItemStack stack, int button) {
        return owner != null && cellIndex >= 0 && areAncestorsEnabled() && owner.editor.drop(this, stack, button);
    }

    @Override
    public String keyFor(ItemStack stack) {
        String aspect = tagOfCarrier(stack, tag, EssenceGate.TAUM);
        if (aspect == null || aspect.isEmpty()) return "";
        return ghostKeyFor(0, true, carriesTag(stack, aspect, EssenceGate.TAUM), aspect, channelTypeId(aspect));
    }

    public static String tagOfCarrier(ItemStack draggedStack, String cellTag, EssenceGate gate) {
        return PocketEssenceIntake.declarationTagOf(draggedStack, cellTag, gate);
    }

    public static boolean carriesTag(ItemStack draggedStack, String cellTag, EssenceGate gate) {
        if (draggedStack == null || gate == null || cellTag == null || cellTag.isEmpty()) {
            return false;
        }
        final TaumAspectAmounts container = gate.readContainer(draggedStack);
        if (container != null && container.getAmount(cellTag) > 0) {
            return true;
        }
        final TaumAspectAmounts distilled = gate.aspectsOf(draggedStack);
        if (distilled != null && distilled.getAmount(cellTag) > 0) {
            return true;
        }
        return cellTag.equals(PocketEssenceIntake.declarationTagOf(draggedStack, null, gate));
    }

    public static String ghostKeyFor(int button, boolean regionEnabled, boolean tagMatched, String cellTag,
        String typeId) {
        if (button != 0 || !regionEnabled || !tagMatched || cellTag == null || cellTag.isEmpty()) {
            return "";
        }
        if (typeId == null || typeId.isEmpty()) {
            return "";
        }
        return PocketFilterConfig.essenceKey(typeId, cellTag);
    }

    static String channelTypeId(String cellTag) {
        return EssenceNativeChannels.nativeChannelTypeId(cellTag);
    }

    @Override
    public void drawOverlay(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        super.drawOverlay(context, widgetTheme);
        if (PocketGhostRequest.drawsGhostMask(ghost, ghostAttr) && stock <= 0) {
            GuiDraw.drawRect(1, 1, getArea().w() - 2, getArea().h() - 2, GHOST_MASK);
        }
        if (owner != null) owner.editor.overlay(this, getArea().w(), getArea().h());
    }
}

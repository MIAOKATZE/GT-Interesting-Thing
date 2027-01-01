// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.gui.vm;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;

import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.core.mixins.early.minecraft.GuiScreenAccessor;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtit.trade.NekoPageEntry;
import com.miaokatze.gtit.trade.NekoPageRegistry;
import com.miaokatze.gtit.trade.NekoPageSource;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.MetaTileEntityIDs;

/** Prime the native inventory renderers on separate frames. Never retain stacks, textures or GL objects. */
@SideOnly(Side.CLIENT)
final class PresetIconPreparation {

    private static final int CONTROLLER = 1;
    private static final int DRIVE = 2;
    private static final int OUTPUT_BUS = 4;
    private static final int ALL = CONTROLLER | DRIVE | OUTPUT_BUS;
    private static int prepared;
    private static boolean listening;
    private int frames;

    static void attach(ButtonWidget<?> selector, IDrawable label, BooleanSupplier inPreset) {
        if (prepared == ALL) {
            selector.overlay(label);
            return;
        }
        PresetIconPreparation work = new PresetIconPreparation();
        selector.overlay((context, x, y, width, height, theme) -> {
            label.draw(context, x, y, width, height, theme);
            if (inPreset.getAsBoolean() || work.done((int) context.getCurrentDrawingZ())) selector.overlay(label);
        });
    }

    private boolean done(int z) {
        if (++frames < 12 || frames % 4 != 0) return false;
        if (!listening && Minecraft.getMinecraft()
            .getResourceManager() instanceof IReloadableResourceManager manager) {
            manager.registerReloadListener(unused -> prepared = 0);
            listening = true;
        }
        for (NekoPageEntry page : NekoPageRegistry.getAllPages()) {
            int type = eligible(page);
            if (type == 0 || (prepared & type) != 0) continue;
            prepared |= type;
            long start = System.nanoTime();
            ItemStack icon = NekoPageRegistry.getPageIcon(page.getId());
            if (icon != null && !icon.hasTagCompound()
                && icon.getItemDamage() == page.getIconMeta()
                && page.getIconItem()
                    .equals(Item.itemRegistry.getNameForObject(icon.getItem()))) {
                IItemRenderer renderer = MinecraftForgeClient
                    .getItemRenderer(icon, IItemRenderer.ItemRenderType.INVENTORY);
                if (type == OUTPUT_BUS ? renderer == null
                    : renderer != null && "appeng.client.render.ItemRenderer".equals(
                        renderer.getClass()
                            .getName())) {
                    drawClipped(icon, z);
                    LogManager.getLogger("gtit")
                        .info(
                            "[NekoVM] Prepared category icon {}:{} frame={} ms={}",
                            page.getIconItem(),
                            page.getIconMeta(),
                            frames,
                            (System.nanoTime() - start) / 1_000_000.0);
                }
            }
            return prepared == ALL || frames >= 20;
        }
        return true;
    }

    static int eligible(NekoPageEntry page) {
        if (page.getSource() != NekoPageSource.PRESET || !page.isPresetBuiltin()
            || page.getIconNbt() != null && !page.getIconNbt()
                .isEmpty())
            return 0;
        String id = page.getIconItem();
        if ("gregtech:gt.blockmachines".equals(id) && page.getIconMeta() == MetaTileEntityIDs.OUTPUT_BUS_ME.ID)
            return OUTPUT_BUS;
        if (page.getIconMeta() != 0) return 0;
        if ("appliedenergistics2:tile.BlockController".equals(id)) return CONTROLLER;
        if ("appliedenergistics2:tile.BlockDrive".equals(id)) return DRIVE;
        return 0;
    }

    private static void drawClipped(ItemStack icon, int z) {
        RenderItem renderer = GuiScreenAccessor.getItemRender();
        float level = renderer.zLevel;
        int depth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(0, 0, 0, 0);
            GuiDraw.drawItem(icon, 0, 0, 16, 16, z);
        } finally {
            renderer.zLevel = level;
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            for (int i = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH); i > depth; i--) GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
}

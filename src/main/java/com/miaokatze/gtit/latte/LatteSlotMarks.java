// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static com.miaokatze.gtit.latte.LattePack.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.util.IIcon;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.common.api.enums.GTITItemList;
import com.miaokatze.miaokatzecore.client.render.GlScope;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Empty equipment slots use the active resource pack's item atlas, including after a texture reload. */
@SideOnly(Side.CLIENT)
final class LatteSlotMarks {

    private static final Gui GUI = new Gui();

    private LatteSlotMarks() {}

    /** Left and top are the upper-left pixel of the 16 x 16 interior. The slot owns its rim and hover. */
    static void draw(int index, int left, int top, boolean light) {
        boolean armor = index >= BOOTS && index <= HEAD;
        boolean charm = isCharmSlot(index);
        IIcon icon = armor ? ItemArmor.func_94602_b(HEAD - index) : itemIcon(charm ? CHARM : index);
        if (icon == null) return;

        try (GlScope ignored = new GlScope()) {
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // Lift dark atlas marks off the navy well, preserving the resource pack's outline and alpha.
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, light ? GL11.GL_MODULATE : GL11.GL_ADD);
            if (light) GL11.glColor4f(.65F, .50F, .42F, armor ? .64F : charm ? .37F : .55F);
            else if (armor) GL11.glColor4f(.48F, .65F, .78F, .76F);
            else GL11.glColor4f(.19F, .29F, .42F, charm ? .30F : .45F);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(TextureMap.locationItemsTexture);
            GUI.drawTexturedModelRectFromIcon(left, top, icon, 16, 16);
        }
    }

    private static IIcon itemIcon(int index) {
        Item item = switch (index) {
            case CHARM -> GTITItemList.LatteBell.hasBeenSet() ? GTITItemList.LatteBell.getItem() : null;
            case OFFHAND -> GTITItemList.LatteShield.hasBeenSet() ? GTITItemList.LatteShield.getItem() : null;
            case MELEE -> Items.iron_sword;
            case RANGED -> Items.bow;
            case AMMO -> Items.arrow;
            case BAG -> LatteSupply.item(LatteSupply.Kind.PACK);
            default -> null;
        };
        return item == null ? null : item.getIconFromDamage(0);
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.common.machine.v2;

import net.minecraft.util.StatCollector;

import com.cubefury.vendingmachine.blocks.MTEVendingUplinkHatch;
import com.miaokatze.gtit.register.BlockRegistrar;
import com.miaokatze.gtit.register.TextureManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.Dyes;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.render.TextureFactory;

/** Dedicated Neko ME uplink; networking, inventories and NBT remain owned by the original VM implementation. */
public final class MTENekoVendingUplinkHatch extends MTEVendingUplinkHatch {

    private ITexture[][] nekoInventoryTextures;

    public MTENekoVendingUplinkHatch(int id, String name, String regionalName) {
        super(id, name, regionalName);
    }

    private MTENekoVendingUplinkHatch(MTENekoVendingUplinkHatch prototype) {
        super(prototype);
    }

    @Override
    public String[] getDescription() {
        return new String[] { StatCollector.translateToLocal("gtit.machine.neko_vending_uplink_hatch.tooltip.0"),
            StatCollector.translateToLocal("gtit.machine.neko_vending_uplink_hatch.tooltip.1") };
    }

    @Override
    public ITexture getCasingTexture() {
        return Textures.BlockIcons.getCasingTextureForId(BlockRegistrar.nekoVendingCasing.getTextureIndex(0));
    }

    @Override
    public ITexture[] getTexturesActive(ITexture casing) {
        return new ITexture[] { casing, TextureManager.NEKO_UPLINK_ON };
    }

    @Override
    public ITexture[] getTexturesInactive(ITexture casing) {
        return new ITexture[] { casing, TextureManager.NEKO_UPLINK_OFF };
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ITexture[][] getInventoryTextures() {
        if (nekoInventoryTextures == null) {
            // Inventory has no block neighbours: use the standalone wood, never a world-coordinate CTM texture.
            ITexture wood = TextureFactory.of(
                TextureManager.NEKO_VENDING_CASING_BOTTOM,
                TextureManager.NEKO_VENDING_CASING_TOP,
                TextureManager.NEKO_VENDING_CASING_SIDE,
                Dyes._NULL.getRGBA());
            ITexture[] casing = { wood };
            nekoInventoryTextures = new ITexture[][] { casing, casing, casing, casing, getTexturesActive(wood),
                casing };
        }
        return nekoInventoryTextures;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tileEntity) {
        return new MTENekoVendingUplinkHatch(this);
    }
}

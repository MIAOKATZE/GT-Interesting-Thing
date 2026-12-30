// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtit.client.latte.LatteClient;
import com.miaokatze.gtit.common.util.AuthoredTooltips;
import com.miaokatze.gtit.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class CatBox extends Block {

    @SideOnly(Side.CLIENT)
    private IIcon lid;
    @SideOnly(Side.CLIENT)
    private IIcon paper;

    @SideOnly(Side.CLIENT)
    public static int renderId;

    @SideOnly(Side.CLIENT)
    public IIcon paper() {
        return paper;
    }

    public CatBox() {
        // Vanilla furnaces treat every Material.wood block as fuel.
        super(new Material(MapColor.woodColor));
        setHarvestLevel("axe", 0);
        setBlockName("latte_box");
        setBlockTextureName("gtit:latte/box");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setHardness(1.5F);
        setBlockBounds(.0625F, 0, .0625F, .9375F, .8125F, .9375F);
        setLightOpacity(0);
        setStepSound(soundTypeWood);
    }

    @Override
    public boolean isOpaqueCube() {
        return false;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderType() {
        return renderId;
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase by, ItemStack stack) {
        // Both ends carry the same seal. Store only the axis of the fold, never an owner.
        world.setBlockMetadataWithNotify(x, y, z, MathHelper.floor_double(by.rotationYaw / 90D + .5D) & 1, 2);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister icons) {
        super.registerBlockIcons(icons);
        lid = icons.registerIcon("gtit:latte/lid");
        paper = icons.registerIcon("gtit:latte/materials");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return side == 1 ? lid : blockIcon;
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float u, float v,
        float w) {
        if (!world.isRemote && player instanceof EntityPlayerMP human
            && !(player instanceof FakePlayer)
            && world.getBlock(x, y, z) == this
            && player.isEntityAlive()
            && player.canPlayerEdit(x, y, z, side, player.getHeldItem())) {
            LatteService.adopt(human, x, y, z);
        }
        return true;
    }

    public static final class Parcel extends ItemBlock {

        public Parcel(Block block) {
            super(block);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public int getSpriteNumber() {
            return 1;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void registerIcons(IIconRegister icons) {
            itemIcon = icons.registerIcon("gtit:latte/latte_box");
        }

        @Override
        @SideOnly(Side.CLIENT)
        public IIcon getIconFromDamage(int meta) {
            return itemIcon;
        }

        @Override
        @SideOnly(Side.CLIENT)
        @SuppressWarnings("unchecked")
        public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
            AuthoredTooltips.append(stack, tooltip, "gtit:latte_box", (binding, page) -> {
                if ("handbook".equals(binding))
                    page.line(StatCollector.translateToLocalFormatted("gtit.latte.box_key", LatteClient.binding()));
            });
        }
    }
}

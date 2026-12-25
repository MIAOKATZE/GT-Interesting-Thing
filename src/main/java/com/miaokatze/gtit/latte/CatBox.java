// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.latte;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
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

    public CatBox() {
        super(Material.wood);
        setBlockName("latte_box");
        setBlockTextureName("gtit:latte/box");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setHardness(1.5F);
        setStepSound(soundTypeWood);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister icons) {
        super.registerBlockIcons(icons);
        lid = icons.registerIcon("gtit:latte/lid");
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
        @SuppressWarnings("unchecked")
        public void addInformation(ItemStack stack, EntityPlayer player, List tooltip, boolean advanced) {
            AuthoredTooltips.append(stack, tooltip, "gtit:latte_box", (binding, page) -> {
                if ("handbook".equals(binding))
                    page.line(StatCollector.translateToLocalFormatted("gtit.latte.box_key", LatteClient.binding()));
            });
        }
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The only custom masonry in the court. No tile entities, ticking, hidden inventory or projector. */
public final class BattlefieldMarker extends Block {

    static final int PAW = 0;
    static final int LANTERN = 1;
    static final int PAW_FLUSH = 2;

    static boolean isPaw(int metadata) {
        return metadata == PAW || metadata == PAW_FLUSH;
    }

    @SideOnly(Side.CLIENT)
    private IIcon lamp;

    public BattlefieldMarker() {
        super(Material.rock);
        setBlockName("latte_bogu");
        setBlockTextureName("gtit:latte/altar");
        setLightLevel(1);
        setHardness(1.4F);
        setResistance(20);
        setStepSound(soundTypeStone);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister registry) {
        super.registerBlockIcons(registry);
        lamp = registry.registerIcon("gtit:latte/lantern");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        return metadata == LANTERN ? lamp : blockIcon;
    }

    @Override
    public float getBlockHardness(World world, int x, int y, int z) {
        return isPaw(world.getBlockMetadata(x, y, z)) ? -1 : super.getBlockHardness(world, x, y, z);
    }

    @Override
    public float getExplosionResistance(net.minecraft.entity.Entity entity, World world, int x, int y, int z,
        double explosionX, double explosionY, double explosionZ) {
        return isPaw(world.getBlockMetadata(x, y, z)) ? 6000000
            : super.getExplosionResistance(entity, world, x, y, z, explosionX, explosionY, explosionZ);
    }

    @Override
    public int quantityDropped(Random random) {
        return 0;
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float u, float v,
        float w) {
        if (!isPaw(world.getBlockMetadata(x, y, z))) return false;
        if (!world.isRemote && player instanceof EntityPlayerMP human) LatteService.say(human, "offline");
        return true;
    }
}

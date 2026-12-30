// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import com.gtnewhorizon.gtnhlib.client.renderer.TessellatorManager;
import com.miaokatze.gtit.latte.CatBox;
import com.miaokatze.gtit.latte.LattePose;

import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import cpw.mods.fml.client.registry.RenderingRegistry;

/** Bake just the closed paper from the first world pose into the chunk mesh. No ticking tile or GL calls. */
final class LatteCarton implements ISimpleBlockRenderingHandler {

    private static volatile float[] closed = new float[0];

    LatteCarton() {
        CatBox.renderId = RenderingRegistry.getNextAvailableRenderId();
    }

    static void bake(LatteRig rig) {
        closed = rig == null ? new float[0] : mesh(rig);
    }

    static float[] mesh(LatteRig rig) {
        LatteMotion pose = new LatteMotion(rig);
        pose.update(rig, LattePose.EMERGE, 0, 0, 0, 0, 0, false);
        boolean[] paper = new boolean[rig.bones.length];
        int size = 0;
        for (int i = 0; i < paper.length; i++) {
            LatteRig.Bone bone = rig.bones[i];
            paper[i] = pose.visible[i] && (bone.mask == LatteMotion.PARCEL || bone.parent >= 0 && paper[bone.parent]);
            if (paper[i]) size += bone.mesh.length;
        }
        float scale = LatteRig.openingHeight(0) / rig.height;
        float[] out = new float[size];
        float[] m = pose.transforms;
        int p = 0;
        for (int i = 0; i < paper.length; i++) {
            if (!paper[i]) continue;
            float[] data = rig.bones[i].mesh;
            int o = i * 12;
            for (int f = 0; f < data.length; f += LatteRig.FACE) {
                // Three per-face values followed by four XYZ/UV vertices, as in the live renderer.
                // The closed faces have only the shared uniform scale, with hinge angles at rest.
                out[p++] = data[f];
                out[p++] = data[f + 1];
                out[p++] = data[f + 2];
                for (int j = f + LatteRig.FACE - 5; j > f; j -= 5) {
                    float x = data[j], y = data[j + 1], z = data[j + 2];
                    for (int a = o; a < o + 12; a += 4) {
                        out[p++] = scale * (m[a] * x + m[a + 1] * y + m[a + 2] * z + m[a + 3]);
                    }
                    out[p++] = data[j + 3] * 16;
                    out[p++] = data[j + 4] * 16;
                }
            }
        }
        return out;
    }

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int id,
        RenderBlocks renderer) {
        float[] q = closed;
        if (q.length == 0) return renderer.renderStandardBlock(block, x, y, z);
        boolean turn = (world.getBlockMetadata(x, y, z) & 1) != 0;
        boolean damage = renderer.hasOverrideBlockTexture();
        IIcon icon = damage ? renderer.overrideBlockTexture : ((CatBox) block).paper();
        Tessellator tess = TessellatorManager.get();
        tess.setBrightness(block.getMixedBrightnessForBlock(world, x, y, z));
        for (int f = 0; f < q.length; f += LatteRig.FACE) {
            float shade = .83F + .18F * q[f + 1] + .09F * (turn ? q[f] + q[f + 2] : q[f + 2] - q[f]);
            int grey = Math.min(255, (int) (255 * shade));
            tess.setColorOpaque(grey, grey, grey);
            for (int j = f + 3; j < f + LatteRig.FACE; j += 5) {
                float dx = turn ? -q[j + 2] : q[j];
                float dz = turn ? q[j] : q[j + 2];
                float u = damage ? 8 + (Math.abs(q[f]) > .5F ? q[j + 2] : q[j]) * 16 : q[j + 3];
                float v = damage ? 16 - (Math.abs(q[f + 1]) > .5F ? 8 + q[j + 2] * 16 : q[j + 1] * 16) : q[j + 4];
                tess.addVertexWithUV(
                    x + .5 + dx,
                    y + (double) q[j + 1],
                    z + .5 + dz,
                    icon.getInterpolatedU(u),
                    icon.getInterpolatedV(v));
            }
        }
        return true;
    }

    @Override
    public boolean shouldRender3DInInventory(int id) {
        return false;
    }

    @Override
    public void renderInventoryBlock(Block block, int meta, int id, RenderBlocks renderer) {
        // Parcel uses its own item sprite.
    }

    @Override
    public int getRenderId() {
        return CatBox.renderId;
    }
}

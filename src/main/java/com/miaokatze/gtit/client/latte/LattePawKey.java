// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import java.io.IOException;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

/** One switch, cap and five paw pads, first beside the sleeve and then in the palm. */
final class LattePawKey {

    static final float GRASP = .24F;
    private static final double SIN = Math.sin(Math.toRadians(23)), COS = Math.cos(Math.toRadians(23));
    private static final double UP = Math.sin(Math.toRadians(41)), FRONT = Math.cos(Math.toRadians(41));
    private static final double SCALE = .337, HEIGHT = .72;
    private final float[] vertices;
    private final int[] colors;
    private final int cap;
    private int faces;

    LattePawKey(LatteRig rig) throws IOException {
        for (LatteRig.Bone bone : rig.bones) {
            if (bone.modifier != LatteRig.Bone.LETTER || bone.parent < 0) continue;
            float[] base = rig.bones[bone.parent].mesh;
            colors = new int[(base.length + bone.mesh.length) / LatteRig.FACE];
            vertices = new float[colors.length * 12];
            bake(base, -1);
            cap = faces;
            bake(bone.mesh, bone.keyTop.emblem);
            if (cap == 0 || faces == cap || bone.keyTop.emblem >= bone.mesh.length)
                throw new IOException("Incomplete paw key");
            return;
        }
        throw new IOException("No printable key");
    }

    // The original rings run from the foot to the lip, then inwards across the dish. Keep their order
    // and only the faces visible from above, so the button can never write into a container's depth buffer.
    private void bake(float[] mesh, int emblem) {
        for (int i = 0; i < mesh.length; i += LatteRig.FACE) {
            double nx = mesh[i], ny = mesh[i + 1], nz = mesh[i + 2];
            boolean pad = emblem >= 0 && i >= emblem;
            if (pad) {
                ny /= 3;
                double normal = Math.sqrt(nx * nx + ny * ny + nz * nz);
                nx /= normal;
                ny /= normal;
                nz /= normal;
            }
            if (UP * ny / HEIGHT + FRONT * (SIN * nx + COS * nz) <= 0) continue;
            double light = Math.min(1, Math.max(0, .84 * ny + .47 * nz - .33 * nx));
            int color = pad ? light > .94 ? 0xffb3ad : light > .64 ? 0xf78289 : 0xc64e61
                : emblem < 0 ? 0x753c2f
                    : mesh[i + 4] < 14.5 ? 0xac5132 : ny < .45 ? 0xf5ae62 : ny < .87 ? 0xffdf9c : 0xfff6dc;
            double value = .70 + .30 * light;
            colors[faces] = (int) ((color >> 16) * value) << 16 | (int) ((color >> 8 & 255) * value) << 8
                | (int) ((color & 255) * value);
            int offset = faces++ * 12;
            for (int j = i + 3; j < i + LatteRig.FACE; j += 5) {
                double x = mesh[j], y = mesh[j + 1], z = mesh[j + 2];
                if (pad) {
                    // Enlarge the shallow relief in the sloping key plane so all toes read at GUI scale one.
                    x *= 1.5;
                    y = 33 + (y + .166 * z - 31.7) * 4.5;
                    z = (z - 4) * 1.45;
                    y -= .166 * z;
                }
                double depth = SIN * x + COS * z;
                vertices[offset++] = (float) (10 + SCALE * (COS * x - SIN * z));
                vertices[offset++] = (float) (13.2 + SCALE * (UP * depth - FRONT * y * HEIGHT));
                vertices[offset++] = (float) (SCALE * (FRONT * depth + UP * y * HEIGHT));
            }
        }
    }

    /** The model's palm transform carries the grip, scale and tilt of the cap. Depth lets both cuffs overlap it. */
    void held(LatteRig rig, LatteMotion motion) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator out = Tessellator.instance;
        out.startDrawingQuads();
        float[] m = motion.transforms, pivot = rig.bones[rig.palm].rest;
        int j = rig.palm * 12;
        for (int i = 0, p = 0; i < faces; i++) {
            out.setColorOpaque_I(colors[i]);
            for (int n = 0; n < 4; n++, p += 3) {
                out.addVertex(heldPoint(m, j, pivot, p), heldPoint(m, j + 4, pivot, p), heldPoint(m, j + 8, pivot, p));
            }
        }
        out.draw();
    }

    double heldPoint(float[] m, int row, float[] pivot, int p) {
        double x = pivot[0] + (vertices[p] - 10) / 20D;
        double y = pivot[1] + (10 - vertices[p + 1]) / 20D;
        double z = pivot[2] + (vertices[p + 2] - 3) / 20D;
        return m[row] * x + m[row + 1] * y + m[row + 2] * z + m[row + 3];
    }

    void draw(double x, double y, double size, boolean hot, boolean pressed) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            Tessellator out = Tessellator.instance;
            out.startDrawingQuads();
            double scale = size / 20D;
            double travel = SCALE * HEIGHT * (pressed ? -7.65 : hot ? 3.5 : 0);
            for (int i = 0, p = 0; i < faces; i++) {
                double lift = i < cap ? 0 : travel;
                out.setColorOpaque_I(colors[i]);
                for (int n = 0; n < 4; n++) {
                    out.addVertex(
                        x + vertices[p++] * scale,
                        y + (vertices[p++] - lift * FRONT) * scale,
                        (vertices[p++] + lift * UP) * scale);
                }
            }
            out.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }
}

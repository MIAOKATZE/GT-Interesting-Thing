// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LattePose;

/** Depth-tested gold seal at the impact site. Its geometry also works with post-processing turned off. */
final class LatteSeal {

    private static final double STEP = Math.PI / 48;
    private static final int GOLD = 0xffb648, LIGHT = 0xffedb0, MINT = 0x53e3ed;

    private LatteSeal() {}

    static void world(float tick, double x, double y, double z, boolean full) {
        double landing = tick - LattePose.RESCUE_LAND;
        double left = LattePose.RESCUE_STAND - tick;
        if (!full && landing > 16) return;
        GL11.glPushAttrib(LatteTotem.STATE);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y + .021, z);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            Tessellator out = Tessellator.instance;
            out.startDrawingQuads();
            out.setBrightness(0xf000f0);
            double arrival = LatteTotem.ease(tick / LattePose.RESCUE_LAND);
            double pulse = 1 - LatteTotem.ease(landing / 14);
            double bloom = LatteTotem.ease(left / 13) * (1 - pulse);
            double radius = .60 + .53 * arrival + .10 * pulse + .24 * bloom;
            double spin = .027 * tick + .40 * pulse + bloom * .67;
            if (full) {
                ring(out, radius, .18, GOLD, (int) (48 + 50 * pulse));
                ring(out, radius - .13, .022, MINT, 149);
                ring(out, radius + .07, .016, GOLD, 182);
                if (landing >= 0 && pulse > 0) {
                    double sweep = radius + 2.85 * (1 - pulse);
                    ring(out, sweep, .055, LIGHT, (int) (206 * pulse));
                    ring(out, sweep * .94, .16, MINT, (int) (72 * pulse));
                }
                for (int i = 0; i < 32; i++) {
                    double a = i * STEP * 3 + spin;
                    boolean point = i % 4 == 0;
                    double f = point ? .21 : .075;
                    out.setColorRGBA_I(point ? LIGHT : GOLD, point ? 247 : 187);
                    quad(out, a, radius - f, radius + f * .12, point ? .035 : .015);
                    if (point) jewel(out, a, radius, i / 4, tick, pulse, bloom);
                }
                if (pulse + bloom > 0) {
                    for (int i = 0; i < 40; i++) {
                        double a = (i + .43 * spin) * 2.39996323;
                        double r = radius * (.78 + i % 9 * .063);
                        double high = (1.8 + i % 5 * .73) * pulse * pulse + bloom * .88;
                        double base = (i % 7 * .035 + .11) * Math.max(0, landing) * pulse;
                        // Keep the near curtain translucent. The strong shafts belong behind her silhouette.
                        double light = x * Math.sin(a) + z * Math.cos(a) < 0 ? .36 : .94;
                        int alpha = (int) ((28 + i % 4 * 22) * (pulse + bloom) * light);
                        column(out, a, r, base, high, i % 3 == 0 ? .095 : .026, alpha, i % 4 == 1 ? MINT : GOLD);
                    }
                }
            }
            ring(out, radius, full ? .034 : .024, LIGHT, full ? 226 : (int) (108 * pulse));
            out.draw();
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void ring(Tessellator out, double radius, double width, int color, int alpha) {
        out.setColorRGBA_I(color, alpha);
        for (int i = 0; i < 96; i++) quad(out, (i + .5) * STEP, radius - width, radius, STEP * .5);
    }

    private static void quad(Tessellator out, double angle, double inner, double outer, double half) {
        double ax = Math.sin(angle - half), az = Math.cos(angle - half);
        double bx = Math.sin(angle + half), bz = Math.cos(angle + half);
        out.addVertex(ax * inner, 0, az * inner);
        out.addVertex(ax * outer, 0, az * outer);
        out.addVertex(bx * outer, 0, bz * outer);
        out.addVertex(bx * inner, 0, bz * inner);
    }

    private static void column(Tessellator out, double a, double r, double y, double h, double w, int alpha,
        int color) {
        double x = Math.sin(a), z = Math.cos(a);
        out.setColorRGBA_I(color, alpha);
        out.addVertex(x * r - z * w, y, z * r + x * w);
        out.addVertex(x * r + z * w, y, z * r - x * w);
        out.setColorRGBA_I(color, 0);
        out.addVertex(x * r + z * w * .4, y + h, z * r - x * w * .4);
        out.addVertex(x * r - z * w * .4, y + h, z * r + x * w * .4);
    }

    private static void jewel(Tessellator out, double a, double r, int i, double tick, double pulse, double bloom) {
        double x = Math.sin(a), z = Math.cos(a);
        double y = .15 + .07 * Math.cos(tick * .11 + i) + pulse * .54 + bloom * .32;
        out.setColorRGBA_I(i % 3 == 1 ? MINT : LIGHT, 219);
        out.addVertex(x * r, y - .086, z * r);
        out.addVertex(x * r - .038 * z, y, z * r + .038 * x);
        out.addVertex(x * r, y + .086, z * r);
        out.addVertex(x * r + .038 * z, y, z * r - .038 * x);
    }
}

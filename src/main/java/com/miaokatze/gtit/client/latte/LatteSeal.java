// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtit.latte.LattePose;

/** Depth-tested gold seal at the impact site. Its geometry also works with post-processing turned off. */
final class LatteSeal {

    private static final double STEP = Math.PI / 48;
    private static final int GOLD = 0xffb648, LIGHT = 0xffedb0, MINT = 0x53e3ed;

    private LatteSeal() {}

    static void world(float tick, double x, double y, double z, boolean full, int style, boolean sheltered) {
        double landing = tick - LattePose.RESCUE_LAND;
        double left = LattePose.RESCUE_STAND - tick;
        if (tick < 0 || left <= 0 || !full && landing > 16) return;
        int accent = style == 0 ? 0xff9577 : style == 2 ? MINT : 0xffcf70;
        double fade = LatteTotem.ease(left / 7);
        int density = net.minecraft.client.Minecraft.getMinecraft().gameSettings.particleSetting;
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
            double radius = (.60 + .53 * arrival + .10 * pulse + .24 * bloom) * (style == 0 ? .82 : 1);
            double spin = (style == 2 ? .016 : .033) * tick + .40 * pulse + bloom * .67;
            if (full) {
                ring(out, radius, .14, GOLD, (int) (fade * (25 + 55 * pulse)));
                ring(out, radius - .13, .022, accent, (int) (122 * fade));
                ring(out, radius + .07, .016, GOLD, (int) (148 * fade));
                if (landing >= 0 && pulse > 0) {
                    double sweep = radius + 2.85 * (1 - pulse);
                    ring(out, sweep, .055, LIGHT, (int) (206 * pulse));
                    ring(out, sweep * .94, .13, accent, (int) (61 * pulse));
                }
                for (int i = 0; i < 32; i++) {
                    double a = i * STEP * 3 + spin;
                    boolean point = i % 4 == 0;
                    double f = point ? .21 : .075;
                    out.setColorRGBA_I(point ? LIGHT : GOLD, (int) ((point ? 225 : 135) * fade));
                    quad(out, a, radius - f, radius + f * .12, point ? .035 : .015);
                    if (point && density != 2) {
                        double lift = .08 + pulse * (sheltered ? .17 : .34) + bloom * .21;
                        double height = lift + .045 * Math.cos(tick * .22 + i);
                        if (style == 0) paw(out, a, radius, height, fade);
                        else jewel(out, a, radius, i / 4, height, fade, accent, style == 2);
                    }
                }
                if (pulse + bloom > 0 && density < 2) {
                    for (int i = 0; i < (density == 0 ? 24 : 12); i++) {
                        double a = (i + .43 * spin) * 2.39996323;
                        double r = radius * (.78 + i % 9 * .063);
                        double high = (.75 + i % 5 * .46) * pulse * pulse + bloom * .65;
                        if (sheltered) high = Math.min(.58, high);
                        double base = (i % 7 * .035 + .11) * Math.max(0, landing) * pulse;
                        // Keep the near curtain translucent. The strong shafts belong behind her silhouette.
                        double light = x * Math.sin(a) + z * Math.cos(a) < 0 ? .20 : .78;
                        int alpha = (int) ((28 + i % 4 * 22) * (pulse + bloom) * light);
                        column(out, a, r, base, high, i % 3 == 0 ? .095 : .026, alpha, i % 4 == 1 ? accent : GOLD);
                    }
                }
            }
            ring(out, radius, full ? .034 : .024, LIGHT, full ? (int) (193 * fade) : (int) (94 * pulse));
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

    private static void jewel(Tessellator out, double a, double r, int i, double y, double fade, int accent,
        boolean crest) {
        double x = Math.sin(a), z = Math.cos(a);
        double w = crest ? .080 : .039;
        out.setColorRGBA_I(i % 3 == 1 ? accent : LIGHT, (int) (194 * fade));
        out.addVertex(x * r, crest ? y + .022 : y - .074, z * r);
        out.addVertex(x * r - w * z, y - .02, z * r + w * x);
        out.addVertex(x * r, y + .078, z * r);
        out.addVertex(x * r + w * z, y - .02, z * r - w * x);
    }

    private static void paw(Tessellator out, double a, double r, double y, double fade) {
        double x = Math.sin(a), z = Math.cos(a);
        out.setColorRGBA_I(LIGHT, (int) (192 * fade));
        for (int i = -2; i <= 2; i++) {
            double u = i == 0 ? 0 : (i - Math.copySign(.5, i)) * .043;
            double cx = x * r + z * u, cz = z * r - x * u;
            double cy = y + (i == 0 ? 0 : Math.abs(i) == 1 ? .067 : .046);
            double w = i == 0 ? .046 : .014;
            out.addVertex(cx - w * z, cy - w * .72, cz + w * x);
            out.addVertex(cx + w * z, cy - w * .72, cz - w * x);
            out.addVertex(cx + w * z, cy + w * .72, cz - w * x);
            out.addVertex(cx - w * z, cy + w * .72, cz + w * x);
        }
    }
}

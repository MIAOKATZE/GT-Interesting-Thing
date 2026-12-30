// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.miaokatze.miaokatzecore.client.miaovisonlite.MiaoVisonLiteRenderScope;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Untextured accents in the shared 128px canvas. The incoming transform also handles mirrored views. */
@SideOnly(Side.CLIENT)
final class LatteCursorEffects {

    private static final int CARAMEL = 0xA55134, GOLD = 0xFFBE55;
    private static final int CREAM = 0xFFF6CA, WHITE = 0xFFFCEB;
    private static final LatteCursorEffects PAINTER = new LatteCursorEffects((x, y, rgb, alpha) -> {
        Tessellator out = Tessellator.instance;
        out.setColorRGBA_I(rgb, alpha);
        out.addVertex(x, y, 0);
    });

    @FunctionalInterface
    interface Vertex {

        void add(double x, double y, int rgb, int alpha);
    }

    private final Vertex vertex;

    LatteCursorEffects(Vertex vertex) {
        this.vertex = vertex;
    }

    static void draw(int row, float phase, boolean glow, boolean quiet, boolean front, boolean impact, LatteToy toy) {
        if (!active(row, phase, quiet, front, impact)) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            Tessellator out = Tessellator.instance;
            out.startDrawingQuads();
            PAINTER.paint(row, phase, glow, quiet, front, toy);
            out.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }

    static boolean active(int row, float phase, boolean quiet, boolean front, boolean impact) {
        if (!(phase > 0 && phase < 1)) return false;
        if (row == LatteGesture.ROLL) return !front && !quiet;
        if (!impact) return false;
        if (LatteGesture.keyboard(row)) return front && !quiet && phase >= LatteGesture.CONTACT && phase < 4F / 7;
        return LatteGesture.paw(row) && phase >= LatteGesture.CONTACT && phase < 6F / 7;
    }

    void paint(int row, float phase, boolean glow, boolean quiet, boolean front, LatteToy toy) {
        if (LatteGesture.keyboard(row)) {
            double t = (phase - LatteGesture.CONTACT) * 3.5;
            double travel = 7 * (1 - (1 - t) * (1 - t));
            for (int side = -1; side <= 1; side += 2) {
                for (int i = -1; i <= 1; i++) {
                    double x = 64 + side * (modelEdge(row) + travel - 2 * abs(i));
                    double y = 99 + i * (8 + travel / 2);
                    double end = x + side * (i == 0 ? 8 : 5);
                    streak(x, y, end, y + i * 4, 3, WHITE, 1 - t);
                    streak(x, y, end, y + i * 4, 1.5, glow ? GOLD : CARAMEL, 1 - t);
                }
            }
            return;
        }
        if (row == LatteGesture.ROLL) {
            roll(phase, glow);
            return;
        }
        double t = (phase * 7.0 - 2) / 4;
        double strength = (1 - t) * (1 - t);
        boolean both = row == LatteGesture.BOTH || row == LatteGesture.FLANKS;
        if (both || !LatteGesture.right(row)) contact(-1, row, strength, glow, quiet, front, toy);
        if (both || LatteGesture.right(row)) contact(1, row, strength, glow, quiet, front, toy);
    }

    private static double modelEdge(int row) {
        return switch (row) {
            case LatteGesture.SPACE -> 39;
            case LatteGesture.SHIFT_LEFT, LatteGesture.SHIFT_RIGHT -> 33;
            case LatteGesture.ENTER -> 32;
            default -> 23;
        };
    }

    private void contact(int side, int row, double strength, boolean glow, boolean quiet, boolean front, LatteToy toy) {
        float[] pad = toy == null ? null : toy.pad(side);
        if (pad != null || LatteGesture.flank(row)) {
            double x = pad == null ? 64 + side * 42 : max(16, min(112, pad[0]));
            double y = pad == null ? 81 : max(16, min(119, pad[1]));
            pat(x, y, side, strength, glow, quiet, front);
            return;
        }
        double x = 64 + side * 26, y = 77;
        double spread = 1 - strength;
        double radius = 13 + spread * (quiet ? 2 : 16);
        double ratio = .79;
        double width = 1.25 + 1.25 * strength;
        if (!front) {
            if (glow && !quiet) arc(x, y, radius, ratio, 0, PI * 2, 6, GOLD, strength * .25);
            arc(x, y, radius + 1, ratio, 0, PI * 2, width + 1, CARAMEL, strength * .75);
            arc(x, y, radius, ratio, 0, PI * 2, width, CREAM, strength);
            return;
        }
        // Only the outside crescent crosses the silhouette. Leave the centre of the screen clear.
        arc(x, y, radius, ratio, (side < 0 ? PI : 0) - .68, 1.36, width, WHITE, strength);
        if (quiet) return;
        double edge = 64 + side * (40 + 7 * spread);
        for (int i = -1; i <= 1; i++) {
            double len = i == 0 ? 12 : 8;
            double from = edge - side * (i == 0 ? 0 : 1.5);
            double yy = y + i * (7 + 4 * spread);
            streak(from, yy, from + side * len, yy + i * 5, width, i == 0 ? WHITE : GOLD, strength);
        }
        double sx = 64 + side * (43 + 9 * spread), sy = y - 18 - spread * 9;
        sparkle(sx, sy, 3 + 3 * strength, GOLD, strength);
        sparkle(sx, sy, 2 + 2 * strength, WHITE, strength);
    }

    private void pat(double x, double y, int side, double strength, boolean glow, boolean quiet, boolean front) {
        double r = 6 + (1 - strength) * (quiet ? 2 : 7);
        if (!front) {
            if (glow && !quiet) arc(x, y, r, .42, 0, PI * 2, 4, GOLD, strength * .34);
            arc(x, y, r, .42, 0, PI * 2, 2, CREAM, strength);
            return;
        }
        arc(x, y, r, .42, (side < 0 ? PI : 0) - .7, 1.4, 1.7, WHITE, strength);
        if (quiet) return;
        double sx = min(121, max(7, x + side * (8 + r * .7))), sy = max(7, y - 6 - r * .7);
        sparkle(sx, sy, 3 + 2 * strength, GOLD, strength);
        sparkle(sx, sy, 1 + 2 * strength, WHITE, strength);
    }

    private void roll(double phase, boolean glow) {
        // A pair of short cream-coloured flourishes at wheel height, clear of the eyes and paws.
        double strength = .72 + .24 * sin(4 * PI * phase);
        for (int sign = -1; sign <= 1; sign += 2) {
            double y = 91 + sign * 6 * sin(phase * PI * 2);
            double x = 64 + sign * 32;
            streak(x, y + 3, x + sign * 15, y - 1, 2.6, CREAM, strength);
            if (glow) sparkle(x + sign * 18, y - 6, 3.7, GOLD, strength);
        }
    }

    static void accents(LatteCursorSession s) {
        if (s.options.reducedMotion || !s.laser && s.flash == 0
            && s.attention.cheer == 0
            && s.row != 15
            && !s.path.dizzy
            && s.path.land <= 0
            && s.path.sprint < .6
            && s.chest.afterCatch > .43) return;
        try (MiaoVisonLiteRenderScope state = MiaoVisonLiteRenderScope.enter()) {
            state.useProgram(0);
            state.cleanTextureUnits();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glTranslated(s.centerX, s.centerY, 0);
            GL11.glScaled(s.side / 128, s.side / 128, 1);
            GL11.glTranslated(-64, -64, 0);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            Tessellator.instance.startDrawingQuads();
            PAINTER.details(s);
            Tessellator.instance.draw();
        }
    }

    void details(LatteCursorSession s) {
        LatteCursorPath path = s.path;
        if (path.dizzy) {
            double k = path.reactionPhase;
            double fade = smooth(k / .12) * (1 - smooth((k - .76) / .24));
            for (int i = 0; i < 3; i++) {
                double a = k * 3.8 * PI + i * 2 * PI / 3;
                double x = 64 + 34 * cos(a), y = 16 + 6 * sin(a);
                double r = 5 + 2.2 * sin(a);
                sparkle(x, y + 1, r + 1, CARAMEL, fade * .84);
                sparkle(x, y, r, GOLD, fade);
                sparkle(x - .4, y - .6, .54 * r, WHITE, fade);
            }
        } else if (s.attention.cheer > 0) heart(s.attention.cheer, s.look == 2 ? 108 : 21);
        else if (s.row == 15) dream(s.phase);
        if (path.land > 0 || path.sprint > .6) {
            double force = min(1, max(path.land, (path.sprint - .6) * 1.7));
            for (int sign = -1; sign <= 1; sign += 2) {
                if (path.land == 0 && path.vx * sign > 0) continue;
                double offset = 4 * sin(4 * PI * s.phase + sign);
                streak(64 + sign * 27, 106, 64 + sign * (49 + offset), 103, 2.4, WHITE, .84 * force);
                streak(64 + sign * 34, 112, 64 + sign * (54 - offset), 110, 1.7, GOLD, .73 * force);
            }
        }
        if (s.chest.visible && s.chest.afterCatch < .43) {
            double k = s.chest.afterCatch / .43;
            sparkle(101 + 12 * k, 79 - 26 * k, 6 * sin(PI * k), GOLD, 1 - k);
            sparkle(101 + 12 * k, 79 - 26 * k, 3 * sin(PI * k), WHITE, 1 - k);
        }
        if (s.flash > 0) {
            double r = 5 + 4 * s.flash;
            sparkle(s.tipX, s.tipY, r, s.options.glow ? GOLD : CARAMEL, .94 * s.flash);
            sparkle(s.tipX, s.tipY, r * .64, WHITE, s.flash);
        }
        if (s.laser) {
            double x = 64 + (s.pointerX - s.centerX) * 128 / s.side;
            double y = 64 + (s.pointerY - s.centerY) * 128 / s.side;
            double k = 1 + .1 * sin(s.now * 1.7e-8);
            if (s.options.glow) arc(x, y, 4.7 * k, 1, 0, 2 * PI, 6, 0xFF493C, .27);
            arc(x, y, 2.2, 1, 0, 2 * PI, 3.8, 0xEF3446, .98);
            arc(x, y, 1.18, 1, 0, 2 * PI, 2.36, WHITE, 1);
        }
    }

    private void heart(double t, double x) {
        double rise = smooth(t / .24), fade = 1 - smooth((t - .56) / .44);
        double y = 26 + 7 * (1 - rise) - t * 13;
        double u = (1.9 + .39 * sin(PI * rise)) * (.58 + .42 * rise);
        double a = rise * fade;
        for (int i = 0; i < 2; ++i) {
            double edge = i == 0 ? 1.25 : 0;
            int c = i == 0 ? WHITE : 0xE66263;
            for (int sign = -1; sign <= 1; sign += 2) {
                strip(x + sign * 1.5 * u, y - 3 * u - edge, y - 2 * u, u + edge, u + edge, c, a);
            }
            strip(x, y - 2 * u - edge, y, 3.5 * u + edge, 3.5 * u + edge, c, a);
            for (int j = 0; j < 3; j++) {
                double r = (2.5 - j) * u + edge;
                strip(x, y + j * u, y + (j + 1) * u + edge, r, r, c, a);
            }
        }
        strip(x - 1.5 * u, y - 2 * u, y - u, .54 * u, .54 * u, 0xFFDCBB, a);
        sparkle(x + 10, y - 5, 2.7, CREAM, a);
    }

    private void dream(double phase) {
        double t = phase * 1.58;
        t -= floor(t);
        double x = 99 + 13 * t, y = 46 - 26 * t;
        double r = 3.2 + 2.8 * t, a = .8 * sin(t * PI);
        strip(x, y - r, y - r + 2, r, r, WHITE, a);
        strip(x, y + r - 2, y + r, r, r, WHITE, a);
        for (int i = 0; i < 4; i++) {
            double v = (i - 1.5) * r * .45;
            strip(x - v, y + v - 1, y + v + 1, 1.4, 1.4, WHITE, a);
        }
    }

    private static double smooth(double t) {
        t = max(0, min(1, t));
        return t * t * (3 - 2 * t);
    }

    private void strip(double x, double a, double b, double top, double bottom, int rgb, double alpha) {
        point(x - top, a, rgb, alpha);
        point(x + top, a, rgb, alpha);
        point(x + bottom, b, rgb, alpha);
        point(x - bottom, b, rgb, alpha);
    }

    private void sparkle(double x, double y, double r, int rgb, double alpha) {
        strip(x, y - r, y, 0, r * .38, rgb, alpha);
        strip(x, y, y + r, r * .38, 0, rgb, alpha);
        strip(x, y - r * .38, y, 0, r, rgb, alpha);
        strip(x, y, y + r * .38, r, 0, rgb, alpha);
    }

    private void streak(double x, double y, double u, double v, double width, int rgb, double alpha) {
        point(x, y - width * .20, rgb, alpha * .22);
        point(u, v - width * .65, rgb, alpha);
        point(u, v + width * .65, rgb, alpha);
        point(x, y + width * .20, rgb, alpha * .22);
    }

    private void arc(double x, double y, double r, double ratio, double angle, double sweep, double width, int rgb,
        double alpha) {
        int steps = (int) ceil(sweep * 5);
        double a = cos(angle), b = sin(angle);
        double dx = cos(sweep / steps), dy = sin(sweep / steps);
        double inner = r - width / 2, outer = r + width / 2;
        for (int i = 0; i < steps; i++) {
            double nextX = a * dx - b * dy, nextY = a * dy + b * dx;
            point(x + a * inner, y + b * inner * ratio, rgb, alpha);
            point(x + a * outer, y + b * outer * ratio, rgb, alpha);
            point(x + nextX * outer, y + nextY * outer * ratio, rgb, alpha);
            point(x + nextX * inner, y + nextY * inner * ratio, rgb, alpha);
            a = nextX;
            b = nextY;
        }
    }

    private void point(double x, double y, int rgb, double opacity) {
        vertex.add(x, y, rgb, (int) round(opacity * 255));
    }
}

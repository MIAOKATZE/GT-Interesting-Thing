// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Untextured accents in the shared 128px canvas. The incoming transform also handles mirrored views. */
@SideOnly(Side.CLIENT)
final class LatteKeycap {

    private static final int COCOA = 0x502B2E, CARAMEL = 0xA55134, GOLD = 0xFFBE55;
    private static final int CREAM = 0xFFF6CA, WHITE = 0xFFFCEB, INK = 0x8B4631;
    private static final LatteKeycap PAINTER = new LatteKeycap((x, y, rgb, alpha) -> {
        Tessellator out = Tessellator.instance;
        out.setColorRGBA_I(rgb, alpha);
        out.addVertex(x, y, 0);
    });

    @FunctionalInterface
    interface Vertex {

        void add(double x, double y, int rgb, int alpha);
    }

    private final Vertex vertex;

    LatteKeycap(Vertex vertex) {
        this.vertex = vertex;
    }

    static void draw(int row, float phase, boolean glow, boolean quiet, boolean front, boolean portrait, boolean impact,
        LatteToy toy, int code) {
        if (!active(row, phase, quiet, front)) return;
        if (!portrait && LatteGesture.keyboard(row) && (!impact || !flash(phase, front, quiet))) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            Tessellator out = Tessellator.instance;
            out.startDrawingQuads();
            PAINTER.paint(row, phase, glow, quiet, front, portrait, impact, toy, code);
            out.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static boolean active(int row, float phase, boolean quiet, boolean front) {
        if (!(phase > 0 && phase < 1)) return false;
        if (LatteGesture.keyboard(row)) return true;
        if (row == LatteGesture.ROLL) return !front && !quiet;
        if (!LatteGesture.paw(row)) return false;
        return phase >= 2F / 7 && phase < 6F / 7;
    }

    private static boolean flash(float phase, boolean front, boolean quiet) {
        return front && !quiet && phase >= LatteGesture.CONTACT && phase < 4F / 7;
    }

    void paint(int row, float phase, boolean glow, boolean quiet, boolean front, boolean portrait) {
        paint(row, phase, glow, quiet, front, portrait, true);
    }

    void paint(int row, float phase, boolean glow, boolean quiet, boolean front, boolean portrait, boolean impact) {
        paint(row, phase, glow, quiet, front, portrait, impact, null, 0);
    }

    void paint(int row, float phase, boolean glow, boolean quiet, boolean front, boolean portrait, boolean impact,
        LatteToy toy, int code) {
        if (!active(row, phase, quiet, front)) return;
        if (!portrait && LatteGesture.keyboard(row)) {
            if (impact && flash(phase, front, quiet)) {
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
            }
            return;
        }
        double frame = phase * 7.0;
        if (row == 14) {
            roll(phase, glow);
            return;
        }
        boolean keyboard = LatteGesture.keyboard(row);
        if (keyboard) cap(row, frame, glow && impact, quiet, front, code);
        if (!impact) return;
        if (frame < 2 || frame >= 6) return;
        double t = (frame - 2) / 4;
        double strength = (1 - t) * (1 - t);
        boolean both = keyboard || row == LatteGesture.BOTH || row == LatteGesture.FLANKS;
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

    private void cap(int row, double f, boolean glow, boolean quiet, boolean front, int code) {
        double alpha = smooth(min(f / .84, (7 - f) / 1.55));
        double push = smooth((f - 1.15) / .85) * (1 - smooth(f - 2));
        double spring = smooth(f - 2) * (1 - smooth(f - 3));
        double shake = quiet || f < 2 ? 0 : 1.25 * sin((f - 2) * 8) * (1 - smooth((f - 2) / 1.55));
        double x = 64 + shake;
        boolean enter = row == LatteGesture.ENTER, space = row == LatteGesture.SPACE;
        boolean shift = row == LatteGesture.SHIFT_LEFT || row == LatteGesture.SHIFT_RIGHT;
        float[] mark = code == 0 || enter || space ? null : LatteKeyLegend.get(code, shift);
        // The portrait's cuffs meet in the middle. Extend the printable face toward the
        // viewer, keeping even the widest labels below the fingertips throughout contact.
        boolean deep = shift || mark != null;
        double depth = deep ? 34 : 20;
        double w = space ? 54 : shift ? 35.1 : enter ? 52 : 27;
        double y = quiet ? 86 + 2.5 * push : 81 + 8 * push - 1.8 * spring;
        if (front) {
            double lip = deep ? 121 : 112, half = space ? 21 : 9;
            bevel(x, lip, half, 4, 1.5, COCOA, COCOA, .75 * alpha);
            bevel(x, lip, half - 1.5, 2, .8, WHITE, CREAM, alpha);
            return;
        }
        double base = max(42, w + 5);
        bevel(64, 100, base, 24, 5, COCOA, COCOA, alpha);
        bevel(64, 102, base - 2, 20, 4, CARAMEL, 0x743F3A, alpha);
        // Keep the upright stem beyond the right cuff. The torso occupies the open corner.
        double stem = x + w - 12;
        if (enter) bevel(stem, y - 24, 12, 36, 5, COCOA, COCOA, alpha);
        bevel(x, y, w, 120 - y, 5, COCOA, COCOA, alpha);
        bevel(x, y + 2, w - 2, 116 - y, 4, WHITE, CARAMEL, alpha);
        bevel(x, y, w, depth, 5, COCOA, COCOA, alpha);
        if (enter) bevel(stem, y - 22, 10, 32, 3, WHITE, WHITE, alpha);
        bevel(x, y + 2, w - 2, depth - 4, 3, WHITE, WHITE, alpha);
        bevel(x, y + 2, w - 2, 16, 3, WHITE, CARAMEL, push * alpha * .28);
        if (enter) {
            bevel(stem, y - 22, 7, 2, .75, 0xFFFFFF, WHITE, alpha);
            bevel(x - 12, y + 2, w - 18, 2, .75, 0xFFFFFF, WHITE, alpha);
            returnArrow(stem, y + 11, alpha);
        } else {
            bevel(x, y + 2, w - 6, 2, .75, 0xFFFFFF, WHITE, alpha);
            if (mark != null) {
                for (int i = 0; i < mark.length; i += 4) {
                    double cx = x + 7 * (mark[i] + mark[i + 2]);
                    double half = 7 * (mark[i + 2] - mark[i]);
                    strip(cx, y + 25 + 5 * mark[i + 1], y + 25 + 5 * mark[i + 3], half, half, INK, INK, alpha);
                }
            } else if (shift) {
                strip(x, y + 19, y + 26, 0, 7, INK, INK, alpha);
                strip(x, y + 25, y + 31, 3, 3, INK, INK, alpha);
            } else if (space) bevel(x, y + 11, 15, 2, .8, INK, INK, alpha);
            else sparkle(x, y + 10, 5.5, INK, alpha);
        }
        if (glow && !quiet) bevel(x, y + depth, w - 5, 2, 1, WHITE, GOLD, push * alpha);
    }

    private void returnArrow(double stem, double y, double alpha) {
        strip(stem, y - 27, y + 2, 2, 2, INK, INK, alpha);
        strip(stem - 10, y - 2, y + 2, 10, 10, INK, INK, alpha);
        point(stem - 29, y - 1, INK, alpha);
        point(stem - 20, y - 6, INK, alpha);
        point(stem - 20, y + 6, INK, alpha);
        point(stem - 29, y + 1, INK, alpha);
    }

    private void contact(int side, int row, double strength, boolean glow, boolean quiet, boolean front, LatteToy toy) {
        boolean keyboard = LatteGesture.keyboard(row);
        float[] pad = toy == null ? null : toy.pad(side);
        if (pad != null || LatteGesture.flank(row)) {
            double x = pad == null ? 64 + side * 42 : max(16, min(112, pad[0]));
            double y = pad == null ? 81 : max(16, min(119, pad[1]));
            pat(x, y, side, strength, glow, quiet, front);
            return;
        }
        double spacing = switch (row) {
            case LatteGesture.SPACE -> 29;
            case LatteGesture.SHIFT_LEFT, LatteGesture.SHIFT_RIGHT -> 22;
            case LatteGesture.ENTER -> 15;
            default -> keyboard ? 17 : 26;
        };
        double x = (row == LatteGesture.ENTER ? 48 : 64) + side * spacing, y = keyboard ? 98 : 77;
        double spread = 1 - strength;
        double radius = keyboard ? 10 + spread * (quiet ? 1 : 3) : 13 + spread * (quiet ? 2 : 16);
        double ratio = keyboard ? .38 : .79;
        double width = 1.25 + 1.25 * strength;
        if (!front) {
            if (glow && !quiet) arc(x, y, radius, ratio, 0, PI * 2, 6, GOLD, strength * .25);
            arc(x, y, radius + 1, ratio, 0, PI * 2, width + 1, CARAMEL, strength * .75);
            arc(x, y, radius, ratio, 0, PI * 2, width, CREAM, strength);
            return;
        }
        // Only the outside crescent crosses the silhouette. Leave the centre of the screen clear.
        if (!keyboard) {
            arc(x, y, radius, ratio, (side < 0 ? PI : 0) - .68, 1.36, width, WHITE, strength);
        }
        if (quiet) return;
        double start = keyboard ? 42 : 40;
        double edge = 64 + side * (start + 7 * spread);
        for (int i = -1; i <= 1; i++) {
            double len = i == 0 ? 12 : 8;
            double from = edge - side * (i == 0 ? 0 : 1.5);
            double yy = y + i * (7 + 4 * spread);
            streak(from, yy, from + side * len, yy + i * 5, width, i == 0 ? WHITE : GOLD, strength);
        }
        if (row == LatteGesture.ENTER && side > 0) return;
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
        double t = smooth(phase), strength = sin(PI * phase);
        double angle = .92 * PI + 2 * PI * t;
        if (glow) arc(64, 70, 48, .94, angle, 1.7, 5, GOLD, .16 * strength);
        arc(64, 70, 48, .94, angle, 1.7, 2.4, WHITE, .86 * strength);
        arc(64, 70, 54, .94, angle + .22, 1.05, 1.6, GOLD, .84 * strength);
        streak(6, 94, 25 + 15 * strength, 92, 2.2, CREAM, strength * .85);
        streak(11, 103, 30 + 13 * strength, 102, 1.8, GOLD, strength * .72);
    }

    private static double smooth(double t) {
        t = max(0, min(1, t));
        return t * t * (3 - 2 * t);
    }

    private void bevel(double x, double y, double half, double height, double corner, int top, int bottom,
        double alpha) {
        if (alpha <= 0) return;
        strip(x, y, y + corner, half - corner, half, top, top, alpha);
        if (height > corner * 2) strip(x, y + corner, y + height - corner, half, half, top, bottom, alpha);
        strip(x, y + height - corner, y + height, half, half - corner, bottom, bottom, alpha);
    }

    private void strip(double x, double a, double b, double top, double bottom, int first, int last, double alpha) {
        point(x - top, a, first, alpha);
        point(x + top, a, first, alpha);
        point(x + bottom, b, last, alpha);
        point(x - bottom, b, last, alpha);
    }

    private void sparkle(double x, double y, double r, int rgb, double alpha) {
        strip(x, y - r, y, 0, r * .38, rgb, rgb, alpha);
        strip(x, y, y + r, r * .38, 0, rgb, rgb, alpha);
        strip(x, y - r * .38, y, 0, r, rgb, rgb, alpha);
        strip(x, y, y + r * .38, r, 0, rgb, rgb, alpha);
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

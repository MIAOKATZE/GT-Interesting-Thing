// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import static java.lang.Math.*;

import com.github.bsideup.jabel.Desugar;

/** The fixed pointer's tip is at the centre of the screen. */
@Desugar
public record LatteCursorArea(Offset offset, int size, int look) implements LatteArea {

    // Thousandths of the unscaled cursor canvas. Changing size or form must not move a saved centre.
    @Desugar
    public record Offset(int x, int y) {

        static double unit(int width, int height) {
            return LatteCursorSession.size(width, height, 100) / 1000;
        }
    }

    static double spacing(int distance) {
        return distance == 0 ? .435 : distance == 2 ? .82 : .58;
    }

    public static LatteCursorArea from(LatteCursorSettings settings, int appearance) {
        int look = settings.shape(appearance);
        if (settings.offset != null) return new LatteCursorArea(settings.offset, settings.size, look);
        return preset(look, settings.size, settings.position, settings.distance);
    }

    public LatteCursorArea reset() {
        return preset(look, 100, 0, 1);
    }

    private static LatteCursorArea preset(int look, int size, int position, int distance) {
        double side = 10 * size * LatteRig.relativeHeight(look);
        int x = (int) round(side * spacing(distance));
        return new LatteCursorArea(new Offset(position == 2 ? -x : x, (int) round(-.19 * side)), size, look);
    }

    private int side(int width, int height, int percent) {
        return (int) round(LatteCursorSession.size(width, height, percent) * LatteRig.relativeHeight(look));
    }

    @Override
    public Rect frame(int width, int height) {
        int side = side(width, height, size);
        if (side < 6 || height < EDITOR_TOP + side) return null;
        double unit = Offset.unit(width, height);
        int x = width / 2 + (int) round(offset.x * unit) - side / 2;
        int y = height / 2 + (int) round(offset.y * unit) - side / 2;
        return new Rect(max(0, min(width - side, x)), max(EDITOR_TOP, min(height - side, y)), side, side);
    }

    @Override
    public LatteCursorArea drag(int width, int height, int grip, int dx, int dy) {
        Rect start = frame(width, height);
        if (start == null || grip < 0 || grip > 4 || dx == 0 && dy == 0) return this;
        int x = start.x(), y = start.y(), next = size, side = start.width();
        if (grip == 0) {
            x += dx;
            y += dy;
        } else {
            boolean west = grip % 2 == 1, north = grip <= 2;
            double base = LatteCursorSession.size(width, height, 100) * LatteRig.relativeHeight(look);
            next = resized(grip, dx, dy, base, base);
            if (next == size) return this;
            side = side(width, height, next);
            // Anchor the opposite corner until the box meets the edge of the workspace.
            if (west) x += start.width() - side;
            if (north) y += start.height() - side;
        }
        x = max(0, min(width - side, x));
        y = max(EDITOR_TOP, min(height - side, y));
        if (x == start.x() && y == start.y() && next == size) return this;
        double unit = Offset.unit(width, height);
        int ox = (int) round((x + side / 2 - width / 2) / unit);
        int oy = (int) round((y + side / 2 - height / 2) / unit);
        return new LatteCursorArea(new Offset(ox, oy), next, look);
    }
}

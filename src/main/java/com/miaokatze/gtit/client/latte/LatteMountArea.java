// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import com.github.bsideup.jabel.Desugar;

/** GUI units. Position is a fraction of the free width, or -1 for the left of the hotbar. */
@Desugar
public record LatteMountArea(int position, int size) implements LatteArea {

    public static final LatteMountArea DEFAULT = new LatteMountArea(-1, 100);

    private static int base(int width, int height) {
        // At 320x240 even the default size would otherwise cover two hotbar slots.
        int preferred = Math.max(68, Math.min(154, height * 3 / 7));
        return Math.max(60, Math.min(preferred, width / 2 - 96));
    }

    public static Rect frame(int screenW, int screenH, int position, int size) {
        if (screenW < 44 || screenH < 80) return null;
        // Keep both top grips below the toolbar; the same clearance fits the speech bubble in play.
        int width = Math.min(base(screenW, screenH) * size / 100, Math.min(screenW, (screenH - EDITOR_TOP) * 10 / 9));
        int height = width * 9 / 10;
        int left = position < 0 ? Math.max(0, screenW / 2 - 96 - width)
            : Math.round((screenW - width) * position / 1000F);
        return new Rect(left, screenH - height, width, height);
    }

    @Override
    public Rect frame(int screenW, int screenH) {
        return frame(screenW, screenH, position, size);
    }

    /** Always use the press snapshot so rounding and hitting a screen edge never accumulate. */
    @Override
    public LatteMountArea drag(int screenW, int screenH, int grip, int dx, int dy) {
        Rect start = frame(screenW, screenH);
        if (start == null || grip < 0 || grip > 4) return this;
        int left = start.x(), width = start.width(), scale = size;
        if (grip == 0) {
            left += dx;
        } else {
            int base = base(screenW, screenH);
            scale = resized(grip, dx, dy, base, base * .9);
            if (scale == size) return this;
            width = frame(screenW, screenH, position, scale).width();
            if (grip % 2 == 1) left += start.width() - width;
        }
        int free = screenW - width;
        left = Math.max(0, Math.min(free, left));
        if (left == start.x() && scale == size) return this;
        int next = free == 0 ? position : Math.round(left * 1000F / free);
        return new LatteMountArea(next, scale);
    }
}

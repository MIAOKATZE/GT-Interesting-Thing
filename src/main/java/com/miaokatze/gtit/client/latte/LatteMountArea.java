// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import com.github.bsideup.jabel.Desugar;

/** GUI units. Position is a fraction of the free width, or -1 for the left of the hotbar. */
@Desugar
public record LatteMountArea(int position, int size) {

    public static final LatteMountArea DEFAULT = new LatteMountArea(-1, 100);
    public static final int HANDLE = 9;

    @Desugar
    public record Rect(int x, int y, int width, int height) {

        public int handleX(int corner) {
            return corner % 2 == 1 ? x : x + width - HANDLE;
        }

        public int handleY(int corner) {
            return corner <= 2 ? y : y + height - HANDLE;
        }

        /** Outside, body, or the four handles in reading order. */
        public int hit(int mx, int my) {
            if (mx < x || my < y || mx >= x + width || my >= y + height) return -1;
            for (int i = 1; i <= 4; i++) {
                int dx = mx - handleX(i), dy = my - handleY(i);
                if (dx >= 0 && dx < HANDLE && dy >= 0 && dy < HANDLE) return i;
            }
            return 0;
        }
    }

    private static int base(int width, int height) {
        // At 320x240 even the default size would otherwise cover two hotbar slots.
        int preferred = Math.max(68, Math.min(154, height * 3 / 7));
        return Math.max(60, Math.min(preferred, width / 2 - 96));
    }

    public static Rect frame(int screenW, int screenH, int position, int size) {
        if (screenW < 44 || screenH < 80) return null;
        // Leave room for the speech bubble without changing the bust camera's aspect ratio.
        int width = Math.min(base(screenW, screenH) * size / 100, Math.min(screenW, (screenH - 40) * 10 / 9));
        int height = width * 9 / 10;
        int left = position < 0 ? Math.max(0, screenW / 2 - 96 - width)
            : Math.round((screenW - width) * position / 1000F);
        return new Rect(left, screenH - height, width, height);
    }

    public Rect frame(int screenW, int screenH) {
        return frame(screenW, screenH, position, size);
    }

    /** Always use the press snapshot so rounding and hitting a screen edge never accumulate. */
    public LatteMountArea drag(int screenW, int screenH, int grip, int dx, int dy) {
        Rect start = frame(screenW, screenH);
        if (start == null || grip < 0) return this;
        int left = start.x(), width = start.width(), scale = size;
        if (grip == 0) {
            left += dx;
        } else {
            boolean west = grip % 2 == 1;
            int across = west ? -dx : dx;
            float vertical = (grip <= 2 ? -dy : dy) * 10F / 9F;
            float change = Math.abs(across) >= Math.abs(vertical) ? across : vertical;
            scale = Math.max(75, Math.min(125, size + Math.round(100 * change / base(screenW, screenH))));
            if (scale == size) return this;
            width = frame(screenW, screenH, position, scale).width();
            if (west) left += start.width() - width;
        }
        int free = screenW - width;
        left = Math.max(0, Math.min(free, left));
        if (left == start.x() && scale == size) return this;
        int next = free == 0 ? position : Math.round(left * 1000F / free);
        return new LatteMountArea(next, scale);
    }
}

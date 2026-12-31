// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import com.github.bsideup.jabel.Desugar;

/** Immutable drag snapshots shared by the two local placement editors. */
public interface LatteArea {

    int EDITOR_TOP = 55;
    int MIN_SIZE = 25;
    int MAX_SIZE = 200;
    int HANDLE = 9;

    @Desugar
    record Rect(int x, int y, int width, int height) {

        /** Leave a strip through the middle for moving even the smallest preview. */
        public int handleSize() {
            return Math.max(1, Math.min(HANDLE, Math.min(width, height) / 3));
        }

        public int handleX(int corner) {
            return corner % 2 == 1 ? x : x + width - handleSize();
        }

        public int handleY(int corner) {
            return corner <= 2 ? y : y + height - handleSize();
        }

        /** Outside, body, or the four handles in reading order. */
        public int hit(int mx, int my) {
            if (mx < x || my < y || mx >= x + width || my >= y + height) return -1;
            int side = handleSize();
            for (int i = 1; i <= 4; i++) {
                int dx = mx - handleX(i), dy = my - handleY(i);
                if (dx >= 0 && dx < side && dy >= 0 && dy < side) return i;
            }
            return 0;
        }
    }

    int size();

    Rect frame(int width, int height);

    /** Drag from the original press. A vertical or horizontal stroke alone can reach either limit. */
    default int resized(int grip, int dx, int dy, double baseWidth, double baseHeight) {
        double across = (grip % 2 == 1 ? -dx : dx) / baseWidth;
        double down = (grip <= 2 ? -dy : dy) / baseHeight;
        double change = Math.abs(across) >= Math.abs(down) ? across : down;
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, size() + (int) Math.round(100 * change)));
    }

    LatteArea drag(int width, int height, int grip, int dx, int dy);
}

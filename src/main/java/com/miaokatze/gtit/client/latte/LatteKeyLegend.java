// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.client.latte;

import java.util.Arrays;

import org.lwjgl.input.Keyboard;

import codegt.mui2.v7.modules.PixelDigitRenderer;

/** Immutable ink runs shared by the moving 3D key and the portrait. No input text or event history. */
final class LatteKeyLegend {

    private static final float[][] STAMPS = new float[Keyboard.KEYBOARD_SIZE][];

    static {
        for (int code = 1; code < STAMPS.length; code++) {
            String label = LatteCursorKeys.label(code);
            // Enter, Space and both shifts already have a permanent symbol on their sculpted key.
            if (!label.isEmpty() && (code == Keyboard.KEY_BACK || LatteCursorKeys.gesture(code) == 0)) {
                STAMPS[code] = stamp(label);
            }
        }
    }

    private LatteKeyLegend() {}

    /** Project only the ink submitted this frame. Leave a one-unit guard for the filter footprint. */
    static final class Bounds {

        private final float[] xy = new float[2];
        float left, bottom, right, top;

        Bounds reset() {
            left = bottom = 1;
            right = top = 0;
            return this;
        }

        void include(LatteProjection.Lens lens, float x, float y, float z) {
            lens.project(x, y, z, xy);
            float size = LatteProjection.SIZE;
            left = Math.min(left, (xy[0] - 1) / size);
            right = Math.max(right, (xy[0] + 1) / size);
            bottom = Math.min(bottom, 1 - (xy[1] + 1) / size);
            top = Math.max(top, 1 - (xy[1] - 1) / size);
        }
    }

    static float[] get(int code, boolean wide) {
        return code > 0 && code < STAMPS.length && wide == (code == Keyboard.KEY_BACK) ? STAMPS[code] : null;
    }

    /** Coordinates in the printable area [-1,1], left to right and back to front. */
    private static float[] stamp(String label) {
        String[][] glyphs = new String[label.length()][];
        int width = -1;
        for (int i = 0; i < glyphs.length; i++) {
            glyphs[i] = glyph(label.charAt(i));
            width += glyphs[i][0].length() + 1;
        }
        int height = glyphs[0].length;
        float[] runs = new float[width * height * 4];
        // A tenth of a cell of bleed on each edge keeps narrow bars intact after the
        // offscreen image is reduced to the physical size of the cursor.
        float sx = 2F / Math.max(11, width + .2F), sy = 2F / (height + .2F);
        int n = 0, offset = 0;
        for (String[] glyph : glyphs) {
            for (int y = 0; y < height; y++) {
                String row = glyph[y];
                for (int x = 0; x < row.length();) {
                    if (row.charAt(x++) != '1') continue;
                    int start = x - 1;
                    while (x < row.length() && row.charAt(x) == '1') x++;
                    runs[n++] = (offset + start - width * .5F - .1F) * sx;
                    runs[n++] = y * sy - 1;
                    runs[n++] = (offset + x - width * .5F + .1F) * sx;
                    runs[n++] = (y + 1.2F) * sy - 1;
                }
            }
            offset += glyph[0].length() + 1;
        }
        return Arrays.copyOf(runs, n);
    }

    private static String[] glyph(char c) {
        // Use Core's 5x7 capitals and numerals. Small keycap suffixes need a narrower lowercase
        // to keep names such as LCtrl and PgDn legible between the two paws.
        String rows = switch (c) {
            case '⌫' -> "0000111111111/0001000000001/0010010001001/0100001010001/1000000100001/"
                + "0100001010001/0010010001001/0001000000001/0000111111111";
            case '←' -> "0001000/0011000/0110000/1111111/0110000/0011000/0001000";
            case '→' -> "0001000/0001100/0000110/1111111/0000110/0001100/0001000";
            case '↑' -> "0001000/0011100/0111110/1101011/0001000/0001000/0001000";
            case '↓' -> "0001000/0001000/0001000/1101011/0111110/0011100/0001000";
            case 'a' -> "000/000/110/001/111/101/111";
            case 'b' -> "100/100/110/101/101/101/110";
            case 'c' -> "000/000/011/100/100/100/011";
            case 'd' -> "001/001/011/101/101/101/011";
            case 'e' -> "000/000/111/101/111/100/011";
            case 'g' -> "000/011/101/101/011/001/110";
            case 'i' -> "1/0/1/1/1/1/1";
            case 'j' -> "001/000/001/001/001/101/010";
            case 'l' -> "10/10/10/10/10/10/01";
            case 'm' -> "00000/00000/11010/10101/10101/10101/10101";
            case 'n' -> "000/000/110/101/101/101/101";
            case 'o' -> "000/000/010/101/101/101/010";
            case 'p' -> "000/110/101/101/110/100/100";
            case 'r' -> "000/000/101/110/100/100/100";
            case 's' -> "000/000/011/100/010/001/110";
            case 't' -> "000/010/111/010/010/010/001";
            case 'u' -> "000/000/101/101/101/101/011";
            case 'v' -> "000/000/101/101/101/101/010";
            case 'w' -> "00000/00000/10001/10001/10101/10101/01010";
            case '`' -> "110/011/001/000/000/000/000";
            case '\'' -> "011/011/010/100/000/000/000";
            case ';' -> "000/011/011/000/011/010/100";
            case ',' -> "000/000/000/000/011/010/100";
            case '[' -> "111/100/100/100/100/100/111";
            case ']' -> "111/001/001/001/001/001/111";
            case '\\' -> "10000/10000/01000/00100/00010/00001/00001";
            case '/' -> "00001/00001/00010/00100/01000/10000/10000";
            case '=' -> "00000/00000/11111/00000/11111/00000/00000";
            case '_' -> "00000/00000/00000/00000/00000/00000/11111";
            case '^' -> "00100/01010/10001/00000/00000/00000/00000";
            case '*' -> "00000/00100/10101/01110/10101/00100/00000";
            case '@' -> "0111110/1000001/1001101/1010101/1001110/1000000/0111110";
            default -> null;
        };
        return rows == null ? PixelDigitRenderer.glyph(c) : rows.split("/");
    }
}

// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.client.latte;

import static org.lwjgl.input.Keyboard.*;

/** Physical LWJGL positions, shared by the editor, the acceptance filter and both keycap painters. */
public enum LatteKeyLayout {

    MAIN("main",
        row(
            "` 1 2 3 4 5 6 7 8 9 0 - = ⌫",
            KEY_GRAVE,
            KEY_1,
            KEY_2,
            KEY_3,
            KEY_4,
            KEY_5,
            KEY_6,
            KEY_7,
            KEY_8,
            KEY_9,
            KEY_0,
            KEY_MINUS,
            KEY_EQUALS,
            KEY_BACK),
        row(
            "Tab Q W E R T Y U I O P [ ] \\",
            KEY_TAB,
            KEY_Q,
            KEY_W,
            KEY_E,
            KEY_R,
            KEY_T,
            KEY_Y,
            KEY_U,
            KEY_I,
            KEY_O,
            KEY_P,
            KEY_LBRACKET,
            KEY_RBRACKET,
            KEY_BACKSLASH),
        row(
            "Caps A S D F G H J K L ; ' ↵",
            KEY_CAPITAL,
            KEY_A,
            KEY_S,
            KEY_D,
            KEY_F,
            KEY_G,
            KEY_H,
            KEY_J,
            KEY_K,
            KEY_L,
            KEY_SEMICOLON,
            KEY_APOSTROPHE,
            KEY_RETURN),
        row(
            "L↑ Z X C V B N M , . / R↑",
            KEY_LSHIFT,
            KEY_Z,
            KEY_X,
            KEY_C,
            KEY_V,
            KEY_B,
            KEY_N,
            KEY_M,
            KEY_COMMA,
            KEY_PERIOD,
            KEY_SLASH,
            KEY_RSHIFT),
        row(
            "LCtrl LWin LAlt Space RAlt RWin Menu RCtrl",
            KEY_LCONTROL,
            KEY_LMETA,
            KEY_LMENU,
            KEY_SPACE,
            KEY_RMENU,
            KEY_RMETA,
            KEY_APPS,
            KEY_RCONTROL)),
    FN("fn",
        row(
            "Esc F1 F2 F3 F4 F5 F6 F7 F8 F9",
            KEY_ESCAPE,
            KEY_F1,
            KEY_F2,
            KEY_F3,
            KEY_F4,
            KEY_F5,
            KEY_F6,
            KEY_F7,
            KEY_F8,
            KEY_F9),
        row(
            "F10 F11 F12 F13 F14 F15 F16 F17 F18 F19",
            KEY_F10,
            KEY_F11,
            KEY_F12,
            KEY_F13,
            KEY_F14,
            KEY_F15,
            KEY_F16,
            KEY_F17,
            KEY_F18,
            KEY_F19),
        row("Prt Scr Paus Fn Clr", KEY_SYSRQ, KEY_SCROLL, KEY_PAUSE, KEY_FUNCTION, KEY_CLEAR),
        row("Ins Home PgUp - ↑ -", KEY_INSERT, KEY_HOME, KEY_PRIOR, KEY_NONE, KEY_UP, KEY_NONE),
        row("Del End PgDn ← ↓ →", KEY_DELETE, KEY_END, KEY_NEXT, KEY_LEFT, KEY_DOWN, KEY_RIGHT)),
    PAD("pad", row("Num N/ N* N-", KEY_NUMLOCK, KEY_DIVIDE, KEY_MULTIPLY, KEY_SUBTRACT),
        row("N7 N8 N9 N+", KEY_NUMPAD7, KEY_NUMPAD8, KEY_NUMPAD9, KEY_ADD),
        row("N4 N5 N6 N=", KEY_NUMPAD4, KEY_NUMPAD5, KEY_NUMPAD6, KEY_NUMPADEQUALS),
        row("N1 N2 N3 N,", KEY_NUMPAD1, KEY_NUMPAD2, KEY_NUMPAD3, KEY_NUMPADCOMMA),
        row("N0 N. N↵", KEY_NUMPAD0, KEY_DECIMAL, KEY_NUMPADENTER)),
    EXTRA("extra", row("Kana Knj Cvt NCvt", KEY_KANA, KEY_KANJI, KEY_CONVERT, KEY_NOCONVERT),
        row("Yen ^ @ :", KEY_YEN, KEY_CIRCUMFLEX, KEY_AT, KEY_COLON),
        row("_ Sect AX Intl", KEY_UNDERLINE, KEY_SECTION, KEY_AX, KEY_UNLABELED),
        row("Stop Pwr Slp", KEY_STOP, KEY_POWER, KEY_SLEEP));

    public final String id;
    private final int[][] rows;

    LatteKeyLayout(String id, int[]... rows) {
        this.id = id;
        this.rows = rows;
    }

    public int rowCount() {
        return rows.length;
    }

    public int[] codes(int row) {
        return rows[row].clone();
    }

    // No keyboard initialisation, translated characters or typed text. KEY_NONE just spaces the arrow cluster.
    private static final class Index {

        static final String[] labels = new String[KEYBOARD_SIZE];
    }

    private static int[] row(String text, int... codes) {
        String[] glyphs = text.split(" ");
        if (glyphs.length != codes.length) throw new IllegalArgumentException(text);
        for (int i = 0; i < codes.length; i++) {
            int code = codes[i];
            if (code == KEY_NONE) continue;
            if (Index.labels[code] != null) throw new IllegalArgumentException("Duplicate key " + code);
            Index.labels[code] = glyphs[i];
        }
        return codes;
    }

    static String label(int code) {
        return code > 0 && code < KEYBOARD_SIZE && Index.labels[code] != null ? Index.labels[code] : "";
    }
}

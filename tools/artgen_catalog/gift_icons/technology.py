"""Raised lettering in the front panel plane. All glyphs share a cap line and baseline."""

from .enamel import Tag

TIERS = {"lv": "LV", "mv": "MV", "hv": "HV", "ev": "EV", "iv": "IV", "luv": "LuV"}
COLORS = {
    "lv": ("ffe584", "302316"),
    "mv": ("fff6d6", "571e0e"),
    "hv": ("fff8df", "681a0d"),
    "ev": ("f8dfff", "370948"),
    "iv": ("b3f9ff", "061940"),
    "luv": ("fff8d9", "00323b"),
}
LETTERS = {
    "L": (3, [(0, 0), (1, 0), (1, 4), (3, 4), (3, 5), (0, 5)]),
    "M": (
        5,
        [
            (0, 0),
            (1, 0),
            (1, 0.9),
            (2.04, 0.9),
            (2.04, 1.84),
            (2.96, 1.84),
            (2.96, 0.9),
            (4, 0.9),
            (4, 0),
            (5, 0),
            (5, 5),
            (4, 5),
            (4, 2),
            (3, 2),
            (3, 3),
            (2, 3),
            (2, 2),
            (1, 2),
            (1, 5),
            (0, 5),
        ],
    ),
    "H": (
        4,
        [(0, 0), (1, 0), (1, 2), (3, 2), (3, 0), (4, 0), (4, 5), (3, 5), (3, 3), (1, 3), (1, 5), (0, 5)],
    ),
    "E": (
        4,
        [(0, 0), (4, 0), (4, 1), (1, 1), (1, 2), (3, 2), (3, 3), (1, 3), (1, 4), (4, 4), (4, 5), (0, 5)],
    ),
    "I": (
        3,
        [(0, 0), (3, 0), (3, 1), (2, 1), (2, 4), (3, 4), (3, 5), (0, 5), (0, 4), (1, 4), (1, 1), (0, 1)],
    ),
    "u": (3, [(0, 1.34), (1, 1.34), (1, 4), (2, 4), (2, 1.34), (3, 1.34), (3, 5), (0.53, 5), (0, 4.45)]),
    "V": (5, [(0, 0), (1.18, 0), (2.5, 3.52), (3.82, 0), (5, 0), (3.1, 5), (1.9, 5)]),
}


def mark(box, key):
    name = TIERS[key]
    width = sum(LETTERS[c][0] for c in name) + len(name) - 1
    # Even-width legends have a half-pixel optical centre in this wrapping.
    even = width % 2 == 0
    left = -width / 2 + (0.77 if even else -0.35) / 1.53
    height = 1.55
    center = 7.35
    face, rim = COLORS[key]
    for ch in name:
        advance, path = LETTERS[ch]
        points = [((x + left) * 1.53, center + (2.5 - y) * height) for x, y in path]
        backing = Tag(box, 0, 0, 11.88)
        backing.base = 11.4
        backing.shape(points, rim, rim, 0.83)
        box.panel("Letter" + ch, points, 11.92, 0.29, face, rim)
        left += advance + 1

"""Raised lettering in the front panel plane. All glyphs share a cap line and baseline."""

from .enamel import Tag

TIERS = {
    name.lower(): name
    for name in ("LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UMV", "UXV")
}
COLORS = {
    "lv": ("ffe584", "302316"),
    "mv": ("fff6d6", "571e0e"),
    "hv": ("fff8df", "681a0d"),
    "ev": ("f8dfff", "370948"),
    "iv": ("b3f9ff", "061940"),
    "luv": ("fff8d9", "00323b"),
    "zpm": ("f4ffff", "003044"),
    "uv": ("ffef95", "032912"),
    "uhv": ("fff7ef", "37030f"),
    "uev": ("ffe6fd", "2a033a"),
    "uiv": ("fff0a0", "020f31"),
    "umv": ("fff6ed", "60061c"),
    "uxv": ("fff0ab", "2d030b"),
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
    "U": (
        4,
        [(0, 0), (1.15, 0), (1.15, 3.9), (2.85, 3.9), (2.85, 0), (4, 0),
         (4, 4.26), (3.26, 5), (0.74, 5), (0, 4.26)],
    ),
    "Z": (
        4,
        [(0, 0), (4, 0), (4, 1), (1.39, 4), (4, 4), (4, 5), (0, 5), (0, 4), (2.61, 1), (0, 1)],
    ),
    # Slit the right edge of the P so the counter and outer edge form one simple contour.
    "P": (
        4,
        [(0, 0), (3.35, 0), (4, 0.65), (4, 1.6), (2.86, 1.6), (2.86, 1), (1.16, 1),
         (1.16, 2.36), (2.86, 2.36), (2.86, 1.68), (4, 1.68), (4, 2.68),
         (3.32, 3.36), (1.16, 3.36), (1.16, 5), (0, 5)],
    ),
    "X": (
        4,
        [(0, 0), (1.32, 0), (2, 1.46), (2.68, 0), (4, 0), (2.71, 2.5),
         (4, 5), (2.68, 5), (2, 3.54), (1.32, 5), (0, 5), (1.29, 2.5)],
    ),
    "V": (5, [(0, 0), (1.18, 0), (2.5, 3.52), (3.82, 0), (5, 0), (3.1, 5), (1.9, 5)]),
}


def mark(box, key):
    name = TIERS[key]
    width = sum(LETTERS[c][0] for c in name) + len(name) - 1
    # Even-width legends have a half-pixel optical centre in this wrapping.
    even = width % 2 == 0
    # Leave space for the raised rim and the optical offset on long names.
    pitch = min(1.53, 20.0 / width)
    left = -width / 2 + (0.77 if even else -0.35) / pitch
    height = 1.55
    center = 7.35
    face, rim = COLORS[key]
    for ch in name:
        advance, path = LETTERS[ch]
        points = [((x + left) * pitch, center + (2.5 - y) * height) for x, y in path]
        backing = Tag(box, 0, 0, 11.88)
        backing.base = 11.4
        backing.shape(points, rim, rim, 0.83)
        box.panel("Letter" + ch, points, 11.92, 0.29, face, rim)
        left += advance + 1

"""Seasonal and garden pendants, in local coordinates on the face of a gift."""

from math import cos, sin, tau

from .enamel import bar, oval


def _turn(points, angle):
    c, s = cos(angle), sin(angle)
    return [(x * c - y * s, x * s + y * c) for x, y in points]


def _spring(tag):
    # Split-tip petals leave deep clefts around a golden centre.
    petal = [
        (0, 1.31),
        (1.84, 3.15),
        (1.49, 4.8),
        (0.84, 5.34),
        (0, 4.61),
        (-0.81, 5.34),
        (-1.52, 4.83),
        (-1.84, 3.15),
    ]
    for i, color in enumerate(("ffc6dc", "ff92b1", "ff9abe", "ffb9d8", "ffe3ef")):
        shape = _turn(petal, (i - 1) * tau / 5)
        tag.shape([(x * 1.17, y) for x, y in shape], color, "921442", 0.86)
    tag.shape(oval(0.22, 0.19, 1.44, 1.54, 10), "ffd946", "ca1e48", 0.99)


def _autumn(tag):
    tag.shape(
        [(-1.12, 1.7), (-0.86, 4.23), (1.53, 5.26), (2.33, 4.11), (0.93, 3.54), (0.86, 1.48)],
        "94db1d",
        "593218",
        0.82,
    )
    tag.shape(
        [(-0.47, 2.52), (-2.44, 5.1), (-5.53, 5.29), (-4, 2.74), (-2.33, 1.88)], "b0ff3f", "38421a", 0.74
    )
    # A low, fluted pumpkin. Keep a sliver of burnt orange between the raised lobes.
    tag.shape(
        [
            (-5.56, -0.97),
            (-5.22, 1.04),
            (-3.72, 2.44),
            (-1.57, 2.29),
            (0, 2.9),
            (1.68, 2.29),
            (3.8, 2.41),
            (5.44, 0.73),
            (5.6, -1.44),
            (4.77, -3.66),
            (3.1, -4.64),
            (1.89, -4.37),
            (0.21, -5.1),
            (-1.67, -4.42),
            (-3.39, -4.66),
            (-5.15, -3.11),
        ],
        "cf490c",
        "681e19",
        0.91,
    )
    tag.shape(
        [
            (-3.46, -4.32),
            (-5.04, -2.96),
            (-5.52, -0.68),
            (-4.96, 1.04),
            (-3.71, 2.4),
            (-1.92, 2.18),
            (-2.91, 0.19),
            (-3.07, -2.05),
        ],
        "ff7316",
    )
    tag.shape(
        [(2.26, 2.12), (3.85, 2.25), (5.3, 0.54), (5.31, -1.6), (4.15, -3.76), (3.19, -3.94), (3.05, 0.17)],
        "df4d07",
    )
    tag.shape(oval(-0.02, -1.04, 2.26, 3.93), "ff7913")
    tag.shape(
        [
            (-1.94, -0.79),
            (-1.67, 1.19),
            (-0.85, 2.37),
            (0.21, 2.68),
            (0.9, 1.83),
            (0.23, 1.14),
            (-0.72, -0.97),
        ],
        "ffa127",
    )


def _winter(tag):
    # Keep the stems separated all the way in to the hub of this six-fold crystal.
    tip = [
        (0.88, 1.57),
        (0.74, 2.59),
        (1.72, 3.34),
        (1.75, 4.29),
        (0.72, 3.98),
        (0.69, 5.71),
        (-0.69, 5.71),
        (-0.72, 3.98),
        (-1.75, 4.29),
        (-1.72, 3.34),
        (-0.74, 2.59),
    ]
    ice = [p for i in range(6) for p in _turn(tip, i * tau / 6)]
    tag.shape([(1.13 * x, y + 0.13 * x) for x, y in ice], "f3ffff", "11539d", 0.72)
    tag.shape(oval(0, 0, 1.20, 1.16, 6), "2ba6ec")


def _birthday(tag):
    # A single candle over white icing, cherry jam and a toasted sponge.
    tag.shape(
        [
            (-5.04, 0.13),
            (-4.33, 1.05),
            (4.33, 1.05),
            (5.04, 0.13),
            (5.04, -4.2),
            (3.16, -4.97),
            (-3.16, -4.97),
            (-5.04, -4.2),
        ],
        "ffbb56",
        "6c1e3d",
        0.96,
    )
    tag.shape(
        [
            (-5, -1.38),
            (-2.64, -1.96),
            (2.64, -1.96),
            (5, -1.38),
            (5, -2.99),
            (2.71, -3.58),
            (-2.71, -3.58),
            (-5, -2.99),
        ],
        "fa274e",
    )
    tag.shape(
        [
            (-5.11, 0.52),
            (-3.51, 1.35),
            (3.51, 1.35),
            (5.11, 0.52),
            (5.11, -0.91),
            (4.14, -1.42),
            (3.07, -1.11),
            (2.41, -2.39),
            (0.89, -2.28),
            (0.14, -1.26),
            (-1.47, -1.39),
            (-2.19, -2.33),
            (-3.51, -1.85),
            (-4.17, -1.11),
            (-5.11, -0.84),
        ],
        "fffce8",
    )
    tag.shape(bar(0, 0.36, 0, 3.24, 1.95), "62fcff", "671747", 0.74)
    tag.shape(
        [(0, 2.91), (-1.51, 3.85), (-1.16, 4.74), (0.53, 5.61), (1.42, 4.16), (1.19, 3.44)],
        "ffdf14",
        "c22524",
        0.65,
    )
    for x in (-3.31, 3.31):
        tag.shape(oval(x, 1.16, 1.2, 1.06, 9), "ff3553", "9d143b", 0.58)


def _festival(tag):
    # Thin brass caps leave most of the height for the fluted red silk.
    edge = "64102a"
    tag.shape([(-0.82, -2.7), (0.82, -2.7), (1.63, -5.36), (-1.63, -5.36)], "ffc623", edge)
    tag.shape(oval(0, 0.74, 5.43, 3.44, 16), "ad012c", "56051d", 1.11)
    for x in (-3.5, 3.5):
        tag.shape(oval(x, 0.87, 1.17, 2.72, 10), "fa5832")
    tag.shape(oval(-0.08, 0.89, 1.61, 3.21, 12), "ff9e24")
    for y in (4.43, -2.66):
        tag.shape(bar(-2.86, y - 0.3, 2.86, y + 0.3, 1.1), "ffdc48", edge, 0.72)


def _farming(tag):
    # Three pairs on a tilted stalk, with the sunlit row on the left.
    tag.z += 0.57

    def sprig(points, color):
        tag.shape(_turn(points, -0.36), color, "4c4d16", 0.83)

    sprig(bar(-0.4, -5.86, 0, 4.43, 1.48), "a7c031")
    kernel = [(0.34, 0.03), (2.48, 0.26), (3.77, 1.82), (3.57, 2.51), (1.26, 1.99), (0.4, 1.19)]
    for y in [-3.11, -0.74, 1.68]:
        for sign, c in [(-1, "fff195"), (1, "f7970e")]:
            sprig([(x * sign, h * 0.96 + y) for x, h in kernel], c)
    sprig([(0, 2.76), (-1.38, 4.57), (0, 6.05), (1.42, 4.26)], "ffea65")


def _forest(tag):
    tag.shape(bar(-4.97, -4.7, 2.57, 2.09, 1.29), "c2e434", "123f25", 0.88)
    tag.shape(
        [
            (-3.67, -3.39),
            (-4.47, -0.8),
            (-3.65, 1.76),
            (-1.32, 3.52),
            (1.37, 4.02),
            (5.15, 5.03),
            (4.78, 1.04),
            (4.09, -1.3),
            (2.47, -3.09),
            (-0.17, -3.96),
        ],
        "458c20",
        "0e3c29",
        1.02,
    )
    tag.shape(
        [(-3.67, -3.39), (-4.32, -0.71), (-3.53, 1.79), (-1.32, 3.43), (1.73, 4.04), (5.1, 5), (1.04, 0.89)],
        "64ab25",
    )
    tag.shape(
        [
            (-4.21, -3.09),
            (-1.08, -0.31),
            (-1.81, 2.53),
            (-0.07, 0.54),
            (4.34, 4.08),
            (0.58, -0.05),
            (3.18, -1.17),
            (-0.66, -1.39),
            (-3.74, -4.05),
        ],
        "b3de69",
    )


def seasonal(tag, key):
    {
        "spring": _spring,
        "autumn": _autumn,
        "winter": _winter,
        "birthday": _birthday,
        "festival": _festival,
        "farming": _farming,
        "forest": _forest,
    }[key](tag)

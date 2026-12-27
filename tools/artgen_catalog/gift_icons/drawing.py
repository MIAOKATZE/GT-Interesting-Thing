"""Classic paper packages in right-handed coordinates, +Y up, +Z front.

ToolGT consumes ordinary GLB 2.0 triangles. All surfaces (including the
dark welts, folded satin, and embossed tags) are part of the model.
"""

import json
import struct
from collections import defaultdict

from math import cos, sin, tau

from .enamel import Tag, bar, burst, oval, tint
from .palette import fabric
from .technology import TIERS, mark
from .motifs import decorate


def srgb(h):
    v = int(h, 16) / 255
    return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4


def lin(c):
    return [srgb(c[i : i + 2]) for i in (0, 2, 4)] + [1.0]


def glb(path, faces):
    doc = {
        "asset": {"version": "2.0", "generator": "GTIT classic gift catalog"},
        "scene": 0,
        "scenes": [{"nodes": []}],
        "nodes": [],
        "meshes": [],
        "materials": [],
        "accessors": [],
        "bufferViews": [],
        "buffers": [],
    }
    data = bytearray()
    for i, ((key, c), verts) in enumerate(faces.items()):
        at = len(data)
        for v in verts:
            data.extend(struct.pack("<fff", *v))
        doc["materials"].append(
            {
                "name": key + "_" + c,
                "pbrMetallicRoughness": {
                    "metallicFactor": 0,
                    "roughnessFactor": 0.85,
                    "baseColorFactor": lin(c),
                },
                "doubleSided": True,
            }
        )
        doc["bufferViews"].append(
            {"buffer": 0, "byteOffset": at, "byteLength": len(data) - at, "target": 34962}
        )
        doc["accessors"].append(
            {
                "bufferView": i,
                "componentType": 5126,
                "count": len(verts),
                "type": "VEC3",
                "min": [min(v[j] for v in verts) for j in range(3)],
                "max": [max(v[j] for v in verts) for j in range(3)],
            }
        )
        doc["meshes"].append({"name": key, "primitives": [{"attributes": {"POSITION": i}, "material": i}]})
        doc["nodes"].append({"mesh": i, "name": f"{key}_{i:02d}"})
        doc["scenes"][0]["nodes"].append(i)
    doc["buffers"].append({"byteLength": len(data)})
    meta = json.dumps(doc, separators=(",", ":")).encode("utf8")
    meta += b" " * ((-len(meta)) % 4)
    path.write_bytes(
        struct.pack("<4sIIII", b"glTF", 2, 28 + len(meta) + len(data), len(meta), 0x4E4F534A)
        + meta
        + struct.pack("<II", len(data), 0x004E4942)
        + data
    )


class Package:
    def __init__(self):
        self.faces = defaultdict(list)

    def poly(self, m, points):
        for a, b in zip(points[1:], points[2:]):
            self.faces[m].extend((points[0], a, b))

    def box(self, name, color, x, y, z, w, h, d, top=None, side=None):
        points = [
            (x + sx * w / 2, y + sy * h / 2, z + sz * d / 2)
            for sz in (-1, 1)
            for sy in (-1, 1)
            for sx in (-1, 1)
        ]
        for ids, col in [
            ([4, 5, 7, 6], color),
            ([1, 0, 2, 3], color),
            ([5, 1, 3, 7], side or color),
            ([0, 4, 6, 2], side or color),
            ([6, 7, 3, 2], top or color),
            ([0, 1, 5, 4], color),
        ]:
            self.poly((name, col), [points[k] for k in ids])

    def panel(self, name, contour, z, d, color, edge):
        # Arbitrary simple front contour, triangulated without changing the visible boundary.
        def area(a, b, c):
            return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])

        if sum(x * v - y * u for (x, y), (u, v) in zip(contour, contour[1:] + contour[:1])) < 0:
            contour = contour[::-1]
        xy = contour[:]
        while len(xy) > 2:
            for i in range(len(xy)):
                a, b, c = xy[i - 1], xy[i], xy[(i + 1) % len(xy)]
                if area(a, b, c) <= 1e-9:
                    continue
                if any(
                    min(area(a, b, p), area(b, c, p), area(c, a, p)) >= -1e-9
                    for p in xy
                    if p not in (a, b, c)
                ):
                    continue
                self.poly((name, color), [(x, y, z + d) for x, y in (a, b, c)])
                self.poly((name, edge), [(x, y, z) for x, y in (c, b, a)])
                xy.pop(i)
                break
            else:
                raise ValueError(("non-simple polygon", xy))
        for (x, y), (u, v) in zip(contour, contour[1:] + contour[:1]):
            self.poly((name, edge), [(x, y, z), (u, v, z), (u, v, z + d), (x, y, z + d)])

    def shoulder(self, name, colour, intervals):
        # Continuous octagonal rims keep the folds visible on both the lid and the base.
        last = None
        for y, w, d, bevel, tone in intervals:
            ring = [
                (x, y, z)
                for x, z in (
                    (-w + bevel, d),
                    (w - bevel, d),
                    (w, d - bevel),
                    (w, -d + bevel),
                    (w - bevel, -d),
                    (-w + bevel, -d),
                    (-w, -d + bevel),
                    (-w, d - bevel),
                )
            ]
            if last is None:
                self.poly((name, tint(colour, tone)), ring[::-1])
            else:
                for i, f in enumerate([1, 0.96, 1.01, 0.98, 1, 1.03, 1.01, 1.16]):
                    j = (i + 1) % len(ring)
                    self.poly((name, tint(colour, tone * f)), [last[i], last[j], ring[j], ring[i]])
            last = ring
        self.poly((name, tint(colour, 1.19)), ring)

    def wing(self, sign, satin, knot, fold):
        # A folded fabric loop with broad highlights and a shaded return. Both
        # wings share the same bias, so the bow rests diagonally on the lid.
        sections = [
            (1.34, 22.48, 1.19, 1.92),
            (2.35, 22.65, 1.65, 2.45),
            (4.84, 24.4662, 3.59, 2.85),
            (7.48, 24.3125, 3.60, 2.81),
            (8.88, 23.45, 2.84, 2.49),
            (9.39, 23.42, 1.80, 1.82),
        ]
        shades = [tint(fold, 0.51), tint(fold, 0.81), satin, knot, tint(knot, 1.13), tint(knot, 1.22)]
        rails = [
            (-0.72, 0.86),
            (-0.35, 1.02),
            (0.34, 1.03),
            (0.88, 0.61),
            (1.00, -0.22),
            (0.71, -0.92),
            (-0.42, -1.00),
            (-1.00, -0.12),
            (-0.91, 0.52),
        ]
        tones = [
            [0, 1, 2, 3, 2, 1, 0, 0, 1],
            [1, 3, 3, 3, 2, 1, 1, 0, 1],
            [0, 2, 4, 5, 4, 2, 1, 0, 0],
            [0, 2, 3, 4, 3, 2, 1, 0, 0],
            [0, 1, 2, 3, 2, 1, 0, 0, 0],
        ]

        def frame(x, y, z):
            return (x * sign * 0.9877 + 0.1564 * z, y, z * 0.9877 - 0.1564 * x * sign - 0.21)

        for i, (x, y, h, d) in enumerate(sections):
            loop = [frame(x, y + s * h, z * d) for s, z in rails]
            if i:
                for j, c in enumerate(tones[i - 1]):
                    k = (j + 1) % len(loop)
                    self.poly(("BowLoop", shades[c]), [prev[j], prev[k], loop[k], loop[j]])
            else:
                self.poly(("BowLoop", fold), loop)
            prev = loop
        lip = [frame(9.39, 23.42 + s * 1.14, z * 1.20) for s, z in rails]
        inside = [frame(8.04, 23.42 + s * 1.12, z * 1.15) for s, z in rails]
        for i in range(len(rails)):
            self.poly(("BowReturn", shades[1]), [loop[i - 1], loop[i], lip[i], lip[i - 1]])
            self.poly(("BowLining", shades[0]), [lip[i - 1], lip[i], inside[i], inside[i - 1]])
        self.poly(("BowLining", tint(fold, 0.41)), inside[::-1])

    def make(self, key, wrap):
        paper, lid, top = wrap.paper, wrap.lid, wrap.top
        fold = "ffbc10" if key == "achievement" else lid
        band, side, edge, upper, front, ribbon, satin, loop, shade, tie, knot, light, gather = fabric(
            wrap.ribbon
        )
        self.shoulder(
            "GoldPaper",
            paper,
            [
                (0, 11.2, 11.04, 0.6, 0.64),
                (0.64, 11.6, 11.44, 0.55, 0.78),
                (13.50, 11.6, 11.44, 0.55, 1),
                (15.35, 11.6, 11.44, 0.55, 0.59),
            ],
        )
        self.shoulder(
            "SlipLid",
            lid,
            [
                (15.0, 12.03, 11.89, 0.4, 0.75),
                (15.32, 12.3, 12.08, 0.49, 0.96),
                (20.4, 12.3, 12.08, 0.49, 1),
                (20.83, 12.11, 11.89, 0.44, 1.10),
            ],
        )
        self.box("GoldenFold", fold, 0, 20.803, 0, 23.89, 0.12, 23.57, top=top)
        self.box("SideRibbon", band, 0, 7.46, 0, 23.54, 15.1, 4.76, side=side)
        self.box("LidRibbon", edge, 0, 18.1, 0, 24.96, 5.86, 4.81, top=upper, side=side)
        self.box("FrontRibbon", front, 0, 20.13, 0, 4.54, 1.99, 24.62, top=ribbon)
        for sign in (-1, 1):
            self.wing(sign, satin, loop, shade)
        for material, verts in self.faces.items():
            if material[0].startswith("Bow"):
                verts[:] = [(x * 1.042, y + 0.18 - (abs(x) - 5) * 0.076, z + 0.105 * x) for x, y, z in verts]
        self.box("Tie", tie, 0, 22.46, 0, 5.0, 3.55, 6.18)
        self.box("Knot", knot, 0, 23.12, 0.14, 4.07, 3.69, 5.6, top=light)
        self.box("Fold", gather, -0.62, 23.75, 3.01, 2.1, 1.5, 0.25)
        if key == "achievement":
            self.medal()
        else:
            self.box("BandTurn", band, 0, 17.17, 0, 4.54, 4.59, 24.68)
            self.box("ClaspShadow", shade, 0, 14.95, 0, 4.58, 0.97, 24.37)
            if key in TIERS:
                mark(self, key)
            else:
                self.box("PendantTie", tint(band, 0.79), 0, 12.27, 11.77, 1.69, 5.48, 0.82)
                self.pendant(key, wrap.mount)
        return self

    def medal(self):
        self.box("LoopTie", "ffb20f", 0, 15.44, 12.14, 2.43, 5.23, 0.46)
        self.box("Link", "865316", 0, 10.61, 12.07, 1.4, 2.56, 1.04)

        def bezel(name, y, z, levels, colors, close=True):
            rings = []
            for x1, y1, d in levels:
                rings.append([(a, b, d + z) for a, b in oval(0, y, x1, y1, 12)])
            for u, v, c in zip(rings, rings[1:], colors):
                for i in range(12):
                    self.poly((name, c), [u[i - 1], u[i], v[i], v[i - 1]])
            if close:
                self.poly((name, colors[-1]), rings[-1])
                self.poly((name, colors[0]), rings[0][::-1])

        bezel(
            "RedLoop",
            15.38,
            11.89,
            [
                (4.38, 4.25, 0),
                (4.38, 4.25, 0.77),
                (3.28, 3.37, 1.03),
                (1.70, 2.53, 1.03),
                (1.49, 2.37, 0.71),
                (1.49, 2.37, 0),
                (4.38, 4.25, 0),
            ],
            ["5e190d", "71100a", "b20c10", "8e0d08", "550f0a", "711306"],
            False,
        )
        bezel(
            "Medallion",
            7.52,
            11.58,
            [(4.41, 4.45, 0), (4.41, 4.45, 0.64), (3.19, 3.43, 0.94), (2.88, 2.92, 1.02)],
            ["71380c", "6c390f", "c1790d", "ffc131"],
        )
        self.panel(
            "Glint",
            [(-2.62, 7.2), (-1.2, 7.32), (1.20, 10.08), (-0.78, 10.01), (-2.44, 8.6)],
            12.59,
            0.065,
            "ffed7d",
            "ffdb5a",
        )

    def pendant(self, key, mount):
        dx, dy, sc = mount
        tag = Tag(self, 0.28 + dx * 0.5, 8.02 + dy * 0.44, 11.81, 0.96 * sc)
        if key == "steam":
            for k in range(8):
                a = k * tau / 8
                tag.shape(
                    bar(cos(a) * 3.87, sin(a) * 3.87, cos(a) * 5.36, sin(a) * 5.36, 2.65),
                    "ffdfb5",
                    "6e2e1c",
                    0.53,
                )
            tag.shape(oval(0, 0, 5.04, 5.11, 16), "ffe4c1")
            tag.shape(oval(0, 0, 2.87, 2.88, 12), "af4422", "84351d", 0.63)
        elif key == "energy":
            tag.shape(
                [
                    (-0.45, 5.85),
                    (4.93, 5.91),
                    (0.75, 1.53),
                    (4.83, 1.53),
                    (-4.74, -6.17),
                    (-1.04, -0.77),
                    (-5.04, -0.77),
                ],
                "ffbe12",
                "724600",
                0.93,
            )
            tag.shape([(-0.45, 5.85), (4.93, 5.91), (-1.12, 1.50), (-4.4, -0.72)], "ffe552")
        elif key in ("festival", "birthday", "decor"):
            tag.scale = 0.99
            decorate(tag, key)
        elif key == "magic":
            tag.shape(burst(5, 7.11, 3.13), "ffc221", "562543", 0.88)
            tag.shape(
                [(-6.12, 2.03), (-1.93, 2.45), (0, 6.49), (0.18, 0.52), (-4.15, -5.22), (-3.01, -0.91)],
                "ffde6b",
            )
        elif key == "ae":
            tag.shape([(0, 6.36), (5.01, 0), (0, -6.39), (-5.01, 0)], "9851db", "241634", 0.97)
            tag.shape([(-4.12, 0), (0, 5.59), (0, -5.56)], "a574e2")
            tag.shape([(-4.12, 0), (0, 5.59), (0, 1.27)], "c393f1")
        elif key == "food":
            tag.shape(
                [
                    (-5.73, 1.93),
                    (-4.81, 4.23),
                    (-2.67, 5.47),
                    (0, 2.15),
                    (2.46, 5.36),
                    (4.82, 4.11),
                    (5.65, 1.71),
                    (5.45, -0.81),
                    (0, -5.90),
                    (-5.11, -1.01),
                ],
                "de0b19",
                "781128",
                0.9,
            )
            tag.shape([(-4.92, 1.33), (-4.18, 3.84), (-2.53, 4.26), (-1.22, 3.47), (-3.44, 1.18)], "ff6250")
        elif key == "admin":
            tag.shape(
                [(-5.09, 3.60), (0, 5.51), (5.09, 3.60), (4.80, -1.99), (0, -6.18), (-4.80, -1.99)],
                "ae5814",
                "3c220e",
                0.85,
            )
            tag.shape([(-5.09, 3.60), (0, 5.51), (0, -6.18), (-4.80, -1.99)], "ffd379")
        elif key == "space":
            tag.shape(burst(4, 6.71, 2.14), "cbd9ff", "131439", 0.8)
            tag.shape([(0, 6.12), (-1.41, 1.41), (-6.13, 0), (-0.61, -0.55)], "fffafe")
        elif key == "team":
            for dx, dy in [(-4.16, -2.34), (3.77, 1.72)]:
                tag.shape(oval(dx, dy - 0.52, 3.11, 2.67), "bcebff", "145498", 0.64)
                for x, y in [(-2.32, 1.94), (0.02, 3.1), (2.29, 1.93)]:
                    tag.shape(oval(x + dx, y + dy, 1.07, 1.42, 9), "c4eaff", "1c5297", 0.59)
        elif key == "mail":
            self.box("End", "b41115", 0, 3.64, 11.68, 4.2, 7.35, 0.44)
            tag.shape(oval(0, 0, 5.75, 5.84, 14), "b01015", "5e0d17", 0.89)
            tag.shape(oval(0, 0.15, 4.68, 4.78, 14), "d1121a")
            tag.shape(oval(0, -1.04, 2.72, 1.78), "9b0a17")
            for x, y in [(-2.38, 1.32), (0, 2.28), (2.32, 1.36)]:
                tag.shape(oval(x, y, 1, 1.17, 9), "9b0a17")
        elif key == "summer":
            tag.shape(burst(8, 6.93, 4.03), "ffe138", "d28a05", 0.57)
            tag.shape(oval(0, 0.13, 3.77, 3.83), "ffc519")
            tag.shape(oval(-1.03, 1.14, 2.12, 2.07), "fff47e")
        elif key == "lottery":
            tag.shape(
                [
                    (-6.81, 1.53),
                    (5.44, 5.59),
                    (6.29, 3.68),
                    (5.27, 2.51),
                    (5.93, 0.78),
                    (7.38, 0.63),
                    (7.72, -1.61),
                    (-5.18, -5.49),
                    (-5.84, -3.44),
                    (-4.71, -2.29),
                    (-5.27, -0.65),
                    (-6.77, -0.43),
                ],
                "ffb429",
                "571438",
                0.82,
            )
            tag.shape([(-6.55, 1.67), (5.41, 5.35), (5.78, 3.29), (-6.11, -0.52)], "ffd65d")
            tag.shape(oval(1.12, 0.4, 1.61, 1.62), "ffdf79")
        elif key == "trade":
            tag.shape(oval(0, 0, 5.18, 5.59), "d27809", "783605", 1.05)
            tag.shape(oval(-0.24, 0.23, 4.43, 4.88), "faae23")
            tag.shape([(-4.01, 1.05), (-3.11, 3.42), (-0.21, 4.88), (2.12, 4.45), (-3.37, -1.39)], "ffcf40")
        else:
            decorate(tag, key)

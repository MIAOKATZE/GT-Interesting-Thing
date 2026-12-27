"""Enamel reliefs. Local +Y goes up, with the origin at the centre of the front panel."""

from math import cos, sin, hypot, pi, tau


def oval(x, y, w, h, n=12):
    return [(x + w * cos(i * tau / n), y + h * sin(i * tau / n)) for i in range(n)]


def burst(n, outer, inner, phase=pi / 2):
    return [
        (cos(phase + i * pi / n) * r, sin(phase + i * pi / n) * r) for i, r in enumerate([outer, inner] * n)
    ]


def bar(x, y, u, v, width):
    size = width / (2 * hypot(v - y, u - x))
    dx, dy = (v - y) * size, (x - u) * size
    return [(x + dx, y + dy), (u + dx, v + dy), (u - dx, v - dy), (x - dx, y - dy)]


def tint(value, factor):
    return "".join(f"{min(255, round(int(value[i:i+2],16)*factor)):02x}" for i in (0, 2, 4))


class Tag:
    """Emboss a front plate with a continuous raised rim and coloured enamel inlays."""

    def __init__(self, box, x, y, z, scale=1.0):
        self.box = box
        self.x, self.y, self.z = x, y, z
        self.scale = scale
        self.base = z - 0.34

    def shape(self, points, color, border=None, width=0.87):
        xy = [(self.x + x * self.scale, self.y + y * self.scale) for x, y in points]
        if border:
            # Rounded joins at the ends of a die-cut rim keep concave motifs legible.
            r = width * self.scale
            for (x, y), (u, v) in zip(xy, xy[1:] + xy[:1]):
                self.box.panel(
                    "Setting", bar(x, y, u, v, r * 2), self.base, self.z + 0.01 - self.base, border, border
                )
                self.box.panel(
                    "Setting", oval(x, y, r, r, 6), self.base, self.z + 0.01 - self.base, border, border
                )
        self.box.panel("Enamel", xy, self.base, self.z + 0.08 - self.base, color, border or tint(color, 0.8))
        self.z += 0.095

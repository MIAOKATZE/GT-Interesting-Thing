"""The two sizes have distinct masters. A chest must have a solid, outlined body."""
import struct
import unittest

from tools.artgen_catalog.signin_chests import DEST, ICONS, generate


class SignInChestTests(unittest.TestCase):
    def test_shipped_sprites_match_their_native_grid(self):
        icons = dict(generate())
        self.assertEqual(set(icons), {"streak", "total", "chest_7", "chest_14", "chest_30"})
        self.assertEqual(len(set(icons.values())), len(icons))
        for name, png in icons.items():
            with self.subTest(name=name):
                size = 16 if name in ("streak", "total") else 24
                self.assertEqual((size, size, 8, 6), struct.unpack_from(">IIBB", png, 16))
                self.assertEqual((DEST / (name + ".png")).read_bytes(), png)

    def test_solid_bodies_and_continuous_rims(self):
        for name, (rows, _) in ICONS.items():
            with self.subTest(name=name):
                # A complete centre column connects every filled row.
                centre = "".join(line[len(line) // 2] for line in rows).strip(".")
                self.assertNotIn(".", centre)
                self.assertEqual(len(centre), sum(bool(line.strip(".")) for line in rows))
                for axis in (rows, map("".join, zip(*rows))):
                    for line in axis:
                        span = line.strip(".")
                        if span:
                            self.assertNotIn(".", span)
                            self.assertEqual((span[0], span[-1]), ("#", "#"))

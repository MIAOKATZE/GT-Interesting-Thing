"""Classic gifts ship as static item sprites. No renderer or private workspace is needed here."""
import hashlib
import json
from pathlib import Path
import re
import struct
import unittest

from tools.artgen_catalog.gift_icons.drawing import Package
from tools.artgen_catalog.gift_icons.palette import WRAPS, labels
from tools.artgen_catalog.gift_icons.technology import TIERS


ROOT = Path(__file__).resolve().parents[2]
TOOL = ROOT / "tools/artgen_catalog/gift_icons"
GIFTS = ROOT / "src/main/resources/assets/gtit/textures/items/gifts"
CATALOG = ROOT / "src/main/java/com/miaokatze/gtit/gift/GiftIconCatalog.java"


class ClassicGiftTests(unittest.TestCase):
    def test_registration_order_is_independent_of_review_board_order(self):
        src = CATALOG.read_text("utf-8")
        keys = re.findall(r'"(\w+)"', re.search(r"\bKEYS\s*=\s*\{([^}]+)\}", src).group(1))
        defaults = re.findall(r'"(\w+)"', re.search(r"\bDEFAULT_KEYS\s*=\s*\{([^}]+)\}", src).group(1))
        self.assertEqual(["starter", "steam", *TIERS], defaults)
        self.assertEqual("cat_snack", keys[32])
        self.assertEqual(list(WRAPS), keys[:32] + keys[33:])
        cells = [wrap.cell for wrap in WRAPS.values()]
        self.assertEqual(list(range(1, 33)), sorted(cells[:32]))
        self.assertTrue(all(cell is None for cell in cells[32:]))
        self.assertEqual(9, WRAPS["ae"].cell)
        self.assertEqual(27, WRAPS["festival"].cell)
        self.assertNotIn("cat_snack", WRAPS)

    def test_every_gift_has_its_own_solid_motif_on_the_front_panel(self):
        reliefs = set()
        for key, wrap in WRAPS.items():
            with self.subTest(key=key):
                model = Package().make(key, wrap)
                mount, motif = ("RedLoop", "Medallion") if key == "achievement" else ("Setting", "Enamel")
                self.assertTrue({"SlipLid", "BowLoop", "Knot", mount} <= {part for part, _ in model.faces})
                vertices = [p for (part, _), points in model.faces.items() if part == motif for p in points]
                self.assertTrue(vertices)
                self.assertEqual(0, len(vertices) % 3)
                xs, ys, zs = zip(*vertices)
                # The relief stays on the panel and projects beyond the wrapping paper.
                paper = [p for (part, _), points in model.faces.items() if part == "GoldPaper" for p in points]
                px, py, pz = zip(*paper)
                self.assertTrue(min(px) < min(xs) < max(xs) < max(px))
                self.assertTrue(min(py) < min(ys) < max(ys) < max(py))
                self.assertGreater(max(zs), max(pz))
                self.assertLess(min(zs), max(zs))
                # A palette swap or a translated duplicate is not a new motif.
                left, bottom = min(xs), min(ys)
                reliefs.add(frozenset((round(x - left, 4), round(y - bottom, 4)) for x, y, _ in vertices))
        self.assertEqual(len(WRAPS), len(reliefs))

    def test_voltage_letters_share_a_baseline_on_the_box_face(self):
        for key, tier in TIERS.items():
            with self.subTest(tier=tier):
                model = Package().make(key, WRAPS[key])
                letters = {}
                for (part, _), points in model.faces.items():
                    if part.startswith("Letter"):
                        letters.setdefault(part.removeprefix("Letter"), []).extend(points)
                self.assertEqual(list(tier), sorted(letters, key=lambda ch: min(x for x, _, _ in letters[ch])))
                # Align in box coordinates. A screen-aligned label would slope across the paper.
                reference = [y for _, y, _ in letters[tier[0]]]
                for ch, points in letters.items():
                    ys = [y for _, y, _ in points]
                    self.assertAlmostEqual(min(reference), min(ys), msg=ch)
                    if ch.isupper():
                        self.assertAlmostEqual(max(reference), max(ys), msg=ch)
                    else:
                        self.assertLess(max(ys), max(reference), msg=ch)

    def test_icon_and_item_names_agree_in_both_languages(self):
        for locale in ("zh_CN", "en_US"):
            path = ROOT / f"src/main/resources/assets/gtit/lang/{locale}.lang"
            names = dict(line.split("=", 1) for line in path.read_text("utf-8").splitlines() if "=" in line)
            icons = labels(ROOT, locale)
            for key in (*WRAPS, "cat_snack"):
                with self.subTest(locale=locale, key=key):
                    self.assertEqual(icons[key], names[f"item.{key}_gift.name"])
                    if key not in ("starter", "cat_snack"):
                        self.assertEqual(icons[key], names[f"gtit.{key}_gift.name"])

    def test_public_icons_and_starter_fallback_match_the_render_manifest(self):
        icons = json.loads((TOOL / "manifest.json").read_text("utf-8"))["icons"]
        self.assertEqual(list(WRAPS), [icon["key"] for icon in icons])
        self.assertEqual(len(WRAPS), len({icon["sha256"] for icon in icons}))
        self.assertEqual(set(WRAPS), {path.stem for path in GIFTS.glob("*.png")})
        zh, en = labels(ROOT, "zh_CN"), labels(ROOT, "en_US")
        for icon in icons:
            key = icon["key"]
            with self.subTest(key=key):
                path = GIFTS / f"{key}.png"
                self.assertEqual(path, ROOT / icon["png"])
                self.assertEqual(f"gtit:gifts/{key}", icon["resource"])
                self.assertEqual((zh[key], en[key]), (icon["label_zh"], icon["label_en"]))
                self.assertEqual((24, 24, 1, 0), tuple(icon[k] for k in ("width", "frame_height", "frames", "frametime")))
                self.assertFalse(path.with_suffix(".png.mcmeta").exists())
                png = path.read_bytes()
                self.assertEqual(hashlib.sha256(png).hexdigest(), icon["sha256"])
                self.assertEqual(b"\x89PNG\r\n\x1a\n", png[:8])
                self.assertEqual((24, 24, 8, 6), struct.unpack_from(">IIBB", png, 16))
        self.assertEqual((GIFTS / "starter.png").read_bytes(), (GIFTS.parent / "starter_gift.png").read_bytes())

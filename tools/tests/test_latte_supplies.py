"""Check bundled trades, localized hover text and the optional private icon pack."""
import json
from pathlib import Path
import re
import struct
import unittest


ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/gtit"
JAVA = ROOT / "src/main/java/com/miaokatze/gtit"
TEXTURES = ROOT / "plan/latte/runtime/assets/gtit/textures"
SUPPLIES = ("cookie", "treat", "pack", "frame", "sentinel")
CHARMS = ("bell", "ribbon", "star", "magnet", "plume", "knot", "basket",
          "dew", "pearl", "lens", "clover", "scarf", "maple", "pouch", "honey",
          "brewer", "grinder", "frother", "flask", "preserve", "reserve")
NUTRITION = {"dried": 4, "fillet": 5, "custard": 6, "roll": 7, "onigiri": 8, "wafer": 3}
CAFE = ("roast", "cream", *NUTRITION)
ITEMS = (*CHARMS, *SUPPLIES, "shield", *CAFE)


class LatteSupplyTests(unittest.TestCase):
    def test_shop_keeps_trade_ids_costs_and_exclusive_items(self):
        trades = json.loads((ASSETS / "bqtrades/base_trades.json").read_text("utf-8"))["trades"]
        self.assertNotIn("MIAO110", {trade["id"] for trade in trades})
        self.assertFalse(any(trade["tabId"] == 3 and trade["orderId"] == 25 for trade in trades))
        sales = []
        for trade in trades:
            for output in trade["toItems"]:
                coffee = trade["id"] == "MIAO111"
                if not coffee and not output["item"].startswith("gtit:latte_"):
                    continue
                kind = output["item"] if coffee else output["item"].removeprefix("gtit:latte_")
                self.assertEqual(3, trade["tabId"])
                self.assertFalse(trade["fromItems"])
                self.assertEqual([output], trade["toItems"])
                # GT metaitem.01 has dust in bank 2 and Coffee at material ID 888.
                self.assertEqual(2888 if coffee else 0, output["meta"])
                self.assertIsNone(output["nbtBase64"])
                self.assertEqual((0, -1, ""), (trade["cooldown"], trade["maxTrades"], trade["bqQuestId"]))
                self.assertEqual(1, sum(row["id"] == trade["id"] for row in trades))
                self.assertEqual(1, sum(row["tabId"] == 3 and row["orderId"] == trade["orderId"] for row in trades))
                price = trade["currency"]
                sales.append((trade["id"], trade["orderId"], kind, price["type"], price["amount"], output["amount"]))
        self.assertCountEqual(sales, [
            ("MIAO98", 13, "box", "shimmeringNeko", 4, 1),
            ("MIAO99", 14, "bell", "shimmeringNeko", 1, 1),
            ("MIAO100", 15, "ribbon", "shimmeringNeko", 8, 1),
            ("MIAO101", 16, "star", "shimmeringNeko", 12, 1),
            ("MIAO102", 17, "cookie", "neko", 2, 1),
            ("MIAO103", 18, "treat", "shimmeringNeko", 1, 2),
            ("MIAO104", 19, "pack", "shimmeringNeko", 1, 1),
            ("MIAO105", 20, "honey", "shimmeringNeko", 2, 1),
            ("MIAO106", 21, "maple", "neko", 24, 1),
            ("MIAO107", 22, "dew", "shimmeringNeko", 3, 1),
            ("MIAO108", 23, "knot", "shimmeringNeko", 4, 1),
            ("MIAO109", 24, "pearl", "shimmeringNeko", 4, 1),
            ("MIAO111", 26, "gregtech:gt.metaitem.01", "neko", 2, 1),
            ("MIAO112", 27, "roast", "neko", 4, 4),
            ("MIAO113", 28, "grinder", "neko", 16, 1),
            ("MIAO114", 29, "frother", "neko", 32, 1),
            ("MIAO115", 30, "flask", "shimmeringNeko", 3, 1),
            ("MIAO116", 31, "preserve", "shimmeringNeko", 6, 1),
            ("MIAO117", 32, "reserve", "shimmeringNeko", 10, 1),
        ])

    def test_shop_exchange_direction_and_grinder_break_even(self):
        offers = {t["id"]: t for t in json.loads((ASSETS / "bqtrades/base_trades.json").read_text("utf-8"))["trades"]}
        for code, currency, cost, item, amount in (
            ("MIAO26", "neko", 64, "gtit:shimmering_neko_coin", 1),
            ("MIAO28", "shimmeringNeko", 1, "gtit:neko_coin", 56),
        ):
            offer = offers[code]
            self.assertEqual({"type": currency, "amount": cost}, offer["currency"])
            self.assertFalse(offer["fromItems"])
            output, = offer["toItems"]
            self.assertEqual((item, amount), (output["item"], output["amount"]))

        def cost(code, servings=1):
            offer = offers[code]
            pack = offer["toItems"][0]["amount"]
            self.assertEqual("neko", offer["currency"]["type"])
            return ((servings + pack - 1) // pack) * offer["currency"]["amount"]

        # The shop sells beans in whole packs, so compare full batches.
        def savings(cups):
            return cost("MIAO111", cups) - cost("MIAO113") - cost("MIAO112", cups)

        self.assertTrue(all(savings(i) < 0 for i in range(1, 16)))
        self.assertEqual(0, savings(16))
        self.assertEqual(4, savings(20))

    def test_charm_registration_and_recipe_inventory(self):
        # Source inventory only. The actual matching and consumption checks need a live game.
        registrar = (JAVA / "register/ItemRegistrar.java").read_text("utf-8")
        registered = re.findall(r"Latte(\w+)\.setAndRegister\(\(\) -> new LatteCharm\(LatteCharm.Kind\.(\w+)\)", registrar)
        self.assertCountEqual(registered, [(kind.capitalize(), kind.upper()) for kind in CHARMS])
        supplies = re.findall(r"Latte(\w+)\.setAndRegister\(\(\) -> new LatteSupply\(LatteSupply.Kind\.(\w+)\)", registrar)
        self.assertCountEqual(supplies, [(kind.capitalize(), kind.upper()) for kind in SUPPLIES])
        recipes = (JAVA / "recipe/LatteSupplyRecipes.java").read_text("utf-8")
        crafted = re.findall(r"(?:addShapedRecipe|new ShapedOreRecipe)\(\s*GTITItemList\.Latte(\w+)\.get\((\d+)\)", recipes)
        self.assertCountEqual(crafted, [
            ("Pack", "1"), ("Plume", "1"), ("Clover", "1"), ("Scarf", "1"), ("Shield", "1"),
            ("Roast", "6"), ("Cream", "3"), ("Dried", "2"), ("Fillet", "2"), ("Custard", "2"),
            ("Roll", "2"), ("Onigiri", "2"), ("Wafer", "3"),
        ])
        assembled = re.findall(r"assemble\(\s*GTITItemList\.Latte(\w+),\s*(\d+),\s*(\d+),", recipes)
        self.assertCountEqual(assembled, [
            ("Sentinel", "1", "200"), ("Frame", "3", "300"),
            ("Magnet", "4", "200"), ("Basket", "5", "200"), ("Lens", "6", "200"), ("Pouch", "7", "200"),
            ("Brewer", "8", "300"),
        ])

    def test_cafe_ingredients_are_separate_from_the_six_snacks(self):
        registrar = (JAVA / "register/ItemRegistrar.java").read_text("utf-8")
        registered = re.findall(r"Latte(\w+)\.setAndRegister\(\(\) -> new LatteCafe\(LatteCafe.Kind\.(\w+)\)", registrar)
        self.assertCountEqual(registered, [(kind.capitalize(), kind.upper()) for kind in CAFE])
        cafe = (JAVA / "latte/LatteCafe.java").read_text("utf-8")
        entries = re.findall(r"(\w+)\(GTITItemList\.Latte(\w+), (\d+)\)", cafe)
        self.assertCountEqual(entries, [(k.upper(), k.capitalize(), str(NUTRITION.get(k, 0))) for k in CAFE])

    def test_names_and_soldier_growth_in_both_tooltip_modes(self):
        for language in ("zh_CN", "en_US"):
            names = (ASSETS / "lang" / f"{language}.lang").read_text("utf-8").splitlines()
            entries = json.loads((ASSETS / "tooltip" / f"{language}.json").read_text("utf-8"))["items"]
            self.assertCountEqual(
                [e["id"] for e in entries if e["id"].startswith("gtit:latte_")],
                [f"gtit:latte_{kind}" for kind in ("box", *ITEMS)],
            )
            for kind in ITEMS:
                with self.subTest(language=language, kind=kind):
                    key = f"item.latte_{kind}.name="
                    self.assertEqual(1, sum(s.startswith(key) and bool(s[len(key):].strip()) for s in names))
                    item, = (e for e in entries if e["id"] == f"gtit:latte_{kind}")
                    for mode in ("common", "quick"):
                        tier = item["tiers"][mode]
                        self.assertEqual("credit", tier[-1]["role"])
                        body = " ".join(line["text"] for line in tier[:-1])
                        self.assertTrue(body.strip())
                        if kind in CHARMS and mode == "common":
                            self.assertIn("8 件" if language == "zh_CN" else "8 different charms", body)
                        if kind in NUTRITION:
                            restore = "点饥饿值" if language == "zh_CN" else "hunger points"
                            self.assertIn(f"{NUTRITION[kind]} {restore}", body)
                        if kind == "clover":
                            self.assertIn("30", body)
                            self.assertIn("后退" if language == "zh_CN" else "retreat", body)
                        if kind == "scarf":
                            self.assertIn("50%", body)
                            self.assertIn("退避" if language == "zh_CN" else "retreat", body)
                        if kind == "shield":
                            self.assertIn("50%", body)
                            self.assertIn("冲击" if language == "zh_CN" else "impact", body)
                            self.assertIn("耐久" if language == "zh_CN" else "durability", body)
                        if kind == "sentinel":
                            self.assertIn("100", body)
                            self.assertIn("25%", body)
                            self.assertIn("猫猫饼干" if language == "zh_CN" else "Kitty Biscuit", body)
                        if kind == "cookie":
                            self.assertIn("守望徽章" if language == "zh_CN" else "Sentinel Badge", body)

    def test_ring_and_core_icons(self):
        items = ASSETS / "textures/items"
        paths = [*items.glob("ring_*.png"), items / "float_core.png", items / "electric_float_core.png",
                 items / "telekinesis_ore_scanner_core.png"]
        self.assertEqual(11, len(paths))
        self.check_sprites(items, {p.name: 24 for p in paths})

    @unittest.skipUnless(TEXTURES.is_dir(), "private Latte assets absent in public checkout")
    def test_private_icons_are_distinct_rgba_sprites(self):
        # The inventory parcel and the placed block have separate art. The Cat Totem appears only on activation.
        icons = [f"items/latte/latte_{kind}.png" for kind in ("box", *ITEMS)]
        icons.append("items/latte/cat_snack_gift.png")
        prefix = "assets/gtit/textures/"
        bundle = (ROOT / "gradle/latte-runtime.txt").read_text("utf-8").splitlines()
        self.assertCountEqual(icons, [p[len(prefix):] for p in bundle if p.startswith(prefix + "items/latte/")])
        self.check_sprites(TEXTURES, dict.fromkeys(
            [*icons, "blocks/latte/box.png", "blocks/latte/lid.png", "latte/ward.png"], 16))

    def check_sprites(self, root, sizes):
        seen = {}
        for path, edge in sizes.items():
            with self.subTest(path=path):
                sprite = (root / path).read_bytes()
                self.assertTrue(sprite.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"))
                self.assertEqual((edge, edge, 8, 6), struct.unpack_from(">IIBB", sprite, 16))
                self.assertIsNone(seen.get(sprite), f"{path} duplicates {seen.get(sprite)}")
                seen[sprite] = path

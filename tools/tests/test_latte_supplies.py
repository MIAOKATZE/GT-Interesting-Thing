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
        # In page order. Coffee gear stays in GTIT. Supplies have their own permanent shelf.
        expected = {
            3: [
                (111, "gregtech:gt.metaitem.01", 2, 1, 0), (112, "roast", 4, 4, 0),
                (113, "grinder", 16, 1, 0), (114, "frother", 32, 1, 0),
                (115, "flask", 3, 1, 0), (116, "preserve", 6, 1, 0), (117, "reserve", 10, 1, 0),
            ],
            80: [
                (98, "box", 4, 1, 0), (99, "bell", 1, 1, 0), (100, "ribbon", 8, 1, 0),
                (101, "star", 12, 1, 0), (102, "cookie", 2, 1, 0), (103, "treat", 1, 2, 0),
                (751901, "cream", 4, 6, 4), (751902, "dried", 4, 8, 4), (751903, "fillet", 6, 8, 4),
                (751904, "custard", 6, 8, 4), (751905, "roll", 6, 8, 4), (751906, "onigiri", 8, 8, 4),
                (751907, "wafer", 4, 12, 4), (104, "pack", 1, 1, 0), (751913, "frame", 24, 1, 12),
                (105, "honey", 2, 1, 0), (106, "maple", 24, 1, 0), (107, "dew", 3, 1, 0),
                (108, "knot", 4, 1, 0), (109, "pearl", 4, 1, 0), (751908, "plume", 12, 1, 8),
                (751909, "clover", 12, 1, 8), (751910, "scarf", 12, 1, 8), (751911, "shield", 16, 1, 8),
                (751912, "sentinel", 24, 1, 12), (751914, "magnet", 12, 1, 12), (751915, "basket", 14, 1, 12),
                (751916, "lens", 16, 1, 12), (751917, "pouch", 14, 1, 12), (751918, "brewer", 14, 1, 12),
            ],
        }
        shiny = {98, 99, 100, 101, 103, 104, 105, 107, 108, 109, 115, 116, 117}
        self.assertCountEqual(
            [t["id"] for t in trades for item in t["toItems"]
             if item["item"].startswith("gtit:latte_") or t["id"] == "MIAO111"],
            [f"MIAO{code}" for page in expected.values() for code, *_ in page],
        )
        for page, offers in expected.items():
            for order, (code, kind, cost, amount, hours) in enumerate(offers, 15 if page == 3 else 0):
                trade, = (t for t in trades if t["id"] == f"MIAO{code}")
                self.assertEqual([trade], [t for t in trades if t["tabId"] == page and t["orderId"] == order])
                self.assertEqual((hours * 3600, -1, ""), (trade["cooldown"], trade["maxTrades"], trade["bqQuestId"]))
                self.assertEqual({"type": "shimmeringNeko" if code in shiny else "neko", "amount": cost},
                                 trade["currency"])
                self.assertEqual([{"item": "gtit:latte_pack", "meta": 0, "amount": 1, "nbtBase64": None}]
                                 if kind == "frame" else [], trade["fromItems"])
                output, = trade["toItems"]
                self.assertEqual(kind if code == 111 else "gtit:latte_" + kind, output["item"])
                self.assertEqual(2888 if code == 111 else 0, output["meta"])
                self.assertEqual(amount, output["amount"])
                self.assertIsNone(output.get("nbtBase64"))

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

    def test_cafe_machine_routes_cover_all_eight_handcrafted_products(self):
        source = (JAVA / "recipe/LatteSupplyRecipes.java").read_text("utf-8")
        self.assertEqual(1, source.count("foodProcessing();"))
        routes = {}
        for recipe in re.findall(r"GTValues\.RA\.stdBuilder\(\)([^;]+);", source):
            product = re.search(r"itemOutputs\(GTITItemList\.Latte(\w+)\.get\((\d+)\)\)", recipe)
            if not product:
                continue
            name, amount = product.groups()
            self.assertNotIn(name, routes)
            machine, = re.findall(r"addTo\(RecipeMaps\.(\w+)Recipes\)", recipe)
            tier, = re.findall(r"eut\(TierEU\.RECIPE_(\w+)\)", recipe)
            ticks, = re.findall(r"duration\((\d+)\)", recipe)
            circuit = re.findall(r"(?:circuit|getIntegratedCircuit)\((\d+)\)", recipe)
            fluids = re.findall(r"Materials\.(\w+)\.getFluid\((\d+)\)", recipe)
            self.assertNotIn("bucket", recipe)
            routes[name.lower()] = (machine, tier, int(amount), int(ticks), circuit, fluids)
        self.assertCountEqual(routes, CAFE)
        self.assertEqual(routes, {
            "roast": ("chemicalDehydrator", "MV", 8, 240, [], []),
            "cream": ("chemicalDehydrator", "MV", 4, 300, [], [("Milk", "1000")]),
            "dried": ("chemicalDehydrator", "MV", 3, 200, [], []),
            "fillet": ("formingPress", "LV", 3, 120, ["2"], []),
            "onigiri": ("formingPress", "LV", 3, 100, ["5"], []),
            "wafer": ("formingPress", "LV", 4, 100, ["6"], []),
            "custard": ("mixer", "LV", 3, 160, ["3"], [("Water", "250")]),
            "roll": ("mixer", "LV", 4, 160, ["4"], [("Milk", "144")]),
        })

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

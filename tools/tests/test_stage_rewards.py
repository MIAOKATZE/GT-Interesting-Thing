"""Cross-check the bundled defaults against the real BQ gates and delivery limits."""
from collections import Counter, defaultdict
import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/gtit"
AGES = "石器 蒸汽 LV MV HV EV IV LuV ZPM UV UHV UEV UIV UMV UXV".split()


def read(path):
    return json.loads((ROOT / path).read_bytes())


class RewardContracts(unittest.TestCase):
    def test_claim_pools_and_wheel_cover_every_age(self):
        config = read("stage_rewards.json")
        keys = set(config["claimCoins"])
        self.assertEqual(12, len(keys))
        self.assertEqual({"currency": "neko", "amount": 48}, config["claimCoins"]["online21600"])
        sizes = dict(streak7=40, streak14=30, streak30=20, total30=40, total100=30, total365=20)
        slots = {f"lottery/{p['id']}/{e['id']}" for p in config["randomWheel"]["pools"]
                 for e in p["entries"] if e.get("item")}
        self.assertEqual(17, len(slots))
        for tier in config["tiers"]:
            self.assertEqual(keys, set(tier["claimPools"]))
            self.assertEqual(slots, set(tier["wheel"]))
            master = tier["rewardPool"]
            self.assertEqual(100, len(master))
            identities = set()
            for option in master:
                self.assertIn(option["weight"], range(1, 10001))
                item, = option["items"]
                self.assertNotIn(item["item"], {"gtit:neko_coin", "gtit:shimmering_neko_coin"})
                self.assertIn(item["amount"], range(1, 65))
                identities.add((item["item"], item.get("meta", 0)))
            self.assertEqual(len(master), len(identities))
            for key, rule in tier["claimPools"].items():
                with self.subTest(age=tier["id"], claim=key):
                    if key.startswith(("total", "streak")):
                        self.assertNotIn("uniform", rule)
                        weights = rule["weights"]
                        self.assertEqual(len(rule["indices"]), len(weights))
                        self.assertTrue(all(type(w) is int and 1 <= w <= 10000 for w in weights))
                        self.assertGreater(len(set(weights)), 1)
                        self.assertEqual(3, rule["draws"])
                        self.assertEqual(sizes[key], len(rule["indices"]))
                        self.assertEqual(sizes[key], len(set(rule["indices"])))
                        self.assertTrue(all(0 <= i < len(master) for i in rule["indices"]))
                        self.assertNotIn("sample", rule)
                    else:
                        count = {"online1800": 1, "online7200": 2, "online18000": 3, "online21600": 4}.get(key, 2)
                        self.assertEqual({"sample": 30, "draws": count}, rule)
            rewards = defaultdict(set)
            for key, options in tier["wheel"].items():
                with self.subTest(age=tier["id"], slot=key):
                    self.assertEqual(3, len(options))
                    seen = rewards[key.split("/")[1]]
                    for item in tier["items"][key] + options:
                        ident = (item["item"], item.get("meta", 0))
                        self.assertNotIn(ident, seen)
                        seen.add(ident)
                        self.assertTrue(1 <= item.get("minAmount", 1) <= item["amount"] <= 64)

    def test_milestones_raise_quality_and_avoid_same_six_preview_rows(self):
        def frames(indices):
            return [set(indices[i:i + 6]) if i + 6 <= len(indices) else set(indices[-6:])
                    for i in range(0, len(indices), 6)]

        for tier in read("stage_rewards.json")["tiers"]:
            with self.subTest(age=tier["id"]):
                rules = tier["claimPools"]
                first = set()
                for keys in (("streak7", "streak14", "streak30"), ("total30", "total100", "total365")):
                    pools = [rules[key]["indices"] for key in keys]
                    for ids in pools:
                        first.update(ids[:6])
                    for a, b in zip(pools, pools[1:]):
                        self.assertLess(set(b), set(a))
                        for x in frames(a):
                            for y in frames(b):
                                self.assertLessEqual(len(x & y), 2)
                self.assertEqual(36, len(first))
                for streak, total in zip(("streak7", "streak14", "streak30"), ("total30", "total100", "total365")):
                    self.assertNotEqual(set(rules[streak]["indices"]), set(rules[total]["indices"]))

    def test_stage_catalog(self):
        config = read("stage_rewards.json")
        self.assertEqual([t["id"] for t in config["tiers"]], AGES)
        base = {t["id"]: t["bqQuestId"] for t in read("bqtrades/base_trades.json")["trades"]}
        gates = [1, 3, 23, 24, 25, 96, 97, *range(848101, 848109)]
        self.assertEqual([t["quest"] for t in config["tiers"]], [base[f"MIAO{n}"] for n in gates])
        self.assertEqual(18, len(config["festivals"]))
        routine = set("weekday weekend streak7 streak14 streak30 total30 total100 total365 online1800 online7200 online18000 online21600".split())
        holidays = {"festival/" + name for name in config["festivals"]}
        for tier in config["tiers"]:
            rolls = defaultdict(set)
            self.assertEqual(routine | holidays, {k for k in tier["items"] if not k.startswith("lottery/")})
            for key, items in tier["items"].items():
                with self.subTest(age=tier["id"], reward=key):
                    self.assertTrue(items)
                    if key in holidays:
                        self.assertLessEqual(len(items), 5)
                    if key.startswith(("online", "lottery/")):
                        self.assertEqual(len(items), 1)
                    for item in items:
                        self.assertTrue(1 <= item.get("minAmount", 1) <= item["amount"] <= 64)
                        if item["item"] == "StorageDrawers:tape":
                            self.assertEqual(1, item["amount"])
                        if key.startswith("lottery/"):
                            pool = key.split("/")[1]
                            ident = (item["item"], item.get("meta", 0))
                            self.assertNotIn(ident, rolls[pool])
                            rolls[pool].add(ident)
            self.assertEqual({"neko": 8, "shimmering": 9}, {k: len(v) for k, v in rolls.items()})

    def test_starter_supplies_are_always_available(self):
        trades = read("bqtrades/base_trades.json")["trades"]
        supplies = [t for t in trades if t["id"].startswith("MIAO86") and len(t["id"]) == 10]
        self.assertEqual({6: 3, 74: 3, 77: 5, 79: 14}, Counter(t["tabId"] for t in supplies))
        sold = {(i["item"], i.get("meta", 0)) for t in trades for i in t["toItems"]}
        self.assertNotIn(("Railcraft:machine.alpha", 14), sold)
        self.assertFalse(any(item == "bartworks:BW_SimpleWindMeter" for item, _ in sold))
        prices = {"MIAO867701": 16, "MIAO867903": 8}
        for t in supplies:
            with self.subTest(trade=t["id"]):
                self.assertEqual(("", 0, -1, None), (t["bqQuestId"], t["cooldown"], t["maxTrades"], t.get("market")))
                if t["id"] in prices:
                    self.assertEqual({"type": "shimmeringNeko", "amount": prices[t["id"]]}, t["currency"])
                else:
                    self.assertEqual("neko", t["currency"]["type"])
                    self.assertGreater(t["currency"]["amount"], 0)
        self.assertEqual(["MIAO867701"], [t["id"] for t in supplies if t["fromItems"]])
        by_id = {t["id"]: t for t in supplies}
        for key, field, item, amount in (
            ("MIAO867701", "fromItems", "minecraft:water_bucket", 16),
            ("MIAO867701", "toItems", "EnderIO:blockReservoir", 4),
            ("MIAO867903", "toItems", "TConstruct:slime.sapling", 1),
        ):
            self.assertEqual([(item, 0, amount)], [(i["item"], i["meta"], i["amount"]) for i in by_id[key][field]])

    def test_shared_orders_and_rare_visits(self):
        orders = defaultdict(Counter)
        rare = {}
        for name, expected in (("tech", 29), ("world", 26)):
            per_age = Counter()
            for slot, tab in enumerate(read(f"trade_presets/gtit-caravan-{name}.json")["tabs"]):
                self.assertEqual((1 if name == "tech" else 60) + slot, tab["page"]["id"])
                added = Counter()
                for t in tab["trades"]:
                    self.assertEqual(slot, t["market"]["slot"])
                    if "-v8b-" in t["id"]:
                        added[t["market"]["stage"]] += 1
                        self.assertTrue(t["currency"]["amount"] > 0 and 1 <= len(t["toItems"]) <= 16)
                        self.assertIn(t["cooldown"], range(3600, 36001, 3600))
                        self.assertEqual(1, t["market"]["limit"])
                        self.assertNotIn("visit", t["market"])
                    market = t["market"]
                    if market.get("stage"):
                        orders[market["order"]][market["stage"]] += 1
                        per_age[market["stage"]] += 1
                        for item in t["toItems"]:
                            if item["item"] == "StorageDrawers:tape":
                                self.assertEqual(1, item["amount"])
                    if "-v8-tinker-" in t["id"]:
                        self.assertNotIn("stage", market)
                        self.assertEqual((28800, 1, 1), (t["cooldown"], market["limit"], len(t["toItems"])))
                        item = t["toItems"][0]
                        self.assertEqual(1, item["amount"])
                        self.assertFalse(item.get("nbtBase64"))
                        self.assertNotIn(market["visit"], rare)
                        rare[market["visit"]] = (item["item"], item["meta"])
                self.assertEqual(Counter(AGES * 2), added)
            self.assertEqual(Counter(AGES * expected), per_age)
        self.assertEqual(55, len(orders))
        for counts in orders.values():
            self.assertEqual(Counter(AGES), counts)
        self.assertEqual({0: ("TConstruct:materials", 6), 1: ("TConstruct:materials", 7),
                          2: ("TConstruct:materials", 26), 3: ("TConstruct:creativeModifier", 0)}, rare)

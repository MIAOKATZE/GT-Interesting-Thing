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
        self.assertEqual(11, len(keys))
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
                        self.assertEqual(3, rule["draws"])
                        self.assertEqual(20, len(rule["indices"]))
                        self.assertEqual(20, len(set(rule["indices"])))
                        self.assertTrue(all(0 <= i < len(master) for i in rule["indices"]))
                        self.assertNotIn("sample", rule)
                    else:
                        count = {"online1800": 1, "online7200": 2, "online18000": 3}.get(key, 2)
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

    def test_stage_catalog(self):
        config = read("stage_rewards.json")
        self.assertEqual([t["id"] for t in config["tiers"]], AGES)
        base = {t["id"]: t["bqQuestId"] for t in read("bqtrades/base_trades.json")["trades"]}
        gates = [1, 3, 23, 24, 25, 96, 97, *range(848101, 848109)]
        self.assertEqual([t["quest"] for t in config["tiers"]], [base[f"MIAO{n}"] for n in gates])
        self.assertEqual(18, len(config["festivals"]))
        routine = set("weekday weekend streak7 streak14 streak30 total30 total100 total365 online1800 online7200 online18000".split())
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

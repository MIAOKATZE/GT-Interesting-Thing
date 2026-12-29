"""Check what the 1.7.10 language loader and the native quest book actually read."""
import base64
from collections import Counter
import json
from pathlib import Path
import re
import struct
import unittest

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/gtit"
FORMAT = re.compile(r"%%|%n|%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([sdf])")


def arguments(value):
    implicit = 0
    used = Counter()
    for match in FORMAT.finditer(value):
        index, kind = match.groups()
        if not kind:
            continue
        if not index:
            implicit += 1
        used[int(index or implicit), kind] += 1
    return used


class TranslationTests(unittest.TestCase):
    def messages(self, locale):
        messages = {}
        path = ASSETS / "lang" / (locale + ".lang")
        for number, line in enumerate(path.read_text("utf8").splitlines(), 1):
            if not line.strip() or line.startswith("#"):
                continue
            key, separator, value = line.partition("=")
            self.assertTrue(separator and key.strip() and value.strip(), f"{path.name}:{number}")
            self.assertNotIn(key, messages, locale)
            messages[key] = value
        return messages

    def test_key_and_argument_parity(self):
        zh = self.messages("zh_CN")
        en = self.messages("en_US")
        self.assertEqual(zh.keys(), en.keys())
        for key, english in en.items():
            with self.subTest(key=key):
                self.assertNotRegex(english, r"[\u3400-\u9fff]")
                self.assertEqual(arguments(english), arguments(zh[key]))

    def test_tooltip_links_target_the_same_items_per_tier(self):
        def links(locale):
            catalog = json.loads((ASSETS / "tooltip" / (locale + ".json")).read_text("utf8"))
            targets = {}
            for item in catalog["items"]:
                for tier, rows in item["tiers"].items():
                    text = json.dumps(rows, ensure_ascii=False)
                    targets[item["id"], tier] = Counter(re.findall(r"\[item:([^|\]]+)", text))
            return catalog["aliases"], targets

        self.assertEqual(links("zh_CN"), links("en_US"))

    def test_native_quest_fallbacks_match_english(self):
        root = ASSETS / "bqquests"
        paths = [*root.glob("QuestLines/*/QuestLine.json"), *root.glob("Quests/*/*.json")]
        expected = {}
        for path in paths:
            entry = json.loads(path.read_text("utf8"))
            kind = "questLine" if path.name == "QuestLine.json" else "quest"
            uuid = struct.pack(">qq", entry[kind + "IDHigh:4"], entry[kind + "IDLow:4"])
            token = base64.urlsafe_b64encode(uuid).decode().rstrip("=")
            fields = entry["properties:10"]["betterquesting:10"]
            for field in ("name", "desc"):
                key = f"betterquesting.{kind.lower()}.{token}.{field}"
                expected[key] = fields[field + ":8"]
        english = self.messages("en_US")
        self.assertEqual(expected, {k: v.replace("%n", "\n") for k, v in english.items()
                                    if k.startswith("betterquesting.")})

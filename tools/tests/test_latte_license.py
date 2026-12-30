"""Check the published Latte asset rules without access to the private media."""
from fnmatch import fnmatchcase
import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
EXCEPTIONS = {f"assets/gtit/latte/{name}" for name in ("paw.cam", "paw.pads", "bogu.gtb")}
RUNTIME = set((ROOT / "gradle/latte-runtime.txt").read_text("utf-8").splitlines())
SCOPE = json.loads((ROOT / "legal/asset-scope.json").read_text("utf-8"))
MCAL = SCOPE["coreAssetLicense"]


class LatteLicenseTests(unittest.TestCase):
    def test_code_license_keeps_the_six_asset_exceptions_separate(self):
        self.assertEqual("LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms", SCOPE["defaultLicense"])
        self.assertEqual("LICENSE", SCOPE["codeAdditionalTerms"])
        tracks = {f"assets/gtit/sounds/neko_bgm_{i}.ogg" for i in range(1, 4)}
        agpl = {r["pattern"] for r in SCOPE["rules"] if r["license"] == "AGPL-3.0-only"}
        self.assertSetEqual(EXCEPTIONS | tracks, agpl)
        for path in tracks:
            self.assertTrue((ROOT / "src/main/resources" / path).is_file(), path)
            rule = next(r for r in reversed(SCOPE["rules"]) if fnmatchcase(path, r["pattern"]))
            self.assertEqual("AGPL-3.0-only", rule["license"])

    def test_directory_notice_identifies_license_and_exceptions(self):
        text = (ROOT / "README/latte/COPYRIGHT.txt").read_text("utf-8")
        for reference in ("MCAL 1.0", MCAL["text"], MCAL["adoptionNotice"], "legal/asset-scope.json",
                          SCOPE["canonicalSource"], "AGPL-3.0-only"):
            self.assertIn(reference, text)
        for path in EXCEPTIONS:
            self.assertIn(Path(path).name, text)

    def test_english_license_and_adoption_notice_match_scope(self):
        self.assertEqual("LicenseRef-MCAL-1.0", MCAL["license"])
        self.assertEqual("v2.2.12", MCAL["effectiveFrom"])
        self.assertEqual("NOTICE.md", MCAL["adoptionNotice"])
        body = (ROOT / MCAL["text"]).read_text("utf-8")
        self.assertIn("MCAL 1.0", body)
        self.assertIn("The English text governs interpretation.", body)
        notice = (ROOT / MCAL["adoptionNotice"]).read_text("utf-8")
        for key in ("license", "effectiveFrom", "text", "canonicalSource"):
            self.assertIn(MCAL[key], notice)
        rules = [rule["pattern"] for rule in SCOPE["rules"] if rule["license"] == MCAL["license"]]
        for pattern in [*rules, *EXCEPTIONS]:
            self.assertIn(f"`{pattern}`", notice)
        for path in MCAL["presentationFilesFromRepositoryRoot"]:
            self.assertTrue((ROOT / path).is_file(), path)
            self.assertIn(Path(path).name, notice)
            directory_notice = (ROOT / path).with_name("COPYRIGHT.txt").read_text("utf-8")
            self.assertIn("MCAL 1.0", directory_notice)
            if Path(path).parent.name == "quests":
                self.assertIn(Path(path).name, directory_notice)

    def test_plan_only_media_stays_out_of_the_bundle_and_sound_registry(self):
        private = {"laowu", "hiss", "gum"}
        self.assertNotIn("assets/gtit/latte/maodie.ltv", RUNTIME)
        sounds = json.loads((ROOT / "src/main/resources/assets/gtit/sounds.json").read_text("utf-8"))
        self.assertFalse({f"latte.{name}" for name in private} & sounds.keys())
        registered = set()
        for event in sounds.values():
            for sound in event["sounds"]:
                name = sound if isinstance(sound, str) else sound["name"]
                if name.startswith("gtit:latte/"):
                    registered.add(f"assets/gtit/sounds/{name.removeprefix('gtit:')}.ogg")
        packaged = {p for p in RUNTIME if p.startswith("assets/gtit/sounds/latte/")}
        self.assertFalse({f"assets/gtit/sounds/latte/{name}.ogg" for name in private} & packaged)
        self.assertSetEqual(packaged, registered)

    def test_last_matching_rule_covers_each_runtime_file(self):
        self.assertFalse(EXCEPTIONS - RUNTIME)
        for path in sorted(RUNTIME):
            with self.subTest(path=path):
                rule = next((r for r in reversed(SCOPE["rules"]) if fnmatchcase(path, r["pattern"])), None)
                self.assertIsNotNone(rule)
                if path in EXCEPTIONS:
                    self.assertEqual(path, rule["pattern"])
                    self.assertEqual("AGPL-3.0-only", rule["license"])
                else:
                    self.assertIn(Path(path).suffix, {".ltv", ".png", ".ogg"}, "Review new Latte asset type")
                    self.assertEqual(MCAL["license"], rule["license"])

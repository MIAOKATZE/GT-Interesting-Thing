#!/usr/bin/env python3
"""Unit tests for tools/verify_gtit_boundaries.py."""
from __future__ import annotations

from pathlib import Path
import sys
import tempfile
import unittest

TOOLS_DIR = Path(__file__).resolve().parents[1]
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import verify_gtit_boundaries as vgb  # noqa: E402


def _make_minimal_repo(root: Path, *, core_deps: str = "1.0.3", core_mod: str = "1.0.3", core_readme: str = "1.0.3", tc_line: str = 'compileOnly("thaumcraft:Thaumcraft:1.7.10-4.2.3.5:dev")') -> None:
    (root / "gradle.properties").write_text("RELEASE_VERSION = 2.1.41\nmodId = gtit\n", encoding="utf-8")
    (root / "dependencies.gradle").write_text(
        f'def coreVersion = project.findProperty("miaokatzeCoreVersion") ?: "{core_deps}"\n'
        f"{tc_line}\n"
        'runtimeOnlyNonPublishable("thaumcraft:Thaumcraft:1.7.10-4.2.3.5:dev")\n',
        encoding="utf-8",
    )
    mod_dir = root / "src/main/java/com/miaokatze/gtit/main"
    mod_dir.mkdir(parents=True, exist_ok=True)
    (mod_dir / "GTInterestingThing.java").write_text(
        f'@Mod(modid = "gtit", dependencies = "required-after:miaokatzecore@[{core_mod},)")\npublic class GTInterestingThing {{}}\n',
        encoding="utf-8",
    )
    (root / "README.md").write_text(f"Requires Core {core_readme}+.\n", encoding="utf-8")
    for rel in vgb.REQUIRED_LEGAL_FILES:
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("license\n", encoding="utf-8")


class VerifyGtitBoundariesTests(unittest.TestCase):
    def test_valid_minimal_repo_passes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            findings = vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)
            self.assertEqual(findings, [])

    def test_detects_core_version_drift_in_mod_and_readme(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root, core_deps="1.0.4", core_mod="1.0.3", core_readme="1.0.2")
            rules = {f.rule for f in vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)}
            self.assertIn("mod_annotation.core_version_drift", rules)
            self.assertIn("readme.core_version_drift", rules)

    def test_detects_thaumcraft_pom_leak(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root, tc_line='compileOnlyApi("thaumcraft:Thaumcraft:1.7.10-4.2.3.5:dev")')
            rules = {f.rule for f in vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)}
            self.assertIn("deps.thaumcraft_pom_leak", rules)
            self.assertIn("deps.thaumcraft_missing_compile_only", rules)

    def test_detects_missing_legal_file(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            (root / "NOTICE.md").unlink()
            rules = {f.rule for f in vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)}
            self.assertIn("legal.missing_file", rules)


if __name__ == "__main__":
    unittest.main()

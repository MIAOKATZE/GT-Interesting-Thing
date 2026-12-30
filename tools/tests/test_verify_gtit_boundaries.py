#!/usr/bin/env python3
"""Unit tests for tools/verify_gtit_boundaries.py."""
from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import io
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock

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
        f'@Mod(modid = "gtit", dependencies = "required-after:miaokatzecore@[{core_mod},);required-before:gregtech")\npublic class GTInterestingThing {{}}\n',
        encoding="utf-8",
    )
    (root / "README.md").write_text(f"Requires Core {core_readme}+.\n", encoding="utf-8")
    for rel in vgb.REQUIRED_LEGAL_FILES:
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("license\n", encoding="utf-8")


def _run_main(argv: list[str]) -> tuple[int, str, str]:
    out = io.StringIO()
    err = io.StringIO()
    with redirect_stdout(out), redirect_stderr(err):
        rc = vgb.main(argv)
    return rc, out.getvalue(), err.getvalue()


class VerifyGtitBoundariesTests(unittest.TestCase):
    def test_dependency_order_must_be_in_mod_annotation(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            mod = root / "src/main/java/com/miaokatze/gtit/main/GTInterestingThing.java"
            source = mod.read_text(encoding="utf-8")
            for token in ("", "required-before:gregtech-extra", "required-before:gregtech@[5,)"):
                with self.subTest(token=token):
                    changed = source.replace("required-before:gregtech", token)
                    mod.write_text('/* @Mod(dependencies = "required-before:gregtech") */\n'
                                   + changed + '\n// required-before:gregtech\n', encoding="utf-8")
                    rules = {f.rule for f in vgb.verify_gtit_repo(root)}
                    self.assertEqual("mod_annotation.missing_gregtech_order" in rules, "@" not in token)

    def test_valid_minimal_repo_passes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            findings = vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)
            self.assertEqual(findings, [])

    def test_detects_missing_gregtech_order(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            mod = root / "src/main/java/com/miaokatze/gtit/main/GTInterestingThing.java"
            mod.write_text(mod.read_text(encoding="utf-8").replace(";required-before:gregtech", ""), encoding="utf-8")
            findings = vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)
            self.assertEqual([f.rule for f in findings], ["mod_annotation.missing_gregtech_order"])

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

    def test_private_media_cannot_enter_the_public_tree_even_with_a_forced_add(self) -> None:
        private = [
            "plan/latte/review.html", "assets/gtit/latte/kitten.ltv", "copy/KITTEN.LTV",
            "src/main/resources/assets/gtit/textures/items/latte/latte_star.png",
            "src/main/resources/assets/gtit/sounds/latte/hello.ogg", "art/拿铁.bbmodel",
        ]
        public = [
            "src/main/java/com/miaokatze/gtit/latte/LatteSession.java", "LICENSES/GTIT-Latte.zh-CN.md",
            "src/main/resources/assets/gtit/sounds.json", "gradle/latte-runtime.txt",
        ]
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            with mock.patch.object(vgb, "_git_ls", return_value=private + public):
                found = vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)
            self.assertEqual(private, [f.path for f in found if f.rule == "assets.private_latte"])

    def test_detects_missing_mod_java(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            (root / "src/main/java/com/miaokatze/gtit/main/GTInterestingThing.java").unlink()
            rules = {f.rule for f in vgb.verify_gtit_repo(root, allow_artgen_chronicles=True)}
            self.assertIn("mod_annotation.missing_mod_file", rules)

    def test_git_ls_failure_reports_error_when_git_dir_exists(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_minimal_repo(root)
            # Non-git temporary fixture remains compatible even with allow_artgen_chronicles=False
            self.assertEqual(vgb.verify_gtit_repo(root, allow_artgen_chronicles=False), [])
            # Once .git exists, a git ls-files failure must not be silently swallowed
            (root / ".git").mkdir()
            failed = mock.Mock(returncode=128, stdout="", stderr="fatal: not a git repository")
            with mock.patch.object(vgb.subprocess, "run", return_value=failed):
                rules = {f.rule for f in vgb.verify_gtit_repo(root, allow_artgen_chronicles=False)}
            self.assertIn("git.ls_files_failed", rules)

    def test_with_mod_lint_fails_when_shared_tools_missing(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td) / "standalone"
            repo.mkdir()
            _make_minimal_repo(repo)
            rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles"])
            self.assertEqual(rc, 0)
            self.assertIn("GTIT_BOUNDARIES_OK", out)
            self.assertEqual(err, "")
            with mock.patch.object(vgb, "_find_codegt_tools", return_value=None):
                rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)
            self.assertIn("[ERROR]", err)
            self.assertIn("mod_lint.py", err)

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_bq(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            bq = repo / "src/main/resources/assets/gtit/bqquests/Quests/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)
            self.assertIn("[ERROR]", err)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_tooltip_only(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            tt = repo / "src/main/resources/assets/gtit/tooltip/authored_zh_CN.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)
            self.assertIn("[ERROR]", err)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_propagates_mod_lint_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(3)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            rc, out, _ = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 3)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)

    def test_with_mod_lint_propagates_player_copy_lint_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text("import sys; sys.exit(4)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            bq = repo / "src/main/resources/assets/gtit/bqquests/Quests/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            rc, out, _ = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 4)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)

    def test_with_mod_lint_passes_all_green(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            log = root / "copy_lint_calls.txt"
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text(
                "import pathlib, sys\n"
                f"with pathlib.Path({str(log)!r}).open('a', encoding='utf-8') as f:\n"
                "    f.write(' '.join(sys.argv[1:]) + '\\n')\n"
                "sys.exit(0)\n",
                encoding="utf-8",
            )
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            bq = repo / "src/main/resources/assets/gtit/bqquests/Quests/LineA/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            ql = repo / "src/main/resources/assets/gtit/bqquests/QuestLines/LineA/QuestLine.json"
            ql.parent.mkdir(parents=True, exist_ok=True)
            ql.write_text("{}\n", encoding="utf-8")
            tt = repo / "src/main/resources/assets/gtit/tooltip/custom_fr_FR.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 0)
            self.assertIn("GTIT_BOUNDARIES_OK", out)
            self.assertEqual(err, "")
            calls = log.read_text(encoding="utf-8").splitlines()
            self.assertEqual(len(calls), 2)
            self.assertIn("--carrier bq", calls[0])
            self.assertIn("q1.json", calls[0])
            self.assertIn("QuestLine.json", calls[0])
            self.assertIn("--carrier ui", calls[1])
            self.assertIn("custom_fr_FR.json", calls[1])

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_questline_only(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            ql = repo / "src/main/resources/assets/gtit/bqquests/QuestLines/LineA/QuestLine.json"
            ql.parent.mkdir(parents=True, exist_ok=True)
            ql.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_dynamic_tooltip_glob_triggers_copy_lint_error(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text("import sys; sys.exit(6)\n", encoding="utf-8")
            repo = root / "gtit"
            repo.mkdir()
            _make_minimal_repo(repo)
            tt = repo / "src/main/resources/assets/gtit/tooltip/extra_locale.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, _ = _run_main(["--repo", str(repo), "--allow-artgen-chronicles", "--with-mod-lint"])
            self.assertEqual(rc, 6)
            self.assertNotIn("GTIT_BOUNDARIES_OK", out)


if __name__ == "__main__":
    unittest.main()

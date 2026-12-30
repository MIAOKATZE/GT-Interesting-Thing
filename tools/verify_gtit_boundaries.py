#!/usr/bin/env python3
"""Executable architecture, dependency, and copy-hygiene verifier for GT-Interesting-Thing (GTIT).

Mechanically enforces boundaries previously scattered across AGENTS.md / docs / artgen DESIGN.md:
1. gradle.properties declares RELEASE_VERSION and modId=gtit.
2. dependencies.gradle Core default version matches @Mod(dependencies=...) in GTInterestingThing.java
   and README.md's MIAOKATZE Core version.
3. Thaumcraft stays compileOnly + runtimeOnlyNonPublishable (never compileOnlyApi/api/implementation).
4. Required legal/license files remain intact.
5. Item/block/machine/gift-shell registration inventory passes tools/verify_item_order_catalog.py.
6. Optional (--with-mod-lint): invokes sibling CodeGT mod_lint.py (--check-lang-copy) and
   player_copy_lint.py on BQ quest JSONs (--carrier bq) and authored tooltips (--carrier ui).
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import importlib.util
from pathlib import Path
import re
import subprocess
import sys

REQUIRED_LEGAL_FILES = (
    "LICENSE",
    "AGPL-ADDITIONAL-TERMS.md",
    "AGPL-ADDITIONAL-TERMS.zh-CN.md",
    "ASSET-LICENSE.md",
    "ASSET-LICENSE.zh-CN.md",
    "NOTICE.md",
    "NOTICE.zh-CN.md",
    "LICENSES/CC-BY-NC-ND-4.0.txt",
    "LICENSES/asset-scope.json",
    "LICENSES/MCAL-1.0.zh-CN.md",
    "LICENSES/MCAL-1.0.en.md",
    "LICENSES/GTIT-Latte.zh-CN.md",
    "LICENSES/GTIT-Latte.en.md",
)

FORBIDDEN_TC_CONFIG_RE = re.compile(
    r"^\s*(?:api|implementation|compileOnlyApi|runtimeOnly|compile)\s*\(\s*[\"']thaumcraft:Thaumcraft:",
    re.MULTILINE,
)
REQUIRED_TC_COMPILE_RE = re.compile(
    r"^\s*compileOnly\s*\(\s*[\"']thaumcraft:Thaumcraft:",
    re.MULTILINE,
)
REQUIRED_TC_DEV_RUNTIME_RE = re.compile(
    r"^\s*runtimeOnlyNonPublishable\s*\(\s*[\"']thaumcraft:Thaumcraft:",
    re.MULTILINE,
)


@dataclass(frozen=True)
class GtitFinding:
    rule: str
    path: str
    message: str


def _git_ls(repo: Path) -> list[str]:
    if not (repo / ".git").exists():
        return []
    try:
        proc = subprocess.run(
            ["git", "-c", "core.quotepath=false", "-C", str(repo), "ls-files"],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
    except OSError as exc:
        raise RuntimeError(f"git ls-files failed to execute: {exc}") from exc
    if proc.returncode != 0:
        detail = (proc.stderr or proc.stdout).strip() or f"exit code {proc.returncode}"
        raise RuntimeError(f"git ls-files failed ({proc.returncode}): {detail}")
    return [ln.strip() for ln in proc.stdout.splitlines() if ln.strip()]


def private_latte_path(path: str) -> bool:
    """A forced git add must not bypass the private artwork boundary."""
    name = path.lower().replace("\\", "/")
    parts = name.split("/")
    if name.startswith("plan/latte/") or name.endswith(".ltv"):
        return True
    if "latte" in parts and "assets" in parts and "gtit" in parts:
        return True
    if name.endswith((".bbmodel", ".blend", ".glb", ".gltf", ".gtb", ".obj", ".fbx", ".ogg", ".wav", ".png")):
        return "latte" in parts or any(word in parts[-1] for word in ("latte_", "maodie", "拿铁", "耄耋"))
    return False


def verify_gtit_repo(repo: Path, *, allow_artgen_chronicles: bool = False) -> list[GtitFinding]:
    repo = repo.resolve()
    findings: list[GtitFinding] = []

    # 1. gradle.properties
    props_file = repo / "gradle.properties"
    if not props_file.is_file():
        findings.append(GtitFinding("gradle.missing_properties", "gradle.properties", "Missing gradle.properties"))
    else:
        props = props_file.read_text(encoding="utf-8", errors="replace")
        if not re.search(r"^\s*RELEASE_VERSION\s*=\s*\S+", props, re.MULTILINE):
            findings.append(GtitFinding("gradle.missing_release_version", "gradle.properties", "RELEASE_VERSION missing"))
        if not re.search(r"^\s*modId\s*=\s*gtit\b", props, re.MULTILINE):
            findings.append(GtitFinding("gradle.wrong_mod_id", "gradle.properties", "modId must be gtit"))

    # 2. dependencies.gradle: Core version & Thaumcraft optional boundary
    deps_file = repo / "dependencies.gradle"
    core_ver = ""
    if not deps_file.is_file():
        findings.append(GtitFinding("deps.missing_file", "dependencies.gradle", "Missing dependencies.gradle"))
    else:
        deps = deps_file.read_text(encoding="utf-8", errors="replace")
        m_core = re.search(r'findProperty\("miaokatzeCoreVersion"\)\s*\?:\s*"([^"]+)"', deps)
        if not m_core:
            findings.append(
                GtitFinding("deps.missing_core_default", "dependencies.gradle", "miaokatzeCoreVersion default missing")
            )
        else:
            core_ver = m_core.group(1)

        if FORBIDDEN_TC_CONFIG_RE.search(deps):
            findings.append(
                GtitFinding(
                    "deps.thaumcraft_pom_leak",
                    "dependencies.gradle",
                    "Thaumcraft must not use api/implementation/compileOnlyApi/runtimeOnly (leaks closed-source dep into POM)",
                )
            )
        if not REQUIRED_TC_COMPILE_RE.search(deps):
            findings.append(
                GtitFinding(
                    "deps.thaumcraft_missing_compile_only",
                    "dependencies.gradle",
                    "Thaumcraft compileOnly declaration missing",
                )
            )
        if not REQUIRED_TC_DEV_RUNTIME_RE.search(deps):
            findings.append(
                GtitFinding(
                    "deps.thaumcraft_missing_dev_runtime",
                    "dependencies.gradle",
                    "Thaumcraft runtimeOnlyNonPublishable declaration missing",
                )
            )

    # 3. Core version sync across @Mod and README.md
    mod_java_rel = "src/main/java/com/miaokatze/gtit/main/GTInterestingThing.java"
    mod_java = repo / mod_java_rel
    if not mod_java.is_file():
        findings.append(
            GtitFinding(
                "mod_annotation.missing_mod_file",
                mod_java_rel,
                "Missing GTInterestingThing.java",
            )
        )
    else:
        mod_src = mod_java.read_text(encoding="utf-8", errors="replace")
        # Preserve string literals when removing Java comments.
        code = re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*[\s\S]*?\*/', r"\1", mod_src)
        match = re.search(r'(?m)^\s*@Mod\s*\((?:[^"()]|"(?:\\.|[^"\\])*")*?'
                          r'\bdependencies\s*=\s*"([^"]*)"\s*[,)]', code)
        dependencies = match[1] if match else ""
        orders = {token.strip().partition("@")[0] for token in dependencies.split(";")}
        m_dep = re.search(r"(?:^|;)\s*required-after:miaokatzecore@\[([^,\]]+),", dependencies)
        if not m_dep:
            findings.append(
                GtitFinding(
                    "mod_annotation.missing_core_dep",
                    mod_java_rel,
                    "@Mod dependencies missing required-after:miaokatzecore@[X,)",
                )
            )
        elif core_ver and m_dep.group(1) != core_ver:
            findings.append(
                GtitFinding(
                    "mod_annotation.core_version_drift",
                    mod_java_rel,
                    f"@Mod miaokatzecore min '{m_dep.group(1)}' != dependencies.gradle default '{core_ver}'",
                )
            )
        if "required-before:gregtech" not in orders:
            findings.append(
                GtitFinding(
                    "mod_annotation.missing_gregtech_order",
                    mod_java_rel,
                    "@Mod dependencies missing required-before:gregtech",
                )
            )
    if core_ver:
        readme = repo / "README.md"
        if readme.is_file():
            r_text = readme.read_text(encoding="utf-8", errors="replace")
            rm_vers = re.findall(
                r"(?:\[MIAOKATZE Core\]\([^)]+\)\s*\|\s*|MIAOKATZE Core\s+|Core\s+)(\d+\.\d+\.\d+)",
                r_text,
            )
            if not rm_vers:
                findings.append(
                    GtitFinding(
                        "readme.missing_core_version",
                        "README.md",
                        "README.md missing MIAOKATZE Core version reference",
                    )
                )
            else:
                for ver in sorted(set(rm_vers)):
                    if ver != core_ver:
                        findings.append(
                            GtitFinding(
                                "readme.core_version_drift",
                                "README.md",
                                f"README.md states Core {ver}, but dependencies.gradle defaults to {core_ver}",
                            )
                        )

    # 4. Required legal files
    for rel in REQUIRED_LEGAL_FILES:
        if not (repo / rel).is_file():
            findings.append(GtitFinding("legal.missing_file", rel, f"Required legal file missing: {rel}"))

    # 5. A forced add must still pass the private-media boundary.
    try:
        tracked = _git_ls(repo)
    except RuntimeError as exc:
        findings.append(GtitFinding("git.ls_files_failed", ".", str(exc)))
        tracked = []
    for rel in tracked:
        if private_latte_path(rel):
            findings.append(GtitFinding("assets.private_latte", rel, "Keep Latte media in local plan/latte only"))

    if not allow_artgen_chronicles:
        for rel in tracked:
            if not rel.startswith("tools/artgen_catalog/"):
                continue
            low = rel.lower()
            if "/design" in low and low.endswith(".md"):
                findings.append(
                    GtitFinding(
                        "docs.artgen_chronicle",
                        rel,
                        "Tracked artgen DESIGN chronicle markdown should be pruned (code/manifests are source of truth)",
                    )
                )
            elif low.endswith("verify_report.txt"):
                findings.append(
                    GtitFinding(
                        "docs.artgen_verify_log",
                        rel,
                        "Tracked artgen verify_report.txt output log should be pruned",
                    )
                )

    # 6. Item order catalog audit (in-process to avoid WindowsApps sys.executable reparse issues)
    catalog_script = repo / "tools" / "verify_item_order_catalog.py"
    if catalog_script.is_file():
        try:
            spec = importlib.util.spec_from_file_location("_gtit_item_order_catalog", str(catalog_script))
            if spec and spec.loader:
                mod = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(mod)
                mod.ROOT = repo
                mod.JAVA = repo / "src/main/java/com/miaokatze/gtit"
                res = mod.audit()
                if not isinstance(res, dict) or res.get("status") != "PASS":
                    findings.append(
                        GtitFinding("catalog.audit_failed", "tools/verify_item_order_catalog.py", f"Unexpected result: {res}")
                    )
        except Exception as exc:
            findings.append(
                GtitFinding("catalog.audit_failed", "tools/verify_item_order_catalog.py", str(exc))
            )

    # 7. Pocket test suite single-file line budget (<= 1,500 lines)
    pocket_test_dir = repo / "src/test/java/com/miaokatze/gtit/common/items/pocket"
    if pocket_test_dir.is_dir():
        for java_file in sorted(pocket_test_dir.glob("*.java")):
            line_count = len(java_file.read_text(encoding="utf-8").splitlines())
            if line_count > 1500:
                rel_path = java_file.relative_to(repo).as_posix()
                findings.append(
                    GtitFinding(
                        "test.file_too_long",
                        rel_path,
                        f"Pocket test file exceeds 1,500-line cap ({line_count} lines)",
                    )
                )

    return findings


def _find_codegt_tools(repo: Path) -> Path | None:
    for parent in repo.parents:
        cand = parent / "tools" / "mod_lint.py"
        if cand.is_file():
            return parent / "tools"
    return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Verify GTIT architecture, dependency boundaries, and copy hygiene")
    parser.add_argument("--repo", default=str(Path(__file__).resolve().parents[1]), help="GTIT repo root")
    parser.add_argument("--allow-artgen-chronicles", action="store_true")
    parser.add_argument("--with-mod-lint", action="store_true", help="Also invoke CodeGT mod_lint.py and player_copy_lint.py")
    args = parser.parse_args(argv)

    repo = Path(args.repo).resolve()
    findings = verify_gtit_repo(repo, allow_artgen_chronicles=args.allow_artgen_chronicles)
    if findings:
        for f in findings:
            print(f"[ERROR] {f.rule} {f.path}: {f.message}", file=sys.stderr)
        return 1

    if args.with_mod_lint:
        tools_dir = _find_codegt_tools(repo)
        if tools_dir is None:
            print("[ERROR] --with-mod-lint requested, but sibling CodeGT tools/mod_lint.py was not found", file=sys.stderr)
            return 2
        py = sys.executable
        mod_lint = tools_dir / "mod_lint.py"
        rc = subprocess.run(
            [py, "-B", "-X", "utf8", str(mod_lint), "--repo", str(repo), "--check-lang-copy"]
        ).returncode
        if rc != 0:
            return rc

        bq_root = repo / "src/main/resources/assets/gtit/bqquests"
        bq_files = sorted(
            [
                *(bq_root / "Quests").rglob("*.json"),
                *(bq_root / "QuestLines").rglob("QuestLine.json"),
            ]
        )
        tt_files = sorted((repo / "src/main/resources/assets/gtit/tooltip").glob("*.json"))
        if bq_files or tt_files:
            copy_lint = tools_dir / "player_copy_lint.py"
            if not copy_lint.is_file():
                print("[ERROR] --with-mod-lint requested, but sibling CodeGT tools/player_copy_lint.py was not found", file=sys.stderr)
                return 2
            if bq_files:
                rc = subprocess.run(
                    [py, "-B", "-X", "utf8", str(copy_lint), "--carrier", "bq", *[str(p) for p in bq_files]]
                ).returncode
                if rc != 0:
                    return rc
            if tt_files:
                rc = subprocess.run(
                    [py, "-B", "-X", "utf8", str(copy_lint), "--carrier", "ui", *[str(p) for p in tt_files]]
                ).returncode
                if rc != 0:
                    return rc
    print("GTIT_BOUNDARIES_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

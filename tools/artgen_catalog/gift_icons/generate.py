"""Regenerate the public classic gift icons with ToolGT. No source sprites are sampled."""

import argparse
import json
import subprocess
import tempfile
from pathlib import Path

# Direct CLI use and imports from the offline tests share one package.
if not __package__:
    import sys

    sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from tools.artgen_catalog.gift_icons.approved import publish
from tools.artgen_catalog.gift_icons.drawing import Package, glb
from tools.artgen_catalog.gift_icons.palette import WRAPS, labels

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BUILD = (ROOT / "build").resolve()
TOOL = ROOT.parent / "ToolGT-像素风图标渲染" / "render.js"
RECIPE = {
    "size": 24,
    "samples": 8,
    "yaw": -24,
    "pitch": 18,
    "azimuth": 12,
    "elevation": 38,
    "gloss": 80,
    "roughness": 100,
    "shadow": 0,
    "rim": 100,
    "fill": 94,
    "strip": 100,
    "grain": 0,
    "steps": 7,
    "coverage": 46,
    "hide": [],
}
OFFSET = [1, -4]


def save(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def run_tool(tool, out, report, *args):
    command = ["node", "--max-old-space-size=128", str(tool), *args]
    child = subprocess.run(command, cwd=out, capture_output=True)
    if child.returncode:
        raise RuntimeError((child.stderr + child.stdout).decode("utf-8", errors="replace"))
    result = json.loads(child.stdout)
    save(out / report, result)
    if not result["ok"] or result["total"] != len(WRAPS) or result["failed"] or result.get("warnings"):
        raise ValueError(f"Check ToolGT report {out / report}")
    return result


def render(tool, out):
    if not tool.is_file():
        raise FileNotFoundError(f"Use --tool to specify the ToolGT render.js path. Missing {tool}")
    if BUILD not in out.parents or (out.exists() and any(out.iterdir())):
        raise ValueError("Use a fresh empty directory under build/ for ToolGT output")
    zh, en = labels(ROOT, "zh_CN"), labels(ROOT, "en_US")
    (out / "models").mkdir(parents=True)
    catalog = []
    for key, wrap in WRAPS.items():
        model = f"models/{key}.glb"
        glb(out / model, Package().make(key, wrap).faces)
        catalog.append(
            {
                "key": key,
                "registryName": f"gtit:{key}_gift",
                "label_zh": zh[key],
                "label_en": en[key],
                "cell": wrap.cell,
                "model": model,
                "png": f"icons/{key}.png",
            }
        )
    save(out / "catalog.json", catalog)
    paths = [str(out / entry["model"]) for entry in catalog]
    inspected = run_tool(tool, out, "inspection.json", "--inspect", *paths)
    save(out / "recipe.json", RECIPE)
    jobs = [
        dict(model=str(out / e["model"]), png=str(out / e["png"]), recipe=RECIPE, offset=OFFSET)
        for e in catalog
    ]
    save(out / "jobs.json", jobs)
    records = run_tool(HERE / "render24.cjs", out, "render.json", str(tool), "jobs.json")
    return publish(ROOT, out, catalog, inspected["models"], records["models"], RECIPE, OFFSET)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tool", type=Path, default=TOOL, help="ToolGT render.js")
    parser.add_argument(
        "--output", type=Path, help="Keep GLBs, PNGs and reports under build/. Preview only by default."
    )
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Compare against the checked-in PNGs and manifest")
    mode.add_argument("--install", action="store_true", help="Install even when --output is supplied")
    args = parser.parse_args()
    BUILD.mkdir(exist_ok=True)
    if args.output:
        files = render(args.tool.resolve(), args.output.resolve())
    else:
        with tempfile.TemporaryDirectory(prefix="classic-gifts-", dir=BUILD) as temp:
            files = render(args.tool.resolve(), Path(temp))
    changed = [path for path in files if not path.exists() or files[path] != path.read_bytes()]
    if args.check and changed:
        raise SystemExit("Gift catalog mismatch: " + ", ".join(str(p.relative_to(ROOT)) for p in changed))
    install = not args.check and (args.install or not args.output)
    if install:
        for path in changed:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(files[path])
    print(
        json.dumps(
            {"classic": len(WRAPS), "size": RECIPE["size"], "changed": len(changed), "installed": install}
        )
    )


if __name__ == "__main__":
    main()

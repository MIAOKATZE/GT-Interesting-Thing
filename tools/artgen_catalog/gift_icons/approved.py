"""Validate the complete set of 3D gift wraps before publishing the item sprites."""

import hashlib
import json
import struct
from pathlib import Path

from .palette import WRAPS


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def publish(root, out, catalog, inspected, records, recipe, offset):
    assets = root / "src/main/resources/assets/gtit/textures/items/gifts"
    if [e["key"] for e in catalog] != list(WRAPS) or len(records) != len(WRAPS) or len(inspected) != len(WRAPS):
        raise ValueError("Classic gift catalog incomplete")

    files, icons = {}, []
    for entry, model, row in zip(catalog, inspected, records):
        key = entry["key"]
        png = (out / entry["png"]).read_bytes()
        digest = sha256(png)
        source = out / entry["model"]
        if not (
            Path(model["source"]) == source == Path(row["source"])
            and model["source_sha256"] == row["source_sha256"] == sha256(source.read_bytes())
            and model["faces"] == row["faces"] > 0
            and row["png"] == f"{key}.png"
            and row["png_sha256"] == digest
            and row["settings"] == recipe
            and row["offset"] == offset
            and row["bounds"] == [0, 0, 23, 23]
            and png[:8] == b"\x89PNG\r\n\x1a\n"
            and struct.unpack_from(">IIBB", png, 16) == (24, 24, 8, 6)
        ):
            raise ValueError(f"Inconsistent ToolGT files for {key}")
        destination = assets / row["png"]
        if destination.with_suffix(".png.mcmeta").exists():
            raise ValueError(f"Stale animation metadata for static gift {key}")
        files[destination] = png
        icons.append(
            {
                "key": key,
                "label_en": entry["label_en"],
                "label_zh": entry["label_zh"],
                "width": 24,
                "frame_height": 24,
                "frames": 1,
                "frametime": 0,
                "resource": "gtit:gifts/" + key,
                "png": destination.relative_to(root).as_posix(),
                "motion": "static",
                "material": "paper, satin and relief",
                "sha256": digest,
            }
        )

    if len(set(files.values())) != len(WRAPS):
        raise ValueError("Duplicate classic gift icon")
    files[assets.parent / "starter_gift.png"] = files[assets / "starter.png"]
    manifest = {
        "generator": "ToolGT classic gifts",
        "provenance": "R4 paper colours and GTValues tier colours for ZPM through UXV. Folded gift wrap with individual enamel reliefs, rendered from geometry in ToolGT.",
        "recipe": recipe,
        "offset": offset,
        "icons": icons,
    }
    files[Path(__file__).resolve().with_name("manifest.json")] = (
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
    ).encode("utf-8")
    return files

"""Compile artist-owned RGBA sheets into CRAKA Character Pack v2."""
import argparse
import hashlib
import io
import json
import os
import re
import tempfile
import zipfile
from pathlib import Path

from PIL import Image

MIB = 1024 * 1024
MAX_SHEET_PIXELS = 64 * MIB
MAX_ASSET = 4 * MIB
MAX_EXPANDED = 256 * MIB
ID = re.compile(r"[a-z][a-z0-9_]{0,47}")
ZONES = ("tail", "body", "clothes", "hair", "ears", "face", "eyes", "mouth", "hands", "effects")
VISEMES = ("rest", "mbp", "fv", "th", "l", "a", "e", "i", "o", "u", "w", "ch", "sz", "neutral")


def check(ok, message):
    if not ok:
        raise ValueError(message)


def integer(value, low, high, label):
    check(type(value) is int and low <= value <= high, f"{label}: expected {low}..{high}")
    return value


def ident(value):
    check(isinstance(value, str) and ID.fullmatch(value), f"Invalid ID: {value!r}")
    return value


def source_path(root, value):
    relative = Path(value)
    check(not relative.is_absolute() and ".." not in relative.parts and relative.parts[0:1] == ("source",),
          f"Source must be inside source/: {value}")
    candidate = (root / relative).resolve()
    check(candidate.is_relative_to(root / "source"), f"Source escapes project: {value}")
    return candidate


def frame_region(spec, width, height):
    rect = spec.get("region", [0, 0, width, height])
    check(isinstance(rect, list) and len(rect) == 4, "Expected region [x,y,width,height]")
    x, y, w, h = rect
    integer(w, 1, width, "region width")
    integer(h, 1, height, "region height")
    integer(x, 0, width - w, "region x")
    integer(y, 0, height - h, "region y")
    return rect


def extract(root, spec, width, height, draft):
    path = source_path(root, spec["source"])
    if not path.is_file():
        if draft and spec.get("optional") is True:
            return None
        raise ValueError(f"Missing source: {spec['source']}")
    check(path.stat().st_size <= 128 * MIB, f"Source too large: {path.name}")
    rect = frame_region(spec, width, height)
    _, _, cell_w, cell_h = rect
    grid = spec.get("grid", {})
    cols = integer(grid.get("columns", 1), 1, 64, "columns")
    rows = integer(grid.get("rows", 1), 1, 64, "rows")
    check(cols * rows <= 400, "Maximum 400 grid cells")
    cells = grid.get("cells", list(range(cols * rows)))
    check(isinstance(cells, list) and 1 <= len(cells) <= 400, "Invalid cell sequence")
    for cell in cells:
        integer(cell, 0, cols * rows - 1, "cell index")
    images = {}
    with Image.open(path) as sheet:
        check(sheet.format in ("PNG", "WEBP") and getattr(sheet, "n_frames", 1) == 1,
              f"{path.name}: use static PNG/WebP")
        check(sheet.width * sheet.height <= MAX_SHEET_PIXELS, f"{path.name}: exceeds pixel budget")
        check(sheet.size == (cols * cell_w, rows * cell_h),
              f"{path.name}: expected {cols * cell_w}x{rows * cell_h}, got {sheet.width}x{sheet.height}")
        check("A" in sheet.getbands() or "transparency" in sheet.info, f"{path.name}: missing alpha channel")
        for cell in dict.fromkeys(cells):
            x, y = (cell % cols) * cell_w, (cell // cols) * cell_h
            frame = sheet.crop((x, y, x + cell_w, y + cell_h)).convert("RGBA")
            alpha = frame.getchannel("A")
            lo, hi = alpha.getextrema()
            check(lo == 0, f"{path.name} cell {cell}: no transparent pixels")
            check(hi > 0 or spec.get("allow_blank") is True, f"{path.name} cell {cell}: empty")
            output = io.BytesIO()
            frame.save(output, format="WEBP", lossless=True, method=4)
            data = output.getvalue()
            check(len(data) <= MAX_ASSET, f"{path.name} cell {cell}: exceeds 4 MiB")
            images[cell] = data
    return cells, images, rect


def build(plan_path, output, draft=False):
    plan_path = Path(plan_path).resolve()
    root = plan_path.parent
    plan = json.loads(plan_path.read_text(encoding="utf-8"))
    check(plan.get("authoring_version") == 1, "Unsupported authoring version")
    width = integer(plan["canvas"]["width"], 1, 2048, "canvas width")
    height = integer(plan["canvas"]["height"], 1, 2048, "canvas height")
    pack_id = ident(plan["id"])
    name = plan["name"]
    check(isinstance(name, str) and 1 <= len(name) <= 100, "Invalid pack name")
    definitions = plan["tracks"]
    check(1 <= len(definitions) <= 2048, "Invalid track count")
    assets, regions, tracks, skipped = {}, {}, {}, []
    total = 0

    def add(path, data, rect):
        nonlocal total
        check(path not in assets and len(assets) < 12000, "Duplicate path or too many assets")
        total += len(data)
        check(total <= MAX_EXPANDED, "Authoring pack exceeds 256 MiB budget")
        assets[path] = data
        if rect != [0, 0, width, height]:
            regions[path] = rect

    for track_id, spec in definitions.items():
        ident(track_id)
        check(spec["zone"] in ZONES, f"{track_id}: unknown zone")
        extracted = extract(root, spec, width, height, draft)
        if extracted is None:
            skipped.append(track_id)
            continue
        cells, images, rect = extracted
        fps = integer(spec["fps"], 0, 60, "fps")
        check(len(cells) == 1 or fps > 0, f"{track_id}: animated track needs fps")
        check(type(spec["loop"]) is bool, "loop must be boolean")
        paths = {i: f"frames/{track_id}/{i:04d}.webp" for i in images}
        for i, data in images.items():
            add(paths[i], data, rect)
        tracks[track_id] = {"frames": [paths[i] for i in cells], "fps": fps, "loop": spec["loop"]}

    states = {}
    check(1 <= len(plan["states"]) <= 128, "Invalid state count")
    for state, layers in plan["states"].items():
        ident(state)
        check("body" in layers, f"{state}: body is required")
        for zone, track in layers.items():
            check(zone in ZONES and track in definitions and definitions[track]["zone"] == zone,
                  f"{state}: invalid {zone}/{track}")
        if layers["body"] not in tracks:
            if draft:
                skipped.append("state:" + state)
                continue
            raise ValueError(f"{state}: missing body")
        states[state] = {zone: track for zone, track in layers.items() if track in tracks}
    default = ident(plan.get("default_state", "idle"))
    fallback = ident(plan.get("fallback", default))
    check(default in states and fallback in states, "Draw the mandatory idle body first")
    if draft:
        baseline = states[default]
        for state, layers in states.items():
            if state == default or layers["body"] != baseline["body"]:
                continue
            # Reuse an existing default layer only when this state explicitly requests
            # an unavailable alternative on the same body. Omitted zones stay omitted.
            for zone in plan["states"][state]:
                if zone not in layers and zone in baseline:
                    layers[zone] = baseline[zone]
    used_tracks = {track for layers in states.values() for track in layers.values()}
    if not draft:
        check(used_tracks == set(tracks), "Unused tracks")
    tracks = {key: value for key, value in tracks.items() if key in used_tracks}

    visemes = {}
    if "viseme_sheet" in plan:
        spec = plan["viseme_sheet"]
        extracted = extract(root, spec, width, height, draft)
        if extracted is None:
            skipped.append("visemes")
        else:
            cells, images, rect = extracted
            names = spec["names"]
            check(len(names) == len(cells) and len(set(names)) == len(names)
                  and "rest" in names and set(names) <= set(VISEMES), "Invalid viseme names")
            for shape, cell in zip(names, cells):
                path = f"frames/visemes/{shape}.webp"
                add(path, images[cell], rect)
                visemes[shape] = path

    used_assets = {path for track in tracks.values() for path in track["frames"]} | set(visemes.values())
    assets = {path: data for path, data in assets.items() if path in used_assets}
    regions = {path: rect for path, rect in regions.items() if path in used_assets}
    blend = plan.get("blend_ms", {})
    for zone, ms in blend.items():
        check(zone in ZONES and zone != "mouth", "Invalid blend zone")
        integer(ms, 0, 250, "blend duration")
    manifest = {
        "schema_version": 2, "id": pack_id, "name": name,
        "canvas": {"width": width, "height": height}, "default_state": default, "fallback": fallback,
        "states": states, "tracks": tracks, "regions": regions, "visemes": visemes,
        "blend_ms": blend, "assets": {path: hashlib.sha256(data).hexdigest() for path, data in assets.items()},
    }
    # The runtime requires a rest shape only if the optional visemes object is present.
    if not visemes:
        manifest.pop("visemes")
    raw = (json.dumps(manifest, indent=2, ensure_ascii=False, sort_keys=True) + "\n").encode()
    check(len(raw) <= MAX_ASSET, "Manifest exceeds 4 MiB")
    output = Path(output).resolve()
    check(not output.is_relative_to(root / "source"), "Do not overwrite source artwork")
    check(output.suffix.lower() == ".zip", "Output must be a ZIP")
    output.parent.mkdir(parents=True, exist_ok=True)
    fd, staging = tempfile.mkstemp(prefix=".senko-", suffix=".zip", dir=output.parent)
    os.close(fd)
    try:
        with zipfile.ZipFile(staging, "w", compression=zipfile.ZIP_STORED) as archive:
            for path, data in [("manifest.json", raw), *sorted(assets.items())]:
                info = zipfile.ZipInfo(path, date_time=(2020, 1, 1, 0, 0, 0))
                archive.writestr(info, data)
        with zipfile.ZipFile(staging) as archive:
            check(archive.testzip() is None, "ZIP verification failed")
            check(set(archive.namelist()) == used_assets | {"manifest.json"}, "ZIP entry mismatch")
            for path, digest in manifest["assets"].items():
                check(hashlib.sha256(archive.read(path)).hexdigest() == digest, f"Hash mismatch: {path}")
        os.replace(staging, output)
    finally:
        if os.path.exists(staging):
            os.unlink(staging)
    return {"draft": draft, "states": sorted(states), "tracks": len(tracks), "frames": len(assets),
            "visemes": sorted(visemes), "missing_optional": skipped, "bytes": output.stat().st_size}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("plan", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--draft", action="store_true", help="Allow only explicitly optional missing sources")
    args = parser.parse_args()
    print(json.dumps(build(args.plan, args.output, args.draft), indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()

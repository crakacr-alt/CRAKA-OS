#!/usr/bin/env python3
"""Validate and inventory the Senko companion's v1 animated WebP prototype."""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from pathlib import Path, PurePosixPath
from typing import Any

try:
    from PIL import Image
except ImportError as error:
    raise SystemExit("Pillow is required: python -m pip install Pillow") from error


EXPECTED_CLIPS = 62
MAX_CANVAS_SIDE = 2048
MAX_FILE_BYTES = 32 * 1024 * 1024
SHA256_PATTERN = re.compile(r"[0-9a-f]{64}")

POSES = {
    "idle": "Idle", "listen": "Listen", "think": "Think", "talk": "Speak",
    "error": "Error", "sleep": "Sleep", "play": "Play", "walk_right": "Walk",
    "sad": "Cry", "jump": "Jump", "sit": "Sit", "read": "Read",
    "write": "Write", "laugh": "Laugh",
}
LAYERED_ALIASES = {
    "speak": "Speak", "talk": "Speak", "work": "Write", "write": "Write",
    "type": "Write", "walk": "Walk", "walk_right": "Walk", "interact": "Walk/Jump/Sit/Play",
    "emotion": "Laugh",
}

LABELS = {
    "idle": ("Idle", "Calm default loop"), "neutral": ("Neutral", "Neutral expression loop"),
    "sit": ("Sit", "Seated pose loop"), "lie": ("Lie down", "Resting pose loop"),
    "sleep": ("Sleep", "Sleeping loop"), "stand": ("Stand", "Standing pose loop"),
    "wake": ("Wake", "Wake-up transition"), "walk_left": ("Walk left", "Leftward walk loop"),
    "walk_right": ("Walk right", "Rightward walk loop"), "run_left": ("Run left", "Leftward run loop"),
    "run_right": ("Run right", "Rightward run loop"), "jump": ("Jump", "Jump transition"),
    "appear": ("Appear", "Entrance transition"), "disappear": ("Disappear", "Exit transition"),
    "listen": ("Listen", "Listening loop"), "talk": ("Talk", "Speaking loop"),
    "silent": ("Silent", "Quiet communication loop"), "think": ("Think", "Thinking loop"),
    "idea": ("Idea", "Idea reaction"), "work": ("Work", "Working loop"),
    "type": ("Type", "Typing loop"), "read": ("Read", "Reading loop"),
    "write": ("Write", "Writing loop"), "review": ("Review", "Reviewing work loop"),
    "search": ("Search", "Searching reaction loop"), "open": ("Open", "Opening action"),
    "close": ("Close", "Closing action"), "press": ("Press", "Pressing action"),
    "point": ("Point", "Pointing gesture"), "drag": ("Drag", "Drag interaction loop"),
    "wave": ("Wave", "Waving gesture"), "greet": ("Greet", "Greeting reaction"),
    "goodbye": ("Goodbye", "Farewell reaction"), "smile": ("Smile", "Smile expression loop"),
    "laugh": ("Laugh", "Laughing loop"), "happy": ("Happy", "Happiness expression loop"),
    "proud": ("Proud", "Pride expression loop"), "excited": ("Excited", "Excitement reaction"),
    "sad": ("Sad", "Sadness expression loop"), "pout": ("Pout", "Mild displeasure loop"),
    "angry": ("Angry", "Anger expression loop"), "afraid": ("Afraid", "Fear reaction"),
    "surprised": ("Surprised", "Surprise reaction"), "embarrassed": ("Embarrassed", "Embarrassment loop"),
    "love": ("Love", "Affection reaction"), "hug": ("Hug", "Hugging gesture"),
    "kiss": ("Kiss", "Kissing gesture"), "shout": ("Shout", "Shouting loop"),
    "tired": ("Tired", "Tiredness expression loop"), "sleepy": ("Sleepy", "Drowsiness loop"),
    "bored": ("Bored", "Boredom expression loop"), "curious": ("Curious", "Curiosity expression loop"),
    "tea": ("Tea", "Tea-drinking action loop"), "success": ("Success", "Successful completion reaction"),
    "error": ("Error", "Error reaction"), "confirm": ("Confirm", "Confirmation reaction"),
    "paused": ("Paused", "Paused status loop"), "cancel": ("Cancel", "Cancellation reaction"),
    "low_battery": ("Low battery", "Low battery warning reaction"), "offline": ("Offline", "Offline status loop"),
    "hot": ("Hot", "High temperature warning reaction"), "charging": ("Charging", "Charging status loop"),
}


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def contained_file(root: Path, relative: str) -> Path:
    posix = PurePosixPath(relative)
    if posix.is_absolute() or not posix.parts or any(part in (".", "..") for part in posix.parts):
        raise ValueError(f"unsafe relative file path: {relative!r}")
    if "\\" in relative or ":" in relative:
        raise ValueError(f"non-portable manifest file path: {relative!r}")
    target = root.joinpath(*posix.parts)
    resolved_root, resolved_target = root.resolve(), target.resolve()
    if not resolved_target.is_relative_to(resolved_root):
        raise ValueError(f"file escapes prototype directory: {relative!r}")
    if target.is_symlink():
        raise ValueError(f"symlink assets are not accepted: {relative!r}")
    if not target.is_file():
        raise ValueError(f"asset is missing or not a file: {relative!r}")
    if target.stat().st_size > MAX_FILE_BYTES:
        raise ValueError(f"asset exceeds {MAX_FILE_BYTES} bytes: {relative!r}")
    return target


def inspect_animation(path: Path, canvas: tuple[int, int]) -> dict[str, Any]:
    result: dict[str, Any] = {
        "actual_frames": 0,
        "unique_rgba_frames": 0,
        "has_alpha_transparency": False,
        "dimensions_ok": True,
        "format_ok": False,
        "errors": [],
    }
    unique_frames: set[bytes] = set()
    try:
        with Image.open(path) as image:
            result["format_ok"] = image.format == "WEBP"
            if not result["format_ok"]:
                result["errors"].append(f"expected WEBP, got {image.format}")
            for frame_number in range(getattr(image, "n_frames", 1)):
                image.seek(frame_number)
                frame = image.convert("RGBA")
                result["actual_frames"] += 1
                if frame.size != canvas:
                    result["dimensions_ok"] = False
                    result["errors"].append(
                        f"frame {frame_number}: {frame.width}x{frame.height}, expected {canvas[0]}x{canvas[1]}"
                    )
                alpha = frame.getchannel("A")
                if alpha.getextrema()[0] < 255:
                    result["has_alpha_transparency"] = True
                unique_frames.add(hashlib.sha256(frame.tobytes()).digest())
            result["unique_rgba_frames"] = len(unique_frames)
    except Exception as error:  # Pillow decoder errors vary by codec/version.
        result["errors"].append(f"decode failed: {type(error).__name__}: {error}")
    return result


def runtime_route(identifier: str) -> str:
    if identifier in POSES:
        return f"direct v1: {POSES[identifier]}"
    if identifier in LAYERED_ALIASES:
        return f"layered renderer alias only: {LAYERED_ALIASES[identifier]}"
    return "not selected by current CharacterPose mapping"


def inspect_pack(root: Path) -> dict[str, Any]:
    root = root.resolve()
    errors: list[str] = []
    manifest_path = contained_file(root, "manifest.json")
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except Exception as error:
        raise SystemExit(f"cannot parse manifest.json: {error}") from error
    if not isinstance(manifest, dict):
        raise SystemExit("manifest.json root must be an object")
    if manifest.get("schema_version") != 1:
        errors.append("schema_version must be 1 for this v1 prototype")
    canvas_meta = manifest.get("canvas", {})
    width, height = canvas_meta.get("width"), canvas_meta.get("height")
    if not isinstance(width, int) or not isinstance(height, int) or not (1 <= width <= MAX_CANVAS_SIDE and 1 <= height <= MAX_CANVAS_SIDE):
        raise SystemExit("canvas width and height must be integers from 1 to 2048")
    canvas = width, height
    animations = manifest.get("animations")
    if not isinstance(animations, dict):
        raise SystemExit("manifest animations must be an object")
    if len(animations) != EXPECTED_CLIPS:
        errors.append(f"expected {EXPECTED_CLIPS} clip entries, found {len(animations)}")
    if manifest.get("default_state") not in animations:
        errors.append("default_state does not name a declared animation")
    if manifest.get("fallback") not in animations:
        errors.append("fallback does not name a declared animation")

    rows = []
    for identifier, spec in animations.items():
        clip_errors: list[str] = []
        if not re.fullmatch(r"[a-z][a-z0-9_]{0,47}", identifier):
            clip_errors.append("invalid animation identifier")
        if not isinstance(spec, dict):
            errors.append(f"{identifier}: animation entry must be an object")
            continue
        relative = spec.get("file")
        actual = {}
        file_hash = ""
        try:
            if not isinstance(relative, str) or not relative.startswith("animations/") or not relative.endswith(".webp"):
                raise ValueError(f"expected animations/*.webp, got {relative!r}")
            path = contained_file(root, relative)
            file_hash = sha256_file(path)
            actual = inspect_animation(path, canvas)
            clip_errors.extend(actual["errors"])
            if not SHA256_PATTERN.fullmatch(str(spec.get("sha256", ""))):
                clip_errors.append("sha256 must be 64 lowercase hex characters")
            elif file_hash != spec["sha256"]:
                clip_errors.append("sha256 mismatch")
            if not isinstance(spec.get("frame_count"), int) or spec["frame_count"] < 1:
                clip_errors.append("frame_count must be a positive integer")
            elif spec["frame_count"] != actual.get("actual_frames"):
                clip_errors.append(f"declared frame_count {spec['frame_count']} differs from decoded {actual.get('actual_frames')}")
            if not isinstance(spec.get("fps"), int) or not 1 <= spec["fps"] <= 60:
                clip_errors.append("fps must be an integer from 1 to 60")
            if not isinstance(spec.get("loop"), bool):
                clip_errors.append("loop must be boolean")
        except Exception as error:
            clip_errors.append(str(error))
        title, purpose = LABELS.get(identifier, (identifier.replace("_", " ").title(), "Prototype state; confirm intended use"))
        rows.append({
            "id": identifier,
            "name": title,
            "purpose": purpose,
            "required_frames": spec.get("frame_count", "") if isinstance(spec, dict) else "",
            "decoded_frames": actual.get("actual_frames", 0),
            "unique_frames": actual.get("unique_rgba_frames", 0),
            "artwork": "AI-assisted procedural prototype; not final art",
            "software_animation": "No per-clip rig motion in this baked WebP; optional v2 layer rig is implemented separately",
            "ready": "Prototype only" if not clip_errors else "Failed validation",
            "integration": runtime_route(identifier),
            "check": "PASS" if not clip_errors else "FAIL: " + "; ".join(clip_errors),
            "sha256": file_hash,
            "alpha": actual.get("has_alpha_transparency", False),
            "loop": spec.get("loop", "") if isinstance(spec, dict) else "",
            "fps": spec.get("fps", "") if isinstance(spec, dict) else "",
        })
        errors.extend(f"{identifier}: {message}" for message in clip_errors)

    declared_paths = {spec.get("file") for spec in animations.values() if isinstance(spec, dict)}
    animation_dir = root / "animations"
    if animation_dir.is_dir():
        actual_paths = {path.relative_to(root).as_posix() for path in animation_dir.rglob("*") if path.is_file()}
        for extra in sorted(actual_paths - declared_paths):
            errors.append(f"unmanifested animation asset: {extra}")

    return {
        "pack_id": manifest.get("id"),
        "pack_name": manifest.get("name"),
        "version": manifest.get("version"),
        "canvas": {"width": width, "height": height},
        "declared_clip_count": len(animations),
        "validated_clip_count": sum(1 for row in rows if row["check"] == "PASS"),
        "prototype_art_notice": manifest.get("author"),
        "license_notice": manifest.get("license"),
        "rows": rows,
        "errors": errors,
    }


def write_reports(report: dict[str, Any], outdir: Path) -> None:
    outdir.mkdir(parents=True, exist_ok=True)
    (outdir / "senko_companion_v3_validation.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    fields = ["id", "name", "purpose", "required_frames", "decoded_frames", "unique_frames", "artwork",
              "software_animation", "ready", "integration", "check", "sha256", "alpha", "loop", "fps"]
    with (outdir / "senko_companion_v3_clip_matrix.csv").open("w", encoding="utf-8-sig", newline="") as output:
        writer = csv.DictWriter(output, fieldnames=fields)
        writer.writeheader()
        writer.writerows(report["rows"])
    lines = [
        "# Senko Companion v3 prototype clip inventory", "",
        f"Prototype: `{report['pack_id']}` v{report['version']}; canvas {report['canvas']['width']}x{report['canvas']['height']}; ",
        f"{report['declared_clip_count']} clips, {report['validated_clip_count']} passed integrity validation.", "",
        f"> Art status: {report['prototype_art_notice']}. License notice: {report['license_notice']}", "",
        "The prototype is a technical reference, not production Senko-san artwork. `required_frames` is the count declared by the source manifest; `decoded_frames` is independently decoded. The software-rig column records engine support separately from baked clips.", "",
        "| ID | Clip / purpose | Declared / decoded / unique frames | Alpha | Loop | Runtime route | Result |",
        "|---|---|---:|:---:|:---:|---|---|",
    ]
    for row in report["rows"]:
        counts = f"{row['required_frames']} / {row['decoded_frames']} / {row['unique_frames']}"
        lines.append(f"| `{row['id']}` | {row['name']} — {row['purpose']} | {counts} | {'yes' if row['alpha'] else 'no'} | {row['loop']} | {row['integration']} | {row['check']} |")
    lines.extend(["", "## Validation errors", ""])
    if report["errors"]:
        lines.extend(f"- {error}" for error in report["errors"])
    else:
        lines.append("None.")
    (outdir / "senko_companion_v3_clip_matrix.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prototype", type=Path, help="path to the technical prototype directory")
    parser.add_argument("--outdir", type=Path, required=True, help="directory for JSON, CSV and Markdown reports")
    args = parser.parse_args()
    report = inspect_pack(args.prototype)
    write_reports(report, args.outdir)
    print(f"Clips: {report['declared_clip_count']}; passed: {report['validated_clip_count']}; errors: {len(report['errors'])}")
    print(f"Reports: {args.outdir.resolve()}")
    for error in report["errors"][:20]:
        print(f"ERROR: {error}", file=sys.stderr)
    if len(report["errors"]) > 20:
        print(f"... {len(report['errors']) - 20} additional errors in JSON report", file=sys.stderr)
    return 0 if not report["errors"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

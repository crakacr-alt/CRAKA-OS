import argparse
import hashlib
import json
import struct
import zipfile
import zlib
from pathlib import Path


def png_chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def marker(x, y, rgba):
    size = 96
    pixels = bytearray(size * size * 4)
    for row in range(y, y + 10):
        for col in range(x, x + 10):
            offset = (row * size + col) * 4
            pixels[offset:offset + 4] = rgba
    scanlines = b"".join(b"\0" + pixels[i:i + size * 4] for i in range(0, len(pixels), size * 4))
    return (b"\x89PNG\r\n\x1a\n" + png_chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + png_chunk(b"IDAT", zlib.compress(scanlines)) + png_chunk(b"IEND", b""))


def pack(output, portrait):
    images = {}
    tracks = {}

    def track(name, fps, loop, frames):
        paths = []
        for index, frame in enumerate(frames):
            path = f"frames/{name}/{index:03d}.png"
            images[path] = frame
            paths.append(path)
        tracks[name] = {"fps": fps, "loop": loop, "frames": paths}

    width = height = 96
    if portrait:
        image = portrait.read_bytes()
        if len(image) > 4 * 1024 * 1024 or image[:16] != b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR":
            raise ValueError("Expected a PNG up to 4 MiB")
        width, height = struct.unpack_from(">II", image, 16)
        if not (1 <= width <= 2048 and 1 <= height <= 2048):
            raise ValueError("Portrait dimensions must be within 1–2048 pixels")
        track("portrait", 0, False, [image])
        states = {"idle": {"body": "portrait"}}
    else:
        track("body", 0, False, [marker(43, 42, (0, 210, 170, 255))])
        track("eyes", 3, True, [marker(43, y, (140, 180, 255, 220)) for y in (20, 26)])
        track("mouth", 8, True, [marker(43, y, (246, 93, 150, 220)) for y in (64, 70)])
        track("ears", 4, True, [marker(x, 12, (212, 150, 250, 220)) for x in (22, 56)])
        track("tail", 2, True, [marker(x, 42, (248, 179, 96, 220)) for x in (18, 26)])
        track("emotion", 5, False, [marker(x, 64, (245, 220, 100, 220)) for x in (54, 68)])
        base = {"tail": "tail", "body": "body", "eyes": "eyes", "ears": "ears"}
        states = {
            "idle": base,
            "speak": base | {"mouth": "mouth"},
            "listen": {"body": "body", "ears": "ears"},
            "think": {"body": "body", "eyes": "eyes"},
            "work": {"body": "body", "tail": "tail"},
            "sleep": {"body": "body"},
            "emotion": base | {"effects": "emotion"},
            "interact": {"body": "body", "effects": "emotion"},
        }

    manifest = {
        "schema_version": 2, "id": "local_portrait_test" if portrait else "companion_layer_test",
        "name": "Local portrait check" if portrait else "Layer timing check",
        "canvas": {"width": width, "height": height},
        "default_state": "idle", "fallback": "idle", "states": states, "tracks": tracks,
        "assets": {path: hashlib.sha256(data).hexdigest() for path, data in images.items()},
    }
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("manifest.json", json.dumps(manifest, indent=2) + "\n")
        for path, image in images.items():
            archive.writestr(path, image)


def main():
    parser = argparse.ArgumentParser(description="Build a CRAKA Companion v2 test pack")
    parser.add_argument("output", type=Path)
    parser.add_argument("--portrait", type=Path, help="Local PNG for a one-frame import check")
    args = parser.parse_args()
    pack(args.output, args.portrait)


if __name__ == "__main__":
    main()

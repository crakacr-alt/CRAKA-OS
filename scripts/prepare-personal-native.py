from pathlib import Path
import argparse
import hashlib
import shutil
import tempfile
from urllib.request import urlopen
import zipfile

ROOT = Path(__file__).resolve().parents[1]
UPSTREAM = "https://github.com/SimonSchubert/omalauncher/releases/download/v1.16.0/omalauncher-1.16.0.apk"
UPSTREAM_SHA = "b8c15fcb20a81bf30665fdd8470cc604766dca4f72df39f8f6fd5afc9546f6b6"
SHERPA = "https://codeload.github.com/k2-fsa/sherpa-onnx/zip/38016c6e0622e90bf417c35e8b47e0eb805af417"
SHERPA_SHA = "98db4b09932fb9e6bfcacaab5adb0dab0db7b436412ad94f1e4cb65fb813265f"
PROOT_SOURCE_SHA = "6878d4b2e1e6e20c1f3fa63244ef12fb97d439b01a0a389fd50b435a1a329f8c"
LIBRARIES = (
    "libaap.so", "libandroid-shmem.so", "libfastpath.so", "libonnxruntime.so",
    "libpixels.so", "libprocstat.so", "libproot-loader.so", "libproot.so",
    "libscene3d.so", "libsherpa-onnx-jni.so", "libtalloc.so", "libterminal.so",
    "libwlbridge.so",
)


def download(url, output):
    with urlopen(url, timeout=90) as response, output.open("wb") as stream:
        shutil.copyfileobj(response, stream)
    return output


def verify(path, expected):
    with path.open("rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if actual != expected:
        raise ValueError(f"{path.name}: expected SHA-256 {expected}, found {actual}")


def prepare(apk, sherpa):
    verify(apk, UPSTREAM_SHA)
    verify(sherpa, SHERPA_SHA)
    sources = [ROOT / "scripts/fetch-proot.sh"] + sorted(
        path for path in (ROOT / "patches/proot").rglob("*")
        if path.is_file() and not path.name.startswith(".")
    )
    source_sha = hashlib.sha256(b"".join(path.read_bytes() for path in sources)).hexdigest()
    if source_sha != PROOT_SOURCE_SHA:
        raise ValueError("The PRoot inputs changed. Build the native libraries from source.")

    directory = ROOT / "app/src/main/jniLibs/arm64-v8a"
    directory.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(apk) as upstream:
        for name in LIBRARIES:
            (directory / name).write_bytes(upstream.read(f"lib/arm64-v8a/{name}"))
    (directory / ".source").write_text(source_sha, encoding="ascii")

    bindings = ROOT / "app/libs/sherpa-source/com/k2fsa/sherpa/onnx"
    bindings.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(sherpa) as source:
        for name in source.namelist():
            if "/sherpa-onnx/kotlin-api/" not in name or not name.endswith(".kt"):
                continue
            content = source.read(name)
            if b"package com.k2fsa.sherpa.onnx" in content:
                (bindings / Path(name).name).write_bytes(content)
    if not (bindings / "OfflineRecognizer.kt").is_file() or not (bindings / "Tts.kt").is_file():
        raise ValueError("Sherpa Kotlin bindings are missing.")
    print("Prepared release-matched ARM64 JNI libraries and pinned Sherpa bindings.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--upstream-apk", type=Path)
    parser.add_argument("--sherpa-zip", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as work:
        path = Path(work)
        apk = args.upstream_apk or download(UPSTREAM, path / "omalauncher.apk")
        sherpa = args.sherpa_zip or download(SHERPA, path / "sherpa.zip")
        prepare(apk, sherpa)


if __name__ == "__main__":
    main()

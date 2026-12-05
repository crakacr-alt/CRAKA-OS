import argparse
import hashlib
import pathlib
import tempfile
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
EXPECTED = "b18a9cdee87cb86ef6463f5d2ea47bc752c8b50ac9a6d2c3448f52f2265bacb0"
SIZE = 52216361

def main():
    parser = argparse.ArgumentParser(description="Reconstruct the original CRAKA transfer archive without downloading from chat.")
    parser.add_argument("output", type=pathlib.Path)
    args = parser.parse_args()
    output = args.output.resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    if output.exists():
        raise FileExistsError(output)
    digest = hashlib.sha256()
    temp = None
    try:
        with tempfile.NamedTemporaryFile(dir=output.parent, suffix=".zip.tmp", delete=False) as handle:
            temp = pathlib.Path(handle.name)
            for i in range(25):
                part = ROOT / "parts" / f"CRAKA_Transfer_Full.zip.part{i:03d}"
                data = part.read_bytes()
                if len(data) != (1884713 if i == 24 else 2097152):
                    raise ValueError(f"Incorrect part size: {part.name}")
                digest.update(data)
                handle.write(data)
        if temp.stat().st_size != SIZE or digest.hexdigest() != EXPECTED:
            raise ValueError("Archive SHA-256 or size mismatch")
        with zipfile.ZipFile(temp) as archive:
            if len(archive.infolist()) != 91 or archive.testzip() is not None:
                raise ValueError("ZIP integrity check failed")
        if output.exists():
            raise FileExistsError(output)
        temp.rename(output)
        print(f"Verified: {output} ({SIZE} bytes, 91 files, SHA-256 {EXPECTED})")
    finally:
        if temp is not None and temp.exists():
            temp.unlink()

if __name__ == "__main__":
    main()

import hashlib
import importlib.util
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

spec = importlib.util.spec_from_file_location("compiler", Path(__file__).with_name("build-senko-pack.py"))
compiler = importlib.util.module_from_spec(spec)
spec.loader.exec_module(compiler)


class PackTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "source").mkdir()
        self.plan = {
            "authoring_version": 1, "id": "test", "name": "Test",
            "canvas": {"width": 32, "height": 32}, "default_state": "idle",
            "tracks": {
                "body": {"zone": "body", "source": "source/body.png", "fps": 0, "loop": False},
                "hands": {"zone": "hands", "source": "source/hands.png", "region": [8, 8, 8, 8],
                          "grid": {"columns": 2, "rows": 1, "cells": [1, 0, 1]}, "fps": 6, "loop": True, "optional": True},
            },
            "states": {"idle": {"body": "body"}, "play": {"body": "body", "hands": "hands"}},
        }
        body = Image.new("RGBA", (32, 32))
        ImageDraw.Draw(body).rectangle((4, 4, 27, 27), fill=(200, 150, 100, 255))
        body.save(self.root / "source/body.png")
        self.output = self.root / "result.zip"

    def run_build(self, draft=False):
        path = self.root / "plan.json"
        path.write_text(json.dumps(self.plan))
        return compiler.build(path, self.output, draft)

    def hands(self):
        sheet = Image.new("RGBA", (16, 8))
        draw = ImageDraw.Draw(sheet)
        draw.rectangle((1, 1, 3, 5), fill=(255, 0, 0, 255))
        draw.rectangle((9, 1, 11, 5), fill=(0, 255, 0, 255))
        sheet.save(self.root / "source/hands.png")

    def test_grid_order_hashes_regions_and_repeat(self):
        self.hands()
        report = self.run_build()
        self.assertEqual(report["frames"], 3)
        with zipfile.ZipFile(self.output) as pack:
            manifest = json.loads(pack.read("manifest.json"))
            paths = manifest["tracks"]["hands"]["frames"]
            self.assertEqual(paths[0], paths[2])
            self.assertNotEqual(paths[0], paths[1])
            self.assertEqual(manifest["regions"][paths[0]], [8, 8, 8, 8])
            import io
            with Image.open(io.BytesIO(pack.read(paths[0]))) as frame:
                self.assertEqual(frame.convert("RGBA").getpixel((2, 2)), (0, 255, 0, 255))
            for path, digest in manifest["assets"].items():
                self.assertEqual(hashlib.sha256(pack.read(path)).hexdigest(), digest)
        first = self.output.read_bytes()
        self.run_build()
        self.assertEqual(first, self.output.read_bytes())

    def test_missing_optional_draft_and_strict(self):
        self.assertIn("hands", self.run_build(True)["missing_optional"])
        old = self.output.read_bytes()
        with self.assertRaises(ValueError):
            self.run_build()
        self.assertEqual(old, self.output.read_bytes())

    def test_rejects_bad_grid_and_opaque_and_traversal(self):
        self.hands()
        self.plan["tracks"]["hands"]["grid"]["columns"] = 3
        with self.assertRaises(ValueError):
            self.run_build(True)
        self.plan["tracks"]["hands"]["grid"]["columns"] = 2
        Image.new("RGBA", (16, 8), (255, 0, 0, 255)).save(self.root / "source/hands.png")
        with self.assertRaises(ValueError):
            self.run_build()
        self.plan["tracks"]["hands"]["source"] = "source/../plan.json"
        with self.assertRaises(ValueError):
            self.run_build(True)

    def test_draft_reuses_same_body_layers_only(self):
        self.hands()
        self.plan["states"]["idle"]["hands"] = "hands"
        self.plan["tracks"]["wave"] = dict(self.plan["tracks"]["hands"], source="source/wave.png")
        self.plan["states"]["play"]["hands"] = "wave"
        self.plan["states"]["sleep"] = {"body": "body"}
        self.run_build(True)
        with zipfile.ZipFile(self.output) as pack:
            states = json.loads(pack.read("manifest.json"))["states"]
            self.assertEqual(states["play"]["hands"], "hands")
            self.assertNotIn("hands", states["sleep"])

    def test_mouth_sheet_names(self):
        self.hands()
        self.plan["viseme_sheet"] = {
            "source": "source/hands.png", "region": [8, 8, 8, 8],
            "grid": {"columns": 2, "rows": 1}, "names": ["rest", "a"],
        }
        self.assertEqual(self.run_build()["visemes"], ["a", "rest"])


if __name__ == "__main__":
    unittest.main()

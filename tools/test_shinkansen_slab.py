"""Check the generated slab models without launching the client."""
import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/create_real_trains"
TRACK = "shinkansen_slab_track"
MODEL = ROOT / "models/block" / TRACK


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def quads(name, joined=False):
    elements = load(MODEL / (name + ".json"))["elements"]
    return sum(1 for part in elements for face in part["faces"].values()
               if not joined or "cullface" not in face)


class SlabModels(unittest.TestCase):
    def test_all_native_shapes_and_variants(self):
        variants = load(ROOT / "blockstates" / (TRACK + ".json"))["variants"]
        shapes = "none zo xo pd nd cr_o cr_d cr_pdx cr_pdz cr_ndx cr_ndz as aw an ae ts tw tn te"
        self.assertEqual(set(variants), {"shape=" + s for s in shapes.split()})
        for key, entries in variants.items():
            if key == "shape=none":
                continue
            if isinstance(entries, list):
                weight = 3 if key in ("shape=zo", "shape=xo") else 2
                self.assertEqual([v.get("weight", 1) for v in entries], [weight, weight, 1])
                axis = key.split("=")[1]
                self.assertEqual([e["model"].split("/")[-1] for e in entries],
                                 [axis, axis + "_weathered", axis + "_joint"])
            for v in entries if isinstance(entries, list) else [entries]:
                self.assertTrue((ROOT / "models" / (v["model"].split(":")[1] + ".json")).is_file())

    def test_valid_geometry_and_end_caps(self):
        for path in MODEL.glob("*.json"):
            data = load(path)
            for ref in data["textures"].values():
                self.assertTrue((ROOT / "textures" / (ref.split(":")[1] + ".png")).is_file(), ref)
            if "parent" in data:
                self.assertTrue((ROOT / "models" / (data["parent"].split(":")[1] + ".json")).is_file())
                continue
            for part in data["elements"]:
                for lo, hi in zip(part["from"], part["to"]):
                    self.assertTrue(-16 <= lo < hi <= 32, path)
                for side, face in part["faces"].items():
                    self.assertIn(face["texture"][1:], data["textures"])
                    self.assertTrue(all(0 <= t <= 16 for t in face["uv"]))
                    if "cullface" in face:
                        self.assertEqual(side, face["cullface"])
                        self.assertNotIn("rotation", part)
                        axis = 0 if side in ("west", "east") else 2
                        low = side in ("north", "west")
                        self.assertEqual(part["from" if low else "to"][axis], 0 if low else 16)

    def test_continuous_stop_face_across_joint(self):
        for axis in ("xo", "zo", "nd", "pd"):
            d = load(MODEL / (axis + "_joint.json"))
            planes = [part["faces"]["up"] for part in d["elements"]
                      if part["faces"].get("up", {}).get("texture") == "#joint"]
            self.assertEqual(len(planes), 3)
            for face in planes:
                self.assertEqual(face.get("rotation", 0), 270 if axis == "xo" else 0)
            front, stop, rear = sorted(face["uv"][1::2] for face in planes)
            self.assertEqual([front[0], front[1], stop[1], rear[1]], [0, stop[0], rear[0], 16])

    def test_alignment_and_quad_budget(self):
        for axis in ("xo", "zo", "pd", "nd"):
            i = 2 if axis == "xo" else 0
            for suffix in ("", "_joint"):
                data = load(MODEL / (axis + suffix + ".json"))
                heads = [el for el in data["elements"]
                         if el["faces"].get("up", {}).get("texture") == "#running"]
                self.assertEqual(len(heads), 2)
                centres = sorted((el["from"][i] + el["to"][i]) / 2 for el in heads)
                self.assertAlmostEqual(centres[1] - centres[0], 30.88)
            if axis in ("zo", "xo"):
                self.assertLessEqual(6 * quads(axis, True) + quads(axis + "_joint", True), 421)
            else:
                self.assertLessEqual(4 * quads(axis) + quads(axis + "_joint"), 503)
        self.assertLessEqual(sum(quads(n) for n in ("tie", "segment_left", "segment_right")), 61)


if __name__ == "__main__":
    unittest.main()

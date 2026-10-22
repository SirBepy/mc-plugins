"""Checks the Void Sovereign pack and rig: every rig part has a cuboid model and an item definition inside
the model range, the part tree, poses and anchors are consistent, and the generator's output is
deterministic and matches what is committed.

Run from server/resourcepacks/: python -m unittest test_sovereign_models
"""

import io
import json
import unittest

from PIL import Image

import sovereign_models as tm

REQUIRED_POSES = {"idle", "walk_a", "walk_b", "mark_windup", "mark_hit", "collapse_windup", "collapse_hit", "well",
                  "decoy", "fracture_windup", "fracture_hit", "blink", "stagger"}


class SovereignModelsTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.rig = json.loads(tm.RIG_PATH.read_text(encoding="utf-8"))
        cls.parts = {p["name"]: p for p in cls.rig["parts"]}

    def test_the_rig_parses_and_names_its_base_mob(self):
        self.assertEqual("void_sovereign", self.rig["id"])
        self.assertTrue(self.rig["_doc"])
        self.assertEqual("enderman", self.rig["hitbox"]["entity"])
        self.assertGreater(self.rig["hitbox"]["scaleAttribute"], 0)
        self.assertEqual(len(self.parts), len(self.rig["parts"]), "part names must be unique")

    def test_every_part_has_a_model_and_an_item_definition_in_range(self):
        for name, part in self.parts.items():
            self.assertEqual(f"claudesmp:guardian/sovereign_{name}", part["model"])
            definition = json.loads((tm.ITEMS_DIR / f"sovereign_{name}.json").read_text(encoding="utf-8"))["model"]
            self.assertEqual(f"claudesmp:item/guardian/sovereign_{name}", definition["model"])
            self.assertEqual(3, len(definition["tints"]))
            model = json.loads((tm.MODEL_DIR / f"sovereign_{name}.json").read_text(encoding="utf-8"))
            self.assertTrue(model["elements"], name)
            for el in model["elements"]:
                for v in el["from"] + el["to"]:
                    self.assertTrue(-16 <= v <= 32, f"{name} leaves the model range: {v}")

    def test_parents_come_before_children_and_tiers_are_known(self):
        seen = set()
        for part in self.rig["parts"]:
            self.assertTrue(part["parent"] is None or part["parent"] in seen, part["name"])
            seen.add(part["name"])
            self.assertTrue(set(part["tiers"]) <= {"normal", "heroic", "mythic"}, part["name"])

    def test_tiers_add_parts_and_never_drop_any(self):
        def spawned(tier):
            return {n for n, p in self.parts.items() if tier in p["tiers"]}
        self.assertLess(spawned("normal"), spawned("heroic"))
        self.assertLess(spawned("heroic"), spawned("mythic"))
        self.assertIn("halo", spawned("mythic") - spawned("heroic"))
        self.assertIn("rift_ring", spawned("heroic") - spawned("normal"))

    def test_poses_cover_the_attack_kit_and_only_name_real_parts(self):
        self.assertTrue(REQUIRED_POSES <= set(self.rig["poses"]))
        for pose, entries in self.rig["poses"].items():
            for part in entries:
                self.assertIn(part, self.parts, f"{pose} poses an unknown part {part}")

    def test_anchors_sit_on_real_parts(self):
        for name in ("core", "eyes", "palm_r", "palm_l", "orb_r", "orb_l", "crown"):
            self.assertIn(self.rig["anchors"][name]["part"], self.parts)

    def test_palettes_have_the_three_tint_colours(self):
        for tier in ("normal", "heroic", "mythic"):
            self.assertEqual(3, len(self.rig["palettes"][tier]))

    def test_the_generator_is_deterministic_and_matches_what_is_committed(self):
        first = tm.outputs()
        second = tm.outputs()
        for (path, a), (_, b) in zip(first, second):
            if isinstance(a, Image.Image):
                self.assertEqual(a.tobytes(), b.tobytes())
                committed = Image.open(path).convert("RGBA")
                self.assertEqual(a.tobytes(), committed.tobytes(), "sovereign.png is stale, rerun sovereign_models.py")
            else:
                self.assertEqual(a, b)
                committed = json.loads(path.read_text(encoding="utf-8"))
                self.assertEqual(json.loads(json.dumps(a)), committed, f"{path.name} is stale, rerun sovereign_models.py")

    def test_the_atlas_is_a_png_the_models_can_sample(self):
        buf = io.BytesIO()
        tm.texture().save(buf, "PNG")
        self.assertEqual((tm.ATLAS, tm.ATLAS), Image.open(io.BytesIO(buf.getvalue())).size)


if __name__ == "__main__":
    unittest.main()

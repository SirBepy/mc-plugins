"""Checks samurai_kabuto.py, Cosmetic token request #5 (ImMijo): the combined look he picked, and
its wiring into the join pack's netherite helmet definition.

Run from server/resourcepacks/: python -m unittest test_samurai_kabuto
"""

import json
import unittest

import samurai_kabuto as k

ITEMS = k.ROOT / "claudesmp-items" / "assets" / "minecraft" / "items"


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


class SamuraiKabutoTest(unittest.TestCase):
    def test_model_is_what_the_generator_writes_and_fits_the_element_range(self):
        model = read(k.ASSETS / "models" / "item" / "samurai_kabuto.json")
        self.assertEqual(model, json.loads(json.dumps(k.model())))
        self.assertIn("head", model["display"])
        for el in model["elements"]:
            for lo, hi in zip(el["from"], el["to"]):
                self.assertTrue(-16 <= lo <= hi <= 32, el)

    def test_icon_is_a_16x16_sprite_with_tusks_and_no_moustache(self):
        self.assertEqual([len(row) for row in k.ICON], [16] * 16)
        self.assertEqual(k.icon().size, (16, 16))
        self.assertNotIn("WWWW", "".join(k.ICON))

    def test_mask_has_tusks_and_no_white_moustache(self):
        teeth = [e for e in k.mempo() if e["mat"] == "teeth"]
        self.assertFalse([e for e in teeth if e["rot"]])  # the moustache was the only rotated white
        self.assertEqual(len([e for e in teeth if e["to"][1] - e["from"][1] > 1.5]), 2)  # tusks

    def test_cosmetic_5_draws_the_kabuto_on_the_head_and_the_icon_elsewhere(self):
        definition = read(ITEMS / "netherite_helmet.json")["model"]
        kabuto = {c["when"]: c["model"] for c in definition["cases"]}["cosmetic_5"]
        self.assertEqual(kabuto["property"], "minecraft:display_context")
        self.assertEqual({c["when"]: c["model"]["model"] for c in kabuto["cases"]},
                         {"head": "claudesmp:item/samurai_kabuto"})
        self.assertEqual(kabuto["fallback"]["model"], "claudesmp:item/samurai_kabuto_icon")


if __name__ == "__main__":
    unittest.main()

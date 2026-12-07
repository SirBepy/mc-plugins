"""Checks samurai_kabuto.py, Cosmetic token request #5: every variant builds inside the item-model
element range and has a 16x16 inventory sprite.

Run from server/resourcepacks/: python -m unittest test_samurai_kabuto
"""

import unittest

import samurai_kabuto as k


class SamuraiKabutoTest(unittest.TestCase):
    def test_every_variant_builds_a_head_model_and_an_icon(self):
        for name, parts in k.VARIANTS.items():
            model = k.build(parts(), "claudesmp:item/samurai_kabuto")
            self.assertIn("head", model["display"])
            for el in model["elements"]:
                for lo, hi in zip(el["from"], el["to"]):
                    self.assertTrue(-16 <= lo <= hi <= 32, (name, el))
            self.assertEqual([len(row) for row in k.ICONS[name]], [16] * 16, name)
            self.assertEqual(k.icon(name).size, (16, 16))


if __name__ == "__main__":
    unittest.main()

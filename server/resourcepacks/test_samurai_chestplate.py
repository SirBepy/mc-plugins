"""Checks samurai_chestplate.py, Cosmetic token request #6: every variant paints a worn sheet that
stays inside vanilla netherite's body and arm footprint, and has a 16x16 sprite in the chestplate shape.

Run from server/resourcepacks/: python -m unittest test_samurai_chestplate
"""

import unittest

import samurai_chestplate as c
from dragonscale_armor import ICON_MASKS


class SamuraiChestplateTest(unittest.TestCase):
    def test_worn_sheet_paints_body_and_arms_only(self):
        for name in c.VARIANTS:
            img = c.humanoid(name)
            self.assertEqual(img.size, (64, 32))
            painted = {(x, y) for y in range(32) for x in range(64) if img.getpixel((x, y))[3]}
            self.assertTrue(painted, name)
            for faces in (c.BODY_FACES, c.ARM_FACES):
                for x0, y0, w, h in faces.values():
                    inside = sum((x, y) in painted for y in range(y0, y0 + h) for x in range(x0, x0 + w))
                    self.assertGreater(inside, 0, (name, x0, y0))
            self.assertFalse([p for p in painted if p[1] < 16 and p[0] < 32], "head or leg region painted")
            self.assertFalse([p for p in painted if p[0] >= 56], "past the arm faces")

    def test_icon_is_a_16x16_sprite_inside_the_vanilla_chestplate_shape(self):
        mask = ICON_MASKS["chestplate"]
        for name in c.VARIANTS:
            self.assertEqual([len(row) for row in c.ICONS[name]], [16] * 16, name)
            self.assertEqual(c.icon(name).size, (16, 16))
            for y, row in enumerate(c.ICONS[name]):
                for x, ch in enumerate(row):
                    if ch != ".":
                        self.assertEqual(mask[y][x], "#", (name, x, y))

    def test_variants_differ_and_share_the_kabuto_colours(self):
        self.assertNotEqual(c.humanoid("shogun").tobytes(), c.humanoid("lacing").tobytes())
        import samurai_kabuto as k
        self.assertIs(c.BASE, k.BASE)


if __name__ == "__main__":
    unittest.main()

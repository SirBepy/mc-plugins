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

    def test_final_mixes_shogun_layout_with_lacing_and_thin_gold(self):
        gold, dark, cord = (c.BASE[k] for k in ("gold", "gold_dark", "cord"))
        final, shogun = c.humanoid("final"), c.humanoid("shogun")
        self.assertNotEqual(final.tobytes(), shogun.tobytes())
        self.assertNotEqual(final.tobytes(), c.humanoid("lacing").tobytes())

        def count(img, box, colour):
            x0, y0, w, h = box
            near = lambda p: p[3] and max(abs(a - b) for a, b in zip(p[:3], colour)) <= 30
            return sum(near(img.getpixel((x, y))) for y in range(y0, y0 + h) for x in range(x0, x0 + w))

        # less bright gold than shogun on the chest; the black forearm (arm rows 8..11) carries only a rivet
        self.assertLess(count(final, c.BODY_FACES["front"], gold), count(shogun, c.BODY_FACES["front"], gold))
        arm = c.ARM_FACES["front"]
        fore = (arm[0], arm[1] + 8, arm[2], 4)
        self.assertLessEqual(count(final, fore, gold), 1)  # one small rivet, never a gold guard
        self.assertGreater(count(final, fore, c.BASE["lacquer"]), 4)
        self.assertGreater(count(final, c.BODY_FACES["front"], cord), count(shogun, c.BODY_FACES["front"], cord))
        # the chest crest is still bright gold
        self.assertGreater(count(final, c.BODY_FACES["front"], gold), 0)

    def test_cosmetic_6_wires_the_final_look_into_the_pack(self):
        import json
        assets = c.ROOT / "claudesmp-items" / "assets"
        definition = json.loads((assets / "minecraft" / "items" / "netherite_chestplate.json").read_text(encoding="utf-8"))
        cases = {x["when"]: x["model"] for x in definition["model"]["cases"]}
        self.assertEqual(cases["cosmetic_6"]["model"], "claudesmp:item/samurai_chestplate")
        self.assertIn("dragonscale", cases)  # the dragonscale chestplate keeps its look
        equipment = json.loads((assets / "claudesmp" / "equipment" / "samurai_chestplate.json").read_text(encoding="utf-8"))
        self.assertEqual(equipment["layers"]["humanoid"], [{"texture": "claudesmp:samurai_chestplate"}])
        model = json.loads((assets / "claudesmp" / "models" / "item" / "samurai_chestplate.json").read_text(encoding="utf-8"))
        self.assertEqual(model["textures"]["layer0"], "claudesmp:item/samurai_chestplate")

    def test_shipped_pack_textures_are_the_shogun_variant(self):
        # ImMijo dropped the mix and picked variant 1 (2026-12-14).
        from PIL import Image
        self.assertEqual(c.SHIPPED, "shogun")
        base = c.ROOT / "claudesmp-items" / "assets" / "claudesmp" / "textures"
        worn = Image.open(base / "entity" / "equipment" / "humanoid" / "samurai_chestplate.png").convert("RGBA")
        self.assertEqual(worn.tobytes(), c.humanoid("shogun").tobytes())
        icon = Image.open(base / "item" / "samurai_chestplate.png").convert("RGBA")
        self.assertEqual(icon.tobytes(), c.icon("shogun").tobytes())


if __name__ == "__main__":
    unittest.main()

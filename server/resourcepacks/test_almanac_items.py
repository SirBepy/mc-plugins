"""Checks the Almanac's unique-reward looks (almanac_items.py) inside the built join pack: every item model
the Almanac plugin stamps has a definition, its models and textures exist, and the antlers stand clear of
the head and stay inside the model bounds.

Run from server/resourcepacks/: python -m unittest test_almanac_items
"""

import json
import re
import tempfile
import unittest
import zipfile
from pathlib import Path

import almanac_items
import build_server_pack

ROOT = Path(__file__).resolve().parents[2]
REWARD_ITEMS = ROOT / "almanac" / "src" / "main" / "java" / "dev" / "sirbepy" / "mc" / "almanac" / "reward" / "RewardItems.java"

HAT_TOP = 15.2  # the skin's hat layer, model pixels


def asset(ref, kind, ext):
    namespace, path = ref.split(":", 1)
    return f"assets/{namespace}/{kind}/{path}.{ext}"


class AlmanacItemsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        out = Path(tmp.name) / "pack.zip"
        build_server_pack.build(out)
        with zipfile.ZipFile(out) as zf:
            cls.entries = {name: zf.read(name) for name in zf.namelist()}

    def json(self, name):
        self.assertIn(name, self.entries)
        return json.loads(self.entries[name])

    def models_of(self, node):
        if node["type"] == "minecraft:model":
            yield node["model"]
        elif node["type"] == "minecraft:select":
            for case in node["cases"]:
                yield from self.models_of(case["model"])
            yield from self.models_of(node["fallback"])

    def test_every_item_model_the_plugin_stamps_has_a_definition_in_the_pack(self):
        stamped = re.findall(r'key\("(claudesmp:almanac/[a-z_]+)"\)', REWARD_ITEMS.read_text(encoding="utf-8"))
        self.assertEqual(sorted(stamped), ["claudesmp:almanac/antler_helmet", "claudesmp:almanac/breeding_monument",
                                           "claudesmp:almanac/golden_egg"])
        for ref in stamped:
            self.json(asset(ref, "items", "json"))

    def test_every_model_resolves_and_every_own_texture_exists(self):
        for name in ("antler_helmet", "golden_egg", "breeding_monument"):
            definition = self.json(f"assets/claudesmp/items/almanac/{name}.json")["model"]
            for ref in self.models_of(definition):
                model = self.json(asset(ref, "models", "json"))
                for texture in model["textures"].values():
                    if texture.startswith("claudesmp:"):
                        self.assertIn(asset(texture, "textures", "png"), self.entries, texture)

    def test_the_helmet_shows_the_antlers_only_on_the_head(self):
        definition = self.json("assets/claudesmp/items/almanac/antler_helmet.json")["model"]
        self.assertEqual(definition["property"], "minecraft:display_context")
        self.assertEqual([c["when"] for c in definition["cases"]], ["head"])
        self.assertEqual(definition["cases"][0]["model"]["model"], "claudesmp:item/almanac/antler_helmet_worn")
        self.assertEqual(definition["fallback"]["model"], "claudesmp:item/almanac/antler_helmet_icon")

    def test_the_antlers_rise_from_inside_the_head_and_clear_the_hat_layer(self):
        elements = self.json("assets/claudesmp/models/item/almanac/antler_helmet_worn.json")["elements"]
        self.assertEqual(len(elements), 10, "five parts per antler")
        roots = [e for e in elements if e["from"][1] == almanac_items.BASE_Y]
        self.assertEqual(len(roots), 2, "each antler's beam starts at the same height, inside the head cube")
        self.assertLess(almanac_items.BASE_Y, almanac_items.HEAD_TOP)
        self.assertTrue(all(e["to"][1] > HAT_TOP for e in elements))

    def test_every_element_stays_inside_the_model_bounds(self):
        for name in ("antler_helmet_worn", "breeding_monument"):
            for e in self.json(f"assets/claudesmp/models/item/almanac/{name}.json")["elements"]:
                for v in e["from"] + e["to"]:
                    self.assertTrue(-16 <= v <= 32, (name, e))

    def test_the_antlers_mirror_each_other(self):
        elements = self.json("assets/claudesmp/models/item/almanac/antler_helmet_worn.json")["elements"]
        left, right = elements[:5], elements[5:]
        for a, b in zip(left, right):
            self.assertAlmostEqual(a["rotation"]["z"], -b["rotation"]["z"])
            self.assertAlmostEqual(a["from"][1], b["from"][1])
            self.assertAlmostEqual((a["from"][0] + a["to"][0]) / 2 - 8, -((b["from"][0] + b["to"][0]) / 2 - 8), places=3)

    def test_the_monument_fits_one_block_wide_and_the_hitbox_height(self):
        elements = self.json("assets/claudesmp/models/item/almanac/breeding_monument.json")["elements"]
        self.assertEqual(max(e["to"][1] for e in elements), 24, "1.5 blocks, the Interaction's height")
        self.assertTrue(all(0 <= v <= 16 for e in elements for i, v in enumerate(e["from"] + e["to"]) if i % 3 != 1))

    def test_every_cosmetic_key_the_plugin_stamps_is_selected_by_the_paper_definition(self):
        source = REWARD_ITEMS.read_text(encoding="utf-8")
        self.assertIn('"cosmetic_almanac_" + reward.id()', source)
        ids = re.findall(r'^\s+(?:VERDANT_WREATH|MARITIME_HAT|PASTORAL_HEADPIECE)\("([a-z_]+)"',
                         (ROOT / "almanac" / "src" / "main" / "java" / "dev" / "sirbepy" / "mc" / "almanac" / "reward" / "Reward.java")
                         .read_text(encoding="utf-8"), re.M)
        self.assertEqual(sorted(ids), sorted(almanac_items.COSMETICS))
        definition = self.json("assets/minecraft/items/paper.json")["model"]
        self.assertEqual(definition["property"], "minecraft:custom_model_data")
        self.assertEqual(sorted(c["when"] for c in definition["cases"]), sorted(f"cosmetic_almanac_{n}" for n in ids))
        self.assertEqual(definition["fallback"]["model"], "minecraft:item/paper", "plain paper keeps its vanilla look")

    def test_each_cosmetic_is_worn_on_the_head_and_flat_everywhere_else(self):
        definition = self.json("assets/minecraft/items/paper.json")["model"]
        for case in definition["cases"]:
            name = case["when"].removeprefix("cosmetic_almanac_")
            inner = case["model"]
            self.assertEqual(inner["property"], "minecraft:display_context")
            self.assertEqual([c["when"] for c in inner["cases"]], ["head"])
            self.assertEqual(inner["cases"][0]["model"]["model"], f"claudesmp:item/almanac/cosmetic_{name}_worn")
            self.assertEqual(inner["fallback"]["model"], f"claudesmp:item/almanac/cosmetic_{name}_icon")
            for ref in self.models_of(inner):
                model = self.json(asset(ref, "models", "json"))
                for texture in model["textures"].values():
                    self.assertIn(asset(texture, "textures", "png"), self.entries, texture)

    def test_cosmetics_stay_in_bounds_and_clear_the_skins_hat_layer(self):
        for name in almanac_items.COSMETICS:
            elements = self.json(f"assets/claudesmp/models/item/almanac/cosmetic_{name}_worn.json")["elements"]
            self.assertGreater(len(elements), 4, name)
            for e in elements:
                self.assertTrue(all(-16 <= v <= 32 for v in e["from"] + e["to"]), (name, e))
                slack = 0.0
                if "rotation" in e:
                    slack = sum((b - a) ** 2 for a, b in zip(e["from"], e["to"])) ** 0.5 / 2
                # A piece either stays out of the hat layer's box (x/z 0.8..15.2, up to y 15.2) or wraps all of it
                # horizontally, like a hat band; anything in between would z-fight with the skin.
                overlaps = (e["from"][0] + slack < 15.2 and e["to"][0] - slack > 0.8 and e["from"][2] + slack < 15.2
                            and e["to"][2] - slack > 0.8 and e["from"][1] + slack < HAT_TOP)
                wraps = e["from"][0] < 0.8 and e["to"][0] > 15.2 and e["from"][2] < 0.8 and e["to"][2] > 15.2 and "rotation" not in e
                inside = overlaps and not wraps
                self.assertFalse(inside, (name, e))


if __name__ == "__main__":
    unittest.main()

import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import build_rmf_cookbook_names as builder


class CookbookNamesTest(unittest.TestCase):
    def test_every_vanilla_titled_food_is_renamed(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "pack.zip"
            paths = builder.build(output=output)
            with zipfile.ZipFile(output) as pack:
                text = "".join(pack.read(p).decode() for p in paths)
                tomato = json.loads(pack.read("data/rmf/dialog/cookbook/ingredients/tomato.json"))
                self.assertIn("pack.mcmeta", pack.namelist())
            self.assertEqual({"text": "Tomato"}, tomato["title"])
            self.assertNotIn("item.minecraft.", text)
            self.assertIn("data/rmf/dialog/cookbook_ingredients.json", paths)


if __name__ == "__main__":
    unittest.main()

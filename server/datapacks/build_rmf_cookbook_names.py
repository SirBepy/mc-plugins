"""Builds rmf-cookbook-names.zip, an override datapack for the Reg's More Foods cookbook.

The cookbook titles foods that ride on vanilla items by the vanilla item key (tomato is
"item.minecraft.beetroot") and relies on the client mod renaming it. A client without that rename
reads "Beetroot" over the tomato page. The override swaps those keys for the pack's own food names.

The output is generated, never committed: Reg's More Foods is All Rights Reserved.
"""
import json
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOURCE = HERE / "reg-more-foods-v1.5.2+26.3.zip"
OUTPUT = HERE / "build" / "rmf-cookbook-names.zip"

# Vanilla carrier item -> the food's name, shown literally so no language file is involved.
NAMES = {
    "angler_pottery_sherd": "Cottage Cheese",
    "archer_pottery_sherd": "Dough",
    "arms_up_pottery_sherd": "Lettuce Leaf",
    "beetroot": "Tomato",
    "beetroot_seeds": "Tomato Seeds",
    "beetroot_soup": "Tomato Sauce",
    "bordure_indented_banner_pattern": "Pasta",
    "brewer_pottery_sherd": "Cheese",
    "burn_pottery_sherd": "Salt",
    "danger_pottery_sherd": "Apple Cider Vinegar",
    "field_masoned_banner_pattern": "Rice Grain",
    "flower_banner_pattern": "Barrel of Water",
    "guster_banner_pattern": "Vegetable Oil",
    "phantom_membrane": "Mixed Herbs",
    "poisonous_potato": "Tofu",
    "rabbit_foot": "Barrel of Milk",
    "skull_banner_pattern": "Seasoning",
}

PACK_META = {"pack": {"description": "Reg's More Foods cookbook shows food names", "min_format": [121, 0], "max_format": [121, 0]}}


def rename(node):
    """Returns the node with every carrier translation key replaced, and how many were."""
    if isinstance(node, list):
        done = [rename(child) for child in node]
        return [child for child, _ in done], sum(count for _, count in done)
    if not isinstance(node, dict):
        return node, 0
    key = node.get("translate", "")
    if isinstance(key, str) and key.startswith("item.minecraft.") and key[15:] in NAMES:
        swapped = {k: v for k, v in node.items() if k != "translate"}
        swapped["text"] = NAMES[key[15:]]
        node, count = swapped, 1
    else:
        count = 0
    out = {}
    for name, child in node.items():
        out[name], found = rename(child)
        count += found
    return out, count


def build(source=SOURCE, output=OUTPUT):
    """Writes the override pack and returns the dialog paths it overrides."""
    changed = {}
    with zipfile.ZipFile(source) as original:
        for path in original.namelist():
            if path.startswith("data/rmf/dialog/") and path.endswith(".json"):
                document, count = rename(json.loads(original.read(path).decode("utf-8-sig")))
                if count:
                    changed[path] = document
    output = Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as pack:
        pack.writestr("pack.mcmeta", json.dumps(PACK_META, indent=2))
        for path, document in sorted(changed.items()):
            pack.writestr(path, json.dumps(document, indent=2, ensure_ascii=True))
    return sorted(changed)


if __name__ == "__main__":
    paths = build()
    print(f"{len(paths)} dialogs overridden -> {OUTPUT}")
    sys.exit(0 if paths else 1)

"""Generates the Almanac's three unique-reward looks (docs/almanac.md 2.7): the antlered helmet, the
golden egg and the Breeding Monument. Each item is picked by the `item_model` component the Almanac
plugin stamps (claudesmp:almanac/<name>), so no vanilla item definition is touched.

Writes into claudesmp-items/assets/claudesmp/:
    items/almanac/antler_helmet.json         head: the 3D antlers; everywhere else: a flat icon
    models/item/almanac/antler_helmet_worn.json, antler_helmet_icon.json
    textures/item/almanac/antler.png (bark and tine strip), antler_helmet_icon.png
    items/almanac/golden_egg.json, models/item/almanac/golden_egg.json, textures/item/almanac/golden_egg.png
    items/almanac/breeding_monument.json, models/item/almanac/breeding_monument.json  (vanilla block textures)

    python server/resourcepacks/almanac_items.py

Worn placement (see golden_halo.py, javap-verified): a head item's model point v (pixels) lands at
head-bone (-0.625 (v.x/16 - 0.5), -0.25 - 0.625 (v.y/16 - 0.5), 0.625 (v.z/16 - 0.5)) blocks, so one
model pixel is 0.625 head pixels, the head spans model x and z 1.6..14.4, its top is model y 14.4
and the skin's hat layer reaches y 15.2. Element rotation is free-angle in 26.3 and X applies first.
"""

import math
import random
from pathlib import Path

from pack_io import write_json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent
ASSETS = ROOT / "claudesmp-items" / "assets" / "claudesmp"
ITEMS = ASSETS / "items" / "almanac"
MODELS = ASSETS / "models" / "item" / "almanac"
TEXTURES = ASSETS / "textures" / "item" / "almanac"

HEAD_TOP = 14.4
# Antlers start inside the head cube (hidden) and clear the hat layer's top at 15.2.
BASE_Y = 14.0

BARK = [(92, 62, 36), (110, 76, 44), (78, 52, 30), (124, 88, 52)]
TINE = (214, 190, 150)
TINE_SHADE = (186, 160, 120)


def box(base, size, tilt_z=0.0, tilt_x=0.0):
    """A box standing on `base` (its bottom centre), tilted about that point; X applies before Z."""
    bx, by, bz = base
    w, h, d = size
    faces = {side: {"texture": "#antler", "uv": [0, 0, 8, 8]} for side in ("north", "south", "east", "west", "up", "down")}
    # The top face of a segment is where it ends in a tip, so it takes the pale tine texels.
    faces["up"] = {"texture": "#antler", "uv": [8, 0, 16, 8]}
    element = {
        "from": [round(bx - w / 2, 4), round(by, 4), round(bz - d / 2, 4)],
        "to": [round(bx + w / 2, 4), round(by + h, 4), round(bz + d / 2, 4)],
        "faces": faces,
    }
    if tilt_z or tilt_x:
        element["rotation"] = {"origin": [bx, by, bz], "x": tilt_x, "y": 0, "z": tilt_z}
    return element


def tip(base, length, tilt_z, tilt_x):
    """Where a box of `length` tilted by (tilt_x, tilt_z) ends: used to chain one segment onto the next."""
    x, y, z = 0.0, length, 0.0
    tx, tz = math.radians(tilt_x), math.radians(tilt_z)
    y, z = y * math.cos(tx) - z * math.sin(tx), y * math.sin(tx) + z * math.cos(tx)
    x, y = x * math.cos(tz) - y * math.sin(tz), x * math.sin(tz) + y * math.cos(tz)
    return (base[0] + x, base[1] + y, base[2] + z)


def antler(side):
    """One antler; side +1 is the model's -x (positive Z rotation tips the top toward -x), -1 mirrors it."""
    root = (8 - side * 3.4, BASE_Y, 8.6)
    parts = []
    beam = box(root, (1.6, 8.0, 1.6), tilt_z=side * 12)
    parts.append(beam)
    mid = tip(root, 8.0, side * 12, 0)
    upper = box(mid, (1.4, 5.5, 1.4), tilt_z=side * -8)
    parts.append(upper)
    brow = tip(root, 2.8, side * 12, 0)
    parts.append(box(brow, (1.2, 3.6, 1.2), tilt_z=side * 62, tilt_x=-20))
    parts.append(box(mid, (1.2, 4.6, 1.2), tilt_z=side * 48, tilt_x=10))
    high = tip(mid, 3.2, side * -8, 0)
    parts.append(box(high, (1.0, 3.6, 1.0), tilt_z=side * 38, tilt_x=24))
    return parts


def worn_model():
    identity = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}
    return {
        "textures": {"antler": "claudesmp:item/almanac/antler", "particle": "claudesmp:item/almanac/antler"},
        "elements": antler(1) + antler(-1),
        "display": {"head": identity},
    }


def antler_texture():
    """16x16: the left half is bark (faces of every segment), the right half the pale tine tips."""
    rng = random.Random(26)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x < 8:
                streak = BARK[(x // 2 + (y * 3) // 5 + rng.randrange(2)) % len(BARK)]
                px[x, y] = streak + (255,)
            else:
                px[x, y] = (TINE if (x + y) % 3 else TINE_SHADE) + (255,)
    return img


def antler_icon():
    """16x16 flat sprite: a pair of antlers rising from a leather band, sat low in the frame."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for side in (-1, 1):
        cx = 8 + side * 3
        beam = [(cx, 12), (cx + side * 1, 8), (cx + side * 2, 4), (cx + side * 1, 1)]
        draw.line(beam, fill=BARK[1] + (255,), width=2)
        draw.line([(cx, 12), (cx + side * 1, 8)], fill=BARK[2] + (255,), width=2)
        draw.line([(cx + side * 1, 9), (cx + side * 4, 7)], fill=TINE + (255,), width=1)
        draw.line([(cx + side * 2, 5), (cx + side * 4, 3)], fill=TINE + (255,), width=1)
        draw.point((cx + side * 1, 1), fill=TINE + (255,))
    draw.rectangle([4, 12, 11, 13], fill=(150, 98, 52, 255))
    draw.line([(4, 14), (11, 14)], fill=(98, 62, 32, 255))
    return img


def golden_egg():
    """16x16 gold egg with a highlight, like an egg item but heavier."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    cx, cy = 7.5, 8.5
    for y in range(16):
        for x in range(16):
            dx = (x - cx) / 4.6
            # Narrower toward the top, as an egg is.
            width = 1.0 - 0.28 * max(0.0, (cy - y) / 6)
            dy = (y - cy) / 6.2
            r = math.hypot(dx / width, dy)
            if r < 1.0:
                shade = (dx * 0.5 + dy * 0.6)  # lit from the upper left
                base = (255, 214, 64) if shade < -0.1 else (232, 168, 28) if shade < 0.35 else (178, 116, 14)
                if r > 0.86:
                    base = tuple(max(0, c - 34) for c in base)
                px[x, y] = base + (255,)
    px[5, 5] = (255, 250, 214, 255)
    px[6, 4] = (255, 250, 214, 255)
    px[5, 6] = (255, 238, 160, 255)
    return img


def monument_model():
    """A pen-shaped stand, 16 wide and 24 tall: plank base, four log posts, a rail frame with a cross, a
    hay bale with a wool sheep on it and a gold cap on a pole. Vanilla block textures only."""
    def cuboid(a, b, texture, top=None):
        faces = {side: {"texture": texture} for side in ("north", "south", "east", "west")}
        faces["up"] = {"texture": top or texture}
        faces["down"] = {"texture": top or texture}
        return {"from": list(a), "to": list(b), "faces": faces}

    elements = [cuboid((0, 0, 0), (16, 2, 16), "#planks")]
    for x in (0, 14):
        for z in (0, 14):
            elements.append(cuboid((x, 2, z), (x + 2, 14, z + 2), "#log", "#logtop"))
    elements += [
        cuboid((0, 14, 0), (16, 16, 2), "#planks"), cuboid((0, 14, 14), (16, 16, 16), "#planks"),
        cuboid((0, 14, 2), (2, 16, 14), "#planks"), cuboid((14, 14, 2), (16, 16, 14), "#planks"),
        cuboid((2, 14, 7), (14, 16, 9), "#planks"), cuboid((7, 14, 2), (9, 16, 7), "#planks"),
        cuboid((7, 14, 9), (9, 16, 14), "#planks"),
        cuboid((7, 16, 7), (9, 22, 9), "#log", "#logtop"),
        cuboid((6, 22, 6), (10, 24, 10), "#gold"),
        cuboid((3, 2, 3), (13, 8, 13), "#hay", "#haytop"),
        cuboid((5.5, 8, 6.5), (10.5, 11, 9.5), "#wool"),
        cuboid((10.5, 8.8, 7.2), (12.5, 10.8, 8.8), "#blackwool"),
    ]

    def scaled(scale, rotation=(30, 225, 0), translation=(0, -2, 0)):
        return {"rotation": list(rotation), "translation": list(translation), "scale": [scale] * 3}

    return {
        "textures": {
            "planks": "minecraft:block/oak_planks", "log": "minecraft:block/spruce_log",
            "logtop": "minecraft:block/spruce_log_top", "hay": "minecraft:block/hay_block_side",
            "haytop": "minecraft:block/hay_block_top", "wool": "minecraft:block/white_wool",
            "blackwool": "minecraft:block/black_wool", "gold": "minecraft:block/gold_block",
            "particle": "minecraft:block/oak_planks",
        },
        "elements": elements,
        # Placed, the ItemDisplay uses context NONE (no entry, full size); the rest shrink it to a slot.
        "display": {
            "gui": scaled(0.42), "ground": scaled(0.3, (0, 0, 0), (0, 3, 0)), "fixed": scaled(0.4, (0, 180, 0), (0, -2, 0)),
            "thirdperson_righthand": scaled(0.3, (0, 90, 0), (0, 3, 0)),
            "firstperson_righthand": scaled(0.3, (0, 90, 0), (0, 3, 0)),
        },
    }


def main():
    write_json(MODELS / "antler_helmet_worn.json", worn_model())
    write_json(MODELS / "antler_helmet_icon.json", {"parent": "minecraft:item/generated",
                                                    "textures": {"layer0": "claudesmp:item/almanac/antler_helmet_icon"}})
    write_json(ITEMS / "antler_helmet.json", {"model": {
        "type": "minecraft:select", "property": "minecraft:display_context",
        "cases": [{"when": "head", "model": {"type": "minecraft:model", "model": "claudesmp:item/almanac/antler_helmet_worn"}}],
        "fallback": {"type": "minecraft:model", "model": "claudesmp:item/almanac/antler_helmet_icon"},
    }})
    TEXTURES.mkdir(parents=True, exist_ok=True)
    antler_texture().save(TEXTURES / "antler.png")
    antler_icon().save(TEXTURES / "antler_helmet_icon.png")

    write_json(MODELS / "golden_egg.json", {"parent": "minecraft:item/generated",
                                           "textures": {"layer0": "claudesmp:item/almanac/golden_egg"}})
    write_json(ITEMS / "golden_egg.json", {"model": {"type": "minecraft:model", "model": "claudesmp:item/almanac/golden_egg"}})
    golden_egg().save(TEXTURES / "golden_egg.png")

    write_json(MODELS / "breeding_monument.json", monument_model())
    write_json(ITEMS / "breeding_monument.json", {"model": {"type": "minecraft:model", "model": "claudesmp:item/almanac/breeding_monument"}})


if __name__ == "__main__":
    main()

"""Generates the Ashen Tyrant's body: an armoured fortress warlord built from item displays, as item
models of claudesmp-items plus the rig file the minibosses plugin poses them with.

Same pipeline as guardian_models.py (the Overgrown Sentinel) and it shares that module's cuboid
helpers: one item definition (assets/claudesmp/items/guardian/) and one cuboid model
(models/item/guardian/) per part, all sharing the 128x128 atlas textures/item/guardian/tyrant.png.
Every definition tints from the item's custom_model_data colours: index 0 the armour, 1 the ash
cloth, 2 the ember (furnace, eyes, blade edges, flames, veins). So one set of models serves all three
tiers; a tier differs by palette plus its own extra parts (heroic back spines and shoulder flames,
mythic halo of flame and vein seams).

The rig (minibosses/src/main/resources/rigs/ashen_tyrant.json) is the single source of truth for the
part tree, pivots, tier palettes and animation poses; its "_doc" lists every convention. Geometry is
authored in rig pixels (16 per block) with the feet at the origin, +Y up, -Z the front and +X the
character's right (the greatsword side).

Run from anywhere: python server/resourcepacks/tyrant_models.py
"""

import math
from pathlib import Path

import numpy as np
from PIL import Image

import guardian_models as gm
from guardian_models import B, mirror, seg, shard
from pack_io import write_json

ROOT = gm.ROOT
PACK = gm.PACK
RIG_PATH = ROOT / "minibosses" / "src" / "main" / "resources" / "rigs" / "ashen_tyrant.json"
TEX_ID = "claudesmp:item/guardian/tyrant"
TEX_PATH = PACK / "textures" / "item" / "guardian" / "tyrant.png"
MODEL_DIR = gm.MODEL_DIR
ITEMS_DIR = gm.ITEMS_DIR
ATLAS = gm.ATLAS
MODEL_SCALE = gm.MODEL_SCALE
ALL = gm.ALL
UP = gm.UP

# Texture regions in atlas pixels: (x0, y0, x1, y1).
REGIONS = {
    "plate": (0, 0, 64, 64),
    "scorched": (64, 0, 128, 64),
    "cloth": (0, 64, 64, 112),
    "bone": (64, 64, 128, 112),
    "ember": (0, 112, 16, 128),
    "eye": (16, 112, 24, 120),
    "flame": (24, 112, 40, 128),
    "vein": (40, 112, 56, 128),
}
# Which tint each material takes: 0 armour, 1 ash cloth, 2 ember, None untinted.
TINT = {"plate": 0, "scorched": 0, "cloth": 1, "ember": 2, "eye": 2, "flame": 2, "vein": 2}
TILED = {"plate", "scorched", "cloth", "bone"}
EMISSION = {"ember": 15, "eye": 15, "vein": 15, "flame": 12}

# Palettes: colours for custom_model_data indices 0 (armour), 1 (ash cloth), 2 (ember).
PALETTES = {
    "normal": [0x6A6468, 0x8C8279, 0xFF8A1E],
    "heroic": [0x3F3A44, 0x5C4B49, 0xFF3D12],
    "mythic": [0x24222C, 0x3B3F52, 0x6FE6FF],
}


# --- Part geometry (absolute rig pixels) ------------------------------------------------------------

def pelvis():
    return [
        B((-10, 26, -6), (10, 36, 6), "plate"),
        B((-11, 33, -7), (11, 36.5, 7), "scorched"),
        B((-9.5, 17, -7.5), (-0.8, 31, -5.5), "plate", ((-5, 31, -6.5), (0, 0, 4))),
        B((0.8, 17, -7.5), (9.5, 31, -5.5), "plate", ((5, 31, -6.5), (0, 0, -4))),
        B((-6, 14, 5.5), (6, 32, 7.5), "cloth"),
        B((-2.2, 29.5, -7.9), (2.2, 34.5, -7.0), "ember"),
        B((-3, 28.5, -8.2), (3, 29.7, -7.4), "scorched"),
        B((-3, 34.3, -8.2), (3, 35.5, -7.4), "scorched"),
    ]


def leg_r():
    return [
        B((2, 13, -5.5), (11, 27, 5.5), "plate"),
        B((2.5, 21, -6.5), (10.5, 25, 6.5), "scorched"),
        B((2, 11.5, -7.5), (11, 18, -4), "scorched"),
        seg((6.5, 15, -7.5), (6.5, 13, -11.5), 2.6, "plate"),
        B((2.5, 2.5, -5.5), (10.5, 12.5, 5.5), "scorched"),
        B((3, 4, -6), (10, 11, -5.2), "ember"),
        B((1.5, 0, -9), (11.5, 5, 6), "plate"),
        B((2.5, 0, -11.5), (10.5, 3, -8.5), "scorched"),
        seg((6.5, 3, -11), (6.5, 6, -14.5), 2.2, "bone"),
    ]


def pauldron_r():
    return [
        B((14, 57, -8.5), (29, 65, 8.5), "plate"),
        B((15.5, 62, -7.5), (27.5, 69, 7.5), "plate"),
        B((14.5, 57, -9.5), (28.5, 59, 9.5), "scorched"),
        B((16.5, 63.5, -8.2), (26.5, 64.7, -7.2), "ember"),
        seg((22, 68, -3), (24, 79, -5), 3.2, "scorched"),
        seg((22, 68, 3), (24, 76, 6), 2.8, "scorched"),
        seg((27, 63, 0), (34, 70, 0), 3, "scorched"),
    ]


def head():
    horn = [seg((5.5, 69, -1), (11, 73, -3), 2.8, "bone"), seg((11, 73, -3), (13.5, 84, -6.5), 1.9, "bone")]
    return [
        B((-6, 60, -7), (6, 72, 6.5), "plate"),
        B((-4.5, 59, -8.4), (4.5, 65, -6.6), "scorched"),
        B((-7, 67.5, -9), (7, 70.5, -6), "scorched"),
        B((-7.5, 61, -4), (-6, 70, 4), "scorched"),
        B((6, 61, -4), (7.5, 70, 4), "scorched"),
        B((-1.4, 71, -7), (1.4, 74.5, 6), "scorched"),
        B((-5, 65.2, -8.1), (-1.2, 67.6, -7.3), "eye"),
        B((1.2, 65.2, -8.1), (5, 67.6, -7.3), "eye"),
        B((-0.8, 60, -8.9), (0.8, 65, -8.3), "ember"),
        B((-4, 56.5, -3), (4, 60, 4), "scorched"),
    ] + horn + mirror(horn)


def crest():
    return (shard((0, 72, -2), (0, 1, 0.9), 15, 3.6, "flame")
            + shard((0, 72, 1), (0, 0.8, 1), 14, 3.2, "flame")
            + shard((0, 72, 4), (0, 0.4, 1), 11, 3.0, "flame"))


def torso():
    return [
        B((-11, 36, -6.5), (11, 46, 6.5), "plate"),
        B((-14, 44, -7.5), (14, 60, 7.5), "plate"),
        B((-14.5, 44, -8.7), (14.5, 46, -6.8), "scorched"),
        B((-14.5, 57.5, -8.7), (14.5, 60, -6.8), "scorched"),
        B((-12, 38, 6.5), (12, 60, 9.5), "scorched"),
        B((-8, 60, -6.5), (8, 63.5, 6.5), "scorched"),
        B((-12, 36, -8), (12, 38, -6), "scorched"),
        seg((-11, 52, -8.2), (-6.5, 60, -8.2), 1.5, "ember"),
        seg((11, 52, -8.2), (6.5, 60, -8.2), 1.5, "ember"),
    ]


def furnace():
    bars = [B((x - 0.5, 45, -9.4), (x + 0.5, 57, -8.6), "plate") for x in (-3.5, 0, 3.5)]
    return [
        B((-6.5, 44.5, -8.4), (6.5, 57.5, -7.2), "scorched"),
        B((-5, 46, -8.9), (5, 56, -8.2), "ember"),
    ] + bars + [B((-7, 56.5, -9.3), (7, 58, -8.4), "plate"), B((-7, 44, -9.3), (7, 45.5, -8.4), "plate")]


def arm_r_upper():
    return [
        B((16, 44, -5.5), (24.5, 60, 5.5), "plate"),
        B((15.5, 40, -6.5), (25, 46, 6.5), "scorched"),
        B((16.6, 52, -6.3), (17.7, 58, 6.3), "ember"),
    ]


def arm_r_fore():
    return [
        B((16.5, 28.5, -5.5), (23.5, 44, 5.5), "plate"),
        B((16, 36, -6.5), (24, 40, 6.5), "scorched"),
        B((15.5, 28, -6.2), (24.5, 31, 6.2), "scorched"),
    ]


def hand_r():
    return [
        B((16.5, 22, -5), (23.5, 30, 5), "scorched"),
        B((17, 18.5, -4.5), (23, 22.5, 4.5), "plate"),
    ]


def blade():
    notches = [B((22.4, y, -0.9), (24.2, y + 3, 0.9), "scorched") for y in (-10, -2, 6, 14)]
    return [
        B((19, 24, -1.3), (21, 35, 1.3), "scorched"),
        B((18.4, 34, -2.2), (21.6, 37.5, 2.2), "plate"),
        B((14.5, 21.5, -2.8), (25.5, 25, 2.8), "plate"),
        seg((14.5, 23, 0), (12, 28, 0), 2.2, "scorched"),
        seg((25.5, 23, 0), (28, 28, 0), 2.2, "scorched"),
        B((17.2, -16, -1.4), (22.8, 21.5, 1.4), "plate"),
        B((17.0, -15, -0.5), (17.7, 20, 0.5), "ember"),
        B((22.3, -15, -0.5), (23.0, 20, 0.5), "ember"),
        B((19.6, -17, -1), (20.4, 21, 1), "scorched"),
        B((18.4, -20, -1), (21.6, -16, 1), "plate"),
        B((19.2, -22, -0.7), (20.8, -20, 0.7), "plate"),
    ] + notches


def hand_l():
    return [
        B((-23.5, 22, -5), (-16.5, 30, 5), "scorched"),
        B((-23, 18.5, -4.5), (-17, 22.5, 4.5), "plate"),
        B((-23, 14.5, -3), (-17, 20.5, 3), "ember"),
        B((-22.5, 15.5, -3.5), (-17.5, 21, 3.5), "flame", ((-20, 18, 0), (0, 45, 0))),
    ]


def cloak():
    out = [B((-13.5, 38, 9.5), (13.5, 60, 10.7), "cloth")]
    for i in range(6):
        x = -13.5 + i * 4.5
        out.append(B((x, 26 - (i % 3) * 4, 9.6), (x + 3.9, 40, 11), "cloth"))
    return out


def spines_back():
    out = []
    for x, y, tip in ((-8, 56, 16), (-4, 50, 20), (0, 57, 24), (4, 50, 20), (8, 56, 16)):
        out.append(seg((x, y, 9), (x * 1.2, y + 7, 9 + tip * 0.7), 3, "scorched"))
        out.append(B((x * 1.2 - 0.6, y + 6, 9 + tip * 0.7 - 0.6), (x * 1.2 + 0.6, y + 8.5, 9 + tip * 0.7 + 0.6), "ember"))
    return out


def shoulder_flames_r():
    return (shard((22, 70, 0), (0.15, 1, 0), 13, 4, "flame")
            + shard((19, 68, 3), (-0.2, 1, 0.4), 10, 3.2, "flame")
            + shard((26, 68, -3), (0.3, 1, -0.2), 10, 3.2, "flame"))


def halo():
    out = []
    for i in range(9):
        a = i / 9 * 2 * math.pi
        x, z = math.cos(a) * 12, math.sin(a) * 12
        out.extend(shard((x, 82, z), (x * 0.03, 1, z * 0.03), 12 + 4 * ((i % 3) == 0), 3, "flame"))
    return out


def veins_torso():
    return [
        B((-13.4, 46, -8.9), (-12.2, 59, -8.5), "vein"),
        B((12.2, 46, -8.9), (13.4, 59, -8.5), "vein"),
        B((-1.0, 38.5, -8.4), (1.0, 44, -7.9), "vein"),
        B((-9, 38.5, -8.3), (-7.5, 43.5, -7.9), "vein"),
        B((7.5, 38.5, -8.3), (9, 43.5, -7.9), "vein"),
    ]


def veins_legs():
    return [B((x - 0.6, 14, -6.6), (x + 0.6, 26, -6.2), "vein") for x in (3.5, 6.5, 9.5)] \
        + [B((x - 0.6, 14, -6.6), (x + 0.6, 26, -6.2), "vein") for x in (-3.5, -6.5, -9.5)]


UPPER = mirror(arm_r_upper())
FORE = mirror(arm_r_fore())

PARTS = [
    ("pelvis", None, (0, 30, 0), pelvis(), ALL),
    ("leg_r", "pelvis", (6.5, 26, 0), leg_r(), ALL),
    ("leg_l", "pelvis", (-6.5, 26, 0), mirror(leg_r()), ALL),
    ("cloak", "pelvis", (0, 36, 9.5), cloak(), ALL),
    ("torso", "pelvis", (0, 36, 0), torso(), ALL),
    ("furnace", "torso", (0, 51, -7), furnace(), ALL),
    ("pauldron_r", "torso", (21.5, 60, 0), pauldron_r(), ALL),
    ("pauldron_l", "torso", (-21.5, 60, 0), mirror(pauldron_r()), ALL),
    ("head", "torso", (0, 60, 0), head(), ALL),
    ("crest", "head", (0, 72, 0), crest(), ALL),
    ("arm_r_upper", "torso", (20.5, 58, 0), arm_r_upper(), ALL),
    ("arm_r_fore", "arm_r_upper", (20, 43, 0), arm_r_fore(), ALL),
    ("hand_r", "arm_r_fore", (20, 29, 0), hand_r(), ALL),
    ("blade", "hand_r", (20, 26, 0), blade(), ALL),
    ("arm_l_upper", "torso", (-20.5, 58, 0), UPPER, ALL),
    ("arm_l_fore", "arm_l_upper", (-20, 43, 0), FORE, ALL),
    ("hand_l", "arm_l_fore", (-20, 29, 0), hand_l(), ALL),
    ("spines_back", "torso", (0, 52, 9), spines_back(), UP),
    ("flames_r", "pauldron_r", (22, 68, 0), shoulder_flames_r(), UP),
    ("flames_l", "pauldron_l", (-22, 68, 0), mirror(shoulder_flames_r()), UP),
    ("halo", "head", (0, 80, 0), halo(), ["mythic"]),
    ("veins_torso", "torso", (0, 36, 0), veins_torso(), ["mythic"]),
    ("veins_legs", "pelvis", (0, 30, 0), veins_legs(), ["mythic"]),
]
ABS_PIVOT = {name: pivot for name, _, pivot, _, _ in PARTS}

# Poses. rot is degrees (x, y, z) applied x first then y then z; offset is pixels (stored as blocks).
# A part a pose does not name keeps the identity. Joint reminders: a positive x turns a hanging limb
# forward (-Z) and a torso top backward (+Z); a positive z swings a hanging limb to +X, the right.
POSES_PX = {
    "idle": {
        "torso": {"rot": (-4, 0, 0)},
        "head": {"rot": (4, 0, 0)},
        "arm_r_upper": {"rot": (10, 0, 5)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "blade": {"rot": (38, 0, 0)},
        "arm_l_upper": {"rot": (-4, 0, -8)},
        "arm_l_fore": {"rot": (10, 0, 0)},
        "cloak": {"rot": (4, 0, 0)},
        "crest": {"rot": (4, 0, 0)},
    },
    "walk_a": {
        "pelvis": {"offset": (0, 0.8, 0), "rot": (0, -4, 0)},
        "torso": {"rot": (-6, 5, 0)},
        "head": {"rot": (6, -4, 0)},
        "leg_r": {"rot": (24, 0, 0)},
        "leg_l": {"rot": (-24, 0, 0)},
        "arm_r_upper": {"rot": (-14, 0, 5)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "blade": {"rot": (30, 0, 0)},
        "arm_l_upper": {"rot": (20, 0, -8)},
        "arm_l_fore": {"rot": (14, 0, 0)},
        "cloak": {"rot": (10, 0, 0)},
        "crest": {"rot": (10, 0, 0)},
    },
    "walk_b": {
        "pelvis": {"offset": (0, 0.8, 0), "rot": (0, 4, 0)},
        "torso": {"rot": (-6, -5, 0)},
        "head": {"rot": (6, 4, 0)},
        "leg_r": {"rot": (-24, 0, 0)},
        "leg_l": {"rot": (24, 0, 0)},
        "arm_r_upper": {"rot": (22, 0, 5)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "blade": {"rot": (46, 0, 0)},
        "arm_l_upper": {"rot": (-14, 0, -8)},
        "arm_l_fore": {"rot": (14, 0, 0)},
        "cloak": {"rot": (10, 0, 0)},
        "crest": {"rot": (10, 0, 0)},
    },
    "cleave_windup": {
        "pelvis": {"rot": (0, 8, 0)},
        "torso": {"rot": (12, 14, 0)},
        "head": {"rot": (-8, -8, 0)},
        "leg_r": {"rot": (-10, 0, 0)},
        "leg_l": {"rot": (14, 0, 0)},
        "arm_r_upper": {"rot": (150, 0, 8)},
        "arm_r_fore": {"rot": (20, 0, 0)},
        "blade": {"rot": (30, 0, 0)},
        "arm_l_upper": {"rot": (-30, 0, -26)},
        "arm_l_fore": {"rot": (20, 0, 0)},
        "cloak": {"rot": (-8, 0, 0)},
        "crest": {"rot": (-6, 0, 0)},
    },
    "cleave_hit": {
        "pelvis": {"offset": (0, -1.5, -1), "rot": (0, -10, 0)},
        "torso": {"rot": (-24, -16, 0)},
        "head": {"rot": (12, 6, 0)},
        "leg_r": {"rot": (24, 0, 0)},
        "leg_l": {"rot": (-10, 0, 0)},
        "arm_r_upper": {"rot": (46, 0, 4)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "blade": {"rot": (6, 0, 0)},
        "arm_l_upper": {"rot": (10, 0, -34)},
        "arm_l_fore": {"rot": (20, 0, 0)},
        "cloak": {"rot": (22, 0, 0)},
        "crest": {"rot": (20, 0, 0)},
    },
    "barrage_windup": {
        "torso": {"rot": (-6, -10, 0)},
        "head": {"rot": (6, 10, 0)},
        "arm_r_upper": {"rot": (-8, 0, 12)},
        "blade": {"rot": (60, 0, 0)},
        "arm_l_upper": {"rot": (82, 0, -6)},
        "arm_l_fore": {"rot": (4, 0, 0)},
        "hand_l": {"rot": (6, 0, 0)},
        "cloak": {"rot": (6, 0, 0)},
    },
    "barrage_hit": {
        "torso": {"rot": (6, -8, 0)},
        "head": {"rot": (-3, 8, 0)},
        "arm_r_upper": {"rot": (-8, 0, 14)},
        "blade": {"rot": (60, 0, 0)},
        "arm_l_upper": {"rot": (96, 0, -4)},
        "arm_l_fore": {"rot": (-6, 0, 0)},
        "hand_l": {"rot": (-14, 0, 0), "scale": 1.15},
        "cloak": {"rot": (12, 0, 0)},
        "crest": {"rot": (12, 0, 0)},
    },
    "stomp_windup": {
        "pelvis": {"offset": (0, 0.5, 0)},
        "torso": {"rot": (6, 0, 0)},
        "head": {"rot": (-4, 0, 0)},
        "leg_r": {"rot": (62, 0, 0)},
        "leg_l": {"rot": (-6, 0, 0)},
        "arm_r_upper": {"rot": (-30, 0, 24)},
        "arm_r_fore": {"rot": (20, 0, 0)},
        "blade": {"rot": (74, 0, 0)},
        "arm_l_upper": {"rot": (-30, 0, -24)},
        "arm_l_fore": {"rot": (20, 0, 0)},
        "cloak": {"rot": (-8, 0, 0)},
    },
    "stomp_hit": {
        "pelvis": {"offset": (0, -2.5, 0)},
        "torso": {"rot": (-14, 0, 0)},
        "head": {"rot": (10, 0, 0)},
        "leg_r": {"rot": (8, 0, 0)},
        "leg_l": {"rot": (-8, 0, 0)},
        "arm_r_upper": {"rot": (10, 0, 30)},
        "arm_r_fore": {"rot": (20, 0, 0)},
        "blade": {"rot": (50, 0, 0)},
        "arm_l_upper": {"rot": (10, 0, -30)},
        "arm_l_fore": {"rot": (20, 0, 0)},
        "cloak": {"rot": (18, 0, 0)},
        "crest": {"rot": (16, 0, 0)},
    },
    "summon": {
        "torso": {"rot": (10, 0, 0)},
        "head": {"rot": (-16, 0, 0)},
        "arm_r_upper": {"rot": (-18, 0, 120)},
        "arm_r_fore": {"rot": (6, 0, 0)},
        "blade": {"rot": (60, 0, 20)},
        "arm_l_upper": {"rot": (-18, 0, -120)},
        "arm_l_fore": {"rot": (6, 0, 0)},
        "hand_l": {"scale": 1.1},
        "furnace": {"scale": 1.1},
        "cloak": {"rot": (-6, 0, 0)},
        "crest": {"rot": (-8, 0, 0), "scale": 1.15},
    },
    "overload": {
        "pelvis": {"offset": (0, -1, 0)},
        "torso": {"rot": (14, 0, 0)},
        "head": {"rot": (-20, 0, 0)},
        "leg_r": {"rot": (-8, 0, 6)},
        "leg_l": {"rot": (-8, 0, -6)},
        "arm_r_upper": {"rot": (-10, 0, 62)},
        "arm_r_fore": {"rot": (6, 0, 0)},
        "blade": {"rot": (58, 0, 24)},
        "arm_l_upper": {"rot": (-10, 0, -62)},
        "arm_l_fore": {"rot": (6, 0, 0)},
        "furnace": {"scale": 1.28},
        "cloak": {"rot": (-14, 0, 0)},
        "crest": {"rot": (-14, 0, 0), "scale": 1.25},
    },
    "stagger": {
        "pelvis": {"rot": (0, -6, 0)},
        "torso": {"rot": (14, -12, 0)},
        "head": {"rot": (-14, 10, 0)},
        "leg_r": {"rot": (-14, 0, 0)},
        "leg_l": {"rot": (16, 0, 0)},
        "arm_r_upper": {"rot": (-26, 0, 22)},
        "arm_r_fore": {"rot": (16, 0, 0)},
        "blade": {"rot": (46, 0, 14)},
        "arm_l_upper": {"rot": (-20, 0, -30)},
        "arm_l_fore": {"rot": (30, 0, 0)},
        "cloak": {"rot": (-10, 0, 0)},
        "crest": {"rot": (-12, 0, 0)},
    },
}

# Named points on parts (parent-local pixels) for the plugin's damage, particles and sounds.
ANCHORS_PX = {
    "furnace": ("furnace", (0, 0, -3)),
    "eyes": ("head", (0, 6, -9)),
    "blade_tip": ("blade", (0, -48, 0)),
    "blade_mid": ("blade", (0, -24, 0)),
    "palm": ("hand_l", (0, -10, 0)),
    "stomp_foot": ("leg_r", (0, -26, -3)),
}

# Entity: the Wither Skeleton is 0.7 x 2.4 blocks; the SCALE attribute multiplies both.
HITBOX = {"entity": "wither_skeleton", "scaleAttribute": 1.8}


# --- Models -----------------------------------------------------------------------------------------

def face_uv(mat, w, h, seed):
    """A uv rect inside the material's region, 1 texel per rig pixel so density matches 16 px/block."""
    x0, y0, x1, y1 = REGIONS[mat] if mat in REGIONS else gm.REGIONS[mat]
    rw, rh = x1 - x0, y1 - y0
    r = ATLAS / 16
    if mat in TILED:
        pw, ph = min(rw, max(2.0, round(w))), min(rh, max(2.0, round(h)))
        u0 = x0 + (seed * 7) % max(1, int(rw - pw) + 1)
        v0 = y0 + (seed * 13) % max(1, int(rh - ph) + 1)
        return [u0 / r, v0 / r, (u0 + pw) / r, (v0 + ph) / r]
    return [x0 / r, y0 / r, x1 / r, y1 / r]


def part_model(name, elements, pivot):
    def at(v):
        return [round((v[k] - pivot[k]) / MODEL_SCALE + 8, 3) for k in range(3)]

    out = []
    for i, e in enumerate(elements):
        f, t = at(e["from"]), at(e["to"])
        for v in f + t:
            if v < -16 or v > 32:
                raise SystemExit(f"{name}: element {i} {f}..{t} leaves the -16..32 model range")
        size = [e["to"][k] - e["from"][k] for k in range(3)]
        faces = {}
        for face, (a, b) in gm.FACE_DIMS.items():
            entry = {"uv": face_uv(e["mat"], size[a], size[b], i * 6 + len(faces)), "texture": "#t"}
            if TINT.get(e["mat"]) is not None:
                entry["tintindex"] = TINT[e["mat"]]
            faces[face] = entry
        el = {"from": f, "to": t, "faces": faces}
        if e["rot"]:
            o, (rx, ry, rz) = e["rot"]
            el["rotation"] = {"origin": at(o), "x": rx, "y": ry, "z": rz}
        if e["mat"] in EMISSION:
            el["light_emission"] = EMISSION[e["mat"]]
        out.append(el)
    return {"textures": {"t": TEX_ID, "particle": TEX_ID}, "elements": out}


def item_definition(name):
    tints = [{"type": "minecraft:custom_model_data", "index": i, "default": c}
             for i, c in enumerate(PALETTES["normal"])]
    return {"model": {"type": "minecraft:model", "model": f"claudesmp:item/guardian/tyrant_{name}", "tints": tints}}


# --- Texture ----------------------------------------------------------------------------------------

def grey(g):
    return np.repeat(g[:, :, None], 3, 2)


def armour_plate(rng):
    """Forged plate: broad riveted panels with bright bevel edges and hammer pitting."""
    w = h = 64
    ys, xs = np.mgrid[0:h, 0:w]
    g = 205 + 0 * xs.astype(float)
    cell = 16
    for cx in range(0, w, cell):
        for cy in range(0, h, cell):
            g[cy:cy + cell, cx:cx + cell] += rng.uniform(-14, 14)
    edge = ((xs % cell) < 1) | ((ys % cell) < 1)
    bevel = ((xs % cell) == 1) | ((ys % cell) == 1)
    g = np.where(edge, g - 70, np.where(bevel, g + 18, g))
    rivet = (((xs % cell) % 12 == 3) & ((ys % cell) % 12 == 3))
    g = np.where(rivet, g + 40, g)
    g += gm.smooth_noise(w, h, 4, rng) * 22 - 11 + rng.normal(0, 4, (h, w))
    g[rng.random((h, w)) < 0.04] -= 38
    return np.round(g / 10) * 10


def texture():
    rng = np.random.default_rng(23)
    img = np.zeros((ATLAS, ATLAS, 4), np.uint8)

    def put(region, rgb):
        x0, y0, x1, y1 = REGIONS[region]
        rgb = np.broadcast_to(np.asarray(rgb, float), (y1 - y0, x1 - x0, 3))
        img[y0:y1, x0:x1, :3] = np.clip(rgb, 0, 255)
        img[y0:y1, x0:x1, 3] = 255

    put("plate", grey(armour_plate(rng)))
    put("scorched", grey(gm.plates(64, 64, 30, rng, 175, 26, 1.1, 11)))

    # Cloth: coarse weave, frayed holes.
    ys, xs = np.mgrid[0:48, 0:64]
    weave = 205 - 34 * (((xs // 2) + (ys // 2)) % 2) + gm.smooth_noise(64, 48, 6, rng) * 36 - 18
    weave += rng.normal(0, 5, (48, 64))
    weave[rng.random((48, 64)) < 0.06] = 96
    put("cloth", grey(np.round(weave / 8) * 8))

    # Bone: ivory with long vertical ridges. Untinted, so this is real colour.
    ys, xs = np.mgrid[0:48, 0:64]
    ridge = np.sin(xs * 1.3 + 2.0 * gm.smooth_noise(64, 48, 8, rng)) * 0.5 + 0.5
    light = 0.72 + 0.28 * ridge - 0.2 * gm.smooth_noise(64, 48, 5, rng) + rng.normal(0, 0.03, (48, 64))
    light = np.round(light * 8) / 8
    put("bone", np.stack([232 * light, 220 * light, 192 * light], 2))

    ys, xs = np.mgrid[0:16, 0:16]
    r = np.hypot(xs - 7.5, ys - 7.5) / 8
    core = 255 - 70 * np.clip(r, 0, 1) ** 1.5 + rng.normal(0, 4, (16, 16))
    core = np.where(((xs * 3 + ys) % 7 == 0) & (r > 0.4), core - 50, core)
    put("ember", grey(np.round(core / 8) * 8))
    eye = np.full((8, 8), 220.0)
    eye[1:7, 0:8] = 245
    eye[2:6, 1:7] = 255
    put("eye", grey(eye))

    # Flame: bright core, darker tongues licking up (v down is the tip side of a rotated shard).
    flame = 255 - 90 * (np.abs(xs - 7.5) / 8) ** 1.4 - 12 * ys / 16 + rng.normal(0, 5, (16, 16))
    flame[(xs + ys * 2) % 9 == 0] -= 40
    put("flame", grey(np.round(flame / 8) * 8))
    vein = 255 - 50 * (np.abs(ys - 7.5) / 8) ** 2 + rng.normal(0, 3, (16, 16))
    put("vein", grey(vein))
    return Image.fromarray(img, "RGBA")


# --- Rig file ---------------------------------------------------------------------------------------

def _generic(i):
    return gm.DOC[i].replace("sentinel_", "tyrant_").replace("Sentinel", "Tyrant")


DOC = [
    "Ashen Tyrant rig. Single source of truth for the pack generator, the Python preview twin and the Java runtime.",
    _generic(1),
    "RIG FRAME: origin on the ground under the body's centre (feet at y = 0). +Y up. -Z is the front (the way the Tyrant faces). +X is the character's own right (the greatsword side). -X is its left (the empty gauntlet that throws fire).",
    _generic(3),
    _generic(4),
    _generic(5),
    _generic(6),
    _generic(7),
    _generic(8),
    _generic(9),
    _generic(10),
    "PALETTES: palettes.<tier> = [armour, ash cloth, ember] as 0xRRGGBB ints, for custom_model_data colour indices 0, 1, 2. Set them with CustomModelDataComponent.setColors(List.of(Color.fromRGB(...) x3)) on every part's item. Ember tints the furnace, eyes, blade edges, flames and vein seams; bone horns are untinted.",
    "TIERS: a part is spawned only when its tiers contains the fight's tier (normal, heroic, mythic). Heroic adds spines_back, flames_r, flames_l; mythic keeps those and adds halo, veins_torso, veins_legs. flames_* are children of the pauldrons, halo of the head, veins_* of the part they trace, so they move with it.",
    "POSES: idle, walk_a and walk_b (alternate them for the stride), cleave_windup (greatsword raised behind the head, torso twisted), cleave_hit (blade slammed down in front, body dropped), barrage_windup (empty gauntlet thrust forward), barrage_hit (recoil as a fireball leaves the palm), stomp_windup (right knee raised, arms out), stomp_hit (foot slammed down, crouched), summon (both arms thrown up, head back, furnace and crest flare), overload (arms flung wide, torso arched, furnace swollen: the Furnace Overload), stagger (reeling back, phase transitions). Blend between poses by interpolating rot/offset/scale per part, or rely on display interpolation.",
    "ANCHORS: anchors.<name> = { part, local: [x, y, z] blocks } a point in that part's local frame (origin at its pivot, before scale). World position in the rig frame = world(part) * local (no part scale). furnace is the chest core, eyes the visor slits, blade_tip and blade_mid points along the greatsword, palm the left gauntlet's fireball origin, stomp_foot the sole of the right boot. Convert rig -> world with feet + Ry(-yaw) * Ry(pi) * rigPoint (rig -Z becomes the entity's forward).",
    "HITBOX: hitbox.entity is the invisible base mob and hitbox.scaleAttribute the generic.scale to give it; the Wither Skeleton's 0.7 x 2.4 box then covers the body's torso and legs (about 1.3 wide, 4.3 tall). The body stands about 4.5 blocks tall to the top of the helm (horns reach about 5.2, the crest about 5.5), about 3.2 wide pauldron to pauldron.",
]


def blocks(v):
    return [round(x / 16, 5) for x in v]


def rig_json():
    parts = []
    for name, parent, pivot, _, tiers in PARTS:
        rel = pivot if parent is None else [pivot[k] - ABS_PIVOT[parent][k] for k in range(3)]
        parts.append({"name": name, "model": f"claudesmp:guardian/tyrant_{name}", "parent": parent,
                      "pivot": blocks(rel), "scale": 1.0, "tiers": tiers})
    poses = {}
    for pose, entries in POSES_PX.items():
        poses[pose] = {}
        for part, spec in entries.items():
            out = {}
            if "rot" in spec:
                out["rot"] = [float(a) for a in spec["rot"]]
            if "offset" in spec:
                out["offset"] = blocks(spec["offset"])
            if "scale" in spec:
                out["scale"] = spec["scale"]
            poses[pose][part] = out
    return {
        "_doc": DOC,
        "id": "ashen_tyrant",
        "modelScale": MODEL_SCALE,
        "tiers": ALL,
        "hitbox": HITBOX,
        "palettes": PALETTES,
        "parts": parts,
        "poses": poses,
        "anchors": {k: {"part": p, "local": blocks(v)} for k, (p, v) in ANCHORS_PX.items()},
    }


def outputs():
    """Every file the generator owns: (path, dict for JSON or a PIL image for the atlas)."""
    out = [(TEX_PATH, texture())]
    for name, _, pivot, elements, _ in PARTS:
        out.append((MODEL_DIR / f"tyrant_{name}.json", part_model(name, elements, pivot)))
        out.append((ITEMS_DIR / f"tyrant_{name}.json", item_definition(name)))
    out.append((RIG_PATH, rig_json()))
    return out


def main():
    for path, data in outputs():
        if isinstance(data, Image.Image):
            path.parent.mkdir(parents=True, exist_ok=True)
            data.save(path)
        else:
            write_json(path, data)
    print(f"wrote {len(PARTS)} tyrant parts, the atlas and {RIG_PATH.name}")


if __name__ == "__main__":
    main()

"""Generates the Void Sovereign's body: a gaunt, hovering End ruler in a tattered void robe, built from
item displays, as item models of claudesmp-items plus the rig file the minibosses plugin poses them
with.

Same pipeline as tyrant_models.py (the Ashen Tyrant) and it shares that module's texture helpers and
guardian_pack's model writers: one item definition (assets/claudesmp/items/guardian/) and one cuboid
model (models/item/guardian/) per part, all sharing the 128x128 atlas
textures/item/guardian/sovereign.png. Every definition tints from the item's custom_model_data
colours: index 0 the armour, 1 the void cloth, 2 the glow (core, eyes, runes, shards, orbs). So one set
of models serves all three tiers; a tier differs by palette plus its own extra parts (heroic shoulder
spikes and a ring of rift shards, mythic eclipse halo, trailing tendrils and robe veins).

The rig (minibosses/src/main/resources/rigs/void_sovereign.json) is the single source of truth for the
part tree, pivots, tier palettes and animation poses; its "_doc" lists every convention. Geometry is
authored in rig pixels (16 per block) with the feet at the origin, +Y up, -Z the front and +X the
character's right. The body hovers: the hem of the robe ends a few pixels above the ground.

Run from anywhere: python server/resourcepacks/sovereign_models.py
"""

import math

import numpy as np
from PIL import Image

import guardian_models as gm
import guardian_pack as gp
import tyrant_models as tm
from guardian_models import B, mirror, seg, shard
from pack_io import write_json

ROOT = gm.ROOT
PACK = gm.PACK
RIG_PATH = ROOT / "minibosses" / "src" / "main" / "resources" / "rigs" / "void_sovereign.json"
TEX_ID = "claudesmp:item/guardian/sovereign"
TEX_PATH = PACK / "textures" / "item" / "guardian" / "sovereign.png"
MODEL_DIR = gm.MODEL_DIR
ITEMS_DIR = gm.ITEMS_DIR
ATLAS = gm.ATLAS
MODEL_SCALE = gm.MODEL_SCALE
ALL = gm.ALL
UP = gm.UP

REGIONS = {
    "plate": (0, 0, 64, 64),
    "cloth": (64, 0, 128, 64),
    "bone": (0, 64, 64, 112),
    "rune": (64, 64, 80, 80),
    "glow": (80, 64, 96, 80),
    "eye": (96, 64, 104, 72),
    "shard": (0, 112, 16, 128),
    "vein": (16, 112, 32, 128),
}
# Which tint each material takes: 0 armour, 1 void cloth, 2 glow, None untinted.
TINT = {"plate": 0, "cloth": 1, "rune": 2, "glow": 2, "eye": 2, "shard": 2, "vein": 2}
TILED = {"plate", "cloth", "bone"}
EMISSION = {"glow": 15, "eye": 15, "rune": 12, "vein": 15, "shard": 9}

# Palettes: colours for custom_model_data indices 0 (armour), 1 (void cloth), 2 (glow).
PALETTES = {
    "normal": [0x7C6AA6, 0x4A3B72, 0xD38BFF],
    "heroic": [0x474A86, 0x262A5A, 0x6F9BFF],
    "mythic": [0x2A2433, 0x15101D, 0xFFE27A],
}


# --- Part geometry (absolute rig pixels) ------------------------------------------------------------

def robe():
    out = [
        B((-9, 24, -6), (9, 34, 6), "cloth"),
        B((-10.5, 16, -7), (10.5, 25, 7), "cloth"),
        B((-8.5, 9, -6), (8.5, 17, 6), "cloth"),
        B((-9.5, 30, -6.8), (9.5, 33.5, 6.8), "plate"),
        B((-1, 11, -7.4), (1, 30, -6.9), "rune"),
        B((-5, 18, -7.6), (-4, 28, -7.2), "rune"),
        B((4, 18, -7.6), (5, 28, -7.2), "rune"),
    ]
    for i in range(7):
        x = -10 + i * 3.2
        out.append(B((x, 4 + (i % 3) * 2.5, -6.5), (x + 2.8, 10, -5.9), "cloth"))
        out.append(B((x, 5 + ((i + 1) % 3) * 2.5, 5.9), (x + 2.8, 10, 6.5), "cloth"))
    return out


def torso():
    return [
        B((-9, 34, -5), (9, 52, 5), "plate"),
        B((-8, 40, -6.2), (8, 53, -4.6), "plate"),
        B((-8, 36, 5), (8, 56, 6.6), "cloth"),
        B((-6.5, 43.5, -6.6), (6.5, 44.5, -6.1), "rune"),
        B((-6.5, 47.5, -6.6), (6.5, 48.5, -6.1), "rune"),
        B((-8.5, 52, -6), (8.5, 58, -2), "plate"),
        B((-8.5, 55, -4), (-6, 64, 1), "plate", ((-7.25, 58, -1.5), (0, 0, 12))),
        B((6, 55, -4), (8.5, 64, 1), "plate", ((7.25, 58, -1.5), (0, 0, -12))),
        B((-15, 50, -5.5), (-8, 56.5, 5.5), "plate"),
        B((8, 50, -5.5), (15, 56.5, 5.5), "plate"),
    ]


def core():
    return [
        B((-3.2, 41.8, -8.6), (3.2, 48.2, -5.2), "glow", ((0, 45, -6.9), (0, 0, 45))),
        B((-2.2, 42.8, -8.2), (2.2, 47.2, -5.6), "eye"),
        B((-4.5, 44.5, -7.4), (4.5, 45.5, -6.4), "rune"),
    ]


def head():
    horn = [seg((4.5, 69, -1), (8, 76, 5), 2.6, "plate"), seg((8, 76, 5), (9.5, 84, 11), 1.6, "plate")]
    return [
        B((-5, 60, -5.5), (5, 72, 5), "plate"),
        B((-4, 61, -6.7), (4, 70, -5.4), "bone"),
        B((-3.6, 65, -7.1), (-1, 67.6, -6.6), "eye"),
        B((1, 65, -7.1), (3.6, 67.6, -6.6), "eye"),
        B((-0.6, 62, -7.2), (0.6, 64.5, -6.8), "rune"),
        B((-5.5, 70, -6), (5.5, 73, 5.5), "plate"),
        B((-1.2, 72, -6), (1.2, 80, 4), "plate", ((0, 72, 0), (-12, 0, 0))),
        B((-3, 57, -3), (3, 61, 4), "plate"),
    ] + horn + mirror(horn)


def crown_shards():
    out = []
    for i in range(5):
        a = i / 5 * 2 * math.pi
        x, z = math.cos(a) * 8, math.sin(a) * 8
        out.extend(shard((x, 79, z), (x * 0.02, 1, z * 0.02), 9 + 3 * (i % 2), 2.6, "shard"))
    return out


def arm_upper_r():
    return [
        B((12.5, 38, -3), (17.5, 53, 3), "cloth"),
        B((12, 44, -3.6), (18, 47.5, 3.6), "plate"),
        B((12.4, 50, -3.8), (17.6, 53.5, 3.8), "plate"),
    ]


def arm_fore_r():
    return [
        B((13, 23, -2.6), (17, 37.5, 2.6), "plate"),
        B((12.4, 33, -3.4), (17.6, 36.5, 3.4), "cloth"),
        B((12.6, 22, -3.2), (17.4, 25, 3.2), "plate"),
        B((13.2, 26, -2.9), (13.9, 33, 2.9), "rune"),
    ]


def hand_r():
    fingers = []
    for dz in (-1.8, -0.6, 0.6, 1.8):
        fingers.append(seg((15 + dz * 0.2, 17.5, dz), (15 + dz * 0.6, 8, dz * 1.4), 1.1, "bone"))
        fingers.append(B((14.6 + dz * 0.6, 6.4, dz * 1.4 - 0.4), (15.4 + dz * 0.6, 8.4, dz * 1.4 + 0.4), "glow"))
    return [B((13.2, 17, -2.4), (16.8, 23, 2.4), "bone")] + fingers


def cape():
    out = [B((-9, 26, 6), (9, 56, 7.4), "plate")]
    for i in range(6):
        x = -9 + i * 3.1
        out.append(B((x, 12 - (i % 3) * 3, 6.2), (x + 2.7, 28, 7.8), "cloth"))
    return out


def orb_r():
    return [
        B((19.5, 35.5, -9.5), (24.5, 40.5, -4.5), "glow", ((22, 38, -7), (0, 45, 45))),
        B((20.6, 36.6, -8.4), (23.4, 39.4, -5.6), "eye"),
        B((18.5, 37.6, -8.4), (25.5, 38.4, -5.6), "rune"),
    ]


def spikes_r():
    out = []
    for dx, dy, dz, tip in ((19, 62, -2, 10), (17, 63, 2, 8), (21, 60, 3, 7)):
        out.append(seg((dx - 4, 54.5, dz), (dx + 2, dy + tip, dz), 2.6, "plate"))
        out.append(B((dx + 1.2, dy + tip - 1, dz - 0.7), (dx + 2.8, dy + tip + 1.2, dz + 0.7), "glow"))
    return out


def rift_ring():
    out = []
    for i in range(10):
        a = i / 10 * 2 * math.pi
        x, z = math.cos(a) * 22, math.sin(a) * 22
        out.extend(shard((x, 40 + 3 * math.sin(a * 3), z), (0.1 * math.cos(a), 1, 0.1 * math.sin(a)), 7 + 2 * (i % 2), 2.6, "shard"))
    return out


def halo():
    out = []
    n = 14
    for i in range(n):
        a = i / n * 2 * math.pi
        x, y = math.cos(a) * 15, math.sin(a) * 15
        out.append(B((x - 1.6, 86 + y - 1.6, 7), (x + 1.6, 86 + y + 1.6, 8.8), "glow", ((x, 86 + y, 7.9), (0, 0, math.degrees(a)))))
    out.append(B((-17, 85.4, 7.3), (17, 86.6, 7.7), "rune"))
    out.append(B((-0.6, 69, 7.3), (0.6, 103, 7.7), "rune"))
    return out


def tendrils():
    out = []
    for x, y1, z1 in ((-6, 22, 18), (-3, 14, 22), (0, 8, 24), (3, 14, 22), (6, 22, 18)):
        out.extend(gm.chain([(x, 50, 8), (x * 1.4, 36, 14 + (z1 - 14) * 0.5), (x * 1.8, y1, z1)], [2.6, 2.0], "cloth"))
        out.append(B((x * 1.8 - 0.8, y1 - 1.6, z1 - 0.8), (x * 1.8 + 0.8, y1 + 0.6, z1 + 0.8), "glow"))
    return out


def veins_body():
    return [
        B((-8.6, 36, -6.4), (-7.6, 52, -6.0), "vein"),
        B((7.6, 36, -6.4), (8.6, 52, -6.0), "vein"),
        B((-9.8, 12, -7.5), (-8.8, 28, -7.1), "vein"),
        B((8.8, 12, -7.5), (9.8, 28, -7.1), "vein"),
        B((-0.5, 34, -5.5), (0.5, 41, -5.1), "vein"),
    ]


PARTS = [
    ("robe", None, (0, 30, 0), robe(), ALL),
    ("torso", "robe", (0, 34, 0), torso(), ALL),
    ("core", "torso", (0, 45, -6), core(), ALL),
    ("head", "torso", (0, 60, 0), head(), ALL),
    ("crown_shards", "head", (0, 79, 0), crown_shards(), ALL),
    ("arm_r_upper", "torso", (14.5, 52, 0), arm_upper_r(), ALL),
    ("arm_r_fore", "arm_r_upper", (15, 37, 0), arm_fore_r(), ALL),
    ("hand_r", "arm_r_fore", (15, 23, 0), hand_r(), ALL),
    ("arm_l_upper", "torso", (-14.5, 52, 0), mirror(arm_upper_r()), ALL),
    ("arm_l_fore", "arm_l_upper", (-15, 37, 0), mirror(arm_fore_r()), ALL),
    ("hand_l", "arm_l_fore", (-15, 23, 0), mirror(hand_r()), ALL),
    ("cape", "torso", (0, 54, 6.5), cape(), ALL),
    ("orb_r", "torso", (22, 38, -7), orb_r(), ALL),
    ("orb_l", "torso", (-22, 38, -7), mirror(orb_r()), ALL),
    ("spikes_r", "torso", (14, 55, 0), spikes_r(), UP),
    ("spikes_l", "torso", (-14, 55, 0), mirror(spikes_r()), UP),
    ("rift_ring", "robe", (0, 40, 0), rift_ring(), UP),
    ("halo", "head", (0, 86, 7.9), halo(), ["mythic"]),
    ("tendrils", "cape", (0, 50, 8), tendrils(), ["mythic"]),
    ("veins_body", "robe", (0, 30, 0), veins_body(), ["mythic"]),
]
ABS_PIVOT = {name: pivot for name, _, pivot, _, _ in PARTS}

# Poses. rot is degrees (x, y, z) applied x first then y then z; offset is pixels (stored as blocks).
# A part a pose does not name keeps the identity. Joint reminders: a positive x turns a hanging limb
# forward (-Z) and a torso top backward (+Z); a positive z swings a hanging limb to +X, the right side.
POSES_PX = {
    "idle": {
        "robe": {"offset": (0, 0.6, 0)},
        "torso": {"rot": (-3, 0, 0)},
        "head": {"rot": (4, 0, 0)},
        "arm_r_upper": {"rot": (6, 0, 8)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "arm_l_upper": {"rot": (6, 0, -8)},
        "arm_l_fore": {"rot": (14, 0, 0)},
        "cape": {"rot": (5, 0, 0)},
        "crown_shards": {"rot": (0, 12, 0)},
        "orb_r": {"offset": (0, 0.8, 0)},
        "orb_l": {"offset": (0, -0.8, 0)},
        "rift_ring": {"rot": (0, 10, 0)},
    },
    "walk_a": {
        "robe": {"rot": (6, 0, 0), "offset": (0, 1.2, 0)},
        "torso": {"rot": (-4, 6, 0)},
        "head": {"rot": (5, -6, 0)},
        "arm_r_upper": {"rot": (-12, 0, 8)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "arm_l_upper": {"rot": (16, 0, -8)},
        "arm_l_fore": {"rot": (14, 0, 0)},
        "cape": {"rot": (16, 0, 0)},
        "crown_shards": {"rot": (0, 30, 0)},
        "rift_ring": {"rot": (0, 24, 0)},
    },
    "walk_b": {
        "robe": {"rot": (6, 0, 0), "offset": (0, 0.2, 0)},
        "torso": {"rot": (-4, -6, 0)},
        "head": {"rot": (5, 6, 0)},
        "arm_r_upper": {"rot": (16, 0, 8)},
        "arm_r_fore": {"rot": (14, 0, 0)},
        "arm_l_upper": {"rot": (-12, 0, -8)},
        "arm_l_fore": {"rot": (14, 0, 0)},
        "cape": {"rot": (20, 0, 0)},
        "crown_shards": {"rot": (0, 50, 0)},
        "rift_ring": {"rot": (0, 40, 0)},
    },
    "mark_windup": {
        "torso": {"rot": (-4, -8, 0)},
        "head": {"rot": (4, 8, 0)},
        "arm_r_upper": {"rot": (86, 0, 6)},
        "arm_r_fore": {"rot": (-4, 0, 0)},
        "arm_l_upper": {"rot": (10, 0, -16)},
        "orb_r": {"offset": (0, 14, -12), "scale": 1.3},
        "cape": {"rot": (8, 0, 0)},
    },
    "mark_hit": {
        "torso": {"rot": (6, -8, 0)},
        "head": {"rot": (-3, 8, 0)},
        "arm_r_upper": {"rot": (96, 0, 4)},
        "arm_r_fore": {"rot": (-6, 0, 0)},
        "arm_l_upper": {"rot": (10, 0, -16)},
        "orb_r": {"offset": (0, 14, -22), "scale": 1.7},
        "cape": {"rot": (14, 0, 0)},
    },
    "collapse_windup": {
        "robe": {"offset": (0, 2, 0)},
        "torso": {"rot": (8, 0, 0)},
        "head": {"rot": (-10, 0, 0)},
        "arm_r_upper": {"rot": (150, 0, 14)},
        "arm_r_fore": {"rot": (20, 0, 0)},
        "arm_l_upper": {"rot": (150, 0, -14)},
        "arm_l_fore": {"rot": (20, 0, 0)},
        "cape": {"rot": (-10, 0, 0)},
        "crown_shards": {"scale": 1.2},
    },
    "collapse_hit": {
        "robe": {"offset": (0, -2, 0)},
        "torso": {"rot": (-22, 0, 0)},
        "head": {"rot": (12, 0, 0)},
        "arm_r_upper": {"rot": (30, 0, 4)},
        "arm_r_fore": {"rot": (10, 0, 0)},
        "arm_l_upper": {"rot": (30, 0, -4)},
        "arm_l_fore": {"rot": (10, 0, 0)},
        "cape": {"rot": (30, 0, 0)},
    },
    "well": {
        "robe": {"offset": (0, 3, 0)},
        "torso": {"rot": (-2, 0, 0)},
        "head": {"rot": (-12, 0, 0)},
        "arm_r_upper": {"rot": (-10, 0, 70)},
        "arm_r_fore": {"rot": (8, 0, 0)},
        "arm_l_upper": {"rot": (-10, 0, -70)},
        "arm_l_fore": {"rot": (8, 0, 0)},
        "core": {"scale": 1.4},
        "orb_r": {"scale": 1.4, "offset": (4, 4, 0)},
        "orb_l": {"scale": 1.4, "offset": (-4, 4, 0)},
        "cape": {"rot": (-6, 0, 0)},
        "crown_shards": {"scale": 1.2, "rot": (0, 40, 0)},
    },
    "decoy": {
        "torso": {"rot": (8, 0, 0)},
        "head": {"rot": (10, 0, 0)},
        "arm_r_upper": {"rot": (56, 0, -24)},
        "arm_r_fore": {"rot": (62, -30, 0)},
        "arm_l_upper": {"rot": (56, 0, 24)},
        "arm_l_fore": {"rot": (62, 30, 0)},
        "core": {"scale": 0.8},
        "cape": {"rot": (12, 0, 0)},
    },
    "fracture_windup": {
        "robe": {"offset": (0, 4, 0)},
        "torso": {"rot": (6, 0, 0)},
        "head": {"rot": (-20, 0, 0)},
        "arm_r_upper": {"rot": (130, 0, 40)},
        "arm_r_fore": {"rot": (10, 0, 0)},
        "arm_l_upper": {"rot": (130, 0, -40)},
        "arm_l_fore": {"rot": (10, 0, 0)},
        "cape": {"rot": (-8, 0, 0)},
        "crown_shards": {"scale": 1.3, "offset": (0, 3, 0)},
        "halo": {"scale": 1.12},
    },
    "fracture_hit": {
        "robe": {"offset": (0, -1, 0)},
        "torso": {"rot": (-18, 0, 0)},
        "head": {"rot": (10, 0, 0)},
        "arm_r_upper": {"rot": (50, 0, -10)},
        "arm_r_fore": {"rot": (30, 0, 0)},
        "arm_l_upper": {"rot": (50, 0, 10)},
        "arm_l_fore": {"rot": (30, 0, 0)},
        "core": {"scale": 1.5},
        "cape": {"rot": (26, 0, 0)},
    },
    "blink": {
        "robe": {"offset": (0, -3, 0)},
        "torso": {"rot": (8, 0, 0)},
        "head": {"rot": (6, 0, 0)},
        "arm_r_upper": {"rot": (20, 0, 2)},
        "arm_l_upper": {"rot": (20, 0, -2)},
        "cape": {"rot": (30, 0, 0)},
        "crown_shards": {"scale": 0.8},
    },
    "stagger": {
        "robe": {"rot": (4, 0, 0)},
        "torso": {"rot": (16, -10, 0)},
        "head": {"rot": (-14, 10, 0)},
        "arm_r_upper": {"rot": (-20, 0, 30)},
        "arm_r_fore": {"rot": (16, 0, 0)},
        "arm_l_upper": {"rot": (-20, 0, -30)},
        "arm_l_fore": {"rot": (16, 0, 0)},
        "cape": {"rot": (-8, 0, 0)},
    },
}

# Named points on parts (parent-local pixels) for the plugin's damage, particles and sounds.
ANCHORS_PX = {
    "core": ("core", (0, 0, -3)),
    "eyes": ("head", (0, 5, -8)),
    "palm_r": ("hand_r", (0, -8, -1)),
    "palm_l": ("hand_l", (0, -8, -1)),
    "orb_r": ("orb_r", (0, 0, 0)),
    "orb_l": ("orb_l", (0, 0, 0)),
    "crown": ("crown_shards", (0, 4, 0)),
}

# Entity: the Enderman is 0.6 x 2.9 blocks; the SCALE attribute multiplies both.
HITBOX = {"entity": "enderman", "scaleAttribute": 1.6}


# --- Models -----------------------------------------------------------------------------------------

def part_model(name, elements, pivot):
    return gp.part_model(name, elements, pivot, regions=REGIONS, tint=TINT, tiled=TILED, emission=EMISSION,
                         tex_id=TEX_ID, atlas=ATLAS, model_scale=MODEL_SCALE)


def item_definition(name):
    return gp.item_definition(f"claudesmp:item/guardian/sovereign_{name}", PALETTES["normal"])


# --- Texture ----------------------------------------------------------------------------------------

def texture():
    rng = np.random.default_rng(37)
    img = np.zeros((ATLAS, ATLAS, 4), np.uint8)

    def put(region, rgb):
        x0, y0, x1, y1 = REGIONS[region]
        rgb = np.broadcast_to(np.asarray(rgb, float), (y1 - y0, x1 - x0, 3))
        img[y0:y1, x0:x1, :3] = np.clip(rgb, 0, 255)
        img[y0:y1, x0:x1, 3] = 255

    grey = tm.grey
    put("plate", grey(tm.armour_plate(rng)))

    # Void cloth: dark weave with drifting star flecks.
    ys, xs = np.mgrid[0:64, 0:64]
    cloth = 150 + gm.smooth_noise(64, 64, 8, rng) * 70 - 35 + rng.normal(0, 6, (64, 64))
    cloth = np.where(((xs + 2 * ys) % 9) < 1, cloth - 30, cloth)
    cloth[rng.random((64, 64)) < 0.035] = 255
    put("cloth", grey(np.round(cloth / 8) * 8))

    # Mask and claws: smooth pale bone with hairline cracks. Untinted, so this is real colour.
    ys, xs = np.mgrid[0:48, 0:64]
    light = 0.86 + 0.1 * gm.smooth_noise(64, 48, 6, rng) + rng.normal(0, 0.02, (48, 64))
    light = gm.cracks(light * 255, rng, 5, 60, 16) / 255
    put("bone", np.stack([232 * light, 224 * light, 240 * light], 2))

    ys, xs = np.mgrid[0:16, 0:16]
    rune = 130 + 125 * (((xs % 8) == 3) | ((ys % 8) == 5) | ((xs + ys) % 11 == 0)) + rng.normal(0, 4, (16, 16))
    put("rune", grey(np.round(rune / 8) * 8))
    r = np.hypot(xs - 7.5, ys - 7.5) / 8
    core = 255 - 70 * np.clip(r, 0, 1) ** 1.5 + rng.normal(0, 4, (16, 16))
    core = np.where(((xs * 3 + ys * 2) % 7 == 0) & (r > 0.35), core - 40, core)
    put("glow", grey(np.round(core / 8) * 8))
    eye = np.full((8, 8), 225.0)
    eye[1:7, 0:8] = 248
    eye[2:6, 1:7] = 255
    put("eye", grey(eye))

    # Shard: faceted crystal bands with white glints.
    band = ((xs * 2 + ys) // 3) % 4
    shard_px = np.choose(band, [255, 228, 200, 240]) + rng.normal(0, 3, (16, 16))
    shard_px[(xs + ys) % 11 == 0] = 255
    put("shard", grey(shard_px))
    vein = 255 - 50 * (np.abs(ys - 7.5) / 8) ** 2 + rng.normal(0, 3, (16, 16))
    put("vein", grey(vein))
    return Image.fromarray(img, "RGBA")


# --- Rig file ---------------------------------------------------------------------------------------

def _generic(i):
    return gm.DOC[i].replace("sentinel_", "sovereign_").replace("Sentinel", "Sovereign")


DOC = [
    "Void Sovereign rig. Single source of truth for the pack generator, the Python preview twin and the Java runtime.",
    _generic(1),
    "RIG FRAME: origin on the ground under the body's centre (feet at y = 0; the robe's hem hovers about a quarter block above it). +Y up. -Z is the front (the way the Sovereign faces). +X is the character's own right. -X is its left.",
    _generic(3),
    _generic(4),
    _generic(5),
    _generic(6),
    _generic(7),
    _generic(8),
    _generic(9),
    _generic(10),
    "PALETTES: palettes.<tier> = [armour, void cloth, glow] as 0xRRGGBB ints, for custom_model_data colour indices 0, 1, 2. Set them with CustomModelDataComponent.setColors(List.of(Color.fromRGB(...) x3)) on every part's item. Glow tints the core, eyes, runes, orbs, crystal shards and vein seams; the bone mask and claws are untinted.",
    "TIERS: a part is spawned only when its tiers contains the fight's tier (normal, heroic, mythic). Heroic adds spikes_r, spikes_l and rift_ring; mythic keeps those and adds halo, tendrils and veins_body. halo is a child of the head, tendrils of the cape, veins_body of the robe, so they move with it. crown_shards spins above the head and rift_ring around the body: pose their y rotation to animate them.",
    "POSES: idle, walk_a and walk_b (alternate them for the glide), mark_windup (right arm and orb thrust forward, the Void Mark), mark_hit (the orb flung), collapse_windup (both arms raised, cape flared, the Rift Collapse), collapse_hit (both hands slammed down, body dropped), well (arms spread, body risen, core and orbs swollen: the Gravity Well), decoy (arms folded, core dimmed: the False Sovereigns split off), fracture_windup (arms flung high and wide, halo swelling), fracture_hit (arms snapped inward, core flaring: the Dimensional Fracture), blink (squashed and streaming, around a teleport), stagger (reeling back, phase transitions). Blend between poses by interpolating rot/offset/scale per part, or rely on display interpolation.",
    "ANCHORS: anchors.<name> = { part, local: [x, y, z] blocks } a point in that part's local frame (origin at its pivot, before scale). World position in the rig frame = world(part) * local (no part scale). core is the chest crystal, eyes the mask's eye slits, palm_r and palm_l the open hands, orb_r and orb_l the floating orbs beside them, crown the shards above the head. Convert rig -> world with feet + Ry(-yaw) * Ry(pi) * rigPoint (rig -Z becomes the entity's forward).",
    "HITBOX: hitbox.entity is the invisible base mob and hitbox.scaleAttribute the generic.scale to give it; the Enderman's 0.6 x 2.9 box then covers the body's torso and robe (about 1 wide, 4.6 tall). The body stands about 4.5 blocks tall to the top of the mask (horns reach about 5.3, the crown shards about 5.6), about 3 wide hand to hand.",
]


def rig_json():
    return {
        "_doc": DOC,
        "id": "void_sovereign",
        "modelScale": MODEL_SCALE,
        "tiers": ALL,
        "hitbox": HITBOX,
        "palettes": PALETTES,
        "parts": gp.rig_parts(PARTS, ABS_PIVOT, "sovereign"),
        "poses": gp.rig_poses(POSES_PX),
        "anchors": {k: {"part": p, "local": gp.blocks(v)} for k, (p, v) in ANCHORS_PX.items()},
    }


def outputs():
    """Every file the generator owns: (path, dict for JSON or a PIL image for the atlas)."""
    out = [(TEX_PATH, texture())]
    for name, _, pivot, elements, _ in PARTS:
        out.append((MODEL_DIR / f"sovereign_{name}.json", part_model(name, elements, pivot)))
        out.append((ITEMS_DIR / f"sovereign_{name}.json", item_definition(name)))
    out.append((RIG_PATH, rig_json()))
    return out


def main():
    for path, data in outputs():
        if isinstance(data, Image.Image):
            path.parent.mkdir(parents=True, exist_ok=True)
            data.save(path)
        else:
            write_json(path, data)
    print(f"wrote {len(PARTS)} sovereign parts, the atlas and {RIG_PATH.name}")


if __name__ == "__main__":
    main()

"""Generates the Samurai Kabuto, Cosmetic token request #5 (ImMijo, 2026-12): the look of his
netherite helmet with custom_model_data string `cosmetic_5`. His idea: "Samurai Kabuto helmet with
black lacquered armor, large golden V-shaped horns, layered neck guards, a fierce black Mempo face
mask and dark red cords. Traditional Japanese design in pixelated Minecraft style."

Worn, it is the item's own 3D model on the head: the Market jar's cosmetic-looks.yml clears the
equippable asset id for request 5. Everywhere else it is a flat 16x16 sprite.

Writes into claudesmp-items/assets/claudesmp/:
    models/item/samurai_kabuto.json (+ textures/item/samurai_kabuto.png)        head context only
    models/item/samurai_kabuto_icon.json (+ textures/item/samurai_kabuto_icon.png)

    python server/resourcepacks/samurai_kabuto.py

Parts are authored in the head-bone frame (head pixels, y down, -z = face, head box -4..4 x -8..0)
and converted by dragonscale_helmet_model.to_item_space, which documents the placement math.
"""

from pathlib import Path

from dragon_models import FACE_DIMS, mirror
from dragonscale_helmet_model import box, to_item_space
from pack_io import write_json
from PIL import Image

ROOT = Path(__file__).resolve().parent
ASSETS = ROOT / "claudesmp-items" / "assets" / "claudesmp"

TEX_SIZE = 64
CELL = 16  # one material per cell, one texel per head pixel
MATERIALS = ("lacquer", "lacquer_hi", "gold", "gold_dark", "cord", "dark", "teeth", "mouth")
BASE = {
    "lacquer": (24, 22, 28),
    "lacquer_hi": (58, 54, 68),
    "gold": (240, 190, 52),
    "gold_dark": (170, 120, 24),
    "cord": (98, 10, 22),
    "dark": (8, 7, 10),
    "teeth": (232, 224, 200),
    "mouth": (96, 12, 20),
}
PROUD = 0.25
MASK_DROP = 0.9


def shade(rgb, factor):
    return tuple(max(0, min(255, round(c * factor))) for c in rgb)


def texture():
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (0, 0, 0, 0))
    px = img.load()
    for i, name in enumerate(MATERIALS):
        x0, y0 = (i % 4) * CELL, (i // 4) * CELL
        for y in range(CELL):
            for x in range(CELL):
                f = (1.0, 0.92, 1.08, 0.96)[(x * 7 + y * 13 + x * y) % 4]
                if y == 0:
                    f *= 1.6 if name.startswith("lacquer") else 1.15
                if name == "cord" and (x + y) % 3 == 0:
                    f *= 1.3  # braid
                px[x0 + x, y0 + y] = shade(BASE[name], f) + (255,)
    return img


def build(parts, texture_ref):
    elements = []
    for e in to_item_space(parts):
        f, t = e["from"], e["to"]
        for v in f + t:
            if not -16 <= v <= 32:
                raise SystemExit(f"{f}..{t} leaves the -16..32 item-model range")
        i = MATERIALS.index(e["mat"])
        u0, v0 = (i % 4) * 4, (i // 4) * 4  # uv units: 16 across the sheet
        faces = {}
        for face, (a, b) in FACE_DIMS.items():
            w = min(CELL, max(1, round((t[a] - f[a]) / 1.6))) * 16 / TEX_SIZE
            h = min(CELL, max(1, round((t[b] - f[b]) / 1.6))) * 16 / TEX_SIZE
            faces[face] = {"uv": [u0, v0, u0 + w, v0 + h], "texture": "#t"}
        el = {"from": [round(v, 4) for v in f], "to": [round(v, 4) for v in t], "faces": faces}
        if e["rot"]:
            o, (rx, ry, rz) = e["rot"]
            el["rotation"] = {"origin": [round(v, 4) for v in o], "x": rx, "y": ry, "z": rz}
        elements.append(el)
    return {
        "textures": {"t": texture_ref, "particle": texture_ref},
        "elements": elements,
        "display": {"head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}},
    }


# --- parts ---------------------------------------------------------------------------------------

def bowl(ridges):
    """The hachi: a stepped black dome 1px off the head, with raised vertical ridges."""
    out = [
        box((-5, -8, -5), (5, -6.4, 5), "lacquer"),
        box((-4.5, -9.3, -4.5), (4.5, -8, 4.5), "lacquer"),
        box((-3.5, -10.3, -3.5), (3.5, -9.3, 3.5), "lacquer"),
        box((-2, -11, -2), (2, -10.3, 2), "lacquer"),
        box((-0.9, -11.5, -0.9), (0.9, -11, 0.9), "gold_dark"),  # tehen, the crown fitting
    ]
    for x in ridges:
        for z0, z1, top in ((-5, 5, -8), (-4.5, 4.5, -9.3), (-3.5, 3.5, -10.3)):
            out.append(box((x - 0.25, top - PROUD, z0 - PROUD), (x + 0.25, top + 1.2, z1 + PROUD), "lacquer_hi"))
    return out


def peak(trim):
    """Mabisashi, the front brim over the eyes."""
    return [
        box((-5.25, -6.7, -6.4), (5.25, -6, -4.5), "lacquer"),
        box((-5.4, -6.4, -6.65), (5.4, -5.9, -6.15), trim),
    ]


def neck_guard(tiers, flare, edge):
    """Shikoro: lames stepping outward and down round the sides and back, each laced in red."""
    out = []
    for i in range(tiers):
        w = 5.25 + flare * (i + 1)
        y0 = -4.6 + i * 1.7
        y1 = y0 + 1.5
        front = -1.5 + 0.4 * i
        for mat, lo, hi, grow in (("lacquer", y0, y1, 0), ("cord", y0 - 0.2, y0 + 0.35, PROUD),
                                  (edge, y1 - 0.4, y1, PROUD / 2)):
            out += [
                box((-w - grow, lo, front - grow), (-w + 1.2, hi, w + grow), mat),
                box((w - 1.2, lo, front - grow), (w + grow, hi, w + grow), mat),
                box((-w + 1.2, lo, w - 1.2), (w - 1.2, hi, w + grow), mat),
            ]
    out.append(box((-5, -6.4, -1.5), (5, -4.6, 5), "lacquer"))  # joins the guard to the bowl
    return out


def wings(size):
    """Fukigaeshi: the front flaps turned back beside the brow, with a gold crest dot."""
    one = [
        box((-5.4 - size, -6.4, -4.6), (-5, -3.4, -4), "lacquer", None),
        box((-5.6 - size, -6.6, -4.5), (-5, -6.2, -3.9), "gold", None),
        box((-5.6 - size, -3.6, -4.5), (-5, -3.2, -3.9), "gold", None),
        box((-5.7 - size * 0.6, -5.4, -4.85), (-4.9 - size * 0.4, -4.4, -4.5), "gold", None),
    ]
    return one + mirror(one)


def horns(root_x, segments, z=-5.9):
    """Kuwagata: the golden V. segments = (lean from vertical in degrees, length, width)."""
    import math
    out = []
    x, y = -root_x, -7.0
    for i, (lean, length, width) in enumerate(segments):
        depth = 0.7 - 0.04 * i
        out.append(box((x - width / 2, y - length - 0.2, z - depth / 2 - 0.02 * i),
                       (x + width / 2, y + 0.2, z + depth / 2 - 0.02 * i),
                       "gold", ((x, y, z), (0, 0, -lean))))
        x -= length * math.sin(math.radians(lean))
        y -= length * math.cos(math.radians(lean))
    return out + mirror(out)


def mempo(teeth=(), tusks=False, moustache=None, mouth="mouth"):
    """The face mask: cheeks, hooked nose and a snarling mouth below open eyes."""
    out = [
        box((-5, -3.9, -5.1), (-2.3, 0.4, -3.9), "lacquer"),
        box((2.3, -3.9, -5.1), (5, 0.4, -3.9), "lacquer"),
        box((-2.3, -3.2, -5.2), (2.3, -2.1, -4), "lacquer"),      # upper lip
        box((-2.3, -0.7, -5.2), (2.3, 0.7, -4), "lacquer"),       # chin
        box((-2.3, -2.1, -4.7), (2.3, -0.7, -4.1), mouth),        # open mouth, recessed
        box((-0.8, -4.6, -5.7), (0.8, -3, -4.9), "lacquer_hi"),   # nose
        box((-1.2, -3.4, -5.55), (1.2, -2.9, -5), "lacquer_hi"),  # nostrils
        box((-4.6, -4.2, -5.35), (-1.8, -3.7, -4.9), "lacquer_hi"),  # cheek creases
        box((1.8, -4.2, -5.35), (4.6, -3.7, -4.9), "lacquer_hi"),
    ]
    for x in teeth:
        out.append(box((x - 0.3, -2.2, -5.05), (x + 0.3, -1.6, -4.65), "teeth"))
        out.append(box((x - 0.3, -1.2, -5.05), (x + 0.3, -0.6, -4.65), "teeth"))
    if tusks:
        for side in (-1.8, 1.8):
            out.append(box((side - 0.35, -2.5, -5.55), (side + 0.35, -0.6, -4.9), "teeth"))
    if moustache:
        one = [box((-3.8, -3.05, -5.65), (-0.5, -2.5, -5.15), moustache, ((-0.5, -2.8, -5.4), (0, 0, -22.5)))]
        out += one + mirror(one)
    # Dropped below the skin's eye row, so the wearer's eyes glare over the mask.
    out = lowered(out, MASK_DROP)
    side = [box((-5.15, -6.2, -4.2), (-4.65, 1.0, -1.4), "lacquer")]  # cheek plate up to the neck guard
    return out + side + mirror(side)


def lowered(parts, dy):
    def down(p):
        return (p[0], p[1] + dy, p[2])
    return [box(down(e["from"]), down(e["to"]), e["mat"],
                (down(e["rot"][0]), e["rot"][1]) if e["rot"] else None) for e in parts]


def cords(tassel):
    """Shinobi-no-o: dark red cords from the helmet to a knot under the chin, tassels hanging."""
    one = [
        box((-5.45, -5.5, -3.4), (-4.95, 0.6, -2.7), "cord"),
        box((-5.2, 0.2, -5.4), (-0.6, 0.9, -4.7), "cord"),
    ]
    knot = [
        box((-0.9, 0.1, -5.9), (0.9, 1.5, -4.8), "cord"),
        box((-1.2, 1.4, -5.7), (-0.4, 1.4 + tassel, -5.0), "cord"),
        box((0.4, 1.4, -5.7), (1.2, 1.4 + tassel, -5.0), "cord"),
    ]
    return one[:1] + mirror(one[:1]) + lowered(one[1:] + mirror(one[1:]) + knot, MASK_DROP)


def crest_disc(radius, centre="cord"):
    y = -7.3
    return [
        box((-radius, y - radius * 0.6, -5.75), (radius, y + radius * 0.6, -5.2), "gold_dark"),
        box((-radius * 0.6, y - radius, -5.7), (radius * 0.6, y + radius, -5.25), "gold_dark"),
        box((-radius * 0.45, y - radius * 0.45, -6.45), (radius * 0.45, y + radius * 0.45, -5.7), centre),
    ]


# --- variants ------------------------------------------------------------------------------------

def daimyo():
    return (bowl((-2.4, 0, 2.4)) + peak("gold") + neck_guard(3, 0.75, "lacquer_hi") + wings(1.4)
            + horns(1.5, ((38, 3.6, 1.3), (24, 3.4, 1.0), (10, 2.8, 0.65))) + crest_disc(1.2)
            + mempo(teeth=(-1.4, -0.45, 0.45, 1.4)) + cords(2.0))


def shogun():
    return (bowl((-3, -1.5, 0, 1.5, 3)) + peak("gold") + neck_guard(4, 0.95, "gold_dark") + wings(2.2)
            + horns(2.0, ((62, 3.8, 2.0), (38, 3.8, 1.8), (14, 3.6, 1.5), (-8, 2.4, 0.8)))
            + crest_disc(1.9, "gold") + mempo(teeth=(-1.2, 0, 1.2), moustache="teeth") + cords(3.0))


def oni():
    return (bowl((0,)) + peak("cord") + neck_guard(3, 0.5, "cord") + wings(0.6)
            + horns(1.0, ((34, 5.0, 1.5), (34, 4.0, 1.0), (34, 2.6, 0.5))) + crest_disc(0.9)
            + mempo(tusks=True, teeth=(-0.7, 0.7), mouth="cord") + cords(2.4))


VARIANTS = {"daimyo": daimyo, "shogun": shogun, "oni": oni}


# --- inventory sprite ----------------------------------------------------------------------------

# K lacquer, H lacquer highlight, G gold, D dark gold, R cord, W teeth, . empty
ICONS = {
    "daimyo": (
        "................", "..G..........G..", "..G..........G..", "...G........G...",
        "...GG..KK..GG...", "....GGKHHKGG....", "....KGGRRGGK....", "...KKKKDDKKKK...",
        "..GGGGGGGGGGGG..", "..K..........K..", ".RRKKKKHHKKKKRR.", ".KKKKWRWRWRKKKK.",
        "RRKKKRWRWRWKKKRR", "KK..RRKKKKRR..KK", ".......RR.......", "......R..R......",
    ),
    "shogun": (
        "................", ".G............G.", "GG............GG", "GG............GG",
        "GGG....KK....GGG", ".GGG.KKHHKK.GGG.", "..GGGGDGGDGGGG..", "...KGGGGGGGGK...",
        ".GGGGGGGGGGGGGG.", ".KK..........KK.", ".RRKKKKHHKKKKRR.", ".KKWWWWKKWWWWKK.",
        "RRKKKRWRWRWKKKRR", "DDKKRRKKKKRRKKDD", "RR.....RR.....RR", "DD....R..R....DD",
    ),
    "oni": (
        "G..............G", ".G............G.", "..G..........G..", "...GG......GG...",
        "....GG.KK.GG....", ".....GGHHGG.....", "....KKGRRGKK....", "...KKKKKKKKKK...",
        "..RRRRRRRRRRRR..", "..K..........K..", ".RRKKKKHHKKKKRR.", ".KKKWRRWWRRWKKK.",
        "RRKKWRWRRWRWKKRR", "RR..RRKKKKRR..RR", ".......RR.......", "......R..R......",
    ),
}


def icon(name):
    colours = {"K": "lacquer", "H": "lacquer_hi", "G": "gold", "D": "gold_dark", "R": "cord", "W": "teeth"}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ICONS[name]):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), BASE[colours[c]] + (255,))
    return img

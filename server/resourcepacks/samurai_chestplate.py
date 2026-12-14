"""Draws the Samurai Chestplate, Cosmetic token request #6 (ImMijo, 2026-12): the look of his
netherite chestplate. His idea: "Traditional Japanese samurai chestplate matching my Kabuto helmet.
Black lacquered lamellar armor, layered chest plates, broad segmented shoulder guards, armored
forearms, fine gold edging, dark red silk lacing and a prestigious Shogun aesthetic."

Unlike the Kabuto (a 3D head model) a chestplate is only ever drawn from its worn equipment layer, a
64x32 texture on vanilla's armor boxes, so the cuirass, shoulder guards (sode) and forearms (kote)
are painted into the body and arm faces of that sheet; there is no geometry to add. Colours are the
Kabuto's own (samurai_kabuto.BASE) so the two read as one set. The worn sheet is painted only inside
vanilla netherite's humanoid silhouette (except `final`'s forearm guards) (dragonscale_armor.HUMANOID_MASK), and the icon inside its
chestplate silhouette, so every piece keeps vanilla's UV footprint.

Three variants, `shogun` (heavy gold, three-tier pauldrons), `lacing` (sleeker, red silk lacing
everywhere, gold only as thin edging) and `final`, ImMijo's pick: the shogun layout (three shoulder
tiers, gold chest crest) with the lacing variant's dark red silk lacing, thin dark-gold edging only
and black forearm guards with small gold details. ImMijo then dropped that mix and picked `shogun`, so only `shogun` ships (cosmetic_6, asset claudesmp:samurai_chestplate): `write_pack()` writes its
worn sheet and icon into the join pack. `main(out_dir)` writes <variant>_humanoid.png and
<variant>_icon.png into a scratch directory for the preview renders.

    python server/resourcepacks/samurai_chestplate.py <out dir>   # preview renders, all variants
    python server/resourcepacks/samurai_chestplate.py --pack      # writes the shipped pack files

Worn UV layout of the 64x32 sheet (armor body 8x12x4 at (16,16), arm 4x12x4 at (40,16), the left
arm reuses the right arm's faces mirrored): per box, top (+d,0), bottom (+d+w,0), then the row below
holds outer/front/inner/back side by side. Vanilla's mask has no texels for the body's top and
bottom or the arm's bottom (never visible), so only the side faces and the arm top are painted.
"""

import sys
from pathlib import Path

from dragonscale_armor import EQUIP_HUMANOID, HUMANOID_MASK
from dragonscale_armor import ICONS as ITEM_TEXTURES
from PIL import Image
from samurai_kabuto import BASE, shade

ROOT = Path(__file__).resolve().parent

BODY_FACES = {  # name: (x, y, w, h) on the sheet
    "right": (16, 20, 4, 12), "front": (20, 20, 8, 12), "left": (28, 20, 4, 12), "back": (32, 20, 8, 12),
}
ARM_FACES = {
    "top": (44, 16, 4, 4),
    "outer": (40, 20, 4, 12), "front": (44, 20, 4, 12), "inner": (48, 20, 4, 12), "back": (52, 20, 4, 12),
}
VARIANTS = ("shogun", "lacing", "final")
SHIPPED = "shogun"
PACK_NAME = "samurai_chestplate"


def _band(y, height, first=1):
    """(row inside its lame, lame index) for a stack of lames `height` rows tall starting at row `first`."""
    return (y - first) % height, (y - first) // height


def body_front(variant, x, y):
    """Cuirass (do): lamellar rows with red kebiki lacing, a gold crest on the chest, tassets below."""
    if y == 0:
        return "gold_dark" if variant == "final" else "gold"
    if y >= 9:  # kusazuri, the segmented skirt, split into plates by dark seams
        if y == 11:
            return "gold" if variant == "shogun" else "gold_dark"
        if x in (2, 5):
            return "dark_seam"
        return "cord" if x in (1, 6) and variant == "lacing" else ("lacquer_hi" if y == 9 else "lacquer")
    if variant == "final":
        row, lame = _band(y, 3)
        if lame == 0 and y in (2, 3) and x in (3, 4):
            return "gold"  # mon, the crest over the sternum
        if row == 2:
            return "gold_dark"  # one thin edge row per lame
        if x in (1, 6) or (row == 1 and x in (2, 5)):
            return "cord"  # silk lacing: two vertical runs with a bow on each lame
        return "lacquer_hi" if row == 0 else "lacquer"
    if variant == "shogun":
        row, lame = _band(y, 3)
        if lame == 0 and y in (2, 3) and x in (3, 4):
            return "gold"  # mon, the crest over the sternum
        if row == 2:
            return "gold_dark"  # gold-edged lower lip of every lame
        if x in (1, 6):
            return "cord"
        return "lacquer_hi" if row == 0 else "lacquer"
    row, lame = _band(y, 2)
    if y in (3, 4) and x in (3, 4):
        return "gold"
    if row == 1:
        return "cord" if x % 2 == 0 else "lacquer"  # laced rows
    return "lacquer_hi" if x in (0, 7) else "lacquer"


def body_back(variant, x, y):
    if y == 0:
        return "gold_dark" if variant == "final" else "gold"
    if y >= 9:
        return body_front(variant, x, y)
    if x in (3, 4):
        return "cord" if y % 2 else "gold_dark"  # the agemaki bow down the spine
    if y in (4, 7) and variant == "lacing":
        return "cord"
    if variant in ("shogun", "final"):
        row, _ = _band(y, 3)
        if variant == "final" and row == 1:
            return "cord" if x in (1, 6) else "lacquer"
        return "gold_dark" if row == 2 else ("lacquer_hi" if row == 0 else "lacquer")
    row, _ = _band(y, 2)
    return "cord" if row == 1 and x % 2 == 0 else "lacquer"


def body_side(variant, x, y):
    if y == 0:
        return "gold_dark" if variant == "final" else "gold"
    if y == 11:
        return "gold" if variant == "shogun" else "gold_dark"
    if variant == "final":
        row, _ = _band(y, 3) if y < 9 else (y % 3, 0)
        if row == 2:
            return "gold_dark"
        return "cord" if x == 1 else "lacquer"
    if variant == "shogun":
        row, _ = _band(y, 3) if y < 9 else (y % 2, 0)
        if row == 2 and y < 9:
            return "gold_dark"
        return "cord" if x == 1 else "lacquer"
    return "cord" if (y % 2 == 0 and x in (0, 2)) else "lacquer"


def arm_face(variant, face, x, y):
    """Shoulder guard (sode) lames over the top rows, a red silk wrap, then the forearm guard (kote)."""
    if variant == "final":
        if y < 6:  # three tiers: laced upper row, one thin dark-gold edge row
            if y % 2 == 1:
                return "gold_dark"
            return "cord" if x == 1 + (y // 2) % 2 else ("lacquer_hi" if y == 0 else "lacquer")
        if y == 6:
            return "cord"  # red silk wrap above the forearm
        if y == 8 or y == 11:
            return "gold_dark"  # thin cuff and wrist edges, the only gold on the black guard
        if y == 9 and x == 1 and face in ("front", "outer"):
            return "gold"  # small rivet
        return "lacquer_hi" if y == 10 and x == 1 else "lacquer"
    if variant == "shogun":
        if y < 6:  # three tiers, each laced and gold edged
            row = y % 2
            if row == 1:
                return "gold"
            return "cord" if x == 1 + (y // 2 % 2) else ("lacquer_hi" if y == 0 else "lacquer")
        if y == 6:
            return "cord"
        if y == 7:
            return "gold_dark"
        if y == 11:
            return "gold"
        if y in (9, 10) and x == 1:
            return "lacquer_hi"
        return "lacquer"
    if y < 5:  # two layered tiers, thin gold only at the lower edge of the second
        if y == 4:
            return "gold_dark"
        if y in (1, 3):
            return "cord" if x % 2 == 0 else "lacquer"
        return "lacquer_hi" if y == 0 else "lacquer"
    if y in (5, 6):
        return "cord"
    if y == 11:
        return "gold_dark"
    return "cord" if y % 2 == 1 and x % 2 == 0 else "lacquer"


def arm_cap(variant, x, y):
    return "gold" if x in (0, 3) or y in (0, 3) else "lacquer"


def _colour(name, x, y):
    if name == "dark_seam":
        return shade(BASE["lacquer"], 0.5)
    f = (1.0, 0.95, 1.05, 0.98)[(x * 7 + y * 13 + x * y) % 4]
    if name == "cord" and (x + y) % 3 == 0:
        f *= 1.25  # braid
    return shade(BASE[name], f)


def humanoid(variant):
    """The worn equipment layer: body and arms painted, head and leg regions left empty."""
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    painters = (
        (BODY_FACES, {"front": body_front, "back": body_back, "right": body_side, "left": body_side}),
        (ARM_FACES, {"top": arm_cap}),
    )
    for faces, painter in painters:
        for face, (x0, y0, w, h) in faces.items():
            fn = painter.get(face) or (lambda v, x, y, face=face: arm_face(v, face, x, y))
            for y in range(h):
                for x in range(w):
                    # `final` also paints the forearm guard below vanilla's short sleeve (those texels are
                    # free on the sheet and the arm box samples them), so ignore the mask there.
                    forearm = variant == "final" and faces is ARM_FACES and face != "top"
                    if forearm or HUMANOID_MASK[y0 + y][x0 + x] == "#":
                        img.putpixel((x0 + x, y0 + y), _colour(fn(variant, x, y), x0 + x, y0 + y) + (255,))
    return img


# --- inventory sprite ----------------------------------------------------------------------------

# K lacquer, H lacquer highlight, G gold, D dark gold, R cord, . empty. Same silhouette as vanilla's.
ICONS = {
    "shogun": (
        "................", "................", ".GGGGG....GGGGG.", ".KHKHK....KHKHK.",
        ".GGGGGG..GGGGGG.", ".KKHKDGGGGDKHKK.", ".RKKRKKGGKKRKKR.", ".DGGGGGGGGGGGGD.",
        "...KHKRGGRKHK...", "...KKKRGGRKKK...", "...GGGGGGGGGG...", "...KHKRKKRKHK...",
        "...KKKRKKRKKK...", "....GKRKKRKG....", ".....GDGGDG.....", "................",
    ),
    "final": (
        "................", "................", ".DDDDD....DDDDD.", ".KRKRK....KRKRK.",
        ".DDDDDD..DDDDDD.", ".KRKRKDGGDKRKRK.", ".RRRRKKGGKKRRRR.", ".DDDDDKGGKDDDDD.",
        "...KRKRGGRKRK...", "...KKKRGGRKKK...", "...DDDDDDDDDD...", "...KRKRKKRKRK...",
        "...KKKRKKRKKK...", "....DKRKKRKD....", ".....DDDDDD.....", "................",
    ),
    "lacing": (
        "................", "................", ".DKKKK....KKKKD.", ".KRRRK....KRRRK.",
        ".KKKKKK..KKKKKK.", ".GKRKRKKKKRKRKG.", ".KRKRKGKKGKRKRK.", ".GKRKRKKKKRKRKG.",
        "...KRKRGGRKRK...", "...KRKRKKRKRK...", "...GKRKRRKRKG...", "...KRKRKKRKRK...",
        "...GGGGGGGGGG...", "....KRKKKKRK....", ".....GGGGGG.....", "................",
    ),
}


def icon(variant):
    colours = {"K": "lacquer", "H": "lacquer_hi", "G": "gold", "D": "gold_dark", "R": "cord"}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ICONS[variant]):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), BASE[colours[c]] + (255,))
    return img


def main(out):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    for variant in VARIANTS:
        humanoid(variant).save(out / f"{variant}_humanoid.png")
        icon(variant).save(out / f"{variant}_icon.png")


def write_pack():
    EQUIP_HUMANOID.mkdir(parents=True, exist_ok=True)
    ITEM_TEXTURES.mkdir(parents=True, exist_ok=True)
    humanoid(SHIPPED).save(EQUIP_HUMANOID / f"{PACK_NAME}.png")
    icon(SHIPPED).save(ITEM_TEXTURES / f"{PACK_NAME}.png")


if __name__ == "__main__":
    if sys.argv[1:] == ["--pack"]:
        write_pack()
    else:
        main(sys.argv[1] if len(sys.argv) > 1 else ROOT / "samurai_chestplate_out")

"""Pieces every Guardian body generator after the Overgrown Sentinel shares: turning authored cuboid
elements into part models, a part's item definition and the rig file's parts and poses blocks.

The Sentinel's generator (guardian_models.py) predates this module and keeps its own copies; a
generator here passes in its own atlas regions, tints and emission rather than reading module state.
"""

from guardian_models import FACE_DIMS


def face_uv(regions, tiled, atlas, mat, w, h, seed):
    """A uv rect inside the material's region, 1 texel per rig pixel so density matches 16 px/block."""
    x0, y0, x1, y1 = regions[mat]
    rw, rh = x1 - x0, y1 - y0
    r = atlas / 16
    if mat in tiled:
        pw, ph = min(rw, max(2.0, round(w))), min(rh, max(2.0, round(h)))
        u0 = x0 + (seed * 7) % max(1, int(rw - pw) + 1)
        v0 = y0 + (seed * 13) % max(1, int(rh - ph) + 1)
        return [u0 / r, v0 / r, (u0 + pw) / r, (v0 + ph) / r]
    return [x0 / r, y0 / r, x1 / r, y1 / r]


def part_model(name, elements, pivot, *, regions, tint, tiled, emission, tex_id, atlas, model_scale):
    """One part's item model, drawn at 1/model_scale with its pivot at model point (8, 8, 8)."""
    def at(v):
        return [round((v[k] - pivot[k]) / model_scale + 8, 3) for k in range(3)]

    out = []
    for i, e in enumerate(elements):
        f, t = at(e["from"]), at(e["to"])
        for v in f + t:
            if v < -16 or v > 32:
                raise SystemExit(f"{name}: element {i} {f}..{t} leaves the -16..32 model range")
        size = [e["to"][k] - e["from"][k] for k in range(3)]
        faces = {}
        for face, (a, b) in FACE_DIMS.items():
            entry = {"uv": face_uv(regions, tiled, atlas, e["mat"], size[a], size[b], i * 6 + len(faces)),
                     "texture": "#t"}
            if tint.get(e["mat"]) is not None:
                entry["tintindex"] = tint[e["mat"]]
            faces[face] = entry
        el = {"from": f, "to": t, "faces": faces}
        if e["rot"]:
            o, (rx, ry, rz) = e["rot"]
            el["rotation"] = {"origin": at(o), "x": rx, "y": ry, "z": rz}
        if e["mat"] in emission:
            el["light_emission"] = emission[e["mat"]]
        out.append(el)
    return {"textures": {"t": tex_id, "particle": tex_id}, "elements": out}


def item_definition(model_id, normal_palette):
    tints = [{"type": "minecraft:custom_model_data", "index": i, "default": c}
             for i, c in enumerate(normal_palette)]
    return {"model": {"type": "minecraft:model", "model": model_id, "tints": tints}}


def blocks(v):
    return [round(x / 16, 5) for x in v]


def rig_parts(parts, abs_pivot, prefix):
    """The rig file's part list from (name, parent, absolute pixel pivot, elements, tiers) tuples."""
    out = []
    for name, parent, pivot, _, tiers in parts:
        rel = pivot if parent is None else [pivot[k] - abs_pivot[parent][k] for k in range(3)]
        out.append({"name": name, "model": f"claudesmp:guardian/{prefix}_{name}", "parent": parent,
                    "pivot": blocks(rel), "scale": 1.0, "tiers": tiers})
    return out


def rig_poses(poses_px):
    poses = {}
    for pose, entries in poses_px.items():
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
    return poses

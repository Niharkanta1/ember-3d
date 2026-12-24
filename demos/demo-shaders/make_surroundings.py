"""demo-shaders (F3-154): writes the assets of the check runSurroundingsChecks, which the demo itself does not need.

models/plate.gltf           a metal plate, drawn as one of many
models/things.gltf          balls of roughness 0 to 1, of metal and not, a chrome one, and boxes for two rooms
textures/lamps.hdr          a sky with a bright window and a red lamp
textures/damaged.hdr        the same, cut off
environments/*.env.json     the skies, and a day
manifest.json

Usage: python make_surroundings.py desktop/src/dev/surroundings
"""
import json
import math
import sys
from pathlib import Path

from make_models import Builder, FLOAT, USHORT, box_triangles, flat, static_model

ROUGH = [0.0, 0.2, 0.4, 0.6, 0.8, 1.0]
METAL = [0.9, 0.6, 0.3]
PAINT = [0.5, 0.15, 0.08]
WIDTH, HEIGHT = 128, 64


def pbr(color, metal, rough):
    return {"pbrMetallicRoughness": {"baseColorFactor": color + [1.0], "metallicFactor": metal,
                                     "roughnessFactor": rough}}


def ball(b, around=64, up=32, radius=0.5):
    at, normals, corners = [], [], []
    for y in range(up + 1):
        for x in range(around + 1):
            p, q = math.pi * y / up, 2 * math.pi * x / around
            n = [math.sin(p) * math.sin(q), -math.cos(p), math.sin(p) * math.cos(q)]
            normals += n
            at += [radius * v for v in n]
    for y in range(up):
        for x in range(around):
            a = y * (around + 1) + x
            c = a + around + 1
            corners += [a, a + 1, c + 1, a, c + 1, c]
    count = len(at) // 3
    return {"attributes": {"POSITION": b.add("f", at, count, FLOAT, "VEC3", 34962, True),
                           "NORMAL": b.add("f", normals, count, FLOAT, "VEC3", 34962)},
            "indices": b.add("H", corners, len(corners), USHORT, "SCALAR", 34963)}


def box(b):
    at, normals = flat(box_triangles(1, 1, 1, -0.5))
    return {"attributes": {"POSITION": b.add("f", at, len(at) // 3, FLOAT, "VEC3", 34962, True),
                           "NORMAL": b.add("f", normals, len(normals) // 3, FLOAT, "VEC3", 34962)}}


def things():
    b = Builder()
    round_, square = ball(b), box(b)
    parts = {f"{kind}-{i}": (round_, pbr(color, metal, rough)) for i, rough in enumerate(ROUGH)
             for kind, color, metal in (("metal", METAL, 1.0), ("paint", PAINT, 0.0))}
    parts["chrome"] = (round_, pbr([1.0, 1.0, 1.0], 1.0, 0.0))
    parts["red"] = (square, pbr([0.8, 0.05, 0.05], 0.0, 1.0))
    parts["blue"] = (square, pbr([0.05, 0.05, 0.8], 0.0, 1.0))
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": list(range(len(parts)))}],
        "nodes": [{"name": name, "mesh": i} for i, name in enumerate(parts)],
        "meshes": [{"primitives": [dict(mesh, material=i)]} for i, (mesh, _) in enumerate(parts.values())],
        "materials": [m for _, m in parts.values()],
    })


def plate():
    doc = static_model(box_triangles(0.8, 0.8, 0.1, -0.4), [1.0, 1.0, 1.0])
    doc["materials"] = [pbr([1.0, 1.0, 1.0], 1.0, 0.5)]
    return doc


def light(u, v):
    """The sky's light: u from 0 to 1 around, v from 0 at the top to 1 at the bottom."""
    if v > 0.5:
        return 0.16, 0.12, 0.08
    if 0.2 < u < 0.3 and 0.15 < v < 0.35:
        return 9.0, 8.0, 6.5
    if 0.62 < u < 0.7 and 0.3 < v < 0.42:
        return 5.0, 0.6, 0.3
    share = (v * 2) ** 2
    return tuple(top + (horizon - top) * share for top, horizon in ((0.08, 0.5), (0.2, 0.6), (0.6, 0.75)))


def radiance():
    out = bytearray(f"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y {HEIGHT} +X {WIDTH}\n".encode())
    for y in range(HEIGHT):
        for x in range(WIDTH):
            rgb = light((x + 0.5) / WIDTH, (y + 0.5) / HEIGHT)
            _, e = math.frexp(max(rgb))
            out += bytes(int(c * 2 ** (8 - e)) for c in rgb) + bytes([e + 128])
    return bytes(out)


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data if isinstance(data, bytes) else (json.dumps(data, indent=2) + "\n").encode())


def sky(top, horizon, ground, **more):
    return dict({"version": 1, "sky": {"top": top, "horizon": horizon, "ground": ground}}, **more)


def main(out):
    write(out / "models/things.gltf", things())
    write(out / "models/plate.gltf", plate())
    picture = radiance()
    write(out / "textures/lamps.hdr", picture)
    write(out / "textures/damaged.hdr", picture[:len(picture) // 2])
    dark = {"yaw": 0, "pitch": 45, "intensity": 0}
    skies = {
        "lamps": {"version": 1, "sky": {"picture": "texture.lamps"}, "sun": dark},
        "damaged": {"version": 1, "sky": {"picture": "texture.damaged"}, "sun": dark},
        "morning": sky("#5a6fa0", "#f0a070", "#4a4038", sun={"yaw": 80, "pitch": 10, "intensity": 1.5}),
        "noon": sky("#3d7cc9", "#cfe4f2", "#8a8f80", sun={"yaw": 160, "pitch": 60, "intensity": 3}),
        "evening": sky("#403a70", "#e06a40", "#3a3030", sun={"yaw": 280, "pitch": 8, "intensity": 1.2}),
        "night": sky("#05070f", "#0c1222", "#040405", sun={"yaw": 200, "pitch": 40, "intensity": 0.05}),
        "day": {"version": 2, "day": {"length": 600, "start": 6, "times": [
            {"at": at, "environment": f"env.{name}"} for at, name in
            ((6, "morning"), (12, "noon"), (18, "evening"), (23, "night"))]}},
    }
    for name, content in skies.items():
        write(out / f"environments/{name}.env.json", content)
    entries = [("model.things", "models/things.gltf", "model"), ("model.plate", "models/plate.gltf", "model"),
               ("texture.lamps", "textures/lamps.hdr", "texture"),
               ("texture.damaged", "textures/damaged.hdr", "texture")]
    entries += [(f"env.{name}", f"environments/{name}.env.json", "environment") for name in skies]
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": id_, "path": path, "type": kind, "group": "global"} for id_, path, kind in entries]})


if __name__ == "__main__":
    main(Path(sys.argv[1]))

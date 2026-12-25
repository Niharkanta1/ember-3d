"""demo-shaders (F3-166): writes the assets of the check runFogChecks, which the demo itself does not need.

models/temple/*.gltf         the pieces of the ruined temple of spike S3-06
maps/temple.map.json         the temple, with its lanterns
environments/temple.env.json its night
environments/*.env.json      a day from evening to morning, for the check that nothing jumps
models/box.gltf, ball.gltf, pawn.gltf, materials/toon.material.json
manifest.json

Usage: python make_fog.py desktop/src/dev/fog
"""
import json
import math
import random
import sys
from pathlib import Path

from make_lights import box, round_model
from make_models import Builder, FLOAT, USHORT, material, pawn_triangles, static_model
from make_shadows import png

STONE = [0.36, 0.42, 0.47]
DARK = [0.13, 0.27, 0.42]
WOOD = [0.026, 0.024, 0.022]


# ---- shapes: lists of (place, normal, uv) in rows, as in the spike ----

def bent(a, e):
    return math.copysign(abs(a) ** e, a)


def unit(v):
    length = math.sqrt(sum(x * x for x in v)) or 1.0
    return [x / length for x in v]


def ellipsoid(sx, sy, sz, e1, e2, around, up):
    rows = []
    for y in range(up + 1):
        a = math.pi * (y / up - 0.5)
        row = []
        for x in range(around + 1):
            b = 2 * math.pi * x / around
            cy, ny = bent(math.cos(a), e1), bent(math.cos(a), 2 - e1)
            normal = unit([ny * bent(math.cos(b), 2 - e2) / sx, bent(math.sin(a), 2 - e1) / sy,
                           ny * bent(math.sin(b), 2 - e2) / sz])
            row.append(([sx * cy * bent(math.cos(b), e2), sy * bent(math.sin(a), e1),
                         sz * cy * bent(math.sin(b), e2)], normal, [3 * x / around, 1.5 * y / up]))
        rows.append(row)
    return [rows]


def ring(radius, thick, around, across):
    """Upright, seen from +Z."""
    rows = []
    for y in range(across + 1):
        a = 2 * math.pi * y / across
        row = []
        for x in range(around + 1):
            b = 2 * math.pi * x / around
            r = radius + thick * math.cos(a)
            row.append(([r * math.cos(b), r * math.sin(b), thick * math.sin(a)],
                        [math.cos(a) * math.cos(b), math.cos(a) * math.sin(b), math.sin(a)],
                        [6 * x / around, y / across]))
        rows.append(row)
    return [rows]


def slab(w, h, d):
    """A box whose texture repeats every 2 m."""
    grids = []
    for axis in range(3):
        for side in (1, -1):
            n = [0, 0, 0]
            n[axis] = side
            t = [0, 0, 1] if axis == 0 else [1, 0, 0]
            u = [n[1] * t[2] - n[2] * t[1], n[2] * t[0] - n[0] * t[2], n[0] * t[1] - n[1] * t[0]]
            a, b, c = ((d, h, w), (w, d, h), (w, h, d))[axis]
            grids.append([[([t[i] * x * a + u[i] * y * b + n[i] * c / 2 for i in range(3)], n,
                            [x * a / 2, y * b / 2]) for x in (-0.5, 0.5)] for y in (-0.5, 0.5)])
    return grids


def tree(seed):
    r = random.Random(seed)
    grids = []

    def cross(a, b):
        return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]

    def branch(at, way, length, thick, left):
        rows, steps, sides = [], 3, 6 if left > 3 else 4
        for y in range(steps + 1):
            x = unit(cross(way, [0.3, 0.1, 1.0]))
            z = unit(cross(way, x))
            w = thick * (1 - 0.35 * y / steps)
            row = []
            for i in range(sides + 1):
                a = i * 2 * math.pi / sides
                n = [x[k] * math.cos(a) + z[k] * math.sin(a) for k in range(3)]
                row.append(([at[k] + n[k] * w for k in range(3)], n, [i / sides, y / steps]))
            rows.append(row)
            if y < steps:
                at = [at[k] + way[k] * length / steps for k in range(3)]
                way = unit([way[0] + (r.random() - 0.5) * 0.4, way[1] + 0.05, way[2] + (r.random() - 0.5) * 0.4])
        grids.append(rows)
        for _ in range(0 if left == 0 else 3 if left > 4 else 2):
            to = unit([way[0] + (r.random() - 0.5) * 1.7, way[1] + (r.random() - 0.3) * 0.6,
                       way[2] + (r.random() - 0.5) * 1.7])
            branch(at, to, length * (0.62 + r.random() * 0.2), thick * 0.6, left - 1)

    branch([0, 0, 0], [0, 1, 0], 2.6, 0.26, 6)
    return grids


def sheet(w, h, side):
    """The floor (0), the wall behind (1) or the one on the left (2) of a corner, 16 x 16 squares seen from inside."""
    rows = []
    for y in range(17):
        row = []
        for x in range(17):
            a, b = (x / 16 - 0.5) * w, y / 16 * h
            row.append((([a, 0, b - h / 2], [0, 1, 0]), ([a, b, -h / 2], [0, 0, 1]), ([-w / 2, b, a], [1, 0, 0]))[side]
                       + ([a / 2, b / 2],))
        rows.append(row)
    return [rows]


def primitive(b, grids):
    at, normals, uvs, corners = [], [], [], []
    for rows in grids:
        first, across = len(at) // 3, len(rows[0])
        for row in rows:
            for p, n, t in row:
                at += p
                normals += n
                uvs += t
        for y in range(len(rows) - 1):
            for x in range(across - 1):
                a = first + y * across + x
                for tri in ((a, a + 1, a + across), (a + 1, a + across + 1, a + across)):
                    p, q, s = (at[i * 3:i * 3 + 3] for i in tri)
                    u, v = [q[i] - p[i] for i in range(3)], [s[i] - p[i] for i in range(3)]
                    face = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
                    n = [sum(normals[i * 3 + k] for i in tri) for k in range(3)]
                    corners += tri if sum(face[k] * n[k] for k in range(3)) >= 0 else (tri[0], tri[2], tri[1])
    count = len(at) // 3
    return {"attributes": {"POSITION": b.add("f", at, count, FLOAT, "VEC3", 34962, True),
                           "NORMAL": b.add("f", normals, count, FLOAT, "VEC3", 34962),
                           "TEXCOORD_0": b.add("f", uvs, count, FLOAT, "VEC2", 34962)},
            "indices": b.add("H", corners, len(corners), USHORT, "SCALAR", 34963)}


def model(parts):
    """parts: (grids, material) each."""
    b = Builder()
    images = []
    materials = []
    primitives = []
    for grids, m in parts:
        m = json.loads(json.dumps(m))
        for holder, key in ((m.get("pbrMetallicRoughness", {}), "metallicRoughnessTexture"),
                            (m.get("pbrMetallicRoughness", {}), "baseColorTexture"), (m, "normalTexture")):
            if key in holder:
                name = holder[key]["index"]
                if name not in images:
                    images.append(name)
                holder[key]["index"] = images.index(name)
        if "emissiveFactor" in m:
            m["extensions"] = {"KHR_materials_emissive_strength": {"emissiveStrength": m.pop("strength")}}
        primitives.append(dict(primitive(b, grids), material=len(materials)))
        materials.append(m)
    doc = {"scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "piece", "mesh": 0}],
           "meshes": [{"primitives": primitives}], "materials": materials}
    if any("extensions" in m for m in materials):
        doc["extensionsUsed"] = ["KHR_materials_emissive_strength"]
    if images:
        doc["samplers"] = [{"magFilter": 9729, "minFilter": 9987}]
        doc["textures"] = [{"source": i, "sampler": 0} for i in range(len(images))]
        doc["images"] = [{"uri": "../../textures/" + name} for name in images]
    return b.gltf(doc)


# ---- stone ----

def noise(size, seed, cells, octaves):
    out = [0.0] * (size * size)
    share, all_ = 1.0, 0.0
    for o in range(octaves):
        n = cells << o
        r = random.Random(seed + o)
        g = [r.random() for _ in range(n * n)]
        for y in range(size):
            fy = y * n / size
            j = int(fy)
            v = fy - j
            v = v * v * (3 - 2 * v)
            for x in range(size):
                fx = x * n / size
                i = int(fx)
                u = fx - i
                u = u * u * (3 - 2 * u)
                low = g[j * n + i] * (1 - u) + g[j * n + (i + 1) % n] * u
                k = (j + 1) % n
                high = g[k * n + i] * (1 - u) + g[k * n + (i + 1) % n] * u
                out[y * size + x] += share * (low * (1 - v) + high * v)
        all_ += share
        share *= 0.5
    return [v / all_ for v in out]


def byte(v):
    return max(0, min(255, round(v * 255)))


def stone(size, tiles):
    """Colour, normal and roughness; with tiles, four across and gaps between them, and water that lies on them."""
    grain = noise(size, 3, 8, 5)
    low = noise(size, 40, 2, 3)
    height, colors, rough = [], [], []
    for y in range(size):
        for x in range(size):
            n = grain[y * size + x]
            gap = 1.0
            if tiles:
                t = size // 16
                edge = min(x % t, t - x % t, y % t, t - y % t)
                gap = min(1.0, edge / 1.6)
            pool = max(0.0, min(1.0, (0.52 - low[y * size + x]) * 9)) if tiles else 0.0
            height.append((gap * 1.2 + n * 0.5) * (1 - pool * 0.9) if tiles else n * 5)
            shade = (0.55 + 0.6 * n) * (0.5 + 0.5 * gap) * (1 - 0.4 * pool)
            colors.append((byte(shade), byte(shade), byte(shade), 255))
            r = 0.34 + 0.3 * n if tiles else 0.72 + 0.25 * n
            rough.append((255, byte(r + (0.07 - r) * pool), 0, 255))
    normals = []
    for y in range(size):
        for x in range(size):
            dx = height[y * size + (x + 1) % size] - height[y * size + x - 1 + (size if x == 0 else 0)]
            dy = height[(y + 1) % size * size + x] - height[(y - 1) % size * size + x]
            n = unit([-dx * 0.35, dy * 0.35, 1.0])
            normals.append(tuple(byte(v * 0.5 + 0.5) for v in n) + (255,))
    return [[data[y * size:(y + 1) * size] for y in range(size)] for data in (colors, normals, rough)]


def rocky(color, kind="rough"):
    return {"normalTexture": {"index": f"{kind}-normal.png"}, "pbrMetallicRoughness": {
        "baseColorFactor": color + [1.0], "baseColorTexture": {"index": f"{kind}-color.png"}, "metallicFactor": 0.0,
        "roughnessFactor": 1.0, "metallicRoughnessTexture": {"index": f"{kind}-rough.png"}}}


def shining(color, strength):
    return {"emissiveFactor": color, "strength": strength, "pbrMetallicRoughness": {
        "baseColorFactor": [0, 0, 0, 1], "metallicFactor": 0.0, "roughnessFactor": 1.0}}


def moved(grids, x, y, z):
    return [[[([p[0] + x, p[1] + y, p[2] + z], n, t) for p, n, t in row] for row in rows] for rows in grids]


def scaled(grids, by):
    return [[[(p, n, [t[0] * by, t[1] * by]) for p, n, t in row] for row in rows] for rows in grids]


def pieces():
    stone_, dark = rocky(STONE), rocky(DARK)
    cap = ellipsoid(0.2, 0.05, 0.2, 0.4, 1, 20, 8)
    limbs = [(-0.12, 0.95, -1, 0.09, 0.95), (0.12, 0.95, -1, 0.09, 0.95), (-0.27, 1.5, -1, 0.06, 0.7),
             (0.27, 1.5, -1, 0.06, 0.7), (0, 0.9, 1, 0.2, 0.7), (0, 1.5, 1, 0.11, 0.35)]
    return {
        "ground": [(slab(90, 0.4, 110), rocky([0.08, 0.1, 0.09]))],
        # a corner of a room with a shelf, for runMoodChecks: its vertices are close enough for baked corners
        "niche": [(sheet(3, 3, 0) + sheet(3, 3, 1) + sheet(3, 3, 2)
                   + moved(slab(3, 0.15, 0.6), 0, 1.4, -1.2), rocky(STONE))],
        "floor": [(scaled(slab(12, 0.4, 60), 0.25), rocky(STONE, "tiles"))],
        "column": [(ellipsoid(0.55, 3.2, 0.55, 0.08, 1, 40, 24), stone_)],
        "stump": [(ellipsoid(0.55, 1.3, 0.55, 0.2, 1, 40, 20), stone_)],
        "foot": [(ellipsoid(0.85, 0.3, 0.85, 0.15, 0.15, 32, 12), stone_)],
        "beam": [(ellipsoid(0.55, 0.4, 3.5, 0.12, 0.12, 32, 12), stone_)],
        "lantern": [(ellipsoid(0.13, 0.19, 0.13, 0.7, 1, 20, 12), shining([1.0, 0.42, 0.12], 14.0)),
                    (moved(cap, 0, 0.24, 0) + moved(cap, 0, -0.22, 0), material([0.02, 0.02, 0.02], 0.4))],
        "step": [(slab(12, 0.3, 6), rocky(STONE))],
        "gate": [(ring(4.4, 0.55, 96, 20), stone_)],
        "bowl": [(ellipsoid(0.5, 0.12, 0.5, 0.6, 1, 32, 10), material([0.05, 0.05, 0.05], 0.5)),
                 (moved(ellipsoid(0.3, 0.35, 0.3, 1.4, 1, 24, 16), 0, 0.25, 0), shining([1.0, 0.36, 0.08], 22.0))],
        "tree-1": [(tree(4), material(WOOD, 0.9))],
        "tree-2": [(tree(23), material(WOOD, 0.9))],
        "rock": [(ellipsoid(0.7, 0.45, 0.55, 0.6, 0.7, 28, 16), dark)],
        "block": [(ellipsoid(0.6, 0.35, 0.4, 0.15, 0.15, 28, 14), dark)],
        "spark": [(ellipsoid(0.025, 0.025, 0.025, 1, 1, 8, 6), shining([0.25, 1.0, 0.75], 9.0))],
        "figure": [([g for x, y, up, r, length in limbs for g in moved(
            ellipsoid(r, length / 2, r, 0.5, 1, 16, 10), x, y + up * length / 2, 0)], material([0.012, 0.012, 0.015]))],
    }


def temple():
    r = random.Random(11)
    objects = []

    def put(piece, x, y, z, turn=0.0, scale=None, **more):
        o = {"name": f"{piece}-{len(objects)}", "model": f"model.{piece}",
             "position": [round(v, 3) for v in (x, y, z)]}
        if turn:
            o["rotation"] = [round(turn, 1), 0, 0]
        if scale:
            o["scale"] = scale
        if more:
            o["set"] = more
        objects.append(o)

    def lamp(x, y, z, reach, color, intensity, casts):
        objects.append({"name": f"lamp-{len(objects)}", "position": [round(v, 3) for v in (x, y, z)], "set": {
            "PointLight.color": color, "PointLight.intensity": intensity, "PointLight.range": reach,
            "PointLight.castsShadows": casts}})

    put("ground", 0, -0.22, -10)
    put("floor", 0, -0.2, -5)
    for i in range(7):
        for side in (-1, 1):
            z = 13 - i * 6
            broken = (i * 5 + side + 1) % 7 == 3 or i == 1 and side == 1
            put("foot", side * 5, 0.3, z)
            put("stump" if broken else "column", side * 5, 1.6 if broken else 3.5, z, i * 50)
            if not broken:
                put("foot", side * 5, 6.9, z)
                if i < 6 and (i + side) % 3 != 0:
                    put("beam", side * 5, 7.6, z - 3)
            if i % 2 == (side + 1) // 2:
                y, x = (3.2, side * 5) if broken else (2.7, side * 4.15)
                put("lantern", x, y, z)
                lamp(x - side * 0.3, y, z, 9, "#ffac62", 11, i < 2)
    for i in range(4):
        put("step", 0, 0.12 + i * 0.3, -31 - i * 0.4, scale=[1 - i / 12, 1, 1 - i * 0.2])
    put("gate", 0, 5, -32)
    for side in (-1, 1):
        put("foot", side * 3.6, 0.4, -26)
        put("bowl", side * 3.6, 0.85, -26)
        lamp(side * 3.6, 1.5, -25.6, 13, "#ffa557", 34, False)
    for i in range(26):
        put(f"tree-{i % 2 + 1}", (1 if i % 2 == 0 else -1) * (9 + r.random() * 16), -0.1, 16 - i * 2.3,
            r.random() * 360)
    for i in range(90):
        x = (r.random() - 0.5) * 44
        put("block" if i % 3 == 0 else "rock", x + math.copysign(3.2, x), 0.1, 18 - r.random() * 50, r.random() * 360)
    put("figure", 0.9, 0, 3)
    for _ in range(24):
        x, y, z = (r.random() - 0.5) * 24, 0.4 + r.random() * 1.8, 13 - r.random() * 32
        put("spark", x, y, z)
        lamp(x, y, z, 2.6, "#7affdd", 0.5, False)
    return {"version": 1, "environment": "env.temple", "objects": objects}


def environments():
    clouds = {"cover": 0.5, "speed": 1, "shadows": 0.6}
    moon = "#c8d8ff"
    return {
        "temple": {
            "version": 2,
            "sky": {"top": "#15203a", "horizon": "#3c4e5e", "ground": "#10141c"},
            "moon": {"yaw": 174, "pitch": 17.5, "size": 5, "phase": 1, "color": "#badaff", "intensity": 1.6},
            "stars": {"amount": 0.8},
            "clouds": {"cover": 0.55, "speed": 1, "shadows": 0.3},
            "litFog": {"thickness": 0.055, "height": 3, "color": "#ffffff"},
            "toneMap": "filmic",
            "post": [{"shader": "ember.glow"}, {"shader": "ember.vignette", "strength": 0.35}]},
        "noon": {"version": 2, "sky": {"top": "#4080c0", "horizon": "#a0c0e0"}, "clouds": clouds,
                 "sun": {"yaw": 180, "pitch": 60, "intensity": 3}},
        "dusk": {"version": 2, "sky": {"top": "#304060", "horizon": "#e08040", "sunSize": 3, "sunGlow": 0.6},
                 "clouds": clouds, "sun": {"yaw": 265, "pitch": 5, "color": "#ff9050", "intensity": 1},
                 "moon": {"yaw": 100, "pitch": -2, "color": moon, "intensity": 0.5}},
        "midnight": {"version": 2, "sky": {"top": "#101830", "horizon": "#203050"}, "stars": {"amount": 1},
                     "sun": {"yaw": 330, "pitch": -40, "color": "#ff9050", "intensity": 0},
                     "moon": {"yaw": 160, "pitch": 45, "phase": 0.8, "color": moon, "intensity": 0.8},
                     "clouds": clouds, "litFog": {"thickness": 0.04}},
        "dawn": {"version": 2, "sky": {"top": "#405070", "horizon": "#e0a080", "sunSize": 3, "sunGlow": 0.6},
                 "clouds": clouds, "sun": {"yaw": 85, "pitch": 5, "color": "#ffb080", "intensity": 1},
                 "moon": {"yaw": 265, "pitch": 4, "color": moon, "intensity": 0.3}},
        "all": {"version": 2, "day": {"length": 120, "start": 18, "times": [
            {"at": 6, "environment": "env.dawn"}, {"at": 12, "environment": "env.noon"},
            {"at": 18, "environment": "env.dusk"}, {"at": 23.9, "environment": "env.midnight"}]}},
        "plain": {"version": 2, "sky": {"top": "#101830", "horizon": "#26365a", "ground": "#101010"},
                  "sun": {"yaw": 200, "pitch": 40, "color": moon, "intensity": 0.8}},
        "night": {"version": 2, "sky": {"top": "#101830", "horizon": "#26365a", "ground": "#101010"},
                  "moon": {"yaw": 200, "pitch": 40, "size": 3, "phase": 0.7, "color": moon, "intensity": 0.8},
                  "stars": {"amount": 0.8}, "clouds": {"cover": 0.4, "speed": 1, "shadows": 0.8}},
    }


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data if isinstance(data, bytes) else (json.dumps(data, indent=1) + "\n").encode())


def main(out):
    entries = []
    for kind, tiles in (("rough", False), ("tiles", True)):
        for name, rows in zip(("color", "normal", "rough"), stone(1024 if tiles else 256, tiles)):
            write(out / f"textures/{kind}-{name}.png", png(rows))
    for name, parts in pieces().items():
        write(out / f"models/temple/{name}.gltf", model(parts))
        entries.append((f"model.{name}", f"models/temple/{name}.gltf", "model"))
    pawn = static_model(pawn_triangles(), [0.8, 0.25, 0.2])
    for name, doc in (("box", box()), ("ball", round_model()), ("pawn", pawn)):
        write(out / f"models/{name}.gltf", doc)
        entries.append((f"model.{name}", f"models/{name}.gltf", "model"))
    write(out / "materials/toon.material.json", {"version": 1, "shader": "ember.toon"})
    entries.append(("material.toon", "materials/toon.material.json", "material"))
    write(out / "maps/temple.map.json", temple())
    entries.append(("map.temple", "maps/temple.map.json", "json"))
    for name, content in environments().items():
        write(out / f"environments/{name}.env.json", content)
        entries.append((f"env.{name}", f"environments/{name}.env.json", "environment"))
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": i, "path": p, "type": t, "group": "global"} for i, p, t in entries]})


if __name__ == "__main__":
    main(Path(sys.argv[1]))

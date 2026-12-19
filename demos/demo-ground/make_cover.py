"""Writes the grass tufts of demo-ground (F3-080) without Blender: crossed, tapering blades with their root at y = 0.

Each vertex's colour carries the bend weight in its red channel, 0 at a blade's root and 1 at its tip, which the
ember.grass shader reads; its colour comes from the palette of material.grass and the ground under the root. Run from
the repository root: python demos/demo-ground/make_cover.py
"""
import base64
import json
import math
import random
import struct
from pathlib import Path

OUT = Path(__file__).parent / "core" / "assets" / "models" / "cover"
FLOAT, VERTICES = 5126, 34962

# name: (blades, lowest and highest blade in metres, spread of the roots, lean of the tips, root width)
TUFTS = {
    "tuft-short": (7, 0.22, 0.38, 0.10, 0.10, 0.05),
    "tuft-tall": (9, 0.55, 0.90, 0.14, 0.22, 0.06),
    "tuft-flowers": (6, 0.40, 0.62, 0.12, 0.16, 0.07),
}


def blade(random_, low, high, spread, lean, width):
    """One blade: two triangles from a root edge to a tip, facing a random way, as (positions, normals, weights)."""
    angle = random_.uniform(0.0, 2.0 * math.pi)
    r = random_.uniform(0.0, spread)
    cx, cz = r * math.sin(angle), r * math.cos(angle)
    face = random_.uniform(0.0, math.pi)
    ux, uz = math.cos(face), -math.sin(face)          # across the blade
    height = random_.uniform(low, high)
    tilt = random_.uniform(0.3, 1.0) * lean
    tx, tz = cx + math.sin(angle) * tilt, cz + math.cos(angle) * tilt
    half = width / 2.0
    mid = 0.55
    root_a = [cx - ux * half, 0.0, cz - uz * half]
    root_b = [cx + ux * half, 0.0, cz + uz * half]
    mx, mz = cx + (tx - cx) * mid * mid, cz + (tz - cz) * mid * mid
    mid_a = [mx - ux * half * 0.7, height * mid, mz - uz * half * 0.7]
    mid_b = [mx + ux * half * 0.7, height * mid, mz + uz * half * 0.7]
    tip = [tx, height, tz]
    normal = [-uz, 0.45, ux]                            # facing out of the blade, leaning up for softer light
    size = math.sqrt(sum(n * n for n in normal))
    normal = [n / size for n in normal]
    positions, normals, weights = [], [], []
    for triangle in ((root_a, root_b, mid_b), (root_a, mid_b, mid_a), (mid_a, mid_b, tip)):
        for p in triangle:
            positions += p
            normals += normal
            weights.append(p[1] / height)
    return positions, normals, weights


def tuft(name, blades, low, high, spread, lean, width):
    random_ = random.Random(name)
    positions, normals, weights = [], [], []
    for _ in range(blades):
        p, n, w = blade(random_, low, high, spread, lean, width)
        positions += p
        normals += n
        weights += w
    colours = []
    for w in weights:
        colours += [w, 1.0, 1.0, 1.0]
    count = len(weights)
    data = (struct.pack("<%df" % len(positions), *positions) + struct.pack("<%df" % len(normals), *normals)
            + struct.pack("<%df" % len(colours), *colours))
    xs, ys, zs = positions[0::3], positions[1::3], positions[2::3]
    views = [{"buffer": 0, "byteOffset": 0, "byteLength": count * 12, "target": VERTICES},
             {"buffer": 0, "byteOffset": count * 12, "byteLength": count * 12, "target": VERTICES},
             {"buffer": 0, "byteOffset": count * 24, "byteLength": count * 16, "target": VERTICES}]
    accessors = [{"bufferView": 0, "componentType": FLOAT, "count": count, "type": "VEC3",
                  "min": [min(xs), min(ys), min(zs)], "max": [max(xs), max(ys), max(zs)]},
                 {"bufferView": 1, "componentType": FLOAT, "count": count, "type": "VEC3"},
                 {"bufferView": 2, "componentType": FLOAT, "count": count, "type": "VEC4"}]
    gltf = {
        "asset": {"version": "2.0", "generator": "Ember3D demo-ground make_cover.py (" + name + ")"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": name, "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "COLOR_0": 2}, "material": 0}]}],
        "materials": [{"name": "grass", "doubleSided": True,
                       "pbrMetallicRoughness": {"baseColorFactor": [1.0, 1.0, 1.0, 1.0], "metallicFactor": 0.0,
                                                "roughnessFactor": 1.0}}],
        "buffers": [{"byteLength": len(data),
                     "uri": "data:application/octet-stream;base64," + base64.b64encode(data).decode("ascii")}],
        "bufferViews": views, "accessors": accessors,
    }
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / (name + ".gltf")).write_text(json.dumps(gltf, separators=(",", ":")) + "\n", encoding="utf-8")
    print(name, count, "vertices")


if __name__ == "__main__":
    for tuft_name, shape in TUFTS.items():
        tuft(tuft_name, *shape)

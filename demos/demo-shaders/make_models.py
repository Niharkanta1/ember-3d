"""demo-shaders (from spike S3-01): writes the demo models as self-contained .gltf files (buffers as data URIs).

crate.gltf   a 1 m box, flat normals
rock.gltf    a jittered icosphere, flat normals
pawn.gltf    a capsule-like character (octagonal prism with pointed caps), flat normals
column.gltf  a skinned 2 m column with two bones and one looping 2 s animation ("bend")

Usage: python make_models.py <output folder>
"""
import base64
import json
import math
import random
import struct
import sys
from pathlib import Path

FLOAT, UBYTE, USHORT = 5126, 5121, 5123


class Builder:
    def __init__(self):
        self.data = bytearray()
        self.views, self.accessors = [], []

    def add(self, fmt, values, count, comp, kind, target=None, minmax=False):
        while len(self.data) % 4:
            self.data.append(0)
        offset = len(self.data)
        self.data += struct.pack("<" + fmt * len(values), *values)
        view = {"buffer": 0, "byteOffset": offset, "byteLength": len(self.data) - offset}
        if target:
            view["target"] = target
        self.views.append(view)
        acc = {"bufferView": len(self.views) - 1, "componentType": comp, "count": count, "type": kind}
        if minmax:
            n = {"VEC3": 3, "VEC4": 4, "SCALAR": 1}[kind]
            cols = [values[i::n] for i in range(n)]
            acc["min"] = [min(c) for c in cols]
            acc["max"] = [max(c) for c in cols]
        self.accessors.append(acc)
        return len(self.accessors) - 1

    def gltf(self, doc):
        doc["asset"] = {"version": "2.0", "generator": "Ember3D demo-shaders make_models.py"}
        doc["buffers"] = [{"byteLength": len(self.data),
                           "uri": "data:application/octet-stream;base64," + base64.b64encode(self.data).decode()}]
        doc["bufferViews"] = self.views
        doc["accessors"] = self.accessors
        return doc


def flat(triangles):
    pos, nor = [], []
    for a, b, c in triangles:
        u = [b[i] - a[i] for i in range(3)]
        v = [c[i] - a[i] for i in range(3)]
        n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
        length = math.sqrt(sum(x * x for x in n)) or 1.0
        n = [x / length for x in n]
        for p in (a, b, c):
            pos += list(p)
            nor += n
    return pos, nor


def material(color, rough=0.8):
    return {"pbrMetallicRoughness": {"baseColorFactor": color + [1.0], "metallicFactor": 0.0,
                                     "roughnessFactor": rough}}


def static_model(triangles, color):
    pos, nor = flat(triangles)
    b = Builder()
    p = b.add("f", pos, len(pos) // 3, FLOAT, "VEC3", 34962, True)
    n = b.add("f", nor, len(nor) // 3, FLOAT, "VEC3", 34962)
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "model", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": p, "NORMAL": n}, "material": 0}]}],
        "materials": [material(color)],
    })


def box_triangles(sx, sy, sz, y0=0.0):
    x, z = sx / 2, sz / 2
    c = [(-x, y0, -z), (x, y0, -z), (x, y0 + sy, -z), (-x, y0 + sy, -z),
         (-x, y0, z), (x, y0, z), (x, y0 + sy, z), (-x, y0 + sy, z)]
    quads = [(4, 5, 6, 7), (1, 0, 3, 2), (0, 4, 7, 3), (5, 1, 2, 6), (3, 7, 6, 2), (0, 1, 5, 4)]
    tris = []
    for a, b2, cc, d in quads:
        tris += [(c[a], c[b2], c[cc]), (c[a], c[cc], c[d])]
    return tris


def icosphere(radius, jitter, seed):
    t = (1 + math.sqrt(5)) / 2
    v = [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t), (0, 1, -t),
         (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]
    f = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6),
         (7, 1, 8), (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10),
         (8, 6, 7), (9, 8, 1)]
    rnd = random.Random(seed)
    pts = []
    for p in v:
        length = math.sqrt(sum(x * x for x in p))
        r = radius * (1 + rnd.uniform(-jitter, jitter))
        pts.append((p[0] / length * r, p[1] / length * r * 0.7 + radius * 0.7, p[2] / length * r))
    return [(pts[a], pts[b], pts[c]) for a, b, c in f]


def pawn_triangles(sides=8, radius=0.35, height=1.2, cap=0.35):
    ring = [(math.cos(2 * math.pi * i / sides) * radius, math.sin(2 * math.pi * i / sides) * radius)
            for i in range(sides)]
    y0, y1 = cap, cap + height
    bottom, top = (0, 0, 0), (0, y1 + cap, 0)
    tris = []
    for i in range(sides):
        a, b = ring[i], ring[(i + 1) % sides]
        a0, b0 = (a[0], y0, a[1]), (b[0], y0, b[1])
        a1, b1 = (a[0], y1, a[1]), (b[0], y1, b[1])
        tris += [(a0, a1, b1), (a0, b1, b0), (a1, top, b1), (a0, b0, bottom)]
    return tris


def column(segments=8, width=0.4, height=2.0):
    w = width / 2
    corners = [(-w, -w), (w, -w), (w, w), (-w, w)]
    pos, nor, joints, weights, idx = [], [], [], [], []

    def vertex(p, n):
        t = min(max((p[1] - height * 0.3) / (height * 0.4), 0.0), 1.0)
        pos.extend(p)
        nor.extend(n)
        joints.extend([0, 1, 0, 0])
        weights.extend([1.0 - t, t, 0.0, 0.0])
        return len(pos) // 3 - 1

    for s in range(4):
        (ax, az), (bx, bz) = corners[s], corners[(s + 1) % 4]
        nx, nz = (bz - az), -(bx - ax)
        length = math.hypot(nx, nz)
        n = (nx / length, 0.0, nz / length)
        rows = []
        for i in range(segments + 1):
            y = height * i / segments
            rows.append((vertex((ax, y, az), n), vertex((bx, y, bz), n)))
        for i in range(segments):
            a0, b0 = rows[i]
            a1, b1 = rows[i + 1]
            idx += [a0, b1, b0, a0, a1, b1]
    top = [vertex((x, height, z), (0.0, 1.0, 0.0)) for x, z in corners]
    idx += [top[0], top[2], top[1], top[0], top[3], top[2]]
    bottom = [vertex((x, 0.0, z), (0.0, -1.0, 0.0)) for x, z in corners]
    idx += [bottom[0], bottom[1], bottom[2], bottom[0], bottom[2], bottom[3]]

    b = Builder()
    p = b.add("f", pos, len(pos) // 3, FLOAT, "VEC3", 34962, True)
    n = b.add("f", nor, len(nor) // 3, FLOAT, "VEC3", 34962)
    j = b.add("B", joints, len(joints) // 4, UBYTE, "VEC4", 34962)
    wt = b.add("f", weights, len(weights) // 4, FLOAT, "VEC4", 34962)
    ix = b.add("H", idx, len(idx), USHORT, "SCALAR", 34963)
    half = height / 2
    ibm = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1,
           1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, -half, 0, 1]
    inv = b.add("f", ibm, 2, FLOAT, "MAT4")
    times = [0.0, 0.5, 1.0, 1.5, 2.0]
    rot = []
    for a in [0, 40, 0, -40, 0]:
        r = math.radians(a) / 2
        rot += [0.0, 0.0, math.sin(r), math.cos(r)]
    tin = b.add("f", times, len(times), FLOAT, "SCALAR", None, True)
    rout = b.add("f", rot, len(times), FLOAT, "VEC4")
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0, 1]}],
        "nodes": [{"name": "column", "mesh": 0, "skin": 0},
                  {"name": "Bone0", "children": [2]},
                  {"name": "Bone1", "translation": [0, half, 0]}],
        "skins": [{"joints": [1, 2], "inverseBindMatrices": inv, "skeleton": 1}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": p, "NORMAL": n, "JOINTS_0": j, "WEIGHTS_0": wt},
                                    "indices": ix, "material": 0}]}],
        "materials": [material([0.95, 0.55, 0.2])],
        "animations": [{"name": "bend",
                        "samplers": [{"input": tin, "output": rout, "interpolation": "LINEAR"}],
                        "channels": [{"sampler": 0, "target": {"node": 2, "path": "rotation"}}]}],
    })


def main():
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    models = {
        "crate.gltf": static_model(box_triangles(1, 1, 1), [0.75, 0.5, 0.25]),
        "rock.gltf": static_model(icosphere(0.6, 0.18, 7), [0.55, 0.6, 0.65]),
        "pawn.gltf": static_model(pawn_triangles(), [0.3, 0.65, 0.95]),
        "column.gltf": column(),
    }
    for name, doc in models.items():
        (out / name).write_text(json.dumps(doc), encoding="utf-8")
        print("wrote", out / name)


if __name__ == "__main__":
    main()

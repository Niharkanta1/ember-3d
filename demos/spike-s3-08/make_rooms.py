"""Spike S3-08 (throwaway): writes the room modules the prototype generator places.

rooms/<id>.gltf   one room module each, as Blender would export it: a floor, walls with 3 m door gaps at every
                  socket, pillars, prop prefab nodes ("prop-N"), enemy spawn points and socket nodes; custom
                  properties as glTF extras
rooms/modules.json  the modules' footprints (in 12 m cells) and sockets, which the generator reads

A module's origin is the centre of its cell (0, 0); cell (i, j) is centred at (12 i, 0, 12 j). Socket sides:
0 = +Z, 1 = +X, 2 = -Z, 3 = -X. Shapes are a unit box (x, z -0.5..0.5, y 0..1) and a unit octagonal prism.

Usage: python make_rooms.py <assets folder>
"""
import base64
import json
import math
import struct
import sys
from pathlib import Path

FLOAT = 5126
CELL = 12.0
HALF = CELL / 2
WALL_H = 1.6
WALL_T = 0.5
DOOR = 3.0
DIRS = [(0, 1), (1, 0), (0, -1), (-1, 0)]

# id: (width, depth, sockets [(i, j, side)], tags)
MODULES = {
    "room.start": (1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 2), (0, 0, 3)], ["start"]),
    "room.small": (1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 2), (0, 0, 3)], ["normal"]),
    "room.corridor": (1, 1, [(0, 0, 0), (0, 0, 2)], ["normal"]),
    "room.corner": (1, 1, [(0, 0, 0), (0, 0, 1)], ["normal"]),
    "room.tee": (1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 3)], ["normal"]),
    "room.long": (2, 1, [(0, 0, 3), (1, 0, 1), (0, 0, 0), (1, 0, 0), (0, 0, 2), (1, 0, 2)], ["normal"]),
    "room.large": (2, 2, [(0, 0, 3), (0, 1, 3), (1, 0, 1), (1, 1, 1), (0, 1, 0), (1, 1, 0), (0, 0, 2), (1, 0, 2)],
                   ["normal"]),
    "room.boss": (2, 2, [(0, 0, 2)], ["boss"]),
    "room.treasure": (1, 1, [(0, 0, 2)], ["treasure"]),
}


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


def quads(faces):
    tris = []
    for a, b, c, d in faces:
        tris += [(a, b, c), (a, c, d)]
    return tris


def box():
    lo, hi = -0.5, 0.5
    p = [(x, y, z) for x in (lo, hi) for y in (0.0, 1.0) for z in (lo, hi)]
    faces = [(p[1], p[5], p[7], p[3]), (p[4], p[0], p[2], p[6]), (p[5], p[4], p[6], p[7]),
             (p[0], p[1], p[3], p[2]), (p[3], p[7], p[6], p[2]), (p[0], p[4], p[5], p[1])]
    return flat(quads(faces))


def octagon(radius=0.5, sides=8):
    ring = [(radius * math.cos(2 * math.pi * (i + 0.5) / sides), radius * math.sin(2 * math.pi * (i + 0.5) / sides))
            for i in range(sides)]
    faces, tris = [], []
    for i in range(sides):
        (x0, z0), (x1, z1) = ring[i], ring[(i + 1) % sides]
        faces.append(((x0, 0.0, z0), (x0, 1.0, z0), (x1, 1.0, z1), (x1, 0.0, z1)))
        tris.append(((0.0, 1.0, 0.0), (x1, 1.0, z1), (x0, 1.0, z0)))
        tris.append(((0.0, 0.0, 0.0), (x0, 0.0, z0), (x1, 0.0, z1)))
    return flat(quads(faces) + tris)


def material(name, color):
    return {"name": name, "pbrMetallicRoughness": {"baseColorFactor": color + [1.0], "metallicFactor": 0.0,
                                                   "roughnessFactor": 0.85}}


def yaw(deg):
    h = math.radians(deg) / 2
    return [0.0, math.sin(h), 0.0, math.cos(h)]


class Doc:
    def __init__(self, shapes, materials, generator):
        self.data = bytearray()
        self.views, self.accessors, self.meshes, self.nodes = [], [], [], []
        self.materials = materials
        self.generator = generator
        self.shape_acc = {}
        self.mesh_of = {}
        for name, (pos, nor) in shapes.items():
            self.shape_acc[name] = (self.add(pos, True), self.add(nor, False))

    def add(self, values, minmax):
        offset = len(self.data)
        self.data += struct.pack("<%df" % len(values), *values)
        self.views.append({"buffer": 0, "byteOffset": offset, "byteLength": len(values) * 4, "target": 34962})
        acc = {"bufferView": len(self.views) - 1, "componentType": FLOAT, "count": len(values) // 3, "type": "VEC3"}
        if minmax:
            acc["min"] = [min(values[i::3]) for i in range(3)]
            acc["max"] = [max(values[i::3]) for i in range(3)]
        self.accessors.append(acc)
        return len(self.accessors) - 1

    def mesh(self, shape, mat):
        key = (shape, mat)
        if key not in self.mesh_of:
            p, n = self.shape_acc[shape]
            self.meshes.append({"primitives": [{"attributes": {"POSITION": p, "NORMAL": n}, "material": mat}]})
            self.mesh_of[key] = len(self.meshes) - 1
        return self.mesh_of[key]

    def node(self, name, shape=None, mat=None, t=None, r=None, s=None, extras=None):
        n = {"name": name}
        if shape is not None:
            n["mesh"] = self.mesh(shape, mat)
        for key, value in (("translation", t), ("rotation", r), ("scale", s), ("extras", extras)):
            if value is not None:
                n[key] = value
        self.nodes.append(n)
        return len(self.nodes) - 1

    def gltf(self, roots):
        return {"asset": {"version": "2.0", "generator": "Ember3D spike-s3-08 make_rooms.py (" + self.generator + ")"},
                "scene": 0, "scenes": [{"nodes": roots}], "nodes": self.nodes, "meshes": self.meshes,
                "materials": self.materials,
                "buffers": [{"byteLength": len(self.data),
                             "uri": "data:application/octet-stream;base64," + base64.b64encode(self.data).decode()}],
                "bufferViews": self.views, "accessors": self.accessors}


FLOOR_COLOURS = {"start": [0.42, 0.55, 0.45], "boss": [0.55, 0.32, 0.32], "treasure": [0.62, 0.55, 0.3],
                 "normal": [0.5, 0.47, 0.43]}


def room(mid, width, depth, sockets, tags):
    mats = [material("floor", FLOOR_COLOURS[tags[0]]), material("wall", [0.86, 0.76, 0.6]),
            material("pillar", [0.56, 0.62, 0.74]), material("placeholder", [1.0, 0.0, 1.0])]
    FLOOR, WALL, PILLAR, PLACEHOLDER = range(4)
    d = Doc({"box": box(), "oct": octagon()}, mats, mid)
    edge = {"collider": "box"}   # no outlines on walls: a whole sector is on screen at once
    roots = []
    cx, cz = (width - 1) * HALF, (depth - 1) * HALF
    roots.append(d.node("floor", "box", FLOOR, t=[cx, -0.21, cz], s=[width * CELL, 0.2, depth * CELL],
                        extras={"collider": "box"}))
    # walls, one run per cell edge, split around a door gap where a socket is
    n = 0
    for i in range(width):
        for j in range(depth):
            for side, (dx, dz) in enumerate(DIRS):
                ni, nj = i + dx, j + dz
                if 0 <= ni < width and 0 <= nj < depth:
                    continue   # inside the room
                ex, ez = i * CELL + dx * HALF, j * CELL + dz * HALF
                along_x = dz != 0
                if (i, j, side) in sockets:
                    pieces = [(-HALF, -DOOR / 2), (DOOR / 2, HALF)]
                else:
                    pieces = [(-HALF, HALF)]
                for a, b in pieces:
                    # the outer ends overlap the next wall by half its thickness, so corners close
                    a = a - WALL_T / 2 if a == -HALF else a
                    b = b + WALL_T / 2 if b == HALF else b
                    mid_off, length = (a + b) / 2, b - a
                    t = [ex + mid_off, 0, ez] if along_x else [ex, 0, ez + mid_off]
                    n += 1
                    roots.append(d.node("wall-%d" % n, "box", WALL, t=t, r=None if along_x else yaw(90),
                                        s=[length, WALL_H, WALL_T], extras=edge))
    for k, (i, j, side) in enumerate(sockets):
        dx, dz = DIRS[side]
        roots.append(d.node("socket-%d" % k, t=[i * CELL + dx * HALF, 0, j * CELL + dz * HALF], r=yaw(side * 90),
                            extras={"socket": "door", "width": DOOR}))
    # per cell: two pillars, four props, three enemy spawn points
    p = s = 0
    for i in range(width):
        for j in range(depth):
            ox, oz = i * CELL, j * CELL
            for k, (x, z) in enumerate([(-2.5, -2.5), (2.5, 2.5)]):
                roots.append(d.node("pillar-%d-%d-%d" % (i, j, k), "oct", PILLAR, t=[ox + x, 0, oz + z],
                                    s=[0.9, 2.4, 0.9], extras={"Outline.width": 2.0, "collider": "circle"}))
            for k, (x, z, kind) in enumerate([(-4, 3.5, "crate"), (-3.2, 4.2, "barrel"), (4, -3.5, "crate"),
                                              (3.5, -4.3, "barrel")]):
                roots.append(d.node("prop-%d" % p, "box", PLACEHOLDER, t=[ox + x, 0, oz + z], r=yaw(15 * k),
                                    extras={"prefab": "prefab." + kind}))
                p += 1
            for x, z in [(0, 3), (-3, -1), (3, 0)]:
                roots.append(d.node("enemy-%d" % s, t=[ox + x, 0, oz + z], extras={"spawn": "enemy"}))
                s += 1
    return d.gltf(roots), p


def piece(name, colour, size):
    """A box model for the generator's doors, caps and exits, centred on x and z, standing on y 0."""
    d = Doc({"box": box()}, [material(name, colour)], name)
    return d.gltf([d.node(name, "box", 0, s=size)])


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    print("wrote", path)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    folder = Path(sys.argv[1])
    listing = []
    for mid, (w, dep, sockets, tags) in MODULES.items():
        doc, props = room(mid, w, dep, sockets, tags)
        write(folder / "rooms" / (mid.split(".")[1] + ".gltf"), json.dumps(doc))
        listing.append({"id": mid, "width": w, "depth": dep, "tags": tags, "props": props,
                        "sockets": [[i, j, side] for i, j, side in sockets]})
    write(folder / "rooms" / "modules.json", json.dumps({"version": 1, "cell": CELL, "modules": listing}, indent=1))
    write(folder / "models" / "door.gltf", json.dumps(piece("door", [0.45, 0.3, 0.2], [DOOR, 1.4, 0.3])))
    write(folder / "models" / "locked.gltf", json.dumps(piece("locked", [0.75, 0.6, 0.15], [DOOR, 1.4, 0.35])))
    write(folder / "models" / "cap.gltf", json.dumps(piece("cap", [0.86, 0.76, 0.6], [DOOR + 0.1, WALL_H, WALL_T])))
    write(folder / "models" / "exit.gltf", json.dumps(piece("exit", [0.3, 0.85, 0.5], [DOOR, 0.15, 1.2])))

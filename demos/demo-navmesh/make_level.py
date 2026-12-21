"""Writes demo-navmesh's level and its small models (F3-101) without Blender: python demos/demo-navmesh/make_level.py

The level has the words the Ember add-on writes: `nav`, `navLink` and `collider`. Bake its navmesh afterwards:
./gradlew bakeNavMeshes -Pgame=demo-navmesh
"""

import base64
import json
import math
import struct
from pathlib import Path

ASSETS = Path(__file__).parent / "core" / "assets"


class Gltf:
    """One file: meshes of flat-shaded triangles, each with a colour, and nodes."""

    def __init__(self):
        self.data = b""
        self.views, self.accessors, self.meshes, self.materials = [], [], [], []
        self.nodes, self.roots, self.known = [], [], {}

    def accessor(self, raw, kind, component, count, lowest=None, highest=None):
        self.views.append({"buffer": 0, "byteOffset": len(self.data), "byteLength": len(raw)})
        self.data += raw + b"\0" * (-len(raw) % 4)
        a = {"bufferView": len(self.views) - 1, "componentType": component, "count": count, "type": kind}
        if lowest is not None:
            a["min"], a["max"] = lowest, highest
        self.accessors.append(a)
        return len(self.accessors) - 1

    def mesh(self, name, colour, shape):
        """The mesh of (positions, normals, indices) in a colour; one that is there already is used again."""
        if (name, colour) not in self.known:
            p, n, i = shape()
            rgb = [int(colour[k:k + 2], 16) / 255 for k in (1, 3, 5)]
            linear = [round(c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4, 4) for c in rgb]
            self.materials.append({"name": "paint-" + colour[1:], "pbrMetallicRoughness": {
                "baseColorFactor": linear + [1.0], "metallicFactor": 0.0, "roughnessFactor": 0.9}})
            low = [min(v[k] for v in p) for k in range(3)]
            high = [max(v[k] for v in p) for k in range(3)]
            self.meshes.append({"name": name + colour, "primitives": [{"attributes": {
                "POSITION": self.accessor(struct.pack("<%df" % (len(p) * 3), *sum(p, [])), "VEC3", 5126, len(p), low,
                                          high),
                "NORMAL": self.accessor(struct.pack("<%df" % (len(n) * 3), *sum(n, [])), "VEC3", 5126, len(n))},
                "indices": self.accessor(struct.pack("<%dH" % len(i), *i), "SCALAR", 5123, len(i)),
                "material": len(self.materials) - 1}]})
            self.known[(name, colour)] = len(self.meshes) - 1
        return self.known[(name, colour)]

    def node(self, name, at, size=None, extras=None, mesh=None, rotation=None, children=None, root=True):
        n = {"name": name, "translation": [round(v, 4) for v in at]}
        if size:
            n["scale"] = [round(v, 4) for v in size]
        for key, value in (("mesh", mesh), ("extras", extras), ("rotation", rotation), ("children", children)):
            if value is not None:
                n[key] = value
        self.nodes.append(n)
        if root:
            self.roots.append(len(self.nodes) - 1)
        return len(self.nodes) - 1

    def write(self, path):
        out = {"asset": {"version": "2.0", "generator": "demo-navmesh/make_level.py"}, "scene": 0,
               "scenes": [{"nodes": self.roots}], "nodes": self.nodes, "meshes": self.meshes,
               "materials": self.materials, "accessors": self.accessors, "bufferViews": self.views,
               "buffers": [{"byteLength": len(self.data), "uri": "data:application/octet-stream;base64,"
                            + base64.b64encode(self.data).decode()}]}
        path.parent.mkdir(parents=True, exist_ok=True)
        with open(path, "w", newline="\n") as f:
            json.dump(out, f, indent=1)
            f.write("\n")


def cube():
    """A 1 m cube with corners of their own for each side."""
    positions, normals, indices = [], [], []
    for axis in range(3):
        for sign in (-1, 1):
            n = [0, 0, 0]
            n[axis] = sign
            u, v = [0, 0, 0], [0, 0, 0]
            u[(axis + 1) % 3] = 1
            v[(axis + 2) % 3] = sign
            first = len(positions)
            for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                positions.append([(n[i] + a * u[i] + b * v[i]) / 2 for i in range(3)])
                normals.append(n)
            indices += [first, first + 1, first + 2, first, first + 2, first + 3]
    return positions, normals, indices


def turned(profile, sides, centre=(0.0, 0.0)):
    """A solid of revolution around Y through (radius, height) points, lowest first, smooth."""
    p, n, i = [], [], []
    for k, (r, y) in enumerate(profile):
        r0, y0 = profile[max(0, k - 1)]
        r1, y1 = profile[min(len(profile) - 1, k + 1)]
        length = math.hypot(r1 - r0, y1 - y0) or 1.0
        out, up = (y1 - y0) / length, (r0 - r1) / length
        for s in range(sides):
            a = 2 * math.pi * s / sides
            p.append([centre[0] + r * math.sin(a), y, centre[1] + r * math.cos(a)])
            n.append([out * math.sin(a), up, out * math.cos(a)])
    for k in range(len(profile) - 1):
        for s in range(sides):
            a, b = k * sides + s, k * sides + (s + 1) % sides
            c, d = a + sides, b + sides
            i += [a, b, d, a, d, c]
    return p, n, i


def pawn():
    """A figure 1.7 m high with a nose that shows where it looks (+Z)."""
    p, n, i = turned([(0.0, 0.0), (0.33, 0.02), (0.36, 0.12), (0.2, 0.75), (0.17, 1.05), (0.24, 1.12), (0.31, 1.3),
                      (0.31, 1.45), (0.2, 1.63), (0.0, 1.7)], 12)
    cp, cn, ci = cube()
    first = len(p)
    p += [[v[0] * 0.14, 1.38 + v[1] * 0.14, 0.34 + v[2] * 0.24] for v in cp]
    return p, n + cn, i + [first + k for k in ci]


def disc():
    p, n, i = turned([(0.0, 0.0), (0.16, 0.0), (0.16, 0.05), (0.0, 0.07)], 10)
    return p, n, i


def write_models():
    for name, colour in (("player", "#ffc93c"), ("red", "#d8433b"), ("blue", "#3f7fe0"), ("green", "#49a35c")):
        g = Gltf()
        g.node("pawn", [0, 0, 0], mesh=g.mesh("pawn", colour, pawn))
        g.write(ASSETS / "models" / ("pawn-%s.gltf" % name))
    for name, colour in (("mark-way", "#f4f1de"), ("mark-corner", "#ff9f43")):
        g = Gltf()
        g.node("mark", [0, 0, 0], mesh=g.mesh("disc", colour, disc))
        g.write(ASSETS / "models" / (name + ".gltf"))
    g = Gltf()
    g.node("crate", [0, 0.5, 0], [1, 1, 1], mesh=g.mesh("cube", "#c98a45", cube))
    g.node("band", [0, 0.5, 0], [1.03, 0.16, 1.03], mesh=g.mesh("cube", "#8a5a2b", cube))
    g.write(ASSETS / "models" / "crate.gltf")


FLOOR, STONE, WALL, WOOD, RAMP, STEEP = "#7c9a5e", "#b9b2a3", "#8d8578", "#a9743f", "#cbb994", "#b5654a"
WATER, DEEP, DOOR, ROAD = "#5fb7c9", "#1f5673", "#d99a2b", "#6b6b70"

WALK = {"nav": "walk"}
BLOCK = {"nav": "block", "collider": "box"}


def write_tower():
    g = Gltf()

    def box(name, low, high, colour, extras=None):
        """From one corner to the other."""
        return g.node(name, [(a + b) / 2 for a, b in zip(low, high)], [b - a for a, b in zip(low, high)], extras,
                      g.mesh("cube", colour, cube))

    def ramp(name, x0, y0, x1, y1, z0, z1, colour, extras=WALK):
        """A slab 0.2 m thick whose upper side goes from (x0, y0) to (x1, y1)."""
        a = math.atan2(y1 - y0, x1 - x0)
        length = math.hypot(x1 - x0, y1 - y0)
        at = [(x0 + x1) / 2 + 0.1 * math.sin(a), (y0 + y1) / 2 - 0.1 * math.cos(a), (z0 + z1) / 2]
        g.node(name, at, [length, 0.2, z1 - z0], extras, g.mesh("cube", colour, cube),
               [0, 0, round(math.sin(a / 2), 6), round(math.cos(a / 2), 6)])

    def link(name, start, end, **extras):
        a = g.node(name + ".start", start, root=False)
        b = g.node(name + ".end", end, root=False)
        g.node(name, [0, 0, 0], extras={"navLink": True, **extras}, children=[a, b])

    def door(name, low, high):
        """A door that the game opens, and the ground under it as a place of its own on the mesh."""
        box("Door." + name, low, high, DOOR, {"nav": "ignore", "collider": "box"})
        out = [0.5 if b - a < 0.6 else 0.0 for a, b in zip(low, high)]
        box("Door.%s.ground" % name, [low[0] - out[0], -0.5, low[2] - out[2]],
            [high[0] + out[0], 0.6, high[2] + out[2]], DOOR, {"nav": "door", "hidden": True})

    box("Ground", [-50, -0.2, -50], [50, 0, 50], FLOOR, WALK)
    for name, low, high in (("North", [-50, 0, -50], [50, 2.5, -49]), ("South", [-50, 0, 49], [50, 1.2, 50]),
                            ("West", [-50, 0, -49], [-49, 2.5, 49]), ("East", [49, 0, -49], [50, 2.5, 49])):
        box("Edge." + name, low, high, WALL, BLOCK)

    # The courtyard: a doorway of 4 m in the west, one of 8 m in the east, a door in the south.
    h = 2.2
    box("Yard.floor", [-12, 0, -14], [12, 0.02, 8], STONE)
    box("Yard.north", [-12.5, 0, -14.5], [12.5, h, -14], WALL, BLOCK)
    box("Yard.west.1", [-12.5, 0, -14], [-12, h, -5], WALL, BLOCK)
    box("Yard.west.2", [-12.5, 0, -1], [-12, h, 8], WALL, BLOCK)
    box("Yard.east.1", [12, 0, -14], [12.5, h, -7], WALL, BLOCK)
    box("Yard.east.2", [12, 0, 1], [12.5, h, 8], WALL, BLOCK)
    box("Yard.south.1", [-12.5, 0, 8], [-1.5, h, 8.5], WALL, BLOCK)
    box("Yard.south.2", [1.5, 0, 8], [12.5, h, 8.5], WALL, BLOCK)
    door("yard", [-1.5, 0, 8], [1.5, h - 0.1, 8.5])
    for k, (x, z) in enumerate(((-5, -9), (5, -9), (-5, 3), (5, 3))):
        box("Yard.pillar.%d" % k, [x - 0.6, 0, z - 0.6], [x + 0.6, 2.8, z + 0.6], STONE, BLOCK)

    # The building: a hall with a stair to a floor over its northern half, and a parapet around it.
    h = 4.4
    box("House.floor", [-36, 0, -34], [-16, 0.02, -18], STONE)
    box("House.north", [-36.5, 0, -34.5], [-15.5, h, -34], WALL, BLOCK)
    box("House.west", [-36.5, 0, -34], [-36, h, -17.5], WALL, BLOCK)
    box("House.south.1", [-36, 0, -18], [-28, 1.4, -17.5], WALL, BLOCK)
    box("House.south.2", [-24, 0, -18], [-15.5, 1.4, -17.5], WALL, BLOCK)
    box("House.east.1", [-16, 0, -34], [-15.5, h, -23.5], WALL, BLOCK)
    box("House.east.2", [-16, 0, -20.5], [-15.5, 2.4, -18], WALL, BLOCK)
    door("house", [-16, 0, -23.5], [-15.5, 2.3, -20.5])
    box("Upper.floor", [-36, 3.2, -34], [-16, 3.4, -26], WOOD, WALK)
    box("Upper.landing", [-36, 3.2, -26], [-31, 3.4, -23], WOOD, WALK)
    box("Upper.rail.1", [-31, 3.4, -26.1], [-16, 4.2, -26], WOOD, BLOCK)
    box("Upper.rail.2", [-36, 3.4, -23.1], [-31, 4.2, -23], WOOD, BLOCK)
    steps = 12
    for k in range(steps):
        x = -31 + 0.7 * (steps - 1 - k)
        box("Stair.%02d" % k, [x, 0, -26], [x + 0.7, 3.4 * (k + 1) / (steps + 1), -23], WOOD, WALK)

    # The road, and the bridge over it: 15 degrees up from the west, 30 from the east.
    top = 4.0
    box("Road", [21, 0, -49], [27, 0.02, 49], ROAD)
    box("Bridge", [18, top - 0.2, 18], [30, top, 23], WOOD, WALK)
    ramp("Bridge.west", 18 - top / math.tan(math.radians(15)), 0, 18, top, 18, 23, RAMP)
    ramp("Bridge.east", 30 + top / math.tan(math.radians(30)), 0, 30, top, 18, 23, RAMP)
    for side, z in (("north", 18), ("south", 22.9)):
        box("Bridge.rail." + side, [18, top, z], [30, top + 0.6, z + 0.1], WOOD, BLOCK)

    # A ledge of 1 m to drop from, with a ramp up; one of 3 m with a slope of 40 degrees and no way up.
    box("Ledge.low", [32, 0, -8], [42, 1, 0], STONE, WALK)
    ramp("Ledge.low.ramp", 42 + 1 / math.tan(math.radians(15)), 0, 42, 1, -8, 0, RAMP)
    link("Ledge.low.drop", [33.2, 1, -4], [30.2, 0, -4], kind="drop", radius=0.8, id=1)
    box("Ledge.high", [34, 0, -36], [44, 3, -26], STONE, WALK)
    ramp("Ledge.high.slope", 34 - 3 / math.tan(math.radians(40)), 0, 34, 3, -36, -26, STEEP)

    # The tower: only a ladder goes up.
    box("Tower", [2, 0, -38], [10, 5, -30], STONE, BLOCK)
    box("Tower.top", [2, 5, -38], [10, 5.2, -30], WOOD, WALK)
    for side, low, high in (("north", [2, 5.2, -38], [10, 5.9, -37.8]), ("west", [2, 5.2, -37.8], [2.2, 5.9, -30]),
                            ("east", [9.8, 5.2, -37.8], [10, 5.9, -30])):
        box("Tower.rail." + side, low, high, WOOD, BLOCK)
    for k, x in enumerate((5.6, 6.35)):
        box("Ladder.side.%d" % k, [x, 0, -29.95], [x + 0.08, 6.1, -29.85], WOOD)
    for k in range(13):
        box("Ladder.rung.%02d" % k, [5.6, 0.35 + 0.4 * k, -29.95], [6.43, 0.42 + 0.4 * k, -29.87], WOOD)
    link("Ladder", [6, 0, -28.8], [6, 5.2, -31.4], kind="ladder", bothWays=True, radius=0.6, id=2)

    # A shallow pool, which is dear to walk through, and a deep one.
    box("Pool", [-34, -0.4, 14], [-20, 0.03, 26], WATER, {"nav": "water"})
    box("Pool.deep", [-40, -0.4, 32], [-18, 0.05, 44], DEEP, {"nav": "block"})
    g.write(ASSETS / "levels" / "tower.gltf")


if __name__ == "__main__":
    write_models()
    write_tower()

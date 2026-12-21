"""Writes tower.gltf, the level of NavLevelInputTest and NavBakeTest (F3-099): python make_tower.py"""

import base64
import json
import math
import os
import struct


def cube():
    """A 1 m cube with corners of their own for each side, as Blender exports it."""
    positions, normals, indices = [], [], []
    for axis in range(3):
        for sign in (-1, 1):
            n = [0, 0, 0]
            n[axis] = sign
            u = [0, 0, 0]
            u[(axis + 1) % 3] = 1
            v = [0, 0, 0]
            v[(axis + 2) % 3] = sign
            first = len(positions)
            for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                positions.append([(n[i] + a * u[i] + b * v[i]) / 2 for i in range(3)])
                normals.append(n)
            indices += [first, first + 1, first + 2, first, first + 2, first + 3]
    return positions, normals, indices


def sheet():
    """A 1 m square that faces up."""
    return ([[-.5, 0, -.5], [-.5, 0, .5], [.5, 0, .5], [.5, 0, -.5]], [[0, 1, 0]] * 4, [0, 1, 2, 0, 2, 3])


data = b""
views, accessors, meshes = [], [], []


def accessor(raw, kind, component, count, lowest=None, highest=None):
    global data
    views.append({"buffer": 0, "byteOffset": len(data), "byteLength": len(raw)})
    data += raw + b"\0" * (-len(raw) % 4)
    a = {"bufferView": len(views) - 1, "componentType": component, "count": count, "type": kind}
    if lowest is not None:
        a["min"], a["max"] = lowest, highest
    accessors.append(a)
    return len(accessors) - 1


for name, (p, n, i) in (("cube", cube()), ("sheet", sheet())):
    lowest = [min(v[k] for v in p) for k in range(3)]
    highest = [max(v[k] for v in p) for k in range(3)]
    meshes.append({"name": name, "primitives": [{"attributes": {
        "POSITION": accessor(struct.pack("<%df" % (len(p) * 3), *sum(p, [])), "VEC3", 5126, len(p), lowest, highest),
        "NORMAL": accessor(struct.pack("<%df" % (len(n) * 3), *sum(n, [])), "VEC3", 5126, len(n))},
        "indices": accessor(struct.pack("<%dH" % len(i), *i), "SCALAR", 5123, len(i))}]})

nodes, roots = [], []


def node(name, position, size=None, extras=None, mesh=0, rotation=None, children=None, root=True):
    n = {"name": name, "translation": position}
    if size:
        n["scale"] = size
        n["mesh"] = mesh
    if extras:
        n["extras"] = extras
    if rotation:
        n["rotation"] = rotation
    if children:
        n["children"] = children
    nodes.append(n)
    if root:
        roots.append(len(nodes) - 1)
    return len(nodes) - 1


def link(name, start, end, suffix="", **extras):
    a = node(name + ".start" + suffix, start, root=False)
    b = node(name + ".end" + suffix, end, root=False)
    node(name, [0, 0, 0], extras={"navLink": True, **extras}, children=[a, b])


BOX = {"collider": "box"}
node("Ground", [0, -0.1, 0], [40, 0.2, 40], BOX)
node("Tower", [-12, 1.5, -12], [12, 3, 12], BOX)                      # its top is a floor 3 m up
node("Ledge", [12, 2.9, -12], [10, 0.2, 10], BOX)                     # one can walk under it
turn = math.radians(20) / 2
length = 3 / math.sin(math.radians(20))
# a ramp up to the ledge along Z, its upper side from (12, 0, z) to (12, 3, -7)
node("Ramp", [12, 1.5 - 0.1 * math.cos(turn * 2), -7 + 1.5 / math.tan(turn * 2) - 0.1 * math.sin(turn * 2)],
     [3, 0.2, length], BOX, rotation=[math.sin(turn), 0, 0, math.cos(turn)])
node("Block", [-10, 1.5, 10], [5, 3, 5], {"nav": "block"})
node("Turned Block", [0, 2, 10], [4, 4, 4], {"nav": "block"}, rotation=[0, math.sin(math.pi / 8), 0,
                                                                       math.cos(math.pi / 8)])
node("Pool", [10, 0, 12], [6, 1, 6], {"nav": "water"})                # marks the ground inside it
node("Lawn", [2, 0.01, 0], [4, 1, 4], {"nav": "grass"}, mesh=1)       # a sheet: ground itself
node("Bush", [-4, 0.5, 0], [2, 1, 2], {"collider": "box", "nav": "ignore"})
node("Statue", [-8, 1, 0], [1, 2, 1])
node("Crate", [14, 0.5, 2], [1, 1, 1], {"prefab": "prefab.crate"})
link("Jump", [-5, 3, -12], [-4, 0, -12], kind="drop", id=1)
link("Hop", [7.6, 3, -12], [-7, 3, -14], suffix=".001", bothWays=1, radius=1.0, id=2)
link("Climb", [-12, 0, -5], [-12, 3, -7], suffix=".002", kind="ladder", bothWays=True, id=3)

out = {"asset": {"version": "2.0", "generator": "make_tower.py"}, "scene": 0, "scenes": [{"nodes": roots}],
       "nodes": nodes, "meshes": meshes, "accessors": accessors, "bufferViews": views,
       "buffers": [{"byteLength": len(data),
                    "uri": "data:application/octet-stream;base64," + base64.b64encode(data).decode()}]}
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "tower.gltf"), "w", newline="\n") as f:
    json.dump(out, f, indent=1)

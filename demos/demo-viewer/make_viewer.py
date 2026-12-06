"""demo-viewer (F3-022): writes the viewer room and the barrel as self-contained .gltf files (buffers as data URIs).

levels/viewer-room.gltf  two rooms joined by a doorway (24 x 16 m), pillars, a platform, lamp posts with point
                         lights, the sun, crate and barrel prefab nodes, a player spawn point, six waypoints and three
                         scorch points; custom properties as Blender exports them (glTF extras)
models/barrel.gltf       an octagonal barrel, 0.8 m wide and 1 m high

Shapes are a unit box (x, z -0.5..0.5, y 0..1) and a unit octagonal prism (radius 0.5, y 0..1), placed and scaled by
their node transforms.

Usage: python make_viewer.py <assets folder>
"""
import base64
import json
import math
import struct
import sys
from pathlib import Path

FLOAT = 5126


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
    # index: x * 4 + y * 2 + z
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


def material(name, color, rough=0.85):
    return {"name": name, "pbrMetallicRoughness": {"baseColorFactor": color + [1.0], "metallicFactor": 0.0,
                                                   "roughnessFactor": rough}}


def quat(yaw_deg=0.0, pitch_deg=0.0):
    """yaw about +Y applied after pitch about +X, as a glTF quaternion (x, y, z, w)."""
    hy, hp = math.radians(yaw_deg) / 2, math.radians(pitch_deg) / 2
    y = (0.0, math.sin(hy), 0.0, math.cos(hy))
    p = (math.sin(hp), 0.0, 0.0, math.cos(hp))
    x1, y1, z1, w1 = y
    x2, y2, z2, w2 = p
    return [w1 * x2 + x1 * w2 + y1 * z2 - z1 * y2, w1 * y2 - x1 * z2 + y1 * w2 + z1 * x2,
            w1 * z2 + x1 * y2 - y1 * x2 + z1 * w2, w1 * w2 - x1 * x2 - y1 * y2 - z1 * z2]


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

    def node(self, name, shape=None, mat=None, t=None, r=None, s=None, extras=None, children=None, ext=None):
        n = {"name": name}
        if shape is not None:
            n["mesh"] = self.mesh(shape, mat)
        for key, value in (("translation", t), ("rotation", r), ("scale", s), ("extras", extras),
                           ("children", children), ("extensions", ext)):
            if value is not None:
                n[key] = value
        self.nodes.append(n)
        return len(self.nodes) - 1

    def gltf(self, roots, lights=None):
        doc = {"asset": {"version": "2.0", "generator": "Ember3D demo-viewer make_viewer.py (" + self.generator + ")"},
               "scene": 0, "scenes": [{"nodes": roots}], "nodes": self.nodes, "meshes": self.meshes,
               "materials": self.materials,
               "buffers": [{"byteLength": len(self.data),
                            "uri": "data:application/octet-stream;base64," + base64.b64encode(self.data).decode()}],
               "bufferViews": self.views, "accessors": self.accessors}
        if lights:
            doc["extensionsUsed"] = ["KHR_lights_punctual"]
            doc["extensions"] = {"KHR_lights_punctual": {"lights": lights}}
        return doc


def room():
    mats = [material("floor", [0.5, 0.47, 0.43]), material("wall", [0.86, 0.76, 0.6]),
            material("inner", [0.78, 0.45, 0.34]), material("pillar", [0.56, 0.62, 0.74]),
            material("platform", [0.38, 0.42, 0.4]), material("pole", [0.22, 0.22, 0.26]),
            material("lamp", [1.0, 0.86, 0.5]), material("placeholder", [1.0, 0.0, 1.0])]
    FLOOR, WALL, INNER, PILLAR, PLATFORM, POLE, LAMP, PLACEHOLDER = range(8)
    d = Doc({"box": box(), "oct": octagon()}, mats, "viewer-room")
    edge = {"Outline.width": 2.5, "collider": "box"}
    roots = [
        d.node("floor", "box", FLOOR, t=[0, -0.21, 0], s=[24, 0.2, 16], extras={"collider": "box"}),
        d.node("wall-n", "box", WALL, t=[0, 0, -8], s=[24.5, 2.2, 0.5], extras=edge),
        d.node("wall-s", "box", WALL, t=[0, 0, 8], s=[24.5, 0.8, 0.5], extras=edge),   # low: the camera looks over
        d.node("wall-e", "box", WALL, t=[12, 0, 0], r=quat(90), s=[16, 2.2, 0.5], extras=edge),
        d.node("wall-w", "box", WALL, t=[-12, 0, 0], r=quat(90), s=[16, 2.2, 0.5], extras=edge),
        d.node("inner-n", "box", INNER, t=[0, 0, -4.75], r=quat(90), s=[6.5, 2.2, 0.4], extras=edge),
        d.node("inner-s", "box", INNER, t=[0, 0, 4.75], r=quat(90), s=[6.5, 2.2, 0.4], extras=edge),
        d.node("platform", "box", PLATFORM, t=[-10.5, 0, 0], s=[2, 0.4, 4], extras=edge),
    ]
    for i, (x, z) in enumerate([(-5, -6.5), (-5, 6.5), (5, -6.5), (5, 6.5)]):
        roots.append(d.node("pillar-%d" % (i + 1), "oct", PILLAR, t=[x, 0, z], r=quat(22.5), s=[0.9, 3, 0.9],
                            extras={"Outline.width": 2.5, "collider": "circle"}))
    crates = [(-6, 0, -1.2, 15), (-6.3, 0, 0.1, -10), (10.5, 0, 0.6, 0), (10.6, 0, 1.7, 20), (10.5, 1, 1.1, 40)]
    for i, (x, y, z, yaw) in enumerate(crates):
        roots.append(d.node("crate-%d" % (i + 1), "box", PLACEHOLDER, t=[x, y, z], r=quat(yaw),
                            extras={"prefab": "prefab.crate"}))
    barrels = [(-10.6, 5.6), (-9.8, 6.6), (3.0, 6.6), (3.9, 6.9), (10.6, -6.6)]
    for i, (x, z) in enumerate(barrels):
        roots.append(d.node("barrel-%d" % (i + 1), "oct", PLACEHOLDER, t=[x, 0, z], s=[0.8, 1, 0.8],
                            extras={"prefab": "prefab.barrel"}))
    lights = [{"name": "sun", "type": "directional", "color": [1.0, 0.95, 0.85], "intensity": 2.6}]
    for i, (x, z) in enumerate([(-6.5, 3.2), (6.5, -3.2), (-2.5, -6.8)]):
        lights.append({"name": "lamp-%d" % (i + 1), "type": "point", "color": [1.0, 0.72, 0.4], "intensity": 5.0,
                       "range": 7.0})
        pole = d.node("lamp-%d-pole" % (i + 1), "box", POLE, s=[0.14, 2.4, 0.14], extras={"Outline.width": 2})
        bulb = d.node("lamp-%d-bulb" % (i + 1), "oct", LAMP, t=[0, 2.4, 0], s=[0.35, 0.35, 0.35])
        glow = d.node("lamp-%d-light" % (i + 1), t=[0, 2.6, 0], ext={"KHR_lights_punctual": {"light": i + 1}})
        roots.append(d.node("lamp-%d" % (i + 1), t=[x, 0, z], children=[pole, bulb, glow]))
    roots.append(d.node("sun", r=quat(-35, -55), ext={"KHR_lights_punctual": {"light": 0}}))
    roots.append(d.node("spawn-player", t=[-8, 0, -6.5], extras={"spawn": "player"}))
    for i, (x, z) in enumerate([(-8, -5), (-8, 5), (-2, 0), (8, 5), (8, -5), (2, 0)]):
        roots.append(d.node("waypoint-%d" % (i + 1), t=[x, 0, z], extras={"spawn": "waypoint"}))
    for i, (x, z) in enumerate([(-3, -4), (4, 4), (-9, 2.5)]):
        roots.append(d.node("scorch-%d" % (i + 1), t=[x, 0, z], extras={"spawn": "scorch"}))
    return d.gltf(roots, lights)


def barrel():
    d = Doc({"oct": octagon(0.4)}, [material("barrel", [0.74, 0.26, 0.2])], "barrel")
    return d.gltf([d.node("barrel", "oct", 0)])


def write(path, doc):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc), encoding="utf-8")
    print("wrote", path)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    folder = Path(sys.argv[1])
    write(folder / "levels" / "viewer-room.gltf", room())
    write(folder / "models" / "barrel.gltf", barrel())

"""demo-physics (F3-062): writes the yard, a level whose bodies come from its meshes, and the table, a model of five
parts for the shape HULLS. For F3-063 also a wheel with paddles, which the works map turns.

yard.glb       uneven ground of 10 000 triangles (body = mesh), walls (box), a ramp (hull), a hidden gate zone
table.gltf     a top and four legs, each a node of its own
wheel.gltf     four paddles around the Z axis, each a node of its own
bodies.gltf    ember-physics' LevelBodiesTest level: each word on a turned, unevenly scaled block, and a small ground
joints.gltf    its JointLevelTest level: a door with an empty as its hinge, and a ferry on a path
hills.gltf     the drawn ground of "Hills" (F3-076), whose body is a height field made in code from the same heights

Usage: python make_yard.py demo <models folder>
       python make_yard.py test <folder>
"""
import base64
import json
import math
import struct
import sys
from pathlib import Path

FLOAT, SHORT = 5126, 5123


def quad(pos, nor, a, b, c, d):
    u = [b[i] - a[i] for i in range(3)]
    v = [c[i] - a[i] for i in range(3)]
    n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
    size = math.sqrt(sum(x * x for x in n))
    for p in (a, b, c, a, c, d):
        pos += p
        nor += [x / size for x in n]


def box(x0, y0, z0, x1, y1, z1):
    pos, nor = [], []
    quad(pos, nor, [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1])
    quad(pos, nor, [x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0])
    quad(pos, nor, [x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1])
    quad(pos, nor, [x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0])
    quad(pos, nor, [x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0])
    quad(pos, nor, [x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1])
    return pos, nor, None


def wedge():
    """A ramp 3 m wide and 5 m long, rising along -Z to 1.5 m."""
    pos, nor = [], []
    w, d, h = 1.5, 2.5, 1.5
    quad(pos, nor, [-w, 0, d], [w, 0, d], [w, h, -d], [-w, h, -d])
    quad(pos, nor, [w, 0, -d], [-w, 0, -d], [-w, h, -d], [w, h, -d])
    quad(pos, nor, [-w, 0, -d], [w, 0, -d], [w, 0, d], [-w, 0, d])
    for side, tri in ((1, [[w, 0, d], [w, 0, -d], [w, h, -d]]), (-1, [[-w, 0, -d], [-w, 0, d], [-w, h, -d]])):
        for p in tri:
            pos += p
            nor += [side, 0, 0]
    return pos, nor, None


def ground(cells, size, height):
    pos, nor, idx = [], [], []
    e = 0.01
    for i in range(cells + 1):
        for j in range(cells + 1):
            x, z = (i / cells - 0.5) * size, (j / cells - 0.5) * size
            n = [height(x - e, z) - height(x + e, z), 2 * e, height(x, z - e) - height(x, z + e)]
            s = math.sqrt(sum(k * k for k in n))
            pos += [x, height(x, z), z]
            nor += [k / s for k in n]
    for i in range(cells):
        for j in range(cells):
            a, r = i * (cells + 1) + j, cells + 1
            idx += [a, a + 1, a + r + 1, a, a + r + 1, a + r]
    return pos, nor, idx


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def yard_height(x, z):
    """Hills of up to 1 m, flat at the walls and in the middle, where the tables stand."""
    flat = smooth((math.hypot(x, z) - 4.5) / 3) * smooth((18.5 - max(abs(x), abs(z))) / 3)
    return flat * (0.55 + 0.6 * math.sin(x * 0.55) * math.cos(z * 0.45))


def hills_height(x, z):
    """The same as HillGround.height: bumps in the west, a slope of 2.5 m rising to the east."""
    slope = 2.5 * smooth((x - 1) / 10)
    bumps = 0.3 * math.sin(x * 0.8) * math.cos(z * 0.7) * (1 - smooth((x + 1) / 3))
    return slope + bumps


def test_height(x, z):
    return 0.35 * math.sin(x * 0.6) * math.cos(z * 0.5)


def turn(yaw, pitch=0.0):
    y, p = math.radians(yaw) / 2, math.radians(pitch) / 2
    return [math.cos(y) * math.sin(p), math.sin(y) * math.cos(p), -math.sin(y) * math.sin(p), math.cos(y) * math.cos(p)]


class File:
    def __init__(self):
        self.data = b""
        self.views, self.accessors, self.meshes, self.materials, self.nodes = [], [], [], [], []

    def accessor(self, values, kind, width, target):
        self.data += b"\0" * (-len(self.data) % 4)
        raw = struct.pack("<%d%s" % (len(values), "f" if kind == FLOAT else "H"), *values)
        self.views.append({"buffer": 0, "byteOffset": len(self.data), "byteLength": len(raw), "target": target})
        self.data += raw
        a = {"bufferView": len(self.views) - 1, "componentType": kind, "count": len(values) // width,
             "type": "VEC3" if width == 3 else "SCALAR"}
        if width == 3:
            packed = struct.unpack("<%df" % len(values), raw)
            a["min"] = [min(packed[i::3]) for i in range(3)]
            a["max"] = [max(packed[i::3]) for i in range(3)]
        self.accessors.append(a)
        return len(self.accessors) - 1

    def material(self, name, color):
        self.materials.append({"name": name, "pbrMetallicRoughness": {
            "baseColorFactor": color + [1.0], "metallicFactor": 0.0, "roughnessFactor": 0.9}})
        return len(self.materials) - 1

    def mesh(self, shape, material):
        pos, nor, idx = shape
        p = {"attributes": {"POSITION": self.accessor(pos, FLOAT, 3, 34962),
                            "NORMAL": self.accessor(nor, FLOAT, 3, 34962)}, "material": material}
        if idx:
            p["indices"] = self.accessor(idx, SHORT, 1, 34963)
        self.meshes.append({"primitives": [p]})
        return len(self.meshes) - 1

    def node(self, name, mesh=None, at=(0, 0, 0), rotation=None, scale=None, **extras):
        node = {"name": name, "translation": list(at)}
        if mesh is not None:
            node["mesh"] = mesh
        if rotation:
            node["rotation"] = rotation
        if scale:
            node["scale"] = scale
        if extras:
            node["extras"] = {k.replace("__", "."): v for k, v in extras.items()}
        self.nodes.append(node)
        return node

    def write(self, path):
        self.data += b"\0" * (-len(self.data) % 4)
        children = {c for n in self.nodes for c in n.get("children", [])}
        doc = {"asset": {"version": "2.0", "generator": "Ember3D demo-physics make_yard.py"}, "scene": 0,
               "scenes": [{"nodes": [i for i in range(len(self.nodes)) if i not in children]}], "nodes": self.nodes,
               "meshes": self.meshes, "materials": self.materials, "buffers": [{"byteLength": len(self.data)}],
               "bufferViews": self.views, "accessors": self.accessors}
        if path.suffix == ".glb":
            text = json.dumps(doc, separators=(",", ":")).encode()
            text += b" " * (-len(text) % 4)
            path.write_bytes(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(self.data))
                             + struct.pack("<I4s", len(text), b"JSON") + text
                             + struct.pack("<I4s", len(self.data), b"BIN\0") + self.data)
        else:
            doc["buffers"][0]["uri"] = "data:application/octet-stream;base64," + base64.b64encode(self.data).decode()
            path.write_text(json.dumps(doc, indent=1) + "\n", newline="\n")
        print(path, path.stat().st_size)


def yard():
    f = File()
    earth = f.material("earth", [0.36, 0.42, 0.26])
    stone = f.material("stone", [0.5, 0.48, 0.45])
    wood = f.material("ramp", [0.55, 0.4, 0.24])
    block = f.mesh(box(-0.5, 0, -0.5, 0.5, 1, 0.5), stone)
    f.node("ground", f.mesh(ground(71, 40, yard_height), earth), body="mesh", RigidBody__friction=0.8)
    for name, x, z, sx, sz in (("wall-n", 0, -19.75, 40, 0.5), ("wall-s", 0, 19.75, 40, 0.5),
                               ("wall-w", -19.75, 0, 0.5, 39), ("wall-e", 19.75, 0, 0.5, 39)):
        f.node(name, block, (x, -0.2, z), None, [sx, 1.6, sz], body="box")
    f.node("ramp", f.mesh(wedge(), wood), (6, -0.05, 0), turn(90), None, body="hull", RigidBody__friction=0.3)
    f.node("gate-l", block, (-5.2, -0.1, 0), None, [0.4, 2.2, 0.4], body="box")
    f.node("gate-r", block, (-5.2, -0.1, 2.4), None, [0.4, 2.2, 0.4], body="box")
    f.node("gate", block, (-5.2, 0, 1.2), None, [0.4, 2, 2], hidden=True, body="box", RigidBody__trigger=True)
    return f


def hills():
    f = File()
    grass = f.material("grass", [0.34, 0.5, 0.26])
    f.node("ground", f.mesh(ground(64, 32, hills_height), grass))
    return f


def table():
    f = File()
    wood = f.material("table", [0.6, 0.42, 0.25])
    f.node("top", f.mesh(box(-0.7, -0.04, -0.5, 0.7, 0.04, 0.5), wood), (0, 0.76, 0))
    leg = f.mesh(box(-0.04, 0, -0.04, 0.04, 0.72, 0.04), wood)
    for i, (x, z) in enumerate(((-0.62, -0.42), (0.62, -0.42), (0.62, 0.42), (-0.62, 0.42))):
        f.node("leg-%d" % (i + 1), leg, (x, 0, z))
    return f


def bodies():
    f = File()
    grey = f.material("grey", [0.5, 0.5, 0.5])
    block = f.mesh(box(-0.5, 0, -0.5, 0.5, 1, 0.5), grey)
    f.node("ground", f.mesh(ground(48, 24, test_height), grey), (0, -10, 0), body="mesh")
    for i, word in enumerate(("box", "sphere", "capsule", "hull", "hulls", "mesh")):
        f.node("as-" + word, block, (i * 10, 5, 0), turn(30, 20), [1, 2, 3], body=word)
    f.nodes[-1]["children"] = [len(f.nodes)]
    f.node("child", block, (0, 4, 0))
    f.node("door", block, (0, 0, 40), None, [2, 2, 2], hidden=True, body="box", RigidBody__trigger=True)
    f.node("loose", block, (0, 0, 60), body="hull", RigidBody__type="DYNAMIC", RigidBody__mass=7)
    f.node("marker", None, (0, 0, 80), body="sphere")
    return f


def wheel():
    f = File()
    wood = f.material("wheel", [0.45, 0.3, 0.2])
    paddle = f.mesh(box(0.1, -0.06, -0.6, 1.7, 0.06, 0.6), wood)
    for i in range(4):
        a = math.radians(i * 90) / 2
        f.node("paddle-%d" % (i + 1), paddle, (0, 0, 0), [0, 0, math.sin(a), math.cos(a)])
    f.node("hub", f.mesh(box(-0.18, -0.18, -0.65, 0.18, 0.18, 0.65), wood))
    return f


def joints():
    f = File()
    grey = f.material("grey", [0.6, 0.6, 0.6])
    f.node("post", f.mesh(box(-0.1, 0, -0.1, 0.1, 2, 0.1), grey), (-0.6, 0, 0), body="box")
    f.node("door", f.mesh(box(-0.5, 0, -0.05, 0.5, 2, 0.05), grey), (0, 0, 0), body="box",
           RigidBody__type="DYNAMIC", RigidBody__mass=40, RigidBody__gravityScale=0)
    f.node("door.hinge", None, (-0.5, 1, 0), Joint__type="HINGE", Joint__body="door", Joint__to="post",
           Joint__min=-100, Joint__max=100)
    f.node("ferry", f.mesh(box(-1, -0.1, -1, 1, 0.1, 1), grey), (4, 0, 0), body="box", RigidBody__type="KINEMATIC",
           PathMover__path="way", PathMover__mode="ONCE")
    f.node("way-2", None, (4, 2, 4), PathPoint__path="way", PathPoint__order=2)
    f.node("way-1", None, (4, 0, 4), PathPoint__path="way", PathPoint__order=1)
    return f


if __name__ == "__main__":
    out = Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    if sys.argv[1] == "demo":
        yard().write(out / "yard.glb")
        table().write(out / "table.gltf")
        wheel().write(out / "wheel.gltf")
        hills().write(out / "hills.gltf")
    else:
        bodies().write(out / "bodies.gltf")
        joints().write(out / "joints.gltf")
        table().write(out / "table.gltf")

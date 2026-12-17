"""Writes small glTF models and levels without Blender, for the scripts beside this file (F3-070).

All surfaces that do not glow share one material: their colours are the pixels of a small palette picture. So a mesh of
many colours is one draw, which is what a phone needs.
"""
import base64
import json
import math
import struct
import zlib
from pathlib import Path

FLOAT = 5126
VERTICES = 34962
MATERIAL = "material.matte"      # how every surface is lit: no rim light, which would whiten flat ground


PALETTE_SIZE = 32                # colours a file can have
NEAREST, CLAMP = 9728, 33071


def _png(colors):
    """A picture of one row with these linear colours, as sRGB."""
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    row = bytes(min(255, round(255 * c ** (1 / 2.2))) for color in colors for c in color)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(colors), 1, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"\0" + row)) + chunk(b"IEND", b""))


def _subtract(a, b):
    return [a[i] - b[i] for i in range(3)]


def polygon(points):
    """A flat polygon with its corners counter-clockwise, as (positions, normals)."""
    u, v = _subtract(points[1], points[0]), _subtract(points[2], points[0])
    normal = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
    size = math.sqrt(sum(n * n for n in normal)) or 1.0
    positions, normals = [], []
    for i in range(1, len(points) - 1):
        for p in (points[0], points[i], points[i + 1]):
            positions += p
            normals += [n / size for n in normal]
    return positions, normals


def join(*shapes):
    positions, normals = [], []
    for p, n in shapes:
        positions += p
        normals += n
    return positions, normals


def box(x0, y0, z0, x1, y1, z1):
    return join(
        polygon([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]]),
        polygon([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]]),
        polygon([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]]),
        polygon([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]]),
        polygon([[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]]),
        polygon([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]]))


def cone(x, z, bottom, top, radius, sides=8, top_radius=0.0):
    """An upright cone, or a column with a top_radius, without its floor."""
    def ring(y, r):
        return [[x + r * math.sin(2 * math.pi * i / sides), y, z + r * math.cos(2 * math.pi * i / sides)]
                for i in range(sides + 1)]
    low, high = ring(bottom, radius), ring(top, top_radius)
    faces = []
    for i in range(sides):
        corners = [low[i], low[i + 1], high[i + 1], high[i]] if top_radius else [low[i], low[i + 1], [x, top, z]]
        faces.append(polygon(corners))
    if top_radius:
        faces.append(polygon(high[:sides]))
    return join(*faces)


def turn_z(degrees):
    half = math.radians(degrees) / 2
    return [0, 0, math.sin(half), math.cos(half)]


class GltfFile:
    """Collects materials, meshes and nodes, and writes them as .gltf (data inside) or .glb."""

    def __init__(self):
        self._data = b""
        self._views, self._accessors, self._meshes, self._materials, self._nodes = [], [], [], [], []
        self._palette = []

    def material(self, name, color, emissive=None, asset=None):
        """A surface for mesh(): a colour of the palette, or a material of its own if it glows or names an asset."""
        if not emissive and not asset:
            if color not in self._palette:
                self._palette.append(color)
            return {"pixel": self._palette.index(color)}
        self._materials.append({"name": name, "pbrMetallicRoughness": {
            "baseColorFactor": list(color) + [1.0], "metallicFactor": 0.0, "roughnessFactor": 0.9},
            "emissiveFactor": list(emissive or (0, 0, 0)), "extras": {"ember": {"material": asset or MATERIAL}}})
        return {"own": len(self._materials) - 1}

    def mesh(self, *parts):
        """One mesh of (shape, material) pairs; all colours of the palette become one draw."""
        primitives = []
        plain_positions, plain_normals, plain_uvs = [], [], []
        for (positions, normals), material in parts:
            if "own" in material:
                primitives.append({"attributes": {"POSITION": self._accessor(positions),
                                                  "NORMAL": self._accessor(normals)},
                                   "material": material["own"]})
            else:
                plain_positions += positions
                plain_normals += normals
                plain_uvs += [(material["pixel"] + 0.5) / PALETTE_SIZE, 0.5] * (len(positions) // 3)
        if plain_positions:
            primitives.insert(0, {"attributes": {"POSITION": self._accessor(plain_positions),
                                                 "NORMAL": self._accessor(plain_normals),
                                                 "TEXCOORD_0": self._accessor(plain_uvs, 2)},
                                  "material": "palette"})
        self._meshes.append({"primitives": primitives})
        return len(self._meshes) - 1

    def node(self, name, mesh=None, at=(0, 0, 0), rotation=None, scale=None, **properties):
        """Adds a node. A property's double underscore is a point: RigidBody__layer is RigidBody.layer."""
        node = {"name": name, "translation": [round(v, 4) for v in at]}
        if mesh is not None:
            node["mesh"] = mesh
        if rotation:
            node["rotation"] = rotation
        if scale:
            node["scale"] = [round(v, 4) for v in scale]
        if properties:
            node["extras"] = {key.replace("__", "."): value for key, value in properties.items()}
        self._nodes.append(node)

    def _view(self, raw, **keys):
        self._data += b"\0" * (-len(self._data) % 4)
        self._views.append({"buffer": 0, "byteOffset": len(self._data), "byteLength": len(raw), **keys})
        self._data += raw
        return len(self._views) - 1

    def _accessor(self, values, width=3):
        raw = struct.pack("<%df" % len(values), *values)
        stored = struct.unpack("<%df" % len(values), raw)
        self._accessors.append({
            "bufferView": self._view(raw, target=VERTICES), "componentType": FLOAT, "count": len(values) // width,
            "type": "VEC%d" % width,
            "min": [min(stored[i::width]) for i in range(width)],
            "max": [max(stored[i::width]) for i in range(width)]})
        return len(self._accessors) - 1

    def _add_palette(self, document):
        """Writes the palette's picture and gives its material to all meshes that wait for it."""
        picture = _png(self._palette + [(0, 0, 0)] * (PALETTE_SIZE - len(self._palette)))
        document["images"] = [{"name": "palette", "mimeType": "image/png", "bufferView": self._view(picture)}]
        document["samplers"] = [{"magFilter": NEAREST, "minFilter": NEAREST, "wrapS": CLAMP, "wrapT": CLAMP}]
        document["textures"] = [{"source": 0, "sampler": 0}]
        self._materials.append({"name": "palette", "pbrMetallicRoughness": {
            "baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 0.9},
            "extras": {"ember": {"material": MATERIAL}}})
        for mesh in self._meshes:
            for primitive in mesh["primitives"]:
                if primitive["material"] == "palette":
                    primitive["material"] = len(self._materials) - 1

    def write(self, path):
        path = Path(path)
        document = {
            "asset": {"version": "2.0", "generator": "Ember3D platformer-common"}, "scene": 0,
            "scenes": [{"nodes": list(range(len(self._nodes)))}], "nodes": self._nodes, "meshes": self._meshes,
            "materials": self._materials, "bufferViews": self._views, "accessors": self._accessors}
        self._add_palette(document)
        self._data += b"\0" * (-len(self._data) % 4)
        document["buffers"] = [{"byteLength": len(self._data)}]
        if path.suffix == ".glb":
            text = json.dumps(document, separators=(",", ":")).encode()
            text += b" " * (-len(text) % 4)
            path.write_bytes(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(self._data))
                             + struct.pack("<I4s", len(text), b"JSON") + text
                             + struct.pack("<I4s", len(self._data), b"BIN\0") + self._data)
        else:
            document["buffers"][0]["uri"] = ("data:application/octet-stream;base64,"
                                             + base64.b64encode(self._data).decode())
            path.write_text(json.dumps(document, separators=(",", ":")) + "\n", newline="\n")
        print(path.name, path.stat().st_size)

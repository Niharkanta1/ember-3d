"""Writes the spike's models (throwaway): four area slots (a 65 x 65 grid over 32 x 32 m whose heights and colours are
filled in while playing), three grass slots per area slot (blades filled in while playing), four low-poly jungle trees
and a water square. Run: python make_models.py"""
import base64, json, math, struct, zlib
from pathlib import Path

N, SIZE = 65, 32.0
PALETTE = [(0.36, 0.62, 0.30), (0.50, 0.70, 0.34), (0.62, 0.58, 0.40), (0.55, 0.52, 0.48),
           (0.38, 0.35, 0.33), (0.85, 0.75, 0.52), (0.92, 0.93, 0.95), (0.30, 0.50, 0.70)]
TUFTS, BLADES = 3000, 5
OUT = Path(__file__).parent / "core" / "assets" / "models"


def png(colors):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    row = bytes(min(255, round(255 * c ** (1 / 2.2))) for color in colors for c in color)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(colors), 1, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"\0" + row)) + chunk(b"IEND", b""))


def gltf(name, primitives, materials, images=None):
    """primitives: list of (attributes {name: (floats, type)}, indices, material index)."""
    data, views, accessors, prims = b"", [], [], []
    sizes = {"VEC2": 2, "VEC3": 3, "VEC4": 4}
    for attributes, indices, material in primitives:
        p = {"attributes": {}, "material": material}
        for key, (values, kind) in attributes.items():
            blob = struct.pack(f"<{len(values)}f", *values)
            views.append({"buffer": 0, "byteOffset": len(data), "byteLength": len(blob), "target": 34962})
            acc = {"bufferView": len(views) - 1, "componentType": 5126, "count": len(values) // sizes[kind],
                   "type": kind}
            if key == "POSITION":
                acc["min"] = [min(values[i::3]) for i in range(3)]
                acc["max"] = [max(values[i::3]) for i in range(3)]
            accessors.append(acc)
            p["attributes"][key] = len(accessors) - 1
            data += blob
        blob = struct.pack(f"<{len(indices)}H", *indices)
        blob += b"\0" * (-len(blob) % 4)
        views.append({"buffer": 0, "byteOffset": len(data), "byteLength": len(blob), "target": 34963})
        accessors.append({"bufferView": len(views) - 1, "componentType": 5123, "count": len(indices),
                          "type": "SCALAR"})
        p["indices"] = len(accessors) - 1
        data += blob
        prims.append(p)
    doc = {"asset": {"version": "2.0", "generator": "spike S3-11"}, "scene": 0, "scenes": [{"nodes": [0]}],
           "nodes": [{"name": name, "mesh": 0}], "meshes": [{"primitives": prims}], "materials": materials,
           "buffers": [{"byteLength": len(data),
                        "uri": "data:application/octet-stream;base64," + base64.b64encode(data).decode()}],
           "bufferViews": views, "accessors": accessors}
    if images:
        doc.update(images)
    return doc


def area():
    pos, nor, uv, idx = [], [], [], []
    for j in range(N):
        for i in range(N):
            # Two points far up and down, so the bounds hold any height the spike writes.
            y = -4.0 if (i, j) == (0, 0) else 16.0 if (i, j) == (N - 1, N - 1) else 0.0
            pos += [i * SIZE / (N - 1), y, j * SIZE / (N - 1)]
            nor += [0.0, 1.0, 0.0]
            uv += [0.5 / len(PALETTE), 0.5]
    for j in range(N - 1):
        for i in range(N - 1):
            a, b, c, d = j * N + i, j * N + i + 1, (j + 1) * N + i, (j + 1) * N + i + 1
            idx += [a, c, b, b, c, d]
    images = {"textures": [{"source": 0, "sampler": 0}],
              "samplers": [{"magFilter": 9728, "minFilter": 9728, "wrapS": 33071, "wrapT": 33071}],
              "images": [{"uri": "data:image/png;base64," + base64.b64encode(png(PALETTE)).decode()}]}
    return gltf("area", [({"POSITION": (pos, "VEC3"), "NORMAL": (nor, "VEC3"), "TEXCOORD_0": (uv, "VEC2")}, idx, 0)],
                [{"name": "ground", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0,
                                                             "roughnessFactor": 1}}], images)


def grass():
    """TUFTS tufts of BLADES blades, three points each, all at the origin until the spike places them. TEXCOORD_0.y is
    the sway weight (0 at the root, 1 at the tip); COLOR_0 is written by the spike."""
    count = TUFTS * BLADES * 3
    pos = [0.0] * (count * 3)
    pos[0:3], pos[3:6] = [0.0, -4.0, 0.0], [SIZE, 16.0, SIZE]   # bounds for any place the spike writes
    nor = [0.0, 1.0, 0.0] * count
    col = [0.4, 0.7, 0.3, 1.0] * count
    uv = [0.0, 0.0, 0.0, 0.0, 0.0, 1.0] * (TUFTS * BLADES)
    return gltf("grass", [({"POSITION": (pos, "VEC3"), "NORMAL": (nor, "VEC3"), "COLOR_0": (col, "VEC4"),
                            "TEXCOORD_0": (uv, "VEC2")}, list(range(count)), 0)],
                [{"name": "grass", "doubleSided": True,
                  "pbrMetallicRoughness": {"baseColorFactor": [1, 1, 1, 1], "metallicFactor": 0,
                                           "roughnessFactor": 1}}])


class Part:
    def __init__(self):
        self.pos, self.nor, self.idx = [], [], []

    def vertex(self, p, n):
        self.pos += p
        length = math.sqrt(sum(c * c for c in n)) or 1.0
        self.nor += [c / length for c in n]
        return len(self.pos) // 3 - 1

    def trunk(self, radius, height, lean=0.0, sides=6):
        base = len(self.pos) // 3
        for k in range(sides):
            a = 2 * math.pi * k / sides
            c, s = math.cos(a), math.sin(a)
            self.vertex([radius * c, 0.0, radius * s], [c, 0, s])
            self.vertex([0.6 * radius * c + lean, height, 0.6 * radius * s], [c, 0, s])
        for k in range(sides):
            a, b = base + 2 * k, base + 2 * ((k + 1) % sides)
            self.idx += [a, a + 1, b, b, a + 1, b + 1]

    def blob(self, centre, radius, squash=1.0, rings=4, segments=7):
        base = len(self.pos) // 3
        for r in range(rings + 1):
            t = math.pi * r / rings
            for k in range(segments):
                a = 2 * math.pi * k / segments + (0.3 if r % 2 else 0.0)
                n = [math.sin(t) * math.cos(a), math.cos(t), math.sin(t) * math.sin(a)]
                self.vertex([centre[0] + radius * n[0], centre[1] + radius * squash * n[1],
                             centre[2] + radius * n[2]], n)
        for r in range(rings):
            for k in range(segments):
                a, b = base + r * segments + k, base + r * segments + (k + 1) % segments
                c, d = a + segments, b + segments
                self.idx += [a, b, c, b, d, c]

    def leaves(self, top, count, length, droop):
        for k in range(count):
            a = 2 * math.pi * k / count
            c, s = math.cos(a), math.sin(a)
            w = 0.35
            p0 = self.vertex([top[0], top[1], top[2]], [0, 1, 0])
            p1 = self.vertex([top[0] + length * 0.5 * c - w * s, top[1] + 0.25, top[2] + length * 0.5 * s + w * c],
                             [0, 1, 0])
            p2 = self.vertex([top[0] + length * 0.5 * c + w * s, top[1] + 0.25, top[2] + length * 0.5 * s - w * c],
                             [0, 1, 0])
            p3 = self.vertex([top[0] + length * c, top[1] - droop, top[2] + length * s], [0, 1, 0])
            self.idx += [p0, p1, p2, p1, p3, p2]


def tree(kind):
    wood, leaf = Part(), Part()
    if kind == "broadleaf":
        wood.trunk(0.18, 2.6)
        leaf.blob([0.0, 3.0, 0.0], 1.3, 0.85)
        leaf.blob([0.45, 3.8, 0.2], 0.9)
        leaf.blob([-0.5, 3.5, -0.3], 0.8)
    elif kind == "palm":
        wood.trunk(0.14, 4.6, lean=0.5)
        leaf.leaves([0.5, 4.6, 0.0], 7, 2.2, 0.9)
    elif kind == "canopy":
        wood.trunk(0.26, 5.6)
        leaf.blob([0.0, 6.0, 0.0], 2.4, 0.45)
        leaf.blob([0.6, 6.6, 0.3], 1.4, 0.5)
    else:   # bush: leaves only
        leaf.blob([0.0, 0.45, 0.0], 0.75, 0.7)
        leaf.blob([0.55, 0.35, 0.2], 0.5, 0.8)
    colours = {"broadleaf": [0.24, 0.52, 0.22, 1], "palm": [0.40, 0.62, 0.24, 1], "canopy": [0.16, 0.40, 0.20, 1],
               "bush": [0.30, 0.56, 0.26, 1]}
    materials = [{"name": f"leaves-{kind}", "doubleSided": kind == "palm",
                  "pbrMetallicRoughness": {"baseColorFactor": colours[kind], "metallicFactor": 0,
                                           "roughnessFactor": 1}}]
    prims = [({"POSITION": (leaf.pos, "VEC3"), "NORMAL": (leaf.nor, "VEC3")}, leaf.idx, 0)]
    if wood.pos:
        materials.append({"name": "bark", "pbrMetallicRoughness": {"baseColorFactor": [0.42, 0.30, 0.20, 1],
                                                                    "metallicFactor": 0, "roughnessFactor": 1}})
        prims.append(({"POSITION": (wood.pos, "VEC3"), "NORMAL": (wood.nor, "VEC3")}, wood.idx, 1))
    return gltf(kind, prims, materials)


def water():
    pos = [0, 0, 0, SIZE, 0, 0, 0, 0, SIZE, SIZE, 0, SIZE]
    return gltf("water", [({"POSITION": ([float(v) for v in pos], "VEC3"), "NORMAL": ([0.0, 1.0, 0.0] * 4, "VEC3"),
                            "TEXCOORD_0": ([0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0], "VEC2")},
                           [0, 2, 1, 1, 2, 3], 0)],
                [{"name": "water", "pbrMetallicRoughness": {"baseColorFactor": [1, 1, 1, 1], "metallicFactor": 0,
                                                            "roughnessFactor": 1}}])


def write(name, doc):
    (OUT / f"{name}.gltf").write_text(json.dumps(doc, separators=(",", ":")), encoding="utf-8")


for slot in range(4):
    write(f"area-{slot}", area())
    for k in range(3):
        write(f"grass-{slot}-{k}", grass())
for kind in ("broadleaf", "palm", "canopy", "bush"):
    write(f"tree-{kind}", tree(kind))
write("water", water())

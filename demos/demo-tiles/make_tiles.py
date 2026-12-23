"""Makes the tile pieces, the house and the city of the tiles demo (F3-109). Run it in this folder: python make_tiles.py

The pieces are boxes with colours in their corners. At turn 0 a wall runs along X with its front to +Z, and the stairs
begin in their cell and go up towards -Z, over two cells and one storey.
"""
import base64
import json
import os
import struct

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "core", "assets")
STONE = (0.62, 0.60, 0.56)
DARK = (0.42, 0.41, 0.40)
PLASTER = (0.80, 0.70, 0.55)
WOOD = (0.48, 0.32, 0.19)
GRASS = (0.38, 0.54, 0.27)
LEAF = (0.46, 0.63, 0.31)
GOLD = (0.90, 0.70, 0.22)
CELL = 2.0
STOREY = 3.0


def text(path, content):
    path = os.path.join(ASSETS, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(content)


def model(name, boxes, faces=()):
    """Boxes of (low corner, high corner, colour), and flat faces of (corners against the clock, colour)."""
    pos, nor, col, idx = [], [], [], []
    for low, high, colour in boxes:
        for axis in range(3):
            for side in (0, 1):
                normal = [0.0, 0.0, 0.0]
                normal[axis] = 1.0 if side else -1.0
                u, v = (axis + 1) % 3, (axis + 2) % 3
                first = len(pos)
                for a, b in ((0, 0), (1, 0), (1, 1), (0, 1)):
                    p = [0.0, 0.0, 0.0]
                    p[axis] = (low, high)[side][axis]
                    p[u] = (low, high)[a][u]
                    p[v] = (low, high)[b][v]
                    pos.append(p)
                    nor.append(normal)
                    col.append(list(colour) + [1.0])
                quad = (0, 1, 2, 0, 2, 3) if side else (0, 2, 1, 0, 3, 2)
                idx += [first + i for i in quad]
    for corners, colour in faces:
        (ax, ay, az), (bx, by, bz), (cx, cy, cz) = corners[:3]
        ux, uy, uz, vx, vy, vz = bx - ax, by - ay, bz - az, cx - ax, cy - ay, cz - az
        normal = [uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx]
        length = sum(v * v for v in normal) ** .5
        first = len(pos)
        for p in corners:
            pos.append(list(p))
            nor.append([v / length for v in normal])
            col.append(list(colour) + [1.0])
        idx += [first + i for k in range(1, len(corners) - 1) for i in (0, k, k + 1)]
    n = len(pos)
    data = b"".join(struct.pack("<3f", *p) for p in pos) + b"".join(struct.pack("<3f", *p) for p in nor)
    data += b"".join(struct.pack("<4f", *c) for c in col) + b"".join(struct.pack("<H", i) for i in idx)
    views = [(0, 12 * n), (12 * n, 12 * n), (24 * n, 16 * n), (40 * n, 2 * len(idx))]
    gltf = {
        "asset": {"version": "2.0", "generator": "make_tiles.py"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": name, "mesh": 0}],
        "materials": [{"name": "tiles", "pbrMetallicRoughness": {"metallicFactor": 0, "roughnessFactor": 1}}],
        "meshes": [{"name": name, "primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "COLOR_0": 2},
                                                  "indices": 3, "material": 0}]}],
        "accessors": [
            {"bufferView": 0, "componentType": 5126, "count": n, "type": "VEC3",
             "min": [min(p[i] for p in pos) for i in range(3)], "max": [max(p[i] for p in pos) for i in range(3)]},
            {"bufferView": 1, "componentType": 5126, "count": n, "type": "VEC3"},
            {"bufferView": 2, "componentType": 5126, "count": n, "type": "VEC4"},
            {"bufferView": 3, "componentType": 5123, "count": len(idx), "type": "SCALAR"}],
        "bufferViews": [{"buffer": 0, "byteOffset": o, "byteLength": s, "target": 34963 if i == 3 else 34962}
                        for i, (o, s) in enumerate(views)],
        "buffers": [{"byteLength": len(data),
                     "uri": "data:application/octet-stream;base64," + base64.b64encode(data).decode("ascii")}],
    }
    text("models/%s.gltf" % name, json.dumps(gltf, separators=(",", ":")) + "\n")


def pieces():
    model("floor", [((-1, -.2, -1), (1, -.02, 1), DARK), ((-.97, -.1, -.97), (.97, 0, .97), STONE)])
    model("floor-cracked", [((-1, -.2, -1), (1, -.02, 1), DARK), ((-.97, -.1, -.97), (.1, 0, .97), STONE),
                            ((.16, -.1, -.97), (.97, 0, .2), STONE), ((.16, -.1, .26), (.97, 0, .97), STONE)])
    model("grass", [((-1, -.2, -1), (1, 0, 1), GRASS)])
    model("grass-tuft", [((-1, -.2, -1), (1, 0, 1), GRASS), ((-.3, 0, -.2), (-.1, .12, 0), LEAF),
                         ((.2, 0, .4), (.35, .16, .55), LEAF)])
    model("wall", [((-1, 0, -.1), (1, .3, .1), DARK), ((-1, .3, -.08), (1, 2.8, .08), PLASTER),
                   ((-1, 2.8, -.1), (1, 3, .1), DARK)])
    model("post", [((-.16, 0, -.16), (.16, 3, .16), WOOD)])
    model("door", [((-1, 0, -.1), (-.8, 3, .1), WOOD), ((.8, 0, -.1), (1, 3, .1), WOOD),
                   ((-.8, 2.3, -.1), (.8, 3, .1), PLASTER)])
    model("window", [((-1, 0, -.1), (1, .9, .1), PLASTER), ((-1, .9, -.1), (-.5, 2.1, .1), PLASTER),
                     ((.5, .9, -.1), (1, 2.1, .1), PLASTER), ((-1, 2.1, -.1), (1, 3, .1), PLASTER)])
    steps = 12
    deep = 2 * CELL / steps
    model("stairs", [((-.95, 0, 1 - (i + 1) * deep), (.95, (i + 1) * STOREY / steps, 1 - i * deep),
                      WOOD if i % 2 else STONE) for i in range(steps)])
    model("rock", [((-1, 0, -1), (1, 2.9, 1), DARK), ((-.85, 2.9, -.85), (.85, 3, .85), STONE)])
    model("pawn-player", [((-.3, .1, -.2), (.3, 1.2, .2), (.20, .45, .80)), ((-.2, 1.2, -.2), (.2, 1.6, .2),
                          (.90, .75, .62)), ((-.12, 1.35, .2), (.12, 1.45, .28), (.15, .15, .2))])
    model("pawn-guard", [((-.3, .1, -.2), (.3, 1.2, .2), (.75, .22, .18)), ((-.2, 1.2, -.2), (.2, 1.6, .2),
                         (.90, .75, .62)), ((-.12, 1.35, .2), (.12, 1.45, .28), (.15, .15, .2))])
    model("gate", [((x, 0, -.05), (x + .12, 2.3, .05), DARK) for x in (-.74, -.38, -.02, .34, .66)]
          + [((-.8, y, -.07), (.8, y + .14, .07), WOOD) for y in (.4, 1.7)])
    model("key", [((-.05, .5, -.05), (.05, 1.1, .05), GOLD), ((-.2, 1.1, -.05), (.2, 1.5, .05), GOLD),
                  ((.05, .55, -.05), (.25, .65, .05), GOLD)])
    model("chest", [((-.5, 0, -.35), (.5, .45, .35), WOOD), ((-.52, .45, -.37), (.52, .7, .37), GOLD)])
    model("barrel", [((-.32, 0, -.32), (.32, .9, .32), WOOD), ((-.35, .2, -.35), (.35, .3, .35), DARK),
                     ((-.35, .6, -.35), (.35, .7, .35), DARK)])
    model("pillar", [((-.4, 0, -.4), (.4, .3, .4), DARK), ((-.28, .3, -.28), (.28, 2.7, .28), STONE),
                     ((-.4, 2.7, -.4), (.4, 3, .4), DARK)])
    model("mark", [((-.07, -.07, -.07), (.07, .07, .07), (1.0, .85, .2))])


def rows(list_of_rows):
    return "[\n" + ",\n".join('      "%s"' % row for row in list_of_rows) + "\n    ]"


def tilemap(name, storeys):
    out = '{ "version": 1, "set": "tileset.stone",\n  "groups": { "f": "floor", "g": "grass", "s": "stairs", ' \
          '"w": "wall", "r": "rock" },\n  "storeys": [\n'
    parts = []
    for s in storeys:
        lines = ['"storey": %d, "x": %d, "z": %d' % (s["storey"], s["x"], s["z"])]
        lines += ['"%s": %s' % (key, rows(s[key])) for key in ("cells", "walls-x", "walls-z")]
        if s.get("fixed"):
            lines.append('"fixed": [\n' + ",\n".join("      " + json.dumps(f) for f in s["fixed"]) + "\n    ]")
        parts.append("  { " + ",\n    ".join(lines) + " }")
    text("tilemaps/%s.tilemap.json" % name, out + ",\n".join(parts) + "\n  ] }\n")


def house():
    """20 x 20 cells of ground with a house on the cells 6..13 x 7..12, two storeys, stairs at 12, 11 going to -Z."""
    x0, x1, z0, z1 = 6, 14, 7, 13
    inside = lambda x, z: x0 <= x < x1 and z0 <= z < z1
    ground = [["f" if inside(x, z) else "g" for x in range(20)] for z in range(20)]
    ground[11][12] = "s"
    for x, z in ((2, 3), (3, 3), (2, 4), (16, 15), (17, 15), (17, 16)):
        ground[z][x] = "r"
    storeys = []
    for storey in (0, 1):
        north = [["." for _ in range(20)] for _ in range(20)]
        west = [["." for _ in range(20)] for _ in range(20)]
        for x in range(x0, x1):
            north[z0][x] = north[z1][x] = "w"
        for z in range(z0, z1):
            west[z][x0] = west[z][x1] = "w"
        fixed = [{"x": x, "z": z1, "wall": "x", "piece": "window"} for x in (7, 12)]
        fixed += [{"x": x, "z": z0, "wall": "x", "piece": "window"} for x in (8, 11)]
        if storey == 0:
            for z in range(z0, z1):
                west[z][10] = "w"
            fixed += [{"x": 8, "z": z1, "wall": "x", "piece": "door"}, {"x": 10, "z": 8, "wall": "z", "piece": "door"}]
            cells = ground
        else:
            cells = [["f" if inside(x, z) else "." for x in range(20)] for z in range(20)]
            cells[11][12] = cells[10][12] = "."
            for x in range(10, 14):
                north[9][x] = "."
        storeys.append({"storey": storey, "x": 0, "z": 0, "cells": ["".join(r) for r in cells],
                        "walls-x": ["".join(r) for r in north], "walls-z": ["".join(r) for r in west],
                        "fixed": fixed})
    tilemap("house", storeys)


def vault():
    """A room of 6 x 5 cells made by hand for the crypt, with a door in the middle of its +Z side (F3-111)."""
    w, d = 6, 5
    north = ["w" * w] + ["." * w] * (d - 1) + ["www.ww"]
    west = ["w" + "." * (w - 1) + "w"] * d
    tilemap("vault", [{"storey": 0, "x": 0, "z": 0, "cells": ["f" * w] * d, "walls-x": north, "walls-z": west}])


def city():
    """S3-13's 10 000 cells: rooms of ten cells with doorways, a twentieth of the cells solid."""
    n = 100
    cells, north, west = [], [], []
    for z in range(n):
        c, a, b = "", "", ""
        for x in range(n):
            h = ((x * 73856093) ^ (z * 19349663)) & 0xffffffff
            h = (h - (1 << 32) if h >= 1 << 31 else h) & 0xffffffff
            h >>= 7
            c += "r" if h % 20 == 0 and x % 10 and z % 10 else "f"
            a += "w" if z % 10 == 0 and x % 10 // 2 != 2 else "."
            b += "w" if x % 10 == 0 and z % 10 // 2 != 2 else "."
        cells.append(c)
        north.append(a)
        west.append(b)
    tilemap("city", [{"storey": 0, "x": 0, "z": 0, "cells": cells, "walls-x": north, "walls-z": west}])


pieces()
house()
vault()
city()

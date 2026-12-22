"""Makes the landscape of the tiles demo (F3-113): heights, layers, a hole over a cellar, the textures, the cottage and
the map. Run it in this folder: python make_hills.py

The .terrain file is written as TerrainData does (dev.ember3d.terrain): a head, then heights as differences, weights
and holes, packed.
"""
import json
import math
import os
import struct
import zlib

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "core", "assets")
CELLS = 256
LOW, HIGH = -30.0, 70.0
HOUSE = 6.0     # half the cottage's side
FLOOR = -0.06   # the ground at its door


def path_of(name):
    path = os.path.join(ASSETS, name)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    return path


def text(name, content):
    with open(path_of(name), "w", encoding="utf-8", newline="\n") as f:
        f.write(content)


def rand(x, z, seed):
    h = (x * 374761393 + z * 668265263 + seed * 2147483647) & 0xffffffff
    h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff
    return ((h ^ (h >> 16)) & 0xffff) / 65535.0


def noise(x, z, seed, wrap=None):
    xi, zi = math.floor(x), math.floor(z)
    fx, fz = x - xi, z - zi
    fx, fz = fx * fx * (3 - 2 * fx), fz * fz * (3 - 2 * fz)

    def at(i, j):
        return rand((xi + i) % wrap, (zi + j) % wrap, seed) if wrap else rand(xi + i, zi + j, seed)
    a = at(0, 0) + (at(1, 0) - at(0, 0)) * fx
    b = at(0, 1) + (at(1, 1) - at(0, 1)) * fx
    return a + (b - a) * fz


def smooth(a, b, v):
    t = min(1.0, max(0.0, (v - a) / (b - a)))
    return t * t * (3 - 2 * t)


PATH = [(1, 7), (3, 20), (22, 30), (28, 48), (10, 62), (-16, 70), (-30, 86)]


def path_near(x, z):
    """Metres to the path, and how far along it from 0 to 1."""
    best, part = 1e9, 0.0
    for i in range(len(PATH) - 1):
        (ax, az), (bx, bz) = PATH[i], PATH[i + 1]
        t = ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / ((bx - ax) ** 2 + (bz - az) ** 2)
        t = min(1.0, max(0.0, t))
        d = math.hypot(x - ax - t * (bx - ax), z - az - t * (bz - az))
        if d < best:
            best, part = d, (i + t) / (len(PATH) - 1)
    return best, part


def height(x, z):
    away = math.hypot(x, z)
    h = 7.0 * (noise(x / 38.0, z / 38.0, 1) - 0.4) + 2.0 * (noise(x / 11.0, z / 11.0, 2) - 0.5)
    h += smooth(75, 125, away) * (22 + 34 * noise(x / 22.0, z / 22.0, 3))     # mountains all round
    h -= 11.0 * (1 - smooth(8, 34, math.hypot((x + 58) / 1.3, z + 18)))       # a hollow for a lake
    d, part = path_near(x, z)
    h += (14.0 * smooth(0.55, 1.0, part) - h) * (1 - smooth(2.0, 11.0, d))    # the path climbs to a view
    h += (FLOOR - h) * (1 - smooth(13, 26, away))                             # the cottage's green
    if -34 < x < 14:                                                          # a wall of rock beside it
        h += 8.0 * (1 - smooth(0.8, 3.6, abs(z - 36))) * smooth(-34, -28, x) * (1 - smooth(8, 14, x))
    return h


def terrain():
    n = CELLS + 1
    half = CELLS / 2.0
    step = (HIGH - LOW) / 65535.0
    raw = [0] * (n * n)
    for j in range(n):
        for i in range(n):
            raw[j * n + i] = min(65535, max(0, round((height(i - half, j - half) - LOW) / step)))

    def h(i, j):
        return LOW + raw[min(CELLS, max(0, j)) * n + min(CELLS, max(0, i))] * step
    weights = [bytearray(n * n) for _ in range(4)]
    holes = bytearray((n * n + 7) // 8)
    for j in range(n):
        for i in range(n):
            x, z, k = i - half, j - half, j * n + i
            d, _ = path_near(x, z)
            steep = math.hypot(h(i + 1, j) - h(i - 1, j), h(i, j + 1) - h(i, j - 1)) / 2
            sand = max(1 - smooth(1.4, 2.6, d), 1 - smooth(-5.0, -3.6, h(i, j)))
            snow = smooth(30, 38, h(i, j) + 4 * noise(x / 6.0, z / 6.0, 5)) * (1 - sand)
            rock = smooth(0.6, 1.0, steep) * (1 - sand) * (1 - snow)
            values = [max(0.0, 1 - sand - snow - rock), rock, sand, snow]
            whole = [round(v / sum(values) * 255) for v in values]
            whole[whole.index(max(whole))] += 255 - sum(whole)
            for layer in range(4):
                weights[layer][k] = whole[layer]
            if abs(x) < HOUSE and abs(z) < HOUSE:
                holes[k >> 3] |= 1 << (k & 7)
    first, second = bytearray(n * n), bytearray(n * n)
    before = 0
    for k in range(n * n):
        left = raw[k - n] if k % n == 0 and k > 0 else before
        d = (raw[k] - left) & 0xffff
        first[k], second[k] = d >> 8, d & 255
        before = raw[k]
    plain = bytes(first + second + weights[0] + weights[1] + weights[2] + weights[3] + holes)
    sum_ = 0x811c9dc5
    for b in plain:
        sum_ = ((sum_ ^ (b if b < 128 else b | 0xffffff00)) * 0x01000193) & 0xffffffff
    with open(path_of("terrain/hills.terrain"), "wb") as f:
        f.write(struct.pack(">4siiifffI", b"EMTR", 1, CELLS, CELLS, 1.0, LOW, HIGH, sum_) + zlib.compress(plain, 6))
    text("terrain/hills.terrain.json", """{ "version": 1, "data": "heights.hills", "look": "toon",
  "layers": [
    { "name": "grass", "texture": "texture.ground-grass", "metres": 6, "step": "grass" },
    { "name": "rock", "texture": "texture.ground-rock", "metres": 8, "step": "stone" },
    { "name": "sand", "texture": "texture.ground-sand", "metres": 5, "step": "sand" },
    { "name": "snow", "texture": "texture.ground-snow", "metres": 9, "step": "snow" } ],
  "steep": { "layer": "rock", "from": 38, "to": 46 } }
""")


def picture(name, dark, light, scale, seed):
    """A tile of 256 pixels in a few flat shades."""
    size, rows = 256, bytearray()
    for j in range(size):
        rows.append(0)
        for i in range(size):
            u, v = i / size, j / size
            f = 0.6 * noise(u * scale, v * scale, seed, scale) + 0.4 * noise(u * scale * 4, v * scale * 4, seed + 1,
                                                                              scale * 4)
            f = round(smooth(0.2, 0.8, f) * 5) / 5
            rows += bytes(round(255 * (dark[c] + (light[c] - dark[c]) * f)) for c in range(3))

    def part(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    with open(path_of("textures/ground-%s.png" % name), "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
                + part(b"IDAT", zlib.compress(bytes(rows), 9)) + part(b"IEND", b""))


def cottage():
    text("tilemaps/cottage.tilemap.json", """{ "version": 1, "set": "tileset.stone",
  "groups": { "f": "floor", "s": "stairs", "w": "wall" },
  "storeys": [
  { "storey": 0, "cells": ["ffffff", "ffffff", "ffffff", "ffff.f", "ffff.f", "ffffff"],
    "walls-x": ["wwwwww", "", "", "", "", "", "wwwwww"],
    "walls-z": ["w.....w", "w.....w", "w.....w", "w.....w", "w.....w", "w.....w"],
    "fixed": [
      {"x": 3, "z": 6, "wall": "x", "piece": "door"},
      {"x": 1, "z": 6, "wall": "x", "piece": "window"},
      {"x": 0, "z": 2, "wall": "z", "piece": "window"} ] },
  { "storey": -1, "cells": ["ffffff", "ffffff", "ffffff", "ffffff", "ffffsf", "ffffff"],
    "walls-x": ["wwwwww", "", "", "", "", "", "wwwwww"],
    "walls-z": ["w.....w", "w.....w", "w.....w", "w.....w", "w.....w", "w.....w"] }
  ] }
""")


def game_map():
    def thing(name, kind, x, z, turn=0, over=0.05):
        at = [x, round(height(x, z) + over, 2), z]
        return {"name": name, **kind, "position": at, "rotation": [turn, 0, 0], "scale": 1}
    objects = [
        thing("player", {"prefab": "prefab.player"}, 2, 17, 180),
        thing("guard", {"prefab": "prefab.guard"}, -10, 26),
        thing("round 1", {"spawn": "round"}, -10, 26),
        thing("round 2", {"spawn": "round"}, -10, 46)]
    lines = ",\n    ".join(json.dumps(each) for each in objects)
    text("maps/hills.map.json", '{\n  "version": 5,\n  "environment": "env.hills",\n  "objects": [\n    ' + lines
         + '\n  ],\n  "tiles": [ { "name": "cottage", "map": "tilemap.cottage", "position": [-6, 0, -6] } ],\n'
         + '  "terrain": { "map": "terrain.hills" }\n}\n')


if __name__ == "__main__":
    terrain()
    picture("grass", (0.35, 0.51, 0.24), (0.43, 0.60, 0.29), 8, 11)
    picture("rock", (0.38, 0.36, 0.35), (0.58, 0.56, 0.53), 5, 21)
    picture("sand", (0.70, 0.59, 0.42), (0.79, 0.69, 0.51), 9, 31)
    picture("snow", (0.80, 0.86, 0.94), (0.96, 0.98, 1.00), 6, 41)
    cottage()
    game_map()

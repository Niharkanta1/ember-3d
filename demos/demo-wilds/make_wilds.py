"""Makes the Wilds, the land of demo-wilds (F3-185): one kilometre of hills with a lake, a wood, a road round them, two
villages, a ruin and five beacons. Run it in this folder: python make_wilds.py

It writes over the land and everything else it makes. All steps, from the repository's folder where nothing is said:
1. python make_wilds.py (in this folder)
2. EMBER_WRITE_LEVELS=1 gradlew :ember-devtools:test --tests *DemoLevelFilesTest --rerun (as the editor saves them)
3. gradlew bakeLand -Pgame=demo-wilds
4. python make_wilds.py manifest (in this folder), for files that came by hand

What is changed in the editor is lost by step 1; it is for the first land and for great changes.
"""
import json
import math
import multiprocessing
import os
import random
import shutil
import struct
import sys
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "demo-tiles"))
import make_hills  # noqa: E402
import make_tiles  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
make_tiles.ASSETS = make_hills.ASSETS = ASSETS
text, model, noise, smooth = make_tiles.text, make_tiles.model, make_hills.noise, make_hills.smooth
RPG = os.path.join(HERE, "..", "demo-rpg3d", "core", "assets")
RACING = os.path.join(HERE, "..", "demo-racing", "core", "assets")
STONE, DARK, WOOD, GOLD, PLASTER = (make_tiles.STONE, make_tiles.DARK, make_tiles.WOOD, make_tiles.GOLD,
                                    make_tiles.PLASTER)

PIECE, SIDE = 128, 8                   # metres of a piece, pieces along a side
SIZE = PIECE * SIDE
HALF = SIZE // 2
N = SIZE + 1
LOW, HIGH = -20.0, 130.0
WATER = 0.0

# ---- Where things are ------------------------------------------------------------------------------------------------

FORD, MOOR = (62, 322), (-320, -192)   # the villages
RUIN = (64, -64)
LAKE = (-150, 140)
GLADE = (235, -215)
RING = [FORD, (230, 300), (345, 190), (372, 20), (330, -170), (225, -335), (40, -368), (-150, -330), MOOR, (-392, -20),
        (-345, 170), (-215, 305), (-60, 350)]
BEACONS = [("south", 160, 262), ("lake", -58, 158), ("moor", -300, -52), ("ruin", 64, -77), ("glade", GLADE[0], GLADE[1])]
# What the script walks, from the start past each beacon in turn; also the footpaths.
WALK = [(62, 334), (110, 304), ("south", 160, 262), (60, 250), ("lake", -58, 158), (-54, 60), (-150, 12), (-230, -18),
        ("moor", -300, -52), (-215, -78), (-120, -70), (-30, -44), (30, -62), (46, -64), (55, -73), ("ruin", 64, -77), (74, -72),
        (84, -64), (118, -62), (165, -110), (200, -170), ("glade", GLADE[0], GLADE[1])]


def curve(points, step=1.0):
    """A closed line through the points."""
    out = []
    n = len(points)
    for i in range(n):
        a, b, c, d = (points[(i + k) % n] for k in (-1, 0, 1, 2))
        parts = max(1, int(math.dist(b, c) / step))
        for j in range(parts):
            t = j / parts
            out.append(tuple(.5 * (2 * b[k] + (c[k] - a[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t * t
                                   + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * t ** 3) for k in (0, 1)))
    return out


def straight(points, step=1.0):
    out = []
    for a, b in zip(points, points[1:]):
        parts = max(1, int(math.dist(a, b) / step))
        out += [(a[0] + (b[0] - a[0]) * j / parts, a[1] + (b[1] - a[1]) * j / parts) for j in range(parts)]
    return out + [points[-1]]


def hills(x, z):
    """The land without villages, roads and the lake."""
    h = 9 + 15 * (noise(x / 170, z / 170, 1) - .4) + 7 * (noise(x / 62, z / 62, 2) - .5) + 1.4 * (noise(
        x / 17, z / 17, 3) - .5)
    edge = max(abs(x), abs(z))
    h += smooth(425, 505, edge) * (24 + 34 * noise(x / 45, z / 45, 4))           # mountains all round
    d = math.dist((x, z), RUIN)
    h += 34 * (1 - smooth(22, 135, d))
    if d < 40:
        h += (44 - h) * (1 - smooth(24, 40, d))                                   # flat on the top
    d = math.dist((x, z), LAKE) * (1 + .22 * (noise(x / 40, z / 40, 5) - .5))
    h = max(h, 3.0)
    return h + (-7 - h) * (1 - smooth(46, 104, d))


VILLAGES = [(x, z, hills(x, z)) for x, z in (FORD, MOOR)]


def base(x, z):
    h = hills(x, z)
    for vx, vz, vy in VILLAGES:
        d = math.dist((x, z), (vx, vz))
        if d < 62:
            h += (vy - h) * (1 - smooth(34, 62, d))
    for name, bx, bz in BEACONS:
        d = math.dist((x, z), (bx, bz))
        if d < 12 and name != "ruin":
            h += (max(1.5, base_of[name]) - h) * (1 - smooth(4, 12, d))
    return h


base_of = {name: hills(x, z) for name, x, z in BEACONS}


def row_of(j):
    return [base(i - HALF, j - HALF) for i in range(N)]


def even(values, round_, reach):
    """The mean of what is near on a line."""
    n = len(values)
    for _ in range(3):
        if round_:
            values = [sum(values[(i + k) % n] for k in range(-reach, reach + 1, 2)) / (reach + 1) for i in range(n)]
        else:
            out = []
            for i in range(n):
                r = min(reach, i, n - 1 - i)
                part = values[i - r:i + r + 1]
                out.append(sum(part) / len(part))
            values = out
    return values


def lay(grid, near, line, ys, flat, wide):
    """Brings the ground to a way's height; near gets the metres to it."""
    best = {}
    reach = int(wide) + 1
    for (x, z), y in zip(line, ys):
        ci, cj = round(x) + HALF, round(z) + HALF
        for j in range(max(0, cj - reach), min(N, cj + reach + 1)):
            for i in range(max(0, ci - reach), min(N, ci + reach + 1)):
                d = (i - HALF - x) ** 2 + (j - HALF - z) ** 2
                k = j * N + i
                if d < wide * wide and (k not in best or d < best[k][0]):
                    best[k] = (d, y)
    for k, (d, y) in best.items():
        d = math.sqrt(d)
        grid[k] += (y - grid[k]) * (1 - smooth(flat, wide, d))
        near[k] = min(near[k], d)


def grid_of():
    with multiprocessing.Pool(max(1, (os.cpu_count() or 2) // 2)) as pool:
        grid = [h for row in pool.map(row_of, range(N), 16) for h in row]
    at = lambda line: [grid[(round(z) + HALF) * N + round(x) + HALF] for x, z in line]
    path, road = [1e9] * (N * N), [1e9] * (N * N)
    walk = straight([p[-2:] for p in WALK])
    lay(grid, path, walk, even(at(walk), False, 9), 1.4, 7)
    ring = curve(RING)
    lay(grid, road, ring, [max(2.2, y) for y in even(at(ring), True, 34)], 5.5, 26)
    return grid, road, path


def slope(grid, i, j):
    at = lambda a, b: grid[min(N - 1, max(0, b)) * N + min(N - 1, max(0, a))]
    return math.hypot(at(i + 1, j) - at(i - 1, j), at(i, j + 1) - at(i, j - 1)) / 2


# ---- The pieces' files -----------------------------------------------------------------------------------------------

def hashed(plain):
    h = 0x811c9dc5
    for b in plain:
        h = ((h ^ (b if b < 128 else b | 0xffffff00)) * 0x01000193) & 0xffffffff
    return h


def write(name, data):
    path = os.path.join(ASSETS, name)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def heights_file(path, raw, weights):
    n = PIECE + 1
    first, second = bytearray(n * n), bytearray(n * n)
    before = 0
    for k in range(n * n):
        left = raw[k - n] if k % n == 0 and k > 0 else before
        d = (raw[k] - left) & 0xffff
        first[k], second[k] = d >> 8, d & 255
        before = raw[k]
    plain = bytes(first + second + b"".join(weights) + bytes((n * n + 7) // 8))
    write(path, struct.pack(">4siiifffI", b"EMTR", 1, PIECE, PIECE, 1.0, LOW, HIGH, hashed(plain))
          + zlib.compress(plain, 6))


def plants_file(path, grass, trees):
    name = lambda s: struct.pack(">H", len(s)) + s.encode("ascii")
    plain = struct.pack(">iii", PIECE, PIECE, len(grass))
    for kind, amount in grass:
        plain += name(kind) + bytes(amount)
    kinds = sorted({t[0] for t in trees})
    plain += struct.pack(">i", len(kinds)) + b"".join(name(k) for k in kinds) + struct.pack(">i", len(trees))
    for kind, x, z, turn, size in trees:
        plain += struct.pack(">hiiHH", kinds.index(kind), round(x * 100), round(z * 100), int(turn / 360 * 65536),
                             round(size * 1000))
    write(path, struct.pack(">4siIi", PLANT_MAGIC, 1, hashed(plain), len(plain)) + zlib.compress(plain, 6))


PLANT_MAGIC = b"EPLT"


def grow(grid, road, path):
    """Where trees stand."""
    rnd = random.Random(11)
    out = []
    step = 7
    for gz in range(-HALF + 4, HALF - 4, step):
        for gx in range(-HALF + 4, HALF - 4, step):
            x, z = gx + rnd.uniform(0, step - 2), gz + rnd.uniform(0, step - 2)
            i, j = round(x) + HALF, round(z) + HALF
            k = j * N + i
            chance = rnd.random()
            y = grid[k]
            wood = 1 - smooth(75, 125, math.dist((x, z), GLADE))
            edge = smooth(400, 450, max(abs(x), abs(z)))
            patch = smooth(.6, .75, noise(x / 48, z / 48, 7))
            want = max(.72 * wood, .3 * edge, .5 * patch, .012)
            if (chance > want or road[k] < 9 or path[k] < 3 or y < WATER + .8 or slope(grid, i, j) > .7
                    or math.dist((x, z), GLADE) < 15 or math.dist((x, z), RUIN) < 34
                    or any(math.dist((x, z), v[:2]) < 44 for v in VILLAGES)
                    or any(math.dist((x, z), b[1:]) < 9 for b in BEACONS)):
                continue
            pine = rnd.random() < max(.65 * wood, edge, smooth(20, 34, y))
            kind = "pine" if pine else "bush" if rnd.random() < .3 else "oak"
            out.append((kind, x, z, rnd.uniform(0, 360), rnd.uniform(.85, 1.35) * (1.2 if pine else 1)))
    return out


def piece_ground(px, pz, raw, grid, road, path, trees):
    x0, z0 = px * PIECE, pz * PIECE
    n = PIECE + 1
    mine = [raw[(z0 + j) * N + x0 + i] for j in range(n) for i in range(n)]
    weights = [bytearray(n * n) for _ in range(4)]
    meadow, tall = bytearray(PIECE * PIECE), bytearray(PIECE * PIECE)
    for j in range(n):
        for i in range(n):
            gi, gj = x0 + i, z0 + j
            k = gj * N + gi
            x, z, y = gi - HALF, gj - HALF, grid[k]
            steep = slope(grid, gi, gj)
            earth = max(1 - smooth(3.6, 4.8, road[k]), .85 * (1 - smooth(1.2, 2.4, path[k])))
            sand = (1 - smooth(.4, 1.6, y + 1.2 * (noise(x / 9, z / 9, 8) - .5))) * (1 - earth)
            rock = max(smooth(.55, .95, steep), smooth(46, 60, y + 8 * noise(x / 12, z / 12, 9))) * (1 - earth) * (1 - sand)
            values = [max(0.0, 1 - earth - sand - rock), rock, sand, earth]
            whole = [round(v / sum(values) * 255) for v in values]
            whole[whole.index(max(whole))] += 255 - sum(whole)
            for layer in range(4):
                weights[layer][j * n + i] = whole[layer]
            if i < PIECE and j < PIECE and values[0] > .8 and road[k] > 6 and y > 1:
                green = smooth(.42, .7, noise(x / 23, z / 23, 12))
                meadow[j * PIECE + i] = round(200 * green)
                tall[j * PIECE + i] = round(160 * smooth(.62, .8, noise(x / 31, z / 31, 13)))
    name = "%d-%d" % (px, pz)
    heights_file("lands/wilds/%s.terrain" % name, mine, weights)
    mid = lambda v, p: v - (p * PIECE + PIECE / 2 - HALF)
    here = [(k, mid(x, px), mid(z, pz), turn, size) for k, x, z, turn, size in trees
            if px * PIECE <= x + HALF < (px + 1) * PIECE and pz * PIECE <= z + HALF < (pz + 1) * PIECE]
    grass = [(k, v) for k, v in (("meadow", meadow), ("tall", tall)) if any(v)]
    plants_file("lands/wilds/%s.plants" % name, grass, here)
    own = {"version": 1, "like": "terrain.wilds", "data": "heights.wilds-" + name, "plants": "plants.wilds-" + name}
    waters = lakes(mine)
    if waters:
        own["waters"] = [{"height": WATER, "from": w} for w in waters]
    text("lands/wilds/%s.terrain.json" % name, json.dumps(own, indent=1) + "\n")


def lakes(raw):
    """The deepest place of each part of the lake in a piece."""
    n = PIECE + 1
    level = round((WATER - LOW) / (HIGH - LOW) * 65535)
    seen, out = set(), []
    for start in range(n * n):
        if raw[start] >= level or start in seen:
            continue
        todo, part = [start], []
        seen.add(start)
        while todo:
            k = todo.pop()
            part.append(k)
            i, j = k % n, k // n
            for a, b in ((i - 1, j), (i + 1, j), (i, j - 1), (i, j + 1)):
                m = b * n + a
                if 0 <= a < n and 0 <= b < n and m not in seen and raw[m] < level:
                    seen.add(m)
                    todo.append(m)
        deep = min(part, key=lambda k: raw[k])
        if len(part) > 4:
            out.append((len(part), [deep % n - PIECE / 2, deep // n - PIECE / 2]))
    return [w for _, w in sorted(out, reverse=True)[:16]]


# ---- What stands in the land -----------------------------------------------------------------------------------------

class Things:
    def __init__(self, grid):
        self.grid, self.all, self.names = grid, {}, {}

    def height(self, x, z):
        fx, fz = x + HALF, z + HALF
        i, j = int(fx), int(fz)
        fx, fz = fx - i, fz - j
        g = lambda a, b: self.grid[b * N + a]
        return (g(i, j) * (1 - fx) + g(i + 1, j) * fx) * (1 - fz) + (g(i, j + 1) * (1 - fx) + g(i + 1, j + 1) * fx) * fz

    def add(self, name, x, z, turn=0, prefab=None, spawn=None, up=0., size=1):
        px, pz = int((x + HALF) // PIECE), int((z + HALF) // PIECE)
        count = self.names[name] = self.names.get(name, 0) + 1
        thing = {"name": name if count == 1 else "%s %d" % (name, count)}
        thing["prefab" if prefab else "spawn"] = "prefab." + prefab if prefab else spawn
        thing["position"] = [round(x - (px * PIECE + PIECE / 2 - HALF), 2), round(self.height(x, z) + up, 2),
                             round(z - (pz * PIECE + PIECE / 2 - HALF), 2)]
        thing["rotation"], thing["scale"] = [turn, 0, 0], size
        self.all.setdefault((px, pz), []).append(thing)


def village(t, at, people, tag):
    """Houses on both sides of the road, which goes through along X."""
    cx, cz = at
    slant = math.degrees(math.atan2(*road_way(at)))      # how the road goes there
    c, s = math.cos(math.radians(slant)), math.sin(math.radians(slant))

    def put(name, along, across, turn=0, **more):
        x, z = cx + along * s + across * c, cz + along * c - across * s
        t.add(name, x, z, round((turn + slant) % 360, 1), **more)
    houses = [("house-farm", -22, 15, -90), ("house-smith", -4, 15, -90), ("house-baker", 14, 15, -90),
              ("house-guard", -14, -15, 90), ("house-herbs", 6, -15, 90), ("house-farm", 24, -15, 90)]
    for name, along, across, turn in houses:
        put(name, along, across, turn, prefab=name, up=-.08)
        put("lamp", along + 4.2, across * .62, turn, prefab="lamp")
    put("well", -2, 8, prefab="well")
    put("stall", 16, -8.4, 90, prefab="stall")
    for k in range(4):
        put("barrel", 11 + .8 * (k % 2), 10.6 + .7 * (k // 2), 40 * k, prefab="barrel")
        put("fence", -30, 9 + 2 * k, 0, prefab="fence")
    for k, who in enumerate(people):
        spots = [(-20 + 13 * k, 8.4), (2 + 9 * k, 8.8), (4 + 8 * k, -8.6), (-22 + 11 * k, -8.2)]
        for i, (along, across) in enumerate(spots):
            put("%s-%s-%d" % (tag, who, i + 1), along, across, spawn=tag + "-" + who)
        put(tag + "-" + who, spots[0][0], spots[0][1], prefab=who, up=.05)


def road_way(at):
    ring = curve(RING)
    i = min(range(len(ring)), key=lambda k: math.dist(ring[k], at))
    a, b = ring[i - 6], ring[(i + 6) % len(ring)]
    length = math.dist(a, b)
    return (b[0] - a[0]) / length, (b[1] - a[1]) / length


def things(grid):
    t = Things(grid)
    t.add("start", FORD[0], FORD[1] + 12, 180, spawn="player")
    village(t, FORD, ("farmer", "baker", "smith"), "ford")
    village(t, MOOR, ("herbs", "miller", "innkeeper"), "moor")
    for name, x, z in BEACONS:
        t.add("beacon-" + name, x, z, prefab="beacon", up=-.05)
    rx, rz = RUIN
    for k in range(10):     # what is left of the wall round the tower
        if k in (2, 7):
            continue
        a = math.tau * (k + .5) / 10
        t.add("ruin-wall", rx + 20 * math.sin(a), rz + 20 * math.cos(a), round(math.degrees(a) % 360, 1),
              prefab="ruin-wall" if k % 3 else "ruin-wall-low", up=-.3)
    for x, z in ((-7, 9), (7, 9), (-7, 1), (7, 1)):
        t.add("pillar", rx + x, rz + z, prefab="pillar", up=-.05)
    for k, (x, z) in enumerate(((-9, -4), (10, -6), (-3, 5), (12, 6), (-13, 8))):
        t.add("bones", rx + x, rz + z, (60 * k + 20) % 360, prefab="bones-axe" if k == 2 else "bones", up=.05)
    for name, x, z, turn in (("ruin", rx - 14, rz - 9, 60), ("glade", GLADE[0] + 9, GLADE[1] - 8, 220),
                             ("moor", MOOR[0] - 30, MOOR[1] + 24, 90), ("lake", -232, 196, 45),
                             ("hill", 292, 92, 270), ("north", -40, -300, 0)):
        t.add("chest-" + name, x, z, turn, prefab="chest", up=-.03)
    return t


# ---- Models and prefabs ----------------------------------------------------------------------------------------------

def models():
    folder = os.path.join(ASSETS, "models")
    os.makedirs(folder, exist_ok=True)
    rpg = ["KayKit-License.txt", "dummy.glb", "barrel.gltf", "chest.gltf", "fence.gltf", "lamp.gltf", "bulb.gltf",
           "pillar.gltf", "stall.gltf", "well.gltf", "tree-broadleaf.gltf", "held-sword.gltf", "held-knife.gltf",
           "held-axe.gltf", "tool-hoe.gltf", "tool-hammer.gltf", "tool-basket.gltf"]
    rpg += ["house-%s%s.gltf" % (h, p) for h in ("farm", "smith", "baker", "guard", "herbs") for p in ("", "-panes")]
    rpg += ["%s-%s.gltf" % (w, p) for w in ("wear", "hair") for p in ("player", "farmer", "baker", "smith", "herbs",
                                                                      "miller", "innkeeper", "bones")]
    rpg += ["hair-axe.gltf"]
    for name in rpg:
        shutil.copy(os.path.join(RPG, "models", name), folder)
    for name in ("car-red.glb", "wheel.glb"):
        shutil.copy(os.path.join(RACING, "models", name), folder)
    shutil.copy(os.path.join(HERE, "..", "demo-tiles", "core", "assets", "models", "tree-bush.gltf"), folder)
    shutil.copy(os.path.join(HERE, "..", "demo-sim", "core", "assets", "models", "tree-pine.gltf"), folder)
    model("beacon", [((-1.1, 0, -1.1), (1.1, .35, 1.1), DARK), ((-.8, .35, -.8), (.8, .7, .8), STONE),
                     ((-.45, .7, -.45), (.45, 1.5, .45), STONE), ((-.75, 1.5, -.75), (.75, 1.7, .75), DARK),
                     ((-.75, 1.7, -.75), (.75, 1.95, -.6), STONE), ((-.75, 1.7, .6), (.75, 1.95, .75), STONE),
                     ((-.75, 1.7, -.6), (-.6, 1.95, .6), STONE), ((.6, 1.7, -.6), (.75, 1.95, .6), STONE),
                     ((-.5, 1.7, -.12), (.5, 1.9, .12), WOOD), ((-.12, 1.75, -.5), (.12, 1.98, .5), WOOD)])
    ring = lambda r, y: [(r * math.sin(math.tau * i / 6), y, r * math.cos(math.tau * i / 6)) for i in range(6)]
    low, high = ring(.3, 0), ring(.12, 70)
    model("beam", [], [([low[i], low[(i + 1) % 6], high[(i + 1) % 6], high[i]], (1., .78, .42)) for i in range(6)])
    wall = [((-6, 0, -.6), (6, 1.2, .6), DARK), ((-6, 1.2, -.5), (-3.5, 4.4, .5), STONE),
            ((-3.5, 1.2, -.5), (-.5, 3.2, .5), STONE), ((-.5, 1.2, -.5), (2.2, 4, .5), STONE),
            ((2.2, 1.2, -.5), (6, 2.4, .5), STONE)]
    model("ruin-wall", wall)
    model("ruin-wall-low", [((-6, 0, -.6), (6, 1.0, .6), DARK), ((-6, 1, -.5), (-1, 1.9, .5), STONE),
                            ((3, 1, -.5), (6, 1.5, .5), STONE)])
    tower = [((-4.4, -2, -4.4), (4.4, 1.6, 4.4), DARK), ((-3.8, 1.6, -3.8), (3.8, 13, 3.8), STONE),
             ((-4.1, 13, -4.1), (4.1, 13.8, 4.1), DARK), ((-3.6, 13.8, -3.6), (-.6, 19.5, 3.6), STONE),
             ((-.6, 13.8, -3.6), (3.6, 17, -.4), STONE), ((-.6, 13.8, -.4), (1.6, 15.4, 3.6), STONE),
             ((-3.9, 19.5, -3.9), (-1.8, 21, -1.6), DARK), ((-3.9, 19.5, 1.4), (-1.8, 20.6, 3.9), DARK)]
    tower += [((x, y, 3.7), (x + .9, y + 2.2, 3.86), (.12, .12, .14)) for x in (-1.9, 1.0) for y in (5.5, 9.4)]
    tower += [((-.9, 1.6, 3.7), (.9, 4.2, 3.9), WOOD)]
    model("tower", tower)
    model("chest-open", [((-.5, 0, -.35), (.5, .45, .35), WOOD), ((-.42, .4, -.27), (.42, .46, .27), (.16, .10, .07)),
                         ((-.52, .45, -.62), (.52, 1.05, -.37), GOLD)])


def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    text("prefabs/%s.json" % name, json.dumps(out, indent=1) + "\n")


def tiled(name, material="tiles"):
    return {"asset": "model." + name, "material": "material." + material}


def solid(name, half, children=(), **more):
    at = [0, half[1], 0]
    prefab(name, {"Transform": {}, "Model": tiled(name), "RigidBody": {"type": "STATIC", "shape": "BOX",
           "halfExtents": half, "offset": at}, "MeshObstacle": {"shape": "BOX", "halfSize": [half[0] + .05, half[1],
                                                                                            half[2] + .05],
                                                              "offset": at}, **more}, children)


def person(who, components, tool=None, wear=None, hair=None):
    parts = [("clothes", "wear-" + (wear or who), "chest"), ("hair", "hair-" + (hair or who), "head")]
    if tool:
        parts.append(("tool", tool, "handslot.r"))
    prefab(who, {
        "Transform": {"scale": [.75, .75, .75]},
        "Model": {"asset": "model.dummy", **({"material": "material.bones"} if who.startswith("bones") else {})},
        "Animator": {}, "AnimationStates": {"states": "asm.villager"}, "CharacterAnimation": {}, "Intent": {},
        **components}, [{"name": n, "components": {"Model": tiled(m), "BoneAttachment": {"bone": b}}}
                        for n, m, b in parts])


def prefabs():
    body = lambda layer: {"radius": .4, "height": 2.2667, "layer": layer}
    fights = {"Hurtbox": {}, "HitFlash": {"color": "#ff5040ff"}, "AnimationLayer": {"mask": "upper"}}
    person("player", {"CapsuleBody": body(1), "CharacterController": {"speed": 5.6}, "Jump": {"height": 1.1},
                      "Interactor": {}, "Team": {"id": 1}, "Health": {"max": 20, "invulnerableSeconds": .4}, **fights,
                      "Fighter": {"damage": 3, "rest": .15, "second": "1H_Melee_Attack_Slice_Horizontal",
                                  "clipSpeed": 1.3}}, "held-sword")
    for who, tool in (("farmer", "tool-hoe"), ("baker", None), ("smith", "tool-hammer"), ("herbs", "tool-basket"),
                      ("miller", None), ("innkeeper", None)):
        person(who, {"CapsuleBody": body(2), "CharacterController": {"speed": 1.7, "turnSpeed": 420}, "Walker": {},
                     "Round": {}, "Brain": {"state": "round"}}, tool)
    for who, tool, life, damage, speed in (("bones", "held-knife", 7, 2, 3.6), ("bones-axe", "held-axe", 14, 4, 3.0)):
        person(who, {"CapsuleBody": body(2), "CharacterController": {"speed": speed, "turnSpeed": 480}, "Walker": {},
                     "Team": {"id": 2}, "Health": {"max": life, "invulnerableSeconds": .15},
                     "Senses": {"range": 17, "fieldOfView": 220, "eyeHeight": 1.4, "interval": .2,
                                "memorySeconds": 7}, **fights, "Fighter": {"damage": damage, "rest": 1.3},
                     "Brain": {"state": "guard"}}, tool, "bones", "axe" if who == "bones-axe" else "bones")
    for name, w, d, high in (("farm", 8, 5, 1.5), ("smith", 7, 5, 1.5), ("baker", 6, 5, 1.5), ("guard", 5, 4.4, 1.5),
                             ("herbs", 4.4, 4.4, 1.4)):
        solid("house-" + name, [w / 2, high, d / 2], [{"name": "panes", "components": {
            "Model": tiled("house-%s-panes" % name, "panes")}}])
    solid("barrel", [.33, .45, .33])
    solid("chest", [.5, .35, .35], Interactable={"prompt": "open", "range": 1.9, "promptHeight": 1.2})
    solid("fence", [1, .5, .06])
    solid("pillar", [.4, 1.5, .4])
    solid("stall", [1.5, .6, .6])
    solid("well", [1, 1.2, 1])
    solid("ruin-wall", [6, 1.6, .6])
    solid("ruin-wall-low", [6, .8, .6])
    solid("beacon", [1.0, .9, 1.0], Interactable={"prompt": "light", "range": 2.6, "promptHeight": 2.4,
                                                  "holdSeconds": .8})
    solid("tower", [4.1, 8, 4.1])
    prefab("lamp", {"Transform": {}, "Model": tiled("lamp")}, [
        {"name": "bulb", "components": {"Model": tiled("bulb", "panes")}}])
    prefab("beam", {"Transform": {}, "Model": tiled("beam", "beam")})
    prefab("flame", {"Transform": {}, "EffectSource": {"effect": "effect.campfire"}})
    with open(os.path.join(RACING, "prefabs", "car-red.json"), encoding="utf-8") as f:
        car = json.load(f)
    its = car["components"]
    its.pop("Racer")
    its["Vehicle"] = {"power": 7.5, "topSpeed": 30}
    its["Model"]["asset"] = "model.car-red"
    its["RigidBody"]["layer"] = 4
    its["Interactable"] = {"prompt": "drive", "range": 2.9, "promptHeight": 1.7}
    for child in car["children"]:                        # grass and earth, not a race track
        wheel = child["components"].get("Wheel")
        if wheel:
            wheel["grip"] = 1.5 if wheel["steers"] else 1.65
    text("prefabs/car.json", json.dumps(car, indent=1) + "\n")


def files():
    for folder in ("animations", "effects", "environments", "materials", "sounds", "strings", "textures"):
        os.makedirs(os.path.join(ASSETS, folder), exist_ok=True)
    for name in ("animations/dummy.clips.json", "animations/villager.asm.json", "effects/campfire.effect.json",
                 "materials/bones.material.json", "materials/panes.material.json", "materials/tiles.material.json",
                 "textures/ground-grass.png", "textures/ground-rock.png", "textures/ground-sand.png"):
        shutil.copy(os.path.join(RPG, name), os.path.join(ASSETS, name))
    for name in ("materials/paint.material.json", "effects/smoke.effect.json", "sounds/engine.wav", "sounds/tyres.wav",
                 "sounds/go.wav"):
        shutil.copy(os.path.join(RACING, name), os.path.join(ASSETS, name))
    make_hills.picture("earth", (.43, .32, .21), (.56, .44, .30), 8, 51)
    text("materials/beam.material.json", """{ "version": 1, "shader": "ember.emissive",
  "params": { "emission": "#ffb050", "emissionStrength": 1.4, "toon": 1 } }
""")
    text("environments/wilds.env.json", """{
  "version": 2,
  "sky": { "top": "#3f86d6", "horizon": "#d9e9f2", "ground": "#93ab80" },
  "sun": { "yaw": 40, "pitch": 42, "color": "#fff0d2", "intensity": 2.4 },
  "shadows": { "distance": 60 },
  "ambient": { "sky": "#c4daf2", "ground": "#8f9a70", "intensity": 0.6 },
  "fog": { "color": "sky", "start": 90, "end": 700 }
}
""")
    text("lands/wilds/wilds.terrain.json", """{ "version": 1, "look": "toon",
  "layers": [
    { "name": "grass", "texture": "texture.ground-grass", "metres": 6, "step": "grass" },
    { "name": "rock", "texture": "texture.ground-rock", "metres": 8, "step": "stone" },
    { "name": "sand", "texture": "texture.ground-sand", "metres": 5, "step": "sand" },
    { "name": "earth", "texture": "texture.ground-earth", "metres": 5, "step": "earth" } ],
  "steep": { "layer": "rock", "from": 40, "to": 50 },
  "grass": [
    { "name": "meadow", "color": "#6f9a44", "height": 0.35, "density": 3 },
    { "name": "tall", "color": "#93a84a", "height": 0.7, "density": 2 } ],
  "trees": [
    { "name": "oak", "model": "model.tree-broadleaf", "trunk": 0.3, "height": 3, "spacing": 7 },
    { "name": "pine", "model": "model.tree-pine", "trunk": 0.3, "height": 4, "spacing": 7 },
    { "name": "bush", "model": "model.tree-bush", "trunk": 0, "spacing": 5 } ],
  "editor": { "first": 9 } }
""")


# ---- All of it -------------------------------------------------------------------------------------------------------

def land():
    grid, road, path = grid_of()
    unit = (HIGH - LOW) / 65535
    raw = [min(65535, max(0, round((h - LOW) / unit))) for h in grid]
    grid = [LOW + r * unit for r in raw]
    trees = grow(grid, road, path)
    print("trees:", len(trees), " heights:", round(min(grid), 1), "to", round(max(grid), 1))
    t = things(grid)
    with multiprocessing.Pool(max(1, (os.cpu_count() or 2) // 2), share, (raw, grid, road, path, trees)) as pool:
        pool.map(one, [(px, pz) for pz in range(SIDE) for px in range(SIDE)], 4)
    for pz in range(SIDE):
        for px in range(SIDE):
            name = "%d-%d" % (px, pz)
            lines = ",\n    ".join(json.dumps(each) for each in t.all.get((px, pz), []))
            text("lands/wilds/%s.map.json" % name, '{\n  "version": 5,\n  "environment": "env.wilds",\n  "objects": ['
                 + ("\n    " + lines + "\n  " if lines else "") + '],\n  "terrain": { "map": "terrain.wilds-' + name
                 + '" }\n}\n')
    rows = ",\n    ".join("[" + ", ".join('"map.wilds-%d-%d"' % (px, pz) for px in range(SIDE)) + "]"
                          for pz in range(SIDE))
    if not os.path.exists(os.path.join(ASSETS, "lands/wilds/wilds.far")):
        write("lands/wilds/wilds.far", b"")              # bakeLand fills it
    text("lands/wilds/wilds.land.json", '{ "version": 1, "piece": %d, "far": "far.wilds",\n  "maps": [\n    %s\n  ] }\n' % (PIECE, rows))
    spot = lambda x, z: [round(x, 1), round(t.height(x, z), 2), round(z, 1)]
    ring = curve(RING, 1.0)[::6]
    car = (FORD[0] + 10, FORD[1] + 2)
    text("wilds.json", json.dumps({
        "version": 1, "start": spot(FORD[0], FORD[1] + 12), "car": spot(*car), "tower": spot(*RUIN),
        "chests": 6, "beacons": [{"id": n, "at": spot(x, z)} for n, x, z in BEACONS],
        "road": [spot(x, z) for x, z in ring],
        "walk": steps(spot)}, indent=1) + "\n")


def steps(spot, far=24):
    """The way of the script; no two places are farther apart than navmesh tiles are there on a phone."""
    out = [{"at": spot(*WALK[0])}]
    for a, b in zip(WALK, WALK[1:]):
        (ax, az), (bx, bz) = a[-2:], b[-2:]
        parts = math.ceil(math.dist((ax, az), (bx, bz)) / far)
        out += [{"at": spot(ax + (bx - ax) * i / parts, az + (bz - az) * i / parts)} for i in range(1, parts + 1)]
        if len(b) == 3:
            out[-1]["beacon"] = b[0]
    return out


def share(*all_):
    global shared
    shared = all_


def one(at):
    raw, grid, road, path, trees = shared
    piece_ground(at[0], at[1], raw, grid, road, path, trees)


def manifest():
    kinds = {"animations": ("asm", "asm"), "effects": ("effect", "effect"), "environments": ("env", "environment"),
             "strings": ("strings", "json"), "materials": ("material", "material"), "models": ("model", "model"),
             "prefabs": ("prefab", "json"), "textures": ("texture", "texture"), "sounds": ("sound", "sound")}
    rows = [("input.wilds", "input.json", "json", "global"), ("wilds.places", "wilds.json", "json", "global")]
    for folder, (short, kind) in kinds.items():
        for name in sorted(os.listdir(os.path.join(ASSETS, folder))):
            path, stem = folder + "/" + name, name.split(".")[0]
            if name.endswith(".clips.json"):
                rows.append(("anim." + stem, path, "clips", "global"))
            elif not name.endswith(".txt"):
                rows.append((short + "." + stem, path, kind, "global"))
    for name in sorted(os.listdir(os.path.join(ASSETS, "lands", "wilds"))):
        stem, _, ending = name.partition(".")
        whole = stem == "wilds"
        short, kind = {"map.json": ("map", "json"), "terrain.json": ("terrain", "json"), "land.json": ("land", "json"),
                       "terrain": ("heights", "binary"), "plants": ("plants", "binary"), "far": ("far", "binary")}[ending]
        rows.append((short + (".wilds" if whole else ".wilds-" + stem), "lands/wilds/" + name, kind,
                     "global" if whole else "land.wilds." + stem))
    text("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        '  {"id": "%s", "path": "%s", "type": "%s", "group": "%s"}' % r for r in sorted(rows)) + "\n] }\n")


if __name__ == "__main__":
    if "manifest" not in sys.argv:
        models()
        prefabs()
        files()
        land()
    manifest()

"""Makes the racing demo's tracks, cars, sounds and data (F3-142). Run it in this folder: python make_tracks.py

The points of the tracks are read from the maps, so a track that was changed in the editor gets its road, land and
barriers from this script again; only a map that is missing gets the points below. Afterwards, from the repository's
folder: EMBER_WRITE_LEVELS=1 gradlew :ember-devtools:test --tests *DemoLevelFilesTest --rerun (as the editor saves them)
"""
import base64
import json
import math
import os
import random
import shutil
import struct
import sys
import wave

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "core", "assets")
ROAD, LINE, WHITE, RED = (.27, .28, .30), (.86, .86, .82), (.90, .90, .88), (.78, .20, .16)
STONE, DARK, WOOD, BLACK = (.58, .58, .56), (.20, .21, .23), (.45, .32, .20), (.08, .08, .09)
VERGE = 5.0        # metres of grass beside the road, to the barrier

TRACKS = {
    # order: x, height, z, half width
    "harbour": [(0, 0, 0, 6.5), (0, 0, 55, 6.5), (8, 0, 105, 6.5), (40, 0, 140, 6.5), (85, 0, 143, 6.5),
                (118, 0, 118, 6.5), (122, 0, 80, 6.0), (98, 0, 55, 5.5), (72, 0, 34, 5.5), (78, 0, 6, 5.5),
                (112, 0, -12, 6.0), (128, 0, -48, 6.5), (104, 0, -88, 6.5), (56, 0, -104, 6.5), (14, 0, -88, 6.5),
                (1, 0, -46, 6.5)],
    "pass": [(0, 0, 0, 5.5), (0, 1, 50, 5.5), (-4, 4, 98, 5.0), (-30, 7, 130, 5.0), (-68, 9, 133, 5.0),
             (-98, 11, 108, 5.0), (-94, 13, 74, 5.0), (-62, 14, 56, 5.0), (-46, 13, 26, 5.0), (-64, 11, -4, 5.0),
             (-102, 9, -8, 5.0), (-136, 7, -28, 5.0), (-142, 5, -68, 5.0), (-112, 3, -98, 5.0), (-68, 1.5, -102, 5.0),
             (-28, .5, -88, 5.5), (-4, 0, -48, 5.5)]}


def text(path, content):
    path = os.path.join(ASSETS, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(content)


# ---- Models ----------------------------------------------------------------------------------------------------------

class Mesh:
    """Corners with a colour. Flat faces have corners of their own; a net shares them and looks smooth."""

    def __init__(self):
        self.pos, self.nor, self.col, self.idx = [], [], [], []

    def face(self, corners, colour):
        """Corners against the clock, seen from outside."""
        a, b, c = corners[:3]
        n = cross(sub(b, a), sub(c, a))
        first = len(self.pos)
        for p in corners:
            self.pos.append(p)
            self.nor.append(unit(n))
            self.col.append(colour)
        self.idx += [first + i for k in range(1, len(corners) - 1) for i in (0, k, k + 1)]

    def box(self, low, high, colour):
        self.prism([(low[0], low[2]), (low[0], high[2]), (high[0], high[2]), (high[0], low[2])], low[1], high[1],
                   colour)

    def prism(self, ring, low, high, colour, top=1.0, turn=None):
        """A ring of (x, z), clockwise as seen from above with Z up and X right, from low to high."""
        mx = sum(p[0] for p in ring) / len(ring)
        mz = sum(p[1] for p in ring) / len(ring)
        up = [(mx + (x - mx) * top, high, mz + (z - mz) * top) for x, z in ring]
        down = [(x, low, z) for x, z in ring]
        if turn:
            up, down = [turn(p) for p in up], [turn(p) for p in down]
        n = len(ring)
        if top > .01:
            self.face(up, colour)
        self.face(down[::-1], colour)
        for i in range(n):
            j = (i + 1) % n
            side = [down[i], down[j], up[j], up[i]] if top > .01 else [down[i], down[j], up[j]]
            self.face(side, colour)

    def net(self, rows, colours, closed=False):
        """Rows of points; a face has its front up when rows go on along +Z and points along +X."""
        first, wide = len(self.pos), len(rows[0])
        flat = [p for row in rows for p in row]
        nor = [[0., 0., 0.] for _ in flat]
        for r in range(len(rows) if closed else len(rows) - 1):
            for c in range(wide - 1):
                a, b = r * wide + c, r * wide + c + 1
                d, e = ((r + 1) % len(rows)) * wide + c, ((r + 1) % len(rows)) * wide + c + 1
                for tri in ((a, d, b), (b, d, e)):
                    n = cross(sub(flat[tri[1]], flat[tri[0]]), sub(flat[tri[2]], flat[tri[0]]))
                    for i in tri:
                        for k in range(3):
                            nor[i][k] += n[k]
                    self.idx += [first + i for i in tri]
        self.pos += flat
        self.nor += [unit(n) for n in nor]
        self.col += [c for row in colours for c in row]

    def write(self, name):
        n = len(self.pos)
        wide = n > 65535
        data = b"".join(struct.pack("<3f", *p) for p in self.pos) + b"".join(struct.pack("<3f", *p) for p in self.nor)
        data += b"".join(struct.pack("<4f", *c, 1.) for c in self.col)
        data += b"".join(struct.pack("<I" if wide else "<H", i) for i in self.idx)
        sizes = [12 * n, 12 * n, 16 * n, (4 if wide else 2) * len(self.idx)]
        views = [{"buffer": 0, "byteOffset": sum(sizes[:i]), "byteLength": s, "target": 34963 if i == 3 else 34962}
                 for i, s in enumerate(sizes)]
        low, high = ([f(p[i] for p in self.pos) for i in range(3)] for f in (min, max))
        content = {
            "asset": {"version": "2.0", "generator": "make_tracks.py"}, "scene": 0, "scenes": [{"nodes": [0]}],
            "nodes": [{"name": name, "mesh": 0}],
            "materials": [{"name": "paint", "pbrMetallicRoughness": {"metallicFactor": 0, "roughnessFactor": 1}}],
            "meshes": [{"name": name, "primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "COLOR_0": 2},
                                                      "indices": 3, "material": 0}]}],
            "accessors": [{"bufferView": 0, "componentType": 5126, "count": n, "type": "VEC3", "min": low,
                           "max": high}] + [
                {"bufferView": i, "componentType": 5126, "count": n, "type": t} for i, t in ((1, "VEC3"), (2, "VEC4"))
            ] + [{"bufferView": 3, "componentType": 5125 if wide else 5123, "count": len(self.idx),
                  "type": "SCALAR"}],
            "bufferViews": views, "buffers": [{"byteLength": len(data)}]}
        head = json.dumps(content, separators=(",", ":")).encode()
        head += b" " * (-len(head) % 4)
        data += b"\0" * (-len(data) % 4)
        path = os.path.join(ASSETS, "models", name + ".glb")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(struct.pack("<4sII", b"glTF", 2, 28 + len(head) + len(data)))
            f.write(struct.pack("<I4s", len(head), b"JSON") + head + struct.pack("<I4s", len(data), b"BIN\0") + data)
        print("%-16s %6d triangles" % (name, len(self.idx) // 3))


def sub(a, b):
    return a[0] - b[0], a[1] - b[1], a[2] - b[2]


def cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def unit(a):
    size = math.sqrt(a[0] ** 2 + a[1] ** 2 + a[2] ** 2) or 1.
    return a[0] / size, a[1] / size, a[2] / size


def shade(colour, by):
    return tuple(min(1., max(0., v * by)) for v in colour)


def mix(a, b, t):
    return tuple(x + (y - x) * t for x, y in zip(a, b))


def smooth(low, high, v):
    t = min(1., max(0., (v - low) / (high - low)))
    return t * t * (3 - 2 * t)


def noise(x, z, seed=0):
    def at(i, k):
        h = (i * 374761393 + k * 668265263 + seed * 1442695041) & 0xffffffff
        h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff
        return ((h ^ (h >> 16)) & 0xffff) / 65535.
    i, k = math.floor(x), math.floor(z)
    u, v = smooth(0, 1, x - i), smooth(0, 1, z - k)
    a, b = at(i, k) + (at(i + 1, k) - at(i, k)) * u, at(i, k + 1) + (at(i + 1, k + 1) - at(i, k + 1)) * u
    return a + (b - a) * v


# ---- The way, as kit.vehicle's Track goes through the points -----------------------------------------------------------

def points_of(name):
    path = os.path.join(ASSETS, "maps", name + ".map.json")
    if not os.path.exists(path):
        return TRACKS[name]
    with open(path, encoding="utf-8") as f:
        objects = json.load(f)["objects"]
    points = [(o.get("set", {}), o["position"]) for o in objects if o.get("prefab") == "prefab.track-point"]
    out = [(s.get("TrackPoint.order", 0), (*at, s.get("TrackPoint.halfWidth", 5.0))) for s, at in points]
    return [p for _, p in sorted(out)]


def way(points, every=2.0):
    """Places about every two metres: x, y, z, half width, and right of the way (x, z)."""
    n, fine = len(points), []
    for i in range(n):
        a, b, c, d = (points[(i + k) % n] for k in (-1, 0, 1, 2))
        for k in range(40):
            t = k / 40.
            fine.append(tuple(.5 * (2 * q + (r - p) * t + (2 * p - 5 * q + 4 * r - s) * t * t
                                    + (3 * q - p - 3 * r + s) * t ** 3) for p, q, r, s in
                              zip(a[:3], b[:3], c[:3], d[:3])) + (b[3] + (c[3] - b[3]) * t,))
    fine.append(fine[0])
    lengths = [math.dist(p[:3], q[:3]) for p, q in zip(fine, fine[1:])]
    count = round(sum(lengths) / every)
    step, out, at, before = sum(lengths) / count, [], 0, 0.
    for i in range(count):
        while before + lengths[at] < i * step:
            before += lengths[at]
            at += 1
        t = (i * step - before) / lengths[at]
        out.append(mix(fine[at], fine[at + 1], t))
    done = []
    for i, p in enumerate(out):
        a, b = out[i - 1], out[(i + 1) % count]
        dx, dz = b[0] - a[0], b[2] - a[2]
        size = math.hypot(dx, dz)
        done.append((*p, -dz / size, dx / size))
    return done, step


def bend_at(line, i, step, over=3):
    n = len(line)
    p, q, r = line[(i - over) % n], line[i], line[(i + over) % n]
    ax, az, bx, bz = q[0] - p[0], q[2] - p[2], r[0] - q[0], r[2] - q[2]
    return math.atan2(ax * bz - az * bx, ax * bx + az * bz) / (over * step)


class Near:
    """The nearest place of the way, quickly."""

    def __init__(self, line, cell=12.):
        self.line, self.cell, self.cells = line, cell, {}
        for i, p in enumerate(line):
            self.cells.setdefault((int(p[0] // cell), int(p[2] // cell)), []).append(i)

    def __call__(self, x, z, reach=3):
        """(metres from the middle, index), or (big, None)."""
        cx, cz, best = int(x // self.cell), int(z // self.cell), (999., None)
        for i in range(cx - reach, cx + reach + 1):
            for k in range(cz - reach, cz + reach + 1):
                for j in self.cells.get((i, k), ()):
                    best = min(best, (math.hypot(x - self.line[j][0], z - self.line[j][2]), j))
        return best


# ---- One track -------------------------------------------------------------------------------------------------------

def side(p, by, up=0.):
    return p[0] + p[4] * by, p[1] + up, p[2] + p[5] * by


def road(name, line, step):
    mesh = Mesh()
    kerbs = []
    for i in range(len(line)):
        tight = max(abs(bend_at(line, (i + k) % len(line), step)) for k in range(-4, 5))
        kerbs.append(tight > .012)
    n = len(line)
    # Right is -X when it goes along +Z, so from right to left is along +X.
    for part, (a, b) in enumerate((("half", "edge"), ("edge", "-edge"), ("-edge", "-half"))):
        rows, colours = [], []
        for i, p in enumerate(line):
            ends = [{"half": p[3], "edge": p[3] - .55}[e.strip("-")] * (-1 if e[0] == "-" else 1) for e in (a, b)]
            if part == 1:
                between = [ends[0], .09, .0899, -.0899, -.09, ends[1]]
                rows.append([side(p, s) for s in between])
                dash = LINE if i % 6 < 2 else ROAD
                dirt = shade(ROAD, .93 + .14 * noise(p[0] / 7, p[2] / 7))
                colours.append([dirt, dirt, dash, dash, dirt, dirt])
            else:
                rows.append([side(p, s, .05 if kerbs[i] and abs(s) == p[3] else .0) for s in ends])
                colour = (RED if i // 2 % 2 else WHITE) if kerbs[i] else LINE if part == 0 or part == 2 else ROAD
                colours.append([colour, colour])
        mesh.net(rows, colours, closed=True)
    # The line of start and finish, chequered.
    p = line[0]
    ahead = unit((line[1][0] - p[0], line[1][1] - p[1], line[1][2] - p[2]))
    cells = 12
    for r in range(2):
        for c in range(cells):
            w = p[3] - .6
            s0, s1 = w - 2 * w * c / cells, w - 2 * w * (c + 1) / cells
            low, high = [tuple(v + ahead[k] * (r + d) * .7 for k, v in enumerate(side(p, s, .02))) for s, d in
                         ((s0, 0), (s1, 1))], None
            corners = [tuple(v + ahead[k] * (r + d) * .7 for k, v in enumerate(side(p, s, .02)))
                       for s, d in ((s0, 0), (s0, 1), (s1, 1), (s1, 0))]
            mesh.face(corners, WHITE if (r + c) % 2 else BLACK)
    mesh.write("road-" + name)


def ground(name, x, z, near):
    """The land's height away from the road, and its colour."""
    if name == "harbour":
        sea = smooth(-34, -50, x)           # to the west lies the harbour
        low = -.25 + .5 * noise(x / 17, z / 17, 1) * (1 - sea)
        hills = 9 * smooth(170, 230, x) * noise(x / 40, z / 40, 2) + 8 * smooth(185, 240, abs(z - 20))
        return low + hills - 4.5 * sea
    d, i = near(x, z, 6)
    base = near.line[i][1] if i is not None else 6.
    rise = smooth(14, 55, d)
    return base + rise * (16 * noise(x / 34, z / 34, 3) - 3) + 1.2 * noise(x / 9, z / 9, 4) * smooth(9, 20, d)


def land(name, line):
    near = Near(line)
    xs, zs = [p[0] for p in line], [p[2] for p in line]
    cell, margin = 4., 72.
    x0, x1, z0, z1 = min(xs) - margin, max(xs) + margin, min(zs) - margin, max(zs) + margin
    grass = (.36, .53, .27) if name == "harbour" else (.30, .43, .24)
    heights, rows, colours = {}, [], []
    nx, nz = int((x1 - x0) / cell), int((z1 - z0) / cell)
    for k in range(nz + 1):
        row, tint = [], []
        for i in range(nx + 1):
            x, z = x0 + i * cell, z0 + k * cell
            far = ground(name, x, z, near)
            d, j = near(x, z)
            y = far
            if j is not None:
                p = line[j]
                flat = p[3] + VERGE + 1.5
                y = p[1] - .35 + (far - p[1] + .35) * smooth(flat, flat + 14, d)
            heights[i, k] = y
            row.append((x, y, z))
            colour = shade(grass, .85 + .35 * noise(x / 11, z / 11, 5))
            if name == "harbour" and x < -36:
                colour = mix(colour, (.70, .64, .48), smooth(-36, -42, x))
            if name == "pass":
                colour = mix(colour, (.42, .40, .38), smooth(18, 25, y))
            tint.append(colour)
        rows.append(row)
        colours.append(tint)
    mesh = Mesh()
    mesh.net(rows, colours)
    # A strip beside the road that hides where the land's coarse net goes under it.
    for s in (1, -1):
        strip, tint = [], []
        for p in line:
            cut = [(p[3], -.0), (p[3] + 1.2, -.06), (p[3] + VERGE + .8, -.12), (p[3] + VERGE + 3.5, -1.1)]
            row = [side(p, s * w, up) for w, up in cut]
            green = [shade(grass, .85 + .35 * noise(q[0] / 11, q[2] / 11, 5)) for q in row]
            strip.append(row if s == 1 else row[::-1])
            tint.append(green if s == 1 else green[::-1])
        # To the right lies -X: the outer edge first.
        strip = [r[::-1] if s == 1 else r[::-1] for r in strip]
        tint = [r[::-1] if s == 1 else r[::-1] for r in tint]
        mesh.net(strip, tint, closed=True)
    mesh.write("land-" + name)

    def height(x, z):
        i, k = (x - x0) / cell, (z - z0) / cell
        a, b = min(nx - 1, max(0, int(i))), min(nz - 1, max(0, int(k)))
        u, v = i - a, k - b
        return ((heights[a, b] * (1 - u) + heights[a + 1, b] * u) * (1 - v)
                + (heights[a, b + 1] * (1 - u) + heights[a + 1, b + 1] * u) * v)
    return near, height, (x0, x1, z0, z1)


def walls(name, line, near):
    """Barriers on both sides, but none where another piece of the road is as near."""
    mesh = Mesh()
    n = len(line)
    for s in (1, -1):
        off = [p[3] + VERGE for p in line]
        stands = []
        for i, p in enumerate(line):
            q = side(p, s * off[i])
            d, j = near(q[0], q[2])
            apart = min((j - i) % n, (i - j) % n)
            stands.append(d > off[i] - 1.2 or apart < 6)
        for i in range(0, n, 2):
            j, m = (i + 2) % n, (i + 1) % n
            if not (stands[i] and stands[j] and stands[m]):
                continue
            a, b = line[i], line[j]
            colour = RED if i // 2 % 4 == 0 else WHITE
            inner, outer = s * off[i], s * (off[i] + .35)
            inner2, outer2 = s * off[j], s * (off[j] + .35)
            top, low = .85, -.5
            quads = [[side(a, inner, low), side(b, inner2, low), side(b, inner2, top), side(a, inner, top)],
                     [side(a, inner, top), side(b, inner2, top), side(b, outer2, top), side(a, outer, top)],
                     [side(b, outer2, low), side(a, outer, low), side(a, outer, top), side(b, outer2, top)]]
            for q in quads:
                mesh.face(q if s == -1 else q[::-1], colour)
    mesh.write("walls-" + name)


def tree(mesh, x, y, z, size, rnd, pine):
    turn = rnd.uniform(0, 1.)
    ring = lambda r, n=6: [(x + r * math.sin(math.tau * (i + turn) / n), z + r * math.cos(math.tau * (i + turn) / n))
                           for i in range(n)][::1]
    mesh.prism(ring(.16 * size, 5), y - .4, y + 1.1 * size, WOOD)
    if pine:
        green = shade((.17, .34, .22), rnd.uniform(.85, 1.2))
        for low, r, high in ((.9, 1.25, 2.6), (1.9, .95, 3.5), (2.8, .62, 4.4)):
            mesh.prism(ring(r * size), y + low * size, y + high * size, green, top=0.)
    else:
        green = shade((.35, .56, .25), rnd.uniform(.85, 1.15))
        mesh.prism(ring(1.0 * size), y + .9 * size, y + 1.7 * size, shade(green, .9), top=1.3)
        mesh.prism(ring(1.3 * size), y + 1.7 * size, y + 3.0 * size, green, top=.45)


def decor(name, line, near, height, area):
    mesh, rnd = Mesh(), random.Random(7)
    x0, x1, z0, z1 = area
    want = 150 if name == "harbour" else 330
    placed = []
    while len(placed) < want:
        x, z = rnd.uniform(x0 + 4, x1 - 4), rnd.uniform(z0 + 4, z1 - 4)
        d, j = near(x, z)
        if d < 6.5 + VERGE + 3 or d > 62 and name == "harbour" or name == "harbour" and x < -20:
            continue
        if any(math.hypot(x - a, z - b) < 4 for a, b in placed):
            continue
        placed.append((x, z))
        tree(mesh, x, height(x, z), z, rnd.uniform(1.2, 2.1), rnd, name == "pass" or rnd.random() < .15)
    if name == "harbour":
        paint = [(.72, .30, .20), (.22, .42, .58), (.80, .62, .25), (.35, .50, .38)]
        for i in range(9):                       # containers on the quay
            z = -78 + i * 19
            for k in range(rnd.choice((1, 2, 3))):
                c = rnd.choice(paint)
                x = -26 + rnd.uniform(-1, 1)
                mesh.box((x - 1.3, -.2 + 2.6 * k, z - 3), (x + 1.3, 2.35 + 2.6 * k, z + 3), shade(c, 1 - .06 * k))
        for i, (x, z, w, d, h) in enumerate(((48, 78, 20, 12, 8), (36, 20, 14, 22, 7), (40, -38, 24, 14, 9),
                                             (78, -52, 12, 12, 6), (162, 60, 16, 30, 11), (160, -30, 14, 24, 9))):
            dd = min(near(x + a * w / 2, z + b * d / 2)[0] for a in (-1, 0, 1) for b in (-1, 0, 1))
            if dd < 13:
                print("  a hall is %.0f m from the road: left out" % dd)
                continue
            c = ((.62, .56, .50), (.70, .42, .32), (.50, .56, .62))[i % 3]
            mesh.box((x - w / 2, -.5, z - d / 2), (x + w / 2, h, z + d / 2), c)
            mesh.box((x - w / 2 - .3, h, z - d / 2 - .3), (x + w / 2 + .3, h + .5, z + d / 2 + .3), shade(c, .7))
            for k in range(int(w // 4)):
                a = x - w / 2 + 1.2 + k * 4
                mesh.box((a, h * .55, z - d / 2 - .06), (a + 2, h * .75, z + d / 2 + .06), (.20, .26, .32))
        for z in (-60, 30, 95):                  # cranes over the water
            c = (.85, .55, .15)
            for a, b in ((-34, -3), (-34, 3), (-41, -3), (-41, 3)):
                mesh.box((a - .3, -4, z + b - .3), (a + .3, 13, z + b + .3), c)
            mesh.box((-41.5, 13, z - 3.5), (-33.5, 14, z + 3.5), shade(c, .85))
            mesh.box((-58, 14, z - .6), (-26, 15.2, z + .6), c)
            mesh.box((-38.5, 15.2, z - 1.4), (-35.5, 18, z + 1.4), shade(c, .8))
    # A gate over the line.
    p = line[0]
    for s in (1, -1):
        q = side(p, s * (p[3] + 1.4))
        mesh.box((q[0] - .2, q[1] - .5, q[2] - .2), (q[0] + .2, q[1] + 5.4, q[2] + .2), DARK)
    a, b = side(p, p[3] + 1.6), side(p, -p[3] - 1.6)
    low, high = (min(a[0], b[0]), p[1] + 5.0, p[2] - .15), (max(a[0], b[0]), p[1] + 6.1, p[2] + .15)
    mesh.box(low, high, RED)
    parts = 14
    for i in range(parts):
        x = low[0] + (high[0] - low[0]) * i / parts
        mesh.box((x, low[1] + .25 + .3 * (i % 2), low[2] - .02), (x + (high[0] - low[0]) / parts, low[1] + .55
                 + .3 * (i % 2), high[2] + .02), WHITE)
    mesh.write("decor-" + name)
    if name == "harbour":
        sea = Mesh()
        sea.face([(-400, -1.6, -400), (-400, -1.6, 400), (-30, -1.6, 400), (-30, -1.6, -400)], (.16, .36, .46))
        sea.write("sea")


# ---- Cars ------------------------------------------------------------------------------------------------------------

COLOURS = {"red": (.80, .16, .13), "blue": (.15, .36, .75), "yellow": (.93, .72, .12), "green": (.18, .55, .30),
           "white": (.88, .89, .90), "orange": (.93, .42, .10)}


def body(name, paint):
    mesh = Mesh()
    dark, glass = shade(paint, .72), (.16, .20, .25)

    def profile(corners, x0, x1, colour):
        """(z, y) corners, along the bottom to the front first, drawn out from x0 to x1."""
        mesh.face([(x1, y, z) for z, y in corners][::-1], colour)
        mesh.face([(x0, y, z) for z, y in corners], colour)
        for (z, y), (z2, y2) in zip(corners, corners[1:] + corners[:1]):
            mesh.face([(x0, y2, z2), (x0, y, z), (x1, y, z), (x1, y2, z2)], colour)
    low = [(-1.95, .28), (1.95, .28), (2.0, .52), (1.15, .78), (-1.9, .86), (-2.0, .6)]
    profile(low, -.82, .82, paint)
    cabin = [(-1.45, .84), (.95, .78), (.25, 1.24), (-1.0, 1.26)]
    profile(cabin, -.66, .66, glass)
    roof = [(-1.05, 1.24), (.3, 1.22), (.2, 1.30), (-.95, 1.32)]
    profile(roof, -.62, .62, paint)
    for x in (-.86, .78):
        mesh.box((x, .24, -.85), (x + .08, .42, .85), dark)
    for s in (-1, 1):
        for z in (1.25, -1.25):
            mesh.box((s * .82 - .06, .62, z - .46), (s * .82 + .06, .74, z + .46), dark)
        mesh.box((s * .55 - .18, .52, 1.9), (s * .55 + .18, .64, 2.0), (.95, .93, .80))
        mesh.box((s * .58 - .16, .60, -2.02), (s * .58 + .16, .72, -1.94), (.75, .08, .06))
        mesh.box((s * .5 - .05, .84, -1.85), (s * .5 + .05, 1.1, -1.7), DARK)
    mesh.box((-.8, 1.08, -1.98), (.8, 1.14, -1.62), dark)
    for (z, y), (z2, y2) in (((.95, .79), (1.15, .785)), ((1.15, .785), (2.0, .525))):
        mesh.face([(-.14, y, z), (-.14, y2, z2), (.14, y2, z2), (.14, y, z)], WHITE)
    mesh.box((-.13, 1.30, -.85), (.13, 1.335, .16), WHITE)
    mesh.box((-.75, .30, 1.94), (.75, .40, 2.06), DARK)
    mesh.write("car-" + name)


def wheel():
    mesh = Mesh()
    n, r, w = 12, .35, .13
    at = lambda i, q: (q * math.sin(math.tau * i / n), q * math.cos(math.tau * i / n))
    for i in range(n):
        (y, z), (y2, z2) = at(i, r), at(i + 1, r)
        (a, b), (a2, b2) = at(i, .21), at(i + 1, .21)
        mesh.face([(-w, y, z), (w, y, z), (w, y2, z2), (-w, y2, z2)], BLACK)
        for s in (-1, 1):
            ring = [(s * w, y, z), (s * w, a, b), (s * w, a2, b2), (s * w, y2, z2)]
            hub = [(s * (w - .02), a, b), (s * (w - .02), 0, 0), (s * (w - .02), a2, b2)]
            spoke = STONE if i % 3 else DARK
            mesh.face(ring if s > 0 else ring[::-1], (.13, .13, .14))
            mesh.face(hub if s > 0 else hub[::-1], spoke)
    mesh.write("wheel")


def ramp():
    mesh = Mesh()
    w, long, high = 5.0, 9.0, 1.1
    a, b, c, d = (-w, 0, 0), (w, 0, 0), (w, high, long), (-w, high, long)
    mesh.face([a, d, c, b], (.80, .62, .20))
    mesh.face([d, (-w, -.3, long), (w, -.3, long), c], DARK)
    mesh.face([a, (-w, -.3, long), d], WOOD)
    mesh.face([b, c, (w, -.3, long)], WOOD)
    for i in range(4):
        z = 1.2 + i * 2
        y = high * z / long + .012
        y2 = high * (z + .8) / long + .012
        mesh.face([(-w * .8, y, z), (0, y2 + high * .8 / long, z + 1.6 - .8 + .8), (0, y2, z + .8 - .8 + .0 + .8),
                   ][::-1], WHITE)
    mesh.write("ramp")


# ---- Data ------------------------------------------------------------------------------------------------------------

def prefab(name, components, children=()):
    content = {"version": 1, "components": components}
    if children:
        content["children"] = [{"name": n, "position": at, "components": c} for n, at, c in children]
    text("prefabs/%s.json" % name, json.dumps(content, indent=1) + "\n")


def painted(name, **more):
    return {"asset": "model." + name, "material": "material.paint", **more}


def prefabs():
    for name in TRACKS:
        prefab("road-" + name, {"Transform": {}, "Model": painted("road-" + name), "RigidBody": {
            "type": "STATIC", "shape": "MESH", "model": "model.road-" + name}, "Surface": {}})
        prefab("land-" + name, {"Transform": {}, "Model": painted("land-" + name), "RigidBody": {
            "type": "STATIC", "shape": "MESH", "model": "model.land-" + name}, "Surface": {"grip": .62, "drag": .35}})
        prefab("walls-" + name, {"Transform": {}, "Model": painted("walls-" + name), "RigidBody": {
            "type": "STATIC", "shape": "MESH", "model": "model.walls-" + name, "friction": .1, "layer": 2}})
        prefab("decor-" + name, {"Transform": {}, "Model": painted("decor-" + name)})
    prefab("sea", {"Transform": {}, "Model": painted("sea")})
    prefab("ramp", {"Transform": {}, "Model": painted("ramp"), "RigidBody": {
        "type": "STATIC", "shape": "MESH", "model": "model.ramp"}, "Surface": {}})
    prefab("track-point", {"Transform": {}, "TrackPoint": {}})
    for name in COLOURS:
        wheels = []
        for which, x, z in (("front-left", .74, 1.25), ("front-right", -.74, 1.25), ("back-left", .74, -1.25),
                            ("back-right", -.74, -1.25)):
            front = z > 0
            wheels.append((which, [x, .35, z], {"Model": painted("wheel"),
                                   "Wheel": {"steers": front, "handBrake": not front, "grip": 1.8 if front else 1.9}}))
        prefab("car-" + name, {
            "Transform": {}, "Model": painted("car-" + name), "RigidBody": {
                "type": "DYNAMIC", "halfExtents": [.82, .3, 1.98], "offset": [0, .62, 0], "mass": 900,
                "friction": .15, "bounce": .1, "linearDamping": 0, "angularDamping": .6, "layer": 1, "hitSpeed": 2.5},
            "Vehicle": {"power": 9.5, "topSpeed": 42}, "VehicleControl": {}, "Racer": {},
            "SoundEmitter": {"sound": "sound.engine", "volume": .4, "playing": False}}, wheels + [
                ("tyres", [0, .3, 0], {"SoundEmitter": {"sound": "sound.tyres", "volume": 0, "playing": False}})])


def files():
    text("materials/paint.material.json", '{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0 } }\n')
    for name, sky, sun, ambient, fog in (
            ("day", ("#3f86d6", "#d6e9f2", "#8fa88c"), (55, 48, "#fff1d6", 2.3), ("#c4daf2", "#8f9a70", .6), (120, 420)),
            ("evening", ("#54629c", "#f3b283", "#6f6a60"), (285, 17, "#ffb070", 2.0), ("#a9a6cc", "#7a6e5e", .6),
             (70, 330))):
        text("environments/%s.env.json" % name, json.dumps({
            "version": 2, "sky": dict(zip(("top", "horizon", "ground"), sky)),
            "sun": dict(zip(("yaw", "pitch", "color", "intensity"), sun)), "shadows": {"distance": 70},
            "ambient": dict(zip(("sky", "ground", "intensity"), ambient)),
            "fog": {"color": "sky", "start": fog[0], "end": fog[1]}}, indent=1) + "\n")
    text("effects/smoke.effect.json", """{ "version": 2, "maxDistance": 60,
  "emitters": [
    { "name": "smoke", "bursts": [[0, 1]], "shape": { "type": "cone", "radius": 0.1, "angle": 35 },
      "lifetime": [0.5, 0.9], "speed": [0.3, 0.8], "size": { "value": [0.7, 1.1], "curve": [[0, 0.4], [1, 1]] },
      "color": { "gradient": [[0, "#e8e8e8"], [1, "#ffffff"]] }, "alpha": { "curve": [[0, 0.35], [1, 0]] },
      "spin": [-60, 60], "soft": 0.3 } ] }
""")
    for code in TEXTS:
        text("strings/%s.json" % code, json.dumps(
            {"version": 1, "language": code, "strings": TEXTS[code]}, indent=1, ensure_ascii=False) + "\n")
    text("input.json", """{ "version": 1,
  "contexts": {
    "gameplay": {
      "actions": { "gas": ["W", "UP", "PAD_R2"], "brake": ["S", "DOWN", "PAD_L2"], "handbrake": ["SPACE", "PAD_A"],
                   "view": ["C", "PAD_Y"], "back": ["B", "PAD_X"], "reset": ["R", "PAD_BACK"],
                   "pause": ["ESCAPE", "BACK", "PAD_START"] },
      "axes": {
        "steer": { "left": ["A", "LEFT", "PAD_LSTICK_LEFT"], "right": ["D", "RIGHT", "PAD_LSTICK_RIGHT"],
                   "up": ["PAD_LSTICK_UP"], "down": ["PAD_LSTICK_DOWN"] } } },
    "ui": {
      "actions": { "ui_confirm": ["ENTER", "SPACE", "PAD_A"], "ui_back": ["ESCAPE", "BACK", "PAD_B"] },
      "axes": { "ui_nav": { "left": ["LEFT", "A", "PAD_LEFT", "PAD_LSTICK_LEFT"],
                            "right": ["RIGHT", "D", "PAD_RIGHT", "PAD_LSTICK_RIGHT"],
                            "up": ["UP", "W", "PAD_UP", "PAD_LSTICK_UP"],
                            "down": ["DOWN", "S", "PAD_DOWN", "PAD_LSTICK_DOWN"] } } } },
  "touchControls": {
    "joystick": { "axis": "steer", "mode": "floating" },
    "buttons": [ { "action": "gas", "label": "Gas", "x": 68, "y": 140, "radius": 44 },
                 { "action": "brake", "label": "Brake", "x": 165, "y": 80, "radius": 40 },
                 { "action": "handbrake", "label": "Drift", "x": 72, "y": 48, "radius": 30 },
                 { "action": "reset", "label": "Reset", "x": 160, "y": -40, "radius": 24 },
                 { "action": "view", "label": "View", "x": 100, "y": -40, "radius": 24 },
                 { "action": "pause", "label": "II", "x": 40, "y": -40, "radius": 24 } ] } }
""")


TEXTS = {
    "en": {"map.harbour": "Harbour Ring", "map.pass": "Pine Pass", "title": "Races", "race": "Race", "track": "Track",
           "car": "Car", "laps": "Laps", "skill": "Drivers", "autogas": "Gas by itself", "on": "on", "off": "off",
           "car.0": "Even", "car.1": "Fast", "car.2": "Grippy", "skill.0": "Gentle", "skill.1": "Good",
           "skill.2": "Hard", "pause": "Pause", "resume": "Go on", "again": "Start again", "menu": "Menu",
           "quality": "Picture", "quality.low": "Low", "quality.medium": "Medium", "quality.high": "High",
           "lap": "Lap {0}/{1}", "best": "Best {0}", "last": "Last {0}", "go": "Go!", "wrong": "Wrong way!",
           "cut": "Left out a part: press {0}", "result": "Result", "you": "You", "newbest": "New best lap: {0}",
           "besttrack": "Best lap: {0}", "none": "none yet", "language": "Language: English",
           "buttons": "Move the buttons", "quit": "Quit", "driver.0": "Ada", "driver.1": "Bo", "driver.2": "Cleo",
           "driver.3": "Dov", "driver.4": "Esme"},
    "de": {"map.harbour": "Hafenring", "map.pass": "Kiefernpass", "title": "Rennen", "race": "Rennen starten",
           "track": "Strecke", "car": "Wagen", "laps": "Runden", "skill": "Gegner", "autogas": "Gas von selbst",
           "on": "an", "off": "aus", "car.0": "Ausgewogen", "car.1": "Schnell", "car.2": "Griffig",
           "skill.0": "Sanft", "skill.1": "Gut", "skill.2": "Hart", "pause": "Pause", "resume": "Weiter",
           "again": "Neu starten", "menu": "Menü", "quality": "Bild", "quality.low": "Niedrig",
           "quality.medium": "Mittel", "quality.high": "Hoch", "lap": "Runde {0}/{1}", "best": "Beste {0}",
           "last": "Letzte {0}", "go": "Los!", "wrong": "Falsche Richtung!", "cut": "Teil ausgelassen: {0} drücken",
           "result": "Ergebnis", "you": "Du", "newbest": "Neue beste Runde: {0}", "besttrack": "Beste Runde: {0}",
           "none": "noch keine",
           "language": "Sprache: Deutsch", "buttons": "Knöpfe verschieben", "quit": "Beenden", "driver.0": "Ada", "driver.1": "Bo", "driver.2": "Cleo", "driver.3": "Dov",
           "driver.4": "Esme"}}


RATE = 22050


def sound(name, samples):
    peak = max(abs(s) for s in samples)
    path = os.path.join(ASSETS, "sounds", name + ".wav")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(s / peak * .8 * 32767)) for s in samples))


def sounds():
    rnd = random.Random(3)
    # An engine: whole turns, so that the loop has no seam. Four beats a turn, one of them stronger.
    turns, f = 40, 45.
    n = int(RATE * turns / f)
    engine, rough = [], [rnd.uniform(.85, 1.15) for _ in range(turns * 4)]
    for i in range(n):
        beat = i * turns * 4 / n
        t = beat % 1.
        kick = math.exp(-5 * t) * math.sin(math.tau * 1.5 * t) * rough[int(beat) % len(rough)]
        engine.append(kick * (1.25 if int(beat) % 4 == 0 else 1.) + .25 * math.sin(math.tau * beat / 2))
    sound("engine", engine)
    # Tyres: noise around two pitches, faded into its own beginning.
    n, fade, low, band = RATE, RATE // 5, 0., 0.
    raw = []
    for i in range(n + fade):
        low += (rnd.uniform(-1, 1) - low) * .5
        band = .97 * band + low * .1
        raw.append(math.sin(math.tau * 880 * i / RATE + 2.2 * band) * .6 + math.sin(math.tau * 1130 * i / RATE
                   + 3 * low) * .3 + low * .25)
    sound("tyres", [raw[i] * min(1., i / fade) + (raw[n + i] * (1 - i / fade) if i < fade else 0) for i in range(n)])
    low, bump = 0., []
    for i in range(int(RATE * .3)):
        t = i / RATE
        low += (rnd.uniform(-1, 1) - low) * .25
        bump.append((math.sin(math.tau * (95 - 120 * t) * t) + 1.3 * low) * math.exp(-t * 16))
    sound("bump", bump)
    for name, f, long in (("beep", 520, .16), ("go", 1040, .5)):
        sound(name, [math.sin(math.tau * f * i / RATE) * min(1., i / 100, (long * RATE - i) / 800)
                     for i in range(int(long * RATE))])


def levels():
    for name in TRACKS:
        points = points_of(name)
        line, step = way(points)
        tight = max(abs(bend_at(line, i, step)) for i in range(len(line)))
        print("%s: %.0f m, the tightest bend has a radius of %.0f m" % (name, step * len(line), 1 / tight))
        road(name, line, step)
        near, height, area = land(name, line)
        walls(name, line, near)
        decor(name, line, near, height, area)
        put = lambda n, prefab, at=(0, 0, 0), yaw=0, **sets: {
            "name": n, "prefab": "prefab." + prefab, "position": [round(v, 3) for v in at],
            "rotation": [round(yaw, 1), 0, 0], "scale": 1, **({"set": sets["sets"]} if sets else {})}
        objects = [put(each, each + "-" + name) for each in ("road", "land", "walls", "decor")]
        if name == "harbour":
            objects.append(put("sea", "sea"))
        else:
            i = round(34 / step)
            p, q = line[i], line[i + 1]
            objects.append(put("ramp", "ramp", (p[0], p[1] - .02, p[2]),
                               math.degrees(math.atan2(q[0] - p[0], q[2] - p[2]))))
        for i, p in enumerate(points):
            objects.append(put("point-%02d" % i, "track-point", p[:3],
                               sets={"TrackPoint.order": i, "TrackPoint.halfWidth": p[3]}))
        text("maps/%s.map.json" % name, '{\n  "version": 5,\n  "environment": "env.%s",\n  "objects": [\n    ' % (
            "day" if name == "harbour" else "evening") + ",\n    ".join(json.dumps(o) for o in objects) + "\n  ]\n}\n")


def manifest():
    kinds = {"environments": ("env", "environment"), "effects": ("effect", "effect"), "maps": ("map", "json"),
             "materials": ("material", "material"), "models": ("model", "model"), "prefabs": ("prefab", "json"),
             "sounds": ("sound", "sound"), "strings": ("strings", "json")}
    rows = [("input.racing", "input.json", "json")]
    for folder, (short, kind) in kinds.items():
        for name in sorted(os.listdir(os.path.join(ASSETS, folder))):
            rows.append((short + "." + name.split(".")[0], folder + "/" + name, kind))
    text("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        '  {"id": "%s", "path": "%s", "type": "%s", "group": "global"}' % r for r in sorted(rows)) + "\n] }\n")


if __name__ == "__main__":
    for each in COLOURS:
        body(each, COLOURS[each])
    wheel()
    ramp()
    prefabs()
    files()
    sounds()
    levels()
    manifest()

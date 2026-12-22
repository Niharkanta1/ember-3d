# Writes the pictures of the editor's ready effects (F3-122) with only the standard library:
#   python make_effect_pictures.py ../../ember-devtools/src/main/resources/ember/editor/effects
# fx-smoke.png: four puffs, 2 x 2, of 64 x 64. fx-flame.png: four flames, 2 x 2. fx-flash.png: one star, 64 x 64.
# fx-rock.png: rock that repeats, 128 x 128, for the ready shader graph "Rock" (F3-119).
import math, os, random, struct, sys, zlib

CELL = 64


def noise(seed):
    r = random.Random(seed)
    grids = [(n, [[r.random() for _ in range(n + 1)] for _ in range(n + 1)]) for n in (4, 8, 16)]

    def at(x, y):
        total = weight = 0.0
        for k, (n, g) in enumerate(grids):
            fx, fy = min(x, 0.9999) * n, min(y, 0.9999) * n
            i, j = int(fx), int(fy)
            u, v = fx - i, fy - j
            u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
            a = g[j][i] * (1 - u) + g[j][i + 1] * u
            b = g[j + 1][i] * (1 - u) + g[j + 1][i + 1] * u
            total += (a * (1 - v) + b * v) / (k + 1)
            weight += 1.0 / (k + 1)
        return total / weight
    return at


def smooth(a, b, x):
    t = max(0.0, min(1.0, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)


def smoke(n, x, y):
    r = math.hypot(x - 0.5, y - 0.5) * 2
    v = n(x, y)
    alpha = smooth(1.0, 0.25, r + (v - 0.5) * 0.9) * smooth(1.0, 0.85, r)
    light = 0.62 + 0.38 * smooth(0.25, 0.75, v + (0.5 - y) * 0.3)
    return light, light, light, alpha


def flame(n, x, y):
    up = 1 - y                                   # 0 at the foot
    v = n(x, y)
    middle = 0.5 + (v - 0.5) * 0.35 * up
    wide = 0.36 * math.sqrt(max(0.0, min(1.0, up / 0.25))) * (1 - up) ** 0.7
    d = abs(x - middle) / max(wide, 1e-3)
    alpha = smooth(1.1, 0.3, d + (v - 0.5) * 0.8) * smooth(0.0, 0.3, up) * smooth(0.98, 0.8, up)
    return 1.0, 1.0, 1.0, alpha


def flash(n, x, y):
    dx, dy = (x - 0.5) * 2, (y - 0.5) * 2
    r, a = math.hypot(dx, dy), math.atan2(dy, dx)
    rays = max(0.0, math.cos(a * 3 + 0.4)) ** 6 * 0.75 + max(0.0, math.cos(a * 5 - 1)) ** 10 * 0.45 + 0.22
    alpha = smooth(rays + 0.15, 0.0, r) * smooth(1.0, 0.8, r)
    return 1.0, 1.0, 1.0, alpha


def rock(size):
    """Cracked stone that goes on at the opposite edge."""
    r = random.Random(119)
    points = [(r.random(), r.random(), r.random()) for _ in range(26)]
    grids = [(n, [[r.random() for _ in range(n)] for _ in range(n)]) for n in (8, 16, 32, 64)]

    def at(x, y):
        found = sorted((math.hypot((x - px + 0.5) % 1 - 0.5, (y - py + 0.5) % 1 - 0.5), c) for px, py, c in points)
        rough = 0.0
        for k, (n, g) in enumerate(grids):
            i, j = int(x * n), int(y * n)
            u, v = x * n - i, y * n - j
            a = g[j][i] * (1 - u) + g[j][(i + 1) % n] * u
            b = g[(j + 1) % n][i] * (1 - u) + g[(j + 1) % n][(i + 1) % n] * u
            rough += (a * (1 - v) + b * v) / 2 ** (k + 1)
        light = 0.34 + 0.16 * found[0][1] + 0.34 * (rough - 0.25)
        light *= 0.55 + 0.45 * smooth(0.0, 0.03, found[1][0] - found[0][0] + (rough - 0.5) * 0.03)
        return light, light * 0.97, light * 0.92, 1.0
    return lambda n, x, y: at(x, y)


def write(path, picture, cells, seed, CELL=CELL):
    size = CELL * cells
    noises = [noise(seed + i) for i in range(cells * cells)]
    raw = bytearray()
    for j in range(size):
        raw.append(0)
        for i in range(size):
            n = noises[j // CELL * cells + i // CELL]
            c = picture(n, (i % CELL + 0.5) / CELL, (j % CELL + 0.5) / CELL)
            raw += bytes(int(max(0.0, min(1.0, v)) * 255 + 0.5) for v in c)

    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(bytes(raw), 9)) + chunk(b'IEND', b''))


out = sys.argv[1]
write(os.path.join(out, 'fx-smoke.png'), smoke, 2, 122)
write(os.path.join(out, 'fx-flame.png'), flame, 2, 322)
write(os.path.join(out, 'fx-flash.png'), flash, 1, 522)
write(os.path.join(out, 'fx-rock.png'), rock(128), 1, 0, 128)

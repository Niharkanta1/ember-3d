"""Makes surfaces, marks and skies for semirealistic games (F3-160); runs in Blender, for its numpy, its pictures and its
sky. Called by `gradlew makeSurfaces -Pgame=<game>`, with a job file: {"assets": folder, "only": [names] or []}.

A surface is made as a relief in metres on a square that repeats without a seam, with colour, roughness and metal; the
normals and the occlusion are read off the relief. The same names give the same files again.
"""
import json
import math
import sys
from pathlib import Path

import bpy
import numpy as np

SIZE = 1024
Y, X = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32) / SIZE      # y runs down the picture


# ---- Patterns that repeat at the edges ----

def smooth(a, b, v):
    t = np.clip((v - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def noise(seed, cells, down=None, x=X, y=Y):
    """Gradient noise of -1 to 1 with so many cells across, and down when that is another number."""
    down = down or cells
    angle = np.random.default_rng(seed).uniform(0, 2 * np.pi, (down, cells)).astype(np.float32)
    px, py = (x % 1) * cells, (y % 1) * down
    ix, iy = np.floor(px).astype(int), np.floor(py).astype(int)
    fx, fy = px - ix, py - iy
    u, v = (f * f * f * (f * (f * 6 - 15) + 10) for f in (fx, fy))

    def corner(dx, dy):
        a = angle[(iy + dy) % down, (ix + dx) % cells]
        return np.cos(a) * (fx - dx) + np.sin(a) * (fy - dy)

    top = corner(0, 0) * (1 - u) + corner(1, 0) * u
    bottom = corner(0, 1) * (1 - u) + corner(1, 1) * u
    return (top * (1 - v) + bottom * v) * 1.41


def clouds(seed, cells, octaves=5, down=None, rough=0.5, x=X, y=Y):
    """Several noises, each twice as fine as the one before; about -1 to 1."""
    out, share, total = 0, 1.0, 0.0
    for i in range(octaves):
        out = out + noise(seed + i * 101, cells << i, (down or cells) << i, x, y) * share
        total += share
        share *= rough
    return out / total


def stones(seed, cells, x=X, y=Y, keep=0.95):
    """Distance to the nearest point, to the second nearest, and the nearest one's number; in cells."""
    rng = np.random.default_rng(seed)
    at = rng.uniform(0.5 - keep / 2, 0.5 + keep / 2, (cells, cells, 2)).astype(np.float32)
    px, py = (x % 1) * cells, (y % 1) * cells
    ix, iy = np.floor(px).astype(int), np.floor(py).astype(int)
    first, second = np.full(px.shape, 9, np.float32), np.full(px.shape, 9, np.float32)
    number = np.zeros(px.shape, int)
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            cx, cy = (ix + dx) % cells, (iy + dy) % cells
            d = np.hypot(ix + dx + at[cy, cx, 0] - px, iy + dy + at[cy, cx, 1] - py)
            nearer = d < first
            second = np.where(nearer, first, np.minimum(second, d))
            number = np.where(nearer, cy * cells + cx, number)
            first = np.where(nearer, d, first)
    return first, second, number


def each(seed, number, low=0.0, high=1.0):
    """A random number for every number."""
    return np.random.default_rng(seed).uniform(low, high, int(number.max()) + 1).astype(np.float32)[number]


def cracks(seed, cells, width):
    """1 in the thin lines between large stones, bent by noise; broken here and there."""
    x = X + clouds(seed + 1, 8, 4) * 0.02
    y = Y + clouds(seed + 2, 8, 4) * 0.02
    first, second, _ = stones(seed, cells, x, y)
    return (1 - smooth(0, width, second - first)) * smooth(-0.1, 0.15, clouds(seed + 3, 4, 3))


def blurred(a, sigma):
    """Blurred over the edges; sigma in points."""
    f = np.fft.fftfreq(SIZE).astype(np.float32)
    k = np.exp(-2 * (np.pi * sigma) ** 2 * f * f)
    return np.fft.ifft2(np.fft.fft2(a) * k[:, None] * k[None, :]).real.astype(np.float32)


def mixed(a, b, share):
    """Colours or numbers; share 0 gives a."""
    a, b = np.asarray(a, np.float32), np.asarray(b, np.float32)
    share = np.asarray(share, np.float32)
    if a.ndim == 1 or b.ndim == 1 or a.ndim == 3 or b.ndim == 3:
        share = share[..., None]
    return a + (b - a) * share


def rgb(text):
    return np.array([int(text[i:i + 2], 16) / 255 for i in (1, 3, 5)], np.float32)


def shade(color, amount):
    """Brighter or darker by a share."""
    return np.clip(color * (1 + np.asarray(amount, np.float32))[..., None], 0, 1)


# ---- The surfaces: (relief in metres, colour, roughness, metal), and the metres that one picture covers ----

def concrete():
    pits = smooth(0.12, 0.05, stones(3, 40)[0]) * (each(4, stones(3, 40)[2]) > 0.8)
    crack = cracks(5, 3, 0.02)
    grain = clouds(6, 64, 3)
    large = clouds(7, 2, 5)
    height = large * 0.004 + grain * 0.0006 - pits * 0.004 - crack * 0.005
    color = mixed(rgb("#8f8c86"), rgb("#6d6b66"), smooth(-0.3, 0.4, large))
    color = shade(color, grain * 0.12 - pits * 0.35 - crack * 0.5 + clouds(8, 16, 3) * 0.1)
    return height, color, 0.85 + large * 0.08, 0


def floor():
    """Smoothed concrete with joints, oil and tyre marks."""
    joint = np.maximum(smooth(0.004, 0.002, np.abs(X - 0.5)), smooth(0.004, 0.002, np.abs(Y - 0.5)))
    oil = smooth(0.25, 0.5, clouds(21, 3, 4))
    large = clouds(22, 2, 5)
    grain = clouds(23, 128, 2)
    crack = cracks(24, 2, 0.012)
    height = large * 0.0015 + grain * 0.0002 - joint * 0.006 - crack * 0.003
    color = mixed(rgb("#7b7a76"), rgb("#62615e"), smooth(-0.4, 0.4, large))
    color = shade(mixed(color, rgb("#33302c"), oil * 0.7), grain * 0.06 - joint * 0.6 - crack * 0.5)
    return height, color, 0.55 + large * 0.12 - oil * 0.25 + joint * 0.3, 0


def brick():
    rows, across = 16, 6
    row = np.floor(Y * rows)
    x = X * across + (row % 2) * 0.5 + noise(31, 24) * 0.012
    y = Y * rows + noise(32, 24) * 0.03
    number = (row * across + np.floor(x) % across).astype(int)
    inx, iny = x % 1, y % 1
    edge = np.minimum(np.minimum(inx, 1 - inx) * 3.2, np.minimum(iny, 1 - iny))
    solid = smooth(0.05, 0.13, edge + clouds(33, 32, 3) * 0.03)
    grain = clouds(34, 48, 4)
    height = solid * (0.009 + each(35, number, -0.002, 0.002)) + grain * 0.0012
    tone = each(36, number)
    color = mixed(rgb("#8c4a37"), rgb("#6b3529"), tone)
    color = mixed(color, rgb("#9b6a4e"), (each(37, number) > 0.85) * 0.7)
    color = mixed(shade(rgb("#a29a8d"), grain * 0.2), shade(color, grain * 0.25), solid)
    return height, color, mixed(0.95, 0.82 + grain * 0.1, solid), 0


def asphalt():
    first, second, number = stones(41, 96)
    stone = smooth(0.55, 0.2, first)
    large = clouds(42, 2, 4)
    crack = cracks(43, 2, 0.02)
    height = stone * each(44, number, 0.0015, 0.0035) + large * 0.004 - crack * 0.008
    color = mixed(rgb("#2a2a2b"), mixed(rgb("#4d4c4a"), rgb("#77736c"), each(45, number)), stone * 0.75)
    return height, shade(color, large * 0.15 - crack * 0.6), 0.9 - stone * 0.12, 0


def gravel():
    height, color, last = np.zeros_like(X), np.zeros((SIZE, SIZE, 3), np.float32) + rgb("#4a4238"), 0
    for i, cells in enumerate((14, 26, 48)):
        first, second, number = stones(51 + i, cells, X + noise(54, 8) * 0.01, Y + noise(55, 8) * 0.01)
        edge = smooth(0.0, 0.25, second - first) * (each(56 + i, number) > 0.25)
        dome = edge * np.sqrt(np.clip(1 - first * 1.2, 0, 1)) * 0.35 / cells * each(60 + i, number, 0.6, 1.2)
        tone = mixed(rgb("#8a8378"), rgb("#5d574f"), each(63 + i, number))
        top = dome > height
        color = np.where(top[..., None], tone, color)
        height = np.maximum(height, dome)
        last = clouds(66, 64, 3)
    dirt = clouds(67, 4, 5)
    return height * 2 + dirt * 0.004, shade(color, last * 0.18 - smooth(0.01, 0.0, height) * 0.3), 0.92 + last * 0.05, 0


def plaster():
    large, grain = clouds(71, 2, 5), clouds(72, 90, 3)
    crack = cracks(73, 3, 0.012)
    off = smooth(0.32, 0.36, clouds(74, 3, 5))                 # fallen off, the wall shows
    height = grain * 0.0009 + large * 0.002 - crack * 0.003 - off * 0.008
    color = mixed(shade(rgb("#c9c2b2"), large * 0.12), shade(rgb("#8d857a"), grain * 0.3), off)
    streak = smooth(0.1, 0.5, clouds(75, 24, 3, down=2)) * 0.18
    return height, shade(color, grain * 0.05 - crack * 0.5 - streak), 0.9 + off * 0.06, 0


def paint():
    """Painted steel, scratched at places, white so that a tint gives the colour."""
    orange = clouds(81, 200, 2)
    large = clouds(82, 3, 4)
    dirt = smooth(0.0, 0.6, clouds(83, 32, 3, down=2))
    chip = smooth(0.42, 0.46, clouds(84, 12, 5, rough=0.65))
    height = orange * 0.00008 + large * 0.0006 - chip * 0.0005
    color = mixed(shade(rgb("#e8e8e6"), large * 0.06 - dirt * 0.16), rgb("#5a3a28"), chip)
    return height, color, mixed(0.38 + dirt * 0.2 + large * 0.06, 0.85, chip), chip * 0.35


def rust():
    large, fine = clouds(91, 4, 6, rough=0.6), clouds(92, 40, 4)
    flake = smooth(-0.05, 0.08, clouds(93, 10, 6, rough=0.7))
    height = flake * 0.0016 + fine * 0.0008 + large * 0.0015
    color = mixed(rgb("#4a2415"), rgb("#9a4e20"), smooth(-0.4, 0.4, large + fine * 0.5))
    color = mixed(color, rgb("#c27a38"), smooth(0.25, 0.6, fine) * 0.6)
    return height, shade(color, fine * 0.25 - flake * 0.12), 0.88 + fine * 0.1, 0.1


def tread():
    """Steel plate with a raised pattern of bars, worn bright on top."""
    n = 10
    bar = np.zeros_like(X)
    for turn in (0, 1):
        x, y = X * n + turn * 0.5, Y * n + turn * 0.5
        u, v = x % 1 - 0.5, y % 1 - 0.5
        a, b = (u + v, u - v) if turn else (u - v, u + v)
        bar = np.maximum(bar, smooth(0.09, 0.05, np.abs(a) * 0.707 + np.maximum(np.abs(b) * 0.707 - 0.24, 0) * 1.4))
    grain, large = clouds(101, 160, 2, down=20), clouds(102, 3, 5)
    dirt = smooth(-0.1, 0.5, large) * (1 - bar)
    height = bar * 0.0025 + grain * 0.0001
    color = mixed(shade(rgb("#8f9193"), grain * 0.08 + bar * 0.15), rgb("#3c352e"), dirt * 0.75)
    return height, color, 0.42 - bar * 0.12 + dirt * 0.4 + grain * 0.05, 1 - dirt * 0.8


def planks():
    n = 6
    number = np.floor(X * n).astype(int)
    inx = X * n % 1
    y = Y + each(111, number)
    rings = np.sin((clouds(112, n * 4, 3, down=2, y=y) * 1.6 + inx * 0.7) * 26)
    fibre = clouds(113, 192, 2, down=6, y=y)
    gap = smooth(0.03, 0.012, np.minimum(inx, 1 - inx))
    end = smooth(0.003, 0.0015, np.abs((y * 1.0) % 1 - 0.5))
    height = rings * 0.0004 + fibre * 0.0005 - np.maximum(gap, end) * 0.009 + each(114, number, -0.001, 0.001)
    color = mixed(rgb("#7a5a3c"), rgb("#5b4029"), smooth(-0.8, 1.0, rings))
    color = shade(color, each(115, number, -0.2, 0.2) + fibre * 0.2 - np.maximum(gap, end) * 0.7)
    return height, color, 0.72 + fibre * 0.12, 0


def tiles():
    n = 8
    number = (np.floor(Y * n) * n + np.floor(X * n)).astype(int)
    inx, iny = X * n % 1, Y * n % 1
    edge = np.minimum(np.minimum(inx, 1 - inx), np.minimum(iny, 1 - iny))
    solid = smooth(0.02, 0.05, edge)
    grain = clouds(121, 64, 3)
    dirt = smooth(0.1, 0.5, clouds(122, 4, 5))
    tilt = (inx - 0.5) * each(123, number, -1, 1) + (iny - 0.5) * each(124, number, -1, 1)
    height = solid * (0.003 + tilt * 0.0006) + grain * 0.0003 * (1 - solid)
    color = shade(rgb("#b9beba"), each(125, number, -0.08, 0.08) - dirt * 0.25)
    color = mixed(shade(rgb("#6e6a62"), grain * 0.2), color, solid)
    return height, color, mixed(0.95, 0.18 + dirt * 0.35, solid), 0


def cloth():
    n = 96
    over = (np.floor(X * n) + np.floor(Y * n)) % 2
    a, b = np.sin(X * n * np.pi) ** 2, np.sin(Y * n * np.pi) ** 2
    weave = np.where(over > 0, np.sqrt(b) * (0.6 + a * 0.4), np.sqrt(a) * (0.6 + b * 0.4))
    fold = clouds(131, 3, 4)
    fuzz = clouds(132, 128, 2)
    height = weave * 0.0006 + fold * 0.004
    return height, shade(rgb("#c8c5bd"), weave * 0.35 - 0.25 + fuzz * 0.1), 0.95 - weave * 0.05, 0


def satin():
    """Blasted and coated metal of tools and weapons, handled for years; white, a tint gives its colour."""
    blasted, large = clouds(141, 256, 2), clouds(142, 5, 5)
    lines = smooth(0.4, 0.6, clouds(143, 6, 5, down=90, rough=0.75)) * smooth(-0.1, 0.4, clouds(144, 5, 3))
    lines = np.maximum(lines, smooth(0.42, 0.6, clouds(145, 110, 3, down=5)) * smooth(0.0, 0.4, clouds(146, 6, 2)))
    greasy = smooth(-0.1, 0.5, large)
    height = blasted * 0.000012 - lines * 0.00002
    color = shade(rgb("#b9babd"), large * 0.08 + lines * 0.5 + blasted * 0.06)
    return height, color, 0.44 + greasy * 0.14 + blasted * 0.03 - lines * 0.12, 0.92


def polymer():
    """Rough plastic of grips; white, a tint gives its colour."""
    number = stones(151, 96)
    pebbles = smooth(0.05, 0.6, number[1] - number[0])
    large, scuff = clouds(152, 4, 5), smooth(0.35, 0.7, clouds(153, 9, 5, rough=0.65))
    height = pebbles * 0.00012 * (1 - scuff * 0.7)
    return height, shade(rgb("#c4c4c4"), large * 0.07 + scuff * 0.14 - (1 - pebbles) * 0.12), 0.7 - scuff * 0.14, 0


SURFACES = {"concrete": (concrete, 3.0), "floor": (floor, 4.0), "brick": (brick, 1.25), "asphalt": (asphalt, 2.0),
            "gravel": (gravel, 2.0), "plaster": (plaster, 3.0), "paint": (paint, 2.0), "rust": (rust, 1.5),
            "tread": (tread, 1.0), "planks": (planks, 1.2), "tiles": (tiles, 1.6), "cloth": (cloth, 0.25),
            "satin": (satin, 0.25), "polymer": (polymer, 0.12)}


# ---- What is read off the relief ----

def normals(height, metres):
    """How the relief faces: red to the right, green up."""
    step = 2 * metres / SIZE
    dx = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) / step
    down = (np.roll(height, -1, 0) - np.roll(height, 1, 0)) / step
    n = np.stack([-dx, down, np.ones_like(dx)], -1)
    return n / np.linalg.norm(n, axis=-1, keepdims=True) * 0.5 + 0.5


def openness(height, metres):
    """1 where it is open to the sky, darker in what lies deeper than what is around it."""
    out = np.ones_like(height)
    for points in (3, 8, 24):
        deep = np.clip(blurred(height, points) - height, 0, None) / (points * metres / SIZE)
        out *= 1 / (1 + deep * 1.6)
    return out


# ---- Marks for decals: with a shape in alpha ----

def edges_free(r):
    return smooth(1.0, 0.92, r)


def bullet_hole():
    x, y = X * 2 - 1, Y * 2 - 1
    angle = np.arctan2(y, x)
    ragged = np.interp(angle, np.linspace(-np.pi, np.pi, 24), np.r_[(t := np.random.default_rng(141).uniform(
        0.75, 1.25, 23)), t[0]]).astype(np.float32)
    r = np.hypot(x, y)
    hole = smooth(0.17, 0.13, r)
    crater = smooth(0.62, 0.2, r / ragged)
    rim = np.exp(-((r / ragged - 0.62) / 0.07) ** 2)
    grain = clouds(142, 24, 4)
    height = (-hole * 0.02 - crater * 0.006 + rim * 0.0015 + grain * 0.0012 * crater)
    color = mixed(shade(rgb("#8b8780"), grain * 0.4), rgb("#0b0a09"), np.maximum(hole, crater * 0.25))
    alpha = np.maximum(smooth(0.72, 0.55, r / ragged), smooth(0.95, 0.3, r) * 0.35 * smooth(-0.3, 0.4, grain))
    return height, color, 0.95 - hole * 0.1, 0, alpha * edges_free(r)


def puddle():
    x, y = X * 2 - 1, Y * 2 - 1
    r = np.hypot(x, y) + clouds(151, 3, 4) * 0.55
    water = smooth(0.62, 0.5, r)
    wet = smooth(0.85, 0.55, r)
    ripple = clouds(152, 12, 2) * 0.0001
    return ripple, np.zeros((SIZE, SIZE, 3), np.float32) + rgb("#15130f"), mixed(0.45, 0.04, water), 0, \
        (wet * 0.45 + water * 0.4) * edges_free(np.hypot(x, y))


MARKS = {"bullet_hole": (bullet_hole, 0.12), "puddle": (puddle, 2.5)}


def worn():
    """Where a second surface comes through: high at places, with streaks downwards."""
    return np.clip(0.5 + clouds(161, 5, 6, rough=0.62) * 0.75 + clouds(162, 40, 3, down=3) * 0.18, 0, 1)


def grain():
    """The small normals that a surface shows from near."""
    return normals(clouds(171, 48, 4, rough=0.7) * 0.0006, 0.25)


# ---- Files ----

def save(path, color, alpha=None, quality=None):
    path.parent.mkdir(parents=True, exist_ok=True)
    height, width = color.shape[:2]
    if color.ndim == 2:
        color = np.repeat(color[..., None], 3, -1)
    image = bpy.data.images.new("out", width, height, alpha=alpha is not None)
    image.colorspace_settings.name = "Non-Color"
    image.alpha_mode = "CHANNEL_PACKED"
    whole = np.ones((height, width, 4), np.float32)
    whole[..., :3] = np.clip(color, 0, 1)
    if alpha is not None:
        whole[..., 3] = np.clip(alpha, 0, 1)
    image.pixels.foreach_set(whole[::-1].ravel())     # Blender counts rows from below
    image.file_format = "JPEG" if quality else "PNG"
    image.filepath_raw = str(path)
    if quality:
        image.save(filepath=str(path), quality=quality)
    else:
        image.save()
    bpy.data.images.remove(image)


def pictures(folder, name, height, color, rough, metal, metres, alpha=None):
    one = np.ones_like(height)
    orm = np.stack([openness(height, metres), np.clip(rough * one, 0.03, 1), np.clip(metal * one, 0, 1)], -1)
    save(folder / f"textures/{name}_Color.{'jpg' if alpha is None else 'png'}", color * one[..., None], alpha,
         None if alpha is not None else 93)
    save(folder / f"textures/{name}_NormalGL.png", normals(height, metres))
    save(folder / f"textures/{name}_ORM.jpg", orm, quality=93)


def material(folder, name, params, **more):
    path = folder / f"materials/{name}.material.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    head = "".join(f', "{k}": {json.dumps(v)}' for k, v in more.items() if k != "shader")
    lines = ",\n    ".join(f'"{k}": {json.dumps(v)}' for k, v in params.items())
    path.write_text(f'{{ "version": 1, "shader": "{more.get("shader", "ember.surface")}"{head},\n  "params": {{\n    '
                    f'{lines} }} }}\n', newline="\n")


def set_of(name, end=""):
    return {f"{k}{end}": f"tex.{name}_{v}" for k, v in (("color", "color"), ("normal", "normalgl"), ("orm", "orm"))}


# ---- Skies ----

# the sun's height, how hazy it is
SKIES = {"day": (42, 0.35), "late": (13, 1.2), "evening": (4, 1.6), "dusk": (-3.5, 2.2)}


def sky(path, elevation, haze):
    """Blender's sky all around, 1024 x 512, without the sun's disc, which is the engine's own light."""
    scene = bpy.context.scene
    world = bpy.data.worlds.new("sky")
    scene.world = world
    nodes = world.node_tree.nodes
    node = nodes.new("ShaderNodeTexSky")
    node.sky_type = "MULTIPLE_SCATTERING"
    node.sun_disc = False
    node.sun_elevation = math.radians(elevation)
    node.sun_rotation = 0
    node.aerosol_density = haze
    back = next(n for n in nodes if n.type == "BACKGROUND")
    back.inputs["Strength"].default_value = 0.14 if elevation > 10 else 0.6 if elevation > 0 else 6.0
    world.node_tree.links.new(node.outputs[0], back.inputs["Color"])
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = 1
    scene.cycles.use_denoising = False
    scene.cycles.use_adaptive_sampling = False
    data = bpy.data.cameras.new("all")
    data.type = "PANO"
    data.panorama_type = "EQUIRECTANGULAR"
    camera = bpy.data.objects.new("all", data)
    camera.rotation_euler = (math.pi / 2, 0, 0)
    scene.collection.objects.link(camera)
    scene.camera = camera
    scene.render.resolution_x, scene.render.resolution_y = 1024, 512
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "HDR"
    scene.render.filepath = str(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.render.render(write_still=True)
    bpy.data.objects.remove(camera)


def main(job):
    folder, only = Path(job["assets"]), set(job["only"])
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)

    def wanted(name):
        return not only or name in only

    for name, (make, metres) in SURFACES.items():
        if wanted(name):
            height, color, rough, metal = make()
            pictures(folder, name, height, color, rough, metal, metres)
            material(folder, name, dict(set_of(name), triplanar=True, metres=metres, detail="tex.grain_normalgl",
                                        detailRepeat=metres / 0.25, detailBump=0.5))
            print("made", name, flush=True)
    for name, (make, metres) in MARKS.items():
        if wanted(name):
            height, color, rough, metal, alpha = make()
            pictures(folder, name, height, color, rough, metal, metres, alpha)
            material(folder, name, set_of(name), blend="alpha", depthWrite=False)
            print("made", name, flush=True)
    if wanted("grain"):
        save(folder / "textures/grain_NormalGL.png", grain())
    if wanted("worn"):
        save(folder / "textures/worn_Mask.png", worn())
        material(folder, "painted_rust", dict(set_of("paint"), triplanar=True, metres=2.0, mask="tex.worn_mask",
                                              maskMetres=3.0, worn=0.35, edge=0.03, metres2=1.5, detail="tex.grain_normalgl",
                                              detailRepeat=8.0, detailBump=0.35, **set_of("rust", "2")),
                 shader="ember.surface_worn")
    for name, (elevation, haze) in SKIES.items():
        if wanted(name + "_sky"):
            sky(folder / f"textures/{name}_sky.hdr", elevation, haze)
            print("made", name + "_sky", flush=True)


if __name__ == "__main__":
    main(json.loads(Path(sys.argv[sys.argv.index("--") + 1]).read_text()))

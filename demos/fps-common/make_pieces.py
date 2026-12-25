"""Makes the pieces that the shooters' levels are built of (F3-164, F3-165). Run it with Blender:
blender --background --python demos/fps-common/make_pieces.py [-- picture-folder [piece ...]]

Everything stands on the ground, its front to +Z. The materials are written by make_materials.py.
"""
import math
import random
import sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).parent))
import bpy  # noqa: E402
import shapes as s  # noqa: E402

OUT = Path(__file__).parent / "core/assets/models/pieces"
TURN = math.pi / 180


def bar(low, high, mat, bevel=.006):
    return s.box("bar", low, high, mat, bevel, 1)


def rod(a, b, r, mat, count=10):
    return s.tube("rod", [a, b], [r, r], mat, count, 1.0, False)


def beam(x0, x1, y, z, mat, high=.3, wide=.2, web=.012):
    """An I beam along x."""
    f = .02
    return [bar((x0, y, z - wide / 2), (x1, y + f, z + wide / 2), mat, .003),
            bar((x0, y + high - f, z - wide / 2), (x1, y + high, z + wide / 2), mat, .003),
            bar((x0, y + f, z - web / 2), (x1, y + high - f, z + web / 2), mat, 0)]


def upright(x, z, h, mat, wide=.3, web=.015):
    f = .024
    return [bar((x - wide / 2, 0, z - wide / 2), (x + wide / 2, h, z - wide / 2 + f), mat, .003),
            bar((x - wide / 2, 0, z + wide / 2 - f), (x + wide / 2, h, z + wide / 2), mat, .003),
            bar((x - web / 2, 0, z - wide / 2 + f), (x + web / 2, h, z + wide / 2 - f), mat, 0),
            bar((x - wide * .8, 0, z - wide * .8), (x + wide * .8, .03, z + wide * .8), mat, .004)]


def waves(length, period, deep):
    """The profile of trapezoid sheet: places along and out."""
    n = max(1, round(length / period))
    p = length / n
    out = []
    for i in range(n):
        out += [(i * p, 0), (i * p + p * .3, 0), (i * p + p * .5, deep), (i * p + p * .8, deep)]
    return out + [(length, 0)]


def sheet(name, length, low, high, mat, period=.28, deep=.036, at=(0, 0), way=(1, 0), out=(0, 1), rows=1):
    """Trapezoid sheet standing on a line on the ground, seen from outside."""
    v, f = [], []
    pts = waves(length, period, deep)
    for r in range(rows + 1):
        y = low + (high - low) * r / rows
        v += [(at[0] + way[0] * a + out[0] * d, y, at[1] + way[1] * a + out[1] * d) for a, d in pts]
    n = len(pts)
    for r in range(rows):
        for i in range(n - 1):
            q = (r * n + i, r * n + i + 1, (r + 1) * n + i + 1, (r + 1) * n + i)
            f.append(q)
    o = s.made(name, v, f, mat)
    s.facing(o, (out[0], 0, out[1]))
    return o


def finish(objects, metres=1.0):
    for o in objects:
        if not o.get("keep_uv"):
            s.finished(o, metres)
    return objects


# ---- structure ----

def block():
    """A cube of one metre on the ground, for whatever a level script stretches and gives a material."""
    s.finished(s.box("block", (-.5, 0, -.5), (.5, 1, .5), "concrete", 0), 1.0)


def stairs():
    """Up 4.2 m over 8.4 m to +Z, 2 m wide, of steel."""
    out = []
    n = 21
    for i in range(n):
        y, z = (i + 1) * .2, i * .4
        out.append(bar((-1, y - .04, z), (1, y, z + .42), "tread_uv", .004))
    for x in (-1.02, 1.02):
        out.append(s.side("string", [(0, 0), (.45, 0), (8.45, 4.0), (8.45, 4.2), (8.2, 4.2), (0, .22)], .02, "steel_yellow", .003, 1, x))
        for i in range(8):
            z = .3 + i * 1.13
            out.append(rod((x, z * .5 + .1, z), (x, z * .5 + 1.15, z), .02, "steel_yellow"))
        for h in (1.15, .65):
            out.append(rod((x, .15 + h, .3), (x, 4.1 + h, 8.2), .022, "steel_yellow"))
    finish(out)


def rail():
    """A railing 2 m long along x."""
    out = [rod((x, 0, 0), (x, 1.1, 0), .022, "steel_yellow") for x in (-1, 0, 1)]
    out += [rod((-1, y, 0), (1, y, 0), .022, "steel_yellow") for y in (1.1, .6)]
    out.append(bar((-1, .0, -.006), (1, .12, .006), "steel_yellow", 0))
    finish(out)


def column():
    """Holds the roof of the hall, 9.4 m, with a bracket for the crane's rail."""
    out = upright(0, 0, 9.4, "steel_dark", .42, .02)
    out += [s.side("bracket", [(0, 6.3), (.75, 6.75), (.75, 7), (0, 7)], .09, "steel_dark", .004, 1)]
    out += [bar((-.23, 0, -.23), (.23, 1.3, .23), "stripes", .01)]
    finish(out)


def truss():
    """Under the roof, 22 m along x, its lower edge at 0."""
    out = beam(-11, 11, 0, 0, "steel_dark", .16, .16) + beam(-11, 11, 1.4, 0, "steel_dark", .18, .18)
    n = 11
    for i in range(n):
        x = -11 + i * 2
        up = i % 2 == 0
        out.append(rod((x, .1 if up else 1.45, 0), (x + 2, 1.45 if up else .1, 0), .045, "steel_dark", 8))
        out.append(rod((x + 1, .1, 0), (x + 1, 1.45, 0), .03, "steel_dark", 8))
    finish(out)


def wall():
    """4 m of the hall's wall along x, 4 m high, from both sides."""
    out = [sheet("out", 4, 0, 4, "sheet_metal", .25, .045, (-2, .06), (1, 0), (0, 1)),
           sheet("in", 4, 0, 4, "sheet_inside", .25, .02, (-2, -.06), (1, 0), (0, -1))]
    out += [bar((-2, 0, -.06), (2, .06, .06), "steel_dark"), bar((-2, 3.94, -.06), (2, 4, .06), "steel_dark"),
            bar((-2, 0, -.06), (-1.96, 4, .06), "steel_dark"), bar((1.96, 0, -.06), (2, 4, .06), "steel_dark")]
    finish(out)


def window():
    """4 m of the wall along x with panes, 4 m high."""
    out = [bar((-2, 0, -.08), (2, .9, .08), "sheet_inside", .004), bar((-2, 3.5, -.08), (2, 4, .08), "sheet_inside", .004)]
    for i in range(5):
        x = -2 + i
        out.append(bar((max(-2, x - .035), .9, -.05), (min(2, x + .035), 3.5, .05), "steel_dark", .003))
    for y in (1.75, 2.62):
        out.append(bar((-2, y - .02, -.04), (2, y + .02, .04), "steel_dark", .003))
    finish(out)
    glass = s.made("glass", [(-2, .9, 0), (2, .9, 0), (2, 3.5, 0), (-2, 3.5, 0)], [(0, 1, 2, 3)], "pane")
    s.finished(glass, 1.0)


def doorway():
    """4 m of wall along x with a way through of 2.2 m by 2.6 m."""
    out = [bar((-2, 0, -.1), (-1.1, 4, .1), "sheet_inside", .005), bar((1.1, 0, -.1), (2, 4, .1), "sheet_inside", .005),
           bar((-1.1, 2.6, -.1), (1.1, 4, .1), "sheet_inside", .005)]
    out += [bar((-1.16, 0, -.14), (-1.06, 2.66, .14), "stripes"), bar((1.06, 0, -.14), (1.16, 2.66, .14), "stripes"),
            bar((-1.16, 2.58, -.14), (1.16, 2.68, .14), "steel_yellow")]
    finish(out)


def gate():
    """A gate of 8 m along x and 5 m high, that slides."""
    out = [sheet("front", 8, .3, 4.8, "cont_white", .4, .05, (-4, .06)), sheet("back", 8, .3, 4.8, "cont_white", .4, .05, (-4, -.06), (1, 0), (0, -1))]
    out += [bar((-4, .06, -.12), (4, .36, .12), "steel_dark"), bar((-4, 4.7, -.12), (4, 5, .12), "steel_dark")]
    for x in (-4, -1.35, 1.25, 3.88):
        out.append(bar((x, .3, -.13), (x + .12, 4.8, .13), "steel_dark"))
    out.append(bar((-4, 1.0, .13), (4, 1.35, .15), "stripes", 0))
    for x in (-3.3, 0, 3.3):
        out.append(s.lathe("wheel", (x, .14, -.1), (0, 0, 1), [(0, .14), (.2, .14)], "steel_dark", 18, .01))
    finish(out)


def shutter():
    """The box of a roller door over an opening of 6 m."""
    out = [s.lathe("roll", (-3.1, .45, 0), (1, 0, 0), [(0, .42), (6.2, .42)], "steel_dark", 24, .01),
           sheet("rest", 6, -.35, .3, "sheet_inside", .3, .02, (-3, .1))]
    finish(out)


# ---- the yard ----

L, W, H = 6.06, 2.44, 2.59


def container(paint, opened=False):
    out = []
    a, b = L / 2, W / 2
    for z in (-a, a - .16):
        for x in (-b, b - .16):
            out.append(bar((x, 0, z), (x + .16, H, z + .16), paint, .008))
            for y in (0, H - .12):
                out.append(bar((x - .006, y, z - .006), (x + .166, y + .118, z + .166), "steel_dark", .012))
    for x in (-b, b - .1):
        out += [bar((x, .02, -a), (x + .1, .17, a), paint), bar((x, H - .12, -a), (x + .1, H - .02, a), paint)]
    for z in (-a, a - .1):
        out += [bar((-b, .02, z), (b, .17, z + .1), paint), bar((-b, H - .14, z), (b, H - .02, z + .1), paint)]
    out.append(sheet("left", L - .3, .15, H - .1, paint, .276, .04, (b - .05, -a + .15), (0, 1), (1, 0)))
    out.append(sheet("right", L - .3, .15, H - .1, paint, .276, .04, (-b + .05, -a + .15), (0, 1), (-1, 0)))
    top = sheet("roof", L - .2, -b + .06, b - .06, paint, .4, .02, (-a + .1, 0), (1, 0), (0, 1))
    for v in top.data.vertices:   # from standing to lying
        x, y, z = v.co.x, v.co.z, -v.co.y
        v.co = s.there((y, H - .05 + z, x))
    s.facing(top, (0, 1, 0))
    out.append(top)
    if opened:
        out.append(sheet("left in", L - .3, .15, H - .1, paint, .276, .04, (b - .055, -a + .15), (0, 1), (-1, 0)))
        out.append(sheet("right in", L - .3, .15, H - .1, paint, .276, .04, (-b + .055, -a + .15), (0, 1), (1, 0)))
        ceiling = s.made("ceiling", [(-b + .05, H - .06, -a), (b - .05, H - .06, -a), (b - .05, H - .06, a), (-b + .05, H - .06, a)],
                         [(0, 1, 2, 3)], paint)
        s.facing(ceiling, (0, -1, 0))
        out += [ceiling, bar((-b + .05, .1, -a + .02), (b - .05, .16, a - .02), "wood_dark", .002)]
        for z, q in ((a, 1), (-a, -1)):   # its doors stand open at the sides
            for x in (-1, 1):
                out.append(bar((x * (b + .03) - .03, .16, z), (x * (b + .03) + .03, H - .15, z + q * 1.12) if q > 0 else
                               (x * (b + .03) + .03, H - .15, z), paint) if q > 0 else
                           bar((x * (b + .03) - .03, .16, z - 1.12), (x * (b + .03) + .03, H - .15, z), paint))
        return finish(out)
    out.append(sheet("back", W - .3, .15, H - .1, paint, .3, .04, (-b + .15, -a + .05), (1, 0), (0, -1)))
    for x in (-1, 1):
        lo, hi = sorted((x * .01, x * (b - .14)))
        out.append(bar((lo, .18, a - .07), (hi, H - .15, a - .02), paint, .01))
        for k in (.25, .82):
            out.append(rod((x * k, .12, a + .01), (x * k, H - .1, a + .01), .018, "steel_dark", 8))
            out.append(bar((x * k - .12, 1.02, a + .01), (x * k + .02, 1.06, a + .035), "steel_dark", .004))
            for y in (.35, 1.3, 2.2):
                out.append(bar((x * k - .04, y, a - .02), (x * k + .04, y + .07, a + .035), "steel_dark", .004))
    out.append(bar((.35, 1.75, a - .019), (.95, 2.1, a - .012), "label", 0))
    finish(out)


def barrier():
    """A concrete block of 2 m along x, high enough to hide behind when crouching."""
    out = [s.side("barrier", [(-.32, 0), (.32, 0), (.32, .12), (.17, .42), (.1, 1.2), (-.1, 1.2), (-.17, .42), (-.32, .12)], 1,
                  "concrete_uv", .02, 2)]
    out += [bar((-.85, .62, .125 - .02), (.85, .8, .16), "stripes", 0), bar((-.85, .62, -.16), (.85, .8, -.105), "stripes", 0)]
    for x in (-.5, .5):
        out.append(s.tube("loop", [(x - .12, 1.18, 0), (x - .1, 1.27, 0), (x + .1, 1.27, 0), (x + .12, 1.18, 0)], [.012] * 4,
                          "steel_dark", 8))
    finish(out)


def crate(size=1.2):
    out = [bar((-size / 2 + .03, .13, -size / 2 + .03), (size / 2 - .03, size - .03, size / 2 - .03), "wood", 0)]
    t, r = .025, size / 2
    for i in range(6):   # boards around
        a, b = -r + i * size / 6 + .004, -r + (i + 1) * size / 6 - .004
        for z in (-r, r - t):
            out.append(bar((a, .12, z), (b, size, z + t), "wood", .004))
        for x in (-r, r - t):
            out.append(bar((x, .12, a), (x + t, size, b), "wood", .004))
        out.append(bar((a, size - t, -r), (b, size, r), "wood", .004))
    for z in (-r - .02, r - .005):
        for y in (.16, size - .15):
            out.append(bar((-r - .02, y, z), (r + .02, y + .12, z + .025), "wood_dark", .004))
    for x in (-r - .02, r - .005):
        for z in (-r, r - .12):
            out.append(bar((x, .12, z), (x + .025, size, z + .12), "wood_dark", .004))
    for x in (-r + .02, -.06, r - .14):
        out.append(bar((x, 0, -r), (x + .12, .12, r), "wood_dark", .004))
    finish(out)


def pallet():
    """A pallet with sacks, 1.2 m high."""
    out = []
    for i in range(7):
        x = -.6 + i * .175
        out.append(bar((x, .115, -.5), (x + .13, .14, .5), "wood", .003))
    for z in (-.5, -.05, .4):
        for x in (-.6, -.07, .46):
            out.append(bar((x, .02, z), (x + .14, .115, z + .1), "wood_dark", .003))
        out.append(bar((-.6, 0, z), (.6, .02, z + .1), "wood_dark", .002))
    rnd = random.Random(4)
    for row in range(7):
        for i in range(2 if row % 2 else 3):
            for j in range(3 if row % 2 else 2):
                w, d = (.58, .32) if row % 2 else (.38, .48)
                x = -.58 + i * (w + .01) + w / 2
                z = -.48 + j * (d + .01) + d / 2
                o = s.box("sack", (-w / 2, 0, -d / 2), (w / 2, .15, d / 2), "sack", .06, 3)
                o.rotation_euler.z = rnd.uniform(-.05, .05)
                bpy.context.view_layer.update()
                o.data.transform(o.matrix_world)
                o.matrix_world.identity()
                out += s.moved([o], (x + rnd.uniform(-.01, .01), .14 + row * .148, z))
    finish(out)


def drum(paint="cont_red"):
    rings = [(0, .285), (.012, .3), (.03, .3), (.04, .288)]
    for y in (.29, .58):
        rings += [(y - .02, .288), (y, .302), (y + .02, .288)]
    rings += [(.84, .288), (.85, .3), (.872, .3), (.88, .29), (.875, .278), (.86, .276)]
    out = [s.lathe("drum", (0, 0, 0), (0, 1, 0), rings, paint, 32)]
    out.append(s.lathe("bung", (.17, .86, .08), (0, 1, 0), [(0, .035), (.022, .035)], "steel_dark", 12, .004))
    out.append(s.lathe("sign", (0, .36, 0), (0, 1, 0), [(0, .2925), (.16, .2925)], "stripes", 32))
    finish(out, .9)


def reel():
    """A cable reel on its side rims, along x."""
    out = []
    for x in (-.55, .47):
        out.append(s.lathe("side", (x, .75, 0), (1, 0, 0), [(0, .75), (.08, .75)], "wood", 36, .006))
        for i in range(8):
            a = i * 45 * TURN
            out.append(s.lathe("bolt", (x - .015, .75 + math.sin(a) * .42, math.cos(a) * .42), (1, 0, 0), [(0, .025), (.11, .025)],
                               "steel_dark", 6))
    out.append(s.lathe("cable", (-.47, .75, 0), (1, 0, 0), [(i * .047, .6 + (.012 if i % 2 else -.01)) for i in range(21)], "rubber", 36))
    finish(out)


def pipes():
    """Six pipes of 5 m along x between posts, 1.25 m high."""
    out = []
    for y, zs in ((.32, (-.6, 0, .6)), (.84, (-.3, .3))):
        for z in zs:
            out.append(s.lathe("pipe", (-2.5, y, z), (1, 0, 0), [(0, .26), (0, .3), (5, .3), (5, .26)], "rusty", 28, closed=False))
            out.append(s.lathe("inside", (-2.5, y, z), (1, 0, 0), [(0, .26), (5, .26)], "steel_dark", 28, closed=False))
    for x in (-1.6, 1.5):
        out.append(bar((x, 0, -1), (x + .1, .06, 1), "wood_dark"))
        for z in (-1, .92):
            out.append(bar((x, 0, z), (x + .1, 1.25, z + .08), "steel_yellow"))
    finish(out)


def mast():
    """A lamp mast of the yard, 8 m; it shines to +Z."""
    out = [s.lathe("foot", (0, 0, 0), (0, 1, 0), [(0, .35), (.5, .35), (.55, .3)], "concrete_uv", 20, .01),
           s.lathe("pole", (0, .5, 0), (0, 1, 0), [(0, .09), (7.3, .055)], "steel_dark", 14)]
    out += [bar((-.5, 7.7, -.05), (.5, 7.8, .05), "steel_dark")]
    for x in (-.42, .06):
        out.append(s.side("head", [(-.05, 7.82), (.22, 7.68), (.3, 7.8), (.05, 8.02)], .18, "steel_dark", .01, 2, x + .18))
    finish(out)
    for x in (-.24, .24):
        g = s.made("glow", [(x - .15, 7.8, -.0), (x + .15, 7.8, .0), (x + .15, 7.67, .25), (x - .15, 7.67, .25)], [(0, 1, 2, 3)], "lamp_warm")
        s.facing(g, (0, -1, 0))
        s.finished(g, 1)


def bollard():
    out = [s.lathe("bollard", (0, 0, 0), (0, 1, 0), [(0, .3), (.05, .3), (.08, .19), (.4, .17), (.5, .29), (.58, .29), (.64, .2)],
                   "steel_yellow", 26)]
    finish(out)


def fence():
    """4 m of concrete wall along x, 3 m high, with wire on top."""
    out = [bar((-2, 0, -.1), (2, 3, .1), "concrete_uv", .01), bar((-2.0, 0, -.16), (-1.8, 3.05, .16), "concrete_uv", .01)]
    for i in range(3):
        out.append(bar((-1.7, .35 + i * .85, .1), (1.95, 1.05 + i * .85, .13), "concrete_uv", .02))
    out.append(rod((-1.9, 3, 0), (-1.9, 3.5, .22), .02, "steel_dark", 8))
    for y, z in ((3.2, .09), (3.33, .15), (3.46, .2)):
        out.append(rod((-2, y, z), (2, y, z), .006, "steel_dark", 5))
    finish(out)


def crane():
    """A portal crane over the quay, 24 m high, for the look of it."""
    out = []
    for x in (-6, 6):
        for z in (-4, 4):
            out.append(s.side("leg", [(-.4, 0), (.4, 0), (.3, 14), (-.3, 14)], .4, "crane", .03, 1, x))
            s.moved([out[-1]], (0, 0, z))
        out.append(bar((x - .5, 4, -4), (x + .5, 4.9, 4), "crane", .03))
        out.append(bar((x - .6, 0, -5), (x + .6, .8, 5), "steel_dark", .03))
    out.append(bar((-6.5, 14, -4.6), (6.5, 15.2, 4.6), "crane", .04))
    out.append(bar((-2.2, 15.2, -2.6), (2.2, 18.4, 3), "crane", .05))
    out.append(bar((-1.2, 15.6, 3), (1.2, 17.8, 4.6), "gun_glass", .05))
    a, b = (0, 17.5, 2), (0, 29, 26)
    for x in (-.9, .9):
        for y in (0, 1.4):
            out.append(rod((x, a[1] + y, a[2]), (x * .4, b[1] + y * .4, b[2]), .13, "crane"))
    for i in range(10):
        t, u = i / 10, (i + 1) / 10
        for x in (-1, 1):
            w = .9 - .54 * t
            out.append(rod((x * w, 17.5 + 11.5 * t, 2 + 24 * t), (x * (.9 - .54 * u), 17.5 + 11.5 * u + 1.4 - .84 * u, 2 + 24 * u), .06, "crane", 6))
            out.append(rod((x * w, 17.5 + 11.5 * t + 1.4 - .84 * t, 2 + 24 * t), (-x * w, 17.5 + 11.5 * t + 1.4 - .84 * t, 2 + 24 * t), .05, "crane", 6))
    out += [rod((-1, 18.4, -1), (0, 24, -2), .15, "crane"), rod((1, 18.4, -1), (0, 24, -2), .15, "crane"),
            rod((0, 24, -2), (0, 29.4, 26), .035, "steel_dark", 6), rod((0, 29, 26), (0, 12, 26), .03, "steel_dark", 6),
            bar((-.4, 11, 25.6), (.4, 12, 26.4), "steel_yellow", .05)]
    finish(out, 2)


# ---- the hall ----

def hull():
    """The fore part of a ship on blocks, 24 m along z, 9 m wide and 9 m high."""
    v, f = [], []
    rows, cols = 13, 25
    for i in range(cols):
        t = i / (cols - 1)
        z = -12 + 24 * t
        full = 1 - max(0, (t - .45) / .55) ** 2.2
        for j in range(rows):
            u = j / (rows - 1)
            y = 1.2 + 7.8 * u
            flare = min(1, (u * 2.2 + .02) ** .5) * (.86 + .14 * u)
            sharp = full * (1 - (1 - u) * .55 * max(0, (t - .35) / .65))
            x = 4.4 * flare * max(.012, sharp)
            v.append((x, y, z + (u - .3) * 1.6 * max(0, t - .7) / .3))
    n = len(v)
    v += [(-x, y, z) for x, y, z in v]
    for i in range(cols - 1):
        for j in range(rows - 1):
            a, b, c, d = i * rows + j, (i + 1) * rows + j, (i + 1) * rows + j + 1, i * rows + j + 1
            f += [(a, b, c, d), (n + a, n + d, n + c, n + b)]
        f.append((i * rows, n + i * rows, n + (i + 1) * rows, (i + 1) * rows))
        f.append((i * rows + rows - 1, (i + 1) * rows + rows - 1, n + (i + 1) * rows + rows - 1, n + i * rows + rows - 1))
    f.append(tuple([j for j in range(rows)] + [n + j for j in reversed(range(rows))]))
    k = (cols - 1) * rows
    f.append(tuple([k + j for j in reversed(range(rows))] + [n + k + j for j in range(rows)]))
    skin = s.made("skin", v, f, "hull_red")
    upper = skin.data.materials
    upper.append(s.material("hull_dark"))
    for face in skin.data.polygons:
        if sum(skin.data.vertices[i].co.z for i in face.vertices) / len(face.vertices) > 5.1:
            face.material_index = 1
    out = [skin]
    for i in range(7):   # ribs of the open end and seams of its plates
        y = 1.6 + i * 1.05
        out.append(bar((-3.2 if i else -1.5, y, -12.25), (3.2 if i else 1.5, y + .12, -12), "steel_dark"))
    for x in (-3, -1.5, 0, 1.5, 3):
        out.append(bar((x - .06, 1.9, -12.3), (x + .06, 8.6, -12), "steel_dark"))
    for i in range(6):
        z = -10.5 + i * 3.6
        out.append(bar((-1.5, 0, z), (1.5, .6, z + .5), "wood_dark", .02))
        out.append(bar((-1.2, .6, z + .02), (1.2, 1.22, z + .48), "wood", .02))
        for x in (-1, 1):
            out.append(rod((x * 3.4, 0, z + .25), (x * 2.6, 2.6, z + .25), .1, "steel_yellow"))
            out.append(bar((x * 3.4 - .3, 0, z), (x * 3.4 + .3, .08, z + .5), "steel_dark"))
    finish(out, 1.5)


def machine():
    """A lathe of 3 m along x, 1.5 m high."""
    out = [bar((-1.5, 0, -.45), (1.5, .75, .45), "machine", .02), bar((-1.5, .75, -.45), (-.55, 1.5, .4), "machine", .03),
           bar((-.55, .75, -.3), (1.45, .86, -.12), "steel_dark"), bar((-.55, .75, .12), (1.45, .86, .3), "steel_dark"),
           bar((.95, .75, -.3), (1.4, 1.2, .3), "machine", .03), bar((.05, .86, -.38), (.45, 1.02, .42), "steel_dark", .01)]
    out += [s.lathe("chuck", (-.55, 1.12, 0), (1, 0, 0), [(0, .2), (.14, .2), (.16, .12), (.24, .1)], "satin_uv", 28, .005),
            s.lathe("work", (-.4, 1.12, 0), (1, 0, 0), [(0, .06), (1.2, .06), (1.35, .02)], "satin_uv", 20),
            s.lathe("wheel", (.25, .8, .45), (0, 0, 1), [(0, .11), (.03, .11)], "satin_uv", 20, .004)]
    out += [bar((-1.4, 1.05, .4), (-.7, 1.42, .42), "gun_plastic", .004), bar((-1.35, .1, .45), (1.35, .3, .47), "stripes", 0),
            bar((-1.5, 1.5, -.35), (-.6, 1.56, .3), "gun_plastic", .01)]
    for i, m in enumerate(("lamp_red", "lamp_green", "steel_yellow")):
        out.append(s.lathe("knob", (-1.3 + i * .12, 1.33, .42), (0, 0, 1), [(0, .022), (.02, .02)], m, 12))
    finish(out)


def bench():
    """A work bench of 2.4 m along x with a board behind, 1 m and 1.9 m high."""
    out = [bar((-1.2, .92, -.4), (1.2, 1, .4), "wood", .006), bar((-1.2, 1, -.4), (1.2, 1.9, -.36), "sheet_inside", .004),
           bar((-1.15, .1, -.35), (-.45, .92, .35), "machine", .01), bar((.45, .1, -.35), (1.15, .92, .35), "machine", .01)]
    for x in (-.8, .8):
        for y in (.3, .5, .7):
            out.append(bar((x - .15, y, .35), (x + .15, y + .025, .375), "steel_dark"))
    out += [bar((.3, 1, -.05), (.62, 1.16, .25), "steel_dark", .015), bar((-.7, 1, -.1), (-.3, 1.22, .15), "cont_red", .01),
            rod((-.62, 1.26, .02), (-.38, 1.26, .02), .012, "steel_dark")]
    for i in range(7):
        out.append(bar((-.95 + i * .28, 1.35 - i % 3 * .05, -.36), (-.91 + i * .28, 1.72, -.345), "satin_uv", .003))
    finish(out)


def shelf():
    """2.7 m along x, 2.4 m high, with boxes."""
    out = []
    for x in (-1.35, 1.29):
        for z in (-.4, .34):
            out.append(bar((x, 0, z), (x + .06, 2.4, z + .06), "steel_blue"))
    rnd = random.Random(8)
    for y in (.15, .9, 1.65, 2.32):
        out.append(bar((-1.35, y, -.4), (1.35, y + .05, .4), "sheet_inside", .003))
        x = -1.2
        while y < 2 and x < 1.0:
            w, h, d = rnd.uniform(.25, .55), rnd.uniform(.2, .55), rnd.uniform(.4, .65)
            out.append(bar((x, y + .05, -d / 2), (x + w, y + .05 + h, d / 2), rnd.choice(("wood", "carton", "carton", "cont_blue", "machine")), .01))
            x += w + rnd.uniform(.03, .2)
    finish(out)


def lamp():
    """Hangs under the roof: its glass at 0."""
    out = [s.lathe("shade", (0, .02, 0), (0, 1, 0), [(0, .3), (.02, .31), (.2, .16), (.34, .1), (.42, .09)], "steel_dark", 24, .004),
           rod((0, .4, 0), (0, 1.4, 0), .012, "steel_dark", 6)]
    finish(out)
    g = s.disc("glow", (0, .03, 0), (0, -1, 0), .27, "lamp_warm", 24)
    s.facing(g, (0, -1, 0))


def tube_lamp():
    """1.2 m along x under a ceiling at 0."""
    finish([bar((-.62, -.07, -.09), (.62, 0, .09), "sheet_inside", .006)])
    s.finished(s.made("glow", [(-.58, -.072, -.06), (.58, -.072, -.06), (.58, -.072, .06), (-.58, -.072, .06)], [(0, 1, 2, 3)],
                      "lamp_cold"), 1)
    s.facing(bpy.data.objects["glow"], (0, -1, 0))


def desk():
    out = [bar((-.8, .7, -.4), (.8, .74, .4), "wood", .006), bar((-.78, 0, -.38), (-.36, .7, .36), "sheet_inside", .006),
           bar((.74, 0, -.38), (.78, .7, .38), "sheet_inside", .004)]
    out += [bar((-.12, .98, -.12), (.44, 1.32, -.09), "gun_plastic", .006), bar((.1, .74, -.16), (.22, 1.0, -.12), "gun_plastic", .004),
            bar((-.1, .74, .08), (.36, .765, .22), "gun_plastic", .006), bar((-.6, .74, -.1), (-.38, .79, .2), "label", .002)]
    finish(out)
    o = s.made("screen", [(-.1, 1.0, -.088), (.42, 1.0, -.088), (.42, 1.3, -.088), (-.1, 1.3, -.088)], [(0, 1, 2, 3)], "lamp_screen")
    s.facing(o, (0, 0, 1))
    s.finished(o, 1)


def switch():
    """The control desk of the gate, 1.15 m high."""
    out = [bar((-.45, 0, -.3), (.45, .95, .25), "machine", .015),
           s.side("top", [(-.3, .95), (.3, .95), (.3, 1.0), (-.3, 1.3)], .46, "steel_dark", .008, 2),
           bar((-.45, .15, .25), (.45, .3, .262), "stripes", 0)]
    for i in range(4):
        out.append(s.lathe("knob", (-.3 + i * .12, 1.155 + .0, .0), (0, .9, .45), [(0, .03), (.03, .028)],
                           ("lamp_red", "lamp_green", "steel_yellow", "gun_plastic")[i], 14))
    out += [rod((.28, 1.12, .02), (.28, 1.34, .14), .014, "satin_uv"), s.lathe("grip", (.28, 1.33, .135), (0, .88, .48), [(0, .03), (.05, .035), (.09, .02)],
                                                                          "cont_red", 14)]
    finish(out)


def van():
    """A closed van, 5 m along z, 2.2 m high."""
    out = [s.side("body", [(-2.5, .4), (1.3, .4), (1.3, 2.2), (-2.5, 2.2)], .95, "cont_white", .06, 3),
           s.side("cab", [(1.28, .4), (2.5, .4), (2.52, 1.05), (2.0, 1.25), (1.6, 2.05), (1.28, 2.12)], .93, "cont_white", .05, 3),
           s.side("panes", [(1.42, 1.28), (1.98, 1.28), (1.6, 1.95), (1.42, 1.95)], .938, "gun_glass", .004, 1)]
    a = s.made("screen", [(-.8, 1.3, 2.02), (.8, 1.3, 2.02), (.74, 1.98, 1.65), (-.74, 1.98, 1.65)], [(0, 1, 2, 3)], "gun_glass")
    s.facing(a, (0, .5, 1))
    out += [a, bar((-.93, .3, 2.4), (.93, .55, 2.6), "gun_plastic", .03), bar((-.9, .3, -2.6), (.9, .5, -2.45), "gun_plastic", .02)]
    for x in (-.95, .73):
        for z in (-1.6, 1.65):
            out.append(s.lathe("tyre", (x, .36, z), (1, 0, 0), [(0, .28), (.02, .36), (.2, .36), (.22, .28)], "rubber", 28, .01))
            out.append(s.lathe("rim", (x - .005, .36, z), (1, 0, 0), [(0, .2), (.23, .2)], "satin_uv", 20))
    out += [bar((x - .14, .72, 2.5), (x + .14, .88, 2.53), "lamp_cold", .01) for x in (-.7, .7)]
    out += [bar((x - .06, .8, -2.52), (x + .06, 1.1, -2.49), "lamp_red", .006) for x in (-.86, .86)]
    out.append(bar((-.96, .95, -2.4), (.96, 1.1, 1.2), "accent_player", 0))
    finish(out)


def shield():
    """Carried before the heavy soldier: 0.9 m wide, 1.6 m high, held at its middle."""
    v, f = [], []
    n = 9
    for z0, k in ((0, 1), (-.03, .985)):
        for y in (-.8, .8):
            for i in range(n):
                a = (i / (n - 1) - .5) * 1.15
                v.append((math.sin(a) * .8 * k, y * k, (math.cos(a) - 1) * .8 + z0))
    for i in range(n - 1):
        f += [(i, i + 1, n + i + 1, n + i), (2 * n + i, 3 * n + i, 3 * n + i + 1, 2 * n + i + 1), (i, 2 * n + i, 2 * n + i + 1, i + 1),
              (n + i, n + i + 1, 3 * n + i + 1, 3 * n + i)]
    f += [(0, n, 3 * n, 2 * n), (n - 1, 3 * n - 1, 4 * n - 1, 2 * n - 1)]
    out = [s.made("plate", v, f, "armour_heavy", .006, 2)]
    out += [bar((-.17, .42, -.035), (.17, .62, .02), "gun_glass", .01), bar((-.2, .39, -.03), (.2, .42, .024), "steel_dark"),
            bar((-.2, .62, -.03), (.2, .65, .024), "steel_dark"), bar((-.3, -.35, -.02), (.3, -.2, .008), "stripes", 0),
            rod((-.12, 0, -.09), (.12, 0, -.09), .016, "steel_dark")]
    finish(out)


def grenade():
    out = [s.lathe("body", (0, -.045, 0), (0, 1, 0), [(0, .012), (.008, .026), (.03, .033), (.06, .033), (.08, .024), (.086, .014),
                                                       (.105, .014)], "armour_guard", 20),
           bar((-.006, .055, .012), (.006, .068, .03), "gun_steel", .002), bar((-.007, -.01, .03), (.007, .066, .036), "gun_steel", .002)]
    finish(out, .1)


def sandbags():
    """A wall of sacks, 3 m along x and 1.06 m high."""
    rnd = random.Random(7)
    out = []
    for row in range(7):
        for i in range(5):
            w = .6 if row % 2 == 0 or i else .3
            x = -1.5 + (i * .6 if row % 2 == 0 else max(0, i * .6 - .3))
            deep = .56 - row * .03
            o = s.box("sack", (-w / 2 + .004, 0, -deep / 2), (w / 2 - .004, .168, deep / 2), "sack", .07, 3)
            o.rotation_euler.z = rnd.uniform(-.04, .04)
            bpy.context.view_layer.update()
            o.data.transform(o.matrix_world)
            o.matrix_world.identity()
            s.moved([o], (x + w / 2, row * .15, rnd.uniform(-.012, .012)))
            out.append(o)
        if row % 2:
            o = s.box("sack", (1.2 + .004, row * .15, -deep / 2), (1.5, row * .15 + .168, deep / 2), "sack", .07, 3)
            out.append(o)
    finish(out, .5)


def target():
    """A man's shape of steel to shoot at, 1.75 m high, with a frame behind it."""
    out = [bar((-.3, .55, -.012), (.3, 1.38, .012), "cont_white", .01), bar((-.13, 1.44, -.012), (.13, 1.75, .012), "cont_white", .03),
           bar((-.06, 1.36, -.01), (.06, 1.46, .01), "cont_white", .004), bar((-.13, .88, .012), (.13, 1.14, .016), "cont_red", .003),
           bar((-.055, 1.54, .012), (.055, 1.65, .016), "cont_red", .003)]
    for x in (-.24, .2):
        out.append(bar((x, 0, -.06), (x + .04, 1.0, -.014), "steel_dark"))
        out.append(bar((x, 0, -.4), (x + .04, .04, .3), "steel_dark"))
    finish(out)


PIECES = {
    "sandbags": sandbags, "target": target,
    "block": block, "stairs": stairs, "rail": rail, "column": column, "truss": truss, "wall": wall, "window": window, "doorway": doorway,
    "gate": gate, "shutter": shutter, "barrier": barrier, "crate": crate, "pallet": pallet, "drum": drum, "reel": reel, "pipes": pipes,
    "mast": mast, "bollard": bollard, "fence": fence, "crane": crane, "hull": hull, "machine": machine, "bench": bench, "shelf": shelf,
    "lamp": lamp, "tube_lamp": tube_lamp, "desk": desk, "switch": switch, "van": van, "shield": shield, "grenade": grenade,
    "container_red": lambda: container("cont_red"), "container_blue": lambda: container("cont_blue"),
    "container_green": lambda: container("cont_green"), "container_open": lambda: container("cont_white", True),
}


def main():
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    OUT.mkdir(parents=True, exist_ok=True)
    for name, make in PIECES.items():
        if args[1:] and name not in args[1:]:
            continue
        s.clear()
        import make_materials
        for mat, (color, metal, rough) in make_materials.preview().items():
            s.material(mat, color, metal, rough)
        make()
        groups = {}
        for o in [o for o in bpy.data.objects if o.type == "MESH"]:
            key = tuple(m.name for m in o.data.materials)
            groups.setdefault(key, []).append(o)
        for objects in groups.values():
            for o in objects:
                for m in list(o.modifiers):
                    s.select([o])
                    bpy.ops.object.modifier_apply(modifier=m.name)
            s.joined(name, objects)
        size = max(max(abs(c) for c in v.co) for o in bpy.data.objects if o.type == "MESH" for v in o.data.vertices)
        if args:
            s.look(Path(args[0]) / f"piece-{name}.png", (size * 1.5, size * 1.2, size * 1.9), (0, size * .25, 0), (480, 400), 50)
        s.export(OUT / f"{name}.glb")


main()

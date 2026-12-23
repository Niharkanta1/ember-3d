"""Makes the strategy demo's world (F3-151): buildings and things, their prefabs, the land and the two maps.
Run it in this folder: python make_maps.py       (the units come from make_units.py)

It writes over the maps. "python make_maps.py manifest" only lists the files again, after changes by hand.
"""
import json
import math
import os
import random
import shutil
import struct
import sys
import wave

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "demo-tiles"))
import make_hills  # noqa: E402
import make_tiles  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
make_tiles.ASSETS = make_hills.ASSETS = ASSETS
text = make_tiles.text
TEAM = (.92, .92, .92, 1.0)
WOOD, PLANK, BEAM = (.50, .34, .20), (.58, .41, .25), (.33, .22, .14)
STONE, DARK, PALE = (.62, .61, .58), (.40, .40, .41), (.86, .81, .70)
IRON, GOLD, STRAW, BLACK = (.42, .45, .50), (.95, .74, .22), (.80, .66, .36), (.11, .10, .10)
LEAF, LEAF2, PINE = (.33, .50, .24), (.40, .58, .28), (.20, .38, .24)


def model(name, boxes, faces=()):
    """As make_tiles.model; a colour's fourth number is its share of the team's colour."""
    make_tiles.model(name, [(a, b, tuple(c) if len(c) == 4 else tuple(c) + (0.0,)) for a, b, c in boxes],
                     [(p, tuple(c) if len(c) == 4 else tuple(c) + (0.0,)) for p, c in faces])


def fix_alpha():
    """make_tiles.model adds an alpha of 1 to each colour; ours have one already."""
    source = make_tiles.__file__
    with open(source, encoding="utf-8") as f:
        code = f.read().replace("list(colour) + [1.0]", "(list(colour) + [1.0])[:4]")
    exec(compile(code, source, "exec"), make_tiles.__dict__)
    make_tiles.ASSETS = ASSETS


def gable(w, d, eaves, ridge, colour, wall, x0=0.0, z0=0.0, over=.25):
    x, z, t = w / 2 + over, d / 2 + over, .16
    low = eaves - over * (ridge - eaves) / (d / 2)
    dark = tuple(v * .72 for v in colour[:3]) + tuple(colour[3:])
    faces = [([(-x, low, z), (x, low, z), (x, ridge, 0), (-x, ridge, 0)], colour),
             ([(x, low, -z), (-x, low, -z), (-x, ridge, 0), (x, ridge, 0)], colour),
             ([(-x, low - t, z), (x, low - t, z), (x, low, z), (-x, low, z)], dark),
             ([(x, low - t, -z), (-x, low - t, -z), (-x, low, -z), (x, low, -z)], dark)]
    for s in (-1, 1):
        for side in (-1, 1):
            band = [(s * x, low - t, side * z), (s * x, low, side * z), (s * x, ridge, 0), (s * x, ridge - t, 0)]
            faces.append((band if s * side > 0 else band[::-1], dark))
        end = [(s * w / 2, eaves - .05, d / 2), (s * w / 2, eaves - .05, -d / 2), (s * w / 2, ridge - t, 0)]
        faces.append((end if s > 0 else end[::-1], wall))
    return [([(px + x0, py, pz + z0) for px, py, pz in p], c) for p, c in faces]


def cap(x0, z0, half, low, high, colour):
    """A pointed roof on a square tower."""
    a, b, c, d = ((x0 - half, low, z0 + half), (x0 + half, low, z0 + half), (x0 + half, low, z0 - half),
                  (x0 - half, low, z0 - half))
    top = (x0, high, z0)
    return [([p, q, top], colour) for p, q in ((a, b), (b, c), (c, d), (d, a))]


def hall(w, d, high, wall=PALE, frame=BEAM, x0=0.0, z0=0.0, door=True):
    x, z = w / 2, d / 2
    boxes = [((-x, 0, -z), (x, .35, z), DARK), ((-x + .05, .35, -z + .05), (x - .05, high, z - .05), wall)]
    for cx in (-x, x - .16):
        for cz in (-z, z - .16):
            boxes.append(((cx, .35, cz), (cx + .16, high, cz + .16), frame))
    boxes += [((-x, high - .16, z - .1), (x, high, z), frame), ((-x, high - .16, -z), (x, high, -z + .1), frame)]
    if door:
        boxes.append(((-.42, 0, z - .1), (.42, 1.7, z + .04), WOOD))
    return [((a[0] + x0, a[1], a[2] + z0), (b[0] + x0, b[1], b[2] + z0), c) for a, b, c in boxes]


def tower(x0, z0, half, high, colour=STONE):
    boxes = [((x0 - half, 0, z0 - half), (x0 + half, high, z0 + half), colour),
             ((x0 - half - .12, high, z0 - half - .12), (x0 + half + .12, high + .25, z0 + half + .12), DARK)]
    for sx in (-1, 0, 1):
        for sz in (-1, 0, 1):
            if sx or sz:
                cx, cz = x0 + sx * half, z0 + sz * half
                boxes.append(((cx - .14, high + .25, cz - .14), (cx + .14, high + .55, cz + .14), colour))
    return boxes


def flag(x, y, z, high=1.6):
    return [((x - .04, y, z - .04), (x + .04, y + high, z + .04), BEAM),
            ((x + .04, y + high - .62, z - .02), (x + .95, y + high - .04, z + .02), TEAM)]


def buildings():
    towers = [t for x in (-1.9, 1.9) for z in (-1.9, 1.9) for t in tower(x, z, .5, 3.6)]
    roofs = [f for x in (-1.9, 1.9) for z in (-1.9, 1.9) for f in cap(x, z, .5, 4.0, 5.3, TEAM)]
    model("keep", towers + hall(3.4, 3.4, 4.2, STONE, DARK) + flag(0, 6.2, 0, 1.8)
          + [((-.7, 0, 1.6), (.7, 2.2, 1.78), WOOD), ((-1.2, 2.6, 1.62), (-.6, 3.3, 1.75), BLACK),
             ((.6, 2.6, 1.62), (1.2, 3.3, 1.75), BLACK)], gable(3.4, 3.4, 4.2, 6.3, TEAM, STONE) + roofs)
    model("house", hall(2.5, 2.2, 1.7) + [((.6, 1.7, -.7), (1.0, 3.3, -.3), STONE), ((.7, .8, 1.05), (1.05, 1.25, 1.13),
                                                                                     BLACK)],
          gable(2.5, 2.2, 1.7, 3.0, TEAM, PALE))
    model("barracks", hall(3.6, 2.4, 2.1, STONE, BEAM, 0, -.5) + flag(1.5, 0, 1.6, 2.6)
          + [((-1.7, 0, .9), (-1.55, 1.5, 1.05), WOOD), ((-1.9, .9, .9), (-1.3, 1.05, 1.05), WOOD),
             ((-.9, 0, 1.2), (.7, .7, 1.3), PLANK), ((-.8, .1, 1.3), (-.7, 1.2, 1.36), IRON),
             ((-.4, .1, 1.3), (-.3, 1.2, 1.36), IRON), ((0, .1, 1.3), (.1, 1.2, 1.36), IRON)],
          gable(3.6, 2.4, 2.1, 3.5, TEAM, STONE, 0, -.5))
    model("range", hall(3.6, 1.4, 1.9, PALE, BEAM, 0, -.65) + flag(1.5, 0, .9, 2.4)
          + [b for x in (-1.2, 0) for b in (((x - .4, .5, .95), (x + .4, 1.4, 1.1), STRAW),
                                            ((x - .16, .8, 1.1), (x + .16, 1.1, 1.14), (.75, .2, .16)),
                                            ((x - .4, 0, .95), (x - .3, .5, 1.05), WOOD),
                                            ((x + .3, 0, .95), (x + .4, .5, 1.05), WOOD))],
          gable(3.6, 1.4, 1.9, 2.9, TEAM, PALE, 0, -.65))
    rails = [((-1.8, y, 1.6), (1.8, y + .1, 1.7), PLANK) for y in (.4, .8)]
    rails += [((x, 0, 1.55), (x + .12, 1.1, 1.72), WOOD) for x in (-1.8, -.6, .6, 1.68)]
    model("stable", hall(3.6, 2.2, 2.0, PLANK, BEAM, 0, -.6, False) + rails + flag(1.5, 0, 1.2, 2.6)
          + [((x, 0, .4), (x + .9, 1.6, .56), BLACK) for x in (-1.5, -.45, .6)]
          + [((-1.6, 0, .9), (-.8, .5, 1.4), STRAW)], gable(3.6, 2.2, 2.0, 3.3, TEAM, PLANK, 0, -.6))
    model("store", hall(2.4, 1.6, 1.6, PLANK, BEAM, 0, -.2)
          + [((-1.1, 0, .75), (-.3, .3, 1.15), WOOD), ((-1.0, .3, .8), (-.4, .55, 1.1), WOOD),
             ((.5, 0, .7), (1.1, .5, 1.15), BEAM), ((.56, .5, .76), (1.04, .6, 1.09), GOLD)],
          gable(2.4, 1.6, 1.6, 2.5, TEAM, PLANK, 0, -.2))
    model("tower", tower(0, 0, .8, 4.2) + flag(0, 4.4, 0, 1.9) + [((-.3, 0, .72), (.3, 1.4, .84), WOOD),
                                                                ((-.12, 2.4, .72), (.12, 3.2, .84), BLACK)])
    model("wall", [((-.5, 0, -.5), (.5, 1.6, .5), STONE), ((-.5, 1.6, -.5), (.5, 1.75, .5), DARK),
                   ((-.5, 1.75, -.5), (-.1, 2.1, .5), STONE), ((.2, 1.75, -.5), (.5, 2.1, .5), STONE)])
    model("gate", [((-1.5, 0, -.5), (-.65, 2.6, .5), STONE), ((.65, 0, -.5), (1.5, 2.6, .5), STONE),
                   ((-1.5, 2.6, -.5), (1.5, 3.1, .5), DARK), ((-1.2, 3.1, -.06), (1.2, 3.7, .06), TEAM)])
    model("gate-doors", [((-.65, 0, -.12), (-.03, 2.4, .12), WOOD), ((.03, 0, -.12), (.65, 2.4, .12), WOOD),
                         ((-.6, .6, .12), (.6, .75, .16), IRON), ((-.6, 1.6, .12), (.6, 1.75, .16), IRON)])


def things():
    def leaves(x, y, z, r, h, colour):
        return ((x - r, y, z - r), (x + r, y + h, z + r), colour)
    model("tree-oak", [((-.13, 0, -.13), (.13, 1.5, .13), BEAM), leaves(0, 1.2, 0, .85, 1.0, LEAF),
                       leaves(.2, 1.9, -.15, .62, .9, LEAF2), leaves(-.35, 1.6, .3, .5, .7, LEAF2)])
    model("tree-pine", [((-.11, 0, -.11), (.11, .9, .11), BEAM)], sum((cap(0, 0, r, y, y + h, c) for r, y, h, c in (
        (.95, .7, 1.3, PINE), (.78, 1.4, 1.2, (.24, .43, .27)), (.55, 2.1, 1.3, PINE))), []) + [
        ([(-r, y, -r), (r, y, -r), (r, y, r), (-r, y, r)], (.12, .24, .16)) for r, y in ((.95, .7), (.78, 1.4),
                                                                                        (.55, 2.1))])
    model("gold", [((-.8, 0, -.55), (.35, .75, .5), DARK), ((-.25, 0, -.8), (.75, 1.05, .2), STONE),
                   ((-.2, 0, .1), (.85, .5, .8), DARK), ((-.6, .7, -.2), (-.2, .95, .2), GOLD),
                   ((.1, 1.0, -.6), (.5, 1.25, -.2), GOLD), ((.7, .35, -.5), (.92, .65, -.15), GOLD),
                   ((.15, .4, .7), (.5, .68, .92), GOLD), ((-.95, .2, .0), (-.7, .5, .35), GOLD)])
    model("rock", [((-.9, 0, -.6), (.5, .8, .7), STONE), ((-.3, 0, -.9), (.9, .55, .3), DARK),
                   ((-.4, .8, -.3), (.2, 1.2, .3), STONE)])
    model("arrow", [((-.02, -.02, -.4), (.02, .02, .4), WOOD), ((-.05, -.05, .4), (.05, .05, .52), IRON),
                    ((-.06, -.01, -.4), (.06, .01, -.24), PALE)])
    n, ring = 28, []
    for i in range(n):
        a, b = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n
        at = lambda t, r: (r * math.sin(t), 0.0, r * math.cos(t))
        ring.append(([at(a, .5), at(b, .5), at(b, .43), at(a, .43)], TEAM))
    model("ring", [], ring)
    model("tile", [], [([(-.5, 0, .5), (.5, 0, .5), (.5, 0, -.5), (-.5, 0, -.5)], TEAM)])
    text("materials/team.material.json", '{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0, '
         '"tinted": 2 } }\n')
    text("materials/mark.material.json", '{ "version": 1, "shader": "ember.unlit", "params": { "tinted": 1.01 } }\n')


# ---- Prefabs -------------------------------------------------------------------------------------------------------

def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    text("prefabs/%s.json" % name, json.dumps(out, indent=1) + "\n")


def team(name):
    return {"asset": "model." + name, "material": "material.team", "instanced": True}


def unit(name, kind, health, armour, speed, radius=.42, rank=0, sight=11, scale=.72, priority=2, levels=True, **more):
    fight = more.pop("UnitFighter", None)
    out = {"Transform": {"scale": [scale] * 3}, "Model": team(name),
           "BakedAnimator": {"clip": "Idle"},
           "Health": {"max": health, "destroyOnDeath": True}, "Team": {"id": 1},
           "Selectable": {"kind": kind, "radius": radius + .1, "height": 1.7, "priority": priority},
           "Unit": {"speed": speed, "radius": radius, "rank": rank}, "OrderQueue": {},
           "Armour": {"kind": armour}, "Sight": {"radius": sight}, **more}
    if fight:
        out["UnitFighter"] = fight
    if levels:
        out["DetailLevels"] = {"middle": "model.%s-middle" % name, "far": "model.%s-far" % name,
                               "middleBelow": .3, "farBelow": .14}   # a phone draws 200 of them (F3-151)
    prefab(name, out)


def building(name, health, half, height, sight=10, **more):
    prefab(name, {"Transform": {}, "Model": team(name), "Health": {"max": health, "destroyOnDeath": True},
                  "Team": {"id": 1}, "Building": {"type": name},
                  "Selectable": {"kind": name, "radius": half, "height": height, "priority": 0},
                  "Armour": {"kind": "stone"}, "Sight": {"radius": sight}, **more})


def node(name, kind, left, places, radius, height, vanishes=True):
    prefab(name, {"Transform": {}, "Model": team(name), "Team": {"id": -1},
                  "Selectable": {"kind": kind, "radius": .8, "height": height, "priority": 0},
                  "ResourceNode": {"kind": kind, "left": left, "places": places, "radius": radius,
                                   "vanishes": vanishes}})


def prefabs():
    unit("worker", "worker", 25, "cloth", 3.3, priority=1, Gatherer={"most": 10, "seconds": .8}, Builder={})
    unit("swordsman", "soldier", 60, "iron", 3.3, UnitFighter={"weapon": "sword", "damage": 9, "every": 1.0,
                                                               "strikeAfter": .4})
    unit("archer", "archer", 35, "cloth", 3.4, rank=1, UnitFighter={
        "weapon": "arrow", "damage": 7, "range": 7, "look": 10, "every": 1.2, "shotSpeed": 16, "strikeAfter": .35})
    unit("rider", "rider", 90, "iron", 5.2, radius=.62, sight=13, UnitFighter={
        "weapon": "spear", "damage": 13, "every": 1.2, "range": .9, "strikeAfter": .4})
    unit("ram", "ram", 160, "wood", 2.2, radius=.8, rank=2, sight=8, scale=.85, levels=False, UnitFighter={
        "weapon": "ram", "damage": 32, "every": 2.0, "range": .9, "look": 9, "strikeAfter": .6})
    building("keep", 1600, 2.4, 5, 13, Production={})
    building("house", 300, 1.3, 2.6, 8)
    building("barracks", 700, 1.9, 3, Production={})
    building("range", 600, 1.8, 2.8, Production={})
    building("stable", 700, 1.9, 3, Production={})
    building("store", 350, 1.2, 2.2, 8)
    building("tower", 500, .95, 5, 13, UnitFighter={"weapon": "arrow", "damage": 9, "range": 9, "look": 10,
             "every": 1.2,
                                                    "shotSpeed": 16, "strikeAfter": .1})
    building("wall", 250, .5, 1.8, 3)
    building("gate", 500, 1.4, 3, 6)
    path = os.path.join(ASSETS, "prefabs", "gate.json")
    with open(path, encoding="utf-8") as f:
        gate = json.load(f)
    doors = {"Transform": {}, "Model": team("gate-doors")}
    prefab("gate", gate["components"], [{"name": "doors", "components": doors}])
    node("tree-oak", "wood", 120, 3, .45, 2.4)
    node("tree-pine", "wood", 120, 3, .45, 3)
    node("gold", "gold", 1200, 6, 1.0, 1.2)
    prefab("rock", {"Transform": {}, "Model": team("rock")})
    prefab("start", {"Transform": {}, "StartPlace": {"team": 1}})


# ---- The land ------------------------------------------------------------------------------------------------------

noise, smooth = make_hills.noise, make_hills.smooth


def even(x, z, scale, seed):
    """Noise that is the same when the map is turned round its middle."""
    return (noise(x / scale + 40, z / scale + 40, seed) + noise(-x / scale + 40, -z / scale + 40, seed)) / 2


class Map:
    def __init__(self, name, size, start, sand=1.1):
        self.name, self.size, self.start, self.half = name, size, start, size / 2
        self.gold, self.sand_wide = [], sand

    def across(self, x, z):
        """How far beyond the middle, and how far along it."""
        return (x + z) / math.sqrt(2), (x - z) / math.sqrt(2)

    def calm(self, x, z):
        """0 where people build, 1 far from it."""
        near = min(math.hypot(x - s * self.start, z - s * self.start) for s in (-1, 1))
        for gx, gz in self.gold:
            near = min(near, math.hypot(x - gx, z - gz) + 9, math.hypot(x + gx, z + gz) + 9)
        return smooth(13, 24, near)

    def rim(self, x, z):
        edge = self.half - max(abs(x), abs(z))
        return (1 - smooth(1, 7, edge + 1.5 * even(x, z, 4, 9))) * (5 + 5 * even(x, z, 6, 8))

    def height(self, x, z):
        raise NotImplementedError

    def sand(self, x, z):
        """How far from sand, in metres."""
        return 99.0

    def fits(self, x, z):
        """Whether a tree can stand here."""
        h = [self.height(x + dx, z + dz) for dx, dz in ((-1, 0), (1, 0), (0, -1), (0, 1))]
        flat = max(h) - min(h) < 1.2 and self.half - max(abs(x), abs(z)) > 4
        clear = all(math.hypot(x - s * self.start, z - s * self.start) > 9 for s in (-1, 1))
        for gx, gz in self.gold:
            clear &= math.hypot(x - gx, z - gz) > 3.5 and math.hypot(x + gx, z + gz) > 3.5
        return flat and clear and self.sand(x, z) > 2.5


class Fords(Map):
    """A river from corner to corner, with two fords."""

    def __init__(self):
        super().__init__("fords", 96, -28.5)
        self.gold = [(-38, -20), (-19, -38), (-14, -8), (-40, 6)]

    def river(self, x, z):
        d, s = self.across(x, z)
        ford = 1 - smooth(4.5, 8, abs(abs(s) - 25))
        return abs(d - 3.0 * math.sin(s / 11.0)), ford

    def height(self, x, z):
        away, ford = self.river(x, z)
        h = 1.6 * (even(x, z, 14, 2) - .5) * self.calm(x, z)
        bank = 1 - smooth(3.0, 7.0, away)
        return h + (((-.78 if ford > .5 else -2.4) * ford + -2.4 * (1 - ford)) - h) * bank + self.rim(x, z) * smooth(
            4, 9, away)

    def sand(self, x, z):
        return max(0.0, self.river(x, z)[0] - 4.4)


class Pass(Map):
    """A ridge from corner to corner: a climb over its middle, and a way round at either end."""

    def __init__(self):
        super().__init__("pass", 128, -43.5)
        self.gold = [(-54, -34), (-33, -54), (-26, -20), (-54, 0), (-10, 14)]

    def height(self, x, z):
        d, s = self.across(x, z)
        d += 3 * math.sin(s / 13.0)
        h = 2.0 * (even(x, z, 17, 3) - .5) * self.calm(x, z)
        ridge = 9.5 * (1 - smooth(6, 12, abs(d))) + 2.5 * (even(x, z, 6, 5) - .5) * (1 - smooth(5, 11, abs(d)))
        climb = 4.0 * (1 - smooth(5, 24, abs(d)))
        over = 1 - smooth(5, 10, abs(s))
        around = 1 - smooth(5, 10, abs(abs(s) - 52))
        flat = max(over, around)
        return h * (1 - flat * .7) + ridge * (1 - flat) + climb * over + self.rim(x, z)

    def sand(self, x, z):
        d, s = self.across(x, z)
        return max(0.0, abs(s) - 2.5) if abs(d + 3 * math.sin(s / 13.0)) < 26 else 99.0


def land(m, water):
    cell = 1.0 if m.size % 64 == 0 else 0.5   # a side has a multiple of 64 cells of 1 or 0.5 m
    cells = round(m.size / cell)
    make_hills.CELLS, make_hills.HOUSE = cells, -1.0
    make_hills.LOW, make_hills.HIGH = -10.0, 30.0
    make_hills.height = lambda x, z: m.height(x * cell, z * cell)
    make_hills.path_near = lambda x, z: (m.sand(x * cell, z * cell) + 1.2, 0.0)
    make_hills.terrain()
    with open(make_hills.path_of("terrain/hills.terrain"), "r+b") as f:
        f.seek(16)
        f.write(struct.pack(">f", cell))
    for ending in ("terrain", "terrain.json"):
        os.replace(make_hills.path_of("terrain/hills." + ending),
                   make_hills.path_of("terrain/%s.%s" % (m.name, ending)))
    with open(os.path.join(ASSETS, "terrain", m.name + ".terrain.json"), encoding="utf-8") as f:
        content = json.load(f)
    content["data"] = "heights." + m.name
    if water:
        content["waters"] = [water]
    text("terrain/%s.terrain.json" % m.name, json.dumps(content, indent=1) + "\n")


def game_map(m, woods, single, seed):
    rnd, objects, taken, count = random.Random(seed), [], [], {}

    def put(name, kind, x, z, turn=0.0, **setting):
        count[name] = count.get(name, 0) + 1
        out = {"name": "%s-%d" % (name, count[name]), "prefab": "prefab." + kind,
               "position": [round(x, 2), round(m.height(x, z), 2), round(z, 2)], "rotation": [round(turn), 0, 0],
               "scale": 1}
        if setting:
            out["set"] = {k.replace("_", "."): v for k, v in setting.items()}
        objects.append(out)

    def both(name, kind, x, z, turn=0.0):
        put(name, kind, x, z, turn)
        put(name, kind, -x, -z, turn + 180)
        taken.extend([(x, z), (-x, -z)])
    s = m.start
    for i, side in enumerate((1, -1)):
        put("start", "start", side * s, side * s, 45 + 180 * i, StartPlace_team=i + 1)
        put("keep", "keep", side * s, side * s, 0, Team_id=i + 1)
    for x, z in m.gold:
        both("gold", "gold", x, z, rnd.randrange(360))

    def tree(x, z):
        x, z = math.floor(x) + .5, math.floor(z) + .5
        if m.fits(x, z) and all(math.hypot(x - a, z - b) > 1.3 for a, b in taken):
            both("tree", "tree-oak" if noise(x / 20, z / 20, 77) > .45 else "tree-pine", x, z, rnd.randrange(360))
    for x, z, r, n in woods:
        for _ in range(n):
            a, d = rnd.random() * 2 * math.pi, r * math.sqrt(rnd.random())
            tree(x + d * math.cos(a), z + d * math.sin(a))
    for _ in range(single):
        x, z = (rnd.random() - .5) * m.size, (rnd.random() - .5) * m.size
        if x + z < 0:
            tree(x, z)
    for _ in range(14):
        x, z = (rnd.random() - .5) * m.size, (rnd.random() - .5) * m.size
        if m.fits(x, z) and all(math.hypot(x - a, z - b) > 3 for a, b in taken):
            both("rock", "rock", x, z, rnd.randrange(360))
    lines = ",\n    ".join(json.dumps(each) for each in objects)
    text("maps/%s.map.json" % m.name, '{\n  "version": 5,\n  "environment": "env.day",\n  "objects": [\n    ' + lines
         + '\n  ],\n  "terrain": { "map": "terrain.%s" }\n}\n' % m.name)
    print(m.name, count)


def files():
    text("environments/day.env.json", json.dumps({
        "version": 2, "sky": {"top": "#4388d4", "horizon": "#dcebf2", "ground": "#93ab80"},
        "sun": {"yaw": 35, "pitch": 50, "color": "#fff0d2", "intensity": 2.3}, "shadows": {"distance": 70},
        "ambient": {"sky": "#c4daf2", "ground": "#8f9a70", "intensity": .6},
        "fog": {"color": "sky", "start": 90, "end": 260}}, indent=1) + "\n")
    os.makedirs(os.path.join(ASSETS, "textures"), exist_ok=True)
    for name in ("grass", "rock", "sand", "snow"):
        shutil.copyfile(os.path.join(HERE, "..", "demo-rpg3d", "core", "assets", "textures", "ground-%s.png" % name),
                        os.path.join(ASSETS, "textures", "ground-%s.png" % name))


def sounds():
    rnd = random.Random(3)
    rate = 22050

    def save(name, samples):
        peak = max(abs(s) for s in samples)
        path = os.path.join(ASSETS, "sounds", name + ".wav")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with wave.open(path, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(rate)
            w.writeframes(b"".join(struct.pack("<h", int(s / peak * .8 * 32767)) for s in samples))

    def blow(seconds, tones, hiss, fall):
        out, low = [], 0.0
        for i in range(int(rate * seconds)):
            t = i / rate
            low += (rnd.uniform(-1, 1) - low) * .35
            out.append(math.exp(-t * fall) * (hiss * low + sum(a * math.sin(2 * math.pi * f * t) for f, a in tones)))
        return out
    save("chop", blow(.16, [(180, .5), (310, .3)], 1.0, 38))
    save("sword", blow(.28, [(1830, .4), (2710, .3), (3940, .2)], .5, 20))
    save("arrow", blow(.2, [(240, .2)], 1.0, 22))
    save("ram", blow(.5, [(62, 1.0), (95, .6)], .8, 9))
    save("fall", blow(.9, [(55, .5)], 1.4, 5))

    def notes(name, tones, each, last):
        out = []
        for k, f in enumerate(tones):
            for i in range(int(rate * (last if k == len(tones) - 1 else each))):
                t = i / rate
                out.append(math.exp(-t * 5) * min(1, t * 200) * (math.sin(2 * math.pi * f * t)
                                                               + .4 * math.sin(4 * math.pi * f * t)))
        save(name, out)
    notes("done", (523, 784), .12, .4)
    notes("alarm", (392, 330, 392), .16, .4)
    notes("order", (660,), .1, .09)
    notes("no", (196,), .1, .16)
    notes("won", (392, 523, 659, 784), .16, 1.0)
    notes("lost", (392, 349, 311, 262), .22, 1.0)


def manifest():
    kinds = {"environments": ("env", "environment"), "maps": ("map", "json"), "strings": ("strings", "json"),
             "materials": ("material", "material"), "models": ("model", "model"), "prefabs": ("prefab", "json"),
             "rules": ("rules", "json"), "sounds": ("sound", "sound"), "terrain": ("terrain", "json"),
             "textures": ("texture", "texture")}
    strikes = {"worker": "1H_Melee_Attack_Chop", "swordsman": "1H_Melee_Attack_Slice_Diagonal", "archer":
               "2H_Ranged_Shoot", "rider": "1H_Melee_Attack_Slice_Diagonal", "ram": "1H_Melee_Attack_Chop"}
    rows = [("input.strategy", "input.json", "json", "")]
    for folder, (short, kind) in kinds.items():
        where = os.path.join(ASSETS, folder)
        for name in sorted(os.listdir(where)) if os.path.isdir(where) else ():
            stem = name.split(".")[0]
            path = folder + "/" + name
            if name.endswith(".terrain"):
                rows.append(("heights." + stem, path, "binary", ""))
            elif not name.endswith(".txt"):
                strike = strikes.get(stem.split("-")[0]) if name.endswith(".glb") else None
                bake = ', "bake": ["Idle", "Running_A", "%s", "Death_A"]' % strike if strike else ""
                rows.append((short + "." + stem, path, kind, bake))
    text("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        '  {"id": "%s", "path": "%s", "type": "%s", "group": "global"%s}' % r for r in sorted(rows)) + "\n] }\n")


if __name__ == "__main__":
    if "manifest" not in sys.argv:
        fix_alpha()
        buildings()
        things()
        prefabs()
        files()
        sounds()
        fords, high = Fords(), Pass()
        land(fords, {"height": -.6, "from": [0, 0]})
        land(high, None)
        game_map(fords, [(-41, -30, 5, 34), (-29, -42, 5, 34), (-22, -20, 5, 22), (-8, -36, 6, 26), (-36, 16, 7, 34),
                         (10, -40, 5, 18), (-30, -4, 5, 20)], 30, 5)
        game_map(high, [(-57, -44, 5, 34), (-44, -57, 5, 34), (-36, -34, 5, 24), (-14, -44, 7, 40), (-44, -14, 7, 40),
                        (-22, -4, 6, 30), (14, -40, 6, 26), (-40, 20, 6, 26)], 60, 8)
    manifest()

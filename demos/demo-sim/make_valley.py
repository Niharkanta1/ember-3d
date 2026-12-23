"""Makes the world of the colony demo (F3-152): buildings and things, their prefabs, light, sounds, land and the map.
Run it in this folder: python make_valley.py

It writes over the map. "python make_valley.py manifest" only lists the files again, after changes by hand. The people
are the workers of demo-strategy (make_units.py there), copied. After it, bring the files into the editor's form:
EMBER_WRITE_LEVELS=1 ../../gradlew :ember-devtools:test --tests *DemoLevelFilesTest --rerun
"""
import json
import math
import os
import random
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
STRATEGY = os.path.join(HERE, "..", "demo-strategy")
sys.path.insert(0, STRATEGY)
import make_maps as base  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
base.ASSETS = base.make_tiles.ASSETS = base.make_hills.ASSETS = ASSETS
from make_maps import BEAM, BLACK, DARK, IRON, PALE, PLANK, STONE, STRAW, WOOD, cap, gable, hall  # noqa: E402

text, model, prefab, noise, smooth = base.text, base.model, base.prefab, base.noise, base.smooth
WHITE = (.95, .95, .95, 1.0)    # takes all of the entity's tint: leaves, crops, clothes
SHADE = (.78, .78, .78, 1.0)
TILES, THATCH, SOIL, SLATE = (.66, .30, .20), (.74, .60, .34), (.36, .26, .18), (.36, .40, .46)


# ---- Buildings, their front along +Z -------------------------------------------------------------------------------

def lamps(name, boxes):
    """What shines at night, as a model of its own."""
    model("lamp-" + name, [(a, b, WHITE) for a, b in boxes])


def buildings():
    model("house", hall(2.5, 2.2, 1.7) + [((.6, 1.7, -.7), (1.0, 3.3, -.3), STONE)],
          gable(2.5, 2.2, 1.7, 3.0, TILES, PALE))
    lamps("house", [((.68, .8, 1.04), (1.08, 1.25, 1.14)), ((-1.08, .8, 1.04), (-.68, 1.25, 1.14))])
    model("store", hall(3.4, 2.2, 2.0, PLANK, BEAM, 0, -.2, False)
          + [((-.8, 0, .85), (.8, 1.7, .95), BEAM), ((-1.6, 0, 1.0), (-1.0, .5, 1.4), WOOD),
             ((-1.5, .5, 1.05), (-1.1, .85, 1.35), WOOD), ((1.0, 0, 1.0), (1.6, .6, 1.4), PLANK)],
          gable(3.4, 2.2, 2.0, 3.4, THATCH, PLANK, 0, -.2))
    rows = [((-1.75, .1, z), (1.75, .5, z + .32), WHITE if i % 2 else SHADE) for i, z in
            enumerate((-1.7, -1.1, -.5, .1, .7, 1.3))]
    model("field", [((-1.9, 0, -1.9), (1.9, .1, 1.9), SOIL)] + rows)
    model("woodcutter", hall(2.4, 1.5, 1.6, PLANK, BEAM, 0, -.5)
          + [((-1.2, 0, .6), (-.2, .25, .9), WOOD), ((-1.2, 0, .9), (-.2, .25, 1.2), BEAM),
             ((-1.15, .25, .75), (-.25, .5, 1.05), WOOD), ((.5, 0, .7), (.9, .45, 1.1), BEAM),
             ((.62, .45, .86), (.78, 1.0, .92), IRON)], gable(2.4, 1.5, 1.6, 2.6, THATCH, PLANK, 0, -.5))
    model("quarry", hall(2.2, 1.3, 1.6, STONE, BEAM, 0, -.6)
          + [((-1.2, 0, .4), (-.4, .5, 1.1), STONE), ((-.9, .5, .5), (-.45, .8, .95), DARK),
             ((.3, 0, .5), (1.2, .35, 1.2), STONE), ((.5, .35, .6), (.9, .65, 1.0), STONE)],
          gable(2.2, 1.3, 1.6, 2.5, SLATE, STONE, 0, -.6))
    model("kitchen", hall(2.5, 1.9, 1.8, PALE, BEAM, 0, -.3) + [((-1.1, 0, -.8), (-.4, 3.5, -.2), STONE),
          ((-1.0, 3.5, -.7), (-.5, 3.7, -.3), DARK), ((.5, 0, .75), (1.2, .7, 1.25), PLANK),
          ((.6, .7, .85), (.9, .9, 1.15), STRAW)], gable(2.5, 1.9, 1.8, 3.0, TILES, PALE, 0, -.3))
    lamps("kitchen", [((-1.0, .8, .62), (-.6, 1.3, .7))])
    model("workshop", hall(3.4, 1.7, 1.9, STONE, BEAM, 0, -.5) + [((.9, 0, -.9), (1.5, 3.7, -.3), STONE),
          ((-1.5, 0, .7), (-.7, .55, 1.2), WOOD), ((-1.3, .55, .8), (-.9, .75, 1.1), IRON),
          ((.3, 0, .8), (1.4, .7, 1.2), PLANK), ((.5, .7, .9), (.8, .82, 1.1), IRON)],
          gable(3.4, 1.7, 1.9, 3.1, SLATE, STONE, 0, -.5))
    lamps("workshop", [((.6, .8, .32), (1.2, 1.3, .4))])
    model("well", [((-.7, 0, -.7), (.7, .7, -.45), STONE), ((-.7, 0, .45), (.7, .7, .7), STONE),
                   ((-.7, 0, -.45), (-.45, .7, .45), STONE), ((.45, 0, -.45), (.7, .7, .45), STONE),
                   ((-.45, .3, -.45), (.45, .4, .45), (.24, .42, .58)), ((-.65, .7, -.06), (-.53, 1.8, .06), BEAM),
                   ((.53, .7, -.06), (.65, 1.8, .06), BEAM), ((-.53, 1.5, -.04), (.53, 1.58, .04), WOOD)],
          gable(1.5, 1.2, 1.8, 2.4, THATCH, BEAM, over=.05))
    model("inn", hall(4.4, 2.8, 2.3, PALE, BEAM, 0, -.4) + [((-2.0, 0, -1.2), (-1.3, 4.6, -.5), STONE),
          ((1.4, 0, 1.2), (2.2, .6, 1.7), WOOD), ((-2.2, 0, 1.2), (-1.0, .45, 1.7), PLANK),
          ((.78, 1.9, 1.0), (.84, 2.0, 1.75), BEAM), ((.76, 1.3, 1.2), (.86, 1.85, 1.7), PLANK)],
          gable(4.4, 2.8, 2.3, 4.1, TILES, PALE, 0, -.4))
    lamps("inn", [((-1.8, .9, .94), (-1.3, 1.5, 1.04)), ((-1.1, .9, .94), (-.6, 1.5, 1.04)),
                  ((1.0, .9, .94), (1.5, 1.5, 1.04))])
    model("lantern", [((-.08, 0, -.08), (.08, 1.7, .08), BEAM), ((-.2, 1.7, -.2), (.2, 1.76, .2), IRON),
                      ((-.22, 2.1, -.22), (.22, 2.2, .22), IRON), ((-.4, 0, -.12), (.4, .1, .12), STONE)])
    lamps("lantern", [((-.15, 1.76, -.15), (.15, 2.1, .15))])


def things():
    def leaves(x, y, z, r, h, colour):
        return ((x - r, y, z - r), (x + r, y + h, z + r), colour)
    base.things()    # the ring, the tile and the materials; the rest of them goes again
    for name in ("tree-oak", "gold", "rock", "arrow"):
        os.remove(os.path.join(ASSETS, "models", name + ".gltf"))
    model("tree-birch", [((-.1, 0, -.1), (.1, 1.9, .1), (.88, .87, .82)), ((-.105, .5, -.105), (.105, .58, .105), DARK),
                         ((-.105, 1.1, -.105), (.105, 1.2, .105), DARK), leaves(0, 1.4, 0, .66, 1.1, WHITE),
                         leaves(.12, 2.3, -.1, .46, .9, SHADE), leaves(-.3, 1.7, .25, .4, .7, SHADE)])
    model("tree-pine", [((-.11, 0, -.11), (.11, .9, .11), BEAM)], sum((cap(0, 0, r, y, y + h, c) for r, y, h, c in (
        (.95, .7, 1.3, WHITE), (.78, 1.4, 1.2, SHADE), (.55, 2.1, 1.3, WHITE))), []) + [
        ([(-r, y, -r), (r, y, -r), (r, y, r), (-r, y, r)], SHADE) for r, y in ((.95, .7), (.78, 1.4), (.55, 2.1))])
    model("stone", [((-.9, 0, -.6), (.5, .8, .7), STONE), ((-.3, 0, -.9), (.9, .55, .3), DARK),
                    ((-.4, .8, -.3), (.2, 1.2, .3), STONE), ((.3, 0, .2), (1.0, .4, .9), STONE)])
    model("heap", [((-.35, 0, -.3), (.35, .3, .3), WHITE), ((-.2, .3, -.2), (.2, .5, .2), SHADE)])


# ---- Prefabs -------------------------------------------------------------------------------------------------------

def building(name, half, height, lamp=False, **more):
    children = [{"name": "lamp", "components": {"Transform": {}, "Model": {
        "asset": "model.lamp-" + name, "material": "material.mark", "instanced": True}}}] if lamp else ()
    prefab(name, {"Transform": {}, "Model": base.team(name), "Health": {"max": 300}, "Team": {"id": 1},
                  "Building": {"type": name},
                  "Selectable": {"kind": name, "radius": half, "height": height, "priority": 0}, **more}, children)


def node(name, kind, left, places, radius, height, vanishes):
    prefab(name, {"Transform": {}, "Model": base.team(name),
                  "Selectable": {"kind": kind, "radius": .8, "height": height, "priority": 0},
                  "ResourceNode": {"kind": kind, "left": left, "places": places, "radius": radius,
                                   "vanishes": vanishes}})


def prefabs():
    building("house", 1.4, 2.6, True, Comfort={"need": "REST", "places": 4, "perHour": .14})
    building("store", 1.8, 2.8)
    building("field", 1.9, .6, Workplace={"recipe": "grain", "places": 1})
    building("woodcutter", 1.3, 2.4)
    building("quarry", 1.3, 2.4)
    building("kitchen", 1.4, 2.8, True, Workplace={"recipe": "meals", "places": 2})
    building("workshop", 1.8, 2.8, True, Workplace={"recipe": "tools", "places": 2})
    building("well", .9, 2.2)
    building("inn", 2.3, 3.6, True, Comfort={"need": "JOY", "places": 14, "perHour": .5})
    building("lantern", .5, 2.2, True, Comfort={"need": "JOY", "places": 3, "perHour": .2})
    prefab("colonist", {
        "Transform": {"scale": [.72] * 3}, "Model": base.team("worker"), "BakedAnimator": {"clip": "Idle"},
        "Health": {"max": 20}, "Team": {"id": 1},
        "Selectable": {"kind": "colonist", "radius": .5, "height": 1.7, "priority": 2},
        "Unit": {"speed": 3.4, "radius": .36}, "Colonist": {},
        "DetailLevels": {"middle": "model.worker-middle", "far": "model.worker-far", "middleBelow": .3,
                         "farBelow": .14}})
    node("tree-birch", "wood", 24, 2, .4, 2.6, False)
    node("tree-pine", "wood", 24, 2, .4, 3, False)
    node("stone", "stone", 240, 4, 1.0, 1.2, True)
    prefab("start", {"Transform": {}, "StartPlace": {"team": 1}})


# ---- The land ------------------------------------------------------------------------------------------------------

LAKE = (25, -17, 11)


class Valley:
    name, size, half = "valley", 96, 48.0

    def height(self, x, z):
        home = smooth(15, 30, math.hypot(x, z - 4))
        h = 2.2 * (noise(x / 13 + 40, z / 13 + 40, 2) - .5) * home
        edge = self.half - max(abs(x), abs(z)) + 3 * noise(x / 7 + 9, z / 7 + 9, 5)
        rim = (1 - smooth(2, 13, edge)) * (3 + 3 * noise(x / 9 + 50, z / 9 + 50, 8))
        rim *= smooth(3, 8, abs(x + 2) if z < 0 else 99)    # the road into the valley
        lake = math.hypot((x - LAKE[0]) * .85, z - LAKE[1]) + 2.5 * (noise(x / 5 + 9, z / 5 + 9, 4) - .5)
        deep = 1 - smooth(LAKE[2] - 5, LAKE[2] + 3, lake)
        return (h + rim) * (1 - deep) - 2.6 * deep

    def sand(self, x, z):
        shore = abs(math.hypot((x - LAKE[0]) * .85, z - LAKE[1]) - LAKE[2] + .5) - 1.5
        road = abs(x + 2 + 1.5 * math.sin(z / 6)) - .9 if z < -4 else 99
        return max(0.0, min(shore, road))

    def fits(self, x, z):
        h = [self.height(x + dx, z + dz) for dx, dz in ((0, 0), (-1, 0), (1, 0), (0, -1), (0, 1))]
        return (max(h) - min(h) < 1.2 and min(h) > -.2 and self.half - max(abs(x), abs(z)) > 5
                and math.hypot(x, z - 4) > 17 and self.sand(x, z) > 1.5)


def the_map(m):
    rnd, objects, taken, count = random.Random(11), [], [], {}

    def put(name, kind, x, z, turn=0.0, **setting):
        count[name] = count.get(name, 0) + 1
        out = {"name": "%s-%d" % (name, count[name]), "prefab": "prefab." + kind,
               "position": [round(x, 2), round(m.height(x, z), 2), round(z, 2)], "rotation": [round(turn), 0, 0],
               "scale": 1}
        if setting:
            out["set"] = {k.replace("_", "."): v for k, v in setting.items()}
        objects.append(out)
        taken.append((x, z))
    put("start", "start", .5, 6.5)
    put("start", "start", -2, -41, StartPlace_team=2)
    for kind, x, z in (("store", 0, .5), ("house", -7.5, .5), ("house", -7.5, 5.5), ("kitchen", 6.5, .5),
                       ("well", 6, 5), ("lantern", .5, 4.5), ("field", -4, 11), ("field", 2, 11)):
        put(kind, kind, x, z)
    for x, z in ((17, 14), (20, 17), (16, 19), (30, 8), (33, 11), (-34, -28), (-31, -31), (34, 34), (37, 31)):
        put("stone", "stone", x, z, rnd.randrange(360))

    def tree(x, z):
        x, z = math.floor(x) + .5, math.floor(z) + .5
        if m.fits(x, z) and all(math.hypot(x - a, z - b) > 1.3 for a, b in taken):
            put("tree", "tree-birch" if noise(x / 16 + 30, z / 16 + 30, 77) > .42 else "tree-pine", x, z,
                rnd.randrange(360))
    for x, z, r, n in ((-26, 2, 9, 90), (-30, 22, 9, 80), (-10, 32, 8, 70), (16, 34, 8, 60), (-22, -22, 8, 60),
                       (36, 4, 6, 30)):
        for _ in range(n):
            a, d = rnd.random() * 2 * math.pi, r * math.sqrt(rnd.random())
            tree(x + d * math.cos(a), z + d * math.sin(a))
    for _ in range(70):
        tree((rnd.random() - .5) * m.size, (rnd.random() - .5) * m.size)
    lines = ",\n    ".join(json.dumps(each) for each in objects)
    text("maps/valley.map.json", '{\n  "version": 5,\n  "environment": "env.day",\n  "objects": [\n    ' + lines
         + '\n  ],\n  "terrain": { "map": "terrain.valley" }\n}\n')
    print(count)


def files():
    base.files()
    looks = {"dawn": ("#6f8fc0", "#f4c9a4", "#8d8a78", 80, 16, "#ffc48c", 1.7, "#c4b8d0", "#8a7a6c", .55),
             "dusk": ("#4a4f8a", "#f0a070", "#6c6058", 290, 14, "#ff9a5c", 1.5, "#a89ac4", "#7a6658", .55),
             "night": ("#0b1230", "#26345c", "#141a26", 320, 40, "#8fa8ff", .7, "#5a6ca8", "#2c3450", .65)}
    for name, (top, horizon, ground, yaw, pitch, sun, strong, sky, below, ambient) in looks.items():
        text("environments/%s.env.json" % name, json.dumps({
            "version": 2, "sky": {"top": top, "horizon": horizon, "ground": ground},
            "sun": {"yaw": yaw, "pitch": pitch, "color": sun, "intensity": strong}, "shadows": {"distance": 70},
            "ambient": {"sky": sky, "ground": below, "intensity": ambient},
            "fog": {"color": "sky", "start": 90, "end": 260}}, indent=1) + "\n")
    base.sounds()
    for name in ("sword", "arrow", "ram", "lost"):
        os.remove(os.path.join(ASSETS, "sounds", name + ".wav"))
    for name in ("worker.glb", "worker-middle.glb", "worker-far.glb", "KayKit-License.txt"):
        shutil.copyfile(os.path.join(STRATEGY, "core", "assets", "models", name), os.path.join(ASSETS, "models", name))


def winter():
    """The same land with snow instead of grass, which the demo shows in winter."""
    with open(os.path.join(ASSETS, "terrain", "valley.terrain.json"), encoding="utf-8") as f:
        content = json.load(f)
    content["layers"][0]["texture"] = "texture.ground-snow"
    content["layers"][0]["metres"] = 18
    text("terrain/winter.terrain.json", json.dumps(content, indent=1) + "\n")


if __name__ == "__main__":
    if "manifest" not in sys.argv:
        base.fix_alpha()
        buildings()
        things()
        prefabs()
        files()
        valley = Valley()
        base.land(valley, {"height": -.7, "from": [LAKE[0], LAKE[1]]})
        winter()
        the_map(valley)
    base.manifest()
    path = os.path.join(ASSETS, "manifest.json")
    with open(path, encoding="utf-8") as f:
        content = f.read()
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(content.replace("input.strategy", "input.sim"))

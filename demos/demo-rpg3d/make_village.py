"""Makes Brook Hollow, the village of the RPG demo (F3-137): its land, houses, things, people, their days and the map.
Run it in this folder: python make_village.py

It writes over the village. All steps, from the repository's folder where nothing else is said:
1. python make_village.py, then python make_crypt.py (in this folder)
2. only for another crypt: gradlew :ember-editor:runChecks -Ppart=make-rpg
3. python make_crypt.py finish (in this folder)
4. EMBER_WRITE_LEVELS=1 gradlew :ember-devtools:test --tests *DemoLevelFilesTest --rerun (as the editor saves them)
5. gradlew bakeNavMeshes -Pgame=demo-rpg3d, and python make_village.py manifest for new files
"""
import json
import math
import os
import shutil
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "demo-tiles"))
import make_hills  # noqa: E402
import make_tiles  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
make_tiles.ASSETS = make_hills.ASSETS = ASSETS
text, model = make_tiles.text, make_tiles.model
WOOD, STONE, DARK, GOLD, PLASTER = (make_tiles.WOOD, make_tiles.STONE, make_tiles.DARK, make_tiles.GOLD,
                                    make_tiles.PLASTER)
PLANK, BEAM, IRON, BLACK = (.58, .41, .25), (.33, .22, .14), (.30, .32, .36), (.13, .14, .16)
RED, BLUE, GREEN, STRAW, PALE = (.66, .27, .20), (.27, .40, .60), (.30, .46, .28), (.80, .66, .36), (.88, .84, .74)
GLASS = (.24, .27, .30)
SOIL, LEAF, CREAM = (.36, .26, .18), (.42, .60, .28), (.90, .86, .78)
GROUND = -0.06     # the village green; the floor of the inn lies at 0


# ---- The land --------------------------------------------------------------------------------------------------------

ROADS = [[(0, 0), (-10, -5), (-17, -8)], [(0, 0), (12, -5), (15, -10), (24, -9)], [(0, 0), (12, 2), (20, 2)],
         [(0, 0), (4, 10), (15, 15)], [(0, 0), (-5, 10), (-10, 17)], [(0, 0), (-14, 3), (-27, 4)],
         [(0, 0), (1, -14), (0, -34), (0, -50)], [(-10, 17), (-16, 19)], [(1, -20), (8, -24)]]


def road_near(x, z):
    """Metres to the nearest road, less the square round the well."""
    best = math.hypot(x, z) - 5.0
    for road in ROADS:
        for (ax, az), (bx, bz) in zip(road, road[1:]):
            t = ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / ((bx - ax) ** 2 + (bz - az) ** 2)
            t = min(1.0, max(0.0, t))
            best = min(best, math.hypot(x - ax - t * (bx - ax), z - az - t * (bz - az)))
    return max(0.0, best), 0.0


def height(x, z):
    noise, smooth = make_hills.noise, make_hills.smooth
    away = math.hypot(x, z)
    d, _ = road_near(x, z)
    gentle = 1.6 * (noise(x / 13.0, z / 13.0, 2) - 0.4) * smooth(3, 8, d)
    hills = smooth(34, 60, away) * (10 + 9 * noise(x / 15.0, z / 15.0, 3))
    pass_ = 1 - smooth(4, 11, abs(x)) if z < 0 else 0.0          # the road to the north goes through
    hills *= 1 - 0.93 * pass_ * (1 - smooth(50, 58, -z))
    return GROUND + gentle * smooth(27, 40, away) + hills


def land():
    make_hills.CELLS = 128
    make_hills.HOUSE = -1.0
    make_hills.height, make_hills.path_near = height, road_near
    make_hills.terrain()
    for ending in ("terrain", "terrain.json"):
        os.replace(make_hills.path_of("terrain/hills." + ending), make_hills.path_of("terrain/hollow." + ending))
    with open(os.path.join(ASSETS, "terrain", "hollow.terrain.json"), encoding="utf-8") as f:
        content = json.load(f)
    content["data"] = "heights.hollow"
    text("terrain/hollow.terrain.json", json.dumps(content, indent=1) + "\n")


# ---- Models ----------------------------------------------------------------------------------------------------------

def gable(w, d, eaves, ridge, colour, over=.45, wall=None):
    """A roof along X with its overhang, and the walls below its ends."""
    x, z, t = w / 2 + over, d / 2 + over, .16
    low = eaves - over * (ridge - eaves) / (d / 2)
    dark = tuple(v * .72 for v in colour)
    faces = [([(-x, low, z), (x, low, z), (x, ridge, 0), (-x, ridge, 0)], colour),
             ([(x, low, -z), (-x, low, -z), (-x, ridge, 0), (x, ridge, 0)], colour),
             ([(-x, low - t, z), (-x, ridge - t, 0), (x, ridge - t, 0), (x, low - t, z)], dark),
             ([(x, low - t, -z), (x, ridge - t, 0), (-x, ridge - t, 0), (-x, low - t, -z)], dark),
             ([(-x, low - t, z), (x, low - t, z), (x, low, z), (-x, low, z)], dark),
             ([(x, low - t, -z), (-x, low - t, -z), (-x, low, -z), (x, low, -z)], dark)]
    for s in (-1, 1):
        for side in (-1, 1):
            band = [(s * x, low - t, side * z), (s * x, low, side * z), (s * x, ridge, 0), (s * x, ridge - t, 0)]
            faces.append((band if s * side > 0 else band[::-1], dark))
        if wall:
            end = [(s * w / 2, eaves - .05, d / 2), (s * w / 2, eaves - .05, -d / 2), (s * w / 2, ridge - t, 0)]
            faces.append((end if s > 0 else end[::-1], wall))
    return faces


def house(name, w, d, wall, roof, eaves=2.7, ridge=4.6, chimney=True):
    x, z = w / 2, d / 2
    boxes = [((-x, 0, -z), (x, .4, z), STONE), ((-x + .06, .4, -z + .06), (x - .06, eaves, z - .06), wall)]
    for cx in (-x, x - .16):
        for cz in (-z, z - .16):
            boxes.append(((cx, .4, cz), (cx + .16, eaves, cz + .16), BEAM))
    boxes += [((-x, eaves - .16, z - .1), (x, eaves, z), BEAM), ((-x, eaves - .16, -z), (x, eaves, -z + .1), BEAM),
              ((-.55, 0, z - .1), (.55, 2.1, z + .04), BEAM), ((-.45, .05, z - .1), (.45, 2.0, z + .07), PLANK),
              ((.28, .95, z), (.36, 1.05, z + .12), GOLD), ((-.7, 0, z), (.7, .14, z + .5), STONE)]
    for cx in ([-w / 3.2, w / 3.2] if w > 4.5 else [w / 3.0]):
        boxes += [((cx - .5, 1.05, z - .1), (cx + .5, 1.95, z + .03), BEAM),
                  ((cx - .62, .95, z), (cx + .62, 1.05, z + .1), WOOD)]
    if chimney:
        boxes.append(((x * .45, eaves, -z * .5), (x * .45 + .6, ridge + .6, -z * .5 + .6), STONE))
    model(name, boxes, gable(w, d, eaves, ridge, roof, wall=wall))
    panes = []
    for cx in ([-w / 3.2, w / 3.2] if w > 4.5 else [w / 3.0]):
        for a, b in ((-.42, -.03), (.03, .42)):
            for c, e in ((1.12, 1.47), (1.53, 1.88)):
                panes.append(((cx + a, c, z - .1), (cx + b, e, z + .05), GLASS))
    model(name + "-panes", panes)


def models():
    make_tiles.pieces()
    house("house-smith", 7, 5, PLASTER, RED)
    house("house-baker", 6, 5, CREAM, STRAW)
    house("house-herbs", 4.4, 4.4, (.70, .74, .58), GREEN, 2.4, 4.5)
    house("house-farm", 8, 5, (.74, .58, .42), STRAW, 2.6, 4.9)
    house("house-guard", 5, 4.4, STONE, BLUE, 2.8, 4.4)
    model("roof-inn", [((3.2, 4.7, -2), (4, 6.8, -1.2), STONE)], gable(12, 10, 3.0, 6.2, RED, wall=PLASTER))
    model("sign-inn", [((-.05, 0, -.05), (.05, 2.6, .05), BEAM), ((0, 2.4, -.04), (.95, 2.5, .04), BEAM),
                       ((.2, 1.75, -.04), (.9, 2.35, .04), PLANK), ((.38, 1.85, -.07), (.66, 2.2, .07), GOLD)])
    model("mill", [((-1.9, 0, -1.9), (1.9, 1, 1.9), STONE), ((-1.6, 1, -1.6), (1.6, 4.2, 1.6), PALE),
                   ((-1.35, 4.2, -1.35), (1.35, 6.4, 1.35), PALE), ((-.5, 0, 1.6), (.5, 2, 1.96), PLANK),
                   ((-.3, 5.3, 1.3), (.3, 5.7, 2.1), BEAM)], gable(2.9, 2.9, 6.3, 7.8, WOOD, .25, PALE))
    model("mill-panes", [((-.35, 2.6, 1.5), (.35, 3.3, 1.66), GLASS)])
    sails = [((-.18, -.18, -.12), (.18, .18, .12), BEAM)]
    for a in (0, 1):
        for s in (-1, 1):
            def turned(low, high, c):
                p = [low, high] if not a else [(low[1], low[0], low[2]), (high[1], high[0], high[2])]
                return (tuple(min(p[0][i], p[1][i]) for i in range(3)), tuple(max(p[0][i],
                                                                                  p[1][i]) for i in range(3)), c)
            sails += [turned((-.06, s * .1, -.05), (.06, s * 3.9, .05), WOOD),
                      turned((.06, s * .9, -.02), (.75, s * 3.8, .02), CREAM)]
    model("sails", sails)
    model("well", [((-1, 0, -1), (1, .8, -.7), STONE), ((-1, 0, .7), (1, .8, 1), STONE), ((-1, 0, -.7), (-.7, .8, .7),
                   STONE), ((.7, 0, -.7), (1, .8, .7), STONE), ((-.7, .3, -.7), (.7, .35, .7), (.16, .30, .42)),
                   ((-.95, .8, -.08), (-.8, 2.2, .08), BEAM), ((.8, .8, -.08), (.95, 2.2, .08), BEAM),
                   ((-.8, 1.75, -.06), (.8, 1.87, .06), WOOD), ((-.15, .95, -.15), (.15, 1.2, .15), PLANK)],
          gable(2, 1.4, 2.2, 2.9, STRAW, .25))
    model("forge", [((-2.4, 0, -1.9), (2.4, .1, 1.9), STONE), ((-2.4, .1, -1.9), (2.4, 2.6, -1.6), STONE)]
          + [((x, .1, 1.6), (x + .2, 2.7, 1.8), BEAM) for x in (-2.3, 2.1)]
          + [((-2.2, .1, -1.6), (-.7, 1, -.5), STONE), ((-1.9, .95, -1.35), (-1, 1.04, -.75), BLACK),
             ((-2, 1.9, -1.6), (-.9, 4.6, -.8), STONE)], gable(4.8, 3.8, 2.6, 4.0, RED, .3))
    model("embers", [((-1.85, 1.02, -1.3), (-1.05, 1.1, -.8), (.5, .16, .05))])
    model("anvil", [((-.25, 0, -.25), (.25, .45, .25), WOOD), ((-.4, .6, -.13), (.4, .8, .13), IRON),
                    ((-.15, .45, -.1), (.15, .6, .1), IRON)])
    model("bench", [((-1.4, .38, -.2), (1.4, .46, .2), PLANK), ((-1.2, 0, -.15), (-1.05, .38, .15), BEAM),
                    ((1.05, 0, -.15), (1.2, .38, .15), BEAM)])
    model("chair", [((-.22, .38, -.22), (.22, .45, .22), PLANK), ((-.22, .45, -.24), (.22, .95, -.18), WOOD)]
          + [((x, 0, z), (x + .06, .38, z + .06), BEAM) for x in (-.22, .16) for z in (-.22, .16)])
    model("table", [((-.8, .7, -.5), (.8, .78, .5), PLANK), ((-.1, 0, -.1), (.1, .7, .1), BEAM),
                    ((-.45, 0, -.08), (.45, .08, .08), BEAM), ((-.35, .78, -.1), (-.2, .95, .05), GOLD),
                    ((.25, .78, .1), (.4, .95, .25), GOLD)])
    model("bar", [((-1.8, 0, -.3), (1.8, 1, .3), WOOD), ((-1.95, 1, -.4), (1.95, 1.08, .4), PLANK),
                  ((-1.4, 1.08, -.1), (-1.2, 1.4, .1), GREEN), ((.9, 1.08, -.1), (1.1, 1.3, .1), GOLD)])
    model("stall", [((-1.5, 0, -.5), (1.5, .9, .5), WOOD), ((-1.5, .9, -.55), (1.5, .98, .55), PLANK),
                    ((-1.5, .9, -.6), (-1.4, 2.3, -.5), BEAM), ((1.4, .9, -.6), (1.5, 2.3, -.5), BEAM),
                    ((-1.5, 0, .9), (-1.4, 2, 1), BEAM), ((1.4, 0, .9), (1.5, 2, 1), BEAM)]
          + [((-1.1 + .55 * i, .98, -.2), (-.75 + .55 * i, 1.14, .1), STRAW) for i in range(5)],
          [([(-1.7 + .68 * i, 1.95, 1.2), (-1.02 + .68 * i, 1.95, 1.2), (-1.02 + .68 * i, 2.4, -.8),
             (-1.7 + .68 * i, 2.4, -.8)], RED if i % 2 else CREAM) for i in range(5)]
          + [([(-1.7, 2.39, -.8), (1.7, 2.39, -.8), (1.7, 1.94, 1.2), (-1.7, 1.94, 1.2)], RED)])
    model("field", [((-4 + 1.6 * i, 0, -4), (-3.1 + 1.6 * i, .16, 4), SOIL) for i in range(5)]
          + [((-3.65 + 1.6 * i, .16, -3.8 + .8 * j), (-3.45 + 1.6 * i, .5 + .12 * ((i * 3 + j) % 3), -3.6 + .8 * j),
              LEAF if (i + j) % 2 else STRAW) for i in range(5) for j in range(10)])
    model("herbs", [((-1.5, 0, -1), (1.5, .14, 1), SOIL)] + [((-1.3 + .5 * i, .14, -.8 + .55 * j),
          (-1.1 + .5 * i, .34 + .06 * ((i + j) % 3), -.6 + .55 * j), (LEAF, GREEN, (.62, .45, .66))[(i + 2 * j) % 3])
          for i in range(6) for j in range(3)])
    model("fence", [((-1, 0, -.05), (-.88, 1, .05), BEAM), ((-1, .35, -.03), (1, .45, .03), PLANK),
                    ((-1, .75, -.03), (1, .85, .03), PLANK)])
    model("lamp", [((-.06, 0, -.06), (.06, 2.2, .06), BEAM), ((-.06, 2.1, -.05), (.5, 2.2, .05), BEAM),
                   ((.3, 2.02, -.14), (.58, 2.1, .14), IRON), ((.3, 1.62, -.14), (.58, 1.68, .14), IRON)])
    model("bulb", [((.34, 1.68, -.1), (.54, 2.02, .1), GLASS)])
    model("logs", [((-.5, 0, .1), (.5, .22, .32), WOOD), ((-.5, 0, -.32), (.5, .22, -.1), PLANK),
                   ((-.5, .22, -.11), (.5, .44, .11), WOOD)])
    clothes()
    things()


def clothes():
    """What people wear, in the figure's own size, 2.27 m, round the bones chest, head and handslot."""
    skin = (.90, .75, .62)

    def tunic(name, colour, belt=BEAM, apron=None):
        boxes = [((-.5, -.42, -.36), (.5, .42, .36), colour), ((-.52, -.44, -.38), (.52, -.3, .38), belt)]
        if apron:
            boxes += [((-.34, -.78, .34), (.34, .3, .42), apron), ((-.4, -.34, -.4), (.4, -.26, .43), apron)]
        else:
            boxes.append(((-.46, -.62, -.33), (.46, -.42, .33), colour))
        model("wear-" + name, boxes)
    tunic("smith", (.35, .33, .36), BLACK, (.42, .28, .18))
    tunic("miller", CREAM, PLANK)
    tunic("innkeeper", (.60, .22, .28), BLACK, CREAM)
    tunic("herbs", (.36, .30, .48), GREEN)
    tunic("farmer", (.40, .52, .30), WOOD)
    tunic("baker", (.80, .60, .34), PLANK, CREAM)
    tunic("guard", BLUE, GOLD)
    tunic("child", (.84, .52, .24), WOOD)
    tunic("player", (.24, .44, .52), WOOD)

    def head(name, hair, back=.0, extra=()):
        boxes = [((-.5, .72, -.5), (.5, .98, .46), hair), ((-.54, .3 - back, -.55), (.54, .9, -.2), hair),
                 ((-.62, .08, -.42), (-.46, .85, .24), hair), ((.46, .08, -.42), (.62, .85, .24), hair)]
        model("hair-" + name, boxes + list(extra))
    brown, grey, red, blond, black = (.32, .20, .12), (.70, .69, .67), (.68, .30, .14), (.86, .70, .38), (.12, .11,
                                                                                                          .12)
    head("smith", black, 0, [((-.34, -.08, .3), (.34, .22, .56), black)])
    head("miller", grey, 0, [((-.58, .84, -.58), (.58, 1.12, .58), PALE), ((-.3, -.02, .34), (.3, .16, .54), grey)])
    head("innkeeper", red, .3, [((-.24, .7, -.8), (.24, 1.12, -.42), red)])
    head("herbs", grey, .5, [((-.86, .86, -.86), (.86, .94, .86), GREEN), ((-.5, .94, -.5), (.5, 1.2, .5), GREEN),
                             ((-.3, 1.2, -.3), (.3, 1.55, .3), GREEN)])
    head("farmer", brown, 0, [((-.9, .82, -.9), (.9, .9, .9), STRAW), ((-.5, .9, -.5), (.5, 1.2, .5), STRAW)])
    head("baker", blond, .2, [((-.48, .95, -.48), (.48, 1.36, .48), CREAM), ((-.56, 1.14, -.56), (.56, 1.42, .56),
                                                                            CREAM)])
    head("guard", brown, 0, [((-.6, .6, -.6), (.6, 1.08, .56), IRON), ((-.07, 1.08, -.4), (.07, 1.28, .3), RED)])
    head("child", blond, .1)
    head("player", brown, .15)
    model("tool-hammer", [((-.05, -.35, -.05), (.05, .55, .05), WOOD), ((-.12, .5, -.28), (.12, .78, .28), IRON)])
    model("tool-hoe", [((-.05, -.7, -.05), (.05, 1.1, .05), WOOD), ((-.18, 1.0, -.05), (.18, 1.1, .45), IRON)])
    model("tool-spear", [((-.04, -.9, -.04), (.04, 1.5, .04), WOOD), ((-.1, 1.5, -.03), (.1, 1.9, .03), IRON)])
    model("tool-basket", [((-.28, -.55, -.28), (.28, -.15, .28), STRAW), ((-.03, -.15, -.24), (.03, .05, .24), WOOD)])
    model("tool-spoon", [((-.04, -.2, -.04), (.04, .45, .04), WOOD), ((-.1, .4, -.05), (.1, .62, .05), PLANK)])


def things():
    """What one can have, hold and use, in the size it has in the world; what is held in the figure's size."""
    blue = (.46, .52, .86)
    model("herb", [((-.02, 0, -.02), (.02, .3, .02), GREEN), ((-.16, .1, -.03), (.16, .16, .03), (.74, .82, .78)),
                   ((-.03, .18, -.14), (.03, .24, .14), (.74, .82, .78)), ((-.08, .3, -.08), (.08, .44, .08), blue),
                   ((.12, 0, .1), (.16, .22, .14), GREEN), ((.08, .22, .06), (.2, .32, .18), blue)])
    model("coin", [((-.14, .02, -.14), (.14, .06, .14), GOLD), ((-.1, .06, -.1), (.12, .1, .12), GOLD)])
    model("bowl", [((-.18, 0, -.18), (.18, .12, .18), WOOD), ((-.14, .12, -.14), (.14, .14, .14), (.72, .42, .2))])
    model("arrow", [((-.015, -.015, -.35), (.015, .015, .35), WOOD), ((-.04, -.04, .35), (.04, .04, .45), IRON),
                    ((-.05, -.01, -.35), (.05, .01, -.2), CREAM)])
    model("arrows", [((-.16 + .1 * i, .02, -.4), (-.12 + .1 * i, .06, .4), WOOD) for i in range(4)]
          + [((-.18 + .1 * i, .01, .36), (-.1 + .1 * i, .08, .46), IRON) for i in range(4)])
    make_tiles.model("key", [((-.03, .02, -.3), (.03, .08, .1), GOLD), ((-.12, .02, .1), (.12, .08, .3), GOLD),
                             ((.03, .02, -.28), (.12, .08, -.2), GOLD)])
    model("lantern", [((-.14, 0, -.14), (.14, .05, .14), IRON), ((-.14, .36, -.14), (.14, .42, .14), IRON),
                      ((-.05, .42, -.05), (.05, .52, .05), IRON)]
          + [((x, .05, z), (x + .03, .36, z + .03), IRON) for x in (-.13, .1) for z in (-.13, .1)])
    model("flame", [((-.09, .06, -.09), (.09, .34, .09), (.9, .5, .2))])
    model("held-knife", [((-.04, -.15, -.05), (.04, .12, .05), WOOD), ((-.02, .12, -.06), (.02, .55, .05), IRON)])
    model("held-sword", [((-.04, -.2, -.05), (.04, .1, .05), BEAM), ((-.06, .1, -.24), (.06, .18, .24), GOLD),
                         ((-.025, .18, -.08), (.025, 1.25, .08), (.72, .76, .80))])
    model("held-axe", [((-.05, -.6, -.05), (.05, 1.2, .05), BEAM),
                       ((-.04, .75, .05), (.04, 1.25, .48), (.66, .70, .74)),
                       ((-.04, .85, -.3), (.04, 1.15, -.05), IRON)])
    model("held-bow", [((-.04, -.18, -.05), (.04, .18, .05), BEAM), ((-.03, .18, -.14), (.03, .55, -.02), WOOD),
                       ((-.03, .5, -.3), (.03, .85, -.12), WOOD), ((-.03, -.55, -.14), (.03, -.18, -.02), WOOD),
                       ((-.03, -.85, -.3), (.03, -.5, -.12), WOOD), ((-.008, -.84, -.3), (.008, .84, -.28), CREAM)])
    model("held-shield", [((-.42, -.5, .1), (.42, .42, .18), WOOD), ((-.3, -.68, .1), (.3, -.5, .18), WOOD),
                          ((-.46, .34, .08), (.46, .46, .2), IRON), ((-.12, -.14, .18), (.12, .12, .26), IRON)])
    model("held-cap", [((-.6, .55, -.6), (.6, 1.1, .56), (.50, .34, .20)), ((-.62, .5, -.62), (.62, .62, .62), BEAM)])
    model("held-helmet", [((-.62, .5, -.62), (.62, 1.14, .58), (.62, .66, .70)), ((-.07, .1, .5), (.07, .8, .64), IRON),
                          ((-.64, .1, -.6), (-.52, .6, .2), IRON), ((.52, .1, -.6), (.64, .6, .2), IRON)])
    model("held-coat", [((-.56, -.5, -.42), (.56, .44, .42), (.44, .30, .19)),
                        ((-.58, .28, -.44), (.58, .5, .44), CREAM),
                        ((-.05, -.5, .42), (.05, .28, .46), GOLD)])
    model("crypt-gate", [((-3.2, 0, -1), (-1.2, 3.6, 1), STONE), ((1.2, 0, -1), (3.2, 3.6, 1), STONE),
                         ((-3.4, 3.4, -1.1), (3.4, 4.3, 1.1), DARK), ((-2, 4.3, -.9), (2, 4.9, .9), STONE),
                         ((-1.2, 0, -.9), (1.2, 3.4, -.7), (.05, .05, .07)), ((-.35, 3.6, 1.1), (.35, 4.2, 1.2), PALE),
                         ((-1.2, 0, -.7), (1.2, .06, 1), DARK)])


# ---- Prefabs ---------------------------------------------------------------------------------------------------------

def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    text("prefabs/%s.json" % name, json.dumps(out, indent=1) + "\n")


def tiled(name, **more):
    return {"asset": "model." + name, "material": "material.tiles", **more}


def solid(name, half, children=(), at=(0, 0), body="STATIC", **more):
    """Stands still; the navmesh goes round it."""
    offset = [at[0], half[1], at[1]]
    prefab(name, {"Transform": {}, "Model": tiled(name), "RigidBody": {
        "type": body, "shape": "BOX", "halfExtents": half, "offset": offset}, "MeshObstacle": {
            "shape": "BOX", "halfSize": [half[0] + .05, half[1], half[2] + .05], "offset": offset}, **more}, children)


def panes(name):
    return [{"name": "panes", "components": {"Model": {"asset": "model.%s-panes" % name,
                                                       "material": "material.panes"}}}]


PEOPLE = {   # prefab: name, speed, tool, scale
    "smith": ("Bram", 1.9, "hammer", .78), "miller": ("Oswin", 1.6, None, .75),
    "innkeeper": ("Hedda", 1.9, "spoon", .74), "herbs": ("Ysolde", 1.5, "basket", .70),
    "farmer": ("Tam", 1.9, "hoe", .77), "baker": ("Marta", 1.9, None, .73),
    "guard": ("Rolf", 1.8, "spear", .80), "child": ("Pip", 2.4, None, .55)}


def person(who, components, scale, tool=None):
    def on(part, bone, asset, offset=(0, 0, 0)):
        return {"name": part, "components": {"Model": tiled(asset), "BoneAttachment": {"bone": bone,
                                                                                     "offset": list(offset)}}}
    children = [on("clothes", "chest", "wear-" + who), on("hair", "head", "hair-" + who)]
    if tool:
        children.append(on("tool", "handslot.r", "tool-" + tool))
    prefab(who, {"Transform": {"scale": [scale] * 3}, "Model": {"asset": "model.dummy"}, "Animator": {},
                 "AnimationStates": {"states": "asm.villager"}, "CharacterAnimation": {}, **components}, children)


def held(name, bone_lit=False):
    children = [{"name": "flame", "components": {"Model": {"asset": "model.flame", "material": "material.lamp"}}},
                {"name": "light", "position": [0, .3, 0], "components": {
                    "PointLight": {"color": "#ffc27a", "intensity": 10, "range": 9}, "Flicker": {"amount": .1}}}]
    return prefab("held-" + name, {"Transform": {"scale": [1.3] * 3} if bone_lit else {}, "Model": tiled(
        name if bone_lit else "held-" + name)}, children if bone_lit else ())


def items():
    for name in ("knife", "sword", "axe", "bow", "shield", "cap", "helmet", "coat"):
        held(name)
    held("lantern", True)
    for name, asset in (("coin", "coin"), ("stew", "bowl"), ("arrows", "arrows"), ("key", "key"), ("herb", "herb")):
        item = "arrow" if name == "arrows" else name
        prefab(name, {"Transform": {}, "Model": tiled(asset), "Pickup": {"item": item}})
    lit = [{"name": "flame", "components": {"Model": {"asset": "model.flame", "material": "material.lamp"}}},
           {"name": "light", "position": [0, .4, 0], "components": {
               "PointLight": {"color": "#ffc27a", "intensity": 10, "range": 9}, "Flicker": {"amount": .1}}}]
    prefab("lantern", {"Transform": {"scale": [1.4] * 3}, "Model": tiled("lantern")}, lit)
    prefab("lantern-find", {"Transform": {"scale": [1.4] * 3}, "Model": tiled("lantern"),
                            "Interactable": {"prompt": "pick", "range": 1.8, "promptHeight": 1}}, lit)
    prefab("herb-spot", {"Transform": {"scale": [1.3] * 3}, "Model": tiled("herb"),
                         "Interactable": {"prompt": "pick", "range": 1.6, "promptHeight": .8}})
    prefab("crypt-gate", {"Transform": {}, "Model": tiled("crypt-gate"), "RigidBody": {
        "type": "STATIC", "shape": "BOX", "halfExtents": [3.2, 2.4, .2], "offset": [0, 2.4, -.8]}, "MeshObstacle": {
            "shape": "BOX", "halfSize": [3.3, 2, .3], "offset": [0, 2, -.8]}})
    prefab("exit", {"Transform": {}, "RigidBody": {"type": "STATIC", "trigger": True, "shape": "BOX",
                                                   "halfExtents": [1.1, 1.2, .4], "offset": [0, 1.2, 0]},
                    "TriggerZone": {"team": 1}, "MapExit": {}})


def prefabs():
    items()
    for name, w, d in (("smith", 7, 5), ("baker", 6, 5), ("herbs", 4.4, 4.4), ("farm", 8, 5), ("guard", 5, 4.4)):
        solid("house-" + name, [w / 2, 1.5, d / 2], panes("house-" + name))
    solid("mill", [1.9, 3, 1.9], panes("mill") + [
        {"name": "sails", "position": [0, 5.5, 2.25], "components": {"Model": tiled("sails")}}])
    solid("well", [1, 1.2, 1])
    solid("anvil", [.4, .4, .2])
    solid("table", [.8, .4, .5])
    solid("bar", [1.9, .55, .4])
    solid("stall", [1.55, .6, .6])
    solid("fence", [1, .5, .06])
    solid("sign-inn", [.1, 1.2, .1])
    prefab("forge", {"Transform": {}, "Model": tiled("forge"), "RigidBody": {
        "type": "STATIC", "shape": "BOX", "halfExtents": [2.4, 1.3, .55], "offset": [0, 1.3, -1.35]},
        "MeshObstacle": {"shape": "BOX", "halfSize": [2.45, 1.3, .7], "offset": [0, 1.3, -1.25]}}, [
        {"name": "embers", "components": {"Model": {"asset": "model.embers", "material": "material.lamp"}}},
        {"name": "light", "position": [-1.4, 1.5, -.6], "components": {
            "PointLight": {"color": "#ff8a3a", "intensity": 7, "range": 6}, "Flicker": {"amount": .3}}}])
    for name in ("bench", "chair", "field", "herbs-bed", "roof-inn"):
        prefab(name, {"Transform": {}, "Model": tiled(name.replace("herbs-bed", "herbs"))})
    solid("tree", [.25, 1.5, .25])
    text("prefabs/tree.json", json.dumps({"version": 1, "components": {
        "Transform": {}, "Model": {"asset": "model.tree-broadleaf"},
        "RigidBody": {"type": "STATIC", "shape": "BOX", "halfExtents": [.25, 1.5, .25], "offset": [0, 1.5, 0]},
        "MeshObstacle": {"shape": "BOX", "halfSize": [.3, 1.5, .3], "offset": [0, 1.5, 0]}}}, indent=1) + "\n")
    prefab("lamp", {"Transform": {}, "Model": tiled("lamp")}, [
        {"name": "bulb", "components": {"Model": {"asset": "model.bulb", "material": "material.panes"}}},
        {"name": "light", "position": [.44, 1.85, 0], "components": {
            "PointLight": {"color": "#ffc27a", "intensity": 0, "range": 8}}}])
    prefab("hearth", {"Transform": {}, "Model": tiled("logs"), "EffectSource": {"effect": "effect.campfire"}}, [
        {"name": "light", "position": [0, .8, 0], "components": {
            "PointLight": {"color": "#ff9a4a", "intensity": 8, "range": 8}, "Flicker": {"amount": .25}}}])
    for who, (_, speed, tool, scale) in PEOPLE.items():
        person(who, {"CapsuleBody": {"radius": .4, "height": 2.2667, "layer": 2},
                     "CharacterController": {"speed": speed, "turnSpeed": 420}, "Intent": {}, "Walker": {},
                     "Brain": {"state": "day"}, "Schedule": {"id": who},
                     "Talker": {"story": "ink.hollow", "knot": who, "name": PEOPLE[who][0], "eyeHeight": 2.0 * scale},
                     "Interactable": {"prompt": "talk", "range": 3.2 if who == "innkeeper" else 2.4,
                                      "promptHeight": 2.4 * scale + .2}}, scale, tool)
    person("player", {"CapsuleBody": {"radius": .4, "height": 2.2667, "layer": 1}, "Intent": {},
                      "CharacterController": {"speed": 4.6}, "Jump": {"height": 1.0}, "Interactor": {},
                      "Inventory": {}, "Equipment": {}, "Stats": {}, "Collector": {}, "Team": {"id": 1},
                      "Health": {"max": 20, "invulnerableSeconds": 0.4}, "Hurtbox": {},
                      "HitFlash": {"color": "#ff5040ff"}, "AnimationLayer": {"mask": "upper"}, "Fighter": {},
                      "Weapon": {"projectile": "prefab.arrow", "speed": 24, "range": 40, "gravity": 4, "radius": 0.08,
                                 "muzzleHeight": 1.25, "muzzleDistance": 0.7, "knockback": 1, "mask": -3}}, .75)


# ---- Days ------------------------------------------------------------------------------------------------------------

DAYS = {
    "smith": [("06:30", "forge", "1H_Melee_Attack_Chop"), ("12:00", "bench-well", "Sit_Chair_Idle"),
              ("13:00", "forge", "1H_Melee_Attack_Chop"), ("18:00", "inn-seat", "Sit_Chair_Idle"),
              ("22:00", None, None, "door-smith")],
    "miller": [("06:00", "mill-yard", "Use_Item"), ("11:00", "stall-front"), ("12:30", "mill-yard", "Interact"),
               ("17:30", "well"),
               ("12:30", "square", "Cheer", None, "if", "lantern.back"),
               ("19:00", "inn-seat", "Sit_Chair_Idle", None, "unless", "lantern.kept"),
               ("19:00", "mill-yard", None, None, "if", "lantern.kept"), ("21:30", None, None, "door-mill")],
    "innkeeper": [("07:00", "inn-bar", "Use_Item"), ("11:30", "well", "Interact"), ("13:00", "inn-bar", "Use_Item"),
                  ("23:30", None, None, "inn-back")],
    "herbs": [("07:30", "herb-garden", "PickUp"), ("12:00", "bench-well", "Sit_Chair_Idle"),
              ("14:00", "herb-garden", "PickUp"), ("17:00", "square"), ("20:00", None, None, "door-herbs")],
    "farmer": [("05:30", "field", "2H_Melee_Attack_Chop"), ("12:00", "bench-well", "Sit_Chair_Idle"),
               ("13:00", "field", "2H_Melee_Attack_Chop"), ("18:30", "inn-seat", "Sit_Chair_Idle"),
               ("22:00", None, None, "door-farm")],
    "baker": [("05:00", None, None, "door-baker"), ("08:00", "stall", "Use_Item"), ("16:00", "square"),
              ("18:00", "inn-seat", "Sit_Chair_Idle"), ("20:30", None, None, "door-baker")],
    "guard": [("06:00", None, None, "door-guard"), ("12:00", "gate"), ("15:00", "square"), ("18:00", "gate"),
              ("23:00", "well", None, None, "unless", "lantern.kept"),
              ("21:30", "mill-near", None, None, "if", "lantern.kept"), ("03:00", "gate")],
    "child": [("07:00", "well"), ("09:00", "forge-near", "Cheer"), ("11:00", "stall-front"), ("13:00", "field-near"),
              ("16:00", "square", "Cheer", None, "unless", "lantern.back"),
              ("16:00", "mill-near", "Cheer", None, "if", "lantern.back"), ("19:30", None, None, "door-baker")]}


def days():
    for who, day in DAYS.items():
        rows = []
        for entry in sorted(day, key=lambda e: e[0]):
            row = {"from": entry[0]}
            if entry[1]:
                row["place"] = entry[1]
            if len(entry) > 2 and entry[2]:
                row["clip"] = entry[2]
            if len(entry) > 3 and entry[3]:
                row["by"] = entry[3]
            if len(entry) > 5:
                row[entry[4]] = entry[5]
            rows.append("  " + json.dumps(row))
        text("schedules/%s.schedule.json" % who, '{ "version": 1, "id": "%s", "day": [\n%s ] }\n'
             % (who, ",\n".join(rows)))


# ---- Files -----------------------------------------------------------------------------------------------------------

def figure():
    """KayKit's prototype figure (CC0) without its helmet and the target on its back."""
    with open(os.path.join(HERE, "..", "demo-fps", "core", "assets", "models", "dummy.glb"), "rb") as f:
        data = f.read()
    size = struct.unpack("<I", data[12:16])[0]
    gltf = json.loads(data[20:20 + size])
    for node in gltf["nodes"]:
        if node.get("name") in ("Dummy_Helmet", "Dummy_TargetOnHisBack"):
            node.pop("mesh", None)
            node.pop("skin", None)
    head = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    head += b" " * (-len(head) % 4)
    rest = data[20 + size:]
    with open(os.path.join(ASSETS, "models", "dummy.glb"), "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 20 + len(head) + len(rest))
                + struct.pack("<II", len(head), 0x4E4F534A) + head + rest)


def files():
    text("materials/tiles.material.json", '{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0 } }\n')
    for name, colour, strength in (("lamp", "#ff7a2a", 0.8), ("panes", "#ffb85a", 0.0)):
        text("materials/%s.material.json" % name, '{ "version": 1, "shader": "ember.emissive",\n'
             '  "params": { "emission": "%s", "emissionStrength": %s, "toon": 1 } }\n' % (colour, strength))

    def environment(name, sky, sun, ambient, fog):
        text("environments/%s.env.json" % name, json.dumps({
            "version": 2, "sky": dict(zip(("top", "horizon", "ground"), sky)),
            "sun": dict(zip(("yaw", "pitch", "color", "intensity"), sun)), "shadows": {"distance": 70},
            "ambient": dict(zip(("sky", "ground", "intensity"), ambient)),
            "fog": {"color": "sky", "start": fog[0], "end": fog[1]},
            "post": [{"shader": "ember.glow", "threshold": 0.9}]}, indent=1) + "\n")
    environment("dawn", ("#6f8fc0", "#f4c9a4", "#8d8a78"), (80, 14, "#ffc48c", 1.5), ("#c4b8d0", "#8a7a6c", .5), (35,
                                                                                                                  150))
    environment("day", ("#4388d4", "#dcebf2", "#93ab80"), (35, 50, "#fff0d2", 2.3), ("#c4daf2", "#8f9a70", .6), (70,
                                                                                                                 220))
    environment("dusk", ("#4a4f8a", "#f0a070", "#6c6058"), (290, 12, "#ff9a5c", 1.4), ("#a89ac4", "#7a6658", .5), (40,
                                                                                                                   160))
    environment("night", ("#0b1230", "#26345c", "#141a26"), (320, 40, "#8fa8ff", .5), ("#4a5c94", "#20263a", .5), (25,
                                                                                                                   130))
    with open(os.path.join(HERE, "..", "demo-ground", "core", "assets", "animations", "hunter.asm.json")) as f:
        states = json.load(f)
    states["parameters"]["dead"] = "bool"
    states["states"]["dead"] = {"clip": "Death_A", "loop": False, "fade": 0.1}
    states["transitions"].insert(0, {"from": ["move", "rise", "fall", "land"], "to": "dead", "when": "dead"})
    text("animations/villager.asm.json", json.dumps(states, indent=1) + "\n")
    blow = lambda start, end: {"events": [{"at": start, "name": "swing"}, {"at": end, "name": "swung"}]}
    text("animations/dummy.clips.json", json.dumps({
        "version": 1, "model": "model.dummy", "masks": {"upper": {"from": ["spine"]}}, "clips": {
            "1H_Melee_Attack_Slice_Diagonal": blow(.35, .6), "1H_Melee_Attack_Slice_Horizontal": blow(.35, .6),
            "2H_Melee_Attack_Slice": blow(.35, .65), "2H_Melee_Attack_Chop": blow(.4, .6),
            "2H_Melee_Attack_Spin": blow(.3, .75),
            "2H_Ranged_Shoot": {"events": [{"at": .3, "name": "release"}]}}}, indent=1) + "\n")
    for source, names in (("demo-tiles", ["tilesets/stone.tileset.json"]),
                          ("demo-fps", ["models/KayKit-License.txt"]),
                          ("demo-editor", ["models/tree-broadleaf.gltf", "effects/campfire.effect.json"]
                           + ["textures/ground-%s.png" % n for n in ("grass", "rock", "sand", "snow")])):
        for name in names:
            os.makedirs(os.path.dirname(os.path.join(ASSETS, name)), exist_ok=True)
            shutil.copyfile(os.path.join(HERE, "..", source, "core", "assets", name), os.path.join(ASSETS, name))
    figure()
    text("nav/bake.json", '{ "meshes": [\n' + ",\n".join(
        '  { "level": "maps/%s.map.json", "settings": { "cellSize": 0.2, '
         '"cellHeight": 0.1, "agentHeight": 1.7, "agentClimb": 0.5, "tileSize": 16 } }' % each
         for each in ("hollow", "crypt")) + "\n] }\n")
    text("input.json", """{ "version": 1,
  "contexts": {
    "gameplay": {
      "actions": { "strike": ["MOUSE_LEFT", "PAD_R2"], "block": ["MOUSE_RIGHT", "PAD_L2"],
                   "dodge": ["L_SHIFT", "PAD_B"], "eat": ["R", "PAD_DOWN"], "jump": ["SPACE", "PAD_A"],
                   "interact": ["E", "PAD_X"], "pause": ["ESCAPE", "BACK", "PAD_START"],
                   "wait": ["T", "PAD_BACK"], "bag": ["TAB", "I", "PAD_Y"] },
      "axes": {
        "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                  "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
        "look": { "left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"],
                  "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"] } } },
    "ui": {
      "actions": { "ui_confirm": ["ENTER", "SPACE", "E", "PAD_A"], "ui_back": ["ESCAPE", "BACK", "PAD_B"] },
      "axes": { "ui_nav": { "left": ["LEFT", "A", "PAD_LEFT", "PAD_LSTICK_LEFT"],
                            "right": ["RIGHT", "D", "PAD_RIGHT", "PAD_LSTICK_RIGHT"],
                            "up": ["UP", "W", "PAD_UP", "PAD_LSTICK_UP"],
                            "down": ["DOWN", "S", "PAD_DOWN", "PAD_LSTICK_DOWN"] } } } },
  "touchControls": {
    "joystick": { "axis": "move", "mode": "floating" },
    "buttons": [ { "action": "strike", "label": "Hit", "x": 72, "y": 150, "radius": 42 },
                 { "action": "interact", "label": "Use", "x": 160, "y": 170, "radius": 34 },
                 { "action": "dodge", "label": "Roll", "x": 66, "y": 60, "radius": 32 },
                 { "action": "block", "label": "Block", "x": 145, "y": 80, "radius": 32 },
                 { "action": "jump", "label": "Jump", "x": 60, "y": 240, "radius": 26 },
                 { "action": "eat", "label": "Eat", "x": 125, "y": 248, "radius": 26 },
                 { "action": "bag", "label": "Bag", "x": 100, "y": -40, "radius": 24 },
                 { "action": "pause", "label": "II", "x": 40, "y": -40, "radius": 24 } ] } }
""")


# ---- The map ---------------------------------------------------------------------------------------------------------

HOUSES = [("house-smith", 15, -15, 0), ("house-baker", 25, 3, -90), ("house-herbs", 16, 20, 180),
          ("house-farm", -10, 23, 180), ("house-guard", 11, -26, -90), ("mill", -31, 4, 90)]
INN = (-24, -21)   # the corner of its tiles: 6 x 5 cells


def village():
    things = []

    def thing(name, x, z, turn=0, y=None, **what):
        things.append({"name": name, **what, "position": [round(x, 2), round(height(x, z), 2) if y is None else y,
                                                          round(z, 2)], "rotation": [turn, 0, 0], "scale": 1})

    def many(name, places, y=None):
        for i, p in enumerate(places):
            thing("%s-%d" % (name, i + 1), p[0], p[1], p[2] if len(p) > 2 else 0, y, prefab="prefab." + name)

    def ahead(x, z, turn, metres, aside=0.0):
        a = math.radians(turn)
        return x + math.sin(a) * metres + math.cos(a) * aside, z + math.cos(a) * metres - math.sin(a) * aside

    def place(tag, x, z, turn=0, y=None, **properties):
        thing("at-" + tag, x, z, turn, y, spawn=tag, **({"properties": properties} if properties else {}))
    thing("start", 1, -30, 0, spawn="player")
    deep = {"house-smith": 2.5, "house-baker": 2.5, "house-herbs": 2.2, "house-farm": 2.5, "house-guard": 2.2,
            "mill": 1.9}
    for name, x, z, turn in HOUSES:
        thing(name, x, z, turn, prefab="prefab." + name)
        dx, dz = ahead(x, z, turn, deep[name] + 1.0)
        place("door-" + name.replace("house-", ""), dx, dz, turn)
        lx, lz = ahead(x, z, turn, deep[name] + 1.3, 1.9)
        thing("lamp-" + name.replace("house-", ""), lx, lz, turn, prefab="prefab.lamp")
    # the inn: tiles, a roof over them, and what is in it
    cx, cz = INN[0] + 6, INN[1] + 5
    thing("roof-inn", cx, cz, 0, 0, prefab="prefab.roof-inn")
    thing("sign-inn", cx + 2.6, cz + 6.2, 0, prefab="prefab.sign-inn")
    thing("lamp-inn", cx - 2.4, cz + 6, 90, prefab="prefab.lamp")
    thing("bar", cx - 2.6, cz - 2.2, 0, 0, prefab="prefab.bar")
    place("inn-bar", cx - 2.6, cz - 3.4, 0, 0.02)
    place("inn-back", cx + 4.9, cz - 3.9, 180, 0.02)
    thing("hearth", cx - 5, cz + 1.5, 90, 0.02, prefab="prefab.hearth")
    for i, (tx, tz) in enumerate(((cx + 3.2, cz - .9), (cx - 1.8, cz + 2.4))):
        thing("table-%d" % (i + 1), tx, tz, 0, 0, prefab="prefab.table")
        for k, side in enumerate((-1, 1)):
            for m, along in enumerate((-.42, .42)):
                turn = 0 if side < 0 else 180
                n = i * 4 + k * 2 + m + 1
                thing("chair-%d" % n, tx + along, tz + side * .95, turn, 0, prefab="prefab.chair")
                thing("seat-%d" % n, tx + along, tz + side * .95, turn, 0.02, spawn="inn-seat")
    # work
    thing("forge", 23, -13, -90, prefab="prefab.forge")
    thing("anvil", 21.4, -13.4, 0, prefab="prefab.anvil")
    place("forge", 21.4, -12.5, 180)
    place("forge-near", 18.2, -10.6, 120)
    thing("stall", 8, 6, -135, prefab="prefab.stall")
    sx, sz = ahead(8, 6, -135, -1.3)
    place("stall", sx, sz, -135)
    fx, fz = ahead(8, 6, -135, 2.0)
    place("stall-front", fx, fz, 45, seats=2)
    thing("field", -20.5, 24, 0, prefab="prefab.field")
    place("field", -19.6, 23.4, 90)
    place("field-near", -15.4, 20.6, -40)
    thing("herb-bed", 21, 17.5, 0, prefab="prefab.herbs-bed")
    place("herb-garden", 21, 16, 0)
    place("mill-yard", -27.6, 7.4, -90)
    place("mill-near", -26.0, 4.6, 90)
    place("gate", 1.8, -34, 180)
    # the square
    thing("well", 0, 0, 20, prefab="prefab.well")
    place("well", 0.2, 2.1, 180, seats=2)
    place("square", -3.6, 2.8, 120, seats=3)
    for i, (x, z, turn) in enumerate(((-4.6, -1.5, 80), (3.4, -4.2, -40))):
        thing("bench-%d" % (i + 1), x, z, turn, prefab="prefab.bench")
        thing("bench-seat-%d" % (i + 1), x, z, turn, spawn="bench-well", properties={"seats": 2})
    for i, (x, z, turn) in enumerate(((-6, 3.8, 0), (3.2, -13, 180), (2.6, -30, 180), (11, 3.6, 90))):
        thing("lamp-%d" % (i + 1), x, z, turn, prefab="prefab.lamp")
    for i, x in enumerate((-25.5, -23.5, -21.5, -19.5, -17.5, -15.5)):
        thing("fence-%d" % (i + 1), x, 28.8, 0, prefab="prefab.fence")
    for i, (x, z) in enumerate(((-32.5, -2), (-27.5, 27), (5.2, -34.4), (30, -13), (13, 27))):
        thing("moonwort-%d" % (i + 1), x, z, i * 70, prefab="prefab.herb-spot", properties={"pick": "herb"})
        thing("at-moonwort-%d" % (i + 1), x, z, spawn="herb-spot")
    thing("mill-lantern", -28.95, 5.5, 0, 2.0, prefab="prefab.lantern", properties={"if": "lantern.back"})
    thing("crypt-gate", 0, -46, 0, prefab="prefab.crypt-gate")
    thing("to-crypt", 0, -45.6, 0, prefab="prefab.exit",
          set={"MapExit.map": "map.crypt", "MapExit.arrival": "player"})
    place("crypt", 0, -43, 0)
    many("tree", [(-16, 9), (7, 15), (29, -6, 40), (27, 13, 80), (-4, -17, 30), (-29, -8, 70), (6, 28, 10), (-19, 32,
                                                                                                             50),
                  (31, 20, 20), (-34, 16, 90), (6.5, -36, 15), (-7, -31, 60), (22, -24, 35), (-13, -27, 5), (0, 33,
                                                                                                             75)])
    for who in PEOPLE:
        x, z = {"smith": (15, -11), "miller": (-27, 4), "innkeeper": (-18, -9), "herbs": (15, 16), "farmer": (-10, 18),
                "baker": (21, 3), "guard": (1.8, -32), "child": (4, 4)}[who]
        thing(who, x, z, prefab="prefab." + who)
    lines = ",\n    ".join(json.dumps(each) for each in things)
    text("maps/hollow.map.json", '{\n  "version": 5,\n  "environment": "env.day",\n  "objects": [\n    ' + lines
         + '\n  ],\n  "tiles": [ { "name": "inn", "map": "tilemap.inn", "position": [%d, 0, %d] } ],\n' % INN
         + '  "terrain": { "map": "terrain.hollow" }\n}\n')
    text("tilemaps/inn.tilemap.json", """{ "version": 1, "set": "tileset.stone",
  "groups": { "f": "floor", "w": "wall" },
  "storeys": [
  { "storey": 0, "cells": ["ffffff", "ffffff", "ffffff", "ffffff", "ffffff"],
    "walls-x": ["wwwwww", "", "", "", "", "wwwwww"],
    "walls-z": ["w.....w", "w.....w", "w.....w", "w.....w", "w.....w"],
    "fixed": [
      {"x": 3, "z": 5, "wall": "x", "piece": "door"},
      {"x": 1, "z": 5, "wall": "x", "piece": "window"}, {"x": 5, "z": 5, "wall": "x", "piece": "window"},
      {"x": 1, "z": 0, "wall": "x", "piece": "window"}, {"x": 4, "z": 0, "wall": "x", "piece": "window"},
      {"x": 0, "z": 2, "wall": "z", "piece": "window"}, {"x": 6, "z": 3, "wall": "z", "piece": "window"} ] } ] }
""")


def manifest():
    kinds = {"animations": ("asm", "asm"), "effects": ("effect", "effect"), "environments": ("env", "environment"),
             "dungeons": ("dungeon", "json"), "ink": ("ink", "json"), "items": ("items", "json"),
             "maps": ("map", "json"), "quests": ("quests", "json"), "shops": ("shop", "json"),
             "strings": ("strings", "json"), "materials": ("material", "material"), "models": ("model", "model"),
             "prefabs": ("prefab", "json"), "schedules": ("schedule", "json"), "terrain": ("terrain", "json"),
             "textures": ("texture", "texture"), "tilemaps": ("tilemap", "json"), "tilesets": ("tileset", "json")}
    rows = [("input.rpg", "input.json", "json"), ("nav.bake", "nav/bake.json", "json")]
    for folder, (short, kind) in kinds.items():
        where = os.path.join(ASSETS, folder)
        for name in sorted(os.listdir(where)) if os.path.isdir(where) else ():
            path, stem = folder + "/" + name, name.split(".")[0]
            if name.endswith(".clips.json"):
                rows.append(("anim." + stem, path, "clips"))
                continue
            stem += ".de" if name == "hollow.de.ink.json" else ""
            if name.endswith(".navmesh"):
                rows.append(("nav." + stem, path, "binary"))
            elif name.endswith(".terrain"):
                rows.append(("heights." + stem, path, "binary"))
            elif not name.endswith(".txt"):
                rows.append((short + "." + stem, path, kind))
    text("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        '  {"id": "%s", "path": "%s", "type": "%s", "group": "global"}' % r for r in sorted(rows)) + "\n] }\n")


if __name__ == "__main__" and "manifest" in sys.argv:
    manifest()
elif __name__ == "__main__":
    models()
    for unused in ("pawn-player", "pawn-guard", "mark"):
        os.remove(os.path.join(ASSETS, "models", unused + ".gltf"))
    prefabs()
    days()
    files()
    land()
    village()
    manifest()
